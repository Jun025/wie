use alloc::{borrow::Cow, boxed::Box, string::String, sync::Arc, vec::Vec};
use core::{
    ops::{Deref, DerefMut},
    pin::Pin,
    sync::atomic::{AtomicU32, AtomicU64, Ordering},
};

use jvm::{ClassDefinition, ClassInstance, ExternalRoots, Field, JavaValue, Jvm, Method, Result as JvmResult};
use jvm_bytecode::{ArrayClassDefinitionImpl, ClassDefinitionImpl};
use jvm_class_proto::JavaClassProto;
use jvm_types::{ClassAccessFlags, MethodAccessFlags};

use wie_backend::YieldFuture;

use crate::class_patches::ForcedBool;

pub trait JvmImplementation: Clone {
    fn external_roots(&self) -> Option<Box<dyn ExternalRoots>> {
        None
    }

    #[allow(clippy::type_complexity)]
    fn define_class_rust<'a, C, Context>(
        &'a self,
        jvm: &'a Jvm,
        proto: JavaClassProto<C>,
        context: Context,
    ) -> Pin<Box<dyn Future<Output = JvmResult<Box<dyn ClassDefinition>>> + Send + 'a>>
    // XXX we get one type is more general error if we use impl Future
    where
        C: ?Sized + 'static + Send,
        Context: Sync + Send + DerefMut + Deref<Target = C> + Clone + 'static;
    fn define_array_class(&self, jvm: &Jvm, element_type_name: &str) -> impl Future<Output = JvmResult<Box<dyn ClassDefinition>>> + Send;
}

#[derive(Clone)]
pub struct RustJavaJvmImplementation;

impl JvmImplementation for RustJavaJvmImplementation {
    fn define_class_rust<'a, C, Context>(
        &'a self,
        jvm: &'a Jvm,
        proto: JavaClassProto<C>,
        context: Context,
    ) -> Pin<Box<dyn Future<Output = JvmResult<Box<dyn ClassDefinition>>> + Send + 'a>>
    where
        C: ?Sized + 'static + Send,
        Context: Sync + Send + DerefMut + Deref<Target = C> + Clone + 'static,
    {
        Box::pin(InheritedMethods::wrap(
            jvm,
            ClassDefinitionImpl::from_class_proto(proto, context),
            None,
            &[],
        ))
    }

    async fn define_array_class(&self, _jvm: &Jvm, element_type_name: &str) -> JvmResult<Box<dyn ClassDefinition>> {
        Ok(Box::new(ArrayClassDefinitionImpl::new(element_type_name)))
    }
}

/// Lets `method()` answer for methods the class inherits, so `invokespecial` resolves the way
/// JVMS §5.4.3.3 says: in the named class *and its superclasses*.
///
/// The pinned `jvm` crate's `invoke_special` asks the named class alone, so a subclass's
/// `super.getHeight()` — which javac compiles to `invokespecial` naming the direct superclass —
/// raised NoSuchMethodError whenever that superclass only inherited the method (Canvas from
/// Displayable, 2026-09-27 census). The crate comes from crates.io, so the lookup is widened here,
/// at the two places wie hands it a class definition, instead of in the crate.
///
/// Only instance methods that a subclass can inherit are widened: not `<init>`/`<clinit>` (a
/// constructor or initializer is never inherited), not `static` (`invokestatic` already walks the
/// hierarchy, and answering here would synchronize an inherited `static synchronized` method on
/// the wrong class), not `private`.
///
/// Error class differs from JVMS on malformed bytecode only: §5.4.3.3 finds a superclass's
/// `private`/`static` method and then fails with IllegalAccessError/IncompatibleClassChangeError;
/// here it is not found, so NoSuchMethodError. javac output never reaches that case.
///
/// KTF and LGT do not get this: they define classes through their own `JvmImplementation`.
///
/// ponytail: virtual dispatch now finds an inherited method at the subclass, so its frame names
/// the subclass rather than the declaring class — cosmetic in stack traces, and the class loader
/// derived from that frame is the subclass's, which delegates to the one it replaces. Drop this
/// once the pinned crate's `invoke_special` walks superclasses itself.
#[derive(Clone, Debug)]
pub(crate) struct InheritedMethods {
    inner: ClassDefinitionImpl,
    super_class: Option<Box<dyn ClassDefinition>>,
    // `Some` for a class defined from guest bytecode: its own methods yield, see `Preemptible`.
    guest_calls: Option<GuestCalls>,
    // Non-empty only for a class `class_patches` names: those methods answer without running.
    forced: &'static [ForcedBool],
}

