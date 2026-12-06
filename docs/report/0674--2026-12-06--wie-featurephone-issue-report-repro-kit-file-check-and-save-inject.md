## [2026-12-06] 이용자가 알린 문제를 이 Mac 에서 사람 없이 다시 만드는 도구 — 신고 묶음의 파일 판정(`report-repro.mjs filecheck`) · 신고자의 세이브를 넣고 그 자리부터 도는 실행(`run` · `wie_validate --import-saves`) (wie-featurephone-issue-report-repro-kit-file-check-and-save-inject)

**무엇을**: 신고 묶음 디렉터리 하나를 받아 ⑴ «이 Mac 이 같은 파일을 갖고 있는가 · 돌릴 수 있는 판인가» 를 `filecheck.json` 으로 내고 ⑵ 돌릴 수 있으면 신고자의 세이브를 넣어 헤드리스로 돌린 뒤 캡처 · 판정 줄 · `repro.json` 뼈대를 남기는 `scripts/report-repro.mjs` 를 더했다. 세이브를 넣는 길이 없던 `wie_validate` 에 `--import-saves` · `--export-saves` 를 더했고, 그 해석은 브라우저 호스트의 것 한 벌이다. 잠금 · 통신망 벽은 census 의 판별 함수를 내보내 그대로 부른다.

**왜**: 기획 `~/orchestrator/planning/featurephone-issue-report-autopilot-v1.md` 의 W(§4.4 ~ §4.7 이 계약). 제보 38건을 읽어 처리하는 기구가 없고, 헤드리스 실행기는 세이브를 받지 못해 «저장한 자리에서 나는 문제» 를 다시 만들 수 없었다.

**사용자 영향**: 이 회차만으로 이용자에게 보이는 것은 없다 — 게임이 도는 방식은 그대로다(브라우저 엔진의 세이브 읽기 · 쓰기는 파일을 옮겼을 뿐이고, 내보내는 표면 · 블롭 형식은 같다). 뒤따르는 수거 · 발권 기구(orchestrator O1 · O2)가 이 도구를 불러 신고마다 «확인했어요 / 같은 파일이 없어요» 를 돌려주게 된다.

### 1. 만든 것

| 조각 | 자리 | 한 줄 |
|---|---|---|
| 세이브 블롭 한 벌 | `wie_featurephone/src/saves.rs` | `lib.rs` 의 `export_saves` · `import_saves` 본문을 옮긴 `encode` · `parse`. `wie_validate` 가 이 파일과 `filesystem.rs` · `store.rs` 를 경로로 컴파일한다(`tests/save_store.rs` 와 같은 방식 — Constraint 7 의 «wasm32 밖에서는 빈 크레이트» 는 그대로) |
| `wie_validate --import-saves FILE` | `wie_cli/src/bin/wie_validate.rs` | 첫 부팅 전에 레코드 저장소 · 세이브 파일을 넣는다. 머리가 틀리거나 잘린 묶음 · 없는 파일은 아무것도 부팅하지 않고 `UNMEASURED`(rc 2). JSON 에 `saves.imported` · `saves.imported_reads`(게스트가 그 레코드를 읽은 횟수) |
| `wie_validate --export-saves FILE` | 같은 파일 | 실행이 끝날 때 같은 형식으로 쓴다. 왕복(저장 → 내보내기 → 넣기)에 필요해 더했다 — 티켓 문안에는 없다 |
| census 판별 내보내기 | `scripts/playability-census.mjs` | `lockOf` · `lockVerdict` · `netConnects` · `netWall` · `HAND_WALL` · `probe` · `validate` · `fingerprint` · `maxRun` 등에 `export`. import 될 때는 명령을 돌리지 않는다(`MAIN`). 판별 코드는 한 줄도 옮기지 않았다(selftest 용 `storedZip` 만 블록 밖으로) |
| `report-repro.mjs index` | `scripts/report-repro.mjs` | `game_lab/report-repro/index.json`(git 밖) — 경로 · sha256 · contentKey(`wie_identify` 바이너리) · MIDlet 이름 · 제작사 · 버전. 크기 · mtime 이 같은 파일은 다시 읽지 않는다 |
| `filecheck <묶음>` | 같은 파일 | `match` · `lock` · `netwall` · `compat` · `pin_delta` · `verdict` 를 `filecheck.json` 으로 |
| `run <묶음>` | 같은 파일 | `ok` · `sibling-ok` 일 때만. `repro/` 에 캡처(`shots/` · `last.png`) · `validate.json` · `repro.json` · 끝났을 때의 세이브(`after.wiesav`) |

