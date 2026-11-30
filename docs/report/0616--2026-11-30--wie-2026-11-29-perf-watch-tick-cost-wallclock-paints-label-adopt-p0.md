## [2026-11-30] perf-watch — tick 표본의 경보 옆에 두 쪽 «벽시계 초당 paints» 를 찍고, 같으면(±2%) `tick-cost` 로 가른다 · 경보는 그대로 센다 · 원장 줄에 `tickcost=<k> tickcost_na=<m>` (wie-2026-11-29-perf-watch-tick-cost-wallclock-paints-label-adopt-p0)

**무엇을**: 주간 속도 감시(`scripts/perf-watch.mjs` · `scripts/perf-watch.sh`)가 native 축의 tick 표본 경보를 둘로 가른다 — «게임이 그린 박자도 느려진 칸» 과 «박자는 같고 tick 한 번의 값만 오른 칸(tick-cost)». 경보 · 퇴행 수 · 종료 코드는 건드리지 않는다.

- 증적 md 의 판정 표에 두 칸(`초당 paints A` · `초당 paints B` — 그 쪽 실행의 paints ÷ 벽시계 초, 센 짝들의 중앙값)이 생겼다. tick 표본 행에만 값이 있고 `native/paint` · browser 행은 `–` 다(그 둘은 판정 단위가 이미 paints 다).
- 경보 행의 판정 칸과 짝 재측 칸에 꼬리표가 붙는다: 짝마다의 초당 paints 차이(B÷A − 1)의 중앙값이 ±2% 안이면 `alarm · tick-cost`, 어느 쪽이든 paints ≤ 1 이면 `alarm · tickcost=n/a`(가를 수 없다), 그 밖은 `alarm` 그대로.
- 퇴행(1차 + 짝 재측 모두 경보)의 꼬리표는 두 회차의 것을 합친다: 한쪽이라도 «다르다» 면 tick-cost 가 아니고, 그다음 한쪽이라도 n/a 면 n/a, 둘 다 같아야 tick-cost 다.
- 원장 줄: `WIE_PERF_REGRESSION n=<n> tickcost=<k> tickcost_na=<m> unmeasured=…`. `n` 은 종전과 같은 수이고 k · m 은 그 n «가운데» 몇인지다(n 에서 빼지 않는다).
- 임계는 상수 한 곳이다(`PACE_SAME = 2` · `perf-watch.mjs`). 증적 md 머리의 설명 줄도 그 상수를 찍는다.
- 원자료 표에 벽시계 ms 칸을 더했다(행에는 원래 있었고 md 에만 없었다 — 0615 §3 의 판정이 그 수로 났다).

