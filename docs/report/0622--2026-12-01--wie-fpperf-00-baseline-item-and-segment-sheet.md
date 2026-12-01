## [2026-12-01] fpperf 캠페인 기준선 시트 — 엔진 쪽 17 세분류 · 구간 4 · 전체의 지표 정의, 재는 명령 한 줄, 두 핀(라이브 `7e8bc4f9` · 시작 `ff11f27f0`)의 값 (wie-fpperf-00-baseline-item-and-segment-sheet)

**무엇을**: fpperf-2026-12 캠페인의 «전» 값을 고정했다. 엔진 쪽 세분류 17개(E1 ~ E5 · P1 ~ P4 · A1 ~ A5 · B1 ~ B3)와 구간 4개(G1 ~ G4) · 전체(ALL) 각각에 지표와 그것을 재는 명령을 정하고, 라이브 핀 `7e8bc4f9` 과 시작 핀 `ff11f27f0` 에서 두 번씩 쟀다. 그 표를 rev 둘만 주면 다시 뽑는 스크립트 하나(`scripts/fpperf-sheet.mjs`)를 남겼고, 브라우저 탐침(`scripts/audio-probe.mjs`)이 부팅 · 표출 · 메모리 · 키→페인트 · 세이브 값을 같이 내도록 칸을 더했다. 엔진 코드는 바꾸지 않았다.

**왜**: 운영자 지시 2026-12-01(캠페인 체크리스트 `~/orchestrator/planning/featurephone-emulator-perf-campaign-2026-12.md`). 세분류마다의 개선 회차가 같은 날 병행으로 돌았고 각자 자기 정의로 «전/후» 를 적었다 — 재점검 회차(`wie-fpperf-f1-…`)가 항목 · 구간 · 전체를 **같은 자** 로 다시 재려면 그 자와 «전» 값이 한 곳에 있어야 한다.

**사용자 영향**: 없다. 측정 도구와 문서뿐이고 엔진 · 산출물 · 지원 목록은 그대로다.

### 1. «나중 값» 을 같은 표로 뽑는 명령

```
node scripts/fpperf-sheet.mjs run <rev A> <rev B> <out dir>     # 예: run ff11f27f0 origin/main game_lab/fpperf-f1/main
```

- 두 rev 를 `perf-watch.sh build` 로 짓고(sha12 로 보관 · 이미 있으면 그대로 쓴다), 회(rep)마다 `build-slot run --long` 임대 1건(네이티브 → 브라우저 → 산출물 · 약 21분)을 잡아 재고, `<out dir>/sheet.tsv`(이 회차의 `baseline.tsv` 와 같은 열) · `sheet.md` 를 쓴다. 이어 돌리면 디스크에 있는 행은 다시 재지 않는다. ★값 없이 끝난 실행(오류로 끝난 짝)도 `<out dir>/rows.jsonl` 에 행으로 남아 «잰 것» 으로 세어진다(`phaseAxis` 의 `done` 은 행의 유무만 본다) — 표에는 «못 쟀다» 로 보인다. 그 칸을 다시 재려면 `rows.jsonl` 에서 그 (axis · rep · sample) 행을 지우고 이어 돌린다.
- `<out dir>` 에는 게임 경로가 든 표본 목록과 콜 그래프가 남는다 — `game_lab/` 아래에 둔다.
- A 와 B 는 표본마다 **같은 순간에** 뜬다. 값은 «같은 행의 A 대 B» 로만 읽는다 — 다른 날 잰 표의 절대값과 견주지 않는다(§7).

### 2. 자 — 축 셋

| 축 | 실행 | 단위 | 호스트 부하에 |
|---|---|---|---|
| native | `WIE_AOT=off wie_validate --timeout 60 --max-ticks 100000000000 --pacing 0`(키 없음 · 해석기 = 제품 엔진)을 `/usr/bin/time -l -p` 아래에서, `/usr/bin/sample <pid> 56 1`(1 ms)을 붙여 | 버킷의 몫(%) · 1000 paints 당 CPU ms · 바이트 · 횟수 | 몫과 paint 당 값은 버틴다(§6) |
| browser | `audio-probe.mjs --json --secs 60 --jobs 2 --wasm A --wasm B`(headless Chromium · 셸과 같은 wasm 경로 · 기본 키 순환). 키로만 그리는 픽스처 둘은 20초 | paints · 틱 안 시간(ms) · 바이트 · 틱 수 | 시간 값은 페이지 시계라 흔들린다 — load1 병기 · A/B 동시 |
| static | `wasm-size.mjs`(1회) · `wasm-compile-probe.mjs --browser chromium --reps 3` | 바이트 · ms | 바이트는 결정적 |

**네이티브 러너는 쉬지 않는다** — 게임이 자는 동안에도 시계를 읽으며 돈다. 그래서 그 CPU 초는 «한 일» 이 아니라 스케줄러가 준 몫이고(`docs/report/0588` §4), 이 시트는 CPU 초를 그대로 적지 않는다. 일꾼 스레드의 표본을 버킷으로 나눠:

- 버킷 ms / 1000 paints = 버킷 표본 ÷ 스레드 표본 × CPU ms ÷ paints × 1000 (마감까지 돈 실행 · paints ≥ 100 일 때만)
- 버킷 몫 = 버킷 표본 ÷ «엔진이 한 일», 엔진이 한 일 = 스레드 표본 − 헛돌기(`spin`) − 검증기 화면 통계(`validator`). 둘 다 브라우저 호스트에는 없는 값이다.

버킷 규칙(`fpperf-sheet.mjs` 의 `BUCKETS` · 프레임 이름은 `xcrun llvm-cxxfilt` 로 푼 Rust 경로):

- **API 버킷**(그리기 · 소리 · 저장 · 꾸러미 풀기 · 클래스 적재 · GC · 3D)은 가장 바깥 프레임이 그 아래를 전부 갖는다 — 캔버스 호출이 부른 배열 쓰기는 Java 가 하든 ARM 코어가 하든 그리기다.
- **계층 버킷**(이벤트 · JVM · ARM · 실행기)은 서로를 양방향으로 부른다(이벤트 루프가 게임을 돌리고 게임이 이벤트 루프를 돈다). API 프레임이 없는 표본만 받고, 가장 안쪽 계층이 갖는다.
- 어떤 표본에서 그 버킷이 엔진 일의 0.5% 에 못 미치면 그 행은 싣지 않는다 — 그 세분류의 표본이 아니다.

A1 회차가 스크래치(`game_lab/fpperf-a1/prof.mjs`)로 쓴 방식을 repo 로 옮긴 것이고, 그 회차의 그래프 7개에 돌려 그리기 몫이 같게 나오는 것을 확인했다(`835acd535a5f` 18.3% ↔ A1 의 18.13% · `155972cac664` 6.7% ↔ 6.55% — 남는 차이는 이 시트가 MIDP `lcdui::image` 모듈을 통째로 그리기에 넣어서다).

### 3. 세분류별 지표와 표본

표본은 `perf-watch.mjs` 의 SAMPLES 9개(플랫폼 4 × 2 · sha12)에 셋을 더했다: SKT 3D 클래스를 부르는 코퍼스의 유일한 판 `71d1d8235bd1`(A5 · §5) · 키로만 그리는 재배포 가능 픽스처 `test_data/keydraw_{ktf,lgt}.zip`(A4 · G2).

