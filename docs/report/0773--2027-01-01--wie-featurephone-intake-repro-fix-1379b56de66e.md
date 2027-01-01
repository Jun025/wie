## [2027-01-01] 목록 밖 게임 한 판(`1379b56de66e` · KTF · 부팅 실패)을 다시 만들고 고쳤다 — `org.kwis.msf.core.Kernel` 클래스가 없어 `startApp` 에서 끝나던 것 (wie-featurephone-intake-repro-fix-1379b56de66e)

**무엇을**: KTF 의 Java 클래스 `org.kwis.msf.core.Kernel` 을 더했다(`getExecNames` · `load`). 깔린 프로그램은 도는 판 하나뿐이므로 `getExecNames` 는 빈 배열을, `load` 는 음수(`M_E_INVALID` = -9)를 답한다. 그 판을 저장 슬롯에서 들판까지 들어가 10분 노는 키 대본을 남겼다.

**왜**: 발권 `wie-featurephone-intake-repro-fix-1379b56de66e`(`bin/fp-report-autopilot --intake-issue` · 묶음 1개). 이용자가 보관함에 올린, 지원 목록에 없는 판을 판정 도구가 두 번 돌려 두 번 다 `not-yet [boot-fail]` 을 냈다. 계약 = `~/orchestrator/planning/featurephone-catalog-lead-v1.md` §6.

**사용자 영향**: 그 판은 켜자마자 오류로 끝났다. 이제 등급 안내 · 로고 · 제목 · 메뉴를 지나 저장 슬롯의 캐릭터로 들판에 들어가 싸우고, 메뉴 창(캐릭터 · 가방 · 장비 · 스킬 · 퀘스트 · 시스템)이 열리고, 저장이 된다. 새 캐릭터를 만드는 길은 그 판의 서버가 없어 열리지 않는다(§5). `Kernel` 을 부르지 않는 판은 그대로다 — 클래스 하나가 더해졌을 뿐이다.

### 1. 묶음 판정

| 묶음(sha12 · 플랫폼) | 처음 판정 | 다시 만듦 | 쪽 | 처분 |
|---|---|---|---|---|
| `1379b56de66e` · KTF | `not-yet` · `boot-fail` | yes | engine | 고침(§3) |

이 트리의 바이너리는 HEAD 보다 5시간 오래돼 있어 `198a05a4a`(= `origin/main`)로 다시 지은 뒤 돌렸다. 실행은 전부 release `wie_validate` · `WIE_AOT=off` · `build-slot` 임대다.

고치기 전(`node scripts/intake-verify.mjs <묶음> --force --emulated-clock` · `wiePin` = `198a05a4a6f8…`):

```
intake-verify: 1379b56de66e not-yet [boot-fail] 1.4s
verdict not-yet · reasons [boot-fail] · failure.wall = tick error during '…': Fatal error: java.lang.Error @ net/wie/WIPIMIDlet.startApp()V
runs.A: result FAIL · stop error · paints 0 · ticks 8 · java_exceptions.first = java/lang/NoClassDefFoundError: org/kwis/msf/core/Kernel
```

### 2. 원인

실행 기록의 첫 줄이 원인이다 — `load_java_class(org/kwis/msf/core/Kernel) failed`. 그 판의 `startApp` 이 이 클래스를 처음 건드릴 때 엔진이 `NoClassDefFoundError` 를 던지고, 판의 실행기가 그것을 `java.lang.Error` 로 바꿔 끝낸다.

그 판이 `Kernel` 에서 부르는 것은 둘이다(판의 실행 이미지에 든 메서드 참조 · 묶음의 파일을 메모리에서 읽었다): `getExecNames(String, String, String)` 과 `load(String, String[])`. 설치 정보(ADF)의 `ReqLib` 칸이 다른 프로그램 하나를 «함께 깔려 있어야 하는 것» 으로 적고 있고, 고친 엔진의 실행 기록에서 판은 `getExecNames(<그 칸의 ID>, null, null)` 을 한 번 부른다. 빈 배열을 받으면 `load` 를 부르지 않고 그대로 이어 간다 — 라이브러리가 없어도 도는 판이다. 올라온 파일에 그 라이브러리는 들어 있지 않다.

