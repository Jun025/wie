## [2026-12-02] RustJava 핀 =0.5.1 → =0.7.1 — 런타임 클래스 조회가 271개를 짓지 않게 되어 첫 화면까지의 엔진 CPU 가 SKT −39 ~ −50% · J2ME −52 ~ −75% · KTF −16 ~ −18% · LGT −4 ~ −29% 줄었다 · 부팅 판정 변화 0 · ★브라우저에서 두 판의 프레임 박자가 −12% — 원인 미규명이라 착지 보류 (wie-fpperf-p3b-rustjava-pin-0-7-runtime-class-lookup-no-full-build)

**무엇을**: 루트 `Cargo.toml` 의 `jvm` · `jvm-bytecode` · `jvm-class-proto` · `jvm-types` · `rustjava-runtime` 을 `=0.5.1` 에서 **`=0.7.1`**(upstream 이 지금 잠근 판 · crates.io 최신)로 올렸다. 새 판이 요구하는 타입 주석을 달았고(38파일 · 137자리 · 동작 변화 0), 새 판이 바꾼 자원 이름 해석 둘을 우리 쪽에서 맞췄다 — `Class.getResourceAsStream` 은 전과 같이 jar 뿌리부터 찾게 했고(`rustjava.class.resource.mode` = `root`), 클래스 적재기에 이름을 넘기는 다섯 자리에서 앞의 `/` 를 뗀다. `git merge upstream/main` 은 하지 않았다.

**왜**: 캠페인 fpperf-2026-12 의 P3b. 0627 이 잰 지배항 — 0.5.1 은 런타임 클래스 하나를 찾을 때마다 프로토 271개를 전부 짓는다(1회 약 0.22 ms · 부팅 한 번에 61 ~ 125회) — 을 0.6.0 이 고쳤다(이름으로 찾는 정렬 표). tower 추천 `2026-12-02-fpperf-p3-skt-j2me-boot-class-load#p0` 을 적정성 검토가 받아들인 티켓이다.

**사용자 영향**: 게임을 고른 뒤 첫 화면이 뜨기까지 엔진이 쓰는 CPU 가 준다 — 네이티브 측정으로 SKT 두 판 −39 ~ −50% · J2ME 다섯 판 −52 ~ −75% · KTF 두 판 −16 ~ −18% · LGT 네 판 −4 ~ −29%(§3). 절대값으로는 판마다 12 ~ 30 ms 이고 브라우저에서는 그 서너 배(0627 의 브라우저 표로 50 ~ 77 ms)일 것이다 — 브라우저 값은 이 회차에 재지 않았다. 지원 현황의 부팅 · 그림 판정은 그대로다(§5 · §6). ★**그러나 브라우저에서 두 표본의 프레임 수가 줄었다** — `976141a9525b`(SKT) 30초 paints 612 → 540(−12% · 6회 전부) · `bf5b031018aa`(J2ME) 448 → 399(6회 중 5회). 네이티브에서는 같은 두 판이 두 핀에서 똑같이 돌고 CPU 비용도 같다 — 브라우저 호스트의 프레임 박자가 달라진 것인데 **원인을 규명하지 못했다**(§6-1). 이 PR 은 그 원인이 밝혀질 때까지 착지시키면 안 된다 — draft 로 둔다. `docs/player-updates/` 항목은 쓰지 않았다(§8). `Cargo.lock` 과 엔진 `*.rs` 가 바뀌므로 착지하면 아티팩트가 새로 나가고 otterpebble 핀 범프가 뜬다. wasm 은 −1.13% 다(§6).

- 측정 재료(git 밖): `/Users/jun0m1/work/otterpebble/wie/game_lab/fpperf-p3b/` — 표식 `marks/{before,after}/` · 짝 측정 드라이버 `ab.py` · 집계 `paired.py` · smoke `smoke-after/` · 나머지 행 `rest-after/` · 속도 감시 `pw/` · 게이트 로그 `gates*/`.
- 판은 전부 sha12 로만 적는다.

### 1. 핀 값 — 먼저 쟀다

| | `jvm` · `jvm-bytecode` · `jvm-class-proto` · `jvm-types` | `rustjava-runtime` | `Cargo.lock` |
|---|---|---|---|
| 우리(`origin/main` `89f21f82d`) | `=0.5.1` | `=0.5.1` | 0.5.1(간접 `classfile` 0.5.1) |
| `upstream/main` `5431c5ef6`(2026-12-02) | `^0.7.0` | `^0.7.1` | 여섯 다 **0.7.1** |
| crates.io 최신(2026-12-02 올라옴) | 0.7.1 | 0.7.1 | 판 목록 0.5.1 · 0.6.0 · 0.6.1 · 0.6.2 · 0.7.0 · 0.7.1 |
| **이 PR** | **`=0.7.1`** | **`=0.7.1`** | 0.7.1 · 새 간접 의존 `jvm-class-proto-macros` 0.7.1 |

