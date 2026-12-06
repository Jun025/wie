use core::pin::Pin;

use alloc::{
    borrow::ToOwned,
    boxed::Box,
    collections::BTreeMap,
    format,
    string::{String, ToString},
    vec::Vec,
};

use encoding_rs::EUC_KR;
use jvm::JavaError;

use wie_backend::{
    Emulator, Event, Options, Pacing, Platform, System, TaskRunner, ZipIndex,
    owner_files::{ORPHAN_ENTRIES, drop_orphan_entries, listed_jar_md5, turn_owner_sound_on},
    zip_entry,
};
use wie_core_arm::{Allocator, ArmCore};
use wie_jvm_support::JvmSupport;
use wie_util::{Result, WieError};

use crate::runtime::{LgtJvmSupport, init::load_native};

struct LgtTaskRunner {
    core: ArmCore,
}

#[async_trait::async_trait]
impl TaskRunner for LgtTaskRunner {
    // fork: the exception ledger is per emulated thread and lives behind one fixed cell
    // (`runtime/java/exception.rs`), so a task needs no state of its own — upstream allocates one here.
    async fn run(&self, future: Pin<Box<dyn Future<Output = Result<()>> + Send>>) -> Result<()> {
        self.core.run_in_thread(async move || future.await)?.await
    }

    fn others_preempted(&self) -> bool {
        self.core.others_preempted()
    }

    fn hold_others(&self, on: bool) -> bool {
        self.core.hold_others(on)
    }
}

/// Everything `from_archive` leaves unmounted or rewrites of the previous owner's files, for the jar
/// it runs. Only a jar as long as a listed one is hashed: the lists have no row for any other.
fn prepare_owner_files(files: &mut BTreeMap<String, Vec<u8>>, jar_filename: &str) {
    let Some(jar_md5) = files.get(jar_filename).and_then(|jar| listed_jar_md5(jar, [])) else {
        return;
    };
    drop_orphan_entries(files, jar_md5, ORPHAN_ENTRIES);
    turn_owner_sound_on(files, jar_md5);
}

pub struct LgtEmulator {
    core: ArmCore,
    system: System,
}

impl LgtEmulator {
    pub fn from_archive(platform: Box<dyn Platform>, mut files: BTreeMap<String, Vec<u8>>, options: Options) -> Result<Self> {
        let app_info = files
            .get("app_info")
            .ok_or_else(|| WieError::FatalError("Missing app_info in LGT archive".into()))?;
        let app_info = LgtAppInfo::parse(app_info);

        tracing::info!("Loading app {}, pid {}, mclass {}", app_info.aid, app_info.pid, app_info.mclass);

        let jar_filename = Self::archive_jar_entry(&files)
            .map(|(filename, _)| filename.clone())
            .ok_or_else(|| WieError::FatalError("Missing LGT application JAR containing binary.mod".into()))?;
        prepare_owner_files(&mut files, &jar_filename);

        Self::load(platform, &jar_filename, app_info, files, options)
    }

    pub fn from_jar(
        platform: Box<dyn Platform>,
        jar_filename: &str,
        jar: Vec<u8>,
        pid: &str,
        aid: &str,
        main_class_name: Option<String>,
        options: Options,
    ) -> Result<Self> {
        let files = [(jar_filename.to_owned(), jar)].into_iter().collect();

        let app_info = LgtAppInfo {
            name: String::new(),
            aid: aid.to_owned(),
            pid: pid.to_owned(),
            mclass: main_class_name.unwrap_or_default(),
            slvl: None,
        };

        Self::load(platform, jar_filename, app_info, files, options)
    }

    pub fn loadable_archive(files: &BTreeMap<String, Vec<u8>>) -> bool {
        files.contains_key("app_info")
    }

    fn archive_jar_entry(files: &BTreeMap<String, Vec<u8>>) -> Option<(&String, &Vec<u8>)> {
        files
            .iter()
            .find(|(filename, data)| filename.ends_with(".jar") && Self::loadable_jar(data))
    }

