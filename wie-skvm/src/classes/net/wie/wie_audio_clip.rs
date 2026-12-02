use alloc::{vec, vec::Vec};

use jvm::{Array, ClassInstanceRef, JavaError, Jvm, Result as JvmResult};
use jvm_class_proto::{JavaFieldProto, JavaMethodProto};
use jvm_types::{ClassAccessFlags, FieldAccessFlags, MethodAccessFlags};
use rustjava_runtime::classes::java::lang::String;

use wie_jvm_support::{WieJavaClassProto, WieJvmContext};

// class net.wie.WieAudioClip
//
// Every clip SKT titles hand this class is SMAF: measured 2026-09-27 over 5 SKVM titles (더팜1,
// 웰루시아, 고래사냥2, 아슬아슬타워쿤, 노리타이쿤), all 41 `open` payloads start with `MMMD` and
// `AudioSystem.getAudioClip` is always called with "mmf". So the clip rides the same
// `Audio::load_smaf` path WIPI-C `MC_mdaClipPutData` and MIDP's `SmafPlayer` use. Until then
// every method was a stub and SKT titles sent the audio sink nothing at all.
//
// One clip is opened many times (더팜1: one `<init>`, 20 `open`s), so `open` releases the
// previous handle. `audioHandle` stores handle + 1 so that 0 means "nothing loaded" — handle 0 is
// a real handle. `pause`/`resume` have no position to keep (the sink has no seek): `pause` stops
// and `resume` restarts from the top with the mode the clip was last started in.
//
// `close` does NOT stop the sound. 더팜1 plays every effect as `open` → `play` → `close`, and
// stopping there made all of them silent (measured in the browser: each `play` followed by a
// `stop` in the same instant, output RMS 0). So `close` only retires the clip — later `play`s
// are ignored — and the handle is released by the next `open`, which also bounds what stays
// loaded to one handle per clip. `stop`/`pause` on a closed clip are ignored too: 드래곤나이트EX
// calls `play` → `close` → `stop` within 66 µs (measured 2026-09-27), so a `stop` that reached a
// closed clip's sound would cut its effects the way stopping in `close` cut 더팜1's.
//
// That leaves a loop whose clip was closed with nothing that can stop it except `open` on that
// same object. 사고뭉치트윈스 starts its music on one clip (`open` → `loop` → `close`), calls
// `stop` on it (ignored, closed), then plays the next song from a NEW clip — and the first song
// kept looping under the second (measured: `loop_overlaps` 1, the only one in 50 SKT titles).
// So a loop start stops every loop left behind by a closed clip (`orphanLoops`). Loops of clips
// that are still open are left alone — the game can still stop those itself.
//
// `loop` on a clip that is already looping does not start it again: 나이트메이커 calls it every
// frame, and restarting there sent 86,769 plays in 60 s, each cutting the music back to its first
// note. On a sound thread `loop` then does not return until something ends the loop (see `loop`).
pub struct WieAudioClip;

