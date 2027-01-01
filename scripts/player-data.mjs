#!/usr/bin/env node
// featurephone public data — the «지원 게임 목록» (compat.json) and «업데이트 소식» (updates.json)
// the shell shows players. Contract: docs/contracts/featurephone-public-data.md.
//
//   node scripts/player-data.mjs                      check the committed data (CI: engine-contract.yml)
//   node scripts/player-data.mjs --selftest           each rule must reject its mutation
//   node scripts/player-data.mjs import <census.json> census `report` output -> docs/player-data/compat.json
//   node scripts/player-data.mjs import-rows <census.json>  a partial re-measure: only the rows that file lists
//   node scripts/player-data.mjs add-rows [--regroup] <compat-row.json>...
//                                                     new rows from intake drafts (scripts/intake-verify.mjs) — all or none
//   node scripts/player-data.mjs normalize            re-derive names/groups, order and runtimeAdjustments in docs/player-data/compat.json
//   node scripts/player-data.mjs build --out <dir>    write the shipped compat.json + updates.json
//                                                     (publish-artifact.yml; needs full history)
//
// Sources: docs/player-data/compat.json (one census run, changes stripped) and
// docs/player-updates/<YYYY-MM-DD>-<slug>.json — one change per file, so two PRs never touch
// the same line. `build` derives each title's `changes` from those files: one source, not two.
// docs/contracts/runtime-adjustments.tsv (the ledger of per-title engine adjustments) is the one
// source of each row's `runtimeAdjustments`; the engine tables are held to it by `cargo test`.
// Each row's `contentKey` is what the engine computes from the file (`wie_identify`), written by
// scripts/content-key.mjs from the local corpus; here it is held to the ledger's jar keys.
// ★No game bytes: titles, content hashes and sentences only.
import { execFileSync, spawnSync } from 'node:child_process';
import { copyFileSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, realpathSync, renameSync, rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const ROOT = new URL('..', import.meta.url).pathname;
const COMPAT = join(ROOT, 'docs/player-data/compat.json');
const UPDATES = join(ROOT, 'docs/player-updates');
const LEDGER = join(ROOT, 'docs/contracts/runtime-adjustments.tsv');

// Same values as the shell importer (otterpebble apps/featurephone/scripts/compat-import.mjs).
export const STATUSES = ['playable', 'limited', 'not-yet'];
export const AXES = ['boot', 'render', 'input', 'longplay', 'sound', 'speed'];
export const AXIS_VALUES = ['ok', 'partial', 'no', 'unknown'];
// Axes beyond the six: carried only on rows a census measured, never required (the shell importer
// checks AXES only and spreads the rest through). `progress` = the census's progress axis, drawn by
// the shell's PROGRESS_UI (otterpebble apps/featurephone/lib/compat.ts).
export const EXTRA_AXES = ['progress'];
// Each extra axis carries its OWN public vocabulary — the one its consumer draws. The shell's
// PROGRESS_UI (otterpebble #1244) knows `ok` and `stuck` and hides any other value, so mapping stuck
// to the six-axis `no` would show the 22 `ok` rows and hide every stuck one — a display biased to
// the good side. A census `error` (the run crashed) is not progress either, so it ships as `stuck`;
// `n/a` (not measured) ships as no key at all.
export const EXTRA_AXIS_VALUES = { progress: ['ok', 'stuck'] };
const EXTRA_AXIS_MAP = { progress: { ok: 'ok', stuck: 'stuck', error: 'stuck' } };
export const PLATFORMS = ['KTF', 'SKT', 'LGT', 'J2ME'];
// `locked` — why a file cannot run here at all, as a code a shell can branch on (the sentence stays in
// knownIssues_ko). The census's own two verdicts (`lockVerdict` in playability-census.mjs): `drm` = an
// encrypted container where the jar should be, `phone` = a purchase check that ends the title. No key = not locked.
export const LOCKS = ['drm', 'phone'];
export const KINDS = ['new-support', 'fix', 'improvement', 'sound', 'speed'];
// `runtimeAdjustments` vocabulary (§1) — what the engine does for this one title after loading its file.
export const ADJUSTMENTS = ['lock-lift', 'owner-file-skip', 'owner-file-bytes', 'orphan-flag', 'device-bound-save', 'local-server', 'display-size', 'stacked-save'];
const LEDGER_CHANGES = ['memory-code', 'file-not-mounted', 'file-bytes', 'response', 'engine-setting', 'save-records'];
const LEDGER_SCOPES = ['any', 'zip', 'aid'];
const LEDGER_CLASSES = ['operator-directed', 'adopted', 'ratified-2026-11-20'];
const HEX40 = /^[0-9a-f]{40}$/;
const HEX64 = /^[0-9a-f]{64}$/;
// `contentKey` (§1): the container the engine loaded, and the MD5 of the jar it runs.
const CONTENT_KEY = /^(zip|jar):[0-9a-f]{32}$/;
const DATE = /^\d{4}-\d{2}-\d{2}$/;
const PR = /^https:\/\/github\.com\/Jun025\/wie\/pull\/\d+$/;
const FILE = /^(\d{4}-\d{2}-\d{2})-[a-z0-9][a-z0-9-]*\.json$/;
// Punctuation the shell's site copy refuses — same set as otterpebble scripts/user-copy-glyph-check.mjs
// (r2), whose importer rejects the whole updates file on one hit (otterpebble#1279).
const FORBIDDEN_PUNCT = /[—―–·・ㆍ‧∙•]/;
const str = (v) => typeof v === 'string' && v.trim() !== '';

// Display names come from file names, which carry file markers: bracket tags ([큰화], [SKVM], the
// «[1]» of a re-download), carrier labels (platform is its own field), edit/patch tags, file version
// numbers, a numeric id prefix. stripMarkers() drops them and returns what it dropped as `label`:
// the screen-size variant if there was one, else the version — the shortest marker that can tell
// two files apart. A label ships as `variant` only inside a same-name group, and only when unique there (§1).
const SCREEN = /[\s-]*(작은화면|큰화면|큰화)$/;
const VERSION = /[\s-]*v?(\d+(?:\.\d+)+)$/i;
export function stripMarkers(raw) {
  let t = raw.replace(/\+/g, ' ');
  let screen = '';
  t = t.replace(/\[(작은화면|큰화면|큰화)\]/g, (_, m) => ((screen = m), ' '));
  t = t.replace(/\[[^\]]*\]/g, (m) => (/^\[\d+\]$/.test(m) ? '' : ' ')); // 1[1].2 -> 1.2
  t = t.replace(/^\d{6,}-/, '');
  t = t.replace(/(^|\s)(ktf|kt|lgt|skt|skvm)(?=\s|$)/gi, ' ').replace(/(?<=[0-9가-힣])(KTF|LGT|SKT)$/, '');
  t = t.replace(/[\s-]*[^\s-]*(에디트|수정판|추가다운완료)[^\s-]*/g, '');
  let version = '';
  for (let changed = true; changed; ) {
    t = t.replace(/\s+/g, ' ').trim();
    const before = t;
    t = t.replace(SCREEN, (_, m) => ((screen = m), '')).replace(VERSION, (_, m) => ((version = m), ''));
    changed = t !== before;
  }
  const label = screen ? (screen === '큰화' ? '큰화면' : screen) : version;
  return { title: t.replace(/\s+/g, ' ').trim(), label };
}

// `game` is one spelling per game: names equal under gameKey() (the shell's normalizeGameKey — NFKC,
// lower case, no spaces or hyphens) share the group's representative spelling, on every carrier (§1).
export const gameKey = (s) => s.normalize('NFKC').toLowerCase().replace(/[\s-]/g, '');
const count = (s, re) => s.match(re)?.length ?? 0;
// Representative spelling: more capitals («KBO», «EX»), then more spaces, then fewer hyphens, then code order.
const bySpelling = (a, b) =>
  count(b, /\p{Lu}/gu) - count(a, /\p{Lu}/gu) || count(b, / /g) - count(a, / /g) || count(a, /-/g) - count(b, /-/g) || (a < b ? -1 : a > b ? 1 : 0);

// Judged from archive metadata only (PID·Name·Ver·DisplaySize of __adf__/app_info/.msd, entry list,
// main-jar hash — docs/report/0555, 0560). sha12 -> what the file name cannot say: the game's real
// name (`title` — a different game behind the same file name, or the same game under another name),
// or the label the census file name lost (`variant`). A repackage of a build that already carries the
// label gets none: (platform, title, variant) stays unique, and the shell names that row by its hash.
const SAME_NAME_HAND = {
  '1cdea1985955': { title: '메이플스토리 마법사편' }, // PD001295 «메이플-마법사편» — not the same product as ↓
  '3b5b98afa890': { title: '메이플스토리 전사편' }, // PD002198, file name «(전사편)»
  '52edc54e2b23': { title: '메이플스토리 마법사편' }, // SKT port of 1cdea1985955: .msd MIDlet-Name «메이플스토리마법사편» · 135/138 shared entries identical
  '1f0d7e81336a': { title: '영웅서기 1' }, // SKT port of KTF «영웅서기 1»: both descriptors name the same subtitle, 345/350 shared entries identical
  f981d228b757: { title: '물가에돌튕기기3' }, // __adf__ Name «물가에돌튕기기3» · PD005691 · same jar as 4a4d2ac046e5
  d1fba7ad5d1f: { title: '영웅전설3 하얀마녀' }, // same product as b907b0faf483: PD004460 · Name «영웅전설3» · Ver 01.00.02 both, 243/244 jar entries identical; both Desc carry the subtitle (0585)
  // 0587 — three pairs whose archives hold the same files byte for byte (same descriptor, same contentKey); only the zip wrapper and the file name differ.
  '2f84b8cc870d': { title: '당신은골프왕' }, // ↔ 9e2307e4fa88: .msd MIDlet-Name «당신은 골프왕» both, 4/4 entries identical
  '4120f27288ab': { title: '던전앤파이터 격투가편' }, // ↔ 739c7657c1f2: PD006079 · __adf__ Name «던전앤파이터 격투가편» · Ver 01.00.01 both, 6/6 entries identical
  '739c7657c1f2': { title: '던전앤파이터 격투가편' },
  d60c34ffc9f6: { title: '던전앤파이터 귀검사' }, // ↔ 8b01d4ae6af4: PD004840 · Ver 01.00.02 both, 6/6 entries identical; Name is the series name alone, both file names give the edition
  '306dcdb03842': { variant: '큰화면' }, // DisplaySize 240*320 · Ver 01.00.05
  e159b9727dbd: { variant: '작은화면' }, // 176*220 · 01.00.01
  '4288d8c1c6ac': { variant: '큰화면' }, // 240*320 (file name «(큰화면)»)
  '3ccc6cf147d2': { variant: '작은화면' }, // 176*220
  '0bc9cc28c05a': { variant: '01.00.02' }, // app_info Ver
  '6f170f692586': { variant: '01.00.04' },
  '7e2247bdf565': { variant: '작은화면' }, // PD006190 · Ver 02.00.03 both · DisplaySize 176*220 (0754)
  '902466ac7e9e': { variant: '큰화면' }, // 240*320 — a file a player's library brought (intake), the other screen build of ↑
  // 0766 — intake: its descriptor names it «영웅서기 Zero(진홍의 사도)», letter for letter the __adf__ Name of the listed KTF 60704ad61a47 (PD005576 · Ver 01.00.02 · 240*320); another main jar.
  // Its own PID · Ver · DisplaySize were not read (the bundle stays shut), so the pair is not in SAME_GAME and carries no label.
  e8f3f8d20aec: { title: '영웅서기 제로' },
  // 0768 — intake: the listed KTF 503d5d2f196b and faa4d74f250a are one product — __adf__ PID PD007102 · DisplaySize 240*320 both,
  // Name «영웅서기3-대지의성흔» ↔ «영웅서기 3 - 대지의 성흔» (equal under gameKey); another main jar, and the Ver is what tells them apart.
  '503d5d2f196b': { variant: '01.00.03' }, // __adf__ Ver
  faa4d74f250a: { title: '영웅서기3', variant: '01.00.04' },
  // 0786 — intake: the same product as the listed LGT ddd885583b15 — app_info byte for byte (PID PD140249 · Ver 01.00.01 · Name with the subtitle),
  // 6/6 other entries identical; the main jar differs in one same-size entry of 1799. No descriptor field tells the two apart, so neither carries a label.
  ade822a18bd1: { title: '영웅서기4' },
};
// (platform, game) groups whose rows were judged the same game; any other group of ≥2 rows ships `undetermined`.
const SAME_GAME = new Set(
  [
    ...['거상', '던파거너편', '리얼비트', '리얼싸커2009', '마린블루스', '마이프린세스2', '영웅전설4 주홍물방울', '이노티아1', '이노티아연대기2'],
    ...['지크', '질주쾌감 스케쳐', '추억의달고나', '크아bnb2007', '투스워즈', '마스터오브소드2', '붕어빵타이쿤3', '영어뇌습격', '절묘한타이밍', '프린세스메이커4'],
    ...['크로노스 윙', 'KBO프로야구2009', '드래곤나이트EX', '물가에돌튕기기3'], // 0560
    ...['영웅전설3 하얀마녀'], // 0585
    ...['던전앤파이터 격투가편', '던전앤파이터 귀검사'], // 0587
    ...['랩업만이살길'], // 0754
    ...['영웅서기3'], // 0768
  ]
    .map((t) => `KTF\t${t}`)
    .concat(['LGT\t영웅서기3', 'LGT\t영웅서기4', 'SKT\t웰루시아', 'SKT\t프린세스메이커4', 'SKT\t당신은골프왕'])
    .map(gameKey), // over the whole «platform\tgame» string — retitle() builds its lookup key the same way
);
export const SAME_TITLE = ['same-game', 'undetermined'];

