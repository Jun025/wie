use alloc::{boxed::Box, format, string::String, vec, vec::Vec};

use jvm::{ClassInstance, Jvm, runtime::JavaLangString};
use wipi_types::wipic::{WIPICIndirectPtr, WIPICWord};

use wie_backend::{AsyncCallable, Event, Instant, System};
use wie_core_arm::{Allocator, ArmCore};
use wie_jvm_support::{JvmSupport, gc_clock};
use wie_util::{ByteRead, ByteWrite, Result, WieError, read_generic, write_generic};
use wie_wipi_c::{WIPICContext, WIPICMethodBody};

use crate::runtime::with_arm_context;

// `alloc`/`free` live outside the impl so the free(NULL) guard can be tested with a bare
// `ArmCore` — building an `LgtWIPICContext` needs a full `Jvm`, which is why the guard went
// untested (and silently vanished in the base swap #161) the first time.
fn alloc_indirect(core: &mut ArmCore, size: WIPICWord) -> Result<WIPICIndirectPtr> {
    let address = Allocator::alloc(core, size + size_of::<WIPICWord>() as WIPICWord)?;
    write_generic(core, address, size)?;

    Ok(WIPICIndirectPtr(address + size_of::<WIPICWord>() as WIPICWord))
}

fn free_indirect(core: &mut ArmCore, memory: WIPICIndirectPtr) -> Result<()> {
    // Freeing a null handle is a defined no-op (C `free(NULL)` / `MC_knlFree(NULL)`).
    // 메탈슬러그 서바이벌 calls `MC_grpDestroyOffScreenFrameBuffer(0)` at boot; without this the
    // `- 4` below underflows and panics the host. Pre-swap `0942b0fb` had this guard; the upstream
    // base swap (#161) replaced the file and dropped it.
    if memory.0 == 0 {
        return Ok(());
    }

    let base_address = memory.0 - size_of::<WIPICWord>() as WIPICWord;

    let size: WIPICWord = read_generic(core, base_address)?;
    Allocator::free(core, base_address, size + size_of::<WIPICWord>() as WIPICWord)
}

// mostly same as ktf's one, can we merge those?
#[derive(Clone)]
pub struct LgtWIPICContext {
    core: ArmCore,
    system: System,
    jvm: Jvm,
}

impl LgtWIPICContext {
    // A Java exception on this path (fe76e641bb3d: an allocation failure) is an error, not a panic.
    async fn jar_resource(&self, name: &str) -> Result<Option<Vec<u8>>> {
        match JvmSupport::jar_resource(&self.jvm, &self.system, name).await {
            Ok(data) => Ok(data),
            Err(error) => Err(JvmSupport::to_wie_err(&self.jvm, error).await),
        }
    }

    pub fn new(core: ArmCore, system: System, jvm: Jvm) -> Self {
        Self { core, system, jvm }
    }

    // A timer callback and a resource read are where a Clet's garbage goes: see `gc_clock`.
    fn collect_garbage_if_due(&self) -> Result<()> {
        gc_clock::collect_garbage_if_due(&self.jvm, &self.system, self.core.id())
    }
}

#[async_trait::async_trait]
impl WIPICContext for LgtWIPICContext {
    fn alloc_raw(&mut self, size: WIPICWord) -> Result<WIPICWord> {
        Allocator::alloc(&mut self.core, size)
    }

    fn alloc(&mut self, size: WIPICWord) -> Result<WIPICIndirectPtr> {
        alloc_indirect(&mut self.core, size)
    }

    fn free(&mut self, memory: WIPICIndirectPtr) -> Result<()> {
        free_indirect(&mut self.core, memory)
    }

    fn free_raw(&mut self, address: WIPICWord, size: WIPICWord) -> Result<()> {
        Allocator::free(&mut self.core, address, size)?;

        Ok(())
    }

    fn data_ptr(&self, memory: WIPICIndirectPtr) -> Result<WIPICWord> {
        Ok(memory.0)
    }

    fn system(&mut self) -> &mut System {
        &mut self.system
    }

    async fn call_function(&mut self, address: WIPICWord, args: &[WIPICWord]) -> Result<WIPICWord> {
        self.core
            .run_function(address, args)
            .await
            .map_err(|error| with_arm_context(&self.core, error))
    }

    fn spawn(&mut self, callback: WIPICMethodBody) -> Result<()> {
        struct SpawnProxy {
            context: LgtWIPICContext,
            callback: WIPICMethodBody,
        }

        impl AsyncCallable<Result<()>> for SpawnProxy {
            async fn call(mut self) -> Result<()> {
                self.context.jvm.attach_thread(None).await.unwrap();
                wie_wipi_c::call_spawned(&mut self.context, &self.callback).await?;
                self.context.jvm.detach_thread().unwrap();

                Ok(())
            }
        }

        self.system.spawn(SpawnProxy {
            context: self.clone(),
            callback,
        });

        Ok(())
    }

