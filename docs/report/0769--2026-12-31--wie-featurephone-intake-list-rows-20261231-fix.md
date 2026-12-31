## [2026-12-31] 화면이 깨지는 판 5cb2f7a4c1b7 의 행을 PR 787 에서 빼고 두 행(007f618e1cbf · faa4d74f250a)만 올린다 (wie-featurephone-intake-list-rows-20261231-fix)

**무엇을**: PR 787 의 같은 브랜치에서 KTF `5cb2f7a4c1b7` 의 행을 `docs/player-data/compat.json` 에서 빼고, 이용자 소식의 `titles` 에서도 그 판을 뺐다(소식 파일 이름도 `…three-library-files…` → `…two-library-files…`). 남는 것은 J2ME `007f618e1cbf` · KTF `faa4d74f250a` 두 행이다. 목록은 main 의 432행에서 434행이 된다(종전 PR 은 435행). main(`76de371c9` · PR 786)은 merge 로 받았다.

**왜**: 게이트② 검수(F1)가 `5cb2f7a4c1b7` 의 판정 캡처 네 장이 전부 깨져 있음을 찾았다 — 세로줄과 격자 무늬가 화면을 덮고 대화 상자의 글자를 읽을 수 없다. 판정 도구의 `render: ok` 는 «두 가지 색 이상인 화면이 한 장이라도 있다»라는 술어라 깨진 화면도 통과한다. 그대로 올리면 이용자에게 «플레이 가능 · 화면 정상 · 알려진 문제 0건»으로 나가고 보관함 상태도 «확인했어요. 잘 돼요»로 바뀐다. 글자를 읽을 수 없는 판에 그 말은 참이 아니다.

**사용자 영향**: `5cb2f7a4c1b7` 을 가진 이용자에게는 종전대로 «미확인»으로 보인다 — 깨진 화면을 «잘 돼요»로 안내받지 않는다. 화면은 `wie-featurephone-5cb2f7a4c1b7-garbled-screen-render-rootcause` 가 고치고, 이 행은 그 뒤에 올린다. 나머지 두 판은 0768 에 적은 그대로 다음 엔진 릴리스부터 «할 수 있어요»가 뜬다. 엔진 · wasm · 게임 파일은 건드리지 않았다(이 회차의 Rust 변경 0 · merge 로 들어온 PR 786 의 것뿐).

### 1. 어떻게 뺐나 — 목록은 도구로 다시 지었다

행을 지우는 명령은 도구에 없다. 손으로 JSON 을 고치는 대신, 목록 파일을 main 의 것으로 되돌린 뒤 계약 §4 의 한 줄을 두 초안으로 다시 돌렸다.

```
$ git checkout origin/main -- docs/player-data/compat.json
$ node scripts/player-data.mjs add-rows --regroup <행 초안 둘>
add-rows: 2 rows added (007f618e1cbf=playable J2ME "…" · faa4d74f250a=playable KTF "…") · 1 listed rows regrouped (503d5d2f196b) -> docs/player-data/compat.json
rc=0
$ npm run build:wasm                                           # rc 0 — main 을 받은 트리에서 새로 지었다
$ node scripts/content-key.mjs write && node scripts/content-key.mjs check && node scripts/player-data.mjs
content-key write: 434 of 434 rows keyed from the corpus (0 not on disk, left as they were) -> docs/player-data/compat.json
content-key check: 434 rows · 434 on disk
  committed contentKey == native: 434/434
  native == wasm identify() (contentKey · platform · model): 434/434
  row platform/model == identify(): 434/434
player-data OK — 434 titles · status {"playable":427,"limited":5,"not-yet":2} · platform {"J2ME":1,"KTF":272,"LGT":79,"SKT":82} · 237 updates · runtimeAdjustments on 51 rows (ledger 56 rows)
contentKey — 413 distinct on 434 rows · 21 shared by 42 rows · 0 shared with differing status
rc=0
```

