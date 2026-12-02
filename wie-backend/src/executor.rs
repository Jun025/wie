use alloc::{boxed::Box, collections::BTreeMap, sync::Arc, task::Wake};
use core::{
    future::Future,
    pin::Pin,
    sync::atomic::{AtomicBool, AtomicU64, Ordering},
    task::{Context, Poll, Waker},
};

use spin::Mutex;

use wie_util::{Result, WieError};

use crate::time::Instant;

type Task = Pin<Box<dyn Future<Output = Result<()>> + Send>>;

// Wall-clock slice one `tick` may spend polling tasks. Hosts call `tick` once per display frame
// (the browser shell once per `requestAnimationFrame`, ~16.7ms at 60Hz), and the ARM core yields
// every `INSTRUCTIONS_PER_YIELD` instructions, so a CPU-bound guest gets exactly this share of
// each frame. At 8ms a guest frame costing 8-16ms of emulation spilled into a second host frame
// and ran at half its native rate; 14ms leaves ~2.7ms of a 60Hz frame to the host on paper and
// about 2 in a browser — the clock is whole milliseconds and a slice is in flight when the budget
// ends, so a tick that fills it returns 14.5-14.7ms in (median; 15.0 at p95 — docs/report/0654 §5).
// This is the default for hosts that do not know their frame interval; a host that does passes
// its own budget to `tick_for` (see `FramePacer`: less on a faster display, up to 30ms on a 30Hz one).
pub const TICK_BUDGET_MS: u64 = 14;

pub struct ExecutorInner {
    current_task_id: Option<usize>,
    // BTreeMap, not HashMap: task ids are monotonic, so iteration follows spawn
    // order. Hash-order polling made scheduling differ per build artifact and
    // per run, flipping boot-order-sensitive titles between PASS and blank.
    tasks: BTreeMap<usize, Task>,
    sleeping_tasks: BTreeMap<usize, Sleeper>,
    last_task_id: usize,
    // Where the last tick's budget ended, and whether the tick got there.
    tick_end: Instant,
    tick_spent: bool,
}

struct Sleeper {
    wake: Instant,
    // The wake a tick stays alive for — `None` for a poll, see `System::sleep`.
    pace: Option<Instant>,
    // When it next has something to do: its wake, but for a poll that says its polls before then
    // find nothing (`System::poll_until`).
    work: Instant,
}

pub trait AsyncCallable<R>: Send
where
    R: Send,
{
    fn call(self) -> impl Future<Output = R> + Send;
}

impl<F, R, Fut> AsyncCallable<R> for F
where
    F: FnOnce() -> Fut + 'static + Send,
    R: AsyncCallableResult,
    Fut: Future<Output = R> + 'static + Send,
{
    async fn call(self) -> R {
        self().await
    }
}

pub trait AsyncCallableResult: Send {
    fn err(self) -> Option<WieError>;
}

impl<R> AsyncCallableResult for core::result::Result<R, WieError>
where
    R: Send,
{
    fn err(self) -> Option<WieError> {
        self.err()
    }
}

impl AsyncCallableResult for () {
    fn err(self) -> Option<WieError> {
        None
    }
}

#[derive(Clone)]
pub struct Executor {
    inner: Arc<Mutex<ExecutorInner>>,
    // Set by `halt`: no task is polled again. See there. Outside the lock because it is read once
    // per `tick_for` iteration and once per task in `step`, and it only ever goes false -> true:
    // taking the lock for it cost +3~4% CPU per tick (docs/report/0500).
    halted: Arc<AtomicBool>,
    // Set when a task polled in the current step asks to be polled again, or one is spawned.
    woken: Arc<Woken>,
    // When the step now running started, in epoch millis (`step_started`). Outside the lock for
    // the reason `halted` is: it is written once per step.
    step_started: Arc<AtomicU64>,
}

// The waker every task is polled with. Who calls it tells a task that wants to run (`YieldFuture`,
// which the ARM core and the JVM interpreter await between slices) from one parked on something (a
// JVM monitor `wait`, a sleep): a tick goes on stepping only for the first kind (upstream #1429),
// and `wants_cpu` reports it. A parked task is polled again when something else wakes — a monitor
// `notify` calls this same waker — or on the next tick.
struct Woken(AtomicBool);

impl Wake for Woken {
    fn wake(self: Arc<Self>) {
        self.wake_by_ref();
    }

    fn wake_by_ref(self: &Arc<Self>) {
        self.0.store(true, Ordering::Relaxed);
    }
}

