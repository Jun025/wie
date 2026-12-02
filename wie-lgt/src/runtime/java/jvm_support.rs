mod array_class_definition;
mod array_class_instance;
mod class_definition;
mod class_instance;
mod field;
pub mod guest_roots;
mod jvm_implementation;
mod method;
mod value;
mod vtable;

use alloc::{
    boxed::Box,
    format,
    string::{String, ToString},
    vec::Vec,
};
use core::mem::size_of;

use jvm::{ClassDefinition, ClassInstance, JavaError, Jvm, Method, runtime::JavaLangString};

use wie_backend::System;
use wie_core_arm::ArmCore;
use wie_jvm_support::{JvmImplementation, JvmSupport, native::NativeJavaValueCodec};
use wie_midp::get_protos as get_midp_protos;
use wie_util::{Result, WieError, read_generic, read_null_terminated_string_bytes, write_generic};
use wie_wipi_java::get_protos as get_wipi_java_protos;
use wipi_types::lgt::java::{LGT_JAVA_CLASS_SUPER_CLASS_IS_NAME, LgtJavaClass as RawJavaClass, LgtJavaClassDescriptor as RawJavaClassDescriptor};

use super::classes::net::wie::{CletWrapper, CletWrapperCard, CletWrapperContext, LgtClassLoader};

use jvm_implementation::LgtJvmImplementation;

use self::{
    array_class_definition::JavaArrayClassDefinition,
    array_class_instance::JavaArrayClassInstance,
    class_definition::JavaClassDefinition,
    class_instance::JavaClassInstance,
    field::{JavaField, JavaHostField, JavaReferenceField, JavaStaticReferenceField},
    method::JavaMethod,
    value::JavaValueCodec,
    vtable::{JavaVtable, JavaVtableEntry},
};

type LgtJvmWord = u32;

pub struct LgtJvmSupport;

impl LgtJvmSupport {
    /// Drop a core's entries from the process-wide per-core tables, as its emulator is dropped.
    pub fn forget_core(core: &ArmCore) {
        wie_jvm_support::guest_roots::forget(core.id());
        JavaHostField::forget_core(core);
    }

    pub async fn init(core: &mut ArmCore, system: &System, jar_name: Option<&str>, properties: &[(&str, &str)]) -> Result<Jvm> {
        let protos = [get_midp_protos().into(), get_wipi_java_protos().into()];
        let implementation = LgtJvmImplementation::new(core)?;
        let jvm = JvmSupport::new_jvm(system, jar_name, Box::new(protos), properties, implementation.clone()).await?;
        guest_roots::install(&jvm, core);

        let class = match implementation
            .define_class_rust(&jvm, LgtClassLoader::as_proto(), Box::new(core.clone()))
            .await
        {
            Ok(class) => class,
            Err(error) => return Err(JvmSupport::to_wie_err(&jvm, error).await),
        };
        if let Err(error) = jvm.register_class(class, None).await {
            return Err(JvmSupport::to_wie_err(&jvm, error).await);
        }
        if let Err(error) = reserve_out_of_memory_error(&jvm).await {
            return Err(JvmSupport::to_wie_err(&jvm, error).await);
        }

        let context = CletWrapperContext { core: core.clone() };
        for proto in [CletWrapper::as_proto(), CletWrapperCard::as_proto()] {
            let class = match implementation.define_class_rust(&jvm, proto, Box::new(context.clone()) as Box<_>).await {
                Ok(class) => class,
                Err(error) => return Err(JvmSupport::to_wie_err(&jvm, error).await),
            };
            jvm.register_class(class, None).await.unwrap();
        }

        Ok(jvm)
    }

    pub fn class_from_raw(core: &ArmCore, ptr_class: u32) -> JavaClassDefinition {
        JavaClassDefinition::from_raw(ptr_class, core)
    }

    /// Unlike the codec's null-on-invalid decode, this reports an error: the callers are SVC
    /// handlers whose guest explicitly named this object to operate on, and they all return
    /// `wie_util::Result`, so a bad pointer can become a tick error instead of a silent null.
    pub fn class_instance_from_raw(core: &ArmCore, ptr_instance: u32) -> Result<Box<dyn ClassInstance>> {
        JavaValueCodec::new(core)
            .object_from_raw(ptr_instance)
            .ok_or_else(|| WieError::FatalError(format!("LGT object reference {ptr_instance:#x} does not point at a live instance")))
    }

    /// `ptr` as a `java/lang/Class` object, or `None` — quietly, because the caller is asking
    /// "is this one?" about a word that is usually something else (a name string).
    pub fn class_object_at(core: &ArmCore, ptr: u32) -> Option<Box<dyn ClassInstance>> {
        let instance = JavaClassInstance::from_raw(ptr, core);
        let is_class_object = instance.class().ok()?.try_name().ok()? == "java/lang/Class";
        is_class_object.then(|| Box::new(instance) as Box<dyn ClassInstance>)
    }

    pub fn class_instance_raw(instance: &dyn ClassInstance) -> u32 {
        if let Some(instance) = instance.as_any().downcast_ref::<JavaClassInstance>() {
            instance.ptr_raw
        } else {
            instance.as_any().downcast_ref::<JavaArrayClassInstance>().unwrap().class_instance.ptr_raw
        }
    }

    pub fn class_definition_raw(definition: &dyn ClassDefinition) -> u32 {
        if let Some(definition) = definition.as_any().downcast_ref::<JavaClassDefinition>() {
            definition.ptr_raw
        } else {
            definition.as_any().downcast_ref::<JavaArrayClassDefinition>().unwrap().class.ptr_raw
        }
    }

    pub fn field_word_index(jvm: &Jvm, class_name: &str, name: &str, descriptor: &str, is_static: bool) -> Result<u16> {
        let mut current_name = String::from(class_name);
        loop {
            let class = jvm
                .get_class(&current_name)
                .ok_or_else(|| WieError::FatalError(format!("Class not loaded while linking field: {current_name}")))?;
            if let Some(field) = class.definition.field(name, descriptor, is_static) {
                let field = field
                    .as_any()
                    .downcast_ref::<JavaField>()
                    .ok_or_else(|| WieError::FatalError(format!("Unsupported field implementation for {current_name}.{name}{descriptor}")))?;
                return u16::try_from(field.word_index()?)
                    .map_err(|_| WieError::FatalError(format!("Field word index does not fit LGT ABI for {current_name}.{name}{descriptor}")));
            }

            let Some(parent_name) = class.definition.super_class_name() else {
                return Err(WieError::FatalError(format!(
                    "Unable to resolve {} field {class_name}.{name}{descriptor}",
                    if is_static { "static" } else { "instance" }
                )));
            };
            current_name = parent_name;
        }
    }

    pub async fn virtual_method_index(jvm: &Jvm, class_name: &str, name: &str, descriptor: &str) -> Result<u16> {
        let class = jvm
            .get_class(class_name)
            .ok_or_else(|| WieError::FatalError(format!("Class not loaded while linking virtual method: {class_name}")))?;
        let definition = class
            .definition
            .as_any()
            .downcast_ref::<JavaClassDefinition>()
            .ok_or_else(|| WieError::FatalError(format!("Unsupported class implementation while linking virtual method: {class_name}")))?
            .clone();
        let mut methods = definition.vtable_entries(jvm).await?;
        if let Some(index) = methods.iter().position(|entry| {
            entry
                .method
                .as_ref()
                .is_some_and(|method| method.name() == name && method.descriptor() == descriptor)
        }) {
            return u16::try_from(index)
                .map_err(|_| WieError::FatalError(format!("Virtual method index does not fit LGT ABI for {class_name}.{name}{descriptor}")));
        }

        // TODO Remove this fallback once data/lgt_java_abi.toml covers every linked virtual method.
        let method = Self::find_virtual_method(jvm, class_name, name, descriptor)?;

        // The new slot is appended to `class_name`'s table, but every subclass already linked
        // holds its OWN copy of the parent table, taken when it was built. A guest that linked
        // `Component.getWidth` gets this index and then dispatches it on an instance of a
        // subclass — so the slot has to exist there too, or the subclass answers with whatever
        // it reserved at that index (학교가는길: `ax vtable index 29` was `Component.getWidth()I`,
        // appended to Component after ShellComponent → an → aa → ax had been built).
        //
        // The index must also be free in every one of those subclasses: appending at the
        // parent's own length would land on a slot a subclass already uses for something else,
        // and the guest would silently call that instead. So it is placed past the longest
        // table among them, and past the compiled `vtable_count` of every generated subclass not
        // loaded yet, because a compiled class loaded later keeps its own indices below that
        // count and inherits only what lies past it.
        let subclasses = Self::loaded_subclasses(jvm, &definition, class_name).await?;
        let mut subclass_entries = Vec::with_capacity(subclasses.len());
        let mut index = methods
            .len()
            .max(Self::unloaded_compiled_subclass_vtable_bound(jvm, &definition, class_name).await?);
        for subclass in &subclasses {
            let entries = subclass.vtable_entries(jvm).await?;
            index = index.max(entries.len());
            subclass_entries.push(entries);
        }

        methods.resize(index, JavaVtableEntry { target: 0, method: None });
        methods.push(JavaVtableEntry {
            target: method.target()?,
            method: Some(method),
        });
        definition.set_vtable_entries(&methods)?;

        for (subclass, mut entries) in subclasses.into_iter().zip(subclass_entries) {
            // An override in the subclass (or anywhere between it and `class_name`) wins.
            let method = Self::find_virtual_method(jvm, &ClassDefinition::name(&subclass), name, descriptor)?;
            entries.resize(index, JavaVtableEntry { target: 0, method: None });
            entries.push(JavaVtableEntry {
                target: method.target()?,
                method: Some(method),
            });
            subclass.set_vtable_entries(&entries)?;
        }

        u16::try_from(index)
            .map_err(|_| WieError::FatalError(format!("Virtual method index does not fit LGT ABI for {class_name}.{name}{descriptor}")))
    }

    fn find_virtual_method(jvm: &Jvm, class_name: &str, name: &str, descriptor: &str) -> Result<JavaMethod> {
        let mut current_name = String::from(class_name);
        loop {
            let class = jvm
                .get_class(&current_name)
                .ok_or_else(|| WieError::FatalError(format!("Class not loaded while linking virtual method: {current_name}")))?;
            if let Some(method) = class.definition.method(name, descriptor, false) {
                return Ok(method
                    .as_any()
                    .downcast_ref::<JavaMethod>()
                    .ok_or_else(|| WieError::FatalError(format!("Unsupported method implementation for {current_name}.{name}{descriptor}")))?
                    .clone());
            }

            let Some(parent_name) = class.definition.super_class_name() else {
                return Err(WieError::FatalError(format!(
                    "Unable to resolve virtual method {class_name}.{name}{descriptor}"
                )));
            };
            current_name = parent_name;
        }
    }

    /// Every loaded LGT class that has `class_name` as a strict superclass: the registered
    /// generated (guest) classes, plus the platform classes this crate defines. Interfaces are
    /// not followed — they do not share the vtable.
    async fn loaded_subclasses(jvm: &Jvm, definition: &JavaClassDefinition, class_name: &str) -> Result<Vec<JavaClassDefinition>> {
        let mut names = get_wipi_java_protos().iter().map(|proto| proto.name.to_string()).collect::<Vec<_>>();
        names.extend(get_midp_protos().iter().map(|proto| proto.name.to_string()));
        for ptr_class in Self::generated_class_pointers(jvm, definition).await? {
            names.push(ClassDefinition::name(&JavaClassDefinition::from_raw(ptr_class, definition.core())).into_owned());
        }
        names.sort();
        names.dedup();

        let mut subclasses = Vec::new();
        for candidate in names {
            let Some(class) = jvm.get_class(&candidate) else {
                continue;
            };
            let Some(candidate_definition) = class.definition.as_any().downcast_ref::<JavaClassDefinition>() else {
                continue;
            };
            let mut ancestor = class.definition.super_class_name();
            while let Some(ancestor_name) = ancestor {
                if ancestor_name == class_name {
                    subclasses.push(candidate_definition.clone());
                    break;
                }
                ancestor = jvm.get_class(&ancestor_name).and_then(|class| class.definition.super_class_name());
            }
        }

        Ok(subclasses)
    }

    /// The largest compiled `vtable_count` among generated subclasses of `class_name` that are
    /// not registered yet and carry a compiler-built table (`ptr_vtable != 0`). Registered ones
    /// are covered by [`Self::loaded_subclasses`]; ones without a compiled table are built from
    /// their parent when they load and inherit the slot wherever it is.
    async fn unloaded_compiled_subclass_vtable_bound(jvm: &Jvm, definition: &JavaClassDefinition, class_name: &str) -> Result<usize> {
        let core = definition.core();
        let generated = Self::generated_class_pointers(jvm, definition).await?;
        let names = generated
            .iter()
            .map(|ptr_class| {
                Ok((
                    *ptr_class,
                    ClassDefinition::name(&JavaClassDefinition::from_raw(*ptr_class, core)).into_owned(),
                ))
            })
            .collect::<Result<Vec<_>>>()?;

        let mut bound = 0;
        for (ptr_class, name) in &names {
            let descriptor = JavaClassDefinition::from_raw(*ptr_class, core).descriptor()?;
            if descriptor.ptr_vtable == 0 || jvm.has_class(name) {
                continue;
            }

            let mut ancestor = Self::raw_super_class_name(core, *ptr_class)?;
            let mut steps = 0;
            while let Some(ancestor_name) = ancestor {
                if ancestor_name == class_name {
                    bound = bound.max(descriptor.vtable_count as usize);
                    break;
                }
                steps += 1;
                if steps > names.len() + 64 {
                    break;
                }
                ancestor = if let Some(class) = jvm.get_class(&ancestor_name) {
                    class.definition.super_class_name()
                } else if let Some((ptr_ancestor, _)) = names.iter().find(|(_, name)| *name == ancestor_name) {
                    Self::raw_super_class_name(core, *ptr_ancestor)?
                } else {
                    None
                };
            }
        }
        Ok(bound)
    }

