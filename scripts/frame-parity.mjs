#!/usr/bin/env node
// Frame parity: does build B paint what build A paints, title by title, over a local corpus?
//
// ★LOCAL ONLY, zero CI callers, like smoke_gate.sh: the corpus is git-ignored game bytes (Constraint 9).
// Rows carry a title's sha12 and platform, never its name or path; keep --out OUTSIDE the repo anyway.
//
// A title runs three times at the same moment — A, A again, B — each with `wie_validate --frame-hashes N`
// (the first N frames that differ from the frame before, as `<w>x<h>:<fnv1a64>`). The validator runs on the
// wall clock, so a title that animates by time gives two lists from one build; the second A is that control.
//
//   same      B's list is one of A's two lists
//   subset    every frame of B is a frame one of the A runs painted (the same pictures, cut at another moment),
//             or B's list only goes on past where both A runs stopped
//   alike     B parts from A no earlier than A parts from itself (a time-animated title: nothing more can be said)
//   mismatch  B parts from both A runs before they part from each other — and paints a frame neither painted
//   nopaint   neither A run painted (nothing to compare; B painting anyway is a mismatch)
//
// Usage (three validators at once = the sweep cap of 3; do not raise it):
//   node scripts/frame-parity.mjs run --a <wie_validate A> --b <wie_validate B> --out <dir> [--frames 12]
//        [--timeout 8] [--budget <s>] <corpus dir>...      exit 3 = budget spent, more remain: run again
//   node scripts/frame-parity.mjs report --out <dir>        exit 0 no mismatch · 1 mismatch · 2 nothing compared
//   node scripts/frame-parity.mjs selftest
// A sweep is a «long pool» job: one `build-slot run --long -- node scripts/frame-parity.mjs run --budget 900 …`
// per lease, repeated while it exits 3 (CLAUDE.md «측정 스윕»). `WIE_AOT=off` runs KTF/LGT on the interpreter,
// which is the engine the browser ships and needs no per-binary AOT cache.

