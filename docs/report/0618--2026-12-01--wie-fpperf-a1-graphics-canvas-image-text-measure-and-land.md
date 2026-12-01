## [2026-12-01] 그리기 경로(캔버스 · 이미지 해석 · 글자) — 픽셀마다 배킹 배열을 한 번씩 읽고 쓰던 것을 행 단위로 · 글리프 래스터 보관 · WIPI-C drawText 는 글자 상자만 왕복 (wie-fpperf-a1-graphics-canvas-image-text-measure-and-land)

**무엇을**: fpperf-2026-12 캠페인의 A1(API 구현 · 그래픽). 시작 핀 `ff11f27f0` 에서 그리기 경로가 CPU 를 얼마나 쓰는지 표본 7개로 재고, 지배항 셋을 고쳤다.

- ⑴ `ImageBufferCanvas::draw`(drawImage · drawRegion · drawRGB) · `fill_rect` 가 픽셀이 아니라 **행** 단위로 배킹 이미지를 읽고 쓴다. `Image::get_pixels`(행 읽기 · 기본 구현은 픽셀 하나씩)를 더했다.
- ⑵ `Font` 가 한 번 그린 글자의 래스터(coverage)를 보관한다 — 같은 글자를 그릴 때마다 외곽선을 다시 풀고 다시 래스터하지 않는다.
- ⑶ WIPI-C `drawText` 가 클립 전체(보통 화면 한 장)가 아니라 **글자 상자**만 게스트 메모리에서 읽고 되쓴다(`text_bounds`).
- 같이 고친 결함 1건: `draw_text` 의 클립 판정이 i32 덧셈이라, 폭이 i32::MAX 에 가까운 클립(게스트의 «클립 없음»)에서 넘쳐 글자가 통째로 잘렸다(§6).

**왜**: 운영자 지시 2026-12-01(캠페인 체크리스트 `~/orchestrator/planning/featurephone-emulator-perf-campaign-2026-12.md`). Java 로 도는 판(J2ME · SKT · KTF 의 Java 판)의 모든 그리기가 `JavaImageBuffer` 를 지나는데, 그 이미지는 픽셀 하나를 읽거나 쓸 때마다 배킹 배열에 한 번 들어간다 — RustJava 배열이면 RwLock 1회, ARM 게스트 배열이면 `ArmCore` 잠금 1회 + 페이지 찾기. 240×320 화면 한 장을 채우면 76,800번이다.

**사용자 영향**: 그림을 많이 그리는 화면의 프레임당 엔진 비용이 준다(수치 §5). 화면에 나오는 픽셀은 종전과 같다(§7).

### 1. 자(지표 정의) — 기준선 시트(`wie-fpperf-00-…`)가 아직 없어 이 회차의 정의다

