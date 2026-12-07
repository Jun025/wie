## [2026-12-07] LGT `atoi` 가 C 처럼 앞쪽 수만 읽는다 — «게임문의» 에서 `Invalid memory access; address: 393216` 으로 멈추던 LGT 한 판(`a23f3c9fc2cb`)이 다시 돈다 (wie-lgt-a23f3c9fc2cb-key-invalid-memory-access-regression-bisect-fix)

**무엇을**: `wie-lgt/src/runtime/stdlib.rs` 의 호스트 `atoi` 를 Rust `str::parse`(문자열 전체가 수일 때만 값) 에서 `strtol` 이 이미 쓰는 `parse_long(…, 10)`(공백 · 부호 · 앞쪽 숫자) 으로 바꿨다. 바이트를 그대로 읽으므로 `String::from_utf8(..).unwrap()` 의 panic 도 함께 없어졌다. SVC 표를 거치는 단위 시험 한 건을 더했다. 엔진의 다른 곳 · `compat.json` 은 바꾸지 않았다(그 행은 이미 `playable` 이다).

**왜**: fpperf F2 재측(otterpebble)이 이 판을 «엔진 퇴행 1판» 으로 지목했다 — 첫 화면 뒤 약 14초 · 19번째 키에서 `net.wie.WieError: Invalid memory access; address: 393216`(`CletWrapperCard.keyNotify` ← `CardCanvas.keyPressed`). 라이브도 같은 엔진 핀이라 그 판은 지금 플레이 중 멈춘다.

**사용자 영향**: 그 판의 첫 메뉴에서 «게임문의» 를 눌러도 멈추지 않고 문의 화면이 열린다. LGT 의 다른 판은 `atoi` 에 «수 + 다른 글자» 를 넘길 때만 값이 0 에서 C 의 값으로 바뀐다(아래 §4).

### 1. 재현 — 네이티브 · origin/main `ff9b0a28d`

release `wie_validate` · `WIE_AOT=off` · census 의 long 키 순환(`LONG_KEYS` 를 되풀이한 키 파일 · `--relaunch 1`).

| 실행 | 결과 |
|---|---|
| 30초 A 탐침(27키) | PASS — 키 27개로는 그 메뉴 항목까지 가지 않는다 |
| long 키 순환 60초 | `FAIL · stop=error · 34/90키 · 25.8초` · 3회 모두 같은 키(`34_OK`) |

F2 의 «19번째 키» 는 브라우저 셸의 키 순환 수이고, 네이티브에서는 34번째 키다. 화면으로 확인했다 — 33번째 키에서 커서가 «게임문의» 에 있고 34번째 OK 에서 멈춘다.

### 2. 원인 — `atoi("7\r")` 가 0 이었다

`RUST_LOG=wie_wipi_c=debug,wie_lgt=debug` 로 멈추기 직전을 읽었다.

```text
keyNotify(…, 1, -5)                       # OK
MC_knlGetResourceID("data/Describ0.dat")  → 6073 바이트
MC_knlGetResource(…)                      # CRLF 글 자원
atoi(…) × 23                              # 줄 앞의 수
MC_knlCalloc(0xffffeb21)                  → NULL(힙 부족)
→ Invalid memory access; address: 393216
```

`atoi` 에 넘어간 문자열을 찍는 임시 빌드(커밋하지 않았다)로 23회 전부를 봤다: `"1\r"` ~ `"9\r"` 각 2회 · `"10"` · `"11"` 각 2회 · `"0 "` 1회. 옛 구현은 `\r` · 공백이 붙은 19회를 전부 0 으로 돌렸고 C 의 값은 1 ~ 9 다. 고친 빌드에서는 같은 자리에서 `MC_knlCalloc(0xffffeb21)` 가 나오지 않고 «게임문의» 창이 글과 함께 그려진다(증적 화면 `fix_34_OK.png`).

이 판이 그 수로 무엇을 하는지는 읽지 않았다(디스어셈블 0). 확인한 것은 «C 의 `atoi` 값을 주면 그 큰 할당 · NULL 쓰기가 사라진다» 까지다.

### 3. bisect — 첫 bad 는 #666 이지만 고칠 자리는 아니다

`git bisect --first-parent` · `cda170ea`(good) .. `origin/main`(bad) · 걸음마다 release 빌드 + 60초 long 키 순환.

