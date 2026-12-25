//! Which game a file is, without booting it.
//!
//! The engine's per-title tables recognise a build by the MD5 of the jar it runs
//! (`docs/contracts/runtime-adjustments.tsv`); the shell recognised a file by the sha256 of the whole
//! archive, so the same game zipped again was a stranger to it. [`identify`] gives both one unit.
//! It is the only place the key is computed: `compat.json`'s `contentKey` comes from the
//! `wie_identify` binary and the browser's `identify()` export is this function.
#![no_std]
extern crate alloc;

use alloc::{
    format,
    string::{String, ToString},
};

use wie_backend::{extract_zip, wrapped_jar};
use wie_ktf::KtfEmulator;
use wie_lgt::{LgtEmulator, detect_compile_model, detect_jar_compile_model};
use wie_skt::SktEmulator;

pub struct Identity {
    /// The loader that takes the file: "KTF" / "LGT" / "SKT" / "J2ME".
    pub platform: &'static str,
    /// LGT only: "clet" / "aot-java".
    pub model: Option<&'static str>,
    /// `zip:<md5>` — the jar the loader runs out of a carrier's package — or `jar:<md5>`, a jar uploaded
    /// on its own or zipped up with nothing of a package around it (`wrapped_jar`: the same key either
    /// way, it is the same boot). `None` when the package holds no such jar (it cannot boot either).
    ///
    /// Everything else in an archive is left out on purpose: the wrapping (entry order, compression,
    /// timestamps, wrapper directories — `extract_zip` already sees through those), the descriptor,
    /// and the previous owner's saves and settings. Measured over the 429 corpus rows
    /// (docs/report/0567): 21 groups share a jar, none of them splits on support status, and only 8
    /// would survive hashing every file. The two containers never share a key, because a bare jar
    /// boots without its descriptor and outside every `from_archive` table.
    pub content_key: Option<String>,
}

/// The file name as [`identify`] and the hosts' loaders read it: an extension they pick a container by
/// (zip · jar · jad) in lower case, everything else as given — `GAME.ZIP` is `GAME.zip` to all of them.
/// The one place that rule is written: `identify`, the browser constructor (`wie_featurephone`) and
/// `wie_validate` each start here, so a name one of them takes the others take, and a bare `GAME.JAR` is
/// mounted — and keeps its saves — under the name `GAME.jar` is. A name already in lower case comes back
/// as it went in; the file itself is never renamed.
pub fn dispatch_name(filename: &str) -> String {
    match filename.len().checked_sub(3).and_then(|at| filename.split_at_checked(at)) {
        Some((stem, extension)) if ["zip", "jar", "jad"].iter().any(|known| extension.eq_ignore_ascii_case(known)) => {
            format!("{stem}{}", extension.to_ascii_lowercase())
        }
        _ => filename.to_string(),
    }
}

/// `None` = no loader takes this file. Same dispatch order as the hosts' loaders, on the same name ([`dispatch_name`]).
///
/// A zip is asked for the three carrier packages first, in that order. Only one that is none of them is
/// asked for the one jar it wraps (`wie_backend::wrapped_jar`), and that jar is answered as it is on its
/// own — its descriptor and whatever else was zipped with it are not read. Two jars or none: `None`.
pub fn identify(filename: &str, data: &[u8]) -> Option<Identity> {
    let filename = &dispatch_name(filename);
    if filename.ends_with("zip") {
        let files = extract_zip(data).ok()?;
        let (platform, jar) = if KtfEmulator::loadable_archive(&files) {
            ("KTF", KtfEmulator::archive_jar(&files))
        } else if LgtEmulator::loadable_archive(&files) {
            ("LGT", LgtEmulator::archive_jar(&files))
        } else if SktEmulator::loadable_archive(&files) {
            ("SKT", SktEmulator::archive_jar(&files))
        } else {
            return wrapped_jar(&files).map(|(_, jar)| identify_jar(jar));
        };
        let model = if platform == "LGT" { detect_compile_model(&files) } else { None };

        Some(Identity {
            platform,
            model: model.map(|x| x.as_str()),
            content_key: jar.map(|jar| content_key("zip", jar)),
        })
    } else if filename.ends_with("jar") {
        Some(identify_jar(data))
    } else {
        None
    }
}

