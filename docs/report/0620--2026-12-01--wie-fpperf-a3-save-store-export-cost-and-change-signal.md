## [2026-12-01] 세이브 내보내기 — `saves_generation()` 을 더해 변화 없는 폴링을 0 으로 · `export_saves` 는 미리 잰 크기로 한 번에(4 MB 에서 −4 ~ −12%) (wie-fpperf-a3-save-store-export-cost-and-change-signal)

**무엇을**: 브라우저 호스트(`wie_featurephone`)의 두 세이브 저장소(레코드 · 파일)를 «쓰기 횟수를 세는 자물쇠» `Store` 로 감쌌다(`store.rs`). 새 메서드 `saves_generation()` 이 그 수를 돌려준다 — 두 시점의 값이 같으면 그 사이 `export_saves()` 의 바이트와 `has_saves()` 의 답이 같다. `export_saves()` 는 블롭 크기를 먼저 세어 버퍼를 한 번에 잡는다. 기존 표면과 `WIESAV01` 형식은 그대로다(추가 1 · 변경 0).

**왜**: 캠페인 fpperf-2026-12 의 A3. 셸은 플레이 중 2초마다 `has_saves()` + `export_saves()` 를 불러 바이트를 견준다. 엔진은 부를 때마다 저장소 전체를 다시 직렬화했고, «안 바뀌었다» 를 알려 줄 싼 길이 없었다.

**사용자 영향**: 지금은 없다 — 셸이 새 메서드를 부르기 전에는 종전과 같다(`export_saves` 가 조금 빨라질 뿐). 셸이 채택하면 저장이 없는 동안의 2초 폴링이 내보내기도 견주기도 하지 않는다. `docs/player-updates/` 항목은 쓰지 않았다.

### 1. 지표 정의와 재는 법

기준선 시트(`wie-fpperf-00-…`)가 아직 없어 이 회차가 정했다. 전부 `node scripts/save-export-probe.mjs <빌드 디렉터리>…` 한 줄이다.

- 자: 페이지 주 스레드의 **CPU µs**(Chromium CDP `Performance.getMetrics` 의 `TaskDuration` · `timeDomain: threadTicks` — 벽시계가 아니라 그 스레드가 쓴 CPU). 빈 호출 1회의 값을 뺀다.
- 저장소: 게임 파일 없이 만든다 — 커밋된 `test_data/helloworld_ktf.zip` 인스턴스에 합성 블롭을 `import_saves` 한다(데이터베이스 하나 · 4 KB 레코드 × 1 / 100 / 1,000개 = 4 KB · 400 KB · 4 MB).
- `export µs` = `export_saves()` 1회(약 64 MB 어치를 한 루프로 돌려 나눈 값) · `poll30 µs` = `has_saves()` + `export_saves()` 30회(= 2초 주기 1분) · `gen30 µs` = `saves_generation()` 30회.
- A(시작 핀 `ff11f27f0` 의 `--release` 빌드)와 B(이 브랜치)를 한 호출 안에서 번갈아 · 회마다 새 브라우저 · 5회 중앙값 · 행마다 load1.

### 2. «전» 값과 분해

| 저장소 | 내보낸 B | `export_saves` 1회 CPU µs | 폴링 30회 CPU µs |
|---|---|---|---|
| 4 KB | 4,141 | 1.0 | 78 |
| 400 KB | 410,437 | 52.5 | 1,423 |
| 4 MB | 4,202,533 | 607 | 18,183 |

