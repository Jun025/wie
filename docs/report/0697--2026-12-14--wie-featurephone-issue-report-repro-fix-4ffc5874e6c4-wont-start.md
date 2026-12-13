## [2026-12-14] 이용자 신고 한 건(`4ffc5874e6c4` · 시작이 안 돼요)을 다시 만들고 엔진 쪽을 고쳤다 — ADF 없이 올린 KTF jar 를 이미지 안의 Jlet 하나에서 시작한다 · 이 판 자체는 그 뒤 자기 설치 인증 화면에서 멈춘다 (wie-featurephone-issue-report-repro-fix-4ffc5874e6c4-wont-start)

**무엇을**: `KtfEmulator::start`(`wie-ktf/src/emulator.rs`)가 ADF 의 `MClass` 가 비어 있으면 이미지 안의 클래스 기록에서 시작 클래스를 찾는다(`KtfJvmSupport::entry_class`). 규칙은 하나다 — 인스턴스를 만들 수 있고(abstract · interface 아님) `org/kwis/msp/lcdui/Jlet` 을 이미지 안의 클래스를 거쳐서라도 잇는 클래스가 **하나**일 때 그것. 없거나 둘 이상이면 종전대로 `Main class not found` 로 끝낸다.

**왜**: 발권 `wie-featurephone-issue-report-repro-fix-4ffc5874e6c4-wont-start`(`bin/fp-report-autopilot --issue` · 묶음 1개 · 신고 1건). 계약 = `~/orchestrator/planning/featurephone-issue-report-autopilot-v1.md` §4.4 ~ §4.6.

**사용자 영향**: KTF 게임을 설명 파일(ADF) 없이 jar 하나만 올려도 엔진이 시작한다. 종전에는 어느 판이든 «시작할 수 없음»(`Main class not found`)으로 끝났다. zip 꾸러미로 올린 판은 그대로다. ★신고가 싣고 온 이 판은 시작한 뒤 자기 설치 인증 화면(오류 코드 1001)에서 멈춘다 — 잠금은 풀지 않았다(§5).

### 1. 묶음 판정

| 묶음(게임 sha12 · 유형) | 신고 | 다시 만듦 | 쪽 | 처분 |
|---|---|---|---|---|
| `4ffc5874e6c4` · wont-start | 1 | yes | engine | 엔진 쪽 고침(§2) · 그 뒤의 인증 잠금은 그대로 둠(§5) |

신고가 싣고 온 파일은 묶음의 `game/` 에서 읽기만 했다(복사 · 코퍼스 편입 0). 실행은 전부 release `wie_validate` · `WIE_AOT=off` · 실행마다 `build-slot` 임대 하나다.

### 2. 원인과 전후

파일은 `client.bin`(C 로 짠 판 — 시작 클래스는 `Clet`) 하나와 자원 51개가 든 맨 jar 다. manifest 는 판본 두 줄뿐이고 시작 클래스를 적지 않는다. ADF 가 같이 오지 않았으니 `from_jar` 는 `mclass` 를 빈 채로 넘기고, `start` 는 그것을 보자마자 `Main class not found` 를 돌려줬다 — 신고가 싣고 온 오류 문구와 같다. 맨 KTF jar 는 **어느 판이든** 이 줄에서 끝났다(upstream 도 같다 · `docs/report/0567` 이 픽스처로 적어 둔 것).

단말에서는 시작 클래스를 ADF(`MClass:`)가 적었고 jar 는 그것을 되풀이하지 않는다. 그러나 이미지는 자기 클래스를 전부 들고 있다:

- 클래스 기록(`JavaClass` 20바이트)은 이미지 안에 한 줄로 이어져 있고, 이미지가 내보내는 `fn_is_native_class_address` 가 그 범위를 안다(`register_static_classes` 가 이미 쓰는 길).
- 기록의 첫 낱말은 자기 주소 + 4 다. 이름을 몰라도 그 꼴인 자리를 훑어 predicate 가 참인 첫 자리를 잡으면 줄 전체가 나온다. Java 판 셋은 기록이 함수 표 바로 앞에 있었지만 C 판 하나는 함수 표 0x100 뒤에 있었다(실측) — 그래서 자리 계산 대신 훑는다.
- 이미지의 init 이 끝나면 기록의 부모 칸은 이어져 있다(Java 판 하나의 11개 전부를 실측 · §3 의 274개가 이 읽기로 맞았다 — 적재 직후에는 이름 번호(홀수)다). 그래서 클래스를 올리지 않고 기록만 읽어 «Jlet 을 잇는가»를 안다. 아직 홀수인 칸은 따라가지 않는다.

`start` 는 ADF 가 없을 때만 이 길을 탄다. C 판은 찾은 이름이 `Clet` 이라 종전의 Clet 처리(`disable_midp_paint`)가 그대로 걸린다.

같은 절차(`node scripts/report-repro.mjs run <묶음> --keys "WAIT:5 WAIT:5"`)의 전후:

| | 전 `origin/main` `37b1c7cc9` | 후 `3eb7e1ac9` |
|---|---|---|
| 결과 | `FAIL (error)` · `tick error during 'boot': Fatal error: Main class not found` | `PASS (deadline)` |
| `paints` | 0 | 471 |
| `measured.first_frame` · `content` | false · false | true(5초 안) · true |

`recipe.expect`(묶음의 `repro.json`): `measured.first_frame == true` · `measured.content == true` · `measured.paints > 0` · `run.stop != "error"`. 전 실행에서는 넷 다 거짓이고 후 실행에서는 넷 다 참이다. 첫 틱에서 끝나는 문제라 호스트가 바빠도 전 실행이 참이 될 길이 없다. 키는 넣지 않는다 — 넣을 화면까지 가지 않는다(§5).

### 3. 규칙이 맞는지 — 코퍼스 281개

ADF 가 있는 KTF 꾸러미 281개(`working/` 186 · `broken/` 95)에서 «규칙이 고른 클래스»와 «ADF 가 적은 클래스»를 댔다. 측정용 로그 한 줄을 단 빌드로 판마다 4초씩 돌렸다(3개 동시 · long 임대 하나 · 그 로그는 커밋하지 않았다).

| 결과 | 수 |
|---|---|
| ADF 와 같음 | 274 (Java 202 · Clet 72) |
| **다른 클래스를 고름** | **0** |
| 답 없음 — 재배치 표가 앞에 붙은 이미지(다른 ABI · predicate 없음) | 3 (`83fc429f9cbe` · `b907b0faf483` · `1d5831e42a8a`) |
| 답 없음 — 후보가 둘 | 2 (`96dc32e781d3` · `49f2734f17d8`) |
| jar 가 열리지 않음(OMA DRM) | 2 (`dab2d537f3ef` · `60bd6cbc5936`) |

답 없는 일곱은 전부 `broken/` 에 있고, jar 만으로 올리면 종전 문구로 끝난다 — jar 안에 어느 쪽인지 말하는 것이 없다.

먼저 본 다른 길 둘은 버렸다. ⑴ 기록의 플래그 낱말 `0x8000` — 처음 다섯 판에서는 시작 클래스에만 서 있었으나 `working/` 186개에 대니 대부분의 판에서 여러 클래스에(많게는 107개) 서 있었다 — 시작 클래스 표시가 아니다. ⑵ 후보 클래스를 전부 올려(JVM `loadClass`) 부모를 묻기 — 안 쓰는 클래스까지 부팅 때 올리게 되고, 올리다 실패하는 클래스가 부팅을 막을 수 있다.

### 4. 시험 · 게이트

