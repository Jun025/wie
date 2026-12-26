## [2026-12-26] 목록에 없던 게임의 행 초안을 명령 한 줄로 지원 목록에 넣는다 (wie-player-data-add-new-rows-from-intake-compat-row-drafts)

**무엇을**: `scripts/player-data.mjs` 에 `add-rows [--regroup] <compat-row.json>...` 를 더했다. `scripts/intake-verify.mjs` 가 묶음마다 남기는 행 초안(목록 행 하나 · 키 12개)을 하나 이상 받아 `docs/player-data/compat.json` 에 새 행으로 넣는다. 전부 아니면 0이다. 뒤따르는 `scripts/content-key.mjs write` · `check` 가 코퍼스에 없는 행의 파일을 intake 묶음에서 읽게 했다. 절차는 `docs/contracts/featurephone-public-data.md` §4 에 적었다.

**왜**: 목록 밖 게임 자율 검수가 착지하면 «잘 되는 판을 목록에 올려라» 티켓이 날마다 온다. 지금까지 새 행을 받는 명령이 없었다 — `import` 는 전수 조사 한 벌로 목록을 통째로 바꾸고, `import-rows` 는 이미 있는 행만 받는다. 남는 길은 JSON 을 손으로 붙이는 것뿐이었고, 그 이름은 이용자가 올린 파일에서 나온 글이다.

**사용자 영향**: 이 PR 은 목록을 바꾸지 않는다(`compat.json` diff 0 · 엔진 크레이트 · wasm 공개 API · 게임 파일 무접촉 · Rust 변경 0). 이후 회차가 이용자가 올린 게임을 목록에 올릴 때 이 명령을 쓴다.

### 1. 명령

```
node scripts/player-data.mjs add-rows [--regroup] <compat-row.json>...
```

- 초안마다 먼저 본다: 객체인가 · `sha256` 이 64 hex 인가 · 목록에 이미 있는 판인가 · 같은 초안이 두 번 왔는가 · 행의 키 12개 밖의 키가 있는가(`runtimeAdjustments` · `sameTitle` · `locked` · `playTips_ko` 를 포함한 모든 다른 키) · `platform` · `changes` 가 빈 배열인가 · 이름(§2).
- 그다음 초안을 목록 행의 키 순서로 다시 짜서 기존 행과 함께 `retitle()` 에 넣고, 그 결과 전체를 `validateCompat()` 으로 잰다. 두 함수는 고치지 않았다.
- 하나라도 걸리면 사유를 전부 모아 내고(sha256 앞 12자로 가리킨다) 아무것도 쓰지 않는다 — rc 1. 초안이 0개면 rc 2. 파일은 모든 검사가 끝난 뒤 한 번 쓴다.
- 읽지 못하는 파일 · JSON 이 아닌 파일 · 잘못 친 옵션(`--regrup` 은 파일 이름으로 읽힌다)도 거부다. 파서의 오류 글은 파일 본문을 인용하므로 내보내지 않는다.
- 커밋된 `generatedAt` · `enginePin` 은 그대로다.
- `import` · `import-rows` 의 코드는 건드리지 않았다(`import-rows` 머리 주석의 «새 행은 `import` 로 온다»에 `add-rows` 를 더한 것이 전부다).

### 2. 이름 — 이용자가 올린 파일에서 나온 글

초안에서 이름으로 읽는 것은 `fileTitle` 하나다. 초안의 `title` · `game` · `variant` 는 읽지 않는다 — 여느 행처럼 `retitle()` 이 `fileTitle` 에서 다시 만든다. 그 글은 그대로 받거나 거부하고, 고쳐 쓰지 않는다(`fileTitle` 은 «파일이 적은 이름»의 기록이고, 조용히 다듬은 글은 그 기록이 아니다).

| 무엇 | 처리 |
|---|---|
| 빈 이름 · 공백뿐 · 글이 아님 · 칸 없음 | 거부 |
| 파일 표식뿐인 이름(`[1]` 등 — 표식을 떼면 남는 것이 없다) | 거부 |
| 40자 초과(코드 포인트로 센다) | 거부 — 지금 목록 429행의 가장 긴 `fileTitle` 은 16자다. 검수 도구는 100자에서 자른다 |
| 제어 문자(C0 · C1 · 탭 · 줄바꿈 · ESC) | 거부 |
| 서식 문자(방향 뒤집기 `U+202E` · 폭 없는 글자 · BOM) · 미배정 · 사용자 영역 · 짝 잃은 서러게이트 | 거부 |
| 줄 나눔 문자(`U+2028` · `U+2029`) · `U+FFFD`(다른 문자셋으로 풀린 흔적) | 거부 |
| 앞뒤 공백 · 겹친 공백 · `U+0020` 이 아닌 공백(`U+00A0` · `U+3000`) | 거부 |

