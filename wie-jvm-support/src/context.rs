use alloc::{boxed::Box, sync::Arc};

use jvm::{JavaError, Jvm, Result as JvmResult};
use jvm_class_proto::{JavaClassProto, MethodBody};

use wie_backend::{AsyncCallable, System};
use wie_util::WieError;

use crate::JvmSupport;

/// What a wie class's methods run with. Cloned on every call of one (the `jvm` crate's method
/// proxy clones its context per call, and so do KTF's and LGT's), so it holds the `System` behind
/// one reference count: a `System` of its own was two `String`s and seventeen counts, taken and
/// dropped per call (docs/report/0635).
#[derive(Clone)]
pub struct WieJvmContext {
    system: Arc<System>,
}

impl WieJvmContext {
    pub fn new(system: &System) -> Self {
        Self {
            system: Arc::new(system.clone()),
        }
    }

    pub fn system(&self) -> &System {
        &self.system
    }

    pub fn spawn(&mut self, jvm: &Jvm, callback: Box<dyn MethodBody<JavaError, WieJvmContext>>) -> JvmResult<()> {
        struct SpawnProxy {
            jvm: Jvm,
            context: WieJvmContext,
            callback: Box<dyn MethodBody<JavaError, WieJvmContext>>,
        }

        impl AsyncCallable<Result<(), WieError>> for SpawnProxy {
            async fn call(mut self) -> Result<(), WieError> {
                let result = self.callback.call(&self.jvm, &mut self.context, Box::new([])).await;
                if let Err(err) = result {
                    return Err(JvmSupport::to_wie_err(&self.jvm, err).await);
                }

                Ok(())
            }
        }

        self.system.spawn(SpawnProxy {
            jvm: jvm.clone(),
            context: self.clone(),
            callback,
        });

        Ok(())
    }
}

pub type WieJavaClassProto = JavaClassProto<WieJvmContext>;

#[cfg(test)]
mod tests {
    use rustjava_runtime::Runtime;

    use super::WieJvmContext;
    use crate::{RustJavaJvmImplementation, runtime::JvmRuntime};

    /// Both method contexts are cloned and dropped on every call of a Rust method, so each is one
    /// counted pointer. A field added beside it — a `System` of its own, a second `Arc` — comes
    /// back as that much work per call: move it behind the pointer instead.
    #[test]
    fn a_method_context_is_one_pointer_to_clone() {
        fn is_a_runtime<T: Runtime>() {}
        is_a_runtime::<JvmRuntime<RustJavaJvmImplementation>>();

        assert_eq!(size_of::<JvmRuntime<RustJavaJvmImplementation>>(), size_of::<usize>());
        assert_eq!(size_of::<WieJvmContext>(), size_of::<usize>());
    }
}