fn identify_jar(data: &[u8]) -> Identity {
    let (platform, model) = if KtfEmulator::loadable_jar(data) {
        ("KTF", None)
    } else if LgtEmulator::loadable_jar(data) {
        ("LGT", detect_jar_compile_model(data))
    } else if SktEmulator::loadable_jar(data) {
        ("SKT", None)
    } else {
        ("J2ME", None)
    };

    Identity {
        platform,
        model: model.map(|x| x.as_str()),
        content_key: Some(content_key("jar", data)),
    }
}

// ponytail: MD5 because it is the engine tables' own key, so the ledger and this agree by
// construction. Matching a listed game needs a second preimage, which MD5 still withstands; move
// to a longer hash together with the tables if they ever move.
fn content_key(container: &str, jar: &[u8]) -> String {
    format!("{container}:{:x}", md5::compute(jar))
}

#[cfg(test)]
mod tests {
    extern crate std;

    use alloc::{collections::BTreeMap, format, string::String, vec::Vec};
    use std::io::{Cursor, Write};

    use wie_backend::extract_zip;
    use zip::{CompressionMethod, ZipWriter, write::SimpleFileOptions};

    use super::{dispatch_name, identify};

    const KTF: &[u8] = include_bytes!("../../test_data/helloworld_ktf.zip");
    const LGT: &[u8] = include_bytes!("../../test_data/helloworld_lgt.zip");
    // The committed container of `draw_j2me.jar` (a bare `*.jar` is git-ignored): the jar is its one entry.
    const J2ME: &[u8] = include_bytes!("../../test_data/draw_j2me.zip");

    fn md5_of(data: &[u8]) -> String {
        format!("{:x}", md5::compute(data))
    }

    fn the_jar(files: &BTreeMap<String, Vec<u8>>) -> &Vec<u8> {
        let mut jars = files.iter().filter(|(name, _)| name.ends_with(".jar"));
        let jar = jars.next().unwrap().1;
        assert!(jars.next().is_none(), "the fixture holds one jar");
        jar
    }

