## [2026-12-01] 배포 wasm 18.40 → 12.54 MB(−31.9% · brotli −18.2%) — 빌드 프로필 `[profile.featurephone]` + `tracing` 을 컴파일에서 뺀다 · 브라우저 속도 감시 그대로 (wie-fpperf-b3-wasm-artifact-size-and-compile-time-measure-and-land)

**무엇을**: `scripts/build-wasm.sh` 가 `--release` 대신 새 프로필 `--profile featurephone` 으로 짓는다(`Cargo.toml` — opt-level 3 그대로 · fat LTO · codegen unit 1 · Java 클래스를 담은 다섯 크레이트만 opt-level "s" · 디버그 정보 없음). `wie_featurephone` 의 wasm 빌드는 `tracing` 을 `release_max_level_off` 로 받는다. 계약의 wasm 크기 상한을 20,000,000 → 16,000,000 으로 내렸다. 잰 도구 둘을 `scripts/` 에 남겼다(`wasm-size.mjs` · `wasm-compile-probe.mjs`).

**왜**: 캠페인 fpperf-2026-12 의 B3. 산출물의 83% 가 코드이고 그 코드의 36% 가 Java 네이티브 메서드 래퍼(`jvm_class_proto` 의 제네릭 인스턴스)였다. 브라우저 호스트는 `tracing` 구독자를 달지 않는데 엔진과 RustJava 의 호출 자리 2,600여 곳이 전부 지어져 실려 있었다.

**사용자 영향**: 첫 방문 때 받는 엔진이 brotli 기준 3.08 → 2.52 MB(−0.56 MB)다. 게임의 동작은 그대로이고 속도는 여덟 표본 모두 느려지지 않았다(예산을 채우는 KTF 표본 하나는 paints +7.9% — §4). 이용자 화면에 보이는 변화가 아니라 `docs/player-updates/` 항목은 쓰지 않았다.

### 1. 지표 정의와 «전» 값

기준선 시트(`wie-fpperf-00-…`)가 아직 없어 이 회차가 정했다. 전부 시작 핀 `ff11f27f0` 의 소스, 같은 도구(rustc 1.99.0 · wasm-bindgen 0.2.108 · 로컬 binaryen 130 의 `wasm-opt -Oz`)다.

| 지표 | 단위 | 재는 명령 | 전(`--release`) |
|---|---|---|---|
| `wasm_raw` | B | `node scripts/wasm-size.mjs web/src/wasm/wie_web_bg.wasm` 의 raw | 18,397,097 |
| `wasm_brotli` | B | 같은 출력의 brotli(품질 11 · 창 24) | 3,080,992 |
| `wasm_gzip` | B | 같은 출력의 gzip(-9) | 5,270,053 |
| `glue_raw` | B | `wc -c web/src/wasm/wie_web.js` | 41,667 |
| `compile_chromium` · `compile_chromium_eager` · `compile_webkit` | ms | `node scripts/wasm-compile-probe.mjs <A> <B>` 의 compile 중앙값 | 18 · 99 · 34 |
| `init_chromium` · `init_webkit` | ms | 같은 출력의 init 중앙값 | 40 · 95 |
| 속도 | paints / 30 s | `scripts/perf-watch.sh` 의 browser 축 | §4 |

- 라이브 핀 `7e8bc4f9` 의 발행본은 18,443,513 B 다(CI 는 binaryen 119). 같은 소스의 로컬(130) 값과 0.25% 차이다 — 아래 수는 전부 로컬 130 기준이라 서로는 비교되고, 발행본의 절대값은 그만큼 다르다.
- 컴파일 시간은 벽시계다. 한 번의 호출 안에서 빌드들을 번갈아 재고(순서 회전 · 매번 새 브라우저) load1 을 찍는다 — 두 호출 사이의 값은 비교하지 않는다.

### 2. 분해 — 바이트가 어디에 있는가

`--release` 산출물(18,397,097 B):

| 구역 | B | 몫 |
|---|---|---|
| code | 15,263,292 | 83.0% |
| data | 3,077,130 | 16.7% |
| 그 밖(element · function · import · type · export …) | 56,675 | 0.3% |
| 이름 · 디버그 구역 | 0 | — |

