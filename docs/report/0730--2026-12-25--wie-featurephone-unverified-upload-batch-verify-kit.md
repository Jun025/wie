## [2026-12-25] 지원 목록에 없는 게임 파일 한 묶음을 사람 없이 돌려 보고 파일마다 판정을 내는 도구 — `scripts/intake-verify.mjs` (wie-featurephone-unverified-upload-batch-verify-kit)

**무엇을**: `scripts/intake-verify.mjs` 를 더했다. 묶음 디렉터리(`game.bin` + `meta.json`)를 받아 그 파일을 원본 그대로 헤드리스로 돌리고, 묶음 안에 `verify.json` 을 쓴다. 판정은 일곱 가지다 — `playable` · `limited` · `not-yet` · `needs-play` · `locked` · `network-wall` · `not-a-game`. `playable` 과 `limited` 에는 지원 목록 한 행의 초안 `compat-row.json` 을 함께 쓴다. `--batch <상위 디렉터리> [--max N]` 은 아직 판정이 없는 묶음을 이름 순으로 N 개까지 돌린다. 판정에 쓰는 규칙은 새로 쓰지 않았다 — 정적 검토는 `report-repro.mjs` 의 `reviewArchive`, 잠금 · 통신망 벽 · 프로브 · 축 판정 · 진도 정책 실행 · 장주행은 `playability-census.mjs` 의 함수를 그대로 부른다(그 함수들을 부를 수 있게 `export` 하고 출력 자리 · 바이너리를 인자로 받게 했다).

**왜**: 운영자 지시 2026-12-25 — 이용자가 올린 게임 가운데 아직 정상 작동 조치가 안 된 파일을 사람 없이 검수 · 플레이해 정상 이용이 되게 한다. 설계 `~/orchestrator/planning/featurephone-catalog-lead-v1.md` §6 의 I-W. 종전 도구는 신고 1건을 재현하는 것(`report-repro.mjs`)과 코퍼스 전수를 재는 것(census)뿐이라, 신고 없이 들어온 처음 보는 파일 여러 개에 목록 행 수준의 판정을 내는 길이 없었다.

**사용자 영향**: 이 회차만으로 이용자에게 보이는 것은 없다. 엔진 · 브라우저 호스트 · 지원 목록은 그대로다(고친 것은 로컬 전용 스크립트와 문서). 형제 티켓(I-A 서버 대기 줄 · I-O 하루 1회 배선)이 붙으면, 목록 밖 파일을 올린 이용자가 보관함에서 «확인했고 잘 돼요» · «고치는 중» · «지금은 실행이 어려워요»를 보게 된다.

### 1. 무엇을 어떤 순서로 돌리고 어디서 멈추나

| 순서 | 하는 일 | 부르는 것 | 여기서 끝나는 판정 | 엔진이 파일을 돌리는가 |
|---|---|---|---|---|
| 1 | `game.bin` 이 일반 파일인가 · 묶음이 저장소 밖인가 · sha256 이 디렉터리 이름 · `meta.json` 과 같은가 | — | 판정 없음(`UNMEASURED` · rc 2 · `verify.json` 을 쓰지 않는다) | 아니오 |
| 2 | 크기 ≤ 16 MiB · 묶음이 온전한가 · 항목 수 · 풀린 크기 · 묶음 밖을 가리키는 이름 | `reviewArchive`(report-repro) | `not-a-game` + 사유 코드 | 아니오 |
| 3 | 어느 로더가 받는가(`.zip` 꾸러미 먼저, 아니면 맨 `.jar` — `meta.json` 의 `contentKey` 접두가 있으면 그쪽만) | `wie_identify` | `not-a-game` | 판별만 |
| 4 | 암호화 컨테이너인가 | `lockOf` | `locked`(`lock-drm`) | 아니오 |
| 5 | 프로브 둘(27키 30초 · 키 없이 30초) | `probe` | 굶은 프로브는 한 번 더 돌리고 그래도 굶으면 판정 없음 | 예 |
| 6 | 구매 확인이 돌고 스스로 끝나는가 · 서버 접속을 200회 이상 되풀이하는가(또는 census 손 표) | `lockVerdict` · `netWall` · `HAND_WALL` | `locked`(`lock-phone`) · `network-wall` | — |
| 7 | 축 판정 | `judgeRuns` | boot · render 가 ok 가 아니면 `not-yet` · 그린 뒤 프로브가 오류로 끝나면 `limited`(`probe-error`) · 키가 화면을 못 바꾸면 `needs-play`(`input-none`) | — |
| 8 | 진도 정책 키로 600초(+ 재시작 뒤 120초) · `stuck` 이면 같은 실행을 한 번 더 | `progress` · `progressRun` | 둘 다 멈춤이면 `needs-play`(`play-not-reached`) · FAIL 줄로 끝나면 `limited`(`play-error`) | 예 |
| 9 | 반복 키로 600초 | `longplay` | ok 면 `playable` · 오류면 `limited`(`longplay-error`) · 게임이 먼저 끝나면 `needs-play`(`longplay-short`) | 예 |

