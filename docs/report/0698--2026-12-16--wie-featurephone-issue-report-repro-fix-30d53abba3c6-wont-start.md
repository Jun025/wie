## [2026-12-16] 이용자 신고 한 건(`30d53abba3c6` · 시작이 안 돼요)을 다시 만들고 고쳤다 — LG 단말 API(`mmpp.*`)를 J2ME 엔진에 넣었다 (wie-featurephone-issue-report-repro-fix-30d53abba3c6-wont-start)

**무엇을**: `wie-midp-vendor` 에 LG 단말의 고유 API 일곱 클래스를 넣었다 — `mmpp.media.{BackLight, Beep, LED, Vibration, MediaPlayer}` · `mmpp.phone.Phone` · `mmpp.microedition.lcdui.GraphicsX`. J2ME 호스트(`wie-j2me`)가 내주는 `Graphics` 는 이제 전부 `GraphicsX` 다(`Graphics.handsetClass` · `Graphics::for_image`).

**왜**: 발권 `wie-featurephone-issue-report-repro-fix-30d53abba3c6-wont-start`(`bin/fp-report-autopilot --issue` · 묶음 1개 · 신고 1건). 계약 = `~/orchestrator/planning/featurephone-issue-report-autopilot-v1.md` §4.4 ~ §4.6.

**사용자 영향**: LG 휴대폰용으로 만든 자바(J2ME) 게임이 시작된다. 종전에는 그런 판이 첫 틱에 `NoClassDefFoundError: mmpp/media/BackLight` 로 끝났다. 소리(MMF)가 나고, 화면을 어둡게 덮거나 서서히 밝히는 반투명 그리기가 보인다. SKT · KTF · LGT(WIPI) 판은 그대로다.

### 1. 묶음 판정

| 묶음(게임 sha12 · 유형) | 신고 | 다시 만듦 | 쪽 | 처분 |
|---|---|---|---|---|
| `30d53abba3c6` · wont-start | 1 | yes | engine | 고침(§2) |

신고가 싣고 온 파일은 묶음의 `game/` 에서 읽기만 했다(복사 · 코퍼스 편입 0). 실행은 전부 release `wie_validate` · `WIE_AOT=off` · 실행마다 `build-slot` 임대 하나다.

### 2. 원인

파일은 클래스 17개와 자원 77개(MMF 25 · PNG 5 …)가 든 맨 J2ME jar 다(manifest 는 `MIDP-1.0` · `CLDC-1.0`). 클래스의 상수 풀이 MIDP 밖에서 부르는 것은 `mmpp` 패키지 다섯 클래스 · 열한 메서드뿐이다:

| 클래스 | 부르는 것 |
|---|---|
| `mmpp/media/BackLight` | `on(I)V` — `startApp` 의 첫 명령 |
| `mmpp/phone/Phone` | `getProperty(String)` — 이름 `MIN` |
| `mmpp/media/Vibration` | `start(II)V` |
| `mmpp/media/MediaPlayer` | `<init>` · `setMediaSource([B)V` · `setPlayBackLoop(Z)V` · `isPlayBackLoop()Z` · `setVolumeLevel(String)V` · `start()V` · `stop()V` — 판의 클래스 하나가 이것을 잇는다 |
| `mmpp/microedition/lcdui/GraphicsX` | `setAlpha(I)V` — `paint` 가 받은 `Graphics` 를 `checkcast` 한 뒤 |

엔진의 J2ME 호스트에는 `mmpp` 패키지가 없었다(벤더 클래스는 Nokia 둘뿐). 그래서 첫 명령에서 끝났다 — 묶음이 싣고 온 오류 문구와 같다. 그리고 클래스를 넣는 것만으로는 모자란다: 이 판은 `paint` 의 인자를 `GraphicsX` 로 캐스트하므로, 호스트가 내주는 `Graphics` 가 `GraphicsX` 여야 한다.

**근거로 삼은 것**: 단말 문서는 저장소에 없다. 클래스 · 메서드 이름과 서술자는 ⑴ 이 판의 상수 풀 ⑵ 코퍼스 `vendor_sdk` 의 ez-i 에뮬레이터 jar 안 `mmpp` 패키지(`javap -p -c`)에서 왔다. 그 에뮬레이터도 `Canvas` 가 `paint` 에 넘기는 `Graphics` 를 언제나 `GraphicsX` 로 만든다 — 이 회차가 고른 길과 같다.

### 3. 고친 것

