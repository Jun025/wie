mod lbmp;
mod res;
mod scaled;

use alloc::{borrow::Cow, boxed::Box, format, string::ToString, sync::Arc, vec, vec::Vec};
use core::mem::size_of;

use ab_glyph::{Font as GlyphFont, FontArc, PxScaleFont, ScaleFont};
use bytemuck::{Pod, cast_slice, pod_collect_to_vec};
use hashbrown::HashMap;
use image::{
    DynamicImage, ExtendedColorType, ImageEncoder, ImageReader,
    codecs::{
        bmp::{BmpDecoder, BmpEncoder},
        png::PngEncoder,
    },
};
use num_traits::{Num, Zero};
use spin::Mutex;

use wie_util::{Result, WieError};

use self::lbmp::decode_lbmp;
pub use self::res::decode_res;
pub use self::scaled::{FONT_GRID, ScaledCanvas, ScaledFont, ScaledFontSize, ScaledImage};

pub const FONT_SIZE: f32 = 10.0;

/// The em `FONT_SIZE` is drawn on, in pixels. A handset's system font is a 12-pixel cell — a Hangul syllable 12
/// wide, an ASCII character 6 — and a title that never asks for a width breaks its lines by those numbers: on
/// the 13⅓ pixels that many points come to, such lines ran past the boxes drawn for them (docs/report/0752 §3).
/// Only the em is the handset's: the baseline stays `FONT_SIZE` pixels under the y a title gives, and the height
/// it is told stays 12.
const FONT_EM: f32 = 12.0;

/// The coverage from which a pixel of a character is drawn in the text's colour itself, not mixed with what is
/// under it. A handset's font is one bit a pixel, and a title can count on that: it draws a string, reads the
/// pixels back (`Graphics2D.getPixel`) and takes those of the colour it set for the size of the font. Mixed all
/// the way, too few pixels were the colour, and the title sized the font by those.
///
/// A stroke of the bundled font is one grid unit wide — 3/4 of a pixel at `FONT_EM` — and so is the narrowest
/// gap between two strokes; a pixel's coverage here is a count of 1/16ths. The value is read off the gaps, and
/// it is this em's: at 13⅓ pixels it was 0.8 (docs/report/0751 §3).
/// - The gap: a one-unit gap that lies across four pixels leaves each of them covered 12/16 or more by the
///   strokes around it, the least covered 13/16 at most. From 12/16 such gaps are drawn shut (684 of 228,187)
///   and `뽄`/`쁜`, `에`/`예`, `8`/`B` come out nearer each other than mixed all the way; above 13/16 none is.
/// - The stroke: a pixel holds 12/16 of one at most, so it is not the colour itself on its own — the pixels
///   that are lie where strokes meet. That is enough for the titles that read them back.
///
/// So: more than 13/16, no more than 14/16 (measured over every Hangul syllable — docs/report/0756 §3).
const INK: f32 = 0.875;

// The second field keeps every character `draw_text` has drawn, rasterized (clones share it). Outlining
// and rasterizing one again on every draw was 45% of `draw_text` (docs/report/0618).
// ponytail: never evicted — one entry a distinct character drawn, in the font or not: a character the font
// lacks keeps its own copy of the `.notdef` box (6×13, 78 B). So the bound is the characters a title draws,
// not the font's glyph count — at about 80 B an entry beside its coverage, about 2.6 MB for every Hangul
// syllable and about 11 MB for the whole BMP (51,055 of its characters are `.notdef` in the bundled font).
// Cap it, or key it by glyph id, if a title ever draws that many.
// The third field is the same for a scaled canvas (`scaled.rs`): a character at the size and weight it was
// drawn with there. Empty on a title that never draws at a render scale.
#[derive(Clone, Debug)]
pub struct Font(
    FontArc,
    Arc<Mutex<HashMap<char, Arc<Glyph>>>>,
    Arc<Mutex<HashMap<scaled::GlyphKey, Arc<Glyph>>>>,
);

/// A character at `FONT_SIZE` (an em of `FONT_EM` pixels): its advance, the top-left of its box from the pen, and
/// the box's coverage row by row.
#[derive(Debug)]
struct Glyph {
    advance: f32,
    min: (f32, f32),
    width: usize,
    coverage: Vec<u8>,
}

/// The font at a size a caller names: `FONT_SIZE` is an em of `FONT_EM` pixels, another size in proportion.
/// Drawing and measuring both come through here, so the width a title is told is the width that is drawn.
fn sized(font: &FontArc, size: f32) -> PxScaleFont<&FontArc> {
    // an em of n pixels is 0.75 n points (96 pixels an inch)
    font.as_scaled(font.pt_to_px_scale(size / FONT_SIZE * FONT_EM * 0.75).unwrap())
}

impl Font {
    pub fn try_from_static(data: &'static [u8]) -> Result<Self> {
        FontArc::try_from_slice(data)
            .map(|font| Self(font, Default::default(), Default::default()))
            .map_err(|error| WieError::FatalError(format!("Invalid font data: {error}")))
    }

    pub fn try_from_vec(data: Vec<u8>) -> Result<Self> {
        FontArc::try_from_vec(data)
            .map(|font| Self(font, Default::default(), Default::default()))
            .map_err(|error| WieError::FatalError(format!("Invalid font data: {error}")))
    }

    fn glyph(&self, c: char) -> Arc<Glyph> {
        if let Some(glyph) = self.1.lock().get(&c) {
            return glyph.clone();
        }

        let font = sized(&self.0, FONT_SIZE);
        let scaled = font.scaled_glyph(c);
        let mut glyph = Glyph {
            advance: font.h_advance(scaled.id),
            min: (0.0, 0.0),
            width: 0,
            coverage: Vec::new(),
        };
        if let Some(outlined) = font.outline_glyph(scaled) {
            let bounds = outlined.px_bounds();
            glyph.min = (bounds.min.x, bounds.min.y);
            glyph.width = bounds.width() as usize;
            // called once a pixel of the box, row by row
            outlined.draw(|_, _, c| glyph.coverage.push(if c >= INK { 255 } else { (c * 255.0) as u8 }));
        }

        let glyph = Arc::new(glyph);
        self.1.lock().insert(c, glyph.clone());
        glyph
    }
}

pub enum TextAlignment {
    Left,
    Center,
    Right,
}

#[derive(Clone, Copy)]
pub struct Color {
    pub a: u8,
    pub r: u8,
    pub g: u8,
    pub b: u8,
}

pub trait Image: Send {
    fn width(&self) -> u32;
    fn height(&self) -> u32;
    fn bytes_per_pixel(&self) -> u32;
    fn get_pixel(&self, x: i32, y: i32) -> Color;
    /// `colors.len()` pixels of row `y` from `x` on. The span must lie inside the image, as for `get_pixel`.
    /// One call a row instead of one a pixel: an image backed by guest memory pays a lock and a lookup per call.
    fn get_pixels(&self, x: i32, y: i32, colors: &mut [Color]) {
        for (i, color) in colors.iter_mut().enumerate() {
            *color = self.get_pixel(x + i as i32, y);
        }
    }
    fn raw(&self) -> Cow<'_, [u8]>;
    fn colors(&self) -> Vec<Color>;
    /// The pixels behind an image whose every pixel is `scale`×`scale` of them (`ScaledImage`), and that scale.
    /// `None` for every other image: what it shows is what it holds.
    fn scaled(&self) -> Option<(u32, &dyn Image)> {
        None
    }
}

pub trait ImageBuffer: Send {
    fn put_pixel(&mut self, x: i32, y: i32, color: Color);
    fn put_pixels(&mut self, x: i32, y: i32, width: u32, colors: &[Color]);
    fn xor_pixel(&mut self, x: i32, y: i32, color: Color);
}

#[allow(clippy::too_many_arguments)]
pub trait Canvas: Send {
    fn image(&self) -> &dyn Image;
    fn get_pixel(&self, x: i32, y: i32) -> Option<Color>;
    fn set_xor_mode(&mut self, xor_mode: bool);
    /// How opaque everything drawn from here on is (WIPI `Graphics.setAlpha`): 255 covers what is there, less is
    /// mixed with it, 0 leaves it. Not in XOR mode, and not `copy_area` / `invert_rect`, which draw no colour of
    /// their own.
    fn set_alpha(&mut self, alpha: u8);
    fn copy_area(&mut self, dx: i32, dy: i32, sx: i32, sy: i32, w: u32, h: u32, clip: Clip);
    fn draw(&mut self, dx: i32, dy: i32, w: u32, h: u32, src: &dyn Image, sx: i32, sy: i32, clip: Clip);
    fn draw_line(&mut self, x1: i32, y1: i32, x2: i32, y2: i32, color: Color, clip: Clip);
    fn draw_text(&mut self, font: &Font, string: &str, x: i32, y: i32, text_alignment: TextAlignment, color: Color, clip: Clip);
    fn draw_rect(&mut self, x: i32, y: i32, w: u32, h: u32, color: Color, clip: Clip);
    fn draw_arc(&mut self, x: i32, y: i32, w: u32, h: u32, start_angle: i32, arc_angle: i32, color: Color, clip: Clip);
    fn draw_round_rect(&mut self, x: i32, y: i32, w: u32, h: u32, arc_width: u32, arc_height: u32, color: Color, clip: Clip);
    fn fill_rect(&mut self, x: i32, y: i32, w: u32, h: u32, color: Color, clip: Clip);
    fn fill_arc(&mut self, x: i32, y: i32, w: u32, h: u32, start_angle: i32, arc_angle: i32, color: Color, clip: Clip);
    fn fill_round_rect(&mut self, x: i32, y: i32, w: u32, h: u32, arc_width: u32, arc_height: u32, color: Color, clip: Clip);
    fn invert_rect(&mut self, x: i32, y: i32, w: u32, h: u32, clip: Clip);
    fn put_pixel(&mut self, x: i32, y: i32, color: Color, clip: Clip);
}

pub trait PixelType: Send {
    type DataType: Copy + Pod + Num + Send;
    fn from_color(color: Color) -> Self::DataType;
    fn to_color(raw: Self::DataType) -> Color;
    fn xor_color(raw: Self::DataType, color: Color) -> Self::DataType;
}

pub struct Rgb332Pixel;

impl PixelType for Rgb332Pixel {
    type DataType = u8;

    fn from_color(color: Color) -> Self::DataType {
        let r = ((color.r as u16 * 7 + 127) / 255) as u8;
        let g = ((color.g as u16 * 7 + 127) / 255) as u8;
        let b = ((color.b as u16 * 3 + 127) / 255) as u8;

        (r << 5) | (g << 2) | b
    }

    fn to_color(raw: Self::DataType) -> Color {
        let r = (raw >> 5) & 0x7;
        let g = (raw >> 2) & 0x7;
        let b = raw & 0x3;

        Color {
            a: 0xff,
            r: r * 36,
            g: g * 36,
            b: b * 85,
        }
    }

    fn xor_color(raw: Self::DataType, color: Color) -> Self::DataType {
        raw ^ Self::from_color(color)
    }
}

pub struct Rgb565Pixel;

impl PixelType for Rgb565Pixel {
    type DataType = u16;

    fn from_color(color: Color) -> Self::DataType {
        let r = (color.r as u16) >> 3;
        let g = (color.g as u16) >> 2;
        let b = (color.b as u16) >> 3;

        (r << 11) | (g << 5) | b
    }

