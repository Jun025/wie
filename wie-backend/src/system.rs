mod audio;
mod audio_formats;
mod event_queue;
mod file_system;
pub(crate) mod yield_wait;

use alloc::{borrow::ToOwned, boxed::Box, collections::BTreeMap, string::String, sync::Arc, vec::Vec};
use core::{
    future::{Future, poll_fn},
    pin::{Pin, pin},
    sync::atomic::{AtomicBool, AtomicU32, AtomicU64, Ordering},
};

use spin::{Mutex, MutexGuard, RwLock, RwLockWriteGuard};

use wie_util::Result;

use crate::{
    AsyncCallable,
    canvas::{Image, ImageBuffer},
    executor::{Executor, TICK_BUDGET_MS},
    fake_server::FakeNet,
    pacing::Pacing,
    platform::Platform,
    speed_clock::max_wait,
    task::{SleepFuture, YieldFuture},
    task_runner::TaskRunner,
    time::Instant,
    zip_index::ZipDirectory,
};

use self::{
    audio::Audio,
    event_queue::EventQueue,
    yield_wait::{GUESS_FROM, Guess},
};

pub use self::{
    audio_formats::{parse_tone_sequence, tone},
    event_queue::{Event, KeyCode},
    file_system::{FilesystemOverlay, normalize_guest_path},
};

// Cloned once per WIPI C call and per timer callback (the SVC handler's context and the KTF/LGT
// `*WIPICContext` each hold a `System`, and are cloned whole), so a clone is the executor's handle
// and one reference count — not a count per field and a copy of the two ids (docs/report/0654).
#[derive(Clone)]
pub struct System {
    executor: Executor,
    shared: Arc<Shared>,
}

struct Shared {
    pid: String,
    aid: String,
    platform: Arc<Box<dyn Platform>>,
    filesystem: FilesystemOverlay,
    event_queue: RwLock<EventQueue>,
    audio: RwLock<Audio>,
    task_runner: Arc<dyn TaskRunner>,
    random_state: RwLock<u32>,
    redraw_pending: AtomicBool,
    render_scale: AtomicU32,
    // (task, yields since that task last slept)
    yield_streak: Mutex<(u64, u32)>,
    pacing: Mutex<Pacing>,
    screen_compositor: Mutex<Option<ScreenCompositor>>,
    fake_net: Mutex<FakeNet>,
    resources: Mutex<BTreeMap<String, Arc<[u8]>>>,
    // (the jar the class path names, its directory once an entry has been asked for)
    class_path_jar: Mutex<(Option<String>, Option<Arc<ZipDirectory>>)>,
    // Guest method entries so far, every thread's together (`guest_method_entries`).
    guest_calls: Arc<AtomicU64>,
    // The task being polled, 0 for none, and what `guest_calls` is short of that task's own entries
    // by (`GuestThread`).
    running: AtomicU64,
    calls_base: AtomicU64,
    // By task: the threads that have yielded on a host that comes back for a wake (`guest_yield_wait`).
    guesses: Mutex<BTreeMap<u64, Guess>>,
}

type Spawned = Pin<Box<dyn Future<Output = Result<()>> + Send>>;

// A spawned task around each of its polls, so that what a guest thread did between two of its own
// yields is told from what the others did meanwhile: which task runs, and how many guest methods
// that one has entered. Counted here per poll rather than per entry — an entry costs one add.
struct GuestThread {
    shared: Arc<Shared>,
    id: u64,
    calls: u64,
}

impl GuestThread {
    fn resumed(&self) {
        let entered = self.shared.guest_calls.load(Ordering::Relaxed);
        self.shared.calls_base.store(self.calls.wrapping_sub(entered), Ordering::Relaxed);
        self.shared.running.store(self.id, Ordering::Relaxed);
    }

    fn suspended(&mut self) {
        self.calls = self.shared.running_calls();
        self.shared.running.store(0, Ordering::Relaxed);
    }
}