- **후보 「호출마다 전체를 직렬화한다」 = 맞다.** `export_saves` 는 두 저장소를 훑어 `Vec` 에 이어 붙이고(용량을 잡지 않아 두 배씩 키우며 다시 옮긴다), wasm-bindgen 글루가 그 `Vec` 을 JS 의 `Uint8Array` 로 한 번 더 옮긴다(`.slice()`). 바이트는 호출마다 최소 두 번 지나간다 — 4 MB 에서 607 µs 는 그 두 번의 메모리 복사 값이다(약 7 GB/s × 2).
- **후보 「변화 여부를 알려 주는 싼 신호가 없다」 = 맞다.** `has_saves()` 는 «비었는가» 만 답한다.
- **후보 「레코드 쓰기마다 전체를 복사한다」 = 저장소에서는 아니고, WIPI-C 스트림 쓰기에서만 맞다.** 호스트 저장소의 `set` · `add` 는 그 레코드만, 파일 `write` 는 그 구간만 옮긴다. `wie-wipi-c` 의 `stream_write` 는 쓰기마다 그 DB 의 버퍼 전체를 떠서 레코드 1 에 다시 넣는다(닫지 않고 끝나는 판 때문에 일부러 그렇게 한 것 — 그 자리 주석). 값은 §5.
- 절대값은 작다. 4 MB(vault 상한)에서도 1분 폴링이 엔진 CPU 18 ms — 코어의 0.03% 다. 이 세분류에서 줄일 것은 엔진의 µs 보다 «셸이 2초마다 받은 바이트를 견주는 일» 쪽이고, 그것은 신호가 있어야 건너뛸 수 있다.

### 3. 처방과 «후» 값

**⑴ 표면을 더하지 않는 쪽(Contract 6) — 크기를 먼저 세어 한 번에 잡는다.** 직렬화 전에 길이만 더해 `Vec::with_capacity` 로 잡는다. 두 배씩 키우며 다시 옮기던 몫이 없어진다.

**⑵ 변화 표식(Contract 7) — `saves_generation()`.** 두 저장소를 `Store<T>` 로 감쌌다: `read()` 는 읽기 전용 가드를, `write()` 는 수를 하나 올리고 가변 가드를 준다. 저장소를 바꾸는 길이 `write()` 하나뿐이라 «바이트가 바뀌었는데 수가 그대로» 는 타입으로 막힌다. 바꾸지 않는 쓰기(있는 DB 를 다시 여는 것 · 같은 바이트를 다시 쓰는 `set` / `write` · 같은 길이로의 `truncate` · 없는 것을 지우는 것)는 `read()` 로 먼저 보고 `write()` 를 부르지 않는다 — 수가 헛돌지 않는다.

**⑶ 이 코드의 첫 시험 — `wie_featurephone/tests/save_store.rs`.** 이 크레이트는 wasm32 밖에서 비어 있어 `cargo test` 가 닿지 않았고, 세이브를 쓰는 커밋 픽스처도 없어 저장소의 메서드를 CI 가 한 번도 부르지 않았다. 세 파일(`store.rs` · `database.rs` · `filesystem.rs`)에는 브라우저가 없어 시험이 경로로 끌어다 네이티브로 짓는다(`#[path]` — `cfg` 게이트는 건드리지 않았다). 두 저장소의 메서드를 전부 지나며 «수가 올라야 하는 호출에서 오르고 그 밖에서는 그대로» 를 단계마다 본다. 자물쇠는 `try_lock` 이라 가드를 쥔 채 다시 잠그면 걸려 서지 않고 그 자리에서 panic 한다(이 호스트는 스레드가 하나라 잠긴 자물쇠는 언제나 자기 것이다).

| 변조 | 결과 |
|---|---|
| `remove` 에서 `read()` 가드를 `let` 으로 쥔 채 `write()` | FAILED — `a save store was locked while its guard was still held` |
| `set` 의 «같은 바이트» 건너뛰기를 끔 | FAILED — `set the same bytes: the count went 2 -> 3` |
| 무변조 | 2 passed |

회차 도중 `read().contains_key(..) && write().remove(..)` 꼴을 «가드가 살아 있는 채 다시 잠근다» 로 읽고 고쳤는데, 되돌려 돌려 보니 걸리지 않았다(`&&` 의 왼쪽 임시값은 오른쪽을 재기 전에 놓인다). 버그가 아니었다 — 읽기 쉬운 쪽(문장 둘)으로 둔 것뿐이다.

