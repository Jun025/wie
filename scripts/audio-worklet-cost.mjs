#!/usr/bin/env node
// audio-worklet-cost — what one `process()` call (one 128-frame render quantum) of the featurephone audio
// worklet costs, by what is sounding, and how long the soundfont takes to parse. Measured inside a real
// AudioWorkletGlobalScope (headless Chromium): under node's `vm` the same code reads ~20× slower (every
// Math.tanh becomes a cross-realm call), so check-audio-worklet.mjs's harness is no place to time it.
// Local tool, zero callers, no game file (docs/report/0643).
//
//   node scripts/audio-worklet-cost.mjs [--source <worklet.js>]... [--rounds 5] [--ms 300] [--no-soundfont]
//
// --source is repeatable: every source runs every scenario in the same round, back to back, so a
// before/after pair shares one load minute (`git show <rev>:wie_featurephone/src/audio_worklet.js > f`).
// Default: the worktree's worklet alone. Per scenario it prints the median over the rounds of µs per
// quantum and that as a share of the quantum's own 2,667 µs at 48 kHz — the WALL clock of a tight loop on
// the audio thread (the scope has no other clock; `Date.now()`, 1 ms, over --ms of calls), so read it
// beside load1 and compare sources only inside one invocation. `same output` = every source rendered the
// same samples while it warmed up: a cost change that moves a sample is not only a cost change. It is not
// printed for the soundfont rows — there the worklet paces sample decoding on the wall clock, so when a
// held play starts differs from run to run of one source (check-audio-worklet.mjs holds that path).
// Soundfont rows need `node scripts/build-soundfont-prelude.mjs` and wie-web/public/GeneralUser.sf3;
// without them (or with --no-soundfont) they are left out and the tool says so. Needs `npx playwright install chromium`.
import { createServer } from "node:http";
import { existsSync } from "node:fs";
import { readFile } from "node:fs/promises";
import { loadavg } from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const argv = process.argv.slice(2);
const all = (name) => argv.flatMap((a, i) => (a === name ? [argv[i + 1]] : []));
const sources = all("--source").length ? all("--source").map((f) => path.resolve(f)) : [path.join(root, "wie_featurephone/src/audio_worklet.js")];
const ROUNDS = Number(all("--rounds")[0] ?? 5);
const MS = Number(all("--ms")[0] ?? 300);
const preludePath = path.join(root, "target/wie-soundfont/soundfont_prelude.js");
const fontPath = path.join(root, "wie-web/public/GeneralUser.sf3");
const withFont = !argv.includes("--no-soundfont") && existsSync(preludePath) && existsSync(fontPath);

// Loaded into the worklet scope before the worklet under test: the processor answers { t: "cost" } by
// taking the plays that came with it and calling its own `process()` in a loop — first until its work
// queue is empty and its held plays have started (plus `warm` quanta, summed for the output check),
// then for `ms` on the clock. The plays ride in the same message so that no real render quantum falls
// between them and the loop.
const INSTRUMENT = `
const real = globalThis.registerProcessor;
globalThis.registerProcessor = (name, cls) => real(name, class extends cls {
  onMessage(m) {
    if (!m || m.t !== "cost") return super.onMessage(m);
    for (const play of m.plays) super.onMessage(play);
    const out = [[new Float32Array(128), new Float32Array(128)]];
    let sum = 0, warm = 0;
    for (; warm < m.warm || ((this.work.length || this.held.size) && warm < 400000); warm++) {
      this.process([], out);
      for (const v of out[0][0]) sum += v * v;
    }
    let n = 0;
    const t0 = Date.now();
    while (Date.now() - t0 < m.ms) for (let i = 0; i < 500; i++, n++) this.process([], out);
    this.port.postMessage({ t: "cost", us: ((Date.now() - t0) * 1000) / n, n, sum, voices: this.voices.length, synths: this.synths.length });
  }
});`;

const files = new Map([
  ["/instrument.js", [Buffer.from(INSTRUMENT), "text/javascript"]],
  ...(await Promise.all(sources.map(async (f, i) => [`/worklet/${i}.js`, [await readFile(f), "text/javascript"]]))),
]);
if (withFont) {
  files.set("/prelude.js", [await readFile(preludePath), "text/javascript"]);
  files.set("/font", [await readFile(fontPath), "application/octet-stream"]);
}
const server = createServer((req, res) => {
  const hit = files.get(new URL(req.url, "http://x").pathname);
  res.writeHead(hit ? 200 : req.url === "/" ? 200 : 404, { "content-type": hit ? hit[1] : "text/html" });
  res.end(hit ? hit[0] : "<!doctype html><html><body></body></html>");
});
await new Promise((r) => server.listen(0, "127.0.0.1", r));

