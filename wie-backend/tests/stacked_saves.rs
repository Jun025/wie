//! `wie_backend::stacked_saves`: what the fold of a title's stacked stores leaves, row by row, and
//! that `docs/contracts/runtime-adjustments.tsv` lists exactly the rows of the table. Here and not
//! beside the code: `TestPlatform` is `test-utils`', which is built on this crate as its users see it.
//! That each carrier's `from_archive` reaches the list is pinned in the carrier's own tests.

extern crate alloc;

use test_utils::{NowOrNever, TestPlatform};
use wie_backend::{
    System,
    owner_files::{WIRING_PROBE_JAR, jar_md5},
    stacked_saves::{STACKED_SAVES, StackedSaves, both_slots, four_fields, unstack_saves},
};

/// `docs/contracts/runtime-adjustments.tsv` lists exactly this table: a row added here without a
/// ledger row — or a ledger row left behind — fails (CLAUDE.md «게임 파일 무수정 원칙»).
#[test]
fn the_ledger_lists_exactly_this_table() {
    // The probe row is not a title.
    let stacked = STACKED_SAVES.iter().map(|x| x.0).filter(|key| *key != jar_md5(WIRING_PROBE_JAR));
    test_utils::assert_ledger_lists("stacked-saves", stacked.map(test_utils::hex));
}

// What the fold leaves alone, and what it does with a list of one record. Each case is the probe row
// (slots `probe0..2` · list `probe` · head 2) over the stores given, then those stores and their
// copies. Take the `keep_records` loop out of `unstack_saves`, or its newest-record check, or
// fold by deleting the store and adding the newest again, and a case below fails.
#[test]
fn a_fold_drops_no_record_it_has_not_kept() {
    use alloc::vec::Vec;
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
            unstack_saves(&mut inner, &STACKED_SAVES[0].2).await;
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
        unstack_saves(&mut inner, saves).await;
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
    assert_eq!(four_fields(b"a|b|c||d|e|f|g|", 1), Some(&b"d|e|f|g|"[..]));
    assert_eq!(four_fields(b"a|b|c||d|e|f|g|", 2), None);
    assert_eq!(four_fields(b"a|b|c||d|e|f", 1), None);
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
    assert_eq!(both_slots(b"0/0/0/0/0/@0/0/0/0/0/%#", &older[1..]), b"0/0/0/0/0/@0/0/0/0/0/%#");
    assert_eq!(both_slots(b"0/0/0/0/0/@0/0/0/0/0/%#", &older), b"2/5/13/0/0/@2/7/13/0/0/%#");
    assert_eq!(both_slots(b"0/0/0/0/0@0/0/0/0/0/%#", &older), b"0/0/0/0/0@0/0/0/0/0/%#");
    assert_eq!(both_slots(b"0/0/0/0/0/@0/0/0/0/0/#", &older), b"0/0/0/0/0/@0/0/0/0/0/#");
    // Nor are the stages of one that is not a number a stage, each closed, and then the settings;
    // and an older record that is not that, or not as many stages, gives none.
    let stages = |stages: &str| format!("{none}@{none}%{stages}#1").into_bytes();
    let steps = |newest: &str, older: &str| both_slots(&stages(newest), &[&stages(older)]);
    assert_eq!(steps("999/999/", "5/6/"), stages("5/6/"));
    assert_eq!(steps("999/7/", "5/6/"), stages("5/7/"));
    for odd in ["999/999", "999/x/", "999//", "/", ""] {
        assert_eq!(steps(odd, "5/6/"), stages(odd));
        assert_eq!(steps("999/999/", odd), stages("999/999/"));
    }
    assert_eq!(steps("999/999/", "5/"), stages("999/999/"));
    assert_eq!(steps("999/999/", "5/6/7/"), stages("999/999/"));
    assert_eq!(
        both_slots(b"0/0/0/0/0/@0/0/0/0/0/%999/", &[b"0/0/0/0/0/@0/0/0/0/0/%5/#"]),
        b"0/0/0/0/0/@0/0/0/0/0/%999/"
    );
}