    fn zip_of<'a>(entries: impl Iterator<Item = (String, &'a [u8])>, method: CompressionMethod) -> Vec<u8> {
        let mut zip = ZipWriter::new(Cursor::new(Vec::new()));
        for (name, data) in entries {
            zip.start_file(name, SimpleFileOptions::default().compression_method(method)).unwrap();
            zip.write_all(data).unwrap();
        }
        zip.finish().unwrap().into_inner()
    }

    fn key(filename: &str, data: &[u8]) -> Option<String> {
        identify(filename, data).unwrap().content_key
    }

    #[test]
    fn the_key_is_the_md5_of_the_jar_the_loader_runs() {
        let ktf = identify("a.zip", KTF).unwrap();
        assert_eq!((ktf.platform, ktf.model), ("KTF", None));
        assert_eq!(ktf.content_key, Some(format!("zip:{}", md5_of(the_jar(&extract_zip(KTF).unwrap())))));

        let lgt = identify("a.zip", LGT).unwrap();
        assert_eq!((lgt.platform, lgt.model), ("LGT", Some("clet")));
        assert_eq!(lgt.content_key, Some(format!("zip:{}", md5_of(the_jar(&extract_zip(LGT).unwrap())))));

        let jar = the_jar(&extract_zip(J2ME).unwrap()).clone();
        let j2me = identify("a.jar", &jar).unwrap();
        assert_eq!((j2me.platform, j2me.model), ("J2ME", None));
        assert_eq!(j2me.content_key, Some(format!("jar:{}", md5_of(&jar))));

        // The same LGT jar on its own: the same model, read out of the jar itself.
        let jar = the_jar(&extract_zip(LGT).unwrap()).clone();
        let lgt = identify("a.jar", &jar).unwrap();
        assert_eq!((lgt.platform, lgt.model), ("LGT", Some("clet")));
        assert_eq!(lgt.content_key, Some(format!("jar:{}", md5_of(&jar))));
    }

    #[test]
    fn the_wrapping_and_the_owner_files_do_not_move_the_key_and_one_jar_byte_does() {
        let files = extract_zip(KTF).unwrap();
        let original = key("a.zip", KTF);

        // Another order, another compression, inside two wrapper directories.
        let rewrapped = zip_of(
            files.iter().rev().map(|(name, data)| (format!("dump/game/{name}"), data.as_slice())),
            CompressionMethod::Deflated,
        );
        assert_ne!(rewrapped, KTF);
        assert_eq!(key("b.zip", &rewrapped), original);

        // Another owner's phone: a save the fixture does not have.
        let other_dump = zip_of(
            files
                .iter()
                .map(|(name, data)| (name.clone(), data.as_slice()))
                .chain([("P/save.dat".into(), &b"owner"[..])]),
            CompressionMethod::Stored,
        );
        assert_eq!(key("c.zip", &other_dump), original);

        let mut patched = files.clone();
        *patched.iter_mut().find(|(name, _)| name.ends_with(".jar")).unwrap().1.last_mut().unwrap() ^= 1;
        let patched = zip_of(
            patched.iter().map(|(name, data)| (name.clone(), data.as_slice())),
            CompressionMethod::Stored,
        );
        assert_ne!(key("d.zip", &patched), original);
    }

    #[test]
    fn a_bare_jar_never_shares_a_key_with_its_archive() {
        let jar = the_jar(&extract_zip(KTF).unwrap()).clone();
        assert_eq!(key("a.zip", KTF), Some(format!("zip:{}", md5_of(&jar))));
        assert_eq!(key("a.jar", &jar), Some(format!("jar:{}", md5_of(&jar))));
    }

    #[test]
    fn skt_archives_and_files_no_loader_takes() {
        let skt = zip_of(
            [("g.msd".into(), &b"MIDlet-Name: g\n"[..]), ("g.jar".into(), &b"jar"[..])].into_iter(),
            CompressionMethod::Stored,
        );
        let skt = identify("a.zip", &skt).unwrap();
        assert_eq!(
            (skt.platform, skt.model, skt.content_key),
            ("SKT", None, Some(format!("zip:{}", md5_of(b"jar"))))
        );

        // A descriptor whose jar is not in the archive: recognised, and no key.
        let no_jar = zip_of([("__adf__".into(), &b"AID:A1\n"[..])].into_iter(), CompressionMethod::Stored);
        let no_jar = identify("a.zip", &no_jar).unwrap();
        assert_eq!((no_jar.platform, no_jar.content_key), ("KTF", None));

        let stray = zip_of([("readme.txt".into(), &b"x"[..])].into_iter(), CompressionMethod::Stored);
        assert!(identify("a.zip", &stray).is_none());
        assert!(identify("a.zip", b"not a zip").is_none());
        assert!(identify("a.jad", b"MIDlet-Name: g\n").is_none());
    }

    // A jar zipped up with nothing of a carrier's package around it — how a download hands over a jar and
    // its descriptor — is that jar: the answer the jar gets on its own, key included.
    #[test]
    fn a_zip_that_only_wraps_one_jar_answers_as_that_jar() {
        type Entries<'a> = &'a [(&'a str, &'a [u8])];
        let answer = |filename: &str, data: &[u8]| identify(filename, data).map(|x| (x.platform, x.model, x.content_key));
        let wrap = |entries: Entries| zip_of(entries.iter().map(|&(name, data)| (name.into(), data)), CompressionMethod::Deflated);

        let j2me = the_jar(&extract_zip(J2ME).unwrap()).clone();
        let lgt = the_jar(&extract_zip(LGT).unwrap()).clone();
        for (jar, platform, model) in [(j2me.as_slice(), "J2ME", None), (lgt.as_slice(), "LGT", Some("clet"))] {
            let bare = answer("g.jar", jar);
            assert_eq!(bare, Some((platform, model, Some(format!("jar:{}", md5_of(jar))))));

            let wrappings: [(&str, Entries); 5] = [
                ("at the root", &[("g.jar", jar)]),
                ("two directories down, beside a file", &[("a/b/g.jar", jar), ("readme.txt", b"x")]),
                ("an upper-case extension", &[("G.JAR", jar)]),
                (
                    "with its descriptor and the site's files",
                    &[("g.jad", b"MIDlet-Name: g\n"), ("g.jar", jar), ("list.idx", b"x"), ("save.db", b"x")],
                ),
                (
                    "with macOS's forks",
                    &[("__MACOSX/._g.jar", b"fork"), ("._g.jar", b"fork"), ("g.jar", jar)],
                ),
            ];
            for (what, entries) in wrappings {
                assert_eq!(answer("a.zip", &wrap(entries)), bare, "{platform}, {what}");
                assert_eq!(answer("A.ZIP", &wrap(entries)), bare, "{platform}, {what}, A.ZIP");
            }
            // Two jars: nothing says which one is the game.
            assert_eq!(answer("a.zip", &wrap(&[("a.jar", jar), ("b.jar", jar)])), None, "{platform}");
        }
        // No jar: nothing to run.
        assert_eq!(answer("a.zip", &wrap(&[("g.jad", b"MIDlet-Name: g\n"), ("readme.txt", b"x")])), None);

        // A carrier's package stays that carrier's, keyed as a package — one jar in it or not.
        for (package, platform) in [(KTF, "KTF"), (LGT, "LGT")] {
            let (jar, package) = (the_jar(&extract_zip(package).unwrap()).clone(), identify("a.zip", package).unwrap());
            assert_eq!((package.platform, package.content_key), (platform, Some(format!("zip:{}", md5_of(&jar)))));
        }
        let skt = wrap(&[("g.msd", b"MIDlet-Name: g\n"), ("g.jar", j2me.as_slice())]);
        assert_eq!(answer("a.zip", &skt), Some(("SKT", None, Some(format!("zip:{}", md5_of(&j2me))))));
    }

    // `GAME.ZIP` is the same file as `GAME.zip`: every spelling of the extension gets the lower-case answer.
    #[test]
    fn the_extension_is_read_whatever_its_case() {
        let answer = |filename: &str, data: &[u8]| identify(filename, data).map(|x| (x.platform, x.model, x.content_key));

        for upper in ["a.ZIP", "a.Zip", "a.zIp"] {
            assert_eq!(answer(upper, KTF), answer("a.zip", KTF), "{upper}");
            assert_eq!(answer(upper, LGT), answer("a.zip", LGT), "{upper}");
        }
        assert_eq!(answer("a.ZIP", KTF).unwrap().0, "KTF");

        let j2me = the_jar(&extract_zip(J2ME).unwrap()).clone();
        let lgt = the_jar(&extract_zip(LGT).unwrap()).clone();
        for upper in ["a.JAR", "a.Jar", "a.jaR"] {
            assert_eq!(answer(upper, &j2me), answer("a.jar", &j2me), "{upper}");
            assert_eq!(answer(upper, &lgt), answer("a.jar", &lgt), "{upper}");
        }
        assert_eq!(answer("a.JAR", &lgt).unwrap().0, "LGT");

        // A descriptor is still no loader's file, and the container still comes from the name: a zip called `.JAR` is read as a jar.
        assert_eq!(answer("a.JAD", b"MIDlet-Name: g\n"), None);
        assert_eq!(answer("a.JAR", KTF), answer("a.jar", KTF));
    }

    #[test]
    fn only_a_known_extension_is_lowered_and_nothing_else_of_the_name() {
        for (given, read) in [
            ("GAME.ZIP", "GAME.zip"),
            ("dir/Game.Jar", "dir/Game.jar"),
            ("게임.JAD", "게임.jad"),
            ("GAME.jar", "GAME.jar"),
            ("GAME.TXT", "GAME.TXT"),
            ("GAME.ZIP.bak", "GAME.ZIP.bak"),
            ("ZIP", "zip"), // no dot is asked for, as before: the loaders test the last three letters
            ("ab", "ab"),
            ("", ""),
            ("게", "게"), // three bytes, one letter
            ("a게임", "a게임"),
        ] {
            assert_eq!(dispatch_name(given), read, "{given}");
        }
    }

    // Hand-made archives with more than one jar: the corpus barely has any (2 of 429 rows, both SKT),
    // and files from outside it are what the key is for. Each carrier's `from_archive` reads the same
    // entry its `archive_jar` does, so the jar asserted here is the jar the loader runs.
    #[test]
    fn with_several_jars_the_key_is_the_one_the_loader_runs() {
        fn archive(entries: &[(&str, &[u8])]) -> Vec<u8> {
            zip_of(entries.iter().map(|&(name, data)| (name.into(), data)), CompressionMethod::Stored)
        }
        let zip_key = |jar: &[u8]| Some(format!("zip:{}", md5_of(jar)));

        // KTF: `<AID>.jar` wins, wherever it sorts.
        let ktf = archive(&[("__adf__", b"AID:B\n"), ("A.jar", b"jar a"), ("B.jar", b"jar b")]);
        assert_eq!(key("a.zip", &ktf), zip_key(b"jar b"));
        // KTF: no `<AID>.jar` and a single jar — that jar.
        let ktf = archive(&[("__adf__", b"AID:B\n"), ("A.jar", b"jar a")]);
        assert_eq!(key("a.zip", &ktf), zip_key(b"jar a"));
        // KTF: no `<AID>.jar` and two jars — the loader runs neither, so there is no key.
        let ktf = archive(&[("__adf__", b"AID:C\n"), ("A.jar", b"jar a"), ("B.jar", b"jar b")]);
        let ktf = identify("a.zip", &ktf).unwrap();
        assert_eq!((ktf.platform, ktf.content_key), ("KTF", None));
        // KTF: the loader mounts `P/` and `p/` at the root, so `<AID>.jar` in there is the jar it runs —
        // the key of the same game with the jar at the root, whatever other jar sits beside it.
        let files = extract_zip(KTF).unwrap();
        let (adf, jar) = (files["__adf__"].as_slice(), the_jar(&files).as_slice());
        for (body, other) in [("P/00000000.jar", "P/other.jar"), ("p/00000000.jar", "other.jar")] {
            let moved = archive(&[("__adf__", adf), (body, jar), (other, b"x")]);
            assert_eq!((key("a.zip", &moved), body), (key("a.zip", KTF), body));
        }
        // KTF: a jar in any other directory is not mounted there, and a second jar leaves no only one.
        let ktf = archive(&[("__adf__", adf), ("Q/00000000.jar", jar), ("other.jar", b"x")]);
        assert_eq!(key("a.zip", &ktf), None);

        // SKT: the jar named after the descriptor — neither the first nor the last.
        let skt = archive(&[
            ("a.jar", b"jar a"),
            ("g.msd", b"MIDlet-Name: g\n"),
            ("g.jar", b"jar g"),
            ("z.jar", b"jar z"),
        ]);
        assert_eq!(key("a.zip", &skt), zip_key(b"jar g"));

        // LGT: the first jar that holds `binary.mod`, past one that does not.
        let without = archive(&[("res.dat", b"x")]);
        let with = archive(&[("binary.mod", b"x")]);
        let lgt = archive(&[("app_info", b"AID:A1\n"), ("a.jar", &without), ("b.jar", &with)]);
        let lgt = identify("a.zip", &lgt).unwrap();
        assert_eq!((lgt.platform, lgt.content_key), ("LGT", zip_key(&with)));
    }
}
