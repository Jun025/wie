#!/usr/bin/env bash
# Weekly regression watch: measure the current origin/main on every title and report only the rows
# that went DOWN against the shipped support page (docs/player-data/compat.json). Local only — the
# corpus is git-ignored game bytes (Constraint 9), so no CI can run this.
#   bash scripts/regression-census.sh           (no arguments; the ops launchd job runs exactly this)
#   bash scripts/regression-census.sh selftest  the comparison against two fake compats (regression-diff.mjs), then this
#                                               driver over its rounds in a sandbox (a stand-in census, never the real ledger)
#
# 1. host-load-guard --status --recovered ≠ 0 → the round waits: it looks again every WIE_REGRESSION_GUARD_EVERY (10 min)
#    and goes on once the host has recovered. No look is later than WIE_REGRESSION_GUARD_WAIT (90 min) after the round's
#    start: still busy then → one «skipped» ledger line, rc 0. The planned-reboot drain opening while it waits ends the
#    wait at once (SKIPPED reason=uptime-drain). Nothing is held and no ledger line is written while it waits («The wait», at the loop).
# 2. release wie_validate (and wie_identify, which names the intake links) from origin/main in its own worktree (build-slot, short pool), copied into the round;
#    the census tools below run from that worktree at the same pin, or the round stops (INCOMPLETE stage=tool-pin).
# 3. probes A·B on every title; then the 600 s long run on the guards (2 + live LGT 5), on the rows whose
#    probe axes moved since the previous round (the shipped compat when there is none), on the rows the
#    previous round put in its clock note (below), and on the candidates its pair did not get to read.
# 4. regression-diff.mjs: DOWN rows are candidates; candidates are read once more (the pair) on wie_validate's emulated
#    clock — the same frames whatever the host load — by this round's binary and, at the same moment, by the previous
#    round's. A row DOWN again by this one and not by that one is a «suspect»; not DOWN by this one is closed as the
#    host's («부하 탓으로 닫음», counted — that clock does not see a fault only real time shows); DOWN by both is «앞
#    회차부터» (named apart) only when the previous round raised that row itself ($P/pair.verdicts), else a suspect too. No
#    previous binary, or one from before that clock: this one alone against the shipped page, and the round file says
#    «앞 판과 견주지 못했다». A candidate the pair did not get to read — the round's limit, a run's kill timer — is
#    «못 잰 행», named in the ledger line, and the round goes on to its file; when only its long run was cut, its probe
#    axes are judged all the same (a dead input both probes read is that week's suspect). A pair that judged no row of
#    them ends the round INCOMPLETE stage=pair, not CLEAR. UP rows are a note. compat is not written. (Its header «The pair».)
# 5. play progress: the rows that have a script, WIE_REGRESSION_PROGRESS_ROWS of them a round in turn, each against its
#    own last record ($ROOT/progress.tsv); a lower one is run once more. Rules: regression-diff.mjs «Play progress».
#    The rows the previous round picked and did not get to are this round's first.
#    No run of it starts after WIE_REGRESSION_PROGRESS_SECS of wall time — the waits for the lease and the census lock
#    count — or outlives WIE_REGRESSION_PROGRESS_KILL (a run cut there is «못 잼», and so is a row left unrun); a record
#    that does not read, or is gone after a round that had one, is «못 잼» with the reason and is not written over; the
#    phase never stops the round.
# 6. evidence md (sha12 only) + one ledger line: WIE_REGRESSION_SUSPECT n=<n> pin=<sha8> | WIE_REGRESSION_CLEAR pin=<sha8>
#    | WIE_REGRESSION_INCOMPLETE stage=pair pin=<sha8> date=<date> (no suspect, and the pair judged no candidate — rc 1;
#    healthcheck's silence alarm counts CLEAR · SUSPECT · SKIPPED only, so weeks of these are heard as «못 끝냈다»),
#    then `unmeasured=<n>` (the round file's «미측 행»), `starved=<sha12>,…` (the rows of it whose DOWN both readings
#    took off starved probes), the pair's `unpaired=<sha12>,…` · `load=<rows>` · `since-prev=<sha12>,…` · `pair=alone` ·
#    `pair=cut`, `progress=<measured>/<picked>` and, when the previous round's leftovers could not be read — its files, or
#    the verdicts of a pair that had candidates — `recheck=failed`.
# The corpus is game_lab/working · broken and then, for a listed title they do not hold, the intake queue
# (WIE_INTAKE_ROOT, default ~/.local/share/fp-intake/<sha256>/game.bin): linked into the round by sha12, read where it
# lies, never copied. No such directory: nothing changes. A bundle keeps no file name and the engine reads the container
# off one, so the link is named — .zip, else .jar — by asking the round's own wie_identify which name gives the row's
# contentKey (content-key.mjs `linkByKey`; the key's prefix does not say: a zip that only wraps one jar is keyed `jar:`
# too). A row whose key neither name gives is not linked — an unmeasured row of the round, never a candidate.
# The clock: a title the measured tree's docs/keys/clock.tsv calls `emulated` has its long run (3) on
# wie_validate's emulated clock — the same frames whatever the host load (docs/report/0738). The probes of 3 stay on the
# wall clock for every title: probe A is the speed reading, and all 429 rows on the other clock cost a round (0757 §4).
# The pair is on the emulated clock whole — its probes, and its long run when a previous binary reads beside it (two
# binaries on one clock; alone, the long run keeps the title's own, the one its shipped row was measured on). That long
# run is made for a status that fell with a probe axis too: the round itself made none on such a row. The first
# round a title's long run is on that clock, what only that run can lower is a note, not a candidate
# (regression-diff.mjs --clock-switched): the shipped row was measured on the other clock. $ROOT/clock.seen keeps who has had that
# round — a title whose long run happened in it, not one that was only listed. A title with such a note is in the next round's
# long run whatever its probes say: there the same downgrade is a candidate. Without that, a title that is no guard got its
# long run only in a week its probes moved, and a real regression folded into the note was never asked again. The next round
# works the note out again from the files every round leaves (regression-diff.mjs noted), so it holds for a round an older
# copy of this script ran. The same call asks again for a long run that round owed and did not judge (killed at the census's
# limit, or its row missing) — REASK_CAP rounds in a row at most, counted in <round>/reask.
# Before 1: scripts/perf-watch.sh, the speed axis (≈ 30–60 min, its own WIE_PERF_* line).
# Every sweep goes through census-drive.sh (one build-slot --long lease per ~15 min, census lock, --jobs
# default ≤ 3). Nothing here is backgrounded. The whole round stops at WIE_REGRESSION_MAX_SECS (6 h).
# A round is resumable: re-running on the same date reuses its binary and every result already on disk.
set -u
cd "$(dirname "$0")/.."
REPO=$PWD
if [[ ${1:-} == selftest ]]; then
  node scripts/regression-diff.mjs selftest || exit 1
  # This driver, round after round: the build is already on disk, and the measured tree is a stand-in whose census writes a
  # compat from the --titles it was given and a run record a row for `--only progress`. X and Z (no guards) end their long
  # run early on the emulated clock only; Y (a guard) never takes input, so its long run is never made. All three are on
  # the stand-in clock list; X and Z have a script. W is on the shipped page from the second round on and lies only in the
  # intake queue. $S/mode says what goes wrong in a round.
  S=$(mktemp -d) && mkdir -p "$S/build/scripts" "$S/build/docs/keys" "$S/home" "$S/recipes" "$S/root/2026-01-04" || exit 1
  X=aaaaaaaaaaaa Y=1b107b96bf4e Z=cccccccccccc
  cp scripts/regression-diff.mjs "$S/build/scripts/" || exit 1
  echo "export * from '$REPO/scripts/content-key.mjs';" >"$S/build/scripts/content-key.mjs"
  # The engine's stand-in: W is a zip that only wraps one jar — the key its row carries (`jar:w`) comes out under the name
  # `.zip`, and another one under `.jar`.
  printf '%s\n' '#!/bin/sh' 'for f; do case "$f" in *.zip) printf "jar:w\tJ2ME\t-\n" ;; *) printf "jar:w-as-jar\tJ2ME\t-\n" ;; esac; done' >"$S/wie_identify" && chmod +x "$S/wie_identify" || exit 1
  printf '%s\temulated\tselftest\n' $X $Y $Z >"$S/build/docs/keys/clock.tsv"
  echo OK:1 >"$S/recipes/$X.keys" && echo OK:2 >"$S/recipes/$Z.keys"
  # `report` is a no-op (the stand-in `run` below already wrote the compat); regression-diff.mjs imports the real rules through it.
  echo "export * from '$REPO/scripts/playability-census.mjs';" >"$S/build/scripts/playability-census.mjs"
  printf '#!/usr/bin/env bash\nexec node "$(dirname "$0")/stand-in.mjs" "$@"\n' >"$S/build/scripts/census-drive.sh"
  cat >"$S/build/scripts/stand-in.mjs" <<'JS'
