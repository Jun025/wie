//! What the scheduler itself asks of the allocator, counted — a number no host's load moves
//! (docs/report/0632). Its own binary: the counting allocator is this file's alone.

use std::{
    alloc::{GlobalAlloc, Layout, System as Heap},
    cell::Cell,
    sync::{
        Arc,
        atomic::{AtomicU64, Ordering},
    },
};

use test_utils::{TestClock, TestPlatform};
use wie_backend::{DefaultTaskRunner, System};
use wie_util::Result;

thread_local! {
    // Per thread: the harness runs the tests of one binary side by side.
    static ALLOCATIONS: Cell<u64> = const { Cell::new(0) };
}

struct Counting;

unsafe impl GlobalAlloc for Counting {
    unsafe fn alloc(&self, layout: Layout) -> *mut u8 {
        let _ = ALLOCATIONS.try_with(|count| count.set(count.get() + 1));
        unsafe { Heap.alloc(layout) }
    }

    unsafe fn dealloc(&self, ptr: *mut u8, layout: Layout) {
        unsafe { Heap.dealloc(ptr, layout) }
    }
}

#[global_allocator]
static COUNTING: Counting = Counting;

fn allocations_in<T>(body: impl FnOnce() -> T) -> (u64, T) {
    let before = ALLOCATIONS.with(Cell::get);
    let result = body();
    (ALLOCATIONS.with(Cell::get) - before, result)
}

#[test]
fn a_step_that_only_polls_its_tasks_allocates_nothing() -> Result<()> {
    // One thread spinning on a yield beside three asleep: the shape of a game thread waiting for
    // its paint, where every yield is a step. The step moved its task table into a new map and
    // back, so each cost tree nodes allocated and freed for tasks that had not changed.
    let clock = TestClock::stepping_micros(10);
    clock.set(1000);
    let mut system = System::new(Box::new(TestPlatform::with_clock(clock)), "test", "test", DefaultTaskRunner);
    let polls = Arc::new(AtomicU64::new(0));
    let (spin_system, spin_polls) = (system.clone(), polls.clone());
    system.spawn(async move || {
        loop {
            spin_polls.fetch_add(1, Ordering::SeqCst);
            spin_system.yield_now().await;
        }
    });
    for _ in 0..3 {
        let sleeper = system.clone();
        system.spawn(async move || {
            loop {
                sleeper.sleep(60_000).await;
            }
        });
    }
    // The first tick starts the tasks: each boxes itself and takes its place in the tables.
    system.tick()?;

    let before = polls.load(Ordering::SeqCst);
    let (allocations, result) = allocations_in(|| system.tick());
    result?;
    let steps = polls.load(Ordering::SeqCst) - before;
    assert!(steps > 100, "the tick stepped {steps} times — too few to mean anything");
    assert_eq!(allocations, 0, "allocations in a tick of {steps} steps");
    Ok(())
}

#[test]
fn cloning_the_system_allocates_nothing() {
    // Every Java native call clones it, inside the runtime it is handed; a copy of the two ids
    // was two allocations each.
    let system = System::new(Box::new(TestPlatform::new()), "the-pid", "the-aid", DefaultTaskRunner);
    let (allocations, clone) = allocations_in(|| system.clone());
    assert_eq!(allocations, 0);
    assert_eq!((clone.pid(), clone.aid()), ("the-pid", "the-aid"));
}
