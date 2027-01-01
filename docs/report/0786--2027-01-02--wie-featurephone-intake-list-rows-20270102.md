## [2027-01-02] 이용자 보관함에서 온 목록 밖 LGT 두 판(43e55d70134f · ade822a18bd1)을 지원 목록에 올린다 — 한 판은 이미 있던 LGT 한 판과 설명 파일이 바이트까지 같은 다른 본체라 한 게임 줄에 묶었다 (wie-featurephone-intake-list-rows-20270102)

**무엇을**: `docs/player-data/compat.json` 에 두 행을 `add-rows --regroup` 으로 넣었다 — LGT `43e55d70134f` · LGT `ade822a18bd1`, 둘 다 `playable`. 목록은 435행에서 437행이 됐다. `ade822a18bd1` 은 목록의 LGT 한 행(`ddd885583b15`)과 같은 게임의 다른 파일이라, `scripts/player-data.mjs` 의 손 표에 두 줄(`SAME_NAME_HAND` 한 줄 · `SAME_GAME` 한 항목)을 더해 한 게임 줄에 묶었다(`same-game`). 넣기 전에 두 판의 판정 캡처를 눈으로 열어 봤다(§2).

**왜**: `bin/fp-report-autopilot --intake-issue` 가 2027-01-02 에 두 파일을 `scripts/intake-verify.mjs` 로 돌려 둘 다 `playable`(`row_check` 0건)을 받았고, 그 결과로 이 티켓이 자동 발권됐다. 목록에 행이 없으면 그 파일을 가진 이용자에게는 «미확인»으로 보인다.

**사용자 영향**: 다음 엔진 릴리스(또는 데이터 배달)부터 이 두 파일을 가진 이용자의 보관함과 지원 목록에 «할 수 있어요»가 뜬다. `43e55d70134f` 는 KTF 에만 있던 게임 줄에 통신사가 다른 파일로 묶인다. `ddd885583b15` 의 게임 줄에는 LGT 파일이 둘이 되고, 두 파일을 가를 라벨이 없어 셸은 해시 라벨로 보인다. 그 줄의 대표 행(묶음의 첫 행)은 새 파일이 된다 — 등급과 축이 같아 sha256 순으로 정해진 것이다. 종전 행의 등급과 축은 그대로다. 엔진 · wasm · 게임 파일은 건드리지 않았다(Rust 변경 0).

### 1. 읽은 것 — 묶음 둘의 `verify.json` · `compat-row.json`

두 파일 다 발권에 «옛 안내 건» 표시가 없다. 묶음의 `verify.json` · `compat-row.json` 을 읽었고, §3 의 대조를 위해 `game.bin` 의 설명 파일과 항목 목록을 그 자리에서 메모리로 읽었다(디스크에 푼 것 0).

| | `43e55d70134f` | `ade822a18bd1` |
|---|---|---|
| 통신사 · `model` | LGT · `clet` | LGT · `clet` |
| 담긴 방식 | zip | zip |
| 판정 · `reasons` · `row_check` | `playable` · 0 · 0건 | `playable` · 0 · 0건 |
| 축 일곱 | 전부 `ok` | 전부 `ok` |
| `contentKey` | `zip:920e6bc6ba8e…` | `zip:dd01168417d5…` |
| 플레이(에뮬레이션 시계 600초 창 · 일반 키) | 새 화면 20 · 마지막 새 화면 510초 | 새 화면 22 · 460초 |
| 오래 하기 | 갇힘 없음 · 화면 14 | 갇힘 없음 · 화면 18 |
| 소리 재생(P 실행) | 51회 | 20회 |
| 잠금 · 통신 벽 · 접속 시도(A 실행) | 없음 · 없음 · 2 | 없음 · 없음 · 1 |
| 실행 시간 | 183초 | 507초 |

- 검수 핀은 둘 다 `79fd0b972b44…`(판정 때의 `origin/main` 머리 · 이 브랜치의 밑이다).
- 축과 등급은 판정 도구가 초안에 쓴 값 그대로이고 이 회차가 고쳐 읽은 것은 없다. 다시 돌려 본 것도 없다.

### 2. 화면을 눈으로 봤다 — 판마다

`verify.json` 의 `captures` 가 가리키는 네 장(첫 화면 · 메뉴 · 플레이 · 마지막)을 묶음 자리에서 그대로 열었다(240×320 원본 · 복사 0).

