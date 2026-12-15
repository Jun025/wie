use alloc::vec;

use jvm::{Jvm, Result as JvmResult};
use jvm_class_proto::JavaMethodProto;
use jvm_types::{ClassAccessFlags, MethodAccessFlags};

use wie_jvm_support::{WieJavaClassProto, WieJvmContext};

// class mmpp.media.LED
pub struct LED;

impl LED {
    pub fn as_proto() -> WieJavaClassProto {
        const STATIC: MethodAccessFlags = MethodAccessFlags::PUBLIC.union(MethodAccessFlags::STATIC);

        WieJavaClassProto {
            name: "mmpp/media/LED",
            parent_class: Some("java/lang/Object"),
            interfaces: vec![],
            methods: vec![
                JavaMethodProto::new("getNumber", "()I", Self::get_number, STATIC),
                JavaMethodProto::new("getColorDepth", "()I", Self::get_color_depth, STATIC),
                JavaMethodProto::new("getColor", "(I)I", Self::get_color, STATIC),
                JavaMethodProto::new("setColor", "(II)V", Self::set_color, STATIC),
            ],
            fields: vec![],
            access_flags: ClassAccessFlags::PUBLIC,
        }
    }

    // A handset with no LED: the count is what a title loops over.
    async fn get_number(_: &Jvm, _: &mut WieJvmContext) -> JvmResult<i32> {
        tracing::debug!("mmpp.media.LED::getNumber()");

        Ok(0)
    }

    async fn get_color_depth(_: &Jvm, _: &mut WieJvmContext) -> JvmResult<i32> {
        tracing::debug!("mmpp.media.LED::getColorDepth()");

        Ok(0)
    }

    async fn get_color(_: &Jvm, _: &mut WieJvmContext, index: i32) -> JvmResult<i32> {
        tracing::debug!("mmpp.media.LED::getColor({index})");

        Ok(0)
    }

    async fn set_color(_: &Jvm, _: &mut WieJvmContext, index: i32, color: i32) -> JvmResult<()> {
        tracing::debug!("mmpp.media.LED::setColor({index}, {color})");

        Ok(())
    }
}