거부 사유에는 이름 자체를 싣지 않고 걸린 글자의 코드 포인트(`U+202E`)를 싣는다. 거부된 이름은 사람이 파일의 설명 파일을 보고 초안의 `fileTitle` 에 적는다 — 이름을 주는 옵션은 두지 않았다(§8).

### 3. 목록에 있던 행

티켓의 문장은 «기존 행의 바이트는 바뀌지 않는다»이다. 그런데 `retitle()` 은 묶음 전체를 다시 만들기 때문에, 새 행 하나가 기존 행을 바꾸는 길이 셋 있다. 명령은 `retitle()` 뒤의 기존 행을 커밋된 행과 칸마다 견주어, 달라지는 행이 하나라도 있으면 거부한다.

| 경우 | 기존 행에서 바뀌는 칸 | 명령 |
|---|---|---|
| 같은 통신사에 같은 이름의 행이 하나 있다 | `sameTitle` 이 붙는다(검사기가 요구한다) | 거부 · `--regroup` 으로 연다 |
| 같은 묶음의 라벨이 새 행과 겹친다 | `variant` 가 `null` 이 된다 | 거부 · `--regroup` 으로 연다 |
| 새 파일의 표기가 묶음의 대표 표기가 된다(대문자 · 띄어쓰기가 더 많다) | `title` · `game` | 거부 · `--regroup` 으로도 안 열린다 — `SAME_NAME_HAND` 에 그 파일의 이름을 목록의 표기로 적는다 |

- `--regroup` 은 `variant` · `sameTitle` 두 칸만 연다. 움직인 기존 행은 sha256 앞 12자로 출력한다. 같은 통신사의 같은 이름은 «같은 게임의 다른 판인가»를 두 파일로 견주어야 하는 자리(계약 §1 `sameTitle`)이고, 그 이름은 파일이 스스로 적은 것이라 기본값을 거부로 두었다.
- 문면을 글자 그대로만 지키면 «같은 통신사 · 같은 이름의 둘째 판»을 넣는 길이 없어진다(기존 행에 `sameTitle` 이 반드시 붙는다). 그래서 기본은 문면대로 두고 옵션을 하나 두었다 — 총괄이 문면을 예외 없이 원하면 옵션을 지우면 된다(시험 2건이 함께 빠진다).
- 통신사가 다른 같은 게임(정규화하면 같은 이름)은 기존 행을 바꾸지 않으므로 그대로 들어가고, 새 행이 묶음의 표기를 따른다.
- 묶음 안의 자리는 `retitle()` 의 순서대로다 — 새 행이 묶음의 대표(첫 행)가 될 수 있다. 이는 행의 바이트가 아니라 순서다.
- **`contentKey` 가 목록의 행과 같은데 `game` 이 다르면 거부한다.** 지금 목록에서 지문을 나눠 갖는 묶음 21개 가운데 `game` 이 갈리는 것은 0이고 통신사가 갈리는 것도 0이다(이 회차 실측). 본체가 같으면 같은 게임인데, 파일이 적은 이름 때문에 다른 게임으로 실리는 것을 막는다. `SAME_NAME_HAND` 로 이름을 맞추면 들어간다.

### 4. `content-key.mjs` 가 intake 묶음을 읽는다 — 티켓 문면 밖에서 고친 한 가지

티켓은 «뒤이어 `content-key.mjs write` → `check`»를 절차로 적으라고 했고, ops 의 티켓 틀(`templates/fp-intake-list.tpl` · PR 1877)은 `check` 의 rc 0 을 요구하면서 묶음의 `game.bin` 을 묶음 밖으로 옮기지 말라고 한다. 그런데 `content-key.mjs` 는 `--corpus` 아래의 `*.zip` · `*.jar` 일반 파일만 읽었다. intake 로 들어온 행의 파일은 `~/.local/share/fp-intake/<sha256>/game.bin` 이라 보이지 않고, `check` 는 그 행을 «못 쟀다»(rc 2)로 낸다 — 이 명령이 넣은 행마다 그렇다(§6 A2 가 그 재현이다).

