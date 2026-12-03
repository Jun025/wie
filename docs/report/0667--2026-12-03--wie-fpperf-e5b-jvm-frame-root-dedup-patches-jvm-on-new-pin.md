## [2026-12-03] RustJava `jvm` 을 `patches/jvm` 으로 들여, 돌고 있는 프레임의 GC 뿌리 목록이 같은 객체를 한 번만 담게 했다 · SKT · J2ME 64판 가운데 32판이 중복으로 자라고 있었다 · 브라우저에서 심한 판은 60초에 wasm 메모리 2.5 GiB → 11 MiB (wie-fpperf-e5b-jvm-frame-root-dedup-patches-jvm-on-new-pin)

**무엇을**: RustJava `jvm` 0.7.1 은 Java 메서드가 참조를 읽거나 · 만들거나 · 돌려받을 때마다 그 메서드 프레임의 «뿌리 목록» 에 한 줄을 더하고, 메서드가 끝날 때만 비운다. 이미 있는 객체인지는 보지 않는다. 끝나지 않는 메서드(게임의 주 루프)에서는 같은 객체 몇 개가 끝없이 다시 올라간다. crates.io tarball 을 `patches/jvm` 으로 들이고, 덧붙는 자리 일곱을 `StackFrame::root` 하나로 모아 «목록이 버퍼를 다 채웠을 때 중복을 버리게» 했다. 첫 등장 순서는 그대로다.

**왜**: 캠페인 fpperf-2026-12 의 E5b · 운영자 채택 `2026-12-02-fpperf-e5-jvm-method-context-one-pointer-root-scan-binary-search#p0`. E5(0635 §6)는 SKT 한 판(`976141a9525b`)의 누수로 적었다. 새 핀에서 다시 재니 그 판은 더 빨리 자랐고(§1), 같은 계측으로 smoke 묶음을 훑으니 한 판의 일이 아니었다(§2).

**사용자 영향**: SKT 와 J2ME 게임을 키를 누르며 할 때 탭의 메모리가 계속 늘던 것이 멈춘다. 훑은 64판 가운데 32판이 해당한다. 브라우저에서 심한 두 판은 60초 만에 wasm 메모리가 1.3 · 2.5 GiB 까지 갔고(후 15 · 11 MiB), 그중 한 판은 틱 하나가 0.5 ~ 1.4초씩 걸려(p99 483 ms · 최장 1,420 ms) 같은 60초에 18% 덜 그렸다(§5). E5 가 본 `976141a9525b` 는 180초에 170.3 → 10.4 MiB 다. 화면에 나오는 내용 · 진행 · 저장은 그대로다. KTF · LGT 는 Java 가 ARM 코드로 돌아 이 목록이 자라지 않으므로 달라지는 것이 없다. `docs/player-updates/2026-12-03-skt-j2me-long-play-memory-no-longer-grows.json`.

### 0. 재는 법

