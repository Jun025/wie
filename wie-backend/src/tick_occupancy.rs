//! Where a browser host's frame goes — emulating, waiting inside a tick for a guest's paced wake, or
//! handed back to the host — on a simulated vsync and clock, so the split is a ratio no machine's
//! load moves (docs/report/0556). `cargo test -p wie-backend tick_occupancy -- --nocapture` prints
//! the table. Its tests also hold the host-wake path (`Platform::wake_margin_ms`) to the paced
//! sleep's timing.
//!
//! A guest that waits in a `Thread.yield` loop has no wake to hand the host, and fills every tick
//! (`YIELDERS`). `yield_wait_table` prints what that costs, beside what the engine does about the
//! loops among them that wait for a time — `system::yield_wait::Guess`, the engine's own type under
//! this guest's yields, not a copy of it (docs/report/0659, 0668).

extern crate std;

use alloc::{sync::Arc, vec::Vec};
use core::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::{println, string::String};

use spin::Mutex;

use crate::{
    executor::Executor,
    frame_pacer::FramePacer,
    pacing::Pacing,
    speed_clock::{AchievedSpeed, SpeedClock, max_wait},
    system::yield_wait::{GUESS_FROM, Guess},
    task::{SleepFuture, YieldFuture},
    time::Instant,
};

// Wall µs a clock read costs; waiting for a wake is nothing but reads.
const READ_US: u64 = 1;
// Wall µs of emulation between two yields of a busy guest.
const SLICE_US: u64 = 500;
// Wall µs of emulation in one game frame of a sleeping guest (update + paint): 2-4ms, varying, so
// a sleep does not lock onto the display's phase — a fixed one made sleep(60) at 2x land in the
// same gap after every budget, and that is a property of the simulation, not of a game.
const FRAME_SLICES: (u64, u64) = (4, 8);
// The same of a heavy one: 15-20ms, more than a 60Hz tick's budget, so every game frame is cut by
// one. Where a wake tick may run is what this shape is for: with a budget of its own from wherever
// its timer fired it ran past the next vsync, and the game lost 1.5-11% of its frames at 60Hz.
const HEAVY_FRAME_SLICES: (u64, u64) = (30, 40);
// Wall µs a frame callback runs after its vsync, at most.
const CALLBACK_LATE_US: u64 = 1_000;
// Wall µs of one poll.
const POLL_WORK_US: u64 = 50;
const SECONDS: u64 = 10;
// Wall µs of one turn of a guest's `Thread.yield` loop: the step, the loop's bytecode, its clock read.
const SPIN_US: u64 = 50;
// Guest method entries in a slice of work (`GUEST_CALLS_PER_YIELD`), and in a turn of a loop that
// runs the game's own methods before it yields. A turn of a bare wait enters none: the clock read
// and the yield are native.
const SLICE_CALLS: u64 = 1_000;
const TURN_CALLS: u64 = 8;
// Slices of emulation in the event thread's paint.
const PAINT_SLICES: u64 = 3;

#[derive(Clone, Copy, Debug, PartialEq)]
enum Shape {
    // Never sleeps: a title that wants more CPU than a frame has.
    Busy,
    // `FRAME_SLICES` of work then `sleep(n)`, for ever (메이플스토리2007's sleep(60)).
    Sleep(u64),
    // `HEAVY_FRAME_SLICES` of work then `sleep(n)`.
    HeavySleep(u64),
    // An event thread polling every 1ms for a key that never comes (`POLL_SLEEP_MS`).
    Menu,
    // `FRAME_SLICES` of work, then `Thread.yield` in a loop that reads the clock until `n` ms after
    // the frame began — no sleep anywhere (d1234e0ddb75, whose loops end 100ms apart: 86% of the
    // main thread in a browser, docs/report/0654 §5).
    YieldUntil(u64),
    // The same, 30 frames at the first wait and 30 at the second, over and over.
    YieldBlocks(u64, u64),
    // The same, each frame's wait drawn anew from the range.
    YieldVaried(u64, u64),
    // The same wait, but every turn of the loop runs the game's own methods before it yields: a main
    // loop that looks at the time inside its update (976141a9525b runs its own methods between its
    // yields 2,800 times a second).
    YieldWorking(u64),
    // Work, a repaint, `Thread.yield` until the event thread has painted it, then `sleep(n)` — the
    // thread `System::request_redraw` hands the repaint on early for.
    YieldPaint(u64),
    // `YieldUntil` with a repaint before the wait: the frame is the event thread's to paint while the
    // game thread waits for the time, not for the paint.
    YieldRepaint(u64),
    // The same, and the wait is for the paint as well: the loop ends once the frame is painted and
    // `n` ms are up. At a short `n` the paint is what the frame waits for.
    YieldRepaintPainted(u64),
}

