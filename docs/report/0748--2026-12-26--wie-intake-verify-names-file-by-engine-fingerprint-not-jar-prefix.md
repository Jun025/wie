## [2026-12-26] jar 하나를 감싼 zip 으로 올린 게임이 검수와 주간 감시에서도 zip 으로 읽힌다 (wie-intake-verify-names-file-by-engine-fingerprint-not-jar-prefix)

**무엇을**: intake 묶음(`game.bin` + `meta.json`)의 파일을 어떤 이름으로 엔진에 넘길지 정하는 규칙을 한 곳(`scripts/content-key.mjs` 의 `linkByKey`)에 두고, 검수 도구(`scripts/intake-verify.mjs`)와 주간 감시의 intake 단계(`scripts/regression-diff.mjs intake`)가 그것을 부르게 했다. 규칙은 «`.zip` 과 `.jar` 두 이름으로 엔진에 물어, 묶음이 적은 지문이 나오는 이름을 쓴다»이다. 어느 이름으로도 그 지문이 안 나오면 판정을 내지 않는다.

**왜**: 묶음에는 파일 이름이 없는데 엔진은 이름으로 담긴 방식을 읽는다. 두 도구는 «지문이 `jar:` 로 시작하면 `.jar`»로 이름을 정했다. jar 하나를 감싼 zip 은 12-25 부터 그 jar 의 지문(`jar:`)을 갖는다. 그래서 두 도구가 감싼 zip 을 맨 jar 로 읽었고, 엔진은 `JAR manifest not found` 로 끝났다. 브라우저에서는 부팅하는 파일이 검수에서는 `not-yet [boot-fail]` 이 됐다(`0745` §7 의 발견 · 제안 `2026-12-26-player-data-add-rows#p0`).

**사용자 영향**: jar 와 설명 파일을 한 묶음으로 올린 게임이 «아직 안 돼요»로 잘못 판정되지 않고, 다른 게임과 같은 검수를 거쳐 지원 목록에 오를 수 있다. 이미 목록에 있는 게임의 표시는 바뀌지 않는다 — `compat.json` 은 한 바이트도 바뀌지 않았고 엔진 크레이트 · wasm 공개 API · 게임 파일은 건드리지 않았다(Rust 변경 0).

### 1. 규칙 — 한 곳

- `content-key.mjs` 의 `linkByKey(files, dir, keysOf)`: 파일마다 `<sha12>.zip` 과 `<sha12>.jar` 두 링크를 만들고, 엔진에 한 번에 물어(`keysOf`), 그 파일이 가진 지문을 내는 이름의 링크만 남긴다. 둘 다 아니면 링크를 남기지 않고 `null` 을 돌려준다. 엔진이 답하지 못하면(실행 실패) 만든 링크를 전부 지우고 던진다.
- 이 함수는 PR #769 가 `content-key.mjs` 의 `intake()` 안에 넣어 둔 규칙을 그대로 꺼낸 것이다. 새 규칙을 쓰지 않았다. `content-key.mjs` 는 이제 불러 쓰면 아무것도 실행하지 않는다(명령으로 돌 때만 `write` · `check` · `--selftest` 를 본다).
- 대기 줄을 훑는 부분(`<뿌리>/<sha256>/game.bin` · 바이트가 디렉터리 이름의 sha256 과 같아야 한다 · 링크인 `game.bin` 은 파일이 아니다)도 `regression-diff.mjs` 에서 `content-key.mjs` 의 `intakeLinks` 로 옮겼다. 종전에는 `content-key.mjs` 가 `regression-diff.mjs intake` 를 가짜 지문으로 두 번 불러 두 이름의 링크를 받았다 — 그 호출이 없어졌다.
- `content-key.mjs write` · `check` 의 동작은 그대로다. 어느 이름으로도 지문이 안 나오는 행은 종전처럼 접두가 가리키는 이름으로 읽어 `check` 가 차이로 보인다(그 도구의 일은 차이를 보이는 것이다).

### 2. 두 곳