- **계측 빌드** — `jvm` 0.7.1 사본에 «살아 있는 객체 수 · 스레드 프레임마다의 뿌리 목록 길이 · 가장 긴 프레임의 서로 다른 객체 수» 를 내는 함수를 더하고(E5 의 `game_lab/fpperf-e5/instr-jvm.patch` 를 0.7.1 에 맞춘 것), `Display` 의 GC 자리에서 GC 앞뒤로 한 줄씩 찍는다. 패치와 원시 행은 `game_lab/fpperf-e5b/` 에 있고 repo 에는 넣지 않았다.
- **세 갈래를 한 바이너리로** — 계측 빌드에 스위치 하나(환경 변수)를 두어 ⓪ tarball 그대로 ① `collect_garbage` 에서 압축 ② 덧붙는 자리에서 압축을 같은 바이너리로 돌렸다. 갈래 사이의 차이는 그 스위치뿐이다.
- **GC 1회 값** — `collect_garbage()` 호출 하나를 감싼 벽시계 µs(`std::time::Instant` · 계측 빌드 한정). ★E5 가 적은 «GC 1회 중앙값 3.5 → 83 ms» 는 이 값이 아니었다: 그 계측은 GC 직전에 프레임마다 클래스 이름을 세는 패스를 «잰 구간 안에서» 돌렸고, 그 패스가 뿌리 줄 수에 비례한다. 같은 계측을 0.7.1 에 그대로 옮기면 20초에 0 ~ 1 → 69 ms 가 나오고, 패스를 구간 밖으로 빼면 0.41 → 2.86 ms 다(§1). 목록이 GC 를 늘리는 것은 사실이고 크기가 달랐다 — 목록이 천만 줄을 넘는 판에서는 GC 만으로 60 ~ 93 ms 가 된다(§2).
- **최대 메모리** — `/usr/bin/time -l` 의 `peak memory footprint`(프로세스 전체).
- **실행** — `WIE_AOT=off wie_validate --pacing 0 --max-ticks 10¹¹`(release). 키 순환은 E5 와 같은 것(`audio-probe` 의 기본 27키 · 700 ms 간격)을 `--inject --keys` 로 넣는다. 전부 `build-slot run --long` 한 칸 안에서 에뮬레이터 3개 이하.
- **표본** — sha12 로만 적는다.

### 1. «전» — 새 핀에서 다시 쟀다: 재현되고, 더 빠르다

착수 시점 main `f9f853a9f`(핀 `=0.7.1`). `976141a9525b` 는 키 순환 25번째 키에서 게스트가 스스로 끝난다(19.7 ~ 23.8초 · E5 의 0.5.1 에서는 79번째 · 57초였다 — 엔진이 빨라져 키가 다른 화면에 닿는다).

| 실행(단독 · load1 48 ~ 50) | 길이 | 프레임 뿌리 합(끝) | 가장 긴 프레임 | GC 1회 중앙값 — 앞 8회 → 뒤 8회(최대) | 최대 메모리 |
|---|---|---|---|---|---|
| ⓪ tarball 그대로 · 키 순환 | 19.7초 · GC 16회 | 804,568 | 주 루프 `q.v` 804,421줄 · 서로 다른 객체 57 | 0.41 → 2.86 ms(14.5) | 45.9 MiB |
| ⓪ tarball 그대로 · 키 없음 | 240초 · GC 235회 | 324 에서 평탄 | — | 벽시계 ms 눈금으로 0 ~ 1 | 18.2 MiB |

- 살아 있는 객체는 1,803개에서 평탄하다. 늘어나는 것은 목록뿐이다 — 자라기 시작한 뒤 초당 8만 ~ 11만 줄(E5 의 0.5.1 에서는 초당 1.2만 줄).
- E5 의 계측 그대로(패스가 잰 구간 안)로는 20.8초에 1,018,373줄 · GC 0 ~ 1 → 69 ms · 최대 메모리 52.1 MiB 였다. 위 표는 그 패스를 뺀 값이다.

### 2. 훑기 — SKT 50판 · J2ME 17판: 한 판의 일이 아니다

smoke 묶음의 SKT 50판과 OSS J2ME 17판을 ⓪ 로 40초씩 같은 키 순환으로 돌렸다(3개 동시 · load1 57 ~ 85 · 판별 조정 없음). J2ME 3판은 부팅에서 멎어(없는 API · 이 변경과 무관 · 수정 뒤에도 같다) 64판이 돌았다. «중복으로 자란다» = 끝 시점에 가장 긴 프레임이 100줄 이상이고 그 프레임의 서로 다른 객체 수의 10배 이상.

| | 돈 판 | 중복으로 자라는 판 | 그 가운데 1천 줄 이상 | 10만 줄 이상 | 100만 줄 이상 |
|---|---|---|---|---|---|
| SKT | 50 | **26** | 20 | 7 | 6 |
| J2ME | 14 | **6** | 3 | 0 | 0 |
| 합 | 64 | **32** | 23 | 7 | 6 |

