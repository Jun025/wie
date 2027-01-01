use core::{mem::size_of, pin::Pin, task::Poll};

use alloc::{borrow::ToOwned, boxed::Box, collections::BTreeMap, format, string::String, vec, vec::Vec};

use bytemuck::Zeroable;
use futures::future::poll_fn;
use jvm::{ClassInstance, Result as JvmResult, runtime::JavaLangString};

use wie_backend::{
    Emulator, Event, Options, Pacing, Platform, System, TaskRunner, joined_once, keep_joined, keep_records, kept_records,
    owner_files::{JarLen, drop_owner_files, listed_jar_md5, turn_owner_sound_on},
    store_records,
};
use wie_core_arm::{Allocator, ArmCore};
use wie_jvm_support::JvmSupport;
use wie_util::{Result, WieError, write_generic};

use crate::{
    adf::{KtfAdf, find_client_bin, validate_client_bin_entry},
    runtime::{KtfJvmSupport, KtfJvmThreadContext},
};

pub const IMAGE_BASE: u32 = 0x100000;

fn is_clet_mode(main_class_name: &str) -> bool {
    main_class_name == "Clet"
}

// The jar `from_archive` runs, under the name it is mounted by (`None` when the archive does not hold
// it). `load` mounts the private directory at the root (`private_path`), so that is where the name is
// looked for: `P/<AID>.jar` is the jar as much as `<AID>.jar` is. Normally `<AID>.jar`, but some
// archives carry their only jar under another id (the ADF was re-issued with a new AID and the jar
// kept its original name): fall back to the sole `.jar` then; with zero or several jars keep
// `<AID>.jar` and let the load report it. `from_archive`, `archive_jar` and `validate_archive` all
// read this entry, so the jar that is hashed is the jar that runs.
fn archive_jar_entry<'a>(aid: &str, files: &'a BTreeMap<String, Vec<u8>>) -> (String, Option<&'a Vec<u8>>) {
    let expected = format!("{aid}.jar");
    // `load` mounts in map order: of two entries with one mounted name, the later is the one read.
    if let Some((_, jar)) = files.iter().rfind(|(path, _)| private_path(path) == expected) {
        return (expected, Some(jar));
    }
    let mut jars = files.iter().filter(|(path, _)| path.ends_with(".jar"));
    match (jars.next(), jars.next()) {
        (Some((only, jar)), None) => (private_path(only).to_owned(), Some(jar)),
        _ => (expected, None),
    }
}

/// Not a title: the MD5 of `wie_backend::owner_files::WIRING_PROBE_JAR`, which keys one row of each
/// list below in a test build only. A listed jar is game bytes and no test can hold one, so without
/// these rows nothing sees whether `from_archive` reaches the lists. The lists that ship do not have them.
#[cfg(test)]
const WIRING_PROBE_MD5: [u8; 16] = [
    0x26, 0x7b, 0x1e, 0x2a, 0x93, 0xff, 0x10, 0x59, 0x16, 0x5a, 0xc6, 0xe0, 0xd5, 0xc2, 0x3e, 0x4a,
];

/// Packaged saves written by the original owner's handset that no other host can load, keyed by the
/// MD5 of the title's jar (the jar identifies the build, as in `wie-backend`'s `ORPHAN_ENTRIES`).
/// Deliberately a list, never a rule — most KTF archives ship saves that load fine, and dropping
/// every `P/` save would change their start state. A dropped title boots as a fresh install does:
/// with no save, and writes its own.
const DEVICE_BOUND_SAVES: &[([u8; 16], JarLen, &[&str])] = &[
    #[cfg(test)]
    (
        WIRING_PROBE_MD5,
        JarLen(wie_backend::owner_files::WIRING_PROBE_JAR.len()),
        &["probe.bound"],
    ),
    // AID 0103451A (archive sha256 59263295de74…). `res/save.sav` +0x214 holds 0x01d14250, a heap
    // pointer of the handset that wrote it: the game reads 192 bytes into a struct, then
    // `stream_read`s 920 bytes to the struct's +0x30 — that stale pointer (docs/report/0398).
    // `res/savem.sav` came from the same handset and goes with it.
    (
        [
            0x69, 0x7c, 0xcf, 0x63, 0x8d, 0xf0, 0x4b, 0x98, 0x27, 0xdb, 0x67, 0x75, 0x34, 0x27, 0xd5, 0x8e,
        ],
        JarLen(568416),
        &["res/save.sav", "res/savem.sav"],
    ),
];

/// The original owner's progress, shipped in the archive, that «continue» opens: a new player would
/// pick up someone else's game. Measured per title — the original and a copy without only these files,
/// same keys — and kept to the titles where «continue» was seen to open it; the copy starts as a fresh
/// install does (the menu's default moves to «new», or «continue» says there is no save, and the new
/// game runs). Deliberately a list (docs/report/0419): an archive mixes progress with settings, game
/// data and download-complete flags, and dropping those stops titles that 0416 made playable.
const OWNER_PROGRESS_SAVES: &[([u8; 16], JarLen, &[&str])] = &[
    #[cfg(test)]
    (
        WIRING_PROBE_MD5,
        JarLen(wie_backend::owner_files::WIRING_PROBE_JAR.len()),
        &["probe.progress"],
    ),
    // 3185174d2121: the owner's hospital: «continue» opens it with nine stats at Lv9.
    (
        [
            0xe9, 0x18, 0x85, 0xfb, 0x2c, 0x0f, 0xec, 0x9e, 0xa9, 0x7a, 0x0d, 0x29, 0xc1, 0x5e, 0xd7, 0x2f,
        ],
        JarLen(527159),
        &["hospital1.dat", "hospital2.dat"],
    ),
    // 3b82763edba8: «continue» opens the owner's house with 39,395,782 in hand; dropped, it says there is no save.
    (
        [
            0x8c, 0x80, 0x40, 0x67, 0x86, 0x37, 0xea, 0xf3, 0x20, 0xe4, 0x43, 0x27, 0x0e, 0xc9, 0xc1, 0xc0,
        ],
        JarLen(1468410),
        &["real.db", "real.idx"],
    ),
    // 4bcd17980c05: «continue» opens the owner's run in the desert with 300 in hand.
    (
        [
            0x59, 0xca, 0xba, 0xbf, 0x2c, 0x20, 0xd6, 0x91, 0x43, 0x56, 0xd7, 0x92, 0xa4, 0x78, 0x28, 0x3f,
        ],
        JarLen(501440),
        &["LdmDataFile.dat"],
    ),
    // 4df05a4dc452: «continue» opens the owner's game with 10 coins; the config and doll files stay.
    (
        [
            0xd1, 0xdb, 0x89, 0x33, 0x26, 0x24, 0xee, 0xf4, 0x67, 0xec, 0xd8, 0xb6, 0x6a, 0xee, 0xcd, 0xdb,
        ],
        JarLen(394118),
        &["GameScore.txt"],
    ),
    // 5e53e490c6f1: «continue» opens the owner's year 196 with 15 players and 500M (its settings are in `wie_backend::owner_files::OWNER_SOUND_OFF_SETTINGS`).
    (
        [
            0x1a, 0x21, 0x23, 0xeb, 0x97, 0xe2, 0x51, 0xdb, 0xcb, 0x4b, 0x49, 0x0c, 0xee, 0x86, 0x30, 0xea,
        ],
        JarLen(762073),
        &["save0.txt"],
    ),
    // 6a885f89343c: the owner's two save slots and the slot index (scores 1720 and 1980).
    (
        [
            0x52, 0xfd, 0x30, 0xf7, 0x1d, 0x56, 0x67, 0x96, 0x2a, 0xa0, 0xab, 0x99, 0xf4, 0x70, 0x68, 0xb0,
        ],
        JarLen(788107),
        &["sky0.db", "sky0.idx", "sky2.db", "sky2.idx", "sky3.db", "sky3.idx"],
    ),
    // 6b51d12b4be6: «continue» opens the owner's story mode; dropped, it says there is no save.
    (
        [
            0xaf, 0x3f, 0x39, 0xb6, 0x04, 0x56, 0x5b, 0x81, 0x16, 0x06, 0x5a, 0xf5, 0x7c, 0xf5, 0x58, 0x11,
        ],
        JarLen(719490),
        &["hotong.dat"],
    ),
    // b1ec149b354c: «continue» opens the owner's 26 May accounts; the pizza, taste and topping tables are game data and stay.
    (
        [
            0x36, 0xaf, 0x8b, 0x87, 0xd8, 0x07, 0x46, 0x46, 0xbe, 0xfb, 0x64, 0x58, 0xce, 0x0f, 0x15, 0xff,
        ],
        JarLen(488517),
        &["gGameData.db", "gGameData.idx"],
    ),
    // e09aca27c132: «continue» opens the owner's season map with 8.88M; the fortune table stays.
    (
        [
            0x3f, 0x5c, 0x5e, 0x5a, 0x45, 0x21, 0x87, 0x05, 0x95, 0xc9, 0xbb, 0xfc, 0xa7, 0x82, 0xe8, 0x06,
        ],
        JarLen(674531),
        &["jsydata.db", "jsydata.idx"],
    ),
    // ead25bc6ffa7: «continue» is the menu's default and opens the owner's slot at Lv 31, 41% done; dropped,
    // the default is «new» and the cursor skips «load». `c` stays (without it the title starts a data
    // download) and so does `o` (the slot and the settings screen read the same with or without it).
    (
        [
            0xaf, 0xfc, 0xa9, 0x19, 0x93, 0x3f, 0xde, 0xe3, 0x65, 0x97, 0x2c, 0xb0, 0x5a, 0x8c, 0xd9, 0xc7,
        ],
        JarLen(572028),
        &["k"],
    ),
    // eb1614abed70: «continue» opens the owner's FILE 1 in the village; the 1-byte `certify`/`mix` flags stay.
    (
        [
            0x6a, 0x67, 0xa9, 0x86, 0xb4, 0x61, 0x1e, 0x52, 0x65, 0xe3, 0xd1, 0x7d, 0x05, 0x01, 0xa6, 0xcd,
        ],
        JarLen(506462),
        &["save0", "save0_crc"],
    ),
    // edd11ce9b8d7: «continue» opens the owner's scenario with the beginner course passed.
    (
        [
            0x3d, 0xfd, 0xc1, 0x4f, 0x9b, 0xbc, 0xda, 0x85, 0xed, 0xfd, 0x06, 0x39, 0xe7, 0x2c, 0x8b, 0x40,
        ],
        JarLen(438766),
        &["io.dat"],
    ),
];

