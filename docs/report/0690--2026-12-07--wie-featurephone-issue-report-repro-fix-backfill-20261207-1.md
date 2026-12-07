## [2026-12-07] 이용자 신고 묶음 5개(신고 9건)를 직접 돌려 다시 만들었다 — 엔진 원인 셋을 고쳤다: 밤 화면이 까맣던 KTF 한 판 · 칸을 고르면 멈추던 LGT 한 판 · 로고 뒤 소리가 없던 같은 판 (wie-featurephone-issue-report-repro-fix-backfill-20261207-1)

**무엇을**: featurephone 이용자가 알린 문제 9건(게임 5판)을 `scripts/report-repro.mjs run` 으로 부팅부터 플레이해 신고 자리까지 갔다. 다시 만든 것 가운데 원인이 엔진에 있고 이 회차에 고칠 수 있는 셋을 고쳤다.

1. **WIPI Java `Graphics.setAlpha` 의 1 ~ 254 를 실제 불투명도로 그린다**(`wie-backend/src/canvas.rs` 의 `Canvas::set_alpha` · MIDP `Graphics` 의 숨은 `alpha` 칸 · `org.kwis.msp.lcdui.Graphics.setAlpha`). 종전에는 0 / 255 로만 들고 그리기에는 쓰지 않았다.
2. **LGT WIPI C SVC `0xef` 를 `0xf0` 과 같은 다각형 그리기로 받는다**(`wie-lgt/src/runtime/svc_ids.rs`). 표에 없는 번호라 실행이 `Unknown LGT WIPIC SVC id 239` 로 끝났다.
3. **`MC_mdaStop` 이 «끝까지 재생되고 아직 멈추지 않은» 클립에도 STOPPED 를 한 번 보낸다**(`wie-wipi-c/src/api/media.rs`). 종전에는 소리가 나는 중인 클립의 멈춤에만 보냈다.
4. `scripts/report-repro.mjs` 의 `measured` — `screen` · `input` · `slow` · `other` 유형에 마지막 화면의 내용 수치(`last_frame_*`)와 재생 수(`plays`)를 싣는다. 종전에는 `null` 이라 `recipe.expect` 가 댈 칸이 없었다.

**왜**: 발권 `wie-featurephone-issue-report-repro-fix-backfill-20261207-1`(`bin/fp-report-autopilot --backfill` · 묶음 5개). 계약 = `~/orchestrator/planning/featurephone-issue-report-autopilot-v1.md` §4.4 ~ §4.6.

**사용자 영향**: ⑴밤이 되면 지도가 통째로 까맣던 KTF 농장 한 판(`5891a0c5d595`)이 어둑한 밤 화면으로 보인다 — 반투명 칠을 쓰는 다른 WIPI Java 판도 같은 길을 탄다(§5). ⑵LGT 한 판(`2a8a3dcd07eb`)이 메뉴에서 칸을 골라도 멈추지 않는다. ⑶같은 판이 로고 소리 뒤에도 배경음과 효과음을 낸다. 느려요 3건(`49ade89578c5`)과 글줄 넘침(`36c859b7df28`)은 다시 만들었지만 이 회차에 고치지 않았다(§3).

### 1. 묶음별 판정

| 묶음(게임 sha12 · 유형) | 신고 | 다시 만듦 | 쪽 | 처분 |
|---|---|---|---|---|
| `49ade89578c5` · slow | 3 | yes | engine | 고치지 않음(§3-1) |
| `2a8a3dcd07eb` · other | 2 | yes | engine | 둘 다 고침(§2-2 · §2-3) |
| `de00506611a5` · other | 2 | no | unknown | 신고 자리에 닿지 못함(§3-3) |
| `36c859b7df28` · other | 1 | partial | engine | 글줄 넘침은 재현 · 멈춤은 재현 안 됨 — 고치지 않음(§3-2) |
| `5891a0c5d595` · other | 1 | yes | engine | 고침(§2-1) |

모든 실행은 release `wie_validate` · `WIE_AOT=off`(브라우저가 싣는 해석기) · 실행마다 `build-slot` 임대 하나다. «전» 은 `origin/main` `ab7e8519f` 의 바이너리(`perf-watch.sh build`), «후» 는 이 브랜치의 수정 커밋이다(§2 의 표는 마지막 엔진 커밋에서 다시 돌린 값).

### 2. 고친 셋 — 원인과 전후