- 가장 긴 프레임은 104 ~ 27,169,742줄이고, 그 프레임이 든 서로 다른 객체는 2 ~ 78개다.
- 심한 다섯 판을 최대 메모리와 함께 다시 쟀다(40초 · 3개 동시 · ⓪ 과 ② 를 같은 임대에서 차례로):

| 표본 | 뿌리 합 ⓪ → ② | GC 1회 중앙값 앞 → 뒤(최대) ⓪ | ② | 최대 메모리 ⓪ → ② |
|---|---|---|---|---|
| `1367261bc3ee` | 10,177,696 → 108 | 26.4 → 78.7 ms(467) | 0.55 → 0.88 ms(35) | 342.0 → 20.7 MiB |
| `7f40060723fc` | 7,675,237 → 144 | 20.4 → 59.7 ms(302) | 0.40 → 0.70 ms(32) | 267.2 → 24.1 MiB |
| `31c90441f639` | 11,416,501 → 106 | 17.6 → 93.0 ms(369) | 1.04 → 0.71 ms(20) | 386.1 → 27.1 MiB |
| `02bc66e85cf4` | 661,383 → 232 | 1.16 → 8.56 ms(159) | 0.41 → 0.45 ms(23) | 39.2 → 18.0 MiB |
| `52edc54e2b23` | 320,549 → 221 | 0.46 → 3.16 ms(30) | 0.42 → 0.45 ms(38) | 31.3 → 17.8 MiB |

  (같은 판의 첫 훑기에서는 뿌리 합이 27,169,775 · 15,447,102 · 16,512,848 이었다 — 그때그때의 호스트 부하만큼 게임이 덜 돌거나 더 돈다. ② 의 «최대» 칸 20 ~ 38 ms 는 한두 번의 튐이고 load1 70 ~ 90 의 호스트에서 잰 벽시계다.)

- 중복이 아닌 꼴 — 끝나지 않는 프레임이 «매번 다른 객체» 를 붙잡는 판 — 은 64판 가운데 뚜렷한 것이 J2ME 한 판(`6aefa71fd645`)이다: 40초에 뿌리 합 551 → 2,155줄, 그 프레임의 서로 다른 객체 746개. E5 가 든 소리 스레드 꼴의 J2ME `835acd535a5f` 는 40초에 22 → 108줄이다. 이 꼴은 이 패치가 없애지 못한다(§6).

### 3. 수리의 자리 — 한 곳 대 일곱 곳: 측정이 일곱 곳을 골랐다

권고 계약은 `collect_garbage` 한 곳에서 프레임별로 압축하는 쪽이 diff 가 작으니 먼저 재라고 했다. 둘 다 지어 §1 의 실행으로 쟀다.

| 갈래(단독 · 같은 바이너리) | 프레임 뿌리 합(최대) | GC 1회 중앙값 앞 → 뒤(최대) | 최대 메모리 | tarball 대비 바뀐 줄 |
|---|---|---|---|---|
| ⓪ tarball 그대로 | 804,568 | 0.41 → 2.86 ms(14.5) | 45.9 MiB | — |
| ① `collect_garbage` 에서 압축 | GC 사이 106,299 → GC 뒤 183 | 0.46 → 1.68 ms(16.4) | 23.2 MiB | 함수 하나 + 호출 1줄 |
| ② 덧붙는 자리에서 압축 | 268 | 0.41 → 0.45 ms(1.3) | 18.5 MiB | 함수 하나 + 자리 일곱(각 1 ~ 2줄) |
| (키 없음 · ⓪) | 324 | — | 18.2 MiB | |

