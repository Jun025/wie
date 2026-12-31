## [2026-12-31] 이용자 보관함에서 온 목록 밖 파일 두 판(007f618e1cbf · faa4d74f250a)을 지원 목록에 올린다 — 한 판은 이미 있던 KTF 한 판과 PID 가 같은 다른 판 번호, 한 판은 목록의 첫 J2ME 행 · 처음 함께 넣었던 5cb2f7a4c1b7 은 검수 뒤 뺐다 (wie-featurephone-intake-list-rows-20261231)

> ★정정(같은 날 · `docs/report/0769`): 이 회차는 처음에 세 행을 넣었다. 검수(게이트②)가 `5cb2f7a4c1b7` 의 화면이 처음부터 끝까지 깨져 글자를 읽을 수 없음을 찾았고, 그 행과 이용자 소식의 그 판을 같은 PR 에서 뺐다. 바로 아래 **무엇을 · 사용자 영향** 은 뺀 뒤의 값으로 고쳤다. §1 ~ §6 은 처음 넣을 때의 기록(세 행 · 435행)이라 그대로 둔다 — 지금 값 · 유입 수 · 유입 표식은 0769 에 있다.

**무엇을**: `docs/player-data/compat.json` 에 두 행을 `add-rows --regroup` 으로 넣었다 — J2ME `007f618e1cbf` · KTF `faa4d74f250a`, 둘 다 `playable`. 목록은 432행에서 434행이 됐다(처음에는 KTF `5cb2f7a4c1b7` 까지 세 행 · 435행이었고, 검수 뒤 그 행을 뺐다 — 0769). `faa4d74f250a` 는 목록의 KTF 한 행(`503d5d2f196b`)과 같은 게임의 다른 판이라, `scripts/player-data.mjs` 의 손 표에 세 줄을 더해 한 게임 줄에 묶고(`same-game`) 두 행에 판 번호 라벨(`01.00.03` · `01.00.04`)을 달았다.

**왜**: `bin/fp-report-autopilot --intake-issue` 가 2026-12-31 에 세 파일을 `scripts/intake-verify.mjs` 로 돌려 셋 다 `playable`(`row_check` 0건)을 받았고, 그 결과로 이 티켓이 자동 발권됐다. 목록에 행이 없으면 그 파일을 가진 이용자에게는 «미확인»으로 보인다.

**사용자 영향**: 다음 엔진 릴리스(또는 데이터 배달)부터 이 두 파일을 가진 이용자의 보관함과 지원 목록에 «할 수 있어요»가 뜬다. `5cb2f7a4c1b7` 을 가진 이용자에게는 종전대로 «미확인»이다. `503d5d2f196b` 의 게임 줄에는 파일이 둘이 되고 두 파일이 판 번호 라벨로 갈린다. J2ME 쪽은 SKT 에 이미 있는 같은 이름의 게임 줄에 통신사가 다른 파일로 묶인다. 종전 행의 등급과 축은 그대로다. 엔진 · wasm · 게임 파일은 건드리지 않았다(Rust 변경 0).

### 1. 읽은 것 — 묶음 셋의 `verify.json` · `compat-row.json`

세 파일 다 발권에 «옛 안내 건» 표시가 없다. 묶음의 `verify.json` · `compat-row.json` 을 읽었고, 아래 §2 의 대조를 위해 `game.bin` 의 설명 파일과 항목 목록을 그 자리에서 읽었다.

| | `007f618e1cbf` | `5cb2f7a4c1b7` | `faa4d74f250a` |
|---|---|---|---|
| 통신사 · `model` | J2ME · `null` | KTF · `null` | KTF · `null` |
| 담긴 방식 | zip(jar 하나 + 설명 파일을 감싼 것) | zip | zip |
| 판정 · `reasons` · `row_check` | `playable` · 0 · 0건 | `playable` · 0 · 0건 | `playable` · 0 · 0건 |
| 축 일곱 | 전부 `ok` | 전부 `ok` | 전부 `ok` |
| `contentKey` | `jar:93d09e9e46a4…` | `zip:eaa44c2ebdf4…` | `zip:a82aef3c45e6…` |
| 플레이(에뮬레이션 시계 600초 창 · 일반 키) | 새 화면 7 · 마지막 새 화면 500초 | 새 화면 4 · 440초 | 새 화면 25 · 600초 |
| 오래 하기 | 갇힘 없음 · 화면 2 | 갇힘 없음 · 화면 5 | 갇힘 없음 · 화면 7 |
| 소리 재생(P 실행) | 116회 | 651회 | 9회 |
| 잠금 · 통신 벽 · 접속 시도 | 없음 · 없음 · 0 | 없음 · 없음 · 0 | 없음 · 없음 · 0 |
| 실행 시간 | 111초 | 477초 | 280초 |