/// The archive's private directory is mounted at the root, where the title looks for it. Archives
/// spell it `P/` or `p/`: 25 KTF titles ship theirs lowercase, and one of them (1793f87924d4) shows
/// «downloading 1/11» forever because `isFile` misses the data it shipped under `p/`
/// (docs/report/0414).
fn private_path(path: &str) -> &str {
    path.strip_prefix("P/").or_else(|| path.strip_prefix("p/")).unwrap_or(path)
}

struct KtfTaskRunner {
    core: ArmCore,
}

#[async_trait::async_trait]
impl TaskRunner for KtfTaskRunner {
    async fn run(&self, mut future: Pin<Box<dyn Future<Output = Result<()>> + Send>>) -> Result<()> {
        let mut core = self.core.clone();
        let ptr_thread_context = Allocator::alloc(&mut core, size_of::<KtfJvmThreadContext>() as u32)?;
        write_generic(&mut core, ptr_thread_context, KtfJvmThreadContext::zeroed())?;

        let mut poll_core = self.core.clone();
        let result = self
            .core
            .run_in_thread(move || {
                poll_fn(move |context| {
                    // KTF's first native init argument points at this cell and dereferences it for each stack check and try block.
                    if let Err(error) = KtfJvmSupport::set_current_thread_context(&mut poll_core, ptr_thread_context) {
                        return Poll::Ready(Err(error));
                    }

                    future.as_mut().poll(context)
                })
            })?
            .await;

        Allocator::free(&mut core, ptr_thread_context, size_of::<KtfJvmThreadContext>() as u32)?;

        result
    }

    fn others_preempted(&self) -> bool {
        self.core.others_preempted()
    }

    fn hold_others(&self, on: bool) -> bool {
        self.core.hold_others(on)
    }
}

/// One title's saves in `STACKED_SAVES`: every `slots` store holds one save, and a title that keeps a
/// list of its slots has it in `index` — one more store, of one record: a share a slot, in `slots` order.
/// A title whose one record is several saves, each written on its own day, has in `join` what makes
/// the record to leave: of the newest record and the ones before it, newest first.
struct StackedSaves {
    slots: &'static [&'static str],
    index: Option<(&'static str, Listed)>,
    join: Option<Join>,
}

type Join = fn(&[u8], &[&[u8]]) -> Vec<u8>;