/** sha12 -> kinds in ADJUSTMENTS order, from the ledger's rows (one row per engine key × package). */
export function adjustmentsOf(ledger) {
  const by = Map.groupBy(ledger.rows ?? [], (r) => r.package);
  return new Map([...by].map(([sha12, rows]) => [sha12, ADJUSTMENTS.filter((k) => rows.some((r) => r.kind === k))]));
}
const LEDGER_COLUMNS = ['device', 'key', 'package', 'platform', 'title', 'kind', 'changes', 'scope', 'class', 'basis'];
/** Tab-separated, `#` lines are comments, the first other line is the header. A row keeps its line number for messages. */
export function parseLedger(text) {
  const [header, ...body] = text.split(/\r?\n/).map((raw, i) => ({ line: i + 1, raw, cells: raw.split('\t') })).filter((x) => x.raw !== '' && !x.raw.startsWith('#'));
  return { header: header?.cells ?? [], rows: body.map(({ line, cells }) => ({ line, cells, ...Object.fromEntries(LEDGER_COLUMNS.map((k, i) => [k, cells[i]])) })) };
}
const readLedger = () => parseLedger(readFileSync(LEDGER, 'utf8'));

/** The ledger's own rules, and that each row names one compat row by its real platform and title. */
export function validateLedger(l, entries) {
  if (l.header.join('\t') !== LEDGER_COLUMNS.join('\t')) return [`ledger: header row must be ${LEDGER_COLUMNS.join(' <tab> ')}`];
  const e = [];
  const seen = new Set();
  for (const r of l.rows) {
    const at = `ledger line ${r.line} (${r.device} ${r.package})`;
    if (r.cells.length !== LEDGER_COLUMNS.length) e.push(`${at}: ${r.cells.length} tab-separated cells, expected ${LEDGER_COLUMNS.length}`);
    for (const k of LEDGER_COLUMNS) if (!str(r[k])) e.push(`${at}: empty ${k}${k === 'basis' ? ' — a row must say where it came from' : ''}`);
    if (!ADJUSTMENTS.includes(r.kind)) e.push(`${at}: kind not in ${ADJUSTMENTS}`);
    if (!LEDGER_CHANGES.includes(r.changes)) e.push(`${at}: changes not in ${LEDGER_CHANGES}`);
    if (!LEDGER_SCOPES.includes(r.scope)) e.push(`${at}: scope not in ${LEDGER_SCOPES}`);
    if (!LEDGER_CLASSES.includes(r.class)) e.push(`${at}: class not in ${LEDGER_CLASSES}`);
    const id = `${r.device}\t${r.key}\t${r.package}`;
    if (seen.has(id)) e.push(`${at}: repeats`);
    seen.add(id);
    const hit = /^[0-9a-f]{12}$/.test(r.package ?? '') ? entries.filter((x) => x.sha256?.startsWith(r.package)) : [];
    if (hit.length !== 1) e.push(`${at}: package must be the first 12 hex of exactly one compat.json row (found ${hit.length})`);
    else if (hit[0].platform !== r.platform || hit[0].title !== r.title) e.push(`${at}: platform/title differ from compat.json (${hit[0].platform} ${JSON.stringify(hit[0].title)})`);
    // A zip-scoped table keys on the MD5 of the package's jar — the same value as that row's contentKey.
    else if (r.scope === 'zip' && 'contentKey' in hit[0] && hit[0].contentKey !== `zip:${r.key}`)
      e.push(`${at}: the engine table keys this package by jar ${String(r.key).slice(0, 12)}, compat.json contentKey says ${JSON.stringify(hit[0].contentKey)} — never typed in: \`node scripts/content-key.mjs write\``);
  }
  return e;
}

/** Sets `fileTitle` (kept for search/tracing), a marker-free `title`, the carrier-free group key `game`, `variant`, and the ledger's `runtimeAdjustments`. */
export function retitle(entries, adjustments = adjustmentsOf(readLedger())) {
  const out = entries.map(({ sameTitle, variant, runtimeAdjustments, ...x }) => {
    const fileTitle = x.fileTitle ?? x.title;
    const { title, label } = stripMarkers(fileTitle);
    const hand = SAME_NAME_HAND[x.sha256.slice(0, 12)] ?? {};
    return { ...x, fileTitle, title: hand.title ?? title, label: hand.variant ?? label };
  });
  for (const g of Map.groupBy(out, (x) => gameKey(x.title)).values()) {
    const spelling = g.map((x) => x.title).sort(bySpelling)[0];
    for (const x of g) x.title = x.game = spelling;
  }
  for (const g of Map.groupBy(out, (x) => `${x.platform}\t${x.game}`).values())
    for (const x of g) {
      x.variant = g.length > 1 && x.label && !g.some((y) => y !== x && y.label === x.label) ? x.label : null;
      if (g.length > 1) x.sameTitle = SAME_GAME.has(gameKey(`${x.platform}\t${x.game}`)) ? 'same-game' : 'undetermined';
    }
  return sortEntries(
    out.map(({ label, ...x }) => {
      const kinds = adjustments.get(x.sha256.slice(0, 12));
      return kinds ? { ...x, runtimeAdjustments: kinds } : x; // no key = no per-title adjustment (§1)
    }),
  );
}
const DISAMBIGUATOR = / \((\d+|작은화면|큰화면|v?\d+(?:\.\d+)+)\)$/;

// The group's representative comes first — the shell reads a (platform, game) group's first row (§1).
const STATUS_RANK = Object.fromEntries(STATUSES.map((s, i) => [s, i]));
const okAxes = (x) => AXES.filter((a) => x.axes?.[a] === 'ok').length;
const byRepresentative = (a, b) =>
  STATUS_RANK[a.status] - STATUS_RANK[b.status] || okAxes(b) - okAxes(a) || (b.changes?.length ?? 0) - (a.changes?.length ?? 0) || a.sha256.localeCompare(b.sha256);
const sortEntries = (es) => [...es].sort((a, b) => a.platform.localeCompare(b.platform) || a.game.localeCompare(b.game, 'ko') || byRepresentative(a, b));

