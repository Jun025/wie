## [2026-12-31] KTF 판 `5cb2f7a4c1b7` 의 화면이 처음부터 끝까지 세로줄로 깨지던 원인을 찾아 고쳤다 — 엔진이 `MC_grpCreateImage` 의 그림을 32bpp 로 두고 있었고, 이 판은 그 버퍼를 화면과 같은 16bpp 로 스스로 읽는다. 등재된 KTF 세 판도 같은 원인에 걸려 있었다 (wie-featurephone-5cb2f7a4c1b7-garbled-screen-render-rootcause)

**무엇을**: `MC_grpCreateImage` 가 만드는 그림을 화면과 같은 16bpp(RGB565)로 두고, 투명은 옆의 8bpp `mask` 에 둔다. LGT 는 `docs/report/0462` 에서 같은 것을 제 래퍼로 고쳐 두었다 — 그 변환을 공용 `create_wipi_image`(`wie-wipi-c/src/api/graphics/image.rs`)로 옮기고 LGT 래퍼를 지웠다. `MC_grpDrawImage` 는 이제 그리는 부분만 게스트 메모리에서 읽는다(`FrameBuffer::region_image`). 지원 목록에 이 판의 행 하나(`playable`)와 이용자 소식 세 건을 넣었다.

**왜**: 발권 `wie-featurephone-5cb2f7a4c1b7-garbled-screen-render-rootcause`(검수 `wie-featurephone-intake-list-rows-20261231` F1). 이용자가 보관함에 올린 판이고, 판은 멈추지 않는데 글자와 그림을 읽을 수 없어 목록에서 빠져 있었다.

**사용자 영향**: 이 판의 안내문 · 제목 · 대화 · 게임 화면이 또렷하게 나온다. 등재된 KTF 세 판도 달라진다 — `23919eb33365` 는 로고와 배경 그림이, `3151fdc167b6` 은 제목 그림과 아이콘이 세로줄 무늬 대신 제 그림으로 나오고, `33801c1ba14f` 은 제목 화면의 하늘이 짙은 파랑 대신 판이 고른 밝은 하늘색으로 칠해진다. 등재된 KTF · LGT 347판 가운데 나머지 343판은 같은 실행의 화면이 한 장도 달라지지 않았다(§4). SKT · J2ME 는 이 길을 타지 않는다.

### 1. 다시 만들기

`origin/main`(`76de371c9`)에서 release `wie_validate` 를 새로 지어 묶음의 파일을 그 자리에서 읽었다(스크래치의 심링크 · 복사 0 · `WIE_AOT=off` · `--inject` 27키 · `build-slot` 임대). `PASS` · 27/27 주입 · paints 712 이고, 캡처 28장이 묶음의 판정 캡처와 같은 모양으로 깨져 있다. 첫 안내문의 글자부터 읽을 수 없으니 한 그림의 문제가 아니다.

### 2. 어디서 갈리는가 — 관측

같은 27키 실행에서 `RUST_LOG=wie_wipi_c::api::graphics=debug` 로 센 호출 수다.

| | `5cb2f7a4c1b7`(깨짐) | `33801c1ba14f`(대조군) |
|---|---|---|
| `MC_grpCreateImage` | 65 | 35 |
| `MC_grpGetImageFrameBuffer` | 65 | 1 |
| `MC_grpDrawImage` | **0** | 19,898 |
| `MC_grpCopyFrameBuffer` | 52 | 0 |
| `MC_grpGetDisplayInfo` · `MC_grpGetScreenFrameBuffer` | 1 · 1 | 0 · 1 |

