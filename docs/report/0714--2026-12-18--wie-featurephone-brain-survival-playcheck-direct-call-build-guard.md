## [2026-12-18] 두뇌 서바이벌: 시험의 게임 직접 호출을 빌드가 막는다 · 그림 짝 달리기(G35) 띠 줄에 비김 상한 · MIDlet-Version 1.22.0 (wie-featurephone-brain-survival-playcheck-direct-call-build-guard)

**무엇을**: 두 가지다. ⑴ `demo/dunoe-survival/check-direct-calls.sh` — 시험(`test/*.java`)이 게임을 `PlayCheck` 를 거치지 않고 직접 돌리는 줄(`.turn()` · `.tick()` · `.think()` · `.key(`)을 찾아, `PlayCheck.java` 와 허용 목록 `test/direct-calls.allow`(11줄) 밖이면 `FAIL 게임 직접 호출: test/<파일>:<줄>` 을 찍고 rc 1 로 끝난다. `build.sh` 가 맨 먼저 돌리고, CI 는 `engine-contract.yml` 의 always-run 스텝이 돌린다. ⑵ `PairRaceCheck` 의 「먼저 고른 쪽이 불리하지 않다」 줄에 비긴 판의 상한(쉬움 26 · 보통 16 · 어려움 6)을 묶었다. 게임 규칙 · 봇 · 엔진(`wie_*`)은 건드리지 않았다.

**왜**: #739 가 시험의 판 돌리기를 `PlayCheck`(한 판 300만 걸음 상한)로 옮겼지만 옛 꼴(`g.turn()`)을 막는 것은 README 의 문장뿐이었다. 옛 꼴로 쓴 새 시험은 컴파일도 빌드도 초록이고, 그 게임의 규칙을 잘못 고치면 빨강이 아니라 «안 끝남»이 된다. 띠 줄은 승패가 난 판 가운데 먼저 고른 쪽의 몫만 봐서, 대부분의 판을 비기게 하는 규칙도 몫이 35 ~ 65% 안이면 초록이었다(#739 검수 지적 1 · 2).

**사용자 영향**: 없다 — 체험 쪽 jar 의 클래스는 한 바이트도 달라지지 않았다(§3). 다음 차수가 옛 꼴 시험을 들고 `main` 을 받으면 빌드와 PR 의 `contract` 가 파일과 줄을 적어 빨강이 된다.

### 1. 직접 호출 검사

- 찾는 것: `PlayCheck.key(` 를 지운 줄에 `\.(turn|tick|think)\(\)` 나 `\.key\(` 가 남는 줄. `PlayCheck.turn(g)` 꼴은 괄호 안이 비지 않아 걸리지 않는다. 줄 단위이고 주석도 센다(awk 한 벌 · JDK 없이 돈다 · 약 10ms).
- 허용 목록은 `test/direct-calls.allow` 하나다. «`파일:줄 내용(앞 공백 뺌)`» 한 줄이 그 파일의 그런 줄 **하나**를 허용한다 — 줄 번호가 아니라 내용이라 위에 줄을 더해도 그대로이고, 같은 내용의 줄을 하나 더 쓰면 빨강이다. 목록의 줄이 시험에서 없어져도 빨강이다(목록이 낡지 않게).
- 지금의 11줄은 #739 회신이 밝힌 그 11곳이다: `HubCheck` 2 · `LookCheck` 2 · `SeasonCheck` 1 · `PactCheck` 4 · `TableCheck` 2. 게임이 아니라 허브의 `turn()` · `PactCheck` 안 어댑터가 약속 틀에 넘기는 호출 · `Table.key()` 다.
- `build.sh`: 공용 `../arcade-common/build-game.sh` 를 부르기 전에 이 검사를 돌린다(빨강이면 컴파일하지 않고 rc 1). 초록이면 빌드 로그의 첫 줄이 `ok   시험이 게임을 직접 돌리는 줄(…)은 PlayCheck 와 허용 목록 test/direct-calls.allow 의 11줄뿐이다` 다.
- CI: 이 repo 의 워크플로 가운데 `demo/` 를 빌드하는 것은 없다(`.github/workflows` 에서 `dunoe` · `arcade-common` · `build-game` 0건). 그래서 `engine-contract.yml` 의 `contract` 잡에 always-run 스텝 하나(`bash demo/dunoe-survival/check-direct-calls.sh`)를 더했다 — paths 필터 밖이다(새 시험을 더하는 PR 은 엔진 경로를 건드리지 않는다). 잡 이름과 트리거는 그대로다.

