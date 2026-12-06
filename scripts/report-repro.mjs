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
//
// ── Usage ────────────────────────────────────────────────────────────────────
//   node scripts/report-repro.mjs index
//       refresh game_lab/report-repro/index.json: one row per .zip/.jar under working/ · broken/ ·
//       _nongame/ — sha256 · contentKey (the `wie_identify` binary, the browser's `identify()`) ·
//       MIDlet name · vendor · version · path. Only a file whose size or mtime moved is read again.
//   node scripts/report-repro.mjs filecheck <bundle dir>
//       writes <bundle dir>/filecheck.json and prints its verdict. rc 0 = written · 2 = could not measure.
//   node scripts/report-repro.mjs run <bundle dir> [--keys <file|list>] [--max-ticks N] [--secs 90]
//        [--shot-every 5] [--boot-secs S] [--restart-at S]
//       only when the verdict is ok / sibling-ok: writes <bundle dir>/repro/ — shots/ (a frame every
//       --shot-every seconds and one per key) · last.png · validate.json (wie_validate's line) ·
//       repro.json. rc 0 = ran · 3 = not run, the verdict says why · 2 = could not measure.
//   node scripts/report-repro.mjs selftest      no game file; needs the wie_identify binary
//   every command: [--corpus game_lab] [--bin target/release/wie_validate]
//                  [--identify-bin target/release/wie_identify] [--no-fetch]
//
// Build the two binaries first (`cargo build --release -p wie_cli -p wie_identify --bin wie_validate --bin wie_identify`)
// and wrap a filecheck or a run in one short `build-slot run --` lease: each is one emulator at a
// time, the interpreter (`WIE_AOT=off` — the engine the player's browser ran), one to three minutes.
//
// ── filecheck: what each field is ────────────────────────────────────────────
//   match     exact = the reported sha256 is in the index · sibling = its contentKey is (the same jar
//             in another wrapping), or its MIDlet name + vendor + version are · none.
//   lock · netwall   the census's own rules, called as they are (`lockOf` / `lockVerdict` /
//             `netWall` in playability-census.mjs) on the census's own pair of 30 s probes, run here.
//             A probe the host starved is no measurement: rc 2, run again.
//   compat    the row of docs/player-data/compat.json for the reported sha256, else the matched file's.
//   pin_delta the bundle's engine pin against origin/main: same · report-older (an ancestor) · unknown.
//   verdict   unknown-file (no match) · locked · nongame (no loader takes the matched file, or it sits
//             in _nongame/) · ok (exact) · sibling-ok.
//   `match_by` and `corpus_sha256` are additions to §4.5's shape.
//
// ── run: what it presses, and what it counts ─────────────────────────────────
// Keys: --keys, else the first recipe whose name carries the matched file's sha12 (docs/keys, then
// game_lab/recipes-progress · recipes-long · recipes · recipes-sound; recipes-sound first for a sound
// report), else nothing. A recipe or nothing lasts --secs: cut there, or followed by the census
// progress cycle until there. --keys runs exactly as long as it says. The player's save (`files.save`) goes in with
// `--import-saves`, and the stores at the end are kept as repro/after.wiesav.
// `measured` in repro.json is the count for the report's category — it does not decide `reproduced`
// or `class`, which stay null for the lane that looked at the frames:
//   wont-start  did a frame come, and by which timed shot
//   freeze      the longest and the final stretch of identical timed shots, in seconds
//   sound       plays that reached the sink, and how many carried events
//   save        records written and read back after a mid-run restart (`--restart-at`, two thirds in:
//               `--relaunch` alone boots again only when the title quits by itself). Under --keys there
//               is no restart unless --restart-at S asks for one — it would cut the path the keys walk
//   screen · input · other   frames only
// `shot_diff` compares the player's screenshot with the last frame and with the nearest frame of the
// run on the census's 16×16 luminance grid; 8 cells apart is the census's «another screen».
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { copyFileSync, existsSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, realpathSync, rmSync, statSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { extname, join, relative, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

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
function identify(bin, paths) {
  const out = [];
  for (let i = 0; i < paths.length; i += 100) {
    const lines = execFileSync(bin, paths.slice(i, i + 100), { encoding: 'utf8', maxBuffer: 1 << 26 }).trimEnd().split('\n');
    if (lines.length !== Math.min(100, paths.length - i)) throw new Error(`wie_identify printed ${lines.length} lines for ${Math.min(100, paths.length - i)} files`);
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

async function filecheck(dir, o) {
  const bundle = readBundle(dir);
  const { rows } = refreshIndex(o);
  const { match, match_by, row } = matchOf(bundle, rows);
  const compatRows = new Map(read(COMPAT).entries.map((e) => [e.sha256, e]));
  const c = compatRows.get(bundle.game_sha256) ?? (row && compatRows.get(row.sha256)) ?? null;
  let lock = null;
  let netwall = false;
  if (row) {
    const path = join(o.corpus, row.path);
    const found = lockOf(path);
    // An encrypted container is decided by its bytes; everything else needs the two runs.
    const { runs, connects } = found === 'drm' ? { runs: [], connects: 0 } : await censusProbes(path, row.sha256, o.bin);
    lock = lockVerdict(found, runs);
    netwall = netWall(connects) || row.sha256.slice(0, 12) in HAND_WALL;
  }
  const nongame = row && (!row.platform || row.path.startsWith('_nongame'));
  const fc = {
    v: 1,
    report_id: bundle.report_id,
    match,
    match_by,
    corpus_ref: row?.path ?? null,
    corpus_sha256: row?.sha256 ?? null,
    lock: lock ?? 'none',
    netwall,
    compat: c && { status: c.status, known_issues: c.knownIssues_ko?.length ?? 0 },
    pin_delta: pinDelta(bundle.engine_pin, o.fetch),
    verdict: !row ? 'unknown-file' : lock ? 'locked' : nongame ? 'nongame' : match === 'exact' ? 'ok' : 'sibling-ok',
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
  for (const [label, dir] of [['docs/keys', join(ROOT, 'docs/keys')], ...lab.map((d) => [d, join(o.corpus, d)])]) {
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
  return null;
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
  const bundle = readBundle(dir);
  const { rows } = refreshIndex(o);
  let fc = read(join(dir, 'filecheck.json'));
  // A filecheck already in the bundle stands while the file it matched is still that file; a verdict
  // that matched nothing is asked again, since the corpus may have gained the file.
  const stands = fc?.report_id === bundle.report_id && rows.some((r) => r.path === fc.corpus_ref && r.sha256 === fc.corpus_sha256);
  if (!stands) fc = await filecheck(dir, o);
  if (!['ok', 'sibling-ok'].includes(fc.verdict)) return { ran: false, fc };
  needBin(o.bin, 'wie_validate');

  const sha12 = fc.corpus_sha256.slice(0, 12);
  const category = CATEGORIES.includes(bundle.category) ? bundle.category : 'other';
  const out = join(dir, 'repro');
  const shots = join(out, 'shots');
  rmSync(out, { recursive: true, force: true });
  mkdirSync(shots, { recursive: true });

  const chosen = chooseKeys(o, sha12, category);
  const boot = Number(o.bootSecs ?? 2.5);
  const cycle = keySteps(PROGRESS_KEYS);
  // --keys is run whole. A recipe or the default is --secs long: cut there (a progress recipe is
  // written for 30 minutes), or followed by the cycle until there.
  const steps = [];
  let secs = boot + 0.3 + 1;
  for (let i = 0; chosen.source === 'arg' ? i < chosen.steps.length : secs < o.secs; i++) {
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
  // The run reads the corpus file through a link named by its sha: frames, the result line and the
  // error text then carry that name, not the title's. The file itself is not touched.
  const scratch = mkdtempSync(join(tmpdir(), 'wie-report-repro-run-'));
  let r;
  try {
    const link = join(scratch, sha12 + extname(fc.corpus_ref).toLowerCase());
    symlinkSync(realpathSync(join(o.corpus, fc.corpus_ref)), link);
    const args = [
      '--inject',
      '--keys',
      join(out, 'keys.txt'),
      ...(maxTicks > 0 ? ['--max-ticks', String(maxTicks)] : NO_TICK_CAP),
      ...(o.bootSecs ? ['--boot-secs', String(boot)] : []),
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
    r = await validate(args, secs + 120, join(out, 'validate.stderr'), o.bin);
  } finally {
    rmSync(scratch, { recursive: true, force: true });
  }
  r.file = `${sha12}${extname(fc.corpus_ref).toLowerCase()}`;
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
    recipe: { keys: steps.join(' '), save, max_ticks: maxTicks, boot_secs: boot, restart_at: restartAt, source: chosen.source },
    evidence,
    fix: null,
    note: null,
    // Not in §4.6's shape — what the run counted, for the lane that fills the two nulls above.
    run: { file: r.file, match: fc.match, result: r.result ?? null, stop: r.stop ?? null, reason: r.reason ?? null, secs: Math.round(secs), paints: r.paints ?? 0, input_steps: r.input_steps ?? null, input_steps_total: r.input_steps_total ?? null, saves: r.saves ?? null, net_connects: r.net_connects, load1: Math.round(r.load1 * 10) / 10 },
    measured: measure(category, r, shots, o.shotEvery),
    shot_diff: shotDiff(theirs && theirs.startsWith(resolve(dir) + '/') ? theirs : null, join(out, 'last.png'), shots),
  };
  writeFileSync(join(out, 'repro.json'), JSON.stringify(repro, null, 1) + '\n');
  return { ran: true, fc, repro, out };
}

// ── selftest: made-up bundles against a made-up corpus ──────────────────
// The corpus is committed fixtures and zips built here; wie_validate is a shell script that says
// what a run of each would have said, so the lock rules are fed runs without a locked game on disk.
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
while [ $# -gt 1 ]; do
  case "$1" in --shotdir) shots=$2;; --screenshot) last=$2;; --export-saves) blob=$2;; esac
  shift
done
case "$f" in
  *phone-quits*) echo '{"result":"PASS","stop":"clean exit","paints":7}';;
  *wall*) i=0; while [ $i -lt 250 ]; do echo 'WARN stub MC_netConnect(0x1, 0xa)' >&2; i=$((i+1)); done
     echo '{"result":"PASS","stop":"deadline","paints":5}';;
  *) [ -n "$last" ] && cp "${join(tmp, 'frame.png')}" "$last" && cp "$last" "$shots/x__t005.0.png" && cp "$last" "$shots/x__t010.0.png" && printf WIESAV01 > "$blob"
     echo '{"result":"PASS","stop":"deadline","paints":5,"content":true,"ticks":900,"audio":{"plays":3,"empty_plays":1}}';;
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
    );
    mkdirSync(join(corpus, 'recipes-progress'));
    writeFileSync(join(corpus, 'recipes-progress', `${same.slice(0, 12)}.keys`), `# a recipe written for a long run\n${'OK:1 '.repeat(100)}`);
    const cut = (await run(withShot, { ...opts, secs: 20 })).repro;
    cases.push(['a recipe is chosen by the sha12 in its name, and cut at --secs', cut.recipe.source === `recipes-progress/${same.slice(0, 12)}.keys` && cut.run.secs >= 20 && cut.run.secs < 22 && /^(OK:1 ?)+$/.test(cut.recipe.keys)]);
    cases.push(['an explicit --keys runs exactly those', (await run(withShot, { ...opts, keys: 'OK:1 WAIT:2' })).repro.recipe.keys === 'OK:1 WAIT:2']);
    let threw = null;
    try {
      await filecheck(bundle('bad', { v: 2, game_sha256: same }), opts);
    } catch (e) {
      threw = e;
    }
    cases.push(['a bundle of another version is not judged', threw instanceof Unmeasured]);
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
      console.log(`report-repro filecheck: ${fc.verdict} (match ${fc.match}${fc.match_by ? ` by ${fc.match_by}` : ''} · file ${fc.corpus_sha256?.slice(0, 12) ?? '-'} · lock ${fc.lock} · netwall ${fc.netwall} · compat ${fc.compat?.status ?? '-'} · pin ${fc.pin_delta})`);
    } else if (cmd === 'run' && dir) {
      const res = await run(dir, o);
      if (!res.ran) {
        console.log(`report-repro run: not run — filecheck verdict ${res.fc.verdict}`);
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