- **화면 버퍼 형식은 두 판이 같다.** 화면 정보(`get_display_info`)와 화면 버퍼는 16bpp · 줄 폭 = 폭 × 2 이고 화면 크기는 둘 다 240×320 이다. 갈리는 자리가 아니다.
- **이 판은 그림을 한 번도 API 로 그리지 않는다.** 만든 그림 65개 전부의 버퍼를 `MC_grpGetImageFrameBuffer` 로 받아 스스로 읽는다. 대조군은 `MC_grpDrawImage` 로 그린다.
- **엔진이 그 버퍼를 32bpp 로 두고 있었다.** `create_wipi_image` 는 해독한 ARGB 를 그대로 `FrameBuffer::from_image` 에 넘겼다(레코드의 `bpp` 32 · `bpl` = 폭 × 4). 되돌린 트리에서 새 시험이 `left: (32, 8)` · `right: (16, 4)` 로 그 값을 낸다(§5).
- **16bpp 로 두면 같은 실행의 화면이 또렷해진다.** 바꾼 것은 그 저장 형식 하나이고, 같은 27키 실행의 28장에서 안내문의 한글 · 제목 로고 · 들판과 캐릭터가 읽힌다. 원인을 그 자리로 고정한 것은 이 개입이다.
- 깨진 모양도 그 읽기와 맞는다: 4바이트 화소 하나를 2바이트 화소 둘로 읽으면 그림의 왼쪽 절반이 가로로 두 배 늘어나고 한 열 걸러 다른 값이 된다. 이 줄은 모양에서 읽은 풀이다(바이트 단위로 대조하지는 않았다).

**대조군도 같은 원인에 걸려 있었다.** `33801c1ba14f` 은 부팅 때 화면을 `MC_grpEncodeImage` 로 그림으로 만들어 그 그림의 버퍼를 뒷버퍼로 쓴다. 그 버퍼가 32bpp 여서 `FrameBuffer::pixel_to_color` 가 판의 16비트 색을 RGB888 로 읽었다. 판이 `MC_grpGetPixelFromRGB(0x33, 0x99, 0xff)` 로 고른 하늘색이 종전에는 `(0, 53, 222)` 로, 고친 뒤에는 `(49, 154, 255)` 로 칠해진다(두 실행의 호출 인자는 같다). 검수가 «또렷하다»고 본 것은 맞다 — 무늬가 아니라 색만 달랐다.

### 3. 고친 것

- `create_wipi_image` 가 해독한 그림을 RGB565 로 저장한다. 투명한 화소도 제 색을 그대로 갖고(판이 그 색을 스스로 투명 키로 쓴다 — 0462), 알파는 불투명하지 않은 화소가 하나라도 있을 때 8bpp `mask` 로 간다. 그리는 길(`draw_image` · 화소 연산 블릿)은 그 `mask` 를 이미 읽고 있었다.
- LGT 의 `create_image` 래퍼를 지웠다. 하던 일이 공용 함수로 옮겨 가 표의 항목이 공용 `create_image` 를 바로 가리킨다. LGT 의 기존 시험 `wipic_create_image_stores_images_as_rgb565_with_an_alpha_mask` 는 그대로 통과한다.
- 한 판 전용 조정은 없다. 장부(`docs/contracts/runtime-adjustments.tsv`)에 올린 행 0.
- **그리기 값**: `mask` 가 붙은 그림을 그릴 때마다 그림 전체를 ARGB 로 다시 만드는 종전 LGT 길이 KTF 에도 실리자, 같은 에뮬레이션 실행의 엔진 CPU 가 늘었다. `draw_image` 가 그릴 부분만 읽게 바꿔 되돌렸다(`Canvas::draw` 가 읽는 범위가 `[sx, sx + w) × [sy, sy + h)` 안이라는 것은 그 함수의 범위 계산에서 읽었다).

  | 판(`MC_grpDrawImage` 호출 수) | main | 저장 형식만 바꿈 | 부분만 읽음(이 PR) |
  |---|---|---|---|
  | `3151fdc167b6` KTF (34,631) | 3.23 s | 4.04 s | 3.15 s |
  | `33801c1ba14f` KTF (21,857) | 1.58 s | 1.73 s | 1.53 s |
  | `46b2238f87a6` KTF (183,992) | 1.82 s | 1.90 s | 1.86 s |
  | `7e2247bdf565` KTF (24,205) | 1.08 s | 1.14 s | 1.08 s |
  | `0baceb1dfe9c` LGT (69,995) | 0.83 s | 0.81 s | 0.81 s |

  user CPU 초 · 같은 `--emulated-clock` 27키 실행 · 세 바이너리를 번갈아 3회씩의 평균 · release · `WIE_AOT=off` · load1 14 ~ 16. 한 판 안의 세 값은 서로 ±0.05 s 안에서 되풀이됐다. 브라우저(wasm)에서는 재지 않았다.

