use std::sync::{
    Arc,
    atomic::{AtomicBool, AtomicU64, Ordering},
};

use test_utils::{FrameHost, TestClock, TestPlatform};
use wie_backend::{DefaultTaskRunner, Emulator, Event, Pacing, System, YieldFuture};
use wie_util::Result;

#[test]
fn sleep_waits_from_the_call_time_after_task_work() -> Result<()> {
    let clock = TestClock::new();
    clock.set(1000);
    let mut system = System::new(Box::new(TestPlatform::with_clock(clock.clone())), "test", "test", DefaultTaskRunner);
    let completed = Arc::new(AtomicBool::new(false));
    let task_system = system.clone();
    let task_clock = clock.clone();
    let task_completed = completed.clone();
    system.spawn(async move || {
        // Simulate work between the executor's poll and the sleep request.
        task_clock.advance(35);
        task_system.sleep(115).await;
        task_completed.store(true, Ordering::SeqCst);
        Ok(())
    });

    system.tick()?;
    for now in [1115, 1149] {
        clock.set(now);
        system.tick()?;
        assert!(!completed.load(Ordering::SeqCst), "sleep resumed early at {now}");
    }
    clock.set(1150);
    system.tick()?;
    assert!(completed.load(Ordering::SeqCst));
    Ok(())
}

#[test]
fn a_poll_counts_from_its_own_step_so_an_idle_tick_ends_after_a_long_one() -> Result<()> {
    // The event thread's poll is up 1ms after the step it is asked in started (`System::poll`): the
    // step, not the tick. A thread that spends 3ms of a step and then polls has a deadline already
    // behind it, so the next step polls it again — and that step is short, its poll is ahead, and
    // with every thread asleep the tick ends there. Counted from where the tick started, the
    // deadline stays behind for the rest of the tick and the thread is polled on every pass to the
    // budget's end: with every other test green, an idle game cost a 60Hz host 91-110% more CPU
    // (docs/report/0581 and its review; 0556 §11). The clock moves 10µs a read, so a tick that
    // spins shows in the polls it ran and in where it ended.
    for (beat_ms, margin, polls_in_the_tick, ends_at, host_wake) in [
        // No wake inside the 14ms budget: the tick ends as soon as the poll is ahead again.
        (100, None, 2, 1003, None),
        (100, Some(3), 2, 1003, None),
        // A wake inside it, on a host that comes back for one (`Platform::wake_margin_ms`): handed
        // over at that same step.
        (10, Some(3), 2, 1003, Some(1010)),
        // And on a host that does not: the tick waits for it itself, a poll every millisecond.
        (10, None, 9, 1010, None),
    ] {
        let clock = TestClock::stepping_micros(10);
        clock.set(1000);
        let platform = TestPlatform::with_clock(clock.clone());
        let platform = margin.into_iter().fold(platform, TestPlatform::with_wake_margin);
        let mut system = System::new(Box::new(platform), "test", "test", DefaultTaskRunner);
        let beat_system = system.clone();
        system.spawn(async move || {
            for _ in 0..1_000_000 {
                beat_system.sleep(beat_ms).await;
            }
            Ok(())
        });
        let polls = Arc::new(AtomicU64::new(0));
        let (poll_system, poll_clock, poll_count) = (system.clone(), clock.clone(), polls.clone());
        system.spawn(async move || {
            // The paint: 3ms of the first step, before the thread is back at its queue.
            poll_clock.advance(3);
            for _ in 0..1_000_000 {
                poll_count.fetch_add(1, Ordering::SeqCst);
                poll_system.poll(None, None).await;
            }
            Ok(())
        });

        system.tick()?;
        let case = format!("a {beat_ms}ms beat, margin {margin:?}");
        assert_eq!(polls.load(Ordering::SeqCst), polls_in_the_tick, "polls in the tick: {case}");
        assert_eq!(clock.peek(), ends_at, "where the tick ended: {case}");
        assert_eq!(system.pacing().wake().map(|x| x.raw()), host_wake, "the wake left to the host: {case}");
    }
    Ok(())
}

