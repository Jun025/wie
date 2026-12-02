## [2026-12-03] LGT · KTF 부팅의 두 갈래 — 호스트 코드가 jar 자원을 클래스 적재기 없이 jar 에서 바로 읽고(A), 표에 없는 판은 적재 때 jar · 본체 바이너리의 MD5 를 뜨지 않는다(B) (wie-fpperf-p2b-host-direct-jar-resource-read-and-md5-length-gate)

**무엇을**: 0636(P2)이 재고 넘긴 두 자리를 각각 «먼저 재고 5% 를 넘을 때만 고친다» 로 다뤘고, 둘 다 넘어서 둘 다 고쳤다. **A** — 게임이 `MC_knlGetResourceID` · `MC_knlGetResource` · `Image.createImage(이름)` 으로 jar 의 파일 하나를 달라고 하면, 엔진의 호스트 코드가 그 한 항목을 얻으려고 시스템 클래스 적재기에 물었다(적재기는 인터프리터 안에서 `URL` 과 `JarURLConnection` 을 찾을 때 한 번 · 열 때 한 번 짓고, 푼 바이트는 Java `read` 호출을 지나 돌아온다). 이제 호스트 세 자리가 jar 의 그 항목을 바로 푼다. **B** — 적재할 때 «따로 손보는 판» 의 표를 찾으려고 모든 판의 jar 와 본체 바이너리의 MD5 를 떴다. 표의 행마다 그 파일의 길이를 같이 두고, 길이가 어느 행과도 다른 파일은 해시하지 않는다.

**왜**: 캠페인 fpperf-2026-12. 0636 §6-1 · §6-4 의 후속 제안 둘(`2026-12-02-fpperf-p2-lgt-boot-zip-directory-once-binary-mod-direct#p0` · `#p1`)이 채택됐고, 적정성 검토가 둘 다 «줄여서» 로 판정했다 — A 는 «게스트가 보는 `ClassLoader.getResourceAsStream` 본문을 바꾸지 말고 호스트 쪽만», B 는 «장부 TSV · 잠금 시험은 건드리지 말고 엔진 표 안에서만». 이 회차는 그 두 계약대로다.

**사용자 영향**: LGT · KTF 게임을 고른 뒤 첫 화면이 더 빨리 뜬다. A — 브라우저 아홉 표본 가운데 일곱이 −6.7 ~ −36.3%(나머지 둘은 짝 비의 폭 안 · §4), 네이티브로 잰 LGT 지원 78판 전부의 중앙값 −20.7%(60판이 −5% 이상 · §4). B — 브라우저 아홉 표본 가운데 넷이 −5.2 ~ −11.8%(나머지 다섯은 −1.1 ~ −4.5% · §5). 그 밖의 동작은 같다: 어떤 이름이 어떤 바이트로 읽히는지는 코퍼스의 jar 467개 · 이름 228,348개에서 종전 길과 같았고(§3), 표의 조정이 걸리는 판과 걸리는 내용은 장부의 꾸러미 39개 전부에서 «전» 과 같았다(§6). 판이 도는 모습이 달라지지 않아 `docs/player-updates/` 항목은 쓰지 않았다.

### 0. 대전제 — 먼저 찾아본 것

- 밑은 `origin/main` `f9f853a9f`(RustJava 핀 0.7.1 — 0651 · 0663 착지 뒤). 0636 이 A · B 의 몫을 잰 밑은 핀 0.5.1 이었다. 새 핀에서 부팅의 나머지(런타임 프로토 조회)가 크게 줄어, 같은 자리의 «몫» 은 0636 의 값보다 커졌다 — 그래서 «전» 값은 전부 이 밑에서 다시 쟀다.
- A 의 자리는 0639(A1d)가 «같은 이름을 다시 읽을 때» 를 닫았고(이름 → 바이트 보관) «처음 읽는 한 번» 이 남아 있었다. B 의 자리는 0629(P4)가 jar MD5 를 적재 1회 4 ~ 5번 → 1번으로 줄였고 그 한 번이 남아 있었다. «남은 것 없음» 으로 닫은 회차는 없다.
- 같은 줄을 고치는 열린 PR 은 없다(`gh pr list` — 이 회차 시작 때 0건).

### 1. 지표와 재는 법

- **`boot_cpu_ms_to_first_paint`(네이티브)** — 에뮬레이터 스레드의 CPU ms: 생성자(바깥 zip 풀기 · 판별 · `from_archive`) + 첫 페인트가 난 태스크 poll 이 끝날 때까지 «태스크를 poll 하는 동안» 의 시간. `wie_validate` release · `WIE_AOT=off`(제품 엔진은 해석기다). 0636 §1 의 정의 그대로다(KTF 두 표본도 이 정의로 쟀다 — 0649 는 틱 안 전체를 셌으므로 값을 나란히 놓지 않는다).
- **`boot_engine_ms_to_first_paint` · `boot_ticks_to_first_paint`(브라우저)** — 0622 의 정의 그대로: 생성자 안 + 첫 페인트가 난 틱이 끝날 때까지의 `tick()` 안 시간(`performance.now()`). 계측 wasm 세 벌(밑 · 밑+A · 밑+B)을 headless Chromium 셋에서 같은 판 · 같은 순간에 띄운다.
- **단계** — 0636 의 계측을 이 밑에 맞춰 다시 쓴 계측 빌드(`game_lab/fpperf-p2b/instr.py` · repo 에는 넣지 않았다). 이 회차가 더한 표식은 다섯: 호스트가 부르는 자원 읽기 네 자리(LGT `get_resource_size` · `read_resource` · KTF `resource` · `JvmSupport::read_resource` — 함수 전체) · 게스트가 부르는 `Class.getResourceAsStream`(hardening 의 본문 전체) · jar MD5 · 본체 바이너리 MD5. 표식은 «전» · «후» 가 같다.
- **표본** — LGT 넷은 0636 의 것(`0606d43702e7` · `3cc7a9b4cb15` clet / `5d0ba9495592` · `735a579d82ac` aot-java), KTF 다섯은 0649 의 것(`5028b8a5d19f` · `135d1291501f` · `3b82763edba8` · `1065985081fc` · `155972cac664`). 고른 표본이 결과를 고르지 않게 LGT 지원 78판 전부도 쟀다.
- 실행은 한 번에 하나씩, long 임대 안에서, «전» 과 «후» 를 판마다 연달아(순서는 회마다 뒤집는다). 10코어 호스트 · 다른 레인의 스윕이 같이 돌아 load1 이 높았다(네이티브 106 ~ 175 · 브라우저 21 ~ 101) — 판정은 짝 비와 단계 값에 둔다.