- **후보 「이름 · 디버그 구역이 남아 있는가」 = 아니다.** wasm-bindgen 이 DWARF 를, `wasm-opt -Oz`(`-g` 없음)가 `name` 구역을 버린다. 남는 custom 구역은 `target_features` 151 B · `producers` 114 B 뿐이다. 같은 입력에 `-g` 를 주면 `name` 이 6,834,149 B 로 남는다(25.2 MB) — 지금 스크립트는 그 길이 아니다.
- **후보 「내장 자산이 지배하는가」 = 아니다.** data 구역 안에서 찾은 것: 글꼴 `assets/neodgm.ttf` 665,904 B · 사운드폰트 프렐류드 350,043 B · 오디오 워클릿 36,858 B · 표 둘(`binary_patches.toml` 9,754 · `lgt_java_abi.toml` 58,621) = 1,121,180 B, 산출물의 6.1%. data 의 나머지 1.9 MB 는 Rust 의 상수 · 문자열이다.

코드의 크레이트별(함수 본문 15,263,284 B · `wasm-opt -Oz -g` 로 이름을 남긴 같은 빌드 · 이름이 처음 언급하는 크레이트로 분류 — 제네릭 인스턴스는 제네릭 쪽 크레이트로 간다):

| 크레이트 | 전 B | 몫 | 후 B(§3 의 F) |
|---|---|---|---|
| `jvm_class_proto`(Java 메서드 래퍼 인스턴스) | 5,459,347 | 35.8% | 3,372,808 |
| `jvm` | 2,002,764 | 13.1% | 1,104,833 |
| `core`(drop glue 등 — 위 인스턴스의 것이 함수 1,721개) | 1,741,481 | 11.4% | 1,021,065 |
| `rustjava_runtime` | 884,511 | 5.8% | 814,704 |
| (이름 없음) | 612,165 | 4.0% | 375,307 |
| `wie_lgt` | 489,611 | 3.2% | 341,122 |
| `wie_ktf` | 448,902 | 2.9% | 282,530 |
| `wie_jvm_support` | 368,918 | 2.4% | 199,698 |
| `wie_midp` | 326,018 | 2.1% | 283,347 |
| `alloc` | 324,290 | 2.1% | 231,360 |
| `wie_wipi_c` | 256,889 | 1.7% | 175,414 |
| `wie_backend` | 236,439 | 1.5% | 144,151 |
| `wie_core_arm` + `arm32_cpu`(해석기) | 161,243 | 1.1% | 146,069 |
| 그 밖 84개 | 1,950,706 | 12.8% | 1,771,470 |
| 합 | 15,263,284 | 100% | 10,263,878 |

**지배항 = Java 네이티브 메서드 하나마다 생기는 래퍼.** `jvm_class_proto::MethodHolder<…>` 의 인스턴스와 그 future 의 drop glue 가 메서드 수만큼 찍힌다(이름 있는 함수 18,503개 가운데 9,108개가 이름에 `jvm_class_proto` 를 담는다). 그 제네릭은 RustJava(정확 핀 `=0.5.1`)의 것이라 이 repo 에서 모양을 바꿀 수 없다 — 바꿀 수 있는 것은 «어떻게 짓는가» 다.

### 3. 처방 후보 — 같은 소스 · 같은 후처리

| | 빌드 | raw B | brotli B | gzip B | raw | brotli |
|---|---|---|---|---|---|---|
| A | `--release`(opt 3 · thin LTO) = 지금 | 18,397,097 | 3,080,992 | 5,270,053 | — | — |
| B | `--profile web`(upstream 것 그대로) | 13,573,520 | 2,610,058 | 4,153,456 | −26.2% | −15.3% |
| C | B + tracing 끔 | 11,836,672 | 2,417,004 | 3,744,283 | −35.7% | −21.6% |
| D | A + tracing 끔 | 16,391,182 | 2,875,997 | 4,782,915 | −10.9% | −6.7% |
| E | C + 엔진 크레이트 8개 opt 3 | 12,450,477 | 2,508,466 | 3,936,782 | −32.3% | −18.6% |
| **F** | **opt 3 · fat LTO · unit 1 · Java 클래스 크레이트 5개만 "s" · tracing 끔** | **12,536,854** | **2,521,694** | **3,958,309** | **−31.9%** | **−18.2%** |