export function validateCompat(d) {
  const e = [];
  if (!d || typeof d !== 'object') return ['compat: not an object'];
  if (d.schema !== 1) e.push(`compat: schema must be 1 (got ${JSON.stringify(d.schema)})`);
  if (!str(d.generatedAt) || !/^\d{4}-\d{2}-\d{2}/.test(d.generatedAt)) e.push('compat: generatedAt must start YYYY-MM-DD');
  if (!HEX40.test(d.enginePin ?? '')) e.push('compat: enginePin must be 40 lowercase hex');
  if (!Array.isArray(d.entries)) return [...e, 'compat: entries must be an array'];
  const seen = new Set();
  const names = new Set();
  for (const [k, g] of Map.groupBy(d.entries.filter((x) => str(x?.game)), (x) => gameKey(x.game))) {
    const spellings = [...new Set(g.map((x) => x.game))];
    if (spellings.length > 1) e.push(`compat: game ${JSON.stringify(k)} is spelled ${spellings.map((s) => JSON.stringify(s)).join(' / ')} — one game, one key (§1; \`node scripts/player-data.mjs normalize\`)`);
  }
  const perTitle = Map.groupBy(d.entries, (x) => `${x?.platform}\t${x?.title}`);
  d.entries.forEach((x, i) => {
    const at = `compat.entries[${i}]`;
    if (!x || typeof x !== 'object') return e.push(`${at}: not an object`);
    if (!HEX64.test(x.sha256 ?? '')) e.push(`${at}: sha256 must be 64 lowercase hex`);
    else if (seen.has(x.sha256)) e.push(`${at}: duplicate sha256 ${x.sha256.slice(0, 12)}`);
    else seen.add(x.sha256);
    if (!PLATFORMS.includes(x.platform)) e.push(`${at}: platform not in ${PLATFORMS}`);
    if (!(x.model === null || str(x.model))) e.push(`${at}: model must be a string or null`);
    if (!str(x.title)) e.push(`${at}: empty title`);
    else {
      if (stripMarkers(x.title).title !== x.title) e.push(`${at}: title carries a file marker — ${JSON.stringify(x.title)}`);
      if (DISAMBIGUATOR.test(x.title)) e.push(`${at}: title carries an ordinal or variant label (that is \`variant\`, §1) — ${JSON.stringify(x.title)}`);
      const key = `${x.platform}\t${x.title}\t${x.variant ?? ''}`;
      if (x.variant != null && names.has(key)) e.push(`${at}: (platform, title, variant) ${JSON.stringify(key)} repeats`);
      names.add(key);
      if (!SAME_TITLE.includes(x.sameTitle) && perTitle.get(`${x.platform}\t${x.title}`).length > 1)
        e.push(`${at}: title ${JSON.stringify(x.title)} repeats within ${x.platform} — a repeated title must be one game's files (sameTitle ${SAME_TITLE})`);
    }
    if (!str(x.game)) e.push(`${at}: empty game (the carrier-free group key)`);
    if (!(x.variant === null || str(x.variant))) e.push(`${at}: variant must be a string or null`);
    const prev = d.entries[i - 1];
    if (prev?.platform === x.platform && prev?.game === x.game && STATUSES.includes(prev.status) && STATUSES.includes(x.status) && byRepresentative(prev, x) > 0)
      e.push(`${at}: comes after a worse row of its group ${JSON.stringify(x.game)} — the representative goes first (§1; \`node scripts/player-data.mjs normalize\`)`);
    if (!str(x.fileTitle)) e.push(`${at}: empty fileTitle (the file-derived name, kept for search)`);
    if (!STATUSES.includes(x.status)) e.push(`${at}: status not in ${STATUSES}`);
    for (const a of AXES) if (!AXIS_VALUES.includes(x.axes?.[a])) e.push(`${at}: axes.${a} not in ${AXIS_VALUES}`);
    for (const a of EXTRA_AXES)
      if (x.axes && a in x.axes && !EXTRA_AXIS_VALUES[a].includes(x.axes[a])) e.push(`${at}: axes.${a} not in ${EXTRA_AXIS_VALUES[a]}`);
    if (!Array.isArray(x.knownIssues_ko) || !x.knownIssues_ko.every(str)) e.push(`${at}: knownIssues_ko must be non-empty strings`);
    // A row the shell marks limited/not-yet with no sentence tells the player «화면만» and not why.
    else if (x.status !== 'playable' && !x.knownIssues_ko.length) e.push(`${at}: status ${x.status} needs at least one knownIssues_ko sentence (why it is not playable)`);
    // Optional: how to move a working title forward. Absent when there is none — an empty array is refused
    // so «no tips» has one spelling the shell can test.
    if ('playTips_ko' in x && !(Array.isArray(x.playTips_ko) && x.playTips_ko.length && x.playTips_ko.every(str)))
      e.push(`${at}: playTips_ko must be omitted or a non-empty array of non-empty strings`);
    // Optional: the census's lock verdict. A locked file is never better than not-yet (the census pins that),
    // so the key on any other row is a typo or a row whose lock was lifted and the key left behind.
    if ('locked' in x && !(LOCKS.includes(x.locked) && x.status === 'not-yet')) e.push(`${at}: locked must be omitted or one of ${LOCKS} on a not-yet row`);
    // Optional, and never hand-written: `build` refuses a value the ledger does not derive (below). No key = none.
    if ('runtimeAdjustments' in x && !(Array.isArray(x.runtimeAdjustments) && x.runtimeAdjustments.length && x.runtimeAdjustments.every((k, j, a) => ADJUSTMENTS.includes(k) && a.indexOf(k) === j)))
      e.push(`${at}: runtimeAdjustments must be omitted or a non-empty array of distinct ${ADJUSTMENTS}`);
    // Optional for a consumer; computed from the file, never typed in (the check below and the ledger hold it).
    if ('contentKey' in x && !(x.contentKey === null || CONTENT_KEY.test(x.contentKey))) e.push(`${at}: contentKey must be null or <zip|jar>:<32 lowercase hex>`);
    if (!Array.isArray(x.changes)) e.push(`${at}: changes must be an array`);
    else
      x.changes.forEach((c, j) => {
        if (!DATE.test(c?.date ?? '')) e.push(`${at}.changes[${j}]: date must be YYYY-MM-DD`);
        if (!(c?.enginePin === null || HEX40.test(c?.enginePin ?? ''))) e.push(`${at}.changes[${j}]: enginePin must be 40 lowercase hex or null`);
        if (!str(c?.summary_ko)) e.push(`${at}.changes[${j}]: empty summary_ko`);
      });
  });
  return e;
}

/** The committed list carries a contentKey on every row (null = the engine finds no jar in that file): a row without one was never measured. */
export function missingContentKeys(entries) {
  const missing = entries.filter((x) => !('contentKey' in x));
  return missing.length
    ? [`compat: ${missing.length} rows have no contentKey (${missing.slice(0, 5).map((x) => x.sha256.slice(0, 12)).join(' ')}${missing.length > 5 ? ' …' : ''}) — \`node scripts/content-key.mjs write\` (reads the local corpus; never typed in)`]
    : [];
}

/** contentKey groups: how many keys, how many shared by ≥2 rows, and the shared ones whose rows differ in status. */
export function contentKeyGroups(entries) {
  const groups = [...Map.groupBy(entries.filter((x) => x.contentKey), (x) => x.contentKey).values()];
  const shared = groups.filter((g) => g.length > 1);
  return { distinct: groups.length, shared, split: shared.filter((g) => new Set(g.map((x) => x.status)).size > 1) };
}

/** `files` = [[filename, parsed]]; `shas` = the compat sha256 set. */
export function validateUpdates(files, shas) {
  const e = [];
  for (const [name, u] of files) {
    const m = FILE.exec(name);
    if (!m) e.push(`${name}: file name must be <YYYY-MM-DD>-<slug>.json`);
    if (!u || typeof u !== 'object') {
      e.push(`${name}: not an object`);
      continue;
    }
    for (const k of Object.keys(u))
      if (!['date', 'kind', 'titles', 'summary_ko', 'pr', 'enginePin'].includes(k)) e.push(`${name}: unknown key ${k}`);
    if (!DATE.test(u.date ?? '')) e.push(`${name}: date must be YYYY-MM-DD`);
    else if (m && m[1] !== u.date) e.push(`${name}: date ${u.date} differs from the file name`);
    if (!KINDS.includes(u.kind)) e.push(`${name}: kind not in ${KINDS}`);
    if (!Array.isArray(u.titles)) e.push(`${name}: titles must be an array (empty = every title)`);
    else for (const t of u.titles) if (!shas.has(t)) e.push(`${name}: title ${String(t).slice(0, 12)} is not in compat.json`);
    if (!str(u.summary_ko)) e.push(`${name}: empty summary_ko`);
    else if (FORBIDDEN_PUNCT.test(u.summary_ko)) e.push(`${name}: summary_ko has ${u.summary_ko.match(FORBIDDEN_PUNCT)[0]} — the site copy refuses —―–·・ㆍ‧∙•`);
    if (!PR.test(u.pr ?? '')) e.push(`${name}: pr must be https://github.com/Jun025/wie/pull/<n>`);
    if ('enginePin' in u && !HEX40.test(u.enginePin ?? '')) e.push(`${name}: enginePin must be 40 lowercase hex`);
  }
  return e;
}

/** The built updates.json, by the shell importer's rules (otterpebble updates-import.mjs). */
export function validateBuiltUpdates(d) {
  const e = HEX40.test(d.wieHead ?? '') ? [] : ['updates: wieHead must be 40 lowercase hex'];
  const ids = new Set();
  for (const u of d.entries) {
    if (ids.has(u.id)) e.push(`updates ${u.id}: duplicate id`);
    ids.add(u.id);
    if (!HEX40.test(u.enginePin ?? '')) e.push(`updates ${u.id}: enginePin must be 40 lowercase hex (got ${JSON.stringify(u.enginePin)})`);
  }
  return [...e, ...validateUpdates(d.entries.map(({ id, ...u }) => [`${id}.json`, u]), new Set())].filter((x) => !/is not in compat/.test(x));
}

// Census axis vocabulary (scripts/playability-census.mjs judge()) -> contract vocabulary.
// `short` (a long run the guest ended early) measured nothing about the full time: unknown, never ok.
const AXIS_MAP = { ok: 'ok', 'n/a': 'unknown', short: 'unknown', fail: 'no', none: 'no', uniform: 'no', error: 'no', silent: 'no', slow: 'no', stall: 'no' };
/** One row's census axes in the contract's words — the six, then each extra axis the census measured. */
export const contractAxes = (axes) =>
  Object.fromEntries([
    ...AXES.map((a) => [a, AXIS_MAP[axes?.[a]] ?? `?${axes?.[a]}`]),
    ...EXTRA_AXES.filter((a) => a in (axes ?? {}) && axes[a] !== 'n/a').map((a) => [a, EXTRA_AXIS_MAP[a][axes[a]] ?? `?${axes[a]}`]),
  ]);
export function fromCensus(c) {
  const entries = c.entries.map((x) => ({
    ...x,
    fileTitle: x.title.replace(/_+/g, ' ').replace(/\s+/g, ' ').trim(), // census titles are file names
    axes: contractAxes(x.axes),
    changes: [],
  }));
  return { schema: 1, generatedAt: c.generatedAt, enginePin: c.enginePin, entries: retitle(entries) };
}

// A partial re-measure (a `--titles` census over a few rows) replaces what it measured, row by row: `status`,
// the issue lines and the tips (the census derives all three) and every axis the run read. An axis it says
// nothing about — `n/a`: a speed reading under 0.9 on a busy host, progress not run — keeps the committed
// value. `locked` follows the census too: set when it finds the lock, dropped when it no longer does. `short` is a reading (the long run happened and the guest ended it), so it lands as `unknown`.
// What a census does not make stays as committed: contentKey, names, order, runtimeAdjustments, `generatedAt`,
// and every row the file does not list. Refused, nothing written: a row the page does not have (new rows come
// in by `import` or `add-rows`), and a row with no long run — its census `limited` would only mean «not run this time».
export function mergeCensusRows(compat, census) {
  const by = new Map(census.entries.map((x) => [x.sha256, x]));
  const have = new Set(compat.entries.map((e) => e.sha256));
  const e = [...by.keys()].filter((s) => !have.has(s)).map((s) => `${s.slice(0, 12)}: not a row of the committed compat.json`);
  for (const [s, x] of by) if (have.has(s) && (x.axes?.longplay ?? 'n/a') === 'n/a' && x.status !== 'not-yet') e.push(`${s.slice(0, 12)}: no long run in this census — leave the row out or run it`);
  if (e.length) throw new Error(e.join('\n  '));
  const entries = compat.entries.map((row) => {
    const x = by.get(row.sha256);
    if (!x) return row;
    const axes = { ...row.axes };
    for (const a of [...AXES, ...EXTRA_AXES]) {
      const v = x.axes?.[a];
      if (v !== undefined && v !== 'n/a') axes[a] = (EXTRA_AXIS_MAP[a] ?? AXIS_MAP)[v] ?? `?${v}`;
    }
    // Rebuilt key by key so a row keeps its committed key order (tips sit after the issue lines, as `report` writes them).
    const out = {};
    for (const [k, v] of Object.entries(row)) {
      if (k === 'playTips_ko' || k === 'locked') continue;
      out[k] = k === 'status' ? x.status : k === 'axes' ? axes : k === 'knownIssues_ko' ? x.knownIssues_ko : v;
      if (k === 'status' && x.locked) out.locked = x.locked;
      if (k === 'knownIssues_ko' && x.playTips_ko?.length) out.playTips_ko = x.playTips_ko;
    }
    return out;
  });
  return { ...compat, entries };
}

