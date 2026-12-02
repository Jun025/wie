//! How many host frames a key takes to show, on the committed key-driven fixture — the guard on
//! a repaint the key's own handler asks for going on at once (`EventQueue::dispatch_event`).
//!
//! The host is `test_utils::FrameHost`: 60Hz on a clock that only the test moves, so the count is
//! the same on a loaded CI leg and an idle one, and it runs both as a host that ticks once a frame
//! and as the shell does (host wakes, margin 3). What counts is the first composed frame that shows
//! something new — the key's bar — not the first paint: a clet's handler also
//! flushes the picture it already had, and a KTF clet's goes out in two pixel formats.
//!
//! Before that hand-on every key read `(2, 17)`: the tick that took the key ran the handler, the
//! repaint it asked for went on at that tick's end, and the paint landed in the next frame
//! (docs/report/0633). Take the `flush_redraw` out of `dispatch_event` and this reads 2 again.

use test_utils::FrameHost;
use wie_backend::{Options, extract_zip};
use wie_ktf::KtfEmulator;
use wie_util::Result;

#[test]
fn a_key_shows_in_the_frame_whose_tick_takes_it() -> Result<()> {
    for margin in [None, Some(3)] {
        let (platform, mut host) = FrameHost::new(margin);
        let archive = extract_zip(include_bytes!("../../test_data/keydraw_ktf.zip"))?;
        let options = Options {
            enable_gdbserver: false,
            aot: None,
            profile: None,
        };
        let mut emulator = KtfEmulator::from_archive(platform, archive, options)?;
        let took = host.digits_to_paint(&mut emulator)?;
        assert!(
            took.iter().all(|&(frames, ms)| frames == 1 && ms <= 2),
            "host wake margin {margin:?}: (host frames, ms) from each key to the frame that shows it — {took:?}"
        );
    }
    Ok(())
}