import { createHash } from 'node:crypto';
import { appendFileSync, existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
const S = dirname(dirname(dirname(fileURLToPath(import.meta.url))));
const a = process.argv.slice(2);
const arg = (k) => (a.includes(k) ? a[a.indexOf(k) + 1] : null);
const dirs = a.filter((x, i) => !x.startsWith('--') && !(a[i - 1] ?? '').startsWith('--'));
const [X, Y, Z] = ['aaaaaaaaaaaa', '1b107b96bf4e', 'cccccccccccc'].map((s) => s.padEnd(64, '0'));
const W = createHash('sha256').update('not a game').digest('hex'); // a listed title only the intake queue holds
const row = (sha256, status, axes) => ({ sha256, platform: 'LGT', status, axes: { boot: 'ok', render: 'ok', input: 'ok', longplay: 'ok', sound: 'ok', speed: 'ok', ...axes }, knownIssues_ko: [] });
const put = (f, entries) => writeFileSync(f, JSON.stringify({ enginePin: 'x', entries }));
if (a.includes('--seed')) {
  // The shipped page; the page a week later, with Z taken down for its early end and W listed; and a round before the
  // first whose probes of X and Z read no input: so the first round's probes «moved».
  const shipped = [row(X, 'playable', {}), row(Y, 'limited', { input: 'no', longplay: 'unknown' })];
  put(`${S}/base.json`, [...shipped, row(Z, 'playable', {})]);
  put(`${S}/base2.json`, [...shipped, row(Z, 'limited', { longplay: 'unknown' }), { ...row(W, 'limited', { input: 'no', longplay: 'unknown' }), contentKey: 'jar:w' }]);
  // A page on which only X's input can go down: its early end is already listed.
  put(`${S}/base3.json`, [row(X, 'limited', { longplay: 'unknown' }), shipped[1], row(Z, 'limited', { longplay: 'unknown' })]);
  // A page on which X is playable and Z's early end is already listed: X's status can go down, with its input or its play.
  put(`${S}/base4.json`, [...shipped, row(Z, 'limited', { longplay: 'unknown' })]);
  put(`${S}/root/2026-01-04/compat.json`, [X, Y, Z].map((s) => row(s, 'limited', { input: 'none', longplay: 'n/a' })));
  put(`${S}/root/2026-01-04/base-compat.json`, [...shipped, row(Z, 'playable', {})]);
  writeFileSync(`${S}/root/2026-01-04/long.titles`, ''); // a round from before the clock list: no clock.switched, nothing left over
  mkdirSync(`${S}/intake/${W}`, { recursive: true });
  writeFileSync(`${S}/intake/${W}/game.bin`, 'not a game');
  console.log(W);
} else {
  const mode = existsSync(`${S}/mode`) ? readFileSync(`${S}/mode`, 'utf8').split(/\s+/) : [];
  const titles = (arg('--titles') ? readFileSync(arg('--titles'), 'utf8') : '').split('\n').map((l) => l.split('#')[0].trim().split(' ')).filter((c) => c[0]);
  // What the driver handed this call: its phase, its corpus, and — a progress call — its two wall budgets.
  const budget = arg('--kill-after') ? ` kill=${arg('--kill-after')} within=${Math.round((process.env.CENSUS_DEADLINE - Date.now() / 1000) / 100) * 100} gate=${arg('--gate')}` : '';
  // The pair's calls ask for the emulated clock, and name the binary that reads beside this round's (`-`: none).
  const pairCall = arg('--probe-clock') === 'emulated';
  appendFileSync(`${S}/calls`, `${arg('--only')}${arg('--as') ? ` as ${arg('--as')}` : ''} ${dirs.join(' ')}${budget}${pairCall ? ` clock=emulated beside=${arg('--beside') ?? '-'}` : ''}\n`);
  if (arg('--only') === 'progress') {
    // 60 timed frames, each a new screen — or, for Z in a `z-dead` round, a run that failed.
    const screen = (i) => Array.from({ length: 256 }, (_, k) => (Math.floor(k / 8) === i % 32 || (i >= 32 && Math.floor(k / 8) === (i + 16) % 32) ? 255 : 0));
    const names = Array.from({ length: 60 }, (_, i) => `x__t${(i + 1) * 10}.0.png`);
    const ok = { result: 'UNMEASURED', secs: 600, shot_names: names, shots: names, fp: names.map((_, i) => screen(i)) };
    for (const [s] of titles) {
      mkdirSync(`${arg('--out')}/${s.padEnd(64, '0')}`, { recursive: true });
      writeFileSync(`${arg('--out')}/${s.padEnd(64, '0')}/${arg('--as') ?? 'P'}.json`, JSON.stringify(mode.includes('z-dead') && s === Z.slice(0, 12) ? { result: 'FAIL', reason: 'panic', secs: 600, shot_names: [], shots: [], fp: [] } : ok));
    }
  } else {
    // `pair-long-cut`: the pair's probes are read by both binaries, and its long runs are cut at the limit — the call
    // says more remain (exit 3) and leaves what the probe call wrote.
    if (pairCall && arg('--only') === 'long' && mode.includes('pair-long-cut')) process.exit(3);
    const clock = new Map(titles.map((c) => [c[0], c[3] ?? 'wall']));
    // `x-short`: a play fault — X's long run ends early on either clock, by this round's binary and by the one beside it.
    const early = (t) => mode.includes('x-short') && t === X && clock.has(X.slice(0, 12));
    const long = (t) => (mode.includes('z-long-killed') && t === Z ? 'n/a' : early(t) ? 'short' : ({ emulated: 'short', wall: 'ok' }[clock.get(t.slice(0, 12))] ?? 'n/a'));
    // `x-down`: X's probes read no input in the round — off probes that idled (5M ticks), or with `x-hungry` off probes
    // that got 800 ticks of their 30 s and painted 4 times (playability-census.mjs `starvedTicks`). In the pair, on the
    // emulated clock, this round's binary reads the same again — off records of its own, which got their time — unless
    // `pair-fine`; with `pair-cut` it does not get to X and says more remain (exit 3). The binary beside it reads X as the
    // shipped page does, unless `prev-down` — or, with `prev-cut`, does not get to X — and every long run it is asked
    // for `ok` (a call with no long run for X leaves it unmade, as the census does). `z-shook`: Z's probes read no input
    // in the round and are fine in the pair — a candidate the pair closes as the host's.
    const down = mode.includes('x-down') && !(pairCall && mode.includes('pair-fine'));
    const played = (t) => row(t, long(t) === 'ok' && !(down && t === X) ? 'playable' : 'limited', { longplay: long(t), ...(down && t === X ? { input: 'none' } : {}) });
    const intake = dirs.find((d) => existsSync(join(d, `${W.slice(0, 12)}.zip`)));
    const cut = pairCall && mode.includes('pair-cut');
    mkdirSync(`${arg('--out')}/${X}`, { recursive: true });
    if (down && !cut) for (const stem of ['A', 'B']) writeFileSync(`${arg('--out')}/${X}/${stem}.json`, JSON.stringify({ stop: 'deadline', ms: 30000, paints: 4, ...(pairCall ? { ticks: 5e6, emulated_ms: 30000 } : { ticks: mode.includes('x-hungry') ? 800 : 5e6 }) }));
    const shook = mode.includes('z-shook') && !pairCall;
    put(`${arg('--out')}/compat.json`, [...(cut ? [] : [played(X)]), row(Y, 'limited', { input: 'none', longplay: 'n/a' }), shook ? row(Z, 'limited', { input: 'none', longplay: 'n/a' }) : played(Z), ...(intake ? [row(W, 'limited', { input: 'none', longplay: 'n/a' })] : [])]);
    const population = JSON.stringify({ titles: [X, Y, Z].map((sha) => ({ sha, path: `/nonexistent/${sha.slice(0, 12)}.zip` })) });
    writeFileSync(`${arg('--out')}/population.json`, population);
    if (arg('--beside-out')) {
      mkdirSync(arg('--beside-out'), { recursive: true });
      const [dead, beside] = [mode.includes('prev-down'), !clock.has(X.slice(0, 12)) ? 'n/a' : early(X) ? 'short' : 'ok'];
      put(`${arg('--beside-out')}/compat.json`, [...(mode.includes('prev-cut') ? [] : [row(X, beside === 'ok' && !dead ? 'playable' : 'limited', { longplay: beside, ...(dead ? { input: 'none' } : {}) })]), row(Y, 'limited', { input: 'none', longplay: 'n/a' }), row(Z, 'playable', {})]);
      writeFileSync(`${arg('--beside-out')}/population.json`, population);
    }
    if (cut) process.exit(3);
  }
}
JS
  printf '#!/bin/sh\ncat >>"%s/ledger"\n' "$S" >"$S/note" && chmod +x "$S/note"
  W=$(node "$S/build/scripts/stand-in.mjs" --seed) || exit 1
  g() { HOME=$S/home git -C "$S/build" -c user.name=selftest -c user.email=selftest@localhost "$@"; } # no global config: no signing, no hooks
  g init -q && g add -A && g commit -q -m stand-in || exit 1
  PIN8=$(g rev-parse HEAD | cut -c1-8)
  round() { # <date> [shipped page] [intake root]: one weekly round, its summary line (stderr) in $S/err. Its binary's --help names the emulated clock
    mkdir -p "$S/root/$1" && cp "${2:-$S/base.json}" "$S/root/$1/base-compat.json" && git -C "$S/build" rev-parse HEAD >"$S/root/$1/pin" && printf '#!/bin/sh\necho "      --emulated-clock"\n' >"$S/root/$1/wie_validate" && chmod +x "$S/root/$1/wie_validate" && cp "$S/wie_identify" "$S/root/$1/wie_identify"
    : >"$S/calls"
    HOME=$S/home WIE_REGRESSION_HAND=${HAND-1} WIE_REGRESSION_DATE=$1 WIE_REGRESSION_ROOT=$S/root WIE_REGRESSION_EVIDENCE=$S/evid WIE_REGRESSION_BUILD_TREE=$S/build \
      WIE_REGRESSION_NOTE=$S/note WIE_CORPUS=$S/none WIE_RECIPES=$S/none WIE_LONG_RECIPES=$S/none WIE_PROGRESS_RECIPES=$S/recipes WIE_INTAKE_ROOT=${3:-$S/no-intake} bash "$0" >/dev/null 2>"$S/err"
  }
  mkdir -p "$S/root/perf/out" "$S/root/0-kept/out" && : >"$S/root/perf/wie_validate" || exit 1 # not rounds: perf-watch.sh's own directory, and any other name
  pass=0 fail=0
  check() { if [[ $2 == "$3" ]]; then pass=$((pass + 1)); echo "ok   $1"; else fail=$((fail + 1)); echo "FAIL $1 — got «$2»"; fi; }
  last() { tail -1 "$S/ledger" | cut -d' ' -f1-2; }
  words() { tail -1 "$S/ledger" | cut -d' ' -f3-; } # what follows the verdict and its pin (a SUSPECT line: from `pin=`)
  counts() { grep -o 'suspects [0-9]* · candidates [0-9]*' "$S/err"; }
  held() { grep "^$1"$'\t' "$S/root/progress.tsv" | cut -f2-4 | tr '\t' ' '; } # <row>: its turn · the verdict it is held to · that verdict's pin
  round 2026-01-11
  check '1주: 목록의 게임은 장주행 줄에 새 시계가 붙는다' "$(grep -c ' emulated$' "$S/root/2026-01-11/long.titles")" 3
  check '1주: 새 시계 첫 장주행의 내림은 참고다 — 후보 0 · CLEAR' "$(counts) $(last)" "suspects 0 · candidates 0 WIE_REGRESSION_CLEAR pin=$PIN8"
  check '1주: 그 참고는 회차 md 의 참고 표에 적힌다(후보 표가 아니다)' "$(grep -c "^| \`$X\` | longplay | ok | short | playable → limited |$" "$S/evid/2026-01-11.md")" 1
  check '1주: 장주행이 없었던 게임은 «본 것»이 아니다(clock.seen)' "$(tr '\n' ' ' <"$S/root/clock.seen")" "$X $Z "
  check '1주: 원장 줄 — 입력을 받지 않는 가드는 못 잰 행이 아니다 · 대본 행 둘을 쟀다 · 앞 회차는 짝 판정 파일이 생기기 전의 회차다' "$(words)" 'unmeasured=0 progress=2/2 recheck=failed'
  check '1주: 앞 회차에 후보가 있었는데 짝 판정(pair.verdicts)이 없으면 회차 md 가 그 회차와 사유를 적는다 — 파일이 생기기 전의 회차도(12-27 의 꼴)' "$(grep -c '^- ★지난 회차 재확인 \*\*못 함\*\*: .* — 앞 회차(2026-01-04)에는 내림 후보가 2행(4건) 있었는데 그 회차의 짝 판정(pair.verdicts)이 없다 — ' "$S/evid/2026-01-11.md")" 1
  check '1주: 대본 행의 첫 판정이 기록이 된다' "$(held $X) · $(held $Z)" "2026-01-11 ok $PIN8 · 2026-01-11 ok $PIN8"
  check '1주: intake 뿌리가 없으면 census 가 받는 디렉터리는 전과 같다' "$(cut -d' ' -f2- "$S/calls" | sed -e 's/^as P2 //' -e 's/ kill=.*//' | sort -u)" "$S/none"
  check '1주: 진행 실행만 벽시계 상한 둘을 받는다 — 실행당 20분 · 단계 35분 · 프로브만 보는 문(--gate probes)' "$(grep -c ' kill=' "$S/calls") $(grep -c "^progress $S/none kill=1200 within=2100 gate=probes$" "$S/calls")" '1 1'
  check '1주: 고른 대본 행은 전부 새 시계 줄이다(벽시계로 돌면 대본이 다른 화면에 떨어진다)' "$(grep -v '^#' "$S/root/2026-01-11/progress.titles" | grep -c ' emulated$') $(grep -v '^#' "$S/root/2026-01-11/progress.titles" | grep -c -v ' emulated$')" '2 0'
  echo 'z-dead z-long-killed' >"$S/mode"
  round 2026-01-18 "$S/base2.json"
  check '2주: 탐침은 그대로인데 접혔던 게임이 장주행 대상이다' "$(grep -c "^$X 600 - emulated$" "$S/root/2026-01-18/long.titles")" 1
  check '2주: 참고는 «지난 회차의» 기준으로 다시 계산한다 — 그 사이 지원 페이지가 내린 게임도 묻는다' "$(grep -c "^$Z 600 - emulated$" "$S/root/2026-01-18/long.titles")" 1
  check '2주: 장주행을 못 본 게임만 아직 첫 회차다(clock.switched)' "$(cat "$S/root/2026-01-18/clock.switched")" $Y
  check '2주: 같은 내림이 후보가 되고 짝도 새 시계로 재현한다 · 진행이 두 번 죽은 대본 행도 의심이다 — SUSPECT n=2' "$(counts) $(last)" 'suspects 2 · candidates 1 WIE_REGRESSION_SUSPECT n=2'
  check '2주: 원장 줄 — 강제 종료된 장주행 하나와 코퍼스에 없는 목록 게임 하나가 못 잰 행으로 남는다' "$(words)" "pin=$PIN8 unmeasured=2 progress=2/2"
  check '2주: 내려간 대본 행만 한 번 더 잰다' "$(cut -d' ' -f1 "$S/root/2026-01-18/progress.pair.titles") $(grep -c '^progress as P2 ' "$S/calls")" "$Z 1"
  check '2주: 회차 md 의 플레이 진행 표에 지난 기록과 두 판정이 적힌다' "$(grep -c "^| \`$Z\` | ok (\`$PIN8\`) | error | error | \*\*퇴행 의심\*\* |$" "$S/evid/2026-01-18.md")" 1
  check '2주: 내려간 행은 기록을 덮지 않는다' "$(held $Z)" "2026-01-18 ok $PIN8"
  check '2주: 앞 회차(1주)는 통째로 남는다 — 날짜 꼴이 아닌 디렉터리(perf/)는 회차로 세지 않는다' "$([[ -d $S/root/2026-01-11/out && -e $S/root/2026-01-11/wie_validate ]] && echo kept)" kept
  : >"$S/mode"
  round 2026-01-25 "$S/base2.json" "$S/intake"
  check '3주: 두 회차 앞(1주)은 compat.json 만 남고 앞 회차(2주)는 통째로 남는다 · 날짜 꼴이 아닌 이름은 지우지 않는다' "$(ls "$S/root/2026-01-11" | grep -c -x -e out -e wie_validate) $([[ -s $S/root/2026-01-11/compat.json && -d $S/root/2026-01-18/out && -e $S/root/2026-01-18/wie_validate ]] && echo kept) $([[ -d $S/root/perf/out && -e $S/root/perf/wie_validate && -d $S/root/0-kept/out ]] && echo untouched)" '0 kept untouched'
  check '3주: 후보였던 게임은 다시 묻지 않는다(참고만 다시 묻는다)' "$(grep -c "^$X " "$S/root/2026-01-25/long.titles")" 0
  check '3주: 지난 회차에 강제 종료된 장주행은 다시 묻고 연속 회차를 센다' "$(grep -c "^$Z 600 - emulated$" "$S/root/2026-01-25/long.titles") $(cat "$S/root/2026-01-25/reask")" "1 $Z 2"
  check '3주: intake 에만 있는 목록 게임은 sha256 으로 찾아 그 자리에서 읽는다(링크) — 이름은 엔진이 그 행의 지문을 내는 쪽(.zip)이고 지문 접두(jar:)가 가리키는 쪽이 아니다' "$(readlink "$S/root/2026-01-25/intake-corpus/${W:0:12}.zip") $(ls "$S/root/2026-01-25/intake-corpus" | wc -l | tr -d ' ')" "$S/intake/$W/game.bin 1"
  check '3주: census 가 그 디렉터리를 코퍼스 다음으로 받는다 — 그 게임은 못 잰 행이 아니다' "$(grep -c "^probe $S/none $S/root/2026-01-25/intake-corpus$" "$S/calls") $(last) $(words)" "1 WIE_REGRESSION_CLEAR pin=$PIN8 unmeasured=0 progress=2/2"
  # What `noted` is asked of a round: one that ran titles on the emulated clock and has lost its clock.switched does not
  # read (rc 1 → recheck=failed); the round from before the clock list never wrote one (rc 0).
  noted() { node "$S/build/scripts/regression-diff.mjs" noted --base "$S/root/$1/base-compat.json" --new "$S/root/$1/compat.json" --long "$S/root/$1/long.titles" --clock-switched "$S/root/$1/no-such-file" >/dev/null 2>&1; echo $?; }
  check '새 시계 장주행이 있던 회차에 clock.switched 가 없으면 읽지 못한 것이다 · 시계 목록 이전 회차는 그대로 읽는다' "$(noted 2026-01-25) $(noted 2026-01-04)" '1 0'
  rm "$S/root/2026-01-25/long.titles"
  WIE_REGRESSION_MAX_SECS=1000 round 2026-02-01 "$S/base2.json"
  check '4주: 지난 회차 파일이 읽히지 않으면 재확인을 못 했다고 회차 md 와 원장 줄에 적는다' "$(grep -c '재확인 \*\*못 함\*\*' "$S/evid/2026-02-01.md") $(last) $(words)" "1 WIE_REGRESSION_CLEAR pin=$PIN8 unmeasured=1 progress=2/2 recheck=failed"
  within=$(sed -n 's/^progress .* within=\([0-9-]*\) .*/\1/p' "$S/calls" | head -1)
  check '4주: 진행 단계의 기한은 회차 상한을 넘지 않는다(회차 상한 1000초 → 35분이 아니다)' "$((${within:-9999} <= 1000))" 1
  # The record: a last line cut short (a write that died), then the file gone, then its temporary name taken.
  good=$(cat "$S/root/progress.tsv")
  printf '%s\t2026-02-01\to' $X >>"$S/root/progress.tsv" && cp "$S/root/progress.tsv" "$S/record.cut"
  round 2026-02-08 "$S/base2.json"
  check '5주: 기록의 줄이 잘렸으면 진행을 재지 않고 사유를 적는다 — 기록은 그대로다' "$(grep -c '^- 플레이 진행(대본이 있는 행): \*\*못 잼\*\* — 진행 기록(progress.tsv)의 6번째 줄이 깨졌다' "$S/evid/2026-02-08.md") $(grep -c '^progress' "$S/calls") $(words | grep -o 'progress=.*') $(cmp -s "$S/root/progress.tsv" "$S/record.cut" && echo same)" '1 0 progress=unmeasured same'
  rm "$S/root/progress.tsv"
  round 2026-02-15 "$S/base2.json"
  check '6주: 앞선 회차가 대본 행을 골랐는데 기록 파일이 없으면 «처음»이 아니다 — 재지 않고 적고, 기록을 새로 만들지 않는다' "$(grep -c '^- 플레이 진행(대본이 있는 행): \*\*못 잼\*\* — 앞선 회차는 대본 행을 골랐는데(progress.titles) 진행 기록(progress.tsv)이 없다' "$S/evid/2026-02-15.md") $(grep -c '^progress' "$S/calls") $(words | grep -o 'progress=.*') $([[ -e $S/root/progress.tsv ]] || echo none)" '1 0 progress=unmeasured none'
  printf '%s\n' "$good" >"$S/root/progress.tsv" && mkdir "$S/root/progress.tsv.tmp"
  round 2026-02-22 "$S/base2.json"
  check '7주: 기록은 옆의 임시 파일에 다 쓴 뒤 이름을 바꾼다 — 그 자리가 막히면 제자리에 쓰지 않고 못 잼으로 적는다' "$(grep -c '^progress' "$S/calls") $(words | grep -o 'progress=.*') $([[ $(cat "$S/root/progress.tsv") == "$good" ]] && echo same)" '1 progress=unmeasured same'
  rmdir "$S/root/progress.tsv.tmp"
  # «The pair» (regression-diff.mjs): X's input reads DOWN in the round, and is read again on the emulated clock by this
  # round's binary and — at the same moment — the previous round's.
  md() { grep -c -e "$2" "$S/evid/$1.md"; }
  echo x-down >"$S/mode"
  round 2026-02-23 "$S/base3.json"
  check '기록을 쓰지 못한 회차(7주)가 고른 대본 행은 다음 회차의 앞자리다 — 다 돌린 회차 뒤에는 남은 것이 없다' "$(grep -o 'owed=[0-9]*' "$S/root/2026-02-23/progress.titles") $(grep -c '지난 회차가 고르고 못 돌려 맨 앞에 둔 행 2' "$S/evid/2026-02-23.md")" 'owed=2 1'
  check '이번 판에서만 내려간 행은 의심이다 — 앞 회차의 판은 같은 순간 새 시계에서 내려가지 않았다' "$(counts) $(last) $(words | grep -o 'unmeasured=[0-9]*') $(md 2026-02-23 "과 같은 순간에 나란히): 이번 판에서만 내려간 행 1 · 두 판 다 내려갔는데 앞 회차가 올린 적 없어 의심으로 올린 행 0 · 이번 판이 새 시계에서는 내려가지 않아 부하 탓으로 보고 닫은 행 0 ·")" 'suspects 1 · candidates 1 WIE_REGRESSION_SUSPECT n=1 unmeasured=0 1'
  check '… 짝의 프로브는 새 시계로, 앞 회차가 남긴 바이너리와 나란히 돈다 — 본 회차의 프로브는 벽시계 그대로다' "$(grep -c "^probe $S/root/2026-02-23/pair-corpus clock=emulated beside=$S/root/2026-02-22/wie_validate$" "$S/calls") $(grep -c "^probe $S/none$" "$S/calls") $([[ -s $S/root/2026-02-23/pair-prev/compat.json ]] && echo prev-out)" '1 1 prev-out'
  echo 'x-down x-hungry' >"$S/mode"
  round 2026-02-24 "$S/base3.json"
  check '본 회차의 프로브만 굶고 짝은 제 시간을 받았으면 의심이다 — 짝의 굶음은 짝 자신의 기록에 묻는다(본 회차의 기록이 아니다)' "$(counts) $(last) $(words | grep -o 'unmeasured=[0-9]*') $(words | grep -c 'starved=') $(md 2026-02-24 "^| \`$X\` | input | ok | no (굶은 프로브) | no | 내려가지 않음 | \*\*재현\*\* — 이번 판에서만 |")" 'suspects 1 · candidates 1 WIE_REGRESSION_SUSPECT n=1 unmeasured=0 0 1'
  check '… 그 회차가 둘을 다 돌렸으면 다음 회차에 앞자리로 넘길 행이 없다' "$(grep -o 'owed=[0-9]*' "$S/root/2026-02-24/progress.titles")" 'owed=0'
  echo 'x-down prev-down' >"$S/mode"
  round 2026-02-25 "$S/base3.json"
  check '두 판이 다 내려가고 앞 회차가 그 행을 올렸으면 앞 회차부터 그랬다 — 의심이 아니고 원장 줄과 회차 md 에 이름으로 따로 적는다' "$(counts) $(last) $(words | cut -d' ' -f1-2) $(md 2026-02-25 "^- 앞 회차부터 그랬던 행(이번 회차의 의심이 아니다 · 앞 회차가 올렸다 · compat 가 그 전의 값이다): \`$X\`$")" "suspects 0 · candidates 1 WIE_REGRESSION_CLEAR pin=$PIN8 unmeasured=0 since-prev=$X 1"
  echo 'x-down pair-fine' >"$S/mode"
  round 2026-02-26 "$S/base3.json"
  check '새 시계에서 이번 판이 내려가지 않으면 부하 탓으로 보고 닫는다 — 의심 0 · 원장 줄과 회차 md 에 그 수 · 그 시계가 못 보는 고장(느려짐)을 회차 md 가 적는다' "$(counts) $(last) $(words | cut -d' ' -f1-2) $(md 2026-02-26 "이번 판에서만 내려간 행 0 · 두 판 다 내려갔는데 앞 회차가 올린 적 없어 의심으로 올린 행 0 · 이번 판이 새 시계에서는 내려가지 않아 부하 탓으로 보고 닫은 행 1 · .* 못 잰 행 0. 새 시계는 실제 시간에서만 나는 고장(느려짐)을 보지 못한다")" "suspects 0 · candidates 1 WIE_REGRESSION_CLEAR pin=$PIN8 unmeasured=0 load=1 1"
  # Two weeks: a fault comes in the week the pair is cut at the limit, and a week later both binaries read it DOWN.
  echo 'x-down pair-cut' >"$S/mode"
  round 2026-02-27 "$S/base3.json"
  check '짝이 상한에 걸려 후보를 하나도 판정하지 못한 회차는 CLEAR 가 아니다 — 회차 md 와 이름은 남고 원장 줄은 INCOMPLETE stage=pair 다' "$(counts) $(last) $(tail -1 "$S/ledger" | grep -o 'pin=.* pair=cut') $(md 2026-02-27 "못 잰 후보 행(의심으로 올리지 않았다 · 다음 회차의 장주행 대상이고, 거기서 다시 내려가면 의심이다): \`$X\`$") $(md 2026-02-27 '^- ★\*\*못 끝낸 회차다\*\*')" "suspects 0 · candidates 1 WIE_REGRESSION_INCOMPLETE stage=pair pin=$PIN8 date=2026-02-27 unmeasured=1 unpaired=$X pair=cut 1 1"
  echo 'x-down prev-down' >"$S/mode"
  round 2026-02-28 "$S/base3.json"
  check '… 그 다음 주: 두 판이 다 내려가도 앞 회차가 올린 적 없는 행이라 의심이다(«앞 회차부터»로 닫지 않는다) — 고장 + 상한 → 다음 주 의심 1' "$(counts) $(last) $(words | grep -c 'since-prev=') $(md 2026-02-28 "^| \`$X\` | input | ok | no | no | no | \*\*재현\*\* — 두 판 다 내려갔고 앞 회차가 올린 적 없다 |")" 'suspects 1 · candidates 1 WIE_REGRESSION_SUSPECT n=1 0 1'
  check '… 짝이 못 잰 후보는 프로브가 그대로여도 다음 회차의 장주행 대상이다' "$(grep -c "^$X " "$S/root/2026-02-28/long.titles") $(node "$S/build/scripts/regression-diff.mjs" changed --base "$S/root/2026-02-27/compat.json" --new "$S/root/2026-02-28/out/compat.json" | grep -c "^$X$")" '1 0'
  echo 'x-down prev-cut' >"$S/mode"
  round 2026-03-01 "$S/base3.json"
  check '앞 판이 그 행을 못 읽어도 못 잰 행이다 — 이번 판만 내려갔다고 의심으로 올리지 않는다' "$(counts) $(last) $(tail -1 "$S/ledger" | grep -o 'unmeasured=.* pair=cut') $(md 2026-03-01 "^| \`$X\` | input | ok | no | no | 미측 | 못 잼 |")" "suspects 0 · candidates 1 WIE_REGRESSION_INCOMPLETE stage=pair unmeasured=1 unpaired=$X pair=cut 1"
  # No binary to read beside: the previous round's is from before the clock (its --help does not name it), then gone.
  echo x-down >"$S/mode"
  : >"$S/root/2026-03-01/wie_validate"
  round 2026-03-02 "$S/base3.json"
  check '앞 회차의 바이너리가 새 시계를 모르는 옛 판이면 이번 판만 새 시계로 재고 compat 와 견준다 — «앞 판과 견주지 못했다»' "$(counts) $(last) $(words | grep -o 'pair=alone') $(md 2026-03-02 "앞 판과 견주지 못했다\*\*: 앞 회차(2026-03-01)의 바이너리가 새 시계(--emulated-clock)를 모르는 옛 판이다") $(grep -c "^probe $S/root/2026-03-02/pair-corpus clock=emulated beside=-$" "$S/calls") $(grep -c 'beside=/' "$S/calls")" 'suspects 1 · candidates 1 WIE_REGRESSION_SUSPECT n=1 pair=alone 1 1 0'
  rm "$S/root/2026-03-02/wie_validate"
  round 2026-03-03 "$S/base3.json"
  check '… 앞 회차의 바이너리가 없어도 같다' "$(counts) $(last) $(words | grep -o 'pair=alone') $(md 2026-03-03 "앞 판과 견주지 못했다\*\*: 앞 회차(2026-03-02)의 바이너리가 없다") $(grep -c 'beside=/' "$S/calls")" 'suspects 1 · candidates 1 WIE_REGRESSION_SUSPECT n=1 pair=alone 1 0'
  # The review's week 1 (#781, F1 · F2): a play fault comes in the week the host shakes the row's probes. X leaves the
  # clock list, so its own long run is on the wall clock (`ok` in the stand-in) and only the pair's — on the emulated
  # clock, beside the previous binary — ends early; X is playable on the page, so its status falls with its input.
  printf '%s\temulated\tselftest\n' $Y $Z >"$S/build/docs/keys/clock.tsv" && g commit -q -a -m 'X off the clock list' || exit 1
  PIN8=$(g rev-parse HEAD | cut -c1-8)
  : >"$S/mode"
  round 2026-03-04 "$S/base4.json"
  check '시계 목록에 없는 게임의 장주행 줄에는 새 시계가 붙지 않는다 — 조용한 주는 CLEAR' "$(grep -c "^$X$" "$S/root/2026-03-04/long.titles") $(last)" "1 WIE_REGRESSION_CLEAR pin=$PIN8"
  echo 'x-down pair-fine' >"$S/mode"
  round 2026-03-05 "$S/base4.json"
  check '프로브 축과 함께 내려간 status 에도 짝 장주행을 건다 — 프로브가 부하로 흔들린 주에 들어온 플레이 고장은 그 주의 의심이다(부하 탓으로 닫히지 않는다)' "$(counts) $(last) $(words | grep -c 'load=') $(md 2026-03-05 "^| \`$X\` | status | playable | limited | limited | 내려가지 않음 | \*\*재현\*\* — 이번 판에서만 |") $(md 2026-03-05 "^| \`$X\` | input | ok | no | 내려가지 않음 | 내려가지 않음 | 부하 탓으로 닫음 |")" 'suspects 1 · candidates 1 WIE_REGRESSION_SUSPECT n=1 0 1 1'
  check '… 나란히 도는 짝 장주행은 목록에 없는 게임도 두 판 다 새 시계다' "$(cat "$S/root/2026-03-05/pair.long.recipes") · $(grep -c "^long $S/root/2026-03-05/pair-corpus clock=emulated beside=$S/root/2026-03-04/wie_validate$" "$S/calls")" "$X 600 - emulated · 1"
  # The first review's three weeks (#781): week 1 is the round above — the fault was raised on `status`. Week 2 the
  # probes are quiet and X's long run ends early by both binaries; week 3 nothing moved and X is not asked.
  echo x-short >"$S/mode"
  round 2026-03-06 "$S/base4.json"
  check '… 그 다음 주(검수 표의 2주): 장주행이 두 판 다 일찍 끝난다 — 앞 주에 그 행을 status 로 올렸으니 longplay 도 «앞 회차부터»다(같은 고장이 두 주 내리 새 의심이 아니다)' "$(counts) $(last) $(words | cut -d' ' -f1-2) $(md 2026-03-06 "^| \`$X\` | longplay | ok | short | short | short | 앞 회차부터 |") $(md 2026-03-06 "^| \`$X\` | status | playable | limited | limited | limited | 앞 회차부터 |")" "suspects 0 · candidates 1 WIE_REGRESSION_CLEAR pin=$PIN8 unmeasured=0 since-prev=$X 1 1"
  round 2026-03-07 "$S/base4.json"
  check '… 3주: 같은 고장 · 프로브가 그대로라 장주행 대상이 아니다 — 후보 0 · 조용하다' "$(counts) $(last) $(words | cut -d' ' -f1) $(grep -c "^$X" "$S/root/2026-03-07/long.titles")" "suspects 0 · candidates 0 WIE_REGRESSION_CLEAR pin=$PIN8 unmeasured=0 0"
  # The pair's probes read and its long runs cut (second review of #781, F1): X's input is dead by this round's binary
  # only, both pair probes said so, and the long run the previous binary owes its `status` is not made.
  echo 'x-down pair-long-cut' >"$S/mode"
  round 2026-03-08 "$S/base4.json"
  check '짝 프로브는 끝나고 짝 장주행만 상한에 걸린 주: 이번 판에서만 죽은 입력은 그 주의 의심이다 — 장주행이 잘린 것이 이미 읽은 프로브를 지우지 않는다(후보 하나)' "$(counts) $(last) $(words | grep -c -e 'unpaired=' -e 'pair=cut') $(md 2026-03-08 "^| \`$X\` | input | ok | no | no | 내려가지 않음 | \*\*재현\*\* — 이번 판에서만 |") $(md 2026-03-08 "^| \`$X\` | status | playable | limited | limited | 미측 | 못 잼 |")" 'suspects 1 · candidates 1 WIE_REGRESSION_SUSPECT n=1 0 1 1'
  check '… 짝은 두 단계를 다 불렀고 장주행 쪽만 잘렸다 — 못 잰 축은 그 회차의 판정 파일에 남는다' "$(grep -c "^probe $S/root/2026-03-08/pair-corpus clock=emulated beside=" "$S/calls") $(grep -c "^long $S/root/2026-03-08/pair-corpus clock=emulated beside=" "$S/calls") $(tr '\n' ',' <"$S/root/2026-03-08/pair.verdicts")" "1 1 $X input suspect,$X status unpaired,"
  echo 'x-down prev-down' >"$S/mode"
  round 2026-03-09 "$S/base4.json"
  check '… 그 다음 주: 그 행은 프로브가 그대로여도 장주행 대상이고, 두 판이 다 내려간 축은 못 쟀던 status 까지 «앞 회차부터»다 — 앞 주에 올린 행이다' "$(grep -c "^$X" "$S/root/2026-03-09/long.titles") $(node "$S/build/scripts/regression-diff.mjs" changed --base "$S/root/2026-03-08/compat.json" --new "$S/root/2026-03-09/out/compat.json" | grep -c "^$X$") $(counts) $(last) $(words | cut -d' ' -f1-2) $(md 2026-03-09 "^| \`$X\` | status | playable | limited | limited | limited | 앞 회차부터 |")" "1 0 suspects 0 · candidates 1 WIE_REGRESSION_CLEAR pin=$PIN8 unmeasured=0 since-prev=$X 1"
  # A play fault the pair left unread, and its verdicts emptied before the next round (second review, F2).
  echo 'x-short pair-long-cut' >"$S/mode"
  round 2026-03-10 "$S/base4.json"
  check '플레이 고장이 든 주에 짝 장주행이 두 판 다 잘리면 그 행은 못 잰 행이다 — 후보가 그것뿐이면 못 끝낸 회차' "$(counts) $(last) $(tail -1 "$S/ledger" | grep -o 'unmeasured=.* pair=cut') $(tr '\n' ',' <"$S/root/2026-03-10/pair.verdicts")" "suspects 0 · candidates 1 WIE_REGRESSION_INCOMPLETE stage=pair unmeasured=1 unpaired=$X pair=cut $X longplay unpaired,$X status unpaired,"
  : >"$S/root/2026-03-10/pair.verdicts"
  echo x-short >"$S/mode"
  round 2026-03-11 "$S/base4.json"
  check '… 그 판정 파일이 비면 그 행을 다시 묻지 못한다 — 말없는 CLEAR 가 아니라 원장 줄에 recheck=failed, 회차 md 에 사유' "$(grep -c "^$X" "$S/root/2026-03-11/long.titles") $(counts) $(last) $(words) $(grep -c '^- ★지난 회차 재확인 \*\*못 함\*\*: .* — 앞 회차(2026-03-10)에는 내림 후보가 1행(2건) 있었는데 그 회차의 짝 판정(pair.verdicts)이 비었다 — ' "$S/evid/2026-03-11.md")" "0 suspects 0 · candidates 0 WIE_REGRESSION_CLEAR pin=$PIN8 unmeasured=0 progress=2/2 recheck=failed 1"
  # The same week as 03-08 with one more candidate, Z, whose probes the host shook: before, a CLEAR that closed Z and
  # left X unread.
  echo 'x-down z-shook pair-long-cut' >"$S/mode"
  round 2026-03-12 "$S/base4.json"
  check '짝 장주행만 잘린 주에 부하로 흔들린 후보가 하나 더 있어도 같다 — 의심 1 · 닫은 행 1(종전: CLEAR … unpaired= load=1)' "$(counts) $(last) $(words | cut -d' ' -f1-3) $(md 2026-03-12 "^| \`$Z\` | input | ok | no | 내려가지 않음 | 내려가지 않음 | 부하 탓으로 닫음 |") $(md 2026-03-12 '의심으로 올린 행 가운데 짝 장주행이 상한에 걸려 장주행 축')" "suspects 1 · candidates 2 WIE_REGRESSION_SUSPECT n=1 pin=$PIN8 unmeasured=0 load=1 1 1"
  # 12-27's shape: the host shook X's probes, both binaries read them fine on the emulated clock, and no long run of the
  # pair was made. Its probe axis is closed; its play nobody ran — no row was judged.
  echo 'x-down pair-fine pair-long-cut' >"$S/mode"
  round 2026-03-13 "$S/base4.json"
  check '프로브는 두 판 다 멀쩡하고 짝 장주행이 하나도 못 돈 주(12-27 의 꼴): 프로브 축은 닫지만 그 행은 판정한 행이 아니다 — CLEAR 가 아니라 못 끝낸 회차 · 표는 축마다 누가 못 읽었는지 적는다' "$(counts) $(last) $(tail -1 "$S/ledger" | grep -o 'unmeasured=.* pair=cut') $(md 2026-03-13 "^| \`$X\` | input | ok | no | 내려가지 않음 | 내려가지 않음 | 부하 탓으로 닫음 |") $(md 2026-03-13 "^| \`$X\` | status | playable | limited | 미측 | 미측 | 못 잼 |")" "suspects 0 · candidates 1 WIE_REGRESSION_INCOMPLETE stage=pair unmeasured=1 unpaired=$X pair=cut 1 1"
  : >"$S/mode"
  # «The wait»: the weekly path (no WIE_REGRESSION_HAND), where the round looks at the host after the speed axis. The speed
  # axis is a stand-in that only says it ran. The guard answers one line of $S/guard a look — its rc, and a second word
  # opens the reboot drain as it answers; nothing left = recovered.
  mkdir -p "$S/home/orchestrator-live/bin" && printf '#!/bin/sh\necho perf >>"%s/looks"\n' "$S" >"$S/perf" || exit 1
  cat >"$S/home/orchestrator-live/bin/host-load-guard" <<SH
#!/bin/sh
read -r rc open <"$S/guard" || rc=0
sed 1d "$S/guard" >"$S/guard.next" && mv "$S/guard.next" "$S/guard"
echo look >>"$S/looks"
[ -z "\$open" ] || : >"$S/drain"
exit "\${rc:-0}"
SH
  chmod +x "$S/home/orchestrator-live/bin/host-load-guard"
  weekly() { # <the guard's answers> [seconds between looks] [the wait's end, seconds after the start]: a weekly round on 2026-03-14
    printf '%s' "$1" >"$S/guard" && : >"$S/looks" && rm -f "$S/drain" && lines=$(wc -l <"$S/ledger")
    HAND= WIE_REGRESSION_PERF=$S/perf WIE_REGRESSION_DRAIN=$S/drain WIE_REGRESSION_GUARD_EVERY=${2:-1} WIE_REGRESSION_GUARD_WAIT=${3:-60} round 2026-03-14 "$S/base4.json"
  }
  said() { echo "$(($(wc -l <"$S/ledger") - lines)) $(tail -1 "$S/ledger" | cut -d' ' -f1-3)"; } # the ledger lines that round added, and the last one's first words
  looks() { grep -c "^${1:-look}$" "$S/looks"; }
  weekly $'1\n1\n'
  check '기다림: 막힘 → 막힘 → 회복이면 이어서 돈다 — 속도 축 1번 · 가드 3번 · census 가 돌고 · 원장은 결말 1줄(SKIPPED 가 아니다)' "$? $(looks perf) $(looks) $(($(grep -c '^probe ' "$S/calls") > 0)) $(said | cut -d' ' -f1-3)" "0 1 3 1 1 WIE_REGRESSION_CLEAR pin=$PIN8"
  weekly "$(printf '1\n%.0s' {1..30})"$'\n' 1 5
  n=$(looks)
  check '기다림: 시작 뒤 상한까지 막히면 SKIPPED 1줄 · rc 0 · census 0 — 그 사이 다시 봤고(2번 이상) 상한 뒤에는 보지 않는다' "$? $((n >= 2 && n <= 6)) $(wc -l <"$S/calls" | tr -d ' ') $(said)" '0 1 0 1 WIE_REGRESSION_SKIPPED reason=host-load date=2026-03-14'
  weekly $'1 drain\n' 30 600
  check '기다림: 막힌 자리에 재부팅 드레인이 열려 있으면 바로 끝난다 — 가드 1번(잠들지 않는다) · SKIPPED reason=uptime-drain 1줄' "$? $(looks) $(wc -l <"$S/calls" | tr -d ' ') $(said)" '0 1 0 1 WIE_REGRESSION_SKIPPED reason=uptime-drain date=2026-03-14'
  weekly $'1\n0 drain\n'
  check '기다림: 기다리는 사이 드레인이 열리면 그 자리에서 호스트가 회복했어도 시작하지 않는다' "$? $(looks) $(wc -l <"$S/calls" | tr -d ' ') $(said)" '0 2 0 1 WIE_REGRESSION_SKIPPED reason=uptime-drain date=2026-03-14'
  touch "$S/drain.open" && WIE_REGRESSION_DRAIN=$S/drain.open HAND= WIE_REGRESSION_PERF=$S/perf round 2026-03-14 "$S/base4.json"
  check '기다린 적이 없으면 드레인을 보지 않는다(시작 전의 드레인은 래퍼가 본다 — 종전과 같다)' "$? $(last)" "0 WIE_REGRESSION_CLEAR pin=$PIN8"
  # The lease wait (census-drive.sh and the census themselves, a stand-in build-slot that lets go only after the deadline):
  # nothing is run past CENSUS_DEADLINE, and the call says more remain.
  mkdir -p "$S/slot/orchestrator-live/bin" "$S/late/corpus" && echo 'not a game' >"$S/late/corpus/x.zip"
  printf '#!/bin/sh\nwhile [ "$(date +%%s)" -le "$CENSUS_DEADLINE" ]; do sleep 0.2; done\necho waited >>"%s/late/slot"\nwhile [ "$1" != -- ]; do shift; done\nshift\nexec "$@"\n' "$S" >"$S/slot/orchestrator-live/bin/build-slot" && chmod +x "$S/slot/orchestrator-live/bin/build-slot"
  HOME=$S/slot WIE_CENSUS_LOCK=$S/late/lock CENSUS_DEADLINE=$(($(date +%s) + 3)) bash scripts/census-drive.sh --bin /nonexistent --out "$S/late/out" --only probe "$S/late/corpus" 2>"$S/late/err"
  check '임대를 기다리다 기한이 지나면 census 는 새 실행을 내주지 않는다 — exit 3 · 돈 실행 0' "$? $(cat "$S/late/slot") $(grep -c 'CENSUS_DEADLINE passed — more titles remain' "$S/late/err") $(find "$S/late/out" -name '*.stderr' | wc -l | tr -d ' ')" '3 waited 1 0'
  echo >>"$S/build/docs/keys/clock.tsv"
  round 2026-03-15
  check '측정 트리의 시계 목록을 고치면 도구 핀이 어긋난다 — INCOMPLETE stage=tool-pin' "$(last)" 'WIE_REGRESSION_INCOMPLETE stage=tool-pin'
  rm -rf "$S"
  echo "regression-census driver selftest $pass/$((pass + fail))"
  ((fail == 0)) || exit 1
  exit 0
fi
T0=$(date +%s)
DATE=${WIE_REGRESSION_DATE:-$(date +%F)}
ROOT=${WIE_REGRESSION_ROOT:-$HOME/wie-regression} # private: game names and frames live here, never in the repo
EVID=${WIE_REGRESSION_EVIDENCE:-$HOME/orchestrator/reports/evidence/wie-weekly-regression}
BUILD=${WIE_REGRESSION_BUILD_TREE:-$HOME/worktrees/wie-regression-build}
read -r -a CORPUS <<<"${WIE_CORPUS:-$REPO/game_lab/working $REPO/game_lab/broken}"
RECIPES=${WIE_RECIPES:-$REPO/game_lab/recipes-sound}
LONG_RECIPES=${WIE_LONG_RECIPES:-$REPO/game_lab/recipes-long}
PROGRESS_RECIPES=${WIE_PROGRESS_RECIPES:-$REPO/game_lab/recipes-progress}
INTAKE=${WIE_INTAKE_ROOT:-$HOME/.local/share/fp-intake}
# Play progress (docs/report/0741 §2 · 0742 §1): 20 rows, two at a time, measured at 3 min of CPU a row on average and
# 13 at most. No run starts later than 35 min after the phase began — the census reads the deadline again each time it
# hands a row out, so the wait for the build-slot lease and for the census lock is inside that — and none outlives 20:
# every run of the phase is over 55 min after it began. The phase itself can end later only by waiting: a call already
# in line for its lease at the 35-minute mark waits that out (and then the census lock), runs nothing and returns; no
# call gets in line after the mark. build-slot puts no hard limit on that wait (it has been 106 min — PR #766 review).
PROGRESS_ROWS=${WIE_REGRESSION_PROGRESS_ROWS:-20}
PROGRESS_SECS=${WIE_REGRESSION_PROGRESS_SECS:-2100}
PROGRESS_KILL=${WIE_REGRESSION_PROGRESS_KILL:-1200}
# «The wait» (at the loop below): seconds between two looks at the host, the last look's limit counted from the round's
# start, and the ops marker of the planned-reboot drain (the wrapper's guard ① reads the same file).
GUARD_EVERY=${WIE_REGRESSION_GUARD_EVERY:-600}
GUARD_WAIT=${WIE_REGRESSION_GUARD_WAIT:-5400}
DRAIN=${WIE_REGRESSION_DRAIN:-$HOME/orchestrator/events/.dispatch-pause-uptime}
OB=$HOME/orchestrator-live/bin
NOTE=${WIE_REGRESSION_NOTE:-$OB/note} # a dry run points this at /usr/bin/true so the ledger never hears it
export CENSUS_DEADLINE=$((T0 + ${WIE_REGRESSION_MAX_SECS:-21600}))
# Guards 2 + live LGT 5: the set every engine PR re-measures (docs/report — «라이브 LGT 5 · 가드 2»).
GUARDS='49ade89578c5 ddd885583b15 13d7e3c21856 1b107b96bf4e 4ece6eeeaa04 a30bbe008b5e b475b6399684'

note() {
  echo "regression-census: $1" >&2
  if [[ -x $NOTE ]]; then printf '%s\n' "$1" | "$NOTE"; fi
}
# A recipe prefixes the long run, as in the census rounds. game_lab/recipes-long/<sha12>.keys first: the key order
# a row's shipped longplay `ok` was measured with, because the default loop walks that title into its own quit item
# (docs/report/0561 and the round after it) — measured without it, such a row reads `short`, which is a DOWN here.
# Then game_lab/recipes-sound/<sha12>.keys (music that starts in play).
# A fourth word `emulated` for the titles of the clock list (header «The clock») — or, called with `emulated`, for every
# title (the pair beside the previous binary); `-` stands for no recipe.
with_recipes() {
  local s k c
  while read -r s; do
    k=- c=
    if [[ -f $LONG_RECIPES/$s.keys ]]; then k=$LONG_RECIPES/$s.keys; elif [[ -f $RECIPES/$s.keys ]]; then k=$RECIPES/$s.keys; fi
    if [[ ${1:-} == emulated ]] || awk -F'\t' -v s="$s" '$1 == s && $2 == "emulated" { f = 1 } END { exit !f }' "$BUILD/docs/keys/clock.tsv" 2>/dev/null; then c=' emulated'; fi
    if [[ $k == - && -z $c ]]; then echo "$s"; else echo "$s 600 $k$c"; fi
  done
}
# The census and the diff run from the measured tree ($T), never from this checkout: the HAND_WALL/LOCK tables they
# judge by move with the engine, and a checkout behind origin/main turned 4 rows into false suspects (2026-11-01).
drive() { bash "$T/census-drive.sh" --bin "$R/wie_validate" "$@"; }
census_report() { node "$T/playability-census.mjs" report --out "$1" --pin "${2:-$PIN}" >/dev/null; } # <out dir> [the pin of the binary that filled it]

# The speed axis first, while the morning is quiet: its own guard (so a busy week is counted there too), builds and ledger line (perf-watch.sh header).
# Its failure never stops this census.
# WIE_REGRESSION_HAND=1 is a round a person runs on a slice (WIE_CORPUS, its own WIE_REGRESSION_ROOT, NOTE=/usr/bin/true):
# no speed axis, and no host-load skip — they chose the hour, and every sweep still waits for its build-slot lease.
if [[ -z ${WIE_REGRESSION_HAND:-} ]]; then
  bash "${WIE_REGRESSION_PERF:-scripts/perf-watch.sh}" || true

  # The wait. The ops wrapper (~/orchestrator/launchd/wrappers/cc-wie-regression-census) looked at the host before it
  # started this script and wrote the day down as run, so its later slots do not look again: a SKIPPED from here is
  # the week gone. A host that got busy during the speed axis is therefore waited for, not given up on.
  # · One number ends the wait, counted from the round's start (T0), like the round's own limit — which does not move,
  #   so the round still ends inside 6 h of its start and the wrapper's last slot inside its day. What the wait takes
  #   the census loses: after the speed axis it took 2.78–4.20 h in the seven weekly rounds 10-25 … 12-20 that kept the axis's end, and
  #   6 h − 90 min = 4.5 h holds the longest; 3 h would have cut three of the seven at the limit (docs/report/0763).
  # · Nothing is held while it waits: no build-slot lease is asked for, and not the census lock. That lock belongs to
  #   one census call (its holder is that call's pid — playability-census.mjs hostLock); held here it would stop every
  #   other census on the host for up to 90 min of measuring nothing, and this round's own calls behind this shell.
  #   Not held, a census that began meanwhile costs the round the wait for its call in flight (≤ ~15 min + one title).
  #   The sweeps below throttle on their lease alone, as before — this is the start gate, not a poll inside a driver.
  # · The planned-reboot drain is looked at from the first «busy» on: open then, or opened while this slept, it ends
  #   the wait even on the look that finds the host recovered — a round is not started into a reboot. A round that
  #   never waited does not look at it (the wrapper did, before the start).
  skipped() { # <reason> <what happened>
    note "WIE_REGRESSION_SKIPPED reason=$1 date=$DATE (이번 주 건너뜀 · $2)"
    exit 0
  }
  if [[ -x $OB/host-load-guard ]]; then
    looks=0 busy=
    while :; do
      looks=$((looks + 1))
      if "$OB/host-load-guard" --status --recovered >&2; then go=1; else go= busy=1; fi
      [[ -n $busy && -e $DRAIN ]] && skipped uptime-drain "host-load 를 기다리던 중 재부팅 드레인 · ${looks}번 봤다"
      [[ -n $go ]] && break
      left=$((T0 + GUARD_WAIT - $(date +%s)))
      ((left >= GUARD_EVERY)) || skipped host-load "시작 뒤 ${GUARD_WAIT}s 까지 ${looks}번 봤다"
      echo "regression-census: host busy (look $looks) — looking again in ${GUARD_EVERY}s · the wait ends in ${left}s" >&2
      sleep "$GUARD_EVERY"
    done
  fi
fi

R=$ROOT/$DATE
mkdir -p "$R" "$EVID"
# The round's first start: a resumed round reports its whole elapsed time, not the last invocation's.
[[ -s $R/started ]] || echo "$T0" >"$R/started"
if [[ ! -x $R/wie_validate ]]; then
  git fetch -q origin main || exit 1
  [[ -d $BUILD ]] || git worktree add -q --detach "$BUILD" origin/main || exit 1
  git -C "$BUILD" checkout -q --detach origin/main || exit 1
  build=(cargo build -q --release -p wie_cli -p wie_identify --bin wie_validate --bin wie_identify)
  if [[ -x $OB/build-slot ]]; then (cd "$BUILD" && "$OB/build-slot" run -- "${build[@]}"); else (cd "$BUILD" && "${build[@]}"); fi || exit 1
  git -C "$BUILD" rev-parse HEAD >"$R/pin"
  git -C "$BUILD" show HEAD:docs/player-data/compat.json >"$R/base-compat.json"
  cp "$BUILD/target/release/wie_identify" "$R/wie_identify" && cp "$BUILD/target/release/wie_validate" "$R/wie_validate" # wie_validate last: it is what says the round is built
fi
PIN=$(cat "$R/pin")
git -C "$BUILD" checkout -q --detach "$PIN" 2>/dev/null # a resumed round: the tree may have moved since its build
TOOL_PIN=$(git -C "$BUILD" rev-parse HEAD 2>/dev/null)
git -C "$BUILD" diff --quiet HEAD -- scripts docs/keys/clock.tsv 2>/dev/null || TOOL_PIN="$TOOL_PIN+dirty" # the sha alone would vouch for a local edit
T=$BUILD/scripts

incomplete() {
  note "WIE_REGRESSION_INCOMPLETE stage=$1 pin=${PIN:0:8} date=$DATE (상한 ${WIE_REGRESSION_MAX_SECS:-21600}s 또는 실패 — 같은 날 다시 돌리면 이어서 잰다)"
  exit 1
}
[[ $TOOL_PIN == "$PIN" ]] || incomplete tool-pin
linked=$(node "$T/regression-diff.mjs" intake --base "$R/base-compat.json" --root "$INTAKE" --corpus "$R/intake-corpus" --identify-bin "$R/wie_identify") || linked=0
((linked > 0)) && CORPUS+=("$R/intake-corpus")

# Probes on every title, then the long run on the guards, the rows that moved, and the rows of the previous round's clock note.
drive --out "$R/out" --only probe "${CORPUS[@]}" || incomplete probe
census_report "$R/out" || incomplete report
PREV=$(ls -d "$ROOT"/*/compat.json 2>/dev/null | grep -v "^$R/" | sort | tail -1)
P=${PREV%/compat.json}
rm -f "$R/recheck.failed"
{
  for s in $GUARDS; do echo "$s"; done
  node "$T/regression-diff.mjs" changed --base "${PREV:-$R/base-compat.json}" --new "$R/out/compat.json"
  # What the previous round left unjudged. A round whose files do not read is not a round with nothing left: say so.
  if [[ -n $PREV ]]; then
    # --verdicts: the candidates that round's pair did not get to read, too — and when that round had candidates and the
    # file does not say what became of each (gone, empty, a cut line; a round from before the file), the reason is
    # written to recheck.failed by the tool itself, which still prints what reads.
    node "$T/regression-diff.mjs" noted --base "$P/base-compat.json" --new "$PREV" --long "$P/long.titles" --clock-switched "$P/clock.switched" \
      --asked "$P/reask" --reask "$R/reask" --guards "$GUARDS" --verdicts "$P/pair.verdicts" --recheck-failed "$R/recheck.failed" ||
      echo "지난 회차(${P##*/})의 기준 · 결과 · 장주행 목록 가운데 읽히지 않는 파일이 있다" >"$R/recheck.failed"
  fi
} | sort -u | with_recipes >"$R/long.titles"
drive --out "$R/out" --only long --titles "$R/long.titles" "${CORPUS[@]}" || incomplete long
census_report "$R/out" || incomplete report
# Who is on the emulated clock for the first time: decided once a round, so a resumed or repeated round reads the same.
touch "$ROOT/clock.seen"
[[ -e $R/clock.switched ]] || awk '$4 == "emulated" { print $1 }' "$R/long.titles" | { grep -v -x -F -f "$ROOT/clock.seen" || true; } >"$R/clock.switched"

# The pair (header 4): every candidate once more on the emulated clock, by this round's binary into $R/pair and — when
# the previous round kept a binary that knows that clock — by that one beside it into $R/pair-prev (census --beside).
# $R/pair.alone says why not. The round's limit here (rc 3) does not stop the round: what was not read is unmeasured.
n=$(node "$T/regression-diff.mjs" candidates --base "$R/base-compat.json" --new "$R/out/compat.json" --long "$R/long.titles" --clock-switched "$R/clock.switched" \
  --population "$R/out/population.json" --pair-corpus "$R/pair-corpus" --pair-long "$R/pair.long.titles") || incomplete candidates
pair=()
if ((n > 0)); then
  rm -f "$R/pair.alone"
  if [[ -z $PREV || ! -x $P/wie_validate ]]; then
    echo "앞 회차${PREV:+(${P##*/})}의 바이너리가 없다" >"$R/pair.alone"
  elif ! "$P/wie_validate" --help 2>/dev/null | grep -q -e '--emulated-clock'; then
    echo "앞 회차(${P##*/})의 바이너리가 새 시계(--emulated-clock)를 모르는 옛 판이다" >"$R/pair.alone"
  fi
  if [[ -e $R/pair.alone ]]; then
    beside=()
    with_recipes <"$R/pair.long.titles" >"$R/pair.long.recipes"
  else
    beside=(--beside "$P/wie_validate" --beside-out "$R/pair-prev")
    with_recipes emulated <"$R/pair.long.titles" >"$R/pair.long.recipes"
  fi
  pair_drive() { # <stage> <census args…>: rc 3 (the limit) is not a failure here
    local stage=$1 rc
    shift
    drive --out "$R/pair" --probe-clock emulated ${beside[@]+"${beside[@]}"} "$@" "$R/pair-corpus"
    rc=$?
    ((rc == 0 || rc == 3)) || incomplete "$stage"
    return $rc
  }
  if pair_drive pair-probe --only probe && [[ -s $R/pair.long.recipes ]]; then pair_drive pair-long --only long --titles "$R/pair.long.recipes"; fi
  # A pair the limit did not let start left no out dir: nothing to judge, and `report` reads every candidate as unread.
  pair=(--pair "$R/pair/compat.json" --pair-long "$R/pair.long.titles" --pair-alone "$R/pair.alone")
  [[ ! -e $R/pair/population.json ]] || census_report "$R/pair" || incomplete pair-report
  if [[ ! -e $R/pair.alone ]]; then
    [[ ! -e $R/pair-prev/population.json ]] || census_report "$R/pair-prev" "$(cat "$P/pin")" || incomplete pair-report
    pair+=(--pair-prev "$R/pair-prev/compat.json" --pair-prev-pin "$(cat "$P/pin")")
  fi
fi

# Play progress (step 5). The pick, and the record it was made from, are decided once a round: a resumed round reads the same.
# No record is a first round only when no round before this one picked: after one that did, a record that is gone is
# said so (progress.failed → the round file) and not started again from nothing — every row would read «첫 기록» and what
# each was held to would be lost without a word. So is one that does not copy, and one with a line that does not read
# (progress-pick stops on it; `report` reads the same copy and writes the reason).
if [[ ! -e $R/progress.titles ]]; then
  rm -f "$R/progress.failed" "$R/progress.base.tsv"
  had=
  for f in "$ROOT"/*/progress.titles; do [[ -e $f ]] && had=1; done
  if [[ -e $ROOT/progress.tsv ]]; then
    cp "$ROOT/progress.tsv" "$R/progress.base.tsv" || echo '진행 기록(progress.tsv)을 읽지 못했다 — 이번 회차의 진행은 재지 않았고 기록은 덮지 않았다' >"$R/progress.failed"
  elif [[ -n $had ]]; then
    echo '앞선 회차는 대본 행을 골랐는데(progress.titles) 진행 기록(progress.tsv)이 없다 — 이번 회차의 진행은 재지 않았고 기록을 새로 만들지 않았다. 파일을 되살리거나, 처음부터 다시 재려면 빈 progress.tsv 를 둔다' >"$R/progress.failed"
  else
    : >"$R/progress.base.tsv"
  fi
  if [[ ! -e $R/progress.failed ]]; then
    git -C "$BUILD" diff --name-only "$(cat "$P/pin" 2>/dev/null)" "$PIN" >"$R/progress.changed" 2>/dev/null # this week's engine changes: their carriers first
    node "$T/regression-diff.mjs" progress-pick --base "$R/base-compat.json" --new "$R/out/compat.json" --record "$R/progress.base.tsv" --clock "$BUILD/docs/keys/clock.tsv" --keys "$BUILD/docs/keys" \
      --recipes "$PROGRESS_RECIPES $LONG_RECIPES" --rows "$PROGRESS_ROWS" --changed "$R/progress.changed" --owed "$P/progress.titles" --owed-date "${P##*/}" --out "$R/progress.titles" >/dev/null || rm -f "$R/progress.titles"
  fi
fi
if [[ -s $R/progress.titles ]]; then
  # One wall budget for the runs and their pairs, never past the round's own; a run in flight ends (census-drive.sh), the
  # rest keep their turn.
  PDL=$(($(date +%s) + PROGRESS_SECS))
  ((PDL > CENSUS_DEADLINE)) && PDL=$CENSUS_DEADLINE
  progress_runs() { (export CENSUS_DEADLINE=$PDL && drive --out "$R/out" --only progress --gate probes --progress 600 --kill-after "$PROGRESS_KILL" "$@" "${CORPUS[@]}") || true; }
  progress_runs --titles "$R/progress.titles"
  low=$(node "$T/regression-diff.mjs" progress-pair --round "$R" --new "$R/out/compat.json" --out "$R/progress.pair.titles") || low=0
  ((low > 0)) && progress_runs --as P2 --titles "$R/progress.pair.titles"
fi

MD=$EVID/$DATE.md
sus=$(node "$T/regression-diff.mjs" report --base "$R/base-compat.json" --new "$R/out/compat.json" --long "$R/long.titles" --clock-switched "$R/clock.switched" ${pair[@]+"${pair[@]}"} \
  --clock-ran "$R/clock.ran" --pin "$PIN" --tool-pin "$TOOL_PIN" --started "$(cat "$R/started")" --date "$DATE" --out "$MD" \
  --progress "$R" --progress-record "$ROOT/progress.tsv" --ledger "$R/ledger.words" --recheck-failed "$R/recheck.failed" --reask "$R/reask" \
  --verdicts "$R/pair.verdicts" --prev-verdicts "$P/pair.verdicts") || incomplete diff
cp "$R/out/compat.json" "$R/compat.json"
sort -u -o "$ROOT/clock.seen" "$ROOT/clock.seen" "$R/clock.ran" # only a title whose long run happened has had its first round
# Keep this round and the one before it whole; older rounds keep only their compat.json (a round is ≈1.8 GB of frames, measured 2026-10-20).
# A round is a directory named by its date, nothing else: perf/ (perf-watch.sh's) sorted first and was counted as one, so
# the round before lost its out and its binary a week early (2026-12-27) — and a name that sorted last lost its `out`.
ls -d "$ROOT"/[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]/ | sort -r | tail -n +3 | while read -r d; do rm -rf "${d}out" "${d}pair" "${d}pair-prev" "${d}pair-corpus" "${d}intake-corpus" "${d}wie_validate" "${d}wie_identify"; done
echo "regression-census: $MD · suspects $sus · candidates $n · $(($(date +%s) - T0))s" >&2
words=$(cat "$R/ledger.words" 2>/dev/null)
if ((sus > 0)); then
  note "WIE_REGRESSION_SUSPECT n=$sus pin=${PIN:0:8}${words:+ $words}"
elif [[ " $words " == *' pair=cut '* ]]; then
  # The pair judged no candidate: not a CLEAR. The round file and the names are there; the next round asks again.
  note "WIE_REGRESSION_INCOMPLETE stage=pair pin=${PIN:0:8} date=$DATE $words (짝이 후보를 하나도 판정하지 못했다 — 같은 날 다시 돌리면 이어서 잰다)"
  exit 1
else
  note "WIE_REGRESSION_CLEAR pin=${PIN:0:8}${words:+ $words}"
fi