impl Drop for GuestThread {
    fn drop(&mut self) {
        self.shared.guesses.lock().remove(&self.id);
    }
}

impl Shared {
    // Guest method entries of the running task.
    fn running_calls(&self) -> u64 {
        self.guest_calls
            .load(Ordering::Relaxed)
            .wrapping_add(self.calls_base.load(Ordering::Relaxed))
    }
}

// A sleep this short is a poll, not a pace: one KTF title re-arms MC_knlSetTimer(1) every frame to
// mean "as soon as you can", and the MIDP event thread checks its queue every 1ms. Only a longer
// sleep keeps a tick alive; waiting on these too took that title from 36 to 93 frames/s — the
// game itself 2.6x faster — and spun every idle tick to its budget.
const POLL_SLEEP_MS: u64 = 1;

/// Draws a guest-native screen onto the Java screen image before the host presents it: the image
/// as it stands, and a writer onto the same pixels. Returns whether any native pixel went onto it.
pub type ScreenCompositor = Box<dyn FnMut(&dyn Image, &mut dyn ImageBuffer) -> bool + Send>;

impl System {
    pub fn new<T>(platform: Box<dyn Platform>, pid: &str, aid: &str, task_runner: T) -> Self
    where
        T: TaskRunner + 'static,
    {
        let audio_sink = platform.audio_sink();
        let platform = Arc::new(platform);

        Self {
            executor: Executor::new(),
            shared: Arc::new(Shared {
                pid: pid.to_owned(),
                aid: aid.to_owned(), // TODO create metadata dictionary or something
                // fork: files stay scoped by the aid. Upstream moved this to the pid; here that would
                // change the key every existing save is stored under (docs/report/0551 §8).
                filesystem: FilesystemOverlay::new(platform.clone(), aid),
                platform,
                event_queue: RwLock::new(EventQueue::new()),
                audio: RwLock::new(Audio::new(audio_sink)),
                task_runner: Arc::new(task_runner),
                random_state: RwLock::new(1),
                redraw_pending: AtomicBool::new(false),
                render_scale: AtomicU32::new(1),
                yield_streak: Mutex::new((0, 0)),
                pacing: Mutex::new(Pacing::default()),
                screen_compositor: Mutex::new(None),
                fake_net: Mutex::new(FakeNet::new(aid)),
                resources: Mutex::default(),
                class_path_jar: Mutex::default(),
                guest_calls: Arc::default(),
                running: AtomicU64::new(0),
                calls_base: AtomicU64::new(0),
                guesses: Mutex::default(),
            }),
        }
    }

    pub fn tick(&mut self) -> Result<()> {
        self.tick_for(TICK_BUDGET_MS)
    }

    pub fn tick_for(&mut self, budget_ms: u64) -> Result<()> {
        let platform = self.shared.platform.clone();
        let max_wait = platform.wake_margin_ms().map(|ms| max_wait(ms, platform.speed()));
        let result = if platform.in_wake_tick() {
            self.shared.pacing.lock().tick_resumed();
            self.executor.resume_tick(move || platform.now(), max_wait)
        } else {
            // What the frame before still holds: its tick ended on a wake the host never came back for.
            self.flush_redraw();
            self.executor.tick_for(move || platform.now(), budget_ms, max_wait)
        };
        // Only a host with a margin comes back for a wake.
        let wake = self.executor.next_wake().filter(|_| max_wait.is_some());
        let frame_over = {
            let mut pacing = self.shared.pacing.lock();
            pacing.tick_ended(self.executor.wants_cpu(), self.executor.next_due(), wake);
            pacing.wake().is_none()
        };
        if frame_over {
            self.flush_redraw();
        }
        result
    }

