## [2026-12-25] 주간 감시가 시계를 바꾼 주에 참고로 접은 게임을 다음 주에 한 번 더 잰다 — 드라이버 배선 자가시험 (wie-regression-census-clock-switch-week-recheck-and-wiring-test)

**무엇을**: 0738 이 넣은 «장주행을 처음 새 시계로 잰 주의 내림은 참고» 규칙에 검수(PR #763)가 남긴 발견 F1 ~ F5 를 고쳤다. ⑴ 지난 회차가 참고로 접은 게임은 이번 회차의 장주행 대상에 든다. ⑵ `bash scripts/regression-census.sh selftest` 가 이 드라이버 자체를 모래상자에서 세 회차 돌린다. ⑶ census 가 시한에 kill 한 장주행은 `error` 가 아니라 미측정(`n/a`)이다. ⑷ 도구 핀의 dirty 검사가 `docs/keys/clock.tsv` 도 본다. ⑸ 장주행이 실제로 돈 게임만 `clock.seen` 에 남는다. F6 은 하지 않았다(티켓 지시).

**왜**: 가드가 아닌 게임은 탐침 축이 달라진 주에만 장주행을 돈다. 그 첫 새 시계 장주행에서 진짜 퇴행이 나면 참고로 접혔고, 다음 주에는 탐침이 그대로라 장주행이 없어 다시 판정되지 않았다 — 원장은 `CLEAR` 이고 흔적은 회차 md 의 참고 절뿐이었다. 그리고 이 규칙의 셸 배선(목록 읽기 · `--clock-switched` 전달)을 통째로 빼도 자가시험이 green 이었다.

**사용자 영향**: 이용자 화면에는 변화가 없다(엔진 크레이트 · wasm 공개 API · `compat.json` · 게임 파일 무접촉 · Rust 변경 0). 운영 쪽에서는 시계를 바꾼 주에 가려진 퇴행이 그다음 회차에 후보로 올라온다.

- 시작점 `origin/main` `459a1e119`. 고친 파일은 `scripts/regression-census.sh` · `scripts/regression-diff.mjs` · `scripts/playability-census.mjs` 셋이다.
- 주간 감시 전체는 돌리지 않았다(경계). 아래의 회차는 전부 모래상자의 대역 census 다 — 게임 파일도 `wie_validate` 도 돌지 않는다.
- 측정 내내 이 Mac 은 load1 150 ~ 250 이었다. 아래 수는 전부 판정(통과/실패)이고 시간 수치는 없다.

### 1. 무엇이 바뀌었나

| 발견 | 바뀐 것 | 자리 |
|---|---|---|
| F1 | 회차는 장주행 목록에 «지난 회차가 참고로 접은 게임»을 더한다. 그 목록은 지난 회차가 남긴 파일(`base-compat.json` · `compat.json` · `long.titles` · `clock.switched`)에서 다시 계산한다 | `regression-diff.mjs noted` · `regression-census.sh` 의 `long.titles` 블록 |
| F2 | 드라이버 자가시험(대역 census · 세 회차 · 8검사) + `byClock` 의 `ran &&` 를 지키는 단위 검사 | `regression-census.sh selftest` · `regression-diff.mjs selftest` |
| F3 | census 가 SIGKILL 로 끊은 장주행은 `longplay: n/a` 다. 그 행은 주간 md 의 «미측 행»에 오른다 | `playability-census.mjs` `censusKilled` · `regression-diff.mjs` `drift()` |
| F4 | `git diff --quiet HEAD -- scripts docs/keys/clock.tsv` | `regression-census.sh` |
| F5 | `clock.seen` 에는 `report --clock-ran` 이 적은 행(전환 대상이고 장주행이 실제로 돈 행)만 더한다 | 두 파일 |

**F1 을 파일로 남기지 않고 다시 계산하는 까닭.** 처음에는 회차가 접은 게임을 `clock.noted` 로 남기게 했다. 그러면 시계를 바꾸는 첫 주(12-27)를 지금의 main 드라이버가 돌릴 경우 그 파일이 없어, 이 티켓이 메우려는 바로 그 주가 구멍으로 남는다. 지난 회차의 네 파일은 main 의 드라이버도 남기고 정리 단계가 지우지 않는다(실측: `2026-12-13` 회차 디렉터리에 `out` 은 없고 앞의 세 파일은 있다 · `clock.switched` 는 0738 뒤의 회차부터 생기고, 없는 회차에는 묻지 않는다). 그래서 다음 회차가 같은 `drift()` 로 다시 계산한다 — 아래 §3 이 «1주는 main 의 스크립트, 2주는 이 브랜치»를 돌린 결과다.

**F3 의 범위.** 판정은 `intake-verify.mjs` 의 `starved` 와 같은 식(`^died on SIGKILL`)이다. 벽시계 장주행에도 같이 걸린다 — kill 된 실행은 결과 줄을 남기지 않아 어느 시계든 그 게임에 대해 말하는 것이 없다. 진행 축(`--only progress`)의 kill 은 손대지 않았다(주간 감시가 쓰지 않는다).

**F3 이 새 구멍을 내지 않게 한 것.** kill 을 `n/a` 로만 바꾸면 가드의 장주행이 매주 kill 돼도 그 행은 «장주행이 없었던 행»으로 읽혀 조용히 지나간다(진짜 멈춤 포함). 그래서 `drift()` 는 «장주행 대상이고 입력이 `ok` 인데 장주행 값이 없는 행»을 미측으로 센다. 지난 세 회차(12-06 · 12-13 · 12-20)의 실제 파일에 이 식을 대 보면 그런 행은 0 이다 — 평소 회차에 헛것을 올리지 않는다.

### 2. 두 주 모의 (Contract 1 · 자가시험의 모래상자를 지우지 않고 읽은 것)

대역의 두 게임: `aaaaaaaaaaaa`(가드 아님 · 새 시계에서만 장주행이 일찍 끝난다) · `1b107b96bf4e`(가드 · 입력이 안 들어가 장주행이 만들어지지 않는다). 둘 다 대역 시계 목록에 `emulated` 다. 0주는 `compat.json` 한 장뿐이고 거기서 `aaaaaaaaaaaa` 의 입력은 `none` 이다 — 그래서 1주에 «탐침이 달라진 행»으로 장주행에 든다.

| | 1주(2026-01-11) | 2주(2026-01-18) |
|---|---|---|
| `long.titles` 의 그 게임 | `aaaaaaaaaaaa 600 - emulated`(탐침이 달라져서) | `aaaaaaaaaaaa 600 - emulated`(탐침은 그대로 · 지난 회차가 접어서) |
| `clock.switched` | `1b107b96bf4e` `aaaaaaaaaaaa` | `1b107b96bf4e` |
| `clock.ran` | `aaaaaaaaaaaa` | (없음) |
| 회차 md 요약 | 퇴행 의심 0행 · 내림 후보 0행(0건) · 시계 전환 차이(참고) 2 | 퇴행 의심 **1행** · 내림 후보 1행(2건) · 시계 전환 차이(참고) 0 |
| 그 게임의 줄 | 참고 표: longplay ok → short · status playable → limited | 후보 표: 같은 두 줄 · 짝 `short` / `limited` · **재현** |
| 원장 줄 | `WIE_REGRESSION_CLEAR pin=32d9c4ea` | `WIE_REGRESSION_SUSPECT n=1 pin=32d9c4ea` |

회차 뒤 `clock.seen` 은 `aaaaaaaaaaaa` 한 줄이다. 장주행이 한 번도 돌지 않은 `1b107b96bf4e` 는 2주에도 «첫 회차»로 남는다(F5).

3주(2026-01-25)는 측정 트리의 `docs/keys/clock.tsv` 에 빈 줄을 더하고 돌렸다: `WIE_REGRESSION_INCOMPLETE stage=tool-pin`(F4).

### 3. 1주를 main 의 스크립트가 돌렸을 때

같은 모래상자에서 1주는 `origin/main` 의 `regression-census.sh` · `regression-diff.mjs` 로, 2주는 이 브랜치의 것으로 돌렸다(스크래치 사본 · 자가시험의 8검사를 그대로 읽었다).

| 검사 | 결과 |
|---|---|
| 1주: 후보 0 · `CLEAR` · 참고 표에 그 줄 | ok |
| 1주: `clock.seen` 에 장주행이 돈 게임만 | FAIL — 두 게임 다 들어 있다(main 의 동작 · F5) |
| 2주: 접혔던 게임이 장주행 대상 | **ok** |
| 2주: `SUSPECT n=1` | **ok** |
| 2주: `clock.switched` 가 `1b107b96bf4e` | FAIL — 비어 있다(위의 결과) |

12-27 회차를 main 의 드라이버가 돌려도, 이 PR 이 01-03 회차 전에 착지하면 12-27 에 접힌 게임은 01-03 에 다시 재어진다. 12-27 의 F5 는 그 회차를 돌린 코드에 달렸다.

### 4. 깨기 (스크래치 사본 · 최종 코드 기준)

| 개악 | `regression-diff` | 드라이버 | 처음 red 가 된 검사 |
|---|---|---|---|
| (대조군 · 무개악) | 35/35 | 8/8 | — |
| `byClock` 의 `ran &&` 제거 (검수 F2) | **34/35** | — | 장주행이 없었던 전환 행의 새 벽은 후보다 |
| 셸 배선 제거: 목록 무시 + `--clock-switched` 누락 (검수 F2) | 35/35 | **2/8** | 1주: 목록의 게임은 장주행 줄에 새 시계가 붙는다 |
| 목록만 무시 | 35/35 | 2/8 | 같음 |
| `candidates` 에만 `--clock-switched` 누락 | 35/35 | 7/8 | 1주: 후보 0(읽은 값 «candidates 1») |
| `report` 에만 `--clock-switched` 누락 | 35/35 | 4/8 | 1주: 참고 표에 그 줄 |
| 지난 회차의 참고를 묻지 않음 (F1) | 35/35 | 6/8 | 2주: 접혔던 게임이 장주행 대상 |
| `clock.seen` 을 다시 `clock.switched` 로 채움 (F5) | 35/35 | 6/8 | 1주: 장주행이 없었던 게임은 «본 것»이 아니다 |
| `clockRan` 이 `ran` 을 보지 않음 (F5) | 34/35 | — | 첫 회차는 그 실행이 있었을 때만 |
| dirty 검사가 `scripts` 만 봄 (F4) | 35/35 | 7/8 | 시계 목록을 고치면 `stage=tool-pin`(읽은 값 `CLEAR`) |
| 장주행을 빚진 행을 미측에 올리지 않음 | 34/35 | — | 입력이 ok 인데 장주행이 없는 행은 미측이다 |
| kill 을 다시 `error` 로 읽음 (F3 · `playability-census`) | — | — | census 자가시험 **72/73** |

`regression-diff` 가 red 면 드라이버 단계는 돌지 않는다(그 칸의 «—»).

### 5. 자가시험

`regression-census.sh selftest` 35/35 + 드라이버 8/8 · `playability-census` 73/73(전 71) · `intake-verify` 84/84 · `report-repro` 62/62 · `play-step` 8/8 · `key-replay-stability` 9/9 · `npm run audit` 통과.

### 6. 남긴 한계

- 다시 재는 것은 한 번이다. 그 회차의 장주행이 kill 되면 그 주의 «미측 행»에 오르고 세 번째 주에는 묻지 않는다(`regression-diff.mjs` 의 `ponytail:` 주석). kill 은 지금까지 관측된 적이 없다(지난 회차 `out` 의 장주행 7건 가운데 0).
- 드라이버 자가시험은 배선을 본다 — 대역 census 라 실제 `--emulated-clock` 실행도 600초 장주행도 없다.
- 12-27 이 실제 첫 전환 주다(`~/wie-regression/clock.seen` 은 지금 0줄이다).

### 7. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 고친 4파일의 본문 전체): BOUNDED 0회 / 0쌍 · SUFFIX-ATTACHED 1회 / 1쌍. SUFFIX-ATTACHED 1회는 `scripts/playability-census.mjs` 의 원래 있던 주석 속 메뉴 항목 이름이고 이 회차가 쓴 글이 아니다. 이 회차가 쓴 글에 코퍼스 게임의 이름은 없다 — 게임은 sha256 앞 12자로만 적었다.

<!-- corpus-name-inflow v1 subjects=4 tree=42260c273d4ba38f B=0/0 P=0/0 S=1/1 -->
