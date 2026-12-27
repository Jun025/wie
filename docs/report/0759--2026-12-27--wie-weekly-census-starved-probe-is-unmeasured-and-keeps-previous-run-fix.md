## [2026-12-27] 주간 감시가 «키가 죽었다»를 제대로 읽은 때에는 «못 쟀다»로 숨기지 않는다 — 굶음은 그 축을 내릴 수 있는 프로브에만 묻고, 원장 줄에 굶은 행의 이름을 적는다 (wie-weekly-census-starved-probe-is-unmeasured-and-keeps-previous-run-fix)

**무엇을**: PR #779 검수(반려 · F1, 권고 F2)가 찾은 것을 같은 브랜치에서 고쳤다. ⑴ `regression-diff.mjs` 의 `starvedIn` 이 내려간 축마다 «그 축을 내릴 수 있는 프로브»의 굶음만 묻는다 — input 은 키를 넣은 프로브(A), boot · render 는 A 와 B 둘 다. ⑵ 원장 줄의 `unmeasured=<n>` 뒤에 굶은 내림의 행을 `starved=<sha12>,…` 로 적는다(셋까지 · 넘으면 `+<나머지 수>`).

**왜**: `0757` 은 A · B 가운데 하나만 굶어도 그 행의 내림을 굶은 읽기로 봤다. 입력 판정은 «A 가 B 에 없던 화면을 보였는가»다(`playability-census.mjs` `judgeRuns`). B 가 굶으면 B 의 화면이 줄어 `ok` 쪽으로만 틀린다 — B 의 굶음은 입력 내림을 만들 수 없다. 그런데도 키를 넣은 프로브가 멀쩡히 돌아 «입력이 죽었다»를 두 번 읽은 행이, 키 없는 프로브가 굶었다는 이유로 의심에서 빠져 «미측»이 됐다. 12-27 회차에 B 만 굶은 정상 행이 둘 있었으니(검수 실측) 바쁜 주마다 진짜 퇴행이 가려질 수 있는 모양이다.

**사용자 영향**: 이용자 화면에는 변화가 없다(엔진 크레이트 · wasm 공개 API · `compat.json` · 게임 파일 무접촉 · Rust 변경 0). 운영 쪽 주간 보고에서 입력이 죽은 판이 바쁜 날에도 의심으로 올라오고, 여러 주 «못 쟀다»로 남는 행이 원장에서 이름으로 보인다.

- 시작점은 PR head `db5d61ba2`. 고친 파일은 `scripts/regression-diff.mjs` · `scripts/regression-census.sh`(자가시험 · 머리말)이다. `AGENTS.md` 는 건드리지 않았다(849줄 그대로). 게임은 새로 재지 않았다.
- F4(바쁜 주가 이어지면 새 변경이 닿은 행이 밀린다)는 티켓의 지시대로 고치지 않았다.
- ★F3 — **착지만으로는 2027-01-03 05:00 회차에 다 걸리지 않는다.** `.mjs` 도구는 측정 트리(`origin/main`)의 것을 쓰지만 드라이버 `regression-census.sh` 는 래퍼(`~/orchestrator/launchd/wrappers/cc-wie-regression-census` 33행)가 레인 트리 `~/work/otterpebble/wie` 의 것을 실행한다. 그 트리는 지금 `c8dea9de2`(main 보다 7 커밋 뒤)다. 착지 뒤 그 트리가 새 main 이어야 `0757` 의 보존 수정과 `--owed` 전달이 그 회차에 돈다 — 아니면 12-27 의 `out` 과 바이너리가 그 회차 끝에 지워진다.

### 1. 굶음을 어느 프로브에 묻는가(F1)

`judgeRuns` 의 식 그대로다.

