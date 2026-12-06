## [2026-12-07] SKT `Graphics2D.invertRect` — 크기가 0 이하면 예외 대신 반전하지 않고 돌아간다 · `XDisplay.drawImageEx` 의 음수 크기 시험 · 「업데이트 소식」 한 문장을 잰 만큼으로 고쳤다 (wie-skt-graphics2d-invertrect-nonpositive-size-and-xce-forwarding-test)

**무엇을**: 셋이다. ⑴ `com.skt.m.Graphics2D.invertRect` 가 너비 · 높이가 음수일 때 `IllegalArgumentException` 을 던지던 것을, 0 이하이면 반전하지 않고 돌아가게 고쳤다(시험 1건). ⑵ `com.xce.lcdui.XDisplay.drawImageEx` 에 음수 크기 시험 1건을 더했다 — 구현은 그대로다. ⑶ 「업데이트 소식」 `2026-12-06-one-skt-game-battle-no-longer-stops.json` 의 «이제 전투가 끝까지 이어지고» 를 «이제 전투 중에 멈추지 않고» 로 고쳤다.

**왜**: PR #707(0679)의 검수가 남긴 발견 셋이다. `invertRect` 에는 `drawImage` 와 같은 내력의 검사가 남아 있었고, #707 의 변경은 `drawImageEx` 로도 닿는데 그 길의 시험이 없었고, 소식 문장은 잰 것(600초)보다 많이 말했다.

**사용자 영향**: 지원 게임 목록은 달라지지 않는다(`compat.json` 변경 0). 이번에 돌린 실행에서 `invertRect` 는 한 번도 불리지 않았으므로 화면이 달라진 판도 없다 — ⑴ 은 아직 본 적 없는 장면에서 게임 스레드가 죽는 길 하나를 미리 막은 것이다. 「업데이트 소식」의 한 문장이 바뀐다.

- 측정 재료(git 밖 · 게임 클래스의 `javap` 이 있다): `game_lab/reports-2026-12-07-skt-invertrect-65617292/`. 판은 sha12 로만 적는다.

### 1. `invertRect` — 잰 것

#### 1.1 기준 출처(KEmulator)는 이 자리에서 예외를 던진다 — `drawImage` 와 달리 일부러 넣은 검사다

`game_lab/vendor_sdk/` 의 KEmulator `com.skt.m.Graphics2D.invertRect`(`javap -p -c` · 오프셋은 Code 오프셋):

- 93 ~ 111: `width <= 0 || height <= 0` 이면 `IllegalArgumentException("Width and height must be greater than 0")`. 0 에서도 던진다.
- 112 ~ 231: `new int[width * height]` → 화면 그림의 `getRGB` → 색 반전 → `Image.createRGBImage(…, width, height, false)` → `drawImage`. 빈 영역을 나타낼 수 없는 구현이고, 검사는 그 앞에 서 있다.

`drawImage` 에는 이런 검사가 없었고 호스트 예외로 죽었다(0679 §3). 여기는 검사가 글자로 적혀 있다 — 이것이 «고치지 않는다» 쪽 근거다.

wie 는 이미 KEmulator 와 다르다: 0 에서는 그냥 돌아가고 음수에서만 던졌다. 그 검사는 `drawImage` 의 것과 같은 upstream 커밋 `99d7596e3`(2026-07-18 · SKT 호환 표면 일괄)이 넣었다(`git blame`).

#### 1.2 코퍼스에서 `invertRect` 를 부르는 판은 둘이고, 둘 다 제 클립 계산의 `right − left` 를 그대로 넘긴다

`game_lab/working` · `game_lab/broken` 의 꾸러미 464개의 클래스 상수 풀을 훑었다. `com/skt/m/Graphics2D` 를 참조하는 것은 38개(전부 SKT)이고 그 가운데 `invertRect` 를 참조하는 것은 둘이다. 둘 다 지원 현황의 «할 수 있어요» 행이다. 게임 클래스의 `javap -p -c` 로 읽었다.

**`c107462e5f8a`** — 스프라이트를 화면에 잘라 그리며 번쩍이게 하는 자리(클래스 `b`).

