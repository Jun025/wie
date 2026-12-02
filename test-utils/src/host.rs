//! A 60Hz host on a `TestClock`, for measuring how many host frames something takes: every frame
//! starts on the frame grid whatever the machine's load, so a count of frames is the same count
//! on any CI leg. It ticks and hands the redraw back as `wie_featurephone`'s `advance` does, with
//! or without host wakes (`Platform::wake_margin_ms` — the shell runs with 3).

use alloc::{boxed::Box, sync::Arc, vec::Vec};
use core::sync::atomic::{AtomicBool, AtomicU64, AtomicUsize, Ordering};

use wie_backend::{Emulator, Event, KeyCode};
use wie_util::Result;

use crate::platform::{TestClock, TestPlatform};

// 60Hz in whole ms of the test clock.
pub const FRAME_MS: u64 = 17;
// A browser's timer fires no sooner than this.
const HOST_TIMER_FLOOR_MS: u64 = 1;

pub struct FrameHost {
    clock: TestClock,
    paints: Arc<AtomicUsize>,
    // How many composed frames differed from the one before them, and when the last of those was.
    pictures: Arc<AtomicU64>,
    picture_at: Arc<AtomicU64>,
    redraw: Arc<AtomicBool>,
    in_wake_tick: Arc<AtomicBool>,
    margin: Option<u64>,
    // The last tick ended on a wake this host is to come back for: its frame is not over.
    resumes: bool,
}

impl FrameHost {
    /// The platform to boot the emulator on, and its host. `margin`: `Platform::wake_margin_ms`.
    pub fn new(margin: Option<u64>) -> (Box<TestPlatform>, Self) {
        // 10µs a clock read: an idle tick ends well inside its millisecond, a wait inside a tick
        // still costs reads.
        let clock = TestClock::stepping_micros(10);
        let (pictures, picture_at) = (Arc::new(AtomicU64::new(0)), Arc::new(AtomicU64::new(0)));
        let (paint_clock, paint_pictures, paint_at) = (clock.clone(), pictures.clone(), picture_at.clone());
        let last = AtomicU64::new(0);
        let platform = TestPlatform::with_clock(clock.clone()).on_paint(move |image| {
            // FNV-1a of the colours: a frame composed again with nothing new on it is not the key's.
            // Not of `raw()` — a KTF clet's picture goes out twice, once in each of two pixel formats.
            let picture = image.colors().iter().fold(0xcbf2_9ce4_8422_2325u64, |hash, color| {
                let rgb = (color.r as u64) << 16 | (color.g as u64) << 8 | color.b as u64;
                (hash ^ rgb).wrapping_mul(0x100_0000_01b3)
            });
            if last.swap(picture, Ordering::SeqCst) != picture {
                paint_pictures.fetch_add(1, Ordering::SeqCst);
                paint_at.store(paint_clock.peek(), Ordering::SeqCst);
            }
        });
        let platform = margin.into_iter().fold(platform, TestPlatform::with_wake_margin);
        let host = Self {
            clock,
            paints: platform.paint_counter(),
            pictures,
            picture_at,
            redraw: platform.redraw_flag(),
            in_wake_tick: platform.wake_tick_flag(),
            margin,
            resumes: false,
        };
        (Box::new(platform), host)
    }

    pub fn paints(&self) -> usize {
        self.paints.load(Ordering::SeqCst)
    }

    pub fn now(&self) -> u64 {
        self.clock.peek()
    }

    fn hand_on_redraw(&self, emulator: &mut dyn Emulator) {
        if self.redraw.swap(false, Ordering::SeqCst) {
            emulator.handle_event(Event::Redraw);
        }
    }

    /// One host frame: its tick, the wake ticks this host comes back with inside it, and the
    /// redraw handed back where `advance` hands it. Leaves the clock at the next frame's start.
    pub fn frame(&mut self, emulator: &mut dyn Emulator) -> Result<()> {
        let next_frame = self.clock.peek() + FRAME_MS;
        if self.resumes {
            self.hand_on_redraw(emulator);
        }
        emulator.tick()?;
        loop {
            let wake = emulator.take_pacing().wake();
            self.resumes = wake.is_some();
            let Some((due, margin)) = wake.zip(self.margin) else {
                self.hand_on_redraw(emulator);
                break;
            };
            let now = self.clock.peek();
            let fire = due.raw().saturating_sub(margin).max(now + HOST_TIMER_FLOOR_MS);
            if fire >= next_frame {
                break;
            }
            self.clock.set(fire);
            self.in_wake_tick.store(true, Ordering::SeqCst);
            let result = emulator.tick();
            self.in_wake_tick.store(false, Ordering::SeqCst);
            result?;
        }
        self.clock.set(next_frame.max(self.clock.peek()));
        Ok(())
    }

    /// Frames until `quiet` of them in a row composed nothing; `None` if `limit` frames did not get there.
    pub fn settle(&mut self, emulator: &mut dyn Emulator, quiet: u64, limit: u64) -> Result<Option<u64>> {
        let (mut last, mut still) = (self.paints(), 0);
        for frame in 0..limit {
            self.frame(emulator)?;
            still = if self.paints() == last { still + 1 } else { 0 };
            last = self.paints();
            if still >= quiet {
                return Ok(Some(frame + 1));
            }
        }
        Ok(None)
    }

    /// `key` goes down at the start of a host frame: how many frames until a composed frame shows
    /// something new (1 = the frame whose tick took the key), and the ms from the key to that
    /// paint. `None` if none did in `limit` frames. The key is released afterwards.
    pub fn key_to_paint(&mut self, emulator: &mut dyn Emulator, key: KeyCode, limit: u64) -> Result<Option<(u64, u64)>> {
        let (before, at) = (self.pictures.load(Ordering::SeqCst), self.now());
        emulator.handle_event(Event::Keydown(key));
        let mut took = None;
        for frame in 1..=limit {
            self.frame(emulator)?;
            if self.pictures.load(Ordering::SeqCst) != before {
                took = Some((frame, self.picture_at.load(Ordering::SeqCst) - at));
                break;
            }
        }
        emulator.handle_event(Event::Keyup(key));
        Ok(took)
    }

    /// `key_to_paint` for each of 1 to 6 in turn, on a key-driven fixture (`keydraw_*`, `draw_j2me`:
    /// a bar as wide as the key's code). 0 goes down before the first tick and is not in the result:
    /// the guest's first paint answers it, so boot needs no guess. Ascending digits, because the
    /// J2ME fixture never erases — a narrower bar would be a paint that shows nothing new.
    pub fn digits_to_paint(&mut self, emulator: &mut dyn Emulator) -> Result<Vec<(u64, u64)>> {
        const DIGITS: [KeyCode; 6] = [KeyCode::NUM1, KeyCode::NUM2, KeyCode::NUM3, KeyCode::NUM4, KeyCode::NUM5, KeyCode::NUM6];
        self.key_to_paint(emulator, KeyCode::NUM0, 100_000)?.expect("the fixture never painted");
        let mut took = Vec::new();
        for key in DIGITS {
            self.settle(emulator, 10, 1_000)?.expect("the fixture kept painting with no key down");
            took.push(self.key_to_paint(emulator, key, 1_000)?.expect("a key was never painted"));
        }
        Ok(took)
    }
}