    fn to_color(raw: Self::DataType) -> Color {
        // A channel of N levels widened to 8 bits, rounded: `(v * 255 + (N - 1) / 2) / (N - 1)`. Looked up:
        // computed per pixel, the three divisions were half of presenting a 16bpp frame (docs/report/0626).
        const fn widen<const N: usize>() -> [u8; N] {
            let mut table = [0; N];
            let mut v = 0;
            while v < N {
                table[v] = ((v * 255 + (N - 1) / 2) / (N - 1)) as u8;
                v += 1;
            }
            table
        }
        const WIDEN5: [u8; 32] = widen();
        const WIDEN6: [u8; 64] = widen();

        let raw = raw as usize;
        Color {
            a: 0xff,
            r: WIDEN5[raw >> 11],
            g: WIDEN6[(raw >> 5) & 0x3f],
            b: WIDEN5[raw & 0x1f],
        }
    }

    fn xor_color(raw: Self::DataType, color: Color) -> Self::DataType {
        raw ^ Self::from_color(color)
    }
}

pub struct Rgb8Pixel;

impl PixelType for Rgb8Pixel {
    type DataType = u32;

    fn from_color(color: Color) -> Self::DataType {
        ((color.r as u32) << 16) | ((color.g as u32) << 8) | color.b as u32
    }

    fn to_color(raw: Self::DataType) -> Color {
        let r = ((raw >> 16) & 0xff) as u8;
        let g = ((raw >> 8) & 0xff) as u8;
        let b = (raw & 0xff) as u8;

        Color { a: 0xff, r, g, b }
    }

    fn xor_color(raw: Self::DataType, color: Color) -> Self::DataType {
        raw ^ Self::from_color(color)
    }
}

pub struct ArgbPixel;

impl PixelType for ArgbPixel {
    type DataType = u32;

    fn from_color(color: Color) -> Self::DataType {
        ((color.a as u32) << 24) | ((color.r as u32) << 16) | ((color.g as u32) << 8) | color.b as u32
    }

    fn to_color(raw: Self::DataType) -> Color {
        let a = ((raw >> 24) & 0xff) as u8;
        let r = ((raw >> 16) & 0xff) as u8;
        let g = ((raw >> 8) & 0xff) as u8;
        let b = (raw & 0xff) as u8;

        Color { a, r, g, b }
    }

    fn xor_color(raw: Self::DataType, color: Color) -> Self::DataType {
        let source = ((color.r as u32) << 16) | ((color.g as u32) << 8) | color.b as u32;

        (raw ^ source) | 0xff000000
    }
}

pub struct AbgrPixel;

impl PixelType for AbgrPixel {
    type DataType = u32;

    fn from_color(color: Color) -> Self::DataType {
        ((color.a as u32) << 24) | ((color.b as u32) << 16) | ((color.g as u32) << 8) | color.r as u32
    }

    fn to_color(raw: Self::DataType) -> Color {
        let a = ((raw >> 24) & 0xff) as u8;
        let b = ((raw >> 16) & 0xff) as u8;
        let g = ((raw >> 8) & 0xff) as u8;
        let r = (raw & 0xff) as u8;

        Color { a, r, g, b }
    }

    fn xor_color(raw: Self::DataType, color: Color) -> Self::DataType {
        let source = ((color.b as u32) << 16) | ((color.g as u32) << 8) | color.r as u32;

        (raw ^ source) | 0xff000000
    }
}

pub struct VecImageBuffer<T>
where
    T: PixelType,
{
    width: u32,
    height: u32,
    data: Vec<T::DataType>,
}

impl<T> VecImageBuffer<T>
where
    T: PixelType,
{
    pub fn new(width: u32, height: u32) -> Self {
        Self {
            width,
            height,
            data: vec![T::DataType::zero(); (width * height) as usize],
        }
    }

    pub fn from_raw(width: u32, height: u32, raw: Vec<T::DataType>) -> Self {
        Self { width, height, data: raw }
    }
}

impl<T> Image for VecImageBuffer<T>
where
    T: PixelType + 'static,
{
    fn width(&self) -> u32 {
        self.width
    }

    fn height(&self) -> u32 {
        self.height
    }

    fn bytes_per_pixel(&self) -> u32 {
        size_of::<T::DataType>() as u32
    }

    fn get_pixel(&self, x: i32, y: i32) -> Color {
        let raw = self.data[((y as u32) * self.width + (x as u32)) as usize];

        T::to_color(raw)
    }

    fn get_pixels(&self, x: i32, y: i32, colors: &mut [Color]) {
        let start = ((y as u32) * self.width + (x as u32)) as usize;
        let end = start + colors.len();
        for (color, &raw) in colors.iter_mut().zip(&self.data[start..end]) {
            *color = T::to_color(raw);
        }
    }

    fn raw(&self) -> Cow<'_, [u8]> {
        cast_slice(&self.data).into()
    }

    fn colors(&self) -> Vec<Color> {
        self.data.iter().map(|&x| T::to_color(x)).collect()
    }
}

impl<T> ImageBuffer for VecImageBuffer<T>
where
    T: PixelType + 'static,
{
    fn put_pixel(&mut self, x: i32, y: i32, color: Color) {
        if x < 0 || y < 0 || (x as u32) >= self.width || (y as u32) >= self.height {
            return;
        }

        let raw = T::from_color(color);

        self.data[((y as u32) * self.width + (x as u32)) as usize] = raw;
    }

    fn put_pixels(&mut self, x: i32, y: i32, width: u32, colors: &[Color]) {
        for (i, color) in colors.iter().enumerate() {
            let x = x + (i as i32 % (width as i32));
            let y = y + (i as i32 / (width as i32));

            if x < 0 || y < 0 || (x as u32) >= self.width || (y as u32) >= self.height {
                continue;
            }

            let raw = T::from_color(*color);

            self.data[((y as u32) * self.width + (x as u32)) as usize] = raw;
        }
    }

    fn xor_pixel(&mut self, x: i32, y: i32, color: Color) {
        if x < 0 || y < 0 || (x as u32) >= self.width || (y as u32) >= self.height {
            return;
        }

        let offset = ((y as u32) * self.width + (x as u32)) as usize;
        self.data[offset] = T::xor_color(self.data[offset], color);
    }
}

pub struct ImageBufferCanvas<T>
where
    T: ImageBuffer + Image,
{
    image_buffer: T,
    xor_mode: bool,
    alpha: u8,
}

impl<T> ImageBufferCanvas<T>
where
    T: ImageBuffer + Image,
{
    pub fn new(image_buffer: T) -> Self {
        Self {
            image_buffer,
            xor_mode: false,
            alpha: 255,
        }
    }

    pub fn into_inner(self) -> T {
        self.image_buffer
    }

    fn blend_pixel(&mut self, x: i32, y: i32, color: Color) {
        self.compose_pixel(x, y, color, true);
    }

    fn compose_pixel(&mut self, x: i32, y: i32, color: Color, blend: bool) {
        if x < 0 || y < 0 || (x as u32) >= self.image_buffer.width() || (y as u32) >= self.image_buffer.height() {
            return;
        }

        if self.xor_mode {
            if color.a == 0 {
                return;
            }

            let color = if blend && color.a < 255 {
                Color {
                    a: 255,
                    r: ((color.r as u16 * color.a as u16 + 127) / 255) as u8,
                    g: ((color.g as u16 * color.a as u16 + 127) / 255) as u8,
                    b: ((color.b as u16 * color.a as u16 + 127) / 255) as u8,
                }
            } else {
                color
            };
            self.image_buffer.xor_pixel(x, y, color);
            return;
        }

        if self.alpha != 255 {
            // a primitive that does not blend (`plot`) says nothing by its colour's alpha: the canvas's is the whole of it
            let a = if blend { scale_alpha(color.a, self.alpha) } else { self.alpha };
            let bg = self.image_buffer.get_pixel(x, y);
            self.image_buffer.put_pixel(x, y, blend_over(Color { a, ..color }, bg));
            return;
        }

        if !blend || color.a == 255 {
            self.image_buffer.put_pixel(x, y, color);
            return;
        }

        let bg = self.image_buffer.get_pixel(x, y);
        self.image_buffer.put_pixel(x, y, blend_over(color, bg));
    }

    /// `[x, x + w) × [y, y + h)` cut to the image and to `clip`.
    fn visible(&self, x: i32, y: i32, w: u32, h: u32, clip: &Clip) -> (core::ops::Range<i32>, core::ops::Range<i32>) {
        let image = Clip {
            x: 0,
            y: 0,
            width: self.image_buffer.width(),
            height: self.image_buffer.height(),
        };
        let rect = Clip { x, y, width: w, height: h }.intersect(clip).intersect(&image);
        if rect.width == 0 || rect.height == 0 {
            return (0..0, 0..0);
        }

        (rect.x..rect.x + rect.width as i32, rect.y..rect.y + rect.height as i32)
    }

    fn plot(&mut self, x: i32, y: i32, color: Color, clip: &Clip) {
        if x < 0 || y < 0 || (x as u32) >= self.image_buffer.width() || (y as u32) >= self.image_buffer.height() {
            return;
        }
        let x = x as i64;
        let y = y as i64;
        if x < clip.x as i64 || x >= clip.x as i64 + clip.width as i64 || y < clip.y as i64 || y >= clip.y as i64 + clip.height as i64 {
            return;
        }
        self.compose_pixel(x as i32, y as i32, color, false);
    }

    #[allow(clippy::too_many_arguments)]
    fn stroke_arc(&mut self, cx: f32, cy: f32, a: f32, b: f32, start_deg: f32, sweep_deg: f32, color: Color, clip: &Clip) {
        let radius = a.max(b).max(1.0);
        let sweep_rad = sweep_deg.to_radians();
        let start_rad = start_deg.to_radians();
        // the visible portion of any arc is bounded by the image perimeter, so cap
        // the step count; otherwise a guest-supplied huge radius spins for minutes
        let max_steps = 16 * (self.image_buffer.width() as i64 + self.image_buffer.height() as i64).max(1);
        let steps = ((sweep_rad.abs() * radius).ceil() as i64 * 2).clamp(1, max_steps) as i32;

        for i in 0..=steps {
            let theta = start_rad + sweep_rad * (i as f32) / (steps as f32);
            let px = (cx + a * theta.cos()).round() as i32;
            let py = (cy - b * theta.sin()).round() as i32;
            self.plot(px, py, color, clip);
        }
    }
}

fn scale_alpha(a: u8, by: u8) -> u8 {
    ((a as u16 * by as u16 + 127) / 255) as u8
}

fn blend_over(color: Color, bg: Color) -> Color {
    let factor = color.a as f32 / 255.0;

    Color {
        a: 0xff,
        r: (color.r as f32 * factor + bg.r as f32 * (1.0 - factor)) as u8,
        g: (color.g as f32 * factor + bg.g as f32 * (1.0 - factor)) as u8,
        b: (color.b as f32 * factor + bg.b as f32 * (1.0 - factor)) as u8,
    }
}