- 검수 핀은 셋 다 `4a0dc9dcf7d5…`(판정 때의 `origin/main` 머리 · 이 브랜치의 밑이다).
- 축과 등급은 판정 도구가 초안에 쓴 값 그대로이고 이 회차가 고쳐 읽은 것은 없다. 다시 돌려 본 것도 없다.

### 2. 같은 게임이 이미 목록에 있는가

`contentKey` 로는 세 초안 다 목록에 0행이다(본체가 같은 파일이 없다). 이름으로 찾았다.

**`faa4d74f250a`(KTF)** — 초안의 `fileTitle` 은 편 이름 뒤에 부제를 붙인 이름이라, 정규화(`gameKey`)해도 목록의 어느 `title` 과 같지 않다. 같은 편의 KTF 행 `503d5d2f196b`(`playable`)는 전수 조사가 파일 이름에서 딴 짧은 표기를 쓴다. 두 파일의 설명 파일(`__adf__`)을 견줬다(목록 쪽은 코퍼스에서, 새 파일은 묶음 자리에서 — 둘 다 읽기만).

| 근거 | `503d5d2f196b`(목록 · 코퍼스) | `faa4d74f250a`(묶음) |
|---|---|---|
| PID | PD007102 | PD007102 |
| Name | 편 이름 + 부제 | 같은 글자 — 띄어쓰기와 하이픈 자리만 다르다(`gameKey` 로 같다) |
| Ver | 01.00.03 | 01.00.04 |
| DisplaySize | 240*320 | 240*320 |
| 본체 jar | 1899048 B · `f4c2326728aa…` | 1879281 B · `a82aef3c45e6…` |
| 이름이 같은 항목(본체 제외) | 5개 가운데 3개가 바이트까지 같다 | |

- PID · 이름 · 화면 크기가 같고 판 번호만 다르다 — 계약 §1 `sameTitle` 의 `same-game`(같은 게임의 다른 판 · 판올림)이다. 지금까지의 `same-game` 판정이 쓴 것과 같은 근거(PID 대조 · `docs/report/0555` 표)다.
- 손 표에 더한 것: `SAME_NAME_HAND` 에 `faa4d74f250a` 의 `title` 을 목록의 표기로 · 두 행의 `variant` 를 설명 파일의 `Ver` 로(`01.00.03` · `01.00.04` — 같은 편의 LGT 두 행이 이미 같은 방식으로 갈린다), `SAME_GAME` 에 그 KTF 묶음 한 줄.
- `add-rows` 는 처음에 거부했다(rc 1 · 쓴 것 0). `--regroup` 으로 다시 넣었다.
- 종전 행 `503d5d2f196b` 에서 움직인 칸은 `variant`(`null` → `01.00.03`) · `sameTitle`(없음 → `same-game`) 둘이다. 대표 행은 그대로 종전 행이다(등급 · 축 동률 뒤 sha256 순).

**`5cb2f7a4c1b7`(KTF)** — 같은 시리즈의 KTF 행이 셋 있지만(`c95bf2740c69` · `ca7fa8ade8ad` · `33801c1ba14f`) 전부 다른 편이다(이름의 편 번호가 다르고 지문도 다르다). 새 게임 줄로 들어갔고 묶인 행은 없다. 설명 파일: PID PD008267 · Ver 01.00.02 · 240*320. 표시 이름은 설명 파일이 적은 이름 그대로다(21자 · 계약 §4 «그대로 받거나 거부하고, 고쳐 쓰지 않는다») — 같은 시리즈의 종전 행들은 파일 이름에서 딴 붙여 쓴 표기라 모양이 다르다.