- `tracing` 의 몫: release 에서 −10.9%(A → D) · web 프로필에서 −12.8%(13,571,354 → 11,836,672 · 디버그 정보 없는 B 와의 비교). 호출 자리 수는 소스에서 셌다 — `rustjava-runtime` 1,065 · `jvm` 28 · 이 repo 의 엔진 크레이트 1,504. 구독자를 다는 코드는 `wie_cli` · upstream 의 `wie-web` · `wie-app` 에만 있다(`git grep set_global_default` — 브라우저 호스트의 의존 그래프에는 0건).
- F 가 착지분이다. `[profile.featurephone]` 으로 지은 최종 트리의 산출물은 F 와 바이트가 같다(`cmp` — wasm · 글루 둘 다).
- E 는 F 보다 86 KB 작지만 «무엇이 뜨거운가» 를 목록으로 관리해야 한다(빠뜨린 크레이트가 "s" 로 남는다). F 는 반대로 «차갑다고 아는 것» 만 적는다.
- 디버그 정보: `[profile.release]` 는 `debug = 2` 다. wasm 빌드에서는 wasm-bindgen 이 버리므로(`--keep-debug` 없음) 지어서 버리는 값이다 — 끄면 cargo 의 CPU 가 412 → 343 s(−17%), 중간 파일이 213 → 25 MB 이고 산출물은 13,573,520 ↔ 13,571,354 B(0.02%)다.
- 글루 `wie_web.js` 는 41,667 → 41,663 B(크레이트 해시와 클로저 번호만 다르다).

### 4. 속도 — `perf-watch` browser 축

두 빌드(또는 셋)를 같은 순간에 각자의 브라우저로 돌린다(`audio-probe.mjs --secs 30` · 한 벌이 한 load 분을 나눈다). 단위 = 30초 동안의 paints. 엔진 속도를 따라 움직이는 것은 예산을 채우는 표본이다(`3cc7a9b4cb15` · `155972cac664` — `perf-watch.mjs` 머리).

**⑴ 착지분(F)의 판정 — A(`--release`) ↔ F · 3회 · 한 임대(load1 4.8 ~ 63).** `perf-watch.mjs run --axis browser --rep 1..3` → `judge` → `report`. 느려짐 = A÷F − 1(음수 = F 가 더 그렸다):

| 표본 | 플랫폼 | A · F paints(회 1 / 2 / 3) | 회별 느려짐 % | 중앙값 | 문턱 | 판정 |
|---|---|---|---|---|---|---|
| `835acd535a5f` | j2me | 894·895 / 895·895 / 895·894 | −0.1 · 0 · 0.1 | 0 | 5 | ok |
| `bf5b031018aa` | j2me | 446·442 / 446·445 / 446·444 | 0.9 · 0.2 · 0.5 | 0.5 | 5 | ok |
| `976141a9525b` | skt | 610·608 / 610·612 / 613·608 | 0.3 · −0.3 · 0.8 | 0.3 | 5 | ok |
| `d1234e0ddb75` | skt | 589·587 / 587·587 / 589·589 | 0.3 · 0 · 0 | 0 | 5 | ok |
| `1065985081fc` | ktf | 96·96 / 96·96 / 96·97 | 0 · 0 · −1 | 0 | 5 | ok |
| `155972cac664` | ktf | 426·455 / 429·466 / 427·467 | −6.4 · −7.9 · −8.6 | −7.9 | 5 | ok |
| `0606d43702e7` | lgt | 451·459 / 448·456 / 454·458 | −1.7 · −1.8 · −0.9 | −1.7 | 5 | ok |
| `3cc7a9b4cb15` | lgt | 308·320 / 311·426 / 421·429 | −3.7 · −27 · −1.9 | −3.7 | 22.9 | ok |

- `judge` 출력 `0 0 8 0 0 0` — 퇴행 0 · 미측정 0 · 판정 8 · noisy 0. 경보가 없어 짝 재측(회 4 ~ 6)은 없다.
- **`155972cac664`(예산을 채우는 KTF 판)는 F 가 세 번 다 6 ~ 9% 더 그렸다.** 아래 ⑵ 의 두 번(423 → 451 · 425 → 457)까지 다섯 쌍이 같은 쪽이다. 크기만이 아니라 그 판에서는 속도도 얻었다.
- `3cc7a9b4cb15` 는 두 박자를 오간다(약 310 과 약 410 ~ 430). 같은 빌드가 실행마다 어느 쪽에든 앉는다 — A 가 308 · 311 · 421 이었다. 그래서 편차가 11.4 이고 문턱이 22.9 로 올랐다. 이 판의 한두 쌍으로는 아무것도 가를 수 없다(⑵).

