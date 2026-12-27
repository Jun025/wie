use alloc::{
    borrow::ToOwned,
    boxed::Box,
    collections::btree_map::BTreeMap,
    format, str,
    string::{String, ToString},
    vec::Vec,
};

use jvm::{Result as JvmResult, runtime::JavaLangString};

use wie_backend::{DefaultTaskRunner, Emulator, Event, Pacing, Platform, System, ZipIndex, extract_zip};
use wie_jvm_support::{JvmSupport, RustJavaJvmImplementation};
use wie_util::{Result, WieError};

pub struct J2MEEmulator {
    system: System,
}

impl J2MEEmulator {
    pub fn jar_metadata(jar: &[u8]) -> Result<Option<(String, Option<Vec<u8>>)>> {
        let files = extract_zip(jar)?;
        let Some((_, manifest)) = files.iter().find(|(path, _)| path.eq_ignore_ascii_case("META-INF/MANIFEST.MF")) else {
            return Ok(None);
        };
        let descriptor = J2MEDescriptor::parse(manifest);
        if descriptor.name.is_empty() || descriptor.main_class_name.is_empty() {
            return Ok(None);
        }

        let icon = if descriptor.icon.is_empty() {
            None
        } else {
            files.get(descriptor.icon.trim_start_matches('/')).cloned()
        };

        Ok(Some((descriptor.name, icon)))
    }

    pub fn from_jad_jar(platform: Box<dyn Platform>, jad: Vec<u8>, jar_filename: String, jar: Vec<u8>) -> Result<Self> {
        let descriptor = J2MEDescriptor::parse(&jad);

        // fork: the storage id stays the suite name (`MIDlet-Name`), as it was before the 2026-11-23
        // upstream merge. Upstream keys storage by the `MIDlet-1` title, which would orphan saves.
        let id = descriptor.properties.get("MIDlet-Name").cloned().unwrap_or_default();

        let files = [(jar_filename.to_owned(), jar)].into_iter().collect();
        Self::load(platform, &jar_filename, &id, descriptor, files)
    }

    pub fn from_jar(platform: Box<dyn Platform>, jar_filename: &str, jar: Vec<u8>) -> Result<Self> {
        // The manifest alone is inflated; the class loader reads the rest.
        let mut index = ZipIndex::new(&jar)?;
        let manifest = index
            .names()
            .find(|path| path.eq_ignore_ascii_case("META-INF/MANIFEST.MF"))
            .map(str::to_owned);
        let manifest = manifest
            .and_then(|path| index.read(&path))
            .ok_or_else(|| WieError::FatalError("JAR manifest not found".into()))?;
        drop(index);
        let descriptor = J2MEDescriptor::parse(&manifest);
        let files = [(jar_filename.to_owned(), jar)].into_iter().collect();

        // fork: a bare jar keeps the file name as its storage id (same reason as `from_jad_jar`).
        Self::load(platform, jar_filename, jar_filename, descriptor, files)
    }

    fn load(platform: Box<dyn Platform>, jar_filename: &str, id: &str, descriptor: J2MEDescriptor, files: BTreeMap<String, Vec<u8>>) -> Result<Self> {
        if descriptor.name.is_empty() || descriptor.main_class_name.is_empty() {
            return Err(WieError::FatalError("MIDlet-1 name or main class not found".into()));
        }
        let system = System::new(platform, id, id, DefaultTaskRunner);

        let scale = render_scale(&descriptor.properties);
        if scale > 1 {
            let screen = system.platform().screen();
            // The title keeps the size the host gave; the host screen becomes `scale` times it.
            match screen.resize(screen.width() * scale, screen.height() * scale) {
                Ok(()) => system.set_render_scale(scale),
                Err(error) => tracing::warn!("Ignoring {RENDER_SCALE_KEY} {scale}: {error}"),
            }
        }

        // Each file moves into the filesystem: the map is this loader's own.
        for (path, data) in files {
            system.filesystem().add_virtual(&path, data);
        }

        let mut system_clone = system.clone();
        let jar_filename = jar_filename.to_owned();

        system.spawn(async move || Self::do_start(&mut system_clone, jar_filename, descriptor.properties, descriptor.main_class_name).await);

        Ok(J2MEEmulator { system })
    }