**`007f618e1cbf`(J2ME)** — 같은 이름의 행이 SKT 에 하나 있다(`4503f7e3a825` · `playable`). 통신사가 달라 (통신사, 게임) 묶음은 따로이고, 이름이 글자까지 같아 통신사 무관 묶음 키 `game` 은 저절로 같다(계약 §1 «통신사만 다른 이식판은 같은 `game`»). `sameTitle` 은 한 통신사 안의 판정이라 붙지 않는다. 새 파일은 jar 의 `MANIFEST.MF`(MIDP-1.0 · MIDlet-Name 이 그 이름)를 가진 jar 하나를 zip 이 감싼 것이고, SKT 행은 `.msd` 를 가진 SKT 꾸러미다 — 본체 jar 는 다르다. 종전 행에서 움직인 칸 0.

- ★**목록의 첫 J2ME 행이다.** `platform: "J2ME"` 는 계약 §1 과 검사기(`PLATFORMS`)가 처음부터 받는 값이고, 셸 가져오기(otterpebble `apps/featurephone/scripts/compat-import.mjs` 의 `PLATFORMS` · `origin/main` 에서 읽음)도 같은 네 값을 받는다. 이 값이 실린 목록이 실제로 나가는 것은 처음이다.

### 3. 명령과 출력

```
$ node scripts/player-data.mjs add-rows <행 초안 셋>
add-rows refused, nothing written:
  503d5d2f196b KTF "…": this listed row would change in variant · sameTitle — a draft joins its (platform, game) group — compare the files as §1 `sameTitle` says, then pass --regroup
rc=1
$ node scripts/player-data.mjs add-rows --regroup <행 초안 셋> && node scripts/content-key.mjs write && node scripts/content-key.mjs check && node scripts/player-data.mjs
add-rows: 3 rows added (007f618e1cbf=playable J2ME "…" · 5cb2f7a4c1b7=playable KTF "…" · faa4d74f250a=playable KTF "…") · 1 listed rows regrouped (503d5d2f196b) -> docs/player-data/compat.json
content-key write: 435 of 435 rows keyed from the corpus (0 not on disk, left as they were) -> docs/player-data/compat.json
content-key check: 435 rows · 435 on disk
  committed contentKey == native: 435/435
  native == wasm identify() (contentKey · platform · model): 434/435 (007f618e1cbf)
  row platform/model == identify(): 435/435
rc=1
```

- ★**첫 `check` 는 rc 1 이었다 — 목록이 아니라 이 Mac 의 wasm 빌드가 낡아서다.** `check` 가 읽는 `web/src/wasm`(git 밖 빌드 산출물)이 2026-12-25 02:54 것이었고, «jar 하나를 감싼 zip 을 그 jar 로 알아본다»는 커밋 `3a5c88b44` 는 같은 날 16:43 에 들어왔다. 낡은 빌드의 `identify()` 는 이 파일에 답을 내지 못했다(zip 이름으로 `undefined`). `npm run build:wasm` 으로 지금 트리에서 다시 빌드한 뒤 같은 줄을 `write` 부터 다시 돌렸다.

```
$ node scripts/content-key.mjs write && node scripts/content-key.mjs check && node scripts/player-data.mjs
content-key write: 435 of 435 rows keyed from the corpus (0 not on disk, left as they were) -> docs/player-data/compat.json
content-key check: 435 rows · 435 on disk
  committed contentKey == native: 435/435
  native == wasm identify() (contentKey · platform · model): 435/435
  row platform/model == identify(): 435/435
player-data OK — 435 titles · status {"playable":428,"limited":5,"not-yet":2} · platform {"J2ME":1,"KTF":273,"LGT":79,"SKT":82} · 235 updates · runtimeAdjustments on 51 rows (ledger 56 rows)
contentKey — 414 distinct on 435 rows · 21 shared by 42 rows · 0 shared with differing status
rc=0
```

- 두 번째 `write` 는 `compat.json` 을 바꾸지 않았다(첫 번째와 같은 값). `content-key.mjs --selftest` 도 새 빌드에서 통과다(12 fixtures).
- `compat.json` 은 +69 −1 줄이다(새 행 셋 · 종전 행의 두 칸). `generatedAt` · `enginePin` 은 그대로다. `node scripts/check-compat-revert.mjs`: `OK — 브랜치가 main 을 받은 적이 없다 · 착지 기준 바뀐 행 3`.
- 이용자 소식 파일을 더한 뒤의 `node scripts/player-data.mjs` 는 `236 updates` · rc 0 이다(나머지 숫자는 위와 같다).

### 4. 하지 않은 것 · 어긋난 것

