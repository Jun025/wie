## [2026-12-07] 배포 wasm 크기 상한 16,000,000 → 13,500,000 B — `tracing` 을 다시 컴파일에 넣은 판(14,260,688 B)이 종전 상한을 통과했다 (wie-wasm-size-cap-lower-to-13-5m-catches-tracing-revert)

**무엇을**: `docs/contracts/featurephone-engine-contract.json` 의 `artifacts.maxBytes["wie_web_bg.wasm"]` 를 16,000,000 → 13,500,000 으로 내렸다. 같은 파일의 `maxBytesNote` 에 날짜 붙은 한 문장을 더하고 `maxBytesMeasured`(잰 날 · 두 파일의 바이트 · `headroomNote`)를 오늘 값으로 고쳤다. 코드 · 빌드 · 다른 예산 값은 그대로다(`wie_web.js` 상한 42,000 그대로).

**왜**: 0617(B3)이 `tracing` 을 컴파일에서 빼 산출물을 18.40 → 12.54 MB 로 줄였는데, 그때 고른 상한 16,000,000 은 «`--release` 로 되돌아간 판» 만 잡고 «`tracing` 만 되돌아간 판» 은 통과시킨다. B3 검수와 F1 재측 회차가 같은 지적을 했고, 이번에 직접 지어 확인했다(§1).

**사용자 영향**: 없다 — 이용자가 받는 파일은 한 바이트도 달라지지 않는다. 달라지는 것은 검사다: 산출물이 13.5 MB 를 넘으면 `engine-contract` 검사(PR)와 릴리스 빌드(`publish-artifact.yml`)가 멈춘다.

### 1. 잰 것

같은 트리(main `ff9b0a28d`) · 같은 명령(`bash scripts/build-wasm.sh`) · wasm-bindgen 0.2.108 + `wasm-opt -Oz`(binaryen 130 · 로컬). 대조는 `wie_featurephone/Cargo.toml` 의 `tracing` 줄에서 `features = ["release_max_level_off"]` 만 뺀 빌드다(커밋하지 않았다 · `Cargo.lock` 변화 0).

| 빌드 | `wie_web_bg.wasm` | sha256 앞 12자 | 상한 16,000,000 | 상한 13,500,000 |
|---|---|---|---|---|
| main 그대로 | 12,603,942 B | `1e00af09fd3b` | 통과 | 통과(93.4%) |
| `tracing` 되돌림 | 14,260,688 B(+13.1%) | `da0435a7e98d` | **통과(89.1%)** | **위반(105.6%)** |

- F1 회차가 어림한 «14.3 ~ 14.5 MB» 보다 조금 작다(14.26 MB). 상한 선택은 달라지지 않는다 — 13,500,000 은 오늘 값 위 896,058 B · 되돌림 판 아래 760,688 B 다.
- main 을 다시 지으면 바이트가 같다(`1e00af09fd3b` 두 번).
- CI 는 binaryen 119 로 짓는다. main `1b7993347` 의 `engine-contract` 실행(47690022774)이 낸 크기는 12,629,489 B(로컬보다 +0.2%)이고 새 상한은 그 위 6.9% 다.

검사 출력(`WIE_CONTRACT_VERBOSE=1 node scripts/check-engine-contract.mjs`):

```
main 그대로 · 상한 13,500,000
  engine contract static check — 146 pass, 0 violation(s)
  ✓ artifact within budget: wie_web_bg.wasm 12603942 B / 13500000 B (93.4%)
  rc=0

tracing 되돌림 · 상한 13,500,000
  engine contract static check — 145 pass, 1 violation(s)
  ✗ artifact over budget: wie_web_bg.wasm is 14260688 B, budget 13500000 B (105.6%) — …
  rc=1

tracing 되돌림 · 상한 16,000,000(종전)
  engine contract static check — 146 pass, 0 violation(s)
  ✓ artifact within budget: wie_web_bg.wasm 14260688 B / 16000000 B (89.1%)
  rc=0
```

### 2. 여유 — 좁아졌다

- 종전 +27.6% → 지금 +7.1%(CI 기준 +6.9%).
- B3 가 착지한 뒤 main 에 들어온 착지가 올린 것은 +67,088 B(12,536,854 → 12,603,942)다. F1 회차가 셀 때 60건이었고(건당 약 1,118 B) 지금은 61건인데 크기는 그때와 같다. 60건 기준의 걸음이면 남은 896,058 B 는 약 800건 몫이다(CI 기준 870,511 B · 약 780건). 평소의 성장은 걸리지 않는다.
- 걸리는 것은 한 번에 0.87 MB 넘게 올리는 변경이다. 그것이 뜻한 기능 추가라면 잰 크기와 근거를 적어 같은 PR 에서 이 값을 올린다 — 계약 파일의 그 diff 가 이 예산이 하는 일의 전부다(`maxBytesNote`).

### 게이트

- `cargo fmt --all -- --check` rc=0 · `cargo clippy --all -- -D warnings` rc=0 · wasm32 clippy 두 줄 rc=0 · `cargo +beta clippy --all -- -D warnings` rc=0(beta 1.101.0-beta.5) · `RUST_MIN_STACK=4194304 cargo test --all` rc=0(passed 1,173 · failed 0 · ignored 1).
- `node scripts/check-engine-contract.mjs` rc=0(고친 계약 파일 + 다시 지은 main 빌드 · 146 pass).
- 엔진 러너(`wie_validate`)는 돌리지 않았다 — 엔진 코드를 건드리지 않았다.
- PR 의 beta 다리는 빈 통과라서 beta 린트는 위 로컬 실행이 유일한 그물이다.

### 한계

- 위반 방향은 로컬(binaryen 130)에서만 쟀다. binaryen 119 로 지은 되돌림 판의 크기는 재지 않았다 — main 빌드의 두 판본 차이(+0.2%)를 그대로 옮기면 14.29 MB 안팎이고 상한 위다(어림).
- 통과 방향의 CI 판정은 이 PR 의 `engine-contract` 실행이 낸다(`docs/contracts/**` 는 그 잡의 wasm 검사 필터 안이다).
- 이 변경은 릴리스를 세우지 않는다(`publish-artifact.yml` 의 경로에 `docs/contracts/**` 가 없다). 다음 릴리스 빌드부터 새 상한으로 판정된다.
- `tracing` 말고 14 MB 아래로 들어오는 되돌림(예: Java 클래스 크레이트 일부의 opt-level)은 이 상한으로도 못 잡는다 — 재지 않았다.
- worklog 는 쓰지 않았다 — 새 제안도, 채택 · 거절할 제안도 없다.
- 게임 파일명 유입: BOUNDED 0회 / 0쌍 · 판단 필요 0회 / 0쌍(SUFFIX-ATTACHED) — `node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더하거나 고친 2파일.

<!-- corpus-name-inflow v1 subjects=2 tree=f20ddedd6b873ea6 B=0/0 P=5/1 S=0/0 -->