- 표본 = `scripts/perf-watch.mjs` 의 native 축 SAMPLES 7개(sha12). 실행 = `wie_validate --timeout 60 --max-ticks 100000000000`(키 없음) · `WIE_AOT=off`(해석기 = 제품 엔진) · release 빌드. A = `ff11f27f0`, B = 이 브랜치.
- **M1 `cpu_ms_per_1000_paints`** — `perf-watch.mjs run --axis native` 의 짝(A · B 를 같은 순간에 띄운다)이 적는 CPU ms(user+sys) ÷ paints × 1000. ★이 러너의 루프는 쉬지 않으므로(0588 §4) CPU 초는 «한 일» 이 아니라 스케줄러가 준 몫이다 — 호스트가 바쁠 때(이 회차 load1 20 ~ 60)는 «같은 CPU 몫으로 몇 장 그렸나» 를 읽고, 박자에 묶인 판은 움직이지 않는다. 그래서 M2 를 같이 둔다.
- **M2 `draw_path_cpu_ms_per_1000_paints`** — 같은 60초 실행에 `/usr/bin/sample`(1 ms)을 붙여 일꾼 스레드 표본 가운데 «그리기 경로» 프레임 아래의 몫을 구하고, 그 몫 × CPU ms ÷ paints × 1000. 그리기 경로 = `ImageBufferCanvas` 의 메서드 · `string_width` · `decode_image` · WIPI-C 의 영역 읽기/되쓰기(`framebuffer::` · `write_canvas`) · MIDP `Image::canvas/image` 글루. 화면 표출(`Screen::paint` · `flush_lcd`)과 러너의 시계 헛돌기는 뺀다(각각 B1 · E3 의 몫).
- **M3 `canvas_share_pct`** — 일꾼 스레드 표본 가운데 그리기 경로의 몫(헛돌기 포함 분모 / 헛돌기 뺀 분모 둘 다 적는다).
- **M4 `decode_image_calls_per_60s`** — `decode_image` 진입에 계수 줄을 넣은 스크래치 빌드(커밋하지 않는다)로 센 호출 수와 서로 다른 입력(md5) 수.
- **M5 `backing_store_calls`** — 같은 스크래치 빌드가 `draw` · `fill_rect` 호출마다 적는 (폭 · 행 수 · 섞은 행 수 · 반투명 픽셀 수)로 셈한 «배킹 배열 접근 횟수»: 종전 = 픽셀마다 읽기 1 + 쓰기 1(+ 반투명 픽셀마다 읽기 1) · 지금 = 행마다 읽기 1 + 쓰기 1(+ 섞는 행마다 읽기 1).
- **M6 browser `paints_per_30s`** — `perf-watch.mjs run --axis browser`(headless Chromium · 셸과 같은 wasm 경로 · 두 wasm 을 같은 순간에). 제품이 실제로 도는 엔진이다.
- 도구: 집계 스크립트와 원자료는 `game_lab/fpperf-a1/`(git 밖 · 게임 경로가 들어 있다) — `prof-run.sh`(표본 뜨기) · `prof.mjs`(버킷 집계 · `xcrun llvm-cxxfilt` 로 Rust 기호 풀기) · `tab.mjs`(아래 표).

### 2. 전 — 시간이 어디로 가는가 (`ff11f27f0` · 60 s · load1 39)

| 표본 | 플랫폼 | CPU ms | paints | 러너 헛돌기 % | 표출(검증기 `frame_richness`) % | 캔버스 % | 그중 글자 % | WIPI-C 영역 왕복 % | decode % | 그리기 경로 % | 헛돌기 뺀 분모로 % | M2 |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `835acd535a5f` | j2me | 14200 | 1120 | 16.7 | 12.0 | 37.57 | 2.78 | 0.00 | 0.00 | 38.52 | **46.3** | 4884 |
| `d1234e0ddb75` | skt | 14440 | 1092 | 1.9 | 16.0 | 11.12 | 0.02 | 0.00 | 0.00 | 11.38 | **11.6** | 1505 |
| `1065985081fc` | ktf | 21600 | 301 | 65.1 | 1.4 | 3.18 | 0.00 | 0.00 | 0.11 | 3.39 | **9.7** | 2436 |
| `155972cac664` | ktf | 26040 | 1410 | 48.4 | 9.0 | 5.57 | 2.26 | 7.92 | 0.00 | 13.66 | **26.5** | 2523 |
| `0606d43702e7` | lgt | 23080 | 964 | 63.9 | 8.8 | 3.55 | 3.11 | 1.88 | 0.00 | 5.47 | **15.2** | 1311 |
| `3cc7a9b4cb15` | lgt | 21360 | 967 | 46.6 | 7.3 | 1.26 | 0.00 | 0.30 | 0.00 | 1.57 | **2.9** | 346 |
| `8238f5449347` | j2me | 14360 | 1 | 75.7 | 0.0 | 0.00 | 0.00 | 0.00 | 0.00 | 0.00 | 0.0 | – |

캔버스 안의 분해(자기 시간):