// What `System` keeps for a guest's `Thread.yield` and its repaint (`guest_yielded`,
// `request_redraw`, `flush_redraw`), and for its guess (`guest_yield_wait`: `None` is a host
// that does not come back for a wake, which has none).
#[derive(Default)]
struct Guest {
    redraw_pending: AtomicBool,
    // `Event::Redraw` is in the queue.
    redraw_queued: AtomicBool,
    painted: AtomicBool,
    // When the repaint not yet painted was asked for, guest ms.
    requested: AtomicU64,
    // Yields since the game thread last slept.
    yield_streak: AtomicU64,
    // Guest method entries of the game thread so far.
    calls: AtomicU64,
    guess: Mutex<Option<Guess>>,
}

impl Guest {
    fn flush_redraw(&self) {
        if self.redraw_pending.swap(false, Ordering::SeqCst) {
            self.redraw_queued.store(true, Ordering::SeqCst);
        }
    }

    // `Display.repaint` -> `System::request_redraw`, at `now`: the thread that asks is at work.
    fn request_redraw(&self, now: Instant) {
        self.requested.store(now.raw(), Ordering::SeqCst);
        self.redraw_pending.store(true, Ordering::SeqCst);
        if let Some(guess) = self.guess.lock().as_mut() {
            guess.worked();
        }
    }

    fn ran(&self, calls: u64) {
        self.calls.fetch_add(calls, Ordering::SeqCst);
    }

    fn clock_read(&self, now: Instant) {
        if let Some(guess) = self.guess.lock().as_mut() {
            guess.clock_read(now.raw());
        }
    }
}

// A guest's `Thread.yield` (`JvmRuntime::yield`): `System::guest_yielded` — a second one in a row
// hands a waiting repaint on — then `System::guest_yield_wait`: the executor's yield, or the sleep
// toward the guess.
async fn thread_yield(guest: &Guest, executor: &Executor, now: &(impl Fn() -> Instant + Sync)) {
    if guest.yield_streak.fetch_add(1, Ordering::SeqCst) >= 1 {
        guest.flush_redraw();
    }
    let calls = guest.calls.load(Ordering::SeqCst);
    // As `System::guessed_end`: a repaint on its way to the event thread.
    let held = guest.redraw_pending.load(Ordering::SeqCst) || guest.redraw_queued.load(Ordering::SeqCst);
    let until = guest
        .guess
        .lock()
        .as_mut()
        .and_then(|guess| guess.yielded(executor.step_started().raw(), calls, held));
    match until {
        Some(until) => {
            SleepFuture::new(Instant::from_epoch_millis(until), executor).await;
            if let Some(guess) = guest.guess.lock().as_mut() {
                guess.woken(now().raw());
            }
        }
        None => YieldFuture::new().await,
    }
}

// The host's wake timer: fires this many µs after it was due, uniformly up to the bound.
struct Jitter(u64, u64);

impl Jitter {
    fn next(&mut self) -> u64 {
        self.0 = self.0.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407);
        if self.1 == 0 { 0 } else { (self.0 >> 33) % (self.1 + 1) }
    }
}

#[derive(Default, Debug)]
struct Split {
    wall_us: u64,
    emulate_us: u64,
    // In a `Thread.yield` loop.
    spin_us: u64,
    wait_us: u64,
    ticks: u64,
    // How late each `sleep(n)` woke, guest ms past `n`.
    late: Vec<u64>,
    // `AchievedSpeed` at the end, fed every tick as the browser host feeds it.
    achieved: f64,
    // The host's wake ticks: all, those in which the guest did not run, those still running at the
    // next vsync, and the longest.
    wake_ticks: u64,
    wake_ticks_idle: u64,
    wake_ticks_past_vsync: u64,
    wake_tick_max_us: u64,
    // Guest ms from one game frame's start to the next (the yield shapes).
    periods: Vec<u64>,
    // `Guess::seen`: loops seen, those slept in, and guesses known late.
    guessed: (u64, u64, u64),
    // Guest ms from each repaint to the start of its paint.
    paint_waits: Vec<u64>,
}

impl Split {
    fn busy(&self) -> f64 {
        (self.emulate_us + self.spin_us + self.wait_us) as f64 / self.wall_us as f64
    }

    fn pct(&self, us: u64) -> f64 {
        us as f64 * 100.0 / self.wall_us as f64
    }

    fn late_max(&self) -> u64 {
        self.late.iter().copied().max().unwrap_or(0)
    }

    fn late_p50(&self) -> u64 {
        let mut late = self.late.clone();
        late.sort_unstable();
        late.get(late.len() / 2).copied().unwrap_or(0)
    }
}

/// Runs `shape` at `speed` on a display of `period_us`, ticking once per vsync with the budget
/// `FramePacer` gives that display. `margin`: `None` is today's host; `Some(ms)` a host that ends a
/// tick on a wake further off than `ms` and comes back for it on a timer late by up to `jitter_us`.
fn run(shape: Shape, speed: f64, period_us: u64, margin: Option<u64>, jitter_us: u64) -> Split {
    run_guessing(shape, speed, period_us, margin, jitter_us, None)
}