같은 탐침을 세 번 돌렸다(호출마다 A · B 를 번갈아 · 5 · 5 · 7회 중앙값 · load1 52.8 · 82.4 · 61.7). «전» 은 §2 의 표가 첫 호출의 값이다.

| 저장소 | `export_saves` 1회 µs — 전 → 후(호출 1 / 2 / 3) | 세 호출의 변화 | 판정 |
|---|---|---|---|
| 4 KB | 1.0 → 1.0 / 1.3 → 1.2 / 1.2 → 1.1 | 0 · −7.7 · −8.3% | 그대로(0.1 µs 단위) |
| 400 KB | 52.5 → 49.5 / 60.8 → 64.5 / 59.9 → 58.2 | −5.7 · +6.1 · −2.8% | 그대로(부호가 갈린다) |
| 4 MB | 607 → 548 / 715 → 632 / 686 → 661 | −9.7 · −11.6 · −3.6% | 줄었다(세 번 다 같은 쪽 · 중앙값 −9.7%) |

| 저장소 | 폴링 30회 µs — 셸이 그대로일 때(호출 1 / 2 / 3) | 폴링 30회 µs — 셸이 `saves_generation()` 만 읽을 때 | 첫 내보내기의 wasm 메모리 증가 B(전 → 후) |
|---|---|---|---|
| 4 KB | 78 → 73 / 121 → 97 / 115 → 76 | 0.7 · 0.7 · 0.7 | 0 → 0 |
| 400 KB | 1,423 → 1,384 / 1,859 → 1,856 / 1,961 → 1,839 | 0.3 · 0.3 · 0.3 | 589,824 → 0 |
| 4 MB | 18,183 → 16,451 / 21,406 → 18,738 / 20,077 → 18,773 | 0.3 · 0.2 · 0.2 | 0 → 0 |

- **재현 폭**: 같은 빌드의 값이 호출 사이에 ±6% 움직인다(A 의 4 MB: 607 · 715 · 686 — 부하가 높을수록 오른다. 스레드 CPU 시간도 포화된 호스트에서는 캐시 · 코어 다툼만큼 는다). 그래서 400 KB 의 변화는 «그대로» 로 읽는다. 크기를 먼저 세는 쪽의 확실한 값은 4 MB 의 약 −10% 와 아래 메모리 칸이다.
- 왕복 동일: 세 크기 모두 `export → import → export` 바이트가 같다(탐침의 `same` 칸 · 다르면 rc=1). `contract-roundtrip.mjs` 의 새 검사도 같은 것을 본다.
- 4 KB 의 폴링 값은 호출 자체의 값이다(1회 2.5 µs).
- 메모리 칸(세 호출 모두 같은 값): 400 KB 에서 종전에는 첫 내보내기가 wasm 메모리를 9쪽(589,824 B) 늘렸다 — 두 배씩 키운 버퍼의 여분이다. 4 MB 행의 0 은 직전 `import_saves` 가 이미 늘려 둔 자리에 들어가서다(전 · 후 모두).
- 크기: 글루 `wie_web.js` 41,667 → 41,836 B(+169 · 상한 42,000 안 · 여유 164 B) · `wie_web_bg.wasm` 18,397,097 → 18,399,469 B(+2,372). 메서드에 문서 주석(`///`)을 달지 않았다 — 달면 글루에 그대로 실린다. 설명은 계약의 `savesGenerationNote` 에 있다.

### 4. 실제 판에서 — 수가 변화를 놓치지 않는가

`node scripts/save-export-probe.mjs --game <파일>… <빌드>` — 판을 `audio-probe.mjs` 의 키 순서로 돌리며 셸처럼 폴링한다. 폴링마다 `saves_generation()` · `has_saves()` · `export_saves()` 를 읽어 지난 폴링과 견준다. `놓침` = 바이트(또는 `has_saves`)가 바뀌었는데 수가 그대로인 폴링 — 0 이어야 한다(아니면 rc=1).

`perf-watch` 의 browser 표본 8개 · 60초 · 2초 폴링(셸의 주기) · 한 임대 · load1 11.7 ~ 18.1:

| 표본 | 플랫폼 | 폴링 | 바이트가 바뀐 폴링 | 수가 움직인 폴링 | 놓침 | 끝의 세이브 B |
|---|---|---|---|---|---|---|
| `835acd535a5f` | j2me | 29 | 1 | 1 | 0 | 172 |
| `bf5b031018aa` | j2me | 29 | 1 | 1 | 0 | 87 |
| `976141a9525b` | skt | 29 | 1 | 1 | 0 | 102 |
| `d1234e0ddb75` | skt | 29 | 1 | 1 | 0 | 307 |
| `1065985081fc` | ktf | 29 | 1 | 2 | 0 | 421 |
| `155972cac664` | ktf | 29 | 2 | 2 | 0 | 60 |
| `0606d43702e7` | lgt | 29 | 1 | 1 | 0 | 124 |
| `3cc7a9b4cb15` | lgt | 29 | 2 | 3 | 0 | 20,236 |
| 합 | | 232 | 10 | 12 | 0 | |

- **놓침 0 / 232.** 여덟 판 모두 첫 1분 안에 세이브를 썼고(네 플랫폼의 저장 경로 — RMS · WIPI 데이터베이스 — 가 전부 지나갔다), 바이트가 바뀐 폴링 10번 모두 수가 움직였다.
- 수가 움직인 폴링은 12번이다 — 셸이 이 수만 읽으면 232번 가운데 220번(94.8%)은 내보내지도 견주지도 않는다. 12번 가운데 2번은 바이트가 그대로였다(빈 저장소 생성이거나 한 폴링 안에서 썼다가 되돌린 쓰기 — 가르지 않았다).
- 같은 탐침을 `3cc7a9b4cb15` 하나에 0.5초 폴링으로 30초 돌린 단발: 폴링 59 · 바뀜 2 · 움직임 3 · 놓침 0.
- 이 표본들의 세이브는 60 B ~ 20 KB 다(첫 1분 · 키 순서 고정). §3 의 4 MB 는 상한의 값이고, 이 판들에서 폴링 한 번의 엔진 값은 1 ~ 4 µs 다(§3 의 4 KB 행).

### 5. WIPI-C 스트림 쓰기의 통째 저장 — 고치지 않음

`stream_write` 는 호출마다 버퍼 전체(그 DB 의 크기)를 게스트 메모리에서 떠서 레코드 1 에 넣는다 — 호출당 비용이 쓴 바이트가 아니라 DB 크기에 비례한다. 얼마나 불리는지 KTF · LGT 표본 넷에서 셌다(`WIE_AOT=off RUST_LOG=wie_wipi_c::api::fork_database=debug wie_validate --inject` · 시작 핀 빌드 · 호출 줄만 셌다):

| 표본 | DB 호출 줄 | `stream_write` 횟수 | 쓴 바이트 합 | 실행 판정 |
|---|---|---|---|---|
| `1065985081fc` | 0 | 0 | 0 | UNMEASURED(키 0개 전달) |
| `155972cac664` | 24 | 0 | 0 | PASS |
| `0606d43702e7` | 9 | 2 | 144 | UNMEASURED |
| `3cc7a9b4cb15` | 71 | 2 | 158 | UNMEASURED |

두 판이 두 번씩, 합쳐 150 B 남짓이다. 지배항이 아니다 — 고치지 않았다. 세 실행은 키가 하나도 전달되지 않은 실행이라(부하 — `AGENTS.md` 의 UNMEASURED) 부팅 구간의 값이다: «플레이 중 저장이 잦은 판» 의 값은 이 넷으로는 모른다. 이 회차가 `set` 에 넣은 «같은 바이트면 쓰지 않는다» 는 이 경로에도 걸린다(브라우저 호스트에서 · 다시 뜬 버퍼가 같으면 복사 1회와 할당이 빠진다).

### 6. 계약 · 검사