impl InheritedMethods {
    pub(crate) async fn wrap(
        jvm: &Jvm,
        inner: ClassDefinitionImpl,
        guest_calls: Option<GuestCalls>,
        forced: &'static [ForcedBool],
    ) -> JvmResult<Box<dyn ClassDefinition>> {
        // The JVM resolves the superclass right after this returns anyway; doing it first only
        // moves it earlier, through the same loader (the one calling defineClass).
        let super_class = match ClassDefinition::super_class_name(&inner) {
            Some(name) => Some(jvm.resolve_class(&name).await?.definition),
            None => None,
        };

        Ok(Box::new(Self {
            inner,
            super_class,
            guest_calls,
            forced,
        }))
    }
}

#[async_trait::async_trait]
impl ClassDefinition for InheritedMethods {
    fn name(&self) -> Cow<'_, str> {
        ClassDefinition::name(&self.inner)
    }

    fn super_class_name(&self) -> Option<String> {
        ClassDefinition::super_class_name(&self.inner)
    }

    fn interface_names(&self) -> Vec<String> {
        ClassDefinition::interface_names(&self.inner)
    }

    fn access_flags(&self) -> ClassAccessFlags {
        ClassDefinition::access_flags(&self.inner)
    }

    async fn instantiate(&self, jvm: &Jvm) -> JvmResult<Box<dyn ClassInstance>> {
        ClassDefinition::instantiate(&self.inner, jvm).await
    }

    async fn prepare(&self, jvm: &Jvm) -> JvmResult<()> {
        ClassDefinition::prepare(&self.inner, jvm).await
    }

    fn method(&self, name: &str, descriptor: &str, is_static: bool) -> Option<Box<dyn Method>> {
        if let Some(method) = ClassDefinition::method(&self.inner, name, descriptor, is_static) {
            if let Some(forced) = self.forced.iter().find(|x| x.name == name && x.descriptor == descriptor) {
                return Some(Box::new(ForcedBoolMethod {
                    inner: method,
                    value: forced.value,
                }));
            }
            return Some(match &self.guest_calls {
                Some(calls) => Box::new(Preemptible {
                    inner: method,
                    calls: calls.clone(),
                }),
                None => method,
            });
        }
        if is_static || name.starts_with('<') {
            return None;
        }

        self.super_class
            .as_ref()?
            .method(name, descriptor, false)
            .filter(|method| !method.access_flags().contains(MethodAccessFlags::PRIVATE))
    }

    fn field(&self, name: &str, descriptor: &str, is_static: bool) -> Option<Box<dyn Field>> {
        ClassDefinition::field(&self.inner, name, descriptor, is_static)
    }

    fn fields(&self) -> Vec<Box<dyn Field>> {
        ClassDefinition::fields(&self.inner)
    }

    fn get_static_field(&self, field: &dyn Field) -> JvmResult<JavaValue> {
        ClassDefinition::get_static_field(&self.inner, field)
    }

    fn put_static_field(&mut self, field: &dyn Field, value: JavaValue) -> JvmResult<()> {
        ClassDefinition::put_static_field(&mut self.inner, field, value)
    }
}

