use alloc::{boxed::Box, vec, vec::Vec};

use jvm::{Array, ClassInstance, ClassInstanceRef, Jvm, Result as JvmResult};
use jvm_class_proto::{JavaFieldProto, JavaMethodProto};
use jvm_types::{ClassAccessFlags, FieldAccessFlags, MethodAccessFlags};

use wie_jvm_support::{WieJavaClassProto, WieJvmContext};
use wie_midp::classes::javax::microedition::lcdui::Image;

const CLASS: &str = "mmpp/microedition/lcdui/GraphicsX";
const GRAPHICS: &str = "javax/microedition/lcdui/Graphics";
const IMAGE: &str = "javax/microedition/lcdui/Image";
const IMAGE_FIELD: &str = "Ljavax/microedition/lcdui/Image;";

/// `Graphics.TOP | Graphics.LEFT`
const TOP_LEFT: i32 = 16 | 4;

// class mmpp.microedition.lcdui.GraphicsX
//
// The `Graphics` of an LG handset: every one it hands a title is this, and a title reaches what MIDP 1.0 lacks —
// blending, XOR, single pixels, polygons — by casting the one `paint` was given. `wie-j2me` names this class as
// the handset's (`Graphics.handsetClass`), so the cast holds.
pub struct GraphicsX;

