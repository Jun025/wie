// Browser audio probe — how loud a game actually is, and what the audio worklet is holding,
// measured in a real Chromium through the same path the featurephone shell uses:
// `WieEmulator(…, audioCtx, masterGain, …)` → AudioWorklet → master GainNode → AnalyserNode.
//
// ★LOCAL ONLY — it needs a game file, and game files never enter the repo, CI or any log
// (Constraint 9). Same class as scripts/smoke_gate.sh: zero callers on purpose, declared in
// AGENTS.md's local-only list. Do not wire it into a workflow.
//
// Why it exists: the audio rounds #348 and #352 each rewrote this probe from scratch and threw it
// away, and #356's reviewer could not reproduce the browser RMS because nothing was committed.
//
// Usage:
//   node scripts/audio-probe.mjs [options] <game file>...
//     --wasm <dir>       engine build to load (a dir holding wie_web.js + wie_web_bg.wasm).
//                        Repeatable: every (build × game) pair runs AT THE SAME TIME, in its own
//                        browser, so a before/after pair shares one load minute. Default:
//                        web/src/wasm (what `npm run build:wasm` writes).
//     --secs <n>         run length, seconds (default 40)
//     --key-ms <n>       press the next key of the cycle every n ms (default 700; 0 = no keys)
//     --keys-from-paint  count the key cycle from the first paint instead of from this loop's start. Tells a key
//                        that met another screen from a slower game: a build that boots 55–80 ms sooner gets
//                        every key that much later in game time, and two samples read −12 % paints in 30 s for
//                        it (docs/report/0656). Off by default: a title that fills its ticks is steadier from
//                        the loop's start (there too). A title that never paints gets no key.
//     --keys <A,B,…>     the key cycle, contract vocabulary names (default: wie_validate's 27-key
//                        script, the one every audio round used)
//     --key-script <file|list>  a timed script instead of the cycle, in `wie_validate --keys` grammar
//                        (`NAME[:GAP[:HOLD]]`, `WAIT:n`, split on spaces or commas; a readable file is the script): each key is pressed
//                        when its turn comes, counted from this loop's start in wall seconds, and nothing
//                        after the last one. How a recorded path past the front screens (`docs/keys`,
//                        `game_lab/recipes*`) is replayed in the browser. ★Wall seconds: a slowed page
//                        (`--cpu-throttle`) gets every key earlier in game time, and two builds of different
//                        speed can meet a key on different screens — read the pair's first-paint and paints.
//     --shot <dir>       write each run's last screen there as <build dir>-<game sha256 first 12>[-t<throttle>].png —
//                        the canvas as the run left it. How a pair is checked to have been on the same screen.
//                        ★A game's screen: keep <dir> outside the repo.
//     --cpu-profile      sample the page's main thread through the run (CDP Profiler, 1 ms; Chromium only) and add
//                        `cpuProfile` to --json: the sampled ms, the idle part, and the eight functions with the
//                        most self time. A wasm function has no name in the published artifact — it reads
//                        `wasm-function[n]`, and n differs between builds. How the share of a tick the ARM
//                        interpreter's one function takes is read in the browser (docs/report/0755). ★Sampling
//                        costs paints on both sides: keep it out of a run whose paints are the result.
//     --stats-every <n>  ask the worklet for `stats` every n seconds (default 10)
//     --json             print one JSON object per run instead of the table
//     --soundfont <file> pass it to the engine as the soundfont URL (served from this probe), so the
//                        run is the shell's soundfont session rather than FM only
//     --import-saves <file>  hand a `WIESAV01` blob (what `export_saves()` gave a shell — a problem report's
//                        `save.wiesav`) to `import_saves()` before the first tick, so every run starts from that
//                        player's records: a title that keeps its sound setting in its save is silent without it.
//                        The file is only read. A file that is not there exits 2 before any browser starts; one
//                        the engine refuses (`import_saves false`) stops that run and the probe exits 1 — it
//                        is never measured as if no save had been given.
//     --jobs <n>         runs at once (default 3; each is its own browser)
//     --speed <x>        call `set_speed(x)` right after boot. Repeatable: each speed is its own run
//                        (build × game × speed), as at the same time as the rest. Omitted = never called.
//     --paint-window <a,b>  also count paints between GUEST second a and b — wall a/x..b/x at speed
//                        x — and end the run at b/x (overrides --secs). Equal windows of guest time
//                        hold equal paints when the game keeps up with the speed, so achieved speed =
//                        x × paints(x) / paints(1): docs/report/0494's method, on the browser's frames.
//     --cpu-throttle <n> slow the page's CPU n times (CDP Emulation.setCPUThrottlingRate) from the
//                        moment the engine is built — boot is not throttled. Repeatable like --speed:
//                        each rate is its own run. How a slow device is stood in for (docs/report/0532).
//     --wake-margin <ms|off>  run the shell's host-wake loop (`set_wake_margin(ms)`, then after every
//                        tick a timer for `wake_in_ms()` that calls `wake_tick()` — wie_featurephone's
//                        crate doc). Repeatable like --speed: each value is its own run, `off` the
//                        loop as it is today. How the cost of waiting in a tick is measured (docs/report/0556).
//     --browser <name>   chromium (default) or webkit — the engine of every iPhone browser. --cpu-throttle
//                        is Chromium-only.
//     --isolated         serve the page cross-origin isolated, so `performance.now()` steps 5 µs instead of
//                        100 — for sub-millisecond spans (present path). Off by default: the baseline is not.
//
// What it reports per run (engine build × game):
//   plays / stops / evicts / gains — messages audio.rs posted to the worklet port, counted by
//     wrapping MessagePort.prototype.postMessage. `gains` lists the distinct game volumes (0..1).
//   seq@Ns — the worklet's own `stats` reply (`sequences.size`) at each sample. A build older
//     than #352 has no `stats`; for it the column counts distinct handles that were sent `ev`,
//     which equals what that worklet holds (it never forgot any) — the substitute #352 used.
//   synth per play — the worklet is instrumented (a module loaded before audio.rs's) so every
//     playback it starts reports whether it renders through a soundfont synth or FM, its gain, and
//     how long the worklet held it before starting. Plays are grouped by SONG (a hash of the events
//     audio.rs sent), since a game may play one song on many handles. `firstVsNext` counts songs
//     whose first play took a different synth than a later play of the same song — what a player
//     hears as "the song sounds different the second time"; `mixed` = the session's MIDI plays
//     used both synths. Version-agnostic: it reads only `playbacks` and `pb.sf`. `drops` lists plays
//     a stop or replay reached while the worklet still held them for the soundfont — never heard.
//   rms mean / 2nd-half mean / silent seconds — from per-second RMS of the analyser, sampled
//     every 50 ms. "Silent" is a second whose RMS is under 1e-4.
//   achieved — the engine's `achieved_speed()` sampled every 250 ms from 3 s on: median · min ·
//     share of samples under 0.9 × speed (the shell's «실제 배속» line), and the frame (rAF-to-rAF)
//     interval median · p95 · max over the same span. "-" for a build without the export.
//   busy % · wake ticks — the share of wall time spent inside `tick()` and `wake_tick()` (the main
//     thread the engine holds: what heats a phone), and how many `wake_tick()`s ran.
//   wasm memory — `WebAssembly.Memory` bytes (the engine's whole heap: guest memory, game file, saves) once
//     the module is loaded, when the first frame is shown, and at the end; «sizes seen» counts how often a
//     tick left it a different size (a floor on `memory.grow` calls — several in one tick count once).
//     build = the `WieEmulator` constructor; main thread to first paint = that plus every `tick()` up to the
//     first frame, time inside the engine only (docs/report/0623).
//   ticks · paints · tick max / p99 ms · ticks over 50 ms — paints are the engine's putImageData
//     calls (one per guest frame shown); tick times are the wall time of each `emu.tick()`, the call the
//     shell makes once per frame: the page can paint and take input only between two of them.
//     A run whose page has not answered 60 s past --secs reports «a tick never returned» rather
//     than waiting on it (a guest that never yields holds the tick, and the page with it).
//
//   boot · present · memory · key→paint · play tick · saves (fpperf-sheet.mjs reads these; --json carries them all) —
//     `identify()` and the constructor in ms; first paint in ms from the constructor, with the ticks and the
//     tick time spent before it (the engine's share of «file → first screen»); putImageData time and bytes;
//     `WebAssembly.Memory` bytes after the constructor and at the end; per key, the ticks and ms until the next
//     paint (only a title that paints in answer to a key says anything here — test_data/keydraw_*); the duration
//     of the ticks that posted a `play` (the request and the post are inside one tick) and the bytes posted to
//     the worklet — with the time inside those `postMessage` calls, how many plays carried their events, and how
//     many of those bytes were a song this session had already sent (docs/report/0643); `export_saves()` in ms
//     (mean of 20 calls) and its size. All on the page's clock.
//   present path — only for a build made by scripts/present-path-instrument.mjs (its header: what is stamped):
//     per paint, the µs of the whole `WebScreen::paint` and of its stages (convert · new ImageData ·
//     putImageData · drawImage) and the wasm-heap bytes and calls allocated inside it. `presentPath` in --json.
// Read RMS as a comparison, never as an absolute: it depends on the key cycle, on where the game
// is when a key lands, and on host load (ticks per second). Compare builds only inside one
// invocation. Needs `npx playwright install chromium` once.

