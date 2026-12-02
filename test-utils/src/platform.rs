use alloc::{
    boxed::Box,
    string::{String, ToString},
    sync::Arc,
    vec::Vec,
};
use core::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, AtomicUsize, Ordering};

use hashbrown::HashMap;
use spin::Mutex;
use wie_backend::{AudioCommand, AudioSink, Database, DatabaseRepository, Filesystem, Font, Instant, Platform, RecordId, Screen, canvas::Image};
use wie_util::Result;

use crate::filesystem::MemoryFilesystem;

static TEST_EPOCH: AtomicU64 = AtomicU64::new(0);

#[derive(Clone, Default)]
pub struct TestClock {
    // (ms, µs past it): a step can be shorter than the millisecond the engine reads, and the
    // millisecond stays the stored unit so any u64 epoch still fits
    epoch: Arc<Mutex<(u64, u64)>>,
    step_micros: u64,
}

impl TestClock {
    pub fn new() -> Self {
        Self::default()
    }

    /// A clock that moves `millis` forward on every read, so elapsed time counts the engine's
    /// clock reads, not the host's speed: a run is the same run on a loaded CI box and an idle one.
    pub fn stepping(millis: u64) -> Self {
        Self::stepping_micros(millis * 1000)
    }

    /// `stepping` below a millisecond: for a test where guest work between waits must cost less
    /// than the waits themselves.
    pub fn stepping_micros(micros: u64) -> Self {
        Self {
            step_micros: micros,
            ..Self::default()
        }
    }

    pub fn set(&self, epoch_millis: u64) {
        *self.epoch.lock() = (epoch_millis, 0);
    }

    /// The current time, without the step a platform read takes.
    pub fn peek(&self) -> u64 {
        self.epoch.lock().0
    }

    pub fn advance(&self, millis: u64) {
        self.epoch.lock().0 += millis;
    }

    fn read(&self) -> u64 {
        let mut epoch = self.epoch.lock();
        let now = epoch.0;
        let micros = epoch.1 + self.step_micros;
        *epoch = (now + micros / 1000, micros % 1000);
        now
    }
}

pub enum TestPlatformEvent {
    Stdout(Vec<u8>),
    Exit,
}

/// Has a COMPLETE `<prefix><value>\n` line arrived in a guest's accumulated stdout?
///
/// This is the loop-exit predicate for a test that ticks an emulator until the
/// guest prints something, and it lives here — beside the [`TestPlatformEvent::Stdout`]
/// buffer it reads — because **two tests wrote it independently and both wrote it
/// wrong**, in a way that reads as an engine regression rather than as a test bug.
///
/// The naive `seen.contains("key:")` is already true while the buffer holds only
/// `"res:9:602\nkey:"`: a guest emits the prefix and the digits in **separate
/// writes**, so breaking on the prefix asserts on a truncated line and reports a
/// value still in flight as a broken host API. Measured cost: `test_key_reach`
/// failed that way on the 2026-09-16 upstream base and the round recorded "real
/// behaviour regression (candidate = WIPI keycode mapping)" in four permanent
/// places before the one-line exit condition was found. `test_resource_reach`
/// carried the identical defect silently — it passed on the pre-swap base only
/// because that write happened to land in one piece, so the predicate was always
/// the race and pulling the base merely exposed it.
///
/// Waiting for the terminating newline is what makes it deterministic. A guest
/// that prints an error outcome on the same line (`res:err`) is caught too, so a
/// caller can still tell "the call failed" from "the call never happened".
///
/// It is a predicate and not a wait-loop on purpose: the tick budget, what to do
/// on exhaustion, and the assertion text are per-test, and only this one line was
/// ever duplicated.
pub fn guest_line_complete(seen: &str, prefix: &str) -> bool {
    seen.split(prefix).nth(1).is_some_and(|tail| tail.contains('\n'))
}

pub struct TestPlatform {
    screen: TestScreen,
    event_handler: Option<Box<dyn Fn(TestPlatformEvent) + Sync + Send>>,
    audio_handler: Option<Arc<dyn Fn(AudioCommand) + Sync + Send>>,
    fs: Arc<MemoryFilesystem>,
    db: Arc<MemoryDatabaseRepository>,
    font: Font,
    clock: Option<TestClock>,
    audio_log: Arc<Mutex<Vec<AudioCommand>>>,
    speed: f64,
    wake_margin_ms: Option<u64>,
    in_wake_tick: Arc<AtomicBool>,
}

