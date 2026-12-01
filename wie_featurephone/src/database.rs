use alloc::sync::Arc;
use std::collections::BTreeMap;

use wie_backend::{Database, DatabaseRepository, RecordId};

use crate::store::Store;

/// Shared record store, keyed by `(app_id, db_name)` → records.
///
/// Same lifecycle as the filesystem store: in-memory for the session, with the
/// JS layer responsible for IndexedDB persistence. Holds only guest-written
/// save records, never game files.
pub type DbStore = Arc<Store<BTreeMap<(String, String), BTreeMap<RecordId, Vec<u8>>>>>;

pub struct WebDatabaseRepository {
    store: DbStore,
}

impl WebDatabaseRepository {
    pub fn new(store: DbStore) -> Self {
        Self { store }
    }

    fn owner(app_id: &str) -> String {
        let sanitized_app_id: String = app_id.chars().filter(|c| !matches!(c, '/' | '\\' | '\0')).collect();
        if sanitized_app_id.is_empty() || sanitized_app_id == "." || sanitized_app_id == ".." {
            "_".to_owned()
        } else {
            sanitized_app_id
        }
    }

    fn key(name: &str, app_id: &str) -> (String, String) {
        (Self::owner(app_id), name.to_owned())
    }

    /// Creates the store when it is missing. Opening one that exists writes nothing.
    fn ensure(&self, key: &(String, String)) {
        if !self.store.read().contains_key(key) {
            self.store.write().entry(key.clone()).or_default();
        }
    }
}

#[async_trait::async_trait]
impl DatabaseRepository for WebDatabaseRepository {
    async fn create(&self, name: &str, app_id: &str) {
        self.ensure(&Self::key(name, app_id));
    }

    async fn open(&self, name: &str, app_id: &str) -> Box<dyn Database> {
        let key = Self::key(name, app_id);
        self.ensure(&key);
        Box::new(WebDatabase {
            store: self.store.clone(),
            key,
        })
    }

    async fn exists(&self, name: &str, app_id: &str) -> bool {
        self.store.read().contains_key(&Self::key(name, app_id))
    }

    async fn delete(&self, name: &str, app_id: &str) -> bool {
        let key = Self::key(name, app_id);
        if !self.store.read().contains_key(&key) {
            return false;
        }
        self.store.write().remove(&key).is_some()
    }

    /// Bytes held by every database this app owns. Goes through `owner()` for
    /// the same reason the key does: the caller hands us the raw aid, and the
    /// store is keyed by the sanitized one — comparing raw would report 0 for
    /// any app whose aid needed sanitizing, i.e. silently understate the quota.
    async fn usage(&self, app_id: &str) -> u64 {
        let owner = Self::owner(app_id);
        self.store
            .read()
            .iter()
            .filter(|((db_owner, _), _)| *db_owner == owner)
            .map(|(_, records)| records.values().map(|record| record.len() as u64).sum::<u64>())
            .sum()
    }
}

pub struct WebDatabase {
    store: DbStore,
    key: (String, String),
}

impl WebDatabase {
    fn find_empty_record_id(records: &BTreeMap<RecordId, Vec<u8>>) -> RecordId {
        // XXX midp requires the first record to be 1
        let mut id = 1;
        while records.contains_key(&id) {
            id += 1;
        }
        id
    }
}

#[async_trait::async_trait]
impl Database for WebDatabase {
    async fn next_id(&self) -> RecordId {
        let store = self.store.read();
        let records = store.get(&self.key).expect("database opened before use");
        Self::find_empty_record_id(records)
    }

    async fn add(&mut self, data: &[u8]) -> RecordId {
        let mut store = self.store.write();
        let records = store.entry(self.key.clone()).or_default();
        let id = Self::find_empty_record_id(records);
        records.insert(id, data.to_vec());
        id
    }

    async fn get(&self, id: RecordId) -> Option<Vec<u8>> {
        let store = self.store.read();
        store.get(&self.key)?.get(&id).cloned()
    }

    async fn set(&mut self, id: RecordId, data: &[u8]) -> bool {
        // The same bytes again (a title re-saving what it loaded) is not a write.
        if self
            .store
            .read()
            .get(&self.key)
            .and_then(|records| records.get(&id))
            .is_some_and(|old| old == data)
        {
            return true;
        }
        let mut store = self.store.write();
        let records = store.entry(self.key.clone()).or_default();
        records.insert(id, data.to_vec());
        true
    }

    async fn delete(&mut self, id: RecordId) -> bool {
        if !self.store.read().get(&self.key).is_some_and(|records| records.contains_key(&id)) {
            return false;
        }
        self.store.write().get_mut(&self.key).is_some_and(|records| records.remove(&id).is_some())
    }

    async fn get_record_ids(&self) -> Vec<RecordId> {
        let store = self.store.read();
        store.get(&self.key).map(|r| r.keys().copied().collect()).unwrap_or_default()
    }
}
