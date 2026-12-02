//! What it costs to tell which game a file is and to hand it to its loader, on packages of 1, 5 and
//! 16 MB (the vault's limit): bytes allocated, the most held at once, and CPU time. Printed as a
//! table by `cargo test --release -p wie_identify --test cost -- --nocapture` (a debug run, as in
//! `cargo test --all`, takes the 1 MB packages only: deflating the 16 MB filler unoptimized is
//! most of a minute). The allocation figures do not depend on the machine, so they are asserted:
//! a package is written into memory about once to identify it and once to load it.
//!
//! Before docs/report/0629 the same table read 4 to 6 times for an LGT archive and a bare jar —
//! the jar was inflated whole, two or three times, to ask whether one entry was in it — and a
//! loader held three times the package at its peak. Any of those passes coming back fails here.
//!
//! The packages are the committed fixtures with a filler entry added to the jar — where a real
//! package keeps its weight. `WIE_COST_FILES=<file>` adds real ones to the table (lines of
//! `label<TAB>path`; nothing is asserted about them, and nothing but the label is printed).

use std::{
    alloc::{GlobalAlloc, Layout, System},
    collections::BTreeMap,
    io::{Cursor, Read, Write},
    sync::atomic::{AtomicUsize, Ordering::Relaxed},
};

use test_utils::TestPlatform;
use wie_backend::{Emulator, Options, extract_zip};
use wie_j2me::J2MEEmulator;
use wie_ktf::KtfEmulator;
use wie_lgt::{LgtEmulator, detect_compile_model, detect_jar_compile_model};
use wie_skt::SktEmulator;
use zip::{CompressionMethod, ZipArchive, ZipWriter, write::SimpleFileOptions};

// Bytes held now, the most held since the last reset, and bytes asked for since then.
static HELD: AtomicUsize = AtomicUsize::new(0);
static PEAK: AtomicUsize = AtomicUsize::new(0);
static ASKED: AtomicUsize = AtomicUsize::new(0);

struct Counting;

fn took(bytes: usize) {
    ASKED.fetch_add(bytes, Relaxed);
    PEAK.fetch_max(HELD.fetch_add(bytes, Relaxed) + bytes, Relaxed);
}

unsafe impl GlobalAlloc for Counting {
    unsafe fn alloc(&self, layout: Layout) -> *mut u8 {
        took(layout.size());
        unsafe { System.alloc(layout) }
    }

    unsafe fn dealloc(&self, ptr: *mut u8, layout: Layout) {
        HELD.fetch_sub(layout.size(), Relaxed);
        unsafe { System.dealloc(ptr, layout) }
    }

    unsafe fn realloc(&self, ptr: *mut u8, layout: Layout, size: usize) -> *mut u8 {
        if size > layout.size() {
            took(size - layout.size());
        } else {
            HELD.fetch_sub(layout.size() - size, Relaxed);
        }
        unsafe { System.realloc(ptr, layout, size) }
    }
}

#[global_allocator]
static ALLOCATOR: Counting = Counting;

// CPU ms this process has used. ponytail: unix only (0 elsewhere) — the allocation figures are the
// portable ones, and this column is read on the machine that prints it.
fn cpu_ms() -> f64 {
    #[cfg(unix)]
    {
        #[repr(C)]
        struct Timespec {
            sec: i64,
            nsec: i64,
        }
        unsafe extern "C" {
            fn clock_gettime(clock: i32, time: *mut Timespec) -> i32;
        }
        // CLOCK_PROCESS_CPUTIME_ID
        let clock = if cfg!(target_os = "macos") { 12 } else { 2 };
        let mut time = Timespec { sec: 0, nsec: 0 };
        unsafe { clock_gettime(clock, &mut time) };
        time.sec as f64 * 1e3 + time.nsec as f64 / 1e6
    }
    #[cfg(not(unix))]
    0.0
}

struct Cost {
    cpu_ms: f64,
    asked: usize,
    peak: usize,
}

// `work` once for the allocation figures (they do not move between runs), and the least CPU of five.
fn cost<T>(mut work: impl FnMut() -> T) -> Cost {
    let held = HELD.load(Relaxed);
    PEAK.store(held, Relaxed);
    ASKED.store(0, Relaxed);
    let out = work();
    let (asked, peak) = (ASKED.load(Relaxed), PEAK.load(Relaxed) - held);
    drop(out);
    let cpu_ms = (0..5)
        .map(|_| {
            let before = cpu_ms();
            let out = work();
            let took = cpu_ms() - before;
            drop(out);
            took
        })
        .fold(f64::INFINITY, f64::min);
    Cost { cpu_ms, asked, peak }
}