- 고친 것: `write` · `check` 가 코퍼스에서 못 찾은 행을 intake 뿌리(`--intake <dir>` · 없으면 `WIE_INTAKE_ROOT` · 없으면 `~/.local/share/fp-intake`)에서 찾는다. 찾는 일은 주간 퇴행 감시가 쓰는 `regression-diff.mjs intake` 를 그대로 부른다(바이트의 sha256 이 디렉터리 이름과 같아야 하고 · `game.bin` 이 링크면 뺀다 — `docs/report/0741` §3). 링크는 임시 디렉터리에 `<sha12>.<zip|jar>` 로 만들고 프로세스가 끝날 때 지운다. 파일은 그 자리에서 읽는다.
- **어느 이름으로 읽는가.** 묶음에는 파일 이름이 없는데 엔진(`wie_identify`)은 이름으로 담긴 방식을 읽는다 — 같은 바이트가 `.zip` 과 `.jar` 에서 다른 지문을 낸다(§7 의 표). 지문의 접두로는 못 가른다: jar 하나를 감싼 zip 도 `jar:` 다(12-25 착지). 그래서 «행이 이미 가진 지문을 엔진이 그대로 내는 이름»으로 읽는다(`.zip` 먼저 · 다음 `.jar`). 어느 이름도 그 지문을 내지 않으면 접두대로 읽어 `check` 가 차이로 보인다. 접두만 보고 고르면 `write` 가 감싼 zip 의 맞는 지문을 «파일 자체의 MD5»로 조용히 바꿔 쓴다 — 그 개악은 selftest 가 red 로 낸다.
- intake 뿌리가 없으면 전과 같다(찾은 것 0).
- `content-key.mjs --selftest` 에 한 묶음을 더했다: 픽스처 셋(통신사 꾸러미 · 맨 jar · jar 하나를 감싼 zip — 꾸러미와 감싼 zip 은 커밋된 파일이고, 맨 jar 는 커밋되지 않는 생성물이라 `-fix` 회차부터 생성기 `drawFixtureJar()` 의 바이트를 쓴다 · `docs/report/0747`)을 묶음 꼴로 놓으면 sha256 으로 찾아 파일 그대로와 같은 지문을 낸다 · 바이트가 디렉터리 이름과 다른 묶음은 그 행의 파일이 아니다 · 지문이 틀린 행도 읽기는 한다(접두대로) · 뿌리가 없으면 0.

### 5. 시험

`node scripts/player-data.mjs --selftest`: 81 → **116**(함수 29 · 명령 6). 지어낸 초안과 지어낸 목록(혼자인 KTF 행 · 혼자인 SKT 행 · 화면 크기로 갈리는 LGT 한 쌍)으로 잰다. 명령 6건은 이 스크립트의 사본을 임시 디렉터리의 지어낸 목록 옆에 두고 실제로 띄운다.

- 새 행 1개(이름 · 키 순서 · 검사기 통과) · 여러 개(순서가 `retitle()` 의 것) · 기존 행이 바이트 그대로.
- 이미 있는 판 · 그것이 섞인 묶음 · 같은 초안 두 번 · 검사기가 거부하는 값이 섞인 묶음 · 문장 없는 `limited` · `contentKey` 없음/손으로 친 값 · 모르는 키 다섯 · 빈 배열이 아닌 `changes` · 행이 아닌 것 다섯 · `platform` 셋.
- 같은 게임의 기존 묶음: 다른 통신사(표기를 따른다) · 대표 표기를 바꾸는 표기(거부 · `--regroup` 으로도) · 기존 쌍에 셋째로(기존 행 그대로) · 혼자인 행 옆(거부 → `--regroup` 으로 들어가고 두 칸만 움직인다) · 라벨이 겹침(거부) · 본체가 같고 이름이 다름(거부) · 본체가 같고 이름이 같음.
- 이름: §2 의 표 전부(경계 40자 · 41자 · 코드 포인트로 세기 포함)와 «초안의 `title` · `game` · `variant` 는 읽지 않는다».
- 명령: 거부 다섯 꼴(걸리는 초안 · 찢긴 파일 · 없는 파일 · 못 움직이는 묶음 · 잘못 친 옵션)이 rc 1 이고 파일이 그대로 · 초안 0개는 rc 2 · 두 개가 들어가고 기존 행의 글이 파일에 그대로 · 다시 주면 거부 · `--regroup` 이 명령까지 닿는다 · 쓴 파일이 같은 사본의 검사를 지난다.

