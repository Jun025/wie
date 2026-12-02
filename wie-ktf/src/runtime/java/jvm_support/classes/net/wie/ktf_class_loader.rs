use alloc::{boxed::Box, collections::BTreeSet, string::ToString, sync::Arc, vec, vec::Vec};

use jvm::{ClassInstanceRef, Jvm, Result as JvmResult, runtime::JavaLangString};
use jvm_class_proto::{JavaClassProto, JavaFieldProto, JavaMethodProto};
use jvm_types::{ClassAccessFlags, FieldAccessFlags, MethodAccessFlags};
use rustjava_runtime::classes::java::lang::{Class, ClassLoader, String};
use spin::Mutex;
use wipi_types::ktf::ExeInterfaceFunctions;

use wie_backend::System;
use wie_core_arm::{Allocator, ArmCore};
use wie_util::{read_generic, write_null_terminated_string_bytes};

use crate::runtime::{init::load_native, java::jvm_support::class_definition::JavaClassDefinition};

#[derive(Clone)]
pub struct ClassLoaderContext {
    pub core: ArmCore,
    pub system: System,
    /// `.class` entries of the jar (`a/B`), which client.bin overrides — see `load_class`.
    pub jar_classes: Arc<BTreeSet<alloc::string::String>>,
    /// The jar's client.bin, for the constructor to take: `KtfJvmSupport::init` inflated it while it
    /// listed the jar. Asked for again as a resource it came through Java `read` calls a buffer at a
    /// time (docs/report/0649).
    pub client_bin: Arc<Mutex<Option<Vec<u8>>>>,
}

type ClassLoaderProto = JavaClassProto<ClassLoaderContext>;

// class net.wie.KtfClassLoader
pub struct KtfClassLoader;

