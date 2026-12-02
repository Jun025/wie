## [2026-12-03] J2ME 렌더 배율 — manifest 한 줄(`Otterpebble-Render-Scale: k`)이 있는 MIDlet 만 k 배 버퍼에 그린다 · 글자는 글꼴 격자의 정수배 · 키 없는 게임은 바이트 그대로 (wie-featurephone-demo-hd-render-engine-key)

**무엇을**: 우리가 만든 J2ME 게임만 고해상도로 그리는 엔진 경로. jar 의 manifest(또는 jad)에 `Otterpebble-Render-Scale: 2 | 3 | 4` 가 있으면 게임은 계속 240×320 과 그 좌표를 보고, 엔진이 캔버스를 그 배수(480×640 · 720×960 · 960×1280)로 만들어 도형 · 글자 · 이미지를 거기에 그린다. 줄이 없거나 값이 다르면 종전과 같은 바이트를 그린다.

- 엔진: `wie-backend` `canvas/scaled.rs`(배율 캔버스 `ScaledCanvas` · 논리 보기 `ScaledImage` · 글꼴 `ScaledFont`) · `System::render_scale` / `wie-j2me` 로더의 키 판정 / `wie-midp` 의 `Image` · `Graphics` · `Font` · `Display` 에 켜짐 분기.
- 시험 데모 `demo/hd-render-probe/`(글자 · 원 · 이미지 등 한 화면 · 같은 클래스로 키 없는 jar 와 2 · 3 · 4배 jar).
- 도구: `wie_validate --frame-hashes N`(선택 · 기본 출력 그대로) · `scripts/frame-parity.mjs`(두 빌드의 프레임 대조 · local-only · `AGENTS.md` 의 local-only 목록에 한 항).
- 브라우저 왕복 `scripts/contract-roundtrip.mjs` 에 시나리오 C-hd(3항): 색 사각형 픽스처 jar 에 그 줄 하나를 달면 실제 Chromium 의 캔버스가 960×1280 이 되고 사각형이 4배 크기로 화소까지 맞는다. `contract` 잡이 PR 마다 돈다 — 후속 티켓이 기대는 「엔진이 더 큰 캔버스를 낸다」 가 거기서 확인된다. 기본 픽스처 jar 둘의 바이트는 그대로다(main 의 생성기가 낸 것과 sha256 동일).
- 문서: `docs/contracts/featurephone-engine-contract.json` 의 `screenNote` · `renderScale` · `renderScaleNote`(+ `check-engine-contract.mjs` §4f 가 키 이름과 값을 소스에 핀) · `wie-j2me/src/lib.rs` 머리 · `demo/hd-render-probe/README.md`(«게임 쪽 적용 안내»).

**왜**: 운영자 지시 2026-12-03 — 체험 게임(두뇌 서바이벌 · 동물줄맞춤)의 글자가 뭉개져 보인다. 원인은 셋이었다: 화면이 240×320 고정이라 1080px 폭 기기에서 한 화소가 4.5 기기 화소가 되고, 글자는 16칸 격자 글꼴을 한 변 13⅓px 로 그려 가장자리가 반쯤 덮인 화소로 번지고, 도형에는 안티앨리어싱이 없다.

**사용자 영향**: 이 착지만으로는 없다 — 어떤 게임도 아직 그 줄을 달지 않았다(두 체험 게임에 다는 것은 후속 `wie-featurephone-demo-hd-render-adopt-dunoe-and-dongmul`). 기존 게임 화면은 그대로다(§5). 그래서 「업데이트 소식」(`docs/player-updates/`)은 쓰지 않았다.

### 1. 방식 — ⒞ 렌더 배율로 갔다

| | ⒞ 렌더 배율(고른 것) | ⒝ 큰 화면 선언 |
|---|---|---|
| 게임이 보는 화면 | 240×320 그대로 | 480×640 등 |
| 게임 쪽에서 고칠 자리 | manifest 1줄. 고정 좌표 0곳 | 고정 좌표를 쓰는 그리기 호출 전부 — 두 게임과 공용 틀에서 616곳(`drawString` 203 · `fillRoundRect` 129 · `fillRect` 129 · `drawLine` 63 · `fillArc` 57 · `fillTriangle` 19 · `drawRect` 9 · `drawRoundRect` 4 · `drawImage` 3 · 소스 13,814줄) |
| 엔진에서 닫아야 할 것 | 화소 읽기 · 이미지 생성 · 클립 · 이동이 배율을 일관되게 다루는가 | 글꼴 크기 · `getHeight` · `stringWidth` 배율 |
| 닫혔나 | 닫혔다 — §4 의 시험. 막힌 호출 0 | 가지 않았다 |
| 나오는 화면 | 같은 크기의 버퍼(차이 없음) | 같은 크기의 버퍼 |