### 2. A — 먼저 잰 것: 자원 읽기의 몫을 «호스트가 부른 것 / 게스트가 부른 것» 으로

**표식으로 잰 값**(네이티브 CPU ms · 중앙값 · n = 15 · 밑):

| 표본 | 부팅 합 | 호스트가 부른 자원 읽기 | 그 몫 | 게스트가 부른 `Class.getResourceAsStream` | 그 몫 |
|---|---|---|---|---|---|
| `0606d43702e7`(LGT clet) | 26.0 | 7.1 — `get_resource_size` 4.3 + `read_resource` 2.9 | 27.5% | 0 | 0 |
| `3cc7a9b4cb15`(LGT clet) | 308.4 | 102.2 — 62.5 + 39.8 | 33.2% | 0 | 0 |
| `5d0ba9495592`(LGT aot-java) | 97.1 | 0 | 0 | 5.9 | 6.1% |
| `735a579d82ac`(LGT aot-java) | 216.4 | 62.4 — `Image.createImage(이름)` → `JvmSupport::read_resource` | 28.8% | 7.8 | 3.6% |
| `1065985081fc`(KTF) | 82.6 | 43.8 — `JvmSupport::read_resource` | 53.0% | 0 | 0 |
| `155972cac664`(KTF) | 67.2 | 32.7 — `KtfWIPICContext::resource` | 48.7% | 0 | 0 |

**표본 프로파일로 잰 값**(`sample` 1 ms · 판당 1회 · 에뮬레이터 스레드의 깨어 있는 표본 · 0636 의 도구):

| 표본 | 깨어 있는 표본 | `ClassLoader.getResourceAsStream` 아래 | 호스트가 부른 것 | 게스트가 부른 것 |
|---|---|---|---|---|
| `3cc7a9b4cb15` | 290 | 74(25.5%) | **74** — `get_resource_size` 42 + `read_resource` 32 | 0 |
| `735a579d82ac` | 629 | 244(38.8%) | **232** — `JvmSupport::read_resource` | 12(1.9%) |
| `5d0ba9495592` | 229 | 2(0.9%) | 0 | 2 |
| `1065985081fc` | 162 | 39(24.1%) | **39** — `JvmSupport::read_resource` | 0 |
| `155972cac664` | 90 | 18(20.0%) | **18** — `KtfWIPICContext::resource` | 0 |

- `0606d43702e7` 는 부팅이 26 ms 뿐이라 표본기가 깨어 있는 표본을 잡지 못했다 — 표식 값으로만 읽는다.
- 두 표의 값이 다른 것은 재는 것이 달라서다: 표식은 호스트 함수 «전체»(적재기 호출 + 끝까지 읽기 + 수거)이고, 프로파일의 둘째 열은 그 가운데 적재기 호출 아래만이다.
- **판정**: 호스트 몫이 여섯 표본 가운데 다섯에서 5% 를 넘는다(20 ~ 53%) → 고친다. KTF 두 표본도 넘으므로 KTF 의 같은 자리도 범위에 넣는다(권고 계약 1항).
- 새 핀의 `URLClassLoader.findResource` 는 0.5.1 과 같은 길이다: 이름을 URL 로 인코딩해 `jar:file:…!/…` 문자열로 `URL` 을 짓고 → `openConnection`(`JarURLConnection`) → `getJarEntry` 로 있는지 보고, `getResourceAsStream` 이 그 URL 에 `openStream` 을 불러 연결을 한 번 더 짓는다. clet 은 그 길을 자원 하나에 두 번 탔다 — `MC_knlGetResourceID` 가 크기만 알려고 스트림을 열어(= 항목을 통째로 풀어) `available()` 을 묻고 버린 뒤 `MC_knlGetResource` 가 다시 연다.

### 3. A — 처방과 동등성

**처방** — `System::jar_resource(이름)` · `jar_resource_size(이름)`(`wie-backend/src/system.rs`): 클래스 경로가 가리키는 jar 의 목록(`ZipDirectory` — 0636)을 인스턴스당 한 번 읽어 두고, 꾸러미에 실려 온 그 파일의 바이트 위에서 항목 하나를 바로 푼다(jar 사본을 따로 쥐지 않는다). jar 의 이름은 `JvmSupport::new_jvm` 이 클래스 경로를 지을 때 `System` 에 적는다. 호스트 세 자리가 그것을 부른다:

- `JvmSupport::read_resource`(`wie-jvm-support/src/lib.rs`) — 처음 읽는 길만 바뀐다. 0639 의 보관(이름 → 바이트)은 그대로다. `Image.createImage(이름)` 이 지나는 길이라 SKT · J2ME 도 같이 지난다.
- LGT `get_resource_size` — 목록에 적힌 길이를 답한다(아무것도 풀지 않는다) · `read_resource` — 항목을 한 번 푼다(`wie-lgt/src/runtime/wipi_c/context.rs`). jar 에 없는 이름은 종전처럼 수거 한 번 뒤 파일시스템으로 넘어간다.
- KTF `resource`(`wie-ktf/src/runtime/wipi_c/context.rs`) — 읽기만 바뀐다. 읽은 뒤의 `collect_garbage` 와 이름 → 바이트 보관은 그대로다(§7-2).

**«적재기에 묻는다» 로 남긴 경우** — `jar_resource` 가 `None` 을 답하면 호스트는 종전의 길(시스템 클래스 적재기의 `getResourceAsStream`)을 그대로 탄다: 클래스 경로에 jar 가 없을 때 · 저장소에 jar 와 같은 이름의 파일이 생겨 클래스 경로가 여는 것이 그 파일일 때(0649 가 지킨 것과 같은 경우) · jar 가 zip 이 아닐 때 · 항목의 데이터가 풀리지 않을 때(적재기가 종전의 예외를 낸다).

**게스트가 보는 Java 표면은 그대로다** — `Class.getResourceAsStream` · `ClassLoader.getResourceAsStream` · `getResource` 의 본문과 hardening 의 가드는 건드리지 않았다(`hardening::tests` 9개 그대로 · `every_guard_is_actually_applied` 불변 · `class_resources_resolve_from_the_root_then_the_package` 통과).

**동등성 — 코퍼스**(스크래치 시험 · 커밋하지 않았다 · `game_lab/fpperf-p2b/scratch_p2b_equiv.rs`): `game_lab/working` · `broken` 의 파일 464개에서 꺼낸 jar 467개를 그 이름으로 올려, jar 의 모든 항목 이름 + 없는 이름 셋(빈 이름 포함) + 첫 항목의 변형 다섯(`/` 로 시작 · `./` 로 시작 · `/` 로 끝 · 대문자 · 역슬래시)을 새 길(`jar_resource` · `jar_resource_size`)과 종전 길(적재기의 `getResourceAsStream` → `available()` → 끝까지 읽기)에 각각 물었다.

| 파일 | jar | zip 아닌 jar | 물은 이름 | 둘 다 «있다» | 둘 다 «없다» | 견준 바이트 | 적재기가 예외 | 어긋난 것 |
|---|---|---|---|---|---|---|---|---|
| 464 | 467 | 2(새 길은 «적재기에 묻는다») | 228,348 | 225,025(바이트 · 길이 · `available()` 전부 같음) | 3,323 | 747.7 MB | 0 | **0** |

**시험**(커밋):
- `a_jar_entry_is_read_from_the_shipped_jar_or_left_to_the_loader`(`wie-backend/tests/test_jar_resource.rs`) — 있다 · 없다 · 길이 · `/` 로 시작하는 이름(그렇게 저장된 항목이 있어도 «없다») · jar 이름 없음 · zip 아님 · 풀리지 않는 항목 · 저장소의 파일이 가릴 때.
- `a_jar_entry_read_directly_is_what_the_class_loader_reads`(`wie-jvm-support`) — 한 jar 의 이름 20개(URL 이 이스케이프해야 하는 글자 · 한글 · `./` · `..` · `%2E` · 역슬래시 · `!/` 포함)에서 새 길 = 적재기의 답. `read_resource` 가 적재기를 거치지 않는지도 본다(JVM 의 클래스 경로에 없는 jar 를 읽는다).
- `a_resource_is_read_from_the_jar_without_the_class_loader`(LGT · KTF 각 1) — JVM 의 클래스 경로에 jar 가 없어 적재기는 아무것도 못 찾는 자리에서 두 호출이 답한다. LGT 는 «풀리지 않는 항목도 길이는 답한다» 로 «크기를 물을 때 풀지 않는다» 를 같이 잠근다.
- `test_resource_reach`(KTF · LGT — 게스트가 실제로 `MC_knlGetResourceID` · `MC_knlGetResource` 를 부르는 픽스처) 통과.

### 4. A — «전/후»

**네이티브 여섯 표본**(밑 → 밑+A · CPU ms · 짝 15개 · load1 106 ~ 175):

| 표본 | 전 | 후 | 중앙값의 비 | 짝 비의 중앙값 | 짝 비의 폭 | 호스트 자원 읽기 전 → 후 |
|---|---|---|---|---|---|---|
| `0606d43702e7` | 25.96 | 17.87 | −31.2% | −31.4% | −42.1 ~ −2.6 | 7.1 → 0.1 |
| `3cc7a9b4cb15` | 308.37 | 212.14 | −31.2% | −31.2% | −35.3 ~ −21.8 | 102.2 → 10.3 |
| `5d0ba9495592` | 97.12 | 93.79 | −3.4% | −3.1% | −13.2 ~ +7.8 | 0 → 0 |
| `735a579d82ac` | 216.36 | 147.07 | −32.0% | −31.8% | −37.4 ~ −26.5 | 62.4 → 0.9 |
| `1065985081fc`(KTF) | 82.63 | 34.49 | −58.3% | −58.7% | −62.7 ~ −53.7 | 43.8 → 0.6 |
| `155972cac664`(KTF) | 67.15 | 49.59 | −26.2% | −27.2% | −36.1 ~ −20.7 | 32.7 → 14.7 |