- 세 갈래를 같은 순간에 3개 동시로 돌린 값도 같은 순서다: 367,142 · 72,817 · 257줄 / 뒤 구간 2.28 · 1.24 · 0.44 ms / 33.9 · 20.7 · 17.9 MiB.
- ① 은 GC 와 GC 사이에 목록이 다시 10만 줄까지 자란다. 그 줄을 GC 가 한 번씩 훑으므로 GC 값이 처음의 3.7배에 머물고, 버퍼가 그 크기로 남아 최대 메모리가 키 없음보다 5 MiB 높다. §2 의 천만 줄 판에서는 초당 수십만 줄이 GC 사이에 쌓인다. 게다가 GC 는 화면을 그릴 때만 돈다 — 그리지 않고 도는 구간에서는 ① 이 아무것도 하지 않는다.
- Acceptance 의 세 값(뿌리 줄 평탄 · GC 중앙값 앞뒤 같은 수준 · 최대 메모리 키 없음 수준)을 채우는 것은 ② 뿐이다. diff 는 자리 일곱만큼 크지만 각 자리는 `…local_variables_mut().push(x)` → `….root(x)` 한 줄이다.

### 4. 수리 — `patches/jvm`

- **들인 것**: crates.io `jvm` 0.7.1 의 tarball(`src/` 그대로) → `patches/jvm` · 루트 `Cargo.toml` 의 `[patch.crates-io]` 한 줄과 `members` 한 줄. `Cargo.lock` 은 `jvm` 항목의 `source` · `checksum` 두 줄만 빠진다(새 패키지 0 — `tokio-macros` 없음).
- **바꾼 것**: `src/thread.rs` 에 `StackFrame::root` 와 상수 `DEDUP_MIN_ROOTS = 64` · `src/jvm.rs` 의 자리 일곱(`instantiate_class` · `instantiate_array` · `get_resolved_static_field` · `get_resolved_field` · `load_array` · `shallow_clone` · `pop_frame_with_result`)이 그것을 부른다. `root` 는 목록이 버퍼를 다 채웠고 64줄 이상일 때 — 곧 버퍼가 두 배로 자라려는 순간 — `retain` 으로 각 객체의 첫 줄만 남기고, 살아남은 만큼의 빈자리를 확보한 뒤 한 줄을 더한다.
  - **첫 뿌리는 그대로다**: `retain` 은 순서를 지킨다. `find_calling_class` 가 수신 객체로 읽는 `local_variables[0]` 이 움직이지 않는다.
  - **값은 객체 수에 비례하지 않는다**: 압축 한 번은 버퍼를 채운 push 들이 값을 치른다 — 뿌리 1건당 `identity()` 호출 2회 이하. 64줄에 못 미치는 목록은 한 번도 들여다보지 않는다(참조 몇 개를 잡고 끝나는 대부분의 프레임).
  - **빈자리 확보가 빠지면**: 서로 다른 객체가 버퍼보다 하나 적게 찬 목록은 push 두 번에 한 번씩 전체를 다시 훑는다 — 시험이 잡는 꼴이다.
- **같이 따라온 것(동작 아님)**: `src/monitor.rs` 의 단위 시험 모듈(4개)과 tarball 의 `tests/` 는 들이지 않았다 — 둘 다 `tokio`(`macros`)가 필요해 member 가 되면 `tokio-macros` 가 lock 에 들고, `tests/` 는 crates.io 에 없는 RustJava 작업공간 크레이트 `test-utils` 도 쓴다. `src/lib.rs` 에 `#![allow(clippy::double_must_use)]` 한 줄(tarball 자체의 clippy 지적 — registry 크레이트는 lint 되지 않고 member 는 `-D warnings` 로 된다)과 표식 `WIE_PATCH`.
- **가드**: `wie-jvm-support/src/lib.rs` 가 `jvm::WIE_PATCH` 를 이름으로 부른다. 핀은 정확 핀(`=0.7.1`)이라 핀이 움직이는 날 패치가 안 쓰이게 되는데, 그때 cargo 는 경고 없이 registry 크레이트로 짓는다 — 실측: 패치 사본의 버전을 0.7.0 으로 바꾸면 `Adding jvm v0.7.1` 한 줄뿐이고 `error[E0425]: cannot find value WIE_PATCH in crate jvm` 로 멎는다.
- **README**(`patches/jvm/README.md`): 바꾼 것 · tarball 대비 diff 명령 · 가드 · 내려놓는 조건. `docs/architecture.md` 의 `patches/` 행에 이름을 더했다.
- 한 판 전용 조정 0 · 게임 파일 수정 0 · `runtime-adjustments.tsv` 무변경.