⒝ 로 물러날 조건(「⒞ 가 화소 읽기 · 이미지 경로에서 상용 게임 회귀 없이 닫히지 않으면」)은 생기지 않았다. 배율은 이미지 한 장의 성질로 두었고(§2), 그 이미지를 읽는 쪽은 논리 크기로 보는 «보기»를 받는다 — 그래서 `Image.image()` 를 쓰던 자리(스프라이트 충돌 · 타일 · 폼 · `getRGB`)는 고치지 않고도 논리 좌표로 계속 돈다.

### 2. 켜는 조건 · 켜지면 바뀌는 것

- **키**: `Otterpebble-Render-Scale`. 값은 글자 그대로 `2` `3` `4`(앞뒤 공백은 manifest 파서가 뗀다). `1` · `5` · `2.0` · `2x` · 빈 값 · 대소문자가 다른 이름 · `Nokia-MIDlet-*` 같은 다른 이름은 전부 꺼짐이다(`only_the_exact_line_asks_for_a_render_scale` · 값 9종 · 이름 8종).
- **로더**(`wie-j2me` `load`): 키가 있으면 호스트 화면을 k 배로 `Screen::resize`(KTF 의 `DisplaySize` 와 같은 길) 하고 `System::set_render_scale(k)`. resize 가 실패하면 켜지 않는다.
- **배율은 이미지마다**: 배율 이미지는 `w` · `h` 가 논리 크기이고 `imgData` 가 한 칸에 k² 화소(32비트)를 쥔다. 그러면 한 행의 바이트 `bpl` 이 `w × 4 × k` 가 되어 `bpl / w`(다른 이미지에서는 화소당 바이트 1 · 2 · 4)가 8 · 12 · 16 이 된다 — 읽는 세 함수(`image` · `image_buffer` · `canvas`)는 종전에 `unimplemented!` 로 가던 그 값에 팔을 더했을 뿐이다. 필드를 새로 두지 않았으므로 **키 없는 게임의 그리기 호출마다 JVM 필드 읽기가 하나도 늘지 않는다.**
- 무엇이 배율 이미지인가: 화면 이미지 · `Image.createImage(w, h)`(게임이 그리는 화면 밖 이미지 · `GameCanvas` 버퍼) · `@<k>x` 짝에서 온 이미지 · 그것들의 사본과 영역(`createImage(Image)` · `createImage(Image, x, y, w, h, transform)`). 그 밖(`createRGBImage` · 바이트 · 스트림 · 짝 없는 파일)은 1배다.
- 키 없는 길에 더해진 것(전부): 글자 4호출 · `fillTriangle` · `createImage(w, h)` · `createImage(name)` · `Font` 의 5메서드 · `Display` 초기화에 `System::render_scale()` 읽기 1회(원자 값 읽기 · JVM 필드 아님), `createImage(Image)` · 영역 · 변환 그리기 · 화면 표출에 `Image::scaled()` 가상 호출 1회. 기존 엔진 파일에서 바뀌거나 지워진 줄은 23줄이고 전부 시그니처(`_` → `context` · `this`) · import · 화면 크기 3곳의 `/ scale` · 구조체 한 줄이다. 속도는 재지 않았다.

### 3. 글자 — 글꼴 격자의 정수배로만 그린다

호스트 글꼴 Neo둥근모는 한 변 16칸 격자에 그린 글꼴이다. 한 변이 16의 배수 화소일 때만 모든 획의 가장자리가 화소 경계에 떨어진다. 종전 크기(한 변 13⅓px)는 그렇지 않아 가장자리마다 반쯤 덮인 화소가 생긴다 — 그것이 흐림이다.

| 배율 | 작게(한 변 · 줄 높이 · 논리 px) | 기본 | 크게 | 기본 글자의 실제 화소 |
|---|---|---|---|---|
| 꺼짐 | 13⅓ · 12(크기 무시) | 13⅓ · 12 | 13⅓ · 12 | 13⅓px(격자 아님) |
| 2 | 8 · 8 | 8 · 12 | 16 · 16 | 16px |
| 3 | 5⅓ · 6 | 10⅔ · 12 | 16 · 16 | 32px |
| 4 | 8 · 8 | 12 · 12 | 16 · 16 | 48px |