**왜**: 채택 제안 `2026-11-29-perf-regression-bisect-2e66f9d6-to-7e8bc4f9#p0`(0615 §7). native 축의 단위는 «5천만 tick 당 CPU ms» 라, 쉬는 판에서는 틱 진입부의 고정비가 오르면 게임이 한 일이 같아도 경보가 선다. 같은 꼴이 두 번이었고(10월 #527 — 0529 §2 · 11월 #589 — 0615 §3) 두 번 다 귀속 회차를 하나씩 쓰고 «고칠 것 없음» 으로 닫혔다. 판정에 쓴 두 수(paints · 벽시계 ms)는 원자료에 이미 있었다.

**사용자 영향**: 없다. 운영자가 주간 원장 줄과 증적 md 한 장에서 두 종류의 경보를 가른다.

### 1. 실자료 재현 — #589 의 `0606d43702e7`

0615 의 이분 탐색이 남긴 행(`~/wie-regression/perf/bisect-2e66f9d6_7e8bc4f9/51407deda90d_3c3986da9e0d/native.jsonl` — #589 한 커밋의 짝)을 스크래치에 복사해 새 `report` 에 먹였다. 원본 디렉터리는 건드리지 않았다.

| 축 | 표본 | 쌍 | 회별 느려짐 % | 중앙값 | 편차 | 문턱 | 초당 paints A | 초당 paints B | 판정 | 짝 재측 |
|---|---|---|---|---|---|---|---|---|---|---|
| native | `0606d43702e7` | 3 | 20.1 · 20.4 · 20.4 | 20.4 | 0.2 | 5 | 19.3 | 19.3 | alarm · tick-cost | alarm 20.4 · tick-cost |
| native | `8238f5449347` | 3 | 18.7 · 19.3 · 19.7 | 19.3 | 0.4 | 5 | – | – | alarm · tickcost=n/a | alarm 19.8 · tickcost=n/a |

- stdout `2 5 7 0 1 1` — 퇴행 2 · 그 가운데 tick-cost 1 · 가를 수 없음 1. rc=3 은 이분 탐색이 세 표본만 쟀기 때문이다(7 가운데 5 미측정 — 종전 규칙 그대로).
- 주간 회차(2026-11-29 · `2e66f9d6 → 7e8bc4f9`)의 native 행을 같은 식으로 먹이면 `3 0 7 0 1 1` · rc=0: `0606d43702e7` 은 19.3 ↔ 19.2 로 `alarm · tick-cost`, `8238f5449347` 은 `tickcost=n/a`, `835acd535a5f` 는 `native/paint` 라 꼬리표가 없다. 그 주의 원장 줄이 이 판으로 났다면 native 몫은 `n=3 tickcost=1 tickcost_na=1` 이다.
- 같은 주간 행에서 경보가 아닌 tick 표본의 두 칸: `1065985081fc` 5 ↔ 5 · `155972cac664` 24.4 ↔ 24.8 · `3cc7a9b4cb15` 17 ↔ 17.5.

### 2. selftest 와 개악 대조

`node scripts/perf-watch.mjs selftest` 30 → 37건 · `bash scripts/perf-watch.sh selftest` 의 드라이버 7 → 8건. 더한 것:

- ⒜ tick 비용 +20% · 초당 paints 19.3 ↔ 19.3 → 퇴행 3 그대로 + `tickcost=1` ⒝ 초당 paints −10%(19.3 → 17.4) → 퇴행 유지 · tick-cost 아님 ⒞ 두 쪽 모두 paints 1 → `n/a` · tick-cost 로 세지 않음(`tickcostNa=1`).
- 증적 md 의 세 행이 두 칸과 꼬리표를 그대로 싣는다 · 임계 경계(−2 · +2 는 같음, −2.1 은 다름) · 1차는 같고 짝 재측에서 갈리면 tick-cost 아님 · per paint 와 browser 행에는 꼬리표 없음.
- 드라이버: 디스크에 놓인 행(코퍼스는 비어 아무것도 실행하지 않는다)으로 주간 경로를 끝까지 돌려 원장 줄 `WIE_PERF_REGRESSION n=3 tickcost=1 tickcost_na=1` 을 확인한다.

개악하면 red, 되돌리면 green(스크래치 사본 · 드라이버는 제자리 변조 뒤 원복):

| 변조 | 결과 |
|---|---|
| tick-cost 퇴행을 `regressions` 에서 뺀다(꼬리표가 경보를 삼킴) | rc=1 · 36/37 — ⒜ FAIL |
| `PACE_SAME` 2 → 100(임계 무시) | rc=1 · 33/37 — ⒜ · ⒝ · md 행 · 경계 FAIL |
| paints ≤ 1 가드 제거(`> 1` → `> 0`) | rc=1 · 34/37 — ⒜ · ⒞ · md 행 FAIL |
| 짝 재측의 꼬리표를 무시(1차 것만) | rc=1 · 36/37 — 합치기 FAIL |
| 원장 줄이 `n` 에서 tick-cost 를 뺀다 | rc=1 · 드라이버 7/8 — «n=2 tickcost=1 tickcost_na=1» |
| 원장 줄이 n/a 를 tick-cost 에 합친다 | rc=1 · 드라이버 7/8 — «n=3 tickcost=2 tickcost_na=0» |
| 무변조 | rc=0 · 37/37 · 드라이버 8/8 |

### 3. 한계

- **꼬리표는 «게임 박자가 같다» 까지만 말한다.** 박자에 묶인 판은 엔진이 그 박자를 놓칠 만큼 느려지기 전에는 초당 paints 가 안 움직인다(0588 §4 ⑵) — `tick-cost` 를 «무해» 로 읽으면 안 된다. 증적 md 머리가 회차마다 이 줄을 찍는다.
- `8238f5449347`(한 장 그리고 쉰다)은 이 칸으로 가를 수 없다. `tickcost=n/a` 로 따로 세고, 판정은 종전처럼 표본 주석(빈 걸음 값)에 기댄다.
- 가드는 티켓대로 paints ≤ 1 이다. paints 가 2 ~ 수 장뿐인 tick 표본이 생기면 «같다» 가 약한 말이 된다 — 지금 SAMPLES 의 tick 표본 가운데 그런 판은 없다(주간 행의 초당 5 ~ 24.8장).
- `max-ticks` 로 서는 표본은 B 가 느리면 더 오래 돌므로 벽시계가 두 쪽에서 다르다. 초당 값으로 나누기 때문에 박자가 고른 판(`0606d43702e7`)은 그대로 읽히지만, 앞에서 몰아 그리고 쉬는 판은 «다르다» 로 읽힌다(tick-cost 로 세지 않는 쪽 — 보수적이다).
- browser 축 · per paint 표본 · 측정 하네스 · 판 목록 · 주간 스케줄은 건드리지 않았다. `AGENTS.md` 의 원장 줄 설명(«### Web-surface commands» 의 `regression-census.sh` 항)은 그대로 참이라 고치지 않았다 — 새 두 필드의 뜻은 `perf-watch.sh` 머리 5번과 증적 md 머리에 있다.
- 원장 줄을 기계가 읽는 곳은 찾지 못했다(`~/orchestrator` 의 스크립트에 `WIE_PERF_REGRESSION` 0건 · 이 repo 는 `perf-watch.sh` 와 `AGENTS.md` 의 설명뿐). 새 필드는 `n=` 바로 뒤에 놓았다.

### 4. 후속

- 제안 0건. 카드로 올리지 않은 것: paints 가 몇 장뿐인 tick 표본의 가드 상향 — 관측된 판이 없다(§3).

### 5. 검증

- 네 게이트 + beta(스크립트와 문서뿐인 diff 지만 AGENTS.md 대로 · 이 브랜치 트리 · `build-slot run --` short): `cargo fmt --all -- --check` rc=0 · `cargo clippy --all -- -D warnings` rc=0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` rc=0 · `RUST_MIN_STACK=4194304 cargo test --all` rc=0(73 스위트 · 1075 passed · 0 failed) · `cargo +beta clippy --all -- -D warnings` rc=0(cargo 1.101.0-beta.3).
- 만진 축 단독: `node scripts/perf-watch.mjs selftest` rc=0 · 37/37 · `bash scripts/perf-watch.sh selftest` rc=0 · 37/37 + 드라이버 8/8(모래상자 — 실제 원장 · 주간 경로는 돌리지 않았다). 이 둘은 CI 에 걸려 있지 않다(local only).
- `scripts/` 를 만졌으므로: `node scripts/check-engine-contract.mjs` rc=0(143 pass · 0 violation) · `npm run audit` rc=0. `node scripts/check-docs-report-serial.mjs` OK(0616 · 열린 PR claim 충돌 0) · `node scripts/check-worklog-json.mjs` OK(제안 상한 검사 포함).
- 엔진 코드를 건드리지 않아 러너 블록(`wie_validate` 픽스처)은 돌리지 않았다. 에뮬레이터 실행 0 — §1 은 이미 디스크에 있던 행의 재판정이다.
- 게임 파일명 유입(`node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더한 4파일): 유입 0건(BOUNDED) · 판단 필요 0건(SUFFIX-ATTACHED). 표본은 sha12 로만 적었다.

### 6. 게이트② 수정 회차 (2026-11-30 · `…-p0-fix`) — «퇴행 전부가 tick-cost» 회차를 드라이버 selftest 에 더했다

- 반려 사유(F1): 원장 줄을 정하는 분기(`perf-watch.sh` 의 `if ((n > 0))`)를 `n − tickcost` 나 `n − tickcost − tickcost_na` 로 바꿔도 두 selftest 가 green 이었다. §2 의 드라이버 픽스처에는 박자까지 느려진 `155972cac664` 가 늘 섞여 있어 그 차가 0 이 되는 회차가 없었다 — 이 기능이 겨냥한 #527 · #589 가 바로 그 형상이다.
- 고친 것(시험만 · 판정 분기와 `perf-watch.mjs` 는 0줄): 드라이버 selftest 에 2026-11-22 회차 1개 — 일곱 표본 가운데 `0606d43702e7` 만 틱당 +20% · 초당 paints 같음. 기대 줄 머리 `WIE_PERF_REGRESSION n=1 tickcost=1 tickcost_na=0`. tick-cost «단독» 이어야 두 개악이 다 죽는다(n/a 가 섞이면 `n − tickcost` 가 1 로 남는다).

| 개악(경보 분기 한 줄) | `bash scripts/perf-watch.sh selftest` |
|---|---|
| 무변조 | rc=0 · 37/37 · 드라이버 9/9 |
| `if ((n - tc > 0))` | rc=1 · 드라이버 8/9 — 새 회차 FAIL, got «`WIE_PERF_CLEAR unmeasured=0/7 noisy=0 …`» |
| `if ((n - tc - tna > 0))` | rc=1 · 드라이버 8/9 — 같은 FAIL |
| 원복(바이트 대조 same) | rc=0 · 37/37 · 드라이버 9/9 |

- 검수의 minor 발견(F2 · F3)은 티켓이 범위 밖으로 뒀다 — 손대지 않았다. §2 표와 §5 의 «드라이버 8/8» 은 그 시점 값이고 지금은 9/9 다.
- 검증(이 회차 트리): 네 게이트 + beta(`build-slot run --` short) — `cargo fmt --all -- --check` rc=0 · `cargo clippy --all -- -D warnings` rc=0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` rc=0 · `RUST_MIN_STACK=4194304 cargo test --all` rc=0(73 스위트 · 1075 passed · 0 failed) · `cargo +beta clippy --all -- -D warnings` rc=0(cargo 1.101.0-beta.3). `node scripts/perf-watch.mjs selftest` rc=0 · 37/37 · `bash scripts/perf-watch.sh selftest` rc=0 · 37/37 + 드라이버 9/9(모래상자 · 실제 원장과 주간 경로는 돌리지 않았다 · 둘 다 local only). `node scripts/check-engine-contract.mjs` rc=0(143 pass · 0 violation) · `npm run audit` rc=0 · `check-docs-report-serial` OK · `check-worklog-json` OK. 에뮬레이터 실행 0.
- 게임 파일명 유입(수정 회차 뒤 다시 · `node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더한 4파일): 유입 0건(BOUNDED) · 판단 필요 0건(SUFFIX-ATTACHED).

<!-- corpus-name-inflow v1 subjects=4 tree=a2e5ea28167d01c0 B=0/0 P=0/0 S=0/0 -->