명령 · 산출물 · rc 의 정본은 스크립트 머리다. 요지:

- **match** — `exact` = 신고 sha256 이 색인에 있다 · `sibling` = contentKey 가 같다(같은 jar 를 다르게 싼 것), 또는 MIDlet 이름 · 제작사 · 버전 셋이 모두 같다 · `none`.
- **lock · netwall** — census 의 probe 두 번(키 27개 30초 · 키 없이 30초)을 그 자리에서 돌려 census 의 함수에 넣는다. 암호 컨테이너(`drm`)는 바이트로 정해지므로 돌리지 않는다. 호스트가 굶긴 probe 는 판정이 아니다(rc 2 · 다시 돌린다).
- **verdict** — `unknown-file`(일치 없음) · `locked` · `nongame`(일치한 파일을 어느 로더도 받지 않거나 `_nongame/` 에 있다) · `ok` · `sibling-ok`.
- **run 의 키** — `--keys` → 이름에 그 파일의 sha12 가 든 첫 레시피(`docs/keys` → `game_lab/recipes-progress` · `recipes-long` · `recipes` · `recipes-sound`, 소리 신고는 `recipes-sound` 먼저) → 없음. 레시피 · 기본은 `--secs`(기본 90)에서 자르거나 census 의 진행 순환으로 채우고, `--keys` 는 적힌 길이 그대로 돈다.
- **유형별 숫자(`measured`)** — `wont-start`: 그림이 나왔는가 · 몇 초 캡처에 처음 잡혔는가 / `freeze`: 같은 캡처가 이어진 가장 긴 구간 · 끝 구간(초) / `sound`: 싱크에 닿은 재생 수 · 이벤트가 실린 수 / `save`: 레코드 쓰기 · 재부팅 뒤 되읽기 · 넣은 세이브의 읽기. `screen` · `input` · `other` 는 캡처만.
- **신고 화면과의 차이(`shot_diff`)** — 신고자의 화면 사진과 마지막 캡처 · 가장 가까운 캡처를 census 의 16×16 휘도 격자로 견준다(8칸 넘게 다르면 census 가 «다른 화면» 으로 치는 선).
- `reproduced` · `class` · `fix` · `note` 는 `null` 로 둔다 — 캡처를 본 레인이 채운다.

### 2. 게임 파일 무수정 원칙 · 게임 바이트 금지와의 관계

- 코퍼스 파일은 읽기만 한다. `run` 은 스크래치에 `<sha12>.zip` 이름의 심볼릭 링크를 만들어 그 링크로 돌리고 끝나면 지운다 — 캡처 이름 · 판정 줄 · 오류 문구에 제목 대신 sha12 가 들어가게 하려는 것이고, 원본은 이름도 바이트도 그대로다.
- 묶음 디렉터리에 쓰는 것은 JSON · PNG(그려진 화면) · 키 목록 · stderr 꼬리 · `WIESAV01` 세이브뿐이다. 수용 실행 다섯 묶음을 훑은 결과: `json 20 · png 224 · stderr 4 · txt 4 · wiesav 5`, zip · jar 0, `wiesav` 가 아닌 이진 파일 0.
- `filecheck.json` 의 `corpus_ref` 는 `game_lab/` 아래 상대 경로라 파일 이름이 들어 있다(계약 §4.5 가 «로컬 전용» 으로 정한 칸). 도구가 화면에 찍는 줄에는 sha12 만 나온다.
- 색인은 `game_lab/` 아래라 git 이 보지 않는다(`git status` 에 나오지 않음 — §3-4).
- 묶음의 `body.txt` 는 열지 않는다. `bundle.json` 의 값은 자료로만 쓴다: 세이브 · 화면 사진 경로는 묶음 디렉터리 밖을 가리키면 버리고, 엔진 핀은 16진수일 때만 git 에 넘기고, 유형은 §4.1 의 여덟 값이 아니면 `other` 다.
- 잠긴 판은 풀지 않는다 — `locked` 로 닫고 돌리지 않는다.