### 4. 다른 등재 판 — 표본이 아니라 KTF · LGT 전부

목록의 KTF 269판 · LGT 78판(코퍼스에 있는 것 전부 · 347판)을 main 바이너리와 이 PR 바이너리로 한 번씩 돌려 캡처를 바이트로 견줬다. `--emulated-clock --inject`(27키 · 에뮬레이션 20초) · `WIE_AOT=off` · 동시 3 · `build-slot --long` 임대 한 건씩(3분 · 15분 · 4분). 그 시계에서는 같은 바이너리의 같은 실행이 호스트 부하와 무관하게 같은 화면을 낸다(`docs/report/0734`). 캡처는 모두 8,966장이다 — 310판은 28장씩, 35판은 판이 스스로 끝나 1 ~ 24장, 2판은 오류로 끝나 0장(두 바이너리에서 같은 결과 · 화면으로 견줄 것이 없다).

- **343판은 전 캡처가 같고** 실행의 수치(result · stop · paints · ticks · 주입 수 · 에뮬레이션 시간)도 같다(캡처 0장인 2판은 수치만 같다).
- 「저장 형식만 바꾼 바이너리」와 「부분만 읽는 바이너리」는 **347판 전부 같다** — 그리기 길을 바꾼 것은 화면을 한 장도 움직이지 않았다.
- 달라진 4판:

  | 판 | 달라진 캡처 | 눈으로 본 것 |
  |---|---|---|
  | `23919eb33365` KTF | 27 / 28 | 종전: 회사 로고가 뭉개진 띠, 저장 칸 화면의 제목과 배경 그림이 격자 무늬. 지금: 로고와 글자, 배경 그림이 또렷하다. 이 판도 `MC_grpDrawImage` 0 · `MC_grpGetImageFrameBuffer` 71 이다 |
  | `3151fdc167b6` KTF | 21 / 28 | 종전: 제목 그림 자리에 노란 격자 상자, 메뉴의 아이콘 셋이 노란 격자. 지금: 제목 그림과 아이콘이 제 그림이다 |
  | `33801c1ba14f` KTF(대조군) | 5 / 22 | 제목 화면의 하늘색뿐(§2). 나머지 17장은 같다 |
  | `0606d43702e7` LGT | 1 / 28 | 한 장에서 이용 등급 표지의 세 귀퉁이 화소 3개. 종전 값 가운데 둘이 `0x00ff` · `0xff00` 이고 지금은 셋 다 0 이다 |

- LGT 한 판의 화소 3개: 그리기 호출의 인자는 두 실행이 한 줄도 다르지 않다. 종전 값 둘은 `mask` 의 바이트(0xff · 0x00)를 16비트 화소로 읽은 값과 같은 꼴이다 — 판이 그림 버퍼의 끝을 넘어 읽고, 그 옆에 놓인 것이 할당 순서가 바뀌며 달라졌다는 것이 내 풀이다. 확인하지는 않았다.
- 앞의 세 판은 목록에 `playable` · 알려진 문제 0건으로 올라 있다. 행은 바꾸지 않았다(고친 뒤에 행이 말하는 것과 맞는다).
- 이 창이 못 보는 것: 판마다 첫 20초 · 27키까지다. 더 깊은 화면은 보지 않았다.
- 그림을 만드는 판은 347판 가운데 62판, 그 버퍼를 받는 판은 17판(KTF 7 · LGT 10)이다.

### 5. 회귀 시험