impl Default for TestPlatform {
    fn default() -> Self {
        Self::new()
    }
}

impl TestPlatform {
    pub fn new() -> Self {
        Self {
            screen: TestScreen::default(),
            event_handler: None,
            audio_handler: None,
            fs: Arc::new(MemoryFilesystem::default()),
            db: Arc::new(MemoryDatabaseRepository::default()),
            font: Font::try_from_static(include_bytes!("../../assets/neodgm.ttf")).unwrap(),
            clock: None,
            audio_log: Arc::default(),
            speed: 1.0,
            wake_margin_ms: None,
            in_wake_tick: Arc::default(),
        }
    }

    pub fn with_event_handler<T>(event_handler: T) -> Self
    where
        T: Fn(TestPlatformEvent) + Sync + Send + 'static,
    {
        Self {
            screen: TestScreen::default(),
            event_handler: Some(Box::new(event_handler)),
            audio_handler: None,
            fs: Arc::new(MemoryFilesystem::default()),
            db: Arc::new(MemoryDatabaseRepository::default()),
            font: Font::try_from_static(include_bytes!("../../assets/neodgm.ttf")).unwrap(),
            clock: None,
            audio_log: Arc::default(),
            speed: 1.0,
            wake_margin_ms: None,
            in_wake_tick: Arc::default(),
        }
    }

    pub fn with_clock(clock: TestClock) -> Self {
        Self {
            screen: TestScreen::default(),
            event_handler: None,
            audio_handler: None,
            fs: Arc::new(MemoryFilesystem::default()),
            db: Arc::new(MemoryDatabaseRepository::default()),
            font: Font::try_from_static(include_bytes!("../../assets/neodgm.ttf")).unwrap(),
            clock: Some(clock),
            audio_log: Arc::default(),
            speed: 1.0,
            wake_margin_ms: None,
            in_wake_tick: Arc::default(),
        }
    }

    pub fn with_audio_handler<T>(mut self, audio_handler: T) -> Self
    where
        T: Fn(AudioCommand) + Sync + Send + 'static,
    {
        self.audio_handler = Some(Arc::new(audio_handler));
        self
    }

    pub fn with_paint_handler<T>(paint_handler: T) -> Self
    where
        T: Fn(&dyn Image) + Sync + Send + 'static,
    {
        Self {
            screen: TestScreen {
                paint_handler: Some(Box::new(paint_handler)),
                ..TestScreen::default()
            },
            ..Self::new()
        }
    }
}

impl TestPlatform {
    /// `handler` runs on every composed frame, whichever constructor made the platform.
    pub fn on_paint<T>(mut self, handler: T) -> Self
    where
        T: Fn(&dyn Image) + Sync + Send + 'static,
    {
        self.screen.paint_handler = Some(Box::new(handler));
        self
    }

    /// The play speed `Platform::speed` reports (1.0 otherwise). The clock is not sped up.
    pub fn with_speed(mut self, speed: f64) -> Self {
        self.speed = speed;
        self
    }

    /// A host that wakes the guest itself: `Platform::wake_margin_ms` reports `margin_ms`, and the
    /// flag returned by [`Self::wake_tick_flag`] says which of its ticks are wake ticks.
    pub fn with_wake_margin(mut self, margin_ms: u64) -> Self {
        self.wake_margin_ms = Some(margin_ms);
        self
    }

    /// What `Platform::in_wake_tick` reports: set it around a tick that is the host's wake tick.
    /// Take this BEFORE boxing the platform.
    pub fn wake_tick_flag(&self) -> Arc<AtomicBool> {
        self.in_wake_tick.clone()
    }

    /// Every command the guest sent the audio sink, in order. Take this BEFORE boxing the
    /// platform, like [`Self::paint_counter`] — it is how a test asserts that a guest-facing
    /// audio API actually reaches the sink rather than returning quietly.
    pub fn audio_log(&self) -> Arc<Mutex<Vec<AudioCommand>>> {
        self.audio_log.clone()
    }

