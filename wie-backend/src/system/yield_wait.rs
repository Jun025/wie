//! A guest thread that waits for a time by reading the clock in a `Thread.yield` loop, and when its
//! next such loop is guessed to end.
//!
//! The loop has no wake to hand a host: it fills every tick to its budget, and a browser's main
//! thread with it (77-85% for the titles that wait this way — docs/report/0659 §4). But where the
//! last loops each ended is known, so the thread can sleep to just short of where this one will:
//! a paced sleep, which a host that comes back for a wake already serves
//! (`Platform::wake_margin_ms`). `System::guest_yield_wait` asks here.

use alloc::collections::VecDeque;

/// Loop ends a guess is made from. Measured, not chosen (docs/report/0668): from 4 a wait that
/// differs frame by frame is guessed late often enough to move the frames' lateness p95; from 64 a
/// title sleeps the shortest wait it has shown in a second or more, and hands back less.
pub(crate) const GUESS_FROM: usize = 16;
// The sleep ends this many guest ms short of the guess: the loop's last turns stay the game's own,
// so a right guess ends it on the same clock read as without the sleep.
const GUARD_MS: u64 = 1;
// A shorter sleep than this is not worth a wake.
const MIN_SLEEP_MS: u64 = 2;
// Methods of its own a thread may enter between two yields and still be waiting. More, and it is at
// work: a main loop that looks at the time inside its update is not a wait (976141a9525b).
const WAITING_CALLS: u64 = 4;

/// One guest thread's loops. A loop is its yields in a row with none of the game's work between —
/// no more than `WAITING_CALLS` of its methods entered, the screen not asked for (`worked`); it ends
/// on the first clock read after its last yield — the read that let it out.
#[derive(Default)]
pub(crate) struct Guess {
    from: usize,
    // The thread's guest method entries at its last yield.
    calls: u64,
    // It has asked for the screen since (`worked`).
    worked: bool,
    // Yields in this loop — since the wake, once it has slept.
    yields: u32,
    // The thread read the clock since its last yield; the first such read; and its last read of all.
    read: bool,
    first_read: Option<u64>,
    last_read: u64,
    last_yield: u64,
    ends: VecDeque<u64>,
    // Whether to sleep in this loop has been settled: once a loop.
    decided: bool,
    // This loop slept toward a guess of this.
    slept: Option<u64>,
    woke: u64,
    // This loop is not slept: the one before came back from its sleep to a loop already over.
    watch: bool,
    /// Loops seen, those slept in, and guesses known late — for `tick_occupancy`'s table.
    #[cfg(test)]
    pub(crate) seen: (u64, u64, u64),
}

impl Guess {
    pub(crate) fn new(from: usize) -> Self {
        Self { from, ..Self::default() }
    }

    pub(crate) fn clock_read(&mut self, now: u64) {
        self.read = true;
        self.last_read = now;
        self.first_read.get_or_insert(now);
    }

    /// The thread asked for the screen: it has been at work, whatever it entered of the game's own
    /// methods to get there. A thread whose frame is host calls made straight from its loop — it
    /// draws, it refreshes the screen — enters none, and by entries alone its frames are the turns
    /// of one long wait that ends only where a key had it run a method or five. Keys 700ms apart,
    /// and dae153ad28ba was slept 700ms at a time through seven of its frames: 10 frames a second
    /// became 4 to 7 (docs/report/0668 §14).
    pub(crate) fn worked(&mut self) {
        self.worked = true;
    }

    /// The thread's `Thread.yield`, `calls` guest method entries into its life, in an executor step
    /// that began at `step`. `Some(until)`: sleep until then instead, and say when it woke (`woken`).
    /// The time is the thread's own last clock read where that is later — in a loop that waits for
    /// one it is this turn's — so a yield costs no clock read it did not cost before.
    ///
    /// A loop is slept or not on its second yield, and only if that turn read the clock and there
    /// are `from` intervals between loop ends to go by: it is guessed to end the shortest of them
    /// after the last one. A loop that waits for a paint reads no clock, and one that runs the
    /// game's methods each turn is never a loop here — both are left as they are.
    ///
    /// `held`: something is on its way to another thread that only this thread's spinning keeps the
    /// tick alive for (`System::guest_yield_wait`). The loop goes on yielding, and is settled on the
    /// first yield after.
    pub(crate) fn yielded(&mut self, step: u64, calls: u64, held: bool) -> Option<u64> {
        let now = step.max(self.last_read);
        // The thread has been at work since its last yield: the loop before is over.
        if core::mem::take(&mut self.worked) || calls.wrapping_sub(self.calls) > WAITING_CALLS {
            self.ended();
        }
        self.calls = calls;
        self.yields += 1;
        self.last_yield = now;
        self.first_read = None;
        let read = core::mem::take(&mut self.read);
        if self.yields < 2 || self.decided || held {
            return None;
        }
        self.decided = true;
        if !read || self.watch || self.ends.len() <= self.from {
            return None;
        }
        let period = self.ends.iter().zip(self.ends.iter().skip(1)).map(|(a, b)| b.saturating_sub(*a)).min()?;
        let due = self.ends.back()? + period;
        let until = due.saturating_sub(GUARD_MS);
        if until < now + MIN_SLEEP_MS {
            return None;
        }
        self.slept = Some(due);
        self.yields = 0;
        #[cfg(test)]
        {
            self.seen.1 += 1;
        }
        Some(until)
    }

    pub(crate) fn woken(&mut self, now: u64) {
        self.woke = now;
    }

    fn ended(&mut self) {
        let end = self.first_read.take().unwrap_or(self.last_yield);
        // It slept and came back to a loop that was already over. Before the guess said it would be:
        // the guess was late, and so was the game's frame — it is dropped, and the thread spins as it
        // did until `from` more loops are in. After: the wake was late (the host's), and the guess
        // may have been too. Left unchecked it confirms itself, since the loop then ends where the
        // sleep did — so the next loop is not slept, and shows where it ends by itself. Without this
        // a wait that halves every 30 frames ran seven frames in 125 late by 49ms, for two guesses
        // known late (docs/report/0659 §5).
        let over = self.slept.take().filter(|_| self.yields == 0);
        self.watch = over.is_some();
        self.decided = false;
        let late = over.is_some_and(|due| self.woke < due);
        if late {
            self.ends.clear();
        }
        self.ends.push_back(end);
        if self.ends.len() > self.from + 1 {
            self.ends.pop_front();
        }
        self.yields = 0;
        #[cfg(test)]
        {
            self.seen.0 += 1;
            self.seen.2 += u64::from(late);
        }
    }
}