### 3. 수용 기준별 증거

판 이름은 sha256 앞 12자다. 실행은 전부 `WIE_AOT=off`(브라우저가 싣는 인터프리터) · release · 한 번에 에뮬레이터 하나.

**1. `--import-saves` 왕복** — `c1718bcdf8a9`(LGT).

| 단계 | 한 것 | 결과 |
|---|---|---|
| 저장 → 내보내기 | 그 판의 진행 레시피 100초 + `--export-saves` | 레코드 쓰기 9회 · 블롭 32,734 B |
| 넣지 않은 새 실행 | 같은 키(`WAIT:8` + `OK:3` 여덟 번) | 제목 메뉴의 커서가 «새로하기» 에 있고 «이어하기» 는 흐리다. 확인을 누르면 «새로운 게임을 시작하면 기존의 저장된 데이터는 삭제 됩니다» 창. 레코드 쓰기 2 · 읽기 0 |
| 넣은 새 실행 | 같은 키 + `--import-saves` | 제목 메뉴의 커서가 «이어하기» 에 있고, 확인을 누르면 저장한 장면(성 안 복도)에서 이어진다. `imported` 저장소 4 · 레코드 4, `imported_reads` 12, 쓰기 0 |

  같은 것을 도구로(`run <묶음> --keys …` · 묶음에 그 `save.wiesav` 와 «이어하기» 메뉴 화면 사진을 넣어): `save true` · `imported_reads` 12 · 쓰기 0 · 부팅 1. `shot_diff` 는 신고 화면과 가장 가까운 캡처가 30초 캡처이고 256칸 중 2칸 차이(같은 화면 — 눈으로도 «이어하기» 에 커서가 선 그 메뉴다), 마지막 캡처는 115칸 차이(이어진 장면)라고 낸다. 다른 두 판도 같은 방향이다 — `0266ca417880` 넣으면 읽기 24 · 쓰기 0(넣지 않으면 쓰기 7), `870cd071b4dc` 는 넣지 않으면 첫 실행이 스스로 끝나 다시 켜지고(부팅 2) 넣으면 한 번에 간다.
  깨진 묶음: `cargo test` 의 `a_broken_save_blob_is_unmeasured_and_boots_nothing` — 머리 한 글자가 다른 것 · 끝 2바이트가 잘린 것 · 없는 파일 셋 다 `UNMEASURED` · rc 2 · ticks 0. 왕복은 `a_save_blob_goes_in_before_boot_and_comes_out_the_same`.

**2. `filecheck` 합성 묶음** — `node scripts/report-repro.mjs selftest` 23/23(게임 파일 없이: 커밋된 fixture 와 그 자리에서 만든 zip · `wie_validate` 는 «그 실행이 했을 말» 을 하는 셸 스크립트).

| 합성 묶음 | verdict | lock | 일치 근거 |
|---|---|---|---|
| 같은 파일 | `ok` | none | sha256 |
| 본체만 일치(다른 sha256 · 같은 contentKey) | `sibling-ok` | none | contentKey |
| 목록 밖 | `unknown-file` | none | — |
| DRM 잠금(odcf 컨테이너) | `locked` | drm | sha256 |
| 단말 잠금(구매 확인이 있고 스스로 꺼진다) | `locked` | phone | sha256 |
| 구매 확인이 있으나 계속 도는 판 | 잠금 아님 | none | sha256 |
| 이름 · 제작사 · 버전 일치 / 이름만 일치 | 일치 / 불일치 | — | ident / — |
| 서버에 250번 접속을 묻는 판 | `ok` · `netwall true` | none | sha256 |

  census 호출을 빼는 개악 셋: `lock = lockVerdict(found, runs)` 를 `null` 로 → 21/23, `lockOf(path)` 를 `null` 로 → 21/23(두 번 다 DRM · 단말 잠금 두 줄이 RED), `netWall(connects) ||` 를 지우면 → 22/23(통신망 벽 줄이 RED). 마지막 것은 처음 selftest 가 잡지 못해 사례를 더했다. 실물 DRM 판 `60bd6cbc5936` 도 `locked (lock drm · compat not-yet)`.

