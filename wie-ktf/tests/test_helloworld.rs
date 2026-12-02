use std::{
    collections::BTreeMap,
    io::{Cursor, Write},
    sync::Arc,
    sync::{
        Mutex,
        atomic::{AtomicBool, Ordering},
    },
};

use futures::FutureExt;
use zip::{ZipWriter, write::SimpleFileOptions};

use test_utils::{TestNativeExecutor, TestPlatform, TestPlatformEvent};
use wie_backend::{Emulator, Options, extract_zip};
use wie_ktf::{KtfEmulator, dump_image};
use wie_util::{Result, WieError};

#[test]
pub fn test_helloworld() -> Result<()> {
    let executor = TestNativeExecutor::new();
    let executed = executor.executed.clone();

    for aot in [None, Some(Box::new(executor) as _)] {
        let stdout = Arc::new(Mutex::new(Vec::new()));
        let exited = Arc::new(AtomicBool::new(false));

        let stdout_clone = stdout.clone();
        let exited_clone = exited.clone();
        let event_handler = move |event| match event {
            TestPlatformEvent::Stdout(buf) => {
                stdout_clone.lock().unwrap().extend(buf);
            }
            TestPlatformEvent::Exit => {
                exited_clone.store(true, Ordering::SeqCst);
            }
        };

        let platform = Box::new(TestPlatform::with_event_handler(event_handler));

        let archive = extract_zip(include_bytes!("data/helloworld_ktf.zip"))?;
        assert_eq!(KtfEmulator::archive_id(&archive).as_deref(), Some("PD000000"));
        let mut emulator = KtfEmulator::from_archive(
            platform,
            archive,
            Options {
                enable_gdbserver: false,
                aot,
                profile: None,
            },
        )?;

        while !exited.load(Ordering::SeqCst) {
            emulator.tick()?;
        }

        let stdout_str = String::from_utf8(stdout.lock().unwrap().clone()).unwrap();
        assert_eq!(stdout_str, "Hello, world!");
    }

    assert!(executed.load(Ordering::Relaxed), "hello-world must execute native instructions");

    Ok(())
}

#[test]
fn test_unsupported_client_header() -> Result<()> {
    fn zip_files(files: &BTreeMap<String, Vec<u8>>) -> Vec<u8> {
        let mut zip = ZipWriter::new(Cursor::new(Vec::new()));
        for (name, data) in files {
            zip.start_file(name, SimpleFileOptions::default()).unwrap();
            zip.write_all(data).unwrap();
        }
        zip.finish().unwrap().into_inner()
    }

    for header in [
        &[0x28, 0, 0, 0, 0x1c, 0x1b, 0, 0, 0, 0, 0, 0][..],
        &[0x04, 0xe0, 0xc0, 0x46, 0x24, 0x02, 0x04, 0x20, 0x01, 0x00, 0x02],
        &[],
    ] {
        let mut archive = extract_zip(include_bytes!("data/helloworld_ktf.zip"))?;
        let mut jar = extract_zip(&archive["00000000.jar"])?;
        *jar.get_mut("client.bin12").unwrap() = header.to_vec();
        let jar = zip_files(&jar);
        assert!(KtfEmulator::loadable_jar(&jar));
        archive.insert("00000000.jar".into(), jar.clone());

        let result = KtfEmulator::from_jar(
            Box::new(TestPlatform::new()),
            "00000000.jar",
            jar,
            "",
            "",
            None,
            Options {
                enable_gdbserver: false,
                aot: None,
                profile: None,
            },
        );
        assert!(matches!(result, Err(WieError::FatalError(message)) if message == "Unsupported KTF client.bin format"));

        let zip = zip_files(&archive);
        let result = KtfEmulator::from_archive(
            Box::new(TestPlatform::new()),
            archive,
            Options {
                enable_gdbserver: false,
                aot: None,
                profile: None,
            },
        );
        assert!(matches!(result, Err(WieError::FatalError(message)) if message == "Unsupported KTF client.bin format"));

        let result = dump_image(&zip)
            .now_or_never()
            .expect("unsupported images must fail before native execution");
        assert!(matches!(result, Err(WieError::FatalError(message)) if message == "Unsupported KTF client.bin format"));
    }

    Ok(())
}

// The class loader lists the jar and takes client.bin without the JVM. A jar it cannot list is still
// the title's error, reported from the start task in `JarFile`'s words — not a constructor failure.
#[test]
fn test_unlistable_jar_reports_from_the_start_task() -> Result<()> {
    let mut no_client_bin = ZipWriter::new(Cursor::new(Vec::new()));
    no_client_bin.start_file("a/Clet.class", SimpleFileOptions::default()).unwrap();
    no_client_bin.write_all(b"class").unwrap();

    for (jar, expected) in [
        (Some(b"odcf, an OMA DRM container".to_vec()), "java.util.zip.ZipException"),
        (Some(no_client_bin.finish().unwrap().into_inner()), "client.bin not found"),
        (None, "java.io.FileNotFoundException"),
    ] {
        let mut archive = extract_zip(include_bytes!("data/helloworld_ktf.zip"))?;
        match jar {
            Some(jar) => archive.insert("00000000.jar".into(), jar),
            None => archive.remove("00000000.jar"),
        };
        let options = Options {
            enable_gdbserver: false,
            aot: None,
            profile: None,
        };
        let mut emulator = KtfEmulator::from_archive(Box::new(TestPlatform::new()), archive, options)?;

        let error = (0..100).find_map(|_| emulator.tick().err()).expect("the start task must fail");
        assert!(error.to_string().contains(expected), "{expected}: {error}");
    }

    Ok(())
}

// Three KTF titles ship their source `Clet.class` beside the client.bin that holds the same class.
// `KtfJvmSupport::init` gives the loader the jar's `.class` names so that client.bin wins; with that
// set empty the parent loads the jar's entry instead — which here is not even a class.
#[test]
fn test_class_shipped_beside_client_bin_boots_from_client_bin() -> Result<()> {
    let mut archive = extract_zip(include_bytes!("data/helloworld_ktf.zip"))?;
    let mut jar = ZipWriter::new(Cursor::new(Vec::new()));
    let shipped = ("Clet.class".to_string(), b"the source build, not the one the handset runs".to_vec());
    for (name, data) in extract_zip(&archive["00000000.jar"])?.into_iter().chain([shipped]) {
        jar.start_file(name, SimpleFileOptions::default()).unwrap();
        jar.write_all(&data).unwrap();
    }
    archive.insert("00000000.jar".into(), jar.finish().unwrap().into_inner());

    let stdout = Arc::new(Mutex::new(Vec::new()));
    let stdout_clone = stdout.clone();
    let platform = TestPlatform::with_event_handler(move |event| {
        if let TestPlatformEvent::Stdout(buf) = event {
            stdout_clone.lock().unwrap().extend(buf);
        }
    });
    let options = Options {
        enable_gdbserver: false,
        aot: None,
        profile: None,
    };
    let mut emulator = KtfEmulator::from_archive(Box::new(platform), archive, options)?;

    for _ in 0..100 {
        emulator.tick()?;
    }
    assert_eq!(String::from_utf8(stdout.lock().unwrap().clone()).unwrap(), "Hello, world!");

    Ok(())
}
