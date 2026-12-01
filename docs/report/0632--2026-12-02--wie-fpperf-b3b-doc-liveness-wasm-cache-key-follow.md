## [2026-12-02] fpperf B3b — 주간 `doc-liveness.yml` 의 cargo 캐시 키를 `-fp-` 로 맞춘다 · wasm 빌드를 부르는 곳은 셋이 아니라 넷이다 (wie-fpperf-b3b-doc-liveness-wasm-cache-key-follow)

**무엇을**: `.github/workflows/doc-liveness.yml` 의 cargo 캐시 키를 `-publish-wasm-` → `-publish-wasm-fp-` 로 바꾸고(키 · restore-keys 두 줄), 그 위 주석의 「identical wasm32 release build」를 지금 사실(`--profile featurephone`)로 고쳤다. 0617 §6 의 「부르는 곳은 셋」을 넷으로 정정했다. 빌드 스크립트 · Cargo 프로필 · 다른 워크플로는 건드리지 않았다.

**왜**: 0617(PR 649)이 배포 wasm 을 `[profile.featurephone]` 으로 옮기면서 `scripts/build-wasm.sh` 를 부르는 세 워크플로의 캐시 키 이름을 바꿨다. 키가 `Cargo.lock` 해시뿐이고 `actions/cache` 는 키가 정확히 맞으면 다시 저장하지 않으므로, 종전 이름이면 새 프로필의 `target/…/featurephone/` 이 캐시에 들어가지 않는다. 네 번째 호출처인 주간 잡(`npm run build:wasm` = 같은 스크립트)이 그때 빠졌다 — 게이트② 검수가 찾았다(문제 1 · minor).

**사용자 영향**: 없다. 이용자가 받는 산출물 · 엔진 동작은 그대로다. 주간 · 비차단 잡의 wasm 빌드 스텝이 잠금 파일이 다음에 움직일 때까지 매주 콜드로 돌 것을 막는다.

### 1. 넷 전부가 같은 키 규칙이다

`LC_ALL=C /usr/bin/grep -a -n 'build-wasm\|build:wasm' .github/workflows/*.yml` 에서 주석 · `paths:` 줄을 뺀 실행 줄:

| 워크플로 | 부르는 줄 | 캐시 키 |
|---|---|---|
| `publish-artifact.yml` | `:104` `bash scripts/build-wasm.sh` | `:86` `-publish-wasm-fp-` |
| `engine-contract.yml`(`contract`) | `:407` `bash scripts/build-wasm.sh` | `:387` `-publish-wasm-fp-` |
| `web.yml`(`build-web`) | `:128` `npm run build` → `web/package.json` 의 `wasm` = `bash ../scripts/build-wasm.sh` | `:111` `-web-wasm-fp-` |
| `doc-liveness.yml` | `:150` `npm run build:wasm` → `package.json` 의 `build:wasm` = `bash scripts/build-wasm.sh` | `:93` `-publish-wasm-fp-`(이 회차) |

- repo 전체에서 `-fp-` 가 안 붙은 `publish-wasm` · `web-wasm` 키는 이제 0줄이다(`/usr/bin/grep -a -rn 'publish-wasm\|web-wasm'` — 워크플로 8줄 전부 `-fp-` · 그 밖은 0617 §6 의 이름 변경 서술 한 줄).
- `doc-liveness.yml` 은 발행 · `contract` 와 같은 키 족(`-publish-wasm-fp-`)을 쓴다. 종전에도 같은 족이었다 — 주간 실행은 `main` 에서 돌므로 `publish-artifact.yml` 이 `main` 에 저장한 캐시를 그대로 받는다.

### 2. 재지 않은 것

- **주간 실행이 실제로 콜드로 돈 적은 아직 없다.** PR 649 는 2026-12-01 에 착지했고(`d70326805`) 마지막 schedule 실행은 그 전인 11-29(run 46211800225 · success)다. 다음 실행은 12-05(토 20:35 UTC)다. 「매주 콜드」는 0617 §6 이 세 곳에서 잰 것과 같은 기전에서 나온 예측이다.
- 이 PR 은 워크플로 파일을 고치므로 `pull_request` 자가 시험이 한 번 돈다. 그 실행의 캐시 스텝 줄(적중한 키 이름)은 PR 본문에 적는다.

### 3. 게이트

- 네 게이트(`build-slot run` 경유): `cargo fmt --all -- --check` rc=0 · `cargo clippy --all -- -D warnings` rc=0(경고 0) · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` rc=0(경고 0) · `RUST_MIN_STACK=4194304 cargo test --all` rc=0(74 묶음 · 1,086 통과 · 실패 0). `cargo +beta clippy --all -- -D warnings` rc=0.
- 이 diff 는 워크플로 주석 · 키 이름과 문서 문장뿐이라 Rust 를 한 줄도 안 바꾼다. 게이트가 볼 변화는 없고, fmt · clippy 만으로도 판정은 같다. 그래도 넷을 다 돌렸다(`AGENTS.md` — 문서만 고쳐도 넷 다).
- `node scripts/check-doc-liveness-parity.mjs` OK(26줄 — DOC-COPY 구간은 안 건드렸다) · `node scripts/check-docs-report-serial.mjs` OK(0632) · `npm run audit` AUDIT PASSED · 워크플로 YAML 파싱 OK.

### 4. 한계

- `actionlint` 가 이 파일에서 내는 경고 1건(`SC2034` · `N appears unused` · DOC-COPY 구간)은 `origin/main` 에도 있는 것이고 이 회차의 줄이 아니다. 고치지 않았다(그 구간은 `AGENTS.md` 의 문서 줄을 그대로 베낀 것이라 한쪽만 고치면 parity 가 red 다).
- 0617 의 본문을 고쳤으므로 그 문서 끝의 유입 표식이 낡는다(`check-inflow-marker` STALE · 권고 스텝). 이 브랜치의 표식으로 갈아 끼웠고 0617 §6 의 정정 문장에 그 사실을 적었다 — 0617 이 자기 13파일에 대해 적은 «유입 0건» 문장은 그대로 옳다.
- worklog · player-updates 없음: 후속 제안 0건이고 판이 도는 방식을 바꾸지 않는다.
- 게임 파일명 유입(`node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더하거나 고친 3파일): 유입 6건(BOUNDED) · 판단 필요 0건(SUFFIX-ATTACHED). 6건은 전부 `doc-liveness.yml` 에 종전부터 있던 줄(repo 의 자체 제작 시험 픽스처 `test_data/*` 의 파일명 · DOC-COPY 구간)이고 이 회차가 더한 줄(주석 4줄 · 키 2줄)에는 없다 — 도구가 고친 파일의 본문 전체를 읽어서 잡힌다.

<!-- corpus-name-inflow v1 subjects=3 tree=0acdc1a28d192a6d B=6/6 P=8/1 S=0/0 -->