**검사를 뺀 개악 27건 — 전부 red**(한 번에 하나씩 빼고 selftest 를 돌렸다 · 끝나면 원본으로 되돌린다):

| 뺀 것 | red 가 된 시험 수 |
|---|---|
| 이미 있는 판 거부 | 2 |
| 두 번 준 초안 거부 | 1 |
| 모르는 키 거부 | 1 |
| `platform` 사전 검사 | 1 |
| `changes` 빈 배열 검사 | 1 |
| 이름 검사 전체 | 10 |
| 글이 아닌 이름 | 1 |
| 빈 이름 | 1 |
| 길이 상한 | 1 |
| 길이를 UTF-16 단위로 셈 | 1 |
| 제어 · 서식 문자 검사 | 6 |
| `U+FFFD` 허용 | 1 |
| 제어 문자(Cc)만 보고 서식 문자는 허용 | 5 |
| 줄 나눔 문자 허용 | 1 |
| 공백 검사 | 1 |
| 표식뿐인 이름 | 1 |
| 초안의 `title` 을 이름으로 읽음 | 1 |
| 초안의 키를 그대로 실음 | 1 |
| `validateCompat` | 3 |
| 본체가 같고 이름이 다름 | 1 |
| 기존 행 불변 검사 | 8 |
| `--regroup` 없이도 묶음 칸 변경 허용 | 7 |
| `--regroup` 이 모든 칸 변경 허용 | 1 |
| 명령이 검사 전에 파일을 씀 | 6 |
| 명령이 거부 뒤에도 씀 | 2 |
| 명령이 `--regroup` 을 넘기지 않음 | 2 |
| 초안 0개를 usage 로 보지 않음 | 1 |

`node scripts/content-key.mjs --selftest`: 12 픽스처 그대로 + intake 묶음 한 단(§4). «접두만 보고 이름을 고른다»로 바꾸면 red(rc 1 · 감싼 zip 의 지문이 달라진다).

### 6. 실제 목록의 사본에서 돌린 것

저장소의 `compat.json` 은 건드리지 않았다. 스크래치 디렉터리에 `scripts/` · `docs/player-data` · `docs/contracts` · `docs/player-updates` 를 복사하고 거기서 돌렸다(스크립트는 자기 자리에서 뿌리를 정한다). 사본의 `compat.json` 은 시작과 끝에 저장소의 것과 같은 바이트이고(sha256 앞 12자 `834268b2290b`), 저장소 쪽은 `git status` 에 나오지 않는다.

- intake 뿌리: 스크래치에 `intake-verify.mjs make-bundle` 로 만든 묶음 둘 — `test_data/text_j2me.jar`(맨 jar · 커밋된 파일이 아니다: `*.jar` 는 `.gitignore` 에 걸리고 `node scripts/make-draw-fixture.mjs` 가 만드는 생성물이다. 커밋된 것은 `text_j2me.zip` 이다) · 커밋된 픽스처 `test_data/mmpp_j2me.zip`(jar 하나를 감싼 zip). 게임 파일이 아니다. 이 둘을 고른 이유: 다른 픽스처 9개는 `game_lab/fpperf-f1/` 아래에 사본이 있어 코퍼스에서 잡힌다(이 회차 실측) — intake 길을 타지 않는다.
- 초안: 지어낸 것. 픽스처 둘의 초안은 지문 · 통신사를 `wie_identify` 가 그 픽스처에서 낸 값으로, 이름은 지어서 적었다. 나머지는 어느 파일의 것도 아닌 sha256(같은 글자 64개)이다.
- 코퍼스: 로컬 `game_lab`(읽기만 · zip/jar 591개 · 목록 429행 전부가 거기 있다).
- 바이너리: ★이 트리에서 빌드한 것이 아니다 — 빌드 슬롯 줄이 길어(short 3칸 만석 · 대기 8 ~ 11) 형제 트리의 것을 썼다. `wie_identify` = 이 저장소 본 체크아웃의 `target/release/`(12-26 08:50 빌드 · 그 트리의 HEAD 는 이 브랜치의 base 와 `wie-lgt` · `wie-wipi-c` 의 그리기 파일 4개만 다르다) · wasm = 작업 트리 `wie-2` 의 `web/src/wasm`(12-26 07:01 빌드 · 그 트리의 HEAD 는 이 브랜치의 base 와 같다). 둘 다 식별 코드의 마지막 변경(12-25 16:43) 뒤의 빌드다. 이 트리의 12-03 바이너리는 낡아서 쓰지 않았다(`draw_j2me.zip` 을 못 알아본다).