/// Liang-Barsky clip of a segment to the image bounds (expanded by one pixel so
/// endpoints just outside still step in correctly). Endpoints already inside are
/// returned unchanged to keep the exact bresenham pixel pattern.
fn clip_segment(x1: i32, y1: i32, x2: i32, y2: i32, width: u32, height: u32) -> Option<(i32, i32, i32, i32)> {
    let (min_x, min_y) = (-1.0, -1.0);
    let (max_x, max_y) = (width as f64, height as f64);

    let inside = |x: i32, y: i32| (min_x..=max_x).contains(&(x as f64)) && (min_y..=max_y).contains(&(y as f64));
    if inside(x1, y1) && inside(x2, y2) {
        return Some((x1, y1, x2, y2));
    }

    let (fx1, fy1) = (x1 as f64, y1 as f64);
    let (dx, dy) = (x2 as f64 - fx1, y2 as f64 - fy1);

    let mut t0 = 0.0f64;
    let mut t1 = 1.0f64;
    for (p, q) in [(-dx, fx1 - min_x), (dx, max_x - fx1), (-dy, fy1 - min_y), (dy, max_y - fy1)] {
        if p == 0.0 {
            if q < 0.0 {
                return None;
            }
        } else {
            let r = q / p;
            if p < 0.0 {
                t0 = t0.max(r);
            } else {
                t1 = t1.min(r);
            }
        }
    }
    if t0 > t1 {
        return None;
    }

    Some((
        (fx1 + dx * t0).round() as i32,
        (fy1 + dy * t0).round() as i32,
        (fx1 + dx * t1).round() as i32,
        (fy1 + dy * t1).round() as i32,
    ))
}

/// Intersect the span [start, start + len) with [0, max) in i64 so extreme
/// guest-supplied coordinates can neither overflow i32 nor iterate off-image.
fn clamp_span(start: i32, len: u32, max: u32) -> core::ops::Range<i32> {
    let s = (start as i64).max(0);
    let e = (start as i64 + len as i64).min(max as i64);

    if s >= e { 0..0 } else { s as i32..e as i32 }
}

/// Whether the point lies within the pie sweep starting at `start_deg` spanning
/// `sweep_deg` degrees (counterclockwise for positive, clockwise for negative).
/// Angles follow the J2ME/WIPI convention: 0° is 3 o'clock, positive is CCW.
fn point_in_sweep(px: f32, py: f32, cx: f32, cy: f32, start_deg: f32, sweep_deg: f32) -> bool {
    if sweep_deg.abs() >= 360.0 {
        return true;
    }
    if sweep_deg == 0.0 {
        return false;
    }

    let dx = px - cx;
    let dy = py - cy;
    if dx * dx + dy * dy < 1.0 {
        return true; // apex of the pie
    }

    // screen y grows downward, so negate dy to match the math convention
    let angle = (-dy).atan2(dx).to_degrees();
    let (start, sweep) = if sweep_deg > 0.0 {
        (start_deg, sweep_deg)
    } else {
        (start_deg + sweep_deg, -sweep_deg)
    };

    (angle - start).rem_euclid(360.0) <= sweep
}

#[allow(clippy::too_many_arguments)]
impl<T> Canvas for ImageBufferCanvas<T>
where
    T: ImageBuffer + Image,
{
    fn image(&self) -> &dyn Image {
        &self.image_buffer
    }

    fn get_pixel(&self, x: i32, y: i32) -> Option<Color> {
        if x < 0 || y < 0 || (x as u32) >= self.image_buffer.width() || (y as u32) >= self.image_buffer.height() {
            return None;
        }

        Some(self.image_buffer.get_pixel(x, y))
    }

    fn set_xor_mode(&mut self, xor_mode: bool) {
        self.xor_mode = xor_mode;
    }

    fn set_alpha(&mut self, alpha: u8) {
        self.alpha = alpha;
    }

    fn copy_area(&mut self, dx: i32, dy: i32, sx: i32, sy: i32, w: u32, h: u32, clip: Clip) {
        let image_width = (self.image_buffer.width() as i64).min(i32::MAX as i64);
        let image_height = (self.image_buffer.height() as i64).min(i32::MAX as i64);

        let x_start = (dx as i64).max(clip.x as i64).max(0);
        let y_start = (dy as i64).max(clip.y as i64).max(0);
        let x_end = (dx as i64 + w as i64).min(clip.x as i64 + clip.width as i64).min(image_width);
        let y_end = (dy as i64 + h as i64).min(clip.y as i64 + clip.height as i64).min(image_height);

        if x_start >= x_end || y_start >= y_end {
            return;
        }

        let mut pixels = Vec::with_capacity(((x_end - x_start) * (y_end - y_start)) as usize);
        for y_dst in y_start..y_end {
            for x_dst in x_start..x_end {
                let x_src = sx as i64 + x_dst - dx as i64;
                let y_src = sy as i64 + y_dst - dy as i64;

                if x_src < 0 || y_src < 0 || x_src >= image_width || y_src >= image_height {
                    continue;
                }

                pixels.push((x_dst as i32, y_dst as i32, self.image_buffer.get_pixel(x_src as i32, y_src as i32)));
            }
        }

        for (x, y, color) in pixels {
            self.image_buffer.put_pixel(x, y, color);
        }
    }

    fn draw(&mut self, dx: i32, dy: i32, w: u32, h: u32, src: &dyn Image, sx: i32, sy: i32, clip: Clip) {
        // iterate only the overlap of destination, source, image bounds and clip; i64 keeps
        // extreme guest offsets from overflowing or spinning through offscreen pixels
        let x_start = 0i64.max(-(dx as i64)).max(-(sx as i64)).max(clip.x as i64 - dx as i64);
        let x_end = (w as i64)
            .min(self.image_buffer.width() as i64 - dx as i64)
            .min(src.width() as i64 - sx as i64)
            .min(clip.x as i64 + clip.width as i64 - dx as i64);
        let y_start = 0i64.max(-(dy as i64)).max(-(sy as i64)).max(clip.y as i64 - dy as i64);
        let y_end = (h as i64)
            .min(self.image_buffer.height() as i64 - dy as i64)
            .min(src.height() as i64 - sy as i64)
            .min(clip.y as i64 + clip.height as i64 - dy as i64);

        if x_start >= x_end || y_start >= y_end {
            return;
        }

        // `src` may be this very image: rows go in the order that leaves its unread rows unwritten
        let rows = (0..y_end - y_start).map(|i| if dy > sy { y_end - 1 - i } else { y_start + i });

        if self.xor_mode {
            let x_step = if dx > sx { -1 } else { 1 };
            for y in rows {
                let mut x = if x_step < 0 { x_end - 1 } else { x_start };
                while x >= x_start && x < x_end {
                    let color = src.get_pixel((sx as i64 + x) as i32, (sy as i64 + y) as i32);
                    self.blend_pixel((dx as i64 + x) as i32, (dy as i64 + y) as i32, color);

                    x += x_step;
                }
            }
            return;
        }

        // A row at a time — read whole, then written whole, so a source in the same row is intact too.
        // Per pixel this was one read and one write of the backing array each (a lock and, on an ARM
        // guest, a page lookup): 80% of the canvas's time and 30% of a J2ME title's CPU (docs/report/0618).
        let px = (dx as i64 + x_start) as i32;
        let mut row = vec![Color { a: 0, r: 0, g: 0, b: 0 }; (x_end - x_start) as usize];
        let mut bg = row.clone();
        for y in rows {
            let py = (dy as i64 + y) as i32;
            src.get_pixels((sx as i64 + x_start) as i32, (sy as i64 + y) as i32, &mut row);
            if self.alpha != 255 {
                row.iter_mut().for_each(|color| color.a = scale_alpha(color.a, self.alpha));
            }
            if row.iter().any(|color| color.a != 255) {
                self.image_buffer.get_pixels(px, py, &mut bg);
                for (color, bg) in row.iter_mut().zip(&bg) {
                    if color.a != 255 {
                        *color = blend_over(*color, *bg);
                    }
                }
            }
            self.image_buffer.put_pixels(px, py, row.len() as u32, &row);
        }
    }

    fn draw_line(&mut self, x1: i32, y1: i32, x2: i32, y2: i32, color: Color, clip: Clip) {
        // pre-clip to image bounds: guest can pass extreme coordinates whose deltas
        // overflow i32 and whose bresenham walk would take billions of steps
        let Some((x1, y1, x2, y2)) = clip_segment(x1, y1, x2, y2, self.image_buffer.width(), self.image_buffer.height()) else {
            return;
        };

        // bresenham's line drawing
        let dx = (x2 - x1).abs();
        let dy = (y2 - y1).abs();
        let sx = if x1 < x2 { 1 } else { -1 };
        let sy = if y1 < y2 { 1 } else { -1 };
        let mut err = dx - dy;

        let mut x = x1;
        let mut y = y1;

        loop {
            self.plot(x, y, color, &clip);

            if x == x2 && y == y2 {
                break;
            }

            let e2 = 2 * err;
            if e2 > -dy {
                err -= dy;
                x += sx;
            }
            if e2 < dx {
                err += dx;
                y += sy;
            }
        }
    }

    fn draw_text(&mut self, font: &Font, string: &str, x: i32, y: i32, text_alignment: TextAlignment, color: Color, clip: Clip) {
        let size = FONT_SIZE;

        let total_width = string_width(font, string, size);
        let x = match text_alignment {
            TextAlignment::Left => x,
            TextAlignment::Center => x - (total_width / 2.0) as i32,
            TextAlignment::Right => x - total_width as i32,
        };

        // i64, as every other primitive: `clip.x + clip.width as i32` wrapped on a clip as wide as i32::MAX
        // (a guest's «no clip»), and the text was clipped away whole
        let inside = |at: i32, start: i32, len: u32| (start as i64..start as i64 + len as i64).contains(&(at as i64));
        text_pixels(font, string, x, y, |px, py, coverage| {
            if !inside(px, clip.x, clip.width) || !inside(py, clip.y, clip.height) {
                return;
            }
            self.blend_pixel(
                px,
                py,
                Color {
                    a: coverage,
                    r: color.r,
                    g: color.g,
                    b: color.b,
                },
            )
        });
    }

    fn draw_rect(&mut self, x: i32, y: i32, w: u32, h: u32, color: Color, clip: Clip) {
        if w == 0 || h == 0 {
            return;
        }

        // degenerate rect is a line; also avoids plotting pixels twice, which would
        // cancel out in xor mode
        if w == 1 || h == 1 {
            return self.fill_rect(x, y, w, h, color, clip);
        }

        let width = self.image_buffer.width();
        let height = self.image_buffer.height();
        let right = x as i64 + w as i64 - 1;
        let bottom = y as i64 + h as i64 - 1;

        for px in clamp_span(x, w, width) {
            self.plot(px, y, color, &clip);
            if bottom < height as i64 {
                self.plot(px, bottom as i32, color, &clip);
            }
        }

        let py_start = (y as i64 + 1).max(0);
        let py_end = bottom.min(height as i64);
        for py in py_start..py_end {
            self.plot(x, py as i32, color, &clip);
            if right < width as i64 {
                self.plot(right as i32, py as i32, color, &clip);
            }
        }
    }

    fn draw_arc(&mut self, x: i32, y: i32, w: u32, h: u32, start_angle: i32, arc_angle: i32, color: Color, clip: Clip) {
        if w == 0 || h == 0 {
            return;
        }

        let a = (w as f32 - 1.0) / 2.0;
        let b = (h as f32 - 1.0) / 2.0;
        let cx = x as f32 + a;
        let cy = y as f32 + b;

        self.stroke_arc(cx, cy, a, b, start_angle as f32, arc_angle as f32, color, &clip);
    }

    fn draw_round_rect(&mut self, x: i32, y: i32, w: u32, h: u32, arc_width: u32, arc_height: u32, color: Color, clip: Clip) {
        if w == 0 || h == 0 {
            return;
        }
        if arc_width == 0 || arc_height == 0 {
            return self.draw_rect(x, y, w, h, color, clip);
        }

        let rx = (arc_width.min(w) as f32 / 2.0).max(0.5);
        let ry = (arc_height.min(h) as f32 / 2.0).max(0.5);
        let rxi = rx.round() as i64;
        let ryi = ry.round() as i64;

        let width = self.image_buffer.width() as i64;
        let height = self.image_buffer.height() as i64;
        let left = x as i64;
        let right = x as i64 + w as i64 - 1;
        let top = y as i64;
        let bottom = y as i64 + h as i64 - 1;

        let px_start = (left + rxi).max(0);
        let px_end = (right - rxi + 1).min(width);
        for px in px_start..px_end {
            if (0..height).contains(&top) {
                self.plot(px as i32, top as i32, color, &clip);
            }
            if (0..height).contains(&bottom) {
                self.plot(px as i32, bottom as i32, color, &clip);
            }
        }

        let py_start = (top + ryi).max(0);
        let py_end = (bottom - ryi + 1).min(height);
        for py in py_start..py_end {
            if (0..width).contains(&left) {
                self.plot(left as i32, py as i32, color, &clip);
            }
            if (0..width).contains(&right) {
                self.plot(right as i32, py as i32, color, &clip);
            }
        }

        self.stroke_arc(right as f32 - rx, top as f32 + ry, rx, ry, 0.0, 90.0, color, &clip);
        self.stroke_arc(left as f32 + rx, top as f32 + ry, rx, ry, 90.0, 90.0, color, &clip);
        self.stroke_arc(left as f32 + rx, bottom as f32 - ry, rx, ry, 180.0, 90.0, color, &clip);
        self.stroke_arc(right as f32 - rx, bottom as f32 - ry, rx, ry, 270.0, 90.0, color, &clip);
    }

    fn fill_rect(&mut self, x: i32, y: i32, w: u32, h: u32, color: Color, clip: Clip) {
        let (xs, ys) = self.visible(x, y, w, h, &clip);
        if self.xor_mode {
            for py in ys {
                for px in xs.clone() {
                    self.plot(px, py, color, &clip);
                }
            }
            return;
        }

        let mut row = vec![color; xs.len()];
        for py in ys {
            if self.alpha != 255 {
                let color = Color { a: self.alpha, ..color };
                self.image_buffer.get_pixels(xs.start, py, &mut row);
                row.iter_mut().for_each(|bg| *bg = blend_over(color, *bg));
            }
            self.image_buffer.put_pixels(xs.start, py, row.len() as u32, &row);
        }
    }

    fn fill_arc(&mut self, x: i32, y: i32, w: u32, h: u32, start_angle: i32, arc_angle: i32, color: Color, clip: Clip) {
        if w == 0 || h == 0 {
            return;
        }

        let a = (w as f32 - 1.0) / 2.0;
        let b = (h as f32 - 1.0) / 2.0;
        let cx = x as f32 + a;
        let cy = y as f32 + b;
        let da = a.max(0.5);
        let db = b.max(0.5);
        let start = start_angle as f32;
        let sweep = arc_angle as f32;

        for py in clamp_span(y, h, self.image_buffer.height()) {
            for px in clamp_span(x, w, self.image_buffer.width()) {
                let nx = (px as f32 - cx) / da;
                let ny = (py as f32 - cy) / db;
                if nx * nx + ny * ny > 1.0 {
                    continue;
                }
                if !point_in_sweep(px as f32, py as f32, cx, cy, start, sweep) {
                    continue;
                }
                self.plot(px, py, color, &clip);
            }
        }
    }

    fn fill_round_rect(&mut self, x: i32, y: i32, w: u32, h: u32, arc_width: u32, arc_height: u32, color: Color, clip: Clip) {
        if w == 0 || h == 0 {
            return;
        }
        if arc_width == 0 || arc_height == 0 {
            return self.fill_rect(x, y, w, h, color, clip);
        }

        let rx = (arc_width.min(w) as f32 / 2.0).max(0.5);
        let ry = (arc_height.min(h) as f32 / 2.0).max(0.5);

        let left_center = x as f32 + rx;
        let right_center = (x as i64 + w as i64 - 1) as f32 - rx;
        let top_center = y as f32 + ry;
        let bottom_center = (y as i64 + h as i64 - 1) as f32 - ry;

        for py in clamp_span(y, h, self.image_buffer.height()) {
            let cy = if (py as f32) < top_center {
                top_center
            } else if (py as f32) > bottom_center {
                bottom_center
            } else {
                py as f32
            };
            for px in clamp_span(x, w, self.image_buffer.width()) {
                let cx = if (px as f32) < left_center {
                    left_center
                } else if (px as f32) > right_center {
                    right_center
                } else {
                    px as f32
                };

                let nx = (px as f32 - cx) / rx;
                let ny = (py as f32 - cy) / ry;
                if nx * nx + ny * ny <= 1.0 {
                    self.plot(px, py, color, &clip);
                }
            }
        }
    }

    fn invert_rect(&mut self, x: i32, y: i32, w: u32, h: u32, clip: Clip) {
        let image_width = self.image_buffer.width() as i64;
        let image_height = self.image_buffer.height() as i64;
        let x_start = (x as i64).max(clip.x as i64).max(0);
        let y_start = (y as i64).max(clip.y as i64).max(0);
        let x_end = (x as i64 + w as i64).min(clip.x as i64 + clip.width as i64).min(image_width);
        let y_end = (y as i64 + h as i64).min(clip.y as i64 + clip.height as i64).min(image_height);

        if x_start >= x_end || y_start >= y_end {
            return;
        }

        for py in y_start..y_end {
            for px in x_start..x_end {
                let color = self.image_buffer.get_pixel(px as i32, py as i32);
                self.image_buffer.put_pixel(
                    px as i32,
                    py as i32,
                    Color {
                        a: color.a,
                        r: !color.r,
                        g: !color.g,
                        b: !color.b,
                    },
                );
            }
        }
    }

    fn put_pixel(&mut self, x: i32, y: i32, color: Color, clip: Clip) {
        self.plot(x, y, color, &clip);
    }
}

