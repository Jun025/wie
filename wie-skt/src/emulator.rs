use alloc::{
    borrow::ToOwned,
    boxed::Box,
    collections::{BTreeMap, BTreeSet},
    format, str,
    string::{String, ToString},
    vec,
    vec::Vec,
};

use encoding_rs::EUC_KR;
use jvm::{Result as JvmResult, runtime::JavaLangString};

use wie_backend::{
    DefaultTaskRunner, Emulator, Event, Pacing, Platform, System,
    canvas::{decode_res, encode_png},
    extract_zip,
    owner_files::{ORPHAN_ENTRIES, drop_orphan_entries, turn_owner_sound_on},
    stacked_saves::{StackedSaves, stacked_saves, unstack_saves},
    zip_names,
};
use wie_jvm_support::{JvmSupport, RustJavaJvmImplementation};
use wie_util::{Result, WieError};

pub struct SktEmulator {
    system: System,
}

// `m.MODEL` (read by 59 of the corpus's 84 SKT titles) and `m.EXT_SW` (7) were null; a title that
// calls `.equals` on either unchecked died at boot (2026-09-27 census, one each). The values match
// no real handset or extension, so a title that branches on them takes the default path a
// null-checking one already takes.
const SYSTEM_PROPERTIES: [(&str, &str); 9] = [
    ("MIN", "01000000000"),
    ("m.MIN", "01000000000"),
    ("m.COLOR", "7"),
    ("m.VENDER", "vender"),
    ("m.MODEL", "wie"),
    ("m.EXT_SW", "0"),
    ("m.CARRIER", "SKT"),
    ("m.SK_VM", "10"),
    ("com.xce.wipi.version", ""),
];

// Handset screens an SKT package picks its art for, by width. The heights are the common panel
// for each width — nothing in a package names one.
//   ponytail: one height per width; read it off the package if a title branches on height alone.
const HANDSET_DISPLAYS: [(u32, u32); 4] = [(120, 160), (128, 160), (176, 220), (240, 320)];

// The display a title's own code needs where its art says nothing the rule below can read, by MD5
// of the jar. c361632541a7 picks an art directory by canvas height alone (`img_240/` above 196,
// `img_176/` from 151 — its bytecode) and ships only `img_176/`, whose 176x202 background is drawn
// for a canvas of 186: the 220 panel less an 18 px status bar and a 16 px soft-key bar. The 176 row
// above cannot be 186 — bf54c05e58a9 lays its dialogue box out to 220, and at 186 it is cut off.
// Measured 2026-10-11 (docs/report/0512).
//   ponytail: one row per title; a rule when a second title needs one.
const DISPLAY_OVERRIDES: [([u8; 16], (u32, u32)); 1] = [(
    [
        0x2f, 0x75, 0x01, 0x25, 0x56, 0xc0, 0x15, 0x3f, 0x69, 0x8c, 0xc1, 0x6d, 0x17, 0x0d, 0x9e, 0xb5,
    ],
    (176, 186),
)];

/// The display an SKT package was built for, when its contents say so. Unlike KTF's `DisplaySize:`
/// nothing declares it, but the code does: it names `<stem>_<width>.<ext>` for several widths and
/// picks one by the reported screen width, and a package cut for small handsets ships only the
/// small ones. bf54c05e58a9 names `_240` and holds only `_120`/`_176`, so on a 240-wide screen it
/// draws a null image and stops; 78bd51675574 holds only `_120` of three. The widest width held
/// beside a missing one is the screen it was cut for. Corpus scan 2026-10-02: those two titles of
/// 462 packages, both SKT.
///
/// One stem held at two handset widths is not that ladder where no class names a third. Ten corpus
/// packages have the shape — f6fe2adc8cce's `_120` and `_128` the one SKT — and in every one the
/// numbers are indices: a series a hundred long that happens to pass through two widths. Of the
/// corpus's 82 SKT titles no clue read at load — names, image sizes, bytecode constants, the literal
/// rectangles or the widths the code compares against — tells the 26 drawn for a small handset from
/// the rest (docs/report/0644).
fn package_display_size(jar: &[u8]) -> Option<(u32, u32)> {
    if let Some(size) = display_override(md5::compute(jar).0) {
        return Some(size);
    }
    // The names alone rule most packages out, and reading them inflates nothing. Inflating the jar
    // here — a second time, the JVM reads it again — was 5 to 7% of an SKT boot's CPU to its first
    // paint, for the 79 of the corpus's 84 SKT packages that hold no such variant (docs/report/0627).
    if zip_names(jar).is_ok_and(|names| !holds_a_variant_beside_a_missing_one(&names)) {
        return None;
    }
    let files = extract_zip(jar).ok()?;
    let names = files.keys().map(|name| name.trim_start_matches('/')).collect::<BTreeSet<_>>();
    let references = files
        .iter()
        .filter(|(name, _)| name.ends_with(".class"))
        .flat_map(|(_, class)| class_utf8_constants(class));
    display_size_for(&names, references)
}