- `docs/contracts/featurephone-engine-contract.json`: `methods` 에 `saves_generation` · 새 `savesGenerationNote`(뜻 · 언제 오르고 언제 안 오르는가 · 값). 추가 2줄이고 기존 줄은 건드리지 않았다. 글루 상한은 그대로다.
- `scripts/check-engine-contract.mjs` 는 `methods` 를 읽어 검사하므로 고칠 것이 없다 — 143 → 144 pass.
- `wie_featurephone/tests/save_store.rs`(새 시험 2개 · `cargo test --all` 이 돈다) + 그 시험이 쓰는 `[dev-dependencies]` 넷(전부 이미 잠금 파일에 있는 크레이트 — `Cargo.lock` 은 이 크레이트의 의존 목록 한 줄만 는다).
- `scripts/contract-roundtrip.mjs`: 검사 5개를 더했다(73 → 78). 읽기(`export_saves` · `has_saves`)는 수를 움직이지 않는다 · `import_saves` 는 움직인다 · 거절된 `import_saves` 는 움직이지 않는다 · `export → import → export` 바이트 동일 · 아무것도 저장하지 않은 실행(LGT 픽스처 · 부팅부터 종료까지) 뒤에도 수가 그대로다.

### 7. 검증

- 네 게이트 + beta(`build-slot` 경유): `cargo fmt --all -- --check` rc=0 · `cargo clippy --all -- -D warnings` rc=0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` rc=0 · `RUST_MIN_STACK=4194304 cargo test --all` rc=0(74 묶음 · 1,077 통과 · 실패 0 — 새 시험 2개 포함) · `cargo +beta clippy --all -- -D warnings` rc=0.
- `bash scripts/build-wasm.sh` → `wie_web.js` 41,836 B · `wie_web_bg.wasm` 18,399,469 B.
- `node scripts/check-engine-contract.mjs` → `144 pass, 0 violation(s)` · `node scripts/contract-roundtrip.mjs` → rc=0 · 검사 78건 통과(새 5건 포함).
- `scripts/smoke_gate.sh` 는 돌리지 않았다 — 네이티브 `wie_validate` 의 스윕이고, 바꾼 Rust 는 전부 `wie_featurephone`(wasm32 밖에서 빈 크레이트)이라 네이티브 바이너리에 닿지 않는다. 브라우저 쪽 실행 경로는 왕복 검사와 §4 가 본다.
- 러너 블록(`wie_validate` 픽스처)도 같은 이유로 돌리지 않았다.

### 8. 한계

- **브라우저 안에서 게스트가 저장하는 실행은 CI 에 없다.** 커밋된 픽스처 가운데 세이브를 쓰는 판이 없다. CI 가 보는 것은 셋이다 — 저장소의 메서드마다 수가 맞게 움직인다(`tests/save_store.rs` · 네이티브), `import_saves` · 읽기 · 저장 없는 실행에서 수가 맞게 움직인다(브라우저 왕복), 표면의 수가 두 저장소의 합이다(브라우저 왕복 — `import_fs` 가 움직이고 `import_saves` 가 그보다 더 움직인다 · §11). 게스트의 저장 호출이 그 메서드에 닿는 실제 실행은 §4 다(로컬 · 게임 파일).
- 수가 달라도 바이트가 같을 수 있다(빈 DB 생성 · 썼다가 되돌린 쓰기 · 한 폴링 사이에 두 번 바뀌어 원래대로). 그 판정은 종전처럼 셸의 몫이다.
- 엔진 쪽 절대값이 작다(§2). 이 회차의 값은 셸이 채택해야 나온다 — 셸의 폴링 루프는 이 repo 밖이다(S4).
- CPU µs 는 이 맥의 Chromium 값이다. WebKit 은 재지 않았다(CDP 의 스레드 시계가 없다).

### 9. 후속

제안 카드 0건. 카드로 올리지 않은 것:

- **셸(S4)의 채택** — 폴링에서 `saves_generation()` 을 먼저 읽고, 지난 값과 같으면 `export_saves()` 도 바이트 견주기도 건너뛴다. 이 PR 의 착지와 엔진 핀을 기다리는 일이라 카드가 아니라 회신의 `surface_added` 줄로 넘긴다. 참고로 읽은 것(읽기만): 셸은 받은 블롭을 먼저 바이트로 견주고(`lib/save-sync.ts` 의 `sameBytes`) 달라졌을 때만 SHA-256 을 돌린다 — 변화 없는 폴링의 셸 몫은 해시가 아니라 «내보내기 + 바이트 견주기» 다. 없는 엔진(지금의 라이브 핀)에서는 `typeof` 로 가려 종전 경로를 타야 하고, 수는 인스턴스마다 0 에서 시작하므로 «다시 실행» 뒤에는 기억한 값을 버려야 한다.
- **WIPI-C `stream_write` 의 통째 저장**(§5) — 표본 넷에서 판당 0 ~ 2회. 저장이 잦은 판이 관측되면 그때 잰다.
- **세이브를 쓰는 커밋 픽스처가 없다**(§8). 게스트의 저장 경로(RMS `addRecord` · WIPI `MC_db*` · 파일)를 CI 가 한 번도 지나지 않는다 — 이 회차의 수뿐 아니라 저장 자체가 그렇다. 픽스처 생성기에 저장 호출 하나를 더하는 일인데, 기존 픽스처의 픽셀 수 · 바이트 고정을 건드리지 않으려면 새 jar 가 필요하다.

### 10. 회차 정리

- 이 회차가 띄운 프로세스 0(`pgrep -f` — 이 워크트리 경로를 argv 에 가진 비-셸 프로세스 0건). 스크래치는 `target/fpperf-a3/`(git-ignore) · DB 호출 줄을 센 로그는 `game_lab/fpperf-a3/`(repo 밖).
- 호스트는 회차 내내 바빴다(load1 12 ~ 86). 빌드 · 시험 · 측정은 전부 `build-slot` 경유이고, 8표본 실행은 긴 임대를 53분 기다려 받았다.
- 게임 파일명 유입(`node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더하거나 고친 12파일): BOUNDED 3건 · 판단 필요 0건(SUFFIX-ATTACHED). 3건은 전부 `wie_featurephone/src/lib.rs` 에 원래 있던 주석이다 — 도구는 고친 파일을 통째로 읽는다. 세 이름 모두 `origin/main` 의 그 파일에 같은 횟수로 있고 이 브랜치가 더한 줄에는 0번이다(`git diff origin/main` 의 `+` 줄로 셌다). 이 회차가 들인 것은 0건이다. 표본은 sha12 로만 적었다.

