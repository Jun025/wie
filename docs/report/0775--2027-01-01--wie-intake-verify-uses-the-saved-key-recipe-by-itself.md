## [2027-01-01] 목록 밖 게임을 다시 판정할 때 `docs/keys/` 에 그 판의 대본이 있으면 판정 도구가 스스로 쓴다 — 고친 판 `1379b56de66e` 가 `--keys` 없는 호출에서 `needs-play` 가 아니라 `playable` 로 나온다 (wie-intake-verify-uses-the-saved-key-recipe-by-itself)

**무엇을**: `scripts/intake-verify.mjs` 가 `--keys` 없이 불렸을 때, 판의 sha256 앞 12자가 이름에 든 `docs/keys/*.keys` 가 있으면 그 대본으로 진도 실행과 장주행 실행을 만든다. 시계는 `docs/keys/clock.tsv` 가 그 판을 적은 쪽이다. 대본을 찾는 규칙과 시계 규칙은 `scripts/report-repro.mjs` 에서 함수 둘(`savedScripts` · `titleClock`)로 꺼내 두 도구가 같이 쓴다. `verify.json` 의 `play` 에 `recipe_source` 와 `clock_from` 을 더했다.

**왜**: 발권 `wie-intake-verify-uses-the-saved-key-recipe-by-itself`. PR 791 의 회신이 «`bin/fp-report-autopilot` 의 수정 뒤 재확인은 `--keys` 없이 부르므로 고친 판이 `needs-play` 로 나올 것이다»를 읽어서 적었고, 돌려 본 것은 아니었다.

**사용자 영향**: 고친 판을 다시 판정하는 호출이 그 판을 `playable` 로 내면, 파일을 올린 이용자가 «이제 됩니다» 안내를 사람이 한 번 더 손으로 플레이하기를 기다리지 않고 받는다. 대본이 없는 판의 판정은 달라지지 않는다. 엔진 코드는 건드리지 않았다.

### 1. 먼저 돌려 확인했다

PR 791 은 아직 열려 있다. 그 head `f1a51f3d7ba62a7c0344e8a87a97ad47f3d28821` 을 스크래치 작업 트리로 꺼내고, 같은 커밋으로 지은 release `wie_validate` · `wie_identify` 로 쟀다. 호출은 autopilot 의 재확인이 쓰는 꼴 그대로다(`verify.json` 이 있는 묶음 → `<묶음> --force`, `--keys` 와 시계 지시 없음 — `bin/fp-report-autopilot` 의 `cmd_intake_verify`).

고치기 전의 도구(그 head 의 `scripts/` 그대로):

```
intake-verify: 1379b56de66e needs-play [play-not-reached] 1502.8s
intake-verify: judged 1/1 {"needs-play":1} · per file 1502.8s median · 1502.8s max · 1503s emulator time · 1504s wall in 1 call (lease waits included)
verdict needs-play ['play-not-reached'] wiePin f1a51f3d7ba62a7c0344e8a87a97ad47f3d28821
axes {"boot": "ok", "render": "ok", "input": "ok", "longplay": "unknown", "sound": "ok", "speed": "ok", "progress": "stuck"}
play {"reached": false, "by": "generic-keys", "window_secs": 600, "last_new_secs": 40, "stall_secs": 560, "distinct_screens": 3, "recipe": null}
```

앞 회신이 읽은 대로다. 그 판의 대본 `docs/keys/ktf-1379b56de66e-field.keys` 는 같은 트리에 있었고 도구는 찾지 않았다. 진도 실행 둘(`P` · `P2`)이 각각 10분씩 벽시계로 돌아 25분이 걸렸다(시작 때 load1 41.5).

### 2. 고친 것

