#!/usr/bin/env node
// Report repro kit: one player's problem report (a bundle directory) -> «do we hold that file, and is
// it one we can run» -> a headless run from where that player stood, with the frames to look at.
//
// ── Local only ───────────────────────────────────────────────────────────────
// It reads game files from the git-ignored corpus (Constraint 9) and never writes, repacks or renames
// one. Its outputs go to two places outside git: the corpus index under `game_lab/report-repro/`, and
// the bundle directory it was given (`~/.local/share/fp-report/<report_id>/` — the contract is
// `~/orchestrator/planning/featurephone-issue-report-autopilot-v1.md` §4.4–4.6). A title is named by
// its sha256 in everything it prints; `corpus_ref` (a path under game_lab/) stays in the bundle.
// A bundle is a player's input: `bundle.json` is read as data, and `body.txt` is never opened here.
// So is the game file a report may bring (`<bundle dir>/game/`, one file): it is read where it lies
// and nowhere else — not copied, unpacked to disk, repacked or renamed, and never added to the corpus
// or its index. It leaves this machine with nobody, and goes when the bundle is deleted. What is
// written about it is its sha256's first 12 and what the review found.
//
// ── Usage ────────────────────────────────────────────────────────────────────
//   node scripts/report-repro.mjs index
//       refresh game_lab/report-repro/index.json: one row per .zip/.jar under working/ · broken/ ·
//       _nongame/ — sha256 · contentKey (the `wie_identify` binary, the browser's `identify()`) ·
//       MIDlet name · vendor · version · path. Only a file whose size or mtime moved is read again.
//   node scripts/report-repro.mjs filecheck <bundle dir>
//       writes <bundle dir>/filecheck.json and prints its verdict. rc 0 = written · 2 = could not measure.
//   node scripts/report-repro.mjs run <bundle dir> [--keys <file|list>] [--max-ticks N] [--secs 90]
//        [--shot-every 5] [--boot-secs S] [--restart-at S] [--emulated-clock [--clock-step-us N] [--clock-paint-us N]] [--wall-clock]
//       only when the verdict is ok / sibling-ok — on the corpus file, or on the attached one when
//       the match is `attached`: writes <bundle dir>/repro/ — shots/ (a frame every
//       --shot-every seconds and one per key) · last.png · validate.json (wie_validate's line) ·
//       repro.json. rc 0 = ran · 3 = not run, the verdict says why · 2 = could not measure.
//       An attached file is reviewed again on every run: a filecheck.json found in the bundle does
//       not vouch for it.
//   node scripts/report-repro.mjs selftest      no game file; needs the wie_identify binary
//   every command: [--corpus game_lab] [--bin target/release/wie_validate]
//                  [--identify-bin target/release/wie_identify] [--no-fetch]
//
// Build the two binaries first (`cargo build --release -p wie_cli -p wie_identify --bin wie_validate --bin wie_identify`)
// and wrap a filecheck or a run in one short `build-slot run --` lease: each is one emulator at a
// time, the interpreter (`WIE_AOT=off` — the engine the player's browser ran), one to three minutes.
//
// ── filecheck: what each field is ────────────────────────────────────────────
//   match     exact = the reported sha256 is in the index · attached = it is not, and the report
//             brought the file (the player's own bytes go ahead of a sibling's) · sibling = its
//             contentKey is in the index (the same jar in another wrapping), or its MIDlet name +
//             vendor + version are · none.
//   file_review   only for `attached`, and before anything of the engine reads the file:
//             `archive` ok / broken (every entry unpacks to the size and CRC its directory states,
//             and that directory is the one the engine's reader takes — see `zipDirectory`) ·
//             `entries` and `expanded_bytes` against the limits below (`MAX_*`) · `platform`, the
//             loader `wie_identify` says takes it · `is_game`. `bytes` is the file's own size.
//             A zip that is none of the three carrier packages and holds exactly one `.jar` (any
//             depth, any case; macOS's `__MACOSX/` · `._name` forks not counted) is that jar zipped
//             up — a download's jar with its `.jad` and the site's files. The engine names and boots
//             it as the jar on its own (`wie_backend::wrapped_jar`; the `.jad` and the rest are not
//             read), so here it is `J2ME` (or the jar's carrier) and run like any other. Two jars
//             or none: still no loader's.
//             `container_hint` says what a file no loader takes looks like, from entry names alone —
//             `android-apk` (the file is an Android app: named `.apk`, or `AndroidManifest.xml` and
//             `classes.dex` at its root; or it holds exactly one `.apk` and no `.jar`, whatever data
//             lies beside it) · `brew` (a `.mif` and a `.mod` in it) · else null, and null for
//             every game. It is why a report can be answered, never a reason to run anything:
//             `is_game` and the verdict do not read it.
//   reason    why a verdict is `nongame`, the first check that failed, in this order:
//             not-one-file (game/ holds more than a file, or a link) · too-large · sha-mismatch (the
//             file's sha256, taken here, is not `game_sha256` — said even if the corpus holds the
//             reported file) · not-an-archive (not .zip / .jar) · broken-archive · too-many-entries ·
//             expands-too-large · path-escape (an entry named `../…`, absolute, or with a drive) ·
//             not-a-game (no loader takes it; a bare jar, which `identify` always calls J2ME, also
//             has to hold a class). A file with a reason is not probed and not run.
//   lock · netwall   the census's own rules, called as they are (`lockOf` / `lockVerdict` /
//             `netWall` in playability-census.mjs) on the census's own pair of 30 s probes, run here.
//             A probe the host starved is no measurement: rc 2, run again.
//   compat    the row of docs/player-data/compat.json for the reported sha256, else the matched file's.
//   pin_delta the bundle's engine pin against origin/main: same · report-older (an ancestor) · unknown.
//   verdict   unknown-file (no match) · locked · nongame (a reason above; for a corpus file: no
//             loader takes it, or it sits in _nongame/) · ok (exact · attached) · sibling-ok.
//   `match_by`, `corpus_sha256`, `reason`, `file_review.bytes` and `file_review.container_hint` are additions to §4.5's shape.
//
// ── run: what it presses, and what it counts ─────────────────────────────────
// Keys: --keys, else the first recipe whose name carries the matched file's sha12 (docs/keys, then
// game_lab/recipes-progress · recipes-long · recipes · recipes-sound; recipes-sound first for a sound
// report), else nothing. A recipe or nothing lasts --secs: cut there, or followed by the census
// progress cycle until there. --keys runs exactly as long as it says. The player's save (`files.save`) goes in with
// `--import-saves`, and the stores at the end are kept as repro/after.wiesav.
// --emulated-clock (and its --clock-step-us · --clock-paint-us) go to wie_validate as given: every second above is then
// a second of its emulated clock, so the keys meet the same screens on a busy host (docs/keys/README.md).
// repro.json's `recipe` then holds `clock: emulated` and, for each value given, `clock_step_us` ·
// `clock_paint_us` — what running it again needs. A value without --emulated-clock is rc 2.
// A title docs/keys/clock.tsv lists as `emulated` runs on that clock without being asked (`recipe.clock_from` says so),
// and its docs/keys script is then played whole before --secs is counted: the list holds the titles whose script was
// seen to reach its screen there (docs/report/0738). --wall-clock runs such a title on the wall clock; a title the
// list calls `wall`, or does not hold, stays there unless --emulated-clock is given.
// `measured` in repro.json is the count for the report's category — it does not decide `reproduced`
// or `class`, which stay null for the lane that looked at the frames:
//   wont-start  did a frame come, and by which timed shot
//   freeze      the longest and the final stretch of identical timed shots, in seconds
//   sound       plays that reached the sink, and how many carried events
//   save        records written and read back after a mid-run restart (`--restart-at`, two thirds in:
//               `--relaunch` alone boots again only when the title quits by itself). Under --keys there
//               is no restart unless --restart-at S asks for one — it would cut the path the keys walk
//   screen · input · slow · other   what the last frame holds, as the validator counts it (`last_frame_*`: any content,
//               distinct colours, pixels off the dominant colour %, centre pixels off their own dominant colour %),
//               and `plays` (a report filed as «다른 문제» may be about sound) — so a recipe that ends on the
//               screen in question can say «고쳐졌으면 참» in `recipe.expect`
// `run` carries, for every category, what the run counted whatever was reported — the result line's
// verdict, paints, key steps, and `db` (record-store writes · reads · boots). A report with nothing
// under `measured` is still told apart by them: a match that never ends writes no record at its end.
// `shot_diff` compares the player's screenshot with the last frame and with the nearest frame of the
// run on the census's 16×16 luminance grid; 8 cells apart is the census's «another screen».
import { execFileSync, spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { copyFileSync, existsSync, lstatSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, realpathSync, rmSync, statSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { extname, join, relative, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { crc32, deflateRawSync, inflateRawSync } from 'node:zlib';

import {
  fingerprint,
  HAND_WALL,
  lockOf,
  lockVerdict,
  maxRun,
  netConnects,
  netWall,
  NO_TICK_CAP,
  PHONE_CHECK,
  probe,
  PROGRESS_KEYS,
  shotHashes,
  storedZip,
  validate,
  zipEntries,
} from './playability-census.mjs';

const ROOT = fileURLToPath(new URL('..', import.meta.url));
const COMPAT = join(ROOT, 'docs/player-data/compat.json');
const ROOTS = ['working', 'broken', '_nongame'];
const read = (p) => (existsSync(p) ? JSON.parse(readFileSync(p, 'utf8')) : null);
const sha256 = (buf) => createHash('sha256').update(buf).digest('hex');
const HEX64 = /^[0-9a-f]{64}$/;
const CATEGORIES = ['wont-start', 'freeze', 'screen', 'sound', 'input', 'save', 'slow', 'other']; // §4.1

/** rc 2: nothing was judged — a missing binary, an unreadable bundle, a starved probe. */
class Unmeasured extends Error {}

// ── index ────────────────────────────────────────────────────────────────────
// The same three values the shell sends with a report (otterpebble `apps/featurephone/lib/game-ident.ts`
// `parseManifest`): continuation lines joined, keys case-insensitive, each value cut at 100.
function parseManifest(text) {
  const fields = new Map();
  let last = null;
  for (const line of text.split(/\r\n|\r|\n/)) {
    if (line.startsWith(' ') && last) {
      fields.set(last, fields.get(last) + line.slice(1));
      continue;
    }
    const i = line.indexOf(':');
    if (i <= 0) continue;
    last = line.slice(0, i).trim().toLowerCase();
    fields.set(last, line.slice(i + 1).trim());
  }
  const pick = (k) => fields.get(k)?.trim().slice(0, 100) || null;
  return { name: pick('midlet-name'), vendor: pick('midlet-vendor'), version: pick('midlet-version') };
}
function decodeText(bytes) {
  try {
    return new TextDecoder('utf-8', { fatal: true }).decode(bytes);
  } catch {
    return new TextDecoder('euc-kr').decode(bytes);
  }
}
// The shell reads the uploaded file's own manifest. A carrier package has none, so the jar inside it
// answers — what the same game sends when a player uploads that jar alone.
function identOf(buf) {
  try {
    const manifest = (entries) => entries.find((x) => x.name.toUpperCase() === 'META-INF/MANIFEST.MF');
    const outer = zipEntries(buf);
    const jar = outer.find((x) => /\.jar$/i.test(x.name));
    const m = manifest(outer) ?? (jar && manifest(zipEntries(jar.data())));
    if (m) return parseManifest(decodeText(m.data()));
  } catch {}
  return { name: null, vendor: null, version: null };
}

/** `contentKey · platform · model` per path, from the one place that computes them. */
export function identify(bin, paths, timeout = 120_000) {
  const out = [];
  for (let i = 0; i < paths.length; i += 100) {
    const n = Math.min(100, paths.length - i);
    // stderr is not handed down to the screen — it can name a file. A failure carries its end in what
    // is thrown, however the call failed: a non-zero exit, a signal, the time limit, a line too few or too many.
    const r = spawnSync(bin, paths.slice(i, i + 100), { encoding: 'utf8', maxBuffer: 1 << 26, timeout, stdio: ['ignore', 'pipe', 'pipe'] });
    const lines = (r.stdout ?? '').trimEnd().split('\n');
    const why = r.error?.message ?? (r.status !== 0 ? `ended on ${r.signal ?? `rc ${r.status}`}` : lines.length !== n ? `printed ${lines.length} lines for ${n} files` : null);
    if (why) throw new Error(`wie_identify failed: ${why}\n${(r.stderr ?? '').slice(-1000)}`.trimEnd());
    out.push(...lines.map((l) => l.split('\t').map((v) => (v === '-' ? null : v))));
  }
  return out;
}

function refreshIndex(o) {
  const file = join(o.corpus, 'report-repro', 'index.json');
  const old = new Map((read(file)?.rows ?? []).map((r) => [r.path, r]));
  const rows = [];
  const fresh = [];
  for (const root of ROOTS) {
    if (!existsSync(join(o.corpus, root))) continue;
    const found = [];
    for (const e of readdirSync(join(o.corpus, root), { recursive: true, withFileTypes: true })) {
      if (!e.isFile() || !/\.(zip|jar)$/i.test(e.name)) continue;
      const abs = join(e.parentPath, e.name);
      const st = statSync(abs);
      const path = relative(o.corpus, abs);
      const was = old.get(path);
      if (was && was.size === st.size && was.mtimeMs === st.mtimeMs) found.push(was);
      else fresh.push(found[found.push({ path, size: st.size, mtimeMs: st.mtimeMs }) - 1]);
    }
    rows.push(...found.sort((a, b) => (a.path < b.path ? -1 : 1))); // working/ before broken/: a match prefers it
  }
  if (fresh.length) {
    needBin(o.identifyBin, 'wie_identify');
    const ids = identify(o.identifyBin, fresh.map((r) => join(o.corpus, r.path)));
    fresh.forEach((row, i) => {
      const buf = readFileSync(join(o.corpus, row.path));
      const [contentKey, platform, model] = ids[i];
      Object.assign(row, { sha256: sha256(buf), contentKey, platform, model, ...identOf(buf) });
    });
  }
  if (fresh.length || rows.length !== old.size) {
    mkdirSync(join(o.corpus, 'report-repro'), { recursive: true });
    writeFileSync(file, JSON.stringify({ v: 1, rows }, null, 1) + '\n');
  }
  return { rows, computed: fresh.length, file };
}

function needBin(path, what) {
  if (!existsSync(path)) throw new Unmeasured(`${what} is not built at ${path} — cargo build --release -p wie_cli -p wie_identify --bin wie_validate --bin wie_identify`);
}

// ── the file a report brought: found, and reviewed without running it ────────
// Three limits; a file past one is refused before the engine's reader — which inflates every entry
// into memory, unbounded (`wie_backend::extract_zip`) — is handed it.
//   MAX_FILE_BYTES  the server's own cap on an upload (otterpebble `vault/worker.ts` MAX_FILE_BYTES).
//   MAX_ENTRIES · MAX_EXPANDED  entries and bytes once unpacked, the jar inside a package unpacked
//                   too (its bytes count twice: as the entry and as what it holds — the engine holds
//                   both). Measured over the corpus's 465 files (docs/report/0676): at most 5,505
//                   entries, 13.9 MB unpacked, 6.0× the file's own size. 16 MB at that 6.0× is 96 MB,
//                   so 128 MiB turns away no file the server takes that unpacks like a real package;
//                   16,384 entries is 3× the most seen.
// --emulated-clock and its two values: `clockArgs` as wie_validate takes them — null when a value
// came without the flag, or one of the two flags came without a whole number after it (the last
// word of a command line, or another flag where the number should be): wie_validate refuses those
// and a caller must too, not run on the wall clock or on a default nobody asked for
// — and `clockRecord` as a record keeps what a run was handed. A value not given is not written: it
// was wie_validate's default at the record's engine pin.
export function clockArgs(o) {
  const values = [['--clock-step-us', 'clockStepUs'], ['--clock-paint-us', 'clockPaintUs']].filter(([, k]) => k in o).map(([flag, k]) => [flag, String(o[k])]);
  if (values.some(([, v]) => !/^\d+$/.test(v)) || (!o.emulatedClock && values.length)) return null;
  return o.emulatedClock ? ['--emulated-clock', ...values.flat()] : [];
}
export const CLOCK_VALUE_ALONE = '--clock-step-us and --clock-paint-us are values of --emulated-clock, each with a whole number after it: give that flag too, and the number';
export const clockRecord = (args = []) =>
  args.includes('--emulated-clock') ? { clock: 'emulated', ...Object.fromEntries(['step', 'paint'].filter((k) => args.includes(`--clock-${k}-us`)).map((k) => [`clock_${k}_us`, Number(args[args.indexOf(`--clock-${k}-us`) + 1])])) } : {};

// docs/keys/clock.tsv — `<sha12>\t<emulated|wall>\t<why>`, one title a line: the clock its headless runs use here and in
// the weekly watch (scripts/regression-census.sh reads the same file). A title it does not hold is on the wall clock.
export const CLOCK_LIST = 'docs/keys/clock.tsv';
export function listedClock(sha12, file = join(ROOT, CLOCK_LIST)) {
  if (!existsSync(file)) return null;
  return readFileSync(file, 'utf8').split('\n').map((l) => l.split('\t')).find((c) => c[0] === sha12)?.[1] ?? null;
}
// The clock of a title's run: the one the call asked for, else the list's — `listed` says the list chose. `args` is
// `clockArgs`'s (null when a value came alone). `o.keysDir` moves the list with the scripts (a selftest's, or none).
export function titleClock(sha12, o) {
  const onList = listedClock(sha12, o.keysDir && join(o.keysDir, 'clock.tsv')) === 'emulated';
  const listed = onList && !o.emulatedClock && !o.wallClock;
  return { onList, listed, args: clockArgs({ ...o, emulatedClock: o.emulatedClock || listed }) };
}
// docs/keys — a title's saved scripts: the files whose name carries its sha256's first 12, in name order, each with
// its text and what its own lines say of it (`scriptSays`). This is the one rule for a tool that plays a title's
// script without being handed it: `run` here takes the first (a report's bundle brings the player's save, and the
// screen it replays is the reported one, play or not), scripts/intake-verify.mjs the first that says it reaches play
// and needs nothing (`ownScript` below: a queue bundle is the file alone, and its verdict is «does it play»).
export const KEYS_DIR = 'docs/keys';
// The two lines a script says of itself, each on a comment line of its own (docs/keys/README.md): `# needs: save` —
// the path starts from progress a first start does not have — and `# reaches: play` — a lane saw, in a capture of
// this script's run, that its last screen is the title being played. Read loosely in case and in the blanks around
// `#` and `:`, and no further: a comment line whose first word is `needs` or `reaches` and that is not one of these
// (`# needs save`, `# ★needs: save`, `# reaches: menu`) is in `unreadable`, by line number — a line somebody meant
// for a tool and the tool did not get must not read as «needs nothing» (review of PR 794, F3).
const SCRIPT_SAYS = { needs: ['save'], reaches: ['play'] };
export function scriptSays(text) {
  const says = { needs: [], reaches: [], unreadable: [] };
  text.split(/\r?\n/).forEach((l, i) => {
    const key = /^\s*#[^\p{L}\p{N}]*(needs|reaches)(?![\p{L}\p{N}_])/iu.exec(l)?.[1].toLowerCase();
    if (!key) return;
    const words = /^\s*#\s*[a-z]+\s*:(.*)$/i.exec(l)?.[1].toLowerCase().split(/[\s,]+/).filter(Boolean) ?? [];
    if (words.length && words.every((w) => SCRIPT_SAYS[key].includes(w))) says[key].push(...words);
    else says.unreadable.push(i + 1);
  });
  return says;
}
export function savedScripts(sha12, dir = join(ROOT, KEYS_DIR)) {
  if (!existsSync(dir)) return [];
  return readdirSync(dir).filter((f) => f.endsWith('.keys') && f.includes(sha12)).sort().map((file) => {
    const text = readFileSync(join(dir, file), 'utf8');
    return { source: `${KEYS_DIR}/${file}`, text, ...scriptSays(text) };
  });
}
// The script a tool plays for a title when its verdict is «does it play» and nobody handed it one: of the title's
// saved scripts the first that says `# reaches: play`, says no `# needs:`, and has no such line this reader cannot
// read. `refused` is the ones with an unreadable line — the caller says so rather than passing over them. Every other
// script is a path to a screen that is not play, or from a save a queue bundle does not bring; a title left with
// none is judged under the generic keys, as a title with no script is.
export function ownScript(sha12, keysDir) {
  const all = savedScripts(sha12, keysDir);
  return { saved: all.find((s) => !s.unreadable.length && !s.needs.length && s.reaches.includes('play')) ?? null, refused: all.filter((s) => s.unreadable.length) };
}

export const MAX_FILE_BYTES = 16 << 20;
export const MAX_ENTRIES = 16384;
export const MAX_EXPANDED = 128 << 20;

/** A check the file did not pass; the message is the reason code filecheck.json carries. */
class Refused extends Error {}

// The one file under <bundle>/game/, or null when the report brought none. Its name is the player's
// (and the server's): only the extension is taken from it, and only if it is one the engine loads.
function attachedGame(dir) {
  const game = join(dir, 'game');
  if (!lstatSync(game, { throwIfNoEntry: false })?.isDirectory()) return null;
  const all = readdirSync(game, { withFileTypes: true }).filter((e) => !e.name.startsWith('.'));
  if (!all.length) return null;
  if (all.length !== 1 || !all[0].isFile()) return { reason: 'not-one-file' }; // a link is not a file
  const path = join(game, all[0].name);
  const bytes = statSync(path).size;
  if (bytes > MAX_FILE_BYTES) return { reason: 'too-large' };
  const buf = readFileSync(path);
  return { path, buf, bytes, sha256: sha256(buf), ext: /\.(zip|jar)$/i.exec(all[0].name)?.[0].toLowerCase() ?? null };
}

const ZIP_END = Buffer.from('PK\x05\x06', 'latin1'); // the end record's signature: without it no reader opens a file as a zip

// The central directory, strictly: every entry it counts is there and points at a local header
// inside the file. Bytes before the archive are allowed, as in the census's reader (some SKT jars carry 32).
// ponytail: no zip64 — a package of at most 16 MB has no use for it, so it reads as broken.
//
// The directory read here has to be the one the engine reads. Its reader (the `zip` crate, 9.8.1:
// `find_central_directory_end` and `get_metadata`) starts at the last end record too, but drops one
// that names another disk, counts its entries per disk differently, has a comment running past the file,
// or whose directory does not begin where its size says — and then takes an EARLIER end record, whose
// directory this review never saw. So the last record must be one that reader keeps, with its
// directory ending where the record begins (from there it does not fall back: it reads these
// entries or fails). Anything else is `broken-archive`; nothing is skipped to an earlier record.
//
// An entry's name is the other thing that reader does not take from where one would look: when the
// entry's extra field in the directory holds an Info-ZIP Unicode Path field (0x7075), it calls the
// entry by that field's name, not the header's (`apply_extra_fields`: the last such field whose CRC is
// the header name's and whose bytes are UTF-8 — the field's version is not looked at, and the local
// header's copy never). `names` is the header's name and every such field's, held to no CRC: a name
// the engine may call the entry by is one the review answers for. `name` stays the header's.
// Sizes and the place of the data it does take as read here: from the directory, the local header
// giving only where the data begins; a ZIP64 field counts only where a size or offset is all ones,
// which is past the limits or the file here (docs/report/0737 §5-B).
function zipDirectory(buf) {
  const need = (ok) => {
    if (!ok) throw new Refused('broken-archive');
  };
  const e = buf.lastIndexOf(ZIP_END);
  need(e >= 0 && e + 22 <= buf.length);
  const [disk, cdDisk, onDisk, n, offset, comment] = [buf.readUInt16LE(e + 4), buf.readUInt16LE(e + 6), buf.readUInt16LE(e + 8), buf.readUInt16LE(e + 10), buf.readUInt32LE(e + 16), buf.readUInt16LE(e + 20)];
  need(disk === 0 && cdDisk === 0 && onDisk === n && e + 22 + comment <= buf.length);
  const shift = e - buf.readUInt32LE(e + 12) - offset;
  need(shift >= 0 && n !== 0xffff && (n === 0 || offset < e));
  const out = [];
  for (let p = offset + shift, i = 0; i < n; i++) {
    need(p + 46 <= e && buf.readUInt32LE(p) === 0x02014b50);
    const [method, crc, csize, usize, nl, xl] = [buf.readUInt16LE(p + 10), buf.readUInt32LE(p + 16), buf.readUInt32LE(p + 20), buf.readUInt32LE(p + 24), buf.readUInt16LE(p + 28), buf.readUInt16LE(p + 30)];
    const lo = buf.readUInt32LE(p + 42) + shift;
    need(lo + 30 <= buf.length && buf.readUInt32LE(lo) === 0x04034b50);
    const s = lo + 30 + buf.readUInt16LE(lo + 26) + buf.readUInt16LE(lo + 28);
    need(s + csize <= buf.length);
    const names = [buf.toString('latin1', p + 46, p + 46 + nl)];
    for (let x = p + 46 + nl, end = Math.min(x + xl, buf.length), len; x + 4 <= end; x += 4 + len) {
      len = buf.readUInt16LE(x + 2);
      if (buf.readUInt16LE(x) === 0x7075 && len >= 5 && x + 4 + len <= end) names.push(buf.toString('latin1', x + 9, x + 4 + len));
    }
    out.push({ name: names[0], names, method, crc, usize, body: buf.subarray(s, s + csize) });
    p += 46 + nl + xl + buf.readUInt16LE(p + 32);
  }
  return out;
}

// What macOS's archiver adds for each file it packs: never the game, and not counted as an entry of its kind.
const FORK = /(^|\/)(__MACOSX\/|\._[^/]*$)/;
const escapes = (name) => {
  const n = name.replaceAll('\\', '/');
  return n.startsWith('/') || /^[a-z]:/i.test(n) || n.includes('\0') || n.split('/').includes('..');
};

/**
 * `file_review.container_hint`: what a file no loader takes looks like, from its name and its entry
 * names — nothing is unpacked. The rule is in the header; a file that is not a zip has only its name.
 */
export function containerHint(fileName, buf) {
  let names = [];
  try {
    names = zipDirectory(buf).map((e) => e.name.replaceAll('\\', '/')).filter((n) => !n.endsWith('/') && !FORK.test(n));
  } catch {}
  const count = (re) => names.filter((n) => re.test(n)).length;
  const apk = /\.apk$/i.test(fileName) || (names.includes('AndroidManifest.xml') && names.includes('classes.dex')) || (count(/\.apk$/i) === 1 && !count(/\.jar$/i));
  return apk ? 'android-apk' : count(/\.mif$/i) && count(/\.mod$/i) ? 'brew' : null;
}

/**
 * §4.5 `file_review`, the half that needs no engine: is the archive whole (every entry unpacks to
 * the size and CRC its directory states), within the limits, and free of names that leave it.
 * Nothing is written anywhere — entries are unpacked in memory, never more than MAX_EXPANDED in all,
 * and never past the size an entry states for itself (a header that understates is `broken-archive`).
 */
export function reviewArchive(buf) {
  const r = { archive: 'ok', expanded_bytes: 0, entries: 0, classes: 0, reason: null };
  const walk = (b, inner) => {
    // An OMA DRM container where the jar should be is not a zip, and is the lock check's to name —
    // unless it holds a zip end record: the engine's reader skips whatever precedes an archive, those four bytes too.
    if (inner && b.toString('latin1', 0, 4) === 'odcf' && !b.includes(ZIP_END)) return;
    const entries = zipDirectory(b);
    r.entries += entries.length;
    if (r.entries > MAX_ENTRIES) throw new Refused('too-many-entries');
    if (entries.some((e) => e.names.some(escapes))) throw new Refused('path-escape');
    for (const e of entries) {
      r.expanded_bytes += e.usize;
      if (r.expanded_bytes > MAX_EXPANDED) throw new Refused('expands-too-large');
      let data = null;
      try {
        if (e.method === 0) data = e.body;
        else if (e.method === 8) data = inflateRawSync(e.body, { maxOutputLength: Math.max(1, e.usize) });
      } catch {}
      if (!data || data.length !== e.usize || crc32(data) !== e.crc) throw new Refused('broken-archive');
      if (/\.class$/i.test(e.name)) r.classes++;
      // ponytail: one level, the level the loaders and `lockOf` open; a jar inside that jar is bytes.
      // What macOS's archiver adds beside a jar (`__MACOSX/._g.jar`) is bytes too — a fork is not a zip —
      // but its name does not make it one: the carriers' loaders pick their jar by name (`*.jar`), fork
      // name or not, and unpack it. So a fork-named entry is passed over only when it holds no zip end
      // record, which no reader can open; one that holds it is counted like any other jar (and a real
      // fork that happened to hold those four bytes would read `broken-archive`). A jar by any of its names
      // (`zipDirectory`) is a jar here, and a fork only when every one of those names is a fork's.
      const jar = e.names.filter((n) => /\.jar$/i.test(n));
      if (!inner && jar.length && !(jar.every((n) => FORK.test(n.replaceAll('\\', '/'))) && !data.includes(ZIP_END))) walk(data, true);
    }
  };
  try {
    walk(buf, false);
  } catch (x) {
    if (!(x instanceof Refused)) throw x;
    r.reason = x.message;
    if (r.reason === 'broken-archive') r.archive = 'broken';
  }
  return r;
}

// ── filecheck ────────────────────────────────────────────────────────────────
function readBundle(dir) {
  const b = read(join(dir, 'bundle.json'));
  if (!b || b.v !== 1 || typeof b.report_id !== 'string' || !HEX64.test(String(b.game_sha256 ?? '').toLowerCase())) {
    throw new Unmeasured(`${join(dir, 'bundle.json')}: not a v1 bundle (v · report_id · game_sha256)`);
  }
  return { ...b, game_sha256: b.game_sha256.toLowerCase() };
}

const norm = (v) => (typeof v === 'string' && v.trim() ? v.trim().normalize('NFC') : null);
function matchOf(bundle, rows) {
  const by = (pred) => rows.find(pred);
  const exact = by((r) => r.sha256 === bundle.game_sha256);
  if (exact) return { match: 'exact', match_by: 'sha256', row: exact };
  const key = norm(bundle.content_key);
  const sameJar = key && by((r) => r.contentKey === key);
  if (sameJar) return { match: 'sibling', match_by: 'contentKey', row: sameJar };
  const [name, vendor, version] = ['name', 'vendor', 'version'].map((k) => norm(bundle.ident?.[k]));
  // All three or nothing: a name alone is shared by a series, and by every «Tetris».
  const sameName = name && vendor && version && by((r) => norm(r.name) === name && norm(r.vendor) === vendor && norm(r.version) === version);
  if (sameName) return { match: 'sibling', match_by: 'ident', row: sameName };
  return { match: 'none', match_by: null, row: null };
}

// The census's probe pair for one file, in a scratch directory that is gone when this returns: its
// frames and its result lines carry the file's name.
async function censusProbes(path, sha, bin) {
  needBin(bin, 'wie_validate');
  const d = mkdtempSync(join(tmpdir(), 'wie-report-repro-probe-'));
  try {
    await probe({ sha, path }, d, bin);
    const [A, B] = ['A', 'B'].map((n) => read(join(d, `${n}.json`)));
    if (!A || !B) throw new Unmeasured('a census probe was starved by the host (deadline, < 100 ticks, 0 paints) — run again when it is quieter');
    return { runs: [A, B], connects: netConnects(A, join(d, 'A.stderr')) };
  } finally {
    rmSync(d, { recursive: true, force: true });
  }
}

function pinDelta(pin, fetch) {
  if (typeof pin !== 'string' || !/^[0-9a-f]{7,40}$/.test(pin)) return 'unknown';
  const git = (args, more = {}) => execFileSync('git', args, { cwd: ROOT, encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'], ...more }).trim();
  try {
    if (fetch) {
      try {
        git(['fetch', '-q', 'origin', 'main'], { timeout: 20000 });
      } catch {} // offline: the last fetched origin/main answers
    }
    const main = git(['rev-parse', 'origin/main']);
    const full = git(['rev-parse', '--verify', '-q', `${pin}^{commit}`]);
    if (full === main) return 'same';
    git(['merge-base', '--is-ancestor', full, main]);
    return 'report-older';
  } catch {
    return 'unknown';
  }
}

// The census's lock and network-wall rules for one file.
async function lockAndWall(path, sha, bin) {
  const found = lockOf(path);
  // An encrypted container is decided by its bytes; everything else needs the two runs.
  const { runs, connects } = found === 'drm' ? { runs: [], connects: 0 } : await censusProbes(path, sha, bin);
  return { lock: lockVerdict(found, runs), netwall: netWall(connects) || sha.slice(0, 12) in HAND_WALL };
}

// The attached file under the only name this tool gives it — `<sha12>.<zip|jar>`, a link in a scratch
// directory that is gone when `fn` returns. The engine's binaries are handed that path, never the
// player's file name; the file is read through the link and not copied.
async function linked(att, fn) {
  const d = mkdtempSync(join(tmpdir(), 'wie-report-repro-file-'));
  try {
    const link = join(d, att.sha256.slice(0, 12) + att.ext);
    symlinkSync(realpathSync(att.path), link);
    return await fn(link);
  } finally {
    rmSync(d, { recursive: true, force: true });
  }
}

async function filecheck(dir, o) {
  const bundle = readBundle(dir);
  const { rows } = refreshIndex(o);
  const att = attachedGame(dir);
  let { match, match_by, row } = matchOf(bundle, rows);
  let wall = { lock: null, netwall: false };
  let review = null;
  // A file that came with the report is the reported file or it is nothing: its sha256 is taken
  // again here, whatever the server and the copy on the way said.
  let reason = att && (att.reason ?? (att.sha256 !== bundle.game_sha256 ? 'sha-mismatch' : null));
  if (reason) [match, match_by, row] = ['none', null, null];
  else if (att && match !== 'exact') {
    // Not a file we hold: the player's own bytes are run, ahead of a sibling's. Reviewed first, and
    // the engine reads it (to name its platform, then for the two probes) only once that passed.
    [match, match_by, row] = ['attached', 'sha256', null];
    const { classes, reason: refused, ...seen } = att.ext ? reviewArchive(att.buf) : { reason: 'not-an-archive' };
    review = { bytes: att.bytes, archive: null, expanded_bytes: null, entries: null, ...seen, platform: null, is_game: false, container_hint: null };
    reason = refused;
    if (!reason) {
      needBin(o.identifyBin, 'wie_identify');
      await linked(att, async (link) => {
        review.platform = identify(o.identifyBin, [link])[0][1];
        // The corpus's `_nongame` line — no loader takes it. `identify` calls every bare jar J2ME,
        // so that one has to hold a class as well.
        review.is_game = !!review.platform && (review.platform !== 'J2ME' || classes > 0);
        if (review.is_game) wall = await lockAndWall(link, att.sha256, o.bin);
        else reason = 'not-a-game';
      });
    }
    if (!review.is_game) review.container_hint = containerHint(att.path, att.buf);
  } else if (row) {
    wall = await lockAndWall(join(o.corpus, row.path), row.sha256, o.bin);
    if (!row.platform || row.path.startsWith('_nongame')) reason = 'not-a-game';
  }
  const compatRows = new Map(read(COMPAT).entries.map((e) => [e.sha256, e]));
  const c = compatRows.get(bundle.game_sha256) ?? (row && compatRows.get(row.sha256)) ?? null;
  const { lock, netwall } = wall;
  const verdict = match === 'none' && !reason ? 'unknown-file' : lock ? 'locked' : reason ? 'nongame' : match === 'sibling' ? 'sibling-ok' : 'ok';
  const fc = {
    v: 1,
    report_id: bundle.report_id,
    match,
    match_by,
    file_review: review,
    corpus_ref: row?.path ?? null,
    corpus_sha256: row?.sha256 ?? null,
    lock: lock ?? 'none',
    netwall,
    compat: c && { status: c.status, known_issues: c.knownIssues_ko?.length ?? 0 },
    pin_delta: pinDelta(bundle.engine_pin, o.fetch),
    verdict,
    reason: verdict === 'nongame' ? reason : null,
  };
  writeFileSync(join(dir, 'filecheck.json'), JSON.stringify(fc, null, 1) + '\n');
  return fc;
}

// ── run ──────────────────────────────────────────────────────────────────────
const keySteps = (text) => text.split('\n').flatMap((l) => l.split('#')[0].split(/\s+/).filter(Boolean));
const ACTION_SECS = 0.6; // wie_validate's --action-secs default: the gap of a step that names none
const stepSecs = (step) => Number(step.split(':')[1] ?? ACTION_SECS);

function chooseKeys(o, sha12, category) {
  if (o.keys) return { source: 'arg', steps: keySteps(existsSync(o.keys) ? readFileSync(o.keys, 'utf8') : o.keys) };
  const lab = ['recipes-progress', 'recipes-long', 'recipes', 'recipes-sound'];
  if (category === 'sound') lab.unshift(lab.pop());
  const [saved] = savedScripts(sha12, o.keysDir);
  if (saved) return { source: saved.source, steps: keySteps(saved.text) };
  for (const [label, dir] of lab.map((d) => [d, join(o.corpus, d)])) {
    const file = existsSync(dir) && readdirSync(dir).filter((f) => f.endsWith('.keys') && f.includes(sha12)).sort()[0];
    if (file) return { source: `${label}/${file}`, steps: keySteps(readFileSync(join(dir, file), 'utf8')) };
  }
  // «안 켜져요»: ten seconds with no key first, so the first frame is the title's own doing.
  return { source: `default:${category}`, steps: category === 'wont-start' ? ['WAIT:5', 'WAIT:5'] : [] };
}

const shotTime = (name) => Number(/__t(\d+\.\d)\.png$/.exec(name)?.[1] ?? NaN);
function measure(category, r, shots, every) {
  const timed = readdirSync(shots).filter((f) => !Number.isNaN(shotTime(f))).sort((a, b) => shotTime(a) - shotTime(b));
  const hashes = timed.map((f) => sha256(readFileSync(join(shots, f))));
  if (category === 'wont-start') return { first_frame: r.paints > 0, content: !!r.content, first_frame_by_secs: timed.length ? shotTime(timed[0]) : null, paints: r.paints ?? 0, stop: r.stop ?? null };
  if (category === 'freeze') {
    let tail = hashes.length ? 1 : 0;
    while (tail < hashes.length && hashes.at(-tail - 1) === hashes.at(-1)) tail++;
    const secs = (n) => Math.max(0, n - 1) * every;
    return { still_longest_secs: secs(maxRun(hashes)), still_tail_secs: secs(tail), timed_shots: hashes.length, frozen_tail_steps: r.frozen_tail_steps ?? null, uncaught_threads: r.uncaught_threads, stop: r.stop ?? null };
  }
  if (category === 'sound') {
    const a = r.audio ?? {};
    return { plays: a.plays ?? 0, plays_with_events: (a.plays ?? 0) - (a.empty_plays ?? 0), wave_events: a.wave_events ?? 0, midi_events: a.midi_events ?? 0 };
  }
  if (category === 'save') return { db: r.db ?? null, restarted: r.restarted ?? null, relaunches: r.relaunches ?? null, saves: r.saves ?? null };
  const last = ['last_frame_content', 'last_frame_distinct_colors', 'last_frame_nondominant_pct', 'last_frame_center_nonuniform_pct'];
  return { ...Object.fromEntries(last.map((k) => [k, r[k] ?? null])), plays: r.audio?.plays ?? null };
}

function shotDiff(theirs, ours, shots) {
  if (!theirs || !existsSync(theirs)) return null;
  try {
    const fp = (p) => fingerprint(readFileSync(p));
    const want = fp(theirs);
    const apart = (p) => {
      const d = fp(p).map((v, k) => Math.abs(v - want[k]));
      return { cells_apart: d.filter((v) => v > 32).length, mean_abs: Math.round((d.reduce((a, b) => a + b, 0) / d.length) * 10) / 10 };
    };
    const all = readdirSync(shots).filter((f) => f.endsWith('.png')).map((f) => ({ shot: `shots/${f}`, ...apart(join(shots, f)) }));
    const nearest = all.sort((a, b) => a.cells_apart - b.cells_apart || a.mean_abs - b.mean_abs)[0] ?? null;
    return { grid: '16x16 luminance', cells: 256, another_screen_at: 8, last: existsSync(ours) ? apart(ours) : null, nearest };
  } catch (e) {
    return { error: String(e.message ?? e) }; // not an 8-bit RGBA PNG: look at the two pictures instead
  }
}

async function run(dir, o) {
  if (!clockArgs(o)) throw new Unmeasured(CLOCK_VALUE_ALONE);
  if (o.wallClock && o.emulatedClock) throw new Unmeasured('--wall-clock and --emulated-clock were both given: one clock a run');
  const bundle = readBundle(dir);
  const { rows } = refreshIndex(o);
  let fc = read(join(dir, 'filecheck.json'));
  // A filecheck already in the bundle stands while the file it matched is still that file; a verdict
  // that matched nothing is asked again, since the corpus may have gained the file.
  // The same for an attached file: it stands while the file in game/ is still the reported one —
  // and passes the review again, here, every time. A filecheck.json lying in a bundle is the
  // player's input like the rest of it: what it says of the review is not taken, and a file the
  // review refuses is judged afresh (which stops at that review, and writes what it found).
  const att = attachedGame(dir);
  const stands =
    fc?.report_id === bundle.report_id &&
    (fc.match === 'attached'
      ? att?.sha256 === bundle.game_sha256 && !!att.ext && !reviewArchive(att.buf).reason
      : !(att && fc.match === 'sibling') && rows.some((r) => r.path === fc.corpus_ref && r.sha256 === fc.corpus_sha256));
  if (!stands) fc = await filecheck(dir, o);
  if (!['ok', 'sibling-ok'].includes(fc.verdict)) return { ran: false, fc };
  needBin(o.bin, 'wie_validate');
  const attached = fc.match === 'attached';
  if (attached && att?.sha256 !== bundle.game_sha256) throw new Unmeasured('the attached file changed while it was being checked — run again');

  const sha12 = (attached ? att.sha256 : fc.corpus_sha256).slice(0, 12);
  const ext = attached ? att.ext : extname(fc.corpus_ref).toLowerCase();
  const category = CATEGORIES.includes(bundle.category) ? bundle.category : 'other';
  const out = join(dir, 'repro');
  const shots = join(out, 'shots');
  rmSync(out, { recursive: true, force: true });
  mkdirSync(shots, { recursive: true });

  const chosen = chooseKeys(o, sha12, category);
  // The list decides when nobody said: a listed title's script was seen to reach its screen on the emulated clock.
  const { onList, listed, args: clock } = titleClock(sha12, o);
  const whole = onList && clock.length && chosen.source.startsWith('docs/keys/') ? chosen.steps.length : 0;
  const boot = Number(o.bootSecs ?? 2.5);
  const cycle = keySteps(PROGRESS_KEYS);
  // --keys is run whole. A recipe or the default is --secs long: cut there (a progress recipe is
  // written for 30 minutes), or followed by the cycle until there. A listed title's docs/keys script is a path
  // to one screen: it is never cut short of it (`whole`).
  const steps = [];
  let secs = boot + 0.3 + 1;
  for (let i = 0; chosen.source === 'arg' ? i < chosen.steps.length : i < whole || secs < o.secs; i++) {
    secs += stepSecs(steps[steps.push(chosen.steps[i] ?? cycle[(i - chosen.steps.length) % cycle.length]) - 1]);
  }
  if (!steps.length) throw new Unmeasured('--keys is empty');
  writeFileSync(join(out, 'keys.txt'), steps.join(' ') + '\n');

  const savePath = typeof bundle.files?.save === 'string' ? resolve(dir, bundle.files.save) : null;
  const save = !!savePath && savePath.startsWith(resolve(dir) + '/') && existsSync(savePath);
  const maxTicks = Number(o.maxTicks ?? 0);
  // «저장이 안 돼요»: turn it off and on two thirds in, so a save made in play has a boot to come back in.
  // Not under --keys, whose path a reboot would cut — there the lane says when (--restart-at).
  const restartAt = Number(o.restartAt ?? (category === 'save' && chosen.source !== 'arg' ? Math.round((secs * 2) / 3) : 0));
  // The run reads the file — the corpus's, or the one the report brought, where it lies in the bundle —
  // through a link named by its sha: frames, the result line and the error text then carry that
  // name, not the title's. The file itself is not touched, and nothing of it is copied anywhere.
  const scratch = mkdtempSync(join(tmpdir(), 'wie-report-repro-run-'));
  let r;
  try {
    const link = join(scratch, sha12 + ext);
    symlinkSync(realpathSync(attached ? att.path : join(o.corpus, fc.corpus_ref)), link);
    const args = [
      '--inject',
      '--keys',
      join(out, 'keys.txt'),
      ...(maxTicks > 0 ? ['--max-ticks', String(maxTicks)] : NO_TICK_CAP),
      ...(o.bootSecs ? ['--boot-secs', String(boot)] : []),
      ...clock,
      '--shotdir',
      shots,
      '--shot-every',
      String(o.shotEvery),
      '--screenshot',
      join(out, 'last.png'),
      '--relaunch',
      '1',
      ...(restartAt > 0 ? ['--restart-at', String(restartAt)] : []),
      ...(save ? ['--import-saves', savePath] : []),
      '--export-saves',
      join(out, 'after.wiesav'),
      link,
    ];
    // On the emulated clock the kill timer is the only wall budget: one of its seconds has cost up to 4 on a starved host.
    r = await validate(args, clock.length ? secs * 10 + 300 : secs + 120, join(out, 'validate.stderr'), o.bin);
  } finally {
    rmSync(scratch, { recursive: true, force: true });
  }
  r.file = sha12 + ext;
  writeFileSync(join(out, 'validate.json'), JSON.stringify(r, null, 1) + '\n');

  const theirs = typeof bundle.files?.screenshot === 'string' ? resolve(dir, bundle.files.screenshot) : null;
  const evidence = readdirSync(shots).filter((f) => f.endsWith('.png')).sort().map((f) => `shots/${f}`);
  if (existsSync(join(out, 'last.png'))) evidence.push('last.png');
  let pin = null;
  try {
    pin = execFileSync('git', ['rev-parse', 'HEAD'], { cwd: ROOT, encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'] }).trim();
  } catch {}
  const repro = {
    v: 1,
    cluster: `${bundle.game_sha256.slice(0, 12)}-${category}`,
    engine_pin_tested: pin,
    reproduced: null,
    class: null,
    recipe: { keys: steps.join(' '), save, max_ticks: maxTicks, boot_secs: boot, restart_at: restartAt, source: chosen.source, ...clockRecord(clock), ...(listed ? { clock_from: CLOCK_LIST } : {}) },
    evidence,
    fix: null,
    note: null,
    // Not in §4.6's shape — what the run counted, for the lane that fills the two nulls above.
    run: { file: r.file, match: fc.match, result: r.result ?? null, stop: r.stop ?? null, reason: r.reason ?? null, secs: Math.round(secs), paints: r.paints ?? 0, input_steps: r.input_steps ?? null, input_steps_total: r.input_steps_total ?? null, saves: r.saves ?? null, db: r.db ?? null, net_connects: r.net_connects, load1: Math.round(r.load1 * 10) / 10 },
    measured: measure(category, r, shots, o.shotEvery),
    shot_diff: shotDiff(theirs && theirs.startsWith(resolve(dir) + '/') ? theirs : null, join(out, 'last.png'), shots),
  };
  writeFileSync(join(out, 'repro.json'), JSON.stringify(repro, null, 1) + '\n');
  return { ran: true, fc, repro, out };
}

// A real zip — CRCs, deflate unless told otherwise — which `storedZip` is not: the review and the
// engine's reader both take it. Selftests only (this one's and `scripts/intake-verify.mjs`'s).
// `extra[name]` is that entry's extra field in the directory — where both readers take a name from.
export function zipOf(files, method = 8, extra = {}) {
  const parts = [];
  const cen = [];
  let off = 0;
  for (const [name, body] of Object.entries(files)) {
    const n = Buffer.from(name, 'latin1');
    const raw = Buffer.isBuffer(body) ? body : Buffer.from(body, 'latin1');
    const data = method ? deflateRawSync(raw) : raw;
    const c = Buffer.alloc(46);
    c.writeUInt32LE(0x02014b50, 0);
    c.writeUInt16LE(method, 10);
    c.writeUInt32LE(crc32(raw), 16);
    c.writeUInt32LE(data.length, 20);
    c.writeUInt32LE(raw.length, 24);
    c.writeUInt16LE(n.length, 28);
    c.writeUInt16LE(extra[name]?.length ?? 0, 30);
    c.writeUInt32LE(off, 42);
    const l = Buffer.alloc(30);
    l.writeUInt32LE(0x04034b50, 0);
    c.copy(l, 8, 10, 30); // method · time · date · crc · both sizes · name length: the same 20 bytes
    parts.push(l, n, data);
    cen.push(c, extra[name] ? Buffer.concat([n, extra[name]]) : n);
    off += 30 + n.length + data.length;
  }
  const dir = Buffer.concat(cen);
  const end = Buffer.alloc(22);
  end.writeUInt32LE(0x06054b50, 0);
  end.writeUInt16LE(cen.length / 2, 8);
  end.writeUInt16LE(cen.length / 2, 10);
  end.writeUInt32LE(dir.length, 12);
  end.writeUInt32LE(off, 16);
  return Buffer.concat([...parts, dir, end]);
}

// ── selftest: made-up bundles against a made-up corpus ──────────────────
// The corpus is committed fixtures and zips built here; wie_validate is a shell script that says
// what a run of each would have said, so the lock rules are fed runs without a locked game on disk.
// It also notes the name and the sha256 of the file it was handed, for the attached-file cases.
async function selftest(o) {
  needBin(o.identifyBin, 'wie_identify');
  const tmp = mkdtempSync(join(tmpdir(), 'wie-report-repro-selftest-'));
  const cases = [];
  try {
    const corpus = join(tmp, 'game_lab');
    for (const d of ['working', 'broken', '_nongame']) mkdirSync(join(corpus, d), { recursive: true });
    const put = (rel, bytes) => (writeFileSync(join(corpus, rel), bytes), sha256(bytes));
    const fixture = readFileSync(join(ROOT, 'test_data/helloworld_ktf.zip'));
    const same = put('working/a.zip', fixture);
    const wall = put('working/wall.zip', readFileSync(join(ROOT, 'test_data/helloworld_lgt.zip')));
    const jarOf = (body) => Buffer.from(body).toString('latin1');
    const drm = put('broken/drm.zip', storedZip({ 'a.msd': 'x', 'a.jar': 'odcf\0\x02odrm' }));
    const check = (salt) => storedZip({ 'a.msd': salt, 'a.jar': jarOf(storedZip({ 'b.class': `..${PHONE_CHECK.join('..')}..` })) });
    const phoneQuits = put('broken/phone-quits.zip', check('1'));
    const phonePlays = put('broken/phone-plays.zip', check('2'));
    const named = put('working/named.zip', storedZip({ 'a.jar': jarOf(storedZip({ 'META-INF/MANIFEST.MF': 'MIDlet-Name: Self\r\n Test\r\nMIDlet-Vendor: V\r\nMIDlet-Version: 1.0\r\n' })) }));
    const nongame = put('_nongame/note.zip', storedZip({ 'readme.txt': 'hello' }));
    // `run` is handed this too, so it also writes the frames and the blob a real run would.
    const bin = join(tmp, 'fake-validate.sh');
    writeFileSync(
      bin,
      `#!/bin/sh
for a; do f=$a; done
{ basename "$f"; shasum -a 256 < "$f" | cut -c1-64; } > "${join(tmp, 'handed')}"
echo "$*" > "${join(tmp, 'argv')}"
while [ $# -gt 1 ]; do
  case "$1" in --shotdir) shots=$2;; --screenshot) last=$2;; --export-saves) blob=$2;; esac
  shift
done
case "$f" in
  *phone-quits*) echo '{"result":"PASS","stop":"clean exit","paints":7}';;
  *wall*|*WALLSHA12*) i=0; while [ $i -lt 250 ]; do echo 'WARN stub MC_netConnect(0x1, 0xa)' >&2; i=$((i+1)); done
     echo '{"result":"PASS","stop":"deadline","paints":5}';;
  *) [ -n "$last" ] && cp "${join(tmp, 'frame.png')}" "$last" && cp "$last" "$shots/x__t005.0.png" && cp "$last" "$shots/x__t010.0.png" && printf WIESAV01 > "$blob"
     echo '{"result":"PASS","stop":"deadline","paints":5,"content":true,"ticks":900,"audio":{"plays":3,"empty_plays":1},"db":{"writes":2,"reads":1,"resumed_reads":0,"boots":1},"last_frame_content":true,"last_frame_center_nonuniform_pct":12.5}';;
esac
`,
      { mode: 0o755 },
    );
    // A 1×1 8-bit RGBA PNG, as wie_validate writes them (filter 0).
    const png = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==', 'base64');
    writeFileSync(join(tmp, 'frame.png'), png);
    const opts = { ...o, corpus, bin, fetch: false };
    const first = refreshIndex(opts);
    const again = refreshIndex(opts);
    const keyOf = (sha) => first.rows.find((r) => r.sha256 === sha)?.contentKey;
    cases.push(
      ['the index holds every file once, keyed by the engine', first.rows.length === 7 && first.computed === 7 && /^zip:[0-9a-f]{32}$/.test(keyOf(same) ?? '')],
      ['a second pass reads no file again', again.computed === 0 && again.rows.length === 7],
      ['the manifest of the jar inside a package names it', first.rows.find((r) => r.sha256 === named)?.name === 'SelfTest'],
    );
    const bundle = (id, more) => {
      const d = join(tmp, 'bundles', id);
      mkdirSync(d, { recursive: true });
      writeFileSync(join(d, 'bundle.json'), JSON.stringify({ v: 1, report_id: id, category: 'freeze', content_key: null, ident: null, engine_pin: null, files: {}, ...more }));
      return d;
    };
    const other = 'e'.repeat(64);
    // The zips made up here boot nowhere, so one that is not locked reads `nongame`, not `ok`.
    const want = [
      ['same file', { game_sha256: same }, 'ok', 'none', 'sha256'],
      ['same jar, another wrapping', { game_sha256: 'f'.repeat(64), content_key: keyOf(same) }, 'sibling-ok', 'none', 'contentKey'],
      ['a file we do not hold', { game_sha256: other, content_key: `zip:${'0'.repeat(32)}` }, 'unknown-file', 'none', null],
      ['an encrypted container', { game_sha256: drm }, 'locked', 'drm', 'sha256'],
      ['a purchase check that quits', { game_sha256: phoneQuits }, 'locked', 'phone', 'sha256'],
      ['a purchase check in a title that plays', { game_sha256: phonePlays }, 'nongame', 'none', 'sha256'],
      ['same name, vendor and version', { game_sha256: 'd'.repeat(64), ident: { name: 'SelfTest', vendor: 'V', version: '1.0' } }, 'nongame', 'none', 'ident'],
      ['same name alone', { game_sha256: 'c'.repeat(64), ident: { name: 'SelfTest', vendor: null, version: null } }, 'unknown-file', 'none', null],
      ['a file no loader takes', { game_sha256: nongame }, 'nongame', 'none', 'sha256'],
    ];
    for (const [what, more, verdict, lock, matchBy] of want) {
      const fc = await filecheck(bundle(what.replace(/\W+/g, '-'), more), opts);
      const ok = fc.verdict === verdict && fc.lock === lock && fc.match_by === matchBy && read(join(tmp, 'bundles', what.replace(/\W+/g, '-'), 'filecheck.json')).verdict === verdict;
      cases.push([`${what} is ${verdict} (lock ${lock}, matched by ${matchBy})`, ok]);
    }
    const asks = await filecheck(bundle('wall', { game_sha256: wall }), opts);
    const quiet = read(join(tmp, 'bundles/same-file/filecheck.json'));
    cases.push(['a title that keeps asking for its server is behind a network wall, and still ok to run', asks.netwall === true && asks.verdict === 'ok' && quiet.netwall === false]);
    const refused = await run(bundle('refused', { game_sha256: other }), opts);
    cases.push(['a file we do not hold is not run', refused.ran === false && refused.fc.verdict === 'unknown-file' && !existsSync(join(tmp, 'bundles/refused/repro'))]);
    const withShot = bundle('ran', { game_sha256: same, category: 'freeze', files: { screenshot: 'shot.png', save: 'save.wiesav' } });
    copyFileSync(join(tmp, 'frame.png'), join(withShot, 'shot.png'));
    writeFileSync(join(withShot, 'save.wiesav'), 'WIESAV01');
    const ran = await run(withShot, { ...opts, secs: 20 });
    const rp = ran.repro;
    cases.push(
      ['a file we hold is run, and the four outputs are there', ran.ran && ['shots', 'last.png', 'validate.json', 'repro.json'].every((f) => existsSync(join(ran.out, f)))],
      ['the judgement is left to the lane', rp?.reproduced === null && rp?.class === null && rp?.cluster === `${same.slice(0, 12)}-freeze`],
      ['the default keys last --secs and the save goes in', rp?.recipe.source === 'default:freeze' && rp.recipe.save === true && rp.run.secs >= 20 && rp.run.secs < 23],
      ['freeze counts the identical timed shots', rp?.measured?.still_longest_secs === 5 && rp.measured.still_tail_secs === 5],
      ['the player’s screenshot is compared with the frames', rp?.shot_diff?.last?.cells_apart === 0 && rp.shot_diff.nearest?.cells_apart === 0],
      ['the result line names the file by its sha', read(join(ran.out, 'validate.json')).file === `${same.slice(0, 12)}.zip`],
      ['the record-store counters are in `run`, whatever the category', rp?.run.db?.writes === 2 && rp.run.db.boots === 1],
    );
    mkdirSync(join(corpus, 'recipes-progress'));
    writeFileSync(join(corpus, 'recipes-progress', `${same.slice(0, 12)}.keys`), `# a recipe written for a long run\n${'OK:1 '.repeat(100)}`);
    const cut = (await run(withShot, { ...opts, secs: 20 })).repro;
    cases.push(['a recipe is chosen by the sha12 in its name, and cut at --secs', cut.recipe.source === `recipes-progress/${same.slice(0, 12)}.keys` && cut.run.secs >= 20 && cut.run.secs < 22 && /^(OK:1 ?)+$/.test(cut.recipe.keys)]);
    cases.push(['an explicit --keys runs exactly those', (await run(withShot, { ...opts, keys: 'OK:1 WAIT:2' })).repro.recipe.keys === 'OK:1 WAIT:2']);
    const argv = () => readFileSync(join(tmp, 'argv'), 'utf8');
    const wallArgv = argv();
    const emulated = (await run(withShot, { ...opts, keys: 'OK:1 WAIT:2', emulatedClock: true, clockStepUs: '20', clockPaintUs: '8000' })).repro.recipe;
    cases.push(['--emulated-clock reaches the validator and the recipe only when asked', !wallArgv.includes('--emulated-clock') && !('clock' in cut.recipe) && argv().includes(' --emulated-clock --clock-step-us 20 --clock-paint-us 8000 ') && emulated.clock === 'emulated']);
    const orphan = await run(withShot, { ...opts, keys: 'OK:1', clockStepUs: '20' }).catch((e) => e);
    const plain = (await run(withShot, { ...opts, keys: 'OK:1', emulatedClock: true })).repro.recipe;
    const argvBefore = argv();
    const valueless = [];
    for (const more of [{ clockStepUs: undefined }, { clockPaintUs: undefined }, { clockStepUs: '--clock-paint-us' }]) valueless.push(await run(withShot, { ...opts, keys: 'OK:1', emulatedClock: true, ...more }).catch((e) => e));
    cases.push(
      ['the recipe keeps the clock values it was given — enough to run it again — and none it was not', emulated.clock_step_us === 20 && emulated.clock_paint_us === 8000 && plain.clock === 'emulated' && !('clock_step_us' in plain) && !('clock_paint_us' in plain)],
      ['a value of the emulated clock without --emulated-clock is refused (rc 2), not run on the wall clock', orphan instanceof Unmeasured && /--emulated-clock/.test(orphan.message)],
      ['and so is one of its flags with no number after it — the last word of a command line, or another flag there', valueless.every((e) => e instanceof Unmeasured) && argv() === argvBefore],
    );
    // The list: a title it calls `emulated` runs there unasked and plays its docs/keys script whole; `wall` and unlisted do not.
    const keysDir = join(tmp, 'keys');
    mkdirSync(keysDir);
    writeFileSync(join(keysDir, `x-${same.slice(0, 12)}-far.keys`), `# 30 s of path, longer than --secs\n${'OK:1 '.repeat(30)}`);
    const list = (clock) => writeFileSync(join(keysDir, 'clock.tsv'), `# sha12\tclock\twhy\n${same.slice(0, 12)}\t${clock}\twhy\n`);
    const listRun = async (more) => ({ recipe: (await run(withShot, { ...opts, keysDir, secs: 20, ...more })).repro.recipe, argv: argv() });
    list('emulated');
    const onList = await listRun();
    const asked = await listRun({ emulatedClock: true });
    const forcedWall = await listRun({ wallClock: true });
    const both = await run(withShot, { ...opts, keysDir, wallClock: true, emulatedClock: true }).catch((e) => e);
    list('wall');
    const leftOnWall = await listRun();
    cases.push(
      ['a title the list calls emulated runs on that clock unasked, and the record says the list chose', onList.argv.includes(' --emulated-clock ') && onList.recipe.clock === 'emulated' && onList.recipe.clock_from === CLOCK_LIST && !('clock_from' in emulated)],
      ['its docs/keys script is played whole, past --secs — asked for the clock or not', onList.recipe.source.startsWith('docs/keys/') && onList.recipe.keys.split(' ').length === 30 && asked.recipe.keys.split(' ').length === 30 && !('clock_from' in asked.recipe)],
      ['--wall-clock keeps a listed title on the wall clock, cut at --secs as before', !forcedWall.argv.includes('--emulated-clock') && !('clock' in forcedWall.recipe) && forcedWall.recipe.keys.split(' ').length < 30],
      ['a title the list leaves on the wall clock, or does not hold, runs there', !leftOnWall.argv.includes('--emulated-clock') && !('clock' in leftOnWall.recipe) && listedClock('0'.repeat(12), join(keysDir, 'clock.tsv')) === null],
      ['--wall-clock with --emulated-clock is refused (rc 2)', both instanceof Unmeasured],
      ['every title of the committed list is on one of the two clocks, once', (() => {
        const rows = readFileSync(join(ROOT, CLOCK_LIST), 'utf8').split('\n').filter((l) => l && !l.startsWith('#')).map((l) => l.split('\t'));
        return rows.length > 0 && rows.every((c) => /^[0-9a-f]{12}$/.test(c[0]) && ['emulated', 'wall'].includes(c[1]) && c[2]) && new Set(rows.map((c) => c[0])).size === rows.length;
      })()],
    );
    const screen = (await run(bundle('screen', { game_sha256: same, category: 'screen' }), { ...opts, keys: 'OK:1' })).repro.measured;
    cases.push(['a screen report carries what the last frame holds', screen?.last_frame_content === true && screen.last_frame_center_nonuniform_pct === 12.5 && screen.last_frame_distinct_colors === null && screen.plays === 3]);
    let threw = null;
    try {
      await filecheck(bundle('bad', { v: 2, game_sha256: same }), opts);
    } catch (e) {
      threw = e;
    }
    cases.push(['a bundle of another version is not judged', threw instanceof Unmeasured]);

    // ── a report that brought its file ──
    // The corpus must come out of all of this as it went in: every path and size, and the index.
    const lab = () => JSON.stringify(readdirSync(corpus, { recursive: true }).sort().map((f) => [f, statSync(join(corpus, f)).size]));
    const labBefore = lab();
    const handed = () => (existsSync(join(tmp, 'handed')) ? readFileSync(join(tmp, 'handed'), 'utf8').trim().split('\n') : null);
    // A name no shell should meet, in capitals: the tool is to use neither the name nor its case.
    const attach = (id, bytes, more = {}, name = 'a b;$(touch pwned)`id`.ZIP') => {
      const d = bundle(id, { game_sha256: sha256(bytes), ...more });
      mkdirSync(join(d, 'game'), { mode: 0o700 });
      writeFileSync(join(d, 'game', name), bytes);
      return d;
    };
    const fresh = readFileSync(join(ROOT, 'test_data/keydraw_ktf.zip')); // a real package the made-up corpus does not hold
    const freshDir = attach('attached', fresh);
    const got = await filecheck(freshDir, opts);
    const rv = got.file_review;
    cases.push(['a file the report brought and we do not hold is reviewed, named by the engine, and ok to run', got.match === 'attached' && got.verdict === 'ok' && got.reason === null && got.corpus_ref === null && rv?.archive === 'ok' && rv.entries > 0 && rv.expanded_bytes > 0 && rv.bytes === fresh.length && rv.platform === 'KTF' && rv.is_game === true && rv.container_hint === null]);
    rmSync(join(tmp, 'handed'), { force: true });
    const ranFresh = await run(freshDir, { ...opts, secs: 20 });
    const link = `${sha256(fresh).slice(0, 12)}.zip`;
    cases.push(
      ['it is run, and the four outputs are there', ranFresh.ran && ['shots', 'last.png', 'validate.json', 'repro.json'].every((f) => existsSync(join(ranFresh.out, f))) && ranFresh.repro.run.match === 'attached'],
      ['the engine is handed that file, under the name the tool made for it', handed()?.[0] === link && handed()[1] === sha256(fresh) && read(join(ranFresh.out, 'validate.json')).file === link],
      ['the attached file is only read: same bytes, still alone in game/', readdirSync(join(freshDir, 'game')).length === 1 && sha256(readFileSync(join(freshDir, 'game', readdirSync(join(freshDir, 'game'))[0]))) === sha256(fresh)],
    );
    const held = await filecheck(attach('attached-exact', fixture), opts);
    cases.push(['a file the report brought and we hold is exact: the corpus file is the one run', held.match === 'exact' && held.verdict === 'ok' && held.corpus_ref === 'working/a.zip' && held.file_review === null]);

    const asksToo = readFileSync(join(ROOT, 'test_data/keydraw_lgt.zip'));
    writeFileSync(bin, readFileSync(bin, 'utf8').replace('WALLSHA12', sha256(asksToo).slice(0, 12)));
    const walled = await filecheck(attach('attached-wall', asksToo), opts);
    // helloworld_ktf with an encrypted container where its jar was: the engine still names it KTF.
    const sealed = zipOf(Object.fromEntries(zipEntries(fixture).map((e) => [e.name, /\.jar$/i.test(e.name) ? 'odcf\0\x02odrm' : e.data()])));
    const locked = await filecheck(attach('attached-drm', sealed), opts);
    cases.push(
      ['the network wall is asked of an attached file too', walled.match === 'attached' && walled.netwall === true && walled.verdict === 'ok'],
      ['the lock is asked of an attached file too', locked.match === 'attached' && locked.lock === 'drm' && locked.verdict === 'locked' && locked.file_review?.is_game === true],
    );

    // A download's jar zipped up with its descriptor and the site's files, in none of the three packages:
    // the engine names it as the jar on its own, so it is a game and goes to the probes like any other.
    const drawJar = zipEntries(readFileSync(join(ROOT, 'test_data/draw_j2me.zip')))[0].data();
    const wrapped = (await filecheck(attach('wrapped-jar', zipOf({ '__MACOSX/._G.JAR': 'fork', 'd/g.jad': 'MIDlet-Name: g\r\n', 'd/G.JAR': drawJar, 'd/save.db': 'x' })), opts)).file_review;
    const twoJars = await filecheck(attach('two-jars', zipOf({ 'a.jar': drawJar, 'b.jar': drawJar })), opts);
    cases.push(
      ['a zip that only wraps one jar is the game that jar is — a fork beside it is not opened as a jar', wrapped?.archive === 'ok' && wrapped.platform === 'J2ME' && wrapped.is_game === true && wrapped.container_hint === null],
      ['a zip of two jars is still no loader’s', twoJars.verdict === 'nongame' && twoJars.reason === 'not-a-game' && twoJars.file_review.platform === null && twoJars.file_review.container_hint === null],
    );
    // What a file no loader takes looks like — from names alone, and it moves neither `is_game` nor the verdict.
    const apk = zipOf({ 'AndroidManifest.xml': 'x', 'classes.dex': 'x', 'res/a.png': 'x' });
    const hints = [
      ['a zip whose one content is an Android app', attach('apk-in-zip', zipOf({ 'app.apk': apk }, 0)), 'android-apk', 'not-a-game'],
      ['an Android app zipped up with its data folder', attach('apk-with-data', zipOf({ 'App.APK': apk, 'data/x/lib.so': 'x', '__MACOSX/._App.APK': 'x' }, 0)), 'android-apk', 'not-a-game'],
      ['an Android app under a .zip name', attach('apk-as-zip', apk), 'android-apk', 'not-a-game'],
      ['an Android app as it is', attach('apk', apk, {}, 'x.APK'), 'android-apk', 'not-an-archive'],
      ['a BREW package', attach('brew', zipOf({ 'g.mif': 'x', 'g/g.mod': 'x', 'g/a.bar': 'x' })), 'brew', 'not-a-game'],
      ['a module without its .mif', attach('mod-alone', zipOf({ 'binary.mod': 'x' })), null, 'not-a-game'],
      ['a note', attach('note-hint', zipOf({ 'readme.txt': 'hello' })), null, 'not-a-game'],
    ];
    for (const [what, d, hint, reason] of hints) {
      const fc = await filecheck(d, opts);
      cases.push([`${what} is nongame (${reason}) with the hint ${hint}`, fc.verdict === 'nongame' && fc.reason === reason && fc.file_review?.is_game === false && fc.file_review.container_hint === hint]);
    }

    const patch = (buf, at, to) => Buffer.concat([buf.subarray(0, at), to, buf.subarray(at + to.length)]);
    const zeros = zipOf({ 'a.bin': Buffer.alloc(1 << 20) });
    const bomb = zipOf({ 'a.bin': Buffer.alloc(MAX_EXPANDED + 1) });
    const bombJar = zipOf({ 'binary.mod': Buffer.alloc(MAX_EXPANDED) });
    // An Info-ZIP Unicode Path field: the name the engine's reader gives the entry whose header says `header`.
    const renamed = (header, to) => {
      const head = Buffer.alloc(9);
      head.writeUInt16LE(0x7075, 0);
      head.writeUInt16LE(5 + to.length, 2);
      head[4] = 1;
      head.writeUInt32LE(crc32(Buffer.from(header, 'latin1')), 5);
      return { [header]: Buffer.concat([head, Buffer.from(to, 'latin1')]) };
    };
    // Two directories in one file. The last end record lists the package's own entries; the record
    // before it lists those and one more, past the limit. `at` · `v` set one field of the last
    // record: with it naming disk 1 (or any of the others below) the engine's reader passes it over
    // and unpacks the earlier directory — the one a review that reads the last record never sees.
    const own = Object.fromEntries(zipEntries(fresh).map((e) => [e.name, e.data()]));
    const [hidden, seen] = [zipOf({ ...own, 'big.bin': Buffer.alloc(MAX_EXPANDED + 1) }), zipOf(own)];
    const twoDirs = (at, v) => {
      const b = Buffer.concat([hidden, seen.subarray(seen.readUInt32LE(seen.length - 6))]); // + the last directory and its end record
      b.writeUInt32LE(hidden.length, b.length - 6);
      b.writeUInt16LE(v, b.length - 22 + at);
      return b;
    };
    const refusals = [
      ['a file whose sha256 is not the reported one', attach('sha', fresh, { game_sha256: other }), 'sha-mismatch', undefined],
      ['an archive cut short', attach('cut-short', fresh.subarray(0, fresh.length - 64)), 'broken-archive', 'broken'],
      ['an archive with a damaged entry', attach('damaged', zipOf({ 'a.class': 'x'.repeat(64), 'b.txt': 'y' }, 0).fill(0x7a, 40, 48)), 'broken-archive', 'broken'],
      // 1 MiB of zeros behind a directory that says 16 bytes: unpacking stops at 16.
      ['an entry that unpacks past the size it states', attach('understated', patch(zeros, zeros.lastIndexOf(Buffer.from('PK\x01\x02', 'latin1')) + 24, Buffer.from([16, 0, 0, 0]))), 'broken-archive', 'broken'],
      ['a small file that unpacks past the limit', attach('bomb', bomb), 'expands-too-large', 'ok'],
      ['a file whose last end record the engine would pass over for an earlier one', attach('two-directories', twoDirs(4, 1)), 'broken-archive', 'broken'],
      ['a small file that unpacks past the limit inside its jar', attach('bomb-in-jar', zipOf({ 'a.jar': bombJar }, 0)), 'expands-too-large', 'ok'],
      // The same jar under the names macOS's archiver gives a fork: a carrier's loader opens it all the same (LGT: any `*.jar` holding `binary.mod`).
      ...['._g.jar', 'd\\._g.jar', '__MACOSX\\g.jar', '__MACOSX/._g.jar'].map((name, i) => [`a small file that unpacks past the limit inside a jar named like a fork (${JSON.stringify(name)})`, attach(`bomb-in-fork-${i}`, zipOf({ app_info: 'x', [name]: bombJar }, 0)), 'expands-too-large', 'ok']),
      // The same jar again under a header name that is no jar's, which the engine's reader replaces with the field's `g.jar`.
      ...[{}, { app_info: 'x' }].map((beside, i) => [`a small file that unpacks past the limit inside a jar only its Unicode Path field names one${i ? ', beside app_info' : ''}`, attach(`bomb-in-renamed-${i}`, zipOf({ ...beside, 'g.bin': bombJar }, 0, renamed('g.bin', 'g.jar'))), 'expands-too-large', 'ok']),
      // The same jar behind the four bytes an OMA DRM container starts with: the engine's reader skips what precedes an archive.
      ['a small file that unpacks past the limit inside a jar that starts like a DRM container', attach('bomb-in-odcf', zipOf({ app_info: 'x', 'g.jar': Buffer.concat([Buffer.from('odcf'), bombJar]) }, 0)), 'expands-too-large', 'ok'],
      ['more entries than the limit', attach('entries', zipOf(Object.fromEntries(Array.from({ length: MAX_ENTRIES + 1 }, (_, i) => [`${i}`, ''])), 0)), 'too-many-entries', 'ok'],
      ['an entry named out of the archive', attach('dotdot', zipOf({ 'ok.class': 'x', 'a/../../b.class': 'x' })), 'path-escape', 'ok'],
      ['an entry named out of the archive, the other slash', attach('backslash', zipOf({ '..\\b.class': 'x' })), 'path-escape', 'ok'],
      ['an entry with an absolute name', attach('absolute', zipOf({ '/tmp/b.class': 'x' })), 'path-escape', 'ok'],
      ['an entry its Unicode Path field names out of the archive', attach('renamed-out', zipOf({ 'ok.class': 'x' }, 8, renamed('ok.class', '../b.class'))), 'path-escape', 'ok'],
      ['a whole archive no loader takes', attach('note', zipOf({ 'readme.txt': 'hello' })), 'not-a-game', 'ok'],
      ['a jar with no class in it', attach('classless', zipOf({ 'META-INF/MANIFEST.MF': 'MIDlet-Name: x\r\n' }), {}, 'x.jar'), 'not-a-game', 'ok'],
      ['a file of a kind the engine does not load', attach('descriptor', Buffer.from('MIDlet-Name: x\r\n'), {}, 'x.jad'), 'not-an-archive', null],
      ['a file past the upload cap', attach('huge', Buffer.alloc(MAX_FILE_BYTES + 1)), 'too-large', undefined],
    ];
    for (const [what, d, reason, archive] of refusals) {
      rmSync(join(tmp, 'handed'), { force: true });
      const res = await run(d, opts).catch((e) => ({ threw: e })); // no filecheck.json yet: `run` asks for it, and must stop there
      const fc = read(join(d, 'filecheck.json')) ?? {};
      const ok = res.ran === false && fc.verdict === 'nongame' && fc.reason === reason && fc.file_review?.archive === archive && !existsSync(join(d, 'repro')) && handed() === null;
      cases.push([`${what} is nongame (${reason}), and neither probed nor run`, ok]);
    }
    // A verdict already lying in the bundle, as a player could send one, beside a file the review refuses.
    const forged = attach('forged', bomb);
    writeFileSync(join(forged, 'filecheck.json'), JSON.stringify({ v: 1, report_id: 'forged', match: 'attached', verdict: 'ok' }));
    rmSync(join(tmp, 'handed'), { force: true });
    const notRun = await run(forged, opts);
    const count = Object.keys(own).length;
    cases.push(
      ['a verdict found in the bundle does not stand in for the review: the file is reviewed again, and not run', notRun.ran === false && notRun.fc.reason === 'expands-too-large' && read(join(forged, 'filecheck.json')).verdict === 'nongame' && !existsSync(join(forged, 'repro')) && handed() === null],
      // The same file with a last record the engine keeps is read alike by both, and is whole.
      ['the hidden directory is the one past the limit, and the last record is refused for each field the engine drops it on', reviewArchive(hidden).reason === 'expands-too-large' && reviewArchive(twoDirs(4, 0)).reason === null && reviewArchive(twoDirs(4, 0)).entries === reviewArchive(seen).entries && [[4, 1], [6, 1], [8, count + 1], [20, 1]].every(([at, v]) => reviewArchive(twoDirs(at, v)).reason === 'broken-archive')],
      ['the bomb is a small file', statSync(join(tmp, 'bundles/bomb/game', readdirSync(join(tmp, 'bundles/bomb/game'))[0])).size < 1 << 20 && read(join(tmp, 'bundles/bomb/filecheck.json')).file_review.expanded_bytes > MAX_EXPANDED],
      ['two files in game/ are no attachment to run', (writeFileSync(join(freshDir, 'game', 'second.zip'), fresh), (await run(freshDir, opts)).fc.reason === 'not-one-file')],
      ['nothing the reports brought reached the corpus or its index, and no name reached a shell', lab() === labBefore && refreshIndex(opts).rows.length === 7 && !existsSync('pwned') && !existsSync(join(tmp, 'pwned'))],
    );
  } finally {
    rmSync(tmp, { recursive: true, force: true });
  }
  const bad = cases.filter(([, ok]) => !ok);
  for (const [name] of bad) console.error(`selftest FAIL: ${name}`);
  console.log(`report-repro selftest: ${cases.length - bad.length}/${cases.length}`);
  return bad.length ? 1 : 0;
}

// ── command line ─────────────────────────────────────────────────────────────
if (process.argv[1] && import.meta.url === pathToFileURL(realpathSync(process.argv[1])).href) {
  const [cmd, ...rest] = process.argv.slice(2);
  const o = { secs: 90, shotEvery: 5, fetch: true, corpus: join(ROOT, 'game_lab'), bin: join(ROOT, 'target/release/wie_validate'), identifyBin: join(ROOT, 'target/release/wie_identify'), dirs: [] };
  for (let i = 0; i < rest.length; i++) {
    const a = rest[i];
    if (a === '--no-fetch') o.fetch = false;
    else if (a === '--emulated-clock') o.emulatedClock = true;
    else if (a === '--wall-clock') o.wallClock = true;
    else if (a.startsWith('--')) o[a.slice(2).replace(/-(.)/g, (_, c) => c.toUpperCase())] = rest[++i];
    else o.dirs.push(a);
  }
  Object.assign(o, { secs: Number(o.secs), shotEvery: Number(o.shotEvery), corpus: resolve(o.corpus), bin: resolve(o.bin), identifyBin: resolve(o.identifyBin) });
  const dir = o.dirs[0] && resolve(o.dirs[0]);
  try {
    if (cmd === 'selftest') process.exit(await selftest(o));
    else if (cmd === 'index') {
      const { rows, computed } = refreshIndex(o);
      console.log(`report-repro index: ${rows.length} files · ${computed} read again · ${new Set(rows.map((r) => r.sha256)).size} unique · ${rows.filter((r) => r.contentKey).length} keyed · ${rows.filter((r) => r.name).length} named -> game_lab/report-repro/index.json`);
    } else if (cmd === 'filecheck' && dir) {
      const fc = await filecheck(dir, o);
      const rv = fc.file_review;
      const reviewed = rv ? ` · review ${rv.archive ?? '-'} · ${rv.entries ?? '-'} entries · ${rv.bytes} -> ${rv.expanded_bytes ?? '-'} B · ${rv.platform ?? '-'}${rv.container_hint ? ` · looks like ${rv.container_hint}` : ''}` : '';
      console.log(`report-repro filecheck: ${fc.verdict}${fc.reason ? ` [${fc.reason}]` : ''} (match ${fc.match}${fc.match_by ? ` by ${fc.match_by}` : ''} · file ${fc.corpus_sha256?.slice(0, 12) ?? '-'}${reviewed} · lock ${fc.lock} · netwall ${fc.netwall} · compat ${fc.compat?.status ?? '-'} · pin ${fc.pin_delta})`);
    } else if (cmd === 'run' && dir) {
      const res = await run(dir, o);
      if (!res.ran) {
        console.log(`report-repro run: not run — filecheck verdict ${res.fc.verdict}${res.fc.reason ? ` [${res.fc.reason}]` : ''}`);
        process.exit(3);
      }
      const { run: r, recipe, evidence, measured } = res.repro;
      console.log(`report-repro run: ${r.file} ${r.result} (${r.stop}) · ${r.paints} paints · keys ${r.input_steps}/${r.input_steps_total} from ${recipe.source.replace(/\/[^/]*$/, '')} · save ${recipe.save} · ${evidence.length} frames · measured ${JSON.stringify(measured)} -> repro/repro.json`);
    } else {
      console.error('usage: report-repro.mjs index | filecheck <bundle dir> | run <bundle dir> [--keys …] [--max-ticks N] | selftest  (see the header)');
      process.exit(2);
    }
  } catch (e) {
    if (!(e instanceof Unmeasured)) throw e;
    console.error(`report-repro: UNMEASURED — ${e.message}`);
    process.exit(2);
  }
}