/// `run`; `guess` puts the engine's `Guess`, from that many loop ends, under the guest's `Thread.yield`.
fn run_guessing(shape: Shape, speed: f64, period_us: u64, margin: Option<u64>, jitter_us: u64, guess: Option<usize>) -> Split {
    let wall = Arc::new(AtomicU64::new(1_000_000));
    let emulated = Arc::new(AtomicU64::new(0));
    let spun = Arc::new(AtomicU64::new(0));
    let late = Arc::new(Mutex::new(Vec::new()));
    let periods = Arc::new(Mutex::new(Vec::new()));
    let paint_waits = Arc::new(Mutex::new(Vec::new()));
    let guest = Arc::new(Guest::default());
    *guest.guess.lock() = guess.map(Guess::new);
    let clock = Arc::new(SpeedClock::new());
    clock.set_speed(1_000.0, speed);
    let mut executor = Executor::new();

    let work = {
        let (wall, emulated) = (wall.clone(), emulated.clone());
        move |us: u64| {
            wall.fetch_add(us, Ordering::SeqCst);
            emulated.fetch_add(us, Ordering::SeqCst);
        }
    };
    let guest_now = {
        let (wall, clock) = (wall.clone(), clock.clone());
        move || clock.now(wall.load(Ordering::SeqCst) as f64 / 1000.0)
    };
    let spin = {
        let (wall, spun) = (wall.clone(), spun.clone());
        move || {
            wall.fetch_add(SPIN_US, Ordering::SeqCst);
            spun.fetch_add(SPIN_US, Ordering::SeqCst);
        }
    };
    if let Shape::YieldPaint(_) | Shape::YieldRepaint(_) | Shape::YieldRepaintPainted(_) = shape {
        // The event thread: paints a repaint handed on to it, and looks at its queue 1ms after the
        // step it runs in began (`System::poll` with nothing due — it keeps no tick alive).
        let (executor, guest, work) = (executor.clone(), guest.clone(), work.clone());
        let (paint_waits, now) = (paint_waits.clone(), guest_now.clone());
        executor.clone().spawn(move || async move {
            for _ in 0.. {
                if guest.redraw_queued.swap(false, Ordering::SeqCst) {
                    paint_waits.lock().push(now().raw() - guest.requested.load(Ordering::SeqCst));
                    for _ in 0..PAINT_SLICES {
                        work(SLICE_US);
                        YieldFuture::new().await;
                    }
                    guest.painted.store(true, Ordering::SeqCst);
                }
                SleepFuture::idle_toward(executor.step_started() + 1, None, Instant::from_epoch_millis(u64::MAX), &executor).await;
            }
        });
    }
    let (task_executor, task_late, task_now) = (executor.clone(), late.clone(), guest_now.clone());
    let (task_guest, task_periods) = (guest.clone(), periods.clone());
    let mut waits = Jitter(5, 0);
    let (mut began, mut frames) = (None::<Instant>, 0u64);
    let slices = if let Shape::HeavySleep(_) = shape {
        HEAVY_FRAME_SLICES
    } else {
        FRAME_SLICES
    };
    let mut frame_work = Jitter(3, slices.1 - slices.0);
    executor.spawn(move || async move {
        // Not `loop`: a task that never returns has type `!`, which `spawn` does not take.
        for _ in 0.. {
            match shape {
                Shape::Busy => {
                    work(SLICE_US);
                    YieldFuture::new().await;
                }
                Shape::Sleep(ms) | Shape::HeavySleep(ms) => {
                    for _ in 0..slices.0 + frame_work.next() {
                        work(SLICE_US);
                        YieldFuture::new().await;
                    }
                    // `System::sleep`: the deadline counts from the call.
                    let due = task_now() + ms;
                    SleepFuture::new(due, &task_executor).await;
                    task_late.lock().push(task_now().raw().saturating_sub(due.raw()));
                }
                Shape::Menu => {
                    work(POLL_WORK_US);
                    // `System::sleep` at `POLL_SLEEP_MS`: a poll, which keeps no tick alive.
                    SleepFuture::toward(task_now() + 1, None, &task_executor).await;
                }
                Shape::YieldUntil(_)
                | Shape::YieldBlocks(..)
                | Shape::YieldVaried(..)
                | Shape::YieldWorking(_)
                | Shape::YieldPaint(_)
                | Shape::YieldRepaint(_)
                | Shape::YieldRepaintPainted(_) => {
                    let start = task_now();
                    if let Some(began) = began.replace(start) {
                        task_periods.lock().push(start.raw() - began.raw());
                    }
                    frames += 1;
                    for _ in 0..slices.0 + frame_work.next() {
                        work(SLICE_US);
                        task_guest.ran(SLICE_CALLS);
                        YieldFuture::new().await;
                    }
                    if let Shape::YieldPaint(_) | Shape::YieldRepaint(_) | Shape::YieldRepaintPainted(_) = shape {
                        task_guest.painted.store(false, Ordering::SeqCst);
                        task_guest.request_redraw(task_now());
                    }
                    if let Shape::YieldPaint(ms) = shape {
                        while !task_guest.painted.load(Ordering::SeqCst) {
                            spin();
                            thread_yield(&task_guest, &task_executor, &task_now).await;
                        }
                        // `System::guest_slept`.
                        task_guest.yield_streak.store(0, Ordering::SeqCst);
                        let due = task_now() + ms;
                        SleepFuture::new(due, &task_executor).await;
                        task_late.lock().push(task_now().raw().saturating_sub(due.raw()));
                        continue;
                    }
                    let due = start
                        + match shape {
                            Shape::YieldBlocks(a, b) => [a, b][(frames / 30 % 2) as usize],
                            Shape::YieldVaried(low, high) => {
                                waits.1 = high - low;
                                low + waits.next()
                            }
                            Shape::YieldUntil(ms) | Shape::YieldWorking(ms) | Shape::YieldRepaint(ms) | Shape::YieldRepaintPainted(ms) => ms,
                            _ => 0,
                        };
                    let for_paint = matches!(shape, Shape::YieldRepaintPainted(_));
                    loop {
                        let now = task_now();
                        task_guest.clock_read(now);
                        if now >= due && (!for_paint || task_guest.painted.load(Ordering::SeqCst)) {
                            task_late.lock().push(now.raw() - due.raw());
                            break;
                        }
                        spin();
                        if let Shape::YieldWorking(_) = shape {
                            task_guest.ran(TURN_CALLS);
                        }
                        thread_yield(&task_guest, &task_executor, &task_now).await;
                    }
                }
            }
        }
    });

    let budget = FramePacer::budget_for_period_us(period_us);
    let max_wait = margin.map(|ms| max_wait(ms, speed));
    let mut jitter = Jitter(7, jitter_us);
    let mut callback_late = Jitter(11, CALLBACK_LATE_US);
    let mut split = Split::default();
    let start = wall.load(Ordering::SeqCst);
    let mut achieved = AchievedSpeed::default();
    // As `System::tick_for` keeps them. `budget`: `None` is a wake tick, the rest of the last frame
    // tick (`Executor::resume_tick`). Returns the µs emulated.
    let mut pacing = Pacing::default();
    let mut frame_end = 0.0;
    let mut tick = |executor: &mut Executor, split: &mut Split, pacing: &mut Pacing, budget: Option<u64>| {
        let (w0, e0, s0) = (wall.load(Ordering::SeqCst), emulated.load(Ordering::SeqCst), spun.load(Ordering::SeqCst));
        let read = {
            let (wall, clock) = (wall.clone(), clock.clone());
            move || clock.now(wall.fetch_add(READ_US, Ordering::SeqCst) as f64 / 1000.0)
        };
        let begin = w0 as f64 / 1000.0;
        match budget {
            Some(budget) => {
                frame_end = begin + budget as f64;
                // As `System::tick_for`: what the frame before still holds.
                guest.flush_redraw();
                executor.tick_for(read, clock.budget(budget), max_wait).unwrap()
            }
            None => executor.resume_tick(read, max_wait).unwrap(),
        }
        let (w1, e1, s1) = (wall.load(Ordering::SeqCst), emulated.load(Ordering::SeqCst), spun.load(Ordering::SeqCst));
        split.emulate_us += e1 - e0;
        split.spin_us += s1 - s0;
        split.wait_us += (w1 - w0) - (e1 - e0) - (s1 - s0);
        split.ticks += 1;
        let end = w1 as f64 / 1000.0;
        pacing.tick_ended(executor.wants_cpu(), executor.next_due(), executor.next_wake());
        // The host frame's tick is over (`System::tick_for`): only a host with a margin has a wake.
        if margin.is_none() || pacing.wake().is_none() {
            guest.flush_redraw();
        }
        let due = pacing.due().map(|due| clock.wall_at(end, due));
        // The browser host's `advance`: a wake tick's budget is what the frame's had left.
        achieved.tick(begin, end, (frame_end - begin).max(0.0), executor.wants_cpu(), due);
        e1 - e0
    };
    for frame in 1..=SECONDS * 1_000_000 / period_us {
        let vsync = start + frame * period_us;
        // A tick that ran past this vsync missed it; the host's next frame is the one after.
        if wall.load(Ordering::SeqCst) >= vsync {
            continue;
        }
        wall.store(vsync + callback_late.next(), Ordering::SeqCst);
        tick(&mut executor, &mut split, &mut pacing, Some(budget));
        // The host-wake loop (crate doc of `wie_featurephone`): after every tick a timer for
        // `wake_in_ms`, which the next frame callback cancels if it comes first.
        while let Some(margin) = margin {
            let Some(due) = pacing.wake() else { break };
            let now = wall.load(Ordering::SeqCst);
            let fire = now + (clock.wake_delay(now as f64 / 1000.0, due, margin) * 1000.0) as u64 + jitter.next();
            if fire >= vsync + period_us {
                break;
            }
            wall.store(fire, Ordering::SeqCst);
            let emulated = tick(&mut executor, &mut split, &mut pacing, None);
            let end = wall.load(Ordering::SeqCst);
            split.wake_ticks += 1;
            split.wake_ticks_idle += u64::from(emulated == 0);
            split.wake_ticks_past_vsync += u64::from(end >= vsync + period_us);
            split.wake_tick_max_us = split.wake_tick_max_us.max(end - fire);
        }
    }
    split.wall_us = wall.load(Ordering::SeqCst) - start;
    split.achieved = achieved.get(speed);
    split.late = core::mem::take(&mut *late.lock());
    split.periods = core::mem::take(&mut *periods.lock());
    split.paint_waits = core::mem::take(&mut *paint_waits.lock());
    if let Some(guess) = guest.guess.lock().as_ref() {
        split.guessed = guess.seen;
    }
    executor.clear();
    split
}