- **기본 글자는 «게임이 아는 줄 높이 12 안에 드는 가장 큰 정수배»** 다. 줄 높이가 그대로이고 폭은 종전보다 넓어지지 않으므로, 종전 글자에 맞춰 짠 배치에서 글자가 상자를 넘지 않는다. 대가는 크기다 — k=3 에서 종전의 80%, k=4 에서 90%, k=2 에서 60%(논리 8px).
- 「26px 가 아니라 32px 처럼」 을 그대로 따르면 k=2 의 기본 글자가 논리 16px(종전의 120% · 줄 높이 16)이 되어 배치를 다시 짜야 한다. 그 크기는 `SIZE_LARGE` 로 두었다 — 쓸지는 게임이 고른다.
- **정합**: 글자 하나가 나아가는 폭은 논리 단위의 정수다(화소 폭을 k 로 나눠 올림). 그래서 `stringWidth(s) × k` = 그려진 폭이 정확히 성립하고, 문자열 폭 = 글자 폭의 합이다. k=3 에서는 올림 때문에 글자 사이가 1 ~ 2화소 벌어진다(한글 32 → 33px · 영문 16 → 18px).
- 굵게(`STYLE_BOLD`): 글리프의 각 행을 오른쪽으로 반 칸(올림) 번지게 한다. 나아가는 폭은 같다.
- 잠근 시험: `glyphs_at_a_grid_multiple_have_no_partly_covered_pixel`(3배율 × 3크기 × 굵기 2 × 서로 다른 글자 34개 — 덮임 값이 0 또는 255 뿐 · 위치 · 폭이 정수 · 종전 크기에는 반쯤 덮인 화소가 있음을 대조로) · `the_width_and_height_a_title_is_told_are_what_is_drawn`(잉크가 전부 `stringWidth × 줄 높이` 상자 안 · 둘째 글자 = 첫 글자를 `charWidth × k` 만큼 민 것과 화소 동일) · `scaled_font_sizes_are_grid_multiples_that_fit_their_line`(위 표) · MIDP 쪽 `text_is_drawn_in_whole_pixels_inside_the_box_the_font_gives`(`Font.getHeight` · `stringWidth` · `charWidth` · `substringWidth` · `charsWidth` 가 같은 값 · 그린 이미지에 종이색과 잉크색 둘뿐).

### 4. 도형 · 이미지 · 화소 읽기

- **도형**: 논리 한 칸 = k×k 화소 블록. 축에 나란한 것(`fillRect` · `drawRect` · 수평 · 수직선 · `copyArea` · 반전)은 블록 단위로 종전 그림과 같다. 곡선 채움(`fillArc` · `fillRoundRect`)은 k 배 상자에 대한 종전 채움과 화소가 같다(계단이 k 배 잘아진다). 테두리(`drawArc` · `drawRoundRect`)는 그 채움에서 한 칸 안쪽 채움을 뺀 고리 — 두께 k 화소. 비스듬한 선은 k 화소 굵기로 화소 단위로 꺾인다. 삼각형은 논리 화소 블록들의 볼록 껍질 — 변은 곧고, 맞붙여 그린 막대와 틈이 없다. 안티앨리어싱은 넣지 않았다.
- 켜진 길의 곡선은 한 행에 한 번(연속 구간마다) 배킹 배열에 쓴다. 종전 채움은 화소마다 한 번 쓰는데 k² 배 화소에서 그대로 두면 그 값이 그대로 k² 배가 된다(`docs/report/0618` 이 잰 지배항).
- **이미지**: ⑴ 그대로 두면 k 배 최근접 확대(지금 보이는 모양 그대로 · 섞기 · 클립은 종전과 블록 단위로 같다) ⑵ `이름@<k>x.<확장자>` 가 jar 에 있으면 `Image.createImage("/이름.<확장자>")` 가 그것을 쓴다(가로 · 세로가 k 의 배수일 때 · 아니거나 못 풀면 원본으로). 둘 다 넣었다 — ⑴ 은 손을 안 대도 되는 기본이고 ⑵ 는 그림을 또렷하게 하는 선택이다.
- **화소 읽기**: `getRGB` 는 논리 크기로 답하고 한 칸의 값은 그 블록의 평균이다(색은 알파 가중). 처음에는 블록 가운데 화소를 돌려주게 했다가 바꿨다 — 체험 게임의 `Arcade.big` 은 글자를 그려 `getRGB` 로 읽고 스스로 키우는데, 가운데 화소만 보면 k 화소보다 가는 획이 통째로 빠진다.
- 잠근 시험: `axis_aligned_shapes_fill_whole_blocks` · `filled_curves_are_the_unscaled_fill_of_the_larger_box`(상자 5 × 각 4 · 둥근 모서리 4 · 3배율) · `outlines_are_a_unit_thick_rings` · `a_slanted_line_steps_by_pixels` · `xor_mode_draws_each_pixel_once`(11종을 두 번 그리면 원래대로) · `images_are_magnified_or_copied` · `a_scaled_image_reads_in_units` · `extreme_coordinates_are_safe`(`i32::MIN` · `u32::MAX`) · MIDP 쪽 `a_mutable_image_is_the_titles_size_over_scaled_pixels` · `a_twin_at_the_scale_keeps_its_pixels_through_copies_and_transforms`(짝 이미지가 사본 · 영역 · 거울 변환 · `drawImage` · `drawRegion` 을 화소 그대로 지난다 · 다른 배율의 짝 · 배수가 아닌 짝 · 못 푸는 짝은 원본으로) · `a_triangle_has_fine_edges_and_meets_what_it_sits_on`.

