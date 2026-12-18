#!/usr/bin/env bash
# A check drives a game through PlayCheck (test/PlayCheck.java), which counts the steps: a game that does not end
# turns the check red at the cap. A direct g.turn() is not counted, so a rule changed for the worse hangs the
# build instead. This fails on every line of test/*.java outside PlayCheck.java that calls .turn() .tick()
# .think() or .key( directly, unless test/direct-calls.allow lists it: one "File.java:the line, trimmed" per
# allowed line (twice for two such lines in a file). A listed line that is no longer in its file fails too.
# Run by build.sh and by engine-contract.yml (CI does not run build.sh). No JDK: awk only.
set -euo pipefail
cd "$(dirname "$0")/test"
awk '
FILENAME == "direct-calls.allow" { if ($0 != "" && $0 !~ /^#/) { allow[$0]++; listed++ } next }
FILENAME == "PlayCheck.java" { next }
{
  s = $0
  gsub(/PlayCheck\.key\(/, "", s)
  if (s !~ /\.(turn|tick|think)\(\)|\.key\(/) next
  t = $0
  sub(/^[ \t]+/, "", t)
  k = FILENAME ":" t
  if (++seen[k] <= allow[k]) next
  print "FAIL 게임 직접 호출: test/" FILENAME ":" FNR " — PlayCheck.turn(g) · tick(g) · think(g) · key(g, …) 로 돌린다 (허용 목록 test/direct-calls.allow 에 없는 줄)"
  bad = 1
}
END {
  for (k in allow) if (allow[k] > seen[k]) { print "FAIL 허용 목록 test/direct-calls.allow 의 줄이 시험에 없다: " k; bad = 1 }
  if (bad) exit 1
  print "ok   시험이 게임을 직접 돌리는 줄(.turn() .tick() .think() .key( )은 PlayCheck 와 허용 목록 test/direct-calls.allow 의 " listed "줄뿐이다"
}' direct-calls.allow *.java