| 축 | `ok` 의 조건 | 굶음이 내릴 수 있는 프로브 | 굶은 읽기로 보는 때 |
|---|---|---|---|
| input | A 의 화면 가운데 B 에 없는 것이 있다 | A 뿐(B 가 굶으면 `ok` 쪽으로만 틀린다) | A 가 굶었다 |
| boot · render | A 나 B 가 그렸다 · 내용이 있다 | 둘 다 굶어야 내려간다 | A 와 B 가 둘 다 굶었다 |
| status | 프로브 축을 따라 내려간다 | — | 그 행의 내려간 프로브 축이 전부 굶은 읽기다 |

- 고친 곳은 `starvedIn`(`runs.some(starvedTicks)` → 축마다 위 표)과 `drift` 가 내려간 프로브 축을 넘기는 한 줄이다. «본 회차와 짝이 둘 다 굶은 읽기면 미측 · 한 번이라도 아니면 종전 규칙»(`settle`)은 그대로다.
- 굶음의 정의(`starvedTicks` · 기한까지 돌았고 · tick 이 예산 상한의 절반 아래 · 그림 20 미만)도 그대로다.

검수 표의 네 모양(input ok → none · 한 행):

| 본 · 짝의 모양 | main `c8dea9de2` 의 도구(검수 실측) | PR head `db5d61ba2` | 지금 |
|---|---|---|---|
| A 정상 · B 굶음, 두 번 다 | 의심 1 | 의심 0 · 미측 1 | **의심 1** |
| 본은 둘 다 굶음 · 짝은 A 정상, B 굶음 | 의심 1 | 의심 0 · 미측 1 | **의심 1** |
| A 굶음 · B 정상, 두 번 다 | 의심 1 | 의심 0 · 미측 1 | 의심 0 · 미측 1 |
| 넷 다 정상 | 의심 1 | 의심 1 | 의심 1 |

render 가 두 번 내려간 행은 넷 다 굶었을 때만 미측이고, A 만 또는 B 만 굶었으면 의심이다(굶지 않은 쪽이 돌고도 그리지 못했다).

### 2. 원장 줄의 이름(F2)

- 종전: `WIE_REGRESSION_CLEAR pin=… unmeasured=1 progress=2/20` — 어느 행인지, 강제 종료된 장주행인지 굶은 내림인지 원장에서는 알 수 없었다.
- 지금: `… unmeasured=1 starved=974e0df9ab1e progress=2/20`. 굶은 내림이 없으면 그 낱말은 없다(종전 줄과 같다). 넷 이상이면 `starved=a,b,c+2` 꼴이다.
- 연속 주 세기는 넣지 않았다(검수 권고대로 — 지난 열 회차의 미측이 전부 0 이라 같은 이름이 두 주 이어지면 줄에서 보인다).
- 원장 줄의 머리(`WIE_REGRESSION_CLEAR` · `SUSPECT`)만 읽는 healthcheck 의 침묵 감시는 영향이 없다.

### 3. 12-27 자료에 대면

회차 디렉터리(`~/wie-regression/2026-12-27`)는 읽기만 했고 보고는 스크래치로 냈다(그 뒤 바뀐 파일 0).

```
PR head db5d61ba2: suspects=2 ledger: unmeasured=1 progress=2/20
this tree:         suspects=2 ledger: unmeasured=1 starved=974e0df9ab1e progress=2/20
- ★퇴행 의심(짝 재현) **2행** · 내림 후보 7행(14건) · 올림(참고) 0 · 정책 행 축 변화(참고) 0 · 시계 전환 차이(참고) 0 — compat 는 고치지 않았다
## 미측 행 (1 — 굶은 프로브 · 시한에 끊긴 장주행 등, 판정 없음)
- 굶은 프로브가 읽은 내림(본 · 짝 두 번 다 — 판정 없음 · 후보에서 뺐다 · 30초에 돈 tick A/B): `974e0df9ab1e` input ok → no (본 857/618 · 짝 511/4949423)
```

