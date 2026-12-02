//! A title drawing at a render scale (`System::render_scale` > 1 — wie-j2me sets it on `Otterpebble-Render-Scale`),
//! through the MIDP classes: what the title is told stays in its own units, what lands on the image is `scale`
//! pixels a unit. The drawing itself is tested in `wie_backend::canvas` (`scaled.rs`).

use alloc::{boxed::Box, vec, vec::Vec};

use jvm::{ClassInstance, ClassInstanceRef, Jvm, Result as JvmResult, runtime::JavaLangString};

use test_utils::{TestPlatform, run_jvm_test_with_system};
use wie_backend::{
    System,
    canvas::{ArgbPixel, PixelType, ScaledFont, ScaledFontSize, VecImageBuffer, encode_png},
};
use wie_util::Result;

use crate::{
    classes::javax::microedition::lcdui::{Font, Image},
    get_protos,
};

const G: &str = "javax/microedition/lcdui/Graphics";
const I: &str = "javax/microedition/lcdui/Image";
const F: &str = "javax/microedition/lcdui/Font";
const TOP_LEFT: i32 = 16 | 4;

fn at_scale<T, Fut>(scale: u32, test: T) -> Result<()>
where
    T: FnOnce(Jvm, System) -> Fut + Send + 'static,
    Fut: Future<Output = JvmResult<()>> + Send,
{
    run_jvm_test_with_system(Box::new([get_protos().into()]), Box::new(TestPlatform::new()), move |jvm, system| {
        system.set_render_scale(scale);
        test(jvm, system)
    })
}

async fn mutable(jvm: &Jvm, w: i32, h: i32) -> JvmResult<(ClassInstanceRef<Image>, Box<dyn ClassInstance>)> {
    let image: ClassInstanceRef<Image> = jvm
        .invoke_static(I, "createImage", "(II)Ljavax/microedition/lcdui/Image;", (w, h))
        .await?;
    let graphics = jvm.new_class(G, "(Ljavax/microedition/lcdui/Image;)V", (image.clone(),)).await?;

    Ok((image, graphics))
}

#[allow(clippy::borrowed_box)] // invoke_virtual takes &Box
async fn fill(jvm: &Jvm, g: &Box<dyn ClassInstance>, color: i32, (x, y, w, h): (i32, i32, i32, i32)) -> JvmResult<()> {
    let _: () = jvm.invoke_virtual(g, G, "setColor", "(I)V", (color,)).await?;
    jvm.invoke_virtual(g, G, "fillRect", "(IIII)V", (x, y, w, h)).await
}

// The pixels behind a scaled image, row by row, and how many a row.
async fn backing(jvm: &Jvm, image: &ClassInstanceRef<Image>, scale: u32) -> JvmResult<(Vec<u32>, u32)> {
    let view = Image::image(jvm, image).await?;
    let (inner, pixels) = view.scaled().expect("a scaled image");
    assert_eq!(inner, scale);
    assert_eq!((pixels.width(), pixels.height()), (view.width() * scale, view.height() * scale));

    Ok((pixels.colors().into_iter().map(ArgbPixel::from_color).collect(), pixels.width()))
}

async fn get_rgb(jvm: &Jvm, image: &ClassInstanceRef<Image>, w: i32, h: i32) -> JvmResult<Vec<i32>> {
    let out = jvm.instantiate_array("I", (w * h) as usize).await?;
    let _: () = jvm
        .invoke_virtual(image, I, "getRGB", "([IIIIIII)V", (out.clone(), 0, w, 0, 0, w, h))
        .await?;

    jvm.load_array(&out, 0, (w * h) as usize).await
}

async fn named(jvm: &Jvm, name: &str) -> JvmResult<ClassInstanceRef<Image>> {
    let name = JavaLangString::from_rust_string(jvm, name).await?;

    jvm.invoke_static(I, "createImage", "(Ljava/lang/String;)Ljavax/microedition/lcdui/Image;", (name,))
        .await
}

// A w×h picture whose every pixel differs, as the PNG a title would carry.
fn png(w: u32, h: u32, salt: u32) -> (Vec<u8>, Vec<u32>) {
    let pixels: Vec<u32> = (0..w * h).map(|i| 0xff000000 | (salt << 16) | (i * 7 + 1)).collect();
    let bytes = encode_png(&VecImageBuffer::<ArgbPixel>::from_raw(w, h, pixels.clone())).unwrap();

    (bytes, pixels)
}