const SHAPES: [Shape; 6] = [
    Shape::Busy,
    Shape::Sleep(60),
    Shape::Sleep(20),
    Shape::HeavySleep(60),
    Shape::HeavySleep(20),
    Shape::Menu,
];
const SPEEDS: [f64; 3] = [1.0, 1.5, 2.0];
const PERIODS: [u64; 2] = [16_667, 8_333];
// The margin the browser host is told to use: WebKit's setTimeout, armed from a frame callback,
// fired at most 3ms late (300 samples × 2 runs, headless, 2026-11-11 — docs/report/0556).
const MARGIN_MS: u64 = 3;
const WEBKIT_JITTER_US: u64 = 3_000;

fn row(label: &str, shape: Shape, speed: f64, period_us: u64, s: &Split) -> String {
    std::format!(
        "| {label} | {shape:?} | {speed}x | {}Hz | {:.1} | {:.1} | {:.1} | {:.1} | {} | {} | {} | {:.3} | {} | {} |",
        (1e6 / period_us as f64).round(),
        s.pct(s.emulate_us),
        s.pct(s.wait_us),
        s.pct(s.wall_us - s.emulate_us - s.wait_us),
        s.busy() * 100.0,
        s.late_p50(),
        s.late_max(),
        s.late.len(),
        s.achieved,
        s.wake_ticks,
        s.wake_ticks_idle,
    )
}

