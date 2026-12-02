## [2026-12-02] fpperf A4 — 키 처리기가 낸 repaint 를 그 틱에 그린다 · 키 → 화면 2 → 1 호스트 프레임(17 → 0 ms · 픽스처 3종) · 타이머 · 키 반복 · 폴링은 고칠 것 없음 (wie-fpperf-a4-input-event-queue-and-timer-latency-measure-and-land)

**무엇을**: 키를 누르면 게임의 키 처리기가 「다시 그려 달라」(`Display.repaint` · WIPI-C `MC_grpRepaint`)고 한다. 엔진은 그 요청을 호스트 프레임의 틱이 끝날 때 이벤트 큐에 넣었고, 그래서 그림은 «키를 받은 틱의 다음 틱»에 나왔다 — 60Hz 에서 한 프레임(16.7 ms) 늦게. 이제 **키 처리기가 그 처리 중에 낸 repaint 는 처리기가 돌아오자마자 큐에 넣는다.** 같은 틱에서 그려진다.

- `net.wie.EventQueue.dispatchEvent`(`wie-midp/src/classes/net/wie/event_queue.rs`): 키 이벤트를 `Display.handleKeyEvent` 로 넘기기 전에 «기다리는 repaint 가 있나»를 적어 두고, 돌아온 뒤 **없었던 경우에만** `System::flush_redraw()` 를 부른다. 이미 기다리던 repaint 는 다른 스레드(게임 루프)의 것이므로 종전대로 틱 끝에 간다.
- `MC_grpRepaint`(`wie-wipi-c/src/api/graphics.rs`): 호스트 화면의 깃발(`Screen::request_redraw`) 대신 엔진의 깃발(`System::request_redraw`)을 세운다. 넘어가는 시점은 틱 끝 · 놓친 깨움 뒤 틱 시작에서 종전과 같고(두 깃발의 규칙이 같다 · `wie_featurephone` 의 `advance` 와 `System::tick_for`), 엔진 깃발에만 있는 자리 하나(같은 스레드의 연속 두 번째 `Thread.yield` — §4-⑶)가 더해진다. 키 처리기에서 부른 것은 위 규칙을 같이 탄다. KTF · LGT 의 clet 은 키를 `CletWrapperCard.keyNotify` 로 받고, 그 호출은 같은 `dispatchEvent` 아래에 있다.
- `System::redraw_requested()`(`wie-backend/src/system.rs`): 그 깃발을 읽는 한 줄.
- 시험 도구 `test_utils::FrameHost`(`test-utils/src/host.rs`): 시험이 움직이는 시계 위의 60Hz 호스트. 틱 · 호스트 깨움 틱 · redraw 되돌려 주기를 `wie_featurephone` 의 `advance` 와 같은 자리에서 한다(호스트 깨움 없음 / 여유 3 ms — 셸이 쓰는 값). «키 → 그 키의 그림»을 호스트 프레임 수와 ms 로 잰다.

**왜**: 캠페인 A4(입력 · 이벤트 · 타이머). 기준선 시트는 이 칸을 「키 → 페인트 1틱 · 줄일 틱이 없다」로 적었는데, 그 자는 «키 뒤의 아무 페인트»를 셌다. clet 픽스처의 키 처리기는 종전 그림을 한 번 더 내보내므로(`MC_grpFlushLcd`) 그 페인트가 먼저 세어졌다. «그 키가 반영된 페인트»로 세면 세 픽스처 모두 한 프레임 뒤였다(§1).

**사용자 영향**: 메뉴 · 글자 입력 · 보드 게임처럼 «키를 받은 자리에서 화면을 고치는» 게임이 키 한 번마다 한 프레임(60Hz 에서 약 17 ms) 빨리 반응한다. 게임 루프가 박자마다 스스로 그리는 게임은 달라지지 않는다 — 그 repaint 는 종전대로 틱 끝에 간다. 게임 속도 · 그리는 횟수 · 저장은 그대로다(§5).

### 0. 대전제 반증 — 먼저 찾아본 것

이 세분류는 여러 번 재어졌다. 남은 것이 있는지를 다시 재서 확인했다.