    #[tracing::instrument(name = "start", skip_all)]
    async fn do_start(system: &mut System, jar_filename: String, properties: BTreeMap<String, String>, main_class_name: String) -> Result<()> {
        let properties = properties
            .into_iter()
            .map(|(k, v)| (format!("wie.appProperty.{k}"), v))
            .collect::<Vec<_>>();
        // The system properties a MIDP 2.0 handset defines (JSR-118 §6.2.1, CLDC 1.1). A general MIDP
        // title reads them at boot and dereferences the answer: LuaJ's `PackageLib` takes
        // `charAt(0)` of `file.separator` (JSR-75), so a null killed loveme before its first paint.
        let standard = [
            ("microedition.platform", "wie"),
            ("microedition.configuration", "CLDC-1.1"),
            ("microedition.profiles", "MIDP-2.0"),
            ("microedition.locale", "ko-KR"),
            ("microedition.encoding", "EUC-KR"),
            ("file.separator", "/"),
        ];
        let properties = standard
            .into_iter()
            .chain(properties.iter().map(|(k, v)| (k.as_ref(), v.as_ref())))
            .collect::<Vec<_>>();

        let protos = [wie_midp::get_protos().into(), wie_midp_vendor::get_protos().into()];
        let jvm = JvmSupport::new_jvm(system, Some(&jar_filename), Box::new(protos), &properties, RustJavaJvmImplementation).await?;
        // A J2ME title is written for the standard key codes (-1..-7); SKVM shares wie-midp and keeps SKT's.
        if let Err(error) = jvm
            .put_static_field("javax/microedition/lcdui/Canvas", "standardKeyCodes", "Z", true)
            .await
        {
            return Err(JvmSupport::to_wie_err(&jvm, error).await);
        }

        // Every `Graphics` this handset hands out is LG's `GraphicsX`: a title written for an LG phone casts the
        // one `paint` receives to it. (SKVM shares wie-midp and has no such class.)
        let graphics_class = JavaLangString::from_rust_string(&jvm, wie_midp_vendor::GRAPHICS_CLASS).await.unwrap();
        if let Err(error) = jvm
            .put_static_field("javax/microedition/lcdui/Graphics", "handsetClass", "Ljava/lang/String;", graphics_class)
            .await
        {
            return Err(JvmSupport::to_wie_err(&jvm, error).await);
        }

        let main_class_name = main_class_name.replace('.', "/");

        // Resolve with the system loader before entering the rustjar-loaded Launcher.
        if let Err(error) = jvm.resolve_class(&main_class_name).await {
            return Err(JvmSupport::to_wie_err(&jvm, error).await);
        }
        let main_class_java = JavaLangString::from_rust_string(&jvm, &main_class_name).await.unwrap();

        let result: JvmResult<()> = jvm
            .invoke_static("net/wie/Launcher", "start", "(Ljava/lang/String;)V", (main_class_java,))
            .await;

        JvmSupport::finish_launch(&jvm, result).await
    }
}

// Tasks hold clones of the system and the JVM, so dropping the emulator frees
// nothing unless the cycles are cut.
impl Drop for J2MEEmulator {
    fn drop(&mut self) {
        self.system.teardown();
    }
}

impl Emulator for J2MEEmulator {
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

/// The descriptor line that has a title drawn at a multiple of its own resolution: it still sees the
/// screen it was given (240×320), and shapes, text and images land on `scale`² pixels a pixel of it
/// (`wie_backend::canvas::ScaledCanvas`). Ours alone — no handset or toolkit ever wrote this name, so a
/// title that was shipped cannot carry it and is drawn as it always was.
const RENDER_SCALE_KEY: &str = "Otterpebble-Render-Scale";

/// What `RENDER_SCALE_KEY` asks for: 2, 3 or 4, written exactly so. Absent, or any other value, is 1.
fn render_scale(properties: &BTreeMap<String, String>) -> u32 {
    match properties.get(RENDER_SCALE_KEY).map(String::as_str) {
        Some("2") => 2,
        Some("3") => 3,
        Some("4") => 4,
        _ => 1,
    }
}

struct J2MEDescriptor {
    name: String,
    main_class_name: String,
    icon: String,
    properties: BTreeMap<String, String>,
}

impl J2MEDescriptor {
    pub fn parse(data: &[u8]) -> Self {
        let lines = data.split(|x| *x == b'\n');

        let mut properties = BTreeMap::new();
        let mut logical_lines: Vec<String> = Vec::new();

        for line in lines {
            let Ok(line) = str::from_utf8(line) else {
                continue;
            };
            let line = line.trim_end_matches('\r');

            if let Some(continuation) = line.strip_prefix(' ') {
                if let Some(previous) = logical_lines.last_mut() {
                    previous.push_str(continuation);
                }
            } else {
                logical_lines.push(line.to_string());
            }
        }

        for line in logical_lines {
            let line = line.trim();

            if line.is_empty() {
                continue;
            }

            let Some((key, value)) = line.split_once(':') else {
                continue;
            };
            let key = key.trim();
            let value = value.trim();
            properties.insert(key.to_string(), value.to_string());
        }

        Self::from_properties(properties)
    }

