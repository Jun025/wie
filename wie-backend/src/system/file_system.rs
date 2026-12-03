use alloc::{borrow::ToOwned, boxed::Box, string::String, sync::Arc, vec::Vec};
use core::cmp::min;

use hashbrown::HashMap;
use spin::Mutex;

use crate::platform::Platform;

/// Normalize a guest-supplied path so both overlay layers see the same key.
///
/// - Leading `/` are stripped (archive paths often carry them).
/// - `.` segments are dropped.
/// - `..` segments, trailing `/`, backslashes, and empty results all
///   return `None`.
pub fn normalize_guest_path(path: &str) -> Option<String> {
    if path.contains('\\') {
        return None;
    }

    let trimmed = path.trim_start_matches('/');
    if trimmed.is_empty() || trimmed.ends_with('/') {
        return None;
    }

    let mut out = String::new();
    for seg in trimmed.split('/') {
        match seg {
            "" => continue,
            "." => continue,
            ".." => return None,
            normal => {
                if !out.is_empty() {
                    out.push('/');
                }
                out.push_str(normal);
            }
        }
    }

    if out.is_empty() { None } else { Some(out) }
}

/// Unified filesystem view exposed by `System::filesystem()`.
///
/// Wraps the persistent `Platform::filesystem()` backend and an in-memory
/// virtual layer holding archive resources. Writes always hit the platform
/// backend; reads prefer the platform backend and fall back to the virtual
/// layer. Paths are normalized internally so callers pass raw guest paths.
#[derive(Clone)]
pub struct FilesystemOverlay {
    platform: Arc<Box<dyn Platform>>,
    virtual_files: Arc<Mutex<HashMap<String, Vec<u8>>>>,
    pid: Arc<str>,
}

impl FilesystemOverlay {
    pub fn new(platform: Arc<Box<dyn Platform>>, pid: &str) -> Self {
        Self {
            platform,
            virtual_files: Arc::new(Mutex::new(HashMap::new())),
            pid: Arc::from(pid),
        }
    }

    pub fn add_virtual(&self, path: &str, data: Vec<u8>) {
        let key = normalize_guest_path(path).unwrap_or_else(|| path.trim_start_matches('/').to_owned());
        self.virtual_files.lock().insert(key, data);
    }

    /// The archive-shipped bytes for `path`, ignoring anything the guest wrote since.
    ///
    /// For callers that need "what the package carries" rather than "what the file
    /// holds now" — KTF's database API treats a packaged `P/` file as a seeded DB.
    pub fn virtual_file(&self, path: &str) -> Option<Vec<u8>> {
        let normalized = normalize_guest_path(path)?;
        self.virtual_files.lock().get(&normalized).cloned()
    }

    /// `read` over the bytes `path` shipped with, while they are what `read` gives too: `None` when
    /// nothing shipped under that name or a file stored since has it (`read` returns that one).
    pub async fn shipped<T>(&self, path: &str, read: impl FnOnce(&[u8]) -> T) -> Option<T> {
        let normalized = normalize_guest_path(path)?;
        if self.platform.filesystem().exists(&self.pid, &normalized).await {
            return None;
        }

        self.virtual_files.lock().get(&normalized).map(|data| read(data))
    }

    pub fn is_valid_path(&self, path: &str) -> bool {
        normalize_guest_path(path).is_some()
    }

    async fn materialize_virtual(&self, normalized: &str) -> bool {
        let filesystem = self.platform.filesystem();
        if filesystem.exists(&self.pid, normalized).await {
            return true;
        }

        let virtual_data = self.virtual_files.lock().get(normalized).cloned();
        let Some(virtual_data) = virtual_data else {
            return true;
        };

        let written = filesystem.write(&self.pid, normalized, 0, &virtual_data).await;
        if written != virtual_data.len() {
            tracing::warn!(
                path = normalized,
                expected = virtual_data.len(),
                written,
                "failed to materialize virtual file"
            );
            return false;
        }

        true
    }

    pub async fn exists(&self, path: &str) -> bool {
        let Some(normalized) = normalize_guest_path(path) else {
            return false;
        };

        if self.platform.filesystem().exists(&self.pid, &normalized).await {
            return true;
        }
        self.virtual_files.lock().contains_key(&normalized)
    }

    pub async fn remove(&self, path: &str) -> bool {
        let Some(normalized) = normalize_guest_path(path) else {
            return false;
        };
        self.platform.filesystem().remove(&self.pid, &normalized).await
    }

    pub async fn usage(&self) -> u64 {
        self.platform.filesystem().usage(&self.pid).await
    }

    pub async fn size(&self, path: &str) -> Option<usize> {
        let normalized = normalize_guest_path(path)?;

        if let Some(size) = self.platform.filesystem().size(&self.pid, &normalized).await {
            return Some(size);
        }
        self.virtual_files.lock().get(&normalized).map(|d| d.len())
    }

