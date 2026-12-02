extern crate std; // XXX — as `extract_zip`

use alloc::{collections::BTreeMap, format, string::String, sync::Arc, vec::Vec};
use std::io::{self, Cursor, Read, Seek, SeekFrom};

use wie_util::{Result, WieError};
use zip::{ZipArchive, read::ZipArchiveMetadata};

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

/// A zip's central directory, read once, for an archive the caller hands over a piece at a time:
/// `read_at(offset, buffer)` fills `buffer` from the archive's bytes at `offset` and says whether it could.
/// `java.util.zip.ZipFile` keeps its archive in a Java `byte[]` and the pin's `getEntry` and
/// `getInputStream` each parsed the directory again — three parses a resource, 12 to 30% of the CPU an
/// LGT title with a large jar spends to its first frame (docs/report/0636).
/// Entries are found by the exact name they are stored under, as `ZipArchive::by_name` does: nothing is re-rooted.
pub struct ZipDirectory {
    metadata: Arc<ZipArchiveMetadata>,
    len: u64,
}

impl ZipDirectory {
    /// `None` where `ZipArchive::new` refuses the archive.
    pub fn new(len: u64, read_at: &dyn Fn(usize, &mut [u8]) -> bool) -> Option<Self> {
        let metadata = ZipArchive::new(Bytes { read_at, len, position: 0 }).ok()?.metadata();

        Some(Self { metadata, len })
    }

    /// How long the archive this directory was read from is.
    pub fn archive_len(&self) -> u64 {
        self.len
    }

    /// The entry names in the order the archive lists them — the order `java.util.zip.ZipFile.entries()`
    /// gives. `None` if one does not decode.
    pub fn names(&self, read_at: &dyn Fn(usize, &mut [u8]) -> bool) -> Option<Vec<String>> {
        self.archive(read_at)
            .file_names()
            .map(|name| name.ok().map(|name| name.into_owned()))
            .collect()
    }

    /// The uncompressed size the entry `name` declares; `None` if `by_name` finds none.
    pub fn size(&self, name: &str, read_at: &dyn Fn(usize, &mut [u8]) -> bool) -> Option<u64> {
        self.archive(read_at).by_name(name).ok().map(|file| file.size())
    }

    /// The entry `name`, inflated. `None` if `by_name` finds none, `Some(None)` if its data does not read.
    pub fn read(&self, name: &str, read_at: &dyn Fn(usize, &mut [u8]) -> bool) -> Option<Option<Vec<u8>>> {
        let mut archive = self.archive(read_at);
        let mut file = archive.by_name(name).ok()?;
        let mut data = Vec::new();

        Some(file.read_to_end(&mut data).ok().map(|_| data))
    }

    fn archive<'a>(&self, read_at: &'a dyn Fn(usize, &mut [u8]) -> bool) -> ZipArchive<Bytes<'a>> {
        let reader = Bytes {
            read_at,
            len: self.len,
            position: 0,
        };
        // SAFETY: not a memory contract — `unsafe` marks that the metadata must be of the bytes the
        // reader gives. The caller's side of that: `read_at` reads the archive `new` was given.
        unsafe { ZipArchive::unsafe_new_with_metadata(reader, self.metadata.clone()) }
    }
}

// As the pin's `ZipDataReader` over the same array (rustjava-runtime `zip_file.rs`).
struct Bytes<'a> {
    read_at: &'a dyn Fn(usize, &mut [u8]) -> bool,
    len: u64,
    position: u64,
}

impl Read for Bytes<'_> {
    fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
        let count = buf.len().min(self.len.saturating_sub(self.position) as usize);
        // A corrupt archive can point past the end: nothing is asked of the bytes there.
        if count == 0 {
            return Ok(0);
        }
        if !(self.read_at)(self.position as usize, &mut buf[..count]) {
            return Err(io::Error::other("zip data read failed"));
        }
        self.position += count as u64;

        Ok(count)
    }
}

