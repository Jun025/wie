## [2026-12-02] SKT `AudioClip.loop` — 소리 스레드에서는 반복이 끝날 때까지 돌아오지 않는다 · 배경음을 51 ms 마다 처음부터 다시 틀던 판을 고쳤다 (wie-fpperf-a2b-skt-clip-loop-restarts-every-51ms-fix)

**무엇을**: SKT `AudioClip.loop()` 를 «소리 스레드» 에서 부르면 그 반복이 끝날 때까지 돌아오지 않게 했다. 그동안 다른 스레드가 같은 클립에 `stop()` · `close()` 를 부르면 `loop()` 가 `com.skt.m.UserStopException` 으로 끝나고 소리도 멎는다. 다른 스레드의 `open()` 이면 정상으로 돌아온다. 소리 스레드가 아닌 곳의 `loop()` 는 종전처럼 바로 돌아온다. 기다리는 길은 0465 가 `play()` 에 넣은 것 그대로다 — 반복에는 «끝» 이 없다는 조건 하나만 더했다.

**왜**: 캠페인 fpperf-2026-12 의 A2 회차(0619)가 찾은 결함이다(worklog `2026-12-01-fpperf-a2-sound-parse-and-sequence-build#p0`). `c6cadf75c454` 가 길이 7,688 ms 인 반복 곡을 54초 동안 988번 시작했다.

**사용자 영향**: SKT 세 판의 배경음이 제대로 난다. `c6cadf75c454` 는 곡의 앞 0.05초만 되풀이되던 것이 끝까지 흐르고, `14a62a8521a0` · `2b6d78567795` 는 시작하자마자 끊기던 반복 곡이 흐른다(§4-3 — 같은 결함의 다른 얼굴이다). `9a2cf5ffc9d3` 은 게임이 `close()` 만 부르는 한 자리에서 곡이 처음부터 다시 시작한다 — 종전에는 그대로 흘렀다(§6). 그 밖에 잰 SKT 판의 소리 명령은 같거나 실행마다 갈리는 범위다. 부팅 · 화면 판정은 그대로다(§4-4).

### 1. 원인 — 실행과 바이트코드 양쪽에서 확인했다

**바이트코드**(`javap -c -p` · 그 판의 소리 클래스 `run()`): 소리 스레드의 몸통이 아래 꼴이다.

```
while (on) {
  try {
    if (요청 != -1) { clip.open(곡[요청]); if (반복) clip.loop(); else clip.play(); 마지막 = now; }
    else if (now - 마지막 > 1500 && 배경음 != -1) { clip.open(곡[배경음]); clip.loop(); }
    clip.close();
    Thread.sleep(50);
  } catch (Exception e) {} finally { clip.close(); }
}
```

곡을 바꾸는 쪽(게임 스레드)은 `clip.stop()` 을 부른 다음 `요청` 을 적는다. 즉 이 스레드는 «`loop()` 는 누가 `stop()` 할 때까지 돌아오지 않는다» 를 전제로 쓰였다. `loop()` 가 곧바로 돌아오면 `close()` → `sleep(50)` → 다음 바퀴의 `open()`(앞 핸들을 놓으면서 `Stop`) → `loop()` 가 50 ms 마다 되풀이된다. 티켓의 «간격 중앙값 51 ms» 가 이 `sleep(50)` 이다.

### 2. 영향 범위 — SKT 코퍼스 전수(정적)

SKT 코퍼스 84파일(고유 해시 82판)의 클래스 전부를 `javap -c -p` 로 풀어 `AudioClip.loop()` 호출 지점을 셌다(호출자는 이름 + 서술자 전체로 맞췄다 — 난독화된 판은 같은 이름의 오버로드가 많다).

| 무엇 | 수 |
|---|---|
| `loop()` 호출 지점이 있는 판 | **75 / 82** (지점 77) |
| 호출 메서드가 `run()` | 69 지점 |
| 호출 메서드가 도우미이고 그 도우미의 호출자가 `run()` 뿐 | 8 지점 |
| 그 밖(게임 스레드에서 부르는 `loop()`) | **0** |
| 지점을 감싸는 `catch` | `Exception` 77/77 · 그중 `UserStopException` 을 이름으로 잡는 것 2(`47fe675bfffd` · `d1234e0ddb75`) |
| 그 `run()` 이 화면을 그린다(`Graphics` · `repaint`) | 0 |
| 다른 스레드가 부르는 `stop()` 이 있는 판 | 64 |
| `stop()` 은 없고 다른 스레드가 부르는 `close()` 가 있는 판 | 11 |
| 둘 다 없는 판(막힌 `loop()` 를 끝낼 길이 없다) | **0** |

