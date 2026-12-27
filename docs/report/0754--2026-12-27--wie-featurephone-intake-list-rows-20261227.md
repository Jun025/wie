## [2026-12-27] 이용자 보관함에서 온 목록 밖 파일 한 판(902466ac7e9e)을 지원 목록에 올린다 — 이미 있던 KTF 한 판의 큰 화면 판 (wie-featurephone-intake-list-rows-20261227)

**무엇을**: `docs/player-data/compat.json` 에 KTF 한 행(`902466ac7e9e` · `playable`)을 `add-rows --regroup` 으로 넣었다. 목록은 429행에서 430행이 됐다. 같은 통신사에 같은 이름의 행(`7e2247bdf565`)이 이미 있어, 두 파일의 설명 파일을 견주고 «같은 게임의 화면 크기가 다른 판»으로 판정했다. 그 판정을 `scripts/player-data.mjs` 의 손 표 두 곳에 석 줄로 적었다(`SAME_GAME` 한 이름 · `SAME_NAME_HAND` 라벨 두 개).

**왜**: `bin/fp-report-autopilot --intake-issue` 가 2026-12-27 에 이 파일의 묶음을 `scripts/intake-verify.mjs` 로 돌려 `playable` 판정을 받았고(`row_check` 빈 배열), 그 결과로 이 티켓이 자동 발권됐다. 목록에 행이 없으면 그 파일을 가진 이용자에게는 «미확인»으로 보인다.

**사용자 영향**: 다음 엔진 릴리스(또는 데이터 배달)부터 이 파일을 가진 이용자의 보관함과 지원 목록에 «할 수 있어요»가 뜬다. 그 게임 줄에는 파일이 둘이 되고 라벨은 `작은화면`(종전 행) · `큰화면`(새 행)이다. 종전 행의 등급과 축은 그대로다. 엔진 · wasm · 게임 파일은 건드리지 않았다(Rust 변경 0).

### 1. 판정(묶음의 `verify.json` · 읽기만)

| 항목 | 값 |
|---|---|
| `verdict` · `reasons` · `row_check` | `playable` · `[]` · `[]` |
| 축 | boot · render · input · longplay · sound · progress = `ok` · speed = `unknown` |
| `identity` | zip 꾸러미 · KTF · `contentKey` `zip:49103385a8a4…` |
| `lock` · `netwall` · `net_connects` | `none` · `false` · 0 |
| 검수 핀 | `a10a152ff` — `origin/main`(`79925c7b0`)의 8커밋 앞이고 그 사이 `*.rs` · `Cargo.toml` · `Cargo.lock` 변경은 0이다 |
| 실행 | 3908초(프로브 63 · 정책 키 조작 2824 · 오래 하기 1022) |

- 정책 키 조작(P): 600초 창에서 새 화면이 마지막으로 나온 때가 590초 · 서로 다른 화면 54개 · 주입 754/754.
- 오래 하기(L)의 실행 줄은 `UNMEASURED` · `stop: deadline` · 주입 854/900 · 죽은 게임 스레드 0이다. 전수 도구의 규칙(`longplayVerdict` — 시간을 다 채운 실행은 `ok`)대로 `longplay: ok` 이고, 이 회차가 고쳐 읽은 것은 없다. 그때 `load1` 은 94였다.
- speed 는 `unknown` 이다 — 헤드리스 한 번으로는 «느림»을 판정하지 않는다(계약 §1 등급 술어). 추측으로 올리지 않았다.
- 캡처 세 장을 묶음 안에서 눈으로 봤다(`verify/A/…08_OK.png` · `verify/P/…t590.0.png` · `verify/L/…t580.0.png`): 240×320 화면에 글자가 읽히고, 590초 장면은 게임 안의 캐릭터 정보 창이다. 캡처는 묶음 밖으로 옮기지 않았다.

### 2. 같은 게임인가 — 두 파일의 설명 파일로 견줬다(계약 §1 `sameTitle`)

초안의 `contentKey` 와 같은 행은 목록에 0이다. 이름으로는 KTF 한 행(`7e2247bdf565` · `playable`)이 걸렸고, `add-rows` 는 처음에 그 행의 `sameTitle` 이 바뀐다고 거부했다(rc 1 · 쓴 것 0).

| 근거 | `7e2247bdf565`(목록 · 코퍼스) | `902466ac7e9e`(intake 묶음) |
|---|---|---|
| `__adf__` PID | PD006190 | PD006190 |
| Name · Ver · Vdr | 같음 · 02.00.03 · 같음 | 같음 · 02.00.03 · 같음 |
| AID | 010100D3 | 010100DK |
| DisplaySize | 176*220 | 240*320 |
| 본체 jar | 404191 B · `d39b32c2f2b1…` | 385078 B · `49103385a8a4…` |
| 꾸러미 항목 | 6 | 5(공통 4 가운데 3 이 내용까지 같고 `__adf__` 만 다르다) |