| 회차 | 잰 것 | 그때 남긴 것 | 이 회차가 다시 본 결과 |
|---|---|---|---|
| 0305 | repaint → 페인트 16.6 ms(틱 끝 전달). «즉시 전달»은 두 번 시도해 두 번 퇴행(`repaint → yield → sleep(60)` 루프 −8% · 한 판 스플래시 정지) → yield 스핀만 즉시 | 게임 루프의 repaint 는 틱 끝 | 그대로 둔다. **키 처리기가 낸 것만** 따로 가른다 — 0305 가 시험한 형상(게임 스레드의 repaint)이 아니다 |
| 0384 · 0498 | WIPI 타이머 깸을 틱 예산 안에서 정확히 · 틱당 발화 상한(1배 1회 · 배속 비례) | 예산 밖 3 ms 에 걸린 깸은 다음 프레임 | 결정적 자로 다시 쟀다 — 25 ms 타이머 최악 1 ms · 10 ms 타이머(콜백 8 ms) 최악 7 ms(§3). 그대로 |
| 0451 | 「짧은 탭 유실」 가설 — 기각(키는 큐에 쌓이고 `keyPressed` 가 받는다) | 없음 | 그대로(시험 `input_precedes_recurring_callbacks_and_pending_paint` 통과) |
| 0556 | 호스트 깨움(opt-in) · repaint 는 «호스트 프레임당 한 번» | 없음 | 그대로. 키 처리기의 repaint 가 그 규칙 밖으로 나가는 경우는 §4-⑵ |
| 0581 | 이벤트 큐 폴링은 그 step 이 시작한 때부터 1 ms | 없음 | 그대로 |
| 0591 · 0598 | 키 직후 스택 넘침 · C 콜백의 «기다림 + 붙듦» | 없음 | 그대로(`cargo test --all` 의 해당 시험 통과 · 스모크 §5) |
| 기준선 0622(#654 · 열려 있음) | `key_to_paint_ticks` 1 · `key_to_paint_ms` 17.1 ~ 18.8(픽스처 2) · `event_share_of_engine_work` 1.2 ~ 9.9% | 「줄일 틱이 없다」 | **틀린 판독이었다** — 그 1틱이 줄일 틱이다(§1) |

시작 핀 `ff11f27f0` 과 이 브랜치의 밑(`origin/main` `7bbad8412`) 사이에 이 경로의 코드는 바뀌지 않았다(`git diff ff11f27f0 7bbad8412 -- '*.rs'` 15파일 = 캔버스 · ARM 코어 · 이미지 · wasm 저장소 — `wie-backend/src/system*` · `executor.rs` · `wie-midp/.../event_queue.rs` · `display.rs` · `wie-wipi-c/src/api/graphics.rs` 0줄). 아래 «전» 값은 `7bbad8412` 에서 쟀고 시작 핀의 값이다.

### 1. 지표와 «전» 값 — 키 → 그 키의 그림

**정의**: 호스트 프레임이 시작하는 순간 `key_down` 을 넣는다. **프레임 수** = 그 키로 그림이 «달라진» 첫 페인트가 난 프레임까지(1 = 키를 받은 틱의 프레임). **ms** = 키를 넣은 때부터 그 페인트까지, 시험 시계로. 그림이 달라졌는지는 페인트마다 화소 색의 해시로 본다(같은 그림을 다시 내보낸 페인트는 세지 않는다). 키 6개(1 ~ 6 — 픽스처가 키 코드만큼 넓은 막대를 그린다) · 호스트 둘(틱 1회/프레임 · 호스트 깨움 여유 3 ms).

재는 명령: `RUST_MIN_STACK=4194304 cargo test -p wie-ktf -p wie-lgt -p wie-j2me --test test_key_to_paint`(시계가 시험 것이라 부하와 무관하게 같은 수가 나온다 — load1 병기 불요).

| 픽스처 | 길 | 전(프레임 · ms) | 후 | Δ |
|---|---|---|---|---|
| `test_data/keydraw_ktf.zip` | WIPI-C clet · `MC_grpRepaint` | 2 · 17 (6/6 · 두 호스트 같음) | 1 · 0 | −50% · −17 ms |
| `test_data/keydraw_lgt.zip` | WIPI-C clet · `MC_grpRepaint` | 2 · 17 (6/6 · 두 호스트 같음) | 1 · 0 | −50% · −17 ms |
| `test_data/draw_j2me.zip` | MIDP `keyPressed → repaint()` | 2 · 17 (6/6 · 두 호스트 같음) | 1 · 0 | −50% · −17 ms |

«0 ms» 는 시험 시계의 눈금(1 ms · 읽기 한 번에 10 µs) 아래라는 뜻이다 — 픽스처의 처리기와 그리기는 1 ms 가 안 걸린다.

**재는 법을 두 번 고쳤다**(틀린 수를 먼저 봤다):

- 「키 뒤의 첫 페인트」로 세면 KTF · LGT 가 1프레임 · 0 ms 로 나온다. clet 픽스처의 키 처리기가 `MC_grpRepaint` 와 함께 `MC_grpFlushLcd` 를 불러 **종전 그림**을 한 번 더 내보내기 때문이다(추적: 키 틱에 막대 52 · 다음 틱에 막대 53). 기준선 0622 의 `key_to_paint_ticks = 1` 이 이 수다.
- 「원시 바이트가 달라진 페인트」로 세면 KTF 만 1프레임으로 나온다. KTF clet 의 그림은 한 번에 두 길로 나가고(clet 의 flush · Java 화면 이미지) 두 길의 화소 형식이 달라, 같은 그림이 다른 바이트로 읽혔다. 색(RGB)으로 해시해 닫았다.

### 2. 분해 — 한 프레임이 어디로 가나

키를 받은 틱의 추적(종전 · `keydraw_lgt` · 틱 번호는 시험 시계 ms):

```
frame 1020   key dispatch → 처리기 → MC_grpRepaint(깃발) · MC_grpFlushLcd(막대 52 = 종전 그림)
             틱 끝 → 호스트가 Redraw 를 큐에
frame 1037   handlePaintEvent → 막대 53 을 그림 → 페인트
```

| 구간 | 종전 | 누구 몫 |
|---|---|---|
| ① `key_down` → 다음 틱 | 0 ~ 16.7 ms(rAF 격자) | 호스트(셸 · S3) — 엔진은 `key_down` 뒤 첫 틱의 첫 이벤트 폴에서 키를 꺼낸다(입력은 큐에서 앞선다) |
| ② 키 처리기 | 픽스처 < 1 ms | 게임 · JVM/ARM(E1 · E5) |
| ③ **처리기의 repaint 가 틱 끝을 기다린다** | **한 프레임(16.7 ms)** | **A4 — 지배항** |
| ④ 그리기 + 표출 | 픽스처 < 1 ms | A1 · B1 |

엔진 몫(② + ③ + ④) 17 ms 가운데 ③ 이 전부다. ③ 은 호스트가 느려도 빨라도 «한 프레임»이다 — 30Hz 기기에서는 33 ms 다.

### 3. 다른 후보 — 재서 가린 결과

| 후보(가설) | 판정 | 근거 |
|---|---|---|
| 키가 다음 틱 · 다음 다시 그리기까지 기다린다 | **절반 참 — 지배항** | 「다음 다시 그리기」가 한 프레임(§2 ③). 「다음 틱」은 호스트의 rAF 격자다(①) |
| 타이머 발화 해상도(틱당 발화 상한) | **고칠 것 없음** | 1배에서 타이머 하나는 호스트 프레임당 1회 발화(0384 · 0498 의 규칙 — 프레임보다 빠른 타이머는 초당 60회). 늦음은 결정적 자로: 25 ms 타이머 최악 **1 ms** · 발화한 틱에서 다시 건 10 ms 타이머(콜백 8 ms) 최악 **7 ms** · 1 ms 타이머(= «되는 대로») 최악 9 ms(호스트 프레임에 맡김 — 0384 의 판정). 실판 값은 §5-⑹ |
| 키 반복 처리 | **엔진에 없음** | 엔진은 호스트가 넣은 `Keyrepeat` 를 1:1 로 넘긴다(MIDP `keyRepeated` · WIPI `keyNotify(3, …)`). 제품 셸은 `key_repeat` 을 보내지 않는다(셸 `lib/engine.ts` 의 결정 — 초기 지연 없는 반복이 lcdui 메뉴에서 탭 1번을 2칸으로 만들었다). 보내는 호스트는 셋이다 — 쥔 키에 100 ms 마다(`wie-app/src/runtime/native.rs` · `wie-web/src/rust/lib.rs` · `src/cli.rs`). 줄일 엔진 구간이 없다 |
| 이벤트 큐 폴링 주기 | **고칠 것 없음** | 폴은 1 ms(그 step 시작부터 — 0581). 키는 틱의 첫 폴에서 나온다(§1 의 «후» 가 1프레임 · 0 ms). CPU 몫은 기준선 0622 의 `event_share_of_engine_work` 1.2 ~ 9.9%(9.9% 는 한 번 그리고 쉬는 표본 — 하는 일이 거의 없는 판의 몫이다) |

### 4. 처방과 그 경계

⑴ **왜 «키 처리기가 낸 것만»인가.** 0305 는 모든 repaint 를 즉시 넘겼다가 두 번 퇴행했다. 그 형상은 게임 스레드가 `repaint` 뒤에 양보 · 수면하는 루프였고, 즉시 시작된 페인트가 그 수면 앞에 끼어들었다. 키 처리기의 repaint 는 이벤트 스레드 자신이 냈고, 처리기가 돌아온 뒤 그 스레드가 다음에 할 일이 곧 그리기다 — 핸드셋의 이벤트 스레드가 하는 순서다. 그래서 조건을 «처리 전에 기다리는 repaint 가 없었고, 처리 뒤에 있다»로 좁혔다. 이미 기다리던 것이 있으면(게임 루프가 그 틱에 먼저 낸 것) 손대지 않는다 — 키가 게임 루프의 repaint 를 앞당기지 않는다(단위 시험 `a_key_handler_s_own_repaint_goes_on_at_once_and_one_already_waiting_is_left_to_the_tick_s_end`). **«처리기가 낸 것만»은 정확한 말이 아니다 — 새는 창이 하나 있다**(게이트② F2 · 코드 판독 · 재현 시험은 없다): «기다리는 repaint 가 있나»는 `Display.handleKeyEvent` 를 부르기 전에 읽는데, 그 안의 `wait_for_guest_threads`(1 ms 씩 최대 250 ms)는 다른 게스트 스레드를 호스트 호출까지 돌게 두는 구간이고 `hold_others` 는 그 뒤에 걸린다. 그 사이 게임 스레드가 낸 repaint 는 처리기가 아무것도 부르지 않았어도 처리기가 돌아올 때 같이 넘어간다(0305 가 시험한 형상이다). 키 이벤트 하나에 많아야 한 번이라 ⑵ 의 상한 안이다.

⑵ **«호스트 프레임당 한 번»(0556 §10)과의 관계.** 틱 시작 때 큐에 [키, Redraw(앞 프레임 끝의 것)] 가 같이 있으면 키가 먼저 나오고, 처리기의 Redraw 는 큐의 것과 합쳐진다(큐는 Redraw 를 하나만 든다) — 그 프레임의 페인트는 하나다. 호스트 깨움 틱 사이에 키가 들어오고 그 프레임이 이미 한 번 그렸다면 그 프레임에 두 번 그린다. 대신 다음 프레임에 그릴 것이 없다 — 합은 같다(키 이벤트 하나에 페인트 하나). 게임 루프가 박자마다 그리면서 키 처리기도 repaint 를 부르는 판은 키 이벤트 하나에 페인트가 하나 는다(종전: 둘이 다음 프레임의 한 번으로 합쳐졌다). 상한은 **키 이벤트 수**다(키 이벤트 하나에 flush 는 많아야 한 번 · 큐는 Redraw 를 하나만 든다). 제품 셸은 키 반복을 보내지 않으므로 거기서는 «누른 횟수 × 2(누름 · 뗌)»이고, 가장 촘촘한 길은 셸의 연타다(`lib/autopress.ts` — 누름 40 ms / 주기 100 ms = 키 이벤트 초당 20). 키 반복을 보내는 호스트 셋(§3)에서는 쥔 동안 초당 10이 더해진다. 연타 형상은 이 회차가 재지 않았고 게이트② 검수가 쟀다 — main ↔ main + 이 PR 릴리스 빌드 · 6판 × 2회 · 키 이벤트 3,600 에 paints 10,971 → 10,952(−0.17%) · 판정 12/12 일치(검수 회신 ⒝).

⑶ **`MC_grpRepaint` 를 엔진 깃발로 옮긴 것.** 호스트 다섯(`wie_featurephone` · `wie_validate` · `wie_cli` · `wie-app` · `wie-web`)의 `Screen::request_redraw` 는 모두 «`Event::Redraw` 를 되돌려 달라»는 뜻뿐이다(읽어서 확인). 엔진 깃발은 그 두 자리에서 똑같이 넘긴다: 틱 끝(호스트가 돌아올 깨움이 없을 때) · 깨움을 놓친 다음 프레임의 틱 시작. **화면 깃발에 없던 자리가 하나 더 있다**(게이트② F3): `System::guest_yielded` — 한 스레드의 연속 두 번째 `Thread.yield` 에서 즉시 넘긴다(0305 의 yield 스핀 규칙). `MC_grpRepaint` 가 이제 그 규칙도 탄다. 순수 clet 에는 `Thread.yield` 를 부를 게스트 Java 스레드가 없어 닿기 어렵고, 스모크 회귀 0(§5)이 그 방증이지 증명은 아니다. 호스트 깃발은 `Screen::resize` 와 SKVM `XDisplay.refresh` 가 계속 쓴다. 한 판 전용 조정은 없다 — 해시 · AID 로 고르는 행 0.

⑷ **안 한 것**: 타이머 콜백이 낸 repaint(게임 루프다 — 0305 · 0556 의 규칙 그대로) · `Notify` 이벤트 처리기가 낸 repaint(재지 않았다).

### 5. 회귀 확인

⑴ **실제 브라우저(제품 wasm 경로)** — headless Chromium · rAF 당 `tick()` 1회 · A = `7bbad8412`(= 시작 핀의 이 경로) · B = `19073e852` · 한 픽스처의 A 와 B 가 같은 순간에 각자의 브라우저에서 돈다 · 키 1 ~ 9 를 700 ms 마다 · 12초 · load1 59. 자는 기준선 0622 의 `audio-probe.mjs`(#654 브랜치)에서 «키 뒤의 아무 페인트»를 «`putImageData` 로 나간 화소가 달라진 페인트»로 바꾼 스크래치 사본이다(`game_lab/fpperf-a4/a4-probe.scratch.mjs` · repo 에 넣지 않았다). 틱 = 키를 넣은 뒤 그 그림까지 돈 `tick()` 수 · ms = 키를 넣은 때부터(키는 틱 직후에 넣으므로 다음 rAF 까지의 기다림 ≈ 16.7 ms 가 양쪽에 똑같이 들어 있다).

| 픽스처 | 호스트 깨움 | 전(틱 · ms 중앙값) | 후 | Δ ms | 키 수 | 그린 횟수 전 → 후 |
|---|---|---|---|---:|---:|---|
| `keydraw_ktf` | 없음 | 2 · 32.6 | 1 · 19.4 | −40.5% | 15 | 47 → 47 |
| `keydraw_lgt` | 없음 | 2 · 33.3 | 1 · 18.9 | −43.2% | 15 | 31 → 31 |
| `draw_j2me` | 없음 | 2 · 29.4 | 1 · 13.6 | −53.7% | 9 | 16 → 16 |
| `keydraw_ktf` | 3 ms | 2 · 33.7 | 1 · 19.4 | −42.4% | 15 | 47 → 47 |
| `keydraw_lgt` | 3 ms | 2 · 32.4 | 1 · 20.0 | −38.3% | 15 | 31 → 31 |
| `draw_j2me` | 3 ms | 2 · 33.8 | 1 · 18.0 | −46.7% | 9 | 16 → 16 |

그린 횟수가 양쪽이 같다 — 페인트가 늘지 않고 한 프레임 앞으로 왔다.

⑵ **게이트**(마지막 코드 트리 · 2026-12-02 04:21 ~ 04:26): `cargo fmt --all -- --check` rc=0 · `cargo clippy --all -- -D warnings` rc=0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` rc=0 · `cargo +beta clippy --all -- -D warnings` rc=0 · `RUST_MIN_STACK=4194304 cargo test --all` rc=0(결과 줄 77 · 1085 통과 · 실패 0). 박자 시험(`wie-j2me/tests/test_pacing.rs`) · 이벤트 큐의 호스트 시험(`a_repaint_reaches_the_guest_once_per_host_frame_on_a_host_that_wakes_the_guest` 외)이 그 안에 있다.

⑶ **엔진 러너**(`AGENTS.md` 의 블록 · debug `wie_validate`): `draw_j2me.jar` PASS · `helloworld_ktf.zip` PASS · `helloworld_lgt.zip` PASS · `keydraw_ktf.zip --inject --expect-last-frame` PASS rc=0(27/27 · paints 79 · 끝 화면 있음) · `keydraw_lgt.zip` 같은 줄 PASS rc=0(27/27 · paints 55) · `text_j2me.jar --timeout 5` PASS.

⑷ **계약**: `node scripts/check-engine-contract.mjs` 144 pass · 0 violation(이 트리로 지은 wasm 12,547,558 B · 글루 41,832 B — export 표면 무변경) · `node scripts/contract-roundtrip.mjs` rc=0(✓ 80 · ✗ 0). 키 시나리오가 적는 「after N frames」(기대 화소 수가 될 때까지 돈 틱 수 · 키 3개씩)가 main 의 최근 green 실행(`engine-contract` run 46727631671)과 이렇게 다르다: D(J2ME) 2 · 2 · 2 → 1 · 1 · 1 · E(KTF) 7 · 2 · 2 → 6 · 1 · 1 · F(LGT) 3 · 1 · 1 → 2 · 1 · 1(F 의 둘째 · 셋째 키는 main 에서도 1 이다 — 그 시나리오가 그렇게 세는 까닭은 읽지 않았다).

⑸ **스모크 게이트**(`scripts/smoke_gate.sh` · 이 브랜치의 release `wie_validate` · `WIE_AOT=off` = 제품 엔진 쪽 · 묶음마다 심링크 `WORKING_DIR` · 요약 `game_lab/fpperf-a4/smoke/summary.txt`):

| 묶음 | 돌린 판 | 결과 | 기준선 대조 | rc | load1 |
|---|---:|---|---|---:|---:|
| KTF 1/3 | 64 | 64 PASS / 0 FAIL | checked 64 · absent 0 · regressions 0 | 0 | 63.5 |
| KTF 2/3 | 63 | 63 PASS / 0 FAIL | checked 63 · absent 0 · regressions 0 | 0 | 74.9 |
| KTF 3/3 | 63 | 63 PASS / 0 FAIL | checked 63 · absent 0 · regressions 0 | 0 | 74.9 |
| LGT | 54 | 54 PASS / 0 FAIL | checked 52 · absent 0 · regressions 0 | 0 | 31.2 |
| SKT | 50 | 50 PASS / 0 FAIL | checked 50 · absent 0 · regressions 0 | 0 | 17.4 |

기준선 292판 전부 대조 · 회귀 0. 스모크는 키를 넣지 않으므로 여기서 도는 바뀐 코드는 `MC_grpRepaint` 의 깃발 경로다(키 쪽은 ⑹).

⑹ **키를 넣은 짝 실행 27판**(`WIE_AOT=off <빌드>/wie_validate --inject --pacing 0 <판>` · A = `7bbad8412` · B = `19073e852` · 한 판의 A 와 B 가 같은 순간에 돈다 · 기본 27키 스크립트 · 표본 = `perf-watch` 의 9판 + `compat.json` 의 playable · input ok 행에서 플랫폼마다 해시 순으로 고르게 6판 · 원자료 `game_lab/fpperf-a4/keyed/`). 이 러너는 틱 사이에 쉬지 않으므로 «한 프레임»이 벽시계로 보이지 않는다 — 여기서 보는 것은 **같게 도는가**다.

| 판 | 판정 A · B | 들어간 키 A · B | 끝난 까닭 | paints | repaint 수 | 그 가운데 다음 틱에 그려진 것 | 타이머 발화 | 타이머 늦음 p50/p95 ms | 끝 화면 있음 A · B | load1 |
|---|---|---|---|---|---|---|---|---|---|---:|
| `0093012b8c36` lgt | PASS · PASS | 27 · 27 | deadline | 309 → 312 | 1 → 1 | 1 → 1 | 312 → 315 | 0/9 → 0/8 | true · true | 24.48 |
| `01e2715ba07a` ktf | UNMEASURED · UNMEASURED | 12 · 12 | max-ticks | 69 → 69 | 68 → 68 | 68 → 68 | 0 → 0 | – | true · true | 10.73 |
| `02bc66e85cf4` skt | PASS · PASS | 27 · 27 | deadline | 134 → 134 | 1 → 1 | 1 → 1 | 0 → 0 | – | true · true | 55.11 |
| `0606d43702e7` lgt | UNMEASURED · UNMEASURED | 16 · 16 | max-ticks | 221 → 221 | 1 → 1 | 1 → 1 | 223 → 223 | 0/0 → 0/0 | true · true | 13.52 |
| `1045007289d8` lgt | PASS · PASS | 27 · 27 | deadline | 229 → 227 | 1 → 1 | 1 → 1 | 228 → 226 | 4/91 → 4/119 | true · true | 24.99 |
| `1065985081fc` ktf | UNMEASURED · UNMEASURED | 11 · 11 | max-ticks | 41 → 40 | 39 → 39 | 39 → 30 | 0 → 0 | – | true · true | 16.79 |
| `155972cac664` ktf | PASS · PASS | 27 · 27 | deadline | 470 → 470 | 1 → 1 | 1 → 1 | 431 → 431 | 0/0 → 0/0 | true · true | 15.29 |
| `2c2ba3b84b98` ktf | UNMEASURED · UNMEASURED | 20 · 20 | max-ticks | 253 → 253 | 127 → 127 | 2 → 2 | 0 → 0 | – | true · true | 10.53 |
| `2f84b8cc870d` skt | PASS · PASS | 27 · 27 | deadline | 170 → 169 | 1 → 1 | 1 → 1 | 0 → 0 | – | true · true | 56.96 |
| `34c48bbae783` lgt | PASS · PASS | 27 · 27 | deadline | 1261 → 1292 | 1 → 1 | 1 → 1 | 1263 → 1294 | 0/2 → 0/1 | true · true | 32.70 |
| `3cc7a9b4cb15` lgt | UNMEASURED · UNMEASURED | 15 · 15 | max-ticks | 164 → 165 | 1 → 1 | 1 → 1 | 166 → 167 | 0/0 → 0/0 | true · true | 11.40 |
| `4503f7e3a825` skt | PASS · PASS | 27 · 27 | deadline | 142 → 139 | 140 → 138 | 140 → 138 | 0 → 0 | – | true · true | 59.53 |
| `4df05a4dc452` ktf | PASS · PASS | 27 · 27 | deadline | 403 → 403 | 202 → 202 | 1 → 1 | 0 → 0 | – | true · true | 11.40 |
| `5814101b8010` lgt | PASS · PASS | 27 · 27 | deadline | 169 → 169 | 1 → 1 | 1 → 1 | 169 → 169 | 3/67 → 3/82 | true · true | 35.70 |
| `6b515884dbc1` lgt | PASS · PASS | 27 · 27 | deadline | 224 → 222 | 1 → 1 | 1 → 1 | 226 → 224 | 0/16 → 0/14 | true · true | 48.09 |
| `7218e8720f8c` ktf | PASS · PASS | 27 · 27 | deadline | 216 → 213 | 214 → 213 | 214 → 211 | 0 → 0 | – | true · true | 13.71 |
| `7f40060723fc` skt | PASS · PASS | 27 · 27 | deadline | 423 → 419 | 211 → 209 | 1 → 1 | 0 → 0 | – | true · true | 56.72 |
| `8238f5449347` j2me | UNMEASURED · UNMEASURED | 11 · 11 | max-ticks | 1 → 1 | 1 → 1 | 1 → 1 | 0 → 0 | – | true · true | 28.76 |
| `835acd535a5f` j2me | PASS · PASS | 27 · 27 | deadline | 526 → 539 | 519 → 529 | 516 → 529 | 0 → 0 | – | true · true | 31.23 |
| `976141a9525b` skt | PASS · PASS | 27 · 27 | deadline | 201 → 198 | 1 → 1 | 1 → 1 | 0 → 0 | – | true · true | 23.84 |
| `9c1c446a36e2` ktf | UNMEASURED · UNMEASURED | 8 · 8 | clean exit | 50 → 45 | 27 → 26 | 3 → 7 | 0 → 0 | – | true · true | 17.25 |
| `a42f77f44955` skt | UNMEASURED · UNMEASURED | 20 · 20 | clean exit | 133 → 131 | 68 → 67 | 2 → 1 | 0 → 0 | – | true · true | 55.40 |
| `af7d82e5e239` lgt | PASS · PASS | 27 · 27 | deadline | 191 → 192 | 1 → 1 | 1 → 1 | 192 → 193 | 2/31 → 2/31 | true · false | 53.03 |
| `bf5b031018aa` j2me | PASS · PASS | 27 · 27 | deadline | 283 → 280 | 282 → 280 | 282 → 280 | 0 → 0 | – | true · true | 27.90 |
| `cf5249e75df3` skt | PASS · PASS | 27 · 27 | deadline | 65 → 66 | 58 → 59 | 13 → 13 | 0 → 0 | – | true · true | 50.64 |
| `d1234e0ddb75` skt | PASS · PASS | 27 · 27 | deadline | 397 → 397 | 199 → 199 | 1 → 1 | 0 → 0 | – | true · true | 20.66 |
| `d9afc4db742c` ktf | PASS · PASS | 27 · 27 | deadline | 162 → 163 | 162 → 162 | 161 → 161 | 0 → 0 | – | true · true | 20.51 |

- 판정 · 들어간 키 수 · 끝난 까닭이 27판 모두 양쪽이 같다. `UNMEASURED` 8판은 키 스크립트를 다 넣기 전에 끝난 판이다(6판은 틱 상한 5천만 — 가벼운 판은 20초 안에 그 수를 넘는다 · 2판은 스크립트가 종료 메뉴로 가서 게임이 스스로 끝냈다). 틱 상한에 걸린 6판과 `af7d82e5e239` 를 상한을 풀고(`--max-ticks 100000000000`) 다시 짝으로 돌렸다(load1 14 ~ 22 · `game_lab/fpperf-a4/keyed2/`): 7판 모두 PASS · PASS · 키 27 · 27 · paints 174 = 174 · 366 → 367 · 73 = 73 · 333 → 336 · 279 = 279 · 1 = 1 · 323 = 323 · 타이머 발화 379 = 379 · 282 = 282 · 324 = 324 · 타이머 늦음 p50/p95 0/0 → 0/0(세 판 모두).
- paints 합 6,907 → 6,929(+0.3%) · 판별 차 −10.0 ~ +2.5% · 중앙값 0.0%. 가장 큰 −10% 는 7초에 스스로 끝난 판의 50 → 45 다(같은 순간의 load1 17).
- 「다음 틱에 그려진 repaint」(`redraw_cross_tick` — `Display.repaint` 길만 센다)가 준 판: `1065985081fc` 39 가운데 39 → 30, 키를 27개 다 넣은 재실행에서는 repaint 72 = 72 가운데 72 → 29 · `2c2ba3b84b98` 는 재실행에서 6 → 3. 키 처리기가 repaint 를 부르는 판에서 그 수만큼이 키의 틱으로 왔다. 그 밖의 판은 ±수 건(부하에 따라 틱이 갈리는 자리가 달라진다).
- **타이머 늦음**(WIPI 타이머가 도는 12판): p50 은 양쪽이 같다(0 ~ 4 ms). p95 는 0 ~ 119 ms 로 판마다 다르고 A · B 가 같은 크기다 — 큰 값은 게임의 한 프레임이 타이머 주기보다 길 때다(0518 의 판독 · 벽시계 · load1 11 ~ 53). 이 회차는 타이머 코드를 건드리지 않았다.
- `af7d82e5e239` 의 끝 화면이 첫 실행에서 A 있음 · B 없음으로 갈렸다. 짝으로 세 번 더 돌렸다: 없음 · 없음(load1 59) → 있음 · 있음 → 있음 · 있음(load1 15). 빈 끝 화면은 **A 에서도 난다** — 부하가 높을 때 마감 순간이 그 판의 화면 전환(지운 뒤 그리기 전)에 걸리는 것이고, 이 변경의 것이 아니다. 네 번 모두 PASS · 키 27 · 27 이다.

⑺ **`perf-watch`**(repo 의 속도 감시 자 · A = `7bbad8412931` · B = `19073e852a80` · 표본마다 A 와 B 동시 · browser 3회 + 한 표본 짝 재측 3회 · native 2회 · `node scripts/perf-watch.mjs run/judge/report` · 증적 `game_lab/fpperf-a4/pw/perf.md`): **퇴행 0 · 못 잰 칸 0/15 · noisy 0.**

| 축 | 표본 | 회별 느려짐 % | 중앙값 | 문턱 | 판정 |
|---|---|---|---:|---:|---|
| browser(30초 paints · 기본 키 주기) | `835acd535a5f` | 0.1 · −0.1 · −0.1 | −0.1 | 5 | ok |
| | `bf5b031018aa` | −0.4 · 0 · 0 | 0 | 5 | ok |
| | `976141a9525b` | 0 · −0.2 · 1.8 | 0 | 5 | ok |
| | `d1234e0ddb75` | 0 · 0 · 0 | 0 | 5 | ok |
| | `1065985081fc` | 0 · 0 · 0 | 0 | 5 | ok |
| | `155972cac664` | 1.1 · 0.2 · −0.6 | 0.2 | 5 | ok |
| | `0606d43702e7` | −1.1 · −0.2 · −0.2 | −0.2 | 5 | ok |
| | `3cc7a9b4cb15` | 31.5 · 31.3 · 1.9 → 짝 재측 −24.0 · 0 · −0.3 | 31.3 → −0.3 | 27.8 | alarm → 짝 재측 ok |
| native(CPU ms / 5천만 틱 · `WIE_AOT=off`) | `8238f5449347` · `1065985081fc` · `155972cac664` · `0606d43702e7` · `3cc7a9b4cb15` | −0.4 ~ +0.5 | −0.4 ~ +0.3 | 5 | ok × 5 |
| native(CPU ms / 1000 paints) | `835acd535a5f` · `d1234e0ddb75` | −0.1 ~ 0 | −0.1 ~ 0 | 5 | ok × 2 |

`3cc7a9b4cb15` 의 browser 값은 A 430 · 428 · 327 · 326 · 317 · 322 / B 327 · 326 · 321 · 429 · 317 · 323 이다. 이 판은 같은 빌드가 약 320 과 약 430 두 박자를 오간다(0617 §4 가 먼저 적었다 — 그 회차도 첫 두 쌍을 −25% 로 잘못 읽었다). 처음 세 쌍만 보면 B 가 느리게 읽히는데, 넷째 쌍에서는 A 가 326 · B 가 429 다. 두 박자가 양쪽에 다 나온다 — 이 변경의 것이 아니다. native 는 2회뿐이다(임대 하나에 넣을 수 있는 만큼) — 정식 3회 + 주간 판정은 재점검 회차(F1)와 주간 감시의 자리다.

### 6. 한계 · 이 회차의 운용

- **실기에서 재지 않았다.** 잰 것은 시험 시계 위의 호스트 프레임 수와 headless Chromium 의 ms 다. 「체감이 빨라진다」는 한 프레임(60Hz 에서 16.7 ms)이 준 데서 나오는 기대다.
- **키 처리기가 repaint 를 부르는 판이 코퍼스에 몇인지는 세지 않았다.** 키를 넣은 27판 가운데 `redraw_cross_tick` 이 뚜렷이 준 판은 둘이다(§5-⑹) — 그 수는 `Display.repaint` 길만 세고(`MC_grpRepaint` 길은 계수기가 없다), 틱 사이에 쉬지 않는 러너의 값이다.
- 타이머 콜백 · `Notify` 처리기가 낸 repaint 는 종전대로 틱 끝에 간다(§4-⑷).
- 기준선 시트(#654 · 열려 있음)의 `key_to_paint_ticks` · `key_to_paint_ms` 는 «키 뒤의 아무 페인트»를 센다. 그 자로는 이 변화가 안 보인다(clet 픽스처에서 1틱 → 1틱). 브라우저 값(§5-⑴)은 그 스크립트의 스크래치 사본으로 쟀고 repo 에 넣지 않았다 — 그 파일은 #654 의 것이다.
- long 빌드 슬롯(1칸)을 기다린 시간이 이 회차의 절반이다. 첫 임대(KTF 스모크)는 상한 3600초를 다 기다린 뒤 돌았다. 줄 서 있던 내 대기자 셋이 상한에 같이 걸리면 에뮬레이터가 5개가 되므로 둘을 거두고, 남은 일을 임대 둘에 묶어 차례로 돌렸다(LGT ‖ SKT 스모크 → 키 넣은 짝 27판 / 키 재실행 → `perf-watch` browser 3회 → native 2회). `scripts/perf-watch.sh compare` 드라이버(회마다 임대 1건)는 그래서 쓰지 않고 그 안의 `perf-watch.mjs run` 을 같은 임대 안에서 불렀다. `3cc7a9b4cb15` 의 짝 재측 3회와 `af7d82e5e239` 의 재실행 1회, 브라우저 픽스처 측정은 30초 안팎의 단발로 short 풀에서 돌렸다. 동시 에뮬레이터는 3개를 넘기지 않았다.
- 측정 원자료 · 스모크 산출물 · 스크래치 탐침은 `game_lab/fpperf-a4/`(git-ignore) · 스크래치 드라이버는 `/tmp/fpperf-a4/`(repo 밖). 표본은 sha12 로만 적었다.
- 게임 파일명 유입(`node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더하거나 고친 12파일): 유입 16건(BOUNDED) · 판단 필요 0건(SUFFIX-ATTACHED) — 게이트② 수정 회차에서 다시 돌린 값이다(모집단 stem 469개). 처음 낸 값은 4건이었고 는 12건은 게임 이름이 아니라 이 저장소가 커밋해 둔 `test_data/` 픽스처의 이름이다: 다른 레인의 스크래치 트리(`game_lab/fpperf-e3/tree/`)가 코퍼스 디렉터리 아래에 놓여 그 안의 픽스처 꾸러미가 모집단에 들었다(본문이 바뀌어 는 것이 아니다 — 수정 회차가 더한 문장에는 픽스처 이름도 게임 이름도 없다). 게임 이름은 종전과 같은 4건이고 넷 다 이 회차가 고친 소스 세 파일(`wie-backend/src/system.rs` · `wie-midp/.../event_queue.rs` · `wie-wipi-c/src/api/graphics.rs`)에 main 에서부터 있던 주석이다 — 이 회차가 그 파일들에 더한 줄에는 한글이 0줄이다(`git diff origin/main...HEAD` 의 `+` 줄로 확인). 이 회차가 새로 쓴 글에는 게임 이름이 없다.

### 7. 후속 제안(카드로 올리지 않았다 — 회신에만 적는다)

1. **기준선 시트의 A4 · G2 지표를 «그림이 달라진 페인트»로.** #654 의 `audio-probe.mjs` 가 `key_to_paint_*` 를 «다음 페인트»로 센다. clet 픽스처에서 그 페인트는 처리기가 다시 내보낸 종전 그림이다. `putImageData` 로 나간 화소의 해시가 달라진 페인트로 세면 이 회차의 2 → 1 이 그 표에 나온다(스크래치 사본 `game_lab/fpperf-a4/a4-probe.scratch.mjs` 가 그 15줄이다). #654 의 코드라 여기서 고치지 않았다 — F1 이 G2 를 다시 잴 때 필요하다.
2. **G2(키 입력 → 화면 반영)의 남은 한 프레임은 호스트 쪽이다.** 엔진은 `key_down` 뒤 첫 틱에서 키를 받아 그 틱에 그린다. 그 앞의 0 ~ 16.7 ms(다음 rAF 까지)는 셸의 틱 격자다(S3 의 자리 — 키가 왔을 때 틱을 당겨 돌릴지는 셸의 결정이다). 잰 값: 브라우저에서 키 → 그림 13.6 ~ 20.0 ms(§5-⑴)는 거의 전부가 그 기다림이다 — 시험 시계로 잰 틱 안의 몫은 1 ms 눈금 아래다(§1).
3. **`3cc7a9b4cb15` 의 두 박자**(약 320 ↔ 약 430 paints / 30 s · 같은 빌드)는 이 회차에서도 6쌍 가운데 A 2회 · B 1회가 높은 박자였다. 0617 이 E3(실행기 · 프레임 예산)의 질문으로 넘겼고 그대로다 — 한 판이 실행마다 25% 다른 속도로 도는 것이므로 측정 잡음 이전에 이용자가 겪는 차이다.

<!-- corpus-name-inflow v1 subjects=12 tree=ef4edfce553583c9 B=30/16 P=0/0 S=0/0 -->