#### 2-1. `5891a0c5d595`(KTF) — 밤이 되면 주인공만 보인다

게임 안 시계가 오후 9시가 되면 지도가 검정 한 색이 되고 주인공 · 말풍선 · HUD 만 남는다(부팅 뒤 약 191초 · 키 38개 · 새 게임 → 들판 → 시계가 가기를 기다린다).

`RUST_LOG=…lcdui=debug` 로 그리기 호출을 읽었다. 밤이 되는 순간 게임은 지도를 타일로 다 그린 뒤 이렇게 부른다.

```text
setAlpha(80) → setColor(0) → fillRect(0, 0, 240, 240) → setAlpha(255)     # 밤이 깊어지면 100
```

검정을 31 % 로 덮어 어둡게 하는 칠이다. 엔진의 `setAlpha` 는 값을 `0 이면 0, 아니면 255` 로만 들었고 `fillRect` 는 그 칸을 읽지도 않아, 덮는 칠이 불투명한 검정이 됐다. 같은 실행에서 `setAlpha` 는 8,184회(255 가 4,097 · 150 이 4,042 · 100 이 28 · 80 이 17) 불렸고, 150 뒤에는 그림 100장이 그려진다(그림자) — 채우기뿐 아니라 그림도 섞여야 한다.

고친 것: 캔버스가 불투명도를 든다(`Canvas::set_alpha`). 채우기 · 그림은 줄 단위로, 선 · 호 · 글자는 화소 단위로 아래 화소와 섞는다. XOR 방식 · `copy_area` · `invert_rect` 는 그대로다. WIPI `setAlpha` 는 받은 값을 0 ~ 255 로 잘라 그대로 들고(`getAlpha` 도 그 값) 그리는 MIDP `Graphics` 에 넘긴다(그쪽 칸은 `255 − alpha` 라, 아무도 쓰지 않은 칸 0 이 불투명이다). **0 은 아무것도 그리지 않는다** — 처음에는 0 을 종전대로 불투명하게 뒀으나, §5 의 전수에서 0 부터 올라가는 페이드(0 · 64 · 128 · 192 · 255)를 쓰는 판을 보고 바꿨다. 0 이 불투명하면 페이드의 첫 장이 번쩍인다.

| | 전 `ab7e8519f` | 후 |
|---|---|---|
| `report-repro run` | PASS · 4238 paints · 38/38 | PASS · 4257 paints · 38/38 |
| 마지막 화면(밤 · 들판) 가운데의 비균일 화소 `last_frame_center_nonuniform_pct` | **0.3** | **54.2** |
| 색 수 `last_frame_distinct_colors` | 147 | 311 |

눈으로도 봤다: 후의 밤 화면은 지도 · 나무 · 울타리가 어둡게 다 보인다.

#### 2-2. `2a8a3dcd07eb`(LGT) — 메뉴에서 칸을 고르면 멈춘다

첫 메뉴의 둘째 항목 → 첫 하위 항목 → 안내 두 장 → 칸 셋이 있는 화면에서 확인을 누르면 실행이 끝난다(3회 중 3회 · 잠긴 칸도 같다).

```text
Fatal error: Unknown LGT WIPIC SVC id 239 (r0=0x4904dca4 r1=0x400fff7c r2=0x400fff5c r3=0x8 …)
```

`0xef` 는 표에 없는 번호였다. 인자는 `0xf0`(다각형)과 같은 꼴이다 — 프레임버퍼 핸들 · 스택의 배열 둘 · 점 8개. 바로 앞 번호이니 다각형 짝의 다른 하나다. `0xf0` 과 같은 `draw_polygon`(외곽선)으로 받았다. 둘 가운데 어느 쪽이 «채움» 인지는 `0xf0` 에 적혀 있는 미결 그대로다(업스트림은 `0xf0` 을 채움으로 읽는다 · `docs/report/0551` §8) — 이 회차는 멈춤만 없앴다.

| | 전 | 후 |
|---|---|---|
| `report-repro run`(키 16개) | **FAIL (error) · 11/16** | **PASS · 16/16** |

후에는 칸을 고르면 세부 목록이 열리고 안내 창 · 되돌아가기가 동작한다.

#### 2-3. `2a8a3dcd07eb`(LGT) — 인증 화면 뒤로 소리가 없다