- `5d0ba9495592` 는 호스트가 부르는 읽기가 없는 판이다 — 바뀔 것이 없고, −3.4% 는 짝 비의 폭 안이다.
- 남은 값: `3cc7a9b4cb15` 의 10.3 ms 는 jar 에 없는 이름을 물었을 때의 수거이고(수정 뒤 프로파일에서 `get_resource_size` 21 표본 = `collect_garbage` 21 표본), `155972cac664` 의 14.7 ms 는 KTF 가 읽을 때마다 하는 수거다(§7-2).

**LGT 지원 78판 전부**(clet 60 · aot-java 18 · 밑 → 밑+A · 판마다 짝 3개 · 468회 전부 첫 페인트 · load1 106 ~ 175):

| 묶음 | 판 수 | 비의 중앙값 | 사분위 | 가장 큰 폭 ~ 가장 작은 폭 | −5% 이상 | −15% 이상 | −30% 이상 | 판별 중앙값의 합 |
|---|---|---|---|---|---|---|---|---|
| clet | 60 | −25.5% | −36.5 ~ −14.4 | −69.1 ~ +29.4 | 52 | 44 | 28 | 12,592 → 10,360 ms(−17.7%) |
| aot-java | 18 | −4.0% | −7.5 ~ +1.9 | −32.4 ~ +9.8 | 8 | 2 | 1 | 1,980 → 1,818 ms(−8.2%) |
| 전부 | 78 | −20.7% | −34.4 ~ −6.4 | −69.1 ~ +29.4 | 60 | 46 | 29 | 14,572 → 12,178 ms(−16.4%) |

- 78판에서 «호스트가 부른 자원 읽기» 가 밑 부팅에서 차지하던 몫: 중앙값 22.8%(사분위 4.9 ~ 35.3 · 최대 75.5%) · 5% 이상 58판.
- 가장 크게 준 판: `6bc7f65e3022` 113.9 → 35.2(−69.1%) · `236c7da689f6` 151.3 → 51.6(−65.9%) · `f5e21001612d` 130.5 → 47.1(−63.9%).
- **+5% 이상으로 읽힌 다섯 판은 부하 탓이었다.** 그 다섯(`acf6863fc84c` +29.4% · `61ed69520fd3` +9.8% · `d01275d61fa9` +9.4% · `63a4859013be` +5.3% · `73f3a21e981c` +5.3%)과 그다음 한 판(`c046d43d429b` +3.4%)을 호스트가 한가해진 뒤(load1 10 ~ 12) 짝 10개로 다시 쟀다: −3.4% · +0.6% · −0.6% · +0.5% · −1.3% · 0.0%(짝 비의 폭은 여섯 판 모두 −6.1 ~ +3.9 안). 느려진 판은 없다. 여섯 가운데 다섯은 호스트가 부르는 읽기가 없는 판이고, `acf6863fc84c` 는 첫 화면까지 벽시계를 따라 도는 판이라(부하가 낮을 때 2,119 ms · 높을 때 820 ms) 3짝 값이 크게 흔들렸다.

**브라우저 아홉 표본**(밑 → 밑+A · `boot_engine_ms_to_first_paint` ms · 짝 10개 · load1 21 ~ 101):

| 표본 | 전 | 후 | 중앙값의 비 | 짝 비의 중앙값 | 짝 비의 폭 | 호스트 자원 읽기 전 → 후 | 틱 수 전 → 후 |
|---|---|---|---|---|---|---|---|
| `0606d43702e7` | 138.5 | 110.2 | −20.5% | −20.6% | −25.6 ~ −7.0 | 28.0 → 1.5 | 8 → 6 |
| `3cc7a9b4cb15` | 520.1 | 335.9 | −35.4% | −35.1% | −36.2 ~ −32.0 | 208.4 → 24.2 | 31 → 22 |
| `5d0ba9495592` | 339.4 | 318.5 | −6.1% | −7.1% | −12.7 ~ +9.2 | 0 → 0 | 14 → 14 |
| `735a579d82ac` | 523.5 | 402.2 | −23.2% | −23.0% | −28.8 ~ −19.1 | 119.0 → 2.2 | 24 → 19 |
| `5028b8a5d19f`(KTF) | 180.0 | 167.9 | −6.7% | −8.2% | −13.2 ~ +0.3 | 33.3 → 19.2 | 12 → 12 |
| `135d1291501f`(KTF) | 261.3 | 240.3 | −8.0% | −7.2% | −11.3 ~ −4.4 | 21.2 → 0.7 | 13 → 13 |
| `3b82763edba8`(KTF) | 220.9 | 212.1 | −4.0% | −4.6% | −11.0 ~ +5.2 | 7.7 → 0.5 | 10 → 9 |
| `1065985081fc`(KTF) | 252.6 | 160.8 | −36.3% | −36.7% | −40.5 ~ −32.8 | 91.1 → 1.5 | 15 → 9 |
| `155972cac664`(KTF) | 221.9 | 172.1 | −22.4% | −21.5% | −28.8 ~ −15.9 | 73.1 → 30.2 | 11 → 7 |