**⑵ upstream 의 `[profile.web]`(B) — 느리다고도 같다고도 못 한다.** B 를 낀 쌍은 셋이다: `perf-watch.sh compare A B` 의 1회차(load1 36 ~ 56), 세 빌드 동시 단발 3표본(load1 13 ~ 17), 세 빌드 동시 8표본 1회(load1 4 ~ 17).

| 표본 | A · B(compare 1회차) | A · B · F(단발) | A · B · F(8표본 1회) |
|---|---|---|---|
| `835acd535a5f` | 894 · 894 | — | 894 · 893 · 894 |
| `bf5b031018aa` | 444 · 445 | — | 444 · 447 · 446 |
| `976141a9525b` | 614 · 612 | — | 611 · 610 · 607 |
| `d1234e0ddb75` | 589 · 587 | — | 587 · 587 · 587 |
| `1065985081fc` | 96 · 96 | — | 96 · 96 · 96 |
| `155972cac664` | 425 · 426 | 423 · 424 · 451 | 425 · 429 · 457 |
| `0606d43702e7` | 468 · 447 | 466 · 447 · 472 | 466 · 446 · 454 |
| `3cc7a9b4cb15` | 410 · 308 | 408 · 308 · 418 | 313 · 411 · 421 |

- 앞의 두 쌍만 보면 B 가 `3cc7a9b4cb15` 에서 −25% 다(410 → 308 · 408 → 308). **그것은 착시였다**: 세 번째 쌍에서는 A 가 313, B 가 411 이다 — ⑴ 에서 본 그 판의 두 박자다. 이 회차는 첫 두 쌍을 «B 가 느리다» 로 읽고 후보를 갈랐고, ⑴ 의 A 값(308 · 311)을 보고서야 고쳐 읽었다.
- `0606d43702e7` 에서 B 는 세 쌍 모두 A 보다 4% 대 적게 그렸다(447 ÷ 468 · 447 ÷ 466 · 446 ÷ 466 = −4.5 · −4.1 · −4.3%). 문턱 5% 아래지만 세 번 다 같은 쪽이다 — B 에 남는 유일한 «느릴 수 있다» 는 신호다.
- `155972cac664` 에서 B 는 A 와 같다(F 만 더 그린다).
- busy %(tick 안에서 보낸 벽시계 몫)는 박자를 따라간다 — `3cc7a9b4cb15` 에서 약 310 을 그린 쪽이 36%, 약 410 을 그린 쪽이 46 ~ 49% 다(빌드와 무관). 빌드 사이의 CPU 값을 가르는 자로는 못 썼다.

**⑶ 그래서 왜 F 인가.** B 가 문턱을 넘게 느리다는 근거는 없다. F 를 고른 근거는 속도 측정이 아니라 구조다: B · C · E 는 «뜨거운 크레이트» 를 적어 두는 목록이고(빠뜨리면 "s" 로 남는다 — 화면 · 실행기 · 통신사 런타임이 지금 거기 없다), 이 축은 예산을 채우는 두 표본에서만 그 차이를 본다. F 는 «차갑다고 아는 것» 다섯만 적고 나머지는 지금과 같은 opt-level 3 이다. 값은 C 대비 raw 0.70 MB · brotli 0.10 MB 다.

### 5. 브라우저 컴파일 + 인스턴스 시간

`node scripts/wasm-compile-probe.mjs --reps 7 A B E F` — 한 호출 · 회마다 새 브라우저 · load1 30 ~ 33. ms, 중앙값 / 최소:

| 브라우저 | 지표 | A | B | E | F |
|---|---|---|---|---|---|
| Chromium(게으른 컴파일 = 기본) | compile | 18 / 17 | 14 / 12 | 15 / 12 | 15 / 13 |
| | init | 40 / 38 | 29 / 28 | 26 / 23 | 28 / 25 |
| Chromium `--no-wasm-lazy-compilation` | compile | 99 / 93 | 75 / 70 | 72 / 69 | 79 / 71 |
| | init | 40 / 36 | 29 / 28 | 28 / 25 | 28 / 25 |
| WebKit | compile | 34 / 33 | 25 / 24 | 26 / 24 | 26 / 24 |
| | init | 95 / 87 | 75 / 70 | 88 / 72 | 75 / 62 |