    /// A guest repaint. Its Redraw reaches the event queue at the end of the host frame's tick — one
    /// a frame, however often the guest asks. A tick that ends on a wake the host comes back for
    /// (`Pacing::wake`) is not that end; the last wake tick after it is. Handed on at each of them, a
    /// thread that repaints and sleeps 20ms was painted 1971 times in 20s at 2x, not the 1154 of a
    /// host that ticks once a frame: a game that moves in `paint()` ran that much faster for its host
    /// having opted in (docs/report/0556 §10).
    ///
    /// Unless a guest thread is spinning on Thread.yield first: a second yield
    /// from one thread with no sleep of its own between is a thread waiting for something, and
    /// 배틀몬스터's game thread waits for its paint that way (the tick end cost it a host frame per
    /// game frame: 13.9 -> 20fps of its 20). A single yield is left alone — 메이플스토리2007 yields
    /// once between repaint and sleep, and a paint started there delayed its sleep past a host frame.
    ///
    /// And unless the event thread's own key handler asked: that one goes on when the handler
    /// returns (`EventQueue::dispatch_event` in wie-midp).
    pub fn request_redraw(&self) {
        self.shared.redraw_pending.store(true, Ordering::Release);
        self.guest_asked_for_screen();
    }

    /// The running guest thread asked for the screen: it is at work, not waiting (`Guess::worked`).
    /// `request_redraw` says so itself. A host call that raises the host's own flag instead
    /// (`Screen::request_redraw` — SKVM `XDisplay.refresh`) says it here.
    pub fn guest_asked_for_screen(&self) {
        let task = self.shared.running.load(Ordering::Relaxed);
        // As `guest_clock_read`: only a thread that has yielded on a host with a wake is kept.
        if let Some(guess) = self.shared.guesses.lock().get_mut(&task) {
            guess.worked();
        }
    }

    /// See [`TaskRunner::others_preempted`].
    pub fn guest_others_preempted(&self) -> bool {
        self.shared.task_runner.others_preempted()
    }

    /// See [`TaskRunner::hold_others`].
    pub fn guest_hold_others(&self, on: bool) -> bool {
        self.shared.task_runner.hold_others(on)
    }

    pub fn guest_yielded(&self) {
        self.shared.pacing.lock().guest_yielded();
        let task = self.current_task_id();
        let spinning = {
            let mut streak = self.shared.yield_streak.lock();
            *streak = if streak.0 == task { (task, streak.1 + 1) } else { (task, 1) };
            streak.1 >= 2
        };
        if spinning {
            self.flush_redraw();
        }
    }

    /// The rest of a guest's `Thread.yield`, after `guest_yielded`: the executor's yield — or, on a
    /// host that comes back for a wake, a sleep until just short of where the loop this thread is
    /// waiting for a time in is guessed to end (`Guess`). That sleep is a paced one like the guest's
    /// own, so the tick ends on it and the host has its frame back; the yields it stands for were
    /// the tick's whole budget.
    pub async fn guest_yield_wait(&self) {
        let Some((task, until)) = self.guessed_end() else {
            return self.yield_now().await;
        };
        SleepFuture::new(Instant::from_epoch_millis(until), &self.executor).await;
        let now = self.shared.platform.now().raw();
        if let Some(guess) = self.shared.guesses.lock().get_mut(&task) {
            guess.woken(now);
        }
    }

    fn guessed_end(&self) -> Option<(u64, u64)> {
        // Any other host waits for the sleep inside the tick: nothing handed back, and a guess to be wrong.
        self.shared.platform.wake_margin_ms()?;
        let task = self.shared.running.load(Ordering::Relaxed);
        let (step, calls) = (self.executor.step_started().raw(), self.shared.running_calls());
        // What the tick is alive to give the event thread goes first — the repaint this thread's
        // yields hand on (`guest_yielded`), a key from the host. The event thread looks at its queue
        // every millisecond of a tick, and a tick this thread sleeps out of ends before it does:
        // the paint was the next host frame's, one frame later on the screen every time, and a
        // title that waits for its paint lost its frames to it (`request_redraw`).
        let held = self.redraw_requested() || !self.shared.event_queue.read().is_empty();
        let mut guesses = self.shared.guesses.lock();
        let guess = guesses.entry(task).or_insert_with(|| Guess::new(GUESS_FROM));
        Some((task, guess.yielded(step, calls, held)?))
    }