#[derive(Clone, Copy)]
pub struct Clip {
    pub x: i32,
    pub y: i32,
    pub width: u32,
    pub height: u32,
}

impl Clip {
    pub fn intersect(&self, other: &Clip) -> Clip {
        let x = self.x.max(other.x);
        let y = self.y.max(other.y);
        let width = (self.x as i64 + self.width as i64).min(other.x as i64 + other.width as i64) - x as i64;
        let height = (self.y as i64 + self.height as i64).min(other.y as i64 + other.height as i64) - y as i64;

        Clip {
            x,
            y,
            width: width.clamp(0, u32::MAX as i64) as _,
            height: height.clamp(0, u32::MAX as i64) as _,
        }
    }
}

pub fn decode_image(data: &[u8]) -> Result<Box<dyn Image>> {
    extern crate std; // XXX

    use std::io::Cursor;

    if data.starts_with(b"LBMP") {
        return decode_lbmp(data);
    }

    // WIPI indexed BMPs mark transparency in bfReserved1 and biClrImportant (0x100 | index).
    if data.len() >= 54
        && data.starts_with(b"BM")
        && data[6..10] == [1, 0, 0, 0]
        && data[14..18] == [40, 0, 0, 0]
        && data[28..30] == [8, 0]
        && data[51..54] == [1, 0, 0]
    {
        let mut decoder = BmpDecoder::new(Cursor::new(data)).map_err(|error| WieError::FatalError(error.to_string()))?;
        let palette = decoder
            .get_palette()
            .ok_or_else(|| WieError::FatalError("Indexed BMP palette missing".into()))?
            .to_vec();
        decoder.set_indexed_color(true);
        let indices = DynamicImage::from_decoder(decoder)
            .map_err(|error| WieError::FatalError(error.to_string()))?
            .into_luma8();
        let pixels = indices
            .pixels()
            .map(|pixel| {
                let index = pixel.0[0];
                let [r, g, b] = palette[index as usize];
                u32::from_le_bytes([b, g, r, if index == data[50] { 0 } else { 255 }])
            })
            .collect();
        return Ok(Box::new(VecImageBuffer::<ArgbPixel>::from_raw(indices.width(), indices.height(), pixels)));
    }

    let image = ImageReader::new(Cursor::new(&data))
        .with_guessed_format()
        .map_err(|x| WieError::FatalError(x.to_string()))?
        .decode()
        .map_err(|x| WieError::FatalError(x.to_string()))?;
    let rgba = image.into_rgba8();

    let data = rgba.pixels().flat_map(|x| [x.0[2], x.0[1], x.0[0], x.0[3]]).collect::<Vec<_>>();

    Ok(Box::new(VecImageBuffer::<ArgbPixel>::from_raw(
        rgba.width(),
        rgba.height(),
        pod_collect_to_vec(&data),
    )) as Box<_>)
}

pub fn encode_bmp(image: &dyn Image) -> Result<Vec<u8>> {
    let rgb = image
        .colors()
        .into_iter()
        .flat_map(|color| [color.r, color.g, color.b])
        .collect::<Vec<_>>();
    let mut encoded = Vec::new();
    BmpEncoder::new(&mut encoded)
        .encode(&rgb, image.width(), image.height(), ExtendedColorType::Rgb8)
        .map_err(|error| WieError::FatalError(error.to_string()))?;

    Ok(encoded)
}

pub fn encode_png(image: &dyn Image) -> Result<Vec<u8>> {
    extern crate std;

    let rgba = image
        .colors()
        .into_iter()
        .flat_map(|color| [color.r, color.g, color.b, color.a])
        .collect::<Vec<_>>();
    let mut encoded = Vec::new();
    PngEncoder::new(&mut encoded)
        .write_image(&rgba, image.width(), image.height(), ExtendedColorType::Rgba8)
        .map_err(|x| WieError::FatalError(x.to_string()))?;

    Ok(encoded)
}

/// Every pixel a left-aligned `draw_text` of `string` at `(x, y)` visits, in its order, with the glyph's coverage there.
fn text_pixels(font: &Font, string: &str, x: i32, y: i32, mut pixel: impl FnMut(i32, i32, u8)) {
    let mut position = 0.0;
    for c in string.chars() {
        if c.is_control() {
            continue;
        }

        let glyph = font.glyph(c);
        for (i, &coverage) in glyph.coverage.iter().enumerate() {
            let px = x + ((i % glyph.width) as f32 + glyph.min.0 + position) as i32;
            let py = y + ((i / glyph.width) as f32 + glyph.min.1 + FONT_SIZE) as i32;
            pixel(px, py, coverage);
        }

        position += glyph.advance;
    }
}

/// The box a left-aligned `draw_text` of `string` at `(x, y)` stays inside — `[x0, y0, x1, y1)`, `None` when it
/// draws nothing — so a caller that copies pixels in and out for the draw can copy that box alone.
pub fn text_bounds(font: &Font, string: &str, x: i32, y: i32) -> Option<[i64; 4]> {
    let mut bounds: Option<[i64; 4]> = None;
    text_pixels(font, string, x, y, |px, py, _| {
        let (px, py) = (px as i64, py as i64);
        let [x0, y0, x1, y1] = bounds.unwrap_or([px, py, px + 1, py + 1]);
        bounds = Some([x0.min(px), y0.min(py), x1.max(px + 1), y1.max(py + 1)]);
    });

    bounds
}

