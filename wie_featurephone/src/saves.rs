//! The `WIESAV01` save blob: every RMS record store and every save file of one emulator instance.
//!
//! `WieEmulator::export_saves` / `import_saves` are these two functions, and so are `wie_validate`'s
//! `--export-saves` / `--import-saves`, which compile this file by path (as `tests/save_store.rs` does
//! the stores) — one reading of the format, so a blob a browser wrote means the same thing to the
//! headless validator. Nothing here touches the browser; keep it that way.
//!
//! Layout, little-endian: the 8 magic bytes, then `u32` store count × (app id, store name, `u32`
//! record count × (`u32` id, bytes)), then `u32` file count × (aid, path, bytes). A string or a byte
//! run is a `u32` length and that many bytes.
use std::collections::BTreeMap;

use wie_backend::RecordId;

pub type Records = BTreeMap<(String, String), BTreeMap<RecordId, Vec<u8>>>;
pub type Files = BTreeMap<(String, String), Vec<u8>>;

const MAGIC: &[u8; 8] = b"WIESAV01";

fn put_u32(out: &mut Vec<u8>, v: u32) {
    out.extend_from_slice(&v.to_le_bytes());
}
fn put_bytes(out: &mut Vec<u8>, b: &[u8]) {
    put_u32(out, b.len() as u32);
    out.extend_from_slice(b);
}
fn put_str(out: &mut Vec<u8>, s: &str) {
    put_bytes(out, s.as_bytes());
}

/// A record store with no record in it is left out.
pub fn encode(db: &Records, fs: &Files) -> Vec<u8> {
    let dbs: Vec<_> = db.iter().filter(|(_, recs)| !recs.is_empty()).collect();

    // Sized up front: grown as it went, the blob was copied again at every doubling.
    let record = |data: &Vec<u8>| 8 + data.len();
    let size = MAGIC.len()
        + 4
        + dbs
            .iter()
            .map(|((app_id, name), recs)| 12 + app_id.len() + name.len() + recs.values().map(record).sum::<usize>())
            .sum::<usize>()
        + 4
        + fs.iter()
            .map(|((aid, path), data)| 12 + aid.len() + path.len() + data.len())
            .sum::<usize>();
    let mut out = Vec::with_capacity(size);
    out.extend_from_slice(MAGIC);

    put_u32(&mut out, dbs.len() as u32);
    for ((app_id, name), recs) in dbs {
        put_str(&mut out, app_id);
        put_str(&mut out, name);
        put_u32(&mut out, recs.len() as u32);
        for (id, data) in recs {
            put_u32(&mut out, *id);
            put_bytes(&mut out, data);
        }
    }

    put_u32(&mut out, fs.len() as u32);
    for ((aid, path), data) in fs.iter() {
        put_str(&mut out, aid);
        put_str(&mut out, path);
        put_bytes(&mut out, data);
    }
    debug_assert_eq!(out.len(), size);
    out
}

/// `None` for anything that is not a whole blob: a wrong magic, or a length that runs past the end.
pub fn parse(blob: &[u8]) -> Option<(Records, Files)> {
    if blob.len() < 8 || &blob[..8] != MAGIC {
        return None;
    }
    let mut pos = 8usize;
    let take_u32 = |buf: &[u8], pos: &mut usize| -> Option<u32> {
        let end = pos.checked_add(4)?;
        if end > buf.len() {
            return None;
        }
        let v = u32::from_le_bytes(buf[*pos..end].try_into().ok()?);
        *pos = end;
        Some(v)
    };
    let take_bytes = |buf: &[u8], pos: &mut usize| -> Option<Vec<u8>> {
        let len = take_u32(buf, pos)? as usize;
        let end = pos.checked_add(len)?;
        if end > buf.len() {
            return None;
        }
        let v = buf[*pos..end].to_vec();
        *pos = end;
        Some(v)
    };
    let take_str = |buf: &[u8], pos: &mut usize| -> Option<String> { String::from_utf8(take_bytes(buf, pos)?).ok() };

    let mut dbs = BTreeMap::new();
    let db_count = take_u32(blob, &mut pos)?;
    for _ in 0..db_count {
        let app_id = take_str(blob, &mut pos)?;
        let name = take_str(blob, &mut pos)?;
        let rec_count = take_u32(blob, &mut pos)?;
        let mut recs = BTreeMap::new();
        for _ in 0..rec_count {
            let id = take_u32(blob, &mut pos)?;
            let data = take_bytes(blob, &mut pos)?;
            recs.insert(id, data);
        }
        dbs.insert((app_id, name), recs);
    }
    let mut files = BTreeMap::new();
    let file_count = take_u32(blob, &mut pos)?;
    for _ in 0..file_count {
        let aid = take_str(blob, &mut pos)?;
        let path = take_str(blob, &mut pos)?;
        let data = take_bytes(blob, &mut pos)?;
        files.insert((aid, path), data);
    }
    Some((dbs, files))
}