### 11. 수정 회차 — 게이트② 반려 R1(`wie-fpperf-a3-save-store-export-cost-and-change-signal-fix`)

**R1: `saves_generation()` 의 합산이 CI 에 잠겨 있지 않았다.** 검수가 `fs_store.writes() + db_store.writes()` 에서 레코드 저장소 쪽을 뺀 빌드를 만들었더니 계약 검사 144 pass · 왕복 78건이 그대로 green 이었고, 그 빌드에서 실제 판 둘(j2me `835acd535a5f` · lgt `3cc7a9b4cb15`)은 세이브 변화를 전부 놓쳤다. §8 의 «표면은 브라우저 왕복이 본다» 는 `import_saves` 가 «움직였다» 까지였다 — `import_saves` 는 두 저장소를 한 번씩 쓰므로 어느 한쪽만 세어도 참이다.

- **고친 것**(`scripts/contract-roundtrip.mjs` · 검사 2건 · 78 → 80): ⑴ `import_fs(export_fs())` 가 수를 움직인다 — 파일 저장소 몫 ⑵ `import_saves` 가 `import_fs` 보다 «더» 움직인다 — 레코드 저장소 몫. 제품 Rust 의 합산 줄은 그대로다.
- **개악 대조**(main `d70326805` 을 당긴 이 가지 · 빌드마다 `bash scripts/build-wasm.sh` → 두 검사):

  | 빌드 | `check-engine-contract.mjs` | `contract-roundtrip.mjs` | 걸린 줄 |
  |---|---|---|---|
  | 합산에서 `db_store` 절반 제거 | 144 pass · rc=0 | **rc=1** · 79 ✓ · 1 ✗ | `import_saves moves saves_generation() further than import_fs` — `+1 against +1` |
  | 합산에서 `fs_store` 절반 제거 | 144 pass · rc=0 | **rc=1** · 79 ✓ · 1 ✗ | `saves_generation() moves on import_fs` — `+0` |
  | 되돌림(이 커밋) | 144 pass · rc=0 | rc=0 · 80 ✓ · 0 ✗ | `+1` · `+2 against +1` |

  정적 계약 검사는 두 개악을 못 본다(메서드가 있는지만 본다) — 잡는 것은 왕복이고, 왕복은 `contract` 잡(PR)과 `publish-artifact`(릴리스)가 돈다.