impl Executor {
    #[allow(clippy::new_without_default)]
    pub fn new() -> Self {
        let inner = Arc::new(Mutex::new(ExecutorInner {
            current_task_id: None,
            tasks: BTreeMap::new(),
            sleeping_tasks: BTreeMap::new(),
            last_task_id: 0,
            tick_end: Instant::from_epoch_millis(0),
            tick_spent: true,
        }));

        Self {
            inner,
            halted: Arc::new(AtomicBool::new(false)),
            woken: Arc::new(Woken(AtomicBool::new(false))),
            step_started: Arc::new(AtomicU64::new(0)),
        }
    }

    pub fn spawn<C, R>(&self, callable: C) -> usize
    where
        C: AsyncCallable<R> + 'static,
        R: AsyncCallableResult,
    {
        let fut = async move {
            let result = callable.call().await;
            if let Some(err) = result.err() {
                return Err(err);
            }

            Ok(())
        };

        let task_id = {
            let mut inner = self.inner.lock();
            inner.last_task_id += 1;
            inner.last_task_id
        };

        self.inner.lock().tasks.insert(task_id, Box::pin(fut));
        // Polled in the tick it was spawned in, not the host's next one.
        self.woken.wake_by_ref();

        task_id
    }

    /// Drop every task. Tasks hold clones of what owns this executor (the system, the core, the
    /// JVM), so an emulator whose tasks are never dropped is never freed. Dropped outside the
    /// lock: a task's drop may reach back into the executor.
    pub fn clear(&self) {
        let tasks = {
            let mut inner = self.inner.lock();
            inner.sleeping_tasks.clear();
            core::mem::take(&mut inner.tasks)
        };
        drop(tasks);
    }

    /// Stop polling tasks, from the task that is running now on. A program that exits is gone on a
    /// handset — no thread of it runs again — but here every other task went on being polled for
    /// the rest of the tick. The task that asked is not stopped by this; see
    /// `System::exit_from_guest`. Tasks are kept, not dropped: dropping them is `clear`'s, the host's.
    pub fn halt(&self) {
        self.halted.store(true, Ordering::Relaxed);
    }

    // TODO we need to remove error handling from here. we need to JoinHandle like on spawn..
    pub fn tick<T>(&mut self, now: T) -> Result<()>
    where
        T: Fn() -> Instant,
    {
        self.tick_for(now, TICK_BUDGET_MS, None)
    }

    /// `tick` with a host-chosen wall-clock budget in milliseconds instead of `TICK_BUDGET_MS`.
    /// `max_wait`: the longest the tick waits for a paced wake before ending instead — `None` waits
    /// for any inside the budget. A host that passes it ticks again itself when the wake is near
    /// (`Platform::wake_margin_ms`). A wake that a poll has work before is waited for all the same.
    pub fn tick_for<T>(&mut self, now: T, budget_ms: u64, max_wait: Option<u64>) -> Result<()>
    where
        T: Fn() -> Instant,
    {
        let end = now() + budget_ms;
        self.inner.lock().tick_end = end;
        self.run_until(now, end, max_wait)
    }

    /// The rest of the last `tick_for`, for the host that comes back for the wake it ended on
    /// (`max_wait`): it runs to where that tick's budget ended, as the tick would have had it waited
    /// for the wake itself. With a budget of its own from wherever the host's timer fired it ran past
    /// the next vsync, and a game frame of 15-20ms lost 1.5-11% of its frames at 60Hz
    /// (docs/report/0556 §8).
    pub fn resume_tick<T>(&mut self, now: T, max_wait: Option<u64>) -> Result<()>
    where
        T: Fn() -> Instant,
    {
        let end = self.inner.lock().tick_end;
        self.run_until(now, end, max_wait)
    }