#[test]
fn tick_occupancy_table() {
    println!(
        "| host | shape | speed | display | emulate % | wait % | host % | busy % | late p50 | late max | frames | achieved | wake ticks | idle |"
    );
    println!("|---|---|---|---|---|---|---|---|---|---|---|---|---|---|");
    for shape in SHAPES {
        for period in PERIODS {
            for speed in SPEEDS {
                let before = run(shape, speed, period, None, 0);
                let after = run(shape, speed, period, Some(MARGIN_MS), WEBKIT_JITTER_US);
                println!("{}", row("before", shape, speed, period, &before));
                println!("{}", row("after", shape, speed, period, &after));
                // The busy guest is the one the margin must not touch: it never sleeps.
                if let Shape::Busy = shape {
                    assert_eq!(before.busy(), after.busy(), "{shape:?} {speed}x {period}");
                }
            }
        }
    }
    println!();
    println!("| margin ms | timer jitter ms | Sleep(60) 1x 60Hz wait % | late p50 | late max |");
    println!("|---|---|---|---|---|");
    for jitter in [3_000, 10_000] {
        for margin in [0, 1, 2, 3, 4, 6] {
            let s = run(Shape::Sleep(60), 1.0, 16_667, Some(margin), jitter);
            println!(
                "| {margin} | {} | {:.1} | {} | {} |",
                jitter / 1000,
                s.pct(s.wait_us),
                s.late_p50(),
                s.late_max()
            );
        }
    }
}

const LIGHT: [Shape; 2] = [Shape::Sleep(60), Shape::Sleep(20)];
const SLEEPERS: [Shape; 4] = [Shape::Sleep(60), Shape::Sleep(20), Shape::HeavySleep(60), Shape::HeavySleep(20)];

#[test]
fn a_paced_sleep_keeps_its_timing_when_the_host_wakes_it() {
    for shape in SLEEPERS {
        for period in PERIODS {
            for speed in SPEEDS {
                let before = run(shape, speed, period, None, 0);
                let after = run(shape, speed, period, Some(MARGIN_MS), WEBKIT_JITTER_US);
                let case = std::format!("{shape:?} {speed}x {period}us");
                assert!(before.late.len() > 100, "{case}: {}", before.late.len());
                // As many game frames (a frame either way at the end of the run), and none later than
                // a wake can be on either host: one in the gap a tick leaves the host waits for the
                // next frame callback (plus the clock's last ms). The host's timer firing a full
                // margin late puts a wake at the very end of the budget there too, so the two maxima
                // are a millisecond or two apart either way — not the same sample.
                assert!(
                    after.late.len() * 100 >= before.late.len() * 99,
                    "{case}: {} vs {}",
                    after.late.len(),
                    before.late.len()
                );
                let gap_us = period - FramePacer::budget_for_period_us(period) * 1000 + CALLBACK_LATE_US;
                let bound = (gap_us as f64 * speed / 1000.0) as u64 + 2;
                assert!(
                    before.late_max() <= bound && after.late_max() <= bound,
                    "{case}: late max {} -> {} > {bound}",
                    before.late_max(),
                    after.late_max()
                );
                assert!(
                    after.late_p50() <= before.late_p50(),
                    "{case}: late p50 {} > {}",
                    after.late_p50(),
                    before.late_p50()
                );
                // Extra ticks between frames are not a slower game: `achieved_speed` stays at most
                // `speed` and within 1% of today's (measured when written: -0.7% to +1.1%).
                assert!(
                    after.achieved <= speed && after.achieved >= before.achieved * 0.99,
                    "{case}: achieved {} vs {}",
                    after.achieved,
                    before.achieved
                );
            }
        }
    }
}

