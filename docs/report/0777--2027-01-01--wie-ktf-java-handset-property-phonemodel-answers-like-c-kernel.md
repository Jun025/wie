## [2027-01-01] Java `HandsetProperty` 가 `PHONEMODEL` 에 C 쪽과 같은 답을 준다 — KTF 판 `1379b56de66e` 의 접속 창이 굳지 않는다 (wie-ktf-java-handset-property-phonemodel-answers-like-c-kernel)

**무엇을**: Java 의 `HandsetProperty.getSystemProperty("PHONEMODEL")` 이 `""` 대신 `"Emulator"` 를 답한다 — C 쪽 `MC_knlGetSystemProperty` 가 같은 물음에 주던 값이다. 값은 `wie_backend::PHONE_MODEL` 하나로 두고 두 곳이 그것을 읽는다. 단위 시험 1.

**왜**: 발권 `wie-ktf-java-handset-property-phonemodel-answers-like-c-kernel`(`docs/report/0773` §5 의 후속 · 카드 `docs/worklog/2027-01-01-wie-featurephone-intake-repro-fix-1379b56de66e.json#p0`). 그 판의 새로하기 → 캐릭터 만들기 → 접속 «예» 에서 키 처리기가 `StringIndexOutOfBoundsException: begin 0, end 4, length 0` 으로 끝나고 창이 닫히지 않았다.

**사용자 영향**: 그 판에서 «예» 를 눌러도 창이 굳지 않는다. 판이 스스로 «서버와의 접속이 끊어졌습니다 … 메인 메뉴로 이동합니다» 를 띄우고, 확인을 누르면 메뉴로 돌아온다. 새 캐릭터는 여전히 만들어지지 않는다(그 판의 서버가 없다). 그 값을 Java 로 읽는 문자열을 가진 코퍼스 17판은 전후가 같았다(§4).

### 1. 고친 것

| 파일 | 내용 |
|---|---|
| `wie-backend/src/lib.rs` | `pub const PHONE_MODEL: &str = "Emulator";` |
| `wie-wipi-c/src/api/kernel.rs` | `"PHONEMODEL" => wie_backend::PHONE_MODEL`(값 그대로 · 버퍼 길이 시험도 그 상수로) |
| `wie-wipi-java/…/handset/handset_property.rs` | `"PHONEMODEL" => wie_backend::PHONE_MODEL`(종전 `_ => ""`) + 시험 `test_phone_model_is_what_the_c_kernel_answers` |

두 크레이트가 함께 기대는 크레이트는 `wie-util` 과 `wie-backend` 둘이고, 단말의 답이므로 `wie-backend` 에 두었다. 한 판 전용 행 0(장부 `runtime-adjustments.tsv` 무변경) · 게임 파일 무접촉 · 엔진 계약(WASM 내보내기) 무변경.

시험은 상수가 아니라 글자 `"Emulator"` 와 견준다 — 17판을 다시 잰 값이 그 글자이기 때문이다. 되돌리면 붉다(`"PHONEMODEL" => ""` 로 바꿔 돌린 출력):

```
test classes::org::kwis::msp::handset::handset_property::test::test_phone_model_is_what_the_c_kernel_answers ... FAILED
  left: ""
 right: "Emulator"
test result: FAILED. 3 passed; 1 failed; 0 ignored; 0 measured; 91 filtered out
```

### 2. 같은 표에서 C 와 Java 의 답이 다른 키

C = `wie-wipi-c/src/api/kernel.rs` `get_system_property` · Java = `handset_property.rs` `get_system_property`. C 는 모르는 키에 `M_E_INVALID`(-9)를, Java 는 `""` 를 답한다.

