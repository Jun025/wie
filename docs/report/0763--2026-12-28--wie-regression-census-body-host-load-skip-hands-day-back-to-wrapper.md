## [2026-12-28] 주간 감시가 속도 축을 재는 사이 맥이 바빠져도 그 주를 버리지 않는다 — 10분마다 다시 보고, 시작 뒤 90분까지 기다린다 (wie-regression-census-body-host-load-skip-hands-day-back-to-wrapper)

**무엇을**: `scripts/regression-census.sh` 가 속도 축(`perf-watch.sh`) 뒤에 보는 host-load-guard 에 막히면, 종전처럼 바로 `WIE_REGRESSION_SKIPPED` 를 남기고 끝내지 않는다. 10분마다 다시 보고 회복하면 이어서 돈다. 마지막으로 보는 시각은 회차 시작 뒤 90분이고, 그때까지 막히면 종전의 `SKIPPED` 1줄이다. 기다리는 사이 계획 재부팅 드레인이 열리면 바로 끝낸다(`SKIPPED reason=uptime-drain`).

**왜**: ops 쪽 래퍼(ops PR 1990)는 본체를 띄우기 직전에 «그날 돌았다»를 적는다. 본체가 속도 축(20 ~ 40분) 뒤에 스스로 건너뛰면 래퍼의 뒤 슬롯은 다시 보지 않는다 — 래퍼 가드를 지난 뒤 한 시간 안에 포화가 오면 그 주가 통째로 빈다.

**사용자 영향**: 이용자 화면에는 변화가 없다(엔진 크레이트 · wasm 공개 API · `compat.json` · 게임 파일 무접촉 · Rust 변경 0). 운영 쪽 주간 보고가 바쁜 일요일에 한 줄 «건너뜀»으로 끝나는 일이 줄어든다.

- 고친 파일은 `scripts/regression-census.sh`(본체 · 자가시험 · 머리말)와 `AGENTS.md` 의 그 스크립트 항 한 문장(849줄 그대로)이다. 실제 census 는 돌리지 않았다.
- ops 쪽 래퍼와 원장 줄의 이름은 그대로다. 기다리는 동안 원장에는 아무 줄도 남지 않는다.

### 1. 기다림의 끝 — 3시간이 아니라 90분으로 정한 근거

회차 상한 6시간(`WIE_REGRESSION_MAX_SECS`)은 시작 시각부터 세고, 이 변경은 그 상한을 옮기지 않는다. 래퍼의 마지막 슬롯(17:30)이 그날 안(23:30)에 끝난다는 계산이 거기에 걸려 있기 때문이다. 그래서 기다린 만큼 census 가 쓸 시간이 준다.

주간 경로로 돈 여덟 회차 가운데 속도 축의 끝 시각이 남은 일곱(`~/wie-regression/<날짜>/started` · `perf/<날짜>/judge.json` 과 `compat.json` 의 mtime). 11-15 는 `judge.json` 이 없어 둘로 가르지 못했다 — 전체가 2.79h 라 어느 쪽 값에서도 상한 안이다:

| 회차 | 속도 축 | 그 뒤 census | 전체 |
|---|---|---|---|
| 10-25 | 28분 | 2.78h | 3.25h |
| 11-01 | 42분 | 3.36h | 4.06h |
| 11-11 | 21분 | 2.98h | 3.32h |
| 11-29 | 34분 | 4.20h | 4.77h |
| 12-06 | 28분 | 3.31h | 3.77h |
| 12-13 | 27분 | 2.93h | 3.39h |
| 12-20 | 26분 | 2.94h | 3.38h |

| 기다림의 끝(시작 뒤) | census 에 남는 시간 | 일곱 회차 가운데 상한 안에 끝나는 것 |
|---|---|---|
| 3시간(티켓의 기본값) | 3.0h | 4 — 그 넷 가운데 셋은 여유가 4분 이하다(2.93 · 2.94 · 2.98h) |
| 90분 | 4.5h | 7 — 가장 긴 4.20h 에 18분이 남는다 |