- 그 결과를 종전 PR head(`5c472753d`)의 목록과 견주면 줄 수로 +0 −22 이고, 지워진 22줄은 `5cb2f7a4c1b7` 의 행 한 덩어리뿐이다. 이 행은 새 게임 줄로 들어갔던 것이라(0768 §2 — 묶인 행 0) 넣을 때 함께 움직인 다른 행 · 집계가 없었고, 되돌릴 것도 없었다.
- 남은 두 행과 `503d5d2f196b` 의 두 칸(`variant` · `sameTitle`)은 종전 PR 과 바이트까지 같다. `scripts/player-data.mjs` 의 손 표(0768 의 세 줄)는 `faa4d74f250a` · `503d5d2f196b` 의 것이라 그대로 둔다. `generatedAt` · `enginePin` 그대로.
- `node scripts/check-compat-revert.mjs`: `OK — main 에서 받은 행을 받기 전 값으로 되돌린 필드 0 (fork 4a0dc9dc → mb 76de371c) · 착지 기준 바뀐 행 2`(커밋 뒤에 쟀다 · 종전 PR 은 3).
- 이용자 소식: `docs/player-updates/2026-12-31-two-library-files-join-the-list.json`(`new-support` · `titles` 두 판 · 문장 그대로 — 두 판 다 축 일곱이 `ok` 이고 아래 §2 에서 화면도 읽혀 할 말이 같다).

### 2. 남은 두 판의 판정 캡처를 눈으로 열어 봤다

`verify.json` 의 `captures` 가 가리키는 네 장(첫 화면 · 메뉴 · 플레이 · 마지막)을 묶음 자리에서 그대로 열었다(240×320 원본 · 복사 0).

| 캡처 | `007f618e1cbf`(J2ME) | `faa4d74f250a`(KTF) |
|---|---|---|
| 첫 화면 | 읽힌다 — 위에 로고 그림, 가운데 «press anykey», 아래 회사 표기 두 개. 검은 바탕에 여백이 넓다 | 읽힌다 — 제목 로고와 부제, «VER 1.0.4», «PRESS ANY KEY», 아래 회사 표기, 오른쪽 위 이용 등급 표지 |
| 메뉴 | 읽힌다 — 번호가 붙은 일곱 항목(게임시작 ~ 게임종료), 첫 항목이 노랗게 골라져 있다 | 읽힌다 — 다만 이 자리의 캡처는 첫 화면과 같은 화면이다(첫 키 직후 · 아직 제목 화면) |
| 플레이 | 읽힌다 — 캐릭터 상태 화면. 능력치 이름과 숫자, 장비 칸의 아이콘, 무기 이름과 수치 | 읽힌다 — 마을 지도 위에 뜬 게임 안 메뉴(항목 여섯 · 레벨 · 소지금). 지붕 · 나무 · 캐릭터 그림이 또렷하다 |
| 마지막 | 읽힌다 — 같은 일곱 항목 메뉴, 둘째 항목이 골라져 있다 | 읽힌다 — 실내 지도. 인물 넷 · 가구 · 아래의 칸과 HP · SP 막대가 또렷하다 |

- 여덟 장 어디에도 `5cb2f7a4c1b7` 에서 본 세로줄 · 격자 무늬나 뭉개진 글자는 없다.
- `faa4d74f250a` 의 첫 화면에 찍힌 판 번호 «1.0.4» 는 0768 이 설명 파일에서 읽어 단 라벨(`01.00.04`)과 같다.
- 이것은 캡처 네 장을 본 것이다. 다시 돌려 본 것은 없고, 네 장 사이의 화면은 보지 않았다.

### 3. main 을 merge 로 받았다 · 연번

