use alloc::sync::Arc;
use core::cell::{Cell, RefCell};
use core::sync::atomic::{AtomicBool, AtomicU32, Ordering};

use wasm_bindgen::Clamped;
use web_sys::{CanvasRenderingContext2d, HtmlCanvasElement, ImageData};

use wie_backend::{
    Screen,
    canvas::{Color, Image},
};
use wie_util::Result;

/// Shared "the core wants the display updated" signal. The core calls
/// [`Screen::request_redraw`] only after it has finished composing a frame; the
/// host ([`crate::WieEmulator::tick`]) consumes the flag and delivers exactly
/// one `Event::Redraw`. Driving repaints off this flag — instead of forcing one
/// every animation frame — means we only ever blit COMPLETE frames, which fixes
/// the flicker some titles showed (a forced mid-compose blit could expose a
/// cleared-but-not-yet-drawn framebuffer).
pub type RedrawFlag = Arc<AtomicBool>;

/// Frames presented so far, shared with [`crate::WieEmulator::frames_painted`].
pub type FrameCount = Arc<AtomicU32>;

/// Browser screen backed by a 2D `<canvas>` context.
///
/// Double-buffered: the core's RGBA framebuffer is written with `putImageData`
/// onto an OFFSCREEN back-buffer canvas, then composited onto the visible canvas
/// with a single `drawImage`. Writing `putImageData` straight to the on-screen
/// canvas could let the compositor present a half-updated surface when the page
/// is otherwise idle (the reported "flickers only while NOT scrolling" symptom);
/// `drawImage` from the back buffer is one atomic composited blit, so the
/// visible canvas only ever shows complete frames. Scaling is CSS-only
/// (`image-rendering: pixelated`).
pub struct WebScreen {
    ctx: CanvasRenderingContext2d,
    back_canvas: HtmlCanvasElement,
    back_ctx: CanvasRenderingContext2d,
    // Cells, not plain fields: `Screen::resize` takes `&self`, and the guest
    // picks the display size (KTF reads it out of the ADF). Single-threaded
    // browser, so no lock is needed.
    width: Cell<u32>,
    height: Cell<u32>,
    redraw: RedrawFlag,
    frames: FrameCount,
    // The frame as the canvas takes it (RGBA), kept between paints: `paint` used to allocate it anew and
    // fill it from a second fresh buffer, `Image::colors()` — two to four screen-sized allocations and as many
    // passes a frame (docs/report/0626).
    rgba: RefCell<Vec<u8>>,
}

// wasm32 in the browser is single-threaded; the JS handle is never sent across
// threads. This mirrors the existing `wie_cli` audio-sink precedent.
unsafe impl Send for WebScreen {}
unsafe impl Sync for WebScreen {}

impl WebScreen {
    pub fn new(
        ctx: CanvasRenderingContext2d,
        back_canvas: HtmlCanvasElement,
        back_ctx: CanvasRenderingContext2d,
        width: u32,
        height: u32,
        redraw: RedrawFlag,
        frames: FrameCount,
    ) -> Self {
        Self {
            ctx,
            back_canvas,
            back_ctx,
            width: Cell::new(width),
            height: Cell::new(height),
            redraw,
            frames,
            rgba: RefCell::default(),
        }
    }
}

impl Screen for WebScreen {
    fn resize(&self, width: u32, height: u32) -> Result<()> {
        // Both surfaces must move together: `paint` sizes its ImageData from the
        // guest frame and then blits the back buffer, so a back canvas left at
        // the old size would clip or drop the frame. CSS scaling of the visible
        // canvas is unaffected (attribute size ≠ layout size).
        if let Some(front) = self.ctx.canvas() {
            front.set_width(width);
            front.set_height(height);
        }
        self.back_canvas.set_width(width);
        self.back_canvas.set_height(height);
        self.width.set(width);
        self.height.set(height);
        self.request_redraw()
    }

    fn request_redraw(&self) -> Result<()> {
        // Signal the host loop; it will deliver one Event::Redraw on the next tick.
        self.redraw.store(true, Ordering::Release);
        Ok(())
    }

    fn paint(&self, image: &dyn Image) {
        let (width, height) = (image.width(), image.height());
        if width == 0 || height == 0 {
            return;
        }

        let mut rgba = self.rgba.borrow_mut();
        rgba.resize(width as usize * height as usize * 4, 0);
        let mut row = vec![Color { a: 0, r: 0, g: 0, b: 0 }; width as usize];
        for (y, out) in rgba.chunks_exact_mut(width as usize * 4).enumerate() {
            image.get_pixels(0, y as i32, &mut row);
            for (pixel, color) in out.as_chunks_mut::<4>().0.iter_mut().zip(&row) {
                // Force opaque alpha: the core treats the framebuffer as XRGB
                // (see wie_cli's softbuffer path). A literal 0 alpha would make the
                // canvas pixel transparent and the screen would render blank.
                pixel.copy_from_slice(&[color.r, color.g, color.b, 0xff]);
            }
        }

        let image_data = match ImageData::new_with_u8_clamped_array_and_sh(Clamped(&rgba[..]), width, height) {
            Ok(data) => data,
            Err(_) => return,
        };
        // 1) write the finished frame to the offscreen back buffer …
        if self.back_ctx.put_image_data(&image_data, 0.0, 0.0).is_err() {
            return;
        }
        // 2) … then present it in one atomic composited blit.
        let _ = self.ctx.draw_image_with_html_canvas_element(&self.back_canvas, 0.0, 0.0);
        self.frames.fetch_add(1, Ordering::Relaxed);
    }

    fn width(&self) -> u32 {
        self.width.get()
    }

    fn height(&self) -> u32 {
        self.height.get()
    }
}
