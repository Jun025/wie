## [2026-12-06] SKT `Graphics2D.drawImage` — 크기가 0 이하면 예외 대신 그리지 않고 돌아간다: 게임이 «빈 영역» 을 음수 크기로 넘기는 두 자리를 재고 고쳤다 · 전투 장면에서 게임 스레드가 죽던 SKT 한 행을 «할 수 있어요» 로 되올린다 (wie-skt-graphics2d-drawimage-negative-size-battle-thread-death-2f5246006bd8-r2)

**무엇을**: `com.skt.m.Graphics2D.drawImage` 가 원본 너비 · 높이가 음수일 때 `IllegalArgumentException` 을 던지던 것을, 0 이하이면 그리지 않고 돌아가게 고쳤다(null 그림 · 잘못된 mode 검사는 그대로 · `invertRect` 는 건드리지 않았다). 단위 시험 한 건을 더했다. 0669 가 «제한 있음» 으로 내린 SKT 한 행(`2f5246006bd8`)을 수정본의 census 로 다시 재서 `import-rows` 로 되올렸다.

**왜**: 그 판은 전투 장면에서 게임 스레드가 죽어 화면이 멈췄다(0669 §4.1). 앞 회차(티켓 `…-2f5246006bd8` · 회신만 남기고 고치지 않았다)가 음수의 출처를 쟀고, 총괄이 그 권고를 채택해 이 회차를 냈다. 아래 §1 ~ §3 은 그 실측이고 §4 부터가 이 회차다.

**사용자 영향**: 지원 게임 목록에서 SKT 게임 한 행이 «제한 있음» 에서 «할 수 있어요» 로 돌아온다. 전투에 들어가도 화면이 멈추지 않는다. SKT 의 다른 81행은 목록에서 달라지지 않는다.

- 측정 재료(git 밖 · 게임 제목과 프레임이 있다): `game_lab/reports-2026-12-06-skt-g2d-negative-2f5246006bd8/`(앞 회차 — 죽는 실행의 로그 · 진단본 실행 · 게임과 KEmulator 의 `javap`) · `game_lab/reports-2026-12-06-skt-g2d-fix-73e1b7b5/`(이 회차 — census `out/` · 덧붙인 600초 둘 · frame-parity · smoke). 판은 sha12 로만 적는다.

### 1. 음수 크기는 두 자리에서 나온다(앞 회차 실측 · main `608e01f9c` 의 release `wie_validate` · `WIE_AOT=off` · 화면 240×320)

| | 죽기 직전의 인자 | 스택 |
|---|---|---|
| 자리 1 — 지도 배경의 «더러워진 영역» 되그리기 | `tx=162 ty=162 sx=162 sy=162 sw=-162 sh=-162 mode=0` | `drawImage ← g.a(Graphics,Image,…) ← d.a(Graphics) ← f.b ← f.d ← f.run` |
| 자리 2 — 글자 그리기의 XOR 바탕 띠(0669 의 스택) | `tx=136 ty=3 sx=0 sy=0 sw=-3 sh=12 mode=3` · translate `(39,79)` · clip `(91,79,81,58)` | `drawImage ← g.c ← g.a(Graphics,char[],…) ← g.b(Graphics,String,…) ← f.c ← f.b` |

- 자리 1 은 레시피 키 실행에서 시작 150초에 나왔다. 직전 140ms 간격의 같은 호출은 전부 양수 크기이고 이 한 프레임만 음수다.
- 자리 2 는 음수 크기에서 translate · clip 을 찍고 그리지 않고 돌아가는 진단용 빌드(커밋하지 않았다)의 600초 두 번에서 6줄 · 82줄 나왔다. `sh` 는 12 로 고정이고 `sw` 는 −2 ~ −8 이다.

### 2. 두 자리 다 게임 자신의 영역 계산이다

게임 클래스의 `javap -p -c` 로 읽었다. 오프셋은 각 메서드의 Code 오프셋이다.