- `git merge origin/main`(rebase 아님 · 충돌 0) — 머지 커밋 `a80259f8c`. 들어온 것은 PR 786 의 7파일이다.
- 연번: `node scripts/check-docs-report-serial.mjs` 는 `OK — docs/report 764건 중 중복 연번 0`, `--next-serial` 은 `0769` 를 줬다(main 의 0767 · 이 PR 의 0768 과 겹침 0). 이 문서가 그 번호다.
- 0768 은 머리 줄 · 정정 한 문단 · **무엇을** · **사용자 영향** 을 뺀 뒤의 값으로 고쳤고, 유입 표식을 떼어 이 문서로 옮겼다. §1 ~ §6 의 측정 기록은 처음 넣을 때의 것이라 그대로 뒀다.

### 4. 게이트

전부 rc 0 이고, 이 문서의 첫 커밋보다 먼저 끝났다. 목록 · 소식은 게이트를 돌리기 전에 지금 값으로 고쳐 둔 트리다.

- `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` · 같은 것 `-p wie_featurephone` · `cargo +beta clippy --all -- -D warnings` · `RUST_MIN_STACK=4194304 cargo test --all`(결과 줄 89 · 1224 통과 · 0 실패 · 1 건너뜀) — `build-slot run` 1회.
- `node scripts/player-data.mjs --selftest`(127 rules) · `npm run audit`(AUDIT PASSED) · `node scripts/check-engine-contract.mjs`(148 pass · 0 violation · 새로 지은 wasm 으로) · `node scripts/check-worklog-json.mjs`(OK) · `node scripts/content-key.mjs --selftest`(12 fixtures) · `node scripts/content-key.mjs check`(위 §1 — 로컬에서만 돈다).
- PR 의 beta 다리는 빈 통과라, beta lint 는 위의 로컬 줄이 유일한 근거다.

### 5. 하지 않은 것

- 게임 파일: 고치기 · 다시 묶기 · 잠금 해제 · 코퍼스에 넣기 · 묶음 밖(임시 디렉터리 포함)에 풀기 · 다른 사람에게 넘기기 0. 이 회차가 묶음에서 읽은 것은 두 판의 `verify.json` 한 칸(`captures`) · 캡처 여덟 장 · 행 초안 둘이고, `content-key.mjs` 가 지문을 내려고 `game.bin` 을 그 자리에서 읽었다. `5cb2f7a4c1b7` 의 묶음은 열지 않았다.
- `007f618e1cbf` 행은 그대로 둔다(검수 F2 — 셸의 시험이 `zip:` 지문만 전제하는 것은 otterpebble 쪽 티켓이 고친다 · 이 PR 에서 한 일 0).
- 앱(otterpebble)의 `lib/compat.json` · 상태 기록 도구(`intake-status-set`) · 커밋된 `generatedAt` 무접촉. 머지 0.
- 제안 0 — 판정 도구가 깨진 화면을 `playable` 로 내는 것(검수 F5)은 검수 회신이 이미 후속으로 적었고, 화면 수정은 위의 rootcause 티켓이 맡았다.

### 6. 게임 파일명 유입

- `node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 5파일의 본문 전체 · 커밋 뒤에 쟀다): 유입 1098건(BOUNDED 1098회 / 352쌍) · 판단 필요 60회 / 18쌍(SUFFIX-ATTACHED) · PREFIX-EMBEDDED 4회 / 4쌍. 0768 때와 같은 수다 — 뺀 행의 이름은 도구의 목록에 없었고(그 파일은 코퍼스에 없다), 이 회차가 더한 줄에 걸린 것은 세 바구니 모두 0이다.
- 같은 도구를 두 회차 기록(0768 · 0769)과 이용자 소식 파일 세 경로에만 돌리면 세 바구니 모두 0회 / 0쌍이다. 1098회는 전부 `compat.json`(목록이 싣는 이름)과 `scripts/player-data.mjs` 의 손 표에 있다. 이 문서 · 소식 · 커밋 제목 · PR 본문에는 게임 이름을 적지 않았다.

<!-- corpus-name-inflow v1 subjects=5 tree=6b7b61f53aa38e82 B=1098/352 P=4/4 S=60/18 -->