- 77 지점 전부가 0465 가 `play()` 로 센 것과 같은 소리 스레드다(`if (반복) loop(); else play();` 가 한 `try` 안에 있다). 그래서 «소리 스레드» 판정은 `play()` 의 것을 그대로 쓴다(Java 스택에서 호출자 또는 그 호출자가 `run()V`).
- `loop()` 가 없는 7판: `31c90441f639` · `4503f7e3a825` · `71d1d8235bd1` · `990ae27f67e6` · `abc0c5789259` · `f6fe2adc8cce` · `fb7a86ce425b`. 이 판들은 바뀌는 것이 없다.

### 3. 근거 — 실제 기기의 `loop()`

- **SDK 인터페이스**(`KEmulator-mmpp.jar` 의 `com.skt.m.AudioClip` · `javap -p`): `loop() throws UserStopException, IOException` — `play()` 와 같은 선언이다. `UserStopException` 은 «재생을 기다리던 호출을 사용자의 `stop()` 이 끊었다» 는 예외라, 곧바로 돌아오는 메서드는 던질 수 없다.
- **코퍼스**(§2): 75판 전부가 `loop()` 를 소리 스레드의 `try { … } catch (Exception)` 안에서 부르고, 전부에 다른 스레드가 부르는 `stop()` 또는 `close()` 가 있다. `47fe675bfffd` · `d1234e0ddb75` 는 그 `catch` 가 `UserStopException` 이다.
- **`open → loop → close` 가 한 줄로 이어지는 판들**: `loop()` 다음에 기다림 없이 `close()` 가 온다. `loop()` 가 곧바로 돌아오는 기기였다면 그 `close()` 가 곡을 바로 끝낸다 — 이 엔진이 «`close` 는 소리를 끊지 않는다» · «닫힌 클립이 남긴 반복을 다음 반복이 끊는다(`orphanLoops`)» 를 따로 두어야 했던 까닭이 이것이다.
- **다른 구현 — KEmulator**: `AudioClipImpl.loop()` 는 `AC.play(255, 3)` 을 부르고 **곧바로 돌아온다**(`play()` 만 `startLock.wait` 로 기다린다). 숨기지 않는다 — 이 회차는 KEmulator 가 아니라 인터페이스 선언과 코퍼스의 호출 꼴을 따랐다. KEmulator 로 이 판을 돌리면 같은 50 ms 재시작이 난다(그 `run()` 의 꼴이 그렇다).
- `loop()` 다음에 정상으로 돌아왔을 때 그 스레드가 곧바로 하는 일(77 지점 · 직선 경로와 `goto` 만 따라갔다): `close()` 22 · `run()` 끝 12 · 바퀴 처음으로 11 · `sleep`/`wait` 10 · `open()` 4 · 분기 뒤(따라가지 않았다) 18.

**실행**(§4 의 짝 실행 · 클립의 debug 로그로 게스트가 부른 메서드를 셌다): `c6cadf75c454` 60초에 «전» `open` 778 · `loop` 775 · `close` 1,778 — 바퀴마다 `open` 1 · `loop` 1 · `close` 2(몸통 + `finally`)다. «후» 는 `open` 6 · `loop` 3 · `close` 179.

### 4. 측정 — 짝 실행

한 판의 «전»(`origin/main` `d70326805` 의 release `wie_validate`)과 «후»(이 브랜치)를 **같은 순간에** 띄웠다(프로세스 2개 · `--inject --keep-timeout --max-ticks 100000000000 --pacing 8` · `WIE_AOT=off` · `WIE_AUDIO_DUMP`). 0619 의 실행 꼴 그대로다. 전부 `build-slot run --long` 임대 안이다. «전» 바이너리는 고친 것을 되돌린 트리에서 따로 지었다(처음 지은 것은 빌드 도중 소스를 고쳐 섞였고 버렸다 — 크기가 다르다).