- **`wie-midp-vendor/src/classes/mmpp/`**(신규):
  - `BackLight` · `LED` · `Beep` — 호스트에 대응물이 없다. 값은 에뮬레이터의 것(`numColors` 1 · LED 0개), `Beep.playBeep` 은 소리 없이 경고 한 줄(두 인자의 뜻을 적은 곳이 없다).
  - `Vibration` — `start(level, ms)` 는 `Platform::vibrate`, `stop` 은 끔. 세기는 한 단계로 답한다.
  - `Phone` — `getProperty`: `MIN` 은 다른 호스트가 답하는 번호와 같은 `01000000000`, `phone.LCD.width` · `height` 는 화면의 것, 그 밖에 에뮬레이터 표의 넷. 모르는 이름은 null. `invokeWAPBrowser` · `placeCall` 은 아무것도 하지 않는다.
  - `MediaPlayer` — `setMediaSource` / `setMediaLocation` 이 MIDP 플레이어(`Manager.createPlayer` · MMF · MIDI · WAV 를 내용으로 가림)를 만들고 앞의 것은 닫는다. `start` 는 `setPlayBackLoop` 대로 한 번 또는 반복, `stop` · `pause` 는 멈춤, `resume` 은 처음부터(싱크가 자리를 기억하지 않는다). 크기는 `"0"` ~ `"5"` 를 0 ~ 100 으로. 에뮬레이터는 `getPlayBackLoop` 이고 이 판은 `isPlayBackLoop` 을 부른다 — 둘 다 둔다.
  - `GraphicsX extends Graphics` — `setAlpha(0..=255)` 는 WIPI `Graphics.setAlpha` 가 이미 쓰는 `Graphics.transparency` 칸에 적는다(255 이상은 덮음). 에뮬레이터의 `setAlpha` 는 값을 적어 두기만 하고 그리지 않는다 — 여기서는 그린다(이 판이 `setAlpha(80)` 뒤 어두운 사각형으로 화면을 덮는다). `setXORMode(color)` · `setPaintMode` · `getPixel` · `setPixel` · `drawPolyline` · `drawPolygon` · `fillPolygon`(첫 점에서 삼각형 부채 — 볼록한 것까지) · `capture`. 표면 밖의 `getPixel` 은 0 을 답하고 던지지 않는다.
- **`wie-midp`**: `Graphics` 에 static 칸 `handsetClass` 와 `Graphics::for_image`. `Image.getGraphics`(화면 `Graphics` 도 이 길로 만든다)와 `GameCanvas.getGraphics` 가 그것을 쓴다. 칸이 null 이면 종전대로 `Graphics` 다.
- **`wie-j2me`**: JVM 을 만든 뒤 그 칸에 `GraphicsX` 를 적는다(`Canvas.standardKeyCodes` 를 적는 자리 옆). `wie-midp` 를 같이 쓰는 SKVM 과 WIPI 호스트는 적지 않는다.
- `TextFieldX`(에뮬레이터 jar 에 있는 여덟 번째 클래스)는 넣지 않았다 — 부르는 판을 본 적이 없고, 캔버스 위 입력칸이라 일이 크다.
- 한 판 전용 행이 아니다(해시 · 이름으로 고르는 표 0 · 장부 `runtime-adjustments.tsv` 무변경).

### 4. 전후

같은 절차(`node scripts/report-repro.mjs run <묶음> --secs 30` · 키는 기본 `wont-start` 24개):

| | 전 `origin/main` `dbc1cdae1` | 후 엔진 커밋 `cce946712` |
|---|---|---|
| 결과 | `FAIL (error)` · `NoClassDefFoundError: mmpp/media/BackLight` | `PASS (deadline)` |
| `paints` | 0 | 530 |
| 키 | 0/24 | 24/24 |
| `measured.first_frame` · `content` | false · false | true(5초 안) · true |
| `load1` | 4.6 | 4.7 |

눈으로 봤다: 이용 안내 → 로고(서서히 밝아진다 — 반투명 그리기) → 제목 → 메뉴 일곱 줄 → 키에 따라 다른 화면. 다른 키 순서(13개 · 13/13 · 689 paints)로 메뉴 첫 항목 → 새로하기 → 이야기 화면까지 들어갔다. 소리는 재생 6회(반복 2 · MIDI 사건 1295 · 빈 재생 0).

`recipe.expect`(묶음의 `repro.json`): `measured.first_frame == true` · `measured.content == true` · `run.stop != "error"` · `run.input_steps == 24`. 전 실행에서는 넷 다 거짓이고 후 실행에서는 넷 다 참이다. 첫 틱에서 끝나는 문제라 호스트가 바빠도 전 실행이 참이 될 길이 없다.

### 5. 시험

- **`wie-j2me/tests/test_mmpp.rs`** `an_lg_handset_title_starts_and_paints_through_graphics_x` — 픽스처 `test_data/mmpp_j2me.zip`(`node scripts/make-mmpp-fixture.mjs` · 다시 만들어도 바이트 동일)이 신고 판의 두 모양을 한다: `startApp` 에서 `BackLight.on` · `Vibration.start` · `Phone.getProperty("MIN").length()` · `new MediaPlayer()`, `paint` 에서 `(GraphicsX) g` 캐스트 뒤 `setAlpha` 둘. `paint` 끝에서 찍는 표식을 읽는다. ★변이 확인: `wie-j2me` 가 `handsetClass` 에 `Graphics` 를 적게 바꾸면 red(표식 없음).
- **`wie-midp-vendor` 단위 9**(신규 8 + 기존 1): `GraphicsX` 여섯 — 이름 붙인 호스트에서만 `GraphicsX` 이고 `GameCanvas` 의 것도 그렇다 · `setAlpha` 128 은 절반, 0 은 안 그림, 255 · 256 · 1000 은 덮음 · XOR 두 번이면 원래대로 · 픽셀 읽기 · 쓰기는 옮긴 좌표에서 · 다각형 셋 · `capture`. `Phone` 하나 · `MediaPlayer` 하나(클립 없는 `start` · `stop` 은 조용함 → 반복 재생 → 멈춤 → 한 번 재생이 싱크에 그 순서로).
- AGENTS.md 엔진 러너 구역에 그 픽스처를 `NOT-RUN` 으로 적었다(주장이 `cargo test --all` 안에 있다). `wie_validate` 로도 한 번 돌렸다: `PASS` · 1 paint.