// 14a62a8521a0, over stores shaped as measured (docs/report/0785 §1): the save is 63 integers and a name
// of twelve bytes — none in the record a new game writes first — and the settings are three values and
// seven marks, the first of them «a save is there». Every session began from the first settings record,
// where the marks are 0, so the newest has only its own session's: it gets the marks of the older ones,
// once, and keeps its values. Take `option` or `join` out of the row, give the save mark beside a save
// of no name, or look through the store alone and not its copy, and a case below fails.
#[test]
fn the_settings_left_hold_the_marks_of_every_session() {
    use alloc::{vec, vec::Vec};

    const APPS: [&str; 3] = ["probe", "probe/kept-before-delete", "probe/joined-once"];
    let saves = row("14a62a8521a0", "b812dda06a8aa6c379b936a2a322136f");
    let save = |name: &str| [&[7; 252][..], name.as_bytes(), &[0; 12][name.len()..]].concat();
    let settings = |sound: u8, marks: [u8; 7]| [sound, 1, 2].iter().chain(&marks).flat_map(|x| [*x, 0, 0, 0]).collect::<Vec<_>>();
    let (unsaved, saved) = ([0, 1, 0, 0, 0, 0, 0], [1, 1, 0, 0, 0, 0, 0]);
    // Two sessions of the engine whose delete did nothing, each a new game and two saves of it.
    let saves_of = |names: &[&str]| names.iter().flat_map(|name| [save(""), save(name), save(name)]).collect::<Vec<_>>();
    let stack = saves_of(&["A", "B"]);
    // The save store and the settings store, each with its copy before; then store, copy and mark after.
    type Left = [[Vec<Vec<u8>>; 3]; 2];
    let joined = |stores: [&[Vec<u8>]; 2], copies: [&[Vec<u8>]; 2], marks: [&[Vec<u8>]; 2]| -> Left {
        fn of<'a>(held: [&'a [Vec<u8>]; 2]) -> Vec<(&'a str, &'a [u8])> {
            let named = |name: &'static str, records: &'a [Vec<u8>]| records.iter().map(move |record| (name, &record[..]));
            named("audition", held[0]).chain(named("option", held[1])).collect()
        }
        let (stores, copies, marks) = (of(stores), of(copies), of(marks));
        let held = unstacked_in(saves, &[(APPS[0], &stores), (APPS[1], &copies), (APPS[2], &marks)], None);
        ["audition", "option"].map(|name| APPS.map(|app_id| held(name, app_id)))
    };
    let one = |record: &Vec<u8>| vec![record.clone()];
    let left = |save: &Vec<u8>, settings: &Vec<u8>, kept: [&[Vec<u8>]; 2]| -> Left {
        [[one(save), kept[0].to_vec(), one(save)], [one(settings), kept[1].to_vec(), one(settings)]]
    };
    let (first, marked) = (settings(2, unsaved), settings(2, saved));

    // Both sessions saved: the newest settings have the mark, and are left as they are.
    let twice = [first.clone(), marked.clone(), marked.clone()];
    assert_eq!(
        joined([&stack, &twice], [&[], &[]], [&[], &[]]),
        left(&stack[5], &marked, [&stack, &twice])
    );
    // A third session opened the settings screen and no more — here it turned the sound down: the
    // record it wrote began from the first one. The sound is its own, the mark is back.
    let (quiet, quiet_marked) = (settings(0, unsaved), settings(0, saved));
    let visited = [&twice[..], &one(&quiet)].concat();
    let back = left(&stack[5], &quiet_marked, [&stack, &visited]);
    assert_eq!(joined([&stack, &visited], [&[], &[]], [&[], &[]]), back);
    // The same visit under the engine whose delete works, before this row joined: the settings are one
    // record and the older ones a copy, and the save store is stacked still.
    assert_eq!(joined([&stack, &one(&quiet)], [&[], &twice], [&[], &[]]), back);
    // Booted again: nothing moves.
    assert_eq!(
        joined([&back[0][0], &back[1][0]], [&back[0][1], &back[1][1]], [&back[0][2], &back[1][2]]),
        back
    );
    // Joined once: settings the title writes without the mark afterwards are its own.
    let after = [
        [one(&stack[5]), stack.clone(), one(&stack[5])],
        [one(&quiet), visited.clone(), one(&quiet_marked)],
    ];
    assert_eq!(
        joined([&after[0][0], &after[1][0]], [&after[0][1], &after[1][1]], [&after[0][2], &after[1][2]]),
        after
    );

    // A save made since under the engine whose delete works is the one left, with its own settings.
    let (since, loud) = (save("C"), settings(4, saved));
    assert_eq!(
        joined([&one(&since), &one(&loud)], [&stack, &twice], [&[], &[]]),
        left(&since, &loud, [&stack, &twice])
    );

    // The newest save is the one a new game writes before the player is named: the mark is not given —
    // «continue» would open a character of no name — and the mark of a place shown is.
    let (seen, seen_since) = ([1, 1, 1, 0, 0, 0, 0], [0, 1, 0, 0, 1, 0, 1]);
    let unnamed = [&stack[..], &one(&save(""))].concat();
    let places = [first.clone(), settings(2, seen), settings(0, seen_since)];
    let no_mark = settings(0, [0, 1, 1, 0, 1, 0, 1]);
    assert_eq!(
        joined([&unnamed, &places], [&[], &[]], [&[], &[]]),
        left(&unnamed[6], &no_mark, [&unnamed, &places])
    );
    // Beside a save with a name the same settings get it.
    let every = settings(0, [1, 1, 1, 0, 1, 0, 1]);
    assert_eq!(
        joined([&stack, &places], [&[], &[]], [&[], &[]]),
        left(&stack[5], &every, [&stack, &places])
    );
    // A player who never saved: no record has the mark, and none is given.
    let (begun, looked) = (one(&save("")), [first.clone(), quiet.clone()]);
    assert_eq!(joined([&begun, &looked], [&[], &[]], [&[], &[]]), left(&begun[0], &quiet, [&[], &looked]));

    // Settings of another length are not ten integers, and a save of another length has no name to read.
    use wie_backend::stacked_saves::marks_of_every_session as marks;
    assert_eq!(marks(&quiet[..36], &[&marked[..]], &[Some(save("A"))]), &quiet[..36]);
    assert_eq!(marks(&quiet, &[&marked[..36]], &[Some(save("A"))]), quiet);
    assert_eq!(marks(&quiet, &[&marked[..]], &[Some(save("A")[1..].to_vec())]), quiet);
    assert_eq!(marks(&quiet, &[&marked[..]], &[None]), quiet);
    assert_eq!(marks(&quiet, &[&marked[..]], &[Some(save("A"))]), quiet_marked);
    // The save is the slot before the settings: no slot is before it, and it is left as it is.
    assert_eq!(marks(&save(""), &[&save("A")[..]], &[]), save(""));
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