- `bv(Graphics,int,int)` 82 ~ 138: `left = max(0, x)` · `top = max(0, y)` · `right = min(x + 너비, 화면 너비)` · `bottom = min(y + 높이, 화면 높이)`. 140 ~ 155 에서 `setClip(left, top, right − left, bottom − top)`, 158 ~ 183 에서 플래그의 4 비트가 서 있으면 같은 네 값으로 `invertRect`, 그림을 그린 뒤 255 에서 한 번 더 부른다. 사이에 크기 검사는 없다.
- `x = (화면 너비 − 너비) / 2 − 위치 − 10 × (플래그 & 3)` 이다(23 ~ 55). 스프라이트가 화면과 겹치지 않으면 `right − left` 는 0 이하다.
- 부르는 곳 11군데의 플래그는 상수다: 0 이 아홉, 8 이 하나, 5 가 하나(`bl(Graphics)` 303 ~ 308 · 어떤 상태 비트가 선 대상에만). 4 비트가 선 것은 그 하나다.
- 같은 꼴의 `bx(Graphics,int,int,int,int,int)`(50 ~ 154 · 238)는 부르는 곳 10군데가 전부 플래그 0 이라 이 판에서는 반전까지 가지 않는다.

**`bf54c05e58a9`** — 두 자리.