/// What a slot's share of the list record is.
enum Listed {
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
fn four_fields(list: &[u8], slot: usize) -> Option<&[u8]> {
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
fn both_slots(newest: &[u8], older: &[&[u8]]) -> Vec<u8> {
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

/// Titles whose every save is `deleteDataBase` -> `openDataBase(create)` -> one `insertRecord`, and
/// whose every read is record 0. Until docs/report/0772 the delete did nothing, so a player's stores
/// hold one record per save ever made: the newest is the LAST one, the title shows the first, and with
/// the delete working the next save would drop the rest unseen. `unstack_saves` folds them at boot.
/// Deliberately a list, never a rule: a store with several records is how most titles save, and only
/// the title's own code says which stores it rewrites whole (CLAUDE.md «게임 파일 무수정 원칙» ⑶).
const STACKED_SAVES: &[([u8; 16], JarLen, StackedSaves)] = &[
    #[cfg(test)]
    (
        WIRING_PROBE_MD5,
        JarLen(wie_backend::owner_files::WIRING_PROBE_JAR.len()),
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
            join: Some(both_slots),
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
/// ones — the store's, then the copy's. So it runs for a store of one record too when a copy is kept
/// of it: that player was folded before the row joined, to the newest record alone, and may have
/// saved since — the record there is the newest, and it is copied before it is written over. From
/// then on the record left is kept as the mark (`joined_once`) and the row folds as any other: a slot
/// the title empties afterwards is not filled again.
async fn unstack_saves(system: &mut System, saves: &StackedSaves) {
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
            let joined = join(save, &older.map(Vec::as_slice).collect::<Vec<_>>());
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

/// The MD5 the lists above and `wie-backend`'s are keyed by, for a jar one of them could name. Only a
/// jar as long as a listed one is hashed: the lists have no row for any other.
fn listed_md5(jar: &[u8]) -> Option<[u8; 16]> {
    let saves = DEVICE_BOUND_SAVES.iter().chain(OWNER_PROGRESS_SAVES).map(|row| row.1);
    listed_jar_md5(jar, saves.chain(STACKED_SAVES.iter().map(|row| row.1)))
}

pub struct KtfEmulator {
    core: ArmCore,
    system: System,
}

impl KtfEmulator {
    pub fn from_archive(platform: Box<dyn Platform>, mut files: BTreeMap<String, Vec<u8>>, options: Options) -> Result<Self> {
        let adf = files
            .get("__adf__")
            .ok_or_else(|| WieError::FatalError("Missing __adf__ in KTF archive".into()))?;
        let adf = KtfAdf::parse(adf);

        tracing::info!("Loading app {}, pid {}, mclass {}", adf.aid, adf.pid, adf.mclass);
        if let Some((width, height)) = adf.display_size
            && let Err(error) = platform.screen().resize(width, height)
        {
            tracing::warn!("Ignoring unsupported display size {width}x{height}: {error}");
        }

        let (jar_filename, jar) = archive_jar_entry(&adf.aid, &files);
        let jar_md5 = jar.and_then(|jar| listed_md5(jar));
        if let Some(jar_md5) = jar_md5 {
            drop_owner_files(&mut files, jar_md5, DEVICE_BOUND_SAVES);
            drop_owner_files(&mut files, jar_md5, OWNER_PROGRESS_SAVES);
            turn_owner_sound_on(&mut files, jar_md5);
        }
        let stacked = STACKED_SAVES.iter().find(|row| Some(row.0) == jar_md5).map(|row| &row.2);

        Self::load(platform, &jar_filename, adf, files, options, stacked)
    }

    pub fn from_jar(
        platform: Box<dyn Platform>,
        jar_filename: &str,
        jar: Vec<u8>,
        pid: &str,
        aid: &str,
        main_class_name: Option<String>,
        options: Options,
    ) -> Result<Self> {
        let files = [(jar_filename.to_owned(), jar)].into_iter().collect();

        let adf = KtfAdf {
            name: String::new(),
            aid: aid.to_owned(),
            pid: pid.to_owned(),
            mclass: main_class_name.unwrap_or_default(),
            display_size: None,
            slvl: None,
        };

        Self::load(platform, jar_filename, adf, files, options, None)
    }

    pub fn loadable_archive(files: &BTreeMap<String, Vec<u8>>) -> bool {
        files.contains_key("__adf__")
    }

    /// The jar `from_archive` runs — the one the per-title tables above hash.
    pub fn archive_jar(files: &BTreeMap<String, Vec<u8>>) -> Option<&[u8]> {
        let adf = KtfAdf::parse(files.get("__adf__")?);
        archive_jar_entry(&adf.aid, files).1.map(Vec::as_slice)
    }

    pub fn archive_title(files: &BTreeMap<String, Vec<u8>>) -> Option<String> {
        let title = KtfAdf::parse(files.get("__adf__")?).name;
        (!title.is_empty()).then_some(title)
    }

    pub fn archive_id(files: &BTreeMap<String, Vec<u8>>) -> Option<String> {
        let id = KtfAdf::parse(files.get("__adf__")?).pid;
        (!id.is_empty()).then_some(id)
    }

    pub fn archive_icon(files: &BTreeMap<String, Vec<u8>>) -> Option<Vec<u8>> {
        files.get("big.icon").cloned()
    }

    pub fn loadable_jar(jar: &[u8]) -> bool {
        find_client_bin(jar).is_ok()
    }

    pub fn validate_archive(files: &BTreeMap<String, Vec<u8>>) -> Result<()> {
        let adf = files
            .get("__adf__")
            .ok_or_else(|| WieError::FatalError("Missing __adf__ in KTF archive".into()))?;
        // fork: the jar `from_archive` runs — `<AID>.jar`, or the archive's only jar (`archive_jar_entry`).
        let (jar_filename, jar) = archive_jar_entry(&KtfAdf::parse(adf).aid, files);
        let jar = jar.ok_or_else(|| WieError::FatalError(format!("Missing {jar_filename} in KTF archive")))?;
        Self::validate_jar(jar)
    }

    pub fn validate_jar(jar: &[u8]) -> Result<()> {
        let (filename, client_bin) = find_client_bin(jar)?;
        validate_client_bin_entry(&filename, &client_bin)
    }

    fn load(
        platform: Box<dyn Platform>,
        jar_filename: &str,
        adf: KtfAdf,
        files: BTreeMap<String, Vec<u8>>,
        options: Options,
        stacked: Option<&'static StackedSaves>,
    ) -> Result<Self> {
        let mut core = ArmCore::new(options)?;
        let system = System::new(platform, &adf.pid, &adf.aid, KtfTaskRunner { core: core.clone() });

        // Each file moves into the filesystem: the archive map is this loader's own.
        for (path, data) in files {
            let path = private_path(&path);
            // Upstream runs `validate_jar` here. fork: only the header verdict is taken this early — a jar
            // that is not a zip, or holds no client.bin, reports from the start task as it always has.
            if path == jar_filename
                && let Ok((filename, client_bin)) = find_client_bin(&data)
            {
                validate_client_bin_entry(&filename, &client_bin)?;
            }
            system.filesystem().add_virtual(path, data);
        }

        Allocator::init(&mut core)?;

        let mut core_clone = core.clone();
        let mut system_clone = system.clone();
        let jar_filename_clone = jar_filename.to_owned();
        system.spawn(async move || {
            // Before the title reads a store: the host has put the player's saves in by now.
            if let Some(stacked) = stacked {
                unstack_saves(&mut system_clone, stacked).await;
            }
            Self::start(&mut core_clone, &mut system_clone, jar_filename_clone, adf).await
        });

        Ok(Self { core, system })
    }

    #[tracing::instrument(name = "start", skip_all)]
    async fn start(core: &mut ArmCore, system: &mut System, jar_filename: String, adf: KtfAdf) -> Result<()> {
        let properties = adf.slvl.iter().map(|x| ("wie.slvl", x.as_str())).collect::<Vec<_>>();
        let (jvm, class_loader) = KtfJvmSupport::init(core, system, Some(&jar_filename), &properties).await?;

        // A jar loaded by itself has no ADF to name the class: the image's own Jlet is started.
        let main_class_name = if adf.mclass.is_empty() {
            KtfJvmSupport::entry_class(core, &jvm, &*class_loader)
                .await?
                .ok_or_else(|| WieError::FatalError("Main class not found".into()))?
        } else {
            adf.mclass.replace('.', "/")
        };
        let clet_mode = is_clet_mode(&main_class_name);

        let main_class_name_java = JavaLangString::from_rust_string(&jvm, &main_class_name).await.unwrap();
        let _main_class: Box<dyn ClassInstance> = jvm
            .invoke_virtual(
                &class_loader,
                "net/wie/KtfClassLoader",
                "loadClass",
                "(Ljava/lang/String;)Ljava/lang/Class;",
                (main_class_name_java.clone(),),
            )
            .await
            .unwrap();

        // fork: upstream dropped this with its own GC-root visitor (#1542). Ours roots a native class's
        // statics through its registration, so it stays.
        KtfJvmSupport::register_static_classes(core, &jvm, class_loader, &main_class_name).await?;

        let mut args_array = jvm.instantiate_array("Ljava/lang/String;", 1).await.unwrap();
        jvm.store_array(&mut args_array, 0, vec![main_class_name_java]).await.unwrap();
        let result: JvmResult<()> = jvm
            .invoke_static("org/kwis/msp/lcdui/Main", "main", "([Ljava/lang/String;)V", (args_array,))
            .await;

        let result = match result {
            Ok(()) if clet_mode => KtfJvmSupport::disable_midp_paint(&jvm).await,
            result => result,
        };

        JvmSupport::finish_launch(&jvm, result).await
    }
}

// Tasks and SVC handlers hold clones of the system, the core and the JVM, so dropping the emulator frees
// nothing unless the cycles are cut.
impl Drop for KtfEmulator {
    fn drop(&mut self) {
        self.system.teardown();
        self.core.teardown();
        wie_jvm_support::guest_roots::forget(self.core.id());
    }
}

impl Emulator for KtfEmulator {
    fn is_preparing(&self) -> bool {
        self.core.is_preparing()
    }

    fn handle_event(&mut self, event: Event) {
        self.system.event_queue().push(event)
    }

    fn take_pacing(&mut self) -> Pacing {
        self.system.pacing().take()
    }

    fn tick_for(&mut self, budget_ms: u64) -> Result<()> {
        self.system.tick_for(budget_ms).map_err(|x| {
            let reg_stack = self.core.dump_reg_stack(IMAGE_BASE);
            match x {
                WieError::FatalError(msg) => WieError::FatalError(format!("{msg}\n{reg_stack}")),
                _ => WieError::FatalError(format!("{x}\n{reg_stack}")),
            }
        })
    }
}

#[cfg(test)]
mod tests {
    use alloc::{boxed::Box, sync::Arc};
    use core::sync::atomic::{AtomicU32, AtomicUsize, Ordering};

    use test_utils::TestPlatform;
    use wie_backend::{System, YieldFuture};
    use wie_core_arm::{Allocator, ArmCore};
    use wie_util::{Result, WieError};

    use super::{
        DEVICE_BOUND_SAVES, KtfJvmSupport, KtfTaskRunner, OWNER_PROGRESS_SAVES, STACKED_SAVES, StackedSaves, WIRING_PROBE_MD5, private_path,
    };

    /// `docs/contracts/runtime-adjustments.tsv` lists exactly these tables: a row added here without a
    /// ledger row — or a ledger row left behind — fails (CLAUDE.md «게임 파일 무수정 원칙»).
    #[test]
    fn the_ledger_lists_exactly_these_tables() {
        // The probe rows are not titles and are in a test build only.
        let titles = |table: &[([u8; 16], super::JarLen, &[&str])]| {
            let keys = table.iter().map(|x| x.0).filter(|key| *key != WIRING_PROBE_MD5);
            keys.map(test_utils::hex).collect::<alloc::vec::Vec<_>>()
        };
        test_utils::assert_ledger_lists("device-bound-saves", titles(DEVICE_BOUND_SAVES));
        test_utils::assert_ledger_lists("owner-progress-saves", titles(OWNER_PROGRESS_SAVES));
        let stacked = STACKED_SAVES.iter().map(|x| x.0).filter(|key| *key != WIRING_PROBE_MD5);
        test_utils::assert_ledger_lists("stacked-saves", stacked.map(test_utils::hex));
    }

    /// A jar as long as any row's here is hashed, so the row can name it: leave these two lists out of
    /// `listed_md5` and their titles load with the owner's saves, every other test green.
    #[test]
    fn a_jar_as_long_as_a_row_here_is_hashed() {
        let lens = DEVICE_BOUND_SAVES.iter().chain(OWNER_PROGRESS_SAVES).map(|row| row.1);
        for len in lens.chain(STACKED_SAVES.iter().map(|row| row.1)) {
            assert!(super::listed_md5(&alloc::vec![0; len.0]).is_some(), "{len:?}");
        }
        assert_eq!(super::listed_md5(&[0; 7]), None);
    }

    // Measured, not derivable (docs/report/0689); the MD5 is `md5 -q <jar>` output pasted as-is. Exactly
    // `k`: the two files beside it are not the owner's progress, and without `c` the title does not start.
    #[test]
    fn owner_progress_rows_cover_the_measured_titles() {
        let row = OWNER_PROGRESS_SAVES
            .iter()
            .find(|x| test_utils::hex(x.0) == "affca919933fdee365972cb05a8cd9c7"); // ead25bc6ffa7
        assert_eq!(row.map(|(_, len, names)| (len.0, *names)), Some((572028, &["k"][..])));
    }

    #[test]
    fn private_directory_mounts_at_the_root_in_either_case() {
        assert_eq!(private_path("P/res/save.sav"), "res/save.sav");
        assert_eq!(private_path("p/imgChar_.dat"), "imgChar_.dat");
        assert_eq!(private_path("res/other.sav"), "res/other.sav");
    }

    // The rows are pinned in `wie-backend`; this pins that the KTF mount path applies them — and, with a
    // jar sorting on either side of it, that the jar `from_archive` runs is the one `archive_jar` names
    // (the rows key on that jar's MD5, so a loader that picks another jar leaves all three files as shipped).
    #[test]
    fn from_archive_turns_the_owner_sound_on() {
        use alloc::{collections::BTreeMap, vec};
        use wie_backend::{Options, owner_files::WIRING_PROBE_JAR};

        let files = BTreeMap::from([
            ("__adf__".into(), b"AID:probe\nPID:probe\nMClass:Probe\n".to_vec()),
            ("a.jar".into(), b"not the jar".to_vec()),
            ("probe.jar".into(), WIRING_PROBE_JAR.to_vec()),
            ("z.jar".into(), b"not the jar".to_vec()),
            ("P/probe.sav".into(), vec![0]),
            ("P/probe.opt".into(), vec![0]),
            ("P/probe.xor".into(), vec![0]),
        ]);
        let options = Options {
            enable_gdbserver: false,
            aot: None,
            profile: None,
        };
        assert_eq!(super::KtfEmulator::archive_jar(&files), Some(WIRING_PROBE_JAR));
        let emulator = super::KtfEmulator::from_archive(Box::new(TestPlatform::new()), files, options).unwrap();

        assert_eq!(emulator.system.filesystem().virtual_file("probe.sav"), None);
        assert_eq!(emulator.system.filesystem().virtual_file("probe.opt"), Some(vec![1]));
        assert_eq!(emulator.system.filesystem().virtual_file("probe.xor"), Some(vec![1]));
    }

    // The same for this crate's own two lists. Take either `drop_owner_files` line out of `from_archive`
    // and its titles mount the owner's saves again; only a log line used to show it. A wrong
    // `WIRING_PROBE_MD5` fails here too (no row would name the jar); a file no row names is mounted as shipped.
    #[test]
    fn from_archive_does_not_mount_the_owner_saves() {
        use alloc::{collections::BTreeMap, vec};
        use wie_backend::{Options, owner_files::WIRING_PROBE_JAR};

        let files = BTreeMap::from([
            ("__adf__".into(), b"AID:probe\nPID:probe\nMClass:Probe\n".to_vec()),
            ("probe.jar".into(), WIRING_PROBE_JAR.to_vec()),
            ("P/probe.progress".into(), vec![0]),
            ("p/probe.bound".into(), vec![0]),
            ("P/probe.kept".into(), vec![7]),
        ]);
        let options = Options {
            enable_gdbserver: false,
            aot: None,
            profile: None,
        };
        let emulator = super::KtfEmulator::from_archive(Box::new(TestPlatform::new()), files, options).unwrap();

        assert_eq!(emulator.system.filesystem().virtual_file("probe.progress"), None);
        assert_eq!(emulator.system.filesystem().virtual_file("probe.bound"), None);
        assert_eq!(emulator.system.filesystem().virtual_file("probe.kept"), Some(vec![7]));
    }

    // A player's stores as the delete that did nothing left them (the report behind docs/report/0772, in
    // small): slot 0 saved three times, slot 1 once, slot 2 never, and the index one record per save —
    // each written from the FIRST index record plus that session's saves, so its last record names slot 0's
    // first save and no slot 1. Booting the listed jar folds them before the title runs: every slot is its
    // newest save, and the index is those saves' heads — and every store that changed is first copied
    // whole to where the title does not reach. A second boot changes nothing, copies included; neither
    // does a jar no row names. Take the `unstack_saves` call out of `load` and the first block fails;
    // take the `keep_records` loop out of `unstack_saves` and the copies are not there.
    #[test]
    fn from_archive_folds_the_stacked_saves_of_a_listed_title() {
        use alloc::{collections::BTreeMap, vec, vec::Vec};
        use futures::FutureExt;
        use wie_backend::{Options, Platform, owner_files::WIRING_PROBE_JAR};

        let stores = |platform: &dyn Platform, pid: &str| {
            ["probe", "probe0", "probe1", "probe2"].map(|name| {
                let repository = platform.database_repository();
                if !repository.exists(name, pid).now_or_never().unwrap() {
                    return None;
                }
                let database = repository.open(name, pid).now_or_never().unwrap();
                let mut ids = database.get_record_ids().now_or_never().unwrap();
                ids.sort();
                Some(
                    ids.into_iter()
                        .map(|id| database.get(id).now_or_never().unwrap().unwrap())
                        .collect::<Vec<_>>(),
                )
            })
        };
        let boot = |jar: &[u8], pid: &str| {
            let platform = TestPlatform::with_clock(own_clock());
            let add = |name: &str, data: &[u8]| {
                let mut database = platform.database_repository().open(name, pid).now_or_never().unwrap();
                database.add(data).now_or_never().unwrap();
            };
            for (slot, save, index) in [
                ("probe0", b"A1.", b"A1\0\0\0\0"),
                ("probe0", b"A2.", b"A2\0\0\0\0"),
                ("probe1", b"B1.", b"A2B1\0\0"),
                ("probe0", b"A3.", b"A3B1\0\0"),
                ("probe0", b"A4.", b"A4\0\0\0\0"), // a later session: begun from the first index record
            ] {
                add(slot, save);
                add("probe", index);
            }
            let files = BTreeMap::from([
                ("__adf__".into(), alloc::format!("AID:probe\nPID:{pid}\nMClass:Probe\n").into_bytes()),
                ("probe.jar".into(), jar.to_vec()),
            ]);
            let options = Options {
                enable_gdbserver: false,
                aot: None,
                profile: None,
            };
            let mut emulator = super::KtfEmulator::from_archive(Box::new(platform), files, options).unwrap();
            let _ = emulator.system.tick(); // the start task: fold, then a jar that is no jar fails to load
            emulator
        };

        let mut listed = boot(WIRING_PROBE_JAR, "probe");
        let stacked = stores(boot(b"another jar", "probe").system.platform(), "probe");
        let folded = [
            Some(vec![b"A4B1\0\0".to_vec()]),
            Some(vec![b"A4.".to_vec()]),
            Some(vec![b"B1.".to_vec()]),
            None,
        ];
        // The copies: the two stores that changed as they were, and none of the slot that did not.
        let kept = [stacked[0].clone(), stacked[1].clone(), None, None];
        assert_eq!(stores(listed.system.platform(), "probe"), folded);
        assert_eq!(stores(listed.system.platform(), "probe/kept-before-delete"), kept);
        let mut system = listed.system.clone();
        listed.system.spawn(async move || {
            super::unstack_saves(&mut system, &STACKED_SAVES[0].2).await;
            Ok(())
        });
        let _ = listed.system.tick();
        assert_eq!(stores(listed.system.platform(), "probe"), folded);
        assert_eq!(stores(listed.system.platform(), "probe/kept-before-delete"), kept);

        let mut unlisted = boot(b"another jar", "other");
        assert_eq!(
            stores(unlisted.system.platform(), "other").map(|store| store.map(|records| records.len())),
            [Some(5), Some(4), Some(1), None]
        );
        assert_eq!(stores(unlisted.system.platform(), "other/kept-before-delete"), [None, None, None, None]);

        // A row with no list of its slots (86132b2ed76f — one store is the whole save): that store keeps
        // its newest record, and no other store moves.
        static SOLO: StackedSaves = StackedSaves {
            slots: &["probe0"],
            index: None,
            join: None,
        };
        let mut system = unlisted.system.clone();
        unlisted.system.spawn(async move || {
            super::unstack_saves(&mut system, &SOLO).await;
            Ok(())
        });
        let _ = unlisted.system.tick();
        let solo = stores(unlisted.system.platform(), "other");
        assert_eq!(solo[1], Some(vec![b"A4.".to_vec()]));
        assert_eq!(solo.map(|store| store.map(|records| records.len())), [Some(5), Some(1), Some(1), None]);
        assert_eq!(
            stores(unlisted.system.platform(), "other/kept-before-delete"),
            [None, stacked[1].clone(), None, None]
        );
    }

    // What the fold leaves alone, and what it does with a list of one record. Each case is the probe row
    // (slots `probe0..2` · list `probe` · head 2) over the stores given, then those stores and their
    // copies. Take the `keep_records` loop out of `unstack_saves`, or its newest-record check, or
    // fold by deleting the store and adding the newest again, and a case below fails.
    #[test]
    fn a_fold_drops_no_record_it_has_not_kept() {
        use alloc::vec::Vec;
        use futures::FutureExt;
        use wie_backend::{DefaultTaskRunner, Platform};

        const KEPT: &str = "probe/kept-before-delete";
        type Stores = [Vec<Vec<u8>>; 3];
        let fold = |before: &[(&str, &[u8])], copy_there: &[(&str, &[u8])], disk: Option<Disk>| -> System {
            let platform = TestPlatform::with_clock(own_clock());
            for (app_id, records) in [("probe", before), (KEPT, copy_there)] {
                for (name, data) in records {
                    let mut database = platform.database_repository().open(name, app_id).now_or_never().unwrap();
                    database.add(data).now_or_never().unwrap();
                }
            }
            let platform: Box<dyn Platform> = match disk {
                Some(disk) => Box::new(FullDisk(platform, disk)),
                None => Box::new(platform),
            };
            let mut system = System::new(platform, "probe", "probe", DefaultTaskRunner);
            let mut inner = system.clone();
            system.spawn(async move || {
                super::unstack_saves(&mut inner, &STACKED_SAVES[0].2).await;
                Ok(())
            });
            let _ = system.tick();
            system
        };
        let stores = |system: &System| -> (Stores, Stores) {
            let read = |app_id: &str| {
                ["probe", "probe0", "probe1"].map(|name| wie_backend::store_records(system, name, app_id).now_or_never().unwrap().unwrap())
            };
            (read("probe"), read(KEPT))
        };
        let folded = |before: &[(&str, &[u8])], copy_there: &[(&str, &[u8])]| stores(&fold(before, copy_there, None));
        let of = |all: &[(&str, &[u8])]| {
            ["probe", "probe0", "probe1"].map(|name| all.iter().filter(|x| x.0 == name).map(|x| x.1.to_vec()).collect::<Vec<_>>())
        };

        // The newest record of a slot is empty, or shorter than the list's share of it: nothing is folded
        // (the older save used to go and the list to zeros — docs/report/0772's review, F3).
        for newest in [&b"A"[..], b""] {
            let before = [("probe0", &b"A1."[..]), ("probe0", newest), ("probe", b"A1\0\0\0\0")];
            assert_eq!(folded(&before, &[]), (of(&before), of(&[])));
        }
        let before = [("probe0", &b"A1."[..]), ("probe0", b"A2."), ("probe1", b""), ("probe", b"A1\0\0\0\0")];
        assert_eq!(folded(&before, &[]).0, of(&before));

        let before = [("probe0", &b"A1."[..]), ("probe0", b"A2."), ("probe", b"A1\0\0\0\0")];
        let after = [("probe0", &b"A2."[..]), ("probe", b"A2\0\0\0\0")];
        // A copy is already there and lacks these records: it gets them after its own, and then the
        // fold goes on. What an engine from before the delete worked leaves of a store this one had
        // folded (docs/report/0780's review, F1): that engine's save is the newest, and once the next
        // save deleted the store it was in no store and no copy.
        let older = [
            ("probe0", &b"A2."[..]),
            ("probe0", b"A3."),
            ("probe", b"A2\0\0\0\0"),
            ("probe", b"A3\0\0\0\0"),
        ];
        let copy = [("probe0", &b"A1."[..]), ("probe0", b"A2."), ("probe", b"A1\0\0\0\0")];
        let newer = [("probe0", &b"A3."[..]), ("probe", b"A3\0\0\0\0")];
        let grown = [
            ("probe0", &b"A1."[..]),
            ("probe0", b"A2."),
            ("probe0", b"A3."),
            ("probe", b"A1\0\0\0\0"),
            ("probe", b"A2\0\0\0\0"),
            ("probe", b"A3\0\0\0\0"),
        ];
        assert_eq!(folded(&older, &copy), (of(&newer), of(&grown)));
        // Only a stacked store adds to its copy: a save the title makes with the delete working leaves
        // one record, and a boot on it leaves the copy as it was — no save grows it.
        let saved = [("probe0", &b"A4."[..]), ("probe", b"A4\0\0\0\0")];
        assert_eq!(folded(&saved, &grown), (of(&saved), of(&grown)));
        // One that does hold them is what an interrupted fold left — the newest on record 1 and still
        // the last: the fold goes on, and the copy is not written again.
        let interrupted = [("probe0", &b"A2."[..]), ("probe0", b"A2."), ("probe", b"A2\0\0\0\0")];
        let whole = [("probe0", &b"A1."[..]), ("probe0", b"A2.")];
        assert_eq!(folded(&interrupted, &whole), (of(&after), of(&whole)));

        // Slots stacked and a list of one record (F4): the list is written from the slots, its record kept.
        let kept = [("probe0", &b"A1."[..]), ("probe0", b"A2."), ("probe", b"A1\0\0\0\0")];
        assert_eq!(folded(&before, &[]), (of(&after), of(&kept)));
        // Nothing stacked: a list that is not its slots' heads is the title's own business.
        let single = [("probe0", &b"A1."[..]), ("probe", b"ZZ\0\0\0\0")];
        assert_eq!(folded(&single, &[]), (of(&single), of(&[])));
        // With a copy kept of that list too: only a list of `Listed::Own` is written again for its copy.
        let list = [("probe", &b"A1\0\0\0\0"[..])];
        assert_eq!(folded(&single, &list), (of(&single), of(&list)));

        // A host whose writes fail. To the copies: nothing is folded, and no half copy is left for the
        // next boot to take for a whole one. To the title's stores (F5): the copies are made, the newest
        // cannot be written over record 1, and every record is where it was.
        let full = fold(&before, &[], Some(Disk::NoCopyWritten));
        assert_eq!(stores(&full), (of(&before), of(&[])));
        assert!(!full.platform().database_repository().exists("probe0", KEPT).now_or_never().unwrap());
        // The same host and a copy that was there before: it cannot get the records it lacks, so nothing
        // is folded — and the copy stays. Only a copy the call itself made is taken away again (PR 798's
        // review, F1: drop `made` from that test in `keep` and a player's whole copy went here).
        assert_eq!(stores(&fold(&older, &copy, Some(Disk::NoCopyWritten))), (of(&older), of(&copy)));
        assert_eq!(stores(&fold(&before, &[], Some(Disk::NoStoreWritten))), (of(&before), of(&kept)));
        // The same with a host that still drops records (the review's F3): the newest was not written
        // over record 1, so not one is dropped.
        assert_eq!(stores(&fold(&before, &[], Some(Disk::NoRecordSet))), (of(&before), of(&kept)));
        // A host whose `open` makes no store (upstream's, `wie-app` — the review's F2): the copies are
        // made all the same, and the fold goes on.
        assert_eq!(stores(&fold(&before, &[], Some(Disk::OpenMakesNoStore))), (of(&after), of(&kept)));
        // And one that lists a record it cannot read — here the newest: the one before it is not taken
        // for the newest, and nothing is copied or dropped.
        let three = [("probe0", &b"A1."[..]), ("probe0", b"A2."), ("probe0", b"A3."), ("probe", b"A1\0\0\0\0")];
        let unread = fold(&three, &[], Some(Disk::NewestUnread));
        let slot = unread.platform().database_repository().open("probe0", "probe").now_or_never().unwrap();
        assert_eq!(slot.get_record_ids().now_or_never().unwrap().len(), 3);
        assert!(!unread.platform().database_repository().exists("probe0", KEPT).now_or_never().unwrap());
    }

    /// `unstack_saves` of a row over these stores of the title — a name and a record, in order — and these
    /// copies kept from them; then, by name, what a store holds and what its copy does.
    type Held = (alloc::vec::Vec<alloc::vec::Vec<u8>>, alloc::vec::Vec<alloc::vec::Vec<u8>>);
    fn unstacked(saves: &'static StackedSaves, stores: &[(&str, &[u8])], copies: &[(&str, &[u8])]) -> impl Fn(&str) -> Held + use<> {
        let held = unstacked_in(saves, &[("probe", stores), ("probe/kept-before-delete", copies)], None);
        move |name| (held(name, "probe"), held(name, "probe/kept-before-delete"))
    }

    /// The same over any app ids of the title `probe`, on a host gone wrong when one is named; then what
    /// the store of a name holds under an app id.
    type Stores<'a> = [(&'a str, &'a [(&'a str, &'a [u8])])];
    type Records = alloc::vec::Vec<alloc::vec::Vec<u8>>;
    fn unstacked_in(saves: &'static StackedSaves, held: &Stores, disk: Option<Disk>) -> impl Fn(&str, &str) -> Records + use<> {
        use futures::FutureExt;
        use wie_backend::Platform;

        let platform = TestPlatform::with_clock(own_clock());
        for (app_id, records) in held {
            for (name, data) in *records {
                let mut database = platform.database_repository().open(name, app_id).now_or_never().unwrap();
                database.add(data).now_or_never().unwrap();
            }
        }
        let platform: Box<dyn Platform> = match disk {
            Some(disk) => Box::new(FullDisk(platform, disk)),
            None => Box::new(platform),
        };
        let mut system = System::new(platform, "probe", "probe", wie_backend::DefaultTaskRunner);
        let mut inner = system.clone();
        system.spawn(async move || {
            super::unstack_saves(&mut inner, saves).await;
            Ok(())
        });
        let _ = system.tick();
        move |name, app_id| wie_backend::store_records(&system, name, app_id).now_or_never().unwrap().unwrap()
    }

    /// A clock of the test's own. `TestPlatform::new()` reads one all tests share, 8 ms a read, and a
    /// tick is 14 ms: one read from another test between a tick's first two ends it before the fold ran.
    fn own_clock() -> test_utils::TestClock {
        test_utils::TestClock::stepping(1)
    }

    fn row(sha12: &str, md5: &str) -> &'static StackedSaves {
        let row = STACKED_SAVES.iter().find(|row| test_utils::hex(row.0) == md5);
        &row.unwrap_or_else(|| panic!("no row of {sha12}")).2
    }

    // 52f1f32e3f72 · 41466fc7f709, over stores shaped as measured (docs/report/0781 §3): a save is five
    // bytes, four `writeUTF` names — the player's is typed, so of any length — and then the four bytes
    // the list shows for its slot; a slot never saved is 3 0 0 0 there. The list is put together from
    // shares the player's own list records hold. Take the `of` test out of `Listed::record`, or the
    // copies out of what it looks through, or the `kept` half of the test that lets the fold run, and a
    // case below fails.
    #[test]
    fn a_list_is_put_together_from_shares_the_title_wrote() {
        use alloc::{vec, vec::Vec};

        let saves = row("52f1f32e3f72", "47989e0c4fd0665a5760b4e52d90b2ed");
        let save = |who: u8, day: u8, rest: u8| -> Vec<u8> {
            let names = [&b"abc"[..], b"", b"a longer name", b"de"];
            let names = names.iter().flat_map(|name| [&(name.len() as u16).to_be_bytes()[..], name].concat());
            [0; 5].into_iter().chain(names).chain([who, 7, 3, day, rest, rest]).collect()
        };
        let list = |slots: [Option<u8>; 3]| -> Vec<u8> { slots.iter().flat_map(|day| day.map_or([3, 0, 0, 0], |day| [0, 7, 3, day])).collect() };
        let (s5, s12, t12, s6) = (save(0, 5, 1), save(0, 12, 2), save(0, 12, 3), save(0, 6, 4));
        let lists = [list([Some(5), None, None]), list([Some(5), Some(12), None]), list([Some(12), None, None])];

        // Two sessions as played: the first slot on the 5th and the second on the 12th; then, begun
        // again from the first list record, the first slot on the 12th. No list record names both.
        let stacked = [
            ("mpData0", &s5[..]),
            ("mpData0", &s12),
            ("mpData1", &t12),
            ("mpL", &lists[0]),
            ("mpL", &lists[1]),
            ("mpL", &lists[2]),
        ];
        let held = unstacked(saves, &stacked, &[]);
        assert_eq!(held("mpData0"), (vec![s12.clone()], vec![s5.clone(), s12.clone()]));
        assert_eq!(held("mpData1"), (vec![t12.clone()], vec![]));
        assert_eq!(held("mpL"), (vec![list([Some(12), Some(12), None])], lists.to_vec()));
        assert_eq!(held("mpData2"), (vec![], vec![]));

        // The newest save of a slot has a share no list record of the player's holds — here another
        // student, which was not measured: nothing is folded and nothing copied.
        let other = save(1, 12, 2);
        let unknown = [("mpData0", &s5[..]), ("mpData0", &other), ("mpL", &lists[0]), ("mpL", &lists[2])];
        let held = unstacked(saves, &unknown, &[]);
        assert_eq!(held("mpData0"), (vec![s5.clone(), other.clone()], vec![]));
        assert_eq!(held("mpL"), (vec![lists[0].clone(), lists[2].clone()], vec![]));

        // A player who saved once with the delete working before this row was here: that save took the
        // place of the first slot's records and of the list's, and both were kept (`keep_records_once`).
        // The save just made stays the first slot; the second slot's save, which that list does not
        // name, is named again from a kept list record; and the list that is written over is kept too.
        let once = list([Some(6), None, None]);
        let saved_once = [("mpData0", &s6[..]), ("mpData1", &t12), ("mpL", &once)];
        let copies = [
            ("mpData0", &s5[..]),
            ("mpData0", &s12),
            ("mpL", &lists[0]),
            ("mpL", &lists[1]),
            ("mpL", &lists[2]),
        ];
        let held = unstacked(saves, &saved_once, &copies);
        assert_eq!(held("mpData0"), (vec![s6.clone()], vec![s5.clone(), s12.clone()]));
        assert_eq!(held("mpData1"), (vec![t12.clone()], vec![]));
        let kept = lists.iter().cloned().chain([once.clone()]).collect::<Vec<_>>();
        assert_eq!(held("mpL"), (vec![list([Some(6), Some(12), None])], kept.clone()));
        // And booted again: nothing moves, and the copy does not grow.
        let again = [("mpData0", &s6[..]), ("mpData1", &t12), ("mpL", &held("mpL").0[0])];
        let copies = copies.into_iter().chain([("mpL", &once[..])]).collect::<Vec<_>>();
        assert_eq!(unstacked(saves, &again, &copies)("mpL"), (vec![list([Some(6), Some(12), None])], kept));

        // Nothing stacked and nothing kept: the title's own business, whatever its list says.
        let own = [("mpData1", &t12[..]), ("mpL", &lists[0])];
        assert_eq!(unstacked(saves, &own, &[])("mpL"), (vec![lists[0].clone()], vec![]));

        // A slot with no store is named by a kept list record and not by the list: the list is looked
        // through first, so that slot stays as the list has it — no save is named that no slot holds.
        let gone = [("mpData0", &s6[..]), ("mpL", &once)];
        let held = unstacked(saves, &gone, &[("mpL", &lists[1])]);
        assert_eq!(held("mpL"), (vec![once.clone()], vec![lists[1].clone()]));
    }

    // 96dc32e781d3, the same (docs/report/0781 §4): the profile is text — four fields closed by `|` for
    // the user save and four for the automatic one — and a save is text whose seventh field is the time
    // played, which its share of the profile repeats. The stores are the two sessions as measured.
    #[test]
    fn a_profile_is_put_together_from_the_fields_of_each_save() {
        use alloc::{format, vec, vec::Vec};

        let saves = row("96dc32e781d3", "65a70b4339cd9072ca75f2565cc040e0");
        let save = |played: u32| format!("0|0|0|0|0|0|{played}|0|0|the rest|").into_bytes();
        let profile = |user: &str, auto: &str| format!("User Data|{user}|Auto Data|{auto}|").into_bytes();
        let none = "Empty|0|";
        let profiles = [
            profile("week 1|42000|00:00:42", none),
            profile("week 1|42000|00:00:42", "week 2|63017|00:01:03"),
            profile("week 1|42000|00:00:42", "week 3|81017|00:01:21"),
            profile("week 3|100000|00:01:40", none),
            profile("week 1|42000|00:00:42", "week 2|60017|00:01:00"),
        ];
        let user = [save(42000), save(100000)];
        let auto = [save(63017), save(81017), save(60017)];
        let stores = |user: &[Vec<u8>]| -> Vec<(&'static str, Vec<u8>)> {
            let user = user.iter().map(|save| ("cnm_data0", save.clone()));
            let auto = auto.iter().map(|save| ("cnm_data1", save.clone()));
            user.chain(auto)
                .chain(profiles.iter().map(|profile| ("save_profile", profile.clone())))
                .collect()
        };
        let stacked = stores(&user);
        let stacked = stacked.iter().map(|x| (x.0, &x.1[..])).collect::<Vec<_>>();
        let held = unstacked(saves, &stacked, &[]);
        assert_eq!(held("cnm_data0"), (vec![save(100000)], user.to_vec()));
        assert_eq!(held("cnm_data1"), (vec![save(60017)], auto.to_vec()));
        let folded = profile("week 3|100000|00:01:40", "week 2|60017|00:01:00");
        assert_eq!(held("save_profile"), (vec![folded], profiles.to_vec()));

        // A newest save whose time no profile record repeats: nothing is folded.
        let unknown = stores(&[save(42000), save(7)]);
        let unknown = unknown.iter().map(|x| (x.0, &x.1[..])).collect::<Vec<_>>();
        let held = unstacked(saves, &unknown, &[]);
        assert_eq!(held("cnm_data1"), (auto.to_vec(), vec![]));
        assert_eq!(held("save_profile"), (profiles.to_vec(), vec![]));

        // The shares themselves: a profile of two has no third, and a cut-off one has no second.
        assert_eq!(super::four_fields(b"a|b|c||d|e|f|g|", 1), Some(&b"d|e|f|g|"[..]));
        assert_eq!(super::four_fields(b"a|b|c||d|e|f|g|", 2), None);
        assert_eq!(super::four_fields(b"a|b|c||d|e|f", 1), None);
    }

    // 86132b2ed76f, over records as measured (docs/report/0782 §1 — the list of stages is cut short
    // here): slot 1 was saved to in one session and slot 2 in the next, which began from the first record
    // again, so the newest record has zeros for slot 1. Both are left in the one record, once. Take
    // `join` out of the row, or the copy out of what it joins from, or the mark out of `unstack_saves`,
    // and a case below fails. So it does when the copy is looked through before the store, when a mark
    // is left for a record that could not be written, or when a stage's steps are the least ever
    // rather than the last (the review's F1 · F2, and docs/report/0783).
    #[test]
    fn two_slots_of_one_record_are_joined_once() {
        use alloc::{format, vec, vec::Vec};

        const STORE: &str = "PNJPUSHSAM";
        const APPS: [&str; 3] = ["probe", "probe/kept-before-delete", "probe/joined-once"];
        let saves = row("86132b2ed76f", "77645425e8f2925b3f547b2ebd375cf0");
        let stepped = |first: &str, second: &str, stages: &str, sound: u8| format!("{first}@{second}%{stages}#{sound}/1/1").into_bytes();
        let record = |first: &str, second: &str, sound: u8| stepped(first, second, "999/999/999/", sound);
        let (none, new, stage2, stage2b) = ("0/0/0/0/0/", "1/0/1/0/0/", "2/5/13/0/0/", "2/7/13/0/0/");
        let stack = [
            record(none, none, 1),
            record(new, none, 1),
            record(stage2, none, 1),
            record(none, new, 0),
            record(none, stage2b, 0),
        ];
        // The store, its copy and the mark before; then the three after.
        let joined_on = |disk: Option<Disk>, store: &[Vec<u8>], copy: &[Vec<u8>], mark: &[Vec<u8>]| -> [Vec<Vec<u8>>; 3] {
            fn of(records: &[Vec<u8>]) -> Vec<(&str, &[u8])> {
                records.iter().map(|record| (STORE, &record[..])).collect()
            }
            let (store, copy, mark) = (of(store), of(copy), of(mark));
            let held = unstacked_in(saves, &[(APPS[0], &store), (APPS[1], &copy), (APPS[2], &mark)], disk);
            APPS.map(|app_id| held(STORE, app_id))
        };
        let joined = |store: &[Vec<u8>], copy: &[Vec<u8>], mark: &[Vec<u8>]| joined_on(None, store, copy, mark);
        // What is no slot's — here the sound setting — is the newest record's.
        let both = record(stage2, stage2b, 0);

        // Never folded: the five records go to the copy, and the one left is marked.
        assert_eq!(joined(&stack, &[], &[]), [vec![both.clone()], stack.to_vec(), vec![both.clone()]]);
        // Folded by an engine from before this row joined — the newest record alone, and the copy.
        assert_eq!(joined(&stack[4..], &stack, &[]), [vec![both.clone()], stack.to_vec(), vec![both.clone()]]);
        // Booted again: nothing moves.
        let again = [vec![both.clone()], stack.to_vec(), vec![both.clone()]];
        assert_eq!(joined(&again[0], &again[1], &again[2]), again);

        // Folded, and then saved once more before the row joined. A new game over slot 2: that is slot
        // 2, slot 1 is back, and the record written over goes to the copy.
        let over = record(none, new, 1);
        let copy = stack.iter().chain([&over]).cloned().collect::<Vec<_>>();
        let back = record(stage2, new, 1);
        assert_eq!(joined(&[over], &stack, &[]), [vec![back.clone()], copy, vec![back]]);
        // A new game in slot 1, which that player saw empty: it stays, and the older save stays a copy.
        let begun = record(new, stage2b, 0);
        assert_eq!(
            joined(&[begun.clone()], &stack, &[]),
            [vec![begun.clone()], stack.to_vec(), vec![begun.clone()]]
        );

        // Joined once: a slot at zeros afterwards is the title's own, and is not filled again — not in
        // a store of one record, and not in one an engine from before the delete worked stacked anew.
        let emptied = record(none, "3/9/13/0/0/", 0);
        assert_eq!(
            joined(&[emptied.clone()], &stack, &[both.clone()]),
            [vec![emptied.clone()], stack.to_vec(), vec![both.clone()]]
        );
        let anew = [both.clone(), emptied.clone()];
        let copy = stack.iter().chain(&anew).cloned().collect::<Vec<_>>();
        assert_eq!(joined(&anew, &stack, &[both.clone()]), [vec![emptied], copy, vec![both.clone()]]);

        // A player who never saved twice has no copy: nothing is read, moved or marked.
        assert_eq!(joined(&[begun.clone()], &[], &[]), [vec![begun], vec![], vec![]]);

        // A host that takes no write to the title's store: the records are kept, the one to leave is not
        // written — and so no mark says it was (the review's F1: the next boot is to join).
        assert_eq!(
            joined_on(Some(Disk::NoStoreWritten), &stack, &[], &[]),
            [stack.to_vec(), stack.to_vec(), vec![]]
        );

        // The steps of a stage go as the slots do. Session 1 cleared stage 1 from the pick-a-stage screen
        // in 5 steps and then stage 2 in 30; session 2 began from the first record again and cleared
        // stage 2 in 40. Stage 1 is back. Stage 2 is the newest record's: more steps, and the last.
        let sessions = [
            stepped(none, none, "999/999/999/", 1),
            stepped(stage2, none, "5/999/999/", 1),
            stepped(stage2, none, "5/30/999/", 1),
            stepped(none, stage2b, "999/40/999/", 0),
        ];
        let last = stepped(stage2, stage2b, "5/40/999/", 0);
        assert_eq!(joined(&sessions, &[], &[]), [vec![last.clone()], sessions.to_vec(), vec![last.clone()]]);
        // Folded before the row joined, and stage 3 cleared since, in 9: that record is the one joined.
        let since = stepped(none, stage2b, "999/40/9/", 0);
        let copy = sessions.iter().chain([&since]).cloned().collect::<Vec<_>>();
        let last = stepped(stage2, stage2b, "5/40/9/", 0);
        assert_eq!(joined(&[since], &sessions, &[]), [vec![last.clone()], copy, vec![last]]);
        // Folded, and then stacked anew by an engine from before the delete worked: one session went on
        // in slot 1 and cleared stage 1 in 7, the next began from the folded record again and saved to
        // slot 2. What the store holds is newer than the copy (the review's F2) — slot 1 and stage 1 are
        // that session's, and only stage 2, which no record of the store has, is the copy's.
        let anew = [
            sessions[3].clone(),
            stepped("2/9/13/0/0/", stage2b, "7/999/999/", 0),
            stepped(none, "3/9/13/0/0/", "999/999/999/", 0),
        ];
        let copy = sessions.iter().chain(&anew[1..]).cloned().collect::<Vec<_>>();
        let last = stepped("2/9/13/0/0/", "3/9/13/0/0/", "7/40/999/", 0);
        assert_eq!(joined(&anew, &sessions, &[]), [vec![last.clone()], copy, vec![last]]);

        // The shape: a record that is not two slots of five numbers is joined with nothing, and gives nothing.
        let older = [&both[..], b"1/2/3/4/@1/2/3/4/5/%", b"1/2/3/4/5/6/@0/0/0/0/0/%", b"1/2/3/4/x/@1/2/3/4/5/%"];
        assert_eq!(super::both_slots(b"0/0/0/0/0/@0/0/0/0/0/%#", &older[1..]), b"0/0/0/0/0/@0/0/0/0/0/%#");
        assert_eq!(super::both_slots(b"0/0/0/0/0/@0/0/0/0/0/%#", &older), b"2/5/13/0/0/@2/7/13/0/0/%#");
        assert_eq!(super::both_slots(b"0/0/0/0/0@0/0/0/0/0/%#", &older), b"0/0/0/0/0@0/0/0/0/0/%#");
        assert_eq!(super::both_slots(b"0/0/0/0/0/@0/0/0/0/0/#", &older), b"0/0/0/0/0/@0/0/0/0/0/#");
        // Nor are the stages of one that is not a number a stage, each closed, and then the settings;
        // and an older record that is not that, or not as many stages, gives none.
        let stages = |stages: &str| format!("{none}@{none}%{stages}#1").into_bytes();
        let steps = |newest: &str, older: &str| super::both_slots(&stages(newest), &[&stages(older)]);
        assert_eq!(steps("999/999/", "5/6/"), stages("5/6/"));
        assert_eq!(steps("999/7/", "5/6/"), stages("5/7/"));
        for odd in ["999/999", "999/x/", "999//", "/", ""] {
            assert_eq!(steps(odd, "5/6/"), stages(odd));
            assert_eq!(steps("999/999/", odd), stages("999/999/"));
        }
        assert_eq!(steps("999/999/", "5/"), stages("999/999/"));
        assert_eq!(steps("999/999/", "5/6/7/"), stages("999/999/"));
        assert_eq!(
            super::both_slots(b"0/0/0/0/0/@0/0/0/0/0/%999/", &[b"0/0/0/0/0/@0/0/0/0/0/%5/#"]),
            b"0/0/0/0/0/@0/0/0/0/0/%999/"
        );
    }

    /// A host gone wrong: it takes no write to the copies `keep_records` makes, or none to the title's
    /// own stores — such a store opens as what it held, and no call changes it — or it writes over no
    /// record of a title's store and still drops them, or it lists the newest record of a title's store
    /// and does not read it. And one that is not wrong: its `open` makes no store, so a store that was
    /// not made first takes no record.
    struct FullDisk(TestPlatform, Disk);

    #[derive(Clone, Copy, PartialEq)]
    enum Disk {
        NoCopyWritten,
        NoStoreWritten,
        NoRecordSet,
        NewestUnread,
        OpenMakesNoStore,
    }

    mod full_disk {
        use alloc::{boxed::Box, vec::Vec};

        use wie_backend::{AudioSink, Database, DatabaseRepository, Filesystem, Font, Instant, Platform, RecordId, Screen};

        use super::{Disk, FullDisk};

        impl Platform for FullDisk {
            fn font(&self) -> &Font {
                self.0.font()
            }
            fn screen(&self) -> &dyn Screen {
                self.0.screen()
            }
            fn now(&self) -> Instant {
                self.0.now()
            }
            fn database_repository(&self) -> &dyn DatabaseRepository {
                self
            }
            fn filesystem(&self) -> &dyn Filesystem {
                self.0.filesystem()
            }
            fn audio_sink(&self) -> Box<dyn AudioSink> {
                self.0.audio_sink()
            }
            fn write_stdout(&self, _: &[u8]) {}
            fn write_stderr(&self, _: &[u8]) {}
            fn exit(&self) {}
            fn vibrate(&self, _: u64, _: u8) {}
        }

        #[async_trait::async_trait]
        impl DatabaseRepository for FullDisk {
            async fn create(&self, name: &str, app_id: &str) {
                self.0.database_repository().create(name, app_id).await
            }
            async fn open(&self, name: &str, app_id: &str) -> Box<dyn Database> {
                let made = self.0.database_repository().exists(name, app_id).await;
                let database = self.0.database_repository().open(name, app_id).await;
                let (copy, own) = (app_id.ends_with("/kept-before-delete"), !app_id.contains('/'));
                match self.1 {
                    Disk::OpenMakesNoStore if made => return database,
                    Disk::OpenMakesNoStore => {
                        self.0.database_repository().delete(name, app_id).await;
                        return Box::new(NoWrites(Vec::new()));
                    }
                    Disk::NoRecordSet if !copy => return Box::new(NoRecordSet(spin::Mutex::new(database))),
                    Disk::NoCopyWritten if !copy => return database,
                    Disk::NoCopyWritten => {}
                    _ if !own => return database,
                    _ => {}
                }
                let mut ids = database.get_record_ids().await;
                ids.sort_unstable();
                let mut records = Vec::new();
                for id in ids {
                    records.push((id, database.get(id).await));
                }
                if self.1 == Disk::NewestUnread
                    && let Some(newest) = records.last_mut()
                {
                    newest.1 = None;
                }
                Box::new(NoWrites(records))
            }
            async fn exists(&self, name: &str, app_id: &str) -> bool {
                self.0.database_repository().exists(name, app_id).await
            }
            async fn delete(&self, name: &str, app_id: &str) -> bool {
                self.0.database_repository().delete(name, app_id).await
            }
        }

        /// The store itself, but for `set`.
        struct NoRecordSet(spin::Mutex<Box<dyn Database>>);

        #[async_trait::async_trait]
        impl Database for NoRecordSet {
            async fn next_id(&self) -> RecordId {
                self.0.lock().next_id().await
            }
            async fn add(&mut self, data: &[u8]) -> RecordId {
                self.0.get_mut().add(data).await
            }
            async fn get(&self, id: RecordId) -> Option<Vec<u8>> {
                self.0.lock().get(id).await
            }
            async fn set(&mut self, _: RecordId, _: &[u8]) -> bool {
                false
            }
            async fn delete(&mut self, id: RecordId) -> bool {
                self.0.get_mut().delete(id).await
            }
            async fn get_record_ids(&self) -> Vec<RecordId> {
                self.0.lock().get_record_ids().await
            }
        }

        struct NoWrites(Vec<(RecordId, Option<Vec<u8>>)>);

        #[async_trait::async_trait]
        impl Database for NoWrites {
            async fn next_id(&self) -> RecordId {
                0
            }
            async fn add(&mut self, _: &[u8]) -> RecordId {
                0
            }
            async fn get(&self, id: RecordId) -> Option<Vec<u8>> {
                self.0.iter().find(|record| record.0 == id).and_then(|record| record.1.clone())
            }
            async fn set(&mut self, _: RecordId, _: &[u8]) -> bool {
                false
            }
            async fn delete(&mut self, _: RecordId) -> bool {
                false
            }
            async fn get_record_ids(&self) -> Vec<RecordId> {
                self.0.iter().map(|record| record.0).collect()
            }
        }
    }

    // The jar is looked for where `load` mounts it — the private directory is the root — and comes back
    // under its mounted name. Then the loader's side of the same rule: that name is mounted, and holds
    // the jar `archive_jar` hashes (with a jar at the root and its twin under `P/`, the one mounted last).
    #[test]
    fn the_jar_is_found_by_the_name_it_is_mounted_by() {
        use alloc::{borrow::ToOwned, collections::BTreeMap, string::ToString, vec::Vec};
        use wie_backend::Options;

        let entry = |names: &[&str]| {
            let files = names
                .iter()
                .map(|name| (name.to_string(), name.as_bytes().to_vec()))
                .collect::<BTreeMap<_, _>>();
            let (name, jar) = super::archive_jar_entry("A", &files);
            (name, jar.map(|jar| alloc::string::String::from_utf8(jar.clone()).unwrap()))
        };
        let found = |name: &str, from: &str| (name.to_owned(), Some(from.to_owned()));

        assert_eq!(entry(&["A.jar", "B.jar"]), found("A.jar", "A.jar"));
        assert_eq!(entry(&["B.jar"]), found("B.jar", "B.jar"));
        assert_eq!(entry(&["B.jar", "C.jar"]), ("A.jar".to_owned(), None));
        assert_eq!(entry(&[]), ("A.jar".to_owned(), None));
        // Under the private directory, with another jar beside it — the pick used to read root names only.
        assert_eq!(entry(&["P/A.jar", "P/B.jar"]), found("A.jar", "P/A.jar"));
        assert_eq!(entry(&["p/A.jar", "B.jar"]), found("A.jar", "p/A.jar"));
        // The only jar, under the private directory: named as mounted (it used to be started as `P/A.jar`, which nothing mounts).
        assert_eq!(entry(&["P/A.jar"]), found("A.jar", "P/A.jar"));
        assert_eq!(entry(&["p/B.jar"]), found("B.jar", "p/B.jar"));
        assert_eq!(entry(&["A.jar", "P/A.jar"]), found("A.jar", "P/A.jar"));
        // Any other directory is not mounted at the root.
        assert_eq!(entry(&["Q/A.jar", "B.jar"]), ("A.jar".to_owned(), None));

        for names in [
            &["P/A.jar", "P/B.jar"][..],
            &["p/A.jar", "B.jar"],
            &["P/A.jar"],
            &["p/B.jar"],
            &["A.jar", "P/A.jar"],
        ] {
            let mut files = names
                .iter()
                .map(|name| (name.to_string(), name.as_bytes().to_vec()))
                .collect::<BTreeMap<_, Vec<u8>>>();
            files.insert("__adf__".into(), b"AID:A\nPID:A\nMClass:A\n".to_vec());
            let (name, jar) = super::archive_jar_entry("A", &files);
            let jar = jar.cloned();
            assert_eq!(super::KtfEmulator::archive_jar(&files), jar.as_deref(), "{names:?}");
            let options = Options {
                enable_gdbserver: false,
                aot: None,
                profile: None,
            };
            let emulator = super::KtfEmulator::from_archive(Box::new(TestPlatform::new()), files, options).unwrap();
            assert_eq!(emulator.system.filesystem().virtual_file(&name), jar, "{names:?}");
        }
    }

    // `validate_archive` reads the jar `from_archive` runs: the only jar when `<AID>.jar` is absent,
    // and a jar shipped under the private directory. (An empty jar is "found, not a zip".)
    #[test]
    fn validate_archive_finds_the_jar_from_archive_runs() {
        use alloc::{collections::BTreeMap, string::ToString, vec::Vec};

        let validate = |names: &[&str]| {
            let mut files = names.iter().map(|name| (name.to_string(), Vec::new())).collect::<BTreeMap<_, _>>();
            files.insert("__adf__".into(), b"AID:A\n".to_vec());
            super::KtfEmulator::validate_archive(&files).unwrap_err().to_string()
        };

        assert!(validate(&[]).contains("Missing A.jar"));
        assert!(validate(&["B.jar", "C.jar"]).contains("Missing A.jar"));
        for found in [&["A.jar"][..], &["B.jar"], &["P/A.jar"], &["p/A.jar"]] {
            assert!(!validate(found).contains("Missing"), "{found:?}");
        }
    }

    #[test]
    fn clet_mode_is_selected_from_adf_mclass() {
        assert!(super::is_clet_mode("Clet"));
        assert!(!super::is_clet_mode("MIDlet"));
        assert!(!super::is_clet_mode(""));
    }

    #[test]
    fn switches_jvm_thread_context_between_tasks() -> Result<()> {
        let mut core = ArmCore::new(wie_backend::Options {
            enable_gdbserver: false,
            aot: None,
            profile: None,
        })?;
        Allocator::init(&mut core)?;

        let mut system = System::new(Box::new(TestPlatform::new()), "", "", KtfTaskRunner { core: core.clone() });
        let contexts = Arc::new([AtomicU32::new(0), AtomicU32::new(0)]);
        let completed = Arc::new(AtomicUsize::new(0));

        for index in 0..2 {
            let core = core.clone();
            let contexts = contexts.clone();
            let completed = completed.clone();
            system.spawn(async move || {
                let before = KtfJvmSupport::current_thread_context(&core)?;
                YieldFuture::new().await;
                let after = KtfJvmSupport::current_thread_context(&core)?;
                if before != after {
                    return Err(WieError::FatalError("KTF JVM thread context changed while the task was suspended".into()));
                }

                contexts[index].store(before, Ordering::Relaxed);
                completed.fetch_add(1, Ordering::Relaxed);

                Ok(())
            });
        }

        while completed.load(Ordering::Relaxed) != 2 {
            system.tick()?;
        }

        let first = contexts[0].load(Ordering::Relaxed);
        let second = contexts[1].load(Ordering::Relaxed);
        assert_ne!(first, 0);
        assert_ne!(second, 0);
        assert_ne!(first, second);

        Ok(())
    }
}
