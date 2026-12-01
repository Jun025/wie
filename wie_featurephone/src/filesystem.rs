use alloc::sync::Arc;
use std::collections::BTreeMap;

use wie_backend::Filesystem;

use crate::store::Store;

/// Shared, app-isolated file store. Keyed by `(aid, normalized_path)`.
///
/// Lives entirely in browser memory for the session. The JS layer can snapshot
/// it to IndexedDB and restore it on the next visit (see `lib::export_fs` /
/// `lib::import_fs`); game files are never part of this store — only the saves
/// the guest app writes through the `Filesystem` API.
pub type FsStore = Arc<Store<BTreeMap<(String, String), Vec<u8>>>>;

pub struct WebFilesystem {
    store: FsStore,
}

impl WebFilesystem {
    pub fn new(store: FsStore) -> Self {
        Self { store }
    }

    /// Normalize a guest path the same way the CLI filesystem does: reject
    /// traversal / absolute components, drop `.` segments. Returns `None` when
    /// the aid or path is unsafe.
    fn key(&self, aid: &str, path: &str) -> Option<(String, String)> {
        let sanitized_aid: String = aid.chars().filter(|c| !matches!(c, '/' | '\\' | '\0')).collect();
        if sanitized_aid.is_empty() || sanitized_aid == "." || sanitized_aid == ".." {
            return None;
        }

        let mut normalized: Vec<&str> = Vec::new();
        for segment in path.split(['/', '\\']) {
            match segment {
                "" | "." => {}
                ".." => return None,
                seg => normalized.push(seg),
            }
        }
        if normalized.is_empty() {
            return None;
        }

        Some((sanitized_aid, normalized.join("/")))
    }
}

#[async_trait::async_trait]
impl Filesystem for WebFilesystem {
    async fn remove(&self, aid: &str, path: &str) -> bool {
        let Some(key) = self.key(aid, path) else {
            return false;
        };
        if !self.store.read().contains_key(&key) {
            return false;
        }
        self.store.write().remove(&key).is_some()
    }

    async fn usage(&self, aid: &str) -> u64 {
        let Some((owner, _)) = self.key(aid, "x") else {
            return 0;
        };
        self.store
            .read()
            .iter()
            .filter(|((file_owner, _), _)| *file_owner == owner)
            .map(|(_, data)| data.len() as u64)
            .sum()
    }

    async fn exists(&self, aid: &str, path: &str) -> bool {
        let Some(key) = self.key(aid, path) else {
            return false;
        };
        self.store.read().contains_key(&key)
    }

    async fn size(&self, aid: &str, path: &str) -> Option<usize> {
        let key = self.key(aid, path)?;
        self.store.read().get(&key).map(|d| d.len())
    }

    async fn read(&self, aid: &str, path: &str, offset: usize, count: usize, buf: &mut [u8]) -> Option<usize> {
        let key = self.key(aid, path)?;
        let store = self.store.read();
        let data = store.get(&key)?;

        if offset >= data.len() {
            return Some(0);
        }

        let to_read = core::cmp::min(count, data.len() - offset);
        buf[..to_read].copy_from_slice(&data[offset..offset + to_read]);
        Some(to_read)
    }

    async fn write(&self, aid: &str, path: &str, offset: usize, data: &[u8]) -> usize {
        let Some(key) = self.key(aid, path) else {
            tracing::warn!(aid, path, "write rejected: invalid path");
            return 0;
        };

        // The bytes already there (a title re-saving what it loaded) is not a write.
        let end = offset + data.len();
        if self.store.read().get(&key).is_some_and(|file| file.get(offset..end) == Some(data)) {
            return data.len();
        }

        let mut store = self.store.write();
        let file = store.entry(key).or_default();

        if end > file.len() {
            file.resize(end, 0);
        }
        file[offset..end].copy_from_slice(data);

        data.len()
    }

    async fn truncate(&self, aid: &str, path: &str, len: usize) {
        let Some(key) = self.key(aid, path) else {
            return;
        };

        if self.store.read().get(&key).is_some_and(|file| file.len() == len) {
            return;
        }

        let mut store = self.store.write();
        let file = store.entry(key).or_default();
        file.resize(len, 0);
    }
}