### 5. «후»

- **`976141a9525b` 키 순환(최종 트리의 release 바이너리 · 계측 없음 · 23.8초 · 3개 동시)**: 최대 메모리 18.1 MiB — 같은 임대의 키 없음 120초가 18.0 MiB 다(전 45.9 MiB). 계측 빌드 ② 의 값은 §3 의 표: 뿌리 합 268 이하 · GC 0.41 → 0.45 ms.
- **64판 다시 훑기(② · 40초 · 3개 동시)**: §2 의 32판 전부, 가장 긴 프레임이 10 ~ 220줄에서 끝났다(전 104 ~ 27,169,742). SKT 50판의 뿌리 합은 12 ~ 278(중앙값 70)이고, J2ME 14판은 21 ~ 131 과 §2 의 `6aefa71fd645`(2,155). 64판 모두 실행이 끝난 꼴(`deadline` · `clean exit`)이 ⓪ 과 같거나, 다른 한 판(`bf54c05e58a9` — ⓪ 이 10번째 키에서 `clean exit`, ② 는 마감까지)은 ⓪ 을 두 번 더 돌리니 한 번은 `clean exit` · 한 번은 마감이었다 — 키가 닿는 순간의 경합이고 갈래와 무관하다.
- **브라우저**(E4 의 `browser-skt-180s` 와 같은 절차 — `node scripts/audio-probe.mjs --json --secs <n> --jobs 2 --wasm <A> --wasm <B> <표본>` · headless Chromium · 기본 키 순환 · A = main `f9f853a9f` · B = 이 브랜치 `43567c2b3` · 한 표본의 A 와 B 가 같은 순간에 각자의 브라우저에서 돈다 · 오류 0 · 원자료 `game_lab/fpperf-e5b/browser-*.jsonl`):

| 표본 · 길이 | wasm 메모리(끝) A → B | 크기 변화 횟수 | 틱 최장 ms | 틱 p99 ms | 50 ms 넘은 틱 | 틱 수 | paints |
|---|---|---|---|---|---|---|---|
| `976141a9525b` · 180초 | 178,520,064 → 10,944,512 B (170.3 → 10.4 MiB) | 513 → 11 | 118 → 114 | 31 → 15 | 4 → 1 | 10,616 → 10,743 | 5,317 → 5,356 |
| `1367261bc3ee` · 60초 | 2,695,561,216 → 11,337,728 B (2,570.7 → 10.8 MiB) | 1,244 → 9 | 1,420 → 104 | 483 → 15 | 56 → 1 | 2,331 → 3,579 | 551 → 671 |
| `31c90441f639` · 60초 | 1,357,316,096 → 15,925,248 B (1,294.4 → 15.2 MiB) | 1,359 → 4 | 406 → 107 | 15 → 15 | 17 → 1 | 3,441 → 3,580 | 942 → 975 |

  첫 화면 시점의 메모리는 A · B 가 같다(8.6 · 10.1 · 15.2 MiB). B 는 180초 뒤에도 첫 화면에서 +1.8 MiB 다 — 평탄하다. E4 가 0.5.1 에서 본 `976141a9525b` 의 57.9 MiB 는 0.7.1 에서 170.3 MiB 였다(엔진이 빨라진 만큼 더 빨리 쌓인다). `1367261bc3ee` 는 A 에서 60초에 2.5 GiB 다 — wasm32 의 상한은 4 GiB 이고 wasm 메모리는 줄지 않는다. 그 판의 A 는 같은 60초에 틱을 35% 덜 돌고 18% 덜 그렸다(틱 p99 483 ms — 브라우저에서는 그 시간이 GC 인지 메모리 확장인지 가르지 않았다).