- `report-repro.mjs` 의 `chooseKeys` 안에 있던 «`docs/keys` 에서 sha 앞 12자가 든 `.keys` 를 이름 순으로» 를 `savedScripts(sha12, dir)` 로, `run` 안에 있던 «`clock.tsv` 가 `emulated` 로 적었고 호출이 시계를 말하지 않았으면 그 시계» 를 `titleClock(sha12, o)` 로 꺼냈다. `run` 은 그 둘을 불러 종전과 같은 값을 낸다(`report-repro.mjs selftest` 79/79 — 대본 선택과 시계의 기존 시험 그대로).
- `intake-verify.mjs` 는 `--keys` 가 없을 때 `savedScripts` 의 첫 대본을 `--keys` 로 받은 것과 같은 자리에 놓는다(진도 정책과 장주행 루프의 앞). 키가 화면을 바꾸지 못한 판(`input-none`)에서도 `--keys` 처럼 대본을 돌린다. 시계는 `titleClock` 이 정한다. `--keys` 를 준 호출은 종전 그대로다 — 그 대본을, 호출이 준 시계로.
- 대본이 «저장에서 시작한다»고 적은 것은 쓰지 않는다. 적는 자리는 대본의 한 줄 `# needs: save` 다(`docs/keys/README.md`). 목록 밖 묶음은 게임 파일 하나뿐이고 저장이 따라오지 않는다. 지금 그 줄이 필요한 대본은 둘이고(`lgt-13d7e3c21856-field-menu.keys` · `ktf-c36cbe78011f-milking.keys` — 머리말이 «It needs a save» 라고 적어 둔 둘), 이 PR 이 그 줄을 넣었다. 첫 대본이 그런 것이면 이름 순으로 다음 것을 본다.
- `verify.json` 의 `play` 는 종전에 대본의 본문(`recipe`)만 남겼고 어느 파일인지는 없었다. 대본으로 돈 실행에 `recipe_source`(`arg` = `--keys` · `docs/keys/<파일>` = 도구가 스스로 고른 것)를, 시계를 목록이 골랐을 때 `clock_from: docs/keys/clock.tsv` 를 더했다. `report-repro.mjs` 의 `repro.json` 이 쓰는 낱말과 같다. 기본 키로 돈 실행에는 두 칸을 쓰지 않는다.
- `--keys-dir <디렉터리>` 로 대본과 `clock.tsv` 를 읽는 자리를 옮길 수 있다(자가 시험이 쓴다). 둘 다 없는 디렉터리를 주면 모든 판이 기본 키로 돈다.

### 3. 전후 — `1379b56de66e`

같은 호출(`<묶음> --force`), 같은 엔진, 같은 작업 트리에 이 PR 의 `scripts/intake-verify.mjs` · `scripts/report-repro.mjs` 를 놓은 뒤(두 트리의 `git diff -- scripts` 해시가 같다: `0359f36108901c22`):

```
intake-verify: 1379b56de66e playable 129.1s
intake-verify: judged 1/1 {"playable":1} · per file 129.1s median · 129.1s max · 129s emulator time · 814s wall in 1 call (lease waits included)
verdict playable [] wiePin f1a51f3d7ba62a7c0344e8a87a97ad47f3d28821
axes {"boot": "ok", "render": "ok", "input": "ok", "longplay": "ok", "sound": "ok", "speed": "ok", "progress": "ok"}
play {"reached": true, "by": "recipe", "window_secs": 600, "last_new_secs": 570, "stall_secs": 30, "distinct_screens": 25, "recipe": "<8339 chars · sha256 4cc22c41632c>", "recipe_source": "docs/keys/ktf-1379b56de66e-field.keys", "clock": "emulated", "clock_from": "docs/keys/clock.tsv"}
long {"stuck": false, "record": "L", "distinct_screens": 16, "retry": null}
row_check []
```

| | 판정 | 진도 실행 | 마지막 새 화면 | 서로 다른 화면 | 에뮬레이터 시간 |
|---|---|---|---|---|---|
| 전 | `needs-play [play-not-reached]` | 기본 키 · 벽시계 | 40초 | 3 | 1503초 |
| 후 | `playable` | 대본 · 에뮬레이션 시계(목록이 고름) | 570초 | 25 | 129초 |