    fn run_until<T>(&mut self, now: T, end: Instant, max_wait: Option<u64>) -> Result<()>
    where
        T: Fn() -> Instant,
    {
        self.woken.0.store(false, Ordering::Relaxed);
        self.inner.lock().tick_spent = false;
        // The last step left no task asking to be polled again: those not asleep are parked.
        let mut idle = false;
        loop {
            if self.halted.load(Ordering::Relaxed) {
                break;
            }
            let mut current = now();

            if current > end {
                self.inner.lock().tick_spent = true;
                break;
            }

            // Nothing to poll now — every task sleeps, or the rest are parked (upstream #1429: a
            // pending task repeats within a tick only when woken; ours polled it to the budget's
            // end). The next thing that can happen is a wake.
            let next_wakeup = {
                let inner = self.inner.lock();
                (idle || inner.tasks.len() == inner.sleeping_tasks.len()).then(|| {
                    let next = inner.sleeping_tasks.values().map(|x| x.wake).min();
                    let paced = inner.sleeping_tasks.values().filter_map(|x| x.pace).min();
                    let work = inner.sleeping_tasks.values().map(|x| x.work).min();
                    (next, paced, work)
                })
            };

            // Ending the tick here used to put each wake on the host's frame grid:
            // 메이플스토리2007's sleep(60) woke 66.7 or 83.3ms later, never 60. A paced wake
            // that falls inside the budget is waited for instead — spending CPU the budget already
            // allowed — and one past it still ends the tick. So does no sleeper at all, and so does one
            // further than `max_wait`: the host comes back for it, and the wait was most of what an
            // idle game cost (docs/report/0556). Unless a poll has work before that wake: this wait is
            // what runs it, every millisecond, and a host that comes back only for the wake ran a 1ms
            // WIPI timer beside a thread on a 30ms beat 567 -> 321 times in 120 frames (§9 there).
            if let Some((next_wakeup, paced, work)) = next_wakeup {
                let Some(next_wakeup) = next_wakeup else { break };
                if current < next_wakeup {
                    let hands_over = |paced| max_wait.is_some_and(|max_wait| paced > current + max_wait) && work.is_none_or(|work| work >= paced);
                    if paced.is_none_or(|paced| paced > end || hands_over(paced)) {
                        break;
                    }
                    match wait_until(&now, current, next_wakeup) {
                        Some(woke) => current = woke,
                        None => break,
                    }
                }
            }

            self.step(current)?;
            idle = !self.woken.0.load(Ordering::Relaxed);
        }

        Ok(())
    }

    /// After a tick: whether its last pass over the tasks left one asking to run again — a tick that
    /// ended on its budget with the guest still wanting CPU. A tick that ended because every task
    /// slept or was parked on a monitor reads `false`.
    pub fn wants_cpu(&self) -> bool {
        self.woken.0.load(Ordering::Relaxed)
    }

    /// After a tick: the earliest wake of a paced sleep (one that keeps a tick alive — not a poll,
    /// see `System::sleep`), the next time a sleeping guest has work. `None` if no task sleeps so.
    pub fn next_due(&self) -> Option<Instant> {
        self.inner.lock().sleeping_tasks.values().filter_map(|x| x.pace).min()
    }

    /// After a tick: `next_due` if that tick's budget reaches it and is not spent — the wake the tick
    /// would have waited for, and ended on only for being further than `max_wait`. What the host of
    /// `Platform::wake_margin_ms` comes back for with `resume_tick`; any other is the next frame's, as
    /// it is without `max_wait`.
    pub fn next_wake(&self) -> Option<Instant> {
        let inner = self.inner.lock();
        let due = inner.sleeping_tasks.values().filter_map(|x| x.pace).min();
        due.filter(|&due| !inner.tick_spent && due <= inner.tick_end)
    }

    pub fn current_task_id(&self) -> u64 {
        self.inner.lock().current_task_id.unwrap() as _
    }

    /// When the step the running task is polled in started — where a poll's period counts from
    /// (`System::poll`). A guest's sleep does not use it: that counts from the call (`sleep`).
    pub(crate) fn step_started(&self) -> Instant {
        Instant::from_epoch_millis(self.step_started.load(Ordering::Relaxed))
    }

    fn step(&mut self, now: Instant) -> Result<()> {
        self.step_started.store(now.raw(), Ordering::Relaxed);
        self.woken.0.store(false, Ordering::Relaxed);
        let waker = Waker::from(self.woken.clone());
        let mut context = Context::from_waker(&waker);

        // The table is taken out of the lock — a task spawns, sleeps and exits through it — and
        // polled where it stands. Moved into a second map entry by entry and back, as this was, a
        // step cost two tree nodes allocated and freed however little its tasks did: a guest
        // spinning on `Thread.yield` takes 190k steps a second (docs/report/0654).
        let mut tasks = core::mem::take(&mut self.inner.lock().tasks);
        let mut first_error = None;

        // `retain` visits in ascending key order: task id == spawn order; keeps dispatch deterministic
        tasks.retain(|&task_id, task| {
            if self.halted.load(Ordering::Relaxed) {
                return true;
            }
            {
                let mut inner = self.inner.lock();
                if let Some(sleeper) = inner.sleeping_tasks.get(&task_id) {
                    if sleeper.wake > now {
                        return true;
                    }
                    inner.sleeping_tasks.remove(&task_id);
                }
                inner.current_task_id = Some(task_id);
            }

            let poll = task.as_mut().poll(&mut context);
            self.inner.lock().current_task_id = None;

            match poll {
                Poll::Ready(Ok(())) => false,
                Poll::Ready(Err(err)) => {
                    first_error.get_or_insert(err);
                    false
                }
                Poll::Pending => true,
            }
        });

        // What the step spawned went into the lock's own table, each with an id past every one here.
        let mut inner = self.inner.lock();
        tasks.append(&mut inner.tasks);
        inner.tasks = tasks;
        drop(inner);

        if let Some(err) = first_error { Err(err) } else { Ok(()) }
    }