import { createServer } from "node:http";
import { createHash } from "node:crypto";
import { mkdirSync, readFileSync } from "node:fs";
import { readFile } from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const contract = JSON.parse(await readFile(path.join(root, "docs/contracts/featurephone-engine-contract.json"), "utf8"));

// wie_validate's default --inject script (wie_cli/src/bin/wie_validate.rs), cycled.
const DEFAULT_KEYS = "OK OK LEFT_SOFT_KEY NUM5 DOWN OK DOWN OK UP OK LEFT OK RIGHT OK NUM5 LEFT_SOFT_KEY RIGHT_SOFT_KEY DOWN DOWN OK UP OK STAR HASH NUM1 OK OK";

// `wie_validate --keys` (parse_keys): NAME[:GAP[:HOLD]] in seconds, `#` to the end of a line. Its short names
// for three keys are the contract's long ones here.
function keyScript(v) {
  let text = v;
  try {
    text = readFileSync(v, "utf8");
  } catch {}
  const alias = { LSOFT: "LEFT_SOFT_KEY", RSOFT: "RIGHT_SOFT_KEY", CLR: "CLEAR" };
  const steps = text.split("\n").flatMap((l) => l.split("#")[0].split(/[\s,]+/).filter(Boolean)).map((tok) => {
    const [name, gap = "0.6", hold = "0.15", extra] = tok.split(":");
    const key = name === "WAIT" ? null : (alias[name] ?? name);
    if (extra !== undefined || !(Number(gap) > 0) || !(Number(hold) > 0) || (key !== null && !(key in contract.keyMidpCodes))) usage(`--key-script: bad step ${tok}`);
    return { key, gap: Number(gap), hold: Number(hold) };
  });
  if (steps.length === 0) usage("--key-script: empty script");
  return steps;
}

// A CDP CPU profile -> { ms, idleMs, top: [[function, self ms] × 8] }. A sample's time is the delta that follows it.
function selfTimes({ nodes, samples, timeDeltas }) {
  const name = new Map(nodes.map((n) => [n.id, n.callFrame.functionName || `(anonymous ${n.callFrame.url.split("/").pop()}:${n.callFrame.lineNumber})`]));
  const self = new Map();
  samples.forEach((id, i) => self.set(name.get(id), (self.get(name.get(id)) ?? 0) + (timeDeltas[i + 1] ?? 0) / 1000));
  const ms = [...self.values()].reduce((a, b) => a + b, 0);
  const idleMs = self.get("(idle)") ?? 0;
  const top = [...self].filter(([n]) => n !== "(idle)").sort((a, b) => b[1] - a[1]).slice(0, 8).map(([n, v]) => [n, Math.round(v)]);
  return { ms: Math.round(ms), idleMs: Math.round(idleMs), top };
}