후의 수(570초 · 멈춤 30초 · 25 화면 · 장주행 16 화면 · 키 808 / 632)는 PR 791 이 `--emulated-clock --keys <그 파일>` 을 손으로 붙여 잰 값과 같다. 벽시계 814초 가운데 에뮬레이터가 돈 것은 129초이고, 나머지는 다른 레인의 census 가 쥔 호스트 잠금과 임대를 기다린 시간이다.

### 4. 대본 없는 판은 그대로다

게임 파일이 아닌 저장소 시험 파일 `test_data/keydraw_ktf.zip` 으로 `make-bundle` 한 연습 묶음(`2a68ab60a686` · 스크래치)을 `--force --emulated-clock` 로 전 · 후 한 번씩 쟀다. 이용자가 올린 다른 묶음은 건드리지 않았다(다시 판정하면 그 묶음의 `verify.json` 이 머지 전 엔진 핀으로 바뀐다).

두 `verify.json` 을 잎 칸 102개로 펴서 견줬다. 한쪽에만 있는 칸 0 · 최상위와 `play` 의 칸 순서 같음 · 값이 다른 칸은 열이고 전부 실행마다 다른 값이다: `generatedAt` · `seconds` · `timing.play` · `timing.play2` · `runs.{A,B,P,P2}.load1` · `runs.A.ticks` · `runs.B.ticks`(탐침 둘은 벽시계로 돈다). 판정 `needs-play [play-not-reached]` · 축 · `play`(`generic-keys` · 10초 · 590초 · 1 화면 · `clock: emulated`) · 에뮬레이션 시계로 돈 `P` · `P2` 의 `ticks` 는 같다.

### 5. 자가 시험

`node scripts/intake-verify.mjs selftest` 114/114(종전 103 + 11). 더한 것: 대본이 있는 판은 `--keys` 없이 그 대본으로 돈다 · 목록에 없으면 벽시계 · 목록이 `emulated` 로 적었으면 진도 · 장주행만 그 시계로 · 호출이 준 시계가 이긴다 · `--keys` 가 이긴다 · `# needs: save` 는 쓰지 않는다 · 둘 가운데 필요가 없는 첫 대본 · 대본 없는 판의 `verify.json` 이 `docs/keys` 가 있든 없든 같고 `play` 의 칸이 종전 일곱 그대로다 · `input-none` 판에서도 돈다 · 명령줄에서 autopilot 의 두 호출(처음 → 대본이 생긴 뒤 `--force`) · 저장소의 대본 가운데 저장이 필요한 둘에 그 줄이 있다.

되돌리면 붉다 — 도구의 사본에 한 줄씩 되돌려 돌렸다(사본은 지웠다):

| 되돌린 줄 | 결과 |
|---|---|
| 대본을 찾지 않는다(`saved = null`) | 108/114 · 붉은 것 6 |
| `# needs: save` 를 읽지 않는다 | 112/114 · 붉은 것 2 |
| 목록의 시계를 받지 않는다 | 112/114 · 붉은 것 2 |

이 두 도구의 자가 시험을 도는 CI 는 없다(`grep -rn 'intake-verify\|report-repro' .github/workflows` 0줄 — 둘 다 게임 파일을 읽는 로컬 도구다).

### 6. 게이트