    /// The running task sleeps until `until`, and a tick stays alive for that wake. `until` is the
    /// caller's deadline (upstream #1491): counted from the step's start instead, the work a task
    /// did before asking came off its sleep.
    pub fn sleep(&self, until: Instant) {
        self.sleep_toward(until, Some(until), until);
    }

    // A sleep until `until` that keeps a tick alive for `pace` instead of its own wake: a thread
    // polling every millisecond for a WIPI timer is waiting for the timer, not for the poll.
    // `None` is a poll that keeps no tick alive (`System::sleep`). `work`: `Sleeper::work`.
    pub(crate) fn sleep_toward(&self, until: Instant, pace: Option<Instant>, work: Instant) {
        let task_id = self.inner.lock().current_task_id.unwrap();

        self.inner.lock().sleeping_tasks.insert(task_id, Sleeper { wake: until, pace, work });
    }
}

// A clock read this many times in a row without moving is not going to move: a test's frozen
// clock (`TestClock`), where waiting for a wake would never return. A real millisecond clock
// moves long before this — a read costs tens of nanoseconds on both hosts.
// ponytail: read-count heuristic; a host whose clock read takes ~1ns would end ticks early.
const FROZEN_CLOCK_READS: u32 = 1_000_000;

// Reads `now` until it reaches `until`; `None` if the clock stops moving first.
fn wait_until<T>(now: &T, mut last: Instant, until: Instant) -> Option<Instant>
where
    T: Fn() -> Instant,
{
    let mut unchanged = 0;
    while last < until {
        let read = now();
        if read == last {
            unchanged += 1;
            if unchanged >= FROZEN_CLOCK_READS {
                return None;
            }
        } else {
            unchanged = 0;
            last = read;
        }
    }
    Some(last)
}

#[cfg(test)]
mod tests {
    use alloc::{sync::Arc, vec::Vec};
    use core::{
        cell::Cell,
        future::{Future, poll_fn},
        pin::Pin,
        sync::atomic::{AtomicBool, AtomicU64, AtomicUsize, Ordering},
        task::{Context, Poll},
    };

    use spin::Mutex;
    use wie_util::WieError;

    use super::Executor;
    use crate::{task::SleepFuture, time::Instant};

    struct YieldOnce(bool);

    impl Future for YieldOnce {
        type Output = ();

        fn poll(mut self: Pin<&mut Self>, cx: &mut Context<'_>) -> Poll<()> {
            if self.0 {
                Poll::Ready(())
            } else {
                self.0 = true;
                cx.waker().wake_by_ref();
                Poll::Pending
            }
        }
    }

    fn advancing_clock(start: u64) -> impl Fn() -> Instant {
        let time = Cell::new(start);
        move || {
            let now = time.get();
            time.set(now + 1);
            Instant::from_epoch_millis(now)
        }
    }

    // upstream #1429
    #[test]
    fn pending_tasks_only_repeat_within_a_tick_when_woken() {
        for wakes in [0, 2] {
            let mut executor = Executor::new();
            let polls = Arc::new(AtomicUsize::new(0));
            let observed = polls.clone();
            executor.spawn(move || async move {
                poll_fn(|cx| {
                    if observed.fetch_add(1, Ordering::Relaxed) < wakes {
                        cx.waker().wake_by_ref();
                    }
                    Poll::<()>::Pending
                })
                .await;
            });
            executor.tick(advancing_clock(0)).unwrap();
            assert_eq!(polls.load(Ordering::Relaxed), wakes + 1);
            executor.tick(advancing_clock(100)).unwrap();
            assert_eq!(polls.load(Ordering::Relaxed), wakes + 2);
        }
    }

