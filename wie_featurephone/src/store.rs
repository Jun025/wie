use core::ops::Deref;
use core::sync::atomic::{AtomicU32, Ordering};
use std::sync::{Mutex, MutexGuard};

/// One save store (`database.rs`, `filesystem.rs`) behind its lock, and how many times it was opened
/// for writing. `write()` is the only way to a `&mut`, so the saved bytes cannot change without the
/// count moving — the sum over both stores is `WieEmulator::saves_generation`. A caller that can tell
/// its write changes nothing checks under `read()` and skips `write()`, so the count stays put.
/// ★The `read()` guard must be gone before `write()` is called. A guard made in the condition of a
/// plain `if` is gone by the block; one bound with `let` (or made in an `if let` / `match` scrutinee)
/// is not, and the second lock panics — `try_lock`, so it is a panic natively too rather than a hang
/// (this host has one thread: a held lock is never another thread's). `tests/save_store.rs` walks
/// every method for exactly that.
#[derive(Default)]
pub struct Store<T> {
    inner: Mutex<T>,
    writes: AtomicU32,
}

pub struct Read<'a, T>(MutexGuard<'a, T>);

impl<T> Deref for Read<'_, T> {
    type Target = T;

    fn deref(&self) -> &T {
        &self.0
    }
}

impl<T> Store<T> {
    fn lock(&self) -> MutexGuard<'_, T> {
        self.inner
            .try_lock()
            .expect("a save store was locked while its guard was still held, or a holder panicked")
    }

    pub fn read(&self) -> Read<'_, T> {
        Read(self.lock())
    }

    pub fn write(&self) -> MutexGuard<'_, T> {
        self.writes.fetch_add(1, Ordering::Relaxed);
        self.lock()
    }

    pub fn writes(&self) -> u32 {
        self.writes.load(Ordering::Relaxed)
    }
}
