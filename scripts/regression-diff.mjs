#!/usr/bin/env node
// Weekly regression watch — the comparison half. `scripts/regression-census.sh` measures; this file
// reads two or three `compat.json` (and, for play progress, the round's own run records) and says which
// rows went DOWN. Local only, like the census.
//
//   node scripts/regression-diff.mjs changed --base <compat> --new <compat>          sha12 per line: probe axes moved
//   node scripts/regression-diff.mjs candidates --base <compat> --new <compat> --long <titles>
//        --population <out/population.json> --pair-corpus <dir> --pair-long <file>  links the downgraded rows for the pair
//   node scripts/regression-diff.mjs report --base <compat> --new <compat> --long <titles> [--pair <compat> --pair-long <file>]
//        --pin <sha> --tool-pin <sha> --started <epoch> --date <YYYY-MM-DD> --out <md>                   prints the suspect count
//   report: [--pair-prev <compat> --pair-prev-pin <sha>] [--pair-alone <file>]   see «The pair» below: what the previous
//        round's binary read beside --pair, or the census's sentence for why it was not run.
//   report: [--verdicts <file>] [--prev-verdicts <file>]   written: `<sha12> <axis> <verdict>` a candidate — and read,
//        the previous round's: a ROW it raised (suspect · since-prev, on any axis) is all that can be «since-prev» here.
//        `noted --verdicts` reads the same file for the rows that round's pair left `unpaired`.
//   candidates · report: [--clock-switched <file of sha12>]   rows whose long run is on the emulated clock for the first
//        time this round (docs/keys/clock.tsv): what only that run can lower — longplay, sound, and a status no probe axis
//        took down — is a note there, not a candidate. The shipped row was measured on the other clock.
//   report: [--clock-ran <file>]   written, a sha12 a line: the --clock-switched rows whose long run happened — they
//        have had their first round.
//   report: [--ledger <file>]   written: the words the census puts after its ledger line — `unmeasured=<n>` (the «미측 행»
//        count: a round whose guards are killed every week is not a plain CLEAR), `starved=<sha12>,…` (the rows of
//        that count whose DOWN was read off starved probes twice: at most three, then `+<n>`), `unpaired=<sha12>,…` (the
//        candidates the pair did not get to read, named the same way), `load=<rows>` · `since-prev=<sha12>,…` (named the
//        same way) · `pair=alone` · `pair=cut` («The pair»), `progress=<measured>/<picked>`, `recheck=failed`. [--recheck-failed <file>] [--reask <file>]: what `noted` left, for the round file.
//   node scripts/regression-diff.mjs noted --base <compat> --new <compat> --long <titles> --clock-switched <file>
//        [--asked <prev reask> --reask <file> --guards "<sha12> …"] [--verdicts <prev pair.verdicts> --recheck-failed <file>]
//        sha12 per line, asked of the PREVIOUS round's own files: the rows with such a note, the --long rows that
//        round left unjudged (its long run killed at the census's limit, or the row missing from the round), and the
//        candidates its pair left `unpaired` (--verdicts). The census puts these in this round's --long, where the same
//        downgrade is a candidate (a title's probes alone would never ask again). That round had candidates and its
//        --verdicts is gone, empty, cut in a line or short of one: rc 0, what reads is printed, and the reason is written
//        to --recheck-failed — a round from before that file says so too (leftByPair). --reask keeps how many rounds
//        in a row each was asked: after REASK_CAP it is not asked again and that round's file says so. A guard is in
//        every round anyway and is not counted. Anything else unreadable: rc 1 — a missing --clock-switched too, unless
//        that round's --long has no `emulated` line (a round from before the clock list wrote none and has no note).
//   node scripts/regression-diff.mjs intake --base <compat> --root <fp-intake dir> --corpus <dir> --identify-bin <wie_identify>
//        prints the link count: the rows whose file lies in <root>/<sha256>/game.bin, linked into --corpus by sha12 under
//        the name — .zip, else .jar — for which the engine gives the row's contentKey (content-key.mjs `intakeLinks`: the
//        one rule, never the key's prefix — a zip that only wraps one jar is keyed `jar:` too). A row whose key neither
//        name gives is not linked: the census never runs it, and the round lists it as unmeasured — not as a row that
//        stopped booting. All three paths absolute: wie_identify is run from the repository's root, where a path
//        relative to the caller's directory names nothing (rc 1).
//   node scripts/regression-diff.mjs progress-pick --base <compat> --new <compat> --record <tsv> --clock <clock.tsv>
//        --keys <docs/keys> --recipes "<dir> …" --rows <n> [--changed <file of paths>] --out <titles>
//        [--owed <the previous round's progress.titles> --owed-date <that round's date>]
//   node scripts/regression-diff.mjs progress-pair --round <dir> --new <compat> --out <titles>
//   report: [--progress <round dir> --progress-record <tsv>]   see «Play progress» below. <round dir>/progress.failed
//        (the census's: why this round has no pick) or a record that does not read → «못 잼» with the reason, and the
//        record is left as it is. It is written whole, to a file beside it, and renamed.
//   node scripts/regression-diff.mjs selftest
//
// Either vocabulary reads: the census's (`ok`/`n/a`/`none`/…, scripts/playability-census.mjs) and the
// shipped one (`ok`/`no`/`unknown`, docs/player-data/compat.json) — mapped as scripts/player-data.mjs does.
// A row goes DOWN on an axis only from a measured value to a worse measured one; `unknown` is never a side.
//   boot · render · input   every row (the 30 s probes A·B run on every title).
//   longplay                only rows in --long whose 600 s run happened this round. A run the guest ended
//                           early (`short`) happened: against a base `ok` it is DOWN, like `error`. A --long row with
//                           input `ok` and no long run (the census killed it at its limit) is listed as unmeasured.
//   sound                   --long rows both ways; elsewhere only UP — a probe that heard nothing says
//                           nothing about a title whose music starts past the title screen (census header).
//   speed                   both ways, but headless never says `slow`, so in practice only `ok` -> `unknown`, ignored.
//   status                  playable > limited > not-yet. A row outside --long reads `limited` for want of a
//                           long run; when that is all it lacks it keeps its base status (lifted()).
//   progress                never read off compat (there it is the key policy's verdict, with no script). See below.
// The pair: a DOWN is a candidate, and every candidate is read once more — its probes, and its long run when only that
// can show the downgrade — on wie_validate's emulated clock, the same frames whatever the host load, by this round's
// binary (--pair) and at the same moment by the previous round's (--pair-prev). Per candidate, same row and axis:
//   suspect      DOWN again by this binary and not by the previous one: it went down between the two. And DOWN by both
//                when the previous round did not raise it (below).
//   load         not DOWN by this binary on that clock: closed as the host's («부하 탓으로 닫음»). Counted. That clock
//                does not see a fault only real time shows — an engine grown too slow to reach the input screen in its
//                30 s reads `ok` there — so the round file says «닫았다», not that the host did it. The speed axis is
//                perf-watch.sh's, on its fixed samples only.
//   since-prev   DOWN by both AND the ROW raised by the previous round (--prev-verdicts: a suspect there, or
//                since-prev, on any axis): it was so, and was said, a round ago — named apart, not a suspect of this
//                round. The row, not the axis: a fault raised on `status` in the week its probes shook reads DOWN on
//                `longplay` the week after, and is the same fault (review of #781, second round, F3). DOWN by both is not
//                enough: the previous binary carries whatever went wrong in a week its own round did not judge the row
//                (its pair cut at the limit, the row's long run not owed that week), and such a fault was closed as
//                «전부터» without ever being a suspect (review of #781, F2). No file of that round: nothing was raised.
//                An axis DOWN by this binary only is a suspect whatever that round raised.
//   unpaired     a binary did not get to read that axis (the round's limit, or the kill timer): the row is not in its
//                compat — or its probes were read and the long run it was owed was not made, and then only longplay ·
//                sound · status are unread: boot · render · input are judged by the rules above. The pair made that long
//                run cut-able on rows whose input went DOWN by this binary only, and a dead input both probes had
//                already read was «못 잼» that week (review of #781, second round, F1). A row counts once (pairRows):
//                unread on an axis and a suspect on another is a suspect; else «못 잰 행», named in the ledger line. Either
//                way it is in the next round's --long whatever its probes say, where DOWN again on a row not raised is a
//                suspect. A pair that judged no candidate row did not finish the round: `pair=cut`, and the census's
//                line is WIE_REGRESSION_INCOMPLETE stage=pair, not CLEAR.
// No previous binary, or one from before that clock (--pair-alone): this binary alone, against the shipped page as
// before — DOWN again is a suspect, and the round file says «앞 판과 견주지 못했다». There the long run keeps the
// title's own clock (the census's `with_recipes`): the shipped row was measured on it. 12-27: three suspects and five
// more candidates on the wall-clock pair were all `ok`, to the tick, on this clock by four binaries (the ticket
// wie-weekly-regression-20261227-three-ktf-input-suspects-same-time-pair).
// A starved probe: the probes of the round itself are on the wall clock, so a busy host hands a title fewer of its 30 s and it is read
// wherever it got to. `report` asks the census's `starvedTicks` of the round's own records (<out>/<sha256>/A·B.json,
// beside --new and --pair). A probe axis — and the status it took with it — that went DOWN in the round AND in the pair,
// both times off such a probe, is no reading: the row is listed under «미측 행» with the ticks of the four runs and is
// neither a candidate nor a suspect. «Such a probe» is the one whose starving can lower that axis: for input the probe
// that got the keys (A) — a starved no-key probe (B) only reads toward `ok` — and for boot · render both (starvedIn).
// One clean reading of the two keeps the rule above (a DOWN twice is a suspect), and an `ok` off a starved probe
// stands — load only takes away. Every title is probed again next round, and the ledger line names the rows
// (`starved=`), so a row that stays there week after week shows. A record made on the emulated clock is never a
// starved one (the census's `starvedTicks`), so with the pair on that clock this holds only for a --pair that was not.
// Play progress — «does a title that got into play still get there»: only rows that have a script (a docs/keys file
// the clock list names, else game_lab/recipes-progress, else recipes-long), each against ITS OWN last record, not
// compat's. The run is the census's `--only progress` with the script as prefix, 600 s on the emulated clock — the same
// run whatever the host load. `progress-pick` takes --rows of them a round: first the rows the previous round picked and
// did not get to (--owed: its pick, less the rows whose record line it dated), in the order it had them — on a day the
// probes use up the round, two rows are run and the other eighteen are next week's first eighteen, whatever changed that
// week (before, a week with other carriers put never-measured rows ahead of them: docs/report/0757 §3). Then the carriers
// this week's engine changes touched (wie-ktf/ · wie-lgt/ · wie-skt/ · wie-j2me/ in --changed), then the longest
// unmeasured: the rest wait their turn. The titles file lists them in that order and the census runs them in it. A row that reads lower than its
// record (ok > stuck > error) is run once more (`progress-pair` → P2), and only when the pair is lower too is it raised
// — as one of two:
//   퇴행 의심        both runs are blocked: a FAIL, a dead guest thread, or every timed frame of the last third one picture.
//   대본 갱신 필요   the title is alive and its screen still changes; the script no longer walks it to a new one (it quit
//                    by itself counts here: the keys chose it).
//   ponytail: the split reads this round's two runs only. An engine fault that leaves the screen moving (a dialogue
//   that no longer advances) lands in «대본 갱신 필요»; whoever refreshes that script replays it by hand and sees it.
//   A kept frame per row to compare against is the upgrade — and a golden set, which this watch does not keep.
// A row whose script never read `ok` on this clock has nothing to lose: it is listed as «못 잼 — 대본이 닿지 않음», not
// counted as a quiet row. The record ($ROOT/progress.tsv, private) keeps the verdict a row is held to: a lower reading
// does not replace it, so the row comes back each time its turn does — until it reads `ok` again, its script file
// changes (a new script is a first record — the round file names the row and the verdict its old script held), or its
// line is deleted by hand. A row's turn is spent — it goes to the back of the queue — when it was judged, when its run
// was killed at the census's limit (with no record yet, the line says `-` for the verdict: a turn and nothing to hold
// it to), and when it read lower and its pair was killed: PAIR_KILL_ROUNDS round, then it waits like any other row. A
// row never started, or lower with a pair the phase's time did not reach, is first again next round.
// A record line that does not read (fewer columns, a verdict that is none of the four, a script that is not 8 hex) stops
// the phase: «못 잼» in the round file, and the record is not written — a cut line read as «no record» would turn the
// row's next lower reading into a first record and erase what it is held to.
// A policy row — not playable and its only known issue a wall line (the census's locked file or gone server:
// such rows carry that one line and nothing else, featurephone-public-data.md §knownIssues_ko) — is not run
// by policy, so its axes measure a refusal screen: an axis going down there is a note, only `status` counts.
// The compat is NEVER written: an UP is a note, a DOWN is a candidate, and a candidate the pair shows again by this
// round's binary is a «suspect» unless the previous round's shows it too and that round had raised it («The pair»).
import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { existsSync, lstatSync, mkdirSync, mkdtempSync, readFileSync, renameSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { basename, dirname, extname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { intakeLinks, native } from './content-key.mjs';
import { parseTitles, population, progressRun, shotTime, starvedTicks } from './playability-census.mjs';

// `short` (the guest ended the long run early) is a measured value here, ranked with `no`: a row the shipped
// page calls longplay `ok` that now quits by itself went down. It read `unknown` until the 14 rows that already
// did so were settled in compat (docs/report/0561, then 0593 re-measured them) — before that the guard 4ece6eeeaa04 would have been a
// suspect every week. The shipped page writes such a row as `unknown` (player-data.mjs), which is still never a
// side: a row already taken down for it does not come back as a candidate.
const MAP = { 'n/a': 'unknown', fail: 'no', none: 'no', uniform: 'no', error: 'no', silent: 'no', slow: 'no', stall: 'no' };
const norm = (v) => MAP[v] ?? v ?? 'unknown';
const RANK = { ok: 2, partial: 1, no: 0, short: 0 };
const STATUS = { playable: 2, limited: 1, 'not-yet': 0 };
const PROBE_AXES = ['boot', 'render', 'input'];
const AXES = [...PROBE_AXES, 'longplay', 'sound', 'speed'];
// A NEW wall (server, purchase check, lock) caps a row whatever its axes say — keep its status as measured.
// One base already carried is a note on a row that stayed playable (1a69522a7d43's «온라인 등록»).
// ponytail: matched on the shipped sentence; a census constant to import is the upgrade if a wall is reworded.
const WALL = /서버|인증|잠긴/;

const policyRow = (b) => b.status !== 'playable' && b.knownIssues_ko?.length === 1 && WALL.test(b.knownIssues_ko[0]);

const rows = (c) => new Map(c.entries.map((e) => [e.sha256, e]));
const statusOf = (ax) =>
  ax.boot === 'ok' && ax.render === 'ok' && ax.input === 'ok' && ax.longplay === 'ok' ? 'playable' : ax.boot === 'ok' && ax.render === 'ok' ? 'limited' : 'not-yet';
// Status of a row outside --long: `limited` only because longplay was not run this round keeps base's.
function lifted(b, n) {
  const newWall = (n.knownIssues_ko ?? []).some((s) => WALL.test(s) && !(b.knownIssues_ko ?? []).includes(s));
  if (n.status !== 'limited' || b.status !== 'playable' || newWall) return n.status;
  const ax = Object.fromEntries(AXES.map((a) => [a, norm(n.axes[a])]));
  return statusOf({ ...ax, longplay: norm(b.axes.longplay) });
}

// One row, base -> new: [{ axis, before, after, dir }] with dir 'down' | 'up'.
function rowDrift(b, n, long) {
  const out = [];
  const step = (axis, before, after, rank, upOnly = false) => {
    if (!(before in rank) || !(after in rank) || rank[before] === rank[after]) return;
    const dir = rank[after] < rank[before] ? 'down' : 'up';
    if (dir === 'down' && upOnly) return;
    out.push({ axis, before, after, dir });
  };
  for (const a of AXES) {
    if (a === 'longplay' && !long) continue;
    step(a, norm(b.axes[a]), norm(n.axes[a]), RANK, a === 'sound' && !long);
  }
  step('status', b.status, long ? n.status : lifted(b, n), STATUS);
  return out;
}

// `starved(sha256, axes)`: the ticks of that row's probes when the probe axes that went down (`axes`) were all read off
// starved probes, else null (starvedIn below).
export function drift(base, cur, long = new Set(), switched = new Set(), starved = () => null) {
  const B = rows(base);
  const down = [];
  const up = [];
  const policy = [];
  const clock = [];
  const clockRan = [];
  const unmeasured = [];
  const noLong = []; // of `unmeasured`: the probes were read, only the long run was not made
  for (const [sha, b] of B) {
    const n = rows(cur).get(sha);
    if (!n) {
      unmeasured.push(sha.slice(0, 12));
      continue;
    }
    // In --long and the run happened (a title whose input is not ok never gets one).
    const ran = long.has(sha.slice(0, 12)) && norm(n.axes.longplay) !== 'unknown';
    // Owed and not made: nothing is judged on it, and it must not pass for a quiet week.
    if (long.has(sha.slice(0, 12)) && !ran && norm(n.axes.input) === 'ok') (unmeasured.push(sha.slice(0, 12)), noLong.push(sha.slice(0, 12)));
    if (ran && switched.has(sha.slice(0, 12))) clockRan.push(sha.slice(0, 12));
    const rowStatus = `${b.status} → ${n.status}`;
    const ds = rowDrift(b, n, ran);
    const probeDown = ds.filter((d) => d.dir === 'down' && PROBE_AXES.includes(d.axis)).map((d) => d.axis);
    const byClock = (d) => ran && switched.has(sha.slice(0, 12)) && (['longplay', 'sound'].includes(d.axis) || (d.axis === 'status' && !probeDown.length));
    const hungry = probeDown.length ? starved(sha, probeDown) : null;
    for (const d of ds) {
      const to = d.dir === 'up' ? up : byClock(d) ? clock : d.axis !== 'status' && policyRow(b) ? policy : down;
      to.push({ sha12: sha.slice(0, 12), rowStatus, ...d, ...(hungry && to === down && [...PROBE_AXES, 'status'].includes(d.axis) ? { starved: hungry } : {}) });
    }
  }
  const added = [...rows(cur).keys()].filter((s) => !B.has(s)).map((s) => s.slice(0, 12));
  return { down, up, policy, clock, clockRan, unmeasured, noLong, added };
}

// Rows whose probe axes differ from the previous round: they get this round's long run.
export const changed = (prev, cur) => {
  const P = rows(prev);
  return [...rows(cur)].filter(([s, n]) => P.has(s) && PROBE_AXES.some((a) => norm(P.get(s).axes[a]) !== norm(n.axes[a]))).map(([s]) => s.slice(0, 12));
};

// The pair's verdict on each candidate (header «The pair»), same row and axis. `pairDown` · `prevDown`: what this
// round's binary and the previous round's read DOWN against the shipped page; prevDown null = that binary was not run.
// `unread` · `prevUnread`: the sha12 each did not get to read, and `noLong` · `prevNoLong` those of them whose probes
// it did read (drift's `noLong`): there a probe axis is judged, and only what the long run shows is cut. `cut` lists
// the binaries that did not read the axis ('pair' · 'prev'). `raised`: the rows the previous round raised (raisedBy) —
// DOWN by both on a row not among them is a suspect, marked `unraised`.
export const confirm = (cands, pairDown, { prevDown = null, unread = [], prevUnread = [], noLong = [], prevNoLong = [], raised = new Set() } = {}) =>
  cands.map((c) => {
    const same = (p) => p.sha12 === c.sha12 && p.axis === c.axis;
    const off = (rows, probed) => rows.includes(c.sha12) && !(PROBE_AXES.includes(c.axis) && probed.includes(c.sha12));
    const cut = [off(unread, noLong) && 'pair', prevDown && off(prevUnread, prevNoLong) && 'prev'].filter(Boolean);
    const [pair, prev] = [pairDown.find(same) ?? null, prevDown?.find(same) ?? null];
    const said = prev && raised.has(c.sha12);
    return { ...c, pair, prev, cut, verdict: cut.length ? 'unpaired' : !pair ? 'load' : said ? 'since-prev' : 'suspect', ...(!cut.length && pair && prev && !said ? { unraised: true } : {}) };
  });
// A round's verdicts as it leaves them for the next (`report --verdicts`): a line a candidate — one both readings took
// off starved probes too (`starved`: no reading, and so not raised). What the next reads off them: the ROWS it raised.
// A row, not an axis: a fault said a round ago is not a new suspect because another of its axes is read DOWN now.
export const verdictLines = (cands, hungry = []) => [...cands, ...hungry.map((c) => ({ ...c, verdict: 'starved' }))].map((c) => `${c.sha12} ${c.axis} ${c.verdict}\n`).join('');
export const raisedBy = (text) => new Set(text.split('\n').map((l) => l.split(' ')).filter((c) => ['suspect', 'since-prev'].includes(c[2])).map((c) => c[0]));
// The same file asked for what that round's pair left unread — this round's --long has those rows — and whether it
// reads at all: `text` null is no file. A round that had candidates (`cands`: its own, worked out again from its files)
// left a line for each; when it did not, `why` is the sentence for this round's file and ledger line (`recheck=failed`).
// Without it an emptied file dropped a play fault the pair had not read from every later round, without a word
// (review of #781, second round, F2).
export function leftByPair(cands, text, round = '?') {
  const read = (text ?? '').split('\n').filter(Boolean).map((l) => l.split(' '));
  const bad = read.findIndex((c) => c.length !== 3 || !/^[0-9a-f]{12}$/.test(c[0]) || ![...AXES, 'status'].includes(c[1]) || ![...VERDICTS, 'starved'].includes(c[2]));
  const has = new Set(read.map((c) => `${c[0]} ${c[1]}`));
  const lost = cands.filter((c) => !has.has(`${c.sha12} ${c.axis}`)).length;
  const what = !cands.length ? null : text == null ? '없다' : !read.length ? '비었다' : bad >= 0 ? `${bad + 1}번째 줄이 깨졌다` : lost ? `후보 ${lost}건의 줄이 없다` : null;
  const why = what && `앞 회차(${round})에는 내림 후보가 ${new Set(cands.map((c) => c.sha12)).size}행(${cands.length}건) 있었는데 그 회차의 짝 판정(pair.verdicts)이 ${what} — 그 회차의 짝이 못 잰 후보가 이번 장주행에서 빠졌을 수 있다(읽힌 줄만 넘겼다 · 그 회차가 올린 행도 읽힌 줄로만 안다: 줄이 없는 행이 두 판 다 내려가면 «앞 회차부터»가 아니라 의심이다)`;
  return { unpaired: [...new Set(read.filter((c) => c[2] === 'unpaired').map((c) => c[0]))], why };
}
// No candidate row judged: every one of them has an axis a binary did not read and no suspect (header «unpaired») — a
// row whose probes were closed as the host's and whose play nobody ran is not a judged row.
export const pairCut = (cands) => VERDICTS.every((v) => (pairRows(cands)[v].length > 0) === (v === 'unpaired'));
// A DOWN that the round and its pair both read off a starved probe is no reading (header «A starved probe»): out of the
// candidates, its row among the unmeasured — and so is a row the pair left unread (pairRows: not one it raised on
// another axis — that row is a suspect, and its unread axis is in the table).
export function settle(d, pairDown, pair = {}) {
  const all = confirm(d.down, pairDown, pair);
  const hungry = all.filter((c) => c.starved && c.pair?.starved);
  const cands = all.filter((c) => !hungry.includes(c));
  return { cands, hungry, unmeasured: [...new Set([...d.unmeasured, ...hungry.map((c) => c.sha12), ...pairRows(cands).unpaired])] };
}
// A row counts once, by the heaviest verdict among its axes.
const VERDICTS = ['suspect', 'unpaired', 'since-prev', 'load'];
export const pairRows = (cands) => {
  const of = new Map();
  for (const c of cands) if (!of.has(c.sha12) || VERDICTS.indexOf(c.verdict) < VERDICTS.indexOf(of.get(c.sha12))) of.set(c.sha12, c.verdict);
  return Object.fromEntries(VERDICTS.map((v) => [v, [...of].filter(([, x]) => x === v).map(([s]) => s)]));
};
// The probe records beside a round's compat (<out>/compat.json → <out>/<sha256>/A.json · B.json), for drift(). Whose
// starving can take an axis down is the census's judgeRuns: input is `ok` when A (the keys) shows a screen B (none) did
// not — a starved B has fewer screens and only ever reads toward `ok`, so A's alone counts; boot · render are `ok` when
// either probe drew, so both must have starved. Asking either probe of every axis hid a dead input a healthy A read
// twice whenever B starved (review of #779 — docs/report/0759).
export const starvedIn = (compat) => (sha, axes) => {
  const [A, B] = ['A', 'B'].map((stem) => readOr(join(dirname(compat), sha, `${stem}.json`), readJson, null));
  return axes.every((a) => starvedTicks(A) && (a === 'input' || starvedTicks(B))) ? [A, B].map((r) => r?.ticks ?? '—').join('/') : null;
};
// The pair needs the long run for a --long row's longplay, sound and status — a status that fell with a probe axis too.
// The round made no long run on such a row (its input was not `ok`), and on the emulated clock the pair's probes read
// `ok` again whenever the fall was the host's: leaving the long run out there closed the row as the host's with its
// play never run by anyone that week, and a week later both binaries carried whatever had gone wrong (review of #781,
// F1 · F2). 12-27's eight candidates were all such rows: 16 runs of 600 s, measured in docs/report/0760 §3.
const suspectRows = (cands) => pairRows(cands).suspect.length;
const needsLong = (c, long) => long.has(c.sha12) && ['longplay', 'sound', 'status'].includes(c.axis);

const sha12s = (file, keep = () => true) => new Set(readFileSync(file, 'utf8').split('\n').map((l) => l.split('#')[0].trim().split(/\s+/)).filter((c) => c[0] && keep(c)).map((c) => c[0].slice(0, 12)));
const onEmulated = (c) => c[3] === 'emulated'; // a --long line: `<sha12> [secs] [recipe | -] [emulated]`
const readJson = (p) => JSON.parse(readFileSync(p, 'utf8'));
const lines = (xs) => [...new Set(xs)].map((s) => s + '\n').join('');
const sha256 = (buf) => createHash('sha256').update(buf).digest('hex');
const readOr = (p, f, none) => (p && existsSync(p) ? f(p) : none);

// A long run the previous round owed and did not judge is asked again, this many rounds in a row at most: a title the
// census kills every week would otherwise be 600 s (and up to 105 min of wall) a week for nothing.
export const REASK_CAP = 3;
// What the previous round leaves for this one's --long: its clock notes and its unjudged --long rows. `asked` is that
// round's own count per sha12; a guard is asked by every round and carries none.
export function reask(d, long, asked = new Map(), guards = new Set()) {
  const again = [];
  const capped = [];
  for (const s of new Set([...d.clock.map((c) => c.sha12), ...d.unmeasured.filter((u) => long.has(u))])) {
    if (guards.has(s)) continue;
    const n = asked.get(s) ?? 0;
    (n >= REASK_CAP ? capped : again).push([s, n + 1]);
  }
  return { again, capped: capped.map(([s]) => s) };
}
const readAsked = (p) => new Map(readOr(p, (f) => readFileSync(f, 'utf8'), '').split('\n').map((l) => l.split(' ')).filter((c) => /^\d+$/.test(c[1] ?? '')).map((c) => [c[0], Number(c[1])]));

// ── play progress (header «Play progress») ───────────────────────────────────────────────────────
const RANKP = { ok: 2, stuck: 1, error: 0 };
// How many rounds in a row a lower row whose pair was killed stays at the head of the queue (two runs a round).
export const PAIR_KILL_ROUNDS = 1;
const tail = (r) => (r.shot_names ?? []).map((n, i) => [shotTime(n), r.shots?.[i]]).filter(([t]) => t > (r.secs * 2) / 3 && t <= r.secs).map(([, h]) => h);
// Dead, or frozen: a title that still answers its keys shows more than one picture in 200 s of them.
const blocked = (r) => r.result === 'FAIL' || (r.uncaught_threads ?? 0) > 0 || (tail(r).length >= 2 && new Set(tail(r)).size === 1);
// One scripted row: `rec` is the record it is held to (null: none, or one made with another script), P this round's
// run and P2 its pair. kind: first · up · same · no-reach (not lower than a record that is not `ok`) · flap (the pair
// did not agree) · suspect · stale · unmeasured (no run, a run the census killed, or a lower run with no pair).
export function progressRow(rec, P, P2) {
  const now = progressRun(P);
  if (!now) return { kind: 'unmeasured', now: P ? 'killed' : 'not run' };
  const base = rec?.verdict;
  if (!(base in RANKP) || RANKP[now] >= RANKP[base]) return { kind: now !== 'ok' ? 'no-reach' : base === 'ok' ? 'same' : base ? 'up' : 'first', now };
  const pair = progressRun(P2);
  if (!pair) return { kind: 'unmeasured', now, pair: P2 ? 'killed' : 'not run' };
  if (RANKP[pair] >= RANKP[base]) return { kind: 'flap', now, pair };
  return { kind: blocked(P) && blocked(P2) ? 'suspect' : 'stale', now, pair };
}
const RECORD_HEAD = [
  '# wie weekly watch — play progress of the scripted rows: the verdict each is held to (scripts/regression-diff.mjs «Play progress»).',
  '# <sha12>\t<the last round that ran it>\t<verdict on record: ok · stuck · error, or - for a turn that left none>\t<engine pin of that verdict>\t<its script: sha256 first 8>',
  '# Delete a line and the row\'s next run is a first record — for a `stuck` that is simply how the title now plays.',
];
// `why` is the sentence for the round file. A line is `<sha12> <date> <ok|stuck|error|-> <pin> <script8|->`.
const fail = (why) => Object.assign(new Error(why), { why });
export function readRecord(p) {
  const record = new Map();
  readOr(p, (f) => readFileSync(f, 'utf8'), '').split('\n').forEach((l, i) => {
    if (!l || l.startsWith('#')) return;
    const [s, measured, verdict, pin, script] = l.split('\t');
    if (!(verdict in RANKP || verdict === '-') || !/^([0-9a-f]{8}|-)$/.test(script ?? '')) throw fail(`진행 기록(progress.tsv)의 ${i + 1}번째 줄이 깨졌다(칸이 모자라거나, 판정 값이 ok · stuck · error · - 가 아니거나, 대본 칸이 해시 8자가 아니다) — 이번 회차의 진행은 재지 않았고 기록은 덮지 않았다. 그 줄을 고치거나 지운 뒤 다시 돌린다`);
    record.set(s, { measured, verdict, pin, script });
  });
  return record;
}
const titleLines = (text) => text.split('\n').map((l) => l.split('#')[0].trim().split(/\s+/)).filter((c) => c[0]);
const CARRIER = /^wie-(ktf|lgt|skt|j2me)\//;

// This round's scripted rows: [sha12, script path] in the order they are owed, and the counts for the round file.
export function progressPick({ base, cur, record, clock, keysDir, recipeDirs, changed = [], owed = [], count }) {
  const named = new Map(clock.split('\n').map((l) => l.split('\t')).filter((c) => c[1] === 'emulated').map((c) => [c[0], /(\S+\.keys)/.exec(c[2] ?? '')?.[1]]));
  const scriptOf = (s) => [named.get(s) && join(keysDir, named.get(s)), ...recipeDirs.map((d) => join(d, `${s}.keys`))].find((p) => p && existsSync(p));
  const first = new Set(changed.map((p) => CARRIER.exec(p)?.[1].toUpperCase()).filter(Boolean));
  const C = rows(cur);
  const scripted = base.entries.map((e) => ({ sha12: e.sha256.slice(0, 12), platform: e.platform, script: scriptOf(e.sha256.slice(0, 12)), n: C.get(e.sha256) })).filter((r) => r.script);
  // A row whose probes did not boot and draw this round has no play to reach; the probe axes speak for it.
  const eligible = scripted.filter((r) => r.n && norm(r.n.axes.boot) === 'ok' && norm(r.n.axes.render) === 'ok');
  const turn = (r) => String(owed.includes(r.sha12) ? owed.indexOf(r.sha12) : 9999).padStart(4, '0');
  const key = (r) => `${turn(r)} ${first.has(r.platform) ? 0 : 1} ${record.get(r.sha12)?.measured || '0000-00-00'} ${r.sha12}`;
  eligible.sort((a, b) => key(a).localeCompare(key(b)));
  // On record and with no script any more: the row left the watch, and only its name can say so.
  const gone = [...record.keys()].filter((s) => !scriptOf(s)).sort();
  return { picked: eligible.slice(0, count), scripted: scripted.length, eligible: eligible.length, first: [...first].sort(), gone, owed: eligible.filter((r) => owed.includes(r.sha12)).length };
}
// What a round still owes the rows it picked: those whose record line it did not date (progressRound: `spent`).
export const owedRows = (titles, record, date) => titleLines(titles).map((c) => c[0]).filter((s) => record.get(s)?.measured !== date);
// The round's progress.titles: the counts for the round file, then a census --titles line a row, in turn order. Every
// line is on the emulated clock — on the wall clock the same script lands on other screens under load (docs/report/0738).
export const pickTitles = (pick) =>
  [`# scripted=${pick.scripted} eligible=${pick.eligible} first=${pick.first.join(',')} gone=${pick.gone.join(',')} owed=${pick.owed}`, ...pick.picked.map((r) => `${r.sha12} 600 ${resolve(r.script)} emulated`)].map((l) => l + '\n').join('');

// The round's progress rows judged, and the record as this round leaves it. Reads <round>/progress.titles ·
// progress.base.tsv (the record as it was when the round picked — a resumed round reads the same) · out/<sha256>/P·P2.json.
export function progressRound(dir, cur, date, pin) {
  const record = readRecord(join(dir, 'progress.base.tsv')); // first: a record that does not read is the reason there is no pick
  const text = readFileSync(join(dir, 'progress.titles'), 'utf8');
  const head = /^# scripted=(\d+) eligible=(\d+) first=(\S*)(?: gone=(\S*))?(?: owed=(\d+))?/m.exec(text) ?? [];
  const full = new Map(cur.entries.map((e) => [e.sha256.slice(0, 12), e.sha256]));
  const out = [];
  for (const [s, , script] of titleLines(text)) {
    const run = (stem) => readOr(join(dir, 'out', full.get(s) ?? s, `${stem}.json`), readJson, null);
    const script8 = readOr(script, (f) => sha256(readFileSync(f)).slice(0, 8), null);
    const rec = record.get(s);
    const judged = rec && rec.verdict in RANKP ? rec : null; // `-`: a turn spent, no verdict to hold the row to
    const held = judged && judged.script === script8 ? judged : null;
    // `old`: what the row's previous script held — this round's verdict is a first record under the new one.
    const row = { sha12: s, base: held, ...(judged && !held ? { old: judged } : {}), ...progressRow(held, run('P'), run('P2')) };
    out.push(row);
    // The turn is spent when the row was judged, or its run — or its pair's — was killed (the same host would kill it
    // again next week); a row never started, or lower with a pair that was not run, keeps its place at the head of the
    // queue. A row with no record spends it too: left out, the rows the census kills would be first every week.
    const spent = row.kind !== 'unmeasured' || row.now === 'killed' || row.pair === 'killed';
    const moved = ['first', 'up', 'same', 'no-reach'].includes(row.kind);
    if (moved) record.set(s, { measured: date, verdict: row.now, pin: pin.slice(0, 8), script: script8 });
    else if (spent) record.set(s, rec ? { ...rec, measured: date } : { measured: date, verdict: '-', pin: '-', script: script8 ?? '-' });
  }
  const n = (...kinds) => out.filter((r) => kinds.includes(r.kind)).length;
  return { rows: out, record, scripted: Number(head[1] ?? 0), eligible: Number(head[2] ?? 0), first: head[3] ?? '', gone: (head[4] ?? '').split(',').filter(Boolean), owed: Number(head[5] ?? 0), measured: out.length - n('unmeasured'), suspects: out.filter((r) => r.kind === 'suspect').map((r) => r.sha12) };
}
const recordText = (record) => [...RECORD_HEAD, ...[...record].sort(([a], [b]) => a.localeCompare(b)).map(([s, r]) => [s, r.measured, r.verdict, r.pin, r.script].join('\t'))].join('\n') + '\n';
const KIND_KO = { suspect: '**퇴행 의심**', stale: '대본 갱신 필요(전에는 닿던 대본)', 'no-reach': '못 잼 — 대본이 닿지 않음(닿은 기록 없음)', flap: '짝이 달라 접음', unmeasured: '못 잼', up: '올림', first: '첫 기록', same: '같음' };
function progressMarkdown(pr) {
  if (!pr) return { bullet: [], section: [] };
  if (pr.failed) return { bullet: [`- 플레이 진행(대본이 있는 행): **못 잼** — ${pr.failed}`], section: [] };
  const n = (...kinds) => pr.rows.filter((r) => kinds.includes(r.kind)).length;
  const shown = pr.rows.filter((r) => !['same', 'first'].includes(r.kind));
  const why = (r) => (r.kind !== 'unmeasured' ? '' : r.pair ? ` (짝 ${r.pair === 'killed' ? '강제 종료' : '미실행'})` : r.now === 'killed' ? ' (시한 강제 종료)' : ' (미실행 — 시간 상한 · 파일 없음)');
  const names = (xs) => xs.map((s) => `\`${s}\``).join(' ');
  const rescripted = pr.rows.filter((r) => r.old).map((r) => r.sha12);
  const was = (r) => (r.base ? `${r.base.verdict} (\`${r.base.pin}\`)` : r.old ? `${r.old.verdict} (\`${r.old.pin}\`) — 옛 대본` : '없음');
  const kind = (r) => (r.kind === 'no-reach' && r.old ? `못 잼 — 바뀐 대본이 닿지 않음(옛 대본의 기록 ${r.old.verdict})` : KIND_KO[r.kind]);
  return {
    bullet: [
      `- 플레이 진행(대본이 있는 행 · 대본 + 600s · 새 시계): 잰 행 ${pr.measured} · 내려간 행 ${n('suspect', 'stale')}(퇴행 의심 ${n('suspect')} · 대본 갱신 필요 ${n('stale')}) · 대본이 낡아 못 잰 행 ${n('no-reach')} · 못 잼 ${n('unmeasured')} · 짝이 달라 접음 ${n('flap')} — 이번 차례 ${pr.rows.length}행 / 대본 있는 행 ${pr.scripted}(프로브가 켜지고 그린 행 ${pr.eligible})${pr.owed ? ` · 지난 회차가 고르고 못 돌려 맨 앞에 둔 행 ${pr.owed}` : ''}${pr.first ? ` · 먼저 잰 통신사 ${pr.first}` : ''}`,
      ...(rescripted.length ? [`- 플레이 진행 — 대본이 바뀐 행 ${rescripted.length}(이번 판정이 새 대본의 첫 기록이다 · 옛 대본의 기록과 견주지 않았다): ${names(rescripted)}`] : []),
      ...(pr.gone?.length ? [`- ★플레이 진행 — 기록은 있는데 대본 파일이 없어진 행 ${pr.gone.length}(더는 재지 않는다 · 기록 줄은 그대로 뒀다): ${names(pr.gone)}`] : []),
    ],
    section: [
      '## 플레이 진행 (대본이 있는 행 · 지난 기록 → 이번 · 짝 · 가름 — 같음 · 첫 기록은 줄이지 않고 뺐다)',
      '',
      ...(shown.length
        ? ['| sha12 | 지난 기록(핀) | 이번 | 짝 | 가름 |', '|---|---|---|---|---|', ...shown.map((r) => `| \`${r.sha12}\` | ${was(r)} | ${RANKP[r.now] === undefined ? '—' : r.now} | ${r.pair && RANKP[r.pair] !== undefined ? r.pair : '—'} | ${kind(r)}${why(r)} |`)]
        : ['(없음)']),
      '',
      '가름: 두 번 다 죽었거나(FAIL · 게스트 스레드 사망) 마지막 1/3 의 화면이 한 장이면 퇴행 의심, 살아서 화면이 바뀌는데 새 화면에 닿지 못하면 대본 갱신 필요. 못 잰 행은 내려가지 않은 행이 아니다.',
      '',
    ],
  };
}

// `started` is the round's first start: a resumed round's last invocation alone took seconds (2026-10-20 read «3s»).
function markdown({ base, cur, long, emulated = new Set(), res, pin, toolPin, started, now = Math.floor(Date.now() / 1000), date, progress = null, recheckFailed = null, asked = null }) {
  const elapsed = now - started;
  const by = pairRows(res.cands);
  const sus = by.suspect.length + (progress?.suspects ?? []).filter((s) => !by.suspect.includes(s)).length;
  const names = (xs) => xs.map((s) => `\`${s}\``).join(' ');
  const read = (p, cut) => (p ? p.after + (p.starved ? ' (굶은 프로브)' : '') : cut ? '미측' : '내려가지 않음');
  const KO = { suspect: res.alone ? '**재현** — 앞 판과 견주지 못했다' : '**재현** — 이번 판에서만', load: '부하 탓으로 닫음', 'since-prev': '앞 회차부터', unpaired: '못 잼' };
  const ko = (c) => (c.unraised ? '**재현** — 두 판 다 내려갔고 앞 회차가 올린 적 없다' : KO[c.verdict]);
  // Rows raised though the previous binary reads them DOWN too: that round never said so (header «since-prev»).
  const unraised = by.suspect.filter((s) => res.cands.some((c) => c.sha12 === s && c.unraised));
  // Suspects with an axis the pair's long run did not get to (header «unpaired»).
  const half = by.suspect.filter((s) => res.cands.some((c) => c.sha12 === s && c.verdict === 'unpaired'));
  // The emulated clock's blind side, said wherever a row was closed on it (header «load»).
  const BLIND = '새 시계는 실제 시간에서만 나는 고장(느려짐)을 보지 못한다 — 닫은 행은 호스트 부하일 수도, 그런 고장일 수도 있다';
  const pm = progressMarkdown(progress);
  const t = (xs, head, f) => (xs.length ? [head, `|${'---|'.repeat(head.split('|').length - 2)}`, ...xs.map(f)] : ['(없음)']);
  return [
    `# wie 주간 퇴행 감시 — ${date}`,
    '',
    `- 측정 바이너리 핀: \`${pin}\` (release \`wie_validate\` · 주간 감시면 origin/main, 손으로 돌렸으면 넘긴 sha)`,
    `- 도구 핀: \`${toolPin}\` · 대조 기준: \`docs/player-data/compat.json\` (enginePin \`${base.enginePin}\` · ${base.entries.length}행)`,
    `- 걸린 시간: ${elapsed}s (${(elapsed / 3600).toFixed(2)}h) · 이번 회차 측정 행 ${cur.entries.length} · 미측 ${res.unmeasured.length} · 장주행(L 600s) 대상 ${long.size}행 · 그 가운데 새 시계(\`--emulated-clock\`) ${emulated.size}행`,
    `- ★퇴행 의심(짝 재현) **${sus}행** · 내림 후보 ${new Set(res.cands.map((c) => c.sha12)).size}행(${res.cands.length}건) · 올림(참고) ${res.up.length} · 정책 행 축 변화(참고) ${res.policy.length} · 시계 전환 차이(참고) ${res.clock.length} — compat 는 고치지 않았다`,
    ...(res.paired && res.cands.length
      ? [
          res.alone
            ? `- 짝 재측(새 시계 · 이번 판만 — **앞 판과 견주지 못했다**: ${res.alone} · compat 의 값과 견줬다): 다시 내려간 행 ${by.suspect.length} · 새 시계에서는 내려가지 않아 부하 탓으로 보고 닫은 행 ${by.load.length} · 못 잰 행 ${by.unpaired.length}. ${BLIND}.`
            : `- 짝 재측(새 시계 · 앞 회차의 판 \`${(res.prevPin ?? '?').slice(0, 8)}\` 과 같은 순간에 나란히): 이번 판에서만 내려간 행 ${by.suspect.length - unraised.length} · 두 판 다 내려갔는데 앞 회차가 올린 적 없어 의심으로 올린 행 ${unraised.length} · 이번 판이 새 시계에서는 내려가지 않아 부하 탓으로 보고 닫은 행 ${by.load.length} · 앞 회차부터 그랬던 행(두 판 다 내려감 · 앞 회차가 올렸다) ${by['since-prev'].length} · 못 잰 행 ${by.unpaired.length}. ${BLIND}.`,
          ...(pairCut(res.cands) ? ['- ★**못 끝낸 회차다** — 짝이 후보를 하나도 판정하지 못했다. 의심이 0 이어도 원장 줄은 CLEAR 가 아니라 `WIE_REGRESSION_INCOMPLETE stage=pair` 다 · 같은 날 다시 돌리면 이어서 잰다.'] : []),
          ...(unraised.length ? [`- ★두 판 다 내려갔지만 앞 회차가 의심으로도 «앞 회차부터»로도 올린 적 없는 행(앞 회차의 짝이 못 쟀거나 그 회차가 재지 않은 내림이다 · 장주행 축이면 compat 의 값과 시계가 달라서일 수도 있다 — 의심으로 올렸다): ${names(unraised)}`] : []),
          ...(by['since-prev'].length ? [`- 앞 회차부터 그랬던 행(이번 회차의 의심이 아니다 · 앞 회차가 올렸다 · compat 가 그 전의 값이다): ${names(by['since-prev'])}`] : []),
          ...(by.unpaired.length ? [`- ★짝이 상한(회차 상한 · 실행당 강제 종료)에 걸려 못 잰 후보 행(의심으로 올리지 않았다 · 다음 회차의 장주행 대상이고, 거기서 다시 내려가면 의심이다): ${names(by.unpaired)}`] : []),
          ...(half.length ? [`- 의심으로 올린 행 가운데 짝 장주행이 상한에 걸려 장주행 축(longplay · sound · status)은 못 잰 행(프로브 축은 두 판이 다 읽어 판정했다 · 다음 회차의 장주행 대상이다): ${names(half)}`] : []),
        ]
      : []),
    ...pm.bullet,
    ...(recheckFailed ? [`- ★지난 회차 재확인 **못 함**: 지난 회차가 판정 없이 남긴 행(시계 전환 참고 · 못 잰 장주행 · 짝이 못 잰 후보)을 이번 장주행에 다 넣지 못했다 — ${recheckFailed}`] : []),
    ...(asked?.again.length ? [`- 지난 회차가 판정 없이 남겨 다시 물은 장주행 ${asked.again.length}행(연속 회차 수 · 상한 ${REASK_CAP}): ${asked.again.map(([s, n]) => `\`${s}\` ${n}`).join(' · ')}`] : []),
    ...(asked?.capped.length ? [`- ★되묻기 상한(${REASK_CAP}회차)에 닿아 더 묻지 않는 장주행 ${asked.capped.length}행: ${asked.capped.map((s) => `\`${s}\``).join(' ')} — 프로브 축이 움직일 때에만 다시 잰다`] : []),
    '',
    '## 퇴행 의심 · 내림 후보 (sha12 · 축 · 전 → 후 · 짝 재측: 이번 판 · 앞 회차의 판 · 가름)',
    '',
    ...t(res.cands, '| sha12 | 축 | 전 | 후 | 짝(이번 판) | 짝(앞 판) | 가름 | 행 상태(compat → 이번) |', (c) => `| \`${c.sha12}\` | ${c.axis} | ${c.before} | ${c.after}${c.starved ? ' (굶은 프로브)' : ''} | ${res.paired ? read(c.pair, c.cut.includes('pair')) : '미측'} | ${res.paired && !res.alone ? read(c.prev, c.cut.includes('prev')) : '—'} | ${res.paired ? ko(c) : '못 잼'} | ${c.rowStatus} |`),
    '',
    ...pm.section,
    ...(sus
      ? ['다음 행동: 의심 행마다 앞 회차의 핀(견주지 못했으면 compat 핀)과 이번 핀 사이를 같은 시각 짝으로 좁혀(`wie_validate` 전/후 바이너리 · `--emulated-clock`) 원인 PR 을 찾고 티켓을 연다 — compat 행은 그 티켓이 고친다.', '']
      : []),
    '## 정책 행 축 변화 (참고 — 잠김·서버 벽 행은 축 내림을 퇴행으로 세지 않는다 · status 만 센다)',
    '',
    ...t(res.policy, '| sha12 | 축 | 전 | 후 | 행 상태(compat → 이번) |', (c) => `| \`${c.sha12}\` | ${c.axis} | ${c.before} | ${c.after} | ${c.rowStatus} |`),
    '',
    ...(res.clock.length
      ? ['## 시계 전환 차이 (참고 — 장주행을 이번 회차에 처음 새 시계로 잰 행 · compat 의 값은 벽시계로 잰 것이라 이 내림은 퇴행으로 세지 않는다 · 다음 회차가 이 행의 장주행을 다시 돌려 그때부터 센다)', '', ...t(res.clock, '| sha12 | 축 | 전 | 후 | 행 상태(compat → 이번) |', (c) => `| \`${c.sha12}\` | ${c.axis} | ${c.before} | ${c.after} | ${c.rowStatus} |`), '']
      : []),
    '## 올림 (참고 — compat 는 자동으로 고치지 않는다)',
    '',
    ...t(res.up, '| sha12 | 축 | 전 | 후 |', (c) => `| \`${c.sha12}\` | ${c.axis} | ${c.before} | ${c.after} |`),
    '',
    `## 미측 행 (${res.unmeasured.length} — 굶은 프로브 · 시한에 끊긴 장주행 등, 판정 없음)`,
    '',
    res.unmeasured.length ? res.unmeasured.map((s) => `\`${s}\``).join(' ') : '(없음)',
    ...(res.hungry?.length
      ? ['', `- 굶은 프로브가 읽은 내림(본 · 짝 두 번 다 — 판정 없음 · 후보에서 뺐다 · 30초에 돈 tick A/B): ${res.hungry.filter((c) => c.axis !== 'status' || !res.hungry.some((o) => o.sha12 === c.sha12 && o.axis !== 'status')).map((c) => `\`${c.sha12}\` ${c.axis} ${c.before} → ${c.after} (본 ${c.starved} · 짝 ${c.pair.starved})`).join(' · ')}`]
      : []),
    ...(res.added.length ? ['', `## compat 에 없는 행 (${res.added.length})`, '', res.added.map((s) => `\`${s}\``).join(' ')] : []),
    '',
  ].join('\n');
}

// What follows the census's ledger line. `unmeasured` is the «미측 행» count: before it, a week whose guards were all
// killed read as a bare CLEAR. `starved` names the rows of it whose DOWN both readings took off starved probes — the
// first three and `+<the rest>` — so the same name two weeks running is seen in the ledger, not only in the round file.
// The pair's words («The pair»): `unpaired` and `since-prev` name their rows like `starved` — a fault that stays while
// compat is not yet fixed is one name week after week; `load` is a row count — a CLEAR that closed eight candidates as
// the host's says so; `pair=alone` when there was no previous binary to read beside; `pair=cut` when the pair judged no
// candidate (the census then writes INCOMPLETE, not CLEAR).
const ledgerWords = (res, progress, recheckFailed) => {
  const thin = [...new Set((res.hungry ?? []).map((c) => c.sha12))];
  const by = pairRows(res.cands ?? []);
  const named = (k, xs) => (xs.length ? [`${k}=${xs.slice(0, 3).join(',')}${xs.length > 3 ? `+${xs.length - 3}` : ''}`] : []);
  const pair = res.paired ? [...named('unpaired', by.unpaired), ...(by.load.length ? [`load=${by.load.length}`] : []), ...named('since-prev', by['since-prev']), ...(res.alone && res.cands.length ? ['pair=alone'] : []), ...(pairCut(res.cands) ? ['pair=cut'] : [])] : [];
  return [`unmeasured=${res.unmeasured.length}`, ...named('starved', thin), ...pair, ...(progress ? [progress.failed ? 'progress=unmeasured' : `progress=${progress.measured}/${progress.rows.length}`] : []), ...(recheckFailed ? ['recheck=failed'] : [])].join(' ');
};

const [cmd, ...rest] = process.argv.slice(2);
const opt = {};
for (let i = 0; i < rest.length; i += 2) opt[rest[i].replace(/^--/, '')] = rest[i + 1];

if (cmd === 'changed') {
  for (const s of changed(readJson(opt.base), readJson(opt.new))) console.log(s);
} else if (cmd === 'noted') {
  const long = sha12s(opt.long);
  // A round from before the clock list left no clock.switched: it has no note, and its unjudged rows are still asked.
  // A round that ran a title on the emulated clock wrote one — gone, its notes cannot be worked out: rc 1.
  const d = drift(readJson(opt.base), readJson(opt.new), long, sha12s(opt.long, onEmulated).size ? sha12s(opt['clock-switched']) : readOr(opt['clock-switched'], sha12s, new Set()));
  const r = reask(d, long, readAsked(opt.asked), new Set((opt.guards ?? '').split(/\s+/).filter(Boolean)));
  if (opt.reask) writeFileSync(opt.reask, [...r.again.map(([s, n]) => `${s} ${n}`), ...r.capped.map((s) => `${s} capped`)].map((l) => l + '\n').join(''));
  // The candidates that round's pair did not get to read: a long-run downgrade among them would not be asked again (its
  // probes did not move), and what is not a candidate here is never judged. No cap: it was never judged at all.
  const left = opt.verdicts ? leftByPair(d.down, readOr(opt.verdicts, (f) => readFileSync(f, 'utf8'), null), basename(dirname(resolve(opt.verdicts)))) : { unpaired: [] };
  if (left.why && opt['recheck-failed']) writeFileSync(opt['recheck-failed'], left.why + '\n');
  process.stdout.write(lines([...r.again.map(([s]) => s), ...left.unpaired]));
} else if (cmd === 'intake') {
  // Listed titles whose file came through the intake queue and is not in the corpus, one link a row, named by sha12
  // like the pair corpus. The engine is asked only when the queue holds one of them.
  const keysOf = (paths) => {
    if (!opt['identify-bin']) throw new Error('intake: --identify-bin <wie_identify> — the engine names the container, the key prefix does not');
    return native(paths, opt['identify-bin']).map((n) => n.contentKey);
  };
  console.log([...intakeLinks(readJson(opt.base).entries, opt.root, opt.corpus, keysOf).values()].filter(Boolean).length);
} else if (cmd === 'progress-pick') {
  const record = readRecord(opt.record);
  const owed = owedRows(readOr(opt.owed, (f) => readFileSync(f, 'utf8'), ''), record, opt['owed-date']);
  const pick = progressPick({ base: readJson(opt.base), cur: readJson(opt.new), record, owed, clock: readOr(opt.clock, (f) => readFileSync(f, 'utf8'), ''), keysDir: opt.keys, recipeDirs: opt.recipes.split(/\s+/).filter(Boolean), changed: readOr(opt.changed, (f) => readFileSync(f, 'utf8'), '').split('\n'), count: Number(opt.rows) });
  writeFileSync(opt.out, pickTitles(pick));
  console.log(pick.picked.length);
} else if (cmd === 'progress-pair') {
  // The rows that read lower than their record: their own --titles lines again, for the census's `--as P2`.
  const low = new Set(progressRound(opt.round, readJson(opt.new), '', '').rows.filter((r) => r.kind === 'unmeasured' && RANKP[r.now] !== undefined).map((r) => r.sha12));
  const again = readFileSync(join(opt.round, 'progress.titles'), 'utf8').split('\n').filter((l) => low.has(l.split(' ')[0]));
  writeFileSync(opt.out, again.map((l) => l + '\n').join(''));
  console.log(again.length);
} else if (cmd === 'candidates') {
  const long = sha12s(opt.long);
  const { down } = drift(readJson(opt.base), readJson(opt.new), long, opt['clock-switched'] ? sha12s(opt['clock-switched']) : undefined);
  const paths = new Map(readJson(opt.population).titles.map((t) => [t.sha.slice(0, 12), t.path]));
  rmSync(opt['pair-corpus'], { recursive: true, force: true });
  mkdirSync(opt['pair-corpus'], { recursive: true });
  const linked = new Set();
  for (const c of down) {
    if (linked.has(c.sha12)) continue;
    linked.add(c.sha12);
    // Named by sha12, so the pair corpus spells no title.
    const p = paths.get(c.sha12);
    const link = join(opt['pair-corpus'], c.sha12 + extname(p));
    if (!lstatSync(link, { throwIfNoEntry: false })) symlinkSync(p, link);
  }
  writeFileSync(opt['pair-long'], lines(down.filter((c) => needsLong(c, long)).map((c) => c.sha12)));
  console.log(linked.size);
} else if (cmd === 'report') {
  const base = readJson(opt.base);
  const cur = readJson(opt.new);
  const long = sha12s(opt.long);
  const d = drift(base, cur, long, opt['clock-switched'] ? sha12s(opt['clock-switched']) : undefined, starvedIn(opt.new));
  // The pair's two readings. A compat that is not there is a pair the round's limit did not let start: every row unread.
  const none = { entries: [] };
  const pairLong = opt.pair ? sha12s(opt['pair-long']) : new Set();
  const pair = opt.pair ? drift(base, readOr(opt.pair, readJson, none), pairLong, undefined, starvedIn(opt.pair)) : { down: [], unmeasured: [], noLong: [] };
  // Neither a reason nor a previous reading: a census.sh from before the pair moved clocks ran this (the launchd job runs
  // the lane tree's copy, the tools are the measured tree's) — its pair is on the wall clock, and the round file says so.
  const alone = readOr(opt['pair-alone'], (f) => readFileSync(f, 'utf8').trim(), '') || (opt['pair-prev'] ? null : '이 짝을 돌린 드라이버가 앞 판을 넘기지 않았다 — 옛 `regression-census.sh` 면 짝도 벽시계로 잰 것이다');
  const prev = alone ? null : drift(base, readOr(opt['pair-prev'], readJson, none), pairLong);
  const raised = raisedBy(readOr(opt['prev-verdicts'], (f) => readFileSync(f, 'utf8'), ''));
  const res = { ...d, ...settle(d, pair.down, { unread: pair.unmeasured, noLong: pair.noLong, prevDown: prev?.down ?? null, prevUnread: prev?.unmeasured ?? [], prevNoLong: prev?.noLong ?? [], raised }), paired: Boolean(opt.pair), alone, prevPin: opt['pair-prev-pin'] };
  if (opt.verdicts) writeFileSync(opt.verdicts, opt.pair ? verdictLines(res.cands, res.hungry) : '');
  if (opt['clock-ran']) writeFileSync(opt['clock-ran'], lines(d.clockRan));
  // Play progress never stops the round file: a phase that left nothing readable is written as «못 잼», not as no rows.
  let progress = null;
  if (opt.progress) {
    try {
      const why = readOr(join(opt.progress, 'progress.failed'), (f) => readFileSync(f, 'utf8').trim(), '');
      if (why) throw fail(why);
      progress = progressRound(opt.progress, cur, opt.date, opt.pin);
      if (opt['progress-record']) {
        // Whole, beside the record, then renamed: a round that dies here leaves last week's file, not half of this one's.
        writeFileSync(`${opt['progress-record']}.tmp`, recordText(progress.record));
        renameSync(`${opt['progress-record']}.tmp`, opt['progress-record']);
      }
    } catch (e) {
      progress = { failed: e.why ?? `이번 회차의 대본 행 목록 · 기록을 읽지 못했거나 기록을 쓰지 못했다(${e.code ?? e.name}) — 기록은 지난 회차의 것 그대로다`, suspects: [] };
    }
  }
  const recheckFailed = readOr(opt['recheck-failed'], (f) => readFileSync(f, 'utf8').trim(), null);
  const askedText = readOr(opt.reask, (f) => readFileSync(f, 'utf8'), '');
  const asked = { again: [...readAsked(opt.reask)], capped: titleLines(askedText).filter((c) => c[1] === 'capped').map((c) => c[0]) };
  const md = markdown({ base, cur, long, emulated: sha12s(opt.long, onEmulated), res, pin: opt.pin, toolPin: opt['tool-pin'], started: Number(opt.started), date: opt.date, progress, recheckFailed, asked });
  writeFileSync(opt.out, md);
  if (opt.ledger) writeFileSync(opt.ledger, ledgerWords(res, progress, recheckFailed) + '\n');
  console.log(new Set([...pairRows(res.cands).suspect, ...(progress?.suspects ?? [])]).size);
} else if (cmd === 'selftest') {
  const ax = (o = {}) => ({ boot: 'ok', render: 'ok', input: 'ok', longplay: 'ok', sound: 'ok', speed: 'ok', ...o });
  const row = (n, status, axes, extra = {}) => ({ sha256: String(n).repeat(64).slice(0, 64), status, axes, knownIssues_ko: [], ...extra });
  // Base in the shipped vocabulary, «new» in the census's — the two a real round compares.
  const base = { enginePin: 'x', entries: [row(1, 'playable', ax()), row(2, 'limited', ax({ render: 'no', input: 'unknown', longplay: 'unknown' })), row(3, 'playable', ax())] };
  const cur = { entries: [row(1, 'limited', ax({ input: 'none', longplay: 'n/a' })), row(2, 'limited', ax({ longplay: 'n/a' })), row(3, 'limited', ax({ longplay: 'n/a', sound: 'silent', speed: 'n/a' }))] };
  const d = drift(base, cur);
  const k = (xs) => xs.map((x) => `${x.sha12.slice(0, 1)}:${x.axis}`).sort().join(' ');
  const L1 = new Set(['111111111111']);
  const cases = [
    ['one row down: input ok -> none, and its status with it', k(d.down) === '1:input 1:status'],
    ['one row up: render no -> ok (a note, not a candidate)', k(d.up) === '2:render'],
    ['an unchanged row with no long run this round is unchanged', !d.down.concat(d.up).some((x) => x.sha12.startsWith('3'))],
    ['a long-run row: longplay error is down', k(drift(base, { entries: [row(1, 'limited', ax({ longplay: 'error' }))] }, L1).down) === '1:longplay 1:status'],
    ['a long row whose long run never happened: silent is not down', drift(base, { entries: [row(1, 'limited', ax({ input: 'none', longplay: 'n/a', sound: 'silent' }))] }, L1).down.every((x) => x.axis !== 'sound')],
    ['a long row whose long run ended early is down, and its status with it', k(drift(base, { entries: [row(1, 'limited', ax({ longplay: 'short' }))] }, L1).down) === '1:longplay 1:status'],
    ['a row the page already lists as ended early (unknown) is not a candidate again', drift({ entries: [row(1, 'limited', ax({ longplay: 'unknown' }))] }, { entries: [row(1, 'limited', ax({ longplay: 'short' }))] }, L1).down.length === 0],
    ['an early end outside --long is not read at all', drift(base, { entries: [row(1, 'limited', ax({ longplay: 'short' }))] }).down.length === 0],
    ['an early end that fills its time again is an up, not a candidate', (() => {
      const r = drift({ entries: [row(1, 'limited', ax({ longplay: 'unknown' }))] }, { entries: [row(1, 'playable', ax())] }, L1);
      return r.down.length === 0 && k(r.up) === '1:status';
    })()],
    ['the pair re-runs the long run for an early end, and confirms it', (() => {
      const early = drift(base, { entries: [row(1, 'limited', ax({ longplay: 'short' }))] }, L1).down;
      return early.every((c) => needsLong(c, L1)) && suspectRows(confirm(early, early)) === 1 && suspectRows(confirm(early, [])) === 0;
    })()],
    ['suspects count rows, not axes', suspectRows(confirm(d.down, d.down)) === 1],
    ['a long-run row: silent is down', k(drift(base, { entries: [row(1, 'playable', ax({ sound: 'silent' }))] }, L1).down) === '1:sound'],
    ['a wall keeps the measured status', k(drift(base, { entries: [row(3, 'limited', ax({ longplay: 'n/a' }), { knownIssues_ko: ['그 서버가 지금은 없어'] })] }).down) === '3:status'],
    ['a wall line base already carried does not cap', (() => {
      const note = { knownIssues_ko: ['랭킹은 게임사 서버가 지금은 없어 쓸 수 없어요.'] };
      return drift({ entries: [row(3, 'playable', ax(), note)] }, { entries: [row(3, 'limited', ax({ longplay: 'n/a' }), note)] }).down.length === 0;
    })()],
    ['n/a is never a side', drift({ entries: [row(1, 'playable', ax({ speed: 'unknown' }))] }, { entries: [row(1, 'playable', ax({ speed: 'n/a' }))] }, L1).down.length === 0],
    ['a row missing from the round is unmeasured, not down', drift(base, { entries: [] }).unmeasured.length === 3 && drift(base, { entries: [] }).down.length === 0],
    ['changed: probe axes only', changed(base, cur).join() === '111111111111,222222222222'],
    ['the pair confirms the same axis only', confirm(d.down, [{ sha12: '111111111111', axis: 'input', after: 'no' }]).filter((c) => c.pair).length === 1],
    ...(() => {
      // Row 1's input went down, and its status with it. `thin`: read off a probe the host starved; `full`: off one it did not.
      const thin = drift(base, cur, new Set(), new Set(), (sha) => (sha.startsWith('1') ? '857/618' : null));
      const full = d;
      const both = settle(thin, thin.down);
      const longToo = drift(base, { entries: [row(1, 'limited', ax({ input: 'none', longplay: 'short' }))] }, L1, new Set(), () => '857/618');
      const tmp = mkdtempSync(join(tmpdir(), 'wie-regression-starved-'));
      const put = (sha, stem, r) => (mkdirSync(join(tmp, sha), { recursive: true }), writeFileSync(join(tmp, sha, `${stem}.json`), JSON.stringify(r)));
      put('a', 'A', { stop: 'deadline', ms: 30024, ticks: 857, paints: 4 });
      put('a', 'B', { stop: 'deadline', ms: 30000, ticks: 4949423, paints: 130 });
      put('b', 'A', { stop: 'deadline', ms: 30000, ticks: 3426188, paints: 105 });
      put('b', 'B', { stop: 'deadline', ms: 30000, ticks: 328, paints: 143 });
      put('d', 'A', { stop: 'deadline', ms: 30000, ticks: 2341907, paints: 23 });
      put('d', 'B', { stop: 'deadline', ms: 30000, ticks: 490, paints: 1 });
      put('e', 'A', { stop: 'deadline', ms: 30024, ticks: 857, paints: 4 });
      put('e', 'B', { stop: 'deadline', ms: 30000, ticks: 618, paints: 5 });
      const at = starvedIn(join(tmp, 'compat.json'));
      // The four shapes of the review of #779 (docs/report/0759), through the records `report` reads: one row's axis read
      // DOWN in the round and in its pair, each off its own A · B. `thin` got 857 ticks of its 30 s, `idle` 4M.
      const thinRun = { stop: 'deadline', ms: 30024, ticks: 857, paints: 4 };
      const idle = { stop: 'deadline', ms: 30000, ticks: 4000000, paints: 120 };
      const one = { entries: [base.entries[0]] };
      const S1 = base.entries[0].sha256;
      let n = 0;
      const read = (axes, a, b) => {
        const dir = `r${n++}`;
        put(join(dir, S1), 'A', a);
        put(join(dir, S1), 'B', b);
        return drift(one, { entries: [row(1, 'limited', ax({ ...axes, longplay: 'n/a' }))] }, new Set(), new Set(), starvedIn(join(tmp, dir, 'compat.json')));
      };
      const twice = (axes, a, b, a2, b2) => {
        const s = settle(read(axes, a, b), read(axes, a2, b2).down);
        return `suspects ${suspectRows(s.cands)} unmeasured ${s.unmeasured.length}`;
      };
      const noInput = { input: 'none' };
      const noRender = { render: 'none', input: 'n/a' };
      const md = markdown({ base: { enginePin: 'x', entries: [] }, cur: { entries: [] }, long: new Set(), res: { ...thin, ...both, paired: true }, started: 0, now: 1, date: 'd' });
      const out = [
        ['a down read off a starved probe carries the ticks — the probe axis and the status it took, not an up or a quiet row', k(thin.down.filter((c) => c.starved === '857/618')) === '1:input 1:status' && thin.up.every((c) => !c.starved) && full.down.every((c) => !c.starved)],
        ['… what only the long run lowered is not the probe\'s', k(longToo.down.filter((c) => c.starved)) === '1:input 1:status' && k(longToo.down.filter((c) => !c.starved)) === '1:longplay'],
        ['starved in the round and in the pair: no reading — unmeasured, not a candidate, not a suspect', both.cands.length === 0 && suspectRows(both.cands) === 0 && both.unmeasured.join() === '111111111111' && k(both.hungry) === '1:input 1:status'],
        ['… one clean reading of the two keeps it a suspect', suspectRows(settle(thin, full.down).cands) === 1 && suspectRows(settle(full, thin.down).cands) === 1 && settle(full, thin.down).unmeasured.length === 0],
        ['… and a starved down the pair does not show again is a candidate that did not reproduce', settle(thin, []).cands.length === 2 && suspectRows(settle(thin, []).cands) === 0 && settle(thin, []).hungry.length === 0],
        ['the probe records are read beside the compat: an input DOWN is a starved reading when the probe that got the keys (A) was starved, whatever B got — null when A was not, or no record is there', at('a', ['input']) === '857/4949423' && at('e', ['input']) === '857/618' && at('b', ['input']) === null && at('d', ['input']) === null && at('c', ['input']) === null],
        ['… a boot · render DOWN only when both were: either probe drawing is an `ok`', at('e', ['render']) === '857/618' && at('e', ['boot', 'render']) === '857/618' && at('a', ['render']) === null && at('d', ['render']) === null && at('d', ['boot']) === null],
        ['input dead twice off a key probe that ran, the no-key probe starved both times: a suspect — a starved B only ever reads toward `ok` (990ae27f67e6 · 0ed66634d3dc had that shape on 2026-12-27)', twice(noInput, idle, thinRun, idle, thinRun) === 'suspects 1 unmeasured 0'],
        ['… the round starved on both, the pair only on B: one clean reading of the two — a suspect', twice(noInput, thinRun, thinRun, idle, thinRun) === 'suspects 1 unmeasured 0'],
        ['… the key probe starved both times, B not: no reading — unmeasured', twice(noInput, thinRun, idle, thinRun, idle) === 'suspects 0 unmeasured 1'],
        ['… all four ran: a suspect', twice(noInput, idle, idle, idle, idle) === 'suspects 1 unmeasured 0'],
        ['render gone twice: unmeasured only when both probes starved both times — one that ran and drew nothing is a reading', twice(noRender, thinRun, thinRun, thinRun, thinRun) === 'suspects 0 unmeasured 1' && twice(noRender, thinRun, idle, thinRun, idle) === 'suspects 1 unmeasured 0' && twice(noRender, idle, thinRun, idle, thinRun) === 'suspects 1 unmeasured 0'],
        ['the round file lists the row as unmeasured, with the ticks of the four runs, once', md.includes('미측 1 ·') && md.includes('★퇴행 의심(짝 재현) **0행** · 내림 후보 0행(0건)') && md.includes('- 굶은 프로브가 읽은 내림(본 · 짝 두 번 다 — 판정 없음 · 후보에서 뺐다 · 30초에 돈 tick A/B): `111111111111` input ok → no (본 857/618 · 짝 857/618)\n') && ledgerWords({ ...thin, ...both }, null, null) === 'unmeasured=1 starved=111111111111'],
        ['the ledger line names the starved rows, a row once — past three, the first three and how many more', ledgerWords({ unmeasured: Array(6), hungry: ['a', 'a', 'b', 'c', 'd', 'e'].map((sha12) => ({ sha12 })) }, { measured: 2, rows: Array(20) }, null) === 'unmeasured=6 starved=a,b,c+2 progress=2/20' && ledgerWords({ unmeasured: Array(3), hungry: ['a', 'b', 'c'].map((sha12) => ({ sha12 })) }, null, null) === 'unmeasured=3 starved=a,b,c' && ledgerWords({ unmeasured: ['x'], hungry: [] }, null, null) === 'unmeasured=1'],
        ['… and marks a starved reading that stayed a candidate', markdown({ base: { enginePin: 'x', entries: [] }, cur: { entries: [] }, long: new Set(), res: { ...thin, ...settle(thin, full.down), paired: true }, started: 0, now: 1, date: 'd' }).includes('| `111111111111` | input | ok | no (굶은 프로브) | no | 내려가지 않음 | **재현** — 이번 판에서만 |')],
      ];
      rmSync(tmp, { recursive: true, force: true });
      return out;
    })(),
    ...(() => {
      // «The pair». Row 1's input went DOWN in the round, and its status with it (`d`). On the emulated clock a binary
      // reads it DOWN `again`, or `fine`; S1 is the row. `said`: the previous round raised both — what a round that
      // read it DOWN by this binary only leaves for the next (verdictLines → raisedBy).
      const [again, fine, S1] = [d.down, [], '111111111111'];
      const said = raisedBy(verdictLines(settle(d, again, { prevDown: fine }).cands));
      const v = (pairDown, o) => {
        const s = settle(d, pairDown, o);
        return `${[...new Set(s.cands.map((c) => c.verdict))].join()} · suspects ${suspectRows(s.cands)} · unmeasured ${s.unmeasured.length}`;
      };
      const page = (pairDown, o, extra = {}) => {
        const res = { ...d, ...settle(d, pairDown, o), paired: true, ...extra };
        return [markdown({ base: { enginePin: 'x', entries: [] }, cur: { entries: [] }, long: new Set(), res, started: 0, now: 1, date: 'd' }), ledgerWords(res, null, null)];
      };
      const BLIND = '새 시계는 실제 시간에서만 나는 고장(느려짐)을 보지 못한다 — 닫은 행은 호스트 부하일 수도, 그런 고장일 수도 있다.\n';
      const line = (now, unraised, load, since, cut) => `- 짝 재측(새 시계 · 앞 회차의 판 \`aaaaaaaa\` 과 같은 순간에 나란히): 이번 판에서만 내려간 행 ${now} · 두 판 다 내려갔는데 앞 회차가 올린 적 없어 의심으로 올린 행 ${unraised} · 이번 판이 새 시계에서는 내려가지 않아 부하 탓으로 보고 닫은 행 ${load} · 앞 회차부터 그랬던 행(두 판 다 내려감 · 앞 회차가 올렸다) ${since} · 못 잰 행 ${cut}. ${BLIND}`;
      const [loadMd, loadWords] = page(fine, { prevDown: fine }, { prevPin: 'aaaaaaaabbbb' });
      const [sinceMd, sinceWords] = page(again, { prevDown: again, raised: said }, { prevPin: 'aaaaaaaabbbb' });
      const [newMd, newWords] = page(again, { prevDown: again }, { prevPin: 'aaaaaaaabbbb' });
      const [cutMd, cutWords] = page(again, { prevDown: fine, prevUnread: [S1] }, { prevPin: 'aaaaaaaabbbb' });
      const [aloneMd, aloneWords] = page(again, {}, { alone: '앞 회차의 바이너리가 없다' });
      const rowsOf = (...vs) => ({ unmeasured: [], paired: true, cands: vs.map((verdict, i) => ({ sha12: 'abcdefgh'[i], axis: 'input', verdict })) });
      return [
        ['pair: DOWN again by this round\'s binary and not by the previous one — a suspect', v(again, { prevDown: fine }) === 'suspect · suspects 1 · unmeasured 0'],
        ['pair: not DOWN by this binary on the emulated clock — closed as the host\'s, whatever the previous binary read', v(fine, { prevDown: fine }) === 'load · suspects 0 · unmeasured 0' && v(fine, { prevDown: again, raised: said }) === 'load · suspects 0 · unmeasured 0'],
        ['pair: DOWN by both binaries and raised by the previous round — so, and said, a round ago: named apart, not a suspect', v(again, { prevDown: again, raised: said }) === 'since-prev · suspects 0 · unmeasured 0'],
        ['pair: DOWN by both and never raised by the previous round — a suspect: that binary carries what its own round did not judge (review of #781, F2)', v(again, { prevDown: again }) === 'suspect · suspects 1 · unmeasured 0' && settle(d, again, { prevDown: again }).cands.every((c) => c.unraised) && settle(d, again, { prevDown: fine }).cands.every((c) => !c.unraised)],
        ['… raised is said of the row: an axis the previous round did not raise itself is «since-prev» with the rest — and one DOWN by this binary only is a suspect on a raised row too', (() => {
          const onStatus = raisedBy(`${S1} input load\n${S1} status suspect\n`);
          const both = settle(d, again, { prevDown: again, raised: onStatus }).cands;
          const newAxis = settle(d, again, { prevDown: again.filter((c) => c.axis === 'status'), raised: onStatus }).cands;
          return [...onStatus].join() === S1 && both.every((c) => c.verdict === 'since-prev' && !c.unraised) && newAxis.map((c) => `${c.axis}:${c.verdict}`).join() === 'input:suspect,status:since-prev' && suspectRows(newAxis) === 1;
        })()],
        ['what a round leaves for the next: only the rows it raised — a suspect and a since-prev are, a row closed as the host\'s or left unread is not', [...said].join() === S1 && [...raisedBy(verdictLines(settle(d, again, { prevDown: again, raised: said }).cands))].join() === S1 && [settle(d, fine, { prevDown: fine }), settle(d, again, { prevDown: fine, unread: [S1] }), settle(d, again, { prevDown: again, prevUnread: [S1] })].every((s) => raisedBy(verdictLines(s.cands)).size === 0) && raisedBy('').size === 0],
        ['… so a fault that came in the week the pair was cut is a suspect the week after, though both binaries now read it DOWN', (() => {
          const week1 = settle(d, again, { prevDown: fine, unread: [S1] });
          const week2 = settle(d, again, { prevDown: again, raised: raisedBy(verdictLines(week1.cands)) });
          const week3 = settle(d, again, { prevDown: again, raised: raisedBy(verdictLines(week2.cands)) });
          return suspectRows(week1.cands) === 0 && pairRows(week1.cands).unpaired.join() === S1 && suspectRows(week2.cands) === 1 && pairRows(week3.cands)['since-prev'].join() === S1;
        })()],
        ['pair: no previous binary — this one alone against the shipped page: DOWN again is a suspect, not DOWN is closed as the host\'s', v(again, {}) === 'suspect · suspects 1 · unmeasured 0' && v(fine, {}) === 'load · suspects 0 · unmeasured 0' && v(again, { prevUnread: [S1] }) === 'suspect · suspects 1 · unmeasured 0' && settle(d, again, {}).cands.every((c) => !c.unraised)],
        ['pair: a row either binary did not get to read is unmeasured — never a suspect, whatever the other one read', v(again, { prevDown: fine, unread: [S1] }) === 'unpaired · suspects 0 · unmeasured 1' && v(again, { prevDown: fine, prevUnread: [S1] }) === 'unpaired · suspects 0 · unmeasured 1' && v(again, { unread: [S1] }) === 'unpaired · suspects 0 · unmeasured 1'],
        ['pair: a row counts once, by its heaviest axis — an axis only this binary lowered makes it a suspect', (() => {
          const by = pairRows(confirm(d.down, again, { prevDown: again.filter((c) => c.axis === 'status'), raised: said }));
          return by.suspect.join() === S1 && by['since-prev'].length === 0 && by.load.length === 0;
        })()],
        ['the round file closes a candidate the emulated clock did not show — with the count, and without saying the host did it: that clock does not see a fault only real time shows', loadMd.includes('★퇴행 의심(짝 재현) **0행** · 내림 후보 1행(2건)') && loadMd.includes(line(0, 0, 1, 0, 0)) && loadMd.includes('| `111111111111` | input | ok | no | 내려가지 않음 | 내려가지 않음 | 부하 탓으로 닫음 |') && !/부하 탓[ (|]/.test(loadMd) && loadWords === 'unmeasured=0 load=1'],
        ['… names a row both binaries lowered and the previous round raised apart — in the ledger line too', sinceMd.includes('**0행**') && sinceMd.includes(line(0, 0, 0, 1, 0)) && sinceMd.includes('- 앞 회차부터 그랬던 행(이번 회차의 의심이 아니다 · 앞 회차가 올렸다 · compat 가 그 전의 값이다): `111111111111`\n') && sinceMd.includes('| `111111111111` | input | ok | no | no | no | 앞 회차부터 |') && sinceWords === 'unmeasured=0 since-prev=111111111111'],
        ['… past three such rows the ledger line names three and counts the rest', ledgerWords(rowsOf('since-prev', 'since-prev', 'since-prev', 'since-prev', 'load'), null, null) === 'unmeasured=0 load=1 since-prev=a,b,c+1'],
        ['… raises a row both binaries lowered that the previous round never raised, and says why', newMd.includes('**1행**') && newMd.includes(line(0, 1, 0, 0, 0)) && newMd.includes('- ★두 판 다 내려갔지만 앞 회차가 의심으로도 «앞 회차부터»로도 올린 적 없는 행(앞 회차의 짝이 못 쟀거나 그 회차가 재지 않은 내림이다 · 장주행 축이면 compat 의 값과 시계가 달라서일 수도 있다 — 의심으로 올렸다): `111111111111`\n') && newMd.includes('| `111111111111` | input | ok | no | no | no | **재현** — 두 판 다 내려갔고 앞 회차가 올린 적 없다 |') && newWords === 'unmeasured=0'],
        ['… names a candidate the pair did not get to read among the unmeasured — in the round file and in the ledger line', cutMd.includes('**0행**') && cutMd.includes('미측 1 ·') && cutMd.includes('- ★짝이 상한(회차 상한 · 실행당 강제 종료)에 걸려 못 잰 후보 행(의심으로 올리지 않았다 · 다음 회차의 장주행 대상이고, 거기서 다시 내려가면 의심이다): `111111111111`\n') && cutMd.includes('| `111111111111` | input | ok | no | no | 미측 | 못 잼 |') && cutWords.startsWith('unmeasured=1 unpaired=111111111111')],
        ['a pair that judged no candidate did not finish the round: `pair=cut` and the round file says so — one row judged, and it is a round', cutMd.includes('- ★**못 끝낸 회차다** — 짝이 후보를 하나도 판정하지 못했다.') && cutWords === 'unmeasured=1 unpaired=111111111111 pair=cut' && ledgerWords(rowsOf('unpaired', 'unpaired'), null, null) === 'unmeasured=0 unpaired=a,b pair=cut' && ledgerWords(rowsOf('unpaired', 'load'), null, null) === 'unmeasured=0 unpaired=a load=1' && !loadMd.includes('못 끝낸 회차') && !pairCut([])],
        ...(() => {
          // The pair's long run cut, its probes read (review of #781, second round, F1): `probed` — the row is in that
          // binary's compat with input `ok` and the long run it was owed is not there (drift's `noLong`).
          const probed = { prevUnread: [S1], prevNoLong: [S1] };
          const axes = (s) => s.cands.map((c) => `${c.axis}:${c.verdict}`).join();
          const one = { entries: [base.entries[0]] };
          const L = (axes) => drift(one, { entries: [row(1, 'limited', ax({ ...axes, longplay: 'n/a' }))] }, L1);
          const [dead, alive] = [L({ input: 'none' }), L({})];
          const week1 = settle(dead, dead.down, { unread: dead.unmeasured, noLong: dead.noLong, prevDown: alive.down, prevUnread: alive.unmeasured, prevNoLong: alive.noLong });
          const week2 = settle(d, again, { prevDown: again, raised: raisedBy(verdictLines(week1.cands)) });
          const [halfMd, halfWords] = page(again, { prevDown: fine, ...probed }, { prevPin: 'aaaaaaaabbbb' });
          const [shookMd, shookWords] = page(fine, { prevDown: fine, unread: [S1], noLong: [S1], ...probed }, { prevPin: 'aaaaaaaabbbb' });
          return [
            ['drift names apart the rows whose probes were read and whose long run was not made — a row missing from the round, or one that takes no input, is not one', alive.noLong.join() === S1 && alive.unmeasured.join() === S1 && dead.noLong.length === 0 && dead.unmeasured.length === 0 && drift(one, { entries: [] }, L1).noLong.length === 0 && drift(one, { entries: [] }, L1).unmeasured.join() === S1],
            ['pair: the long run cut and both probes read — a probe axis is judged: input dead by this binary only is a suspect that week, and only the status the long run would show is unread', axes(week1) === 'input:suspect,status:unpaired' && suspectRows(week1.cands) === 1 && week1.unmeasured.length === 0 && !pairCut(week1.cands) && v(again, { prevDown: fine, ...probed }) === 'suspect,unpaired · suspects 1 · unmeasured 0'],
            ['… the round file reads the same: this binary `no`, the previous one not DOWN, «이번 판에서만» — and the status row says which binary did not read it', halfMd.includes('**1행**') && halfMd.includes('| `111111111111` | input | ok | no | no | 내려가지 않음 | **재현** — 이번 판에서만 |') && halfMd.includes('| `111111111111` | status | playable | limited | limited | 미측 | 못 잼 |') && halfMd.includes('- 의심으로 올린 행 가운데 짝 장주행이 상한에 걸려 장주행 축(longplay · sound · status)은 못 잰 행(프로브 축은 두 판이 다 읽어 판정했다 · 다음 회차의 장주행 대상이다): `111111111111`\n') && !halfMd.includes('못 끝낸 회차') && halfWords === 'unmeasured=0'],
            ['… a row not read at all by either binary stays unread on every axis — the table says which binary: the other one\'s reading stands — and alone the probe axis is judged against the shipped page', axes(settle(d, again, { prevDown: fine, prevUnread: [S1] })) === 'input:unpaired,status:unpaired' && axes(settle(d, again, { prevDown: fine, unread: [S1] })) === 'input:unpaired,status:unpaired' && page([], { prevDown: fine, unread: [S1] })[0].includes('| `111111111111` | input | ok | no | 미측 | 내려가지 않음 | 못 잼 |') && axes(settle(d, again, { unread: [S1], noLong: [S1] })) === 'input:suspect,status:unpaired'],
            ['… the row is next round\'s long run, and there the rest of it is «since-prev»: the row was raised, not a second suspect for the same fault (F1 ⒝)', leftByPair(dead.down, verdictLines(week1.cands)).unpaired.join() === S1 && axes(week2) === 'input:since-prev,status:since-prev' && suspectRows(week2.cands) === 0],
            ['pair: probes closed as the host\'s and the long run cut by both — the row was not judged: «못 잰 행», and alone in its round `pair=cut`', shookMd.includes('| `111111111111` | input | ok | no | 내려가지 않음 | 내려가지 않음 | 부하 탓으로 닫음 |') && shookMd.includes('| `111111111111` | status | playable | limited | 미측 | 미측 | 못 잼 |') && shookMd.includes('못 끝낸 회차') && shookWords === 'unmeasured=1 unpaired=111111111111 pair=cut'],
            ['… beside a suspect row it is a round, and named', (() => {
              const two = [{ sha12: 'a', axis: 'input', verdict: 'suspect' }, { sha12: 'a', axis: 'status', verdict: 'unpaired' }, { sha12: 'b', axis: 'input', verdict: 'load' }, { sha12: 'b', axis: 'status', verdict: 'unpaired' }];
              return !pairCut(two) && ledgerWords({ unmeasured: ['b'], paired: true, cands: two }, null, null) === 'unmeasured=1 unpaired=b' && pairCut(two.slice(2));
            })()],
          ];
        })(),
        ...(() => {
          // What the previous round's pair left, read back (leftByPair): `c2` — that round's two candidates, worked out again.
          const c2 = d.down;
          const whole = verdictLines(settle(d, again, { prevDown: fine, unread: [S1] }).cands);
          const why = (text) => leftByPair(c2, text, '2026-12-27').why ?? '';
          const tmp = mkdtempSync(join(tmpdir(), 'wie-regression-left-'));
          writeFileSync(join(tmp, 'base.json'), JSON.stringify(base));
          writeFileSync(join(tmp, 'new.json'), JSON.stringify(cur));
          writeFileSync(join(tmp, 'long'), '');
          writeFileSync(join(tmp, 'pair.verdicts'), whole);
          const noted = (verdicts) => {
            rmSync(join(tmp, 'why'), { force: true });
            const r = spawnSync(process.execPath, [fileURLToPath(import.meta.url), 'noted', '--base', join(tmp, 'base.json'), '--new', join(tmp, 'new.json'), '--long', join(tmp, 'long'), '--clock-switched', join(tmp, 'none'), ...(verdicts ? ['--verdicts', join(tmp, verdicts), '--recheck-failed', join(tmp, 'why')] : [])], { encoding: 'utf8' });
            return `${r.status} ${r.stdout.trim()} ${readOr(join(tmp, 'why'), (f) => readFileSync(f, 'utf8'), '').replace(/^.*pair\.verdicts\)이 (\S+) —.*\n$/, '$1')}`;
          };
          const out = [
            ['the previous round\'s verdicts: its unread rows are this round\'s long run, a row once — and a file that reads says nothing', leftByPair(c2, whole).unpaired.join() === S1 && why(whole) === '' && leftByPair(c2, verdictLines(settle(d, again, { prevDown: fine }).cands)).unpaired.length === 0],
            ['… that round had candidates and the file is gone, empty, cut in a line or short of one: the reason, with the round and the count — a round from before the file says so too (review of #781, second round, F2)', /^앞 회차\(2026-12-27\)에는 내림 후보가 1행\(2건\) 있었는데 그 회차의 짝 판정\(pair\.verdicts\)이 없다 — /.test(why(null)) && why('').includes(')이 비었다 — ') && why(whole.slice(0, -3)).includes(')이 2번째 줄이 깨졌다 — ') && why(whole.replace('unpaired', 'cut')).includes(')이 1번째 줄이 깨졌다 — ') && why(whole.split('\n')[0] + '\n').includes(')이 후보 1건의 줄이 없다 — ')],
            ['… what still reads is handed on', leftByPair(c2, whole.slice(0, -3)).unpaired.join() === S1],
            ['… a round with no candidate owes no file, and a candidate both readings starved has its line — not a raised row', leftByPair([], null).why === null && leftByPair([], '').why === null && (() => {
              const lines = verdictLines([], c2);
              return lines === `${S1} input starved\n${S1} status starved\n` && leftByPair(c2, lines).why === null && raisedBy(lines).size === 0 && leftByPair(c2, lines).unpaired.length === 0;
            })()],
            ['`noted --verdicts`: prints the rows that pair left unread, and writes the reason beside — rc 0 either way; without the flag (an older driver) it asks nothing', noted('pair.verdicts') === `0 ${S1} ` && noted('no-such-file') === '0  없다' && noted(null) === '0  '],
          ];
          rmSync(tmp, { recursive: true, force: true });
          return out;
        })(),
        ['… and says so when there was no previous binary to read beside', aloneMd.includes('**1행**') && aloneMd.includes(`- 짝 재측(새 시계 · 이번 판만 — **앞 판과 견주지 못했다**: 앞 회차의 바이너리가 없다 · compat 의 값과 견줬다): 다시 내려간 행 1 · 새 시계에서는 내려가지 않아 부하 탓으로 보고 닫은 행 0 · 못 잰 행 0. ${BLIND}`) && aloneMd.includes('| `111111111111` | input | ok | no | no | — | **재현** — 앞 판과 견주지 못했다 |') && aloneWords === 'unmeasured=0 pair=alone'],
      ];
    })(),
    ...(() => {
      const lock = { knownIssues_ko: ['구매한 휴대폰에서만 켜지도록 잠긴 파일이라 여기서는 실행할 수 없어요.'] };
      const lb = { entries: [row(4, 'not-yet', ax(), lock), row(5, 'limited', ax({ longplay: 'unknown' }), { knownIssues_ko: ['그 서버가 지금은 없어'] })] };
      const lockDown = drift(lb, { entries: [row(4, 'not-yet', ax({ input: 'none', render: 'none' }), lock), row(5, 'limited', ax({ render: 'none' }), lock)] });
      const lockStatus = drift(lb, { entries: [row(4, 'limited', ax(), lock)] }, new Set(['444444444444']));
      const twoLines = drift({ entries: [row(4, 'not-yet', ax(), { knownIssues_ko: [...lock.knownIssues_ko, '소리가 안 나요.'] })] }, { entries: [row(4, 'not-yet', ax({ input: 'none' }))] });
      return [
        ['a policy row: axes going down are a note, not a candidate', lockDown.down.length === 0 && k(lockDown.policy) === '4:input 4:render 5:render'],
        ['a policy row: status moving still counts', drift(lb, { entries: [row(5, 'not-yet', ax({ render: 'none' }), lock)] }).down.some((x) => x.axis === 'status')],
        ['a policy row moving up is a plain note', k(lockStatus.up) === '4:status' && lockStatus.policy.length === 0],
        ['an ordinary row: an axis going down is a candidate', k(drift({ entries: [row(6, 'limited', ax({ longplay: 'unknown' }))] }, { entries: [row(6, 'limited', ax({ render: 'none', longplay: 'n/a' }))] }).down) === '6:render'],
        ['a wall line beside another issue is not a policy row', k(twoLines.down) === '4:input'],
        ['a playable row with a wall note is not a policy row', k(drift({ entries: [row(4, 'playable', ax(), lock)] }, { entries: [row(4, 'playable', ax({ render: 'none' }), lock)] }).down) === '4:render'],
        ['elapsed counts from the round start, not the last invocation', markdown({ base: { enginePin: 'x', entries: [] }, cur: { entries: [] }, long: new Set(), res: { ...lockDown, cands: [] }, started: 1000, now: 10799, date: 'd' }).includes('걸린 시간: 9799s (2.72h)')],
      ];
    })(),
    ...(() => {
      const shortRun = { entries: [row(1, 'limited', ax({ longplay: 'short', sound: 'silent' }))] };
      const first = drift(base, shortRun, L1, L1);
      const withProbe = drift(base, { entries: [row(1, 'limited', ax({ input: 'none', longplay: 'short' }))] }, L1, L1);
      const md = markdown({ base: { enginePin: 'x', entries: [] }, cur: { entries: [] }, long: L1, emulated: L1, res: { ...first, cands: [] }, started: 0, now: 1, date: 'd' });
      return [
        ['a row whose long run is on the emulated clock for the first time: what that run lowers is a note', first.down.length === 0 && k(first.clock) === '1:longplay 1:sound 1:status'],
        ['… and the same row a round later is a candidate again', k(drift(base, shortRun, L1).down) === '1:longplay 1:sound 1:status'],
        ['… a probe axis going down that round still counts, and the status with it', k(withProbe.down) === '1:input 1:status' && k(withProbe.clock) === '1:longplay'],
        ['… a switched row outside --long is read as any other', k(drift(base, cur, new Set(), L1).down) === '1:input 1:status'],
        ['… a switched row whose long run never happened is read as any other: a new wall is a candidate', (() => {
          const r = drift(base, { entries: [row(1, 'limited', ax({ longplay: 'n/a' }), { knownIssues_ko: ['그 서버가 지금은 없어'] })] }, L1, L1);
          return k(r.down) === '1:status' && r.clock.length === 0;
        })()],
        ['… it has had its first round only when that run happened', first.clockRan.join() === '111111111111' && drift(base, { entries: [row(1, 'limited', ax({ input: 'none', longplay: 'n/a' }))] }, L1, L1).clockRan.length === 0 && drift(base, shortRun, L1).clockRan.length === 0],
        ['a --long row whose input is ok and whose long run was not made is unmeasured, not a quiet row', (() => {
          const one = { entries: [base.entries[0]] };
          const r = drift(one, { entries: [row(1, 'limited', ax({ longplay: 'n/a' }))] }, L1);
          return r.unmeasured.join() === '111111111111' && r.down.length === 0 && drift(one, { entries: [row(1, 'limited', ax({ longplay: 'n/a' }))] }).unmeasured.length === 0;
        })()],
        ['… and the round file names the note and counts the emulated rows', md.includes('시계 전환 차이 (참고') && md.includes('새 시계(`--emulated-clock`) 1행') && md.includes('시계 전환 차이(참고) 3')],
        ['a --long line says which clock in its fourth word', onEmulated('a 600 - emulated'.split(' ')) && !onEmulated('a 600 /r/a.keys'.split(' ')) && !onEmulated(['a'])],
      ];
    })(),
    ['a status-only downgrade needs the long run in the pair only for a long row', needsLong({ sha12: '111111111111', axis: 'status' }, L1) && !needsLong({ sha12: '111111111111', axis: 'input' }, L1)],
    ['… and a status that fell with a probe axis needs it too: the round made no long run on that row, and the pair\'s probes alone would close it as the host\'s with its play unread (12-27: all eight candidates)', d.down.filter((c) => needsLong(c, L1, d.down)).map((c) => c.axis).join() === 'status' && !needsLong({ sha12: '222222222222', axis: 'status' }, L1)],
    ['… with it, a play fault under a probe the host shook is a suspect: the pair\'s long run ends early by this binary only', (() => {
      const shook = settle(d, drift(base, { entries: [row(1, 'limited', ax({ longplay: 'short' }))] }, L1).down, { prevDown: drift(base, { entries: [row(1, 'playable', ax())] }, L1).down });
      return shook.cands.map((c) => `${c.axis}:${c.verdict}`).join() === 'input:load,status:suspect' && suspectRows(shook.cands) === 1;
    })()],
    ['… the week after, its long run ends early by both binaries: «since-prev» — the row was raised on `status`, `longplay` is not a second suspect (F3) — and the third week it is no candidate', (() => {
      const shook = settle(d, drift(base, { entries: [row(1, 'limited', ax({ longplay: 'short' }))] }, L1).down, { prevDown: drift(base, { entries: [row(1, 'playable', ax())] }, L1).down });
      const early = drift(base, { entries: [row(1, 'limited', ax({ longplay: 'short' }))] }, L1);
      const week2 = settle(early, early.down, { prevDown: early.down, raised: raisedBy(verdictLines(shook.cands)) });
      const unsaid = settle(early, early.down, { prevDown: early.down });
      return week2.cands.map((c) => `${c.axis}:${c.verdict}`).join() === 'longplay:since-prev,status:since-prev' && suspectRows(week2.cands) === 0 && suspectRows(unsaid.cands) === 1 && drift(base, { entries: [row(1, 'limited', ax({ longplay: 'n/a' }))] }).down.length === 0;
    })()],
    // A guard that takes no input never gets a long run: owed nothing, so not «unmeasured» — or every week would list it.
    ['a --long row whose input is not ok is owed no long run: not unmeasured', drift({ entries: [base.entries[0]] }, { entries: [row(1, 'limited', ax({ input: 'none', longplay: 'n/a' }))] }, L1).unmeasured.length === 0],
    ...(() => {
      // What a round leaves for the next one's --long: 1 has a clock note, 2 is a --long row whose run was killed, 3 is a
      // --long row missing from the round, 4 is missing too but was never in --long.
      const b = { entries: [row(1, 'playable', ax()), row(2, 'playable', ax()), row(3, 'playable', ax()), row(4, 'playable', ax())] };
      const c = { entries: [row(1, 'limited', ax({ longplay: 'short' })), row(2, 'limited', ax({ longplay: 'n/a' }))] };
      const [s1, s2, s3] = [1, 2, 3].map((n) => String(n).repeat(12));
      const long = new Set([s1, s2, s3]);
      const d = drift(b, c, long, L1);
      const r = reask(d, long);
      const second = reask(d, long, new Map(r.again));
      const last = reask(d, long, new Map([[s2, REASK_CAP]]));
      const md = markdown({ base: { enginePin: 'x', entries: [] }, cur: { entries: [] }, long, res: { ...d, cands: [] }, started: 0, now: 1, date: 'd', recheckFailed: '읽지 못했다', asked: { again: second.again, capped: last.capped } });
      return [
        ['the next round asks for a clock note, a killed long run and a --long row that went missing — not for a row outside --long', r.again.map(([s]) => s).sort().join() === [s1, s2, s3].join() && r.capped.length === 0],
        ['… counting the rounds in a row', r.again.every(([, n]) => n === 1) && second.again.every(([, n]) => n === 2)],
        ['… and not past the cap: that row is named instead of asked', last.capped.join() === s2 && !last.again.some(([s]) => s === s2) && last.again.length === 2],
        ['… a guard is in every round anyway and is not counted', reask(d, long, new Map(), new Set([s2])).again.every(([s]) => s !== s2)],
        ['the round file says the recheck was not made, what was asked again, and what hit the cap', md.includes('재확인 **못 함**') && md.includes(`\`${s2}\` 2`) && md.includes('되묻기 상한(3회차)') && ledgerWords({ unmeasured: [s2, s3] }, null, 'x') === 'unmeasured=2 recheck=failed' && ledgerWords({ unmeasured: [] }, null, null) === 'unmeasured=0'],
      ];
    })(),
    ...(() => {
      // The intake queue: <root>/<sha256>/game.bin, no game bytes — any bytes whose sha256 a row names, and a stand-in
      // engine. It keys A as a package and C as a jar on its own; D is a zip that only wraps one jar — keyed `jar:`
      // under the name `.zip`, and another key as a jar on its own; E's row carries a key the engine gives under no name.
      const tmp = mkdtempSync(join(tmpdir(), 'wie-regression-diff-'));
      const put = (dir, bytes) => (mkdirSync(join(tmp, 'root', dir), { recursive: true }), writeFileSync(join(tmp, 'root', dir, 'game.bin'), bytes));
      const [a, b2, c, d, e] = ['A', 'B', 'C', 'D', 'E'].map((t) => sha256(Buffer.from(`not a game ${t}`)));
      for (const [dir, t] of [[a, 'A'], [c, 'C'], [d, 'D'], [e, 'E']]) put(dir, `not a game ${t}`);
      put(b2, 'other bytes under that name');
      const engine = { [`${a.slice(0, 12)}.zip`]: 'zip:a', [`${a.slice(0, 12)}.jar`]: 'jar:a-as-jar', [`${c.slice(0, 12)}.jar`]: 'jar:c', [`${d.slice(0, 12)}.zip`]: 'jar:d', [`${d.slice(0, 12)}.jar`]: 'jar:d-as-jar', [`${e.slice(0, 12)}.zip`]: 'jar:e-now', [`${e.slice(0, 12)}.jar`]: 'jar:e-as-jar' };
      const asked = [];
      const keysOf = (paths) => (asked.push(paths.length), paths.map((p) => engine[p.split('/').pop()] ?? null));
      const listed = [{ sha256: a, contentKey: 'zip:a' }, { sha256: b2, contentKey: 'zip:b' }, { sha256: c, contentKey: 'jar:c' }, { sha256: d, contentKey: 'jar:d' }, { sha256: e, contentKey: 'jar:e' }, { sha256: '9'.repeat(64) }];
      const at = (sha, ext, corpus = 'corpus') => join(tmp, corpus, `${sha.slice(0, 12)}.${ext}`);
      const links = intakeLinks(listed, join(tmp, 'root'), join(tmp, 'corpus'), keysOf);
      const pop = population([join(tmp, 'corpus')]);
      const none = intakeLinks(listed, join(tmp, 'no-such-root'), join(tmp, 'corpus2'), keysOf);
      const askedOnce = asked.join() === '8'; // both names of the four held files, in one call — and none for a queue that is not there
      symlinkSync(join(tmp, 'root', a, 'game.bin'), join(tmp, 'linked.bin'));
      mkdirSync(join(tmp, 'root2', a), { recursive: true });
      symlinkSync(join(tmp, 'linked.bin'), join(tmp, 'root2', a, 'game.bin'));
      const out = [
        ['a listed title in the intake queue is found by its sha256 and read where it lies', links.get(a) === at(a, 'zip') && links.get(c) === at(c, 'jar') && pop.titles.find((t) => t.sha === a).path === at(a, 'zip') && lstatSync(at(c, 'jar')).isSymbolicLink() && !existsSync(at(a, 'jar')) && !existsSync(at(c, 'zip'))],
        ['… under the name the engine gives its row’s key for, not the one the key’s prefix names: a zip that wraps one jar stays a zip', links.get(d) === at(d, 'zip') && !existsSync(at(d, 'jar'))],
        ['… a row whose key neither name gives is not linked: the census does not run it, so it is unmeasured — never a row that stopped booting', links.get(e) === null && !existsSync(at(e, 'zip')) && !existsSync(at(e, 'jar')) && pop.titles.map((t) => t.sha).sort().join() === [a, c, d].sort().join()],
        ['… bytes that are not the sha256 their directory names are left out', !links.has(b2) && !existsSync(at(b2, 'zip')) && !existsSync(at(b2, 'jar'))],
        ['… a second call links nothing twice', [...intakeLinks(listed, join(tmp, 'root'), join(tmp, 'corpus'), keysOf).values()].filter(Boolean).length === 3 && population([join(tmp, 'corpus')]).titles.length === 3],
        ['no intake directory: nothing is linked, nothing is made and the engine is not asked', none.size === 0 && !existsSync(join(tmp, 'corpus2')) && askedOnce],
        ['a game.bin that is a link is not the file', intakeLinks(listed, join(tmp, 'root2'), join(tmp, 'corpus3'), keysOf).size === 0],
        ['an engine that does not answer leaves no link under either name', (() => {
          try {
            intakeLinks(listed, join(tmp, 'root'), join(tmp, 'corpus4'), () => {
              throw new Error('no engine');
            });
          } catch (err) {
            return err.message === 'no engine' && population([join(tmp, 'corpus4')]).titles.length === 0;
          }
        })()],
      ];
      rmSync(tmp, { recursive: true, force: true });
      return out;
    })(),
    ...(() => {
      // Play progress. 60 timed frames over 600 s: new screens until `lastNew`, then either one picture or two taking turns.
      const block = (k, i) => Math.floor(k / 8) === i % 32;
      const screen = (i) => Array.from({ length: 256 }, (_, k) => (block(k, i) || (i >= 32 && block(k, i + 16)) ? 255 : 0));
      const run = (lastNew, { frozen = false, ...extra } = {}) => ({
        result: 'UNMEASURED', secs: 600, ...extra,
        shot_names: Array.from({ length: 60 }, (_, i) => `x__t${(i + 1) * 10}.0.png`),
        fp: Array.from({ length: 60 }, (_, i) => ((i + 1) * 10 <= lastNew ? screen(i) : screen(0))),
        shots: Array.from({ length: 60 }, (_, i) => ((i + 1) * 10 <= lastNew ? `new${i}` : frozen ? 'still' : `turn${i % 2}`)),
      });
      const [ok, alive, frozen, dead, killed] = [run(600), run(100), run(100, { frozen: true }), run(600, { result: 'FAIL', reason: 'panic' }), { result: 'FAIL', reason: 'died on SIGKILL (census kill at 7500s)', secs: 600, fp: [] }];
      const held = { verdict: 'ok', pin: 'aaaaaaaa', script: 's' };
      const kind = (...a) => progressRow(...a).kind;
      // A round on disk: three rows, their scripts, last week's record.
      const tmp = mkdtempSync(join(tmpdir(), 'wie-regression-progress-'));
      const [A, B, C, D] = ['a', 'b', 'c', 'd'].map((x) => x.repeat(64));
      const cur = { entries: [A, B, C, D].map((sha256, i) => ({ sha256, platform: ['KTF', 'LGT', 'SKT', 'KTF'][i], status: 'playable', axes: ax(i === 3 ? { boot: 'fail', render: 'none' } : {}) })) };
      for (const d of ['keys', 'recipes', 'long', 'round']) mkdirSync(join(tmp, d));
      writeFileSync(join(tmp, 'keys/x-a.keys'), 'OK:1');
      writeFileSync(join(tmp, 'recipes', `${A.slice(0, 12)}.keys`), 'OK:2');
      writeFileSync(join(tmp, 'recipes', `${B.slice(0, 12)}.keys`), 'OK:3');
      writeFileSync(join(tmp, 'long', `${C.slice(0, 12)}.keys`), 'OK:4');
      writeFileSync(join(tmp, 'recipes', `${D.slice(0, 12)}.keys`), 'OK:5');
      const pickArgs = { base: cur, cur, clock: `# c\n${A.slice(0, 12)}\temulated\tx-a.keys: a screen\n`, keysDir: join(tmp, 'keys'), recipeDirs: [join(tmp, 'recipes'), join(tmp, 'long')] };
      const rec = (o) => new Map(Object.entries(o).map(([s, measured]) => [s.repeat(12), { measured, verdict: 'ok', pin: 'p', script: 's' }]));
      const all = progressPick({ ...pickArgs, record: rec({ a: '2026-01-11', b: '2026-01-04' }), count: 9 });
      const two = progressPick({ ...pickArgs, record: rec({ a: '2026-01-11', b: '2026-01-04' }), count: 2, changed: ['wie-ktf/src/x.rs', 'wie-backend/src/y.rs', 'docs/a.md'] });
      const s8 = (f) => sha256(readFileSync(f)).slice(0, 8);
      const [A12, B12, C12, E12] = [A, B, C, 'e'.repeat(64)].map((x) => x.slice(0, 12));
      const lineA = [A12, '2026-01-11', 'ok', 'aaaaaaaa', s8(join(tmp, 'keys/x-a.keys'))].join('\t');
      writeFileSync(join(tmp, 'round/progress.titles'), pickTitles(all));
      writeFileSync(join(tmp, 'round/progress.base.tsv'), [lineA, [B12, '2026-01-04', 'ok', 'bbbbbbbb', '01d5c417'].join('\t')].join('\n')); // B: on record under another script
      const P = (sha, stem, r) => (mkdirSync(join(tmp, 'round/out', sha), { recursive: true }), writeFileSync(join(tmp, 'round/out', sha, `${stem}.json`), JSON.stringify(r)));
      P(A, 'P', frozen);
      const lowNoPair = progressRound(join(tmp, 'round'), cur, '2026-01-18', 'cccccccccc');
      P(A, 'P2', frozen);
      P(B, 'P', alive);
      const round = progressRound(join(tmp, 'round'), cur, '2026-01-18', 'cccccccccc');
      const byRow = Object.fromEntries(round.rows.map((r) => [r.sha12[0], r.kind]));
      const text = recordText(round.record);
      const again = progressRound(join(tmp, 'round'), cur, '2026-01-18', 'cccccccccc');
      const md = markdown({ base: { enginePin: 'x', entries: [] }, cur: { entries: [] }, long: new Set(), res: { ...d, cands: [] }, started: 0, now: 1, date: 'd', progress: round });
      // More rounds on disk: <name>/ with the same pick (or another), the record as given, and the runs as given.
      const mk = (name, record, runs, pick = all) => {
        mkdirSync(join(tmp, name));
        writeFileSync(join(tmp, name, 'progress.titles'), pickTitles(pick));
        writeFileSync(join(tmp, name, 'progress.base.tsv'), record);
        for (const [sha, stem, r] of runs) (mkdirSync(join(tmp, name, 'out', sha), { recursive: true }), writeFileSync(join(tmp, name, 'out', sha, `${stem}.json`), JSON.stringify(r)));
        return progressRound(join(tmp, name), cur, '2026-01-18', 'cccccccccc');
      };
      const why = (f) => {
        try {
          return f() && null;
        } catch (e) {
          return e.why ?? `no reason (${e.message})`;
        }
      };
      // A (on record) and B (never measured) are both killed at the census's limit; C is not run.
      const cut = mk('cut', lineA + '\n', [[A, 'P', killed], [B, 'P', killed]]);
      const afterCut = progressPick({ ...pickArgs, record: cut.record, count: 9 });
      const firstAfterCut = mk('after-cut', recordText(cut.record), [[B, 'P', ok]]).rows.find((r) => r.sha12 === B12);
      const pairCut = mk('pair-cut', lineA + '\n', [[A, 'P', frozen], [A, 'P2', killed]]);
      const brokenLine = (line, i) => why(() => mk(`broken-${i}`, `${RECORD_HEAD.join('\n')}\n${line}`, [[A, 'P', frozen], [A, 'P2', frozen]]));
      const withGone = progressPick({ ...pickArgs, record: rec({ a: '2026-01-11', e: '2026-01-04' }), count: 9 });
      const goneRound = mk('gone', '', [], withGone);
      const out = [
        ['progress: the same verdict as the record is quiet', kind(held, ok, null) === 'same'],
        ['progress: lower than the record with no pair is not judged', kind(held, frozen, null) === 'unmeasured' && progressRow(held, frozen, null).now === 'stuck' && kind(held, frozen, killed) === 'unmeasured'],
        ['progress: lower twice and frozen — or dead — is a suspect', kind(held, frozen, frozen) === 'suspect' && kind(held, dead, dead) === 'suspect' && kind(held, run(100, { frozen: true, uncaught_threads: 1 }), frozen) === 'suspect'],
        ['progress: lower twice but alive, its screen still changing, is a script to refresh', kind(held, alive, alive) === 'stale' && kind(held, alive, frozen) === 'stale'],
        ['progress: a title that quit by itself left no frame to be frozen on — the script, not a suspect', kind(held, { ...run(100), shot_names: run(100).shot_names.slice(0, 20), fp: run(100).fp.slice(0, 20), shots: run(100).shots.slice(0, 20), stop: 'clean exit' }, alive) === 'stale'],
        ['progress: a pair that reads as the record does folds the row', kind(held, frozen, ok) === 'flap'],
        ['progress: a run the census killed, or never made, is unmeasured — not a quiet row', kind(held, killed, null) === 'unmeasured' && progressRow(held, killed, null).now === 'killed' && kind(held, null, null) === 'unmeasured'],
        ['progress: with no record the first verdict is the record — a script that does not reach play is «못 잼», not a regression', kind(null, ok, null) === 'first' && kind(null, alive, null) === 'no-reach' && kind({ verdict: 'stuck' }, frozen, null) === 'no-reach' && kind({ verdict: 'stuck' }, ok, null) === 'up'],
        ['progress: a row that only stalled and now dies went down too', kind({ verdict: 'stuck' }, dead, dead) === 'suspect' && kind({ verdict: 'error' }, dead, null) === 'no-reach'],
        ['pick: a script the clock list names, then recipes-progress, then recipes-long; a row whose probes did not boot is not owed', all.scripted === 4 && all.eligible === 3 && all.picked.map((r) => r.script.replace(tmp, '')).join() === `/long/${C.slice(0, 12)}.keys,/recipes/${B.slice(0, 12)}.keys,/keys/x-a.keys`],
        ['pick: never measured first, then the longest unmeasured', all.picked.map((r) => r.sha12[0]).join('') === 'cba'],
        ['pick: the carriers this week\'s engine changes touched come first, and the count is kept', two.picked.map((r) => r.sha12[0]).join('') === 'ac' && two.first.join() === 'KTF'],
        ['round: a lower run waits for its pair, and its turn is not spent', lowNoPair.rows[2].kind === 'unmeasured' && lowNoPair.record.get(A.slice(0, 12)).measured === '2026-01-11'],
        ['round: suspect · a first record under a new script · not run', byRow.a === 'suspect' && byRow.b === 'no-reach' && byRow.c === 'unmeasured' && round.suspects.join() === A.slice(0, 12) && round.measured === 2],
        ['round: the record keeps the verdict a lower row is held to, takes a new script\'s first verdict, and leaves an unrun row its turn', text.includes(`${A.slice(0, 12)}\t2026-01-18\tok\taaaaaaaa\t`) && text.includes(`${B.slice(0, 12)}\t2026-01-18\tstuck\tcccccccc\t${s8(join(tmp, 'recipes', `${B.slice(0, 12)}.keys`))}`) && !text.includes(C.slice(0, 12))],
        ['round: read again, it says the same (the record it picked from is the round\'s own copy)', JSON.stringify(again.rows) === JSON.stringify(round.rows) && recordText(again.record) === text],
        ['the round file has the progress line and the suspect in the count', md.includes('잰 행 2 · 내려간 행 1(퇴행 의심 1 · 대본 갱신 필요 0) · 대본이 낡아 못 잰 행 1 · 못 잼 1') && md.includes('★퇴행 의심(짝 재현) **1행**') && md.includes(`| \`${A.slice(0, 12)}\` | ok (\`aaaaaaaa\`) | stuck | stuck | **퇴행 의심** |`) && ledgerWords({ unmeasured: [] }, round, null) === 'unmeasured=0 progress=2/3'],
        ['a progress phase that left nothing readable is written as «못 잼», never as zero rows', markdown({ base: { enginePin: 'x', entries: [] }, cur: { entries: [] }, long: new Set(), res: { ...d, cands: [] }, started: 0, now: 1, date: 'd', progress: { failed: 'x', suspects: [] } }).includes('플레이 진행(대본이 있는 행): **못 잼**') && ledgerWords({ unmeasured: [] }, { failed: 'x' }, null) === 'unmeasured=0 progress=unmeasured'],
      ];
      out.push(
        ['pick: every line of the titles file is a census line on the emulated clock, in turn order', (() => {
          const m = parseTitles(pickTitles(all));
          return [...m.keys()].join() === all.picked.map((r) => r.sha12).join() && [...m.values()].every((v) => v.secs === 600 && v.keys && v.args?.join() === '--emulated-clock');
        })()],
        ['round: a run killed at the census\'s limit spends the turn — on record or not', cut.rows.filter((r) => r.kind === 'unmeasured' && r.now === 'killed').length === 2 && cut.record.get(A12)?.measured === '2026-01-18' && cut.record.get(A12)?.verdict === 'ok' && recordText(cut.record).includes(`${B12}\t2026-01-18\t-\t-\t${s8(join(tmp, 'recipes', `${B12}.keys`))}\n`) && !cut.record.has(C12)],
        ['… so the next round starts with the row that was never run, not with the killed ones', afterCut.picked.map((r) => r.sha12[0]).join('') === 'cab'],
        ['… and the rows a round picked and did not get to are the next round\'s first, in the order it had them — before this week\'s carriers and before a row never measured', (() => {
          // Last round picked b, c, a and ran b only (its line carries that round's date); this week's changes are LGT's (b).
          const left = owedRows(`# scripted=3\n${B12} 600 x emulated\n${C12} 600 x emulated\n${A12} 600 x emulated\n`, rec({ b: '2026-01-18', a: '2026-01-11' }), '2026-01-18');
          const next = progressPick({ ...pickArgs, record: rec({ b: '2026-01-18', a: '2026-01-11' }), owed: left, changed: ['wie-lgt/src/x.rs'], count: 2 });
          const without = progressPick({ ...pickArgs, record: rec({ b: '2026-01-18', a: '2026-01-11' }), changed: ['wie-lgt/src/x.rs'], count: 2 });
          return left.join() === [C12, A12].join() && next.picked.map((r) => r.sha12[0]).join('') === 'ca' && next.owed === 2 && without.picked.map((r) => r.sha12[0]).join('') === 'bc' && without.owed === 0 && pickTitles(next).startsWith('# scripted=4 eligible=3 first=LGT gone= owed=2\n');
        })()],
        ['… and a turn with no verdict is no record: the row\'s next verdict is its first', firstAfterCut.kind === 'first' && firstAfterCut.base === null && !firstAfterCut.old],
        [`round: a lower row whose pair was killed spends its turn after ${PAIR_KILL_ROUNDS} round — one whose pair was not run does not`, PAIR_KILL_ROUNDS === 1 && pairCut.rows.find((r) => r.sha12 === A12).pair === 'killed' && pairCut.record.get(A12)?.measured === '2026-01-18' && pairCut.record.get(A12)?.verdict === 'ok' && lowNoPair.record.get(A12).measured === '2026-01-11'],
        ['record: a line cut in its verdict, cut in its script, or with a verdict that is none — the round stops with the reason, it is not «no record»', [lineA.replace(/k\t.*$/, ''), lineA.slice(0, -3), lineA.replace('\tok\t', '\tokay\t'), lineA.replace('\tok\t', '\t')].every((l, i) => /4번째 줄이 깨졌다/.test(brokenLine(l, i) ?? ''))],
        ['record: comment lines, an empty file and the `-` verdict read', why(() => mk('empty', '', [])) === null && why(() => mk('head-only', RECORD_HEAD.join('\n') + '\n', [])) === null && readRecord(join(tmp, 'after-cut/progress.base.tsv')).get(B12)?.verdict === '-'],
        ['a row the phase did not reach is written as not run, with no verdict', md.includes(`| \`${C12}\` | 없음 | — | — | 못 잼 (미실행 — 시간 상한 · 파일 없음) |`) && cut.rows.find((r) => r.sha12 === C12).now === 'not run'],
        ['a row whose script changed is named with what its old script held — not «닿은 기록 없음»', round.rows.find((r) => r.sha12 === B12).old?.verdict === 'ok' && md.includes(`| \`${B12}\` | ok (\`bbbbbbbb\`) — 옛 대본 | stuck | — | 못 잼 — 바뀐 대본이 닿지 않음(옛 대본의 기록 ok) |`) && md.includes(`대본이 바뀐 행 1(이번 판정이 새 대본의 첫 기록이다 · 옛 대본의 기록과 견주지 않았다): \`${B12}\``) && !md.includes('대본 파일이 없어진 행')],
        ['a row on record whose script file is gone is named, from the pick to the round file', all.gone.length === 0 && withGone.gone.join() === E12 && goneRound.gone.join() === E12 && markdown({ base: { enginePin: 'x', entries: [] }, cur: { entries: [] }, long: new Set(), res: { ...d, cands: [] }, started: 0, now: 1, date: 'd', progress: goneRound }).includes(`대본 파일이 없어진 행 1(더는 재지 않는다 · 기록 줄은 그대로 뒀다): \`${E12}\``)],
      );
      rmSync(tmp, { recursive: true, force: true });
      return out;
    })(),
  ];
  const bad = cases.filter(([, ok]) => !ok);
  for (const [n] of bad) console.error(`selftest FAIL: ${n}`);
  console.log(`selftest: ${cases.length - bad.length}/${cases.length}`);
  process.exit(bad.length ? 1 : 0);
} else {
  console.error('usage: regression-diff.mjs changed|noted|intake|candidates|progress-pick|progress-pair|report|selftest … (see the header)');
  process.exit(2);
}
