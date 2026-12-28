## [2026-12-29] 이용자 보관함에서 온 목록 밖 파일 두 판(e8f3f8d20aec · f1307f4c2909)을 지원 목록에 올린다 — 한 판은 이미 있던 KTF 한 판과 설명 파일의 이름이 같은 다른 본체 (wie-featurephone-intake-list-rows-20261229)

**무엇을**: `docs/player-data/compat.json` 에 두 행을 `add-rows --regroup` 으로 넣었다 — KTF `e8f3f8d20aec`(`playable`) · LGT `f1307f4c2909`(`playable`). 목록은 430행에서 432행이 됐다. KTF 쪽은 목록의 한 행(`60704ad61a47`)과 설명 파일이 적은 이름이 글자까지 같아, `scripts/player-data.mjs` 의 손 표 `SAME_NAME_HAND` 에 한 줄로 그 행의 표기를 따르게 했다. 두 행은 한 게임 줄에 묶이고 판정 칸 `sameTitle` 은 `undetermined`(판정 전)다.

**왜**: `bin/fp-report-autopilot --intake-issue` 가 2026-12-29 에 두 파일을 `scripts/intake-verify.mjs` 로 돌려 둘 다 `playable`(`row_check` 0건)을 받았고, 그 결과로 이 티켓이 자동 발권됐다. 목록에 행이 없으면 그 파일을 가진 이용자에게는 «미확인»으로 보인다.

**사용자 영향**: 다음 엔진 릴리스(또는 데이터 배달)부터 이 두 파일을 가진 이용자의 보관함과 지원 목록에 «할 수 있어요»가 뜬다. KTF 쪽 게임 줄에는 파일이 둘이 된다(라벨 없음 — 셸은 해시 라벨로 가른다). LGT 쪽은 새 게임 줄이고 «소리가 나지 않을 수 있어요» 한 줄이 붙는다. 종전 행의 등급과 축은 그대로다. 엔진 · wasm · 게임 파일은 건드리지 않았다(Rust 변경 0).

### 1. 읽은 것 — 행 초안 둘뿐이다

두 파일 다 발권이 «옛 안내 건»으로 적은 것이다(올린 이용자가 옛 안내만 보고 보냈다). 그래서 묶음(게임 파일 · 화면 · 실행 기록 · `verify.json`)을 열지 않았고 묶음 경로도 찾아가지 않았다. 읽은 것은 발권의 값과 판정 도구가 따로 남긴 행 초안 사본(`~/.local/share/fp-intake/.machine/<sha12>/compat-row.json`) 하나씩이다.

| | `e8f3f8d20aec` | `f1307f4c2909` |
|---|---|---|
| 통신사 · `model` | KTF · `null` | LGT · `clet` |
| 판정 · `row_check`(발권) | `playable` · 0건 | `playable` · 0건 |
| 축 | boot · render · input · longplay · sound · speed · progress 전부 `ok` | sound 만 `no`, 나머지 여섯 `ok` |
| `knownIssues_ko` | 없음 | 한 줄(소리) |
| `contentKey` | `zip:2f34639c4407…` | `zip:7380e409a799…` |
| 실행(발권) | 214초 | 598초 |

- 검수 핀 · 캡처 · 실행 줄은 `verify.json` 과 묶음 안에 있어 이 문서에 적지 못했다. 축과 등급은 판정 도구가 초안에 쓴 값 그대로이고 이 회차가 고쳐 읽은 것은 없다.
- `content-key.mjs write` · `check` 는 계약 §4 대로 두 파일을 묶음 자리에서 읽어 지문을 다시 계산한다(도구가 읽는다 — 묶음 밖으로 옮기는 것 0). 다시 낸 값은 초안의 값과 같았다.

### 2. 같은 게임이 이미 목록에 있는가

`contentKey` 로는 두 초안 다 목록에 0행이다(본체가 같은 파일이 없다). 이름으로 찾았다.

