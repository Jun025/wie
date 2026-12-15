//! Boots a guest written for an LG handset — `test_data/mmpp_j2me.zip`, built by
//! `scripts/make-mmpp-fixture.mjs` — inside `cargo test --all`.
//!
//! Why this exists: a player's report (2026-12-15, `docs/report/0698`). The title they uploaded ended
//! on its first tick in `NoClassDefFoundError: mmpp/media/BackLight` — a bare J2ME jar that reaches for
//! the handset's own classes at `startApp`, and that goes on to cast the `Graphics` its `paint` is
//! handed to `mmpp.microedition.lcdui.GraphicsX`. Two things have to hold for such a title to start,
//! and each has its own way of going red here:
//!   • the `mmpp.*` classes resolve — else `startApp` throws and `tick` returns the error;
//!   • the `Graphics` this host hands `paint` IS a `GraphicsX` (`Graphics.handsetClass`, set by
//!     `J2MEEmulator`) — else the cast throws and the marker `paint` prints at its end never appears.
//!
//! The assertion is the marker, not a paint count: the marker is printed after the cast and the two
//! `setAlpha` calls, so it says `paint` ran to its end. What the blend looks like is the unit tests'
//! question (`wie-midp-vendor`, `graphics_x.rs`) — `TestScreen` keeps no framebuffer.

use std::sync::{Arc, Mutex, atomic::Ordering};

use test_utils::{TestPlatform, TestPlatformEvent};
use wie_backend::{Emulator, Event, extract_zip};
use wie_j2me::J2MEEmulator;
use wie_util::Result;

#[test]
pub fn an_lg_handset_title_starts_and_paints_through_graphics_x() -> Result<()> {
    let stdout = Arc::new(Mutex::new(Vec::<u8>::new()));
    let sink = stdout.clone();
    let platform = TestPlatform::with_event_handler(move |event| {
        if let TestPlatformEvent::Stdout(buf) = event {
            sink.lock().unwrap().extend_from_slice(&buf);
        }
    });
    let paints = platform.paint_counter();
    let redraw = platform.redraw_flag();

    let archive = extract_zip(include_bytes!("../../test_data/mmpp_j2me.zip"))?;
    let jar = archive
        .get("mmpp_j2me.jar")
        .expect("test_data/mmpp_j2me.zip must hold mmpp_j2me.jar — regenerate it with scripts/make-mmpp-fixture.mjs")
        .clone();

    let mut emulator = J2MEEmulator::from_jar(Box::new(platform), "mmpp_j2me.jar", jar)?;

    // Same loop as test_boot.rs: the redraw reply is what makes the core compose a frame.
    let mut ticks = 0;
    while paints.load(Ordering::SeqCst) == 0 && ticks < 10_000 {
        emulator.tick()?;
        if redraw.swap(false, Ordering::SeqCst) {
            emulator.handle_event(Event::Redraw);
        }
        ticks += 1;
    }

    let out = String::from_utf8_lossy(&stdout.lock().unwrap().clone()).into_owned();
    assert!(
        out.contains("mmpp:painted"),
        "the guest's paint did not reach its end in {ticks} ticks ({} frames composed) — the Graphics it was handed \
         is not a GraphicsX, or a call on it failed; guest stdout was {out:?}",
        paints.load(Ordering::SeqCst)
    );

    Ok(())
}
