## [2026-12-02] fpperf A1d — `Image.createImage(이름)` 이 같은 이름을 다시 받으면 꾸러미를 다시 뒤지지 않는다 · 게임 인스턴스마다 «이름 → 바이트» 보관 · KTF 한 판의 엔진 일 −24.7% · −33.1% (wie-fpperf-a1d-create-image-resource-bytes-per-instance-cache)

**무엇을**: `Image.createImage(이름)` 이 jar 에서 읽은 자원의 바이트를 그 게임 인스턴스가 쥐고, 같은 이름이 다시 오면 그것을 쓴다. Image 객체는 종전대로 호출마다 새로 만든다(해석 · 객체 생성은 그대로).

- **`System::resources()`**(`wie-backend/src/system.rs`): 이름 → `Arc<[u8]>` 지도 한 칸. `System` 은 게임 인스턴스마다 하나이고 그 게임의 모든 메서드가 같은 것을 본다 — 프로세스 전역 static 이 아니다.
- **`JvmSupport::read_resource`**(`wie-jvm-support/src/lib.rs`): 보관에 있으면 그것을 돌려주고, 없으면 종전과 같은 길(시스템 클래스 로더의 `getResourceAsStream`)로 읽어 넣는다. 못 찾은 이름은 넣지 않는다 — 다음에도 다시 찾는다.
- **`create_image_from_name`**(`wie-midp/.../lcdui/image.rs`): 그 도우미를 쓴다. `wie-wipi-java` 의 같은 이름 메서드는 MIDP 의 `createImage(String)` 을 부르는 한 줄이라 고칠 것이 없다 — 티켓이 «쓰는 곳 2곳» 이라 적은 자리는 읽는 코드로는 한 곳이다.

**왜**: 자원 하나를 찾는 값이 크다. 시스템 클래스 로더(`URLClassLoader::find_resource`)는 찾을 때마다 해석기로 `URL` 과 `JarURLConnection` 을 만들고, `ZipFile` 은 항목을 물을 때 한 번 · 스트림을 열 때 한 번 jar 의 중앙 디렉터리를 처음부터 다시 읽는다(RustJava `rustjava-runtime` 0.5.1 — 0.7.0 도 같다 · 적정성 검토가 확인). KTF 표본 `1065985081fc` 는 60초에 이름 97개를 633번 부른다 — 화면이 바뀔 때마다 같은 그림을 다시 연다.

**사용자 영향**: 그 화면에서 엔진이 쓰는 CPU 가 준다(헛돌기 뺀 엔진 일 −24.7% · −33.1% — 짝 2회). 이 호스트에서 그 판은 게임 박자(5.1 paints/s)에 묶여 있어 장수는 같다 — 프레임 예산을 채우는 느린 기기에서만 장수로 보일 값이다(재지 않았다 · §8). 판이 도는 모습은 달라지지 않는다(§5) — `docs/player-updates/` 항목은 쓰지 않았다.

### 1. 재실측 — 착수 시점 `origin/main`(`e93e0cf43`) · 범위 1

티켓의 첫 항목이다: E5 · P1 · P3 가 jar 항목 · 자원 보관을 넣었으면 남은 몫만 본다.