`wie-ktf/src/runtime/java/jvm_support.rs` 에 하나: `test_entry_class_is_the_images_one_instantiable_jlet` — 이미지 자리에 기록 셋을 두고(앞에 «첫 낱말만 닮은» 미끼 하나), 이미지 안의 abstract 부모를 거쳐 Jlet 을 잇는 하나를 고르는지 · 후보가 둘이면 `None` · 인스턴스를 만들 수 있는 것이 없으면 `None` · predicate 가 없으면 `None` · 부모 칸이 홀수면 따라가지 않는지. 변이 셋에 각각 red 를 확인했다(인스턴스 검사 제거 · 부모 걷기 제거 · 홀수 칸 따라가기).

기록 걷기는 `native_classes` 하나로 모았고 `register_static_classes` 가 그 위에 선다. 그 길의 기존 시험(`test_register_static_classes_keeps_live_guest_roots_without_initializing`)은 그대로 green 이다(로더 준비만 `native_loader` 로 뺐다).

게이트: `cargo fmt --all -- --check` 0 · `cargo clippy --all -- -D warnings` 0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` 0 · 같은 것 `-p wie_featurephone` 0 · `cargo +beta clippy --all -- -D warnings` 0 · `RUST_MIN_STACK=4194304 cargo test --all` 1184 passed · 0 failed · 1 ignored(85 묶음) · 엔진 러너 픽스처 여섯 `PASS` rc 0(키로 그리는 둘은 79 · 55 paints).

저장소의 KTF 픽스처 넷(`helloworld_ktf` 등)의 jar 는 맨 jar 로는 여전히 `Main class not found` 다 — 손으로 만든 이미지라 `fn_is_native_class_address` 를 내보내지 않는다. 그래서 끝에서 끝까지 도는 픽스처 시험은 더하지 못했다.

### 5. 이 판은 그 뒤 자기 인증 화면에서 멈춘다 — 풀지 않았다

고친 엔진으로 이 판은 배급사 로고(5초 캡처)를 띄운 뒤 «인증 과정에 에러가 발생했습니다 … 에러코드 : 1001» 화면에서 멈춘다(10초 캡처). 엔진 오류가 아니라 판이 그린 화면이다.

- 그 화면이 뜨기 직전에 판은 `MC_knlGetAccessLevel` 을 부른다. `docs/report/0547` 이 적은 같은 배급사 설치 인증 모듈의 첫 벽(접근 수준 검사 → 아니면 1001)과 같은 모양이다. 시작할 때 `PHONENUMBER` 를 두 번 읽는다. 통신망 호출은 0.
- 확인 실험 하나(커밋 안 함): `PHONENUMBER` 답을 빈 문자열로 바꾸면 이 판은 인증을 건너뛰고 제목 화면까지 간다. 즉 멈춤은 판의 번호 인증이다. 그 답(`01000000000`)은 다른 판 때문에 정해 둔 값이고(`a5490d26c`) 이 회차에 손대지 않았다 — 일괄 인증 우회가 된다.
- 같은 고객센터 문구를 가진 코퍼스 두 판(`468a0d52e618` · `7ec716a0cec9`)은 jar 만으로도 인증 화면 없이 뜬다(§6) — 맨 jar 라서 서는 것이 아니다.
- ★**잠금 해제 행은 더하지 않았다.** 해제는 운영자가 그 판을 이름으로 지시했을 때만 한다(`CLAUDE.md` «게임 파일 무수정 원칙» ⑷ · 선례 0540 · 0547).
- 그 화면에서 키를 누르면 실행이 `Invalid memory access; address: 422672`(`Clet$CletCard` 안)로 끝난다. 잠금 뒤의 길이라 파지 않았다.

그래서 이 신고의 답은 둘로 갈린다. 신고가 싣고 온 오류(엔진이 시작하지 못함)는 이 PR 이 고친다. 이용자가 이 판을 하게 되는 것은 아니다. `recipe.expect` 는 앞의 것만 가른다 — 착지 뒤 재확인이 통과해도 이 판은 여전히 인증 화면에서 선다. 그 판단(«고쳤어요»로 답할지 · 지원하기 어려운 판으로 답할지 · 이 판의 잠금 해제를 지시할지)은 운영자 몫으로 회신에 올렸다.

판정 단계의 빈틈도 하나 보였다: `report-repro.mjs filecheck` 의 잠금 판별(`lockOf`)은 OMA DRM 과 `.class` 안의 단말 검사만 본다. 이 판처럼 `client.bin` 안에 인증 모듈이 든 KTF 판은 `lock=none` 으로 지나간다(이번에는 뜨지도 못해 잴 길이 없었다). 지금 댈 수 있는 판별 규칙을 갖고 있지 않아 제안으로 올리지 않았다.

### 6. 다른 판에 닿는 넓이

- **맨 jar 로 올린 다른 KTF 판**: 코퍼스 꾸러미 일곱의 안쪽 jar 를 스크래치(`mktemp -d` · 돌린 뒤 지움)에 꺼내 jar 만으로 돌렸다.

  | 꾸러미 sha12 | 종류 | 결과 |
  |---|---|---|
  | `1065985081fc` | Java | `PASS` · 42 paints |
  | `52f1f32e3f72` | Java | `PASS` · 63 paints |
  | `ea35907b22a4` | Java | `PASS` · 77 paints |
  | `155972cac664` | Clet | `PASS` · 251 paints |
  | `d9384b388ea5` | Clet | `PASS` · 199 paints |
  | `468a0d52e618` | (종류 안 잼) | `PASS` · 169 paints(zip 으로도 169) |
  | `7ec716a0cec9` | (종류 안 잼) | `PASS` · 246 paints(zip 으로는 240) |

  «전»은 `468a0d52e618` 하나만 돌렸다: `Main class not found` · 0 paints. 나머지 여섯의 전은 코드로 읽으면 같은 줄이다.
- **zip 꾸러미**: `from_archive` 는 손대지 않았다. `register_static_classes` 의 걷기를 함수로 뺀 것은 모든 KTF 판이 지난다 — 위 281개 측정 빌드가 그 길로 떴고(시작 줄까지 274개가 로그를 냈다), zip 두 판은 전과 같은 paints 대로 돌았다.
- **ADF 에 `MClass` 줄이 없는 꾸러미**도 같은 길을 탄다(종전 `Main class not found`). 코퍼스에는 그런 꾸러미가 없다.
- **오류 문구**: 바뀌지 않았다.
- 엔진 계약(WASM export) · 장부(`runtime-adjustments.tsv`) · `compat.json` 변경 0.

### 7. 남는 것

- 후보가 둘인 맨 jar(§3 의 두 판)와 재배치 표가 앞에 붙은 이미지는 jar 만으로는 여전히 뜨지 않는다.
- 맨 jar 는 ADF 의 `DisplaySize` 와 꾸러미의 `P/` 파일도 없이 뜬다 — 화면 크기나 동봉 저장에 기대는 판은 zip 으로 올린 것과 다르게 보일 수 있다. 이 회차에 그런 판을 본 것은 아니다.
- 후속 제안 0.

### 8. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`: 유입 2쌍(BOUNDED · 3회 / 2쌍) · 판단 필요 0건(SUFFIX-ATTACHED). 그 2쌍은 ⑴ 이 회차 기록이 적은 저장소 픽스처 이름 `helloworld_ktf`(게임이 아니라 `test_data/` 의 커밋된 픽스처이고 코퍼스에 같은 이름의 사본이 있다) ⑵ 이 회차가 손댄 `wie-ktf/src/runtime/java/jvm_support.rs` 에 **이미 있던** 주석 한 줄의 판 이름이다(`origin/main` 에 같은 줄이 있다) — 이 회차가 더한 줄(`git diff origin/main...HEAD` 의 `+` 줄)에는 0건이다.

<!-- corpus-name-inflow v1 subjects=5 tree=f3840ec4a2141690 B=3/2 P=3/1 S=0/0 -->
