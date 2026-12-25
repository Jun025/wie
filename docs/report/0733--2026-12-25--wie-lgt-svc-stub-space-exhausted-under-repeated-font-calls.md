## [2026-12-25] LGT 가져오기 조회가 같은 물음에 같은 스텁을 돌려준다 — 화면을 오래 다시 그려도 스텁 칸이 차지 않는다 (wie-lgt-svc-stub-space-exhausted-under-repeated-font-calls)

**무엇을**: LGT 실행기의 가져오기 조회(`wie-lgt/src/runtime/init.rs` `get_import_function` · `wie-lgt/src/runtime/java/interface.rs` `get_java_interface_method`)가 스텁을 물음마다 새로 만들지 않고, 같은 가져오기에는 처음 만든 스텁을 다시 돌려준다(`ArmCore::make_shared_svc_stub`). 스텁 칸 수(4,096)는 그대로다.

**왜**: 커밋된 픽스처 `test_data/keydraw_lgt.zip` 에 0.1초마다 확인 키를 넣으면 20초쯤에 `SVC stub space exhausted` 로 엔진이 끝났다(PR #756 회차 기록 `0730` §8 ①). 픽스처를 만든 공개 SDK 는 WIPI C 함수를 부를 때마다 가져오기 조회를 다시 하고, 엔진은 답할 때마다 스텁 한 칸을 썼다.

**사용자 영향**: 지원 목록의 게임에서 달라지는 것은 없다 — 재 본 목록 LGT 5판은 고치기 전후에 같은 화면을 그리고(§4), 그중 같은 길을 간 3판은 쓰는 칸 수도 같다(이 판들은 가져오기를 한 번만 묻는다). 달라지는 것은 «부를 때마다 다시 묻는» 프로그램이다: 화면을 800번쯤 다시 그리면 끝나던 것이 끝나지 않는다. 지금 그렇게 도는 것으로 확인된 것은 픽스처 하나다. 배포와 셸의 핀 올리기는 이 회차의 일이 아니다.

- 시작점 `origin/main` `82d5ec54b`. 고친 엔진 파일은 위 둘이고, 둘 다 `wie-lgt` 안이다(KTF · SKT · J2ME 경로는 건드리지 않았다).
- 게임 파일은 읽기만 했다(§4 · 코퍼스 무수정 · 스크래치에는 심링크만 두고 지웠다). 이 기록에 게임 이름은 없다.
- 한 번 끊긴 회차다: 원인 찾기와 고침 · 시험 초안까지 하고 계획 재부팅으로 멈췄고(체크포인트 커밋 `6a86da3c9`), 이 회차가 컴파일 · red/green · 측정 · 게이트를 했다.

### 1. 원인 — 스텁이 왜 부를 때마다 생겼는가

티켓 제목은 `Font` 를 가리키지만 `Font::<init>` · `Font::getDefaultFont` 의 횟수는 «구현이 빈 메서드가 불린 횟수»(`stub_hits`)이지 스텁 칸이 아니다. 그리기 횟수와 같이 늘 뿐이고, 고친 뒤에는 7,141번 불려도 칸은 늘지 않는다(§3).

칸을 쓴 것은 가져오기 조회다. `origin/main` 에 «칸이 다 찬 시점에 (갈래, 번호)별로 몇 칸인지»만 찍는 진단을 얹어 재현했다(진단은 커밋하지 않았다).

| | 인터프리터(`WIE_AOT=off`) | AOT(`native`) |
|---|---:|---:|
| 찬 칸 | 4,096 | 4,096 |
| 서로 다른 (갈래, 번호) | 1,068 | 1,068 |
| 같은 것을 다시 만든 칸 | 3,028 | 3,028 |
| 그중 WIPI C 표(`0x1fb`)의 함수 8개 | 전부 | 전부 |
| 함수 하나가 차지한 칸 | 169 ~ 518 | 168 ~ 513 |

- 여덟 함수의 번호는 `0x75` · `0x77` · `0x64` · `0xca` · `0xcd` · `0xde` · `0xd3` · `0xe2` 다. 나머지 1,060가지는 한 칸씩이다.
- 엔진이 게스트에 건네는 조회 함수(`fn_get_import_function`)는 게스트가 불러야만 돈다. 그러니 같은 번호가 수백 번 나온 것은 게스트가 수백 번 물은 것이다 — 픽스처의 SDK 는 WIPI C 호출 앞에서 매번 주소를 다시 얻는다. 엔진 쪽 답(`get_import_function`)은 물음마다 `make_svc_stub` 을 불렀고, 그 함수는 부를 때마다 새 칸을 쓴다.
- 시험(§2)으로 센 값: 다시 그리기 1번에 9칸.

스텁 하나는 «SVC `갈래` 를 `번호` 로 일으키는 12바이트»라서 (갈래, 번호)가 같으면 내용이 같다. 같은 것을 돌려줘도 게스트가 보는 동작은 같고, `ArmCore` 에는 그 일을 하는 `make_shared_svc_stub` 이 이미 있었다(빈 가상 메서드 칸을 채우는 데 쓴다). 조회 두 함수를 그쪽으로 옮긴 것이 고침의 전부다.

칸 수를 늘리지 않은 이유: 늘려도 다시 그리기 횟수에 비례해 차므로 끝나는 시점만 밀린다(티켓 Contract 1).

### 2. 시험 — 고치기 전 red

| 시험 | 보는 것 | 전 | 후 |
|---|---|---|---|
| `wie-lgt` `runtime::init::tests::an_import_asked_for_again_is_the_same_stub` | 조회가 답하는 여섯 갈래(`0x1fb` · `0x64` · `1`/`0x32` · `1` · `0x1f8` · `0x1fc`)에서 하나씩 골라 4,096번 다시 물어도 처음 받은 주소가 나온다 | red — `import (0x1fb, 0x75)` · `left: 1895833585` `right: 1895833489` | green |
| `wie-lgt/tests/test_stub_space.rs` `repainting_does_not_use_up_svc_stubs` | 픽스처를 띄워 키 40개(다시 그리기 80번)씩 세 묶음을 넣고, 묶음마다 찬 칸 수가 같다 | red — `[(80, 1813), (80, 2533), (80, 3253)]`(다시 그리기, 찬 칸) | green |

- «전» red 는 두 조회 함수의 `make_shared_svc_stub` 을 `make_svc_stub` 으로 되돌린 트리에 같은 시험을 돌린 값이다.
- 둘째 시험이 티켓의 재현을 짧게 자른 것이다. `FrameHost` 가 시계를 움직이므로 부하와 무관하게 같은 수가 나오고, 4초 안에 끝난다(벽에 닿을 때까지 돌리지 않고 세 묶음의 수를 견준다).
- 그 파일에 시험이 하나뿐인 것은 일부러다 — 찬 칸 수(`svc_stub_high_water`)는 프로세스 안 모든 코어 중 최댓값이라, 같은 바이너리에 에뮬레이터를 하나 더 띄우면 그 수가 섞인다.

### 3. 재현 전후 — 칸 수와 종료 여부

release `wie_validate` · `--inject --keys <OK:0.1 × N> --keep-timeout --timeout T --max-ticks 100000000000 test_data/keydraw_lgt.zip`. «전» = `origin/main` `82d5ec54b` 소스 빌드, «후» = 이 브랜치 빌드. 같은 날 같은 호스트(부하 1분 평균 200 안팎).

| 빌드 | 엔진 | 키 N | 판정 | 끝난 까닭 | 걸린 초 | 다시 그리기 | 받은 키 | 찬 칸 / 4,096 |
|---|---|---:|---|---|---:|---:|---:|---:|
| 전 | 인터프리터 | 1,500 | `FAIL` | `error` — `SVC stub space exhausted` | 20.3 | (기록 전 종료) | (기록 전 종료) | **4,096** |
| 전 | AOT | 1,500 | `FAIL` | `error` — 같음 | 20.3 | (기록 전 종료) | (기록 전 종료) | **4,096** |
| 후 | 인터프리터 | 300 | `PASS` | `deadline` | 60.0 | 592 | 300/300 | **1,068** |
| 후 | 인터프리터 | 800 | `PASS` | `deadline` | 110.0 | 1,585 | 800/800 | **1,068** |
| 후 | 인터프리터 | 1,500 | `PASS` | `deadline` | 200.0 | 2,928 | 1,500/1,500 | **1,068** |
| 후 | AOT | 300 | `PASS` | `deadline` | 60.0 | 555 | 300/300 | **1,068** |
| 후 | AOT | 800 | `PASS` | `deadline` | 110.2 | 1,480 | 800/800 | **1,068** |
| 후 | AOT | 1,500 | `PASS` | `deadline` | 200.1 | 2,809 | 1,500/1,500 | **1,068** |

- 키가 5배로 늘어도 찬 칸은 1,068 그대로다. §1 의 «서로 다른 (갈래, 번호) 1,068가지»와 같은 수다 — 남은 것은 가짓수뿐이다.
- «전» 두 줄의 다시 그리기 · 받은 키는 결과 줄이 «칸이 찬 순간»에 쓰여 0으로 나온다(`wie_validate` 의 그 갈래가 그렇게 쓴다). 그 순간까지 `Font::<init>` 은 751번 · 746번 불렸다.
- «후» 1,500키 줄에서 `Font::<init>` 은 7,141번 · 6,546번 불렸다. 고치기 전에 끝나던 횟수의 9배쯤이다.
- 결과 줄 원문: `~/orchestrator/reports/evidence/wie-lgt-svc-stub-space-exhausted-under-repeated-font-calls/before-after-slots.log`(저장소 밖). §1 의 집계는 같은 자리의 `before-stub-tally.log`.

### 4. 지원 목록 LGT 5판 — 전후 화면

`docs/player-data/compat.json` 의 LGT `playable` 행에서 5판을 골라(sha256 앞 12자 `0093012b8c36` · `21ffd1c61ebd` · `517ed32c92d6` · `70d709c40e10` · `b44b5fbe29e6`) `scripts/frame-parity.mjs` 로 견줬다. A = «전» 빌드(두 번), B = «후» 빌드, 인터프리터(`WIE_AOT=off`), `--retry 2`.

```
| platform | titles | same | subset | alike | mismatch | nopaint | error |
| lgt | 5 | 5 | 0 | 0 | 0 | 0 | 0 |
FRAME_PARITY titles=5 compared=5 mismatch=0 error=0 settled_on_a_retry=0
```

- 5판 모두 `same` — B 가 그린 화면 목록이 A 의 목록과 같다(판마다 1 ~ 6장 · 첫 회에 확정).
- 이 도구는 키 없이 8초를 본다. 키를 넣은 실행(기본 27키)도 두 빌드로 한 번씩 돌렸는데, 벽시계 위라 같은 빌드끼리도 목록이 갈리는 길이어서(«전» 빌드 한 판은 부하로 키 27개 중 14개만 들어갔다) 화면이 같다는 근거로는 쓰지 않는다. 그 실행에서 읽은 것은 칸 수다:

| sha 앞 12자 | 전 — 받은 키 · 찬 칸 | 후 — 받은 키 · 찬 칸 |
|---|---|---|
| `21ffd1c61ebd` | 27/27 · 1,096 | 27/27 · 1,096 |
| `517ed32c92d6` | 27/27 · 2,098 | 27/27 · 2,098 |
| `b44b5fbe29e6` | 1/27 · 1,089 | 1/27 · 1,089 |
| `0093012b8c36` | 14/27 · 1,106 | 27/27 · 1,117 |
| `70d709c40e10` | 27/27 · 1,858 | 27/27 · 1,863 |

- 위 세 판은 두 빌드가 같은 데까지 갔고 칸 수가 같다. 가져오기를 두 번 묻는 판이면 «후»가 더 적어야 하므로, 이 판들은 한 번만 묻는다 — 고침이 이 판들에서 바꾼 것이 없다는 뜻이다.
- 아래 두 판은 두 실행이 간 데가 달라(받은 키 14 대 27 · 다시 그리기 수 차이) 칸 수를 견줄 수 없다. 적어만 둔다.
- `517ed32c92d6` 은 25초에 2,098칸을 쓴다(픽스처의 두 배). 클래스와 메서드마다 한 칸씩 쓰는 몫이고 이 고침과 무관하다. 시간에 따라 느는지는 이 회차에 재지 않았다 — 목록 판은 600초 장주행을 통과한다는 것이 지금 아는 전부다.

### 5. KTF 픽스처는 같은 꼴이 아니다

끊기기 전 회차가 «재지 않았다»고 남긴 것. `test_data/keydraw_ktf.zip` 에 같은 키를 넣었다(«후» 빌드 · 인터프리터 — 이 고침은 KTF 경로를 건드리지 않으므로 «전»과 같은 코드다).

| 키 N | 판정 | 다시 그리기 | 찬 칸 / 4,096 |
|---:|---|---:|---:|
| 300 | `PASS` | 569 | 2,622 |
| 800 | `PASS` | 1,459 | 2,622 |

키가 늘어도 그대로다. KTF 쪽에 같은 고침은 필요하지 않다.

### 6. 게이트

- 네 게이트 모두 rc 0: `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · wasm clippy 두 줄 · `RUST_MIN_STACK=4194304 cargo test --all`(시험 바이너리 88개 · 통과 1,198 · 실패 0 · 무시 1).
- ★**beta clippy 는 red 다 — 이 회차가 건드리지 않은 코드에서.** `cargo +beta clippy --all -- -D warnings`(`cargo 1.102.0-beta.2`) rc 101 · 11건 전부 `patches/arm32_cpu`(`arm.rs` 6 · `thumb.rs` 5 · `a method with this name may be added to the standard library in the future` — `set_bit`). 이미 티켓이 있다(`wie-beta-clippy-arm32-cpu-set-bit-future-std-name`). 그 11건에서 컴파일이 멈춰 beta 가 `wie-lgt` 까지 가지 못하므로, 고친 크레이트만 `-D warnings` 없이 따로 돌렸다: `cargo +beta clippy -p wie-lgt --all-targets` rc 0 · 경고는 같은 11건뿐이고 `wie-lgt` 의 것은 0건이다. PR 의 beta 다리는 빈 통과라 PR 의 green 은 이것을 덮지 않는다.
- 엔진 러너 블록(커밋된 픽스처 6개 · AOT 기본값): 전부 `PASS` · rc 0. `keydraw_lgt.zip` 은 다시 그리기 55번(한가할 때 범위 48 ~ 55) · 마지막 화면 있음 · 찬 칸 1,068.
- WASM 내보내기 표면은 바뀌지 않았다(고친 것은 `wie-lgt` 안의 `pub(crate)` 함수와 기존 `pub fn` 의 몸통) — `docs/contracts/featurephone-engine-contract.json` 은 그대로다.
- 장부(`docs/contracts/runtime-adjustments.tsv`)에 올릴 행은 없다. 한 판에만 걸리는 행이 아니라 LGT 가져오기 조회 전체의 동작이다.

### 7. 남은 것

- 후속 제안 0건.
- player-updates 없음 — 목록 게임의 동작이 바뀐 것이 없다(§4).
- 재지 않은 것: 목록 LGT 78행 전부의 전후 화면(5판만 봤다) · 브라우저(`wie_featurephone`)에서의 같은 재현(인터프리터는 같은 코드지만 그 호스트로는 돌리지 않았다).

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 고친 4파일의 본문 전체): BOUNDED 22회 / 13쌍 · SUFFIX-ATTACHED 1회 / 1쌍. 이 회차가 새로 쓴 것은 8회이고 전부 커밋된 픽스처 두 개의 이름이다(이 기록 4회 · 조회 함수의 주석과 새 시험 4회) — 게임 이름은 0회다. 나머지 14회와 SUFFIX-ATTACHED 1회는 고친 두 엔진 파일의 주석에 원래 있던 글이다(도구는 파일 전체를 읽는다 · 이 브랜치가 그 두 파일에 더한 줄에 한글은 0줄이다). SUFFIX-ATTACHED 1회는 그 주석에 있는 «더 긴 다른 제목»의 앞부분이 다른 제목과 겹친 것이다.

<!-- corpus-name-inflow v1 subjects=4 tree=bf340546e0149343 B=22/13 P=0/0 S=1/1 -->