/// Whether some `<stem>_<width>.<ext>` is held while a wider handset's variant of it is not — what
/// `display_size_for` needs before any reference can make it answer. It reads the names as that
/// function does, so where this is false that one returns `None` whatever the classes name.
fn holds_a_variant_beside_a_missing_one(names: &[String]) -> bool {
    let names = names.iter().map(|name| name.trim_start_matches('/')).collect::<BTreeSet<_>>();
    names.iter().any(|name| {
        width_variant(name).is_some_and(|(stem, held, ext)| {
            HANDSET_DISPLAYS
                .iter()
                .any(|&(w, _)| w > held && !names.contains(format!("{stem}_{w}.{ext}").as_str()))
        })
    })
}

/// `<stem>_<width>.<ext>` taken apart, where the width is a handset's.
fn width_variant(path: &str) -> Option<(&str, u32, &str)> {
    let (stem_width, ext) = path.rsplit_once('.')?;
    let (stem, width) = stem_width.rsplit_once('_')?;
    let &(width, _) = HANDSET_DISPLAYS.iter().find(|(w, _)| w.to_string() == width)?;
    Some((stem, width, ext))
}

fn display_override(digest: [u8; 16]) -> Option<(u32, u32)> {
    DISPLAY_OVERRIDES.iter().find(|(hash, _)| *hash == digest).map(|&(_, size)| size)
}

fn display_size_for<'a>(names: &BTreeSet<&str>, references: impl Iterator<Item = &'a [u8]>) -> Option<(u32, u32)> {
    let mut held = None;
    for reference in references {
        let Some(path) = str::from_utf8(reference).ok().map(|x| x.trim_start_matches('/')) else {
            continue;
        };
        let Some((stem, missing, ext)) = width_variant(path) else {
            continue;
        };
        if names.contains(path) {
            continue;
        }
        for &(w, h) in &HANDSET_DISPLAYS {
            if w < missing && names.contains(format!("{stem}_{w}.{ext}").as_str()) && held.is_none_or(|(held_w, _)| w > held_w) {
                held = Some((w, h));
            }
        }
    }
    held
}

/// A constant-pool slot, as far as this loader reads one.
#[derive(Clone, Copy)]
enum Constant<'a> {
    Utf8(&'a [u8]),
    /// CONSTANT_Class: the slot of its name.
    Class(u16),
    Other,
}

/// A class file's constant pool, by slot, as far as it parses — and where it ends, when it all does.
fn constant_pool(class: &[u8]) -> (Vec<Constant<'_>>, Option<usize>) {
    let mut pool = vec![Constant::Other];
    let Some(&[high, low]) = class.get(8..10) else {
        return (pool, None);
    };
    let (count, mut at) = (u16::from_be_bytes([high, low]) as usize, 10);
    while pool.len() < count {
        let Some(&tag) = class.get(at) else {
            return (pool, None);
        };
        let pair = class.get(at + 1..at + 3).map(|x| u16::from_be_bytes([x[0], x[1]]));
        let (constant, length) = match (tag, pair) {
            (1, Some(length)) => {
                let Some(string) = class.get(at + 3..at + 3 + length as usize) else {
                    return (pool, None);
                };
                (Constant::Utf8(string), 2 + length as usize)
            }
            (7, Some(name)) => (Constant::Class(name), 2),
            (8 | 16, _) => (Constant::Other, 2),
            (15, _) => (Constant::Other, 3),
            (3 | 4 | 9 | 10 | 11 | 12 | 18, _) => (Constant::Other, 4),
            (5 | 6, _) => (Constant::Other, 8),
            _ => return (pool, None),
        };
        pool.push(constant);
        // A long or a double takes two slots.
        if matches!(tag, 5 | 6) {
            pool.push(Constant::Other);
        }
        at += 1 + length;
    }
    (pool, Some(at))
}

/// The CONSTANT_Utf8 strings of a class file's constant pool — where `ldc` string literals live.
fn class_utf8_constants(class: &[u8]) -> Vec<&[u8]> {
    let strings = constant_pool(class).0.into_iter();
    strings.filter_map(|x| if let Constant::Utf8(x) = x { Some(x) } else { None }).collect()
}

/// A class file's access flags, its name, and its superclass's.
fn class_header(class: &[u8]) -> Option<(u16, &str, Option<&str>)> {
    let (pool, end) = constant_pool(class);
    let at = end?;
    let field = |i: usize| class.get(at + i..at + i + 2).map(|x| u16::from_be_bytes([x[0], x[1]]));
    let name = |class: u16| match pool.get(class as usize)? {
        Constant::Class(name) => match pool.get(*name as usize)? {
            Constant::Utf8(name) => str::from_utf8(name).ok(),
            _ => None,
        },
        _ => None,
    };
    Some((field(0)?, name(field(2)?)?, name(field(4)?)))
}

// What `do_start` can start: a MIDlet through the launcher, a Jlet through `org.kwis.msp.lcdui.Main`.
const ENTRY_SUPERCLASSES: [&str; 2] = ["javax/microedition/midlet/MIDlet", "org/kwis/msp/lcdui/Jlet"];
const ACC_INTERFACE_OR_ABSTRACT: u16 = 0x0200 | 0x0400;