    async fn java_property(&self, name: &str) -> Result<Option<String>> {
        let name = JavaLangString::from_rust_string(&self.jvm, name).await.unwrap();
        let value: Option<Box<dyn ClassInstance>> = self
            .jvm
            .invoke_static("java/lang/System", "getProperty", "(Ljava/lang/String;)Ljava/lang/String;", (name,))
            .await
            .unwrap();

        Ok(match value {
            Some(value) => Some(JavaLangString::to_rust_string(&self.jvm, &value).await.unwrap()),
            None => None,
        })
    }

    async fn get_resource_size(&self, name: &str) -> Result<Option<usize>> {
        // The jar's directory says how long an entry is: nothing is opened to ask. A Clet asks by
        // `MC_knlGetResourceID` and then reads by `MC_knlGetResource`, which opened every resource twice.
        let in_jar = match self.system.jar_resource_size(name.trim_start_matches('/')).await {
            Some(size) => size,
            None => self.jar_resource(name).await?.map(|data| data.len()),
        };
        if in_jar.is_some() {
            return Ok(in_jar);
        }
        self.collect_garbage_if_due()?;

        Ok(self.system.filesystem().size(name).await)
    }

    async fn read_resource(&self, name: &str) -> Result<Vec<u8>> {
        if let Some(data) = self.jar_resource(name).await? {
            return Ok(data);
        }

        let Some(size) = self.system.filesystem().size(name).await else {
            return Err(WieError::FatalError(format!("Missing resource: {name}")));
        };
        let mut data = vec![0; size];
        let read = self.system.filesystem().read(name, 0, size, &mut data).await.unwrap_or(0);
        data.truncate(read);

        self.collect_garbage_if_due()?;

        Ok(data)
    }

    fn set_timer(&mut self, due: Instant, pace_from: u64, callback: WIPICMethodBody) {
        let context = self.clone();

        self.system().event_queue().push(Event::guest_timer(due, pace_from, move || {
            let mut context = context.clone();

            async move {
                callback.call(&mut context, Box::new([])).await?;
                context.collect_garbage_if_due()
            }
        }))
    }
}

impl ByteRead for LgtWIPICContext {
    fn read_bytes(&self, address: WIPICWord, result: &mut [u8]) -> wie_util::Result<usize> {
        self.core.read_bytes(address, result)
    }
}

impl ByteWrite for LgtWIPICContext {
    fn write_bytes(&mut self, address: WIPICWord, data: &[u8]) -> wie_util::Result<()> {
        self.core.write_bytes(address, data)
    }
}

#[cfg(test)]
mod tests {
    use wipi_types::wipic::WIPICIndirectPtr;

    use wie_core_arm::{Allocator, ArmCore};
    use wie_util::Result;

    use super::{alloc_indirect, free_indirect};