`cargo fmt --all -- --check` rc 0 · `cargo clippy --all -- -D warnings` rc 0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` rc 0 · 같은 줄 `-p wie_featurephone` rc 0 · `RUST_MIN_STACK=4194304 cargo test --all` rc 0(`test result` 89줄 · 1227 passed · 0 failed) · `cargo +beta clippy --all -- -D warnings` rc 0. Rust 는 한 줄도 바꾸지 않았다.

`bash scripts/audit-no-leak.sh` `AUDIT PASSED` · `node scripts/check-engine-contract.mjs` 148 pass · 0 violation · `node scripts/player-data.mjs` rc 0 · `node scripts/regression-diff.mjs selftest` 125/125 · `AGENTS.md` 849줄(상한 850 — 있던 한 줄에 문장을 이었다).

### 7. 한계 · 남기는 것

- autopilot 을 통째로 돌린 것이 아니다. 그 재확인이 도구에 주는 인자 꼴로 도구를 불렀다. PR 791 과 이 PR 이 둘 다 착지하고 autopilot 의 엔진 트리가 따라온 뒤에야 그 길이 실제로 이 판정을 낸다. 이 PR 만 착지하면 `1379b56de66e` 의 대본이 `main` 에 없어 그 판은 종전처럼 기본 키로 돈다.
- 전의 실행은 벽시계라 그 수(40초 · 3 화면)가 호스트 부하를 탄다. PR 791 이 같은 판을 대본 없이 에뮬레이션 시계로 쟀을 때는 370초 · 12 화면이었고 판정은 같았다(`needs-play`).
- `# needs: save` 줄을 넣어 두 대본의 본문이 바뀌었다. 주간 감시의 진도 기록은 대본의 해시가 바뀐 행을 «새 대본의 첫 판정»으로 받는다(`regression-diff.mjs` `held`). 그 두 등재 판(`13d7e3c21856` · `c36cbe78011f`)은 다음 차례에 한 번, 앞 기록과 견주지 않고 새로 적힌다. 읽어서 안 것이다.
- 도구는 대본이 «플레이에 닿으려고» 쓴 것인지 «신고된 화면에 닿으려고» 쓴 것인지 가르지 못한다. 이름에 그 판의 sha 가 있으면 쓴다. 대본이 도움말 같은 화면에서 끝나면 그 뒤는 기본 키가 잇고, 판정은 그 실행이 보인 대로다. 어느 대본이었는지는 `play.recipe_source` 가 말하고, 기본 키만의 판정은 `--keys-dir <빈 디렉터리>` 로 받는다.
- `report-repro.mjs run` 은 `# needs: save` 를 읽지 않는다(종전 그대로 첫 대본을 돈다 — 신고 묶음은 저장을 가져온다). 저장 없는 묶음에서 그 대본이 도는 경우와, 주간 감시가 그 두 판의 대본을 저장 없이 도는 것은 이 회차가 바꾸지 않았다. 읽어서 안 것이다.
- 묶음 `1379b56de66e` 의 `verify.json` 은 이 회차의 «후» 실행이 쓴 것이다(`playable` · 핀 = PR 791 head). 회차를 시작할 때 다른 세션이 그 head 에서 대본을 주어 재고 있었고, 그 결과도 같은 판정 · 같은 핀이었다. 내 실행은 그 세션이 끝난 뒤에 시작했다.

후속 제안 0.

### 8. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 바꾼 7 파일 전체): BOUNDED 28회 / 17쌍 · SUFFIX-ATTACHED 0회 / 0쌍 · PREFIX-EMBEDDED 0. 스물여덟 줄 가운데 스물일곱은 `test_data/` 아래 저장소 시험 파일의 이름이고, 하나는 `AGENTS.md` 가 적은 시험 소스 파일 이름 속의 영어 낱말이다 — 게임 이름은 없다. 이 회차가 새로 적은 것은 §4 의 시험 파일 이름 한 줄이고, 나머지 스물일곱은 바뀐 파일에 원래 있던 줄이다. 판의 제목 · 제작사 이름은 어디에도 적지 않았다(판은 sha256 앞 12자로만).

### 9. 고침 회차 — 검수(게이트②)의 F1 · F3 · F4 (2027-01-01 · `wie-intake-verify-uses-the-saved-key-recipe-by-itself-fix`)

검수가 반려했다. 이 PR 의 도구는 이름에 sha 가 든 첫 대본을 그 대본이 어디로 가는 길인지 묻지 않고 썼다. 대본이 메뉴 안에 데려다 놓으면 그 뒤의 기본 키가 대화상자를 오가며 «처음 보는 화면»을 만들고, 진도 규칙이 그것을 플레이로 센다. 등재 판 `2a8a3dcd07eb` 가 그렇게 플레이 장면 없이 `playable` 이 됐다(검수 F1). §7 의 둘째 줄은 «가르지 못한다»고만 적었고, 그것이 거짓 `playable` 이 되는지는 재지 않았다.

**고친 것.**

