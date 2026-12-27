## [2026-12-27] 이용자 신고 한 건(`36c859b7df28` · 다른 문제)의 두 증상을 다시 만들었다 — 대사 줄 끝이 화면 밖으로 잘리던 것은 고쳤고, 확인 키 뒤 멈춤은 신고 때 엔진에만 있었다 (wie-featurephone-issue-report-repro-fix-36c859b7df28-other-r2)

**무엇을**: 글자를 그릴 때, 글자가 화소의 5/6 이상을 덮은 자리는 섞지 않고 **지정한 색 그대로** 칠한다(`wie-backend/src/canvas.rs` 의 `INK` = 0.8 · 종전: 덮인 만큼 전부 섞음). 그보다 덜 덮인 화소는 전처럼 섞는다. 글자의 크기 · 자리 · 나아가는 폭은 그대로다. 처음 낸 값은 0.4 였고, 검수 반려 뒤 0.8 로 옮겼다(§3-1).

**왜**: 발권 `wie-featurephone-issue-report-repro-fix-36c859b7df28-other-r2`(`bin/fp-report-autopilot --issue` · 묶음 1개 · 신고 1건 · 앞 티켓 `…-backfill-20261207-1` 이 다시 만들고 고치지 않은 묶음). 계약 = `~/orchestrator/planning/featurephone-issue-report-autopilot-v1.md` §4.4 ~ §4.6. 문턱을 옮긴 것은 그 PR 의 검수 반려(F1 · F2)와 티켓 `…-other-r2-fix` 다.

**사용자 영향**: 신고된 SKT 한 판에서 대사 줄이 화면 안에 들어온다 — 줄 끝 글자가 오른쪽 밖으로 사라지지 않는다. 시스템 글꼴로 글을 그리는 다른 판(KTF · LGT · SKT · J2ME)에서는 글자의 모양 · 획 사이의 틈 · 자리 · 줄 나눔이 그대로이고, 획이 화소 하나에 거의 다 얹힌 자리의 색만 조금 진해진다(덮임 83% 이상 → 100%). 나란히 놓고 확대해야 보이는 차이여서 «글자가 또렷해졌다» 고 알릴 일은 아니다(§5). 제 그림 글꼴을 쓰는 판과 고해상도 배율로 그리는 판(`Otterpebble-Render-Scale`)은 닿지 않는다.

### 1. 묶음 판정

| 묶음(게임 sha12 · 유형) | 신고 | 다시 만듦 | 쪽 | 처분 |
|---|---|---|---|---|
| `36c859b7df28` · other | 1 | yes | engine | 글줄 넘침 = 고침(§3) · 확인 키 뒤 멈춤 = 신고 핀에서만 재현, main 에는 없음(§6) |

파일 판정은 `match=exact`(코퍼스에 같은 sha256) · `lock=none` · `compat=playable` · `pin_delta=report-older`. 묶음에 화면 사진 · 진행 상태는 없어 첫 실행부터 돌렸다. 네이티브 실행은 전부 release `wie_validate` · `WIE_AOT=off` · `--emulated-clock` · `build-slot` 임대. 호스트는 load1 37 ~ 104.

### 2. 원인 — 앞 회차의 진단과 다르다

앞 회차(`docs/report/0691` §3-2)와 `STATE.md` 후보 ⑴ 은 이 판이 «단말의 고정 폭(한글 12 · 영문 6)으로 줄을 스스로 나눈다» 고 적었다. 그 가정대로 글자를 12 px 로 줄여 그려 보니(`FONT_SIZE` 9 · 커밋하지 않은 실험) **줄 나눔이 같이 움직여 여전히 넘쳤다** — 이 판은 고정 폭을 쓰지 않는다.

추적(`RUST_LOG` 로 `lcdui::graphics` · `wie_skvm` debug)과 바이트코드로 본 실제 길:

1. 부팅 때 100 × 50 그림을 만들어 흰색으로 채우고, 검정으로 한글 넉 자를 `drawString(…, 0, 0, LEFT|TOP)` 한다.
2. 줄마다 오른쪽 끝에서 왼쪽으로 `com.skt.m.Graphics2D.getPixel(x, y)` 를 읽어 **값이 0(검정)인** 가장 오른쪽 `x` 를 찾는다.
3. 반각 한 글자의 폭 = `(x >> 3) + 1`, 한 줄에 넣는 글자 수(반각) = `(화면 폭 − 10) / 그 폭`. 대사는 그 수로 끊는다. `Font.stringWidth` 계열은 한 번도 부르지 않는다.

단말의 글꼴은 화소당 1비트라 잉크가 전부 그 색이고, 이 판은 그것을 믿고 잰다(같은 메서드의 예외 갈래가 «반각 6 · 줄 높이 12» 로 떨어진다 — 단말에서 나오는 값이다). 엔진의 글자는 가장자리를 바탕과 섞는데, 묶어 둔 글꼴의 획은 격자 한 칸 = 이 크기에서 5/6 화소라 **획 하나만 지나는 화소는 어디도 완전한 검정이 아니었다**. 검정은 두 획이 만나는 자리에만 남았다.

| | 가장 오른쪽 검정 `x` | 이 판이 읽은 반각 폭 | 한 줄(반각) | 엔진이 실제로 그리는 줄 폭 |
|---|---|---|---|---|
| main `5ecfff34e` | 46 | 6 | 38 | 38 × 6⅔ = 253 px — 화면(240) 밖 |
| 고친 뒤 | 50 | 7 | 32 | 32 × 6⅔ = 213 px — 화면 안 |

엔진의 글자는 반각 6⅔ px 를 나아간다. 한글 넉 자의 마지막 글자는 40 ~ 53 화소에 놓이므로 그 글자의 획까지 읽혔다면 7 이 나왔을 것을(48 ~ 55), 그 왼쪽의 검정(46)에서 멈춰 6 으로 읽었다.

### 3. 고친 것

- **`wie-backend/src/canvas.rs`**: `Font::glyph` 가 글자를 한 번 그려 둘 때, 덮임이 `INK`(0.8) 이상인 화소는 255 로 둔다. 한 줄 고침이고, 글자를 그리는 모든 길(MIDP · WIPI Java · WIPI C)이 이 한 자리를 지난다.
- 한 판 전용 행이 아니다(해시 · 이름으로 고르는 표 0 · 장부 `runtime-adjustments.tsv` 무변경 · 게임 파일 무접촉).
- 고해상도 배율의 글자(`canvas/scaled.rs`)는 건드리지 않았다 — 거기는 획이 화소 경계에 놓여 이미 전부 제 색이다.

#### 3-1. 문턱 0.8 의 근거 — 획과 틈

묶어 둔 글꼴은 한 글자가 16칸 격자이고, 이 크기(13⅓ px)에서 한 칸이 5/6 화소다. 획의 폭도 한 칸, 획 사이의 가장 좁은 틈도 한 칸이다. 그래서 화소의 덮임은 1/36 의 배수로만 나온다(완성형 2,350자의 잉크 화소 259,056개에서 확인).

- **획**: 한 칸 폭의 획은 화소 위에 세 가지로 놓인다 — 한 화소에 5/6, 한 화소에 4/6 과 옆 화소에 1/6, 두 화소에 3/6 과 2/6. 0.8 은 첫째만 제 색으로 만든다(화소 하나가 획 하나를 담을 수 있는 최대). 나머지 둘은 전처럼 섞인다. **«어느 획이든 제 색 화소가 하나는 있다» 는 이 값에서 성립하지 않는다** — 획이 놓이는 여섯 자리 가운데 두 자리와, 전부터 그랬던 «두 획이 만나는 자리» 만 제 색이다. 이 판의 식에는 그것으로 충분하다: 완성형 2,350자 가운데 어느 글자를 넷째 자리에 그려도 제 색 화소가 x = 48 이상에 있어 반각 폭이 7 로 읽힌다(main 에서는 1,897자). 0.85 로 올리면 26자가 6 으로 떨어진다 — 0.8 은 2,350자 전부가 남는 값 가운데 가장 높다.
- **틈**: 한 칸 틈의 가장 밝은 화소는 둘레의 획에 많아야 7/9(0.778) 덮인다. 0.8 은 그 위여서 **닫히는 틈이 0** 이다(한글 11,172자 + ASCII 94자의 한 칸 틈 228,187개). 값을 내리면 닫힌다 — 2/3 부터 0.3 ~ 0.7%, 절반부터 27.7%.

