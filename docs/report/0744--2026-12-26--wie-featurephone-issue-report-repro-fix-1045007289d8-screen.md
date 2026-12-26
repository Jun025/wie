## [2026-12-26] 이용자 신고 한 건(`1045007289d8` · 화면이 이상해요)을 다시 만들고 고쳤다 — LGT 네이티브 게임의 글자가 상자 위로 올라가고 줄 끝에서 반으로 갈리던 것 (wie-featurephone-issue-report-repro-fix-1045007289d8-screen)

**무엇을**: LGT 네이티브(clet) 게임이 `MC_grpDrawString` 에 주는 `y` 를 글자의 **윗변**으로 읽는다(종전: 밑줄 — KTF 의 뜻). `MC_grpGetStringWidth` 는 2바이트 글자의 첫 바이트에서 끊긴 길이를 그 글자를 **통째로** 잰 폭으로 답하고, `MC_grpDrawString` 은 그런 반쪽을 그리지 않는다(종전: 둘 다 반쪽을 대체 글리프 — 빈 네모 — 로 읽었다).

**왜**: 발권 `wie-featurephone-issue-report-repro-fix-1045007289d8-screen`(`bin/fp-report-autopilot --issue` · 묶음 1개 · 신고 1건). 계약 = `~/orchestrator/planning/featurephone-issue-report-autopilot-v1.md` §4.4 ~ §4.6.

**사용자 영향**: LGT 네이티브 게임 가운데 시스템 글꼴로 글을 그리는 판에서 글자가 제 상자 안에 놓인다 — 안내문 · 버튼 글자 · 대화 글이 열 줄(픽셀) 위로 올라가 상자 윗변이나 그 위 그림에 겹치던 것이 없어진다. 폭을 재서 줄을 끊는 판에서는 줄 끝과 줄 머리에 빈 네모가 찍히지 않고, 글이 한 글자씩 나타나는 대화에서 끝에 빈 네모가 깜빡이지 않는다. KTF · SKT · J2ME · LGT 자바 판의 화면은 그대로다(§5).

### 1. 묶음 판정

| 묶음(게임 sha12 · 유형) | 신고 | 다시 만듦 | 쪽 | 처분 |
|---|---|---|---|---|
| `1045007289d8` · screen | 1 | yes | engine | 고침(§3) |

파일 판정은 `match=exact`(코퍼스에 같은 sha256) · `lock=none` · `compat=playable` · `pin_delta=report-older` 였다. 묶음에 화면 사진과 진행 상태(기록 2건 — 생일 · 설정)가 있어 그 상태에서 시작했다. 실행은 전부 release `wie_validate` · `WIE_AOT=off` · 한 번에 하나 · 실행마다 `build-slot` 임대다. 호스트는 내내 load1 150 ~ 205 였고, 키를 넣은 실행은 전부 `--emulated-clock` 이다.

### 2. 원인 — 셋

이 판은 글을 전부 시스템 글꼴로 그린다(`MC_grpGetFont(32, 8, 0)` 한 번 · 프레임마다 `MC_grpDrawString` 8회 안팎 · `MC_grpGetStringWidth` 160회 안팎 — `RUST_LOG=wie_wipi_c=debug` 로 셌다).

**⑴ `y` 의 뜻.** 첫 화면(이용 안내)의 버튼은 `MC_grpDrawRect(62, 217, 116, 19)` 이고 그 글자는 `MC_grpDrawString(114, 221, …)` 이다. 221 = 217 + (19 − 12) / 2(올림) — 높이 12 인 글꼴의 **윗변**을 19줄 상자 가운데에 놓는 값이다. 밑줄로 읽으면 글자가 211 ~ 223 줄에 놓여 버튼 윗변(217)에 걸친다 — 고치기 전 화면이 그랬다. 이 판은 `MC_grpGetFontAscent` 를 한 번도 부르지 않는다(밑줄에 맞추는 판이라면 필요한 값이다).

공유 `primitives::draw_text` 는 2026-10-18 의 upstream 커밋 `c153b23db`(«fix WIPI text baselines»)부터 `y` 를 밑줄로 읽고, 그 커밋은 2026-11-23 의 upstream 동기화(`23a94715f`)로 여기에 들어왔다. LGT 의 `DrawString` SVC 는 그 공유 구현에 그대로 물려 있었다. 그 날부터 LGT 네이티브 게임의 글이 열 줄 위로 갔다.