| 자리 | 고치기 전 | 고친 뒤 |
|---|---|---|
| `intake-verify.mjs`(`verifyBundle`) | `meta.json` 의 지문 접두로 이름을 정했다. 엔진이 낸 지문이 다르면 `notes` 에 `meta-contentkey-differs` 만 적고 판정을 냈다 | 지문이 있으면 `linkByKey` 로 이름을 정한다. 못 정하면 `key-mismatch`(판정 없음 · rc 2). 지문이 없는 묶음은 종전대로 zip 먼저 · jar 다음이다 |
| `regression-diff.mjs intake`(주간 감시) | 기준 목록 행의 지문 접두로 링크 이름을 정했다 | `--identify-bin <wie_identify>` 를 받아 `intakeLinks` 로 링크한다. 못 정한 행은 링크하지 않는다 — census 가 돌리지 않으므로 그 회차의 «못 잰 행»이 된다(내려간 행 후보가 아니다) |

- 주간 드라이버(`regression-census.sh`)는 회차 빌드에 `wie_identify` 를 더해 회차 디렉터리에 복사하고 intake 단계에 넘긴다(같은 `cargo build` 한 번 · 같은 빌드 슬롯 임대).
- `--identify-bin` 없이 대기 줄에 목록의 파일이 있으면 intake 단계는 오류로 끝난다(링크 0 · 그 행들은 못 잰 행). 접두로 돌아가는 길은 두지 않았다. 대기 줄이 없거나 목록의 파일이 없으면 엔진을 부르지 않는다.
- `verify.json` 의 `notes` 칸은 남겼고 지금은 항상 `[]` 이다(그 칸에 쓰던 코드는 하나였다).

### 3. 픽스처 묶음 — 전후

커밋된 픽스처와 그 생성물 6개로 묶음을 만들어(`intake-verify.mjs make-bundle`) `--batch` 로 판정했다. «전»은 `origin/main`(`80432103f`)의 `scripts/` 를 스크래치에 풀어 돌린 것이고 «후»는 이 브랜치다. 두 번 다 같은 바이너리(이 트리의 release `wie_validate` · `wie_identify` · 12-26 빌드)와 같은 옵션(`--play-secs 120 --long 120`)이다. 묶음은 sha256 앞 12자로 적는다.

| 픽스처 | 묶음 | 묶음의 지문 | 전 | 후 |
|---|---|---|---|---|
| `draw_j2me.zip`(jar 하나를 감싼 zip) | `0977f47a536b` | `jar:499b` | `not-yet [boot-fail]` · `.jar` 로 읽음 · 낸 지문 `jar:50dc` | `playable` · `.zip` 으로 읽음 · 낸 지문 `jar:499b` |
| `mmpp_j2me.zip`(jar 하나를 감싼 zip) | `6f4353f8470d` | `jar:e953` | `not-yet [boot-fail]` · `.jar` 로 읽음 · 낸 지문 `jar:37fa` | `needs-play [input-none]` · `.zip` 으로 읽음 · 낸 지문 `jar:e953` |
| `draw_j2me.jar`(맨 jar · 생성물) | `5ef044c87b4a` | `jar:499b` | `playable` | `playable` |
| `text_j2me.jar`(맨 jar · 생성물) | `aa698d86d9fa` | `jar:582e` | `playable` | `playable` |
| `helloworld_ktf.zip`(통신사 꾸러미) | `3ccfac7bd3c4` | `zip:454d` | `not-yet [render-none]` | `not-yet [render-none]` |
| `helloworld_lgt.zip`(통신사 꾸러미) | `ed10052dd104` | `zip:7ed7` | `not-yet [render-none]` | `not-yet [render-none]` |

