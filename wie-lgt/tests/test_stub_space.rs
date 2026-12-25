//! Does the committed LGT fixture use up SVC stubs as it repaints?
//!
//! It did: `wie_validate --inject` with 1,500 confirm keys a tenth of a second apart ended in
//! "SVC stub space exhausted" 20 seconds in, on the interpreter and under AOT alike, with all
//! 4,096 stubs bound (docs/report/0733). The SDK `keydraw_lgt.zip` is built with resolves a WIPI C
//! import before every call, and the resolver minted a stub per answer — nine to a repaint here.
//!
//! This is that run cut short: the count is read after three equal batches of keys instead of
//! being run into the wall. `FrameHost` moves the clock, so it is the same count on any CI leg.
//!
//! ★One test in this file on purpose: `svc_stub_high_water` is the most any core in the process
//! has bound, and a test binary is one process. A second emulator here would be read into this one's count.

use test_utils::FrameHost;
use wie_backend::{Emulator, Event, KeyCode, Options, extract_zip};
use wie_core_arm::{SVC_STUB_CAPACITY, svc_stub_high_water};
use wie_lgt::LgtEmulator;
use wie_util::Result;

/// Keys a batch. Each is two repaints (down and up); before the fix a batch bound 720 more stubs:
/// `[(80, 1813), (80, 2533), (80, 3253)]`.
const KEYS: usize = 40;

#[test]
fn repainting_does_not_use_up_svc_stubs() -> Result<()> {
    let (platform, mut host) = FrameHost::new(None);
    let archive = extract_zip(include_bytes!("../../test_data/keydraw_lgt.zip"))?;
    let options = Options {
        enable_gdbserver: false,
        aot: None,
        profile: None,
    };
    let mut emulator = LgtEmulator::from_archive(platform, archive, options)?;
    // Boot, and the first paint: every import the fixture uses has been resolved once by now.
    host.key_to_paint(&mut emulator, KeyCode::NUM0, 100_000)?
        .expect("the fixture never painted");

    let mut batches = Vec::new();
    for _ in 0..3 {
        let painted = host.paints();
        for key in [KeyCode::NUM1, KeyCode::NUM2].into_iter().cycle().take(KEYS) {
            emulator.handle_event(Event::Keydown(key));
            host.frame(&mut emulator)?;
            emulator.handle_event(Event::Keyup(key));
            host.frame(&mut emulator)?;
        }
        batches.push((host.paints() - painted, svc_stub_high_water()));
    }

    // Not vacuous: each batch repainted at least once a key.
    assert!(
        batches.iter().all(|&(paints, _)| paints >= KEYS),
        "(paints, stubs bound) a batch — {batches:?}"
    );
    let (_, bound) = batches[0];
    assert!(
        batches.iter().all(|&(_, stubs)| stubs == bound) && bound < SVC_STUB_CAPACITY,
        "stubs bound must not grow with repaints — (paints, stubs bound) a batch: {batches:?}"
    );
    Ok(())
}