**3. `run`** — 한 번의 `build-slot run --long` 임대 안에서 차례로.

| 묶음 | 파일(자리) | 유형 | filecheck | 키 | 결과 | 캡처 | 숫자 |
|---|---|---|---|---|---|---|---|
| acc-working | `0266ca417880`(working) | freeze | exact · `ok` · 핀 `report-older` | recipes-progress 88키 · 91초 | PASS(deadline) · 3,501 paints | 109장 | 같은 캡처가 이어진 구간 0초 · 5초 캡처 18장 |
| acc-broken | `739c7657c1f2`(broken) | wont-start | exact · `ok` | docs/keys 13키 · 93초 | PASS(deadline) · 2,019 paints | 36장 | 그림 나옴 · 5초 캡처에 처음 잡힘 |
| acc-sibling | 신고 sha256 은 없는 값 · contentKey 가 `090877d7a3e0`(working) | sound | sibling(contentKey) · `sibling-ok` | recipes-progress 44키 · 60초 | PASS(deadline) · 2,271 paints | 59장 | 재생 2 · 이벤트 실린 재생 2 · MIDI 이벤트 3,943 |
| acc-unknown | — | screen | `unknown-file` | — | 실행하지 않음 · **rc 3** | — | — |

  세 실행 모두 `repro/` 에 `shots/` · `last.png` · `validate.json` · `repro.json` 이 생겼다(넷 다 있는지는 selftest 가 본다). rc: 돌았다 0 · 판정 때문에 돌지 않았다 3 · 잴 수 없었다 2. 화면 사진이 없는 묶음의 `shot_diff` 는 `null` 이다.

**4. 게임 바이트 0 · 색인은 git 밖** — §2. `git status --short` 에 `game_lab/` 은 나오지 않는다(`.gitignore:24` `/game_lab/`). `npm run audit` 통과.

**5. census · regression-census 전후** — §4.

### 4. census 리팩터의 회귀 확인(표본 20판)

표본: 잠금 · 벽 행이 걸리게 골랐다 — DRM 2 · 손으로 적은 통신망 벽 2 · 구매 확인 클래스가 있으나 도는 SKT 3 · 그 밖 KTF 5 · LGT 4 · SKT 4. 같은 표본을 ⒜ main(`b8f76a12c` 의 스크립트 + 그 트리에서 지은 바이너리)과 ⒝ 이 브랜치(스크립트 + 바이너리)로 `census-drive.sh … --only probe --jobs 2` 한 번씩 재고, 각 측정을 두 스크립트의 `report` 로 따로 판정했다.

| 측정 | 판정 스크립트 main ↔ 브랜치 | 결과 |
|---|---|---|
| ⒜ main 이 잰 20판 | `compat.json` · `census.tsv` · `clusters.md` | 셋 다 바이트 동일(`generatedAt` 제외) |
| ⒝ 브랜치가 잰 20판 | 같은 셋 | 셋 다 바이트 동일 |
| ⒜ 대 ⒝(측정이 다르다) | 행마다 `status` · 축 · 알려진 문제 문장 | 20/20 같음 · `regression-diff.mjs changed` 0행 |

두 측정 모두 `limited` 18 · `not-yet` 2 — 장시간 실행을 돌리지 않은 probe 전용 표본이라 longplay 가 비어 `limited` 로 읽힌다(공개 표와 견줄 값이 아니다). 잠금 문장이 붙은 행은 양쪽 다 `60bd6cbc5936` · `dab2d537f3ef`, 통신망 벽 문장은 `640428a9cf9e` · `689c491586b9`, 구매 확인 클래스를 가진 세 판은 양쪽 다 잠금이 아니다. load1 은 ⒜ 55 → 32, ⒝ 30 → 97 이었다(다른 레인의 부하).

