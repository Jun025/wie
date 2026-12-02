use alloc::{boxed::Box, sync::Arc, vec::Vec};

use event_listener::Event;
use hashbrown::HashSet;

use crate::{ClassInstance, JavaValue, jvm::ResolvedMethod, monitor::MonitorWaitTimeout};

#[derive(Clone)]
pub(crate) enum ThreadInterruptWaiter {
    Monitor(MonitorWaitTimeout),
    Event(Arc<Event>),
}

impl ThreadInterruptWaiter {
    pub(crate) fn notify(self) {
        match self {
            Self::Monitor(waiter) => waiter.notify(),
            Self::Event(event) => {
                event.notify(1);
            }
        }
    }
}

pub enum StackFrame {
    Java(JavaStackFrame),
    Native(NativeStackFrame),
}

impl StackFrame {
    pub fn local_variables(&self) -> &[Box<dyn ClassInstance>] {
        match self {
            StackFrame::Java(java_frame) => &java_frame.local_variables,
            StackFrame::Native(native_frame) => &native_frame.local_variables,
        }
    }

    pub fn local_variables_mut(&mut self) -> &mut Vec<Box<dyn ClassInstance>> {
        match self {
            StackFrame::Java(java_frame) => &mut java_frame.local_variables,
            StackFrame::Native(native_frame) => &mut native_frame.local_variables,
        }
    }

    /// wie patch (README.md): how a running frame takes one more root — the seven places in `jvm.rs`
    /// that used to push onto `local_variables` call this.
    ///
    /// The list only shrinks when the frame returns, and nothing looked at what was already on it,
    /// so a method that never returns (a game's main loop) gained one entry for every reference it
    /// read, created or was handed back: 804,568 entries for 57 objects in 20 seconds of one title.
    /// When the list has filled its buffer, the repeats go before the buffer would grow. The first
    /// entry of each object stays where it is, so `local_variables[0]` is still the receiver
    /// `find_calling_class` reads. A pass is paid for by the pushes that filled the buffer — at most
    /// two `identity()` calls per root, however many objects the frame holds.
    pub(crate) fn root(&mut self, object: Box<dyn ClassInstance>) {
        let roots = self.local_variables_mut();
        if roots.len() == roots.capacity() && roots.len() >= DEDUP_MIN_ROOTS {
            let mut seen = HashSet::new();
            roots.retain(|root| seen.insert(root.identity()));
            // Room for as many again as survived. Without it a list one short of full, all different,
            // is walked again on every second push.
            roots.reserve(roots.len());
        }
        roots.push(object);
    }
}

// Shorter lists grow as they always did: most frames root a handful of references and return.
const DEDUP_MIN_ROOTS: usize = 64;

pub struct JvmThread {
    stack: Vec<StackFrame>,
    java_thread: Option<Box<dyn ClassInstance>>,
    pub(crate) interrupted: bool,
    pub(crate) interrupt_waiter: Option<ThreadInterruptWaiter>,
}

impl JvmThread {
    pub fn new() -> Self {
        Self {
            stack: Vec::new(),
            java_thread: None,
            interrupted: false,
            interrupt_waiter: None,
        }
    }

    pub fn java_thread(&self) -> Option<&dyn ClassInstance> {
        self.java_thread.as_deref()
    }

    pub fn set_java_thread(&mut self, java_thread: Box<dyn ClassInstance>) {
        self.java_thread = Some(java_thread);
    }

    pub fn push_java_frame(&mut self, method: Arc<ResolvedMethod>, args: &[JavaValue]) {
        self.stack.push(StackFrame::Java(JavaStackFrame {
            method,
            local_variables: args
                .iter()
                .filter_map(|arg| match arg {
                    JavaValue::Object(Some(instance)) => Some(instance.clone()),
                    _ => None,
                })
                .collect(),
        }));
    }

    pub fn push_native_frame(&mut self) {
        self.stack.push(StackFrame::Native(NativeStackFrame { local_variables: Vec::new() }));
    }

    pub fn pop_frame(&mut self) -> Option<StackFrame> {
        self.stack.pop()
    }

    pub fn top_frame_mut(&mut self) -> &mut StackFrame {
        self.stack.last_mut().unwrap()
    }

    pub fn top_java_frame(&self) -> Option<&JavaStackFrame> {
        self.stack.iter().rev().find_map(|frame| match frame {
            StackFrame::Java(java_frame) => Some(java_frame),
            _ => None,
        })
    }

    pub fn iter_java_frame(&self) -> impl DoubleEndedIterator<Item = &JavaStackFrame> {
        self.stack.iter().filter_map(|frame| match frame {
            StackFrame::Java(java_frame) => Some(java_frame),
            _ => None,
        })
    }

    pub fn iter_frame(&self) -> impl DoubleEndedIterator<Item = &StackFrame> {
        self.stack.iter()
    }
}