- `5d0ba9495592` 는 호스트 읽기가 없는 판이다 — −6.1% 는 짝 비의 폭(−12.7 ~ +9.2) 안이라 «변화 없음» 으로 적는다. `3b82763edba8` 는 호스트 읽기가 부팅의 3.5% 뿐인 판이고 −4.0% 도 폭 안이다.
- 아티팩트(계측 wasm): 12,594,126 → 12,602,006 B(+7,880 B). 글루는 41,832 B 로 같다.

**첫 페인트까지의 메모리 최고점**(참고 — 네이티브 · `time -l` · 3회 중앙값 · 밑 → 밑+A): `3cc7a9b4cb15` 18.4 → 14.0 MiB · `1065985081fc` 12.7 → 11.1 MiB · `0606d43702e7` 33.2 → 30.1 MiB. `735a579d82ac`(25.8 → 25.2) · `155972cac664`(20.8 → 22.8 · A+B 로는 20.9)는 실행 간 흔들림(±1 ~ 2 MiB) 안이다. 호스트 읽기만 하는 판에서 클래스 경로의 `JarFile`(jar 전체의 Java `byte[]` 한 벌)이 만들어지지 않아서다(§9).

### 5. B — 먼저 잰 것 · 처방 · «전/후»

**먼저 잰 것**(브라우저 · 밑 · 중앙값 · n = 10 · ms): 적재 때의 MD5 두 번이 `boot_engine_ms_to_first_paint` 에서 차지하는 몫.

| 표본 | 부팅 합 | jar MD5 | 본체 바이너리 MD5 | 둘의 몫 |
|---|---|---|---|---|
| `0606d43702e7` | 138.5 | 7.0 | 2.2 | 6.6% |
| `3cc7a9b4cb15` | 520.1 | 12.0 | 7.0 | 3.7% |
| `5d0ba9495592` | 339.4 | 11.1 | 12.3 | 6.9% |
| `735a579d82ac` | 523.5 | 18.1 | 7.8 | 5.0% |
| `5028b8a5d19f` | 180.0 | 7.8 | 0.8 | 4.8% |
| `135d1291501f` | 261.3 | 2.5 | 3.6 | 2.3% |
| `3b82763edba8` | 220.9 | 10.6 | 8.8 | 8.8% |
| `1065985081fc` | 252.6 | 3.0 | 2.6 | 2.2% |
| `155972cac664` | 221.9 | 15.6 | 3.6 | 8.6% |

네이티브로는 같은 두 단계가 1.3 ~ 6.0 ms · 부팅의 1.4 ~ 8.1%(여섯 표본)다. 0636 이 잰 3.2 ~ 6.7%(LGT 네 표본 · 핀 0.5.1)보다 큰 것은 분모가 줄어서다.

**처방**
- 소유자 파일 표 넷(`wie-backend/src/owner_files.rs`)과 KTF 의 두 표(`wie-ktf/src/emulator.rs`)의 행에 그 jar 의 길이를 칸으로 둔다(`JarLen` — 튜플의 한 자리 · `OrphanEntry` 의 한 필드). 칸이 없으면 행이 컴파일되지 않는다. `listed_jar_md5(jar, 그 통신사의 표 길이들)` 가 «길이가 어느 행과 같을 때만» 해시하고, 아니면 표를 묻지 않는다. LGT · KTF 의 `from_archive` 가 그것을 부른다.
- `wie-core-arm/data/binary_patches.toml` 의 `hash =` 항목 둘에 `len =` 을 둔다. 파서는 `hash` 와 `len` 이 같이 있거나 같이 없을 때만 받는다. `title_entry` 는 길이가 `hash` 항목의 어느 것과 같을 때만 해시한다(LGT `binary.mod` · KTF `client.bin` 이 같은 함수를 지난다).
- 길이는 장부 44행이 가리키는 꾸러미에서 꺼냈다(그 파일의 MD5 가 키와 같은 것을 확인하고 길이를 적었다 — 44행 전부 찾음 · 키 42개). 엔진 표의 실제 행 39개 + 시험용 행 4개 + toml 항목 2개에 넣었다.
- **바꾸지 않은 것**: 표의 키(MD5) · 행 수 · 장부 `docs/contracts/runtime-adjustments.tsv` · `test-utils/src/ledger.rs` · `docs/player-data/compat.json`(셋 다 diff 0줄) · 잠금 시험 `the_ledger_lists_exactly_*`(여섯 개 — 본문을 고치지 않고 통과) · `wie_identify` 의 `contentKey`(`scripts/content-key.mjs check` 429/429) · JS 표면 · 클래스 패치 표 · SKT 호출부(`wie-skt/src/emulator.rs` 는 종전처럼 `jar_md5` 를 부른다 — 표의 SKT 행에 길이가 들어간 것까지만).

**지원 목록에서 해시가 남는 판**(코퍼스 대조): KTF 269판 가운데 jar 를 해시하는 판 27(전부 표에 있는 판) · 본체 바이너리 2(둘 다 표에 있음), LGT 78판 가운데 jar 2 · 본체 바이너리 1(전부 표에 있음). 길이만 같고 표에 없는 판은 0 — 나머지 KTF 242 · LGT 76판은 jar 를, KTF 267 · LGT 77판은 본체 바이너리를 해시하지 않는다. 표의 jar 길이 36개는 서로 다 다르다.

**브라우저 아홉 표본 «전/후»**(밑 → 밑+B · `boot_engine_ms_to_first_paint` ms · 짝 10개 · A 의 표와 같은 실행에서 같이 띄웠다):