**4-1. `c6cadf75c454` 60초**(load1 38.4):

| | 전 | 후 |
|---|---|---|
| 싱크가 받은 Play | 778 | **6** |
| 그중 반복 재생 | 775 | 3 |
| 길이 7,688 ms 반복 곡의 시작 | **774**(54.1초 · 간격 중앙값 56 ms) | **2** |
| Stop | 777 | 5 |
| 서로 다른 클립 | 5 | 5 |
| 게스트의 `open` / `loop` / `play` / `stop` / `close` | 778 / 775 / 3 / 13 / 1,778 | 6 / 3 / 3 / 13 / 179 |
| 판정 · paints | PASS · 513 | PASS · 529 |

- «후» 의 그 곡은 4.9초에 시작해 0.46초 뒤 게임의 `stop()` 으로 멎고, 5.8초에 다시 시작해 실행이 끝날 때까지(53초) 끊기지 않는다. 60초면 7,688 ms 곡이 일곱 바퀴 돈다 — 반복은 싱크가 하므로 Play 는 한 번이다.
- 0619 의 «988번 · 중앙값 51 ms» 와 이 실행의 «774번 · 56 ms» 는 같은 `sleep(50)` 이다. 부하가 다르다(스레드의 한 바퀴가 그만큼 늘어진다).

**4-2. 0619 의 SKT 표본 셋 · 60초**(load1 50.6 · 100.5 · 85.2):

| 판 | Play 전 → 후 | Stop | 게스트 호출 | 판정 |
|---|---|---|---|---|
| `b42e4242866b` | 7 → 7 | 6 → 6 | 같다(`open` 7 · `loop` 1 · `play` 6 · `close` 15) | **명령 열 동일** |
| `d1234e0ddb75` | 5 → 5 | 5 → 5 | `stop` 5 → 8, 나머지 같다 | **명령 열 동일** |
| `97506b6246e2` | 13 → 13 | 12 → 12 | 같다(`stop → open → loop` 1 · `stop → open → play` 12) | 열세 번 가운데 아홉째 효과음 하나가 다른 클립이다(9.8초 · 게임이 고른 소리가 다르다 — 키가 벽시계로 들어간다). 순서 · 수 · 호출은 같다 |

**4-3. 정적 조사가 가른 꼴 16판 · 30초**(load1 60 ~ 101): 스레드가 `loop()` 뒤에 스스로 `stop()` 을 부르는 꼴 6 · `loop()` 뒤에 아무것도 없는 꼴 4 · `UserStopException` 을 잡는 꼴 1 · `close()` 로만 끊는 꼴 3 · 도우미를 거치는 꼴 2.

- **명령 열 동일 10판**: `090877d7a3e0` · `1367261bc3ee` · `2f84b8cc870d` · `47fe675bfffd` · `55c453b46254` · `640428a9cf9e`(소리 0) · `7f40060723fc` · `9e2307e4fa88` · `ccb45e6b8d80` · `f483ba078c14`.
- **고쳐진 것 2판 — 같은 결함의 다른 얼굴이다**: `14a62a8521a0` · `2b6d78567795` 의 스레드는 `open → loop → stop → close` 를 한 줄로 부른다. `loop()` 가 곧바로 돌아와서 **자기 `stop()` 이 방금 튼 반복 곡을 끊었다** — 시작에서 Stop 까지 «전» 19 ms(`14a62a8521a0`) · 0 · 1 · 1 · 0 ms(`2b6d78567795` 의 네 번). «후» 는 다음 소리가 끊을 때까지 흐른다(140 · 2,269 · 10 ms · 끝까지). 이 두 판은 배경음이 사실상 나지 않았다.
- **바뀐 것 1판 — 좋아진 것도 나빠진 것도 아니다**: `9a2cf5ffc9d3`(§6).
- **실행마다 갈리는 것 3판**: `0262a4fe3389`(Play 19 → 18) · `688a87e210d8`(13 → 14) — `open` 뒤에 `play` 가 오기 전에 다음 요청이 덮는 횟수가 하나 다르다(게스트 호출 열의 꼴은 같다). `e9ea67541b01`(10 → 10) — 긴 곡 둘의 순서가 바뀌었고, 두 쪽 다 30초 동안 `loop()` 를 한 번도 부르지 않았다.
- 16판에서 «전» 에 들리던 클립이 «후» 에 빠진 것 0.

