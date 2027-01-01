#!/usr/bin/env node
// Intake verify kit: a game file nobody reported and the support list does not hold (a bundle
// directory) -> «works · works in part · does not yet (why) · needs a hand at the keys · locked ·
// behind a server that is gone · not a game», decided by headless runs of the file as it came, and for
// the first two the draft of its support-list row.
//
// ── Local only ───────────────────────────────────────────────────────────────
// A bundle is `~/.local/share/fp-intake/<sha256>/` (contract: `~/orchestrator/planning/
// featurephone-catalog-lead-v1.md` §6.3): `game.bin`, the file as the player's library held it, and
// `meta.json` — the queue's row as otterpebble's `apps/featurephone/scripts/intake-pull.mjs` writes it, the D1
// columns under their own names (`sha256` · `content_key` · `platform` · `ext` · `bytes` · `title` · …). Of those
// this reads `sha256` and `content_key` (`contentKey`, as this tool's own rehearsal bundles once spelled it,
// is read too and wins where both are there). Both are input, read as data. `game.bin` is read where it lies — never copied,
// unpacked to disk, repacked, renamed or unlocked — and the engine is handed a link to it named
// `<sha12>.<zip|jar>` in a scratch directory that is gone when the run returns, so frames, result
// lines and error text carry that name. The engine reads the container off that name, so it is the
// one — .zip, else .jar — under which the engine gives the content_key meta.json carries: the name the
// player's shell loaded the file under (content-key.mjs `linkByKey`, the one rule; the key's prefix
// does not say — a zip that only wraps one jar is keyed `jar:` too, and read as a jar on its own it
// does not boot). Everything this writes stays in the bundle directory
// (`verify.json`, `compat-row.json`, `verify/`), and a bundle inside this repository is refused: game
// bytes and game frames never reach git, CI or a PR (Constraint 9). What it prints names a file by its
// sha256's first 12 and says nothing of its title. Nothing leaves this machine.
//
// ── Usage ────────────────────────────────────────────────────────────────────
//   node scripts/intake-verify.mjs <bundle dir>... [--max N] [--force] [--keys <file|list>]
//   node scripts/intake-verify.mjs --batch <parent dir> [--max N] [--force]
//       every bundle under <parent dir> that has no verify.json yet, in name order, at most N. With
//       --force or --keys: the first N in name order are judged again, and no other bundle is touched.
//       rc 0 = each one judged · 2 = one or more could not be measured (no verify.json for those:
//       `verify/unmeasured.json` says why — run again) · 3 = the call cap was reached with bundles
//       left (run again; what is done is kept).
//   node scripts/intake-verify.mjs make-bundle <game file> <parent dir>
//       a rehearsal bundle of the same shape from a file on this Mac (its bytes copied as they are; meta.json
//       holds the row's columns a file alone gives, under the row's names — keyed, and `ext`, as the file is named).
//   node scripts/intake-verify.mjs lane-verdict <bundle dir> --verdict locked --evidence <frame.png> --reason "<one line>"
//       what a lane saw on the screen, written into verify.json by this tool — «A verdict a lane read off the
//       screen» below. Runs nothing. rc 0 = written · 2 = refused, and the bundle is as it was.
//   node scripts/intake-verify.mjs selftest [--shell-compat <otterpebble …/lib/compat.json>]
//       no game file; needs the wie_identify binary.
//   options: [--bin target/release/wie_validate] [--identify-bin target/release/wie_identify]
//            [--jobs <= 3] [--play-secs 600] [--long 600] [--budget 900] [--max-calls 60] [--no-lease] [--pin <sha>]
//            [--keys-dir docs/keys]   where a title's saved scripts and their clock.tsv are read (a directory
//            that holds neither: every title under the generic keys, as if none had a script).
//            [--emulated-clock [--clock-step-us N] [--clock-paint-us N]]   the play and long runs — the ones a
//            recipe goes into — on wie_validate's emulated clock, where host load cannot move a key onto
//            another screen (docs/keys/README.md). The probes hold no recipe and stay on the wall clock.
//            A play or long run already in `verify/` that was made on another clock, or with another
//            value of it, is erased and run again — and so is one made under another recipe, or under
//            one when this call has none, or under none when it has one: a call cut short is gone on
//            with only by a call that asks for the same runs. A value without --emulated-clock, or
//            one of the two flags without a number after it, is rc 2.
//
// Build the two binaries first (`cargo build --release -p wie_cli -p wie_identify --bin wie_validate --bin wie_identify`).
// ★Do not wrap this in `build-slot`: it is its own driver. A bundle that plays takes about 24 minutes
// of emulator time (34 when its long run is made twice — `long2` below), so the work is cut into
// calls of --budget seconds and each call takes one `build-slot run --long` lease and gives it back
// (CLAUDE.md «측정 스윕» — a phase, never the whole sweep). Stages already measured are kept in
// `verify/` and skipped, so a cut changes when a stage is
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
//            Without --keys a title that has a script in docs/keys saying `# reaches: play`
//            (`docs/keys/*<sha12>*.keys`, the first such in name order — report-repro.mjs `savedScripts`,
//            the list its `run` finds one in; `ownScript` there) is judged under that script, the same
//            way: the path a lane wrote down once is not walked by hand again by the call that judges
//            the title after its fix. It runs on the clock docs/keys/clock.tsv lists the title under
//            unless the call names one (`titleClock`). A script without that line is a path to some
//            screen — a menu, a help page, the screen a player reported — and is never used unasked:
//            the generic keys that follow it there find never-seen screens in dialogs, and the policy
//            would count them as play (review of PR 794, F1: a listed title read `playable` with no
//            play frame in the run). A script that says `# needs: save` starts from progress a queue
//            bundle does not bring and is passed over. One with a `needs` · `reaches` line this tool
//            cannot read is not used either, and stderr names the file and the line. --keys wins, on the
//            clock the call gave. No such script: the generic keys, as ever.
//            Keys that change no screen in probe A are `needs-play` too — when a second pair of
//            probes says the same — and without a recipe nothing more is run; with one, the play and
//            long runs are made under it. A policy run that ends on a FAIL line is a long keyed run
//            that failed: it stands in for the long run -> `limited`.
//   long     the census's long run (--long seconds): ok -> `playable` · error -> `limited` · the guest
//            quit before the time was served -> `needs-play`. ok under a recipe, for a title the
//            probe's keys never moved -> `limited` [`input-none`]: the probes hold no recipe, and the
//            list's `input` is what they measured.
//   long2    only when the long run lasted and every one of its timed frames is one screen (`ONE_SCREEN`
//            below — the census's own novelty rule): the long loop has no way back (no CLR), so 600 s
//            of it can be 600 s of a settings screen. That run is made once more as `L2`, the same loop
//            with the census's progress escapes (CLR · the right soft key · «the next item», spliced in
//            only after 60 s without a new screen; a title an escape quits is relaunched). L2 lasted and
//            kept bringing new screens (the census's `progressRun` rule) -> it is the long run the
//            verdict is read from. L2 failed -> `limited` [`longplay-error`], as any long keyed run that
//            fails. Else (one screen still · the escapes quit the title for good) the first long run
//            stands and `long.stuck` says so: the verdict is what it was, because the play run above
//            is what was in the game — a file whose play run was not never gets here (`needs-play`).
// Each stage leaves its frames: `captures` names one per stage reached (boot · first-screen · menu ·
// play) and the last frame of the last run.
//
// ── What is no verdict ───────────────────────────────────────────────────────
// A bundle that could not be measured gets no verify.json: `verify/unmeasured.json` {reason, at} and
// rc 2. reason = sha-mismatch · no-game-file · bundle-inside-repo (for these two nothing is written
// unless a `verify/` directory is already there) · verify-not-a-directory (`verify` is a file or a
// link: nothing is written, and the bundle is left as it is — by --force and --keys too, which
// erase neither it nor a verify.json and compat-row.json beside it) · key-mismatch (meta.json
// carries a content_key and the engine gives it under neither name: what the shell ran is not what a
// run here would be, so there is no `not-yet` to say — it stays so until the bundle or the engine's
// key changes) · starved-probe · starved-play · starved-long — a run the host starved (`starved` below) is no
// measurement at any stage: its record is erased and the next call measures that run again, keeping
// the others · tool-error — this tool failed on the file (`error` holds what was thrown, and the end
// of what `wie_identify` wrote to stderr when it was the one that failed, however it failed —
// neither is printed); the other bundles of the call are judged all the same.
//
// ── A verdict a lane read off the screen ─────────────────────────────────────
// `needs-play` is this tool saying its keys are its ceiling, and a lane then plays the file by hand. A lane that
// finds the title stopped at its own lock notice — «this handset is not authorised», whatever is pressed — has
// seen a `locked` title no rule here reads: `lockOf` knows an encrypted container and one carrier's purchase
// check, and is not widened for this (the same marks sit in titles that play). `lane-verdict` is the one way that
// reading gets into verify.json, which is never edited by hand:
//   · the value is `locked` and nothing else — every other verdict is a measurement, and a run gives it;
//   · only over a verify.json that says `needs-play`, for the file the bundle names (its bytes are hashed again);
//   · with the frame that shows the notice (a PNG outside this repository — it is copied into the bundle's
//     `verify/seen/`) and one line of why (200 characters at most; no title, no number off the screen);
//   · it changes `verdict` -> locked and `reasons` -> [lock-seen], and adds `seen` (below). Every measured field
//     stays what the runs gave — `lock` too: the bytes and the probes found none.
// Nothing is unlocked, and the file is not run. --force judges the bundle from the top again and the lane's verdict
// goes with the verify.json it was written in; --keys does the same for the play and long runs.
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
//   stall_secs, distinct_screens, recipe — `by` and `recipe` read off the play run's own record, and
//   so, when it ran on the emulated clock, clock: emulated · clock_step_us · clock_paint_us for
//   each value it was given; under a recipe, recipe_source: `arg` (--keys) or `docs/keys/<file>` (the
//   title's saved script, used unasked), and clock_from: docs/keys/clock.tsv when that list, not the
//   call, put the run on its clock — neither key is written for a run under the generic keys} or null
//   · long {stuck — no long run showed the title moving: «오래 하기 =
//   갇힘» · record: L | L2, the run `axes.longplay` was read from · distinct_screens (of L) · retry:
//   null, or what L2 was {longplay: ok | short | error, distinct_screens, last_new_secs, stall_secs,
//   escapes, relaunches}} or null when no long run lasted · identity {container, platform, model, contentKey,
//   title} · file_review · lock · netwall · net_connects · runs {A,B,P,P2,L,L2: what each counted} ·
//   row_check (what the list's own checker says of the draft row; [] = it passes) · notes ([]: its
//   one code, a key that differed from meta.json's, is `key-mismatch` above now) · generatedAt.
//   · seen — only in a verify.json `lane-verdict` wrote: {by: lane — an agent lane looked at the frame: not a
//   person, and not a rule of this tool · was {verdict, reasons}: what the runs had said · evidence (the frame,
//   a path inside the bundle) · evidence_sha256 · why (the lane's one line) · at}.
// compat-row.json (playable · limited only): one row with the key set of a list row. `title` is what
// the file's own descriptor names it; `knownIssues_ko` holds the census's axis sentences and nothing
// written by hand; `changes` is empty. A recipe run ships no `progress` (the contract's rule).
import { execFileSync, spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { chmodSync, copyFileSync, existsSync, lstatSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, realpathSync, rmSync, statSync, symlinkSync, writeFileSync } from 'node:fs';
import { cpus, homedir, tmpdir } from 'node:os';
import { basename, dirname, extname, join, relative, resolve, sep } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { crc32, deflateSync } from 'node:zlib';

import { linkByKey } from './content-key.mjs';
import {
  fingerprint,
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
  PROGRESS_ESCAPES,
  PROGRESS_STALL,
  progressCurve,
  progressRun,
  status,
  uncaughtOf,
  wallOf,
  zipEntries,
} from './playability-census.mjs';
import { contractAxes, fromCensus, validateCompat } from './player-data.mjs';
import { CLOCK_LIST, CLOCK_VALUE_ALONE, clockArgs, clockRecord, identify, MAX_EXPANDED, MAX_FILE_BYTES, reviewArchive, ownScript, savedScripts, scriptSays, titleClock, zipOf } from './report-repro.mjs';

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
  locked: ['lock-drm', 'lock-phone', 'lock-seen'], // lock-seen: a lane's reading of the screen (`laneVerdict`) — no rule here gives it
  'network-wall': ['net-wall', 'net-wall-listed'],
  'not-yet': ['boot-fail', 'render-none', 'render-uniform'],
  limited: ['probe-error', 'play-error', 'longplay-error', 'input-none'],
  'needs-play': ['input-none', 'play-not-reached', 'longplay-short'],
  playable: [],
};

/** rc 2: nothing was judged — the bundle is not one, a binary is missing, the host starved a run. */
export class Unmeasured extends Error {}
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
  const lastRun = ['L2', 'L', 'P2', 'P', 'A', 'B'].find((n) => runs[n] && pngs(join(d, n)).length);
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