    fn raw_super_class_name(core: &ArmCore, ptr_class: u32) -> Result<Option<String>> {
        let descriptor = JavaClassDefinition::from_raw(ptr_class, core).descriptor()?;
        if descriptor.ptr_super_class == 0 {
            return Ok(None);
        }
        let ptr_name = if descriptor.flags & LGT_JAVA_CLASS_SUPER_CLASS_IS_NAME != 0 {
            descriptor.ptr_super_class
        } else {
            JavaClassDefinition::from_raw(descriptor.ptr_super_class, core).descriptor()?.ptr_name
        };
        String::from_utf8(read_null_terminated_string_bytes(core, ptr_name)?)
            .map(Some)
            .map_err(|error| WieError::FatalError(format!("Invalid LGT class name: {error}")))
    }

    async fn generated_class_pointers(jvm: &Jvm, definition: &JavaClassDefinition) -> Result<Vec<u32>> {
        // Before the app's class loader exists there are no generated classes yet.
        if !jvm.has_class("net/wie/LgtClassLoader") {
            return Ok(Vec::new());
        }
        let loader: Option<Box<dyn ClassInstance>> = jvm
            .get_static_field("net/wie/LgtClassLoader", "instance", "Lnet/wie/LgtClassLoader;")
            .await
            .map_err(|JavaError::JavaException(instance)| WieError::JavaException(Self::class_instance_raw(&*instance)))?;
        let Some(loader) = loader else {
            return Ok(Vec::new());
        };
        let generated_classes: i32 = jvm
            .get_field(&loader, "net/wie/LgtClassLoader", "generatedClasses", "I")
            .await
            .map_err(|JavaError::JavaException(instance)| WieError::JavaException(Self::class_instance_raw(&*instance)))?;

        let mut pointers = Vec::new();
        find_generated_class(definition.core(), generated_classes as u32, |ptr_class| {
            pointers.push(ptr_class);
            Ok(false)
        })?;
        Ok(pointers)
    }

    pub async fn interface_dispatch_table(jvm: &mut Jvm, class_name: &str) -> Result<u32> {
        let class = jvm
            .resolve_class(class_name)
            .await
            .map_err(|JavaError::JavaException(instance)| WieError::JavaException(Self::class_instance_raw(&*instance)))?;
        let definition = class
            .definition
            .as_any()
            .downcast_ref::<JavaClassDefinition>()
            .ok_or_else(|| WieError::FatalError(format!("Unsupported interface class implementation: {class_name}")))?;

        definition.ptr_vtable()
    }

    /// Import `0x64`: the receiver's implementations of `interface_name`'s methods, laid out
    /// like a vtable — word 0 the interface's raw class, word `1 + i` the receiver's target for
    /// the interface's method `i` (the order `virtual_method_index` hands out when a guest links
    /// an interface method). The guest calls word `1 + i` with the receiver in r0, and a zero
    /// word sends it to its own fallback import (`0x40`) instead — so an unimplemented method
    /// stays 0. Evidence: docs/report/0377.
    ///
    /// An interface the title declares itself carries no method list (count 0), so its methods
    /// cannot be named. The compiler already built this table for it, though: the implementing
    /// class's reference cell for that interface is word 0 the interface class, then the class's
    /// targets in interface order — so that cell is the answer.
    pub async fn interface_method_table(core: &mut ArmCore, jvm: &Jvm, receiver_name: &str, interface_name: &str) -> Result<u32> {
        let interface = jvm
            .resolve_class(interface_name)
            .await
            .map_err(|JavaError::JavaException(instance)| WieError::JavaException(Self::class_instance_raw(&*instance)))?;
        let interface = interface
            .definition
            .as_any()
            .downcast_ref::<JavaClassDefinition>()
            .ok_or_else(|| WieError::FatalError(format!("Unsupported interface class implementation: {interface_name}")))?
            .clone();
        if Self::generated_class_pointers(jvm, &interface).await?.contains(&interface.ptr_raw)
            && let Some(cell) = Self::generated_interface_cell(core, jvm, receiver_name, interface.ptr_raw)?
        {
            return Ok(cell);
        }
        let entries = interface.vtable_entries(jvm).await?;
        let ptr_table = JavaVtable::allocate(core, entries.len())?;
        write_generic(core, ptr_table, interface.ptr_raw)?;
        for (index, entry) in entries.iter().enumerate() {
            let target = match &entry.method {
                Some(method) => Self::non_virtual_method_target(jvm, receiver_name, &method.name(), &method.descriptor()).unwrap_or(0),
                None => 0,
            };
            write_generic(core, ptr_table + ((index + 1) * size_of::<u32>()) as u32, target)?;
        }
        Ok(ptr_table)
    }

    /// The receiver's (or nearest superclass's) compiler-generated reference cell whose word 0 is
    /// `ptr_interface`.
    fn generated_interface_cell(core: &ArmCore, jvm: &Jvm, receiver_name: &str, ptr_interface: u32) -> Result<Option<u32>> {
        let mut current_name = Some(String::from(receiver_name));
        while let Some(name) = current_name {
            let Some(class) = jvm.get_class(&name) else {
                return Ok(None);
            };
            if let Some(definition) = class.definition.as_any().downcast_ref::<JavaClassDefinition>() {
                let ptr_references = definition.descriptor()?.ptr_interface_references;
                if ptr_references != 0 {
                    let count: u32 = read_generic(core, ptr_references)?;
                    for index in 0..count {
                        let ptr_cell: u32 = read_generic(core, ptr_references + (index + 1) * size_of::<u32>() as u32)?;
                        if read_generic::<u32, _>(core, ptr_cell)? == ptr_interface {
                            return Ok(Some(ptr_cell));
                        }
                    }
                }
            }
            current_name = class.definition.super_class_name();
        }
        Ok(None)
    }

    pub fn non_virtual_method_target(jvm: &Jvm, class_name: &str, name: &str, descriptor: &str) -> Result<u32> {
        let mut current_name = String::from(class_name);
        loop {
            let class = jvm
                .get_class(&current_name)
                .ok_or_else(|| WieError::FatalError(format!("Class not loaded while linking direct method: {current_name}")))?;
            if let Some(method) = class
                .definition
                .method(name, descriptor, true)
                .or_else(|| class.definition.method(name, descriptor, false))
            {
                let method = method
                    .as_any()
                    .downcast_ref::<JavaMethod>()
                    .ok_or_else(|| WieError::FatalError(format!("Unsupported method implementation for {current_name}.{name}{descriptor}")))?;
                return method.target();
            }

            let Some(parent_name) = class.definition.super_class_name() else {
                return Err(WieError::FatalError(format!(
                    "Unable to resolve non-virtual method {class_name}.{name}{descriptor}"
                )));
            };
            current_name = parent_name;
        }
    }

    pub fn class_getter_targets(jvm: &Jvm, class_name: &str) -> Result<(u32, u32)> {
        let class = jvm
            .get_class(class_name)
            .ok_or_else(|| WieError::FatalError(format!("Class not loaded while linking class getters: {class_name}")))?;
        let definition = class
            .definition
            .as_any()
            .downcast_ref::<JavaClassDefinition>()
            .ok_or_else(|| WieError::FatalError(format!("Unsupported class implementation while linking class getters: {class_name}")))?;
        let descriptor = definition.descriptor()?;
        Ok((descriptor.fn_get_initialized_class, descriptor.fn_get_class))
    }

    pub async fn register_generated_class(
        core: &mut ArmCore,
        jvm: &Jvm,
        ptr_class: u32,
        generated_classes: u32,
        loader: Box<dyn ClassInstance>,
    ) -> Result<Box<dyn ClassInstance>> {
        let mut definition = JavaClassDefinition::from_raw(ptr_class, core);
        // `ptr_class` comes from the guest (`java_register_class`'s SVC argument), and the name is
        // the third hop through guest memory — so it is read fallibly and the error goes to the caller.
        let class_name = definition.try_name()?;
        if let Some(existing) = jvm.get_class(&class_name) {
            if existing
                .definition
                .as_any()
                .downcast_ref::<JavaClassDefinition>()
                .is_some_and(|definition| definition.ptr_raw == ptr_class)
                && definition.descriptor()?.link_state == 3
            {
                return Ok(existing.java_class());
            }
            return Err(wie_util::WieError::FatalError(format!(
                "Class {class_name} is already registered from a different definition"
            )));
        }

        let previous_link_state = definition.descriptor()?.link_state;
        definition.prepare_generated(core, jvm, generated_classes).await?;
        let registered_definition = definition.clone();
        let mut java_class = match jvm.register_class(Box::new(definition), Some(loader)).await {
            Ok(Some(java_class)) => java_class,
            Ok(None) => unreachable!(),
            Err(JavaError::JavaException(instance)) => {
                return Err(wie_util::WieError::JavaException(JavaValueCodec::new(core).object_to_raw(&*instance)));
            }
        };
        registered_definition.bind_class_object_storage(jvm, &mut java_class).await?;
        registered_definition.set_link_state(3)?;

        let fn_link_members = registered_definition.descriptor()?.fn_link_members;
        if fn_link_members != 0
            && let Err(error) = core.run_function::<()>(fn_link_members, &[Self::class_instance_raw(&*java_class)]).await
        {
            registered_definition.set_link_state(previous_link_state)?;
            return Err(error);
        }

        Ok(java_class)
    }
}

// Allocated while the heap is empty, so a full one still has an error to throw.
async fn reserve_out_of_memory_error(jvm: &Jvm) -> jvm::Result<()> {
    let reserved = jvm.new_class("java/lang/OutOfMemoryError", "()V", ()).await?;
    jvm.put_static_field("net/wie/LgtClassLoader", "outOfMemoryError", "Ljava/lang/OutOfMemoryError;", reserved)
        .await
}

async fn reserved_out_of_memory_error(jvm: &Jvm) -> Option<Box<dyn ClassInstance>> {
    if !jvm.has_class("net/wie/LgtClassLoader") {
        return None;
    }
    let reserved: jvm::ClassInstanceRef<()> = jvm
        .get_static_field("net/wie/LgtClassLoader", "outOfMemoryError", "Ljava/lang/OutOfMemoryError;")
        .await
        .ok()?;
    (!reserved.is_null()).then(|| reserved.into())
}

/// The error for a guest object or array that could not be allocated. A full heap throws the
/// `OutOfMemoryError` allocated up front — a Java exception the guest may catch, built without
/// allocating — the way KTF does (`KtfJvmSupport::instantiation_error`). 1b107b96bf4e ran 43
/// minutes into a full heap and the host error built in its place could not be built either; the
/// stand-in it got (`host_error` below) panicked the host as soon as anything read its class.
pub(crate) async fn allocation_error(jvm: &Jvm, core: &ArmCore, kind: &str, error: WieError) -> JavaError {
    if matches!(error, WieError::AllocationFailure)
        && let Some(reserved) = reserved_out_of_memory_error(jvm).await
    {
        return JavaError::JavaException(reserved);
    }
    host_error(jvm, core, "net/wie/WieError", &format!("Failed to instantiate {kind}: {error}")).await
}