    fn from_properties(properties: BTreeMap<String, String>) -> Self {
        let mut name = String::new();
        let mut main_class_name = String::new();
        let mut icon = String::new();
        let mut midlet_icon = String::new();

        for (key, value) in &properties {
            match key.as_str() {
                "MIDlet-Icon" => icon = value.to_string(),
                "MIDlet-1" => {
                    let mut values = value.split(',');
                    if let Some(value) = values.next() {
                        name = value.trim().to_string();
                    }
                    if let Some(value) = values.next() {
                        midlet_icon = value.trim().to_string();
                    }
                    if let Some(value) = values.next() {
                        main_class_name = value.trim().to_string();
                    }
                }
                _ => {}
            }
        }

        if icon.is_empty() {
            icon = midlet_icon;
        }

        Self {
            name,
            main_class_name,
            icon,
            properties,
        }
    }
}

#[cfg(test)]
mod tests {
    extern crate std;

    use alloc::{boxed::Box, collections::btree_map::BTreeMap, format, string::String, string::ToString, sync::Arc, vec::Vec};
    use core::sync::atomic::Ordering;
    use std::{
        io::{Cursor, Write},
        sync::Mutex,
    };

    use test_utils::{TestClock, TestPlatform};
    use wie_backend::{Emulator, Event, Platform, extract_zip};
    use zip::{ZipWriter, write::SimpleFileOptions};

    use super::{J2MEDescriptor, J2MEEmulator, RENDER_SCALE_KEY, render_scale};

    const DRAW_FIXTURE: &[u8] = include_bytes!("../../test_data/draw_j2me.zip");
    const TEXT_FIXTURE: &[u8] = include_bytes!("../../test_data/text_j2me.zip");

    // The jar inside a committed fixture zip, with `lines` added to its manifest.
    fn fixture_jar(zip: &[u8], lines: &[&str]) -> Vec<u8> {
        let jar = extract_zip(zip).unwrap().into_values().next().unwrap();
        let mut writer = ZipWriter::new(Cursor::new(Vec::new()));
        for (path, mut data) in extract_zip(&jar).unwrap() {
            if path.eq_ignore_ascii_case("META-INF/MANIFEST.MF") {
                for line in lines {
                    data.extend_from_slice(format!("\n{line}\n").as_bytes());
                }
            }
            writer.start_file(path, SimpleFileOptions::default()).unwrap();
            writer.write_all(&data).unwrap();
        }

        writer.finish().unwrap().into_inner()
    }

    // The frame a jar has on a 240x320 host screen once it has settled: its size, its pixels, and the scale
    // the loader set.
    fn settled_frame(jar: Vec<u8>) -> (u32, u32, Vec<u32>, u32) {
        let clock = TestClock::stepping_micros(10);
        let frame = Arc::new(Mutex::new(None));
        let painted = frame.clone();
        let platform = TestPlatform::with_clock(clock.clone()).on_paint(move |image| {
            let pixels = image
                .colors()
                .iter()
                .map(|c| (c.r as u32) << 16 | (c.g as u32) << 8 | c.b as u32)
                .collect::<Vec<_>>();
            *painted.lock().unwrap() = Some((image.width(), image.height(), pixels));
        });
        platform.screen().resize(240, 320).unwrap();
        let redraw = platform.redraw_flag();
        let mut emulator = J2MEEmulator::from_jar(Box::new(platform), "fixture.jar", jar).unwrap();
        for _ in 0..200 {
            emulator.tick().unwrap();
            if redraw.swap(false, Ordering::SeqCst) {
                emulator.handle_event(Event::Redraw);
            }
            clock.advance(17);
        }
        let screen = emulator.system.platform().screen();
        let (width, height, pixels) = frame.lock().unwrap().take().expect("the fixture paints");
        assert_eq!((screen.width(), screen.height()), (width, height), "the frame is the host screen's size");

        (width, height, pixels, emulator.system.render_scale())
    }

