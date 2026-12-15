use alloc::vec;

use jvm::{Jvm, Result as JvmResult};
use jvm_class_proto::JavaMethodProto;
use jvm_types::{ClassAccessFlags, MethodAccessFlags};

use wie_jvm_support::{WieJavaClassProto, WieJvmContext};

// class mmpp.media.Beep
pub struct Beep;

impl Beep {
    pub fn as_proto() -> WieJavaClassProto {
        WieJavaClassProto {
            name: "mmpp/media/Beep",
            parent_class: Some("java/lang/Object"),
            interfaces: vec![],
            methods: vec![JavaMethodProto::new(
                "playBeep",
                "(II)V",
                Self::play_beep,
                MethodAccessFlags::PUBLIC | MethodAccessFlags::STATIC,
            )],
            fields: vec![],
            access_flags: ClassAccessFlags::PUBLIC,
        }
    }

    // ponytail: silent. Which of the two numbers is the pitch and in what unit is not written anywhere this
    // repository holds (the emulator's own method is empty) — sound it once a title shows what it expects.
    async fn play_beep(_: &Jvm, _: &mut WieJvmContext, a: i32, b: i32) -> JvmResult<()> {
        tracing::warn!("stub mmpp.media.Beep::playBeep({a}, {b})");

        Ok(())
    }
}