const args = process.argv.slice(2);
const opt = { wasm: [], secs: 40, keyMs: 700, keys: DEFAULT_KEYS.split(" "), statsEvery: 10, json: false, soundfont: null, saves: null, jobs: 3, games: [], speeds: [], throttles: [], window: null, margins: [], browser: "chromium", isolated: false };
for (let i = 0; i < args.length; i++) {
  const a = args[i];
  const next = () => {
    if (i + 1 >= args.length) usage(`${a} needs a value`);
    return args[++i];
  };
  if (a === "--wasm") opt.wasm.push(path.resolve(next()));
  else if (a === "--secs") opt.secs = Number(next());
  else if (a === "--key-ms") opt.keyMs = Number(next());
  else if (a === "--keys-from-paint") opt.keysFromPaint = true;
  else if (a === "--keys") opt.keys = next().split(",").filter(Boolean);
  else if (a === "--key-script") opt.script = keyScript(next());
  else if (a === "--shot") opt.shot = path.resolve(next());
  else if (a === "--cpu-profile") opt.cpuProfile = true;
  else if (a === "--stats-every") opt.statsEvery = Number(next());
  else if (a === "--json") opt.json = true;
  else if (a === "--soundfont") opt.soundfont = path.resolve(next());
  else if (a === "--import-saves") opt.saves = path.resolve(next());
  else if (a === "--jobs") opt.jobs = Number(next());
  else if (a === "--speed") opt.speeds.push(Number(next()));
  else if (a === "--paint-window") opt.window = next().split(",").map(Number);
  else if (a === "--cpu-throttle") opt.throttles.push(Number(next()));
  else if (a === "--wake-margin") opt.margins.push(next() === "off" ? null : Number(args[i]));
  else if (a === "--browser") opt.browser = next();
  else if (a === "--isolated") opt.isolated = true;
  else if (a === "-h" || a === "--help") usage();
  else if (a.startsWith("--")) usage(`unknown option ${a}`);
  else opt.games.push(path.resolve(a));
}
if (opt.games.length === 0) usage("no game file given");
if (opt.wasm.length === 0) opt.wasm.push(path.join(root, contract.artifacts.dir));
if (opt.speeds.some((x) => !(x > 0))) usage("--speed must be a positive number");
if (opt.throttles.some((x) => !(x >= 1))) usage("--cpu-throttle must be a number >= 1");
if (opt.margins.some((x) => x !== null && !(x >= 0))) usage("--wake-margin must be a number >= 0 or off");
if (!["chromium", "webkit"].includes(opt.browser)) usage("--browser must be chromium or webkit");
if (opt.browser !== "chromium" && opt.throttles.length) usage("--cpu-throttle needs --browser chromium");
if (opt.browser !== "chromium" && opt.cpuProfile) usage("--cpu-profile needs --browser chromium");
if (opt.window && !(opt.window.length === 2 && opt.window[0] >= 0 && opt.window[1] > opt.window[0])) usage("--paint-window wants <a,b> with 0 <= a < b");
if (!(opt.secs > 0) || !(opt.keyMs >= 0) || !(opt.statsEvery > 0) || !(opt.jobs >= 1)) usage("--secs / --key-ms / --stats-every / --jobs must be positive numbers");
if (opt.saves)
  await readFile(opt.saves).catch((e) => {
    console.error(`audio-probe: --import-saves ${opt.saves} cannot be read (${e.code ?? e.message})`);
    process.exit(2);
  });
const unknownKeys = opt.keys.filter((k) => !(k in contract.keyMidpCodes));
if (unknownKeys.length) usage(`not in the contract key vocabulary: ${unknownKeys.join(", ")}`);

function usage(err) {
  const lines = readFileSync(fileURLToPath(import.meta.url), "utf8").split("\n");
  const help = lines
    .slice(0, lines.findIndex((l) => !l.startsWith("//"))) // the header comment, whole — a counted slice fell behind twice
    .map((l) => l.slice(3))
    .join("\n");
  if (err) console.error(`audio-probe: ${err}\n`);
  console.error(help);
  process.exit(err ? 2 : 0);
}

for (const dir of opt.wasm)
  for (const f of contract.artifacts.files)
    await readFile(path.join(dir, f)).catch(() => {
      console.error(`audio-probe: ${path.join(dir, f)} is missing — run \`npm run build:wasm\` or point --wasm at a build`);
      process.exit(2);
    });

// Serves /wasm/<i>/<file> and /game/<j>. The game bytes go from this process to a page on
// 127.0.0.1 and nowhere else.
const iso = opt.isolated ? { "cross-origin-opener-policy": "same-origin", "cross-origin-embedder-policy": "require-corp" } : {};
const server = createServer(async (req, res) => {
  const url = new URL(req.url, "http://x");
  if (url.pathname === "/") {
    res.writeHead(200, { "content-type": "text/html", ...iso });
    res.end("<!doctype html><html><body></body></html>");
    return;
  }
  let file = null;
  let m;
  if ((m = url.pathname.match(/^\/wasm\/(\d+)\/([\w.]+)$/)) && opt.wasm[m[1]]) file = path.join(opt.wasm[m[1]], m[2]);
  if ((m = url.pathname.match(/^\/game\/(\d+)$/)) && opt.games[m[1]]) file = opt.games[m[1]];
  if (url.pathname === "/soundfont" && opt.soundfont) file = opt.soundfont;
  if (url.pathname === "/saves" && opt.saves) file = opt.saves;
  try {
    const data = await readFile(file);
    const type = file.endsWith(".js") ? "text/javascript" : file.endsWith(".wasm") ? "application/wasm" : "application/octet-stream";
    res.writeHead(200, { "content-type": type, "content-length": data.length, ...iso });
    res.end(data);
  } catch {
    res.writeHead(404);
    res.end();
  }
});
await new Promise((r) => server.listen(0, "127.0.0.1", r));
const base = `http://127.0.0.1:${server.address().port}`;