- 잠금은 풀지 않고 서버 응답은 만들지 않는다. 4 · 6 에서 끝난 파일은 더 돌리지 않는다.
- 엔진에는 `game.bin` 을 가리키는 `<sha 앞 12자>.<zip|jar>` 링크를 준다(스크래치 디렉터리 · 실행이 끝나면 없어진다). 프레임 이름 · 결과 줄 · 오류 문구에 그 이름이 실린다. `game.bin` 은 읽기만 한다.
- 인터프리터(`WIE_AOT=off`)로 돈다 — census 의 `validate` 가 그렇게 고정해 둔 것이고, 제품이 싣는 엔진이다.
- 단계마다 프레임이 묶음의 `verify/` 에 남고, `captures` 가 단계별 한 장을 가리킨다: `boot`(키 없는 실행의 첫 프레임) · `first-screen`(키 없는 30초의 마지막 프레임) · `menu`(키 실행에서 키 없는 실행이 한 번도 안 보인 첫 프레임) · `play`(진도 실행에서 마지막으로 새 화면이 나온 프레임) · `last`(마지막 실행의 마지막 프레임).

**«플레이 화면에 닿았다»의 술어**: 헤드리스로 «메뉴»와 «플레이»를 가르는 술어는 없다(`docs/contracts/featurephone-public-data.md` §1 이 등급을 3개로 둔 이유와 같다). 그래서 census 의 진도 축을 그대로 썼다 — 범용 키(진도 정책 v2)로 600초를 조작하는 동안 마지막 1/3(200초) 안에 처음 보는 화면(16×16 휘도 지문)이 나오면 닿은 것이고, 안 나오면(짝 실행도 같으면) 못 닿은 것이다. 창을 600초로 둔 근거: census 가 실제로 쓴 값이고(wave 6 의 진도 실행 70건이 전부 600초), 그 70건을 더 짧은 창으로 다시 읽으면 300초 창은 26건(37%), 450초 창은 20건(29%)이 600초 판정과 갈린다.

**`needs-play` 를 두는 자리**: 엔진 오류 없이 «범용 키가 못 간» 경우는 전부 `needs-play` 다 — 진도 멈춤 · 키가 화면을 못 바꿈 · 장주행에서 게임이 스스로 끝남. census 는 뒤 둘을 `limited` 로 내지만 그 문장(«키를 눌러도 화면이 바뀌지 않을 수 있어요» 등)은 조작해 본 사람이 없는 판에 대한 공개 문장이 되므로, 레인이 직접 조작해 본 뒤에 정한다. `limited` 는 그린 뒤에 엔진 오류(FAIL 줄 · 게스트 스레드 사망)가 실제로 난 판뿐이고, 그 판에는 `failure`(단계 · 오류 문구 · 마지막 프레임)가 함께 실린다.