- **자리 1** `d.a(Graphics)` 0 ~ 30: 되그릴 영역을 `(min x, min y, max x − min x, max y − min y)` 로 넘긴다. 33 ~ 50: 넘긴 뒤 `min = (보기 너비, 보기 높이)` · `max = (0, 0)` 으로 되돌린다 — 이것이 «더러워진 영역 없음» 이다. 그리는 쪽이 한 프레임 동안 영역을 넓히지 않으면(`d.b(IIII)`) 다음 되그리기가 `(162, 162, 그림, 162, 162, −162, −162)` 가 된다. 되그리기는 조건 없이 불린다(`f.b(Graphics)` 627 · 792). 보기 크기 162 는 `min(18 × 9, 화면)` 이고(`f.b(boolean)` 86 ~ 125), translate `(39,79)` 는 `(화면 − 162) / 2` 다.
- **자리 2** `g.a(Graphics,char[],…)` 42 ~ 125: `left = max(clipX, x)` · `right = min(clipX + clipWidth, x + 글자열 폭)` 을 구해 `right − left` 를 너비로 넘긴다. 글자열이 클립 오른쪽 밖에 있으면 음수다. 실측값으로 맞춰 봤다 — clip `(91,79,81,58)` · translate 39 → `clipX = 52` · 오른쪽 끝 133 · 글자 `x = 136` → `133 − 136 = −3`. 글자 폭은 상수(한글 음절 10 · 그 밖 6)이고 그 clip 은 게임이 제 화면 갱신 영역으로 넣은 것이다.
- wie 가 틀리게 준 값은 이 길에 없다. 두 자리 다 «교집합이 비었다» 를 `right − left < 0` 으로 넘긴다.

### 3. 기준 출처(KEmulator)도 그 자리에서 죽는다 — 그래서 근거는 게임 쪽이다

`game_lab/vendor_sdk/` 의 KEmulator `com.skt.m.Graphics2D.drawImage` 에는 음수 검사가 없다. 대상이 화면 밖이면 조용히 돌아가는 검사(195 ~ 294)만 있고, 두 자리는 대상이 화면 안이라 거기에 걸리지 않는다.

| | 화면 밖 검사 | 그 뒤 |
|---|---|---|
| 자리 1 | x: 39 · 201 ≤ 240 / y: 79 · 241 ≤ 320 → 통과 | `new int[26244]` 은 된다 → mode 0 의 `Image.createImage(src, 162, 162, −162, −162, 0)` 가 `new BufferedImage(−162, −162, …)`(또는 SWT `Image.init`)에서 `IllegalArgumentException` |
| 자리 2 | x: 172 · 175 ≤ 240 / y: 94 · 82 ≤ 320 → 통과 | `new int[−36]` 에서 `NegativeArraySizeException` |

호스트 예외 둘은 이 Mac 의 JDK 로 던져 봤다. KEmulator 를 띄워 이 게임을 돌린 것은 아니다.

처분의 근거는 넷이다.

- 자리 1 의 되그리기는 매 프레임 조건 없이 불리고 «없음» 상태가 곧 음수 크기다. 실기가 예외를 던졌다면 이 판은 전투에서 늘 죽는다. 게임은 이 예외를 잡지 않는다.
- wie 의 예외 검사는 upstream 커밋 `99d7596e3`(2026-07-18 · SKT 호환 표면 일괄)이 넣었다. 단말 문서나 측정에서 온 것이 아니다.
- wie 의 이웃 그리기 API 는 이미 음수 크기에서 그리지 않고 돌아간다 — MIDP `fillRect` · `drawRect` · `fillRoundRect` · `drawRoundRect` · `fillArc` · `drawArc` · `drawRGB`, `XDisplay.copyLCD`.
- 진단용 빌드로 `Graphics2D.drawImage` 를 참조하는 다른 SKT 25판을 키 넣은 30초씩 돌렸다. 음수 크기 호출은 전부 0회다.

해시 · AID 로 고르는 분기가 아닌 SKT 공용 구현이라 `docs/contracts/runtime-adjustments.tsv` 에 올릴 행이 없다.

### 4. 고친 것

`wie-skvm/src/classes/com/skt/m/graphics_2d.rs` 의 `draw_image`: `sw < 0 || sh < 0` 예외와 `sw == 0 || sh == 0` 의 돌아감을 `sw <= 0 || sh <= 0` 의 돌아감 하나로 합쳤다. null 그림(`NullPointerException`) · 잘못된 mode(`IllegalArgumentException`)는 그 앞에서 그대로 던진다.