    /// A guest read the clock, as `now`: a turn of a loop that waits for a time does (`Guess`).
    pub fn guest_clock_read(&self, now: u64) {
        let task = self.shared.running.load(Ordering::Relaxed);
        // Only a thread that has yielded on a host with a wake is kept: none anywhere else.
        if let Some(guess) = self.shared.guesses.lock().get_mut(&task) {
            guess.clock_read(now);
        }
    }

    /// Where a JVM counts each guest method it enters: what tells a thread at work from one waiting.
    pub fn guest_method_entries(&self) -> Arc<AtomicU64> {
        self.shared.guest_calls.clone()
    }

    pub fn guest_slept(&self) {
        let task = self.current_task_id();
        let mut streak = self.shared.yield_streak.lock();
        if streak.0 == task {
            streak.1 = 0;
        }
    }

    /// Whether a guest repaint is waiting to be handed on (`request_redraw`).
    pub fn redraw_requested(&self) -> bool {
        self.shared.redraw_pending.load(Ordering::Acquire)
    }

    pub fn flush_redraw(&self) {
        if self.shared.redraw_pending.swap(false, Ordering::AcqRel) {
            self.event_queue().push(Event::Redraw);
        }
    }

    /// A guest `Thread.sleep`: records how late it woke (`Pacing`).
    pub async fn guest_sleep(&self, timeout: u64) {
        self.guest_slept();
        let now = self.shared.platform.now();
        self.sleep_from(now, timeout).await;
        let late = self.shared.platform.now().raw().saturating_sub((now + timeout).raw());
        self.shared.pacing.lock().guest_slept(timeout, late);
    }