- 3시간을 다 기다리고 시작하면 일곱 가운데 셋(11-01 · 11-29 · 12-06)이 상한에 걸린다. 그 회차는 `WIE_REGRESSION_INCOMPLETE` 로 끝나고, 같은 날 다시 돌리는 사람이 없으면 세 시간을 쓰고도 그 주가 빈다.
- 90분이 버리는 것은 작다. `~/logs/perf-sample.csv`(11-26 ~ 12-28 · 8,658 표본)에 가드의 회복 판정을 근사해 다시 돌리면 막힌 구간이 32개다. 90분 안에 끝난 것이 18개, 120분 안이 21개, 180분 안도 21개다 — 3시간이 90분보다 더 살리는 것은 셋이고, 2시간과 3시간 사이에는 하나도 없다. 중앙값은 66분이다.
- 이 근사는 `host-load-gate.conf` 의 값(포화 = 20분 창 전부 idle 5% 미만 · 회복 = 15% 이상 2개 연속 · 45분 창)을 표본에 손으로 적용한 것이다. 도구를 과거 시각으로 다시 돌린 것이 아니다.
- 값은 환경 변수다: `WIE_REGRESSION_GUARD_EVERY`(기본 600초) · `WIE_REGRESSION_GUARD_WAIT`(기본 5400초). `WIE_REGRESSION_GUARD_WAIT=0` 이면 종전 동작(첫 막힘에 건너뜀)이다.
- 속도 축이 길어 가드를 처음 보는 시각이 이미 시작 뒤 80분을 넘었으면 기다리지 않고 건너뛴다(다음 볼 시각이 90분을 넘는다).

### 2. 기다리는 동안 census 락을 쥐지 않는다

- 락(`/tmp/wie-playability-census.lock`)은 census 호출 하나의 것이다. 쥔 쪽은 그 호출의 pid 이고 호출이 끝나면 놓는다(`playability-census.mjs` `hostLock`). 본체는 호출과 호출 사이에 락을 쥐지 않는다.
- 쥐면: 재는 것 없이 최장 90분 동안 이 맥의 다른 census(워커 레인의 측정)가 전부 선다. 본체 셸이 쥐면 본체 자신의 census 호출도 그 락을 기다리게 되므로 넘겨주는 코드가 더 든다.
- 안 쥐면: 기다리는 사이 다른 census 가 시작할 수 있다. 회복한 뒤 본체의 첫 호출이 그 census 의 진행 중인 호출 하나(≤ 약 15분 + 돌던 한 판)를 기다린다. 이 기다림은 종전에도 있던 것이다.
- build-slot 임대도 기다리는 동안에는 받지 않는다. 아래 스윕들은 종전대로 임대로만 조절한다 — 이 대기는 회차를 시작할지 정하는 문이고, 스윕 드라이버 안의 폴링(`CLAUDE.md` «측정 스윕» ⒞)이 아니다.

### 3. 재부팅 드레인

- 표식은 ops 의 `~/orchestrator/events/.dispatch-pause-uptime` 이다(래퍼의 가드 ①이 보는 그 파일 · seam `WIE_REGRESSION_DRAIN`).
- 가드가 한 번이라도 막은 뒤부터 본다. 막힌 자리에 열려 있으면 잠들지 않고 끝내고, 잠든 사이 열렸으면 그 자리에서 호스트가 회복했어도 시작하지 않는다.
- 한 번도 기다리지 않은 회차는 드레인을 보지 않는다. 시작 전의 드레인은 래퍼가 본다 — 이 경로는 종전과 같다.

### 4. 원장 줄

| 경우 | 줄 |
|---|---|
| 회복해 이어서 돈 회차 | 종전의 결말 1줄(`CLEAR` · `SUSPECT` · `INCOMPLETE`) — 기다렸다는 줄은 없다 |
| 상한까지 막힘 | `WIE_REGRESSION_SKIPPED reason=host-load date=<일> (이번 주 건너뜀 · 시작 뒤 5400s 까지 <n>번 봤다)` |
| 드레인 | `WIE_REGRESSION_SKIPPED reason=uptime-drain date=<일> (이번 주 건너뜀 · host-load 를 기다리던 중 재부팅 드레인 · <n>번 봤다)` |

