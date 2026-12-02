//! Which sequences the audio worklet holds. No browser in here: `tests/resident.rs` drives it natively.
use alloc::{
    collections::VecDeque,
    sync::{Arc, Weak},
};

use wie_backend::AudioSequence;

/// A sequence's events cross to the audio thread once and every later play of that sequence names
/// it by id. The key is the sequence itself — the `Arc` — not the handle that plays it: a game that
/// opens a fresh handle per sound for the same clip plays one `Arc` on all of them (the clip tables
/// share what they decoded — docs/report/0619), and `Audio::replace` puts a new `Arc` under an old
/// handle. Keyed by handle (until 2026-12-02) the first resent the song on every play, and the
/// second kept playing what the handle held before (docs/report/0643).
///
/// `AudioCommand` has no "close", so nothing says when a sequence is retired: past `cap`, the least
/// recently played one is dropped; playing it again resends its events. That is exact — the
/// worklet's playback holds its own reference, so dropping a sequence never cuts a sound.
pub struct Resident {
    /// Least recently played first. The `Weak` is what makes the pointer an identity: while it
    /// lives the allocation cannot be handed to another `Arc`, so equal pointers are one sequence
    /// even after the game has dropped it. It keeps the 48-byte header, not the events.
    held: VecDeque<(Weak<AudioSequence>, u32)>,
    next_id: u32,
    cap: usize,
}

pub struct Played {
    /// The worklet's name for the sequence.
    pub id: u32,
    /// The worklet does not hold it: its events go with this play.
    pub send: bool,
    /// A sequence the worklet should forget.
    pub evicted: Option<u32>,
}

impl Resident {
    pub fn new(cap: usize) -> Self {
        Self {
            held: VecDeque::new(),
            next_id: 0,
            cap,
        }
    }

    pub fn play(&mut self, sequence: &Arc<AudioSequence>) -> Played {
        if let Some(index) = self.held.iter().position(|(held, _)| core::ptr::eq(held.as_ptr(), Arc::as_ptr(sequence))) {
            let entry = self.held.remove(index).unwrap();
            let id = entry.1;
            self.held.push_back(entry);
            return Played {
                id,
                send: false,
                evicted: None,
            };
        }
        let id = self.next_id;
        self.next_id = self.next_id.wrapping_add(1);
        self.held.push_back((Arc::downgrade(sequence), id));
        let evicted = if self.held.len() > self.cap {
            self.held.pop_front().map(|(_, id)| id)
        } else {
            None
        };
        Played { id, send: true, evicted }
    }
}
