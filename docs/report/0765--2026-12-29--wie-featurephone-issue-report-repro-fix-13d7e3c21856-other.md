## [2026-12-29] 이용자 신고 한 건(`13d7e3c21856` · 다른 문제)을 다시 만들고 고쳤다 — WIPI 자바 판이 소프트키를 `getGameAction` 으로 물으면 엔진이 키를 그대로 돌려줘 게임 메뉴 · 일시정지가 열리지 않던 것 (wie-featurephone-issue-report-repro-fix-13d7e3c21856-other)

**무엇을**: `org.kwis.msp.lcdui.Display.getGameAction` 이 왼쪽 소프트키(-6)에 90, 오른쪽 소프트키(-7)에 91 을 답한다(종전: 받은 키를 그대로 — -6 · -7). 같은 파일의 역함수 `getKeyCode` 가 이미 갖고 있던 두 행이고, upstream 이 2026-12-04 에 넣은 두 줄(`5175dada9` «Map WIPI soft keys to their game actions»)과 같은 변경이다 — 우리의 마지막 upstream 동기화(2026-11-23)보다 뒤라 여기에는 없었다. 계약 `gameActionTables.wipi.extra` 에 두 행을 올렸다.

**왜**: 발권 `wie-featurephone-issue-report-repro-fix-13d7e3c21856-other`(`bin/fp-report-autopilot --issue` · 묶음 1개 · 신고 1건). 계약 = `~/orchestrator/planning/featurephone-issue-report-autopilot-v1.md` §4.4 ~ §4.6.

**사용자 영향**: 음수 키를 전부 `getGameAction` 에 넣어 읽는 KTF · LGT 자바 판에서 소프트키가 듣는다 — 신고된 판은 들판에서 왼쪽 소프트키로 게임 메뉴가, 오른쪽 소프트키로 일시정지가 열린다. 같은 방식의 다른 14판에서도 화면 아래에 적힌 소프트키 조작(메뉴 · 뒤로 · 확인 · 건설 · 시스템)이 된다(§4). 키를 직접 비교하는 판 · SKT · J2ME · 네이티브 판은 그대로다.

### 1. 묶음 판정

| 묶음(게임 sha12 · 유형) | 신고 | 다시 만듦 | 쪽 | 처분 |
|---|---|---|---|---|
| `13d7e3c21856` · other | 1 | yes | engine | 고침(§3) |

파일 판정은 `match=exact`(코퍼스에 같은 sha256) · `lock=none` · `compat=playable` · `pin_delta=report-older` 였다. 묶음에 화면 사진과 진행 상태(파일 3개)가 있어 그 상태에서 시작했다 — 처음 메뉴가 이어하기에 놓이고 슬롯 1 에서 이용자의 사진과 같은 종류의 들판 화면으로 들어간다(다른 맵이다 — 16×16 격자에서 가장 가까운 화면이 56칸 떨어져 있다). 실행은 전부 release `wie_validate` · `WIE_AOT=off` · `--emulated-clock` · `build-slot` 임대다. 재현에 앞서 이 트리의 바이너리를 `6852b0b0d` 로 다시 지었다(있던 것은 2026-12-26 빌드).

다시 만든 길: 셸 키패드에는 엔진이 받는 키가 전부 있다(소프트키 둘 · 통화 · 종료 · 지우기 · ＊ · ＃). 들판에서 후보 키 일곱을 하나씩 눌렀다 — 왼쪽 · 오른쪽 소프트키 · 지우기 · 0 · 통화는 마지막 화면이 전부 같은 해시였고(아무 일도 없음), ＊ 는 키 전 화면과 같은 화소로 끝났고, ＃ 만 맵 정보 창을 열었다. 이 판의 처음 메뉴에 있는 조작방법 쪽은 «좌상단키 = 게임메뉴 · 우상단키 = PAUSE» 라고 적는다. 그 두 키가 듣지 않는 것이 신고된 문제다.

### 2. 원인

