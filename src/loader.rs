use wie_backend::{Emulator, Options, Platform, extract_zip, wrapped_jar};
use wie_j2me::J2MEEmulator;
use wie_ktf::KtfEmulator;
use wie_lgt::LgtEmulator;
use wie_skt::SktEmulator;

pub struct AppMetadata {
    pub id: String,
    pub title: String,
    pub icon: Option<Vec<u8>>,
}

pub enum FileType {
    Ktf,
    Lgt,
    Skt,
    J2me,
}

impl FileType {
    pub fn name(&self) -> &'static str {
        match self {
            Self::Ktf => "ktf",
            Self::Lgt => "lgt",
            Self::Skt => "skt",
            Self::J2me => "j2me",
        }
    }
}

pub fn determine_file_type(filename: &str, bytes: &[u8]) -> anyhow::Result<FileType> {
    let filename = filename.to_ascii_lowercase();
    if filename.ends_with(".zip") {
        let files = extract_zip(bytes)?;
        if !files.keys().any(|name| name.to_ascii_lowercase().ends_with(".jar")) {
            anyhow::bail!("Archive does not contain a JAR file");
        }
        if KtfEmulator::loadable_archive(&files) {
            KtfEmulator::validate_archive(&files)?;
            Ok(FileType::Ktf)
        } else if LgtEmulator::loadable_archive(&files) {
            Ok(FileType::Lgt)
        } else if SktEmulator::loadable_archive(&files) {
            Ok(FileType::Skt)
        } else if let Some((jar_name, jar)) = wrapped_jar(&files) {
            determine_file_type(jar_name, jar)
        } else {
            anyhow::bail!("Unknown archive format");
        }
    } else if filename.ends_with(".jar") {
        if KtfEmulator::loadable_jar(bytes) {
            KtfEmulator::validate_jar(bytes)?;
            Ok(FileType::Ktf)
        } else if LgtEmulator::loadable_jar(bytes) {
            Ok(FileType::Lgt)
        } else if SktEmulator::loadable_jar(bytes) {
            Ok(FileType::Skt)
        } else {
            extract_zip(bytes)?;
            Ok(FileType::J2me)
        }
    } else {
        anyhow::bail!("Unknown file format");
    }
}

/// fork: a zip that is none of the three carrier packages and holds exactly one jar is that jar, zipped
/// up (`wie_backend::wrapped_jar`) — `(its name, its bytes)`, to be read as the jar is on its own.
fn unwrap_jar(filename: &str, bytes: &[u8]) -> Option<(String, Vec<u8>)> {
    if !filename.to_ascii_lowercase().ends_with(".zip") {
        return None;
    }
    let files = extract_zip(bytes).ok()?;
    if KtfEmulator::loadable_archive(&files) || LgtEmulator::loadable_archive(&files) || SktEmulator::loadable_archive(&files) {
        return None;
    }
    wrapped_jar(&files).map(|(name, jar)| (name.to_owned(), jar.to_vec()))
}

pub fn extract_app_metadata(filename: &str, bytes: &[u8], file_type: FileType) -> anyhow::Result<AppMetadata> {
    if let Some((jar_name, jar)) = unwrap_jar(filename, bytes) {
        return extract_app_metadata(&jar_name, &jar, file_type);
    }
    let filename = filename.rsplit(['/', '\\']).next().unwrap();
    let lowercase_filename = filename.to_ascii_lowercase();
    let metadata = match file_type {
        FileType::Ktf if lowercase_filename.ends_with(".zip") => {
            let files = extract_zip(bytes)?;
            KtfEmulator::archive_id(&files)
                .zip(KtfEmulator::archive_title(&files))
                .map(|(id, title)| (id, title, KtfEmulator::archive_icon(&files)))
        }
        FileType::Lgt if lowercase_filename.ends_with(".zip") => {
            let files = extract_zip(bytes)?;
            LgtEmulator::archive_id(&files)
                .zip(LgtEmulator::archive_title(&files))
                .map(|(id, title)| (id, title, LgtEmulator::archive_icon(&files)))
        }
        FileType::Skt if lowercase_filename.ends_with(".zip") => {
            let files = extract_zip(bytes)?;
            SktEmulator::archive_id(&files)
                .zip(SktEmulator::archive_title(&files))
                .map(|(id, title)| (id, title, SktEmulator::archive_icon(&files)))
        }
        FileType::J2me => J2MEEmulator::jar_metadata(bytes)?.map(|(title, icon)| (title.clone(), title, icon)),
        _ => {
            let id = &filename[..filename.len() - 4];
            J2MEEmulator::jar_metadata(bytes)?.map(|(title, icon)| (id.to_owned(), title, icon))
        }
    };
    let (id, title, icon) = metadata.ok_or_else(|| anyhow::anyhow!("App metadata does not contain an ID, title or entry point"))?;
    Ok(AppMetadata { id, title, icon })
}