| 표본 | 전 | 후 | 중앙값의 비 | 짝 비의 중앙값 | 짝 비의 폭 | MD5 두 단계 전 → 후 |
|---|---|---|---|---|---|---|
| `0606d43702e7` | 138.5 | 131.0 | −5.4% | −7.3% | −10.9 ~ 0.0 | 9.3 → 0.0 |
| `3cc7a9b4cb15` | 520.1 | 493.2 | −5.2% | −5.0% | −7.7 ~ +0.9 | 19.7 → 0.0 |
| `5d0ba9495592` | 339.4 | 310.0 | −8.6% | −8.8% | −14.3 ~ +8.6 | 23.1 → 0.0 |
| `735a579d82ac` | 523.5 | 503.3 | −3.9% | −4.3% | −15.0 ~ +3.1 | 26.2 → 0.0 |
| `5028b8a5d19f`(KTF) | 180.0 | 174.6 | −3.0% | −4.2% | −8.8 ~ +6.9 | 8.6 → 0.1 |
| `135d1291501f`(KTF) | 261.3 | 258.3 | −1.1% | −2.1% | −5.9 ~ +4.4 | 6.1 → 0.0 |
| `3b82763edba8`(KTF) | 220.9 | 211.0 | −4.5% | −4.6% | −10.6 ~ +4.3 | 19.3 → 10.5 |
| `1065985081fc`(KTF) | 252.6 | 248.0 | −1.9% | −1.9% | −8.4 ~ +5.2 | 5.6 → 0.0 |
| `155972cac664`(KTF) | 221.9 | 195.7 | −11.8% | −11.4% | −20.7 ~ −0.5 | 19.8 → 0.0 |

- **판정**: 5% 이상 좋아진 표본이 넷(`0606d43702e7` · `3cc7a9b4cb15` · `5d0ba9495592` · `155972cac664`)이다 → 착지. 가장 뚜렷한 것은 `155972cac664`(짝 10개가 전부 음수)이고, 나머지 셋은 5% 언저리라 합의 변화보다 단계 값(맨 오른쪽 열 — 표식 사이의 시간이라 부하에 덜 흔들린다)으로 읽는 편이 옳다.
- `3b82763edba8` 는 표에 있는 판이다(`owner-progress-saves`) — jar 는 여전히 해시하고(10.4 ms) 본체 바이너리만 건너뛴다(표의 맨 오른쪽 열은 두 단계를 실행마다 더한 값의 중앙값이라 단계별 중앙값의 합과 0.1 ~ 0.7 ms 다르다).
- 아티팩트(계측 wasm): 12,594,126 → 12,597,919 B(+3,793 B). A 와 같이 넣으면 12,605,799 B(+11,673 B · +0.09%).

**시험**(커밋): `only_a_jar_as_long_as_a_listed_one_is_hashed`(음성 시험 — 길이는 같고 내용이 다른 jar 는 해시까지 가서 어느 표도 걸리지 않고, 길이가 다른 jar 는 해시를 부르지 않는다 · 해시 호출 수로) · `only_a_binary_as_long_as_a_listed_one_is_hashed`(본체 바이너리의 같은 시험) · `a_jar_as_long_as_a_row_here_is_hashed`(KTF 의 두 표가 길이 목록에서 빠지면 red) · `hash_without_len_panics` · `len_without_hash_panics`. 기존의 통신사별 배선 시험(`from_archive_turns_the_owner_sound_on` · `mount_path_prepares_the_owner_files`)은 길이 선별을 지나서 통과한다.

### 6. B — 장부 전 행 발화 대조

길이는 CI 가 검증할 수 없다(원본이 repo 밖이다) — 길이를 틀리게 적으면 그 판의 조정이 조용히 빠진다. 그래서 장부의 jar 키 · `binary-patches` 행이 가리키는 꾸러미를 «전»(밑)과 «후»(이 PR)의 엔진으로 각각 6초 부팅해(`RUST_LOG=info` · `WIE_AOT=off`) 조정 설치 로그 줄(가리지 않은 파일 · 고쳐 쓴 파일 · 뺀 표식 · 적용한 패치와 그 자리 · 화면 폭 조정 · 범용 훅 설치)을 줄 단위로 견줬다.

| 장부 행(표 8개) | 꾸러미 | «전» = «후» 인 꾸러미 | 조정 줄이 하나도 없는 꾸러미 | 로그 줄 «전» → «후» | 판정 «전» → «후» |
|---|---|---|---|---|---|
| 44 | 39(KTF 29 · SKT 8 · LGT 2) | **39** | 0 | 97 → 97 | PASS 39 → PASS 39 |

- 줄의 내역(«전» · «후» 가 같다): 올리지 않은 원 소유자 파일 47 · 소리를 켠 파일 8 · 뺀 저장 표식 2 · 화면 폭 조정 1 · 적용한 패치 자리 8(= 장부의 «8 sites in 3 packages») · 패치 항목 3 · 범용 훅 설치 28.
- 표별 꾸러미 수: `owner-sound-off-settings` 18 · `owner-progress-saves` 11 · `owner-sound-off-bytes` 7 · `binary-patches` 3 · `orphan-entries` 2 · `owner-sound-off-xor` 1 · `device-bound-saves` 1 · `display-overrides` 1(이 표의 SKT 호출부는 고치지 않았다 — 같은 꾸러미가 소유자 파일 표의 행도 가져 같이 돌았다). 한 꾸러미가 두 표에 걸리는 경우가 있어 합이 39 보다 크다.
- 길이 선별은 행이 «걸리는» 경우를 줄일 수만 있다(늘릴 수 없다 — 해시가 같아야 걸리는 것은 그대로다). 그래서 틀릴 수 있는 방향은 «걸려야 할 판에 안 걸린다» 하나이고, 위 대조가 그 방향을 장부의 꾸러미 전부에서 본 것이다.