| 커밋 | 결과 |
|---|---|
| `2479888bf` · `7c3d710d8` · `9ebff1923` · `21b29885e` | `Invalid memory access` · 34/90키 · 25.8초 |
| `041622f02` · `294e6643a` | deadline · 82/90키 · 예외 0 |

첫 bad = `21b29885e`(#666 «ARM 해석기 2차» — `Cpu::step` 을 실행 루프 안으로 펴고 r0–r7 · PC · CPSR 은 뱅크 표를 거치지 않는다). 그 커밋은 레지스터 값을 바꾸지 않는다(`the_inner_loop_routine_computes_what_it_did_before` · `the_slot_of_every_register_is_the_table_s` 가 잠근다). 바뀐 것은 속도다:

- 앞 커밋 `294e6643a` 의 60초 실행은 30 ~ 32번째 키에서 화면이 «사행성» 표식에 머물러 있다가 33번째 키에서야 메뉴로 온다. 키는 벽시계로 들어가니 메뉴 커서가 한 칸 어긋나 «게임문의» 를 누르지 않았다.
- 그 앞 커밋에 «게임문의» 까지 가는 키(`LONG_KEYS` × 2 + `OK UP UP OK` + `UP UP OK`)를 주면 `37/37키 · 28.9초` 에 같은 호출(`MC_knlCalloc(0xffffeb21)`)과 같은 오류로 멈춘다.

그래서 #666 은 되돌리지 않았다. #666 이 줄인 자 `interpreter_cost_per_instruction` 은 이 head 에서 **5.54 ns / 게스트 명령**이다(0634 의 값 8.3 → 5.7 · 이 PR 의 `patches/` · `wie-core-arm/` diff 0).

`atoi` 는 2026-08-30 크레이트 이름을 바꾼 커밋 `49db51712` 때부터 이 모양이다. 12-02 전수(핀 `cda170ea`)가 이 판을 통과시킨 것도 같은 이유다 — 키 순환이 그 항목에 닿지 않았다. F2 가 지목한 용의 넷 중 `19073e852`(#659) · `401b882a4`(#667)는 good 빌드 `294e6643a` 에 이미 들어 있고, `298877582`(#703) · `dffe773cc`(#695)는 첫 bad `21b29885e` 보다 뒤에 들어왔다(`git merge-base --is-ancestor`) — 넷 다 원인이 아니다.

### 4. 바꾼 것과 그 범위

```diff
 atoi(ptr)
-  String::from_utf8(s).unwrap().parse().unwrap_or(0)
+  parse_long(&s, 10).0
```

- 값이 바뀌는 입력: 숫자 뒤에 다른 바이트가 붙은 것(`"7\r"` 0 → 7) · 앞에 공백이 있는 것 · `i32` 를 넘는 수(0 → `i32` 끝값 · C 의 `strtol` 과 같다). 전체가 수인 문자열은 그대로다.
- 없어진 panic: UTF-8 이 아닌 바이트(EUC-KR 글자)가 든 문자열.
- LGT 만이다. KTF · SKT · J2ME 에는 이 호스트 함수가 없다.

### 5. 검증 — 고친 head(`fc221f028`)

**이 판(#427 절차 · `playability-census.mjs run --jobs 1` · A 30초 · L 600초 · `scripts/census-drive.sh` 경유)**

| 회차 | 시작 | load1 | A(27키) | L(600초) | 오류 | census 판정 |
|---|---|---|---|---|---|---|
| 1 | 16:00 | 4.8 | PASS | 854/900키 · deadline · 예외 0 | 0 | playable · longplay ok |
| 2 | 16:11 | 2.9 | PASS | 854/900키 · deadline · 예외 0 | 0 | playable · longplay ok |
| 3 | 16:22 | 7.8 | PASS | 854/900키 · deadline · 예외 0 | 0 | playable · longplay ok |

L 의 키 순환은 §1 과 같은 순서라 600초 동안 «게임문의» 를 여러 번 누른다. `L.stderr` 의 `allocation of` · `Invalid memory` · `panicked` 줄은 3회 모두 0.

**개악(호출부)**: 같은 head 에서 `atoi` 본문만 옛것으로 되돌리면 —
- 단위 시험 `atoi_reads_the_leading_number_through_the_svc_table`: `FAILED — atoi([55, 13, 0]) left: 0 right: 7`.
- 이 판 60초 long 키 순환: `FAIL · 34/90키 · 25.8초 · Invalid memory access; address: 393216` — §1 과 같은 줄.

**LGT 표본 8판(지원 현황 playable · 디스크에 있는 77판에서 sha 순 등간격)** — A 30초 · L 120초 · 같은 판을 main(`ff9b0a28d`) 빌드로도 돌렸다.

| sha12 | 고친 head: status · longplay | A 예외 | L 끝 · 키 · 예외 | main: status · longplay | A 예외 | L 끝 · 키 · 예외 |
|---|---|---|---|---|---|---|
| `0093012b8c36` | limited · short | 0 | clean exit · 30 · 0 | limited · short | 0 | clean exit · 30 · 0 |
| `1352b27a7898` | playable · ok | 0 | deadline · 168 · 0 | playable · ok | 0 | deadline · 168 · 0 |
| `2a57e33133b5` | playable · ok | 1 (FileNotFoundException) | deadline · 168 · 2 (FileNotFoundException) | playable · ok | 1 (FileNotFoundException) | deadline · 168 · 2 (FileNotFoundException) |
| `40b9537968de` | playable · ok | 0 | deadline · 168 · 0 | playable · ok | 0 | deadline · 168 · 0 |
| `601556233e71` | playable · ok | 0 | deadline · 168 · 0 | playable · ok | 0 | deadline · 168 · 0 |
| `73f3a21e981c` | playable · ok | 3 (SchemeNotFoundException) | deadline · 168 · 3 (SchemeNotFoundException) | playable · ok | 3 (SchemeNotFoundException) | deadline · 168 · 3 (SchemeNotFoundException) |
| `acf6863fc84c` | playable · ok | 0 | deadline · 168 · 0 | playable · ok | 0 | deadline · 168 · 0 |
| `c9b287e3edcf` | playable · ok | 0 | deadline · 168 · 0 | playable · ok | 0 | deadline · 168 · 0 |

- 두 빌드의 판정 · 끝 · 키 수 · 예외 수가 8판 모두 같다. 새 오류 0.
- 예외가 있는 두 판(`2a57e33133b5` · `73f3a21e981c`)은 게임이 잡는 «파일 없음» · «네트워크 없음» 이고 main 에서도 같은 수다.
- `0093012b8c36` 의 `limited · short` 는 L 을 120초 · 레시피 없이 돌린 이 표본의 값이다(게임이 스스로 끝난다 · main 도 같다). 지원 현황의 그 행 값과 비교하는 수가 아니다.

**게이트**: `cargo fmt --all -- --check` 통과 · `cargo clippy --all -- -D warnings` · wasm32 · wasm32 `-p wie_featurephone` · `cargo +beta clippy --all -- -D warnings` 넷 다 경고 0 · `RUST_MIN_STACK=4194304 cargo test --all` 1174 통과 · 실패 0 · 엔진 러너 픽스처 6줄 전부 PASS · rc=0(디버그 빌드). `node scripts/player-data.mjs` OK · `check-compat-revert.mjs` 바뀐 행 0.

### 6. 측정 재료

git 밖에 둔다. 화면 · 실행 로그 · census `out/` 셋(게임 제목과 화면이 있다)은 `game_lab/reports-2026-12-07-lgt-a23f-atoi/` 에만 있다. bisect 로그 · 걸음 스크립트 · 회차 요약 · 표본 표(sha12 와 수뿐)는 `~/orchestrator/reports/evidence/wie-lgt-a23f3c9fc2cb-key-invalid-memory-access-regression-bisect-fix/` 에 있다. 게임 파일은 `game_lab/` 에서 읽기만 했다(스크래치에서 심볼릭 링크로 묶었다 · 바이트 수정 0).

**게임 파일명 유입**: BOUNDED 2쌍 · SUFFIX-ATTACHED 0쌍 — 둘 다 `wie-lgt/src/runtime/stdlib.rs` 파일 단위 스캔이 잡은 기존 시험 주석(origin/main 에 이미 있다)이다. 이 회차가 더한 줄(`atoi` · 그 시험 · player-updates · 이 문서)의 게임명은 0.

<!-- corpus-name-inflow v1 subjects=3 tree=4ed234c6e68b71ce B=2/2 P=0/0 S=0/0 -->