pub fn load_emulator(filename: &str, bytes: Vec<u8>, platform: Box<dyn Platform>, options: Options) -> anyhow::Result<Box<dyn Emulator>> {
    if let Some((jar_name, jar)) = unwrap_jar(filename, &bytes) {
        return load_emulator(&jar_name, jar, platform, options);
    }
    let filename = filename.rsplit(['/', '\\']).next().unwrap();
    let lowercase_filename = filename.to_ascii_lowercase();
    let file_type = determine_file_type(filename, &bytes)?;
    Ok(match file_type {
        FileType::Ktf if lowercase_filename.ends_with(".zip") => Box::new(KtfEmulator::from_archive(platform, extract_zip(&bytes)?, options)?),
        FileType::Lgt if lowercase_filename.ends_with(".zip") => Box::new(LgtEmulator::from_archive(platform, extract_zip(&bytes)?, options)?),
        FileType::Skt if lowercase_filename.ends_with(".zip") => Box::new(SktEmulator::from_archive(platform, extract_zip(&bytes)?)?),
        FileType::Ktf => {
            let id = &filename[..filename.len() - 4];
            Box::new(KtfEmulator::from_jar(platform, filename, bytes, id, id, None, options)?)
        }
        FileType::Lgt => {
            let id = &filename[..filename.len() - 4];
            Box::new(LgtEmulator::from_jar(platform, filename, bytes, id, id, None, options)?)
        }
        FileType::Skt => {
            let id = &filename[..filename.len() - 4];
            Box::new(SktEmulator::from_jar(platform, filename, bytes, id)?)
        }
        FileType::J2me => Box::new(J2MEEmulator::from_jar(platform, filename, bytes)?),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    // The committed container of `draw_j2me.jar`: a zip whose one entry is that jar, nothing of a carrier's package.
    const WRAPPED: &[u8] = include_bytes!("../test_data/draw_j2me.zip");

    #[test]
    fn a_zip_that_only_wraps_one_jar_is_read_as_that_jar() {
        let jar = extract_zip(WRAPPED).unwrap().remove("draw_j2me.jar").unwrap();
        let read = |filename: &str, bytes: &[u8]| {
            let file_type = determine_file_type(filename, bytes).unwrap();
            let metadata = extract_app_metadata(filename, bytes, determine_file_type(filename, bytes).unwrap()).unwrap();
            (file_type.name(), metadata.id, metadata.title, metadata.icon)
        };
        let bare = read("draw_j2me.jar", &jar);
        assert_eq!(bare.0, "j2me");
        assert_eq!(read("download.zip", WRAPPED), bare);
        assert_eq!(read("DOWNLOAD.ZIP", WRAPPED), bare);

        // A carrier's package is still that carrier's.
        assert_eq!(
            determine_file_type("a.zip", include_bytes!("../test_data/helloworld_ktf.zip"))
                .unwrap()
                .name(),
            "ktf"
        );
        assert_eq!(
            determine_file_type("a.zip", include_bytes!("../test_data/helloworld_lgt.zip"))
                .unwrap()
                .name(),
            "lgt"
        );
    }

    // The boot branch (`load_emulator`'s `unwrap_jar`): without it the outer zip is handed to the J2ME loader as
    // the jar — "JAR manifest not found". Booted to its first frame, like `wie-j2me/tests/test_boot.rs` boots the jar.
    #[test]
    fn a_zip_that_only_wraps_one_jar_boots_as_that_jar() {
        use std::sync::atomic::Ordering;
        use wie_backend::Event;

        let platform = test_utils::TestPlatform::new();
        let (paints, redraw) = (platform.paint_counter(), platform.redraw_flag());
        let options = Options {
            enable_gdbserver: false,
            aot: None,
            profile: None,
        };
        let mut emulator = load_emulator("DOWNLOAD.ZIP", WRAPPED.to_vec(), Box::new(platform), options).unwrap();
        for _ in 0..10_000 {
            if paints.load(Ordering::SeqCst) > 0 {
                break;
            }
            emulator.tick().unwrap();
            if redraw.swap(false, Ordering::SeqCst) {
                emulator.handle_event(Event::Redraw);
            }
        }
        assert!(paints.load(Ordering::SeqCst) > 0, "the wrapped jar never composed a frame");
    }
}