| 키 | C | Java(이 PR 뒤) | 처분 |
|---|---|---|---|
| `PHONEMODEL` | `"Emulator"` | `"Emulator"`(종전 `""`) | 고침 — 병의 근거 §3 |
| `PHONENUMBER` | `"01000000000"` | `"01000000000"` | 같다 |
| `VOLUMELEVEL` | `"3"` | `"3"` | 같다 |
| `MIN` | `"01000000000"` | `""` | 그대로 |
| `RSSILEVEL` | `"30"` | `""` | 그대로 |
| `BATTERYLEVEL` | `"100"` | `""` | 그대로 |
| `MEDIADEVICES` | `"Yamaha_MA3"` | `""` | 그대로 |
| `ANNUN_CALL` · `ANNUN_SMS` · `ANNUN_SILENT` · `ANNUN_ALARM` · `ANNUN_SECURITY` | `"0"` | `""` | 그대로 |
| `CURRENTCH` · `AIRPLANE_MODE` · `ROAMING_AREA` · `DS_LOCK` | `"0"` | `""` | 그대로 |
| `VIBRATORLEVEL` | -9(표에 없음) | `"0"` | 그대로 |
| 그 밖(예: `WIPISTANDARDVERSION`) | -9 | `""` | 그대로 |

«그대로» 인 줄은 답이 갈라져 있지만 그것이 병이라는 근거를 이번 회차에 보지 못했다. 이번에 돌린 실행에서 Java 판이 실제로 읽은 키는 §4 의 끝에 있다.

### 3. 그 창 — `1379b56de66e` 전후

같은 키 · 같은 시계(`--emulated-clock` · `WIE_AOT=off` · release `wie_validate`). 엔진은 PR 791 의 head `f1a51f3d7` 와 그 위에 이 PR 의 세 파일을 얹은 것이다(`git diff --name-only f1a51f3d7 origin/main -- . ':!docs'` 0 파일 — 지금의 `origin/main` 과 코드가 같다). 키(이름뿐):

```
WAIT:6 OK:5 OK:5 OK:4 LEFT:3 OK:4 RIGHT:2 OK:4 DOWN:1 DOWN:1 DOWN:1 DOWN:2 OK:4 OK:5 WAIT:6 OK:5
```

등급 안내 → 로고 → 제목 → 메뉴(이어하기) → 왼쪽(새로하기) → 슬롯 고르기 → 오른쪽(빈 슬롯) → 캐릭터 만들기 → 아래 네 번(확인) → 접속을 묻는 창 → «예» → 6초 기다림 → 확인.

| | 고치기 전 | 고친 뒤 |
|---|---|---|
| 결과 줄 | `PASS` · `deadline` · 키 14/14 · paints 825 | `PASS` · `deadline` · 키 14/14 · paints 846 |
| `java_exceptions` | count 1 · `java/lang/StringIndexOutOfBoundsException: begin 0, end 4, length 0` | count 0 |
| `PHONEMODEL` 읽기(실행 기록) | 1 | 1 |
| 걸음 00 ~ 13(접속 창까지)의 화면 | 열네 장이 두 빌드에서 바이트까지 같다 | |
| 14 «예» | `2b344dbb37c8` | `68d93a7d9781`(«에러발생 — 서버와의 접속이 끊어졌습니다. 메인 메뉴로 이동합니다.») |
| 15 기다림 | `549fbe6c266b`(접속 창 그대로) | `68d93a7d9781`(같은 안내) |
| 16 확인 | `549fbe6c266b`(접속 창 그대로) | `fe892286074c`(메뉴 — 걸음 04 의 메뉴와 같은 바이트) |

화면은 걸음마다 직접 열어 보았다. 고치기 전의 마지막 화면은 «네트워크에 접속 하시겠습니까?» 창이고, 고친 뒤의 마지막 화면은 제목 아래 «이어하기» 가 놓인 메뉴다. 판이 그 길에서 읽는 것은 `WIPISTANDARDVERSION` · `PHONEMODEL` · `PHONENUMBER` 각 1회다(두 빌드 같음).