- **도구가 스스로 쓰는 대본은 `# reaches: play` 라고 적힌 것뿐이다.** 그 줄이 없는 대본은 쓰지 않고 종전처럼 기본 키로 간다. 첫 대본에 없고 둘째에 있으면 둘째를 쓴다. 고르는 규칙은 `report-repro.mjs` 의 `ownScript` 한 곳이다(`savedScripts` 옆). `--keys` 로 준 대본과 `report-repro.mjs run` 은 그대로다 — 앞은 레인이 골라 준 것이고, 뒤는 신고된 화면을 다시 보는 실행이라 플레이인지를 묻지 않는다.
- **표시는 `1379b56de66e` 의 대본 하나에만 달았다.** 다는 기준은 `docs/keys/README.md` 에 적었다: 그 대본을 돌린 레인이 그 실행의 캡처를 열어, 대본의 끝 화면이 그 판을 실제로 하고 있는 장면임을 본 뒤에 단다. 이 대본은 아래 실행의 캡처로 확인했다 — 300초와 600초(대본의 마지막 줄이 도는 때)의 화면이 둘 다 사막 들판에 캐릭터와 몬스터 · 아래 상태 칸이 있는 장면이다. 대본이 끝난 뒤 기본 키가 잇는 710초의 화면은 조작 안내 창이다(대본의 것이 아니다).
- **F3 — 두 줄을 읽는 법.** `# needs:` 와 `# reaches:` 는 대소문자와 `#` · `:` 둘레의 공백을 가리지 않고 읽는다(`  # Needs : Save`). 거기까지다. 주석 줄의 첫 낱말이 `needs` 나 `reaches` 인데 그 꼴이 아닌 줄(`# needs save` · `# ★needs: save` · `# needs:` · `# reaches: menu`)이 하나라도 있으면 그 대본은 쓰지 않고, 호출이 stderr 에 파일과 줄 번호를 적는다. 모르는 값(`# needs: network`)도 같은 줄로 친다. 산문 속의 낱말(`# It needs no save …`)은 줄의 첫 낱말이 아니라서 걸리지 않는다.
- 그 규칙에 걸리는 산문 줄이 커밋된 대본에 하나 있었다 — `ktf-739c7657c1f2-town.keys` 의 줄바꿈이 `# reaches the town …` 으로 줄을 시작했다. 앞 줄의 두 낱말을 내려 `# there it reaches …` 로 고쳤다. 주석의 줄바꿈뿐이고 키는 같다. 주간 감시의 진도 기록(`~/wie-regression/progress.tsv`)에 그 판의 행은 없다(기록 2행 · 다른 두 판).
- **F4.** 자가 시험의 `wie_identify out of time` 칸은 500ms 안에 셸이 떠서 한 줄을 적기를 기다렸다. 상한을 10초로 늘렸다(기다리는 대상도 `sleep 60` 으로). 그 상한은 이 칸이 짧게 잡고 싶은 대기가 아니라 셸이 뜰 시간이다.
- F2 — `ktf-f5bd7a91a107-save-over-slot.keys` 는 이 PR 에 없는 파일이고 만지지 않았다(PR 796 이 그 줄을 넣었다).

**실측.** 엔진은 `main`(`bb3e6c71c`)과 같다(이 브랜치에 `main` 을 합쳤고 `.rs` 차이 0). release · 같은 바이너리 · `--keys` 없음.

| 판 · 호출 | 판정 | 무엇으로 돌았나 | 마지막 새 화면 | 캡처에서 본 것 |
|---|---|---|---|---|
| `1379b56de66e` · `--force` | `playable` 127.3초 | 대본 `docs/keys/ktf-1379b56de66e-field.keys`(`recipe_source`) · 목록의 에뮬레이션 시계(`clock_from`) | 570초 · 25 화면 · 멈춤 30초 | 300초 · 600초 둘 다 들판 |
| `2a8a3dcd07eb` · `--force --emulated-clock`(검수의 표와 같은 호출) | `needs-play [play-not-reached]` 216.9초 | 기본 키 — `by: generic-keys` · `recipe: null` · 실행 디렉터리에 대본 파일 0 | 400초 · 15 화면 · 멈춤 200초 | — |
| `2a8a3dcd07eb` · 플래그 없음(벽시계) | `playable` 1380.9초 | 기본 키 — 위와 같다 | 480초 · 37 화면 · 멈춤 120초 | 120초에 플레이 장면(달리는 캐릭터 · 에너지 · 점수), 300초에 이어 할지 묻는 화면, 480초에 구매 창의 접속 안내 |
| `acc4215b7ec0` · 플래그 없음(벽시계) | `playable` 2702.2초 | 기본 키 — `by: generic-keys` · `recipe: null`(진도 둘 · 장주행 둘) | 600초 · 5 화면 | 열지 않았다 |