    fn fnv1a(pixels: &[u32]) -> u64 {
        pixels.iter().fold(0xcbf2_9ce4_8422_2325, |hash, &pixel| {
            pixel
                .to_le_bytes()
                .iter()
                .fold(hash, |hash, &byte| (hash ^ byte as u64).wrapping_mul(0x100_0000_01b3))
        })
    }

    #[test]
    fn only_the_exact_line_asks_for_a_render_scale() {
        let asked = |key: &str, value: &str| {
            let manifest = format!("MIDlet-1: App, , example.Main\n{key}: {value}\n");
            render_scale(&J2MEDescriptor::parse(manifest.as_bytes()).properties)
        };
        assert_eq!(RENDER_SCALE_KEY, "Otterpebble-Render-Scale");
        assert_eq!(
            [asked(RENDER_SCALE_KEY, "2"), asked(RENDER_SCALE_KEY, "3"), asked(RENDER_SCALE_KEY, " 4 ")],
            [2, 3, 4]
        );
        for value in ["1", "0", "5", "-2", "2.0", "2x", "", "two", "22"] {
            assert_eq!(asked(RENDER_SCALE_KEY, value), 1, "{value:?}");
        }
        // names a handset or a toolkit wrote, and ours in another spelling
        for key in [
            "otterpebble-render-scale",
            "OTTERPEBBLE-RENDER-SCALE",
            "Otterpebble-Render-Scale-X",
            "Render-Scale",
            "Nokia-MIDlet-Canvas-Scaling-Orientation-Switch",
            "Nokia-MIDlet-Original-Display-Size",
            "MIDlet-Touch-Support",
            "MIDxlet-ScreenSize",
        ] {
            assert_eq!(asked(key, "3"), 1, "{key}");
        }
        assert_eq!(render_scale(&BTreeMap::<String, String>::new()), 1);
    }

    // ★The regression axis for every title that was shipped: a jar without the line is drawn as it always was —
    // the host screen keeps its size, the scale stays 1, and the frame is the pinned one. The two hashes were
    // taken on `origin/main` cb8863de7, before the render scale existed; a change that moves them has changed
    // what an unscaled title draws (the fixtures: one filled rect / one drawString). The drawString one was taken
    // again each time text changed on purpose: a pixel a character covers well is the colour itself (`canvas::INK`,
    // docs/report/0751), and a character is drawn on the handset's 12-pixel em (docs/report/0756) — the same
    // string from the same pen position, each character 12 or 6 pixels on from the last.
    #[test]
    fn a_jar_without_the_line_is_drawn_as_it_always_was() {
        for (fixture, pinned) in [(DRAW_FIXTURE, 0x922e_5865_02cf_cf25u64), (TEXT_FIXTURE, 0x9eb2_3548_712c_c4b5u64)] {
            let (width, height, pixels, scale) = settled_frame(fixture_jar(fixture, &[]));
            assert_eq!((width, height, scale), (240, 320, 1));
            assert_eq!(fnv1a(&pixels), pinned, "{:#018x}", fnv1a(&pixels));
            // nor with lines that are not the line
            let other = fixture_jar(
                fixture,
                &[
                    "Nokia-MIDlet-Original-Display-Size: 480,640",
                    "otterpebble-render-scale: 3",
                    "Otterpebble-Render-Scale: 5",
                ],
            );
            assert_eq!(settled_frame(other), (width, height, pixels, scale));
        }
    }