- `835acd535a5f`(캔버스 15,292 표본 · `fill_rect` 8,517 · `draw` 4,497 · `draw_text` 1,130 · `fill_arc` 1,014): `ArrayRawBufferMut::write` 44.7% · `_platform_memmove` 15.5%(4바이트 복사) · `ArrayRawBuffer::read` 9.7% · `memcpy` 스텁 3.0% · 픽셀 루프(`compose_pixel` 외) 약 18% — **배킹 배열을 픽셀마다 드나드는 값이 약 80%** 다.
- `d1234e0ddb75`(4,544 표본): 쓰기 36.5% · 읽기 21.4% · memmove 15.8% — 같은 꼴.
- `1065985081fc`(KTF Java · 1,361 표본): `ArrayRawBufferImpl` 읽기 17.9% · 쓰기 16.9% · `Arm32CpuEngine::mem_read` 11.8% · `mem_write` 11.0% · memmove 14.7% — 픽셀마다 `ArmCore` 잠금 + 페이지 찾기.
- `155972cac664`(KTF C): `primitives::draw_text` 4,196 표본(스레드의 9.8% · 헛돌기 뺀 분모로 19%) 가운데 캔버스의 글자 그리기는 907 이고 **나머지 약 3,290(78%)이 클립 전체를 게스트 메모리에서 읽고 되쓰는 값**이다. `copy_framebuffer` 1,555 는 `compose_pixel`(픽셀마다 경계 · 클립 · 색 변환) 과 원본의 `dyn get_pixel`.
- `0606d43702e7`(LGT): `draw_text` 2,034 표본(4.7% · 헛돌기 뺀 분모로 13%) — 캔버스 안 1,344 의 약 45% 가 글리프 외곽선 풀기 + 래스터(`ttf_parser::glyf::outline_impl` · `Rasterizer::draw_line_scalar` · `for_each_pixel_2d`)다.

### 3. 후보 4건의 판정

| 후보(가설) | 판정 | 근거 |
|---|---|---|
| 픽셀마다 형식 변환 · 동적 디스패치 | **참 — 지배항** | §2: 캔버스 시간의 약 80% 가 픽셀마다의 배킹 배열 읽기 · 쓰기. 형식 변환 자체(`to_color`/`from_color`)가 아니라 그 변환을 «픽셀마다 한 번의 잠긴 접근» 으로 하는 것이 값이다 |
| 같은 이미지의 반복 해석 | **거짓** | `decode_image` 는 7표본 모두 스레드 표본의 0.00 ~ 0.11%(부팅 때 한 번). 호출 수는 §5 M4 |
| 글리프 래스터 결과를 보관하지 않는다 | **참** | 보관이 없었다. `draw_text` 의 약 45% 가 외곽선 + 래스터(글자를 그리는 3표본에서 스레드의 2.3 ~ 3.1%) |
| 클립 밖 그리기의 조기 탈출 | **부분** | `draw` · `copy_area` · `invert_rect` 는 이미 겹치는 범위만 돈다. `fill_rect` 는 이미지 범위로만 자르고 클립은 픽셀마다 봤다 → ⑴ 에서 범위를 먼저 자른다. WIPI-C `drawText` 는 클립 전체를 왕복했다 → ⑶ |

### 4. 고친 것

- **행 단위 읽기 · 쓰기**(`wie-backend/src/canvas.rs`): `draw` 는 겹치는 범위(대상 ∩ 원본 ∩ 이미지 ∩ 클립)를 먼저 구하고, 행마다 원본 행을 `get_pixels` 로 읽어, 불투명하지 않은 픽셀이 있는 행만 대상 행을 읽어 섞고, `put_pixels` 로 한 번에 쓴다. `fill_rect` 는 색 한 줄을 만들어 행마다 한 번 쓴다. XOR 모드는 종전의 픽셀 경로 그대로다(드물고, 건너뛰는 픽셀이 있어 행 쓰기와 뜻이 다르다).
  - 원본이 대상과 같은 이미지일 때(스크롤): 행 순서는 종전과 같고(대상이 아래면 아래 행부터), 한 행은 «다 읽은 뒤» 쓰므로 같은 행 안의 겹침도 종전의 좌우 방향 선택과 같은 결과다 — 기존 시험 `test_draw_preserves_sources_for_overlapping_copy_and_xor` 가 그대로 green.
  - `JavaImageBuffer::get_pixels`(`wie-midp` `image.rs`): 행을 배킹 배열 읽기 1회로. `put_pixels` 는 원래 1회였다(쓰는 쪽이 없었을 뿐).
  - `VecImageBuffer::get_pixels`(원본 쪽의 픽셀마다 `dyn` 호출 제거) · `WindowImageBuffer`(WIPI-C 영역 캔버스)의 행 읽기 · 쓰기 지름길.
