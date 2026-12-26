## [2026-12-26] 화면에 안 보이는 이름과 `<` `>` 가 든 이름은 지원 목록에 들어가지 못하고, 목록은 쓰다가 끊겨도 그대로다 (wie-player-data-add-new-rows-from-intake-compat-row-drafts-fix)

**무엇을**: PR #769 검수(반려 · F1 ~ F3, 권고 F4 · F5)가 찾은 것을 같은 브랜치에서 고쳤다. ⑴ `add-rows` 가 화면에 아무것도 안 보이는 글자가 든 이름을 거부한다. ⑵ `<` 나 `>` 가 든 이름을 거부한다. ⑶ `content-key.mjs --selftest` 가 깨끗한 체크아웃에서 돈다. ⑷ `add-rows` 와 `import-rows` 가 목록을 임시 파일에 다 쓴 뒤 이름을 바꾼다. ⑸ `add-rows` 가 `generatedAt` · `enginePin` 을 그대로 두는 것을 시험으로 잠갔다.

**왜**: 고치기 전에는 ⑴ 이름 전체가 한글 채움 문자 하나인 파일이 공개 목록에 빈 칸으로 실렸고, 목록의 이름 끝에 그 글자를 붙인 파일이 `--regroup` 없이 «눈으로는 같은 이름의 다른 게임»으로 들어갔다. ⑵ `</script>…` 꼴의 이름이 글자 그대로 목록에 들어갔다(제목을 `<script>` 안에 싣는 셸 화면이 그 글자에서 닫힌다). ⑶ 그 자가시험은 커밋되지 않는 파일을 읽어서 새로 받은 트리에서 죽었다. ⑷ 쓰다가 죽으면 목록이 반쪽 파일로 남았다.

**사용자 영향**: 지금 이용자 화면에는 변화가 없다 — 목록 429행의 이름 가운데 새 규칙에 걸리는 것은 0이고 `compat.json` 은 한 바이트도 바뀌지 않았다(엔진 크레이트 · wasm 공개 API · 게임 파일 무접촉 · Rust 변경 0). 앞으로 이용자가 올린 파일이 위와 같은 이름을 적고 있으면 그 파일은 목록에 들어가지 않고, 사람이 초안의 이름을 고쳐 다시 넣는다.

- 시작점은 PR head `07665ccc3`. 고친 파일은 `scripts/player-data.mjs` · `scripts/content-key.mjs` · `docs/contracts/featurephone-public-data.md`(§4 두 문장) · `docs/report/0745`(틀린 문장 넷 · 유입 표식)다. `AGENTS.md` 는 건드리지 않았다(849줄 그대로).
- 검수가 통과시킨 축(전부 아니면 0 · 이미 있는 판 거부 · 기존 행 불변 · intake 읽기 · `--regroup`)의 코드는 건드리지 않았다. F6 ~ F9 는 티켓의 지시대로 하지 않았다.

### 1. 이름(F1 · F2)

- **고친 곳**: `player-data.mjs` 의 `NAME_REFUSED` 한 줄. 종전 `\p{C}` · 줄 나눔 · `U+FFFD` 에 셋을 더했다.
  - `\p{Default_Ignorable_Code_Point}` — 화면에 그리지 않기로 정해진 글자다. 한글 채움 문자(`U+3164` · `U+115F` · `U+1160` · `U+FFA0`) · 결합 자소 연결(`U+034F`) · 이형 선택자(`U+FE0F` · `U+E0100` · `U+180B`) · `U+17B4` 가 여기 든다. 분류가 글자(`Lo`)나 결합 부호(`Mn`)라 `\p{C}` 에 안 걸렸다.
  - `U+2800`(빈 점자) — 분류가 기호(`So`)이고 위 속성에도 없어서 따로 적었다.
  - `<` · `>`.
- 이름 전체가 그 글자든, 가운데든, 끝이든 같은 검사다(글자 하나씩 본다). 거부 문장은 종전처럼 코드 포인트를 적는다(`fileTitle holds U+3164 — …`) — 안 보이는 글자라 이름으로는 적을 수 없다.
- 그대로 받거나 거부한다는 원칙은 그대로다. 글자를 떼어 내고 받지 않는다.
- 받는 쪽(셸)의 이스케이프는 이 티켓의 일이 아니다(`otterpebble-featurephone-json-ld-escapes-less-than-in-title-data`).
- **이형 선택자가 든 이름도 거부된다**: `U+FE0F` 를 붙여 적는 그림 문자(예: 하트 뒤의 선택자)가 든 이름은 들어가지 못한다. 선택자 없는 그림 문자는 종전대로 들어간다(시험이 있다). 계약이 그 속성 전체를 거부하라고 했고, 목록의 이름에는 그림 문자가 없다.

### 2. 자가시험의 픽스처(F3)