/// The class a jar is started from when no descriptor names one: the one class in it that can be
/// instantiated and is a MIDlet or a Jlet, directly or through other classes of the jar. `None`
/// when there is no such class or more than one — nothing in the jar says which to start.
///
/// The handset read the entry class from the `.msd` beside the jar, and the jar seldom repeats it:
/// of the corpus's 84 SKT jars 8 name it in a manifest, 32 hold a manifest that names none and 44
/// hold no manifest — so such a jar on its own (dc94e8bf43cb, as a player uploaded it) did not
/// start. On those 84 this picks the class the `.msd` names for 82 and none for the two that hold
/// two such classes — never another (2026-12-12, docs/report/0694).
fn entry_class(jar: &[u8]) -> Option<String> {
    let mut index = wie_backend::ZipIndex::new(jar).ok()?;
    let names = index
        .names()
        .filter(|name| name.ends_with(".class"))
        .map(str::to_owned)
        .collect::<Vec<_>>();
    let classes = names.iter().filter_map(|name| index.read(name)).collect::<Vec<_>>();
    entry_class_among(classes.iter().filter_map(|class| class_header(class))).map(str::to_owned)
}

fn entry_class_among<'a>(headers: impl Iterator<Item = (u16, &'a str, Option<&'a str>)>) -> Option<&'a str> {
    let classes = headers.map(|(flags, name, parent)| (name, (flags, parent))).collect::<BTreeMap<_, _>>();
    // A chain of superclasses inside the jar is no longer than the jar's classes; a longer walk is a cycle.
    let startable = |name: &str| {
        let ancestors = core::iter::successors(Some(name), |name| classes.get(name).and_then(|x| x.1));
        ancestors.take(classes.len() + 1).any(|name| ENTRY_SUPERCLASSES.contains(&name))
    };
    let mut entries = classes
        .iter()
        .filter(|(name, (flags, _))| flags & ACC_INTERFACE_OR_ABSTRACT == 0 && startable(name))
        .map(|(name, _)| *name);
    entries.next().filter(|_| entries.next().is_none())
}

// The descriptor `from_archive` reads, and the jar beside it under the same name (`None` when the
// archive does not hold it). `archive_jar` reads the same entry, so the jar that is hashed is the
// jar that runs.
type ArchiveEntries<'a> = ((&'a String, &'a Vec<u8>), String, Option<&'a Vec<u8>>);

fn archive_entries(files: &BTreeMap<String, Vec<u8>>) -> Option<ArchiveEntries<'_>> {
    let msd = files.iter().find(|x| x.0.ends_with(".msd"))?;
    let jar_filename = msd.0.replace(".msd", ".jar");
    let jar = files.get(&jar_filename);
    Some((msd, jar_filename, jar))
}

impl SktEmulator {
    pub fn from_archive(platform: Box<dyn Platform>, mut files: BTreeMap<String, Vec<u8>>) -> Result<Self> {
        let (msd_file, jar_filename, jar) = archive_entries(&files).unwrap();
        let msd = SktMsd::parse(msd_file.0, msd_file.1);

        tracing::info!("Loading app {}, mclass {}", msd.id, msd.main_class);

        if let Some((width, height)) = jar.and_then(|jar| package_display_size(jar))
            && width < platform.screen().width()
        {
            tracing::info!("Package holds no assets wider than {width}: display {width}x{height}");
            if let Err(error) = platform.screen().resize(width, height) {
                tracing::warn!("Ignoring unsupported display size {width}x{height}: {error}");
            }
        }
        let jar_md5 = jar.map(|jar| wie_backend::owner_files::jar_md5(jar));
        if let Some(jar_md5) = jar_md5 {
            drop_orphan_entries(&mut files, jar_md5, ORPHAN_ENTRIES);
            turn_owner_sound_on(&mut files, jar_md5);
        }
        let stacked = jar_md5.and_then(stacked_saves);

        Self::load(platform, &jar_filename, &msd.id, Some(msd.main_class), msd.properties, files, stacked)
    }

    pub fn from_jar(platform: Box<dyn Platform>, jar_filename: &str, jar: Vec<u8>, id: &str) -> Result<Self> {
        // The manifest alone is inflated — and the classes, when it names no entry class; the class
        // loader reads the rest.
        let mut index = wie_backend::ZipIndex::new(&jar)?;
        let manifest = index
            .names()
            .find(|path| path.eq_ignore_ascii_case("META-INF/MANIFEST.MF"))
            .map(str::to_owned);
        let manifest = manifest.and_then(|path| index.read(&path)).unwrap_or_default();
        drop(index);
        // Manifest values wrap onto continuation lines that start with a space.
        let manifest = String::from_utf8_lossy(&manifest).replace("\r\n ", "").replace("\n ", "");
        let msd = SktMsd::parse(jar_filename, manifest.as_bytes());
        // No manifest, or one that names no MIDlet: the jar's own classes say where it starts.
        let main_class_name = if msd.main_class.is_empty() {
            Some(entry_class(&jar).ok_or_else(|| WieError::FatalError("JAR entry class not found".into()))?)
        } else {
            Some(msd.main_class)
        };
        let files = [(jar_filename.to_owned(), jar)].into_iter().collect();

        Self::load(platform, jar_filename, id, main_class_name, msd.properties, files, None)
    }

    pub fn loadable_archive(files: &BTreeMap<String, Vec<u8>>) -> bool {
        files.iter().any(|x| x.0.ends_with(".msd"))
    }

    /// The jar `from_archive` runs — the one the per-title tables hash.
    pub fn archive_jar(files: &BTreeMap<String, Vec<u8>>) -> Option<&[u8]> {
        archive_entries(files)?.2.map(Vec::as_slice)
    }