PID · 이름 · 판 번호가 같고 화면 크기와 본체만 다르다 — `docs/report/0555` 의 «화면 판» 줄(PID 같음 · DisplaySize 176*220 ↔ 240*320 · jar 다름 → `same-game` · 작은화면/큰화면)과 같은 꼴이다. 그래서:

- `SAME_GAME` 에 그 이름 하나를 더했다 → 두 행의 `sameTitle` 이 `same-game` 이다.
- `SAME_NAME_HAND` 에 `7e2247bdf565: 작은화면` · `902466ac7e9e: 큰화면` 을 더했다(파일 이름에 라벨이 없어 `DisplaySize` 에서 단다 — 계약 §1 `variant`).
- 표를 고치지 않고 `--regroup` 만 주면 두 행이 `undetermined` · 라벨 없음으로 실린다(`docs/report/0745` «`same-game` 은 종전대로 `SAME_GAME` 에 손으로 적는다»). 견준 결과가 나왔는데 «판정 전»으로 싣지 않으려고 같은 PR 에 적었다.
- 종전 행에서 움직인 칸은 `variant`(`null` → `작은화면`) · `sameTitle`(없음 → `same-game`) 둘뿐이다. 대표 행은 그대로 종전 행이다(여섯 축 `ok` 6 대 5).

### 3. 명령과 출력

```
$ node scripts/player-data.mjs add-rows --regroup <묶음>/compat-row.json && node scripts/content-key.mjs write && node scripts/content-key.mjs check && node scripts/player-data.mjs
add-rows: 1 rows added (902466ac7e9e=playable KTF "…") · 1 listed rows regrouped (7e2247bdf565) -> docs/player-data/compat.json
content-key write: 430 of 430 rows keyed from the corpus (0 not on disk, left as they were) -> docs/player-data/compat.json
content-key check: 430 rows · 430 on disk
  committed contentKey == native: 430/430
  native == wasm identify() (contentKey · platform · model): 430/430
  row platform/model == identify(): 430/430
player-data OK — 430 titles · status {"playable":423,"limited":5,"not-yet":2} · platform {"KTF":270,"LGT":78,"SKT":82} · 227 updates · runtimeAdjustments on 51 rows (ledger 56 rows)
contentKey — 409 distinct on 430 rows · 21 shared by 42 rows · 0 shared with differing status
rc=0
```

- `compat.json` 은 +25 −1 줄이다(새 행 24줄 · 종전 행의 두 칸). `generatedAt` · `enginePin` 은 그대로다.
- `write` 는 새 행의 지문을 묶음의 `game.bin` 에서 그 자리에서 다시 읽었고 초안의 값과 같았다.

### 4. 하지 않은 것

- 게임 파일: 고치기 · 다시 묶기 · 잠금 해제 · 묶음 밖 복사 · 코퍼스에 넣기 0. 두 파일 다 읽기만 했다.
- 앱(otterpebble)의 `lib/compat.json` · 상태 기록 도구(`intake-status-set`) · 커밋된 `generatedAt` 무접촉.
- 머지 0 — PR 까지다.
- 제안 0.

### 5. 게이트(커밋 전 · 전부 rc 0)

- `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` · 같은 것 `-p wie_featurephone` · `RUST_MIN_STACK=4194304 cargo test --all`(통과한 묶음 89 · 실패 0) · `cargo +beta clippy --all -- -D warnings`.
- `node scripts/player-data.mjs --selftest`(127 rules) · `npm run audit`(AUDIT PASSED) · `node scripts/check-engine-contract.mjs`(146 pass · 0 violation) · `node scripts/check-worklog-json.mjs`(OK) · `node scripts/content-key.mjs check`(위 §3 — 로컬에서만 돈다).

### 6. 이용자 소식 · 게임 파일명 유입

- 이용자 소식 한 건: `docs/player-updates/2026-12-27-ktf-large-screen-build-joins-the-list.json`(`new-support` · 새 행 하나 · 문장에 게임 이름 없음 · PR #776). `node scripts/player-data.mjs` 는 그 뒤에도 rc 0 이다(228 updates).
- `node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 4파일의 본문 전체): BOUNDED 1093회 / 351쌍 · PREFIX-EMBEDDED 4회 / 4쌍 · SUFFIX-ATTACHED 60회 / 18쌍. 이 수는 거의 전부 원래 있던 것이다 — `compat.json` 은 목록 430행의 이름을 싣는 파일이고 `scripts/player-data.mjs` 의 손 표는 목록의 `title` 을 정하는 표다.
- 이 회차가 더한 줄에 걸린 이름은 하나, 네 번이다: 새 행의 `title` · `fileTitle` · `game`(`compat.json` 3회)과 `SAME_GAME` 의 한 줄(`scripts/player-data.mjs` 1회). 종전 행이 이미 싣고 있던 이름이다. 이 문서와 이용자 소식에는 그 이름을 적지 않았다.

<!-- corpus-name-inflow v1 subjects=4 tree=7d32f1fa7d4572df B=1093/351 P=4/4 S=60/18 -->