- **글리프 보관**(`Font`): 글자별 `Glyph { advance, min, width, coverage }` 를 `Arc<Mutex<HashMap<char, Arc<Glyph>>>>` 에 둔다(`Font` 의 사본들이 공유). 크기는 `FONT_SIZE` 하나뿐이고 글리프는 원점에서 래스터되므로(위치는 그릴 때 더한다) 보관한 값이 위치와 무관하다. 비우지 않는다 — 글자 하나에 한 칸이라 폰트의 글리프 수가 상한이다(`ponytail:` 주석).
- **`text_bounds`**(공개 함수) + WIPI-C `primitives::draw_text`: 글자 픽셀을 도는 한 함수(`text_pixels`)를 그리기와 상자 계산이 같이 쓴다 — 상자가 그리기와 어긋날 수 없다.

### 5. 전/후

(측정 중 — 같은 PR 의 다음 커밋에서 채운다. long 임대 대기.)

### 6. 같이 고친 결함 — `draw_text` 의 클립 판정이 i32 에서 넘친다

- 종전: `px >= clip.x + clip.width as i32`. `clip.width` 가 i32::MAX 를 넘으면 음수가 되고, `clip.x > 0` 에 폭이 i32::MAX 면 덧셈이 넘친다 — release 에서는 감겨서 **글자가 전부 클립 밖으로 판정**되고(도형 · 이미지는 i64 로 재서 그대로 그려진다) debug 에서는 패닉이다.
- 드러난 경위: WIPI-C 영역 스윕 시험(`drawing_through_a_region_matches_drawing_the_whole_buffer`)에 `drawText` 를 더하자 극단 클립 회차에서 «영역 경로 ≠ 통짜 캔버스» 로 red. 영역 경로는 `write_canvas` 가 클립을 i64 로 먼저 잘라 넘기므로 멀쩡했고, 통짜 캔버스(= MIDP `Graphics.drawString` 이 타는 길)가 틀렸다.
- 고침: 다른 도형과 같이 i64 로 잰다. 넘치지 않는 클립에서는 결과가 같다.

### 7. 동작 동일성

- 단위: `test_draw_and_fill_rect_reach_the_image_a_row_at_a_time`(행 경로 ↔ 픽셀 하나씩 `get_pixel`/`put_pixel` 로 그린 기준 · 클립 6종 · 반투명/투명/불투명 섞인 원본 · 접근 횟수 `[get_pixel, get_pixels, put_pixel, put_pixels] = [0, 섞는 행 수, 0, 행 수]`) · `text_bounds_is_the_box_draw_text_touches` · WIPI-C 영역 스윕에 `drawText`(8 크기 × 40회) · `tests/font.rs` 래스터 해시 `0x1026f6f7ab03dc46` 그대로(보관분에서 다시 그려도 같다).
- 개악 9종 각각 red: `fill_rect` 를 픽셀 쓰기로 · `draw` 가 왼쪽 클립을 잊음 · 불투명 행도 대상을 읽음 · 행 순서 고정 · 섞는 가중치 ÷256 · `text_bounds` 한 열 짧게(font 시험 · WIPI-C 스윕 각각) · 클립 판정 i32 로 · 보관 coverage × 254.
- 커밋된 그리기 픽스처의 마지막 프레임 PNG(A ↔ B · `WIE_AOT=off` · sha256 앞 16자): `draw_j2me.jar` `60b9386aa20fe3bb` = 같음 · `text_j2me.jar` `de03aea4f24fc1e5` = 같음 · `keydraw_ktf.zip` · `keydraw_lgt.zip`(`--inject --expect-last-frame --max-ticks 100000000000` · 키 27/27 · paints 79/79 · 55/55) `47dda7467ee85e00` = 같음.
- 실게임 프레임 집합 대조 · `smoke_gate.sh`: §5 와 함께 채운다.

### 8. 넣지 않은 것 · 남은 것

- `fill_arc` · `fill_round_rect` · 선 · 호 · 글자의 섞기는 아직 픽셀 단위다. `835acd535a5f` 에서 `fill_arc` 1,014 표본(스레드의 2.5%)이 가장 크다 — 5% 문턱 아래라 넣지 않았다.
- `copy_area` · `Image.getRGB` 는 7표본 어디에도 표본이 없어 손대지 않았다(같은 꼴의 픽셀 단위 읽기이긴 하다).

### 9. 게이트

(§5 와 함께 채운다.)
