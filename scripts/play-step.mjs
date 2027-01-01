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
//        [--out <dir>] [--bin target/release/wie_validate] [--identify-bin target/release/wie_identify]
//        [-- <wie_validate args …>]
//
//   <bundle dir>   stands for the one file in it, or in its game/ (a problem report's bundle). That file
//                  is somebody else's input: it passes report-repro's archive review first, or rc 3.
//                  A bundle of the intake queue (`<…>/fp-intake/<sha256>/`: `game.bin` + meta.json) is one
//                  too, and so is its `game.bin` named on its own. That file keeps no name, and the engine
//                  reads the container off the name: it is run under the name intake-verify.mjs judges it
//                  under (`bundleLink` there — content-key.mjs `linkByKey`, the one rule; needs the
//                  wie_identify binary). Other bytes than the bundle names, or a key neither name gives: rc 3.
//   --keys         made if missing. --append's keys are written to it only when the replay ran to its end,
//                  so a misspelt key — or a run the engine ended on an error — leaves it as it was. A first
//                  look takes no key: --append "WAIT:5".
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
// rc 0 = replayed · 1 = the run ended on an error (`stop: error` — a file the engine could not read, a guest
// that died): the line is printed all the same, with `appended` 0, the script file and the step count are as
// they were, and the validator's own line — its `reason` — is in <out>/error.json · 2 = could not measure (no
// file · no binary · no result line) · 3 = file refused.
import { createHash } from 'node:crypto';
import { existsSync, lstatSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, realpathSync, rmSync, statSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { basename, dirname, extname, join, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

import { bundleClaims, bundleLink, insideRepo, Unmeasured } from './intake-verify.mjs';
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
// A bundle of the intake queue holds it as `game.bin` (a file, not a link — intake-verify.mjs's rule): `intake`
// then carries what naming it needs, and the bytes are the ones the bundle names or it is refused.
function gameOf(target) {
  if (!existsSync(target)) throw new Stop(2, `${target}: no such file or directory`);
  const isDir = statSync(target).isDirectory();
  const queued = isDir ? target : basename(target) === 'game.bin' ? dirname(target) : null;
  if (queued && lstatSync(join(queued, 'game.bin'), { throwIfNoEntry: false })?.isFile()) {
    const path = join(queued, 'game.bin');
    if (statSync(path).size > MAX_FILE_BYTES) throw new Stop(3, "the bundle's file is refused: too-large");
    const buf = readFileSync(path);
    const sha = sha256(buf);
    const { claimedKey, claimed } = bundleClaims(queued);
    if (claimed.some((c) => c !== sha)) throw new Stop(3, "the bundle's file is refused: sha-mismatch");
    const { classes, reason } = reviewArchive(buf);
    if (reason) throw new Stop(3, `the bundle's file is refused: ${reason}`);
    return { path, sha, intake: { claimedKey, classes } };
  }
  if (!isDir) return { path: target, sha: sha256(readFileSync(target)) };
  const dir = existsSync(join(target, 'game')) ? join(target, 'game') : target;
  const files = readdirSync(dir, { withFileTypes: true }).filter((e) => e.isFile() && /\.(zip|jar)$/i.test(e.name));
  if (files.length !== 1) throw new Stop(3, `a bundle dir holds one game file; this one holds ${files.length}`);
  const path = join(dir, files[0].name);
  const reason = statSync(path).size > MAX_FILE_BYTES ? 'too-large' : reviewArchive(readFileSync(path)).reason;
  if (reason) throw new Stop(3, `the bundle's file is refused: ${reason}`);
  return { path, sha: sha256(readFileSync(path)) };
}

// The link the engine is handed: `<sha12>` and the container. A queue bundle's is intake-verify's to name.
function linkOf(game, scratch, identifyBin) {
  const real = realpathSync(game.path);
  if (!game.intake) {
    const link = join(scratch, game.sha.slice(0, 12) + extname(game.path).toLowerCase());
    symlinkSync(real, link);
    return link;
  }
  if (!existsSync(identifyBin)) throw new Stop(2, `wie_identify is not built at ${identifyBin} — cargo build --release -p wie_identify --bin wie_identify`);
  let named;
  try {
    named = bundleLink({ real, sha: game.sha, ...game.intake }, scratch, identifyBin);
  } catch (e) {
    if (e instanceof Unmeasured) throw new Stop(3, `the bundle's file is refused: ${e.message}`);
    throw new Stop(2, 'wie_identify failed on the bundle\'s file'); // what it wrote can name a path: not printed
  }
  if (!named) throw new Stop(3, "the bundle's file is refused: not-a-game");
  return named.link;
}

export async function step(target, o) {
  const game = gameOf(target);
  if (!existsSync(o.bin)) throw new Stop(2, `wie_validate is not built at ${o.bin} — cargo build --release -p wie_cli --bin wie_validate`);
  const sha12 = game.sha.slice(0, 12);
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
    const link = linkOf(game, scratch, o.identifyBin); // frames and the result line carry the sha, not the title
    writeFileSync(join(scratch, 'keys.txt'), text);
    const args = ['--inject', '--keys', join(scratch, 'keys.txt'), ...NO_TICK_CAP, '--emulated-clock', '--screenshot', shot, ...o.rest, link];
    // The kill timer is the run's only wall budget: an emulated second has cost up to 4 wall seconds on a starved host.
    r = await validate(args, secs * 10 + 300, join(out, 'validate.stderr'), o.bin);
  } finally {
    rmSync(scratch, { recursive: true, force: true });
  }
  if (!r.stop) throw new Stop(2, `no result line (${r.reason}) — see ${join(out, 'validate.stderr')}; the script file is unchanged`);

  const hash = existsSync(shot) ? sha256(readFileSync(shot)).slice(0, 16) : null;
  let cells = null;
  if (hash && state.shot && existsSync(state.shot)) {
    const [a, b] = [shot, state.shot].map((p) => fingerprint(readFileSync(p)));
    cells = a.filter((v, k) => Math.abs(v - b[k]) > 32).length;
  }
  const line = { step: n, file: sha12, keys: steps.length, appended: o.append ? keySteps(o.append).length : 0, shot: hash ? shot : null, hash, changed: state.step ? hash !== state.hash : null, cells_apart: cells, result: r.result, stop: r.stop, input_steps: r.input_steps, input_steps_total: r.input_steps_total, paints: r.paints, emulated_ms: r.emulated_ms ?? null };
  // A run the engine ended on an error is not a step: nothing of it is kept but what it said. The keys it was
  // given are not the path to any screen — until this was so, a file the engine could not read at all (a queue
  // bundle's `game.bin`, handed over under that name) painted nothing, was rc 0, and had its keys written down.
  if (r.stop === 'error') {
    writeFileSync(join(out, 'error.json'), JSON.stringify(r) + '\n');
    throw Object.assign(new Stop(1, `the run ended on an error — the validator's line is ${join(out, 'error.json')}; the script file is unchanged`), { line: { ...line, keys: keySteps(had).length, appended: 0 } });
  }
  if (o.append) writeFileSync(o.keys, text);
  writeFileSync(join(out, 'state.json'), JSON.stringify({ step: n, shot: hash ? shot : null, hash }) + '\n');
  return line;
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
    // A script that holds BAD is refused as clap refuses a bad key; one that holds DOWN ends on the other frame;
    // one that holds CRASH is a run the engine ended — a result line that says so, after a frame was written.
    writeFileSync(
      bin,
      `#!/bin/sh
echo "$*" > "${join(tmp, 'argv')}"
while [ $# -gt 1 ]; do
  case "$1" in --keys) keys=$2;; --screenshot) shot=$2;; esac
  shift
done
grep -q BAD "$keys" && { echo "error: unknown key" >&2; exit 2; }
grep -q CRASH "$keys" && { cp "${join(tmp, 'b.png')}" "$shot"; echo '{"result":"FAIL","stop":"error","reason":"tick error: words of the engine","input_steps":0,"input_steps_total":1,"paints":0}'; exit 1; }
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
    // A run the engine ended: after it, the script, the step count and the last good frame are what they were.
    const crashed = await step(game, { ...o, append: 'CRASH:1' }).catch((e) => e);
    const afterCrash = [readFileSync(keys, 'utf8'), readFileSync(join(o.out, 'state.json'), 'utf8')];
    const next = await step(game, o);
    // A bundle of the intake queue: `game.bin` under its sha256, and the key the queue's row carries. The identifier
    // here gives one key under the .zip name and another under the .jar name, so the name run says which rule chose
    // (and one loader under both: a bare jar with no class in it is no game, which is not what is asked here).
    // Both keys say `jar:`, as a zip that only wraps one jar is keyed: a rule that read the prefix would name both .jar.
    const [zipKey, jarKey] = [`jar:${'a'.repeat(32)}`, `jar:${'b'.repeat(32)}`];
    const identifyBin = join(tmp, 'fake-identify.sh');
    writeFileSync(identifyBin, `#!/bin/sh\nfor f; do case "$f" in *.zip) printf '${zipKey}\\tKTF\\t-\\n';; *.jar) printf '${jarKey}\\tKTF\\t-\\n';; *) printf -- '-\\t-\\t-\\n';; esac; done\n`, { mode: 0o755 });
    const fixture = readFileSync(join(ROOT, 'test_data/helloworld_ktf.zip')); // a committed fixture: a whole archive, and no game
    const sha = sha256(fixture);
    let queues = 0;
    const queued = (meta, bytes = fixture) => {
      const dir = join(tmp, `queue-${++queues}`, sha);
      mkdirSync(dir, { recursive: true });
      writeFileSync(join(dir, 'game.bin'), bytes);
      if (meta) writeFileSync(join(dir, 'meta.json'), JSON.stringify({ sha256: sha, ...meta }));
      return dir;
    };
    const ran = async (target, more = {}) => {
      rmSync(join(tmp, 'argv'), { force: true });
      const k = join(tmp, `queue-${queues}.keys`);
      const r = await step(target, { keys: k, bin, identifyBin, out: join(tmp, `queue-out-${queues}`), rest: [], append: 'WAIT:5', ...more }).catch((e) => e);
      return { r, name: existsSync(join(tmp, 'argv')) ? readFileSync(join(tmp, 'argv'), 'utf8').trim().split(' ').at(-1).split('/').at(-1) : null, wrote: existsSync(k) };
    };
    const asZip = await ran(queued({ content_key: zipKey }));
    const asJar = await ran(queued({ content_key: jarKey }));
    const oldSpelling = await ran(queued({ contentKey: jarKey, content_key: zipKey }));
    const byFile = await ran(join(queued({ content_key: jarKey }), 'game.bin'));
    const noKey = await ran(queued(null));
    const offKey = await ran(queued({ content_key: `zip:${'0'.repeat(32)}` }));
    const otherBytes = await ran(queued({ content_key: zipKey }, Buffer.concat([fixture, Buffer.from('x')])));
    const noArchive = await ran(queued({ content_key: zipKey }, Buffer.from('PK not an archive')));
    const noIdentify = await ran(queued({ content_key: zipKey }), { identifyBin: join(tmp, 'not-built') });
    cases.push(
      ['the first step makes the script and has no step before it', first.step === 1 && first.changed === null && first.cells_apart === null && first.keys === 1 && made === 'WAIT:5\n'],
      ['the replay is on the emulated clock, and what follows -- reaches the validator', /--inject --keys \S+ --max-ticks \d+ --emulated-clock --screenshot \S+step-001\.png --relaunch 1 \S+\.zip\n$/.test(argv) && !argv.includes('g.zip')],
      ['a key that leaves the frame as it was says so', same.step === 2 && same.changed === false && same.cells_apart === 0 && same.appended === 1 && same.keys === 2],
      ['a key that moves the screen says so, and how far', moved.changed === true && moved.cells_apart === 1 && moved.hash !== same.hash && moved.shot.endsWith('step-003.png')],
      ['a misspelt key is rc 2 and leaves the script as it was', bad instanceof Stop && bad.rc === 2 && readFileSync(keys, 'utf8') === before && before === 'WAIT:5\nOK:2\nDOWN:1 # into the menu\n'],
      ['without --append the script is replayed as it stands', replay.step === 4 && replay.appended === 0 && replay.changed === false && replay.keys === 3],
      ["a bundle's file that is no archive is refused before anything runs", refused instanceof Stop && refused.rc === 3],
      ['an --out that is a link into the repo is rc 2, and nothing is made there', linked instanceof Stop && linked.rc === 2 && !existsSync(join(ROOT, inRepo))],
      ['a run the engine ended on an error is rc 1: its line is there to print, and no key of it is written down', crashed instanceof Stop && crashed.rc === 1 && crashed.line?.stop === 'error' && crashed.line.result === 'FAIL' && crashed.line.paints === 0 && crashed.line.appended === 0 && crashed.line.keys === 3 && afterCrash[0] === before],
      ['nor is it a step: the count and the frame the next step is held against are the last good run’s, and the engine’s words are kept beside them', afterCrash[1] === JSON.stringify({ step: 4, shot: replay.shot, hash: replay.hash }) + '\n' && /words of the engine/.test(readFileSync(join(o.out, 'error.json'), 'utf8')) && next.step === 5 && next.changed === false],
      ['a queue bundle’s game.bin is run under the name that gives the key its row carries — .zip or .jar, by content-key.mjs’s rule, not by the key’s prefix or the file’s name', asZip.r.step === 1 && asZip.name === `${sha.slice(0, 12)}.zip` && asJar.r.step === 1 && asJar.name === `${sha.slice(0, 12)}.jar` && asZip.r.file === sha.slice(0, 12) && asZip.wrote && asJar.wrote],
      ['as intake-verify.mjs reads that row: `contentKey` wins where both spellings are there, and with no key a carrier package is tried first', oldSpelling.name === `${sha.slice(0, 12)}.jar` && noKey.name === `${sha.slice(0, 12)}.zip`],
      ['the bundle’s game.bin named on its own stands for the bundle', byFile.r.step === 1 && byFile.name === `${sha.slice(0, 12)}.jar`],
      ['a key neither name gives, bytes the bundle does not name, a file that is no archive: rc 3, nothing run, no script made', [offKey, otherBytes, noArchive].every((x) => x.r instanceof Stop && x.r.rc === 3 && x.name === null && !x.wrote) && /key-mismatch/.test(offKey.r.message) && /sha-mismatch/.test(otherBytes.r.message)],
      ['a queue bundle without the wie_identify binary is rc 2 — could not measure, not a refusal', noIdentify.r instanceof Stop && noIdentify.r.rc === 2 && noIdentify.name === null && !noIdentify.wrote],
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
  const o = { bin: join(ROOT, 'target/release/wie_validate'), identifyBin: join(ROOT, 'target/release/wie_identify'), rest: cut < 0 ? [] : argv.slice(cut + 1), targets: [] };
  const own = cut < 0 ? argv : argv.slice(0, cut);
  for (let i = 0; i < own.length; i++) {
    if (own[i].startsWith('--')) o[own[i].slice(2).replace(/-(.)/g, (_, c) => c.toUpperCase())] = own[++i];
    else o.targets.push(own[i]);
  }
  try {
    if (o.targets[0] === 'selftest') process.exit(await selftest());
    if (o.targets.length !== 1 || !o.keys) throw new Stop(2, 'usage: play-step.mjs <game file | bundle dir> --keys <script file> [--append "<keys …>"] [--out <dir>] [--identify-bin <wie_identify>] [-- <wie_validate args …>]  (see the header)');
    console.log(JSON.stringify(await step(resolve(o.targets[0]), { ...o, keys: resolve(o.keys), bin: resolve(o.bin), identifyBin: resolve(o.identifyBin) })));
  } catch (e) {
    if (!(e instanceof Stop)) throw e;
    if (e.line) console.log(JSON.stringify(e.line));
    console.error(`play-step: ${e.message}`);
    process.exit(e.rc);
  }
}
