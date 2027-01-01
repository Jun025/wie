//! Saves that stacked while the delete of a store did nothing (until docs/report/0772), folded at boot.
//! A row is keyed by the MD5 of the title's jar, which names one build of one title whatever the
//! carrier: a carrier's `from_archive` looks its jar up here (`stacked_saves`) and runs `unstack_saves`
//! at the head of its start task, before the title reads a store. Every row is also a row of
//! `docs/contracts/runtime-adjustments.tsv` (`tests/stacked_saves.rs` holds the two together), and the
//! list is reached from `from_archive` only: the same title loaded as a bare `.jar` is not folded.

use alloc::{borrow::ToOwned, vec::Vec};

use crate::{System, joined_once, keep_joined, keep_records, kept_records, owner_files::JarLen, store_records};

/// One title's saves in `STACKED_SAVES`: every `slots` store holds one save, and a title that keeps a
/// list of its slots has it in `index` — one more store, of one record: a share a slot, in `slots` order.
/// A title whose one record is several saves, each written on its own day, has in `join` what makes
/// the record to leave: of the newest record, the ones before it, newest first, and what the slots
/// before this one are left with — it is asked for every slot of the row.
pub struct StackedSaves {
    pub slots: &'static [&'static str],
    pub index: Option<(&'static str, Listed)>,
    pub join: Option<Join>,
}

pub type Join = fn(&[u8], &[&[u8]], &[Option<Vec<u8>>]) -> Vec<u8>;

/// What a slot's share of the list record is.
pub enum Listed {
    /// The first so many bytes of the slot's save; zeros for a slot never saved.
    Head(usize),
    /// One the title itself wrote: the share `share` cuts from a list record for the slot of that number,
    /// of the record written with the slot's newest save — `of` says of a save and a share whether it is
    /// that save's. It is looked for among the player's own list records, and a slot never saved keeps
    /// the share of the newest one. So no list is written that the title did not write slot by slot.
    Own {
        share: fn(&[u8], usize) -> Option<&[u8]>,
        of: fn(&[u8], &[u8]) -> bool,
    },
}

impl Listed {
    /// The list record of these slots — each one's newest save, none for a slot never saved — with the
    /// player's list records at hand, newest first. None when a save has no share to give it.
    fn record<'a>(&self, slots: &[Option<Vec<u8>>], lists: impl Iterator<Item = &'a Vec<u8>> + Clone) -> Option<Vec<u8>> {
        let mut record = Vec::new();
        for (slot, save) in slots.iter().enumerate() {
            match (self, save) {
                (Self::Head(head), None) => record.resize(record.len() + head, 0),
                (Self::Head(head), Some(save)) => record.extend(save.get(..*head)?),
                (Self::Own { share, of }, save) => {
                    let mut shares = lists.clone().filter_map(|list| share(list, slot));
                    record.extend(shares.find(|share| save.as_ref().is_none_or(|save| of(save, share)))?);
                }
            }
        }
        Some(record)
    }
}

/// 52f1f32e3f72 · 41466fc7f709: four bytes a slot — who is taught, and the year, month and day of the save…
fn four_bytes(list: &[u8], slot: usize) -> Option<&[u8]> {
    list.get(slot * 4..slot * 4 + 4)
}

/// …which a save holds after five bytes and four `writeUTF` strings (docs/report/0781 §3).
fn after_four_names(save: &[u8], share: &[u8]) -> bool {
    let mut at = 5;
    for _ in 0..4 {
        let Some(len) = save.get(at..at + 2) else {
            return false;
        };
        at += 2 + usize::from(u16::from_be_bytes([len[0], len[1]]));
    }
    save.get(at..at + 4) == Some(share)
}

/// 96dc32e781d3: four fields a slot, each closed by `|` — a label, the week, the time played in
/// milliseconds, and that time as a clock…
pub fn four_fields(list: &[u8], slot: usize) -> Option<&[u8]> {
    let mut ends = list.iter().enumerate().filter(|x| *x.1 == b'|').map(|x| x.0 + 1);
    let start = if slot == 0 { 0 } else { ends.nth(slot * 4 - 1)? };
    list.get(start..ends.nth(3)?)
}

/// …and the seventh field of a save is the time played (docs/report/0781 §4).
fn played_as_long(save: &[u8], share: &[u8]) -> bool {
    let played = save.split(|x| *x == b'|').nth(6);
    played.is_some() && played == share.split(|x| *x == b'|').nth(2)
}