- `2a8a3dcd07eb` 의 둘째 줄이 검수가 잰 호출이다. 검수의 표는 셋 다 에뮬레이션 시계였고, `main` 의 도구가 그 시계에서 낸 값(`needs-play` · 400초)과 같다. 종전의 이 PR 은 같은 호출에서 슬롯 대본을 써서 520초 · `playable` 이었다.
- ★셋째 줄은 티켓이 기대한 값(«`playable` 이 아니어야 한다»)과 다르다. 플래그를 하나도 주지 않으면 기본 키는 벽시계에서 돌고, 이 실행은 부하가 낮을 때(load1 5 ~ 8) 480초까지 새 화면을 보아 통과했다. 대본은 쓰이지 않았고(위 칸), 캡처에는 실제 플레이가 있다 — 메뉴에서만 돈 실행이 아니다. 등재 목록도 이 판을 `playable` · 진도 ok 로 적고 있다. 같은 기본 키가 에뮬레이션 시계에서는 400초에서 멈추므로, 이 판의 기본 키 판정은 시계와 부하에 따라 갈린다. `main` 의 도구를 벽시계에서 나란히 돌려 보지는 않았다 — 표시 없는 대본만 있는 판의 `verify.json` 이 대본 없는 디렉터리에서의 것과 같다는 것은 자가 시험이 잠근다.
- `acc4215b7ec0` 은 도움말 대본이 있지만 쓰이지 않았다. 검수가 적은 대로 판정은 같고(`playable`), 근거가 기본 키의 실행으로 돌아왔다.
- 등재 판 둘은 스크래치의 묶음에 하드링크로 걸어 읽었다(복사 0 · 회차 끝에 스크래치째 지웠다). `1379b56de66e` 묶음의 `verify.json` 은 위 첫 줄의 실행이 다시 썼다(`playable` · 핀 `bb3e6c71c`).

**자가 시험** `node scripts/intake-verify.mjs selftest` 120/120(종전 114 + 6). 새 칸: 표시 없는 대본은 쓰지 않는다(대본이 없는 디렉터리에서의 `verify.json` 과 같다) · 첫 대본에 표시가 없고 둘째에 있으면 둘째 · 느슨하게 읽는 두 줄 · 읽을 수 없는 줄 여덟 꼴이 그 대본을 세우고 줄 번호를 말한다 · 명령줄에서는 stderr 로 · 커밋된 대본(`1379b56de66e` 는 쓴다 · `acc4215b7ec0` 과 `2a8a3dcd07eb` 의 슬롯 대본은 쓰지 않는다 · 읽을 수 없는 줄 0). `report-repro.mjs selftest` 79/79 · `regression-diff.mjs selftest` 125/125.

되돌리면 붉다(도구를 고쳐 돌리고 되돌렸다):

| 개악 | 붉은 칸 |
|---|---|
| 표시를 묻지 않는다(종전: 필요 없는 첫 대본) | 3 — 표시 없는 대본 · 둘째 대본 · 커밋된 대본 |
| 읽을 수 없는 줄을 넘긴다 | 2 — 여덟 꼴 · 명령줄 |
| 두 줄의 값을 소문자로 바꾸지 않는다 | 1 — 느슨하게 읽기 |

