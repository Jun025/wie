#!/usr/bin/env node
// One step of playing by looking: append keys to a script, replay the whole script from the first
// frame, and say what the screen is now and whether it moved. A run cannot be saved and resumed —
// replaying IS how it is continued, so the replay runs under `wie_validate --emulated-clock`, where
// the same script is the same run on a busy host (docs/keys/README.md, docs/report/0734).
//
// Local only: it runs a game file (Constraint 9), read where it lies — not copied, repacked or
// renamed. The key script is key names and may be committed; frames go to --out, never under the repo.
// The file is named by its sha256's first 12 in the frames and in everything printed.
//
//   node scripts/play-step.mjs <game file | bundle dir> --keys <script file> [--append "<keys …>"]
//        [--out <dir>] [--bin target/release/wie_validate] [-- <wie_validate args …>]
//
//   <bundle dir>   stands for the one file in it, or in its game/ (a problem report's bundle). That file
//                  is somebody else's input: it passes report-repro's archive review first, or rc 3.
//   --keys         made if missing. --append's keys are written to it only when the replay ran, so a
//                  misspelt key leaves it as it was. A first look takes no key: --append "WAIT:5".
//   --out          default <tmp>/wie-play-step/<sha12>/ — step-NNN.png and state.json (the last step).
//   after `--`     handed to wie_validate as written, e.g. --import-saves <file> or --clock-paint-us 8000.
//
// Prints one JSON line:
//   step · keys (steps in the script now) · appended (how many this call added)
//   shot           this replay's last frame, <out>/step-NNN.png · hash: sha256 of that file, first 16
//   changed        the frame is not byte-identical to the previous step's (null on the first step)
//   cells_apart    its distance from the previous step's on the census's 16×16 luminance grid —
//                  8 or more is the census's «another screen»
//   result · stop · input_steps · input_steps_total · paints · emulated_ms   wie_validate's own line
// rc 0 = replayed · 2 = could not measure (no file · no binary · no result line) · 3 = file refused.
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, realpathSync, rmSync, statSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { extname, join, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

import { insideRepo } from './intake-verify.mjs';
import { fingerprint, NO_TICK_CAP, validate } from './playability-census.mjs';
import { MAX_FILE_BYTES, reviewArchive } from './report-repro.mjs';

const ROOT = resolve(fileURLToPath(new URL('..', import.meta.url)));
const sha256 = (buf) => createHash('sha256').update(buf).digest('hex');
const keySteps = (text) => text.split('\n').flatMap((l) => l.split('#')[0].split(/\s+/).filter(Boolean));
class Stop extends Error {
  constructor(rc, message) {
    super(message);
    this.rc = rc;
  }
}

// A directory stands for its one game file — and that file is reviewed before the engine reads it.
function gameOf(target) {
  if (!existsSync(target)) throw new Stop(2, `${target}: no such file or directory`);
  if (!statSync(target).isDirectory()) return target;
  const dir = existsSync(join(target, 'game')) ? join(target, 'game') : target;
  const files = readdirSync(dir, { withFileTypes: true }).filter((e) => e.isFile() && /\.(zip|jar)$/i.test(e.name));
  if (files.length !== 1) throw new Stop(3, `a bundle dir holds one game file; this one holds ${files.length}`);
  const path = join(dir, files[0].name);
  const reason = statSync(path).size > MAX_FILE_BYTES ? 'too-large' : reviewArchive(readFileSync(path)).reason;
  if (reason) throw new Stop(3, `the bundle's file is refused: ${reason}`);
  return path;
}

export async function step(target, o) {
  const game = gameOf(target);
  if (!existsSync(o.bin)) throw new Stop(2, `wie_validate is not built at ${o.bin} — cargo build --release -p wie_cli --bin wie_validate`);
  const sha12 = sha256(readFileSync(game)).slice(0, 12);
  const out = resolve(o.out ?? join(tmpdir(), 'wie-play-step', sha12));
  if (insideRepo(out)) throw new Stop(2, 'the out dir holds frames of a game file: put it outside the repo');
  mkdirSync(out, { recursive: true });

  const had = existsSync(o.keys) ? readFileSync(o.keys, 'utf8') : '';
  const text = o.append ? `${had}${had && !had.endsWith('\n') ? '\n' : ''}${o.append}\n` : had;
  const steps = keySteps(text);
  if (!steps.length) throw new Stop(2, 'the script is empty — a first look is --append "WAIT:5"');
  const secs = 2.5 + 0.3 + 1 + steps.reduce((s, k) => s + Number(k.split(':')[1] ?? 0.6), 0);

  const state = existsSync(join(out, 'state.json')) ? JSON.parse(readFileSync(join(out, 'state.json'), 'utf8')) : { step: 0 };
  const n = state.step + 1;
  const shot = join(out, `step-${String(n).padStart(3, '0')}.png`);
  const scratch = mkdtempSync(join(tmpdir(), 'wie-play-step-run-'));
  let r;
  try {
    const link = join(scratch, sha12 + extname(game).toLowerCase());
    symlinkSync(realpathSync(game), link); // frames and the result line carry the sha, not the title
    writeFileSync(join(scratch, 'keys.txt'), text);
    const args = ['--inject', '--keys', join(scratch, 'keys.txt'), ...NO_TICK_CAP, '--emulated-clock', '--screenshot', shot, ...o.rest, link];
    // The kill timer is the run's only wall budget: an emulated second has cost up to 4 wall seconds on a starved host.
    r = await validate(args, secs * 10 + 300, join(out, 'validate.stderr'), o.bin);
  } finally {
    rmSync(scratch, { recursive: true, force: true });
  }
  if (!r.stop) throw new Stop(2, `no result line (${r.reason}) — see ${join(out, 'validate.stderr')}; the script file is unchanged`);
  if (o.append) writeFileSync(o.keys, text);

  const hash = existsSync(shot) ? sha256(readFileSync(shot)).slice(0, 16) : null;
  let cells = null;
  if (hash && state.shot && existsSync(state.shot)) {
    const [a, b] = [shot, state.shot].map((p) => fingerprint(readFileSync(p)));
    cells = a.filter((v, k) => Math.abs(v - b[k]) > 32).length;
  }
  writeFileSync(join(out, 'state.json'), JSON.stringify({ step: n, shot: hash ? shot : null, hash }) + '\n');
  return { step: n, file: sha12, keys: steps.length, appended: o.append ? keySteps(o.append).length : 0, shot: hash ? shot : null, hash, changed: state.step ? hash !== state.hash : null, cells_apart: cells, result: r.result, stop: r.stop, input_steps: r.input_steps, input_steps_total: r.input_steps_total, paints: r.paints, emulated_ms: r.emulated_ms ?? null };
}

// No game file: a shell script stands for wie_validate, and says what a replay of each script would.
async function selftest() {
  const tmp = mkdtempSync(join(tmpdir(), 'wie-play-step-selftest-'));
  const cases = [];
  const inRepo = join('target', `play-step-selftest-${process.pid}`); // git-ignored, and still inside the tree
  try {
    // 1×1 8-bit RGBA PNGs, as wie_validate writes them (filter 0): one black, one white.
    writeFileSync(join(tmp, 'a.png'), Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGNgYGD4DwABBAEAX+XDSwAAAABJRU5ErkJggg==', 'base64'));
    writeFileSync(join(tmp, 'b.png'), Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAAC0lEQVR4nGP4DwQACfsD/fteaysAAAAASUVORK5CYII=', 'base64'));
    const bin = join(tmp, 'fake-validate.sh');
    // A script that holds BAD is refused as clap refuses a bad key; one that holds DOWN ends on the other frame.
    writeFileSync(
      bin,
      `#!/bin/sh
echo "$*" > "${join(tmp, 'argv')}"
while [ $# -gt 1 ]; do
  case "$1" in --keys) keys=$2;; --screenshot) shot=$2;; esac
  shift
done
grep -q BAD "$keys" && { echo "error: unknown key" >&2; exit 2; }
if grep -q DOWN "$keys"; then cp "${join(tmp, 'b.png')}" "$shot"; else cp "${join(tmp, 'a.png')}" "$shot"; fi
echo '{"result":"PASS","stop":"deadline","input_steps":1,"input_steps_total":1,"paints":5,"emulated_ms":4000}'
`,
      { mode: 0o755 },
    );
    const game = join(tmp, 'g.zip');
    writeFileSync(game, 'not a game — the fake binary never opens it');
    const keys = join(tmp, 'path.keys');
    const o = { keys, bin, out: join(tmp, 'out'), rest: ['--relaunch', '1'] };
    const first = await step(game, { ...o, append: 'WAIT:5' });
    const [argv, made] = [join(tmp, 'argv'), keys].map((p) => readFileSync(p, 'utf8'));
    const same = await step(game, { ...o, append: 'OK:2' });
    const moved = await step(game, { ...o, append: 'DOWN:1 # into the menu' });
    const before = readFileSync(keys, 'utf8');
    const bad = await step(game, { ...o, append: 'BAD:1' }).catch((e) => e);
    const replay = await step(game, o);
    const bundle = join(tmp, 'bundle');
    mkdirSync(join(bundle, 'game'), { recursive: true });
    writeFileSync(join(bundle, 'game', 'x.zip'), 'PK not an archive');
    const refused = await step(bundle, o).catch((e) => e);
    symlinkSync(ROOT, join(tmp, 'into-repo'));
    const linked = await step(game, { ...o, out: join(tmp, 'into-repo', inRepo) }).catch((e) => e);
    cases.push(
      ['the first step makes the script and has no step before it', first.step === 1 && first.changed === null && first.cells_apart === null && first.keys === 1 && made === 'WAIT:5\n'],
      ['the replay is on the emulated clock, and what follows -- reaches the validator', /--inject --keys \S+ --max-ticks \d+ --emulated-clock --screenshot \S+step-001\.png --relaunch 1 \S+\.zip\n$/.test(argv) && !argv.includes('g.zip')],
      ['a key that leaves the frame as it was says so', same.step === 2 && same.changed === false && same.cells_apart === 0 && same.appended === 1 && same.keys === 2],
      ['a key that moves the screen says so, and how far', moved.changed === true && moved.cells_apart === 1 && moved.hash !== same.hash && moved.shot.endsWith('step-003.png')],
      ['a misspelt key is rc 2 and leaves the script as it was', bad instanceof Stop && bad.rc === 2 && readFileSync(keys, 'utf8') === before && before === 'WAIT:5\nOK:2\nDOWN:1 # into the menu\n'],
      ['without --append the script is replayed as it stands', replay.step === 4 && replay.appended === 0 && replay.changed === false && replay.keys === 3],
      ["a bundle's file that is no archive is refused before anything runs", refused instanceof Stop && refused.rc === 3],
      ['an --out that is a link into the repo is rc 2, and nothing is made there', linked instanceof Stop && linked.rc === 2 && !existsSync(join(ROOT, inRepo))],
    );
  } finally {
    rmSync(tmp, { recursive: true, force: true });
    rmSync(join(ROOT, inRepo), { recursive: true, force: true });
  }
  const failed = cases.filter(([, ok]) => !ok);
  for (const [name] of failed) console.error(`selftest FAIL: ${name}`);
  console.log(`play-step selftest: ${cases.length - failed.length}/${cases.length}`);
  return failed.length ? 1 : 0;
}

if (process.argv[1] && import.meta.url === pathToFileURL(realpathSync(process.argv[1])).href) {
  const argv = process.argv.slice(2);
  const cut = argv.indexOf('--');
  const o = { bin: join(ROOT, 'target/release/wie_validate'), rest: cut < 0 ? [] : argv.slice(cut + 1), targets: [] };
  const own = cut < 0 ? argv : argv.slice(0, cut);
  for (let i = 0; i < own.length; i++) {
    if (own[i].startsWith('--')) o[own[i].slice(2).replace(/-(.)/g, (_, c) => c.toUpperCase())] = own[++i];
    else o.targets.push(own[i]);
  }
  try {
    if (o.targets[0] === 'selftest') process.exit(await selftest());
    if (o.targets.length !== 1 || !o.keys) throw new Stop(2, 'usage: play-step.mjs <game file | bundle dir> --keys <script file> [--append "<keys …>"] [--out <dir>] [-- <wie_validate args …>]  (see the header)');
    console.log(JSON.stringify(await step(resolve(o.targets[0]), { ...o, keys: resolve(o.keys), bin: resolve(o.bin) })));
  } catch (e) {
    if (!(e instanceof Stop)) throw e;
    console.error(`play-step: ${e.message}`);
    process.exit(e.rc);
  }
}
