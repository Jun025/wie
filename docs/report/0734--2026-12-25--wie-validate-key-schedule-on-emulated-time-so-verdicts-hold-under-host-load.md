## [2026-12-25] 머리 없는 실행의 키 대본이 호스트가 바빠도 같은 화면에 닿는다 — `wie_validate --emulated-clock` (wie-validate-key-schedule-on-emulated-time-so-verdicts-hold-under-host-load)

**무엇을**: `wie_validate` 에 `--emulated-clock` 을 더했다. 이 인자를 주면 검증기의 시계가 벽시계가 아니라 «읽힐 때 50µs · 그릴 때 16ms 씩만 가는 시계»가 되고, 게임의 잠 · 타이머와 키 일정 · 캡처 · 기한이 모두 그 시계의 초로 흐른다. 그 위에서 대본을 한 걸음씩 늘리는 `scripts/play-step.mjs`, 같은 대본이 몇 번 같은 화면에 닿는지 재는 `scripts/key-replay-stability.mjs` 를 더했고, `scripts/report-repro.mjs run` 과 `scripts/intake-verify.mjs` 가 새 인자를 그대로 넘긴다. 인자를 주지 않으면 전과 같다.

**왜**: 키 대본의 간격은 벽시계 초인데 이 Mac 은 종일 idle 0% 다. 게임은 느려지고 간격은 그대로라, 같은 대본이 다른 화면에 들어가고도 `PASS` 가 나온다. 사람 없이 내리는 판정(신고 재현 · 목록 밖 게임 검수 · 주간 퇴행 감시)이 그 값을 쓴다.

**사용자 영향**: 이용자 화면에는 변화가 없다(브라우저 엔진 · wasm 공개 API 무접촉). 운영 쪽에서는 `--emulated-clock` 으로 돌린 재현이 호스트 부하와 무관하게 같은 화면을 낸다 — 다섯 게임 · 두 부하 조건 50회가 게임마다 한 장의 같은 그림이었다(§3).