    // upstream #1429
    #[test]
    fn zero_duration_sleeps_and_newly_spawned_tasks_resume_in_the_same_tick() {
        let mut executor = Executor::new();
        let completed = Arc::new(AtomicBool::new(false));
        let observed = completed.clone();
        let task_executor = executor.clone();
        executor.spawn(move || async move {
            SleepFuture::new(Instant::from_epoch_millis(0), &task_executor).await;
            task_executor.spawn(move || async move {
                observed.store(true, Ordering::Relaxed);
            });
        });
        executor.tick(advancing_clock(0)).unwrap();
        assert!(completed.load(Ordering::Relaxed));
    }

    #[test]
    fn test_tasks_are_polled_in_spawn_order_through_steps_that_spawn_and_finish() {
        // The table is polled where it stands and what a step spawned is merged in behind it: the
        // order stays spawn order whatever finished or started on the way, the thing boot-order
        // sensitive titles hang on (`ExecutorInner::tasks`).
        fn logged(
            order: Arc<Mutex<Vec<u32>>>,
            name: u32,
            polls: u32,
            mut on_first: impl FnMut() + Send + 'static,
        ) -> impl Future<Output = ()> + Send {
            let mut polled = 0;
            poll_fn(move |cx| {
                if polled == 0 {
                    on_first();
                }
                polled += 1;
                order.lock().push(name);
                if polled < polls {
                    cx.waker().wake_by_ref();
                    Poll::Pending
                } else {
                    Poll::Ready(())
                }
            })
        }

        let mut executor = Executor::new();
        let order = Arc::new(Mutex::new(Vec::new()));
        let (spawner, spawned_order) = (executor.clone(), order.clone());
        let first = logged(order.clone(), 1, 3, move || {
            let fourth = logged(spawned_order.clone(), 4, 2, || {});
            spawner.spawn(move || fourth);
        });
        executor.spawn(move || first);
        for (name, polls) in [(2, 1), (3, 3)] {
            let task = logged(order.clone(), name, polls, || {});
            executor.spawn(move || task);
        }

        executor.tick(advancing_clock(0)).unwrap();
        assert_eq!(*order.lock(), [1, 2, 3, 1, 3, 4, 1, 3, 4]);
    }

    #[test]
    fn test_tick_waits_for_a_wake_inside_its_budget_beside_a_parked_task() {
        // A thread in `Object.wait()` no longer keeps the tick stepping, and the tick must not end on
        // it either: the sleeper beside it still wakes inside this tick, as when every task sleeps.
        let mut executor = Executor::new();
        let parked_polls = Arc::new(AtomicUsize::new(0));
        let observed = parked_polls.clone();
        executor.spawn(move || async move {
            poll_fn(|_| {
                observed.fetch_add(1, Ordering::Relaxed);
                Poll::<()>::Pending
            })
            .await;
        });
        let woke = sleeper(&mut executor, 10);
        executor.tick(advancing_clock(0)).unwrap();
        assert!(woke.load(Ordering::Relaxed));
        // The step that put the sleeper to sleep and the one that woke it — not one per millisecond.
        assert_eq!(parked_polls.load(Ordering::Relaxed), 2);
    }

    #[test]
    fn test_tick_gives_a_yielding_task_most_of_a_60hz_frame() {
        let mut executor = Executor::new();

        let polls = Arc::new(AtomicU64::new(0));
        let polls_clone = polls.clone();
        executor.spawn(move || async move {
            // Far more work than one slice can hold.
            for _ in 0..1000 {
                polls_clone.fetch_add(1, Ordering::Relaxed);
                YieldOnce(false).await;
            }
        });

        // The clock advances 1ms per read and the executor reads it once per step, so the task is
        // polled once per millisecond of the slice. A literal, not `TICK_BUDGET_MS`: comparing the
        // constant to itself passes at any value, and a merge that restores the old 8ms budget
        // (17→35fps on KTF 영웅서기4) must turn this red.
        executor.tick(advancing_clock(0)).unwrap();
        assert_eq!(polls.load(Ordering::Relaxed), 14);
    }