### 5. 키 없는 게임은 그대로인가

**⑴ 저장소 안 축(CI 에서 돈다)** — `wie-j2me` `a_jar_without_the_line_is_drawn_as_it_always_was`: 커밋된 픽스처 둘(사각형 `draw_j2me` · 글자 `text_j2me`)을 키 없이 돌린 화면이 240×320 · 배율 1 이고, 그 프레임의 해시가 **손대지 않은 `origin/main` `cb8863de7` 트리에서 잰 값**(`0x922e586502cfcf25` · `0x4a22f81bc07a5699`)과 같다. 다른 이름의 줄(`Nokia-MIDlet-Original-Display-Size` · 소문자 철자 · 값 5)을 달아도 같은 프레임이다.

**⑵ 브라우저 축(CI 에서 돈다)** — `node scripts/contract-roundtrip.mjs`(이 브랜치의 wasm): rc=0 · 86항 전부 ✓. 종전 83항(키 없는 J2ME 사각형 · 이미지 · 키 전달 · 색 채널 · KTF · LGT · 화면 크기 변경 · 소리)이 그대로 통과하고 C-hd 3항이 더해졌다.

**⑶ 코퍼스 축(local-only)** — `scripts/frame-parity.mjs`. 판마다 검증기 셋을 같은 순간에 돌린다: main 두 번, 이 브랜치 한 번. 각자 `--frame-hashes 12`(직전 프레임과 다른 처음 12장의 크기와 해시). main 을 두 번 도는 이유는 검증기가 벽시계로 돌기 때문이다 — 시간으로 움직이는 판은 같은 빌드도 두 목록을 낸다.

- A = `origin/main` `cb8863de7` 에 `wie_validate.rs` 의 `--frame-hashes` 만 얹은 스크래치 트리 · B = 이 브랜치. 둘 다 release · `WIE_AOT=off`(해석기 = 브라우저가 싣는 엔진) · `--timeout 8`.
- 명령: `WIE_AOT=off build-slot run --long -- node scripts/frame-parity.mjs run --budget 900 --a <A> --b <B> --out <dir> game_lab/working ~/work/oss-j2me-lab/jars <우리 게임 jar 3개> test_data` 를 exit 3 인 동안 되풀이(임대 1건 ≈ 15분) → `report`.

- 판정(`frame-parity.mjs` 머리 · `selftest` 17건): `same` = B 의 목록이 A 의 한 목록과 같다 · `subset` = B 의 프레임이 전부 A 가 그린 프레임이다(또는 A 둘이 멈춘 뒤로 B 만 더 갔다) · `alike` = A 끼리 갈리는 자리보다 앞에서 B 가 갈리지 않는다(시간으로 움직이는 판 — 더는 말할 수 없다) · `mismatch` = A 끼리는 같은 자리에서 B 만 A 가 그린 적 없는 프레임을 낸다 · `nopaint` = A 가 한 장도 못 그렸다.
- 모집단: 내용(sha256)이 서로 다른 파일 394개 — KTF 174 · LGT 47 · SKT 48(`game_lab/working` 의 294 이름 중 내용이 다른 것 269) · J2ME 122(공개 jar 117 · 우리 게임 3 · 커밋된 픽스처에서 만든 jar 2) · 검증기가 열지 못하는 픽스처 zip 3(jar 를 한 겹 싼 것 — main 에서도 못 연다).