// Installed before any page script: count what audio.rs posts to the worklet, and keep the
// worklet node so the probe can ask it for `stats`.
const INIT = () => {
  const probe = (window.__probe = { plays: 0, stops: 0, evicts: 0, gains: new Set(), evHandles: new Set(), nodes: [], stats: null, song: new Map(), playLog: [], drops: [], sfReady: null, t0: performance.now(), paints: 0, paintAt: [], presentMs: 0, presentBytes: 0, postBytes: 0, postMs: 0, sends: 0, resentBytes: 0, seqSong: new Map(), sent: new Set() });
  // WebScreen::paint puts each guest frame into its back canvas with putImageData — one call a paint.
  const putImageData = CanvasRenderingContext2D.prototype.putImageData;
  CanvasRenderingContext2D.prototype.putImageData = function (...args) {
    probe.paints++;
    const t = performance.now();
    probe.paintAt.push(t);
    const r = putImageData.apply(this, args);
    probe.presentMs += performance.now() - t;
    probe.presentBytes += args[0]?.data?.length ?? 0;
    return r;
  };
  // FNV-1a over a play's events: one id per song, whatever handle carries it.
  const songOf = (ev) => {
    let h = 0x811c9dc5;
    const mix = (b) => (h = Math.imul(h ^ (b & 0xff), 16777619) >>> 0);
    for (const e of ev) {
      mix(e[0]);
      mix(e[0] >> 8);
      for (const part of e.slice(1)) {
        if (typeof part === "number") mix(part);
        else for (let i = 0; i < part.length; i++) mix(part[i]), mix(part[i] >> 8);
      }
    }
    return h.toString(16).padStart(8, "0");
  };
  // Loaded into the worklet scope before audio.rs's module: reports each playback the processor starts.
  const INSTRUMENT = `
    const real = globalThis.registerProcessor;
    globalThis.registerProcessor = (name, cls) => real(name, class extends cls {
      constructor(...a) {
        super(...a);
        const recv = new Map(), port = this.port, pbs = this.playbacks, set = pbs.set.bind(pbs), onm = this.onMessage.bind(this);
        this.onMessage = (m) => {
          if (m && m.t === "play") recv.set(m.h, currentFrame);
          // A stop (or a replay) that lands while the play is still held for the soundfont: never heard.
          if (m && (m.t === "stop" || m.t === "play") && this.held && this.held.has(m.h))
            port.postMessage({ t: "probe-drop", h: m.h, heldMs: ((currentFrame - (recv.get(m.h) ?? currentFrame)) * 1000) / sampleRate });
          return onm(m);
        };
        pbs.set = (h, pb) => {
          port.postMessage({ t: "probe-play", h, sf: !!pb.sf, g: pb.gain, midi: pb.seq.events.some((e) => e.midi), holdMs: ((currentFrame - (recv.get(h) ?? currentFrame)) * 1000) / sampleRate });
          return set(h, pb);
        };
      }
    });`;
  const addModule = AudioWorklet.prototype.addModule;
  let instrumented = false;
  AudioWorklet.prototype.addModule = async function (url, options) {
    if (!instrumented) {
      instrumented = true;
      await addModule.call(this, URL.createObjectURL(new Blob([INSTRUMENT], { type: "text/javascript" })));
    }
    return addModule.call(this, url, options);
  };
  const post = MessagePort.prototype.postMessage;
  // Payload bytes of a message, roughly: typed arrays by length, numbers as 8, strings by length.
  const size = (v) => (ArrayBuffer.isView(v) ? v.byteLength : typeof v === "number" ? 8 : typeof v === "string" ? v.length : v && typeof v === "object" ? Object.values(v).reduce((n, x) => n + size(x), 0) : 0);
  MessagePort.prototype.postMessage = function (msg, ...rest) {
    if (!(msg && typeof msg === "object" && typeof msg.t === "string")) return post.call(this, msg, ...rest);
    probe.postBytes += size(msg);
    if (msg.t === "play") {
      probe.plays++;
      const seq = msg.s ?? msg.h; // a build before docs/report/0643 names a sequence by its handle
      if (msg.ev) {
        probe.evHandles.add(msg.h);
        const song = songOf(msg.ev);
        probe.sends++;
        if (probe.sent.has(song)) probe.resentBytes += size(msg.ev);
        probe.sent.add(song);
        probe.seqSong.set(seq, song);
      }
      if (probe.seqSong.has(seq)) probe.song.set(msg.h, probe.seqSong.get(seq));
    } else if (msg.t === "stop") probe.stops++;
    else if (msg.t === "evict") probe.evicts++;
    else if (msg.t === "gain") probe.gains.add(Math.round(msg.g * 1000) / 1000);
    const t = performance.now();
    const r = post.call(this, msg, ...rest);
    probe.postMs += performance.now() - t;
    return r;
  };
  const Native = window.AudioWorkletNode;
  if (Native)
    window.AudioWorkletNode = class extends Native {
      constructor(...a) {
        super(...a);
        probe.nodes.push(this);
        this.port.addEventListener("message", (e) => {
          if (e.data && e.data.t === "stats") probe.stats = e.data;
          if (e.data && e.data.t === "sf") probe.sfReady = { ok: e.data.ok, at: Math.round(performance.now() - probe.t0), error: e.data.error };
          if (e.data && e.data.t === "probe-drop") probe.drops.push({ at: Math.round(performance.now() - probe.t0), song: probe.song.get(e.data.h) ?? `h${e.data.h}`, heldMs: Math.round(e.data.heldMs) });
          if (e.data && e.data.t === "probe-play")
            probe.playLog.push({ at: Math.round(performance.now() - probe.t0), song: probe.song.get(e.data.h) ?? `h${e.data.h}`, sf: e.data.sf, midi: e.data.midi, g: Math.round(e.data.g * 1000) / 1000, holdMs: Math.round(e.data.holdMs) });
        });
        this.port.start();
      }
    };
};

