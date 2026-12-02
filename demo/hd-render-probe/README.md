# 화질 시험 — 렌더 배율(`Otterpebble-Render-Scale`)의 꺼짐/켜짐 대조 데모

한 화면짜리 MIDlet 이다. 글자(기본 · 굵게 · 크게 · 작게 — 각각 글꼴이 알려 준 폭 · 높이의 상자 안에) ·
원 · 고리 · 부채꼴 · 둥근 사각형(채움 · 테두리) · 선 · 삼각형 · 이미지 셋(`@<k>x` 짝이 있는 것 · 없는 것 ·
화면 밖 이미지를 거친 글자)을 한 번씩 그린다. 좌표는 전부 240×320 기준이고 배율과 무관하다.

`build.sh` 가 같은 클래스로 jar 넷을 만든다 — manifest 한 줄만 다르다.

| jar | manifest | 엔진이 내는 화면 |
|---|---|---|
| `out/hd-render-probe.jar` | 키 없음 | 240×320 — 다른 모든 게임과 같은 길 |
| `out/hd-render-probe@2x.jar` | `Otterpebble-Render-Scale: 2` | 480×640 |
| `out/hd-render-probe@3x.jar` | `Otterpebble-Render-Scale: 3` | 720×960 |
| `out/hd-render-probe@4x.jar` | `Otterpebble-Render-Scale: 4` | 960×1280 |

보는 법: `cargo run -q -p wie_cli --bin wie_validate -- --timeout 4 --screenshot /tmp/probe.png demo/hd-render-probe/out/hd-render-probe@3x.jar`.
아무 키나 누르면 같은 화면을 쉬지 않고 다시 그리며 100장마다 `HDPROBE paints=100 paint_ms=…` 를 찍는다 — 비용을 잴 때 쓴다
(잰 값 · 재는 법: `docs/report/` 의 이 티켓 회차 문서).

## 게임 쪽 적용 안내

엔진 쪽 정본은 `wie-j2me/src/lib.rs` 머리(동작 · 한계) · `wie_backend::canvas::ScaledFont`(글꼴 표) ·
`docs/contracts/featurephone-engine-contract.json` 의 `renderScale` · `renderScaleNote` 다. 아래는 게임이 할 일만.

1. **manifest 에 한 줄**: `Otterpebble-Render-Scale: 3`. 철자 · 대소문자 그대로, 값은 `2` `3` `4` 중 하나(다른 값 · 없는 줄 = 꺼짐).
   권장은 **3** — 글자가 줄 높이 12 안에 논리 10⅔px 로 또렷하게 들어간다(4 는 12px 로 더 크지만 화면 한 장의 값이 약 1.7배 ·
   늘어나는 메모리가 약 1.9배다 · 2 는 기본 글자가 논리 8px 로 줄어 배치를 다시 짜야 한다).
2. **좌표는 고치지 않는다.** `getWidth()` · `getHeight()` · `setClip` · `translate` · 도형 · `drawImage` 좌표 전부 240×320 그대로다.
   `Font.getDefaultFont().getHeight()` 도 12 그대로다.
3. **글자 폭은 재서 쓴다.** 켜지면 기본 글자가 종전(한글 13⅓px)보다 좁다(k=3: 한글 11 · 영문 숫자 6 / k=4: 12 · 6).
   `stringWidth` · `charWidth` 는 그려지는 폭을 정수로 정확히 돌려주므로(문자열 폭 = 글자 폭의 합) 가운데 · 오른쪽 맞춤은 그 값으로 하면 된다.
   «한글 한 자 = 13» 같은 상수로 자리를 잡은 곳만 고친다.
4. **큰 글자 · 굵은 글자는 글꼴로.** `Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_LARGE)` = 논리 16px · 줄 높이 16,
   `Font.STYLE_BOLD` = 반 칸 굵게(폭은 같다). 켜졌는지는 `getAppProperty("Otterpebble-Render-Scale") != null`, 또는
   `Font.getFont(0, 0, Font.SIZE_LARGE).getHeight() != Font.getDefaultFont().getHeight()`(꺼진 엔진 · 옛 엔진에서는 같다)로 안다.
5. **이미지**: 그대로 두면 k 배 최근접으로 커진다(지금 보이는 것과 같은 모양). 또렷하게 하려면 같은 그림을 k 배 화소로 그린
   `이름@3x.png` 를 `이름.png` 옆에 함께 싣는다(가로 · 세로가 k 의 배수 · 코드는 `Image.createImage("/이름.png")` 그대로 ·
   `getWidth()` 는 논리 크기). 빌드 때 그리는 그림(`art/*.java`)은 크기 인자만 k 배로 한 번 더 쓰면 된다 — `art/ProbeArt.java` 가 그 예다.

하지 말 것:

- **같은 글자를 1px 옆에 한 번 더 그려 굵게 만들기**(`Arcade.bold`) — 켜지면 1px 이 k 화소라 획이 둘로 갈라져 보인다. `STYLE_BOLD` 를 쓴다.
- **글자를 `getRGB` 로 읽어 직접 키우기**(`Arcade.big`) — 동작은 하지만(읽은 값은 블록 평균) 논리 화소 단위로 각진 종전 모양 그대로다. `SIZE_LARGE` 를 쓴다.
- **`createRGBImage` · 바이트에서 푼 이미지에 글자를 그려 두기** — 그 이미지는 1배라 글자가 종전 크기 · 종전 화질로 그려진다. 글자는 화면이나 `createImage(w, h)` 에 그린다.
- **배율 값으로 좌표를 곱하기** — 엔진이 이미 곱한다.
- **상용 게임 jar 에 이 줄을 넣기** — 받은 파일은 고치지 않는다(`CLAUDE.md` «게임 파일 무수정 원칙»).