    pub fn archive_title(files: &BTreeMap<String, Vec<u8>>) -> Option<String> {
        let (filename, data) = files.iter().find(|(filename, _)| filename.ends_with(".msd"))?;
        let title = SktMsd::parse(filename, data).name;
        (!title.is_empty()).then_some(title)
    }

    pub fn archive_id(files: &BTreeMap<String, Vec<u8>>) -> Option<String> {
        let (filename, data) = files.iter().find(|(filename, _)| filename.ends_with(".msd"))?;
        let id = SktMsd::parse(filename, data).id;
        (!id.is_empty()).then_some(id)
    }

    pub fn archive_icon(files: &BTreeMap<String, Vec<u8>>) -> Option<Vec<u8>> {
        if let Some(icon) = files.iter().find(|(filename, _)| filename.ends_with(".wmr")).and_then(|(_, wmr)| {
            if !wmr.starts_with(b"\xad\xde\xce\xfa") {
                return None;
            }

            let icon_size = u32::from_le_bytes(wmr.get(12..16)?.try_into().ok()?) as usize;
            let icon = wmr.get(16..16usize.checked_add(icon_size)?)?;
            icon.starts_with(b"BM").then(|| icon.to_vec())
        }) {
            return Some(icon);
        }

        let (_, resource) = files.iter().find(|(filename, _)| filename.ends_with(".res"))?;
        let image = decode_res(resource).ok()?;
        encode_png(&*image).ok()
    }

    pub fn loadable_jar(jar: &[u8]) -> bool {
        // A plain JAR is an SKVM app when its class constant pools reference SKVM-only packages.
        jar.starts_with(b"\x20\x00\x00\x00\x00\x00\x00\x00")
            || wie_backend::ZipIndex::new(jar).is_ok_and(|mut jar| {
                // Classes only, one at a time, up to the first that names such a package: not the
                // jar's images and sounds, which have no constant pool to look in.
                let classes = jar.names().filter(|name| name.ends_with(".class")).map(str::to_owned).collect::<Vec<_>>();
                classes.iter().any(|name| {
                    jar.read(name).is_some_and(|data| {
                        [b"com/skt/m/".as_slice(), b"com/xce/"]
                            .iter()
                            .any(|package| data.windows(package.len()).any(|x| x == *package))
                    })
                })
            })
    }

    fn load(
        platform: Box<dyn Platform>,
        jar_filename: &str,
        id: &str,
        main_class_name: Option<String>,
        properties: BTreeMap<String, String>,
        files: BTreeMap<String, Vec<u8>>,
        stacked: Option<&'static StackedSaves>,
    ) -> Result<Self> {
        let system = System::new(platform, id, id, DefaultTaskRunner);

        // Each file moves into the filesystem: the archive map is this loader's own.
        for (filename, data) in files {
            system.filesystem().add_virtual(&filename, data)
        }

        let mut system_clone = system.clone();
        let jar_filename_clone = jar_filename.to_owned();

        system.spawn(async move || {
            // Before the title reads a store: the host has put the player's saves in by now.
            if let Some(stacked) = stacked {
                unstack_saves(&mut system_clone, stacked).await;
            }
            Self::do_start(&mut system_clone, jar_filename_clone, properties, main_class_name).await
        });

        Ok(Self { system })
    }

    #[tracing::instrument(name = "start", skip_all)]
    async fn do_start(
        system: &mut System,
        jar_filename: String,
        properties: BTreeMap<String, String>,
        main_class_name: Option<String>,
    ) -> Result<()> {
        let system_properties = SYSTEM_PROPERTIES;
        let properties = properties
            .into_iter()
            .map(|(k, v)| (format!("wie.appProperty.{k}"), v))
            .collect::<Vec<_>>();
        let properties = system_properties
            .into_iter()
            .chain(properties.iter().map(|(k, v)| (k.as_ref(), v.as_ref())))
            .collect::<Vec<_>>();

        let protos = [
            wie_midp::get_protos().into(),
            wie_skvm::get_protos().into(),
            wie_wipi_java::get_protos().into(),
        ];
        let jvm = JvmSupport::new_jvm(system, Some(&jar_filename), Box::new(protos), &properties, RustJavaJvmImplementation).await?;

        let main_class_name = if let Some(x) = main_class_name {
            x.replace('.', "/")
        } else {
            return Err(WieError::FatalError("Main class not found".into()))?;
        };

        let main_class = jvm.resolve_class(&main_class_name).await.unwrap();
        let main_class_java = JavaLangString::from_rust_string(&jvm, &main_class_name).await.unwrap();

        let result: JvmResult<()> = if jvm.is_inherited_from(&*main_class.definition, "javax/microedition/midlet/MIDlet") {
            jvm.invoke_static("net/wie/Launcher", "start", "(Ljava/lang/String;)V", (main_class_java,))
                .await
        } else {
            let mut args = jvm.instantiate_array("Ljava/lang/String;", 1).await.unwrap();
            jvm.store_array(&mut args, 0, vec![main_class_java]).await.unwrap();
            jvm.invoke_static("org/kwis/msp/lcdui/Main", "main", "([Ljava/lang/String;)V", (args,))
                .await
        };

        JvmSupport::finish_launch(&jvm, result).await
    }
}

