#!/usr/bin/env bash
# A check drives a game through PlayCheck (test/PlayCheck.java), which counts the steps: a game that does not end
# turns the check red at the cap. A direct g.turn() is not counted, so a rule changed for the worse hangs the
# build instead. This fails on every line of test/*.java outside PlayCheck.java that calls .turn() .tick()
# .think() or .key( directly, unless test/direct-calls.allow lists it: one "File.java:the line, trimmed" per
# allowed line (twice for two such lines in a file). A listed line that is no longer in its file fails too.
#
# A file is searched with every blank and line break taken out, so a call written "g.turn ()", or with the dot or
# the bracket on the next line, is the same call; the line it is reported on (and listed by) is the one its dot is
# on. What stands before the dot must be the end of a name or a closing bracket, so the full stop of a sentence in
# a comment or a text is not a call. A method reference (g::turn) counts as one. Blanks at either end of a line
# never matter, in the checks or in the list. It reads text, not Java: a call made by reflection, or from a file
# outside test/, is not its to find.
#
# Run by build.sh and by engine-contract.yml (CI does not run build.sh). No JDK: awk only. Before it reads the
# checks it runs itself on a few lines made up for it (selftest below), so a change to the search that stops
# finding one of those spellings is red too. Further down, a second reading of the same kind: of src/, for games
# that write the shared frames' fields by hand (frames).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"

prog='
function trim(t) { sub(/^[ \t\r]+/, "", t); sub(/[ \t\r]+$/, "", t); return t }
# The file read so far is searched: buf is its text without blanks, at[i] where line i begins in it and len[i] how long it is there.
function search(   rest, off, pos, m, i, k) {
  rest = buf
  off = 0
  while (match(rest, /[]A-Za-z0-9_$)]\.(turn|tick|think)\(\)|[]A-Za-z0-9_$)]\.key\(|::(turn|tick|think|key)[^A-Za-z0-9_$]/)) {
    pos = off + RSTART
    m = substr(rest, RSTART, RLENGTH)
    off += RSTART + RLENGTH - 1
    rest = substr(rest, RSTART + RLENGTH)
    if (m !~ /^::/) pos++ # the dot: what stands before it only says that this is a call, not the end of a sentence
    if (m ~ /\.key\($/ && pos > 9 && substr(buf, pos - 9, 9) == "PlayCheck") continue
    i = 1
    while (i < lines && at[i] + len[i] <= pos) i++
    if (hit[i]++) continue
    k = file ":" raw[i]
    if (++seen[k] <= allow[k]) continue
    print "FAIL 게임 직접 호출: test/" file ":" i " — PlayCheck.turn(g) · tick(g) · think(g) · key(g, …) 로 돌린다 (허용 목록 test/direct-calls.allow 에 없는 줄)"
    bad = 1
  }
  buf = ""
  lines = 0
  split("", hit)
}
FILENAME == "direct-calls.allow" { t = trim($0); if (t != "" && t !~ /^#/) { allow[t]++; listed++ } next }
FNR == 1 { if (lines) search(); file = FILENAME }
FILENAME == "PlayCheck.java" { next }
{
  t = $0
  gsub(/[ \t\r]/, "", t)
  lines = FNR
  at[FNR] = length(buf) + 1
  len[FNR] = length(t)
  raw[FNR] = trim($0)
  buf = buf t
}
END {
  if (lines) search()
  for (k in allow) if (allow[k] > seen[k]) { print "FAIL 허용 목록 test/direct-calls.allow 의 줄이 시험에 없다: " k; bad = 1 }
  if (bad) exit 1
  print "ok   시험이 게임을 직접 돌리는 줄(.turn() .tick() .think() .key( )은 PlayCheck 와 허용 목록 test/direct-calls.allow 의 " listed "줄뿐이다"
}'

# scan <dir>: the check, on the checks of <dir>
scan() {
  (cd "$1" && awk "$prog" direct-calls.allow *.java)
}

# The check on itself. Each case is a made-up check of two or three lines and what the scan must answer for it.
selftest() {
  local tmp n=0 bad=0 name want body allowed rc
  tmp="$(mktemp -d)"
  while IFS='|' read -r name want allowed body; do
    [[ -n "$name" ]] || continue
    rm -rf "$tmp/t"
    mkdir "$tmp/t"
    printf '%b' "$allowed" > "$tmp/t/direct-calls.allow"
    printf '%b' "$body" > "$tmp/t/XCheck.java"
    rc=0
    scan "$tmp/t" > "$tmp/out" 2>&1 || rc=$?
    n=$((n + 1))
    if [[ $rc -ne $want ]]; then
      echo "FAIL 직접 호출 검사 자체: 「${name}」 은 rc ${want} 여야 하는데 ${rc}"
      bad=1
    fi
  done <<'CASES'
PlayCheck 로 돌린 줄|0||PlayCheck.turn(g);\nPlayCheck . key (g, 1, 2);\nint n = g.turn; // 문장의 마침표. think() 는 호출이 아니다\n
바로 부른 줄|1||g.turn();\n
괄호 앞의 빈칸|1||g.turn ();\n
점 앞에서 줄을 나눔|1||g\n    .tick();\n
점 뒤에서 줄을 나눔|1||g.\n    think();\n
괄호 안에서 줄을 나눔|1||boolean b = g.think(\n);\n
key 의 빈칸|1||g . key (1, 2);\n
메서드 참조|1||Runnable r = g::turn;\n
허용한 줄(끝 빈칸은 어느 쪽에 있어도 같다)|0|XCheck.java:h.turn();  \n|    h.turn();\t \n
허용한 줄이 한 번 더|1|XCheck.java:h.turn();\n|h.turn();\nh.turn();\n
허용한 줄이 시험에 없음|1|XCheck.java:h.turn();\n|int n = 0;\n
CASES
  rm -rf "$tmp"
  [[ $bad -eq 0 ]] || return 1
  echo "ok   직접 호출 검사 자체: 지어낸 시험 ${n}가지에서 PlayCheck 로 돌린 줄과 허용한 줄(끝 빈칸이 붙어도)은 지나가고, 바로 부른 줄은 빈칸을 넣든 줄을 나누든 메서드 참조로 쓰든 빨강이다"
}

# The other thing read off the text: a game does not write the fields of the two frames it shares (src/Pact.java,
# src/Table.java) where the frame has a method for it. What a game did to a promise or to the talk by hand (turn an
# offer down, shut a window, move trust) was a copy of the frame's rule in every game, and a copy that shut a window
# without turning its offer down left a promise nobody could answer. A line of src/ outside those two files that
# assigns pact.ui, pact.state[..], pact.trust[..][..] or pact.grudge[..][..], or takes both boards down by assigning
# table.scores and table.all together, fails: Pact has lapse() closeAsking() closeTalk() closeAll() bump() resent()
# owed(), Table has hide(). The fields are found by the names every game gives them (pact, table).
frame='
/(^|[^A-Za-z0-9_])pact\.ui[ \t]*=[^=]/ || /(^|[^A-Za-z0-9_])pact\.state\[[^]]*\][ \t]*=[^=]/ || /(^|[^A-Za-z0-9_])pact\.(trust|grudge)\[[^]]*\]\[[^]]*\][ \t]*([-+]?=[^=]|\+\+|--)/ || /(^|[^A-Za-z0-9_])table\.(scores|all)[ \t]*=[ \t]*table\.(scores|all)[ \t]*=/ {
  print "FAIL 틀 칸 직접 쓰기: " where "/" FILENAME ":" FNR " — Pact 의 lapse · closeAsking · closeTalk · closeAll · bump · resent · owed, Table 의 hide 로 한다"
  bad = 1
}
FNR == 1 { files++ }
END {
  if (bad) exit 1
  print "ok   게임이 약속 틀과 자리 틀의 칸(pact.ui · state[] · trust[][] · grudge[][] 쓰기, table 의 두 판 함께 내리기)을 직접 쓰는 줄이 없다 (" where " " files "파일)"
}'

