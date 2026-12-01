#!/usr/bin/env node
// EXPERIMENT (fpperf E2 — lives on the experiment branch only): interpreter against the browser ARM AOT, one build.
// ★LOCAL ONLY — game bytes (Constraint 9); games are printed as sha12.
//
//   node scripts/aot-probe.mjs [--secs 30] [--browser chromium|webkit] [--hash <n>] [--no-keys] --wasm <build dir> <game>...
//
// Per game the two arms (`interp` = flag off, `aot` = `globalThis.__wie_aot = true`) run AT THE SAME TIME, each in
// its own browser. One JSON line per arm:
//   paints · ticks · busyPct      as audio-probe.mjs (putImageData calls · tick() calls · wall share inside tick()).
//   cpuMs                         main-thread CPU ms over the run (CDP Performance `TaskDuration`, thread ticks; Chromium).
//   firstPaintMs                  `new WieEmulator` → first paint.
//   aot                           what the executor logged: per module regions · bytes · translate / compile+warm ms,
//                                 `readyMs` (construction → last module ready), and executor calls by exit.
//   wasmMem · rssMb               engine wasm memory at the end · renderer processes' RSS (ps).
//   frames                        with --hash n: the first n DISTINCT frame hashes, in order (no keys are sent).
import { createHash } from 'node:crypto';
import { execFileSync } from 'node:child_process';
import { createServer } from 'node:http';
import { readFileSync } from 'node:fs';
import { loadavg } from 'node:os';
import { extname, join, resolve } from 'node:path';
import { chromium, webkit } from 'playwright';

const args = process.argv.slice(2);
const take = (flag, dflt) => (args.includes(flag) ? args.splice(args.indexOf(flag), 2)[1] : dflt);
const has = (flag) => (args.includes(flag) ? (args.splice(args.indexOf(flag), 1), true) : false);
const secs = Number(take('--secs', 30));
const browserName = take('--browser', 'chromium');
const hashN = Number(take('--hash', 0));
const noKeys = has('--no-keys') || hashN > 0;
const arms = take('--arms', 'interp,aot').split(',');
const dir = resolve(take('--wasm', 'web/src/wasm'));
const games = args.map((g) => resolve(g));
if (!games.length) throw new Error('no game file given');
const KEYS = 'OK OK LEFT_SOFT_KEY NUM5 DOWN OK DOWN OK UP OK LEFT OK RIGHT OK NUM5 LEFT_SOFT_KEY RIGHT_SOFT_KEY DOWN DOWN OK UP OK STAR HASH NUM1 OK OK'.split(' ');

const server = createServer((req, res) => {
  const m = /^\/b\/(wie_web\.js|wie_web_bg\.wasm)$/.exec(req.url);
  if (req.url === '/') return res.writeHead(200, { 'content-type': 'text/html' }).end('<!doctype html><canvas id="c"></canvas>');
  if (/^\/game\/\d+$/.test(req.url) && games[req.url.slice(6)]) return res.writeHead(200).end(readFileSync(games[req.url.slice(6)]));
  if (!m) return res.writeHead(404).end();
  res.writeHead(200, { 'content-type': m[1].endsWith('.js') ? 'text/javascript' : 'application/wasm', 'cache-control': 'no-store' }).end(readFileSync(join(dir, m[1])));
});
await new Promise((r) => server.listen(0, '127.0.0.1', r));
const base = `http://127.0.0.1:${server.address().port}`;

