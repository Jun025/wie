//! The browser host's save stores, driven natively.
//!
//! `wie_featurephone` is an empty crate off wasm32 (AGENTS.md Constraint 7), so its own `cargo test`
//! sees nothing, and no committed fixture writes a save — until this file nothing in CI called these
//! methods. The three source files have no browser in them, so this test compiles them by path.
//!
//! What it holds: `Store::writes()` — the two halves of `WieEmulator::saves_generation()` — moves on
//! every call that changes a saved byte and on no other, and no method takes the lock twice (a hang
//! here; "cannot recursively acquire mutex" on wasm).
extern crate alloc;

#[path = "../src/database.rs"]
mod database;
#[path = "../src/filesystem.rs"]
mod filesystem;
#[path = "../src/store.rs"]
mod store;

use wie_backend::{DatabaseRepository, Filesystem};

/// `step(what, moved)`: the count moved since the last step exactly when `moved` says so.
fn stepper<T>(store: &store::Store<T>) -> impl FnMut(&str, bool) + '_ {
    let mut at = store.writes();
    move |what, moved| {
        let now = store.writes();
        assert_eq!(now != at, moved, "{what}: the count went {at} -> {now}");
        at = now;
    }
}

#[futures_test::test]
async fn the_record_store_counts_the_writes_that_change_a_byte_and_no_others() {
    let store = database::DbStore::default();
    let repo = database::WebDatabaseRepository::new(store.clone());
    let mut step = stepper(&store);

    repo.create("save", "app").await;
    step("create", true);
    repo.create("save", "app").await;
    step("create again", false);
    let mut db = repo.open("save", "app").await;
    step("open an existing store", false);

    let id = db.add(b"one").await;
    step("add", true);
    assert!(db.set(id, b"one").await);
    step("set the same bytes", false);
    assert!(db.set(id, b"two").await);
    step("set new bytes", true);

    assert_eq!((id, db.next_id().await), (1, 2));
    assert_eq!(db.get(id).await.as_deref(), Some(&b"two"[..]));
    assert_eq!(db.get_record_ids().await, [1]);
    assert!(repo.exists("save", "app").await);
    assert_eq!(repo.usage("app").await, 3);
    step("reads", false);

    assert!(!db.delete(9).await);
    step("delete a record that is not there", false);
    assert!(db.delete(id).await);
    step("delete a record", true);
    assert!(!repo.delete("nope", "app").await);
    step("delete a store that is not there", false);
    assert!(repo.delete("save", "app").await);
    step("delete a store", true);

    let mut fresh = repo.open("fresh", "app").await;
    step("open creates a missing store", true);
    assert!(fresh.set(7, b"x").await);
    step("set a record that was not there", true);
}

#[futures_test::test]
async fn the_file_store_counts_the_writes_that_change_a_byte_and_no_others() {
    let store = filesystem::FsStore::default();
    let fs = filesystem::WebFilesystem::new(store.clone());
    let mut step = stepper(&store);

    assert_eq!(fs.write("app", "a/b.sav", 0, b"abcd").await, 4);
    step("write a new file", true);
    assert_eq!(fs.write("app", "a/b.sav", 0, b"abcd").await, 4);
    assert_eq!(fs.write("app", "a/./b.sav", 2, b"cd").await, 2);
    assert_eq!(fs.write("app", "a/b.sav", 4, b"").await, 0);
    step("write the bytes already there", false);
    assert_eq!(fs.write("app", "a/b.sav", 2, b"xy").await, 2);
    step("write new bytes", true);
    assert_eq!(fs.write("app", "a/b.sav", 6, b"z").await, 1);
    step("write past the end", true);
    assert_eq!(fs.write("app", "../b.sav", 0, b"no").await, 0);
    step("a refused path", false);

    let mut buf = [0; 8];
    assert_eq!(fs.read("app", "a/b.sav", 0, 8, &mut buf).await, Some(7));
    assert_eq!(&buf[..7], b"abxy\0\0z");
    assert_eq!(fs.size("app", "a/b.sav").await, Some(7));
    assert!(fs.exists("app", "a/b.sav").await);
    assert_eq!(fs.usage("app").await, 7);
    step("reads", false);

    fs.truncate("app", "a/b.sav", 7).await;
    step("truncate to the same length", false);
    fs.truncate("app", "a/b.sav", 2).await;
    step("truncate", true);
    fs.truncate("app", "new.sav", 0).await;
    assert!(fs.exists("app", "new.sav").await);
    step("truncate creates a missing file", true);

    assert!(!fs.remove("app", "nope.sav").await);
    step("remove a file that is not there", false);
    assert!(fs.remove("app", "a/b.sav").await);
    step("remove", true);
}