| | 무엇 | rc | 결과 |
|---|---|---|---|
| A1 | `add-rows` 초안 2개(픽스처 묶음) | 0 | 2행 추가 · 431행 |
| A2 | `content-key check` — intake 뿌리 없이 | 2 | `431 rows · 429 on disk` · `UNMEASURED: 2 rows have no file in the corpus` — 고치기 전의 동작이다 |
| A3 | `content-key write --intake <스크래치>` | 0 | `431 of 431 rows keyed` · 파일 바이트 그대로(초안의 지문이 파일의 것과 같다) |
| A4 | `content-key check --intake <스크래치>` | **0** | `431 rows · 431 on disk` · 커밋 == 네이티브 431/431 · 네이티브 == wasm 431/431 · 통신사 · 모델 431/431 |
| A5 | `player-data.mjs`(목록 검사기) | 0 | `431 titles` · 지문을 나눠 갖고 상태가 갈리는 묶음 0 |
| A6 | 기존 429행 대조 | – | 429행 전부 바이트 동일 · `generatedAt` · `enginePin` 그대로 · 새 행의 키 12개가 목록 행의 순서 · `fileTitle` «Fixture One [1.0]» → `title` «Fixture One» |
| B1 | 지어낸 초안 3개(KTF · SKT `limited` · J2ME 한글 이름) | 0 | 3행 추가 · 432행 |
| B2 | 같은 3개를 다시 | 1 | 셋 다 `already a row` · 파일 그대로 |
| B3 | 그 뒤 검사기 | 0 | `432 titles` |
| C1 | 좋은 초안 + 목록에 있는 판 | 1 | `already a row` · 파일 그대로 |
| C2 | 좋은 초안 둘 사이에 `status` 가 틀린 초안 | 1 | `status not in …` · 파일 그대로 |
| C3 | 좋은 초안 + 이름에 `U+202E` | 1 | `fileTitle holds U+202E` · 파일 그대로 |
| C4 | 목록의 혼자인 KTF 행과 같은 이름 | 1 | 그 행이 `sameTitle` 에서 바뀐다고 거부 · 파일 그대로 |
| C5 | 같은 것에 `--regroup` | 0 | 1행 추가 · 기존 1행 재묶음(sha256 앞 12자 출력) |
| C6 | 그 뒤 검사기 | 0 | `430 titles` |
| C7 | 목록의 행과 `contentKey` 가 같고 이름이 다름 | 1 | `the same body (contentKey) as …` · 파일 그대로 |
| C8 | 목록의 SKT 행 이름을 대문자 · 띄어쓰기로 바꾼 표기(`--regroup` 포함) | 1 | 그 행이 `title · game` 에서 바뀐다고 거부 · 파일 그대로 |

### 7. 이 회차가 본 것 — intake 검수가 jar 하나를 감싼 zip 을 맨 jar 로 읽는다(고치지 않았다)

같은 바이트를 두 이름으로 `wie_identify` 에 주었다(픽스처 — `text_j2me.jar` 는 생성기가 만든 것이고 나머지 셋은 커밋된 파일이다 · 지문은 앞 4자만):

| 픽스처 | `.zip` 으로 | `.jar` 로 |
|---|---|---|
| `helloworld_ktf.zip`(통신사 꾸러미) | `zip:454d` KTF | `jar:d40b` J2ME |
| `text_j2me.jar`(맨 jar) | 못 알아본다 | `jar:582e` J2ME |
| `draw_j2me.zip`(jar 하나를 감싼 zip) | `jar:499b` J2ME | `jar:50dc` J2ME |
| `mmpp_j2me.zip`(jar 하나를 감싼 zip) | `jar:e953` J2ME | `jar:37fa` J2ME |

