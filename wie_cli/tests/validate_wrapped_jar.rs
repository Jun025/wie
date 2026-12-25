//! A zip that only wraps one jar runs as that jar does, on the real `wie_validate` binary: the committed
//! draw fixture's jar zipped up five ways (at the root · two directories down · an upper-case extension ·
//! with a descriptor and a site's files · with macOS's forks) gives the exit code, verdict and platform of
//! the jar on its own. Two jars, and none, are refused as before. The rule is `wie_backend::wrapped_jar`
//! (its own test holds the names); this holds that the loader asks it and boots what it answers.
//! Committed fixtures only; the zips are written to a scratch directory.

use std::{fs, path::Path, process::Command};

fn field(line: &str, key: &str) -> Option<String> {
    let rest = &line[line.find(&format!("\"{key}\":\""))? + key.len() + 4..];
    Some(rest[..rest.find('"')?].to_owned())
}

/// (exit code, result, platform) of one run.
fn run(file: &Path) -> (Option<i32>, Option<String>, Option<String>) {
    let out = Command::new(env!("CARGO_BIN_EXE_wie_validate"))
        .args(["--timeout", "5"]) // the draw fixture paints within a second and never exits
        .arg(file)
        .env_remove("RUST_LOG")
        .env("WIE_AOT", "off") // the engine the browser ships, and no compile cache to clean up
        .output()
        .expect("wie_validate did not start");
    let line = String::from_utf8(out.stdout).unwrap();
    (out.status.code(), field(&line, "result"), field(&line, "platform"))
}

/// A zip of stored entries. Hand-written: this crate has no zip writer, and a manifest change for one test is not worth it.
fn stored_zip(entries: &[(&str, &[u8])]) -> Vec<u8> {
    fn crc32(data: &[u8]) -> u32 {
        !data.iter().fold(!0u32, |crc, &byte| {
            (0..8).fold(crc ^ byte as u32, |crc, _| (crc >> 1) ^ (0xedb8_8320 & 0u32.wrapping_sub(crc & 1)))
        })
    }
    let (mut body, mut directory) = (Vec::new(), Vec::new());
    for (name, data) in entries {
        // version · flags · method (stored) · time · date, then crc · both sizes · name length · extra length
        let mut fields = vec![20, 0, 0, 0, 0, 0, 0, 0, 0, 0];
        fields.extend(crc32(data).to_le_bytes());
        fields.extend([data.len() as u32; 2].iter().flat_map(|size| size.to_le_bytes()));
        fields.extend((name.len() as u16).to_le_bytes());
        fields.extend([0, 0]);
        let offset = body.len() as u32;
        body.extend(b"PK\x03\x04");
        body.extend(&fields);
        body.extend(name.as_bytes());
        body.extend(*data);
        directory.extend(b"PK\x01\x02\x14\x00");
        directory.extend(&fields);
        directory.extend([0; 10]); // comment length · disk · internal and external attributes
        directory.extend(offset.to_le_bytes());
        directory.extend(name.as_bytes());
    }
    let count = (entries.len() as u16).to_le_bytes();
    let mut end = b"PK\x05\x06\0\0\0\0".to_vec();
    end.extend([count, count].concat());
    end.extend((directory.len() as u32).to_le_bytes());
    end.extend((body.len() as u32).to_le_bytes());
    end.extend([0, 0]);
    [body, directory, end].concat()
}

#[test]
fn a_zip_that_only_wraps_one_jar_runs_as_that_jar_test() {
    let fixture = fs::read(Path::new(env!("CARGO_MANIFEST_DIR")).join("../test_data/draw_j2me.zip")).unwrap();
    // A bare `*.jar` is git-ignored: the committed container of the draw fixture holds it as its one entry.
    let jar = wie_backend::extract_zip(&fixture).unwrap().into_values().next().unwrap();
    let jar = jar.as_slice();

    let dir = std::env::temp_dir().join(format!("wie_validate_wrapped_jar_{}", std::process::id()));
    let _ = fs::remove_dir_all(&dir);
    fs::create_dir_all(&dir).unwrap();
    let run_as = |name: &str, bytes: &[u8]| {
        let file = dir.join(name);
        fs::write(&file, bytes).unwrap();
        run(&file)
    };

    let bare = run_as("draw.jar", jar);
    let mut failures = Vec::new();
    if (bare.0, bare.1.as_deref(), bare.2.as_deref()) != (Some(0), Some("PASS"), Some("j2me")) {
        failures.push(format!("the jar on its own is not a PASS on j2me: {bare:?}"));
    }
    let wrappings: [(&str, &[(&str, &[u8])]); 5] = [
        ("root.zip", &[("draw.jar", jar)]),
        ("deep.zip", &[("a/b/draw.jar", jar), ("readme.txt", b"x")]),
        ("upper.ZIP", &[("DRAW.JAR", jar)]),
        (
            "site.zip",
            &[
                ("draw.jad", b"MIDlet-Name: draw\n"),
                ("draw.jar", jar),
                ("list.idx", b"x"),
                ("save.db", b"x"),
            ],
        ),
        (
            "forks.zip",
            &[("__MACOSX/._draw.jar", b"fork"), ("._draw.jar", b"fork"), ("draw.jar", jar)],
        ),
    ];
    for (name, entries) in wrappings {
        let got = run_as(name, &stored_zip(entries));
        if got != bare {
            failures.push(format!("{name}: {got:?}, and the jar on its own gives {bare:?}"));
        }
    }
    // Nothing says which of two jars is the game, and a zip with none has nothing to run: refused, unnamed.
    let refusals: [(&str, &[(&str, &[u8])]); 2] = [
        ("two.zip", &[("a.jar", jar), ("b.jar", jar)]),
        ("none.zip", &[("draw.jad", b"MIDlet-Name: draw\n"), ("readme.txt", b"x")]),
    ];
    for (name, entries) in refusals {
        let got = run_as(name, &stored_zip(entries));
        if (got.0, got.1.as_deref(), got.2.as_deref()) != (Some(1), Some("FAIL"), Some("unknown")) {
            failures.push(format!("{name}: {got:?}, and it was refused as an unknown archive before"));
        }
    }
    let _ = fs::remove_dir_all(&dir);
    assert!(failures.is_empty(), "{}", failures.join("\n"));
}