**KTF 는 밑줄이 맞다 — 그래서 공유 구현은 두고 LGT 쪽에서 고쳤다.** KTF `4decaeed58b1` 는 320줄 화면의 맨 아래 안내를 `MC_grpDrawString(90, 314, …)` 으로 그린다. 윗변으로 읽으면 314 ~ 326 줄 — 화면 밖이다. 밑줄로 읽어야 들어간다.

다른 LGT 네이티브 판 둘도 같은 쪽을 가리킨다: `9acb5e0387eb` 의 안내문은 고치기 전에 첫 줄이 상자 윗변에 걸쳐 있었고, `0606d43702e7` 의 안내문(상자 40 ~ 240 줄 · 글 75 ~ 187)은 윗변으로 읽을 때 상자 가운데에 온다. 둘 다 `MC_grpGetFontHeight` 만 부르고 ascent 는 부르지 않는다.

**⑵ 줄 끊기.** 이 판은 줄을 이렇게 끊는다 — 길이를 1바이트씩 늘려 가며 `MC_grpGetStringWidth(font, p, n)` 을 부르고, 폭이 처음 넘친 길이의 바로 앞에서 자른다(한 줄에 26회 안팎). 한글은 2바이트라 `n` 의 절반은 글자의 첫 바이트에서 끊긴 길이다. 단말은 바이트를 둘씩 걸으며 재므로 그 반쪽이 글자 하나의 폭이고, 넘치는 길이는 언제나 «글자의 첫 바이트»에서 나온다 — 자르는 자리가 글자 경계다. 여기서는 그 반쪽을 EUC-KR 로 풀어 대체 글리프 하나로 쟀고, 그 글리프가 한글보다 좁다(시험의 글꼴에서 `a` + 반쪽은 13 · `a가` 는 20). 그래서 «반쪽까지는 들어가고 글자 전체는 넘치는» 길이가 생겼고, 줄이 글자 가운데에서 잘렸다. 잘린 줄의 끝과 다음 줄의 머리가 빈 네모로 그려졌다(다음 줄은 짝이 어긋나 글자 몇 개가 더 깨졌다). `docs/report/0630` 이 이 판에서 «줄 끝과 줄 머리의 빈 네모»로 적고 원인을 추정으로 남긴 것이 이것이다.

**⑶ 한 글자씩 나타나는 대화.** 대화 글은 길이를 2바이트씩 늘려 가며 그린다(추적에서 `2 4 6 … 60 62`). 앞에 1바이트 글자(쉼표 · 빈칸)가 홀수 개 있으면 그 길이가 글자의 첫 바이트에서 끊기고, 그 반쪽이 빈 네모로 그려졌다 — 이용자의 화면 사진에서 첫 글자 뒤에 보이는 네모다.

### 3. 고친 것

- **`wie-lgt/src/runtime/wipi_c.rs`**: `WIPICSvcId::DrawString` 이 LGT 의 `draw_string` 으로 간다 — 공유 `draw_string` 에 `y + FONT_SIZE` 를 넘긴다(`draw_text` 가 도로 빼는 그 값 · 글꼴 ascent 10). 나머지는 공유 구현 그대로다.
- **`wie-wipi-c/src/api/graphics/primitives.rs`**: `read_text` 가 `whole_last` 를 받는다. 읽은 바이트가 2바이트 글자의 첫 바이트에서 끝나면 — 재는 쪽(`true`)은 다음 바이트까지 읽어 글자를 통째로 잰다(다음 바이트가 NUL 이거나 읽을 수 없는 자리면 반쪽을 뺀다), 그리는 쪽(`false`)은 반쪽을 뺀다. 부르는 곳 셋(`get_string_width` · 공유 `draw_string` · 배선되지 않은 LGT `graphics::draw_string`)을 맞췄다.
- 한 판 전용 행이 아니다(해시 · 이름으로 고르는 표 0 · 장부 `runtime-adjustments.tsv` 무변경 · 게임 파일 무접촉).

**회귀 시험 둘** — 고치기 전에는 red 다:

| 시험 | 고치기 전 |
|---|---|
| `wie-lgt` `wipic_draw_string_hangs_the_text_from_its_y` — SVC 표를 거쳐 `y = 16` 에 그린 글자의 잉크가 16줄 위에 없고 30줄 안에서 끝난다 | `no ink above the y the clet gave (first inked row 6)` |
| `wie-wipi-c` `a_length_that_stops_mid_character_measures_it_whole_and_draws_none_of_it` — 반쪽에서 끊긴 길이의 폭 = 글자를 다 넣은 폭 · 그런 길이로 그린 화면 = 반쪽을 뺀 화면 | `a + half of 가 is a가 — left: 13 right: 20` |

upstream 의 `strings_are_positioned_at_the_requested_baseline`(공유 · KTF 의 뜻)은 그대로 green 이다.

### 4. 전후

**⑴ 묶음의 절차**(이용자의 진행 상태에서 · 키 9개 · 여는 이야기의 대화까지) — `node scripts/report-repro.mjs run <묶음> --keys <키> --emulated-clock`, 전은 `--bin <origin/main 의 wie_validate>`:

| | 전 `origin/main` `dfb8b14b0` | 후(이 브랜치) |
|---|---|---|
| 결과 | `PASS (deadline)` | `PASS (deadline)` |
| `paints` · 키 | 710 · 9/9 | 710 · 9/9 |
| `measured.last_frame_distinct_colors` | **379** | **278** |
| `last_frame_nondominant_pct` · `center_nonuniform_pct` | 87.1 · 84.2 | 87 · 84.1 |
| `load1` | 183.4 | 174.3 |

마지막 화면은 양쪽 다 같은 대화 장면이다. 전: 말하는 이의 이름이 초상 위에, 대사 첫 줄이 말상자 윗변에 걸쳐 있다 — 이용자의 화면 사진과 같은 꼴이다. 후: 이름은 이름 띠 안에, 대사 두 줄은 말상자 안에 있다. 색 수가 갈리는 까닭: 글자 가장자리가 배경 그림과 섞이면 섞인 색이 그만큼 생기고(379), 단색 상자 위에서는 생기지 않는다(278). 같은 엔진으로 다시 돌리면 같은 값이다(전 2회 · 후 2회 — 후의 한 번은 ⑶ 을 넣기 전 빌드다).

`recipe.expect`(묶음의 `repro.json`): `measured.last_frame_distinct_colors < 330` · `run.input_steps == 9` · `run.stop != "error"`. 전 실행에서는 첫 조건이 거짓이고 후 실행에서는 셋 다 참이다. `PASS` 는 양쪽이 같아 조건에 넣지 않았다.

**⑵ 키 대본 `docs/keys/lgt-1045007289d8-story-dialogue.keys`**(첫 실행에서 · 진행 상태 없이 · 키 20개) — 생일 입력을 지나 같은 대화까지 간다. `wie_validate --inject --emulated-clock --keys <대본>`:

| | 전 | 후 |
|---|---|---|
| 결과 · `paints` · 키 | `PASS` · 1539 · 20/20 | `PASS` · 1539 · 20/20 |
| `last_frame_distinct_colors` | 367 | 278 |

`node scripts/key-replay-stability.mjs run <out> --games <목록> --runs 3 --emulated-clock` → `table`:

| game | clock | load1 | same screen | same pixels | keys in | result | wall s (median) |
|---|---|---|---|---|---|---|---|
| 1045007289d8 | emulated | 205→200 | 3/3 | 3/3 | 20/20×3 | PASS×3 | 23.9 |

그래서 `docs/keys/clock.tsv` 에 이 판을 `emulated` 로 올렸다(`docs/keys/README.md` 의 조건 — 대본 전부 · 3번 · 인자는 그 하나). **올린 까닭**: `bin/fp-report-autopilot --verify` 는 `recipe` 의 키만 넘기고 시계 인자는 넘기지 않는다. 목록에 있어야 그 재확인이 새 시계로 돌고, 이 호스트(load1 150 이상)에서도 위 표와 같은 화면에 닿는다.

**⑶ 걸음마다 본 화면**(후): 이용 안내 — 여섯 줄이 전부 온전한 글자이고 «OK» 가 버튼 안에 있다(전: 줄마다 끝과 머리에 빈 네모 · «OK» 가 버튼 윗변에 걸침). 바이오리듬 — «신체 · 감성 · 지성» 이 제 값 칸 옆에 있다(전: 한 칸 위 — «신체» 가 날짜 줄에 겹침). 생일 입력 안내와 스탯 안내 — 초록 상자 안. 대화 — 위 ⑴.

### 5. 다른 판