`wie-wipi-c` 의 `an_image_is_stored_as_the_display_pixels_a_title_reads_and_draws`: 2×1 PNG(불투명 `#123456` · 투명 자홍)를 `create_image` 에 넣고 — ⑴레코드가 16bpp · 줄 폭 4 이고 화소가 `[0x11aa, 0xf81f]` 로 읽히며 `mask` 가 `[0xff, 0]` 이다(`5cb2f7a4c1b7` 의 읽기) ⑵그 버퍼에 16비트 색 `0x34df` 로 `fill_rect` 하면 그 값이 그대로 놓인다(`33801c1ba14f` 의 하늘) ⑶`draw_image` 가 부분만 읽어도 가려진 화소는 대상에 닿지 않는다(위치 셋). `image.rs` 를 main 의 것으로 되돌리면 `left: (32, 8)` · `right: (16, 4)` 로 red 다.

### 6. 고친 판의 판정 · 목록 행

판정 도구(`scripts/intake-verify.mjs`)를 고친 엔진(`5849aad66`)으로 다시 돌렸다. 종전 판정의 캡처 네 장은 지우기 전에 묶음 안 `before-4a0dc9dc/` 로 옮겨 두었다(묶음 밖으로 나간 것 0).

- **`--force --emulated-clock`(대본 없음)**: `needs-play [play-not-reached]`. 화면이 읽히게 되자 도구의 일반 키 순서가 340초 뒤로 새 화면을 내지 못한다(서로 다른 화면 12 · 이어 260초 같은 화면). 깨진 화면에서는 그 판별이 무늬에 속아 `playable` 이 나왔던 것이다. 일반 키는 방향키를 짧게만 눌러 캐릭터가 들판 왼쪽에 서 있다.
- **손으로 한 걸음씩**(`scripts/play-step.mjs` · 에뮬레이션 시계 · 42번 봄): 안내문 → 이용 등급 → 제목 → 빈 저장 칸 → 캐릭터 고르기 → 튜토리얼 «아니오» → 줄거리와 마을 장면 → 대화 → 조작이 돌아오면 오른쪽 방향키를 길게 눌러 마을 아랫길을 걷는다. 튜토리얼 «예» 쪽도 봤다 — 오른쪽으로 걸어 선생에게 닿으면 «좋아! 잘했다!!» 로 넘어간다. 그 뒤의 «위로 올라와 보렴» 은 1 · 2 · 3번 키를 짧게 눌러서는 오르지 못했고 거기서 접었다(길게 누르기는 해 보지 않았다).
- **`--keys <대본> --emulated-clock`**: `playable` · 사유 0 · `row_check` 0건. 플레이 창 600초의 마지막 새 화면이 510초(서로 다른 화면 21) · 장시간 600초 `ok`(서로 다른 화면 14) · 축 여섯 `ok`. 대본으로 닿은 판정이라 `progress` 칸은 행에 싣지 않는다(계약의 규칙).

대본(키 이름과 간격뿐 · 묶음의 `verify.json` `play.recipe` 에도 있다):

```
WAIT:5 OK:3 OK:3 OK:3 OK:3 OK:3 OK:3
RIGHT:1 OK:3
OK:3 OK:3 OK:3 OK:3 OK:3 OK:3 OK:3 OK:3 OK:3
WAIT:20 WAIT:20 WAIT:20 WAIT:20
OK:8 ×32
RIGHT:4:3 RIGHT:10:4 RIGHT:10:4
```

대화의 간격 8초는 읽는 속도로 잡은 것이다. 3초로 넘기면 같은 길이 234초에 조작이 돌아오고 마을 끝에 258초에 닿는다 — 그 뒤 일반 키가 새 화면을 내지 못하면 도구의 「마지막 3분의 1」 규칙에 걸린다. `docs/keys/` 에는 넣지 않았다(이름에 sha12 가 든 대본은 주간 진도 감시가 벽시계로 돌린다 — 그 등록은 이 회차의 일이 아니다).

**전후 캡처 네 장**(전부 `~/.local/share/fp-intake/5cb2f7a4c1b7*/` 아래 · 240×320 원본을 그 자리에서 열었다):