// Tasks hold clones of the system and the JVM, so dropping the emulator frees
// nothing unless the cycles are cut.
impl Drop for SktEmulator {
    fn drop(&mut self) {
        self.system.teardown();
    }
}

impl Emulator for SktEmulator {
    fn is_preparing(&self) -> bool {
        false
    }

    fn handle_event(&mut self, event: Event) {
        self.system.event_queue().push(event)
    }

    fn take_pacing(&mut self) -> Pacing {
        self.system.pacing().take()
    }

    fn tick_for(&mut self, budget_ms: u64) -> Result<()> {
        self.system.tick_for(budget_ms)
    }
}

struct SktMsd {
    name: String,
    id: String,
    main_class: String,
    properties: BTreeMap<String, String>,
}

impl SktMsd {
    pub fn parse(filename: &str, data: &[u8]) -> Self {
        let mut name = String::new();
        let mut main_class = String::new();
        let mut id = filename[..filename.find('.').unwrap()].into();
        let mut properties = BTreeMap::new();

        let mut lines = data.split(|x| *x == b'\n');

        for line in &mut lines {
            if line.starts_with(b"MIDlet-Name:") {
                name = EUC_KR.decode(&line[12..]).0.trim().to_string();
            } else if line.starts_with(b"MIDlet-1:")
                && let Some(value) = line[9..].split(|x| *x == b',').nth(2)
                && let Ok(value) = str::from_utf8(value)
            {
                main_class = value.trim().to_string();
            }
            if line.starts_with(b"DD-ProgName:")
                && let Ok(value) = str::from_utf8(&line[12..])
            {
                id = value.trim().to_string();
            }

            let sep = line.iter().position(|x| *x == b':');
            if let Some(sep) = sep {
                let key = &line[..sep];
                let value = &line[sep + 1..];

                if let (Ok(key), Ok(value)) = (str::from_utf8(key), str::from_utf8(value)) {
                    tracing::info!("Adding property {}={}", key.trim(), value.trim());
                    properties.insert(key.trim().to_string(), value.trim().to_string());
                }
            }
        }

        Self {
            name,
            id,
            main_class,
            properties,
        }
    }
}

#[cfg(test)]
mod tests {
    extern crate std;

    use alloc::{collections::BTreeMap, vec, vec::Vec};
    use std::io::{Cursor, Write};

    use zip::{ZipWriter, write::SimpleFileOptions};

    use super::{DISPLAY_OVERRIDES, SktEmulator, SktMsd};

    /// `docs/contracts/runtime-adjustments.tsv` lists exactly this table: a row added here without a
    /// ledger row — or a ledger row left behind — fails (CLAUDE.md «게임 파일 무수정 원칙»).
    #[test]
    fn the_ledger_lists_exactly_this_table() {
        test_utils::assert_ledger_lists("display-overrides", DISPLAY_OVERRIDES.iter().map(|x| test_utils::hex(x.0)));
    }

    // The rows are pinned in `wie-backend`; this pins that the SKT mount path applies them — and, with a
    // jar sorting on either side of it, that the jar `from_archive` runs is the one `archive_jar` names
    // (the rows key on that jar's MD5, so a loader that picks another jar leaves all four files as shipped).
    #[test]
    fn from_archive_prepares_the_owner_files() {
        use alloc::boxed::Box;
        use test_utils::TestPlatform;
        use wie_backend::owner_files::WIRING_PROBE_JAR;

        let files = BTreeMap::from([
            ("probe.msd".into(), b"MIDlet-1: probe,,Probe\nDD-ProgName: probe\n".to_vec()),
            ("a.jar".into(), b"not the jar".to_vec()),
            ("probe.jar".into(), WIRING_PROBE_JAR.to_vec()),
            ("z.jar".into(), b"not the jar".to_vec()),
            ("probe.sav".into(), vec![0]),
            ("probe.opt".into(), vec![0]),
            ("probe.xor".into(), vec![0]),
            ("probe.flag".into(), vec![0]),
            // A listed title's flag file under any other jar is mounted as shipped.
            ("option.dat".into(), vec![7]),
        ]);
        assert_eq!(SktEmulator::archive_jar(&files), Some(WIRING_PROBE_JAR));
        let emulator = SktEmulator::from_archive(Box::new(TestPlatform::new()), files).unwrap();

        assert_eq!(emulator.system.filesystem().virtual_file("probe.sav"), None);
        assert_eq!(emulator.system.filesystem().virtual_file("probe.opt"), Some(vec![1]));
        assert_eq!(emulator.system.filesystem().virtual_file("probe.xor"), Some(vec![1]));
        assert_eq!(emulator.system.filesystem().virtual_file("probe.flag"), None);
        assert_eq!(emulator.system.filesystem().virtual_file("option.dat"), Some(vec![7]));
    }