| | 건수 | same | subset | alike | mismatch | nopaint |
|---|---:|---:|---:|---:|---:|---:|
| 1차(판마다 3실행 1회 · load1 17 ~ 35) | 394 | 360 | 3 | 17 | **5** | 9 |
| 재검 뒤(아래) | 394 | 379 | 5 | 1 | **0** | 9 |
| ㄴ J2ME | 122 | 118 | 0 | 1 | 0 | 3 |
| ㄴ KTF | 174 | 167 | 5 | 0 | 0 | 2 |
| ㄴ LGT | 47 | 46 | 0 | 0 | 0 | 1 |
| ㄴ SKT | 48 | 48 | 0 | 0 | 0 | 0 |
| ㄴ 픽스처 zip | 3 | 0 | 0 | 0 | 0 | 3 |

- **불일치 0 · 비교된 385건(= 394 − nopaint 9) 가운데 384건이 A 가 낸 프레임 안에 있다**(`report` 의 끝줄 `FRAME_PARITY titles=394 compared=385 mismatch=0 error=0 settled_on_a_retry=9` · rc=0).
- 1차의 mismatch 5건(KTF `7d007391e4a1` · `65bace1623a7` · LGT `0baceb1dfe9c` · SKT `31c90441f639` · J2ME `f408cc6f846a`)은 `AGENTS.md` 의 smoke_gate FAIL 과 같은 순서로 읽었다 — 그 판만 다시(`run --recheck --retry 3`). 다섯 판 모두 다시 돌린 B 의 목록이 A 의 목록과 같거나(3건 · 1 ~ 3회째) A 가 그린 프레임의 부분집합(2건 · 1 ~ 2회째)이었다. 1차에서 SKT 판은 B 의 앞에 한 장이 더 찍혔을 뿐 뒤 11장이 A 와 순서까지 같았고, J2ME 판은 A 두 번 가운데 한 번이 한 장도 못 그렸다(같은 빌드가 PASS · FAIL 로 갈리는 판).
- alike 17건도 같이 다시 돌렸다(`--retry 3`, 남은 11건은 `--retry 4`). 16건이 A 의 목록과 같게 나왔다 — 6건은 첫 재검에서, 10건은 둘째 재검에서(그중 7건은 그 첫 회 · 다른 레인의 census 가 끝나 load1 이 9 로 내려간 때다). 1건(J2ME `6aefa71fd645`)은 마지막 회에서도 A 끼리 3번째 장에서 갈렸다(시간으로 움직이는 판). 이 한 건은 «같다» 고도 «다르다» 고도 말하지 못한다.
- nopaint 9 = 픽스처 zip 3 + A 도 B 도 한 장도 그리지 않은 6건(J2ME 3 · KTF 2 · LGT 1). 1차 출력에서는 zip 3건이 `error` 로 찍혔다 — 프레임 목록이 없는 결과 줄(화면이 생기기 전에 끝난 실행)을 «안 그림» 으로 읽게 고쳤다.
- ★재검을 넣게 된 이유: A 두 번은 한 빌드가 내는 것의 작은 표본이다. 박자가 둘인 판은 아무것도 바뀌지 않아도 넷에 한 번 «A = A 이고 B ≠ A» 로 나온다. 또 재검 도중 판정 결함 하나가 드러나 고쳤다 — A 끼리 첫 장부터 갈리던 SKT 한 판이, 그 회차의 A 두 번이 우연히 같자 mismatch 로 뒤집혔다. A 가 스스로 갈리는 자리를 그 회차의 두 번이 아니라 전 회차의 A 목록에서 찾게 했다(`selftest` 에 그 사례).
- **최종 커밋(`815167a11`)의 검증기로 한 번 더**(스윕 뒤에 더한 것이 켜진 길에만 닿는지): J2ME 120 + SKT 48 = 168건(`--retry 2` · load1 56 ~ 88) — mismatch 0 · same 151 · subset 2 · alike 12 · nopaint 3.
- 원자료(sha12 와 해시뿐 · 이름 · 경로 없음): `~/orchestrator/reports/evidence/wie-featurephone-demo-hd-render-engine-key/frame-parity-*.rows.jsonl`.

