//! Drawing at a render scale. A title that asks for one (wie-j2me reads `Otterpebble-Render-Scale` off its
//! manifest) keeps drawing in its own units — the 240×320 it was written for — and every unit is `scale` ×
//! `scale` pixels of the image it draws on: shapes and text are rasterized at that size, an image that has no
//! more pixels than units is magnified. Nothing in this file runs for a title that did not ask.

use alloc::{borrow::Cow, sync::Arc, vec, vec::Vec};
use core::ops::Range;

use ab_glyph::{Font as GlyphFont, ScaleFont};

use super::{
    ArgbPixel, Canvas, Clip, Color, Font, Glyph, Image, ImageBuffer, ImageBufferCanvas, PixelType, TextAlignment, blend_over, point_in_sweep,
};

/// What the bundled font (Neo둥근모) is drawn on: 16 units an em, every outline edge on that grid. At a whole
/// number of pixels a unit — an em of a multiple of 16 pixels — every edge is a pixel edge, so a glyph has no
/// partly covered pixel. `FONT_SIZE` (an em of 12 pixels — `FONT_EM`) is not such a size, which is why text is soft there.
pub const FONT_GRID: u32 = 16;

/// The line height every title is told (`javax.microedition.lcdui.Font.getHeight`), in its own units.
const LINE_HEIGHT: u32 = 12;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum ScaledFontSize {
    Small,
    Medium,
    Large,
}

/// The text of a scaled canvas: an em of `cells` pixels a grid unit, so `cells * FONT_GRID` pixels.
///
/// Medium is the largest such size that fits the line height a title already lays out with, so a title's
/// own coordinates keep holding its text: it is never taller than that line nor wider than the text it
/// replaces. Small and Large are one pixel a grid unit either side of it, with the line height of their own.
///
/// | scale | Small (em · line) | Medium | Large |
/// |---|---|---|---|
/// | 2 | 8 · 8 | 8 · 12 | 16 · 16 |
/// | 3 | 5⅓ · 6 | 10⅔ · 12 | 16 · 16 |
/// | 4 | 8 · 8 | 12 · 12 | 16 · 16 |
///
/// A character advances a whole number of the title's units (its pixels rounded up to one), so the width a
/// title is told times the scale is the width drawn, and the width of a string is the sum of its characters'.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct ScaledFont {
    scale: u32,
    cells: u32,
    height: u32,
    bold: bool,
}

impl ScaledFont {
    pub fn new(scale: u32, size: ScaledFontSize, bold: bool) -> Self {
        let medium = (LINE_HEIGHT * scale / FONT_GRID).max(1);
        let own_line = |cells: u32| (cells * FONT_GRID).div_ceil(scale);
        let (cells, height) = match size {
            ScaledFontSize::Small => ((medium - 1).max(1), own_line((medium - 1).max(1))),
            ScaledFontSize::Medium => (medium, LINE_HEIGHT),
            ScaledFontSize::Large => (medium + 1, own_line(medium + 1)),
        };

        Self { scale, cells, height, bold }
    }

    /// The em, in pixels of the image.
    pub fn px(&self) -> u32 {
        self.cells * FONT_GRID
    }

    /// The line height, in the title's units.
    pub fn height(&self) -> i32 {
        self.height as i32
    }

    /// What `c` advances, in the title's units. A control character is not drawn and advances nothing.
    pub fn char_width(&self, font: &Font, c: char) -> i32 {
        if c.is_control() {
            return 0;
        }

        (font.scaled_glyph(self.key(c)).advance / self.scale as f32).ceil() as i32
    }

    pub fn string_width(&self, font: &Font, string: &str) -> i32 {
        string.chars().map(|c| self.char_width(font, c)).sum()
    }

    fn key(&self, c: char) -> GlyphKey {
        GlyphKey {
            c,
            px: self.px(),
            // half a grid unit, rounded up: the stems thicken and the one-unit gaps inside a syllable stay open
            smear: if self.bold { self.cells.div_ceil(2) } else { 0 },
        }
    }
}

/// A character as a scaled canvas keeps it: at an em of `px` pixels, every row smeared `smear` pixels to the right.
#[derive(Clone, Copy, Debug, PartialEq, Eq, Hash)]
pub(super) struct GlyphKey {
    c: char,
    px: u32,
    smear: u32,
}

impl Font {
    /// As `glyph`, but `min` is from the top-left of the em box rather than from the pen on the baseline.
    fn scaled_glyph(&self, key: GlyphKey) -> Arc<Glyph> {
        if let Some(glyph) = self.2.lock().get(&key) {
            return glyph.clone();
        }

        // an em of `px` pixels is 0.75 `px` points (96 pixels an inch)
        let font = self.0.as_scaled(self.0.pt_to_px_scale(key.px as f32 * 0.75).unwrap());
        let scaled = font.scaled_glyph(key.c);
        let mut glyph = Glyph {
            advance: font.h_advance(scaled.id),
            min: (0.0, 0.0),
            width: 0,
            coverage: Vec::new(),
        };
        if let Some(outlined) = font.outline_glyph(scaled) {
            let bounds = outlined.px_bounds();
            glyph.min = (bounds.min.x, bounds.min.y + font.ascent());
            glyph.width = bounds.width() as usize;
            outlined.draw(|_, _, c| glyph.coverage.push((c * 255.0 + 0.5) as u8));
        }
        let smear = key.smear as usize;
        if smear > 0 && glyph.width > 0 {
            let width = glyph.width + smear;
            let mut coverage = vec![0; glyph.coverage.len() / glyph.width * width];
            for (row, smeared) in glyph.coverage.chunks_exact(glyph.width).zip(coverage.chunks_exact_mut(width)) {
                for (x, &c) in row.iter().enumerate() {
                    for at in &mut smeared[x..=x + smear] {
                        *at = (*at).max(c);
                    }
                }
            }
            glyph.width = width;
            glyph.coverage = coverage;
        }

        let glyph = Arc::new(glyph);
        self.2.lock().insert(key, glyph.clone());
        glyph
    }
}

/// An image whose every pixel is `scale` × `scale` pixels of `backing`: its size, and what a read of it gives, are
/// in the units of the title that drew it. A read gives the mean of the block (colour weighted by alpha), so a
/// block of one colour reads as that colour and a stroke thinner than a unit still shows in the unit it crosses —
/// a title that reads back text it drew (to enlarge it itself) gets every stroke, as it did at a pixel a unit.
pub struct ScaledImage<I> {
    backing: I,
    scale: u32,
}

impl<I> ScaledImage<I>
where
    I: Image,
{
    pub fn new(backing: I, scale: u32) -> Self {
        Self { backing, scale }
    }
}

