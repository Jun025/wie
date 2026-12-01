#!/usr/bin/env node
// How long a browser takes to turn the engine artifact into a running module. No game file: it only compiles and
// instantiates, so nothing here is game bytes. Local tool, zero callers (wall-clock numbers mean nothing on a CI VM).
//
//   node scripts/wasm-compile-probe.mjs [--reps <n>] [--browser chromium,webkit] <build dir>...
//
// A build dir holds wie_web.js + wie_web_bg.wasm (default: web/src/wasm). Per browser × build, in a FRESH browser
// each rep (no code cache carried over), in milliseconds on the page's clock:
//   compile  `WebAssembly.compile(bytes)` on bytes already in memory. Chromium compiles lazily by default — this is
//            validation plus whatever it chooses up front; `chromium-eager` (--no-wasm-lazy-compilation) is the
//            baseline compiler over every function, i.e. the work lazy mode spreads over the first calls.
//   init     the glue's own `init(url)` from a local server: streaming compile + instantiate + start, the shell's path.
// Wall clock: every rep runs the builds back to back (order rotated per rep) and prints load1; read the builds
// against each other inside one invocation, never across two. Median and min over the reps.
import { createServer } from 'node:http';
import { readFileSync } from 'node:fs';
import { loadavg } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium, webkit } from 'playwright';

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const args = process.argv.slice(2);
const flag = (name, dflt) => (args.includes(name) ? args.splice(args.indexOf(name), 2)[1] : dflt);
const reps = Number(flag('--reps', 5));
const browsers = flag('--browser', 'chromium,chromium-eager,webkit').split(',');
const dirs = (args.length ? args : [join(ROOT, 'web/src/wasm')]).map((d) => resolve(d));

const server = createServer((req, res) => {
  const m = /^\/(\d+)\/(wie_web\.js|wie_web_bg\.wasm)$/.exec(req.url);
  if (req.url === '/') return res.writeHead(200, { 'content-type': 'text/html' }).end('<!doctype html>');
  if (!m || !dirs[m[1]]) return res.writeHead(404).end();
  res.writeHead(200, { 'content-type': m[2].endsWith('.js') ? 'text/javascript' : 'application/wasm', 'cache-control': 'no-store' });
  res.end(readFileSync(join(dirs[m[1]], m[2])));
});
await new Promise((r) => server.listen(0, '127.0.0.1', r));
const base = `http://127.0.0.1:${server.address().port}`;

const one = async (name, i) => {
  const eager = name === 'chromium-eager';
  const browser = await (name === 'webkit' ? webkit : chromium).launch({ args: eager ? ['--js-flags=--no-wasm-lazy-compilation'] : [] });
  try {
    const page = await browser.newPage();
    await page.goto(base);
    return await page.evaluate(async (i) => {
      const bytes = await (await fetch(`/${i}/wie_web_bg.wasm`)).arrayBuffer();
      const t0 = performance.now();
      await WebAssembly.compile(bytes);
      const t1 = performance.now();
      const mod = await import(`/${i}/wie_web.js`);
      const t2 = performance.now();
      await mod.default({ module_or_path: `/${i}/wie_web_bg.wasm` });
      return { compile: t1 - t0, init: performance.now() - t2 };
    }, i);
  } finally {
    await browser.close();
  }
};

const median = (a) => [...a].sort((x, y) => x - y)[Math.floor(a.length / 2)];
const rows = new Map(); // `${browser} ${dir index}` -> { compile: [], init: [] }
for (let rep = 0; rep < reps; rep++) {
  for (const b of browsers) {
    for (let k = 0; k < dirs.length; k++) {
      const i = (k + rep) % dirs.length;
      const r = await one(b, i);
      const row = rows.get(`${b} ${i}`) ?? rows.set(`${b} ${i}`, { compile: [], init: [] }).get(`${b} ${i}`);
      row.compile.push(r.compile);
      row.init.push(r.init);
    }
  }
  console.error(`rep ${rep + 1}/${reps} load1=${loadavg()[0].toFixed(1)}`);
}
server.close();
const ms = (v) => v.toFixed(0).padStart(6);
console.log(`reps=${reps} load1=${loadavg()[0].toFixed(1)}  (ms: median / min)`);
for (const b of browsers)
  for (let i = 0; i < dirs.length; i++) {
    const r = rows.get(`${b} ${i}`);
    console.log(`${b.padEnd(15)} compile ${ms(median(r.compile))} /${ms(Math.min(...r.compile))}   init ${ms(median(r.init))} /${ms(Math.min(...r.init))}   ${dirs[i]}`);
  }
