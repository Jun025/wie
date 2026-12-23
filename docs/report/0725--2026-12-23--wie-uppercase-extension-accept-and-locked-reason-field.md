## [2026-12-23] 확장자가 대문자인 파일(`GAME.ZIP`)도 판별되고 실행된다 · 잠긴 판의 사유를 코드로도 싣는다(`locked`) (wie-uppercase-extension-accept-and-locked-reason-field)

**무엇을**: ⑴ 엔진이 파일 이름의 확장자를 대소문자를 가리지 않고 읽는다. 규칙은 `wie_identify::dispatch_name` 한 곳이고, 판별(`wie_identify::identify`) · 브라우저 생성자(`wie_featurephone` `build_emulator`) · 측정 도구(`wie_validate` `build_emulator`) 셋이 그 함수로 시작한다. ⑵ 지원 목록 `docs/player-data/compat.json` 의 잠긴 판 2행에 사유 코드 칸 `locked` 를 더했다(값 `drm`). 검사기 · 전수 조사 · 계약 문서가 그 칸을 안다.

**왜**: 셸 회차(otterpebble #1575)가 남긴 「엔진에 필요한 것」 넷 가운데 1 · 3 이다. 1 = 이름이 `GAME.ZIP` 인 파일은 판별도 생성자도 받지 않아 셸이 무엇인지 말할 수도 실행할 수도 없었다. 3 = 잠김 사유가 문장뿐이라 셸이 그 판을 부팅 전에 가리려고 sha256 표 2행을 따로 들고 있다.

**사용자 영향**: 셸이 이 엔진을 받은 뒤부터, 확장자가 대문자이거나 섞인 게임 파일(`.ZIP` · `.Zip` · `.JAR`)이 소문자 이름일 때와 똑같이 실행된다. 종전에는 「알 수 없는 형식」으로 끝났다. 소문자 이름의 파일은 아무것도 달라지지 않는다(엔진이 받는 이름이 바이트까지 같다). `locked` 칸은 셸이 읽기 전에는 화면에 보이는 것이 없다 — 문장(`knownIssues_ko`)과 다른 427행은 그대로다. 배포와 셸의 핀 올리기는 이 회차의 일이 아니다.

- 시작점 `origin/main` `9bde47b36`. 아래 «전»의 줄번호는 그 트리의 것이다.
- 업스트림에서 온 파일은 고치지 않았다. 고친 Rust 파일 셋(`wie_identify` · `wie_featurephone` · `wie_cli/src/bin/wie_validate.rs`)은 모두 우리 것이다. 업스트림의 네이티브 실행기(`src/loader.rs`)는 이미 소문자로 견준다.
- 게임 파일은 읽기만 했다(§3 의 대조 1회 · 코퍼스 무수정). 이 기록에 게임 이름은 없다 — 행은 sha256 앞 12자로 가리킨다.

### 1. 확장자 — 전 · 후

«전» = 세 자리가 각자 `filename.ends_with("zip")` · `("jar")` · `("jad")` 로 견줬다: `wie_identify/src/lib.rs:37` · `:55`, `wie_featurephone/src/lib.rs:513` · `:538` · `:571`, `wie_cli/src/bin/wie_validate.rs:1366` · `:2269` · `:2283` · `:2289`.

«후» = 셋 다 첫 줄에서 `dispatch_name(filename)` 을 부르고 그 뒤는 종전 코드 그대로다. 그 함수는 이름의 마지막 세 글자가 `zip` · `jar` · `jad` 와 대소문자 무관하게 같으면 그 세 글자만 소문자로 바꾼 이름을 돌려주고, 아니면 받은 이름을 그대로 돌려준다.

| 자리 | 시험 | 전 | 후 |
|---|---|---|---|
| 판별 | `wie_identify` `the_extension_is_read_whatever_its_case`(`.ZIP` · `.Zip` · `.zIp` · `.JAR` · `.Jar` · `.jaR` · `.JAD` — KTF · LGT zip, J2ME · LGT jar) | red — `a.ZIP`: `None`, 소문자는 `Some(("KTF", None, Some("zip:454d6faa…")))` | green |
| 규칙 | `wie_identify` `only_a_known_extension_is_lowered_and_nothing_else_of_the_name`(11 이름: 앞부분의 대문자 · 한글 이름 · 모르는 확장자 · 세 글자보다 짧은 이름 · 글자 경계) | 함수가 없었다 | green |
| 측정 도구 | `wie_cli` `tests/validate_extension_case.rs` — 실제 `wie_validate` 바이너리에 커밋된 픽스처 셋을 소문자 · 대문자 · 섞인 확장자로 | red 6줄 — 대문자와 섞인 것 전부 `rc=1 · FAIL · platform unknown`, 소문자는 `rc=0 · PASS · ktf / lgt(clet) / j2me` | green — 종료 코드 · 판정 · 플랫폼 · LGT 컴파일 모델이 소문자와 같다 |
| 브라우저 | `scripts/contract-roundtrip.mjs` 시나리오 U(실제 Chromium · 실제 wasm) | 86/93 — U 7건 red(`identify` 가 `undefined` · 생성자가 `Unknown file format (expected .jar or .zip)` · `.JAD` 가 `.jad` 와 다른 문장) | **96/96** — U 10건 green |

시나리오 U 가 보는 것: 픽스처 셋(`HELLOWORLD_KTF.ZIP` · `helloworld_lgt.Zip` · `DRAW_J2ME.JAR`)마다 ① `identify()` 답이 소문자 이름의 답과 글자까지 같다 ② 생성자가 부팅하고 `platform_kind()` · `lgt_compile_model()` 이 같다 ③ 실행의 끝이 같다 — 두 hello 픽스처는 스스로 끝나고, 그리기 픽스처는 소문자 이름으로 도달한 그 그림(1152 px)에 도달한다. 그리고 `X.JAD` 는 `x.jad` 와 같은 문장으로 거절된다(종전에는 「알 수 없는 형식」 쪽으로 빠졌다).

브라우저의 «전»은 이 워크트리에 있던 수정 전 산출물(12월 3일 빌드)에 새 시나리오를 돌린 값이다. 그 실행에서 기존 86건은 전부 green 이었다.

**정한 것 넷**

- **`wie_validate` 도 같이 고쳤다.** 티켓이 이름으로 든 자리는 판별과 생성자 둘이다. 같은 갈래가 측정 도구에 한 벌 더 있었고, 그대로 두면 브라우저가 실행하는 파일을 전수 조사가 「형식 모름」으로 잰다. 코퍼스에는 대문자 확장자 파일이 지금 0개라(zip 3138 · jar 50 전부 소문자) 측정값이 달라지는 행은 없다. 그 덕에 «실행 결과가 같다»를 PR 마다 도는 `cargo test` 가 본다 — 브라우저 왕복은 `contract` 잡에서만 돈다.
- **맨 jar 는 소문자 확장자의 이름으로 올린다.** `GAME.JAR` 를 받으면 로더에는 `GAME.jar` 라는 이름으로 넘긴다. J2ME 로더가 jar 파일 이름을 저장 칸의 이름으로 쓰기 때문이다 — 그대로 넘기면 같은 게임의 저장이 이름의 대소문자에 따라 둘로 갈린다. 엔진 안에서 쓰는 이름일 뿐이고 이용자의 파일은 바뀌지 않는다.
- **「마지막 세 글자」 그대로다.** 종전 규칙은 점을 요구하지 않았다(`ends_with("zip")`). 넓히지도 좁히지도 않았다 — 달라진 것은 대소문자뿐이다.
- **`wie_cli` 가 `wie_identify` 에 의존한다.** `wie_cli/Cargo.toml` 한 줄과 `Cargo.lock` 한 줄이다. 새 외부 크레이트는 0 — `wie_identify` 가 쓰는 것은 `wie_cli` 가 이미 쓰는 것들이다.

`wie_validate` 의 `.JAD` 는 짝 jar 를 `.jar`(소문자)로 찾는다. 대소문자를 가리는 디스크에서 짝이 `.JAR` 이면 못 찾는다 — 브라우저는 `.jad` 를 어차피 거절하고 코퍼스에 `.jad` 는 0개라 그대로 뒀다.

### 2. `locked` 칸

전수 조사(`scripts/playability-census.mjs`)는 잠긴 파일을 두 가지로 판정해 왔다 — `drm`(본체 jar 자리에 암호화 컨테이너 · 파일만 보고 정한다) · `phone`(구매한 휴대폰 확인이 시작할 때 돌고 게임이 스스로 끝난다 · 실행해 보고 정한다). 그 판정은 `status` 를 `not-yet` 로 내리고 문장 한 줄을 고르는 데만 쓰이고 버려졌다. 이제 `report` 가 그 값을 `locked` 로 함께 싣는다.

- **값은 `drm` · `phone` 이고, 칸이 없으면 잠긴 파일이 아니다.** 티켓의 예시는 `locked` 였다. 칸 이름을 `locked` 로 하고 값에 조사 도구의 두 판정을 그대로 실었다 — 셸은 칸이 있는지만 봐도 되고, 두 사유의 문장을 가르고 싶으면 값을 본다. 신고 재현 도구(`scripts/report-repro.mjs`)가 이미 같은 말을 쓴다(`verdict: locked` · `lock: drm | phone`).
- **자리는 `status` 바로 뒤다.** `normalize` 가 키 순서를 지키므로 다시 정렬해도 움직이지 않는다.
- **검사기(`scripts/player-data.mjs`)**: 값이 둘 가운데 하나가 아니거나 `not-yet` 가 아닌 행에 칸이 있으면 거부한다. 일부만 다시 잰 결과를 들이는 `import-rows` 는 조사가 잠김을 찾으면 칸을 넣고 못 찾으면 뺀다(운영자가 잠금을 풀어 준 판이 칸을 달고 남지 않게). `--selftest` 76 → 81.
- **되돌림 검사기(`scripts/check-compat-revert.mjs`)**: 행을 견줄 때 보는 칸 목록에 `locked` 를 넣었다. 넣지 않으면 이 회차의 변경이 «바뀐 행 0»으로 세이고 이 칸의 되돌림을 못 본다.
- **계약 문서**: `docs/contracts/featurephone-public-data.md` §1 에 칸의 뜻 · 값 · 「`not-yet` 전부가 잠긴 것은 아니다」를 적었다.

### 3. 2행이 맞는가 — 코퍼스 대조

조사 도구의 파일 판정(`lockOf`)을 지원 목록 429행의 파일 전부에 돌렸다(읽기만 · 429행 전부 디스크에 있다):

| 파일 판정 | `status` | 행 |
|---|---|---:|
| `drm` | `not-yet` | 2 (`dab2d537f3ef` · `60bd6cbc5936`) |
| `phone`(구매 확인 코드가 들어 있다) | `playable` | 41 |
| 없음 | `playable` | 381 |
| 없음 | `limited` | 5 |

`phone` 은 «코드가 들어 있고 게임이 스스로 끝난다»일 때만 잠김이다. 41행은 전부 실행되는 판이라 잠김이 아니다. 그래서 칸은 `drm` 2행뿐이고, 그 2행은 `not-yet` 2행과 같은 행이며 문장도 조사 도구의 `drm` 문장 그대로다.

### 4. 소비자(otterpebble 셸)가 모르는 칸을 무시하는가

읽은 것(otterpebble `origin/main` `83883fab9` · 수정 0):

- `apps/featurephone/scripts/compat-import.mjs` — 유일한 들이는 길이다(수신 워크플로 `wie-artifact-receive.yml:162` 와 실행 중 검사 `lib/updates-server.ts` 가 같은 `validateCompat` 를 쓴다). 이름으로 든 칸만 검사하고 모르는 칸은 보지 않는다. `normalizeCompat` 는 행을 `{ ...x }` 로 옮겨 모르는 칸을 그대로 둔다.
- `apps/featurephone/lib/compat.ts` — `lib/compat.json` 을 `CompatEntry` 로 읽는다. 그 타입에 없는 칸이 데이터에 이미 있다(`sameTitle`). 행의 칸을 세거나 훑는 코드는 `lib` · `app` · `scripts` 에 없고, 행에 `locked` 라는 이름을 쓰는 코드도 없다.

돌려 본 것: 이 브랜치의 `node scripts/player-data.mjs build` 산출물을 그 `compat-import.mjs` 에 넣었다 — 위반 0 · 429종. main 의 파일을 넣은 결과와 견주면 다른 행은 2행이고 다른 칸은 `locked` 하나다. 가져온 뒤에도 그 2행에 `locked: "drm"` 이 남는다.

### 5. 하지 않은 것

- `.jar` 하나로 넣은 일본 판 가리기 · 부속 데이터가 빠진 묶음 가리기(티켓이 뺐다).
- 셸 쪽 수정 — 셸이 `locked` 를 읽고 자기 표 2행을 지우는 일은 otterpebble 티켓의 몫이다.
- 배포 · 셸의 엔진 핀 올리기.
- 회귀 감시(`scripts/regression-diff.mjs`)는 잠긴 행을 여전히 문장으로 가린다. 동작이 같아 손대지 않았다.

### 6. 착지 기준 바뀐 행 · 게이트

PR #751. `git merge-tree --write-tree origin/main HEAD`(rc=0 · 충돌 0)가 만든 트리의 `compat.json` 을 `origin/main`(`9bde47b36`)의 것과 행 전체(모든 칸)로 견줬다:

```text
rows main 429 · landing 429 · rows removed 0 · order same true · top-level keys changed []
rows that differ (whole row, every key): 2
  dab2d537f3ef KTF status not-yet→not-yet · differing keys [locked] · locked="drm" · knownIssues_ko same=true
  60bd6cbc5936 KTF status not-yet→not-yet · differing keys [locked] · locked="drm" · knownIssues_ko same=true
```

`node scripts/check-compat-revert.mjs`: 「브랜치가 main 을 받은 적이 없다 · 착지 기준 바뀐 행 2」. `git diff --numstat origin/main...HEAD -- docs/player-data/compat.json` = `2 0`.

- 커밋 전 게이트(코드 커밋 `dc738ee83` 의 트리): `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · wasm clippy 2종 · `RUST_MIN_STACK=4194304 cargo test --all` · `cargo +beta clippy --all -- -D warnings` 전부 rc=0. 첫 실행은 `cargo fmt --check` 가 새 시험 파일에서 red 였다 — 포맷을 맞추고 처음부터 다시 돌린 값이다.
- 엔진 러너(`AGENTS.md` §The four gates 의 블록): 6줄 전부 `PASS` · rc=0(키 주입 두 픽스처의 paints 79 · 55).
- `node scripts/check-engine-contract.mjs` 146 pass · `node scripts/contract-roundtrip.mjs` 96/96 · `npm run audit` 통과 · `node scripts/player-data.mjs` OK · `--selftest` 81.
- 산출물 크기(로컬 빌드): `wie_web.js` 41,832 B(전과 같다) · `wie_web_bg.wasm` 12,702,792 B(상한 13,500,000).
- 이용자 소식 `docs/player-updates/2026-12-23-uppercase-file-extension-runs.json`(특정 게임이 아닌 전체 소식). 후속 제안 0 — 셸이 `locked` 를 읽는 일은 otterpebble 의 것이고 그 저장소의 회차 기록이 이미 적어 두었다.

### 7. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 고친 15파일의 본문 전체): BOUNDED 1161회 / 376쌍 · SUFFIX-ATTACHED 63회 / 21쌍. 거의 전부가 `docs/player-data/compat.json` 과 그것을 다루는 스크립트에 이 회차 전부터 있던 지원 목록의 제목이다 — 도구는 고친 파일의 본문 전체를 읽고, 이 회차가 그 파일에 더한 것은 `locked` 두 줄이다.

이 브랜치가 더한 줄만(이 절을 쓰기 전 `git diff origin/main...HEAD` 의 `+` 줄 330줄을 저장소 안 임시 경로에 두고 같은 도구에 넣었다 · 이 절은 이름을 적지 않는다): BOUNDED 8회 / 3쌍 · SUFFIX-ATTACHED 0회 / 0쌍. 그 3쌍은 게임이 아니라 `test_data/` 의 커밋된 픽스처 이름 셋이다(코퍼스에 같은 이름의 사본이 있다). 더한 줄에 게임 제목은 없다.

<!-- corpus-name-inflow v1 subjects=15 tree=18f7490fddd9274b B=1161/376 P=9/5 S=63/21 -->