impl<I> Image for ScaledImage<I>
where
    I: Image,
{
    fn width(&self) -> u32 {
        self.backing.width() / self.scale
    }

    fn height(&self) -> u32 {
        self.backing.height() / self.scale
    }

    fn bytes_per_pixel(&self) -> u32 {
        4
    }

    fn get_pixel(&self, x: i32, y: i32) -> Color {
        block_mean(&self.backing, x, y, self.scale)
    }

    fn raw(&self) -> Cow<'_, [u8]> {
        let raw = self.colors().into_iter().flat_map(|color| ArgbPixel::from_color(color).to_ne_bytes());

        Cow::Owned(raw.collect())
    }

    fn colors(&self) -> Vec<Color> {
        let (width, height) = (self.width() as i32, self.height() as i32);

        (0..height).flat_map(|y| (0..width).map(move |x| self.get_pixel(x, y))).collect()
    }

    fn scaled(&self) -> Option<(u32, &dyn Image)> {
        Some((self.scale, &self.backing))
    }
}

// The mean of the block of `image` that unit (x, y) is: alpha as it is, colour weighted by it.
fn block_mean(image: &dyn Image, x: i32, y: i32, scale: u32) -> Color {
    let scale = scale as i32;
    let (mut a, mut r, mut g, mut b) = (0u32, 0u32, 0u32, 0u32);
    for py in y * scale..(y + 1) * scale {
        for px in x * scale..(x + 1) * scale {
            let color = image.get_pixel(px, py);
            a += color.a as u32;
            r += color.r as u32 * color.a as u32;
            g += color.g as u32 * color.a as u32;
            b += color.b as u32 * color.a as u32;
        }
    }
    if a == 0 {
        return Color { a: 0, r: 0, g: 0, b: 0 };
    }
    let mean = |sum: u32| ((sum + a / 2) / a) as u8;
    let pixels = (scale * scale) as u32;

    Color {
        a: ((a + pixels / 2) / pixels) as u8,
        r: mean(r),
        g: mean(g),
        b: mean(b),
    }
}

/// A canvas over an image `scale` times the size its caller draws in. Every `Canvas` call takes the caller's units
/// and lands on whole blocks of `scale` × `scale` pixels, so shapes that met in those units still meet.
pub struct ScaledCanvas<T>
where
    T: ImageBuffer + Image,
{
    inner: ImageBufferCanvas<T>,
    scale: u32,
}

impl<T> ScaledCanvas<T>
where
    T: ImageBuffer + Image,
{
    pub fn new(image_buffer: T, scale: u32) -> Self {
        Self {
            inner: ImageBufferCanvas::new(image_buffer),
            scale,
        }
    }

    pub fn scale(&self) -> u32 {
        self.scale
    }

    /// The canvas a pixel a unit, for a caller that has laid a shape out in pixels itself (`device_clip` for its clip).
    pub fn device(&mut self) -> &mut ImageBufferCanvas<T> {
        &mut self.inner
    }

    pub fn device_clip(&self, clip: Clip) -> Clip {
        Clip {
            x: self.at(clip.x as i64),
            y: self.at(clip.y as i64),
            width: clip.width.saturating_mul(self.scale),
            height: clip.height.saturating_mul(self.scale),
        }
    }

    // A unit to its first pixel. Saturating: a guest passes any i32, and whatever saturates is far off the image.
    fn at(&self, unit: i64) -> i32 {
        (unit * self.scale as i64).clamp(i32::MIN as i64, i32::MAX as i64) as i32
    }

    fn len(&self, units: u32) -> u32 {
        units.saturating_mul(self.scale)
    }

    /// The pixels of the box `inside` holds for, a row at a time: one write of the backing array a run, not one a
    /// pixel. A scaled shape has `scale`² times the pixels, and a write a pixel was what a draw cost (docs/report/0618).
    fn fill_where(&mut self, (x, y, w, h): (i32, i32, u32, u32), color: Color, clip: &Clip, inside: impl Fn(i32, i32) -> bool) {
        let (xs, ys) = self.inner.visible(x, y, w, h, clip);
        if self.inner.xor_mode {
            for py in ys {
                for px in xs.clone().filter(|&px| inside(px, py)) {
                    self.inner.plot(px, py, color, clip);
                }
            }
            return;
        }

        let row = vec![color; xs.len()];
        for py in ys {
            let mut px = xs.start;
            while px < xs.end {
                if !inside(px, py) {
                    px += 1;
                    continue;
                }
                let start = px;
                while px < xs.end && inside(px, py) {
                    px += 1;
                }
                self.inner
                    .image_buffer
                    .put_pixels(start, py, (px - start) as u32, &row[..(px - start) as usize]);
            }
        }
    }

    /// `draw` of an image a pixel a unit: each of its pixels becomes a block. `src` is never this canvas's image.
    #[allow(clippy::too_many_arguments)]
    fn draw_magnified(&mut self, dx: i32, dy: i32, w: u32, h: u32, src: &dyn Image, sx: i32, sy: i32, clip: Clip) {
        let scale = self.scale as i64;
        // the overlap of destination, source, image and clip, in units — as `ImageBufferCanvas::draw` takes it in pixels
        let x_start = 0i64.max(-(dx as i64)).max(-(sx as i64)).max(clip.x as i64 - dx as i64);
        let x_end = (w as i64)
            .min(self.inner.image_buffer.width() as i64 / scale - dx as i64)
            .min(src.width() as i64 - sx as i64)
            .min(clip.x as i64 + clip.width as i64 - dx as i64);
        let y_start = 0i64.max(-(dy as i64)).max(-(sy as i64)).max(clip.y as i64 - dy as i64);
        let y_end = (h as i64)
            .min(self.inner.image_buffer.height() as i64 / scale - dy as i64)
            .min(src.height() as i64 - sy as i64)
            .min(clip.y as i64 + clip.height as i64 - dy as i64);
        if x_start >= x_end || y_start >= y_end {
            return;
        }

        let px = ((dx as i64 + x_start) * scale) as i32;
        let mut units = vec![Color { a: 0, r: 0, g: 0, b: 0 }; (x_end - x_start) as usize];
        let mut row = vec![units[0]; units.len() * scale as usize];
        let mut blended = row.clone();
        let mut bg = row.clone();
        for y in y_start..y_end {
            src.get_pixels((sx as i64 + x_start) as i32, (sy as i64 + y) as i32, &mut units);
            for (block, color) in row.chunks_exact_mut(scale as usize).zip(&units) {
                block.fill(*color);
            }
            let opaque = units.iter().all(|color| color.a == 255);
            for py in ((dy as i64 + y) * scale) as i32..((dy as i64 + y + 1) * scale) as i32 {
                if self.inner.xor_mode {
                    for (i, color) in row.iter().enumerate() {
                        self.inner.blend_pixel(px + i as i32, py, *color);
                    }
                } else if opaque {
                    self.inner.image_buffer.put_pixels(px, py, row.len() as u32, &row);
                } else {
                    self.inner.image_buffer.get_pixels(px, py, &mut bg);
                    for ((out, color), bg) in blended.iter_mut().zip(&row).zip(&bg) {
                        *out = if color.a == 255 { *color } else { blend_over(*color, *bg) };
                    }
                    self.inner.image_buffer.put_pixels(px, py, blended.len() as u32, &blended);
                }
            }
        }
    }

    /// `draw_text` at `style`. `(x, y)` is the top-left of the line (the top-middle or top-right, as
    /// `text_alignment` says), in units: the em box sits in the middle of the line's height.
    #[allow(clippy::too_many_arguments)]
    pub fn draw_text_styled(
        &mut self,
        font: &Font,
        string: &str,
        x: i32,
        y: i32,
        text_alignment: TextAlignment,
        color: Color,
        clip: Clip,
        style: ScaledFont,
    ) {
        let scale = self.scale as i64;
        let width = style.string_width(font, string) as i64;
        let x = match text_alignment {
            TextAlignment::Left => x as i64,
            TextAlignment::Center => x as i64 - width / 2,
            TextAlignment::Right => x as i64 - width,
        };

        let clip = self.device_clip(clip);
        let image = Clip {
            x: 0,
            y: 0,
            width: self.inner.image_buffer.width(),
            height: self.inner.image_buffer.height(),
        };
        let visible = clip.intersect(&image);
        let columns = visible.x as i64..visible.x as i64 + visible.width as i64;
        let rows = visible.y as i64..visible.y as i64 + visible.height as i64;

        let top = y as i64 * scale + ((style.height as i64 * scale - style.px() as i64) / 2).max(0);
        let mut pen = x * scale;
        let mut ink = Vec::new();
        for c in string.chars() {
            if c.is_control() {
                continue;
            }

            let glyph = font.scaled_glyph(style.key(c));
            if glyph.width > 0 {
                let left = pen + glyph.min.0.floor() as i64;
                ink.resize(glyph.width, color);
                for (row, coverage) in glyph.coverage.chunks_exact(glyph.width).enumerate() {
                    let py = top + glyph.min.1.floor() as i64 + row as i64;
                    if !rows.contains(&py) {
                        continue;
                    }
                    self.draw_coverage(left, py as i32, coverage, color, &ink, &columns);
                }
            }

            pen += style.char_width(font, c) as i64 * scale;
        }
    }

    // One row of a glyph: a run of full coverage is one write, anything else is blended a pixel at a time.
    fn draw_coverage(&mut self, left: i64, py: i32, coverage: &[u8], color: Color, ink: &[Color], columns: &Range<i64>) {
        let first = (columns.start - left).clamp(0, coverage.len() as i64) as usize;
        let last = (columns.end - left).clamp(0, coverage.len() as i64) as usize;
        let mut i = first;
        while i < last {
            let px = (left + i as i64) as i32;
            if coverage[i] == 255 && !self.inner.xor_mode {
                let start = i;
                while i < last && coverage[i] == 255 {
                    i += 1;
                }
                self.inner.image_buffer.put_pixels(px, py, (i - start) as u32, &ink[..i - start]);
                continue;
            }
            if coverage[i] != 0 {
                self.inner.blend_pixel(px, py, Color { a: coverage[i], ..color });
            }
            i += 1;
        }
    }
}

