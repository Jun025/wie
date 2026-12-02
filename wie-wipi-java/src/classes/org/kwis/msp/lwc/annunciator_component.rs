use alloc::{vec, vec::Vec};

use jvm::{ClassInstanceRef, Jvm, Result as JvmResult};
use jvm_class_proto::{JavaFieldProto, JavaMethodProto};
use jvm_types::{ClassAccessFlags, FieldAccessFlags, MethodAccessFlags};

use wie_backend::canvas::Color;
use wie_jvm_support::{WieJavaClassProto, WieJvmContext};
use wie_midp::classes::javax::microedition::lcdui::Image;

use crate::classes::org::kwis::msp::lcdui::Display;

// Rows a shown status strip takes from the top of a KTF screen, by screen width. Measured in the
// corpus, not known from a spec: per width, the most common height of the largest full-width image
// near the screen height. 240: 296 (10 titles) against 320 (5), and d1e0badfce82 sizes a table for at
// most 319 rows; 24 is also LGT's strip at this width (`wie-lgt` graphics). docs/report/0431.
// 176: 202 (7) against 220 (4). Other widths keep 0. docs/report/0435.
// ponytail: one height per width; handsets of one width differed (290~306 at 240), nothing here tells them apart.
const STRIP_HEIGHTS: [(i32, i32); 2] = [(240, 24), (176, 18)];

const STRIP_BACKGROUND: Color = Color {
    a: 0xff,
    r: 0x30,
    g: 0x30,
    b: 0x30,
};
const STRIP_INK: Color = Color {
    a: 0xff,
    r: 0xe0,
    g: 0xe0,
    b: 0xe0,
};

// Row `y` of the strip's picture on a `width` x `height` strip: an antenna with four signal bars on the
// left and a battery on the right, as rectangles on a 24-row grid scaled to `height`. One shape for
// every handset and nothing that changes between frames (no clock, no moving bars) — the census
// compares frames by their bytes. docs/report/0657.
fn strip_row(width: i32, height: i32, y: i32) -> Vec<Color> {
    let right = width * 24 / height;
    let rects = [
        (2, 4, 10, 2), // antenna: two crossbars and a mast
        (4, 7, 6, 2),
        (6, 4, 2, 16),
        (16, 16, 3, 4), // signal bars
        (21, 12, 3, 8),
        (26, 8, 3, 12),
        (31, 4, 3, 16),
        (right - 28, 7, 20, 10), // battery and its cap
        (right - 8, 10, 2, 4),
    ];
    let scale = |v: i32| v * height / 24;
    let mut row = vec![STRIP_BACKGROUND; width as usize];
    for (rx, ry, rw, rh) in rects {
        if (scale(ry)..scale(ry + rh)).contains(&y) {
            for x in scale(rx).max(0)..scale(rx + rw).min(width) {
                row[x as usize] = STRIP_INK;
            }
        }
    }
    row
}

// class org.kwis.msp.lwc.AnnunciatorComponent
pub struct AnnunciatorComponent;

impl AnnunciatorComponent {
    pub fn as_proto() -> WieJavaClassProto {
        WieJavaClassProto {
            name: "org/kwis/msp/lwc/AnnunciatorComponent",
            parent_class: Some("org/kwis/msp/lwc/ShellComponent"),
            interfaces: vec![],
            methods: vec![
                JavaMethodProto::new("<init>", "(Z)V", Self::init, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("show", "()V", Self::show, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("getWidth", "()I", Self::get_size, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("getHeight", "()I", Self::get_size, MethodAccessFlags::PUBLIC),
            ],
            // Static, not an instance field: lwc instance fields shift an LGT AOT subclass's offsets.
            fields: vec![JavaFieldProto::new(
                "shownHeight",
                "I",
                FieldAccessFlags::PRIVATE | FieldAccessFlags::STATIC,
            )],
            access_flags: ClassAccessFlags::PUBLIC,
        }
    }

    async fn init(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<AnnunciatorComponent>, a0: bool) -> JvmResult<()> {
        tracing::warn!("stub org.kwis.msp.lwc.AnnunciatorComponent::<init>({this:?}, {a0})");

        let _: () = jvm.invoke_special(&this, "org/kwis/msp/lwc/ShellComponent", "<init>", "()V", ()).await?;

        Ok(())
    }

    // Showing the strip reserves its rows, so cards made after this start below it and the display
    // reports the height left over (KTF titles call show() before new Card()). CardCanvas paints it.
    async fn show(jvm: &Jvm, _: &mut WieJvmContext) -> JvmResult<()> {
        tracing::warn!("stub org.kwis.msp.lwc.AnnunciatorComponent::show()");

        let display: ClassInstanceRef<Display> = jvm
            .invoke_static("org/kwis/msp/lcdui/Display", "getDefaultDisplay", "()Lorg/kwis/msp/lcdui/Display;", [])
            .await?;
        if display.is_null() {
            return Ok(());
        }
        let width: i32 = jvm.invoke_virtual(&display, "org/kwis/msp/lcdui/Display", "getWidth", "()I", ()).await?;
        let height = STRIP_HEIGHTS.iter().find(|&&(w, _)| w == width).map_or(0, |&(_, h)| h);
        jvm.put_static_field("org/kwis/msp/lwc/AnnunciatorComponent", "shownHeight", "I", height)
            .await
    }

    /// Rows a shown status strip reserves at the top of the screen (0 until one is shown).
    pub async fn shown_height(jvm: &Jvm) -> JvmResult<i32> {
        jvm.get_static_field("org/kwis/msp/lwc/AnnunciatorComponent", "shownHeight", "I").await
    }

    /// Paints the strip onto the top `height` rows of `screen` — only onto the pixels nothing has
    /// painted yet (alpha 0). A title whose card sits below the strip may still draw its own picture on
    /// those rows: 145f760b2f4a keeps its card's Graphics after paint() returns and draws at the
    /// screen's origin with it, so a strip painted over or under the cards would cover that picture.
    pub async fn paint(jvm: &Jvm, screen: &ClassInstanceRef<Image>, height: i32) -> JvmResult<()> {
        let image = Image::image(jvm, screen).await?;
        let mut buffer = Image::image_buffer(jvm, screen).await?;
        let width = image.width() as i32;
        let mut pixels = vec![STRIP_BACKGROUND; width as usize];
        for y in 0..height.min(image.height() as i32) {
            image.get_pixels(0, y, &mut pixels);
            if pixels.iter().all(|pixel| pixel.a != 0) {
                continue;
            }
            for (pixel, strip) in pixels.iter_mut().zip(strip_row(width, height, y)) {
                if pixel.a == 0 {
                    *pixel = strip;
                }
            }
            buffer.put_pixels(0, y, width as u32, &pixels);
        }
        Ok(())
    }

    // The strip answers 0 for its own size — the answer Component gave before ShellComponent learned
    // to answer the screen size, kept now that the strip is painted. b475b6399684 reads the strip's
    // height twice at boot; answered with the screen height it stopped painting after two frames
    // (30-second probe, 2 of 2 runs), where 0 keeps it at ~240 paints.
    async fn get_size(_: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<AnnunciatorComponent>) -> JvmResult<i32> {
        tracing::debug!("org.kwis.msp.lwc.AnnunciatorComponent::getWidth/getHeight({this:?})");

        Ok(0)
    }
}