// One AudioContext per call: a fresh worklet scope, so nothing one source compiled or decoded helps the next.
const ONE = async ({ source, scenario, soundfont, ms }) => {
  const ctx = new AudioContext({ sampleRate: 48000 });
  await ctx.resume();
  await ctx.audioWorklet.addModule("/instrument.js");
  await ctx.audioWorklet.addModule(`/worklet/${source}.js`);
  const node = new AudioWorkletNode(ctx, "wie-audio", { numberOfInputs: 0, numberOfOutputs: 1, outputChannelCount: [2] });
  node.connect(ctx.destination);
  const reply = (t) => new Promise((resolve) => node.port.addEventListener("message", function on(e) { if (e.data.t === t) { node.port.removeEventListener("message", on); resolve(e.data); } }));
  node.port.start();
  let parseMs = null;
  if (soundfont) {
    node.port.postMessage({ t: "sfwait" });
    const data = await (await fetch("/font")).arrayBuffer();
    await ctx.audioWorklet.addModule("/prelude.js");
    const loaded = reply("sf");
    node.port.postMessage({ t: "sf", data }, [data]);
    const sf = await loaded;
    if (!sf.ok) throw new Error(`soundfont: ${sf.error}`);
    parseMs = sf.ms;
  }
  const midi = (time, ...bytes) => [time, 0, Uint8Array.from(bytes)];
  // `n` sustained notes on one handle: GM organ — an FM patch with a sustain level, so the voices never end.
  const notes = (n) => [midi(0, 0xc0, 16), ...Array.from({ length: n }, (_, i) => midi(0, 0x90, 48 + i, 100))];
  const plays = [];
  const play = (h, ev) => plays.push({ t: "play", h, s: h, r: false, d: 3600000, ev });
  if (scenario.pcm) play(0, [[0, 1, 1, 8000, new Int16Array(8000 * 600).map((_, i) => 12000 * Math.sin((2 * Math.PI * 440 * i) / 8000))]]);
  for (let h = 0; h < (scenario.handles ?? 0); h++) play(h, notes(scenario.notes));
  const done = reply("cost");
  node.port.postMessage({ t: "cost", plays, warm: 3000, ms });
  const cost = await done;
  await ctx.close();
  return { ...cost, parseMs };
};

const SCENARIOS = [
  ["idle (nothing sounding)", {}, false],
  ["FM 1 voice", { handles: 1, notes: 1 }, false],
  ["FM 8 voices", { handles: 1, notes: 8 }, false],
  ["FM 16 voices", { handles: 1, notes: 16 }, false],
  ["PCM 1 voice (8 kHz mono)", { pcm: true }, false],
  ["soundfont session, idle", {}, true],
  ["soundfont 1 synth · 1 note", { handles: 1, notes: 1 }, true],
  ["soundfont 1 synth · 8 notes", { handles: 1, notes: 8 }, true],
  ["soundfont 1 synth · 16 notes", { handles: 1, notes: 16 }, true],
  ["soundfont 3 synths · 8 notes each", { handles: 3, notes: 8 }, true],
].filter(([, , soundfont]) => withFont || !soundfont);

const { chromium } = await import("playwright");
const browser = await chromium.launch({ headless: true, args: ["--autoplay-policy=no-user-gesture-required"] });
const median = (a) => [...a].sort((x, y) => x - y)[a.length >> 1];
const load0 = loadavg()[0];
console.log(`sources: ${sources.map((f, i) => `[${i}] ${path.relative(root, f)}`).join("  ")}${withFont ? "" : "\nsoundfont rows left out (no prelude, no soundfont file, or --no-soundfont)"}`);
const parse = sources.map(() => []);
for (const [name, scenario, soundfont] of SCENARIOS) {
  // A page per scenario: every soundfont run leaves a parsed bank behind until the page goes, and
  // fifty of them in one page stalled the last row for a quarter of an hour on a busy host.
  const page = await browser.newPage();
  await page.goto(`http://127.0.0.1:${server.address().port}/`);
  const us = sources.map(() => []);
  let same = true;
  let shape = "";
  for (let round = 0; round < ROUNDS; round++) {
    let first = null;
    for (let s = 0; s < sources.length; s++) {
      const r = await page.evaluate(ONE, { source: s, scenario, soundfont, ms: MS });
      us[s].push(r.us);
      if (r.parseMs !== null) parse[s].push(r.parseMs);
      if (first === null) first = r.sum;
      else if (r.sum !== first) same = false;
      shape = `${r.voices} FM/PCM voices · ${r.synths} synths`;
    }
  }
  const med = us.map(median);
  const cells = med.map((v, i) => `[${i}] ${v.toFixed(2)} µs (${((v * 100) / (128e6 / 48000)).toFixed(2)}%)`);
  const delta = med.length === 2 ? `  Δ ${(((med[1] - med[0]) * 100) / med[0]).toFixed(1)}%` : "";
  console.log(`${name.padEnd(34)} ${cells.join("  ")}${delta}${sources.length > 1 && !soundfont ? `  same output ${same ? "yes" : "NO"}` : ""}  (${shape})`);
  await page.close();
}
if (withFont) console.log(`soundfont parse + first synth, ms on the audio thread: ${parse.map((p, i) => `[${i}] median ${median(p)} · max ${Math.max(...p)} (n=${p.length})`).join("  ")}`);
console.log(`rounds ${ROUNDS} · ${MS} ms per measurement · load1 ${load0.toFixed(1)} → ${loadavg()[0].toFixed(1)}`);
await browser.close();
server.close();
