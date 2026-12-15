use alloc::{string::ToString, vec};

use jvm::{ClassInstanceRef, Jvm, Result as JvmResult, runtime::JavaLangString};
use jvm_class_proto::JavaMethodProto;
use jvm_types::{ClassAccessFlags, MethodAccessFlags};
use rustjava_runtime::classes::java::lang::String;

use wie_jvm_support::{WieJavaClassProto, WieJvmContext};

// class mmpp.phone.Phone
pub struct Phone;

impl Phone {
    pub fn as_proto() -> WieJavaClassProto {
        const STATIC: MethodAccessFlags = MethodAccessFlags::PUBLIC.union(MethodAccessFlags::STATIC);

        WieJavaClassProto {
            name: "mmpp/phone/Phone",
            parent_class: Some("java/lang/Object"),
            interfaces: vec![],
            methods: vec![
                JavaMethodProto::new("getProperty", "(Ljava/lang/String;)Ljava/lang/String;", Self::get_property, STATIC),
                JavaMethodProto::new("getBASELAT", "()I", Self::get_base_lat, STATIC),
                JavaMethodProto::new("getBASELONG", "()I", Self::get_base_long, STATIC),
                JavaMethodProto::new("invokeWAPBrowser", "(Ljava/lang/String;)V", Self::invoke_wap_browser, STATIC),
                JavaMethodProto::new("placeCall", "(Ljava/lang/String;)V", Self::place_call, STATIC),
            ],
            fields: vec![],
            access_flags: ClassAccessFlags::PUBLIC | ClassAccessFlags::FINAL,
        }
    }

    // A name this handset does not define answers null, as the emulator's table does.
    async fn get_property(jvm: &Jvm, context: &mut WieJvmContext, name: ClassInstanceRef<String>) -> JvmResult<ClassInstanceRef<String>> {
        if name.is_null() {
            return Err(jvm.exception("java/lang/NullPointerException", "name is null").await);
        }
        let name = JavaLangString::to_rust_string(jvm, &name).await?;
        tracing::debug!("mmpp.phone.Phone::getProperty({name})");

        let value = match name.as_ref() {
            // The number every other handset in this workspace reports (wie-skt `MIN`, WIPI `PHONENUMBER`).
            "MIN" => "01000000000".to_string(),
            "cdma.callStatus" => "false".to_string(),
            "phone.RSSILevel" => "2".to_string(),
            "phone.batteryLevel" => "4".to_string(),
            "phone.LCD.colorDepth" => "16".to_string(),
            // the title's units, as `Display` counts them: a host screen at a render scale is that many pixels a unit
            "phone.LCD.width" => (context.system().platform().screen().width() / context.system().render_scale()).to_string(),
            "phone.LCD.height" => (context.system().platform().screen().height() / context.system().render_scale()).to_string(),
            _ => return Ok(None.into()),
        };

        Ok(JavaLangString::from_rust_string(jvm, &value).await?.into())
    }

    async fn get_base_lat(_: &Jvm, _: &mut WieJvmContext) -> JvmResult<i32> {
        tracing::debug!("mmpp.phone.Phone::getBASELAT()");

        Ok(0)
    }

    async fn get_base_long(_: &Jvm, _: &mut WieJvmContext) -> JvmResult<i32> {
        tracing::debug!("mmpp.phone.Phone::getBASELONG()");

        Ok(0)
    }

    // The host has no browser to hand a title's address to, and no line to call on.
    async fn invoke_wap_browser(_: &Jvm, _: &mut WieJvmContext, url: ClassInstanceRef<String>) -> JvmResult<()> {
        tracing::warn!("stub mmpp.phone.Phone::invokeWAPBrowser({url:?})");

        Ok(())
    }

    async fn place_call(_: &Jvm, _: &mut WieJvmContext, number: ClassInstanceRef<String>) -> JvmResult<()> {
        tracing::warn!("stub mmpp.phone.Phone::placeCall({number:?})");

        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use alloc::boxed::Box;

    use jvm::{ClassInstanceRef, Jvm, Result as JvmResult, runtime::JavaLangString};
    use rustjava_runtime::classes::java::lang::String;
    use test_utils::run_jvm_test;

    async fn property(jvm: &Jvm, name: &str) -> JvmResult<Option<alloc::string::String>> {
        let name = JavaLangString::from_rust_string(jvm, name).await?;
        let value: ClassInstanceRef<String> = jvm
            .invoke_static("mmpp/phone/Phone", "getProperty", "(Ljava/lang/String;)Ljava/lang/String;", (name,))
            .await?;

        Ok(if value.is_null() {
            None
        } else {
            Some(JavaLangString::to_rust_string(jvm, &value).await?)
        })
    }

    // A title reads `MIN` at `startApp` and goes on to use the answer: it is a number, never null.
    #[test]
    fn the_phone_has_a_number_and_a_screen_and_nothing_it_was_not_asked_before() -> wie_util::Result<()> {
        run_jvm_test(Box::new([crate::get_protos().into()]), |jvm| async move {
            let min = property(&jvm, "MIN").await?.expect("MIN");
            assert!(min.len() >= 10 && min.bytes().all(|byte| byte.is_ascii_digit()), "{min}");
            let width: u32 = property(&jvm, "phone.LCD.width").await?.expect("width").parse().unwrap();
            let height: u32 = property(&jvm, "phone.LCD.height").await?.expect("height").parse().unwrap();
            assert!(width > 0 && height > 0);
            assert_eq!(property(&jvm, "phone.noSuchThing").await?, None);

            let null: JvmResult<ClassInstanceRef<String>> = jvm
                .invoke_static("mmpp/phone/Phone", "getProperty", "(Ljava/lang/String;)Ljava/lang/String;", (None,))
                .await;
            assert!(null.is_err());

            Ok(())
        })
    }
}
