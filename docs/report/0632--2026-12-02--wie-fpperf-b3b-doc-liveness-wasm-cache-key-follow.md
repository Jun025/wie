## [2026-12-02] fpperf B3b — 주간 `doc-liveness.yml` 의 cargo 캐시 키를 `-fp-` 로 맞춘다 · wasm 빌드를 부르는 곳은 셋이 아니라 넷이다 (wie-fpperf-b3b-doc-liveness-wasm-cache-key-follow)

**무엇을**: `.github/workflows/doc-liveness.yml` 의 cargo 캐시 키를 `-publish-wasm-` → `-publish-wasm-fp-` 로 바꾸고(키 · restore-keys 두 줄), 그 위 주석의 「identical wasm32 release build」를 지금 사실(`--profile featurephone`)로 고쳤다. 0617 §6 의 「부르는 곳은 셋」을 넷으로 정정했다. 빌드 스크립트 · Cargo 프로필 · 다른 워크플로는 건드리지 않았다.

**왜**: 0617(PR 649)이 배포 wasm 을 `[profile.featurephone]` 으로 옮기면서 `scripts/build-wasm.sh` 를 부르는 세 워크플로의 캐시 키 이름을 바꿨다. 키가 `Cargo.lock` 해시뿐이고 `actions/cache` 는 키가 정확히 맞으면 다시 저장하지 않으므로, 종전 이름이면 새 프로필의 `target/…/featurephone/` 이 캐시에 들어가지 않는다. 네 번째 호출처인 주간 잡(`npm run build:wasm` = 같은 스크립트)이 그때 빠졌다 — 게이트② 검수가 찾았다(문제 1 · minor).

**사용자 영향**: 없다. 이용자가 받는 산출물 · 엔진 동작은 그대로다. 주간 · 비차단 잡이 발행 · `contract` 와 같은 이름의 캐시를 다시 나눠 쓴다. 줄어드는 빌드 시간은 재지 않았고, 지금 캐시 저장소 상태에서는 종전 이름으로도 다음 실행이 콜드 한 번으로 끝났을 것이다(§2).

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

### 2. 기전은 맞고, 지금 상태에서 얻는 것은 작다

주간 schedule 실행의 캐시 스텝 로그(`gh run view <id> --log`):

| 실행 | 날짜 | 캐시 스텝 |
|---|---|---|
| 40139650545 | 10-24 | `Cache hit for: Linux-publish-wasm-7e33fb60…` → 끝에 `Cache hit occurred on the primary key …, not saving cache` |
| 41253401462 | 10-31 | `Cache hit for: Linux-publish-wasm-6ccac33d…` → 같은 「not saving」 |
| 46211800225 | 11-29 | `Cache not found for input keys: Linux-publish-wasm-a07668b1…, Linux-publish-wasm-` → 끝에 `Cache saved with key: …` |

- **기전(정확 적중이면 다시 저장하지 않는다)은 주간 잡에서도 그대로다** — 10-24 · 10-31 두 실행.
- **그러나 「매주 콜드」는 종전 이름의 캐시가 `main` 에 남아 있을 때만 성립하고, 지금은 남아 있지 않다.** `gh cache list`(2026-12-02): 전부 12건 · 합 10,936 MB(GitHub 상한 10 GB 를 넘겨 오래된 것부터 밀려난다) · `-fp-` 없는 `publish-wasm` 0건 · `Linux-publish-wasm-fp-` 는 PR 범위 2건뿐(`main` 범위 0건) · `Linux-web-wasm-fp-` 는 `main` 범위 1건. 11-29 실행이 저장한 `…a07668b1…` 도 목록에 없다. 따라서 키를 안 바꿨어도 다음 주간 실행(12-05)은 «빗나감 → 콜드 한 번 → `featurephone` 디렉터리를 담아 저장»이었을 것이다.
- 이 변경으로 실제 달라지는 것: ⑴주석이 사실과 맞는다 ⑵네 호출처의 키 규칙이 하나다 ⑶주간 잡이 `main` 범위의 `-publish-wasm-fp-` 캐시(발행 잡이 저장한 것)를 받을 수 있고, 없으면 자기가 그 이름으로 저장한다. ⑶이 몇 초를 줄이는지는 재지 않았다 — PR 649 는 12-01 에 착지했고(`d70326805`) 그 뒤의 schedule 실행이 아직 없다(다음 12-05).
- 이 PR 의 `pull_request` 자가 시험(run 46772805242)은 캐시 스텝이 1초에 끝났다 — PR 은 `main` 범위와 자기 범위만 읽고 둘 다 그 이름이 없으니 빗나감이다. 로그의 줄은 PR 에 적는다.
- 덤으로 본 것(이 회차 범위 밖 · 파지 않았다): schedule 실행 목록에 11-07 · 11-14 · 11-21 이 없다(10-31 다음이 11-29).

### 3. 게이트

- 네 게이트(`build-slot run` 경유): `cargo fmt --all -- --check` rc=0 · `cargo clippy --all -- -D warnings` rc=0(경고 0) · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` rc=0(경고 0) · `RUST_MIN_STACK=4194304 cargo test --all` rc=0(74 묶음 · 1,086 통과 · 실패 0). `cargo +beta clippy --all -- -D warnings` rc=0.
- 이 diff 는 워크플로 주석 · 키 이름과 문서 문장뿐이라 Rust 를 한 줄도 안 바꾼다. 게이트가 볼 변화는 없고, fmt · clippy 만으로도 판정은 같다. 그래도 넷을 다 돌렸다(`AGENTS.md` — 문서만 고쳐도 넷 다).
- `node scripts/check-doc-liveness-parity.mjs` OK(26줄 — DOC-COPY 구간은 안 건드렸다) · `node scripts/check-docs-report-serial.mjs` OK(0632) · `npm run audit` AUDIT PASSED · 워크플로 YAML 파싱 OK.

### 4. 한계

- `actionlint` 가 이 파일에서 내는 경고 1건(`SC2034` · `N appears unused` · DOC-COPY 구간)은 `origin/main` 에도 있는 것이고 이 회차의 줄이 아니다. 고치지 않았다(그 구간은 `AGENTS.md` 의 문서 줄을 그대로 베낀 것이라 한쪽만 고치면 parity 가 red 다).
- 0617 의 본문을 고쳤으므로 그 문서 끝의 유입 표식이 낡는다(`check-inflow-marker` STALE · 권고 스텝). 이 브랜치의 표식으로 갈아 끼웠고 0617 §6 의 정정 문장에 그 사실을 적었다 — 0617 이 자기 13파일에 대해 적은 «유입 0건» 문장은 그대로 옳다.
- worklog · player-updates 없음: 후속 제안 0건이고 판이 도는 방식을 바꾸지 않는다.
- 게임 파일명 유입(`node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더하거나 고친 3파일): 유입 6건(BOUNDED) · 판단 필요 0건(SUFFIX-ATTACHED). 6건은 전부 `doc-liveness.yml` 에 종전부터 있던 줄(repo 의 자체 제작 시험 픽스처 `test_data/*` 의 파일명 · DOC-COPY 구간)이고 이 회차가 더한 줄(주석 4줄 · 키 2줄)에는 없다 — 도구가 고친 파일의 본문 전체를 읽어서 잡힌다.

<!-- corpus-name-inflow v1 subjects=3 tree=dadae76d4b489fd6 B=6/6 P=8/1 S=0/0 -->