게이트: `cargo fmt --all -- --check` 0 · `cargo clippy --all -- -D warnings` 0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` 0 · 같은 것 `-p wie_featurephone` 0 · `cargo +beta clippy --all -- -D warnings` 0(`wie_cli/Cargo.toml` 의 안 쓰는 의존성 경고 여섯은 이 회차가 손대지 않은 파일의 것이고 rc 는 0) · `RUST_MIN_STACK=4194304 cargo test --all` 1193 passed · 0 failed · 1 ignored(86 묶음) · 엔진 러너 픽스처 여섯 `PASS` rc 0(키로 그리는 둘은 79 · 55 paints).

### 6. 다른 판에 닿는 넓이

- **`mmpp` 를 부르는 다른 판**: 코퍼스 464개(`working/` · `broken/` · 꾸러미 안쪽 jar 포함)의 클래스를 훑었다 — **0개**. 이 신고가 그 API 의 첫 사례다. 그래서 «다른 LG 판도 뜬다» 는 재지 못했다.
- **J2ME 판 전체**: 호스트가 내주는 `Graphics` 의 클래스가 `GraphicsX` 로 바뀐다. 메서드는 `Graphics` 의 것이 그대로 불리고(선택은 수신 클래스별로 캐시된다 — `patches/jvm` `resolution.rs`), 저장소의 J2ME 픽스처 넷(`draw_j2me` · `text_j2me` · `pace_j2me` · 새 것)이 green 이다. 코퍼스에 J2ME 판은 없다.
- **SKT · KTF · LGT**: `handsetClass` 를 적지 않으므로 `Graphics` 그대로다. 더해진 것은 `getGraphics` 한 번에 static 칸 읽기 하나. 통신사별 `playable` 둘씩 여섯 판을 새 엔진으로 돌렸다(20초 · 전부 `PASS`): `c107462e5f8a` 151 · `0ed66634d3dc` 1 · `1065985081fc` 42 · `155972cac664` 318 · `5dc5d7091c01` 284 · `0606d43702e7` 206 paints. 이 여섯의 «전» 은 이 회차에 돌리지 않았다 — `0ed66634d3dc` 의 1 과 `1065985081fc` 의 42 는 0694 · 0697 이 적은 수와 같다.
- **엔진 계약**: WASM export 표면 변경 0.

### 7. 남는 것

- 이 판은 240 × 320 화면 가운데 176 폭으로 메뉴를 그리고 바깥은 바탕 무늬로 채운다(작은 화면용으로 그려진 판 — `docs/report/0644` 와 같은 모양). 이야기 화면의 글줄은 오른쪽 끝에서 한두 글자가 잘린다 — 판이 줄을 나누는 폭과 그려지는 글자 폭이 어긋난다는 것까지만 봤고 원인은 가리지 않았다. 둘 다 신고 유형(시작이 안 돼요)과 다른 것이고 이 회차에 손대지 않았다. 실행이 센 stub 은 다섯 종이다: `Font` 넷(`<init>` · `getDefaultFont` · `getHeight` · `stringWidth`)과 `RecordStore.closeRecordStore`.
- 메뉴의 순위 보기는 통신망을 쓰는 것으로 보인다(안내 화면이 그렇게 적는다) — 들어가 보지 않았다.
- `Beep.playBeep` 은 소리가 없고, `TextFieldX` 는 없다. 부르는 판이 오면 그때 넣는다.
- 후속 제안 0.

### 8. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`: 유입 16쌍(BOUNDED · 27회 / 16쌍) · 판단 필요 0건(SUFFIX-ATTACHED). 그 16쌍은 게임 이름이 아니다 — ⑴ 저장소 픽스처 이름 아홉(게임이 아니라 `test_data/` 의 커밋된 픽스처이고 코퍼스에 같은 이름의 사본이 있다)이 이 회차가 손댄 `AGENTS.md` · `wie-j2me/src/emulator.rs` 에 **이미 있던** 줄과 이 회차 기록 §6 의 한 줄에 나온다 ⑵ 흔한 영어 낱말 하나가 `AGENTS.md` · `wie-midp` 의 `image.rs` 에 이미 있던 줄에 나온다. 이 회차가 더한 줄(`git diff origin/main...HEAD` 의 `+` 줄) 가운데 걸리는 것은 §6 의 그 픽스처 이름 한 줄뿐이다.

<!-- corpus-name-inflow v1 subjects=25 tree=e6cc88ead88df10b B=27/16 P=0/0 S=0/0 -->
