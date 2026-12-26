## [2026-12-27] 이용자 신고 한 건(`36c859b7df28` · 다른 문제)의 두 증상을 다시 만들었다 — 대사 줄 끝이 화면 밖으로 잘리던 것은 고쳤고, 확인 키 뒤 멈춤은 신고 때 엔진에만 있었다 (wie-featurephone-issue-report-repro-fix-36c859b7df28-other-r2)

**무엇을**: 글자를 그릴 때, 글자가 4할 넘게 덮은 화소는 섞지 않고 **지정한 색 그대로** 칠한다(`wie-backend/src/canvas.rs` 의 `INK` · 종전: 덮인 만큼 전부 섞음). 그 아래로 덮인 가장자리 화소는 전처럼 섞는다. 글자의 크기 · 자리 · 나아가는 폭은 그대로다.

**왜**: 발권 `wie-featurephone-issue-report-repro-fix-36c859b7df28-other-r2`(`bin/fp-report-autopilot --issue` · 묶음 1개 · 신고 1건 · 앞 티켓 `…-backfill-20261207-1` 이 다시 만들고 고치지 않은 묶음). 계약 = `~/orchestrator/planning/featurephone-issue-report-autopilot-v1.md` §4.4 ~ §4.6.

**사용자 영향**: 신고된 SKT 한 판에서 대사 줄이 화면 안에 들어온다 — 줄 끝 글자가 오른쪽 밖으로 사라지지 않는다. 시스템 글꼴로 글을 그리는 모든 판(KTF · LGT · SKT · J2ME)에서 글자의 획이 전보다 또렷하고 조금 굵게 보인다(§5). 글자 자리와 줄 나눔은 다른 판에서 그대로다. 제 그림 글꼴을 쓰는 판과 고해상도 배율로 그리는 판(`Otterpebble-Render-Scale`)은 닿지 않는다.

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
| 고친 뒤 | 51 | 7 | 32 | 32 × 6⅔ = 213 px — 화면 안 |

엔진의 글자는 반각 6⅔ px 를 나아간다. 한글 넉 자의 마지막 글자는 40 ~ 53 화소에 놓이므로 그 글자의 획까지 읽혔다면 7 이 나왔을 것을(48 ~ 55), 그 왼쪽의 검정(46)에서 멈춰 6 으로 읽었다.

### 3. 고친 것

- **`wie-backend/src/canvas.rs`**: `Font::glyph` 가 글자를 한 번 그려 둘 때, 덮임이 `INK`(0.4) 이상인 화소는 255 로 둔다. 0.4 의 근거: 획의 폭이 5/6 화소이므로 그 획을 가장 많이 담은 화소는 적어도 5/12(≈ 0.417)를 담는다 — 그 바로 아래를 문턱으로 두면 **어느 획이든 폭을 가로질러 제 색 화소가 하나는 있다**. 한 줄 고침이고, 글자를 그리는 모든 길(MIDP · WIPI Java · WIPI C)이 이 한 자리를 지난다.
- 한 판 전용 행이 아니다(해시 · 이름으로 고르는 표 0 · 장부 `runtime-adjustments.tsv` 무변경 · 게임 파일 무접촉).
- 고해상도 배율의 글자(`canvas/scaled.rs`)는 건드리지 않았다 — 거기는 획이 화소 경계에 놓여 이미 전부 제 색이다.
- **글자 화소를 고정해 둔 시험 둘의 값을 새 그림의 것으로 바꿨다** — 둘 다 «글자의 화소가 달라지면 red» 가 제 일인 시험이고, 이 회차는 그 화소를 일부러 바꿨다.
  - `tests/font.rs` `injected_font_preserves_metrics_and_rasterization`(upstream 의 시험 · «A가» 를 그린 화소의 해시): `0x1026f6f7ab03dc46` → `0xbaa59d7173089609`. 폭 단언 둘은 그대로 통과한다.
  - `wie-j2me` `a_jar_without_the_line_is_drawn_as_it_always_was`(배율을 청하지 않은 jar 의 화면 해시 둘): `drawString` 하나를 그리는 쪽만 `0x4a22f81bc07a5699` → `0xc69b8f0ad42efbe9`. 채운 사각형 쪽(`0x922e586502cfcf25`)은 그대로다 — 글자 밖의 그리기는 달라지지 않았다.

**회귀 시험** `wie-backend` `test_text_reads_back_as_its_colour_up_to_the_edge_of_its_ink` — 흰 바탕에 검정으로 그린 글(한글 넉 자 셋 · 영문 여덟 자 하나)에서 «제 색 화소의 오른쪽 끝» 이 «잉크의 오른쪽 끝» 에서 한 화소 안이고, 이 판의 식 `(x >> 3) + 1` 이 글자가 나아가는 폭의 절반보다 좁지 않다. 고침을 끈 채로는 red 다:

