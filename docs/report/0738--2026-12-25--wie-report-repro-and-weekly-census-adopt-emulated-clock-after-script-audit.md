## [2026-12-25] 신고 재현과 주간 퇴행 감시가 대본을 확인한 게임을 새 시계로 돌린다 — `docs/keys/clock.tsv` (wie-report-repro-and-weekly-census-adopt-emulated-clock-after-script-audit)

**무엇을**: `docs/keys` 의 대본 가운데 0734 가 보지 않은 9개를 `wie_validate --emulated-clock` 으로 3번씩 돌려 목적지에 닿는지 봤고, 0734 가 «부팅 대기가 모자라다»고 적은 두 대본은 그 대기를 대본 머리에 적어 다시 3번씩 돌렸다. 확인된 게임을 `docs/keys/clock.tsv` 에 올렸다. `scripts/report-repro.mjs run` 은 그 목록의 게임을 인자 없이 새 시계로 돌리고, 주간 감시(`scripts/regression-census.sh`)는 그 게임의 장주행을 새 시계로 돌린다. 목록에 없는 게임은 전과 같이 벽시계다.

**왜**: 0734 의 표에서 벽시계 실행 75회는 모두 `PASS` 였는데 여럿이 다른 화면에서 끝났다. 총괄이 그 표를 보고 기본 시계를 옮기기로 정했다 — 단 대본이 새 시계에서 목적지에 닿는 것을 본 게임만.

**사용자 영향**: 이용자 화면에는 변화가 없다(엔진 크레이트 · wasm 공개 API · 게임 파일 무접촉). 운영 쪽에서는 목록의 13게임에 대한 신고 재현이 호스트가 바빠도 같은 화면을 낸다.

- 시작점 `origin/main` `0f83e908c`. Rust 변경은 0 이고, 측정에 쓴 `wie_validate` 는 그 트리의 release 다.
- 모든 실행은 인터프리터(`WIE_AOT=off`) · 동시 3 이하다. 게임은 sha256 앞 12자로만 적는다.
- 이 Mac 은 측정 내내 idle 0~0.1% 였다(load1 91~253). 한가한 조건은 이번에도 없다.

### 1. 대본 감사 — 새 시계 · 3번씩

`node scripts/key-replay-stability.mjs run <out> --games <목록> --runs 3 --emulated-clock` 의 `table` 출력에 대본 길이와 내가 읽은 마지막 화면을 붙였다. 검증기에 준 인자는 `--emulated-clock` 뿐이다(`--boot-secs` 없음). `same pixels` 는 바이트까지 같은 마지막 화면의 수다.

| 대본 | 게임 | 대본 길이(새 시계 초) | load1 | same screen | same pixels | 키 | 판정 | 벽시계 초(중앙) | 닿은 화면 |
|---|---|---|---|---|---|---|---|---|---|
| `battlemonster-village` | LGT a30bbe008b5e | 739 | 241→106 | 3/3 | 3/3 | 99/99×3 | PASS×3 | 448.4 | 마을을 지나 집 안(대본의 끝) |
| `ktf-5891a0c5d595-night` | KTF 5891a0c5d595 | 257 | 253→241 | 3/3 | 3/3 | 38/38×3 | PASS×3 | 116.1 | 밤의 들판(게임 안 시각 자정 · 지도가 보인다) |
| `lgt-1a69522a7d43-online-register` | LGT 1a69522a7d43 | 85 | 253→241 | 3/3 | 3/3 | 12/12×3 | PASS×3 | 93.8 | 등록 물음 → «연결에 실패하였습니다» → 메인 메뉴(§2 의 걸음별 캡처) |
| `lgt-2a8a3dcd07eb-slot-select` | LGT 2a8a3dcd07eb | 72 | 253→241 | 3/3 | 3/3 | 16/16×3 | PASS×3 | 144 | 슬롯 고르기 화면 |
| `lgt-2a8a3dcd07eb-sound-after-logo` | LGT 2a8a3dcd07eb | 82 | 106→104 | 3/3 | 3/3 | 26/26×3 | PASS×3 | 28 | 플레이 화면 · 소리 재생 9회(§2) |
| `lgt-595a443e1c16-club-event-match` | LGT 595a443e1c16 | 277 | 241→106 | 3/3 | 3/3 | 57/57×3 | PASS×3 | 720.4 | 코트의 경기 → 경기가 끝나 클럽으로 돌아온 화면(기록 쓰기 8회 — 대본 머리말의 «고쳐졌으면 4 초과» · §2) |
| `lgt-a23f3c9fc2cb-character-select` | LGT a23f3c9fc2cb | 48 | 253→241 | 3/3 | 3/3 | 10/10×3 | PASS×3 | 246.1 | 셋째 캐릭터를 정한 뒤의 여는 이야기 |
| `lgt-acc4215b7ec0-help` | LGT acc4215b7ec0 | 56 | 253→241 | 3/3 | 3/3 | 6/6×3 | PASS×3 | 227.5 | 게임설명 1/7 쪽 |
| `wec-match-menu-continue` | LGT 70d709c40e10 | 92 | 253→241 | 3/3 | 3/3 | 15/15×3 | PASS×3 | 77 | 대국 메뉴 → 계속하기 → 판(두 번 · §2 의 걸음별 캡처) |