    pub fn pacing(&self) -> MutexGuard<'_, Pacing> {
        self.shared.pacing.lock()
    }

    pub fn spawn<C>(&self, callable: C)
    where
        C: AsyncCallable<Result<()>> + 'static + Send,
    {
        self.spawn_task(Box::new(move || Box::pin(callable.call())));
    }

    // `spawn` for every callable at once: the task around the caller's future is one function here,
    // not a copy of it per caller.
    fn spawn_task(&self, start: Box<dyn FnOnce() -> Spawned + Send>) {
        let runner_clone = self.shared.task_runner.clone();
        let (executor, shared) = (self.executor.clone(), self.shared.clone());
        self.executor.spawn(async move || {
            let id = executor.current_task_id();
            drop(executor);
            let mut thread = GuestThread { shared, id, calls: 0 };
            let mut task = pin!(runner_clone.run(start()));
            poll_fn(|context| {
                thread.resumed();
                let poll = task.as_mut().poll(context);
                thread.suspended();
                poll
            })
            .await
        });
    }

    pub fn sleep(&self, timeout: u64) -> SleepFuture {
        self.sleep_from(self.shared.platform.now(), timeout)
    }

    // The deadline counts from the call (upstream #1491), read by the caller as `now`.
    fn sleep_from(&self, now: Instant, timeout: u64) -> SleepFuture {
        let until = now + timeout;
        if timeout > POLL_SLEEP_MS {
            SleepFuture::new(until, &self.executor)
        } else {
            SleepFuture::toward(until, None, &self.executor)
        }
    }

    /// `sleep(timeout)` on behalf of a wake at `pace`: the tick stays alive for `pace` as it would
    /// for a sleep that long, so a thread that polls every millisecond for a timer due at `pace`
    /// still runs it on time rather than on the host's next frame.
    pub fn sleep_toward(&self, timeout: u64, pace: Instant) -> SleepFuture {
        self.poll_until(self.shared.platform.now() + timeout, Some(pace), Some(pace))
    }

    /// A poll that sleeps until `until` and keeps a tick alive only for `pace` (`sleep_toward`), for
    /// a caller that has just read the clock: `sleep(1)` would read it again for the deadline.
    /// `work`: when the caller next has something to do — its polls before then find nothing, `None`
    /// until an event comes. A tick that ends on a wake for the host to come back for
    /// (`Platform::wake_margin_ms`) skips those polls, and only those: with work before that wake it
    /// waits itself, as on a host without a margin.
    pub fn poll_until(&self, until: Instant, pace: Option<Instant>, work: Option<Instant>) -> SleepFuture {
        SleepFuture::idle_toward(until, pace, work.unwrap_or(Instant::from_epoch_millis(u64::MAX)), &self.executor)
    }

    /// The event thread's look at its queue, one `POLL_SLEEP_MS` after the step it runs in started,
    /// keeping a tick alive only for `pace` (`sleep_toward`). Not counted from the call as a guest's
    /// sleep is (`sleep_from`): nobody asked for this wait, and a thread that has just spent its
    /// step painting has been away from its queue for longer already. Counted from the paint's end,
    /// a game thread spinning on `Thread.yield` until its paint lands spun 1ms more per frame before
    /// its next repaint was looked at (b42e4242866b: 387 -> 329 paints/s).
    /// `work` as in `poll_until`.
    pub fn poll(&self, pace: Option<Instant>, work: Option<Instant>) -> SleepFuture {
        self.poll_until(self.executor.step_started() + POLL_SLEEP_MS, pace, work)
    }

    pub fn current_task_id(&self) -> u64 {
        self.executor.current_task_id()
    }

    pub fn yield_now(&self) -> YieldFuture {
        YieldFuture::new()
    }

    /// Unified filesystem view. Reads consult the persistent platform
    /// backend first and fall back to the in-memory virtual layer loaded
    /// from archives; writes always hit the platform backend.
    pub fn filesystem(&self) -> &FilesystemOverlay {
        &self.shared.filesystem
    }

    pub fn pid(&self) -> &str {
        &self.shared.pid
    }

    pub fn aid(&self) -> &str {
        &self.shared.aid
    }

    pub fn random_state(&self) -> u32 {
        *self.shared.random_state.read()
    }

    pub fn set_random_state(&self, random_state: u32) {
        *self.shared.random_state.write() = random_state;
    }

    pub fn platform(&self) -> &dyn Platform {
        self.shared.platform.as_ref().as_ref()
    }

    /// The program exits: none of its threads runs again (see [`Executor::halt`]), then the host
    /// is told. Every guest exit path goes through here, not `platform().exit()` directly.
    pub fn exit(&self) {
        self.executor.halt();
        self.shared.platform.exit();
    }

    /// [`exit`](Self::exit) from a guest thread, which then never returns to the guest either.
    /// `halt` stops the other threads but cannot stop the one that called, and that one goes on
    /// until it next yields: d3e3b16cefd0 calls `notifyDestroyed` from its game loop,
    /// returns into the loop, and dies reading the field its `destroyApp` just nulled.
    pub async fn exit_from_guest<T>(&self) -> T {
        self.exit();
        core::future::pending().await
    }

    /// The in-engine stand-ins for this title's dead servers (`fake_server`).
    pub fn fake_net(&self) -> MutexGuard<'_, FakeNet> {
        self.shared.fake_net.lock()
    }

    /// Jar resources this instance has read by name — filled by `wie_jvm_support::JvmSupport::read_resource`.
    /// It lives here because a `System` is the one thing every method of one game shares and no other game does.
    pub fn resources(&self) -> MutexGuard<'_, BTreeMap<String, Arc<[u8]>>> {
        self.shared.resources.lock()
    }

    /// Names the jar this instance's class path holds (`JvmSupport::new_jvm`): the one `jar_resource` reads.
    pub fn set_class_path_jar(&self, name: &str) {
        *self.shared.class_path_jar.lock() = (Some(name.to_owned()), None);
    }

    /// The entry `name` of the class path's jar, as the system class loader's `getResourceAsStream`
    /// gives it read to the end; `Some(None)` where the loader finds none. Here that is one inflate.
    /// The loader builds a `URL` and a `JarURLConnection` in the interpreter to find the entry and
    /// again to open it, and its bytes then cross Java `read` calls: host code asking it for a jar
    /// entry was 28 to 33% of the CPU three LGT titles spent to their first frame and about half of
    /// two KTF titles' (docs/report/0664).
    ///
    /// `None` is «ask the loader»: no jar was named, a file stored since has the jar's name, the jar
    /// is not a zip, or the entry's data does not read — the loader answers those as it always has.
    pub async fn jar_resource(&self, name: &str) -> Option<Option<Vec<u8>>> {
        self.class_path_jar(name, |directory, read_at| match directory.read(name, read_at) {
            Some(data) => data.map(Some),
            None => Some(None),
        })
        .await
    }

    /// How long `jar_resource(name)` is, from the jar's directory: nothing is inflated to say it.
    pub async fn jar_resource_size(&self, name: &str) -> Option<Option<usize>> {
        self.class_path_jar(name, |directory, read_at| Some(directory.size(name, read_at).map(|size| size as usize)))
            .await
    }

    async fn class_path_jar<T>(
        &self,
        name: &str,
        answer: impl FnOnce(&ZipDirectory, &dyn Fn(usize, &mut [u8]) -> bool) -> Option<Option<T>>,
    ) -> Option<Option<T>> {
        let jar_name = self.shared.class_path_jar.lock().0.clone()?;
        // A class loader's names carry no leading '/': the loader finds none under one that does.
        if name.starts_with('/') {
            return Some(None);
        }
        self.filesystem()
            .shipped(&jar_name, |jar| {
                let read_at = |offset: usize, out: &mut [u8]| {
                    let bytes = offset.checked_add(out.len()).and_then(|end| jar.get(offset..end));
                    bytes.map(|bytes| out.copy_from_slice(bytes)).is_some()
                };
                // The shipped files are mounted before the title starts and not again, so the directory
                // read at the first entry is this jar's for good; the length is a check on that, not the reason.
                let mut kept = self.shared.class_path_jar.lock();
                let directory = match &kept.1 {
                    Some(directory) if directory.archive_len() == jar.len() as u64 => directory.clone(),
                    _ => kept.1.insert(Arc::new(ZipDirectory::new(jar.len() as u64, &read_at)?)).clone(),
                };
                drop(kept);

                answer(&directory, &read_at)
            })
            .await?
    }

    pub fn audio(&self) -> RwLockWriteGuard<'_, Audio> {
        self.shared.audio.write()
    }

    pub fn event_queue(&self) -> RwLockWriteGuard<'_, EventQueue> {
        self.shared.event_queue.write()
    }

    /// Break the reference cycles through this system so the emulator owning it can be freed:
    /// its tasks and the screen compositor capture clones of the system and the core.
    pub fn teardown(&self) {
        self.executor.clear();
        let compositor = self.shared.screen_compositor.lock().take();
        drop(compositor);
    }

    /// How many pixels of the host screen a unit of the title's own coordinates is, each way. 1 for every
    /// title but one whose loader set it (wie-j2me, on `Otterpebble-Render-Scale`): there the host screen is
    /// that many times the size the title is told, and `canvas::ScaledCanvas` draws on it.
    pub fn render_scale(&self) -> u32 {
        self.shared.render_scale.load(Ordering::Relaxed)
    }

    /// For a loader, before the title runs: the screen it has resized is `scale` times the title's.
    pub fn set_render_scale(&self, scale: u32) {
        self.shared.render_scale.store(scale.max(1), Ordering::Relaxed);
    }

    pub fn set_screen_compositor(&self, compositor: ScreenCompositor) {
        *self.shared.screen_compositor.lock() = Some(compositor);
    }

    pub fn has_screen_compositor(&self) -> bool {
        self.shared.screen_compositor.lock().is_some()
    }

    pub fn compose_screen(&self, current: &dyn Image, target: &mut dyn ImageBuffer) -> bool {
        self.shared
            .screen_compositor
            .lock()
            .as_mut()
            .is_some_and(|compositor| compositor(current, target))
    }
}