    #[test]
    fn test_halt_stops_every_task_including_later_ones_in_the_same_step() {
        // One thread exits; another — spawned later, so polled after it in the same step — must not
        // run again, in this tick or any later one.
        let mut executor = Executor::new();
        let after_exit = Arc::new(AtomicU64::new(0));

        let halter = executor.clone();
        executor.spawn(move || async move {
            halter.halt();
            YieldOnce(false).await;
        });
        let after_exit_clone = after_exit.clone();
        executor.spawn(move || async move {
            for _ in 0..1000 {
                after_exit_clone.fetch_add(1, Ordering::Relaxed);
                YieldOnce(false).await;
            }
        });

        executor.tick(advancing_clock(0)).unwrap();
        executor.tick(advancing_clock(100)).unwrap();
        assert_eq!(after_exit.load(Ordering::Relaxed), 0);
    }

    #[test]
    fn test_tick_for_spends_the_host_budget_not_the_default() {
        let mut executor = Executor::new();

        let polls = Arc::new(AtomicU64::new(0));
        let polls_clone = polls.clone();
        executor.spawn(move || async move {
            for _ in 0..1000 {
                polls_clone.fetch_add(1, Ordering::Relaxed);
                YieldOnce(false).await;
            }
        });

        // A 120Hz host's budget (`FramePacer::budget_for_period_us(8_333)`); ignoring it and
        // spending the 14ms default is exactly the overrun of an 8.3ms frame this API exists to prevent.
        executor.tick_for(advancing_clock(0), 5, None).unwrap();
        assert_eq!(polls.load(Ordering::Relaxed), 5);
    }

    // A task that sleeps until `until` (or polls until then: `pace` `None`), then sets the flag.
    fn sleeper_toward(executor: &mut Executor, until: u64, pace: Option<u64>) -> Arc<AtomicBool> {
        let woke = Arc::new(AtomicBool::new(false));
        let woke_clone = woke.clone();
        let executor_clone = executor.clone();
        executor.spawn(move || async move {
            SleepFuture::toward(Instant::from_epoch_millis(until), pace.map(Instant::from_epoch_millis), &executor_clone).await;
            woke_clone.store(true, Ordering::Relaxed);
        });
        woke
    }

    fn sleeper(executor: &mut Executor, until: u64) -> Arc<AtomicBool> {
        sleeper_toward(executor, until, Some(until))
    }

    #[test]
    fn test_tick_waits_for_a_wake_inside_its_budget() {
        let mut executor = Executor::new();
        // 10ms sits inside the 14ms budget: the same tick must wake it, not leave it to the next
        // host frame. Ending the tick when every task sleeps is what stretched sleep(60) to 66.7/83.3ms.
        let woke = sleeper(&mut executor, 10);
        executor.tick(advancing_clock(0)).unwrap();
        assert!(woke.load(Ordering::Relaxed));
    }

    #[test]
    fn test_tick_ends_on_a_wake_past_its_budget() {
        let mut executor = Executor::new();
        let woke = sleeper(&mut executor, 30);
        executor.tick(advancing_clock(0)).unwrap();
        assert!(!woke.load(Ordering::Relaxed));
        executor.tick(advancing_clock(40)).unwrap();
        assert!(woke.load(Ordering::Relaxed));
    }

    #[test]
    fn test_tick_ends_on_a_wake_past_its_max_wait() {
        // A host that ticks again for the wake itself (`Platform::wake_margin_ms`): 10ms is inside
        // the budget but past a 3ms wait, so the tick ends; the host's tick 2ms before it waits.
        // The same beside a task parked in `Object.wait()`, which reaches the wait by `idle`.
        for parked in [false, true] {
            let mut executor = Executor::new();
            if parked {
                executor.spawn(|| poll_fn(|_| Poll::<()>::Pending));
            }
            let woke = sleeper(&mut executor, 10);
            executor.tick_for(advancing_clock(0), 14, Some(3)).unwrap();
            assert!(!woke.load(Ordering::Relaxed), "parked: {parked}");
            assert_eq!(executor.next_wake().map(|x| x.raw()), Some(10), "the host comes back for it");
            executor.tick_for(advancing_clock(8), 14, Some(3)).unwrap();
            assert!(woke.load(Ordering::Relaxed), "parked: {parked}");
        }
    }