// The ellipse `fill_arc` fills in a box, as it tests it.
struct Ellipse {
    cx: f32,
    cy: f32,
    a: f32,
    b: f32,
}

impl Ellipse {
    fn new(x: i32, y: i32, w: u32, h: u32) -> Self {
        let a = (w as f32 - 1.0) / 2.0;
        let b = (h as f32 - 1.0) / 2.0;

        Self {
            cx: x as f32 + a,
            cy: y as f32 + b,
            a: a.max(0.5),
            b: b.max(0.5),
        }
    }

    fn contains(&self, px: i32, py: i32) -> bool {
        let nx = (px as f32 - self.cx) / self.a;
        let ny = (py as f32 - self.cy) / self.b;

        nx * nx + ny * ny <= 1.0
    }
}

// The shape `fill_round_rect` fills, as it tests it. No arc is square corners.
struct RoundRect {
    xs: Range<i64>,
    ys: Range<i64>,
    radii: Option<(f32, f32)>,
    centers: (f32, f32, f32, f32),
}

impl RoundRect {
    fn new(x: i32, y: i32, w: u32, h: u32, arc_width: u32, arc_height: u32) -> Self {
        let rx = (arc_width.min(w) as f32 / 2.0).max(0.5);
        let ry = (arc_height.min(h) as f32 / 2.0).max(0.5);

        Self {
            xs: x as i64..x as i64 + w as i64,
            ys: y as i64..y as i64 + h as i64,
            radii: (arc_width > 0 && arc_height > 0).then_some((rx, ry)),
            centers: (
                x as f32 + rx,
                (x as i64 + w as i64 - 1) as f32 - rx,
                y as f32 + ry,
                (y as i64 + h as i64 - 1) as f32 - ry,
            ),
        }
    }

    fn contains(&self, px: i32, py: i32) -> bool {
        if !self.xs.contains(&(px as i64)) || !self.ys.contains(&(py as i64)) {
            return false;
        }
        let Some((rx, ry)) = self.radii else {
            return true;
        };
        let (left, right, top, bottom) = self.centers;
        // a pixel between the corner centres is its own centre: only a corner's pixels are tested against the arc
        let nearest = |at: f32, low: f32, high: f32| {
            if at < low {
                low
            } else if at > high {
                high
            } else {
                at
            }
        };
        let nx = (px as f32 - nearest(px as f32, left, right)) / rx;
        let ny = (py as f32 - nearest(py as f32, top, bottom)) / ry;

        nx * nx + ny * ny <= 1.0
    }
}