**`e8f3f8d20aec`(KTF)** — 초안의 `fileTitle`(판정 도구 `titleOf` 가 파일의 설명 파일에서 읽은 이름)은 목록의 어느 `title` 과도 정규화해서 같지 않다. 그런데 같은 시리즈의 KTF 한 행 `60704ad61a47`(`playable`)의 파일을 코퍼스에서 읽기만 해 같은 함수 `titleOf` 에 넣으면 초안의 `fileTitle` 과 **글자까지 같은 이름**이 나온다. 목록의 그 행은 전수 조사가 «파일 이름»에서 딴 표기를 쓰고 있어서 표기만 달랐다.

| 근거 | `60704ad61a47`(목록 · 코퍼스) | `e8f3f8d20aec`(초안) |
|---|---|---|
| 설명 파일의 Name(`titleOf`) | 같음 | 같음 |
| 통신사 | KTF | KTF |
| 본체 jar | 758994 B · `a15aee233040…` | `2f34639c4407…` |
| PID · Ver · DisplaySize | PD005576 · 01.00.02 · 240*320 | 읽지 못했다(묶음을 열지 않는다) |

- 그 이름은 시리즈 이름만이 아니라 편 이름과 부제까지 적은 것이라 같은 통신사의 다른 게임이 같은 이름을 쓸 여지는 없다고 봤다. 본체 jar 는 다르다 — 같은 게임의 다른 판이다.
- 그래서 `SAME_NAME_HAND` 에 `e8f3f8d20aec` 의 `title` 을 목록의 표기로 적었다(계약 §4 «표기가 다른 같은 게임은 `SAME_NAME_HAND` 로 이름을 맞춘다» · 발권 Contract 2 «같은 게임의 다른 판이면 기존 묶음의 표기를 따른다»). 그 줄이 없으면 한 게임이 목록에 두 표기로 두 줄 실린다.
- `add-rows` 는 처음에 거부했다(rc 1 · 쓴 것 0 — `60704ad61a47 … this listed row would change in sameTitle`). `--regroup` 으로 다시 넣었다.
- **`sameTitle` 은 `undetermined` 로 뒀다.** 지금까지 `same-game` 판정은 전부 두 파일의 PID 를 견준 것인데(`docs/report/0555` 표) 새 파일의 PID · Ver · DisplaySize 는 묶음 안에 있어 읽지 못했다. 견주지 못한 것을 판정으로 적지 않으려고 `SAME_GAME` 에는 올리지 않았다. 같은 까닭으로 판 라벨(`variant`)도 달지 못했다 — 두 판이 무엇으로 갈리는지(판 번호인지 화면 크기인지) 모른다. 목록에서 `undetermined` 는 이 두 행이 처음이다.
- 종전 행에서 움직인 칸은 `sameTitle`(없음 → `undetermined`) 하나다. 대표 행은 그대로 종전 행이다.

**`f1307f4c2909`(LGT)** — 같은 시리즈의 LGT 행이 둘 있지만(`f5e21001612d` · `1045007289d8`) 둘 다 다른 편이다(이름의 편 표기가 서로 다르고 지문도 다르다). 새 게임 줄로 들어갔고 묶인 행은 없다.

### 3. 명령과 출력

```
$ node scripts/player-data.mjs add-rows <행 초안 둘>
add-rows refused, nothing written:
  60704ad61a47 KTF "…": this listed row would change in sameTitle — a draft joins its (platform, game) group — compare the files as §1 `sameTitle` says, then pass --regroup
rc=1
$ node scripts/player-data.mjs add-rows --regroup <행 초안 둘> && node scripts/content-key.mjs write && node scripts/content-key.mjs check && node scripts/player-data.mjs
add-rows: 2 rows added (e8f3f8d20aec=playable KTF "…" · f1307f4c2909=playable LGT "…") · 1 listed rows regrouped (60704ad61a47) -> docs/player-data/compat.json
content-key write: 432 of 432 rows keyed from the corpus (0 not on disk, left as they were) -> docs/player-data/compat.json
content-key check: 432 rows · 432 on disk
  committed contentKey == native: 432/432
  native == wasm identify() (contentKey · platform · model): 432/432
  row platform/model == identify(): 432/432
player-data OK — 432 titles · status {"playable":425,"limited":5,"not-yet":2} · platform {"KTF":271,"LGT":79,"SKT":82} · 232 updates · runtimeAdjustments on 51 rows (ledger 56 rows)
contentKey — 411 distinct on 432 rows · 21 shared by 42 rows · 0 shared with differing status
rc=0
```