    // The rows and what a fold leaves are pinned in `wie-backend`; this pins that an SKT package reaches
    // them. A player's stores as the delete that did nothing left them — the probe row's first slot saved
    // twice, its list once a save: booting the listed jar leaves the newest save and a list of it, and the
    // records as they were where the title does not reach. A package with another jar is left as it was.
    // Take the `unstack_saves` call out of `load`, or the row's lookup out of `from_archive`, and the
    // first block fails; put the call after `do_start` and the last one does.
    #[test]
    fn from_archive_folds_the_stacked_saves_of_a_listed_title() {
        use alloc::boxed::Box;
        use test_utils::{NowOrNever, TestPlatform};
        use wie_backend::{Platform, owner_files::WIRING_PROBE_JAR, store_records};

        let stacked = || {
            // A clock of the test's own: one all tests share can end a tick before the fold ran.
            let platform = TestPlatform::with_clock(test_utils::TestClock::stepping(1));
            for (name, data) in [
                ("probe0", &b"A1."[..]),
                ("probe", b"A1\0\0\0\0"),
                ("probe0", b"A2."),
                ("probe", b"A1\0\0\0\0"),
            ] {
                let mut database = platform.database_repository().open(name, "probe").now_or_never().unwrap();
                database.add(data).now_or_never().unwrap();
            }
            platform
        };
        let held = |emulator: &SktEmulator, app_id: &str| {
            ["probe0", "probe"].map(|name| store_records(&emulator.system, name, app_id).now_or_never().unwrap().unwrap())
        };
        let (saves, lists) = (vec![b"A1.".to_vec(), b"A2.".to_vec()], vec![b"A1\0\0\0\0".to_vec(); 2]);
        let titled = |jar: &[u8], class: &str| {
            let msd = alloc::format!("MIDlet-1: probe,,{class}\nDD-ProgName: probe\n");
            BTreeMap::from([("probe.msd".into(), msd.into_bytes()), ("probe.jar".into(), jar.to_vec())])
        };
        // The entry is the MIDlet class itself, which the JVM has and no launcher can start: the start
        // task goes on past the fold and ends on an error, not on the panic of a class it cannot find.
        let package = |jar: &[u8]| titled(jar, "javax.microedition.midlet.MIDlet");

        let mut listed = SktEmulator::from_archive(Box::new(stacked()), package(WIRING_PROBE_JAR)).unwrap();
        let _ = listed.system.tick(); // the start task: fold, then a class that is no title fails to start
        assert_eq!(held(&listed, "probe"), [vec![b"A2.".to_vec()], vec![b"A2\0\0\0\0".to_vec()]]);
        assert_eq!(held(&listed, "probe/kept-before-delete"), [saves.clone(), lists.clone()]);

        let mut unlisted = SktEmulator::from_archive(Box::new(stacked()), package(b"another jar")).unwrap();
        let _ = unlisted.system.tick();
        assert_eq!(held(&unlisted, "probe"), [saves, lists]);
        assert_eq!(held(&unlisted, "probe/kept-before-delete"), [const { Vec::<Vec<u8>>::new() }; 2]);

        // Before the title starts, and so before it reads a store. Here the start does not come back — the
        // class is not in the jar, and the task dies of it: nothing put after the start would run, and the
        // saves are folded all the same.
        let mut lost = SktEmulator::from_archive(Box::new(stacked()), titled(WIRING_PROBE_JAR, "no.such.Title")).unwrap();
        let died = std::panic::catch_unwind(core::panic::AssertUnwindSafe(|| lost.system.tick()));
        assert!(died.is_err(), "the start came back: this block says nothing of the order any more");
        assert_eq!(held(&lost, "probe"), [vec![b"A2.".to_vec()], vec![b"A2\0\0\0\0".to_vec()]]);
    }

    #[test]
    fn detects_plain_jar_referencing_skvm_classes() {
        for (class, expected) in [
            (b"\x01\x00\x13com/skt/m/AudioClip".as_slice(), true),
            (b"\x01\x00\x10java/lang/Object", false),
        ] {
            let mut writer = ZipWriter::new(Cursor::new(Vec::new()));
            writer.start_file("Main.class", SimpleFileOptions::default()).unwrap();
            writer.write_all(class).unwrap();
            let jar = writer.finish().unwrap().into_inner();

            assert_eq!(SktEmulator::loadable_jar(&jar), expected);
        }
    }

    #[test]
    fn parse_msd_name() {
        let msd = SktMsd::parse(
            "0051758461.msd",
            b"MIDlet-Name: \xbf\xb5\xbf\xf5\xbc\xad\xb1\xe2_\xbc\xd6\xc6\xbc\xbe\xc6\xc0\xc7\xb9\xd9\xb6\xf7\r\nMIDlet-1: title,,rpg.GameMIDlet\r\nDD-ProgName: 0051758461\r\n",
        );

        assert_eq!(msd.name, "영웅서기_솔티아의바람");
        assert_eq!(msd.id, "0051758461");
        assert_eq!(msd.main_class, "rpg.GameMIDlet");
    }

    #[test]
    fn parse_msd_ignores_malformed_optional_fields() {
        let msd = SktMsd::parse("sample.msd", b"MIDlet-Name: Sample\nMIDlet-1: incomplete\nDD-ProgName: \xff\n");

        assert_eq!(msd.name, "Sample");
        assert_eq!(msd.id, "sample");
        assert!(msd.main_class.is_empty());
    }

    #[test]
    fn extracts_static_icon_from_wmr() {
        let mut wmr = vec![0; 16];
        wmr[..4].copy_from_slice(b"\xad\xde\xce\xfa");
        wmr[12..16].copy_from_slice(&6u32.to_le_bytes());
        wmr.extend_from_slice(b"BMicon");
        let files = BTreeMap::from([("sample.wmr".into(), wmr)]);

        assert_eq!(SktEmulator::archive_icon(&files), Some(b"BMicon".to_vec()));
    }

