## [2026-12-31] 이용자 신고 한 건(`c36cbe78011f` · 멈춤)을 다시 만들고 고쳤다 — KTF 판이 널 포인터를 거쳐 한 바이트를 쓰면 엔진이 그 자리에서 판을 끝내던 것. 이제 그 쓰기는 버려진다 (wie-featurephone-issue-report-repro-fix-c36cbe78011f-freeze)

**무엇을**: ARM 인터프리터에서 게스트 명령의 **쓰기**가 매핑 안 된 `0x1000` 미만 주소로 가면 오류를 내지 않고 버린다(종전: `Invalid memory access` 로 판이 끝남). 같은 자리의 **읽기**는 `docs/report/0391` 부터 0 을 돌려주고 있었다 — 그 정책의 나머지 절반이다. 페이지는 매핑되지 않은 채로 남고 계속 0 으로 읽힌다. 점프(`pc < 0x1000`) · 호스트 API 의 읽기와 쓰기 · `0x1000` 이상은 그대로 오류다.

**왜**: 발권 `wie-featurephone-issue-report-repro-fix-c36cbe78011f-freeze`(`bin/fp-report-autopilot --issue` · 묶음 1개 · 신고 1건). 계약 = `~/orchestrator/planning/featurephone-issue-report-autopilot-v1.md` §4.4 ~ §4.6.

**사용자 영향**: 신고된 KTF 판은 달이 바뀔 때마다 열리는 착유 장면에서 16 ~ 20초 뒤에 오류 화면으로 끝났다 — 무엇을 누르든, 아무것도 누르지 않아도. 이제 그 장면이 끝까지 가고 상인 거래 · 결과 화면으로 이어진다. 널 포인터를 거쳐 쓰는 다른 KTF 판도 그 자리에서 끝나지 않는다(몇 판인지는 재지 않았다 — §5). 그런 쓰기가 없는 판 · LGT(페이지 0 이 매핑돼 있다) · SKT · J2ME 는 그대로다.

### 1. 묶음 판정

| 묶음(게임 sha12 · 유형) | 신고 | 다시 만듦 | 쪽 | 처분 |
|---|---|---|---|---|
| `c36cbe78011f` · freeze | 1 | yes | engine | 고침(§3) |

파일 판정은 `match=exact`(코퍼스에 같은 sha256) · `lock=none` · `compat=playable` · `pin_delta=same`(신고의 엔진 핀 = `origin/main` `4a0dc9dcf`) 였다. 묶음에 오류 문구 · 화면 사진 · 진행 상태가 있어 그 상태에서 시작했다. 실행은 전부 release `wie_validate` · `WIE_AOT=off` · `--emulated-clock` · `build-slot` 임대다. 재현에 앞서 이 트리의 바이너리를 `4a0dc9dcf` 로 다시 지었다(있던 것은 2026-12-29 빌드).

다시 만든 길: 진행 상태는 9월의 목장, 집 옆이다. 이용자의 사진은 10월이고 돈이 460만 원 적다 — 이 판의 정보 창이 적는 한 달 사료비와 같은 값이다. 집 문으로 들어가면 «사료비 … 소비됩니다» 를 묻고, «예» 가 다음 달의 착유 장면을 연다. 그 화면이 이용자의 사진과 같은 장면이다(같은 건물 · 소 · 아래 띠의 돈 · 16×16 격자에서 실행의 가장 가까운 화면이 0칸). 거기서 16 ~ 20초 뒤 신고와 **같은 문구 · 같은 레지스터 값**으로 끝난다(`address: 60` · `R1: 0x48430e00` · `R2: 0x48430e50` · `IP: 0x49051e80` · `PC: 0x710094ea`).

이 판은 숫자 키(2 · 4 · 6 · 8)로 걷고 방향 키는 지도를 연다(판 안의 조작법 쪽에 그렇게 적혀 있다). 착유 장면에서는 숫자 하나가 소 한 마리의 자리다.

키와 무관하다는 것 — 착유 장면에 들어선 뒤의 대본만 바꿔 `origin/main` 빌드로 돌렸다:

| 장면에 들어선 뒤 | 결과 |
|---|---|
| 키 1 ~ 5개 · 3.5 ~ 9.5초에 끝남(6가지) | `PASS` 6/6 |
| `WAIT:12` 뒤 키 하나 · 15.5초에 끝남 | `PASS` |
| 15.5초에 키 하나 — `NUM2` · `NUM4` · `NUM8`, 그 앞에 다른 키가 있든 없든(5가지) | `FAIL (error)` 5/5 — 그 키의 걸음(15.5 ~ 17초)에서 |
| `WAIT:20` · `WAIT:25`(그때까지 키 0개 · 2가지) | `FAIL (error)` 2/2 — 기다리는 동안 |

### 2. 원인

오류 문구의 레지스터는 문제의 자리가 아니다 — `run_function` 이 돌아오며 호출 쪽 레지스터를 되돌린 뒤에 찍힌다(`PC: 0x710094ea` 는 호스트가 구현한 `net.wie.EventQueue.getNextEvent` 의 진입 토막이다). 그 이름까지는 그렇게 읽었고, 오류 순간의 게스트 레지스터는 진단용 임시 빌드(커밋 0)로 찍었다: `pc = 이미지 + 0x1c122` · `r4 = 0x34` — 바로 앞 명령이 `strb r3, [r4, #8]` 이다. 주소 `0x3c` = 60 으로의 **한 바이트 쓰기**다.

그 함수(이미지 + `0x1bff8`)는 사각형 `(x-8, y-16, 16, 20)` 이 덮는 16화소 타일마다 비트 하나를 켠다 — 스프라이트가 지나간 타일을 표시하는 자리다. 비트 배열과 타일 속성 배열은 `MC_knlAlloc` 핸들이고 주소는 `*핸들 + 8 + n` 으로 만든다. 임시 빌드로 할당 · 해제를 따라가 보니:

- 목장(들판)에 들어설 때 판이 배열을 잡는다 — `0x87f` 바이트(2175 = 725 × 3)와 `0x2d5`(725).
- 들판을 내릴 때 판이 스스로 그 핸들들을 `MC_knlFree` 한다. 오류 순간 두 배열의 전역은 0 이다.
- 착유 장면은 그 배열을 다시 잡지 않는다(그 뒤로 `0x87f` 할당 0건). 타일 수를 담은 전역(2175)은 그대로 남는다.
- 장면이 16 ~ 20초쯤 흐르면 스프라이트 하나가 «기본 상태» 갈래로 들어가 위 함수를 부른다(호출 자리 = 이미지 + `0x20e30`). 핸들이 0 이니 `*0` 을 읽고(0391 정책으로 0), 타일 번호 420 의 비트를 `0 + 8 + 52 = 0x3c` 에 쓴다.

핸들을 0 으로 만든 것은 판이다 — 엔진이 잃은 값이 아니다(해제는 판이 불렀고, 엔진의 `MC_knlFree` 는 받은 핸들을 그대로 돌려준다).

**실기에서는 어떻게 됐나**: 직접 자료는 없다(0391 과 같다). 간접 근거는 출하본이다 — 이 쓰기는 **매달 착유 장면마다, 누르는 키와 무관하게** 난다. 실기에서 그 쓰기가 판을 세웠다면 이 판은 첫 달을 넘기지 못했을 것이다. ⇒ 실기에서 그 쓰기는 판을 세우지 않았다. 쓰인 바이트가 어디로 갔는지는 모른다.

**택한 정책**: 버린다. 0391 이 읽기에 0 을 택한 이유(실기 값을 흉내 내지 않는다 · 조용한 메모리 오염이 없다)가 그대로 선다 — 버린 쓰기는 아무 상태도 바꾸지 않고, 페이지 0 은 여전히 0 으로 읽힌다. 0391 의 표가 적은 «위험 ① 진단 손실» 은 쓰기에도 생긴다: 에뮬레이터 버그로 생긴 널 쓰기도 조용히 이어진다. 완화도 같다 — 프로세스당 1회 `warn`(`guest write through a null pointer`).

### 3. 고친 것

