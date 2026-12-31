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

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 바꾼 7 파일 전체): BOUNDED 28회 / 17쌍 · SUFFIX-ATTACHED 0회 / 0쌍 · PREFIX-EMBEDDED 0. 스물여덟 줄 가운데 스물일곱은 저장소 시험 파일의 이름(`test_data/` 의 `draw_j2me` · `helloworld_*` · `keydraw_*` · `text_j2me` · `pace_j2me` · `resize_*`)이고 하나는 `AGENTS.md` 의 시험 이름 속 낱말 `resource` 다 — 게임 이름이 아니다. 이 회차가 새로 적은 것은 §4 의 `test_data/keydraw_ktf.zip` 한 줄이고, 나머지는 바뀐 파일에 원래 있던 줄이다. 판의 제목 · 제작사 이름은 어디에도 적지 않았다(판은 sha256 앞 12자로만).