const boot = async ({ j, ext, aot, hashN }) => {
  const mod = await import('/b/wie_web.js');
  const wasm = await mod.default({ module_or_path: '/b/wie_web_bg.wasm' });
  mod.init?.();
  if (aot) globalThis.__wie_aot = true;
  const bytes = new Uint8Array(await (await fetch(`/game/${j}`)).arrayBuffer());
  const p = (globalThis.probe = { mod, wasm, paints: 0, first: null, frames: [], last: null, ticks: 0, busy: 0, error: null });
  const put = CanvasRenderingContext2D.prototype.putImageData;
  CanvasRenderingContext2D.prototype.putImageData = function (image, ...rest) {
    p.paints++;
    p.first ??= performance.now();
    if (p.frames.length < hashN) {
      let h = 0x811c9dc5;
      const d = new Uint32Array(image.data.buffer, image.data.byteOffset, image.data.length >> 2);
      for (let i = 0; i < d.length; i++) h = Math.imul(h ^ d[i], 0x01000193);
      h = (h >>> 0).toString(16).padStart(8, '0');
      if (h !== p.last) p.frames.push((p.last = h));
    }
    return put.call(this, image, ...rest);
  };
  p.t0 = performance.now();
  p.emu = new mod.WieEmulator(`game${ext}`, bytes, document.getElementById('c'), undefined, undefined, 240, 320);
};
const run = async ({ secs, keys }) => {
  const p = globalThis.probe;
  const start = performance.now();
  let [nextKey, k] = [start + 2000, 0];
  while (performance.now() - start < secs * 1000) {
    const t = performance.now();
    try {
      p.emu.tick();
    } catch (e) {
      p.error = String(e).slice(0, 200);
      break;
    }
    p.busy += performance.now() - t;
    p.ticks++;
    if (p.emu.has_exited()) break;
    if (keys && t >= nextKey) {
      const key = keys[k++ % keys.length];
      p.emu.key_down(key);
      setTimeout(() => p.emu.key_up(key), 100);
      nextKey += 700;
    }
    await new Promise((r) => requestAnimationFrame(r));
  }
  const elapsed = performance.now() - start;
  const stats = globalThis.__wie_aot_stats ?? [];
  const modules = [];
  let cur = {};
  for (const [key, value] of stats) {
    cur[key] = Math.round(value);
    if (key === 'compile_warm_ms') modules.push(cur), (cur = {}); // the last entry prepare_module logs
  }
  const counts = p.mod.aot_counts?.() ?? null;
  return {
    paints: p.paints,
    ticks: p.ticks,
    busyPct: +((p.busy * 100) / elapsed).toFixed(1),
    firstPaintMs: p.first === null ? null : Math.round(p.first - p.t0),
    wasmMem: p.wasm.memory.buffer.byteLength,
    aot: modules.length || (counts && counts[0]) ? { modules: modules.length, first: modules[0] ?? null, regions: modules.reduce((a, m) => a + m.regions, 0), bytes: modules.reduce((a, m) => a + m.bytes, 0), translateMs: modules.reduce((a, m) => a + m.translate_ms, 0), compileWarmMs: modules.reduce((a, m) => a + m.compile_warm_ms, 0), wasmCompileMs: modules.reduce((a, m) => a + (m.wasm_compile_ms ?? 0), 0), calls: counts && { executes: counts[0], dispatch: counts[1], end: counts[2], interpretOne: counts[3], guestFault: counts[4], nullReads: counts[5] } } : null,
    frames: p.frames,
    error: p.error,
  };
};

const one = async (j, arm) => {
  const browser = await (browserName === 'webkit' ? webkit : chromium).launch();
  try {
    const page = await browser.newPage();
    const errors = [];
    page.on('pageerror', (e) => errors.push(String(e).slice(0, 160)));
    await page.goto(base);
    let cpu = async () => null;
    let rss = () => null;
    if (browserName === 'chromium') {
      const cdp = await page.context().newCDPSession(page);
      await cdp.send('Performance.enable', { timeDomain: 'threadTicks' });
      cpu = async () => (await cdp.send('Performance.getMetrics')).metrics.find((m) => m.name === 'TaskDuration').value * 1000;
      const bcdp = await browser.newBrowserCDPSession();
      rss = async () => {
        const { processInfo } = await bcdp.send('SystemInfo.getProcessInfo');
        const pids = processInfo.filter((x) => x.type === 'renderer').map((x) => x.id);
        return pids.reduce((a, pid) => a + Number(execFileSync('ps', ['-o', 'rss=', '-p', String(pid)]).toString().trim() || 0), 0) / 1024;
      };
    }
    await page.evaluate(boot, { j, ext: extname(games[j]), aot: arm === 'aot', hashN });
    const c0 = await cpu();
    const r = await page.evaluate(run, { secs, keys: noKeys ? null : KEYS });
    const c1 = await cpu();
    return { ...r, cpuMs: c0 === null ? null : Math.round(c1 - c0), rssMb: Math.round((await rss()) ?? 0) || null, pageErrors: errors.length ? errors.slice(0, 2) : undefined };
  } catch (e) {
    return { error: String(e).slice(0, 200) };
  } finally {
    await browser.close();
  }
};

for (let j = 0; j < games.length; j++) {
  const sha12 = createHash('sha256').update(readFileSync(games[j])).digest('hex').slice(0, 12);
  const results = await Promise.all(arms.map((arm) => one(j, arm)));
  results.forEach((r, i) => console.log(JSON.stringify({ sample: sha12, arm: arms[i], browser: browserName, secs, load1: +loadavg()[0].toFixed(1), ...r })));
}
server.close();