    // With the line the same jar is told the same screen and draws the same picture on `scale`² pixels a pixel:
    // the rect fixture block for block, the text fixture with no soft pixel left.
    #[test]
    fn the_line_draws_the_same_jar_at_the_scale() {
        let (_, _, plain, _) = settled_frame(fixture_jar(DRAW_FIXTURE, &[]));
        for scale in 2..=4u32 {
            let line = format!("Otterpebble-Render-Scale: {scale}");
            let (width, height, pixels, set) = settled_frame(fixture_jar(DRAW_FIXTURE, &[&line]));
            assert_eq!((width, height, set), (240 * scale, 320 * scale, scale));
            for (i, pixel) in pixels.iter().enumerate() {
                let (x, y) = (i as u32 % width / scale, i as u32 / width / scale);
                assert_eq!(*pixel, plain[(y * 240 + x) as usize], "pixel {i} at scale {scale}");
            }
        }

        let colours = |pixels: &[u32]| pixels.iter().collect::<alloc::collections::BTreeSet<_>>().len();
        let (_, _, soft, _) = settled_frame(fixture_jar(TEXT_FIXTURE, &[]));
        let (width, height, crisp, _) = settled_frame(fixture_jar(TEXT_FIXTURE, &["Otterpebble-Render-Scale: 3"]));
        assert_eq!((width, height), (720, 960));
        assert!(colours(&soft) > 2, "the unscaled text has partly covered pixels");
        assert_eq!(colours(&crisp), 2, "the scaled text is paper and ink, nothing between");
    }

    #[test]
    // fork: upstream asserts "App title" (the `MIDlet-1` title) for all four ids below; ours keep the
    // pre-merge storage ids — the file name for a bare jar, `MIDlet-Name` with a descriptor.
    fn jar_and_jad_keep_their_storage_ids() {
        let manifest = b"MIDlet-Name: My MIDlet Suite\nMIDlet-1: App title, , example.Main\n";
        for path in ["META-INF/MANIFEST.MF", "meta-inf/manifest.mf", "Meta-Inf/Manifest.Mf"] {
            let mut writer = ZipWriter::new(Cursor::new(Vec::new()));
            writer.start_file(path, SimpleFileOptions::default()).unwrap();
            writer.write_all(manifest).unwrap();
            // fork: our `extract_zip` strips a directory that wraps every entry, so the jar needs one outside it.
            writer.start_file("example/Main.class", SimpleFileOptions::default()).unwrap();
            let jar = writer.finish().unwrap().into_inner();
            let (title, _) = J2MEEmulator::jar_metadata(&jar).unwrap().unwrap();
            assert_eq!(title, "App title");

            for filename in ["original.jar", "renamed.jar"] {
                let emulator = J2MEEmulator::from_jar(Box::new(TestPlatform::new()), filename, jar.clone()).unwrap();
                assert_eq!(emulator.system.pid(), filename);
                assert_eq!(emulator.system.aid(), filename);
                let emulator =
                    J2MEEmulator::from_jad_jar(Box::new(TestPlatform::new()), manifest.to_vec(), filename.to_string(), jar.clone()).unwrap();
                assert_eq!(emulator.system.pid(), "My MIDlet Suite");
                assert_eq!(emulator.system.aid(), "My MIDlet Suite");
            }
        }
    }

    #[test]
    fn parses_utf8_midlet_metadata() {
        let descriptor = J2MEDescriptor::parse(
            "Manifest-Version: 1.0\r\nMIDlet-Name: 모바일 앱\r\nMIDlet-Icon: /app.png\r\nMIDlet-1: 모바일 앱, /midlet.png, example.Main\r\n"
                .as_bytes(),
        );

        assert_eq!(descriptor.name, "모바일 앱");
        assert_eq!(descriptor.main_class_name, "example.Main");
        assert_eq!(descriptor.icon, "/app.png");
    }

    #[test]
    fn ignores_malformed_manifest_lines() {
        let descriptor = J2MEDescriptor::parse(b"invalid line\nMIDlet-1: incomplete\n\xff\nMIDlet-Name: Valid App\n");

        assert_eq!(descriptor.name, "incomplete");
        assert!(descriptor.main_class_name.is_empty());
    }

    #[test]
    fn parses_midlet_icon_and_continued_manifest_value() {
        let descriptor =
            J2MEDescriptor::parse(b"MIDlet-Name: Boulder Dash\nMIDlet-1: Boulder Dash, icon.png, net.instantcom.boulderdash.BoulderDa\n shMIDlet\n");

        assert_eq!(descriptor.main_class_name, "net.instantcom.boulderdash.BoulderDashMIDlet");
        assert_eq!(descriptor.icon, "icon.png");
    }
}