- `compat.json` 은 +49 −1 줄이다(새 행 둘 · 종전 행의 한 칸). `generatedAt` · `enginePin` 은 그대로다.

### 4. 하지 않은 것

- 게임 파일: 고치기 · 다시 묶기 · 잠금 해제 · 묶음 밖 복사 · 코퍼스에 넣기 0. 묶음은 열지 않았고, 코퍼스의 한 파일(`60704ad61a47`)은 설명 파일과 항목 목록을 읽기만 했다.
- 앱(otterpebble)의 `lib/compat.json` · 상태 기록 도구(`intake-status-set`) · 커밋된 `generatedAt` 무접촉.
- 머지 0 — PR 까지다.
- 제안 0. 새 파일의 PID 를 읽어 `undetermined` 를 닫는 일은 «옛 안내 건의 묶음을 열어도 되는가»라는 정책 판단을 기다리므로 카드로 올리지 않았다.

### 5. 게이트(커밋 전 · 전부 rc 0)

- `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` · 같은 것 `-p wie_featurephone` · `cargo +beta clippy --all -- -D warnings` · `RUST_MIN_STACK=4194304 cargo test --all`(결과 줄 89 · 1223 통과 · 0 실패 · 1 건너뜀).
- `node scripts/player-data.mjs --selftest`(127 rules) · `npm run audit`(AUDIT PASSED) · `node scripts/check-engine-contract.mjs`(146 pass · 0 violation) · `node scripts/check-worklog-json.mjs`(OK) · `node scripts/content-key.mjs check`(위 §3 — 로컬에서만 돈다).

### 6. 이용자 소식 · 게임 파일명 유입

- 이용자 소식 두 건(판마다 하나 · `new-support` · 문장에 게임 이름 없음): `docs/player-updates/2026-12-29-ktf-library-file-joins-the-list.json`(`e8f3f8d20aec`) · `docs/player-updates/2026-12-29-lgt-library-file-joins-the-list.json`(`f1307f4c2909` — «소리가 나지 않을 수 있어요» 는 이 건에만 있다). 처음에는 한 건이 두 판에 함께 붙어 소리가 정상인 판의 화면에도 그 문장이 나왔고, 검수 발견 1 에 따라 착지 전에 나눴다. `node scripts/player-data.mjs` 는 그 뒤에도 rc 0 이다(234 updates). 나눈 뒤 이 브랜치가 고친 파일은 5개이고 아래 유입 수는 그대로다.
- `node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 4파일의 본문 전체): BOUNDED 1093회 / 351쌍 · PREFIX-EMBEDDED 4회 / 4쌍 · SUFFIX-ATTACHED 60회 / 18쌍. 전부 원래 있던 것이다 — `compat.json`(1069회)은 목록의 이름을 싣는 파일이고 `scripts/player-data.mjs`(24회)의 손 표는 목록의 `title` 을 정하는 표다. 이 문서와 이용자 소식 파일은 0회다.
- 이 회차가 더한 줄에 걸린 것은 세 바구니 모두 0이다(도구의 목록에 새 두 행의 이름이 없다 — 새 파일은 코퍼스에 없고, KTF 쪽이 따르는 목록 표기도 코퍼스의 파일 이름 그대로는 아니다). 다만 새 두 행의 `title` · `game` · `fileTitle` 과 `SAME_NAME_HAND` 의 한 줄 · 그 주석에는 게임 이름이 적혀 있다 — 목록이 싣는 값이라 거기에는 있어야 한다. 이 문서 · 이용자 소식 · 커밋 제목에는 적지 않았다.

<!-- corpus-name-inflow v1 subjects=5 tree=bd77e370d2ea5749 B=1093/351 P=4/4 S=60/18 -->
