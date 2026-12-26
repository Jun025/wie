#!/usr/bin/env node
// compat.json's `contentKey` — written from, and checked against, the local corpus.
// LOCAL ONLY: it reads game files (game_lab/ is git-ignored — Constraint 9), never writes one, and
// prints sha12 and counts only — no file name, no bytes.
//
//   node scripts/content-key.mjs write [--corpus <dir>] [--intake <dir>] [--bin <wie_identify>]
//       each compat.json row whose file is in the corpus gets the key the engine computes for it
//   node scripts/content-key.mjs check [--corpus <dir>] [--intake <dir>] [--bin <wie_identify>] [--wasm <dir>]
//       committed value == native `wie_identify` == the browser's `identify()`, row by row, and
//       both agree with the row's platform/model
//       rc 0 all equal · 1 a row differs · 2 could not measure (a row's file is not in the corpus)
//   node scripts/content-key.mjs --selftest
//       native == wasm == md5 computed here, on the committed fixtures (no game bytes)
// A listed row the corpus does not hold is looked for in the intake queue — `<--intake>/<sha256>/game.bin`,
// default WIE_INTAKE_ROOT, else ~/.local/share/fp-intake (scripts/intake-verify.mjs) — and read where it lies.
//
// The computation lives in one place, `wie_identify::identify` (Rust). Nothing here re-derives it:
// `write` runs the native binary, `check` runs that and the wasm export (web/src/wasm — build it
// with `npm run build:wasm`). Contract: docs/contracts/featurephone-public-data.md §1.
import { execFileSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { lstatSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, realpathSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { homedir, tmpdir } from 'node:os';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';

import { drawFixtureJar } from './make-draw-fixture.mjs';

const ROOT = new URL('..', import.meta.url).pathname;
const COMPAT = join(ROOT, 'docs/player-data/compat.json');
// Imported (scripts/intake-verify.mjs, scripts/regression-diff.mjs: `linkByKey` · `intakeLinks` · `native`) it runs nothing.
// No argv[1], or one that is no file (`node -e '…' write`): imported as well — never a throw out of the import.
const MAIN = (() => {
  try {
    return import.meta.url === pathToFileURL(realpathSync(process.argv[1])).href;
  } catch {
    return false;
  }
})();
const [cmd, ...rest] = MAIN ? process.argv.slice(2) : [];
const opt = (name, fallback) => (rest.includes(name) ? rest[rest.indexOf(name) + 1] : fallback);
const sha256 = (buf) => createHash('sha256').update(buf).digest('hex');

/** sha256 -> path of the first .zip/.jar under `dir` with that content, for the hashes in `wanted`. */
function corpus(dir, wanted) {
  const found = new Map();
  for (const e of readdirSync(dir, { recursive: true, withFileTypes: true })) {
    if (!e.isFile() || !/\.(zip|jar)$/.test(e.name)) continue;
    const path = join(e.parentPath, e.name);
    const sha = sha256(readFileSync(path));
    if (wanted.has(sha) && !found.has(sha)) found.set(sha, path);
  }
  return found;
}

/**
 * The name a file of the intake queue is read under. The engine reads the container off the name, and a bundle keeps
 * none (`game.bin`): each of `files` ({ game, sha256, contentKey }) is linked into `dir` as `<sha12>.zip` and as
 * `<sha12>.jar`, the engine is asked for both (`keysOf(paths)` — one contentKey a path), and the link that gives the
 * key the file already carries (the engine's own, from when the file came in) is the one kept. Returns that path per
 * file — null, and no link, where neither name gives the key: nothing is known of such a file under either name.
 * The key's prefix does not say which: a zip that only wraps one jar is keyed `jar:` as well, and read as a jar on
 * its own it is another file, one that does not boot.
 * The one place the rule is written — `intake` below, scripts/intake-verify.mjs and the weekly watch's
 * `regression-diff.mjs intake` all name the file through here.
 */
export function linkByKey(files, dir, keysOf) {
  if (!files.length) return [];
  mkdirSync(dir, { recursive: true });
  const names = files.flatMap((f) => ['zip', 'jar'].map((ext) => join(dir, `${f.sha256.slice(0, 12)}.${ext}`)));
  for (const [i, at] of names.entries()) rmSync(at, { force: true }), symlinkSync(files[i >> 1].game, at);
  let keys;
  try {
    keys = keysOf(names);
  } catch (e) {
    for (const at of names) rmSync(at, { force: true }); // an engine that did not answer leaves no name behind
    throw e;
  }
  return files.map((f, i) => {
    const pair = [2 * i, 2 * i + 1];
    const kept = f.contentKey == null ? undefined : pair.find((k) => keys[k] === f.contentKey);
    for (const k of pair) if (k !== kept) rmSync(names[k], { force: true });
    return kept === undefined ? null : names[kept];
  });
}

/**
 * sha256 -> the link `linkByKey` kept in `dir` (null: no name gives the row's key), for the rows of `entries` whose
 * file the intake queue holds: `<root>/<sha256>/game.bin` (scripts/intake-verify.mjs — the file as the player's
 * library held it), read where it lies — no byte is copied, into game_lab or anywhere. The bytes must be the sha256
 * the directory names — other bytes are another file — and a game.bin that is a link is not the file. No root, or
 * nothing of ours in it: nothing is made.
 */
export function intakeLinks(entries, root, dir, keysOf) {
  const held = entries.map((x) => ({ ...x, game: join(root, x.sha256, 'game.bin') })).filter((f) => lstatSync(f.game, { throwIfNoEntry: false })?.isFile() && sha256(readFileSync(f.game)) === f.sha256);
  const links = linkByKey(held, dir, keysOf);
  return new Map(held.map((f, i) => [f.sha256, links[i]]));
}

/**
 * `intakeLinks` for `write` · `check`, in a scratch directory that goes when this process does. A key neither name
 * gives is read as its prefix says, so `check` shows it as a difference.
 */
function intake(root, entries) {
  const dir = mkdtempSync(join(tmpdir(), 'content-key-intake-'));
  process.on('exit', () => rmSync(dir, { recursive: true, force: true }));
  const links = intakeLinks(entries, root, dir, (paths) => native(paths).map((n) => n.contentKey));
  for (const x of entries) {
    if (links.get(x.sha256) !== null) continue;
    links.set(x.sha256, join(dir, `${x.sha256.slice(0, 12)}.${/^jar:/.test(x.contentKey ?? '') ? 'jar' : 'zip'}`));
    symlinkSync(join(root, x.sha256, 'game.bin'), links.get(x.sha256));
  }
  return links;
}

const blank = (v) => (v === '-' ? null : v);
/** One identity per path, from the native binary (`bin` — here `--bin` — else a release `cargo run`). */
export function native(paths, bin = opt('--bin')) {
  const [exe, ...pre] = bin ? [bin] : ['cargo', 'run', '-q', '--release', '-p', 'wie_identify', '--'];
  const lines = execFileSync(exe, [...pre, ...paths], { cwd: ROOT, encoding: 'utf8', maxBuffer: 1 << 26 }).trimEnd().split('\n');
  if (lines.length !== paths.length) throw new Error(`wie_identify printed ${lines.length} lines for ${paths.length} files`);
  return lines.map((l) => l.split('\t').map(blank)).map(([contentKey, platform, model]) => ({ contentKey, platform, model }));
}

/** The same, from the wasm export the shell calls. */
async function wasm(paths) {
  const dir = opt('--wasm', join(ROOT, 'web/src/wasm'));
  const glue = await import(pathToFileURL(join(dir, 'wie_web.js')).href);
  glue.initSync({ module: readFileSync(join(dir, 'wie_web_bg.wasm')) });
  return paths.map((p) => glue.identify(p, readFileSync(p)) ?? { contentKey: null, platform: null, model: null });
}

const same = (a, b) => a.contentKey === b.contentKey && a.platform === b.platform && (a.model ?? null) === (b.model ?? null);

if (cmd === 'write' || cmd === 'check') {
  const compat = JSON.parse(readFileSync(COMPAT, 'utf8'));
  const found = corpus(opt('--corpus', join(ROOT, 'game_lab')), new Set(compat.entries.map((x) => x.sha256)));
  const queue = opt('--intake', process.env.WIE_INTAKE_ROOT ?? join(homedir(), '.local/share/fp-intake'));
  for (const [sha, path] of intake(queue, compat.entries.filter((x) => !found.has(x.sha256)))) found.set(sha, path);
  const rows = compat.entries.filter((x) => found.has(x.sha256));
  const paths = rows.map((x) => found.get(x.sha256));
  const fromNative = native(paths);
  if (cmd === 'write') {
    const keyOf = new Map(rows.map((x, i) => [x.sha256, fromNative[i].contentKey]));
    const entries = compat.entries.map(({ sha256, contentKey, ...x }) => (keyOf.has(sha256) ? { sha256, contentKey: keyOf.get(sha256), ...x } : { sha256, ...(contentKey === undefined ? {} : { contentKey }), ...x }));
    writeFileSync(COMPAT, JSON.stringify({ ...compat, entries }, null, 1) + '\n');
    console.log(`content-key write: ${rows.length} of ${compat.entries.length} rows keyed from the corpus (${compat.entries.length - rows.length} not on disk, left as they were) -> docs/player-data/compat.json`);
  } else {
    const fromWasm = await wasm(paths);
    const sha12 = (list) => (list.length ? ` (${list.slice(0, 10).map((i) => rows[i].sha256.slice(0, 12)).join(' ')}${list.length > 10 ? ' …' : ''})` : '');
    const differ = (pred) => rows.map((_, i) => i).filter((i) => !pred(rows[i], fromNative[i], fromWasm[i]));
    const checks = [
      ['committed contentKey == native', differ((row, n) => row.contentKey === n.contentKey)],
      ['native == wasm identify() (contentKey · platform · model)', differ((_, n, w) => same(n, w))],
      ['row platform/model == identify()', differ((row, n) => row.platform === n.platform && (row.model ?? null) === n.model)],
    ];
    console.log(`content-key check: ${compat.entries.length} rows · ${rows.length} on disk`);
    for (const [label, bad] of checks) console.log(`  ${label}: ${rows.length - bad.length}/${rows.length}${sha12(bad)}`);
    if (checks.some(([, bad]) => bad.length)) process.exit(1);
    if (rows.length < compat.entries.length) {
      console.log(`UNMEASURED: ${compat.entries.length - rows.length} rows have no file in the corpus`);
      process.exit(2);
    }
  }
} else if (cmd === '--selftest') {
  const dir = join(ROOT, 'test_data');
  const paths = readdirSync(dir).filter((f) => /\.(zip|jar)$/.test(f)).sort().map((f) => join(dir, f));
  const fromNative = native(paths);
  const fromWasm = await wasm(paths);
  let bad = 0;
  paths.forEach((p, i) => {
    if (!same(fromNative[i], fromWasm[i])) bad++, console.error(`selftest: native and wasm differ on ${p} — ${JSON.stringify([fromNative[i], fromWasm[i]])}`);
    // A bare jar's key is the MD5 of the file itself — computed here, not by the engine.
    if (p.endsWith('.jar') && fromNative[i].contentKey !== `jar:${createHash('md5').update(readFileSync(p)).digest('hex')}`) bad++, console.error(`selftest: ${p} is not keyed by its own MD5`);
  });
  // A zip that only wraps one jar is that jar (`wie_backend::wrapped_jar`): the committed container of the
  // draw fixture answers J2ME, keyed by the MD5 of the jar inside — computed here from the generator.
  const wrapped = fromNative[paths.indexOf(join(dir, 'draw_j2me.zip'))];
  const drawKey = `jar:${createHash('md5').update(drawFixtureJar()).digest('hex')}`;
  if (wrapped?.platform !== 'J2ME' || wrapped.contentKey !== drawKey) bad++, console.error(`selftest: draw_j2me.zip is not identified as the jar it wraps — ${JSON.stringify(wrapped)} vs ${drawKey}`);
  if (!fromNative.some((x) => x.contentKey?.startsWith('zip:')) || !fromNative.some((x) => x.model)) bad++, console.error('selftest: no fixture produced a zip key / an LGT model — the comparison proved nothing');
  // The intake queue: a fixture laid out as a bundle is found by its sha256 and keyed as the file itself is; a
  // bundle whose bytes are not the sha256 its directory names is not that row's file; no queue at all finds nothing.
  const root = mkdtempSync(join(tmpdir(), 'content-key-selftest-'));
  process.on('exit', () => rmSync(root, { recursive: true, force: true }));
  const bundle = (sha, bytes) => (mkdirSync(join(root, sha), { recursive: true }), writeFileSync(join(root, sha, 'game.bin'), bytes), sha);
  // A package, a jar on its own, and a zip that wraps one jar — keyed `jar:` like the second, read as a zip like the first.
  // The jar's bytes come from the generator: `*.jar` is never committed, so a clean checkout has no test_data/draw_j2me.jar.
  const fixture = (f) => [readFileSync(join(dir, f)), fromNative[paths.indexOf(join(dir, f))]];
  const kinds = [fixture('helloworld_ktf.zip'), [drawFixtureJar(), { contentKey: drawKey, platform: 'J2ME', model: null }], fixture('draw_j2me.zip')];
  const held = kinds.map(([bytes, id]) => ({ sha256: bundle(createHash('sha256').update(bytes).digest('hex'), bytes), contentKey: id.contentKey }));
  const other = { sha256: bundle('0'.repeat(64), kinds[0][0]), contentKey: kinds[0][1].contentKey };
  const got = intake(root, [...held, other]);
  if (got.size !== 3 || got.has(other.sha256) || !native(held.map((x) => got.get(x.sha256))).every((n, k) => same(n, kinds[k][1])))
    bad++, console.error(`selftest: a row's file in the intake queue must be found by its sha256 and keyed as the file itself is, whatever its container — found ${got.size} of 3`);
  const off = intake(root, [{ ...held[0], contentKey: `zip:${'0'.repeat(32)}` }, { ...held[1], contentKey: `jar:${'0'.repeat(32)}` }]);
  if (!/\.zip$/.test(off.get(held[0].sha256) ?? '') || !/\.jar$/.test(off.get(held[1].sha256) ?? '')) bad++, console.error('selftest: a row whose key the file does not give is still read, as its prefix says — `check` must be able to show the difference');
  if (intake(join(root, 'none'), held).size) bad++, console.error('selftest: with no intake queue nothing is found');
  // Imported where the first argument is a command word and no file: it loads, and the word is not run.
  try {
    execFileSync(process.execPath, ['--input-type=module', '-e', `await import(${JSON.stringify(import.meta.url)})`, 'write'], { cwd: root, stdio: 'pipe' });
  } catch (e) {
    bad++, console.error(`selftest: imported with an argv[1] that is no file, it must load and run nothing — ${String(e.stderr ?? e).split('\n').find((l) => /Error/.test(l)) ?? e}`);
  }
  if (bad) process.exit(1);
  console.log(`content-key selftest: native == wasm on ${paths.length} fixtures`);
} else if (MAIN) {
  console.error('usage: content-key.mjs [write | check | --selftest] [--corpus <dir>] [--bin <wie_identify>] [--wasm <dir>]');
  process.exit(2);
}