- 글자 그리기의 바탕 띠(클래스 `c`): `a(Graphics,char[],…)` 42 ~ 127 은 `left = max(clipX, x)` · `right = min(clipX + clipWidth, x + 글자열 폭)` 을 구해 `b(Graphics, left, y, right − left, 12, ~색)` 을 부른다. 0679 §2 의 «자리 2» 와 명령어 순서가 같은 루틴이다(인자 하나가 더 있을 뿐이다 — 두 `javap` 을 나란히 놓고 봤다). 그 판에서는 이 `right − left` 가 실제로 음수로 나왔다(600초 두 번에 6줄 · 82줄).
- 그 `b(…)` 0 ~ 23 이 갈린다: 넘어온 값이 `0xFFFFFF` 이면 `invertRect(left, y, right − left, 12)`, 아니면 XOR `drawImage`(26 ~ 52 · #707 이 고친 길). 색으로는 `0xFF000000` 일 때다.
- 글자 루틴을 부르는 29군데의 색: 상수 `0xFFFFFF` 23(띠를 건너뛴다) · 상수 `0x494955` 4(XOR `drawImage` 로 간다) · 변수 2(값은 따라가지 않았다).
- 보기 영역 전체 반전(클래스 `d` `paint` 1058 ~ 1078): 크기는 `min(두 정적 값의 곱, 화면 너비 · 높이)` 다(896 ~ 929). 화면 배치에서 한 번 정해지는 값이고, 프레임마다 구하는 교집합이 아니다.

두 판 모두 `IllegalArgumentException` 을 형으로 잡는 곳이 없다(예외 표 전수: `Exception` · `IOException` · `InterruptedException` 등). 위 호출이 있는 메서드에서 그 자리를 덮는 예외 표도 없다(`d.paint` 의 표 둘은 다른 구간이다).

#### 1.3 돌려 보면 — 600초 세 번에 `invertRect` 호출 0회

main `cdb15aef0` 의 release `wie_validate`(sha256 앞 12자 `462d808de2d2`) · 인터프리터(`WIE_AOT=off`) · `invertRect` 의 디버그 줄을 켜고 · 한 임대에 셋을 나란히 · load1 14.

| 실행 | 키 | 결과 |
|---|---|---|
| `c107462e5f8a` | `recipes-progress` 의 키 + 기본 순환 | 600.0초(`stop=deadline`) · 그린 화면 5,003장 · `invertRect` 0회 |
| `c107462e5f8a` | 기본 순환만 | 600.0초 · 5,003장 · 0회 |
| `bf54c05e58a9` | `recipes-progress` 의 키 + 기본 순환 | 600.0초 · 4,215장 · 0회 |

- 디버그 줄이 실제로 나오는지는 따로 확인했다: 같은 설정의 40초 실행에서 `Graphics2D::drawImage` 줄이 3,981 · 93,734줄 나온다. 0회는 걸러진 것이 아니라 불리지 않은 것이다.
- 세 실행 다 죽은 스레드 줄 · `IllegalArgumentException` 줄 0.
- 결과 줄의 `UNMEASURED` 는 넣은 키 묶음이 600초보다 길어서다(전달 927/1,476 · 949/2,222 · 854/900) — 판에 대한 판정이 아니다.
- ⇒ 키를 정해 넣는 실행은 반전하는 장면에 닿지 않는다. 두 행의 `progress` 축이 `stuck` 인 것과 맞는다.

#### 1.4 판단 — `drawImage` 와 같이 고친다

- 게임 쪽 사실은 `drawImage` 때와 같은 꼴이다. `invertRect` 를 부르는 판 전부(둘)가 «교집합이 비었다» 를 `right − left` 로 넘기고, 그 가운데 하나는 #707 의 판에서 음수가 실제로 나온 바로 그 루틴이다.
- KEmulator 가 던진다는 것은 `drawImage` 때도 같았다(그때는 호스트 예외). #707 의 판은 그 KEmulator 동작으로는 전투에서 늘 죽으므로, 음수 크기에서 KEmulator 가 하는 일을 단말이 하던 일로 볼 수 없다는 것이 0679 의 결론이었다. `invertRect` 의 검사도 빈 영역을 못 만드는 구현 앞에 선 것으로 읽힌다(추론이다).
- wie 의 검사는 단말 문서가 아니라 upstream 일괄 커밋에서 왔고, 0 에서는 이미 KEmulator 와 다르게 돌아간다.
- 예외에 기대는 판이 없다 — 부르는 두 판 다 그 예외를 잡지 않는다. 던지면 얻는 것은 스레드 죽음(또는 넓은 `catch` 가 삼킨 프레임)뿐이다.
- **약한 곳**: `drawImage` 때는 음수 호출이 실행에서 나왔고 그 판이 그 자리에서 죽었다. 여기서는 호출 자체를 실행에서 못 봤다. 이 판단은 바이트코드에서만 나온 것이다. 그래서 이 변경은 커밋 하나로 따로 두었다(`656172924`) — 되돌리면 옛 검사로 돌아간다.

해시 · AID 로 고르는 분기가 아닌 SKT 공용 구현이라 `docs/contracts/runtime-adjustments.tsv` 에 올릴 행이 없다.

### 2. 고친 것

`wie-skvm/src/classes/com/skt/m/graphics_2d.rs` 의 `invert_rect`: `width < 0 || height < 0` 예외와 `width == 0 || height == 0` 의 돌아감을 `width <= 0 || height <= 0` 의 돌아감 하나로 합쳤다. `Graphics` 가 null 일 때의 `NullPointerException` 은 그 뒤에 그대로 있다. 다른 SKT 클래스의 검사(`captureLCD` · `createMaskableImage` · `SISImage` …)는 건드리지 않았다.

- 시험 `graphics_2d_invert_rect_with_a_non_positive_size_inverts_nothing`: 크기 다섯 조(`(0, 1)` · `(1, 0)` · `(−1, 1)` · `(1, −1)` · `(−2, −1)`)로 불러 예외가 없고 대상 픽셀이 그대로인지 본다.
- upstream 에서 온 시험 `graphics_2d_raster_modes_clip_and_pixel_operations_use_the_target_canvas` 의 끝에 있던 «음수 너비는 예외» 단언은 지웠다(주석으로 남겼다).
- 개악 둘 다 red:

  ```
  옛 검사 복원        → FAILED  called `Result::unwrap()` on an `Err` value: JavaException(ClassInstance(java/lang/IllegalArgumentException))
  `== 0` 만 돌아가게  → FAILED  assertion `left == right` failed  left: (237, 203, 169)  right: (18, 52, 86)
  ```

  둘째는 음수 크기가 부호 없는 수로 바뀌어 실제로 반전한 것이다.

### 3. `XDisplay.drawImageEx` — 시험만

`drawImageEx` 는 `Graphics2D.drawImage` 를 그대로 부른다(KEmulator 의 `XDisplay` 도 그렇게 넘긴다). 그래서 #707 의 «0 이하면 그리지 않는다» 가 xce 길에도 닿는다. 시험 `draw_image_ex_with_a_negative_size_draws_nothing`: 네 mode × 크기 세 조(`(−1, 1)` · `(1, −1)` · `(−2, −1)`)를 둘째 그림 null 로 불러 예외가 없고 대상 픽셀이 그대로인지 본다.

개악 둘 다 red(둘 다 `Graphics2D::draw_image` 쪽을 고쳐서):

```
옛 검사 복원        → FAILED  JavaException(ClassInstance(java/lang/IllegalArgumentException))
`== 0` 만 돌아가게  → FAILED  assertion `left == right` failed  left: (0, 0, 0)  right: (18, 52, 86)
```

### 4. 「업데이트 소식」 문장

`docs/player-updates/2026-12-06-one-skt-game-battle-no-longer-stops.json` 의 `summary_ko`: «이제 전투가 끝까지 이어지고» → «이제 전투 중에 멈추지 않고». 잰 것은 600초 실행에서 전투에 들어간 뒤 스레드가 살아 있었다는 것이고(0679 §5), 전투가 끝나는 데까지는 재지 않았다. 다른 칸은 그대로다. `node scripts/player-data.mjs` OK.

이 회차는 새 소식 파일을 더하지 않았다 — ⑴ 로 달라진 화면을 본 판이 없다.

### 5. 다른 SKT 행 — frame-parity · smoke

- **frame-parity**(`scripts/frame-parity.mjs` · A = main `cdb15aef0` 의 release 빌드(sha256 앞 12자 `462d808de2d2`) · B = 수정본(커밋 `656172924` 의 엔진 코드 · release · `ea57c7998ca8`) · `game_lab/working/skt` + `broken/skt` 의 82판 전부 · 판마다 A · A · B 를 같은 순간에 · 첫 12프레임 · `--retry 2` · `WIE_AOT=off`):

  ```
  | skt | 82 | 82 | 0 | 0 | 0 | 0 | 0 |
  FRAME_PARITY titles=82 compared=82 mismatch=0 error=0 settled_on_a_retry=1
  ```

  (열은 titles · same · subset · alike · mismatch · nopaint · error 다.) 첫 스윕은 same 78 · alike 4 였다. alike 네 판(`a0436eb1ddbb` · `3fa46bfa50d7` · `1f0d7e81336a` · `f6fe2adc8cce`)은 A 의 두 실행끼리도 갈리는 판이고 `invertRect` 를 참조하지 않는다(`Graphics2D` 를 참조하는 것은 `3fa46bfa50d7` 하나). `--recheck --retry 4` 에서 넷 다 same 으로 끝났다(셋은 첫 판 · `a0436eb1ddbb` 은 셋째 판). `invertRect` 를 부르는 두 판은 첫 스윕에서 same 이다.
- **smoke**(`WORKING_DIR=game_lab/working PLATFORM_FILTER=skt bash scripts/smoke_gate.sh` · 수정본의 debug 빌드 · 커밋된 기준선 · rc=0):

  ```
  == ran 50 titles: 50 PASS / 0 FAIL ==
  == smoke_gate: checked 50 baseline titles, 0 absent, 0 regressions ==
  OK: no regressions vs baseline.
  ```

- ⇒ SKT 행의 프레임 · 판정 변화 0. frame-parity 가 보는 것은 첫 12프레임이고 smoke 는 15초의 켜짐 + 그리기다 — `invertRect` 를 참조하는 판이 둘뿐이라 나머지 80판에는 이 변경이 닿을 길이 없다.
- `compat.json`: 변경 0(`node scripts/check-compat-revert.mjs` — «착지 기준 바뀐 행 0»).

### 게이트

- `cargo fmt --all -- --check` rc=0 · `cargo clippy --all -- -D warnings` rc=0 · wasm32 clippy 두 줄 rc=0 · `cargo +beta clippy --all -- -D warnings` rc=0 · `RUST_MIN_STACK=4194304 cargo test --all` rc=0(passed 1,173 · failed 0 · ignored 1 — main 의 1,171 에 시험 둘).
- 엔진 러너: `draw_j2me.jar` · `helloworld_ktf.zip` · `helloworld_lgt.zip` PASS · `keydraw_ktf.zip` · `keydraw_lgt.zip` `--inject --expect-last-frame` PASS rc=0(paints 79 · 55) · `text_j2me.jar` PASS.
- `node scripts/player-data.mjs` OK · `node scripts/check-compat-revert.mjs` OK.
- PR 의 beta 다리는 빈 통과라서 beta 린트는 위 로컬 실행이 유일한 그물이다.
- worklog 는 쓰지 않았다 — 새 제안도, 채택 · 거절할 제안도 없다.

### 한계

- 실기 · 단말 문서는 없다. `invertRect` 의 판단은 게임 바이트코드와 #707 의 선례에서 나온 추론이고, 기준 출처(KEmulator)의 글자로 적힌 검사와는 반대 방향이다(§1.1 · §1.4).
- `invertRect` 가 불리는 장면을 실행에서 보지 못했다(600초 세 번 · 0회). 그 실행들이 어느 화면까지 갔는지도 남기지 못했다 — 프레임 폴더를 만들지 않고 돌려 20초 간격 프레임이 저장되지 않았다.
- `c107462e5f8a` 의 스프라이트가 화면 밖으로 나가는 프레임이 실제로 있는지, `bf54c05e58a9` 의 글자 색 변수 둘이 `0xFF000000` 이 되는지는 따라가지 않았다.
- 예외 표는 형으로만 셌다. 넓은 `catch (Exception)` 이 위 호출 자리를 감싸는지는 메서드 한 겹(호출이 있는 메서드)까지만 봤다.
- 게임 파일 · 코퍼스는 고치지 않았다. 재는 동안 넘긴 것은 코퍼스 파일을 가리키는 심링크 둘이고, 클래스는 코퍼스 밖 스크래치에 풀었다.
- 게임 파일명 유입: BOUNDED 0회 / 0쌍 · 판단 필요 0회 / 0쌍(SUFFIX-ATTACHED) — `node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더하거나 고친 4파일.

<!-- corpus-name-inflow v1 subjects=4 tree=9ab539f2435ea2ad B=0/0 P=0/0 S=0/0 -->
