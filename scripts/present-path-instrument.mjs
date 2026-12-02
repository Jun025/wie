// Present-path instrumentation — turns a SCRATCH copy of this repo into a measurement build of
// `WebScreen::paint` (wie_featurephone/src/screen.rs), the path that moves a finished guest frame onto the
// canvas. It is how fpperf B1's two metrics are measured (docs/report/0626 §1):
//   present_path_us_per_paint      — wall time of one whole `paint`
//   present_alloc_bytes_per_paint  — wasm-heap bytes allocated inside it
// The baseline sheet's `present_ms_per_1000_paints` is the time inside `putImageData` alone, timed from JS;
// what `paint` does before that call is invisible to it, and nothing outside the wasm can see it.
//
// ★LOCAL TOOL, zero callers. The instrumentation never enters the product build: it exists only in the
// tree this script patches, and it refuses to patch the tree it lives in.
//
// Usage:
//   node scripts/present-path-instrument.mjs <scratch tree>   # patch it; then build THAT tree's wasm
//   node scripts/present-path-instrument.mjs selftest         # the patch still fits this tree's sources
//
//   S=$(mktemp -d) && git archive <rev> | tar -x -C "$S"       # any rev whose paint this script knows (below)
//   node scripts/present-path-instrument.mjs "$S" && (cd "$S" && bash scripts/build-wasm.sh)
//   node scripts/audio-probe.mjs --json --isolated --secs 30 --wasm "$S/web/src/wasm" [--wasm <other build>] <game file>
//
// What the patch adds to <tree>/wie_featurephone/src:
//   present_probe.rs — a counting global allocator and `performance.now()` stamps
//   lib.rs           — `mod present_probe;` + `#[global_allocator]`
//   screen.rs        — `paint` becomes begin() · paint_inner() · end(), with a stamp after each stage:
//                      0 `Image::colors()` (only the pre-0626 paint has it) · 1 convert to RGBA ·
//                      2 `new ImageData` · 3 `putImageData` · 4 `drawImage`
// Every paint publishes `globalThis.__wiePresentProbe = [paints, total ms, alloc bytes, alloc calls, stage ms × 8]`
// (running sums). scripts/audio-probe.mjs reads it into `presentPath` — per paint: µs, bytes, calls, stage µs.
//
// Reading it: µs are wall clock, so compare builds only inside one audio-probe invocation; bytes and calls do
// not move with load. The mean bytes carry the one-time growth of the kept buffer (width × height × 4) on the
// first paint, so they fall with the paint count. `--isolated` gives the page a 5 µs clock instead of 100 µs.
//
// The patch is anchored on source text and fails loudly — naming the anchor — when `paint` is rewritten:
// teach it the new shape here, in MARKS. Both shapes it knows are in `selftest`.

