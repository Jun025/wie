use alloc::vec;

use jvm::{Jvm, Result as JvmResult};
use jvm_class_proto::JavaMethodProto;
use jvm_types::{ClassAccessFlags, MethodAccessFlags};

use wie_jvm_support::{WieJavaClassProto, WieJvmContext};

// class mmpp.media.Vibration
pub struct Vibration;

impl Vibration {
    pub fn as_proto() -> WieJavaClassProto {
        const STATIC: MethodAccessFlags = MethodAccessFlags::PUBLIC.union(MethodAccessFlags::STATIC);

        WieJavaClassProto {
            name: "mmpp/media/Vibration",
            parent_class: Some("java/lang/Object"),
            interfaces: vec![],
            methods: vec![
                JavaMethodProto::new("getLevelNum", "()I", Self::get_level_num, STATIC),
                JavaMethodProto::new("start", "(II)V", Self::start, STATIC),
                JavaMethodProto::new("stop", "()V", Self::stop, STATIC),
            ],
            fields: vec![],
            access_flags: ClassAccessFlags::PUBLIC,
        }
    }

    // One strength: how a level maps to a motor is not known, so every level is the whole of it (see `start`).
    async fn get_level_num(_: &Jvm, _: &mut WieJvmContext) -> JvmResult<i32> {
        tracing::debug!("mmpp.media.Vibration::getLevelNum()");

        Ok(1)
    }

    async fn start(_: &Jvm, context: &mut WieJvmContext, level: i32, timeout: i32) -> JvmResult<()> {
        tracing::debug!("mmpp.media.Vibration::start({level}, {timeout})");

        context.system().platform().vibrate(timeout.max(0) as u64, 100);

        Ok(())
    }

    async fn stop(_: &Jvm, context: &mut WieJvmContext) -> JvmResult<()> {
        tracing::debug!("mmpp.media.Vibration::stop()");

        context.system().platform().vibrate(0, 0);

        Ok(())
    }
}