### 6. 돌연변이 — 키 판정을 «아무 MIDlet 이나 켜짐»으로

`render_scale` 의 마지막 팔 `_ => 1` 을 `_ => 2` 로 바꿨다.

- 저장소 안 축: `cargo test -p wie-j2me --lib` — **3 FAILED**(`a_jar_without_the_line_is_drawn_as_it_always_was`: `(480, 640, 2)` ≠ `(240, 320, 1)` · `only_the_exact_line_asks_for_a_render_scale` · `the_line_draws_the_same_jar_at_the_scale`). 원복 뒤 7 passed · 파일 해시가 돌연변이 전과 같다.
- 계약 검사: `check-engine-contract.mjs` §4f 도 같은 줄(`_ => 1`)을 본다.

- 코퍼스 축: 돌연변이 검증기(release)를 B 로 놓고 같은 도구를 J2ME 묶음에 돌렸다(`--retry 2` · 임대 1건 25분). 그 안에 잰 **63건이 63건 전부 mismatch** — A `240x320:…` ↔ B `480x640:…`(첫 장부터 크기가 다르다). 재시도 두 번에도 그대로다. 남은 105건은 돌리지 않았다.

### 7. 비용 — 브라우저(wasm) · 보고 0626 과 같은 자

- 자: `scripts/present-path-instrument.mjs` 로 이 브랜치(`b9e07d62b`)의 스크래치 사본을 계측 빌드로 만들어 `scripts/build-wasm.sh` 로 짓고, `node scripts/audio-probe.mjs --json --isolated --secs 30 --jobs 3 --wasm <계측 빌드> <jar 셋>` — headless Chromium · 셸과 같은 호출 꼴 · 시계 5 µs. 표본은 시험 데모다: 첫 키(탐침이 700 ms 마다 누른다)부터 같은 화면을 쉬지 않고 다시 그린다. 세 jar 를 **같은 순간에** 띄우고, 꺼짐 jar 를 매번 같이 넣어 그 실행의 꺼짐을 1 로 삼는다.
- 캔버스 복사 = `presentPath.usPerPaint`(`WebScreen::paint` 한 번 · 0626 의 M1). 한 장 그리기 = 틱 안 시간 ÷ 장수 − 복사(`usPerPaint × 100 ÷ shareOfTickPct − usPerPaint`) — 게임의 `paint()` 를 JVM 이 도는 값과 엔진이 그리는 값이 같이 들어 있다. 메모리 = 끝의 wasm 메모리 − 같은 실행의 꺼짐.
- 3회(1 · 3회 = 꺼짐 · 2 · 3 / 2회 = 꺼짐 · 3 · 4 · load1 17 ~ 20 · 장수는 30 s 에 3,355 ~ 3,374 장으로 넷이 같다).

| | 화면 | 한 장 그리기 ms(회별) | 배수 | 캔버스 복사 ms(회별) | 배수 | 한 장 합 ms | 배수 | wasm 메모리 MiB(꺼짐 대비) | 복사 중 할당 B/장 | 틱 안 시간 % |
|---|---|---|---:|---|---:|---:|---:|---|---:|---:|
| 꺼짐 | 240×320 | 0.83 · 0.85 · 0.85 | 1 | 0.16 · 0.16 · 0.16 | 1 | 1.0 | 1 | 4.88 | 1,051 | 11.1 ~ 11.3 |
| k=2 | 480×640 | 1.46 · 1.50 | 1.77 | 0.59 · 0.59 | 3.60 ~ 3.65 | 2.1 | 2.1 | 7.50(+2.63) | 2,286 | 23.0 ~ 23.4 |
| k=3 | 720×960 | 2.55 · 2.60 · 2.59 | 3.06 ~ 3.09 | 1.28 · 1.32 · 1.28 | 7.79 ~ 8.15 | 3.9 | 3.8 | 12.00(+7.13) | 3,702 | 43.0 ~ 43.9 |
| k=4 | 960×1280 | 4.16 | 4.91 | 2.33 | 14.45 | 6.5 | 6.4 | 18.19(+13.31) | 5,297 | 73.0 |