`RUST_LOG=wie_wipi_java=debug` 로 키가 들어가는 자리를 봤다. 이 판은 `Card.keyNotify` 로 받은 키가 음수이면 `Display.getGameAction(key)` 를 부르고(확인 키 -5 · 왼쪽 소프트키 -6 둘 다 불렀다), 양수(＃ = 35)는 부르지 않는다. 엔진의 `getGameAction` 은 방향 넷 · 확인 · 지우기(99)만 게임 액션으로 바꾸고 나머지는 받은 키를 돌려줬다. 바로 아래 `getKeyCode` 는 90 → -6 · 91 → -7 을 알고 있었다 — 두 표가 서로의 역이 아니었다. 이 판은 90 과 91 을 기다린다.

`docs/report/0027` 이 이 표를 계약에 잠그며 «미매칭은 key 를 돌려준다(KTF 관례)» 를 의도로 적었다. 그 관례는 그대로다(통화 · 숫자 · ＊ · ＃ 는 여전히 받은 키가 돌아간다). 소프트키 두 행만 게임 액션을 갖는다 — KTF 판 13 도 이 두 값에 반응한다는 것을 §4 가 보인다.

### 3. 고친 것

- **`wie-wipi-java/src/classes/org/kwis/msp/lcdui/display.rs`**: `get_game_action` 에 `LEFT_SOFT_KEY => 90` · `RIGHT_SOFT_KEY => 91`. 두 줄이다.
- **`docs/contracts/featurephone-engine-contract.json`**: `gameActionTables.wipi.extra` 에 두 행 · `gameActionTablesNote` 의 «WIPI 만 갖는 행» 문장. `check-engine-contract.mjs` §4d 가 표와 계약을 대조한다(148 pass · 0 violation).
- `getKeyCode` 가 가진 나머지 행(92 ↔ -8 · 96 · 97 ↔ 옆 음량 키 · 98 ↔ -15)은 넣지 않았다 — 셸의 키 어휘(`keyVocabulary`)에 그 키가 없어 이용자가 누를 길이 없고, 그 값을 기다리는 판을 재지 못했다.
- 한 판 전용 행이 아니다(해시 · 이름으로 고르는 표 0 · 장부 `runtime-adjustments.tsv` 무변경 · 게임 파일 무접촉).

**회귀 시험** `wie-wipi-java` `test_get_game_action_is_the_inverse_of_get_key_code` — `getKeyCode` 가 이름 붙인 액션 가운데 호스트가 넣을 수 있는 키의 여덟(1 · 2 · 5 · 6 · 8 · 90 · 91 · 99)이 그 키에서 도로 나오고, 액션이 없는 키(통화 · ＃ · 5)는 그대로 돌아온다. 두 줄을 뺀 채로는 red 다:

```text
assertion `left == right` failed: key -6
  left: -6
 right: 90
test result: FAILED. 0 passed; 1 failed; 0 ignored; 0 measured; 93 filtered out
```

**키 대본** `docs/keys/lgt-13d7e3c21856-field-menu.keys` — 안내 → 로고 → 이어하기 → 슬롯 1 → 들판 → 왼쪽 소프트키. 슬롯 1 에 캐릭터가 있는 진행 상태가 있어야 한다(묶음이 가져온다 · 대본 머리에 적었다). `docs/keys/clock.tsv` 에 `emulated` 로 올렸다 — 진행 상태를 넣은 채 3/3 같은 화소(전 · 후 각각).

### 4. 전후

**⑴ 묶음의 절차** — `node scripts/report-repro.mjs run <묶음> --keys docs/keys/lgt-13d7e3c21856-field-menu.keys --emulated-clock`, 전은 `--bin <origin/main 6852b0b0d 로 지은 wie_validate>`:

| | 전 `origin/main` `6852b0b0d` | 후(이 브랜치) |
|---|---|---|
| 결과 | `PASS (deadline)` | `PASS (deadline)` |
| `paints` · 키 | 567 · 5/5 | 567 · 5/5 |
| `measured.last_frame_center_nonuniform_pct` | **62.6** | **54.5** |
| `measured.last_frame_nondominant_pct` | **67.3** | **77.7** |
| `last_frame_distinct_colors` | 195 | 171 |