- 전의 두 `boot-fail` 은 엔진의 말이 `load error: Fatal error: JAR manifest not found` 였다 — zip 을 jar 로 열어 그 안에서 선언 파일을 찾은 것이다.
- `draw_j2me.zip` 은 같은 jar 를 맨 채로 올린 `draw_j2me.jar` 와 같은 판정(`playable`)과 같은 지문이 됐다. 행 초안(`compat-row.json`)도 나온다.
- `mmpp_j2me.zip` 은 부팅하고 그린다(boot `ok` · render `ok`). 이 픽스처는 키를 눌러도 화면이 바뀌지 않아서 `needs-play` 다 — 도구의 키 순서가 닿지 못했다는 판정이고, «안 돈다»가 아니다.
- 두 `helloworld` 는 원래 아무것도 그리지 않는 픽스처다(전후 같다).
- 브라우저 쪽: 이 트리에서 빌드한 wasm 으로 `node scripts/contract-roundtrip.mjs` 가 100/100 이고, 그 가운데 장면 W 가 `draw_j2me.zip` 을 J2ME 로 부팅해 jar 의 그림까지 간다(지문 `jar:499b…`). `mmpp_j2me.zip` 은 브라우저 장면이 없다 — 그 jar 가 그리는 것은 `wie-j2me/tests/test_mmpp.rs` 가 본다.
- 주간 감시 쪽: 같은 묶음 6개를 행으로 가진 목록을 만들어 `regression-diff.mjs intake` 를 돌렸다. 전에는 감싼 zip 둘이 `.jar` 로 링크됐고 후에는 `.zip` 이다. 나머지 넷의 이름은 같다. 그 링크를 census 가 쓰는 `wie_validate` 로 한 번씩 돌리면(`WIE_AOT=off` · `--timeout 5`) 전의 이름 둘은 `FAIL`(`JAR manifest not found` · 그림 0), 후의 이름 둘은 `PASS`(booted + rendered)다.
- 호스트 부하: 전 13:12 시작 load1 141 · 후 13:19 시작 load1 135 · 끝 13:28 load1 121. 굶은 실행(`starved-*`)은 0이었다.

### 4. 되돌린 개악

스크래치 사본에서 한 줄씩 되돌려 selftest 를 돌렸다(이 트리의 파일은 건드리지 않았다).

| 되돌린 것 | 도는 시험 | 결과 |
|---|---|---|
| `intake-verify.mjs` 가 다시 지문 접두로 이름을 정한다 | `intake-verify.mjs selftest` | 85/88 — 감싼 zip 칸 · `key-mismatch` 두 칸이 red |
| `intake-verify.mjs` 가 지문이 안 나와도 접두의 이름으로 판정한다(Contract 2 제거) | `intake-verify.mjs selftest` | 86/88 — `key-mismatch` 두 칸이 red |
| `regression-diff.mjs intake` 가 다시 지문 접두로 링크한다 | `regression-census.sh selftest` | 드라이버 27/29 — 3주차의 링크 칸 · «못 잰 행이 아니다» 칸이 red |
| `linkByKey` 가 접두로 이름을 고른다(규칙 자체) | 네 selftest 전부 | `intake-verify` 85/88 · `regression-diff` 73/76(그때의 수) · 드라이버는 그 단계에서 멈춤 · `content-key --selftest` red |

- 주간 드라이버 selftest 의 대역 게임(W)은 이제 감싼 zip 꼴이다: 행의 지문이 `jar:` 인데 대역 엔진은 그 지문을 `.zip` 이름에서만 낸다. 링크가 `.zip` 하나뿐인지를 본다.
- 수: `intake-verify` 84 → 88 · `regression-diff` 74 → 77 · 드라이버 29 그대로(칸 하나의 기대값을 조였다) · `content-key --selftest` 12 픽스처 그대로.

### 5. «재지 못했다»(Contract 2)

- 검수: `meta.json` 에 지문이 있는데 두 이름 어느 쪽으로도 엔진이 그 지문을 내지 않으면 `key-mismatch` 다. `verify.json` 을 쓰지 않고 `verify/unmeasured.json` 에 사유를 적으며 rc 2 다. 엔진 실행은 0번이다. selftest 두 칸(함수 호출 · 명령줄).
- 주간 감시: 그런 행은 링크가 없어 census 가 돌리지 않는다. 회차 파일의 «미측 행»에 실리고 원장 줄의 `unmeasured=` 에 세어진다. selftest 한 칸(`regression-diff`).
- 셸이 그 파일을 `.jar` 이름으로 받았다면(zip 을 `.jar` 로 이름 붙여 올린 경우) 묶음의 지문은 파일 전체의 MD5 다. 그때는 `.jar` 로 읽는다 — 브라우저가 한 그대로다. selftest 한 칸.

### 6. 게이트 · 남긴 한계

