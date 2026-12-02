extern crate std; // XXX — as `extract_zip`

use alloc::{collections::BTreeMap, format, string::String, vec::Vec};
use std::io::{Cursor, Read};

use wie_util::{Result, WieError};
use zip::ZipArchive;

use crate::{reroot_at_marker, strip_common_wrapper_dir};

/// A zip as `extract_zip` sees it — the same names, re-rooted the same way — that inflates an entry
/// only when it is asked for. A loader that wants to know whether a jar holds `binary.mod`, or
/// wants its `client.bin`, inflated the whole jar for it: every image and class, twice or three
/// times per package between telling which game a file is and loading it (docs/report/0629).
pub struct ZipIndex<'a> {
    archive: ZipArchive<Cursor<&'a [u8]>>,
    // name as `extract_zip` gives it -> index in the archive
    entries: BTreeMap<String, usize>,
}

impl<'a> ZipIndex<'a> {
    pub fn new(zip: &'a [u8]) -> Result<Self> {
        let mut archive = ZipArchive::new(Cursor::new(zip)).map_err(|x| WieError::FatalError(format!("Invalid zip archive: {x}")))?;
        let entries: BTreeMap<String, usize> = (0..archive.len())
            .filter_map(|x| {
                let file = match archive.by_index_raw(x) {
                    Ok(file) => file,
                    Err(err) => return Some(Err(WieError::FatalError(format!("Failed to read zip entry {x}: {err}")))),
                };
                if !file.is_file() {
                    return None;
                }
                match file.name() {
                    Ok(name) => Some(Ok((name.into_owned(), x))),
                    Err(err) => Some(Err(WieError::FatalError(format!("Failed to read zip entry name {x}: {err}")))),
                }
            })
            .collect::<Result<_>>()?;

        Ok(Self {
            archive,
            entries: strip_common_wrapper_dir(reroot_at_marker(entries)),
        })
    }

    /// The names `extract_zip` returns, in its order.
    pub fn names(&self) -> impl Iterator<Item = &str> {
        self.entries.keys().map(String::as_str)
    }

    pub fn contains(&self, name: &str) -> bool {
        self.entries.contains_key(name)
    }

    /// The entry `extract_zip` returns under `name`; `None` if there is none or it does not inflate.
    pub fn read(&mut self, name: &str) -> Option<Vec<u8>> {
        let mut file = self.archive.by_index(*self.entries.get(name)?).ok()?;
        let mut data = Vec::new();
        file.read_to_end(&mut data).ok()?;

        Some(data)
    }
}

#[cfg(test)]
mod tests {
    extern crate std;

    use alloc::{vec, vec::Vec};
    use std::io::{Cursor, Write};

    use zip::{CompressionMethod, ZipWriter, write::SimpleFileOptions};

    use super::ZipIndex;
    use crate::extract_zip;

    fn zip_of(entries: &[(&str, &[u8])], method: CompressionMethod) -> Vec<u8> {
        let mut zip = ZipWriter::new(Cursor::new(Vec::new()));
        for (name, data) in entries {
            zip.start_file(*name, SimpleFileOptions::default().compression_method(method)).unwrap();
            zip.write_all(data).unwrap();
        }
        zip.finish().unwrap().into_inner()
    }

    #[test]
    fn the_index_holds_what_extract_zip_returns_under_the_same_names() {
        let shapes: &[&[(&str, &[u8])]] = &[
            // at the root, under one wrapper directory, and nested beside a stray file
            &[("__adf__", b"adf"), ("g.jar", b"jar"), ("P/save", b"save")],
            &[("game/app_info", b"info"), ("game/g.jar", b"jar"), ("game/P/save", b"save")],
            &[("shot.png", b"png"), ("g/g-wipi1.2/__adf__", b"adf"), ("g/g-wipi1.2/g.jar", b"jar")],
            // no marker at all (a jar): as stored
            &[("META-INF/MANIFEST.MF", b"manifest"), ("a/B.class", b"class"), ("binary.mod", b"mod")],
        ];
        for entries in shapes {
            for method in [CompressionMethod::Stored, CompressionMethod::Deflated] {
                let zip = zip_of(entries, method);
                let files = extract_zip(&zip).unwrap();
                let mut index = ZipIndex::new(&zip).unwrap();
                assert_eq!(index.names().collect::<Vec<_>>(), files.keys().collect::<Vec<_>>());
                for (name, data) in &files {
                    assert!(index.contains(name));
                    assert_eq!(index.read(name).as_ref(), Some(data), "{name}");
                }
                assert!(!index.contains("absent") && index.read("absent").is_none());
            }
        }
        assert!(ZipIndex::new(b"not a zip").is_err());
    }

    #[test]
    fn an_entry_that_does_not_inflate_is_missing_and_the_others_are_read() {
        // `extract_zip` gives up on the whole archive here; a loader that needs one entry of a jar
        // no longer depends on the rest of it inflating.
        let mut zip = zip_of(&[("a.txt", &[7; 64]), ("b.txt", b"fine")], CompressionMethod::Stored);
        let at = zip.windows(64).position(|window| window == [7; 64]).unwrap();
        zip[at] ^= 1; // the stored bytes no longer match the entry's CRC
        assert!(extract_zip(&zip).is_err());
        let mut index = ZipIndex::new(&zip).unwrap();
        assert_eq!(index.names().collect::<Vec<_>>(), vec!["a.txt", "b.txt"]);
        assert_eq!(index.read("a.txt"), None);
        assert_eq!(index.read("b.txt").as_deref(), Some(&b"fine"[..]));
    }
}