    pub async fn read(&self, path: &str, offset: usize, count: usize, buf: &mut [u8]) -> Option<usize> {
        let normalized = normalize_guest_path(path)?;

        let plat_fs = self.platform.filesystem();
        if plat_fs.exists(&self.pid, &normalized).await {
            return plat_fs.read(&self.pid, &normalized, offset, count, buf).await;
        }

        let files = self.virtual_files.lock();
        let data = files.get(&normalized)?;
        if offset >= data.len() {
            return Some(0);
        }
        let n = min(count, data.len() - offset);
        buf[..n].copy_from_slice(&data[offset..offset + n]);
        Some(n)
    }

    pub async fn write(&self, path: &str, offset: usize, data: &[u8]) -> usize {
        let Some(normalized) = normalize_guest_path(path) else {
            return 0;
        };
        if !self.materialize_virtual(&normalized).await {
            return 0;
        }
        self.platform.filesystem().write(&self.pid, &normalized, offset, data).await
    }

    pub async fn truncate(&self, path: &str, len: usize) -> bool {
        let Some(normalized) = normalize_guest_path(path) else {
            return false;
        };
        if !self.materialize_virtual(&normalized).await {
            return false;
        }
        let filesystem = self.platform.filesystem();
        filesystem.truncate(&self.pid, &normalized, len).await;
        filesystem.size(&self.pid, &normalized).await == Some(len)
    }
}

#[cfg(test)]
mod tests {
    use alloc::{
        boxed::Box,
        string::{String, ToString},
        sync::Arc,
        vec,
        vec::Vec,
    };

    use hashbrown::HashMap;
    use spin::Mutex;

    use crate::{
        audio_sink::AudioSink,
        canvas::Font,
        database::DatabaseRepository,
        platform::{Filesystem, Platform},
        screen::Screen,
        time::Instant,
    };

    use super::FilesystemOverlay;

    #[derive(Default)]
    struct StubFilesystem {
        files: Mutex<HashMap<(String, String), Vec<u8>>>,
        write_limit: Option<usize>,
        fail_truncate: bool,
    }
    #[async_trait::async_trait]
    impl Filesystem for StubFilesystem {
        async fn remove(&self, pid: &str, path: &str) -> bool {
            self.files.lock().remove(&(pid.to_string(), path.to_string())).is_some()
        }

        async fn usage(&self, pid: &str) -> u64 {
            self.files
                .lock()
                .iter()
                .filter(|((owner, _), _)| owner == pid)
                .map(|(_, data)| data.len() as u64)
                .sum()
        }

        async fn exists(&self, pid: &str, path: &str) -> bool {
            self.files.lock().contains_key(&(pid.to_string(), path.to_string()))
        }

        async fn size(&self, pid: &str, path: &str) -> Option<usize> {
            self.files.lock().get(&(pid.to_string(), path.to_string())).map(|v| v.len())
        }

        async fn read(&self, pid: &str, path: &str, offset: usize, count: usize, buf: &mut [u8]) -> Option<usize> {
            let files = self.files.lock();
            let data = files.get(&(pid.to_string(), path.to_string()))?;
            if offset >= data.len() {
                return Some(0);
            }
            let n = core::cmp::min(count, data.len() - offset);
            buf[..n].copy_from_slice(&data[offset..offset + n]);
            Some(n)
        }

        async fn write(&self, pid: &str, path: &str, offset: usize, data: &[u8]) -> usize {
            let write_len = self.write_limit.unwrap_or(data.len()).min(data.len());
            let mut files = self.files.lock();
            let file = files.entry((pid.to_string(), path.to_string())).or_default();
            if file.len() < offset + write_len {
                file.resize(offset + write_len, 0);
            }
            file[offset..offset + write_len].copy_from_slice(&data[..write_len]);
            write_len
        }

        async fn truncate(&self, pid: &str, path: &str, len: usize) {
            if self.fail_truncate {
                return;
            }
            let mut files = self.files.lock();
            let file = files.entry((pid.to_string(), path.to_string())).or_default();
            file.resize(len, 0);
        }
    }

    struct StubPlatform {
        fs: StubFilesystem,
    }
    impl Platform for StubPlatform {
        fn font(&self) -> &Font {
            unimplemented!()
        }

        fn screen(&self) -> &dyn Screen {
            unimplemented!()
        }

        fn now(&self) -> Instant {
            Instant::from_epoch_millis(0)
        }

        fn database_repository(&self) -> &dyn DatabaseRepository {
            unimplemented!()
        }

        fn filesystem(&self) -> &dyn Filesystem {
            &self.fs
        }

        fn audio_sink(&self) -> Box<dyn AudioSink> {
            unimplemented!()
        }

        fn write_stdout(&self, _buf: &[u8]) {}

        fn write_stderr(&self, _buf: &[u8]) {}

        fn exit(&self) {}

        fn vibrate(&self, _duration_ms: u64, _intensity: u8) {}
    }

    fn setup() -> FilesystemOverlay {
        setup_with_filesystem(StubFilesystem::default())
    }