```text
canvas::tests::test_text_reads_back_as_its_colour_up_to_the_edge_of_its_ink panicked at wie-backend/src/canvas.rs
가나다라: ink ends at 53, the text's own colour at 45
test result: FAILED. 0 passed; 1 failed
```

### 4. 전후 — 같은 절차의 두 출력

절차: `node scripts/report-repro.mjs run <묶음> --keys docs/keys/skt-36c859b7df28-greeting-line.keys --emulated-clock`(키 `WAIT:9 OK:2 OK:3` — 도입 대화의 첫 대사에서 끝난다). 전은 `--bin <main 의 wie_validate>`.

| | 전 `origin/main` 의 엔진(`5ecfff34e`) | 후 `bed5d2c9a` |
|---|---|---|
| 결과 | `PASS (deadline)` | `PASS (deadline)` |
| `paints` · 키 | 93 · 2/2 | 93 · 2/2 |
| `measured.last_frame_distinct_colors` | **204** | **156** |
| `last_frame_nondominant_pct` · `center_nonuniform_pct` | 69.4 · 66.5 | 69.4 · 66.6 |
| 마지막 화면(sha256 앞 16) | `fb6730f7ec35c098` | `a5f4e65eaf71a684` |

```text
전: report-repro run: 36c859b7df28.zip PASS (deadline) · 93 paints · keys 2/2 from arg · save false · 8 frames · measured {"last_frame_content":true,"last_frame_distinct_colors":204,"last_frame_nondominant_pct":69.4,"last_frame_center_nonuniform_pct":66.5,"plays":3}
후: report-repro run: 36c859b7df28.zip PASS (deadline) · 93 paints · keys 2/2 from arg · save false · 8 frames · measured {"last_frame_content":true,"last_frame_distinct_colors":156,"last_frame_nondominant_pct":69.4,"last_frame_center_nonuniform_pct":66.6,"plays":3}
```

눈으로 본 마지막 화면(양쪽 다 같은 장면 — 지도 위에 인물 그림과 화면 아래 두 줄 대사 상자). 전: 첫 줄이 화면 오른쪽 끝에서 끊기고 마지막 글자가 보이지 않는다(이용자가 알린 꼴). 후: 첫 줄이 상자 안에서 끝나고(오른쪽에 두 글자쯤 남는다) 넘치던 낱말은 둘째 줄 머리로 내려갔다. 대사 상자의 `drawString` 자리는 전후가 같다((11, 271) · (5, 289) · (5, 303)).

`recipe.expect`(묶음의 `repro.json`): `measured.last_frame_distinct_colors < 180` · `measured.last_frame_center_nonuniform_pct > 60` · `run.input_steps == 2` · `run.stop != "error"`. 전 실행에서는 첫 조건이 거짓(204)이고 후 실행에서는 넷 다 참이다. 색 수가 갈리는 까닭이 곧 고친 것이다 — 글자의 화소가 바탕과 섞여 생기던 색이 줄었다. 둘째 조건은 «그 장면에 닿았다» 를 잡는다(로고 · 첫 화면은 이 값이 낮다). `PASS` 는 양쪽이 같아 넣지 않았다. 에뮬레이션 시계라 같은 엔진으로 다시 돌리면 같은 값이다(전 2회 · 후 6회 같은 화면 해시 — 후의 마지막은 `bed5d2c9a` 로 다시 지은 바이너리).

키 대본의 안정성 — `node scripts/key-replay-stability.mjs run <out> --game <파일>=docs/keys/skt-36c859b7df28-greeting-line.keys --runs 3 --emulated-clock` → `table`:

| game | clock | load1 | same screen | same pixels | keys in | result | wall s (median) |
|---|---|---|---|---|---|---|---|
| 36c859b7df28 | emulated | 85→85 | 3/3 | 3/3 | 2/2×3 | PASS×3 | 1 |

그래서 `docs/keys/clock.tsv` 에 이 판을 `emulated` 로 올렸다 — `bin/fp-report-autopilot --verify` 는 `recipe` 의 키만 넘기고 시계 인자는 넘기지 않으므로, 목록에 있어야 재확인이 이 시계로 돈다(`docs/report/0744` §4 와 같은 까닭).

### 5. 다른 판 — 글자 모양만 달라진다

키 대본이 있는 네 판을 main 의 바이너리와 고친 바이너리로 같은 시계에서 돌려 마지막 화면을 나란히 놓고 봤다(`scripts/play-step.mjs` · 2배 확대).