// createImage(w, h): the size the title asked for, `scale`² pixels behind each of its pixels, read back in its units.
#[test]
fn a_mutable_image_is_the_titles_size_over_scaled_pixels() -> Result<()> {
    for scale in 2..=4u32 {
        at_scale(scale, move |jvm, _| async move {
            let (image, g) = mutable(&jvm, 5, 4).await?;
            let size: (i32, i32) = (
                jvm.invoke_virtual(&image, I, "getWidth", "()I", ()).await?,
                jvm.invoke_virtual(&image, I, "getHeight", "()I", ()).await?,
            );
            assert_eq!(size, (5, 4));
            assert!(jvm.invoke_virtual::<_, bool>(&image, I, "isMutable", "()Z", ()).await?);
            // a Graphics over it clips to the title's units
            let clip: (i32, i32) = (
                jvm.invoke_virtual(&g, G, "getClipWidth", "()I", ()).await?,
                jvm.invoke_virtual(&g, G, "getClipHeight", "()I", ()).await?,
            );
            assert_eq!(clip, (5, 4));

            fill(&jvm, &g, 0x336699, (1, 1, 3, 2)).await?;
            let (pixels, width) = backing(&jvm, &image, scale).await?;
            for (i, pixel) in pixels.iter().enumerate() {
                let (x, y) = (i as u32 % width / scale, i as u32 / width / scale);
                let inside = (1..4).contains(&x) && (1..3).contains(&y);
                assert_eq!(*pixel, if inside { 0xff336699 } else { 0 }, "pixel {i} at scale {scale}");
            }
            let read = get_rgb(&jvm, &image, 5, 4).await?;
            let expected: Vec<i32> = (0..20)
                .map(|i| {
                    if (1..4).contains(&(i % 5)) && (1..3).contains(&(i / 5)) {
                        0xff336699u32 as i32
                    } else {
                        0
                    }
                })
                .collect();
            assert_eq!(read, expected);

            Ok(())
        })?;
    }

    Ok(())
}

// The font is told in the title's units and drawn in whole pixels: what stringWidth and getHeight answer is the box
// the ink is in, a size and a bold font are honoured, and nothing but the two colours reaches the image.
#[test]
fn text_is_drawn_in_whole_pixels_inside_the_box_the_font_gives() -> Result<()> {
    for scale in 2..=4u32 {
        at_scale(scale, move |jvm, system| async move {
            let text = "가나 Aa 12";
            let string = JavaLangString::from_rust_string(&jvm, text).await?;
            let host_font = system.platform().font().clone();
            let mut inks = Vec::new();
            for (style, size, expected_size) in [
                (0, 0, ScaledFontSize::Medium),
                (1, 0, ScaledFontSize::Medium),
                (0, 16, ScaledFontSize::Large),
                (0, 8, ScaledFontSize::Small),
            ] {
                let font: ClassInstanceRef<Font> = if style == 0 && size == 0 {
                    jvm.invoke_static(F, "getDefaultFont", "()Ljavax/microedition/lcdui/Font;", ()).await?
                } else {
                    jvm.invoke_static(F, "getFont", "(III)Ljavax/microedition/lcdui/Font;", (0, style, size))
                        .await?
                };
                let expected = ScaledFont::new(scale, expected_size, style == 1);
                let height: i32 = jvm.invoke_virtual(&font, F, "getHeight", "()I", ()).await?;
                let width: i32 = jvm
                    .invoke_virtual(&font, F, "stringWidth", "(Ljava/lang/String;)I", (string.clone(),))
                    .await?;
                assert_eq!((height, width), (expected.height(), expected.string_width(&host_font, text)));
                if expected_size == ScaledFontSize::Medium {
                    assert_eq!(height, Font::HEIGHT, "Medium keeps the line height every title is told");
                }
                let mut characters = 0;
                for c in text.encode_utf16() {
                    characters += jvm.invoke_virtual::<_, i32>(&font, F, "charWidth", "(C)I", (c,)).await?;
                }
                assert_eq!(characters, width);
                let part: i32 = jvm
                    .invoke_virtual(&font, F, "substringWidth", "(Ljava/lang/String;II)I", (string.clone(), 3, 2))
                    .await?;
                assert_eq!(part, expected.string_width(&host_font, "Aa"));
                let mut chars = jvm.instantiate_array("C", 2).await?;
                jvm.store_array(&mut chars, 0, "가A".encode_utf16().collect::<Vec<_>>()).await?;
                let pair: i32 = jvm.invoke_virtual(&font, F, "charsWidth", "([CII)I", (chars, 0, 2)).await?;
                assert_eq!(pair, expected.string_width(&host_font, "가A"));

                let (x, y) = (3, 2);
                let (image, g) = mutable(&jvm, 160, 24).await?;
                fill(&jvm, &g, 0xffffff, (0, 0, 160, 24)).await?;
                let _: () = jvm.invoke_virtual(&g, G, "setColor", "(I)V", (0x202020,)).await?;
                let _: () = jvm
                    .invoke_virtual(&g, G, "setFont", "(Ljavax/microedition/lcdui/Font;)V", (font,))
                    .await?;
                let _: () = jvm
                    .invoke_virtual(&g, G, "drawString", "(Ljava/lang/String;III)V", (string.clone(), x, y, TOP_LEFT))
                    .await?;
                let (pixels, row) = backing(&jvm, &image, scale).await?;
                let mut ink = 0;
                for (i, pixel) in pixels.iter().enumerate() {
                    if *pixel == 0xffffffff {
                        continue;
                    }
                    assert_eq!(*pixel, 0xff202020, "a pixel between the two colours: a soft edge");
                    ink += 1;
                    let (px, py) = ((i as u32 % row) as i32, (i as u32 / row) as i32);
                    let s = scale as i32;
                    // bold smears at most half a grid unit past the last advance
                    let smear = if style == 1 { expected.px() as i32 / 32 + 1 } else { 0 };
                    assert!((x * s..(x + width) * s + smear).contains(&px) && (y * s..(y + height) * s).contains(&py));
                }
                assert!(ink > 0);
                inks.push(ink);
            }
            // plain Medium, bold Medium, Large, Small
            assert!(inks[1] > inks[0] && inks[2] > inks[0] && inks[3] <= inks[0], "{inks:?}");

            Ok(())
        })?;
    }

    Ok(())
}