- 게이트(이 트리 · Rust 변경 0 · 한 줄마다 빌드 슬롯 임대 하나): `cargo fmt --all -- --check` rc 0 · `cargo clippy --all -- -D warnings` rc 0 · wasm clippy 두 줄 rc 0 · `cargo +beta clippy --all -- -D warnings` rc 0(beta 1.102.0-beta.2) · `RUST_MIN_STACK=4194304 cargo test --all` rc 0(테스트 바이너리 89 · passed 1208 · failed 0 · ignored 1).
- beta 의 cargo 가 `wie_cli/Cargo.toml` 의 의존성 여러 개에 `unused dependency` 경고를 낸다(`cargo::unused_dependencies` · 경고라 rc 0 · `-D warnings` 는 이것을 막지 않는다). 이 브랜치는 `Cargo.toml` 을 건드리지 않았다 — 원래 있던 것이다.
- 웹 표면: `node scripts/check-engine-contract.mjs` 146 pass · `npm run audit` PASSED · `node scripts/contract-roundtrip.mjs` 100/100(이 트리의 wasm).
- 엔진 러너 줄(`wie_validate` 픽스처 6줄)은 돌리지 않았다 — 엔진 코드를 건드리지 않았다. §3 이 같은 바이너리로 픽스처 여섯을 돌렸다.
- 실제 이용자 묶음으로는 돌리지 않았다(티켓의 경계). 이 Mac 에는 intake 대기 줄(`~/.local/share/fp-intake`)이 아직 없다.
- `--batch` 는 `verify.json` 이 있는 묶음을 다시 보지 않는다. 종전 도구가 이미 `not-yet` 으로 판정한 감싼 zip 묶음이 있다면 `--force` 로 다시 돌려야 한다. 그런 묶음을 `verify.json` 의 `notes` 에 든 `meta-contentkey-differs` 로 고를 수는 없다 — 종전 도구는 `meta.json` 의 `contentKey` 칸을 볼 때만 그 표시를 붙였고, 수거 도구가 쓰는 칸은 `content_key` 라서 실제 묶음의 `notes` 는 비어 있다(검수 F3). 고르는 법은 `verify.json` 의 `identity.contentKey` 가 `meta.json` 의 `content_key` 와 다른 묶음이다(`docs/report/0749` §4).
- `key-mismatch` 인 묶음은 묶음이나 엔진의 지문 규칙이 바뀔 때까지 날마다 rc 2 로 남는다. 엔진의 지문 규칙이 바뀌는 착지 뒤에는 그 전에 올라온 묶음 가운데 지문이 달라지는 것이 그렇게 된다 — 그때는 그 묶음의 `meta.json` 을 다시 받아야 한다.
- 이름을 정하려고 식별을 묶음당 한 번 더 부른다(두 이름을 한 번에 묻고, 고른 이름으로 다시 한 번).
- `AGENTS.md` 는 `intake-verify.mjs` 줄 안에 가리킴을 넣었다(849줄 그대로).
- 이용자 화면이 바뀌지 않으므로 `docs/player-updates/` 항목은 없다. 후속 제안 0 · `2026-12-26-player-data-add-rows#p0` 을 채택으로 닫았다(`docs/worklog/2026-12-26-intake-name-by-engine-key.json`).

### 7. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 7파일의 본문 전체): BOUNDED 38회 / 17쌍 · PREFIX-EMBEDDED 0회 / 0쌍 · SUFFIX-ATTACHED 0회 / 0쌍.

- 이 회차가 더한 줄에 걸린 이름은 커밋된 픽스처와 그 생성물의 이름 넷(`draw_j2me` · `text_j2me` · `helloworld_ktf` · `helloworld_lgt`)이고 전부 이 파일 안이다(§3 의 표와 그 아래 · 이 줄). 스크립트 넷과 `AGENTS.md` 에 더한 줄에는 걸린 이름이 없다.
- 나머지는 고친 파일에 원래 있던 줄이다: `AGENTS.md` 의 러너 줄과 그 설명 · `scripts/content-key.mjs` 와 `scripts/intake-verify.mjs` 의 selftest 가 읽는 픽스처 이름.
- 이 회차가 쓴 시험의 이름(«Wrapped Jar» · «Keyed Jar»)은 지어낸 것이다. 묶음은 sha256 앞 12자로만 적었다.

<!-- corpus-name-inflow v1 subjects=8 tree=36bce9525fdd43e0 B=43/19 P=0/0 S=0/0 -->