27회 모두 게임마다 마지막 화면의 sha256 · 그린 횟수 · `emulated_ms` 가 같다. 9개 가운데 고쳐야 닿은 대본은 없다.

`lgt-acc4215b7ec0-help` 의 머리말은 «한가한 호스트에서만 닿는다 · 부하(125~300)에서는 06 걸음이 게임설명에 못 닿는다»고 적혀 있다. 새 시계에서는 load1 253 에서 세 번 모두 닿았다.

**0734 가 «목적지 앞에 선다»고 적은 두 대본**은 부팅 대기를 대본 머리에 `WAIT:27.5` 로 적었다(첫 키가 30.3초 — `--boot-secs 30` 을 줬을 때와 같은 자리). 인자 없이 다시 3번씩 돌렸다.

| 대본 | 게임 | 대본 길이 | load1 | same pixels | 키 | 판정 | 벽시계 초(중앙) | 닿은 화면 |
|---|---|---|---|---|---|---|---|---|
| `skt-55c453b46254-start` | SKT 55c453b46254 | 73 | 104→91 | 3/3 | 9/9×3 | PASS×3 | 3.7 | 본 게임 안내 대화(0734 에서는 0/10 — 새 게임 확인 창) |
| `ktf-739c7657c1f2-town` | KTF 739c7657c1f2 | 141 | 104→91 | 3/3 | 18/18×3 | PASS×3 | 42.2 | 첫 마을 · 주민의 첫 대사(0734 에서는 0/10 — 슬롯 고르기) |

**새 시계의 1초는 벽시계 몇 초였나**: 0.05(SKT 55c453b46254) 부터 5.1(LGT a23f3c9fc2cb — 48초 대본이 246초)까지다. 이 호스트는 idle 0% 라 게임이 해야 할 일을 다 하려면 그만큼 걸린다 — 벽시계 실행은 그 일을 덜 하고 끝난 것이다.

### 2. 목록과 `report-repro.mjs run`

`docs/keys/clock.tsv` — `<sha12>\t<emulated|wall>\t<이유>`, 게임마다 한 줄. **옮긴 게임 13 · 벽시계로 남긴 게임 0.** 13 = 0734 가 본 다섯(셋은 그대로, 둘은 위의 부팅 대기를 적은 뒤) + 이번의 여덟(대본 아홉). 목록에 없는 게임은 대본을 확인한 적이 없는 게임이고 벽시계 그대로다.

`report-repro.mjs run` 이 바뀐 것:

| 경우 | 전 | 후 |
|---|---|---|
| 목록이 `emulated` 라 적은 게임 · 시계 인자 없음 | 벽시계 | 새 시계. `repro.json` 의 `recipe.clock: emulated` · `recipe.clock_from: docs/keys/clock.tsv` |
| 위 게임의 `docs/keys` 대본이 `--secs`(90)보다 길다 | 90초에서 자른다 | 끝까지 돌린다(짧으면 전처럼 `--secs` 까지 진행 키로 채운다) |
| 위 게임 + `--wall-clock`(새 인자) | — | 벽시계 · 전과 같이 자른다 |
| 목록이 `wall` 이라 적었거나 목록에 없는 게임 | 벽시계 | 벽시계(`--emulated-clock` 을 주면 새 시계 — 전과 같다) |
| `--wall-clock` 과 `--emulated-clock` 을 함께 | — | 아무것도 돌리지 않고 rc 2 |