시험 `graphics_2d_draw_image_with_a_negative_size_draws_nothing`: 네 mode × 크기 세 조(`(−1, 1)` · `(1, −1)` · `(−2, −1)`)로 불러 예외가 없고 대상 픽셀이 그대로인지 본다. 옛 검사를 되돌려 놓으면 red(`JavaException(…IllegalArgumentException)`), 수정에서 green 이다(main `a06dc1265` 위에서 둘 다 돌렸다).

### 5. 수정본으로 이 판을 다시 쟀다

- **바이너리**: 커밋 `73e1b7b57` 의 release `wie_validate`(sha256 앞 12자 `4653fda2ed1a`) · 인터프리터(`WIE_AOT=off`).
- **census**: `bash scripts/census-drive.sh --only probe` → `--only long --titles`(레시피 `game_lab/recipes-long/2f5246006bd8.keys` — 전투 지도까지 가는 키. 이 회차에 `recipes-progress/` 의 것을 그대로 옮겨 두었다 · git 밖).

  | | 결과 |
  |---|---|
  | probe A(키 27개 · 30초) · B(키 없음 · 30초) | 둘 다 PASS · 죽은 스레드 0 |
  | L(레시피 + 기본 순환 · 600초) | 600.0초를 채움 · 죽은 스레드 0 · 그린 화면 3,867장 · 끝의 같은 화면 0걸음 · load1 10 |
  | L 의 20초 간격 프레임 29장 | 29장이 전부 다르다 · 끝 다섯 장도 서로 다르다 |

  200초 프레임은 전투 중이고(전투 시계 01:04) 580초 프레임도 전투 중이다(07:23 · 적 여섯). 0669 의 죽은 실행은 그린 화면 775장에 끝 634걸음이 같은 화면이었다.
- **덧붙인 600초 둘**(같은 바이너리 · 한 임대에 나란히): 레시피 키에 `drawImage` 디버그 줄을 켠 실행 · 기본 키 순환. 둘 다 600초를 채웠고 죽은 스레드 0 이다. 다만 둘 다 200초 무렵부터 메뉴(환경 설정 · 조합 화면)에 있어서 전투에 머문 실행이 아니다 — 프레임은 키를 따라 바뀌지만(서로 다른 것 15장 · 13장) 끝 다섯 장에 같은 것이 있다. 디버그 줄을 켠 쪽은 `drawImage` 68,116회 가운데 음수 크기 2회(mode 3 · `sw < 0`)가 예외 없이 지나갔다.
- 전투에 머문 수정본 600초는 census 의 한 번이다. 앞 회차의 진단용 빌드(음수에서 돌아가는 동작은 수정본과 같다)는 기본 순환으로 580초까지 전투가 이어졌다.

### 6. 다른 SKT 행 — frame-parity · smoke

- **frame-parity**(`scripts/frame-parity.mjs` · A = main `a06dc1265` 의 release 빌드(sha256 앞 12자 `2c3df161945e`) · B = 수정본 · `game_lab/working/skt` + `broken/skt` 의 82판 전부 · 판마다 A · A · B 를 같은 순간에 · 첫 12프레임 · `--retry 2` · `WIE_AOT=off`):

  ```
  | skt | 82 | same 81 | subset 1 | alike 0 | mismatch 0 | nopaint 0 | error 0 |
  FRAME_PARITY titles=82 compared=82 mismatch=0 error=0 settled_on_a_retry=5
  ```

  첫 스윕은 same 80 · subset 1 · alike 1 이었다. alike 한 판(`a0436eb1ddbb`)은 A 의 두 실행이 3번째 프레임에서 서로 갈리는 판이고(시간으로 움직이는 화면) `Graphics2D` 를 참조하지 않는다. `--recheck --retry 4` 에서 B 가 A 의 한 실행과 12프레임 전부 같아 same 으로 끝났다. 수정본이 main 이 그리지 않은 프레임을 그린 판은 없다.
