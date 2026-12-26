## [2026-12-26] 브라우저 소리 측정 도구가 이용자의 진행 상태를 넣고 잰다 — `audio-probe.mjs --import-saves` (wie-audio-probe-import-saves-option)

**무엇을**: `scripts/audio-probe.mjs` 에 `--import-saves <파일>` 을 더했다. 엔진을 만든 직후 · 첫 tick 전에 그 파일을 `import_saves()` 에 넘기고, 결과 줄 끝에 `import_saves true` 를 싣는다(`--json` 에서는 `savesImported: true`).

- 파일이 없으면 브라우저를 띄우기 전에 rc 2 로 끝난다.
- 엔진이 받지 않으면(`import_saves()` 가 `false`) 그 실행은 `stopped: … import_saves false …` 로 멈추고 도구는 rc 1 이다. 진행 상태 없이 이어서 재지 않는다.
- 옵션을 주지 않으면 호출도 출력도 그대로다 — 결과 줄에 덧붙는 글이 없고 `--json` 에 `savesImported` 키가 없다(`test_data/helloworld_ktf.zip` 으로 확인: 키 79개 · `savesImported` 없음).
- 쓰는 법은 도구 머리 주석과 `AGENTS.md` 의 audio-probe 항에 적었다(`AGENTS.md` 는 기존 줄에 이어 적어 849줄 그대로다 — 상한 850).

**왜**: 소리 설정을 저장 기록에 두는 판은 진행 상태 없이 켜면 소리가 꺼진 채다. 그런 판의 소리 신고를 이 도구로 재면 «재생 0»만 나와서, 신고한 이용자의 상태에서 소리가 나는지 브라우저에서 볼 길이 없었다. 신고 묶음 51 을 본 회차(`wie-featurephone-issue-report-repro-fix-f1307f4c2909-other`)가 같은 일을 커밋하지 않은 패치로 했고, 이 회차는 그 패치에 실패 처리를 더해 착지시킨다.

**사용자 영향**: 직접은 없다(측정 도구). 소리 신고를 이용자의 진행 상태 그대로 Chromium 과 WebKit 에서 잴 수 있게 된다.

### 실측 — 신고 묶음 51 (`f1307f4c2909`)

같은 키 26개(`--key-ms 1000`) · 90초 · 엔진은 이 워크트리의 `web/src/wasm`(2026-12-26 07:01 빌드 · HEAD `dfb8b14b0`). 옵션 없음과 있음을 브라우저마다 같은 시각에 돌렸다(load1 177).

| 브라우저 | 옵션 | rc | plays | gains | rms mean · max | 무음 초 | 결과 줄 |
|---|---|---|---|---|---|---|---|
| Chromium | 없음 | 0 | 0 | – | 0.0000 · 0.0000 | 90/90 | (덧붙는 글 없음) |
| Chromium | `--import-saves` | 0 | 9 | 0.5 | 0.0565 · 0.1072 | 15/90 | `import_saves true` |
| WebKit | 없음 | 0 | 0 | – | 0.0000 · 0.0000 | 90/90 | (덧붙는 글 없음) |
| WebKit | `--import-saves` | 0 | 9 | 0.5 | 0.0544 · 0.1049 | 18/90 | `import_saves true` |

| 넣은 파일 | 브라우저 | rc | 출력 |
|---|---|---|---|
| 없는 경로 | (띄우지 않음) | 2 | `audio-probe: --import-saves <경로> cannot be read (ENOENT)` |
| 깨진 파일(글자 15바이트) | Chromium | 1 | `stopped: … import_saves false — the engine did not take the --import-saves file …` |
| 깨진 파일(같은 것) | WebKit | 1 | 같음 |

- 게임 파일과 진행 상태는 묶음 자리에서 읽기만 했다(복사 0 · repo 유입 0). 깨진 파일은 스크래치에 새로 쓴 글자 15바이트이고 진행 상태의 사본이 아니다.
- rms 는 한 번의 호출 안에서만 견주는 값이다(`AGENTS.md` audio-probe 항) — 위 표에서 읽을 것은 «0 인가 아닌가»다.

### 패치에서 바꾼 것

지난 회차의 패치(11줄)는 `import_saves()` 의 결과를 결과 줄에 싣기만 했다 — 엔진이 받지 않아도 그대로 돌아 «재생 0»을 냈다. 이 회차가 더한 것은 셋이다: 없는 파일을 띄우기 전에 거르기 · `false` 면 그 실행을 멈추기 · 옵션이 없을 때 `--json` 에 키를 싣지 않기(패치는 `savesImported: null` 을 늘 실었다 — `perf-watch` 와 `fpperf-sheet` 가 그 JSON 을 읽는다).

### 한계

- 도구는 local only 라 CI 가 이 옵션을 돌리지 않는다. 위 표가 확인의 전부다.
- 결과 줄에 `import_saves false` 가 실리는 일은 없다 — `false` 는 `stopped:` 줄로만 나온다(멈추기로 했으므로).

### 게이트

- 커밋 전 게이트 4종과 beta 린트: 전부 rc 0(Rust 소스 변경 0) — `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · wasm32 두 줄 · `RUST_MIN_STACK=4194304 cargo test --all`(1206 passed · 0 failed · 1 ignored) · `cargo +beta clippy --all -- -D warnings`(1.102.0-beta.2). PR 의 beta 칸은 빈 통과라 beta 는 이 로컬 실행이 유일한 그물이다.
- `node scripts/check-engine-contract.mjs`(146 pass · 0 violation) · `npm run audit`(AUDIT PASSED) · `node scripts/check-doc-liveness-parity.mjs`(OK · 25줄).
- 연번: 게이트를 돌리는 사이 열린 PR #769 가 0745 를 먼저 들어 `check-docs-report-serial` 이 red 였다. 늦게 든 쪽인 이 회차가 0746 으로 옮겼다(그 뒤 OK). 옮긴 뒤에는 `cargo fmt --all -- --check` · `AGENTS.md` 를 읽는 `dod_ci_parity` 시험 · 문서 검사기만 다시 돌렸다(바뀐 것은 파일 이름과 `AGENTS.md` 의 번호 네 글자다).
- 후속 제안 0건(worklog 없음) · player-updates 없음(판의 동작이 바뀌지 않는다).

### 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 견주어 더하거나 고친 3파일의 본문 전체): 유입 11건(BOUNDED 22회 / 11쌍) · 판단 필요 0건(SUFFIX-ATTACHED 0회 / 0쌍). 22회 가운데 20회(10쌍)는 `AGENTS.md` 에 원래 있던 글 속의 커밋된 픽스처 이름(`test_data/` 의 것)이고 — 이 회차는 그 파일의 한 줄에 한 문장을 덧붙였고 거기에 게임 이름은 없다 — 나머지 2회(1쌍)는 이 문서가 두 번 적은 픽스처 `test_data/helloworld_ktf.zip` 이다(이 절의 것 포함). 코퍼스 게임의 이름은 0 이다 — 신고 묶음의 판은 sha256 앞 12자로만 적었다.

<!-- corpus-name-inflow v1 subjects=3 tree=e1793ef1637535f5 B=22/11 P=0/0 S=0/0 -->