게임이 만드는 클립은 로고 소리 하나뿐이고, 그 뒤 82초 동안(제목 · 메뉴 · 도입부 · 플레이) `MC_mdaStop` 만 12 ~ 38회 부르고 새 클립을 만들지 않는다. 설정의 소리는 켜져 있다(3 / 5 단계 · 효과음 켬).

순서는 이렇다: 로고 소리가 끝까지 재생된다 → `cb(clip, END_OF_DATA)` → 게임이 그 안에서 `MC_mdaStop(clip)` → **STOPPED 가 오지 않는다** → 게임의 소리 관리자가 멈춤을 기다리며 선다. 엔진은 «소리가 나는 중인 클립» 의 멈춤에만 STOPPED 를 보냈고, END_OF_DATA 가 간 클립은 «이미 멈춘 것» 으로 셌다(`docs/report/0533`). 같은 꼴은 0533 §4 의 `e68b1c8aef85` 에서 한 번 봤다(그때는 END 가 너무 일찍 가던 것을 고쳐 풀렸다).

고친 것: END_OF_DATA 가 간 클립은 «다 재생됐고 아직 멈추지 않은» 상태(`RAN_OUT`)로 두고, 그 뒤 첫 `MC_mdaStop` 에 STOPPED 를 한 번 보낸다. 두 번째 멈춤은 종전처럼 아무것도 보내지 않는다.

| | 전 | 후 |
|---|---|---|
| `report-repro run`(키 26개 · 82초) 재생 수 `plays` | **1** | **9** |
| 클립 핸들 · MIDI 이벤트 | 1 · 67 | 9 · 10,805 |

### 3. 고치지 않은 것

#### 3-1. `49ade89578c5`(KTF) — 느려요 3건

신고에 실려 온 값은 1배속에서 달성 0.77 · 2배속에서 1.52 · 1.63 이다(브라우저 프레임은 초당 58 ~ 59).

- **다시 만들었다**: 신고 핀 `1ca15ebf5` 의 wasm 을 headless Chromium 에서 CPU 4배 감속으로 돌리면 게임 화면이 60초에 392장(초당 6.5장)이다 — «초당 10장도 안 나온다» 그대로다. `node scripts/audio-probe.mjs --json --secs 60 --speed 1 --cpu-throttle <1|4> --jobs 2 --wasm <신고 핀> --wasm <main>` · 두 빌드를 같은 순간에 · load1 약 14 · 1회.

| 조건 | 빌드 | 게임 화면 / 60초 | 달성 배속(중앙값) | busy % | 틱 최대 ms | 첫 화면 ms |
|---|---|---|---|---|---|---|
| 감속 없음 | 신고 핀 `1ca15ebf5` | 1162 | 0.86 | 66.0 | 130 | 2363 |
| 감속 없음 | main `ab7e8519f` | 2217 | 0.93 | 54.3 | 57 | 332 |
| 4배 감속 | 신고 핀 | 392 | 0.83 | 76.9 | 567 | 8804 |
| 4배 감속 | main | 624 | 0.83 | 70.2 | 51 | 776 |

- main 은 같은 조건에서 화면이 1.6 ~ 1.9배 나온다(fpperf-2026-12 착지분). 그래도 4배 감속에서는 CPU 가 모자란 채다(달성 0.83 은 그 지표의 바닥이다).
- **남은 비용의 자리**: 네이티브 해석기 실행을 `/usr/bin/sample` 40초로 보면 엔진 스레드의 약 53 % 가 ARM 해석(`run_interpreter` + `read_page`)이고 엔진의 그리기 경로는 1 % 아래다. `--profile-out` 으로 보면 명령 예산을 다 쓴 실행 조각의 약 절반이 게임 자신의 루프 `0x109400 ~ 0x109468` 에 있다 — RGB565 화소를 풀어 상수색과 섞어 다시 쓰는 반투명 칠(화소당 약 53명령 · 대화 상자의 배경)이다.
- **왜 고치지 않았나**: 그 루프와 같은 바이트는 KTF 코퍼스 190판 가운데 이 판 하나뿐이라, 훅으로 올리면 한 판 전용 행이 된다(무수정 원칙 ⑶). 일반 구현은 해석기 처리량이고 한 회차의 일이 아니다.
- `recipe.expect` 는 적지 못했다 — 네이티브 실행은 이 Mac 에서 CPU 가 모자라지 않아(초당 51장) 고쳐졌는지를 가를 칸이 `report-repro run` 의 산출에 없다.