import { spawn } from 'node:child_process';
import { createHash } from 'node:crypto';
import { appendFileSync, existsSync, mkdirSync, readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';

const commonPrefix = (x, y) => {
  let n = 0;
  while (n < x.length && n < y.length && x[n] === y[n]) n++;
  return n;
};

/** The verdict for one title from its three frame lists (null = that run gave no JSON line). */
export function verdict(a1, a2, b) {
  if (!a1 || !a2 || !b) return 'error';
  if (!a1.length && !a2.length) return b.length ? 'mismatch' : 'nopaint';
  const eq = (x, y) => x.length === y.length && x.every((h, i) => h === y[i]);
  if (eq(b, a1) || eq(b, a2)) return 'same';
  const painted = new Set([...a1, ...a2]);
  if (b.length && b.every((h) => painted.has(h))) return 'subset';
  // a list cut short by the deadline is a prefix of the other: that is not parting
  const parted = (x, y) => (commonPrefix(x, y) === Math.min(x.length, y.length) ? Infinity : commonPrefix(x, y));
  // B went on past where both A runs stopped: it agrees with each as far as that one goes
  if (parted(b, a1) === Infinity && parted(b, a2) === Infinity) return 'subset';
  return Math.max(parted(b, a1), parted(b, a2)) >= parted(a1, a2) && parted(a1, a2) !== Infinity ? 'alike' : 'mismatch';
}

function titles(dirs) {
  const seen = new Map();
  const walk = (d) => {
    for (const e of readdirSync(d, { withFileTypes: true }).sort((x, y) => (x.name < y.name ? -1 : 1))) {
      const p = join(d, e.name);
      if (e.isDirectory()) walk(p);
      else if (/\.(zip|jar)$/i.test(e.name)) {
        const sha12 = createHash('sha256').update(readFileSync(p)).digest('hex').slice(0, 12);
        if (!seen.has(sha12)) seen.set(sha12, p);
      }
    }
  };
  dirs.filter(existsSync).forEach(walk);
  return [...seen].map(([sha12, path]) => ({ sha12, path }));
}

function validate(bin, path, frames, timeout) {
  return new Promise((resolve) => {
    const child = spawn(bin, ['--timeout', String(timeout), '--frame-hashes', String(frames), path], { stdio: ['ignore', 'pipe', 'ignore'] });
    let out = '';
    // the validator bounds itself; this only covers one that hangs outside its own loop
    const guard = setTimeout(() => child.kill('SIGKILL'), (timeout + 60) * 1000);
    child.stdout.on('data', (d) => (out += d));
    child.on('close', () => {
      clearTimeout(guard);
      try {
        const line = JSON.parse(out.trim().split('\n').pop());
        resolve({ platform: line.platform, result: line.result, paints: line.paints, frames: line.frame_hashes ?? null });
      } catch {
        resolve({ platform: '?', result: 'NOLINE', paints: 0, frames: null });
      }
    });
    child.on('error', () => resolve({ platform: '?', result: 'NOSPAWN', paints: 0, frames: null }));
  });
}

const rowsOf = (out) =>
  existsSync(join(out, 'rows.jsonl'))
    ? readFileSync(join(out, 'rows.jsonl'), 'utf8').split('\n').filter(Boolean).map((l) => JSON.parse(l))
    : [];

function args(argv) {
  const o = { frames: 12, timeout: 8, budget: Infinity, dirs: [] };
  for (let i = 0; i < argv.length; i++) {
    const m = /^--(a|b|out|frames|timeout|budget)$/.exec(argv[i]);
    if (m) o[m[1]] = ['frames', 'timeout', 'budget'].includes(m[1]) ? Number(argv[++i]) : argv[++i];
    else o.dirs.push(argv[i]);
  }
  return o;
}

async function run(o) {
  if (!o.a || !o.b || !o.out || !o.dirs.length) {
    console.error('run needs --a <wie_validate> --b <wie_validate> --out <dir> and at least one corpus dir');
    return 2;
  }
  mkdirSync(o.out, { recursive: true });
  const done = new Set(rowsOf(o.out).map((r) => r.sha12));
  const todo = titles(o.dirs).filter((t) => !done.has(t.sha12));
  const started = Date.now();
  for (const [i, t] of todo.entries()) {
    if ((Date.now() - started) / 1000 > o.budget) {
      console.error(`frame-parity: budget spent — ${todo.length - i} title(s) remain`);
      return 3;
    }
    const [a1, a2, b] = await Promise.all([o.a, o.a, o.b].map((bin) => validate(bin, t.path, o.frames, o.timeout)));
    const row = { sha12: t.sha12, platform: a1.platform, verdict: verdict(a1.frames, a2.frames, b.frames), a1, a2, b };
    appendFileSync(join(o.out, 'rows.jsonl'), JSON.stringify(row) + '\n');
  }
  return 0;
}

function report(o) {
  const rows = rowsOf(o.out);
  const by = {};
  for (const r of rows) ((by[r.platform] ??= {})[r.verdict] = (by[r.platform][r.verdict] ?? 0) + 1);
  const kinds = ['same', 'subset', 'alike', 'mismatch', 'nopaint', 'error'];
  console.log(`| platform | titles | ${kinds.join(' | ')} |`);
  console.log(`|---|---:|${kinds.map(() => '---:').join('|')}|`);
  for (const [p, v] of Object.entries(by).sort()) {
    console.log(`| ${p} | ${Object.values(v).reduce((x, y) => x + y, 0)} | ${kinds.map((k) => v[k] ?? 0).join(' | ')} |`);
  }
  const count = (k) => rows.filter((r) => r.verdict === k).length;
  console.log(`| all | ${rows.length} | ${kinds.map(count).join(' | ')} |`);
  for (const r of rows.filter((x) => x.verdict === 'mismatch' || x.verdict === 'error')) {
    console.log(`${r.verdict} ${r.sha12} ${r.platform} a1=${r.a1.frames?.[0] ?? '-'} b=${r.b.frames?.[0] ?? '-'} results=${r.a1.result}/${r.a2.result}/${r.b.result}`);
  }
  const compared = rows.length - count('nopaint') - count('error');
  console.log(`FRAME_PARITY titles=${rows.length} compared=${compared} mismatch=${count('mismatch')} error=${count('error')}`);
  if (!compared) return 2;
  return count('mismatch') ? 1 : 0;
}

function selftest() {
  const f = (s) => s.split('');
  const cases = [
    ['same as the first A', verdict(f('abc'), f('abd'), f('abc')), 'same'],
    ['same as the second A', verdict(f('abc'), f('abd'), f('abd')), 'same'],
    ['A cut at another moment', verdict(f('abcd'), f('abcd'), f('abd')), 'subset'],
    ['a stable title that B paints differently', verdict(f('abc'), f('abc'), f('abX')), 'mismatch'],
    ['another size from the first frame (every hash carries it)', verdict(f('abc'), f('abc'), f('XYZ')), 'mismatch'],
    ['A parts from itself at 2, B from A at 2', verdict(f('abc'), f('abd'), f('abX')), 'alike'],
    ['A parts from itself at 2, B from A at 1', verdict(f('abc'), f('abd'), f('aXY')), 'mismatch'],
    ['a shorter A is a prefix, not a parting: B must not differ', verdict(f('ab'), f('abc'), f('abX')), 'mismatch'],
    ['B went one frame past both A runs', verdict(f('ab'), f('abc'), f('abcd')), 'subset'],
    ['nobody painted', verdict([], [], []), 'nopaint'],
    ['only B painted', verdict([], [], f('a')), 'mismatch'],
    ['B gave no line', verdict(f('a'), f('a'), null), 'error'],
  ];
  let bad = 0;
  for (const [name, got, want] of cases) {
    if (got !== want) bad++;
    console.log(`${got === want ? 'ok  ' : 'FAIL'} ${name}: ${got}${got === want ? '' : ` (want ${want})`}`);
  }
  console.log(`frame-parity selftest: ${cases.length - bad}/${cases.length}`);
  return bad ? 1 : 0;
}

const [cmd, ...rest] = process.argv.slice(2);
if (cmd === 'run') process.exit(await run(args(rest)));
else if (cmd === 'report') process.exit(report(args(rest)));
else if (cmd === 'selftest') process.exit(selftest());
else {
  console.error('usage: frame-parity.mjs run|report|selftest — see the header');
  process.exit(2);
}
