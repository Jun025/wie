use alloc::vec;

use jvm::{Jvm, Result as JvmResult};
use jvm_class_proto::JavaMethodProto;
use jvm_types::{ClassAccessFlags, MethodAccessFlags};

use wie_jvm_support::{WieJavaClassProto, WieJvmContext};

// class mmpp.media.BackLight
pub struct BackLight;

impl BackLight {
    pub fn as_proto() -> WieJavaClassProto {
        const STATIC: MethodAccessFlags = MethodAccessFlags::PUBLIC.union(MethodAccessFlags::STATIC);

        WieJavaClassProto {
            name: "mmpp/media/BackLight",
            parent_class: Some("java/lang/Object"),
            interfaces: vec![],
            methods: vec![
                JavaMethodProto::new("on", "(I)V", Self::on, STATIC),
                JavaMethodProto::new("off", "()V", Self::off, STATIC),
                JavaMethodProto::new("getColor", "()I", Self::get_color, STATIC),
                JavaMethodProto::new("numColors", "()I", Self::num_colors, STATIC),
                JavaMethodProto::new("setColor", "(I)V", Self::set_color, STATIC),
            ],
            fields: vec![],
            access_flags: ClassAccessFlags::PUBLIC,
        }
    }

    // The host's screen has no backlight to hold on: a title asks for it at `startApp` so the phone does not dim.
    async fn on(_: &Jvm, _: &mut WieJvmContext, timeout: i32) -> JvmResult<()> {
        tracing::debug!("mmpp.media.BackLight::on({timeout})");

        Ok(())
    }

    async fn off(_: &Jvm, _: &mut WieJvmContext) -> JvmResult<()> {
        tracing::debug!("mmpp.media.BackLight::off()");

        Ok(())
    }

    async fn get_color(_: &Jvm, _: &mut WieJvmContext) -> JvmResult<i32> {
        tracing::debug!("mmpp.media.BackLight::getColor()");

        Ok(0)
    }

    async fn num_colors(_: &Jvm, _: &mut WieJvmContext) -> JvmResult<i32> {
        tracing::debug!("mmpp.media.BackLight::numColors()");

        Ok(1)
    }

    async fn set_color(_: &Jvm, _: &mut WieJvmContext, color: i32) -> JvmResult<()> {
        tracing::debug!("mmpp.media.BackLight::setColor({color})");

        Ok(())
    }
}