// ── a long run that showed one screen ────────────────────────────────────────
// The first listing this tool made (902466ac7e9e) had its 600 s long run on a settings screen: 29 frames
// of it, t20 to t580. The long loop presses no CLR (the census: «those quit many titles»), so a menu it
// walks into is where it stays, and `longplay: ok` then says «600 s of keys, no failure» about no play.
// ONE_SCREEN: every timed frame is the same screen by the census's novelty rule (`progressCurve`: a
// frame is new when it differs from every screen seen in >= 8 of 16×16 cells by > 32 levels), over at
// least a minute of frames. Measured on the 18 long runs that still had their frames (docs/report/0756):
// 3 read one screen — that settings screen, a formation menu whose play run played a whole match, and
// a blank white screen — and none of the three was play. The next value up, «one screen from t60 on»,
// already calls a chess title standing on its board with the cursor walking: a still screen that IS play.
//   ponytail: screen novelty cannot tell a still menu from a still game, so the rule is the narrow one.
//   A run that showed a logo at t20 and one menu from t40 on is not called (of the 18: a status sheet
//   from t60, a save-slot dialog looping through 4 screens). If those turn up in listings, the way up
//   is comparing against the play run's frames, not loosening this.
export const ONE_SCREEN = (curve) => curve.distinct === 1 && curve.uniq.length >= 3;
// What L2 is run with on top of the long loop: the census's progress-policy escapes, as that policy
// passes them (playability-census.mjs `progress`). Kept in L2's record as `args`, after the clock's.
export const ESCAPE = ['--stall-secs', String(PROGRESS_STALL), ...PROGRESS_ESCAPES.flatMap((e) => ['--stall-keys', e]), '--relaunch', '8'];
// A long run's timed frames as the census's progress rules read a run: `progressCurve` · `progressRun`.
export const framesOf = (d, n, secs) => {
  const shot_names = timedShots(join(d, n));
  return { shot_names, secs, fp: shot_names.map((f) => fingerprint(readFileSync(join(d, n, f))).map(Math.round)) };
};