`regression-census.sh` 는 origin/main 을 제 worktree 에서 재고 «그 트리의» census 도구로 판정한다(머리말 2항) — 이 PR 이 착지하기 전에는 이 변경을 타지 않는다. 그 스크립트가 쓰는 것은 `census-drive.sh` → `playability-census.mjs run · report` 와 `regression-diff.mjs` 뿐이라 위 표가 그 회귀 확인이고, 전체 회차(전 판 · 6시간 상한 · 원장 한 줄)는 돌리지 않았다. `bash scripts/regression-census.sh selftest` 26/26 · `node scripts/playability-census.mjs selftest` 70/70(변경 전후 같은 수).

### 5. 색인이 본 코퍼스

`working` 294 · `broken` 170 · `_nongame` 1 = 465 파일 · sha256 430가지 · contentKey 가 나온 것 464(서로 다른 키 408 · 둘 이상의 sha256 이 나눠 가진 키 21 — `docs/report/0567` 의 수와 같다) · 플랫폼 KTF 289 · LGT 91 · SKT 84 · 없음 1. 처음 만들기 3.8초, 바뀐 파일이 없을 때 0.07초(다시 읽은 파일 0). `compat.json` 429행의 파일은 전부 디스크에 있다.

MIDlet 이름이 나온 것은 35(셋 다 있는 것 33)뿐이다 — 통신사 꾸러미(zip)의 jar 대부분은 매니페스트에 `MIDlet-Name` 이 없다. 코퍼스는 전부 zip 이고 맨 jar 는 0 이다.

### 6. 계약(§4)에 덧붙인 것 · 다르게 한 것

- `filecheck.json` 에 `match_by`(`sha256` · `contentKey` · `ident`) · `corpus_sha256` 을 더했다. 발권 쪽이 «sha12 만» 적으려면 경로가 아닌 해시가 있어야 한다.
- `repro.json` 에 `run`(실행 요약) · `measured` · `shot_diff` 와 `recipe.boot_secs` · `recipe.restart_at` · `recipe.source` 를 더했다. `fix` · `note` 도 `null` 로 둔다.
- **이름 · 제작사 · 버전은 셋 다 있을 때만 일치로 친다.** 이름 하나는 시리즈 전체가 나눠 쓴다.
- **셸이 보내는 이름은 «올린 파일 자체의» 매니페스트에서 나온다**(otterpebble `apps/featurephone/lib/game-ident.ts` — 읽기만 했다). 통신사 zip 에는 그 자리에 매니페스트가 없어 셋 다 `null` 로 온다. 색인은 그 경우 꾸러미 안 jar 의 매니페스트를 읽으므로, 이름 일치는 «같은 게임을 맨 jar 로 올린 신고» 에서만 걸린다. zip 신고의 형제 판정은 contentKey 가 한다(셸이 `identify()` 값을 보내야 한다 — B1 의 몫).
- **`save` 유형은 `--relaunch` 가 아니라 `--restart-at`(길이의 2/3)을 함께 쓴다.** `--relaunch` 는 게임이 스스로 꺼질 때만 다시 켠다. `--keys` 를 준 실행에서는 재부팅하지 않는다(키가 걷는 길을 끊는다) — 필요하면 `--restart-at S`.
- `nongame` 의 뜻을 «일치한 파일을 어느 로더도 받지 않거나 `_nongame/` 에 있다» 로 정했다. 신고만으로는(파일 없이) 게임이 아님을 알 수 없다 — 진단이 없는 옛 제보는 contentKey 가 `null` 이어도 게임일 수 있다.
- `pin_delta` 는 `git fetch origin main` 을 한 번 시도한다(20초 · 실패하면 마지막으로 받은 origin/main). `--no-fetch` 로 끈다.
- `check-engine-contract.mjs` 의 세이브 머리 고정은 `saves.rs` 에서 읽고, `lib.rs` 가 `saves::encode(` · `saves::parse(` 를 거치는지도 본다(옮기자 종전 검사가 RED 였다 — 146 pass · 0 violation). 계약 파일은 손대지 않았다: 내보내는 표면 · `saveMagic` 은 그대로다.

