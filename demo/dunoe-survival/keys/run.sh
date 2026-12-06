#!/usr/bin/env bash
# Plays key lists into out/dunoe-survival.jar with wie_validate: three runs at a time, and every six lists
# (two rounds of three) under one long build-slot lease. A list takes 5 ~ 10 minutes, so a lease is about
# twenty, never the whole sweep: ../../../CLAUDE.md «측정 · 재생 스윕». Local only.
#
#   demo/dunoe-survival/keys/run.sh <outdir> [list.keys ...]     default: every list beside this file
#
# Per list: <outdir>/<name>.json (the validator's line: result, stop, java_exceptions, guest_stdout),
# <outdir>/<name>.err and the frames in <outdir>/<name>/. WV_ARGS adds validator arguments
# (WV_ARGS="--inject-keys 14" plays only the first fourteen keys of each list), JAR plays another jar
# (an earlier build, with that build's lists, for before and after).
# Build first: demo/dunoe-survival/build.sh and cargo build --release -p wie_cli --bin wie_validate.
set -u
here="$(cd "$(dirname "$0")" && pwd)"
root="$(cd "$here/../../.." && pwd)"
if [[ ${1:-} == --batch ]]; then # one lease's worth: three runs side by side, wait for them, then the next three
  out=$2
  shift 2
  while [[ $# -gt 0 ]]; do
    for list in "${@:1:3}"; do
      name=$(basename "$list" .keys)
      mkdir -p "$out/$name"
      # shellcheck disable=SC2086
      "$root/target/release/wie_validate" --inject --guest-stdout --boot-secs 1.5 --max-ticks 100000000000 ${WV_ARGS:-} \
        --keys "$list" --shotdir "$out/$name" "${JAR:-$here/../out/dunoe-survival.jar}" > "$out/$name.json" 2> "$out/$name.err" &
    done
    wait
    shift $(($# < 3 ? $# : 3))
  done
  exit 0
fi
out=${1:?usage: run.sh <outdir> [list.keys ...]}
shift
mkdir -p "$out"
out="$(cd "$out" && pwd)"
[[ $# -gt 0 ]] || set -- "$here"/*.keys
slot=~/orchestrator-live/bin/build-slot
while [[ $# -gt 0 ]]; do
  batch=("${@:1:6}")
  shift "${#batch[@]}"
  if [[ -x $slot ]]; then "$slot" run --long -- bash "$0" --batch "$out" "${batch[@]}"
  else bash "$0" --batch "$out" "${batch[@]}"; fi
  for list in "${batch[@]}"; do
    name=$(basename "$list" .keys)
    echo "$name $(grep -a -o '"result":"[A-Z]*"' "$out/$name.json" | head -1) $(grep -a -o '"stop":"[^"]*"' "$out/$name.json" | head -1)"
  done
done
