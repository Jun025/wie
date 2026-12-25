#!/usr/bin/env bash
# Weekly regression watch: measure the current origin/main on every title and report only the rows
# that went DOWN against the shipped support page (docs/player-data/compat.json). Local only — the
# corpus is git-ignored game bytes (Constraint 9), so no CI can run this.
#   bash scripts/regression-census.sh           (no arguments; the ops launchd job runs exactly this)
#   bash scripts/regression-census.sh selftest  the comparison against two fake compats (regression-diff.mjs)
#
# 1. host-load-guard --status --recovered ≠ 0 → one «skipped» ledger line, rc 0.
# 2. release wie_validate from origin/main in its own worktree (build-slot, short pool), copied into the round;
#    the census tools below run from that worktree at the same pin, or the round stops (INCOMPLETE stage=tool-pin).
# 3. probes A·B on every title; then the 600 s long run on the guards (2 + live LGT 5) and on the rows whose
#    probe axes moved since the previous round (the shipped compat when there is none).
# 4. regression-diff.mjs: DOWN rows are candidates; candidates are re-measured once with the same binary
#    (the pair) and only those that go down again are «suspects». UP rows are a note. compat is not written.
# 5. evidence md (sha12 only) + one ledger line: WIE_REGRESSION_SUSPECT n=<n> pin=<sha8> | WIE_REGRESSION_CLEAR.
# The clock: a title the measured tree's docs/keys/clock.tsv calls `emulated` has its long run (3 and the pair) on
# wie_validate's emulated clock — the same frames whatever the host load (docs/report/0736). The probes stay on the wall
# clock for every title: probe A is the speed reading, and neither probe has a script to keep on its screens. The first
# round a title's long run is on that clock, what only that run can lower is a note, not a candidate
# (regression-diff.mjs --clock-switched): the shipped row was measured on the other clock. $ROOT/clock.seen keeps who has had that round.
# Before 1: scripts/perf-watch.sh, the speed axis (≈ 30–60 min, its own WIE_PERF_* line).
# Every sweep goes through census-drive.sh (one build-slot --long lease per ~15 min, census lock, --jobs
# default ≤ 3). Nothing here is backgrounded. The whole round stops at WIE_REGRESSION_MAX_SECS (6 h).
# A round is resumable: re-running on the same date reuses its binary and every result already on disk.
set -u
cd "$(dirname "$0")/.."
REPO=$PWD
[[ ${1:-} == selftest ]] && exec node scripts/regression-diff.mjs selftest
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
git -C "$BUILD" diff --quiet HEAD -- scripts 2>/dev/null || TOOL_PIN="$TOOL_PIN+dirty" # the sha alone would vouch for a local edit
T=$BUILD/scripts

incomplete() {
  note "WIE_REGRESSION_INCOMPLETE stage=$1 pin=${PIN:0:8} date=$DATE (상한 ${WIE_REGRESSION_MAX_SECS:-21600}s 또는 실패 — 같은 날 다시 돌리면 이어서 잰다)"
  exit 1
}
[[ $TOOL_PIN == "$PIN" ]] || incomplete tool-pin

# Probes on every title, then the long run on the guards and the rows that moved.
drive --out "$R/out" --only probe "${CORPUS[@]}" || incomplete probe
census_report "$R/out" || incomplete report
PREV=$(ls -d "$ROOT"/*/compat.json 2>/dev/null | grep -v "^$R/" | sort | tail -1)
{
  for s in $GUARDS; do echo "$s"; done
  node "$T/regression-diff.mjs" changed --base "${PREV:-$R/base-compat.json}" --new "$R/out/compat.json"
} | sort -u | with_recipes >"$R/long.titles"
drive --out "$R/out" --only long --titles "$R/long.titles" "${CORPUS[@]}" || incomplete long
census_report "$R/out" || incomplete report
# Who is on the emulated clock for the first time: decided once a round, so a resumed or repeated round reads the same.
# ponytail: a listed title counts as seen after its first round in long.titles, even if its probes kept the long run from happening that round.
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
  --pin "$PIN" --tool-pin "$TOOL_PIN" --started "$(cat "$R/started")" --date "$DATE" --out "$MD") || incomplete diff
cp "$R/out/compat.json" "$R/compat.json"
sort -u -o "$ROOT/clock.seen" "$ROOT/clock.seen" "$R/clock.switched"
# Keep this round and the one before it whole; older rounds keep only their compat.json (a round is ≈1.8 GB of frames, measured 2026-10-20).
ls -d "$ROOT"/*/ | sort -r | tail -n +3 | while read -r d; do rm -rf "${d}out" "${d}pair" "${d}pair-corpus" "${d}wie_validate"; done
echo "regression-census: $MD · suspects $sus · candidates $n · $(($(date +%s) - T0))s" >&2
if ((sus > 0)); then note "WIE_REGRESSION_SUSPECT n=$sus pin=${PIN:0:8}"; else note "WIE_REGRESSION_CLEAR pin=${PIN:0:8}"; fi