// New rows from intake drafts — the `compat-row.json` scripts/intake-verify.mjs leaves beside a file nobody listed:
// one list row, these 12 keys. All or none; a file the list already holds (same sha256) is refused.
const ROW_KEYS = ['sha256', 'contentKey', 'platform', 'model', 'title', 'status', 'axes', 'knownIssues_ko', 'changes', 'fileTitle', 'game', 'variant'];
// A draft's name is text out of a file a player uploaded, and the list is a public page. Only `fileTitle` is read
// (`title`/`game`/`variant` are derived from it again, as for every row), and it is taken as it is or refused —
// never rewritten: `fileTitle` is the record of what the file says.
export const NAME_MAX = 40; // code points; the listed names end at 16
// Control and format characters (bidi overrides, zero-width), unassigned and private-use code points, lone
// surrogates, line breaks, and U+FFFD — what a descriptor decoded in the wrong charset leaves.
// What shows as nothing though its category is a letter, a mark or a symbol (Hangul fillers, variation selectors,
// U+2800 blank braille): a name of those is an empty cell on the page, and one at the end of a listed name reads as
// that game. `<` `>`: a page that puts a title inside a <script> block is closed by one; no listed name holds any.
const NAME_REFUSED = /[\p{C}\p{Zl}\p{Zp}\p{Default_Ignorable_Code_Point}\u2800\uFFFD<>]/u;
export function nameErrors(name) {
  if (typeof name !== 'string') return ['fileTitle is not text'];
  if (!name.trim()) return ['the file names nothing (empty fileTitle) — a person names it, in the draft'];
  const e = [];
  const chars = [...name];
  if (chars.length > NAME_MAX) e.push(`fileTitle is ${chars.length} characters, over ${NAME_MAX}`);
  const bad = [...new Set(chars.filter((ch) => NAME_REFUSED.test(ch)))].map((ch) => `U+${ch.codePointAt(0).toString(16).toUpperCase().padStart(4, '0')}`);
  if (bad.length) e.push(`fileTitle holds ${bad.slice(0, 5).join(' ')} — no control, format, invisible, unassigned or undecoded character, and no < or >, in a name`);
  else if (name !== name.replace(/\s+/g, ' ').trim()) e.push('fileTitle has spaces at an end, two in a row, or a space that is not U+0020');
  else if (!stripMarkers(name).title) e.push('nothing is left of fileTitle once the file markers are off');
  return e;
}

// What joining a (platform, game) group moves on the rows already in it; nothing else of a listed row may move.
const GROUP_KEYS = ['variant', 'sameTitle'];
/** `compat` with `drafts` added as new rows, or throws with every reason. `regroup`: listed rows may move in GROUP_KEYS. */
export function addRows(compat, drafts, { regroup = false } = {}) {
  const e = [];
  const have = new Set(compat.entries.map((x) => x.sha256));
  const seen = new Set();
  drafts.forEach((d, i) => {
    const ok = d && typeof d === 'object' && typeof d.sha256 === 'string' && HEX64.test(d.sha256);
    const say = (m) => e.push(`${ok ? d.sha256.slice(0, 12) : `draft ${i + 1}`}: ${m}`);
    if (!d || typeof d !== 'object' || Array.isArray(d)) return say('not a row (one object, the 12 keys of a list row)');
    if (!ok) say('sha256 must be 64 lowercase hex');
    else if (have.has(d.sha256)) say('already a row of the committed compat.json');
    else if (seen.has(d.sha256)) say('given twice');
    seen.add(d.sha256);
    const extra = Object.keys(d).filter((k) => !ROW_KEYS.includes(k));
    if (extra.length) say(`${extra.length} keys a draft row does not carry (${extra.slice(0, 5).map((k) => JSON.stringify(k)).join(' ')}) — a row has ${ROW_KEYS.join(' · ')}`);
    if (!PLATFORMS.includes(d.platform)) say(`platform not in ${PLATFORMS}`);
    if (!(Array.isArray(d.changes) && !d.changes.length)) say('changes must be [] — `build` derives a row\'s history from docs/player-updates');
    for (const m of nameErrors(d.fileTitle)) say(m);
  });
  if (e.length) throw new Error(e.join('\n  '));
  // In a list row's key order; `title`, `game` and `variant` are placeholders retitle() writes over.
  const c = { ...compat, entries: retitle([...compat.entries, ...drafts.map((d) => Object.fromEntries(ROW_KEYS.map((k) => [k, d[k]])))]) };
  e.push(...validateCompat(c).map((m) => m.replace(/^compat\.entries\[(\d+)\]/, (_, i) => c.entries[i]?.sha256?.slice(0, 12) ?? `entries[${i}]`)));
  // One body, one game: today no two rows that share a contentKey differ in `game`, and a name out of a file does not open that.
  for (const g of contentKeyGroups(c.entries).shared) {
    const fresh = g.find((x) => !have.has(x.sha256));
    const other = g.find((x) => x.game !== fresh?.game);
    if (fresh && other)
      e.push(`${fresh.sha256.slice(0, 12)}: the same body (contentKey) as ${other.sha256.slice(0, 12)} ${JSON.stringify(other.game)}, under another name ${JSON.stringify(fresh.game)} — one game, one name: give this file that name in SAME_NAME_HAND`);
  }
  const now = new Map(c.entries.map((x) => [x.sha256, x]));
  for (const row of compat.entries) {
    const got = now.get(row.sha256);
    const moved = [...new Set([...Object.keys(row), ...Object.keys(got)])].filter((k) => JSON.stringify(row[k]) !== JSON.stringify(got[k]));
    const held = moved.filter((k) => !(regroup && GROUP_KEYS.includes(k)));
    if (!held.length) continue;
    const why = held.every((k) => GROUP_KEYS.includes(k))
      ? 'a draft joins its (platform, game) group — compare the files as §1 `sameTitle` says, then pass --regroup'
      : held.includes('title') || held.includes('game')
        ? 'a draft\'s spelling would rename its game — give the new file the listed name in SAME_NAME_HAND'
        : 'the committed list is not what retitle() derives — `normalize` first, in its own change';
    e.push(`${row.sha256.slice(0, 12)} ${row.platform} ${JSON.stringify(row.title)}: this listed row would change in ${held.join(' · ')} — ${why}`);
  }
  if (e.length) throw new Error(e.join('\n  '));
  return c;
}

// Written beside the list and renamed over it: a write cut short leaves the committed file as it was.
function writeCompat(c) {
  writeFileSync(`${COMPAT}.tmp`, JSON.stringify(c, null, 1) + '\n');
  renameSync(`${COMPAT}.tmp`, COMPAT);
}

function readUpdates() {
  return readdirSync(UPDATES)
    .filter((f) => f.endsWith('.json'))
    .sort()
    .map((f) => [f, JSON.parse(readFileSync(join(UPDATES, f), 'utf8'))]);
}

// The first-parent commit that added the file = the landing that shipped the change.
// ★--no-patch is load-bearing: --diff-merges=<format> also turns the patch on (git 2.55), and the last
// output line was then the file's closing «+}» — 2026-09-29 the shell refused every such update.
export function landedPin(file, cwd = ROOT) {
  const out = execFileSync('git', ['log', '--first-parent', '--diff-merges=first-parent', '--diff-filter=A', '--no-patch', '--format=%H', '--', file], {
    cwd,
    encoding: 'utf8',
  }).trim();
  return out.split('\n').pop() || null;
}

// «마지막 확인» (the shell's /support header reads generatedAt): rounds edit compat rows by hand and
// leave generatedAt at the last full census, so it stood still while rows changed daily (10-04 vs
// #471…#512). Bumping it in each PR would make every compat PR conflict on one line, so the shipped
// value is derived here instead: the later of the census time and the last first-parent landing that
// touched compat.json. The committer date keeps its own offset, so slice(0, 10) is the landing's
// local date. A shallow clone keeps the census time: there `git log -- <path>` returns the boundary
// commit (it has no parent, so it looks like it adds every file) — i.e. HEAD, whatever it touched.
export function checkedAt(generatedAt, cwd = ROOT) {
  if (execFileSync('git', ['rev-parse', '--is-shallow-repository'], { cwd, encoding: 'utf8' }).trim() === 'true') return generatedAt;
  const landed = execFileSync('git', ['log', '--first-parent', '-1', '--format=%cI', '--', 'docs/player-data/compat.json'], { cwd, encoding: 'utf8' }).trim();
  return landed && new Date(landed) > new Date(generatedAt) ? landed : generatedAt;
}

export function assemble(compat, files, pinOf, wieHead) {
  const entries = files
    .map(([name, u]) => ({ id: name.replace(/\.json$/, ''), ...u, enginePin: u.enginePin ?? pinOf(name) }))
    .sort((a, b) => b.date.localeCompare(a.date) || b.id.localeCompare(a.id));
  const byTitle = new Map();
  for (const u of entries)
    for (const t of u.titles) // an all-titles update (titles: []) is news in updates.json, not a per-title row
      byTitle.set(t, [...(byTitle.get(t) ?? []), { date: u.date, enginePin: u.enginePin, summary_ko: u.summary_ko, kind: u.kind, pr: u.pr }]);
  return {
    compat: { ...compat, entries: sortEntries(compat.entries.map((x) => ({ ...x, changes: byTitle.get(x.sha256) ?? [] }))) },
    updates: { schema: 1, generatedAt: new Date().toISOString(), wieHead, entries },
  };
}

// What `build` ships, before validation. A function so the selftest runs the same wiring build does.
export function buildOutput(compat, files, cwd = ROOT) {
  const head = execFileSync('git', ['rev-parse', 'HEAD'], { cwd, encoding: 'utf8' }).trim();
  // An update with no explicit pin and no landing commit (shallow clone, or not on main yet)
  // is left out rather than shipped with a made-up pin.
  const pinOf = (name) => landedPin(join('docs/player-updates', name), cwd);
  compat = { ...compat, generatedAt: checkedAt(compat.generatedAt, cwd) };
  const out = assemble(compat, files, pinOf, head);
  const missing = out.updates.entries.filter((u) => !u.enginePin);
  for (const u of missing) console.log(`::warning::player-data: ${u.id} has no landing commit — left out of this build`);
  if (missing.length) Object.assign(out, assemble(compat, files.filter(([n]) => !missing.some((u) => `${u.id}.json` === n)), pinOf, head));
  return out;
}