대본을 끝까지 돌리게 한 이유: 목록은 «대본이 목적지에 닿는다»는 확인인데, 90초에서 자르면 180초 · 739초짜리 대본은 도구 안에서 목적지에 닿지 못한다. 저장 신고(`save`)의 재시작 자리(실행의 2/3)는 그대로 뒀다.

**연습 묶음으로 도구를 실제 게임에 돌렸다**(저장소 밖 스크래치 · `report-repro.mjs run <묶음> --no-fetch` · 시계 인자 없음):

| 묶음의 게임 | 대본을 고른 길 | `recipe.clock` · `clock_from` | 실행 길이 · 키 | 마지막 화면 |
|---|---|---|---|---|
| KTF 739c7657c1f2 | 이름의 sha 로 `docs/keys` 에서 | `emulated` · 목록 | 141초(90초에서 잘리지 않음) · 18/18 | §1 의 세 번과 같은 sha256 |
| SKT 55c453b46254 | 같은 길 | `emulated` · 목록 | 90초(대본 73초 + 진행 키) · 34/34 | 안내 대화를 지난 화면 |
| LGT 1a69522a7d43 | 같은 길 | `emulated` · 목록 | 91초 · 18/18 | 걸음 10 = 등록 물음 · 걸음 12 = «연결에 실패하였습니다» |
| LGT 70d709c40e10 | `--keys docs/keys/wec-match-menu-continue.keys` | `emulated` · 목록 | 92초 · 15/15 | §1 과 같은 sha256 · 걸음 17 = 대국 메뉴 · 걸음 19 = 판 |
| LGT 2a8a3dcd07eb | `--keys …sound-after-logo.keys` | `emulated` · 목록 | 82초 · 26/26 | §1 과 같은 sha256 · 소리 재생 9회(MIDI 이벤트 11,834) |
| LGT 595a443e1c16 | 같은 길 | `emulated` · 목록 | 277초(잘리지 않음) · 57/57 | §1 과 같은 sha256 · 걸음 50 · 68 = 코트 위 · `run.db.writes` 8 |

이름에 sha 가 없는 두 대본(`battlemonster-village` · `wec-match-menu-continue`)은 도구가 스스로 고르지 못한다 — 전과 같다. `--keys` 로 주면 목록이 시계를 고른다.

### 3. 주간 감시

**바뀐 것**: `regression-census.sh` 가 장주행 목록(`long.titles`)의 줄에 넷째 낱말 `emulated` 를 적고(측정 트리의 `docs/keys/clock.tsv` 를 읽는다), `playability-census.mjs run --titles` 가 그 낱말이 있는 게임의 600초 실행에 `--emulated-clock` 을 넘긴다. 짝 재측도 같은 시계다. census 가 스스로 도는 경로(`compat.json` 을 다시 내는 측정)는 그 낱말을 쓰지 않아 그대로다.

**그대로 둔 것**: 30초 탐침 A · B 는 모든 게임에서 벽시계다. A 는 속도를 재는 실행이고(`--pacing`), 둘 다 목적지가 있는 대본이 없다. 속도 축(`perf-watch.sh`)도 그대로다.

**전환 주의 규칙**: 장주행을 처음 새 시계로 잰 회차에는, 그 실행만이 내릴 수 있는 축(`longplay` · `sound` · 탐침 축이 내려가지 않은 `status`)의 내림을 후보로 세지 않고 회차 파일의 «시계 전환 차이(참고)» 절에 적는다 — `compat.json` 의 값은 벽시계로 잰 것이기 때문이다. 누가 그 회차를 지났는지는 `~/wie-regression/clock.seen` 에 남고, 다음 회차부터는 센다. 탐침 축의 내림은 전환 주에도 센다.