#### 3-2. `36c859b7df28`(SKT) — 아래 글이 잘린다 · 확인 뒤 멈춘다

- **글줄 넘침은 다시 만들었다**: 아래 대사 상자의 줄이 화면 오른쪽 끝(x = 240)을 넘어 줄 끝 한 글자가 사라진다. 이 판은 글 폭을 묻지 않고(20초에 `drawString` 20회 · `stringWidth` 0회) 단말의 고정 폭 글꼴(한글 12 px · 영문 6 px)로 줄을 스스로 나누는데, 엔진은 글꼴 한 벌을 10 pt(한글 13.3 px)로 그려 222 px 로 맞춘 줄이 약 247 px 가 된다. `docs/report/0631` 의 F4 묶음(19판)에 이 판이 이미 있고, 고칠 길(단말 글꼴 격자)은 전 판의 글자 배치를 바꾼다 — 이 회차에 넣지 않았다. 제안은 `docs/worklog/2026-12-02-fpperf-c1c-census-frame-review-broken.json` 에 열려 있다.
- **멈춤은 다시 만들지 못했다**: 실행 10회 · 키 약 380개 · 본 화면 약 250장 · 부팅부터 약 3분. 키마다 0.5초 안에 화면이 바뀌었다. 몇 초 서는 자리는 게임 자신의 로딩 안내 화면뿐이고 1배속 3.0초 · 2배속 1.5초라 게스트 시계의 타이머다. GC 60회에 합 1 ms.

#### 3-3. `de00506611a5`(KTF) — 퀘스트 중 집에 들어가면 로딩이 끝나지 않는다

신고 자리에 닿지 못했다. 진행 저장이 붙지 않아 새 게임부터 해야 했고, 실행 13회 · 키 1,821개 · 에뮬레이션 약 35분 · 본 화면 약 450장으로 도입부 · 첫 전투 · 첫 퀘스트 완료까지 갔다. 그 사이 맵 전환 4곳 · 저장 불러오기 7회는 전부 끝까지 갔다(멈춤 0). 게임 자신의 저장은 `--import-saves` 로 이어진다 — 그 마을 근처의 저장이 있으면 그 자리부터 볼 수 있다.

### 4. 시험

- `wie-backend` `test_alpha_mixes_fills_lines_and_images_with_what_is_there` — 불투명도 80 의 채우기 · 선 · 그림이 같은 값으로 섞이고, 255 로 되돌리면 덮는다.
- `wie-wipi-java` `test_set_alpha_mixes_a_fill_with_what_is_under_it` — `setAlpha(80)` + 검정 `fillRect` 가 흰 바탕을 어둡게만 하고, `reset` 뒤에는 덮는다. `test_alpha_stroke_xor_and_reset_state` 의 `getAlpha` 기대값은 255 에서 준 값(42)으로 바꿨다.
- `wie-lgt` `wipic_svcs_0x68_0xf0_0x19c_0x44c_keep_the_fork_meaning` 에 `0xef` 한 줄.
- `wie-wipi-c` `one_shot_ends_with_end_of_data_test` — END_OF_DATA 뒤 첫 멈춤에 STOPPED 한 번, 두 번째는 없음(종전 기대는 «없음» 이었다).
- `node scripts/report-repro.mjs selftest` 51/51(화면 유형의 `measured` 한 건 추가).
- 키 레시피: 묶음 디렉터리의 `repro.json`(`recipe.keys` · `recipe.expect`) — git 밖이다.

### 5. 다른 판에 닿는 넓이

**불투명도**: `setAlpha` 라는 이름을 담은 코퍼스 파일은 464개 가운데 100개(고유 91판 · KTF 84 · LGT 7)다. 그 91판을 `scripts/frame-parity.mjs`(main 두 번 · 브랜치 한 번을 같은 순간에 · 부팅 8초 · 키 없음 · `--retry 1` · long 임대 780초)로 댔다 — 예산 안에 77판.

| 플랫폼 | 잰 판 | same | alike | mismatch |
|---|---:|---:|---:|---:|
| KTF | 70 | 49 | 2 | 19 |
| LGT | 7 | 7 | 0 | 0 |