캡처(저장소 밖 · 이 Mac): `~/orchestrator/reports/evidence/wie-ktf-java-handset-property-phonemodel-answers-like-c-kernel/before/` · `…/after/` — 걸음마다 한 장(`1379b56de66e__NN_<키>.png`) · `last.png` · `result.json`. 메뉴로 돌아온 장 = `after/1379b56de66e__16_OK.png`(= `after/last.png`).

### 4. 코퍼스 17판 전후

대상: 실행 이미지에 `HandsetProperty` 클래스 이름과 `PHONEMODEL`(UTF-16)을 함께 가진 판 — `working/ktf` 9 · `broken/ktf` 4 · `broken/lgt` 4(메모리에서 읽어 셌다 · 0773 의 수와 같다). `PHONEMODEL` 을 ASCII 로만 가진 판(C 로 읽는 판)은 대상이 아니다 — C 쪽 답은 바뀌지 않았다.

도구: `bash scripts/census-drive.sh --bin <전> --beside <후> …`(`playability-census.mjs` 의 짝 — 두 빌드가 같은 순간에 같은 판을 돈다) · 탐침은 `--only probe --probe-clock emulated`(A = 27키 30초 · B = 키 없이 30초), 장주행은 `--only long --titles`(판마다 `600 - emulated` · 장주행 키 묶음 60번). 전 = `f1a51f3d7`, 후 = 그 위에 이 PR.

| 자리 | sha12 | 탐침 A(전 = 후) | 탐침 B(전 = 후) | 장주행 600초(전 = 후) | 같은 화면(A · B · 장) |
|---|---|---|---|---|---|
| working/ktf | `17ed9c29ae4d` | PASS · 27/27 · paints 427 · ticks 118121 · 예외 0 | PASS · paints 279 · ticks 141191 · 예외 0 | 854/900 · paints 82 · ticks 3082572 · 예외 0 | 28/28 · 30/30 · 29/29 |
| working/ktf | `36b82cb67723` | PASS · 27/27 · paints 300 · ticks 182033 · 예외 0 | PASS · paints 300 · ticks 182752 · 예외 0 | 854/900 · paints 6000 · ticks 3657304 · 예외 0 | 28/28 · 30/30 · 29/29 |
| working/ktf | `5bff8d2168f7` | PASS · 27/27 · paints 518 · ticks 177303 · 예외 4 | PASS · paints 518 · ticks 179528 · 예외 0 | 854/900 · paints 10342 · ticks 3537986 · 예외 0 | 28/28 · 30/30 · 29/29 |
| working/ktf | `689c491586b9` | 스스로 끝남 · 5/27 · paints 111 · ticks 10768 · 예외 2 | PASS · paints 739 · ticks 34172 · 예외 0 | 스스로 끝남 · 5/900 · paints 126 · ticks 11418 · 예외 2 | 5/5 · 30/30 · 0/0 |
| working/ktf | `6e5a1f88f0c0` | PASS · 27/27 · paints 345 · ticks 2758 · 예외 0 | PASS · paints 345 · ticks 2759 · 예외 0 | 854/900 · paints 6897 · ticks 55172 · 예외 0 | 28/28 · 30/30 · 29/29 |
| working/ktf | `85e94babc247` | PASS · 27/27 · paints 250 · ticks 199313 · 예외 2 | PASS · paints 250 · ticks 199411 · 예외 1 | 854/900 · paints 5000 · ticks 3968599 · 예외 2 | 28/28 · 30/30 · 29/29 |
| working/ktf | `8cff5587290d` | PASS · 27/27 · paints 968 · ticks 74955 · 예외 2 | PASS · paints 969 · ticks 75002 · 예외 2 | 854/900 · paints 16019 · ticks 2261239 · 예외 4 | 28/28 · 30/30 · 29/29 |
| working/ktf | `951830e5fb38` | PASS · 27/27 · paints 216 · ticks 199662 · 예외 0 | PASS · paints 55 · ticks 223143 · 예외 0 | 854/900 · paints 2044 · ticks 4324422 · 예외 0 | 28/28 · 30/30 · 29/29 |
| working/ktf | `e538cbb4e687` | PASS · 27/27 · paints 600 · ticks 71083 · 예외 0 | PASS · paints 600 · ticks 71234 · 예외 0 | 854/900 · paints 12000 · ticks 1420334 · 예외 0 | 28/28 · 30/30 · 29/29 |
| broken/ktf | `704839f1a6c8` | PASS · 27/27 · paints 273 · ticks 52313 · 예외 0 | PASS · paints 250 · ticks 51161 · 예외 0 | 854/900 · paints 2812 · ticks 1163618 · 예외 0 | 28/28 · 30/30 · 29/29 |
| broken/ktf | `8bfd08fe4370` | PASS · 27/27 · paints 254 · ticks 52117 · 예외 0 | PASS · paints 250 · ticks 51161 · 예외 0 | 854/900 · paints 3479 · ticks 1170281 · 예외 0 | 28/28 · 30/30 · 29/29 |
| broken/ktf | `8c8b11508cf5` | PASS · 27/27 · paints 799 · ticks 83836 · 예외 0 | PASS · paints 799 · ticks 85035 · 예외 0 | 854/900 · paints 15997 · ticks 1661107 · 예외 5 | 28/28 · 30/30 · 29/29 |
| broken/ktf | `d448aee68157` | PASS · 27/27 · paints 485 · ticks 122969 · 예외 0 | PASS · paints 485 · ticks 122981 · 예외 0 | 854/900 · paints 10365 · ticks 2246199 · 예외 0 | 28/28 · 30/30 · 29/29 |
| broken/lgt | `517ed32c92d6` | PASS · 27/27 · paints 389 · ticks 161967 · 예외 5 | PASS · paints 250 · ticks 199471 · 예외 1 | 854/900 · paints 5687 · ticks 3803758 · 예외 38 | 28/28 · 30/30 · 29/29 |
| broken/lgt | `70d709c40e10` | PASS · 27/27 · paints 821 · ticks 46959 · 예외 1 | PASS · paints 834 · ticks 47408 · 예외 1 | 854/900 · paints 16664 · ticks 935043 · 예외 9 | 28/28 · 30/30 · 29/29 |
| broken/lgt | `73f3a21e981c` | PASS · 27/27 · paints 725 · ticks 114176 · 예외 3 | PASS · paints 665 · ticks 125631 · 예외 0 | 854/900 · paints 12804 · ticks 2642855 · 예외 3 | 28/28 · 30/30 · 29/29 |
| broken/lgt | `b475b6399684` | PASS · 27/27 · paints 798 · ticks 76525 · 예외 1 | PASS · paints 798 · ticks 72419 · 예외 1 | 854/900 · paints 15991 · ticks 1527533 · 예외 1 | 28/28 · 30/30 · 29/29 |