정본(`docs/reference/AromaWIPI_classes.zip` · `AromaWIPI_javadoc.zip` 의 `org/kwis/msf/core/Kernel`)은 이 클래스를 `MC_knl*` 프로그램 호출의 Java 얼굴로 적는다. C 쪽은 같은 물음에 이미 답하고 있었다 — `MC_knlGetExecNames` 는 0개, `MC_knlExecute` 는 `M_E_INVALID`(`wie-wipi-c/src/api/kernel.rs`). Java 쪽에는 클래스가 통째로 없었다.

### 3. 고친 것

- **`wie-wipi-java/src/classes/org/kwis/msf/core/kernel.rs`**(새 파일) · `core.rs` · `lib.rs`(등록 67 → 68): `Kernel.getExecNames` 는 길이 0 의 `String[]`(null 이 아니다 — 판이 길이를 읽는다), `Kernel.load` 는 -9. 둘 다 `warn` 으로 인자를 찍는다. 정본의 나머지 11개 메서드(`execute` · `mLoad` · `getPrgID` …)는 넣지 않았다 — 부른 판이 없다. 없는 메서드는 없는 클래스와 같은 자리에서 판을 세우므로, 부르는 판이 나오면 그때 더한다(파일 머리의 `ponytail:` 주석).
- 한 판 전용 행이 아니다(해시 · AID 로 고르는 표 0 · 장부 `docs/contracts/runtime-adjustments.tsv` 무변경 · 게임 파일 무접촉). WASM 내보내기 표면은 그대로다(엔진 계약 무변경).
- 실기의 답과 같은가: 실기에는 그 라이브러리가 깔려 있었을 것이고 `getExecNames` 가 이름을, `load` 가 프로그램 ID 를 돌려줬을 것이다. 여기서는 «안 깔려 있다» 가 사실이고, 그 판은 그 답으로도 돈다. 라이브러리가 하던 일이 무엇인지는 모른다(§5).

**회귀 시험** `wie-wipi-java` `classes::org::kwis::msf::core::kernel::tests::no_program_is_installed_beside_the_running_title`: 클래스가 풀리고 · `getExecNames("…", null, null)` 이 null 아닌 길이 0 배열 · `load` 가 음수. 클래스 등록을 빼면 red 다(클래스를 못 찾는다).

### 4. 직접 해 본 것 · 키 대본

고친 엔진으로 대본 없이 같은 명령을 돌리면 `needs-play [play-not-reached]` 이다 — 부팅 · 화면 · 키 · 소리는 ok 이고, 도구의 기본 키 순환이 370초까지 들판에서 싸우다가 게임 안 도움말 창에 들어가 나오지 못했다(서로 다른 화면 12 · 마지막 새 화면 370초 · 멈춤 230초). 도움말은 CLR 로 닫힌다 — 엔진 문제가 아니라 기본 키의 한계다.

그래서 캡처를 한 장씩 보며 키를 놓았다(`scripts/play-step.mjs` · 에뮬레이션 시계):

- 등급 안내 → 로고 → 제목 → 메뉴(새로하기 · 이어하기 · 월드접속 · 환경설정 · 도움말 · 요금안내 · 게임종료).
- **이어하기** → 슬롯 1(올라온 파일에 저장이 들어 있다 · 레벨 5) → 들판. 캐릭터의 HP 가 23/165 라 그대로 걸으면 12초 안에 죽고 제목으로 돌아간다 — 물약(0) 셋을 먼저 쓴다.
- 들판: 2 · 4 · 6 · 8 이동, 5 공격, 1 스킬, `*` 미니맵, CLR 메뉴(캐릭터 · 가방 · 장비 · 스킬 · 퀘스트 · 시스템). 괴물을 잡으면 상자가 떨어진다. 시스템 → 세이브 → 예 는 오류 없이 시스템 메뉴로 돌아온다.
- **새로하기** → 빈 슬롯 → 캐릭터 만들기 → 확인 → «네트워크에 접속 하시겠습니까?» — §5.

**대본** `docs/keys/ktf-1379b56de66e-field.keys`(키 이름뿐): 위 길로 들판에 들어가 싸움 사이에 미니맵 · 걷기 둘 · 메뉴 창들을 56초 간격으로 연다. 간격을 둔 이유는 도구의 진도 정책이다 — 60초 동안 새 화면이 없으면 탈출 키를 끼워 넣고, 끼운 키 하나가 그 뒤의 모든 키를 어긋나게 한다(첫 판은 5개가 끼어 멈춤 180초 · 문턱 200초였다). 지금 판은 끼운 키 0 이다. `docs/keys/clock.tsv` 에 `emulated` 행을 더했다 — `scripts/key-replay-stability.mjs` 3회: `3/3 same screen · 3/3 same pixels · 725/725×3 · PASS×3`.