문턱마다 잰 값. «닫힌 틈» 은 11,266자, 나머지는 완성형 2,350자다. 두 글자의 거리는 화소마다 덮임의 차이를 다 더해 꽉 찬 화소 수로 적었다(PR #774 검수의 `glyph-distance.txt` 와 같은 자 — main 과 0.4 의 값이 그 표와 같다).

| `INK` | 닫힌 한 칸 틈 | 같은 그림인 글자 | 가장 가까운 두 글자 | `0`·`8` | `벤`·`볜` | `엔`·`옌` | `에`·`예` | 넷째 자리에서 7 로 읽히는 글자 | 신고 판이 읽은 x → 반각 폭 |
|---|---|---|---|---|---|---|---|---|---|
| 없음(main) | 0 | 0 | 1.25 | 4.40 | 1.50 | 1.68 | 2.85 | 1,897 | 46 → 6 |
| 0.4(처음 낸 값) | 63,224 (27.7%) | 8 | 0.00 | 4.03 | 0.00 | 0.77 | 0.00 | 2,350 | 51 → 7 |
| 0.55 | 5,159 (2.3%) | 0 | 0.50 | 4.03 | 0.50 | 0.77 | 2.51 | 2,350 | 재지 않음 |
| 0.64 | 1,580 (0.7%) | 0 | 0.50 | 4.00 | 0.50 | 0.77 | 2.51 | 2,350 | 51 → 7 |
| 0.7 | 721 (0.3%) | 0 | 1.17 | 4.67 | 1.17 | 1.44 | 3.86 | 2,350 | 50 → 7 |
| **0.8** | **0** | **0** | **1.30** | **4.95** | **1.68** | **1.69** | **3.36** | **2,350** | **50 → 7** |

- 0.4 에서 같은 그림이 되는 글자는 한글 11,172자 전체로는 412자다(206쌍).
- 0.51 ~ 0.66 은 같은 그림을 없애지만 `벤`·`볜` 이 화소 반 개 차이로 남고 `0`·`8` 이 main 보다 가깝다(4.40 → 4.0). «같은 그림 0» 만으로는 이 구간을 거르지 못한다 — 같은 날 PR #774 의 검수가 12 px 에서 본 것과 같은 방향이다.
- 0.8 에서는 잰 쌍이 전부 main 이상이다. 숫자 쌍은 `6`·`8` 5.62(main 4.86) · `3`·`9` 5.92(5.42) · `8`·`B` 2.09(2.09) 이고, `5`·`6` 만 7.09 로 main(7.31)보다 0.2 가깝다. 가장 가까운 이웃이 main 보다 가까워진 글자는 2,350자 가운데 442자이지만 가장 가까운 쌍의 거리는 1.30 으로 main(1.25)보다 멀다.
- 고르는 순서는 이랬다: 처음 0.4(획 폭의 절반 5/12 바로 아래 — 획만 보고 틈은 보지 않은 값) → 검수 반려 → 틈이 남는 0.64(2/3 바로 아래)를 골라 화면까지 봤으나 위 표의 쌍 거리에서 걸려 버림 → 0.8.

#### 3-2. 시험

`wie-backend` `canvas::tests` 의 셋이다. 셋이 서로 다른 쪽을 막는다.

| 시험 | 막는 것 | 0.8 | 0.55 | 0.4 | 규칙을 끔 |
|---|---|---|---|---|---|
| `test_no_two_characters_are_drawn_as_the_same_picture` — 한글 11,172자(완성형 2,350자 포함) + ASCII 94자가 전부 다른 그림 | 틈이 메워져 두 글자가 같아지는 것 | green | green | **red** | green |
| `test_look_alike_characters_are_no_closer_than_mixed_all_the_way` — `0`·`8` · `6`·`8` · `8`·`B` · `에`·`예` · `엔`·`옌` · `벤`·`볜` · `낮`·`낯` 의 거리가 main 의 값 이상 | 같은 그림은 아니지만 붙어 보이는 것 | green | **red** | **red** | green |
| `test_text_read_back_by_its_colour_is_no_narrower_than_it_advances` — 흰 바탕에 검정으로 그린 글에서 이 판의 식 `(x >> 3) + 1` 이 글자가 나아가는 폭의 절반보다 좁지 않다 | 신고된 줄 넘침 | green | green | green | **red** |

```text
INK = 0.4
206 characters are drawn as another's picture: [('괒', '괓'), ('굺', '긆'), ('궂', '긎'), ('귶', '긒'), ('깢', '깣'), ('꺚', '꺛'), ('껙', '꼑'), ('껚', '꼒')]
0 and 8 are 4.027451 pixels apart, 4.4 when mixed all the way
test result: FAILED. 1 passed; 2 failed; 0 ignored; 0 measured; 178 filtered out
INK = 0.55
0 and 8 are 4.027451 pixels apart, 4.4 when mixed all the way
test result: FAILED. 2 passed; 1 failed; 0 ignored; 0 measured; 178 filtered out
INK = 9.0 (어느 화소도 넘지 못하는 값 = 규칙을 끔)
가나다라: ink ends at 53, the text's own colour at 45
test result: FAILED. 2 passed; 1 failed; 0 ignored; 0 measured; 178 filtered out
```

첫째 시험은 2초 안팎이다(글자를 묶지 않았다). 셋째는 처음 낸 시험(`…up_to_the_edge_of_its_ink`)을 고친 것이다 — 그 시험은 «제 색의 오른쪽 끝이 잉크의 오른쪽 끝에서 한 화소 안» 을 요구했는데 0.8 에서는 세 화소까지 벌어진다(53 대 50). 이 판이 쓰는 것은 식의 값이어서 그것만 남겼다.

**글자 화소를 고정해 둔 시험 둘의 값을 새 그림의 것으로 바꿨다** — 둘 다 «글자의 화소가 달라지면 red» 가 제 일인 시험이고, 이 회차는 그 화소를 일부러 바꿨다.
- `tests/font.rs` `injected_font_preserves_metrics_and_rasterization`(upstream 의 시험 · «A가» 를 그린 화소의 해시): `0x1026f6f7ab03dc46` → `0x4df73febbad6b3dd`. 폭 단언 둘은 그대로 통과한다.
- `wie-j2me` `a_jar_without_the_line_is_drawn_as_it_always_was`(배율을 청하지 않은 jar 의 화면 해시 둘): `drawString` 하나를 그리는 쪽만 `0x4a22f81bc07a5699` → `0xd2b67f7c13af18b2`. 채운 사각형 쪽(`0x922e586502cfcf25`)은 그대로다 — 글자 밖의 그리기는 달라지지 않았다.

### 4. 전후 — 같은 절차의 두 출력

절차: `node scripts/report-repro.mjs run <묶음> --keys docs/keys/skt-36c859b7df28-greeting-line.keys --emulated-clock`(키 `WAIT:9 OK:2 OK:3` — 도입 대화의 첫 대사에서 끝난다). 전은 `--bin <main 의 wie_validate>`(`origin/main` `a10a152ff` 의 트리로 지은 것).

| | 전 `origin/main` 의 엔진(`a10a152ff`) | 후 `92c2efff6` |
|---|---|---|
| 결과 | `PASS (deadline)` | `PASS (deadline)` |
| `paints` · 키 | 93 · 2/2 | 93 · 2/2 |
| `measured.last_frame_distinct_colors` | **204** | **183** |
| `last_frame_nondominant_pct` · `center_nonuniform_pct` | 69.4 · 66.5 | 69.4 · 66.6 |
| 마지막 화면(sha256 앞 16) | `fb6730f7ec35c098` | `62adda519db550c9` |

```text
전: report-repro run: 36c859b7df28.zip PASS (deadline) · 93 paints · keys 2/2 from arg · save false · 8 frames · measured {"last_frame_content":true,"last_frame_distinct_colors":204,"last_frame_nondominant_pct":69.4,"last_frame_center_nonuniform_pct":66.5,"plays":3}
후: report-repro run: 36c859b7df28.zip PASS (deadline) · 93 paints · keys 2/2 from arg · save false · 8 frames · measured {"last_frame_content":true,"last_frame_distinct_colors":183,"last_frame_nondominant_pct":69.4,"last_frame_center_nonuniform_pct":66.6,"plays":3}
```

눈으로 본 마지막 화면(양쪽 다 같은 장면 — 지도 위에 인물 그림과 화면 아래 두 줄 대사 상자). 전: 첫 줄이 화면 오른쪽 끝에서 끊기고 마지막 글자가 보이지 않는다(이용자가 알린 꼴). 후: 첫 줄이 상자 안에서 끝나고(오른쪽에 두 글자쯤 남는다) 넘치던 낱말은 둘째 줄 머리로 내려갔다. 이 판이 부팅 때 읽는 화소를 추적으로 다시 세면 가장 오른쪽 검정이 main 46 · 고친 뒤 50 이다(§3-1 표의 끝 칸).

`recipe.expect`(묶음의 `repro.json`): `measured.last_frame_distinct_colors < 194` · `measured.last_frame_center_nonuniform_pct > 60` · `run.input_steps == 2` · `run.stop != "error"`. 색 수의 문턱은 문턱 0.4 때의 180 에서 **다시 잰 값**이다 — 0.8 은 섞인 화소를 더 남겨 색 수가 183 이고, 180 으로 두면 고친 뒤도 fail 이다. 194 는 전(204)과 후(183)의 가운데다. 전 실행에서는 첫 조건이 거짓이고 후 실행에서는 넷 다 참이다:

```text
17/repro-before/repro.json -> fail :: measured.last_frame_distinct_colors < 194 [204] false · measured.last_frame_center_nonuniform_pct > 60 [66.5] true · run.input_steps == 2 [2] true · run.stop != "error" ["deadline"] true
17/repro/repro.json -> pass :: measured.last_frame_distinct_colors < 194 [183] true · measured.last_frame_center_nonuniform_pct > 60 [66.6] true · run.input_steps == 2 [2] true · run.stop != "error" ["deadline"] true
```

색 수가 갈리는 까닭이 곧 고친 것이다 — 글자의 화소가 바탕과 섞여 생기던 색이 줄었다. 다만 두 값의 사이가 0.4 때(204 대 156)보다 좁다(204 대 183). 둘째 조건은 «그 장면에 닿았다» 를 잡는다(로고 · 첫 화면은 이 값이 낮다). `PASS` 는 양쪽이 같아 넣지 않았다. 에뮬레이션 시계라 같은 엔진으로 다시 돌리면 같은 값이다.

키 대본의 안정성(새 바이너리로 다시) — `node scripts/key-replay-stability.mjs run <out> --game <파일>=docs/keys/skt-36c859b7df28-greeting-line.keys --runs 3 --emulated-clock` → `table`:

| game | clock | load1 | same screen | same pixels | keys in | result | wall s (median) |
|---|---|---|---|---|---|---|---|
| 36c859b7df28 | emulated | 130→134 | 3/3 | 3/3 | 2/2×3 | PASS×3 | 17.6 |

`docs/keys/clock.tsv` 에 이 판을 `emulated` 로 올려 둔 것은 그대로다 — `bin/fp-report-autopilot --verify` 는 `recipe` 의 키만 넘기고 시계 인자는 넘기지 않으므로, 목록에 있어야 재확인이 이 시계로 돈다(`docs/report/0744` §4 와 같은 까닭).

### 5. 다른 판 — 글자 모양은 그대로고 잘 얹힌 획의 색만 진해진다

열 판을 main 의 바이너리와 문턱 0.8 로 같은 키 · 같은 시계(에뮬레이션 · 대본의 앞 60초)에서 돌려, 키마다 남긴 화면을 견주고 글이 가장 많은 화면을 나란히 놓고 확대해 봤다(4 ~ 16배). 열 판 모두 양쪽이 `PASS` 이고 `paints` · 들어간 키 수가 같다.

| 판 | 화면 수 · main 과 달라진 화면 | 본 화면 | 본 것 |
|---|---|---|---|
| SKT `36c859b7df28`(신고 판) | 4 · 1 | 도움말 상자 넉 줄 · §4 의 대사 상자 | main 은 줄이 상자 밖으로 나가고 0.8 은 안에 든다. 획 모양 · 틈은 같다 |
| SKT `990ae27f67e6` | 15 · 7 | 도입 글 두 쪽 | 줄 나눔 · 자리 같음. 0.4 에서 뭉치던 글자(받침 있는 글자 · `ㅖ` 가 든 글자)의 틈이 main 과 같다 |
| SKT `55c453b46254` | 9 · 5 | 안내 글 석 줄 | 같음. 이 판은 글자를 굵게 그려 main 에서도 `ㅖ` 가 든 글자의 오른쪽이 한 덩어리이고, 0.8 에서도 그 덩어리의 크기가 같다 |
| LGT `1045007289d8` | 23 · 18 | 이용 안내 일곱 줄 · 숫자가 든 입력 안내 | 같음. 숫자 `1` `9` `7` `8` 이 main 과 같은 모양으로 읽힌다 |
| LGT `61ed69520fd3`(검수가 보지 못한 판) | 98 · 32 | 도움말 여섯 줄 | 같음 |
| KTF `739c7657c1f2` | 7 · 3 | 확인 상자의 끝 줄과 `1.` `3.` 단추 | 같음 |
| KTF `0392263fbb85` | 62 · 60 | 그림 위의 도입 글 열다섯 줄 | 같음(그림 위 · 검정 위 둘 다) |
| KTF `155586ece7f8` | 38 · 25 | 도입 글 일곱 줄 | 같음 |
| KTF `cb7c7f87f9e6` | 37 · 34 | 대화 넉 줄 — `80` `120` `30` 이 든 줄 | 같음. `8` 과 `0` 이 확대해도 헷갈리지 않는다 |
| KTF `5891a0c5d595` | 33 · 30 | 화면을 뜨기만 했고 확대해 보지는 않았다 | — |

- **main 보다 읽기 어려워진 글자는 본 화면에서 찾지 못했다.** 달라진 화소는 전부 «덮임 83% 이상이던 화소가 100% 가 된 것» 이고, 획 사이의 틈과 그 둘레의 섞인 화소는 main 과 같은 값이다(§3-1 — 닫히는 틈 0). 본 것은 아홉 판의 화면 열두 장이고, 코퍼스 전체를 훑지는 않았다.
- **«또렷해졌다» 고 할 차이는 아니다.** 4배로 나란히 놓으면 세로획 · 가로획 가운데 화소에 잘 얹힌 것이 조금 진하다. 실제 크기에서는 구별하기 어렵다. 그래서 이용자 소식에서 «글자도 전보다 또렷하게 보여요» 를 뺐다 — 처음 낸 문턱(0.4)의 화면을 두고 쓴 문장이었고, 그 화면은 굵어지면서 뭉쳤다(검수 F2).
- 숫자가 나오는 화면은 둘을 봤다(LGT `1045007289d8` · KTF `cb7c7f87f9e6`). 숫자 쌍의 거리는 §3-1 에 있다.
- 0.64 로도 같은 열 판을 돌려 아홉 판의 화면을 봤다. 눈으로는 읽기 나빠진 글자를 찾지 못했고, 그 값은 §3-1 의 쌍 거리로 걸렀다.
- 제 그림 글꼴로 그리는 판(앞 제출의 LGT `acc4215b7ec0` — main 과 바이트까지 같았다)은 닿지 않는다.

**같은 방식으로 글꼴을 재는 판**: 코퍼스 464판(KTF 289 · LGT 91 · SKT 84)의 클래스 파일에서 한 클래스가 `Graphics2D` · `getPixel` · `drawString` 을 함께 참조하는 판은 셋이다 — 이 판과 SKT `7089dec0e8df` · `3eb73c20bbae`. 뒤의 둘은 부팅 9초 동안 `getPixel` 이 19회 · 21회이고 전후가 같다(글꼴을 이 방식으로 재지 않는다). KTF · LGT 네이티브 코드가 `MC_grpGetPixel` 로 같은 일을 하는지는 이 훑기가 보지 못한다.

### 6. 둘째 증상 — 확인 키 뒤 몇 초 멈춤: 신고 때의 엔진에만 있다

앞 회차는 네이티브에서 이것을 만들지 못했고 브라우저는 재지 못했다. 이번에는 headless Chromium 에서 신고 핀 `1ca15ebf5` 의 wasm 과 main `5ecfff34e` 의 wasm 을 **같은 순간에** 돌렸다 — `node scripts/audio-probe.mjs --wasm <신고 핀> --wasm <main> --jobs 2 --secs 90 --key-ms 1500 --keys OK [--cpu-throttle 4] <파일>`(확인 키 59번). 두 빌드는 `~/wie-regression/perf/builds/` 에 있던 것을 읽기만 했다.

| 조건 | 빌드 | 틱 최대 ms | 50 ms 넘은 틱 | 소리를 트는 틱(중앙값 ms) | 달성 배속(중앙값) |
|---|---|---|---|---|---|
| 감속 없음 | 신고 핀 `1ca15ebf5` | **1307** | 24 | 227.8 | 1.00 |
| 감속 없음 | main `5ecfff34e` | 103 | 1 | 15.2 | 1.00 |
| CPU 4배 감속 | 신고 핀 | **1390** | 28 | 36.1 | 1.00 |
| CPU 4배 감속 | main | 82 | 1 | 30.9 | 1.00 |

페이지는 두 틱 사이에서만 그리고 입력을 받으므로, 틱 하나가 1.3초 걸리면 그동안 화면과 키가 선다. 신고 핀에서는 그런 긴 틱이 90초에 24 ~ 28번 나오고 main 에서는 한 번(0.1초)이다. main 만 한 번 더 돌린 값도 같다(틱 최대 84 ms · 넘은 틱 1). 감속을 걸어도 길이가 거의 같아(1307 → 1390 ms) CPU 가 모자라서가 아니라 틱 안에서 무언가를 기다린 것으로 읽힌다. **어느 착지가 없앴는지는 가르지 않았다**(신고 핀 2026-11-08 과 main 사이의 엔진 착지를 이분하지 않았다). 이용자가 적은 «5초» 는 이 Mac 에서 1.3초로 나왔다 — 기기 차이까지는 재지 못했다. 고칠 것이 main 에 남아 있지 않아 이 증상에는 `recipe.expect` 를 따로 두지 않았다.

### 7. 게이트

- `cargo fmt --all -- --check` rc 0 · `cargo clippy --all -- -D warnings` rc 0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` rc 0 · 같은 줄의 `-p wie_featurephone` rc 0 · `cargo +beta clippy --all -- -D warnings` rc 0.
- `RUST_MIN_STACK=4194304 cargo test --all` rc 0 — 시험 바이너리 89개 · 통과 1211 · 실패 0 · 건너뜀 1(앞 제출의 1209 에 새 시험 둘).
- 엔진 러너: `draw_j2me.jar` · `helloworld_ktf.zip` · `helloworld_lgt.zip` · `keydraw_ktf.zip` · `keydraw_lgt.zip`(뒤의 둘은 `--inject --expect-last-frame`) · `text_j2me.jar`(`--timeout 5`) 여섯 다 `PASS` · rc 0.
- `node scripts/player-data.mjs` · `check-docs-report-serial.mjs` · `check-worklog-json.mjs` · `check-engine-runner-fixtures.mjs` 통과.

### 알아 둘 것

- **이 판의 대사는 단말보다 한 줄에 덜 들어간다**(반각 32자 · 단말은 38자). 엔진의 글자가 단말(한글 12 px)보다 넓어서(13⅓ px)이고, 이 판은 그 폭을 제대로 읽어 맞춰 끊는다. 글꼴 크기를 단말에 맞추는 일(`STATE.md` 후보 ⑴)은 이 회차의 범위가 아니다 — 다만 그 후보가 이 판을 «고정 폭 가정» 의 예로 든 줄은 사실이 아니어서 `STATE.md` 의 그 한 줄을 고쳤다.
- **`INK` 의 0.8 은 이 글꼴 크기의 값이다.** «한 칸 = 5/6 화소» 에서 나온 덮임의 계단(28/36 과 30/36 사이)에 놓은 값이라, 글꼴 크기를 바꾸면 계단이 달라진다. 글자를 12 px 로 줄이는 회차(후보 ⑴)는 §3-1 의 표를 그 크기에서 다시 재야 한다 — 문턱 없이 12 px 로만 줄이면 이 판은 여전히 넘친다(§2 의 실험 — 첫 줄에 반각 42자를 넣어 252 px 가 됐다). §3-2 의 시험 셋이 그 크기에서도 green 인지가 첫 확인이다.
- **제 색 화소는 획의 일부에만 있다.** 그린 글자의 화소를 읽는 판이 «잉크의 끝» 을 한 화소까지 정확히 요구하면 0.8 로는 모자란다(제 색의 오른쪽 끝이 잉크의 끝보다 세 화소까지 안쪽이다). 이 판의 식은 여덟 화소 단위로 읽어서 닿지 않는다. 같은 방식으로 재는 다른 판은 코퍼스에서 찾지 못했다(§5).
- **`recipe.expect` 의 색 수 문턱(194)은 이 화면 · 이 시계의 값이다.** 글자 그리기를 다시 바꾸는 착지는 이 값을 움직일 수 있다.
- **`--verify` 는 호스트가 바쁘면 판정을 미룬다**(`verify_load1_max 20`). 이 호스트가 지금 같으면(load1 100 안팎) 묶음이 «고치고 있어요» 에 머문다.
- 묶음 디렉터리: 앞 회차의 산출은 `repro-r1/`, 문턱 0.4 때의 전후 산출과 그때의 `repro.json` 은 `repro-r2/` 에 그대로 뒀다. `repro-before/repro.json` 의 `engine_pin_tested` 는 도구가 적은 체크아웃 HEAD(`92c2efff6`)이고 바이너리는 `a10a152ff` 로 지은 것이다.
- 이 판의 클래스 파일 하나를 앞 제출 때 스크래치에 풀어 `javap` 로 읽었고 바로 지웠다(코퍼스 파일 · repo 밖). 후속 제안 0.

`node scripts/corpus-name-inflow.mjs`(이 회차가 `origin/main` 에 견주어 더하거나 고친 파일 8개): 유입 9건(BOUNDED 9회 / 9쌍) · 판단 필요 0건(SUFFIX-ATTACHED 0회 / 0쌍). 9쌍 가운데 이 회차가 더한 줄에서 나온 것은 §7 의 시험 파일 이름 여섯(`test_data/` 에 커밋된 fixture — 게임이 아니다)이고, 나머지 셋은 손댄 파일 둘(`STATE.md` · `wie-j2me/src/emulator.rs`)에 전부터 있던 fixture 이름이다(이 회차의 diff 가 더한 줄에는 0).

<!-- corpus-name-inflow v1 subjects=8 tree=37898a6d1a73c392 B=9/9 P=1/1 S=0/0 -->