**레인이 조작해 본 뒤**: `node scripts/intake-verify.mjs <묶음> --keys <레시피>` — 레시피를 진도 정책과 장주행 앞에 붙여(census `--titles` 와 같은 방식) 8 · 9 를 다시 돌리고 같은 `verify.json` 을 다시 쓴다. 이때 `play.by` 는 `recipe` 이고 행 초안에 `progress` 는 싣지 않는다(계약 §1: 레시피로 잰 진도는 싣지 않는다).

### 2. `verify.json` 의 칸 — I-O 가 읽는 표

| 칸 | 값 | 설계 §6.3 |
|---|---|---|
| `v` | `1` | 추가 |
| `sha256` | 파일의 sha256(64자) — 크기 초과로 읽지 않은 파일은 디렉터리 이름의 값 | 추가 |
| `verdict` | `playable` · `limited` · `not-yet` · `needs-play` · `locked` · `network-wall` · `not-a-game` | 그대로 |
| `reasons` | 코드 배열(§3) · `playable` 은 빈 배열 | 그대로 |
| `axes` | 지원 목록과 같은 이름과 값: `boot` · `render` · `input` · `longplay` · `sound` · `speed` = `ok`/`no`/`unknown`, 잰 경우 `progress` = `ok`/`stuck`. 아무것도 돌리지 않은 판정(`not-a-game` · `lock-drm`)은 `null` | 그대로 |
| `measured` | 같은 축의 census 값(`n/a` · `silent` · `error` …) | 추가 |
| `wiePin` | 돌린 엔진의 커밋(40자 · 기본은 이 트리의 `HEAD` · `--pin`) | 그대로 |
| `captures` | `{boot, first-screen, menu, play, last}` — 묶음 디렉터리 기준 경로 또는 `null` | 그대로(«캡처») |
| `seconds` · `timing` | 이 파일에 쓴 에뮬레이터 벽시계 초 합계 · 단계별(`probes` · `play` · `play2` · `long`) | 그대로(«실행 시간») · `timing` 은 추가 |
| `stages` | `[{stage, ok, capture}]` — `boot` · `first-screen` · `menu` · `play` | 추가 |
| `failure` | `{stage, run, result, stop, error, wall, capture}` 또는 `null`. `not-yet` 에는 늘 있고, 엔진 오류가 원인인 `limited` 에도 있다. `error` 는 엔진의 문구 그대로, `wall` 은 숫자 · 주소 · 앱 클래스 이름을 지운 묶음 키(census `wallOf`) | 추가(Contract 4) |
| `play` | `{reached, by, window_secs, last_new_secs, stall_secs, distinct_screens, recipe}` 또는 `null`(진도 실행 전에 끝난 판정) | 추가 |
| `identity` | `{container, platform, model, contentKey, title}` — `title` 은 파일의 설명 파일이 적은 이름 | 추가 |
| `file_review` | `{bytes, archive, expanded_bytes, entries}` | 추가 |
| `lock` · `netwall` · `net_connects` | `none`/`drm`/`phone` · 참/거짓 · 프로브 A 의 접속 수 | 추가 |
| `runs` | 실행별(`A` · `B` · `P` · `P2` · `L`) 결과 · 끝난 이유 · paints · 키 수 · 재생 수 · load1 | 추가 |
| `row_check` | 행 초안을 지원 목록 검사기(`validateCompat`)에 넣은 결과 — 빈 배열이면 통과 | 추가 |
| `notes` · `generatedAt` | 참고 코드(`meta-contentkey-differs`) · 쓴 시각 | 추가 |