| 캡처 | `43e55d70134f` | `ade822a18bd1` |
|---|---|---|
| 첫 화면 | 읽을 수 있다 — 검은 바탕에 이용 안내 글 네 줄과 «아무키나누르세요» | 읽을 수 있다 — 테두리 있는 창에 이용 안내 글 다섯 줄, 아래 단추 글자 하나 |
| 메뉴 | 읽을 수 있다 — 문자 수신 동의를 묻는 글과 «1.예» · «2.아니오» 단추. 메뉴가 아니라 시작 전 물음이다 | 읽을 수 있다 — 같은 창에 단말 소프트웨어 안내 글 두 줄. 메뉴가 아니라 시작 전 안내다 |
| 플레이 | 읽을 수 있다 — 지역 이동 지도. 칸과 길, 지역 이름 글자, 네 방향 화살표. 조작 장면은 아니다 | 읽을 수 있다 — 야외 지도 위에 뜬 전투 안내 메뉴(항목 여섯 · 첫 항목이 골라져 있다). 뒤의 지형 · 적 그림이 또렷하다 |
| 마지막 | 읽을 수 있다 — 같은 이동 지도의 다른 자리. 가운데 큰 칸의 글자가 읽힌다 | 읽을 수 있다 — 야외 지도의 조작 장면. 주인공 · 일행 여럿 · 천막 · 적 · 아래의 칸과 HP · SP 막대, 오른쪽 위 글자 |

- **`43e55d70134f` 는 네 장에 조작 장면이 없어 다른 프레임을 더 봤다.** 같은 묶음의 `verify/P/` 에서 `43e55d70134f__t330.0.png` · `43e55d70134f__t400.0.png`(목장 조작 장면 — 주인공 · 울타리 · 전광판 · 위의 날짜 칸 · 아래 상태 칸의 글자 다섯과 막대 · 소지금 숫자가 또렷하고, 앞 장에는 젖소 다섯 마리가 있다)와 `43e55d70134f__t250.0.png`(제한 시간이 붙은 실습 장면 — 푸른 바닥의 방과 통로, 문 둘, 주인공, 위의 남은 시간, 아래 상태 칸)를 같은 기준으로 봤다. 셋 다 읽을 수 있다. 같이 본 것: `P/…t100.0.png`(대화 장면 — 인물 셋과 대화 상자의 글 한 줄) · `P/…t310.0.png`(같은 자리의 다른 대화 — 글 두 줄) · `P/…t700.0.png`(시작 메뉴 — 항목 셋) · `A/…27_OK.png`(검은 바탕에 «접속중입니다…» 한 줄).
- 실습 장면은 방과 통로 사이가 검다. `P/…t210.0.png` · `t220.0.png` · `L/…t200.0.png` 세 장을 8픽셀 칸으로 나눠 그려진 칸을 세어 보면 방과 16픽셀 폭 통로가 끊김 없이 이어지고, 보는 자리가 옮겨 간 `L` 쪽에서도 같은 모양이 그대로 밀려 있다 — 화면 일부에만 그려진 것이 아니라 그 장면의 지도 모양으로 읽었다. 앞 장면의 조각은 어느 프레임에도 없다.
- 그 실습 장면의 아래 상태 칸은 목장 장면보다 글자가 적다(한 줄이 없고 숫자가 없다). 실습 장면이 원래 그런지, 덜 그려진 것인지는 이 프레임들로 가르지 못했다 — 글자는 읽히고 칸의 테두리는 온전하다. 견줄 실기 화면이 없어 후속으로 올리지 않았다.
- `ade822a18bd1` 는 «마지막» 칸이 조작 장면이라 다른 프레임을 더 찾지 않았다.
- 이 회차가 연 스물두 장(판정 캡처 여덟 + `43e55d70134f` 의 다른 프레임 열넷) 어디에도 세로줄 · 격자 무늬나 뭉개진 글자는 없다.
- 이것은 캡처를 본 것이다. 다시 돌려 본 것은 없다.
- `43e55d70134f` 의 «접속중입니다…» 는 키 27개 실행의 마지막 화면이다(접속 시도 2회 · 통신 벽 판정 아님). 어느 항목에서 뜨는지는 보지 않았다 — 초안의 `knownIssues_ko` 는 0건 그대로다(행은 도구가 쓴 값으로만 넣는다).

### 3. 같은 게임이 이미 목록에 있는가

`contentKey` 로는 두 초안 다 목록에 0행이다(본체가 같은 파일이 없다). 이름으로 찾았다.

**`ade822a18bd1`(LGT)** — 초안의 `fileTitle` 은 편 이름 뒤에 부제를 붙인 이름이라, 정규화(`gameKey`)해도 목록의 어느 `title` 과 같지 않다. 같은 편의 LGT 행 `ddd885583b15`(`playable`)는 전수 조사가 파일 이름에서 딴 짧은 표기를 쓴다. 두 파일을 견줬다(목록 쪽은 코퍼스에서, 새 파일은 묶음 자리에서 — 둘 다 메모리로 읽기만).