마지막 화면 — 전: 들판 그대로다(이용자의 사진과 같은 꼴 · 메뉴 없음). 후: 화면 가운데에 STATUS 창이 떠 있다(캐릭터 · 레벨 · HP · MP · 마을 이름). 창의 단색 바탕이 가운데를 덮어 가운데 화소의 변화가 줄고, 화면 전체의 바탕(하늘색)이 아닌 화소는 는다. 오른쪽 소프트키는 같은 자리에서 PAUSE 상자를 띄우고, 메뉴에서 지우기는 들판으로 돌아간다(직접 봤다).

**⑵ 다른 판** — 코퍼스의 KTF · LGT 꾸러미 가운데 코드에 `getGameAction` 이라는 이름을 가진 것이 124파일(KTF 112 · LGT 12 · sha256 으로는 116판)이다. 그 전부에 대본 둘(`WAIT:10 OK:2 OK:2 OK:2 OK:2` 뒤에 `LSOFT:3` 또는 `RSOFT:3`)을 전 · 후 빌드로 돌려 마지막 화면을 견줬다(`scripts/key-replay-stability.mjs` · `--emulated-clock` · 동시 3 · phase 마다 `build-slot --long` 임대 · load1 6 ~ 44).

| | 왼쪽 소프트키 | 오른쪽 소프트키 |
|---|---|---|
| 전후 같은 화소 | 106 | 107 |
| 전후 다른 화소 | 10 | 9 |
| `PASS` · `UNMEASURED` | 115 · 1 (전후 같음) | 115 · 1 (전후 같음) |

갈린 16판(둘 다 갈린 것 3)을 빌드마다 세 번씩 다시 돌렸다 — 같은 빌드끼리는 전부 3/3 같은 화소다. 그 화면을 전후로 나란히 놓고 봤다:

| 판 | 키 | 전 → 후 |
|---|---|---|
| `2cbd63e4427a` KTF | 왼 · 오 | 난이도 고르기(아래에 «뒤로 · 확인») → 왼쪽은 메인 메뉴로 돌아가고 오른쪽은 게임이 시작된다 |
| `6c9f969f089f` KTF | 왼 · 오 | 지도(아래에 «건설 · 시스템») → 왼쪽은 건설 목록, 오른쪽은 시스템 목록이 열린다 |
| `c046d43d429b` LGT | 왼 | 아래에 «MENU» → 메뉴가 열린다 |
| `51011b242bb5` · `9e16cc54d0ab` · `ab601085dc04` KTF | 왼 | 게임 화면 → 게임 안 메뉴(계속하기 …)가 열린다 |
| `2d68eabc01fe` KTF | 왼 | 게임 화면 → 아래에 사용법 띠가 열린다 |
| `2fc792485d91` KTF | 왼 | 지도 화면 → 앞의 목록으로 돌아간다 |
| `d9afc4db742c` KTF | 왼 | 팀 고르기 → 둘째 칸이 비워진다 |
| `1793f87924d4` · `afa64c89eecc` KTF | 오 | 안내 상자(확인) → 상자가 닫힌다 |
| `3d2381657960` · `c654601e389f` KTF | 오 | 고르는 화면(아래에 «선택») → 다음 화면으로 간다 |
| `965eee81e442` KTF | 오 | 이야기 글 → 다음 쪽 |
| `4577b56082af` KTF | 오 | 이야기 장면 → 빈 화면(장면 사이). 10초 더 두면 전후가 같은 다음 장면에 있다 |
| `a10a1f02b41b` KTF | 왼 · 오 | 같은 제목 화면이고 깜빡이는 글의 위상만 다르다(`paints` 138 → 143). 5초 뒤에도 전후 같은 화면 |

나빠진 판은 없다 — 14판은 소프트키에 화면이 반응하게 됐고(아래에 이름표가 있는 판은 그 이름표대로다), 2판은 같은 장면에 머문다. 화소까지 같은 100판은 그 자리에서 소프트키를 `getGameAction` 으로 묻지 않는 판이다(다른 화면에서는 물을 수 있다 — 이 훑기는 부팅 뒤 확인 키 넷까지의 자리만 본다).