impl WieAudioClip {
    pub fn as_proto() -> WieJavaClassProto {
        WieJavaClassProto {
            name: "net/wie/WieAudioClip",
            parent_class: Some("java/lang/Object"),
            interfaces: vec!["com/skt/m/AudioClip"],
            methods: vec![
                JavaMethodProto::new("<init>", "(Ljava/lang/String;)V", Self::init, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("open", "([BII)V", Self::open, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("close", "()V", Self::close, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("loop", "()V", Self::r#loop, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("pause", "()V", Self::pause, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("play", "()V", Self::play, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("resume", "()V", Self::resume, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("stop", "()V", Self::stop, MethodAccessFlags::PUBLIC),
            ],
            fields: vec![
                JavaFieldProto::new("audioHandle", "I", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("repeat", "Z", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("paused", "Z", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("closed", "Z", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("looping", "Z", FieldAccessFlags::PRIVATE),
                // Host ms at which the last one-shot play() runs out; 0 = none sounding.
                JavaFieldProto::new("soundingUntil", "J", FieldAccessFlags::PRIVATE),
                // A play() on a sound thread is waiting for this clip to run out; and stop()/close()
                // ended that wait (see `play`).
                JavaFieldProto::new("blocking", "Z", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("userStopped", "Z", FieldAccessFlags::PRIVATE),
                // Handles (+ 1, like `audioHandle`) of loops whose clip was closed mid-loop.
                JavaFieldProto::new("orphanLoops", "[I", FieldAccessFlags::PRIVATE | FieldAccessFlags::STATIC),
            ],
            access_flags: ClassAccessFlags::PUBLIC,
        }
    }

    async fn init(jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>, name: ClassInstanceRef<String>) -> JvmResult<()> {
        tracing::debug!("net.wie.WieAudioClip::<init>({this:?}, {name:?})");

        let _: () = jvm.invoke_special(&this, "java/lang/Object", "<init>", "()V", ()).await?;

        Ok(())
    }

    async fn open(
        jvm: &Jvm,
        context: &mut WieJvmContext,
        mut this: ClassInstanceRef<Self>,
        data: ClassInstanceRef<Array<i8>>,
        offset: i32,
        buffer_size: i32,
    ) -> JvmResult<()> {
        tracing::debug!("net.wie.WieAudioClip::open({this:?}, {data:?}, {offset}, {buffer_size})");

        if data.is_null() {
            return Err(jvm.exception("java/lang/NullPointerException", "data is null").await);
        }

        let array_length = jvm.array_length(&data).await?;
        if offset < 0 || buffer_size < 0 || (offset as usize).checked_add(buffer_size as usize).is_none_or(|end| end > array_length) {
            return Err(jvm
                .exception("java/lang/ArrayIndexOutOfBoundsException", "Invalid offset or length")
                .await);
        }

        let bytes: Vec<i8> = jvm.load_array(&data, offset as usize, buffer_size as usize).await?;
        let bytes: Vec<u8> = bytes.into_iter().map(|byte| byte as u8).collect();
        // Loaded before the previous handle goes, so the same song opened again is not decoded
        // again (`Audio::load_smaf` shares what a live handle holds): c6cadf75c454 opens its
        // music 992 times in 60 s, 5 different clips in all (docs/report/0619 §2).
        let loaded = context.system().audio().load_smaf(&bytes);

        Self::release(jvm, context, &mut this).await?;
        jvm.put_field(&mut this, "net/wie/WieAudioClip", "closed", "Z", false).await?;

        match loaded {
            Ok(handle) => {
                jvm.put_field(&mut this, "net/wie/WieAudioClip", "audioHandle", "I", handle as i32 + 1)
                    .await?
            }
            Err(error) => tracing::error!("net.wie.WieAudioClip::open: failed to load audio: {error:?}"),
        }

        Ok(())
    }

    /// The loaded handle, or `None` if nothing is loaded or the clip was closed.
    async fn handle(jvm: &Jvm, this: &ClassInstanceRef<Self>) -> JvmResult<Option<u32>> {
        let closed: bool = jvm.get_field(this, "net/wie/WieAudioClip", "closed", "Z").await?;
        if closed {
            return Ok(None);
        }

        Self::loaded(jvm, this).await
    }

    async fn loaded(jvm: &Jvm, this: &ClassInstanceRef<Self>) -> JvmResult<Option<u32>> {
        let stored: i32 = jvm.get_field(this, "net/wie/WieAudioClip", "audioHandle", "I").await?;

        Ok((stored > 0).then(|| stored as u32 - 1))
    }

    async fn start(jvm: &Jvm, context: &mut WieJvmContext, this: &mut ClassInstanceRef<Self>, repeat: bool) -> JvmResult<()> {
        let Some(handle) = Self::handle(jvm, this).await? else {
            jvm.put_field(this, "net/wie/WieAudioClip", "repeat", "Z", repeat).await?;
            jvm.put_field(this, "net/wie/WieAudioClip", "paused", "Z", false).await?;
            return Ok(());
        };
        let looping: bool = jvm.get_field(this, "net/wie/WieAudioClip", "looping", "Z").await?;
        if repeat && looping {
            return Ok(());
        }
        let now = context.system().platform().now().raw() as i64;
        let sounding_until: i64 = jvm.get_field(this, "net/wie/WieAudioClip", "soundingUntil", "J").await?;
        if !repeat && now < sounding_until {
            return Ok(());
        }

        jvm.put_field(this, "net/wie/WieAudioClip", "repeat", "Z", repeat).await?;
        jvm.put_field(this, "net/wie/WieAudioClip", "paused", "Z", false).await?;
        jvm.put_field(this, "net/wie/WieAudioClip", "looping", "Z", repeat).await?;
        if repeat {
            Self::stop_orphan_loops(jvm, context).await?;
        }
        if let Err(error) = context.system().audio().play(handle, repeat) {
            tracing::error!("net.wie.WieAudioClip: failed to play audio: {error:?}");
        }
        let duration = if repeat { None } else { context.system().audio().duration(handle) };
        let until = duration.map_or(0, |duration| now + duration as i64);
        jvm.put_field(this, "net/wie/WieAudioClip", "soundingUntil", "J", until).await?;

        Self::unpark(jvm, this).await
    }

    async fn orphan_loops(jvm: &Jvm) -> JvmResult<Vec<i32>> {
        let orphans: ClassInstanceRef<Array<i32>> = jvm.get_static_field("net/wie/WieAudioClip", "orphanLoops", "[I").await?;
        if orphans.is_null() {
            return Ok(Vec::new());
        }
        let length = jvm.array_length(&orphans).await?;

        jvm.load_array(&orphans, 0, length).await
    }

    async fn set_orphan_loops(jvm: &Jvm, handles: &[i32]) -> JvmResult<()> {
        let mut orphans = jvm.instantiate_array("I", handles.len()).await?;
        jvm.store_array(&mut orphans, 0, handles.iter().copied()).await?;

        jvm.put_static_field("net/wie/WieAudioClip", "orphanLoops", "[I", orphans).await
    }

    /// Stops every loop left behind by a closed clip. A stale entry (its handle since released by
    /// `open`) is harmless: stopping a handle that is not playing sends nothing.
    async fn stop_orphan_loops(jvm: &Jvm, context: &mut WieJvmContext) -> JvmResult<()> {
        let orphans = Self::orphan_loops(jvm).await?;
        if orphans.is_empty() {
            return Ok(());
        }
        for stored in orphans {
            context.system().audio().stop(stored as u32 - 1);
        }

        Self::set_orphan_loops(jvm, &[]).await
    }

    async fn release(jvm: &Jvm, context: &mut WieJvmContext, this: &mut ClassInstanceRef<Self>) -> JvmResult<()> {
        if let Some(handle) = Self::loaded(jvm, this).await? {
            let _ = context.system().audio().close(handle);
            jvm.put_field(this, "net/wie/WieAudioClip", "audioHandle", "I", 0).await?;
        }
        jvm.put_field(this, "net/wie/WieAudioClip", "paused", "Z", false).await?;
        jvm.put_field(this, "net/wie/WieAudioClip", "looping", "Z", false).await?;
        jvm.put_field(this, "net/wie/WieAudioClip", "soundingUntil", "J", 0i64).await?;

        Self::unpark(jvm, this).await
    }

    // Ends with a yield. f6fe2adc8cce runs its music from a thread whose whole body is
    // `while (a) clip.play();` — no sleep, no wait. On the handset that thread is preempted; here
    // guest threads are cooperative, so a play() that returns at once kept that one loop running
    // forever and the tick it was in never ended (measured 2026-09-27: 150 s on one tick, the
    // interpreter trace a two-instruction loop around this call).
    //
    // And a play() on a clip whose last play() is still sounding is ignored (`soundingUntil`, set
    // from the sequence's length). With the yield alone that loop restarted its song 146,619 times
    // in a 30 s probe; ignoring it plays the song through and restarts it once it ends, which is
    // what the loop is for. `loop` on a looping clip is ignored for the same reason (header).
    // The cost: a game that re-triggers one clip faster than it lasts no longer cuts it short.
    //
    // On a sound thread play() blocks until the clip runs out, and a stop() or close() from another
    // thread ends it with `UserStopException` — the handset's behaviour, which the SKT sound threads
    // are written against (docs/report/0465). 71d1d8235bd1's thread loops
    // `synchronized (this) { while (!isPlaying) { if (isRepeat) sleep(100); else wait(); } }` and then
    // plays outside the lock; its stop() is `clip.close()`, and only the exception out of play()
    // clears `isRepeat`. A play() that returned at once left the thread re-opening the song every
    // 100 ms, and a stop() landing between two of those left it asleep holding the lock for good.
    // 47fe675bfffd catches `UserStopException` around its play(); every other one of the 94 play()
    // sites in the SKT corpus catches `Exception`.
    //
    // "A sound thread" is read off the Java stack: `run()` is the caller or the caller's caller.
    // Every one of those 94 sites is in a `run()` that only plays sound, or in a helper that such a
    // `run()` calls — the corpus has no play() on the game's own thread at all. Anything deeper
    // does not block: that branch is a guard for an effect played from game code, so it cannot
    // freeze the game; no corpus title takes it, and the test's `effect()` is its only witness.
    // ponytail: depth, not "what this thread is for" — a game loop whose run() called a sound helper
    // directly would block on its effects; the corpus has none (docs/report/0465 §1).
    async fn play(jvm: &Jvm, context: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("net.wie.WieAudioClip::play({this:?})");

        Self::start(jvm, context, &mut this, false).await?;
        if Self::on_sound_thread(jvm) && Self::handle(jvm, &this).await?.is_some() {
            Self::wait_until_done(jvm, context, &mut this).await?;
        }
        jvm.invoke_static("java/lang/Thread", "yield", "()V", ()).await
    }

    fn on_sound_thread(jvm: &Jvm) -> bool {
        // [0] is this play() or loop() itself.
        jvm.stack_trace().iter().skip(1).take(2).any(|frame| frame.ends_with(".run()V"))
    }

    async fn wait_until_done(jvm: &Jvm, context: &mut WieJvmContext, this: &mut ClassInstanceRef<Self>) -> JvmResult<()> {
        jvm.put_field(this, "net/wie/WieAudioClip", "blocking", "Z", true).await?;
        jvm.put_field(this, "net/wie/WieAudioClip", "userStopped", "Z", false).await?;
        let result = async {
            loop {
                if jvm.get_field(this, "net/wie/WieAudioClip", "userStopped", "Z").await? {
                    let exception = jvm.new_class("com/skt/m/UserStopException", "()V", ()).await?;
                    return Err(JavaError::JavaException(exception));
                }
                let paused: bool = jvm.get_field(this, "net/wie/WieAudioClip", "paused", "Z").await?;
                // A loop never runs out: only stop()/close() (above) or another thread's open() ends the wait.
                let looping: bool = jvm.get_field(this, "net/wie/WieAudioClip", "looping", "Z").await?;
                let until: i64 = jvm.get_field(this, "net/wie/WieAudioClip", "soundingUntil", "J").await?;
                let now = context.system().platform().now().raw() as i64;
                if !paused && !looping && now >= until {
                    return Ok(());
                }
                Self::park(jvm, context, this).await?;
            }
        }
        .await;
        jvm.put_field(this, "net/wie/WieAudioClip", "blocking", "Z", false).await?;

        result
    }

    // The wait sleeps on the clip's monitor until `unpark`: for good while there is no end to wait
    // for (looping, paused), and for what is left of the clip otherwise (`Object.wait(ms)`).
    //
    // It used to poll with sleep(20). Each of those sleeps is one a tick stays alive for
    // (`System::guest_sleep`): 2b6d78567795, which runs with no frame cap, painted 8-16% fewer
    // frames in 30 s while its music looped (docs/report/0624 §8). And a thread asleep in that poll
    // does not see a stop() or close() until the sleep is over: d1b55085bddc's request method
    // calls close(), yields up to 10 times for the sound thread to be back at its wait, then opens
    // the next song and raises the flag — the thread woke after that, lowered the flag and closed
    // the clip, and the song never played (docs/report/0658 §B).
    async fn park(jvm: &Jvm, context: &mut WieJvmContext, this: &ClassInstanceRef<Self>) -> JvmResult<()> {
        jvm.monitor_enter(this).await?;
        let waited = async {
            // Entering may have waited for a thread that holds the clip, and what that thread did
            // has already notified: look again before sleeping on it.
            let stopped: bool = jvm.get_field(this, "net/wie/WieAudioClip", "userStopped", "Z").await?;
            let paused: bool = jvm.get_field(this, "net/wie/WieAudioClip", "paused", "Z").await?;
            let looping: bool = jvm.get_field(this, "net/wie/WieAudioClip", "looping", "Z").await?;
            let until: i64 = jvm.get_field(this, "net/wie/WieAudioClip", "soundingUntil", "J").await?;
            let left = until - context.system().platform().now().raw() as i64;
            if !stopped && (paused || looping) {
                let _: () = jvm.invoke_virtual(this, "java/lang/Object", "wait", "()V", ()).await?;
            } else if !stopped && left > 0 {
                let _: () = jvm.invoke_virtual(this, "java/lang/Object", "wait", "(J)V", (left,)).await?;
            }

            Ok(())
        }
        .await;
        jvm.monitor_exit(this).await?;

        waited
    }

    /// Wakes the sound thread waiting on this clip, after a change its wait has to look at.
    // ponytail: takes the clip's monitor — a guest thread that held `synchronized (clip)` while it
    // waited for the thread calling stop()/open() would deadlock here; none of the SKT corpus's 140
    // monitor sites locks a clip (docs/report/0624 §8).
    async fn unpark(jvm: &Jvm, this: &ClassInstanceRef<Self>) -> JvmResult<()> {
        let blocking: bool = jvm.get_field(this, "net/wie/WieAudioClip", "blocking", "Z").await?;
        if blocking {
            jvm.monitor_enter(this).await?;
            jvm.object_notify(this, usize::MAX).await?;
            jvm.monitor_exit(this).await?;
        }

        Ok(())
    }

    /// stop()/close() from another thread while a sound thread's play() or loop() waits on this clip.
    async fn stop_user(jvm: &Jvm, this: &mut ClassInstanceRef<Self>) -> JvmResult<bool> {
        let blocking: bool = jvm.get_field(this, "net/wie/WieAudioClip", "blocking", "Z").await?;
        if blocking {
            jvm.put_field(this, "net/wie/WieAudioClip", "userStopped", "Z", true).await?;
            Self::unpark(jvm, this).await?;
        }

        Ok(blocking)
    }

    // On a sound thread loop() does not return while the clip loops — the same wait as play(), with
    // no end of its own: stop() or close() from another thread ends it with `UserStopException`,
    // another thread's open() lets it return. The SDK interface declares `loop() throws
    // UserStopException` like play(), and the corpus is written against it: all 77 loop() sites
    // (75 of 82 SKT titles) sit beside the play() in a sound thread's `run()` (69) or its helper
    // (8), inside a `catch (Exception)`, and each of those titles has a stop() or close() another
    // thread calls (docs/report/0624 §2).
    //
    // c6cadf75c454's thread is `while (on) { try { clip.open(song); clip.loop(); } catch (Exception e)
    // {} finally { clip.close(); } Thread.sleep(50); }`. A loop() that returned at once had it open
    // the song again every 51 ms: 988 starts of a 7,688 ms song in 54 s, each cut by the next open().
    async fn r#loop(jvm: &Jvm, context: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("net.wie.WieAudioClip::loop({this:?})");

        Self::start(jvm, context, &mut this, true).await?;
        if Self::on_sound_thread(jvm) && Self::handle(jvm, &this).await?.is_some() {
            Self::wait_until_done(jvm, context, &mut this).await?;
        }

        Ok(())
    }

    async fn pause(jvm: &Jvm, context: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("net.wie.WieAudioClip::pause({this:?})");

        if let Some(handle) = Self::handle(jvm, &this).await? {
            context.system().audio().stop(handle);
            jvm.put_field(&mut this, "net/wie/WieAudioClip", "paused", "Z", true).await?;
            jvm.put_field(&mut this, "net/wie/WieAudioClip", "looping", "Z", false).await?;
            jvm.put_field(&mut this, "net/wie/WieAudioClip", "soundingUntil", "J", 0i64).await?;
        }

        Ok(())
    }

    async fn resume(jvm: &Jvm, context: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("net.wie.WieAudioClip::resume({this:?})");

        let paused: bool = jvm.get_field(&this, "net/wie/WieAudioClip", "paused", "Z").await?;
        if paused {
            let repeat: bool = jvm.get_field(&this, "net/wie/WieAudioClip", "repeat", "Z").await?;
            Self::start(jvm, context, &mut this, repeat).await?;
        }

        Ok(())
    }

    async fn stop(jvm: &Jvm, context: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("net.wie.WieAudioClip::stop({this:?})");

        Self::stop_user(jvm, &mut this).await?;
        if let Some(handle) = Self::handle(jvm, &this).await? {
            context.system().audio().stop(handle);
            jvm.put_field(&mut this, "net/wie/WieAudioClip", "looping", "Z", false).await?;
        }
        jvm.put_field(&mut this, "net/wie/WieAudioClip", "paused", "Z", false).await?;
        jvm.put_field(&mut this, "net/wie/WieAudioClip", "soundingUntil", "J", 0i64).await?;

        Ok(())
    }

    async fn close(jvm: &Jvm, context: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("net.wie.WieAudioClip::close({this:?})");

        let closed: bool = jvm.get_field(&this, "net/wie/WieAudioClip", "closed", "Z").await?;
        // Ending a sound thread's play() ends its sound too — unlike an effect's open → play → close (header).
        if !closed
            && Self::stop_user(jvm, &mut this).await?
            && let Some(handle) = Self::loaded(jvm, &this).await?
        {
            context.system().audio().stop(handle);
        }
        let looping: bool = jvm.get_field(&this, "net/wie/WieAudioClip", "looping", "Z").await?;
        if !closed
            && looping
            && let Some(handle) = Self::loaded(jvm, &this).await?
        {
            let mut orphans = Self::orphan_loops(jvm).await?;
            orphans.push(handle as i32 + 1);
            Self::set_orphan_loops(jvm, &orphans).await?;
        }
        jvm.put_field(&mut this, "net/wie/WieAudioClip", "closed", "Z", true).await?;
        jvm.put_field(&mut this, "net/wie/WieAudioClip", "paused", "Z", false).await?;

        Ok(())
    }
}

#[cfg(test)]
mod test {
    use alloc::{boxed::Box, sync::Arc, vec, vec::Vec};
    use core::sync::atomic::{AtomicBool, Ordering};

    use jvm::{Array, ClassInstanceRef, JavaError, Result as JvmResult, runtime::JavaLangString};
    use rustjava_runtime::classes::java::lang::String;
    use test_utils::{TestClock, TestPlatform, run_jvm_test, run_jvm_test_with_system};
    use wie_backend::AudioCommand;

    use jvm::Jvm;
    use jvm_class_proto::{JavaFieldProto, JavaMethodProto};
    use jvm_types::{ClassAccessFlags, FieldAccessFlags, MethodAccessFlags};
    use wie_jvm_support::{WieJavaClassProto, WieJvmContext};

    use crate::{classes::com::skt::m::AudioClip, get_protos};

    /// The shape of an SKT sound thread: `run()` plays the static clip, directly or (`viaHelper`)
    /// through a helper as 8 titles do; `effect()` plays it through the same helper from anywhere
    /// else. With `loops` set it calls loop() where it called play().
    /// `outcome`: 1 = play() returned, 2 = it threw `UserStopException`.
    struct SoundThread;

    impl SoundThread {
        fn as_proto() -> WieJavaClassProto {
            WieJavaClassProto {
                name: "test/SoundThread",
                parent_class: Some("java/lang/Object"),
                interfaces: vec!["java/lang/Runnable"],
                methods: vec![
                    JavaMethodProto::new("<init>", "()V", Self::init, MethodAccessFlags::PUBLIC),
                    JavaMethodProto::new("run", "()V", Self::run, MethodAccessFlags::PUBLIC),
                    JavaMethodProto::new("effect", "()V", Self::effect, MethodAccessFlags::PUBLIC),
                    JavaMethodProto::new("helper", "()V", Self::helper, MethodAccessFlags::PUBLIC | MethodAccessFlags::STATIC),
                ],
                fields: vec![
                    JavaFieldProto::new("clip", "Lcom/skt/m/AudioClip;", FieldAccessFlags::STATIC),
                    JavaFieldProto::new("outcome", "I", FieldAccessFlags::STATIC),
                    JavaFieldProto::new("viaHelper", "Z", FieldAccessFlags::STATIC),
                    JavaFieldProto::new("loops", "Z", FieldAccessFlags::STATIC),
                ],
                access_flags: ClassAccessFlags::PUBLIC,
            }
        }

        async fn init(jvm: &Jvm, _context: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<()> {
            jvm.invoke_special(&this, "java/lang/Object", "<init>", "()V", ()).await
        }

        async fn run(jvm: &Jvm, _context: &mut WieJvmContext, _this: ClassInstanceRef<Self>) -> JvmResult<()> {
            let clip: ClassInstanceRef<AudioClip> = jvm.get_static_field("test/SoundThread", "clip", "Lcom/skt/m/AudioClip;").await?;
            let via_helper: bool = jvm.get_static_field("test/SoundThread", "viaHelper", "Z").await?;
            let played = if via_helper {
                jvm.invoke_static::<_, ()>("test/SoundThread", "helper", "()V", ()).await
            } else {
                jvm.invoke_virtual::<_, ()>(&clip, "com/skt/m/AudioClip", Self::method(jvm).await?, "()V", ())
                    .await
            };
            let outcome = match played {
                Ok(()) => 1,
                Err(JavaError::JavaException(exception)) if jvm.is_instance(&*exception, "com/skt/m/UserStopException") => 2,
                Err(error) => return Err(error),
            };
            jvm.put_static_field("test/SoundThread", "outcome", "I", outcome).await
        }

        async fn effect(jvm: &Jvm, _context: &mut WieJvmContext, _this: ClassInstanceRef<Self>) -> JvmResult<()> {
            jvm.invoke_static("test/SoundThread", "helper", "()V", ()).await
        }

        async fn helper(jvm: &Jvm, _context: &mut WieJvmContext) -> JvmResult<()> {
            let clip: ClassInstanceRef<AudioClip> = jvm.get_static_field("test/SoundThread", "clip", "Lcom/skt/m/AudioClip;").await?;
            jvm.invoke_virtual(&clip, "com/skt/m/AudioClip", Self::method(jvm).await?, "()V", ())
                .await
        }

        async fn method(jvm: &Jvm) -> JvmResult<&'static str> {
            let loops: bool = jvm.get_static_field("test/SoundThread", "loops", "Z").await?;

            Ok(if loops { "loop" } else { "play" })
        }
    }

    /// A minimal SMAF: one `SEQU` chunk, two notes 50 × 20 ms apart, then end of stream.
    fn smaf() -> Vec<u8> {
        let sequence = [0x00, 0x01, 0x0a, 0x32, 0x01, 0x0a, 0, 0, 0, 0];
        // The header carries the real length: `smaf` 0.1.4 reads only that much (0.1.2 ignored it).
        let mut smaf = b"MMMD".to_vec();
        smaf.extend_from_slice(&(8 + sequence.len() as u32 + 2).to_be_bytes());
        smaf.extend_from_slice(b"SEQU");
        smaf.extend_from_slice(&(sequence.len() as u32).to_be_bytes());
        smaf.extend_from_slice(&sequence);
        smaf.extend_from_slice(&[0, 0]);
        smaf
    }

    /// Opens `smaf()` on a new clip and stores it in `SoundThread.clip`; returns it and a `SoundThread`.
    async fn open_sound_thread_clip(jvm: &Jvm) -> JvmResult<(ClassInstanceRef<AudioClip>, Box<dyn jvm::ClassInstance>)> {
        let name = JavaLangString::from_rust_string(jvm, "mmf").await?;
        let clip: ClassInstanceRef<AudioClip> = jvm
            .invoke_static(
                "com/skt/m/AudioSystem",
                "getAudioClip",
                "(Ljava/lang/String;)Lcom/skt/m/AudioClip;",
                (name,),
            )
            .await?;
        let bytes = smaf();
        let mut data = jvm.instantiate_array("B", bytes.len()).await?;
        jvm.store_array(&mut data, 0, bytes.iter().map(|&x| x as i8)).await?;
        let _: () = jvm
            .invoke_virtual(&clip, "net/wie/WieAudioClip", "open", "([BII)V", (data, 0, bytes.len() as i32))
            .await?;
        jvm.put_static_field("test/SoundThread", "clip", "Lcom/skt/m/AudioClip;", clip.clone())
            .await?;
        let thread = jvm.new_class("test/SoundThread", "()V", ()).await?;

        Ok((clip, thread))
    }

    #[test]
    fn audio_clip_accepts_valid_slices_and_rejects_invalid_ranges() {
        let result = run_jvm_test(Box::new([wie_midp::get_protos().into(), get_protos().into()]), |jvm| async move {
            let formats: ClassInstanceRef<Array<String>> = jvm
                .invoke_static("com/skt/m/AudioSystem", "getClipFormats", "()[Ljava/lang/String;", ())
                .await?;
            assert_eq!(jvm.array_length(&formats).await?, 1); // upstream: ["mmf"], the one format getAudioClip takes

            let name = JavaLangString::from_rust_string(&jvm, "mmf").await?;
            let clip: ClassInstanceRef<AudioClip> = jvm
                .invoke_static(
                    "com/skt/m/AudioSystem",
                    "getAudioClip",
                    "(Ljava/lang/String;)Lcom/skt/m/AudioClip;",
                    (name,),
                )
                .await?;
            let mut data = jvm.instantiate_array("B", 3).await?;
            jvm.store_array(&mut data, 0, [1i8, 2, 3]).await?;
            let empty_data = jvm.instantiate_array("B", 0).await?;

            for (array, offset, length) in [
                (empty_data, 0, 0),
                (data.clone(), 0, 0),
                (data.clone(), 3, 0),
                (data.clone(), 0, 3),
                (data.clone(), 1, 2),
            ] {
                let _: () = jvm
                    .invoke_virtual(&clip, "net/wie/WieAudioClip", "open", "([BII)V", (array, offset, length))
                    .await?;
            }
            let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "play", "()V", ()).await?;
            let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "loop", "()V", ()).await?;
            let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "pause", "()V", ()).await?;
            let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "resume", "()V", ()).await?;
            let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "stop", "()V", ()).await?;
            let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "close", "()V", ()).await?;

            for (offset, length) in [(-1, 1), (0, -1), (3, 1), (2, 2)] {
                let invalid: JvmResult<()> = jvm
                    .invoke_virtual(&clip, "net/wie/WieAudioClip", "open", "([BII)V", (data.clone(), offset, length))
                    .await;
                let Err(JavaError::JavaException(exception)) = invalid else {
                    panic!("AudioClip.open accepted invalid range ({offset}, {length})");
                };
                assert!(jvm.is_instance(&*exception, "java/lang/ArrayIndexOutOfBoundsException"));
            }

            let null_data = ClassInstanceRef::<Array<i8>>::new(None);
            let null_result: JvmResult<()> = jvm
                .invoke_virtual(&clip, "net/wie/WieAudioClip", "open", "([BII)V", (null_data, 0, 0))
                .await;
            let Err(JavaError::JavaException(exception)) = null_result else {
                panic!("AudioClip.open accepted a null byte array");
            };
            assert!(jvm.is_instance(&*exception, "java/lang/NullPointerException"));

            Ok(())
        });

        assert!(result.is_ok(), "JVM test failed: {result:?}");
    }

    /// The clip reaches the audio sink: before 2026-09-27 every method here was a stub, so
    /// SKT titles sent nothing and were silent on every host. Any of these reverting to a stub
    /// drops a command from the log below.
    #[test]
    fn audio_clip_drives_the_audio_sink() {
        let platform = TestPlatform::new();
        let log = platform.audio_log();

        let result = run_jvm_test_with_system(
            Box::new([wie_midp::get_protos().into(), get_protos().into()]),
            Box::new(platform),
            |jvm, _system| async move {
                let name = JavaLangString::from_rust_string(&jvm, "mmf").await?;
                let clip: ClassInstanceRef<AudioClip> = jvm
                    .invoke_static(
                        "com/skt/m/AudioSystem",
                        "getAudioClip",
                        "(Ljava/lang/String;)Lcom/skt/m/AudioClip;",
                        (name,),
                    )
                    .await?;
                let data = jvm.instantiate_array("B", 4).await?;

                // Nothing loaded yet: must not reach the sink (and must not fail).
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "play", "()V", ()).await?;
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "close", "()V", ()).await?;

                let _: () = jvm
                    .invoke_virtual(&clip, "net/wie/WieAudioClip", "open", "([BII)V", (data.clone(), 0, 4))
                    .await?;
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "loop", "()V", ()).await?;
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "pause", "()V", ()).await?;
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "resume", "()V", ()).await?;
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "stop", "()V", ()).await?;
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "play", "()V", ()).await?;
                // 더팜1's pattern: close right after play must leave the sound playing, and a
                // closed clip ignores play. The next open releases (stops) the old handle.
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "close", "()V", ()).await?;
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "play", "()V", ()).await?;
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "open", "([BII)V", (data, 0, 4)).await?;
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "play", "()V", ()).await?;
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "close", "()V", ()).await?;
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "close", "()V", ()).await?;

                Ok(())
            },
        );
        assert!(result.is_ok(), "JVM test failed: {result:?}");

        let shape: Vec<(&str, u32, bool)> = log
            .lock()
            .iter()
            .map(|command| match command {
                AudioCommand::Play { handle, repeat, .. } => ("play", *handle, *repeat),
                AudioCommand::Stop { handle } => ("stop", *handle, false),
            })
            .collect();
        assert_eq!(
            shape,
            [
                ("play", 0, true),  // loop()
                ("stop", 0, false), // pause()
                ("play", 0, true),  // resume() keeps the loop mode
                ("stop", 0, false), // stop()
                ("play", 0, false), // play() — then close() and a closed play() send nothing
                ("stop", 0, false), // open() again releases the first handle
                ("play", 1, false), // and the close()s after it send nothing either
            ]
        );
    }

    /// The same song opened again on a clip that still holds it is not decoded again: `open` loads
    /// before it lets the previous handle go, so the new handle shares that handle's sequence
    /// (c6cadf75c454 opened its music 992 times in 60 s when that was measured — docs/report/0619
    /// §2). Let go first, the sequence dies with its only handle and every `open` decodes. The first
    /// Play is taken out of the log because the log keeps what it was sent; a sink does only while
    /// the sound lasts.
    #[test]
    fn opening_the_same_song_again_shares_what_the_clip_still_holds() {
        let platform = TestPlatform::new();
        let log = platform.audio_log();

        let result = run_jvm_test_with_system(
            Box::new([wie_midp::get_protos().into(), get_protos().into(), Box::new([SoundThread::as_proto()])]),
            Box::new(platform),
            move |jvm, _system| async move {
                let (clip, _) = open_sound_thread_clip(&jvm).await?;
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "play", "()V", ()).await?;
                let AudioCommand::Play { sequence, .. } = log.lock().remove(0) else {
                    panic!("expected the first play");
                };
                let first = Arc::downgrade(&sequence);
                drop(sequence);

                let bytes = smaf();
                let mut data = jvm.instantiate_array("B", bytes.len()).await?;
                jvm.store_array(&mut data, 0, bytes.iter().map(|&x| x as i8)).await?;
                let _: () = jvm
                    .invoke_virtual(&clip, "net/wie/WieAudioClip", "open", "([BII)V", (data, 0, bytes.len() as i32))
                    .await?;
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "play", "()V", ()).await?;

                let second = log.lock().iter().find_map(|command| match command {
                    AudioCommand::Play { sequence, .. } => Some(sequence.clone()),
                    AudioCommand::Stop { .. } => None,
                });
                let (first, second) = (first.upgrade(), second.expect("the second play"));
                assert!(
                    first.is_some_and(|first| Arc::ptr_eq(&first, &second)),
                    "the second open() decoded the song again"
                );

                Ok(())
            },
        );
        assert!(result.is_ok(), "{result:?}");
    }

    /// 사고뭉치트윈스's song change, and 나이트메이커's per-frame `loop`. A loop left behind by a
    /// closed clip is stopped when another loop starts; an open clip's loop is not (the game can
    /// still stop it); and `loop` on a clip that is already looping sends nothing.
    #[test]
    fn audio_clip_loop_stops_loops_orphaned_by_close() {
        let platform = TestPlatform::new();
        let log = platform.audio_log();

        let result = run_jvm_test_with_system(
            Box::new([wie_midp::get_protos().into(), get_protos().into()]),
            Box::new(platform),
            |jvm, _system| async move {
                let mut clips: Vec<ClassInstanceRef<AudioClip>> = Vec::new();
                for _ in 0..3 {
                    let name = JavaLangString::from_rust_string(&jvm, "mmf").await?;
                    clips.push(
                        jvm.invoke_static(
                            "com/skt/m/AudioSystem",
                            "getAudioClip",
                            "(Ljava/lang/String;)Lcom/skt/m/AudioClip;",
                            (name,),
                        )
                        .await?,
                    );
                }
                let data = jvm.instantiate_array("B", 4).await?;
                let call = async |clip: &ClassInstanceRef<AudioClip>, method: &str| -> JvmResult<()> {
                    jvm.invoke_virtual(clip, "net/wie/WieAudioClip", method, "()V", ()).await
                };

                // Song 1 on clip 0, exactly as 사고뭉치트윈스 does it.
                let _: () = jvm
                    .invoke_virtual(&clips[0], "net/wie/WieAudioClip", "open", "([BII)V", (data.clone(), 0, 4))
                    .await?;
                call(&clips[0], "loop").await?;
                call(&clips[0], "loop").await?; // already looping: nothing
                call(&clips[0], "close").await?;
                call(&clips[0], "stop").await?; // closed: ignored
                // Song 2 on a new clip: song 1 must stop first.
                let _: () = jvm
                    .invoke_virtual(&clips[1], "net/wie/WieAudioClip", "open", "([BII)V", (data.clone(), 0, 4))
                    .await?;
                call(&clips[1], "loop").await?;
                // A loop on a third clip while clip 1 is still open: clip 1's loop is left alone.
                let _: () = jvm
                    .invoke_virtual(&clips[2], "net/wie/WieAudioClip", "open", "([BII)V", (data, 0, 4))
                    .await?;
                call(&clips[2], "loop").await?;

                Ok(())
            },
        );
        assert!(result.is_ok(), "JVM test failed: {result:?}");

        let shape: Vec<(&str, u32, bool)> = log
            .lock()
            .iter()
            .map(|command| match command {
                AudioCommand::Play { handle, repeat, .. } => ("play", *handle, *repeat),
                AudioCommand::Stop { handle } => ("stop", *handle, false),
            })
            .collect();
        assert_eq!(shape, [("play", 0, true), ("stop", 0, false), ("play", 1, true), ("play", 2, true)]);
    }

    /// `play()` hands the thread over. f6fe2adc8cce's music thread is `while (a) clip.play();`;
    /// without the yield another task never runs and the tick never ends. Here the other task is
    /// spawned first and must have run by the time the loop's second `play()` returns.
    #[test]
    fn play_yields_so_a_play_loop_does_not_starve_other_threads() {
        let result = run_jvm_test_with_system(
            Box::new([wie_midp::get_protos().into(), get_protos().into()]),
            Box::new(TestPlatform::new()),
            |jvm, system| async move {
                let ran = Arc::new(AtomicBool::new(false));
                let ran_clone = ran.clone();
                system.spawn(async move || {
                    ran_clone.store(true, Ordering::SeqCst);
                    Ok(())
                });

                let name = JavaLangString::from_rust_string(&jvm, "mmf").await?;
                let clip: ClassInstanceRef<AudioClip> = jvm
                    .invoke_static(
                        "com/skt/m/AudioSystem",
                        "getAudioClip",
                        "(Ljava/lang/String;)Lcom/skt/m/AudioClip;",
                        (name,),
                    )
                    .await?;
                // Two, as in the guest's loop: a task spawned during a step is first polled in the
                // next one, after this lower-numbered task has resumed.
                for _ in 0..2 {
                    let _: () = jvm.invoke_virtual(&clip, "com/skt/m/AudioClip", "play", "()V", ()).await?;
                }
                assert!(ran.load(Ordering::SeqCst), "play() returned without letting the other thread run");

                Ok(())
            },
        );
        assert!(result.is_ok(), "{result:?}");
    }

    /// A clip replayed while its last play() is still sounding is not restarted — f6fe2adc8cce's
    /// `while (a) clip.play();` sent 146,619 Play commands in a 30 s probe before this. Once the
    /// song has run out (the clock passes its length) or the clip was stopped, play() starts it again.
    #[test]
    fn play_is_not_restarted_while_the_clip_is_still_sounding() {
        let smaf = smaf();
        let clock = TestClock::new();
        let platform = TestPlatform::with_clock(clock.clone());
        let log = platform.audio_log();

        let result = run_jvm_test_with_system(
            Box::new([wie_midp::get_protos().into(), get_protos().into()]),
            Box::new(platform),
            move |jvm, system| async move {
                let name = JavaLangString::from_rust_string(&jvm, "mmf").await?;
                let clip: ClassInstanceRef<AudioClip> = jvm
                    .invoke_static(
                        "com/skt/m/AudioSystem",
                        "getAudioClip",
                        "(Ljava/lang/String;)Lcom/skt/m/AudioClip;",
                        (name,),
                    )
                    .await?;
                let mut data = jvm.instantiate_array("B", smaf.len()).await?;
                jvm.store_array(&mut data, 0, smaf.iter().map(|&x| x as i8)).await?;
                let _: () = jvm
                    .invoke_virtual(&clip, "net/wie/WieAudioClip", "open", "([BII)V", (data, 0, smaf.len() as i32))
                    .await?;
                let length = system.audio().duration(0).unwrap();
                assert!(length >= 1000, "{length}");

                let play = async || jvm.invoke_virtual::<_, ()>(&clip, "net/wie/WieAudioClip", "play", "()V", ()).await;
                play().await?; // plays
                play().await?; // still sounding: ignored
                clock.advance(length);
                play().await?; // ran out: plays again
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "stop", "()V", ()).await?;
                play().await?; // stopped: plays again at once
                clock.advance(1000); // past the tick budget, so the tick this ran in can end

                Ok(())
            },
        );
        assert!(result.is_ok(), "{result:?}");

        let plays = log.lock().iter().filter(|command| matches!(command, AudioCommand::Play { .. })).count();
        assert_eq!(plays, 3);
    }

    /// 71d1d8235bd1's sound thread: play() from `run()` waits until the clip has run out, as on the
    /// handset; play() from anywhere else still returns at once, so an effect cannot freeze a game.
    #[test]
    fn play_on_a_sound_thread_blocks_until_the_clip_runs_out() {
        let clock = TestClock::stepping(1);
        let result = run_jvm_test_with_system(
            Box::new([wie_midp::get_protos().into(), get_protos().into(), Box::new([SoundThread::as_proto()])]),
            Box::new(TestPlatform::with_clock(clock.clone())),
            move |jvm, system| async move {
                let (clip, thread) = open_sound_thread_clip(&jvm).await?;
                let length = system.audio().duration(0).unwrap();
                assert!(length >= 1000, "{length}");

                for via_helper in [false, true] {
                    jvm.put_static_field("test/SoundThread", "viaHelper", "Z", via_helper).await?;
                    let before = clock.peek();
                    let _: () = jvm.invoke_virtual(&thread, "test/SoundThread", "run", "()V", ()).await?;
                    let waited = clock.peek() - before;
                    assert!(
                        waited >= length,
                        "run()'s play() (helper {via_helper}) returned after {waited} ms of a {length} ms clip"
                    );
                    let outcome: i32 = jvm.get_static_field("test/SoundThread", "outcome", "I").await?;
                    assert_eq!(outcome, 1);
                }

                let before = clock.peek();
                let _: () = jvm.invoke_virtual(&thread, "test/SoundThread", "effect", "()V", ()).await?;
                let waited = clock.peek() - before;
                assert!(waited < length / 2, "an effect's play() waited {waited} ms");
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "stop", "()V", ()).await?;

                Ok(())
            },
        );
        assert!(result.is_ok(), "{result:?}");
    }

    /// While paused, a sound thread's play() keeps waiting — past the clip's length — and another
    /// thread's open() lets it return normally (docs/report/0465 §2). A resume() starts the clip
    /// again and the wait goes on to its new end: the paused wait is parked, so resume() has to wake it.
    #[test]
    fn a_sound_threads_play_waits_through_pause_and_returns_on_open() {
        for ender in ["open", "resume"] {
            let result = run_jvm_test_with_system(
                Box::new([wie_midp::get_protos().into(), get_protos().into(), Box::new([SoundThread::as_proto()])]),
                Box::new(TestPlatform::with_clock(TestClock::stepping(1))),
                move |jvm, system| async move {
                    let (clip, runnable) = open_sound_thread_clip(&jvm).await?;
                    let length = system.audio().duration(0).unwrap();
                    let thread = jvm.new_class("java/lang/Thread", "(Ljava/lang/Runnable;)V", (runnable,)).await?;
                    let _: () = jvm.invoke_virtual(&thread, "java/lang/Thread", "start", "()V", ()).await?;
                    let _: () = jvm.invoke_static("java/lang/Thread", "sleep", "(J)V", (100i64,)).await?;

                    let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "pause", "()V", ()).await?;
                    let _: () = jvm.invoke_static("java/lang/Thread", "sleep", "(J)V", (length as i64 + 200,)).await?;
                    let outcome: i32 = jvm.get_static_field("test/SoundThread", "outcome", "I").await?;
                    assert_eq!(outcome, 0, "play() returned while paused");

                    if ender == "open" {
                        let bytes = smaf();
                        let mut data = jvm.instantiate_array("B", bytes.len()).await?;
                        jvm.store_array(&mut data, 0, bytes.iter().map(|&x| x as i8)).await?;
                        let _: () = jvm
                            .invoke_virtual(&clip, "net/wie/WieAudioClip", "open", "([BII)V", (data, 0, bytes.len() as i32))
                            .await?;
                    } else {
                        let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "resume", "()V", ()).await?;
                        let _: () = jvm.invoke_static("java/lang/Thread", "sleep", "(J)V", (100i64,)).await?;
                        let outcome: i32 = jvm.get_static_field("test/SoundThread", "outcome", "I").await?;
                        assert_eq!(outcome, 0, "play() returned as soon as the clip was resumed");
                        let _: () = jvm.invoke_static("java/lang/Thread", "sleep", "(J)V", (length as i64,)).await?;
                    }
                    let _: () = jvm.invoke_static("java/lang/Thread", "sleep", "(J)V", (100i64,)).await?;
                    let outcome: i32 = jvm.get_static_field("test/SoundThread", "outcome", "I").await?;
                    assert_eq!(outcome, 1, "{ender}() did not let play() return normally");

                    Ok(())
                },
            );
            assert!(result.is_ok(), "{ender}: {result:?}");
        }
    }

    /// The way out of 71d1d8235bd1's deadlock: another thread's close() (its stop()) — or stop()
    /// (47fe675bfffd) — ends the sound thread's play() with `UserStopException`, and stops the sound.
    #[test]
    fn stop_or_close_ends_a_sound_threads_play_with_user_stop_exception() {
        for method in ["close", "stop"] {
            let platform = TestPlatform::with_clock(TestClock::stepping(1));
            let log = platform.audio_log();
            let result = run_jvm_test_with_system(
                Box::new([wie_midp::get_protos().into(), get_protos().into(), Box::new([SoundThread::as_proto()])]),
                Box::new(platform),
                move |jvm, _system| async move {
                    let (clip, runnable) = open_sound_thread_clip(&jvm).await?;
                    let thread = jvm.new_class("java/lang/Thread", "(Ljava/lang/Runnable;)V", (runnable,)).await?;
                    let _: () = jvm.invoke_virtual(&thread, "java/lang/Thread", "start", "()V", ()).await?;
                    let _: () = jvm.invoke_static("java/lang/Thread", "sleep", "(J)V", (100i64,)).await?;
                    let outcome: i32 = jvm.get_static_field("test/SoundThread", "outcome", "I").await?;
                    assert_eq!(outcome, 0, "play() did not wait for the clip");

                    let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", method, "()V", ()).await?;
                    let _: () = jvm.invoke_static("java/lang/Thread", "sleep", "(J)V", (100i64,)).await?;
                    let outcome: i32 = jvm.get_static_field("test/SoundThread", "outcome", "I").await?;
                    assert_eq!(outcome, 2, "{method}() did not end play() with UserStopException");

                    Ok(())
                },
            );
            assert!(result.is_ok(), "{method}: {result:?}");
            let shape: Vec<&str> = log
                .lock()
                .iter()
                .map(|command| match command {
                    AudioCommand::Play { .. } => "play",
                    AudioCommand::Stop { .. } => "stop",
                })
                .collect();
            assert_eq!(shape, ["play", "stop"], "{method}");
        }
    }

    /// A sound thread's play() waits on the clip, not in a sleep(20) poll: while the clip sounds the
    /// only sleeps are this test's own, a close() or stop() has run() over one yield later, and
    /// left alone the wait ends when the clip does — on one timed wait, not one sleep per 20 ms.
    ///
    /// The yield is d1b55085bddc's: its request method calls close(), yields up to 10 times for the
    /// sound thread to be back at its wait, then opens the next song and raises the flag. A thread
    /// still asleep in a poll woke after that, lowered the flag and closed the clip — the song the
    /// game had just asked for never played.
    #[test]
    fn play_on_a_sound_thread_waits_on_the_clip_not_on_a_poll() {
        for (ender, expected) in [("close", 2), ("stop", 2), ("", 1)] {
            let result = run_jvm_test_with_system(
                Box::new([wie_midp::get_protos().into(), get_protos().into(), Box::new([SoundThread::as_proto()])]),
                Box::new(TestPlatform::with_clock(TestClock::stepping(1))),
                move |jvm, system| async move {
                    let (clip, runnable) = open_sound_thread_clip(&jvm).await?;
                    let length = system.audio().duration(0).unwrap();
                    let thread = jvm.new_class("java/lang/Thread", "(Ljava/lang/Runnable;)V", (runnable,)).await?;
                    let _: () = jvm.invoke_virtual(&thread, "java/lang/Thread", "start", "()V", ()).await?;
                    system.pacing().take();
                    let _: () = jvm.invoke_static("java/lang/Thread", "sleep", "(J)V", (length as i64 / 2,)).await?;
                    let outcome: i32 = jvm.get_static_field("test/SoundThread", "outcome", "I").await?;
                    assert_eq!(outcome, 0, "play() did not wait for the clip");
                    let pacing = system.pacing().take().summary_json();
                    assert!(
                        pacing.contains("\"sleeps\":1,"),
                        "the waiting thread slept beside this test's one sleep: {pacing}"
                    );

                    if ender.is_empty() {
                        let _: () = jvm.invoke_static("java/lang/Thread", "sleep", "(J)V", (length as i64,)).await?;
                        // This test's sleep and the timed wait's own timer.
                        let pacing = system.pacing().take().summary_json();
                        assert!(
                            pacing.contains("\"sleeps\":2,"),
                            "the rest of the wait took more than its one timer: {pacing}"
                        );
                    } else {
                        let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", ender, "()V", ()).await?;
                        let _: () = jvm.invoke_static("java/lang/Thread", "yield", "()V", ()).await?;
                    }
                    let outcome: i32 = jvm.get_static_field("test/SoundThread", "outcome", "I").await?;
                    assert_eq!(outcome, expected, "{ender}() did not end play() as expected");

                    Ok(())
                },
            );
            assert!(result.is_ok(), "{ender}: {result:?}");
        }
    }

    /// c6cadf75c454's music thread: `open` → `loop` → `close` → `sleep(50)`, again and again, and the
    /// game ends the song with stop() from its own thread. loop() on a sound thread (`run()`, or its
    /// helper) therefore waits for as long as the clip loops — a loop() that returned at once had
    /// that thread start its 7,688 ms song 988 times in 54 s. Another thread's stop() or close() ends
    /// the wait with `UserStopException`; another thread's open() lets loop() return.
    ///
    /// The waiting thread is parked, not polling: it sleeps 0 times while the song loops (a
    /// sleep(20) poll cost 2b6d78567795 8-16% of its frames), and whatever ends the wait ends it in
    /// the step it is called in — one yield later run() is over.
    #[test]
    fn loop_on_a_sound_thread_blocks_until_another_thread_ends_it() {
        for (via_helper, method, expected) in [(false, "stop", 2), (true, "close", 2), (false, "open", 1)] {
            let platform = TestPlatform::with_clock(TestClock::stepping(1));
            let log = platform.audio_log();
            let result = run_jvm_test_with_system(
                Box::new([wie_midp::get_protos().into(), get_protos().into(), Box::new([SoundThread::as_proto()])]),
                Box::new(platform),
                move |jvm, system| async move {
                    let (clip, runnable) = open_sound_thread_clip(&jvm).await?;
                    let length = system.audio().duration(0).unwrap();
                    jvm.put_static_field("test/SoundThread", "loops", "Z", true).await?;
                    jvm.put_static_field("test/SoundThread", "viaHelper", "Z", via_helper).await?;
                    let thread = jvm.new_class("java/lang/Thread", "(Ljava/lang/Runnable;)V", (runnable,)).await?;
                    let _: () = jvm.invoke_virtual(&thread, "java/lang/Thread", "start", "()V", ()).await?;
                    // Three times the song: a loop has no end of its own.
                    system.pacing().take();
                    let _: () = jvm.invoke_static("java/lang/Thread", "sleep", "(J)V", (3 * length as i64,)).await?;
                    let outcome: i32 = jvm.get_static_field("test/SoundThread", "outcome", "I").await?;
                    assert_eq!(outcome, 0, "loop() returned while the clip was looping");
                    let pacing = system.pacing().take().summary_json();
                    assert!(
                        pacing.contains("\"sleeps\":1,"),
                        "the waiting thread slept beside this test's one sleep: {pacing}"
                    );

                    if method == "open" {
                        let bytes = smaf();
                        let mut data = jvm.instantiate_array("B", bytes.len()).await?;
                        jvm.store_array(&mut data, 0, bytes.iter().map(|&x| x as i8)).await?;
                        let _: () = jvm
                            .invoke_virtual(&clip, "net/wie/WieAudioClip", "open", "([BII)V", (data, 0, bytes.len() as i32))
                            .await?;
                    } else {
                        let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", method, "()V", ()).await?;
                    }
                    let _: () = jvm.invoke_static("java/lang/Thread", "yield", "()V", ()).await?;
                    let outcome: i32 = jvm.get_static_field("test/SoundThread", "outcome", "I").await?;
                    assert_eq!(outcome, expected, "{method}() did not end loop() as expected");

                    Ok(())
                },
            );
            assert!(result.is_ok(), "{method}: {result:?}");
            let shape: Vec<(&str, bool)> = log
                .lock()
                .iter()
                .map(|command| match command {
                    AudioCommand::Play { repeat, .. } => ("play", *repeat),
                    AudioCommand::Stop { .. } => ("stop", false),
                })
                .collect();
            // One start for the whole wait, and whatever ended it stopped the sound.
            assert_eq!(shape, [("play", true), ("stop", false)], "{method}");
        }
    }

    /// A stop() inside `synchronized (clip)` lands while the sound thread is still waiting to enter
    /// that monitor to park: nobody is parked yet, so its notify wakes no one. The thread must see
    /// the stop once it gets in rather than park on a loop that has already been ended.
    #[test]
    fn a_stop_made_while_the_sound_thread_waits_to_park_is_not_lost() {
        let result = run_jvm_test_with_system(
            Box::new([wie_midp::get_protos().into(), get_protos().into(), Box::new([SoundThread::as_proto()])]),
            Box::new(TestPlatform::with_clock(TestClock::stepping(1))),
            move |jvm, _system| async move {
                let (clip, runnable) = open_sound_thread_clip(&jvm).await?;
                jvm.put_static_field("test/SoundThread", "loops", "Z", true).await?;
                jvm.monitor_enter(&clip).await?;
                let thread = jvm.new_class("java/lang/Thread", "(Ljava/lang/Runnable;)V", (runnable,)).await?;
                let _: () = jvm.invoke_virtual(&thread, "java/lang/Thread", "start", "()V", ()).await?;
                let _: () = jvm.invoke_static("java/lang/Thread", "sleep", "(J)V", (100i64,)).await?;
                let _: () = jvm.invoke_virtual(&clip, "net/wie/WieAudioClip", "stop", "()V", ()).await?;
                jvm.monitor_exit(&clip).await?;
                let _: () = jvm.invoke_static("java/lang/Thread", "yield", "()V", ()).await?;
                let outcome: i32 = jvm.get_static_field("test/SoundThread", "outcome", "I").await?;
                assert_eq!(outcome, 2, "the stop() was lost: loop() is still waiting");

                Ok(())
            },
        );
        assert!(result.is_ok(), "{result:?}");
    }
}