**같은 커밋을 두 번 돌린 주간 감시**: `WIE_REGRESSION_HAND=1 bash scripts/regression-census.sh` 를 커밋 `b99b4765c`(이 브랜치의 도구 · 검증기는 그 트리의 release)에서 두 번 돌렸다. 따로 둔 뿌리 · 장부 줄 없음 · 코퍼스는 주간 감시가 매주 장주행을 돌리는 가드 7게임이다(그 가운데 목록의 게임이 둘 — LGT 1b107b96bf4e · LGT a30bbe008b5e). 둘째 회차는 첫 회차를 «지난 회차»로 읽는다(`clock.seen` 에 두 게임이 이미 있어 전환 주 규칙이 걸리지 않는 회차다).

| sha12 | 시계 | compat(기준) status · 축 | 1회차 | 2회차 | 행 차이 | 장주행 1 · 2: paints · 소리 재생 · emulated_ms | 20초 캡처 같은 수 |
|---|---|---|---|---|---|---|---|
| 13d7e3c21856 | wall | playable · ok/ok/ok/ok/ok/ok | playable · ok/ok/ok/ok/ok/n/a | playable · ok/ok/ok/ok/ok/n/a | 0 | 5621 · 5 · - / 5918 · 5 · - | 0/29 |
| 1b107b96bf4e | emulated | playable · ok/ok/ok/ok/ok/ok | playable · ok/ok/ok/ok/ok/n/a | playable · ok/ok/ok/ok/ok/n/a | 0 | 9969 · 412 · 600000 / 9969 · 412 · 600000 | 29/29 |
| 49ade89578c5 | wall | playable · ok/ok/ok/ok/ok/ok | playable · ok/ok/ok/ok/ok/ok | playable · ok/ok/ok/ok/ok/ok | 0 | 12021 · 2 · - / 10476 · 2 · - | 23/29 |
| 4ece6eeeaa04 | wall | playable · ok/ok/ok/ok/ok/ok | playable · ok/ok/ok/ok/ok/n/a | playable · ok/ok/ok/ok/ok/ok | **다름** | 4555 · 2 · - / 4610 · 2 · - | 13/29 |
| a30bbe008b5e | emulated | playable · ok/ok/ok/ok/ok/ok | playable · ok/ok/ok/ok/ok/n/a | playable · ok/ok/ok/ok/ok/n/a | 0 | 10431 · 16 · 600000 / 10431 · 16 · 600000 | 29/29 |
| b475b6399684 | wall | playable · ok/ok/ok/ok/ok/ok | playable · ok/ok/ok/ok/ok/n/a | playable · ok/ok/ok/ok/ok/n/a | 0 | 8932 · 218 · - / 12442 · 6 · - | 0/29 |
| ddd885583b15 | wall | playable · ok/ok/ok/ok/ok/ok | playable · ok/ok/ok/ok/ok/ok | playable · ok/ok/ok/ok/ok/ok | 0 | 7174 · 18 · - / 16906 · 19 · - | 0/29 |

- 두 회차의 끝줄은 둘 다 `WIE_REGRESSION_CLEAR pin=b99b4765` · 의심 0 · 후보 0 이다. **옮긴 두 행은 두 회차의 차이가 0 이다** — 행(상태 · 여섯 축)이 같고, 600초 장주행의 틱(3,210,386 · 2,356,708) · 그린 횟수 · 소리 재생 수 · 20초마다의 캡처 29장이 전부 같다(벽시계로는 213초와 182초 · 387초와 176초가 걸렸다 · load1 110~232). 벽시계로 돈 다섯 행은 상태와 판정 축이 두 회차에서 같았지만 실행은 같지 않았다: 캡처가 0/29 · 0/29 · 0/29 · 13/29 · 23/29 장만 같고, LGT b475b6399684 는 소리 재생이 218회와 6회였고, KTF 4ece6eeeaa04 는 `speed` 가 `n/a` 와 `ok` 로 갈렸다(비교 규칙이 세지 않는 칸이다).
- 축은 `boot/render/input/longplay/sound/speed` 순이다. `speed` 의 `n/a` 는 벽시계 탐침이 바쁜 호스트에서 낸 값이고 비교 규칙이 세지 않는다(`regression-diff.mjs` 머리말).
- **기준값을 새 시계로 다시 잰 것**: 옮긴 두 가드의 장주행 행은 새 시계에서 두 번 모두 `compat.json` 의 값(`longplay ok` · `sound ok` · `playable`)과 같다. 그래서 전환 주에 «참고»로 빠질 차이가 실제로는 없었다. 규칙 자체는 첫 회차의 실제 파일에 LGT a30bbe008b5e 의 행만 손으로 낮춘 사본(`longplay short` · `sound silent` · `limited`)을 대조해 봤다: 전환 목록을 주면 후보 0 · «시계 전환 차이(참고)» 3건, 주지 않으면(= 다음 회차) 후보 1행 3건.
- LGT a30bbe008b5e 의 주간 장주행은 `game_lab/recipes-sound` 의 대본을 앞에 붙인다(벽시계에서 쓴 대본이다). 새 시계에서 키 83/999 · 그리기 10,431 · 소리 재생 16회로, 12-20 정기 회차의 벽시계 기록(83/999 · 10,405 · 16회)과 같은 자리까지 갔다.
- 목록의 나머지 11게임은 가드가 아니라서 주간 감시가 장주행을 돌리는 것은 탐침 축이 지난 회차와 달라진 주뿐이다. 그 게임들의 600초 장주행은 새 시계로 재지 않았다 — 처음 도는 주에 전환 주 규칙이 걸린다.
- 전체 429게임의 정기 회차(지난 회차 3.4시간)는 두 번 돌리지 않았다. 탐침은 바뀌지 않았고 바뀐 것은 장주행의 시계뿐이다.