- `content-key.mjs --selftest` 의 intake 단이 `test_data/draw_j2me.jar` 를 디스크에서 읽었다. `*.jar` 는 `.gitignore` 에 걸리는 생성물이라 새로 받은 트리에는 없다.
- 고친 것: 맨 jar 의 바이트를 생성기(`drawFixtureJar()` — 이 파일이 이미 불러 쓰던 것)에서 받는다. 기대하는 지문도 그 바이트의 MD5 로 여기서 계산한다. 나머지 둘(통신사 꾸러미 · jar 하나를 감싼 zip)은 커밋된 파일 그대로다.
- `0745` 가 «커밋된 픽스처»라고 적은 문장 넷을 고쳤다 — `text_j2me.jar` 와 `draw_j2me.jar` 는 `node scripts/make-draw-fixture.mjs` 가 만드는 생성물이고, 커밋된 것은 같은 이름의 `.zip` 이다. 그 회차의 측정값은 그대로다(생성물로 쟀다는 사실만 바로잡았다).

### 3. 쓰기(F4)

- `add-rows` 와 `import-rows` 는 `docs/player-data/compat.json.tmp` 에 다 쓴 뒤 `rename` 한다(`writeCompat()`). 쓰다가 끊기면 목록은 그대로이고 옆에 반쪽 `.tmp` 가 남는다 — `git status` 에 보이고, 다음 쓰기가 덮는다.
- 티켓이 적은 두 명령만 바꿨다. `import` · `normalize` 와 `content-key.mjs write` 는 같은 꼴(바로 쓰기)인 채다.

### 4. 시험

`node scripts/player-data.mjs --selftest`: **116 → 127**(rc 0).

| 더한 시험 | 수 | 무엇을 단언하는가 |
|---|---|---|
| 이름 | 5 | 안 보이는 글자 하나뿐인 이름 다섯 · 빈 점자(혼자 · 가운데) · 가운데와 끝의 안 보이는 글자 다섯 · 목록의 이름 끝에 붙인 경우(`--regroup` 이 있어도) · `<` 만 · `>` 만 · 검수가 든 37자 이름 |
| 그대로인 칸 | 2 | `addRows()` 의 결과와 명령이 쓴 파일에서 행 밖의 칸(`schema` · `generatedAt` · `enginePin`)이 넣기 전과 같다 |
| 끊긴 쓰기 | 4 | 파일 크기 제한(`ulimit -f 1`) 아래에서 `add-rows` · `import-rows` 가 rc 0 이 아니고, 거부 문장이 아니며, 목록이 바이트 그대로다 · 제한을 풀면 같은 인자가 rc 0 이다(실패한 것이 검사가 아니라 쓰기였다는 대조) |

끊긴 쓰기 시험은 스크립트 사본을 `sh -c 'ulimit -f 1 && exec …'` 로 띄운다. 프로세스가 신호로 죽든 `EFBIG` 로 죽든 단언은 같다.

**개악 주입**(스크래치의 `git archive` 사본에서 한 줄씩 · 끝나면 원본으로 되돌림 · 저장소의 파일은 건드리지 않았다): **38건 전부 red**. 이 회차의 11건과 앞 회차의 27건(오늘 파일의 문면으로 다시 적었다)이다.

| 이 회차의 개악 | red 가 된 시험 |
|---|---|
| (F1) `Default_Ignorable_Code_Point` 를 뺌 | 3 |
| (F1) `U+2800` 을 뺌 | 1 |
| (F2) `<` 를 뺌 · `>` 를 뺌 · 둘 다 뺌 | 각 1 |
| (F4) `add-rows` 가 목록에 바로 씀 | 3 |
| (F4) `import-rows` 가 목록에 바로 씀 | 2 |
| (F4) `writeCompat()` 이 임시 파일 없이 바로 씀 | 3 |
| (F5) `addRows()` 가 `generatedAt` 을 지금 시각으로 씀 | 2 |
| (F5) `addRows()` 가 `enginePin` 을 바꿔 씀 | 2 |
| (F5) 명령이 쓰기 직전에 `generatedAt` 을 바꿈 | 1 |

`content-key.mjs --selftest` 는 검수가 고른 개악 셋(접두만 보고 이름을 고름 · 묶음 하나를 빠뜨림 · 바이트의 sha256 을 안 봄)이 `*.jar` 가 없는 사본에서도 전부 red 다(대조군 rc 0 · 10 픽스처).

### 5. 앞 핀과 이 회차의 대조

`*.jar` 와 빌드 산출물이 없는 `git archive` 사본 둘(앞 핀 `07665ccc3` · 이 회차의 코드)에서 같은 것을 돌렸다. 드라이버와 출력은 `~/orchestrator/reports/evidence/wie-player-data-add-new-rows-from-intake-compat-row-drafts-fix/`(`e2e.sh` · `probe.mjs` · `mutate.mjs` · `mutate-content-key.mjs` · 로그)에 있다.