- ★**계약에 없는 동작 하나**: 잴 수 없었던 묶음에는 `verify.json` 을 쓰지 않는다(rc 2 · 이유는 `verify/unmeasured.json` 의 `reason` — `sha-mismatch` · `no-game-file` · `starved-probe` · `bundle-inside-repo`). 호스트가 굶긴 프로브를 `not-yet` 로 내면 건강한 판이 «고치는 중»으로 가기 때문이다. I-O 는 `verify.json` 이 없는 묶음을 «아직 판정 전»으로 두고 다음 날 다시 돌리면 된다. (고침 회차에서 사유가 늘었고 진도 · 장주행의 굶은 실행도 여기로 온다 — 지금 값은 `docs/report/0732` §2.)
- 설계 §6.3 의 이름과 어긋난 칸은 없다(«계약 이탈» 0). 위 «추가» 칸은 전부 설계가 이름을 정하지 않은 것이다.
- `meta.json` 에서 읽는 것은 `sha256` 과 `contentKey` 둘뿐이고 둘 다 없어도 돈다(I-A 가 열 이름을 다르게 정해도 영향이 없다).
- rc: 0 = 전부 판정 · 2 = 잴 수 없었던 묶음이 있다 · 3 = 호출 상한(60)에 닿았고 남은 묶음이 있다(다시 부르면 이어서 한다).

### 3. `reasons` 코드

| 판정 | 코드 |
|---|---|
| `not-a-game` | `too-large` · `not-an-archive` · `broken-archive` · `too-many-entries` · `expands-too-large` · `path-escape` · `not-a-game`(어느 로더도 받지 않는다 · class 없는 맨 jar) |
| `locked` | `lock-drm` · `lock-phone` |
| `network-wall` | `net-wall`(프로브 A 접속 ≥ 200) · `net-wall-listed`(census 손 표 `HAND_WALL` 에 있는 sha) |
| `not-yet` | `boot-fail` · `render-none` · `render-uniform` |
| `limited` | `probe-error` · `play-error` · `longplay-error` |
| `needs-play` | `input-none` · `play-not-reached` · `longplay-short` |

### 4. 행 초안 `compat-row.json`

- census 한 행을 만들어 `player-data.mjs` 의 `fromCensus`(축 어휘 변환 + `retitle`)에 넣은 결과 그대로다. 키와 순서: `sha256` · `contentKey` · `platform` · `model` · `title` · `status` · `axes` · `knownIssues_ko` · `changes` · `fileTitle` · `game` · `variant`.
- `title` 은 파일의 설명 파일(jar 매니페스트 · KTF `__adf__` · LGT `app_info` · SKT `*.msd`)이 적은 이름에서 파일 표식을 뺀 것이고, 적힌 그대로는 `fileTitle` 에 둔다. 읽는 법은 셸(`otterpebble apps/featurephone/lib/game-ident.ts`)과 같다.
- `knownIssues_ko` 는 census 의 축 문장뿐이다. sha 별 손 문장(`HAND_NOTE`) · 요령(`HAND_TIP`)은 넣지 않는다. `changes` 는 빈 배열이다.
- 판정과 census 의 등급 규칙(`status`)이 어긋나면 초안을 쓰지 않고 실패한다.
- 설명 파일에 이름이 없으면 `title` 이 빈 문자열이고 `row_check` 가 그것을 적는다(목록에 넣기 전에 사람이 볼 자리).

### 5. 수용 실행 — 묶음 10개를 `--batch --max 10` 한 번으로

로컬 코퍼스의 파일 9개와 커밋된 픽스처 1개를 `make-bundle` 로 같은 모양의 묶음으로 만들어(스크래치 · 저장소와 코퍼스 밖) 한 번 돌렸다. 엔진 핀 `82d5ec54b` · 인터프리터 · 2026-12-25 05:29~06:16 · 그 사이 호스트 load1 105~315(다른 레인의 빌드와 겹쳤다).