// 200 frames of a game thread that repaints and then waits 50ms for the time, reading the clock in a
// `Thread.yield` loop, beside an event thread that looks at its queue every millisecond — on a 60Hz
// host that comes back for a wake `margin` ms ahead (`None`: one that does not). Returns the game
// thread's yields, the longest a repaint waited for the event thread, and the ms the frames took.
fn repaint_and_wait_for_the_clock(margin: Option<u64>) -> Result<(u64, u64, u64)> {
    struct Host(System);
    impl Emulator for Host {
        fn handle_event(&mut self, event: Event) {
            self.0.event_queue().push(event)
        }
        fn tick_for(&mut self, budget_ms: u64) -> Result<()> {
            self.0.tick_for(budget_ms)
        }
        fn take_pacing(&mut self) -> Pacing {
            self.0.pacing().take()
        }
        fn is_preparing(&self) -> bool {
            false
        }
    }

    let (platform, mut host) = FrameHost::new(margin);
    let mut emulator = Host(System::new(platform, "test", "test", DefaultTaskRunner));
    let (requested, longest, yields, took) = (
        Arc::new(AtomicU64::new(0)),
        Arc::new(AtomicU64::new(0)),
        Arc::new(AtomicU64::new(0)),
        Arc::new(AtomicU64::new(0)),
    );

    let (game, game_requested, game_yields, game_took) = (emulator.0.clone(), requested.clone(), yields.clone(), took.clone());
    emulator.0.spawn(async move || {
        let now = || game.platform().now().raw();
        let began = now();
        for frame in 0..200 {
            // The frame's own work — a few slices of it, each 0.2ms of clock reads, so the repaint
            // comes at no fixed point of the event thread's millisecond — then `Display.repaint`.
            for _ in 0..7 + frame % 5 {
                game.guest_method_entries().fetch_add(8, Ordering::SeqCst);
                (0..20).for_each(|_| drop(now()));
                YieldFuture::new().await;
            }
            game_requested.store(now(), Ordering::SeqCst);
            game.request_redraw();
            let due = now() + 50;
            loop {
                // `System.currentTimeMillis` and `Thread.yield`, as `JvmRuntime` runs them.
                let read = now();
                game.guest_clock_read(read);
                if read >= due {
                    break;
                }
                game_yields.fetch_add(1, Ordering::SeqCst);
                game.guest_yielded();
                game.guest_yield_wait().await;
            }
        }
        game_took.store(now() - began, Ordering::SeqCst);
        Ok(())
    });
    let (events, event_requested, event_longest) = (emulator.0.clone(), requested.clone(), longest.clone());
    emulator.0.spawn(async move || {
        for _ in 0..10_000_000 {
            let event = events.event_queue().pop();
            if let Some(Event::Redraw) = event {
                let waited = events.platform().now().raw() - event_requested.load(Ordering::SeqCst);
                event_longest.fetch_max(waited, Ordering::SeqCst);
            }
            events.poll(None, None).await;
        }
        Ok(())
    });

    while took.load(Ordering::SeqCst) == 0 {
        host.frame(&mut emulator)?;
    }
    Ok((yields.load(Ordering::SeqCst), longest.load(Ordering::SeqCst), took.load(Ordering::SeqCst)))
}

#[test]
fn a_thread_waiting_for_the_clock_sleeps_only_once_its_repaint_is_with_the_event_thread() -> Result<()> {
    let (spun, spun_waited, spun_ms) = repaint_and_wait_for_the_clock(None)?;
    let (slept, slept_waited, slept_ms) = repaint_and_wait_for_the_clock(Some(3))?;
    // On the host that wakes it the thread sleeps through its waits (`System::guest_yield_wait`).
    // Not all 200: the first 17 are what the guess is made from, and a wait whose end falls where
    // this host is not ticking — 3ms of its 17 — is woken late, so the one after it is left to
    // spin and show where it ends (`Guess`).
    assert!(slept * 3 < spun * 2, "yields {spun} -> {slept}");
    // The repaint its yields hand on reaches the event thread as soon as it did — that thread's
    // next look at its queue, a millisecond off — not on the host's next frame, 17ms on: the
    // thread goes on yielding until the queue is empty, and sleeps then.
    assert!(spun_waited <= 2, "{spun_waited}ms");
    assert!(slept_waited <= spun_waited, "a repaint waited {spun_waited}ms -> {slept_waited}ms");
    // And the frames take what they took, to the 60Hz grid the waits end on.
    assert!(slept_ms <= spun_ms + 17, "{spun_ms}ms -> {slept_ms}ms");
    Ok(())
}

#[futures_test::test]
async fn files_are_scoped_by_the_aid_not_the_pid() {
    // fork: upstream scopes guest files by the pid (#1520). Ours stays on the aid — the key every
    // existing save is stored under (docs/report/0551 §8, 0586).
    let system = System::new(Box::new(TestPlatform::new()), "the-pid", "the-aid", DefaultTaskRunner);
    assert_eq!(system.filesystem().write("save.dat", 0, b"x").await, 1);
    let files = system.platform().filesystem();
    assert!(files.exists("the-aid", "save.dat").await);
    assert!(!files.exists("the-pid", "save.dat").await);
}
