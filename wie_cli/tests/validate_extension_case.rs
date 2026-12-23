//! `GAME.ZIP` runs as `GAME.zip` does, on the real `wie_validate` binary: the same committed fixture under a
//! lower-case, an upper-case and a mixed-case extension gives the same exit code, verdict, platform and LGT
//! compile model. The rule itself is `wie_identify::dispatch_name`; this holds that the loader asks it.
//! Committed fixtures only, copied to a scratch directory under the other names.

use std::{fs, path::Path, process::Command};

fn field(line: &str, key: &str) -> Option<String> {
    let rest = &line[line.find(&format!("\"{key}\":\""))? + key.len() + 4..];
    Some(rest[..rest.find('"')?].to_owned())
}

/// (exit code, result, platform, lgt_compile_model) of one run.
fn run(file: &Path) -> (Option<i32>, Option<String>, Option<String>, Option<String>) {
    let out = Command::new(env!("CARGO_BIN_EXE_wie_validate"))
        .args(["--timeout", "5"]) // the hello fixtures exit by themselves; the draw fixture paints within a second and never exits
        .arg(file)
        .env_remove("RUST_LOG")
        .env("WIE_AOT", "off") // the engine the browser ships, and no compile cache to clean up
        .output()
        .expect("wie_validate did not start");
    let line = String::from_utf8(out.stdout).unwrap();
    (
        out.status.code(),
        field(&line, "result"),
        field(&line, "platform"),
        field(&line, "lgt_compile_model"),
    )
}

#[test]
fn an_extension_in_any_case_runs_as_its_lower_case_spelling_test() {
    let fixture = |name: &str| fs::read(Path::new(env!("CARGO_MANIFEST_DIR")).join("../test_data").join(name)).unwrap();
    // A bare `*.jar` is git-ignored: the committed container of the draw fixture holds it as its one entry.
    let draw_jar = wie_backend::extract_zip(&fixture("draw_j2me.zip")).unwrap().into_values().next().unwrap();

    let dir = std::env::temp_dir().join(format!("wie_validate_extension_case_{}", std::process::id()));
    let _ = fs::remove_dir_all(&dir);
    let mut failures = Vec::new();
    for (stem, bytes, extension, platform) in [
        ("hello_ktf", fixture("helloworld_ktf.zip"), "zip", "ktf"),
        ("hello_lgt", fixture("helloworld_lgt.zip"), "zip", "lgt"),
        ("draw", draw_jar, "jar", "j2me"),
    ] {
        let run_as = |extension: &str| {
            // One directory per spelling: on a case-insensitive disk `a.zip` and `a.ZIP` are one file.
            let at = dir.join(format!("{stem}-{extension}"));
            fs::create_dir_all(&at).unwrap();
            let file = at.join(format!("{stem}.{extension}"));
            fs::write(&file, &bytes).unwrap();
            run(&file)
        };
        let lower = run_as(extension);
        if (lower.0, lower.1.as_deref(), lower.2.as_deref()) != (Some(0), Some("PASS"), Some(platform)) {
            failures.push(format!(
                "{stem}.{extension}: the lower-case run itself is not a PASS on {platform}: {lower:?}"
            ));
        }
        let mixed = format!("{}{}", extension[..1].to_uppercase(), &extension[1..]);
        for other in [extension.to_uppercase(), mixed] {
            let got = run_as(&other);
            if got != lower {
                failures.push(format!("{stem}.{other}: {got:?}, and .{extension} gives {lower:?}"));
            }
        }
    }
    let _ = fs::remove_dir_all(&dir);
    assert!(failures.is_empty(), "{}", failures.join("\n"));
}