- 머리(`WIE_REGRESSION_SKIPPED reason=host-load date=`)는 종전과 같고 괄호 안에만 본 횟수가 붙었다.
- 회차 md 의 «걸린 시간»은 시작부터 세므로 기다린 시간이 들어간다. 얼마나 기다렸는지는 launchd 로그의 `host busy (look <n>)` 줄에만 남는다.

### 검증

- `bash scripts/regression-census.sh selftest` 62/62(전 57), rc 0. 새 다섯은 가짜 가드(한 번 볼 때마다 정해 둔 답을 하나씩 낸다)와 가짜 속도 축으로 주간 경로를 태운다:
  - 막힘 → 막힘 → 회복: 속도 축 1번 · 가드 3번 · census 가 돌고 원장은 `WIE_REGRESSION_CLEAR` 1줄.
  - 끝까지 막힘(1초 간격 · 상한 5초): 2번 이상 보고 `SKIPPED reason=host-load` 1줄 · census 0.
  - 막힌 자리에 드레인: 가드 1번 · `SKIPPED reason=uptime-drain` 1줄(간격 30초를 자지 않는다).
  - 잠든 사이 드레인이 열리고 같은 자리에서 회복: 시작하지 않는다.
  - 기다린 적 없는 회차에 드레인 표식: 종전대로 돈다.
- 개악 넷(스크래치 워크트리의 사본에 한 줄씩 · 각각 자가시험 전체):

  | 개악 | 결과 |
  |---|---|
  | 첫 막힘에 바로 건너뜀(종전 동작) | 59/62 — «막힘 → 막힘 → 회복» · «끝까지 막힘» · «잠든 사이 드레인» red |
  | 상한 없음 | 61/62 — «끝까지 막힘» red(`WIE_REGRESSION_CLEAR` 가 나온다) |
  | 드레인을 보지 않음 | 60/62 — 드레인 둘 red |
  | 기다린 적 없어도 드레인을 봄 | 61/62 — «기다린 적 없는 회차» red |

- 커밋 전 게이트(이 맥 · `build-slot`): `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · wasm clippy 둘 · `RUST_MIN_STACK=4194304 cargo test --all`(test result 89줄 전부 ok) · `cargo +beta clippy --all -- -D warnings`, 전부 rc 0. `npm run audit` 통과. `check-docs-report-serial` · `check-worklog-json` · `check-doc-liveness-parity` OK.
- 자가시험은 CI 에서 돌지 않는다(`.github/` 에 이 스크립트를 부르는 잡 0) — PR 의 green 은 위 수치를 덮지 않는다.

### 남기는 것

- 속도 축 자신의 가드는 그대로다. 래퍼 가드와 같은 표본을 몇 초 뒤에 보는 것이라 거기서 갈리는 일은 드물지만, 갈리면 그 주의 속도 감시는 종전대로 `WIE_PERF_SKIPPED` 다.
- 드라이버는 래퍼가 레인 트리(`~/work/otterpebble/wie`)의 것을 실행한다(`0759` 의 F3). 착지 뒤 그 트리가 새 main 이어야 다음 일요일 회차에 이 변경이 돈다.
- `CLAUDE.md` «측정 스윕» ⒞의 괄호(«hold-mode 는 observe 라 그 폴링은 아무것도 기다리지 않는다»)는 지금의 가드와 맞지 않는다. `host-load-guard` 머리주석대로 `--status --recovered` 는 observe 에서도 포화면 rc 1 이다. 그 줄은 고치지 않았다.
- 후속 제안 0.

### 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 3파일의 본문 전체): 유입 10쌍(BOUNDED 20회) + 판단 필요 0쌍(SUFFIX-ATTACHED 0회) · PREFIX-EMBEDDED 0. BOUNDED 는 전부 `AGENTS.md` 에 이미 있던 커밋된 시험 픽스처 이름과 시험 파일 이름 한 곳이다 — 이 회차가 더한 줄에 걸린 것은 0 이다.

<!-- corpus-name-inflow v1 subjects=3 tree=a4f4e05a26df28ac B=20/10 P=0/0 S=0/0 -->