impl GraphicsX {
    pub fn as_proto() -> WieJavaClassProto {
        WieJavaClassProto {
            name: CLASS,
            parent_class: Some(GRAPHICS),
            interfaces: vec![],
            methods: vec![
                JavaMethodProto::new("<clinit>", "()V", Self::cl_init, MethodAccessFlags::STATIC),
                JavaMethodProto::new("<init>", "(Ljavax/microedition/lcdui/Image;)V", Self::init, MethodAccessFlags::empty()),
                JavaMethodProto::new("setAlpha", "(I)V", Self::set_alpha, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("setXORMode", "(I)V", Self::set_xor_mode, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("setPaintMode", "()V", Self::set_paint_mode, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("getPixel", "(II)I", Self::get_pixel, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("setPixel", "(III)V", Self::set_pixel, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("drawPolyline", "([I[II)V", Self::draw_polyline, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("drawPolygon", "([I[II)V", Self::draw_polygon, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("fillPolygon", "([I[II)V", Self::fill_polygon, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new(
                    "capture",
                    "(IIII)Ljavax/microedition/lcdui/Image;",
                    Self::capture,
                    MethodAccessFlags::PUBLIC,
                ),
            ],
            fields: vec![JavaFieldProto::new(
                "DEFAULT_ALPHA",
                "I",
                FieldAccessFlags::PUBLIC | FieldAccessFlags::STATIC,
            )],
            access_flags: ClassAccessFlags::PUBLIC,
        }
    }

    async fn cl_init(jvm: &Jvm, _: &mut WieJvmContext) -> JvmResult<()> {
        jvm.put_static_field(CLASS, "DEFAULT_ALPHA", "I", 256).await
    }

    async fn init(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>, image: ClassInstanceRef<Image>) -> JvmResult<()> {
        tracing::debug!("mmpp.microedition.lcdui.GraphicsX::<init>({this:?}, {image:?})");

        jvm.invoke_special(&this, GRAPHICS, "<init>", "(Ljavax/microedition/lcdui/Image;)V", (image,))
            .await
    }

    // How much of a drawing covers what is under it: 0 is none of it, and 255 — what a title sets back when it is
    // done — all of it, as is `DEFAULT_ALPHA`'s 256. The emulator's method refuses a value outside 0..=256 and
    // blends nothing; here it is held to that range and drawn, by what already blends WIPI's `Graphics.setAlpha`
    // (the `transparency` of the MIDP graphics, which is this object).
    async fn set_alpha(jvm: &Jvm, _: &mut WieJvmContext, mut this: ClassInstanceRef<Self>, alpha: i32) -> JvmResult<()> {
        tracing::debug!("mmpp.microedition.lcdui.GraphicsX::setAlpha({this:?}, {alpha})");

        jvm.put_field(&mut this, GRAPHICS, "transparency", "I", 255 - alpha.clamp(0, 255)).await
    }

    // What is drawn from here is XORed onto what is there, in `color`, and whole.
    async fn set_xor_mode(jvm: &Jvm, _: &mut WieJvmContext, mut this: ClassInstanceRef<Self>, color: i32) -> JvmResult<()> {
        tracing::debug!("mmpp.microedition.lcdui.GraphicsX::setXORMode({this:?}, {color:#x})");

        let _: () = jvm.invoke_virtual(&this, GRAPHICS, "setColor", "(I)V", (color,)).await?;
        jvm.put_field(&mut this, GRAPHICS, "transparency", "I", 0).await?;
        jvm.put_field(&mut this, GRAPHICS, "xorMode", "Z", true).await
    }

    async fn set_paint_mode(jvm: &Jvm, _: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("mmpp.microedition.lcdui.GraphicsX::setPaintMode({this:?})");

        jvm.put_field(&mut this, GRAPHICS, "xorMode", "Z", false).await
    }

    // 0xRRGGBB of the pixel at a point of the translated plane; a point off the surface reads 0. (The emulator's
    // throws outside the clip. A title that samples one pixel too far would end there, so this does not.)
    async fn get_pixel(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>, x: i32, y: i32) -> JvmResult<i32> {
        tracing::debug!("mmpp.microedition.lcdui.GraphicsX::getPixel({this:?}, {x}, {y})");

        let (x, y) = Self::translated(jvm, &this, x, y).await?;
        let image: ClassInstanceRef<Image> = jvm.get_field(&this, GRAPHICS, "img", IMAGE_FIELD).await?;
        let width: i32 = jvm.invoke_virtual(&image, IMAGE, "getWidth", "()I", ()).await?;
        let height: i32 = jvm.invoke_virtual(&image, IMAGE, "getHeight", "()I", ()).await?;
        if !(0..width).contains(&x) || !(0..height).contains(&y) {
            return Ok(0);
        }
        let pixel: ClassInstanceRef<Array<i32>> = jvm.instantiate_array("I", 1).await?.into();
        let _: () = jvm
            .invoke_virtual(&image, IMAGE, "getRGB", "([IIIIIII)V", (pixel.clone(), 0, 1, x, y, 1, 1))
            .await?;
        let rgb: Vec<i32> = jvm.load_array(&pixel, 0, 1).await?;

        Ok(rgb[0] & 0x00ff_ffff)
    }

    // One pixel in `rgb`, through the clip and the modes like any other drawing; the pen colour is left as it was.
    async fn set_pixel(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>, x: i32, y: i32, rgb: i32) -> JvmResult<()> {
        tracing::debug!("mmpp.microedition.lcdui.GraphicsX::setPixel({this:?}, {x}, {y}, {rgb:#x})");

        let color: i32 = jvm.invoke_virtual(&this, GRAPHICS, "getColor", "()I", ()).await?;
        let _: () = jvm.invoke_virtual(&this, GRAPHICS, "setColor", "(I)V", (rgb,)).await?;
        let _: () = jvm.invoke_virtual(&this, GRAPHICS, "fillRect", "(IIII)V", (x, y, 1, 1)).await?;

        jvm.invoke_virtual(&this, GRAPHICS, "setColor", "(I)V", (color,)).await
    }

    // The first `count` points joined in order.
    async fn draw_polyline(
        jvm: &Jvm,
        _: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        xs: ClassInstanceRef<Array<i32>>,
        ys: ClassInstanceRef<Array<i32>>,
        count: i32,
    ) -> JvmResult<()> {
        tracing::debug!("mmpp.microedition.lcdui.GraphicsX::drawPolyline({this:?}, {xs:?}, {ys:?}, {count})");

        let points = Self::points(jvm, &xs, &ys, count).await?;
        for pair in points.windows(2) {
            Self::line(jvm, &this, pair[0], pair[1]).await?;
        }

        Ok(())
    }

    // The same, and closed: the last point back to the first.
    async fn draw_polygon(
        jvm: &Jvm,
        _: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        xs: ClassInstanceRef<Array<i32>>,
        ys: ClassInstanceRef<Array<i32>>,
        count: i32,
    ) -> JvmResult<()> {
        tracing::debug!("mmpp.microedition.lcdui.GraphicsX::drawPolygon({this:?}, {xs:?}, {ys:?}, {count})");

        let points = Self::points(jvm, &xs, &ys, count).await?;
        for pair in points.windows(2) {
            Self::line(jvm, &this, pair[0], pair[1]).await?;
        }
        if let (Some(&first), Some(&last)) = (points.first(), points.last()) {
            Self::line(jvm, &this, last, first).await?;
        }

        Ok(())
    }

    // ponytail: a fan of triangles from the first point, which is the whole of a convex outline and of the
    // emulator's own method. Scan-fill it if a title draws a concave one.
    async fn fill_polygon(
        jvm: &Jvm,
        _: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        xs: ClassInstanceRef<Array<i32>>,
        ys: ClassInstanceRef<Array<i32>>,
        count: i32,
    ) -> JvmResult<()> {
        tracing::debug!("mmpp.microedition.lcdui.GraphicsX::fillPolygon({this:?}, {xs:?}, {ys:?}, {count})");

        let points = Self::points(jvm, &xs, &ys, count).await?;
        let Some((&(x0, y0), rest)) = points.split_first() else {
            return Ok(());
        };
        for pair in rest.windows(2) {
            let ((x1, y1), (x2, y2)) = (pair[0], pair[1]);
            let _: () = jvm
                .invoke_virtual(&this, GRAPHICS, "fillTriangle", "(IIIIII)V", (x0, y0, x1, y1, x2, y2))
                .await?;
        }

        Ok(())
    }

    // A new image holding the `width` by `height` of the surface at a point of the translated plane; what lies
    // off the surface is left as a new image is.
    async fn capture(
        jvm: &Jvm,
        _: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        x: i32,
        y: i32,
        width: i32,
        height: i32,
    ) -> JvmResult<ClassInstanceRef<Image>> {
        tracing::debug!("mmpp.microedition.lcdui.GraphicsX::capture({this:?}, {x}, {y}, {width}, {height})");

        if width <= 0 || height <= 0 {
            return Err(jvm
                .exception("java/lang/IllegalArgumentException", "width and height must be positive")
                .await);
        }
        let (x, y) = Self::translated(jvm, &this, x, y).await?;
        let source: ClassInstanceRef<Image> = jvm.get_field(&this, GRAPHICS, "img", IMAGE_FIELD).await?;
        let captured: ClassInstanceRef<Image> = jvm
            .invoke_static(IMAGE, "createImage", "(II)Ljavax/microedition/lcdui/Image;", (width, height))
            .await?;
        let graphics: Box<dyn ClassInstance> = jvm
            .invoke_virtual(&captured, IMAGE, "getGraphics", "()Ljavax/microedition/lcdui/Graphics;", ())
            .await?;
        let _: () = jvm
            .invoke_virtual(
                &graphics,
                GRAPHICS,
                "drawImage",
                "(Ljavax/microedition/lcdui/Image;III)V",
                (source, -x, -y, TOP_LEFT),
            )
            .await?;

        Ok(captured)
    }

    async fn translated(jvm: &Jvm, this: &ClassInstanceRef<Self>, x: i32, y: i32) -> JvmResult<(i32, i32)> {
        let translate_x: i32 = jvm.invoke_virtual(this, GRAPHICS, "getTranslateX", "()I", ()).await?;
        let translate_y: i32 = jvm.invoke_virtual(this, GRAPHICS, "getTranslateY", "()I", ()).await?;

        Ok((x.saturating_add(translate_x), y.saturating_add(translate_y)))
    }

    /// The first `count` points of the two arrays. As a loop over them would: nothing for a count below one, and
    /// the exception of the array that ends first.
    async fn points(jvm: &Jvm, xs: &ClassInstanceRef<Array<i32>>, ys: &ClassInstanceRef<Array<i32>>, count: i32) -> JvmResult<Vec<(i32, i32)>> {
        if xs.is_null() || ys.is_null() {
            return Err(jvm.exception("java/lang/NullPointerException", "points are null").await);
        }
        if count <= 0 {
            return Ok(Vec::new());
        }
        let count = count as usize;
        if count > jvm.array_length(xs).await? || count > jvm.array_length(ys).await? {
            return Err(jvm
                .exception("java/lang/ArrayIndexOutOfBoundsException", "fewer points than the count")
                .await);
        }
        let xs: Vec<i32> = jvm.load_array(xs, 0, count).await?;
        let ys: Vec<i32> = jvm.load_array(ys, 0, count).await?;

        Ok(xs.into_iter().zip(ys).collect())
    }

    async fn line(jvm: &Jvm, this: &ClassInstanceRef<Self>, from: (i32, i32), to: (i32, i32)) -> JvmResult<()> {
        jvm.invoke_virtual(this, GRAPHICS, "drawLine", "(IIII)V", (from.0, from.1, to.0, to.1))
            .await
    }
}

#[cfg(test)]
mod tests {
    use alloc::{boxed::Box, vec, vec::Vec};

    use jvm::{Array, ClassInstance, ClassInstanceRef, Jvm, Result as JvmResult, runtime::JavaLangString};
    use test_utils::run_jvm_test;
    use wie_jvm_support::WieJavaClassProto;
    use wie_midp::classes::javax::microedition::lcdui::Image;

    use super::{CLASS, GRAPHICS, IMAGE};

    const WHITE: i32 = 0xffffff;

    fn protos() -> Box<[Box<[WieJavaClassProto]>]> {
        Box::new([wie_midp::get_protos().into(), crate::get_protos().into()])
    }

    async fn name_the_handset_class(jvm: &Jvm) -> JvmResult<()> {
        let class = JavaLangString::from_rust_string(jvm, crate::GRAPHICS_CLASS).await?;
        jvm.put_static_field(GRAPHICS, "handsetClass", "Ljava/lang/String;", class).await
    }

    /// An image painted white, and the graphics it answers.
    async fn surface(jvm: &Jvm, width: i32, height: i32) -> JvmResult<(ClassInstanceRef<Image>, Box<dyn ClassInstance>)> {
        let image: ClassInstanceRef<Image> = jvm
            .invoke_static(IMAGE, "createImage", "(II)Ljavax/microedition/lcdui/Image;", (width, height))
            .await?;
        let graphics: Box<dyn ClassInstance> = jvm
            .invoke_virtual(&image, IMAGE, "getGraphics", "()Ljavax/microedition/lcdui/Graphics;", ())
            .await?;
        fill(jvm, &*graphics, WHITE, 0, 0, width, height).await?;
        let _: () = jvm.invoke_virtual(&graphics, GRAPHICS, "setColor", "(I)V", (0,)).await?;

        Ok((image, graphics))
    }

    async fn pixel(jvm: &Jvm, image: &ClassInstanceRef<Image>, x: i32, y: i32) -> JvmResult<i32> {
        let rgb: ClassInstanceRef<Array<i32>> = jvm.instantiate_array("I", 1).await?.into();
        let _: () = jvm
            .invoke_virtual(image, IMAGE, "getRGB", "([IIIIIII)V", (rgb.clone(), 0, 1, x, y, 1, 1))
            .await?;
        let rgb: Vec<i32> = jvm.load_array(&rgb, 0, 1).await?;

        Ok(rgb[0] & 0x00ff_ffff)
    }

    async fn fill(jvm: &Jvm, graphics: &dyn ClassInstance, color: i32, x: i32, y: i32, width: i32, height: i32) -> JvmResult<()> {
        let _: () = jvm.invoke_virtual(graphics, GRAPHICS, "setColor", "(I)V", (color,)).await?;
        jvm.invoke_virtual(graphics, GRAPHICS, "fillRect", "(IIII)V", (x, y, width, height)).await
    }

    // The cast a title makes in `paint` holds on the handset that names this class, and only there: a host that
    // names none (SKVM, which shares wie-midp) keeps handing out plain `Graphics`.
    #[test]
    fn a_graphics_is_a_graphics_x_once_the_handset_names_it() -> wie_util::Result<()> {
        run_jvm_test(protos(), |jvm| async move {
            let (_, plain) = surface(&jvm, 4, 4).await?;
            assert!(!jvm.is_instance(&*plain, CLASS));

            name_the_handset_class(&jvm).await?;
            let (image, graphics) = surface(&jvm, 4, 4).await?;
            assert!(jvm.is_instance(&*graphics, CLASS));
            assert!(jvm.is_instance(&*graphics, GRAPHICS));
            // and it draws as the `Graphics` it is
            fill(&jvm, &*graphics, 0x123456, 0, 0, 4, 4).await?;
            assert_eq!(pixel(&jvm, &image, 3, 3).await?, 0x123456);

            let canvas = jvm.new_class("javax/microedition/lcdui/game/GameCanvas", "(Z)V", (false,)).await?;
            let buffer: Box<dyn ClassInstance> = jvm
                .invoke_virtual(
                    &canvas,
                    "javax/microedition/lcdui/game/GameCanvas",
                    "getGraphics",
                    "()Ljavax/microedition/lcdui/Graphics;",
                    (),
                )
                .await?;
            assert!(jvm.is_instance(&*buffer, CLASS));

            Ok(())
        })
    }

    // A title dims a screen with `setAlpha(80)` and a dark fill, then sets 255 back: the fill is blended, and what
    // is drawn after is whole. Stored and not drawn (the emulator's method), the dimmed screen is a solid block.
    #[test]
    fn set_alpha_blends_what_is_drawn_until_it_is_set_back() -> wie_util::Result<()> {
        run_jvm_test(protos(), |jvm| async move {
            name_the_handset_class(&jvm).await?;
            let (image, graphics) = surface(&jvm, 4, 4).await?;

            let _: () = jvm.invoke_virtual(&graphics, CLASS, "setAlpha", "(I)V", (128,)).await?;
            fill(&jvm, &*graphics, 0, 0, 0, 2, 4).await?;
            let blended = pixel(&jvm, &image, 0, 0).await?;
            for shift in [16, 8, 0] {
                let channel = (blended >> shift) & 0xff;
                assert!((120..=135).contains(&channel), "half of black over white, got {blended:#08x}");
            }
            assert_eq!(pixel(&jvm, &image, 2, 0).await?, WHITE);

            let _: () = jvm.invoke_virtual(&graphics, CLASS, "setAlpha", "(I)V", (0,)).await?;
            fill(&jvm, &*graphics, 0, 2, 0, 2, 4).await?;
            assert_eq!(pixel(&jvm, &image, 2, 0).await?, WHITE, "alpha 0 draws nothing");

            for whole in [255, 256, 1000] {
                let _: () = jvm.invoke_virtual(&graphics, CLASS, "setAlpha", "(I)V", (whole,)).await?;
                fill(&jvm, &*graphics, 0x0000ff, 2, 0, 2, 4).await?;
                assert_eq!(pixel(&jvm, &image, 2, 0).await?, 0x0000ff, "alpha {whole} covers");
                fill(&jvm, &*graphics, WHITE, 2, 0, 2, 4).await?;
            }
            let default_alpha: i32 = jvm.get_static_field(CLASS, "DEFAULT_ALPHA", "I").await?;
            assert_eq!(default_alpha, 256);

            Ok(())
        })
    }

    #[test]
    fn xor_mode_draws_in_its_colour_until_paint_mode() -> wie_util::Result<()> {
        run_jvm_test(protos(), |jvm| async move {
            name_the_handset_class(&jvm).await?;
            let (image, graphics) = surface(&jvm, 4, 4).await?;

            let _: () = jvm.invoke_virtual(&graphics, CLASS, "setAlpha", "(I)V", (10,)).await?;
            let _: () = jvm.invoke_virtual(&graphics, CLASS, "setXORMode", "(I)V", (0x00ff00,)).await?;
            assert_eq!(jvm.invoke_virtual::<_, i32>(&graphics, GRAPHICS, "getColor", "()I", ()).await?, 0x00ff00);
            let _: () = jvm.invoke_virtual(&graphics, GRAPHICS, "fillRect", "(IIII)V", (0, 0, 4, 4)).await?;
            assert_eq!(pixel(&jvm, &image, 1, 1).await?, WHITE ^ 0x00ff00, "white XOR the colour, whole");
            let _: () = jvm.invoke_virtual(&graphics, GRAPHICS, "fillRect", "(IIII)V", (0, 0, 4, 4)).await?;
            assert_eq!(pixel(&jvm, &image, 1, 1).await?, WHITE, "twice is what was there");

            let _: () = jvm.invoke_virtual(&graphics, CLASS, "setPaintMode", "()V", ()).await?;
            let _: () = jvm.invoke_virtual(&graphics, GRAPHICS, "fillRect", "(IIII)V", (0, 0, 4, 4)).await?;
            assert_eq!(pixel(&jvm, &image, 1, 1).await?, 0x00ff00);

            Ok(())
        })
    }

    #[test]
    fn pixels_are_set_and_read_on_the_translated_plane() -> wie_util::Result<()> {
        run_jvm_test(protos(), |jvm| async move {
            name_the_handset_class(&jvm).await?;
            let (image, graphics) = surface(&jvm, 8, 8).await?;

            let _: () = jvm.invoke_virtual(&graphics, GRAPHICS, "setColor", "(I)V", (0x112233,)).await?;
            let _: () = jvm.invoke_virtual(&graphics, GRAPHICS, "translate", "(II)V", (2, 3)).await?;
            let _: () = jvm.invoke_virtual(&graphics, CLASS, "setPixel", "(III)V", (1, 1, 0xff0000)).await?;
            assert_eq!(pixel(&jvm, &image, 3, 4).await?, 0xff0000);
            assert_eq!(pixel(&jvm, &image, 1, 1).await?, WHITE);
            assert_eq!(
                jvm.invoke_virtual::<_, i32>(&graphics, CLASS, "getPixel", "(II)I", (1, 1)).await?,
                0xff0000
            );
            assert_eq!(jvm.invoke_virtual::<_, i32>(&graphics, CLASS, "getPixel", "(II)I", (0, 0)).await?, WHITE);
            // the pen is the title's own again
            assert_eq!(jvm.invoke_virtual::<_, i32>(&graphics, GRAPHICS, "getColor", "()I", ()).await?, 0x112233);
            // off the surface: nothing is read, nothing thrown, nothing drawn
            for (x, y) in [(-3, 0), (0, -4), (6, 0), (0, 5)] {
                assert_eq!(jvm.invoke_virtual::<_, i32>(&graphics, CLASS, "getPixel", "(II)I", (x, y)).await?, 0);
                let _: () = jvm.invoke_virtual(&graphics, CLASS, "setPixel", "(III)V", (x, y, 0)).await?;
            }

            Ok(())
        })
    }

    #[test]
    fn polygons_join_fill_and_close_their_points() -> wie_util::Result<()> {
        run_jvm_test(protos(), |jvm| async move {
            name_the_handset_class(&jvm).await?;
            // a square, corner to corner, and one point the count leaves out
            let mut xs = jvm.instantiate_array("I", 5).await?;
            jvm.store_array(&mut xs, 0, vec![1, 6, 6, 1, 0]).await?;
            let mut ys = jvm.instantiate_array("I", 5).await?;
            jvm.store_array(&mut ys, 0, vec![1, 1, 6, 6, 0]).await?;

            let (image, graphics) = surface(&jvm, 8, 8).await?;
            let _: () = jvm.invoke_virtual(&graphics, GRAPHICS, "setColor", "(I)V", (0,)).await?;
            let _: () = jvm
                .invoke_virtual(&graphics, CLASS, "drawPolyline", "([I[II)V", (xs.clone(), ys.clone(), 4))
                .await?;
            assert_eq!(pixel(&jvm, &image, 3, 1).await?, 0, "top");
            assert_eq!(pixel(&jvm, &image, 6, 3).await?, 0, "right");
            assert_eq!(pixel(&jvm, &image, 3, 6).await?, 0, "bottom");
            assert_eq!(pixel(&jvm, &image, 1, 3).await?, WHITE, "a polyline is left open");
            assert_eq!(pixel(&jvm, &image, 3, 3).await?, WHITE);
            assert_eq!(pixel(&jvm, &image, 0, 0).await?, WHITE, "the fifth point is past the count");

            let _: () = jvm
                .invoke_virtual(&graphics, CLASS, "drawPolygon", "([I[II)V", (xs.clone(), ys.clone(), 4))
                .await?;
            assert_eq!(pixel(&jvm, &image, 1, 3).await?, 0, "a polygon is closed");
            assert_eq!(pixel(&jvm, &image, 3, 3).await?, WHITE);

            let _: () = jvm
                .invoke_virtual(&graphics, CLASS, "fillPolygon", "([I[II)V", (xs.clone(), ys.clone(), 4))
                .await?;
            assert_eq!(pixel(&jvm, &image, 3, 3).await?, 0);
            assert_eq!(pixel(&jvm, &image, 4, 2).await?, 0);
            assert_eq!(pixel(&jvm, &image, 2, 4).await?, 0);
            assert_eq!(pixel(&jvm, &image, 7, 7).await?, WHITE);

            // no points, and more points than there are
            for method in ["drawPolyline", "drawPolygon", "fillPolygon"] {
                let _: () = jvm
                    .invoke_virtual(&graphics, CLASS, method, "([I[II)V", (xs.clone(), ys.clone(), 0))
                    .await?;
                let past: JvmResult<()> = jvm
                    .invoke_virtual(&graphics, CLASS, method, "([I[II)V", (xs.clone(), ys.clone(), 6))
                    .await;
                assert!(past.is_err(), "{method} past the arrays");
            }

            Ok(())
        })
    }

    #[test]
    fn capture_copies_a_part_of_the_surface() -> wie_util::Result<()> {
        run_jvm_test(protos(), |jvm| async move {
            name_the_handset_class(&jvm).await?;
            let (_, graphics) = surface(&jvm, 8, 8).await?;
            fill(&jvm, &*graphics, 0xff0000, 4, 4, 4, 4).await?;

            let captured: ClassInstanceRef<Image> = jvm
                .invoke_virtual(&graphics, CLASS, "capture", "(IIII)Ljavax/microedition/lcdui/Image;", (3, 3, 4, 2))
                .await?;
            assert_eq!(jvm.invoke_virtual::<_, i32>(&captured, IMAGE, "getWidth", "()I", ()).await?, 4);
            assert_eq!(jvm.invoke_virtual::<_, i32>(&captured, IMAGE, "getHeight", "()I", ()).await?, 2);
            assert_eq!(pixel(&jvm, &captured, 0, 0).await?, WHITE);
            assert_eq!(pixel(&jvm, &captured, 1, 0).await?, WHITE);
            assert_eq!(pixel(&jvm, &captured, 1, 1).await?, 0xff0000);
            assert_eq!(pixel(&jvm, &captured, 3, 1).await?, 0xff0000);

            let empty: JvmResult<ClassInstanceRef<Image>> = jvm
                .invoke_virtual(&graphics, CLASS, "capture", "(IIII)Ljavax/microedition/lcdui/Image;", (0, 0, 0, 2))
                .await;
            assert!(empty.is_err());

            Ok(())
        })
    }
}