// drawChar, drawChars and drawSubstring take the same road as drawString.
#[test]
fn every_text_call_draws_the_same_glyphs() -> Result<()> {
    at_scale(3, |jvm, _| async move {
        let string = JavaLangString::from_rust_string(&jvm, "x가y").await?;
        let mut pictures = Vec::new();
        for call in 0..4 {
            let (image, g) = mutable(&jvm, 20, 14).await?;
            let _: () = jvm.invoke_virtual(&g, G, "setColor", "(I)V", (0xff0000,)).await?;
            let _: () = match call {
                0 => {
                    let one = JavaLangString::from_rust_string(&jvm, "가").await?;
                    jvm.invoke_virtual(&g, G, "drawString", "(Ljava/lang/String;III)V", (one, 2, 1, TOP_LEFT))
                        .await?
                }
                1 => jvm.invoke_virtual(&g, G, "drawChar", "(CIII)V", ('가' as u16, 2, 1, TOP_LEFT)).await?,
                2 => {
                    let mut chars = jvm.instantiate_array("C", 3).await?;
                    jvm.store_array(&mut chars, 0, "x가y".encode_utf16().collect::<Vec<_>>()).await?;
                    jvm.invoke_virtual(&g, G, "drawChars", "([CIIIII)V", (chars, 1, 1, 2, 1, TOP_LEFT))
                        .await?
                }
                _ => {
                    jvm.invoke_virtual(
                        &g,
                        G,
                        "drawSubstring",
                        "(Ljava/lang/String;IIIII)V",
                        (string.clone(), 1, 1, 2, 1, TOP_LEFT),
                    )
                    .await?
                }
            };
            let (pixels, _) = backing(&jvm, &image, 3).await?;
            assert!(pixels.contains(&0xffff0000));
            assert!(pixels.iter().all(|&pixel| pixel == 0 || pixel == 0xffff0000));
            pictures.push(pixels);
        }
        assert!(pictures.windows(2).all(|pair| pair[0] == pair[1]));

        Ok(())
    })
}

