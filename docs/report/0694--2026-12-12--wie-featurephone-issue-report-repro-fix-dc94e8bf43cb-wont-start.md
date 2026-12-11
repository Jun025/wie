## [2026-12-12] 이용자 신고 한 건(`dc94e8bf43cb` · 시작이 안 돼요)을 다시 만들고 고쳤다 — 설명 파일 없이 올린 SKT jar 를 그 안의 MIDlet 한 개에서 시작한다 (wie-featurephone-issue-report-repro-fix-dc94e8bf43cb-wont-start)

**무엇을**: `SktEmulator::from_jar`(`wie-skt/src/emulator.rs`)가 manifest 가 없거나 manifest 에 시작 클래스가 없는 jar 를, jar 안의 클래스에서 찾은 시작 클래스로 띄운다. 찾는 규칙은 하나다 — 인스턴스를 만들 수 있고(abstract · interface 아님) `javax/microedition/midlet/MIDlet` 또는 `org/kwis/msp/lcdui/Jlet` 을 jar 안의 클래스를 거쳐서라도 잇는 클래스가 **하나**일 때 그것. 없거나 둘 이상이면 로드에서 `JAR entry class not found` 로 끝낸다.

**왜**: 발권 `wie-featurephone-issue-report-repro-fix-dc94e8bf43cb-wont-start`(`bin/fp-report-autopilot --issue` · 묶음 1개 · 신고 1건). 계약 = `~/orchestrator/planning/featurephone-issue-report-autopilot-v1.md` §4.4 ~ §4.6.

**사용자 영향**: SKT 게임을 설명 파일(`.msd`) 없이 jar 하나만 올려도 시작된다. 종전에는 «시작할 수 없음»(`JAR manifest not found`)으로 끝났다. zip 꾸러미로 올린 판과 manifest 가 시작 클래스를 적은 jar 는 그대로다.

### 1. 묶음 판정

| 묶음(게임 sha12 · 유형) | 신고 | 다시 만듦 | 쪽 | 처분 |
|---|---|---|---|---|
| `dc94e8bf43cb` · wont-start | 1 | yes | engine | 고침(§2) |

신고가 싣고 온 파일은 묶음의 `game/` 에서 읽기만 했다(복사 · 코퍼스 편입 0). 실행은 전부 release `wie_validate` · `WIE_AOT=off` · 실행마다 `build-slot` 임대 하나다.

### 2. 원인과 전후

파일은 클래스 다섯(캔버스 하나 · 스레드 둘 · Runnable 하나 · MIDlet 하나)과 자원 133개가 든 맨 jar 다. `META-INF/MANIFEST.MF` 가 없고 `.msd` 도 같이 오지 않았다. `from_jar` 는 manifest 가 없으면 바로 `JAR manifest not found` 를 돌려줬다 — 신고가 싣고 온 오류 문구와 같다.

단말에서는 이것이 문제가 아니었다. 시작 클래스는 jar 옆의 `.msd`(`MIDlet-1:`)가 적었고, jar 는 그것을 거의 되풀이하지 않는다. 코퍼스의 SKT 꾸러미 84개의 안쪽 jar 를 셌다:

| 안쪽 jar | 수 |
|---|---|
| manifest 가 시작 클래스를 적음 | 8 |
| manifest 는 있으나 시작 클래스를 적지 않음 | 32 |
| manifest 없음 | 44 |

그러니 «jar 만 올린 SKT 판»은 84개 가운데 76개 꼴로 뜰 수 없는 구조였다(코퍼스에 맨 SKT jar 는 0개라 census 가 이 길을 탄 적이 없다).

**규칙이 맞는지** 같은 84개에 댔다(클래스 머리만 읽음 · 실행 0): `.msd` 가 적은 클래스와 같음 82(MIDlet 79 · Jlet 3) · 답 없음 2(`e9ea67541b01` · `f483ba078c14` — 후보가 둘) · **다른 클래스를 고름 0**. 후보가 둘인 jar 는 종전대로 뜨지 않는다 — jar 안에 어느 쪽인지 말하는 것이 없다.

같은 키 절차(`node scripts/report-repro.mjs run <묶음> --keys "WAIT:5 WAIT:5 OK:1 NUM5:1 OK:1 NUM1:1 OK:1 LSOFT:1.5 OK:1 NUM5:1 UP:0.5 DOWN:0.5 DOWN:0.5 OK:1"`)의 전후:

| | 전 `origin/main` `1987e2d86` | 후(이 브랜치) |
|---|---|---|
| 결과 | `FAIL (error)` · `load error: Fatal error: JAR manifest not found` | `PASS (deadline)` |
| `paints` | 0 | 327 |
| 키 | 0/0 | 12/12 |
| `measured.first_frame` · `content` | false · false | true(5초 안) · true |

눈으로 봤다: 제목 화면 → 메뉴 → 배를 고르는 화면까지 키에 따라 바뀐다. 기본 키 순환 60초로도 돌렸다(857 paints · 64/64).