`scripts/intake-verify.mjs` 와 `scripts/regression-diff.mjs`(`intakeLinks`)는 «묶음의 지문이 `jar:` 면 `.jar`»로 이름을 정한다. 감싼 zip 두 픽스처로 만든 묶음을 `intake-verify.mjs --batch` 에 주니 둘 다 `not-yet [boot-fail]`(0.4 ~ 0.5초)이었고, 판정이 적은 지문(`jar:50dc` · `jar:37fa`)이 묶음이 적은 지문(`jar:499b` · `jar:e953`)과 달랐다 — 감싼 zip 을 맨 jar 로 읽었다. 이 꼴로 올린 게임은 브라우저에서는 부팅하는데(12-25 착지) 검수에서는 «아직 안 돼요»가 된다. 검수 도구의 판정 규칙이라 이 티켓에서 고치지 않았고 `docs/worklog/2026-12-26-player-data-add-rows.json` 의 제안으로 올렸다. `content-key.mjs` 는 그 규칙을 물려받지 않게 했다(§4).

### 8. 게이트 · 남긴 한계

- 게이트(이 트리 · Rust 변경 0): `cargo fmt --all -- --check` rc 0 · `cargo clippy --all -- -D warnings` rc 0 · wasm clippy 두 줄 rc 0 · `RUST_MIN_STACK=4194304 cargo test --all` rc 0(테스트 바이너리 89 · passed 1206 · failed 0 · ignored 1) · `cargo +beta clippy --all -- -D warnings` rc 0.
- `contract` 잡의 것: `player-data.mjs --selftest` 116 · `player-data.mjs` OK(429 titles) · `check-doc-liveness-parity` · `check-engine-runner-fixtures` · `check-worklog-json` · `audit-no-leak.sh` rc 0 · `regression-diff.mjs selftest` 74/74 · `AGENTS.md` 849줄.
- 실제 이용자 묶음으로는 돌리지 않았다(티켓의 경계). 묶음은 픽스처(생성기가 만든 jar 하나 · 커밋된 zip 하나)로 만든 것이고, 이 Mac 에는 intake 뿌리가 아직 없다.
- 이름의 «뜻»은 보지 않는다 — 광고 글귀 · 남의 게임 이름 · 욕설은 글자로는 정상이다. `add-rows` 가 넣은 이름을 그대로 출력하므로 그 회차의 PR 에서 사람이 본다.
- 거부된 이름을 주는 옵션은 없다. 초안의 `fileTitle` 을 사람이 고쳐 다시 넣는다(초안은 저장소 밖 묶음 디렉터리에 있다).
- `--regroup` 으로 들어간 묶음의 `sameTitle` 은 `undetermined` 다. `same-game` 은 종전대로 `SAME_GAME` 에 손으로 적는다.
- intake 묶음이 지워지면 그 행은 `content-key check` 에서 다시 «파일 없음»(rc 2)이 된다. 묶음은 그 자리에 둔다는 것이 ops 틀의 규칙이다.
- 후속 제안 1건(§7).

### 9. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 6파일의 본문 전체): BOUNDED 57회 / 36쌍(이 절을 쓰기 전에는 54회였다 — 이 절이 픽스처 이름을 세 번 적는다) · PREFIX-EMBEDDED 4회 / 4쌍 · SUFFIX-ATTACHED 4회 / 1쌍.

- 이 회차가 더한 줄에 걸린 이름은 커밋된 픽스처 이름 셋뿐이다(`test_data/` 의 `draw_j2me` · `helloworld_ktf` · `text_j2me` — 이 파일 8회 · worklog 1회 · `scripts/content-key.mjs` 5회 가운데 이 회차가 더한 것). 도구가 낸 이름 31개를 이 커밋이 더한 줄 449개와 대조해 확인했다.
- `scripts/player-data.mjs` 의 27회(이름 20개)와 SUFFIX-ATTACHED 4회 / 1쌍은 원래 있던 손 표(`SAME_NAME_HAND` · `SAME_GAME`)와 그 주석이다 — 목록의 `title` 을 정하는 표라 이름이 거기 있어야 한다. 이 회차는 그 줄을 고치지 않았다. `AGENTS.md` 의 20회는 원래 있던 글 속의 픽스처 이름이다.
- 이 회차가 쓴 시험의 이름(«Star Run» · «Twin» · «New Game» 등)과 사본 실행의 초안 이름은 지어낸 것이다. 사본 실행에서 도구가 출력한 목록의 이름은 이 문서에 옮기지 않았다 — 목록의 행은 sha256 앞 12자로만 적었다.

이 절의 수는 PR head `07665ccc3` 때의 것이다. `-fix` 회차가 문서를 고친 뒤의 수와 표식은 `docs/report/0747` §7 에 있다(표식은 그쪽으로 옮겼다).