### 7. 한계

- **맨 jar 의 세이브는 파일 이름에 묶인다** — KTF · LGT · SKT 의 맨 jar 는 앱 id 를 파일 이름에서 얻는다(`build_emulator`). 신고자의 블롭은 «그 사람 파일 이름» 의 id 로 적혀 있어, 다른 이름으로 돌리면 들어가기만 하고 읽히지 않는다. `imported_reads` 0 이 그 표시다. 코퍼스에 맨 jar 가 없어 재 보지 못했다.
- `imported_reads` 는 레코드 저장소만 센다. 세이브를 파일로만 쓰는 판은 0 이어도 읽었을 수 있다(`2d66945008c1` 의 블롭은 레코드 1 · 파일 33).
- 두 옵션 중 하나가 있으면 세이브 파일은 브라우저 호스트의 파일시스템(`WebFilesystem`)으로 한 저장소에 남고, 없으면 종전대로 부팅마다 빈 `MemoryFilesystem` 이다. `run` 은 언제나 `--export-saves` 를 주므로 앞의 것으로 돈다.
- `wont-start` 의 «처음 잡힌 초» 는 `--shot-every` 눈금(기본 5초)이다. `freeze` 의 구간도 같다.
- 신고 화면 사진이 8비트 RGBA 가 아닌 PNG 면 `shot_diff.error` 로 남는다(두 그림을 직접 본다). 브라우저가 화면을 키워 찍어도 16×16 격자라 견줄 수 있다.
- filecheck 한 번이 에뮬레이터 실행 두 번(약 60초)이다 — 하루 한두 건 규모에 맞춘 값이고, 결과를 묶음 밖에 따로 쌓아 두지 않는다.
- selftest 들은 CI 에 걸지 않았다(`wie_identify` 빌드가 필요하고, census selftest 도 로컬 도구다).

### 8. 게이트

`cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · wasm 두 줄 · `RUST_MIN_STACK=4194304 cargo test --all` · `cargo +beta clippy --all -- -D warnings` 통과. `npm run build:wasm` 뒤 `node scripts/check-engine-contract.mjs` 146 pass · `node scripts/contract-roundtrip.mjs` 통과(이 브랜치의 wasm 으로 실제 브라우저에서 `export_saves` → `import_saves` · 쓰레기 블롭 거절 · 다시 켠 인스턴스가 같은 DB 로 끝까지 — 옮긴 코드의 브라우저 쪽 확인) · `npm run audit` · `check-engine-runner-fixtures` · `check-doc-liveness-parity` · `player-data.mjs` 통과. 이 PR 은 `.rs` 를 고치므로 착지하면 엔진 릴리스가 선다(동작은 같다).

### 9. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 바꾼 파일 9개 대상): 도구의 말대로 「유입 6건(BOUNDED · 7회 / 6쌍)」 + 「판단 필요 1건(SUFFIX-ATTACHED · 1회 / 1쌍)」, PREFIX-EMBEDDED 1회 / 1쌍(제외). 전부 이 브랜치가 «고친 파일에 원래 있던 줄» 이다 — `wie_validate.rs` · `wie_featurephone/src/lib.rs` · `playability-census.mjs` 의 종전 주석이고, 일곱 낱말 각각의 출현 수가 `origin/main` 과 이 브랜치에서 같으며(1 · 1 · 2 · 1 · 1 · 1 · 1) `git diff origin/main...HEAD` 의 더한 줄에는 0 이다. SUFFIX-ATTACHED 1건은 census 의 메뉴 문장 속 낱말로 제목이 아니다. 도구의 수는 위 그대로이고, 그 가운데 이 회차가 더한 줄에서 나온 것은 없다 — 새 파일(`saves.rs` · `report-repro.mjs` · 이 문서 · worklog)은 판을 sha12 로만 적는다.

<!-- corpus-name-inflow v1 subjects=9 tree=a6ef4c086da26757 B=7/6 P=1/1 S=1/1 -->
