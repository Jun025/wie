#!/usr/bin/env bash
# Weekly regression watch: measure the current origin/main on every title and report only the rows
# that went DOWN against the shipped support page (docs/player-data/compat.json). Local only — the
# corpus is git-ignored game bytes (Constraint 9), so no CI can run this.
#   bash scripts/regression-census.sh           (no arguments; the ops launchd job runs exactly this)
#   bash scripts/regression-census.sh selftest  the comparison against two fake compats (regression-diff.mjs), then this
#                                               driver over three rounds in a sandbox (a stand-in census, never the real ledger)
#
# 1. host-load-guard --status --recovered ≠ 0 → one «skipped» ledger line, rc 0.
# 2. release wie_validate from origin/main in its own worktree (build-slot, short pool), copied into the round;
#    the census tools below run from that worktree at the same pin, or the round stops (INCOMPLETE stage=tool-pin).
# 3. probes A·B on every title; then the 600 s long run on the guards (2 + live LGT 5), on the rows whose
#    probe axes moved since the previous round (the shipped compat when there is none), and on the rows the
#    previous round put in its clock note (below).
# 4. regression-diff.mjs: DOWN rows are candidates; candidates are re-measured once with the same binary
#    (the pair) and only those that go down again are «suspects». UP rows are a note. compat is not written.
# 5. evidence md (sha12 only) + one ledger line: WIE_REGRESSION_SUSPECT n=<n> pin=<sha8> | WIE_REGRESSION_CLEAR.
# The clock: a title the measured tree's docs/keys/clock.tsv calls `emulated` has its long run (3 and the pair) on
# wie_validate's emulated clock — the same frames whatever the host load (docs/report/0738). The probes stay on the wall
# clock for every title: probe A is the speed reading, and neither probe has a script to keep on its screens. The first
# round a title's long run is on that clock, what only that run can lower is a note, not a candidate
# (regression-diff.mjs --clock-switched): the shipped row was measured on the other clock. $ROOT/clock.seen keeps who has had that
# round — a title whose long run happened in it, not one that was only listed. A title with such a note is in the next round's
# long run whatever its probes say: there the same downgrade is a candidate. Without that, a title that is no guard got its
# long run only in a week its probes moved, and a real regression folded into the note was never asked again. The next round
# works the note out again from the files every round leaves (regression-diff.mjs noted), so it holds for a round an older
# copy of this script ran.
# Before 1: scripts/perf-watch.sh, the speed axis (≈ 30–60 min, its own WIE_PERF_* line).
# Every sweep goes through census-drive.sh (one build-slot --long lease per ~15 min, census lock, --jobs
# default ≤ 3). Nothing here is backgrounded. The whole round stops at WIE_REGRESSION_MAX_SECS (6 h).
# A round is resumable: re-running on the same date reuses its binary and every result already on disk.
set -u
cd "$(dirname "$0")/.."
REPO=$PWD
if [[ ${1:-} == selftest ]]; then
  node scripts/regression-diff.mjs selftest || exit 1
  # This driver, three rounds: the build is already on disk, and the measured tree is a stand-in whose census writes a
  # compat from the --titles it was given. X (no guard) ends its long run early on the emulated clock only; Y (a guard)
  # never takes input, so its long run is never made. Both are on the stand-in clock list.
  S=$(mktemp -d) && mkdir -p "$S/build/scripts" "$S/build/docs/keys" "$S/home" "$S/root/2026-01-04" || exit 1
  X=aaaaaaaaaaaa Y=1b107b96bf4e
  cp scripts/regression-diff.mjs "$S/build/scripts/" || exit 1
  printf '%s\temulated\tselftest\n' $X $Y >"$S/build/docs/keys/clock.tsv"
  : >"$S/build/scripts/playability-census.mjs" # `report`: the stand-in `run` below already wrote the compat
  printf '#!/usr/bin/env bash\nexec node "$(dirname "$0")/stand-in.mjs" "$@"\n' >"$S/build/scripts/census-drive.sh"
  cat >"$S/build/scripts/stand-in.mjs" <<'JS'
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
const a = process.argv.slice(2);
const arg = (k) => (a.includes(k) ? a[a.indexOf(k) + 1] : null);
const [X, Y] = ['aaaaaaaaaaaa', '1b107b96bf4e'].map((s) => s.padEnd(64, '0'));
const row = (sha256, status, axes) => ({ sha256, status, axes: { boot: 'ok', render: 'ok', input: 'ok', longplay: 'ok', sound: 'ok', speed: 'ok', ...axes }, knownIssues_ko: [] });
const put = (f, entries) => writeFileSync(f, JSON.stringify({ enginePin: 'x', entries }));
if (arg('--seed')) {
  // The shipped page, and a round before the first whose probe of X read no input: so the first round's probes «moved».
  put(`${arg('--seed')}/base.json`, [row(X, 'playable', {}), row(Y, 'limited', { input: 'no', longplay: 'unknown' })]);
  put(`${arg('--seed')}/root/2026-01-04/compat.json`, [row(X, 'limited', { input: 'none', longplay: 'n/a' }), row(Y, 'limited', { input: 'none', longplay: 'n/a' })]);
} else {
  const clock = new Map((arg('--titles') ? readFileSync(arg('--titles'), 'utf8') : '').split('\n').map((l) => l.split(' ')).map((c) => [c[0], c[3] ?? 'wall']));
  const long = { emulated: 'short', wall: 'ok' }[clock.get(X.slice(0, 12))] ?? 'n/a';
  mkdirSync(arg('--out'), { recursive: true });
  put(`${arg('--out')}/compat.json`, [row(X, long === 'ok' ? 'playable' : 'limited', { longplay: long }), row(Y, 'limited', { input: 'none', longplay: 'n/a' })]);
  writeFileSync(`${arg('--out')}/population.json`, JSON.stringify({ titles: [X, Y].map((sha) => ({ sha, path: `/nonexistent/${sha.slice(0, 12)}.zip` })) }));
}
JS
  printf '#!/bin/sh\ncat >>"%s/ledger"\n' "$S" >"$S/note" && chmod +x "$S/note"
  node "$S/build/scripts/stand-in.mjs" --seed "$S" || exit 1
  g() { HOME=$S/home git -C "$S/build" -c user.name=selftest -c user.email=selftest@localhost "$@"; } # no global config: no signing, no hooks
  g init -q && g add -A && g commit -q -m stand-in || exit 1
  round() { # <date>: one weekly round, its summary line (stderr) in $S/err
    mkdir -p "$S/root/$1" && cp "$S/base.json" "$S/root/$1/base-compat.json" && git -C "$S/build" rev-parse HEAD >"$S/root/$1/pin" && : >"$S/root/$1/wie_validate" && chmod +x "$S/root/$1/wie_validate"
    HOME=$S/home WIE_REGRESSION_HAND=1 WIE_REGRESSION_DATE=$1 WIE_REGRESSION_ROOT=$S/root WIE_REGRESSION_EVIDENCE=$S/evid WIE_REGRESSION_BUILD_TREE=$S/build \
      WIE_REGRESSION_NOTE=$S/note WIE_CORPUS=$S/none WIE_RECIPES=$S/none WIE_LONG_RECIPES=$S/none bash "$0" >/dev/null 2>"$S/err"
  }
  pass=0 fail=0
  check() { if [[ $2 == "$3" ]]; then pass=$((pass + 1)); echo "ok   $1"; else fail=$((fail + 1)); echo "FAIL $1 — got «$2»"; fi; }
  last() { tail -1 "$S/ledger" | cut -d' ' -f1-2; }
  counts() { grep -o 'suspects [0-9]* · candidates [0-9]*' "$S/err"; }
  round 2026-01-11
  check '1주: 목록의 게임은 장주행 줄에 새 시계가 붙는다' "$(grep -c ' emulated$' "$S/root/2026-01-11/long.titles")" 2
  check '1주: 새 시계 첫 장주행의 내림은 참고다 — 후보 0 · CLEAR' "$(counts) $(last)" 'suspects 0 · candidates 0 WIE_REGRESSION_CLEAR pin='"$(cut -c1-8 "$S/root/2026-01-11/pin")"
  check '1주: 그 참고는 회차 md 의 참고 표에 적힌다(후보 표가 아니다)' "$(grep -c "^| \`$X\` | longplay | ok | short | playable → limited |$" "$S/evid/2026-01-11.md")" 1
  check '1주: 장주행이 없었던 게임은 «본 것»이 아니다(clock.seen)' "$(cat "$S/root/clock.seen")" $X
  round 2026-01-18
  check '2주: 탐침은 그대로인데 접혔던 게임이 장주행 대상이다' "$(grep -c "^$X 600 - emulated$" "$S/root/2026-01-18/long.titles")" 1
  check '2주: 장주행을 못 본 게임만 아직 첫 회차다(clock.switched)' "$(cat "$S/root/2026-01-18/clock.switched")" $Y
  check '2주: 같은 내림이 후보가 되고 짝도 새 시계로 재현한다 — SUSPECT n=1' "$(counts) $(last)" 'suspects 1 · candidates 1 WIE_REGRESSION_SUSPECT n=1'
  echo >>"$S/build/docs/keys/clock.tsv"
  round 2026-01-25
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
# A fourth word `emulated` for the titles of the clock list (header «The clock»); `-` stands for no recipe.
with_recipes() {
  local s k c
  while read -r s; do
    k=- c=
    if [[ -f $LONG_RECIPES/$s.keys ]]; then k=$LONG_RECIPES/$s.keys; elif [[ -f $RECIPES/$s.keys ]]; then k=$RECIPES/$s.keys; fi
    if awk -F'\t' -v s="$s" '$1 == s && $2 == "emulated" { f = 1 } END { exit !f }' "$BUILD/docs/keys/clock.tsv" 2>/dev/null; then c=' emulated'; fi
    if [[ $k == - && -z $c ]]; then echo "$s"; else echo "$s 600 $k$c"; fi
  done
}
# The census and the diff run from the measured tree ($T), never from this checkout: the HAND_WALL/LOCK tables they
# judge by move with the engine, and a checkout behind origin/main turned 4 rows into false suspects (2026-11-01).
drive() { bash "$T/census-drive.sh" --bin "$R/wie_validate" "$@"; }
census_report() { node "$T/playability-census.mjs" report --out "$1" --pin "$PIN" >/dev/null; }

# The speed axis first, while the morning is quiet: its own guard (so a busy week is counted there too), builds and ledger line (perf-watch.sh header).
# Its failure never stops this census.
# WIE_REGRESSION_HAND=1 is a round a person runs on a slice (WIE_CORPUS, its own WIE_REGRESSION_ROOT, NOTE=/usr/bin/true):
# no speed axis, and no host-load skip — they chose the hour, and every sweep still waits for its build-slot lease.
if [[ -z ${WIE_REGRESSION_HAND:-} ]]; then
  bash scripts/perf-watch.sh || true

  if [[ -x $OB/host-load-guard ]] && ! "$OB/host-load-guard" --status --recovered >&2; then
    note "WIE_REGRESSION_SKIPPED reason=host-load date=$DATE (이번 주 건너뜀)"
    exit 0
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
  build=(cargo build -q --release -p wie_cli --bin wie_validate)
  if [[ -x $OB/build-slot ]]; then (cd "$BUILD" && "$OB/build-slot" run -- "${build[@]}"); else (cd "$BUILD" && "${build[@]}"); fi || exit 1
  git -C "$BUILD" rev-parse HEAD >"$R/pin"
  git -C "$BUILD" show HEAD:docs/player-data/compat.json >"$R/base-compat.json"
  cp "$BUILD/target/release/wie_validate" "$R/wie_validate"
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

# Probes on every title, then the long run on the guards, the rows that moved, and the rows of the previous round's clock note.
drive --out "$R/out" --only probe "${CORPUS[@]}" || incomplete probe
census_report "$R/out" || incomplete report
PREV=$(ls -d "$ROOT"/*/compat.json 2>/dev/null | grep -v "^$R/" | sort | tail -1)
{
  for s in $GUARDS; do echo "$s"; done
  node "$T/regression-diff.mjs" changed --base "${PREV:-$R/base-compat.json}" --new "$R/out/compat.json"
  P=${PREV%/compat.json}
  if [[ -n $PREV && -e $P/clock.switched ]]; then node "$T/regression-diff.mjs" noted --base "$P/base-compat.json" --new "$PREV" --long "$P/long.titles" --clock-switched "$P/clock.switched"; fi
} | sort -u | with_recipes >"$R/long.titles"
drive --out "$R/out" --only long --titles "$R/long.titles" "${CORPUS[@]}" || incomplete long
census_report "$R/out" || incomplete report
# Who is on the emulated clock for the first time: decided once a round, so a resumed or repeated round reads the same.
touch "$ROOT/clock.seen"
[[ -e $R/clock.switched ]] || awk '$4 == "emulated" { print $1 }' "$R/long.titles" | { grep -v -x -F -f "$ROOT/clock.seen" || true; } >"$R/clock.switched"

# The pair: every candidate once more, same binary, into its own out dir.
n=$(node "$T/regression-diff.mjs" candidates --base "$R/base-compat.json" --new "$R/out/compat.json" --long "$R/long.titles" --clock-switched "$R/clock.switched" \
  --population "$R/out/population.json" --pair-corpus "$R/pair-corpus" --pair-long "$R/pair.long.titles") || incomplete candidates
pair=()
if ((n > 0)); then
  with_recipes <"$R/pair.long.titles" >"$R/pair.long.recipes"
  drive --out "$R/pair" --only probe "$R/pair-corpus" || incomplete pair-probe
  if [[ -s $R/pair.long.recipes ]]; then drive --out "$R/pair" --only long --titles "$R/pair.long.recipes" "$R/pair-corpus" || incomplete pair-long; fi
  census_report "$R/pair" || incomplete pair-report
  pair=(--pair "$R/pair/compat.json" --pair-long "$R/pair.long.titles")
fi

MD=$EVID/$DATE.md
sus=$(node "$T/regression-diff.mjs" report --base "$R/base-compat.json" --new "$R/out/compat.json" --long "$R/long.titles" --clock-switched "$R/clock.switched" ${pair[@]+"${pair[@]}"} \
  --clock-ran "$R/clock.ran" --pin "$PIN" --tool-pin "$TOOL_PIN" --started "$(cat "$R/started")" --date "$DATE" --out "$MD") || incomplete diff
cp "$R/out/compat.json" "$R/compat.json"
sort -u -o "$ROOT/clock.seen" "$ROOT/clock.seen" "$R/clock.ran" # only a title whose long run happened has had its first round
# Keep this round and the one before it whole; older rounds keep only their compat.json (a round is ≈1.8 GB of frames, measured 2026-10-20).
ls -d "$ROOT"/*/ | sort -r | tail -n +3 | while read -r d; do rm -rf "${d}out" "${d}pair" "${d}pair-corpus" "${d}wie_validate"; done
echo "regression-census: $MD · suspects $sus · candidates $n · $(($(date +%s) - T0))s" >&2
if ((sus > 0)); then note "WIE_REGRESSION_SUSPECT n=$sus pin=${PIN:0:8}"; else note "WIE_REGRESSION_CLEAR pin=${PIN:0:8}"; fi