| sha 앞 12자 | 판 | 이미 아는 사실 | 도구 판정 | `reasons` | 초 | 행 초안 |
|---|---|---|---|---|---|---|
| `6e5a1f88f0c0` | KTF | 목록 `playable` · 진도 `ok` | `playable` | — | 1383.2 | 있음 · 검사기 통과 |
| `a7d1f26af3e1` | KTF | 목록 `playable` · 진도 `ok` | `playable` | — | 1383.6 | 있음 · 통과 |
| `8f7758fa43b6` | LGT | 목록 `playable` · 진도 `ok` | `playable` | — | 1382.0 | 있음 · 통과 |
| `ccdd9295c5c4` | SKT | 목록 `playable` · 진도 `ok` | `playable` | — | 1388.8 | 있음 · 통과 |
| `1e43e2e0055f` | KTF | 목록 `playable` · 진도 `stuck`(핀 `4ac38566`) | `playable` | — | 1382.5 | 있음 · 통과 |
| `c1718bcdf8a9` | LGT | 목록 `playable` · 진도 `stuck`(핀 `4ac38566`) | `playable` | — | 1386.4 | 있음 · 통과 |
| `2d5cada03004` | LGT | 목록 `limited` — 서버 벽(census 손 표) | `network-wall` | `net-wall-listed` | 60.2 | 없음 |
| `dab2d537f3ef` | KTF | 목록 `not-yet` · `locked: drm` | `locked` | `lock-drm` | 0 | 없음 |
| `28ddcb539762` | — | 코퍼스 `_nongame/` 의 유일한 파일 | `not-a-game` | `not-a-game` | 0 | 없음 |
| `3ccfac7bd3c4` | KTF | 픽스처 `helloworld_ktf.zip` — 아무것도 그리지 않고 끝난다 | `not-yet` | `render-none` | 0.1 | 없음 |

- 열 가지 모두 이미 아는 사실과 같다. 판정이 목록의 `status` 와 이름이 다른 두 줄은 Contract 5 대로다 — 목록의 `limited` 5행은 전부 서버 벽이고 `not-yet` 2행은 전부 암호화 컨테이너라서, 이 도구에서는 `network-wall` · `locked` 로 나온다.
- ★**코퍼스에 없는 두 경우**: 지금 엔진에서 «그리지 못하고 실패하는 판»과 «그린 뒤 엔진 오류로 끝나는 판»은 로컬 코퍼스에 없다(목록 429행 = `playable` 422 · 서버 벽 5 · 암호화 2 · 2026-12-20 주간 퇴행 감시 0행). 그래서 `not-yet` 는 커밋된 픽스처로 보였고, `limited` 는 개발 실행에서 다른 픽스처가 실제 엔진 오류로 그 판정을 받은 것(§8 ①)과 selftest 로 보였다.
- 진도 `stuck` 으로 목록에 올라 있는 두 판은 이번에는 범용 키만으로 마지막 1/3 안에 새 화면이 나왔다(마지막 새 화면 600초 · 530초 · 서로 다른 화면 11 · 22개). `needs-play` 재현 후보로 골랐던 것이라 재현은 다른 판으로 했다(§6).
- 여섯 `playable` 의 `speed` 는 셋이 `ok`, 셋이 `unknown` 이다 — 헤드리스 속도는 부하 속에서 하한이라 0.9 아래면 판정하지 않는다(census 규칙 그대로).

**실행 시간**(파일 1개 · 에뮬레이터 벽시계 합):

| 경우 | 초 | 구성 |
|---|---|---|
| 플레이까지 가는 판(`playable` · `longplay-error` 의 `limited`) | 1382~1389 | 프로브 60 + 진도 721~728 + 장주행 600 |
| 진도 멈춤(`needs-play`) | 1502.6 | 프로브 60 + 진도 721 × 2 |
| 진도가 한 번 멈췄다가 짝 실행에서 넘어간 판 | 2102.2 | 프로브 60 + 진도 721 × 2 + 장주행 600 — 파일 하나의 최대 |
| 서버 벽 · 구매 확인 잠금 · `not-yet` | ≤ 61 | 프로브만 |
| 암호화 잠금 · `not-a-game` | 0 | 실행 없음 |