    /// A timer callback collects: the `collect_garbage_if_due` call in `set_timer`'s event is what
    /// keeps a Clet's heap from filling, and nothing else in `cargo test --all` reaches it — no LGT
    /// fixture arms a timer. Without that call 0266ca417880 died of heap exhaustion at 404.7 s
    /// (docs/report/0490 §1·§5) while every test stayed green. This locks the call site only; the
    /// schedule is `gc_clock`'s `collection_waits_a_second_and_for_its_cost`.
    #[test]
    fn a_timer_callback_collects_garbage() -> Result<()> {
        use alloc::{boxed::Box, sync::Arc, vec::Vec};
        use core::sync::atomic::{AtomicBool, Ordering};

        use test_utils::{TestClock, TestPlatform};
        use wie_backend::{DefaultTaskRunner, Event, System};
        use wie_util::WieError;
        use wie_wipi_c::{MethodBody, WIPICContext, WIPICResult};

        use wie_jvm_support::gc_clock::GcClock;

        use super::LgtWIPICContext;
        use crate::runtime::java::init_jvm;

        struct Noop;

        #[async_trait::async_trait]
        impl MethodBody<WieError> for Noop {
            async fn call(&self, _: &mut dyn WIPICContext, _: Box<[u32]>) -> Result<WIPICResult> {
                Ok(WIPICResult { results: Vec::new() })
            }
        }

        // Past the first interval, so the first collection is due; stepping, because with a frozen
        // clock this test hung (measured).
        let clock = TestClock::stepping(1);
        clock.set(50_000);
        let mut system = System::new(Box::new(TestPlatform::with_clock(clock)), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let (done_task, system_task) = (done.clone(), system.clone());

        system.spawn(async move || {
            let (jvm, core, _) = init_jvm(&system_task).await?;
            let id = core.id();
            let mut context = LgtWIPICContext::new(core, system_task.clone(), jvm);
            context.set_timer(system_task.platform().now(), u64::MAX, Box::new(Noop));

            let Some(Event::Timer { callback, .. }) = system_task.event_queue().pop() else {
                panic!("set_timer pushed no timer event");
            };
            // an earlier core at this address may have left its clock behind
            GcClock::record(id, 0, 0);
            let before = system_task.platform().now().raw();
            callback().await?;
            assert!(GcClock::of(id).last > before, "the timer callback did not collect");

            done_task.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// `MC_knlGetResourceID` and `MC_knlGetResource` read the class path's jar themselves. The JVM here
    /// has no jar on its class path, so its loader finds nothing: an answer can only be the direct one.
    /// A name the jar does not hold is still looked for among the files.
    #[test]
    fn a_resource_is_read_from_the_jar_without_the_class_loader() -> Result<()> {
        use alloc::{boxed::Box, sync::Arc};
        use core::sync::atomic::{AtomicBool, Ordering};

        use test_utils::{TestPlatform, stored_zip};
        use wie_backend::{DefaultTaskRunner, System};
        use wie_wipi_c::WIPICContext;

        use super::LgtWIPICContext;
        use crate::runtime::java::init_jvm;

        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let (done, system_task) = (Arc::new(AtomicBool::new(false)), system.clone());
        let done_task = done.clone();

        system.spawn(async move || {
            let (jvm, core, _) = init_jvm(&system_task).await?;
            system_task.filesystem().add_virtual("t.jar", stored_zip(&[("res.bin", b"in the jar")]));
            system_task.filesystem().add_virtual("loose.bin", b"loose".to_vec());
            system_task.set_class_path_jar("t.jar");
            let context = LgtWIPICContext::new(core, system_task.clone(), jvm);

            for name in ["res.bin", "/res.bin"] {
                assert_eq!(context.get_resource_size(name).await?, Some(10), "{name}");
                assert_eq!(context.read_resource(name).await?, b"in the jar", "{name}");
            }
            assert_eq!(context.get_resource_size("loose.bin").await?, Some(5));
            assert_eq!(context.read_resource("loose.bin").await?, b"loose");
            assert_eq!(context.get_resource_size("none.bin").await?, None);

            // The length is the directory's — nothing is inflated to say it: this entry's data does not read.
            let mut broken = stored_zip(&[("res.bin", b"in the jar")]);
            let data = broken.windows(10).position(|bytes| bytes == b"in the jar").unwrap();
            broken[data] ^= 1;
            system_task.filesystem().add_virtual("broken.jar", broken);
            system_task.set_class_path_jar("broken.jar");
            assert_eq!(context.get_resource_size("res.bin").await?, Some(10));
            assert!(context.read_resource("res.bin").await.is_err());

            done_task.store(true, Ordering::Relaxed);
            Ok(())
        });
        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// A name the jar does not hold is a place to collect, not a collection — `MC_knlGetResourceID`
    /// asking for it, or `MC_knlGetResource` reading it from the files: both ask the emulator's clock
    /// (`gc_clock`), as the timer callback does. Each used to collect every time (docs/report/0664 §7-2:
    /// 7% of 3cc7a9b4cb15's browser boot); a Clet that arms no timer still has these two places.
    #[test]
    fn a_resource_outside_the_jar_collects_when_the_clock_says_so() -> Result<()> {
        use alloc::{boxed::Box, sync::Arc};
        use core::sync::atomic::{AtomicBool, Ordering};

        use jvm::runtime::JavaLangString;
        use test_utils::{TestClock, TestPlatform};
        use wie_backend::{DefaultTaskRunner, System};
        use wie_jvm_support::gc_clock::GcClock;
        use wie_wipi_c::WIPICContext;

        use super::LgtWIPICContext;
        use crate::runtime::java::init_jvm;

        // stepping, as `a_timer_callback_collects_garbage`: a tenth of a millisecond a read, so the
        // intervals below are the hands' and a collection costs no whole millisecond
        let clock = TestClock::stepping_micros(100);
        clock.set(50_000);
        let hands = clock.clone();
        let mut system = System::new(Box::new(TestPlatform::with_clock(clock)), "", "", DefaultTaskRunner);
        let (done, system_task) = (Arc::new(AtomicBool::new(false)), system.clone());
        let done_task = done.clone();

        system.spawn(async move || {
            let (jvm, core, _) = init_jvm(&system_task).await?;
            system_task.filesystem().add_virtual("loose.bin", b"loose".to_vec());
            GcClock::record(core.id(), 0, 0);
            let context = LgtWIPICContext::new(core, system_task.clone(), jvm.clone());
            let garbage = async || {
                let frame = jvm.push_native_frame(&[]);
                let _ = JavaLangString::from_rust_string(&jvm, "garbage").await.unwrap();
                drop(frame);
            };

            garbage().await;
            assert_eq!(context.get_resource_size("none.bin").await?, None);
            assert_eq!(jvm.collect_garbage().unwrap(), 0, "a lookup that finds the clock due collects");

            hands.advance(900);
            garbage().await;
            assert_eq!(context.get_resource_size("none.bin").await?, None);
            assert_eq!(context.read_resource("loose.bin").await?, b"loose");
            assert!(
                jvm.collect_garbage().unwrap() > 0,
                "nothing collects within a second of the last collection"
            );

            hands.advance(1000);
            garbage().await;
            assert_eq!(context.read_resource("loose.bin").await?, b"loose");
            assert_eq!(jvm.collect_garbage().unwrap(), 0, "a read from the files a second after it collects");

            hands.advance(1000);
            garbage().await;
            assert_eq!(context.get_resource_size("none.bin").await?, None);
            assert_eq!(jvm.collect_garbage().unwrap(), 0, "and so does a lookup, another second on");

            done_task.store(true, Ordering::Relaxed);
            Ok(())
        });
        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// A spawned callback (clip status, socket) goes in through `wie_wipi_c::call_spawned`: it runs
    /// holding the others. This locks the call site only — the wait and its cap are `wie-wipi-c`'s
    /// tests; with the direct `callback.call` back here every one of those stayed green.
    #[test]
    fn a_spawned_callback_runs_held() -> Result<()> {
        use alloc::{boxed::Box, sync::Arc, vec::Vec};
        use core::{
            future::Future,
            pin::Pin,
            sync::atomic::{AtomicBool, Ordering},
        };

        use test_utils::TestPlatform;
        use wie_backend::{System, TaskRunner};
        use wie_util::WieError;
        use wie_wipi_c::{MethodBody, WIPICContext, WIPICResult};

        use super::LgtWIPICContext;
        use crate::runtime::java::init_jvm;

        struct OneHold(AtomicBool);

        #[async_trait::async_trait]
        impl TaskRunner for OneHold {
            async fn run(&self, future: Pin<Box<dyn Future<Output = Result<()>> + Send>>) -> Result<()> {
                future.await
            }

            fn hold_others(&self, on: bool) -> bool {
                self.0.swap(on, Ordering::Relaxed)
            }
        }

        struct Probe(Arc<AtomicBool>, Arc<AtomicBool>);

        #[async_trait::async_trait]
        impl MethodBody<WieError> for Probe {
            async fn call(&self, context: &mut dyn WIPICContext, _: Box<[u32]>) -> Result<WIPICResult> {
                self.0.store(context.system().guest_hold_others(true), Ordering::Relaxed);
                self.1.store(true, Ordering::Relaxed);
                Ok(WIPICResult { results: Vec::new() })
            }
        }

        let mut system = System::new(Box::new(TestPlatform::new()), "", "", OneHold(AtomicBool::new(false)));
        let (held, ran) = (Arc::new(AtomicBool::new(false)), Arc::new(AtomicBool::new(false)));
        let (held_task, ran_task) = (held.clone(), ran.clone());
        let system_task = system.clone();

        system.spawn(async move || {
            let (jvm, core, _) = init_jvm(&system_task).await?;
            LgtWIPICContext::new(core, system_task.clone(), jvm).spawn(Box::new(Probe(held_task, ran_task)))
        });
        for _ in 0..1000 {
            if ran.load(Ordering::Relaxed) {
                break;
            }
            system.tick()?;
        }
        assert!(ran.load(Ordering::Relaxed), "the spawned callback ran");
        assert!(held.load(Ordering::Relaxed));
        Ok(())
    }

    /// `free(NULL)` is a no-op, and a real handle still frees.
    ///
    /// The guard is what keeps 메탈슬러그 서바이벌 booting (`MC_grpDestroyOffScreenFrameBuffer(0)`).
    /// It had no test, so the base swap (#161) dropped it without a single red; #265 restored it,
    /// still untested. Removing the guard makes `0 - 4` underflow, which panics this test.
    #[test]
    fn free_null_handle_is_a_no_op_and_real_handle_still_frees() -> Result<()> {
        let mut core = ArmCore::new(wie_backend::Options {
            enable_gdbserver: false,
            aot: None,
            profile: None,
        })?;
        Allocator::init(&mut core)?;

        free_indirect(&mut core, WIPICIndirectPtr(0))?;

        // The non-null path is unchanged: alloc → free → the same block is handed out again.
        let first = alloc_indirect(&mut core, 16)?;
        free_indirect(&mut core, first)?;
        let again = alloc_indirect(&mut core, 16)?;
        assert_eq!(again.0, first.0);

        Ok(())
    }
}