- 의심 2 · 미측 1 이 그대로다. `974e0df9ab1e` 는 A 가 857 · 511 로 두 번 굶었다. 두 도구의 회차 md 는 «걸린 시간» 한 줄(보고를 낸 시각)만 다르다.

### 검증

- 자가시험(셋을 나란히 돌렸다): `bash scripts/regression-census.sh selftest` 37/37(전 35) · `node scripts/regression-diff.mjs selftest` 93/93(전 86) · `node scripts/playability-census.mjs selftest` 85/85(그대로), 전부 rc 0.
- 고치기 전 red(시험만 먼저 넣고 · diff 87/92): 기록 읽기 둘 · «A 정상 · B 굶음 두 번 → 의심» · «본은 둘 다 굶음 · 짝은 B 만» · render. «A 굶음 · B 정상 두 번 → 미측»과 «넷 다 정상 → 의심»은 그때도 green 이었다(검수 표와 같다).
- 시험: diff 에 여덟을 더하거나 고쳤다(기록 읽기 둘 — 하나는 종전 시험을 축마다로 고친 것 · 네 모양 · render · 원장 줄 이름 · 수는 일곱 는다). 드라이버에 둘을 더했다(실제 `report` 명령으로 «B 만 굶은 채 두 번 읽은 입력 내림은 의심» · 원장 줄의 `starved=`).
- 개악 주입 넷, 전부 red 뒤 되돌림(`git diff` 해시가 주입 전과 같다):

| 개악 | red |
|---|---|
| 어느 한 프로브라도 굶으면 굶은 읽기로(PR head 의 식) | diff 88/93 · 드라이버 36/37(`got «suspects 0 … WIE_REGRESSION_CLEAR … unmeasured=1 1»`) |
| input 도 둘 다 굶어야 | diff 91/93 — «A 굶음 · B 정상 → 미측» · 기록 읽기 |
| boot · render 도 A 에만 묻는다 | diff 91/93 — render 둘 |
| 원장 줄에서 굶은 행 이름을 뺀다 | diff 91/93 · 드라이버 36/37(`got «unmeasured=1 progress=2/2»`) |

- 드라이버 자가시험은 앞머리에서 `regression-diff` 자가시험이 red 면 바로 끝난다. 드라이버의 red 둘은 그 한 줄을 잠시 풀고 본 값이다(같이 되돌렸다).
- 네 게이트 + beta(이 작업 트리 · 빌드 슬롯으로 차례로): `cargo fmt --all -- --check` rc 0 · `cargo clippy --all -- -D warnings` rc 0 · wasm clippy 둘 rc 0 · `RUST_MIN_STACK=4194304 cargo test --all` rc 0(89 스위트 · 1,211 passed · 0 failed · 1 ignored) · `cargo +beta clippy --all -- -D warnings` rc 0(1.102.0-beta.3 · `wie_cli/Cargo.toml` 의 쓰지 않는 의존성 경고 6줄은 cargo 의 것이라 `-D warnings` 에 걸리지 않는다 — 전부터 있던 줄이다).
- 12-27 회차 디렉터리에는 쓰지 않았다.

후속 제안: 0건.

### 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 6파일의 본문 전체): 유입 10쌍(BOUNDED 20회) + 판단 필요 1쌍(SUFFIX-ATTACHED 1회) · PREFIX-EMBEDDED 0. `0757` 회차가 센 값과 같다(그 파일의 같은 절) — 이 회차가 더한 줄에 걸린 것은 0 이다. BOUNDED 는 `AGENTS.md` 의 커밋된 시험 픽스처 이름과 시험 파일 이름 한 곳, SUFFIX-ATTACHED 는 `playability-census.mjs` 의 기존 주석 한 줄이다. 행은 sha256 앞 12자로만 적었다.

<!-- corpus-name-inflow v1 subjects=6 tree=33beaa2846c11fe3 B=20/10 P=0/0 S=1/1 -->