| 근거 | `ddd885583b15`(목록 · 코퍼스) | `ade822a18bd1`(묶음) |
|---|---|---|
| `app_info` | 838 B | 838 B — 바이트까지 같다 |
| PID · AID | PD140249 · 0002D74B | 같다 |
| Name | 편 이름 + 부제 | 같은 글자 |
| Ver | 01.00.01 | 01.00.01 |
| 본체 jar | 2648324 B · `fae1f21dad69…` | 2619602 B · `dd01168417d5…` |
| 본체 jar 의 항목 | 1799개 | 1799개 — 이름이 전부 같고 1798개가 내용까지 같다. 다른 하나도 풀린 크기는 같다(1035036 B) |
| 꾸러미의 나머지 항목(본체 제외) | 6개 | 6개 — 전부 같다 |

- 설명 파일이 통째로 같고 본체 jar 의 한 항목만 다르다 — 계약 §1 `sameTitle` 의 `same-game`(같은 게임의 다른 판)이다. 지금까지의 `same-game` 판정이 쓴 것과 같은 근거(PID 대조 · `docs/report/0555` 표)다.
- 손 표에 더한 것: `SAME_NAME_HAND` 에 `ade822a18bd1` 의 `title` 을 목록의 표기로, `SAME_GAME` 에 그 LGT 묶음 한 항목. 근거 주석 두 줄.
- 라벨(`variant`)은 달지 않았다. 설명 파일이 같아 판 번호도 화면 크기도 두 파일을 가르지 못한다 — 두 행 다 `null` 이다(계약 §1 — 그 행은 셸이 해시 라벨로 보인다).
- `add-rows` 는 처음에 거부했다(rc 1 · 쓴 것 0). `--regroup` 으로 다시 넣었다.
- 종전 행 `ddd885583b15` 에서 움직인 칸은 `sameTitle`(없음 → `same-game`) 하나다. 그 묶음의 첫 행은 새 파일이 된다(등급 · 축 · `changes` 수 동률 뒤 sha256 순).

**`43e55d70134f`(LGT)** — 같은 이름의 행이 KTF 에 하나 있다(`c36cbe78011f` · `playable`). 통신사가 달라 (통신사, 게임) 묶음은 따로이고, 이름이 글자까지 같아 통신사 무관 묶음 키 `game` 은 저절로 같다(계약 §1 «통신사만 다른 이식판은 같은 `game`»). `sameTitle` 은 한 통신사 안의 판정이라 붙지 않는다. LGT 에 같은 이름의 행은 없다(같은 시리즈의 다른 편 행도 LGT 에는 없다). 설명 파일: PID PD128891 · Ver 01.00.02. 종전 행에서 움직인 칸 0. KTF 쪽 파일은 이 Mac 의 코퍼스에 없어 견주지 않았다(견줄 판정이 없다 — 통신사가 다르다).

### 4. 명령과 출력

```
$ node scripts/player-data.mjs add-rows <행 초안 둘>
add-rows refused, nothing written:
  ddd885583b15 LGT "…": this listed row would change in sameTitle — a draft joins its (platform, game) group — compare the files as §1 `sameTitle` says, then pass --regroup
rc=1
$ node scripts/player-data.mjs add-rows --regroup <행 초안 둘>
add-rows: 2 rows added (ade822a18bd1=playable LGT "…" · 43e55d70134f=playable LGT "…") · 1 listed rows regrouped (ddd885583b15) -> docs/player-data/compat.json
rc=0
$ npm run build:wasm                                           # rc 0 — 이 트리에서 새로 지었다(종전 산출물은 2026-12-31 것)
$ node scripts/content-key.mjs write && node scripts/content-key.mjs check && node scripts/player-data.mjs
content-key write: 437 of 437 rows keyed from the corpus (0 not on disk, left as they were) -> docs/player-data/compat.json
content-key check: 437 rows · 437 on disk
  committed contentKey == native: 437/437
  native == wasm identify() (contentKey · platform · model): 437/437
  row platform/model == identify(): 437/437
player-data OK — 437 titles · status {"playable":430,"limited":5,"not-yet":2} · platform {"J2ME":1,"KTF":273,"LGT":81,"SKT":82} · 250 updates · runtimeAdjustments on 60 rows (ledger 65 rows)
contentKey — 416 distinct on 437 rows · 21 shared by 42 rows · 0 shared with differing status
rc=0
```

- `write` 는 `add-rows` 가 쓴 목록을 바꾸지 않았다(초안의 지문과 파일에서 다시 낸 지문이 같다).
- `compat.json` 은 +47 −1 줄이다(새 행 둘 · 종전 행의 한 칸). `generatedAt` · `enginePin` 은 그대로다.
- 이용자 소식 파일을 더한 뒤의 `node scripts/player-data.mjs` 는 `251 updates` · rc 0 이다(나머지 숫자는 위와 같다).