- 복사는 화소 수(4 · 9 · 16배)보다 조금 덜 는다 — 고정 몫(`new ImageData` · `drawImage` 약 20 µs)이 있어서다. 변환(RGBA 로 옮기기)과 `putImageData` 는 화소 수를 그대로 따른다(k=3: 115 → 983 µs · 28 → 281 µs).
- 그리기는 화소 수보다 훨씬 덜 는다(k=3 에서 9배 화소에 3.1배) — JVM 이 `paint()` 를 도는 값은 그대로이고, 채움은 행 단위로 쓴다.
- 메모리의 늘어난 몫은 화면 이미지(논리 화소당 4 × k² B) · 표출 버퍼(같은 크기) · 게임이 만든 화면 밖 이미지다. 이 데모는 화면 밖 이미지가 104×48 하나뿐이다 — 화면 크기 버퍼를 따로 쥐는 게임(`GameCanvas`)은 한 장에 k=3 에서 2.6 MiB 를 더 쓴다.
- ★이 수는 데스크톱 Chromium 의 값이다. 저사양 기기에서는 재지 않았다. 장수(초당 약 112장)는 이 호스트에서 넷이 같았다 — 틱 안 시간이 73% 에 이른 k=4 도 박자를 지켰다.

**권장 k = 3.** ⑴ 기본 글자가 줄 높이 12 안에 논리 10⅔px 로 들어가 배치를 고치지 않아도 된다(k=2 는 논리 8px 로 작아져 `SIZE_LARGE` 로 옮기고 배치를 다시 짜야 한다) ⑵ k=4 보다 한 장 값이 0.59배 · 추가 메모리가 0.54배다 ⑶ 1080px 폭 기기에서 한 화소가 1.5 기기 화소다(꺼짐 4.5 · k=2 2.25 · k=4 1.125). k=4 는 글자가 종전의 90%(k=3 은 80%)로 가장 크고 올림 간격도 없지만 그 값을 치른다 — 저사양 기기에서 잰 뒤에 고를 값이다.

### 8. 캡처

`~/orchestrator/reports/evidence/wie-featurephone-demo-hd-render-engine-key/`:

- `probe-off-source.png`(240×320) · `probe-2x-source.png` · `probe-3x-source.png` · `probe-4x-source.png` — 검증기가 낸 원본 크기.
- `probe-*-shell1080.png` — 셸 표시 크기 흉내. 셸과 같은 순서(`player.tsx` `useCrispMirror`: `ceil(표시 폭 ÷ 원본 폭)` 배 최근접 확대 → 쌍선형(`imageSmoothingQuality = "low"`) 축소)를 같은 브라우저 엔진(Chromium 캔버스)으로 1080px 폭에 돌렸다. 스크립트는 그 디렉터리의 `shellsim.mjs`.
- `text-shell1080-off-2x-3x-4x.png` — 그 화면의 글자 네 줄을 꺼짐 · 2 · 3 · 4 순으로 쌓은 것.
- `text-zoom-source-pixels-off-2x-3x-4x.png` — 글자 확대 크롭. 원본 화소 하나를 네모 하나로 키웠다: 꺼짐은 가장자리가 회색 단계로 번지고, 켜짐 셋은 잉크색과 종이색 둘뿐이다.
- `dunoe-title-off.png` · `dunoe-title-3x-scratch-jar.png` — 두뇌 서바이벌 jar 에 키 한 줄만 단 스크래치 사본(저장소 밖 · 커밋하지 않았다)의 첫 화면. 좌표를 고치지 않고도 배치가 유지되는지 본 것이다 — 유지된다. 굵은 제목은 획이 둘로 갈라져 보인다(1px 옆에 한 번 더 그리는 `Arcade.bold` · §9).

### 9. 한계 · 남긴 것