| 단계 | 전(`4a0dc9dcf`) | 눈으로 본 것 | 후(`5849aad66`) | 눈으로 본 것 |
|---|---|---|---|---|
| 첫 화면 | `before-4a0dc9dc/first-screen__B_t029.0.png` | 읽을 수 없다 — 주황 점 무늬 덩어리 | `verify/B/5cb2f7a4c1b7__t029.0.png` | 읽힌다 — 주황 글씨 «[팝업해제] 대기화면에 설정된 컨텐츠를 …», 아래 «PRESS ANY KEY» |
| 메뉴 | `before-4a0dc9dc/menu__A_01_OK.png` | 읽을 수 없다 — 흰 바탕에 격자로 부서진 큰 글자 조각 | `verify/A/5cb2f7a4c1b7__01_OK.png` | 읽힌다 — 회사 로고와 그 아래 통신사 띠. 메뉴가 아니라 첫 키 직후의 로고 화면이다 |
| 플레이 | `before-4a0dc9dc/play__P_t440.0.png` | 읽을 수 없다 — 화면 전체가 세로줄 무늬 | `verify/P/5cb2f7a4c1b7__t510.0.png` | 읽힌다 — 마을 위에 뜬 «열쇠» 창(칸 16개 · 손가락 커서 · «SELECT: OK» · «BACK: CLR») |
| 마지막 | `before-4a0dc9dc/last__L_t580.0.png` | 읽을 수 없다 — 격자 무늬 조각 | `verify/L/5cb2f7a4c1b7__t580.0.png` | 읽힌다 — 마을 길의 인물들과 아래 대화 상자의 한글 석 줄 |

제목 메뉴(«게임시작»)와 저장 칸 · 캐릭터 고르기 · 튜토리얼 물음 · 줄거리 글 · 대화는 손으로 걸을 때 한 장씩 봤고 전부 읽혔다.

**행**: `docs/contracts/featurephone-public-data.md` §4 의 한 줄 그대로다(손 편집 0).

```
$ node scripts/player-data.mjs add-rows <묶음>/compat-row.json
add-rows: 1 rows added (5cb2f7a4c1b7=playable KTF "…") -> docs/player-data/compat.json     rc=0
$ node scripts/content-key.mjs write
content-key write: 435 of 435 rows keyed from the corpus (0 not on disk, left as they were)   rc=0
$ node scripts/content-key.mjs check
content-key check: 435 rows · 435 on disk
  committed contentKey == native: 435/435
  native == wasm identify() (contentKey · platform · model): 435/435
  row platform/model == identify(): 435/435                                                  rc=0
$ node scripts/player-data.mjs
player-data OK — 435 titles · status {"playable":428,"limited":5,"not-yet":2} · platform {"J2ME":1,"KTF":273,"LGT":79,"SKT":82} · 240 updates   rc=0
$ node scripts/check-compat-revert.mjs
compat-revert: OK — main 에서 받은 행을 받기 전 값으로 되돌린 필드 0 (fork 76de371c → mb 83363e79) · 착지 기준 바뀐 행 0
```

같은 게임이 목록에 있는지: `contentKey` 가 같은 행 0 · 같은 이름의 행 0(같은 시리즈의 다른 편 세 행은 다른 게임이다). 새 게임 줄로 들어갔고 있던 행은 움직이지 않았다. `main` 이 그 사이 PR 787 을 받아(`83363e791`) 이 브랜치에 머지로 들인 뒤 그 위에 넣었다 — 판정의 엔진 핀(`5849aad66`)이 브랜치의 조상으로 남도록 리베이스하지 않았다.

**이용자 소식 세 건**(`docs/player-updates/2026-12-31-*.json`): 이 판의 등재 한 건(`new-support`) · 그림이 깨지던 두 판 한 건(`fix`) · 하늘색이 달랐던 한 판 한 건(`fix`). 할 말이 달라 나눴다.

### 7. 게이트