스크래치 사본에서 한 줄씩 바꿔 본 것(검사만 · ⑴⑵는 `build.sh` 전체도):

| 바꾼 것 | 결과 |
|---|---|
| ⑴ `BidOmokCheck.java` 19줄에 `g.turn();` 한 줄 추가 | `build.sh` rc 1 · 출력 1줄 `FAIL 게임 직접 호출: test/BidOmokCheck.java:19 — …` (컴파일 전에 선다) |
| ⑵ 허용 목록에서 `SeasonCheck` 줄 삭제 | `build.sh` rc 1 · `FAIL 게임 직접 호출: test/SeasonCheck.java:60 — …` |
| 허용된 줄과 같은 내용의 줄을 하나 더(`TableCheck` 의 `t.key('#');`) | rc 1 · `FAIL … test/TableCheck.java:150` (허용은 한 번이다) |
| 목록에 시험에 없는 줄 추가 | rc 1 · `FAIL 허용 목록 test/direct-calls.allow 의 줄이 시험에 없다: …` |
| 한 줄에 `PlayCheck.key(g, 1, 2); g.key(1, 2);` | rc 1 (같은 줄의 `PlayCheck.key(` 가 직접 호출을 가리지 않는다) |
| 되돌린 사본 | rc 0 · 트리와 `diff -r` 0 |