function selftest() {
  const sha = 'a'.repeat(64);
  const good = {
    schema: 1,
    generatedAt: '2026-09-27',
    enginePin: 'b'.repeat(40),
    entries: [{ sha256: sha, contentKey: `zip:${'9'.repeat(32)}`, platform: 'KTF', model: null, title: 't', game: 't', variant: null, fileTitle: '[큰화]t', status: 'playable', axes: Object.fromEntries(AXES.map((a) => [a, 'ok'])), knownIssues_ko: [], changes: [] }],
  };
  const pair = [good.entries[0], { ...good.entries[0], sha256: 'c'.repeat(64) }].map((x) => ({ ...x, sameTitle: 'undetermined' }));
  const upd = { date: '2026-09-27', kind: 'fix', titles: [sha], summary_ko: '고쳤어요.', pr: 'https://github.com/Jun025/wie/pull/1' };
  const cases = [
    ['compat schema 2', { ...good, schema: 2 }, null],
    ['unknown status', { ...good, entries: [{ ...good.entries[0], status: 'boots' }] }, null],
    ['census axis value leaks through', { ...good, entries: [{ ...good.entries[0], axes: { ...good.entries[0].axes, boot: 'fail' } }] }, null],
    ['six-axis value on progress', { ...good, entries: [{ ...good.entries[0], axes: { ...good.entries[0].axes, progress: 'no' } }] }, null],
    ['unmeasured progress shipped as a value', { ...good, entries: [{ ...good.entries[0], axes: { ...good.entries[0].axes, progress: 'unknown' } }] }, null],
    ['limited row with no reason', { ...good, entries: [{ ...good.entries[0], status: 'limited' }] }, null],
    ['not-yet row with no reason', { ...good, entries: [{ ...good.entries[0], status: 'not-yet' }] }, null],
    ['locked with a kind the census does not give', { ...good, entries: [{ ...good.entries[0], status: 'not-yet', knownIssues_ko: ['잠겼어요.'], locked: 'locked' }] }, null],
    ['locked as a boolean', { ...good, entries: [{ ...good.entries[0], status: 'not-yet', knownIssues_ko: ['잠겼어요.'], locked: true }] }, null],
    ['locked on a row that runs', { ...good, entries: [{ ...good.entries[0], locked: 'drm' }] }, null],
    ['empty playTips_ko array', { ...good, entries: [{ ...good.entries[0], playTips_ko: [] }] }, null],
    ['playTips_ko with an empty line', { ...good, entries: [{ ...good.entries[0], playTips_ko: [''] }] }, null],
    ['playTips_ko as a string', { ...good, entries: [{ ...good.entries[0], playTips_ko: '키를 누르세요.' }] }, null],
    ['duplicate sha', { ...good, entries: [good.entries[0], good.entries[0]] }, null],
    ['short enginePin', { ...good, enginePin: 'abc' }, null],
    ['title keeps a bracket tag', { ...good, entries: [{ ...good.entries[0], title: '[큰화]t' }] }, null],
    ['title keeps a carrier label', { ...good, entries: [{ ...good.entries[0], title: 't kt' }] }, null],
    ['title keeps a file version', { ...good, entries: [{ ...good.entries[0], title: 't 01.00.05' }] }, null],
    ['title keeps an edit tag', { ...good, entries: [{ ...good.entries[0], title: 't 2억에디트1' }] }, null],
    ['same title twice on one platform', { ...good, entries: [good.entries[0], { ...good.entries[0], sha256: 'c'.repeat(64) }] }, null],
    ['title keeps an ordinal', { ...good, entries: [{ ...good.entries[0], title: 't (2)' }] }, null],
    ['one game spelled two ways', { ...good, entries: [good.entries[0], { ...good.entries[0], sha256: 'c'.repeat(64), platform: 'SKT', title: 'T', game: 'T' }] }, null],
    ['game dropped', { ...good, entries: [{ ...good.entries[0], game: undefined }] }, null],
    ['representative not first', { ...good, entries: [{ ...pair[0], status: 'not-yet', knownIssues_ko: ['멈춰요.'] }, pair[1]] }, null],
    ['same title, different-game verdict', { ...good, entries: pair.map((x) => ({ ...x, sameTitle: 'different-game' })) }, null],
    ['same title and variant twice', { ...good, entries: pair.map((x) => ({ ...x, variant: '작은화면' })) }, null],
    // A same-game verdict does not open the rule: relabelling the small-screen build «큰화면» next to the real one must fail.
    ['one label on two files of a same-game group', { ...good, entries: pair.map((x) => ({ ...x, sameTitle: 'same-game', variant: '큰화면' })) }, null],
    ['fileTitle dropped', { ...good, entries: [{ ...good.entries[0], fileTitle: undefined }] }, null],
    ['update: title not in compat', good, [['2026-09-27-x.json', { ...upd, titles: ['c'.repeat(64)] }]]],
    ['update: date differs from name', good, [['2026-09-26-x.json', upd]]],
    ['update: bad kind', good, [['2026-09-27-x.json', { ...upd, kind: 'misc' }]]],
    ['update: bad file name', good, [['x.json', upd]]],
    ['update: pr is not a wie PR', good, [['2026-09-27-x.json', { ...upd, pr: 'https://example.com/1' }]]],
    ['update: forbidden punctuation', good, [['2026-09-27-x.json', { ...upd, summary_ko: '위·아래 키' }]]],
    ['update: unknown key', good, [['2026-09-27-x.json', { ...upd, summary: '' }]]],
  ];
  const errs = (c, u) => [...validateCompat(c), ...validateUpdates(u ?? [], new Set((c.entries ?? []).map((x) => x.sha256)))];
  let bad = 0;
  if (errs(good, [['2026-09-27-x.json', upd]]).length) bad++, console.error('selftest: the good fixture is rejected');
  if (validateCompat({ ...good, entries: [{ ...good.entries[0], playTips_ko: ['확인 키로 시작해요.'] }] }).length) bad++, console.error('selftest: a row with playTips_ko is rejected');
  if (validateCompat({ ...good, entries: pair }).length) bad++, console.error('selftest: a judged same-title pair is rejected');
  for (const kind of LOCKS)
    if (validateCompat({ ...good, entries: [{ ...good.entries[0], status: 'not-yet', knownIssues_ko: ['잠겼어요.'], locked: kind }] }).length) bad++, console.error(`selftest: a not-yet row locked «${kind}» is rejected`);
  const re = retitle([{ ...pair[1], title: 'x 1.04', fileTitle: undefined }, { ...pair[0], status: 'limited', knownIssues_ko: ['멈춰요.'], title: 'x', fileTitle: undefined }]);
  if (re.map((x) => `${x.title}|${x.game}|${x.variant}|${x.sameTitle}|${x.sha256[0]}`).join(' ') !== 'x|x|1.04|undetermined|c x|x|null|undetermined|a')
    bad++, console.error(`selftest: retitle must keep the name, move the label to variant and put the representative first, got ${JSON.stringify(re)}`);
  const sp = retitle([
    { ...good.entries[0], title: 'kbo 야구-x', fileTitle: undefined },
    { ...good.entries[0], sha256: 'c'.repeat(64), platform: 'LGT', title: 'KBO야구 x', fileTitle: undefined },
    { ...good.entries[0], sha256: 'd'.repeat(64), platform: 'SKT', title: 'kbo야구x', fileTitle: undefined },
  ]);
  if (sp.some((x) => x.game !== 'KBO야구 x' || x.title !== x.game || x.sameTitle))
    bad++, console.error(`selftest: names equal under gameKey must share the representative spelling on every carrier, got ${JSON.stringify(sp.map((x) => x.game))}`);
  const hy = retitle([{ ...good.entries[0], title: 'a-b', fileTitle: undefined }, { ...good.entries[0], sha256: 'c'.repeat(64), platform: 'SKT', title: 'ab', fileTitle: undefined }]);
  if (hy.some((x) => x.game !== 'ab')) bad++, console.error(`selftest: with capitals and spaces equal the spelling with fewer hyphens wins, got ${JSON.stringify(hy.map((x) => x.game))}`);
  for (const [label, c, u] of cases) if (!errs(c, u).length) bad++, console.error(`selftest: NOT rejected — ${label}`);
  // runtimeAdjustments: derived from the ledger, never typed in; a ledger row needs its basis and a real compat row.
  const lrow = { line: 2, device: 'd', key: '9'.repeat(32), package: sha.slice(0, 12), platform: 'KTF', title: 't', kind: 'owner-file-bytes', changes: 'file-bytes', scope: 'zip', class: 'adopted', basis: 'PR #1' };
  const tsv = (rows) => [LEDGER_COLUMNS, ...rows.map((r) => LEDGER_COLUMNS.map((k) => r[k]))].map((r) => r.join('\t')).join('\n');
  const led = parseLedger(`# a comment\n${tsv([lrow, { ...lrow, key: 'k2', scope: 'any', kind: 'lock-lift' }])}\n`);
  if (led.rows.length !== 2 || validateLedger(led, good.entries).length) bad++, console.error(`selftest: the good ledger is rejected — ${validateLedger(led, good.entries)}`);
  const ledgerCases = [
    ['ledger row with no basis', tsv([{ ...lrow, basis: ' ' }])],
    ['ledger row for a file not in compat', tsv([{ ...lrow, package: 'f'.repeat(12) }])],
    ['ledger row with another title', tsv([{ ...lrow, title: 'u' }])],
    ['ledger row with an unknown kind', tsv([{ ...lrow, kind: 'patch' }])],
    ['ledger row with an unknown scope', tsv([{ ...lrow, scope: 'jar' }])],
    ['ledger row twice', tsv([lrow, lrow])],
    ['ledger row with spaces for tabs', tsv([lrow]).replace(/\t(?=KTF)/, '    ')],
    ['ledger with another header', tsv([lrow]).replace('device', 'table')],
    ['ledger jar key that is not the row\'s contentKey', tsv([{ ...lrow, key: '8'.repeat(32) }])],
  ];
  for (const [label, text] of ledgerCases) if (!validateLedger(parseLedger(text), good.entries).length) bad++, console.error(`selftest: NOT rejected — ${label}`);
  const adj = retitle([{ ...good.entries[0], runtimeAdjustments: ['display-size'] }, { ...good.entries[0], sha256: 'c'.repeat(64), title: 'u', runtimeAdjustments: ['lock-lift'] }], adjustmentsOf(led));
  if (JSON.stringify(adj.map((x) => x.runtimeAdjustments ?? null)) !== '[["lock-lift","owner-file-bytes"],null]')
    bad++, console.error(`selftest: runtimeAdjustments must be the ledger's kinds in vocabulary order, and absent off the ledger — got ${JSON.stringify(adj.map((x) => x.runtimeAdjustments ?? null))}`);
  for (const [label, v] of [['empty runtimeAdjustments', []], ['unknown runtimeAdjustments kind', ['patch']], ['runtimeAdjustments kind twice', ['lock-lift', 'lock-lift']], ['runtimeAdjustments as a string', 'lock-lift']])
    if (!validateCompat({ ...good, entries: [{ ...good.entries[0], runtimeAdjustments: v }] }).length) bad++, console.error(`selftest: NOT rejected — ${label}`);
  // contentKey: a shape, on every committed row, and the group counts the OK line prints.
  for (const [label, v] of [['contentKey without its container', '9'.repeat(32)], ['contentKey in capitals', `zip:${'A'.repeat(32)}`], ['contentKey of a whole-file sha256', `zip:${sha}`], ['empty contentKey', '']])
    if (!validateCompat({ ...good, entries: [{ ...good.entries[0], contentKey: v }] }).length) bad++, console.error(`selftest: NOT rejected — ${label}`);
  if (validateCompat({ ...good, entries: [{ ...good.entries[0], contentKey: null }] }).length || missingContentKeys([{ ...good.entries[0], contentKey: null }]).length)
    bad++, console.error('selftest: a row whose file holds no jar (contentKey null) is rejected');
  const { contentKey: _, ...unkeyed } = good.entries[0];
  if (missingContentKeys(good.entries).length || !missingContentKeys([unkeyed]).length) bad++, console.error('selftest: a row with no contentKey must be reported, and a keyed one must not');
  const groups = contentKeyGroups([...pair, { ...pair[0], sha256: 'd'.repeat(64), contentKey: `zip:${'7'.repeat(32)}` }, { ...pair[0], sha256: 'e'.repeat(64), contentKey: null }]);
  if (groups.distinct !== 2 || groups.shared.length !== 1 || groups.split.length !== 0 || contentKeyGroups([pair[0], { ...pair[1], status: 'limited' }]).split.length !== 1)
    bad++, console.error(`selftest: contentKeyGroups must count keys, shared keys and shared keys with differing status, got ${JSON.stringify(groups)}`);
  if (fromCensus({ ...good, entries: [{ ...good.entries[0], axes: { ...good.entries[0].axes, render: 'uniform', speed: 'n/a' } }] }).entries[0].axes.render !== 'no')
    bad++, console.error('selftest: census uniform must map to no');
  if (fromCensus({ ...good, entries: [{ ...good.entries[0], axes: { ...good.entries[0].axes, longplay: 'short' } }] }).entries[0].axes.longplay !== 'unknown')
    bad++, console.error('selftest: census short (the long run ended early) must map to unknown');
  {
    const row = (ch, extra = {}) => ({ ...good.entries[0], sha256: ch.repeat(64), ...extra });
    const page = { ...good, entries: [row('a', { axes: { ...good.entries[0].axes, progress: 'ok' }, playTips_ko: ['tip'], changes: [] }), row('c', { title: 'u', game: 'u', fileTitle: 'u' })] };
    const censusRow = (ch, axes, extra = {}) => ({ sha256: ch.repeat(64), status: 'limited', axes: { ...Object.fromEntries(AXES.map((a) => [a, 'ok'])), progress: 'n/a', ...axes }, knownIssues_ko: ['문장'], ...extra });
    const m = mergeCensusRows(page, { entries: [censusRow('a', { longplay: 'short', speed: 'n/a' })] }).entries;
    const refused = (c) => {
      try {
        mergeCensusRows(page, c);
        return false;
      } catch {
        return true;
      }
    };
    const rowCases = [
      ['an early end lands as unknown, with the census status and sentence', m[0].axes.longplay === 'unknown' && m[0].status === 'limited' && m[0].knownIssues_ko[0] === '문장'],
      ['an axis the run did not read keeps the committed value', m[0].axes.speed === 'ok' && m[0].axes.progress === 'ok'],
      ['what a census does not make is kept', m[0].contentKey === page.entries[0].contentKey && m[0].fileTitle === page.entries[0].fileTitle],
      ['tips the census no longer gives are dropped, key order kept', !('playTips_ko' in m[0]) && Object.keys(m[0]).join() === Object.keys(page.entries[0]).filter((k) => k !== 'playTips_ko').join()],
      ['tips land after the issue lines', Object.keys(mergeCensusRows(page, { entries: [censusRow('c', {}, { status: 'playable', playTips_ko: ['t'] })] }).entries[1]).join().includes('knownIssues_ko,playTips_ko')],
      ['a lock the census finds lands after status, and passes import whole', Object.keys(mergeCensusRows(page, { entries: [censusRow('c', { longplay: 'n/a' }, { status: 'not-yet', locked: 'drm' })] }).entries[1]).join().includes('status,locked,axes') && fromCensus({ ...good, entries: [{ ...good.entries[0], status: 'not-yet', knownIssues_ko: ['잠겼어요.'], locked: 'drm' }] }).entries[0].locked === 'drm'],
      ['a lock the census no longer finds is dropped', !('locked' in mergeCensusRows({ ...page, entries: [{ ...page.entries[0], status: 'not-yet', locked: 'phone' }, page.entries[1]] }, { entries: [censusRow('a', { longplay: 'short' })] }).entries[0])],
      ['a row the file does not list is untouched', JSON.stringify(m[1]) === JSON.stringify(page.entries[1])],
      ['a row the page does not have is refused', refused({ entries: [censusRow('d', { longplay: 'short' })] })],
      ['a row with no long run is refused', refused({ entries: [censusRow('a', { longplay: 'n/a' })] })],
      ['a merged page still validates', validateCompat({ ...page, entries: m }).length === 0],
    ];
    for (const [name, ok] of rowCases) if (!ok) bad++, console.error(`selftest: import-rows — ${name}`);
  }
  let counted = 0;
  const top = (c) => JSON.stringify({ ...c, entries: 0 }); // the list without its rows
  // add-rows: made-up drafts against a made-up page (a lone KTF row, a lone SKT row, an LGT pair told apart by screen size).
  const draft = (ch, fileTitle, extra = {}) => ({ ...good.entries[0], sha256: ch.repeat(64), contentKey: `zip:${ch.repeat(32)}`, title: fileTitle, game: fileTitle, fileTitle, ...extra });
  const addPage = { ...good, entries: retitle([draft('a', 'Star Run'), draft('c', 'KBO 야구', { platform: 'SKT' }), draft('d', 'Twin [큰화면]', { platform: 'LGT' }), draft('e', 'Twin [작은화면]', { platform: 'LGT' })]) };
  {
    const add = (drafts, o) => {
      try {
        return addRows(addPage, drafts, o).entries;
      } catch (err) {
        return err.message;
      }
    };
    const row = (out, ch) => (Array.isArray(out) ? out.find((x) => x.sha256[0] === ch) : undefined);
    const kept = (out, but = []) => Array.isArray(out) && addPage.entries.every((x) => JSON.stringify(row(out, x.sha256[0]), (k, v) => (but.includes(k) ? undefined : v)) === JSON.stringify(x, (k, v) => (but.includes(k) ? undefined : v)));
    const refused = (out, re) => typeof out === 'string' && re.test(out);
    const one = add([draft('1', 'New Game [1.0]')]);
    const two = add([draft('1', 'New Game'), draft('2', 'Zeta', { platform: 'J2ME', status: 'limited', knownIssues_ko: ['멈춰요.'] })]);
    const cross = add([draft('1', 'kbo야구')]);
    const third = add([draft('1', 'Twin 1.2', { platform: 'LGT' })]);
    const joined = add([draft('1', 'Star Run 2.0')], { regroup: true });
    const named = add([draft('1', 'Real Name', { title: 'Twin', game: 'KBO 야구', variant: '큰화면' })]);
    const holds = (name, cp, o) => refused(add([draft('1', name)], o), new RegExp(`holds U\\+${cp} `));
    const addCases = [
      ['one draft lands as one row: named from fileTitle, in a list row\'s key order, and the page still validates', Array.isArray(one) && one.length === 5 && row(one, '1').title === 'New Game' && row(one, '1').fileTitle === 'New Game [1.0]' && row(one, '1').variant === null && Object.keys(row(one, '1')).join() === ROW_KEYS.join() && validateCompat({ ...addPage, entries: one }).length === 0],
      ['the listed rows are byte for byte what they were', kept(one) && kept(two) && kept(cross) && kept(third)],
      ['nothing of the list but its rows moves: generatedAt and enginePin are the committed ones', top(addRows(addPage, [draft('1', 'New Game')])) === top(addPage)],
      ['several drafts land together, in the order retitle() gives', Array.isArray(two) && two.length === 6 && row(two, '2').status === 'limited' && JSON.stringify(retitle(two)) === JSON.stringify(two)],
      ['a file the list already holds is refused', refused(add([draft('a', 'Other Name')]), /^a{12}: already a row/)],
      ['… and takes the whole batch with it', refused(add([draft('1', 'New Game'), draft('a', 'Star Run')]), /already a row/)],
      ['a draft given twice is refused', refused(add([draft('1', 'New Game'), draft('1', 'New Game')]), /given twice/)],
      ['a draft of a listed game on another carrier takes the listed spelling', row(cross, '1')?.title === 'KBO 야구' && row(cross, '1').game === 'KBO 야구' && row(cross, '1').fileTitle === 'kbo야구' && !('sameTitle' in row(cross, '1'))],
      ['a draft whose spelling would rename a listed game is refused, with --regroup too', [undefined, { regroup: true }].every((o) => refused(add([draft('1', 'KBO 야 구')], o), /^c{12} SKT "KBO 야구": this listed row would change in title · game/))],
      ['a draft that joins a listed group without moving it lands with the group\'s verdict and its own label', row(third, '1')?.sameTitle === 'undetermined' && row(third, '1').variant === '1.2' && row(third, '1').title === 'Twin'],
      ['a draft that would put a verdict on a lone listed row is refused', refused(add([draft('1', 'Star Run [2.0]')]), /^a{12} KTF "Star Run": this listed row would change in sameTitle — .*--regroup/)],
      ['a draft that would take a listed row\'s label away is refused', refused(add([draft('1', 'Twin [큰화면]', { platform: 'LGT' })]), /^d{12} LGT "Twin": this listed row would change in variant/)],
      ['--regroup lets it in: both rows carry the verdict, and nothing else of the listed row moved', row(joined, '1')?.sameTitle === 'undetermined' && row(joined, 'a').sameTitle === 'undetermined' && row(joined, '1').variant === '2.0' && kept(joined, GROUP_KEYS) && !kept(joined)],
      ['one draft the checker refuses takes the batch with it, named by its sha12', refused(add([draft('1', 'New Game'), draft('2', 'Zeta', { status: 'boots' })]), /^2{12}: status not in/)],
      ['a limited draft with no sentence is refused by the list\'s own rule', refused(add([draft('1', 'New Game', { status: 'limited' })]), /needs at least one knownIssues_ko/)],
      ['a draft with no contentKey, or a typed one, is refused', refused(add([draft('1', 'New Game', { contentKey: undefined })]), /contentKey must be/) && refused(add([draft('1', 'New Game', { contentKey: 'zip:1' })]), /contentKey must be/)],
      ['a key a draft row does not carry is refused', ['runtimeAdjustments', 'sameTitle', 'locked', 'playTips_ko', 'note'].every((k) => refused(add([draft('1', 'New Game', { [k]: ['lock-lift'] })]), /keys a draft row does not carry/))],
      ['a draft with a history is refused', refused(add([draft('1', 'New Game', { changes: [{ date: '2026-12-26', enginePin: null, summary_ko: '돼요.' }] })]), /changes must be \[\]/)],
      ['what is no row is refused, not thrown on', [null, [], 'x', { ...draft('1', 'New Game'), sha256: 'xyz' }, { ...draft('1', 'New Game'), sha256: ['1'.repeat(64)] }].every((d) => refused(add([d]), /^draft 1: /)) && ['PSP', undefined, 7].every((v) => refused(add([draft('1', 'New Game', { platform: v })]), /^1{12}: platform not in/))],
      ['the same body as a listed row under another name is refused', refused(add([draft('1', 'Other Name', { contentKey: `zip:${'a'.repeat(32)}` })]), /^1{12}: the same body \(contentKey\) as a{12} "Star Run", under another name "Other Name"/)],
      ['… and under the listed name it is that game\'s other file', row(add([draft('1', 'Star Run [2.0]', { contentKey: `zip:${'a'.repeat(32)}` })], { regroup: true }), '1')?.game === 'Star Run'],
      // The name: text out of an uploaded file. Taken as it is, or refused — never cleaned up.
      ['the draft\'s own title, game and variant are not read', row(named, '1')?.title === 'Real Name' && row(named, '1').game === 'Real Name' && row(named, '1').variant === null && kept(named)],
      ['a name of 40 characters and a Korean name land', row(add([draft('1', 'x'.repeat(NAME_MAX))]), '1')?.title === 'x'.repeat(NAME_MAX) && row(add([draft('1', '한글 게임 2')]), '1')?.title === '한글 게임 2'],
      ['a name of 41 characters is refused, counted in code points', refused(add([draft('1', '가'.repeat(NAME_MAX + 1))]), /fileTitle is 41 characters, over 40/) && row(add([draft('1', '😀'.repeat(NAME_MAX))]), '1') !== undefined],
      ['no name is refused: empty, spaces, not text, missing', ['', '   ', 7, null, undefined].every((t) => refused(add([draft('1', 'x', { fileTitle: t })]), /the file names nothing|fileTitle is not text/))],
      ['a name that is only file markers is refused', refused(add([draft('1', '[1]')]), /nothing is left of fileTitle/) && refused(add([draft('1', 'ktf 1.0')]), /nothing is left of fileTitle/)],
      ['control characters are refused and named by code point', refused(add([draft('1', 'a\u0000b')]), /holds U\+0000 /) && refused(add([draft('1', 'a\tb')]), /holds U\+0009 /) && refused(add([draft('1', 'a\u001b[31mb')]), /holds U\+001B /) && refused(add([draft('1', 'a\u0085b')]), /holds U\+0085 /)],
      ['bidi overrides and zero-width characters are refused', refused(add([draft('1', 'abc\u202Edef')]), /holds U\+202E /) && refused(add([draft('1', 'a\u200Bb')]), /holds U\+200B /) && refused(add([draft('1', '\uFEFFab')]), /holds U\+FEFF /)],
      ['a failed decode, a line separator and a lone surrogate are refused', refused(add([draft('1', 'a\uFFFDb')]), /holds U\+FFFD /) && refused(add([draft('1', 'a\u2028b')]), /holds U\+2028 /) && refused(add([draft('1', 'a\uD800b')]), /holds U\+D800 /)],
      ['a name that is one invisible letter or mark is refused', [['\u3164', '3164'], ['\u115F', '115F'], ['\u1160', '1160'], ['\uFFA0', 'FFA0'], ['\u034F', '034F']].every(([t, cp]) => holds(t, cp))],
      ['blank braille is refused, alone and inside a name', holds('\u2800', '2800') && holds('a\u2800b', '2800')],
      ['an invisible character inside or at the end of a name is refused', holds('a\uFE0Fb', 'FE0F') && holds('a\u{E0100}b', 'E0100') && holds('a\u180Bb', '180B') && holds('a\u17B4b', '17B4') && holds('ab\u3164', '3164')],
      ['a listed name with an invisible character at its end is not another game, with --regroup too', [undefined, { regroup: true }].every((o) => holds('Star Run\u3164', '3164', o))],
      ['a name with < or > is refused', holds('a<b', '003C') && holds('a>b', '003E') && holds('</script><script src=//a.bc></script>', '003C')],
      ['spaces are refused where a name has none: at an end, doubled, not U+0020', [' ab', 'ab ', 'a  b', 'a\u00A0b', 'a\u3000b'].every((t) => refused(add([draft('1', t)]), /fileTitle has spaces/))],
    ];
    for (const [name, ok] of addCases) if (!ok) bad++, console.error(`selftest: add-rows — ${name}`);
    counted += addCases.length;
  }
  const withProgress = (v) => fromCensus({ ...good, entries: [{ ...good.entries[0], axes: { ...good.entries[0].axes, ...v } }] }).entries[0].axes;
  if (
    withProgress({ progress: 'stuck' }).progress !== 'stuck' ||
    withProgress({ progress: 'error' }).progress !== 'stuck' ||
    'progress' in withProgress({}) ||
    'progress' in withProgress({ progress: 'n/a' })
  )
    bad++, console.error('selftest: progress ships stuck/error as «stuck» (the shell hides «no»), and n/a as no key');
  const { compat } = assemble(good, [['2026-09-27-x.json', upd]], () => 'd'.repeat(40), 'e'.repeat(40));
  if (compat.entries[0].changes[0]?.summary_ko !== upd.summary_ko) bad++, console.error('selftest: an update must reach the title it names');
  const shipped = { ...compat, entries: [{ ...compat.entries[0], changes: [{ ...compat.entries[0].changes[0], enginePin: '+}' }] }] };
  if (!validateCompat(shipped).length) bad++, console.error('selftest: NOT rejected — shipped change with enginePin «+}»');
  const built = { wieHead: 'e'.repeat(40), entries: [{ id: '2026-09-27-x', ...upd, enginePin: '+}' }] };
  if (!validateBuiltUpdates(built).length) bad++, console.error('selftest: NOT rejected — built update with enginePin «+}»');
  if (validateBuiltUpdates({ ...built, entries: [{ ...built.entries[0], enginePin: 'd'.repeat(40) }] }).length) bad++, console.error('selftest: a good built update is rejected');
  // landedPin against a real repo where a merge commit adds the file (the 2026-09-29 «+}» case).
  const repo = mkdtempSync(join(tmpdir(), 'player-data-'));
  try {
    const git = (...a) => execFileSync('git', ['-c', 'user.name=t', '-c', 'user.email=t@t', ...a], { cwd: repo, encoding: 'utf8' }).trim();
    git('init', '-q', '-b', 'main');
    git('commit', '-q', '--allow-empty', '-m', 'root');
    git('checkout', '-q', '-b', 'pr');
    writeFileSync(join(repo, 'u.json'), '{\n  "a": 1\n}\n');
    git('add', 'u.json');
    git('commit', '-q', '-m', 'add');
    git('checkout', '-q', 'main');
    git('merge', '-q', '--no-ff', '-m', 'land', 'pr');
    const pin = landedPin('u.json', repo);
    if (pin !== git('rev-parse', 'HEAD')) bad++, console.error(`selftest: landedPin must be the merge commit, got ${JSON.stringify(pin)}`);
    // checkedAt: a row edit made on a branch and merged --no-ff moves «마지막 확인» to the MERGE time
    // (--first-parent; without it git follows the branch and picks the earlier branch commit); a later
    // landing that does not touch compat.json does not; a census newer than every landing wins;
    // build ships it; a shallow clone keeps the census time.
    const at = (d, ...a) => execFileSync('git', ['-c', 'user.name=t', '-c', 'user.email=t@t', ...a], { cwd: repo, env: { ...process.env, GIT_COMMITTER_DATE: d } });
    mkdirSync(join(repo, 'docs/player-data'), { recursive: true });
    writeFileSync(join(repo, 'docs/player-data/compat.json'), '{"generatedAt":"2026-10-04T01:26:49.632Z"}\n');
    at('2026-10-04T12:00:00+09:00', 'add', '-A');
    at('2026-10-04T12:00:00+09:00', 'commit', '-q', '-m', 'census');
    git('checkout', '-q', '-b', 'rows');
    writeFileSync(join(repo, 'docs/player-data/compat.json'), '{"generatedAt":"2026-10-04T01:26:49.632Z","row":1}\n');
    at('2026-10-06T09:00:00+09:00', 'commit', '-q', '-am', 'row edit');
    git('checkout', '-q', 'main');
    at('2026-10-08T21:00:46+09:00', 'merge', '-q', '--no-ff', '-m', 'land rows', 'rows');
    at('2026-10-09T09:00:00+09:00', 'commit', '-q', '--allow-empty', '-m', 'unrelated');
    const c1 = checkedAt('2026-10-04T01:26:49.632Z', repo);
    if (c1.slice(0, 10) !== '2026-10-08') bad++, console.error(`selftest: checkedAt must follow the last compat.json landing (2026-10-08 merge), got ${c1}`);
    const c2 = checkedAt('2026-10-10T00:00:00.000Z', repo);
    if (c2 !== '2026-10-10T00:00:00.000Z') bad++, console.error(`selftest: checkedAt must keep a census newer than every landing, got ${c2}`);
    const b = buildOutput({ ...good, generatedAt: '2026-10-04T01:26:49.632Z' }, [], repo).compat.generatedAt;
    if (b.slice(0, 10) !== '2026-10-08') bad++, console.error(`selftest: build must ship checkedAt as generatedAt (2026-10-08), got ${b}`);
    const shallow = join(repo, 'shallow');
    git('clone', '-q', '--depth', '1', pathToFileURL(repo).href, shallow);
    const c3 = checkedAt('2026-10-04T01:26:49.632Z', shallow);
    if (c3 !== '2026-10-04T01:26:49.632Z') bad++, console.error(`selftest: a shallow clone must keep the census time, got ${c3}`);
    // Run through a symlink, the script must still run: an unknown command is rc=2, not a silent rc=0.
    symlinkSync(fileURLToPath(import.meta.url), join(repo, 'link.mjs'));
    const viaLink = spawnSync(process.execPath, [join(repo, 'link.mjs'), 'no-such-command']).status;
    if (viaLink !== 2) bad++, console.error(`selftest: called through a symlink the script must still run (usage rc=2), got rc=${viaLink}`);
    // add-rows as a command, on a copy of this script beside a made-up page: the file is written once, after every check.
    const cli = join(repo, 'cli');
    for (const d of ['scripts', 'docs/player-data', 'docs/contracts']) mkdirSync(join(cli, d), { recursive: true });
    copyFileSync(fileURLToPath(import.meta.url), join(cli, 'scripts/player-data.mjs'));
    copyFileSync(LEDGER, join(cli, 'docs/contracts/runtime-adjustments.tsv'));
    const page = join(cli, 'docs/player-data/compat.json');
    writeFileSync(page, JSON.stringify(addPage, null, 1) + '\n');
    const file = (name, d) => (writeFileSync(join(cli, name), typeof d === 'string' ? d : JSON.stringify(d)), join(cli, name));
    const run = (...a) => spawnSync(process.execPath, [join(cli, 'scripts/player-data.mjs'), 'add-rows', ...a], { encoding: 'utf8' });
    const was = readFileSync(page, 'utf8');
    const [d1, d2, dBad, dTwin] = [file('1.json', draft('1', 'New Game')), file('2.json', draft('2', 'Zeta')), file('bad.json', draft('3', 'a\u202Eb')), file('twin.json', draft('4', 'Star Run [2.0]'))];
    const refusals = [run(d1, dBad), run(d1, file('torn.json', '{"sha256":')), run(d1, join(cli, 'none.json')), run(d1, dTwin), run('--regrup', d1)];
    const cliCases = [
      ['a batch with one refused draft, a torn file, a missing file, a group it may not move or a mistyped flag is rc 1 and writes nothing', refusals.every((r) => r.status === 1 && /^add-rows refused, nothing written:/.test(r.stderr)) && readFileSync(page, 'utf8') === was],
      ['no draft at all is a usage error', run().status === 2 && run('--regroup').status === 2 && readFileSync(page, 'utf8') === was],
      ['two drafts land, and every listed row is in the file as it was', run(d1, d2).status === 0 && JSON.parse(readFileSync(page, 'utf8')).entries.length === 6 && addPage.entries.every((x) => readFileSync(page, 'utf8').includes(JSON.stringify(x, null, 1).replace(/^/gm, '  ')))],
      ['… and the file\'s generatedAt and enginePin are the committed ones', top(JSON.parse(readFileSync(page, 'utf8'))) === top(addPage)],
      ['the same drafts again are refused, and the file stays', run(d1, d2).status === 1 && JSON.parse(readFileSync(page, 'utf8')).entries.length === 6],
      ['--regroup reaches the command, and says which listed row it regrouped', /1 rows added \(4{12}=playable KTF "Star Run"\) · 1 listed rows regrouped \(a{12}\)/.test(run('--regroup', dTwin).stdout)],
      ['what it wrote passes the checker of the same copy', spawnSync(process.execPath, [join(cli, 'scripts/player-data.mjs'), 'normalize']).status === 0 && JSON.parse(readFileSync(page, 'utf8')).entries.length === 7 && validateCompat(JSON.parse(readFileSync(page, 'utf8'))).length === 0],
    ];
    for (const [name, ok] of cliCases) if (!ok) bad++, console.error(`selftest: add-rows command — ${name}`);
    counted += cliCases.length;
    // The write, cut short: under a file-size limit of one block the process ends inside the write (killed, or EFBIG).
    // The draft and the census are good ones — the same call lands once the limit is off — so what failed is the write.
    const script = join(cli, 'scripts/player-data.mjs');
    const cut = (...a) => spawnSync('sh', ['-c', 'ulimit -f 1 && exec "$@"', 'sh', process.execPath, script, ...a], { encoding: 'utf8' });
    const [d5, none] = [file('5.json', draft('5', 'Fifth')), file('census.json', { entries: [] })];
    const cutShort = (...a) => {
      const was = readFileSync(page, 'utf8');
      const r = cut(...a);
      return r.status !== 0 && !/refused/.test(r.stderr) && readFileSync(page, 'utf8') === was;
    };
    const cutCases = [
      ['add-rows cut short inside its write leaves the list as it was', cutShort('add-rows', d5)],
      ['… and the same draft lands once the limit is off', run(d5).status === 0 && JSON.parse(readFileSync(page, 'utf8')).entries.length === 8],
      ['import-rows cut short inside its write leaves the list as it was', cutShort('import-rows', none)],
      ['… and the same census is read once the limit is off', spawnSync(process.execPath, [script, 'import-rows', none]).status === 0],
    ];
    for (const [name, ok] of cutCases) if (!ok) bad++, console.error(`selftest: the list's write — ${name}`);
    counted += cutCases.length;
  } finally {
    rmSync(repo, { recursive: true, force: true });
  }
  if (bad) process.exit(1);
  console.log(`player-data selftest: ${cases.length + ledgerCases.length + 4 + 15 + 7 + 11 + counted} rules each reject their mutation`);
}

