#!/usr/bin/env node
// Intake verify kit: a game file nobody reported and the support list does not hold (a bundle
// directory) -> «works · works in part · does not yet (why) · needs a hand at the keys · locked ·
// behind a server that is gone · not a game», decided by headless runs of the file as it came, and for
// the first two the draft of its support-list row.
//
// ── Local only ───────────────────────────────────────────────────────────────
// A bundle is `~/.local/share/fp-intake/<sha256>/` (contract: `~/orchestrator/planning/
// featurephone-catalog-lead-v1.md` §6.3): `game.bin`, the file as the player's library held it, and
// `meta.json`. Both are input, read as data. `game.bin` is read where it lies — never copied,
// unpacked to disk, repacked, renamed or unlocked — and the engine is handed a link to it named
// `<sha12>.<zip|jar>` in a scratch directory that is gone when the run returns, so frames, result
// lines and error text carry that name. Everything this writes stays in the bundle directory
// (`verify.json`, `compat-row.json`, `verify/`), and a bundle inside this repository is refused: game
// bytes and game frames never reach git, CI or a PR (Constraint 9). What it prints names a file by its
// sha256's first 12 and says nothing of its title. Nothing leaves this machine.
//
// ── Usage ────────────────────────────────────────────────────────────────────
//   node scripts/intake-verify.mjs <bundle dir>... [--max N] [--force] [--keys <file|list>]
//   node scripts/intake-verify.mjs --batch <parent dir> [--max N] [--force]
//       every bundle under <parent dir> that has no verify.json yet (all of them with --force), in
//       name order, at most N. rc 0 = each one judged · 2 = one or more could not be measured (no
//       verify.json for those: `verify/unmeasured.json` says why — run again) · 3 = the call cap was
//       reached with bundles left (run again; what is done is kept).
//   node scripts/intake-verify.mjs make-bundle <game file> <parent dir>
//       a rehearsal bundle of the same shape from a file on this Mac (its bytes copied as they are).
//   node scripts/intake-verify.mjs selftest [--shell-compat <otterpebble …/lib/compat.json>]
//       no game file; needs the wie_identify binary.
//   options: [--bin target/release/wie_validate] [--identify-bin target/release/wie_identify]
//            [--jobs <= 3] [--play-secs 600] [--long 600] [--budget 900] [--max-calls 60] [--no-lease] [--pin <sha>]
//
// Build the two binaries first (`cargo build --release -p wie_cli -p wie_identify --bin wie_validate --bin wie_identify`).
// ★Do not wrap this in `build-slot`: it is its own driver. A bundle that plays takes about 24 minutes
// of emulator time, so the work is cut into calls of --budget seconds and each call takes one
// `build-slot run --long` lease and gives it back (CLAUDE.md «측정 스윕» — a phase, never the whole
// sweep). Stages already measured are kept in `verify/` and skipped, so a cut changes when a stage is
// run, never what it measures. Inside a call it holds the census's host lock and runs at most --jobs
// emulators (default half the cores, at most 3). --no-lease runs the calls bare.
//
// ── What is run, in this order, and where it stops ───────────────────────────
//   review   `reviewArchive` of report-repro.mjs (whole archive · entry and unpacked-size limits · no
//            entry named out of it), then `wie_identify` names the loader. A file with a reason is
//            `not-a-game` and nothing of the engine runs it.
//   lock     the census's `lockOf` / `lockVerdict`, called as they are. An encrypted container is
//            `locked` by its bytes; a purchase check needs the two probes.
//   probes   the census's pair (A = 27 keys, B = none, 30 s each). A title that keeps asking for its
//            server (`netWall`, or the census's hand table) is `network-wall`. Nothing is unlocked and
//            no server is answered here: both verdicts end the run.
//   axes     the census's `judgeRuns`. boot or render not ok -> `not-yet`, with the stage that failed,
//            the engine's own error text and the last frame (`failure`). A keyed probe that failed
//            after painting -> `limited`.
//   play     the census's progress policy for --play-secs (generic keys; one escape only after 60 s
//            without a new screen), judged as the census does: `stuck` when the last third brought no
//            never-seen screen, and only when a second run agrees. Not reached -> `needs-play`: the
//            generic key order is this tool's ceiling, not the title's, so a lane plays it by hand
//            (`--keys <recipe>` then runs the recipe ahead of the same policy and rewrites verify.json).
//            Keys that change no screen in probe A are `needs-play` too. A policy run that ends on a
//            FAIL line is a long keyed run that failed: it stands in for the long run -> `limited`.
//   long     the census's long run (--long seconds): ok -> `playable` · error -> `limited` · the guest
//            quit before the time was served -> `needs-play`.
// Each stage leaves its frames: `captures` names one per stage reached (boot · first-screen · menu ·
// play) and the last frame of the last run.
//
// ── verify.json ──────────────────────────────────────────────────────────────
//   v 1 · sha256 · verdict (playable · limited · not-yet · needs-play · locked · network-wall ·
//   not-a-game) · reasons [codes, see REASONS] · axes (the list's names and words: boot · render ·
//   input · longplay · sound · speed = ok/no/unknown, progress = ok/stuck when measured; null when
//   nothing was run) · measured (the same axes in the census's words) · wiePin (the engine commit) ·
//   captures {boot, first-screen, menu, play, last} (paths inside the bundle, or null) · seconds
//   (emulator wall time spent on this file) · timing {stage: seconds} · stages [{stage, ok, capture}]
//   · failure {stage, run, result, stop, error, wall, capture} or null — always set on `not-yet`, and
//   on a `limited` whose cause is an engine error · play {reached, by, window_secs, last_new_secs,
//   stall_secs, distinct_screens, recipe} or null · identity {container, platform, model, contentKey,
//   title} · file_review · lock · netwall · net_connects · runs {A,B,P,P2,L: what each counted} ·
//   row_check (what the list's own checker says of the draft row; [] = it passes) · notes · generatedAt.
// compat-row.json (playable · limited only): one row with the key set of a list row. `title` is what
// the file's own descriptor names it; `knownIssues_ko` holds the census's axis sentences and nothing
// written by hand; `changes` is empty. A recipe run ships no `progress` (the contract's rule).
import { execFileSync, spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { copyFileSync, existsSync, lstatSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, realpathSync, rmSync, statSync, symlinkSync, writeFileSync } from 'node:fs';
import { cpus, homedir, tmpdir } from 'node:os';
import { basename, join, relative, resolve, sep } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { crc32, deflateSync } from 'node:zlib';

import {
  HAND_WALL,
  hostLock,
  jobsFor,
  judgeRuns,
  knownIssues,
  LOCK,
  lockOf,
  lockVerdict,
  longplay,
  netConnects,
  netWall,
  PHONE_CHECK,
  probe,
  progress,
  progressCurve,
  progressRun,
  status,
  uncaughtOf,
  wallOf,
  zipEntries,
} from './playability-census.mjs';
import { contractAxes, fromCensus, validateCompat } from './player-data.mjs';
import { identify, MAX_EXPANDED, MAX_FILE_BYTES, reviewArchive, zipOf } from './report-repro.mjs';

const ROOT = fileURLToPath(new URL('..', import.meta.url));
const SELF = fileURLToPath(import.meta.url);
const SLOT = join(homedir(), 'orchestrator-live/bin/build-slot');
const read = (p) => (existsSync(p) ? JSON.parse(readFileSync(p, 'utf8')) : null);
const write = (p, v) => writeFileSync(p, JSON.stringify(v, null, 1) + '\n');
const sha256 = (buf) => createHash('sha256').update(buf).digest('hex');
const HEX64 = /^[0-9a-f]{64}$/;

export const VERDICTS = ['playable', 'limited', 'not-yet', 'needs-play', 'locked', 'network-wall', 'not-a-game'];
// Every code `reasons` can carry, by the verdict it explains.
export const REASONS = {
  'not-a-game': ['too-large', 'not-an-archive', 'broken-archive', 'too-many-entries', 'expands-too-large', 'path-escape', 'not-a-game'],
  locked: ['lock-drm', 'lock-phone'],
  'network-wall': ['net-wall', 'net-wall-listed'],
  'not-yet': ['boot-fail', 'render-none', 'render-uniform'],
  limited: ['probe-error', 'play-error', 'longplay-error'],
  'needs-play': ['input-none', 'play-not-reached', 'longplay-short'],
  playable: [],
};

/** rc 2: nothing was judged — the bundle is not one, a binary is missing, the host starved a probe. */
class Unmeasured extends Error {}
/** The call's budget is spent: this bundle goes on in the next call. */
class More extends Error {}

// ── what the file calls itself ───────────────────────────────────────────────
// The shell's rule (otterpebble `apps/featurephone/lib/game-ident.ts`): the first descriptor in the
// archive — a jar's manifest, or a carrier package's `__adf__` · `app_info` · `*.msd` — read as
// `key: value` lines, and of those the name alone. A package with none is asked for its jar's manifest.
const DESCRIPTOR = /^META-INF\/MANIFEST\.MF$|(^|\/)(__adf__|app_info)$|\.msd$/i;
function decodeText(bytes) {
  try {
    return new TextDecoder('utf-8', { fatal: true }).decode(bytes);
  } catch {
    return new TextDecoder('euc-kr').decode(bytes);
  }
}
function nameIn(text) {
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
  return pick('midlet-name') ?? pick('name');
}
export function titleOf(buf) {
  try {
    const entries = zipEntries(buf);
    const named = (list) => {
      const d = list.find((e) => DESCRIPTOR.test(e.name));
      return d ? nameIn(decodeText(d.data())) : null;
    };
    const jar = entries.find((e) => /\.jar$/i.test(e.name));
    return named(entries) ?? (jar ? named(zipEntries(jar.data())) : null);
  } catch {
    return null;
  }
}

// ── frames ───────────────────────────────────────────────────────────────────
const shotTime = (n) => {
  const m = /__t(\d+\.\d)\.png$/.exec(n);
  return m ? Number(m[1]) : null;
};
const pngs = (dir) => (existsSync(dir) ? readdirSync(dir).filter((f) => f.endsWith('.png')).sort() : []);
const timedShots = (dir) => pngs(dir).filter((f) => shotTime(f) !== null).sort((a, b) => shotTime(a) - shotTime(b));

function captures(dir, d, runs, playRun) {
  const rel = (run, f) => (f ? relative(dir, join(d, run, f)) : null);
  const b = timedShots(join(d, 'B'));
  const a = pngs(join(d, 'A'));
  const unkeyed = new Set(runs.B?.shots ?? []);
  // The keyed run's `00_boot` frame is taken before any key: it is not what a key brought.
  const novel = a.filter((f) => !/__00_boot\.png$/.test(f)).find((f) => !unkeyed.has(sha256(readFileSync(join(d, 'A', f)))));
  let play = null;
  if (playRun) {
    const r = runs[playRun];
    const at = progressCurve(r).lastNew;
    play = (r.shot_names ?? []).find((n) => shotTime(n) === at) ?? null;
  }
  const lastRun = ['L', 'P2', 'P', 'A', 'B'].find((n) => runs[n] && pngs(join(d, n)).length);
  const last = lastRun && (timedShots(join(d, lastRun)).at(-1) ?? pngs(join(d, lastRun)).at(-1));
  return {
    boot: rel('B', b[0]) ?? rel('A', a[0]),
    'first-screen': rel('B', b.at(-1)),
    menu: rel('A', novel),
    play: rel(playRun, play),
    last: lastRun ? rel(lastRun, last) : null,
  };
}

const counted = (r) =>
  r && {
    result: r.result ?? null,
    stop: r.stop ?? null,
    reason: r.reason ?? null,
    paints: r.paints ?? 0,
    ticks: r.ticks ?? null,
    input_steps: r.input_steps ?? null,
    input_steps_total: r.input_steps_total ?? null,
    relaunches: r.relaunches ?? null,
    plays: r.audio ? r.audio.plays - (r.audio.empty_plays ?? 0) : null,
    net_connects: r.net_connects ?? null,
    uncaught_threads: r.uncaught_threads ?? null,
    load1: typeof r.load1 === 'number' ? Math.round(r.load1 * 10) / 10 : null,
  };

// ── one bundle ───────────────────────────────────────────────────────────────
function headPin() {
  try {
    return execFileSync('git', ['rev-parse', 'HEAD'], { cwd: ROOT, encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'] }).trim();
  } catch {
    return null;
  }
}
function needBin(path, what) {
  if (!existsSync(path)) throw new Unmeasured(`${what} is not built at ${path} — cargo build --release -p wie_cli -p wie_identify --bin wie_validate --bin wie_identify`);
}
// Captures and game bytes stay outside git: a bundle anywhere inside this repository's tree is not judged.
const insideRepo = (dir) => {
  const [real, root] = [realpathSync(dir), realpathSync(ROOT)];
  return (real + sep).startsWith(root.endsWith(sep) ? root : root + sep);
};

/**
 * Judge one bundle and write its verify.json (and compat-row.json). Stages found in `verify/` are
 * not run again. Throws `More` when `o.over()` says the call's budget is spent, `Unmeasured` when
 * there is nothing to say about the file.
 */
export async function verifyBundle(dir, o) {
  const game = join(dir, 'game.bin');
  if (!lstatSync(game, { throwIfNoEntry: false })?.isFile()) throw new Unmeasured('no-game-file'); // a link is not the file
  if (insideRepo(dir)) throw new Unmeasured('bundle-inside-repo');
  const meta = (() => {
    try {
      return read(join(dir, 'meta.json')) ?? {};
    } catch {
      return {};
    }
  })();
  const claimed = [basename(dir), meta.sha256].map((v) => String(v ?? '').toLowerCase()).filter((v) => HEX64.test(v));
  const d = join(dir, 'verify');
  const pin = o.pin ?? headPin();
  // Runs of another engine are not mixed into this one's verdict.
  if (existsSync(join(d, 'pin')) && readFileSync(join(d, 'pin'), 'utf8').trim() !== String(pin)) rmSync(d, { recursive: true, force: true });
  mkdirSync(d, { recursive: true });
  writeFileSync(join(d, 'pin'), `${pin}\n`);
  rmSync(join(d, 'unmeasured.json'), { force: true });

  const out = { v: 1, sha256: null, verdict: null, reasons: [], axes: null, measured: null, wiePin: pin, captures: { boot: null, 'first-screen': null, menu: null, play: null, last: null }, seconds: 0, timing: {}, stages: [], failure: null, play: null, identity: null, file_review: null, lock: 'none', netwall: false, net_connects: null, runs: {}, row_check: null, notes: [], generatedAt: null };
  const timing = () => read(join(d, 'timing.json')) ?? {};
  const finish = (verdict, reasons, row = null) => {
    Object.assign(out, { verdict, reasons, timing: timing(), generatedAt: new Date().toISOString() });
    out.seconds = Math.round(Object.values(out.timing).reduce((a, b) => a + b, 0) * 10) / 10;
    if (row) write(join(dir, 'compat-row.json'), row);
    else rmSync(join(dir, 'compat-row.json'), { force: true });
    write(join(dir, 'verify.json'), out);
    return out;
  };

  const bytes = statSync(game).size;
  if (bytes > MAX_FILE_BYTES) {
    out.sha256 = claimed[0] ?? null; // not read: the name it came under is all that is known of it
    out.file_review = { bytes, archive: null, expanded_bytes: null, entries: null };
    return finish('not-a-game', ['too-large']);
  }
  const buf = readFileSync(game);
  const sha = sha256(buf);
  // The directory and meta.json name the file that was queued; other bytes are another file, and no
  // verdict about the queued one.
  if (claimed.some((c) => c !== sha)) throw new Unmeasured('sha-mismatch');
  const sha12 = sha.slice(0, 12);
  out.sha256 = sha;

  const isZip = buf.length >= 4 && (buf.readUInt32LE(0) === 0x04034b50 || buf.lastIndexOf(Buffer.from('PK\x05\x06', 'latin1')) >= 0);
  const { classes, reason: refused, ...seen } = isZip ? reviewArchive(buf) : { classes: 0, reason: 'not-an-archive', archive: null, expanded_bytes: null, entries: null };
  out.file_review = { bytes, ...seen };
  if (refused) return finish('not-a-game', [refused]);

  needBin(o.identifyBin, 'wie_identify');
  const scratch = mkdtempSync(join(tmpdir(), 'wie-intake-'));
  try {
    // The container is how the player's shell loaded the file. meta.json's contentKey says which
    // (`zip:` · `jar:`); without it a carrier package is tried first, then a jar on its own —
    // `identify` calls every bare jar J2ME, so that one has to hold a class as well.
    const said = /^(zip|jar):/.exec(String(meta.contentKey ?? ''))?.[1];
    let link = null;
    for (const ext of said ? [said] : ['zip', 'jar']) {
      const at = join(scratch, `${sha12}.${ext}`);
      symlinkSync(realpathSync(game), at);
      const [contentKey, platform, model] = identify(o.identifyBin, [at])[0];
      if (platform && (ext === 'zip' || platform !== 'J2ME' || classes > 0)) {
        out.identity = { container: ext, platform, model, contentKey, title: titleOf(buf) };
        link = at;
        break;
      }
    }
    if (!link) return finish('not-a-game', ['not-a-game']);
    if (typeof meta.contentKey === 'string' && meta.contentKey !== out.identity.contentKey) out.notes.push('meta-contentkey-differs');

    const found = lockOf(link);
    if (found === 'drm') {
      out.lock = 'drm';
      return finish('locked', ['lock-drm']);
    }

    needBin(o.bin, 'wie_validate');
    const t = { sha, path: link };
    const stage = async (name, done, fn) => {
      if (done()) return;
      if (o.over?.()) throw new More();
      const t0 = Date.now();
      await fn();
      write(join(d, 'timing.json'), { ...timing(), [name]: Math.round((timing()[name] ?? 0) * 10 + (Date.now() - t0) / 100) / 10 });
    };
    const run = (n) => read(join(d, `${n}.json`));
    const probed = () => !!run('A') && !!run('B');
    // A probe the host starved is left unrecorded by the census: once more, then it is this call's «could not measure».
    for (let i = 0; i < 2 && !probed(); i++) await stage('probes', probed, () => probe(t, d, o.bin));
    if (!probed()) throw new Unmeasured('starved-probe');
    const runs = { A: run('A'), B: run('B') };
    const describe = (playRun = null) => {
      const j = judgeRuns(runs, d, sha);
      Object.assign(out, { measured: j.ax, axes: contractAxes(j.ax), runs: Object.fromEntries(Object.entries(runs).map(([k, r]) => [k, counted(r)])), captures: captures(dir, d, runs, playRun) });
      out.stages = [
        ['boot', j.ax.boot === 'ok', 'boot'],
        ['first-screen', j.ax.boot === 'ok' && j.ax.render === 'ok', 'first-screen'],
        ['menu', j.ax.input === 'ok', 'menu'],
        ['play', !!out.play?.reached, 'play'],
      ].map(([name, ok, shot]) => ({ stage: name, ok, capture: ok ? out.captures[shot] : null }));
      return j;
    };
    const failure = (name, n, error = runs[n].reason ?? null) => ({ stage: name, run: n, result: runs[n].result ?? null, stop: runs[n].stop ?? null, error, wall: wallOf(error, join(d, `${n}.stderr`)), capture: out.captures.last });

    const lock = lockVerdict(found, [runs.A, runs.B]);
    out.net_connects = netConnects(runs.A, join(d, 'A.stderr'));
    const wall = netWall(out.net_connects) ? 'net-wall' : sha12 in HAND_WALL ? 'net-wall-listed' : null;
    let j = describe();
    if (lock) {
      out.lock = lock;
      return finish('locked', [`lock-${lock}`]);
    }
    if (wall) {
      out.netwall = true;
      return finish('network-wall', [wall]);
    }
    if (j.ax.boot !== 'ok' || j.ax.render !== 'ok') {
      const [code, name] = j.ax.boot !== 'ok' ? ['boot-fail', 'boot'] : [`render-${j.ax.render}`, 'first-screen'];
      out.failure = failure(name, 'A');
      return finish('not-yet', [code]);
    }

    // From here the file boots and draws. A row is drafted from the census's own rules and words.
    const row = (j, st, recipe) => {
      const ax = recipe ? Object.fromEntries(Object.entries(j.ax).filter(([k]) => k !== 'progress')) : j.ax;
      const made = fromCensus({
        generatedAt: new Date().toISOString(),
        enginePin: pin,
        // sha12 '' on purpose: the census's per-title hand notes are sentences a person wrote.
        entries: [{ sha256: sha, contentKey: out.identity.contentKey, platform: out.identity.platform, model: runs.A.lgt_compile_model ?? out.identity.model ?? null, title: out.identity.title ?? '', status: st, axes: ax, knownIssues_ko: knownIssues(ax, st, '', null, null), changes: [] }],
      });
      out.row_check = validateCompat(made).map((e) => e.replace(/^compat\.entries\[0\]: /, ''));
      return made.entries[0];
    };
    const settle = (verdict, reasons, recipe) => {
      const st = status(j.ax);
      if (verdict === 'playable' || verdict === 'limited') {
        if (st !== verdict) throw new Error(`${sha12}: verdict ${verdict} but the census rules say ${st}`);
        return finish(verdict, reasons, row(j, st, recipe));
      }
      return finish(verdict, reasons);
    };

    if (j.ax.longplay === 'error') {
      out.failure = failure('menu', 'A');
      return settle('limited', ['probe-error']);
    }
    if (j.ax.input !== 'ok') return settle('needs-play', ['input-none']);

    // --keys: the lane's recipe goes ahead of the policy and of the long loop, as the census's `--titles` does.
    let recipe = null;
    if (o.keys) {
      recipe = join(d, 'recipe.keys');
      writeFileSync(recipe, existsSync(o.keys) ? readFileSync(o.keys, 'utf8') : `${o.keys}\n`);
    }
    const spec = { secs: o.playSecs, keys: recipe };
    await stage('play', () => !!run('P'), () => progress(t, spec, d, o.bin, 'P'));
    runs.P = run('P');
    // One slow run on a loaded host reads exactly like a stall: a `stuck` is asked again, as the census asks.
    if (progressRun(runs.P) === 'stuck') {
      await stage('play2', () => !!run('P2'), () => progress(t, spec, d, o.bin, 'P2'));
      runs.P2 = run('P2');
    }
    const verdicts = ['P', 'P2'].filter((n) => runs[n]).map((n) => [n, progressRun(runs[n])]);
    const playRun = verdicts.find(([, v]) => v === 'ok')?.[0] ?? null;
    const crashed = verdicts.find(([, v]) => v === 'error')?.[0] ?? null;
    const shown = runs[playRun ?? verdicts.at(-1)[0]];
    const curve = progressCurve(shown);
    out.play = { reached: !!playRun, by: recipe ? 'recipe' : 'generic-keys', window_secs: shown.secs, last_new_secs: curve.lastNew, stall_secs: curve.stall, distinct_screens: curve.distinct, recipe: recipe ? readFileSync(recipe, 'utf8').trim() : null };
    if (!playRun && crashed) {
      runs.L = runs[crashed]; // a long keyed run that ended on a FAIL line: the long run's verdict, without another 10 minutes
      j = describe();
      delete out.runs.L;
      out.failure = failure('play', crashed);
      return settle('limited', ['play-error'], recipe);
    }
    if (!playRun) {
      j = describe();
      return settle('needs-play', ['play-not-reached'], recipe);
    }

    await stage('long', () => !!run('L'), async () => {
      await longplay(t, { keys: recipe }, d, o.bin, o.long);
      for (const f of pngs(join(d, 'L'))) if (shotTime(f) === null) rmSync(join(d, 'L', f)); // one per key: the timed ones are the record
    });
    runs.L = run('L');
    j = describe(playRun);
    if (j.ax.longplay === 'error') {
      const died = runs.L.result !== 'FAIL' && existsSync(join(d, 'L.stderr')) ? uncaughtOf(readFileSync(join(d, 'L.stderr'), 'latin1')) : null;
      out.failure = failure('play', 'L', runs.L.result === 'FAIL' ? runs.L.reason : `guest thread died: ${died ?? ''}`.trim());
      return settle('limited', ['longplay-error'], recipe);
    }
    if (j.ax.longplay !== 'ok') return settle('needs-play', ['longplay-short'], recipe);
    return settle('playable', [], recipe);
  } finally {
    rmSync(scratch, { recursive: true, force: true });
  }
}

// ── a call: the bundles it was given, inside one lease ───────────────────────
const line = (dir, text) => console.log(`intake-verify: ${basename(dir).slice(0, 12)} ${text}`);
async function phase(dirs, o) {
  const t0 = Date.now();
  await hostLock(LOCK);
  const over = () => o.budget !== undefined && Date.now() - t0 > o.budget * 1000;
  let [i, more, unmeasured] = [0, 0, 0];
  await Promise.all(
    Array.from({ length: Math.min(o.jobs, dirs.length) }, async () => {
      while (i < dirs.length) {
        const dir = dirs[i++];
        if (existsSync(join(dir, 'verify.json'))) continue;
        try {
          const v = await verifyBundle(dir, { ...o, over });
          line(dir, `${v.verdict}${v.reasons.length ? ` [${v.reasons.join(' ')}]` : ''} ${v.seconds}s`);
        } catch (e) {
          if (e instanceof More) more++;
          else if (e instanceof Unmeasured) {
            unmeasured++;
            if (existsSync(join(dir, 'verify'))) write(join(dir, 'verify', 'unmeasured.json'), { reason: e.message, at: new Date().toISOString() });
            line(dir, `UNMEASURED — ${e.message}`);
          } else throw e;
        }
      }
    }),
  );
  return more ? 3 : unmeasured ? 2 : 0;
}

// ── the driver: one lease per call, until nothing is left ────────────────────
const MAX_CALLS = 60; // a bundle that plays is two to three calls: 60 is hours of leases, a runaway loop's stop
const median = (xs) => {
  const s = [...xs].sort((a, b) => a - b);
  return s.length ? (s.length % 2 ? s[(s.length - 1) / 2] : (s[s.length / 2 - 1] + s[s.length / 2]) / 2) : null;
};
function drive(o) {
  const t0 = Date.now();
  let dirs = o.dirs.map((p) => resolve(p));
  if (o.batch) {
    const parent = resolve(o.batch);
    dirs = readdirSync(parent, { withFileTypes: true }).filter((e) => e.isDirectory() && existsSync(join(parent, e.name, 'game.bin'))).map((e) => join(parent, e.name)).sort();
  }
  if (o.force || o.keys) {
    // --keys re-runs what the recipe changes (the play and long runs); the probes hold no recipe.
    for (const dir of dirs) {
      for (const f of ['verify.json', 'compat-row.json']) rmSync(join(dir, f), { force: true });
      if (o.force) rmSync(join(dir, 'verify'), { recursive: true, force: true });
      else for (const n of ['P', 'P2', 'L']) for (const f of [n, `${n}.json`, `${n}.stderr`, `${n}.keys`]) rmSync(join(dir, 'verify', f), { recursive: true, force: true });
    }
  }
  const done = dirs.filter((dir) => existsSync(join(dir, 'verify.json')));
  const todo = dirs.filter((dir) => !done.includes(dir)).slice(0, o.max ?? Infinity);
  console.log(`intake-verify: ${dirs.length} bundles · ${done.length} already judged · ${todo.length} to judge${o.max !== undefined ? ` (--max ${o.max})` : ''}`);
  if (!todo.length) return 0;
  const pass = ['--bin', o.bin, '--identify-bin', o.identifyBin, '--jobs', String(o.jobs), '--play-secs', String(o.playSecs), '--long', String(o.long), '--budget', String(o.budget), ...(o.pin ? ['--pin', o.pin] : []), ...(o.keys ? ['--keys', existsSync(o.keys) ? resolve(o.keys) : o.keys] : [])];
  const lease = !o.noLease && existsSync(SLOT);
  let rc = 3;
  let calls = 0;
  for (; rc === 3 && calls < (o.maxCalls ?? MAX_CALLS); calls++) {
    const left = todo.filter((dir) => !existsSync(join(dir, 'verify.json')));
    const args = [SELF, '--phase', ...pass, ...left];
    const r = lease ? spawnSync(SLOT, ['run', '--long', '--', process.execPath, ...args], { stdio: 'inherit' }) : spawnSync(process.execPath, args, { stdio: 'inherit' });
    rc = r.status ?? 2;
    console.error(`intake-verify: call ${calls + 1} rc=${rc}${lease ? ' (build-slot --long)' : ''}`);
  }
  const judged = todo.map((dir) => read(join(dir, 'verify.json'))).filter(Boolean);
  const secs = judged.map((v) => v.seconds);
  const by = Object.fromEntries(VERDICTS.map((v) => [v, judged.filter((x) => x.verdict === v).length]).filter(([, n]) => n));
  console.log(`intake-verify: judged ${judged.length}/${todo.length} ${JSON.stringify(by)} · per file ${median(secs) ?? '-'}s median · ${secs.length ? Math.max(...secs) : '-'}s max · ${Math.round(secs.reduce((a, b) => a + b, 0))}s emulator time · ${Math.round((Date.now() - t0) / 1000)}s wall in ${calls} call${calls === 1 ? '' : 's'}${lease ? ' (lease waits included)' : ''}`);
  return rc;
}

// ── make-bundle: the same shape, from a file on this Mac ─────────────────────
function makeBundle(file, parent, o) {
  needBin(o.identifyBin, 'wie_identify');
  mkdirSync(parent, { recursive: true });
  if (insideRepo(parent)) throw new Unmeasured('a bundle is not made inside this repository');
  const buf = readFileSync(file);
  const sha = sha256(buf);
  const [contentKey, platform] = identify(o.identifyBin, [resolve(file)])[0];
  const dir = join(parent, sha);
  mkdirSync(dir, { recursive: true });
  copyFileSync(file, join(dir, 'game.bin'));
  write(join(dir, 'meta.json'), { sha256: sha, contentKey, platform, size: buf.length, title: titleOf(buf) });
  console.log(`intake-verify make-bundle: ${sha.slice(0, 12)} ${platform ?? '-'} ${buf.length} B`);
}

// ── selftest: made-up bundles, and a validator that says what a run would have said ─────────────
// An 8-bit RGBA PNG as wie_validate writes them (filter 0): `lit` 16×16 cells are white, the rest black.
function png(lit) {
  const chunk = (type, data) => {
    const b = Buffer.concat([Buffer.from(type, 'latin1'), data]);
    const out = Buffer.alloc(8 + data.length + 4);
    out.writeUInt32BE(data.length, 0);
    b.copy(out, 4);
    out.writeUInt32BE(crc32(b), 8 + data.length);
    return out;
  };
  const head = Buffer.alloc(13);
  head.writeUInt32BE(16, 0);
  head.writeUInt32BE(16, 4);
  head.set([8, 6, 0, 0, 0], 8);
  const raw = Buffer.alloc(16 * (1 + 64));
  for (let y = 0; y < 16; y++) for (let x = 0; x < 16; x++) raw.fill(lit.has(y * 16 + x) ? 255 : 0, y * 65 + 1 + x * 4, y * 65 + 1 + x * 4 + 3).writeUInt8(255, y * 65 + 1 + x * 4 + 3);
  return Buffer.concat([Buffer.from('\x89PNG\r\n\x1a\n', 'latin1'), chunk('IHDR', head), chunk('IDAT', deflateSync(raw)), chunk('IEND', Buffer.alloc(0))]);
}
const screen = (k) => png(new Set(Array.from({ length: 16 }, (_, i) => ((k * 16) % 256) + i))); // one row lit per screen: 16 cells apart
// Two rows lit: 120 screens, any two of them at least 32 cells apart — a run that keeps bringing new ones.
const PAIRS = Array.from({ length: 16 }, (_, a) => Array.from({ length: 15 - a }, (_, b) => [a, a + 1 + b])).flat();
const pairScreen = (k) => png(new Set(PAIRS[k].flatMap((row) => Array.from({ length: 16 }, (_, i) => row * 16 + i))));

async function selftest(o) {
  needBin(o.identifyBin, 'wie_identify');
  const tmp = mkdtempSync(join(tmpdir(), 'wie-intake-selftest-'));
  const cases = [];
  try {
    const plan = join(tmp, 'plan');
    const parent = join(tmp, 'fp-intake');
    mkdirSync(plan);
    // The validator: which run it is comes from --shotdir's last part (A · B · P · P2 · L), which file
    // from the name it was handed; it copies that run's planned frames and prints its planned line.
    const bin = join(tmp, 'fake-validate.sh');
    writeFileSync(
      bin,
      `#!/bin/sh
for a; do f=$a; done
while [ $# -gt 1 ]; do case "$1" in --shotdir) shots=$2;; --keys) keys=$2;; esac; shift; done
name=$(basename "$f"); key=\${name%.*}; run=$(basename "$shots"); p="${plan}/$key/$run"
{ printf '%s %s ' "$name" "$run"; shasum -a 256 < "$f" | cut -c1-64; } >> "${plan}/calls"
[ -n "$keys" ] && [ -f "$keys" ] && head -1 "$keys" > "${plan}/$key/$run.keys-head"
[ -d "$p" ] || { echo '{"result":"FAIL","stop":"error","reason":"no plan","paints":0,"ticks":500}'; exit 1; }
for s in "$p"/*.png; do [ -f "$s" ] && cp "$s" "$shots/\${key}__$(basename "$s")"; done
[ -f "$p/stderr" ] && cat "$p/stderr" >&2
cat "$p/line"
`,
      { mode: 0o755 },
    );
    const ok = { result: 'PASS', stop: 'deadline', paints: 5, content: true, ticks: 900, platform: 'ktf', audio: { plays: 3, empty_plays: 1 } };
    const timedName = (s) => `t${s.toFixed(1).padStart(5, '0')}.png`;
    // What each run would have left. A: a boot frame of its own and two key frames, the second one new. B: one screen, 3 s of it.
    const runsOf = {
      A: (line = ok) => ({ line, shots: { '00_boot.png': screen(2), '01_OK.png': screen(0), '02_UP.png': screen(1) } }),
      Aflat: () => ({ line: ok, shots: { '01_OK.png': screen(0) } }),
      B: (line = ok) => ({ line, shots: Object.fromEntries([1, 2, 3].map((s) => [timedName(s), screen(0)])) }),
      moving: (line = { ...ok, result: 'UNMEASURED' }) => ({ line, shots: Object.fromEntries(Array.from({ length: 60 }, (_, i) => [timedName((i + 1) * 10), pairScreen(i)])) }),
      still: () => ({ line: { ...ok, result: 'UNMEASURED' }, shots: Object.fromEntries(Array.from({ length: 60 }, (_, i) => [timedName((i + 1) * 10), screen(0)])) }),
      long: (line = { ...ok, result: 'UNMEASURED' }) => ({ line, shots: { '01_OK.png': screen(0), ...Object.fromEntries([20, 40, 60].map((s) => [timedName(s), screen(s / 20)])) } }),
      none: (line) => ({ line, shots: {} }),
    };
    const fixture = readFileSync(join(ROOT, 'test_data/keydraw_ktf.zip'));
    const own = Object.fromEntries(zipEntries(fixture).map((e) => [e.name, e.data()]));
    let n = 0;
    // A package of its own for each case: the fixture and one more entry, so every case has its own sha256.
    const bundle = (planned, bytes = zipOf({ ...own, [`case-${++n}.txt`]: `${n}` }), more = {}) => {
      const sha = sha256(bytes);
      const dir = join(more.parent ?? parent, more.as ?? sha);
      mkdirSync(dir, { recursive: true });
      writeFileSync(join(dir, 'game.bin'), bytes);
      if (more.meta !== null) write(join(dir, 'meta.json'), { sha256: sha, size: bytes.length, ...more.meta });
      for (const [run, { line, shots, stderr }] of Object.entries(planned)) {
        const p = join(plan, sha.slice(0, 12), run);
        mkdirSync(p, { recursive: true });
        writeFileSync(join(p, 'line'), JSON.stringify(line) + '\n');
        if (stderr) writeFileSync(join(p, 'stderr'), stderr);
        for (const [name, body] of Object.entries(shots)) writeFileSync(join(p, name), body);
      }
      return { dir, sha, bytes };
    };
    const opts = { ...o, bin, playSecs: 600, long: 60, pin: 'a'.repeat(40) };
    const calls = (b) => (existsSync(join(plan, 'calls')) ? readFileSync(join(plan, 'calls'), 'utf8').trim().split('\n').filter((l) => l.startsWith(b.sha.slice(0, 12))).map((l) => l.split(' ')[1]) : []);
    const judge = async (b, more = {}) => {
      try {
        return await verifyBundle(b.dir, { ...opts, ...more });
      } catch (e) {
        return { threw: e };
      }
    };
    const rowOf = (b) => read(join(b.dir, 'compat-row.json'));

    // ── the seven verdicts ──
    const playable = bundle({ A: runsOf.A(), B: runsOf.B(), P: runsOf.moving(), L: runsOf.long() });
    const vPlay = await judge(playable);
    const rPlay = rowOf(playable);
    cases.push(
      ['a title whose keys move it, whose policy run keeps bringing new screens and whose long run lasts is playable', vPlay.verdict === 'playable' && vPlay.reasons.length === 0 && vPlay.play?.reached === true && vPlay.play.by === 'generic-keys' && vPlay.failure === null],
      ['its runs were the probes, one policy run and the long run, in that order', calls(playable).join() === 'A,B,P,L'],
      ['the long run keeps its timed frames and drops the one-per-key ones', readdirSync(join(playable.dir, 'verify/L')).length === 3 && readdirSync(join(playable.dir, 'verify/L')).every((f) => /__t\d+\.\d\.png$/.test(f))],
      ['every stage left a frame, inside the bundle', ['boot', 'first-screen', 'menu', 'play', 'last'].every((k) => typeof vPlay.captures?.[k] === 'string' && existsSync(join(playable.dir, vPlay.captures[k]))) && vPlay.stages.every((s) => s.ok && s.capture)],
      ['the menu frame is the first a key brought that the unkeyed run never showed — not the boot frame', /02_UP\.png$/.test(vPlay.captures?.menu ?? '')],
      ['the axes carry the list’s names and words, and the census’s beside them', JSON.stringify(Object.keys(vPlay.axes ?? {})) === JSON.stringify(['boot', 'render', 'input', 'longplay', 'sound', 'speed', 'progress']) && vPlay.axes.longplay === 'ok' && vPlay.axes.speed === 'unknown' && vPlay.measured.speed === 'n/a'],
      ['the pin, the time spent and the file’s own sha256 are there', vPlay.wiePin === opts.pin && vPlay.sha256 === playable.sha && vPlay.seconds >= 0 && ['probes', 'play', 'long'].every((k) => k in vPlay.timing)],
      ['a playable file comes with a row draft the list’s own checker passes', rPlay?.status === 'playable' && rPlay.sha256 === playable.sha && rPlay.knownIssues_ko.length === 0 && rPlay.changes.length === 0 && /^zip:[0-9a-f]{32}$/.test(rPlay.contentKey) && rPlay.platform === 'KTF' && vPlay.row_check?.length > 0 && vPlay.row_check.every((e) => /^empty (title|game|fileTitle)/.test(e))],
    );
    // The fixture's descriptor names nothing, so the draft above has no title — said by the checker, not papered over.
    const named = bundle({ A: runsOf.A(), B: runsOf.B(), P: runsOf.moving(), L: runsOf.long() }, zipOf({ ...own, __adf__: Buffer.concat([own.__adf__, Buffer.from('\r\nName:Self Test [1.0]\r\n')]) }));
    const vNamed = await judge(named);
    const rNamed = rowOf(named);
    cases.push(['the title is the name the file’s descriptor gives, markers off, the name as found kept beside it', vNamed.identity?.title === 'Self Test [1.0]' && rNamed?.fileTitle === 'Self Test [1.0]' && rNamed.title === 'Self Test' && rNamed.game === 'Self Test' && rNamed.variant === null && vNamed.row_check.length === 0]);

    const longFail = bundle({ A: runsOf.A(), B: runsOf.B(), P: runsOf.moving(), L: runsOf.long({ ...ok, result: 'FAIL', stop: 'error', reason: 'tick error: java.lang.NullPointerException\n at java/lang/Thread.run()V' }) });
    const vLong = await judge(longFail);
    cases.push(['a long run that fails is limited: a row with its sentence, and the failure for a fix ticket', vLong.verdict === 'limited' && vLong.reasons.join() === 'longplay-error' && vLong.failure?.stage === 'play' && vLong.failure.run === 'L' && /NullPointerException/.test(vLong.failure.error) && typeof vLong.failure.capture === 'string' && rowOf(longFail)?.status === 'limited' && rowOf(longFail).axes.longplay === 'no' && rowOf(longFail).knownIssues_ko.length === 1]);
    const playFail = bundle({ A: runsOf.A(), B: runsOf.B(), P: runsOf.moving({ ...ok, result: 'FAIL', stop: 'error', reason: 'panicked at wie_backend' }) });
    const vPlayFail = await judge(playFail);
    cases.push(['a policy run that fails stands in for the long run: limited, and no long run is made', vPlayFail.verdict === 'limited' && vPlayFail.reasons.join() === 'play-error' && vPlayFail.failure?.run === 'P' && calls(playFail).join() === 'A,B,P' && rowOf(playFail)?.axes.longplay === 'no' && rowOf(playFail).axes.progress === 'stuck' && !('L' in vPlayFail.runs)]);
    const probeFail = bundle({ A: runsOf.A({ ...ok, result: 'FAIL', stop: 'error', reason: 'panic in key handler' }), B: runsOf.B() });
    const vProbeFail = await judge(probeFail);
    cases.push(['a keyed probe that fails after painting is limited, with nothing more run', vProbeFail.verdict === 'limited' && vProbeFail.reasons.join() === 'probe-error' && vProbeFail.failure?.stage === 'menu' && calls(probeFail).join() === 'A,B' && rowOf(probeFail)?.status === 'limited']);

    const dead = { result: 'FAIL', stop: 'error', reason: 'tick error: Unsupported svc 0x12\nR0: 0x1', paints: 0, ticks: 400 };
    const noBoot = bundle({ A: runsOf.none(dead), B: runsOf.none(dead) });
    const vNoBoot = await judge(noBoot);
    cases.push(['a file that never draws and fails is not-yet: the stage, the engine’s words, and no row', vNoBoot.verdict === 'not-yet' && vNoBoot.reasons.join() === 'boot-fail' && vNoBoot.failure?.stage === 'boot' && /Unsupported svc/.test(vNoBoot.failure.error) && /^tick error: Unsupported svc [^\d]*$/.test(vNoBoot.failure.wall) && vNoBoot.failure.capture === null && !existsSync(join(noBoot.dir, 'compat-row.json')) && calls(noBoot).join() === 'A,B' && vNoBoot.stages.every((s) => !s.ok)]);
    const flat = { ...ok, content: false };
    const uniform = bundle({ A: runsOf.Aflat(), B: runsOf.B() });
    for (const r of ['A', 'B']) writeFileSync(join(plan, uniform.sha.slice(0, 12), r, 'line'), JSON.stringify(flat));
    const vUniform = await judge(uniform);
    cases.push(['a file that paints one colour only is not-yet at its first screen, with the last frame', vUniform.verdict === 'not-yet' && vUniform.reasons.join() === 'render-uniform' && vUniform.failure?.stage === 'first-screen' && typeof vUniform.failure.capture === 'string' && vUniform.stages[0].ok && !vUniform.stages[1].ok]);

    const stuck = bundle({ A: runsOf.A(), B: runsOf.B(), P: runsOf.still(), P2: runsOf.still() });
    const vStuck = await judge(stuck);
    cases.push(['generic keys that stop bringing new screens, twice, are needs-play — not limited, not not-yet, no row', vStuck.verdict === 'needs-play' && vStuck.reasons.join() === 'play-not-reached' && vStuck.play?.reached === false && vStuck.play.stall_secs >= 200 && calls(stuck).join() === 'A,B,P,P2' && !existsSync(join(stuck.dir, 'compat-row.json')) && vStuck.failure === null && vStuck.stages[2].ok && !vStuck.stages[3].ok]);
    const slowOnce = bundle({ A: runsOf.A(), B: runsOf.B(), P: runsOf.still(), P2: runsOf.moving(), L: runsOf.long() });
    const vSlowOnce = await judge(slowOnce);
    cases.push(['one stalled run that its pair overrules is not a stall', vSlowOnce.verdict === 'playable' && calls(slowOnce).join() === 'A,B,P,P2,L' && /verify\/P2\//.test(vSlowOnce.captures.play)]);
    const deaf = bundle({ A: runsOf.Aflat(), B: runsOf.B() });
    const vDeaf = await judge(deaf);
    cases.push(['keys that change no screen are needs-play, with nothing more run', vDeaf.verdict === 'needs-play' && vDeaf.reasons.join() === 'input-none' && calls(deaf).join() === 'A,B']);
    const quits = bundle({ A: runsOf.A(), B: runsOf.B(), P: runsOf.moving(), L: runsOf.long({ ...ok, result: 'UNMEASURED', stop: 'clean exit' }) });
    const vQuits = await judge(quits);
    cases.push(['a long run the guest ended by itself measured nothing: needs-play', vQuits.verdict === 'needs-play' && vQuits.reasons.join() === 'longplay-short' && !existsSync(join(quits.dir, 'compat-row.json'))]);

    const sealed = bundle({}, zipOf(Object.fromEntries(Object.entries(own).map(([k, v]) => [k, /\.jar$/i.test(k) ? 'odcf\0\x02odrm' : v]))));
    const vSealed = await judge(sealed);
    cases.push(['an encrypted container is locked by its bytes: no run at all', vSealed.verdict === 'locked' && vSealed.reasons.join() === 'lock-drm' && vSealed.lock === 'drm' && calls(sealed).length === 0 && vSealed.axes === null]);
    const quit = { result: 'PASS', stop: 'clean exit', paints: 7, content: true, ticks: 300, platform: 'ktf' };
    const checked = bundle({ A: runsOf.A(quit), B: runsOf.B(quit) }, zipOf(Object.fromEntries(Object.entries(own).map(([k, v]) => [k, /\.jar$/i.test(k) ? zipOf({ 'b.class': `..${PHONE_CHECK.join('..')}..` }) : v]))));
    const vChecked = await judge(checked);
    cases.push(['a purchase check that ends the title is locked, and nothing is run past the probes', vChecked.verdict === 'locked' && vChecked.reasons.join() === 'lock-phone' && calls(checked).join() === 'A,B' && !existsSync(join(checked.dir, 'compat-row.json'))]);
    const asks = bundle({ A: { ...runsOf.A(), stderr: 'WARN stub MC_netConnect(0x1, 0xa)\n'.repeat(250) }, B: runsOf.B() });
    const vAsks = await judge(asks);
    cases.push(['a title that keeps asking for its server is network-wall, and nothing is run past the probes', vAsks.verdict === 'network-wall' && vAsks.reasons.join() === 'net-wall' && vAsks.netwall === true && vAsks.net_connects === 250 && calls(asks).join() === 'A,B' && !existsSync(join(asks.dir, 'compat-row.json'))]);

    const refusals = [
      ['a whole archive no loader takes', zipOf({ 'readme.txt': 'hello' }), 'not-a-game'],
      ['a jar with no class in it', zipOf({ 'META-INF/MANIFEST.MF': 'MIDlet-Name: x\r\n' }), 'not-a-game'],
      ['bytes that are no archive', Buffer.from('MIDlet-Name: x\r\nMIDlet-Jar-URL: x.jar\r\n'), 'not-an-archive'],
      ['an archive cut short', fixture.subarray(0, fixture.length - 64), 'broken-archive'],
      ['a small file that unpacks past the limit', zipOf({ 'a.bin': Buffer.alloc(MAX_EXPANDED + 1) }), 'expands-too-large'],
      ['an entry named out of the archive', zipOf({ ...own, 'a/../../b.class': 'x' }), 'path-escape'],
      ['a file past the upload cap', Buffer.alloc(MAX_FILE_BYTES + 1), 'too-large'],
    ];
    for (const [what, bytes, reason] of refusals) {
      const b = bundle({}, bytes);
      const v = await judge(b);
      cases.push([`${what} is not-a-game (${reason}), and never run`, v.verdict === 'not-a-game' && v.reasons.join() === reason && calls(b).length === 0 && read(join(b.dir, 'verify.json')).verdict === 'not-a-game' && !existsSync(join(b.dir, 'compat-row.json'))]);
    }
    const bare = bundle({ A: runsOf.A(), B: runsOf.B(), P: runsOf.moving(), L: runsOf.long() }, zipOf({ 'META-INF/MANIFEST.MF': 'MIDlet-Name: Bare Jar\r\n', 'M.class': 'x' }));
    const vBare = await judge(bare);
    cases.push(['a jar on its own is run as a jar, and keyed as one', vBare.verdict === 'playable' && vBare.identity?.container === 'jar' && vBare.identity.platform === 'J2ME' && /^jar:/.test(vBare.identity.contentKey) && rowOf(bare)?.platform === 'J2ME' && rowOf(bare).title === 'Bare Jar' && readFileSync(join(plan, 'calls'), 'utf8').includes(`${bare.sha.slice(0, 12)}.jar A`)]);

    // ── what is no verdict ──
    const other = bundle({ A: runsOf.A(), B: runsOf.B() }, undefined, { as: 'e'.repeat(64) });
    const vOther = await judge(other);
    const linked = bundle({}, undefined, {});
    rmSync(join(linked.dir, 'game.bin'));
    symlinkSync(join(playable.dir, 'game.bin'), join(linked.dir, 'game.bin'));
    const vLinked = await judge(linked);
    const hungry = { result: 'FAIL', stop: 'deadline', paints: 0, ticks: 3 };
    const starved = bundle({ A: runsOf.none(hungry), B: runsOf.none(hungry) });
    const vStarved = await judge(starved);
    cases.push(
      ['bytes that are not the queued file are not judged', vOther.threw instanceof Unmeasured && vOther.threw.message === 'sha-mismatch' && !existsSync(join(other.dir, 'verify.json')) && calls(other).length === 0],
      ['a link where the file should be is not judged', vLinked.threw instanceof Unmeasured && vLinked.threw.message === 'no-game-file'],
      ['a probe the host starved is asked once more, then it is «could not measure» — never a not-yet', vStarved.threw instanceof Unmeasured && vStarved.threw.message === 'starved-probe' && !existsSync(join(starved.dir, 'verify.json')) && calls(starved).join() === 'A,A'],
      ['a bundle inside this repository is not judged', await (async () => {
        const dir = join(ROOT, 'target', `intake-selftest-${process.pid}`); // git-ignored, and still inside the tree
        mkdirSync(dir, { recursive: true });
        try {
          writeFileSync(join(dir, 'game.bin'), 'x');
          return (await judge({ dir })).threw?.message === 'bundle-inside-repo' && readdirSync(dir).join() === 'game.bin';
        } finally {
          rmSync(dir, { recursive: true, force: true });
        }
      })()],
    );

    // ── the file, the names, the budget ──
    const handed = readFileSync(join(plan, 'calls'), 'utf8').trim().split('\n').filter((l) => l.startsWith(playable.sha.slice(0, 12)));
    cases.push(
      ['the engine is handed that file, under the name the tool made for it', handed.length === 4 && handed.every((l) => l.split(' ')[0] === `${playable.sha.slice(0, 12)}.zip` && l.split(' ')[2] === playable.sha)],
      ['the file is only read: same bytes, and the bundle holds what the contract names', sha256(readFileSync(join(playable.dir, 'game.bin'))) === playable.sha && readdirSync(playable.dir).sort().join() === 'compat-row.json,game.bin,meta.json,verify,verify.json'],
      ['no verdict outside the seven, no reason outside its verdict’s codes', readdirSync(parent).map((x) => read(join(parent, x, 'verify.json'))).filter(Boolean).every((v) => VERDICTS.includes(v.verdict) && v.reasons.every((r) => REASONS[v.verdict].includes(r)))],
    );
    const cut = bundle({ A: runsOf.A(), B: runsOf.B(), P: runsOf.moving(), L: runsOf.long() });
    let spent = 0;
    const first = await judge(cut, { over: () => ++spent > 1 }); // room for one stage
    const unjudged = !existsSync(join(cut.dir, 'verify.json'));
    const second = await judge(cut);
    cases.push(['a call out of budget stops between stages, and the next call runs only what is left', first.threw instanceof More && unjudged && second.verdict === 'playable' && calls(cut).join() === 'A,B,P,L' && second.timing.probes >= 0]);
    const repinned = await judge(cut, { pin: 'b'.repeat(40) });
    cases.push(['runs of another engine are not reused', repinned.wiePin === 'b'.repeat(40) && calls(cut).join() === 'A,B,P,L,A,B,P,L']);

    // ── the lane's recipe ──
    const walked = bundle({ A: runsOf.A(), B: runsOf.B(), P: runsOf.moving(), L: runsOf.long() });
    const vWalked = await judge(walked, { keys: 'DOWN:1 OK:2' });
    const head = (r) => readFileSync(join(plan, walked.sha.slice(0, 12), `${r}.keys-head`), 'utf8').trim();
    cases.push(['a recipe goes ahead of the policy and of the long loop, is kept in the bundle, and ships no progress', vWalked.verdict === 'playable' && vWalked.play.by === 'recipe' && vWalked.play.recipe === 'DOWN:1 OK:2' && head('P') === 'DOWN:1 OK:2' && head('L') === 'DOWN:1 OK:2' && !('progress' in rowOf(walked).axes) && 'progress' in rPlay.axes]);

    // ── the row draft against the list ──
    const shape = (entries) => {
      const all = (pick) => entries.map((e) => Object.keys(pick(e)));
      const every = (ks) => ks[0].filter((k) => ks.every((x) => x.includes(k)));
      return { every: every(all((e) => e)), any: [...new Set(all((e) => e).flat())], axesEvery: every(all((e) => e.axes)), axesAny: [...new Set(all((e) => e.axes).flat())] };
    };
    const fits = (row, s) => JSON.stringify(Object.keys(row).sort()) === JSON.stringify([...s.every].sort()) && s.axesEvery.every((k) => k in row.axes) && Object.keys(row.axes).every((k) => s.axesAny.includes(k));
    const lists = [['docs/player-data/compat.json', join(ROOT, 'docs/player-data/compat.json')]];
    const shell = o.shellCompat ?? process.env.WIE_SHELL_COMPAT ?? [join(homedir(), 'work/otterpebble/otterpebble'), join(ROOT, '../otterpebble')].map((r) => join(r, 'apps/featurephone/lib/compat.json')).find((p) => existsSync(p));
    if (shell && existsSync(shell)) lists.push(['the shell’s lib/compat.json', resolve(shell)]);
    else console.log('intake-verify selftest: SKIPPED 1 — the shell’s lib/compat.json is not on this machine (--shell-compat <path>)');
    for (const [what, path] of lists) {
      const entries = read(path).entries;
      const s = shape(entries);
      const drafts = [rPlay, rNamed, rowOf(longFail), rowOf(playFail), rowOf(probeFail), rowOf(bare), rowOf(walked)];
      cases.push(
        [`every row draft has the key set of a row of ${what} (${entries.length} rows, ${s.every.length} keys)`, drafts.every((r) => r && fits(r, s))],
        [`and in the same order as that list writes them`, drafts.every((r) => JSON.stringify(Object.keys(r)) === JSON.stringify(Object.keys(entries.find((e) => Object.keys(e).length === s.every.length))))],
        [`a draft with a key that list does not have, or without one it has, is caught (${what})`, !fits({ ...rPlay, note: 'x' }, s) && !fits(Object.fromEntries(Object.entries(rPlay).filter(([k]) => k !== 'game')), s) && !fits({ ...rPlay, axes: { ...rPlay.axes, fun: 'ok' } }, s)],
      );
    }

    // ── the command line: one batch, bare calls, a budget that cuts it ──
    const cli = (...args) => spawnSync(process.execPath, [SELF, ...args, '--no-lease', '--bin', bin, '--identify-bin', o.identifyBin, '--pin', 'c'.repeat(40), '--long', '60'], { encoding: 'utf8', env: { ...process.env, WIE_CENSUS_LOCK: join(tmp, 'lock') } });
    const batch = join(tmp, 'batch');
    const all = { A: runsOf.A(), B: runsOf.B(), P: runsOf.moving(), L: runsOf.long() };
    const three = [
      bundle(all, zipOf({ ...own, __adf__: Buffer.concat([own.__adf__, Buffer.from('\r\nName:Batch Title\r\n')]) }), { parent: batch }),
      bundle({}, zipOf({ 'readme.txt': 'hi' }), { parent: batch }),
      bundle({ A: runsOf.none(hungry), B: runsOf.none(hungry) }, undefined, { parent: batch }),
    ];
    const tried = () => three.filter((b) => existsSync(join(b.dir, 'verify.json')) || existsSync(join(b.dir, 'verify/unmeasured.json'))).length;
    const capped = cli('--batch', batch, '--max', '1');
    const afterCap = tried();
    const rest = cli('--batch', batch);
    const one = join(tmp, 'one');
    const lone = bundle(all, undefined, { parent: one });
    const spentOut = cli('--batch', one, '--budget', '-1', '--max-calls', '2');
    const leftOpen = !existsSync(join(lone.dir, 'verify.json'));
    const byName = cli(lone.dir);
    const before = calls(lone).join();
    const recipeRun = cli(lone.dir, '--keys', 'DOWN:1 OK:2');
    const afterRecipe = read(join(lone.dir, 'verify.json'));
    const printed = capped.stdout + capped.stderr + rest.stdout + rest.stderr + byName.stdout + byName.stderr;
    cases.push(
      ['--max judges that many and leaves the rest', afterCap === 1 && /1 to judge \(--max 1\)/.test(capped.stdout)],
      ['a batch with a file it could not measure says so with rc 2, and keeps what it judged', rest.status === 2 && three.filter((b) => existsSync(join(b.dir, 'verify.json'))).length === 2 && read(join(three[2].dir, 'verify/unmeasured.json'))?.reason === 'starved-probe' && read(join(three[0].dir, 'verify.json')).identity.title === 'Batch Title'],
      ['a budget that is spent ends at the call cap with rc 3, not in a verdict', spentOut.status === 3 && leftOpen],
      ['a bundle named on the command line is judged the same way, rc 0', byName.status === 0 && read(join(lone.dir, 'verify.json'))?.verdict === 'playable' && /per file .* median/.test(byName.stdout)],
      ['--keys on a judged bundle runs the play and long runs again under the recipe, and keeps the probes', recipeRun.status === 0 && before === 'A,B,P,L' && calls(lone).join() === 'A,B,P,L,P,L' && afterRecipe?.verdict === 'playable' && afterRecipe.play.by === 'recipe' && !('progress' in read(join(lone.dir, 'compat-row.json')).axes)],
      ['what is printed names a file by 12 hex and carries no title', !/[0-9a-f]{13,}/.test(printed.replaceAll('c'.repeat(40), '')) && !/Batch Title/.test(printed) && new RegExp(`intake-verify: ${three[0].sha.slice(0, 12)} playable`).test(printed)],
    );
  } finally {
    rmSync(tmp, { recursive: true, force: true });
  }
  const bad = cases.filter(([, ok]) => !ok);
  for (const [name] of bad) console.error(`selftest FAIL: ${name}`);
  console.log(`intake-verify selftest: ${cases.length - bad.length}/${cases.length}`);
  return bad.length ? 1 : 0;
}

// ── command line ─────────────────────────────────────────────────────────────
if (process.argv[1] && import.meta.url === pathToFileURL(realpathSync(process.argv[1])).href) {
  const o = { dirs: [], bin: join(ROOT, 'target/release/wie_validate'), identifyBin: join(ROOT, 'target/release/wie_identify'), playSecs: 600, long: 600, budget: 900 };
  const rest = process.argv.slice(2);
  for (let i = 0; i < rest.length; i++) {
    const a = rest[i];
    if (['--force', '--no-lease', '--phase'].includes(a)) o[a.slice(2).replace(/-(.)/g, (_, c) => c.toUpperCase())] = true;
    else if (a.startsWith('--')) o[a.slice(2).replace(/-(.)/g, (_, c) => c.toUpperCase())] = rest[++i];
    else o.dirs.push(a);
  }
  for (const k of ['playSecs', 'long', 'budget', 'max', 'maxCalls']) if (o[k] !== undefined) o[k] = Number(o[k]);
  Object.assign(o, { bin: resolve(o.bin), identifyBin: resolve(o.identifyBin), jobs: jobsFor(o.jobs, cpus().length) });
  const usage = () => {
    console.error('usage: intake-verify.mjs <bundle dir>... | --batch <parent dir> [--max N] [--force] [--keys …] | make-bundle <file> <parent dir> | selftest  (see the header)');
    process.exit(2);
  };
  try {
    if (o.dirs[0] === 'selftest') process.exit(await selftest(o));
    else if (o.dirs[0] === 'make-bundle' && o.dirs.length === 3) makeBundle(o.dirs[1], resolve(o.dirs[2]), o);
    else if (o.phase) process.exit(await phase(o.dirs.map((p) => resolve(p)), o));
    else if ((o.batch && !o.dirs.length) || (!o.batch && o.dirs.length && o.dirs.every((p) => existsSync(p)))) {
      if (!(o.max === undefined || (Number.isInteger(o.max) && o.max > 0))) usage();
      process.exit(drive(o));
    } else usage();
  } catch (e) {
    if (!(e instanceof Unmeasured)) throw e;
    console.error(`intake-verify: UNMEASURED — ${e.message}`);
    process.exit(2);
  }
}