// An image a title carries as `name@<scale>x` beside `name` is taken at that scale: the title sees the size of
// `name`, the image holds the twin's pixels, and they survive a copy, a region, a transform and a draw one for one.
#[test]
fn a_twin_at_the_scale_keeps_its_pixels_through_copies_and_transforms() -> Result<()> {
    at_scale(2, |jvm, system| async move {
        let (plain_bytes, _) = png(4, 2, 1);
        let (twin_bytes, twin) = png(8, 4, 2);
        system.resources().insert("/pic.png".into(), plain_bytes.clone().into());
        system.resources().insert("/pic@2x.png".into(), twin_bytes.clone().into());
        // a dot in a directory is not an extension; no extension at all takes the mark at the end
        system.resources().insert("/art.v2/pic".into(), plain_bytes.clone().into());
        system.resources().insert("/art.v2/pic@2x".into(), twin_bytes.into());
        // a twin that is not a whole number of units, and one that does not decode: the plain image stands
        system.resources().insert("/odd.png".into(), plain_bytes.clone().into());
        system.resources().insert("/odd@2x.png".into(), png(7, 4, 3).0.into());
        system.resources().insert("/bad.png".into(), plain_bytes.clone().into());
        system.resources().insert("/bad@2x.png".into(), vec![1, 2, 3, 4].into());
        system.resources().insert("/alone.png".into(), plain_bytes.into());

        for name in ["/pic.png", "/art.v2/pic"] {
            let image = named(&jvm, name).await?;
            let size: (i32, i32) = (
                jvm.invoke_virtual(&image, I, "getWidth", "()I", ()).await?,
                jvm.invoke_virtual(&image, I, "getHeight", "()I", ()).await?,
            );
            assert_eq!(size, (4, 2), "{name}");
            assert!(!jvm.invoke_virtual::<_, bool>(&image, I, "isMutable", "()Z", ()).await?);
            assert_eq!(backing(&jvm, &image, 2).await?, (twin.clone(), 8), "{name}");
        }
        for name in ["/odd.png", "/bad.png", "/alone.png"] {
            let image = named(&jvm, name).await?;
            assert!(Image::image(&jvm, &image).await?.scaled().is_none(), "{name}");
        }

        let image = named(&jvm, "/pic.png").await?;
        // getRGB: the mean of each block of four
        let read = get_rgb(&jvm, &image, 4, 2).await?;
        let means: Vec<i32> = (0..8u32)
            .map(|i| {
                let block = [0, 1, 8, 9].map(|at| twin[((i / 4 * 2) * 8 + i % 4 * 2 + at) as usize]);
                let channel = |shift: u32| (block.iter().map(|pixel| (pixel >> shift) & 0xff).sum::<u32>() + 2) / 4;
                (0xff000000 | channel(16) << 16 | channel(8) << 8 | channel(0)) as i32
            })
            .collect();
        assert_eq!(read, means);

        let copy: ClassInstanceRef<Image> = jvm
            .invoke_static(
                I,
                "createImage",
                "(Ljavax/microedition/lcdui/Image;)Ljavax/microedition/lcdui/Image;",
                (image.clone(),),
            )
            .await?;
        assert_eq!(backing(&jvm, &copy, 2).await?, (twin.clone(), 8));

        // the right half, mirrored (TRANS_MIRROR = 2): 2x2 units, 4x4 pixels, each row reversed
        let region: ClassInstanceRef<Image> = jvm
            .invoke_static(
                I,
                "createImage",
                "(Ljavax/microedition/lcdui/Image;IIIII)Ljavax/microedition/lcdui/Image;",
                (image.clone(), 2, 0, 2, 2, 2),
            )
            .await?;
        let mirrored: Vec<u32> = (0..16).map(|i| twin[(i / 4 * 8 + 4 + (3 - i % 4)) as usize]).collect();
        assert_eq!(backing(&jvm, &region, 2).await?, (mirrored.clone(), 4));
        let width: i32 = jvm.invoke_virtual(&region, I, "getWidth", "()I", ()).await?;
        assert_eq!(width, 2);

        // drawImage and a mirrored drawRegion onto a mutable image: pixel for pixel
        let (target, g) = mutable(&jvm, 6, 3).await?;
        let _: () = jvm
            .invoke_virtual(
                &g,
                G,
                "drawImage",
                "(Ljavax/microedition/lcdui/Image;III)V",
                (image.clone(), 1, 1, TOP_LEFT),
            )
            .await?;
        let (pixels, row) = backing(&jvm, &target, 2).await?;
        for (i, pixel) in pixels.iter().enumerate() {
            let (x, y) = (i as i32 % row as i32 - 2, i as i32 / row as i32 - 2);
            let expected = if (0..8).contains(&x) && (0..4).contains(&y) {
                twin[(y * 8 + x) as usize]
            } else {
                0
            };
            assert_eq!(*pixel, expected, "drawImage pixel {i}");
        }
        let (target, g) = mutable(&jvm, 2, 2).await?;
        let _: () = jvm
            .invoke_virtual(
                &g,
                G,
                "drawRegion",
                "(Ljavax/microedition/lcdui/Image;IIIIIIII)V",
                [
                    image.clone().into(),
                    2.into(),
                    0.into(),
                    2.into(),
                    2.into(),
                    2.into(),
                    0.into(),
                    0.into(),
                    TOP_LEFT.into(),
                ],
            )
            .await?;
        assert_eq!(backing(&jvm, &target, 2).await?, (mirrored, 4));

        // onto an image of a pixel a unit (one built from pixels) it arrives in units — and nothing panics
        let rgb = jvm.instantiate_array("I", 8).await?;
        let small: ClassInstanceRef<Image> = jvm
            .invoke_static(I, "createRGBImage", "([IIIZ)Ljavax/microedition/lcdui/Image;", (rgb, 4, 2, true))
            .await?;
        let g: ClassInstanceRef<crate::classes::javax::microedition::lcdui::Graphics> = jvm
            .invoke_virtual(&small, I, "getGraphics", "()Ljavax/microedition/lcdui/Graphics;", ())
            .await?;
        let _: () = jvm
            .invoke_virtual(&g, G, "drawImage", "(Ljavax/microedition/lcdui/Image;III)V", (image, 0, 0, TOP_LEFT))
            .await?;
        assert_eq!(get_rgb(&jvm, &small, 4, 2).await?, means);
        let string = JavaLangString::from_rust_string(&jvm, "가").await?;
        let _: () = jvm
            .invoke_virtual(&g, G, "drawString", "(Ljava/lang/String;III)V", (string, 0, 0, TOP_LEFT))
            .await?;

        Ok(())
    })?;

    // at another scale that twin is not the one asked for: the plain image, magnified when drawn
    at_scale(3, |jvm, system| async move {
        let (plain_bytes, plain) = png(4, 2, 1);
        system.resources().insert("/pic.png".into(), plain_bytes.into());
        system.resources().insert("/pic@2x.png".into(), png(8, 4, 2).0.into());
        let image = named(&jvm, "/pic.png").await?;
        assert!(Image::image(&jvm, &image).await?.scaled().is_none());

        let (target, g) = mutable(&jvm, 4, 2).await?;
        let _: () = jvm
            .invoke_virtual(&g, G, "drawImage", "(Ljavax/microedition/lcdui/Image;III)V", (image, 0, 0, TOP_LEFT))
            .await?;
        let (pixels, row) = backing(&jvm, &target, 3).await?;
        for (i, pixel) in pixels.iter().enumerate() {
            let (x, y) = (i as u32 % row / 3, i as u32 / row / 3);
            assert_eq!(*pixel, plain[(y * 4 + x) as usize], "pixel {i}");
        }

        Ok(())
    })
}