/// 86132b2ed76f: a record is text — five numbers a slot, the first slot's closed by `@` and the second's
/// by `%`, and then what is no slot's: a number for every stage and the settings (docs/report/0782 §1).
fn two_slots(record: &[u8]) -> Option<(&[u8], &[u8], &[u8])> {
    let (first, rest) = record.split_at(record.iter().position(|x| *x == b'@')?);
    let (second, rest) = rest[1..].split_at(rest[1..].iter().position(|x| *x == b'%')?);
    let five = |slot: &[u8]| {
        let mut numbers = slot.split(|x| *x == b'/');
        let five = numbers.by_ref().take(5).all(|x| !x.is_empty() && x.iter().all(u8::is_ascii_digit));
        five && numbers.next() == Some(&[]) && numbers.next().is_none()
    };
    (five(first) && five(second)).then_some((first, second, &rest[1..]))
}

/// What is no slot's, in two: a number a stage, each closed by `/`, and from `#` the settings. None
/// when it is not that.
fn stage_steps(rest: &[u8]) -> Option<(Vec<&[u8]>, &[u8])> {
    let (stages, settings) = rest.split_at(rest.iter().position(|x| *x == b'#')?);
    let stages = stages.strip_suffix(b"/")?.split(|x| *x == b'/').collect::<Vec<_>>();
    let numbers = stages.iter().all(|x| !x.is_empty() && x.iter().all(u8::is_ascii_digit));
    numbers.then_some((stages, settings))
}

/// …and a slot never begun is five zeros. Each session began from the first record, where both are,
/// so the newest record holds the slots its own session saved to and zeros for the other: that one's
/// save is in an older record, and the newest of those is put in its place. A slot the newest record
/// does hold a save for is never the older one.
/// A stage's number goes the same way (docs/report/0783 §1). It is the steps the stage was last cleared
/// in from the title's pick-a-stage screen — written over at each clear there, by more steps too, so it
/// is no best to take the least of — and 999 for a stage never cleared there. One the newest record has
/// at 999 gets the newest older number; one it has a number for keeps it. The settings are its own.
pub fn both_slots(newest: &[u8], older: &[&[u8]]) -> Vec<u8> {
    const NEVER_BEGUN: &[u8] = b"0/0/0/0/0/";
    const NEVER_CLEARED: &[u8] = b"999";
    fn saved<'a>(now: &'a [u8], never: &[u8], mut older: impl Iterator<Item = &'a [u8]>) -> &'a [u8] {
        let before = (now == never).then(|| older.find(|x| *x != never)).flatten();
        before.unwrap_or(now)
    }
    let Some((first, second, rest)) = two_slots(newest) else {
        return newest.to_vec();
    };
    let older = older.iter().filter_map(|record| two_slots(record)).collect::<Vec<_>>();
    let first = saved(first, NEVER_BEGUN, older.iter().map(|x| x.0));
    let second = saved(second, NEVER_BEGUN, older.iter().map(|x| x.1));
    let Some((stages, settings)) = stage_steps(rest) else {
        return [first, b"@", second, b"%", rest].concat();
    };
    // An older record that is not as many stages has none to give.
    let older = older.iter().filter_map(|x| stage_steps(x.2)).filter(|x| x.0.len() == stages.len());
    let older = older.collect::<Vec<_>>();
    let stages = stages.iter().enumerate();
    let stages = stages.flat_map(|(stage, now)| [saved(now, NEVER_CLEARED, older.iter().map(|x| x.0[stage])), b"/"]);
    [first, b"@", second, b"%"]
        .into_iter()
        .chain(stages)
        .chain([settings])
        .collect::<Vec<_>>()
        .concat()
}

/// 14a62a8521a0: the settings are ten integers of four bytes, low byte first — three values, then seven
/// marks of 0 or 1: a save is there, the first start was made, and five places whose explanation was
/// shown. The title sets a mark and writes the record, and takes none back: only a start that finds
/// no save store reads the first as 0. Each session began from the first record, where they are 0,
/// so a mark is in the records of the session that set it and the newest record lacks it when the
/// last session set none — opened the settings screen and no more. «Continue» asks the first mark,
/// not the save (docs/report/0785 §1).
/// So the newest record keeps its three values and gets every mark an older one has — what one record
/// written over at each change would hold. The first mark is given only beside a save with a name in
/// its last twelve bytes: the record a new game writes before the player is named has none, and
/// «continue» on that with the mark set opens a character of no name (§2).
/// The save is the slot before, and is left as it is.
pub fn marks_of_every_session(newest: &[u8], older: &[&[u8]], before: &[Option<Vec<u8>>]) -> Vec<u8> {
    const INTEGERS: usize = 10;
    const VALUES: usize = 3;
    const SAVE: usize = 63 * 4 + 12;
    let mut settings = newest.to_vec();
    let [save] = before else {
        return settings;
    };
    if settings.len() != INTEGERS * 4 {
        return settings;
    }
    // As the title reads it back: `trim`, so a name is a byte above a space.
    let named = save
        .as_ref()
        .is_some_and(|save| save.len() == SAVE && save[SAVE - 12..].iter().any(|x| *x > b' '));
    for mark in (VALUES..INTEGERS).filter(|mark| *mark != VALUES || named) {
        let at = mark * 4..mark * 4 + 4;
        let set = |record: &&[u8]| record.len() == INTEGERS * 4 && record[at.clone()] == [1, 0, 0, 0];
        if settings[at.clone()] == [0; 4] && older.iter().any(set) {
            settings[at.clone()].copy_from_slice(&[1, 0, 0, 0]);
        }
    }
    settings
}