pub struct JavaStackFrame {
    pub method: Arc<ResolvedMethod>,
    pub local_variables: Vec<Box<dyn ClassInstance>>,
}

pub struct NativeStackFrame {
    pub local_variables: Vec<Box<dyn ClassInstance>>,
}

#[cfg(test)]
mod tests {
    use alloc::{boxed::Box, sync::Arc, vec::Vec};
    use core::{
        hash::{Hash, Hasher},
        sync::atomic::{AtomicUsize, Ordering},
    };

    use super::{DEDUP_MIN_ROOTS, NativeStackFrame, StackFrame};
    use crate::{ClassDefinition, ClassInstance, Field, JavaValue, Result};

    // An object that is nothing but its identity, and counts how often it is asked for it.
    #[derive(Clone, Debug)]
    struct Object(usize, Arc<AtomicUsize>);

    impl Hash for Object {
        fn hash<H: Hasher>(&self, state: &mut H) {
            self.0.hash(state)
        }
    }

    impl ClassInstance for Object {
        fn destroy(self: Box<Self>) {}
        fn identity(&self) -> usize {
            self.1.fetch_add(1, Ordering::Relaxed);
            self.0
        }
        fn shallow_clone(&self) -> Result<Box<dyn ClassInstance>> {
            unimplemented!()
        }
        fn class_definition(&self) -> Box<dyn ClassDefinition> {
            unimplemented!()
        }
        fn equals(&self, _: &dyn ClassInstance) -> Result<bool> {
            unimplemented!()
        }
        fn get_field(&self, _: &dyn Field) -> Result<JavaValue> {
            unimplemented!()
        }
        fn put_field(&mut self, _: &dyn Field, _: JavaValue) -> Result<()> {
            unimplemented!()
        }
    }

    // Roots `ids` one by one in a fresh frame; returns the frame's list as identities and the `identity()` calls made.
    fn root_all(ids: impl Iterator<Item = usize>) -> (Vec<usize>, usize) {
        let calls = Arc::new(AtomicUsize::new(0));
        let mut frame = StackFrame::Native(NativeStackFrame { local_variables: Vec::new() });
        for id in ids {
            frame.root(Box::new(Object(id, calls.clone())));
        }
        let calls = calls.load(Ordering::Relaxed);
        (frame.local_variables().iter().map(|object| object.identity()).collect(), calls)
    }

    // A frame that never returns reads the same few objects for ever: the list stays the size of what it holds.
    #[test]
    fn a_frame_s_roots_stop_at_the_objects_it_holds_and_the_receiver_stays_first() {
        // the receiver (7), then a loop over five objects — the receiver among them — a million times over
        let (roots, _) = root_all(core::iter::once(7).chain((0..1_000_000).map(|i| [3, 7, 5, 9, 1][i % 5])));

        assert_eq!(roots[0], 7, "local_variables[0] is the receiver find_calling_class reads");
        assert!(roots.len() <= 2 * DEDUP_MIN_ROOTS, "{} entries for 5 objects", roots.len());
        let mut held = roots.clone();
        held.sort_unstable();
        held.dedup();
        assert_eq!(held, [1, 3, 5, 7, 9], "no object lost its root");
        // each object's first entry is where it was put: 7, then 3, 5, 9, 1 in the order they arrived
        let mut first = Vec::new();
        roots.iter().for_each(|id| (!first.contains(id)).then(|| first.push(*id)).unwrap_or(()));
        assert_eq!(first, [7, 3, 5, 9, 1]);
    }

    // What one more root costs must not grow with the number of objects already on the frame.
    #[test]
    fn rooting_costs_the_same_however_many_objects_the_frame_holds() {
        // `held` different objects, then 4,000 more reads of them. Every `held` from just under the floor to past a few
        // buffer sizes, so that some leave the list one short of full — the shape that is walked on every second push
        // if a pass leaves no room behind it. Two shapes of reads: round the lot, and one object again and again.
        for held in DEDUP_MIN_ROOTS - 2..=5 * DEDUP_MIN_ROOTS {
            for stride in [0, 1] {
                let pushes = held + 4_000;
                let (roots, calls) = root_all((0..held).chain((0..4_000).map(|i| i * stride % held)));

                assert!(
                    calls <= 2 * pushes,
                    "{held} objects, stride {stride}: {calls} identity() calls for {pushes} roots"
                );
                assert!(roots.len() <= 4 * held.max(DEDUP_MIN_ROOTS), "{held} objects: {} entries", roots.len());
            }
        }
        // and all different, which nothing can shorten: still two calls a root, and every root kept
        let (roots, calls) = root_all(0..100_000);
        assert!(calls <= 2 * 100_000, "{calls}");
        assert_eq!(roots, (0..100_000).collect::<Vec<_>>());
    }
}