#[test]
fn the_host_wake_hands_back_the_wait() {
    let (mut before_us, mut after_us) = (0, 0);
    for shape in SLEEPERS {
        for period in PERIODS {
            for speed in SPEEDS {
                let before = run(shape, speed, period, None, 0);
                let after = run(shape, speed, period, Some(MARGIN_MS), WEBKIT_JITTER_US);
                let case = std::format!("{shape:?} {speed}x {period}us");
                // Per game frame, the wait is what a tick waits itself (`max_wait`: the margin, or the
                // 4ms of a host timer's floor — in wall ms, its value at 1x), not what is left of the
                // budget.
                let bound = after.late.len() as u64 * max_wait(MARGIN_MS, 1.0) * 1_000;
                assert!(after.wait_us <= bound, "{case}: wait {} > {bound}", after.wait_us);
                // And in no cell more than today's: the host comes back only for a wake today's tick
                // waits for. While it came back for any wake, 5 of the 12 light cells waited more.
                assert!(after.wait_us <= before.wait_us, "{case}: wait {} > {}", after.wait_us, before.wait_us);
                if LIGHT.contains(&shape) {
                    before_us += before.wait_us;
                    after_us += after.wait_us;
                }
            }
        }
    }
    // The light shapes, measured: 13.2s -> 3.6s of 120s. Not lower: where a sleep keeps landing in
    // the gap a tick leaves the host, neither host waits for it (`tick_occupancy_table`).
    assert!(after_us * 10 < before_us * 4, "wait {after_us}us vs {before_us}us");
}

// A 30Hz display too (`FramePacer`'s 30ms budget): the longest a wake tick could hold the page.
const WAKE_PERIODS: [u64; 3] = [33_333, 16_667, 8_333];

#[test]
fn a_wake_tick_ends_inside_its_frame() {
    println!("| shape | speed | display | frames off | frames | wake ticks | idle | past the next vsync | longest ms |");
    println!("|---|---|---|---|---|---|---|---|---|");
    let mut wake_ticks = 0;
    for shape in SLEEPERS {
        for period in WAKE_PERIODS {
            for speed in SPEEDS {
                let before = run(shape, speed, period, None, 0);
                let after = run(shape, speed, period, Some(MARGIN_MS), WEBKIT_JITTER_US);
                let case = std::format!("{shape:?} {speed}x {period}us");
                println!(
                    "| {shape:?} | {speed}x | {}Hz | {} | {} | {} | {} | {} | {:.1} |",
                    (1e6 / period as f64).round(),
                    before.late.len(),
                    after.late.len(),
                    after.wake_ticks,
                    after.wake_ticks_idle,
                    after.wake_ticks_past_vsync,
                    after.wake_tick_max_us as f64 / 1000.0
                );
                // It is the rest of the frame tick (`Executor::resume_tick`), so it ends where that would
                // have: before the next vsync, and the frame after it is not missed.
                assert_eq!(after.wake_ticks_past_vsync, 0, "{case}");
                // And the guest runs in every one: the tick waits as long as the host's timer aims
                // ahead (`max_wait`), so none ends on the wake it was called for.
                assert_eq!(after.wake_ticks_idle, 0, "{case}");
                wake_ticks += after.wake_ticks;
                assert!(
                    after.late.len() * 100 >= before.late.len() * 99,
                    "{case}: {} vs {}",
                    after.late.len(),
                    before.late.len()
                );
            }
        }
    }
    assert!(wake_ticks > 1_000, "{wake_ticks}");
}

#[test]
fn without_the_margin_a_late_timer_makes_the_wake_late() {
    // The margin absorbs the timer's lateness: with none, the wake is as late as its timer.
    let tight = run(Shape::Sleep(60), 1.0, 16_667, Some(0), WEBKIT_JITTER_US);
    let before = run(Shape::Sleep(60), 1.0, 16_667, None, 0);
    assert!(tight.late_p50() > before.late_p50(), "{} vs {}", tight.late_p50(), before.late_p50());
}

// The waits of the two titles of docs/report/0654 §5, as traced (docs/report/0659 §3): 100ms, and a
// main loop at 36 frames a second.
const YIELDERS: [Shape; 6] = [
    Shape::YieldUntil(100),
    Shape::YieldUntil(28),
    Shape::YieldBlocks(100, 50),
    Shape::YieldVaried(50, 100),
    Shape::YieldWorking(28),
    Shape::YieldPaint(50),
];
const YIELD_SPEEDS: [f64; 2] = [1.0, 2.0];

fn pct_of(values: &[u64], p: f64) -> u64 {
    let mut sorted = values.to_vec();
    sorted.sort_unstable();
    sorted
        .get(((sorted.len() as f64 * p) as usize).min(sorted.len().saturating_sub(1)))
        .copied()
        .unwrap_or(0)
}