- 10개 전체: 중앙 1382.25초 · 최대 1388.8초 · 에뮬레이터 합 8,367초. 두 실행의 13개를 합치면 중앙 1382.5초 · 최대 2102.2초다.
- `--max 10` 한 묶음의 총 시간: **2,834초(47분 14초)** · 호출 2번(임대 2건 · 1,4xx초씩) · 동시 실행 3.
- 열 개가 전부 플레이까지 가는 판이면 13,830초 ÷ 3 ≈ 77분, 전부 `needs-play` 면 ≈ 84분, 전부 최대 경로면 ≈ 117분이다. 디스크는 플레이까지 간 묶음 하나에 프레임 9~18 MB 가 남는다.
- 판정이 끝난 10개의 `verify.json` 을 지우고 같은 명령을 다시 부르면 실행 없이 13초에 같은 판정이 다시 나온다(단계 기록을 다시 읽는다) — 예산으로 끊긴 호출이 이어지는 것과 같은 길이다.

### 6. `needs-play` 재현 — 범용 키로 못 닿는 판

§5 에서 후보 둘이 넘어갔으므로, 목록에 진도 `stuck` 으로 올라 있는 다른 세 판을 묶음으로 만들어 한 번 더 돌렸다(`--batch` · 06:19~06:54 · 2,105초 · 호출 2번).

| sha 앞 12자 | 판 | 도구 판정 | 진도 실행 | 초 |
|---|---|---|---|---|
| `f5e21001612d` | LGT | **`needs-play`**(`play-not-reached`) | 두 번 다 멈춤 — 새 화면은 10초의 첫 화면 하나뿐 · 멈춘 시간 590초 · 멈춤 탈출 키 10번씩 | 1502.6 |
| `568c339a8c07` | KTF | `playable` | 첫 실행은 멈춤, 짝 실행은 넘어감 → 장주행 통과 | 2102.2 |
| `69e516bb2ffa` | KTF | `playable` | 첫 실행에서 넘어감(마지막 새 화면 420초) | 1383.5 |

- `f5e21001612d` 의 `verify.json`: `verdict` `needs-play` · `reasons` `["play-not-reached"]` · `stages` 는 `boot` · `first-screen` · `menu` 가 참이고 `play` 가 거짓 · `play` 는 `{reached: false, by: "generic-keys", window_secs: 600, last_new_secs: 10, stall_secs: 590, distinct_screens: 1}` · `failure` 는 `null`(엔진 오류가 아니다) · `captures.last` 가 멈춘 화면(`verify/P2/…__t710.0.png`) · `compat-row.json` 없음. census 손 주석에 따르면 이 판은 처음 한 번 인증 서버를 찾는 판이다 — 접속을 되풀이하지 않아 횟수 규칙에는 안 걸리고(프로브 A 접속 0), 그래서 `network-wall` 이 아니라 `needs-play` 로 나온다(§9 둘째 줄의 실례).
- `568c339a8c07` 은 짝 재측이 일하는 실례다 — 한 번의 멈춤으로 `needs-play` 를 냈다면 레인 티켓 하나가 헛돌았다.
- 커밋된 픽스처 `test_data/keydraw_ktf.zip`(키마다 같은 그림만 그린다)도 개발 실행에서 `needs-play`(`play-not-reached`)였다 — 게임 파일 없이 같은 판정을 다시 보려면 이것으로 된다.


### 7. 검사

