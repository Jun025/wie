#!/usr/bin/env node
// Does one key script reach the same screen every time it is replayed on this host? The measurement
// behind `wie_validate --emulated-clock` (docs/report/0734), kept so the answer can be asked again.
//
// Local only: it runs game files (Constraint 9). Frames and result lines go to <out dir>, which must
// be outside the repo; a title is named by its sha256's first 12 in everything written and printed.
//
//   node scripts/key-replay-stability.mjs run <out dir> --game <game file>=<keys file> [--game …]
//        [--games <file of such lines>] [--runs 5] [--jobs 3] [--load N] [--emulated-clock]
//        [--bin target/release/wie_validate] [-- <wie_validate args …>]
//       every game × run from the start, the interpreter (`WIE_AOT=off`), at most 3 at a time. Writes
//       <out dir>/<sha12>-<run>.png (the last frame) and results.json. `--load N` keeps N `yes`
//       processes running beside the runs. They and the validators go down with the tool, however
//       it ends: on INT · TERM · HUP it kills them itself, and a guard process that outlives it
//       kills them when the tool is gone without a word (SIGKILL · a crash) — and removes the one
//       scratch directory this run made in the temp directory, no other run's. The guard is told
//       of each process as it is started, and the one the tool was starting as it died — whose pid
//       nobody was told — it finds by that directory's path, which each of them is handed as an
//       argument: so this holds while the tool is still starting them. Any process that carries
//       that path in its arguments goes down with them, started by this tool or not (a `tail -f`
//       on a file in it); the six random characters of its name keep that from being a chance.
//       A SIGKILL sent to the whole process group takes the guard too, and leaves that directory.
//       What follows `--` goes to wie_validate as written (e.g. --clock-step-us 20).
//       Wrap one call in one lease: `build-slot run --long -- node scripts/key-replay-stability.mjs run …`.
//   node scripts/key-replay-stability.mjs table <out dir> [<out dir> …]
//       one row per game × directory. `same screen` counts the runs whose last frame is the FIRST
//       directory's usual one — fewer than 8 cells apart on the census's 16×16 luminance grid, its
//       «another screen» rule; `same pixels` is the largest group of byte-identical last frames.
//   node scripts/key-replay-stability.mjs selftest      no game file
import { spawn, spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, realpathSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { cpus, loadavg, tmpdir } from 'node:os';
import { extname, join, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

import { insideRepo } from './intake-verify.mjs';
import { fingerprint, NO_TICK_CAP, validate } from './playability-census.mjs';

const ROOT = resolve(fileURLToPath(new URL('..', import.meta.url)));
const SELF = fileURLToPath(import.meta.url);
const sha256 = (buf) => createHash('sha256').update(buf).digest('hex');
const apart = (a, b) => a.filter((v, k) => Math.abs(v - b[k]) > 32).length;
const ANOTHER_SCREEN = 8;

// The script's own length in seconds: boot + 0.3 + every gap + 1, as `plan_schedule` counts it.
const scriptSecs = (text) =>
  2.5 + 0.3 + 1 + text.split('\n').flatMap((l) => l.split('#')[0].split(/\s+/).filter(Boolean)).reduce((s, k) => s + Number(k.split(':')[1] ?? 0.6), 0);

// The frame most runs ended on: the member with the most others inside the «same screen» distance.
export function usual(fps) {
  const near = (f) => fps.filter((g) => apart(f, g) < ANOTHER_SCREEN).length;
  return fps.reduce((best, f) => (near(f) > near(best) ? f : best), fps[0]);
}
export const sameScreen = (fps, ref) => fps.filter((f) => apart(f, ref) < ANOTHER_SCREEN).length;
export const largestGroup = (keys) => Math.max(0, ...Object.values(keys.reduce((n, k) => ({ ...n, [k]: (n[k] ?? 0) + 1 }), {})));

// Signals are for the tool: the guard ends when its stdin does, and not before. A line that is a
// JSON string is the tool's scratch directory — the one it made, and the only thing the guard
// removes. JSON, so that a path with a line break in it is still one line; and a path whose last
// name is not `wie-key-replay-` + mkdtemp's six is not looked for and not removed, whatever sent it.
// Every process the tool starts carries that path in its arguments, so `pgrep -f` (pids only) finds
// the one whose pid the tool never lived to tell — a tool killed inside a spawn left that one behind
// (docs/report/0736). `pgrep` reads a pattern, so the path goes to it with its regex characters
// escaped (docs/report/0739). Runs under `node -e`: nothing outside its body is there.
function guardBody() {
  const live = new Set();
  let rest = '';
  let dir = null;
  for (const s of ['SIGINT', 'SIGTERM', 'SIGHUP']) process.on(s, () => {});
  const line = (l) => {
    if (l[0] === '-') live.delete(Number(l.slice(1)));
    else if (Number(l) > 0) live.add(Number(l));
    else if (l[0] === '"') {
      try {
        const d = JSON.parse(l);
        if (/^\/[^]*\/wie-key-replay-\w{6}$/.test(d)) dir = d;
      } catch {
        // not a path this tool wrote
      }
    }
  };
  process.stdin.on('data', (b) => {
    const ls = (rest + b).split('\n');
    rest = ls.pop();
    ls.forEach(line);
  });
  process.stdin.on('end', () => {
    const found = dir ? require('node:child_process').spawnSync('pgrep', ['-f', dir.replace(/[\\^$.*+?()[{|]/g, '\\$&')], { encoding: 'utf8' }).stdout : '';
    for (const p of (found ?? '').split('\n').filter(Boolean)) live.add(Number(p));
    for (const p of live) {
      try {
        process.kill(p, 'SIGKILL');
      } catch {
        // already gone
      }
    }
    if (dir) require('node:fs').rmSync(dir, { recursive: true, force: true });
  });
}
const GUARD = `(${guardBody})()`;

const idleTimes = () => cpus().reduce((s, c) => ({ idle: s.idle + c.times.idle, all: s.all + Object.values(c.times).reduce((a, b) => a + b, 0) }), { idle: 0, all: 0 });

async function run(out, o) {
  if (insideRepo(out)) throw new Error('the out dir holds frames of game files: put it outside the repo');
  mkdirSync(out, { recursive: true });
  // The guard: told each pid this tool starts (`<pid>`) and each that ended (`-<pid>`), it kills the
  // ones still listed when its stdin closes — which is this tool ending, however it ends.
  const guard = spawn(process.execPath, ['-e', GUARD], { stdio: ['pipe', 'ignore', 'ignore'] });
  guard.stdin.on('error', () => {}); // a guard that is gone is no reason to lose the runs
  const kids = new Set();
  let scratch = null;
  // Its own children first, the guard last: a tool killed on the way still has the guard.
  const down = () => {
    for (const p of kids) p.kill('SIGKILL');
    kids.clear();
    if (scratch) rmSync(scratch, { recursive: true, force: true });
    guard.kill('SIGKILL');
  };
  // Before anything is started: a signal that comes while the `yes` are being started finds this,
  // not the default action — and the guard hears of each one as it starts, not of all at the end.
  for (const sig of ['SIGINT', 'SIGTERM', 'SIGHUP']) process.on(sig, () => (down(), process.exit(130)));
  scratch = mkdtempSync(join(tmpdir(), 'wie-key-replay-'));
  guard.stdin.write(`${JSON.stringify(scratch)}\n`);
  const watch = (p) => {
    kids.add(p);
    guard.stdin.write(`${p.pid}\n`);
    p.on('close', () => kids.delete(p) && guard.stdin.write(`-${p.pid}\n`));
  };
  const yes = Array.from({ length: o.load }, () => {
    const p = spawn('yes', [scratch], { stdio: 'ignore' }); // what it repeats is its mark: the guard finds it by this
    watch(p);
    return p;
  });
  const rows = [];
  const before = idleTimes();
  const load1 = [loadavg()[0]];
  try {
    const games = o.games.map((g) => {
      const [file, keys] = [g.slice(0, g.lastIndexOf('=')), g.slice(g.lastIndexOf('=') + 1)];
      const sha12 = sha256(readFileSync(file)).slice(0, 12);
      const link = join(scratch, sha12 + extname(file).toLowerCase());
      if (!existsSync(link)) symlinkSync(realpathSync(file), link); // frames and the result line carry the sha, not the title
      return { sha12, link, keys: resolve(keys), secs: scriptSecs(readFileSync(keys, 'utf8')) };
    });
    // Runs interleaved across games, so one game's five do not share one load minute.
    const todo = Array.from({ length: o.runs }, (_, i) => games.map((g) => ({ ...g, i }))).flat();
    const worker = async () => {
      for (let t; (t = todo.shift()); ) {
        const png = join(out, `${t.sha12}-${t.i}.png`);
        rmSync(png, { force: true });
        const started = Date.now();
        // An emulated second is not a wall second: under load it has run 1/3 to 4 times as long.
        const r = await validate(
          ['--inject', '--keys', t.keys, ...NO_TICK_CAP, ...(o.emulated ? ['--emulated-clock'] : []), ...o.rest, '--screenshot', png, t.link],
          o.emulated ? t.secs * 10 + 300 : t.secs + 120,
          join(out, `${t.sha12}-${t.i}.stderr`),
          o.bin,
          watch,
        );
        rows.push({ sha12: t.sha12, i: t.i, result: r.result, stop: r.stop ?? null, input_steps: r.input_steps ?? null, input_steps_total: r.input_steps_total ?? null, paints: r.paints ?? 0, emulated_ms: r.emulated_ms ?? null, wall_secs: Math.round((Date.now() - started) / 100) / 10, script_secs: Math.round(t.secs), pixels: existsSync(png) ? sha256(readFileSync(png)).slice(0, 16) : null });
      }
    };
    await Promise.all(Array.from({ length: Math.min(3, o.jobs) }, worker));
  } finally {
    down();
  }
  load1.push(loadavg()[0]);
  const after = idleTimes();
  const res = { clock: o.emulated ? 'emulated' : 'wall', yes: o.load, yes_pids: yes.map((p) => p.pid), load1, idle_pct: Math.round(((after.idle - before.idle) / (after.all - before.all)) * 1000) / 10, rows: rows.sort((a, b) => a.sha12.localeCompare(b.sha12) || a.i - b.i) };
  writeFileSync(join(out, 'results.json'), JSON.stringify(res, null, 1) + '\n');
  console.log(`key-replay-stability run: ${rows.length} runs · clock ${res.clock} · yes ${o.load} · load1 ${load1.map((l) => l.toFixed(0)).join('→')} · idle ${res.idle_pct}% -> results.json`);
}

function table(dirs) {
  const sets = dirs.map((d) => ({ d, res: JSON.parse(readFileSync(join(d, 'results.json'), 'utf8')) }));
  const fp = (d, r) => (existsSync(join(d, `${r.sha12}-${r.i}.png`)) ? fingerprint(readFileSync(join(d, `${r.sha12}-${r.i}.png`))) : null);
  const med = (xs) => xs.sort((a, b) => a - b)[xs.length >> 1];
  console.log('| game | clock | yes | idle % | load1 | same screen | same pixels | keys in | result | wall s (median) |');
  console.log('|---|---|---|---|---|---|---|---|---|---|');
  for (const sha12 of [...new Set(sets[0].res.rows.map((r) => r.sha12))]) {
    let ref = null;
    for (const { d, res } of sets) {
      const rows = res.rows.filter((r) => r.sha12 === sha12);
      const fps = rows.map((r) => fp(d, r)).filter(Boolean);
      ref ??= fps.length ? usual(fps) : null;
      const keys = rows.map((r) => `${r.input_steps}/${r.input_steps_total}`);
      const count = (xs) => [...new Set(xs)].map((x) => `${x}×${xs.filter((y) => y === x).length}`).join(' ');
      console.log(`| ${sha12} | ${res.clock} | ${res.yes} | ${res.idle_pct} | ${res.load1.map((l) => l.toFixed(0)).join('→')} | ${ref ? sameScreen(fps, ref) : 0}/${rows.length} | ${largestGroup(rows.map((r) => r.pixels).filter(Boolean))}/${rows.length} | ${count(keys)} | ${count(rows.map((r) => r.result))} | ${med(rows.map((r) => r.wall_secs))} |`);
    }
  }
}

// The tool itself under a signal, beside two `yes` and a validator that never ends — or, with no
// signal, one that ends in 2 s and lets the tool end by itself: what it had started, and what of
// that is still there once the tool is gone (5 s is given). Only pids seen starting under this
// call's own tool are looked at, and put down at the end. The tool's temp directory is one of this
// call's own, where another run's scratch directory already lies: `scratch_left` is what the tool
// left there of its own, `other_kept` whether the other one is as it was. With `odd`, that temp
// directory's own name holds a line break, `+` and `(`, and what comes before the line break is the
// path of a directory that has nothing to do with the tool, held as an argument by a process that
// has nothing to do with it either: `bystander_kept` is whether both are as they were.
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const holding = (path) => spawn('perl', ['-e', 'sleep 600', '--', path], { stdio: 'ignore' });
const up = (p) => p.exitCode === null && p.signalCode === null;
function startTool(tmp, name, { secs, load, env = {}, detached = false, odd = false }) {
  const fake = join(tmp, `ends-in-${secs}.sh`);
  writeFileSync(fake, `#!/bin/sh\nexec perl -e 'sleep ${secs}' -- "$@"\n`, { mode: 0o755 }); // its arguments kept, as wie_validate's are
  writeFileSync(join(tmp, 'g.zip'), 'not a game — the fake binary never opens it');
  writeFileSync(join(tmp, 'k.keys'), 'WAIT:1\n');
  const base = mkdtempSync(join(tmp, 'tmpdir-'));
  const temp = odd ? join(base, 'cut\nmore+(x') : base;
  mkdirSync(join(temp, 'wie-key-replay-older'), { recursive: true });
  let bystander = null;
  if (odd) {
    mkdirSync(join(base, 'cut'));
    writeFileSync(join(base, 'cut', 'kept'), '');
    bystander = holding(join(base, 'cut', 'kept'));
  }
  writeFileSync(join(temp, 'wie-key-replay-older', 'kept'), '');
  const out = join(tmp, `out-${name}`);
  const tool = spawn(process.execPath, [SELF, 'run', out, '--game', `${join(tmp, 'g.zip')}=${join(tmp, 'k.keys')}`, '--runs', '1', '--load', String(load), '--bin', fake], { stdio: 'ignore', detached, env: { ...process.env, ...env, TMPDIR: temp } });
  const scratch = () => readdirSync(temp).filter((n) => n !== 'wie-key-replay-older').length;
  const bystanderKept = () => existsSync(join(base, 'cut', 'kept')) && up(bystander);
  return { tool, out, gone: new Promise((r) => tool.on('close', r)), scratch, otherKept: () => existsSync(join(temp, 'wie-key-replay-older', 'kept')), bystander, bystanderKept };
}
export async function leftAfter(signal, tmp, odd = false) {
  const { tool, out, gone, scratch, otherKept, bystander, bystanderKept } = startTool(tmp, `${signal}${odd ? '-odd' : ''}`, { secs: signal ? 600 : 2, load: 2, odd });
  const comm = (pid) => spawnSync('ps', ['-o', 'comm=', '-p', String(pid)], { encoding: 'utf8' }).stdout.trim().split('/').pop();
  const alive = (k) => comm(k.pid) === k.comm;
  let kids = [];
  for (let i = 0; i < 100 && !(kids.filter((k) => k.comm === 'yes').length === 2 && kids.some((k) => k.comm === 'perl')); i++) {
    await sleep(100);
    kids = spawnSync('pgrep', ['-P', String(tool.pid)], { encoding: 'utf8' }).stdout.split('\n').filter(Boolean).map((pid) => ({ pid: Number(pid), comm: comm(pid) }));
  }
  if (signal) tool.kill(signal);
  const rc = await gone;
  for (let i = 0; i < 50 && (kids.some(alive) || scratch()); i++) await sleep(100);
  const left = kids.filter(alive);
  for (const k of left) process.kill(k.pid, 'SIGKILL');
  await sleep(300); // a bystander that was killed is seen as killed only once this loop has turned
  const bystander_kept = odd ? bystanderKept() : null;
  bystander?.kill('SIGKILL');
  const count = (ks, c) => ks.filter((k) => k.comm === c).length;
  return { signal, odd, bystander_kept, rc, results: existsSync(join(out, 'results.json')), yes: count(kids, 'yes'), validators: count(kids, 'perl'), yes_left: count(left, 'yes'), validators_left: count(left, 'perl'), others_left: left.length - count(left, 'yes') - count(left, 'perl'), scratch_left: scratch(), other_kept: otherKept() };
}
// The tool signalled `ms` after it was started — while it is still starting what it starts — in a
// process group of its own: how many of that group are still there once the tool is gone (5 s is
// given; the guard is one of them until it has done its work), and what the tool left in its temp
// directory. `yes` is a stand-in here that burns no CPU, so `load` can be wide.
export async function leftEarly(signal, ms, tmp, load = 30) {
  mkdirSync(join(tmp, 'bin'), { recursive: true });
  writeFileSync(join(tmp, 'bin', 'yes'), `#!/bin/sh\nexec perl -e 'sleep 600' -- "$@"\n`, { mode: 0o755 });
  const { tool, gone, scratch } = startTool(tmp, `${signal}-${ms}`, { secs: 600, load, env: { PATH: `${join(tmp, 'bin')}:${process.env.PATH}` }, detached: true });
  const group = () => spawnSync('pgrep', ['-g', String(tool.pid)], { encoding: 'utf8' }).stdout.split('\n').filter(Boolean).map(Number);
  await sleep(ms);
  tool.kill(signal);
  await gone;
  for (let i = 0; i < 50 && (group().length || scratch()); i++) await sleep(100);
  const left = group();
  for (const pid of left) {
    try {
      process.kill(pid, 'SIGKILL');
    } catch {
      // gone between the two looks
    }
  }
  return { signal, ms, left: left.length, scratch_left: scratch() };
}

// The guard by itself, told of no pid at all: of a scratch directory whose path holds `+` · `.` · `(`
// and a line break, then of two paths that are not a scratch directory of this tool's — one as
// JSON, one as a bare line. Three processes it was never told of each hold one path as an argument:
// the scratch directory's (`untold` — that one goes), one that the same characters read as a
// pattern would take for it (`near`), and the path that is no scratch directory (`other`).
export async function guardAlone(tmp) {
  const [dir, near, other] = [join(tmp, 'a+.(b\nc', 'wie-key-replay-abc123'), join(tmp, 'aaX(b\nc', 'wie-key-replay-abc123'), join(tmp, 'not-a-scratch')];
  for (const d of [dir, near, other]) mkdirSync(d, { recursive: true });
  const [untold, nearby, bystander] = [dir, near, other].map(holding);
  const untoldGone = new Promise((r) => untold.on('exit', r));
  const guard = spawn(process.execPath, ['-e', GUARD], { stdio: ['pipe', 'ignore', 'ignore'] });
  guard.stdin.end(`${JSON.stringify(dir)}\n${JSON.stringify(other)}\n${other}\n`);
  await new Promise((r) => guard.on('close', r));
  await Promise.race([untoldGone, sleep(5000)]);
  await sleep(300); // the two that are to stay: one that was killed is seen as killed only once this loop has turned
  const res = { untold_down: untold.signalCode === 'SIGKILL', near_up: up(nearby), other_up: up(bystander), scratch_gone: !existsSync(dir), near_kept: existsSync(near), other_kept: existsSync(other) };
  for (const p of [untold, nearby, bystander]) p.kill('SIGKILL');
  return res;
}

const EARLY_MS = [40, 80, 120, 160, 200, 240, 300, 360, 420, 500, 580, 650];
async function selftest() {
  const tmp = mkdtempSync(join(tmpdir(), 'wie-key-replay-selftest-'));
  const inRepo = join('target', `key-replay-selftest-${process.pid}`); // git-ignored, and still inside the tree
  let signals, early, refused, odd, alone;
  try {
    signals = [];
    for (const sig of ['SIGTERM', 'SIGINT', 'SIGHUP', 'SIGKILL', null]) signals.push(await leftAfter(sig, tmp));
    early = [];
    for (const sig of ['SIGKILL', 'SIGHUP']) for (const ms of EARLY_MS) early.push(await leftEarly(sig, ms, tmp));
    odd = await leftAfter('SIGKILL', tmp, true);
    alone = await guardAlone(tmp);
    symlinkSync(ROOT, join(tmp, 'into-repo'));
    refused = await run(join(tmp, 'into-repo', inRepo), { load: 0, runs: 0, jobs: 1, games: [], rest: [] }).then(() => false, () => true);
    refused &&= !existsSync(join(ROOT, inRepo));
  } finally {
    rmSync(tmp, { recursive: true, force: true });
    rmSync(join(ROOT, inRepo), { recursive: true, force: true });
  }
  const flat = (v) => Array(256).fill(v);
  const moved = (n) => flat(0).map((v, k) => (k < n ? 200 : v)); // n cells apart from flat(0)
  const cases = [
    ['the usual frame is the one most runs ended near', sameScreen([moved(40), flat(0), moved(3), moved(5), moved(90)], usual([moved(40), flat(0), moved(3), moved(5), moved(90)])) === 3],
    ['seven cells apart is the same screen, eight is another', sameScreen([moved(7), moved(8), flat(0)], flat(0)) === 2],
    ['byte-identical frames are counted as their largest group', largestGroup(['a', 'b', 'a', 'a', 'c']) === 3 && largestGroup([]) === 0],
    ['a script is as long as its gaps, plus boot and tail', Math.abs(scriptSecs('WAIT:6 OK:3 # note\nOK\n') - 13.4) < 1e-9],
    ['a tool ended by TERM · INT · HUP · KILL leaves none of its `yes` and no validator behind', signals.every((s) => s.yes === 2 && s.validators === 1 && s.yes_left + s.validators_left + s.others_left === 0), JSON.stringify(signals)],
    ['one ended by KILL · HUP while it is still starting them (30 `yes`, the signal 40 to 650 ms after its start) leaves none either', early.length === 2 * EARLY_MS.length && early.every((e) => e.left === 0), JSON.stringify(early.filter((e) => e.left))],
    ['however it ended, its scratch directory is gone from the temp directory — and another run’s, already there, is as it was', [...signals, ...early].every((s) => s.scratch_left === 0) && signals.every((s) => s.other_kept), JSON.stringify([...signals, ...early].filter((s) => s.scratch_left))],
    ['one ended by KILL under a temp directory named with a line break, `+` and `(` leaves none of its own and no scratch directory — and the directory and the process at the path before the line break are as they were', odd.yes === 2 && odd.validators === 1 && odd.yes_left + odd.validators_left + odd.others_left === 0 && odd.scratch_left === 0 && odd.other_kept && odd.bystander_kept, JSON.stringify(odd)],
    ['the guard finds a process it was never told of by a path that holds `+` · `.` · `(` and a line break, takes no other path for it, and leaves alone a path that is not `wie-key-replay-` + six', Object.values(alone).every(Boolean), JSON.stringify(alone)],
    ['one that ends by itself does too, with rc 0 and its results written', signals.at(-1).rc === 0 && signals.at(-1).results && signals.slice(0, 4).every((s) => !s.results)],
    ['an out dir that is a link into the repo is refused, and nothing is made there', refused],
  ];
  const bad = cases.filter(([, ok]) => !ok);
  for (const [name, , more] of bad) console.error(`selftest FAIL: ${name}${more ? ` — ${more}` : ''}`);
  console.log(`key-replay-stability selftest: ${cases.length - bad.length}/${cases.length}`);
  return bad.length ? 1 : 0;
}

if (process.argv[1] && import.meta.url === pathToFileURL(realpathSync(process.argv[1])).href) {
  const [cmd, ...all] = process.argv.slice(2);
  const cut = all.indexOf('--');
  const rest = cut < 0 ? all : all.slice(0, cut);
  const o = { runs: 5, jobs: 3, load: 0, emulated: false, bin: join(ROOT, 'target/release/wie_validate'), games: [], dirs: [], rest: cut < 0 ? [] : all.slice(cut + 1) };
  for (let i = 0; i < rest.length; i++) {
    const a = rest[i];
    if (a === '--emulated-clock') o.emulated = true;
    else if (a === '--game') o.games.push(rest[++i]);
    else if (a === '--games') o.games.push(...readFileSync(rest[++i], 'utf8').split('\n').filter(Boolean));
    else if (['--runs', '--jobs', '--load'].includes(a)) o[a.slice(2)] = Number(rest[++i]);
    else if (a === '--bin') o.bin = resolve(rest[++i]);
    else if (a.startsWith('--')) o.dirs.length = 9; // not a flag of this tool: the usage line
    else o.dirs.push(resolve(a));
  }
  if (cmd === 'selftest') process.exit(await selftest());
  else if (cmd === 'run' && o.dirs.length === 1 && o.games.length) await run(o.dirs[0], o);
  else if (cmd === 'table' && o.dirs.length) table(o.dirs);
  else {
    console.error('usage: key-replay-stability.mjs run <out dir> --game <file>=<keys> … [--games <file>] | table <out dir> … | selftest  (see the header)');
    process.exit(2);
  }
}