★정적 조사가 가른 나머지 13판(`d1b55085bddc` · `d6abd6258d08` · `dae153ad28ba` · `e9b262f8f297` · `66959afab216` · `d1dce4a36141` · `f2ae515201f2` · `2d66945008c1` · `2f5246006bd8` · `c107462e5f8a` · `eefc947d8337` · `08aa799c11b0` · `85f03ca7389e`)은 **재지 못했다** — 둘째 `--long` 임대를 기다리는 동안 이 기록을 썼다(long 풀 1칸에 캠페인 레인이 줄을 섰다 · 첫 임대의 대기 32분).

**4-4. `smoke_gate`**(짝 실행과 같은 임대 · «후» 의 release 바이너리 · `WIE_AOT=off PLATFORM_FILTER=skt WORKING_DIR=game_lab/working` · load1 124): `ran 50 titles: 50 PASS / 0 FAIL` · `checked 50 baseline titles, 0 absent, 0 regressions` · rc=0.

### 5. 시험 · 되돌리면 red

`loop_on_a_sound_thread_blocks_until_another_thread_ends_it`: 소리 스레드(`run()` 직속 · 도우미 경유)가 `loop()` 를 부르고, 곡 길이의 세 배가 지나도 돌아오지 않는다. 다른 스레드의 `stop()` · `close()` 는 `UserStopException` 으로, `open()` 은 정상 반환으로 끝낸다. 세 경우 모두 싱크가 받은 것은 `Play(repeat)` 하나와 `Stop` 하나다.

| 변이 | 결과 |
|---|---|
| `loop()` 가 곧바로 돌아온다(종전 동작) | 그 시험 FAILED — `loop() returned while the clip was looping` · `left: 1 right: 0` |
| 기다림이 반복을 «끝난 곡» 으로 본다(`!looping` 을 뺀다) | 그 시험 FAILED — 같은 줄 |
| 원상태 | `wie_audio_clip` 9/9 통과 |

소리 스레드가 아닌 곳의 `loop()` 가 막지 않는 것은 종전 시험(`audio_clip_drives_the_audio_sink` · `audio_clip_loop_stops_loops_orphaned_by_close`)이 잡는다 — 그 둘은 시험 본체에서 `loop()` 를 부르고, 막히면 끝나지 않는다.

### 6. 한계 — 숨기지 않는다

- **`close()` 가 막힌 `loop()` 를 «예외» 로 끝낸다 — 0465 가 `play()` 에 택한 것을 따랐고, 한 판에서 그 값이 보였다.** `9a2cf5ffc9d3` 의 스레드는 «틀어라» 깃발을 `loop()` 가 **정상으로** 돌아왔을 때만 내린다. 새 소리를 청하는 길(`close()` → 깃발 · 곡을 적는다 → `notify`)은 예외여야 맞게 돈다(정상 반환이면 스레드가 방금 적힌 깃발을 내려 새 소리가 사라진다). 그런데 그 판에는 `close()` 만 부르고 깃발을 건드리지 않는 길이 하나 더 있다(소리가 켜져 있을 때의 «멈춤»). 그 길에서 «전» 은 닫힌 클립의 곡이 **그대로 흐르고**(이 엔진의 `close` 는 소리를 끊지 않는다), «후» 는 곡이 **처음부터 다시 시작한다**(예외 → 깃발이 살아 있다 → 다시 연다). 30초 실행에서 한 번(8.1초 · 0.6초 뒤 효과음이 덮는다). 실제 기기에서 그 자리가 «멎는다» 인지는 `close()` 가 기다리는 호출을 어떻게 끝내느냐에 달렸고(KEmulator 는 정상 반환 · 0465 §1), 이 회차는 재지 못했다.
- **「소리 스레드」 는 스택 깊이로 읽는다**(0465 의 `ponytail:` 주석 그대로). 게임 루프의 `run()` 이 `loop()` 를 직접 부르면 그 게임이 선다. 코퍼스에는 없다(§2 — 77 지점의 `run()` 가운데 화면을 그리는 것 0).
- **KEmulator 의 `loop()` 는 막지 않는다**(§3). 실제 기기에서 잰 것이 아니라 인터페이스 선언과 82판의 호출 꼴에서 읽은 의미다.
- 한 클립에 기다리는 스레드는 하나로 본다(`blocking` 칸 하나 — 0465 그대로).
- 짝 실행은 판당 한 번이다. `2b6d78567795` 의 paints 가 5,106 → 4,464(−12.6%)로 갈렸는데 되풀이해 재지 못했다 — 같은 임대의 다른 15판은 −4.3 ~ +1.5% 안이고, 0465 가 같은 판을 두 번 짝으로 쟀을 때는 5,191/5,191 · 5,137/5,131 이었다(그때는 `play()` 만 기다렸다). 기다리는 스레드는 20 ms 마다 깬다. 30초 안에 `loop()` 에 닿지 않은 판은 그 실행으로 말할 수 있는 것이 없다 — `2f84b8cc870d` · `47fe675bfffd` · `55c453b46254` · `640428a9cf9e` · `9e2307e4fa88` · `e9ea67541b01` 이 그렇다.

