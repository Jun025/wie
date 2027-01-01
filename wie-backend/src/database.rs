use alloc::{borrow::ToOwned, boxed::Box, format, vec::Vec};
use core::{future::Future, pin::Pin};

use crate::System;

pub type RecordId = u32;

#[async_trait::async_trait]
pub trait Database: Send {
    async fn next_id(&self) -> RecordId;
    async fn add(&mut self, data: &[u8]) -> RecordId;
    async fn get(&self, id: RecordId) -> Option<Vec<u8>>;
    async fn set(&mut self, id: RecordId, data: &[u8]) -> bool;
    async fn delete(&mut self, id: RecordId) -> bool;

    async fn get_record_ids(&self) -> Vec<RecordId>;
}

#[async_trait::async_trait]
pub trait DatabaseRepository {
    /// Create an empty store if it does not already exist.
    async fn create(&self, name: &str, app_id: &str);
    /// Access records, creating the store if it is missing.
    /// fork: upstream (#1575) made this non-creating and added `create`. Our hosts and
    /// `test-utils` keep creating here: our `wie-wipi-c` database slots open a store to create it,
    /// and what a guest then sees from `exists` is what the support list was measured on.
    async fn open(&self, name: &str, app_id: &str) -> Box<dyn Database>;
    async fn exists(&self, name: &str, app_id: &str) -> bool;
    async fn delete(&self, name: &str, app_id: &str) -> bool;
    /// Returns the bytes occupied by all databases owned by `app_id`.
    /// fork: upstream dropped this (#1575); our `wie-wipi-c` database slots still report free space
    /// from it. Hosts that do not track it report 0 — everything free. Written out by hand: a
    /// default `async fn` here would need `Self: Sync` and could not be called on `dyn`.
    fn usage<'a, 'b, 'c>(&'a self, _app_id: &'b str) -> Pin<Box<dyn Future<Output = u64> + Send + 'c>>
    where
        'a: 'c,
        'b: 'c,
        Self: 'c,
    {
        Box::pin(async { 0 })
    }
}

/// What a title's app id gets for the records `keep_records_once` keeps: an app id no title has, so no
/// name a title opens reaches them, `usage` does not count them, and they ride the save blob as one
/// more store (docs/report/0778 §3).
const KEPT_BEFORE_DELETE: &str = "/kept-before-delete";

/// The records of a store, oldest first; none for a store that is not there, which is not made.
/// `None` when the host lists a record it then cannot read: what came back is not the store.
pub async fn store_records(system: &System, name: &str, app_id: &str) -> Option<Vec<Vec<u8>>> {
    // Reached anew at each use: a `&dyn DatabaseRepository` held over an await is not `Send`.
    if !system.platform().database_repository().exists(name, app_id).await {
        return Some(Vec::new());
    }
    let database = system.platform().database_repository().open(name, app_id).await;
    let mut ids = database.get_record_ids().await;
    ids.sort_unstable();
    let mut records = Vec::with_capacity(ids.len());
    for id in ids {
        records.push(database.get(id).await?);
    }
    Some(records)
}

/// Before the engine itself drops records of the title's store `name` — a delete of a store that grew
/// while the delete did nothing — they are copied, in order, to where the title does not reach. Once
/// per store: a copy already there is left as it is, so a title that rewrites a store of several
/// records keeps its first ones.
/// True when every record of the store now reads back from its copy; a copy this call made and could
/// not write whole is taken away again, for the next call to make.
/// ponytail: the copy is kept for good; give it an expiry if a save blob ever nears the host's size
/// cap because of it.
pub async fn keep_records_once(system: &System, name: &str) -> bool {
    keep(system, name, false).await
}

/// The same for a fold of such a store at boot, which runs only while the store holds more than one
/// record: a copy already there gets, after its own, the records it does not hold — what an engine
/// from before the delete worked added to a store this one had folded (docs/report/0780's review, F1).
/// A folded store is one record and a title's own save leaves it one, so no save adds to the copy.
/// One record more goes to it from a store that is joined (`joined_once`): the record the join writes over.
pub async fn keep_records(system: &System, name: &str) -> bool {
    keep(system, name, true).await
}

/// The records kept from the title's store `name`, oldest first; none when nothing was kept.
pub async fn kept_records(system: &System, name: &str) -> Option<Vec<Vec<u8>>> {
    store_records(system, name, &format!("{}{KEPT_BEFORE_DELETE}", system.pid())).await
}

/// One more app id of that kind, for the one boot that puts the record of the title's store `name`
/// together from several (`stacked_saves::unstack_saves`, a row that joins — docs/report/0782): the
/// record it left. There from then on — the mark that this was done, so it is done once, and what
/// was made of the player's records rather than written by the title.
const JOINED_ONCE: &str = "/joined-once";

pub async fn joined_once(system: &System, name: &str) -> bool {
    let joined = format!("{}{JOINED_ONCE}", system.pid());
    system.platform().database_repository().exists(name, &joined).await
}

pub async fn keep_joined(system: &System, name: &str, record: &[u8]) {
    let joined = format!("{}{JOINED_ONCE}", system.pid());
    // `create` first, as for a copy.
    system.platform().database_repository().create(name, &joined).await;
    system.platform().database_repository().open(name, &joined).await.add(record).await;
}

async fn keep(system: &System, name: &str, add_to_a_copy: bool) -> bool {
    let pid = system.pid().to_owned();
    let kept = format!("{pid}{KEPT_BEFORE_DELETE}");
    let Some(records) = store_records(system, name, &pid).await else {
        return false;
    };
    let made = !system.platform().database_repository().exists(name, &kept).await;
    let Some(had) = store_records(system, name, &kept).await else {
        return false;
    };
    if made || add_to_a_copy {
        // `create` first: upstream's `open` makes no store, and such a host takes no record for one
        // that is not there (`wie-app` — the review's F2).
        system.platform().database_repository().create(name, &kept).await;
        let mut copy = system.platform().database_repository().open(name, &kept).await;
        for record in records.iter().filter(|record| !had.contains(record)) {
            copy.add(record).await;
        }
    }
    let copy = store_records(system, name, &kept).await;
    let whole = copy.is_some_and(|copy| records.iter().all(|record| copy.contains(record)));
    if made && !whole {
        system.platform().database_repository().delete(name, &kept).await;
    }
    whole
}