    /// The jar `from_archive` runs — the one the per-title tables hash.
    pub fn archive_jar(files: &BTreeMap<String, Vec<u8>>) -> Option<&[u8]> {
        Self::archive_jar_entry(files).map(|(_, jar)| jar.as_slice())
    }

    pub fn archive_title(files: &BTreeMap<String, Vec<u8>>) -> Option<String> {
        let title = LgtAppInfo::parse(files.get("app_info")?).name;
        (!title.is_empty()).then_some(title)
    }

    pub fn archive_id(files: &BTreeMap<String, Vec<u8>>) -> Option<String> {
        let id = LgtAppInfo::parse(files.get("app_info")?).pid;
        (!id.is_empty()).then_some(id)
    }

    pub fn archive_icon(files: &BTreeMap<String, Vec<u8>>) -> Option<Vec<u8>> {
        files.get("big.png").cloned()
    }

    pub fn loadable_jar(jar: &[u8]) -> bool {
        // The names answer it; nothing in the jar is inflated to ask.
        ZipIndex::new(jar).is_ok_and(|jar| jar.contains("binary.mod"))
    }

    fn load(
        platform: Box<dyn Platform>,
        jar_filename: &str,
        app_info: LgtAppInfo,
        files: BTreeMap<String, Vec<u8>>,
        options: Options,
    ) -> Result<Self> {
        // The loader takes `binary.mod` out of the jar itself, by the name the class loader would find it
        // under. Asked for as a resource (`getResourceAsStream`, then `read` to the end) the same bytes
        // came through Java `read` calls a buffer at a time: 7 to 25 ms of an LGT boot's CPU to its
        // first frame, up to 17% of it (docs/report/0636). A jar without one is reported where it was, in the start task.
        let binary_mod = files.get(jar_filename).and_then(|jar| zip_entry(jar, "binary.mod"));

        let mut core = ArmCore::new(options)?;
        let system = System::new(platform, &app_info.pid, &app_info.aid, LgtTaskRunner { core: core.clone() });

        // Each file moves into the filesystem: the archive map is this loader's own.
        for (filename, data) in files {
            system.filesystem().add_virtual(filename.trim_start_matches("P/"), data)
        }

        Allocator::init(&mut core)?;

        let mut core_clone = core.clone();
        let mut system_clone = system.clone();
        // The filesystem keys above drop the `P/` prefix, so the classpath name must drop it
        // the same way, or an entrypoint stored as `P/<name>.jar` names an entry that does not exist.
        let jar_filename = jar_filename.trim_start_matches("P/").to_owned();

        system.spawn(async move || Self::do_start(&mut core_clone, &mut system_clone, jar_filename, binary_mod, app_info).await);

        Ok(Self { core, system })
    }

    #[tracing::instrument(name = "start", skip_all)]
    async fn do_start(
        core: &mut ArmCore,
        system: &mut System,
        jar_filename: String,
        binary_mod: Option<Vec<u8>>,
        app_info: LgtAppInfo,
    ) -> Result<()> {
        let properties = app_info.slvl.iter().map(|x| ("wie.slvl", x.as_str())).collect::<Vec<_>>();
        let jvm = LgtJvmSupport::init(core, system, Some(&jar_filename), &properties).await?;

        let Some(binary_mod) = binary_mod else {
            return Err(WieError::FatalError(format!("Missing binary.mod in {jar_filename}")));
        };

        if let Err(error) = load_native(core, system, &jvm, &jar_filename, &binary_mod).await {
            return Err(match error {
                WieError::JavaException(ptr_exception) => match LgtJvmSupport::class_instance_from_raw(core, ptr_exception) {
                    Ok(exception) => JvmSupport::to_wie_err(&jvm, JavaError::JavaException(exception)).await,
                    Err(error) => error,
                },
                error => error,
            });
        }

        JvmSupport::finish_launch(&jvm, Ok(())).await
    }
}