    /// Frames the guest actually composed — the positive half of a boot assertion.
    /// Take these BEFORE boxing the platform; the emulator consumes the value.
    pub fn paint_counter(&self) -> Arc<AtomicUsize> {
        self.screen.counter()
    }

    /// Set when the core has a frame ready. The caller must reply with
    /// `Event::Redraw`, or no paint ever happens (see `TestScreen`).
    pub fn redraw_flag(&self) -> Arc<AtomicBool> {
        self.screen.redraw_flag()
    }
}

impl Platform for TestPlatform {
    fn font(&self) -> &Font {
        &self.font
    }

    fn screen(&self) -> &dyn Screen {
        &self.screen
    }

    fn now(&self) -> Instant {
        if let Some(clock) = &self.clock {
            return Instant::from_epoch_millis(clock.read());
        }

        let epoch = TEST_EPOCH.fetch_add(8, Ordering::SeqCst);
        Instant::from_epoch_millis(epoch) // TODO
    }

    fn speed(&self) -> f64 {
        self.speed
    }

    fn wake_margin_ms(&self) -> Option<u64> {
        self.wake_margin_ms
    }

    fn in_wake_tick(&self) -> bool {
        self.in_wake_tick.load(Ordering::SeqCst)
    }

    fn database_repository(&self) -> &dyn DatabaseRepository {
        self.db.as_ref()
    }

    fn filesystem(&self) -> &dyn Filesystem {
        self.fs.as_ref()
    }

    fn audio_sink(&self) -> Box<dyn AudioSink> {
        Box::new(TestAudioSink(self.audio_log.clone(), self.audio_handler.clone()))
    }

    fn write_stdout(&self, buf: &[u8]) {
        if let Some(event_handler) = &self.event_handler {
            (event_handler)(TestPlatformEvent::Stdout(buf.to_vec()))
        }
    }

    fn write_stderr(&self, _buf: &[u8]) {}

    fn exit(&self) {
        if let Some(event_handler) = &self.event_handler {
            (event_handler)(TestPlatformEvent::Exit);
        }
    }

    fn vibrate(&self, _duration_ms: u64, _intensity: u8) {}
}

type DatabaseKey = (String, String);
type DatabaseStore = HashMap<DatabaseKey, HashMap<RecordId, Vec<u8>>>;

#[derive(Default)]
struct MemoryDatabaseRepository {
    store: Arc<Mutex<DatabaseStore>>,
}

#[async_trait::async_trait]
impl DatabaseRepository for MemoryDatabaseRepository {
    async fn create(&self, name: &str, app_id: &str) {
        self.store.lock().entry((app_id.to_string(), name.to_string())).or_default();
    }

    // fork: `open` creates, as every host of ours does (`DatabaseRepository::open`).
    async fn open(&self, name: &str, app_id: &str) -> Box<dyn Database> {
        self.create(name, app_id).await;
        Box::new(MemoryDatabase {
            store: self.store.clone(),
            key: (app_id.to_string(), name.to_string()),
        })
    }

    async fn exists(&self, name: &str, app_id: &str) -> bool {
        self.store.lock().contains_key(&(app_id.to_string(), name.to_string()))
    }

    async fn delete(&self, name: &str, app_id: &str) -> bool {
        self.store.lock().remove(&(app_id.to_string(), name.to_string())).is_some()
    }

    async fn usage(&self, app_id: &str) -> u64 {
        self.store
            .lock()
            .iter()
            .filter(|((record_app_id, _), _)| record_app_id == app_id)
            .flat_map(|(_, records)| records.values())
            .map(|record| record.len() as u64)
            .sum()
    }
}

struct MemoryDatabase {
    store: Arc<Mutex<DatabaseStore>>,
    key: DatabaseKey,
}

#[async_trait::async_trait]
impl Database for MemoryDatabase {
    async fn next_id(&self) -> RecordId {
        let store = self.store.lock();
        let records = store.get(&self.key);
        let mut id = 1;
        while records.is_some_and(|records| records.contains_key(&id)) {
            id += 1;
        }
        id
    }

    async fn add(&mut self, data: &[u8]) -> RecordId {
        let id = self.next_id().await;
        self.set(id, data).await;
        id
    }

