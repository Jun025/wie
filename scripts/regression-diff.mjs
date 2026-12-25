#!/usr/bin/env node
// Weekly regression watch — the comparison half. `scripts/regression-census.sh` measures; this file
// only reads two or three `compat.json` and says which rows went DOWN. Local only, like the census.
//
//   node scripts/regression-diff.mjs changed --base <compat> --new <compat>          sha12 per line: probe axes moved
//   node scripts/regression-diff.mjs candidates --base <compat> --new <compat> --long <titles>
//        --population <out/population.json> --pair-corpus <dir> --pair-long <file>  links the downgraded rows for the pair
//   node scripts/regression-diff.mjs report --base <compat> --new <compat> --long <titles> [--pair <compat> --pair-long <file>]
//        --pin <sha> --tool-pin <sha> --started <epoch> --date <YYYY-MM-DD> --out <md>                   prints the suspect count
//   candidates · report: [--clock-switched <file of sha12>]   rows whose long run is on the emulated clock for the first
//        time this round (docs/keys/clock.tsv): what only that run can lower — longplay, sound, and a status no probe axis
//        took down — is a note there, not a candidate. The shipped row was measured on the other clock.
//   report: [--clock-ran <file>]   written, a sha12 a line: the --clock-switched rows whose long run happened — they
//        have had their first round.
//   node scripts/regression-diff.mjs noted --base <compat> --new <compat> --long <titles> --clock-switched <file>
//        sha12 per line: the rows with such a note. Asked of the PREVIOUS round's own files — the census puts these in
//        this round's --long, where the same downgrade is a candidate (a title's probes alone would never ask again).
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
//   progress                not measured here (opt-in census axis, 30 min a title) — never compared.
// A policy row — not playable and its only known issue a wall line (the census's locked file or gone server:
// such rows carry that one line and nothing else, featurephone-public-data.md §knownIssues_ko) — is not run
// by policy, so its axes measure a refusal screen: an axis going down there is a note, only `status` counts.
// The compat is NEVER written: an UP is a note, a DOWN is a candidate, and a candidate the pair (same
// binary, re-measured once) shows again is a «suspect».
import { lstatSync, mkdirSync, readFileSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { extname, join } from 'node:path';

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

export function drift(base, cur, long = new Set(), switched = new Set()) {
  const B = rows(base);
  const down = [];
  const up = [];
  const policy = [];
  const clock = [];
  const clockRan = [];
  const unmeasured = [];
  for (const [sha, b] of B) {
    const n = rows(cur).get(sha);
    if (!n) {
      unmeasured.push(sha.slice(0, 12));
      continue;
    }
    // In --long and the run happened (a title whose input is not ok never gets one).
    const ran = long.has(sha.slice(0, 12)) && norm(n.axes.longplay) !== 'unknown';
    // Owed and not made: nothing is judged on it, and it must not pass for a quiet week.
    if (long.has(sha.slice(0, 12)) && !ran && norm(n.axes.input) === 'ok') unmeasured.push(sha.slice(0, 12));
    if (ran && switched.has(sha.slice(0, 12))) clockRan.push(sha.slice(0, 12));
    const rowStatus = `${b.status} → ${n.status}`;
    const ds = rowDrift(b, n, ran);
    const probeDown = ds.some((d) => d.dir === 'down' && PROBE_AXES.includes(d.axis));
    const byClock = (d) => ran && switched.has(sha.slice(0, 12)) && (['longplay', 'sound'].includes(d.axis) || (d.axis === 'status' && !probeDown));
    for (const d of ds) {
      const to = d.dir === 'up' ? up : byClock(d) ? clock : d.axis !== 'status' && policyRow(b) ? policy : down;
      to.push({ sha12: sha.slice(0, 12), rowStatus, ...d });
    }
  }
  const added = [...rows(cur).keys()].filter((s) => !B.has(s)).map((s) => s.slice(0, 12));
  return { down, up, policy, clock, clockRan, unmeasured, added };
}

// Rows whose probe axes differ from the previous round: they get this round's long run.
export const changed = (prev, cur) => {
  const P = rows(prev);
  return [...rows(cur)].filter(([s, n]) => P.has(s) && PROBE_AXES.some((a) => norm(P.get(s).axes[a]) !== norm(n.axes[a]))).map(([s]) => s.slice(0, 12));
};

// A candidate stands as a suspect when the pair shows the same row going down on the same axis.
export const confirm = (cands, pairDown) => cands.map((c) => ({ ...c, pair: pairDown.find((p) => p.sha12 === c.sha12 && p.axis === c.axis) ?? null }));
// The pair needs the long run when the downgrade is one only a long run can show.
const suspectRows = (cands) => new Set(cands.filter((c) => c.pair).map((c) => c.sha12)).size;
const needsLong = (c, long) => long.has(c.sha12) && ['longplay', 'sound', 'status'].includes(c.axis);

const sha12s = (file, keep = () => true) => new Set(readFileSync(file, 'utf8').split('\n').map((l) => l.split('#')[0].trim().split(/\s+/)).filter((c) => c[0] && keep(c)).map((c) => c[0].slice(0, 12)));
const onEmulated = (c) => c[3] === 'emulated'; // a --long line: `<sha12> [secs] [recipe | -] [emulated]`
const readJson = (p) => JSON.parse(readFileSync(p, 'utf8'));
const lines = (xs) => [...new Set(xs)].map((s) => s + '\n').join('');

// `started` is the round's first start: a resumed round's last invocation alone took seconds (2026-10-20 read «3s»).
function markdown({ base, cur, long, emulated = new Set(), res, pin, toolPin, started, now = Math.floor(Date.now() / 1000), date }) {
  const elapsed = now - started;
  const sus = suspectRows(res.cands);
  const t = (xs, head, f) => (xs.length ? [head, `|${'---|'.repeat(head.split('|').length - 2)}`, ...xs.map(f)] : ['(없음)']);
  return [
    `# wie 주간 퇴행 감시 — ${date}`,
    '',
    `- 측정 바이너리 핀: \`${pin}\` (release \`wie_validate\` · 주간 감시면 origin/main, 손으로 돌렸으면 넘긴 sha)`,
    `- 도구 핀: \`${toolPin}\` · 대조 기준: \`docs/player-data/compat.json\` (enginePin \`${base.enginePin}\` · ${base.entries.length}행)`,
    `- 걸린 시간: ${elapsed}s (${(elapsed / 3600).toFixed(2)}h) · 이번 회차 측정 행 ${cur.entries.length} · 미측 ${res.unmeasured.length} · 장주행(L 600s) 대상 ${long.size}행 · 그 가운데 새 시계(\`--emulated-clock\`) ${emulated.size}행`,
    `- ★퇴행 의심(짝 재현) **${sus}행** · 내림 후보 ${new Set(res.cands.map((c) => c.sha12)).size}행(${res.cands.length}건) · 올림(참고) ${res.up.length} · 정책 행 축 변화(참고) ${res.policy.length} · 시계 전환 차이(참고) ${res.clock.length} — compat 는 고치지 않았다`,
    '',
    '## 퇴행 의심 · 내림 후보 (sha12 · 축 · 전 → 후 · 짝 재측 · 재현)',
    '',
    ...t(res.cands, '| sha12 | 축 | 전 | 후 | 짝 | 재현 | 행 상태(compat → 이번) |', (c) => `| \`${c.sha12}\` | ${c.axis} | ${c.before} | ${c.after} | ${c.pair?.after ?? (res.paired ? '같지 않음' : '미측')} | ${c.pair ? '**재현**' : '아니오'} | ${c.rowStatus} |`),
    '',
    ...(sus
      ? ['다음 행동: 의심 행마다 compat 핀과 이번 핀 사이를 같은 시각 짝으로 좁혀(`wie_validate` 전/후 바이너리) 원인 PR 을 찾고 티켓을 연다 — compat 행은 그 티켓이 고친다.', '']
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
    ...(res.added.length ? ['', `## compat 에 없는 행 (${res.added.length})`, '', res.added.map((s) => `\`${s}\``).join(' ')] : []),
    '',
  ].join('\n');
}

const [cmd, ...rest] = process.argv.slice(2);
const opt = {};
for (let i = 0; i < rest.length; i += 2) opt[rest[i].replace(/^--/, '')] = rest[i + 1];

if (cmd === 'changed') {
  for (const s of changed(readJson(opt.base), readJson(opt.new))) console.log(s);
} else if (cmd === 'noted') {
  // ponytail: asked once more, not until counted — a recheck the census kills is in that round's 미측 list and is not asked a third time.
  process.stdout.write(lines(drift(readJson(opt.base), readJson(opt.new), sha12s(opt.long), sha12s(opt['clock-switched'])).clock.map((c) => c.sha12)));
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
  const d = drift(base, cur, long, opt['clock-switched'] ? sha12s(opt['clock-switched']) : undefined);
  const pairDown = opt.pair ? drift(base, readJson(opt.pair), sha12s(opt['pair-long'])).down : [];
  const res = { ...d, cands: confirm(d.down, pairDown), paired: Boolean(opt.pair) };
  if (opt['clock-ran']) writeFileSync(opt['clock-ran'], lines(d.clockRan));
  writeFileSync(opt.out, markdown({ base, cur, long, emulated: sha12s(opt.long, onEmulated), res, pin: opt.pin, toolPin: opt['tool-pin'], started: Number(opt.started), date: opt.date }));
  console.log(suspectRows(res.cands));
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
  ];
  const bad = cases.filter(([, ok]) => !ok);
  for (const [n] of bad) console.error(`selftest FAIL: ${n}`);
  console.log(`selftest: ${cases.length - bad.length}/${cases.length}`);
  process.exit(bad.length ? 1 : 0);
} else {
  console.error('usage: regression-diff.mjs changed|noted|candidates|report|selftest … (see the header)');
  process.exit(2);
}