- mismatch 19판은 전부 부팅 10초 안에 `setAlpha` 에 1 ~ 254 를 넘긴다(판마다 값의 분포를 찍었다 — 50 · 100 · 150 · 255 / 0 · 64 · 128 · 192 · 255 / 25 ~ 153 의 13단 / 0 ~ 263 의 243값 등). 곧 «반투명을 청한 판» 이고, 바뀐 그림이 고친 결과다. 256 · 260 · 448 처럼 255 를 넘는 값도 온다 — 255 로 자른다(불투명).
- 그 가운데 5판을 main 과 나란히 1초 간격 12장으로 찍어 3판을 눈으로 봤다: 로고가 서서히 나타나고, 제목 화면의 «아무 키나 누르세요» 가 깜빡인다. 깨진 화면은 없었다.
- 못 잰 14판과 same 56판은 이 8초 안에 반투명을 청하지 않았거나 청한 그림이 같았다는 것까지다 — 플레이 중의 장면은 이 자가 보지 않는다.
- 이 sweep 은 0 을 불투명으로 두던 첫 커밋(`4fb8ebd31`)에서 돌렸다. 0 을 «안 그림» 으로 바꾼 뒤에는 위 5판만 다시 찍었다.

**멈춤 뒤의 STOPPED**: 클립 콜백에 소리가 달린 여섯 판(`docs/report/0533` 이 짚은 판)과 신고 판을 main 과 브랜치로 같은 순간에 60초(기본 키 순환) 돌렸다.

| 판 | main: 재생 · 멈춤 · 핸들 | 브랜치 |
|---|---|---|
| `e68b1c8aef85` | 6 · 5 · 6 | 6 · 5 · 6 |
| `4a4d2ac046f7` | 2 · 1 · 2 | 2 · 1 · 2 |
| `f981d228b757` | 2 · 1 · 2 | 2 · 1 · 2 |
| `863b8ab6a21d` | 3 · 2 · 3 | 3 · 2 · 3 |
| `87b04639cdfe` | 3 · 2 · 3 | 3 · 2 · 3 |
| `5814101b8010` | 8 · 7 · 8 | 8 · 7 · 8 |
| `2a8a3dcd07eb`(신고 판) | 1 · 1 · 1 | 2 · 1 · 2 |

일곱 판 모두 두 쪽 PASS 이고 화면 수는 ±3 안이다. 전수(END_OF_DATA 를 받는 판 56 — 0533)는 돌리지 않았다.

**`0xef`**: 표에 없던 번호라, 부르던 판은 그 자리에서 실행이 끝났었다 — 넓어지는 쪽만 있다.

### 6. 게이트

`cargo fmt --all -- --check` rc 0 · `cargo clippy --all -- -D warnings` rc 0 · wasm 두 줄 rc 0 · `cargo +beta clippy --all -- -D warnings` rc 0 · `RUST_MIN_STACK=4194304 cargo test --all` 85 묶음 1,178 passed rc 0. 엔진 러너 여섯 픽스처 PASS(키 구동 둘은 `--inject --expect-last-frame` rc 0). `npm run audit` PASSED · `check-engine-contract.mjs` 146 pass(WASM 표면은 바뀌지 않았다).

### 7. 남은 것

- 느려요 묶음(`49ade89578c5`)은 «확인» 에 선다. 해석기 처리량이 오르면 §3-1 의 표를 같은 명령으로 다시 잰다.
- `2a8a3dcd07eb` 묶음에는 서로 다른 두 문제가 한 묶음으로 묶여 있었다(게임 · 유형이 같아서). 이번에는 둘 다 고쳤고 묶음의 `recipe.expect` 가 둘을 함께 본다.
- LGT `0xef` · `0xf0` 가운데 어느 쪽이 채움인지는 여전히 미결이다(둘 다 외곽선).
- `de00506611a5` 는 그 마을 근처의 저장이 있어야 볼 수 있다.

### 8. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`: 유입 9건(BOUNDED) · 판단 필요 0건(SUFFIX-ATTACHED). 9건은 전부 이 회차가 손댄 두 파일(`scripts/report-repro.mjs` 의 픽스처 이름 · `wie-lgt/src/runtime/svc_ids.rs` 의 기존 주석)에 **이미 있던 줄**이다 — 이 회차가 더한 줄(`git diff origin/main...HEAD` 의 `+` 줄)에는 0건이다.


<!-- corpus-name-inflow v1 subjects=15 tree=0b286ed3b5050a0b B=10/9 P=0/0 S=0/0 -->