- **속도**(`bash scripts/perf-watch.sh compare f9f853a9f 43567c2b3` · 3회 × 두 축 · load1 11.6 ~ 116.8): **퇴행 0 · 1차 경보 0 · 미측정 0/15 · 편차에 묻힘 0.** 느려짐 중앙값은 네이티브 일곱 표본 −0.8 ~ +0.8%(Java 로 그리는 두 표본 `835acd535a5f` +0.8 · `d1234e0ddb75` −0.4 — 1000 paints 당 CPU), 브라우저 여덟 표본 −0.4 ~ +0.5%(30초 paints)이고 문턱은 5% 다. 버퍼가 찼는지 보는 비교 하나가 일하는 판을 늦추지 않는다. 이 축의 키 순환은 30초라 `976141a9525b` 의 A 가 아직 느려지기 전이다(540 ↔ 540장) — 메모리 쪽 차이는 위 표가 본다. 원자료 `game_lab/fpperf-e5b/perf-compare/perf.md`.

### 6. 고치지 않은 것

1. **매번 다른 객체를 붙잡는 꼴** — 끝나지 않는 `run()` 이 소리마다 새 플레이어와 바이트 배열을, 또는 계산마다 새 값 객체를 잡는 판. 중복이 아니라서 이 패치가 버릴 것이 없다. 훑은 64판에서 뚜렷한 것은 J2ME 한 판(40초에 서로 다른 객체 746개 · 살아 있는 객체 2,996 → 3,903)이고, 나머지는 40초에 수십 줄이다. 풀려면 해석기가 실제 피연산자 스택과 지역 변수를 뿌리로 내야 한다 — 권고 계약의 «하지 말 것» 이고 `jvm-bytecode` 의 프레임 재설계다. worklog 제안으로 올리지 않았다(§8).
2. **이 estate 의 RustJava 포크**(레인 `rustjava`)의 같은 자리 — wie 는 crates.io 판을 쓰므로 `patches/jvm` 은 그 포크를 고치지 않는다. 범위 밖.
3. **upstream** — PR · 이슈를 내지 않았다(운영자 축). `patches/jvm/README.md` 의 «The change» 문단이 그대로 제안 문안이 된다.

### 7. 검증