- **smoke**(`WORKING_DIR=game_lab/working PLATFORM_FILTER=skt bash scripts/smoke_gate.sh` · 수정본의 debug 빌드 · 커밋된 기준선):

  ```
  == ran 50 titles: 50 PASS / 0 FAIL ==
  == smoke_gate: checked 50 baseline titles, 0 absent, 0 regressions ==
  OK: no regressions vs baseline.
  ```

- ⇒ 다른 SKT 행의 프레임 · 판정 변화 0. frame-parity 가 보는 것은 첫 12프레임이고 smoke 는 15초의 켜짐 + 그리기다 — 그 뒤의 장면은 이 둘이 보지 않는다(§3 의 30초 키 실행 25판 · 음수 호출 0회가 그 옆의 근거다).

### 7. 지원 현황 — 바뀐 행 1

```
import-rows: 1 rows read · 1 changed (2f5246006bd8=playable) -> docs/player-data/compat.json
compat-revert: OK — 브랜치가 main 을 받은 적이 없다 · 착지 기준 바뀐 행 1
```

`status` limited → playable · `longplay` no → ok · 안내 한 줄(«플레이 도중에 게임이 멈추거나 꺼질 수 있어요.») 삭제. 손으로 고친 칸은 없다. `node scripts/player-data.mjs` 는 OK(429행 · playable 425 · limited 2 · not-yet 2).

- 「업데이트 소식」: `docs/player-updates/2026-12-06-one-skt-game-battle-no-longer-stops.json`.
- worklog: `docs/worklog/2026-12-06-skt-graphics2d-drawimage-nonpositive-size-draws-nothing.json` — `adoptedProposals` 에 `2026-12-03-rustjava-0-7-post-land-600s-long-run-steps-1-3#p0`. 새 제안은 없다.

### 게이트

- `cargo fmt --all -- --check` rc=0 · `cargo clippy --all -- -D warnings` rc=0 · wasm32 clippy 두 줄 rc=0 · `cargo +beta clippy --all -- -D warnings` rc=0 · `RUST_MIN_STACK=4194304 cargo test --all` rc=0(실패 0).
- 엔진 러너: `draw_j2me.jar` · `helloworld_ktf.zip` · `helloworld_lgt.zip` PASS · `keydraw_ktf.zip` · `keydraw_lgt.zip` `--inject --expect-last-frame` PASS rc=0(paints 79 · 55) · `text_j2me.jar` PASS.
- `node scripts/player-data.mjs` OK · `node scripts/check-worklog-json.mjs` OK · `node scripts/check-compat-revert.mjs` OK.

### 한계

- 실기 · 단말 문서는 없다. «실기는 음수 크기를 조용히 넘겼다» 는 이 게임이 실기에서 돌았다는 전제에서 나온 추론이다.
- 자리 1 이 왜 그 프레임에만 «없음» 이 되는지(어느 그리기가 빠졌는지)는 끝까지 따라가지 않았다. 수정본 실행에서 자리 1 이 다시 나왔는지도 세지 못했다(디버그 줄을 켠 실행은 메뉴에 있었다).
- 전투에 머문 수정본 600초는 한 번이다.
- `invertRect` 에도 같은 내력의 검사가 있다. 그것을 부르는 판을 본 적이 없어 그대로 두었다.
- 이 행의 `progress` 축(stuck)은 다시 재지 않았다. `status` 밖의 축이다.
- 게임 파일 · 코퍼스는 고치지 않았다. 재는 동안 census 에 넘긴 것은 코퍼스 파일을 가리키는 심링크 하나다.
- 게임 파일명 유입: BOUNDED 1,066회 / 330쌍 · 판단 필요 56회 / 17쌍(SUFFIX-ATTACHED) — `node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더하거나 고친 5파일. 전부 `docs/player-data/compat.json` 한 파일의 것이다(지원 현황은 제목을 싣는 파일이고 도구는 고친 파일을 통째로 읽는다 — 이 회차가 고친 것은 한 행의 세 칸이며 제목 칸은 건드리지 않았다). 나머지 네 파일만 넣어 돌리면 BOUNDED 0 · SUFFIX-ATTACHED 0 이다.

<!-- corpus-name-inflow v1 subjects=5 tree=2422a5893de1011c B=1066/330 P=0/0 S=56/17 -->