### 7. 고치지 않은 것 · 후속

1. **게스트가 직접 부르는 `Class.getResourceAsStream`**(권고 계약 3항) — A 뒤에도 남는다. `5d0ba9495592` 에서 브라우저 부팅의 6.1%(20.8 ms) → A 뒤 5.6%(17.8 ms), `735a579d82ac` 3.3% → 4.5%. 네이티브 78판에서는 14판이 이 길을 타고, 밑 부팅의 5% 이상인 판이 8(최대 15.8%) · A 뒤 9(최대 15.0%)다. 한 표본이 5% 를 넘으므로 계약 3항의 조건에 든다 — 이 PR 에 넣지 않고 후속 제안으로 올렸다(worklog `p0`). 이 값은 호출 «전체»(첫 호출의 적재기 · `JarFile` 준비 포함)이고, 본문을 바꿔 줄일 수 있는 몫은 그보다 작다. SKT · J2ME 판은 자원을 전부 이 길로 읽는다 — 그 몫은 이 회차에서 재지 않았다.
2. **자원을 읽을 때마다의 수거** — KTF `resource` 는 보관에 없는 이름을 읽을 때마다 `collect_garbage` 를 한다. 그 수거는 «JVM 을 거친 읽기가 남긴 쓰레기» 를 치우려던 것인데(`ResourceCache` 의 주석) 이제 그 읽기가 쓰레기를 남기지 않는다. 그래도 남겼다: Clet 판은 MIDP `Display` 의 페인트를 지나지 않아, KTF 에서 그 판의 쓰레기를 치우는 자리가 이것뿐이다. 값: A 뒤 브라우저에서 `155972cac664` 30.2 ms(부팅의 17.5%) · `5028b8a5d19f` 19.2 ms(11.4%), 네이티브 `155972cac664` 14.7 ms. LGT 의 `get_resource_size` 도 jar 에 없는 이름마다 수거한다(`3cc7a9b4cb15` A 뒤 브라우저 24.2 ms · 7.2%). 수거 «시점» 을 바꾸는 일이라(장시간 재생의 힙 사용이 달라진다) 이 회차에서 손대지 않았고, 같은 후속 제안에 묶었다.
3. **SKT 의 호스트 자리 둘**(`wie-skvm` 의 `XFile` · `Toolkit` — 같은 꼴의 적재기 호출)과 **SKT 적재의 jar MD5 두 번**(`display_override` · 소유자 파일 표) — 계약대로 고치지 않았고 재지도 않았다. SKT 브라우저 부팅에서의 몫이 5% 를 넘는지는 모른다.
4. **해시가 남는 판** — 표에 있는 판(KTF 27 · LGT 2)은 jar 를 그대로 해시한다(`3b82763edba8` 브라우저 10.4 ms). 표에 있는 판의 조정을 고르는 값이라 남는 것이 맞다.

### 8. 검증

- **네 게이트 + beta lint**(이 PR 의 트리): `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` · `cargo clippy --target wasm32-unknown-unknown -p wie_featurephone -- -D warnings` · `RUST_MIN_STACK=4194304 cargo test --all`(81묶음 · 1,156 통과 · 실패 0 · 무시 1) · `cargo +beta clippy --all -- -D warnings` 전부 rc=0.
- **개악 대조**(하나씩 깨뜨리고 되돌렸다 — 10개 전부 red): ⒜ `JvmSupport::jar_resource` 가 적재기에만 묻게 → `a_jar_entry_read_directly_…` · `a_resource_is_read_from_the_jar_…`(LGT · KTF) ⒝ LGT 크기를 항목을 풀어서 답하게 → LGT 의 같은 시험 ⒞ `/` 로 시작하는 이름을 그대로 찾게 ⒟ 저장소의 파일이 가려도 실려 온 jar 를 읽게 ⒠ 풀리지 않는 항목을 «없다» 로 답하게 → 셋 다 `a_jar_entry_is_read_from_the_shipped_jar_…` ⒡ 모든 jar 를 해시하게 → `only_a_jar_…` ⒢ 모든 본체 바이너리를 해시하게 → `only_a_binary_…` ⒣ KTF 의 두 표를 길이 목록에서 빼게 → `a_jar_as_long_as_a_row_here_is_hashed` ⒤ `len` 없는 `hash` 를 받게 → `hash_without_len_panics` · `len_without_hash_panics` ⒥ 어느 jar 도 해시하지 않게 → `only_a_jar_…` · `from_archive_turns_the_owner_sound_on` · `mount_path_prepares_the_owner_files` · `a_jar_as_long_as_…`.
- **러너 블록**(`AGENTS.md` · debug · 기본 엔진): `draw_j2me.jar` · `helloworld_ktf.zip` · `helloworld_lgt.zip` PASS · `keydraw_ktf.zip` · `keydraw_lgt.zip` `--inject --expect-last-frame` PASS rc=0(27/27 키 · paints 79 · 55) · `text_j2me.jar --timeout 5` PASS. `WIE_AOT=off` 로 `helloworld_lgt.zip` PASS · `keydraw_lgt.zip` · `keydraw_ktf.zip` PASS rc=0(27/27 · paints 55 · 79).
- **`scripts/smoke_gate.sh`**(이 PR 의 release `wie_validate` · `WIE_AOT=off` · 세 줄기로 나눠 long 임대 1건에 3개 동시 — KTF 앞 절반 · KTF 뒤 절반 · LGT + SKT · 1,547 s · 끝날 때 load1 32): **294판 294 PASS** — 95/95 · 95/95 · 104/104, 셋 다 `rc=0` · 기준선 292행 전부 대조(95 + 95 + 102) · 없는 판 0 · 퇴행 0. `game_lab/working/j2me` 에는 zip 이 없어 J2ME 줄기는 돌리지 않았다(0636 과 같다 — J2ME 는 러너 블록의 두 픽스처가 본다).
- **`scripts/lgt_render_probe.sh`**(debug · `WIE_AOT=off` · 밑으로 지은 바이너리와 나란히 · 표본 `5d0ba9495592` · `735a579d82ac` · `3cc7a9b4cb15`): 판정 줄은 세 판 모두 같다 — `result=PASS` · `content=true` · `distinct_colors` 21 · 35 · 2 · `createImage` 28 · 457 · 1 · `noop_imports=0` · `ADVANCE` YES · NO · NO. 실행 길이를 따르는 횟수(같은 12초 동안의 `paints` 57 ↔ 43 · 53 ↔ 53 · 40 ↔ 68)만 다르다.
- **`node scripts/check-engine-contract.mjs`** 146 pass · 0 violation · **`node scripts/contract-roundtrip.mjs`** OK(rc=0) — 둘 다 이 트리로 지은 wasm. **`node scripts/content-key.mjs check`** 429행 · 디스크 429 · 커밋된 `contentKey` == 네이티브 429/429 · 네이티브 == wasm `identify()` 429/429. **`node scripts/player-data.mjs`** OK(429 titles · `runtimeAdjustments` 50행 · 장부 55행).
- 측정 표본은 «전» · «후» 모든 실행에서 첫 페인트에 닿았다(네이티브 180 + 468 + 120회 · 브라우저 270회).