고친 뒤(`node scripts/intake-verify.mjs <묶음> --force --emulated-clock --keys docs/keys/ktf-1379b56de66e-field.keys` · `wiePin` = `f3528fc75dec…` = 고친 커밋):

```
intake-verify: 1379b56de66e playable 126.8s
verdict playable · reasons [] · axes boot ok · render ok · input ok · longplay ok · sound ok · speed ok · progress ok
play: reached true · by recipe · window 600 · last_new 570 · stall 30 · distinct_screens 25 · clock emulated
long: stuck false · record L · distinct_screens 16
runs.P: stall_escapes 0 · relaunches 0 · java_exceptions 0 · input_steps 808   runs.L: java_exceptions 0 · 소리 재생 89
row_check [] · failure null
```

### 5. 고치지 않은 것 · 모르는 것

- **새로하기의 «예»**: 접속을 묻는 창에서 «예» 를 누르면 판의 키 처리기가 `StringIndexOutOfBoundsException: begin 0, end 4, length 0` 으로 끝나고, 그 창은 그 뒤 어떤 키(오른쪽 + 확인 · CLR 두 번)에도 바뀌지 않는다 — 판을 닫아야 한다. 직전에 판이 `HandsetProperty.getSystemProperty` 로 `WIPISTANDARDVERSION` · `PHONEMODEL` · `PHONENUMBER` 를 읽는다. Java 쪽은 `PHONEMODEL` 에 `""` 를, C 쪽 `MC_knlGetSystemProperty` 는 `"Emulator"` 를 답한다. Java 쪽도 `"Emulator"` 로 답하게 한 임시 빌드(커밋 0)에서는 예외가 없고 판이 스스로 «서버와의 접속이 끊어졌습니다 … 메인 메뉴로 이동합니다» 를 띄운 뒤 메뉴로 돌아왔다. 이 PR 에 넣지 않았다 — 처음 판정의 원인이 아니고, 코퍼스의 17판(`working/ktf` 9 · `broken/ktf` 4 · `broken/lgt` 4 · 같은 판의 사본 둘은 한 번만 셌다)이 Java 로 `PHONEMODEL` 을 읽는 문자열을 갖고 있어 그 판들의 전 · 후 재측이 따라와야 한다. 후속 제안 1건(`docs/worklog/2027-01-01-wie-featurephone-intake-repro-fix-1379b56de66e.json`).
- 어느 쪽이든 새 캐릭터는 만들어지지 않는다 — 그 판이 서버에 묻는다. 그 판을 처음 하는 사람이 저장 없이 할 수 있는 길은 보지 못했다.
- `ReqLib` 의 라이브러리가 실기에서 무슨 일을 했는지 모른다. 저장에서 이어 한 20여 분(대본 · 기본 키 · 장주행)에는 그것이 없어서 달라진 화면을 보지 못했다.
- 대본 없는 재판정은 `needs-play` 다 — `bin/fp-report-autopilot` 이 머지 뒤 이 묶음을 대본 없이 다시 돌리면 그 값이 나온다. 대본을 주면 `playable` 이다.
- 캐릭터 창은 대본의 «새 화면» 으로 세지 않았다 — 메뉴가 닫힐 때의 화면 전환(검은 바탕에 띠 한 줄)이 16×16 격자에서 그 창과 8칸 안이다.

### 6. 게이트

`cargo fmt --all -- --check` rc 0 · `cargo clippy --all -- -D warnings` rc 0 · wasm32 두 줄 rc 0 · `RUST_MIN_STACK=4194304 cargo test --all` rc 0(1228 passed · 0 failed) · `cargo +beta clippy --all -- -D warnings` rc 0. 엔진 러너 픽스처 6개 전부 `PASS`.

### 7. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`: 유입 3건(BOUNDED · 3회 / 3쌍) · 판단 필요 0건(SUFFIX-ATTACHED). 셋 다 게임 이름이 아니다 — `docs/reference/` 에 이미 추적되는 정본 묶음 두 개의 파일 이름이고, §2 와 `kernel.rs` 의 주석이 그 경로를 적은 자리다. 이 회차의 판은 문서 · 커밋 · PR 어디에서도 sha256 앞 12자로만 적었다.

<!-- corpus-name-inflow v1 subjects=8 tree=eee14000688f5834 B=3/3 P=0/0 S=0/0 -->