- 시작점 `origin/main` `82d5ec54b`. 측정에 쓴 새 바이너리는 `f89a3e067` 의 트리로 지은 release 다(그 뒤 main 을 두 번 머지했다 — #757 은 `patches/arm32_cpu` 의 호출 꼴만, #756 은 `scripts/` 와 문서만 바꾼 변경이다). 기준 바이너리는 `82d5ec54b` 의 release 다.
- 모든 측정은 인터프리터(`WIE_AOT=off`) · 동시 3 · `--max-ticks` 상한 해제다. 게임은 sha256 앞 12자로만 적는다.
- ★한가한 호스트 조건은 만들지 못했다. 이 Mac 은 측정 내내 idle 0% 였다(load1 114~281). 아래의 두 조건은 «평소 포화»와 «평소 포화 + `yes` 30개»다.

### 1. 고치기 전 — 벽시계

`node scripts/key-replay-stability.mjs table <dir>` 의 출력이다. `same screen` 은 마지막 화면이 그 조건의 «보통 화면»과 16×16 격자에서 8칸 미만으로 다른 실행 수, `same pixels` 는 바이트까지 같은 마지막 화면의 가장 큰 묶음이다.

| 게임 | 조건 | load1 | same screen | same pixels | 키 | 판정 |
|---|---|---|---|---|---|---|
| LGT 1b107b96bf4e | 평소 포화(선행 회차) | 945→396 | 1/5 | 1/5 | 24/24×5 | PASS×5 |
| LGT 1b107b96bf4e | 평소 포화 | 273→172 | 1/5 | 1/5 | 24/24×5 | PASS×5 |
| LGT 1b107b96bf4e | + yes 30 | 116→281 | 1/5 | 1/5 | 24/24×5 | PASS×5 |
| LGT 3cc7a9b4cb15 | 평소 포화(선행 회차) | 945→396 | 5/5 | 1/5 | 14/14×5 | PASS×5 |
| LGT 3cc7a9b4cb15 | 평소 포화 | 273→172 | 5/5 | 1/5 | 14/14×5 | PASS×5 |
| LGT 3cc7a9b4cb15 | + yes 30 | 116→281 | 3/5 | 3/5 | 14/14×5 | PASS×5 |
| SKT 55c453b46254 | 평소 포화(선행 회차) | 945→396 | 4/5 | 4/5 | 9/9×5 | PASS×5 |
| SKT 55c453b46254 | 평소 포화 | 273→172 | 5/5 | 5/5 | 9/9×5 | PASS×5 |
| SKT 55c453b46254 | + yes 30 | 116→281 | 5/5 | 5/5 | 9/9×5 | PASS×5 |
| SKT 71d1d8235bd1 | 평소 포화(선행 회차) | 945→396 | 4/5 | 1/5 | 26/26×5 | PASS×5 |
| SKT 71d1d8235bd1 | 평소 포화 | 273→172 | 3/5 | 1/5 | 26/26×5 | PASS×5 |
| SKT 71d1d8235bd1 | + yes 30 | 116→281 | 2/5 | 2/5 | 26/26×5 | PASS×5 |
| KTF 739c7657c1f2 | 평소 포화(선행 회차) | 945→396 | 5/5 | 5/5 | 18/18×5 | PASS×5 |
| KTF 739c7657c1f2 | 평소 포화 | 273→172 | 5/5 | 5/5 | 18/18×5 | PASS×5 |
| KTF 739c7657c1f2 | + yes 30 | 116→281 | 5/5 | 5/5 | 18/18×5 | PASS×5 |

75회 전부 키가 다 들어갔고 판정은 `PASS` 다. 판정 줄만으로는 어긋남이 보이지 않는다. 다섯 가운데 셋이 5/5 가 아니므로 티켓의 «여기서 끝» 조건에 해당하지 않는다.

### 2. 새 인자

| 인자 | 기본값 | 뜻 |
|---|---|---|
| `--emulated-clock` | 꺼짐 | 검증기의 시계를 «읽힐 때와 그릴 때만 가는 시계»로 바꾼다. 매 실행 2026-01-01T00:00:00Z 에서 시작한다. 결과 줄에 `emulated_ms` 가 더해진다. |
| `--clock-step-us N` | 50 | 시계를 한 번 읽을 때 가는 µs(1~1000). `--emulated-clock` 없이는 거절된다. |
| `--clock-paint-us N` | 16000 | 화면을 한 번 그릴 때 가는 µs(0~1000000). `--emulated-clock` 없이는 거절된다. |
| `report-repro.mjs run … --emulated-clock [--clock-step-us N] [--clock-paint-us N]` | 꺼짐 | 위 셋을 `wie_validate` 로 그대로 넘긴다. `repro.json` 의 `recipe.clock` 에 `emulated` 가, 값을 준 인자는 `recipe.clock_step_us` · `recipe.clock_paint_us` 에 적힌다(§8-A). |
| `intake-verify.mjs … --emulated-clock [--clock-step-us N] [--clock-paint-us N]` | 꺼짐 | 대본이 들어가는 두 실행(플레이 · 장주행)에 위 셋을 넘긴다. 프로브 둘은 대본이 없어 벽시계 그대로다. `verify.json` 의 `play.clock` 에 `emulated` 가, 값을 준 인자는 `play.clock_step_us` · `play.clock_paint_us` 에 적힌다 — 이번 호출의 인자가 아니라 플레이 실행 기록에서 읽는다(§8-A). |
| `key-replay-stability.mjs run … --emulated-clock [-- <wie_validate 인자>]` | 꺼짐 | 같은 대본을 여러 번 돌려 표를 낸다. |
| `play-step.mjs <게임 파일 또는 묶음 dir> --keys <대본> [--append "<키 …>"] [-- <wie_validate 인자>]` | — | 언제나 `--emulated-clock` 으로 재생한다. |

엔진의 시간은 전부 `Platform::now()` 하나로 들어온다(`wie-backend/src/executor.rs` · `system.rs`). 그래서 검증기 자신의 `HeadlessPlatform::now()` 와 `HeadlessScreen::paint` 만 바꿨다. 바뀐 Rust 파일은 `wie_cli/src/bin/wie_validate.rs` 하나다. 엔진 크레이트와 엔진 핀은 그대로다.

`intake-verify.mjs` 의 플레이 · 장주행은 census 의 `progress` · `longplay` 를 부른다. 그 둘이 `spec.args`(더 넘길 `wie_validate` 인자 · 기본 없음)를 받게 했고, `--emulated-clock` 이 들어 있을 때만 kill 타이머를 `초 × 10 + 300` 으로 넓힌다. census 자신은 그 칸을 쓰지 않으므로 census 의 실행 인자와 타이머는 그대로다.

**그리기에 시간을 물린 이유**: 처음에는 읽을 때만 가는 시계였다. 네 게임은 그 시계에서도 재생마다 같은 그림이었지만, SKT 71d1d8235bd1 은 잠들지 않고 그리는 게임이라 그 시계의 6.8초에 19,300장을 그렸다(1초에 약 2,840장 · 벽시계에서는 1초에 26장). 61초짜리 대본이 스크립트의 벽시계 상한(910초)을 두 번 넘겼다. 그리기 1회에 16ms(60Hz 한 프레임)를 물리자 같은 대본이 3,695장 · 벽시계 22초에 끝났다.

**기본값을 정한 실측**: 읽기 20 · 50 · 100 · 200µs 와 그리기 16 · 33ms 의 다섯 조합을 게임마다 한 번씩 돌렸다(재생이 같으므로 한 번이면 된다). 세 게임(3cc7a9b4cb15 · 55c453b46254 · 739c7657c1f2)은 다섯 조합의 마지막 화면이 격자에서 0칸 차이였다. SKT 71d1d8235bd1 은 최대 27칸(같은 스테이지의 다른 프레임), LGT 1b107b96bf4e 는 읽기 200µs 에서만 61칸(같은 대국 장면의 다른 패 — 캡처로 봤다)이었다. 조합이 닿는 장면을 바꾸지 않았으므로 기본값은 선행 회차의 50µs 와 60Hz 한 프레임인 16ms 로 뒀다.

### 3. 고친 뒤 — `--emulated-clock`

| 게임 | 조건 | load1 | same screen | same pixels | 키 | 판정 | 벽시계 초(중앙) |
|---|---|---|---|---|---|---|---|
| LGT 1b107b96bf4e | 평소 포화 | 114→124 | 5/5 | 5/5 | 24/24×5 | PASS×5 | 7.8 |
| LGT 1b107b96bf4e | + yes 30 | 124→273 | 5/5 | 5/5 | 24/24×5 | PASS×5 | 36.6 |
| LGT 3cc7a9b4cb15 | 평소 포화 | 114→124 | 5/5 | 5/5 | 14/14×5 | PASS×5 | 119 |
| LGT 3cc7a9b4cb15 | + yes 30 | 124→273 | 5/5 | 5/5 | 14/14×5 | PASS×5 | 401.6 |
| SKT 55c453b46254 | 평소 포화 | 114→124 | 5/5 | 5/5 | 9/9×5 | PASS×5 | 1.3 |
| SKT 55c453b46254 | + yes 30 | 124→273 | 5/5 | 5/5 | 9/9×5 | PASS×5 | 9.4 |
| SKT 71d1d8235bd1 | 평소 포화 | 114→124 | 5/5 | 5/5 | 26/26×5 | PASS×5 | 22.4 |
| SKT 71d1d8235bd1 | + yes 30 | 124→273 | 5/5 | 5/5 | 26/26×5 | PASS×5 | 95.4 |
| KTF 739c7657c1f2 | 평소 포화 | 114→124 | 5/5 | 5/5 | 18/18×5 | PASS×5 | 110.2 |
| KTF 739c7657c1f2 | + yes 30 | 124→273 | 5/5 | 5/5 | 18/18×5 | PASS×5 | 384 |

두 조건의 열 번은 게임마다 마지막 화면의 sha256 · 그린 횟수 · `emulated_ms` 가 전부 같다(그린 횟수 1203 · 3153 · 549 · 3695 · 3028).

`yes` 30개 조건에서 같은 그림으로 끝난 실행 수는 고치기 전 1 · 3 · 5 · 2 · 5(합 16/25)에서 고친 뒤 5 · 5 · 5 · 5 · 5(합 25/25)가 됐다. 늘지 않은 게임은 없다 — 전에 5/5 이던 둘은 그대로 5/5 다.

**어느 화면에 닿았나**(격자 거리와 내가 연 캡처 15장으로 읽었다 — §4 의 두 장 포함):

| 게임 · 대본이 적은 목적지 | 벽시계 · 평소 포화 | 벽시계 · yes 30 | 새 시계(두 조건 10회) |
|---|---|---|---|
| LGT 1b107b96bf4e · 대국 | 대국 화면 · 패가 실행마다 다르다 | 대국 화면 · 패가 실행마다 다르다 | 대국 화면 · 열 번 같은 패 |
| LGT 3cc7a9b4cb15 · 성 장면 | 5/5 성 장면 | 0/5 — 제목의 슬롯 대화상자 3 · 슬롯 목록 2 | 10/10 성 장면 |
| SKT 55c453b46254 · 본 게임 안내 대화 | 0/5 — 새 게임 확인 창 | 0/5 — 같은 창 | 0/10 — 같은 창(§4) |
| SKT 71d1d8235bd1 · 춤 스테이지 | 5/5 스테이지(프레임만 다름) | 3/5 스테이지 · 2/5 게임 오버 | 10/10 스테이지 · 같은 프레임 |
| KTF 739c7657c1f2 · 첫 마을 | 0/5 — 슬롯 고르기 | 0/5 — 같은 화면 | 0/10 — 같은 화면(§4) |

### 4. 두 대본은 두 시계 모두에서 목적지 앞에 선다 — 부팅 대기

§1 · §3 의 측정은 대본 파일만 주고 `--boot-secs` 는 기본값(2.5)으로 뒀다. KTF 739c7657c1f2 의 대본은 머리 주석이 `--boot-secs 30` 을 요구하고, SKT 55c453b46254 는 첫 화면이 뜨기 전에 첫 키가 들어간다. 두 게임을 `-- --boot-secs 30` 으로 다시 쟀다(`yes` 30개 · 5회씩).

| 게임 | 시계 | load1 | same pixels | 닿은 화면 |
|---|---|---|---|---|
| SKT 55c453b46254 | 벽시계 | 168→319 | 2/5 | 5/5 본 게임 안내 대화(글자가 찍히는 도중이라 그림은 다르다) |
| SKT 55c453b46254 | 새 시계 | 318→175 | 5/5 | 5/5 같은 대화 · 같은 그림 |
| KTF 739c7657c1f2 | 벽시계 | 168→319 | 5/5 | 0/5 — 다섯 번 모두 슬롯 고르기(부팅 2.5 때와 같은 그림) |
| KTF 739c7657c1f2 | 새 시계 | 318→175 | 5/5 | 5/5 첫 마을 · 주민의 첫 대사 |

KTF 739c7657c1f2 는 대본이 적어 둔 `--boot-secs 30` 으로도 이 부하의 벽시계에서는 마을에 한 번도 닿지 못했고, 새 시계에서는 다섯 번 같은 그림으로 닿았다. 두 대본의 목적지는 부팅 대기에 달려 있다 — 새 시계에서는 그 대기도 호스트 부하를 타지 않는다.

### 5. 기본값 무변경

- 기존 테스트: `plan_schedule_defaults_unchanged_test` · `plan_schedule_new_flags_test` 가 그대로 통과한다. 새 테스트 `emulated_clock_keeps_the_schedule_and_needs_its_flag_test` 는 인자를 줘도 일정(시각 · 키 · 캡처 · 기한)이 같은 수임을, 주지 않고 `--clock-step-us` · `--clock-paint-us` 만 주면 거절됨을 본다.
- 대조 실행: 기준 바이너리와 새 바이너리를 새 인자 없이 커밋된 픽스처 넷에 돌렸다. 결과 줄의 칸 이름 목록이 넷 모두 같다(23 · 24 · 23 · 23칸 · 목록의 sha1 일치 · `emulated_ms` 없음). `helloworld_ktf.zip` 은 둘 다 `PASS · clean exit · rc 0`, `--timeout 5 text_j2me.jar` 는 둘 다 `PASS · deadline · rc 0` 이다.
- `keydraw_ktf.zip` · `keydraw_lgt.zip`(`--inject --expect-last-frame`)은 바이너리마다 네 번씩 돌렸다. 기준 4 PASS · 4 `UNMEASURED`(rc 2 · `stop: max-ticks`), 새 바이너리 6 PASS · 2 `UNMEASURED`. 두 바이너리가 같은 두 값을 낸다 — 이 차이는 변경이 아니라 벽시계의 것이다(§7-3).

### 6. `play-step.mjs` 로 대본이 없던 게임 하나를 늘려 간 기록

SKT 0ed66634d3dc(`docs/keys` · `game_lab/recipes*` 어디에도 대본이 없던 게임). 한 걸음은 처음부터의 재생 한 번이다(첫 걸음 벽시계 2.6초).

| 걸음 | 대본의 키 수 | 화면 해시 | 달라짐 | 격자 거리 | 본 화면 |
|---|---|---|---|---|---|
| 1 | 1 | 2cb6ae5af224c838 | — | — | 로고 |
| 2 | 2 | 135f79a0e8f83923 | 예 | 41 | 메인 메뉴 |
| 3 | 4 | e164e1768b9558d8 | 예 | 238 | 여는 이야기 |
| 4 | 8 | 3695d24d14615915 | 예 | 6 | 이야기 다음 장 |
| 5 | 9 | 9e7ef1ce6c8b86fe | 예 | 0 | 이야기 다음 장(글자만) |
| 6 | 10 | 22d46bcf0d93d8bd | 예 | 245 | 마을 지도 · 첫 장소 |
| 7 | 11 | 4eb6425d39a5c7eb | 예 | 31 | 장소 안 대화 |
| 8 | 15 | 4eb6425d39a5c7eb | 아니오 | 0 | 같은 대화(확인 키가 듣지 않는다) |
| 9 | 16 | 4eb6425d39a5c7eb | 아니오 | 0 | 같은 대화(10초를 기다려도 같다) |
| 10 | 12 | 22d46bcf0d93d8bd | 예 | 31 | 마을 지도 — 걸음 6 과 같은 해시 |
| 11 | 13 | 364b2df1b4804ac0 | 예 | 1 | 지도에서 다음 장소로 이동 |
| 12 | 14 | 790b413cb05dfc20 | 예 | 28 | 그 장소의 안내 대화 |
| 13 | 17 | cfae467c20590b10 | 예 | 11 | 그 장소의 메뉴(네 항목) |

걸음 8 · 9 는 화면을 바꾸지 못해 그 두 줄을 대본에서 손으로 지웠다(걸음 10 의 키 수가 줄어든 이유다). 13걸음 · 최종 대본 11줄 · 키 17개다. 끝난 대본을 두 번 더 재생해 같은 해시(`cfae467c20590b10`)를 봤다.

```
WAIT:5
OK:3
DOWN:1 OK:3
OK:2 OK:2 OK:2 OK:2
HASH:3
STAR:3
OK:3
STAR:3
RIGHT:2
OK:3
STAR:2 RIGHT:2 RIGHT:2
```

이 대본은 `docs/keys` 에 넣지 않았다. `report-repro.mjs run` 은 이름에 sha 앞 12자가 든 파일을 그 게임의 대본으로 고르는데 기본 시계는 벽시계이고, 이 대본은 새 시계에서만 맞춰 봤다.

### 7. 발견

1. **벽시계 실행은 다른 화면에서 끝나도 `PASS` 다.** `yes` 30개에서 LGT 3cc7a9b4cb15 는 다섯 번 모두 제목 화면의 대화상자에서 끝났고, SKT 71d1d8235bd1 은 두 번이 게임 오버였다. 키는 전부 들어갔고 판정 줄은 같았다.
2. **게임이 읽는 시계 때문에 새 방식으로도 같은 화면이 안 나오는 게임은 다섯 가운데 없었다.** 벽시계에서 LGT 1b107b96bf4e 는 같은 장면에서도 실행마다 패가 달랐는데, 새 시계에서는 열 번 같은 패였다. 이 게임의 패를 흔드는 것은 `Platform::now()` 로 들어오는 것(시각 또는 그 시각에 닿는 순서)이다 — 둘 가운데 어느 쪽인지는 가르지 않았다. 소리 스레드나 엔진 밖 난수가 흔든 흔적은 다섯 게임에 없다.
3. **커밋된 `keydraw_*` 픽스처가 release 바이너리 · 벽시계에서 `UNMEASURED` 를 낸다.** 16회 중 6회가 기본 `--max-ticks`(5천만)에 먼저 닿아 키 27개 중 16~22개만 넣고 끝났다(기준 4 · 새 2). 같은 명령에 `--emulated-clock` 을 주면 두 픽스처가 두 번씩 `PASS · 27/27` 이고 틱은 167,270 · 170,733 으로 매번 같다. `AGENTS.md` 의 러너 줄은 debug 실행(`cargo run`)이다 — debug 에서도 같은지는 재지 않았다.
4. **틱까지 같은 재생은 인터프리터에서만 말한다.** 네이티브 AOT 는 컴파일하는 동안에도 틱이 지나간다. 스크립트 셋은 `validate()` 를 거쳐 `WIE_AOT=off` 로 돈다. `wie_validate` 를 손으로 돌릴 때는 직접 줘야 한다.
5. **새 시계의 1초가 벽시계 몇 초인지는 게임이 정한다.** 잠자는 시간은 벽시계를 쓰지 않는다. SKT 55c453b46254 는 46초 대본이 1.3초, LGT 3cc7a9b4cb15 는 180초 대본이 119초(`yes` 30개에서 402초 · 최대 459초)였다. 벽시계 상한은 호출자의 kill 타이머뿐이고 스크립트는 `대본 초 × 10 + 300` 을 쓴다.
6. **실행 상태 저장 · 복원은 만들지 않았다.** 재생이 같아졌으므로 «화면 보기 → 키 덧붙이기 → 재생»은 지금 된다. 비용은 걸음마다 처음부터의 재생이다 — §6 의 SKT 게임은 걸음당 몇 초였고, LGT 3cc7a9b4cb15 는 대본 180초에 재생 한 번이 2분이다. 저장 · 복원을 막는 것은 실행기의 태스크가 Rust future 라는 점이다(`wie-backend/src/executor.rs` 의 `Task = Pin<Box<dyn Future …>>` — 잠든 태스크가 어디서 깨어날지는 바이트로 떠지지 않는다). 엔진 크레이트를 고쳐야 하는 일이고 이 티켓보다 크다.
7. **`scripts/intake-verify.mjs` 를 이었다.** PR 756 이 이 회차 도중 착지해 main 을 머지한 뒤 이었다. §6 의 게임을 연습 묶음으로 만들어 `--keys <§6 의 대본> --emulated-clock --play-secs 60 --long 60` 으로 돌렸다: 판정 `playable` · `play.by: recipe` · `play.clock: emulated` · 플레이 실행 `emulated_ms` 180,003 · 장주행 60,003 · 프로브 둘은 `emulated_ms` 없음 · 벽시계 75초. 기본 길이(600초 · 600초)로는 돌리지 않았다.
8. beta clippy 는 이 회차 도중 `patches/arm32_cpu` 에서 red 였고(이 변경 밖 · 11건), main 에 착지한 #757 이 고쳤다. 머지한 뒤의 결과는 §8 에 있다.

### 8. 검증

main 을 머지한 트리(#757 · #756 포함)에서 돌렸다.

| 검사 | 결과 |
|---|---|
| `cargo fmt --all -- --check` | rc 0 |
| `cargo clippy --all -- -D warnings` | rc 0 |
| `cargo clippy --target wasm32-unknown-unknown -- -D warnings` | rc 0 |
| `cargo clippy --target wasm32-unknown-unknown -p wie_featurephone -- -D warnings` | rc 0 |
| `cargo +beta clippy --all -- -D warnings` | rc 0(머지 전 트리에서는 `patches/arm32_cpu` 11건으로 rc 101 — #757 이 고친 것) |
| `RUST_MIN_STACK=4194304 cargo test --all` | rc 0 · `test result: ok` 87줄 · FAILED 0 · 통과 1,199 |
| 새 테스트 셋 | `step_clock_moves_on_a_read_and_only_there_test` · `emulated_clock_keeps_the_schedule_and_needs_its_flag_test` · `emulated_clock_replays_the_same_run_test`(커밋된 `keydraw_ktf.zip` 을 두 번 돌려 틱 · 그린 횟수 · 프레임 해시 · `emulated_ms` 가 같음을, 읽기 · 그리기 값을 바꾸면 다른 실행임을 본다) |
| `node scripts/play-step.mjs selftest` | 7/7(가짜 `wie_validate` · 게임 파일 없음) |
| `node scripts/key-replay-stability.mjs selftest` | 4/4 |
| `node scripts/report-repro.mjs selftest` | 53/53(새 인자가 줄 때만 넘어가는지 포함) |
| `node scripts/intake-verify.mjs selftest` | 68/68(67 + 새 인자가 플레이 · 장주행에만 닿고 기록에 적히는지) |
| `node scripts/playability-census.mjs selftest` · `regression-diff.mjs selftest` · `player-data.mjs --selftest` | 70/70 · 26/26 · 81 규칙 |
| 러너 픽스처(`draw_j2me.jar` · `helloworld_ktf.zip` · `helloworld_lgt.zip` · `--timeout 5 text_j2me.jar`) | 넷 다 `PASS` · rc 0(`keydraw_*` 는 §5 · §7-3) |
| `node scripts/check-engine-runner-fixtures.mjs` · `npm run audit` | OK · `AUDIT PASSED` |

- `playability-census.mjs` 는 `progress` · `longplay` 가 `spec.args` 를 받게 한 것뿐이다(§2).
- 부하를 건 `yes` 프로세스는 측정마다 도구가 내렸고, 끝난 뒤 `pgrep -x yes` 는 0 이다.
- `AGENTS.md` 는 `report-repro.mjs` 항의 끝에 포인터 한 문장을 더했다. 줄 수는 main 과 같은 849 다(상한 850).
- proposals 0. `docs/player-updates` 항목 없음(게임이 도는 방식은 바뀌지 않았다).

### 8-A. 게이트② 반려 뒤 고친 것 (`wie-validate-key-schedule-on-emulated-time-so-verdicts-hold-under-host-load-fix`)

검수가 스크립트 두 곳을 반려했다(F1 · F2)와 판정을 막지 않는 발견 넷(F3 ~ F6). 이 절은 그 수정이고 Rust 변경은 0 이다. 위 §8 의 selftest 수는 이 절의 표가 갈음한다.

**F1 — 도구가 어떻게 끝나도 부하와 검증기가 남지 않는다.** `key-replay-stability.mjs` 는 INT · TERM 만 잡았고 검증기는 어느 신호에서도 내리지 않았다. 이제 INT · TERM · HUP 에서 자기가 띄운 `yes` 와 검증기를 직접 내린다. 잡을 수 없는 끝(SIGKILL · 도구의 예외)에는 도구가 띄운 «지킴이» 프로세스 하나가 맡는다: 도구는 띄운 pid 와 끝난 pid 를 지킴이의 stdin 으로 알리고, 지킴이는 그 파이프가 닫히면(= 도구가 사라지면) 목록에 남은 pid 만 내린 뒤 끝난다. 지킴이는 신호를 무시하고 stdin 이 닫힐 때만 끝난다. 검증기의 pid 는 census 의 `validate` 가 받는 다섯째 인자(띄운 자식을 넘겨받는 콜백 · 기본 없음)로 얻는다 — census 자신은 그 인자를 쓰지 않는다.

가짜 검증기(끝나지 않는 `sleep`)와 `--load 2` 로 도구에 신호를 보내고 5초 안에 남은 것을 셌다. 고치기 전은 1회, 고친 뒤는 3회씩이다(load1 98~136).

| 도구에 보낸 신호 | 고치기 전 — 남은 `yes` · 검증기 | 고친 뒤 — 남은 `yes` · 검증기 · 지킴이 |
|---|---|---|
| TERM | 0/2 · 1/1 | 0/2 · 0/1 · 0 (3회 모두) |
| INT | 0/2 · 1/1 | 0/2 · 0/1 · 0 (3회 모두) |
| HUP | 2/2 · 1/1 | 0/2 · 0/1 · 0 (3회 모두) |
| KILL | 2/2 · 1/1 | 0/2 · 0/1 · 0 (3회 모두) |

고치기 전 열은 검수의 표와 같다. selftest 는 네 신호와 «스스로 끝난 경우»(rc 0 · `results.json` 있음 · 잔류 0)를 본다.

**F2 — 기록의 시계는 그 실행이 돈 시계다.** `intake-verify.mjs` 는 `play.clock` 을 이번 호출의 인자에서 적었고, `verify/` 에 이미 있는 플레이 · 장주행은 어느 시계로 돌았든 다시 돌리지 않았다. 이제 census 의 `progress` · `longplay` 가 넘겨받은 인자를 실행 기록의 `args` 에 남기고, `intake-verify` 는 P · P2 · L 기록의 시계(종류와 두 값)가 이번 호출과 다르면 그 기록을 지우고 다시 돌린다 — 엔진 핀이 다른 실행을 버리는 자리와 같은 방식이다. `play.clock` 과 두 값은 플레이 실행 기록에서 읽는다. `emulated_ms` 는 있는데 `args` 가 없는 기록(이 수정 전의 이 브랜치가 남긴 것)은 값을 알 수 없으므로 어느 호출과도 같지 않은 것으로 보고 다시 돌린다.

검수의 재현(SKT 71d1d8235bd1 연습 묶음 · `--play-secs 10 --long 10` · 첫 호출은 `--budget 65 --max-calls 1` 로 플레이까지 돌고 rc 3)을 실제 검증기로 두 순서 모두 돌렸다:

| 순서 | 판정 | `play.clock` | `P.json` 의 `emulated_ms` · `args` | `L.json` 의 `emulated_ms` | 플레이에 쓴 시간(두 호출 합) |
|---|---|---|---|---|---|
| 벽시계 → 새 시계 | playable | `emulated` | 130011 · `["--emulated-clock"]` | 10003 | 167.4초 |
| 새 시계 → 벽시계 | playable | 없음 | 없음 · 없음 | 없음 | 167.2초 |

두 순서 모두 플레이가 두 번 돌았다(합 167초 = 벽시계 실행 약 130초 + 새 시계 실행 약 37초). 고치기 전에는 첫 줄이 `play.clock: emulated` 인데 `P.json` 에 `emulated_ms` 가 없었다(검수 실측). selftest 는 두 순서 · 같은 시계는 그대로 쓰는 경우 · 값만 다른 경우를 본다.

이미 판정이 끝난 묶음(`verify.json` 있음)은 종전대로 `--force` · `--keys` 없이는 다시 보지 않는다. 엔진 핀이 달라도 그렇다 — 같은 규칙이다.

**F3 — «저장소 밖» 검사 하나.** `play-step.mjs` 와 `key-replay-stability.mjs` 가 `intake-verify.mjs` 의 `insideRepo` 를 가져다 쓴다(사본 없음). 그 함수는 아직 없는 디렉터리를 «실제로 있는 가장 가까운 부모»의 실제 경로로 푼다 — `--out` 은 만들기 전에 검사하기 때문이다. 저장소를 가리키는 심링크 아래의 `--out` 은 두 도구 모두 거절하고 저장소 안에 아무것도 만들지 않는다. `intake-verify make-bundle` 도 부모 디렉터리를 만들기 «전에» 검사한다(전에는 저장소 안에 빈 디렉터리를 만든 뒤 거절했다).

**F4 — 기록만으로 다시 돌릴 수 있다.** 늘어난 칸:

| 파일 | 칸 | 언제 적히나 | 값 |
|---|---|---|---|
| `repro.json` | `recipe.clock_step_us` · `recipe.clock_paint_us` | `--emulated-clock` 과 함께 그 값을 줬을 때 | 준 수(µs) |
| `verify.json` | `play.clock_step_us` · `play.clock_paint_us` | 플레이 실행이 그 값으로 돌았을 때 | 준 수(µs) |
| `verify/P.json` · `P2.json` · `L.json` | `args` | 호출자가 검증기 인자를 더 넘겼을 때(지금은 새 시계 인자뿐) | 넘긴 인자 배열 |

값을 주지 않은 칸은 적지 않는다. 그때의 값은 같은 기록에 있는 엔진 핀의 `wie_validate` 기본값이다(지금 50 · 16000) — 기본값을 스크립트에 한 번 더 적지 않으려는 것이다. census 가 스스로 남기는 기록은 `args` 가 없어 그대로다.

**F5 — 값만 주면 거절한다.** `report-repro.mjs run` 과 `intake-verify.mjs` 는 `--emulated-clock` 없이 `--clock-step-us` · `--clock-paint-us` 를 받으면 아무것도 돌리지 않고 rc 2 로 끝난다. 전에는 말없이 벽시계로 돌았다. 인자를 만드는 식은 `report-repro.mjs` 의 `clockArgs` 하나이고 `intake-verify.mjs` 가 가져다 쓴다(전에는 같은 식이 두 파일에 있었다).

**F6 — 고치지 않았다(발견).** 새 시계의 kill 타이머는 `초 × 10 + 300` 이라 `intake-verify` 기본 길이면 플레이 한 번이 `build-slot --long` 임대 1건을 최대 7,500초(125분 · 임대 목표 30분의 4.2배) 쥘 수 있다. 권하는 값: 새 시계일 때 kill 을 `초 × 5 + 300` 으로, 기본 길이를 `--play-secs 360 · --long 480` 으로 — 지금까지 본 최악(새 시계 1초 = 벽시계 3.7초)에서 한 실행이 1,776초로 임대 목표 안이고 kill 은 2,700초다. 기본 길이 실행은 이번에도 재지 않았다.

| 검증 | 결과 |
|---|---|
| `key-replay-stability.mjs selftest` | 7/7(4 + 신호 넷의 잔류 0 · 스스로 끝난 경우 · 심링크 `--out` 거절). 새 셋 중 둘은 고치기 전 red — 셋째는 고친 뒤 더했다 |
| `play-step.mjs selftest` | 8/8(7 + 심링크 `--out` 거절 · 고치기 전 red) |
| `intake-verify.mjs selftest` | 72/72(68 + 두 순서 · 같은 시계와 다른 값 · 값만 준 호출 거절 — 넷 다 고치기 전 red) |
| `report-repro.mjs selftest` | 55/55(53 + 값 기록 · 값만 준 호출 거절 — 둘 다 고치기 전 red) |
| `playability-census.mjs selftest` · `regression-diff.mjs selftest` | 70/70 · 26/26 |
| `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · wasm32 clippy 둘 | 통과(Rust 변경 0). 전체 `cargo test` 와 게임 재현 50회는 다시 돌리지 않았다(티켓 지시) |

- 이 회차가 띄운 `yes` · 가짜 검증기는 pid 로만 내렸고 끝난 뒤 남은 것은 0 이다. 연습 묶음 둘은 저장소 밖 스크래치에 만들어 디렉터리째 지웠다.
- proposals 0. `docs/player-updates` 항목 없음.

### 9. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 고친 9파일의 본문 전체): BOUNDED 66회 / 31쌍 · SUFFIX-ATTACHED 2회 / 2쌍. 이 회차가 새로 쓴 것은 10회이고 전부 저장소에 커밋된 픽스처의 이름이다 — 이 기록 §5 · §7 · §8 의 9회와 `wie_validate.rs` 의 새 통합 테스트가 여는 픽스처 경로 1회. 나머지 56회는 원래 있던 글이다(`AGENTS.md` 20 · `scripts/report-repro.mjs` 5 · `scripts/intake-verify.mjs` 1 · `wie_validate.rs` 30 — 도구는 고친 파일의 전체를 읽는다). SUFFIX-ATTACHED 2회도 원래 있던 주석이다: `wie_validate.rs` 의 영어 낱말(복수형) 하나와 `scripts/playability-census.mjs` 의 메뉴 항목 이름 하나이고, 둘 다 게임 이름이 아니다. 코퍼스 게임의 이름은 이 회차가 쓴 글에 없다 — 게임은 sha256 앞 12자로만 적었다.

<!-- corpus-name-inflow v1 subjects=9 tree=80e81d9111caa6f2 B=66/31 P=0/0 S=2/2 -->
