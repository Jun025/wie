#![no_std]
extern crate alloc;

mod audio_sink;
pub mod canvas;
mod database;
mod executor;
pub mod fake_server;
mod frame_pacer;
pub mod owner_files;
mod pacing;
mod platform;
mod screen;
mod speed_clock;
pub mod stacked_saves;
mod storage_request;
mod system;
mod task;
mod task_runner;
pub mod text_layout;
#[cfg(test)]
mod tick_occupancy;
mod time;
mod zip_index;

pub use self::{
    audio_sink::{AudioCommand, AudioEventData, AudioHandle, AudioSequence, AudioSink, TimedAudioEvent},
    canvas::Font,
    database::{Database, DatabaseRepository, RecordId, joined_once, keep_joined, keep_records, keep_records_once, kept_records, store_records},
    executor::{AsyncCallable, AsyncCallableResult, TICK_BUDGET_MS},
    frame_pacer::FramePacer,
    pacing::Pacing,
    platform::{Filesystem, Platform},
    screen::Screen,
    speed_clock::{AchievedSpeed, MAX_SPEED, MIN_SPEED, SpeedClock, timer_fires_per_tick},
    storage_request::StorageRequest,
    system::{Event, FilesystemOverlay, KeyCode, System, normalize_guest_path, parse_tone_sequence, tone},
    task::YieldFuture,
    task_runner::{DefaultTaskRunner, TaskRunner},
    time::Instant,
    zip_index::{ZipDirectory, ZipIndex},
};

use alloc::{
    boxed::Box,
    collections::BTreeMap,
    format,
    string::{String, ToString},
    vec::Vec,
};

use wie_core_arm_aot::CompiledExecutor;
use wie_util::{Result, WieError};

/// What the handset answers when a title asks its model name (`PHONEMODEL`), on both WIPI surfaces:
/// C's `MC_knlGetSystemProperty` and Java's `HandsetProperty.getSystemProperty`. One constant so the
/// two cannot part again — Java answered `""` until a KTF title took the first four characters of it
/// in a key handler and froze on `StringIndexOutOfBoundsException` (1379b56de66e, 2027-01-01).
pub const PHONE_MODEL: &str = "Emulator";

pub trait Emulator {
    fn handle_event(&mut self, event: Event);

    /// One host frame's worth of emulation at the default budget (`TICK_BUDGET_MS`). Hosts that
    /// know their frame interval call `tick_for` instead.
    fn tick(&mut self) -> Result<()> {
        self.tick_for(TICK_BUDGET_MS)
    }

    /// Run the emulator for at most `budget_ms` of wall-clock time (plus one poll's overrun).
    fn tick_for(&mut self, budget_ms: u64) -> Result<()>;

    /// The engine's pacing counters since the last call (`Pacing`).
    fn take_pacing(&mut self) -> Pacing;

    /// upstream: the AOT translator is still compiling the guest image (`Options::aot`).
    fn is_preparing(&self) -> bool;
}

pub struct ProfileSample {
    /// Leaf-first call stack: [pc, lr, lr_prev, ...].
    pub stack: Vec<u32>,
    pub count: u64,
}

/// Called periodically during execution with a batch of samples that the
/// profiler accumulated since the previous flush. The callback also fires once
/// more when the runtime shuts down to drain anything still in the buffer.
pub type ProfileCallback = Box<dyn FnMut(Vec<ProfileSample>) + Send + Sync>;

pub struct Options {
    pub enable_gdbserver: bool,
    pub aot: Option<Box<dyn CompiledExecutor>>,
    pub profile: Option<ProfileCallback>,
}

pub fn extract_zip(zip: &[u8]) -> Result<BTreeMap<String, Vec<u8>>> {
    read_zip(zip, true)
}

/// The names `extract_zip` would return, in its order, without inflating a single entry.
pub fn zip_names(zip: &[u8]) -> Result<Vec<String>> {
    Ok(read_zip(zip, false)?.into_keys().collect())
}

// One walk for both, so the names are re-rooted the same way whether or not the data is read.
fn read_zip(zip: &[u8], with_data: bool) -> Result<BTreeMap<String, Vec<u8>>> {
    extern crate std; // XXX

    use std::io::{Cursor, Read};
    use zip::ZipArchive;

    let mut archive = ZipArchive::new(Cursor::new(zip)).map_err(|x| WieError::FatalError(format!("Invalid zip archive: {x}")))?;

    let files: BTreeMap<String, Vec<u8>> = (0..archive.len())
        .filter_map(|x| {
            let mut file = match archive.by_index(x) {
                Ok(file) => file,
                Err(err) => return Some(Err(WieError::FatalError(format!("Failed to read zip entry {x}: {err}")))),
            };
            if !file.is_file() {
                return None;
            }

            let name = match file.name() {
                Ok(name) => name.into_owned(),
                Err(err) => return Some(Err(WieError::FatalError(format!("Failed to read zip entry name {x}: {err}")))),
            };

            let mut data = Vec::new();
            if with_data && let Err(err) = file.read_to_end(&mut data) {
                return Some(Err(WieError::FatalError(format!("Failed to read zip entry {name}: {err}"))));
            }

            Some(Ok((name, data)))
        })
        .collect::<Result<_>>()?;

    Ok(strip_common_wrapper_dir(reroot_at_marker(files)))
}