### 7. #651(A2)과 겹치는 자리

#651 은 같은 파일의 `open` 을 고친다(싣기를 앞 핸들을 놓기 전으로). 이 회차는 `loop` · 기다림 · 시험이다. `git merge-tree --write-tree`(이 회차의 트리 × #651 head `674cf3ba3`) rc=0 — 줄이 겹치지 않아 어느 쪽이 먼저 가도 된다. #651 이 `open` 에 단 주석의 «`c6cadf75c454` 가 60초에 992번 연다» 는 이 회차 뒤에는 «고치기 전» 의 값이다(6번).

### 검증

- 네 게이트(코드 커밋 `e040f5648` 의 트리): `cargo fmt --all -- --check` rc=0 · `cargo clippy --all -- -D warnings` rc=0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` rc=0 · `RUST_MIN_STACK=4194304 cargo test --all` rc=0(1,076 통과 · 0 실패) · `cargo +beta clippy --all -- -D warnings` rc=0.
- 러너 줄(debug `wie_validate` · 기본 AOT): `draw_j2me` · `helloworld_ktf` · `helloworld_lgt` PASS · `keydraw_ktf`(paints 79) · `keydraw_lgt`(paints 55) `--inject --expect-last-frame` PASS rc=0 · `text_j2me --timeout 5` PASS.
- `node scripts/check-worklog-json.mjs` OK · `node scripts/player-data.mjs` OK(429 titles · 197 updates).
- 게임 파일 바이트 수정 0 · 해시/AID 키 행 추가 0 · 잠금 해제 0. 풀어 본 클래스 · dump · 로그는 전부 repo 와 코퍼스 밖 스크래치다.

### 후속

- 제안 1(worklog `2026-12-02-fpperf-a2b-skt-clip-loop-restarts-every-51ms-fix#p0`): `close()` 로만 끊는 11판에서 «멈춤» 뒤에 곡이 계속 나는지 가른다(§6 첫 줄).
- 카드로 올리지 않은 것: 소리 스레드의 `play()` · `loop()` 가 둘 다 기다리게 되어, «`close` 는 소리를 끊지 않는다» 와 `orphanLoops` 를 타는 길은 소리 스레드가 아닌 곳의 호출뿐이다(코퍼스 0 지점). 지울 수 있는지는 전수 실행으로 한 번 세어야 한다 — 값이 작아 적기만 한다.

게임 파일명 유입(`node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더하거나 고친 4파일): 유입 12건(BOUNDED · 19회) + 판단 필요 0건(SUFFIX-ATTACHED). 6건은 이 기록의 러너 줄에 적은 커밋된 픽스처 이름(`test_data/` · 게임이 아니다)이고, 6건 13회는 `wie_audio_clip.rs` 에 원래 있던 주석 · 시험의 이름이다(도구는 고친 파일의 본문 전체를 읽는다). 이 diff 의 `+` 줄에는 1회 — 원래 있던 주석 한 줄의 줄바꿈이 바뀌었다. 판은 sha12 로만 적었다.

<!-- corpus-name-inflow v1 subjects=4 tree=380b33e7a31b9854 B=19/12 P=0/0 S=0/0 -->
