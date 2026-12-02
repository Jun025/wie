use alloc::{string::String as RustString, vec};

use jvm::{Array, ClassInstanceRef, JavaChar, Jvm, Result as JvmResult, runtime::JavaLangString};
use jvm_class_proto::{JavaFieldProto, JavaMethodProto};
use jvm_types::{ClassAccessFlags, FieldAccessFlags, MethodAccessFlags};
use rustjava_runtime::classes::java::lang::String;

use wie_backend::canvas::{ScaledFont, ScaledFontSize, string_width};
use wie_jvm_support::{WieJavaClassProto, WieJvmContext};

// class javax.microedition.lcdui.Font
pub struct Font;

impl Font {
    pub const HEIGHT: i32 = 12;

    pub fn as_proto() -> WieJavaClassProto {
        WieJavaClassProto {
            name: "javax/microedition/lcdui/Font",
            parent_class: Some("java/lang/Object"),
            interfaces: vec![],
            methods: vec![
                JavaMethodProto::new("<clinit>", "()V", Self::cl_init, MethodAccessFlags::STATIC),
                JavaMethodProto::new("<init>", "()V", Self::init, MethodAccessFlags::empty()),
                JavaMethodProto::new("getHeight", "()I", Self::get_height, MethodAccessFlags::PUBLIC),
                // what the font was asked for — every face, style and size renders with the one host font
                JavaMethodProto::new("getFace", "()I", Self::get_face, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("getStyle", "()I", Self::get_style, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("getSize", "()I", Self::get_size, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("isPlain", "()Z", Self::is_plain, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("isBold", "()Z", Self::is_bold, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("isItalic", "()Z", Self::is_italic, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("isUnderlined", "()Z", Self::is_underlined, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("getBaselinePosition", "()I", Self::get_baseline_position, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("stringWidth", "(Ljava/lang/String;)I", Self::string_width, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new(
                    "substringWidth",
                    "(Ljava/lang/String;II)I",
                    Self::substring_width,
                    MethodAccessFlags::PUBLIC,
                ),
                JavaMethodProto::new("charWidth", "(C)I", Self::char_width, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("charsWidth", "([CII)I", Self::chars_width, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new(
                    "getFont",
                    "(III)Ljavax/microedition/lcdui/Font;",
                    Self::get_font,
                    MethodAccessFlags::PUBLIC | MethodAccessFlags::STATIC,
                ),
                JavaMethodProto::new(
                    "getDefaultFont",
                    "()Ljavax/microedition/lcdui/Font;",
                    Self::get_default_font,
                    MethodAccessFlags::PUBLIC | MethodAccessFlags::STATIC,
                ),
                JavaMethodProto::new(
                    "getFont",
                    "(I)Ljavax/microedition/lcdui/Font;",
                    Self::get_font_by_specifier,
                    MethodAccessFlags::PUBLIC | MethodAccessFlags::STATIC,
                ),
            ],
            fields: vec![
                JavaFieldProto::new("face", "I", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("style", "I", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("size", "I", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new(
                    "FACE_SYSTEM",
                    "I",
                    FieldAccessFlags::PUBLIC | FieldAccessFlags::STATIC | FieldAccessFlags::FINAL,
                ),
                JavaFieldProto::new(
                    "FACE_MONOSPACE",
                    "I",
                    FieldAccessFlags::PUBLIC | FieldAccessFlags::STATIC | FieldAccessFlags::FINAL,
                ),
                JavaFieldProto::new(
                    "FACE_PROPORTIONAL",
                    "I",
                    FieldAccessFlags::PUBLIC | FieldAccessFlags::STATIC | FieldAccessFlags::FINAL,
                ),
                JavaFieldProto::new(
                    "STYLE_PLAIN",
                    "I",
                    FieldAccessFlags::PUBLIC | FieldAccessFlags::STATIC | FieldAccessFlags::FINAL,
                ),
                JavaFieldProto::new(
                    "STYLE_BOLD",
                    "I",
                    FieldAccessFlags::PUBLIC | FieldAccessFlags::STATIC | FieldAccessFlags::FINAL,
                ),
                JavaFieldProto::new(
                    "STYLE_ITALIC",
                    "I",
                    FieldAccessFlags::PUBLIC | FieldAccessFlags::STATIC | FieldAccessFlags::FINAL,
                ),
                JavaFieldProto::new(
                    "STYLE_UNDERLINED",
                    "I",
                    FieldAccessFlags::PUBLIC | FieldAccessFlags::STATIC | FieldAccessFlags::FINAL,
                ),
                JavaFieldProto::new(
                    "SIZE_SMALL",
                    "I",
                    FieldAccessFlags::PUBLIC | FieldAccessFlags::STATIC | FieldAccessFlags::FINAL,
                ),
                JavaFieldProto::new(
                    "SIZE_MEDIUM",
                    "I",
                    FieldAccessFlags::PUBLIC | FieldAccessFlags::STATIC | FieldAccessFlags::FINAL,
                ),
                JavaFieldProto::new(
                    "SIZE_LARGE",
                    "I",
                    FieldAccessFlags::PUBLIC | FieldAccessFlags::STATIC | FieldAccessFlags::FINAL,
                ),
            ],
            access_flags: ClassAccessFlags::PUBLIC | ClassAccessFlags::FINAL,
        }
    }

    async fn cl_init(jvm: &Jvm, _: &mut WieJvmContext) -> JvmResult<()> {
        tracing::debug!("javax.microedition.lcdui.Font::<clinit>");

        jvm.put_static_field("javax/microedition/lcdui/Font", "FACE_SYSTEM", "I", 0).await?;
        jvm.put_static_field("javax/microedition/lcdui/Font", "FACE_MONOSPACE", "I", 32).await?;
        jvm.put_static_field("javax/microedition/lcdui/Font", "FACE_PROPORTIONAL", "I", 64)
            .await?;
        jvm.put_static_field("javax/microedition/lcdui/Font", "STYLE_PLAIN", "I", 0).await?;
        jvm.put_static_field("javax/microedition/lcdui/Font", "STYLE_BOLD", "I", 1).await?;
        jvm.put_static_field("javax/microedition/lcdui/Font", "STYLE_ITALIC", "I", 2).await?;
        jvm.put_static_field("javax/microedition/lcdui/Font", "STYLE_UNDERLINED", "I", 4).await?;
        jvm.put_static_field("javax/microedition/lcdui/Font", "SIZE_MEDIUM", "I", 0).await?;
        jvm.put_static_field("javax/microedition/lcdui/Font", "SIZE_SMALL", "I", 8).await?;
        jvm.put_static_field("javax/microedition/lcdui/Font", "SIZE_LARGE", "I", 16).await?;

        Ok(())
    }

    async fn init(_: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Font>) -> JvmResult<()> {
        tracing::warn!("stub javax.microedition.lcdui.Font::<init>({this:?})");

        Ok(())
    }

    async fn get_height(jvm: &Jvm, context: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<i32> {
        tracing::warn!("stub javax.microedition.lcdui.Font::getHeight");

        let scale = context.system().render_scale();
        if scale > 1 {
            return Ok(Self::scaled(jvm, &this, scale).await?.height());
        }

        Ok(Self::HEIGHT) // TODO: hardcoded
    }

    /// This font on a title drawing at a render scale (`Otterpebble-Render-Scale`): there — and only there — the
    /// size and the bold bit it was asked for are honoured, each size an em of whole pixels a grid unit of the
    /// host font. The sizes, their line heights and what a character advances: `ScaledFont`.
    pub(crate) async fn scaled(jvm: &Jvm, this: &ClassInstanceRef<Self>, scale: u32) -> JvmResult<ScaledFont> {
        if this.is_null() {
            return Ok(ScaledFont::new(scale, ScaledFontSize::Medium, false));
        }
        let size: i32 = jvm.get_field(this, "javax/microedition/lcdui/Font", "size", "I").await?;
        let style: i32 = jvm.get_field(this, "javax/microedition/lcdui/Font", "style", "I").await?;
        let size = match size {
            8 => ScaledFontSize::Small,
            16 => ScaledFontSize::Large,
            _ => ScaledFontSize::Medium,
        };

        Ok(ScaledFont::new(scale, size, style & 1 != 0))
    }

    // The stub font has no real ascent metric; baseline is derived from getHeight as
    // height * 4 / 5 (floored). MIDP baseline ≈ ascent, which is most of the font
    // height minus descent, so 4/5 is a reasoned approximation (e.g. height 12 → 9).
    async fn get_baseline_position(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<i32> {
        tracing::debug!("javax.microedition.lcdui.Font::getBaselinePosition");

        let height: i32 = jvm.invoke_virtual(&this, "javax/microedition/lcdui/Font", "getHeight", "()I", ()).await?;

        Ok(height * 4 / 5)
    }

    async fn get_default_font(jvm: &Jvm, _: &mut WieJvmContext) -> JvmResult<ClassInstanceRef<Self>> {
        tracing::warn!("stub javax.microedition.lcdui.Font::getDefaultFont");

        let instance = jvm.new_class("javax/microedition/lcdui/Font", "()V", []).await?;

        Ok(instance.into())
    }

    async fn get_font(jvm: &Jvm, _: &mut WieJvmContext, face: i32, style: i32, size: i32) -> JvmResult<ClassInstanceRef<Font>> {
        tracing::warn!("stub javax.microedition.lcdui.Font::getFont({face:?}, {style:?}, {size:?})");

        let mut instance: ClassInstanceRef<Font> = jvm.new_class("javax/microedition/lcdui/Font", "()V", []).await?.into();
        jvm.put_field(&mut instance, "javax/microedition/lcdui/Font", "face", "I", face).await?;
        jvm.put_field(&mut instance, "javax/microedition/lcdui/Font", "style", "I", style).await?;
        jvm.put_field(&mut instance, "javax/microedition/lcdui/Font", "size", "I", size).await?;

        Ok(instance)
    }

    async fn get_font_by_specifier(jvm: &Jvm, _: &mut WieJvmContext, font_specifier: i32) -> JvmResult<ClassInstanceRef<Font>> {
        tracing::warn!("stub javax.microedition.lcdui.Font::getFont({font_specifier})");

        jvm.invoke_static("javax/microedition/lcdui/Font", "getDefaultFont", "()Ljavax/microedition/lcdui/Font;", ())
            .await
    }

    async fn get_face(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Font>) -> JvmResult<i32> {
        jvm.get_field(&this, "javax/microedition/lcdui/Font", "face", "I").await
    }

    async fn get_style(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Font>) -> JvmResult<i32> {
        jvm.get_field(&this, "javax/microedition/lcdui/Font", "style", "I").await
    }

    async fn get_size(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Font>) -> JvmResult<i32> {
        jvm.get_field(&this, "javax/microedition/lcdui/Font", "size", "I").await
    }

    async fn style_bit(jvm: &Jvm, this: &ClassInstanceRef<Font>, bit: i32) -> JvmResult<bool> {
        let style: i32 = jvm.get_field(this, "javax/microedition/lcdui/Font", "style", "I").await?;

        Ok(if bit == 0 { style == 0 } else { style & bit != 0 })
    }

    async fn is_plain(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Font>) -> JvmResult<bool> {
        Self::style_bit(jvm, &this, 0).await
    }

    async fn is_bold(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Font>) -> JvmResult<bool> {
        Self::style_bit(jvm, &this, 1).await
    }

    async fn is_italic(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Font>) -> JvmResult<bool> {
        Self::style_bit(jvm, &this, 2).await
    }

    async fn is_underlined(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Font>) -> JvmResult<bool> {
        Self::style_bit(jvm, &this, 4).await
    }

    async fn string_width(jvm: &Jvm, context: &mut WieJvmContext, this: ClassInstanceRef<Self>, string: ClassInstanceRef<String>) -> JvmResult<i32> {
        tracing::warn!("stub javax.microedition.lcdui.Font::stringWidth({string:?})");

        let string = JavaLangString::to_rust_string(jvm, &string).await?;
        let scale = context.system().render_scale();
        if scale > 1 {
            return Ok(Self::scaled(jvm, &this, scale)
                .await?
                .string_width(context.system().platform().font(), &string));
        }

        Ok(string_width(context.system().platform().font(), &string, 10.0) as _)
    }

    async fn substring_width(
        jvm: &Jvm,
        context: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        string: ClassInstanceRef<String>,
        offset: i32,
        len: i32,
    ) -> JvmResult<i32> {
        tracing::warn!("stub javax.microedition.lcdui.Font::substringWidth({string:?}, {offset:?}, {len:?})");

        let string = JavaLangString::to_rust_string(jvm, &string).await?;
        let substring = string.chars().skip(offset as usize).take(len as usize).collect::<RustString>();
        let scale = context.system().render_scale();
        if scale > 1 {
            return Ok(Self::scaled(jvm, &this, scale)
                .await?
                .string_width(context.system().platform().font(), &substring));
        }

        Ok(string_width(context.system().platform().font(), &substring, 10.0) as _)
    }

    async fn char_width(jvm: &Jvm, context: &mut WieJvmContext, this: ClassInstanceRef<Self>, char: JavaChar) -> JvmResult<i32> {
        tracing::warn!("stub javax.microedition.lcdui.Font::charWidth({char:?})");

        let string = RustString::from_utf16(&[char]).unwrap();
        let scale = context.system().render_scale();
        if scale > 1 {
            return Ok(Self::scaled(jvm, &this, scale)
                .await?
                .string_width(context.system().platform().font(), &string));
        }

        Ok(string_width(context.system().platform().font(), &string, 10.0) as _)
    }

    async fn chars_width(
        jvm: &Jvm,
        context: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        chars: ClassInstanceRef<Array<JavaChar>>,
        offset: i32,
        len: i32,
    ) -> JvmResult<i32> {
        tracing::warn!("stub javax.microedition.lcdui.Font::charsWidth({chars:?}, {offset:?}, {len:?})");

        let chars = jvm.load_array(&chars, offset as _, len as _).await?;
        let string = RustString::from_utf16(&chars).unwrap();
        let scale = context.system().render_scale();
        if scale > 1 {
            return Ok(Self::scaled(jvm, &this, scale)
                .await?
                .string_width(context.system().platform().font(), &string));
        }

        Ok(string_width(context.system().platform().font(), &string, 10.0) as _)
    }
}

#[cfg(test)]
mod test {
    use alloc::boxed::Box;

    use jvm::ClassInstanceRef;

    use test_utils::run_jvm_test;
    use wie_util::Result;

    use crate::{classes::javax::microedition::lcdui::Font, get_protos};

    #[test]
    fn test_baseline_position() -> Result<()> {
        run_jvm_test(Box::new([get_protos().into()]), |jvm| async move {
            let font: ClassInstanceRef<Font> = jvm
                .invoke_static("javax/microedition/lcdui/Font", "getDefaultFont", "()Ljavax/microedition/lcdui/Font;", ())
                .await?;

            let height: i32 = jvm.invoke_virtual(&font, "javax/microedition/lcdui/Font", "getHeight", "()I", ()).await?;
            let baseline: i32 = jvm
                .invoke_virtual(&font, "javax/microedition/lcdui/Font", "getBaselinePosition", "()I", ())
                .await?;

            // baseline = floor(height * 4 / 5), strictly inside the font box
            assert_eq!(baseline, height * 4 / 5);
            assert_eq!(baseline, 9); // stub height 12 → 9
            assert!(baseline < height);

            Ok(())
        })
    }
}