- compile = 메모리에 있는 바이트의 `WebAssembly.compile` · init = 글루의 `init(url)`(로컬 서버 · 스트리밍 컴파일 + 인스턴스 + start = 셸의 경로).
- 줄기는 한다(−17 ~ −30%). 그러나 이 맥에서 절대값이 100 ms 아래다 — 이 세분류의 값은 전송 바이트에 있고, 컴파일 시간은 따라온 것이다. 느린 기기의 값은 재지 않았다.

### 6. 발행 워크플로 · CI

- `scripts/build-wasm.sh` 를 부르는 곳은 넷이고 전부 같은 스크립트다: `publish-artifact.yml`(릴리스) · `engine-contract.yml` 의 `contract`(PR) · `web.yml` 의 `build-web`(`npm run build`) · `doc-liveness.yml`(주간 · `npm run build:wasm`). 따라서 프로필 변경은 네 곳에 같이 닿는다. 넷 다 binaryen 119 를 받아 쓴다(로컬은 130). (2026-12-02 정정: 종전 «셋» — `doc-liveness.yml` 을 빠뜨렸고 그 캐시 키는 0632 가 맞췄다. 이 정정으로 문서 끝의 유입 표식은 0632 브랜치의 것으로 갈렸다 — 그 `B=6/6` 은 `doc-liveness.yml` 에 종전부터 있던 시험 픽스처 파일명이고 이 회차 13파일의 수(0건)가 아니다.)
- **캐시 키를 바꿨다**(`-publish-wasm-` → `-publish-wasm-fp-` · `-web-wasm-` → `-web-wasm-fp-`). 키가 `Cargo.lock` 해시뿐이고 `actions/cache` 는 키가 정확히 맞으면 다시 저장하지 않는다 — 이 PR 은 잠금 파일을 안 바꾸므로, 종전 이름이면 새 프로필의 `target/…/featurephone/` 이 캐시에 영영 안 들어가고 잠금 파일이 다음에 움직일 때까지 매 실행이 의존성 전부를 처음부터 짓는다.
- 빌드 시간(GitHub 러너 · 스텝 길이): `contract` 의 wasm 빌드 스텝이 main(`7e8bc4f9` · run 45961103078 · 캐시 적중 · `--release`) 317 s ↔ 이 PR 첫 커밋(run 46609298308 · 새 키라 캐시 없음) 316 s. `build-web` 의 프런트 빌드 스텝은 main 313 ~ 320 s ↔ 이 PR 359 s(캐시 없음). `publish-artifact` 의 같은 스텝은 main 334 s 였다. 캐시가 든 실행의 값은 이 PR 의 두 번째 커밋부터 보인다.
- CI 가 지은 산출물(binaryen 119): 12,562,063 B — 라이브 핀 발행본 18,443,513 B 의 −31.9%. 로컬 130 값(12,536,854)과 0.2% 차이.
- 상한: `docs/contracts/featurephone-engine-contract.json` 의 `maxBytes["wie_web_bg.wasm"]` 20,000,000 → 16,000,000. 새 값은 오늘(12,536,854) 위 27.6% 이면서 «스크립트가 `--release` 로 되돌아간 판»(16,391,182 = D) 아래다 — 그 되돌림이 `check-engine-contract.mjs` 에서 red 가 된다. wasm-opt 폴백판(24,575,619)도 종전처럼 걸린다. `maxBytesMeasured` 가 2026-09-16 값(글루 26,459 B)으로 남아 있던 것도 오늘 값으로 고쳤다.
- 주간 속도 감시(`perf-watch.sh build <rev>`)는 그 rev 의 `build-wasm.sh` 로 짓는다 — 따로 고칠 것이 없다.

### 7. 검증

