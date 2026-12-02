//! `Resident` — which sequences the browser host's audio worklet holds — driven natively, by path,
//! as `save_store.rs` does (the crate is empty off wasm32).
extern crate alloc;

#[path = "../src/resident.rs"]
mod resident;

use alloc::sync::Arc;

use resident::Resident;
use wie_backend::AudioSequence;

fn sequence(duration: u64) -> Arc<AudioSequence> {
    Arc::new(AudioSequence {
        duration,
        events: Vec::new(),
    })
}

#[test]
fn a_sequence_is_sent_once_whoever_plays_it() {
    let mut resident = Resident::new(4);
    let song = sequence(1);
    let first = resident.play(&song);
    assert!(first.send && first.evicted.is_none());
    // Another handle's play of the same clip arrives as a clone of the same `Arc`.
    let again = resident.play(&song.clone());
    assert!(!again.send, "the same sequence was sent twice");
    assert_eq!(again.id, first.id);
}

#[test]
fn an_equal_sequence_in_another_arc_is_another_sequence() {
    // `Audio::replace` puts a new `Arc` under the old handle; equal bytes are not asked about.
    let mut resident = Resident::new(4);
    let first = resident.play(&sequence(1));
    let second = resident.play(&sequence(1));
    assert!(second.send);
    assert_ne!(second.id, first.id);
}

#[test]
fn a_dropped_sequence_never_answers_for_a_new_one() {
    // The allocator hands a freed block straight back: keyed by the bare address, the new song
    // below would read as resident and the worklet would play the dropped one.
    let mut resident = Resident::new(4);
    let dropped = resident.play(&sequence(1)).id;
    for round in 0..1000 {
        let played = resident.play(&sequence(2));
        assert!(played.send, "round {round}: a new sequence was taken for a resident one");
        assert_ne!(played.id, dropped);
    }
}

#[test]
fn past_the_cap_the_least_recently_played_goes() {
    let mut resident = Resident::new(2);
    let (a, b, c) = (sequence(1), sequence(2), sequence(3));
    let id_a = resident.play(&a).id;
    let id_b = resident.play(&b).id;
    assert_eq!(resident.play(&a).id, id_a); // a is now the most recent
    let third = resident.play(&c);
    assert_eq!(third.evicted, Some(id_b));
    assert!(!resident.play(&a).send, "the recently played sequence was dropped instead");
    // The evicted one is sent again, under a new id: the worklet forgot the old one.
    let back = resident.play(&b);
    assert!(back.send);
    assert_ne!(back.id, id_b);
    assert_eq!(back.evicted, Some(third.id));
}