#[allow(clippy::too_many_arguments)]
impl<T> Canvas for ScaledCanvas<T>
where
    T: ImageBuffer + Image,
{
    /// The image drawn on, a pixel a pixel — `scale` times the units every other method here takes.
    fn image(&self) -> &dyn Image {
        self.inner.image()
    }

    fn get_pixel(&self, x: i32, y: i32) -> Option<Color> {
        let image = &self.inner.image_buffer;
        if x < 0 || y < 0 || x as u32 >= image.width() / self.scale || y as u32 >= image.height() / self.scale {
            return None;
        }

        Some(block_mean(image, x, y, self.scale))
    }

    fn set_xor_mode(&mut self, xor_mode: bool) {
        self.inner.set_xor_mode(xor_mode);
    }

    // ponytail: only what goes through `inner` is mixed; the rows this canvas writes itself (text, triangles) stay
    // opaque. Nothing asks: a render scale is a J2ME manifest's, and alpha is WIPI's. Mix there when one title has both.
    fn set_alpha(&mut self, alpha: u8) {
        self.inner.set_alpha(alpha);
    }

    fn copy_area(&mut self, dx: i32, dy: i32, sx: i32, sy: i32, w: u32, h: u32, clip: Clip) {
        let clip = self.device_clip(clip);
        self.inner.copy_area(
            self.at(dx as i64),
            self.at(dy as i64),
            self.at(sx as i64),
            self.at(sy as i64),
            self.len(w),
            self.len(h),
            clip,
        );
    }

    fn draw(&mut self, dx: i32, dy: i32, w: u32, h: u32, src: &dyn Image, sx: i32, sy: i32, clip: Clip) {
        match src.scaled() {
            // as many pixels a unit as this canvas: they go across as they are
            Some((scale, backing)) if scale == self.scale => {
                let clip = self.device_clip(clip);
                self.inner.draw(
                    self.at(dx as i64),
                    self.at(dy as i64),
                    self.len(w),
                    self.len(h),
                    backing,
                    self.at(sx as i64),
                    self.at(sy as i64),
                    clip,
                );
            }
            _ => self.draw_magnified(dx, dy, w, h, src, sx, sy, clip),
        }
    }

    // A line a unit wide: `scale` lines a pixel apart, from the first pixel of one end's block to the last of the
    // other's. Side by side along the minor axis, so no pixel is drawn twice (it would cancel in xor mode).
    fn draw_line(&mut self, x1: i32, y1: i32, x2: i32, y2: i32, color: Color, clip: Clip) {
        let clip = self.device_clip(clip);
        let steep = (y2 as i64 - y1 as i64).abs() > (x2 as i64 - x1 as i64).abs();
        let forward = if steep { y1 <= y2 } else { x1 <= x2 };
        let ((x1, y1), (x2, y2)) = if forward { ((x1, y1), (x2, y2)) } else { ((x2, y2), (x1, y1)) };
        let (x1, y1, x2, y2) = (self.at(x1 as i64), self.at(y1 as i64), self.at(x2 as i64), self.at(y2 as i64));
        let last = self.scale as i32 - 1;
        for i in 0..self.scale as i32 {
            if steep {
                self.inner
                    .draw_line(x1.saturating_add(i), y1, x2.saturating_add(i), y2.saturating_add(last), color, clip);
            } else {
                self.inner
                    .draw_line(x1, y1.saturating_add(i), x2.saturating_add(last), y2.saturating_add(i), color, clip);
            }
        }
    }

    fn draw_text(&mut self, font: &Font, string: &str, x: i32, y: i32, text_alignment: TextAlignment, color: Color, clip: Clip) {
        let style = ScaledFont::new(self.scale, ScaledFontSize::Medium, false);
        self.draw_text_styled(font, string, x, y, text_alignment, color, clip, style);
    }

    fn draw_rect(&mut self, x: i32, y: i32, w: u32, h: u32, color: Color, clip: Clip) {
        if w == 0 || h == 0 {
            return;
        }
        if w == 1 || h == 1 {
            return self.fill_rect(x, y, w, h, color, clip);
        }

        // four bars a unit thick; the sides stop short of the top and bottom, so no pixel is drawn twice
        let clip = self.device_clip(clip);
        let (left, top) = (self.at(x as i64), self.at(y as i64));
        let right = self.at(x as i64 + w as i64 - 1);
        let bottom = self.at(y as i64 + h as i64 - 1);
        let side_top = self.at(y as i64 + 1);
        let (width, side_height) = (self.len(w), self.len(h - 2));
        self.inner.fill_rect(left, top, width, self.scale, color, clip);
        self.inner.fill_rect(left, bottom, width, self.scale, color, clip);
        self.inner.fill_rect(left, side_top, self.scale, side_height, color, clip);
        self.inner.fill_rect(right, side_top, self.scale, side_height, color, clip);
    }

    // The ring between the ellipse `fill_arc` fills in this box and the one it fills a unit inside it.
    fn draw_arc(&mut self, x: i32, y: i32, w: u32, h: u32, start_angle: i32, arc_angle: i32, color: Color, clip: Clip) {
        if w == 0 || h == 0 {
            return;
        }

        let clip = self.device_clip(clip);
        let (x, y, width, height) = (self.at(x as i64), self.at(y as i64), self.len(w), self.len(h));
        let outer = Ellipse::new(x, y, width, height);
        let hole = (w > 2 && h > 2).then(|| {
            let inset = self.scale as i32;
            Ellipse::new(
                x.saturating_add(inset),
                y.saturating_add(inset),
                width - 2 * self.scale,
                height - 2 * self.scale,
            )
        });
        let (start, sweep) = (start_angle as f32, arc_angle as f32);
        self.fill_where((x, y, width, height), color, &clip, |px, py| {
            outer.contains(px, py)
                && !hole.as_ref().is_some_and(|hole| hole.contains(px, py))
                && point_in_sweep(px as f32, py as f32, outer.cx, outer.cy, start, sweep)
        });
    }

    // The ring between the shape `fill_round_rect` fills in this box and the one it fills a unit inside it.
    fn draw_round_rect(&mut self, x: i32, y: i32, w: u32, h: u32, arc_width: u32, arc_height: u32, color: Color, clip: Clip) {
        if w == 0 || h == 0 {
            return;
        }
        if arc_width == 0 || arc_height == 0 {
            return self.draw_rect(x, y, w, h, color, clip);
        }

        let clip = self.device_clip(clip);
        let (x, y, width, height) = (self.at(x as i64), self.at(y as i64), self.len(w), self.len(h));
        let outer = RoundRect::new(x, y, width, height, self.len(arc_width), self.len(arc_height));
        let hole = (w > 2 && h > 2).then(|| {
            let inset = self.scale as i32;
            RoundRect::new(
                x.saturating_add(inset),
                y.saturating_add(inset),
                width - 2 * self.scale,
                height - 2 * self.scale,
                self.len(arc_width.saturating_sub(2)),
                self.len(arc_height.saturating_sub(2)),
            )
        });
        self.fill_where((x, y, width, height), color, &clip, |px, py| {
            outer.contains(px, py) && !hole.as_ref().is_some_and(|hole| hole.contains(px, py))
        });
    }

    fn fill_rect(&mut self, x: i32, y: i32, w: u32, h: u32, color: Color, clip: Clip) {
        let clip = self.device_clip(clip);
        self.inner
            .fill_rect(self.at(x as i64), self.at(y as i64), self.len(w), self.len(h), color, clip);
    }

    fn fill_arc(&mut self, x: i32, y: i32, w: u32, h: u32, start_angle: i32, arc_angle: i32, color: Color, clip: Clip) {
        if w == 0 || h == 0 {
            return;
        }

        let clip = self.device_clip(clip);
        let (x, y, width, height) = (self.at(x as i64), self.at(y as i64), self.len(w), self.len(h));
        let ellipse = Ellipse::new(x, y, width, height);
        let (start, sweep) = (start_angle as f32, arc_angle as f32);
        self.fill_where((x, y, width, height), color, &clip, |px, py| {
            ellipse.contains(px, py) && point_in_sweep(px as f32, py as f32, ellipse.cx, ellipse.cy, start, sweep)
        });
    }

    fn fill_round_rect(&mut self, x: i32, y: i32, w: u32, h: u32, arc_width: u32, arc_height: u32, color: Color, clip: Clip) {
        if w == 0 || h == 0 {
            return;
        }
        if arc_width == 0 || arc_height == 0 {
            return self.fill_rect(x, y, w, h, color, clip);
        }

        let clip = self.device_clip(clip);
        let (x, y, width, height) = (self.at(x as i64), self.at(y as i64), self.len(w), self.len(h));
        let shape = RoundRect::new(x, y, width, height, self.len(arc_width), self.len(arc_height));
        self.fill_where((x, y, width, height), color, &clip, |px, py| shape.contains(px, py));
    }

    fn invert_rect(&mut self, x: i32, y: i32, w: u32, h: u32, clip: Clip) {
        let clip = self.device_clip(clip);
        self.inner
            .invert_rect(self.at(x as i64), self.at(y as i64), self.len(w), self.len(h), clip);
    }

    fn put_pixel(&mut self, x: i32, y: i32, color: Color, clip: Clip) {
        self.fill_rect(x, y, 1, 1, color, clip);
    }
}