/// The jar of a zip that is only a jar zipped up — how a download hands over a `.jar` with its `.jad` —
/// as `(its file name, its bytes)`. Exactly one entry named `*.jar`, in any case and at any depth; what
/// macOS's archiver puts beside each file (`__MACOSX/…`, `._name`) is not counted. `None` with no jar, and
/// with two or more: nothing in the archive says which one is the game.
/// A path is cut at `/` and at `\` alike — some archivers write the latter — so `d\g.jar` is named `g.jar`
/// on every host, and `d\._g.jar` · `__MACOSX\g.jar` are the forks their `/` spellings are.
///
/// The one place the rule is written. Every host asks it only after the three carrier packages
/// (`loadable_archive`) said no, and then loads that jar as it loads one handed over on its own.
pub fn wrapped_jar(files: &BTreeMap<String, Vec<u8>>) -> Option<(&str, &[u8])> {
    let mut jars = files.iter().filter_map(|(path, data)| {
        let name = path.rsplit(['/', '\\']).next().unwrap_or(path);
        let is_jar = name.len() > 4 && name.as_bytes()[name.len() - 4..].eq_ignore_ascii_case(b".jar");
        let is_fork = name.starts_with("._") || path.split(['/', '\\']).any(|part| part == "__MACOSX");
        (is_jar && !is_fork).then_some((name, data.as_slice()))
    });
    let jar = jars.next()?;
    jars.next().is_none().then_some(jar)
}

/// One entry of a zip archive by its exact name. Unlike `extract_zip` it does not re-root: a
/// guest naming an entry inside a jar it ships (SKT `XFile(jarfile, name)`) means that path.
pub fn zip_entry(zip: &[u8], name: &str) -> Option<Vec<u8>> {
    extern crate std; // XXX

    use std::io::{Cursor, Read};
    use zip::ZipArchive;

    let mut archive = ZipArchive::new(Cursor::new(zip)).ok()?;
    let mut file = archive.by_name(name).ok()?;
    let mut data = Vec::new();
    file.read_to_end(&mut data).ok()?;

    Some(data)
}

/// A game archive's marker (`__adf__`, `app_info`, `*.msd`) sits at the root. When none does but
/// exactly one directory holds one, that directory IS the game: re-root there and drop what lies
/// outside it. Measured 2026-09-27: 3 KTF titles nest the game two or three levels deep, two of
/// them next to a stray screenshot at the root, which the single-wrapper strip below cannot reach.
fn reroot_at_marker<T>(files: BTreeMap<String, T>) -> BTreeMap<String, T> {
    let is_marker = |path: &str| {
        let name = path.rsplit('/').next().unwrap_or(path);
        name == "__adf__" || name == "app_info" || name.ends_with(".msd")
    };
    if files.keys().any(|k| !k.contains('/') && is_marker(k)) {
        return files;
    }

    let mut dirs = files.keys().filter(|k| is_marker(k)).map(|k| &k[..=k.rfind('/').unwrap()]);
    let Some(dir) = dirs.next().map(str::to_string) else {
        return files;
    };
    if dirs.any(|d| d != dir) {
        return files;
    }

    files
        .into_iter()
        .filter_map(|(path, data)| path.strip_prefix(&dir).map(|p| (p.to_string(), data)))
        .collect()
}