| 판 | 키 · `paints`(전 = 후) | 마지막 화면 | 본 것 |
|---|---|---|---|
| LGT `1045007289d8`(네이티브 · 대화) | 20/20 · 1539 | 다름 | 이름 띠와 대사 두 줄 — 줄 나눔 · 자리 같음, 획이 또렷해짐 |
| KTF `739c7657c1f2`(마을 대화) | 18/18 · 3768 | 다름 | 이름표 · 대사 두 줄 — 줄 나눔 · 자리 같음, 획이 또렷해짐 |
| SKT `55c453b46254`(안내 대화) | 9/9 · 821 | 다름 | 대사 두 줄 — 줄 나눔 · 자리 같음(이 판의 줄 끝 넘침은 전후가 같다 — 다른 원인이다), 획이 또렷해짐 |
| LGT `acc4215b7ec0`(도움말) | 6/6 · 1005 | 바이트까지 같음 | 제 그림 글꼴로 그리는 판 — 닿지 않는다 |

글자가 굵어 보이는 까닭: 종전에는 획 하나가 화소 하나에 8할쯤, 또는 두 화소에 4할씩 걸쳐 회색으로 보였고, 이제 4할 넘게 덮인 화소가 제 색이다(두 화소에 똑같이 걸친 획은 두 화소 굵기가 된다). 읽기 어려워진 글자는 이 판과 위 세 판의 화면에서 보지 못했다.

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
- `RUST_MIN_STACK=4194304 cargo test --all` rc 0 — 시험 바이너리 89개 · 통과 1209 · 실패 0 · 건너뜀 1. 앞의 두 실행은 §3 의 고정값 시험 둘에서 차례로 red 였고, 값을 바꾼 뒤 `--no-fail-fast` 로 끝까지 돌려 green 이다(red 는 그 둘뿐).
- 엔진 러너: `draw_j2me.jar` · `helloworld_ktf.zip` · `helloworld_lgt.zip` · `keydraw_ktf.zip` · `keydraw_lgt.zip`(뒤의 둘은 `--inject --expect-last-frame`) · `text_j2me.jar`(`--timeout 5`) 여섯 다 `PASS` · rc 0.
- `node scripts/player-data.mjs` · `check-docs-report-serial.mjs` · `check-worklog-json.mjs` · `check-engine-runner-fixtures.mjs` 통과.

### 알아 둘 것

- **이 판의 대사는 단말보다 한 줄에 덜 들어간다**(반각 32자 · 단말은 38자). 엔진의 글자가 단말(한글 12 px)보다 넓어서(13⅓ px)이고, 이 판은 그 폭을 제대로 읽어 맞춰 끊는다. 글꼴 크기를 단말에 맞추는 일(`STATE.md` 후보 ⑴)은 이 회차의 범위가 아니다 — 다만 그 후보가 이 판을 «고정 폭 가정» 의 예로 든 줄은 사실이 아니어서 `STATE.md` 의 그 한 줄을 고쳤다.
- **후보 ⑴ 의 측정에 줄 하나**: 글자를 12 px 로만 줄이면 이 판은 여전히 넘친다(§2 의 실험 — 첫 줄에 반각 42자를 넣어 252 px 가 됐다 · 제 색 화소가 더 드물어져 폭을 더 좁게 읽는다). 글꼴 크기를 바꾸는 회차는 이 회귀 시험이 그 크기에서도 green 인지 봐야 한다(`INK` 의 0.4 는 «획 폭 5/6 화소» 에서 나온 값이다).
- **`recipe.expect` 의 색 수 문턱(180)은 이 화면 · 이 시계의 값이다.** 글자 그리기를 다시 바꾸는 착지는 이 값을 움직일 수 있다.
- **`--verify` 는 호스트가 바쁘면 판정을 미룬다**(`verify_load1_max 20`). 이 호스트가 지금 같으면(load1 40 이상) 묶음이 «고치고 있어요» 에 머문다.
- 본 화면 11장(앞 회차의 3장 · 전후를 나란히 놓은 확대 5장 포함) · 추적 실행 7회 · 브라우저 실행 5회(3번 호출) · 그 밖의 네이티브 실행 약 20회. 이 판의 클래스 파일 하나를 스크래치에 풀어 `javap` 로 읽었고 바로 지웠다(코퍼스 파일 · repo 밖). 후속 제안 0.

`node scripts/corpus-name-inflow.mjs`(이 회차가 `origin/main` 에 견주어 더하거나 고친 파일 8개): 유입 9건(BOUNDED 9회 / 9쌍) · 판단 필요 0건(SUFFIX-ATTACHED 0회 / 0쌍). 9쌍 가운데 이 회차가 더한 줄에서 나온 것은 §7 의 시험 파일 이름 여섯(`test_data/` 에 커밋된 fixture — 게임이 아니다)이고, 나머지 셋은 손댄 파일 둘(`STATE.md` · `wie-j2me/src/emulator.rs`)에 전부터 있던 fixture 이름이다(이 회차의 diff 가 더한 줄에는 0).

<!-- corpus-name-inflow v1 subjects=8 tree=c6eb035ca279460b B=9/9 P=1/1 S=0/0 -->