#[cfg(test)]
mod tests {
    use alloc::{vec, vec::Vec};

    use super::{super::Rgb8Pixel, *};
    use crate::canvas::VecImageBuffer;

    const INK: Color = Color {
        a: 255,
        r: 0x20,
        g: 0x40,
        b: 0x60,
    };
    const TEXT: &str = "화질 시험 Aa 0123 가나다 두뇌 서바이벌 동물줄맞춤 gjpqy.,!?";
    const SIZES: [ScaledFontSize; 3] = [ScaledFontSize::Small, ScaledFontSize::Medium, ScaledFontSize::Large];

    fn font() -> Font {
        Font::try_from_static(include_bytes!("../../../assets/neodgm.ttf")).unwrap()
    }

    fn clip(width: u32, height: u32) -> Clip {
        Clip { x: 0, y: 0, width, height }
    }

    // A canvas of `width` × `height` units at `scale`, and the same canvas a pixel a unit.
    fn pair(width: u32, height: u32, scale: u32) -> (ScaledCanvas<VecImageBuffer<ArgbPixel>>, ImageBufferCanvas<VecImageBuffer<ArgbPixel>>) {
        (
            ScaledCanvas::new(VecImageBuffer::new(width * scale, height * scale), scale),
            ImageBufferCanvas::new(VecImageBuffer::new(width, height)),
        )
    }

    fn pixels(image: &dyn Image) -> Vec<u32> {
        image.colors().into_iter().map(ArgbPixel::from_color).collect()
    }

    // Every block of the scaled image is one colour: that colour for each block, row by row.
    fn blocks(image: &dyn Image, scale: u32) -> Vec<u32> {
        let (width, height) = (image.width() / scale, image.height() / scale);
        let mut out = Vec::new();
        for y in 0..height {
            for x in 0..width {
                let first = ArgbPixel::from_color(image.get_pixel((x * scale) as i32, (y * scale) as i32));
                for dy in 0..scale {
                    for dx in 0..scale {
                        let pixel = ArgbPixel::from_color(image.get_pixel((x * scale + dx) as i32, (y * scale + dy) as i32));
                        assert_eq!(pixel, first, "block ({x}, {y}) is not one colour");
                    }
                }
                out.push(first);
            }
        }
        out
    }

    // The table in `ScaledFont`'s doc, and what makes Medium fit a layout made for the unscaled font: its line
    // is the line a title is told (12) and its em box is no taller than that line.
    #[test]
    fn scaled_font_sizes_are_grid_multiples_that_fit_their_line() {
        let table = [
            (2, [(16, 8), (16, 12), (32, 16)]),
            (3, [(16, 6), (32, 12), (48, 16)]),
            (4, [(32, 8), (48, 12), (64, 16)]),
        ];
        for (scale, sizes) in table {
            for (size, (px, height)) in SIZES.into_iter().zip(sizes) {
                let font = ScaledFont::new(scale, size, false);
                assert_eq!((font.px(), font.height()), (px, height), "scale {scale} {size:?}");
                assert_eq!(font.px() % FONT_GRID, 0);
                assert!(font.px() <= font.height() as u32 * scale, "the em box is taller than its line");
            }
            assert_eq!(ScaledFont::new(scale, ScaledFontSize::Medium, false).height() as u32, LINE_HEIGHT);
        }
    }

    // At an em of a multiple of the grid no pixel of a glyph is partly covered, and it sits on whole pixels.
    // The unscaled size is the control: there the same characters do have partly covered pixels.
    #[test]
    fn glyphs_at_a_grid_multiple_have_no_partly_covered_pixel() {
        let font = font();
        for scale in 2..=4 {
            for size in SIZES {
                for bold in [false, true] {
                    let style = ScaledFont::new(scale, size, bold);
                    for c in TEXT.chars() {
                        let glyph = font.scaled_glyph(style.key(c));
                        assert!(glyph.coverage.iter().all(|&c| c == 0 || c == 255), "{c:?} at {style:?}");
                        assert_eq!(
                            (glyph.min.0.fract(), glyph.min.1.fract(), glyph.advance.fract()),
                            (0.0, 0.0, 0.0),
                            "{c:?}"
                        );
                        // inside its em box, top to bottom
                        let rows = glyph.coverage.len().checked_div(glyph.width).unwrap_or(0);
                        assert!(
                            glyph.min.1 >= 0.0 && glyph.min.1 as usize + rows <= style.px() as usize,
                            "{c:?} at {style:?}"
                        );
                    }
                }
            }
        }
        assert!(TEXT.chars().any(|c| font.glyph(c).coverage.iter().any(|&c| c != 0 && c != 255)));
    }

    // Bold is the plain glyph with every row smeared half a grid unit to the right: nothing lost, nothing above or below.
    #[test]
    fn bold_smears_each_row_to_the_right() {
        let font = font();
        for scale in 2..=4 {
            let (plain, bold) = (
                ScaledFont::new(scale, ScaledFontSize::Medium, false),
                ScaledFont::new(scale, ScaledFontSize::Medium, true),
            );
            let smear = bold.key('가').smear as usize;
            assert_eq!(smear, (plain.cells as usize).div_ceil(2));
            let (thin, thick) = (font.scaled_glyph(plain.key('가')), font.scaled_glyph(bold.key('가')));
            assert_eq!((thick.width, thick.advance, thick.min), (thin.width + smear, thin.advance, thin.min));
            for (thin, thick) in thin.coverage.chunks_exact(thin.width).zip(thick.coverage.chunks_exact(thick.width)) {
                for (x, &covered) in thick.iter().enumerate() {
                    let from = (x.saturating_sub(smear)..=x).filter_map(|x| thin.get(x)).any(|&c| c == 255);
                    assert_eq!(covered == 255, from);
                }
            }
        }
    }