# frames <dir>: that check, on the sources under <dir> but the two frames themselves. awk is handed the files itself
# (no file name here has a blank): through xargs its exit code is 1 on one system and 123 on another.
frames() {
  local files
  files="$(cd "$1" && find . -name '*.java' ! -name Pact.java ! -name Table.java | sort | sed 's|^\./||')"
  # shellcheck disable=SC2086
  (cd "$1" && awk -v where="$2" "$frame" $files)
}

framestest() {
  local tmp n=0 bad=0 name want body rc
  tmp="$(mktemp -d)"
  while IFS='|' read -r name want body; do
    [[ -n "$name" ]] || continue
    rm -rf "$tmp/s"
    mkdir "$tmp/s"
    printf '%b' "$body" > "$tmp/s/X.java"
    rc=0
    frames "$tmp/s" src > "$tmp/out" 2>&1 || rc=$?
    n=$((n + 1))
    if [[ $rc -ne $want ]]; then
      echo "FAIL 틀 칸 검사 자체: 「${name}」 은 rc ${want} 여야 하는데 ${rc}"
      bad=1
    fi
  done <<'CASES'
읽기와 메서드|0|if (pact.ui == Pact.U_IN && pact.state[p] != Pact.LIVE) pact.lapse(p);\nint w = 2 * pact.trust[v][x] - (pact.grudge[v][x] ? 9 : 0);\ntable.hide();\ntable.scores = !table.scores;\n
창을 손으로 닫음|1|pact.ui = Pact.U_NONE;\n
약속을 손으로 끔|1|if (late) pact.state[pact.uP] = Pact.OFF;\n
믿음을 손으로 깎음|1|pact.trust[s][liar] -= 2;\n
앙금을 손으로 적음|1|pact.grudge[s][liar] = true;\n
두 판을 손으로 내림|1|table.scores = table.all = false;\n
CASES
  rm -rf "$tmp"
  [[ $bad -eq 0 ]] || return 1
  echo "ok   틀 칸 검사 자체: 지어낸 줄 ${n}가지에서 읽기와 틀의 메서드는 지나가고, 창과 약속과 믿음과 앙금을 손으로 쓰는 줄과 두 판을 손으로 내리는 줄은 빨강이다"
}

selftest
framestest
scan "$here/test"
frames "$here/src" src