- 안티앨리어싱 없음(계단이 k 배 잘아질 뿐).
- 고수준 화면(`Form` · `Alert` · `List` · 제목 줄 · 소프트키 줄)은 종전 글자 폭과 줄 높이 12 로 줄을 나누고 자리를 잡는다 — 켜지면 글자가 그보다 좁아 여백이 남는다. 두 체험 게임은 전체 화면 `Canvas` 만 쓴다.
- 1배 이미지(`createRGBImage` · 푼 파일)에 대고 그린 글자 · 삼각형은 종전 길로 그려진다. 켜진 게임에서 `Font` 가 답하는 폭과 그 글자의 실제 폭이 그때만 어긋난다.
- `from_jad_jar`(jad + jar)는 키를 jad 에서 읽는다. jar 만 올리는 길(`from_jar` — 셸이 쓰는 길)은 jar 의 manifest 에서 읽는다.
- `Arcade.bold`(같은 글자를 1px 옆에 한 번 더) · `Arcade.big`(글자를 읽어 스스로 키움)은 켜져도 동작하지만 모양이 좋지 않다 — 엔진이 대신 줄 것(`STYLE_BOLD` · `SIZE_LARGE`)을 넣었고, 바꾸는 것은 후속 티켓이다.
- 검증기 · census 가 보는 프레임은 켜진 jar 에서 k 배 크기다(`frame_richness` 등은 크기를 따라간다 · 확인한 것은 PASS 판정과 스크린샷뿐).
- 394건 스윕의 B 검증기는 첫 커밋 직전의 작업 트리에서 지었다. 그 뒤에 더한 것(포맷 · `fill_where` 의 인자 묶기 · `getRGB` 평균 · 삼각형 반올림 · 극단 좌표 방어)은 켜진 길만 건드린다. 최종 커밋으로는 J2ME · SKT 168건만 다시 돌렸고(§5) KTF · LGT 221건은 다시 돌리지 않았다 — 그 둘이 지나는 코드에서 스윕 뒤에 바뀐 줄은 없다.
- 비용(§7)과 캡처의 계측 빌드는 첫 커밋 `b9e07d62b` 다. 캡처는 최종 커밋의 검증기로 다시 떴다.
- 후속 제안 0(§Proposal threshold) — 두 게임에 줄을 다는 일은 이미 티켓이 있다.

### 10. 게이트

로컬 · 최종 코드(`815167a11`) 기준 · `build-slot run --`(short).

- `cargo fmt --all -- --check` — diff 0.
- `cargo clippy --all -- -D warnings` · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` · `cargo clippy --target wasm32-unknown-unknown -p wie_featurephone -- -D warnings` · `cargo +beta clippy --all -- -D warnings` — 넷 다 `Finished`.
- `RUST_MIN_STACK=4194304 cargo test --all` — rc=0 · 80묶음 · 1144 passed · 0 failed · 1 ignored.
- 웹 표면: `npm run audit` AUDIT PASSED · `bash scripts/build-wasm.sh`(`wie_web_bg.wasm` 12,720,887 B · 글루 41,832 B) · `node scripts/check-engine-contract.mjs` 146 pass · 0 violation(§4f 2항 포함) · `node scripts/contract-roundtrip.mjs` rc=0 · 86항 ✓ · `node scripts/check-engine-runner-fixtures.mjs` OK · `node scripts/check-worklog-json.mjs` OK · `node scripts/check-docs-report-serial.mjs` OK(연번 0660 · 0661 은 열린 #691 · #692 가 먼저 잡아 0662 로 옮겼다) · `node scripts/check-doc-liveness-parity.mjs` OK · `node scripts/player-data.mjs` OK · `node scripts/frame-parity.mjs selftest` 17/17.
- 엔진 러너 블록(`AGENTS.md` ENGINE-RUNNER)의 J2ME 픽스처 둘은 이 회차에서 세 축(§5 ⑴ · ⑵ · ⑶)으로 돌았다. KTF · LGT 픽스처는 `cargo test --all` 의 `test_helloworld` · `test_key_reach` 와 브라우저 왕복 E · F · G 가 돈다.

**게임 쪽 적용 안내**: `demo/hd-render-probe/README.md` 의 같은 이름 절(manifest 줄 · 좌표 · 글자 폭 · 큰 글자와 굵은 글자 · 이미지 규약 · 하지 말 것).

**게임 파일명 유입**: `node scripts/corpus-name-inflow.mjs`(이 브랜치가 더하거나 고친 29파일 · 모집단 stem 458개) — 유입 8건(BOUNDED · 10회 / 8쌍) + 판단 필요 0건(SUFFIX-ATTACHED). 열 회 모두 이 브랜치가 고친 세 파일(`wie-backend/src/system.rs` 2 · `wie-midp/…/lcdui/display.rs` 4 · `wie_cli/src/bin/wie_validate.rs` 4)에 **main 에 이미 있던 주석**이다 — 같은 네 이름을 `origin/main` 의 그 세 파일에서 세면 같은 수가 나오고, 이 브랜치가 더한 줄(`git diff origin/main...HEAD` 의 `+`)에는 0회다. 새로 들어온 이름 0.

<!-- corpus-name-inflow v1 subjects=29 tree=7a65caaa5c33e504 B=10/8 P=5/1 S=0/0 -->