```
rc=0 :: cargo fmt --all -- --check
rc=0 :: cargo clippy --all -- -D warnings
rc=0 :: cargo clippy --target wasm32-unknown-unknown -- -D warnings
rc=0 :: cargo clippy --target wasm32-unknown-unknown -p wie_featurephone -- -D warnings
rc=0 :: cargo +beta clippy --all -- -D warnings
rc=0 :: env RUST_MIN_STACK=4194304 cargo test --all          # 1225 passed · 0 failed · 1 ignored
```

엔진 러너(`AGENTS.md` «ENGINE-RUNNER»): `draw_j2me.jar` · `helloworld_ktf.zip` · `helloworld_lgt.zip` `PASS` · `keydraw_ktf.zip` · `keydraw_lgt.zip` `--inject --expect-last-frame` `PASS` · rc 0(27/27 · paints 79 · 55) · `text_j2me.jar` `PASS`. beta 는 로컬 한 줄이 그물이다(PR 의 beta 다리는 빈 통과).

### 8. 한계 — 보지 않은 것

- 실기의 그림 형식에 대한 직접 자료는 없다. 근거는 판들의 행동이다(네 판이 그 버퍼를 16bpp 로 읽거나 쓴다 · LGT 는 0462).
- 그림을 `MC_grpCopyFrameBuffer` 의 **원본**으로 넘기고 화소 연산을 걸지 않는 판은 이제 투명한 자리도 그 색으로 복사된다(종전에는 32bpp 의 알파가 걸러 줬다). 347판의 20초 창에서 그 때문에 달라진 화면은 0장이고, 그 밖은 모른다.
- LGT 의 다른 그림 길(`wie-lgt/src/runtime/wipi_c/graphics.rs` 의 `create_image` — 32bpp 를 그대로 둔다)은 건드리지 않았다. 거기에 같은 증상이 있는지는 보지 않았다.
- 판정 도구의 `render: ok` 는 깨진 화면도 통과시킨다(검수 F5). 이 회차는 그것을 바꾸지 않았다 — 등재돼 있던 세 판이 그 사각에 있었다는 사실만 더한다.
- 이 판의 일반 키 실행은 `needs-play` 다. 주간 감시가 이 행을 일반 키로 다시 재면 `progress` 는 `stuck` 으로 읽힐 수 있다(그 축은 `status` 에 들지 않는다).
- 브라우저에서 이 판을 돌려 보지 않았다. 본 것은 `wie_validate` 의 캡처다.

후속 제안 0.

### 9. 게임 파일명 유입

- `node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 9파일의 본문 전체 · 커밋 뒤에 쟀다): 유입 1100회 / 344쌍(BOUNDED · 이 절이 픽스처 이름을 한 번 더 적어 절을 쓰기 전의 1094회에서 여섯이 늘었다) · 판단 필요 56회 / 17쌍(SUFFIX-ATTACHED) · PREFIX-EMBEDDED 0회 / 0쌍.
- 그 수는 거의 전부 이 회차 앞부터 있던 글이다 — `compat.json`(목록이 싣는 이름)과 `wie-lgt/src/runtime/wipi_c.rs` · `wie-wipi-c/src/api/graphics.rs` 의 종전 주석. 이 회차가 더한 줄에 걸린 것은 이 문서 §7 의 시험 픽스처 이름 여섯(`draw_j2me` · `helloworld_ktf` · `helloworld_lgt` · `keydraw_ktf` · `keydraw_lgt` · `text_j2me`)뿐이고, 저장소에 커밋된 픽스처이지 게임이 아니다. SUFFIX-ATTACHED 17쌍은 모두 `compat.json` 의 종전 행이다.
- 새 행의 `title` · `fileTitle` · `game` 칸은 계약대로 파일이 적은 이름이다(그 파일은 코퍼스에 없어 도구의 목록에 없다). 이 문서 · 소식 · 커밋 · PR 본문에는 게임 이름을 적지 않았고 sha256 은 앞 12자까지다.

<!-- corpus-name-inflow v1 subjects=9 tree=153d02565414bcf2 B=1100/344 P=0/0 S=56/17 -->