    fn setup_with_filesystem(fs: StubFilesystem) -> FilesystemOverlay {
        let platform: Arc<Box<dyn Platform>> = Arc::new(Box::new(StubPlatform { fs }));
        FilesystemOverlay::new(platform, "test-pid")
    }

    #[futures_test::test]
    async fn missing_file_has_no_data_or_size() {
        let fs = setup();
        let mut buf = [0u8; 4];
        assert_eq!(fs.read("nope", 0, 4, &mut buf).await, None);
        assert_eq!(fs.size("nope").await, None);
    }

    /// The exact call pair the LGT resource fallback makes when the class loader
    /// misses: `size(name)` to learn the length, then `read(name, 0, size, buf)`.
    /// Measured 2026-09-07, that fallback (`wie_lgt/.../wipi_c/context.rs`) is
    /// reached by nothing — a planted `unreachable!()` at both of its sites left
    /// `cargo test --all` at 167 passed. This pins what it would get if it ran.
    #[futures_test::test]
    async fn fallback_size_then_read_pair_round_trips() {
        const PAYLOAD: &[u8] = b"WIE-RES-1";

        let fs = setup();
        fs.add_virtual("res.bin", PAYLOAD.to_vec());

        let size = fs.size("res.bin").await.expect("fallback: size must resolve");
        assert_eq!(size, PAYLOAD.len());

        let mut buf = vec![0u8; size];
        assert_eq!(fs.read("res.bin", 0, size, &mut buf).await, Some(size));
        assert_eq!(buf, PAYLOAD);
    }

    /// `\\` is rejected outright rather than translated. This is the masking that
    /// makes `WebFilesystem::key` and `CliFilesystem::path_for` disagreeing harmless
    /// today: neither backend ever sees a backslash. `wie_cli`'s
    /// `differs_from_web_on_absolute_and_backslash` records what they would do.
    #[futures_test::test]
    async fn backslash_and_traversal_are_rejected_before_either_backend() {
        let fs = setup();
        fs.add_virtual("a/b", vec![1]);
        // `add_virtual` falls back to the raw path when normalization rejects it, so
        // this lands under the literal key `a\b`. Without it the backslash half is
        // vacuous: dropping the guard lets `a\b` through untranslated, it is absent
        // from the store either way, and the assertions below stay true for the wrong
        // reason — "rejected" and "passed through but happened to be missing" look
        // identical. With the key present, only the guard keeps them apart.
        fs.add_virtual("a\\b", vec![2]);

        assert!(!fs.exists("a\\b").await);
        assert_eq!(fs.size("a\\b").await, None);
        assert!(!fs.exists("../a/b").await);
        assert_eq!(fs.size("a/../a/b").await, None);
        // …while the normalized form still resolves, so the rejection is the path
        // shape and not the entry being absent.
        assert!(fs.exists("a/b").await);
    }

    #[futures_test::test]
    async fn platform_write_shadows_virtual() {
        let fs = setup();
        fs.add_virtual("cfg.dat", vec![0xAA, 0xBB, 0xCC]);
        fs.write("cfg.dat", 0, &[1, 2, 3, 4]).await;

        let mut buf = [0u8; 4];
        assert_eq!(fs.read("cfg.dat", 0, 4, &mut buf).await, Some(4));
        assert_eq!(buf, [1, 2, 3, 4]);
    }

    #[futures_test::test]
    async fn first_persistent_write_materializes_virtual_prefix() {
        let fs = setup();
        fs.add_virtual("append.dat", vec![0xAA, 0xBB]);

        assert_eq!(fs.write("append.dat", 2, &[0xCC]).await, 1);

        let mut buf = [0u8; 3];
        assert_eq!(fs.read("append.dat", 0, 3, &mut buf).await, Some(3));
        assert_eq!(buf, [0xAA, 0xBB, 0xCC]);
    }

    #[futures_test::test]
    async fn first_persistent_truncate_materializes_virtual_data() {
        let fs = setup();
        fs.add_virtual("truncate.dat", vec![1, 2, 3, 4]);

        assert!(fs.truncate("truncate.dat", 2).await);

        let mut buf = [0u8; 2];
        assert_eq!(fs.read("truncate.dat", 0, 2, &mut buf).await, Some(2));
        assert_eq!(buf, [1, 2]);
    }

    #[futures_test::test]
    async fn persistent_backend_exposes_short_writes_and_failed_truncation() {
        let short_write_fs = setup_with_filesystem(StubFilesystem {
            write_limit: Some(2),
            ..Default::default()
        });
        assert_eq!(short_write_fs.write("short.dat", 0, &[1, 2, 3, 4]).await, 2);

        let failed_truncate_fs = setup_with_filesystem(StubFilesystem {
            fail_truncate: true,
            ..Default::default()
        });
        assert_eq!(failed_truncate_fs.write("truncate.dat", 0, &[1, 2, 3, 4]).await, 4);
        assert!(!failed_truncate_fs.truncate("truncate.dat", 2).await);
        assert_eq!(failed_truncate_fs.size("truncate.dat").await, Some(4));
    }
}
