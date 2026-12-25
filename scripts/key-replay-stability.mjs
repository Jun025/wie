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
//       processes running beside the runs and takes them down when it ends, however it ends.
//       What follows `--` goes to wie_validate as written (e.g. --clock-step-us 20).
//       Wrap one call in one lease: `build-slot run --long -- node scripts/key-replay-stability.mjs run …`.
//   node scripts/key-replay-stability.mjs table <out dir> [<out dir> …]
//       one row per game × directory. `same screen` counts the runs whose last frame is the FIRST
//       directory's usual one — fewer than 8 cells apart on the census's 16×16 luminance grid, its
//       «another screen» rule; `same pixels` is the largest group of byte-identical last frames.
//   node scripts/key-replay-stability.mjs selftest      no game file
import { spawn } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, mkdtempSync, readFileSync, realpathSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { cpus, loadavg, tmpdir } from 'node:os';
import { extname, join, relative, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

import { fingerprint, NO_TICK_CAP, validate } from './playability-census.mjs';

const ROOT = resolve(fileURLToPath(new URL('..', import.meta.url)));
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

const idleTimes = () => cpus().reduce((s, c) => ({ idle: s.idle + c.times.idle, all: s.all + Object.values(c.times).reduce((a, b) => a + b, 0) }), { idle: 0, all: 0 });

async function run(out, o) {
  if (!relative(ROOT, out).startsWith('..')) throw new Error('the out dir holds frames of game files: put it outside the repo');
  mkdirSync(out, { recursive: true });
  const scratch = mkdtempSync(join(tmpdir(), 'wie-key-replay-'));
  const yes = Array.from({ length: o.load }, () => spawn('yes', { stdio: 'ignore' }));
  const down = () => yes.forEach((p) => p.kill('SIGKILL'));
  for (const sig of ['SIGINT', 'SIGTERM']) process.on(sig, () => (down(), process.exit(130)));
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
        );
        rows.push({ sha12: t.sha12, i: t.i, result: r.result, stop: r.stop ?? null, input_steps: r.input_steps ?? null, input_steps_total: r.input_steps_total ?? null, paints: r.paints ?? 0, emulated_ms: r.emulated_ms ?? null, wall_secs: Math.round((Date.now() - started) / 100) / 10, script_secs: Math.round(t.secs), pixels: existsSync(png) ? sha256(readFileSync(png)).slice(0, 16) : null });
      }
    };
    await Promise.all(Array.from({ length: Math.min(3, o.jobs) }, worker));
  } finally {
    down();
    rmSync(scratch, { recursive: true, force: true });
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

function selftest() {
  const flat = (v) => Array(256).fill(v);
  const moved = (n) => flat(0).map((v, k) => (k < n ? 200 : v)); // n cells apart from flat(0)
  const cases = [
    ['the usual frame is the one most runs ended near', sameScreen([moved(40), flat(0), moved(3), moved(5), moved(90)], usual([moved(40), flat(0), moved(3), moved(5), moved(90)])) === 3],
    ['seven cells apart is the same screen, eight is another', sameScreen([moved(7), moved(8), flat(0)], flat(0)) === 2],
    ['byte-identical frames are counted as their largest group', largestGroup(['a', 'b', 'a', 'a', 'c']) === 3 && largestGroup([]) === 0],
    ['a script is as long as its gaps, plus boot and tail', Math.abs(scriptSecs('WAIT:6 OK:3 # note\nOK\n') - 13.4) < 1e-9],
  ];
  const bad = cases.filter(([, ok]) => !ok);
  for (const [name] of bad) console.error(`selftest FAIL: ${name}`);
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
  if (cmd === 'selftest') process.exit(selftest());
  else if (cmd === 'run' && o.dirs.length === 1 && o.games.length) await run(o.dirs[0], o);
  else if (cmd === 'table' && o.dirs.length) table(o.dirs);
  else {
    console.error('usage: key-replay-stability.mjs run <out dir> --game <file>=<keys> … [--games <file>] | table <out dir> … | selftest  (see the header)');
    process.exit(2);
  }
}
