## [2026-12-02] 그리기 경로(0618)의 시험 구멍 둘을 잠근다 — «반투명만 있는 행» · 글리프 보관 — 그리고 0618 의 빈 줄 · 틀린 서술을 고친다 (wie-fpperf-a1c-graphics-test-locks-partial-alpha-row-and-glyph-cache)

**무엇을**: A1(PR #650 · `docs/report/0618`)이 착지시킨 그리기 경로 최적화 가운데 시험이 지키지 않던 두 자리에 시험을 두고(검수 F1 · F7), 0618 과 그 worklog · 코드 주석의 빈 줄과 틀린 서술을 고쳤다(F2 · F3 · F5 · F6). 제품 코드는 주석 한 덩이만 바뀐다 — 동작 변경 0.

**왜**: 게이트② 검수가 개악 5종 가운데 하나(`draw` 의 «대상 행을 읽을지» 조건을 `a == 0` 으로)가 전 스위트 green 으로 살아남는 것을 보였고, 글리프 보관은 통째로 빼도 어떤 시험도 red 가 아니었다. 둘 다 A1 이 얻은 값(행 단위 입출력 · 글자당 래스터 1회)을 다음 손질이 조용히 되돌릴 수 있는 자리다.

**사용자 영향**: 없다(시험 · 문서 · 주석). 「업데이트 소식」 없음.

### 1. F1 — «반투명만 있고 완전 투명은 없는 행»

- `test_draw_and_fill_rect_reach_the_image_a_row_at_a_time` 의 원본(5×4)은 섞는 행마다 알파 0 픽셀이 들어 있었다(알파가 0 · 128 · 255 로 돈다). 그래서 «불투명하지 않은 픽셀이 있는 행만 대상을 읽는다»(`color.a != 255`)를 «완전 투명 픽셀이 있는 행만»(`color.a == 0`)으로 바꿔도 읽는 행 수와 픽셀이 그대로였다.
- 고침: 3행을 알파 128 만으로 채웠다. 섞는 행이라는 점은 같아서 표의 기대값(`rows` · `reads`) 6줄은 그대로다.
- 개악 `a != 255` → `a == 0`(`canvas.rs` 의 `draw`): `cargo test -p wie-backend --lib` **rc=101** — 그 시험 1건 FAILED(151 passed · 1 failed). 3행을 지나는 첫 회차(`draw at (1, 1) from (0, 0)`)에서 픽셀 대조가 먼저 어긋난다.

### 2. F7 — 글리프 보관

- 새 시험 `test_font_rasterizes_a_character_once`(`canvas.rs` 단위 시험): 같은 문자열(서로 다른 글자 3 · 글자 5)을 `draw_text` 로 두 번 그린 뒤 보관 칸이 3인지 보고, 폰트와 그 사본에서 글자 10개의 글리프를 받아 **쥔 채로** 서로 다른 할당의 수를 센다. 래스터 한 번이 글리프 할당 한 번이므로, 쥐고 있는 글리프들의 서로 다른 주소 수가 래스터 횟수다 — 3이어야 한다. (쥐지 않으면 풀린 주소가 다시 쓰여 수가 줄어 보인다.)
- 사본(`Font::clone`)이 같은 보관을 쓰는 것도 같이 잠긴다 — WIPI-C `drawText` 는 그릴 때마다 폰트의 사본을 뜬다(`wie-wipi-c` `primitives.rs` 의 `platform().font().clone()`). 사본마다 보관이 따로면 그 길은 매번 래스터다.
- 개악 둘, 같은 명령:
  - 보관에서 찾지 않는다(매번 래스터 · `glyph()` 의 조회 3줄 삭제): **rc=101** — 그 시험 1건 FAILED(서로 다른 할당 10 ≠ 3).
  - 보관에 넣지 않는다(`insert` 1줄 삭제): **rc=101** — 그 시험 1건 FAILED(보관 칸 0 ≠ 3).
- 되돌린 파일은 개악 전 사본과 바이트가 같고(`cmp`), 그 트리의 게이트가 §4 다.
- 기존 대조 시험은 손대지 않았다: `tests/font.rs` 의 래스터 해시 `0x1026f6f7ab03dc46` · `text_bounds_is_the_box_draw_text_touches` · WIPI-C 영역 스윕 · `test_draw_preserves_sources_for_overlapping_copy_and_xor`.

### 3. 문서 · 주석

- **F3 — 글리프 보관의 상한.** `canvas.rs` 의 `ponytail:` 주석 · 0618 §4 · worklog `limits` 가 «폰트의 글리프 수가 상한» 이라 적었으나 틀렸다. 키가 글자라 폰트에 없는 글자도 글자마다 `.notdef` 상자(6×13 = 78 B)의 사본을 한 칸씩 쓴다. 잰 값(번들 폰트 `assets/neodgm.ttf` · `FONT_SIZE` · 커밋하지 않은 일회용 시험):

  | 그린 글자 | 칸 | coverage 합 | 그중 `.notdef` | 칸의 머리(약 80 B × 칸) | 합 |
  |---|---:|---:|---:|---:|---:|
  | 한글 음절 전부(U+AC00 ~ U+D7A3) | 11,172 | 1,721,795 B | 0 | 약 0.9 MB | 약 2.6 MB |
  | BMP 전부(제어 문자 제외) | 63,423 | 5,792,429 B | 51,055칸 · 3,982,290 B | 약 5.1 MB | 약 11 MB |

  칸의 머리 = `Glyph` 48 B + `Arc` 머리 16 B + 표의 칸 16 B(`size_of` 로 잰 값 · 표의 여유 칸은 뺐다). 한 글자의 값: 없는 글자 78 B · «가» 168 B. 종전 주석의 «한글 전부 약 2 MB» 는 coverage 만의 값이었다. 실제 게임이 60초에 그린 서로 다른 글자는 14 ~ 46자(0618 §5)라 지금 문제는 아니다 — 주석은 «그만큼 그리는 판이 나오면 상한을 두거나 글리프 id 로 키를 바꿔라» 로 남겼다.
- **F2 — 0618 §7 의 «결과는 회신에 적는다».** 작성자의 KTF 뒤 반 재실행 = 94 PASS / 1 FAIL · rc=1(떨어진 판이 첫 스윕과 다르다)로 채우고, 작성 회차에 없던 A 대조(검수가 잰 22쌍 · 어긋난 쌍 0)와 PR #650 의 CI(`CI_GREEN … 4건 전건 완료·성공`)를 0618 §10-1 에 적었다. 값의 출처는 작성 회차의 회신과 검수 회신(`reports/…a1….done.md` · `.review.md`)이고 이 회차가 다시 돌린 것은 없다.
- **F5** — 0618 §5 M2 표의 `3cc7a9b4cb15` 284 → 99 를 −65.0 → **−65.1** 로((284 − 99) ÷ 284 = 65.14%).
- **F6** — 0618 §5 의 wasm 문장(«예산 20,000,000 의 92.1%»)이 시작 핀 기준임을 그 줄에 적고, 착지한 main 의 값을 §10-1 에: 상한 16,000,000(`docs/contracts/featurephone-engine-contract.json`) · 릴리스 `engine-105b5c54` 의 `wie_web_bg.wasm` 12,568,744 B(78.6% · `gh release view` 로 다시 확인) · 직전 릴리스 `engine-d7032680` 12,562,063 B.
- 0618 은 착지한 기록이라, 고친 줄마다 §10-1 을 가리키게 하고 무엇이 달라졌는지는 §10-1 한 곳에 모았다.

### 4. 게이트 (로컬 · 별 워크트리 · `build-slot run --` short)

- `cargo fmt --all -- --check` rc=0 · `cargo clippy --all -- -D warnings` rc=0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` rc=0 · `cargo +beta clippy --all -- -D warnings` rc=0(beta 1.101.0-beta.3) · `RUST_MIN_STACK=4194304 cargo test --all` rc=0(74 스위트 · 1087 passed · 0 failed).
- 개악 3종 red → 되돌림 green: §1 · §2(명령 `cargo test -p wie-backend --lib` · 손대지 않은 기준 rc=0 · 152 passed).
- 엔진 러너 블록(`AGENTS.md` 그대로 · debug · 검증기 기본 엔진 — `canvas.rs` 를 만졌으므로): `draw_j2me.jar` · `helloworld_ktf.zip` · `helloworld_lgt.zip` PASS rc=0 · `keydraw_ktf.zip` · `keydraw_lgt.zip`(`--inject --expect-last-frame`) PASS rc=0 · `text_j2me.jar`(`--timeout 5`) PASS rc=0.
- `node scripts/check-worklog-json.mjs` OK · `node scripts/check-docs-report-serial.mjs` OK(연번 0628 · 열린 PR claim 충돌 0).
- wasm 빌드 · `contract-roundtrip.mjs` 는 로컬에서 돌리지 않았다 — `cfg(test)` 밖에서 바뀐 것이 주석뿐이다. PR 의 `contract` · `build-web` 잡이 돈다.

### 5. 한계 · 넣지 않은 것

- F7 의 시험은 «글자 하나에 래스터 한 번» 과 «사본이 보관을 나눠 쓴다» 를 잠근다. 보관의 **크기**(§3 의 상한)는 잠그지 않았다 — 없는 글자가 칸을 하나씩 쓰는 것은 지켜야 할 성질이 아니라 한계다.
- F2 의 smoke 수치는 인용이다. 이 회차는 smoke 를 돌리지 않았다(제품 코드 무변경).
- 검수의 나머지 발견(F4 · F8 ~ F11)은 이 티켓의 범위 밖이다. 후속 제안 0건.

### 6. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs --corpus <레인 트리의 game_lab>`(이 브랜치가 `origin/main` 에 더하거나 고친 4파일 · 모집단 457 stem · 별 워크트리라 코퍼스 경로를 넘겼다): 유입 0건(BOUNDED) · 판단 필요 0건(SUFFIX-ATTACHED). 표본은 sha12 로만 적었다.

<!-- corpus-name-inflow v1 subjects=4 tree=25abf6add1d12826 B=0/0 P=0/0 S=0/0 -->