fn zip_of(entries: &[(&str, &[u8], CompressionMethod)]) -> Vec<u8> {
    let mut zip = ZipWriter::new(Cursor::new(Vec::new()));
    for (name, data, method) in entries {
        zip.start_file(*name, SimpleFileOptions::default().compression_method(*method)).unwrap();
        zip.write_all(data).unwrap();
    }
    zip.finish().unwrap().into_inner()
}

// The entries of a zip as they are stored, without `extract_zip`'s re-rooting.
fn entries_of(zip: &[u8]) -> BTreeMap<String, Vec<u8>> {
    let mut archive = ZipArchive::new(Cursor::new(zip)).unwrap();
    (0..archive.len())
        .map(|index| {
            let mut file = archive.by_index(index).unwrap();
            let mut data = Vec::new();
            file.read_to_end(&mut data).unwrap();
            (file.name().unwrap().into_owned(), data)
        })
        .collect()
}

// Bytes that deflate to about half: a jar's classes and code do, its images do not.
fn filler(len: usize) -> Vec<u8> {
    let mut state = 0x2545_f491u32;
    (0..len)
        .map(|_| {
            state = state.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
            (state >> 24) as u8 & 0x0f
        })
        .collect()
}

// `jar` with `filler` added as one deflated entry.
fn padded_jar(jar: &[u8], filler: &[u8]) -> Vec<u8> {
    let files = entries_of(jar);
    let mut entries: Vec<(&str, &[u8], CompressionMethod)> = files
        .iter()
        .map(|(name, data)| (name.as_str(), data.as_slice(), CompressionMethod::Deflated))
        .collect();
    entries.push(("res/filler.bin", filler, CompressionMethod::Deflated));
    zip_of(&entries)
}

// A fixture archive (descriptor + jar) with its jar padded; the jar is stored, as a compressed
// file inside a zip is.
fn padded_archive(fixture: &[u8], filler: &[u8]) -> Vec<u8> {
    let files = entries_of(fixture);
    let padded: Vec<(String, Vec<u8>)> = files
        .iter()
        .map(|(name, data)| {
            (
                name.clone(),
                if name.ends_with(".jar") {
                    padded_jar(data, filler)
                } else {
                    data.clone()
                },
            )
        })
        .collect();
    zip_of(
        &padded
            .iter()
            .map(|(name, data)| (name.as_str(), data.as_slice(), CompressionMethod::Stored))
            .collect::<Vec<_>>(),
    )
}

// The host's loader dispatch (`wie_featurephone`'s `build_emulator`, which exists only on wasm32):
// the same calls in the same order, on a headless platform.
fn load(filename: &str, data: Vec<u8>) -> (Box<dyn Emulator>, Option<&'static str>) {
    let platform = Box::new(TestPlatform::new());
    let options = || Options {
        enable_gdbserver: false,
        aot: None,
        profile: None,
    };
    let name = filename.trim_end_matches(".jar");
    if filename.ends_with("zip") {
        let files = extract_zip(&data).unwrap();
        if KtfEmulator::loadable_archive(&files) {
            (Box::new(KtfEmulator::from_archive(platform, files, options()).unwrap()), None)
        } else if LgtEmulator::loadable_archive(&files) {
            let model = detect_compile_model(&files).map(|model| model.as_str());
            (Box::new(LgtEmulator::from_archive(platform, files, options()).unwrap()), model)
        } else {
            (Box::new(SktEmulator::from_archive(platform, files).unwrap()), None)
        }
    } else if KtfEmulator::loadable_jar(&data) {
        (
            Box::new(KtfEmulator::from_jar(platform, filename, data, name, name, None, options()).unwrap()),
            None,
        )
    } else if LgtEmulator::loadable_jar(&data) {
        let model = detect_jar_compile_model(&data).map(|model| model.as_str());
        (
            Box::new(LgtEmulator::from_jar(platform, filename, data, name, name, None, options()).unwrap()),
            model,
        )
    } else if SktEmulator::loadable_jar(&data) {
        (Box::new(SktEmulator::from_jar(platform, filename, data, name).unwrap()), None)
    } else {
        (Box::new(J2MEEmulator::from_jar(platform, filename, data).unwrap()), None)
    }
}