    #[test]
    fn extracts_static_icon_from_res_after_animation() {
        let mut resource = vec![0; 15];
        resource[..4].copy_from_slice(b"\xce\xfa\xad\xde");
        resource[6..8].copy_from_slice(&15u16.to_le_bytes());
        resource.extend_from_slice(&[3, 1, 1, 8, 0, 0, 0, 0, 2, 0, 0]);
        resource.extend_from_slice(&[2, 2, 1, 8, 0, 0, 0, 0, 0xe0, 0x03]);
        let files = BTreeMap::from([("sample.res".into(), resource)]);

        let png = SktEmulator::archive_icon(&files).unwrap();
        let image = wie_backend::canvas::decode_image(&png).unwrap();

        assert_eq!(&png[..8], b"\x89PNG\r\n\x1a\n");
        assert_eq!(image.width(), 2);
        assert_eq!(image.height(), 1);
        let red = image.get_pixel(0, 0);
        let blue = image.get_pixel(1, 0);
        assert_eq!((red.r, red.g, red.b, red.a), (252, 0, 0, 255));
        assert_eq!((blue.r, blue.g, blue.b, blue.a), (0, 0, 255, 255));
    }

    // A class whose constant pool is a long, then the strings: the long takes two slots.
    fn class_with(strings: &[&str]) -> Vec<u8> {
        let mut class = vec![0xca, 0xfe, 0xba, 0xbe, 0, 0, 0, 46];
        class.extend_from_slice(&(strings.len() as u16 + 3).to_be_bytes());
        class.extend_from_slice(&[5, 0, 0, 0, 0, 0, 0, 0, 1]);
        for string in strings {
            class.push(1);
            class.extend_from_slice(&(string.len() as u16).to_be_bytes());
            class.extend_from_slice(string.as_bytes());
        }
        class
    }

    // A whole class file's fixed part: a long first (two slots), then its name and its superclass's.
    fn class_named(name: &str, parent: &str, flags: u16) -> Vec<u8> {
        let mut class = class_with(&[]);
        class[8..10].copy_from_slice(&7u16.to_be_bytes());
        for (string, slot) in [(name, 3u16), (parent, 5)] {
            class.push(1);
            class.extend_from_slice(&(string.len() as u16).to_be_bytes());
            class.extend_from_slice(string.as_bytes());
            class.push(7);
            class.extend_from_slice(&slot.to_be_bytes());
        }
        for field in [flags, 4, 6, 0] {
            class.extend_from_slice(&field.to_be_bytes());
        }
        class
    }

    fn jar_of(classes: &[(&str, &str, u16)]) -> Vec<u8> {
        let mut writer = ZipWriter::new(Cursor::new(Vec::new()));
        writer.start_file("title", SimpleFileOptions::default()).unwrap();
        writer.write_all(&[0]).unwrap();
        for &(name, parent, flags) in classes {
            writer.start_file(alloc::format!("{name}.class"), SimpleFileOptions::default()).unwrap();
            writer.write_all(&class_named(name, parent, flags)).unwrap();
        }
        writer.finish().unwrap().into_inner()
    }

    const MIDLET: &str = "javax/microedition/midlet/MIDlet";

    #[test]
    fn a_class_header_is_read_past_its_constant_pool() {
        let class = class_named("w", MIDLET, 0x21);
        assert_eq!(super::class_header(&class), Some((0x21, "w", Some(MIDLET))));
        // Cut anywhere short of the three fields after the pool, there is no header to read.
        for len in 0..class.len() - 2 {
            assert_eq!(super::class_header(&class[..len]), None, "{len}");
        }
    }

    // dc94e8bf43cb: five classes, no manifest and no `.msd` — a canvas, two threads, a runnable, and
    // the one MIDlet the handset's descriptor named.
    #[test]
    fn a_jar_that_names_no_entry_class_starts_from_its_one_midlet() {
        let canvas = "javax/microedition/lcdui/Canvas";
        let lone = [
            ("a", canvas, 0x20),
            ("b", "java/lang/Thread", 0x20),
            ("d", "java/lang/Object", 0x20),
            ("w", MIDLET, 0x21),
        ];
        assert_eq!(super::entry_class(&jar_of(&lone)).as_deref(), Some("w"));

        let among = |classes: &[(&'static str, &'static str, u16)]| {
            super::entry_class_among(classes.iter().map(|&(name, parent, flags)| (flags, name, Some(parent))))
        };
        // Through a class of the jar, and past the abstract base it is cut from.
        assert_eq!(
            among(&[("Base", MIDLET, 0x0421), ("game/Main", "Base", 0x21), ("a", canvas, 0x20)]),
            Some("game/Main")
        );
        assert_eq!(among(&[("Game", "org/kwis/msp/lcdui/Jlet", 0x21)]), Some("Game"));
        // Two that could be started, or none: the jar does not say which.
        assert_eq!(among(&[("One", MIDLET, 0x21), ("Two", MIDLET, 0x21)]), None);
        assert_eq!(among(&[("a", canvas, 0x20), ("Base", MIDLET, 0x0421)]), None);
        // Classes that name each other as superclass end the walk rather than hold it.
        assert_eq!(among(&[("x", "y", 0x20), ("y", "x", 0x20), ("w", MIDLET, 0x21)]), Some("w"));
    }