- 네 게이트 + beta lint: `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` · 같은 것 `-p wie_featurephone` · `RUST_MIN_STACK=4194304 cargo test --all` · `cargo +beta clippy --all -- -D warnings` 전부 rc=0. 시험 82묶음 · 1,149 통과 · 실패 0(코드 커밋 전 · 문서 커밋 전 — 같은 값). PR #694 의 CI(코드 커밋 `43567c2b3`): `contract` · `build-web` · `rust_ci (ubuntu-latest, stable)` · `pr_audit` pass — 나머지 다섯 `rust_ci` 는 PR 에서 빈 통과다(beta lint 는 위의 로컬 값이 유일한 그물이다).
- 새 시험 둘(`patches/jvm/src/thread.rs`) — `a_frame_s_roots_stop_at_the_objects_it_holds_and_the_receiver_stays_first`(수신 객체 + 객체 다섯을 백만 번: 목록 128줄 이하 · `[0]` 이 수신 객체 · 잃은 객체 0 · 첫 등장 순서 그대로) · `rooting_costs_the_same_however_many_objects_the_frame_holds`(객체 62 ~ 320개 × 읽기 두 꼴 + 전부 다른 10만 개: `identity()` 호출 ≤ 뿌리 수 × 2). 개악 확인: 빈자리 확보를 빼면 `62 objects, stride 0: 127936 identity() calls for 4062 roots` · push 마다 선형 탐색으로 바꾸면 `9953 … for 4062` · 마지막 등장을 남기면 `[0]` 단언 · 압축을 끄면 `1000001 entries for 5 objects` — 넷 다 red.
- 러너 블록(`AGENTS.md` · debug · 최종 트리의 바이너리): `draw_j2me.jar` · `helloworld_ktf.zip` · `helloworld_lgt.zip` PASS rc=0 · `keydraw_ktf.zip` · `keydraw_lgt.zip` `--inject --expect-last-frame` PASS rc=0(27/27 키 · paints 79 · 55 · 마지막 프레임 내용 있음) · `text_j2me.jar --timeout 5` PASS rc=0.
- GC 스트레스(`--gc-stress`): 픽스처 `keydraw_ktf.zip` · `keydraw_lgt.zip`(`--gc-stress 50 --inject --expect-last-frame` · debug) PASS · 강제 수거 104 · 109회 · `dangling 0`. 실표본 `1065985081fc` · `0606d43702e7` · `3cc7a9b4cb15`(`--gc-stress 200 --timeout 30` · `WIE_AOT=off` · release) PASS · 강제 수거 138 · 27 · 149회 · `dangling 0`.
- `scripts/smoke_gate.sh`(`WIE_AOT=off` · debug · long 임대 1건에 3개 동시 — KTF 를 반으로 나눈 둘 + LGT → SKT · 1,593 s): **294판 전부 PASS** — KTF 95/95 · 95/95 · LGT 54/54 · SKT 50/50, 네 묶음 모두 `rc=0` · 퇴행 0.
- `node scripts/check-engine-contract.mjs`: 146 pass · 0 violation(최종 트리로 지은 wasm) · `node scripts/contract-roundtrip.mjs`: 86/86 rc=0(둘째 실행). 첫 실행은 85/86 rc=1 이었다 — 떨어진 것은 S2(사운드폰트가 워클릿보다 먼저 도착하는 시간 시나리오 · «play queued before the node false» · load1 73)이고 JVM 길과 무관한 타이밍이다. 다시 돌려 통과했다(load1 94). JS 표면은 건드리지 않았다 — 글루 41,832 B 는 main 과 같고 wasm 은 12,589,515 → 12,593,735 B(+4,220 B).
- `cargo audit`: rc=0 · 경고 2건(`ttf-parser` unmaintained · `pin-project-lite` yanked)은 main 의 lock 에서도 같다 — 새 항목 0.
- `bash scripts/audit-no-leak.sh`: AUDIT PASSED.

### 8. 알아 둘 것

- §1 ~ §3 과 §5 의 벽시계 값은 load1 16 ~ 90 인 호스트에서 잰 것이다. 판정은 줄 수(부하에 «얼마나 멀리 갔는가» 만 달라진다)와 같은 순간 · 같은 바이너리의 짝에 두었다.
- 계측 빌드의 GC 값은 `collect_garbage()` 만 감싼다. E5 의 3.5 → 83 ms 와 나란히 놓지 말 것(§0).
- 키를 넣은 계측 실행의 판정은 전부 `UNMEASURED` 다(40초 안에 340키가 다 들어가지 않는다) — 입력 생존을 잰 실행이 아니다.
- 후속 제안 0건. §6-1 은 문턱의 «지금 할 수 있는가» 에서 걸린다(해석기 재설계가 계약의 금지 항목이고, 측정된 크기가 한 판 · 40초에 객체 900개다) — 여기 한 줄로 남긴다.
- 연번: 0664 로 쓰다가 #695 가 같은 번호를 먼저 올려 0667 로 옮겼다(코드 커밋 `43567c2b3` 의 `Cargo.toml` 주석과 README 가 0664 를 가리켰고, 문서 커밋에서 0667 로 고쳤다).
- 게임 파일명 유입: 0건(BOUNDED) · 판단 필요 0건(SUFFIX-ATTACHED) — `node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더하거나 고친 34파일.

<!-- corpus-name-inflow v1 subjects=34 tree=f392bf76f61eb96e B=0/0 P=0/0 S=0/0 -->