/// Titles whose every save is `deleteDataBase` -> `openDataBase(create)` -> one `insertRecord`, and
/// whose every read is record 0 — on SKT `deleteRecordStore` -> `openRecordStore(create)` -> one
/// `addRecord`, and `getRecord(1)`. Until docs/report/0772 the delete did nothing, so a player's stores
/// hold one record per save ever made: the newest is the LAST one, the title shows the first, and with
/// the delete working the next save would drop the rest unseen. `unstack_saves` folds them at boot.
/// Deliberately a list, never a rule: a store with several records is how most titles save, and only
/// the title's own code says which stores it rewrites whole (CLAUDE.md «게임 파일 무수정 원칙» ⑶).
pub const STACKED_SAVES: &[([u8; 16], JarLen, StackedSaves)] = &[
    // Not a title: `WIRING_PROBE_JAR`, as in `owner_files` — so each carrier's tests can see its
    // `from_archive` route here.
    (
        [
            0x26, 0x7b, 0x1e, 0x2a, 0x93, 0xff, 0x10, 0x59, 0x16, 0x5a, 0xc6, 0xe0, 0xd5, 0xc2, 0x3e, 0x4a,
        ],
        JarLen(crate::owner_files::WIRING_PROBE_JAR.len()),
        StackedSaves {
            slots: &["probe0", "probe1", "probe2"],
            index: Some(("probe", Listed::Head(2))),
            join: None,
        },
    ),
    // e4916b4a5688: two stores, one record each and each written whole on its own — what the player holds and
    // has set (every acquisition, every change of a setting), and the progress of the map (docs/report/0778 §1).
    (
        [
            0x96, 0xb4, 0xf9, 0x80, 0x28, 0xd7, 0xb9, 0x10, 0xdc, 0xa3, 0x49, 0x5b, 0xef, 0x94, 0x55, 0x91,
        ],
        JarLen(641661),
        StackedSaves {
            slots: &["kb_save", "kb_worldmap"],
            index: None,
            join: None,
        },
    ),
    // f5bd7a91a107: three slots, and a list of them whose 24 bytes are the year and month each slot's
    // save begins with. A player's report brought stores of 15 · 9 · 5 · 1 records (docs/report/0772 §4).
    (
        [
            0xdc, 0x32, 0xa8, 0xb7, 0x55, 0x69, 0x2a, 0x5b, 0x46, 0xb9, 0x72, 0x16, 0xf6, 0xa3, 0x95, 0xba,
        ],
        JarLen(550624),
        StackedSaves {
            slots: &["Zzayo0", "Zzayo1", "Zzayo2"],
            index: Some(("Slot", Listed::Head(8))),
            join: None,
        },
    ),
    // 155586ece7f8: the user save is three stores written together at each «save» of the in-battle menu, and
    // LOAD reads record 0 of each. Its automatic save was not reached — not listed (docs/report/0778 §1).
    (
        [
            0x67, 0xa1, 0xef, 0xa3, 0xe0, 0xbe, 0x54, 0xbd, 0xfc, 0x3f, 0x95, 0xbc, 0xb6, 0x32, 0xcf, 0xd6,
        ],
        JarLen(769776),
        StackedSaves {
            slots: &["idxuser", "datauser", "mapuser"],
            index: None,
            join: None,
        },
    ),
    // 52f1f32e3f72 · 41466fc7f709 (one jar): three slots and a list of them, all written at each save. The
    // title reads the list anew from its first record at each save screen, so a later list record names
    // that first record's slots and the one just saved — no record is the list (docs/report/0781 §3).
    (
        [
            0x47, 0x98, 0x9e, 0x0c, 0x4f, 0xd0, 0x66, 0x5a, 0x57, 0x60, 0xb4, 0xe5, 0x2d, 0x90, 0xb2, 0xed,
        ],
        JarLen(808456),
        StackedSaves {
            slots: &["mpData0", "mpData1", "mpData2"],
            index: Some((
                "mpL",
                Listed::Own {
                    share: four_bytes,
                    of: after_four_names,
                },
            )),
            join: None,
        },
    ),
    // 96dc32e781d3: the user save and the automatic one, and a profile that words both for the continue
    // screen — read anew from its first record at each save, like the list above (docs/report/0781 §4).
    (
        [
            0x65, 0xa7, 0x0b, 0x43, 0x39, 0xcd, 0x90, 0x72, 0xca, 0x75, 0xf2, 0x56, 0x5c, 0xc0, 0x40, 0xe0,
        ],
        JarLen(592119),
        StackedSaves {
            slots: &["cnm_data0", "cnm_data1"],
            index: Some((
                "save_profile",
                Listed::Own {
                    share: four_fields,
                    of: played_as_long,
                },
            )),
            join: None,
        },
    ),
    // 86132b2ed76f: one store, one record that is the whole save — both slots, a number of steps for every
    // stage and the settings — written again at each stage cleared and each new game (docs/report/0778 §1).
    // A slot the last session did not save to is zeros in its newest record, and a stage it did not clear
    // from the pick-a-stage screen is 999 there: `both_slots` (docs/report/0782 · 0783).
    (
        [
            0x77, 0x64, 0x54, 0x25, 0xe8, 0xf2, 0x92, 0x5b, 0x3f, 0x54, 0x7b, 0x2e, 0xbd, 0x37, 0x5c, 0xf0,
        ],
        JarLen(386933),
        StackedSaves {
            slots: &["PNJPUSHSAM"],
            index: None,
            join: Some(|newest, older, _| both_slots(newest, older)),
        },
    ),
    // SKT
    // 14a62a8521a0: the save and the settings, one record each, both written whole through one helper of
    // the title's — delete, create, add — and read back as record 1. «Continue» asks a mark in the settings,
    // which their first record has at 0, and so may their newest: `marks_of_every_session`, which is why
    // the save is the slot before the settings (docs/report/0785). The title's two other stores are
    // written again only on a server's answer, which never comes: not listed (docs/report/0784 §1).
    (
        [
            0xb8, 0x12, 0xdd, 0xa0, 0x6a, 0x8a, 0xa6, 0xc3, 0x79, 0xb9, 0x36, 0xa2, 0xa3, 0x22, 0x13, 0x6f,
        ],
        JarLen(573567),
        StackedSaves {
            slots: &["audition", "option"],
            index: None,
            join: Some(marks_of_every_session),
        },
    ),
    // 3eb73c20bbae: what the player holds and the stage reached, a flag pair, and the cameras of the stage —
    // three stores of one record each, written through one helper as above and read back as record 1,
    // some save points writing one of them alone. A fourth the title makes and deletes at every start is
    // zeros nothing reads, and three more were not reached: not listed (docs/report/0784 §2).
    (
        [
            0x0a, 0xd5, 0xf0, 0xf9, 0xac, 0x62, 0x7d, 0x11, 0xa1, 0x4d, 0x22, 0xdd, 0x1b, 0x26, 0xa1, 0x0f,
        ],
        JarLen(249716),
        StackedSaves {
            slots: &["pa", "pa0", "pashoot"],
            index: None,
            join: None,
        },
    ),
];