**F4 의 실측.** 상한 10초인 트리에서 자가 시험을 통째로 일곱 번 돌렸고(이 트리 둘 · 개악 셋 · PR 797 과 합친 트리 하나 · load1 5 ~ 40) 그 칸은 한 번도 붉지 않았다. 같은 때(load1 40 안팎) 상한 500ms 인 PR 797 의 트리를 한 번 돌렸더니 그 칸이 붉었다. 그 칸만 떼어 낸 탐침으로는 가르지 못했다 — CPU 를 태우는 프로세스 40개를 띄우고도 500ms 가 30/30 · 10초가 5/5 로 다 통과했다. 자가 시험 안에서만 늦는 까닭은 찾지 않았다.

**PR 797 과 겹치는 줄**(그 브랜치는 이 PR 의 옛 head `cc058c099` 위에 있다 · 만지지 않았다): `git merge-tree` 로 이 커밋(`82b4e194f`)과 PR 797 의 head(`b9d87a250`)를 합쳐 보았다. 부딪치는 곳은 한 줄이다 — `AGENTS.md` 434행(`scripts/intake-verify.mjs` 항목). 이 회차는 그 줄의 가운데(«… a script in `docs/keys` that says `# reaches: play` …» · 끝의 참조에 `docs/keys/README.md`)를 고쳤고 PR 797 은 같은 줄의 끝에 문장을 붙였다. 둘 다 살리면 된다. `scripts/intake-verify.mjs` 와 `docs/keys/README.md` 는 글자 충돌 없이 합쳐진다(고르는 함수를 `report-repro.mjs` 에 두고, 시험 칸을 PR 797 이 덧붙이는 자리 앞에 넣었다). 합친 트리의 자가 시험은 130/131 · `play-step.mjs selftest` 15/15 이다. 붉은 한 칸은 PR 797 의 «저장소 안의 경로» 칸이고, PR 797 의 트리만 같은 식으로 스크래치에 풀어 돌려도 붉다(스크래치가 git 저장소가 아니라서다).

**게이트**(이 회차의 트리 · `build-slot`): `cargo fmt --all -- --check` rc 0 · `cargo clippy --all -- -D warnings` rc 0 · wasm32 둘 rc 0 · `cargo +beta clippy --all -- -D warnings` rc 0 · `RUST_MIN_STACK=4194304 cargo test --all` rc 0(1229 통과 · 실패 0 · 무시 1). `npm run audit` 통과 · `check-docs-report-serial` OK · `check-worklog-json` OK · `player-data.mjs` rc 0 · `check-compat-revert` «착지 기준 바뀐 행 0». 엔진 코드는 만지지 않았다.

**한계 — 보지 않은 것.**

- 진도 규칙은 그대로다. 기본 키만으로 도는 실행도 플레이 뒤에 들어간 구매 창 · 안내 창을 «새 화면»으로 센다(위 `2a8a3dcd07eb` 의 벽시계 실행이 그렇다). 이 회차가 막은 것은 대본이 메뉴에 데려다 놓아서 플레이 없이 통과하는 길이다.
- `# reaches: play` 는 사람이 캡처를 보고 적는 줄이다. 도구는 그 줄이 참인지 모른다. 고친 엔진에서 대본이 다른 화면에 내리게 되어도 줄은 남는다.
- 표시가 없는 다른 대본 열여덟 개는 이 회차에 보지 않았다. 그 판들은 대본이 있어도 기본 키로 판정된다.
- `report-repro.mjs run` 은 두 줄을 읽지 않는다(종전 그대로 첫 대본).

**게임 파일명 유입(고침 회차 뒤).** `node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 바꾼 9 파일 전체 · 커밋 뒤에 쟀다): BOUNDED 28회 / 17쌍 · SUFFIX-ATTACHED 0회 / 0쌍 · PREFIX-EMBEDDED 0. §8 과 같은 스물여덟 줄이다 — `test_data/` 의 시험 파일 이름과 `AGENTS.md` 의 시험 소스 파일 이름이고, 이 회차가 더한 줄은 없다. 판은 sha256 앞 12자로만 적었다.

후속 제안 0.

<!-- corpus-name-inflow v1 subjects=9 tree=175d4d59a5af04eb B=28/17 P=0/0 S=0/0 -->