### 4. 발견

1. **감사한 대본 11개(이번 9 + 부팅 대기를 적은 2)는 모두 새 시계에서 목적지에 닿았다.** 벽시계로 남긴 게임은 없다.
2. **새 시계의 실행은 바쁜 호스트에서 벽시계 실행보다 오래 걸릴 수 있다.** LGT a23f3c9fc2cb 는 새 시계 1초에 벽시계 5.1초, LGT acc4215b7ec0 은 4.1초였다(load1 253). 주간 감시의 600초 장주행이 그 비율이면 한 실행이 50분이다. census 의 kill 타이머는 `초 × 10 + 300`(6,300초)이라 끊기지는 않지만, `build-slot --long` 임대 1건의 목표(30분)를 넘는다 — 0734 §8-A F6 과 같은 관찰이다. 주간 감시는 호스트가 바쁘면 건너뛰므로(`host-load-guard`) 정기 실행에서 이 비율이 나올지는 재지 못했다.
3. **`report-repro.mjs run` 은 `docs/keys` 대본을 90초에서 잘랐다.** 이름에 sha 가 든 대본 12개 가운데 넷(141 · 180 · 257 · 277초)이 그보다 길다. 목록의 게임에서는 이제 끝까지 돈다. 목록 밖 게임과 `game_lab/recipes-*` 는 전과 같다.
4. `docs/keys` 의 두 대본은 이름에 sha 가 없어 도구가 고르지 못한다(§2). 이름을 바꾸지 않았다 — `AGENTS.md` 와 여러 회차 기록이 그 이름을 가리킨다.

### 5. 검증