- 게임 파일: 고치기 · 다시 묶기 · 잠금 해제 · 코퍼스에 넣기 · 다른 사람에게 넘기기 0. 묶음의 `game.bin` 은 그 자리에 그대로다.
- ★**묶음 밖 복사가 한 번 있었고 같은 호출 안에서 지웠다.** §2 의 대조를 하던 일회용 스크립트가 `007f618e1cbf` 의 zip 안 jar(133497 B)를 그 안의 `MANIFEST.MF` 를 읽으려고 임시 디렉터리(`$TMPDIR/cmp-*/x.jar`)에 풀어 썼다. 읽은 직후 그 파일과 디렉터리를 지웠고 다음 호출에서 `cmp-*` 가 0개인 것을 확인했다. 발권의 «묶음 밖으로 복사하지 않는다»에 어긋난 것이라 적는다 — 그 뒤의 읽기(`5cb2f7a4c1b7`)는 메모리에서만 했다. 저장소 · 코퍼스 · 로그 · 다른 사람에게 간 것은 0이다.
- ★**첫 커밋(`83a8fc6c7`)은 게이트가 끝나기 전에 만들어 올렸다.** 그때 끝나 있던 것은 §3 의 줄과 `player-data.mjs --selftest` 뿐이고, Rust 게이트는 같은 트리에서 도는 중이었다(결과는 §5 — 전부 rc 0 · 이 브랜치는 Rust 를 고치지 않았다). 순서가 뒤바뀐 것이라 적는다.
- 앱(otterpebble)의 `lib/compat.json` · 상태 기록 도구(`intake-status-set`) · 커밋된 `generatedAt` 무접촉. otterpebble 저장소에서는 `origin/main` 의 가져오기 스크립트를 읽기만 했다.
- 머지 0 — PR 까지다.
- 제안 0.

### 5. 게이트(전부 rc 0)

- `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` · 같은 것 `-p wie_featurephone` · `cargo +beta clippy --all -- -D warnings` · `RUST_MIN_STACK=4194304 cargo test --all`(결과 줄 89 · 1224 통과 · 0 실패 · 1 건너뜀). 첫 커밋과 같은 트리에서 돌았고, 첫 커밋 뒤에 끝났다(§4).
- `node scripts/player-data.mjs --selftest`(127 rules) · `npm run audit`(AUDIT PASSED) · `node scripts/check-engine-contract.mjs`(148 pass · 0 violation · 다시 빌드한 wasm 으로) · `node scripts/check-worklog-json.mjs`(OK) · `node scripts/content-key.mjs check`(위 §3 — 로컬에서만 돈다) · `node scripts/content-key.mjs --selftest`.

### 6. 이용자 소식 · 게임 파일명 유입

- 이용자 소식 한 건(`new-support` · 문장에 게임 이름 없음 · `titles` 에 세 판 — 0769 에서 두 판으로 줄이고 파일 이름을 `2026-12-31-two-library-files-join-the-list.json` 으로 바꿨다). 세 판 다 축 일곱이 `ok` 이고 알려진 문제가 0건이라 할 말이 같다 — 판마다 나누지 않았다(발권 Contract 4).
- `node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 4파일의 본문 전체): BOUNDED 1098회 / 352쌍 · PREFIX-EMBEDDED 4회 / 4쌍 · SUFFIX-ATTACHED 60회 / 18쌍. `compat.json` 은 목록의 이름을 싣는 파일이고 `scripts/player-data.mjs` 의 손 표는 목록의 `title` 을 정하는 표다. 이 문서와 이용자 소식 파일은 세 바구니 모두 0회다.
- 이 회차가 더한 줄에 걸린 것은 BOUNDED 5회 / 새 쌍 1 이다 — 전부 `faa4d74f250a` 가 따르는 목록의 표기 하나(코퍼스에 그 이름의 파일이 있다)이고, `compat.json` 의 새 행에 2회(`title` · `game`) · `scripts/player-data.mjs` 의 손 표에 3회(주석 · `SAME_NAME_HAND` · `SAME_GAME`)다. 나머지 두 바구니에 더한 것은 0이다. 다른 두 새 행의 이름은 도구의 목록에 없다(새 파일은 코퍼스에 없다). 목록이 싣는 값이라 거기에는 있어야 하고, 이 문서 · 이용자 소식 · 커밋 제목 · PR 본문에는 게임 이름을 적지 않았다.