impl KtfClassLoader {
    pub fn as_proto() -> ClassLoaderProto {
        ClassLoaderProto {
            name: "net/wie/KtfClassLoader",
            parent_class: Some("java/lang/ClassLoader"),
            interfaces: vec![],
            methods: vec![
                JavaMethodProto::new(
                    "<init>",
                    "(Ljava/lang/ClassLoader;Ljava/lang/String;II)V",
                    Self::init,
                    MethodAccessFlags::PUBLIC,
                ),
                JavaMethodProto::new(
                    "loadClass",
                    "(Ljava/lang/String;)Ljava/lang/Class;",
                    Self::load_class,
                    MethodAccessFlags::PUBLIC,
                ),
                JavaMethodProto::new(
                    "findClass",
                    "(Ljava/lang/String;)Ljava/lang/Class;",
                    Self::find_class,
                    MethodAccessFlags::PROTECTED,
                ),
            ],
            fields: vec![
                JavaFieldProto::new("nativeFunctions", "I", FieldAccessFlags::PRIVATE),
                // fork: upstream dropped this with its GC-root visitor; ours keeps the image's string literals alive here.
                JavaFieldProto::new("nativeStrings", "Ljava/util/Vector;", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new(
                    "instance",
                    "Lnet/wie/KtfClassLoader;",
                    FieldAccessFlags::PRIVATE | FieldAccessFlags::STATIC,
                ),
                // Thrown when the guest heap is full — see `KtfJvmSupport::instantiation_error`.
                JavaFieldProto::new(
                    "outOfMemoryError",
                    "Ljava/lang/OutOfMemoryError;",
                    FieldAccessFlags::PRIVATE | FieldAccessFlags::STATIC,
                ),
            ],
            access_flags: ClassAccessFlags::PUBLIC,
        }
    }

    async fn init(
        jvm: &Jvm,
        context: &mut ClassLoaderContext,
        mut this: ClassInstanceRef<Self>,
        parent: ClassInstanceRef<ClassLoader>,
        binary_name: ClassInstanceRef<String>,
        ptr_jvm_context: i32,
        ptr_current_jvm_thread_context: i32,
    ) -> JvmResult<()> {
        tracing::debug!("net.wie.KtfClassLoader::<init>({this:?}, {parent:?}, {binary_name:?})");

        let _: () = jvm
            .invoke_special(&this, "java/lang/ClassLoader", "<init>", "(Ljava/lang/ClassLoader;)V", (parent,))
            .await?;

        let native_strings = jvm.new_class("java/util/Vector", "()V", ()).await?;
        jvm.put_field(&mut this, "net/wie/KtfClassLoader", "nativeStrings", "Ljava/util/Vector;", native_strings)
            .await?;

        jvm.put_static_field("net/wie/KtfClassLoader", "instance", "Lnet/wie/KtfClassLoader;", this.clone())
            .await?;
        let out_of_memory_error = jvm.new_class("java/lang/OutOfMemoryError", "()V", ()).await?;
        jvm.put_static_field(
            "net/wie/KtfClassLoader",
            "outOfMemoryError",
            "Ljava/lang/OutOfMemoryError;",
            out_of_memory_error,
        )
        .await?;

        // load client.bin
        let name_rust = JavaLangString::to_rust_string(jvm, &binary_name).await?;
        let Some(data) = context.client_bin.lock().take() else {
            return Err(jvm.exception("net/wie/WieError", "client.bin was not read").await);
        };

        // load binary. A failure here (bad/unsupported client.bin, init returning
        // an error code) must surface as a catchable Java exception rather than a
        // process-aborting panic — the guest loader may handle it, and the host
        // app must stay alive.
        let native_functions = match load_native(
            &mut context.core,
            &mut context.system,
            jvm,
            &name_rust,
            &data,
            ptr_jvm_context as _,
            ptr_current_jvm_thread_context as _,
        )
        .await
        {
            Ok(v) => v,
            Err(e) => return Err(jvm.exception("net/wie/WieError", &e.to_string()).await),
        };

        jvm.put_field(&mut this, "net/wie/KtfClassLoader", "nativeFunctions", "I", native_functions as i32)
            .await?;

        Ok(())
    }

    // Parent-first, except for a class the jar ships as bytecode: client.bin is the AOT build of the
    // same source, and the one the handset runs. Three KTF titles carry their `Clet.class` beside
    // client.bin; loading that bytecode instead left a non-native main class (a host panic at boot)
    // whose `native` methods had nothing to bind to. Titles without `.class` entries are unaffected.
    async fn load_class(
        jvm: &Jvm,
        context: &mut ClassLoaderContext,
        this: ClassInstanceRef<Self>,
        name: ClassInstanceRef<String>,
    ) -> JvmResult<ClassInstanceRef<Class>> {
        tracing::debug!("net.wie.KtfClassLoader::loadClass({this:?}, {name:?})");

        if !context.jar_classes.is_empty()
            && context
                .jar_classes
                .contains(&JavaLangString::to_rust_string(jvm, &name).await?.replace('.', "/"))
        {
            let loaded: ClassInstanceRef<Class> = jvm
                .invoke_virtual(
                    &this,
                    "java/lang/ClassLoader",
                    "findLoadedClass",
                    "(Ljava/lang/String;)Ljava/lang/Class;",
                    (name.clone(),),
                )
                .await?;
            if !loaded.is_null() {
                return Ok(loaded);
            }
            let native = Self::find_class(jvm, context, this.clone(), name.clone()).await?;
            if !native.is_null() {
                return Ok(native);
            }
        }

        jvm.invoke_special(
            &this,
            "java/lang/ClassLoader",
            "loadClass",
            "(Ljava/lang/String;)Ljava/lang/Class;",
            (name,),
        )
        .await
    }

    async fn find_class(
        jvm: &Jvm,
        context: &mut ClassLoaderContext,
        this: ClassInstanceRef<Self>,
        name: ClassInstanceRef<String>,
    ) -> JvmResult<ClassInstanceRef<Class>> {
        tracing::debug!("net.wie.KtfClassLoader::findClass({this:?}, {name:?})");

        let ptr_native_functions: i32 = jvm.get_field(&this, "net/wie/KtfClassLoader", "nativeFunctions", "I").await?;

        if ptr_native_functions == 0 {
            return Ok(None.into());
        }
        let native_functions: ExeInterfaceFunctions = read_generic(&context.core, ptr_native_functions as u32).unwrap();
        if native_functions.fn_get_class == 0 {
            return Ok(None.into());
        }

        // find from client.bin
        let name = JavaLangString::to_rust_string(jvm, &name).await?.replace('.', "/");

        let ptr_name_size = (name.len() + 1) as u32;
        let ptr_name = Allocator::alloc(&mut context.core, ptr_name_size).unwrap();
        write_null_terminated_string_bytes(&mut context.core, ptr_name, name.as_bytes()).unwrap();

        let ptr_raw = context.core.run_function(native_functions.fn_get_class, &[ptr_name]).await.unwrap();
        Allocator::free(&mut context.core, ptr_name, ptr_name_size).unwrap();

        if ptr_raw != 0 {
            let class = JavaClassDefinition::from_raw(ptr_raw, &context.core);
            jvm.register_class(Box::new(class), Some(this.into())).await?;

            Ok(jvm.resolve_class(&name).await?.java_class().into())
        } else {
            Ok(None.into())
        }
    }
}