- 넣은 것은 없다. P3(0627)는 런타임 프로토 조회와 SKT 안쪽 jar 를, P4(0629)는 판별 · 적재의 `extract_zip` 을 고쳤다 — JVM 의 `ZipFile` 이 아니다. E5(#667 · 열림)는 `wie-jvm-support` 의 `runtime.rs` · `context.rs` · `guest_roots.rs` 를 고쳤고 자원 길은 그대로다.
- `1065985081fc` · 60 s · 해석기(`WIE_AOT=off`) · `/usr/bin/sample` · `game_lab/fpperf-a1` 의 `prof.mjs`(같은 도구) · load1 25:

| | 스레드 표본 | 헛돌기 | 헛돌기 뺀 것 | `create_image_from_name` 진입 | 진입 ÷ 헛돌기 뺀 것 |
|---|---|---|---|---|---|
| 적정성 검토가 읽은 원자료(0618 의 A2 · B) | 42,377 · 42,161 | 91.7% · 93.0% | 3,517 · 2,951 | 961 · 876 | 27% · 30% |
| 이 회차 · main 혼자 | 38,480 | 35,940(93.4%) | 2,540 | 830 | **32.7%** |
| 이 회차 · 짝 1회의 A(main) | 43,259 | 34,577(79.9%) | 8,682 | 2,937 | 33.8% |
| 이 회차 · 짝 2회의 A(main) | 43,140 | 41,796(96.9%) | 1,344 | 386 | 28.7% |

세 번 다 5% 문턱의 다섯 배를 넘는다 → 고친다. 짝 실행의 A 에서 표본 수가 큰 것은 호스트가 바쁠수록 같은 일이 벽시계로 길게 찍히기 때문이다(표본은 1 ms 마다의 스택이고 밀려난 시간도 센다) — 그래서 몫은 회마다 같고 수는 다르다.

### 2. 고친 것(코드 3파일 + 시험 1)

```
wie-backend/src/system.rs        resources: Arc<Mutex<BTreeMap<String, Arc<[u8]>>>> + resources()
wie-jvm-support/src/lib.rs       JvmSupport::read_resource(jvm, system, name) + 시험
wie-midp/.../lcdui/image.rs      create_image_from_name → read_resource
```

- **주인이 `System` 인 까닭.** 후보는 둘이었다 — `WieJvmContext` 의 필드 · `System` 의 필드. E5(#667)가 `WieJvmContext` 를 «참조 계수 하나» 로 줄이고 그 크기를 시험(`a_method_context_is_one_pointer_to_clone`)으로 잠갔다: 거기에 `Arc` 하나를 더하면 그 시험이 red 이고 메서드 호출마다의 복제 값이 다시 는다. `System` 의 필드는 E5 가 고친 세 파일과 겹치지 않고, E5 가 `system()` 을 `&mut System` 에서 `&System` 으로 바꿔도 이 호출(`context.system()` 을 `&System` 으로 받는다)은 그대로 선다.
- **`System` 복제 값.** `System` 은 `Arc` 묶음이라 필드 하나가 복제 1회에 계수 한 쌍을 더한다(17 → 18쌍). JVM 메서드 쪽의 복제는 E5 가 없앴고, 남는 것은 0635 §5-4 가 적은 WIPI-C 이음부(엔진 일의 1.8 ~ 4.3%)다 — 그 값의 1/19 이 는다. 이 회차의 짝 측정(§3)에서 WIPI-C 로 도는 표본들은 잡음 안이다.
- **키는 받은 이름 그대로다.** 로더는 jar 항목을 찾을 때 앞의 `/` 를 떼므로 `/a.png` 와 `a.png` 는 같은 항목이지만, 그것은 upstream 로더의 세부라 기대지 않았다 — 두 철자를 다 쓰는 판은 그 그림을 두 번 쥔다.
- **상한을 두지 않았다**(`ponytail:` 주석). 들어가는 것은 «그 판이 이름으로 달라고 한 jar 항목» 뿐이고 최대는 jar 를 다 푼 크기다. 쫓아내기를 넣으면 되부르는 판에서 다시 찾기가 돌아온다 — 근거가 되는 수치가 없다(§4).

한 판 전용 조정 0 · 게임 파일 바이트 수정 0 · 잠금 해제 0 · RustJava 핀 · `Cargo.toml` · JS 표면 · 계약 파일 · `compat.json` 무접촉.

### 3. 전/후 — 짝 프로파일(A = `e93e0cf43` · B = 이 브랜치 · 같은 순간에 띄운 짝 · 60 s · 해석기 · 키 없음)

짝 1회는 이 회차의 게이트(clippy · `cargo test --all`)가 같이 돌던 때라 무관한 표본도 −5.7 ~ +14.0% 로 흩어졌다. 짝 2회는 이 회차의 다른 일을 다 멈추고 다시 쟀다(다른 레인의 부하는 그대로 · load1 10 ~ 25).

**`1065985081fc`**

| | 짝 1회 A → B | 짝 2회 A → B |
|---|---|---|
| `create_image_from_name` 진입 표본 | 2,937 → 169 (−94.2%) | 386 → 55 (−85.8%) |
| 진입 ÷ 스레드 | 6.79% → 0.39% | 0.89% → 0.13% |
| 그중 `find_resource` · `getResourceAsStream` 아래 | 2,405 → 33 | 338 → 12 |
| 헛돌기 뺀 엔진 일(CPU ms / 1000 paints) | 8,625 → 6,497 (**−24.7%**) | 5,417 → 3,627 (**−33.1%**) |
| CPU ms · paints | 12,850 · 299 → 13,040 · 300 | 52,340 · 301 → 52,790 · 301 |
| 최대 메모리 footprint | 18,284,952 → 18,153,880 B | 17,154,456 → 17,170,840 B |

B 에 남은 진입(169 · 55표본)은 PNG 풀기(`fdeflate`) · Java 배열과 Image 객체 만들기 · 처음 보는 이름 97개의 조회다 — 호출마다 새 Image 를 만드는 값이다.

**나머지 여섯 표본 — 헛돌기 뺀 엔진 일(CPU ms / 1000 paints) A → B**

| 표본 | 60초의 이름 조회 | 짝 1회 | 짝 2회 |
|---|---|---|---|
| `835acd535a5f` | 0 | 4,652 → 5,304 (+14.0%) | 4,466 → 5,339 (+19.6%) |
| `d1234e0ddb75` | 38회 / 38개 | 12,930 → 12,689 (−1.9%) | 35,816 → 36,280 (+1.3%) |
| `155972cac664` | 0 | 4,933 → 5,167 (+4.7%) | 2,866 → 2,925 (+2.1%) |
| `0606d43702e7` | 0 | 3,798 → 3,741 (−1.5%) | 2,897 → 2,859 (−1.3%) |
| `3cc7a9b4cb15` | 0 | 9,967 → 9,843 (−1.2%) | 7,995 → 8,130 (+1.7%) |
| `8238f5449347` | 0 | 525,781 → 495,832 (−5.7%) | 682,441 → 638,714 (−6.4%) |

읽는 법:

- 이름으로 그림을 되부르지 않는 여섯 표본은 이 변경이 닿는 길을 60초에 0 ~ 38번 지난다 — 달라질 일이 없다. `d1234e0ddb75` · `155972cac664` · `0606d43702e7` · `3cc7a9b4cb15` 는 조용한 짝 2회에서 −1.3 ~ +2.1% 다.
- **`835acd535a5f` 의 +14.0% · +19.6% 는 띄운 순서의 값이다.** 두 짝 모두 B 를 둘째로 띄웠고 두 번 다 같은 방향이라 따로 쟀다(같은 60 s · 그 표본만 · load1 9 ~ 13):

  | 짝 | 먼저 띄운 쪽 → 나중 띄운 쪽 | 엔진 일(ms / 1000 paints) | Δ% |
  |---|---|---|---|
  | B 를 먼저 · 1 | B → A | 3,695 → 4,447 | A 가 +20.4%(B 기준 −16.9%) |
  | B 를 먼저 · 2 | B → A | 2,525 → 2,577 | A 가 +2.1%(B 기준 −2.0%) |
  | A 옆에 A · 1 | A → A | 2,922 → 3,224 | +10.3% |
  | A 옆에 A · 2 | A → A | 3,475 → 3,829 | +10.2% |

  같은 바이너리 둘을 띄워도 나중 것이 10% 높게 읽히고, B 를 먼저 띄우면 B 가 낮다. 이 표본은 배경이 실행마다 달라(§5) 0635 가 같은 엔진끼리의 문턱을 23.2% 로 적은 판이기도 하다. CPU ms / 1000 paints 로는 조용히 잰 다섯 짝이 전부 ±0.6% 안이고(짝 2회 17,338 → 17,446) 짝 1회는 −1.6% 다. → 퇴행 아님.
- `8238f5449347` 은 60초에 한 장을 그리고 98% 가 헛돌기라 «엔진 일 / 1000 paints» 의 분모가 1 이다 — −5.7% · −6.4% 는 표본 수십 개의 차다(짝 2회: 헛돌기 뺀 표본 870 → 821). CPU ms 는 26,170 → 26,200 · 30,580 → 30,580 이다.

### 4. 계수 — 꾸러미 조회와 보관 바이트(계수 빌드 · 커밋하지 않음)

`read_resource` 의 세 갈래(보관에서 · 읽어 넣음 · 없음)에 stderr 한 줄씩을 더한 스크래치 빌드로 60초를 돌렸다.

| 표본 | `createImage(이름)` 호출 | 꾸러미 조회(종전 = 호출 수) | 보관에서 | 못 찾음 | 보관 항목 | 보관 바이트(60초의 최대 = 끝 값) |
|---|---|---|---|---|---|---|
| `1065985081fc` | 633 | **97** | 536 | 0 | 97 | **123,020 B**(120 KiB) |
| `d1234e0ddb75` | 38 | 38 | 0 | 0 | 38 | 54,821 B |

- 0618 의 `counts.txt` 는 그 판을 «631회 / 서로 다른 입력 96» 으로 셌다 — 그 수는 해석기에 들어온 바이트의 md5 이고 이 수는 이름이다(실행마다 ±2회).
- `d1234e0ddb75` 의 해석 107회 가운데 이름으로 온 것은 38회다(나머지는 바이트 배열로 직접).
- **보관이 쥐는 바이트는 E4 가 줄인 메모리(11 ~ 21 MiB)의 0.6 ~ 1.1% 다.** 프로세스 최대 footprint 는 A · B 가 같은 크기다(§3 — 18,284,952 → 18,153,880 B · 17,154,456 → 17,170,840 B): 보관이 더한 120 KiB 보다 조회마다 만들고 버리던 것이 준 쪽이 크거나 같다. 상한을 둘 근거가 없다.

### 5. 동작 동일성(0618 §7 의 방식)

- 실게임 프레임 — A ↔ B 를 같은 순간에 · 40 s · 1초마다 한 장 · 키 없음 · `WIE_AOT=off` · PNG 의 sha256:

| 표본 | 같은 초에 같은 장 | 서로 다른 장 A · B | B 의 장이 A 의 집합 안에 | A 의 장이 B 의 집합 안에 |
|---|---|---|---|---|
| `1065985081fc` | **39/39** | 4 · 4 | 39/39 | 39/39 |
| `8238f5449347` | 39/39 | 1 · 1 | 39/39 | 39/39 |
| `155972cac664` | 39/39 | 2 · 2 | 39/39 | 39/39 |
| `d1234e0ddb75` | 30/39 | 9 · 9 | 39/39 | 39/39 |
| `0606d43702e7` | 19/39 | 2 · 2 | 39/39 | 39/39 |
| `3cc7a9b4cb15` | 15/39 | 2 · 2 | 39/39 | 39/39 |
| `835acd535a5f` | 0/39 | 19 · 20 | 0/39 | 0/39 |

  같은 초에 다른 장은 깜박임의 위상 차다(두 집합이 같다). `835acd535a5f` 는 대조할 수 없는 판이다 — 배경의 별이 실행마다 달라 A 를 A 와 대조해도 0 이다(0618 §7 이 먼저 적었다) · 그 판은 `createImage(이름)` 을 부르지 않는다(§3).
- 커밋된 그리기 픽스처의 마지막 프레임 PNG(A ↔ B · release · `WIE_AOT=off` · sha256 앞 16자): `draw_j2me.jar`(이름으로 그림을 여는 픽스처) `60b9386aa20fe3bb` = 같음 · `text_j2me.jar` `de03aea4f24fc1e5` = 같음 · `keydraw_ktf.zip` · `keydraw_lgt.zip`(`--inject --expect-last-frame`) `47dda7467ee85e00` = 같음 — 넷 다 0618 §7 이 적은 값 그대로다.
- 러너 블록 · smoke: §9.

### 6. 쓰기 가능한 경로 — 클래스 로더의 URL

**디렉터리를 가리키는 플랫폼은 없다.** 클래스 경로는 `JvmSupport::new_jvm` 이 만드는 `wie.rustjar` + jar 파일 이름 하나가 전부다(`wie-jvm-support/src/lib.rs` · 부르는 곳: KTF `jvm_support.rs` · LGT `jvm_support.rs` · SKT `emulator.rs` · J2ME `emulator.rs` — 넷 다 jar 이름 하나 · 시험만 `None`). `URLClassLoader::find_resource` 의 디렉터리 갈래는 경로가 비었거나 `/` 로 끝나거나 `metadata` 가 디렉터리라고 답할 때만 타는데, `wie.rustjar` 는 파일시스템에 없어 건너뛰고(`NotFound`) jar 는 파일이다 → 이름으로 찾은 자원은 언제나 jar 항목이다. 보관하지 않을 경로가 없다.

jar 파일 자체는 게임이 쓰는 것과 같은 파일시스템 지도에 있다(`FilesystemOverlay` — 읽기는 플랫폼 저장소가 먼저다). 게임이 jar 와 같은 이름으로 파일을 쓰면 어떻게 되는가를 확인했다: **종전 길도 그 변화를 보지 않는다.** RustJava 의 `JarURLConnection` 은 연 jar 를 `openedFiles` 에 쥐고 `ZipFile` 은 처음 열 때 파일을 통째로 Java 배열(`zipData`)에 읽어 둔다 — 그 뒤의 조회는 그 배열만 본다. 시험을 처음에 «jar 를 바꿔치기한 뒤 다시 읽는다» 로 썼다가 이것 때문에 red 였다(보관 없이도 바꾼 jar 의 항목이 안 보였다). 그래서 보관이 종전 길보다 낡은 바이트를 줄 수 있는 경우가 없다.

### 7. 시험

- `wie-jvm-support` `a_resource_is_read_once_and_from_its_own_games_jar`: 한 프로세스에 `System` 둘 · 각자 다른 jar 에 같은 이름(`a.png`) · 각자 자기 바이트를 받는다 · 두 번째 읽기는 첫 번째의 그 할당이다(`Arc::ptr_eq`) · 없는 이름은 `None` 이고 보관에 들어가지 않는다.
  - 개악 둘에서 red: ⑴ 읽은 것을 넣지 않는다 → `ptr_eq` 단언 ⑵ 보관을 프로세스에 하나로(`static`) → 둘째 게임이 첫째 게임의 바이트를 받는다(`left: "first game"` · `right: "second game"`).
- 기존 `j2me_createimage_failure_branches_report_expected_exceptions`(없는 이름 → `IOException` · 풀리지 않는 바이트 → `IllegalArgumentException`) · `j2me` 그리기 픽스처 시험 green — 손대지 않았다.

### 8. 넣지 않은 것 · 한계

- **다른 자원 읽기 네 자리**(`wie-ktf` · `wie-lgt` 의 `wipi_c/context.rs` · `wie-lgt/emulator.rs` · `wie-skvm` 의 `x_file.rs` · `toolkit.rs`)는 옮기지 않았다. 일곱 표본의 B 에서 `getResourceAsStream` · `find_resource` 아래 표본은 `d1234e0ddb75` 44(스레드의 0.10% — 그 판의 첫 조회 38회 포함) · `1065985081fc` 33(0.08%) · 나머지 0 ~ 1 이다. 표본에 잡히지 않았다 → 제안하지 않는다.
- **Image 를 보관하지 않았다**(티켓 범위 2). 남은 진입(스레드의 0.13 ~ 0.39%)이 그 값이다 — 같은 객체를 돌려주면 게임의 동일성 비교가 달라진다.
- **브라우저 · 실기에서 재지 않았다.** 그 판은 이 호스트에서 박자에 묶여 있다(짝 A · B 모두 299 ~ 301 paints / 60 s) — 장수가 느는지는 프레임 예산을 채우는 기기에서만 보인다.
- 짝 프로파일의 CPU ms 는 load1 22 ~ 33 인 호스트의 값이다. 판정은 같은 순간의 짝과 호출 수(§4)에 두었다.
- **RustJava 쪽은 그대로다** — `ZipFile` 은 여전히 호출마다 중앙 디렉터리를 다시 읽는다. 클래스 적재 · `Class.getResourceAsStream` · 위 네 자리는 그 값을 낸다. upstream 제안 문안은 회신 「후속 제안」에만 실었다(보내지 않았다 · `STATE.md` 의 운영자 확인 축).

### 9. 게이트

- **네 게이트 + beta lint**(각각 `build-slot run --` short): `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` · `RUST_MIN_STACK=4194304 cargo test --all` · `cargo +beta clippy --all -- -D warnings` 전부 rc=0 · 시험 78묶음 · 1,098 통과 · 실패 0. 두 번 돌렸다: 코드만 고친 트리 · 이 기록을 더한 마지막 트리.
- **러너 블록**(debug · 기본 엔진 · 마지막 코드): `draw_j2me.jar` · `helloworld_ktf.zip` · `helloworld_lgt.zip` PASS rc=0 · `keydraw_ktf.zip` · `keydraw_lgt.zip` `--inject --expect-last-frame` PASS rc=0(27/27 키 · paints 79 · 55) · `text_j2me.jar --timeout 5` PASS rc=0.
- **`scripts/smoke_gate.sh`**(`WIE_AOT=off` · debug · long 임대 1건에 3개 동시: KTF 를 심링크로 나눈 반쪽 둘 + LGT → SKT · 1,601 s · 끝날 때 load1 10): 294판 중 **293 PASS · 1 FAIL**. KTF 뒤 반 95/95 `rc=0` · LGT 54/54 `rc=0` · SKT 50/50 `rc=0` · KTF 앞 반 94/95 `rc=1` — `d9384b388ea5` 한 판이 세 번(첫 시도 + 재시도 2) FAIL.
  - `AGENTS.md` 의 FAIL 네 걸음: ⑴ 같은 debug 바이너리로 그 판만 바로 다시 3회 → PASS · PASS · PASS(paints 108 · 105 · 105) ⑶ 손대지 않은 트리(A · release) 2회 PASS(paints 275 · 276) · B release 2회 PASS(261 · 273) ⑷ 스윕 중에는 debug 검증기 3개 + 다른 레인의 임대가 같이 돌았고 다시 돌릴 때 load1 9. → 굶은 실행이고 재현되지 않는다.
  - 그 판은 이 변경이 닿는 길을 지나지 않는다: 계수 빌드로 15초(스모크의 시간)에 `createImage(이름)` **0회**.
- 계약 파일 · JS 표면 · wasm export 무접촉(`wie_featurephone` 미수정) — `check-engine-contract` · `contract-roundtrip` 은 PR 의 `contract` 잡이 돈다(§회신의 CI 인용).
- 문서 검사: `node scripts/check-worklog-json.mjs` · `node scripts/check-docs-report-serial.mjs`(0639) — 결과는 아래 유입 절과 함께.

### 10. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 더하거나 고친 6파일 · 모집단 stem 469개): **BOUNDED 59회 / 18쌍 · 판단 필요(SUFFIX-ATTACHED) 14회 / 5쌍.**

- 18쌍 가운데 14쌍은 게임 이름이 아니다 — 이 repo 가 커밋해 둔 픽스처의 이름이 모집단에 든 것이다(다른 레인의 스크래치 소스 트리 `game_lab/fpperf-e3/tree/` 가 코퍼스 디렉터리 아래에 놓여 있다 · 0627 §9 · 0635 와 같은 까닭). `test_data/` 의 여섯(`draw_j2me` · `text_j2me` · `helloworld_ktf` · `helloworld_lgt` · `keydraw_ktf` · `keydraw_lgt` — §5 · §9 가 적은 픽스처) · `wie-skvm/tests/data/resource.zip` 의 stem 인 영어 낱말 `resource`(여섯 파일 — 이 회차의 함수 · 필드 이름이 그 낱말이다) · `docs/reference/AromaWIPI_classes.zip`(`hardening.rs` 에 main 에서부터 있던 주석 · 그리고 그것을 적은 이 줄).
- 판단 필요 5쌍은 전부 그 낱말의 복수형(`resources`)이다 — 게임 이름이 아니다.
- 게임 이름은 4쌍이고 넷 다 이 회차가 고친 소스 두 파일(`wie-backend/src/system.rs` 2 · `wie-jvm-support/src/hardening.rs` 2)에 main 에서부터 있던 주석이다. 이 회차가 소스에 더한 줄에는 한글이 0줄이다(`git diff origin/main...HEAD` 의 `+` 줄에서 ASCII 가 아닌 것은 줄표 셋).
- 이 기록과 worklog 에 게임 이름은 0건이다 — 표본은 sha12 로만 적었다.


<!-- corpus-name-inflow v1 subjects=6 tree=f308134f04ea6d0e B=59/18 P=5/2 S=14/5 -->