- **main 을 당겼다**(merge · `d70326805` = B3 #649 착지분). 착지 형상: 글루 `wie_web.js` **41,832 B**(상한 42,000 · 여유 168 B) · `wie_web_bg.wasm` 12,541,145 B(상한 16,000,000). 이 회차의 Rust 변경은 panic 문구 한 줄이라 글루는 당기기 전 계산값(41,663 + 169)과 같다.
- **개선 수치는 그대로다**(Contract 2 — 착지 형상에서 다시 쟀다 · main 빌드 ↔ 이 가지 · 5회 · load1 61):

  | 저장소 | `export_saves` 1회 µs | 폴링 30회 µs(셸 그대로) | `saves_generation()` 30회 µs | 첫 내보내기 메모리 증가 B |
  |---|---|---|---|---|
  | 4 KB | 1.1 → 1.1 | 86 → 94 | 0.8 | 0 → 0 |
  | 400 KB | 61.2 → 60.7 | 1,709 → 1,745 | 0.3 | 589,824 → 0 |
  | 4 MB | 696 → 662(−4.9%) | 20,097 → 18,421(−8.3%) | 0.2 | 0 → 0 |

  §3 의 세 호출(−9.7 · −11.6 · −3.6%)과 검수의 값(−8.4%)이 놓인 폭 안이다.
- **검수의 그 밖 여섯**: ① 계약 `savesGenerationNote` 에 «이 메서드가 없는 엔진 핀이 있다 — `typeof` 로 가른다» 를 넣었다. ② `poll30_cpu_*` 세 줄은 셸이 채택했을 때의 값이다 — 이 PR 만 착지한 값은 `poll30_export_cpu_4m` 한 줄이다. 줄은 앞 회차 회신의 것이라 이 회차 회신에서 그 셋을 `verdict=blocked`(셸 채택 대기)로 다시 낸다. ③ 위 «main 을 당겼다». ④ `Store::lock` 의 `expect` 문구에 «or a holder panicked» 를 더했다(poison 도 그 문구로 나온다). ⑤ `debug_assert_eq!(out.len(), size)` 는 그대로 둔다 — 크기 식이 어긋나도 결과는 재할당 1회이고 바이트는 같다(왕복 동일 검사가 바이트를 본다). 배포 빌드에서 세게 만들면 그 어긋남이 이용자의 저장을 panic 으로 바꾼다. ⑥ `AGENTS.md` 의 로컬 전용 안내에 `save-export-probe.mjs` 한 항을 더했다(845 → 849줄 · 상한 850).
- 게임 파일명 유입(수정 회차 뒤 다시 · `node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더하거나 고친 13파일): BOUNDED 3건 · 판단 필요 0건(SUFFIX-ATTACHED). 3건은 §10 과 같은 것이다 — 전부 `wie_featurephone/src/lib.rs` 에 원래 있던 주석이고 이 브랜치가 더한 줄에는 0번이다.

<!-- corpus-name-inflow v1 subjects=13 tree=f13ef1d99f73290a B=3/3 P=7/2 S=0/0 -->