| 코드 | 지표(단위) | 축 | 표본 | 무엇을 보나 · 못 보나 |
|---|---|---|---|---|
| E1 ARM 해석기 | `arm_cpu_ms_per_1000_paints`(ms) · `arm_share_of_engine_work`(%) | native | KTF · LGT | ARM 코어 계층의 자기 몫(실행 루프 · 메모리 접근 · SVC 진입/복귀 글루). 그리기 등 API 안에서 코어가 한 메모리 접근은 그 API 의 몫이다 |
| E2 브라우저 AOT | `interp_busy_ms_per_1000_paints`(ms) · `browser_paints_per_60s` | browser | KTF · LGT | 브라우저에서 ARM 판 프레임 하나에 메인 스레드가 엔진에 묶이는 시간 — AOT 배선이 줄일 값. 두 핀 모두 브라우저에는 AOT 가 없다(`aot: None`) |
| E3 실행기 · 예산 | `executor_cpu_ms_per_1000_paints`(ms) · `idle_cpu_ms_per_50m_ticks`(ms · `8238f5449347`) · `tick_busy_pct`(%) | native · browser | 전부 | 실행기 계층의 자기 몫(`System` 복제 · 태스크 표) · 빈 걸음 값 · 브라우저에서 60초 가운데 `tick()` 안에 있은 몫(자는 판이면 «자는 동안의 값») |
| E4 메모리 | `native_peak_footprint_bytes`(B) · `wasm_memory_bytes_boot` · `wasm_memory_bytes_end`(B) | native · browser | 전부 | `time -l` 의 peak memory footprint · 생성자 직후와 60초 뒤의 `WebAssembly.Memory` 크기. 힙 초기화 CPU 는 따로 가르지 않았다(부팅 값 P 에 든다) |
| E5 JVM 경로 | `jvm_cpu_ms_per_1000_paints`(ms) · `jvm_share_of_engine_work`(%) · `gc_count_per_1000_paints` | native | Java 로 도는 판 | JVM 계층의 자기 몫(해석 · 필드/메서드 해소 · 호출 글루 · 클래스 라이브러리) · `--pacing` 의 GC 횟수. GC 시간(`gc_ms`)은 벽시계라 싣지 않았다 |
| P1 KTF 부팅 · P2 LGT 부팅 · P3 SKT·J2ME 부팅 | `boot_engine_ms_to_first_paint`(ms) · `boot_ticks_to_first_paint`(틱) · P3 는 `classload_share_of_engine_work`(%)도 | browser(+native) | 플랫폼별 2 | 생성자 + 첫 페인트까지의 `tick()` 안 시간(엔진 쪽 몫 · wasm 받기/컴파일 제외). 단계별(풀기 · 패치 훑기 · 클래스 적재 …) 분해는 각 P 회차의 계측 몫이다 |
| P4 판별 · 풀기 | `identify_ms` · `constructor_ms`(ms) · `archive_share_of_engine_work`(%) | browser(+native) | 전부 | `identify()` 1회와 생성자 1회(꾸러미 풀기가 여기 든다). 할당 바이트 · 패스 수는 계측 없이는 안 보인다 |
| A1 그래픽 | `draw_path_cpu_ms_per_1000_paints`(ms) · `draw_path_share_of_engine_work`(%) | native | 그리는 판 | 캔버스 · 이미지 해석 · 글자 · WIPI-C 영역 왕복 · MIDP 이미지 글루(A1 회차의 M2 와 같은 정의) |
| A2 사운드 | `audio_cpu_ms_per_1000_paints`(ms) · `audio_share_of_engine_work`(%) · `plays_per_60s` | native · browser | 소리 내는 판 | SMAF/MIDI 해석 · 시퀀스 · 싱크 호출의 몫 · 워클릿으로 나간 play 수(값이 아니라 «같은 장면인가» 를 보는 칸) |
| A3 저장 | `export_saves_ms`(ms · 20회 평균) · `export_saves_bytes`(B) · `save_share_of_engine_work`(%) | browser · native | 60초 안에 저장한 판 | `export_saves()` 1회 값과 크기. 크기별(4 KB · 400 KB · 4 MB) 값은 A3 회차의 `save-export-probe.mjs`(PR #652)가 잰다 |
| A4 입력 · 타이머 | `key_to_paint_ticks`(틱) · `key_to_paint_ms`(ms) · `event_share_of_engine_work`(%) | browser · native | 픽스처 2 · 전부 | `key_down` 뒤 그 키가 그린 페인트까지 — 키로만 그리는 픽스처라야 «그 키의 페인트» 다. 타이머 지각(`pacing` 의 `timer_late`)은 벽시계 + 굶은 호스트 값이라 표에 넣지 않았다(§7) |
| A5 SKVM 3D | `mascot_cpu_ms_per_1000_paints`(ms) · `mascot_share_of_engine_work`(%) | native | `71d1d8235bd1` | `wie_skvm::mascot` 아래의 몫 |
| B1 화면 표출 | `present_ms_per_1000_paints`(ms) · `present_bytes_per_paint`(B) · `browser_paints_per_60s` | browser | 전부 | `putImageData`(엔진의 뒤 캔버스로 한 장) 안의 시간과 바이트. 보이는 캔버스로의 복사(`drawImage`)와 할당은 안 보인다 |
| B2 워클릿 · 폰트 | `audio_post_bytes_per_60s`(B) · `worklet_hold_max_ms`(ms) | browser | 소리 내는 판 | 워클릿 포트로 나간 바이트(어림 — 형식 배열 길이 + 수 8 B) · MIDI play 가 워클릿에서 기다린 최대. `process()` 양자당 값과 폰트 해석 ms 는 워클릿 안 계측이 있어야 한다(§5) |
| B3 산출물 | `wasm_raw` · `wasm_brotli` · `glue_raw`(B) · `compile_chromium_ms` · `init_chromium_ms`(ms) | static | – | B3 회차의 정의 그대로(`docs/report/0617`) |

### 4. 구간(엔진 쪽 몫)과 전체

| 코드 | 구간 | 지표 | 정의 |
|---|---|---|---|
| G1 | 파일 바이트 → 첫 페인트 | `first_paint_engine_ms`(ms) · `first_paint_wall_ms`(ms) | 엔진 몫 = `new WieEmulator(…)` + 첫 `putImageData` 까지의 `tick()` 안 시간. 벽시계 값은 생성자 시작부터 첫 페인트까지(틱 사이 rAF 대기 포함) |
| G2 | `key_down` → 그 키가 반영된 페인트 | `key_to_paint_ticks` · `key_to_paint_ms` | 픽스처에서 키마다, 다음 페인트까지의 틱 수와 ms 의 중앙값(키 12개 안팎) |
| G3 | 게임 안 저장 → `export_saves` 바이트 변화 | `export_saves_ms` · `export_saves_bytes` | 저장 API 는 메모리 안 저장소(`db_store` · `fs_store`)를 그 자리에서 고치고 `export_saves()` 는 그것을 읽는다(`wie_featurephone/src/lib.rs`) — 저장과 바이트 변화 사이에 틱 경계가 없다. 그래서 구간의 엔진 몫은 «내보내기 1회의 값» 이다. 저장 호출 시각 자체는 엔진 계측 없이는 호스트에서 안 보인다 |
| G4 | 재생 요청 → 싱크로 나가는 첫 명령 | `play_tick_ms_median`(ms) · `worklet_hold_max_ms`(ms) | 요청과 포트로의 `play` 는 같은 `tick()` 안이다 — play 를 낸 틱의 길이가 그 구간의 상한이다(같은 실행의 전체 틱 중앙값과 견준다). 워클릿이 받아서 소리를 시작하기까지는 hold |
| ALL | 표준 60초 시나리오 | `engine_busy_s_per_60s`(s) · `engine_busy_ms_per_1000_paints`(ms) · `engine_work_cpu_ms_per_1000_paints`(ms) | 브라우저: 60초(기본 키 순환) 가운데 `tick()` 안에 있은 초 — 제품 엔진이 메인 스레드를 쥔 시간 — 와 그것을 그린 장수로 나눈 값. ★프레임 예산을 채우는 판은 엔진이 느려져도 쥐는 초가 같고 장수가 준다(§8) — 그런 판은 장당 값으로 읽는다. 네이티브: 헛돌기 · 검증기를 뺀 CPU ms / 1000 paints. 플랫폼마다 표본 2 |

### 5. 두 핀의 값

**두 핀은 같은 엔진이다.** `git diff 7e8bc4f9 ff11f27f0` 는 `docs/` · `scripts/` · `*.md` 밖에서 비어 있고(그 사이 커밋 11개는 전부 `perf-watch` 와 회차 문서), 두 rev 로 지은 wasm 은 바이트가 같다(둘 다 18,397,097 B · sha256 앞 12자 `1e92d05fcec2`). 제품 매니페스트의 18,443,513 B 는 같은 소스를 CI 의 도구로 지은 값이다. 그래서 아래 표의 A 대 B 는 «전/후» 가 아니라 **같은 엔진을 같은 순간에 두 번 잰 것** 이고, 두 열의 차는 전부 자의 잡음이다 — §6 이 그것을 문턱으로 쓴다. 캠페인의 «전» 값은 두 열 어느 쪽이든 같다.

잰 때: 2026-12-01 22:07 ~ 22:48 · 2회(임대 2건) · load1 20 ~ 76(캠페인 첫날 — 전수 실행과 다른 레인의 측정이 같이 돌았다).

요약(행 전체는 아래 접힌 표 · `~/orchestrator/reports/evidence/wie-fpperf-00-baseline-item-and-segment-sheet/baseline.tsv` 와 같은 내용):

| 코드 | 지표 | 단위 | 표본 수 | 값(표본별 · 두 핀 평균) 최소 ~ 최대 | 문턱 % 최소 ~ 최대 | 문턱이 5% 인 표본 |
|---|---|---|---:|---|---|---:|
| E1 | `arm_cpu_ms_per_1000_paints` | ms | 4 | 1092 ~ 7211 | 12.8 ~ 41.6 | 0 |
| E1 | `arm_share_of_engine_work` | pct | 4 | 10.7 ~ 82.3 | 5 ~ 50.6 | 1 |
| E2 | `interp_busy_ms_per_1000_paints` | ms | 4 | 12679 ~ 63517 | 7 ~ 46.4 | 0 |
| E2 | `browser_paints_per_60s` | paints | 4 | 182 ~ 814 | 5 ~ 30.2 | 1 |
| E3 | `executor_cpu_ms_per_1000_paints` | ms | 7 | 30.8 ~ 2875 | 35.8 ~ 98.6 | 0 |
| E3 | `idle_cpu_ms_per_50m_ticks` | ms | 1 | 8229 | 6.6 | 0 |
| E3 | `tick_busy_pct` | pct | 8 | 7.37 ~ 86.8 | 5 ~ 46.8 | 4 |
| E4 | `native_peak_footprint_bytes` | B | 8 | 7.0 MiB ~ 38.5 MiB | 5 ~ 50.8 | 4 |
| E4 | `wasm_memory_bytes_boot` | B | 8 | 4.8 MiB ~ 269.0 MiB | 5 | 8 |
| E4 | `wasm_memory_bytes_end` | B | 8 | 7.9 MiB ~ 269.0 MiB | 5 ~ 10 | 7 |
| E5 | `jvm_cpu_ms_per_1000_paints` | ms | 7 | 279 ~ 12748 | 8.6 ~ 64.8 | 0 |
| E5 | `jvm_share_of_engine_work` | pct | 8 | 4.96 ~ 74.4 | 5 ~ 37.4 | 1 |
| E5 | `gc_count_per_1000_paints` | count | 3 | 21.1 ~ 50.3 | 5 ~ 60.8 | 1 |
| P1 | `boot_engine_ms_to_first_paint` | ms | 2 | 628 ~ 650 | 24.2 ~ 32.6 | 0 |
| P1 | `boot_ticks_to_first_paint` | ticks | 2 | 13.3 ~ 16 | 28.6 ~ 62.6 | 0 |
| P2 | `boot_engine_ms_to_first_paint` | ms | 2 | 440 ~ 1016 | 13.2 ~ 23.8 | 0 |
| P2 | `boot_ticks_to_first_paint` | ticks | 2 | 7.75 ~ 46.5 | 6.4 ~ 25 | 0 |
| P3 | `boot_engine_ms_to_first_paint` | ms | 4 | 168 ~ 314 | 15.4 ~ 39.2 | 0 |
| P3 | `boot_ticks_to_first_paint` | ticks | 4 | 2 | 5 | 4 |
| P3 | `classload_share_of_engine_work` | pct | 4 | 0.375 ~ 1.34 | 41.4 ~ 400 | 0 |
| P4 | `identify_ms` | ms | 8 | 10.6 ~ 58 | 5 ~ 100 | 1 |
| P4 | `constructor_ms` | ms | 8 | 11.7 ~ 222 | 8.4 ~ 148.8 | 0 |
| P4 | `archive_share_of_engine_work` | pct | 0 | 못 쟀다 | – | – |
| A1 | `draw_path_cpu_ms_per_1000_paints` | ms | 7 | 376 ~ 6463 | 5 ~ 33.2 | 1 |
| A1 | `draw_path_share_of_engine_work` | pct | 7 | 4.29 ~ 57.7 | 5.4 ~ 52.8 | 0 |
| A2 | `audio_cpu_ms_per_1000_paints` | ms | 0 | 못 쟀다 | – | – |
| A2 | `audio_share_of_engine_work` | pct | 0 | 못 쟀다 | – | – |
| A2 | `plays_per_60s` | count | 8 | 1 ~ 56 | 5 ~ 115.8 | 6 |
| A3 | `export_saves_ms` | ms | 8 | 0.0105 ~ 0.02 | 66.6 ~ 400 | 0 |
| A3 | `export_saves_bytes` | B | 8 | 60 ~ 20236 | 5 | 8 |
| A3 | `save_share_of_engine_work` | pct | 0 | 못 쟀다 | – | – |
| A4 | `key_to_paint_ticks` | ticks | 2 | 1 | 5 | 2 |
| A4 | `key_to_paint_ms` | ms | 2 | 17.9 ~ 18.4 | 11.8 ~ 34.6 | 0 |
| A4 | `event_share_of_engine_work` | pct | 5 | 1.23 ~ 9.49 | 66.6 ~ 270.8 | 0 |
| A5 | `mascot_cpu_ms_per_1000_paints` | ms | 1 | 0 | 5 | 1 |
| A5 | `mascot_share_of_engine_work` | pct | 1 | 0 | 5 | 1 |
| B1 | `present_ms_per_1000_paints` | ms | 8 | 27.7 ~ 36.5 | 9.6 ~ 55.8 | 0 |
| B1 | `present_bytes_per_paint` | B | 8 | 154880 ~ 307200 | 5 | 8 |
| B1 | `browser_paints_per_60s` | paints | 8 | 182 ~ 2145 | 5 ~ 30.2 | 5 |
| B2 | `audio_post_bytes_per_60s` | B | 8 | 15188 ~ 4.7 MiB | 5 ~ 59.4 | 7 |
| B2 | `worklet_hold_max_ms` | ms | 7 | 0 | 5 | 7 |
| B3 | `wasm_raw` | B | 1 | 17.5 MiB | 5 | 1 |
| B3 | `wasm_brotli` | B | 1 | 2.9 MiB | 5 | 1 |
| B3 | `glue_raw` | B | 1 | 41667 | 5 | 1 |
| B3 | `compile_chromium_ms` | ms | 1 | 19.3 | 25.6 | 0 |
| B3 | `init_chromium_ms` | ms | 1 | 49.5 | 55.6 | 0 |
| G1 | `first_paint_engine_ms` | ms | 8 | 168 ~ 1016 | 13.2 ~ 39.2 | 0 |
| G1 | `first_paint_wall_ms` | ms | 8 | 164 ~ 1091 | 12.6 ~ 39.8 | 0 |
| G2 | `key_to_paint_ticks` | ticks | 2 | 1 | 5 | 2 |
| G2 | `key_to_paint_ms` | ms | 2 | 17.9 ~ 18.4 | 11.8 ~ 34.6 | 0 |
| G3 | `export_saves_ms` | ms | 8 | 0.0105 ~ 0.02 | 66.6 ~ 400 | 0 |
| G3 | `export_saves_bytes` | B | 8 | 60 ~ 20236 | 5 | 8 |
| G4 | `play_tick_ms_median` | ms | 8 | 2.6 ~ 38 | 14.2 ~ 354.2 | 0 |
| G4 | `worklet_hold_max_ms` | ms | 7 | 0 | 5 | 7 |
| ALL | `engine_busy_s_per_60s` | s | 8 | 4.42 ~ 52.1 | 5 ~ 46.8 | 4 |
| ALL | `engine_busy_ms_per_1000_paints` | ms | 8 | 7938 ~ 63517 | 5 ~ 46.4 | 3 |
| ALL | `engine_work_cpu_ms_per_1000_paints` | ms | 7 | 2954 ~ 17122 | 10.2 ~ 46 | 0 |

<details><summary>전체 표 — 지표 × 표본 × 두 핀(2회 평균 · Δ% 는 같은 엔진끼리의 차 = 잡음)</summary>

| item | metric | unit | sample | `7e8bc4f9` | `ff11f27f0` | Δ% (B vs A) | ±% | 짝 최대 |Δ|% | 문턱 % | load1 |
|---|---|---|---|---:|---:|---:|---:|---:|---:|---:|
| E1 | arm_cpu_ms_per_1000_paints | ms | `1065985081fc` | 1206.5 | 1211 | 0.4 | 16.2 | 20.8 | 41.6 | 31.8 |
| E1 | arm_cpu_ms_per_1000_paints | ms | `155972cac664` | 2627.5 | 2636 | 0.3 | 16.3 | 9.9 | 32.6 | 26.6 |
| E1 | arm_cpu_ms_per_1000_paints | ms | `0606d43702e7` | 1077 | 1106 | 2.7 | 13.2 | 12.3 | 26.4 | 39.9 |
| E1 | arm_cpu_ms_per_1000_paints | ms | `3cc7a9b4cb15` | 7087 | 7334 | 3.5 | 3.3 | 6.4 | 12.8 | 36.2 |
| E1 | arm_share_of_engine_work | pct | `1065985081fc` | 10.43 | 10.975 | 5.2 | 9.1 | 25.3 | 50.6 | 31.8 |
| E1 | arm_share_of_engine_work | pct | `155972cac664` | 47.63 | 46.98 | -1.4 | 6.7 | 6 | 13.4 | 26.6 |
| E1 | arm_share_of_engine_work | pct | `0606d43702e7` | 30.74 | 28.92 | -5.9 | 8.9 | 14.1 | 28.2 | 39.9 |
| E1 | arm_share_of_engine_work | pct | `3cc7a9b4cb15` | 82.2 | 82.455 | 0.3 | 0.4 | 0.8 | 5 | 36.2 |
| E2 | interp_busy_ms_per_1000_paints | ms | `1065985081fc` | 24584.65 | 23917.9 | -2.7 | 23.2 | 12.4 | 46.4 | 45.7 |
| E2 | interp_busy_ms_per_1000_paints | ms | `155972cac664` | 63576.95 | 63456.4 | -0.2 | 3.5 | 1.1 | 7 | 47.9 |
| E2 | interp_busy_ms_per_1000_paints | ms | `0606d43702e7` | 12597.95 | 12760.3 | 1.3 | 4.9 | 5.7 | 11.4 | 48.6 |
| E2 | interp_busy_ms_per_1000_paints | ms | `3cc7a9b4cb15` | 48459.2 | 47247.35 | -2.5 | 1.7 | 4 | 8 | 45.2 |
| E2 | browser_paints_per_60s | paints | `1065985081fc` | 182.5 | 182 | -0.3 | 0.3 | 0.5 | 5 | 45.7 |
| E2 | browser_paints_per_60s | paints | `155972cac664` | 699.5 | 701.5 | 0.3 | 3.1 | 1.6 | 6.2 | 47.9 |
| E2 | browser_paints_per_60s | paints | `0606d43702e7` | 797 | 830 | 4.1 | 3.3 | 8.1 | 16.2 | 48.6 |
| E2 | browser_paints_per_60s | paints | `3cc7a9b4cb15` | 674 | 726.5 | 7.8 | 6.3 | 15.1 | 30.2 | 45.2 |
| E3 | executor_cpu_ms_per_1000_paints | ms | `835acd535a5f` | 162 | 167.5 | 3.4 | 10.5 | 20 | 40 | 40.9 |
| E3 | executor_cpu_ms_per_1000_paints | ms | `d1234e0ddb75` | 2866.5 | 2883.5 | 0.6 | 39.4 | 16.6 | 78.8 | 30.2 |
| E3 | executor_cpu_ms_per_1000_paints | ms | `1065985081fc` | 869.5 | 943.5 | 8.5 | 7 | 20.1 | 40.2 | 31.8 |
| E3 | executor_cpu_ms_per_1000_paints | ms | `155972cac664` | 224 | 223.5 | -0.2 | 17.9 | 8.7 | 35.8 | 26.6 |
| E3 | executor_cpu_ms_per_1000_paints | ms | `0606d43702e7` | 304.5 | 333 | 9.4 | 24.8 | 49.3 | 98.6 | 39.9 |
| E3 | executor_cpu_ms_per_1000_paints | ms | `3cc7a9b4cb15` | 344.5 | 409 | 18.7 | 25.4 | 44.7 | 89.4 | 36.2 |
| E3 | executor_cpu_ms_per_1000_paints | ms | `71d1d8235bd1` | 28 | 33.5 | 19.6 | 10.7 | 44 | 88 | 36.9 |
| E3 | idle_cpu_ms_per_50m_ticks | ms | `8238f5449347` | 8231 | 8226.5 | -0.1 | 3.3 | 0.1 | 6.6 | 37.3 |
| E3 | tick_busy_pct | pct | `835acd535a5f` | 39.54 | 39.445 | -0.2 | 2 | 1.7 | 5 | 37.1 |
| E3 | tick_busy_pct | pct | `bf5b031018aa` | 12.745 | 12.73 | -0.1 | 0.9 | 0.6 | 5 | 54.6 |
| E3 | tick_busy_pct | pct | `976141a9525b` | 86.87 | 86.775 | -0.1 | 0.1 | 0.2 | 5 | 56.3 |
| E3 | tick_busy_pct | pct | `d1234e0ddb75` | 85.195 | 86.43 | 1.4 | 1.5 | 3.1 | 6.2 | 49.7 |
| E3 | tick_busy_pct | pct | `1065985081fc` | 7.485 | 7.255 | -3.1 | 23.4 | 12.7 | 46.8 | 45.7 |
| E3 | tick_busy_pct | pct | `155972cac664` | 74.045 | 74.12 | 0.1 | 1.8 | 2.2 | 5 | 47.9 |
| E3 | tick_busy_pct | pct | `0606d43702e7` | 16.73 | 17.675 | 5.6 | 8.2 | 14.2 | 28.4 | 48.6 |
| E3 | tick_busy_pct | pct | `3cc7a9b4cb15` | 54.43 | 57.2 | 5.1 | 6.4 | 10.4 | 20.8 | 45.2 |
| E4 | native_peak_footprint_bytes | B | `835acd535a5f` | 20578712 | 22643084 | 10 | 8.4 | 25.4 | 50.8 | 40.9 |
| E4 | native_peak_footprint_bytes | B | `8238f5449347` | 7381388 | 7242112 | -1.9 | 0.9 | 2.9 | 5.8 | 37.3 |
| E4 | native_peak_footprint_bytes | B | `d1234e0ddb75` | 21971352 | 22126976 | 0.7 | 0.4 | 1.6 | 5 | 30.2 |
| E4 | native_peak_footprint_bytes | B | `1065985081fc` | 19677712 | 19923472 | 1.2 | 2 | 2.5 | 5 | 31.8 |
| E4 | native_peak_footprint_bytes | B | `155972cac664` | 40542784 | 40288844 | -0.6 | 0.6 | 1.8 | 5 | 26.6 |
| E4 | native_peak_footprint_bytes | B | `0606d43702e7` | 19997224 | 21438992 | 7.2 | 3.9 | 8.9 | 17.8 | 39.9 |
| E4 | native_peak_footprint_bytes | B | `3cc7a9b4cb15` | 29884968 | 29327900 | -1.9 | 2.6 | 5.9 | 11.8 | 36.2 |
| E4 | native_peak_footprint_bytes | B | `71d1d8235bd1` | 18932108 | 18743692 | -1 | 1.5 | 2 | 5 | 36.9 |
| E4 | wasm_memory_bytes_boot | B | `835acd535a5f` | 5046272 | 5046272 | 0 | – | 0 | 5 | 37.1 |
| E4 | wasm_memory_bytes_boot | B | `bf5b031018aa` | 5111808 | 5111808 | 0 | – | 0 | 5 | 54.6 |
| E4 | wasm_memory_bytes_boot | B | `976141a9525b` | 7208960 | 7208960 | 0 | – | 0 | 5 | 56.3 |
| E4 | wasm_memory_bytes_boot | B | `d1234e0ddb75` | 7012352 | 7012352 | 0 | – | 0 | 5 | 49.7 |
| E4 | wasm_memory_bytes_boot | B | `1065985081fc` | 274726912 | 274726912 | 0 | – | 0 | 5 | 45.7 |
| E4 | wasm_memory_bytes_boot | B | `155972cac664` | 282066944 | 282066944 | 0 | – | 0 | 5 | 47.9 |
| E4 | wasm_memory_bytes_boot | B | `0606d43702e7` | 277479424 | 277479424 | 0 | – | 0 | 5 | 48.6 |
| E4 | wasm_memory_bytes_boot | B | `3cc7a9b4cb15` | 280428544 | 280428544 | 0 | – | 0 | 5 | 45.2 |
| E4 | wasm_memory_bytes_end | B | `835acd535a5f` | 17039360 | 16613376 | -2.5 | 2.6 | 5 | 10 | 37.1 |
| E4 | wasm_memory_bytes_end | B | `bf5b031018aa` | 8257536 | 8257536 | 0 | – | 0 | 5 | 54.6 |
| E4 | wasm_memory_bytes_end | B | `976141a9525b` | 34013184 | 34177024 | 0.5 | 1.9 | 1 | 5 | 56.3 |
| E4 | wasm_memory_bytes_end | B | `d1234e0ddb75` | 13893632 | 13860864 | -0.2 | 0.2 | 0.5 | 5 | 49.7 |
| E4 | wasm_memory_bytes_end | B | `1065985081fc` | 277348352 | 277348352 | 0 | – | 0 | 5 | 45.7 |
| E4 | wasm_memory_bytes_end | B | `155972cac664` | 282066944 | 282066944 | 0 | – | 0 | 5 | 47.9 |
| E4 | wasm_memory_bytes_end | B | `0606d43702e7` | 278462464 | 278298624 | -0.1 | 0.1 | 0.1 | 5 | 48.6 |
| E4 | wasm_memory_bytes_end | B | `3cc7a9b4cb15` | 281477120 | 281477120 | 0 | – | 0 | 5 | 45.2 |
| E5 | jvm_cpu_ms_per_1000_paints | ms | `835acd535a5f` | 2545 | 2945 | 15.7 | 15.1 | 32.4 | 64.8 | 40.9 |
| E5 | jvm_cpu_ms_per_1000_paints | ms | `d1234e0ddb75` | 12676.5 | 12819 | 1.1 | 24.5 | 4.2 | 49 | 30.2 |
| E5 | jvm_cpu_ms_per_1000_paints | ms | `1065985081fc` | 1917 | 1848.5 | -3.6 | 9.5 | 13 | 26 | 31.8 |
| E5 | jvm_cpu_ms_per_1000_paints | ms | `155972cac664` | 266.5 | 291.5 | 9.4 | 10.3 | 12.6 | 25.2 | 26.6 |
| E5 | jvm_cpu_ms_per_1000_paints | ms | `0606d43702e7` | 400 | 463.5 | 15.9 | 8.7 | 27.9 | 55.8 | 39.9 |
| E5 | jvm_cpu_ms_per_1000_paints | ms | `3cc7a9b4cb15` | 425.5 | 445 | 4.6 | 9.7 | 7.5 | 19.4 | 36.2 |
| E5 | jvm_cpu_ms_per_1000_paints | ms | `71d1d8235bd1` | 1637.5 | 1627.5 | -0.6 | 4.3 | 0.6 | 8.6 | 36.9 |
| E5 | jvm_share_of_engine_work | pct | `835acd535a5f` | 36.455 | 40.395 | 10.8 | 8.2 | 18.7 | 37.4 | 40.9 |
| E5 | jvm_share_of_engine_work | pct | `8238f5449347` | 54.935 | 58.125 | 5.8 | 7.1 | 9.2 | 18.4 | 37.3 |
| E5 | jvm_share_of_engine_work | pct | `d1234e0ddb75` | 73.905 | 74.81 | 1.2 | 2 | 4.3 | 8.6 | 30.2 |
| E5 | jvm_share_of_engine_work | pct | `1065985081fc` | 16.55 | 16.83 | 1.7 | 5.3 | 9.9 | 19.8 | 31.8 |
| E5 | jvm_share_of_engine_work | pct | `155972cac664` | 4.86 | 5.2 | 7 | 1.2 | 7.8 | 15.6 | 26.6 |
| E5 | jvm_share_of_engine_work | pct | `0606d43702e7` | 11.5 | 12.095 | 5.2 | 5.8 | 15.2 | 30.4 | 39.9 |
| E5 | jvm_share_of_engine_work | pct | `3cc7a9b4cb15` | 4.94 | 4.99 | 1 | 6.7 | 1.3 | 13.4 | 36.2 |
| E5 | jvm_share_of_engine_work | pct | `71d1d8235bd1` | 55.275 | 55.295 | 0 | 0.8 | 1.1 | 5 | 36.9 |
| E5 | gc_count_per_1000_paints | count | `835acd535a5f` | 37.15 | 37.2 | 0.1 | 2.6 | 1.1 | 5.2 | 40.9 |
| E5 | gc_count_per_1000_paints | count | `d1234e0ddb75` | 50.15 | 50.4 | 0.5 | 0.6 | 0.6 | 5 | 30.2 |
| E5 | gc_count_per_1000_paints | count | `71d1d8235bd1` | 21.25 | 20.85 | -1.9 | 30.4 | 3.2 | 60.8 | 36.9 |
| P1 | boot_engine_ms_to_first_paint | ms | `1065985081fc` | 658.7 | 640.35 | -2.8 | 12.1 | 2.9 | 24.2 | 45.7 |
| P1 | boot_engine_ms_to_first_paint | ms | `155972cac664` | 615.75 | 640.95 | 4.1 | 16.3 | 8.9 | 32.6 | 47.9 |
| P1 | boot_ticks_to_first_paint | ticks | `1065985081fc` | 14.5 | 17.5 | 20.7 | 20 | 31.3 | 62.6 | 45.7 |
| P1 | boot_ticks_to_first_paint | ticks | `155972cac664` | 13.5 | 13 | -3.7 | 7.7 | 14.3 | 28.6 | 47.9 |
| P2 | boot_engine_ms_to_first_paint | ms | `0606d43702e7` | 453.3 | 425.75 | -6.1 | 11.9 | 10.3 | 23.8 | 48.6 |
| P2 | boot_engine_ms_to_first_paint | ms | `3cc7a9b4cb15` | 1015.9 | 1015.5 | 0 | 6.6 | 0.4 | 13.2 | 45.2 |
| P2 | boot_ticks_to_first_paint | ticks | `0606d43702e7` | 8 | 7.5 | -6.2 | 6.7 | 12.5 | 25 | 48.6 |
| P2 | boot_ticks_to_first_paint | ticks | `3cc7a9b4cb15` | 46.5 | 46.5 | 0 | 3.2 | 0 | 6.4 | 45.2 |
| P3 | boot_engine_ms_to_first_paint | ms | `835acd535a5f` | 173.25 | 162 | -6.5 | 5 | 10.2 | 20.4 | 37.1 |
| P3 | boot_engine_ms_to_first_paint | ms | `bf5b031018aa` | 184.5 | 181.25 | -1.8 | 9.5 | 2.6 | 19 | 54.6 |
| P3 | boot_engine_ms_to_first_paint | ms | `976141a9525b` | 315.5 | 312.15 | -1.1 | 19.6 | 6.7 | 39.2 | 56.3 |
| P3 | boot_engine_ms_to_first_paint | ms | `d1234e0ddb75` | 258.7 | 269.65 | 4.2 | 7.4 | 7.7 | 15.4 | 49.7 |
| P3 | boot_ticks_to_first_paint | ticks | `835acd535a5f` | 2 | 2 | 0 | – | 0 | 5 | 37.1 |
| P3 | boot_ticks_to_first_paint | ticks | `bf5b031018aa` | 2 | 2 | 0 | – | 0 | 5 | 54.6 |
| P3 | boot_ticks_to_first_paint | ticks | `976141a9525b` | 2 | 2 | 0 | – | 0 | 5 | 56.3 |
| P3 | boot_ticks_to_first_paint | ticks | `d1234e0ddb75` | 2 | 2 | 0 | – | 0 | 5 | 49.7 |
| P3 | classload_share_of_engine_work | pct | `835acd535a5f` | 0.635 | 0.48 | -24.4 | 29.2 | 27.7 | 58.4 | 40.9 |
| P3 | classload_share_of_engine_work | pct | `8238f5449347` | 0.255 | 0.495 | 94.1 | 39.4 | 200 | 400 | 37.3 |
| P3 | classload_share_of_engine_work | pct | `3cc7a9b4cb15` | 1.605 | 1.07 | -33.3 | 100 | 33.3 | 200 | 36.2 |
| P3 | classload_share_of_engine_work | pct | `71d1d8235bd1` | 0.87 | 0.81 | -6.9 | 20.7 | 10.5 | 41.4 | 36.9 |
| P4 | identify_ms | ms | `835acd535a5f` | 11.3 | 11.25 | -0.4 | 1.3 | 1.8 | 5 | 37.1 |
| P4 | identify_ms | ms | `bf5b031018aa` | 12.4 | 11.55 | -6.9 | 2.2 | 10.3 | 20.6 | 54.6 |
| P4 | identify_ms | ms | `976141a9525b` | 11.05 | 10.2 | -7.7 | 3.9 | 8.4 | 16.8 | 56.3 |
| P4 | identify_ms | ms | `d1234e0ddb75` | 10.6 | 12.4 | 17 | 23.4 | 50 | 100 | 49.7 |
| P4 | identify_ms | ms | `1065985081fc` | 10.85 | 11.1 | 2.3 | 6.3 | 2.6 | 12.6 | 45.7 |
| P4 | identify_ms | ms | `155972cac664` | 32.55 | 33.85 | 4 | 8.7 | 11.9 | 23.8 | 47.9 |
| P4 | identify_ms | ms | `0606d43702e7` | 45.2 | 42.85 | -5.2 | 10.2 | 9.8 | 20.4 | 48.6 |
| P4 | identify_ms | ms | `3cc7a9b4cb15` | 58.3 | 57.65 | -1.1 | 4.1 | 8.7 | 17.4 | 45.2 |
| P4 | constructor_ms | ms | `835acd535a5f` | 11.45 | 12.25 | 7 | 11 | 12.4 | 24.8 | 37.1 |
| P4 | constructor_ms | ms | `bf5b031018aa` | 11.5 | 11.9 | 3.5 | 7 | 5.6 | 14 | 54.6 |
| P4 | constructor_ms | ms | `976141a9525b` | 29.6 | 41.05 | 38.7 | 33 | 74.4 | 148.8 | 56.3 |
| P4 | constructor_ms | ms | `d1234e0ddb75` | 24.45 | 29.95 | 22.5 | 21.5 | 53.6 | 107.2 | 49.7 |
| P4 | constructor_ms | ms | `1065985081fc` | 164.5 | 164.75 | 0.2 | 18.8 | 8.3 | 37.6 | 45.7 |
| P4 | constructor_ms | ms | `155972cac664` | 187.95 | 223.6 | 19 | 19.9 | 36 | 72 | 47.9 |
| P4 | constructor_ms | ms | `0606d43702e7` | 231.2 | 212.45 | -8.1 | 25.7 | 16.9 | 51.4 | 48.6 |
| P4 | constructor_ms | ms | `3cc7a9b4cb15` | 167.1 | 166.85 | -0.1 | 4.2 | 2 | 8.4 | 45.2 |
| P4 | archive_share_of_engine_work | pct | `-` | 못 쟀다(no sample spends 0.5 % of engine work here (largest 0 %)) | – | – | – | – | – | – |
| A1 | draw_path_cpu_ms_per_1000_paints | ms | `835acd535a5f` | 4115 | 4077.5 | -0.9 | 2.3 | 2.5 | 5 | 40.9 |
| A1 | draw_path_cpu_ms_per_1000_paints | ms | `d1234e0ddb75` | 1402 | 1340 | -4.4 | 3.7 | 8 | 16 | 30.2 |
| A1 | draw_path_cpu_ms_per_1000_paints | ms | `1065985081fc` | 6840 | 6085.5 | -11 | 8 | 11.7 | 23.4 | 31.8 |
| A1 | draw_path_cpu_ms_per_1000_paints | ms | `155972cac664` | 2298.5 | 2378 | 3.5 | 5.3 | 4.3 | 10.6 | 26.6 |
| A1 | draw_path_cpu_ms_per_1000_paints | ms | `0606d43702e7` | 1556 | 1714.5 | 10.2 | 8.5 | 13.7 | 27.4 | 39.9 |
| A1 | draw_path_cpu_ms_per_1000_paints | ms | `3cc7a9b4cb15` | 375 | 377.5 | 0.7 | 16.6 | 3 | 33.2 | 36.2 |
| A1 | draw_path_cpu_ms_per_1000_paints | ms | `71d1d8235bd1` | 1242.5 | 1215.5 | -2.2 | 7.4 | 4.2 | 14.8 | 36.9 |
| A1 | draw_path_share_of_engine_work | pct | `835acd535a5f` | 59.485 | 55.935 | -6 | 4.7 | 9.7 | 19.4 | 40.9 |
| A1 | draw_path_share_of_engine_work | pct | `d1234e0ddb75` | 8.65 | 8.305 | -4 | 26.4 | 8.9 | 52.8 | 30.2 |
| A1 | draw_path_share_of_engine_work | pct | `1065985081fc` | 58.805 | 55.505 | -5.6 | 3 | 8.4 | 16.8 | 31.8 |
| A1 | draw_path_share_of_engine_work | pct | `155972cac664` | 42.145 | 42.475 | 0.8 | 5.3 | 4.9 | 10.6 | 26.6 |
| A1 | draw_path_share_of_engine_work | pct | `0606d43702e7` | 44.57 | 44.76 | 0.4 | 2.9 | 2.4 | 5.8 | 39.9 |
| A1 | draw_path_share_of_engine_work | pct | `3cc7a9b4cb15` | 4.35 | 4.225 | -2.9 | 13.8 | 3.4 | 27.6 | 36.2 |
| A1 | draw_path_share_of_engine_work | pct | `71d1d8235bd1` | 41.885 | 41.28 | -1.4 | 2.3 | 2.7 | 5.4 | 36.9 |
| A2 | audio_cpu_ms_per_1000_paints | ms | `-` | 못 쟀다(no sample spends 0.5 % of engine work here (largest 0.39 %)) | – | – | – | – | – | – |
| A2 | audio_share_of_engine_work | pct | `-` | 못 쟀다(no sample spends 0.5 % of engine work here (largest 0.39 %)) | – | – | – | – | – | – |
| A2 | plays_per_60s | count | `835acd535a5f` | 56.5 | 55.5 | -1.8 | 8.1 | 5.6 | 16.2 | 37.1 |
| A2 | plays_per_60s | count | `bf5b031018aa` | 1 | 1 | 0 | – | 0 | 5 | 54.6 |
| A2 | plays_per_60s | count | `976141a9525b` | 5 | 5 | 0 | – | 0 | 5 | 56.3 |
| A2 | plays_per_60s | count | `d1234e0ddb75` | 31 | 31 | 0 | – | 0 | 5 | 49.7 |
| A2 | plays_per_60s | count | `1065985081fc` | 7 | 7 | 0 | – | 0 | 5 | 45.7 |
| A2 | plays_per_60s | count | `155972cac664` | 2 | 2 | 0 | – | 0 | 5 | 47.9 |
| A2 | plays_per_60s | count | `0606d43702e7` | 19 | 24.5 | 28.9 | 22.4 | 57.9 | 115.8 | 48.6 |
| A2 | plays_per_60s | count | `3cc7a9b4cb15` | 1 | 1 | 0 | – | 0 | 5 | 45.2 |
| A3 | export_saves_ms | ms | `835acd535a5f` | 0.018 | 0.02 | 11.1 | 14.3 | 33.3 | 66.6 | 37.1 |
| A3 | export_saves_ms | ms | `bf5b031018aa` | 0.015 | 0.02 | 33.3 | 33.3 | 100 | 200 | 54.6 |
| A3 | export_saves_ms | ms | `976141a9525b` | 0.015 | 0.015 | 0 | 33.3 | 50 | 100 | 56.3 |
| A3 | export_saves_ms | ms | `d1234e0ddb75` | 0.01 | 0.013 | 30 | 20 | 50 | 100 | 49.7 |
| A3 | export_saves_ms | ms | `1065985081fc` | 0.015 | 0.018 | 20 | 14.3 | 33.3 | 66.6 | 45.7 |
| A3 | export_saves_ms | ms | `155972cac664` | 0.008 | 0.013 | 62.5 | 33.3 | 200 | 400 | 47.9 |
| A3 | export_saves_ms | ms | `0606d43702e7` | 0.013 | 0.013 | 0 | 20 | 50 | 100 | 48.6 |
| A3 | export_saves_ms | ms | `3cc7a9b4cb15` | 0.02 | 0.02 | 0 | 25 | 33.3 | 66.6 | 45.2 |
| A3 | export_saves_bytes | B | `835acd535a5f` | 178 | 178 | 0 | – | 0 | 5 | 37.1 |
| A3 | export_saves_bytes | B | `bf5b031018aa` | 93 | 93 | 0 | – | 0 | 5 | 54.6 |
| A3 | export_saves_bytes | B | `976141a9525b` | 102 | 102 | 0 | – | 0 | 5 | 56.3 |
| A3 | export_saves_bytes | B | `d1234e0ddb75` | 307 | 307 | 0 | – | 0 | 5 | 49.7 |
| A3 | export_saves_bytes | B | `1065985081fc` | 421 | 421 | 0 | – | 0 | 5 | 45.7 |
| A3 | export_saves_bytes | B | `155972cac664` | 60 | 60 | 0 | – | 0 | 5 | 47.9 |
| A3 | export_saves_bytes | B | `0606d43702e7` | 124 | 124 | 0 | – | 0 | 5 | 48.6 |
| A3 | export_saves_bytes | B | `3cc7a9b4cb15` | 20236 | 20236 | 0 | – | 0 | 5 | 45.2 |
| A3 | save_share_of_engine_work | pct | `-` | 못 쟀다(no sample spends 0.5 % of engine work here (largest 0.05 %)) | – | – | – | – | – | – |
| A4 | key_to_paint_ticks | ticks | `keydraw_ktf` | 1 | 1 | 0 | – | 0 | 5 | 35.6 |
| A4 | key_to_paint_ticks | ticks | `keydraw_lgt` | 1 | 1 | 0 | – | 0 | 5 | 48.5 |
| A4 | key_to_paint_ms | ms | `keydraw_ktf` | 18.75 | 17.1 | -8.8 | 7.6 | 17.3 | 34.6 | 35.6 |
| A4 | key_to_paint_ms | ms | `keydraw_lgt` | 18.65 | 18.15 | -2.7 | 3.6 | 5.9 | 11.8 | 48.5 |
| A4 | event_share_of_engine_work | pct | `8238f5449347` | 9.86 | 9.115 | -7.6 | 39.1 | 19.7 | 78.2 | 37.3 |
| A4 | event_share_of_engine_work | pct | `1065985081fc` | 1.37 | 1.495 | 9.1 | 22.6 | 59.4 | 118.8 | 31.8 |
| A4 | event_share_of_engine_work | pct | `155972cac664` | 1.16 | 1.3 | 12.1 | 32.3 | 33.3 | 66.6 | 26.6 |
| A4 | event_share_of_engine_work | pct | `0606d43702e7` | 2.515 | 3.955 | 57.3 | 26.2 | 135.4 | 270.8 | 39.9 |
| A4 | event_share_of_engine_work | pct | `3cc7a9b4cb15` | 1.42 | 1.8 | 26.8 | 11.7 | 42.6 | 85.2 | 36.2 |
| A5 | mascot_cpu_ms_per_1000_paints | ms | `71d1d8235bd1` | 0 | 0 | – | – | – | 5 | 36.9 |
| A5 | mascot_share_of_engine_work | pct | `71d1d8235bd1` | 0 | 0 | – | – | – | 5 | 36.9 |
| B1 | present_ms_per_1000_paints | ms | `835acd535a5f` | 29.1 | 29.35 | 0.9 | 4.8 | 1.4 | 9.6 | 37.1 |
| B1 | present_ms_per_1000_paints | ms | `bf5b031018aa` | 33.15 | 35 | 5.6 | 15.1 | 27.9 | 55.8 | 54.6 |
| B1 | present_ms_per_1000_paints | ms | `976141a9525b` | 29.15 | 31.15 | 6.9 | 1.8 | 7.5 | 15 | 56.3 |
| B1 | present_ms_per_1000_paints | ms | `d1234e0ddb75` | 32.55 | 33.35 | 2.5 | 9.4 | 18.5 | 37 | 49.7 |
| B1 | present_ms_per_1000_paints | ms | `1065985081fc` | 28.2 | 27.2 | -3.5 | 8.5 | 17.3 | 34.6 | 45.7 |
| B1 | present_ms_per_1000_paints | ms | `155972cac664` | 35.5 | 32.35 | -8.9 | 5.1 | 15.5 | 31 | 47.9 |
| B1 | present_ms_per_1000_paints | ms | `0606d43702e7` | 36.2 | 36.75 | 1.5 | 5 | 6.3 | 12.6 | 48.6 |
| B1 | present_ms_per_1000_paints | ms | `3cc7a9b4cb15` | 31.65 | 31.15 | -1.6 | 13.1 | 8.4 | 26.2 | 45.2 |
| B1 | present_bytes_per_paint | B | `835acd535a5f` | 307200 | 307200 | 0 | – | 0 | 5 | 37.1 |
| B1 | present_bytes_per_paint | B | `bf5b031018aa` | 307200 | 307200 | 0 | – | 0 | 5 | 54.6 |
| B1 | present_bytes_per_paint | B | `976141a9525b` | 307200 | 307200 | 0 | – | 0 | 5 | 56.3 |
| B1 | present_bytes_per_paint | B | `d1234e0ddb75` | 307200 | 307200 | 0 | – | 0 | 5 | 49.7 |
| B1 | present_bytes_per_paint | B | `1065985081fc` | 154880 | 154880 | 0 | – | 0 | 5 | 45.7 |
| B1 | present_bytes_per_paint | B | `155972cac664` | 307200 | 307200 | 0 | – | 0 | 5 | 47.9 |
| B1 | present_bytes_per_paint | B | `0606d43702e7` | 307200 | 307200 | 0 | – | 0 | 5 | 48.6 |
| B1 | present_bytes_per_paint | B | `3cc7a9b4cb15` | 307200 | 307200 | 0 | – | 0 | 5 | 45.2 |
| B1 | browser_paints_per_60s | paints | `835acd535a5f` | 1791.5 | 1792 | 0 | 0.1 | 0.1 | 5 | 37.1 |
| B1 | browser_paints_per_60s | paints | `bf5b031018aa` | 962.5 | 963.5 | 0.1 | 0.4 | 0.3 | 5 | 54.6 |
| B1 | browser_paints_per_60s | paints | `976141a9525b` | 2144 | 2145 | 0 | 0.1 | 0.1 | 5 | 56.3 |
| B1 | browser_paints_per_60s | paints | `d1234e0ddb75` | 1186 | 1188 | 0.2 | 0.1 | 0.3 | 5 | 49.7 |
| B1 | browser_paints_per_60s | paints | `1065985081fc` | 182.5 | 182 | -0.3 | 0.3 | 0.5 | 5 | 45.7 |
| B1 | browser_paints_per_60s | paints | `155972cac664` | 699.5 | 701.5 | 0.3 | 3.1 | 1.6 | 6.2 | 47.9 |
| B1 | browser_paints_per_60s | paints | `0606d43702e7` | 797 | 830 | 4.1 | 3.3 | 8.1 | 16.2 | 48.6 |
| B1 | browser_paints_per_60s | paints | `3cc7a9b4cb15` | 674 | 726.5 | 7.8 | 6.3 | 15.1 | 30.2 | 45.2 |
| B2 | audio_post_bytes_per_60s | B | `835acd535a5f` | 4907517.5 | 4880411.5 | -0.6 | 0.4 | 0.7 | 5 | 37.1 |
| B2 | audio_post_bytes_per_60s | B | `bf5b031018aa` | 23110 | 23110 | 0 | – | 0 | 5 | 54.6 |
| B2 | audio_post_bytes_per_60s | B | `976141a9525b` | 88649 | 88649 | 0 | – | 0 | 5 | 56.3 |
| B2 | audio_post_bytes_per_60s | B | `d1234e0ddb75` | 104533 | 104539 | 0 | – | 0 | 5 | 49.7 |
| B2 | audio_post_bytes_per_60s | B | `1065985081fc` | 45782 | 45782 | 0 | – | 0 | 5 | 45.7 |
| B2 | audio_post_bytes_per_60s | B | `155972cac664` | 152012 | 152012 | 0 | – | 0 | 5 | 47.9 |
| B2 | audio_post_bytes_per_60s | B | `0606d43702e7` | 433681 | 369224.5 | -14.9 | 17.5 | 29.7 | 59.4 | 48.6 |
| B2 | audio_post_bytes_per_60s | B | `3cc7a9b4cb15` | 15188 | 15188 | 0 | – | 0 | 5 | 45.2 |
| B2 | worklet_hold_max_ms | ms | `835acd535a5f` | 못 쟀다(the run gave no value (see the report)) | 못 쟀다(the run gave no value (see the report)) | – | – | – | – | 37.1 |
| B2 | worklet_hold_max_ms | ms | `bf5b031018aa` | 0 | 0 | – | – | – | 5 | 54.6 |
| B2 | worklet_hold_max_ms | ms | `976141a9525b` | 0 | 0 | – | – | – | 5 | 56.3 |
| B2 | worklet_hold_max_ms | ms | `d1234e0ddb75` | 0 | 0 | – | – | – | 5 | 49.7 |
| B2 | worklet_hold_max_ms | ms | `1065985081fc` | 0 | 0 | – | – | – | 5 | 45.7 |
| B2 | worklet_hold_max_ms | ms | `155972cac664` | 0 | 0 | – | – | – | 5 | 47.9 |
| B2 | worklet_hold_max_ms | ms | `0606d43702e7` | 0 | 0 | – | – | – | 5 | 48.6 |
| B2 | worklet_hold_max_ms | ms | `3cc7a9b4cb15` | 0 | 0 | – | – | – | 5 | 45.2 |
| B3 | wasm_raw | B | `-` | 18397097 | 18397097 | 0 | – | 0 | 5 | 38 |
| B3 | wasm_brotli | B | `-` | 3080992 | 3080992 | 0 | – | 0 | 5 | 38 |
| B3 | glue_raw | B | `-` | 41667 | 41667 | 0 | – | 0 | 5 | 38 |
| B3 | compile_chromium_ms | ms | `-` | 19 | 19.5 | 2.6 | 12.8 | 10 | 25.6 | 38 |
| B3 | init_chromium_ms | ms | `-` | 51 | 48 | -5.9 | 18.8 | 27.8 | 55.6 | 38 |
| G1 | first_paint_engine_ms | ms | `835acd535a5f` | 173.25 | 162 | -6.5 | 5 | 10.2 | 20.4 | 37.1 |
| G1 | first_paint_engine_ms | ms | `bf5b031018aa` | 184.5 | 181.25 | -1.8 | 9.5 | 2.6 | 19 | 54.6 |
| G1 | first_paint_engine_ms | ms | `976141a9525b` | 315.5 | 312.15 | -1.1 | 19.6 | 6.7 | 39.2 | 56.3 |
| G1 | first_paint_engine_ms | ms | `d1234e0ddb75` | 258.7 | 269.65 | 4.2 | 7.4 | 7.7 | 15.4 | 49.7 |
| G1 | first_paint_engine_ms | ms | `1065985081fc` | 658.7 | 640.35 | -2.8 | 12.1 | 2.9 | 24.2 | 45.7 |
| G1 | first_paint_engine_ms | ms | `155972cac664` | 615.75 | 640.95 | 4.1 | 16.3 | 8.9 | 32.6 | 47.9 |
| G1 | first_paint_engine_ms | ms | `0606d43702e7` | 453.3 | 425.75 | -6.1 | 11.9 | 10.3 | 23.8 | 48.6 |
| G1 | first_paint_engine_ms | ms | `3cc7a9b4cb15` | 1015.9 | 1015.5 | 0 | 6.6 | 0.4 | 13.2 | 45.2 |
| G1 | first_paint_wall_ms | ms | `835acd535a5f` | 169.25 | 158.25 | -6.5 | 5.7 | 10.6 | 21.2 | 37.1 |
| G1 | first_paint_wall_ms | ms | `bf5b031018aa` | 180.55 | 175.5 | -2.8 | 11.5 | 5.9 | 23 | 54.6 |
| G1 | first_paint_wall_ms | ms | `976141a9525b` | 312.2 | 305.65 | -2.1 | 19.9 | 8.1 | 39.8 | 56.3 |
| G1 | first_paint_wall_ms | ms | `d1234e0ddb75` | 255.6 | 266.5 | 4.3 | 7.8 | 8.3 | 16.6 | 49.7 |
| G1 | first_paint_wall_ms | ms | `1065985081fc` | 693.5 | 684 | -1.4 | 12.5 | 2.7 | 25 | 45.7 |
| G1 | first_paint_wall_ms | ms | `155972cac664` | 650.05 | 674.9 | 3.8 | 14.6 | 8.3 | 29.2 | 47.9 |
| G1 | first_paint_wall_ms | ms | `0606d43702e7` | 519.1 | 478.15 | -7.9 | 12.4 | 13.8 | 27.6 | 48.6 |
| G1 | first_paint_wall_ms | ms | `3cc7a9b4cb15` | 1094.15 | 1087.25 | -0.6 | 6.3 | 1.5 | 12.6 | 45.2 |
| G2 | key_to_paint_ticks | ticks | `keydraw_ktf` | 1 | 1 | 0 | – | 0 | 5 | 35.6 |
| G2 | key_to_paint_ticks | ticks | `keydraw_lgt` | 1 | 1 | 0 | – | 0 | 5 | 48.5 |
| G2 | key_to_paint_ms | ms | `keydraw_ktf` | 18.75 | 17.1 | -8.8 | 7.6 | 17.3 | 34.6 | 35.6 |
| G2 | key_to_paint_ms | ms | `keydraw_lgt` | 18.65 | 18.15 | -2.7 | 3.6 | 5.9 | 11.8 | 48.5 |
| G3 | export_saves_ms | ms | `835acd535a5f` | 0.018 | 0.02 | 11.1 | 14.3 | 33.3 | 66.6 | 37.1 |
| G3 | export_saves_ms | ms | `bf5b031018aa` | 0.015 | 0.02 | 33.3 | 33.3 | 100 | 200 | 54.6 |
| G3 | export_saves_ms | ms | `976141a9525b` | 0.015 | 0.015 | 0 | 33.3 | 50 | 100 | 56.3 |
| G3 | export_saves_ms | ms | `d1234e0ddb75` | 0.01 | 0.013 | 30 | 20 | 50 | 100 | 49.7 |
| G3 | export_saves_ms | ms | `1065985081fc` | 0.015 | 0.018 | 20 | 14.3 | 33.3 | 66.6 | 45.7 |
| G3 | export_saves_ms | ms | `155972cac664` | 0.008 | 0.013 | 62.5 | 33.3 | 200 | 400 | 47.9 |
| G3 | export_saves_ms | ms | `0606d43702e7` | 0.013 | 0.013 | 0 | 20 | 50 | 100 | 48.6 |
| G3 | export_saves_ms | ms | `3cc7a9b4cb15` | 0.02 | 0.02 | 0 | 25 | 33.3 | 66.6 | 45.2 |
| G3 | export_saves_bytes | B | `835acd535a5f` | 178 | 178 | 0 | – | 0 | 5 | 37.1 |
| G3 | export_saves_bytes | B | `bf5b031018aa` | 93 | 93 | 0 | – | 0 | 5 | 54.6 |
| G3 | export_saves_bytes | B | `976141a9525b` | 102 | 102 | 0 | – | 0 | 5 | 56.3 |
| G3 | export_saves_bytes | B | `d1234e0ddb75` | 307 | 307 | 0 | – | 0 | 5 | 49.7 |
| G3 | export_saves_bytes | B | `1065985081fc` | 421 | 421 | 0 | – | 0 | 5 | 45.7 |
| G3 | export_saves_bytes | B | `155972cac664` | 60 | 60 | 0 | – | 0 | 5 | 47.9 |
| G3 | export_saves_bytes | B | `0606d43702e7` | 124 | 124 | 0 | – | 0 | 5 | 48.6 |
| G3 | export_saves_bytes | B | `3cc7a9b4cb15` | 20236 | 20236 | 0 | – | 0 | 5 | 45.2 |
| G4 | play_tick_ms_median | ms | `835acd535a5f` | 13.4 | 14.35 | 7.1 | 0.7 | 7.5 | 15 | 37.1 |
| G4 | play_tick_ms_median | ms | `bf5b031018aa` | 38.25 | 37.75 | -1.3 | 5.4 | 7.2 | 14.4 | 54.6 |
| G4 | play_tick_ms_median | ms | `976141a9525b` | 16.25 | 15.35 | -5.5 | 10.8 | 12.8 | 25.6 | 56.3 |
| G4 | play_tick_ms_median | ms | `d1234e0ddb75` | 14.35 | 14.85 | 3.5 | 3.1 | 7.2 | 14.4 | 49.7 |
| G4 | play_tick_ms_median | ms | `1065985081fc` | 2.55 | 2.65 | 3.9 | 9.4 | 11.5 | 23 | 45.7 |
| G4 | play_tick_ms_median | ms | `155972cac664` | 23.55 | 19.8 | -15.9 | 15.9 | 34.8 | 69.6 | 47.9 |
| G4 | play_tick_ms_median | ms | `0606d43702e7` | 14 | 13.65 | -2.5 | 4.8 | 7.1 | 14.2 | 48.6 |
| G4 | play_tick_ms_median | ms | `3cc7a9b4cb15` | 7 | 13.25 | 89.3 | 46.4 | 177.1 | 354.2 | 45.2 |
| G4 | worklet_hold_max_ms | ms | `835acd535a5f` | 못 쟀다(the run gave no value (see the report)) | 못 쟀다(the run gave no value (see the report)) | – | – | – | – | 37.1 |
| G4 | worklet_hold_max_ms | ms | `bf5b031018aa` | 0 | 0 | – | – | – | 5 | 54.6 |
| G4 | worklet_hold_max_ms | ms | `976141a9525b` | 0 | 0 | – | – | – | 5 | 56.3 |
| G4 | worklet_hold_max_ms | ms | `d1234e0ddb75` | 0 | 0 | – | – | – | 5 | 49.7 |
| G4 | worklet_hold_max_ms | ms | `1065985081fc` | 0 | 0 | – | – | – | 5 | 45.7 |
| G4 | worklet_hold_max_ms | ms | `155972cac664` | 0 | 0 | – | – | – | 5 | 47.9 |
| G4 | worklet_hold_max_ms | ms | `0606d43702e7` | 0 | 0 | – | – | – | 5 | 48.6 |
| G4 | worklet_hold_max_ms | ms | `3cc7a9b4cb15` | 0 | 0 | – | – | – | 5 | 45.2 |
| ALL | engine_busy_s_per_60s | s | `835acd535a5f` | 23.725 | 23.67 | -0.2 | 2 | 1.7 | 5 | 37.1 |
| ALL | engine_busy_s_per_60s | s | `bf5b031018aa` | 7.65 | 7.635 | -0.2 | 1 | 0.7 | 5 | 54.6 |
| ALL | engine_busy_s_per_60s | s | `976141a9525b` | 52.12 | 52.065 | -0.1 | 0.2 | 0.2 | 5 | 56.3 |
| ALL | engine_busy_s_per_60s | s | `d1234e0ddb75` | 51.12 | 51.855 | 1.4 | 1.5 | 3 | 6 | 49.7 |
| ALL | engine_busy_s_per_60s | s | `1065985081fc` | 4.49 | 4.355 | -3 | 23.4 | 12.6 | 46.8 | 45.7 |
| ALL | engine_busy_s_per_60s | s | `155972cac664` | 44.425 | 44.47 | 0.1 | 1.8 | 2.2 | 5 | 47.9 |
| ALL | engine_busy_s_per_60s | s | `0606d43702e7` | 10.035 | 10.605 | 5.7 | 8.2 | 14.2 | 28.4 | 48.6 |
| ALL | engine_busy_s_per_60s | s | `3cc7a9b4cb15` | 32.655 | 34.325 | 5.1 | 6.4 | 10.5 | 21 | 45.2 |
| ALL | engine_busy_ms_per_1000_paints | ms | `835acd535a5f` | 13244.1 | 13210.2 | -0.3 | 2 | 1.6 | 5 | 37.1 |
| ALL | engine_busy_ms_per_1000_paints | ms | `bf5b031018aa` | 7947.75 | 7928.9 | -0.2 | 1.1 | 0.5 | 5 | 54.6 |
| ALL | engine_busy_ms_per_1000_paints | ms | `976141a9525b` | 24312.45 | 24274.25 | -0.2 | 0.1 | 0.2 | 5 | 56.3 |
| ALL | engine_busy_ms_per_1000_paints | ms | `d1234e0ddb75` | 43106.45 | 43657.2 | 1.3 | 1.4 | 2.7 | 5.4 | 49.7 |
| ALL | engine_busy_ms_per_1000_paints | ms | `1065985081fc` | 24584.65 | 23917.9 | -2.7 | 23.2 | 12.4 | 46.4 | 45.7 |
| ALL | engine_busy_ms_per_1000_paints | ms | `155972cac664` | 63576.95 | 63456.4 | -0.2 | 3.5 | 1.1 | 7 | 47.9 |
| ALL | engine_busy_ms_per_1000_paints | ms | `0606d43702e7` | 12597.95 | 12760.3 | 1.3 | 4.9 | 5.7 | 11.4 | 48.6 |
| ALL | engine_busy_ms_per_1000_paints | ms | `3cc7a9b4cb15` | 48459.2 | 47247.35 | -2.5 | 1.7 | 4 | 8 | 45.2 |
| ALL | engine_work_cpu_ms_per_1000_paints | ms | `835acd535a5f` | 6941 | 7290 | 5 | 7 | 11.6 | 23.2 | 40.9 |
| ALL | engine_work_cpu_ms_per_1000_paints | ms | `d1234e0ddb75` | 17073.5 | 17170.5 | 0.6 | 23 | 0.9 | 46 | 30.2 |
| ALL | engine_work_cpu_ms_per_1000_paints | ms | `1065985081fc` | 11613.5 | 10963.5 | -5.6 | 7.2 | 7.8 | 15.6 | 31.8 |
| ALL | engine_work_cpu_ms_per_1000_paints | ms | `155972cac664` | 5481 | 5604.5 | 2.3 | 9.7 | 5.7 | 19.4 | 26.6 |
| ALL | engine_work_cpu_ms_per_1000_paints | ms | `0606d43702e7` | 3490.5 | 3825 | 9.6 | 5.7 | 11 | 22 | 39.9 |
| ALL | engine_work_cpu_ms_per_1000_paints | ms | `3cc7a9b4cb15` | 8621.5 | 8895 | 3.2 | 3.3 | 6.5 | 13 | 36.2 |
| ALL | engine_work_cpu_ms_per_1000_paints | ms | `71d1d8235bd1` | 2964 | 2943 | -0.7 | 5.1 | 1.6 | 10.2 | 36.9 |

</details>

읽을 만한 값 몇 개:

- **브라우저에서 엔진이 메인 스레드를 쥐는 시간(60초 가운데)**: SKT 두 판 51 ~ 52초(85 ~ 87%) · 예산을 채우는 KTF `155972cac664` 44초(74%) · LGT `3cc7a9b4cb15` 33 ~ 34초(54 ~ 57% — 채우는 판이 아니다 · §6) · J2ME `835acd535a5f` 24초 · 나머지는 4 ~ 11초.
- **`WebAssembly.Memory`**: KTF · LGT 판은 생성자 직후 262 ~ 269 MiB(274,726,912 ~ 282,066,944 B)이고 60초 뒤에도 거의 그대로다. J2ME · SKT 는 4.8 ~ 6.9 MiB 로 시작해 60초 뒤 7.9 ~ 32.5 MiB.
- **엔진 쪽 «파일 → 첫 페인트»**: J2ME 0.16 ~ 0.18초 · SKT 0.26 ~ 0.32초 · KTF 0.62 ~ 0.66초 · LGT 0.43 ~ 1.02초. 그 가운데 생성자가 KTF · LGT 에서 0.16 ~ 0.23초다.
- **작은 것들**: `putImageData` 는 장당 27 ~ 37 µs(틱 안 시간의 0.3% 아래) · `export_saves()` 는 이 표본들의 세이브 크기(60 B ~ 20 KB)에서 10 ~ 20 µs · 키 → 페인트는 두 픽스처 모두 1틱(더 줄일 틱이 없다 — ms 값은 rAF 주기다) · 소리 해석/시퀀스는 네이티브 표본 전부에서 엔진 일의 0.5% 미만(최대 0.39%).
- **네이티브에서 엔진 일의 구성**: 그리기 경로가 Java 로 그리는 J2ME `835acd535a5f` 에서 58% · KTF 두 판 42 ~ 59% · LGT `0606d43702e7` 45% 로 가장 크고, `3cc7a9b4cb15` 는 ARM 코어가 82%, SKT `d1234e0ddb75` 는 JVM 이 74% 다.

### 6. 재현 폭과 문턱

표의 `±%`(tsv `spread_pct`)는 같은 명령을 한 번 더 돌린 두 회의 반폭(평균 대비 %)이고, `짝 최대 |Δ|%`(tsv `pair_delta_pct`)는 한 회 안에서 같은 순간에 뜬 A 와 B 의 차 가운데 큰 쪽이다 — 이번에는 A 와 B 가 같은 엔진이라 그 차도 잡음이다. 문턱 = max(5%, 2 × ±%, 2 × 짝 |Δ|%)(tsv `threshold_pct` · `sheet --same-engine yes`). «나중 값» 표(A ≠ B)에서는 도구가 max(5%, 2 × ±%) 만 셈하므로, **판정은 이 표의 같은 행 문턱과 견줘서 한다**. 두 표를 잇는 명령은 없다 — (`item` · `metric` · `sample_sha12`) 로 손으로 잇는다(`run` 이 적는 rev 표지는 8자 `ff11f27f` 이고 이 표의 것은 `ff11f27f0` 이라 `rev` 열로는 안 이어진다).

(2026-12-02 고침 — 게이트② 검수(`~/orchestrator/reports/wie-fpperf-00-baseline-item-and-segment-sheet.review.md` · pin `61122740`)의 R1 · R2 · R6 ~ R9 를 반영했다. 아래에서 «검수» 라고 적은 값은 그 문서의 R2 표 · ⑷ 표의 것이고 이 회차가 다시 잰 값이 아니다 — 다시 재지 않았다.)

- **캠페인 문턱 5% 를 그대로 쓸 수 있는 행**: 바이트 값 전부(`wasm_*` · `glue_raw` · `wasm_memory_bytes_boot` · `present_bytes_per_paint` · `export_saves_bytes`) · `browser_paints_per_60s` 8표본 중 5 · `tick_busy_pct` = `engine_busy_s_per_60s` 8표본 중 4(+ `d1234e0ddb75` 6%) · SKT/J2ME 의 `boot_ticks_to_first_paint` · `key_to_paint_ticks` · `draw_path_cpu_ms_per_1000_paints` 의 `835acd535a5f`(네이티브 버킷 행이다 — 문턱 값은 5 지만 아래 «한 번 넘음» 글머리가 걸린다). `browser_paints_per_60s` · `tick_busy_pct` · `engine_busy_s_per_60s` 의 두 박자 표본은 이 목록에 없다(셋째 글머리).
- **문턱이 올라간 행**: 네이티브의 «1000 paints 당 CPU ms» 는 대부분 10 ~ 100% 다 — 이 호스트가 load1 20 ~ 60 으로 굶는 동안 러너가 받는 CPU 몫이 회마다 달라지고(`155972cac664` 는 60초에 1회차 CPU 41초 · 2회차 9.4초를 받았다 · 전체 8.3 ~ 42초), 굶는 정도에 따라 그린 장수와 프레임 하나의 구성이 달라진다(같은 표본 1,460장 ↔ 930장). 벽시계 ms(부팅 · 생성자 · 표출 · play 틱)는 10 ~ 150%(play 틱 한 행은 354%). 몫이 1 ~ 2% 인 버킷(이벤트 · 클래스 적재)과 20 µs 짜리 `export_saves_ms` 는 문턱이 60% 를 넘는다 — 이 자로는 «있다/없다» 까지만 본다.
- **네이티브 버킷 행(몫 `*_share_of_engine_work` · 버킷 ms `*_cpu_ms_per_1000_paints`)과 `constructor_ms` 는 문턱을 «한 번 넘은 것» 으로 판정하지 않는다.** 이 행들의 문턱은 짝 2개로 정한 값이라 세 번째 짝에서 샌다. 검수가 바이트가 같은 wasm 둘로 같은 엔진 짝을 1회 더 재서(표본 `3cc7a9b4cb15` · `155972cac664` · load1 52 ~ 77) 이 표의 같은 행 문턱에 대니 76행 가운데 6행이 넘었다 — 네이티브 21행 중 5 · 브라우저와 산출물 55행 중 1(검수 R2 표):

  | 행 | A | B | Δ% | 이 표의 행 문턱 |
  |---|---:|---:|---:|---:|
  | E1 `arm_share_of_engine_work` `3cc7a9b4cb15` | 73.85 | 78.93 | +6.9 | 5 |
  | E3 `executor_cpu_ms_per_1000_paints` `155972cac664` | 177 | 295 | +66.7 | 35.8 |
  | E5 `jvm_cpu_ms_per_1000_paints` `3cc7a9b4cb15` | 716 | 493 | −31.1 | 19.4 |
  | E5 `jvm_share_of_engine_work` `3cc7a9b4cb15` | 6.0 | 4.63 | −22.8 | 13.4 |
  | A4 `event_share_of_engine_work` `155972cac664` | 1.02 | 1.73 | +69.6 | 66.6 |
  | P4 `constructor_ms` `3cc7a9b4cb15`(browser) | 188.2 | 245.6 | +30.5 | 8.4 |

  첫 행은 종전 이 절이 «5% 를 그대로 쓸 수 있는 행» 으로 이름을 적었던 행이다(뺐다). 브라우저의 장당 값 · paints · 쥐는 초 · 바이트 행은 그 짝에서 0건이었다(`155972cac664` 장당 −0.5% · 문턱 7). 읽는 법:
  - 이 행들은 **회(rep)마다의 짝이 전부 같은 쪽으로 그 행 문턱을 넘을 때만** 변화로 적는다. 표의 Δ%(회 평균끼리의 차)가 문턱을 넘은 것만으로는 안 된다 — 회별 값은 `<out dir>/rows.jsonl` 의 (`axis` · `rep` · `sample` · `side`) 행에 있다(표의 `pair_delta_pct` 는 회별 |Δ| 의 최대라 방향을 안 싣는다).
  - 그렇게 안 갈리면 «이 자로는 못 가른다» 로 적는다. 그 세분류의 판정은 브라우저의 장당 행(`*_busy_ms_per_1000_paints`)과 그 회차 자신의 탐침으로 한다(§10).
  - 단서: 검수의 짝은 1회다. 2회 평균의 Δ 는 이보다 덜 샌다 — 그래도 위 규칙을 쓴다(샌 폭이 문턱의 1.05 ~ 3.6배다).
- **브라우저의 두 박자 표본 — 가르는 것은 paints 다(plays 가 아니다)**: `0606d43702e7` · `3cc7a9b4cb15` 는 같은 엔진끼리도 한 회에서 paints 가 8% · 15% 갈렸다(`3cc7a9b4cb15` 의 두 박자는 `docs/report/0617` 이 먼저 적었다) — 키 순환이 다른 화면에 닿은 것이다. `0606d43702e7` 은 play 수도 같이 갈리지만(19 ↔ 30), `3cc7a9b4cb15` 의 `plays_per_60s` 는 이 회차의 전 회와 검수의 4회 전부에서 1 이고 paints 가 갈린 짝에서도 1 · 1 이다(이 회차 2회차 671 ↔ 772 · 검수의 같은 엔진 짝 673 ↔ 780 = +15.9%). 종전 이 글머리의 «`plays_per_60s` 가 같은 짝끼리만 견준다» 는 그래서 `3cc7a9b4cb15` 의 박자를 못 가른다(검수 R1) — 그 규칙은 버린다. `sheet` 는 회를 가리지 않고 평균하고, 박자를 가르는 일은 스크립트에 없다(읽는 사람의 몫이다).
  - 이 두 표본의 브라우저 판정은 **장당 행으로만** 한다: `engine_busy_ms_per_1000_paints` = `interp_busy_ms_per_1000_paints`(문턱 `3cc7a9b4cb15` 8 · `0606d43702e7` 11.4). 장당 값은 박자에 버틴다(검수의 같은 엔진 짝 — 박자가 갈린 673 ↔ 780 에서 −4.0%).
  - `browser_paints_per_60s` · `engine_busy_s_per_60s` · `tick_busy_pct` 는 **그 회의 두 쪽 paints 가 같은 박자일 때만** 읽는다. 관측된 박자 차는 `3cc7a9b4cb15` 15 ~ 16% · `0606d43702e7` 8% 이고, 같은 박자였던 짝의 차는 3.7% 였다(검수 ⑷ · 657 ↔ 681). 그 사이면 못 가른 것으로 두고 장당 행만 쓴다. 이 세 행의 문턱(30.2 · 21 · 20.8 / 16.2 · 28.4 · 28.4)은 박자 차를 덮으려고 올라간 값이라, 박자가 다른 짝에서는 문턱 아래의 Δ 도 «변화 없음» 의 증거가 아니다(§8 ⑵ 의 −2.3% 가 그 예다).
- 2회는 폭을 재기에 얇다. 다만 재점검 회차가 `run … --reps 3` 으로 돌려 내려가는 것은 «나중 값» 표의 재현 폭(2 × ±%)뿐이다 — **이 표의 행 문턱은 같은 엔진 짝의 차(2 × 짝 |Δ|%)가 든 값이라 그것으로는 안 내려간다.** 이 표의 문턱을 내리려면 호스트가 한가할 때 같은 엔진 짝을 다시 재서(검수가 쓴 방식: `phase --a <빌드 dir> --b <그 빌드의 사본 dir> --rep n` 을 회마다 `build-slot run --long` 임대 1건으로 → `sheet --same-engine yes`) 표를 새로 낸다 — `run` 은 `--same-engine` 을 넘기지 않는다. 이 표의 문턱은 «캠페인 첫날의 부하(load1 20 ~ 76)에서» 의 값이다.

### 7. 못 잰 칸과 그 까닭

| 칸 | 까닭 |
|---|---|
| A5 `mascot_*` — 값 0 | `71d1d8235bd1`(SKT 3D 클래스를 부르는 유일한 판 · `game_lab/broken`)은 키 없는 60초 동안 그리긴 하지만(JVM 55% · 그리기 41%) `wie_skvm::mascot` 에 한 번도 들어가지 않는다. 0 은 «3D 장면에 못 갔다» 이지 «3D 가 싸다» 가 아니다. 3D 장면까지의 키 경로가 있어야 잰다(A5 회차의 몫) |
| A2 `audio_*`(native) | 표본 8개 전부에서 소리 버킷이 엔진 일의 0.5% 미만(최대 0.39%). 해석 · 시퀀스의 값 자체는 A2 회차의 클립 단위 측정이 자다(PR #651) |
| A3 `save_share_of_engine_work` | 최대 0.05% — 60초 안에 저장 경로가 표본에 잡히지 않는다 |
| P4 `archive_share_of_engine_work` | 0 — `sample` 은 프로세스가 뜨고 1.5초 뒤부터 붙는다. 꾸러미 풀기는 그 전에 끝난다. P4 의 자는 브라우저의 `identify_ms` · `constructor_ms` 다 |
| B2 `worklet_hold_max_ms` — 값 0 · `835acd535a5f` 는 못 쟀다 | 폰트 없이(`--soundfont` 없음) FM 으로 도는 실행이라 워클릿이 play 를 붙들 일이 없다(0). `835acd535a5f` 는 PCM 만 낸다(MIDI play 0). 폰트 세션의 «첫 소리까지» 와 `process()` 양자당 값 · 폰트 해석 ms 는 워클릿 안 계측과 폰트 파일이 있어야 한다(B2 회차의 몫) |
| G3 저장 시각 → 바이트 변화의 지연 · G4 재생 요청 시각 | 엔진 계측 없이는 호스트에서 «요청한 순간» 이 안 보인다. 구조로는 둘 다 같은 틱 안이다(§4) |
| E4 힙 초기화 CPU · E5 GC 시간 · P1 ~ P3 단계별 분해 · P4 할당 바이트/패스 수 · B1 할당 바이트 · A4 타이머 지각 | 계측 빌드가 있어야 하거나(단계 · 할당) 벽시계 값이 굶은 호스트에서 뜻을 잃는다(`gc_ms` · `timer_late` — `rows.jsonl` 의 `raw.pacing` 에는 남겼다). 각 회차의 몫 |
| `8238f5449347` 의 paint 당 값 | 한 장만 그리는 판이다 — 몫과 `idle_cpu_ms_per_50m_ticks` 만 있다 |

### 8. 개악 대조 — 느려짐을 잡는가

새 측정 스크립트가 «느려진 엔진» 을 느리다고 읽는지, 시작 핀과 일부러 느리게 지은 시작 핀을 같은 자로 쟀다(커밋하지 않는 빌드 · 표본 3개 · 1회).

**⑴ `perf-watch.sh slow ff11f27f0 16`(실행기 루프 바퀴마다 16회 헛셈) — 이 자의 «일» 지표에는 안 보인다.** 표본 `d1234e0ddb75` · `155972cac664` · `3cc7a9b4cb15`(load1 30 ~ 47):

| 지표 | `d1234e0ddb75` | `155972cac664` | `3cc7a9b4cb15` |
|---|---:|---:|---:|
| `engine_busy_s_per_60s`(browser) Δ% | 0.0 | −1.1 | −0.5 |
| `browser_paints_per_60s` Δ% | −0.1 | −0.7 | +0.3 |
| `engine_work_cpu_ms_per_1000_paints`(native) Δ% | +3.1 | −3.2 | +0.1 |

전부 §6 의 문턱 아래다. 그 헛셈은 실행기의 «바퀴» 마다 붙는데, 네이티브 러너의 바퀴는 거의 전부 게임이 자는 동안의 빈 바퀴이고 이 시트는 그것을 헛돌기로 빼며, 브라우저는 헛돌지 않는다. `perf-watch` 자신의 기록도 같다 — spin 64 에서도 브라우저 축은 움직이지 않았다(`docs/report/0527` §2). 그 개악이 보여야 하는 칸은 쉬는 표본의 `idle_cpu_ms_per_50m_ticks` 하나다(⑶).

**⑵ 시작 핀을 `opt-level = 1` 로 지은 엔진 — 잡는다(ARM 판) · 못 잡는 칸이 둘 있다.** `WIE_REGRESSION_ROOT=<스크래치> CARGO_PROFILE_RELEASE_OPT_LEVEL=1 bash scripts/perf-watch.sh build ff11f27f0` 로 네이티브와 wasm 을 둘 다 지었다(소스 무수정 · wasm 18,268,266 B). A = 시작 핀 · B = 그 빌드 · 같은 세 표본 · 1회 · load1 46 ~ 109. 괄호는 §6 의 그 행 문턱이다.

| 지표 | `155972cac664`(KTF) | `3cc7a9b4cb15`(LGT) | `d1234e0ddb75`(SKT) |
|---|---:|---:|---:|
| `engine_busy_ms_per_1000_paints` = E2 `interp_busy_ms_per_1000_paints`(browser) Δ% | **+19.7**(7) | **+29.2**(8) | 0.0(5.4) |
| `browser_paints_per_60s` Δ% | **−14.8**(6.2) | −24.4(30.2) | +0.2(5) |
| `engine_busy_s_per_60s`(browser) Δ% | +1.9(5) | −2.3(21) | +0.1(6) |
| `engine_work_cpu_ms_per_1000_paints`(native) Δ% | +13.5(19.4) | **+25.7**(13) | −2.6(46) |
| `arm_cpu_ms_per_1000_paints`(native) Δ% | +7.6(32.6) | **+25.1**(12.8) | – |
| `executor_cpu_ms_per_1000_paints`(native) Δ% | **+178**(35.8) | **+96.7**(89.4) | −11.2(78.8) |
| `draw_path_cpu_ms_per_1000_paints`(native) Δ% | −1.9(10.6) | +0.5(33.2) | +1.0(16) |

- 굵은 칸이 문턱을 넘은 것이다. ARM 두 판에서 브라우저의 장당 틱 시간(+20 ~ +29%)과 네이티브의 장당 엔진 일(`3cc7a9b4cb15` +26%) · 실행기 몫이 올랐다 — **해석기가 느려진 엔진을 느리다고 읽는다.**
- **`engine_busy_s_per_60s` 는 예산을 채우는 판 `155972cac664` 에서 움직이지 않았다(+1.9%).** 그 판은 틱마다 예산을 다 쓰므로(`tick_busy_pct` 74%) 엔진이 느려지면 쥐는 초는 같고 그린 장수가 준다(715 → 609). 그래서 ALL 에 장당 값(`engine_busy_ms_per_1000_paints`)을 같이 실었다 — 채우는 판의 쥐는 초는 «자는 판이 덜 자게 됐는가» 만 본다.
- **`3cc7a9b4cb15` 의 `engine_busy_s_per_60s` −2.3% · paints −24.4% 는 엔진이 아니라 박자를 잰 값이다(검수 R1).** 이 대조의 A 는 높은 박자(775장 · 36.15초), B 는 586장 · 35.32초였다 — 두 쪽이 다른 박자였다(§6 셋째 글머리). 검수가 따로 지은 `opt-level = 1` 엔진으로 같은 표본을 다시 대조했을 때는 두 쪽이 같은 박자였고(657 ↔ 681장 · +3.7%), 쥐는 초가 32.48 → 40.08초(+23.4% · 문턱 21)로 움직였다(검수 ⑷ 표 · 1회 · load1 92 · 65 · 장당 값은 +19.0%). 이 판의 `tick_busy_pct` 는 54 ~ 60% 라 **예산을 채우는 판이 아니다** — 박자가 같으면 쥐는 초가 엔진 속도를 따라 움직인다. 위 표의 그 두 칸은 잰 값 그대로 두되 판정에 쓰지 않는다.
- **SKT `d1234e0ddb75` 는 어느 칸도 움직이지 않았다.** 타이머 박자에 묶여 제 박자까지 도는 판이라 엔진이 그 박자를 놓칠 만큼 느려지기 전에는 값이 같다(`perf-watch.mjs` 머리 · `docs/report/0588` §4 가 먼저 적은 성질). 이 표본의 «변화 없음» 은 «JVM 이 안 느려졌다» 가 아니다 — JVM 경로의 개선은 `835acd535a5f` · `71d1d8235bd1` 의 `jvm_*` 행과 `gc_count_per_1000_paints` 로 본다.
- 그리기 경로는 이 개악에서 안 움직였다 — 이 빌드가 느리게 한 것이 주로 해석 루프와 실행기라는 뜻이고(시스템 `memmove` 와 잠금은 최적화 수준과 무관하다), 그리기 지표의 감도는 A1 회차의 −65 ~ −89% 가 실증한다(PR #650).
- 1회 · load1 46 ~ 109 의 값이다. `155972cac664` 의 네이티브 +13.5% · +7.6% 는 그 행 문턱(19.4% · 32.6%) 아래라 «잡았다» 로 세지 않았다.

**⑶ 쉬는 표본 `8238f5449347` 의 slow16**: `idle_cpu_ms_per_50m_ticks` 8,348 → 8,590(+2.9% · 문턱 6.6% · load1 91). 문턱 아래다 — `perf-watch` 가 같은 개악에서 적은 +2 ~ 4%(`docs/report/0527` §2 «이 자의 감도 하한이 거기다»)와 같은 크기다.

### 9. 이 자를 읽을 때

- **A 와 B 는 같은 행 · 같은 회에서만 견준다.** 네이티브 값은 러너가 받은 CPU 몫에 따라 움직인다 — 다른 날의 표와 절대값을 견주면 호스트 부하를 재게 된다.
- 네이티브의 몫과 paint 당 값은 «헛돌기 · 검증기 화면 통계» 를 뺀 분모다. A1 회차의 M2b(`engine_work_cpu_per_1000_paints`)는 검증기 화면 통계를 빼지 않았다 — 그 통계는 이 회차의 그리는 표본에서 스레드 표본의 1 ~ 29% 였고(화면을 자주 바꾸는 `71d1d8235bd1` 가 28 ~ 29%), 그만큼이 이 시트의 분모에서 빠진다.
- `sample` 은 1.5초 뒤부터 56초를 본다. 부팅 첫 1.5초는 네이티브 버킷에 없다(브라우저의 부팅 값이 그 구간의 자다).
- `first_paint_engine_ms` 는 첫 페인트가 난 틱의 **끝** 까지를 센다 — 틱이 긴 판에서는 벽시계 값보다 클 수 있다.
- `engine_busy_s_per_60s` · `tick_busy_pct` 는 예산을 채우는 판(`155972cac664` 74% · SKT 두 판 85 ~ 87%)에서 엔진 속도를 따라 움직이지 않는다(§8 ⑵) — 그 판들은 장당 값과 paints 로 읽는다. `3cc7a9b4cb15`(54 ~ 60%)는 채우는 판이 아니다(종전 이 목록에 있었다 · 검수 R1).
- 두 박자 표본 `3cc7a9b4cb15` · `0606d43702e7` 의 브라우저 판정은 장당 행(`*_busy_ms_per_1000_paints`)으로만 한다. `browser_paints_per_60s` · `engine_busy_s_per_60s` · `tick_busy_pct` 는 그 회의 두 쪽 paints 가 같은 박자일 때만 읽는다 — 가르는 것은 plays 가 아니라 paints 다(§6 셋째 글머리).
- 네이티브 버킷 행(몫 · 버킷 ms)과 `constructor_ms` 는 문턱을 한 번 넘은 것으로 판정하지 않는다 — 회마다의 짝이 전부 같은 쪽으로 넘을 때만(§6 둘째 글머리).
- **이 자로 5% ~ 20% 의 변화를 못 보는 세분류가 있다**(tsv 의 행 문턱에서 다시 셈했다 · 검수 R7). 세분류에서 가장 좋은 행의 문턱: P1 24.2 · G1 12.6 · E3 `executor_*` 35.8 · A3 `export_saves_ms` 66.6 · A4 `event_share_of_engine_work` 66.6 · G4 `play_tick_ms_median` 14.2. A2 · A3 · A5 · B2 · G3 · G4 의 «문턱 5 행» 은 값이 0 이거나 장면 표지(plays · 바이트)라 개선을 재는 행이 아니다. 전체로는 짝 277개 가운데 문턱 5 이하 105 · 20 이하 169 · 50 초과 46 이다. 그 세분류의 개선은 그 회차 자신의 탐침 값으로 판정한다(§10).
- 브라우저 값은 headless Chromium · 이 맥의 값이다. 느린 기기(`--cpu-throttle`)는 재지 않았다.
- `browser_paints_per_60s` 는 `perf-watch` 의 30초 paints 와 다른 창이다(부팅이 앞 30초에 든다) — 서로 환산하지 않는다. 또 이 행은 이름과 달리 60초로 환산하지 않은 «실행 하나의 장수» 다 — 마지막 틱이 길면 창이 60초를 넘는다(`engine_busy_s_per_60s` 는 `elapsedMs` 로 환산한다 · 창 길이는 `rows.jsonl` 의 `raw.elapsedMs`).

### 10. 다른 회차의 정의와의 대응

| 회차 | 그 회차의 지표 | 이 시트 |
|---|---|---|
| A1(PR #650) | M2 `draw_path_cpu_per_1000_paints` · M3 `canvas_share_of_nonspin_cpu` · M6 browser paints/30 s | `draw_path_cpu_ms_per_1000_paints`(같은 정의 · 그 회차의 «전» 4032 ↔ 이 표 4096 · `835acd535a5f`) · `draw_path_share_of_engine_work`(분모에서 검증기도 뺀다) · `browser_paints_per_60s` |
| A2(PR #651) | 클립 단위 CPU µs · 할당 바이트 · 60초 decode 수 | 대응 없음 — 네이티브 몫은 0.5% 미만이라 행이 없다. `plays_per_60s` · `audio_post_bytes_per_60s` 는 «같은 장면인가» 를 보는 칸이다 |
| A3(PR #652) | `export_saves_cpu_{4k,400k,4m}` · `poll30_cpu_*` | `export_saves_ms`(표본이 실제로 쓴 60 B ~ 20 KB 에서) — 크기별 값은 그 회차의 `save-export-probe.mjs` |
| B3(#649 · 착지) | `wasm_raw` · `wasm_brotli` · `glue_raw` · `compile_chromium` · `init_chromium` | 같은 이름 · 같은 도구. 그 회차의 «전»(18,397,097 · 3,080,992 · 41,667 B)과 이 표의 두 핀 값이 같다 |
| `perf-watch`(주간) | native CPU ms / 50M ticks · / 1000 paints · browser paints / 30 s | `idle_cpu_ms_per_50m_ticks`(쉬는 표본 하나) · `engine_work_cpu_ms_per_1000_paints`(헛돌기를 뺀 값) |

### 11. 검증

- (2026-12-02 · 검수 R3 · R5 반영) 두 스크립트의 CLI 진입 판별을 `realpathSync(process.argv[1])` 로 바꿨다 — 심링크 경로(`/var/folders/…` → `/private/var/…`)로 부르면 종전에는 아무것도 안 하고 rc=0 이었다. selftest 에 «API 버킷이 겹치면 바깥 프레임이 갖는다»(클래스 적재 아래의 꾸러미 풀기) 1건을 더해 `fpperf-sheet.mjs selftest` 는 17/17 이다 — `aggregate()` 를 «안쪽 API 가 갖는다» 로 바꾸면 그 1건이 red 다(스크래치 사본으로 확인). 아래 줄의 16/16 은 그 전의 수다.
- `node scripts/fpperf-sheet.mjs selftest` 16/16(게임 없이: 버킷 규칙 · paint 당 셈 · 재현 폭과 문턱 · 못 잰 칸이 표에 남는가 · 22 코드 전부) · `node scripts/perf-watch.mjs selftest` 37/37 · `bash scripts/perf-watch.sh selftest` 9/9(CLI 를 «스크립트로 돌 때만» 으로 바꾼 뒤).
- 버킷 규칙을 A1 회차의 콜 그래프 7개에 돌려 그리기 몫이 맞는 것을 봤다(§2).
- 탐침의 새 칸은 두 핀의 wasm 과 픽스처 둘로 먼저 돌렸다(`keydraw_ktf` 37 paints · 키 12개 전부 1틱).
- 게이트: `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` · `RUST_MIN_STACK=4194304 cargo test --all`(결과 줄 73 · 실패 0) · `cargo +beta clippy --all -- -D warnings` 전부 rc=0. `node scripts/check-engine-contract.mjs` 143 pass · 0 violation(이 트리로 다시 지은 12,536,854 B 산출물) · `npm run audit` PASSED · `check-doc-liveness-parity` OK.
- 측정 실행은 전부 `build-slot run --long` 임대 안에서 돌렸다(임대 3건: 1회차 21분 · 2회차 + slow16 대조 24분 · 나머지 대조 8분 — 대기는 각각 83 · 101 · 57분). 짝은 한 번에 하나(프로세스 2개)다. ★두 임대를 같이 줄 세워 둔 탓에, 2회차 임대가 «대기 상한 초과 임대» 로 1회차가 끝나기 3분 24초 전(22:25 ~ 22:28)에 시작됐다 — 그 사이 내 프로세스가 넷(에뮬레이터 2 + 픽스처 브라우저 2)이었다. 2회차의 네이티브 첫 세 짝이 그 구간에 걸린다.

### 12. 후속 제안

없다. 재점검 회차에 넘기는 것은 §1 의 명령과 §6 의 문턱 · 읽는 법 셋(두 박자 표본은 장당 행으로만 · 네이티브 버킷 행과 `constructor_ms` 는 «한 번 넘음» 으로 판정하지 않는다 · 이 표의 문턱은 같은 엔진 짝을 다시 재야 내려간다)이다.

- 게임 파일명 유입(`node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더하거나 고친 6파일): 유입 0건(BOUNDED) · 판단 필요 0건(SUFFIX-ATTACHED). 표본은 sha12 와 픽스처 이름으로만 적었다.


<!-- corpus-name-inflow v1 subjects=6 tree=36afeec2870c4255 B=0/0 P=0/0 S=0/0 -->