// ── a run the host starved ───────────────────────────────────────────────────
// Not a measurement, whatever it counted, and the same rule for all five runs (A · B · P · P2 · L):
// the census's wall-clock kill (`validate` — the process was still there minutes past its own
// deadline; any other SIGKILL reads the same and is no measurement either), or a deadline reached in
// under 100 ticks. The census's own rule (`starvedProbe`) also asks for 0 paints and guards the probes
// alone; it is left as it is — its verdicts stand — and this one is what this tool judges by: a
// starved probe that painted one blank frame read `not-yet`, a starved policy run `needs-play` or
// `limited`, a starved long run `playable` (review of PR 756, F1).
//   ponytail: a title that truly hangs inside one tick, or ticks < 100 times in a healthy run, is
//   «could not measure» every day (rc 2), never a verdict. None seen: `docs/report/0732`. If one
//   shows up, count its starved calls in `verify/` and let the third stand.
export const starved = (r) => /^died on SIGKILL/.test(r.reason ?? '') || (r.stop === 'deadline' && (r.ticks ?? 0) < 100);
// What a play or long run was made under: its recipe, then its clock as the arguments that ask for
// it (none = the wall clock). The census keeps both in the run's record — `recipe` is the recipe
// file's name, which this tool makes from the recipe's text, and `args` what the run was handed. A
// record that holds wie_validate's `emulated_ms` and no `args` was made before they were kept — no
// call's clock, so it is measured again.
const madeUnder = (r) => [r.recipe ?? '-', ...(r.args ?? (r.emulated_ms == null ? [] : ['?']))].join(' ');
const dropRun = (d, n) => {
  for (const f of [n, `${n}.json`, `${n}.stderr`, `${n}.keys`]) rmSync(join(d, f), { recursive: true, force: true });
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
// Links are followed; a directory not made yet is where its nearest made parent really is.
export const insideRepo = (dir) => {
  let made = resolve(dir);
  while (!existsSync(made)) made = dirname(made);
  const [real, root] = [join(realpathSync(made), relative(made, resolve(dir))), realpathSync(ROOT)];
  return (real + sep).startsWith(root.endsWith(sep) ? root : root + sep);
};

/** What a bundle says of its own file: the key it carries, and every sha256 it is named by (its directory · meta.json). */
export function bundleClaims(dir) {
  const meta = (() => {
    try {
      return read(join(dir, 'meta.json')) ?? {};
    } catch {
      return {};
    }
  })();
  // The queue's row names the key `content_key` (header); `contentKey` is the older spelling of this tool's own bundles.
  return { claimedKey: meta.contentKey ?? meta.content_key, claimed: [basename(dir), meta.sha256].map((v) => String(v ?? '').toLowerCase()).filter((v) => HEX64.test(v)) };
}

/**
 * The name a bundle's file is run under: a link to `real` in `scratch`, `<sha12>.zip` or `<sha12>.jar`. The one place
 * a bundle's file is named — `verifyBundle` below and scripts/play-step.mjs both come through here, so the file a
 * lane plays by hand is the file the verdict was read from.
 * The container is how the player's shell loaded the file, and the bundle keeps no name. The key meta.json carries
 * is the engine's own under that name, so the file is read under the name that gives it again (`linkByKey` — not
 * the key's prefix: a zip that only wraps one jar is keyed `jar:`). A key neither name gives is no verdict about
 * the file: `Unmeasured` key-mismatch. Without a key a carrier package is tried first, then a jar on its own —
 * `identify` calls every bare jar J2ME, so that one has to hold a class as well (`classes`, of `reviewArchive`).
 * Returns { link, container, platform, model, contentKey } — null when no loader takes the file under either name.
 */
export function bundleLink({ real, sha, claimedKey, classes }, scratch, identifyBin) {
  let names = ['zip', 'jar'];
  if (typeof claimedKey === 'string') {
    const [kept] = linkByKey([{ game: real, sha256: sha, contentKey: claimedKey }], scratch, (paths) => identify(identifyBin, paths).map(([key]) => key));
    if (!kept) throw new Unmeasured('key-mismatch');
    names = [extname(kept).slice(1)];
  }
  for (const ext of names) {
    const at = join(scratch, `${sha.slice(0, 12)}.${ext}`);
    if (typeof claimedKey !== 'string') symlinkSync(real, at);
    const [contentKey, platform, model] = identify(identifyBin, [at])[0];
    if (platform && (ext === 'zip' || platform !== 'J2ME' || classes > 0)) return { link: at, container: ext, platform, model, contentKey };
  }
  return null;
}

/**
 * Judge one bundle and write its verify.json (and compat-row.json). Stages found in `verify/` are
 * not run again. Throws `More` when `o.over()` says the call's budget is spent, `Unmeasured` when
 * there is nothing to say about the file.
 */
export async function verifyBundle(dir, o) {
  const game = join(dir, 'game.bin');
  if (!lstatSync(game, { throwIfNoEntry: false })?.isFile()) throw new Unmeasured('no-game-file'); // a link is not the file
  if (insideRepo(dir)) throw new Unmeasured('bundle-inside-repo');
  const { claimedKey, claimed } = bundleClaims(dir);
  const d = join(dir, 'verify');
  if (lstatSync(d, { throwIfNoEntry: false })?.isDirectory() === false) throw new Unmeasured('verify-not-a-directory'); // not this tool's: left as it is
  const pin = o.pin ?? headPin();
  // Runs of another engine are not mixed into this one's verdict.
  if (existsSync(join(d, 'pin')) && readFileSync(join(d, 'pin'), 'utf8').trim() !== String(pin)) rmSync(d, { recursive: true, force: true });
  mkdirSync(d, { recursive: true });
  writeFileSync(join(d, 'pin'), `${pin}\n`);
  rmSync(join(d, 'unmeasured.json'), { force: true });

  const out = { v: 1, sha256: null, verdict: null, reasons: [], axes: null, measured: null, wiePin: pin, captures: { boot: null, 'first-screen': null, menu: null, play: null, last: null }, seconds: 0, timing: {}, stages: [], failure: null, play: null, long: null, identity: null, file_review: null, lock: 'none', netwall: false, net_connects: null, runs: {}, row_check: null, notes: [], generatedAt: null };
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
    // The name the file is run under: `bundleLink` above, the one rule.
    const named = bundleLink({ real: realpathSync(game), sha, claimedKey, classes }, scratch, o.identifyBin);
    if (!named) return finish('not-a-game', ['not-a-game']);
    const { link, ...id } = named;
    out.identity = { ...id, title: titleOf(buf) };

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
    // Every read of a run's record comes through here. A starved one — or one cut short while it was
    // written — is erased on sight, so neither this call nor the next judges by it: it is measured again.
    const run = (n) => {
      try {
        const r = read(join(d, `${n}.json`));
        if (!r || !starved(r)) return r;
      } catch {
        // not JSON: no record
      }
      dropRun(d, n);
      return null;
    };
    const measured = (n, what) => {
      const r = run(n);
      if (!r) throw new Unmeasured(`starved-${what}`);
      return r;
    };
    const probed = () => ['A', 'B'].map(run).every(Boolean); // both are read: a starved B is erased beside a starved A
    // A starved probe: once more, then it is this call's «could not measure».
    for (let i = 0; i < 2 && !probed(); i++) await stage('probes', probed, () => probe(t, d, o.bin));
    if (!probed()) throw new Unmeasured('starved-probe');
    const runs = { A: run('A'), B: run('B') };
    const describe = (playRun = null, long = 'L') => {
      const j = judgeRuns({ ...runs, L: runs[long] ?? null }, d, sha);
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
    // The recipe of this call: --keys (the lane's), else the title's own saved script (`ownScript`: docs/keys,
    // the sha's first 12 in the name, the first that says it reaches play and needs nothing — a queue bundle
    // is the file alone, and a path that ends in a menu would be read as play by the policy that follows it).
    // A fixed title judged again without --keys — the autopilot's call — read `needs-play` under the generic
    // keys while its script lay in docs/keys (docs/report/0775).
    const { saved, refused } = o.keys ? { saved: null, refused: [] } : ownScript(sha12, o.keysDir);
    for (const s of refused) (o.say ?? console.error)(`intake-verify: ${sha12} ${s.source} not used — its line ${s.unreadable.join(' · ')} is not a \`# needs: save\` or \`# reaches: play\` this tool can read (docs/keys/README.md)`);
    const given = o.keys ? { source: 'arg', text: existsSync(o.keys) ? readFileSync(o.keys, 'utf8') : `${o.keys}\n` } : saved;
    if (j.ax.input !== 'ok') {
      // One pair of probes on a loaded host reads exactly like deaf keys: of 96 titles one census
      // measured twice, 23 read input-none on the busier run alone, and 10 of those had ticked past
      // the starved line. So it is asked again, as a stall is: the first pair is put away — what it
      // counted stays in `input-none-once.json` — and the second pair is the measurement, judged from the top.
      const once = join(d, 'input-none-once.json');
      if (!existsSync(once)) {
        // Erased first, noted after: a call that dies in between leaves no note, and the pair the next
        // call finds is a first pair again — never the first one read as the second.
        for (const n of ['A', 'B']) dropRun(d, n);
        write(once, out.runs);
        return await verifyBundle(dir, o);
      }
      // The probe's 27 keys are this tool's ceiling here as well: a recipe is run all the same.
      if (!given) return settle('needs-play', ['input-none']);
    }

    // The recipe goes ahead of the policy and of the long loop, as the census's `--titles` does.
    let recipe = null;
    if (given) {
      recipe = join(d, `recipe-${sha256(given.text).slice(0, 12)}.keys`); // named by its text: a run's record says which recipe it ran under
      writeFileSync(recipe, given.text);
    }
    // A saved script was timed on the clock docs/keys/clock.tsv lists its title under: when the call
    // named no clock, that one (`titleClock`, report-repro.mjs's rule). --keys and the generic keys run
    // on the clock the call gave, as they did.
    const { listed, args: clock } = saved ? titleClock(sha12, o) : { listed: false, args: clockArgs(o) };
    if (!clock) throw new Unmeasured(CLOCK_VALUE_ALONE);
    // A play or long run under another recipe — or under one when this call has none, or the other
    // way round — or on another clock, or another value of it, is another run: like the runs of
    // another engine above, it is not mixed into this verdict — it is erased and measured again. A
    // recipe call that stopped at its long run was read by the next call, made without the recipe,
    // as what the generic keys reach (review of PR 760, F1).
    for (const n of ['P', 'P2', 'L', 'L2']) {
      const r = run(n);
      if (r && madeUnder(r) !== madeUnder({ recipe: recipe && basename(recipe), args: n === 'L2' ? [...clock, ...ESCAPE] : clock })) dropRun(d, n);
    }
    const spec = { secs: o.playSecs, keys: recipe, args: clock };
    await stage('play', () => !!run('P'), () => progress(t, spec, d, o.bin, 'P'));
    runs.P = measured('P', 'play');
    // One slow run on a loaded host reads exactly like a stall: a `stuck` is asked again, as the census asks.
    if (progressRun(runs.P) === 'stuck') {
      await stage('play2', () => !!run('P2'), () => progress(t, spec, d, o.bin, 'P2'));
      runs.P2 = measured('P2', 'play');
    }
    const verdicts = ['P', 'P2'].filter((n) => runs[n]).map((n) => [n, progressRun(runs[n])]);
    const playRun = verdicts.find(([, v]) => v === 'ok')?.[0] ?? null;
    const crashed = verdicts.find(([, v]) => v === 'error')?.[0] ?? null;
    const shown = runs[playRun ?? verdicts.at(-1)[0]];
    const curve = progressCurve(shown);
    out.play = { reached: !!playRun, by: shown.recipe ? 'recipe' : 'generic-keys', window_secs: shown.secs, last_new_secs: curve.lastNew, stall_secs: curve.stall, distinct_screens: curve.distinct, recipe: shown.recipe ? readFileSync(join(d, shown.recipe), 'utf8').trim() : null, ...(shown.recipe && given ? { recipe_source: given.source } : {}), ...clockRecord(shown.args), ...(listed ? { clock_from: CLOCK_LIST } : {}) };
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

    const longRun = (n, args) => async () => {
      await longplay(t, { keys: recipe, args }, d, o.bin, o.long, n);
      for (const f of pngs(join(d, n))) if (shotTime(f) === null) rmSync(join(d, n, f)); // one per key: the timed ones are the record
    };
    await stage('long', () => !!run('L'), longRun('L', clock));
    runs.L = measured('L', 'long');
    j = describe(playRun);
    let long = 'L'; // the run `longplay` is read from
    if (j.ax.longplay === 'ok') {
      const first = progressCurve(framesOf(d, 'L', o.long));
      out.long = { stuck: ONE_SCREEN(first), record: 'L', distinct_screens: first.distinct, retry: null };
      if (!out.long.stuck) dropRun(d, 'L2'); // an L2 beside a long run that moved is some other call's
      else {
        await stage('long2', () => !!run('L2'), longRun('L2', [...clock, ...ESCAPE]));
        runs.L2 = measured('L2', 'long');
        const frames = framesOf(d, 'L2', o.long);
        const [again, served] = [progressCurve(frames), describe(playRun, 'L2').ax.longplay];
        // Out of the one screen = the census's rule for a run that has escapes: its last third still brought a new one.
        const moved = served === 'ok' && progressRun({ ...runs.L2, ...frames }) === 'ok';
        // A failure is the long run's verdict whichever keys reached it. A run the escapes ended early
        // (`short`) or that never left measured the escapes, not the title: the first run stands.
        if (moved || served === 'error') long = 'L2';
        Object.assign(out.long, { stuck: !moved, record: long, retry: { longplay: served, distinct_screens: again.distinct, last_new_secs: again.lastNew, stall_secs: again.stall, escapes: runs.L2.stall_escapes ?? null, relaunches: runs.L2.relaunches ?? null } });
        j = describe(playRun, long);
      }
    }
    if (j.ax.longplay === 'error') {
      const died = runs[long].result !== 'FAIL' && existsSync(join(d, `${long}.stderr`)) ? uncaughtOf(readFileSync(join(d, `${long}.stderr`), 'latin1')) : null;
      out.failure = failure('play', long, runs[long].result === 'FAIL' ? runs[long].reason : `guest thread died: ${died ?? ''}`.trim());
      return settle('limited', ['longplay-error'], recipe);
    }
    if (j.ax.longplay !== 'ok') return settle('needs-play', ['longplay-short'], recipe);
    // A recipe got there and the probe's keys never did: `input` is what the probes measured (the
    // list's rule), so the row is `limited` and says so.
    if (j.ax.input !== 'ok') return settle('limited', ['input-none'], recipe);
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
          else {
            // Anything else is this tool failing on this one file (`wie_identify` dying or timing out,
            // a frame cut short): that file's «could not measure», and the batch goes on. What was
            // thrown stays in the bundle — its text can name paths — and is not printed.
            const known = e instanceof Unmeasured;
            unmeasured++;
            if (lstatSync(join(dir, 'verify'), { throwIfNoEntry: false })?.isDirectory()) write(join(dir, 'verify', 'unmeasured.json'), { reason: known ? e.message : 'tool-error', ...(known ? {} : { error: String(e?.stack ?? e).slice(0, 2000) }), at: new Date().toISOString() });
            line(dir, `UNMEASURED — ${known ? e.message : 'tool-error'}`);
          }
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
  const named = new Set();
  let dirs = o.dirs.map((p) => resolve(p)).filter((p) => !named.has(realpathSync(p)) && named.add(realpathSync(p))); // one directory named twice is one bundle
  if (o.batch) {
    const parent = resolve(o.batch);
    dirs = readdirSync(parent, { withFileTypes: true }).filter((e) => e.isDirectory() && existsSync(join(parent, e.name, 'game.bin'))).map((e) => join(parent, e.name)).sort();
  }
  const redo = o.force || o.keys;
  const done = redo ? [] : dirs.filter((dir) => existsSync(join(dir, 'verify.json')));
  const picked = dirs.filter((dir) => !done.includes(dir)).slice(0, o.max ?? Infinity);
  // A `verify` that is no directory is not this tool's, and no verdict can be written beside it: a
  // call that would judge the bundle again erases nothing of it — the verdict it has stays — and
  // says «could not measure», as a first call does.
  const blocked = redo ? picked.filter((dir) => lstatSync(join(dir, 'verify'), { throwIfNoEntry: false })?.isDirectory() === false) : [];
  const todo = picked.filter((dir) => !blocked.includes(dir));
  // --force and --keys erase what this call will judge again, and nothing of a bundle --max left out.
  // --keys re-runs what the recipe changes (the play and long runs); the probes hold no recipe.
  if (redo) {
    for (const dir of todo) {
      for (const f of ['verify.json', 'compat-row.json']) rmSync(join(dir, f), { force: true });
      if (o.force) rmSync(join(dir, 'verify'), { recursive: true, force: true });
      else {
        for (const n of ['P', 'P2', 'L', 'L2']) dropRun(join(dir, 'verify'), n);
        rmSync(join(dir, 'verify', SEEN), { recursive: true, force: true }); // a lane's frame goes with the verdict it stood under
      }
    }
  }
  console.log(`intake-verify: ${dirs.length} bundles · ${redo ? `${picked.length} to judge again` : `${done.length} already judged · ${picked.length} to judge`}${o.max !== undefined ? ` (--max ${o.max})` : ''}`);
  for (const dir of blocked) line(dir, 'UNMEASURED — verify-not-a-directory');
  if (!todo.length) return blocked.length ? 2 : 0;
  const pass = ['--bin', o.bin, '--identify-bin', o.identifyBin, '--jobs', String(o.jobs), '--play-secs', String(o.playSecs), '--long', String(o.long), '--budget', String(o.budget), ...(o.pin ? ['--pin', o.pin] : []), ...(o.keys ? ['--keys', existsSync(o.keys) ? resolve(o.keys) : o.keys] : []), ...(o.keysDir ? ['--keys-dir', o.keysDir] : []), ...clockArgs(o)];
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
  return rc === 0 && blocked.length ? 2 : rc;
}

// ── make-bundle: the same shape, from a file on this Mac ─────────────────────
function makeBundle(file, parent, o) {
  needBin(o.identifyBin, 'wie_identify');
  if (insideRepo(parent)) throw new Unmeasured('a bundle is not made inside this repository');
  mkdirSync(parent, { recursive: true });
  const buf = readFileSync(file);
  const sha = sha256(buf);
  const [contentKey, platform] = identify(o.identifyBin, [resolve(file)])[0];
  const dir = join(parent, sha);
  mkdirSync(dir, { recursive: true });
  copyFileSync(file, join(dir, 'game.bin'));
  // The row's own names (header): a rehearsal that spelled the key another way hid that a pulled bundle's was never read.
  write(join(dir, 'meta.json'), { sha256: sha, content_key: contentKey, platform, ext: extname(file).slice(1).toLowerCase(), bytes: buf.length, title: titleOf(buf) });
  console.log(`intake-verify make-bundle: ${sha.slice(0, 12)} ${platform ?? '-'} ${buf.length} B`);
}

// ── lane-verdict: what a lane read off the screen ────────────────────────────
// The header's section of that name is the rule. Every check is made before anything is written.
const SEEN = 'seen';
export const LANE_VERDICTS = { locked: 'lock-seen' };
const PNG_MAGIC = Buffer.from('\x89PNG\r\n\x1a\n', 'latin1');
/** rc 2: the lane's verdict was not written, and the bundle is as it was. */
export class Refused extends Error {}
export function laneVerdict(dir, o) {
  if (!Object.hasOwn(LANE_VERDICTS, String(o.verdict))) throw new Refused(`--verdict takes ${Object.keys(LANE_VERDICTS).join(' · ')} alone: any other verdict is a measurement, and a run gives it`);
  const why = typeof o.reason === 'string' ? o.reason.trim() : '';
  if (!why || /[\r\n]/.test(why) || why.length > 200) throw new Refused('--reason is one line of what the frame shows, 200 characters at most');
  if (typeof o.evidence !== 'string' || !statSync(o.evidence, { throwIfNoEntry: false })?.isFile()) throw new Refused('--evidence is the frame that shows it: no such file');
  if (insideRepo(o.evidence)) throw new Refused('--evidence is a frame of a game file: it does not lie inside this repository');
  const frame = readFileSync(o.evidence);
  if (!frame.subarray(0, 8).equals(PNG_MAGIC)) throw new Refused('--evidence is a frame wie_validate wrote (a PNG)');

  const game = join(dir, 'game.bin');
  if (!lstatSync(game, { throwIfNoEntry: false })?.isFile()) throw new Refused('no-game-file');
  if (insideRepo(dir)) throw new Refused('bundle-inside-repo');
  const at = join(dir, 'verify.json');
  let v = null;
  try {
    v = read(at);
  } catch {
    // not JSON: no verdict
  }
  if (v?.verdict !== 'needs-play') throw new Refused(`a lane's verdict is written over needs-play alone — this bundle ${VERDICTS.includes(v?.verdict) ? `says ${v.verdict}` : 'has no verdict'}`);
  const sha = sha256(readFileSync(game));
  if (v.sha256 !== sha || bundleClaims(dir).claimed.some((c) => c !== sha)) throw new Refused('sha-mismatch'); // the verdict is another file's
  const d = join(dir, 'verify');
  if (!lstatSync(d, { throwIfNoEntry: false })?.isDirectory()) throw new Refused('verify-not-a-directory');

  const evidence_sha256 = sha256(frame);
  const kept = join(d, SEEN, `${evidence_sha256.slice(0, 16)}.png`);
  mkdirSync(dirname(kept), { recursive: true });
  writeFileSync(kept, frame);
  const seen = { by: 'lane', was: { verdict: v.verdict, reasons: v.reasons ?? [] }, evidence: relative(dir, kept), evidence_sha256, why, at: new Date().toISOString() };
  write(at, { ...v, verdict: o.verdict, reasons: [LANE_VERDICTS[o.verdict]], seen });
  line(dir, `${o.verdict} [${LANE_VERDICTS[o.verdict]}] — a lane's reading, over ${v.verdict}${seen.was.reasons.length ? ` [${seen.was.reasons.join(' ')}]` : ''}`); // the lane's line is not printed
  return read(at);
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
    // `<run>.<n>` plans the n-th call of that run alone; a `kill` in the plan is the census's wall-clock
    // kill (the process dies on SIGKILL with no result line), a `lock` leaves that run's frames where they
    // cannot be erased.
    const bin = join(tmp, 'fake-validate.sh');
    writeFileSync(
      bin,
      `#!/bin/sh
for a; do f=$a; done
while [ $# -gt 1 ]; do case "$1" in --shotdir) shots=$2;; --keys) keys=$2;; --emulated-clock) clock=emulated;; --clock-paint-us) clock="$clock $2";; --relaunch) relaunch="$relaunch$2";; --stall-secs) stall=$2;; --stall-keys) escapes=$((escapes+1));; esac; shift; done
name=$(basename "$f"); key=\${name%.*}; run=$(basename "$shots"); p="${plan}/$key/$run"
[ -d "${plan}/$key" ] && echo "\${clock:-wall}" > "${plan}/$key/$run.clock"
[ -d "${plan}/$key" ] && echo "$relaunch|\${escapes:-0}|$stall" > "${plan}/$key/$run.flags"
{ printf '%s %s ' "$name" "$run"; shasum -a 256 < "$f" | cut -c1-64; } >> "${plan}/calls"
[ -n "$keys" ] && [ -f "$keys" ] && head -1 "$keys" > "${plan}/$key/$run.keys-head"
nth=$(grep -c "^$name $run " "${plan}/calls"); [ -d "$p.$nth" ] && p="$p.$nth"
[ -d "$p" ] || { echo '{"result":"FAIL","stop":"error","reason":"no plan","paints":0,"ticks":500}'; exit 1; }
for s in "$p"/*.png; do [ -f "$s" ] && cp "$s" "$shots/\${key}__$(basename "$s")"; done
[ -f "$p/stderr" ] && cat "$p/stderr" >&2
[ -f "$p/lock" ] && chmod 555 "$shots"
[ -f "$p/kill" ] && kill -9 $$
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
    // A 600 s long run: its 29 timed frames (t20 … t580), frame i being `at(i)`.
    const long600 = (at, line = { ...ok, result: 'UNMEASURED' }) => ({ line, shots: { '01_OK.png': screen(0), ...Object.fromEntries(Array.from({ length: 29 }, (_, i) => [timedName((i + 1) * 20), at(i)])) } });
    const settings = (i) => png(new Set([...Array.from({ length: 16 }, (_, x) => x), 64 + (i % 5), 96 + (i % 3)])); // one screen, a value and a cursor changing on it: 2 cells
    const oneScreen = () => long600(settings);
    const escaped = (line = { ...ok, result: 'UNMEASURED', stall_escapes: 2, relaunches: 1 }) => long600(pairScreen, line); // new screens to the end
    const fixture = readFileSync(join(ROOT, 'test_data/keydraw_ktf.zip'));
    const own = Object.fromEntries(zipEntries(fixture).map((e) => [e.name, e.data()]));
    let n = 0;
    // A package of its own for each case: the fixture and one more entry, so every case has its own sha256.
    const bundle = (planned, bytes = zipOf({ ...own, [`case-${++n}.txt`]: `${n}` }), more = {}) => {
      const sha = sha256(bytes);
      const dir = join(more.parent ?? parent, more.as ?? sha);
      mkdirSync(dir, { recursive: true });
      writeFileSync(join(dir, 'game.bin'), bytes);
      if (more.meta !== null) write(join(dir, 'meta.json'), more.row ?? { sha256: sha, size: bytes.length, ...more.meta });
      for (const [run, { line, shots, stderr, kill, lock }] of Object.entries(planned)) {
        const p = join(plan, sha.slice(0, 12), run);
        mkdirSync(p, { recursive: true });
        writeFileSync(join(p, 'line'), JSON.stringify(line) + '\n');
        if (stderr) writeFileSync(join(p, 'stderr'), stderr);
        if (kill) writeFileSync(join(p, 'kill'), '');
        if (lock) writeFileSync(join(p, 'lock'), '');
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
    cases.push(['keys that change no screen in two pairs of probes are needs-play, with nothing more run', vDeaf.verdict === 'needs-play' && vDeaf.reasons.join() === 'input-none' && calls(deaf).join() === 'A,B,A,B' && (await judge(deaf)).reasons?.join() === 'input-none' && calls(deaf).join() === 'A,B,A,B']);
    const deafOnce = bundle({ A: runsOf.Aflat(), B: runsOf.B(), 'A.2': runsOf.A(), P: runsOf.moving(), L: runsOf.long() });
    const vDeafOnce = await judge(deafOnce);
    cases.push(['keys that changed no screen once and did in the second pair are not input-none: the second pair is the measurement', vDeafOnce.verdict === 'playable' && calls(deafOnce).join() === 'A,B,A,B,P,L' && /02_UP\.png$/.test(vDeafOnce.captures.menu ?? '')]);
    // A call that dies between noting the first pair and erasing it (review of PR 756, N4): here run A's frames cannot be removed.
    const halfway = bundle({ 'A.1': { ...runsOf.Aflat(), lock: true }, A: runsOf.Aflat(), B: runsOf.B() });
    const vHalfway = await judge(halfway);
    chmodSync(join(halfway.dir, 'verify/A'), 0o755);
    const vHalfwayNext = await judge(halfway);
    cases.push(['a call that died before the first pair of probes was erased leaves the next call no first pair to read as the second', !!vHalfway.threw && !(vHalfway.threw instanceof Unmeasured) && vHalfwayNext.reasons?.join() === 'input-none' && calls(halfway).join() === 'A,B,A,B']);
    // A lane's recipe for a title the probe's keys never moved (N1).
    const deafWalked = bundle({ A: runsOf.Aflat(), B: runsOf.B(), P: runsOf.moving(), L: runsOf.long() });
    const vDeafFirst = await judge(deafWalked);
    const vDeafWalked = await judge(deafWalked, { keys: 'DOWN:1 OK:2' });
    cases.push(['a recipe is run for keys that changed no screen too: play reached and a long run that lasts are limited, the row saying what the probes saw', vDeafFirst.reasons?.join() === 'input-none' && vDeafWalked.verdict === 'limited' && vDeafWalked.reasons.join() === 'input-none' && vDeafWalked.play?.reached === true && vDeafWalked.play.by === 'recipe' && calls(deafWalked).join() === 'A,B,A,B,P,L' && readFileSync(join(plan, deafWalked.sha.slice(0, 12), 'P.keys-head'), 'utf8').trim() === 'DOWN:1 OK:2' && rowOf(deafWalked)?.status === 'limited' && rowOf(deafWalked).axes.input === 'no' && rowOf(deafWalked).knownIssues_ko.length === 1 && !('progress' in rowOf(deafWalked).axes) && !vDeafWalked.stages[2].ok && vDeafWalked.stages[3].ok]);
    const deafLost = bundle({ A: runsOf.Aflat(), B: runsOf.B(), P: runsOf.still(), P2: runsOf.still() });
    const vDeafLost = await judge(deafLost, { keys: 'DOWN:1 OK:2' });
    cases.push(['given from the start it still waits for the second pair of probes, and a recipe that does not reach play is needs-play for that', vDeafLost.verdict === 'needs-play' && vDeafLost.reasons.join() === 'play-not-reached' && vDeafLost.play?.by === 'recipe' && calls(deafLost).join() === 'A,B,A,B,P,P2' && !existsSync(join(deafLost.dir, 'compat-row.json'))]);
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

    // ── the name the engine is handed: the one that gives the key the bundle carries ──
    // A zip that only wraps one jar is keyed by the jar inside — `jar:`, like a jar on its own. Read as one it is
    // another file (another key) and never boots: the prefix does not name the container.
    const md5 = (bytes) => createHash('md5').update(bytes).digest('hex');
    const namedAs = (b) => [...new Set(readFileSync(join(plan, 'calls'), 'utf8').split('\n').filter((l) => l.startsWith(b.sha.slice(0, 12))).map((l) => l.split(' ')[0].slice(13)))].join();
    const innerJar = zipOf({ 'META-INF/MANIFEST.MF': 'MIDlet-Name: Wrapped Jar\r\n', 'M.class': 'x' });
    const wrappedZip = zipOf({ 'game/game.jar': innerJar, 'game/game.jad': 'MIDlet-Name: Wrapped Jar\r\n' });
    const wrapped = bundle({ A: runsOf.A(), B: runsOf.B(), P: runsOf.moving(), L: runsOf.long() }, wrappedZip, { meta: { contentKey: `jar:${md5(innerJar)}` } });
    const vWrapped = await judge(wrapped);
    cases.push(['a zip that only wraps one jar is run as the zip it is — the name that gives the key the bundle carries, not the one its `jar:` prefix names', vWrapped.verdict === 'playable' && vWrapped.identity?.container === 'zip' && vWrapped.identity.platform === 'J2ME' && vWrapped.identity.contentKey === `jar:${md5(innerJar)}` && rowOf(wrapped)?.contentKey === `jar:${md5(innerJar)}` && namedAs(wrapped) === 'zip']);
    // The same archive under a key the shell would have given it as a jar on its own (the file was named `.jar` there): run as that.
    const asJarBytes = zipOf({ 'game/game.jar': innerJar, 'M.class': 'x' });
    const asJar = bundle({}, asJarBytes, { meta: { contentKey: `jar:${md5(asJarBytes)}` } });
    const keyedBareBytes = zipOf({ 'META-INF/MANIFEST.MF': 'MIDlet-Name: Keyed Jar\r\n', 'M.class': 'y' });
    const keyedBare = bundle({}, keyedBareBytes, { meta: { contentKey: `jar:${md5(keyedBareBytes)}` } });
    const packageBytes = zipOf({ ...own, 'keyed.txt': 'k' });
    writeFileSync(join(tmp, 'package.zip'), packageBytes);
    const keyedPackage = bundle({}, packageBytes, { meta: { contentKey: identify(o.identifyBin, [join(tmp, 'package.zip')])[0][0] } });
    const [vAsJar, vKeyedBare, vKeyedPackage] = [await judge(asJar), await judge(keyedBare), await judge(keyedPackage)];
    cases.push(['with a key, a jar on its own is still run as a jar and a carrier package as a zip — and a wrapped jar the shell read as a jar is run as that', vKeyedBare.identity?.container === 'jar' && namedAs(keyedBare) === 'jar' && /^zip:[0-9a-f]{32}$/.test(vKeyedPackage.identity?.contentKey ?? '') && vKeyedPackage.identity.platform === 'KTF' && namedAs(keyedPackage) === 'zip' && vAsJar.identity?.container === 'jar' && namedAs(asJar) === 'jar']);
    // A key the engine gives under neither name: what the shell ran is not what a run here would be.
    const offKey = bundle({ A: runsOf.A(), B: runsOf.B() }, zipOf({ 'game/game.jar': innerJar, 'off.txt': 'k' }), { meta: { contentKey: `jar:${'0'.repeat(32)}` } });
    const vOffKey = await judge(offKey);
    cases.push(['a bundle whose key the engine gives under neither name is «could not measure» (key-mismatch): no verdict — never a not-yet — and nothing is run', vOffKey.threw instanceof Unmeasured && vOffKey.threw.message === 'key-mismatch' && !existsSync(join(offKey.dir, 'verify.json')) && calls(offKey).length === 0]);

    // ── the same, on a bundle as it is pulled ──
    // meta.json is the queue's row, written as it came (otterpebble apps/featurephone/scripts/intake-pull.mjs; the
    // columns of vault/intake.ts `handleIntakeRead`): the key is `content_key` there. The cases above spell it
    // `contentKey`, as this tool's rehearsal bundles did — read as `contentKey` alone, no pulled bundle's key was seen.
    const pulled = (bytes, content_key, ext) => ({ row: { sha256: sha256(bytes), content_key, platform: 'J2ME', ext, bytes: bytes.length, title: null, first_day: '2026-12-26', seen: 1, status: 'queued', note_code: null, pin: null, stored: 1, updated_at: '2026-12-26T00:00:00.000Z' } });
    const pulledJarBytes = zipOf({ 'game/game.jar': innerJar, 'M.class': 'x', 'pulled.txt': 'j' });
    const pulledJar = bundle({}, pulledJarBytes, pulled(pulledJarBytes, `jar:${md5(pulledJarBytes)}`, 'jar'));
    const pulledZipBytes = zipOf({ 'game/game.jar': innerJar, 'pulled.txt': 'z' });
    const pulledZip = bundle({}, pulledZipBytes, pulled(pulledZipBytes, `jar:${md5(innerJar)}`, 'zip'));
    const [vPulledJar, vPulledZip] = [await judge(pulledJar), await judge(pulledZip)];
    cases.push(['a pulled bundle (the queue’s row: `content_key`) is named by its key too — a jar the shell read as a jar is run as a jar, though it wraps one, and a zip that only wraps one as the zip', vPulledJar.identity?.container === 'jar' && vPulledJar.identity.contentKey === `jar:${md5(pulledJarBytes)}` && namedAs(pulledJar) === 'jar' && vPulledZip.identity?.container === 'zip' && vPulledZip.identity.contentKey === `jar:${md5(innerJar)}` && namedAs(pulledZip) === 'zip']);
    const pulledOffBytes = zipOf({ 'game/game.jar': innerJar, 'off.txt': 'p' });
    const pulledOff = bundle({ A: runsOf.A(), B: runsOf.B() }, pulledOffBytes, pulled(pulledOffBytes, `jar:${'0'.repeat(32)}`, 'zip'));
    const vPulledOff = await judge(pulledOff);
    cases.push(['a pulled bundle whose `content_key` the engine gives under neither name is key-mismatch: no verdict, and nothing is run', vPulledOff.threw instanceof Unmeasured && vPulledOff.threw.message === 'key-mismatch' && !existsSync(join(pulledOff.dir, 'verify.json')) && calls(pulledOff).length === 0]);
    // Both spellings in one meta.json: `contentKey` is the one read.
    const bothBytes = zipOf({ 'game/game.jar': innerJar, 'both.txt': 'b' });
    const both = bundle({}, bothBytes, { meta: { contentKey: `jar:${md5(innerJar)}`, content_key: `jar:${'0'.repeat(32)}` } });
    const vBoth = await judge(both);
    cases.push(['where meta.json holds `contentKey` and `content_key`, `contentKey` is the key', vBoth.identity?.container === 'zip' && namedAs(both) === 'zip']);
    // make-bundle writes the row's names: its rehearsal is judged down the same path as a pulled bundle.
    const rehearsalBytes = zipOf({ 'game/game.jar': innerJar, 'M.class': 'x', 'rehearsal.txt': 'r' });
    writeFileSync(join(tmp, 'rehearsal.jar'), rehearsalBytes);
    const made = spawnSync(process.execPath, [SELF, 'make-bundle', join(tmp, 'rehearsal.jar'), parent, '--identify-bin', o.identifyBin], { encoding: 'utf8' });
    const rehearsal = { dir: join(parent, sha256(rehearsalBytes)), sha: sha256(rehearsalBytes) };
    const madeMeta = made.status === 0 ? read(join(rehearsal.dir, 'meta.json')) : {};
    const vRehearsal = made.status === 0 ? await judge(rehearsal) : {};
    cases.push(['make-bundle writes meta.json under the row’s names (`content_key` · `ext` · `bytes`, no `contentKey`), and the bundle is run under the name the file had', Object.keys(madeMeta).join() === 'sha256,content_key,platform,ext,bytes,title' && Object.keys(madeMeta).every((k) => k in pulled(rehearsalBytes, '', '').row) && madeMeta.content_key === `jar:${md5(rehearsalBytes)}` && madeMeta.ext === 'jar' && madeMeta.bytes === rehearsalBytes.length && vRehearsal.identity?.container === 'jar' && namedAs(rehearsal) === 'jar']);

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
    // A run the host starved, in each of the five runs (review F1's six rows): whatever it counted, it
    // is «could not measure», its record is gone, and nothing is drafted.
    const killed = { kill: true, line: {}, shots: {} };
    const thin = { ...ok, result: 'UNMEASURED', ticks: 3 }; // reached its deadline in 3 ticks
    const blank = { line: { ...ok, content: false, paints: 1, ticks: 3 }, shots: { [timedName(1)]: png(new Set()) } };
    const thinPlay = { line: { ...thin, paints: 1, input_steps: 2, input_steps_total: 700 }, shots: { [timedName(10)]: screen(0) } };
    const thinLong = runsOf.none({ ...thin, paints: 0, input_steps: 1, input_steps_total: 900 });
    const good = { A: runsOf.A(), B: runsOf.B(), P: runsOf.moving() };
    const noRecord = (b, ...ns) => ns.every((n) => ['', '.json', '.stderr'].every((x) => !existsSync(join(b.dir, 'verify', n + x))));
    const noVerdict = (b, v, reason) => v.threw instanceof Unmeasured && v.threw.message === reason && !existsSync(join(b.dir, 'verify.json')) && !existsSync(join(b.dir, 'compat-row.json'));
    for (const [what, planned, reason, ran, gone] of [
      ['probes the census killed at its wall-clock limit are not a boot failure', { A: killed, B: killed }, 'starved-probe', 'A,B,A,B', ['A', 'B']],
      ['probes that painted one blank frame in 3 ticks are not a blank title', { A: blank, B: blank }, 'starved-probe', 'A,B,A,B', ['A', 'B']],
      ['a policy run of 3 ticks is not a stall', { ...good, P: thinPlay, P2: thinPlay }, 'starved-play', 'A,B,P', ['P']],
      ['a policy run the census killed is not an engine error', { ...good, P: killed }, 'starved-play', 'A,B,P', ['P']],
      ['a long run the census killed is not an engine error', { ...good, L: killed }, 'starved-long', 'A,B,P,L', ['L']],
      ['a long run of 3 ticks did not last', { ...good, L: thinLong }, 'starved-long', 'A,B,P,L', ['L']],
    ]) {
      const b = bundle(planned);
      const v = await judge(b);
      cases.push([`${what}: ${reason}, its record erased, no verdict and no row`, noVerdict(b, v, reason) && calls(b).join() === ran && noRecord(b, ...gone)]);
    }
    const pairStarved = bundle({ ...good, P: runsOf.still(), P2: thinPlay });
    const vPairStarved = await judge(pairStarved);
    cases.push(['a starved pair run settles nothing about a stall, and the first run is kept', noVerdict(pairStarved, vPairStarved, 'starved-play') && noRecord(pairStarved, 'P2') && existsSync(join(pairStarved.dir, 'verify/P.json'))]);
    // The next call measures that run again and nothing else — also when the record was left by a call that still kept it.
    const again = bundle({ ...good, 'L.1': thinLong, L: runsOf.long() });
    const firstAgain = await judge(again);
    const secondAgain = await judge(again);
    const ranAgain = calls(again).join();
    writeFileSync(join(again.dir, 'verify/L.json'), JSON.stringify({ result: 'FAIL', reason: 'died on SIGKILL (census kill at 360s)', paints: 0, shots: [] }));
    rmSync(join(again.dir, 'verify.json'));
    const thirdAgain = await judge(again);
    cases.push(
      ['the call after a starved run measures that run again, and only that one', firstAgain.threw?.message === 'starved-long' && secondAgain.verdict === 'playable' && ranAgain === 'A,B,P,L,L'],
      ['a starved record found on disk is erased and measured again, not read', thirdAgain.verdict === 'playable' && calls(again).join() === 'A,B,P,L,L,L'],
    );
    // A call that stopped at its long run, gone on with by a call that asks for other runs (review of
    // PR 760, F1): a recipe call then one without it, the other way round, then another recipe — and
    // the same recipe, which is the one call that goes on where the first stopped.
    const stopsAtLong = () => bundle({ ...good, 'L.1': thinLong, L: runsOf.long() });
    const keysHead = (b, r) => readFileSync(join(plan, b.sha.slice(0, 12), `${r}.keys-head`), 'utf8').trim();
    const [recipeThenNone, noneThenRecipe, recipeThenOther, recipeThenSame] = [stopsAtLong(), stopsAtLong(), stopsAtLong(), stopsAtLong()];
    const stopped = [await judge(recipeThenNone, { keys: 'OK:2' }), await judge(noneThenRecipe), await judge(recipeThenOther, { keys: 'OK:2' }), await judge(recipeThenSame, { keys: 'OK:2' })];
    const headsAtStop = [recipeThenNone, noneThenRecipe].map((b) => keysHead(b, 'P')).join();
    const [vThenNone, vThenRecipe, vThenOther, vThenSame] = [await judge(recipeThenNone), await judge(noneThenRecipe, { keys: 'OK:2' }), await judge(recipeThenOther, { keys: 'DOWN:1 OK:9' }), await judge(recipeThenSame, { keys: 'OK:2' })];
    cases.push(
      ['a recipe call that stopped at its long run is not what the generic keys reach: a call without the recipe makes its own play run', stopped.every((v) => v.threw?.message === 'starved-long') && headsAtStop === 'OK:2,' && vThenNone.verdict === 'playable' && calls(recipeThenNone).join() === 'A,B,P,L,P,L' && keysHead(recipeThenNone, 'P') === '' && vThenNone.play.by === 'generic-keys' && vThenNone.play.recipe === null && 'progress' in rowOf(recipeThenNone).axes],
      ['nor is a generic-keys play run carried into a recipe call’s verdict', vThenRecipe.verdict === 'playable' && calls(noneThenRecipe).join() === 'A,B,P,L,P,L' && keysHead(noneThenRecipe, 'P') === 'OK:2' && vThenRecipe.play.by === 'recipe' && vThenRecipe.play.recipe === 'OK:2' && !('progress' in rowOf(noneThenRecipe).axes)],
      ['a play run under another recipe is another run; under the same one it is kept, and only the long run is made', calls(recipeThenOther).join() === 'A,B,P,L,P,L' && vThenOther.play.recipe === 'DOWN:1 OK:9' && keysHead(recipeThenOther, 'L') === 'DOWN:1 OK:9' && vThenSame.verdict === 'playable' && calls(recipeThenSame).join() === 'A,B,P,L,L' && vThenSame.play.recipe === 'OK:2'],
    );
    // `wie_identify` out of time, or printing a line too many (review of PR 760, F2): its stderr is in what is thrown.
    // The bound is the time late.sh has to start and write its line, not a wait this case wants short: at 500 ms a
    // busy host cut it before the `echo` and the case read red 3 runs of 5 (review of PR 794, F4).
    const failing = (name, body) => (writeFileSync(join(tmp, name), `#!/bin/sh\necho "words of ${name}" >&2\n${body}\n`, { mode: 0o755 }), join(tmp, name));
    const thrown = (...args) => {
      try {
        return identify(...args) && '';
      } catch (e) {
        return String(e.stack);
      }
    };
    const [late, wordy] = [thrown(failing('late.sh', 'exec sleep 60'), ['x'], 10_000), thrown(failing('wordy.sh', 'echo a; echo b'), ['x'])];
    cases.push(['wie_identify out of time, or printing a line too many, leaves what it wrote to stderr in what is thrown', /ETIMEDOUT/.test(late) && /words of late\.sh/.test(late) && /printed 2 lines for 1 files/.test(wordy) && /words of wordy\.sh/.test(wordy)]);
    const hang = { result: 'FAIL', stop: 'deadline', paints: 0, ticks: 100 };
    const hung = bundle({ A: runsOf.none(hang), B: runsOf.none(hang) });
    const vHung = await judge(hung);
    cases.push(['a deadline after 100 ticks is the title hanging, not the host: still not-yet', vHung.verdict === 'not-yet' && vHung.reasons.join() === 'boot-fail' && calls(hung).join() === 'A,B']);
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

    // ── a long run that showed one screen ──
    // A long loop that walked into a menu and stayed (the first listing: 29 frames of a settings screen).
    const at600 = { long: 600 };
    const planned = (b, f) => (existsSync(join(plan, b.sha.slice(0, 12), f)) ? readFileSync(join(plan, b.sha.slice(0, 12), f), 'utf8').trim() : null); // null: that run was never made
    const flagsOf = (b, r) => planned(b, `${r}.flags`);
    const gotOut = bundle({ ...good, L: oneScreen(), L2: escaped() });
    const vGotOut = await judge(gotOut, at600);
    cases.push(
      ['a long run whose every frame is one screen is made once more with the escapes; that run kept bringing new screens, so the verdict’s long run is that one', vGotOut.verdict === 'playable' && calls(gotOut).join() === 'A,B,P,L,L2' && vGotOut.long?.stuck === false && vGotOut.long?.record === 'L2' && vGotOut.long?.distinct_screens === 1 && vGotOut.long?.retry?.longplay === 'ok' && vGotOut.long?.retry?.escapes === 2 && vGotOut.long?.retry?.stall_secs === 20 && /verify\/L2\//.test(vGotOut.captures.last) && vGotOut.runs.L?.result === 'UNMEASURED' && vGotOut.runs.L2?.relaunches === 1 && vGotOut.timing.long2 >= 0 && rowOf(gotOut)?.axes.longplay === 'ok'],
      ['the second run is the same loop with the census’s escapes and relaunches after the clock’s flags, and keeps its timed frames only — the first run has neither', flagsOf(gotOut, 'L2') === `8|${PROGRESS_ESCAPES.length}|${PROGRESS_STALL}` && flagsOf(gotOut, 'L') === '1|0|' && read(join(gotOut.dir, 'verify/L2.json'))?.args.join(' ') === ESCAPE.join(' ') && pngs(join(gotOut.dir, 'verify/L2')).length === 29 && pngs(join(gotOut.dir, 'verify/L2')).every((f) => /__t\d+\.\d\.png$/.test(f))],
    );
    const stays = bundle({ ...good, L: oneScreen(), L2: long600((i) => screen(i % 2)) }); // out to the menu and back in, to the end
    const vStays = await judge(stays, at600);
    const staysRuns = calls(stays).join();
    const vStaysAgain = await judge(stays, at600);
    cases.push(['a second run that never got anywhere — two screens in turn — leaves «long = stuck» in the record: the first long run stands, and the verdict is the one the play run earned', vStays.verdict === 'playable' && vStays.reasons.length === 0 && vStays.play?.reached === true && vStays.long?.stuck === true && vStays.long?.record === 'L' && vStays.long?.retry?.longplay === 'ok' && vStays.long?.retry?.distinct_screens === 2 && vStays.long?.retry?.last_new_secs === 40 && rowOf(stays)?.status === 'playable' && /verify\/L2\//.test(vStays.captures.last) && staysRuns === 'A,B,P,L,L2' && vStaysAgain.long?.stuck === true && calls(stays).join() === staysRuns]);
    const quitByEscapes = bundle({ ...good, L: oneScreen(), L2: escaped({ ...ok, result: 'UNMEASURED', stop: 'clean exit', stall_escapes: 9, relaunches: 8 }) });
    const vQuitByEscapes = await judge(quitByEscapes, at600);
    cases.push(['a second run the escapes quit for good measured the escapes: stuck, the first long run stands — not needs-play', vQuitByEscapes.verdict === 'playable' && vQuitByEscapes.long?.stuck === true && vQuitByEscapes.long?.record === 'L' && vQuitByEscapes.long?.retry?.longplay === 'short' && vQuitByEscapes.long?.retry?.relaunches === 8 && rowOf(quitByEscapes)?.axes.longplay === 'ok']);
    const failsOut = bundle({ ...good, L: oneScreen(), L2: escaped({ ...ok, result: 'FAIL', stop: 'error', reason: 'tick error: java.lang.NullPointerException\n at java/lang/Thread.run()V' }) });
    const vFailsOut = await judge(failsOut, at600);
    cases.push(['a second run that fails is a long run that failed: limited, with that run’s failure', vFailsOut.verdict === 'limited' && vFailsOut.reasons.join() === 'longplay-error' && vFailsOut.failure?.run === 'L2' && /NullPointerException/.test(vFailsOut.failure?.error ?? '') && vFailsOut.long?.record === 'L2' && vFailsOut.long?.stuck === true && rowOf(failsOut)?.axes.longplay === 'no']);
    // A still screen that is play (a board with the cursor walking, after two frames of intro), and the runs above.
    const board = bundle({ ...good, L: long600((i) => (i < 2 ? screen(i + 1) : settings(i))) });
    const vBoard = await judge(board, at600);
    cases.push(
      ['a long run that showed anything before its still screen is not called stuck, and no second run is made', vBoard.verdict === 'playable' && vBoard.long?.stuck === false && vBoard.long?.record === 'L' && vBoard.long?.distinct_screens === 3 && vBoard.long?.retry === null && calls(board).join() === 'A,B,P,L' && !existsSync(join(board.dir, 'verify/L2'))],
      ['a long run that moved says so, and a file whose play run never reached play has no long run to ask: needs-play as before', vPlay.long?.stuck === false && vPlay.long?.retry === null && vStuck.verdict === 'needs-play' && vStuck.long === null && vLong.long === null],
    );
    // The second run is a run like the others: starved, cut by the budget, made under another clock.
    const hungryRetry = bundle({ ...good, L: oneScreen(), 'L2.1': thinLong, L2: escaped() });
    const vHungryRetry = await judge(hungryRetry, at600);
    const hungryKept = noRecord(hungryRetry, 'L2') && existsSync(join(hungryRetry.dir, 'verify/L.json')) && !existsSync(join(hungryRetry.dir, 'verify.json'));
    const vHungryNext = await judge(hungryRetry, at600);
    let retryStages = 0;
    const cutRetry = bundle({ ...good, L: oneScreen(), L2: escaped() });
    const vCutRetry = await judge(cutRetry, { ...at600, over: () => ++retryStages > 3 }); // room for the probes, the play run and the long run
    const cutOpen = !existsSync(join(cutRetry.dir, 'verify.json'));
    const vCutNext = await judge(cutRetry, at600);
    const vReclocked = await judge(gotOut, { ...at600, emulatedClock: true, clockPaintUs: '8000' });
    const reclockedArgs = read(join(gotOut.dir, 'verify/L2.json'))?.args ?? [];
    cases.push(
      ['a starved second run is «could not measure»: its record erased, the first long run kept, and the next call makes that run alone', vHungryRetry.threw?.message === 'starved-long' && hungryKept && vHungryNext.verdict === 'playable' && vHungryNext.long?.record === 'L2' && calls(hungryRetry).join() === 'A,B,P,L,L2,L2'],
      ['a call out of budget after the long run leaves the second run to the next call', vCutRetry.threw instanceof More && cutOpen && vCutNext.verdict === 'playable' && vCutNext.long?.record === 'L2' && calls(cutRetry).join() === 'A,B,P,L,L2'],
      ['a second run made on another clock is another run, as the play and long runs are', vReclocked.verdict === 'playable' && calls(gotOut).join() === 'A,B,P,L,L2,P,L,L2' && reclockedArgs[0] === '--emulated-clock' && reclockedArgs.slice(-ESCAPE.length).join(' ') === ESCAPE.join(' ') && reclockedArgs.length > ESCAPE.length + 1],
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
      const drafts = [rPlay, rNamed, rowOf(longFail), rowOf(playFail), rowOf(probeFail), rowOf(bare), rowOf(walked), rowOf(deafWalked)];
      cases.push(
        [`every row draft has the key set of a row of ${what} (${entries.length} rows, ${s.every.length} keys)`, drafts.every((r) => r && fits(r, s))],
        [`and in the same order as that list writes them`, drafts.every((r) => JSON.stringify(Object.keys(r ?? {})) === JSON.stringify(Object.keys(entries.find((e) => Object.keys(e).length === s.every.length))))],
        [`a draft with a key that list does not have, or without one it has, is caught (${what})`, !fits({ ...rPlay, note: 'x' }, s) && !fits(Object.fromEntries(Object.entries(rPlay).filter(([k]) => k !== 'game')), s) && !fits({ ...rPlay, axes: { ...rPlay.axes, fun: 'ok' } }, s)],
      );
    }

    // ── the command line: one batch, bare calls, a budget that cuts it ──
    const cliWith = (identifyBin, ...args) => spawnSync(process.execPath, [SELF, ...args, '--no-lease', '--bin', bin, '--identify-bin', identifyBin, '--pin', 'c'.repeat(40), '--long', '60'], { encoding: 'utf8', env: { ...process.env, WIE_CENSUS_LOCK: join(tmp, 'lock') } });
    const cli = (...args) => cliWith(o.identifyBin, ...args);
    const offKeyCli = cli(offKey.dir);
    cases.push(['… on the command line that is rc 2 and `verify/unmeasured.json` says key-mismatch', offKeyCli.status === 2 && read(join(offKey.dir, 'verify/unmeasured.json'))?.reason === 'key-mismatch' && !existsSync(join(offKey.dir, 'verify.json')) && calls(offKey).length === 0]);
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
    const clocked = bundle(all, undefined, { parent: join(tmp, 'clocked') });
    const clockRun = cli(clocked.dir, '--emulated-clock', '--clock-paint-us', '8000');
    const clockOf = (b) => ['A', 'B', 'P', 'L'].map((run) => readFileSync(join(plan, b.sha.slice(0, 12), `${run}.clock`), 'utf8').trim()).join();
    const afterRecipe = read(join(lone.dir, 'verify.json'));
    // A call cut after its play run, then gone on with on another clock (review of PR 759, F2) — both ways round.
    const emu = { emulatedClock: true, clockPaintUs: '8000' };
    const cutAfterPlay = () => {
      let stages = 0;
      return { over: () => ++stages > 2 }; // room for the probes and the play run
    };
    const [toEmu, toWall, sameClock] = [bundle(all), bundle(all), bundle(all)];
    const cuts = [await judge(toEmu, cutAfterPlay()), await judge(toWall, { ...emu, ...cutAfterPlay() }), await judge(sameClock, { ...emu, ...cutAfterPlay() })];
    const [vToEmu, vToWall, vSame] = [await judge(toEmu, emu), await judge(toWall), await judge(sameClock, emu)];
    const sameRuns = calls(sameClock).join();
    const vOtherValue = await judge(sameClock, { ...emu, clockPaintUs: '4000' });
    const orphaned = bundle(all, undefined, { parent: join(tmp, 'orphaned') });
    const orphanRun = cli(orphaned.dir, '--clock-paint-us', '8000');
    // One file the tool itself fails on (review F2): here `wie_identify` dies on the first bundle in name order.
    const four = [0, 1, 2, 3].map(() => bundle(all, undefined, { parent: join(tmp, 'poison') })).sort((a, b) => a.sha.localeCompare(b.sha));
    const dying = join(tmp, 'identify-dies.sh');
    writeFileSync(dying, `#!/bin/sh\necho "chatter $1" >&2\ncase "$1" in *${four[0].sha.slice(0, 12)}*) echo boom >&2; exit 101;; esac\nexec "${o.identifyBin}" "$@"\n`, { mode: 0o755 });
    const judgedOf = (bs) => bs.filter((b) => existsSync(join(b.dir, 'verify.json'))).length;
    const poisoned = cliWith(dying, '--batch', join(tmp, 'poison'), '--jobs', '1');
    const poisonedFirst = [poisoned.status, judgedOf(four), read(join(four[0].dir, 'verify/unmeasured.json'))?.reason].join();
    const poisonedAgain = cliWith(dying, '--batch', join(tmp, 'poison'), '--jobs', '1');
    // --force with --max (review F3): three judged bundles, one to judge again.
    const kept = [0, 1, 2].map(() => bundle(all, undefined, { parent: join(tmp, 'kept') })).sort((a, b) => a.sha.localeCompare(b.sha));
    cli('--batch', join(tmp, 'kept'), '--jobs', '1'); // one at a time: the validator's call log is read back per bundle
    const keptBefore = judgedOf(kept);
    for (const b of kept) writeFileSync(join(b.dir, 'verify/mark'), '');
    const forced = cli('--batch', join(tmp, 'kept'), '--max', '1', '--force', '--jobs', '1');
    const marks = kept.map((b) => existsSync(join(b.dir, 'verify/mark'))).join();
    const forcedRuns = kept.map((b) => calls(b).join()).join(' ');
    const recipeOne = cli('--batch', join(tmp, 'kept'), '--max', '1', '--keys', 'DOWN:1 OK:2');
    // The reviewer's N1 run: judged `input-none`, then called with a recipe.
    const deafCli = bundle({ A: runsOf.Aflat(), B: runsOf.B(), P: runsOf.moving(), L: runsOf.long() }, undefined, { parent: join(tmp, 'deaf') });
    const deafPlain = cli(deafCli.dir);
    const deafBefore = [read(join(deafCli.dir, 'verify.json'))?.reasons.join(), calls(deafCli).join()].join(' ');
    const deafRecipe = cli(deafCli.dir, '--keys', 'OK:2');
    // --keys on a bundle whose long run was made twice: the second run is erased and made under the recipe too.
    const twiceLong = bundle({ ...all, L: { ...runsOf.long(), shots: Object.fromEntries([20, 40, 60].map((s) => [timedName(s), screen(0)])) }, L2: runsOf.long() }, undefined, { parent: join(tmp, 'twice-long') });
    const twiceLongRuns = [cli(twiceLong.dir), cli(twiceLong.dir, '--keys', 'OK:2')];
    // `verify` is a file, not a directory (N3) — the first of two bundles in name order.
    const blocked = [0, 1].map(() => bundle(all, undefined, { parent: join(tmp, 'blocked') })).sort((a, b) => a.sha.localeCompare(b.sha));
    writeFileSync(join(blocked[0].dir, 'verify'), 'not a directory');
    const blockedRun = cli('--batch', join(tmp, 'blocked'), '--jobs', '1');
    const blockedRecipe = cli('--batch', join(tmp, 'blocked'), '--jobs', '1', '--keys', 'OK:2');
    // `verify` stopped being a directory after the bundle was judged (review of PR 760, F3 · F4) — a
    // file, then a link to a directory: a call that would judge it again erases nothing of it.
    const swapped = [0, 1].map(() => bundle(all, undefined, { parent: join(tmp, 'swapped') }));
    cli('--batch', join(tmp, 'swapped'), '--jobs', '1');
    mkdirSync(join(tmp, 'elsewhere'));
    writeFileSync(join(tmp, 'elsewhere', 'mark'), '');
    for (const [i, b] of swapped.entries()) {
      rmSync(join(b.dir, 'verify'), { recursive: true });
      if (i) symlinkSync(join(tmp, 'elsewhere'), join(b.dir, 'verify'));
      else writeFileSync(join(b.dir, 'verify'), 'not a directory');
    }
    const swappedState = () => swapped.map((b) => [lstatSync(join(b.dir, 'verify'), { throwIfNoEntry: false })?.isDirectory(), ...['verify.json', 'compat-row.json'].map((f) => (existsSync(join(b.dir, f)) ? sha256(readFileSync(join(b.dir, f))) : null))].join()).join(' ') + ` ${readFileSync(join(swapped[0].dir, 'verify'), 'utf8')} ${readdirSync(join(tmp, 'elsewhere')).join()}`;
    const swappedBefore = swappedState();
    const swappedRuns = [['--force'], ['--keys', 'OK:2'], ['--force', '--keys', 'OK:2']].map((more) => cli('--batch', join(tmp, 'swapped'), '--jobs', '1', ...more));
    // A clock flag as the last word of the command line (review of PR 759, N4).
    const valueless = bundle(all, undefined, { parent: join(tmp, 'valueless') });
    const valuelessRuns = [['--clock-step-us'], ['--clock-paint-us'], ['--clock-paint-us', '8000', '--clock-step-us']].map((more) => spawnSync(process.execPath, [SELF, valueless.dir, '--no-lease', '--bin', bin, '--identify-bin', o.identifyBin, '--emulated-clock', ...more], { encoding: 'utf8', env: { ...process.env, WIE_CENSUS_LOCK: join(tmp, 'lock') } }));
    // The same directory twice on one command line (review F4).
    const twice = bundle(all, undefined, { parent: join(tmp, 'twice') });
    const twiceRun = cli(twice.dir, join(twice.dir, '.'), '--jobs', '2');
    const printed = capped.stdout + capped.stderr + rest.stdout + rest.stderr + byName.stdout + byName.stderr + poisoned.stdout + poisoned.stderr + forced.stdout + forced.stderr + twiceRun.stdout + twiceRun.stderr;
    cases.push(
      ['--max judges that many and leaves the rest', afterCap === 1 && /1 to judge \(--max 1\)/.test(capped.stdout)],
      ['a batch with a file it could not measure says so with rc 2, and keeps what it judged', rest.status === 2 && three.filter((b) => existsSync(join(b.dir, 'verify.json'))).length === 2 && read(join(three[2].dir, 'verify/unmeasured.json'))?.reason === 'starved-probe' && read(join(three[0].dir, 'verify.json')).identity.title === 'Batch Title'],
      ['a budget that is spent ends at the call cap with rc 3, not in a verdict', spentOut.status === 3 && leftOpen],
      ['a bundle named on the command line is judged the same way, rc 0', byName.status === 0 && read(join(lone.dir, 'verify.json'))?.verdict === 'playable' && /per file .* median/.test(byName.stdout)],
      ['--keys on a judged bundle runs the play and long runs again under the recipe, and keeps the probes', recipeRun.status === 0 && before === 'A,B,P,L' && calls(lone).join() === 'A,B,P,L,P,L' && afterRecipe?.verdict === 'playable' && afterRecipe.play.by === 'recipe' && !('progress' in read(join(lone.dir, 'compat-row.json')).axes)],
      ['--emulated-clock reaches the play and long runs — not the probes — and the record says so, only when asked', clockRun.status === 0 && clockOf(clocked) === 'wall,wall,emulated 8000,emulated 8000' && read(join(clocked.dir, 'verify.json'))?.play.clock === 'emulated' && clockOf(lone) === 'wall,wall,wall,wall' && !('clock' in afterRecipe.play)],
      ['a play run made on the wall clock is not carried into an emulated-clock verdict: it is run again, and the record is the clock it ran on', cuts.every((c) => c.threw instanceof More) && vToEmu.verdict === 'playable' && calls(toEmu).join() === 'A,B,P,P,L' && clockOf(toEmu) === 'wall,wall,emulated 8000,emulated 8000' && vToEmu.play.clock === 'emulated' && vToEmu.play.clock_paint_us === 8000 && !('clock_step_us' in vToEmu.play)],
      ['nor an emulated-clock one into a wall-clock verdict', vToWall.verdict === 'playable' && calls(toWall).join() === 'A,B,P,P,L' && clockOf(toWall) === 'wall,wall,wall,wall' && !('clock' in vToWall.play)],
      ['a run on the same clock is kept; another value of that clock is another run', vSame.verdict === 'playable' && sameRuns === 'A,B,P,L' && calls(sameClock).join() === 'A,B,P,L,P,L' && vOtherValue.play.clock_paint_us === 4000 && clockOf(sameClock) === 'wall,wall,emulated 4000,emulated 4000'],
      ['a value of the emulated clock without --emulated-clock is rc 2, and nothing is run', orphanRun.status === 2 && /--emulated-clock/.test(orphanRun.stderr) && calls(orphaned).length === 0 && !existsSync(join(orphaned.dir, 'verify'))],
      ['a file the tool fails on is that file’s «could not measure» (tool-error, rc 2): the rest of the batch is judged', poisonedFirst === '2,3,tool-error' && typeof read(join(four[0].dir, 'verify/unmeasured.json'))?.error === 'string' && new RegExp(`${four[0].sha.slice(0, 12)} UNMEASURED — tool-error`).test(poisoned.stdout)],
      ['and the next call does the same: rc 2, the judged ones kept and not run again', poisonedAgain.status === 2 && judgedOf(four) === 3 && /3 already judged · 1 to judge/.test(poisonedAgain.stdout) && four.slice(1).every((b) => calls(b).join() === 'A,B,P,L')],
      ['--force with --max erases and judges again that many, and leaves every other bundle as it was', keptBefore === 3 && forced.status === 0 && judgedOf(kept) === 3 && marks === 'false,true,true' && forcedRuns === 'A,B,P,L,A,B,P,L A,B,P,L A,B,P,L' && /3 bundles · 1 to judge again \(--max 1\)/.test(forced.stdout)],
      ['--keys with --max does too', recipeOne.status === 0 && judgedOf(kept) === 3 && kept.map((b) => read(join(b.dir, 'verify.json')).play.by).join() === 'recipe,generic-keys,generic-keys'],
      ['--keys on a bundle judged input-none runs the play and long runs under the recipe, rc 0', deafPlain.status === 0 && deafBefore === 'input-none A,B,A,B' && deafRecipe.status === 0 && calls(deafCli).join() === 'A,B,A,B,P,L' && read(join(deafCli.dir, 'verify.json'))?.verdict === 'limited' && read(join(deafCli.dir, 'verify.json')).play.recipe === 'OK:2'],
      ['what wie_identify writes to stderr is not printed, and a failure’s words stay in unmeasured.json', !/chatter|boom/.test(poisoned.stdout + poisoned.stderr + poisonedAgain.stdout + poisonedAgain.stderr) && /boom/.test(read(join(four[0].dir, 'verify/unmeasured.json'))?.error ?? '')],
      ['a bundle whose `verify` is not a directory is skipped (verify-not-a-directory, rc 2) and left as it was: the next one is judged, with --keys too', [blockedRun, blockedRecipe].every((r) => r.status === 2 && new RegExp(`${blocked[0].sha.slice(0, 12)} UNMEASURED — verify-not-a-directory`).test(r.stdout)) && judgedOf(blocked) === 1 && readFileSync(join(blocked[0].dir, 'verify'), 'utf8') === 'not a directory' && read(join(blocked[1].dir, 'verify.json'))?.play.by === 'recipe'],
      ['a judged bundle whose `verify` is no directory any more keeps its verify.json and compat-row.json under --force and --keys, and the call is rc 2', !/null/.test(swappedBefore) && swappedRuns.every((r) => r.status === 2 && swapped.every((b) => new RegExp(`${b.sha.slice(0, 12)} UNMEASURED — verify-not-a-directory`).test(r.stdout))) && swappedState() === swappedBefore && swapped.every((b) => calls(b).join() === 'A,B,P,L')],
      ['--keys runs a long run’s second run again as well, under the recipe', twiceLongRuns.every((r) => r.status === 0) && calls(twiceLong).join() === 'A,B,P,L,L2,P,L,L2' && read(join(twiceLong.dir, 'verify.json'))?.long?.record === 'L2' && planned(twiceLong, 'L2.keys-head') === 'OK:2'],
      ['a clock flag with no number after it is rc 2, and nothing is run — not a run on the default', valuelessRuns.every((r) => r.status === 2 && /--emulated-clock/.test(r.stderr)) && calls(valueless).length === 0 && !existsSync(join(valueless.dir, 'verify'))],
      ['a directory named twice is judged once', twiceRun.status === 0 && calls(twice).join() === 'A,B,P,L' && /1 bundles · 0 already judged · 1 to judge/.test(twiceRun.stdout)],
      ['what is printed names a file by 12 hex and carries no title', !/[0-9a-f]{13,}/.test(printed.replaceAll('c'.repeat(40), '')) && !/Batch Title/.test(printed) && new RegExp(`intake-verify: ${three[0].sha.slice(0, 12)} playable`).test(printed)],
    );

    // ── the title's own saved script (docs/keys), used without being handed it ──
    const keysDir = join(tmp, 'keys');
    const noKeys = join(tmp, 'no-keys');
    for (const dir of [keysDir, noKeys]) mkdirSync(dir);
    const script = (b, name, text = 'DOWN:1 OK:3\n# the path into play\n# reaches: play\n') => writeFileSync(join(keysDir, `x-${b.sha.slice(0, 12)}-${name}.keys`), text);
    const source = (b, name) => `docs/keys/x-${b.sha.slice(0, 12)}-${name}.keys`;
    const emulatedFor = [];
    const list = (b) => {
      emulatedFor.push(b.sha.slice(0, 12));
      writeFileSync(join(keysDir, 'clock.tsv'), `# sha12\tclock\twhy\n${emulatedFor.map((s) => `${s}\temulated\twhy\n`).join('')}`);
    };
    const same = (a, b) => JSON.stringify({ ...a, generatedAt: null }) === JSON.stringify({ ...b, generatedAt: null });
    const playKeys = (v) => Object.keys(v.play ?? {}).join();
    const [offList, onList, askedClock, givenKeys, needy, twoScripts, plain, unmarked, markedSecond, loose, garbled, deafOwn] = Array.from({ length: 11 }, () => bundle(all)).concat(bundle({ A: runsOf.Aflat(), B: runsOf.B(), P: runsOf.moving(), L: runsOf.long() }));
    for (const b of [offList, onList, askedClock, givenKeys, deafOwn]) script(b, 'far');
    for (const b of [onList, askedClock, givenKeys, needy]) list(b);
    script(needy, 'far', '# needs: save\n# reaches: play\nDOWN:1 OK:3\n');
    script(twoScripts, 'a', '# the report\'s path.\n# reaches: play\n#   needs:  save\nOK:7\n');
    script(twoScripts, 'b', 'OK:8\n# reaches: play\n');
    // A script is a path to a screen, and only one that says the screen is play is used unasked (review of PR 794, F1).
    script(unmarked, 'menu', '# a path to the slot picker. It reaches a menu, and stays there.\nDOWN:1 OK:3\n');
    script(markedSecond, 'a-menu', 'OK:7\n');
    script(markedSecond, 'b-play', 'OK:8\n# into play\n# reaches: play\n');
    // Read loosely in case and blanks — and a line meant for the tool that it cannot read stops the script (F3).
    script(loose, 'a', 'OK:7\n   #Reaches:  Play\n \t# NEEDS : Save\n');
    script(loose, 'b', 'OK:8\r\n\t#  REACHES :play\r\n');
    const garbledLines = ['# needs save', '# ★needs: save', '# needs:', '# needs: network', '# reaches play', '# Reaches the field: play', '# reaches: menu', '# ★reaches: play\n# reaches: play'];
    garbledLines.forEach((l, i) => script(garbled, `${i}`, `OK:${i + 1}\n# reaches: play\n${l}\n`));
    script(garbled, 'z', 'OK:9\n# reaches: play\n# It needs no save, and reaches play: the needs and reaches of its prose are no line of their own.\n');
    const vOffList = await judge(offList, { keysDir });
    const vOnList = await judge(onList, { keysDir });
    const vAskedClock = await judge(askedClock, { keysDir, emulatedClock: true, clockPaintUs: '8000' });
    const vGivenKeys = await judge(givenKeys, { keysDir, keys: 'OK:9' });
    const vNeedy = await judge(needy, { keysDir });
    const needyRuns = calls(needy).join();
    const vNeedyBare = await judge(needy, { keysDir: noKeys });
    const vTwo = await judge(twoScripts, { keysDir });
    const vPlain = await judge(plain, { keysDir });
    const vUnmarked = await judge(unmarked, { keysDir });
    const vUnmarkedBare = await judge(unmarked, { keysDir: noKeys });
    const vMarkedSecond = await judge(markedSecond, { keysDir });
    const vLoose = await judge(loose, { keysDir });
    const said = [];
    const vGarbled = await judge(garbled, { keysDir, say: (l) => said.push(l) });
    const shout = bundle(all, undefined, { parent: join(tmp, 'shout') });
    script(shout, 'a', 'OK:1\n# reaches: play\n\n# needs save\n');
    const shoutCall = cli(shout.dir, '--keys-dir', keysDir);
    const vShout = read(join(shout.dir, 'verify.json'));
    const vPlainBare = await judge(plain, { keysDir: noKeys });
    const vDeafOwn = await judge(deafOwn, { keysDir });
    // The autopilot's two calls (bin/fp-report-autopilot): a first judgment, then --force once a verify.json is there — never --keys.
    const refix = bundle(all, undefined, { parent: join(tmp, 'refix') });
    const firstCall = cli(refix.dir, '--keys-dir', keysDir);
    const vFirst = read(join(refix.dir, 'verify.json'));
    script(refix, 'field');
    list(refix);
    const forcedCall = cli(refix.dir, '--force', '--keys-dir', keysDir);
    const vForced = read(join(refix.dir, 'verify.json'));
    const committed = savedScripts('');
    cases.push(
      ['a title with a script in docs/keys is judged under it without --keys: ahead of the policy and of the long loop, and verify.json names the file', vOffList.verdict === 'playable' && vOffList.play.by === 'recipe' && vOffList.play.recipe_source === source(offList, 'far') && vOffList.play.recipe === 'DOWN:1 OK:3\n# the path into play\n# reaches: play' && planned(offList, 'P.keys-head') === 'DOWN:1 OK:3' && planned(offList, 'L.keys-head') === 'DOWN:1 OK:3' && calls(offList).join() === 'A,B,P,L' && !('progress' in rowOf(offList).axes)],
      ['on the wall clock when docs/keys/clock.tsv does not hold the title', clockOf(offList) === 'wall,wall,wall,wall' && !('clock' in vOffList.play) && !('clock_from' in vOffList.play)],
      ['and on the emulated clock when it lists the title there — the play and long runs, not the probes — the record saying the list chose', vOnList.verdict === 'playable' && vOnList.play.recipe_source === source(onList, 'far') && clockOf(onList) === 'wall,wall,emulated,emulated' && vOnList.play.clock === 'emulated' && vOnList.play.clock_from === CLOCK_LIST],
      ['a clock the call asks for is the one it gets, with its values, and the list is not what chose', clockOf(askedClock) === 'wall,wall,emulated 8000,emulated 8000' && vAskedClock.play.clock_paint_us === 8000 && !('clock_from' in vAskedClock.play) && vAskedClock.play.recipe_source === source(askedClock, 'far')],
      ['--keys wins over the saved script, and runs on the clock the call gave — the list moves a saved script alone', vGivenKeys.play.recipe === 'OK:9' && vGivenKeys.play.recipe_source === 'arg' && planned(givenKeys, 'P.keys-head') === 'OK:9' && clockOf(givenKeys) === 'wall,wall,wall,wall' && !('clock_from' in vGivenKeys.play)],
      ['a script that says `# needs: save` is not used — a queue bundle brings no save: the generic keys on the wall clock, the verdict a title with no script gets', vNeedy.verdict === 'playable' && vNeedy.play.by === 'generic-keys' && vNeedy.play.recipe === null && playKeys(vNeedy) === playKeys(vPlay) && planned(needy, 'P.keys-head') === '' && clockOf(needy) === 'wall,wall,wall,wall' && 'progress' in rowOf(needy).axes && same(vNeedy, vNeedyBare) && needyRuns === 'A,B,P,L' && calls(needy).join() === needyRuns],
      ['of two scripts that reach play the first in name order that needs nothing is the one', vTwo.play.recipe_source === source(twoScripts, 'b') && planned(twoScripts, 'P.keys-head') === 'OK:8'],
      ['a script that does not say `# reaches: play` is not used — a path to a menu is no path into play: the generic keys on the wall clock, the verdict a title with no script gets, and nothing said', vUnmarked.verdict === 'playable' && vUnmarked.play.by === 'generic-keys' && vUnmarked.play.recipe === null && !('recipe_source' in vUnmarked.play) && planned(unmarked, 'P.keys-head') === '' && planned(unmarked, 'L.keys-head') === '' && 'progress' in rowOf(unmarked).axes && same(vUnmarked, vUnmarkedBare) && calls(unmarked).join() === 'A,B,P,L' && ownScript(unmarked.sha.slice(0, 12), keysDir).refused.length === 0],
      ['and when the first script in name order does not say it and the second does, the second is the one', vMarkedSecond.verdict === 'playable' && vMarkedSecond.play.recipe_source === source(markedSecond, 'b-play') && planned(markedSecond, 'P.keys-head') === 'OK:8' && planned(markedSecond, 'L.keys-head') === 'OK:8'],
      ['the two lines are read loosely in case and in blanks: a `NEEDS : Save` is a need, a `REACHES :play` reaches play', vLoose.play.recipe_source === source(loose, 'b') && planned(loose, 'P.keys-head') === 'OK:8' && scriptSays('   #Reaches:  Play\n \t# NEEDS : Save\n').needs.join() === 'save' && ownScript(loose.sha.slice(0, 12), keysDir).refused.length === 0],
      ['a `needs` · `reaches` line the tool cannot read — no colon, a mark before the word, no value, a value it does not know — stops that script though it says `# reaches: play` too, and the call says which file and line; prose that holds the words does not', vGarbled.play.recipe_source === source(garbled, 'z') && planned(garbled, 'P.keys-head') === 'OK:9' && said.length === garbledLines.length && garbledLines.every((_, i) => said[i].includes(`${source(garbled, `${i}`)} not used — its line 3 `)) && !said.some((l) => l.includes(source(garbled, 'z')))],
      ['on the command line the refusal is on stderr, and the title is judged under the generic keys', shoutCall.status === 0 && vShout?.play.by === 'generic-keys' && shoutCall.stderr.includes(`${source(shout, 'a')} not used — its line 4 `) && !/[0-9a-f]{13,}/.test(shoutCall.stderr)],
      ['a title with no script is judged as it was: the same verify.json with and without a docs/keys beside it, no run made again, no new field', vPlain.verdict === 'playable' && same(vPlain, vPlainBare) && calls(plain).join() === 'A,B,P,L' && planned(plain, 'P.keys-head') === '' && clockOf(plain) === 'wall,wall,wall,wall' && playKeys(vPlain) === 'reached,by,window_secs,last_new_secs,stall_secs,distinct_screens,recipe' && playKeys(vPlain) === playKeys(vPlay) && 'progress' in rowOf(plain).axes],
      ['a saved script is run for keys that changed no screen too, as --keys is', vDeafOwn.verdict === 'limited' && vDeafOwn.reasons.join() === 'input-none' && vDeafOwn.play?.recipe_source === source(deafOwn, 'far') && calls(deafOwn).join() === 'A,B,A,B,P,L'],
      ['on the command line too — the autopilot’s calls: a title judged under the generic keys, given a script since, is judged under it by --force alone, on the list’s clock', firstCall.status === 0 && vFirst?.play.by === 'generic-keys' && forcedCall.status === 0 && vForced?.verdict === 'playable' && vForced.play.recipe_source === source(refix, 'field') && vForced.play.clock_from === CLOCK_LIST && calls(refix).join() === 'A,B,P,L,A,B,P,L' && clockOf(refix) === 'wall,wall,emulated,emulated'],
      ['of the committed scripts: the field script of 1379b56de66e says it reaches play and is the one used; the help script of acc4215b7ec0 and the slot picker of 2a8a3dcd07eb are never used unasked (review of PR 794, F1); and no committed script has a `needs` · `reaches` line this tool cannot read', ownScript('1379b56de66e').saved?.source === 'docs/keys/ktf-1379b56de66e-field.keys' && ownScript('acc4215b7ec0').saved === null && savedScripts('acc4215b7ec0').length === 1 && savedScripts('2a8a3dcd07eb').length === 2 && ownScript('2a8a3dcd07eb').saved?.source !== 'docs/keys/lgt-2a8a3dcd07eb-slot-select.keys' && committed.every((k) => !k.unreadable.length)],
      ['the committed scripts that start from a save say so in a line a tool reads (`# needs: save`), and no script names a need this tool does not know', ['13d7e3c21856', 'c36cbe78011f'].every((s) => savedScripts(s).length > 0 && savedScripts(s).every((k) => k.needs.join() === 'save')) && committed.length > 10 && committed.every((k) => k.needs.every((n) => n === 'save')) && committed.filter((k) => /needs a save/i.test(k.text)).every((k) => k.needs.length)],
    );

    // ── a verdict a lane read off the screen (lane-verdict) ──
    {
      const laneParent = join(tmp, 'lane');
      const notice = join(tmp, 'notice.png');
      writeFileSync(notice, screen(5));
      writeFileSync(join(tmp, 'notice.txt'), 'the screen said so');
      symlinkSync(join(ROOT, 'Cargo.toml'), join(tmp, 'in-repo.png')); // a path that leads into the repository, whatever it holds
      const deafPlan = () => bundle({ A: runsOf.Aflat(), B: runsOf.B() }, undefined, { parent: laneParent });
      const [lvDeaf, lvForced, lvSwapped] = [deafPlan(), deafPlan(), deafPlan()];
      const lvStuck = bundle({ A: runsOf.A(), B: runsOf.B(), P: runsOf.still(), P2: runsOf.still() }, undefined, { parent: laneParent });
      const [lvPlayable, lvNone] = [bundle(all, undefined, { parent: laneParent }), bundle(all, undefined, { parent: laneParent })];
      for (const b of [lvDeaf, lvForced, lvSwapped, lvPlayable]) await judge(b);
      const stuckFirst = cli(lvStuck.dir); // judged by the command line, under its pin: the --keys call below is the same engine's, and `verify/` stays
      writeFileSync(join(lvSwapped.dir, 'game.bin'), Buffer.concat([lvSwapped.bytes, Buffer.from('x')])); // other bytes under a verdict that was the first file's
      const state = (b) => JSON.stringify(['verify.json', 'compat-row.json'].map((f) => (existsSync(join(b.dir, f)) ? readFileSync(join(b.dir, f), 'utf8') : null)).concat(existsSync(join(b.dir, 'verify/seen'))));
      const WHY = 'the first screen is the title’s own «not authorised» notice, and no key leaves it';
      // null: that flag is not on the command line at all.
      const lane = (b, over = {}) => cli('lane-verdict', b.dir, ...Object.entries({ verdict: 'locked', evidence: notice, reason: WHY, ...over }).filter(([, v]) => v !== null).flatMap(([k, v]) => [`--${k}`, v]));
      const refusedAs = (b, over, said) => {
        const before = state(b);
        const r = lane(b, over);
        return r.status === 2 && /^intake-verify: lane-verdict refused — /.test(r.stderr) && said.test(r.stderr) && r.stdout === '' && state(b) === before;
      };
      const byValue = ['playable', 'limited', 'not-yet', 'needs-play', 'network-wall', 'not-a-game', 'LOCKED', null].map((verdict) => refusedAs(lvDeaf, { verdict }, /--verdict takes locked alone/));
      const byEvidence = [
        [{ evidence: null }, /no such file/],
        [{ evidence: join(tmp, 'never-taken.png') }, /no such file/],
        [{ evidence: tmp }, /no such file/],
        [{ evidence: join(tmp, 'notice.txt') }, /a PNG/],
        [{ evidence: join(tmp, 'in-repo.png') }, /inside this repository/],
        [{ reason: null }, /--reason is one line/],
        [{ reason: '  ' }, /--reason is one line/],
        [{ reason: 'the notice\nand a second line' }, /--reason is one line/],
        [{ reason: 'x'.repeat(201) }, /--reason is one line/],
      ].map(([over, said]) => refusedAs(lvDeaf, over, said));
      const byVerdict = [refusedAs(lvPlayable, {}, /over needs-play alone — this bundle says playable/), refusedAs(lvNone, {}, /over needs-play alone — this bundle has no verdict/), refusedAs(lvSwapped, {}, /sha-mismatch/)];
      const vBefore = read(join(lvDeaf.dir, 'verify.json'));
      const written = lane(lvDeaf);
      const vSeen = read(join(lvDeaf.dir, 'verify.json'));
      const measuredOf = (v) => JSON.stringify({ ...v, verdict: null, reasons: null, seen: null });
      const again = refusedAs(lvDeaf, {}, /over needs-play alone — this bundle says locked/);
      const skipped = cli(lvDeaf.dir);
      const keptAfterSkip = JSON.stringify(read(join(lvDeaf.dir, 'verify.json'))) === JSON.stringify(vSeen);
      const writtenStuck = lane(lvStuck);
      const vSeenStuck = read(join(lvStuck.dir, 'verify.json'));
      const underKeys = cli(lvStuck.dir, '--keys', 'OK:2');
      const vKeys = read(join(lvStuck.dir, 'verify.json'));
      const laneForced = lane(lvForced);
      const forcedAgain = cli(lvForced.dir, '--force');
      const vForcedAgain = read(join(lvForced.dir, 'verify.json'));
      cases.push(
        ['lane-verdict takes `locked` and no other verdict — each of the other six, another spelling, none at all: rc 2, the bundle as it was', byValue.every(Boolean)],
        ['without the frame (none · no such file · a directory · not a PNG · a path into this repository) or the one line (none · blank · two lines · over 200) it is refused the same way', byEvidence.every(Boolean)],
        ['and over a verdict that is not needs-play — playable, none yet — or over other bytes than the verdict’s', byVerdict.every(Boolean)],
        ['over needs-play it writes locked [lock-seen], rc 0, and says a lane saw it — not a person, not a rule: what the runs had said, the frame, the line', written.status === 0 && vSeen.verdict === 'locked' && vSeen.reasons.join() === 'lock-seen' && vSeen.seen?.by === 'lane' && JSON.stringify(vSeen.seen.was) === JSON.stringify({ verdict: 'needs-play', reasons: ['input-none'] }) && vSeen.seen.why === WHY && !Number.isNaN(Date.parse(vSeen.seen.at)) && Object.keys(vSeen).at(-1) === 'seen'],
        ['the frame is kept inside the bundle, byte for byte, under its own hash', /^verify\/seen\/[0-9a-f]{16}\.png$/.test(vSeen.seen?.evidence ?? '') && readFileSync(join(lvDeaf.dir, vSeen.seen.evidence)).equals(readFileSync(notice)) && vSeen.seen.evidence_sha256 === sha256(readFileSync(notice))],
        ['every measured field stays what the runs gave — `lock` too', measuredOf(vSeen) === measuredOf(vBefore) && vSeen.lock === 'none' && vSeen.generatedAt === vBefore.generatedAt && !('seen' in vBefore)],
        ['what it prints names the file by 12 hex and does not repeat the lane’s line', new RegExp(`^intake-verify: ${lvDeaf.sha.slice(0, 12)} locked \\[lock-seen\\] — a lane's reading, over needs-play \\[input-none\\]\n$`).test(written.stdout) && !written.stdout.includes('authorised') && !/[0-9a-f]{13,}/.test(written.stdout)],
        ['a second one over it is refused: the verdict is locked now', again],
        ['the file the queue’s status step reads is a verdict of the seven, for the bundle’s own sha256, with the pin of the runs — and a later call without --force leaves it alone', VERDICTS.includes(vSeen.verdict) && REASONS[vSeen.verdict].includes(vSeen.reasons[0]) && vSeen.sha256 === basename(lvDeaf.dir) && vSeen.wiePin === opts.pin && skipped.status === 0 && /1 bundles · 1 already judged · 0 to judge/.test(skipped.stdout) && keptAfterSkip],
        ['over play-not-reached too; --keys then judges the play and long runs again, and the lane’s verdict and frame go', stuckFirst.status === 0 && writtenStuck.status === 0 && vSeenStuck.verdict === 'locked' && vSeenStuck.seen?.was.reasons.join() === 'play-not-reached' && existsSync(join(lvStuck.dir, 'verify/A.json')) && underKeys.status === 0 && calls(lvStuck).join() === 'A,B,P,P2,P,P2' && vKeys.verdict === 'needs-play' && vKeys.play.by === 'recipe' && !('seen' in vKeys) && !existsSync(join(lvStuck.dir, 'verify/seen'))],
        ['no rule of this tool gives lock-seen: --force judges the same bundle from the top, and it is needs-play [input-none] again', laneForced.status === 0 && forcedAgain.status === 0 && vForcedAgain.verdict === 'needs-play' && vForcedAgain.reasons.join() === 'input-none' && vForcedAgain.lock === 'none' && !('seen' in vForcedAgain) && !existsSync(join(lvForced.dir, 'verify/seen')) && calls(lvForced).join() === 'A,B,A,B,A,B,A,B'],
      );
    }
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
    if (['--force', '--no-lease', '--phase', '--emulated-clock'].includes(a)) o[a.slice(2).replace(/-(.)/g, (_, c) => c.toUpperCase())] = true;
    else if (a.startsWith('--')) o[a.slice(2).replace(/-(.)/g, (_, c) => c.toUpperCase())] = rest[++i];
    else o.dirs.push(a);
  }
  for (const k of ['playSecs', 'long', 'budget', 'max', 'maxCalls']) if (o[k] !== undefined) o[k] = Number(o[k]);
  Object.assign(o, { bin: resolve(o.bin), identifyBin: resolve(o.identifyBin), jobs: jobsFor(o.jobs, cpus().length), ...(o.keysDir ? { keysDir: resolve(o.keysDir) } : {}) });
  const usage = () => {
    console.error('usage: intake-verify.mjs <bundle dir>... | --batch <parent dir> [--max N] [--force] [--keys …] | make-bundle <file> <parent dir> | lane-verdict <bundle dir> --verdict locked --evidence <png> --reason "…" | selftest  (see the header)');
    process.exit(2);
  };
  try {
    if (!clockArgs(o)) throw new Unmeasured(CLOCK_VALUE_ALONE);
    if (o.dirs[0] === 'selftest') process.exit(await selftest(o));
    else if (o.dirs[0] === 'make-bundle' && o.dirs.length === 3) makeBundle(o.dirs[1], resolve(o.dirs[2]), o);
    else if (o.dirs[0] === 'lane-verdict' && o.dirs.length === 2) laneVerdict(resolve(o.dirs[1]), o);
    else if (o.phase) process.exit(await phase(o.dirs.map((p) => resolve(p)), o));
    else if ((o.batch && !o.dirs.length) || (!o.batch && o.dirs.length && o.dirs.every((p) => existsSync(p)))) {
      if (!(o.max === undefined || (Number.isInteger(o.max) && o.max > 0))) usage();
      process.exit(drive(o));
    } else usage();
  } catch (e) {
    if (!(e instanceof Unmeasured || e instanceof Refused)) throw e;
    console.error(`intake-verify: ${e instanceof Refused ? 'lane-verdict refused' : 'UNMEASURED'} — ${e.message}`);
    process.exit(2);
  }
}