/// Some archives wrap every game file inside a single top-level directory (e.g.
/// `<game-name>/__adf__`, `<game-name>/foo.jar`). The platform detectors and
/// loaders look for markers (`__adf__`, `app_info`, `.msd`) and jar entries at
/// the archive root, so a uniform wrapper directory makes an otherwise valid
/// game look unrecognized. If — and only if — every entry shares the same first
/// path component, strip it so the contents sit at the root. A multi-root
/// archive (no shared prefix) is returned unchanged.
fn strip_common_wrapper_dir<T>(files: BTreeMap<String, T>) -> BTreeMap<String, T> {
    if files.is_empty() {
        return files;
    }

    let first_component = |path: &str| -> Option<String> {
        let idx = path.find('/')?;
        Some(path[..idx].to_string())
    };

    let prefix = match files.keys().next().and_then(|k| first_component(k)) {
        Some(p) => p,
        None => return files, // first entry is at the root already
    };
    if !files.keys().all(|k| first_component(k).as_deref() == Some(prefix.as_str())) {
        return files;
    }

    files
        .into_iter()
        .map(|(path, data)| (path[prefix.len() + 1..].to_string(), data))
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn map(entries: &[&str]) -> BTreeMap<String, Vec<u8>> {
        entries.iter().map(|p| ((*p).to_string(), Vec::new())).collect()
    }

    #[test]
    fn reroots_at_the_one_nested_marker_dir() {
        let out = reroot_at_marker(map(&["W/apps/x/__adf__", "W/apps/x/x.jar", "shot.png"]));
        assert_eq!(out.keys().collect::<Vec<_>>(), ["__adf__", "x.jar"]);
        // Root marker, or two candidate games: unchanged.
        assert!(reroot_at_marker(map(&["__adf__", "d/app_info"])).contains_key("d/app_info"));
        assert!(reroot_at_marker(map(&["a/__adf__", "b/__adf__"])).contains_key("a/__adf__"));
    }

    #[test]
    fn extract_zip_reroots_a_nested_game() {
        extern crate std;
        use std::io::{Cursor, Write};

        let mut zip = zip::ZipWriter::new(Cursor::new(Vec::new()));
        let stored = zip::write::SimpleFileOptions::default().compression_method(zip::CompressionMethod::Stored);
        for name in ["shot.png", "g/g-wipi1.2/__adf__", "g/g-wipi1.2/g.jar"] {
            zip.start_file(name, stored).unwrap();
            zip.write_all(b"x").unwrap();
        }
        let zip = zip.finish().unwrap().into_inner();
        let files = extract_zip(&zip).unwrap();
        assert!(files.contains_key("__adf__") && files.contains_key("g.jar"));
        // The same names in the same order, with no entry read.
        assert_eq!(zip_names(&zip).unwrap(), files.into_keys().collect::<Vec<_>>());
    }

    #[test]
    fn wrapped_jar_is_the_only_jar_wherever_it_sits() {
        let name = |entries: &[&str]| wrapped_jar(&map(entries)).map(|(name, _)| name.to_string());
        for (entries, jar) in [
            (&["g.jar"][..], Some("g.jar")),
            (&["a/b/g.jar"], Some("g.jar")),
            (&["G.JAR"], Some("G.JAR")),
            (&["g.jad", "g.jar", "save.db", "list.idx"], Some("g.jar")),
            // What macOS's archiver adds: a folder of forks, or a fork beside the file.
            (&["__MACOSX/._g.jar", "g.jar"], Some("g.jar")),
            (&["w/__MACOSX/x.jar", "w/._g.jar", "w/g.jar"], Some("g.jar")),
            // `\` separates as `/` does: the name is the last part, and a fork is a fork in either spelling.
            (&[r"d\g.jar"], Some("g.jar")),
            (&[r"a/b\G.JAR", r"a/b\g.jad"], Some("G.JAR")),
            (&[r"d\._g.jar"], None),
            (&[r"__MACOSX\g.jar"], None),
            (&[r"w\__MACOSX\._g.jar", r"w\._g.jar", r"w\g.jar"], Some("g.jar")),
            // Two jars: nothing says which. None: nothing to load. A name that only ends like one.
            (&["a.jar", "b.jar"], None),
            (&["a.jar", "d/a.jar"], None),
            (&["g.jad", "readme.txt"], None),
            (&[".jar", "jar", "g.jar.bak"], None),
            (&["__MACOSX/._g.jar"], None),
        ] {
            assert_eq!(name(entries).as_deref(), jar, "{entries:?}");
        }
    }

    #[test]
    fn strips_single_wrapper_dir() {
        let out = strip_common_wrapper_dir(map(&["game/__adf__", "game/foo.jar", "game/P/data"]));
        assert!(out.contains_key("__adf__"));
        assert!(out.contains_key("foo.jar"));
        assert!(out.contains_key("P/data"));
    }

    #[test]
    fn leaves_root_level_files_untouched() {
        let out = strip_common_wrapper_dir(map(&["__adf__", "foo.jar"]));
        assert!(out.contains_key("__adf__"));
        assert!(out.contains_key("foo.jar"));
    }

    #[test]
    fn keeps_multi_root_archive() {
        // No shared first component: must not strip anything.
        let out = strip_common_wrapper_dir(map(&["a/__adf__", "b/foo.jar"]));
        assert!(out.contains_key("a/__adf__"));
        assert!(out.contains_key("b/foo.jar"));
    }

    #[test]
    fn keeps_mixed_root_and_dir() {
        // A root-level marker alongside a directory must not be stripped.
        let out = strip_common_wrapper_dir(map(&["__adf__", "P/data"]));
        assert!(out.contains_key("__adf__"));
        assert!(out.contains_key("P/data"));
    }
}