    #[test]
    fn from_jar_takes_a_jar_without_a_manifest() {
        use alloc::boxed::Box;
        use test_utils::TestPlatform;

        let load = |jar: Vec<u8>| SktEmulator::from_jar(Box::new(TestPlatform::new()), "title.jar", jar, "title");
        assert!(load(jar_of(&[("a", "java/lang/Thread", 0x20), ("w", MIDLET, 0x21)])).is_ok());
        // Nothing to start it from is still said at load, not left to the first tick.
        let error = load(jar_of(&[("a", "java/lang/Thread", 0x20)])).err().unwrap();
        assert!(alloc::format!("{error}").contains("JAR entry class not found"), "{error}");
        let error = load(jar_of(&[("One", MIDLET, 0x21), ("Two", MIDLET, 0x21)])).err().unwrap();
        assert!(alloc::format!("{error}").contains("JAR entry class not found"), "{error}");
    }

    #[test]
    fn display_size_is_the_widest_variant_a_package_holds_beside_a_missing_one() {
        let class = class_with(&["/title/logo_120.png", "/title/logo_176.png", "/title/logo_240.png", "/bg_01.png"]);
        let strings = super::class_utf8_constants(&class);
        assert_eq!(strings.len(), 4, "the long before them takes two slots");

        let held = |names: &[&'static str]| super::display_size_for(&names.iter().copied().collect(), strings.iter().copied());
        assert_eq!(held(&["title/logo_120.png", "title/logo_176.png"]), Some((176, 220)));
        assert_eq!(held(&["title/logo_120.png"]), Some((120, 160)));
        // Every variant held, or none of them: nothing says the package is not for this screen.
        assert_eq!(held(&["title/logo_120.png", "title/logo_176.png", "title/logo_240.png"]), None);
        assert_eq!(held(&[]), None);
    }

    // The names-only check may only say no where the full scan would: for every set of names the
    // scan answers on, it must say yes — whatever the classes reference.
    #[test]
    fn the_names_only_check_never_rules_out_a_package_the_scan_answers_for() {
        let variants = [
            "a_120.png",
            "a_128.png",
            "a_176.png",
            "a_240.png",
            "d/b_176.gif",
            "d/b_240.gif",
            "c_240.png",
            "plain.png",
            "x_99.png",
        ];
        let references = variants.iter().map(|name| name.as_bytes()).collect::<Vec<_>>();
        for held in 0u32..1 << variants.len() {
            let names = variants.iter().enumerate().filter(|(i, _)| held & (1 << i) != 0).map(|(_, &name)| name);
            let as_strings = names.clone().map(alloc::string::String::from).collect::<Vec<_>>();
            if super::display_size_for(&names.collect(), references.iter().copied()).is_some() {
                assert!(super::holds_a_variant_beside_a_missing_one(&as_strings), "{as_strings:?}");
            }
        }
        // Nothing width-suffixed, or every wider variant held: ruled out without reading a class.
        let held = |names: &[&str]| super::holds_a_variant_beside_a_missing_one(&names.iter().map(|&x| x.into()).collect::<Vec<_>>());
        assert!(!held(&["title.png", "bg_01.png", "Main.class"]));
        assert!(!held(&["a_120.png", "a_128.png", "a_176.png", "a_240.png", "c_240.png"]));
        assert!(held(&["/a_176.png"]));
    }

    // The check above pins the helper; this pins which way `package_display_size` reads it. A jar
    // that holds `a_176.png` while its class names `a_240.png` must still be inflated and answered
    // for — with the gate inverted every such package (two of the corpus's 84) gets no display.
    #[test]
    fn a_jar_holding_a_variant_beside_a_missing_one_is_still_scanned() {
        let jar = |names: &[&str]| {
            let mut writer = ZipWriter::new(Cursor::new(Vec::new()));
            for name in names {
                writer.start_file(*name, SimpleFileOptions::default()).unwrap();
                writer
                    .write_all(&if name.ends_with(".class") { class_with(&["a_240.png"]) } else { vec![0] })
                    .unwrap();
            }
            writer.finish().unwrap().into_inner()
        };
        assert_eq!(super::package_display_size(&jar(&["a_176.png", "M.class"])), Some((176, 220)));
        // Every wider variant held: the names rule it out, as the scan would.
        assert_eq!(super::package_display_size(&jar(&["a_176.png", "a_240.png", "M.class"])), None);
    }

    #[test]
    fn a_title_whose_code_needs_another_canvas_gets_it_by_jar_hash() {
        let c361632541a7 = [
            0x2f, 0x75, 0x01, 0x25, 0x56, 0xc0, 0x15, 0x3f, 0x69, 0x8c, 0xc1, 0x6d, 0x17, 0x0d, 0x9e, 0xb5,
        ];
        assert_eq!(super::display_override(c361632541a7), Some((176, 186)));
        assert_eq!(super::display_override(md5::compute(b"any other jar").0), None);
    }

    #[test]
    fn model_and_ext_sw_properties_are_set() {
        for key in ["m.MODEL", "m.EXT_SW"] {
            assert!(super::SYSTEM_PROPERTIES.iter().any(|(k, v)| *k == key && !v.is_empty()), "{key}");
        }
    }
}