/// `Jvm::exception`, built fallibly for errors the JVM glue raises. Building allocates, so on an
/// exhausted heap it fails too; `Jvm::exception` would then unwrap that failure or — through
/// `instantiate`/`instantiate_array` — build another error for it, without end. The second attempt
/// stops the chain instead (see `exception::begin_host_error`).
// ponytail: one state per core, not per thread — an emulated thread switch while an error is being
// built would read another thread's build as a failure; key it by thread if a title shows that.
pub(crate) async fn host_error(jvm: &Jvm, core: &ArmCore, r#type: &str, message: &str) -> JavaError {
    let mut core = core.clone();
    match super::exception::begin_host_error(&mut core) {
        Ok(true) => {}
        Ok(false) => {
            tracing::error!("LGT host error unbuildable, dropped: {type} {message}");
            // Stands in for the error that could not be built. No guest catch sees it: unwind
            // raises a host error first, because the state begin_host_error left stays set. It
            // is a real object, because host code reads it — the address-0 stand-in this used
            // to be panicked the host on its class (1b107b96bf4e, `class_instance.rs` unwrap).
            return JavaError::JavaException(match reserved_out_of_memory_error(jvm).await {
                Some(reserved) => reserved,
                None => Box::new(JavaClassInstance::from_raw(0, &core)),
            });
        }
        Err(_) => return jvm.exception(r#type, message).await,
    }

    let result = async {
        let message = JavaLangString::from_rust_string(jvm, message).await?;
        jvm.new_class(r#type, "(Ljava/lang/String;)V", (message,)).await
    }
    .await;
    let _ = super::exception::end_host_error(&mut core);

    match result {
        Ok(instance) => JavaError::JavaException(instance),
        Err(error) => error,
    }
}

/// Walks the guest's `generatedClasses` table — a last-bucket index followed by one chain head per
/// bucket, each chain linked through `ptr_next_class` — and returns the first class `predicate`
/// accepts. The one copy of this layout: the class loader, interface linking and the vtable
/// fallback all walk it.
pub(crate) fn find_generated_class(core: &ArmCore, generated_classes: u32, mut predicate: impl FnMut(u32) -> Result<bool>) -> Result<Option<u32>> {
    let last_bucket: u32 = read_generic(core, generated_classes)?;
    for bucket in 0..=last_bucket {
        let mut ptr_class: u32 = read_generic(core, generated_classes + size_of::<u32>() as u32 + bucket * size_of::<u32>() as u32)?;
        while ptr_class != 0 {
            if predicate(ptr_class)? {
                return Ok(Some(ptr_class));
            }
            let raw: RawJavaClass = read_generic(core, ptr_class)?;
            let descriptor: RawJavaClassDescriptor = read_generic(core, raw.ptr_descriptor)?;
            ptr_class = descriptor.ptr_next_class;
        }
    }
    Ok(None)
}

#[cfg(test)]
pub(crate) mod tests {
    use alloc::{boxed::Box, string::String as RustString, sync::Arc, vec, vec::Vec};
    use core::{
        mem::{offset_of, size_of},
        sync::atomic::{AtomicBool, AtomicI64, Ordering},
    };

    use jvm::{Array, ClassDefinition, ClassInstance, ClassInstanceRef, JavaValue, Jvm, Method, Result as JvmResult, runtime::JavaLangString};
    use jvm_class_proto::{JavaClassProto, JavaFieldProto, JavaMethodProto};
    use jvm_types::{ClassAccessFlags, FieldAccessFlags, MethodAccessFlags};
    use rustjava_runtime::classes::java::lang::String;
    use wipi_types::lgt::java::{
        LGT_JAVA_CLASS_SUPER_CLASS_IS_NAME, LgtJavaClass as RawJavaClass, LgtJavaClassDescriptor as RawJavaClassDescriptor,
        LgtJavaClassField as RawJavaField, LgtJavaClassInstance as RawJavaClassInstance, LgtJavaClassMethod as RawJavaMethod,
        LgtJavaInterfaceReference as RawJavaInterfaceReference, LgtJavaInterfaceReferences as RawJavaInterfaceReferences,
    };

    use test_utils::TestPlatform;
    use wie_backend::{DefaultTaskRunner, System};
    use wie_core_arm::{Allocator, ArmCore};
    use wie_jvm_support::{JvmImplementation, JvmSupport};
    use wie_util::{ByteRead, ByteWrite, Result, WieError, read_generic, write_generic, write_null_terminated_string_bytes};

    use crate::runtime::java::abi::{CLASS_INITIALIZATION_STATE_FIELD, CLASS_NATIVE_NAME_FIELD, JAVA_ABI, WORD_FIELD_DESCRIPTOR};

    use super::{JavaClassInstance, LgtClassLoader, LgtJvmImplementation, LgtJvmSupport, get_midp_protos, get_wipi_java_protos};

    struct Base;
    struct Child;
    struct DirectJlet;
    struct DeepJlet;

    async fn base_value(_jvm: &Jvm, _context: &mut (), _this: ClassInstanceRef<Base>) -> JvmResult<i32> {
        Ok(1)
    }

    async fn child_value(_jvm: &Jvm, _context: &mut (), _this: ClassInstanceRef<Child>) -> JvmResult<i32> {
        Ok(2)
    }

    async fn jlet_start(_jvm: &Jvm, _context: &mut (), _this: ClassInstanceRef<DirectJlet>, _args: ClassInstanceRef<Array<String>>) -> JvmResult<()> {
        Ok(())
    }

    async fn jlet_pause(_jvm: &Jvm, _context: &mut (), _this: ClassInstanceRef<DirectJlet>) -> JvmResult<()> {
        Ok(())
    }

    static GENERATED_RUN_CALLED: AtomicBool = AtomicBool::new(false);

    async fn generated_run(_jvm: &Jvm, _context: &mut (), _this: ClassInstanceRef<DirectJlet>) -> JvmResult<()> {
        GENERATED_RUN_CALLED.store(true, Ordering::Relaxed);
        Ok(())
    }

    async fn jlet_resume(_jvm: &Jvm, _context: &mut (), _this: ClassInstanceRef<DirectJlet>) -> JvmResult<()> {
        Ok(())
    }

    async fn jlet_destroy(_jvm: &Jvm, _context: &mut (), _this: ClassInstanceRef<DirectJlet>, _unconditional: bool) -> JvmResult<()> {
        Ok(())
    }

    async fn deep_jlet_pause(_jvm: &Jvm, _context: &mut (), _this: ClassInstanceRef<DeepJlet>) -> JvmResult<()> {
        Ok(())
    }

    pub(crate) async fn init_jvm(system: &System) -> Result<(Jvm, ArmCore, LgtJvmImplementation)> {
        let mut core = ArmCore::new(wie_backend::Options {
            enable_gdbserver: false,
            aot: None,
            profile: None,
        })?;
        Allocator::init(&mut core)?;

        let mut context = core.save_context();
        let stack = Allocator::alloc(&mut core, 0x100)?;
        context.sp = stack + 0x100;
        core.restore_context(&context);

        let protos = [get_midp_protos().into(), get_wipi_java_protos().into()];
        let implementation = LgtJvmImplementation::new(&mut core)?;
        let jvm = JvmSupport::new_jvm(system, None, Box::new(protos), &[], implementation.clone()).await?;
        super::guest_roots::install(&jvm, &core);
        let loader_class = implementation
            .define_class_rust(&jvm, LgtClassLoader::as_proto(), Box::new(core.clone()))
            .await
            .unwrap();
        jvm.register_class(loader_class, None).await.unwrap();
        super::reserve_out_of_memory_error(&jvm).await.unwrap();
        Ok((jvm, core, implementation))
    }

    #[test]
    fn virtual_method_appended_to_a_parent_reaches_subclasses_built_before_it() -> Result<()> {
        // 학교가는길: the guest links `Component.getWidth()I` after ShellComponent (and the
        // app classes under it) have taken their copy of Component's table, then dispatches
        // the returned index on a subclass instance. Before this, only Component got the slot,
        // so the subclass answered with the stub it had reserved there.
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, core, _) = init_jvm(&system_clone).await?;
            let parent = "org/kwis/msp/lwc/Component";
            let child = "org/kwis/msp/lwc/ShellComponent";
            jvm.resolve_class(child).await.unwrap();
            let definition = |name: &str| {
                jvm.get_class(name)
                    .unwrap()
                    .definition
                    .as_any()
                    .downcast_ref::<super::JavaClassDefinition>()
                    .unwrap()
                    .clone()
            };
            let child_before = definition(child).vtable_entries(&jvm).await?;

            let index = LgtJvmSupport::virtual_method_index(&jvm, parent, "getWidth", "()I").await? as usize;

            // Not on a slot the subclass already uses — that would silently call something else.
            assert!(
                index >= child_before.len(),
                "index {index} collides with the subclass's {} slots",
                child_before.len()
            );
            // Each class's own answer: ShellComponent overrides getWidth (a shell is its screen),
            // so its slot holds the override and Component's holds the base method.
            for name in [parent, child] {
                let expected = LgtJvmSupport::non_virtual_method_target(&jvm, name, "getWidth", "()I")?;
                let class = definition(name);
                let raw_class: RawJavaClass = read_generic(&core, class.ptr_raw)?;
                let target: u32 = read_generic(&core, raw_class.unk1 + ((index + 1) * size_of::<u32>()) as u32)?;
                assert_eq!(target, expected, "{name} vtable index {index}");
            }
            assert_ne!(
                LgtJvmSupport::non_virtual_method_target(&jvm, parent, "getWidth", "()I")?,
                LgtJvmSupport::non_virtual_method_target(&jvm, child, "getWidth", "()I")?,
                "the subclass slot would prove nothing if it shared the parent's method"
            );
            // The subclass's existing slots are untouched.
            let child_after = definition(child).vtable_entries(&jvm).await?;
            for (slot, (before, after)) in child_before.iter().zip(&child_after).enumerate() {
                assert_eq!(before.target, after.target, "{child} slot {slot} moved");
            }
            // Linking the same method through the subclass finds the propagated slot.
            assert_eq!(LgtJvmSupport::virtual_method_index(&jvm, child, "getWidth", "()I").await? as usize, index);

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// A generated (guest) class `name` extending `parent`, carrying a compiler-built table of
    /// `vtable_count` entries and sitting in a real `LgtClassLoader`'s `generatedClasses` bucket
    /// — but NOT registered with the JVM yet, which is what a guest class the app has not touched
    /// looks like. Every compiled slot is 0 (= inherit the parent's) except `own_slot`, which
    /// holds the class's own `ownValue()I`. Returns the class pointer, the bucket, the loader and
    /// the `ownValue` target.
    async fn seed_unloaded_compiled_subclass(
        jvm: &Jvm,
        core: &mut ArmCore,
        implementation: &LgtJvmImplementation,
        name: &'static str,
        parent: &'static str,
        vtable_count: usize,
        own_slot: Option<usize>,
    ) -> Result<(u32, u32, Box<dyn ClassInstance>, u32)> {
        let class = implementation
            .define_class_rust(
                jvm,
                JavaClassProto {
                    name,
                    parent_class: Some(parent),
                    interfaces: vec![],
                    methods: vec![JavaMethodProto::new("ownValue", "()I", child_value, MethodAccessFlags::PUBLIC)],
                    fields: vec![],
                    access_flags: ClassAccessFlags::PUBLIC,
                },
                Box::new(()),
            )
            .await
            .unwrap();
        let ptr_class = class.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap().ptr_raw;
        let raw_class: RawJavaClass = read_generic(core, ptr_class)?;
        let mut descriptor: RawJavaClassDescriptor = read_generic(core, raw_class.ptr_descriptor)?;
        let own_method: RawJavaMethod = read_generic(core, descriptor.ptr_methods + size_of::<u32>() as u32)?;

        let ptr_vtable = Allocator::alloc(core, ((vtable_count + 1) * size_of::<u32>()) as u32)?;
        core.write_bytes(ptr_vtable, &vec![0; (vtable_count + 1) * size_of::<u32>()])?;
        write_generic(core, ptr_vtable, ptr_class)?;
        if let Some(slot) = own_slot {
            write_generic(core, ptr_vtable + ((slot + 1) * size_of::<u32>()) as u32, own_method.ptr_method)?;
        }

        let ptr_parent_name = Allocator::alloc(core, parent.len() as u32 + 1)?;
        write_null_terminated_string_bytes(core, ptr_parent_name, parent.as_bytes())?;
        descriptor.ptr_super_class = ptr_parent_name;
        descriptor.flags |= LGT_JAVA_CLASS_SUPER_CLASS_IS_NAME;
        descriptor.ptr_vtable = ptr_vtable;
        descriptor.vtable_count = vtable_count as u16;
        write_generic(core, raw_class.ptr_descriptor, descriptor)?;

        let generated_classes = Allocator::alloc(core, 2 * size_of::<u32>() as u32)?;
        write_generic(core, generated_classes, 0u32)?;
        write_generic(core, generated_classes + size_of::<u32>() as u32, ptr_class)?;
        let system_loader: Box<dyn ClassInstance> = jvm
            .invoke_static("java/lang/ClassLoader", "getSystemClassLoader", "()Ljava/lang/ClassLoader;", ())
            .await
            .unwrap();
        let loader: Box<dyn ClassInstance> = jvm
            .new_class(
                "net/wie/LgtClassLoader",
                "(Ljava/lang/ClassLoader;I)V",
                (system_loader, generated_classes as i32),
            )
            .await
            .unwrap();
        assert!(!jvm.has_class(name), "{name} must still be unloaded when the parent method is linked");

        Ok((ptr_class, generated_classes, loader, own_method.ptr_method))
    }

    fn raw_vtable_target(core: &ArmCore, ptr_class: u32, index: usize) -> Result<u32> {
        let raw_class: RawJavaClass = read_generic(core, ptr_class)?;
        read_generic(core, raw_class.unk1 + ((index + 1) * size_of::<u32>()) as u32)
    }

    #[test]
    fn virtual_method_appended_to_a_parent_skips_slots_an_unloaded_compiled_subclass_owns() -> Result<()> {
        // #281's other half: a guest class that is compiled against its parent but not loaded yet
        // keeps ITS OWN indices below its compiled `vtable_count`. If the runtime appends a parent
        // method at the parent's current length, and that length falls inside the subclass's
        // compiled range, the subclass later loads with its own method on that slot — and a
        // guest dispatching the parent method there silently calls the subclass's method.
        // `unloaded_compiled_subclass_vtable_bound` is what moves the index past that range.
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, implementation) = init_jvm(&system_clone).await?;
            let parent = "org/kwis/msp/lwc/Component";
            let child = "net/wie/test/LateCompiledComponent";
            let parent_class = jvm.resolve_class(parent).await.unwrap();
            let parent_definition = parent_class
                .definition
                .as_any()
                .downcast_ref::<super::JavaClassDefinition>()
                .unwrap()
                .clone();
            let parent_len = parent_definition.vtable_entries(&jvm).await?.len();

            // The child's own method sits exactly where a naive append would land.
            let compiled_count = parent_len + 4;
            let (ptr_child, generated_classes, loader, own_target) =
                seed_unloaded_compiled_subclass(&jvm, &mut core, &implementation, child, parent, compiled_count, Some(parent_len)).await?;

            let index = LgtJvmSupport::virtual_method_index(&jvm, parent, "getWidth", "()I").await? as usize;
            assert!(
                index >= compiled_count,
                "index {index} lands inside {child}'s compiled range 0..{compiled_count}"
            );

            LgtJvmSupport::register_generated_class(&mut core, &jvm, ptr_child, generated_classes, loader).await?;
            let expected = LgtJvmSupport::non_virtual_method_target(&jvm, parent, "getWidth", "()I")?;
            assert_eq!(
                raw_vtable_target(&core, ptr_child, parent_len)?,
                own_target,
                "{child} slot {parent_len} lost its own method"
            );
            assert_eq!(raw_vtable_target(&core, ptr_child, index)?, expected, "{child} vtable index {index}");

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    #[test]
    fn interface_method_table_for_a_title_declared_interface_is_the_receivers_reference_cell() -> Result<()> {
        // A title-declared interface has an empty method list, so the vtable-built table named
        // nothing past Object and every interface slot read 0 — the guest then called its own
        // «no method» import 0x40 and died (a16f08d025eb). The receiver's reference cell already
        // is the table: interface class, then the receiver's targets in interface order.
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, implementation) = init_jvm(&system_clone).await?;
            let define = async |name: &'static str, access_flags: ClassAccessFlags| -> Result<u32> {
                let class = implementation
                    .define_class_rust(
                        &jvm,
                        JavaClassProto::<()> {
                            name,
                            parent_class: Some("java/lang/Object"),
                            interfaces: vec![],
                            methods: vec![],
                            fields: vec![],
                            access_flags,
                        },
                        Box::new(()),
                    )
                    .await
                    .unwrap();
                Ok(class.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap().ptr_raw)
            };
            let ptr_interface = define(
                "net/wie/test/IHandler",
                ClassAccessFlags::PUBLIC | ClassAccessFlags::INTERFACE | ClassAccessFlags::ABSTRACT,
            )
            .await?;
            let ptr_receiver = define("net/wie/test/Handler", ClassAccessFlags::PUBLIC).await?;

            let generated_classes = Allocator::alloc(&mut core, 2 * size_of::<u32>() as u32)?;
            write_generic(&mut core, generated_classes, 0u32)?;
            write_generic(&mut core, generated_classes + size_of::<u32>() as u32, ptr_interface)?;
            let system_loader: Box<dyn ClassInstance> = jvm
                .invoke_static("java/lang/ClassLoader", "getSystemClassLoader", "()Ljava/lang/ClassLoader;", ())
                .await
                .unwrap();
            let loader: Box<dyn ClassInstance> = jvm
                .new_class(
                    "net/wie/LgtClassLoader",
                    "(Ljava/lang/ClassLoader;I)V",
                    (system_loader, generated_classes as i32),
                )
                .await
                .unwrap();
            LgtJvmSupport::register_generated_class(&mut core, &jvm, ptr_interface, generated_classes, loader.clone()).await?;

            let cell = Allocator::alloc(&mut core, 3 * size_of::<u32>() as u32)?;
            for (index, word) in [ptr_interface, 0x1111, 0x2222].into_iter().enumerate() {
                write_generic(&mut core, cell + (index * size_of::<u32>()) as u32, word)?;
            }
            let references = Allocator::alloc(&mut core, 2 * size_of::<u32>() as u32)?;
            write_generic(&mut core, references, 1u32)?;
            write_generic(&mut core, references + size_of::<u32>() as u32, cell)?;
            let raw_receiver: RawJavaClass = read_generic(&core, ptr_receiver)?;
            let mut descriptor: RawJavaClassDescriptor = read_generic(&core, raw_receiver.ptr_descriptor)?;
            descriptor.ptr_interface_references = references;
            write_generic(&mut core, raw_receiver.ptr_descriptor, descriptor)?;
            LgtJvmSupport::register_generated_class(&mut core, &jvm, ptr_receiver, generated_classes, loader).await?;

            let table = LgtJvmSupport::interface_method_table(&mut core, &jvm, "net/wie/test/Handler", "net/wie/test/IHandler").await?;
            assert_eq!(table, cell);

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    #[test]
    fn compiled_subclass_loaded_after_a_parent_append_inherits_the_appended_slot() -> Result<()> {
        // The index a parent-method link returns lies past every compiled subclass's
        // `vtable_count` — so a compiled subclass loaded AFTER the link has no compiled slot there.
        // `build_from_compiler_vtable` must carry the parent's tail over, or the guest dispatching
        // that index on the subclass reads past its table.
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, implementation) = init_jvm(&system_clone).await?;
            let parent = "org/kwis/msp/lwc/Component";
            let child = "net/wie/test/LateCompiledComponent";
            let parent_class = jvm.resolve_class(parent).await.unwrap();
            let parent_definition = parent_class
                .definition
                .as_any()
                .downcast_ref::<super::JavaClassDefinition>()
                .unwrap()
                .clone();
            let parent_len = parent_definition.vtable_entries(&jvm).await?.len();

            let (ptr_child, generated_classes, loader, _) =
                seed_unloaded_compiled_subclass(&jvm, &mut core, &implementation, child, parent, parent_len, None).await?;

            let index = LgtJvmSupport::virtual_method_index(&jvm, parent, "getWidth", "()I").await? as usize;
            assert!(index >= parent_len, "index {index} is not an appended slot");

            LgtJvmSupport::register_generated_class(&mut core, &jvm, ptr_child, generated_classes, loader).await?;
            let child_class = jvm.get_class(child).unwrap();
            let child_definition = child_class.definition.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap();
            let child_len = child_definition.descriptor()?.vtable_count as usize;
            assert!(
                child_len > index,
                "{child} was built with {child_len} slots; index {index} is past its table"
            );
            let expected = LgtJvmSupport::non_virtual_method_target(&jvm, parent, "getWidth", "()I")?;
            assert_eq!(raw_vtable_target(&core, ptr_child, index)?, expected, "{child} vtable index {index}");

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    #[test]
    fn test_native_jvm_runtime() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, implementation) = init_jvm(&system_clone).await?;

            let first = JavaLangString::from_rust_string(&jvm, "lgt").await.unwrap();
            let second = JavaLangString::from_rust_string(&jvm, "-native").await.unwrap();
            let combined: Box<dyn ClassInstance> = jvm
                .invoke_virtual(
                    &first,
                    "java/lang/String",
                    "concat",
                    "(Ljava/lang/String;)Ljava/lang/String;",
                    [second.into()],
                )
                .await
                .unwrap();
            assert_eq!(JavaLangString::to_rust_string(&jvm, &combined).await.unwrap(), "lgt-native");
            let invalid_char: JvmResult<u16> = jvm.invoke_virtual(&first, "java/lang/String", "charAt", "(I)C", (i32::MAX,)).await;
            assert!(invalid_char.is_err());

            let date: Box<dyn ClassInstance> = jvm.new_class("java/util/Date", "(J)V", (0x12345678_abcdef01i64,)).await.unwrap();
            let time: i64 = jvm.invoke_virtual(&date, "java/util/Date", "getTime", "()J", ()).await.unwrap();
            assert_eq!(time, 0x12345678_abcdef01);

            let native_date = date.as_any().downcast_ref::<JavaClassInstance>().unwrap();
            let raw_instance: RawJavaClassInstance = read_generic(&core, native_date.ptr_raw)?;
            let ptr_class: u32 = read_generic(&core, raw_instance.ptr_dispatch_table)?;
            assert_eq!(ptr_class, native_date.class()?.ptr_raw);
            assert_eq!(raw_instance.unk1, 0);
            let raw_class: RawJavaClass = read_generic(&core, ptr_class)?;
            assert_eq!(raw_class.unk1, raw_instance.ptr_dispatch_table);
            assert_eq!(raw_class.unk2, 0);
            assert_ne!(raw_instance.ptr_fields, 0);

            let mut shorts = jvm.instantiate_array("S", 10).await.unwrap();
            jvm.store_array(&mut shorts, 0, (0..10i16).collect::<Vec<_>>()).await.unwrap();
            assert_eq!(jvm.load_array::<i16>(&shorts, 5, 4).await.unwrap(), vec![5, 6, 7, 8]);
            let short_instance_raw = LgtJvmSupport::class_instance_raw(&*shorts);
            let short_instance: RawJavaClassInstance = read_generic(&core, short_instance_raw)?;
            let mut short_value = [0; 2];
            core.read_bytes(short_instance.ptr_fields + 6, &mut short_value)?;
            assert_eq!(short_value, 1i16.to_le_bytes());
            let mut short_padding = [0; 4];
            core.read_bytes(short_instance.ptr_fields + 24, &mut short_padding)?;
            assert_eq!(short_padding, [0; 4]);
            let short_array_definition = shorts
                .class_definition()
                .as_any()
                .downcast_ref::<super::JavaArrayClassDefinition>()
                .unwrap()
                .clone();
            let short_descriptor = short_array_definition.class.descriptor()?;
            assert_eq!(read_generic::<u32, _>(&core, short_descriptor.ptr_interface_names)?, 2);
            assert_eq!(
                ClassDefinition::interface_names(&short_array_definition.class),
                vec![RustString::from("java/lang/Cloneable"), RustString::from("java/io/Serializable")]
            );
            let short_raw = short_array_definition.class.raw()?;
            assert_eq!(short_raw.unk1, short_array_definition.class.ptr_vtable()?);
            assert_eq!(short_raw.unk2, 0);

            let long_values = vec![i64::MIN, -1, 0x12345678_9abcdef0, i64::MAX];
            let mut longs = jvm.instantiate_array("J", long_values.len()).await.unwrap();
            jvm.store_array(&mut longs, 0, long_values.clone()).await.unwrap();
            assert_eq!(jvm.load_array::<i64>(&longs, 0, long_values.len()).await.unwrap(), long_values);
            let long_instance_raw = LgtJvmSupport::class_instance_raw(&*longs);
            let long_instance: RawJavaClassInstance = read_generic(&core, long_instance_raw)?;
            let mut long_padding = [0; 4];
            core.read_bytes(long_instance.ptr_fields + 4, &mut long_padding)?;
            assert_eq!(long_padding, [0; 4]);
            let mut first_long = [0; 8];
            core.read_bytes(long_instance.ptr_fields + 8, &mut first_long)?;
            assert_eq!(first_long, i64::MIN.to_le_bytes());
            let mut raw_long = [0; 8];
            longs.as_array_instance().unwrap().raw_buffer().unwrap().read(2, &mut raw_long).unwrap();
            assert_eq!(raw_long, 0x12345678_9abcdef0u64.to_le_bytes());

            let object = JavaLangString::from_rust_string(&jvm, "reference").await.unwrap();
            let expected_identity = object.identity();
            let mut references = jvm.instantiate_array("Ljava/lang/String;", 1).await.unwrap();
            jvm.store_array(&mut references, 0, vec![object]).await.unwrap();
            let loaded: Vec<ClassInstanceRef<String>> = jvm.load_array(&references, 0, 1).await.unwrap();
            assert_eq!(loaded[0].identity(), expected_identity);
            let references_instance_raw = LgtJvmSupport::class_instance_raw(&*references);
            let references_instance: RawJavaClassInstance = read_generic(&core, references_instance_raw)?;
            let mut reference_value = [0; 4];
            core.read_bytes(references_instance.ptr_fields + 4, &mut reference_value)?;
            assert_eq!(u32::from_le_bytes(reference_value), expected_identity as u32);

            let object_definition = jvm
                .resolve_class("java/lang/Object")
                .await
                .unwrap()
                .definition
                .as_any()
                .downcast_ref::<super::JavaClassDefinition>()
                .unwrap()
                .clone();
            let object_methods = object_definition.vtable_entries(&jvm).await?;
            assert_eq!(object_methods[1].method.as_ref().unwrap().name(), "getClass");
            assert_eq!(object_methods[4].method.as_ref().unwrap().name(), "toString");
            let object: Box<dyn ClassInstance> = jvm.new_class("java/lang/Object", "()V", ()).await.unwrap();
            let missing_target: u32 = read_generic(&core, object_definition.ptr_vtable()? + 4)?;
            let error = core
                .run_function::<u32>(missing_target, &[LgtJvmSupport::class_instance_raw(&*object)])
                .await
                .unwrap_err();
            match error {
                WieError::Unimplemented(message) => assert_eq!(message, "java/lang/Object vtable index 0"),
                error => panic!("unexpected missing vtable error: {error}"),
            }

            let string_definition = jvm
                .resolve_class("java/lang/String")
                .await
                .unwrap()
                .definition
                .as_any()
                .downcast_ref::<super::JavaClassDefinition>()
                .unwrap()
                .clone();
            let string_methods = string_definition.vtable_entries(&jvm).await?;
            assert_eq!(string_methods[10].method.as_ref().unwrap().name(), "length");
            assert_eq!(string_methods[11].method.as_ref().unwrap().name(), "charAt");
            assert_eq!(string_methods[14].method.as_ref().unwrap().name(), "getBytes");
            assert_eq!(string_methods[28].method.as_ref().unwrap().name(), "substring");
            for index in [10usize, 11, 14, 28] {
                let target: u32 = read_generic(&core, string_definition.ptr_vtable()? + ((index + 1) * 4) as u32)?;
                assert_eq!(target, string_methods[index].method.as_ref().unwrap().target()?);
            }

            let vector_definition = jvm
                .resolve_class("java/util/Vector")
                .await
                .unwrap()
                .definition
                .as_any()
                .downcast_ref::<super::JavaClassDefinition>()
                .unwrap()
                .clone();
            let vector_methods = vector_definition.vtable_entries(&jvm).await?;
            for (index, name, descriptor) in [
                (15usize, "size", "()I"),
                (23, "elementAt", "(I)Ljava/lang/Object;"),
                (27, "removeElementAt", "(I)V"),
                (28, "insertElementAt", "(Ljava/lang/Object;I)V"),
            ] {
                let method = vector_methods[index].method.as_ref().unwrap();
                assert_eq!((&*method.name(), &*method.descriptor()), (name, descriptor));
                let target: u32 = read_generic(&core, vector_definition.ptr_vtable()? + ((index + 1) * 4) as u32)?;
                assert_eq!(target, method.target()?);
            }

            let reader_definition = jvm
                .resolve_class("java/io/Reader")
                .await
                .unwrap()
                .definition
                .as_any()
                .downcast_ref::<super::JavaClassDefinition>()
                .unwrap()
                .clone();
            let reader_methods = reader_definition.vtable_entries(&jvm).await?;
            for (index, name, descriptor) in [(11usize, "read", "([C)I"), (18, "close", "()V")] {
                let method = reader_methods[index].method.as_ref().unwrap();
                assert_eq!((&*method.name(), &*method.descriptor()), (name, descriptor));
                let target: u32 = read_generic(&core, reader_definition.ptr_vtable()? + ((index + 1) * 4) as u32)?;
                assert_eq!(target, method.target()?);
            }

            let input_stream_reader_definition = jvm
                .resolve_class("java/io/InputStreamReader")
                .await
                .unwrap()
                .definition
                .as_any()
                .downcast_ref::<super::JavaClassDefinition>()
                .unwrap()
                .clone();
            let input_stream_reader_methods = input_stream_reader_definition.vtable_entries(&jvm).await?;
            for (index, name, descriptor) in [(11usize, "read", "([C)I"), (18, "close", "()V")] {
                let method = input_stream_reader_methods[index].method.as_ref().unwrap();
                assert_eq!((&*method.name(), &*method.descriptor()), (name, descriptor));
                let target: u32 = read_generic(&core, input_stream_reader_definition.ptr_vtable()? + ((index + 1) * 4) as u32)?;
                assert_eq!(target, method.target()?);
            }

            let input = b"lgt-reader-data".iter().map(|value| *value as i8).collect::<Vec<_>>();
            let mut input_array = jvm.instantiate_array("B", input.len()).await.unwrap();
            jvm.store_array(&mut input_array, 0, input.clone()).await.unwrap();
            let input_stream: Box<dyn ClassInstance> = jvm.new_class("java/io/ByteArrayInputStream", "([B)V", (input_array,)).await.unwrap();
            let charset = JavaLangString::from_rust_string(&jvm, "UTF-8").await.unwrap();
            let reader: Box<dyn ClassInstance> = jvm
                .new_class(
                    "java/io/InputStreamReader",
                    "(Ljava/io/InputStream;Ljava/lang/String;)V",
                    (input_stream, charset),
                )
                .await
                .unwrap();
            let chars = jvm.instantiate_array("C", input.len()).await.unwrap();
            let read: i32 = jvm
                .invoke_virtual(&reader, "java/io/Reader", "read", "([C)I", (chars.clone(),))
                .await
                .unwrap();
            assert!(read > 0 && read as usize <= input.len());
            assert_eq!(
                jvm.load_array::<u16>(&chars, 0, read as usize).await.unwrap(),
                input[..read as usize].iter().map(|value| *value as u16).collect::<Vec<_>>()
            );

            let base_class = implementation
                .define_class_rust(
                    &jvm,
                    JavaClassProto {
                        name: "net/wie/test/Base",
                        parent_class: Some("java/lang/Object"),
                        interfaces: vec![],
                        methods: vec![JavaMethodProto::new("value", "()I", base_value, MethodAccessFlags::PUBLIC)],
                        fields: vec![],
                        access_flags: ClassAccessFlags::PUBLIC,
                    },
                    Box::new(()),
                )
                .await
                .unwrap();
            let base_definition = base_class.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap().clone();
            let base_descriptor = base_definition.descriptor()?;
            assert_eq!(read_generic::<u32, _>(&core, base_descriptor.ptr_interface_names)?, 0);
            assert!(ClassDefinition::interface_names(&base_definition).is_empty());
            jvm.register_class(base_class, None).await.unwrap();

            let child_class = implementation
                .define_class_rust(
                    &jvm,
                    JavaClassProto {
                        name: "net/wie/test/Child",
                        parent_class: Some("net/wie/test/Base"),
                        interfaces: vec![],
                        methods: vec![JavaMethodProto::new("value", "()I", child_value, MethodAccessFlags::PUBLIC)],
                        fields: vec![],
                        access_flags: ClassAccessFlags::PUBLIC,
                    },
                    Box::new(()),
                )
                .await
                .unwrap();
            jvm.register_class(child_class, None).await.unwrap();

            let child = jvm.instantiate_class("net/wie/test/Child").await.unwrap();
            let value: i32 = jvm.invoke_virtual(&child, "net/wie/test/Base", "value", "()I", ()).await.unwrap();
            assert_eq!(value, 2);

            let interface_class = implementation
                .define_class_rust(
                    &jvm,
                    JavaClassProto {
                        name: "net/wie/test/Interfaces",
                        parent_class: Some("java/lang/Object"),
                        interfaces: vec!["java/lang/Runnable", "java/lang/Cloneable"],
                        methods: vec![],
                        fields: vec![],
                        access_flags: ClassAccessFlags::PUBLIC,
                    },
                    Box::new(()),
                )
                .await
                .unwrap();
            let interface_definition = interface_class.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap().clone();
            let interface_descriptor = interface_definition.descriptor()?;
            assert_eq!(read_generic::<u32, _>(&core, interface_descriptor.ptr_interface_names)?, 2);
            assert_eq!(
                ClassDefinition::interface_names(&interface_definition),
                vec![RustString::from("java/lang/Runnable"), RustString::from("java/lang/Cloneable")]
            );
            let interface_raw = interface_definition.raw()?;
            assert_eq!(interface_raw.unk1, interface_definition.ptr_vtable()?);
            assert_eq!(interface_raw.unk2, 0);

            let direct_jlet_class = implementation
                .define_class_rust(
                    &jvm,
                    JavaClassProto {
                        name: "net/wie/test/DirectJlet",
                        parent_class: Some("org/kwis/msp/lcdui/Jlet"),
                        interfaces: vec![],
                        methods: vec![
                            JavaMethodProto::new("startApp", "([Ljava/lang/String;)V", jlet_start, MethodAccessFlags::PROTECTED),
                            JavaMethodProto::new("pauseApp", "()V", jlet_pause, MethodAccessFlags::PROTECTED),
                            JavaMethodProto::new("resumeApp", "()V", jlet_resume, MethodAccessFlags::PROTECTED),
                            JavaMethodProto::new("destroyApp", "(Z)V", jlet_destroy, MethodAccessFlags::PROTECTED),
                        ],
                        fields: vec![],
                        access_flags: ClassAccessFlags::PUBLIC,
                    },
                    Box::new(()),
                )
                .await
                .unwrap();
            let direct_jlet_definition = direct_jlet_class.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap().clone();
            let direct_jlet_methods = direct_jlet_definition.vtable_entries(&jvm).await?;
            for (index, name, descriptor) in [
                (15usize, "startApp", "([Ljava/lang/String;)V"),
                (16, "pauseApp", "()V"),
                (17, "resumeApp", "()V"),
                (18, "destroyApp", "(Z)V"),
            ] {
                let method = direct_jlet_methods[index].method.as_ref().unwrap();
                assert_eq!((&*method.name(), &*method.descriptor()), (name, descriptor));
                let target: u32 = read_generic(&core, direct_jlet_definition.ptr_vtable()? + ((index + 1) * 4) as u32)?;
                assert_eq!(target, method.target()?);
            }
            jvm.register_class(direct_jlet_class, None).await.unwrap();

            let deep_jlet_class = implementation
                .define_class_rust(
                    &jvm,
                    JavaClassProto {
                        name: "net/wie/test/DeepJlet",
                        parent_class: Some("net/wie/test/DirectJlet"),
                        interfaces: vec![],
                        methods: vec![JavaMethodProto::new("pauseApp", "()V", deep_jlet_pause, MethodAccessFlags::PROTECTED)],
                        fields: vec![],
                        access_flags: ClassAccessFlags::PUBLIC,
                    },
                    Box::new(()),
                )
                .await
                .unwrap();
            let deep_jlet_definition = deep_jlet_class.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap().clone();
            let deep_jlet_methods = deep_jlet_definition.vtable_entries(&jvm).await?;
            assert_eq!(deep_jlet_methods[16].method.as_ref().unwrap().name(), "pauseApp");
            assert_ne!(
                deep_jlet_methods[16].method.as_ref().unwrap().target()?,
                direct_jlet_methods[16].method.as_ref().unwrap().target()?
            );
            for index in [15usize, 17, 18] {
                assert_eq!(
                    deep_jlet_methods[index].method.as_ref().unwrap().target()?,
                    direct_jlet_methods[index].method.as_ref().unwrap().target()?
                );
            }
            for (offset, method) in deep_jlet_methods[15..=18].iter().enumerate() {
                let index = offset + 15;
                let target: u32 = read_generic(&core, deep_jlet_definition.ptr_vtable()? + ((index + 1) * 4) as u32)?;
                assert_eq!(target, method.method.as_ref().unwrap().target()?);
            }

            let static_class = implementation
                .define_class_rust(
                    &jvm,
                    JavaClassProto {
                        name: "net/wie/test/StaticStorage",
                        parent_class: Some("java/lang/Object"),
                        interfaces: vec![],
                        methods: vec![],
                        fields: vec![
                            JavaFieldProto::new("word", "I", FieldAccessFlags::PRIVATE | FieldAccessFlags::STATIC),
                            JavaFieldProto::new("wide", "J", FieldAccessFlags::PRIVATE | FieldAccessFlags::STATIC),
                            JavaFieldProto::new("reference", "Ljava/lang/String;", FieldAccessFlags::PRIVATE | FieldAccessFlags::STATIC),
                        ],
                        access_flags: ClassAccessFlags::PUBLIC,
                    },
                    Box::new(()),
                )
                .await
                .unwrap();
            let mut static_definition = static_class.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap().clone();
            let word_field = ClassDefinition::field(&static_definition, "word", "I", true).unwrap();
            let wide_field = ClassDefinition::field(&static_definition, "wide", "J", true).unwrap();
            let reference_field = ClassDefinition::field(&static_definition, "reference", "Ljava/lang/String;", true).unwrap();
            let reference_raw = first.as_any().downcast_ref::<JavaClassInstance>().unwrap().ptr_raw;
            static_definition.put_static_field(&*word_field, JavaValue::Int(0x1234_5678)).unwrap();
            static_definition
                .put_static_field(&*wide_field, JavaValue::Long(0x1234_5678_9abc_def0))
                .unwrap();
            static_definition
                .put_static_field(&*reference_field, JavaValue::Object(Some(first.clone())))
                .unwrap();

            let descriptor = static_definition.descriptor()?;
            assert_ne!(descriptor.fn_get_class, 0);
            assert_ne!(descriptor.fn_get_initialized_class, 0);
            let java_class = jvm.register_class(static_class, None).await.unwrap().unwrap();
            let java_class_instance = java_class.as_any().downcast_ref::<JavaClassInstance>().unwrap();
            let java_class_raw = java_class_instance.ptr_raw;
            let class_fields = java_class_instance.ptr_fields()?;
            let static_fields = static_definition.ptr_static_fields()?;

            let class_object: u32 = core.run_function(descriptor.fn_get_class, &[]).await?;
            assert_eq!(class_object, java_class_raw);
            assert_eq!(static_fields, java_class_instance.ptr_fields()? + 0x14);
            assert_eq!(read_generic::<u32, _>(&core, static_fields)?, 0x1234_5678);
            // 놈3 0x1cc7a/0x1cc7c: AOT code stores a static `long`'s high word in the named slot
            // and the low word in the next one — the same order as instance fields.
            assert_eq!(read_generic::<u32, _>(&core, static_fields + 4)?, 0x1234_5678);
            assert_eq!(read_generic::<u32, _>(&core, static_fields + 8)?, 0x9abc_def0);
            assert_eq!(read_generic::<u32, _>(&core, static_fields + 12)?, reference_raw);

            static_definition.put_static_field(&*word_field, JavaValue::Int(0x7654_3210)).unwrap();
            assert_eq!(read_generic::<u32, _>(&core, static_fields)?, 0x7654_3210);
            write_generic(&mut core, static_fields + 4, 0x0123_4567u32)?;
            write_generic(&mut core, static_fields + 8, 0x89ab_cdefu32)?;
            assert_eq!(
                i64::from(static_definition.get_static_field(&*wide_field).unwrap()),
                0x0123_4567_89ab_cdef
            );
            let guest_reference = JavaLangString::from_rust_string(&jvm, "guest-reference").await.unwrap();
            let guest_reference_raw = guest_reference.as_any().downcast_ref::<JavaClassInstance>().unwrap().ptr_raw;
            write_generic(&mut core, static_fields + 12, guest_reference_raw)?;
            let JavaValue::Object(Some(loaded_reference)) = static_definition.get_static_field(&*reference_field).unwrap() else {
                panic!("expected static reference field")
            };
            assert_eq!(loaded_reference.identity(), guest_reference.identity());

            let initialized_class_object: u32 = core.run_function(descriptor.fn_get_initialized_class, &[]).await?;
            assert_eq!(initialized_class_object, class_object);
            assert_ne!(java_class_instance.ptr_fields()?, class_fields);
            let native_name: i32 = jvm
                .get_field(&java_class, "java/lang/Class", CLASS_NATIVE_NAME_FIELD, WORD_FIELD_DESCRIPTOR)
                .await
                .unwrap();
            let initialization_state: i32 = jvm
                .get_field(&java_class, "java/lang/Class", CLASS_INITIALIZATION_STATE_FIELD, WORD_FIELD_DESCRIPTOR)
                .await
                .unwrap();
            assert_eq!(native_name as u32, descriptor.ptr_name);
            assert_eq!(initialization_state, 5);
            let class_definition = java_class.class_definition();
            let native_name_field = ClassDefinition::field(&*class_definition, CLASS_NATIVE_NAME_FIELD, WORD_FIELD_DESCRIPTOR, false).unwrap();
            let initialization_state_field =
                ClassDefinition::field(&*class_definition, CLASS_INITIALIZATION_STATE_FIELD, WORD_FIELD_DESCRIPTOR, false).unwrap();
            assert_eq!(native_name_field.as_any().downcast_ref::<super::JavaField>().unwrap().word_index()?, 2);
            assert_eq!(
                initialization_state_field
                    .as_any()
                    .downcast_ref::<super::JavaField>()
                    .unwrap()
                    .word_index()?,
                4
            );
            // Guest static-field accessors test word 0's low halfword for 0x2000 and, when set, take
            // the statics base from `[[word 2]+8]+0x4c` (lgt_java_abi.toml, java/lang/Class). RustJava's
            // own Class fields must therefore stay off word 0, which stays zero.
            let block_word_0: u32 = read_generic(&core, java_class_instance.ptr_fields()?)?;
            assert_eq!(block_word_0, 0);
            for (name, descriptor, word_index) in [("classLoader", "Ljava/lang/ClassLoader;", 1), ("nameBytes", "[B", 3)] {
                let field = ClassDefinition::field(&*class_definition, name, descriptor, false).unwrap();
                assert_eq!(field.as_any().downcast_ref::<super::JavaField>().unwrap().word_index()?, word_index);
            }
            let class_object_again: u32 = core.run_function(descriptor.fn_get_class, &[]).await?;
            assert_eq!(class_object_again, class_object);
            let initialization_state: i32 = jvm
                .get_field(&java_class, "java/lang/Class", CLASS_INITIALIZATION_STATE_FIELD, WORD_FIELD_DESCRIPTOR)
                .await
                .unwrap();
            assert_eq!(initialization_state, 5);

            let static_child_class = implementation
                .define_class_rust(
                    &jvm,
                    JavaClassProto {
                        name: "net/wie/test/StaticStorageChild",
                        parent_class: Some("net/wie/test/StaticStorage"),
                        interfaces: vec![],
                        methods: vec![],
                        fields: vec![JavaFieldProto::new("word", "I", FieldAccessFlags::PRIVATE | FieldAccessFlags::STATIC)],
                        access_flags: ClassAccessFlags::PUBLIC,
                    },
                    Box::new(()),
                )
                .await
                .unwrap();
            let mut static_child_definition = static_child_class.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap().clone();
            let child_word_field = ClassDefinition::field(&static_child_definition, "word", "I", true).unwrap();
            static_child_definition
                .put_static_field(&*child_word_field, JavaValue::Int(0x1071))
                .unwrap();
            let JavaValue::Object(Some(inherited_reference)) = static_child_definition.get_static_field(&*reference_field).unwrap() else {
                panic!("expected inherited static reference field")
            };
            assert_eq!(inherited_reference.identity(), guest_reference.identity());

            write_generic(&mut core, static_fields, guest_reference_raw)?;
            static_child_definition.put_static_field(&*child_word_field, JavaValue::Int(4)).unwrap();
            let static_reference_field = ClassDefinition::fields(&static_definition)
                .into_iter()
                .find(|field| {
                    field
                        .as_any()
                        .downcast_ref::<super::JavaStaticReferenceField>()
                        .is_some_and(|field| field.word_index == 0)
                })
                .unwrap();
            let JavaValue::Object(Some(inherited_reference)) = static_child_definition.get_static_field(&*static_reference_field).unwrap() else {
                panic!("expected inherited untyped static reference")
            };
            assert_eq!(inherited_reference.identity(), guest_reference.identity());

            let short_class = jvm.get_class(&ClassDefinition::name(&short_array_definition.class)).unwrap();
            let short_java_class = short_class.java_class();
            let short_java_class_raw = LgtJvmSupport::class_instance_raw(&*short_java_class);
            let short_class_object: u32 = core.run_function(short_descriptor.fn_get_class, &[]).await?;
            assert_eq!(short_class_object, short_java_class_raw);
            let short_initialized_class: u32 = core.run_function(short_descriptor.fn_get_initialized_class, &[]).await?;
            assert_eq!(short_initialized_class, short_class_object);
            let initialization_state: i32 = jvm
                .get_field(
                    &short_java_class,
                    "java/lang/Class",
                    CLASS_INITIALIZATION_STATE_FIELD,
                    WORD_FIELD_DESCRIPTOR,
                )
                .await
                .unwrap();
            assert_eq!(initialization_state, 5);

            let field_parent = implementation
                .define_class_rust(
                    &jvm,
                    JavaClassProto {
                        name: "net/wie/test/FieldParent",
                        parent_class: Some("java/lang/Object"),
                        interfaces: vec![],
                        methods: vec![],
                        fields: vec![
                            JavaFieldProto::new("f0", "I", FieldAccessFlags::PRIVATE),
                            JavaFieldProto::new("f1", "I", FieldAccessFlags::PRIVATE),
                            JavaFieldProto::new("f2", "I", FieldAccessFlags::PRIVATE),
                            JavaFieldProto::new("f3", "I", FieldAccessFlags::PRIVATE),
                            JavaFieldProto::new("f4", "I", FieldAccessFlags::PRIVATE),
                            JavaFieldProto::new("f5", "I", FieldAccessFlags::PRIVATE),
                        ],
                        access_flags: ClassAccessFlags::PUBLIC,
                    },
                    Box::new(()),
                )
                .await
                .unwrap();
            jvm.register_class(field_parent, None).await.unwrap();
            let field_child = implementation
                .define_class_rust(
                    &jvm,
                    JavaClassProto {
                        name: "net/wie/test/FieldChild",
                        parent_class: Some("net/wie/test/FieldParent"),
                        interfaces: vec![],
                        methods: vec![],
                        fields: vec![
                            JavaFieldProto::new("own0", "I", FieldAccessFlags::PRIVATE),
                            JavaFieldProto::new("own1", "I", FieldAccessFlags::PRIVATE),
                            JavaFieldProto::new("static0", "I", FieldAccessFlags::PRIVATE | FieldAccessFlags::STATIC),
                        ],
                        access_flags: ClassAccessFlags::PUBLIC,
                    },
                    Box::new(()),
                )
                .await
                .unwrap();
            let field_child_definition = field_child.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap().clone();
            assert_eq!(field_child_definition.instance_field_word_count()?, 8);
            let own0 = ClassDefinition::field(&field_child_definition, "own0", "I", false).unwrap();
            let own1 = ClassDefinition::field(&field_child_definition, "own1", "I", false).unwrap();
            let static0 = ClassDefinition::field(&field_child_definition, "static0", "I", true).unwrap();
            let own0 = own0.as_any().downcast_ref::<super::JavaField>().unwrap();
            let own1 = own1.as_any().downcast_ref::<super::JavaField>().unwrap();
            let static0 = static0.as_any().downcast_ref::<super::JavaField>().unwrap();
            assert_eq!(own0.word_index()?, 6);
            assert_eq!(own1.word_index()?, 7);
            write_generic(&mut core, own0.ptr_raw + offset_of!(RawJavaField, word_index) as u32, 0u32)?;
            write_generic(&mut core, own1.ptr_raw + offset_of!(RawJavaField, word_index) as u32, 1u32)?;
            field_child_definition.patch_declared_instance_field_word_indices()?;
            field_child_definition.patch_declared_instance_field_word_indices()?;
            assert_eq!(own0.word_index()?, 6);
            assert_eq!(own1.word_index()?, 7);
            assert_eq!(static0.word_index()?, 0);

            let mut field_child_instance: Box<dyn ClassInstance> = Box::new(JavaClassInstance::new(&mut core, &field_child_definition)?);
            let ptr_fields = field_child_instance.as_any().downcast_ref::<JavaClassInstance>().unwrap().ptr_fields()?;
            // Through the field itself: this class is never registered with the JVM, so it has no name to resolve.
            field_child_instance.put_field(own0, JavaValue::Int(0x1234_5678)).unwrap();
            assert_eq!(read_generic::<u32, _>(&core, ptr_fields + 6 * size_of::<u32>() as u32)?, 0x1234_5678);
            write_generic(&mut core, ptr_fields + 7 * size_of::<u32>() as u32, 0x7654_3210u32)?;
            let own1: i32 = field_child_instance.get_field(own1).unwrap().into();
            assert_eq!(own1, 0x7654_3210);

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    // 레전드오브마스터 0x91f30/0x91f34: AOT code stores a `long` field's high word in the named
    // slot and the low word in the next one. The host must use the same order.
    #[test]
    fn wide_instance_field_is_stored_high_word_first() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, implementation) = init_jvm(&system_clone).await?;
            let class = implementation
                .define_class_rust(
                    &jvm,
                    JavaClassProto::<()> {
                        name: "net/wie/test/WideOrder",
                        parent_class: Some("java/lang/Object"),
                        interfaces: vec![],
                        methods: vec![],
                        fields: vec![
                            JavaFieldProto::new("j", "J", FieldAccessFlags::PRIVATE),
                            JavaFieldProto::new("d", "D", FieldAccessFlags::PRIVATE),
                        ],
                        access_flags: ClassAccessFlags::PUBLIC,
                    },
                    Box::new(()),
                )
                .await
                .unwrap();
            let definition = class.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap().clone();
            let word = |name: &str, descriptor: &str| {
                let field = ClassDefinition::field(&definition, name, descriptor, false).unwrap();
                field.as_any().downcast_ref::<super::JavaField>().unwrap().word_index().unwrap()
            };
            let (j, d) = (word("j", "J"), word("d", "D"));
            let mut instance: Box<dyn ClassInstance> = Box::new(JavaClassInstance::new(&mut core, &definition)?);
            let ptr_fields = instance.as_any().downcast_ref::<JavaClassInstance>().unwrap().ptr_fields()?;
            let slot = |index: u32| ptr_fields + index * size_of::<u32>() as u32;

            // Host write → guest view.
            // Through the field itself: this class is never registered with the JVM, so it has no name to resolve.
            let field = |name: &str, descriptor: &str| ClassDefinition::field(&definition, name, descriptor, false).unwrap();
            instance.put_field(&*field("j", "J"), JavaValue::Long(0x0123_4567_89ab_cdefi64)).unwrap();
            assert_eq!(read_generic::<u32, _>(&core, slot(j))?, 0x0123_4567);
            assert_eq!(read_generic::<u32, _>(&core, slot(j + 1))?, 0x89ab_cdef);
            instance.put_field(&*field("d", "D"), JavaValue::Double(1.5)).unwrap();
            assert_eq!(read_generic::<u32, _>(&core, slot(d))?, (1.5f64.to_bits() >> 32) as u32);
            assert_eq!(read_generic::<u32, _>(&core, slot(d + 1))?, 1.5f64.to_bits() as u32);

            // Guest write (high, then low) → host view.
            write_generic(&mut core, slot(j), 0x7654_3210u32)?;
            write_generic(&mut core, slot(j + 1), 0xfedc_ba98u32)?;
            let value: i64 = instance.get_field(&*field("j", "J")).unwrap().into();
            assert_eq!(value as u64, 0x7654_3210_fedc_ba98);

            // Host round trip, as every Rust-declared field is used.
            instance.put_field(&*field("d", "D"), JavaValue::Double(-2.25)).unwrap();
            let value: f64 = instance.get_field(&*field("d", "D")).unwrap().into();
            assert_eq!(value, -2.25);

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    struct GuestTask;

    static GUEST_TASK_SEEN: AtomicI64 = AtomicI64::new(-1);
    static GUEST_TASK_OWN: AtomicI64 = AtomicI64::new(-1);

    async fn guest_task_init(jvm: &Jvm, _context: &mut (), this: ClassInstanceRef<GuestTask>) -> JvmResult<()> {
        jvm.invoke_special(&this, "java/util/TimerTask", "<init>", "()V", ()).await
    }

    // Records what scheduledExecutionTime() and the task's own field read from inside run() —
    // the moment 학교가는길's c.run() found its field overwritten.
    async fn guest_task_run(jvm: &Jvm, _context: &mut (), this: ClassInstanceRef<GuestTask>) -> JvmResult<()> {
        let time: i64 = jvm
            .invoke_virtual(&this, "java/util/TimerTask", "scheduledExecutionTime", "()J", ())
            .await?;
        let own: i32 = jvm.get_field(&this, "net/wie/test/GuestTask", "own", "I").await?;
        GUEST_TASK_OWN.store(own.into(), Ordering::Relaxed);
        GUEST_TASK_SEEN.store(time, Ordering::Relaxed);
        Ok(())
    }

    // 학교가는길 (docs/report/0296 ⑴-c): the phone's TimerTask is six words, so a guest subclass's own
    // field sits at word 6. rustjava's TimerTask carried lastScheduledExecutionTime J as words 6-7,
    // and the Timer thread overwrote that field and one word past the instance on every tick.
    // Dropping the `host_field` row in data/lgt_java_abi.toml turns every assertion here red.
    #[test]
    fn timer_task_keeps_the_phone_layout_and_scheduled_execution_time() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, core, implementation) = init_jvm(&system_clone).await?;
            jvm.resolve_class("java/util/TimerTask").await.unwrap();
            let timer_task = jvm.get_class("java/util/TimerTask").unwrap().definition;
            let timer_task = timer_task.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap();
            assert_eq!(timer_task.instance_field_word_count()?, 6);

            let class = implementation
                .define_class_rust(
                    &jvm,
                    JavaClassProto {
                        name: "net/wie/test/GuestTask",
                        parent_class: Some("java/util/TimerTask"),
                        interfaces: vec![],
                        methods: vec![
                            JavaMethodProto::new("<init>", "()V", guest_task_init, MethodAccessFlags::PUBLIC),
                            JavaMethodProto::new("run", "()V", guest_task_run, MethodAccessFlags::PUBLIC),
                        ],
                        fields: vec![JavaFieldProto::new("own", "I", FieldAccessFlags::PRIVATE)],
                        access_flags: ClassAccessFlags::PUBLIC,
                    },
                    Box::new(()),
                )
                .await
                .unwrap();
            jvm.register_class(class, None).await.unwrap();
            let mut task = jvm.new_class("net/wie/test/GuestTask", "()V", ()).await.unwrap();
            let definition = jvm.get_class("net/wie/test/GuestTask").unwrap().definition;
            let definition = definition.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap();
            assert_eq!(definition.instance_field_word_count()?, 7);

            // Words 0..=7: the whole instance plus the first word past it.
            let ptr_fields = task.as_any().downcast_ref::<JavaClassInstance>().unwrap().ptr_fields()?;
            let words = || {
                (0..8)
                    .map(|index| read_generic::<u32, _>(&core, ptr_fields + index * 4))
                    .collect::<Result<Vec<_>>>()
            };
            jvm.put_field(&mut task, "net/wie/test/GuestTask", "own", "I", 0x1234_5678i32)
                .await
                .unwrap();
            let before = words()?;
            assert_eq!(before[6], 0x1234_5678);

            // The exact write the Timer thread makes each tick (value = the measured one).
            jvm.put_field(&mut task, "java/util/TimerTask", "lastScheduledExecutionTime", "J", 1790431442004i64)
                .await
                .unwrap();
            assert_eq!(words()?, before, "host field wrote into or past the instance");
            let time: i64 = jvm
                .invoke_virtual(&task, "java/util/TimerTask", "scheduledExecutionTime", "()J", ())
                .await
                .unwrap();
            assert_eq!(time, 1790431442004);

            // A fresh instance has not run yet: 0, not a neighbour's value.
            let fresh = jvm.new_class("net/wie/test/GuestTask", "()V", ()).await.unwrap();
            let time: i64 = jvm
                .invoke_virtual(&fresh, "java/util/TimerTask", "scheduledExecutionTime", "()J", ())
                .await
                .unwrap();
            assert_eq!(time, 0);

            // End to end through the real Timer thread: run() sees the time it was scheduled for.
            let timer = jvm.new_class("java/util/Timer", "()V", ()).await.unwrap();
            let _: () = jvm
                .invoke_virtual(&timer, "java/util/Timer", "schedule", "(Ljava/util/TimerTask;J)V", (fresh.clone(), 0i64))
                .await
                .unwrap();
            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        for _ in 0..100_000 {
            if done.load(Ordering::Relaxed) && GUEST_TASK_SEEN.load(Ordering::Relaxed) != -1 {
                break;
            }
            system.tick()?;
        }
        assert!(GUEST_TASK_SEEN.load(Ordering::Relaxed) > 0, "the Timer thread never ran the task");
        assert_eq!(GUEST_TASK_OWN.load(Ordering::Relaxed), 0);

        Ok(())
    }

    // 1eaa92092bee: the superclass failed to resolve and JavaClassDefinition::new unwrapped it.
    #[test]
    fn define_class_rust_rethrows_an_unresolvable_superclass() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, _core, implementation) = init_jvm(&system_clone).await?;
            let result = implementation
                .define_class_rust(
                    &jvm,
                    JavaClassProto {
                        name: "net/wie/test/Orphan",
                        parent_class: Some("net/wie/test/NoSuchParent"),
                        interfaces: vec![],
                        methods: vec![],
                        fields: vec![],
                        access_flags: ClassAccessFlags::PUBLIC,
                    },
                    Box::new(()),
                )
                .await;
            assert!(result.is_err());

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    struct GuestThread;

    async fn guest_thread_init(jvm: &Jvm, _context: &mut (), this: ClassInstanceRef<GuestThread>) -> JvmResult<()> {
        jvm.invoke_special(&this, "java/lang/Thread", "<init>", "()V", ()).await
    }

    // The phone's Thread is four words (id J · target · name); rustjava's added five primitives at
    // words 4–8, so Thread.<init> wrote a guest subclass's own words and past the instance, and the
    // collector panicked on the neighbour it zeroed (a16f08d025eb). Dropping the `host_field` rows
    // for java/lang/Thread in data/lgt_java_abi.toml turns this red.
    #[test]
    fn thread_keeps_the_phone_layout() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, core, implementation) = init_jvm(&system_clone).await?;
            jvm.resolve_class("java/lang/Thread").await.unwrap();
            let thread = jvm.get_class("java/lang/Thread").unwrap().definition;
            let thread = thread.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap();
            assert_eq!(thread.instance_field_word_count()?, 4);

            let class = implementation
                .define_class_rust(
                    &jvm,
                    JavaClassProto {
                        name: "net/wie/test/GuestThread",
                        parent_class: Some("java/lang/Thread"),
                        interfaces: vec![],
                        methods: vec![JavaMethodProto::new("<init>", "()V", guest_thread_init, MethodAccessFlags::PUBLIC)],
                        fields: vec![JavaFieldProto::new("own", "I", FieldAccessFlags::PRIVATE)],
                        access_flags: ClassAccessFlags::PUBLIC,
                    },
                    Box::new(()),
                )
                .await
                .unwrap();
            jvm.register_class(class, None).await.unwrap();

            // Allocate, mark word 4 (own) and word 5 (past the instance), then run Thread.<init>.
            let definition = jvm.get_class("net/wie/test/GuestThread").unwrap().definition;
            let mut instance = jvm.instantiate_class("net/wie/test/GuestThread").await.unwrap();
            assert_eq!(
                definition
                    .as_any()
                    .downcast_ref::<super::JavaClassDefinition>()
                    .unwrap()
                    .instance_field_word_count()?,
                5
            );
            let ptr_fields = instance.as_any().downcast_ref::<JavaClassInstance>().unwrap().ptr_fields()?;
            jvm.put_field(&mut instance, "net/wie/test/GuestThread", "own", "I", 0x1234_5678i32)
                .await
                .unwrap();
            let past = read_generic::<u32, _>(&core, ptr_fields + 5 * 4)?;
            let _: () = jvm
                .invoke_special(&instance, "net/wie/test/GuestThread", "<init>", "()V", ())
                .await
                .unwrap();
            assert_eq!(
                read_generic::<u32, _>(&core, ptr_fields + 4 * 4)?,
                0x1234_5678,
                "Thread.<init> wrote the subclass's own word"
            );
            assert_eq!(
                read_generic::<u32, _>(&core, ptr_fields + 5 * 4)?,
                past,
                "Thread.<init> wrote past the instance"
            );

            let _: () = jvm
                .invoke_virtual(&instance, "java/lang/Thread", "setPriority", "(I)V", (7,))
                .await
                .unwrap();
            let priority: i32 = jvm.invoke_virtual(&instance, "java/lang/Thread", "getPriority", "()I", ()).await.unwrap();
            assert_eq!(priority, 7);

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// A guest class whose name string cannot be read must come back as an error, not a panic.
    ///
    /// `register_generated_class` is reached from `java_register_class` with a class pointer
    /// taken from an SVC argument. That function reads the class and its descriptor with `?`,
    /// but the third hop — the descriptor's `ptr_name` — went through the infallible
    /// `ClassDefinition::name`, so an unreadable name killed the host. The address is the one
    /// 놈3 produced (unmapped in every LGT region). Not observed in the corpus; this pins the
    /// contract the function's `Result` already promised. Restoring `name()` turns it into a panic.
    #[test]
    fn register_generated_class_reports_an_unreadable_class_name() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, _) = init_jvm(&system_clone).await?;

            let ptr_descriptor = Allocator::alloc(&mut core, size_of::<RawJavaClassDescriptor>() as u32)?;
            core.write_bytes(ptr_descriptor, &[0; size_of::<RawJavaClassDescriptor>()])?;
            write_generic(
                &mut core,
                ptr_descriptor + offset_of!(RawJavaClassDescriptor, ptr_name) as u32,
                0x104c_02b4u32,
            )?;
            let ptr_class = Allocator::alloc(&mut core, size_of::<RawJavaClass>() as u32)?;
            core.write_bytes(ptr_class, &[0; size_of::<RawJavaClass>()])?;
            write_generic(&mut core, ptr_class + offset_of!(RawJavaClass, ptr_descriptor) as u32, ptr_descriptor)?;

            let loader: Box<dyn ClassInstance> = jvm
                .invoke_static("java/lang/ClassLoader", "getSystemClassLoader", "()Ljava/lang/ClassLoader;", ())
                .await
                .unwrap();
            let generated_classes = Allocator::alloc(&mut core, size_of::<u32>() as u32)?;
            write_generic(&mut core, generated_classes, 0u32)?;

            let result = LgtJvmSupport::register_generated_class(&mut core, &jvm, ptr_class, generated_classes, loader).await;
            assert!(
                matches!(result, Err(WieError::InvalidMemoryAccess(0x104c_02b4))),
                "an unreadable guest class name must be an error carrying its address"
            );

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    #[test]
    fn test_generated_jlet_wrapper_overrides_use_confirmed_indices() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, implementation) = init_jvm(&system_clone).await?;
            let generated_entry = implementation
                .define_class_rust(
                    &jvm,
                    JavaClassProto {
                        name: "net/wie/test/GeneratedJletEntry",
                        parent_class: Some("org/kwis/msp/lcdui/JletWrapper"),
                        interfaces: vec![],
                        methods: vec![
                            JavaMethodProto::new("startApp", "([Ljava/lang/String;)V", jlet_start, MethodAccessFlags::PROTECTED),
                            JavaMethodProto::new("pauseApp", "()V", jlet_pause, MethodAccessFlags::PROTECTED),
                            JavaMethodProto::new("resumeApp", "()V", jlet_resume, MethodAccessFlags::PROTECTED),
                            JavaMethodProto::new("destroyApp", "(Z)V", jlet_destroy, MethodAccessFlags::PROTECTED),
                        ],
                        fields: vec![],
                        access_flags: ClassAccessFlags::PUBLIC,
                    },
                    Box::new(()),
                )
                .await
                .unwrap();
            let generated_definition = generated_entry.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap();
            let ptr_entry = generated_definition.ptr_raw;
            let ptr_parent_name = Allocator::alloc(&mut core, "org/kwis/msp/lcdui/JletWrapper".len() as u32 + 1)?;
            write_null_terminated_string_bytes(&mut core, ptr_parent_name, b"org/kwis/msp/lcdui/JletWrapper")?;
            let raw_class: RawJavaClass = read_generic(&core, ptr_entry)?;
            let mut descriptor: RawJavaClassDescriptor = read_generic(&core, raw_class.ptr_descriptor)?;
            descriptor.ptr_super_class = ptr_parent_name;
            descriptor.flags |= LGT_JAVA_CLASS_SUPER_CLASS_IS_NAME;
            write_generic(&mut core, raw_class.ptr_descriptor, descriptor)?;

            let loader: Box<dyn ClassInstance> = jvm
                .invoke_static("java/lang/ClassLoader", "getSystemClassLoader", "()Ljava/lang/ClassLoader;", ())
                .await
                .unwrap();
            let generated_classes = Allocator::alloc(&mut core, 2 * size_of::<u32>() as u32)?;
            write_generic(&mut core, generated_classes, 0u32)?;
            write_generic(&mut core, generated_classes + size_of::<u32>() as u32, ptr_entry)?;
            LgtJvmSupport::register_generated_class(&mut core, &jvm, ptr_entry, generated_classes, loader).await?;

            let definition = jvm
                .get_class("net/wie/test/GeneratedJletEntry")
                .unwrap()
                .definition
                .as_any()
                .downcast_ref::<super::JavaClassDefinition>()
                .unwrap()
                .clone();
            let descriptor = definition.descriptor()?;
            let parent_class = jvm.get_class("org/kwis/msp/lcdui/JletWrapper").unwrap();
            let parent = parent_class.definition.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap();
            assert_eq!(descriptor.ptr_super_class, parent.ptr_raw);
            assert_eq!(descriptor.flags & LGT_JAVA_CLASS_SUPER_CLASS_IS_NAME, 0);

            let methods = definition.vtable_entries(&jvm).await?;
            for (index, name, descriptor) in [
                (15usize, "startApp", "([Ljava/lang/String;)V"),
                (16, "pauseApp", "()V"),
                (17, "resumeApp", "()V"),
                (18, "destroyApp", "(Z)V"),
            ] {
                let method = methods[index].method.as_ref().unwrap();
                assert_eq!((&*method.name(), &*method.descriptor()), (name, descriptor));
                assert_eq!(
                    read_generic::<u32, _>(&core, definition.ptr_vtable()? + ((index + 1) * size_of::<u32>()) as u32)?,
                    method.target()?
                );
            }

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    #[test]
    fn unplaceable_virtual_methods_still_occupy_vtable_slots() -> Result<()> {
        // A virtual method that `data/lgt_java_abi.toml` cannot place still occupies a slot in the
        // guest's table, and dropping it left the table shorter than the index the guest dispatches
        // on: 배틀몬스터·학교가는길·체스마스터 all read one word past `java/lang/Runtime`'s
        // allocation, found 0 and branched to address 0 ("Invalid memory access; address: 0").
        // Reserving a slot per unplaceable method keeps the read in range, where a missing entry
        // is a stub that names itself. Runtime now has a row, but its table is still padded out by
        // the eight java/lang/Object methods no row places, which is what this walks.
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, core, _) = init_jvm(&system_clone).await?;
            let class = jvm.resolve_class("java/lang/Runtime").await.unwrap();
            let definition = class.definition.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap().clone();

            let vtable_count = definition.descriptor()?.vtable_count as usize;
            assert!(
                vtable_count > 13,
                "java/lang/Runtime vtable is {vtable_count} entries, does not cover index 13"
            );
            for index in 0..vtable_count {
                let target: u32 = read_generic(&core, definition.ptr_vtable()? + ((index + 1) * size_of::<u32>()) as u32)?;
                assert_ne!(target, 0, "vtable entry {index} is a null target");
            }

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    #[test]
    fn abi_rows_cover_the_indexes_titles_actually_dispatch_on() -> Result<()> {
        // One shape behind many titles: each row below carries, on its own line, the title
        // that dispatches it — add a title by adding its row, never by editing this comment
        // (a shared sentence here was a merge-conflict hotspot for every sibling ABI PR).
        // Unlike the rows around them in `data/lgt_java_abi.toml`, these were derived from CLDC
        // declaration order rather than read off a guest — see the comments there — so a
        // reordered row does not fail to parse, it silently calls the wrong method. Pin it.
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, _, _) = init_jvm(&system_clone).await?;
            for (class_name, index, name, descriptor) in [
                // 배틀몬스터
                ("java/lang/Object", 5, "notify", "()V"),
                // 간호사타이쿤2
                ("java/lang/Object", 7, "wait", "(J)V"),
                // 간호사타이쿤2
                ("java/lang/Object", 9, "wait", "()V"),
                // 배틀몬스터
                ("java/io/ByteArrayInputStream", 13, "skip", "(J)J"),
                // 턴·서든어택포켓
                ("java/io/ByteArrayOutputStream", 16, "toByteArray", "()[B"),
                // 61ed69520fd3
                ("java/io/DataOutputStream", 12, "write", "([BII)V"),
                // 61ed69520fd3
                ("java/io/DataOutputStream", 13, "flush", "()V"),
                // b475b6399684
                ("java/io/DataOutputStream", 24, "writeUTF", "(Ljava/lang/String;)V"),
                ("java/lang/Runtime", 11, "freeMemory", "()J"),
                ("java/lang/Runtime", 12, "totalMemory", "()J"),
                // 배틀몬스터·학교가는길·체스마스터
                ("java/lang/Runtime", 13, "gc", "()V"),
                // 메이플스토리2007
                ("java/lang/Thread", 13, "isAlive", "()Z"),
                // 월드장기체스
                ("java/lang/String", 16, "compareTo", "(Ljava/lang/String;)I"),
                // 훼밀리마트타이쿤
                ("java/lang/String", 19, "startsWith", "(Ljava/lang/String;)Z"),
                // 일지매영웅전기
                ("java/lang/String", 21, "indexOf", "(I)I"),
                // 월드장기체스
                ("java/lang/String", 22, "indexOf", "(II)I"),
                // 놈3
                ("java/lang/String", 26, "indexOf", "(Ljava/lang/String;I)I"),
                // 일지매영웅전기 (after 21)
                ("java/lang/String", 27, "substring", "(I)Ljava/lang/String;"),
                // 1b107b96bf4e (call site disassembled 2026-10-04)
                ("java/lang/String", 29, "concat", "(Ljava/lang/String;)Ljava/lang/String;"),
                // be08d047cbae
                ("java/lang/String", 30, "replace", "(CC)Ljava/lang/String;"),
                // be08d047cbae — Object's row, dispatched on a String
                ("java/lang/String", 2, "hashCode", "()I"),
                // 배틀몬스터
                ("java/lang/StringBuffer", 10, "length", "()I"),
                // 배틀몬스터
                ("java/lang/StringBuffer", 13, "setLength", "(I)V"),
                // 배틀몬스터
                ("java/lang/StringBuffer", 22, "append", "(C)Ljava/lang/StringBuffer;"),
                // 73f3a21e981c (call site disassembled 2026-10-05)
                ("java/lang/StringBuffer", 30, "insert", "(ILjava/lang/String;)Ljava/lang/StringBuffer;"),
                // 73f3a21e981c
                ("java/lang/StringBuffer", 34, "insert", "(II)Ljava/lang/StringBuffer;"),
                // 간호사타이쿤2
                ("java/io/DataInputStream", 22, "readBoolean", "()Z"),
                // 73f3a21e981c
                ("java/io/DataInputStream", 24, "readUnsignedByte", "()I"),
                // 스파이더맨3
                ("java/io/DataInputStream", 27, "readChar", "()C"),
                // 슈퍼액션히어로
                ("java/io/DataInputStream", 32, "readUTF", "()Ljava/lang/String;"),
                // 월드장기체스
                ("java/lang/Integer", 12, "intValue", "()I"),
                // 월드장기체스
                ("java/util/Random", 10, "setSeed", "(J)V"),
                // 월드장기체스
                ("java/util/Vector", 16, "isEmpty", "()Z"),
                // 월드장기체스
                ("java/util/Vector", 17, "elements", "()Ljava/util/Enumeration;"),
                // 월드장기체스
                ("java/util/Vector", 19, "indexOf", "(Ljava/lang/Object;)I"),
                // 월드장기체스
                ("java/util/Vector", 24, "firstElement", "()Ljava/lang/Object;"),
                // 월드장기체스
                ("java/util/Vector", 29, "addElement", "(Ljava/lang/Object;)V"),
                // 월드장기체스
                ("java/util/Vector", 31, "removeAllElements", "()V"),
                // be08d047cbae — Vector's row, dispatched on a Stack (call site disassembled 2026-10-04)
                ("java/util/Stack", 25, "lastElement", "()Ljava/lang/Object;"),
                // 월드장기체스
                ("java/util/Stack", 33, "pop", "()Ljava/lang/Object;"),
                // 73f3a21e981c (progress census 2026-09-30)
                ("java/util/Stack", 35, "empty", "()Z"),
                // be08d047cbae (progress census 2026-09-30)
                ("java/util/Timer", 16, "cancel", "()V"),
                // be08d047cbae (call site disassembled 2026-10-02)
                ("java/util/TimerTask", 11, "cancel", "()Z"),
                // 73f3a21e981c
                ("java/io/PrintStream", 27, "println", "(Z)V"),
                // 73f3a21e981c (call site disassembled 2026-10-02)
                ("java/lang/String", 12, "getChars", "(II[CI)V"),
                // 73f3a21e981c — Calendar's rows, dispatched on a GregorianCalendar (call site disassembled 2026-10-05)
                ("java/util/GregorianCalendar", 22, "getTime", "()Ljava/util/Date;"),
                ("java/util/GregorianCalendar", 28, "set", "(II)V"),
                // 73f3a21e981c (call site disassembled 2026-10-05)
                ("java/util/Date", 10, "getTime", "()J"),
            ] {
                let class = jvm.resolve_class(class_name).await.unwrap();
                let definition = class.definition.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap().clone();
                let methods = definition.vtable_entries(&jvm).await?;

                let method = methods
                    .get(index)
                    .and_then(|entry| entry.method.as_ref())
                    .unwrap_or_else(|| panic!("{class_name} vtable index {index} is empty, so the guest gets a missing-entry stub"));
                assert_eq!((&*method.name(), &*method.descriptor()), (name, descriptor));
            }

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    #[test]
    fn every_abi_vtable_row_is_the_slot_linking_resolves_to() -> Result<()> {
        // Every fixed row in `data/lgt_java_abi.toml` against what the guest actually gets: the
        // index `virtual_method_index` hands back when the method is linked by name, and the
        // target the class's raw table holds at that index. #281 showed slots move with link
        // order (ax 30 → 29) while rows kept being added; a row that drifts does not fail to
        // parse, it makes the guest silently call a different method. Unlike
        // `abi_rows_cover_the_indexes_titles_actually_dispatch_on`, this walks the whole file,
        // so a new row is covered the moment it lands.
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, core, _) = init_jvm(&system_clone).await?;
            let mut mismatches = Vec::new();
            let mut checked = 0;
            let mut skipped_interfaces = Vec::new();
            for class in &JAVA_ABI.class {
                if class.vtable.is_empty() {
                    continue;
                }
                let resolved = jvm.resolve_class(&class.name).await.unwrap();
                // An interface row (java/lang/Runnable) is a method's position in the interface;
                // `prepare_generated` adds it to the slot the IMPLEMENTER's reference cell names, to
                // name a compiled slot. There is no link-time index to compare it with;
                // `generated_class_exposes_compiler_vtable_methods_to_jvm` covers that path.
                if resolved.definition.access_flags().contains(ClassAccessFlags::INTERFACE) {
                    skipped_interfaces.push(class.name.as_str());
                    continue;
                }
                let definition = resolved.definition.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap().clone();
                for row in &class.vtable {
                    checked += 1;
                    let linked = LgtJvmSupport::virtual_method_index(&jvm, &class.name, &row.name, &row.descriptor).await? as usize;
                    let entries = definition.vtable_entries(&jvm).await?;
                    let dispatched = match entries.get(row.index).and_then(|entry| entry.method.as_ref()) {
                        Some(method) if raw_vtable_target(&core, definition.ptr_raw, row.index)? == method.target()? => {
                            alloc::format!("{}{}", method.name(), method.descriptor())
                        }
                        Some(method) => alloc::format!("{}{} (raw target differs)", method.name(), method.descriptor()),
                        None => RustString::from("<empty>"),
                    };
                    if linked != row.index || dispatched != alloc::format!("{}{}", row.name, row.descriptor) {
                        mismatches.push(alloc::format!(
                            "{} {}{}: row index {} · linked {linked} · slot {} holds {dispatched}",
                            class.name,
                            row.name,
                            row.descriptor,
                            row.index,
                            row.index
                        ));
                    }
                }
            }
            assert!(checked > 0, "no vtable rows were read from data/lgt_java_abi.toml");
            assert_eq!(skipped_interfaces, ["java/lang/Runnable"], "a new interface row needs its own check");
            assert!(mismatches.is_empty(), "ABI rows that do not match dispatch:\n{}", mismatches.join("\n"));

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    #[test]
    fn generated_class_exposes_compiler_vtable_methods_to_jvm() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, implementation) = init_jvm(&system_clone).await?;
            let generated_class = implementation
                .define_class_rust(
                    &jvm,
                    JavaClassProto {
                        name: "net/wie/test/GeneratedInputStream",
                        parent_class: Some("java/io/InputStream"),
                        interfaces: vec![],
                        methods: vec![JavaMethodProto::new("read", "()I", base_value, MethodAccessFlags::PUBLIC)],
                        fields: vec![],
                        access_flags: ClassAccessFlags::PUBLIC,
                    },
                    Box::new(()),
                )
                .await
                .unwrap();
            let generated_definition = generated_class.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap();
            let raw_class: RawJavaClass = read_generic(&core, generated_definition.ptr_raw)?;
            let mut descriptor: RawJavaClassDescriptor = read_generic(&core, raw_class.ptr_descriptor)?;
            let parent_name = "java/io/InputStream";
            let ptr_parent_name = Allocator::alloc(&mut core, parent_name.len() as u32 + 1)?;
            write_null_terminated_string_bytes(&mut core, ptr_parent_name, parent_name.as_bytes())?;
            descriptor.ptr_super_class = ptr_parent_name;
            descriptor.flags |= LGT_JAVA_CLASS_SUPER_CLASS_IS_NAME;
            descriptor.ptr_vtable = raw_class.unk1;
            descriptor.ptr_methods = 0;
            write_generic(&mut core, raw_class.ptr_descriptor, descriptor)?;

            let loader: Box<dyn ClassInstance> = jvm
                .invoke_static("java/lang/ClassLoader", "getSystemClassLoader", "()Ljava/lang/ClassLoader;", ())
                .await
                .unwrap();
            let generated_classes = Allocator::alloc(&mut core, 2 * size_of::<u32>() as u32)?;
            write_generic(&mut core, generated_classes, 0u32)?;
            write_generic(&mut core, generated_classes + size_of::<u32>() as u32, generated_definition.ptr_raw)?;
            LgtJvmSupport::register_generated_class(&mut core, &jvm, generated_definition.ptr_raw, generated_classes, loader).await?;

            let linked_class = jvm.get_class("net/wie/test/GeneratedInputStream").unwrap();
            let linked_definition = linked_class.definition.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap();
            assert_ne!(linked_definition.descriptor()?.ptr_methods, 0);
            let instance = jvm.instantiate_class("net/wie/test/GeneratedInputStream").await.unwrap();
            let value: i32 = jvm.invoke_virtual(&instance, "java/io/InputStream", "read", "()I", ()).await.unwrap();
            assert_eq!(value, 1);

            let generated_class = implementation
                .define_class_rust(
                    &jvm,
                    JavaClassProto {
                        name: "net/wie/test/GeneratedRunnable",
                        parent_class: Some("java/lang/Object"),
                        interfaces: vec!["java/lang/Runnable"],
                        methods: vec![
                            JavaMethodProto::new("tick", "()V", jlet_pause, MethodAccessFlags::PUBLIC),
                            JavaMethodProto::new("run", "()V", generated_run, MethodAccessFlags::PUBLIC),
                        ],
                        fields: vec![],
                        access_flags: ClassAccessFlags::PUBLIC,
                    },
                    Box::new(()),
                )
                .await
                .unwrap();
            let generated_definition = generated_class.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap();
            let raw_class: RawJavaClass = read_generic(&core, generated_definition.ptr_raw)?;
            let mut descriptor: RawJavaClassDescriptor = read_generic(&core, raw_class.ptr_descriptor)?;
            // As 월드장기체스's AI class has it: run is NOT at slot 10 — another method is — and the
            // reference cell's second word says where run is (slot 11). Naming slot 10 `run`
            // dispatches `tick`, and the flag below stays false.
            let tick: RawJavaMethod = read_generic(&core, descriptor.ptr_methods + size_of::<u32>() as u32)?;
            let run: RawJavaMethod = read_generic(&core, descriptor.ptr_methods + (size_of::<u32>() + size_of::<RawJavaMethod>()) as u32)?;
            let ptr_vtable = Allocator::alloc(&mut core, 13 * size_of::<u32>() as u32)?;
            let mut inherited_vtable = vec![0; 11 * size_of::<u32>()];
            core.read_bytes(raw_class.unk1, &mut inherited_vtable)?;
            core.write_bytes(ptr_vtable, &inherited_vtable)?;
            write_generic(&mut core, ptr_vtable + 11 * size_of::<u32>() as u32, tick.ptr_method)?;
            write_generic(&mut core, ptr_vtable + 12 * size_of::<u32>() as u32, run.ptr_method)?;

            let interface_name = "java/lang/Runnable";
            let ptr_interface_name = Allocator::alloc(&mut core, interface_name.len() as u32 + 1)?;
            write_null_terminated_string_bytes(&mut core, ptr_interface_name, interface_name.as_bytes())?;
            let ptr_interface_reference = Allocator::alloc(&mut core, (size_of::<RawJavaInterfaceReference>() + size_of::<u32>()) as u32)?;
            write_generic(
                &mut core,
                ptr_interface_reference,
                RawJavaInterfaceReference {
                    ptr_class_or_name: ptr_interface_name,
                },
            )?;
            write_generic(&mut core, ptr_interface_reference + size_of::<RawJavaInterfaceReference>() as u32, 11u32)?;
            let ptr_interface_references = Allocator::alloc(&mut core, (size_of::<RawJavaInterfaceReferences>() + size_of::<u32>()) as u32)?;
            write_generic(
                &mut core,
                ptr_interface_references,
                RawJavaInterfaceReferences { count: 1, references: [] },
            )?;
            write_generic(
                &mut core,
                ptr_interface_references + size_of::<RawJavaInterfaceReferences>() as u32,
                ptr_interface_reference,
            )?;

            descriptor.ptr_vtable = ptr_vtable;
            descriptor.vtable_count = 12;
            descriptor.ptr_interface_references = ptr_interface_references;
            descriptor.ptr_interface_names = 0;
            descriptor.ptr_methods = 0;
            write_generic(&mut core, raw_class.ptr_descriptor, descriptor)?;

            let loader: Box<dyn ClassInstance> = jvm
                .invoke_static("java/lang/ClassLoader", "getSystemClassLoader", "()Ljava/lang/ClassLoader;", ())
                .await
                .unwrap();
            write_generic(&mut core, generated_classes + size_of::<u32>() as u32, generated_definition.ptr_raw)?;
            LgtJvmSupport::register_generated_class(&mut core, &jvm, generated_definition.ptr_raw, generated_classes, loader).await?;

            let linked_class = jvm.get_class("net/wie/test/GeneratedRunnable").unwrap();
            let linked_definition = linked_class.definition.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap();
            assert_eq!(
                ClassDefinition::interface_names(linked_definition),
                vec![RustString::from(interface_name)]
            );
            let reference: RawJavaInterfaceReference = read_generic(&core, ptr_interface_reference)?;
            let runnable = jvm.get_class(interface_name).unwrap();
            let runnable_definition = runnable.definition.as_any().downcast_ref::<super::JavaClassDefinition>().unwrap();
            assert_eq!(reference.ptr_class_or_name, runnable_definition.ptr_raw);
            let instance = jvm.instantiate_class("net/wie/test/GeneratedRunnable").await.unwrap();
            jvm.invoke_virtual::<_, ()>(&instance, "java/lang/Runnable", "run", "()V", ())
                .await
                .unwrap();
            assert!(
                GENERATED_RUN_CALLED.load(Ordering::Relaxed),
                "Runnable.run dispatched a slot other than the cell's"
            );

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }
}