- `node scripts/intake-verify.mjs selftest` — 51가지(게임 파일 0 · `wie_validate` 자리에 «그 실행이 무엇을 말했을지»를 적은 셸 스크립트 · 묶음은 커밋된 픽스처에 항목 하나를 더해 만든다). 판정 일곱 가지와 그 `reasons`, 판정 없음 네 가지(sha256 불일치 · 링크 · 굶은 프로브 · 저장소 안의 묶음), 단계마다 무엇을 돌리고 무엇을 안 돌리는가(호출 기록), 엔진에 준 이름과 파일의 sha256, 예산이 끊긴 자리에서 이어 하기, 다른 핀의 실행을 다시 쓰지 않기, 레시피, 명령줄의 rc 0 · 2 · 3, 출력에 제목과 12자를 넘는 sha 가 없음.
- **행 초안의 키 집합**(Acceptance 2): selftest 가 `docs/player-data/compat.json` 과 otterpebble 트리의 `apps/featurephone/lib/compat.json`(기본 `~/work/otterpebble/otterpebble` · `--shell-compat` · `WIE_SHELL_COMPAT`)을 그 자리에서 읽어, 모든 행에 있는 키 12개와 초안 일곱 개의 키가 같은지 · 순서가 같은지 · 축 이름이 그 목록의 것인지 본다. 키를 하나 더하거나 빼면 잡히는 것도 같은 자리에서 본다. 셸 파일이 그 Mac 에 없으면 `SKIPPED 1` 을 찍고 wie 쪽 파일로만 본다.
- 개악 여섯 가지에 red: 짝 재측을 빼면 2 · 저장소 안 묶음 가드를 빼면 1 · 엔진에 `game.bin` 을 그대로 주면 실행 자체가 실패 · 다른 핀의 실행을 다시 쓰면 1 · 키마다의 프레임을 남기면 1 · 서버 벽 분기를 빼면 1.
- **기존 도구 회귀 0**(Acceptance 5): `report-repro.mjs selftest` 52/52 · `playability-census.mjs selftest` 70/70 · `player-data.mjs --selftest` 81 규칙 — `origin/main` 과 같은 수다. census 의 `judge` 를 둘로 나눈 것은 기록된 census 로 따로 대조했다: `game_lab/reports-2026-09-30-playability-census-bd2337ff`(429 타이틀 · 장주행 371)의 JSON 을 스크래치에 두 벌 복사해 `origin/main` 과 이 브랜치의 `report` 를 각각 돌렸고, `census.tsv` · `clusters.md` 는 바이트 동일, `compat.json` 은 `generatedAt` 말고 동일하다.
- 커밋 전 게이트: `cargo fmt --all -- --check` rc 0 · `cargo clippy --all -- -D warnings` · wasm 두 줄 `Finished` · `RUST_MIN_STACK=4194304 cargo test --all` 은 `test result: ok` 60줄 · 실패 0. `cargo +beta clippy --all -- -D warnings` 는 red 다(§8 ③ — 이 회차가 만지지 않은 코드).

### 8. 발견

① **커밋된 LGT 픽스처가 키를 700번쯤 받으면 `SVC stub space exhausted` 로 끝난다.** 개발 실행에서 `test_data/keydraw_lgt.zip` 묶음이 `limited`(`play-error`)를 받았다. 진도 실행의 결과 줄: `svc_stub_slots` 4096/4096 · `stub_hits` 는 `Font::<init>` 841 · `Font::getDefaultFont` 841 · 122초에 끝. 그리기 한 번에 스텁 칸을 다섯 개쯤 쓰고 돌려주지 않는 모양이다. 27키만 넣는 프로브는 55번 그리고 통과한다(러너 줄이 green 인 이유). 정책 키와 무관하게 다시 난다: `wie_validate --inject --keys "<OK:0.1 을 1,500번>" --keep-timeout --timeout 200 --max-ticks 100000000000 test_data/keydraw_lgt.zip` 은 `WIE_AOT=off` 에서 20.8초(`Font` 스텁 691번), 기본값(네이티브 AOT)에서 20.4초(731번)에 같은 줄로 끝난다 — 두 엔진 모두이고, 시간이 아니라 호출 수에 묶여 있다. 목록의 LGT 78행은 600초 장주행을 통과하므로 지금 목록에 영향이 있다는 증거는 없다. 원인은 보지 않았다(이 회차는 엔진을 고치지 않는다) — worklog 제안 1.

② **설명 파일의 이름은 목록 429행 전부에서 읽히지만, 목록의 이름과 같은 것은 336행이다**(`gameKey` 정규화 뒤 비교 · KTF 213/269 · LGT 60/78 · SKT 63/82). 목록의 이름은 파일 이름에서 온 것이라 93행은 표기가 다르다. 행 초안의 `title` 은 설명 파일의 이름이므로, 같은 게임의 다른 판이 들어오면 목록의 기존 `game` 과 다른 표기로 올 수 있다 — 행을 넣는 쪽(otterpebble 티켓)이 `contentKey` 와 이름 양쪽으로 기존 행을 찾아봐야 한다.