/// Guest bytecode method calls a JVM runs between two forced yields.
///
/// The pinned `jvm-bytecode` interpreter never returns `Pending` on its own: a guest thread that
/// computes without calling `Thread.sleep`/`yield`/`wait` holds the executor for as long as it
/// computes. loveme interprets Lua in `startApp` for 30 s and more without a single yield, so
/// `tick` — and with it `wie_validate --timeout` and the browser's frame — did not return
/// (`docs/report/0485` §4). The ARM core already yields every `INSTRUCTIONS_PER_YIELD`; this is
/// the same thing for the bytecode JVM, counted at method entry because the interpreter loop
/// lives in a crates.io crate and method entry is the one place wie hands it code.
///
/// A loop that never calls a method is not covered; LuaJ, and every guest seen so far, calls.
///
/// Measured, not chosen (`docs/report/0488`): loveme's ticks averaged 126 ms at 10 000, 33 ms at
/// 2 500 and 23 ms at 1 000 (load ~27, 14 ms budget), while 86 SKT/J2ME titles painted the same
/// at 1 000 as with no forced yield (median ratio 1.000). Raising it lengthens the worst tick a
/// non-yielding guest can hold; lowering it buys little more, since the yield costs one executor
/// step against ~1 000 interpreted calls.
pub(crate) const GUEST_CALLS_PER_YIELD: u32 = 1_000;

/// Guest method calls since the last forced yield, shared by every class one runtime defines; and
/// where each is counted for good — the system's count, which it splits by thread
/// (`System::guest_method_entries`).
#[derive(Clone, Debug)]
pub(crate) struct GuestCalls(Arc<AtomicU32>, Arc<AtomicU64>);

impl GuestCalls {
    pub(crate) fn new(entries: Arc<AtomicU64>) -> Self {
        Self(Arc::default(), entries)
    }
}

/// A guest method answered with a fixed boolean, its body never entered — see `class_patches`.
///
/// `inner` is kept for the method's own identity (`name`/`descriptor`/`access_flags`), which a
/// caller reads; only `run` is replaced.
#[derive(Debug)]
struct ForcedBoolMethod {
    inner: Box<dyn Method>,
    value: bool,
}

#[async_trait::async_trait]
impl Method for ForcedBoolMethod {
    fn name(&self) -> Cow<'_, str> {
        self.inner.name()
    }

    fn descriptor(&self) -> Cow<'_, str> {
        self.inner.descriptor()
    }

    fn access_flags(&self) -> MethodAccessFlags {
        self.inner.access_flags()
    }

    async fn run(&self, _jvm: &Jvm, _args: Box<[JavaValue]>) -> JvmResult<JavaValue> {
        Ok(JavaValue::Boolean(self.value))
    }
}

#[derive(Debug)]
struct Preemptible {
    inner: Box<dyn Method>,
    calls: GuestCalls,
}

#[async_trait::async_trait]
impl Method for Preemptible {
    fn name(&self) -> Cow<'_, str> {
        self.inner.name()
    }

    fn descriptor(&self) -> Cow<'_, str> {
        self.inner.descriptor()
    }

    fn access_flags(&self) -> MethodAccessFlags {
        self.inner.access_flags()
    }

    async fn run(&self, jvm: &Jvm, args: Box<[JavaValue]>) -> JvmResult<JavaValue> {
        // A guest method could already suspend (sleep, yield, wait, a contended monitor), so every
        // caller already copes with it not finishing in one poll; this adds no new kind of suspension.
        self.calls.1.fetch_add(1, Ordering::Relaxed);
        if self.calls.0.fetch_add(1, Ordering::Relaxed) + 1 >= GUEST_CALLS_PER_YIELD {
            self.calls.0.store(0, Ordering::Relaxed);
            YieldFuture::new().await;
        }
        self.inner.run(jvm, args).await
    }
}