pub fn string_width(font: &Font, string: &str, pt_size: f32) -> f32 {
    let font = sized(&font.0, pt_size);

    string.chars().map(|c| font.h_advance(font.scaled_glyph(c).id)).sum::<f32>()
}

#[cfg(test)]
mod tests {
    use alloc::{
        borrow::Cow,
        collections::{BTreeMap, BTreeSet},
        sync::Arc,
        vec,
        vec::Vec,
    };
    use spin::Mutex;

    use wie_util::Result;

    use crate::canvas::{Clip, Image, ImageBuffer, ImageBufferCanvas, decode_image};

    use super::{AbgrPixel, ArgbPixel, Canvas, Color, Font, PixelType, Rgb8Pixel, Rgb332Pixel, Rgb565Pixel, TextAlignment, VecImageBuffer};

    fn full_clip(size: u32) -> Clip {
        Clip {
            x: 0,
            y: 0,
            width: size,
            height: size,
        }
    }

    const WHITE: Color = Color {
        r: 255,
        g: 255,
        b: 255,
        a: 255,
    };

    const BACKGROUND: Color = Color {
        a: 255,
        r: 0x12,
        g: 0x34,
        b: 0x56,
    };

    const XOR_COLOR: Color = Color {
        a: 255,
        r: 0xf0,
        g: 0x0f,
        b: 0xaa,
    };

    fn is_set(image: &impl Image, x: i32, y: i32) -> bool {
        let c = image.get_pixel(x, y);
        c.r != 0 || c.g != 0 || c.b != 0
    }

    fn assert_color(image: &dyn Image, x: i32, y: i32, expected: Color) {
        let actual = image.get_pixel(x, y);
        assert_eq!((actual.a, actual.r, actual.g, actual.b), (expected.a, expected.r, expected.g, expected.b));
    }

    #[derive(Clone)]
    struct SharedImageBuffer {
        width: u32,
        height: u32,
        pixels: Arc<Mutex<Vec<Color>>>,
    }

    impl SharedImageBuffer {
        fn new(width: u32, pixels: Vec<Color>) -> Self {
            Self {
                width,
                height: pixels.len() as u32 / width,
                pixels: Arc::new(Mutex::new(pixels)),
            }
        }
    }

    impl Image for SharedImageBuffer {
        fn width(&self) -> u32 {
            self.width
        }

        fn height(&self) -> u32 {
            self.height
        }

        fn bytes_per_pixel(&self) -> u32 {
            4
        }

        fn get_pixel(&self, x: i32, y: i32) -> Color {
            self.pixels.lock()[(y as u32 * self.width + x as u32) as usize]
        }

        fn raw(&self) -> Cow<'_, [u8]> {
            Cow::Owned(Vec::new())
        }