const RUN = async ({ wasmIdx, gameIdx, gameName, secs, keyMs, keysFromPaint, keys, script, statsEvery, width, height, soundfontUrl, savesUrl, speed, window: win, margin }) => {
  const probe = window.__probe;
  const mod = await import(`/wasm/${wasmIdx}/wie_web.js`);
  const wasm = await mod.default(`/wasm/${wasmIdx}/wie_web_bg.wasm`);
  if (typeof mod.init === "function") mod.init();
  const memBytes = () => wasm.memory.buffer.byteLength;
  const memLoad = memBytes();

  const ctx = new AudioContext();
  await ctx.resume();
  const master = ctx.createGain();
  const analyser = ctx.createAnalyser();
  analyser.fftSize = 2048;
  master.connect(analyser);
  analyser.connect(ctx.destination);

  const bytes = new Uint8Array(await (await fetch(`/game/${gameIdx}`)).arrayBuffer());
  const canvas = document.createElement("canvas");
  document.body.appendChild(canvas);
  const tIdentify = performance.now();
  if (typeof mod.identify === "function") mod.identify(gameName, bytes);
  const ctorStart = performance.now();
  const emu = new mod.WieEmulator(gameName, bytes, canvas, ctx, master, width, height, soundfontUrl);
  const ctorMs = performance.now() - ctorStart;
  // --import-saves: before the first tick, as the shell restores a player's records. A refused blob ends the run —
  // going on would measure the title without its save, which is the silent run this option exists to avoid.
  if (savesUrl && emu.import_saves(new Uint8Array(await (await fetch(savesUrl)).arrayBuffer())) !== true) throw new Error("import_saves false — the engine did not take the --import-saves file (not a WIESAV01 blob it reads)");
  const buildMs = ctorMs; // the same span under the name the memory line (0623) reads
  const wasmMemBoot = memBytes();
  let memLast = wasmMemBoot;
  let memSteps = memLast === memLoad ? 0 : 1;
  let firstPaint = null; // wasm memory and main-thread time spent when the first frame was shown
  let boot = null; // { ticks, busyMs } when the first paint arrived
  let keyWait = null; // the last key_down still waiting for a paint
  const keyToPaint = [];
  const playTickMs = [];
  let firstPlayMs = null;
  const appliedSpeed = speed === undefined ? null : emu.set_speed(speed);
  // The host-wake loop (--wake-margin): what the shell does after every tick.
  let busyMs = 0;
  let wakeTicks = 0;
  let wakeTimer = null;
  let wakeError = null;
  const armWake = () => {
    clearTimeout(wakeTimer);
    const ms = margin === null || margin === undefined ? undefined : emu.wake_in_ms();
    if (ms === undefined) return;
    wakeTimer = setTimeout(() => {
      const t = performance.now();
      try {
        emu.wake_tick();
      } catch (e) {
        wakeError = String(e);
        return;
      }
      busyMs += performance.now() - t;
      wakeTicks++;
      armWake();
    }, ms);
  };
  if (margin !== null && margin !== undefined) emu.set_wake_margin(margin);
  const rate = appliedSpeed ?? 1;
  if (win) secs = win[1] / rate;
  console.log("audio-probe:built"); // the probe throttles the CPU from here (--cpu-throttle)

  const buf = new Float32Array(analyser.fftSize);
  const perSecond = []; // [sumSq, samples] per second
  const seq = [];
  const start = performance.now();
  let error = null;
  let keyIdx = 0;
  let nextKey = keysFromPaint ? Infinity : start + 2000; // let it boot before the first key
  let nextStep = start; // --key-script: its own WAIT is the boot allowance
  let nextStats = start + statsEvery * 1000;
  let lastSample = 0;
  const tickMs = [];
  const achieved = [];
  const frameMs = [];
  let lastFrame = null;
  let nextAchieved = start + 3000;

  while (performance.now() - start < secs * 1000) {
    const now = performance.now();
    try {
      const t = performance.now();
      const plays = probe.plays;
      emu.tick();
      tickMs.push(performance.now() - t);
      busyMs += tickMs.at(-1);
      if (memBytes() !== memLast) {
        memLast = memBytes();
        memSteps++;
      }
      if (firstPaint === null && probe.paints > 0) firstPaint = { mem: memLast, busyMs: buildMs + busyMs, ticks: tickMs.length };
      armWake();
      if (!boot && probe.paints) {
        boot = { ticks: tickMs.length, busyMs };
        if (keysFromPaint) nextKey = probe.paintAt[0] + 2000;
      }
      if (probe.plays > plays) {
        playTickMs.push(tickMs.at(-1));
        firstPlayMs ??= t - ctorStart;
      }
      if (keyWait && probe.paints > keyWait.paints) {
        keyToPaint.push({ ticks: tickMs.length - keyWait.tick, ms: probe.paintAt[keyWait.paints] - keyWait.t });
        keyWait = null;
      }
    } catch (e) {
      error = String(e);
      break;
    }
    if (wakeError) {
      error = wakeError;
      break;
    }
    if (emu.has_exited()) {
      error = "guest exited";
      break;
    }
    if (script) {
      while (keyIdx < script.length && now >= nextStep) {
        const { key, gap, hold } = script[keyIdx++];
        nextStep += gap * 1000;
        if (key === null) continue;
        emu.key_down(key);
        keyWait = { tick: tickMs.length, t: performance.now(), paints: probe.paints };
        setTimeout(() => emu.key_up(key), hold * 1000);
      }
    } else if (keyMs > 0 && now >= nextKey) {
      const k = keys[keyIdx++ % keys.length];
      emu.key_down(k);
      keyWait = { tick: tickMs.length, t: performance.now(), paints: probe.paints };
      setTimeout(() => emu.key_up(k), 100);
      nextKey += keyMs;
    }
    if (now >= nextAchieved && typeof emu.achieved_speed === "function") {
      nextAchieved += 250;
      achieved.push(emu.achieved_speed());
    }
    if (now - start >= 3000 && lastFrame !== null) frameMs.push(now - lastFrame);
    lastFrame = now;
    if (now - lastSample >= 50) {
      lastSample = now;
      analyser.getFloatTimeDomainData(buf);
      let s = 0;
      for (const v of buf) s += v * v;
      const sec = Math.floor((now - start) / 1000);
      perSecond[sec] ??= [0, 0];
      perSecond[sec][0] += s;
      perSecond[sec][1] += buf.length;
    }
    if (now >= nextStats) {
      const at = Math.round((now - start) / 1000);
      nextStats += statsEvery * 1000;
      probe.stats = null;
      for (const n of probe.nodes) n.port.postMessage({ t: "stats" });
      await new Promise((r) => setTimeout(r, 50));
      // No reply = a build older than #352: substitute the handles sent `ev` (see header).
      seq.push(probe.stats ? { at, sequences: probe.stats.sequences, playbacks: probe.stats.playbacks, voices: probe.stats.voices, held: probe.stats.held, work: probe.stats.work, synths: probe.stats.synths } : { at, sequences: probe.evHandles.size, substitute: true });
    }
    await new Promise((r) => requestAnimationFrame(r));
  }
  clearTimeout(wakeTimer);
  const elapsedMs = performance.now() - start;

  // Per song, the synth of each play in order (MIDI plays only — PCM never touches a synth).
  const songs = new Map();
  for (const p of probe.playLog) if (p.midi) songs.set(p.song, [...(songs.get(p.song) ?? []), p]);
  const firstVsNext = [...songs.values()].filter((ps) => ps.length > 1 && ps.some((p) => p.sf !== ps[0].sf)).length;
  const midiPlays = probe.playLog.filter((p) => p.midi);
  const rms = perSecond.map((x) => (x && x[1] ? Math.sqrt(x[0] / x[1]) : 0));
  const mean = (a) => (a.length ? a.reduce((p, c) => p + c, 0) / a.length : 0);
  const pct = (a, p) => (a.length ? [...a].sort((x, y) => x - y)[Math.min(a.length - 1, Math.floor(a.length * p))] : null);
  let saves = null;
  if (!error && typeof emu.export_saves === "function") {
    const t = performance.now();
    for (let i = 0; i < 20; i++) saves = emu.export_saves();
    saves = { ms: (performance.now() - t) / 20, bytes: emu.has_saves() ? (saves?.length ?? 0) : 0 }; // an empty store still exports its 16-byte header
  }
  await ctx.close();
  // An instrumented build (scripts/present-path-instrument.mjs) publishes running sums: [paints, total ms, alloc bytes, alloc calls, stage ms × 8].
  const pp = globalThis.__wiePresentProbe;
  const per = (i) => (pp[i] * 1000) / pp[0]; // µs per paint
  return {
    error,
    plays: probe.plays,
    stops: probe.stops,
    evicts: probe.evicts,
    gains: [...probe.gains].sort((a, b) => a - b),
    worklet: probe.nodes.length > 0,
    seq,
    rmsMean: mean(rms),
    rmsSecondHalf: mean(rms.slice(Math.floor(rms.length / 2))),
    rmsMax: Math.max(0, ...rms),
    silentSeconds: rms.filter((v) => v < 1e-4).length,
    seconds: rms.length,
    rmsPerSecond: rms.map((v) => Math.round(v * 10000) / 10000),
    sfReady: probe.sfReady,
    midiPlays: midiPlays.length,
    sfPlays: midiPlays.filter((p) => p.sf).length,
    songs: songs.size,
    repeatedSongs: [...songs.values()].filter((ps) => ps.length > 1).length,
    firstVsNext,
    mixed: midiPlays.some((p) => p.sf) && midiPlays.some((p) => !p.sf),
    holdMaxMs: Math.max(0, ...midiPlays.map((p) => p.holdMs)),
    ticks: tickMs.length,
    busyPct: (busyMs * 100) / elapsedMs,
    busyMs,
    elapsedMs,
    identifyMs: ctorStart - tIdentify,
    ctorMs,
    firstPaintMs: probe.paintAt.length ? probe.paintAt[0] - ctorStart : null,
    bootTicks: boot?.ticks ?? null,
    bootBusyMs: boot?.busyMs ?? null,
    presentMs: probe.presentMs,
    presentBytes: probe.presentBytes,
    presentPath: pp && pp[0] ? { paints: pp[0], usPerPaint: per(1), convertUs: per(4) + per(5), imageDataUs: per(6), putImageDataUs: per(7), drawImageUs: per(8), allocBytesPerPaint: pp[2] / pp[0], allocCallsPerPaint: pp[3] / pp[0], shareOfTickPct: (pp[1] * 100) / busyMs } : null,
    isolated: crossOriginIsolated,
    wasmMemBoot,
    wasmMemEnd: memBytes(),
    keyToPaintN: keyToPaint.length,
    keyToPaintTicks: pct(keyToPaint.map((k) => k.ticks), 0.5),
    keyToPaintMs: pct(keyToPaint.map((k) => k.ms), 0.5),
    playTickMsMedian: pct(playTickMs, 0.5),
    playTickMsMax: playTickMs.length ? Math.max(...playTickMs) : null,
    tickMedianMs: pct(tickMs, 0.5),
    firstPlayMs,
    postBytes: probe.postBytes,
    postMs: probe.postMs,
    sends: probe.sends,
    resentBytes: probe.resentBytes,
    exportSavesMs: saves?.ms ?? null,
    exportSavesBytes: saves?.bytes ?? null,
    ...(savesUrl ? { savesImported: true } : {}), // absent without --import-saves: that output is as it was
    wakeTicks,
    margin: margin ?? null,
    paints: probe.paints,
    memLoad,
    memFirstPaint: firstPaint?.mem ?? null,
    memEnd: memBytes(),
    memSteps,
    buildMs,
    busyToFirstPaintMs: firstPaint?.busyMs ?? null,
    ticksToFirstPaint: firstPaint?.ticks ?? null,
    speed: appliedSpeed,
    paintsWindow: win ? probe.paintAt.filter((t) => t - start >= (win[0] * 1000) / rate && t - start < (win[1] * 1000) / rate).length : null,
    tickMaxMs: Math.round(Math.max(0, ...tickMs)),
    tickP99Ms: Math.round([...tickMs].sort((a, b) => a - b)[Math.floor(tickMs.length * 0.99)] ?? 0),
    ticksOver50Ms: tickMs.filter((v) => v > 50).length,
    achievedMedian: pct(achieved, 0.5),
    achievedMin: achieved.length ? Math.min(...achieved) : null,
    achievedUnder: achieved.length ? achieved.filter((v) => v < 0.9 * rate).length / achieved.length : null,
    frameMedianMs: Math.round(pct(frameMs, 0.5) ?? 0),
    frameP95Ms: Math.round(pct(frameMs, 0.95) ?? 0),
    frameMaxMs: Math.round(Math.max(0, ...frameMs)),
    // --json only. Frames that came a vsync or more late (interval > 1.5 × the median) of the `frames` counted,
    // and the tick's p95: how often a tick that ran past its budget cost the host a frame (docs/report/0654).
    framesLate: ((median) => frameMs.filter((v) => v > 1.5 * median).length)(pct(frameMs, 0.5) ?? 0), // the median once: per frame it was 10-15 % of a profiled run's busy time
    frames: frameMs.length,
    tickP95Ms: pct(tickMs, 0.95),
    playLog: probe.playLog,
    drops: probe.drops,
  };
};