칸마다 값이 하나인 것은 전과 후가 같아서다: 51쌍(17판 × 탐침 A · 탐침 B · 장주행) 전부에서 결과 · 멈춘 까닭 · 들어간 키 수 · paints · ticks · 예외 수 · 첫 예외 문구가 같고, 찍힌 화면(탐침은 걸음마다 · 장주행은 20초마다)이 바이트까지 같다. **퇴행 0 · 달라진 판 0** — 열어 볼 «달라진 화면» 이 없었다. 호스트 load1 은 탐침 10 ~ 12 · 장주행 5 ~ 21 이었고, 에뮬레이션 시계라 결과에 들어가지 않는다.

- 장주행 칸의 `854/900` 은 600초 안에 들어간 키 수이고, 도구는 그 줄을 `UNMEASURED` · `deadline` 이라 부른다(준 키를 다 넣기 전에 시간이 끝난 줄의 이름 — 전후가 같다).
- `689c491586b9` 는 키 5개 뒤 스스로 끝난다(전후 같음 · 다시 띄움 1회 포함). 이 판의 장주행에는 20초 화면이 없다.
- 예외는 전부 전후 같은 수 · 같은 첫 문구다(`FileNotFoundException` · `SchemeNotFoundException: Network is not supported` · `NullPointerException: byte array is null`) — 이 PR 이 만들지도 없애지도 않았다.