| 판 | 전후 | 본 것 |
|---|---|---|
| LGT `9acb5e0387eb`(그리기 21001 · 재기 81209) | 안내 화면이 달라짐 | 첫 줄이 상자 윗변에 걸쳐 있던 것이 상자 안으로 |
| LGT `0606d43702e7`(그리기 1744) | 안내 화면이 달라짐 | 글 묶음이 상자 가운데로(열 줄 아래) |
| LGT `0baceb1dfe9c`(그리기 419) | 글 화면이 달라짐 | 상자가 없는 화면이라 위치만 열 줄 아래 |
| KTF `4decaeed58b1`(그리기 694 · 재기 18564) | 마지막 화면이 바이트까지 같다 | 공유 구현의 «반쪽» 처리가 이 판의 화면을 바꾸지 않았다 |

코퍼스 색인의 LGT 네이티브 54행에서 넷에 하나꼴로 고른 9판 가운데 시스템 글꼴로 그리는 판은 위의 `0606d43702e7` 하나였다(여덟은 22초 동안 `MC_grpDrawString` 0회 — 글을 그림으로 그린다). 그런 판은 이 변경이 닿지 않는다.

### 6. 게이트

- `cargo fmt --all -- --check` rc 0 · `cargo clippy --all -- -D warnings` rc 0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` rc 0 · 같은 줄의 `-p wie_featurephone` rc 0 · `cargo +beta clippy --all -- -D warnings` rc 0.
- `RUST_MIN_STACK=4194304 cargo test --all` rc 0 — 시험 바이너리 89개 · 통과 1208 · 실패 0 · 건너뜀 1.
- 엔진 러너: `draw_j2me.jar` · `helloworld_ktf.zip` · `helloworld_lgt.zip` · `keydraw_ktf.zip` · `keydraw_lgt.zip`(뒤의 둘은 `--inject --expect-last-frame`) · `text_j2me.jar`(`--timeout 5`) 여섯 다 `PASS` · rc 0.
- `node scripts/player-data.mjs` · `node scripts/check-docs-report-serial.mjs` 통과.

### 알아 둘 것

- **글꼴 크기는 그대로다.** 단말의 작은 글꼴은 높이 12(한글 폭 12)로 보이고 여기 글꼴은 한글 폭이 13 이다. 그래서 이 판의 안내문은 단말보다 한 줄에 한두 글자 덜 들어간다(줄 수는 상자 안이다). `docs/report/0630` B3 의 «글꼴의 높이 · 폭이 게임이 고른 크기를 따르게 한다»는 이 회차의 범위가 아니다.
- **⑶ 의 빈 네모는 화면으로 잡지 못했다** — 한 프레임(16 ms)만 보이는 것이라 5초 간격 캡처에 걸리지 않는다. 근거는 추적의 길이 열(2바이트씩)과 이용자의 사진, 그리고 시험이다.
- **LGT 자바 판 · SKT · J2ME 는 다른 길이다**(`org.kwis.msp.lcdui.Graphics` · MIDP `Graphics`). 0630 B3 의 나머지 판은 이 변경으로 달라지지 않는다.
- **`--verify` 는 호스트가 바쁘면 판정을 미룬다**(`verify_load1_max 20`). 새 시계로 돌아도 그 문턱은 그대로라, 이 호스트가 지금 같으면(load1 150 이상) 묶음이 «고치고 있어요»에 머문다. 이 저장소가 고칠 수 있는 것이 아니다 — 회신에 적었다.
- 본 캡처 22장(이용자의 사진 포함) · 추적 실행 27회 · 그 밖의 실행 25회. 후속 제안 0.

`node scripts/corpus-name-inflow.mjs`(이 회차가 `origin/main` 에 견주어 더하거나 고친 파일 8개): 유입 16건(BOUNDED 26회 / 16쌍) · 판단 필요 0건(SUFFIX-ATTACHED 0회 / 0쌍). 16쌍 가운데 이 회차가 더한 줄에서 나온 것은 §6 의 시험 파일 이름 여섯(`test_data/` 에 커밋된 fixture — 게임이 아니다)이고, 나머지 열은 손댄 엔진 파일 셋에 전부터 있던 주석이다(이 회차의 diff 가 더한 줄에는 0).

<!-- corpus-name-inflow v1 subjects=8 tree=7f229e17c6d48f05 B=26/16 P=0/0 S=0/0 -->
