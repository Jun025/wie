#!/usr/bin/env node
// Playability census: every unique title in a local game corpus × six axes
// (boot · render · input · longplay · sound · speed), and the `compat.json` the
// featurephone shell's support-status page is built from.
//
// ── Local only, and it commits nothing about a game ─────────────────────────
// The corpus is git-ignored game bytes (Constraint 9), so this runs on this Mac and
// never in CI, like `game-lab-recensus.sh`. Every path comes from the command line and
// every output lands where `--out` points (keep it OUTSIDE the repo): titles are read
// from file names at run time and written only there. The one output meant to be
// committed is `clusters.md`, which names titles by sha256 prefix only.
//
// ── Usage ────────────────────────────────────────────────────────────────────
//   node scripts/playability-census.mjs run --bin <wie_validate> --out <dir> [--jobs <= ncpu, default min(3, ncpu/2)]
//        [--secs 30] [--long 600] [--only probe|long|speed] <corpus dir>...
//        [--probe-clock emulated]   probes A·B on wie_validate's emulated clock (the weekly watch's pair: the same
//        frames whatever the host load). Such a probe has no wall budget but the kill timer (killAfter: 600 s for 30),
//        and one cut there leaves no record — unmeasured, never `boot: fail`. No speed reading comes off that clock.
//        [--beside <wie_validate> --beside-out <dir>]   every probe and long run of this call is made by that binary
//        too, at the same moment as --bin's, into its own out dir (`report --out` reads it like any other). Two
//        processes a job, so half the jobs.
//   node scripts/playability-census.mjs run … --only progress [--progress 1800] [--titles <file>] [--as P|P2] [--policy v1]
//        titles are run longest first and, among equals, in the order of --titles (the weekly watch lists its rows by turn)
//        [--gate probes]   a title needs only boot and render `ok`, not a clean long run as well — the weekly watch, whose
//        round makes a long run on a few rows only
//        [--kill-after <secs>]   no keyed run of this call outlives that much wall time (see killAfter())
//   node scripts/playability-census.mjs run … --only long --titles <file>   the long run, recipe-prefixed
//        (`<sha12> [secs] [recipe keys file | -] [emulated]`; keep the recipes in game_lab/ — they spell a title's menus.
//        `emulated` runs that title on wie_validate's emulated clock — the weekly watch writes it for the titles of
//        docs/keys/clock.tsv, the census itself never does.
//        game_lab/recipes-long/<sha12>.keys is the key order a row's shipped longplay `ok` was measured with:
//        the default loop below walks those titles into their own quit item, so without it they read `short`)
//   node scripts/playability-census.mjs run … --budget <secs>   stop handing out titles after <secs> (wait for
//        the census lock included); exit 3 = more remain. One lease per call — `scripts/census-drive.sh` loops it.
//        CENSUS_DEADLINE=<epoch s> (that driver's): no title is handed out past it either — exit 3. The driver reads
//        it before it waits for its lease and this call then waits for the census lock; both waits can outlast it.
//   node scripts/playability-census.mjs report --out <dir> --pin <wie sha>
//        [--compat <compat.json>] [--changes <changes.json>] [--prs <gh-merged.json>]
//        [--speed <browser runs.jsonl>]
//   node scripts/playability-census.mjs selftest     each speed/starvation rule against its counter-case
//
// `run` is resumable: a (title, phase) whose JSON is already in --out is skipped, so
// re-running after a pin bump means deleting --out (or pointing at a new one). `report`
// re-reads --out and writes census.tsv (private) + clusters.md (sha only) + compat.json.
// `--prs` is `gh pr list -R Jun025/wie --state merged -L 1000 --json number,title,mergedAt,mergeCommit`;
// a PR whose title names a title's display name becomes a `changes[]` row for it.
// `--changes` (sha256 -> [{date,enginePin,summary_ko}]) is merged on top, for rows a
// PR title does not name.
//
// ── What each axis measures, and its ceiling ─────────────────────────────────
// probe A = `--inject` 27 keys on a fixed budget (--secs) with `--pacing 8`;
// probe B = the same budget with 0 keys and a shot every second (the unkeyed baseline).
//   boot    fail when neither probe painted and A failed; else ok.
//   render  ok = some frame had >=2 colours; uniform = painted but never did; none = 0 paints.
//   input   ok when A shows a frame B never did (PNG bytes are a pure function of pixels).
//           ponytail: an attract-mode title that animates on its own reads as "ok" —
//           a per-shot diff against a time-aligned baseline is the upgrade if that bites.
//   longplay  titles with boot/render/input ok get --long seconds of a looping key script
//           with a shot every 20 s: error = FAIL line; short = the run ended before --long seconds
//           without one (the guest quit — see longplayVerdict); n/a also when the census killed the run at
//           its own limit (it left no line to read). Never `stall` (see judge()); the longest run
//           of identical shots goes to census.tsv as `still`. A title whose 30 s probe already
//           failed after painting is `error` without the long run.
//   sound   ok = a Play with events reached the sink in ANY run (probes, long, speed); silent = none did. This is the
//           engine side only: a command the browser host drops is #348's axis, not this one.
//   speed   1 - (sleep lateness + timer lateness + GC) / window, the #347 ratio, headless: `ok` at
//           >= 0.9, else `n/a` — never `slow` (see judge()). load1 is recorded beside it.
//           `--speed` overrides that with browser runs (the #347 harness, one JSON line per run:
//           `game` "<sha12>.zip", `loopHz`, `win`, `pacing`): two runs within 10% of each other
//           give `ok` (>= 0.9) or `slow`; runs that disagree leave the headless verdict standing.
//   progress  «does it keep moving forward», not «did it survive»: the progress policy for
//           --progress seconds, `stuck` when no never-seen frame came in the last third (pair-confirmed
//           by `--as P2`). Outside `status`. See progress() below.
import { spawn } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readdirSync, readFileSync, realpathSync, rmSync, statSync, writeFileSync } from 'node:fs';
import { cpus, loadavg } from 'node:os';
import { inflateRawSync, inflateSync } from 'node:zlib';
import { basename, join, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const EXCLUDED = ['_dup', '_nongame', 'vendor_sdk'];
const PROBE_KEYS_AT = 8; // pacing window opens after boot
// Never CLR / soft keys: those quit many titles, and a clean exit ends the run early.
// A title that ends its FIRST run on purpose (a «다시 실행해 주세요» notice after writing a marker
// database) is relaunched once, database kept — what a player does. Without it such a title reads
// as boot/render fail on every census (7da00ecd4804, 2026-09-29).
const RELAUNCH = ['--relaunch', '1'];
// A title that writes its first save and then asks to be quit and started again, but never quits
// by itself, is booted again at that many seconds — the player's restart (`--restart-at`, database
// kept). Only the probes and the long run: the progress policy has its own restart. Read from the
// image, not guessed: 287af341dac8's save loader opens `save0.data`, and when it is missing creates
// it and sets the screen state whose case draws «완전히 종료후 다시 실행해 주세요»; no key leaves it.
const RESTART_FIRST = { '287af341dac8': 4 };
const firstRestart = (t) => (RESTART_FIRST[t.sha.slice(0, 12)] ? ['--restart-at', String(RESTART_FIRST[t.sha.slice(0, 12)])] : []);
// Every run here is bounded by --timeout. wie_validate's 50M-tick default is an infinite-loop backstop
// sized for a boot, and a fast title burns it before the key schedule is done: on 12 of 17 input `none`
// titles the 30 s probe A stopped at `max-ticks` after 2–17 of 27 keys, and 7 of them read `ok` once it
// was lifted (docs/report/0453). So no run here keeps the backstop.
export const NO_TICK_CAP = ['--max-ticks', '100000000000'];
export const LONG_KEYS = 'OK:1 UP:0.5 UP:0.5 OK:1 DOWN:0.5 RIGHT:0.5 NUM5:1 LEFT:0.5 NUM5:1 OK:1 NUM2:0.5 NUM8:0.5 NUM4:0.5 NUM6:0.5 OK:1';
// The progress policy (~30 s a cycle): confirm through notices and menus (OK/5, one left soft key,
// one NUM1 for «1. 예» notices), then play — directions tapped and held, fire repeatedly. Never CLR
// or the right soft key (back/quit on most titles); a title the left soft key quits is relaunched.
export const PROGRESS_KEYS = 'OK:1 NUM5:1 OK:1 NUM1:1 OK:1 LSOFT:1.5 OK:1 NUM5:1 UP:0.5 DOWN:0.5 DOWN:0.5 OK:1 RIGHT:0.5:1.5 LEFT:0.5:1.5 NUM6:0.5:1 NUM4:0.5:1 NUM2:0.5 NUM8:0.5 NUM5:0.4 NUM5:0.4 NUM5:0.4 UP:0.5:1 NUM5:0.4 DOWN:0.5:1 NUM5:0.4 OK:1';
const PROGRESS_SHOT = 10; // seconds between timed shots
// Policy v2 (2026-10-02): the v1 cycle as-is, plus — only once the screen has stopped bringing
// anything new for PROGRESS_STALL s — one escape, rotating through these. They are the keys v1 never
// presses (back, the right soft key) and «the next menu item» that its OK-spam cannot reach. v1's ⒜
// cluster (35 of 82 stuck) was mostly «no way back» out of help, info and empty-save screens.
// A key that quits the title is answered by a relaunch, database kept.
export const PROGRESS_STALL = 60;
export const PROGRESS_ESCAPES = ['CLR:2', 'RSOFT:2', 'DOWN:0.5 OK:2', 'CLR:1 CLR:2', 'DOWN:0.5 DOWN:0.5 OK:2', 'UP:0.5 OK:2', 'NUM0:1 HASH:1 STAR:2'];
// After the progress window the guest is booted again, database kept (`--restart-at`), and the
// policy runs RESUME s more: «does a save made in play come back?» (`db.resumed_reads`). The
// progress curve is judged on the window before the restart only, so v1 and v2 compare.
const PROGRESS_RESUME = 120;

// Imported, this file runs no command: `scripts/report-repro.mjs` takes the probes and the lock and
// network-wall rules below as they are (the `export`s), and nothing here then reads the command
// line, takes the host lock or writes a file.
const MAIN = !!process.argv[1] && import.meta.url === pathToFileURL(realpathSync(process.argv[1])).href;
const [cmd, ...rest] = MAIN ? process.argv.slice(2) : [];
// Default half the cores but at most 3, never more than all of them: each job is a CPU-bound
// wie_validate, so past ncpu the extra ones only add context switches (2026-09-29: --jobs 32 on 10
// cores -> load1 450, sys 80%+, idle 0%) and starve the wall-clock probes into UNMEASURED. The 3 is
// the host's short build-slot count on 10 cores: a census shares the Mac with every other lane's builds
// (2026-10-02: 20 emulator processes at load1 240 — CLAUDE.md «측정 스윕»). Each `--budget` call takes one
// `build-slot run --long` lease (scripts/census-drive.sh) and these jobs run inside it — no slots of their own.
export function jobsFor(requested, ncpu) {
  if (requested === undefined) return Math.max(1, Math.min(3, Math.floor(ncpu / 2)));
  const n = Math.max(1, Math.floor(Number(requested)) || 1);
  return Math.min(n, ncpu);
}
// One `run` per host. The --jobs cap only bounds one run; 2026-09-29 two runs from two scratch
// copies (10 + 10 jobs on 10 cores) put load1 back at 528-592. So the lock is a FIXED path, not
// one derived from the script's location, and a second run WAITS rather than refusing — a ticket
// must not fail quietly because another lane got there first. mkdir is the atomic test-and-set.
export const LOCK = process.env.WIE_CENSUS_LOCK || '/tmp/wie-playability-census.lock';
const alive = (pid) => {
  try {
    process.kill(pid, 0);
    return true;
  } catch (e) {
    return e.code === 'EPERM';
  }
};
// ponytail: a dead holder whose pid was reused reads as alive (waits until that pid exits), and two
// waiters reclaiming the same stale lock at once can both proceed; pid+start-time is the upgrade.
export async function hostLock(dir, pollMs = 2000) {
  for (let told = false; ; ) {
    try {
      mkdirSync(dir);
      writeFileSync(join(dir, 'pid'), String(process.pid));
      process.on('exit', () => {
        try {
          if (readFileSync(join(dir, 'pid'), 'utf8') === String(process.pid)) rmSync(dir, { recursive: true, force: true });
        } catch {}
      });
      return;
    } catch (e) {
      if (e.code !== 'EEXIST') throw e;
    }
    let pid = NaN;
    try {
      pid = Number(readFileSync(join(dir, 'pid'), 'utf8'));
    } catch {}
    let age = 0;
    try {
      age = Date.now() - statSync(dir).mtimeMs;
    } catch {}
    // No pid file yet is a holder between mkdir and write — unless it has been like that for 10 s.
    if (pid ? !alive(pid) : age > 10000) {
      console.error(`census lock ${dir}: holder ${pid || '?'} is gone — reclaiming`);
      rmSync(dir, { recursive: true, force: true });
      continue;
    }
    if (!told) console.error(`census lock ${dir}: another run (pid ${pid || '?'}) holds this host — waiting`);
    told = true;
    await new Promise((r) => setTimeout(r, pollMs));
  }
}
const opt = { secs: 30, long: 600, dirs: [] };
for (let i = 0; i < rest.length; i++) {
  const a = rest[i];
  if (a.startsWith('--')) opt[a.slice(2)] = rest[++i];
  else opt.dirs.push(a);
}
{
  const ncpu = cpus().length;
  const want = opt.jobs;
  // A progress run holds a core for 10–30 minutes, not 30 s: default to a quarter of the cores so a
  // bare `--only progress` leaves room for the other lanes (2026-09-30: 8–10 jobs starved a sibling
  // lane's host-load gate for an hour).
  opt.jobs = want === undefined && opt.only === 'progress' ? Math.max(1, Math.floor(ncpu / 4)) : jobsFor(want, ncpu);
  if (want !== undefined && Number(want) > ncpu) console.error(`--jobs ${want} > ${ncpu} cores — capped to ${opt.jobs}`);
  if (opt.beside) opt.jobs = Math.max(1, Math.floor(opt.jobs / 2)); // each job runs both binaries at once
}
opt.secs = Number(opt.secs);
opt.long = Number(opt.long);
opt.progress = Number(opt.progress ?? 1800);
if (MAIN && cmd !== 'selftest' && (!opt.out || !['run', 'report'].includes(cmd))) {
  console.error('usage: playability-census.mjs run|report --out <dir> … | selftest  (see the header)');
  process.exit(2);
}
const out = cmd === 'selftest' || !MAIN ? null : resolve(opt.out);
if (out) mkdirSync(out, { recursive: true });
const sha256 = (buf) => createHash('sha256').update(buf).digest('hex');

// ── population: one entry per sha256, first path wins ──────────────────────
export function population(dirs) {
  const seen = new Map();
  const excluded = {};
  let files = 0;
  const walk = (d) => {
    for (const e of readdirSync(d, { withFileTypes: true })) {
      const p = join(d, e.name);
      if (e.isDirectory()) {
        if (EXCLUDED.includes(e.name)) excluded[e.name] = (excluded[e.name] ?? 0) + 1;
        else walk(p);
      } else if (/\.(zip|jar)$/i.test(e.name)) {
        files++;
        const h = sha256(readFileSync(p));
        if (!seen.has(h)) seen.set(h, p);
      }
    }
  };
  for (const d of dirs) walk(resolve(d));
  return { titles: [...seen].map(([sha, path]) => ({ sha, path })).sort((a, b) => a.sha.localeCompare(b.sha)), files, excluded };
}

// `spawned` is handed the child, for a caller that has to take it down itself when it is ended early.
export function validate(args, killAfterSecs, stderrPath, bin = opt.bin, spawned) {
  return new Promise((done) => {
    // WIE_AOT=off: compat.json is a claim about the engine the product ships, and that is the interpreter
    // (wie_featurephone: `aot: None`). wie_validate's own default is native AOT (docs/report/0613).
    const child = spawn(bin, args, { env: { ...process.env, RUST_LOG: 'warn', RUST_MIN_STACK: '4194304', WIE_AOT: 'off' } });
    spawned?.(child);
    let stdout = '';
    const tail = [];
    let warns = 0;
    let nets = 0;
    let deaths = 0;
    let partial = '';
    child.stdout.on('data', (b) => (stdout += b));
    child.stderr.on('data', (b) => {
      const lines = (partial + b).split('\n');
      partial = lines.pop();
      for (const l of lines) {
        if (/\bWARN\b|panicked/.test(l)) warns++;
        nets += (l.match(NET_CONNECT) ?? []).length; // the whole stream: the tail below keeps 200 lines
        if (UNCAUGHT.test(l)) deaths++;
        tail.push(l);
        if (tail.length > 200) tail.shift();
      }
    });
    let ours = false;
    const timer = setTimeout(() => {
      ours = true;
      child.kill('SIGKILL');
    }, killAfterSecs * 1000);
    child.on('close', (code, signal) => {
      clearTimeout(timer);
      writeFileSync(stderrPath, tail.join('\n'));
      const line = stdout.trim().split('\n').pop() ?? '';
      let r;
      try {
        r = JSON.parse(line);
      } catch {
        // A signal here is the process dying (SIGABRT = an abort inside the engine), or our own
        // SIGKILL at killAfterSecs; the reason says which. A SIGKILL that is not ours is the system's
        // (memory pressure): the title's doing, so it carries no «census kill» and reads as any other death.
        r = { result: 'FAIL', reason: signal ? `died on ${signal}${ours ? ` (census kill at ${killAfterSecs}s)` : ''}` : `no result line (rc=${code})`, paints: 0 };
      }
      r.rc = code;
      r.stderr_warns = warns;
      r.net_connects = nets;
      r.uncaught_threads = deaths;
      r.load1 = loadavg()[0];
      done(r);
    });
  });
}

export const shotHashes = (dir) =>
  existsSync(dir)
    ? readdirSync(dir)
        .filter((f) => f.endsWith('.png'))
        .sort()
        .map((f) => sha256(readFileSync(join(dir, f))))
    : [];

// `d` and `bin` are for a caller that is not a census run: the same two runs, somewhere else.
export async function probe(t, d = join(out, t.sha), bin = opt.bin) {
  mkdirSync(d, { recursive: true });
  for (const [name, extra] of [
    ['A', ['--pacing', String(PROBE_KEYS_AT)]],
    ['B', ['--inject-keys', '0', '--shot-every', '1']],
  ]) {
    const f = join(d, `${name}.json`);
    if (existsSync(f)) continue;
    mkdirSync(join(d, name), { recursive: true });
    const clock = opt['probe-clock'] === 'emulated' ? ['--emulated-clock'] : [];
    const args = ['--inject', '--keep-timeout', '--timeout', String(opt.secs), ...NO_TICK_CAP, '--shotdir', join(d, name), ...RELAUNCH, ...firstRestart(t), ...extra, ...clock, t.path];
    const r = await validate(args, clock.length ? killAfter(opt.secs, clock) : opt.secs + 120, join(d, `${name}.stderr`), bin);
    // A probe the host starved is not a measurement: it is left unrecorded, so the next `run` retries
    // it, instead of reading as `boot: fail`. Measured 2026-09-28: next to two Interactive-priority
    // browsers, 296 of 429 probes ended at the deadline having ticked < 100 times with 0 paints; the
    // previous run's real boot failures that ended at the deadline had all ticked >= 100.
    // On the emulated clock no host can starve a run — few ticks there are the title's own — but the census can cut it
    // (the kill timer): that is the host's doing too, and is left unrecorded the same way.
    if (clock.length ? censusKilled(r) : starvedProbe(r)) {
      starved++;
      return;
    }
    r.shots = shotHashes(join(d, name));
    writeFileSync(f, JSON.stringify(r));
  }
}
let starved = 0;
const starvedProbe = (r) => r.stop === 'deadline' && !r.paints && (r.ticks ?? 0) < 100;
// The wider reading, for a caller that asks it of a verdict that went DOWN (regression-diff.mjs) — never a reason to
// leave a probe unrecorded. A tick ends when its budget does (TICK_BUDGET_MS, wie-backend/src/executor.rs) or, sooner,
// when every task sleeps past it — so a run whose every tick used its budget gets ms / TICK_BUDGET_MS of them and one
// that idles spins through millions. A probe that ran to the deadline on under half of that, with next to no paints
// to have spent the time on, had its ticks take over twice their budget: the host was not giving it its 30 s, and what
// it read is where the title got to on that host. At the ceiling with nothing drawn it is a title that is really stuck.
// Measured 2026-12-27 at load1 35–377 on 10 cores (docs/report/0757): of 850 probes 69 stayed under the ceiling
// (328–1817 ticks; the other 781 start at 2272). The 61 of them that painted >= 50 times read as the shipped page
// does; none painted 20–49 times; 8 painted < 20: 3 of the two rows whose input went DOWN (857 · 618 · 752 ticks — the
// same titles idled through 1.6–4.9M in the runs that got their time), 1 above the half line (1346), and 4 of three
// rows whose no-key probe shows one still picture and whose input read `ok`. Those three are why no tick count can
// leave a probe unrecorded: a healthy row runs on as few. Only a DOWN is in doubt.
//   ponytail: no quiet-host reference in that round — a title whose single steps outlast the budget would read the
//   same on any host. A wall-clock-free probe (`--emulated-clock`) is the upgrade (0757 §4).
export const TICK_BUDGET_MS = 14;
// A run on the emulated clock (its result line carries `emulated_ms`) is never one: its ticks are the same on any host.
export const starvedTicks = (r) => r?.stop === 'deadline' && r.emulated_ms == null && (r.ticks ?? 0) < (r.ms ?? 30000) / TICK_BUDGET_MS / 2 && (r.paints ?? 0) < 20;

// Speed is wall-clock, so a starved host reads as a slow game. `--only speed` re-measures the
// titles that read below 0.9, alone (--jobs 1-2 is the point), into S.json; the judge takes the
// better of the two readings, since each is a lower bound.
async function speed(t) {
  const d = join(out, t.sha);
  const f = join(d, 'S.json');
  if (existsSync(f)) return;
  const args = ['--inject', '--keep-timeout', '--timeout', String(opt.secs), ...NO_TICK_CAP, '--pacing', String(PROBE_KEYS_AT), t.path];
  writeFileSync(f, JSON.stringify(await validate(args, opt.secs + 120, join(d, 'S.stderr'))));
}

const longKeys = (recipe, reps) => [recipe, ...Array(reps).fill(LONG_KEYS)].join('\n');
// `spec.args`: more wie_validate flags for a keyed run, from a caller that is not a census run — kept
// in the run's record as `args`, so the record says what it was run with. Under
// `--emulated-clock` the kill timer is the run's only wall budget — one of its seconds has cost 3.7 on a starved host.
// `--kill-after <secs>` (keyed runs of this call) lowers that budget for a caller with a wall budget of its own: a run cut
// there is the census's kill — unmeasured, never an `error`.
export const killAfter = (secs, args = [], cap = opt['kill-after']) => Math.min(args.includes('--emulated-clock') ? secs * 10 + 300 : secs + 300, Number(cap ?? Infinity));
// `d`, `bin`, `secs` and `stem` are for a caller that is not a census run, as on probe() and progress(): a census run
// makes `L` alone. Such a caller's `spec.args` may carry its own `--relaunch` — wie_validate takes the flag once.
export async function longplay(t, spec = {}, d = join(out, t.sha), bin = opt.bin, secs = opt.long, stem = 'L') {
  const f = join(d, `${stem}.json`);
  if (existsSync(f)) return;
  mkdirSync(join(d, stem), { recursive: true });
  const keys = join(d, stem === 'L' ? 'long.keys' : `${stem}.keys`);
  const reps = Math.ceil(secs / 10);
  // A `--titles` recipe is a prefix here too: the loop alone never leaves some logos and menus, and
  // a title whose music starts in play then reads `silent` (15 such, docs/report/0388 §1).
  writeFileSync(keys, longKeys(spec.keys ? readFileSync(spec.keys, 'utf8') : '', reps));
  // The backstop ended this run's first pass at 3 of 10 minutes (NO_TICK_CAP).
  const args = ['--inject', '--keys', keys, '--keep-timeout', '--timeout', String(secs), ...NO_TICK_CAP, '--shotdir', join(d, stem), '--shot-every', '20', ...(spec.args?.includes('--relaunch') ? [] : RELAUNCH), ...firstRestart(t), ...(spec.args ?? []), t.path];
  const r = await validate(args, killAfter(secs, spec.args), join(d, `${stem}.stderr`), bin);
  // `--keys` also shoots once per key step; only the `tNNN.N` timer shots are evenly spaced.
  const timed = existsSync(join(d, stem))
    ? readdirSync(join(d, stem))
        .filter((n) => shotTime(n) !== null)
        .sort(byShotTime)
    : [];
  r.shots = timed.map((n) => sha256(readFileSync(join(d, stem, n))));
  r.recipe = spec.keys ? basename(spec.keys) : null;
  if (spec.args?.length) r.args = spec.args;
  writeFileSync(f, JSON.stringify(r));
}

// ── progress: does the title keep moving FORWARD, not merely stay alive ─────
// `--only progress` runs the progress policy (PROGRESS_KEYS, or a per-title recipe) for --progress
// seconds with a shot every PROGRESS_SHOT s, into `<as>.json` (`--as P`, `--as P2` for the pair
// re-measure). The measurement is the curve of NEW screens and `stall` = seconds from the last new
// screen to the end of the run. A screen is a 16×16 grid of mean luminance (fingerprint()), and a
// shot is new when it differs from EVERY screen seen so far in >= 8 cells by > 32 levels.
// Why not the PNG hash (the first version): measured on this run, a slot picker with a glowing
// cursor produced 27 distinct hashes in 30 min and a text-entry screen cycling letters 76, both read
// `ok` while going nowhere. On the same 6 titles 32/8 calls those two and the frozen menu stuck and
// keeps the two that play (new screens until 1300 s and 430 s of their runs) ok; 24/3 still let the
// slot picker through.
//   ponytail: a board game whose cursor walks the board without a move reads `ok` (a chess title,
//   measured) — screen novelty cannot tell a cursor from play. Per-title recipes are the answer.
// `--titles <file>` limits the run to listed titles, one per line: `<sha12> [secs] [recipe keys file | -] [emulated]`.
export function parseTitles(text) {
  const m = new Map();
  for (const l of text.split('\n')) {
    const [sha, secs, keys, clock] = l.split('#')[0].trim().split(/\s+/);
    if (sha) m.set(sha.slice(0, 12), { secs: secs ? Number(secs) : null, keys: keys && keys !== '-' ? resolve(keys) : null, ...(clock === 'emulated' ? { args: ['--emulated-clock'] } : {}) });
  }
  return m;
}
const titleList = () => (opt.titles ? parseTitles(readFileSync(resolve(opt.titles), 'utf8')) : null);
// `d`, `bin` and `stem` are for a caller that is not a census run, as on probe().
export async function progress(t, spec = {}, d = join(out, t.sha), bin = opt.bin, stem = opt.as ?? 'P') {
  const f = join(d, `${stem}.json`);
  if (existsSync(f)) return;
  const secs = spec.secs ?? opt.progress;
  const shots = join(d, stem);
  rmSync(shots, { recursive: true, force: true });
  mkdirSync(shots, { recursive: true });
  const keys = join(d, `${stem}.keys`);
  const v2 = opt.policy !== 'v1';
  const total = v2 ? secs + PROGRESS_RESUME : secs;
  // A recipe is a PREFIX (the path to where play starts — an ⒜ unlock), then the policy as usual.
  writeFileSync(keys, [spec.keys ? readFileSync(spec.keys, 'utf8') : '', ...Array(Math.ceil(total / 25)).fill(PROGRESS_KEYS)].join('\n'));
  const policy = v2 ? ['--stall-secs', String(PROGRESS_STALL), ...PROGRESS_ESCAPES.flatMap((e) => ['--stall-keys', e]), '--restart-at', String(secs), '--relaunch', '8'] : ['--relaunch', '3'];
  const args = ['--inject', '--keys', keys, '--keep-timeout', '--timeout', String(total), ...NO_TICK_CAP, '--shotdir', shots, '--shot-every', String(PROGRESS_SHOT), ...policy, ...(spec.args ?? []), t.path];
  const r = await validate(args, killAfter(total, spec.args), join(d, `${stem}.stderr`), bin);
  const all = readdirSync(shots).filter((n) => n.endsWith('.png'));
  const timed = all.filter((n) => shotTime(n) !== null).sort(byShotTime);
  // Keep the timed frames (the curve's evidence, and the stuck frame to look at); drop per-key ones.
  for (const n of all) if (!timed.includes(n)) rmSync(join(shots, n));
  r.shots = timed.map((n) => sha256(readFileSync(join(shots, n))));
  r.fp = timed.map((n) => fingerprint(readFileSync(join(shots, n))).map(Math.round));
  r.shot_names = timed;
  r.secs = secs;
  r.policy = v2 ? 'v2' : 'v1';
  r.recipe = spec.keys ? basename(spec.keys) : null;
  if (spec.args?.length) r.args = spec.args;
  writeFileSync(f, JSON.stringify(r));
}
// `--shot-every` frame time from its name (`<stem>__t1000.0.png` -> 1000), null for a per-key shot.
export const shotTime = (n) => {
  const m = /__t(\d+\.\d)\.png$/.exec(n);
  return m ? Number(m[1]) : null;
};
const byShotTime = (a, b) => shotTime(a) - shotTime(b);
// A run recorded before `fp` existed is fingerprinted from its kept frames.
function readProgress(d, stem) {
  const r = read(join(d, `${stem}.json`));
  if (r && !r.fp) r.fp = r.shot_names.map((n) => fingerprint(readFileSync(join(d, stem, n))).map(Math.round));
  return r;
}
// Seconds of a run that brought no never-seen frame. A run that ended early (the guest quit and
// used up its relaunches) counts the missing time as stalled, which is what a player would see.
// The time is read off the name, never the index: names sort as text, and `t1000.0` < `t990.0`.
// Until 2026-10-02 the frames were sorted that way, so every run past 1000 s (the 30-min reps of
// docs/report/0393) was judged on frames out of order. A run recorded then is re-ordered here.
export function progressCurve(r) {
  const seen = [];
  const uniq = [];
  let lastNew = 0;
  const at = r.fp.map((f, i) => [r.shot_names ? shotTime(r.shot_names[i]) : (i + 1) * PROGRESS_SHOT, f]).sort((a, b) => a[0] - b[0]);
  for (const [t, f] of at) {
    if (t > r.secs) continue; // the resume tail after `--restart-at` is not progress
    if (seen.every((s) => s.filter((v, k) => Math.abs(v - f[k]) > 32).length >= 8)) {
      seen.push(f);
      lastNew = t;
    }
    uniq.push(seen.length);
  }
  return { uniq, lastNew, stall: r.secs - lastNew, distinct: seen.length };
}
// 16×16 mean luminance of an 8-bit RGBA, non-interlaced PNG — what wie_validate's --shotdir writes
// (`png::ColorType::Rgba`, `BitDepth::Eight`). Anything else throws rather than guessing.
export function fingerprint(png, G = 16) {
  const w = png.readUInt32BE(16);
  const h = png.readUInt32BE(20);
  if (png[24] !== 8 || png[25] !== 6 || png[28] !== 0) throw new Error('fingerprint: not an 8-bit RGBA non-interlaced PNG');
  const idat = [];
  for (let p = 8; p < png.length; ) {
    const n = png.readUInt32BE(p);
    if (png.toString('latin1', p + 4, p + 8) === 'IDAT') idat.push(png.subarray(p + 8, p + 8 + n));
    p += 12 + n;
  }
  const raw = inflateSync(Buffer.concat(idat));
  const stride = w * 4;
  const px = Buffer.alloc(h * stride);
  for (let y = 0; y < h; y++) {
    const f = raw[y * (stride + 1)];
    const src = y * (stride + 1) + 1;
    const dst = y * stride;
    for (let x = 0; x < stride; x++) {
      const a = x >= 4 ? px[dst + x - 4] : 0;
      const b = y ? px[dst - stride + x] : 0;
      const c = x >= 4 && y ? px[dst - stride + x - 4] : 0;
      const pa = Math.abs(b - c);
      const pb = Math.abs(a - c);
      const pc = Math.abs(a + b - 2 * c);
      const pred = [0, a, b, (a + b) >> 1, pa <= pb && pa <= pc ? a : pb <= pc ? b : c][f];
      px[dst + x] = (raw[src + x] + pred) & 255;
    }
  }
  const sum = new Float64Array(G * G);
  const cnt = new Float64Array(G * G);
  for (let y = 0; y < h; y++)
    for (let x = 0; x < w; x++) {
      const i = y * stride + x * 4;
      const k = Math.floor((y * G) / h) * G + Math.floor((x * G) / w);
      sum[k] += 0.299 * px[i] + 0.587 * px[i + 1] + 0.114 * px[i + 2];
      cnt[k]++;
    }
  return Array.from(sum, (v, k) => v / cnt[k]);
}
// What happened to the guest's saves in a v2 run: `resume` = a record written in play was read back
// after the restart · `saved` = it wrote, nothing came back · `none` = no write at all. '' = not recorded.
const saveOf = (r) => (!r?.db ? '' : r.db.resumed_reads > 0 ? 'resume' : r.db.writes > 0 ? 'saved' : 'none');
// ok | stuck | error for one run. The stall line is a third of the run (10 min of 30), floored at 3 min.
export function progressRun(r) {
  if (!r || censusKilled(r)) return null; // killed at the census's own limit: no line to read, as on the long run
  if (r.result === 'FAIL') return 'error';
  const { stall } = progressCurve(r);
  return stall >= Math.max(180, r.secs / 3) ? 'stuck' : 'ok';
}
// A `stuck` stands only when the pair re-measure (P2) agrees: one slow run on a loaded host looks
// exactly like a stall. `stuck` without P2 is `n/a` — not measured, not guessed.
function progressAxis(P, P2) {
  const a = progressRun(P);
  if (!a) return 'n/a';
  if (a !== 'stuck') return a;
  // Only a pair that actually moved overrules the stall; a pair that crashed or is missing proves nothing.
  const b = progressRun(P2);
  return b === 'ok' ? 'ok' : b === 'stuck' ? 'stuck' : 'n/a';
}

// `--budget`: a run that would hold a `build-slot --long` lease for hours is cut into calls of about
// this long (2026-10-05~08: one lease per sweep held the long pool 5–7.5 h while 8 waited). Titles in
// flight finish, so a call lasts budget + its longest title. Done titles are skipped on the next call
// (`run` is resumable), so the cut changes when a title is measured, never what it measures.
//   ponytail: a probe that starves every time is re-tried on every call; the driver's call cap bounds it.
// CENSUS_DEADLINE is read here, each time a title is about to be handed out — not once at the start: this call may
// have waited for its build-slot lease and then for the host lock, and a caller's wall budget counts those waits.
const T0 = Date.now();
let more = false;
const pastDeadline = () => Date.now() >= (Number(process.env.CENSUS_DEADLINE) || Infinity) * 1000;
const moreRemain = () => {
  console.error(`${pastDeadline() ? 'CENSUS_DEADLINE passed' : `--budget ${opt.budget}s spent`} — more titles remain; run again (exit 3)`);
  process.exit(3);
};
async function pool(items, jobs, fn) {
  let i = 0;
  let n = 0;
  const over = () => (opt.budget !== undefined && Date.now() - T0 > Number(opt.budget) * 1000) || pastDeadline();
  await Promise.all(
    Array.from({ length: jobs }, async () => {
      while (i < items.length) {
        if (over()) {
          more = true;
          return;
        }
        const t = items[i++];
        await fn(t);
        if (++n % 10 === 0) console.error(`  ${n}/${items.length}  load1=${loadavg()[0].toFixed(0)}`);
      }
    }),
  );
}

const read = (p) => (existsSync(p) ? JSON.parse(readFileSync(p, 'utf8')) : null);

// #347's ratio for one browser run: 1 - engine-added ms per frame / actual frame period. The game
// thread waits on its own wake lateness, timer lateness and GC always, and on the paint only when it
// spins on yield. It is a ratio against a period the game ASKED for, so a run with no requested wait
// says nothing (a yield spin painting 246/s read 0.07; `sleep(0)` asks for nothing, so its "lateness"
// is the yield's cost — one painting 200/s read 0.75), and neither does lateness past the whole frame
// (a fixed-rate timer that has fallen behind read -6.2). Several waits or several blits per frame can
// only push the ratio DOWN (lateness summed over waits that may overlap; a frame counted twice), so
// outside one wait per frame a reading >= 0.9 still stands and one below it is dropped. Measured 2026-09-28.
function browserRatio(r) {
  const p = r.pacing;
  if (r.err || !p || !r.loopHz) return null;
  const frames = r.loopHz * r.win;
  const sleeps = p.sleep_ms_p95 > 0 ? p.sleeps : 0;
  const waits = sleeps + p.timers;
  if (!waits) return null;
  const spin = p.paints && p.yields > p.paints * 20;
  const added = ((sleeps ? p.sleep_late_sum : 0) + p.timer_late_sum + (spin ? p.redraw_sum : 0) + p.gc_ms) / frames;
  const ratio = 1 - added / (1000 / r.loopHz);
  const oneWaitPerFrame = waits >= frames / 2 && waits <= frames * 2;
  return ratio < 0 || (ratio < 0.9 && !oneWaitPerFrame) ? null : ratio;
}
const browserVerdict = (xs) => (xs.length >= 2 && Math.min(...xs) >= 0.9 * Math.max(...xs) ? [Math.min(...xs), Math.min(...xs) >= 0.9 ? 'ok' : 'slow'] : null);
const browser = new Map();
if (opt.speed)
  for (const l of readFileSync(resolve(opt.speed), 'utf8').split('\n')) {
    if (!l.startsWith('{')) continue;
    const r = JSON.parse(l);
    const x = r.game && browserRatio(r);
    if (x === null || x === undefined) continue;
    const k = r.game.slice(0, 12);
    browser.set(k, [...(browser.get(k) ?? []), x]);
  }

// A browser pair measured by hand, for a title the `--speed` harness lines no longer exist for (#347's pacing export is
// gone): paints in guest seconds 10–40 ÷ the title's nominal rate, two keyed runs beside an unkeyed control that reads
// 1.00 (`audio-probe.mjs --speed 1 --paint-window 10,40 --key-ms 700` · docs/report/0518 §1). Without it the row's `slow`
// lived only in compat.json, and a quiet headless probe (a lower bound that happened to reach 0.9) would import it as `ok`.
//   9acb5e0387eb  0.50 · 0.50 at 435375c0 (0518) → 0.765 · 0.772 at 2971a262 (docs/report/0687); control 750/750 both times.
const HAND_BROWSER = { '9acb5e0387eb': [0.765, 0.772] };
// The contract's «눈 확인 되풀이» (docs/contracts/featurephone-public-data.md §1, progress): the policy run reads `ok`, and a
// person who looked at its t380–t600 frames saw one state repeating. One direction only (`ok` → `stuck`), one sha at a
// time, the frames named in that round's record. Until now such a row was kept `stuck` by not importing it.
//   93d5b6b8ceb5 · 94a34abdea21  P and P2 stall 90 s: the «new» screen at t510 is the bare title between two «연결에
//   실패했습니다» boxes; the other 22 of 23 last-third frames are that box, all four runs (docs/report/0687 §3).
const EYE_STUCK = new Set(['93d5b6b8ceb5', '94a34abdea21']);

function judge(sha, o = out) {
  const d = join(o, sha);
  const runs = { A: read(join(d, 'A.json')), B: read(join(d, 'B.json')), L: read(join(d, 'L.json')), S: read(join(d, 'S.json')), P: readProgress(d, 'P'), P2: readProgress(d, 'P2') };
  return runs.A && runs.B ? judgeRuns(runs, d, sha) : null;
}
// The axis rules alone, for a caller that keeps the runs somewhere else (`scripts/intake-verify.mjs`):
// `d` is where `L.stderr` lies, and a run that was not made is null.
export function judgeRuns({ A, B, L = null, S = null, P = null, P2 = null }, d, sha) {
  const painted = (A.paints ?? 0) + (B.paints ?? 0) > 0;
  const content = A.content || B.content;
  const ax = {};
  ax.boot = !painted && A.result === 'FAIL' ? 'fail' : 'ok';
  ax.render = content ? 'ok' : painted ? 'uniform' : 'none';
  const ok2 = ax.boot === 'ok' && ax.render === 'ok';
  const baseline = new Set(B.shots);
  const novel = A.shots.filter((h) => !baseline.has(h)).length;
  const inputPanic = /panic on input/.test(A.reason ?? '');
  ax.input = !ok2 ? 'n/a' : novel > 0 && !inputPanic ? 'ok' : 'none';
  const probeErr = painted && A.result === 'FAIL' && /panic|error|killed|SVC stub/i.test(A.reason ?? '');
  ax.longplay = longplayVerdict(probeErr, L, join(d, 'L.stderr'));
  ax.sound = soundVerdict(ax.boot, [A, B, L, S]);
  // Lateness is wall-clock, so host load only ever ADDS to it: a ratio measured on a busy host is a
  // lower bound. >= 0.9 there is a real `ok`; below it says nothing (measured 2026-09-27 at load1
  // ~300: one title read 0.22 and 0.85 on two runs, another 0.49 headless and 0.927 in a quiet
  // browser). So headless never says `slow` — it says `n/a`, and the ratio stays in census.tsv.
  const lateRatio = (p) => (p && p.sleeps + p.timers > 0 ? 1 - (p.sleep_late_sum + p.timer_late_sum + p.gc_ms) / windowMs : null);
  const windowMs = (opt.secs - PROBE_KEYS_AT) * 1000;
  const ratios = [A, S].map((r) => lateRatio(r?.pacing)).filter((r) => r !== null);
  let ratio = ratios.length ? Math.max(...ratios) : null;
  ax.speed = ok2 && ratio !== null && ratio >= 0.9 ? 'ok' : 'n/a';
  // A browser pair decides only when it agrees with itself: the host moves one run, not two alike.
  const br = browser.get(sha.slice(0, 12)) ?? HAND_BROWSER[sha.slice(0, 12)] ?? [];
  const bv = ok2 ? browserVerdict(br) : null;
  if (bv) [ratio, ax.speed] = bv;
  // Not part of `status` (see status()): whether a stuck title should read `limited` is the
  // operator's wording to decide, so the axis is shipped beside the six, not folded into them.
  ax.progress = progressAxis(P, P2);
  if (ax.progress === 'ok' && EYE_STUCK.has(sha.slice(0, 12))) ax.progress = 'stuck';
  return { A, B, L, S, P, P2, ax, ratio, br, novel, baselineDistinct: baseline.size };
}

// Sound is judged over EVERY run of the title, not the 30 s probes alone: many titles start their
// music only past the title screen, which the 27-key probe often never leaves. Measured 2026-09-30 on
// the 3c34efee census: 10 of 75 `silent` titles played sound in the 600 s long run (up to 508 plays).
const soundVerdict = (boot, runs) => {
  const au = runs.map((r) => r?.audio).filter(Boolean);
  if (boot !== 'ok' || !au.length) return 'n/a';
  return au.some((a) => a.plays - (a.empty_plays ?? 0) > 0) ? 'ok' : 'silent';
};

export function maxRun(hs) {
  let best = 0;
  let run = 0;
  for (let i = 0; i < hs.length; i++) {
    run = i > 0 && hs[i] === hs[i - 1] ? run + 1 : 1;
    best = Math.max(best, run);
  }
  return best;
}

export const status = (ax) =>
  ax.boot === 'ok' && ax.render === 'ok' && ax.input === 'ok' && ax.longplay === 'ok' ? 'playable' : ax.boot === 'ok' && ax.render === 'ok' ? 'limited' : 'not-yet';

const ISSUE_KO = {
  'boot:fail': '아직 실행되지 않아요(시작하는 도중에 멈춰요).',
  'render:uniform': '화면이 한 가지 색으로만 보여요.',
  'render:none': '게임 화면이 아직 나오지 않아요.',
  'input:none': '키를 눌러도 화면이 바뀌지 않을 수 있어요.',
  'longplay:error': '플레이 도중에 게임이 멈추거나 꺼질 수 있어요.',
  'longplay:short': '오래 플레이해 보는 검사가 중간에 게임 종료로 끝나서, 오래 해도 잘 되는지는 아직 확인하지 못했어요.',
  'longplay:stall': '오래 플레이하면 화면이 멈춘 채로 있을 수 있어요.',
  'sound:silent': '소리가 나지 않을 수 있어요.',
  'speed:slow': '원래보다 조금 느리게 움직일 수 있어요.',
};

// Numbers, addresses and hex are what differ between two titles hitting the same wall.
// First line + the first platform frame; a panic gets its source location from stderr.
// ★Only platform paths survive: an app's own class names can spell its title.
const PLATFORM = /^(java|javax|org\/kwis|com\/skt|com\/ktf|com\/lgt|com\/xce|net\/wie|mmpp|wipi)\//;
export function wallOf(reason, stderrPath) {
  const lines = (reason ?? '').split('\n').map((l) => l.trim());
  // A register dump (`R0: 0x…`) follows the message on ARM errors; it differs per title.
  const head = lines.filter((l) => !l.startsWith('at ')).join(' ').replace(/\s+R\d+:.*$/, '');
  const frame = lines.filter((l) => l.startsWith('at ')).map((l) => l.slice(3)).find((l) => PLATFORM.test(l));
  let w = head.replace(/\b(?!(?:java|javax|org|com|net)\b)[\w$]+(\.[\w$<>]+\()/g, '<app>$1') + (frame ? ` @ ${frame}` : '');
  // Two spellings of one death (the first pass wrote `killed (SIGABRT) after Ns`); stderr says why.
  if (/SIGABRT/.test(head)) {
    w = 'died on SIGABRT';
    if (stderrPath && existsSync(stderrPath) && /overflowed its stack/.test(readFileSync(stderrPath, 'utf8'))) w += ' @ host stack overflow';
  }
  if (/panic/.test(head) && stderrPath && existsSync(stderrPath)) {
    const at = /panicked at (?:.*\/registry\/src\/[^/]+\/)?(\S+?):\d+:\d+/.exec(readFileSync(stderrPath, 'utf8'));
    if (at) w += ` @ ${at[1]}`;
  }
  return w
    .replace(/0x[0-9a-f]+/gi, '0x#')
    .replace(/\d+/g, '#')
    .replace(/'[^']*'/g, "'…'")
    .slice(0, 160);
}

const summaryKo = (prTitle) =>
  /소리|audio|MIDI|BGM|효과음/i.test(prTitle)
    ? '소리가 나도록 고쳤어요.'
    : /속도|fps|느리|빠르|GC|sleep/i.test(prTitle)
      ? '게임 속도를 원래대로 맞췄어요.'
      : /멈|정지|hang|stall|freeze|교착/i.test(prTitle)
        ? '도중에 멈추던 문제를 고쳤어요.'
        : /키|입력|input|key/i.test(prTitle)
          ? '키 입력이 제대로 먹히도록 고쳤어요.'
          : /화면|렌더|render|paint|그리|검은|black|blank|글자|text|font/i.test(prTitle)
            ? '화면이 제대로 나오도록 고쳤어요.'
            : '게임이 더 안정적으로 실행되도록 고쳤어요.';

// "(KTF) 제목 [태그].zip" -> "제목"
// A PR names a title when the name stands alone ("X3" does not name "X") …
const names = (text, title) => title.length >= 2 && new RegExp(`(^|[^\\p{L}\\p{N}])${title.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}($|[^\\p{L}\\p{N}])`, 'u').test(text);
// … and does not name a different carrier (one name, two carriers' builds).
const otherCarrier = (text, platform) => ['KTF', 'SKT', 'LGT'].some((c) => c !== platform && new RegExp(`\\b${c}\\b`, 'i').test(text)) && !new RegExp(`\\b${platform}\\b`, 'i').test(text);

// When the engine could not route an archive, name the carrier from the marker the zip's
// central directory spells (file names are stored as plain bytes there).
function sniffPlatform(path) {
  const bytes = readFileSync(path).toString('latin1');
  return /__adf__/.test(bytes) ? 'KTF' : /app_info/.test(bytes) ? 'LGT' : /\.msd/.test(bytes) ? 'SKT' : 'J2ME';
}

// ── locked files: titles that cannot run anywhere but the original buyer's handset ────────────
// Operator policy 2026-10-02: neither is to be unlocked (no phone-number recovery, no check bypass,
// no decryption) — the census says so in the player's words instead of «아직 실행되지 않아요».
// That policy is lifted ONE sha AT A TIME by the operator, never by a rule here: 2026-10-26 for one
// LGT title and 2026-10-28 for five SKT ones, whose checks the engine now answers (the class-hash
// table in `wie-jvm-support/src/class_patches.rs` — no number is read, recovered or stored). Nothing
// below changed for them: `lockVerdict` asks whether the title still quits on its own, and an
// unlocked one does not, so it leaves this bucket by measurement. A title the operator has not
// named still ends up here, which is the point.
//   drm    an OMA DRM container (`odcf` magic) where the jar should be — encrypted, decided statically.
//   phone  an SKT purchase check (XCE `SecureUtil`: MD5 of carrier + the buyer's phone number +
//          SERVICE_ID == `MIDlet-Key`, docs/report/0386) AND the title quit on its own.
//          The class alone is not enough: measured 2026-10-02, 41 titles carry it and 36 play — only
//          the ones whose check runs at start and fails end with `clean exit`. Some paint first: the
//          failing check draws «인증 되지 않은 컨텐츠» and then calls `System.exit` (docs/report/0420),
//          so the rule is «every run quit, the unkeyed one included», not «0 paints». On the bd2337ff
//          census that adds 2 of the 41 and no title that plays (those all end on `deadline`).
//          Re-measured 2026-10-28 after the five were answered: 41 carry it and 41 play.
const LOCK_KO = {
  drm: '암호로 잠긴 파일이라 여기서는 실행할 수 없어요.',
  phone: '구매한 휴대폰에서만 켜지도록 잠긴 파일이라 여기서는 실행할 수 없어요.',
};
// Central directory only; tolerates bytes prepended to the archive (some SKT jars carry 32).
export function zipEntries(buf) {
  const e = buf.lastIndexOf(Buffer.from('PK\x05\x06', 'latin1'));
  if (e < 0) return [];
  const shift = e - buf.readUInt32LE(e + 12) - buf.readUInt32LE(e + 16);
  const out = [];
  for (let p = buf.readUInt32LE(e + 16) + shift, i = buf.readUInt16LE(e + 10); i > 0 && buf.readUInt32LE(p) === 0x02014b50; i--) {
    const [method, size, nl] = [buf.readUInt16LE(p + 10), buf.readUInt32LE(p + 20), buf.readUInt16LE(p + 28)];
    const lo = buf.readUInt32LE(p + 42) + shift;
    out.push({
      name: buf.toString('latin1', p + 46, p + 46 + nl),
      data: () => {
        const s = lo + 30 + buf.readUInt16LE(lo + 26) + buf.readUInt16LE(lo + 28);
        return method === 0 ? buf.subarray(s, s + size) : inflateRawSync(buf.subarray(s, s + size));
      },
    });
    p += 46 + nl + buf.readUInt16LE(p + 30) + buf.readUInt16LE(p + 32);
  }
  return out;
}
export const PHONE_CHECK = ['MIDlet-Key', 'SERVICE_ID=', 'MIDlet-Jar-URL'];
export function lockOf(path) {
  const buf = readFileSync(path);
  const jars = /\.jar$/i.test(path) ? [buf] : zipEntries(buf).filter((x) => /\.jar$/i.test(x.name)).map((x) => x.data());
  if (jars.some((j) => j.toString('latin1', 0, 4) === 'odcf')) return 'drm';
  const check = jars.some((j) => zipEntries(j).some((c) => c.name.endsWith('.class') && PHONE_CHECK.every((k) => c.data().includes(k))));
  return check ? 'phone' : null;
}
// The run half of `phone`: the title ended itself — a run either quit or never painted.
const quitOnItsOwn = (runs) => runs.every((r) => r && (r.stop === 'clean exit' || !r.paints)) && runs.some((r) => r.stop === 'clean exit');
export const lockVerdict = (lock, runs) => (lock === 'drm' || (lock === 'phone' && quitOnItsOwn(runs)) ? lock : null);

// ── titles that cannot go on without the original carrier's server ─────────────────────────────
// Operator policy 2026-10-02: the server is gone and its data is not ours to make up, so the census
// says so in the player's words, and `status` stays where the title really gets to (at most limited).
// The rule is the run, not the code: measured 2026-10-02 on the bd2337ff census, 30 titles reach a
// connect call and 29 of them play — they connect once (at most 5 times a run) and go on. A title
// that cannot go on keeps asking: f44271803135 retried 416 to 2,463 times in a 30 s probe (since 0541 a local server
// answers it, so it connects once — the numbers stay as the measurement behind the line). Two more that read
// as «network» on screen were engine walls with the data already shipped (docs/report/0414).
// Only the 30 s probe A counts: the 600 s key loop reconnects in titles that play (wave6 at pin
// 4ac38566 · L 66 · 66 · 29 · 28 in four of them) (docs/report/0432).
// The count is every connect line of the probe (`net_connects`, counted by validate() over the whole
// stream). Until 2026-10-04 it was read off A.stderr, which keeps only the last 200 lines — a density,
// not a count: the wall read 100 of its 2,463, and a wall logging 4+ other lines per retry would have
// read < 50. A probe recorded before the field falls back to `stub_hits.first` (the real count, but
// only for a top-5 stub — the wall's is) or that tail, whichever is larger; both are lower bounds.
// The count moves with host load: a 30 s window holds as many retries as the machine lets it run. The
// wall asked 2,438 and 2,463 times alone (load1 10–24) but 416–1,005 in the seven real censuses on disk
// (load1 160–630, 416 at the lowest). The busiest live title asked 21, 25, 33, 34 and 113 times alone
// and ≤ 2 in those censuses, so the old 50 would flag it one run in five. 200 is the line: 1.8× over
// 113, 2.1× under 416 — and on all ten censuses on disk it flags the same titles the 50-line tail did
// (500 missed the wall at 416). Reopen if a title lands in 113–416 (docs/report/0433).
const NET_KO = '게임을 시작하려면 옛 통신사 서버에서 데이터를 받아야 하는데, 그 서버가 지금은 없어 여기서는 진행할 수 없어요.';
const NET_CONNECT = /MC_netConnect|MC_netSocketConnect|MC_netHttpConnect|Network::connect\(/g;
const tailConnects = (text) => (text.match(NET_CONNECT) ?? []).length;
const stubConnects = (A) => (A.stub_hits?.first ?? []).filter((x) => /MC_net(Socket|Http)?Connect$|Network::connect$/.test(x.name)).reduce((n, x) => n + x.count, 0);
export const netConnects = (A, stderrPath) =>
  A.net_connects ?? Math.max(stubConnects(A), existsSync(stderrPath) ? tailConnects(readFileSync(stderrPath, 'latin1')) : 0);
export const netWall = (connects) => connects >= 200;
// A server wall the count cannot see: the title asks once per answer, fails, and loops on the same question
// (2 connects in probe A). Named one at a time from the frames and the stderr — docs/report/0445.
// caf9d76ffd13, b9bfcaf42722 and 0093012b8c36 left this table when the engine began answering for
// their servers (wie_backend::fake_server · docs/report/0542), 3ff5948e235e too (docs/report/0544),
// 0fdf45ec169f too (docs/report/0548). 73f3a21e981c left it for HAND_NOTE: its play never needed the
// server, only its ranking does (docs/report/0548).
// 974e0df9ab1e and f770b15f8876 (the KTF install-licence check of 0457) left it when the operator lifted
// that check for those two (binary_patches.toml · docs/report/0547).
export const HAND_WALL = {
  // 640428a9cf9e stays (docs/report/0543): its server sent 28 files (27 pictures + data.jar) that its
  // package does not carry, so no fake_server reply can stand in for them.
  '640428a9cf9e': '처음 실행할 때 게임사 서버에서 그림과 게임 데이터를 받아 와야 하는데, 그 서버가 지금은 없고 이 파일에는 그 데이터가 들어 있지 않아 여기서는 진행할 수 없어요. 같은 게임의 큰화면 판은 데이터가 함께 들어 있어서 할 수 있어요.',
  // 689c491586b9: its first screen asks to download ~700 KB more; «1.예» ends on «네트워크 접속이 실패 하였습니다 · 다시
  // 시작하세요» and the guest quits, «2.아니오» quits too (frames of both, 2026-11-24). Known since docs/report/0440 · 0470,
  // but the row stayed `playable` with the line typed into compat by hand; no key order reaches play, so it is a wall.
  '689c491586b9': '게임을 시작하려면 옛 통신사 서버에서 추가 데이터를 받아야 하는데, 그 서버가 지금은 없어 «네트워크 접속이 실패 하였습니다» 안내가 나온 뒤 게임이 꺼져요.',
  // 93d5b6b8ceb5 · 94a34abdea21 (one jar, two packages): the title asks to download the game data; «예» ends on «연결에 실패했습니다.
  // 다시 시도 하시겠습니까?», «아니오» goes back to the title, which asks again — no key order reaches the menu (frames of both at
  // 2971a262). Not new: at the pin the rows were stamped with they reconnected 66 times in the 600 s run and were kept `playable`
  // as «a menu inside the game reconnects» (docs/report/0432 §5) — no frame was looked at then (docs/report/0641 · 0687).
  '93d5b6b8ceb5': '게임을 시작하려면 서버에서 게임 데이터를 받아야 하는데, 그 서버가 지금은 없어 «연결에 실패했습니다» 안내만 되풀이되고 메뉴로 들어갈 수 없어요.',
  '94a34abdea21': '게임을 시작하려면 서버에서 게임 데이터를 받아야 하는데, 그 서버가 지금은 없어 «연결에 실패했습니다» 안내만 되풀이되고 메뉴로 들어갈 수 없어요.',
  // 2d5cada03004: the title asks to fetch a certificate once; «예» ends on «네트워크 접속에 실패했습니다» and the title, «아니오» is the
  // title again (frames of both at 2971a262 · docs/report/0630 · 0631). Same history as the two above (29 reconnects, 0432 §5).
  // Nothing is answered or lifted for it here: the line only says what the screen does.
  '2d5cada03004': '처음 실행할 때 서버에서 인증서를 받아야 하는데, 그 서버가 지금은 없어 «네트워크 접속에 실패했습니다» 안내 뒤 첫 화면으로 돌아오고 메뉴로 들어갈 수 없어요.',
};
// A line a player needs that no axis can say, added after the axis lines: how a `stuck` title was
// moved on by hand (a recipe run, docs/report/0442 · 0469), or what a fix still leaves out. Measured
// lines only — the `progress` axis itself stays the policy's verdict.
const WALK_TIP = '메뉴를 여는 소프트키 없이 방향키와 확인 키로 움직이면 계속 진행돼요.';
const RESTART_KO = '처음 실행하면 저장 파일을 만든 뒤 «완전히 종료후 다시 실행해 주세요» 안내에서 멈춰요. 게임을 껐다가 다시 켜면 시작할 수 있어요.';
const HAND_NOTE = {
  '287af341dac8': [RESTART_KO],
  // Progress round 3 (docs/report/0507): the authentication question seen at 0469, which no server answers.
  f5e21001612d: ['생일을 넣은 뒤 처음 한 번 인증 서버에 접속하라는 안내가 나오는데, 그 서버가 지금은 없어 여기서는 인증할 수 없어요.'],
  // docs/report/0511: the host panic is gone; the title's own network thread still dies when connect() fails.
  // docs/report/0541: the download server is answered locally; the title then asks for a restart, as its handset did.
  f44271803135: [
    '처음 실행하면 추가 데이터를 확인한 뒤 «단말기를 재시작 해야 됩니다» 안내가 나오고 게임이 꺼져요. 다시 켜면 처음 메뉴가 나와요.',
    '처음부터 들어 있는 저장 칸을 «이어하기»로 고르면 «세이브 데이터가 강제로 변경되어 게임을 종료합니다» 안내 뒤 게임이 꺼져요.',
  ],
  '1a69522a7d43': ['랭킹의 «온라인 등록»은 게임사 서버가 지금은 없어 쓸 수 없어요. «예»를 고르면 «연결에 실패하였습니다» 안내가 뜨고, 확인을 누르면 주 메뉴로 돌아와요.'],
  // docs/report/0548: with no server at all, «게임시작» runs the story into the shop (frames at 210 s).
  '73f3a21e981c': [
    '켤 때마다 정식사용자 인증을 하려고 게임사 서버에 접속하는데, 그 서버가 지금은 없어 «사용자인증에 실패하였습니다» 안내가 나와요. 확인을 누르면 메뉴로 가고, «게임시작»으로 이야기와 매장 운영을 할 수 있어요.',
    '이벤트와 네트워크 메뉴의 랭킹은 이름을 등록하려고 게임사 서버에 접속하는데, 그 서버가 지금은 없어 쓸 수 없어요.',
  ],
  // Two lines that lived only in compat.json, typed in by hand (docs/report/0479 · the wave-4 follow-up): a census
  // re-import of the row dropped them. Same words, now derived here (docs/report/0595).
  c3057f46c59b: ['미션에 실패한 뒤 나오는 메뉴에서 «튜토리얼»에 커서를 두면 화면이 멈춰요. «다시하기»를 고르면 이어서 할 수 있어요.'],
  // 77c2d0bcd435: until docs/report/0687 this line said the title cannot go on past a server step. That was the «5.랭킹보기» path
  // (the 27-key probe walks into it). «1.새로하기» asks no server: the 600 s run at 2971a262 stays in the story and the stage
  // map with 0 connects (docs/report/0631 saw the same up to the intro).
  '77c2d0bcd435': ['«랭킹보기»는 게임사 서버가 지금은 없어 쓸 수 없어요. 고르면 «네트워크 문제로 서버에 접속하지 못하였습니다» 안내가 나오고, CLR 키를 누르면 메뉴로 돌아와요.'],
  // 568c339a8c07: no picture is ever drawn (logo, background, blocks, characters), only the text, on a white or a black
  // screen; the 600 s run's 29 timed frames are one white frame while 273 sounds play, and the browser shell shows the same
  // white (otterpebble C2b). Seen since docs/report/0454 («바탕 그림 없음»), so not a regression; the cause is not found
  // (docs/report/0641 K6). The row is `playable` by the axis rules all the same: a key changes the screen and 600 s pass.
  // The line it carried before («네트워크 접속에 실패하였습니다», typed into compat after one P2 run · docs/report/0460 · 0470)
  // did not come back in any run at 2971a262 (0 connects) and is not carried over (docs/report/0687).
  '568c339a8c07': ['그림이 하나도 나오지 않고 흰 바탕이나 검은 바탕에 글자만 보여서, 게임 화면을 알아보기 어려워요.'],
};
// How a title that works is moved forward — not a problem, so it ships as `playTips_ko`, not
// `knownIssues_ko` (the shell lists the latter under «알려진 문제» · contract §1).
const HAND_TIP = {
  '61ed69520fd3': [WALK_TIP],
  c107462e5f8a: [WALK_TIP],
  d1dce4a36141: [WALK_TIP],
  '7089dec0e8df': [WALK_TIP],
  ccb45e6b8d80: [WALK_TIP],
  // Progress wave 5 (docs/report/0482): recipe runs whose 600 s frames stay in play to the end.
  '090877d7a3e0': ['처음 메뉴에서 확인 키로 «게임시작»을 누른 뒤 아래 방향키로 «새로하기»를 고르면 이야기가 시작돼요.'],
  '2d66945008c1': ['«새로하기»와 «처음부터하기»를 고르고, 이름 화면에서 숫자 5 키를 두 번 누른 뒤 위 방향키로 정하면 이야기가 이어져요.'],
  '4f99be2762e2': ['처음 화면에서 확인 키를 몇 번 누르면 가게 문이 열리고, 방향키와 확인 키로 손님을 맞을 수 있어요.'],
  '69e516bb2ffa': ['이름 칸은 숫자 키로 글자를 넣고 확인 키를 누르고, 거실 메뉴에서 아래 방향키를 세 번 눌러 «Schedule»을 고르면 한 달 일정이 진행돼요.'],
  '870cd071b4dc': ['처음 안내 창들은 확인 키로 닫으면 되고, 캐릭터를 고른 뒤 방향키로 움직이며 확인 키로 공격하면 던전이 진행돼요.'],
  '9aa31965cd10': ['대화 선택지는 숫자 1 키나 숫자 2 키로 고르면 다음 장면으로 이어져요.'],
  '9acb5e0387eb': ['첫 화면에서 확인 키로 «이어하기»와 저장 칸을 고르면 바로 시작하고, 방향키로 움직이며 확인 키로 공격하면 돼요.'],
  // docs/report/0687: music is off in the title's own settings on a first run, so the default keys read `silent` (0 plays
  // in three binaries' 600 s runs, docs/report/0682). One confirm on the «음악» line turns it on: 8 plays in 150 s at 2971a262.
  '2dbde9acca99': ['처음에는 음악이 꺼져 있어요. 처음 메뉴의 «환경설정»에서 아래 방향키로 «음악» 줄을 고른 뒤 확인 키를 누르면 소리가 나요.'],
  '9e16cc54d0ab': ['처음 메뉴에서 확인 키를 두 번 누르면 시작하고, 마을에서 멀리 가면 강한 적이 나오니 근처에서 싸우면 오래 즐길 수 있어요.'],
  c1718bcdf8a9: ['«새로하기»를 고르면 묻는 창의 커서가 «아니오»에 있으니 왼쪽 방향키로 «예»를 고른 뒤 확인 키를 누르면 1장 이야기가 시작돼요.'],
  c95bf2740c69: ['메뉴를 여는 소프트키 없이 방향키와 확인 키, 숫자 5 키로 움직이고 싸우면 계속 진행돼요.'],
  dae153ad28ba: ['처음 화면부터 확인 키만 눌러 기본 설정으로 들어가면 경기가 시작되고, 확인 키로 공을 칠 수 있어요.'],
  f2ae515201f2: ['«새로하기»에서 이름 칸에 숫자 5 키를 두 번 누르고 확인 키로 넘긴 뒤, 준비 메뉴에서 위 방향키로 «출격»을 고르면 전투가 시작돼요.'],
  f44271803135: ['처음 메뉴에서 왼쪽 방향키로 «새로하기»를 고르고 확인 키를 세 번 누르면 이야기가 시작돼요.'],
  f5bd7a91a107: ['목장 안내 창을 확인 키로 닫은 뒤 숫자 1 키부터 6 키까지 눌러 우유를 짜면 돼요.'],
  fe184f834bc7: ['확인 키는 일시정지 창을 여니, 싸울 때는 방향키로 움직이며 숫자 5 키를 누르면 돼요.'],
  // docs/report/0542: «아니오», where the cursor starts, ends the run; «예» takes the certificate once.
  '0093012b8c36': ['처음 실행할 때 인증서를 받을지 묻는 창의 커서가 «아니오»에 있으니 왼쪽 방향키로 «예»를 고른 뒤 확인 키를 누르면 인증서를 받고 게임이 시작돼요. 다음부터는 묻지 않아요.'],
  // docs/report/0544: the same cursor on the first-run «사용자 인증» question; «아니오» asks it again.
  '3ff5948e235e': ['처음 실행할 때 사용자 인증을 묻는 창의 커서가 «아니오»에 있으니 왼쪽 방향키로 «예»를 고른 뒤 확인 키를 누르면 인증을 마치고 게임이 시작돼요. 다음부터는 묻지 않아요.'],
  // Progress wave 6 (docs/report/0502): 13 whose recipe 600 s frames stay in play, 10 whose entry into play
  // was seen at pin 7ca47380 but whose play does not last the run — the line says only how to get in.
  '0266ca417880': ['처음 화면부터 확인 키를 누르다가 서버 선택 확인 창이 나오면 왼쪽 방향키로 «예»를 고른 뒤 확인 키를 눌러야 이야기로 넘어가요.'],
  '0392263fbb85': ['처음 메뉴에서 아래 방향키로 «새로하기»를 고른 뒤 확인 키로 이야기를 넘기면 전투가 시작돼요.'],
  '0f9e1026724d': ['처음 화면에서 확인 키를 누르고 새로 하겠냐고 묻는 창에서 «예»를 고른 뒤 이야기를 넘기면 성 안을 방향키로 다닐 수 있어요.'],
  '1045007289d8': ['생일은 숫자 키로 넣고 확인 키를 누른 뒤 «게임시작»을 고르고, 이야기는 오른쪽 소프트키로 넘기면 마을을 방향키로 걸어 다닐 수 있어요.'],
  '1e43e2e0055f': ['«게임시작»을 고른 뒤 ＊ 키로 이야기를 건너뛰고, 매장 이름 칸에서 숫자 2 키를 천천히 두 번 눌러 글자를 넣은 다음 확인 키를 누르면 미션을 고르고 지도로 들어가요.'],
  '1eaa92092bee': ['처음 메뉴에서 «게임시작»에 확인 키를 누르고 이야기를 확인 키로 넘기면 들판에서 방향키로 움직이며 싸울 수 있어요.'],
  '2f5246006bd8': ['«새로하기»에서 이름 화면은 숫자 5 키와 위 방향키로 넘기고, 그 뒤로는 방향키 없이 확인 키만 누르면 임무를 받아 전투 지도로 들어가요.'],
  '4288d8c1c6ac': ['처음 메뉴에서 «시나리오 모드»를 고른 뒤 «이어하기»가 아니라 «새로하기»에 확인 키를 누르면 이야기를 지나 무대가 시작돼요.'],
  '4503f7e3a825': ['처음 메뉴에서 확인 키를 눌러 시작하고, 싸움에서는 확인 키를 계속 누르면 기술이 나가며 싸움이 이어져요.'],
  '49f2734f17d8': ['«게임시작»에서 아래 방향키로 «무한모드»를 고르고 확인 키로 시작한 뒤 숫자 7 키를 누르면 방향키로 도로를 깔 수 있고, 결산 창은 CLR 키로 닫아요.'],
  '4b6eaa69e056': ['처음 메뉴에서 «새로하기»로 시나리오 모드를 시작하고 확인 키로 상대를 고르면 방향키와 확인 키로 화투를 칠 수 있어요.'],
  '5aa438fbdc87': ['처음 화면에서 확인 키를 계속 눌러 이야기를 넘기면 마을에서 방향키로 걸어 다닐 수 있어요.'],
  '739c7657c1f2': ['처음 메뉴에서 아래 방향키로 «새로하기»를 고르고 저장 칸을 확인 키로 정한 뒤 초기화 확인은 숫자 1 키로 넘기면 거리를 방향키로 다닐 수 있어요.'],
  '976141a9525b': ['처음 화면부터 확인 키를 계속 눌러 이야기를 넘기면 마을 길을 방향키로 걸어 다닐 수 있어요.'],
  af7d82e5e239: ['처음 안내와 동의 창에서 확인 키를 누르고 «게임시작»에서 «처음부터»를 고른 뒤 이야기를 넘기면 방 안을 방향키로 둘러보며 확인 키로 조사할 수 있어요.'],
  c6cadf75c454: ['처음 메뉴에서 «1 시작하기»와 난이도를 확인 키로 고르고 이야기를 넘기면 마을을 걸어 다닐 수 있어요.'],
  cbf36fee9f63: ['처음 메뉴에서 «새로하기»를 고르고 이야기를 넘긴 뒤 마을에서 오른쪽 방향키를 한 번 눌러 인형 가게로 들어가면 확인 키로 인형뽑기를 할 수 있어요.'],
  d5e996a53118: ['새 게임 확인 창은 커서가 «NO»에 있으니 왼쪽 방향키로 «YES»를 고른 뒤 확인 키를 누르면 이야기와 1단계가 시작돼요.'],
  db8ef04a6504: ['처음 화면들을 확인 키로 넘기고 «모험의 시작»을 고른 뒤 대화를 넘기면 들판에서 방향키로 움직일 수 있어요.'],
  e09aca27c132: ['메뉴에서 숫자 1 키로 «새로하기»를 고르고 생일을 숫자 키로 넣은 뒤 «저장하시겠습니까?»에서 왼쪽 방향키를 누르고 확인 키를 누르면 상대를 골라 화투를 칠 수 있어요.'],
  ea35907b22a4: ['처음 메뉴에서 위 방향키로 «새로시작»을 고른 뒤 확인 키로 이야기를 넘기면 지도와 전투가 이어져요.'],
  ec2f8f2e02a2: ['처음 화면에서 확인 키로 새 게임을 고르고 «예»를 누른 뒤, 이름 화면에서 숫자 키로 글자를 넣고 확인 키를 누르면 이야기가 시작돼요.'],
  f12984cd0d37: ['저장 칸 목록 맨 위 줄에서 오른쪽 방향키로 «이어하기»를 «새로하기»로 바꾼 뒤 확인 키를 누르면 이야기가 시작돼요.'],
  // Progress round 3 (docs/report/0507): recipes found for the stuck rows no round had tried, at pin 26f79198 —
  // 10 whose 600 s frames stay in play, 5 whose entry was seen but whose play does not last the run.
  '0262a4fe3389': ['모드 선택에서 아래 방향키와 확인 키로 맵을 고르고 리프트권 창에서 숫자 1 키를 누른 뒤, 위 방향키를 빠르게 연타하면 속도가 붙어 코스를 완주해요.'],
  '155586ece7f8': ['이야기는 CLR 키로 넘기고, 확인 키로 유닛을 골라 방향키로 옮긴 뒤 확인 키로 행동을 정하고, 왼쪽 소프트키로 연 메뉴에서 «턴종료»를 확인 키로 고르면 적이 움직이며 다음 차례로 넘어가요.'],
  '174237758542': ['굽는 판에서 숫자 키로 칸마다 반죽을 붓고 확인 키를 연타해 화력을 올리면 붕어빵이 익기 시작해요.'],
  '182fa44210dc': ['처음 화면에서 확인 키를 누르고 아래 방향키로 «New Game»을 고른 뒤 확인 키를 누르고, 이야기 글이 다 올라갈 때까지 기다리면 마을에서 확인 키로 대화를 넘길 수 있어요.'],
  '33801c1ba14f': ['확인 키로 이야기를 넘기면 들판에서 오른쪽 방향키로 나아가며 확인 키로 칼을 휘두르고, 숫자 2 키로 뛰어 언덕을 올라요.'],
  '36acdf213c33': ['처음 이야기는 CLR 키로 넘기고 «새로하기»에서 숫자 1 키로 «예»를 고른 뒤 확인 키로 난이도와 이야기를 넘기면, 방향키로 자리를 옮기며 확인 키로 탑을 지어 적을 막을 수 있어요.'],
  '3b5b98afa890': ['처음 화면에서 «게임방법»이 아니라 «게임시작»에서 확인 키를 누르고 이야기를 확인 키로 넘기면 마을에 들어가요.'],
  '688a87e210d8': ['확인 키로 시작하면 바로 튜토리얼 경주가 되고, 위 방향키를 연타해 달리다가 장애물은 숫자 4 키와 숫자 6 키로 피하면 다음 장으로 넘어가요.'],
  '6d63b4025bef': ['이야기는 숫자 0 키로 건너뛰고, 방에서 확인 키로 메뉴를 연 뒤 숫자 3 키로 «키우기»를 고르면 마당에서 햄스터를 돌볼 수 있어요.'],
  '70d709c40e10': ['확인 키로 대국에 들어간 뒤 아래 방향키로 졸 위에 커서를 놓고 확인 키, 위 방향키, 확인 키를 차례로 누르면 말이 한 칸 나가고 상대가 응수해요.'],
  '863b8ab6a21d': ['서버 접속을 묻는 창에서는 확인 키로 «아니오»를 고르고, 게임을 시작한 뒤 화면에 나오는 숫자 키를 맞춰 누르면 리듬 판이 이어져요.'],
  '8d2828ab8a3f': ['처음 이야기는 CLR 키로 넘기고 도움말 창을 확인 키로 닫으면 마을을 방향키로 걸어 다닐 수 있어요.'],
  d552e095ddcf: ['처음 메뉴에서 «1.게임시작»을 확인 키로 열고 아래 방향키로 «새로하기»를 고른 뒤 확인 키로 난이도를 정하고 이야기를 넘기면 집 화면에서 시작돼요.'],
  d9384b388ea5: ['문자 수신 동의 창에서 아래 방향키로 «아니오»를 고르고 «스토리모드»에서 확인 키를 누른 뒤 ＃ 키로 이야기를 넘기면 나무 마을을 방향키로 걸어 다닐 수 있어요.'],
  ed6ad7318ac9: ['처음 메뉴에서 아래 방향키로 «새로 하기»를 고르고 능력치를 확인 키로 나눈 뒤 숫자 1 키로 정하면, 숲에서 방향키로 움직이며 확인 키로 총을 쏠 수 있어요.'],
  // docs/report/0528, 0531: the day-end menu's way forward is its 5th item (named, not counted — the cursor is not always 0), and «메뉴개발» leaves only on CLR.
  c361632541a7: ['하루 영업이 끝나고 다섯 칸 메뉴가 나오면 위아래 방향키로 맨 아래 «다음날로» 칸에 커서를 옮긴 뒤 확인 키를 누르면 다음 날 영업이 시작돼요. «메뉴개발» 화면에 들어갔다면 CLR 키로 나올 수 있어요. 네 칸 메뉴가 나오는 모드는 아직 확인하지 않았어요.'],
  // docs/report/0530 (pins 6bbbbf94 → 7c840765): the two A2 «path-end walls». 87b04639cdfe's notes needed the
  // clip callback's STARTED (an engine fix); 8c6821fab969's rooftop lessons each want one UP timing (a recipe).
  '87b04639cdfe': ['두 키를 함께 누르는 시험에서 «미지원폰» 창이 나오면 오른쪽 방향키로 «아니오»를 고른 뒤 확인 키를 누르고, 곡을 고르면 내려오는 음표의 번호에 맞춰 숫자 키를 누르면 돼요.'],
  '8c6821fab969': ['«새로시작»으로 들어가 옥상 안내가 나오면 위 방향키로 뛰어오른 뒤 공중에서 위 방향키를 길게 누르면 흔들기, 빠르게 두 번 누르면 천장으로 올라가며 다음으로 넘어가요.'],
};

// A row that is not playable always says why: `player-data.mjs` refuses one with no sentence (the
// shell showed «화면만» and nothing else on three rows, 2026-10-08). The axes say it for most; the one
// gap is a title whose long run was never measured (input ok, longplay n/a) — say exactly that.
const UNMEASURED_KO = '오래 플레이해 보는 검사를 아직 마치지 못해서, 끝까지 잘 되는지는 아직 확인하지 못했어요.';
export function knownIssues(ax, st, sha12, lock, net) {
  if (lock) return [LOCK_KO[lock]];
  if (net) return [net];
  const issues = Object.entries(ax)
    .filter(([k]) => !(k === 'render' && ax.boot === 'fail')) // one line for a title that never started
    .map(([k, v]) => ISSUE_KO[`${k}:${v}`])
    .filter(Boolean);
  issues.push(...(HAND_NOTE[sha12] ?? []));
  if (st !== 'playable' && !issues.length) issues.push(UNMEASURED_KO);
  return issues;
}

// ── longplay: a guest Java thread that dies uncaught did not survive ───────────────────────────
// rustjava logs `Uncaught exception in thread N:` when a guest thread's run() throws; the run then
// spins to the deadline with nothing left to drive the game, so its result is UNMEASURED or PASS,
// never FAIL. One heap exhaustion split one title into FAIL (OOM on the main tick) and «ok» (OOM on
// the game thread) and read as a regression (8d8c24b7c198, wave6). On the wave6 corpus all 4 non-FAIL
// longplays with the line had a frozen tail (21–29 of 29 timer shots identical, frozen_tail_steps
// 603–850) — the frozen tail alone would also flag 54 titles parked on a menu (docs/report/0434).
//   ponytail: any thread counts. A title whose helper thread dies while the game plays on would read
//   `error`; none on disk. Name the thread here if one turns up.
// The count is `uncaught_threads` (whole stream, validate()); a run recorded before it falls back to
// the 200-line L.stderr tail — a lower bound.
const UNCAUGHT = /uncaught exception in thread/i;
const guestDied = (L, stderrPath) => (L.uncaught_threads ?? +(existsSync(stderrPath) && UNCAUGHT.test(readFileSync(stderrPath, 'latin1')))) > 0;
// ── longplay: a run that ended before --long seconds did not measure them ───────────────────────
// `stop` says which of wie_validate's four terminators ended the run; only `deadline` means the
// requested time was served (the key script is longer than --long, so nothing else can). A guest
// that quits by itself — `clean exit`, after the one relaunch — ends UNMEASURED, not FAIL, and read
// `ok` on a 13 s run (f44271803135, 16 of 900 keys). That is `short`: not an error, not a survivor.
// It ships as `unknown` (player-data.mjs), so the row is `limited` until a run lasts.
// A record from before `stop` existed has none and keeps its old reading.
const endedEarly = (L) => !!L.stop && L.stop !== 'deadline';
// Whose doing, as far as the probes can say: probe B is the same title with no key for --secs. When
// B quit too the keys are not what ends it; when B stayed up the key loop walked it out (a «종료»
// menu item, a notice that exits) — the script's ceiling, a recipe's job.
const shortWall = (L, B) => `ended early (${L.stop}) — the unkeyed probe ${B?.stop === 'clean exit' ? 'quit too' : 'stayed up'}`;
// ── longplay: a run the census killed at its limit measured nothing ─────────────────────────────
// validate()'s SIGKILL leaves no result line, so its FAIL is ours, not the title's: on the emulated clock the
// kill timer is the run's only wall budget (killAfter — 10.5× for a 600 s run, 5.3× was the most seen), and a host
// busier than that would turn a guard into `error` and a weekly candidate. The same reading as intake-verify's `starved`.
// The record stays on disk, so a resumed round does not run it again; regression-diff.mjs lists the row as unmeasured.
// Only the kill validate() made itself: a SIGKILL from the system (a title that ate the memory) is an `error`.
// A record from before validate() told the two apart says «census kill» on every SIGKILL and keeps that reading.
const censusKilled = (L) => /^died on SIGKILL \(census kill/.test(L.reason ?? '');
const longplayVerdict = (probeErr, L, stderrPath) =>
  probeErr ? 'error' : !L || censusKilled(L) ? 'n/a' : L.result === 'FAIL' || guestDied(L, stderrPath) ? 'error' : endedEarly(L) ? 'short' : 'ok';
// ponytail: no `stall` verdict. Measured on this census's first pass: of 40 runs with 4+ identical
// 20 s shots, the ones opened were a sub-menu the key loop never backs out of (no CLR) and a
// notice waiting for NUM1 — the script's ceiling, not a frozen engine — and on a starved host a
// live title paints too rarely to tell. `still` in census.tsv keeps the count for a human.
// The exception block after the line, up to the next timestamped log line — a cluster wall.
export const uncaughtOf = (text) => /Uncaught exception in thread -?\d+:\n([\s\S]*?)(?=\n[^\n]*\d{4}-\d\d-\d\dT\d\d:|$)/.exec(text)?.[1] ?? null;

// NFC: macOS hands back file names decomposed (NFD), and PR titles are composed.
const displayTitle = (p) =>
  basename(p)
    .normalize('NFC')
    .replace(/\.(zip|jar)$/i, '')
    .replace(/^\s*\((KTF|SKT|LGT|J2ME)\)\s*/i, '')
    .replace(/\s*[[(（][^\])）]*[\])）]\s*$/, '')
    .trim();

// A stored (uncompressed) zip with no CRCs: enough for `zipEntries`, not for the engine's reader. Selftests only.
export function storedZip(files) {
  const loc = [];
  const cen = [];
  let off = 0;
  for (const [name, body] of Object.entries(files)) {
    const n = Buffer.from(name, 'latin1');
    const data = Buffer.from(body, 'latin1');
    const l = Buffer.alloc(30);
    l.writeUInt32LE(0x04034b50, 0);
    l.writeUInt32LE(data.length, 18);
    l.writeUInt32LE(data.length, 22);
    l.writeUInt16LE(n.length, 26);
    const c = Buffer.alloc(46);
    c.writeUInt32LE(0x02014b50, 0);
    c.writeUInt32LE(data.length, 20);
    c.writeUInt32LE(data.length, 24);
    c.writeUInt16LE(n.length, 28);
    c.writeUInt32LE(off, 42);
    loc.push(l, n, data);
    cen.push(c, n);
    off += 30 + n.length + data.length;
  }
  const cd = Buffer.concat(cen);
  const e = Buffer.alloc(22);
  e.writeUInt32LE(0x06054b50, 0);
  e.writeUInt16LE(Object.keys(files).length, 8);
  e.writeUInt16LE(Object.keys(files).length, 10);
  e.writeUInt32LE(cd.length, 12);
  e.writeUInt32LE(off, 16);
  return Buffer.concat([...loc, cd, e]);
}

if (cmd === 'selftest') {
  // One browser run whose ratio is 1 - added/period: 10 frames/s over 10 s, one 100 ms sleep per frame.
  const run = (p, extra = {}) => ({ loopHz: 10, win: 10, err: null, ...extra, pacing: { sleeps: 100, sleep_ms_p95: 100, sleep_late_sum: 0, timers: 0, timer_late_sum: 0, paints: 100, yields: 100, redraw_sum: 0, gc_ms: 0, ...p } });
  const near = (a, b) => a !== null && Math.abs(a - b) < 1e-9;
  const cases = [
    ['on time reads 1', near(browserRatio(run({})), 1)],
    ['20 ms late per 100 ms frame reads 0.8', near(browserRatio(run({ sleep_late_sum: 2000 })), 0.8)],
    ['a GC counts', near(browserRatio(run({ gc_ms: 500 })), 0.95)],
    ['an errored run says nothing', browserRatio(run({}, { err: 'exited' })) === null],
    ['sleep(0) asks for no period', browserRatio(run({ sleep_ms_p95: 0, sleep_late_sum: 2000 })) === null],
    ['a timer is a wait', near(browserRatio(run({ sleeps: 0, timers: 100, timer_late_sum: 1000 })), 0.9)],
    ['lateness past the frame says nothing', browserRatio(run({ sleep_late_sum: 20000 })) === null],
    ['5 waits per frame: 0.95 stands', near(browserRatio(run({ sleeps: 500, sleep_late_sum: 500 })), 0.95)],
    ['5 waits per frame: 0.8 is dropped', browserRatio(run({ sleeps: 500, sleep_late_sum: 2000 })) === null],
    ['one pair within 10% is a verdict', browserVerdict([0.8, 0.85])?.[1] === 'slow' && browserVerdict([0.95, 0.9])?.[1] === 'ok'],
    ['a pair that disagrees is not', browserVerdict([0.7, 0.85]) === null && browserVerdict([0.8]) === null],
    ['the verdict takes the lower reading', browserVerdict([0.95, 0.9])?.[0] === 0.9],
    ['a starved probe is not recorded', starvedProbe({ stop: 'deadline', paints: 0, ticks: 3 })],
    ['a probe that painted is', !starvedProbe({ stop: 'deadline', paints: 1, ticks: 3 })],
    ['a deadline after 100 ticks is a real hang', !starvedProbe({ stop: 'deadline', paints: 0, ticks: 100 })],
    ['an error is a real failure', !starvedProbe({ stop: 'error', paints: 0, ticks: 3 })],
    ['a probe whose ticks took over twice their budget, painting next to nothing, was starved (857 ticks · 4 paints, 2026-12-27)', starvedTicks({ stop: 'deadline', ms: 30024, ticks: 857, paints: 4 }) && !starvedProbe({ stop: 'deadline', ticks: 857, paints: 4 })],
    ['… one that painted its time away was not (328 ticks · 143 paints)', !starvedTicks({ stop: 'deadline', ms: 30459, ticks: 328, paints: 143 })],
    ['… one that got its ticks and still drew nothing is really stuck', !starvedTicks({ stop: 'deadline', ms: 30000, ticks: 1900, paints: 0 }) && starvedTicks({ stop: 'deadline', ms: 30000, ticks: 1071, paints: 0 }) && !starvedTicks({ stop: 'deadline', ms: 30000, ticks: 1072, paints: 0 })],
    ['… one that idled is read as it is, and so is one that ended by itself', !starvedTicks({ stop: 'deadline', ms: 30000, ticks: 4949423, paints: 5 }) && !starvedTicks({ stop: 'error', ticks: 3, paints: 0 }) && !starvedTicks(null)],
    ['… and a run on the emulated clock is never a starved one: its few ticks are the title\'s own, the same on any host', !starvedTicks({ stop: 'deadline', ms: 30024, ticks: 857, paints: 4, emulated_ms: 30005 }) && starvedTicks({ stop: 'deadline', ms: 30024, ticks: 857, paints: 4, emulated_ms: null })],
    ['the tick budget is the engine\'s', readFileSync(new URL('../wie-backend/src/executor.rs', import.meta.url), 'utf8').includes(`pub const TICK_BUDGET_MS: u64 = ${TICK_BUDGET_MS};`)],
    ['--jobs defaults to half the cores, at most 3', jobsFor(undefined, 10) === 3 && jobsFor(undefined, 4) === 2],
    ['--jobs default is at least 1', jobsFor(undefined, 1) === 1],
    ['--jobs above ncpu is capped', jobsFor('32', 10) === 10],
    ['--jobs within ncpu is kept', jobsFor('3', 10) === 3],
    ['sound heard only in the long run is ok', soundVerdict('ok', [{ audio: { plays: 0 } }, { audio: { plays: 0 } }, { audio: { plays: 3, empty_plays: 0 } }, null]) === 'ok'],
    ['empty plays everywhere are silent', soundVerdict('ok', [{ audio: { plays: 2, empty_plays: 2 } }, null, { audio: { plays: 0 } }]) === 'silent'],
    ['no audio record is n/a', soundVerdict('ok', [{}, null]) === 'n/a' && soundVerdict('fail', [{ audio: { plays: 1 } }]) === 'n/a'],
    ['--jobs 0 / garbage becomes 1', jobsFor('0', 10) === 1 && jobsFor('x', 10) === 1],
    ['a limited row with no failing axis still says why', knownIssues({ boot: 'ok', render: 'ok', input: 'ok', longplay: 'n/a', sound: 'ok', speed: 'n/a' }, 'limited', '000000000000', null, null).length === 1],
    ['a playable row with no failing axis says nothing', knownIssues({ boot: 'ok', render: 'ok', input: 'ok', longplay: 'ok', sound: 'ok', speed: 'ok' }, 'playable', '000000000000', null, null).length === 0],
    ['a play tip is not a known issue', !knownIssues({ boot: 'ok', render: 'ok', input: 'ok', longplay: 'ok', sound: 'ok', speed: 'ok' }, 'playable', '61ed69520fd3', null, null).length && HAND_TIP['61ed69520fd3'].length === 1],
    ['a --titles line can put its title on the emulated clock, with or without a recipe', (() => {
      const m = parseTitles('aaaaaaaaaaaa\nbbbbbbbbbbbb 600 - emulated\ncccccccccccc 600 /r/c.keys emulated # note\ndddddddddddd 600 /r/d.keys\n');
      return !m.get('aaaaaaaaaaaa').args && m.get('bbbbbbbbbbbb').keys === null && m.get('bbbbbbbbbbbb').args.join() === '--emulated-clock' && m.get('cccccccccccc').keys === '/r/c.keys' && m.get('cccccccccccc').args.length === 1 && !m.get('dddddddddddd').args;
    })()],
    ['the kill timer: the run\'s time + 5 min, ten times that on the emulated clock, and never past --kill-after', killAfter(600) === 900 && killAfter(720, ['--emulated-clock']) === 7500 && killAfter(720, ['--emulated-clock'], '600') === 600 && killAfter(600, [], '2000') === 900],
    ['a long-run recipe comes before the loop', longKeys('NUM2:3', 2).split('\n')[0] === 'NUM2:3' && longKeys('NUM2:3', 2).split('\n').length === 3],
  ];
  // Progress: 60 shots over 600 s. New frames until 400 s, then the same two alternating (a blink).
  {
    // A screen = one cell-block lit per index; the blink toggles 4 cells (< 8), so it is never new.
    const block = (k, b) => Math.floor(k / 8) === b % 32;
    const screen = (i) => Array.from({ length: 256 }, (_, k) => (block(k, i) || (i >= 32 && block(k, i + 16)) ? 255 : 0));
    const blinkOf = (i) => Array.from({ length: 256 }, (_, k) => (k < 4 && i % 2 ? 100 : 0));
    const run = (lastNewAt, extra = {}) => ({ result: 'UNMEASURED', secs: 600, ...extra, fp: Array.from({ length: 60 }, (_, i) => ((i + 1) * PROGRESS_SHOT <= lastNewAt ? screen(i) : blinkOf(i))) });
    const blink = run(400);
    cases.push(
      ['a blink after the last new frame is a stall', progressCurve(blink).stall === 600 - 410 && progressCurve(blink).distinct === 41],
      ['a stall under a third of the run is ok', progressRun(run(500)) === 'ok'],
      ['a stall of a third is stuck', progressRun(run(380)) === 'stuck'],
      ['a crash is error, whatever the curve', progressRun(run(600, { result: 'FAIL' })) === 'error'],
      ['stuck needs its pair', progressAxis(run(100), null) === 'n/a' && progressAxis(run(100), run(100)) === 'stuck'],
      ['a pair that moved overrules one slow run', progressAxis(run(100), run(600)) === 'ok'],
      ['a pair that crashed confirms nothing', progressAxis(run(100), run(100, { result: 'FAIL' })) === 'n/a'],
      ['ok and error need no pair', progressAxis(run(600), null) === 'ok' && progressAxis(run(600, { result: 'FAIL' }), null) === 'error'],
      ['not measured is n/a', progressAxis(null, null) === 'n/a'],
      // v2 runs PROGRESS_RESUME s past the window; new screens after the restart are not progress.
      ['the resume tail is outside the curve', (() => {
        const r = { result: 'UNMEASURED', secs: 480, fp: Array.from({ length: 60 }, (_, i) => ((i + 1) * PROGRESS_SHOT <= 200 || (i + 1) * PROGRESS_SHOT > 480 ? screen(i) : blinkOf(i))) };
        return progressCurve(r).stall === 480 - 210 && progressRun(r) === 'stuck';
      })()],
      ['frames are ordered by their time, not their name', (() => {
        // New screens at 10..990 s, then a blink to 1200 s: by name `t1000.0`.. sort before `t110.0`.
        const names = Array.from({ length: 120 }, (_, i) => `x__t${(i + 1) * 10}.0.png`).sort();
        const r = { result: 'UNMEASURED', secs: 1200, shot_names: names, fp: names.map((n) => (shotTime(n) <= 990 ? screen(shotTime(n) / 10 - 1) : blinkOf(shotTime(n) / 10))) };
        return progressCurve(r).lastNew === 1000 && progressRun(r) === 'ok';
      })()],
      ['a save read back after the restart is resume', saveOf({ db: { writes: 3, resumed_reads: 1 } }) === 'resume'],
      ['a save never read back is saved', saveOf({ db: { writes: 3, resumed_reads: 0 } }) === 'saved' && saveOf({ db: { writes: 0, resumed_reads: 0 } }) === 'none' && saveOf({}) === ''],
    );
  }
  // Locked files, on synthetic archives (stored entries; CRC is not read).
  {
    const tmp = join('/tmp', `wie-census-lock-${process.pid}`);
    mkdirSync(tmp, { recursive: true });
    const title = (name, jar, pad = 0) => {
      const p = join(tmp, name);
      writeFileSync(p, storedZip({ 'a.msd': 'MIDlet-Key: x', 'a.jar': Buffer.concat([Buffer.alloc(pad), jar]).toString('latin1') }));
      return p;
    };
    const check = storedZip({ 'b.class': `..${PHONE_CHECK.join('..')}..`, 'M.class': 'startApp' });
    const drm = title('drm.zip', Buffer.from('odcf\0\x02odrm', 'latin1'));
    const phone = title('phone.zip', check, 32);
    const plain = title('plain.zip', storedZip({ 'M.class': 'MIDlet-Key SERVICE_ID=' }));
    const quit = { stop: 'clean exit', paints: 0 };
    cases.push(
      ['an odcf jar is drm, whatever the run did', lockOf(drm) === 'drm' && lockVerdict('drm', [{ paints: 5 }, { paints: 5 }]) === 'drm'],
      ['the purchase check is found past prepended bytes', lockOf(phone) === 'phone'],
      ['a jar without all three properties is not locked', lockOf(plain) === null],
      ['the check that quit before painting is a lock', lockVerdict('phone', [quit, { stop: 'deadline', paints: 0 }]) === 'phone'],
      ['the check in a title that keeps running is not', lockVerdict('phone', [quit, { stop: 'deadline', paints: 3 }]) === null],
      ['the check that paints its refusal and quits is a lock', lockVerdict('phone', [{ stop: 'clean exit', paints: 7 }, { stop: 'clean exit', paints: 8 }]) === 'phone'],
      ['the wall under census load (416 connects) is a network wall', netWall(tailConnects('WARN stub MC_netConnect(0x1, 0xa)\n'.repeat(416)))],
      ['a live title asking 113 times while it starts is not', !netWall(tailConnects('WARN stub MC_netConnect(0x1, 0xa)\n'.repeat(113)))],
      ['a Java connect loop counts too', netWall(tailConnects('stub org.kwis.msf.io.Network::connect()\n'.repeat(416)))],
      ['a probe recorded with net_connects is read by it, not by its tail', netConnects({ net_connects: 2463 }, '/nonexistent') === 2463],
      ['an older probe is read off stub_hits, whose count is the whole run', netWall(netConnects({ stub_hits: { first: [{ name: 'MC_netConnect', count: 2463 }] } }, '/nonexistent'))],
      ['the check in a title that crashed is not', lockVerdict('phone', [{ stop: 'error', paints: 0 }, { stop: 'error', paints: 0 }]) === null],
    );
    rmSync(tmp, { recursive: true, force: true });
  }
  // netWall through validate(): a wall that logs four other stubs per retry has 600 connects, but
  // only 40 of them in the 200-line tail the old reading counted — under any line it could hold.
  {
    const tmp = join('/tmp', `wie-census-netwall-${process.pid}`);
    rmSync(tmp, { recursive: true, force: true });
    mkdirSync(tmp, { recursive: true });
    const bin = join(tmp, 'fake.sh');
    const retry = 'WARN stub MC_netConnect(0x1, 0xa)\\n' + 'WARN stub unk12-1\\n'.repeat(4);
    writeFileSync(bin, `#!/bin/sh\ni=0; while [ $i -lt 600 ]; do printf '${retry}' >&2; i=$((i+1)); done\necho '{"result":"PASS","paints":1}'\n`, { mode: 0o755 });
    const keep = opt.bin;
    opt.bin = bin;
    const r = await validate([], 30, join(tmp, 'A.stderr'));
    opt.bin = keep;
    const tail = tailConnects(readFileSync(join(tmp, 'A.stderr'), 'latin1'));
    cases.push(
      ['a wall with four stubs per retry has 40 connects in its tail — under the line', tail === 40 && !netWall(tail)],
      ['and validate() counts all 600 of them, so it is a wall', r.net_connects === 600 && netWall(netConnects(r, join(tmp, 'A.stderr')))],
    );
    rmSync(tmp, { recursive: true, force: true });
  }
  // longplay through validate(): a game thread that dies early, then 300 lines of a run spinning to
  // the deadline — the death is out of the 200-line tail, and the result line still says PASS.
  {
    const tmp = join('/tmp', `wie-census-death-${process.pid}`);
    rmSync(tmp, { recursive: true, force: true });
    mkdirSync(tmp, { recursive: true });
    const bin = join(tmp, 'fake.sh');
    const death = 'ERROR rustjava_runtime::classes::java::lang::thread: Uncaught exception in thread -1258909751:\\njava.lang.NullPointerException\\n\\tat java/lang/Thread.run()V\\n';
    writeFileSync(bin, `#!/bin/sh\nprintf '${death}' >&2\ni=0; while [ $i -lt 300 ]; do echo 'WARN stub unk12-1' >&2; i=$((i+1)); done\necho '{"result":"PASS","paints":1}'\n`, { mode: 0o755 });
    const keep = opt.bin;
    opt.bin = bin;
    const r = await validate([], 30, join(tmp, 'L.stderr'));
    opt.bin = keep;
    const stderr = join(tmp, 'L.stderr');
    writeFileSync(join(tmp, 'old.stderr'), death.replaceAll('\\n', '\n').replaceAll('\\t', '\t') + '2026-10-03T05:30:31.016169Z WARN next\n');
    cases.push(
      ['a guest thread death is counted over the whole stream', r.uncaught_threads === 1 && !UNCAUGHT.test(readFileSync(stderr, 'latin1'))],
      ['a run whose game thread died is not a survivor', longplayVerdict(false, r, stderr) === 'error'],
      ['a run with no death survives', longplayVerdict(false, { result: 'UNMEASURED', uncaught_threads: 0 }, '/nonexistent') === 'ok'],
      ['a FAIL is still an error, no record is n/a', longplayVerdict(false, { result: 'FAIL', uncaught_threads: 0 }, '/nonexistent') === 'error' && longplayVerdict(false, null, '') === 'n/a'],
      ['a run the census killed at its limit is unmeasured, not an error', await (async () => {
        writeFileSync(bin, '#!/bin/sh\nexec sleep 30\n', { mode: 0o755 });
        const killed = await validate([], 1, join(tmp, 'K.stderr'), bin);
        return killed.result === 'FAIL' && /census kill at 1s/.test(killed.reason) && longplayVerdict(false, killed, join(tmp, 'K.stderr')) === 'n/a';
      })()],
      ['… and a run that died on another signal is still an error', longplayVerdict(false, { result: 'FAIL', reason: 'died on SIGABRT', paints: 0 }, '/nonexistent') === 'error'],
      ['… and so is one the system killed, not the census: no «census kill» in its reason', await (async () => {
        writeFileSync(bin, '#!/bin/sh\nkill -9 $$\n', { mode: 0o755 });
        const oom = await validate([], 30, join(tmp, 'O.stderr'), bin);
        return oom.reason === 'died on SIGKILL' && longplayVerdict(false, oom, join(tmp, 'O.stderr')) === 'error' && progressRun({ ...oom, secs: 600, fp: [] }) === 'error';
      })()],
      ['a progress run the census killed is not measured, and its pair settles nothing', (() => {
        const killed = { result: 'FAIL', reason: 'died on SIGKILL (census kill at 7500s)', secs: 600, fp: [] };
        return progressRun(killed) === null && progressAxis(killed, null) === 'n/a';
      })()],
      ['an older run is read off its tail', longplayVerdict(false, { result: 'UNMEASURED' }, join(tmp, 'old.stderr')) === 'error'],
      ['the wall is the exception, not the next log line', uncaughtOf(readFileSync(join(tmp, 'old.stderr'), 'latin1')) === 'java.lang.NullPointerException\n\tat java/lang/Thread.run()V'],
    );
    // A guest that quit by itself (f44271803135's shape: 13 s of 600, one relaunch, UNMEASURED) did not last.
    const quit = { result: 'UNMEASURED', stop: 'clean exit', ms: 13000, input_steps: 16, input_steps_total: 900, relaunches: 1, uncaught_threads: 0 };
    const shortAx = { boot: 'ok', render: 'ok', input: 'ok', longplay: longplayVerdict(false, quit, '/nonexistent'), sound: 'ok', speed: 'ok' };
    cases.push(
      ['a run the guest ended by itself is short, not ok', shortAx.longplay === 'short'],
      ['a run that served its time is ok', longplayVerdict(false, { ...quit, stop: 'deadline' }, '/nonexistent') === 'ok'],
      ['an early end with a FAIL or a dead thread is still an error', longplayVerdict(false, { ...quit, result: 'FAIL' }, '/nonexistent') === 'error' && longplayVerdict(false, { ...quit, uncaught_threads: 1 }, '/nonexistent') === 'error'],
      ['a short row is not playable, and says so in its own sentence', status(shortAx) === 'limited' && knownIssues(shortAx, 'limited', '000000000000', null, null).join() === ISSUE_KO['longplay:short']],
      ['the wall says whether the unkeyed probe quit too', shortWall(quit, { stop: 'clean exit' }) !== shortWall(quit, { stop: 'deadline' })],
    );
    rmSync(tmp, { recursive: true, force: true });
  }
  // The host lock, through the real `run` path (an empty corpus, so nothing is validated): a
  // version that dropped the hostLock() call exits at once and fails the first case.
  {
    const tmp = join('/tmp', `wie-census-selftest-${process.pid}`);
    rmSync(tmp, { recursive: true, force: true });
    mkdirSync(join(tmp, 'corpus'), { recursive: true });
    const lock = join(tmp, 'lock');
    const runOnce = () =>
      new Promise((res) => {
        const env = { ...process.env, WIE_CENSUS_LOCK: lock };
        const args = [fileURLToPath(import.meta.url), 'run', '--bin', '/nonexistent', '--out', join(tmp, 'out'), join(tmp, 'corpus')];
        const c = spawn(process.execPath, args, { env });
        let err = '';
        c.stderr.on('data', (d) => (err += d));
        const r = { err: () => err, done: false, code: null };
        c.on('exit', (code) => Object.assign(r, { done: true, code }));
        res(r);
      });
    const until = async (f, ms) => {
      for (const t = Date.now(); Date.now() - t < ms && !f(); ) await new Promise((r) => setTimeout(r, 50));
      return f();
    };
    // Held by a live pid (this one): the run waits, then proceeds once the holder lets go.
    mkdirSync(lock);
    writeFileSync(join(lock, 'pid'), String(process.pid));
    const w = await runOnce();
    const waited = (await until(() => w.err().includes('waiting'), 5000)) && !(await until(() => w.done, 1000));
    rmSync(lock, { recursive: true, force: true });
    const proceeded = (await until(() => w.done, 10000)) && w.code === 0;
    cases.push(['a second run waits while the lock is held', waited], ['and proceeds once it is released', proceeded]);
    // Held by a dead pid: reclaimed, run completes without waiting on it.
    const dead = spawn(process.execPath, ['-e', '']);
    await new Promise((r) => dead.on('exit', r));
    mkdirSync(lock);
    writeFileSync(join(lock, 'pid'), String(dead.pid));
    const d = await runOnce();
    cases.push(['a dead holder is reclaimed', (await until(() => d.done, 10000)) && d.code === 0 && d.err().includes('reclaiming')]);
    cases.push(['the run releases the lock on exit', !existsSync(lock)]);
    rmSync(tmp, { recursive: true, force: true });
  }
  // `--only progress` through the real `run` path: two files that are not games, probes already on disk (boot and
  // render `ok`, no long run), and a stand-in binary that writes down which file it was given.
  {
    const tmp = join('/tmp', `wie-census-progress-${process.pid}`);
    rmSync(tmp, { recursive: true, force: true });
    mkdirSync(join(tmp, 'corpus'), { recursive: true });
    const shas = ['not a game 1', 'not a game 2'].map((text, i) => (writeFileSync(join(tmp, 'corpus', `${i}.zip`), text), sha256(Buffer.from(text)))).sort();
    for (const s of shas) {
      mkdirSync(join(tmp, 'out', s), { recursive: true });
      for (const [stem, shot] of [['A', 'a'], ['B', 'b']]) writeFileSync(join(tmp, 'out', s, `${stem}.json`), JSON.stringify({ result: 'UNMEASURED', stop: 'deadline', paints: 5, content: true, shots: [shot] }));
    }
    const bin = join(tmp, 'fake.sh');
    writeFileSync(bin, `#!/bin/sh\nfor a; do :; done\nshasum -a 256 "$a" | cut -c1-12 >>${join(tmp, 'ran')}\necho '{"result":"UNMEASURED","paints":1}'\n`, { mode: 0o755 });
    // The turn order is not the sha order: the later sha first.
    writeFileSync(join(tmp, 'titles'), [...shas].reverse().map((s) => `${s.slice(0, 12)} 600 - emulated\n`).join(''));
    const ran = () => (existsSync(join(tmp, 'ran')) ? readFileSync(join(tmp, 'ran'), 'utf8').trim().split('\n') : []);
    const run = (extra, env = {}) =>
      new Promise((res) => {
        const c = spawn(process.execPath, [fileURLToPath(import.meta.url), 'run', '--bin', bin, '--out', join(tmp, 'out'), '--only', 'progress', '--jobs', '1', '--titles', join(tmp, 'titles'), ...extra, join(tmp, 'corpus')], { env: { ...process.env, WIE_CENSUS_LOCK: join(tmp, 'lock'), ...env } });
        let err = '';
        c.stderr.on('data', (d) => (err += d));
        c.on('exit', (code) => res({ code, err }));
      });
    const plain = await run([]);
    cases.push(['progress: without --gate probes a title with no clean long run is not a target', plain.code === 0 && ran().length === 0]);
    const late = await run(['--gate', 'probes'], { CENSUS_DEADLINE: String(Math.floor(Date.now() / 1000) - 1) });
    cases.push(['past CENSUS_DEADLINE no title is handed out — exit 3, nothing run', late.code === 3 && ran().length === 0 && late.err.includes('CENSUS_DEADLINE passed') && !existsSync(join(tmp, 'out', shas[0], 'P.json'))]);
    const gated = await run(['--gate', 'probes'], { CENSUS_DEADLINE: String(Math.floor(Date.now() / 1000) + 600) });
    cases.push(
      ['progress: --gate probes takes a title on boot and render alone', gated.code === 0 && ran().length === 2 && shas.every((s) => existsSync(join(tmp, 'out', s, 'P.json')))],
      ['progress: equal budgets run in the order --titles lists them, not by sha', ran().join() === [...shas].reverse().map((s) => s.slice(0, 12)).join()],
    );
    rmSync(tmp, { recursive: true, force: true });
  }
  // `--probe-clock emulated` and `--beside` through the real `run` path: one file that is not a game, and two stand-in
  // binaries that write down their name and whether they were given the clock.
  {
    const tmp = join('/tmp', `wie-census-beside-${process.pid}`);
    rmSync(tmp, { recursive: true, force: true });
    mkdirSync(join(tmp, 'corpus'), { recursive: true });
    writeFileSync(join(tmp, 'corpus', '0.zip'), 'not a game');
    const sha = sha256(Buffer.from('not a game'));
    const fake = (name, body = `echo '{"result":"UNMEASURED","stop":"deadline","paints":5,"content":true}'`) => (writeFileSync(join(tmp, name), `#!/bin/sh\ncase " $* " in *" --emulated-clock "*) c=emulated ;; *) c=wall ;; esac\necho "${name} $c" >>${join(tmp, 'ran')}\n${body}\n`, { mode: 0o755 }), join(tmp, name));
    const [now, prev, slow] = [fake('now'), fake('prev'), fake('slow', 'exec sleep 20')];
    const ran = () => (existsSync(join(tmp, 'ran')) ? readFileSync(join(tmp, 'ran'), 'utf8').trim().split('\n').sort().join() : '');
    const run = (bin, o, extra, only = 'probe') =>
      new Promise((res) => {
        rmSync(join(tmp, 'ran'), { force: true });
        const c = spawn(process.execPath, [fileURLToPath(import.meta.url), 'run', '--bin', bin, '--out', join(tmp, o), '--only', only, ...extra, join(tmp, 'corpus')], { env: { ...process.env, WIE_CENSUS_LOCK: join(tmp, 'lock') } });
        c.stderr.resume();
        c.on('exit', (code) => res(code));
      });
    const both = (o) => ['A', 'B'].every((stem) => existsSync(join(tmp, o, sha, `${stem}.json`)));
    const wall = (await run(now, 'wall', [])) === 0 && ran() === 'now wall,now wall' && both('wall');
    const pair = (await run(now, 'pair', ['--probe-clock', 'emulated', '--beside', prev, '--beside-out', join(tmp, 'pair-prev')])) === 0;
    cases.push(
      ['probes are on the wall clock unless asked', wall],
      ['--probe-clock emulated --beside: both probes by both binaries on that clock, each into its own out dir, which `report` can read', pair && ran() === 'now emulated,now emulated,prev emulated,prev emulated' && both('pair') && both('pair-prev') && read(join(tmp, 'pair-prev', 'population.json'))?.titles[0].sha === sha],
    );
    // The long run beside: each binary's is owed by its own probes. Here only the previous one's took input (its keyed
    // probe shows a screen the unkeyed one did not), so only it makes the run — asked of this one's, neither would.
    const keyed = join(tmp, 'pair-prev', sha, 'A.json');
    writeFileSync(keyed, JSON.stringify({ ...read(keyed), shots: ['a screen only the keys reach'] }));
    const long = (await run(now, 'pair', ['--beside', prev, '--beside-out', join(tmp, 'pair-prev')], 'long')) === 0;
    cases.push(['--beside: a long run is owed by the binary whose own probes took input — not by the one beside it', long && ran() === 'prev wall' && existsSync(join(tmp, 'pair-prev', sha, 'L.json')) && !existsSync(join(tmp, 'pair', sha, 'L.json'))]);
    const t0 = Date.now();
    const cut = await run(slow, 'cut', ['--probe-clock', 'emulated', '--kill-after', '1']);
    cases.push(['a probe on the emulated clock that the census cut at its kill timer leaves no record — unmeasured, never a boot failure', cut === 0 && Date.now() - t0 < 15000 && !existsSync(join(tmp, 'cut', sha, 'A.json'))]);
    rmSync(tmp, { recursive: true, force: true });
  }
  const bad = cases.filter(([, ok]) => !ok);
  for (const [name] of bad) console.error(`selftest FAIL: ${name}`);
  console.log(`selftest: ${cases.length - bad.length}/${cases.length}`);
  process.exit(bad.length ? 1 : 0);
}

if (cmd === 'run') {
  if (!opt.bin || opt.dirs.length === 0) {
    console.error('run needs --bin <wie_validate> and at least one corpus dir');
    process.exit(2);
  }
  await hostLock(LOCK);
  const pop = population(opt.dirs);
  // A second `run` into the same --out (another corpus slice) adds to the population, never replaces it.
  const prev = read(join(out, 'population.json'));
  const known = new Set(pop.titles.map((t) => t.sha));
  const all = [...pop.titles, ...(prev?.titles ?? []).filter((t) => !known.has(t.sha))].sort((a, b) => a.sha.localeCompare(b.sha));
  writeFileSync(join(out, 'population.json'), JSON.stringify({ ...pop, titles: all, dirs: [...new Set([...(prev?.dirs ?? []), ...opt.dirs.map((d) => resolve(d))])] }));
  console.error(`population: ${pop.files} files -> ${pop.titles.length} unique · excluded dirs ${JSON.stringify(pop.excluded)} · jobs ${opt.jobs}`);
  // `--beside`: [out dir, binary] twice — the same run by both, started together.
  const sides = [[out, opt.bin], ...(opt.beside ? [[resolve(opt['beside-out']), opt.beside]] : [])];
  for (const [o] of sides.slice(1)) (mkdirSync(o, { recursive: true }), writeFileSync(join(o, 'population.json'), JSON.stringify({ ...pop, titles: all })));
  const each = (f) => (t) => Promise.all(sides.map(([o, bin]) => f(t, o, bin)));
  if (!opt.only || opt.only === 'probe') await pool(pop.titles, opt.jobs, each((t, o, bin) => probe(t, join(o, t.sha), bin)));
  if (more) moreRemain();
  if (starved) console.error(`★${starved} probes starved (deadline, < 100 ticks, 0 paints) or cut at the kill timer on the emulated clock — not recorded; run again when the host is quieter`);
  if (opt.only === 'progress') {
    // Targets: playable, or limited with a clean longplay — the titles a player can get into.
    const list = titleList();
    const cand = pop.titles.filter((t) => {
      if (list && !list.has(t.sha.slice(0, 12))) return false;
      const j = judge(t.sha);
      return j && j.ax.boot === 'ok' && j.ax.render === 'ok' && (j.ax.longplay === 'ok' || opt.gate === 'probes');
    });
    // Longest budgets first, so a 60-minute run does not start last and set the wall time alone; equal budgets in
    // the order --titles lists them — the caller's turn order, so a call cut short drops the rows that were owed last.
    const spec = (t) => list?.get(t.sha.slice(0, 12)) ?? {};
    const turn = new Map([...(list?.keys() ?? [])].map((s, i) => [s, i]));
    cand.sort((a, b) => (spec(b).secs ?? opt.progress) - (spec(a).secs ?? opt.progress) || (turn.get(a.sha.slice(0, 12)) ?? 0) - (turn.get(b.sha.slice(0, 12)) ?? 0));
    console.error(`progress: ${cand.length} titles × ${opt.progress}s default (as ${opt.as ?? 'P'})`);
    await pool(cand, opt.jobs, (t) => progress(t, spec(t)));
  } else if (opt.only === 'speed') {
    const slow = pop.titles.filter((t) => {
      const j = judge(t.sha);
      return j && j.ax.render === 'ok' && j.ax.speed === 'n/a' && j.ratio !== null;
    });
    console.error(`speed: ${slow.length} titles below 0.9, re-measured at --jobs ${opt.jobs}`);
    await pool(slow, opt.jobs, speed);
  } else if (opt.only !== 'probe' && opt.only !== 'progress') {
    const list = titleList();
    // Owed by a side whose own probes took input: with --beside the two binaries may differ on exactly that.
    const owed = (t, o) => {
      const j = judge(t.sha, o);
      return j && j.ax.input === 'ok' && j.ax.longplay === 'n/a';
    };
    const cand = pop.titles.filter((t) => (!list || list.has(t.sha.slice(0, 12))) && sides.some(([o]) => owed(t, o)));
    console.error(`longplay: ${cand.length} candidates × ${opt.long}s`);
    await pool(cand, opt.jobs, each((t, o, bin) => owed(t, o) && longplay(t, list?.get(t.sha.slice(0, 12)) ?? {}, join(o, t.sha), bin)));
  }
  if (more) moreRemain();
} else if (MAIN) {
  const pop = read(join(out, 'population.json'));
  const prs = opt.prs ? read(resolve(opt.prs)) : [];
  const extra = opt.changes ? read(resolve(opt.changes)) : {};
  const entries = [];
  const rows = [['sha256', 'platform', 'model', 'title', 'status', 'boot', 'render', 'input', 'longplay', 'sound', 'speed', 'progress', 'ratio', 'browser', 'paints', 'distinct', 'novel', 'base_distinct', 'audio', 'still', 'p_stall', 'p_distinct', 'p2_stall', 'p_policy', 'p_escapes', 'p_save', 'reasonA', 'reasonL', 'reasonP', 'load1']];
  const clusters = new Map();
  for (const t of pop.titles) {
    const j = judge(t.sha);
    if (!j) continue;
    const title = displayTitle(t.path);
    const platform = j.A.platform && j.A.platform !== 'unknown' ? j.A.platform.toUpperCase() : sniffPlatform(t.path);
    const net = netWall(netConnects(j.A, join(out, t.sha, 'A.stderr'))) ? NET_KO : (HAND_WALL[t.sha.slice(0, 12)] ?? null);
    // A locked file says only that: the other lines would read as «not fixed yet». Its status is never
    // better than not-yet — a check that paints its refusal box would otherwise read as playable.
    const lock = lockVerdict(lockOf(t.path), [j.A, j.B]);
    const st = lock ? 'not-yet' : net && status(j.ax) === 'playable' ? 'limited' : status(j.ax);
    const issues = knownIssues(j.ax, st, t.sha.slice(0, 12), lock, net);
    const tips = lock || net ? [] : (HAND_TIP[t.sha.slice(0, 12)] ?? []);
    const changes = prs
      .filter((pr) => names(pr.title, title) && !otherCarrier(pr.title, platform))
      .map((pr) => ({ date: pr.mergedAt.slice(0, 10), enginePin: pr.mergeCommit?.oid ?? null, summary_ko: summaryKo(pr.title), pr: pr.number }));
    changes.push(...(extra[t.sha] ?? []));
    changes.sort((a, b) => b.date.localeCompare(a.date));
    entries.push({
      sha256: t.sha,
      platform,
      model: j.A.lgt_compile_model ?? null,
      title,
      status: st,
      ...(lock ? { locked: lock } : {}), // the verdict as a code — the sentence below says the same to the player (public-data contract §1)
      axes: j.ax,
      knownIssues_ko: issues,
      ...(tips.length ? { playTips_ko: tips } : {}),
      changes: changes.map(({ date, enginePin, summary_ko }) => ({ date, enginePin, summary_ko })),
    });
    rows.push([
      t.sha,
      platform,
      j.A.lgt_compile_model ?? '',
      title,
      st,
      ...Object.values(j.ax),
      j.ratio?.toFixed(3) ?? '',
      j.br.map((x) => x.toFixed(3)).join('/'),
      j.A.paints,
      j.A.distinct_colors,
      j.novel,
      j.baselineDistinct,
      j.A.audio ? `${j.A.audio.plays}/${j.A.audio.wave_events}w/${j.A.audio.midi_events}m` : '',
      j.L ? maxRun(j.L.shots) : '',
      j.P ? progressCurve(j.P).stall : '',
      j.P ? progressCurve(j.P).distinct : '',
      j.P2 ? progressCurve(j.P2).stall : '',
      j.P?.policy ?? (j.P ? 'v1' : ''),
      j.P?.stall_escapes ?? '',
      saveOf(j.P),
      j.A.reason,
      j.L?.reason ?? '',
      j.P?.reason ?? '',
      (j.S ?? j.A).load1?.toFixed(0),
    ]);
    // A title joins ONE playability cluster — its first failing axis — plus sound/speed ones.
    const first = ['boot', 'render', 'input', 'longplay'].find((a) => !['ok', 'n/a'].includes(j.ax[a]));
    for (const [axis, v] of Object.entries(j.ax)) {
      if (['ok', 'n/a'].includes(v) || (axis !== first && !['sound', 'speed', 'progress'].includes(axis))) continue;
      const died = axis === 'longplay' && j.L && j.L.result !== 'FAIL' && guestDied(j.L, join(out, t.sha, 'L.stderr'));
      const src = axis === 'progress' ? j.P : axis === 'longplay' && (j.L?.result === 'FAIL' || died) ? j.L : j.A;
      const stem = src === j.P ? 'P' : src === j.L ? 'L' : 'A';
      const reason = died ? `guest thread died: ${uncaughtOf(readFileSync(join(out, t.sha, 'L.stderr'), 'latin1')) ?? ''}` : src.reason;
      const wall = axis === 'longplay' && v === 'short' ? shortWall(j.L, j.B) : wallOf(reason, join(out, t.sha, `${stem}.stderr`));
      const key = `${axis}:${v}\t${axis === 'sound' || axis === 'speed' || axis === 'input' || (axis === 'progress' && v === 'stuck') ? '' : wall}`;
      if (!clusters.has(key)) clusters.set(key, []);
      clusters.get(key).push(`${t.sha.slice(0, 12)}(${platform.toLowerCase()})`);
    }
  }
  const count = (k) => entries.reduce((m, e) => ((m[e[k]] = (m[e[k]] ?? 0) + 1), m), {});
  writeFileSync(join(out, 'census.tsv'), rows.map((r) => r.map((c) => String(c ?? '').replace(/\s+/g, ' ')).join('\t')).join('\n') + '\n');
  const compat = { schema: 1, generatedAt: new Date().toISOString(), enginePin: opt.pin ?? null, entries };
  writeFileSync(opt.compat ? resolve(opt.compat) : join(out, 'compat.json'), JSON.stringify(compat, null, 1));
  const axes = ['boot', 'render', 'input', 'longplay', 'sound', 'speed', 'progress'];
  const md = [
    `# playability census — pin ${opt.pin ?? '?'} · ${entries.length} titles`,
    '',
    `population: ${pop.files} files -> ${pop.titles.length} unique · excluded dirs ${JSON.stringify(pop.excluded)}`,
    `status: ${JSON.stringify(count('status'))}`,
    '',
    '| axis | ' + ['ok', 'n/a', 'fail', 'uniform', 'none', 'error', 'short', 'stall', 'silent', 'slow', 'stuck'].join(' | ') + ' |',
    '|---|' + '---|'.repeat(11),
    ...axes.map((a) => {
      const c = entries.reduce((m, e) => ((m[e.axes[a]] = (m[e.axes[a]] ?? 0) + 1), m), {});
      return `| ${a} | ` + ['ok', 'n/a', 'fail', 'uniform', 'none', 'error', 'short', 'stall', 'silent', 'slow', 'stuck'].map((k) => c[k] ?? '').join(' | ') + ' |';
    }),
    '',
    '## clusters (first wall, by title count)',
    '',
    '| n | axis | first wall | titles (sha12) |',
    '|---|---|---|---|',
    ...[...clusters]
      .sort((a, b) => b[1].length - a[1].length)
      .map(([k, v]) => {
        const [axis, wall] = k.split('\t');
        return `| ${v.length} | ${axis} | ${wall.replace(/\|/g, '\\|')} | ${v.join(' ')} |`;
      }),
  ];
  writeFileSync(join(out, 'clusters.md'), md.join('\n') + '\n');
  console.log(`${entries.length} entries · ${JSON.stringify(count('status'))}`);
}