#[cfg(test)]
mod tests {
    use alloc::{boxed::Box, sync::Arc, vec::Vec};
    use core::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, Ordering};

    use jvm::{ClassInstanceRef, JavaError, Jvm, Result as JvmResult, runtime::JavaLangString};

    use test_utils::{TestClock, TestPlatform, run_jvm_test, run_jvm_test_with_system};
    use wie_backend::{System, YieldFuture};
    use wie_util::Result;

    use super::GUEST_CALLS_PER_YIELD;

    fn utf8(out: &mut Vec<u8>, s: &str) {
        out.push(1);
        out.extend_from_slice(&(s.len() as u16).to_be_bytes());
        out.extend_from_slice(s.as_bytes());
    }

    // A `public static` method whose only attribute is its code; `Code` is constant #11 in both classes here.
    fn method(out: &mut Vec<u8>, name: u16, descriptor: u16, max_stack: u16, max_locals: u16, code: &[u8]) {
        out.extend_from_slice(&[0x00, 0x09]); // public static
        out.extend_from_slice(&name.to_be_bytes());
        out.extend_from_slice(&descriptor.to_be_bytes());
        out.extend_from_slice(&[0x00, 0x01, 0x00, 11]); // one attribute: Code (#11)
        out.extend_from_slice(&(12 + code.len() as u32).to_be_bytes());
        out.extend_from_slice(&max_stack.to_be_bytes());
        out.extend_from_slice(&max_locals.to_be_bytes());
        out.extend_from_slice(&(code.len() as u32).to_be_bytes());
        out.extend_from_slice(code);
        out.extend_from_slice(&[0, 0, 0, 0]); // no exception table, no attributes
    }

    async fn define(jvm: &Jvm, name: &str, data: Vec<u8>) -> JvmResult<()> {
        let loader: ClassInstanceRef<()> = jvm
            .invoke_static("java/lang/ClassLoader", "getSystemClassLoader", "()Ljava/lang/ClassLoader;", ())
            .await?;
        let mut bytes = jvm.instantiate_array("B", data.len()).await?;
        jvm.store_array(&mut bytes, 0, data.iter().map(|&b| b as i8).collect::<Vec<_>>()).await?;
        let name = JavaLangString::from_rust_string(jvm, name).await?;
        let _: ClassInstanceRef<()> = jvm
            .invoke_virtual(
                &loader,
                "java/lang/ClassLoader",
                "defineClass",
                "(Ljava/lang/String;[BII)Ljava/lang/Class;",
                (name, bytes, 0, data.len() as i32),
            )
            .await?;
        Ok(())
    }

    /// `public class Spin { public static void nop() {} public static void run(int n) { for (int i = 0; i < n; i++) nop(); } }`,
    /// assembled by hand (class version 49: no StackMapTable) — a guest that computes without
    /// ever sleeping or yielding, the shape loveme's Lua interpreter has.
    fn spin_class() -> Vec<u8> {
        let mut out = Vec::from([0xca, 0xfe, 0xba, 0xbe, 0, 0, 0, 49, 0, 12]);
        utf8(&mut out, "Spin"); // #1
        out.extend_from_slice(&[7, 0, 1]); // #2 Class Spin
        utf8(&mut out, "java/lang/Object"); // #3
        out.extend_from_slice(&[7, 0, 3]); // #4 Class Object
        utf8(&mut out, "nop"); // #5
        utf8(&mut out, "()V"); // #6
        out.extend_from_slice(&[12, 0, 5, 0, 6]); // #7 NameAndType nop:()V
        out.extend_from_slice(&[10, 0, 2, 0, 7]); // #8 Methodref Spin.nop
        utf8(&mut out, "run"); // #9
        utf8(&mut out, "(I)V"); // #10
        utf8(&mut out, "Code"); // #11
        out.extend_from_slice(&[0x00, 0x21, 0, 2, 0, 4, 0, 0, 0, 0, 0, 2]); // public super, this, super, no interfaces/fields, 2 methods
        method(&mut out, 5, 6, 0, 0, &[0xb1]);
        #[rustfmt::skip]
        let run = [
            0x03, 0x3c,             // 0: iconst_0, istore_1
            0x1b, 0x1a,             // 2: iload_1, iload_0
            0xa2, 0x00, 0x0c,       // 4: if_icmpge 16
            0xb8, 0x00, 0x08,       // 7: invokestatic Spin.nop
            0x84, 0x01, 0x01,       // 10: iinc 1 1
            0xa7, 0xff, 0xf5,       // 13: goto 2
            0xb1,                   // 16: return
        ];
        method(&mut out, 9, 10, 2, 2, &run);
        out.extend_from_slice(&[0, 0]); // no class attributes

        out
    }

    /// A guest that never sleeps must still let the host's other tasks run: without a forced
    /// yield the whole loop runs inside one poll, `tick` does not return until it ends, and
    /// `wie_validate --timeout` and the browser's frame wait with it (loveme, `docs/report/0485`).
    #[test]
    fn a_guest_that_never_yields_is_preempted_between_method_calls() -> Result<()> {
        run_jvm_test_with_system(Box::new([]), Box::new(TestPlatform::new()), |jvm, system| async move {
            let polls = Arc::new(AtomicU32::new(0));
            let polls_clone = polls.clone();
            system.spawn(async move || {
                loop {
                    polls_clone.fetch_add(1, Ordering::Relaxed);
                    YieldFuture::new().await;
                }
            });

            define(&jvm, "Spin", spin_class()).await?;

            let before = polls.load(Ordering::Relaxed);
            let _: () = jvm.invoke_static("Spin", "run", "(I)V", (3 * GUEST_CALLS_PER_YIELD as i32,)).await?;
            let after = polls.load(Ordering::Relaxed);

            // 3 budgets' worth of calls is 3 forced yields; the other task runs once in each.
            assert!(after - before >= 2, "the other task ran {} times during the loop", after - before);

            Ok(())
        })
    }

    /// `Wait.run(frames, wait)`: each frame enters eight methods of the game's own (`nop`), then reads
    /// the clock and yields until `wait` ms after — the loop of the titles that fill a browser's
    /// main thread waiting (docs/report/0659 §4). `Wait.work` is the same but enters those eight
    /// methods in every turn of the wait too: a main loop that looks at the time, not a wait.
    ///
    /// ```java
    /// for (int i = 0; i < frames; i++) {
    ///     nop(); /* ×8 */
    ///     long due = System.currentTimeMillis() + wait;
    ///     while (System.currentTimeMillis() - due < 0) { /* work: nop() ×8 */ Thread.yield(); }
    /// }
    /// ```
    fn wait_class() -> Vec<u8> {
        const NOP: [u8; 3] = [0xb8, 0, 8];
        const NOW: [u8; 3] = [0xb8, 0, 17];
        const YIELD: [u8; 3] = [0xb8, 0, 22];
        // A branch back to `target`, and the offset of a forward one at `at` once its target is here.
        fn back(code: &mut Vec<u8>, target: usize) {
            let offset = (target as i16 - code.len() as i16).to_be_bytes();
            code.extend_from_slice(&[0xa7, offset[0], offset[1]]);
        }
        fn here(code: &mut [u8], at: usize) {
            let offset = ((code.len() - at) as u16).to_be_bytes();
            code[at + 1..at + 3].copy_from_slice(&offset);
        }
        // Locals: 0 frames, 1 wait, 2-3 due, 4 i.
        fn code(working: bool) -> Vec<u8> {
            let mut code = Vec::from([0x03, 0x36, 0x04]); // iconst_0, istore 4
            let top = code.len();
            code.extend_from_slice(&[0x15, 0x04, 0x1a]); // iload 4, iload_0
            let done = code.len();
            code.extend_from_slice(&[0xa2, 0, 0]); // if_icmpge done
            (0..8).for_each(|_| code.extend_from_slice(&NOP));
            code.extend_from_slice(&NOW);
            code.extend_from_slice(&[0x1b, 0x85, 0x61, 0x41]); // iload_1, i2l, ladd, lstore_2
            let turn = code.len();
            code.extend_from_slice(&NOW);
            code.extend_from_slice(&[0x20, 0x94]); // lload_2, lcmp
            let out = code.len();
            code.extend_from_slice(&[0x9c, 0, 0]); // ifge out
            if working {
                (0..8).for_each(|_| code.extend_from_slice(&NOP));
            }
            code.extend_from_slice(&YIELD);
            back(&mut code, turn);
            here(&mut code, out);
            code.extend_from_slice(&[0x84, 0x04, 0x01]); // iinc 4 1
            back(&mut code, top);
            here(&mut code, done);
            code.push(0xb1); // return
            code
        }

        let mut out = Vec::from([0xca, 0xfe, 0xba, 0xbe, 0, 0, 0, 49, 0, 24]);
        utf8(&mut out, "Wait"); // #1
        out.extend_from_slice(&[7, 0, 1]); // #2 Class Wait
        utf8(&mut out, "java/lang/Object"); // #3
        out.extend_from_slice(&[7, 0, 3]); // #4 Class Object
        utf8(&mut out, "nop"); // #5
        utf8(&mut out, "()V"); // #6
        out.extend_from_slice(&[12, 0, 5, 0, 6]); // #7 NameAndType nop:()V
        out.extend_from_slice(&[10, 0, 2, 0, 7]); // #8 Methodref Wait.nop
        utf8(&mut out, "run"); // #9
        utf8(&mut out, "(II)V"); // #10
        utf8(&mut out, "Code"); // #11
        utf8(&mut out, "java/lang/System"); // #12
        out.extend_from_slice(&[7, 0, 12]); // #13 Class System
        utf8(&mut out, "currentTimeMillis"); // #14
        utf8(&mut out, "()J"); // #15
        out.extend_from_slice(&[12, 0, 14, 0, 15]); // #16 NameAndType currentTimeMillis:()J
        out.extend_from_slice(&[10, 0, 13, 0, 16]); // #17 Methodref System.currentTimeMillis
        utf8(&mut out, "java/lang/Thread"); // #18
        out.extend_from_slice(&[7, 0, 18]); // #19 Class Thread
        utf8(&mut out, "yield"); // #20
        out.extend_from_slice(&[12, 0, 20, 0, 6]); // #21 NameAndType yield:()V
        out.extend_from_slice(&[10, 0, 19, 0, 21]); // #22 Methodref Thread.yield
        utf8(&mut out, "work"); // #23
        out.extend_from_slice(&[0x00, 0x21, 0, 2, 0, 4, 0, 0, 0, 0, 0, 3]); // public super, this, super, no interfaces/fields, 3 methods
        method(&mut out, 5, 6, 0, 0, &[0xb1]);
        method(&mut out, 9, 10, 4, 5, &code(false));
        method(&mut out, 23, 10, 4, 5, &code(true));
        out.extend_from_slice(&[0, 0]); // no class attributes

        out
    }

    // `Wait.<method>(40, 50)` on a host that comes back for a wake `margin` ms ahead (`None`: one that
    // does not), on a clock that moves 10µs a read. `beside`: another thread enters the game's
    // methods all the while. Returns the waiting thread's yields and the guest ms the 40 frames took.
    fn wait_frames(method: &'static str, margin: Option<u64>, beside: bool) -> Result<(u64, u64)> {
        fn yields(system: &System) -> u64 {
            let json = system.pacing().summary_json();
            let from = json.find("\"yields\":").unwrap() + 9;
            json[from..].split(',').next().unwrap().parse().unwrap()
        }

        let clock = TestClock::stepping_micros(10);
        let platform = margin
            .into_iter()
            .fold(TestPlatform::with_clock(clock.clone()), TestPlatform::with_wake_margin);
        let (took, done) = (Arc::new((AtomicU64::new(0), AtomicU64::new(0))), Arc::new(AtomicBool::new(false)));
        let (took_clone, done_clone) = (took.clone(), done.clone());
        run_jvm_test_with_system(Box::new([]), Box::new(platform), move |jvm, system| async move {
            define(&jvm, "Wait", wait_class()).await?;
            if beside {
                let jvm = jvm.clone();
                system.spawn(async move || {
                    jvm.attach_thread(None).await.unwrap();
                    while !done_clone.load(Ordering::Relaxed) {
                        for _ in 0..16 {
                            let _: () = jvm.invoke_static("Wait", "nop", "()V", ()).await.unwrap();
                        }
                        YieldFuture::new().await;
                    }
                    Ok::<_, wie_util::WieError>(())
                });
            }
            let (yields_before, before) = (yields(&system), clock.peek());
            let _: () = jvm.invoke_static("Wait", method, "(II)V", (40, 50)).await?;
            took_clone.0.store(yields(&system) - yields_before, Ordering::Relaxed);
            took_clone.1.store(clock.peek() - before, Ordering::Relaxed);
            Ok(())
        })?;
        done.store(true, Ordering::Relaxed);
        Ok((took.0.load(Ordering::Relaxed), took.1.load(Ordering::Relaxed)))
    }

    /// A thread that waits for a time by reading the clock in a `Thread.yield` loop fills every tick
    /// of a browser to its budget. On a host that comes back for a wake it sleeps to a millisecond
    /// short of where the loop is guessed to end instead (`System::guest_yield_wait`) — and its
    /// frames end where they did. Through the JVM's own `Thread.yield` and `currentTimeMillis`, since
    /// the only host that turns this on is the browser, which no native run boots.
    #[test]
    fn a_yield_loop_that_waits_for_the_clock_sleeps_toward_its_end() -> Result<()> {
        let (spun, spun_ms) = wait_frames("run", None, false)?;
        let (slept, slept_ms) = wait_frames("run", Some(3), false)?;
        // 40 frames of 50ms. The first 17 loops are what a guess is made from; each after that is two
        // yields, the sleep, and the last millisecond's worth.
        assert!(spun_ms >= 2_000, "{spun_ms}");
        assert!(slept * 2 < spun, "yields {spun} -> {slept}");
        // No frame is late for it: the 40 take the same guest time, to the millisecond a wake lands in.
        assert!(slept_ms <= spun_ms + 1, "{spun_ms}ms -> {slept_ms}ms");

        // Another thread running the game's methods meanwhile does not make the waiting one look at
        // work: entries are counted per thread.
        let (beside, beside_ms) = wait_frames("run", None, true)?;
        let (beside_slept, beside_slept_ms) = wait_frames("run", Some(3), true)?;
        assert!(beside_slept * 2 < beside, "yields {beside} -> {beside_slept}");
        assert!(beside_slept_ms <= beside_ms + 1, "{beside_ms}ms -> {beside_slept_ms}ms");

        // A loop that runs the game's own methods every turn is the game at work, and is left to it:
        // the same yields, the same time, on either host.
        assert_eq!(wait_frames("work", Some(3), false)?, wait_frames("work", None, false)?);
        // And a host that does not come back for a wake has nothing to sleep toward.
        assert_eq!(wait_frames("run", None, false)?, (spun, spun_ms));
        Ok(())
    }

    #[test]
    fn invokespecial_finds_inherited_methods_but_not_constructors() -> Result<()> {
        run_jvm_test(Box::new([]), |jvm| async move {
            let integer: ClassInstanceRef<()> = jvm.new_class("java/lang/Integer", "(I)V", (7,)).await?.into();

            // Number declares no hashCode; Object does (JVMS §5.4.3.3 walks the superclasses).
            let _: i32 = jvm.invoke_special(&integer, "java/lang/Number", "hashCode", "()I", ()).await?;

            // Integer has no ()V constructor; Number's must not stand in for it.
            let Err(JavaError::JavaException(err)) = jvm.invoke_special::<_, ()>(&integer, "java/lang/Integer", "<init>", "()V", ()).await else {
                panic!("an inherited <init> was found");
            };
            assert_eq!(err.class_definition().name(), "java/lang/NoSuchMethodError");

            Ok(())
        })
    }
}