③ **beta clippy 가 red 다 — 이 회차와 무관하다.** 2026-12-25 에 beta 를 다시 받으니(`cargo 1.102.0-beta.2` · `clippy 0.1.102`) `cargo +beta clippy --all -- -D warnings` 가 `patches/arm32_cpu` 에서 11건(`a method with this name may be added to the standard library in the future` · `set_bit`)으로 rc 101 이다. stable 은 green 이고, 이 회차의 diff 는 스크립트와 문서뿐이다. PR 의 beta 다리는 빈 통과라 PR 검사에는 보이지 않는다. 마지막 주간 실행(2026-12-19)은 green 이었다 — worklog 제안 2.

④ **목록의 진도 `stuck` 가운데 지금 엔진에서는 범용 키로 넘어가는 판이 있다**(§5 의 두 판 · 한 번씩 잰 값). 목록의 값은 핀 `4ac38566` 의 것이다. 목록을 고치지는 않았다(진도 `ok` 를 싣는 조건은 계약 §1 에 따로 있다).

### 9. 한계

- «플레이 화면에 닿았다»는 화면 새로움이다. 커서가 도는 판 · 창이 번갈아 뜨는 판은 닿은 것으로 읽힐 수 있다(census 진도 축의 알려진 한계 · 계약 §1 의 «눈 확인» 조항이 있는 이유). `playable` 은 «키가 화면을 바꾸고, 범용 키 600초 동안 새 화면이 끊기지 않았고, 반복 키 600초에 안 멈췄다»까지다.
- 횟수로 안 잡히는 서버 벽(한 번 묻고 같은 질문으로 도는 판)은 처음 보는 파일에서는 `needs-play` 로 나온다. census 손 표는 아는 sha 뿐이다.
- 호스트가 바쁘면 `speed` 는 `unknown` 이 되고, 진도 실행이 느려져 `needs-play` 가 늘 수 있다(짝 재측이 한 번은 걸러 준다).
- `wiePin` 은 트리의 `HEAD` 다. 바이너리가 그 소스로 빌드된 것인지는 이 도구가 보지 않는다 — 부르는 쪽이 빌드한 뒤 부른다.
- 소리 축은 프로브와 장주행의 재생만 센다(census `judge` 그대로 · 진도 실행의 재생은 세지 않는다).

### 10. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 고친 7파일의 본문 전체): BOUNDED 58회 / 39쌍 · SUFFIX-ATTACHED 5회 / 2쌍. BOUNDED 58회 가운데 48회는 고친 파일에 원래 있던 글이다 — `scripts/player-data.mjs` 27회(같은 이름 판정 표) · `AGENTS.md` 20회 · `scripts/report-repro.mjs` 5회 · `scripts/playability-census.mjs` 1회. 이 회차는 그 파일들에서 `export` 와 인자 몇 줄만 고쳤고 도구는 파일 전체를 읽는다. 이 회차가 새로 쓴 것은 10회다 — 이 기록 7회(이 절이 적은 이름 3회 포함) · worklog 2회 · `scripts/intake-verify.mjs` 1회이고, 전부 `test_data/` 에 커밋된 시험 픽스처의 이름(`helloworld_ktf` · `keydraw_ktf` · `keydraw_lgt`)이다. SUFFIX-ATTACHED 5회는 전부 원래 있던 줄이다(`player-data.mjs` 의 같은 이름 판정 표 4회 · `playability-census.mjs` 의 요령 문장 1회) — 이 회차가 쓴 줄은 0이다. 이 회차가 쓴 글에 게임 제목은 없고, 판은 sha256 앞 12자로만 적었다.

고침 회차(`docs/report/0732`) 뒤의 수는 그 기록 §6 에 있다 — 위 수는 이 회차를 마친 때의 트리를 잰 것이고, 표식도 그리로 옮겼다.