    #[test]
    fn test_tick_waits_itself_for_a_wake_a_poll_has_work_before() {
        // The host that comes back for a wake at 10 skips the polls beside it. One with work at 5
        // must not be skipped: the tick waits as it does without `max_wait`, a poll every
        // millisecond. With none before the wake — work at 10, or only when an event comes — it ends.
        let at = Instant::from_epoch_millis;
        for (work, handed_over) in [(5, false), (10, true), (u64::MAX, true)] {
            let mut executor = Executor::new();
            let clock = Arc::new(AtomicU64::new(0));
            let polls = Arc::new(AtomicU64::new(0));
            let (clock_task, polls_task, executor_task) = (clock.clone(), polls.clone(), executor.clone());
            executor.spawn(move || async move {
                for _ in 0..1000 {
                    polls_task.fetch_add(1, Ordering::SeqCst);
                    let until = at(clock_task.load(Ordering::SeqCst) + 1);
                    SleepFuture::idle_toward(until, None, at(work), &executor_task).await;
                }
            });
            let woke = sleeper(&mut executor, 10);
            executor.tick_for(move || at(clock.fetch_add(1, Ordering::SeqCst)), 14, Some(3)).unwrap();
            assert_eq!(woke.load(Ordering::Relaxed), !handed_over, "work at {work}");
            assert_eq!(executor.next_wake().map(|x| x.raw()), handed_over.then_some(10), "work at {work}");
            assert_eq!(polls.load(Ordering::SeqCst) > 5, !handed_over, "work at {work}");
        }
    }

    #[test]
    fn test_a_resumed_tick_ends_where_its_tick_would_have() {
        // The host's wake tick is the rest of the frame tick: a guest that sleeps to 10 and then
        // wants CPU for ever gets the 4ms the 14ms budget still held, not a budget of its own.
        let mut executor = Executor::new();
        let polls = Arc::new(AtomicU64::new(0));
        let (polls_clone, executor_clone) = (polls.clone(), executor.clone());
        executor.spawn(move || async move {
            SleepFuture::new(Instant::from_epoch_millis(10), &executor_clone).await;
            for _ in 0..1000 {
                polls_clone.fetch_add(1, Ordering::Relaxed);
                YieldOnce(false).await;
            }
        });
        executor.tick_for(advancing_clock(0), 14, Some(3)).unwrap();
        assert_eq!(polls.load(Ordering::Relaxed), 0);
        executor.resume_tick(advancing_clock(8), Some(3)).unwrap();
        assert_eq!(polls.load(Ordering::Relaxed), 5, "polled at 10..=14");

        // A wake the budget does not reach is the next frame's, not the host's to come back for; so
        // is one the host came back for too late.
        let mut executor = Executor::new();
        let woke = sleeper(&mut executor, 30);
        executor.tick_for(advancing_clock(0), 14, Some(3)).unwrap();
        assert_eq!(executor.next_wake().map(|x| x.raw()), None);
        let mut executor = Executor::new();
        let woke_late = sleeper(&mut executor, 10);
        executor.tick_for(advancing_clock(0), 14, Some(3)).unwrap();
        executor.resume_tick(advancing_clock(20), Some(3)).unwrap();
        assert!(!woke.load(Ordering::Relaxed) && !woke_late.load(Ordering::Relaxed));
        assert_eq!(executor.next_wake().map(|x| x.raw()), None, "or it would be called back for ever");
    }

    #[test]
    fn test_tick_does_not_wait_for_a_1ms_poll() {
        let mut executor = Executor::new();
        // MC_knlSetTimer(1) every frame (KTF 영웅서기4): waiting on it lets such a loop run as fast
        // as the emulator instead of once per host frame.
        let woke = sleeper_toward(&mut executor, 1, None);
        // 1ms every 4 reads, so the wake is still ahead when the task goes to sleep.
        let reads = Cell::new(0u64);
        let slow = || {
            reads.set(reads.get() + 1);
            Instant::from_epoch_millis(reads.get() / 4)
        };
        executor.tick(slow).unwrap();
        assert!(!woke.load(Ordering::Relaxed));
    }

    #[test]
    fn test_tick_waits_for_the_pace_of_a_poll() {
        let mut executor = Executor::new();
        // net.wie.EventQueue waiting for a WIPI timer due at 10ms: it polls every 1ms, and the tick
        // must stay alive for the timer as it would for a sleep(10). Without the pace it is the
        // bare 1ms poll above, and the timer fires on the host's next frame.
        let woke = sleeper_toward(&mut executor, 1, Some(10));
        let reads = Cell::new(0u64);
        let slow = || {
            reads.set(reads.get() + 1);
            Instant::from_epoch_millis(reads.get() / 4)
        };
        executor.tick(slow).unwrap();
        assert!(woke.load(Ordering::Relaxed));
    }