- 열린 형제(아직 PR 없는 GW9 작업 트리 · 읽기만 했다): 그 트리가 더한 새 시험 6파일을 `main` 의 시험 옆에 놓고 검사를 돌리면 rc 1 · FAIL **103줄**이다 — `ColdSpread` 19 · `DudCardPass` 15 · `HiddenSideTrial` 19 · `NumberTower` 25 · `VillageThief` 12(#739 검수가 센 5파일 90곳과 같다) + `HungryForest` 13(그 뒤에 더해졌다). 그 브랜치는 고치지 않았다.

### 2. 그림 짝 달리기 띠 줄 — 비김 상한

- `PairRaceCheck.DRAWS = {26, 16, 6}`: 같은 수준 봇끼리 100판(시드 1 ~ 100)에서 비긴 판이 이 수를 넘으면 띠 줄이 빨강이다. 실측은 쉬움 18 · 보통 10 · 어려움 1 이다.
- 여유의 근거: 100판에서 비김이 그만큼 나올 때의 표준편차 `√(100·p·(1−p))` 의 두 배를 올림한 값(쉬움 3.84 → 8 · 보통 3.00 → 6 · 어려움 0.99 → 2)이고, 5 보다 작으면 5 로 했다(어려움). 봇이나 섞기를 정당하게 고쳐 시리즈가 달라질 때의 흔들림은 지나가고, 규칙이 판을 비기게 만드는 변화는 걸린다.
- 줄의 문장: `… 세 수준 모두 35 ~ 65% 이고, 비긴 판은 쉬움 26 · 보통 16 · 어려움 6판을 넘지 않는다 (먼저 고른 쪽의 쉬움 32승 50패 18무 39%, 보통 34승 56패 10무 37%, 어려움 48승 51패 1무 48%)`. 승패가 난 판이 0 일 때 `%` 계산이 예외로 끝나던 것은 `FAIL` 줄을 찍도록 분모를 1 이상으로 했다.

`PairRace.pick` 의 비김 조건 한 줄을 바꾼 사본에서 `PairRaceCheck` 를 이 브랜치의 것과 `main` 의 것으로 각각 돌렸다(띠 줄만):

| 바꾼 줄(`steps[0] == steps[1] ? DRAW` 의 조건) | 먼저 고른 쪽 | `main` 의 띠 줄 | 이 브랜치의 띠 줄 |
|---|---|---|---|
| `Math.abs(steps[0] - steps[1]) <= 2` | 쉬움 14승 23패 63무 37% · 보통 27승 45패 28무 37% · 어려움 48승 50패 2무 48% | ok | **FAIL** |
| `Math.abs(steps[0] - steps[1]) <= 3` | 쉬움 11승 15패 74무 42% · 보통 25승 42패 33무 37% · 어려움 48승 50패 2무 48% | ok | **FAIL** |
| `steps[0] == steps[1] \|\| (steps[0] + steps[1]) % 4 != 0` | 쉬움 9승 13패 78무 40% · 보통 25승 34패 41무 42% · 어려움 47승 49패 4무 48% | ok | **FAIL** |
| `steps[0] == steps[1] \|\| (steps[0] + steps[1]) % 8 != 0` | 쉬움 4승 8패 88무 33% · 보통 23승 31패 46무 42% · 어려움 47승 48패 5무 49% | FAIL(몫 33%) | **FAIL** |

- 네 사본 모두 다른 줄(`(3)` 과 보통 대 보통 고정 줄)도 빨강이다 — 규칙을 바꿨으니 당연하다. 이 표가 보이는 것은 띠 줄 **자신**이다: 쉬움 78판이 비겨도 `main` 의 띠 줄은 ok 였다.
- 어려움의 비김은 네 사본에서 2 ~ 5 라 상한 6 에 닿지 않는다(어려움끼리는 판이 «둘 다 0»으로 끝나는 일이 드물다). 걸리는 것은 쉬움과 보통의 상한이다.

### 3. 빌드와 «바뀌지 않은 것»

- `build.sh` rc 0 — 시험 **1412줄 ok · FAIL 0**(`main` 0af251a04 는 1411줄 · 같은 자리에서 다시 빌드해 sha `ef6a24521a23ea2e…` 로 #739 검수의 값과 같음). jar 733,236바이트 · sha256 `d4222aee305da16f708648d496768877ceed7d48a1e787164dbf0c3ba0d8f9db`.
- jar 항목 대조(`main` 대 이 브랜치 · CRC): 달라진 것은 `META-INF/MANIFEST.MF` 하나다(버전 줄). 클래스와 자료는 전부 같다.
- 빌드 로그 대조: 달라진 줄은 둘이다 — 맨 앞의 검사 줄(새로 생김)과 G35 띠 줄(문장에 상한이 붙음 · 수는 같음).
- `MIDlet-Version` 1.20.0 → **1.22.0**: `main` 1.20.0 · 열린 PR 0건 · 아직 PR 없는 GW9 작업 트리가 1.21.0 을 쓰고 있어 그 최댓값 + 1 이다.
- `README.md` 「새 게임 붙이기」 3: «직접 호출은 빌드가 막는다»와 허용 목록의 꼴을 적었다.
- 에뮬(debug `wie_validate --timeout 1` · 이 jar): PASS · `booted + rendered`.
- 게이트: `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · wasm 두 줄 · `cargo +beta clippy --all -- -D warnings` rc 0 · `RUST_MIN_STACK=4194304 cargo test --all` 86묶음 1193 passed 0 failed 1 ignored. `contract` 의 always-run 스텝 가운데 워크플로 글을 읽는 것(`check-doc-liveness-parity` · `check-parity-lock-wired` · `check-upstream-guard-wired` · `check-parked-workflows`)과 `audit-no-leak.sh` 를 손으로 돌려 rc 0.

### 4. 남은 것

- 검사는 줄의 글자를 본다. `Game` 을 다른 이름의 메서드로 감싸 돌리거나(`void run(Game g) { g.turn(); }` 는 그 한 줄이 걸린다) 리플렉션으로 부르는 것까지는 보지 않는다. 허브를 거쳐 도는 판과 `PlayCheck.end` 의 사용처는 이 회차의 범위 밖이다(#739 검수 지적 3 · 4).
- CI 러너의 awk(mawk)는 이 Mac 의 것(BSD awk)과 다르다 — PR 의 `contract` 가 그 스텝을 돌린 결과를 회신에 적는다.
- 후속 제안 0(proposals 0) — worklog 없음. 이용자 소식 0(게임이 달라지지 않았다).

### 5. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 더하거나 고친 파일 8개): 유입 0건(BOUNDED 0회 / 0쌍) · 판단 필요 0건(SUFFIX-ATTACHED 0회 / 0쌍). 게임 파일 · 코퍼스는 읽지도 고치지도 않았다(이 회차의 jar 는 우리 소스에서 빌드한 것뿐이다).

<!-- corpus-name-inflow v1 subjects=8 tree=26124ca679d5c765 B=0/0 P=0/0 S=0/0 -->