**그 길에서 모델 이름을 실제로 읽었는가.** 짝 도구는 실행 기록의 끝 200줄만 남기므로, 고친 빌드로 같은 인자의 실행을 한 번 더 돌려 `HandsetProperty.getSystemProperty` 의 키를 셌다(ticks · paints 가 위 표의 값과 17판 × 2 전부 같다 — 같은 실행이다).

| sha12 | 탐침 A 30초에 읽은 키 · 횟수 | 장주행 600초에 읽은 키 · 횟수 |
|---|---|---|
| `17ed9c29ae4d` | `PHONEMODEL` 1 | `PHONEMODEL` 1 |
| `36b82cb67723` | 없음 | 없음 |
| `517ed32c92d6` | `PHONEMODEL` 1 · `PHONENUMBER` 1 | `PHONEMODEL` 1 · `PHONENUMBER` 1 |
| `5bff8d2168f7` | `PHONEMODEL` 1 | `PHONEMODEL` 1 |
| `689c491586b9` | `PHONEMODEL` 2 | `PHONEMODEL` 2 |
| `6e5a1f88f0c0` | 없음 | 없음 |
| `704839f1a6c8` | `PHONEMODEL` 10 · `VOLUMELEVEL` 2 | `PHONEMODEL` 5 · `VOLUMELEVEL` 1 |
| `70d709c40e10` | `PHONEMODEL` 1 | `PHONEMODEL` 1 |
| `73f3a21e981c` | 없음 | 없음 |
| `85e94babc247` | `PHONEMODEL` 1 · `PHONENUMBER` 1 | `PHONEMODEL` 1 · `PHONENUMBER` 1 |
| `8bfd08fe4370` | `PHONEMODEL` 10 · `VOLUMELEVEL` 2 | `PHONEMODEL` 5 · `VOLUMELEVEL` 1 |
| `8c8b11508cf5` | `PHONEMODEL` 1 · `PHONENUMBER` 1 | `PHONEMODEL` 1 · `PHONENUMBER` 1 |
| `8cff5587290d` | 없음 | 없음 |
| `951830e5fb38` | `PHONEMODEL` 1 | `PHONEMODEL` 1 |
| `b475b6399684` | `PHONEMODEL` 7 · `PHONENUMBER` 1 | `PHONEMODEL` 7 · `PHONENUMBER` 1 |
| `d448aee68157` | `PHONEMODEL` 1 | `PHONEMODEL` 1 |
| `e538cbb4e687` | `PHONEMODEL` 1 | `PHONEMODEL` 1 |

- **17판 가운데 13판이 이 길에서 `PHONEMODEL` 을 1 ~ 10회 읽는다.** 그 13판이 `""` 를 받던 때와 `"Emulator"` 를 받는 지금 tick 하나까지 같은 실행을 한다 — 받은 이름으로 길을 가르지 않는다(적어도 이 길에서는).
- 4판(`36b82cb67723` · `6e5a1f88f0c0` · `73f3a21e981c` · `8cff5587290d`)은 이 길에서 그 값을 읽지 않는다. 이 4판의 «같다» 는 «읽는 자리에 가지 않았다» 이지 «읽어도 같다» 가 아니다(§6).
- Java 판이 이 실행들에서 읽은 키는 `PHONEMODEL` · `PHONENUMBER` · `VOLUMELEVEL` 셋뿐이고, `1379b56de66e` 는 여기에 `WIPISTANDARDVERSION` 을 더 읽는다(§3). §2 의 «그대로» 키 가운데 이번에 Java 로 읽힌 것은 `WIPISTANDARDVERSION` 하나이고, 그 답(`""`)으로 생긴 예외는 보지 못했다.

### 5. 검증