        fn colors(&self) -> Vec<Color> {
            self.pixels.lock().clone()
        }
    }

    impl ImageBuffer for SharedImageBuffer {
        fn put_pixel(&mut self, x: i32, y: i32, color: Color) {
            self.pixels.lock()[(y as u32 * self.width + x as u32) as usize] = color;
        }

        fn put_pixels(&mut self, x: i32, y: i32, width: u32, colors: &[Color]) {
            for (index, color) in colors.iter().enumerate() {
                self.put_pixel(x + index as i32 % width as i32, y + index as i32 / width as i32, *color);
            }
        }

        fn xor_pixel(&mut self, x: i32, y: i32, color: Color) {
            let mut pixels = self.pixels.lock();
            let pixel = &mut pixels[(y as u32 * self.width + x as u32) as usize];
            pixel.r ^= color.r;
            pixel.g ^= color.g;
            pixel.b ^= color.b;
            pixel.a = 255;
        }
    }

    #[test]
    fn test_alpha_mixes_fills_lines_and_images_with_what_is_there() {
        let white = Color {
            a: 255,
            r: 255,
            g: 255,
            b: 255,
        };
        let black = Color { a: 255, r: 0, g: 0, b: 0 };
        // a night overlay: black at 80 of 255 over a lit map
        let dimmed = super::blend_over(Color { a: 80, ..black }, white);
        assert!((170..=180).contains(&dimmed.r));

        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(4, 4));
        canvas.fill_rect(0, 0, 4, 4, white, full_clip(4));
        canvas.set_alpha(80);
        canvas.fill_rect(0, 0, 2, 4, black, full_clip(4));
        canvas.draw_line(2, 0, 2, 3, black, full_clip(4));
        let mut source = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(1, 1));
        source.fill_rect(0, 0, 1, 1, black, full_clip(1));
        canvas.draw(3, 0, 1, 1, source.image(), 0, 0, full_clip(4));

        assert_color(canvas.image(), 1, 3, dimmed);
        assert_color(canvas.image(), 2, 3, dimmed);
        assert_color(canvas.image(), 3, 0, dimmed);
        assert_color(canvas.image(), 3, 1, white);

        canvas.set_alpha(255);
        canvas.fill_rect(0, 0, 1, 1, black, full_clip(4));
        assert_color(canvas.image(), 0, 0, black);
    }

    #[test]
    fn test_xor_mode_fill_rect_toggles_pixels() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(4, 4));

        canvas.fill_rect(0, 0, 4, 4, BACKGROUND, full_clip(4));
        canvas.set_xor_mode(true);
        canvas.fill_rect(1, 1, 2, 2, XOR_COLOR, full_clip(4));

        assert_color(
            canvas.image(),
            1,
            1,
            Color {
                a: 255,
                r: BACKGROUND.r ^ XOR_COLOR.r,
                g: BACKGROUND.g ^ XOR_COLOR.g,
                b: BACKGROUND.b ^ XOR_COLOR.b,
            },
        );
        assert_color(canvas.image(), 0, 0, BACKGROUND);

        canvas.fill_rect(1, 1, 2, 2, XOR_COLOR, full_clip(4));

        assert_color(canvas.image(), 1, 1, BACKGROUND);
    }

    #[test]
    fn test_xor_mode_transparent_source_is_noop() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(1, 1));
        canvas.fill_rect(0, 0, 1, 1, BACKGROUND, full_clip(1));
        canvas.set_xor_mode(true);

        let src = VecImageBuffer::<ArgbPixel>::from_raw(1, 1, vec![0x00ff0000]);
        canvas.draw(0, 0, 1, 1, &src, 0, 0, full_clip(1));

        assert_color(canvas.image(), 0, 0, BACKGROUND);
    }

    #[test]
    fn test_xor_mode_rgb332_toggles_native_pixel() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<Rgb332Pixel>::new(1, 1));
        let background = Color { a: 255, r: 0, g: 0, b: 0 };
        let source = Color { a: 255, r: 19, g: 0, b: 0 };

        canvas.fill_rect(0, 0, 1, 1, background, full_clip(1));
        canvas.set_xor_mode(true);
        canvas.fill_rect(0, 0, 1, 1, source, full_clip(1));
        canvas.fill_rect(0, 0, 1, 1, source, full_clip(1));

        assert_color(canvas.image(), 0, 0, background);
    }

    #[test]
    fn test_copy_area_respects_clip() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(4, 1));
        let red = Color { a: 255, r: 255, g: 0, b: 0 };
        let green = Color { a: 255, r: 0, g: 255, b: 0 };
        let blue = Color { a: 255, r: 0, g: 0, b: 255 };
        let black = Color { a: 255, r: 0, g: 0, b: 0 };
        let clip = Clip {
            x: 2,
            y: 0,
            width: 1,
            height: 1,
        };

        canvas.put_pixel(0, 0, red, full_clip(4));
        canvas.put_pixel(1, 0, green, full_clip(4));
        canvas.put_pixel(2, 0, blue, full_clip(4));
        canvas.put_pixel(3, 0, black, full_clip(4));

        canvas.copy_area(1, 0, 0, 0, 3, 1, clip);

        assert_color(canvas.image(), 0, 0, red);
        assert_color(canvas.image(), 1, 0, green);
        assert_color(canvas.image(), 2, 0, green);
        assert_color(canvas.image(), 3, 0, black);
    }

    #[test]
    fn test_draw_preserves_sources_for_overlapping_copy_and_xor() {
        let red = Color { a: 255, r: 255, g: 0, b: 0 };
        let green = Color { a: 255, r: 0, g: 255, b: 0 };
        let blue = Color { a: 255, r: 0, g: 0, b: 255 };
        let black = Color { a: 255, r: 0, g: 0, b: 0 };

        let shared = SharedImageBuffer::new(4, vec![red, green, blue, black]);
        let source = shared.clone();
        let mut canvas = ImageBufferCanvas::new(shared);
        canvas.draw(1, 0, 3, 1, &source, 0, 0, full_clip(4));

        assert_color(canvas.image(), 0, 0, red);
        assert_color(canvas.image(), 1, 0, red);
        assert_color(canvas.image(), 2, 0, green);
        assert_color(canvas.image(), 3, 0, blue);

        let shared = SharedImageBuffer::new(4, vec![red, green, blue, black]);
        let source = shared.clone();
        let mut canvas = ImageBufferCanvas::new(shared);
        canvas.set_xor_mode(true);
        canvas.draw(1, 0, 3, 1, &source, 0, 0, full_clip(4));

        assert_color(canvas.image(), 0, 0, red);
        assert_color(
            canvas.image(),
            1,
            0,
            Color {
                a: 255,
                r: 255,
                g: 255,
                b: 0,
            },
        );
        assert_color(
            canvas.image(),
            2,
            0,
            Color {
                a: 255,
                r: 0,
                g: 255,
                b: 255,
            },
        );
        assert_color(canvas.image(), 3, 0, blue);

        let shared = SharedImageBuffer::new(4, vec![red, green, blue, black]);
        let source = shared.clone();
        let mut canvas = ImageBufferCanvas::new(shared);
        canvas.draw(0, 0, 3, 1, &source, 1, 0, full_clip(4));

        assert_color(canvas.image(), 0, 0, green);
        assert_color(canvas.image(), 1, 0, blue);
        assert_color(canvas.image(), 2, 0, black);
        assert_color(canvas.image(), 3, 0, black);

        let shared = SharedImageBuffer::new(2, vec![red, green, blue, black, green, red]);
        let source = shared.clone();
        let mut canvas = ImageBufferCanvas::new(shared);
        canvas.draw(
            0,
            1,
            2,
            2,
            &source,
            0,
            0,
            Clip {
                x: 0,
                y: 0,
                width: 2,
                height: 3,
            },
        );

        assert_color(canvas.image(), 0, 0, red);
        assert_color(canvas.image(), 1, 0, green);
        assert_color(canvas.image(), 0, 1, red);
        assert_color(canvas.image(), 1, 1, green);
        assert_color(canvas.image(), 0, 2, blue);
        assert_color(canvas.image(), 1, 2, black);
    }

    // Counts how the canvas reaches its image: [get_pixel, get_pixels, put_pixel, put_pixels].
    struct CountingImageBuffer(VecImageBuffer<ArgbPixel>, [core::cell::Cell<usize>; 4]);

    impl CountingImageBuffer {
        fn count(&self, call: usize) {
            self.1[call].set(self.1[call].get() + 1);
        }
    }

    impl Image for CountingImageBuffer {
        fn width(&self) -> u32 {
            self.0.width()
        }

        fn height(&self) -> u32 {
            self.0.height()
        }

        fn bytes_per_pixel(&self) -> u32 {
            4
        }

        fn get_pixel(&self, x: i32, y: i32) -> Color {
            self.count(0);
            self.0.get_pixel(x, y)
        }

        fn get_pixels(&self, x: i32, y: i32, colors: &mut [Color]) {
            self.count(1);
            self.0.get_pixels(x, y, colors)
        }

        fn raw(&self) -> Cow<'_, [u8]> {
            self.0.raw()
        }

        fn colors(&self) -> Vec<Color> {
            self.0.colors()
        }
    }

    impl ImageBuffer for CountingImageBuffer {
        fn put_pixel(&mut self, x: i32, y: i32, color: Color) {
            self.count(2);
            self.0.put_pixel(x, y, color)
        }

        fn put_pixels(&mut self, x: i32, y: i32, width: u32, colors: &[Color]) {
            self.count(3);
            self.0.put_pixels(x, y, width, colors)
        }

        fn xor_pixel(&mut self, x: i32, y: i32, color: Color) {
            self.0.xor_pixel(x, y, color)
        }
    }

    // `draw` and `fill_rect` move a row a call. Each backing image pays per call (a lock, and on an ARM guest
    // a page lookup), so a walk that reaches it once a pixel is the cost this pins — and the pixels must be
    // the ones that walk produced.
    #[test]
    fn test_draw_and_fill_rect_reach_the_image_a_row_at_a_time() {
        let background = || (0..64).map(|i| 0xff00_0000 | (i * 0x03_0507)).collect::<Vec<u32>>();
        // 5×4: alpha cycles transparent / half / opaque, row 2 is opaque throughout, and row 3 is half
        // throughout — a row to blend that holds no transparent pixel
        let source = (0..20u32).map(|i| {
            let alpha = match i / 5 {
                2 => 255,
                3 => 128,
                _ => [0, 128, 255][i as usize % 3],
            };
            (alpha << 24) | (i * 0x0b_0d11)
        });
        let source = VecImageBuffer::<ArgbPixel>::from_raw(5, 4, source.collect());
        let clip = |x, y, width, height| Clip { x, y, width, height };

        // rows = the rows of the draw on the image and in the clip; reads = those holding a pixel to blend
        for (dx, dy, sx, sy, clip, rows, reads) in [
            (1, 1, 0, 0, full_clip(8), 4, 3),
            (-2, -1, 0, 0, full_clip(8), 3, 2),   // off the top-left corner
            (5, 6, 1, 1, full_clip(8), 2, 1),     // off the bottom-right one, from inside the source
            (1, 1, 0, 0, clip(2, 2, 2, 2), 2, 1), // cut by the clip on every side
            (1, 1, 0, 0, clip(0, 0, 0, 0), 0, 0),
            (1, 1, 0, 0, clip(-9, -9, 5, 5), 0, 0),
        ] {
            let mut by_row = ImageBufferCanvas::new(CountingImageBuffer(VecImageBuffer::from_raw(8, 8, background()), Default::default()));
            by_row.draw(dx, dy, 5, 4, &source, sx, sy, clip);

            // the walk this replaced: a pixel at a time through the single-pixel entry points
            let mut by_pixel = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::from_raw(8, 8, background()));
            for y in 0..4 - sy {
                for x in 0..5 - sx {
                    let Some(under) = by_pixel.get_pixel(dx + x, dy + y) else { continue };
                    let over = source.get_pixel(sx + x, sy + y);
                    let factor = over.a as f32 / 255.0;
                    let mix = |over: u8, under: u8| (over as f32 * factor + under as f32 * (1.0 - factor)) as u8;
                    let color = Color {
                        a: 255,
                        r: mix(over.r, under.r),
                        g: mix(over.g, under.g),
                        b: mix(over.b, under.b),
                    };
                    by_pixel.put_pixel(dx + x, dy + y, if over.a == 255 { over } else { color }, clip);
                }
            }
            assert_eq!(by_row.image().raw(), by_pixel.image().raw(), "draw at ({dx}, {dy}) from ({sx}, {sy})");
            let calls = by_row.into_inner().1.map(|x| x.get());
            assert_eq!(calls, [0, reads, 0, rows], "draw at ({dx}, {dy}) from ({sx}, {sy})");
        }

        for (x, y, w, h, clip, rows) in [
            (1, 2, 5, 3, full_clip(8), 3),
            (-3, 6, 5, 9, full_clip(8), 2),
            (0, 0, 8, 8, clip(3, 1, 2, 4), 4),
            (0, 0, 8, 8, clip(8, 0, 4, 4), 0),
        ] {
            let mut by_row = ImageBufferCanvas::new(CountingImageBuffer(VecImageBuffer::from_raw(8, 8, background()), Default::default()));
            by_row.fill_rect(x, y, w, h, XOR_COLOR, clip);

            let mut by_pixel = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::from_raw(8, 8, background()));
            for py in y..y + h as i32 {
                for px in x..x + w as i32 {
                    by_pixel.put_pixel(px, py, XOR_COLOR, clip);
                }
            }
            assert_eq!(by_row.image().raw(), by_pixel.image().raw(), "fill_rect at ({x}, {y})");
            assert_eq!(by_row.into_inner().1.map(|x| x.get()), [0, 0, 0, rows], "fill_rect at ({x}, {y})");
        }

        // The blend itself, by value: half of the source over the background, and a transparent source
        // pixel leaves the colour and makes the pixel opaque — what the per-pixel walk wrote.
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::from_raw(2, 1, vec![0xff00_00c8, 0x0001_0203]));
        let source = VecImageBuffer::<ArgbPixel>::from_raw(2, 1, vec![0x80c8_6400, 0x00ff_ffff]);
        canvas.draw(0, 0, 2, 1, &source, 0, 0, full_clip(2));
        assert_eq!(&*canvas.image().raw(), bytemuck::cast_slice::<u32, u8>(&[0xff64_3263, 0xff01_0203]));
    }

    // The font keeps what it rasterized: a character is outlined and rasterized once, however often it is
    // drawn (that work was 45% of `draw_text` — docs/report/0618). Each rasterization allocates its glyph,
    // so among glyphs held alive the distinct allocations are the rasterizations.
    #[test]
    fn test_font_rasterizes_a_character_once() {
        let font = Font::try_from_static(include_bytes!("../../assets/neodgm.ttf")).unwrap();
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(64, 16));
        for _ in 0..2 {
            canvas.draw_text(&font, "가A가 A", 0, 0, TextAlignment::Left, WHITE, full_clip(64));
        }
        // `draw_text` draws from the store: one entry a distinct character
        assert_eq!(font.1.lock().len(), 3);

        // and so does a clone of the font, from the same one
        let glyphs = [&font, &font.clone()].map(|font| "가A가 A".chars().map(|c| font.glyph(c)).collect::<Vec<_>>());
        let rasterized = glyphs.iter().flatten().map(Arc::as_ptr).collect::<BTreeSet<_>>();
        assert_eq!((glyphs.iter().flatten().count(), rasterized.len()), (10, 3));
        assert_eq!(font.1.lock().len(), 3);
    }

    // A title sizes the font by reading back what it drew: black text on white, then the pixels that are black.
    // SKT 36c859b7df28 draws four syllables at (0, 0) and takes `(x >> 3) + 1`, x the rightmost black pixel, for the
    // width of a half-width character. A handset's one-bit font answers with the edge of the ink. Mixed all the
    // way, the black pixels stop short of it: at this em `한글이야` reads 5 for characters that advance 6, the
    // title breaks its lines by that, and each runs off the right of the screen. Not every stroke is the colour
    // itself now either (`INK`), so what is held is the title's arithmetic and not the edge of the ink.
    #[test]
    fn test_text_read_back_by_its_colour_is_no_narrower_than_it_advances() {
        let font = Font::try_from_static(include_bytes!("../../assets/neodgm.ttf")).unwrap();
        let black = Color { a: 255, r: 0, g: 0, b: 0 };

        for text in ["가나다라", "한글이야", "달빛마을", "ABCDEFGH"] {
            let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(100, 20));
            canvas.fill_rect(0, 0, 100, 20, WHITE, full_clip(100));
            canvas.draw_text(&font, text, 0, 0, TextAlignment::Left, black, full_clip(100));

            let rgb = |x, y| canvas.get_pixel(x, y).map(|color| (color.r, color.g, color.b)).unwrap();
            let rightmost = |is: &dyn Fn((u8, u8, u8)) -> bool| (0..100).rev().find(|&x| (0..20).any(|y| is(rgb(x, y)))).unwrap();
            let ink = rightmost(&|pixel| pixel != (255, 255, 255));
            let own = rightmost(&|pixel| pixel == (0, 0, 0));

            // what the title's formula makes of it: a cell no narrower than half of what a syllable advances
            let advance = font.glyph(text.chars().next().unwrap()).advance;
            let cells = if text.is_ascii() { 1.0 } else { 2.0 };
            let read = ((own >> 3) + 1) as f32 * cells;
            assert!(read >= advance.floor(), "{text}: ink ends at {ink}, the text's own colour at {own}");
        }
    }

    // Two characters are never the same picture. A gap between two strokes of the bundled font is as narrow as a
    // stroke, and an `INK` that takes a half-covered pixel for the colour closes the ones that lie across two
    // pixels: at a half `에` and `예`, `벤` and `볜` are drawn pixel for pixel alike — 164 syllables share a picture
    // with another, 10 of them among the 2,350 of KS X 1001. Every Hangul syllable (those 2,350 are among them) and
    // printable ASCII, as `draw_text` places them: the box's corner from the pen, its width, its coverage.
    #[test]
    fn test_no_two_characters_are_drawn_as_the_same_picture() {
        let font = Font::try_from_static(include_bytes!("../../assets/neodgm.ttf")).unwrap();

        let mut pictures = BTreeMap::new();
        let mut same = Vec::new();
        for c in ('!'..='~').chain('가'..='힣') {
            let glyph = font.glyph(c);
            let picture = (glyph.min.0.to_bits(), glyph.min.1.to_bits(), glyph.width, glyph.coverage.clone());
            if let Some(other) = pictures.insert(picture, c) {
                same.push((other, c));
            }
        }
        assert_eq!(pictures.len() + same.len(), 94 + 11172);
        assert!(
            same.is_empty(),
            "{} characters are drawn as another's picture: {:?}",
            same.len(),
            &same[..same.len().min(8)]
        );
    }

    // Different pictures are not yet told apart: with a pixel that holds a whole stroke for the colour (12/16) the
    // test above is green with `뽄` and `쁜` one pixel apart where mixed all the way has them 1.76, and from 9/16
    // `0` and `8` are 2.44 apart for 3.57. So the pairs a player mixes up first, and the digits with a bowl among
    // themselves, stay as far apart as text mixed all the way has them at this em — the difference in coverage
    // summed, in whole pixels; each floor is that text's own value (docs/report/0756 §3). `3` and `9` alone are
    // 0.13 under theirs (4.70) and are held where they are. Measure the font again when `INK` or `FONT_EM` moves.
    #[test]
    fn test_look_alike_characters_are_no_closer_than_mixed_all_the_way() {
        let font = Font::try_from_static(include_bytes!("../../assets/neodgm.ttf")).unwrap();
        let picture = |c| {
            let glyph = font.glyph(c);
            let mut pixels = [0i32; 24 * 24];
            for (i, coverage) in glyph.coverage.iter().enumerate() {
                let (x, y) = (
                    (i % glyph.width) as i32 + glyph.min.0 as i32 + 4,
                    (i / glyph.width) as i32 + glyph.min.1 as i32 + 16,
                );
                pixels[(y * 24 + x) as usize] = *coverage as i32;
            }
            pixels
        };

        let pairs = [
            ('0', '3', 11.2),
            ('0', '5', 11.69),
            ('0', '6', 6.37),
            ('0', '8', 3.57),
            ('0', '9', 7.5),
            ('3', '5', 7.5),
            ('3', '6', 12.06),
            ('3', '8', 8.13),
            ('3', '9', 4.57),
            ('5', '6', 5.68),
            ('5', '8', 8.87),
            ('5', '9', 5.81),
            ('6', '8', 3.93),
            ('6', '9', 9.0),
            ('8', '9', 5.06),
            ('1', '4', 16.1),
            ('8', 'B', 1.69),
            ('에', '예', 2.38),
            ('엔', '옌', 1.81),
            ('벤', '볜', 1.38),
            ('낮', '낯', 1.12),
            ('논', '는', 1.75),
            ('놈', '늠', 1.75),
            ('농', '능', 1.75),
        ];
        for (a, b, floor) in pairs {
            let apart = picture(a).iter().zip(picture(b)).map(|(a, b)| (a - b).abs()).sum::<i32>() as f32 / 255.0;
            assert!(apart >= floor, "{a} and {b} are {apart} pixels apart, {floor} when mixed all the way");
        }
    }

    #[test]
    fn test_pixel_operations_respect_clip_and_invert_the_selected_area() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(3, 1));
        let clip = Clip {
            x: 1,
            y: 0,
            width: 1,
            height: 1,
        };

        canvas.put_pixel(0, 0, BACKGROUND, clip);
        assert_color(canvas.image(), 0, 0, Color { a: 0, r: 0, g: 0, b: 0 });

        canvas.put_pixel(1, 0, BACKGROUND, clip);
        assert_color(canvas.image(), 1, 0, BACKGROUND);
        assert_eq!(canvas.get_pixel(1, 0).map(|color| (color.r, color.g, color.b)), Some((0x12, 0x34, 0x56)));
        assert!(canvas.get_pixel(3, 0).is_none());

        canvas.invert_rect(0, 0, 3, 1, clip);
        assert_color(
            canvas.image(),
            1,
            0,
            Color {
                a: 255,
                r: !BACKGROUND.r,
                g: !BACKGROUND.g,
                b: !BACKGROUND.b,
            },
        );
        assert_color(canvas.image(), 2, 0, Color { a: 0, r: 0, g: 0, b: 0 });
    }

    #[test]
    fn test_invert_rect_preserves_alpha() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(3, 1));
        for (x, alpha) in [0, 128, 255].into_iter().enumerate() {
            canvas.put_pixel(
                x as i32,
                0,
                Color {
                    a: alpha,
                    r: 0x12,
                    g: 0x34,
                    b: 0x56,
                },
                full_clip(3),
            );
        }

        canvas.invert_rect(0, 0, 3, 1, full_clip(3));

        for (x, alpha) in [0, 128, 255].into_iter().enumerate() {
            assert_color(
                canvas.image(),
                x as i32,
                0,
                Color {
                    a: alpha,
                    r: !0x12,
                    g: !0x34,
                    b: !0x56,
                },
            );
        }
    }

    #[test]
    fn test_fill_arc_full_circle() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(32, 32));
        canvas.fill_arc(0, 0, 32, 32, 0, 360, WHITE, full_clip(32));
        let image = canvas.into_inner();

        assert!(is_set(&image, 16, 16), "center should be filled");
        assert!(!is_set(&image, 0, 0), "corner should be outside the ellipse");
        assert!(!is_set(&image, 31, 31), "corner should be outside the ellipse");
    }

    #[test]
    fn test_fill_arc_quadrant() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(32, 32));
        // 0..90 deg sweeps from 3 o'clock CCW to 12 o'clock => upper-right quadrant
        canvas.fill_arc(0, 0, 32, 32, 0, 90, WHITE, full_clip(32));
        let image = canvas.into_inner();

        assert!(is_set(&image, 24, 8), "upper-right quadrant should be filled");
        assert!(!is_set(&image, 8, 8), "upper-left quadrant should be empty");
        assert!(!is_set(&image, 8, 24), "lower-left quadrant should be empty");
        assert!(!is_set(&image, 24, 24), "lower-right quadrant should be empty");
    }

    #[test]
    fn test_fill_arc_negative_sweep_is_clockwise() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(32, 32));
        // 0..-90 deg sweeps CW from 3 o'clock to 6 o'clock => lower-right quadrant
        canvas.fill_arc(0, 0, 32, 32, 0, -90, WHITE, full_clip(32));
        let image = canvas.into_inner();

        assert!(is_set(&image, 24, 24), "lower-right quadrant should be filled");
        assert!(!is_set(&image, 24, 8), "upper-right quadrant should be empty");
    }

    #[test]
    fn test_draw_arc_endpoint() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(32, 32));
        canvas.draw_arc(0, 0, 32, 32, 0, 360, WHITE, full_clip(32));
        let image = canvas.into_inner();

        // bounding box 32x32 => center (15.5, 15.5), radius 15.5; nominal endpoints round to:
        assert!(is_set(&image, 31, 16), "3 o'clock (0 deg) point");
        assert!(is_set(&image, 16, 0), "12 o'clock (90 deg) point");
        assert!(is_set(&image, 0, 16), "9 o'clock (180 deg) point");
        assert!(is_set(&image, 16, 31), "6 o'clock (270 deg) point");
        assert!(!is_set(&image, 16, 16), "arc outline must not fill the interior");
    }

    #[test]
    fn test_draw_round_rect_outline() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(32, 32));
        canvas.draw_round_rect(0, 0, 32, 32, 16, 16, WHITE, full_clip(32));
        let image = canvas.into_inner();

        assert!(is_set(&image, 16, 0), "top straight edge");
        assert!(is_set(&image, 16, 31), "bottom straight edge");
        assert!(is_set(&image, 0, 16), "left straight edge");
        assert!(is_set(&image, 31, 16), "right straight edge");
        assert!(!is_set(&image, 0, 0), "rounded corner cut away");
        assert!(!is_set(&image, 16, 16), "outline must not fill the interior");
    }

    #[test]
    fn test_fill_arc_degenerate_width() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(8, 8));
        canvas.fill_arc(3, 0, 1, 8, 0, 360, WHITE, full_clip(8));
        let image = canvas.into_inner();

        for y in 0..8 {
            assert!(is_set(&image, 3, y), "degenerate 1px-wide column should be fully filled (y={y})");
        }
    }

    #[test]
    fn test_fill_round_rect_corners_empty() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(32, 32));
        canvas.fill_round_rect(0, 0, 32, 32, 16, 16, WHITE, full_clip(32));
        let image = canvas.into_inner();

        assert!(is_set(&image, 16, 16), "center should be filled");
        assert!(is_set(&image, 16, 0), "straight top edge should be filled");
        assert!(!is_set(&image, 0, 0), "rounded corner should be empty");
        assert!(!is_set(&image, 31, 0), "rounded corner should be empty");
    }

    #[test]
    fn test_clip_intersect_disjoint_is_empty() {
        let a = Clip {
            x: 0,
            y: 0,
            width: 10,
            height: 10,
        };
        let b = Clip {
            x: 20,
            y: 20,
            width: 5,
            height: 5,
        };

        let result = a.intersect(&b);

        assert_eq!(result.width, 0);
        assert_eq!(result.height, 0);
    }

    #[test]
    fn test_clip_intersect_partial() {
        let a = Clip {
            x: 0,
            y: 0,
            width: 10,
            height: 10,
        };
        let b = Clip {
            x: 5,
            y: 5,
            width: 10,
            height: 10,
        };

        let result = a.intersect(&b);

        assert_eq!(result.x, 5);
        assert_eq!(result.y, 5);
        assert_eq!(result.width, 5);
        assert_eq!(result.height, 5);
    }

    #[test]
    fn test_clip_intersect_extreme_values_no_overflow() {
        let a = Clip {
            x: 1,
            y: 1,
            width: u32::MAX,
            height: u32::MAX,
        };
        let b = Clip {
            x: 0,
            y: 0,
            width: 10,
            height: 10,
        };

        let result = a.intersect(&b);

        assert_eq!(result.x, 1);
        assert_eq!(result.y, 1);
        assert_eq!(result.width, 9);
        assert_eq!(result.height, 9);
    }

    #[test]
    fn test_draw_rect_clips_edges_independently() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(32, 32));
        let clip = Clip {
            x: 0,
            y: 16,
            width: 32,
            height: 16,
        };
        canvas.draw_rect(4, 4, 10, 20, WHITE, clip);
        let image = canvas.into_inner();

        assert!(is_set(&image, 4, 23), "bottom edge inside clip should be drawn");
        assert!(is_set(&image, 8, 23), "bottom edge interior pixels inside clip should be drawn");
        assert!(is_set(&image, 13, 23), "bottom edge inside clip should be drawn");
        assert!(!is_set(&image, 4, 4), "top edge outside clip must not be drawn");
        assert!(!is_set(&image, 4, 15), "vertical edges above clip must not be drawn");
        assert!(is_set(&image, 4, 16), "left edge inside clip should be drawn");
        assert!(is_set(&image, 13, 20), "right edge inside clip should be drawn");
        assert!(!is_set(&image, 5, 20), "rect interior must not be filled");
    }

    #[test]
    fn test_draw_line_includes_endpoint() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(10, 10));
        canvas.draw_line(1, 1, 5, 5, WHITE, full_clip(10));
        let image = canvas.into_inner();

        assert!(is_set(&image, 1, 1), "start point should be drawn");
        assert!(is_set(&image, 5, 5), "end point should be drawn");
    }

    #[test]
    fn test_draw_line_extreme_coordinates() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(10, 10));
        canvas.draw_line(-2_000_000_000, 5, 2_000_000_000, 5, WHITE, full_clip(10));
        let image = canvas.into_inner();

        for x in 0..10 {
            assert!(is_set(&image, x, 5), "visible span of extreme line should be drawn (x={x})");
        }
    }

    #[test]
    fn test_extreme_dimensions_terminate() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(10, 10));

        // must complete quickly and draw only the visible portion, whatever the guest passes
        canvas.draw_rect(0, 0, u32::MAX, u32::MAX, WHITE, full_clip(10));
        canvas.fill_rect(-5, -5, u32::MAX, u32::MAX, WHITE, full_clip(10));
        canvas.draw_rect(2, 2, 0x8000_0000, 5, WHITE, full_clip(10));
        canvas.fill_arc(0, 0, u32::MAX, u32::MAX, 0, 360, WHITE, full_clip(10));
        canvas.fill_round_rect(0, 0, u32::MAX, u32::MAX, 4, 4, WHITE, full_clip(10));
        canvas.draw_round_rect(-100, -100, u32::MAX, u32::MAX, 4, 4, WHITE, full_clip(10));
        canvas.draw_arc(0, 0, u32::MAX, u32::MAX, 0, 360, WHITE, full_clip(10));
        canvas.draw(
            -2_000_000_000,
            -2_000_000_000,
            u32::MAX,
            u32::MAX,
            &VecImageBuffer::<ArgbPixel>::new(4, 4),
            0,
            0,
            full_clip(10),
        );

        let image = canvas.into_inner();
        assert!(is_set(&image, 0, 0), "full-coverage fill must reach the visible area");
    }

    #[test]
    fn test_draw_rect_edges_visible_when_partially_offscreen() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(10, 10));

        // right/bottom edges far offscreen: only top and left edges are visible
        canvas.draw_rect(2, 2, 1_000_000, 1_000_000, WHITE, full_clip(10));
        let image = canvas.into_inner();

        assert!(is_set(&image, 5, 2), "top edge should be drawn");
        assert!(is_set(&image, 2, 5), "left edge should be drawn");
        assert!(!is_set(&image, 5, 5), "interior must stay empty");
    }

    #[test]
    fn test_draw_rect_xor_toggles_corners_once() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(8, 8));
        canvas.fill_rect(0, 0, 8, 8, BACKGROUND, full_clip(8));
        canvas.set_xor_mode(true);
        canvas.draw_rect(1, 1, 4, 4, XOR_COLOR, full_clip(8));

        let toggled = Color {
            a: 255,
            r: BACKGROUND.r ^ XOR_COLOR.r,
            g: BACKGROUND.g ^ XOR_COLOR.g,
            b: BACKGROUND.b ^ XOR_COLOR.b,
        };
        assert_color(canvas.image(), 1, 1, toggled);
        assert_color(canvas.image(), 4, 4, toggled);
        assert_color(canvas.image(), 2, 1, toggled);
        assert_color(canvas.image(), 1, 2, toggled);
    }

    #[test]
    fn test_draw_line_respects_clip() {
        let clip = Clip {
            x: 0,
            y: 0,
            width: 4,
            height: 4,
        };
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(10, 10));
        canvas.draw_line(6, 6, 9, 9, WHITE, clip);
        let image = canvas.into_inner();

        for i in 6..10 {
            assert!(!is_set(&image, i, i), "line outside clip must not be drawn ({i},{i})");
        }

        let clip = Clip {
            x: 0,
            y: 0,
            width: 4,
            height: 4,
        };
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(10, 10));
        canvas.draw_line(0, 0, 9, 9, WHITE, clip);
        let image = canvas.into_inner();

        assert!(is_set(&image, 2, 2), "part of the line inside clip should be drawn");
        assert!(!is_set(&image, 5, 5), "part of the line outside clip must not be drawn");
    }

    #[test]
    fn test_draw_line_single_point() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(10, 10));
        canvas.draw_line(3, 3, 3, 3, WHITE, full_clip(10));
        let image = canvas.into_inner();

        assert!(is_set(&image, 3, 3));
    }

    #[test]
    fn test_arc_respects_clip() {
        let mut canvas = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(32, 32));
        let clip = Clip {
            x: 0,
            y: 0,
            width: 16,
            height: 32,
        };
        canvas.fill_arc(0, 0, 32, 32, 0, 360, WHITE, clip);
        let image = canvas.into_inner();

        assert!(is_set(&image, 8, 16), "inside clip should be filled");
        assert!(!is_set(&image, 24, 16), "outside clip must not be filled");
    }

    // 2x2 RGBA PNG: (255,0,0,255) (0,255,0,128) / (0,0,255,255) (255,255,255,0)
    const PNG_2X2: [u8; 78] = [
        0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0x00, 0x00, 0x00, 0x0d, 0x49, 0x48, 0x44, 0x52, 0x00, 0x00, 0x00, 0x02, 0x00, 0x00, 0x00,
        0x02, 0x08, 0x06, 0x00, 0x00, 0x00, 0x72, 0xb6, 0x0d, 0x24, 0x00, 0x00, 0x00, 0x15, 0x49, 0x44, 0x41, 0x54, 0x78, 0x9c, 0x63, 0xf8, 0xcf,
        0xc0, 0xf0, 0x1f, 0x08, 0x1b, 0x18, 0x80, 0x34, 0x08, 0x30, 0x00, 0x00, 0x43, 0xd3, 0x08, 0x79, 0xc9, 0x15, 0x1c, 0x0f, 0x00, 0x00, 0x00,
        0x00, 0x49, 0x45, 0x4e, 0x44, 0xae, 0x42, 0x60, 0x82,
    ];

    #[test]
    fn test_decode_image_short_input_returns_err() {
        for data in [&[] as &[u8], &[b'L'], &[b'L', b'B'], &[b'L', b'B', b'M']] {
            let result = decode_image(data);
            assert!(result.is_err(), "expected Err for {}-byte input", data.len());
        }
    }

    #[test]
    fn test_decode_lbmp_truncated_header_returns_err() {
        // valid tag but header shorter than 24 bytes
        for len in 4..24 {
            let mut data = Vec::new();
            data.extend_from_slice(b"LBMP");
            data.resize(len, 0);

            let result = decode_image(&data);
            assert!(result.is_err(), "expected Err for {len}-byte LBMP input");
        }
    }

    #[test]
    fn test_decode_image_png() -> Result<()> {
        let image = decode_image(&PNG_2X2)?;

        assert_eq!(image.width(), 2);
        assert_eq!(image.height(), 2);
        assert_eq!(image.bytes_per_pixel(), 4);

        let expected = [(255, 255, 0, 0), (128, 0, 255, 0), (255, 0, 0, 255), (0, 255, 255, 255)];
        for (i, &(a, r, g, b)) in expected.iter().enumerate() {
            let color = image.get_pixel((i % 2) as i32, (i / 2) as i32);
            assert_eq!((color.a, color.r, color.g, color.b), (a, r, g, b), "pixel {i}");
        }

        // raw is stored BGRA per pixel (little-endian ArgbPixel)
        let raw = image.raw();
        assert_eq!(&raw[0..4], &[0, 0, 255, 255]);
        assert_eq!(&raw[4..8], &[0, 255, 0, 128]);

        Ok(())
    }

    #[test]
    fn test_decode_lbmp_rgb332() -> Result<()> {
        let mut data = Vec::new();
        data.extend_from_slice(b"LBMP"); // descriptor
        data.extend_from_slice(&8u32.to_le_bytes()); // type
        data.extend_from_slice(&2u32.to_le_bytes()); // width
        data.extend_from_slice(&2u32.to_le_bytes()); // height
        data.extend_from_slice(&4u32.to_le_bytes()); // size
        data.extend_from_slice(&0u32.to_le_bytes()); // mask
        data.extend_from_slice(&[0b111_000_00, 0b000_111_00, 0b000_000_11, 0xff]);

        let image = decode_image(&data)?;

        assert_eq!(image.width(), 2);
        assert_eq!(image.height(), 2);
        assert_eq!(image.bytes_per_pixel(), 4);

        let expected = [(252, 0, 0), (0, 252, 0), (0, 0, 255), (252, 252, 255)];
        for (i, &(r, g, b)) in expected.iter().enumerate() {
            let color = image.get_pixel((i % 2) as i32, (i / 2) as i32);
            assert_eq!((color.r, color.g, color.b), (r, g, b), "pixel {i}");
        }

        Ok(())
    }

    /// LBMP type 2 (2-bit gray, LCD page layout, optional mask plane) — f6fe2adc8cce's key legends
    /// and puzzle tiles, which failed with `Unsupported grayscale type 2`; the game's paint then
    /// dereferenced the null image on every frame. Each pixel below exercises one plane bit.
    #[test]
    fn test_decode_lbmp_gray2_planes_and_mask() -> Result<()> {
        let mut data = Vec::new();
        data.extend_from_slice(b"LBMP");
        for field in [2u32, 2, 2, 2, 1] {
            // type, width, height, size = width * ceil(height / 8), mask
            data.extend_from_slice(&field.to_le_bytes());
        }
        data.extend_from_slice(&[0b01, 0b10]); // plane 0 (high bit), column bytes, LSB = top row
        data.extend_from_slice(&[0b11, 0b00]); // plane 1 (low bit)
        data.extend_from_slice(&[0b10, 0b00]); // mask: set = transparent

        let image = decode_image(&data)?;

        let expected = [((0, 0), 0, 0xff), ((0, 1), 170, 0), ((1, 0), 255, 0xff), ((1, 1), 85, 0xff)];
        for ((x, y), level, alpha) in expected {
            let color = image.get_pixel(x, y);
            assert_eq!((color.r, color.g, color.b, color.a), (level, level, level, alpha), "pixel ({x}, {y})");
        }

        Ok(())
    }

    fn gray(v: u8) -> Color {
        Color { a: 0xff, r: v, g: v, b: v }
    }

    #[test]
    fn test_rgb332_roundtrip() {
        // (input gray value, expected raw, expected roundtrip rgb)
        let cases = [
            (0, 0b000_000_00, (0, 0, 0)),
            (18, 0b000_000_00, (0, 0, 0)),
            (19, 0b001_001_00, (36, 36, 0)),
            (128, 0b100_100_10, (144, 144, 170)),
            (255, 0b111_111_11, (252, 252, 255)),
        ];

        for (v, raw, (r, g, b)) in cases {
            assert_eq!(Rgb332Pixel::from_color(gray(v)), raw, "from_color({v})");
            let color = Rgb332Pixel::to_color(raw);
            assert_eq!((color.a, color.r, color.g, color.b), (0xff, r, g, b), "to_color({raw:#010b})");
        }
    }

    #[test]
    fn test_rgb565_roundtrip() {
        let cases = [
            (0, (0, 0, 0)),
            (18, (16, 16, 16)),
            (19, (16, 16, 16)),
            (128, (132, 130, 132)),
            (255, (255, 255, 255)),
        ];

        for (v, (r, g, b)) in cases {
            let color = Rgb565Pixel::to_color(Rgb565Pixel::from_color(gray(v)));
            assert_eq!((color.a, color.r, color.g, color.b), (0xff, r, g, b), "roundtrip({v})");
        }
    }

    // `to_color` looks each channel up; every 16-bit value must come out as the arithmetic it replaced gives it.
    #[test]
    fn test_rgb565_to_color_is_the_rounded_division_for_every_value() {
        for raw in 0..=u16::MAX {
            let color = Rgb565Pixel::to_color(raw);
            let (r, g, b) = ((raw >> 11) as u32, ((raw >> 5) & 0x3f) as u32, (raw & 0x1f) as u32);
            assert_eq!(
                (color.a, color.r as u32, color.g as u32, color.b as u32),
                (0xff, (r * 255 + 15) / 31, (g * 255 + 31) / 63, (b * 255 + 15) / 31),
                "to_color({raw:#06x})"
            );
        }
    }

    #[test]
    fn test_rgb8_roundtrip() {
        for v in [0, 18, 19, 128, 255] {
            let color = Rgb8Pixel::to_color(Rgb8Pixel::from_color(gray(v)));
            assert_eq!((color.a, color.r, color.g, color.b), (0xff, v, v, v), "roundtrip({v})");
        }
    }

    #[test]
    fn test_argb_abgr_roundtrip() {
        for v in [0, 18, 19, 128, 255] {
            let input = Color {
                a: v,
                r: v,
                g: 255 - v,
                b: v,
            };

            let color = ArgbPixel::to_color(ArgbPixel::from_color(input));
            assert_eq!((color.a, color.r, color.g, color.b), (v, v, 255 - v, v), "argb roundtrip({v})");

            let color = AbgrPixel::to_color(AbgrPixel::from_color(input));
            assert_eq!((color.a, color.r, color.g, color.b), (v, v, 255 - v, v), "abgr roundtrip({v})");
        }
    }
}
