use wie_backend::canvas::{ArgbPixel, Canvas, Clip, Color, Font, Image, ImageBufferCanvas, TextAlignment, VecImageBuffer, string_width, text_bounds};

const FONT_DATA: &[u8] = include_bytes!("../assets/neodgm.ttf");
const WHITE: Color = Color {
    a: 0xff,
    r: 0xff,
    g: 0xff,
    b: 0xff,
};

fn raster_hash(font: &Font) -> u64 {
    let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(64, 32));
    canvas.draw_text(
        font,
        "A가",
        2,
        2,
        TextAlignment::Left,
        WHITE,
        Clip {
            x: 0,
            y: 0,
            width: 64,
            height: 32,
        },
    );
    let image = canvas.into_inner();
    let mut hash = 0xcbf29ce484222325u64;
    for y in 0..image.height() as i32 {
        for x in 0..image.width() as i32 {
            let color = image.get_pixel(x, y);
            for byte in [color.a, color.r, color.g, color.b] {
                hash ^= byte as u64;
                hash = hash.wrapping_mul(0x100000001b3);
            }
        }
    }
    hash
}

#[test]
fn injected_font_preserves_metrics_and_rasterization() {
    let static_font = Font::try_from_static(FONT_DATA).unwrap();
    let owned_font = Font::try_from_vec(FONT_DATA.to_vec()).unwrap();

    for font in [&static_font, &owned_font] {
        assert_eq!(string_width(font, "Hello, WIE!", 10.0), 73.333336);
        assert_eq!(string_width(font, "가나다", 10.0), 40.0);
        // the hash is of text as `canvas::INK` draws it (a well covered pixel in the colour itself — docs/report/0751)
        assert_eq!(raster_hash(font), 0xbaa59d7173089609);
        // again: this time from the glyphs the font kept
        assert_eq!(raster_hash(font), 0xbaa59d7173089609);
    }
}

// `text_bounds` is the box a caller copies in and out around `draw_text`: a pixel drawn outside it is lost,
// and a box wider than the text is the copy this exists to avoid.
#[test]
fn text_bounds_is_the_box_draw_text_touches() {
    let font = Font::try_from_static(FONT_DATA).unwrap();
    for (text, x, y) in [("A가 g.", 3, 2), ("가", -4, -6), ("j", 40, 20)] {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(64, 32));
        let clip = Clip {
            x: -64,
            y: -64,
            width: 256,
            height: 256,
        };
        canvas.draw_text(&font, text, x, y, TextAlignment::Left, WHITE, clip);
        // every pixel the draw visits turns opaque, covered or not
        let image = canvas.into_inner();
        let touched = |x: i32, y: i32| image.get_pixel(x, y).a != 0;
        let xs = (0..64).filter(|&x| (0..32).any(|y| touched(x, y)));
        let ys = (0..32).filter(|&y| (0..64).any(|x| touched(x, y)));
        let [x0, y0, x1, y1] = text_bounds(&font, text, x, y).unwrap();
        // the part of the box on this image
        let expected = [x0.max(0), y0.max(0), x1.min(64), y1.min(32)];
        let (xs, ys): (Vec<i64>, Vec<i64>) = (xs.map(i64::from).collect(), ys.map(i64::from).collect());
        assert_eq!(
            [xs[0], ys[0], xs[xs.len() - 1] + 1, ys[ys.len() - 1] + 1],
            expected,
            "{text} at ({x}, {y})"
        );
    }
    assert_eq!(text_bounds(&font, " \n", 0, 0), None);
}

#[test]
fn injected_font_respects_empty_clip() {
    let font = Font::try_from_static(FONT_DATA).unwrap();
    let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(30, 20));
    canvas.draw_text(
        &font,
        "A",
        2,
        2,
        TextAlignment::Left,
        WHITE,
        Clip {
            x: 0,
            y: 0,
            width: 0,
            height: 0,
        },
    );
    let image = canvas.into_inner();

    for y in 0..image.height() as i32 {
        for x in 0..image.width() as i32 {
            let color = image.get_pixel(x, y);
            assert_eq!([color.a, color.r, color.g, color.b], [0; 4]);
        }
    }
}

#[test]
fn invalid_font_data_is_rejected() {
    let error = Font::try_from_vec(vec![0, 1, 2, 3]).unwrap_err();
    assert!(error.to_string().contains("Invalid font data"));
}