- 게이트(`origin/main` `8e1864c41` 위 · 커밋마다 돌렸고 아래는 마지막 코드 변경 — 주석의 연번 — 뒤의 트리에서 나온 값): `cargo fmt --all -- --check` rc=0 · `cargo clippy --all -- -D warnings` rc=0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` rc=0 · 같은 줄 `-p wie_featurephone` rc=0 · `RUST_MIN_STACK=4194304 cargo test --all` rc=0(`test result` 줄 합 1229 passed · 0 failed) · `cargo +beta clippy --all -- -D warnings` rc=0.
- 엔진 러너: `draw_j2me.jar` · `helloworld_ktf.zip` · `helloworld_lgt.zip` · `keydraw_ktf.zip` · `keydraw_lgt.zip`(`--inject --expect-last-frame`) · `text_j2me.jar`(`--timeout 5`) 여섯 `"result":"PASS"` · rc=0.
- 이 회차 동안 PR 791 과 792 가 `main` 에 들어왔다. 브랜치는 push 전이라 `origin/main` 으로 빨리 감았고(커밋 0 이던 때), 게이트는 그 뒤 다시 돌린 값이다. 회차 기록 연번은 세 번 옮겼다 — 792 가 `0774` 를, 794 가 `0775` 를, 795 가 `0776` 을 먼저 claim 해 `0777` 이다. 코드 주석은 연번 대신 판의 sha12 와 날짜를 적는다(그 파일의 다른 주석과 같은 꼴 — 연번이 다시 밀려도 코드를 고치지 않는다).

### 6. 한계

- 17판의 «같다» 는 기본 키(27키 탐침 · 장주행 키 묶음)로 간 길에서의 값이다. 13판은 그 길에서 모델 이름을 읽고도 같았고, 4판은 그 길에서 읽지 않았다(§4) — 그 4판이 손으로만 가는 자리에서 이름을 읽어 길을 가르는지는 이 표가 보지 못한다. `1379b56de66e` 가 바로 그런 판이었다(읽는 자리가 새로하기의 접속 창이다).
- 새 캐릭터 만들기는 그 판의 서버가 없어 열리지 않는다 — 이 PR 은 창이 굳는 것만 없앤다.
- 답이 갈라진 나머지 키(§2)는 그대로다.

### 7. 게임 파일명 유입

- 이 문서 · 커밋 · PR 본문 · 이용자 소식에 게임 이름 0 · sha256 전체 0(앞 12자만) · 게임 바이트 0. 화면 문구는 판 이름이 들어 있지 않은 안내문만 옮겼고, 제목 화면의 글자와 판권사 이름은 옮기지 않았다. `1379b56de66e` 는 코퍼스 밖 파일이라 도구의 이름 목록에 없다 — 그 판의 이름이 없다는 것은 손으로 확인한 것이다(`git diff origin/main...HEAD` 에서 제목 · 제작사 이름을 찾은 줄 0).
- `node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 6파일 · 파일 전체를 읽는다): BOUNDED 38회 / 9쌍 · PREFIX-EMBEDDED 0회 / 0쌍 · 판단 필요 0건(SUFFIX-ATTACHED 0회 / 0쌍). 9쌍 가운데 게임 이름이 새로 들어온 것은 0 이다 — 6쌍은 이 문서 §5 가 적은 저장소 픽스처 이름(`test_data/` 의 여섯 파일 · 게임이 아니다)이고, 1쌍은 바로 이 줄이 두 번 옮겨 적은 낱말 `resource` 이고, 2쌍은 `wie-wipi-c/src/api/kernel.rs` 에 종전부터 있던 글이다: 낱말 `resource` 29회(함수 · 시험 이름)와 종전 주석 한 줄에 든 한 판의 이름 1회. 이 PR 이 그 파일에서 고친 것은 `PHONEMODEL` 두 줄(4 줄의 diff)뿐이고 그 줄들에는 둘 다 없다.

<!-- corpus-name-inflow v1 subjects=6 tree=21f9220e245ed57d B=38/9 P=0/0 S=0/0 -->