| 무엇 | 앞 핀 | 이 회차 |
|---|---|---|
| 검수가 든 이름 16개(F1 13 · F2 3)를 지어낸 목록에 `addRows()` 로 | 16개 전부 들어감 | **16개 전부 거부** |
| 그 가운데: 목록의 혼자인 행 이름 + `U+3164`, `--regroup` 없이 | 들어감 | 거부 |
| 대조군: 평범한 이름 둘(영문 · 한글) | 들어감 | 들어감 |
| 목록 429행의 `fileTitle` 가운데 `nameErrors()` 가 거부하는 것 | 0 | **0**(새 세 규칙에 걸리는 것도 0) |
| `content-key.mjs --selftest`(`*.jar` 0개) | rc 1 · `ERR_INVALID_ARG_TYPE` | **rc 0** · 10 픽스처 |
| 실제 목록(251,865바이트)에 지어낸 초안 하나를 `add-rows` — 쓰기를 파일 크기 제한으로 끊음 | 204,800바이트 · JSON 아님 | **바이트 그대로** · 옆에 `.tmp` |
| 같은 끊기를 `import-rows`(빈 조사 파일)에 | 204,800바이트 · JSON 아님 | **바이트 그대로** |
| 끊은 뒤 제한 없이 같은 `add-rows` | rc 0 · 1행 추가 | rc 0 · 1행 추가 |

- 생성물 jar 가 있는 이 작업 트리에서는 `content-key.mjs --selftest` 가 12 픽스처 · rc 0 이다.
- 바이너리: `wie_identify` 는 이 트리의 `target/debug/`(12-26 09:02 빌드), wasm 은 작업 트리 `wie-2` 의 `web/src/wasm`(12-26 07:01 빌드 · 읽기만)이다. 둘 다 식별 코드의 마지막 변경(12-25 16:43) 뒤의 빌드이고, 이 브랜치의 Rust 변경은 0이다.
- 끊는 크기가 검수의 수(102,400)와 다른 것은 셸이 제한의 단위를 다르게 읽어서다(이 Mac 의 bash 는 `ulimit -f 200` 을 204,800바이트로 읽는다). 목록이 그보다 크다는 점은 같다.

### 6. 게이트 · 남긴 한계

- 게이트(이 트리 · Rust 변경 0 · 한 줄마다 빌드 슬롯 임대 하나): `cargo fmt --all -- --check` rc 0 · `cargo clippy --all -- -D warnings` rc 0 · wasm clippy 두 줄 rc 0 · `RUST_MIN_STACK=4194304 cargo test --all` rc 0(테스트 바이너리 89 · passed 1206 · failed 0 · ignored 1) · `cargo +beta clippy --all -- -D warnings` rc 0.
- `contract` 잡의 것: `player-data.mjs --selftest` 127 · `player-data.mjs` OK(429 titles) · `check-compat-revert.mjs` «착지 기준 바뀐 행 0».
- 끊긴 쓰기 시험은 `sh` 와 `ulimit -f` 가 있는 곳에서만 뜻이 있다(이 Mac · CI 의 ubuntu). 이 저장소의 `contract` 잡은 ubuntu 에서만 돈다.
- 반쪽 `.tmp` 는 지우지 않는다(신호로 죽으면 지울 수 없다). `.gitignore` 에도 넣지 않았다 — 끊긴 쓰기가 있었다는 흔적이 `git status` 에 보이는 편이 낫다고 봤다.
- 이름의 «뜻»과 결합 문자의 수 · URL(F7)은 종전대로 기계가 보지 않는다. `add-rows` 가 넣은 이름을 출력하므로 그 회차의 PR 에서 사람이 본다.
- 실제 이용자 묶음으로는 돌리지 않았다(티켓의 경계).
- 후속 제안 0.

### 7. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 7파일의 본문 전체): BOUNDED 64회 / 38쌍 · PREFIX-EMBEDDED 4회 / 4쌍 · SUFFIX-ATTACHED 4회 / 1쌍. 앞 핀에서는 57회 / 36쌍 · 4회 / 4쌍 · 4회 / 1쌍이었다(`0745` §9).

- 늘어난 7회 / 2쌍은 전부 픽스처 이름 둘(`draw_j2me` · `text_j2me`)이다. `0745` 의 고친 문장에서 2회, 이 파일에서 5회(§2 의 3회와 이 줄의 2회)이고, 새 쌍 둘은 «이 파일 × 그 두 이름»이다. `scripts/content-key.mjs` 는 5회 그대로다(읽던 파일 이름 하나가 빠지고 주석에 하나가 들었다).
- `scripts/player-data.mjs` 의 BOUNDED 23회(이름 20개)와 SUFFIX-ATTACHED 4회 / 1쌍은 원래 있던 손 표와 그 주석이다. 이 회차는 그 줄을 고치지 않았다(`0745` §9 는 이 파일을 27회라고 적었다 — 도구가 낸 줄을 파일별로 세면 BOUNDED 는 23회이고, 합 64 = `AGENTS.md` 20 · `0745` 10 · 이 파일 5 · worklog 1 · `content-key.mjs` 5 · `player-data.mjs` 23 이다).
- 이 회차가 쓴 시험과 증적의 이름(«Fifth» · «Made Up Zz Qq» 등)은 지어낸 것이다. 목록의 행은 sha256 앞 12자로만 적었다.

<!-- corpus-name-inflow v1 subjects=7 tree=5e4c4438a9083ce1 B=64/38 P=4/4 S=4/1 -->