`recipe.expect`(묶음의 `repro.json`): `measured.first_frame == true` · `measured.content == true` · `run.stop != "error"` · `run.input_steps == 12`. 전 실행에서는 넷 다 거짓이고 후 실행에서는 넷 다 참이다. 로드에서 끝나는 문제라 호스트가 바빠도 전 실행이 참이 될 길이 없다.

### 3. 시험

`wie-skt/src/emulator.rs` 에 셋:

- `a_class_header_is_read_past_its_constant_pool` — 상수 풀(long 이 두 칸) 뒤의 플래그 · 이름 · 부모 이름을 읽고, 어디서 잘려도 `None`.
- `a_jar_that_names_no_entry_class_starts_from_its_one_midlet` — 신고 판의 모양(캔버스 · 스레드 · Runnable · MIDlet 하나)에서 그 MIDlet · jar 안의 abstract 부모를 거친 것 · Jlet · 후보 둘이면 `None` · 인스턴스를 만들 수 있는 것이 없으면 `None` · 서로를 부모로 적은 클래스가 있어도 끝난다.
- `from_jar_takes_a_jar_without_a_manifest` — manifest 없는 jar 가 `Ok`, 시작할 곳이 없거나 둘이면 로드에서 `JAR entry class not found`.

상수 풀 읽기는 `constant_pool` 하나로 모았고 화면 크기 판정이 쓰던 `class_utf8_constants` 가 그 위에 선다. 그 길의 기존 시험 셋은 그대로 green 이다.

게이트: `cargo fmt --all -- --check` 0 · `cargo clippy --all -- -D warnings` 0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` 0 · 같은 것 `-p wie_featurephone` 0 · `cargo +beta clippy --all -- -D warnings` 0 · `RUST_MIN_STACK=4194304 cargo test --all` 1183 passed · 0 failed · 1 ignored(85 묶음) · 엔진 러너 픽스처 여섯 `PASS` rc 0(키로 그리는 둘은 79 · 55 paints).

### 4. 다른 판에 닿는 넓이

- **맨 jar 로 올린 다른 SKT 판**: 코퍼스 꾸러미 넷의 안쪽 jar 를 스크래치(`mktemp -d` · 돌린 뒤 지움)에 꺼내 jar 만으로 돌렸다. 넷 다 manifest 가 시작 클래스를 적지 않는 것이다(둘은 manifest 없음 · 하나는 Jlet).

  | 꾸러미 sha12 | 시작 클래스 | 결과 |
  |---|---|---|
  | `0ed66634d3dc` | MIDlet · manifest 없음 | `PASS` · 1 paint |
  | `d1b55085bddc` | MIDlet · manifest 없음 | `PASS` · 47 paints |
  | `c107462e5f8a` | MIDlet · manifest 가 적지 않음 | `PASS` · 125 paints |
  | `f80713702111` | Jlet · manifest 가 적지 않음 | `PASS` · 250 paints |

  이 넷의 «전» 은 돌리지 않았다 — 코드로 읽으면 앞의 둘은 `JAR manifest not found`, 뒤의 둘은 첫 틱의 `Main class not found` 다.
- **zip 꾸러미**: `from_archive` 는 손대지 않았다. 상수 풀 읽기를 옮긴 것이 닿는 화면 크기 판정은, 그 판정에 걸리는 두 판을 돌려 종전 줄을 확인했다 — `78bd51675574` `display 120x160` · `bf54c05e58a9` `display 176x220`.
- **오류 문구**: 시작 클래스 후보가 없거나 둘 이상인 맨 SKT jar 의 문구가 `JAR manifest not found` / `Main class not found` 에서 `JAR entry class not found` 로 바뀐다. 이 문구를 읽는 코드는 이 repo 와 셸 repo 에 없다(`git grep`).

### 5. 남는 것

- 이 판은 뜬 뒤 240 × 320 화면 가운데 120 폭으로 그리고, 제목 그림에 세로 검은 띠가 보인다. 신고 유형(시작이 안 돼요)과 다른 것이고 이 회차에 손대지 않았다 — 작은 단말용으로 그려진 SKT 판 묶음(`docs/report/0644`)과 같은 모양이며, 그 회차의 결론(로드 때 읽을 단서 없음)은 설명 파일이 없는 jar 에서도 같다. 로그에 구현 안 된 그리기 호출은 없다(stub 경고는 `Font` · `Runtime.freeMemory` 뿐).
- `wie-j2me` 의 `from_jar` 도 manifest 가 없으면 같은 문구로 끝난다. 그런 파일을 이 회차에 본 것은 아니다 — 고치지 않았다.
- 후속 제안 0.

### 6. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`: 유입 1건(BOUNDED · 8회 / 1쌍) · 판단 필요 0건(SUFFIX-ATTACHED). 그 1쌍은 이 회차가 손댄 `wie-skt/src/emulator.rs` 에 **이미 있던 줄**의 지역 변수 이름 하나다(아이콘 읽기와 그 시험 · 흔한 영어 낱말이 코퍼스의 한 파일 이름과 겹친다) — 이 회차가 더한 줄(`git diff origin/main...HEAD` 의 `+` 줄)에는 0건이다.

<!-- corpus-name-inflow v1 subjects=3 tree=2768aed78a96f905 B=8/1 P=2/1 S=0/0 -->