- 네 게이트 + beta(최종 트리 · `build-slot` 경유): `cargo fmt --all -- --check` rc=0 · `cargo clippy --all -- -D warnings` rc=0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` rc=0 · `RUST_MIN_STACK=4194304 cargo test --all` rc=0(73 묶음 · 1,075 통과 · 실패 0) · `cargo +beta clippy --all -- -D warnings` rc=0.
- `bash scripts/build-wasm.sh`(최종 트리) → `wie_web_bg.wasm` 12,536,854 B · `wie_web.js` 41,663 B.
- `node scripts/check-engine-contract.mjs` → `143 pass, 0 violation(s)`(새 상한 16,000,000 아래 78.4%).
- `node scripts/contract-roundtrip.mjs` → rc=0 · 검사 73건 통과 · `OK — boot round-trip matches the pinned featurephone contract.`
- `node scripts/check-audio-worklet.mjs --require-soundfont` OK · `npm run audit` AUDIT PASSED · `check-doc-liveness-parity` OK(26줄) · `check-worklog-json` OK · `check-docs-report-serial` OK(0617).
- `scripts/smoke_gate.sh` 는 돌리지 않았다 — 네이티브 `wie_validate` 의 스윕이고, 이 변경은 wasm32 전용 의존 절의 feature 하나와 wasm 빌드 프로필이라 네이티브 바이너리에 닿지 않는다(`cargo test --all` 의 `log_static_level` 포함 전건 그대로 통과). 브라우저 쪽 동작은 위 round-trip 과 §4 의 표본 8개 실행이 본다.
- `wasm-size.mjs` 의 자기 검사: 걸어간 구역의 합이 파일 길이와 다르면 rc=1(잘린 파일로 확인) · wasm 이 아니면 rc=2.

### 8. 한계

- 속도는 `perf-watch` 의 browser 축(30초 paints)으로 봤다. paints 는 예산을 채우는 두 표본(`3cc7a9b4cb15` · `155972cac664`)에서만 엔진 속도를 따라 움직인다 — 나머지는 게임 자신의 sleep 에 묶여 있다(`perf-watch.mjs` 머리).
- "s" 로 둔 다섯 크레이트 안의 코드(예: `java.lang.String` · `Vector` 의 구현)가 뜨거운 판이 있다면 그 판은 이 표본들로 안 보일 수 있다. Java 표본 넷은 예산을 채우지 않아 paints 가 엔진 속도를 따라 움직이지 않는다 — 넷의 «같다» 는 «게임이 박자를 지켰다» 까지다.
- upstream 의 `[profile.web]` 이 느린지는 가르지 못했다(§4 ⑵). 0.7 MB 를 더 얻으려면 예산을 채우는 표본에서 박자가 갈리지 않는 자(브라우저의 CPU 초)가 먼저 있어야 한다.
- fat LTO 와 "s" 다섯 크레이트 각각의 몫은 가르지 않았다(D → F 의 −23.5% 는 둘의 합이다).
- CI 의 binaryen 119 로는 재지 않았다. 발행본의 바이트는 PR 의 `contract` 잡이 찍는 값이 정본이다.
- 호스트가 회차 대부분 포화였다(load1 최대 106 · `host-load-guard` saturated(observe-only)). 긴 임대 풀 1칸을 얻는 데 58분이 걸려 browser 측정은 한 임대(판정 3회 + 세 빌드 동시 1회 · 16분)로 묶었다.

### 9. 후속

제안 카드 0건. 카드로 올리지 않은 것(관측은 했으나 지금 이 repo 에서 손댈 수 없거나 값이 작다):

- **Java 메서드 래퍼가 여전히 코드의 33%(3.37 MB)다.** 메서드마다 `MethodHolder` 인스턴스와 future 가 하나씩 찍히는 구조는 RustJava(`jvm-class-proto` · 정확 핀)의 것이다 — 인자 꼴(튜플)마다 하나로 줄이는 것은 upstream 쪽 설계 일이다.
- `regex`(`regex_syntax` · `regex` · `regex_automata` 합 229 KB) · `zune_jpeg` 131 KB · `encoding_rs` 104 KB · `zip` 101 KB — 각각 산출물의 2% 아래다.
- 전송 크기는 셸의 서버가 `application/wasm` 을 압축해 보낼 때의 값이다(brotli 2.52 MB · gzip 3.96 MB · 압축 없으면 12.54 MB). 실제로 어느 쪽으로 나가는지는 셸 쪽 세분류(S1)의 몫이다.

### 10. 회차 정리

- 이 회차가 띄운 프로세스 0(`pgrep -f` — 이 워크트리 경로를 argv 에 가진 것 0건). 스크래치는 `target/fpperf-b3/`(git-ignore) · 측정 행과 표본 경로는 `game_lab/fpperf-b3/`(repo 밖).
- 게임 파일명 유입(`node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더하거나 고친 13파일): 유입 0건(BOUNDED) · 판단 필요 0건(SUFFIX-ATTACHED). 표본은 sha12 로만 적었다.

<!-- corpus-name-inflow v1 subjects=13 tree=a2bd584c169fcf12 B=0/0 P=10/2 S=0/0 -->