// The core, the system and the JVM all hold clones of one another (SVC handler contexts, tasks,
// the JVM's own core handle), so dropping the emulator frees nothing unless the cycles are cut.
impl Drop for LgtEmulator {
    fn drop(&mut self) {
        self.system.teardown();
        self.core.teardown();
        LgtJvmSupport::forget_core(&self.core);
    }
}

impl Emulator for LgtEmulator {
    fn is_preparing(&self) -> bool {
        self.core.is_preparing()
    }

    fn handle_event(&mut self, event: Event) {
        self.system.event_queue().push(event)
    }

    fn take_pacing(&mut self) -> Pacing {
        self.system.pacing().take()
    }

    fn tick_for(&mut self, budget_ms: u64) -> Result<()> {
        self.system.tick_for(budget_ms).map_err(|x| {
            let reg_stack = self.core.dump_reg_stack(0x1000); // TODO: hardcode
            match x {
                WieError::FatalError(msg) => WieError::FatalError(format!("{msg}\n{reg_stack}")),
                _ => WieError::FatalError(format!("{x}\n{reg_stack}")),
            }
        })
    }
}

// almost similar to KtfAdf.. can we merge these?
struct LgtAppInfo {
    name: String,
    aid: String,
    pid: String,
    mclass: String,
    slvl: Option<String>,
}

impl LgtAppInfo {
    pub fn parse(data: &[u8]) -> Self {
        let mut name = String::new();
        let mut aid = String::new();
        let mut pid = String::new();
        let mut mclass = String::new();
        let mut slvl = None;

        let mut lines = data.split(|x| *x == b'\n');

        for line in &mut lines {
            if line.starts_with(b"Name:") {
                name = EUC_KR.decode(&line[5..]).0.trim().to_string();
            } else if line.starts_with(b"AID:") {
                aid = String::from_utf8_lossy(&line[4..]).into();
            } else if line.starts_with(b"PID:") {
                pid = String::from_utf8_lossy(&line[4..]).into();
            } else if line.starts_with(b"MClass:") {
                mclass = String::from_utf8_lossy(&line[7..]).into();
            } else if line.starts_with(b"SLvl:") {
                slvl = Some(String::from_utf8_lossy(&line[5..]).trim().into());
            }
        }

        Self {
            name,
            aid,
            pid,
            mclass,
            slvl,
        }
    }
}

#[cfg(test)]
mod tests {
    use alloc::{collections::BTreeMap, vec};

    use super::LgtAppInfo;

    // The rows are pinned in `wie-backend`; this pins that the LGT mount path applies them. The probe
    // jar is not a zip holding `binary.mod`, so it cannot pass `from_archive` itself.
    #[test]
    fn mount_path_prepares_the_owner_files() {
        use wie_backend::owner_files::WIRING_PROBE_JAR;

        let mut files = BTreeMap::from([
            ("probe.jar".into(), WIRING_PROBE_JAR.to_vec()),
            ("P/probe.sav".into(), vec![0]),
            ("P/probe.opt".into(), vec![0]),
            ("P/probe.xor".into(), vec![0]),
            ("P/probe.flag".into(), vec![0]),
        ]);
        super::prepare_owner_files(&mut files, "probe.jar");
        files.remove("probe.jar");
        assert_eq!(files, BTreeMap::from([("P/probe.opt".into(), vec![1]), ("P/probe.xor".into(), vec![1])]));
    }

    #[test]
    fn parse_app_info_name() {
        let app_info =
            LgtAppInfo::parse(b"PID:pid\nAID:aid\nName:\xbf\xb5\xbf\xf5\xbc\xad\xb1\xe24-\xc8\xaf\xbf\xb5\xc0\xc7\xb0\xa1\xb8\xe9\nMClass:Clet\nSLvl:0000000000000000000001C7E33D2FBC\n");

        assert_eq!(app_info.name, "영웅서기4-환영의가면");
        assert_eq!(app_info.aid, "aid");
        assert_eq!(app_info.pid, "pid");
        assert_eq!(app_info.mclass, "Clet");
        assert_eq!(app_info.slvl.as_deref(), Some("0000000000000000000001C7E33D2FBC"));
    }
}