**긴 대본에서 더 본 판**(게이트② 검수가 쟀다 — 회신 `~/orchestrator/reports/wie-featurephone-issue-report-repro-fix-13d7e3c21856-other.review.md` §2 · §4 발견 3): 확인 키 여섯 뒤에 소프트키 · 방향 · 확인 · 지우기를 섞은 키 20개짜리 대본에서 `135d1291501f` · `89c214dbd15d` · `8cff5587290d` · `8d2828ab8a3f` · `bc94ba53677b` · `c16d6e6ab5c3` · `c7f543c73b91` · `d01275d61fa9` 8판이 소프트키에 새로 반응했고, 위 표가 같은 장면에 머문다고 적은 `4577b56082af` 도 오른쪽 소프트키로 대화가 넘어간다. 이 아홉은 검수가 본 것이고 이 문서의 훑기로 다시 재지는 않았다.

### 5. `recipe.expect`

```json
["measured.last_frame_center_nonuniform_pct < 58", "measured.last_frame_nondominant_pct > 72", "run.input_steps == 5", "run.stop != \"error\""]
```

앞 둘이 «가운데에 창이 떴다» 를 잡는다(전 62.6 · 67.3 = 거짓 / 후 54.5 · 77.7 = 참). `run.result == "PASS"` 는 전후가 같아 넣지 않았다. `recipe.clock` 은 `emulated` 다 — 같은 대본이 같은 화면에서 끝난다.

### 6. 게이트

- `cargo fmt --all -- --check` rc 0 · `cargo clippy --all -- -D warnings` rc 0 · wasm 두 줄 rc 0 · `cargo +beta clippy --all -- -D warnings` rc 0 · `RUST_MIN_STACK=4194304 cargo test --all` rc 0(결과 줄 89 · 1224 통과 · 0 실패 · 1 건너뜀).
- 엔진 러너: 픽스처 여섯(`draw_j2me.jar` · `helloworld_ktf.zip` · `helloworld_lgt.zip` · `keydraw_ktf.zip` · `keydraw_lgt.zip` · `text_j2me.jar`) `PASS` · rc 0.
- `check-engine-contract.mjs` 148 pass · `player-data.mjs` OK(233 updates).

### 7. 알아 둘 것

- 이 판의 처음 이야기에는 «# : SKIP» 이 떠 있는데, 새로 시작한 길에서 ＃ 를 한 번 눌러도 이야기가 이어졌다. 건너뛰기가 어떤 조건에서 듣는지는 재지 않았다(신고된 문제가 아니고, 들판에서 ＃ 는 맵 정보를 연다).
- `docs/player-updates/` 항목에는 화면에서 효과를 본 24판(신고된 판 + §4 의 14판 + 검수가 긴 대본에서 더 본 9판)을 올렸다.
- upstream 의 같은 커밋이 다음 동기화에서 들어오면 `display.rs` 에서 충돌이 한 곳 더 난다 — 두 줄 바로 위의 주석 두 줄이 우리 쪽에만 있어 3-way 가 갈린다. `git merge-tree` 로 센 `display.rs` 의 충돌 자리: `5175dada9` 와 병합하면 `origin/main` 11 → 이 브랜치 12, 지금의 `upstream/main`(`e5485b009`)과는 11 → 13 이다(늘어난 둘 가운데 하나가 이 주석 자리이고, 다른 하나는 시험 모듈에서 원래 나던 충돌이 우리가 더한 회귀 시험 때문에 둘로 갈린 것이다). 제품 두 줄은 양쪽이 같으니 주석 자리는 우리 쪽을 두면 풀린다.
- proposals 0.

### 8. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 6파일의 본문 전체): 유입 6건(BOUNDED · 6회 / 6쌍) · 판단 필요 0건(SUFFIX-ATTACHED) · PREFIX-EMBEDDED 1쌍.
6쌍은 전부 이 repo 의 `test_data/` 에 커밋된 자작 픽스처 이름이다(§6 의 러너 줄에 적은 여섯 · 코퍼스의 파일 이름과 겹친다).
판은 sha12 로만 적었고, 신고 글과 게임 이름은 옮기지 않았다.

<!-- corpus-name-inflow v1 subjects=6 tree=389361042a751383 B=6/6 P=5/1 S=0/0 -->
