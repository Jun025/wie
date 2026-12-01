#!/usr/bin/env node
// Where the bytes of a wasm file are: raw · brotli-11 · gzip-9 size, one row per section, and — when the file
// still has its `name` section — code bytes per crate (first path segment of each demangled function name).
// The published artifact has no names (`wasm-opt -Oz` drops them): for the per-crate table, run `wasm-opt -Oz -g`
// on wasm-bindgen's output and give that file. No game bytes involved; CI does not run it.
//
//   node scripts/wasm-size.mjs <file.wasm> [--top <n>] [--json] [--no-compress]
import { readFileSync } from 'node:fs';
import { brotliCompressSync, gzipSync, constants as z } from 'node:zlib';

const SECTION = ['custom', 'type', 'import', 'function', 'table', 'memory', 'global', 'export', 'start', 'element', 'code', 'data', 'datacount', 'tag'];
const args = process.argv.slice(2);
const file = args.find((a) => !a.startsWith('--'));
const noCompress = args.includes('--no-compress'); // sections and crates only: brotli-11 of 18 MB is ~20 s of CPU
const top = args.includes('--top') ? Number(args[args.indexOf('--top') + 1]) : 25;
if (!file) {
  console.error('usage: node scripts/wasm-size.mjs <file.wasm> [--top <n>] [--json] [--no-compress]');
  process.exit(2);
}
const buf = readFileSync(file);
if (buf.readUInt32LE(0) !== 0x6d736100) {
  console.error(`${file}: not a wasm file`);
  process.exit(2);
}

let p = 8;
const leb = () => {
  let v = 0;
  for (let shift = 0; ; shift += 7) {
    const b = buf[p++];
    v += (b & 0x7f) * 2 ** shift;
    if (!(b & 0x80)) return v;
  }
};
const str = () => {
  const n = leb();
  return buf.toString('utf8', p, (p += n));
};

const sections = []; // { name, bytes }
let imports = 0; // imported functions come first in the function index space
const bodies = []; // code bytes per defined function
const names = new Map(); // function index -> name
while (p < buf.length) {
  const start = p;
  const id = buf[p++];
  const size = leb();
  const end = p + size;
  let name = SECTION[id] ?? `id${id}`;
  if (id === 0) {
    name = `custom:${str()}`;
    if (name === 'custom:name') {
      while (p < end) {
        const sub = buf[p++];
        const subEnd = leb() + p;
        if (sub === 1) for (let n = leb(); n > 0; n--) names.set(leb(), str());
        p = subEnd;
      }
    }
  } else if (id === 2) {
    for (let n = leb(); n > 0; n--) {
      str();
      str();
      const kind = buf[p++];
      if (kind === 0) {
        imports++;
        leb();
      } else if (kind === 1) {
        p++;
        if (leb() & 1) leb();
        leb();
      } else if (kind === 2) {
        if (leb() & 1) leb();
        leb();
      } else if (kind === 3) p += 2;
      else {
        p++;
        leb();
      }
    }
  } else if (id === 10) {
    for (let n = leb(); n > 0; n--) {
      const at = p;
      const len = leb();
      p += len;
      bodies.push(p - at);
    }
  }
  p = end;
  sections.push({ name, bytes: end - start });
}

// The one check this parser owes: the sections it walked are the whole file.
if (8 + sections.reduce((a, x) => a + x.bytes, 0) !== buf.length) {
  console.error(`${file}: sections add up to ${8 + sections.reduce((a, x) => a + x.bytes, 0)} B of ${buf.length} — truncated file or a parser bug`);
  process.exit(1);
}

// The crate a function is filed under = the first crate its name mentions: `<a[hash]::B as c[hash]::D>::f` and
// `a::b::f` are both `a`. A generic instance is filed under the generic's crate, not its argument's — read
// `jvm_class_proto` as «a Java method wrapper», whichever crate's class it wraps.
const crate = (name) => (/([A-Za-z_][A-Za-z0-9_]*)\[[0-9a-f]+\]::/.exec(name) ?? /([A-Za-z_][A-Za-z0-9_]*)::/.exec(name))?.[1] ?? '(other)';
const crates = new Map();
bodies.forEach((bytes, i) => {
  const name = names.get(imports + i);
  const k = name ? crate(name) : '(unnamed)';
  crates.set(k, (crates.get(k) ?? 0) + bytes);
});
const out = {
  file,
  raw: buf.length,
  brotli: noCompress ? 0 : brotliCompressSync(buf, { params: { [z.BROTLI_PARAM_QUALITY]: 11, [z.BROTLI_PARAM_LGWIN]: 24, [z.BROTLI_PARAM_SIZE_HINT]: buf.length } }).length,
  gzip: noCompress ? 0 : gzipSync(buf, { level: 9 }).length,
  functions: bodies.length,
  sections,
  crates: names.size ? [...crates].map(([name, bytes]) => ({ name, bytes })).sort((a, b) => b.bytes - a.bytes) : null,
};
if (args.includes('--json')) console.log(JSON.stringify(out));
else {
  const pct = (n, of) => `${((100 * n) / of).toFixed(1)}%`.padStart(6);
  const n = (v) => v.toLocaleString('en-US').padStart(12);
  console.log(`${file}\n  raw    ${n(out.raw)} B\n  brotli ${n(out.brotli)} B (q11)\n  gzip   ${n(out.gzip)} B (-9)\n  functions ${out.functions}`);
  console.log('sections');
  for (const s of [...sections].sort((a, b) => b.bytes - a.bytes)) console.log(`  ${n(s.bytes)} ${pct(s.bytes, out.raw)}  ${s.name}`);
  if (out.crates) {
    const code = bodies.reduce((a, b) => a + b, 0);
    console.log(`code by crate (top ${top} of ${out.crates.length}; ${n(code).trim()} B of function bodies)`);
    for (const c of out.crates.slice(0, top)) console.log(`  ${n(c.bytes)} ${pct(c.bytes, code)}  ${c.name}`);
  } else console.log('code by crate: no name section in this file (header: how to get one)');
}