const [cmd, ...args] = process.argv.slice(2);
// Real paths on both sides: called through a symlinked path (macOS /var -> /private/var) the two
// spellings differed, and the script printed nothing and exited 0 — a check that looked green.
const isMain = () => {
  try {
    return realpathSync(process.argv[1]) === realpathSync(fileURLToPath(import.meta.url));
  } catch {
    return false;
  }
};
if (!isMain());
else if (cmd === '--selftest') selftest();
else if (cmd === 'import') {
  const c = fromCensus(JSON.parse(readFileSync(args[0], 'utf8')));
  const e = validateCompat(c);
  if (e.length) {
    console.error(`import refused — ${e.length} violations, nothing written:\n  ${e.slice(0, 20).join('\n  ')}`);
    process.exit(1);
  }
  mkdirSync(join(ROOT, 'docs/player-data'), { recursive: true });
  writeFileSync(COMPAT, JSON.stringify(c, null, 1) + '\n');
  console.log(`imported ${c.entries.length} titles (pin ${c.enginePin.slice(0, 8)}) -> docs/player-data/compat.json`);
} else if (cmd === 'import-rows') {
  const compat = JSON.parse(readFileSync(COMPAT, 'utf8'));
  const census = JSON.parse(readFileSync(args[0], 'utf8'));
  let c;
  try {
    c = mergeCensusRows(compat, census);
  } catch (err) {
    console.error(`import-rows refused, nothing written:\n  ${err.message}`);
    process.exit(1);
  }
  // A row that went down may no longer be its group's representative: the same re-derivation `normalize` does.
  c = { ...c, entries: retitle(c.entries) };
  const e = validateCompat(c);
  if (e.length) {
    console.error(`import-rows refused — ${e.length} violations, nothing written:\n  ${e.slice(0, 20).join('\n  ')}`);
    process.exit(1);
  }
  const before = new Map(compat.entries.map((x) => [x.sha256, JSON.stringify(x)]));
  const moved = c.entries.filter((x) => JSON.stringify(x) !== before.get(x.sha256));
  writeCompat(c);
  console.log(`import-rows: ${census.entries.length} rows read · ${moved.length} changed${moved.length ? ` (${moved.map((x) => `${x.sha256.slice(0, 12)}=${x.status}`).join(' ')})` : ''} -> docs/player-data/compat.json`);
} else if (cmd === 'add-rows') {
  const files = args.filter((a) => a !== '--regroup');
  if (!files.length) {
    console.error('usage: player-data.mjs add-rows [--regroup] <compat-row.json>...');
    process.exit(2);
  }
  const compat = JSON.parse(readFileSync(COMPAT, 'utf8'));
  let c;
  try {
    const drafts = files.map((f) => {
      try {
        return JSON.parse(readFileSync(f, 'utf8'));
      } catch {
        throw new Error(`${f}: unreadable, or not JSON`); // the parser's own message quotes the text
      }
    });
    c = addRows(compat, drafts, { regroup: args.includes('--regroup') });
  } catch (err) {
    console.error(`add-rows refused, nothing written:\n  ${err.message}`);
    process.exit(1);
  }
  const before = new Map(compat.entries.map((x) => [x.sha256, JSON.stringify(x)]));
  const added = c.entries.filter((x) => !before.has(x.sha256));
  const regrouped = c.entries.filter((x) => before.has(x.sha256) && JSON.stringify(x) !== before.get(x.sha256));
  writeCompat(c);
  console.log(`add-rows: ${added.length} rows added (${added.map((x) => `${x.sha256.slice(0, 12)}=${x.status} ${x.platform} ${JSON.stringify(x.title)}`).join(' · ')})${regrouped.length ? ` · ${regrouped.length} listed rows regrouped (${regrouped.map((x) => x.sha256.slice(0, 12)).join(' ')})` : ''} -> docs/player-data/compat.json`);
  console.log('next: node scripts/content-key.mjs write, then check (docs/contracts/featurephone-public-data.md §4)');
} else if (cmd === 'normalize') {
  // Re-derives title/game/variant/sameTitle from fileTitle and puts each group's representative first.
  const c = JSON.parse(readFileSync(COMPAT, 'utf8'));
  writeFileSync(COMPAT, JSON.stringify({ ...c, entries: retitle(c.entries) }, null, 1) + '\n');
  console.log(`normalized ${c.entries.length} titles -> docs/player-data/compat.json`);
} else if (!cmd || cmd === 'build') {
  const compat = JSON.parse(readFileSync(COMPAT, 'utf8'));
  const files = readUpdates();
  const ledger = readLedger();
  const e = [...validateCompat(compat), ...missingContentKeys(compat.entries), ...validateUpdates(files, new Set(compat.entries.map((x) => x.sha256))), ...validateLedger(ledger, compat.entries)];
  // The committed names and runtimeAdjustments are what retitle() derives, row for row — a hand edit, a naming rule
  // changed without `normalize`, or a ledger row added without it, shows here.
  const drift = e.length ? -1 : retitle(compat.entries, adjustmentsOf(ledger)).findIndex((x, i) => JSON.stringify(x) !== JSON.stringify(compat.entries[i]));
  if (drift >= 0) e.push(`compat.entries[${drift}]: differs from what retitle() derives (title/game/variant/sameTitle, order, runtimeAdjustments from the ledger) — \`node scripts/player-data.mjs normalize\``);
  if (e.length) {
    console.error(`player-data: ${e.length} violations (docs/contracts/featurephone-public-data.md):\n  ${e.join('\n  ')}`);
    process.exit(1);
  }
  const count = (k) => JSON.stringify(compat.entries.reduce((m, x) => ((m[x[k]] = (m[x[k]] ?? 0) + 1), m), {}));
  const adjusted = compat.entries.filter((x) => x.runtimeAdjustments);
  console.log(`player-data OK — ${compat.entries.length} titles · status ${count('status')} · platform ${count('platform')} · ${files.length} updates · runtimeAdjustments on ${adjusted.length} rows (ledger ${ledger.rows.length} rows)`);
  // A key shared by rows of differing status cannot hand a status to a file known only by its key — list them (§1).
  const keys = contentKeyGroups(compat.entries);
  const sha12s = (g) => g.map((x) => `${x.sha256.slice(0, 12)}=${x.status}`).join('/');
  console.log(`contentKey — ${keys.distinct} distinct on ${compat.entries.filter((x) => x.contentKey).length} rows · ${keys.shared.length} shared by ${keys.shared.flat().length} rows · ${keys.split.length} shared with differing status${keys.split.length ? `: ${keys.split.map(sha12s).join(' · ')}` : ''}`);
  if (cmd === 'build') {
    const oi = args.indexOf('--out');
    if (oi < 0) process.exit(2);
    const out = buildOutput(compat, files);
    // Ship nothing the shell would refuse: it drops the whole file on one violation.
    const shipErr = [...validateCompat(out.compat), ...validateBuiltUpdates(out.updates)];
    if (shipErr.length) {
      console.error(`player-data build: ${shipErr.length} violations in the built output, nothing written:\n  ${shipErr.slice(0, 20).join('\n  ')}`);
      process.exit(1);
    }
    mkdirSync(args[oi + 1], { recursive: true });
    writeFileSync(join(args[oi + 1], 'compat.json'), JSON.stringify(out.compat) + '\n');
    writeFileSync(join(args[oi + 1], 'updates.json'), JSON.stringify(out.updates) + '\n');
    console.log(`built -> ${args[oi + 1]}/{compat,updates}.json (${out.updates.entries.length} updates)`);
  }
} else {
  console.error('usage: player-data.mjs [--selftest | import <census compat.json> | import-rows <census compat.json> | add-rows [--regroup] <compat-row.json>... | normalize | build --out <dir>]');
  process.exit(2);
}