fn yield_row(label: &str, shape: Shape, speed: f64, period_us: u64, s: &Split) -> String {
    std::format!(
        "| {label} | {shape:?} | {speed}x | {}Hz | {:.1} | {:.1} | {:.1} | {:.1} | {} | {} | {} | {} | {} | {} | {} | {} | {} | {} |",
        (1e6 / period_us as f64).round(),
        s.pct(s.emulate_us),
        s.pct(s.spin_us),
        s.pct(s.wait_us),
        s.busy() * 100.0,
        s.periods.len(),
        pct_of(&s.periods, 0.5),
        pct_of(&s.periods, 0.95),
        s.late_p50(),
        pct_of(&s.late, 0.95),
        s.late_max(),
        s.wake_ticks,
        s.guessed.0,
        s.guessed.1,
        s.guessed.2,
    )
}

#[test]
fn yield_wait_table() {
    println!(
        "| host | shape | speed | display | emulate % | spin % | wait % | busy % | frames | period p50 | period p95 | late p50 | late p95 | late max | wake ticks | spins | slept | late guesses |"
    );
    println!("|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|");
    for shape in YIELDERS {
        for period in PERIODS {
            for speed in YIELD_SPEEDS {
                let off = run(shape, speed, period, None, 0);
                let now = run(shape, speed, period, Some(MARGIN_MS), WEBKIT_JITTER_US);
                let guess = run_guessing(shape, speed, period, Some(MARGIN_MS), WEBKIT_JITTER_US, Some(GUESS_FROM));
                println!("{}", yield_row("no wake", shape, speed, period, &off));
                println!("{}", yield_row("wake 3ms", shape, speed, period, &now));
                println!("{}", yield_row("guess", shape, speed, period, &guess));
                let case = std::format!("{shape:?} {speed}x {period}us");
                if let Shape::YieldPaint(_) = shape {
                    // Waiting for a paint is not what fills a tick: under 2% of the frame is the spin, the
                    // rest of the wait is the sleep the host wake already hands back. The guess
                    // leaves it alone — the loop reads no clock.
                    assert!(now.spin_us * 50 < now.wall_us, "{case}: spin {}us", now.spin_us);
                    assert!(now.wait_us <= off.wait_us, "{case}");
                    assert_eq!((guess.guessed.1, guess.busy()), (0, now.busy()), "{case}");
                    continue;
                }
                // Waiting for the clock is: the tick runs to its budget whatever the display, and the
                // host wake has nothing to come back for (docs/report/0654 §5: 86.9 -> 86.8%).
                assert_eq!((now.wake_ticks, now.busy()), (0, off.busy()), "{case}");
                assert!(now.busy() > if period == 16_667 { 0.85 } else { 0.6 }, "{case}: {}", now.busy());
                if let Shape::YieldWorking(_) = shape {
                    // A loop that runs the game's own methods every turn is not one the engine can
                    // tell from the game at work: it never sleeps it.
                    assert_eq!((guess.guessed.1, guess.busy()), (0, now.busy()), "{case}");
                    continue;
                }
                // The four loops that wait for a time, 16 cells: the tick is handed back (measured
                // 18.7-63.1 points of the main thread), and the game's frames are where they were —
                // as many of them (three fewer of 641 at the most, where a 28ms wait meets a 120Hz
                // display at 2x), and no later at the 95th percentile than with no guess at all. The
                // maximum is not held: a wait that shortens to one never seen is late once, by the
                // difference (below). Without `Guess`'s `watch` this is red: 11 of 641 frames gone
                // at 28ms · 120Hz · 2x, before the 49ms that rule was written for (`YieldBlocks`).
                assert!(guess.busy() < now.busy() - 0.1, "{case}: {} vs {}", guess.busy(), now.busy());
                assert!(
                    guess.periods.len() * 100 >= now.periods.len() * 99,
                    "{case}: {} vs {}",
                    guess.periods.len(),
                    now.periods.len()
                );
                assert!(
                    pct_of(&guess.late, 0.95) <= pct_of(&now.late, 0.95),
                    "{case}: late p95 {} > {}",
                    pct_of(&guess.late, 0.95),
                    pct_of(&now.late, 0.95)
                );
                if let Shape::YieldUntil(100) = shape {
                    // A steady wait: no guess is late, and no frame is lost.
                    assert_eq!((guess.guessed.2, guess.periods.len()), (0, now.periods.len()), "{case}");
                }
            }
        }
    }
    println!();
    println!(
        "| guess from | shape | speed | display | busy % | frames | period p50 | period p95 | late p50 | late p95 | late max | slept | late guesses |"
    );
    println!("|---|---|---|---|---|---|---|---|---|---|---|---|---|");
    for shape in YIELDERS {
        for (speed, period) in [(1.0, 16_667), (2.0, 8_333)] {
            let runs =
                [None, Some(4), Some(16), Some(64)].map(|from| (from, run_guessing(shape, speed, period, Some(MARGIN_MS), WEBKIT_JITTER_US, from)));
            for (from, s) in &runs {
                println!(
                    "| {} | {shape:?} | {speed}x | {}Hz | {:.1} | {} | {} | {} | {} | {} | {} | {} | {} |",
                    from.map_or(String::from("-"), |from| std::format!("{from}")),
                    (1e6 / period as f64).round(),
                    s.busy() * 100.0,
                    s.periods.len(),
                    pct_of(&s.periods, 0.5),
                    pct_of(&s.periods, 0.95),
                    s.late_p50(),
                    pct_of(&s.late, 0.95),
                    s.late_max(),
                    s.guessed.1,
                    s.guessed.2,
                );
            }
            let [(_, now), (_, four), (_, sixteen), (_, many)] = &runs;
            let case = std::format!("{shape:?} {speed}x {period}us");
            match shape {
                // Where the wait differs frame by frame, a guess from the last four is late often
                // enough to move the p95; from the last 64 it is the shortest wait seen, and is not.
                Shape::YieldVaried(..) => {
                    assert!(pct_of(&four.late, 0.95) > pct_of(&now.late, 0.95), "{case}");
                    assert!(pct_of(&many.late, 0.95) <= pct_of(&now.late, 0.95), "{case}");
                }
                // Where it shortens to a wait the guess has not seen, the frame after is late by the
                // difference: nothing the engine sees says so beforehand. From 64 both waits are in
                // what it has seen, and it sleeps the shorter one's worth of either.
                Shape::YieldBlocks(a, b) => {
                    assert!(now.late_max() < 10, "{case}: {}", now.late_max());
                    assert!(four.late_max() + 2 >= a - b && sixteen.late_max() + 2 >= a - b, "{case}");
                    assert!(many.late_max() < 10 && many.busy() > sixteen.busy(), "{case}");
                }
                _ => {}
            }
        }
    }
}