const browserType = (await import("playwright"))[opt.browser];
const launchArgs = ["--autoplay-policy=no-user-gesture-required", "--disable-background-timer-throttling", "--disable-renderer-backgrounding"];
const pending = [];
// Game-major: the builds of one game run back to back, so a before/after pair shares the load.
const speeds = opt.speeds.length ? opt.speeds : [undefined];
const throttles = opt.throttles.length ? opt.throttles : [undefined];
const margins = opt.margins.length ? opt.margins : [undefined];
for (let g = 0; g < opt.games.length; g++)
  for (const c of throttles)
    for (const x of speeds) for (const m of margins) for (let w = 0; w < opt.wasm.length; w++) pending.push([w, g, x, c, pending.length, m]);
const runOne = ([w, g, x, c, , m]) =>
      (async () => {
        // One browser per run: nothing shared (audio thread, timers) between the runs being compared.
        const browser = await browserType.launch({ headless: true, args: opt.browser === "chromium" ? launchArgs : [] });
        try {
          const page = await browser.newPage();
          const pageErrors = [];
          page.on("pageerror", (e) => pageErrors.push(e.message));
          const cdp = c !== undefined || opt.cpuProfile ? await page.context().newCDPSession(page) : null;
          if (c !== undefined) {
            page.on("console", (m) => {
              if (m.text() === "audio-probe:built") cdp.send("Emulation.setCPUThrottlingRate", { rate: c }).catch(() => {});
            });
          }
          if (opt.cpuProfile) {
            await cdp.send("Profiler.enable");
            await cdp.send("Profiler.setSamplingInterval", { interval: 1000 });
            await cdp.send("Profiler.start");
          }
          await page.addInitScript(INIT);
          await page.goto(base + "/");
          let stuck;
          const hang = new Promise((_, reject) => {
            const runSecs = opt.window ? opt.window[1] : opt.secs; // b/x <= b: a speed is never below 1
            stuck = setTimeout(() => reject(new Error(`a tick never returned — the page did not answer ${runSecs + 60} s in`)), (runSecs + 60) * 1000);
          });
          const r = await Promise.race([hang, page.evaluate(RUN, {
            wasmIdx: w,
            gameIdx: g,
            gameName: path.basename(opt.games[g]),
            secs: opt.secs,
            keyMs: opt.keyMs,
            keysFromPaint: opt.keysFromPaint,
            keys: opt.keys,
            script: opt.script,
            statsEvery: opt.statsEvery,
            width: contract.screen.width,
            height: contract.screen.height,
            soundfontUrl: opt.soundfont ? "/soundfont" : undefined,
            savesUrl: opt.saves ? "/saves" : undefined,
            speed: x,
            window: opt.window,
            margin: m,
          })]).finally(() => clearTimeout(stuck));
          if (opt.cpuProfile) r.cpuProfile = selfTimes((await cdp.send("Profiler.stop")).profile);
          if (opt.shot) {
            const sha12 = createHash("sha256").update(readFileSync(opt.games[g])).digest("hex").slice(0, 12);
            mkdirSync(opt.shot, { recursive: true });
            await page.locator("canvas").screenshot({ path: path.join(opt.shot, `${path.basename(path.dirname(opt.wasm[w]))}-${sha12}${c === undefined ? "" : `-t${c}`}.png`) });
          }
          return { wasm: opt.wasm[w], game: opt.games[g], throttle: c ?? null, ...r, pageErrors };
        } catch (e) {
          return { wasm: opt.wasm[w], game: opt.games[g], throttle: c ?? null, error: String(e) };
        } finally {
          await browser.close();
        }
      })();
