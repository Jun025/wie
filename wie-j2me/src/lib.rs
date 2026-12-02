//! The J2ME (plain MIDP) loader: a jar, or a jad and its jar, on `wie-midp`.
//!
//! # Render scale — `Otterpebble-Render-Scale: 2 | 3 | 4`
//!
//! A descriptor line of ours alone (`emulator::RENDER_SCALE_KEY`), for the games we write. A jar without it —
//! every jar that was ever shipped — is drawn exactly as before; the pinned frames in `emulator::tests` are
//! that promise. With it:
//!
//! - the title is told the screen the host gave (240×320) and draws in those units; the host screen is resized
//!   to `scale` times that (`Screen::resize`, as a KTF `DisplaySize` does) and `System::render_scale` is set;
//! - what the title draws on — the screen and every `Image.createImage(w, h)` — holds `scale`² pixels a unit,
//!   and shapes, lines and triangles are rasterized on those pixels (`wie_backend::canvas::ScaledCanvas`);
//! - text is drawn at an em of whole pixels a grid unit of the host font, so no pixel is partly covered, and
//!   `Font` answers for that size in the title's units: the sizes, line heights and advances are the table on
//!   `wie_backend::canvas::ScaledFont` (Medium keeps the line height 12; `SIZE_LARGE` and `STYLE_BOLD` are
//!   honoured here and nowhere else);
//! - `Image.createImage("/a.png")` takes `/a@<scale>x.png` when the jar has it (a whole number of units each
//!   way); any other image has a pixel a unit and is magnified, nearest neighbour, when drawn;
//! - `Image.getRGB` answers in units — the mean of each block.
//!
//! Limits: no anti-aliasing; the high-level screens (Form, Alert, List) still break lines by the unscaled
//! widths, so their text sits loose; text drawn onto an image of a pixel a unit (`createRGBImage`, a decoded
//! file) is drawn the unscaled way; `from_jad_jar` reads the line from the jad, not from the jar's manifest;
//! the SKT, KTF and LGT loaders never read it.

#![no_std]
extern crate alloc;

mod emulator;

pub use emulator::J2MEEmulator;
