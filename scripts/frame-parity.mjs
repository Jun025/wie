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
// Two A runs are a small sample of what one build paints: a title with two timings shows A = A and B ≠ A one
// time in four with nothing changed. So a mismatch is read like a smoke_gate FAIL — run it again:
// `--retry N` repeats the three runs up to N more times, and each round's B is judged against every A list
// so far. A round that lands in what A painted ends it (the row says which round); a mismatch that stays is
// B painting, N + 1 times running, a frame no A run painted before the place any two A runs part.
//
// Usage (three validators at once = the sweep cap of 3; do not raise it):
//   node scripts/frame-parity.mjs run --a <wie_validate A> --b <wie_validate B> --out <dir> [--frames 12]
//        [--timeout 8] [--budget <s>] [--retry <n>] [--recheck] <corpus dir>...
//        exit 3 = budget spent, more remain: run again. --recheck = only the titles whose row is alike,
//        mismatch or error (their new row replaces the old one in the report)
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

/**
 * The verdict for one title from its three frame lists (null = that run gave no JSON line).
 * `earlier`: the A lists of the rounds before this one (--retry) — B may equal any of them, or paint only their frames.
 */
export function verdict(a1, a2, b, earlier = []) {
  if (!a1 || !a2 || !b) return 'error';
  if (!a1.length && !a2.length) return b.length ? 'mismatch' : 'nopaint';
  const eq = (x, y) => x.length === y.length && x.every((h, i) => h === y[i]);
  if ([a1, a2, ...earlier].some((a) => eq(b, a))) return 'same';
  const painted = new Set([a1, a2, ...earlier].flat());
  if (b.length && b.every((h) => painted.has(h))) return 'subset';
  // a list cut short by the deadline is a prefix of the other: that is not parting
  const parted = (x, y) => (commonPrefix(x, y) === Math.min(x.length, y.length) ? Infinity : commonPrefix(x, y));
  // B went on past where both A runs stopped: it agrees with each as far as that one goes
  if (parted(b, a1) === Infinity && parted(b, a2) === Infinity) return 'subset';
  // where A parts from itself is the earliest any two A lists part — over every round, not this one's pair alone:
  // a title that showed two openings in round 1 has not become stable because round 4's two runs happened to agree
  const as = [a1, a2, ...earlier];
  const own = Math.min(...as.flatMap((x, i) => as.slice(i + 1).map((y) => parted(x, y))));
  return Math.max(...as.map((a) => parted(b, a))) >= own && own !== Infinity ? 'alike' : 'mismatch';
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
        // a line with no list is a run that ended before its screen existed (a file that does not load): it painted nothing
        resolve({ platform: line.platform, result: line.result, paints: line.paints, frames: line.frame_hashes ?? [] });
      } catch {
        resolve({ platform: '?', result: 'NOLINE', paints: 0, frames: null });
      }
    });
    child.on('error', () => resolve({ platform: '?', result: 'NOSPAWN', paints: 0, frames: null }));
  });
}

// One row a title: a later row (a --recheck) replaces the earlier one.
const rowsOf = (out) => {
  const last = new Map();
  if (existsSync(join(out, 'rows.jsonl'))) {
    for (const l of readFileSync(join(out, 'rows.jsonl'), 'utf8').split('\n').filter(Boolean)) {
      const row = JSON.parse(l);
      last.set(row.sha12, row);
    }
  }
  return [...last.values()];
};

function args(argv) {
  const o = { frames: 12, timeout: 8, budget: Infinity, retry: 0, recheck: false, dirs: [] };
  for (let i = 0; i < argv.length; i++) {
    const m = /^--(a|b|out|frames|timeout|budget|retry)$/.exec(argv[i]);
    if (m) o[m[1]] = ['frames', 'timeout', 'budget', 'retry'].includes(m[1]) ? Number(argv[++i]) : argv[++i];
    else if (argv[i] === '--recheck') o.recheck = true;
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
  const before = new Map(rowsOf(o.out).map((r) => [r.sha12, r]));
  const open = (r) => ['alike', 'mismatch', 'error'].includes(r.verdict);
  // a title rechecked with these retries is done: asking again is a new command (more retries), not a loop
  const todo = titles(o.dirs).filter((t) => {
    const row = before.get(t.sha12);
    return o.recheck ? row && open(row) && !(row.rechecked >= o.retry) : !row;
  });
  const started = Date.now();
  for (const [i, t] of todo.entries()) {
    if ((Date.now() - started) / 1000 > o.budget) {
      console.error(`frame-parity: budget spent — ${todo.length - i} title(s) remain`);
      return 3;
    }
    const earlier = [];
    let row;
    for (let round = 1; round <= 1 + o.retry; round++) {
      const [a1, a2, b] = await Promise.all([o.a, o.a, o.b].map((bin) => validate(bin, t.path, o.frames, o.timeout)));
      row = { sha12: t.sha12, platform: a1.platform, verdict: verdict(a1.frames, a2.frames, b.frames, earlier), round, a1, a2, b };
      if (!open(row)) break;
      earlier.push(...[a1.frames, a2.frames].filter(Boolean));
    }
    if (o.recheck) row.rechecked = o.retry;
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
  const retried = rows.filter((r) => r.round > 1 && !['alike', 'mismatch', 'error'].includes(r.verdict)).length;
  console.log(`FRAME_PARITY titles=${rows.length} compared=${compared} mismatch=${count('mismatch')} error=${count('error')} settled_on_a_retry=${retried}`);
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
    ['a retry: B is a list an earlier A round gave', verdict(f('abc'), f('abc'), f('abX'), [f('abX')]), 'same'],
    ['a retry: B paints only frames the A rounds painted', verdict(f('abc'), f('abc'), f('aXc'), [f('abX')]), 'subset'],
    ['a retry: a new frame where the A rounds part from each other too', verdict(f('abc'), f('abc'), f('abY'), [f('abX')]), 'alike'],
    ['a retry: a new frame before any A round parts from another', verdict(f('abc'), f('abc'), f('aYc'), [f('abX')]), 'mismatch'],
    ['a retry: A parted from itself at 0 in an earlier round — this round agreeing does not make B a mismatch', verdict(f('abc'), f('abc'), f('Zbc'), [f('Xbc')]), 'alike'],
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