    async fn get(&self, id: RecordId) -> Option<Vec<u8>> {
        self.store.lock().get(&self.key)?.get(&id).cloned()
    }

    async fn set(&mut self, id: RecordId, data: &[u8]) -> bool {
        let mut store = self.store.lock();
        store.entry(self.key.clone()).or_default().insert(id, data.to_vec());
        true
    }

    async fn delete(&mut self, id: RecordId) -> bool {
        self.store.lock().get_mut(&self.key).is_some_and(|records| records.remove(&id).is_some())
    }

    async fn get_record_ids(&self) -> Vec<RecordId> {
        self.store
            .lock()
            .get(&self.key)
            .map(|records| records.keys().copied().collect())
            .unwrap_or_default()
    }
}

pub struct TestAudioSink(Arc<Mutex<Vec<AudioCommand>>>, Option<Arc<dyn Fn(AudioCommand) + Sync + Send>>);

impl AudioSink for TestAudioSink {
    fn send(&self, command: AudioCommand) {
        if let Some(handler) = &self.1 {
            handler(command.clone());
        }
        self.0.lock().push(command);
    }
}

type PaintHandler = dyn Fn(&dyn Image) + Sync + Send;

impl Default for TestScreen {
    fn default() -> Self {
        Self {
            paints: Default::default(),
            redraw_requested: Default::default(),
            width: AtomicU32::new(320),
            height: AtomicU32::new(240),
            paint_handler: None,
        }
    }
}

/// Counts `paint` calls so a headless test can assert the guest actually reached
/// the screen, not merely that nothing threw.
///
/// Why a count and not a framebuffer: the pixel question already has an owner —
/// the browser round-trip asserts real canvas pixels. What `cargo test --all`
/// could not answer at all was the coarser one, "did a frame ever get composed",
/// and that is exactly the axis a J2ME guest lost on 2026-09-04 (four gates green
/// while the guest died with NoClassDefFoundError before the first paint).
/// Records the two screen signals a headless test needs, so it can assert the
/// guest reached the screen instead of merely "nothing threw".
///
/// ★The redraw flag is load-bearing, not bookkeeping: painting is a REQUEST/REPLY
/// loop. The core calls `request_redraw()` when it has a frame ready and only
/// composes (`Screen::paint`) once the host feeds an `Event::Redraw` back. A test
/// that ticks without replaying that reply never sees a paint — measured here
/// first (0 paints in 10,000 ticks) before this flag existed. `wie_validate` runs
/// exactly this loop (`wie_cli/src/bin/wie_validate.rs`, "faithfully reproduce the
/// windowed flow"); this is the same shape, not a new one.
///
/// The pixel question stays with the browser round-trip, which asserts real canvas
/// pixels. What this answers is the coarser one: was a frame ever composed.
pub struct TestScreen {
    paints: Arc<AtomicUsize>,
    redraw_requested: Arc<AtomicBool>,
    width: AtomicU32,
    height: AtomicU32,
    paint_handler: Option<Box<PaintHandler>>,
}

impl TestScreen {
    /// Shared handles, so a caller can keep observing after the platform has been
    /// boxed and handed to the emulator (which takes it by value).
    pub fn counter(&self) -> Arc<AtomicUsize> {
        self.paints.clone()
    }

    pub fn redraw_flag(&self) -> Arc<AtomicBool> {
        self.redraw_requested.clone()
    }
}

impl Screen for TestScreen {
    fn resize(&self, width: u32, height: u32) -> Result<()> {
        self.width.store(width, Ordering::SeqCst);
        self.height.store(height, Ordering::SeqCst);

        Ok(())
    }

    fn request_redraw(&self) -> Result<()> {
        self.redraw_requested.store(true, Ordering::SeqCst);
        Ok(())
    }

    fn paint(&self, image: &dyn Image) {
        if let Some(handler) = &self.paint_handler {
            handler(image);
        }
        self.paints.fetch_add(1, Ordering::SeqCst);
    }

    fn width(&self) -> u32 {
        self.width.load(Ordering::SeqCst)
    }

    fn height(&self) -> u32 {
        self.height.load(Ordering::SeqCst)
    }
}