// At most --jobs browsers at once; results keep the (build × game) order.
const results = [];
await Promise.all(
  Array.from({ length: Math.min(opt.jobs, pending.length) }, async () => {
    while (pending.length) {
      const job = pending.shift();
      const i = job[4];
      results[i] = await runOne(job);
      if (opt.json) console.log(JSON.stringify(results[i]));
    }
  }),
);
server.close();

const f4 = (v) => (typeof v === "number" ? v.toFixed(4) : "-");
const mib = (v) => (typeof v === "number" ? (v / 2 ** 20).toFixed(1) : "-");
for (const r of results) {
  if (opt.json) continue; // printed as each run finished
  console.log(`\n■ ${path.basename(r.game)}  @ ${path.relative(root, r.wasm) || r.wasm}${r.speed ? `  ×${r.speed}` : ""}${r.throttle ? `  cpu/${r.throttle}` : ""}${r.margin !== undefined && opt.margins.length ? `  wake ${r.margin ?? "off"}` : ""}  [${opt.browser}]`);
  if (r.error) console.log(`  stopped: ${r.error}`);
  if (r.plays === undefined) continue;
  console.log(`  plays ${r.plays} · stops ${r.stops} · evicts ${r.evicts} · gains [${r.gains.join(", ")}] · worklet ${r.worklet ? "yes" : "NO"}`);
  console.log(`  seq ${r.seq.map((s) => `${s.at}s=${s.sequences}${s.substitute ? "*" : ""}`).join(" ") || "-"}${r.seq.some((s) => s.substitute) ? "   (* no stats reply — distinct handles sent `ev`)" : ""}`);
  console.log(`  MIDI plays ${r.midiPlays} (soundfont ${r.sfPlays}) · songs ${r.songs} (repeated ${r.repeatedSongs}) · first≠next ${r.firstVsNext} · mixed ${r.mixed} · hold max ${r.holdMaxMs} ms · dropped while held ${r.drops.length} · soundfont ${r.sfReady ? `${r.sfReady.ok ? "ready" : "failed"} at ${r.sfReady.at} ms` : "-"}`);
  console.log(`  busy ${r.busyPct.toFixed(1)}% · wake ticks ${r.wakeTicks}`);
  console.log(`  ticks ${r.ticks} · paints ${r.paints}${r.paintsWindow === null ? "" : ` (guest ${opt.window.join("–")} s: ${r.paintsWindow})`} · tick max ${r.tickMaxMs} ms · p99 ${r.tickP99Ms} ms · over 50 ms ${r.ticksOver50Ms}`);
  console.log(`  wasm memory MiB: loaded ${mib(r.memLoad)} · first paint ${mib(r.memFirstPaint)} · end ${mib(r.memEnd)} (${r.memSteps} sizes seen) · build ${r.buildMs.toFixed(1)} ms · main thread to first paint ${r.busyToFirstPaintMs === null ? "-" : `${r.busyToFirstPaintMs.toFixed(1)} ms in ${r.ticksToFirstPaint} ticks`}`);
  console.log(`  achieved median ${f4(r.achievedMedian)} · min ${f4(r.achievedMin)} · under 0.9×speed ${r.achievedUnder === null ? "-" : `${Math.round(r.achievedUnder * 100)}%`} · frame median ${r.frameMedianMs} ms · p95 ${r.frameP95Ms} ms · max ${r.frameMaxMs} ms`);
  const n1 = (v) => (typeof v === "number" ? v.toFixed(1) : "-");
  console.log(`  identify ${n1(r.identifyMs)} ms · constructor ${n1(r.ctorMs)} ms · first paint ${n1(r.firstPaintMs)} ms (${r.bootTicks ?? "-"} ticks, ${n1(r.bootBusyMs)} ms in tick) · present ${n1(r.presentMs)} ms / ${r.presentBytes} B · wasm memory ${r.wasmMemBoot ?? "-"} → ${r.wasmMemEnd ?? "-"} B`);
  console.log(`  key→paint ${r.keyToPaintN} keys: median ${r.keyToPaintTicks ?? "-"} ticks / ${n1(r.keyToPaintMs)} ms · play ticks median ${n1(r.playTickMsMedian)} ms (all ticks ${n1(r.tickMedianMs)}) · posted ${r.postBytes} B in ${n1(r.postMs)} ms (${r.sends} plays carried events · ${r.resentBytes} B of them a song already sent) · export_saves ${typeof r.exportSavesMs === "number" ? r.exportSavesMs.toFixed(3) : "-"} ms / ${r.exportSavesBytes ?? "-"} B${r.savesImported === undefined ? "" : ` · import_saves ${r.savesImported}`}`);
  if (r.presentPath) console.log(`  present path ${n1(r.presentPath.usPerPaint)} µs/paint (convert ${n1(r.presentPath.convertUs)} · new ImageData ${n1(r.presentPath.imageDataUs)} · putImageData ${n1(r.presentPath.putImageDataUs)} · drawImage ${n1(r.presentPath.drawImageUs)}) · alloc ${Math.round(r.presentPath.allocBytesPerPaint)} B in ${n1(r.presentPath.allocCallsPerPaint)} calls/paint · ${r.presentPath.shareOfTickPct.toFixed(2)}% of tick time${r.isolated ? "" : " · 100 µs clock (--isolated)"}`);
  console.log(`  rms mean ${f4(r.rmsMean)} · 2nd half ${f4(r.rmsSecondHalf)} · max ${f4(r.rmsMax)} · silent ${r.silentSeconds}/${r.seconds}s`);
  if (r.pageErrors?.length) console.log(`  page errors: ${r.pageErrors.slice(0, 3).join(" | ")}`);
}
process.exit(results.some((r) => r.plays === undefined) ? 1 : 0);