// What the package holds once every entry is inflated — the unit a pass over it is counted in.
fn inflated_len(filename: &str, data: &[u8]) -> usize {
    if filename.ends_with("jar") {
        return entries_of(data).values().map(Vec::len).sum();
    }
    entries_of(data)
        .iter()
        .map(|(name, entry)| {
            if name.ends_with(".jar") {
                entries_of(entry).values().map(Vec::len).sum()
            } else {
                entry.len()
            }
        })
        .sum()
}

struct Row {
    identify: Cost,
    load: Cost,
    // Bytes of the file, and of everything in it inflated.
    len: usize,
    inflated: usize,
}

fn measure(label: &str, filename: &str, data: &[u8]) -> Row {
    let identify = cost(|| wie_identify::identify(filename, data).map(|identity| (identity.platform, identity.model, identity.content_key)));
    // The loader takes the file by value: the copy is the caller's, as the JS glue's is.
    let copies: Vec<Vec<u8>> = (0..6).map(|_| data.to_vec()).collect();
    let mut copies = copies.into_iter();
    let load = cost(|| load(filename, copies.next().unwrap()));
    let row = Row {
        identify,
        load,
        len: data.len(),
        inflated: inflated_len(filename, data),
    };
    let passes = |cost: &Cost| cost.asked as f64 / row.inflated as f64;
    println!(
        "cost\t{label}\t{}\t{}\tidentify\t{:.2}\t{}\t{}\t{:.2}\tload\t{:.2}\t{}\t{}\t{:.2}",
        row.len,
        row.inflated,
        row.identify.cpu_ms,
        row.identify.asked,
        row.identify.peak,
        passes(&row.identify),
        row.load.cpu_ms,
        row.load.asked,
        row.load.peak,
        passes(&row.load),
    );
    row
}

const KTF: &[u8] = include_bytes!("../../test_data/helloworld_ktf.zip");
const LGT: &[u8] = include_bytes!("../../test_data/helloworld_lgt.zip");
const J2ME: &[u8] = include_bytes!("../../test_data/draw_j2me.zip");

#[test]
fn a_package_is_inflated_once_to_identify_it_and_once_to_load_it() {
    println!("cost\tpackage\tbytes\tinflated\t-\tcpu_ms\tasked\tpeak\tasked/inflated\t-\tcpu_ms\tasked\tpeak\tasked/inflated");
    let j2me = entries_of(J2ME).remove("draw_j2me.jar").unwrap();
    const MB: usize = 1024 * 1024;
    let sizes: &[usize] = if cfg!(debug_assertions) { &[1] } else { &[1, 5, 16] };
    for megabytes in sizes {
        // The filler deflates to about half, so twice the target in, the target out.
        let filler = filler(megabytes * 2 * MB);
        let size = format!("{megabytes}MB");
        for (carrier, fixture) in [("ktf", KTF), ("lgt", LGT)] {
            let row = measure(&format!("{carrier}-zip-{size}"), "a.zip", &padded_archive(fixture, &filler));
            // One pass writes the package out once (the archive's jar is stored, so that is its
            // bytes); the loader's platform and core are the 2 MB beside it.
            let once = row.inflated + row.inflated / 10;
            assert!(
                row.identify.asked <= once,
                "{carrier} {size}: identify asked for {} bytes",
                row.identify.asked
            );
            assert!(
                row.load.asked <= once + 2 * MB,
                "{carrier} {size}: loading asked for {} bytes",
                row.load.asked
            );
            assert!(row.load.peak <= once + 2 * MB, "{carrier} {size}: loading held {} bytes", row.load.peak);
        }
        // A jar on its own is hashed where it lies and mounted as it came: nothing its size is allocated.
        let row = measure(&format!("j2me-jar-{size}"), "a.jar", &padded_jar(&j2me, &filler));
        assert!(row.identify.asked <= MB, "j2me {size}: identify asked for {} bytes", row.identify.asked);
        assert!(row.load.asked <= MB, "j2me {size}: loading asked for {} bytes", row.load.asked);
    }

    if let Ok(list) = std::env::var("WIE_COST_FILES") {
        for line in std::fs::read_to_string(list).unwrap().lines() {
            let (label, path) = line.split_once('\t').unwrap();
            let filename = if path.ends_with(".jar") { "a.jar" } else { "a.zip" };
            measure(label, filename, &std::fs::read(path).unwrap());
        }
    }
}
