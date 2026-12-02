#!/usr/bin/env node
// The fpperf-2026-12 campaign's ruler: one table of the engine-side items (E1–E5 · P1–P4 · A1–A5 · B1–B3), the
// segments between them (G1–G4) and the whole (ALL), measured on two engine builds side by side. Local only — the
// samples are game bytes (Constraint 9). Definitions, the pins' values and what each number cannot see:
// docs/report/0622.
//
//   node scripts/fpperf-sheet.mjs run <rev A> <rev B> <out dir> [--reps 2]
//        builds both (`perf-watch.sh build`, kept by sha12), then one `build-slot run --long` lease per rep
//        (≈ 21 min: native, browser, static), then writes <out dir>/sheet.tsv and sheet.md. Resumable: rows on disk
//        are not measured again.
//   node scripts/fpperf-sheet.mjs phase --out <dir> --a <build dir> --b <build dir> --rep <n>
//        [--axis native|browser|static] [--only <sha12,…>]   one lease's work (what `run` leases)
//   node scripts/fpperf-sheet.mjs sheet --out <dir> --a-rev <name> --b-rev <name> [--tsv <file>] [--md <file>]
//        [--same-engine yes]    A and B are one engine (a calibration run): the pair's own difference is noise too
//   node scripts/fpperf-sheet.mjs selftest            the buckets and the table on a made-up call graph (no game)
//
// <out dir> holds call graphs and a sample list with game paths: keep it under game_lab/ (git-ignored).
// A build dir is perf-watch's: `wie_validate` + `wasm/`. Side A and side B of a sample always run AT THE SAME TIME.
//
// Three axes:
//   native   `WIE_AOT=off wie_validate --timeout 60 --max-ticks 100000000000 --pacing 0`, no keys (perf-watch's native
//            run), under `/usr/bin/time -l -p` with `/usr/bin/sample <pid> 56 1` attached. The emulator thread's
//            samples are split into BUCKETS (the rule is on the table).
//            This runner never sleeps, so the CPU seconds it gets are the scheduler's share, not work done
//            (docs/report/0588 §4): every value is a share, or CPU ms per 1000 paints —
//              bucket ms / 1000 paints = bucket samples ÷ thread samples × CPU ms ÷ paints × 1000
//              bucket share            = bucket samples ÷ engine work, where engine work = thread − spin − validator
//            (spin = the runner reading the clock while the guest sleeps; validator = HeadlessScreen's own frame
//            statistics — neither exists in the browser host). Per-paint values need a deadline run with ≥ 100 paints.
//            A sample with `keys` + `from` (the SKT 3D one) adds `--inject --keep-timeout --keys <file> --pacing <from>`
//            and is measured from <from> s on: `sample` attaches then, CPU is the run's total less `ps -o cputime=`
//            read at that moment, paints and GCs are the pacing window's.
//   browser  `audio-probe.mjs --json --secs 60 --jobs 2 --wasm A --wasm B` (headless Chromium, the shell's wasm path,
//            the default key cycle); the two key-driven fixtures run 20 s. Times are the page's clock: read A against
//            B inside one row pair and quote load1.
//   static   (no game) `wasm-size.mjs` once and `wasm-compile-probe.mjs --browser chromium --reps 3`.
// A bucket row is kept only where that bucket is ≥ 0.5 % of engine work on some side: below that the ratio is noise.
// The table gives, per row, the mean of the reps and their spread (± half the range, % of the mean), and the largest
// |B/A − 1| any one rep's pair showed. The threshold to call a change is max(5 %, 2 × spread) — the campaign's 5 %
// where the ruler is finer than that; with --same-engine the pair difference is noise and raises it the same way.
import { execFileSync, spawn, spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { appendFileSync, existsSync, mkdirSync, readFileSync, readdirSync, realpathSync, statSync, writeFileSync } from 'node:fs';
import { homedir, loadavg } from 'node:os';
import { basename, dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { SAMPLES as WATCH } from './perf-watch.mjs';

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const SELF = fileURLToPath(import.meta.url);
// perf-watch's samples, plus the one corpus title that calls the SKT 3D classes (A5; it sits in game_lab/broken)
// and the two committed key-driven fixtures (they paint only in answer to a key — A4 · G2).
const SAMPLES = [
  ...WATCH,
  // `keys` + `from`: its 3D scene is behind a menu, so this sample runs a key script and everything it reports (call
  // graph, CPU, paints, GCs) is the window from `from` seconds on — the stage. Unkeyed it never enters the renderer.
  { sha12: '71d1d8235bd1', platform: 'skt', axes: ['native'], keys: 'docs/keys/skt-71d1d8235bd1-dance.keys', from: 16 },
  { sha12: 'keydraw_ktf', platform: 'ktf', axes: ['browser'], fixture: 'test_data/keydraw_ktf.zip' },
  { sha12: 'keydraw_lgt', platform: 'lgt', axes: ['browser'], fixture: 'test_data/keydraw_lgt.zip' },
];
const FLOOR = 5; // percent — the campaign's threshold
const MIN_SHARE = 0.5; // percent of engine work under which a bucket row is dropped

// [bucket, a frame name matches, layer?]. Names are demangled Rust paths. Two kinds:
//   an API bucket owns everything under its outermost frame — a canvas call's array writes are canvas, whether
//   Java or the ARM core does them (the first API frame from the root wins; two on one frame: this order);
//   a LAYER bucket (the engine's own tiers, which call each other both ways — the event loop runs the game that
//   runs the event loop) gets a sample only when no API frame is on the stack, and then the INNERMOST layer wins.
export const BUCKETS = [
  ['spin', /^(mach_absolute_time|clock_gettime|__commpage_gettimeofday|<?std::time::|<std::sys::pal::unix::time::Timespec>)|HeadlessPlatform as wie_backend::platform::Platform>::now/],
  ['validator', /HeadlessScreen|frame_richness|wie_validate::(has_content|luma)/],
  // The SKT 3D classes whole, not the rasterizer alone: `m.XO_World.draw` copies the model out of the JVM and composites
  // the frame onto the canvas itself — two thirds of its time before docs/report/0640, none of it under `mascot::`.
  ['mascot', /wie_skvm::mascot|wie_skvm::classes::m::|::m3d::/],
  ['draw', /wie_backend::canvas|api::graphics::framebuffer|lcdui::image::|^<?(image|png|fdeflate|zune_\w+|jpeg_decoder|ab_glyph\w*|ttf_parser)::/],
  ['audio', /wie_backend::system::audio|audio_formats|smaf|::midi|AudioSink|api::media|audio_clip/i],
  ['save', /DatabaseRepository|::database::|::rms::|RecordStore|record_store/],
  ['event', /event_queue|EventQueue|::timer::|speed_clock/, true],
  ['archive', /^<?zip::|wie_identify|miniz_oxide::inflate|flate2|ZipArchive/],
  ['classload', /ClassLoader|class_loader|define_class|jvm_bytecode::class_definition|classfile::|find_resource/],
  ['gc', /guest_roots|collect_garbage|::gc::|garbage_collect/],
  ['jvm', /^<?<?(jvm|jvm_bytecode|jvm_class_proto|rustjava_runtime|java_runtime|wie_jvm_support|wie_midp|wie_skvm|wie_wipi_java)::|jvm_support|jvm::jvm::Jvm/, true],
  ['arm', /wie_core_arm|arm32_cpu|armv4t_emu|ArmEngine/, true],
  ['executor', /wie_backend::executor|wie_backend::system::System|task_runner|TaskRunner|Emulator>::tick/, true],
];
// The runner's own empty pass while every guest thread sleeps: self time of these frames is spin too.
const SPIN_SELF = /^(<wie_backend::system::System>::tick_for|wie_validate::run|<wie_backend::executor::Executor>::(next_wake|next_due)|<wie_validate::HeadlessPlatform as wie_backend::platform::Platform>::(in_wake_tick|wake_margin_ms))$/;

// text: `sample`'s report, demangled. -> { total, share: { bucket: samples, other } } of the emulator thread.
export function aggregate(text) {
  const body = text.slice(text.indexOf('Call graph:'), text.includes('Total number in stack') ? text.indexOf('Total number in stack') : undefined);
  const threads = [];
  for (const line of body.split('\n')) {
    const m = /^([\s+!:|]*?)(\d+) (.*)$/.exec(line);
    if (!m) continue;
    const name = m[3].replace(/\s+\(in [^)]*\).*$/, '').trim();
    if (/^Thread_/.test(name)) threads.push({ name, count: Number(m[2]), nodes: [] });
    else threads.at(-1)?.nodes.push({ depth: m[1].length, count: Number(m[2]), name });
  }
  // The emulator runs on a spawned thread: the one with the deepest tree that is not the main thread.
  const t = threads.filter((x) => !/main-thread/.test(x.name)).sort((a, b) => b.nodes.length - a.nodes.length)[0];
  if (!t) return null;
  const share = Object.fromEntries([...BUCKETS.map(([k]) => [k, 0]), ['other', 0]]);
  const stack = []; // { depth, api: the outermost API bucket on the path, layer: the innermost layer bucket } (-1 = none)
  t.nodes.forEach((n, i) => {
    while (stack.length && stack.at(-1).depth >= n.depth) stack.pop();
    const up = stack.at(-1) ?? { api: -1, layer: -1 };
    const own = BUCKETS.findIndex(([, re]) => re.test(n.name));
    const isLayer = own >= 0 && BUCKETS[own][2];
    const api = up.api >= 0 ? up.api : own >= 0 && !isLayer ? own : -1;
    const layer = isLayer ? own : up.layer;
    const best = api >= 0 ? api : layer >= 0 ? layer : 99;
    stack.push({ depth: n.depth, api, layer });
    const kid = t.nodes[i + 1]?.depth > n.depth ? t.nodes[i + 1].depth : -1;
    let self = n.count;
    for (let j = i + 1; j < t.nodes.length && t.nodes[j].depth > n.depth; j++) if (t.nodes[j].depth === kid) self -= t.nodes[j].count;
    if (self <= 0) return;
    const k = best > 0 && SPIN_SELF.test(n.name) ? 'spin' : best < 99 ? BUCKETS[best][0] : 'other';
    share[k] += self;
  });
  return { total: t.count, share };
}

// One native run -> { metric name: value }. r: { cpuMs, paints, ticks, stop, footprint, pacing, total, share }.
export function nativeValues(r) {
  const v = {};
  if (!(r.cpuMs > 0)) return v;
  v.native_peak_footprint_bytes = r.footprint ?? null;
  if (r.stop === 'deadline' || r.stop === 'max-ticks') v.cpu_ms_per_50m_ticks = r.ticks >= 100 ? Math.round((r.cpuMs * 50e6) / r.ticks) : null;
  const drew = r.stop === 'deadline' && r.paints >= 100;
  // The other pacing fields (timer lateness, starved ticks) are wall-clock under a starved host: kept in rows.jsonl, not in the table.
  if (r.pacing && drew) v.gc_count_per_1000_paints = round((r.pacing.gcs * 1000) / r.paints, 1);
  if (!r.total) return v;
  const work = r.total - r.share.spin - r.share.validator;
  if (drew) v.engine_work_cpu_ms_per_1000_paints = Math.round((work / r.total) * r.cpuMs * 1000 / r.paints);
  for (const [k] of BUCKETS.slice(2)) {
    v[`${k}_share_pct`] = work > 0 ? round((100 * r.share[k]) / work, 2) : null;
    if (drew) v[`${k}_cpu_ms_per_1000_paints`] = Math.round((r.share[k] / r.total) * r.cpuMs * 1000 / r.paints);
  }
  return v;
}

// One audio-probe run -> { metric name: value }.
export function browserValues(r) {
  if (r.error || !(r.elapsedMs > 0)) return {};
  const per = (x) => (r.paints >= 10 && x !== null && x !== undefined ? round((x * 1000) / r.paints, 1) : null);
  const boot = r.bootBusyMs === null || r.bootBusyMs === undefined ? null : round(r.ctorMs + r.bootBusyMs, 1);
  return {
    browser_paints_per_60s: r.paints,
    tick_busy_pct: round(r.busyPct, 2),
    engine_busy_s_per_60s: round((r.busyMs / r.elapsedMs) * 60, 2),
    busy_ms_per_1000_paints: per(r.busyMs),
    present_ms_per_1000_paints: per(r.presentMs),
    present_bytes_per_paint: r.paints ? Math.round(r.presentBytes / r.paints) : null,
    wasm_memory_bytes_boot: r.wasmMemBoot,
    wasm_memory_bytes_end: r.wasmMemEnd,
    identify_ms: round(r.identifyMs, 1),
    constructor_ms: round(r.ctorMs, 1),
    boot_engine_ms_to_first_paint: boot,
    boot_ticks_to_first_paint: r.bootTicks,
    first_paint_wall_ms: r.firstPaintMs === null ? null : round(r.firstPaintMs, 1),
    key_to_paint_ticks: r.keyToPaintN >= 5 ? r.keyToPaintTicks : null,
    key_to_paint_ms: r.keyToPaintN >= 5 ? round(r.keyToPaintMs, 1) : null,
    plays_per_60s: r.plays,
    play_tick_ms_median: r.playTickMsMedian === null ? null : round(r.playTickMsMedian, 2),
    worklet_hold_max_ms: r.midiPlays ? r.holdMaxMs : null,
    audio_post_bytes_per_60s: r.plays ? r.postBytes : null,
    export_saves_ms: r.exportSavesBytes ? round(r.exportSavesMs, 3) : null,
    export_saves_bytes: r.exportSavesBytes || null,
  };
}

// The sheet: [item, metric, unit, axis, which samples, source value name, what it is]. `bucket: true` rows obey MIN_SHARE.
const arm = (s) => s.platform === 'ktf' || s.platform === 'lgt';
const plat = (p) => (s) => s.platform === p && !s.fixture;
const game = (s) => !s.fixture;
const fixture = (s) => !!s.fixture;
const CMD = {
  native: 'WIE_AOT=off /usr/bin/time -l -p <build>/wie_validate --timeout 60 --max-ticks 100000000000 --pacing 0 <game> + /usr/bin/sample <pid> 56 1',
  browser: 'node scripts/audio-probe.mjs --json --secs 60 --jobs 2 --wasm <A>/wasm --wasm <B>/wasm <game>',
  keyed: 'WIE_AOT=off /usr/bin/time -l -p <build>/wie_validate --timeout 60 --max-ticks 100000000000 --pacing <from> --inject --keep-timeout --keys <keys> <game> + ps -o cputime= at <from> s + /usr/bin/sample <pid> <58 − from> 1',
  fixture: 'node scripts/audio-probe.mjs --json --secs 20 --jobs 2 --wasm <A>/wasm --wasm <B>/wasm test_data/<fixture>.zip',
  size: 'node scripts/wasm-size.mjs <build>/wasm/wie_web_bg.wasm --json',
  compile: 'node scripts/wasm-compile-probe.mjs --browser chromium --reps 3 <A>/wasm <B>/wasm',
};
export const SHEET = [
  ['E1', 'arm_cpu_ms_per_1000_paints', 'ms', 'native', arm, 'arm_cpu_ms_per_1000_paints', { bucket: 'arm' }],
  ['E1', 'arm_share_of_engine_work', 'pct', 'native', arm, 'arm_share_pct', { bucket: 'arm' }],
  ['E2', 'interp_busy_ms_per_1000_paints', 'ms', 'browser', (s) => arm(s) && game(s), 'busy_ms_per_1000_paints'],
  ['E2', 'browser_paints_per_60s', 'paints', 'browser', (s) => arm(s) && game(s), 'browser_paints_per_60s', { higher: true }],
  ['E3', 'executor_cpu_ms_per_1000_paints', 'ms', 'native', game, 'executor_cpu_ms_per_1000_paints', { bucket: 'executor' }],
  ['E3', 'idle_cpu_ms_per_50m_ticks', 'ms', 'native', (s) => s.sha12 === '8238f5449347', 'cpu_ms_per_50m_ticks'],
  ['E3', 'tick_busy_pct', 'pct', 'browser', game, 'tick_busy_pct'],
  ['E4', 'native_peak_footprint_bytes', 'B', 'native', game, 'native_peak_footprint_bytes'],
  ['E4', 'wasm_memory_bytes_boot', 'B', 'browser', game, 'wasm_memory_bytes_boot'],
  ['E4', 'wasm_memory_bytes_end', 'B', 'browser', game, 'wasm_memory_bytes_end'],
  ['E5', 'jvm_cpu_ms_per_1000_paints', 'ms', 'native', game, 'jvm_cpu_ms_per_1000_paints', { bucket: 'jvm' }],
  ['E5', 'jvm_share_of_engine_work', 'pct', 'native', game, 'jvm_share_pct', { bucket: 'jvm' }],
  ['E5', 'gc_count_per_1000_paints', 'count', 'native', (s) => s.platform === 'j2me' || s.platform === 'skt', 'gc_count_per_1000_paints'],
  ['P1', 'boot_engine_ms_to_first_paint', 'ms', 'browser', plat('ktf'), 'boot_engine_ms_to_first_paint'],
  ['P1', 'boot_ticks_to_first_paint', 'ticks', 'browser', plat('ktf'), 'boot_ticks_to_first_paint'],
  ['P2', 'boot_engine_ms_to_first_paint', 'ms', 'browser', plat('lgt'), 'boot_engine_ms_to_first_paint'],
  ['P2', 'boot_ticks_to_first_paint', 'ticks', 'browser', plat('lgt'), 'boot_ticks_to_first_paint'],
  ['P3', 'boot_engine_ms_to_first_paint', 'ms', 'browser', (s) => plat('skt')(s) || plat('j2me')(s), 'boot_engine_ms_to_first_paint'],
  ['P3', 'boot_ticks_to_first_paint', 'ticks', 'browser', (s) => plat('skt')(s) || plat('j2me')(s), 'boot_ticks_to_first_paint'],
  ['P3', 'classload_share_of_engine_work', 'pct', 'native', game, 'classload_share_pct', { bucket: 'classload' }],
  ['P4', 'identify_ms', 'ms', 'browser', game, 'identify_ms'],
  ['P4', 'constructor_ms', 'ms', 'browser', game, 'constructor_ms'],
  ['P4', 'archive_share_of_engine_work', 'pct', 'native', game, 'archive_share_pct', { bucket: 'archive' }],
  ['A1', 'draw_path_cpu_ms_per_1000_paints', 'ms', 'native', game, 'draw_cpu_ms_per_1000_paints', { bucket: 'draw' }],
  ['A1', 'draw_path_share_of_engine_work', 'pct', 'native', game, 'draw_share_pct', { bucket: 'draw' }],
  ['A2', 'audio_cpu_ms_per_1000_paints', 'ms', 'native', game, 'audio_cpu_ms_per_1000_paints', { bucket: 'audio' }],
  ['A2', 'audio_share_of_engine_work', 'pct', 'native', game, 'audio_share_pct', { bucket: 'audio' }],
  ['A2', 'plays_per_60s', 'count', 'browser', game, 'plays_per_60s', { neutral: true }],
  ['A3', 'export_saves_ms', 'ms', 'browser', game, 'export_saves_ms'],
  ['A3', 'export_saves_bytes', 'B', 'browser', game, 'export_saves_bytes', { neutral: true }],
  ['A3', 'save_share_of_engine_work', 'pct', 'native', game, 'save_share_pct', { bucket: 'save' }],
  ['A4', 'key_to_paint_ticks', 'ticks', 'browser', fixture, 'key_to_paint_ticks'],
  ['A4', 'key_to_paint_ms', 'ms', 'browser', fixture, 'key_to_paint_ms'],
  ['A4', 'event_share_of_engine_work', 'pct', 'native', game, 'event_share_pct', { bucket: 'event' }],
  ['A5', 'mascot_cpu_ms_per_1000_paints', 'ms', 'native', (s) => s.sha12 === '71d1d8235bd1', 'mascot_cpu_ms_per_1000_paints'],
  ['A5', 'mascot_share_of_engine_work', 'pct', 'native', (s) => s.sha12 === '71d1d8235bd1', 'mascot_share_pct'],
  ['B1', 'present_ms_per_1000_paints', 'ms', 'browser', game, 'present_ms_per_1000_paints'],
  ['B1', 'present_bytes_per_paint', 'B', 'browser', game, 'present_bytes_per_paint'],
  ['B1', 'browser_paints_per_60s', 'paints', 'browser', game, 'browser_paints_per_60s', { higher: true }],
  ['B2', 'audio_post_bytes_per_60s', 'B', 'browser', game, 'audio_post_bytes_per_60s'],
  ['B2', 'worklet_hold_max_ms', 'ms', 'browser', game, 'worklet_hold_max_ms'],
  ['B3', 'wasm_raw', 'B', 'static', null, 'wasm_raw'],
  ['B3', 'wasm_brotli', 'B', 'static', null, 'wasm_brotli'],
  ['B3', 'glue_raw', 'B', 'static', null, 'glue_raw'],
  ['B3', 'compile_chromium_ms', 'ms', 'static', null, 'compile_chromium_ms'],
  ['B3', 'init_chromium_ms', 'ms', 'static', null, 'init_chromium_ms'],
  ['G1', 'first_paint_engine_ms', 'ms', 'browser', game, 'boot_engine_ms_to_first_paint'],
  ['G1', 'first_paint_wall_ms', 'ms', 'browser', game, 'first_paint_wall_ms'],
  ['G2', 'key_to_paint_ticks', 'ticks', 'browser', fixture, 'key_to_paint_ticks'],
  ['G2', 'key_to_paint_ms', 'ms', 'browser', fixture, 'key_to_paint_ms'],
  ['G3', 'export_saves_ms', 'ms', 'browser', game, 'export_saves_ms'],
  ['G3', 'export_saves_bytes', 'B', 'browser', game, 'export_saves_bytes', { neutral: true }],
  ['G4', 'play_tick_ms_median', 'ms', 'browser', game, 'play_tick_ms_median'],
  ['G4', 'worklet_hold_max_ms', 'ms', 'browser', game, 'worklet_hold_max_ms'],
  ['ALL', 'engine_busy_s_per_60s', 's', 'browser', game, 'engine_busy_s_per_60s'],
  // A title that fills the frame budget holds the same seconds whatever the engine costs and draws fewer frames: per paint.
  ['ALL', 'engine_busy_ms_per_1000_paints', 'ms', 'browser', game, 'busy_ms_per_1000_paints'],
  ['ALL', 'engine_work_cpu_ms_per_1000_paints', 'ms', 'native', game, 'engine_work_cpu_ms_per_1000_paints'],
];
export const ITEMS = [...new Set(SHEET.map((r) => r[0]))];

const round = (v, d) => (typeof v === 'number' && Number.isFinite(v) ? Math.round(v * 10 ** d) / 10 ** d : null);
const mean = (a) => a.reduce((p, c) => p + c, 0) / a.length;

// rows: { axis, rep, sample, side: 'a'|'b', load1, v: { name: value } } -> the table's rows, both sides.
// A cell nobody could measure stays in the table as value null with a note: a sheet with a hole says so.
export function sheet(rows, samples = SAMPLES, sameEngine = false) {
  const out = [];
  for (const [item, metric, unit, axis, pick, src, opt = {}] of SHEET) {
    const subjects = axis === 'static' ? [{ sha12: '-' }] : samples.filter((s) => s.axes.includes(axis) && pick(s));
    const kept = [];
    let seen = 0; // the largest share of this row's bucket on any sample that ran
    for (const s of subjects) {
      const cells = ['a', 'b'].map((side) => {
        const got = rows.filter((r) => r.axis === axis && r.sample === s.sha12 && r.side === side);
        const vals = got.map((r) => r.v[src]).filter((x) => typeof x === 'number');
        const m = vals.length ? mean(vals) : null;
        const spread = vals.length > 1 && m ? round((100 * (Math.max(...vals) - Math.min(...vals))) / 2 / Math.abs(m), 1) : null;
        const share = opt.bucket ? got.map((r) => r.v[`${opt.bucket}_share_pct`]).filter((x) => typeof x === 'number') : [];
        return { side, value: m === null ? null : round(m, 3), reps: vals.length, spread, load1: got.length ? round(mean(got.map((r) => r.load1)), 1) : null, share: share.length ? Math.max(...share) : null, ran: got.length };
      });
      // A bucket that is not there on this sample (under MIN_SHARE on both sides) is not this item's sample,
      // and a title that does not draw has no per-paint value: neither is a hole in the table.
      if (opt.bucket && cells.some((c) => c.ran)) seen = Math.max(seen, ...cells.map((c) => c.share ?? 0));
      if (opt.bucket && cells.some((c) => c.ran) && cells.every((c) => !(c.share >= MIN_SHARE))) continue;
      if (src.endsWith('_per_1000_paints') && cells.every((c) => c.ran && !c.reps)) continue;
      const spread = Math.max(...cells.map((c) => c.spread ?? 0));
      const of = (side, rep) => rows.find((r) => r.axis === axis && r.sample === s.sha12 && r.side === side && r.rep === rep)?.v[src];
      const pairs = [...new Set(rows.map((r) => r.rep))].map((rep) => [of('a', rep), of('b', rep)]).filter(([a, b]) => typeof a === 'number' && typeof b === 'number' && a !== 0);
      const pair = pairs.length ? round(Math.max(...pairs.map(([a, b]) => Math.abs((100 * (b - a)) / a))), 1) : null;
      for (const c of cells) {
        const note = c.value !== null ? (c.reps < 2 ? '1 rep: no spread' : '') : c.ran ? 'unmeasured: the run gave no value (see the report)' : 'unmeasured: not run';
        kept.push({ item, metric, unit, sample: s.sha12, side: c.side, value: c.value, load1: c.load1, cmd: CMD[axis === 'static' ? (src.startsWith('wasm') || src.startsWith('glue') ? 'size' : 'compile') : s.fixture ? 'fixture' : s.keys ? 'keyed' : axis], spread: c.spread, pair, threshold: c.value === null ? null : round(Math.max(FLOOR, 2 * spread, sameEngine ? 2 * (pair ?? 0) : 0), 1), note, ...opt });
      }
    }
    if (!kept.length) kept.push({ item, metric, unit, sample: '-', side: '-', value: null, load1: null, cmd: CMD[axis] ?? '', spread: null, pair: null, threshold: null, note: opt.bucket ? `unmeasured: no sample spends ${MIN_SHARE} % of engine work here (largest ${seen} %)` : 'unmeasured: no sample' });
    out.push(...kept);
  }
  return out;
}

// --- measuring -------------------------------------------------------------------------------------------
const sh = (cmd, args, opts = {}) =>
  new Promise((res) => {
    const p = spawn(cmd, args, { stdio: ['ignore', 'pipe', 'pipe'], ...opts });
    let out = '';
    let err = '';
    p.stdout.on('data', (d) => (out += d));
    p.stderr.on('data', (d) => (err = (err + d).slice(-20000)));
    p.on('close', (code) => res({ code, out, err, pid: p.pid }));
    opts.started?.(p.pid);
  });
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function nativeOne(dir, path, raw, { keys, from = 0 } = {}) {
  let sampled = Promise.resolve();
  let cpuBefore = 0; // CPU ms the process had spent when the window opened
  const run = sh('/usr/bin/time', ['-l', '-p', join(dir, 'wie_validate'), '--timeout', '60', '--max-ticks', '100000000000', '--pacing', String(from), ...(keys ? ['--inject', '--keep-timeout', '--keys', join(ROOT, keys)] : []), path], {
    env: { ...process.env, WIE_AOT: 'off', RUST_MIN_STACK: '4194304' },
    started: (timePid) => {
      sampled = sleep(from * 1000 || 1500).then(async () => {
        const pid = spawnSync('/usr/bin/pgrep', ['-P', String(timePid)]).stdout.toString().trim().split('\n')[0];
        if (!pid) return;
        // `ps` cputime is [h:]m:s.cc
        if (from) cpuBefore = spawnSync('/bin/ps', ['-o', 'cputime=', '-p', pid]).stdout.toString().trim().split(':').reduce((t, x) => t * 60 + Number(x), 0) * 1000;
        await sh('/usr/bin/sample', [pid, String(from ? 58 - from : 56), '1', '-file', raw]);
      });
    },
  });
  const [{ out, err }] = await Promise.all([run, sampled]);
  const line = out.trim().split('\n').reverse().find((l) => l.startsWith('{'));
  if (!line) return { note: 'no result line' };
  const j = JSON.parse(line);
  const num = (re) => Number(re.exec(err)?.[1]);
  const r = { stop: j.stop, ticks: j.ticks, paints: from ? j.pacing?.paints : j.paints, ms: j.ms, pacing: j.pacing ?? null, cpuMs: Math.round((num(/^user\s+([\d.]+)/m) + num(/^sys\s+([\d.]+)/m)) * 1000 - cpuBefore), footprint: num(/(\d+)\s+peak memory footprint/) || null };
  if (existsSync(raw)) Object.assign(r, aggregate(execFileSync('xcrun', ['llvm-cxxfilt'], { input: readFileSync(raw), maxBuffer: 1 << 30 }).toString()));
  return r;
}

async function browserPair(a, b, s) {
  const { out, err, code } = await sh(process.execPath, [join(ROOT, 'scripts/audio-probe.mjs'), '--json', '--secs', s.fixture ? '20' : '60', '--jobs', '2', '--wasm', join(a, 'wasm'), '--wasm', join(b, 'wasm'), s.path]);
  const runs = out.trim().split('\n').filter((l) => l.startsWith('{')).map((l) => JSON.parse(l));
  return [a, b].map((dir) => runs.find((x) => x.wasm === resolve(dir, 'wasm')) ?? { error: `audio-probe rc=${code} ${err.trim().split('\n').at(-1) ?? ''}`.slice(0, 200) });
}

async function staticPair(a, b, rep) {
  const v = [{}, {}];
  [a, b] = [join(a, 'wasm'), join(b, 'wasm')];
  [a, b].forEach((dir, i) => {
    if (rep === 1) {
      const j = JSON.parse(execFileSync(process.execPath, [join(ROOT, 'scripts/wasm-size.mjs'), join(dir, 'wie_web_bg.wasm'), '--json'], { maxBuffer: 1 << 28 }).toString());
      Object.assign(v[i], { wasm_raw: j.raw, wasm_brotli: j.brotli, glue_raw: statSync(join(dir, 'wie_web.js')).size });
    }
  });
  const { out } = await sh(process.execPath, [join(ROOT, 'scripts/wasm-compile-probe.mjs'), '--browser', 'chromium', '--reps', '3', a, b]);
  [a, b].forEach((dir, i) => {
    const m = out.split('\n').map((l) => /^chromium\s+compile\s+(\d+) \/\s*\d+\s+init\s+(\d+) \/\s*\d+\s+(.*)$/.exec(l)).find((x) => x && x[3].trim() === resolve(dir));
    if (m) Object.assign(v[i], { compile_chromium_ms: Number(m[1]), init_chromium_ms: Number(m[2]) });
  });
  return v;
}

function resolveSamples(out) {
  const file = join(out, 'samples.json');
  if (existsSync(file)) return JSON.parse(readFileSync(file, 'utf8'));
  const dirs = (process.env.WIE_CORPUS ?? `${ROOT}/game_lab/working ${ROOT}/game_lab/broken`).split(' ').concat(process.env.WIE_OSS_JARS ?? join(homedir(), 'work/oss-j2me-lab/jars'));
  const found = new Map();
  const walk = (d) => {
    for (const n of readdirSync(d)) {
      const p = join(d, n);
      if (statSync(p).isDirectory()) walk(p);
      else if (/\.(zip|jar|jad)$/i.test(n)) found.set(createHash('sha256').update(readFileSync(p)).digest('hex').slice(0, 12), p);
    }
  };
  for (const d of dirs) if (existsSync(d)) walk(resolve(d));
  const list = SAMPLES.map((s) => ({ sha12: s.sha12, path: s.fixture ? join(ROOT, s.fixture) : (found.get(s.sha12) ?? null) }));
  mkdirSync(out, { recursive: true });
  writeFileSync(file, JSON.stringify(list, null, 1) + '\n');
  return list;
}

const readRows = (out) => (existsSync(join(out, 'rows.jsonl')) ? readFileSync(join(out, 'rows.jsonl'), 'utf8').split('\n').filter(Boolean).map((l) => JSON.parse(l)) : []);

async function phase(o) {
  for (const axis of o.axis ? [o.axis] : ['native', 'browser', 'static']) await phaseAxis({ ...o, axis });
}

async function phaseAxis(o) {
  const paths = new Map(resolveSamples(o.out).map((s) => [s.sha12, s.path]));
  const rep = Number(o.rep);
  const only = o.only ? new Set(o.only.split(',')) : null;
  const done = new Set(readRows(o.out).filter((r) => r.axis === o.axis && r.rep === rep).map((r) => r.sample));
  const put = (sample, load1, pair, values) =>
    pair.forEach((r, i) => appendFileSync(join(o.out, 'rows.jsonl'), JSON.stringify({ axis: o.axis, rep, sample, side: 'ab'[i], load1, v: values(r), raw: { ...r, share: undefined, playLog: undefined, rmsPerSecond: undefined, seq: undefined, game: undefined } }) + '\n'));
  if (o.axis === 'static') {
    if (!only && !done.has('-')) put('-', round(loadavg()[0], 1), await staticPair(o.a, o.b, rep), (v) => v);
    return;
  }
  for (const s of SAMPLES) {
    const path = paths.get(s.sha12);
    if (!s.axes.includes(o.axis) || (only && !only.has(s.sha12)) || done.has(s.sha12) || !path) continue;
    const load1 = round(loadavg()[0], 1);
    if (o.axis === 'native') {
      mkdirSync(join(o.out, 'raw'), { recursive: true });
      const pair = await Promise.all([o.a, o.b].map((dir, i) => nativeOne(dir, path, join(o.out, 'raw', `${s.sha12}.${'ab'[i]}.rep${rep}.sample.txt`), s)));
      put(s.sha12, load1, pair, nativeValues);
      appendFileSync(join(o.out, 'shares.jsonl'), JSON.stringify({ rep, sample: s.sha12, a: pair[0].share && { total: pair[0].total, ...pair[0].share }, b: pair[1].share && { total: pair[1].total, ...pair[1].share } }) + '\n');
    } else put(s.sha12, load1, await browserPair(o.a, o.b, { ...s, path }), browserValues);
    console.error(`fpperf-sheet: ${o.axis} rep ${rep} ${s.sha12} load1=${load1}`);
  }
}

function write(o) {
  const table = sheet(readRows(o.out), SAMPLES, !!o['same-engine']);
  const rev = { a: o['a-rev'], b: o['b-rev'], '-': '-' };
  const tsv = ['item\tmetric\tunit\tsample_sha12\trev\tvalue\tload1\tcmd\tspread_pct\tpair_delta_pct\tthreshold_pct\tnote', ...table.map((r) => [r.item, r.metric, r.unit, r.sample, rev[r.side], r.value ?? 'NA', r.load1 ?? 'NA', r.cmd, r.spread ?? 'NA', r.pair ?? 'NA', r.threshold ?? 'NA', r.note].join('\t'))];
  writeFileSync(o.tsv ?? join(o.out, 'sheet.tsv'), tsv.join('\n') + '\n');
  const L = [`| item | metric | unit | sample | \`${rev.a}\` | \`${rev.b}\` | Δ% (B vs A) | ±% | 짝 최대 \|Δ\|% | 문턱 % | load1 |`, '|---|---|---|---|---:|---:|---:|---:|---:|---:|---:|'];
  for (const a of table.filter((r) => r.side !== 'b')) {
    const b = table.find((r) => r.side === 'b' && r.item === a.item && r.metric === a.metric && r.sample === a.sample);
    const d = a.value && b?.value !== null && b ? round((100 * (b.value - a.value)) / Math.abs(a.value), 1) : null;
    const cell = (r) => (r?.value ?? (r ? `못 쟀다(${r.note.replace('unmeasured: ', '')})` : '–'));
    L.push(`| ${a.item} | ${a.metric} | ${a.unit} | \`${a.sample}\` | ${cell(a)} | ${cell(b)} | ${d ?? '–'} | ${Math.max(a.spread ?? 0, b?.spread ?? 0) || '–'} | ${a.pair ?? '–'} | ${a.threshold ?? '–'} | ${a.load1 ?? '–'} |`);
  }
  writeFileSync(o.md ?? join(o.out, 'sheet.md'), L.join('\n') + '\n');
  const holes = ITEMS.filter((i) => !table.some((r) => r.item === i && r.value !== null));
  console.log(`fpperf-sheet: ${table.length} rows · items ${ITEMS.length} · items with no measured row: ${holes.join(',') || 'none'}`);
}

function run([revA, revB, out], o) {
  if (!revA || !revB || !out) usage();
  const build = (rev) => execFileSync('bash', [join(ROOT, 'scripts/perf-watch.sh'), 'build', rev], { stdio: ['ignore', 'pipe', 'inherit'] }).toString().trim().split('\n').at(-1);
  const [a, b] = [build(revA), build(revB)];
  const slot = join(homedir(), 'orchestrator-live/bin/build-slot');
  // One lease per rep, not per axis: the long pool is one slot with an hour's queue, and a rep is under its 30 min.
  for (let rep = 1; rep <= Number(o.reps ?? 2); rep++) {
    const args = [SELF, 'phase', '--out', out, '--a', a, '--b', b, '--rep', String(rep)];
    const r = existsSync(slot) ? spawnSync(slot, ['run', '--long', '--', process.execPath, ...args], { stdio: 'inherit' }) : spawnSync(process.execPath, args, { stdio: 'inherit' });
    if (r.status !== 0) process.exit(r.status ?? 1);
  }
  write({ out, 'a-rev': basename(a).slice(0, 8) + basename(a).slice(12), 'b-rev': basename(b).slice(0, 8) + basename(b).slice(12) });
}

// --- selftest ------------------------------------------------------------------------------------------
function selftest() {
  // A made-up `sample` report: 1000 samples on the emulator thread — 400 spin, 100 validator, and 500 of engine
  // work: 200 canvas reached through Java through the ARM loop, 100 Java, 150 ARM, 50 executor.
  const graph = `Call graph:
    1000 Thread_1   DispatchQueue_1: com.apple.main-thread  (serial)
    + 1000 main  (in wie_validate) + 100
    1000 Thread_2
    + 1000 <wie_backend::executor::Executor>::tick_for  (in wie_validate) + 10
    +   300 <wie_validate::HeadlessPlatform as wie_backend::platform::Platform>::now  (in wie_validate) + 4
    +   ! 300 mach_absolute_time  (in libsystem_kernel.dylib) + 8
    +   100 <wie_backend::system::System>::tick_for  (in wie_validate) + 4
    +   100 <wie_validate::HeadlessScreen as wie_backend::screen::Screen>::paint  (in wie_validate) + 4
    +   450 <wie_midp::classes::net::wie::event_queue::EventQueue>::get_next_event  (in wie_validate) + 4
    +   ! 450 <wie_core_arm::engine::arm32_cpu::Arm32CpuEngine as wie_core_arm::engine::ArmEngine>::run  (in wie_validate) + 4
    +   ! : 300 <jvm::jvm::Jvm>::execute_method::{closure#0}  (in wie_validate) + 4
    +   ! : | 200 <wie_backend::canvas::ImageBufferCanvas<T> as wie_backend::canvas::Canvas>::draw  (in wie_validate) + 4
    +   ! : | + 120 <wie_core_arm::engine::arm32_cpu::Arm32CpuEngine>::mem_write  (in wie_validate) + 4
    +   50 <wie_backend::executor::Executor>::step  (in wie_validate) + 4

Total number in stack (recursive counted multiple, when >=5):
`;
  const g = aggregate(graph);
  // API frames nested in each other: 100 of class loading, 60 of them unpacking the archive underneath.
  const nested = aggregate(`Call graph:
    100 Thread_1   DispatchQueue_1: com.apple.main-thread  (serial)
    + 100 main  (in wie_validate) + 100
    100 Thread_2
    + 100 <wie_backend::executor::Executor>::tick_for  (in wie_validate) + 10
    +   100 <jvm::class_loader::ClassLoader>::load_class  (in wie_validate) + 4
    +   ! 60 <zip::read::ZipArchive<R>>::by_name  (in wie_validate) + 4
    +   ! : 60 miniz_oxide::inflate::core::decompress  (in wie_validate) + 4
`);
  // The 3D class draws through the canvas: the composite and the rasterizer are both 3D, the caller's bytecode is not.
  const world = aggregate(`Call graph:
    100 Thread_1   DispatchQueue_1: com.apple.main-thread  (serial)
    + 100 main  (in wie_validate) + 100
    100 Thread_2
    + 100 <jvm::jvm::Jvm>::execute_method::{closure#0}  (in wie_validate) + 4
    +   70 <jvm_class_proto::method::MethodHolder<<wie_skvm::classes::m::xo_world::XOWorld>::draw, ()> as jvm_class_proto::method::MethodImpl<C>>::call  (in wie_validate) + 4
    +   ! 40 <wie_backend::canvas::ImageBufferCanvas<T> as wie_backend::canvas::Canvas>::draw  (in wie_validate) + 4
    +   ! 20 wie_skvm::mascot::render  (in wie_validate) + 4
`);
  const v = nativeValues({ cpuMs: 30000, paints: 600, ticks: 20e6, stop: 'deadline', footprint: 123, pacing: { gcs: 6, starved_ticks: 2, timer_late_p95: 3 }, ...g });
  const row = (side, rep, vals, sample = '155972cac664', axis = 'native') => ({ axis, rep, sample, side, load1: 10, v: vals });
  const rows = [row('a', 1, v), row('a', 2, { ...v, arm_cpu_ms_per_1000_paints: v.arm_cpu_ms_per_1000_paints * 1.1 }), row('b', 1, v), row('b', 2, v)];
  const t = sheet(rows);
  const at = (item, metric, side = 'a', sample = '155972cac664') => t.find((r) => r.item === item && r.metric === metric && r.side === side && r.sample === sample);
  const cases = [
    ['일꾼 스레드를 고른다(main 아님) · 표본 1000', g.total === 1000],
    ['시계 읽기 + 빈 바퀴 = spin 400 · 검증기 화면 100', g.share.spin === 400 && g.share.validator === 100],
    ['ARM → Java → 캔버스 는 캔버스 200 — 그 아래 ARM 코어의 메모리 쓰기도 캔버스(API 는 바깥 프레임이 갖는다)', g.share.draw === 200],
    ['API 가 겹치면 가장 바깥 API 프레임이 갖는다: 클래스 적재 아래의 꾸러미 풀기 60 은 클래스 적재 100 의 일부다(꾸러미 0)', nested.share.classload === 100 && nested.share.archive === 0],
    ['SKT 3D 클래스(m.XO_World)가 부른 캔버스 합성과 래스터는 3D 다(70) — 그리기 0 · 부른 쪽 Java 30', world.share.mascot === 70 && world.share.draw === 0 && world.share.jvm === 30],
    ['이벤트 루프가 감싼 게임 코드는 이벤트가 아니다(계층은 안쪽이 갖는다): Java 100 · ARM 150 · 이벤트 0 · 실행기 50 · 남는 것 0', g.share.jvm === 100 && g.share.arm === 150 && g.share.event === 0 && g.share.executor === 50 && g.share.other === 0],
    ['몫의 분모는 spin · 검증기를 뺀 500: 캔버스 40 % · ARM 30 %', v.draw_share_pct === 40 && v.arm_share_pct === 30],
    ['1000 paints 당 CPU ms = 몫 × CPU ms ÷ paints: 캔버스 10000 · 엔진 일 25000', v.draw_cpu_ms_per_1000_paints === 10000 && v.engine_work_cpu_ms_per_1000_paints === 25000],
    ['paints < 100 이면 paint 당 값이 없다(몫은 있다)', nativeValues({ cpuMs: 30000, paints: 1, ticks: 20e6, stop: 'deadline', ...g }).draw_cpu_ms_per_1000_paints === undefined && nativeValues({ cpuMs: 30000, paints: 1, ticks: 20e6, stop: 'deadline', ...g }).draw_share_pct === 40],
    ['2회의 평균과 재현 폭(±반폭 %) · 문턱 = max(5, 2×폭)', at('E1', 'arm_cpu_ms_per_1000_paints').value === 7875 && at('E1', 'arm_cpu_ms_per_1000_paints').spread === 4.8 && at('E1', 'arm_cpu_ms_per_1000_paints').threshold === 9.6],
    ['폭이 0 이면 문턱은 캠페인의 5', at('E1', 'arm_share_of_engine_work').threshold === 5],
    ['짝 안의 차(회마다 |B/A − 1| 의 최대)를 적고, 같은 엔진끼리 잰 표에서는 그것도 문턱을 올린다', at('E1', 'arm_cpu_ms_per_1000_paints').pair === 9.1 && sheet(rows.filter((r) => r.rep === 2), SAMPLES, true).find((r) => r.metric === 'arm_cpu_ms_per_1000_paints' && r.sample === '155972cac664').threshold === 18.2],
    ['0.5 % 못 되는 버킷 행은 뺀다 — 그 세분류의 표본이 아니다(오디오 0)', !at('A2', 'audio_share_of_engine_work')],
    ['버킷 표본이 하나도 없으면 «못 쟀다» 한 줄이 남고 본 것 가운데 가장 큰 몫을 적는다', sheet(rows, SAMPLES.filter((x) => x.sha12 === '155972cac664')).some((r) => r.item === 'P4' && r.metric === 'archive_share_of_engine_work' && r.sample === '-' && r.note.endsWith('(largest 0 %)'))],
    ['그리지 않는 판(paints < 100)은 paint 당 행이 없다 — 몫 행은 있다', (() => {
      const idle = nativeValues({ cpuMs: 30000, paints: 1, ticks: 20e6, stop: 'deadline', ...g });
      const u = sheet([row('a', 1, idle, '8238f5449347'), row('b', 1, idle, '8238f5449347')]);
      return !u.some((r) => r.sample === '8238f5449347' && r.metric === 'jvm_cpu_ms_per_1000_paints') && u.some((r) => r.sample === '8238f5449347' && r.metric === 'jvm_share_of_engine_work' && r.value === 20);
    })()],
    ['돌리지 않은 칸은 값 없이 남는다(구멍을 숨기지 않는다)', at('ALL', 'engine_busy_s_per_60s', 'a', '835acd535a5f').value === null && at('ALL', 'engine_busy_s_per_60s', 'a', '835acd535a5f').note === 'unmeasured: not run'],
    [`표가 17 세분류 + 구간 4 + 전체를 다 가진다(${ITEMS.length})`, ITEMS.length === 22 && ITEMS.every((i) => t.some((r) => r.item === i))],
    ['브라우저 값: 오류 난 실행은 아무 값도 없다 · 60초의 틱 안 시간', Object.keys(browserValues({ error: 'x' })).length === 0 && browserValues({ elapsedMs: 30000, busyMs: 6000, busyPct: 20, paints: 300, presentMs: 30, presentBytes: 300 * 307200, ctorMs: 50, bootBusyMs: 150, keyToPaintN: 0 }).engine_busy_s_per_60s === 12],
  ];
  let fail = 0;
  for (const [name, ok] of cases) {
    if (!ok) fail++;
    console.log(`${ok ? 'ok  ' : 'FAIL'} ${name}`);
  }
  console.log(`fpperf-sheet selftest ${cases.length - fail}/${cases.length}`);
  return fail ? 1 : 0;
}

function usage() {
  console.error(readFileSync(SELF, 'utf8').split('\n').slice(1, 15).map((l) => l.slice(3)).join('\n'));
  process.exit(2);
}

// realpath: argv[1] keeps a symlinked path (/var/folders → /private/var) that import.meta.url has already resolved.
if (process.argv[1] && realpathSync(process.argv[1]) === SELF) {
  const [cmd, ...rest] = process.argv.slice(2);
  const o = { _: [] };
  for (let i = 0; i < rest.length; i++) {
    if (rest[i].startsWith('--')) o[rest[i].slice(2)] = rest[++i];
    else o._.push(rest[i]);
  }
  if (cmd === 'selftest') process.exit(selftest());
  else if (cmd === 'phase') await phase(o);
  else if (cmd === 'sheet') write(o);
  else if (cmd === 'run') run(o._, o);
  else usage();
}