impl Seek for Bytes<'_> {
    fn seek(&mut self, pos: SeekFrom) -> io::Result<u64> {
        let position = match pos {
            SeekFrom::Start(offset) => Some(offset),
            SeekFrom::End(offset) => self.len.checked_add_signed(offset),
            SeekFrom::Current(offset) => self.position.checked_add_signed(offset),
        };
        self.position = position.ok_or_else(|| io::Error::new(io::ErrorKind::InvalidInput, "seek before start of zip data"))?;

        Ok(self.position)
    }
}

#[cfg(test)]
mod tests {
    extern crate std;

    use alloc::{vec, vec::Vec};
    use std::io::{Cursor, Read, Write};

    use zip::{CompressionMethod, ZipArchive, ZipWriter, write::SimpleFileOptions};

    use super::{ZipDirectory, ZipIndex};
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

    // What `java.util.zip.ZipFile` asked of a fresh `ZipArchive` per call, asked of one directory.
    #[test]
    fn a_directory_answers_as_a_fresh_archive_does_and_is_read_once() {
        for method in [CompressionMethod::Stored, CompressionMethod::Deflated] {
            let mut zip = zip_of(&[("binary.mod", b"mod"), ("a/B.class", &[3; 300]), ("empty", b"")], method);
            let directory = {
                let bytes = |offset: usize, out: &mut [u8]| zip.get(offset..offset + out.len()).map(|x| out.copy_from_slice(x)).is_some();
                let directory = ZipDirectory::new(zip.len() as u64, &bytes).unwrap();
                let mut fresh = ZipArchive::new(Cursor::new(&zip)).unwrap();
                // as listed: not sorted
                assert_eq!(directory.names(&bytes).unwrap(), ["binary.mod", "a/B.class", "empty"]);
                for name in ["a/B.class", "binary.mod", "empty", "absent", "B.class", "/binary.mod"] {
                    let mut expected = Vec::new();
                    let expected = fresh.by_name(name).ok().map(|mut file| {
                        let size = file.size();
                        file.read_to_end(&mut expected).unwrap();
                        (size, expected)
                    });
                    assert_eq!(directory.size(name, &bytes), expected.as_ref().map(|x| x.0), "{name}");
                    assert_eq!(directory.read(name, &bytes), expected.map(|x| Some(x.1)), "{name}");
                }
                directory
            };

            // The directory's own bytes are not read again: with them wiped every entry still reads,
            // where a fresh parse finds no archive at all.
            let central = zip.windows(4).position(|x| x == b"PK\x01\x02").unwrap();
            zip[central..].fill(0);
            let bytes = |offset: usize, out: &mut [u8]| zip.get(offset..offset + out.len()).map(|x| out.copy_from_slice(x)).is_some();
            assert!(ZipArchive::new(Cursor::new(&zip)).is_err() && ZipDirectory::new(zip.len() as u64, &bytes).is_none());
            assert_eq!(directory.archive_len(), zip.len() as u64);
            assert_eq!(directory.size("a/B.class", &bytes), Some(300));
            assert_eq!(directory.read("a/B.class", &bytes), Some(Some(vec![3; 300])));
            assert_eq!(directory.read("binary.mod", &bytes), Some(Some(b"mod".to_vec())));
        }
    }

    #[test]
    fn a_directory_entry_whose_data_does_not_read_says_so() {
        let mut zip = zip_of(&[("a.txt", &[7; 64]), ("b.txt", b"fine")], CompressionMethod::Stored);
        let at = zip.windows(64).position(|window| window == [7; 64]).unwrap();
        zip[at] ^= 1; // the stored bytes no longer match the entry's CRC
        let bytes = |offset: usize, out: &mut [u8]| zip.get(offset..offset + out.len()).map(|x| out.copy_from_slice(x)).is_some();
        let directory = ZipDirectory::new(zip.len() as u64, &bytes).unwrap();
        assert_eq!(directory.read("a.txt", &bytes), Some(None));
        assert_eq!(directory.read("b.txt", &bytes), Some(Some(b"fine".to_vec())));
        // bytes that cannot be handed over at all read as bad data, not as a panic
        assert_eq!(directory.read("b.txt", &|_, _| false), Some(None));
    }
}