- **`wie-core-arm/src/engine/arm32_cpu.rs`** `Arm32CpuMemory::get_page`: 페이지가 없고 `addr < NULL_READ_LIMIT` 이면 오류를 세우지 않고 `None` 을 돌려준다(`w8` · `w16` · `w32` 는 `None` 이면 쓰지 않고 돌아간다 — 종전 그대로). 한 번만 찍는 `NULL_WRITE_SEEN`. `read_page` 의 정책 주석 · AOT 갈래의 경고 문구를 맞췄다.
- **`wie-core-arm-native/src/lib.rs`** · **`wie-core-arm-aot/src/lib.rs`**: 주석만. 네이티브 실행기는 널 페이지 접근을 종전부터 인터프리터로 되돌려 다시 하게 한다(`InterpretOne`) — 읽기는 거기서 0 을 받았고, 이제 쓰기는 거기서 버려진다. 코드는 그대로다.
- 제품(`wie_featurephone`)은 인터프리터만 쓴다(`aot: None`) — 이용자가 만난 길이 고친 길이다.
- 한 판 전용 행이 아니다(해시 · 이름으로 고르는 표 0 · 장부 `runtime-adjustments.tsv` 무변경 · 게임 파일 무접촉). `NULL_READ_LIMIT` 의 값(`0x1000`)과 범위는 넓히지 않았다.

**회귀 시험** `wie-core-arm` — 둘 다 종전 정책(«쓰기는 오류»)을 잠그던 시험이고, 새 정책으로 고쳐 적었다:

- `guest_reads_through_null_are_zero_and_writes_there_are_dropped_but_higher_accesses_still_fault`(이름이 바뀌었다): `0x3c` 에 한 바이트 · `0x10` 에 16비트 · `0xffc` 에 32비트를 써도 오류가 없고 그 뒤에도 0 으로 읽힌다 · `0x1000` 쓰기는 오류 · 페이지 0 은 잡히지 않는다 · 호스트 쪽 읽기와 쓰기는 오류.
- `compiled_code_reads_through_null_like_the_interpreter`: `str r0, [r0]`(r0 = 0)가 인터프리터와 AOT 양쪽에서 `Ok(0)` · r0 = `0x1000` 이면 `Err(InvalidMemoryAccess(4096))`.

`get_page` 의 새 갈래를 끈 채로는 둘 다 red 다:

```text
test engine::arm32_cpu::tests::guest_reads_through_null_are_zero_and_writes_there_are_dropped_but_higher_accesses_still_fault ... FAILED
test engine::arm32_cpu::tests::compiled_code_reads_through_null_like_the_interpreter ... FAILED
assertion `left == right` failed
  left: Some(4092)
 right: None
assertion `left == right` failed: interpreter, pc=0x30018, r0=0x0
  left: "Err(InvalidMemoryAccess(0))"
 right: "Ok(0)"
test result: FAILED. 3 passed; 2 failed; 0 ignored; 0 measured; 196 filtered out
```

**키 대본** `docs/keys/ktf-c36cbe78011f-milking.keys` — 안내 → 로고 → 이어하기 → 슬롯 1 → 목장 → 집 문 → «예» → 착유 장면에서 20초 → 키 둘. 달의 일을 마치고 집 옆에 선 진행 상태가 있어야 한다(묶음이 가져온다 · 대본 머리에 적었다). `docs/keys/clock.tsv` 에 `emulated` 로 올렸다 — 진행 상태를 넣은 채 3/3 같은 화소(§4).

### 4. 전후

**⑴ 묶음의 절차** — `node scripts/report-repro.mjs run <묶음> --keys docs/keys/ktf-c36cbe78011f-milking.keys --emulated-clock`, 전은 `--bin <origin/main 4a0dc9dcf 로 지은 wie_validate>`:

| | 전 `origin/main` `4a0dc9dcf` | 후(이 브랜치) |
|---|---|---|
| 결과 | `FAIL (error)` | `PASS (deadline)` |
| `run.stop` · `measured.stop` | `error` | `deadline` |
| 키 | **12/14** | **14/14** |
| `paints` | 1433 | 1603 |
| 사유 | `tick error during '17_OK': … Invalid memory access; address: 60` | `booted + rendered + survived input sequence` |

마지막 화면 — 전: 착유 장면, 소들이 붉어진 자리에서 멈춘 그림(이용자의 사진과 같은 장면). 후: 같은 장면이 이어지고 캐릭터가 마지막 키의 소 옆에 서 있다.

같은 대본 세 번(`scripts/key-replay-stability.mjs run … --runs 3 --emulated-clock -- --import-saves <묶음의 진행 상태>`): 후 `PASS×3` · 키 14/14×3 · 같은 화소 3/3. 전 `FAIL×3` · 키 12/14×3.