    #[test]
    fn test_tick_ends_when_the_clock_is_frozen() {
        let mut executor = Executor::new();
        let woke = sleeper(&mut executor, 15);
        // A `TestClock` that nobody advances. Waiting for the wake would never return; the read cap
        // turns that hang into a failure instead of a stuck test run.
        let reads = Cell::new(0u64);
        let frozen = || {
            reads.set(reads.get() + 1);
            assert!(reads.get() < 10_000_000, "tick kept waiting on a clock that never moves");
            Instant::from_epoch_millis(5)
        };
        executor.tick(frozen).unwrap();
        assert!(!woke.load(Ordering::Relaxed));
    }

    #[test]
    fn test_failed_task_preserves_others() {
        let mut executor = Executor::new();

        executor.spawn(|| async { Err::<(), _>(WieError::FatalError("test error".into())) });

        let completed = Arc::new(AtomicBool::new(false));
        let completed_clone = completed.clone();
        executor.spawn(move || async move {
            YieldOnce(false).await;
            completed_clone.store(true, Ordering::Relaxed);
        });

        assert!(executor.tick(advancing_clock(0)).is_err());
        assert!(!completed.load(Ordering::Relaxed));

        executor.tick(advancing_clock(100)).unwrap();
        assert!(completed.load(Ordering::Relaxed));
    }

    #[test]
    fn test_failed_task_preserves_sleeping_tasks() {
        let mut executor = Executor::new();

        let completed = Arc::new(AtomicBool::new(false));
        let completed_clone = completed.clone();
        let executor_clone = executor.clone();
        executor.spawn(move || async move {
            executor_clone.sleep(Instant::from_epoch_millis(100));
            YieldOnce(false).await;
            completed_clone.store(true, Ordering::Relaxed);
        });

        executor.spawn(|| async { Err::<(), _>(WieError::FatalError("test error".into())) });

        assert!(executor.tick(advancing_clock(0)).is_err());
        assert!(!completed.load(Ordering::Relaxed));

        executor.tick(advancing_clock(50)).unwrap();
        assert!(!completed.load(Ordering::Relaxed));

        executor.tick(advancing_clock(200)).unwrap();
        assert!(completed.load(Ordering::Relaxed));
    }

    #[test]
    fn test_sleep_wakes_on_the_first_step_at_or_after_its_deadline() {
        let mut executor = Executor::new();

        // One clock for the executor (1ms per read) and the task (reads without stepping).
        let clock = Arc::new(AtomicU64::new(0));
        let slept = Arc::new(AtomicU64::new(u64::MAX));
        let woke = Arc::new(AtomicU64::new(u64::MAX));
        let (clock_task, slept_task, woke_task, executor_task) = (clock.clone(), slept.clone(), woke.clone(), executor.clone());
        executor.spawn(move || async move {
            slept_task.store(clock_task.load(Ordering::SeqCst), Ordering::SeqCst);
            SleepFuture::new(Instant::from_epoch_millis(clock_task.load(Ordering::SeqCst) + 20), &executor_task).await;
            woke_task.store(clock_task.load(Ordering::SeqCst), Ordering::SeqCst);
        });

        // A host that ticks back to back, as wie_validate does: each tick ends when every task
        // sleeps, and the next one starts at once. A wake held past its deadline — rounded to a
        // host frame, or waiting out a fixed slice as #291's getNextEvent did — shows up here.
        while woke.load(Ordering::SeqCst) == u64::MAX {
            let clock = clock.clone();
            executor
                .tick(move || Instant::from_epoch_millis(clock.fetch_add(1, Ordering::SeqCst)))
                .unwrap();
        }
        let late = woke.load(Ordering::SeqCst) - slept.load(Ordering::SeqCst);
        assert!((20..=22).contains(&late), "sleep(20) woke after {late}ms");
    }

    #[test]
    fn test_all_ok_tasks_complete() {
        let mut executor = Executor::new();

        let completed_a = Arc::new(AtomicBool::new(false));
        let completed_a_clone = completed_a.clone();
        executor.spawn(move || async move {
            completed_a_clone.store(true, Ordering::Relaxed);
        });

        let completed_b = Arc::new(AtomicBool::new(false));
        let completed_b_clone = completed_b.clone();
        executor.spawn(move || async move {
            YieldOnce(false).await;
            completed_b_clone.store(true, Ordering::Relaxed);
        });

        executor.tick(advancing_clock(0)).unwrap();

        assert!(completed_a.load(Ordering::Relaxed));
        assert!(completed_b.load(Ordering::Relaxed));
    }
}