/// What a working delete would have left: each slot keeps its newest record, and the index is written
/// again from the slots — its own last record is not it, since each session began from the first one
/// and carried only that session's saves. Nothing moves unless a store of the row holds more than one
/// record, so this does nothing once the stores are folded, and nothing for a player who never saved twice.
/// One more case moves a list of `Listed::Own`: a copy kept from it. That player saved once with the
/// delete working and before the row was here — the list that save left names the first record's slots,
/// and is written again to name the saves the slots hold; the save just made is one of them.
///
/// No record of the player's goes for good. Each session began from the FIRST save, so an earlier one
/// may have gone further than the newest: every store about to change is copied first, whole
/// (`keep_records` — where a first delete keeps them; a copy already there gets the records it lacks),
/// and the row is folded whole or not at all. It is not folded when a record or a copy does not read
/// back, nor when a slot's newest record is empty or has no share of the list to give — that is no
/// save to leave a slot with.
/// A list of one record beside stacked slots is written again too, its record copied like the rest: the
/// title writes both at every save, and a list left as it was names saves its slots no longer hold.
/// A store is folded by writing the newest over record 1 — the one the title reads — and then dropping
/// the others oldest first: stop anywhere and the newest is still there and still the last.
///
/// A row that joins leaves in each slot, once, what `join` makes of its newest record and the older
/// ones — the store's, then the copy's — with what the slots before it are left with. So it runs for
/// a store of one record too when a copy is kept of it: that player was folded before the row joined, to the newest record alone, and may have
/// saved since — the record there is the newest, and it is copied before it is written over. From
/// then on the record left is kept as the mark (`joined_once`) and the row folds as any other: a slot
/// the title empties afterwards is not filled again.
pub async fn unstack_saves(system: &mut System, saves: &StackedSaves) {
    let pid = system.pid().to_owned();
    // No record is read unless a store is stacked, or a copy is kept that the row has a use for — of a
    // list of `Listed::Own`, or of a slot still to join: a boot with neither leaves the host's count of
    // what the title itself read back (`wie_validate`'s `db.resumed_reads`) to the title.
    // Reached anew at each use: a `&dyn DatabaseRepository` held over an await is not `Send`.
    let mut stacked = false;
    for name in saves.slots.iter().chain(saves.index.iter().map(|index| &index.0)) {
        if system.platform().database_repository().exists(name, &pid).await {
            let database = system.platform().database_repository().open(name, &pid).await;
            stacked |= database.get_record_ids().await.len() > 1;
        }
    }
    let mut kept = Vec::new();
    if let Some((list, Listed::Own { .. })) = &saves.index {
        let Some(records) = kept_records(system, list).await else {
            return;
        };
        kept = records;
    }
    // The copies a row has still to join from, a slot each: none when it does not join, or has.
    let mut join = saves.join;
    let mut copies = Vec::new();
    for name in saves.slots {
        if join.is_some() && joined_once(system, name).await {
            join = None;
        }
    }
    for name in saves.slots.iter().filter(|_| join.is_some()) {
        let Some(records) = kept_records(system, name).await else {
            return;
        };
        copies.push(records);
    }
    if !stacked && kept.is_empty() && copies.iter().all(Vec::is_empty) {
        return;
    }
    // The stores that are not yet what the fold leaves, each with the one record it is to hold.
    let mut folds = Vec::new();
    let mut newest = Vec::new();
    for (slot, name) in saves.slots.iter().enumerate() {
        let Some(mut records) = store_records(system, name, &pid).await else {
            tracing::warn!("Not folding the stacked saves of {pid}: a record of {name} could not be read");
            return;
        };
        let mut save = records.pop(); // none: never saved
        if save.as_ref().is_some_and(|save| save.is_empty()) {
            tracing::warn!("Not folding the stacked saves of {pid}: the newest record of {name} is empty");
            return;
        }
        let mut fold = !records.is_empty();
        if let (Some(join), Some(save)) = (join, &mut save) {
            let older = records.iter().rev().chain(copies[slot].iter().rev());
            let joined = join(save, &older.map(Vec::as_slice).collect::<Vec<_>>(), &newest);
            fold |= joined != *save;
            *save = joined;
        }
        if let Some(save) = &save
            && fold
        {
            folds.push((*name, save.clone()));
        }
        newest.push(save);
    }
    if let Some((list, listed)) = &saves.index {
        let Some(records) = store_records(system, list, &pid).await else {
            return;
        };
        let Some(index) = listed.record(&newest, records.iter().rev().chain(kept.iter().rev())) else {
            tracing::warn!("Not folding the stacked saves of {pid}: a slot's newest record has no share of {list}");
            return;
        };
        if !records.is_empty() && records.as_slice() != core::slice::from_ref(&index) {
            folds.push((list, index));
        }
    }
    for (name, _) in &folds {
        if !keep_records(system, name).await {
            tracing::warn!("Not folding the stacked saves of {pid}: the records of {name} could not be kept");
            return;
        }
    }
    tracing::info!("Folding stacked saves of {pid}: {} stores keep one record each", folds.len());
    for (name, record) in folds {
        let mut database = system.platform().database_repository().open(name, &pid).await;
        let mut ids = database.get_record_ids().await;
        ids.sort_unstable();
        if !database.set(1, &record).await {
            return;
        }
        for id in ids.into_iter().filter(|id| *id != 1) {
            database.delete(id).await;
        }
    }
    for (name, save) in saves.slots.iter().zip(&newest).filter(|_| join.is_some()) {
        if let Some(save) = save {
            keep_joined(system, name, save).await;
        }
    }
}

/// The row of the title with this jar, when the list has one.
pub fn stacked_saves(jar_md5: [u8; 16]) -> Option<&'static StackedSaves> {
    STACKED_SAVES.iter().find(|row| row.0 == jar_md5).map(|row| &row.2)
}