// A triangle's edges step by pixels, not by units, and it still meets a bar drawn against its base.
#[test]
fn a_triangle_has_fine_edges_and_meets_what_it_sits_on() -> Result<()> {
    for scale in 2..=4u32 {
        at_scale(scale, move |jvm, _| async move {
            let (image, g) = mutable(&jvm, 16, 10).await?;
            fill(&jvm, &g, 0x00ff00, (0, 3, 5, 4)).await?;
            let _: () = jvm.invoke_virtual(&g, G, "translate", "(II)V", (1, 0)).await?;
            let _: () = jvm.invoke_virtual(&g, G, "fillTriangle", "(IIIIII)V", (4, 0, 4, 9, 13, 5)).await?;
            let (pixels, row) = backing(&jvm, &image, scale).await?;
            let rows: Vec<&[u32]> = pixels.chunks_exact(row as usize).collect();
            let mut widths = Vec::new();
            for (py, pixels) in rows.iter().enumerate() {
                let inked = pixels.iter().filter(|&&pixel| pixel != 0).count();
                let first = pixels.iter().position(|&pixel| pixel != 0);
                // one run a row: nothing between the bar and the triangle, no hole in either
                if let Some(first) = first {
                    assert!(pixels[first..first + inked].iter().all(|&pixel| pixel != 0), "row {py} at scale {scale}");
                }
                // the bar's rows start at the left edge; the triangle's base is the column of units right of the bar
                let unit = py as u32 / scale;
                if (3..7).contains(&unit) {
                    assert_eq!(first, Some(0));
                } else {
                    assert_eq!(first, Some((5 * scale) as usize), "row {py} at scale {scale}");
                }
                widths.push(inked);
            }
            // the tip: the block of unit (14, 5) is covered whole, and nothing beyond it
            let tip = rows[(5 * scale) as usize..(6 * scale) as usize]
                .iter()
                .map(|pixels| pixels.iter().rposition(|&pixel| pixel != 0));
            assert!(
                tip.clone().all(|last| last == Some((15 * scale - 1) as usize)),
                "{:?}",
                tip.collect::<Vec<_>>()
            );
            // above the bar the edge moves within a unit's rows: finer than the title's own rows
            let above = &widths[..(3 * scale) as usize];
            assert!(
                above.chunks_exact(scale as usize).any(|unit| unit.iter().any(|&width| width != unit[0])),
                "{above:?}"
            );

            Ok(())
        })?;
    }

    Ok(())
}