// A repaint before the wait (`YieldRepaint`), and a wait for that paint too (`YieldRepaintPainted`,
// short enough that the paint is what the frame waits for).
const REPAINTERS: [Shape; 3] = [Shape::YieldRepaint(100), Shape::YieldRepaint(28), Shape::YieldRepaintPainted(10)];

#[test]
fn a_repaint_handed_on_is_painted_before_the_thread_sleeps() {
    println!(
        "| host | shape | speed | display | busy % | frames | late p95 | paint wait p50 | paint wait p95 | paint wait max | wake ticks | slept | late guesses |"
    );
    println!("|---|---|---|---|---|---|---|---|---|---|---|---|---|");
    for shape in REPAINTERS {
        for period in PERIODS {
            for speed in YIELD_SPEEDS {
                let now = run(shape, speed, period, Some(MARGIN_MS), WEBKIT_JITTER_US);
                let guess = run_guessing(shape, speed, period, Some(MARGIN_MS), WEBKIT_JITTER_US, Some(GUESS_FROM));
                for (label, s) in [("wake 3ms", &now), ("guess", &guess)] {
                    println!(
                        "| {label} | {shape:?} | {speed}x | {}Hz | {:.1} | {} | {} | {} | {} | {} | {} | {} | {} |",
                        (1e6 / period as f64).round(),
                        s.busy() * 100.0,
                        s.periods.len(),
                        pct_of(&s.late, 0.95),
                        pct_of(&s.paint_waits, 0.5),
                        pct_of(&s.paint_waits, 0.95),
                        s.paint_waits.iter().copied().max().unwrap_or(0),
                        s.wake_ticks,
                        s.guessed.1,
                        s.guessed.2,
                    );
                }
                let case = std::format!("{shape:?} {speed}x {period}us");
                // The event thread looks at its queue every millisecond of a tick this thread keeps alive
                // by spinning. Asleep on its second yield — the one that hands the repaint on — it let
                // the tick end first: the paint was the next host frame's (`Guess::yielded`'s `held`).
                // With it the paint starts where it did, in every cell.
                assert!(
                    pct_of(&guess.paint_waits, 0.95) <= pct_of(&now.paint_waits, 0.95),
                    "{case}: paint wait p95 {} > {}",
                    pct_of(&guess.paint_waits, 0.95),
                    pct_of(&now.paint_waits, 0.95)
                );
                assert!(
                    guess.paint_waits.iter().max() <= now.paint_waits.iter().max(),
                    "{case}: paint wait max {:?} > {:?}",
                    guess.paint_waits.iter().max(),
                    now.paint_waits.iter().max()
                );
                // And the game's frames with it: as many, no later.
                assert!(
                    guess.periods.len() * 100 >= now.periods.len() * 99,
                    "{case}: {} vs {}",
                    guess.periods.len(),
                    now.periods.len()
                );
                assert!(pct_of(&guess.late, 0.95) <= pct_of(&now.late, 0.95), "{case}");
                if let Shape::YieldRepaint(_) = shape {
                    // The wait for the time is still handed back once the paint is under way.
                    assert!(guess.busy() < now.busy() - 0.1, "{case}: {} vs {}", guess.busy(), now.busy());
                }
            }
        }
    }
}