    // What a title is told a string takes, times the scale, is what is drawn: each character starts a whole number
    // of units after the one before it, a string is as wide as its characters, and all of it is inside the box
    // (width × line height) the title was told — the layout a title computes from those two numbers holds.
    #[test]
    fn the_width_and_height_a_title_is_told_are_what_is_drawn() {
        let font = font();
        for scale in 2..=4u32 {
            for size in SIZES {
                for bold in [false, true] {
                    let style = ScaledFont::new(scale, size, bold);
                    assert_eq!(
                        style.string_width(&font, TEXT),
                        TEXT.chars().map(|c| style.char_width(&font, c)).sum::<i32>()
                    );
                    assert_eq!(style.char_width(&font, '\n'), 0);

                    let (x, y) = (3, 2);
                    let (width, height) = (style.string_width(&font, TEXT), style.height());
                    let mut canvas = ScaledCanvas::new(VecImageBuffer::<ArgbPixel>::new(700 * scale, 24 * scale), scale);
                    canvas.draw_text_styled(&font, TEXT, x, y, TextAlignment::Left, INK, clip(700, 24), style);
                    let image = canvas.image();
                    let smear = style.key('가').smear as i32;
                    let mut inked = 0;
                    for py in 0..image.height() as i32 {
                        for px in 0..image.width() as i32 {
                            if image.get_pixel(px, py).a == 0 {
                                continue;
                            }
                            inked += 1;
                            let s = scale as i32;
                            // bold reaches its smear past the last character's advance
                            assert!((x * s..(x + width) * s + smear).contains(&px), "{px} outside the width, {style:?}");
                            assert!((y * s..(y + height) * s).contains(&py), "{py} outside the line, {style:?}");
                            assert_eq!(ArgbPixel::from_color(image.get_pixel(px, py)), ArgbPixel::from_color(INK));
                        }
                    }
                    assert!(inked > 0);

                    // the second of two characters is the first, moved by exactly what the first advances
                    let advance = style.char_width(&font, '가') * scale as i32;
                    let mut twice = ScaledCanvas::new(VecImageBuffer::<ArgbPixel>::new(64 * scale, 24 * scale), scale);
                    twice.draw_text_styled(&font, "가가", 0, 0, TextAlignment::Left, INK, clip(64, 24), style);
                    let mut once = ScaledCanvas::new(VecImageBuffer::<ArgbPixel>::new(64 * scale, 24 * scale), scale);
                    once.draw_text_styled(&font, "가", 0, 0, TextAlignment::Left, INK, clip(64, 24), style);
                    let (twice, once) = (twice.image(), once.image());
                    for py in 0..once.height() as i32 {
                        for px in 0..once.width() as i32 - advance {
                            let expected = once.get_pixel(px, py).a != 0 || (px >= advance && once.get_pixel(px - advance, py).a != 0);
                            assert_eq!(twice.get_pixel(px, py).a != 0, expected, "({px}, {py}) at {style:?}");
                        }
                    }
                }
            }
        }
    }

    // Centre and right alignment move the line by the width the title is told, in units.
    #[test]
    fn alignment_uses_the_width_a_title_is_told() {
        let font = font();
        let style = ScaledFont::new(3, ScaledFontSize::Medium, false);
        let width = style.string_width(&font, "가나다");
        let draw = |x: i32, alignment: TextAlignment| {
            let mut canvas = ScaledCanvas::new(VecImageBuffer::<ArgbPixel>::new(300, 60), 3);
            canvas.draw_text_styled(&font, "가나다", x, 0, alignment, INK, clip(100, 20), style);
            pixels(canvas.image())
        };
        assert_eq!(draw(50 - width / 2, TextAlignment::Left), draw(50, TextAlignment::Center));
        assert_eq!(draw(90 - width, TextAlignment::Left), draw(90, TextAlignment::Right));
        // and `Canvas::draw_text` is Medium, plain
        let mut canvas = ScaledCanvas::new(VecImageBuffer::<ArgbPixel>::new(300, 60), 3);
        canvas.draw_text(&font, "가나다", 5, 0, TextAlignment::Left, INK, clip(100, 20));
        assert_eq!(pixels(canvas.image()), draw(5, TextAlignment::Left));
    }

    // Text is cut by the clip (given in units) and by the image, and neither a huge clip nor far-off text panics.
    #[test]
    fn text_respects_the_clip() {
        let font = font();
        let style = ScaledFont::new(2, ScaledFontSize::Large, true);
        let mut canvas = ScaledCanvas::new(VecImageBuffer::<ArgbPixel>::new(80, 40), 2);
        let cut = Clip {
            x: 4,
            y: 3,
            width: 9,
            height: 5,
        };
        canvas.draw_text_styled(&font, "가나다라", -3, -2, TextAlignment::Left, INK, cut, style);
        let image = canvas.image();
        let mut inked = 0;
        for py in 0..40 {
            for px in 0..80 {
                if image.get_pixel(px, py).a != 0 {
                    inked += 1;
                    assert!((8..26).contains(&px) && (6..16).contains(&py), "({px}, {py}) is outside the clip");
                }
            }
        }
        assert!(inked > 0);
        let everything = Clip {
            x: i32::MIN,
            y: i32::MIN,
            width: u32::MAX,
            height: u32::MAX,
        };
        for (x, y) in [(i32::MAX, i32::MAX), (i32::MIN, i32::MIN), (0, i32::MAX), (i32::MIN, 0)] {
            canvas.draw_text_styled(&font, "가나다라", x, y, TextAlignment::Right, INK, everything, style);
        }
        canvas.draw_text_styled(&font, "가", 0, 0, TextAlignment::Left, INK, everything, style);
    }

    // Shapes with edges along the axes land on whole blocks: block for block the picture an unscaled canvas draws.
    #[test]
    fn axis_aligned_shapes_fill_whole_blocks() {
        let red = Rgb8Pixel::to_color(0xcc2200);
        for scale in 2..=4 {
            let (mut scaled, mut plain) = pair(20, 16, scale);
            let cut = Clip {
                x: 2,
                y: 1,
                width: 15,
                height: 13,
            };
            for canvas in [&mut scaled as &mut dyn Canvas, &mut plain] {
                canvas.fill_rect(0, 0, 20, 16, INK, clip(20, 16));
                canvas.fill_rect(3, 2, 6, 5, red, cut);
                canvas.fill_rect(-4, 10, 9, 20, red, cut);
                canvas.draw_rect(10, 3, 7, 6, red, clip(20, 16));
                canvas.draw_rect(12, 5, 1, 9, red, cut);
                canvas.draw_rect(0, 0, 2, 2, red, clip(20, 16));
                canvas.draw_line(1, 14, 18, 14, red, clip(20, 16));
                canvas.draw_line(18, 1, 18, 12, red, cut);
                canvas.draw_line(9, 9, 9, 9, red, clip(20, 16));
                canvas.put_pixel(19, 0, red, clip(20, 16));
                canvas.invert_rect(5, 4, 8, 8, cut);
                canvas.copy_area(11, 9, 2, 1, 6, 6, clip(20, 16));
            }
            assert_eq!(blocks(scaled.image(), scale), pixels(plain.image()), "scale {scale}");
            assert_eq!(
                scaled.get_pixel(3, 2).map(ArgbPixel::from_color),
                plain.get_pixel(3, 2).map(ArgbPixel::from_color)
            );
            assert!(scaled.get_pixel(20, 0).is_none() && scaled.get_pixel(-1, 0).is_none() && scaled.get_pixel(0, 16).is_none());
        }
    }

