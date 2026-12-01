#!/usr/bin/env node
// What the save export costs the page. The shell polls `has_saves()` + `export_saves()` every 2 s while a game runs
// and hashes the bytes; this times the engine's half at three store sizes, and — when the build has it — the
// `saves_generation()` poll that replaces an unchanged export. No game file: the store is filled with `import_saves`
// of a synthetic blob on the committed `test_data/helloworld_ktf.zip` instance. Local tool, zero callers.
//
//   node scripts/save-export-probe.mjs [--reps <n>] <build dir>...     (a dir holding wie_web.js + wie_web_bg.wasm)
//
// Per build × store size (4 KB · 400 KB · 4 MB of 4 KB records in one database), in a fresh Chromium each rep:
//   export µs    CPU µs of one `export_saves()` — the page's main thread, CDP `Performance` metrics in thread ticks
//                (`TaskDuration`), over a loop long enough that the call around it is noise. CPU, not the wall clock.
//   poll30 µs    CPU µs of 30 × (`has_saves()` + `export_saves()`): one minute of the shell's poll with nothing saved.
//   gen30 µs     CPU µs of 30 × `saves_generation()` (builds that have it; `–` otherwise).
//   grow B       how far the wasm memory grew across the first export of that size (the export's own peak).
//   bytes        length of the exported blob; `same` = export → import → export gave the same bytes.
// Builds run back to back inside one rep (order rotated) and every row prints load1. Median over the reps.
//
//   node scripts/save-export-probe.mjs --game <file> [--game <file>…] [--secs <n>] [--poll-ms <n>] <build dir>
//
// ★LOCAL ONLY with --game (game bytes — Constraint 9; printed as sha12). Plays each file on the build (the default
// key cycle of audio-probe.mjs, 3 browsers at a time) and polls like the shell: `saves_generation()`, `has_saves()`,
// `export_saves()`. Per game: polls · changed (the bytes or has_saves differ from the last poll) · moved (the
// generation differs) · MISSED (changed with the generation unmoved — must be 0, exit 1 otherwise). moved − changed
// is what the shell would still export for nothing; polls − moved is what it can skip.
import { createHash } from 'node:crypto';
import { createServer } from 'node:http';
import { readFileSync } from 'node:fs';
import { loadavg } from 'node:os';
import { dirname, extname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from 'playwright';

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const args = process.argv.slice(2);
const num = (flag, dflt) => (args.includes(flag) ? Number(args.splice(args.indexOf(flag), 2)[1]) : dflt);
const reps = num('--reps', 5);
const secs = num('--secs', 60);
const pollMs = num('--poll-ms', 2000);
const games = [];
while (args.includes('--game')) games.push(resolve(args.splice(args.indexOf('--game'), 2)[1]));
const dirs = (args.length ? args : [join(ROOT, 'web/src/wasm')]).map((d) => resolve(d));
const FIXTURE = 'helloworld_ktf.zip';
const SIZES = [4 << 10, 400 << 10, 4 << 20];

const server = createServer((req, res) => {
  const m = /^\/(\d+)\/(wie_web\.js|wie_web_bg\.wasm)$/.exec(req.url);
  if (req.url === '/') return res.writeHead(200, { 'content-type': 'text/html' }).end('<!doctype html><canvas id="c"></canvas>');
  if (/^\/game\/\d+$/.test(req.url) && games[req.url.slice(6)]) return res.writeHead(200, { 'content-type': 'application/octet-stream' }).end(readFileSync(games[req.url.slice(6)]));
  if (req.url === '/fixture') return res.writeHead(200, { 'content-type': 'application/octet-stream' }).end(readFileSync(join(ROOT, 'test_data', FIXTURE)));
  if (!m || !dirs[m[1]]) return res.writeHead(404).end();
  res.writeHead(200, { 'content-type': m[2].endsWith('.js') ? 'text/javascript' : 'application/wasm', 'cache-control': 'no-store' });
  res.end(readFileSync(join(dirs[m[1]], m[2])));
});
await new Promise((r) => server.listen(0, '127.0.0.1', r));
const base = `http://127.0.0.1:${server.address().port}`;

// In the page. `step` is one of the timed loops; everything it needs was set up by `boot`.
const boot = async ({ i, fixture }) => {
  const mod = await import(`/${i}/wie_web.js`);
  const wasm = await mod.default({ module_or_path: `/${i}/wie_web_bg.wasm` });
  mod.init?.();
  const bytes = new Uint8Array(await (await fetch('/fixture')).arrayBuffer());
  const emu = new mod.WieEmulator(fixture, bytes, document.getElementById('c'), undefined, undefined, 240, 320);
  // WIESAV01: u32 dbs · per db: str app, str name, u32 records, per record: u32 id, bytes · u32 files (0 here).
  const blob = (size) => {
    const enc = new TextEncoder();
    const [app, name] = [enc.encode('probe'), enc.encode('save')];
    const n = size / 4096;
    const out = new Uint8Array(8 + 4 + 4 + app.length + 4 + name.length + 4 + n * (8 + 4096) + 4);
    const v = new DataView(out.buffer);
    let p = 0;
    out.set(enc.encode('WIESAV01'), p), (p += 8);
    v.setUint32(p, 1, true), (p += 4);
    for (const s of [app, name]) v.setUint32(p, s.length, true), (p += 4), out.set(s, p), (p += s.length);
    v.setUint32(p, n, true), (p += 4);
    for (let id = 1; id <= n; id++) {
      v.setUint32(p, id, true), v.setUint32(p + 4, 4096, true), (p += 8);
      for (let k = 0; k < 4096; k += 4) v.setUint32(p + k, (id * 2654435761 + k) >>> 0, true);
      p += 4096;
    }
    return out;
  };
  globalThis.probe = {
    load(size) {
      if (!emu.import_saves(blob(size))) throw new Error('import_saves refused the synthetic blob');
      const before = wasm.memory.buffer.byteLength;
      const first = emu.export_saves();
      const grow = wasm.memory.buffer.byteLength - before;
      emu.import_saves(first);
      const again = emu.export_saves();
      return { bytes: first.length, grow, same: first.length === again.length && first.every((b, k) => b === again[k]) };
    },
    exports(n) {
      let sum = 0;
      for (let k = 0; k < n; k++) sum += emu.export_saves().length;
      return sum;
    },
    poll(n) {
      let sum = 0;
      for (let k = 0; k < n; k++) if (emu.has_saves()) sum += emu.export_saves().length;
      return sum;
    },
    hasGen: typeof emu.saves_generation === 'function',
    gen(n) {
      let sum = 0;
      for (let k = 0; k < n; k++) sum += emu.saves_generation();
      return sum;
    },
  };
  return globalThis.probe.hasGen;
};

const one = async (i) => {
  const browser = await chromium.launch();
  try {
    const page = await browser.newPage();
    await page.goto(base);
    const cdp = await page.context().newCDPSession(page);
    await cdp.send('Performance.enable', { timeDomain: 'threadTicks' });
    const cpu = async () => (await cdp.send('Performance.getMetrics')).metrics.find((m) => m.name === 'TaskDuration').value * 1e6;
    // CPU µs of `fn(n)` in the page, less what an empty call costs.
    const timed = async (fn, n) => {
      const t0 = await cpu();
      await page.evaluate(([fn, n]) => globalThis.probe[fn](n), [fn, n]);
      const t1 = await cpu();
      await page.evaluate(() => 0);
      return t1 - t0 - ((await cpu()) - t1);
    };
    const hasGen = await page.evaluate(boot, { i, fixture: FIXTURE });
    const rows = [];
    for (const size of SIZES) {
      const info = await page.evaluate((size) => globalThis.probe.load(size), size);
      const n = Math.max(30, Math.round((64 << 20) / size)); // ~64 MB exported per timed loop
      await timed('exports', 3);
      const exportUs = (await timed('exports', n)) / n;
      const poll30 = [];
      for (let k = 0; k < 5; k++) poll30.push(await timed('poll', 30));
      const gen30 = hasGen ? (await timed('gen', 30000)) / 1000 : null;
      rows.push({ size, ...info, exportUs, poll30: poll30.sort((a, b) => a - b)[2], gen30, load1: loadavg()[0] });
    }
    return rows;
  } finally {
    await browser.close();
  }
};

// In the page: one real game, polled the way the shell polls it.
const play = async ({ j, ext, secs, pollMs, keys }) => {
  const mod = await import('/0/wie_web.js');
  await mod.default({ module_or_path: '/0/wie_web_bg.wasm' });
  mod.init?.();
  const bytes = new Uint8Array(await (await fetch(`/game/${j}`)).arrayBuffer());
  const emu = new mod.WieEmulator(`game${ext}`, bytes, document.getElementById('c'), undefined, undefined, 240, 320);
  const look = () => ({ gen: emu.saves_generation(), has: emu.has_saves(), blob: emu.export_saves() });
  const out = { polls: 0, changed: 0, moved: 0, missed: 0, bytes: 0, error: null };
  let last = look();
  const start = performance.now();
  let [nextPoll, nextKey, k] = [start + pollMs, start + 2000, 0];
  while (performance.now() - start < secs * 1000) {
    const now = performance.now();
    try {
      emu.tick();
    } catch (e) {
      out.error = String(e).slice(0, 80);
      break;
    }
    if (emu.has_exited()) break;
    if (now >= nextKey) {
      const key = keys[k++ % keys.length];
      emu.key_down(key);
      setTimeout(() => emu.key_up(key), 100);
      nextKey += 700;
    }
    if (now >= nextPoll) {
      nextPoll += pollMs;
      const cur = look();
      const changed = cur.has !== last.has || cur.blob.length !== last.blob.length || cur.blob.some((b, n) => b !== last.blob[n]);
      out.polls++;
      out.changed += changed;
      out.moved += cur.gen !== last.gen;
      out.missed += changed && cur.gen === last.gen;
      last = cur;
    }
    await new Promise((r) => requestAnimationFrame(r));
  }
  out.bytes = emu.export_saves().length;
  return out;
};
if (games.length) {
  const KEYS = 'OK OK LEFT_SOFT_KEY NUM5 DOWN OK DOWN OK UP OK LEFT OK RIGHT OK NUM5 LEFT_SOFT_KEY RIGHT_SOFT_KEY DOWN DOWN OK UP OK STAR HASH NUM1 OK OK'.split(' ');
  const results = [];
  const queue = games.map((file, j) => ({ file, j }));
  const worker = async () => {
    for (let job; (job = queue.shift()); ) {
      const browser = await chromium.launch();
      try {
        const page = await browser.newPage();
        await page.goto(base);
        const r = await page.evaluate(play, { j: job.j, ext: extname(job.file), secs, pollMs, keys: KEYS }).catch((e) => ({ error: String(e).slice(0, 80) }));
        results[job.j] = { sha12: createHash('sha256').update(readFileSync(job.file)).digest('hex').slice(0, 12), ...r, load1: loadavg()[0] };
      } finally {
        await browser.close();
      }
    }
  };
  await Promise.all([worker(), worker(), worker()]);
  server.close();
  console.log(`secs=${secs} poll=${pollMs}ms build=${dirs[0]}`);
  console.log('sha12          polls  changed  moved  MISSED  save bytes  load1  error');
  for (const r of results)
    console.log(`${r.sha12}  ${String(r.polls ?? '–').padStart(5)}  ${String(r.changed ?? '–').padStart(7)}  ${String(r.moved ?? '–').padStart(5)}  ${String(r.missed ?? '–').padStart(6)}  ${String(r.bytes ?? '–').padStart(10)}  ${r.load1.toFixed(1).padStart(5)}  ${r.error ?? ''}`);
  process.exit(results.some((r) => r.missed) ? 1 : 0);
}

const median = (a) => [...a].sort((x, y) => x - y)[Math.floor(a.length / 2)];
const all = dirs.map(() => SIZES.map(() => []));
for (let rep = 0; rep < reps; rep++) {
  for (let k = 0; k < dirs.length; k++) {
    const i = (k + rep) % dirs.length;
    (await one(i)).forEach((row, s) => all[i][s].push(row));
  }
  console.error(`rep ${rep + 1}/${reps} load1=${loadavg()[0].toFixed(1)}`);
}
server.close();
const us = (v) => (v === null ? '–' : v.toFixed(v < 100 ? 1 : 0)).padStart(9);
console.log(`reps=${reps}  CPU µs (main thread, median)   load1 per row = median over its reps`);
console.log('    store    bytes out   export µs  poll30 µs   gen30 µs     grow B  same  load1  build');
dirs.forEach((dir, i) =>
  SIZES.forEach((size, s) => {
    const r = all[i][s];
    const gen = r[0].gen30 === null ? null : median(r.map((x) => x.gen30));
    console.log(
      `${String(size).padStart(9)} ${String(r[0].bytes).padStart(12)}  ${us(median(r.map((x) => x.exportUs)))}  ${us(median(r.map((x) => x.poll30)))}  ${us(gen)} ${String(median(r.map((x) => x.grow))).padStart(10)}  ${r.every((x) => x.same) ? 'yes ' : 'NO  '} ${median(r.map((x) => x.load1)).toFixed(1).padStart(5)}  ${dir}`,
    );
  }),
);
if (all.flat(2).some((x) => !x.same)) process.exit(1);