| 검사 | 결과 |
|---|---|
| `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · wasm32 clippy 둘 · `cargo +beta clippy --all -- -D warnings` | 다섯 다 rc 0 |
| `RUST_MIN_STACK=4194304 cargo test --all` | rc 0 · `test result: ok` 88줄 · 통과 1,201 · 실패 0 |
| `node scripts/report-repro.mjs selftest` | 62/62(main 의 56 + 6: 목록의 게임은 묻지 않아도 새 시계 · 대본을 끝까지 · `--wall-clock` · 목록 밖과 `wall` 은 벽시계 · 두 인자를 함께 주면 거절 · 커밋된 목록의 모양) |
| `node scripts/regression-diff.mjs selftest`(= `bash scripts/regression-census.sh selftest`) | 32/32(26 + 6: 전환 주의 내림은 참고 · 다음 회차에는 후보 · 탐침 축 내림은 그 주에도 후보 · 장주행 밖의 행은 그대로 · 회차 파일의 절과 수 · 넷째 낱말) |
| `node scripts/playability-census.mjs selftest` | 71/71(70 + 1: `--titles` 줄의 넷째 낱말) |
| `node scripts/play-step.mjs selftest` | 8/8 |
| `node scripts/intake-verify.mjs selftest` · `key-replay-stability.mjs selftest`(이 변경이 고치지 않은 두 파일 · main 을 머지한 뒤 세 번씩) | 83/84 · 84/84 · 83/84 · 8/9 · 9/9 · 9/9 — 아래 |
| `npm run audit` · `check-doc-liveness-parity.mjs` · `check-engine-runner-fixtures.mjs` · `check-docs-report-serial.mjs` | `AUDIT PASSED` · OK · OK · OK |

- 게이트는 세 번 돌렸다: 코드 변경을 마친 트리 · 첫 커밋(`b99b4765c`)에 이 기록의 초안만 더한 트리 · main 을 머지한 트리(`6716e067f`). 세 번 모두 위와 같다. Rust 변경은 0 이다.
- main 을 한 번 머지했다(rebase 아님 · 충돌 0): 이 회차 도중 #761 이 착지해 `scripts/report-repro.mjs` · `intake-verify.mjs` · `key-replay-stability.mjs` 를 고쳤고 보고 번호 0736 을 먼저 썼다. 이 기록은 0736 → 0738 로 옮겼다(0737 은 열린 PR #762 의 것). 첫 두 커밋의 제목에는 0736 이 남아 있다.
- `intake-verify.mjs selftest` 의 떨어진 경우는 «`wie_identify` 가 시간을 넘기면 stderr 가 던진 것에 남는다»다(셋째 실행에서 이름을 봤다 · 첫 실행의 것은 이름을 남기지 못했다). 500ms 뒤에 죽이는 가짜 스크립트가 그 안에 한 줄을 찍어야 통과하는 경우이고 load1 167~216 에서 돌렸다. `key-replay-stability.mjs selftest` 의 첫 실행 1건도 이름을 남기지 못했다. 두 파일 모두 이 변경이 고치지 않았고, 머지 전 트리에서는 78/78 · 7/7 이었다.
- `report-repro.mjs` 의 새 경우 가운데 둘은 고치기 전 red 임을 봤다: «끝까지 돌린다»를 뺀 사본에서 60/61, «목록이 시계를 고른다»를 뺀 사본에서 59/61. `regression-diff.mjs` 와 `playability-census.mjs` 의 새 경우는 이번에 생긴 인자와 함수를 부른다.
- `regression-census.sh` 의 `with_recipes` 가 목록 밖 가드 다섯에 내는 줄은 12-20 정기 회차의 `long.titles` 와 글자까지 같다(목록의 둘에만 `emulated` 가 붙는다).
- 손으로 돌리는 회차를 위해 `WIE_REGRESSION_HAND=1` 을 더했다: 속도 축과 호스트 부하 건너뛰기를 하지 않는다. 정기 실행(인자 · 환경 변수 없음)의 경로는 그대로다.
- `AGENTS.md` 는 `report-repro.mjs` 항 끝에 한 문장을 더했다. 줄 수는 849 그대로다(상한 850).
- 측정이 남긴 것: 스크래치의 캡처와 연습 묶음은 스크래치와 함께 지웠다. 표를 다시 낼 수 있는 원자료(게임 바이트 · 캡처 없음)는 `~/orchestrator/reports/evidence/wie-report-repro-and-weekly-census-adopt-emulated-clock-after-script-audit/` 에 있다.
- proposals 0. `docs/player-updates` 항목 없음(게임이 도는 방식은 바뀌지 않았다).

### 6. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 고친 10파일의 본문 전체 — main 을 머지한 뒤 다시 돌렸다): BOUNDED 25회 / 14쌍 · SUFFIX-ATTACHED 1회 / 1쌍. 이 회차가 새로 쓴 것은 0회다 — 25회는 전부 원래 있던 글의 커밋된 픽스처 이름이고(`AGENTS.md` 20 · `scripts/report-repro.mjs` 5 — 도구는 고친 파일의 전체를 읽는다), SUFFIX-ATTACHED 1회는 `scripts/playability-census.mjs` 의 원래 있던 주석 속 메뉴 항목 이름이다. 코퍼스 게임의 이름은 이 회차가 쓴 글에 없다 — 게임은 sha256 앞 12자로만 적었고, `docs/keys/clock.tsv` 의 이유 칸은 이미 저장소에 있는 대본 파일 이름만 쓴다.

<!-- corpus-name-inflow v1 subjects=10 tree=acfcd074a1e1880c B=25/14 P=0/0 S=1/1 -->