    // A filled arc and a filled round rect are, pixel for pixel, what the unscaled canvas fills in the box
    // `scale` times the size — a row at a time here, a pixel at a time there.
    #[test]
    fn filled_curves_are_the_unscaled_fill_of_the_larger_box() {
        let boxes = [(2, 1, 17, 13), (0, 0, 1, 1), (-5, -3, 14, 30), (4, 4, 9, 2), (3, 3, 30, 30)];
        for scale in 2..=4u32 {
            let s = scale as i32;
            for (x, y, w, h) in boxes {
                for (start, sweep) in [(0, 360), (30, 300), (90, -200), (0, 0)] {
                    let cut = Clip {
                        x: 1,
                        y: 0,
                        width: 17,
                        height: 14,
                    };
                    let mut scaled = ScaledCanvas::new(VecImageBuffer::<ArgbPixel>::new(20 * scale, 16 * scale), scale);
                    let mut reference = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(20 * scale, 16 * scale));
                    scaled.fill_arc(x, y, w, h, start, sweep, INK, cut);
                    let device = scaled.device_clip(cut);
                    reference.fill_arc(x * s, y * s, w * scale, h * scale, start, sweep, INK, device);
                    assert_eq!(
                        pixels(scaled.image()),
                        pixels(reference.image()),
                        "arc {x},{y} {w}x{h} {start}+{sweep} at {scale}"
                    );
                }
                for (arc_w, arc_h) in [(6, 6), (40, 3), (1, 1), (0, 5)] {
                    let mut scaled = ScaledCanvas::new(VecImageBuffer::<ArgbPixel>::new(20 * scale, 16 * scale), scale);
                    let mut reference = ImageBufferCanvas::new(VecImageBuffer::<ArgbPixel>::new(20 * scale, 16 * scale));
                    scaled.fill_round_rect(x, y, w, h, arc_w, arc_h, INK, clip(20, 16));
                    reference.fill_round_rect(
                        x * s,
                        y * s,
                        w * scale,
                        h * scale,
                        arc_w * scale,
                        arc_h * scale,
                        INK,
                        clip(20 * scale, 16 * scale),
                    );
                    assert_eq!(
                        pixels(scaled.image()),
                        pixels(reference.image()),
                        "round {x},{y} {w}x{h} {arc_w}/{arc_h} at {scale}"
                    );
                }
            }
        }
    }

    // An outline is the fill of its box less the fill of the box a unit inside: a unit thick where it crosses the
    // axes, and never outside what the fill of the same box covers.
    #[test]
    fn outlines_are_a_unit_thick_rings() {
        for scale in 2..=4u32 {
            let s = scale as i32;
            for round in [false, true] {
                let mut outline = ScaledCanvas::new(VecImageBuffer::<ArgbPixel>::new(40 * scale, 30 * scale), scale);
                let mut fill = ScaledCanvas::new(VecImageBuffer::<ArgbPixel>::new(40 * scale, 30 * scale), scale);
                let mut hole = ScaledCanvas::new(VecImageBuffer::<ArgbPixel>::new(40 * scale, 30 * scale), scale);
                if round {
                    outline.draw_round_rect(4, 3, 31, 21, 12, 10, INK, clip(40, 30));
                    fill.fill_round_rect(4, 3, 31, 21, 12, 10, INK, clip(40, 30));
                    hole.fill_round_rect(5, 4, 29, 19, 10, 8, INK, clip(40, 30));
                } else {
                    outline.draw_arc(4, 3, 31, 21, 0, 360, INK, clip(40, 30));
                    fill.fill_arc(4, 3, 31, 21, 0, 360, INK, clip(40, 30));
                    hole.fill_arc(5, 4, 29, 19, 0, 360, INK, clip(40, 30));
                }
                let (outline, fill, hole) = (pixels(outline.image()), pixels(fill.image()), pixels(hole.image()));
                for ((ring, fill), hole) in outline.iter().zip(&fill).zip(&hole) {
                    assert_eq!(*ring != 0, *fill != 0 && *hole == 0, "round {round} at {scale}");
                }
                // along a row through the middle: `scale` pixels of ring at the left edge, then the hole
                let row = &outline[(3 + 10) * s as usize * (40 * scale) as usize..];
                let inked = row.iter().skip_while(|&&pixel| pixel == 0).take_while(|&&pixel| pixel != 0).count();
                assert_eq!(inked, scale as usize, "round {round} at {scale}");
            }
            // no arc: the outline of a rect
            let (mut scaled, mut plain) = pair(40, 30, scale);
            scaled.draw_round_rect(4, 3, 31, 21, 0, 9, INK, clip(40, 30));
            plain.draw_rect(4, 3, 31, 21, INK, clip(40, 30));
            assert_eq!(blocks(scaled.image(), scale), pixels(plain.image()));
        }
    }

    // A slanted line is `scale` pixels thick and steps a pixel at a time, not a block at a time: it covers both end
    // blocks whole and every row between holds ink.
    #[test]
    fn a_slanted_line_steps_by_pixels() {
        for scale in 2..=4u32 {
            let s = scale as i32;
            for ((x1, y1), (x2, y2)) in [((2, 3), (30, 11)), ((30, 11), (2, 3)), ((5, 2), (9, 28)), ((9, 28), (5, 2))] {
                let mut canvas = ScaledCanvas::new(VecImageBuffer::<ArgbPixel>::new(40 * scale, 30 * scale), scale);
                canvas.draw_line(x1, y1, x2, y2, INK, clip(40, 30));
                let image = canvas.image();
                let inked = |px: i32, py: i32| image.get_pixel(px, py).a != 0;
                let steep = (y2 - y1).abs() > (x2 - x1).abs();
                let (along, across) = if steep {
                    (y1.min(y2) * s..(y1.max(y2) + 1) * s, 40 * s)
                } else {
                    (x1.min(x2) * s..(x1.max(x2) + 1) * s, 30 * s)
                };
                for at in along.clone() {
                    let thick = (0..across)
                        .filter(|&other| if steep { inked(other, at) } else { inked(at, other) })
                        .count();
                    assert_eq!(thick, scale as usize, "at {at}, scale {scale}");
                }
                let total = (0..30 * s)
                    .flat_map(|py| (0..40 * s).map(move |px| (px, py)))
                    .filter(|&(px, py)| inked(px, py))
                    .count();
                assert_eq!(total, along.len() * scale as usize);
            }
        }
    }

    // Drawn twice in xor mode, every primitive leaves the image as it was: no pixel is touched twice by one call.
    #[test]
    fn xor_mode_draws_each_pixel_once() {
        let font = font();
        let source = VecImageBuffer::<ArgbPixel>::from_raw(2, 2, vec![0xff112233, 0x80445566, 0x00000000, 0xff778899]);
        for scale in 2..=4u32 {
            let mut canvas = ScaledCanvas::new(VecImageBuffer::<ArgbPixel>::new(40 * scale, 30 * scale), scale);
            canvas.fill_rect(0, 0, 40, 30, Rgb8Pixel::to_color(0x123456), clip(40, 30));
            let before = pixels(canvas.image());
            canvas.set_xor_mode(true);
            for _ in 0..2 {
                canvas.fill_rect(1, 1, 5, 5, INK, clip(40, 30));
                canvas.draw_rect(2, 8, 9, 7, INK, clip(40, 30));
                canvas.draw_line(3, 3, 30, 20, INK, clip(40, 30));
                canvas.draw_line(30, 3, 31, 28, INK, clip(40, 30));
                canvas.fill_arc(10, 2, 15, 11, 20, 250, INK, clip(40, 30));
                canvas.draw_arc(10, 2, 15, 11, 0, 360, INK, clip(40, 30));
                canvas.fill_round_rect(20, 14, 16, 12, 6, 6, INK, clip(40, 30));
                canvas.draw_round_rect(20, 14, 16, 12, 6, 6, INK, clip(40, 30));
                canvas.put_pixel(39, 29, INK, clip(40, 30));
                canvas.draw(5, 20, 2, 2, &source, 0, 0, clip(40, 30));
                canvas.draw_text(&font, "가A", 12, 16, TextAlignment::Left, INK, clip(40, 30));
            }
            assert_eq!(pixels(canvas.image()), before, "scale {scale}");
        }
    }

    // An image of a pixel a unit is magnified block by block — blended, clipped and cut to the source as the
    // unscaled canvas does it; an image of `scale` pixels a unit goes across pixel for pixel.
    #[test]
    fn images_are_magnified_or_copied() {
        let source = VecImageBuffer::<ArgbPixel>::from_raw(3, 2, vec![0xff112233, 0x80445566, 0x00aabbcc, 0xff778899, 0x40ffffff, 0xff000000]);
        for scale in 2..=4u32 {
            let (mut scaled, mut plain) = pair(12, 9, scale);
            let cut = Clip {
                x: 1,
                y: 1,
                width: 9,
                height: 7,
            };
            for canvas in [&mut scaled as &mut dyn Canvas, &mut plain] {
                canvas.fill_rect(0, 0, 12, 9, Rgb8Pixel::to_color(0x336699), clip(12, 9));
                canvas.draw(2, 2, 3, 2, &source, 0, 0, clip(12, 9));
                canvas.draw(6, 1, 2, 2, &source, 1, 0, clip(12, 9));
                canvas.draw(-1, 5, 3, 2, &source, 0, 0, cut);
                canvas.draw(9, 6, 9, 9, &source, -1, -1, cut);
                canvas.draw(0, 0, 0, 5, &source, 0, 0, clip(12, 9));
            }
            assert_eq!(blocks(scaled.image(), scale), pixels(plain.image()), "scale {scale}");

            // a source with `scale` pixels a unit: a checker of single pixels arrives as single pixels
            let fine: Vec<u32> = (0..4 * scale * 2 * scale)
                .map(|i| {
                    if (i % (4 * scale) + i / (4 * scale)) % 2 == 0 {
                        0xffff0000
                    } else {
                        0xff0000ff
                    }
                })
                .collect();
            let fine = ScaledImage::new(VecImageBuffer::<ArgbPixel>::from_raw(4 * scale, 2 * scale, fine), scale);
            assert_eq!((fine.width(), fine.height(), fine.bytes_per_pixel()), (4, 2, 4));
            let mut canvas = ScaledCanvas::new(VecImageBuffer::<ArgbPixel>::new(12 * scale, 9 * scale), scale);
            canvas.draw(3, 4, 2, 1, &fine, 1, 1, clip(12, 9));
            let image = canvas.image();
            let (_, backing) = fine.scaled().unwrap();
            for py in 0..9 * scale as i32 {
                for px in 0..12 * scale as i32 {
                    let (sx, sy) = (px - 3 * scale as i32, py - 4 * scale as i32);
                    let inside = (0..2 * scale as i32).contains(&sx) && (0..scale as i32).contains(&sy);
                    let expected = if inside {
                        ArgbPixel::from_color(backing.get_pixel(sx + scale as i32, sy + scale as i32))
                    } else {
                        0
                    };
                    assert_eq!(ArgbPixel::from_color(image.get_pixel(px, py)), expected, "({px}, {py}) at {scale}");
                }
            }
        }
    }

    // A scaled image reads in units: its size, the mean of each block (colour weighted by alpha), bytes of that size.
    #[test]
    fn a_scaled_image_reads_in_units() {
        for scale in 2..=4u32 {
            // unit (0, 0) one colour, (1, 0) transparent, (2, 0) one opaque stroke a pixel wide down its left edge,
            // (0, 1) half opaque white over nothing
            let mut raw = vec![0u32; (3 * scale * 2 * scale) as usize];
            let mut put = |x: u32, y: u32, pixel: u32| raw[(y * 3 * scale + x) as usize] = pixel;
            for y in 0..scale {
                for x in 0..scale {
                    put(x, y, 0xff336699);
                    if (x + y) % 2 == 0 {
                        put(x, scale + y, 0xffffffff);
                    }
                }
                put(2 * scale, y, 0xff000000);
            }
            let image = ScaledImage::new(VecImageBuffer::<ArgbPixel>::from_raw(3 * scale, 2 * scale, raw), scale);
            assert_eq!((image.width(), image.height(), image.bytes_per_pixel()), (3, 2, 4));
            let read = pixels(&image);
            assert_eq!(read[0], 0xff336699);
            assert_eq!(read[1], 0);
            // the stroke shows in its unit: 1/scale of it covered, black
            let stroke = (255 * scale + scale * scale / 2) / (scale * scale);
            assert_eq!(read[2], stroke << 24);
            // white keeps its colour, at the share of the block it covers
            let whites = (scale * scale).div_ceil(2);
            assert_eq!(read[3], ((255 * whites + scale * scale / 2) / (scale * scale)) << 24 | 0xffffff);
            assert_eq!(&*image.raw(), bytemuck::cast_slice::<u32, u8>(&read));
            let (inner_scale, backing) = image.scaled().unwrap();
            assert_eq!((inner_scale, backing.width(), backing.height()), (scale, 3 * scale, 2 * scale));
        }
        assert!(VecImageBuffer::<ArgbPixel>::new(1, 1).scaled().is_none());
    }

    // A guest passes any i32: nothing here may overflow, index off the image or walk a far-off shape pixel by pixel.
    #[test]
    fn extreme_coordinates_are_safe() {
        let source = VecImageBuffer::<ArgbPixel>::new(2, 2);
        let everything = Clip {
            x: i32::MIN,
            y: i32::MIN,
            width: u32::MAX,
            height: u32::MAX,
        };
        for scale in 2..=4u32 {
            let mut canvas = ScaledCanvas::new(VecImageBuffer::<ArgbPixel>::new(8 * scale, 8 * scale), scale);
            for (x, y) in [(i32::MIN, i32::MIN), (i32::MAX, i32::MAX), (i32::MIN, i32::MAX), (-1, -1), (7, 7)] {
                for (w, h) in [(u32::MAX, u32::MAX), (0, 9), (3, u32::MAX), (1, 1)] {
                    canvas.fill_rect(x, y, w, h, INK, everything);
                    canvas.draw_rect(x, y, w, h, INK, everything);
                    canvas.fill_arc(x, y, w, h, 0, 360, INK, everything);
                    canvas.draw_arc(x, y, w, h, 45, -720, INK, everything);
                    canvas.fill_round_rect(x, y, w, h, u32::MAX, 3, INK, everything);
                    canvas.draw_round_rect(x, y, w, h, 5, u32::MAX, INK, everything);
                    canvas.invert_rect(x, y, w, h, everything);
                    canvas.copy_area(x, y, y, x, w, h, everything);
                    canvas.draw(x, y, w, h, &source, y, x, everything);
                }
                canvas.draw_line(x, y, y, x, INK, everything);
                canvas.draw_line(x, y, 3, 3, INK, everything);
                canvas.put_pixel(x, y, INK, everything);
                let _ = canvas.get_pixel(x, y);
            }
        }
    }
}