- 티켓을 쓸 때 upstream 은 0.7.0 이었다. 오늘 upstream #1730 이 0.7.1 을 요구하게 됐다 — 목표는 «upstream 이 쓰는 판» 이므로 0.7.1 이다.
- **0.7.0 → 0.7.1 의 차이는 파일 하나**다(다섯 크레이트의 `src/` 를 통째 대조): `rustjava-runtime` 의 `java/util/time_zone.rs` — `TimeZone.getDefault()` 가 `user.timezone` 속성을 읽는다(없으면 전과 같은 GMT). upstream 은 그 속성에 `KST` 를 넣었다(#1730). **우리는 넣지 않았다** — 게스트가 보는 시각이 9시간 달라지는 변화이고 이 티켓의 것이 아니다(§9).
- 어느 판이 무엇을 바꿨는가(0.6.0 · 0.6.1 · 0.6.2 의 소스를 받아 확인): 조회 표 = 0.6.0 · `Class` 의 자원 이름 해석(`resolve_resource`)과 «앞에 `/` 가 붙은 이름은 클래스 적재기에서 절대 맞지 않는다» = 0.6.1 · `rustjava.class.resource.mode` 속성 = 0.6.2 · `user.timezone` = 0.7.1.

### 2. 고친 것

**⑴ 타입 주석(컴파일)** — 0.7.1 은 `get_field` · `invoke_virtual` · `load_array` · `JavaLangString::to_rust_string` 등이 받는 인스턴스의 타입을 `&Box<dyn ClassInstance>` 에서 `&(impl AsClassInstance + Sync + ?Sized)` 로 넓혔다. 그 인자 자리로만 타입이 정해지던 `let` 이 이제 정해지지 않는다. 0.5.1 에서 추론되던 바로 그 타입(`Box<dyn ClassInstance>`)을 적었다.

| 크레이트 | 파일 | 주석 | `Sync` 바운드 | 그 밖 |
|---|---|---|---|---|
| `wie-jvm-support` | 2 | 2 | 0 | — |
| `wie-midp` | 13 | 26 | 4 | turbofish 1 |
| `wie-skvm` | 3 | 10 | 0 | — |
| `wie-wipi-java` | 16 | 94(시험의 `let` 을 둘로 나눈 2 포함) | 0 | turbofish 1 |
| `wie-ktf` · `wie-lgt` | 4 | 5 | 0 | — |
| 합 | 38 | 137 | 4 | 2 |

- 논리 · 디스크립터 · 메서드 이름 · 흐름을 바꾼 줄은 0 이다. `wie-j2me` · `wie-skt` · `wie_cli` · `wie_featurephone` 은 고칠 것이 없었다. 손으로 쓴 `JavaClassProto { … }` 는 그대로 컴파일된다 — upstream #1667 의 매크로 재작성(161파일)은 따라 하지 않았다.

**⑵ 자원 이름 해석** — 새 판이 둘을 바꿨다.

| 새 판의 변화 | 옛 판 | 우리 쪽 처분 |
|---|---|---|
| `Class.getResourceAsStream(이름)` 의 본문이 이름을 스스로 푼다: 앞의 `/` 를 떼고, 없으면 **클래스의 패키지 밑**에서 찾는다(`rustjava.class.resource.mode` 가 `root` 면 jar 뿌리) | 이름을 그대로 클래스 적재기에 넘겼다(= jar 뿌리) | `JvmSupport::new_jvm` 의 공통 속성에 **`("rustjava.class.resource.mode", "root")`** — 네 통신사 전부. 포크의 `resource_from_midlet_jar`(뿌리에서 못 찾으면 시스템 적재기 → 패키지 밑)가 그 위에서 전과 같은 순서로 돈다 |
| `URLClassLoader.findResource` 가 `/` 로 시작하는 이름에 `null` 을 낸다 | jar 항목을 찾을 때 앞의 `/` 를 떼어 줬다 | 클래스 적재기에 이름을 넘기는 다섯 자리에서 `trim_start_matches('/')`: `JvmSupport::read_resource`(`Image.createImage(이름)`) · KTF · LGT 의 `wipi_c` 자원 읽기 · SKVM `XFile` · `Toolkit.createImage` · `hardening` 의 시스템 적재기 되묻기 |

- upstream 은 `root` 를 SKT 에만 줬다(#1678) — 나머지 통신사는 패키지 밑부터 찾는다. 우리는 포크의 감싸개가 «뿌리 먼저, 그다음 패키지» 를 모든 통신사에 주고 있었으므로(0517 의 KTF 두 판이 그 뒷걸음으로 소리를 찾는다) 그 순서를 지켰다. 한 jar 에 뿌리의 `x` 와 패키지 밑의 `x` 가 둘 다 있을 때 어느 쪽을 주는가가 갈리는 자리이고, upstream 을 따르면 KTF · LGT · J2ME 에서 답이 바뀐다 — 병합 회차가 정할 일이다(§9).
- upstream #1677 은 같은 다섯 자리를 `JvmSupport::open_resource` 한 함수로 모았다. 우리는 함수를 더하지 않고 자리마다 한 줄씩 고쳤다(병합 때 upstream 의 것이 들어온다).

**⑶ 주석 · 장부** — `Cargo.toml` 핀 주석(판 · 단계별 변화) · `STATE.md` 의 RustJava 행 · `wie-jvm-support/src/lib.rs` 의 `rt.rustjar` 주석(«이 핀에서 한 번 묻는 데 271개» → 0.5.1 의 일) · `hardening.rs` 의 자원 가드 주석.

### 3. 첫 화면까지 — 전 · 후 짝 측정(네이티브)

0627 §1 의 지표 그대로다: 에뮬레이터 스레드 CPU ms(`clock_gettime(CLOCK_THREAD_CPUTIME_ID)`) · 파일을 읽기 직전 → 첫 `Screen::paint` · `wie_validate --timeout 4` · release · `WIE_AOT=off`. 계측은 표식 넷(읽기 시작 · 조회 시작 · 조회 끝(적중 / 빗나감) · 첫 페인트)이고 «전» · «후» 가 같은 표식을 가진다(스크래치에서만 · repo 에 없다). «전» = `origin/main` `89f21f82d` · «후» = 이 브랜치의 트리. 한 번에 하나 · 짝마다 번갈아 · 순서는 회마다 뒤집었다. 표본은 0627 의 일곱 + KTF 2 · LGT 4.

| 표본 | 통신사 | n(짝) | 전 CPU ms | 후 CPU ms | 중앙값의 비 | 짝 비의 중앙값 | 짝 비의 폭 | 최솟값 전 → 후 | 조회 수 전 → 후(적중 + 빗나감) | 조회 CPU ms 전 → 후 |
|---|---|---|---|---|---|---|---|---|---|---|
| `976141a9525b` | SKT | 15 | 50.65 | 25.58 | -49.5% | -48.7% | -60.6 ~ -29.0 | 42.33 → 21.10 | 107(63+44) → 107(63+44) | 23.70 → 0.35 |
| `d1234e0ddb75` | SKT | 15 | 61.31 | 37.28 | -39.2% | -39.4% | -55.9 ~ -29.9 | 56.82 → 35.05 | 97(63+34) → 99(65+34) | 21.69 → 0.34 |
| `835acd535a5f` | J2ME | 15 | 35.59 | 17.26 | -51.5% | -50.8% | -59.2 ~ -32.7 | 30.41 → 15.43 | 76(56+20) → 79(59+20) | 18.91 → 0.32 |
| `bf5b031018aa` | J2ME | 15 | 24.00 | 9.21 | -61.6% | -62.2% | -74.2 ~ -49.9 | 21.83 → 7.76 | 69(50+19) → 72(53+19) | 15.30 → 0.24 |
| `8238f5449347` | J2ME | 15 | 17.76 | 4.52 | -74.6% | -74.0% | -79.0 ~ -56.5 | 16.30 → 3.65 | 61(50+11) → 64(53+11) | 14.08 → 0.24 |
| 데모 | J2ME(데모) | 15 | 29.43 | 14.35 | -51.2% | -49.3% | -60.0 ~ -37.1 | 25.75 → 13.18 | 69(54+15) → 72(57+15) | 15.85 → 0.29 |
| `draw_j2me` | J2ME(픽스처) | 15 | 19.12 | 5.74 | -70.0% | -72.2% | -76.6 ~ -29.2 | 17.35 → 4.49 | 67(56+11) → 70(59+11) | 14.82 → 0.27 |
| `1065985081fc` | KTF · Java 메인 | 15 | 122.41 | 102.28 | -16.4% | -16.8% | -33.1 ~ +1.7 | 108.60 → 91.35 | 89(62+27) → 92(65+27) | 21.03 → 0.35 |
| `155972cac664` | KTF · Clet | 15 | 116.14 | 95.86 | -17.5% | -15.8% | -25.0 ~ -5.3 | 105.21 → 90.71 | 80(57+23) → 83(60+23) | 17.66 → 0.27 |
| `0606d43702e7` | LGT · Clet | 15 | 83.44 | 67.20 | -19.5% | -19.4% | -34.3 ~ -5.2 | 65.74 → 56.26 | 76(54+22) → 79(57+22) | 16.96 → 0.27 |
| `3cc7a9b4cb15` | LGT · Clet | 15 | 304.06 | 291.06 | -4.3% | -4.3% | -15.3 ~ -1.3 | 287.34 → 274.26 | 76(54+22) → 79(57+22) | 16.51 → 0.26 |
| `70d709c40e10` | LGT · Java 메인 | 15 | 102.80 | 72.80 | -29.2% | -27.3% | -42.8 ~ -21.7 | 86.81 → 67.96 | 125(77+48) → 125(77+48) | 27.76 → 0.42 |
| `5dc5d7091c01` | LGT · Java 메인 | 15 | 278.29 | 266.51 | -4.2% | -5.0% | -10.9 ~ +1.2 | 266.83 → 247.84 | 76(54+22) → 79(57+22) | 17.33 → 0.27 |

- 390실행 전부 PASS · 첫 페인트 없음 0 · load1 11 ~ 114. 조회 수는 표본마다 «전» 15회 · «후» 15회가 전부 같은 값이었다.
- **조회 한 번의 값이 0.22 ~ 0.25 ms → 3.3 ~ 4.1 µs** 다(조회 CPU ÷ 조회 수). 부팅마다 14 ~ 28 ms 이던 조회 몫이 0.24 ~ 0.42 ms 가 됐고, 첫 화면까지의 CPU 는 판마다 12 ~ 30 ms 줄었다 — 줄어든 값이 조회 몫과 맞는다.
- **5% 문턱**: 13표본 가운데 11이 −16 ~ −75% 다. LGT 두 판(`3cc7a9b4cb15` −4.3% · `5dc5d7091c01` −4.2% · 짝 비의 중앙값 −4.3% · −5.0%)은 문턱 언저리다 — 줄어든 절대값(13.0 · 11.8 ms)은 다른 판과 같고, 부팅이 270 ~ 300 ms 로 길어 비율이 작다(그 판들의 긴 몫은 0636 이 잰 jar 디렉터리 쪽이다). 착지 판정은 «좋아졌다» 다.
- **KTF · LGT 도 같은 조회를 지난다**(0627 이 재지 않고 남긴 주장): Java 메인 판이든 Clet 판이든 첫 화면 앞에 76 ~ 125회를 묻고, «전» 에 그 값이 17 ~ 28 ms 였다. Clet 판도 자원을 읽으려고 JVM 을 세우기 때문이다.
- **«후» 에 조회가 2 ~ 3회 는 까닭**: 조회되는 이름을 두 판에서 찍어 견줬다(`draw_j2me` · `976141a9525b` · `1065985081fc` 한 번씩). 는 것은 `java/io/DataInput` · `DataInputStream` · `FilterInputStream` 셋이고, 새 판의 `ZipFile.<init>` 이 jar 를 `DataInputStream.readFully` 로 읽으면서 끌려온다(§4). 그 클래스를 어차피 쓰는 판(`976141a9525b`)은 수가 같다. 그 밖의 이름은 두 판이 같다.
- 전 · 후의 조회 수가 같으므로(또는 +2 ~ +3) 이 PR 이 줄인 것은 «몇 번 묻는가» 가 아니라 «한 번 묻는 값» 이다. 0627 이 줄인 것이 앞의 것이었다.

```
fpperf: item=P3b metric=boot_cpu_ms_to_first_paint_native_976141a9525b unit=ms before=50.65 after=25.58 delta_pct=-49.5 verdict=improved
fpperf: item=P3b metric=runtime_proto_lookup_cpu_ms_native_976141a9525b unit=ms before=23.70 after=0.35 delta_pct=-98.5 verdict=improved
fpperf: item=P3b metric=boot_cpu_ms_to_first_paint_native_d1234e0ddb75 unit=ms before=61.31 after=37.28 delta_pct=-39.2 verdict=improved
fpperf: item=P3b metric=runtime_proto_lookup_cpu_ms_native_d1234e0ddb75 unit=ms before=21.69 after=0.34 delta_pct=-98.4 verdict=improved
fpperf: item=P3b metric=boot_cpu_ms_to_first_paint_native_835acd535a5f unit=ms before=35.59 after=17.26 delta_pct=-51.5 verdict=improved
fpperf: item=P3b metric=runtime_proto_lookup_cpu_ms_native_835acd535a5f unit=ms before=18.91 after=0.32 delta_pct=-98.3 verdict=improved
fpperf: item=P3b metric=boot_cpu_ms_to_first_paint_native_bf5b031018aa unit=ms before=24.00 after=9.21 delta_pct=-61.6 verdict=improved
fpperf: item=P3b metric=runtime_proto_lookup_cpu_ms_native_bf5b031018aa unit=ms before=15.30 after=0.24 delta_pct=-98.4 verdict=improved
fpperf: item=P3b metric=boot_cpu_ms_to_first_paint_native_8238f5449347 unit=ms before=17.76 after=4.52 delta_pct=-74.6 verdict=improved
fpperf: item=P3b metric=runtime_proto_lookup_cpu_ms_native_8238f5449347 unit=ms before=14.08 after=0.24 delta_pct=-98.3 verdict=improved
fpperf: item=P3b metric=boot_cpu_ms_to_first_paint_native_demo unit=ms before=29.43 after=14.35 delta_pct=-51.2 verdict=improved
fpperf: item=P3b metric=runtime_proto_lookup_cpu_ms_native_demo unit=ms before=15.85 after=0.29 delta_pct=-98.2 verdict=improved
fpperf: item=P3b metric=boot_cpu_ms_to_first_paint_native_draw_j2me unit=ms before=19.12 after=5.74 delta_pct=-70.0 verdict=improved
fpperf: item=P3b metric=runtime_proto_lookup_cpu_ms_native_draw_j2me unit=ms before=14.82 after=0.27 delta_pct=-98.2 verdict=improved
fpperf: item=P3b metric=boot_cpu_ms_to_first_paint_native_1065985081fc unit=ms before=122.41 after=102.28 delta_pct=-16.4 verdict=improved
fpperf: item=P3b metric=runtime_proto_lookup_cpu_ms_native_1065985081fc unit=ms before=21.03 after=0.35 delta_pct=-98.3 verdict=improved
fpperf: item=P3b metric=boot_cpu_ms_to_first_paint_native_155972cac664 unit=ms before=116.14 after=95.86 delta_pct=-17.5 verdict=improved
fpperf: item=P3b metric=runtime_proto_lookup_cpu_ms_native_155972cac664 unit=ms before=17.66 after=0.27 delta_pct=-98.5 verdict=improved
fpperf: item=P3b metric=boot_cpu_ms_to_first_paint_native_0606d43702e7 unit=ms before=83.44 after=67.20 delta_pct=-19.5 verdict=improved
fpperf: item=P3b metric=runtime_proto_lookup_cpu_ms_native_0606d43702e7 unit=ms before=16.96 after=0.27 delta_pct=-98.4 verdict=improved
fpperf: item=P3b metric=boot_cpu_ms_to_first_paint_native_3cc7a9b4cb15 unit=ms before=304.06 after=291.06 delta_pct=-4.3 verdict=no-change
fpperf: item=P3b metric=runtime_proto_lookup_cpu_ms_native_3cc7a9b4cb15 unit=ms before=16.51 after=0.26 delta_pct=-98.4 verdict=improved
fpperf: item=P3b metric=boot_cpu_ms_to_first_paint_native_70d709c40e10 unit=ms before=102.80 after=72.80 delta_pct=-29.2 verdict=improved
fpperf: item=P3b metric=runtime_proto_lookup_cpu_ms_native_70d709c40e10 unit=ms before=27.76 after=0.42 delta_pct=-98.5 verdict=improved
fpperf: item=P3b metric=boot_cpu_ms_to_first_paint_native_5dc5d7091c01 unit=ms before=278.29 after=266.51 delta_pct=-4.2 verdict=no-change
fpperf: item=P3b metric=runtime_proto_lookup_cpu_ms_native_5dc5d7091c01 unit=ms before=17.33 after=0.27 delta_pct=-98.4 verdict=improved
```

### 4. 가드 — `hardening.rs` 가 겨누는 자리는 새 판에 그대로 있다

`cargo test -p wie-jvm-support --lib`: `hardening::tests` 4 · `hardening::reader_read_tests` 5 가 전과 같은 개수로 통과한다(`every_guard_is_actually_applied` 포함 — 클래스 여덟에 가드 16개가 붙는 수를 센다). 크레이트 전체는 31 → 32(더한 시험 1 · §7).

가드가 겨누는 메서드와, 갈아 끼운 본문이 읽는 필드를 두 판의 프로토에서 직접 뽑아 견줬다(런타임 클래스 271개의 이름 · 디스크립터 · 접근 플래그를 스크래치 시험으로 찍었다 — 0.5.1 3,159줄 · 0.7.1 3,160줄).

| 가드 | 클래스 · 메서드 · 디스크립터 | 0.5.1 | 0.7.1 |
|---|---|---|---|
| null 이면 NPE | `System.arraycopy(Object, int, Object, int, int)` | 있다 | 있다 |
| null 이면 NPE | `ByteArrayInputStream.<init>(byte[])` | 있다 | 있다 |
| null 이면 NPE | `StringBuffer.append(char[], int, int)` | 있다 | 있다 |
| null 이면 NPE ×6 | `String.<init>` — `([C)V` · `([CII)V` · `([B)V` · `([BII)V` · `([BLjava/lang/String;)V` · `([BIILjava/lang/String;)V` | 여섯 다 | 여섯 다 |
| 본문 교체 | `InputStreamReader.read(char[], int, int)` | 있다 | 있다 |
| US-ASCII → UTF-8 | `InputStreamReader.<init>(InputStream, String)` | 있다 | 있다 |
| null 시간대 = 기본 | `Calendar.getInstance(TimeZone)` | 있다 | 있다 |
| jar 되묻기 | `Class.getResourceAsStream(String)` | 있다 | 있다(본문이 달라졌다 — §2 ⑵) |
| 디렉터리 한 번 읽기 ×3 | `ZipFile.<init>(File)` · `getEntry(String)` · `getInputStream(ZipEntry)` | 셋 다 | 셋 다 |
| (읽는 필드) | `InputStreamReader` 의 `charset` · `in` · `writeBuf` · `writeBufSize` · `readBuf` · `readBufSize` · `endOfInput` · `ZipFile.zipData` | 여덟 다 | 여덟 다 |

- `ZipFile` 의 `getEntry` · `getInputStream` 본문은 두 판이 같다(우리 감싸개가 «핀의 본문에서 디렉터리 읽기만 뺀 것» 이라는 전제가 선다). `<init>` 만 바뀌었다 — 파일을 `read` 한 번이 아니라 `DataInputStream.readFully` 로 다 읽고 닫는다.
- **271개 클래스의 표면에서 두 판이 다른 줄은 셋**이다: `Class.getResource(String)` 이 생겼고, `JarURLConnection.getJarFile()` 과 `URLStreamHandler.openConnection(URL)` 이 abstract 가 됐다. 이름 · 디스크립터가 사라지거나 바뀐 것은 0 이다. 본문의 변화는 이 대조가 보지 못한다 — §5 · §6 의 실행이 그 몫이다.

### 5. 자원 이름 — 같은 답을 낸다

시험 `class_resources_resolve_from_the_root_then_the_package`(`wie-jvm-support/src/lib.rs`): 뿌리의 `root.txt` · 패키지 밑의 `java/lang/pkg.txt` · 양쪽에 다 있는 `both.txt` 를 담은 jar 를 지어 `String.class.getResourceAsStream` 에 이름 아홉을 묻는다.

| 이름 | 답 |
|---|---|
| `root.txt` · `/root.txt` | 뿌리의 것 |
| `pkg.txt` · `java/lang/pkg.txt` · `/java/lang/pkg.txt` | 패키지 밑의 것 |
| `both.txt` · `/both.txt` | **뿌리의 것**(패키지 밑에도 있지만) |
| `/pkg.txt` · `none.txt` | `null` |

- **같은 시험을 옛 핀에 그대로 넣어 돌렸다**(밑의 스크래치 트리 · 0.5.1): 통과. 새 핀: 통과. 아홉 이름의 답이 같다.
- `a_resource_is_read_once_and_from_its_own_games_jar` 에 한 줄 — `read_resource("/a.png")` 가 `a.png` 와 같은 바이트를 낸다(옛 핀에서도 통과).
- 개악으로 확인(새 핀 · `cargo test -p wie-jvm-support --lib`): `root` 속성을 빼면 표 시험이 red(`both.txt` 가 패키지 밑의 것으로 — `left: "package's"` · `right: "root's"`) · `read_resource` 의 `/` 떼기를 빼면 그 시험이 red · 되돌리면 32 passed.
- **잠그지 못한 것**: `hardening` 의 시스템 적재기 되묻기에서 `/` 떼기를 빼도 32 passed 다. 그 걸음은 클래스 자신의 적재기가 못 찾았는데 시스템 적재기는 찾는 경우에만 답을 바꾸고, 시험의 클래스는 두 적재기가 같다. KTF 의 `KtfClassLoader` 가 적재한 클래스에서만 갈린다 — 시험 안에서 그 적재기를 세우는 길이 없어 두었다.

### 6. 검증

- **게이트 5종**(마지막 트리): `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` · `RUST_MIN_STACK=4194304 cargo test --all` · `cargo +beta clippy --all -- -D warnings` 전부 rc=0. 시험 78묶음 · 1,112 통과 · 실패 0 · 무시 1(원래 있던 `interpreter_cost_per_instruction`).
- **러너 블록**(`AGENTS.md` · debug): 여섯 줄을 기본 엔진과 `WIE_AOT=off` 로 한 번씩 — 12 / 12 PASS · rc=0(`keydraw_ktf` 27 / 27 키 · paints 80 · `keydraw_lgt` 27 / 27 · paints 55 — 두 엔진이 같은 수).
- **`cargo audit`**: 취약점 0 · 허용된 경고 1(`ttf-parser` unmaintained — 원래 있던 것). 새 간접 의존은 `jvm-class-proto-macros`(proc-macro) 하나다.
- **wasm**(`npm run build:wasm` · `wasm-opt -Oz` 뒤 `web/src/wasm/wie_web_bg.wasm`): 전(`origin/main` 의 깨끗한 사본 · 같은 스크립트) 12,681,158 B → 후 **12,537,337 B**(−143,821 · −1.13%). 글루 `wie_web.js` 는 두 쪽 다 41,832 B 이고 다른 것은 클로저 심볼 이름에 박힌 크레이트 해시뿐이다.
- **엔진 계약**: `node scripts/check-engine-contract.mjs` 144 pass · 0 violation(이 트리로 지은 wasm) · `node scripts/contract-roundtrip.mjs` 80 pass · 0 fail · rc=0(J2ME 픽스처를 브라우저에서 부팅해 키를 넣고 그리는 시나리오 포함).
- **`scripts/smoke_gate.sh` 전수**(`WIE_AOT=off` · 이 브랜치의 release 바이너리): 294판 **294 PASS · 0 FAIL** · 퇴행 0 — KTF 190 / 190(반씩 두 갈래 · 각 95 / 95 `rc=0`) · LGT 54 / 54 `rc=0` · SKT 50 / 50 `rc=0`(`working/j2me` 는 비어 있다). 다시 돌린 판 0. long 임대 2건(KTF 1,394 s · LGT ‖ SKT 763 s · 2개 동시 — 짝 측정 1개와 합쳐 3 이하). «전» 과 견줄 FAIL 이 없어 밑의 바이너리로는 돌리지 않았다.
- **smoke 카탈로그 밖의 지원 현황 행**: smoke 기준선이 이름으로 덮는 지원 현황 행은 429 가운데 263 이다. 남은 **166행**(KTF 97 · LGT 35 · SKT 34)을 smoke 와 같은 실행(`wie_validate --timeout 15` · `WIE_AOT=off` · 같은 release 바이너리 · 2개 동시 · long 임대 1건 1,254 s · load1 82)으로 돌렸다 — **164 PASS(전부 첫 시도) · 2 FAIL**. FAIL 둘(`60bd6cbc5936` · `dab2d537f3ef`)은 `compat.json` 이 이미 `not-yet`(부팅 `no`)로 적은 그 두 행이고, 밑의 바이너리로도 같은 줄(`ZipException: invalid Zip archive: Could not find EOCD`)로 실패한다. ⇒ **`compat.json` 이 부팅 `ok` 로 적은 427행 전부가 새 판에서 부팅하고 그린다 · 부팅 · 그림 판정이 달라진 행 0.**
- **플레이 중 속도**(`scripts/perf-watch.sh compare` · 밑 ↔ 이 브랜치 · 두 축): 네이티브 7표본 전부 `ok`(느려짐 중앙값 −0.4 ~ −0.1%) · 브라우저 8표본 가운데 6 `ok` · **`976141a9525b` 퇴행(짝 재측에서도 경보) · `bf5b031018aa` 1차 경보 뒤 짝 재측 noisy** — 아래 §6-1.

### 6-1. ★브라우저에서 두 판의 프레임 수가 줄었다 — 원인 미규명

`perf-watch` 의 브라우저 축(headless Chromium · 키 없이 30초 동안의 paints · «전» 과 «후» wasm 을 같은 순간에):

| 표본 | 회 1 ~ 3(전 → 후) | 짝 재측 4 ~ 6(전 → 후) | 도구 판정 |
|---|---|---|---|
| `976141a9525b`(SKT) | 613 → 540 · 613 → 540 · 614 → 540 | 614 → 539 · 612 → 540 · 611 → 541 | **퇴행**(느려짐 13.5%) |
| `bf5b031018aa`(J2ME) | 445 → 398 · 450 → 398 · 443 → 398 | 447 → 399 · **400 → 450** · 448 → 399 | 경보 → noisy(다섯 번은 −11%, 한 번은 두 쪽이 뒤바뀜) |
| 나머지 6(`835acd535a5f` · `d1234e0ddb75` · KTF 2 · LGT 2) | −1.0 ~ +0.2% | — | ok |

그것이 무엇이 **아닌지** 는 쟀다:

- **Java 실행 비용이 아니다.** 같은 두 판을 네이티브로 30초 나란히 돌리면 paints 가 같고(1,361 ↔ 1,359 · 1,297 ↔ 1,299) 프로세스 CPU ÷ paints 도 같다(2회씩 · −4.1 ~ +2.1%). 엔진의 pacing 계수(`--pacing`)도 같다 — `sleep` 은 두 핀 다 20 ms 짜리가 같은 횟수, GC 는 23 ↔ 23 · 25 ↔ 25회.
- **wasm 최적화 수준이 아니다.** `[profile.featurephone]` 이 `rustjava-runtime` 을 `opt-level = "s"` 로 짓는 것을 의심해 그 줄만 뺀 wasm(13,972,529 B · 스크래치)으로 바꿔 3회 돌렸다: 610 → 539 · 612 → 540 · 612 → 540 · 448 → 401 · 449 → 399 · 448 → 399 — **값이 그대로다.** 코드 생성이 달라져도 같은 수가 나온다는 것은 처리량이 아니라 박자가 정해 주는 수라는 뜻이다.
- **굶은 틱이 아니다.** 틱 p99 는 두 쪽 다 13 ~ 15 ms 다.
- **`sleep` 으로 박자를 잡는 길이 아니다.** `wie-j2me/tests/test_pacing.rs`(1 ms 씩 걷는 시계)의 수는 두 핀이 같다(ticks 720 · yields 400 · sleeps 200 · sleep 37 ms).

읽히는 것: 수가 «60 Hz 틱 몇 개에 한 프레임» 꼴로 양자화돼 있다 — `976141a9525b` 는 3틱(612)에서 3.33틱(540)으로, `bf5b031018aa` 는 4틱(450)에서 4.5틱(400)으로. 프레임마다 약 7 ms 가 더 들어 두세 프레임에 한 번 다음 틱으로 넘어가는 꼴이다. `bf5b031018aa` 는 두 박자가 두 빌드 모두에서 나온다(회 5). 네이티브 호스트는 틱 사이를 기다리지 않아 이것이 보이지 않는다. `976141a9525b` 는 화면 갱신 stub(`XDisplay.refresh`)을 부르며 도는 판이고 그 호출 수가 새 핀에서 네이티브 30초에 2.2배(222만 → 482만)다 — 새 판의 해석기가 그 고리를 더 빨리 돈다. 브라우저의 틱 예산 안에서 그 차이가 박자를 어떻게 옮기는지는 **재지 못했다.**

- **판정**: 이용자가 쓰는 호스트에서 일부 판이 초당 20.4 → 18 프레임으로 준다면 이 캠페인이 고치려는 것과 반대다. 원인(틱 예산과 `yield` 의 상호작용인지 · 새 판의 다른 무엇인지)과 범위(브라우저 표본 Java 4판 가운데 2판 — 코퍼스에서는 얼마인지)를 모른 채 착지시킬 수 없다. **착지 보류.**
- 다음 걸음(이 회차가 못 한 것): 브라우저 호스트에서 한 프레임이 지나는 틱 수와 틱이 끝나는 까닭(예산 · 전부 대기)을 두 wasm 으로 찍어 견준다 — `perf-watch` 의 브라우저 하네스에 틱별 계수를 얹으면 된다. 재료는 `pw/a` · `pw/b`(두 빌드) · `pw/out/perf.md`(도구의 보고) · `pw/out-c/`(최적화 대조)에 있다.

```
fpperf: item=P3b metric=browser_paints_30s_976141a9525b unit=paints before=613 after=540 delta_pct=-11.9 verdict=blocked
fpperf: item=P3b metric=browser_paints_30s_bf5b031018aa unit=paints before=447 after=399 delta_pct=-10.7 verdict=blocked
```

### 7. 시험

- 더한 것 1 · 고친 것 1: `class_resources_resolve_from_the_root_then_the_package`(§5) · `a_resource_is_read_once_and_from_its_own_games_jar` 에 단언 한 줄. 지운 것 0.
- 기존 시험은 타입 주석 말고 고친 것이 없다(시험 코드의 주석 12자리 · `let` 나누기 2).

### 8. 정한 것(티켓이 침묵한 자리)

- **0.7.0 이 아니라 0.7.1.** §1.
- **`root` 를 모든 통신사에.** §2 ⑵. upstream 의 «SKT 만» 을 따르면 포크의 감싸개와 합쳐 KTF · LGT · J2ME 가 «패키지 먼저» 가 되고 답이 바뀔 수 있다. 이 회차의 기준은 «같은 답» 이다.
- **`user.timezone` 을 넣지 않았다.** 넣지 않으면 기본 시간대는 전과 같은 GMT 다.
- **`docs/player-updates/` 항목을 쓰지 않았다.** 착지 보류라 쓸 것이 없다. 착지하게 되더라도, 줄어든 것은 첫 화면 앞의 엔진 CPU 12 ~ 30 ms(네이티브)다. 브라우저에서 서너 배라 해도 0.1초에 못 미치고, 그 앞에 wasm 을 받고 컴파일하는 시간이 있다 — 이용자가 «빨라졌다» 고 알아볼 크기가 아니라고 봤다. 0627(같은 구간 −7 ~ −24%)도 쓰지 않았다. 브라우저 값을 재서 달리 나오면 그때 쓴다.
- **지원 현황(`compat.json`)을 다시 만들지 않았다.** census 전수는 probe 축만 약 2.4시간(429판 × 60초 ÷ 3)이고 오래 하기 축(600초)까지는 스무 시간이 넘는다 — long 칸 둘을 다른 레인과 나눠 쓰는 이 회차(240분)에 들지 않는다. 0584(지난 핀 회차)도 같은 까닭으로 다시 만들지 않았다. 대신 지원 현황 429행 전부의 부팅 + 그림을 새 바이너리로 돌렸고(§6 — 달라진 행 0) `compat.json` 의 행은 고치지 않았다. 입력 · 오래 하기 · 소리 축은 이 회차가 보지 못했다 — 착지 뒤 첫 주간 퇴행 감시(일요일 05:00 · `origin/main` 전수 · `compat.json` 대비 내려간 행만 보고)가 첫 전수다. **티켓 5항의 «지원 현황을 다시 만든다» 는 채우지 못한 조항이다.**
- **smoke 는 release 바이너리로 돌렸다.** 0627 은 debug 로 돌려 굶은 호스트에서 KTF 다섯 판이 15초 안에 첫 프레임에 못 닿았다(그 회차가 release 로 다시 확인했다). 스크립트의 `BIN` 을 바꿨을 뿐 판정 규칙은 같다.

### 9. 알아 둘 것 · 남기는 것

- ★**이 PR 은 draft 다 — §6-1 의 원인이 밝혀지기 전에는 착지시키지 않는다.** 부팅 쪽 이득(§3)은 실재하고 크지만 브라우저의 프레임 박자가 준 판이 있다.
- **upstream 병합 회차가 정할 것 둘**: ⑴ `rustjava.class.resource.mode` 를 SKT 만 `root` 로 둘지(upstream) 모든 통신사에 둘지(지금) — 포크의 `resource_from_midlet_jar` 를 남길지와 한 묶음이다. ⑵ `user.timezone` = `KST`(upstream #1730) — 지금은 GMT 다.
- 0627 §6-2 의 `ZipFile` 중앙 디렉터리 재독은 0.7.1 에서도 그대로이고, 우리 감싸개(0636)가 계속 덮는다.
- `java.class.path` 에 `rt.rustjar` 를 넣지 않는 포크 변경(0627)은 그대로 뒀다. 새 판에서는 빗나간 조회 한 번이 이진 탐색 한 번이라 값이 거의 없지만, 되돌릴 이유도 없다.
- 브라우저의 첫 화면 시간은 재지 않았다. 0627 의 브라우저 표(조회 50 ~ 77 ms · «JVM 초기화» 61 ~ 66 ms 의 대부분이 조회)로 보면 네이티브보다 절대값이 크다 — 주간 속도 감시와 다음 부팅 측정 회차가 본다.
- 계측 «후» 바이너리와 smoke 의 release 바이너리는 주석 넷과 `rustfmt` 줄바꿈 둘을 고치기 전의 트리로 지었다(코드는 같다).
- 게임 파일명 유입: BOUNDED 62회 / 31쌍 · 판단 필요 7회 / 5쌍(SUFFIX-ATTACHED) — `node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더하거나 고친 45파일. **이 브랜치가 더한 줄에서 온 것은 0 이다**: 도구는 고친 파일을 통째로 읽고, 세인 것은 타입 주석을 단 파일들(`wie-lgt/src/runtime/java/jvm_support.rs` 42회 등)에 원래 있던 주석의 판 이름이다. 더한 코드 줄 가운데 ASCII 가 아닌 글자가 든 것은 다섯이고 전부 문장 부호(— · →)다. 판단 필요 5쌍도 그 원래 주석의 «더 긴 다른 제목»(끝에 숫자 · 낱말이 붙은 판) 둘이 짧은 이름에 걸린 것이다.

<!-- corpus-name-inflow v1 subjects=45 tree=647017994744a246 B=62/31 P=1/1 S=7/5 -->