### 5. 하지 않은 것

- 게임 파일: 고치기 · 다시 묶기 · 잠금 해제 · 코퍼스에 넣기 · 묶음 밖(임시 디렉터리 포함)에 풀기 · 다른 사람에게 넘기기 0. 묶음의 `game.bin` 은 그 자리에 그대로다. 캡처도 묶음 밖으로 옮기지 않았다.
- 앱(otterpebble)의 `lib/compat.json` · 상태 기록 도구(`intake-status-set`) · 커밋된 `generatedAt` 무접촉.
- 머지 0 — PR 까지다.
- 제안 0.

### 6. 게이트

전부 rc 0 이고, 첫 커밋보다 먼저 끝났다. 목록 · 손 표를 지금 값으로 고쳐 둔 트리에서 돌았다(그 뒤에 더한 것은 이 문서와 이용자 소식 파일뿐이다).

- `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` · 같은 것 `-p wie_featurephone` · `cargo +beta clippy --all -- -D warnings` · `RUST_MIN_STACK=4194304 cargo test --all`(결과 줄 90 · 1240 통과 · 0 실패 · 1 건너뜀) — `build-slot run` 1회.
- `node scripts/player-data.mjs --selftest`(127 rules) · `npm run audit`(AUDIT PASSED) · `node scripts/check-engine-contract.mjs`(148 pass · 0 violation · 새로 지은 wasm 으로) · `node scripts/check-worklog-json.mjs`(OK) · `node scripts/content-key.mjs --selftest`(12 fixtures) · `node scripts/content-key.mjs check`(위 §4 — 로컬에서만 돈다).
- PR 의 beta 다리는 빈 통과라, beta lint 는 위의 로컬 줄이 유일한 근거다.

### 7. 이용자 소식 · 게임 파일명 유입

- 이용자 소식 한 건(`docs/player-updates/2027-01-02-two-lgt-library-files-join-the-list.json` · `new-support` · 문장에 게임 이름 없음 · `titles` 에 두 판). 두 판 다 축 일곱이 `ok` 이고 알려진 문제가 0건이며 화면도 읽혀 할 말이 같다 — 판마다 나누지 않았다(발권 Contract 4).
- `node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 4파일의 본문 전체 · 커밋 뒤에 쟀다): 유입 1105건(BOUNDED 1105회 / 353쌍) · 판단 필요 63회 / 18쌍(SUFFIX-ATTACHED) · PREFIX-EMBEDDED 5회 / 5쌍. `compat.json` 은 목록의 이름을 싣는 파일이고 `scripts/player-data.mjs` 의 손 표는 목록의 `title` 을 정하는 표다.
- 같은 도구를 고친 두 파일(`compat.json` · `scripts/player-data.mjs`)에만 돌려 `origin/main` 의 같은 두 파일과 견주면 이 회차가 더한 것은 BOUNDED 7회 / 새 쌍 1 · SUFFIX-ATTACHED 3회 / 새 쌍 0 · PREFIX-EMBEDDED 1회 / 새 쌍 1 이다(밑: 1098회 / 352쌍 · 60회 / 18쌍 · 4회 / 4쌍).
  - BOUNDED 7회: `ade822a18bd1` 이 따르는 목록의 표기 4회(`compat.json` 새 행의 `title` · `game` · `fileTitle` 머리 + 손 표의 `SAME_NAME_HAND` 한 줄 — 새 쌍은 이 손 표 쪽이다) · `43e55d70134f` 의 이름 3회(`compat.json` 새 행의 `title` · `game` · `fileTitle` — 같은 이름의 KTF 행이 이미 있어 새 쌍이 아니다).
  - SUFFIX-ATTACHED 3회: `43e55d70134f` 의 이름이 같은 시리즈 첫 편의 이름에 편 번호가 붙은 꼴이라 같은 세 자리가 이 바구니에도 잡힌다 — 더 긴 «다른 제목» 쪽이고, 첫 편을 가리킨 것이 아니다.
  - PREFIX-EMBEDDED 1회: 손 표 `SAME_GAME` 의 새 항목(통신사 접두 뒤에 이름이 붙는 표기 — 그 표의 종전 네 항목과 같은 꼴).
- 같은 도구를 이 문서와 이용자 소식 파일 두 경로에만 돌리면 세 바구니 모두 0회 / 0쌍이다. 목록이 싣는 값이라 거기에는 있어야 하고, 이 문서 · 이용자 소식 · 커밋 제목 · PR 본문에는 게임 이름을 적지 않았다.

<!-- corpus-name-inflow v1 subjects=4 tree=3ed5f12691f63e76 B=1105/353 P=5/5 S=63/18 -->
