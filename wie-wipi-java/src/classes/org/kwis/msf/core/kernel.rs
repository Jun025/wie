use alloc::vec;

use jvm::{Array, ClassInstanceRef, Jvm, Result, runtime::JavaLangString};
use jvm_class_proto::JavaMethodProto;
use jvm_types::{ClassAccessFlags, MethodAccessFlags};
use rustjava_runtime::classes::java::lang::String;

use wie_jvm_support::{WieJavaClassProto, WieJvmContext};

/// `M_E_INVALID`: the name does not identify an installed program — the javadoc's «실패하면 음수»,
/// and the value `MC_knlExecute` answers (`wie-wipi-c` `kernel::execute`).
const M_E_INVALID: i32 = -9;

// class org.kwis.msf.core.Kernel
//
// The Java face of the `MC_knl*` program calls; signatures are the ones
// `docs/reference/AromaWIPI_classes.zip` declares. 1379b56de66e asks it at `startApp` for the
// library its descriptor's `ReqLib` names — `getExecNames(<that id>, null, null)`, and `load` on a
// name it gets — and stopped on the class not resolving. Nothing but the running title is installed
// here, so no name matches and nothing loads: what `MC_knlGetExecNames` (0 names) and
// `MC_knlExecute` already answer on the C side. With no name the title goes on without the library.
//   ponytail: the two methods a title has called; the reference's other eleven (execute · mLoad ·
//   getPrgID …) when one asks — a missing method stops a title the way the missing class did.
pub struct Kernel;

impl Kernel {
    pub fn as_proto() -> WieJavaClassProto {
        WieJavaClassProto {
            name: "org/kwis/msf/core/Kernel",
            parent_class: Some("java/lang/Object"),
            interfaces: vec![],
            methods: vec![
                JavaMethodProto::new(
                    "getExecNames",
                    "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)[Ljava/lang/String;",
                    Self::get_exec_names,
                    MethodAccessFlags::PUBLIC | MethodAccessFlags::STATIC,
                ),
                JavaMethodProto::new(
                    "load",
                    "(Ljava/lang/String;[Ljava/lang/String;)I",
                    Self::load,
                    MethodAccessFlags::PUBLIC | MethodAccessFlags::STATIC,
                ),
            ],
            fields: vec![],
            access_flags: ClassAccessFlags::PUBLIC,
        }
    }

    async fn get_exec_names(
        jvm: &Jvm,
        _: &mut WieJvmContext,
        program_name: ClassInstanceRef<String>,
        version: ClassInstanceRef<String>,
        vendor: ClassInstanceRef<String>,
    ) -> Result<ClassInstanceRef<Array<String>>> {
        tracing::warn!(
            "stub org.kwis.msf.core.Kernel::getExecNames({:?}, {:?}, {:?})",
            Self::text(jvm, &program_name).await?,
            Self::text(jvm, &version).await?,
            Self::text(jvm, &vendor).await?
        );

        Ok(jvm.instantiate_array("Ljava/lang/String;", 0).await?.into())
    }

    async fn load(jvm: &Jvm, _: &mut WieJvmContext, exec_name: ClassInstanceRef<String>, args: ClassInstanceRef<Array<String>>) -> Result<i32> {
        tracing::warn!("stub org.kwis.msf.core.Kernel::load({:?}, {args:?})", Self::text(jvm, &exec_name).await?);

        Ok(M_E_INVALID)
    }

    async fn text(jvm: &Jvm, string: &ClassInstanceRef<String>) -> Result<Option<alloc::string::String>> {
        Ok(if string.is_null() {
            None
        } else {
            Some(JavaLangString::to_rust_string(jvm, string).await?)
        })
    }
}

#[cfg(test)]
mod tests {
    use alloc::boxed::Box;

    use jvm::{Array, ClassInstanceRef, runtime::JavaLangString};
    use rustjava_runtime::classes::java::lang::String;
    use test_utils::run_jvm_test;
    use wie_util::Result;

    use crate::get_protos;

    /// What 1379b56de66e does at `startApp`: the class resolves, no installed program carries the
    /// name it asks for (an empty array it can take the length of, not null), and a load by name
    /// fails with a negative code instead of throwing.
    #[test]
    fn no_program_is_installed_beside_the_running_title() -> Result<()> {
        run_jvm_test(Box::new([get_protos().into()]), |jvm| async move {
            let name = JavaLangString::from_rust_string(&jvm, "01039AD6").await?;
            let none: ClassInstanceRef<String> = None.into();

            let names: ClassInstanceRef<Array<String>> = jvm
                .invoke_static(
                    "org/kwis/msf/core/Kernel",
                    "getExecNames",
                    "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)[Ljava/lang/String;",
                    (name.clone(), none.clone(), none),
                )
                .await?;
            assert!(!names.is_null());
            assert_eq!(jvm.array_length(&names).await?, 0);

            let args: ClassInstanceRef<Array<String>> = None.into();
            let loaded: i32 = jvm
                .invoke_static(
                    "org/kwis/msf/core/Kernel",
                    "load",
                    "(Ljava/lang/String;[Ljava/lang/String;)I",
                    (name, args),
                )
                .await?;
            assert!(loaded < 0);

            Ok(())
        })
    }
}