**⑵ 장면의 끝까지** — 후 빌드로 같은 길에 키 250개를 더 넣어 4분쯤 돌렸다(`PASS (deadline)` · 5340 paints · 키 264/264 · 오류 0). 착유 장면이 끝나고 «상인 도착» → 거래 결과 → 대화 → (우유를 한 통도 못 짜 거래량을 못 채웠으므로) 게임 오버 → 제목 화면까지 간다. 판의 흐름이 이어진다는 확인이다.

### 5. `recipe.expect` · 알아 둘 것

```json
["run.result == \"PASS\"", "run.input_steps == 14", "measured.stop == \"deadline\""]
```

전은 셋 다 거짓(`FAIL` · 12 · `error`), 후는 셋 다 참이다. `run.result` 하나만이 아니다 — 문제 지점(장면에 들어선 뒤 16 ~ 20초)을 지나야 마지막 두 키가 들어가므로 `run.input_steps == 14` 가 «거기를 지났다» 를 잡는다. `recipe.clock` 은 `emulated` 다(목록에 올라 있어 재확인도 그 시계로 돈다).

- **우유를 실제로 짜는 조작은 찾지 못했다.** 숫자 키로 소 옆에 서는 것 · 펫을 부르는 것까지 봤고 통(BARREL)은 0 에서 늘지 않았다. 이용자의 사진에는 통 1 이 적혀 있다 — 같은 엔진에서 짜진다는 근거다. 이번 수정이 건드리는 자리가 아니다(버려지는 것은 타일 표시 비트뿐이다).
- **다른 판은 재지 않았다.** 이 변경이 바꿀 수 있는 실행은 종전에 `0x1000` 미만 쓰기 오류로 끝나던 것뿐이다(그 오류는 판을 끝냈으니, 지금 도는 판의 화면은 달라질 길이 없다). 0391 이 «쓰기 또는 `pc` 0» 으로 남긴 `5a59f62d1f1a` 가 후보이고, 주간 전수가 다시 잰다.
- 이 판의 목록 행(`playable` · 장시간 `ok`)은 바꾸지 않았다 — 전수의 대본은 제목 메뉴 언저리를 돌아 착유 장면에 닿지 않는다. 고치기 전에도 그 행의 측정은 사실이었고, 고친 뒤에는 행이 말하는 것에 더 가깝다.
- 신고의 오류 문구에 실린 레지스터는 문제 자리가 아니다(§2). 메모리 접근 오류는 오류 순간의 `pc` 를 문구에도 로그에도 남기지 않는다(정의 안 된 명령 · 널로의 점프는 남긴다) — 그래서 이번에도 0391 처럼 임시 빌드가 필요했다. 판이 도는 방식을 바꾸지 않는 진단 항목이라 제안 문턱(메타 기본 0)에 따라 카드로 올리지 않는다.
- proposals 0.

### 6. 게이트

- `cargo fmt --all -- --check` rc 0 · `cargo clippy --all -- -D warnings` rc 0 · wasm 두 줄 rc 0 · `cargo +beta clippy --all -- -D warnings` rc 0 · `RUST_MIN_STACK=4194304 cargo test --all` rc 0(결과 줄 89 · 1224 통과 · 0 실패 · 1 건너뜀 — 시험 수는 그대로다: 둘을 고쳐 적었고 더하지 않았다).
- 엔진 러너: 픽스처 여섯(`draw_j2me.jar` · `helloworld_ktf.zip` · `helloworld_lgt.zip` · `keydraw_ktf.zip` · `keydraw_lgt.zip` · `text_j2me.jar`) `PASS` · rc 0.
- `check-engine-contract.mjs` 148 pass · 0 violation(wasm 공개 표면 무변경) · `player-data.mjs` OK(236 updates) · `check-docs-report-serial.mjs` OK.

### 7. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 7파일의 본문 전체): 유입 6건(BOUNDED · 6회 / 6쌍) · 판단 필요 0건(SUFFIX-ATTACHED) · PREFIX-EMBEDDED 0쌍.
6쌍은 전부 이 repo 의 `test_data/` 에 커밋된 자작 픽스처 이름이다(§6 의 러너 줄에 적은 여섯 · 코퍼스의 파일 이름과 겹친다).
판은 sha12 로만 적었고, 신고 글과 게임 이름은 옮기지 않았다.

<!-- corpus-name-inflow v1 subjects=7 tree=96f2ac575b63f87d B=6/6 P=0/0 S=0/0 -->