### 9. 알아 둘 것

- 값은 굶은 호스트에서 쟀다(네이티브 load1 106 ~ 175 · 브라우저 21 ~ 101 · 다른 레인의 스윕이 long 칸을 같이 썼다). CPU ms 도 그 부하에서는 흔들린다 — 78판 전수는 판당 짝 3개라 판 하나의 값은 폭으로 읽고, 판정은 15짝 · 10짝 표본과 단계 값에 두었다.
- **달라지는 것 — 내 판단으로 받아들였다.** ⒜ 호스트가 자원을 읽어도 시스템 클래스 적재기와 클래스 경로의 `JarFile`(jar 전체를 Java `byte[]` 로 한 벌 든다)이 만들어지지 않는다. 게스트가 직접 `Class.getResourceAsStream` 을 부르거나 클래스를 적재할 때 만들어진다 — Clet 만 쓰는 판에서는 끝까지 안 만들어질 수 있다(게스트 힙에 jar 한 벌이 덜 든다). ⒝ LGT `MC_knlGetResourceID` 는 항목을 풀지 않고 목록의 길이를 답한다. 데이터가 깨진 항목이면 종전에는 이 호출에서 오류가 났고, 이제는 크기를 답한 뒤 `MC_knlGetResource` 에서 같은 오류가 난다. 코퍼스의 jar 467개 · 항목 225,025개에 그런 항목은 0 이다. ⒞ KTF 에서 시스템 클래스 적재기를 얻지 못했을 때의 오류 문구가 다른 자리와 같아진다(종전 `Failed to get class loader for resource …` → Java 예외의 추적). «적재기에 묻는다» 로 넘어간 뒤 그 적재기마저 못 만드는 경우뿐이다.
- 목록은 인스턴스당 한 번 읽는다 — 꾸러미에 실려 온 파일은 제목이 시작하기 전에 한 번 올라가고 다시 쓰이지 않는다는 데 기댄다(길이가 달라지면 다시 읽는다).
- `stored_zip`(시험용 zip 만들기)을 `wie-jvm-support` 의 시험 모듈에서 `test-utils` 로 옮겼다 — LGT · KTF 의 시험이 같이 쓴다. 시험 전용이고 본문은 그대로다.
- 계측 · 측정 드라이버는 `game_lab/fpperf-p2b/` 에 있다(0636 · 0649 의 것을 이 밑에 맞춘 것 — 계측 패치가 얹혀야 도는 도구라 repo 에 넣지 않았다). long 임대는 phase 마다 한 건씩 잡았다(여덟 건 · 가장 긴 것은 스모크의 1,547 s).
- 게임 파일명 유입(`node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더하거나 고친 19파일): BOUNDED 9회 / 7쌍 · 판단 필요 0건(SUFFIX-ATTACHED). 이 회차가 게임 이름을 새로 들인 쌍은 0 이다 — 아홉 번 모두 고친 다섯 파일(`system.rs` · `hardening.rs` · KTF · LGT 의 `context.rs` · LGT `emulator.rs`)에 `main` 에서부터 있던 주석 · 시험 문자열이다. 이 회차가 `.rs` · `.toml` 에 더한 줄에는 한글이 0줄이다.

<!-- corpus-name-inflow v1 subjects=19 tree=f2ca01f653c82b5a B=9/7 P=3/2 S=0/0 -->