import { readFileSync, writeFileSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const SELF = fileURLToPath(import.meta.url);
const root = path.resolve(path.dirname(SELF), "..");

const PROBE_RS = String.raw`use core::cell::Cell;
use std::alloc::{GlobalAlloc, Layout, System};

use wasm_bindgen::prelude::*;

#[wasm_bindgen]
extern "C" {
    #[wasm_bindgen(js_namespace = performance)]
    fn now() -> f64;
}

pub struct Counting;
struct Tally {
    bytes: Cell<f64>,
    calls: Cell<f64>,
    paints: Cell<f64>,
    total: Cell<f64>,
    start: Cell<f64>,
    last: Cell<f64>,
    seg: [Cell<f64>; 8],
    bytes0: Cell<f64>,
    calls0: Cell<f64>,
    paint_bytes: Cell<f64>,
    paint_calls: Cell<f64>,
}
// wasm32 in the browser is single-threaded.
unsafe impl Sync for Tally {}
const Z: Cell<f64> = Cell::new(0.0);
static T: Tally = Tally { bytes: Z, calls: Z, paints: Z, total: Z, start: Z, last: Z, seg: [Z; 8], bytes0: Z, calls0: Z, paint_bytes: Z, paint_calls: Z };

fn add(c: &Cell<f64>, v: f64) {
    c.set(c.get() + v);
}

unsafe impl GlobalAlloc for Counting {
    unsafe fn alloc(&self, layout: Layout) -> *mut u8 {
        add(&T.bytes, layout.size() as f64);
        add(&T.calls, 1.0);
        unsafe { System.alloc(layout) }
    }
    unsafe fn dealloc(&self, ptr: *mut u8, layout: Layout) {
        unsafe { System.dealloc(ptr, layout) }
    }
    unsafe fn alloc_zeroed(&self, layout: Layout) -> *mut u8 {
        add(&T.bytes, layout.size() as f64);
        add(&T.calls, 1.0);
        unsafe { System.alloc_zeroed(layout) }
    }
    unsafe fn realloc(&self, ptr: *mut u8, layout: Layout, new_size: usize) -> *mut u8 {
        add(&T.bytes, new_size as f64);
        add(&T.calls, 1.0);
        unsafe { System.realloc(ptr, layout, new_size) }
    }
}

pub fn begin() {
    T.bytes0.set(T.bytes.get());
    T.calls0.set(T.calls.get());
    let t = now();
    T.start.set(t);
    T.last.set(t);
}

pub fn stamp(k: usize) {
    let t = now();
    add(&T.seg[k], t - T.last.get());
    T.last.set(t);
}

pub fn end() {
    let t = now();
    add(&T.total, t - T.start.get());
    add(&T.paints, 1.0);
    add(&T.paint_bytes, T.bytes.get() - T.bytes0.get());
    add(&T.paint_calls, T.calls.get() - T.calls0.get());
    let out = js_sys::Array::new();
    for v in [&T.paints, &T.total, &T.paint_bytes, &T.paint_calls].into_iter().chain(T.seg.iter()) {
        out.push(&JsValue::from_f64(v.get()));
    }
    let _ = js_sys::Reflect::set(&js_sys::global(), &JsValue::from_str("__wiePresentProbe"), &out);
}
`;

// [the statement a stage ends with, its stamp]. A shape is picked by its first anchor.
const TAIL = [
  ["            Err(_) => return,\n        };\n", 2],
  ["        if self.back_ctx.put_image_data(&image_data, 0.0, 0.0).is_err() {\n            return;\n        }\n", 3],
  ["        let _ = self.ctx.draw_image_with_html_canvas_element(&self.back_canvas, 0.0, 0.0);\n", 4],
];
const MARKS = [
  // since docs/report/0626: one conversion pass, row by row, into the kept buffer
  { body: "        let (width, height) = (image.width(), image.height());", marks: [["                pixel.copy_from_slice(&[color.r, color.g, color.b, 0xff]);\n            }\n        }\n", 1], ...TAIL] },
  // before it: `colors()` into a fresh Vec, then a push per byte into another
  { body: "        let width = image.width();", marks: [["        let colors = image.colors();\n", 0], ["            rgba.push(0xff);\n        }\n", 1], ...TAIL] },
];

const once = (text, anchor, what) => {
  if (text.split(anchor).length !== 2) throw new Error(`present-path-instrument: ${what} — expected exactly one of:\n${anchor}`);
};

// (lib.rs, screen.rs) → the instrumented pair. Pure, so `selftest` runs it without writing anything.
export function instrument(lib, screen) {
  if (lib.includes("mod present_probe;")) throw new Error("present-path-instrument: this tree is already instrumented");
  once(lib, "\nextern crate alloc;\n", "lib.rs anchor");
  lib = lib.replace("\nextern crate alloc;\n", "\nextern crate alloc;\n\nmod present_probe;\n#[global_allocator]\nstatic PRESENT_PROBE_ALLOC: present_probe::Counting = present_probe::Counting;\n");

  const head = "    fn paint(&self, image: &dyn Image) {\n";
  const tail = "    fn width(&self) -> u32 {";
  const impl = "impl Screen for WebScreen {";
  for (const a of [head, tail, impl]) once(screen, a, "screen.rs anchor");
  const shape = MARKS.find((m) => screen.includes(m.body));
  if (!shape) throw new Error("present-path-instrument: `WebScreen::paint` has a body this script does not know — add its shape to MARKS");
  const from = screen.indexOf(shape.body);
  const to = screen.indexOf(tail);
  let body = screen.slice(from, to).trimEnd();
  if (!(from > screen.indexOf(head)) || !body.endsWith("}")) throw new Error("present-path-instrument: could not cut paint's body");
  body = body.slice(0, -1).trimEnd() + "\n"; // without paint's closing brace
  for (const [text, k] of shape.marks) {
    once(body, text, `stage ${k}`);
    body = body.replace(text, `${text}        crate::present_probe::stamp(${k});\n`);
  }
  screen = screen.slice(0, from) + "        crate::present_probe::begin();\n        self.paint_inner(image);\n        crate::present_probe::end();\n    }\n\n" + screen.slice(to);
  screen = screen.replace(impl, `impl WebScreen {\n    fn paint_inner(&self, image: &dyn Image) {\n${body}    }\n}\n\n${impl}`);
  return { lib, screen };
}

// The pre-0626 `paint`, kept so `selftest` holds the «before» shape too — a before/after pair needs both.
const OLD_PAINT = `    fn paint(&self, image: &dyn Image) {
        let width = image.width();
        let height = image.height();
        if width == 0 || height == 0 {
            return;
        }

        let colors = image.colors();
        let mut rgba = alloc_rgba(colors.len());
        for color in &colors {
            rgba.push(color.r);
            rgba.push(color.g);
            rgba.push(color.b);
            rgba.push(0xff);
        }

        let image_data = match ImageData::new_with_u8_clamped_array_and_sh(Clamped(&rgba), width, height) {
            Ok(data) => data,
            Err(_) => return,
        };
        if self.back_ctx.put_image_data(&image_data, 0.0, 0.0).is_err() {
            return;
        }
        let _ = self.ctx.draw_image_with_html_canvas_element(&self.back_canvas, 0.0, 0.0);
        self.frames.fetch_add(1, Ordering::Relaxed);
    }

`;

function selftest() {
  const src = path.join(root, "wie_featurephone/src");
  const lib = readFileSync(path.join(src, "lib.rs"), "utf8");
  const now = readFileSync(path.join(src, "screen.rs"), "utf8");
  const head = now.indexOf("    fn paint(&self, image: &dyn Image) {\n");
  const old = now.slice(0, head) + OLD_PAINT + now.slice(now.indexOf("    fn width(&self) -> u32 {"));
  let failed = 0;
  const check = (name, ok) => {
    console.log(`${ok ? "ok  " : "FAIL"} ${name}`);
    if (!ok) failed++;
  };
  const stamps = (s) => [...s.matchAll(/present_probe::stamp\((\d)\)/g)].map((m) => m[1]).join("");
  const balanced = (s) => s.split("{").length === s.split("}").length;
  for (const [name, screen, want] of [
    ["this tree's paint", now, "1234"],
    ["the pre-0626 paint", old, "01234"],
  ]) {
    let out = null;
    try {
      out = instrument(lib, screen);
    } catch (e) {
      console.log(String(e.message));
    }
    check(`${name}: patch applies`, out !== null);
    if (!out) continue;
    check(`${name}: stages ${want.split("").join(" ")} stamped in order`, stamps(out.screen) === want);
    check(`${name}: paint wraps paint_inner between begin and end`, /fn paint\(&self, image: &dyn Image\) \{\n {8}crate::present_probe::begin\(\);\n {8}self\.paint_inner\(image\);\n {8}crate::present_probe::end\(\);\n {4}\}\n/.test(out.screen));
    check(`${name}: braces balance and the frame count stays inside paint_inner`, balanced(out.screen) && out.screen.indexOf("self.frames.fetch_add") < out.screen.indexOf("impl Screen for WebScreen {"));
    check(`${name}: lib.rs installs the counting allocator once`, out.lib.split("#[global_allocator]").length === 2);
    let twice = false;
    try {
      instrument(out.lib, out.screen);
    } catch {
      twice = true;
    }
    check(`${name}: a second pass is refused`, twice);
  }
  let unknown = false;
  try {
    instrument(lib, now.replace("let (width, height) = (image.width(), image.height());", "let (w, h) = (image.width(), image.height());"));
  } catch {
    unknown = true;
  }
  check("an unknown paint body is refused, not half-patched", unknown);
  console.log(failed ? `present-path-instrument selftest: ${failed} FAILED` : "present-path-instrument selftest: all passed");
  process.exit(failed ? 1 : 0);
}

if (process.argv[1] && path.resolve(process.argv[1]) === SELF) {
  const arg = process.argv[2];
  if (arg === "selftest") selftest();
  if (!arg || arg.startsWith("-")) {
    console.error("usage: node scripts/present-path-instrument.mjs <scratch tree> | selftest   (see the header)");
    process.exit(2);
  }
  const tree = path.resolve(arg);
  if (tree === root) {
    console.error("present-path-instrument: refusing to patch the tree this script lives in — give it a scratch copy (git archive <rev> | tar -x -C <dir>)");
    process.exit(2);
  }
  const src = path.join(tree, "wie_featurephone/src");
  const out = instrument(readFileSync(path.join(src, "lib.rs"), "utf8"), readFileSync(path.join(src, "screen.rs"), "utf8"));
  writeFileSync(path.join(src, "present_probe.rs"), PROBE_RS);
  writeFileSync(path.join(src, "lib.rs"), out.lib);
  writeFileSync(path.join(src, "screen.rs"), out.screen);
  console.log(`instrumented ${src} — build this tree's wasm, never commit it`);
}
