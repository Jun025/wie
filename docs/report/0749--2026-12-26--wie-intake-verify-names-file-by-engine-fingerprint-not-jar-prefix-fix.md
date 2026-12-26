## [2026-12-26] 이용자가 실제로 올린 묶음에서도 지문으로 이름을 고른다 — 검수가 수거 도구의 칸 이름(`content_key`)을 읽는다 (wie-intake-verify-names-file-by-engine-fingerprint-not-jar-prefix-fix)

**무엇을**: PR #771 검수(반려 · F1, 권고 F3 · F4 · F6)가 찾은 것을 같은 브랜치에서 고쳤다. ⑴ `intake-verify.mjs` 가 `meta.json` 의 지문을 `content_key` 칸에서 읽는다. ⑵ `make-bundle` 이 실제 묶음과 같은 칸 이름으로 쓴다. ⑶ `content-key.mjs` 를 불러 쓸 때 첫 인자가 파일이 아니어도 던지지 않는다. ⑷ `regression-diff.mjs intake` 의 용법에 경로는 절대 경로라고 적었다. ⑸ `0748` §6 의 틀린 문장 하나를 고쳤다.

**왜**: `0748` 의 규칙(묶음이 적은 지문을 엔진이 내는 이름으로 읽는다 · 어느 이름으로도 안 나오면 «재지 못했다»)은 시험이 만든 묶음에서만 돌았다. 도구는 `contentKey` 칸을 읽었고, 실제 수거 도구는 D1 행을 열 이름 그대로 써서 그 칸이 `content_key` 다. 그래서 실제 묶음은 지문이 없는 묶음의 길(`.zip` 먼저 · 다음 `.jar`)로 갔다. 시험과 `make-bundle` 이 둘 다 `contentKey` 로 써서 가려졌다.

**사용자 영향**: 지금 이용자 화면에는 변화가 없다(엔진 크레이트 · wasm 공개 API · 게임 파일 · `compat.json` 무접촉 · Rust 변경 0). 앞으로 날마다 도는 검수에서 달라지는 것은 둘이다. jar 안에 jar 를 하나 더 담은 게임을 `.jar` 로 올린 경우 종전에는 «아직 안 된다»로 판정됐는데 이제 브라우저가 연 그대로 `.jar` 로 읽는다. 묶음의 지문을 엔진이 어느 이름으로도 내지 않으면 판정을 내지 않는다(종전에는 판정과 지원 목록 행 초안까지 나왔다).

- 시작점은 PR head `6eb2e7f42`. 고친 파일은 `scripts/intake-verify.mjs` · `scripts/content-key.mjs` · `scripts/regression-diff.mjs`(머리말 두 줄) · `docs/report/0748`(§6 한 문장 · 유입 표식)이다. `AGENTS.md` 는 건드리지 않았다(849줄 그대로).
- F2(운영 잡의 사유 목록)와 F5 는 티켓의 지시대로 하지 않았다.

### 1. 칸 이름 대조(F1)

쓰는 쪽은 otterpebble `origin/main`(`5381975b7`)의 소스로 읽었다. `apps/featurephone/vault/intake.ts` 의 `handleIntakeRead` 가 행을 열 이름 그대로 돌려주고, `apps/featurephone/scripts/intake-pull.mjs` 가 그 행을 그대로 `meta.json` 에 쓴다.

| 수거 도구가 쓰는 칸 | `intake-verify.mjs` 가 읽는가 | 종전 | 지금 |
|---|---|---|---|
| `sha256` | 읽는다(디렉터리 이름과 함께 파일의 sha256 에 대조) | `sha256` | 그대로 |
| `content_key` | 읽는다(이름 고르기 · `key-mismatch`) | `contentKey` 만 읽었다 — 어긋남 | `contentKey`, 없으면 `content_key` |
| `platform` · `ext` · `bytes` · `title` · `first_day` · `seen` · `status` · `note_code` · `pin` · `stored` · `updated_at` | 읽지 않는다 | — | — |

- 어긋난 칸은 `content_key` 하나다. 도구가 `meta` 에서 읽는 칸은 위 둘뿐이다.
- 고친 곳은 `verifyBundle` 의 한 줄(`const claimedKey = meta.contentKey ?? meta.content_key`)과 그 값을 쓰는 세 자리다. `contentKey` 가 있으면 그것을 쓴다(옛 리허설 묶음).
- 같은 저장소의 다른 스크립트는 `meta.json` 을 읽지 않는다. 주간 감시(`regression-diff.mjs intake`)는 `compat.json` 행의 지문으로 링크하므로 이 어긋남과 무관하다.

### 2. 검수 F1 표의 세 묶음 — 전후

묶음은 커밋된 픽스처와 그 생성물로 스크래치에 만들었다. `meta.json` 은 위 열 13개를 수거 도구가 쓰는 꼴 그대로 적었다. 전은 `6eb2e7f42` 의 도구, 후는 이 트리의 도구이고 바이너리는 같다(Rust 변경 0). 옵션은 둘 다 `--play-secs 60 --long 60 --emulated-clock`.

| 묶음(sha256 앞 12자) | 전 | 후 |
|---|---|---|
| `text_j2me.zip` + 엔진이 내지 않는 지문(`f1a27ad98160`) | `playable` · `compat-row.json` 초안까지 씀 | `key-mismatch` · rc 2 · `verify.json` 없음 · 초안 없음 |
| `draw_j2me.jar` 의 내용에 jar 를 하나 더 담은 맨 jar · 행의 `ext` 는 `jar`(`fab77b3e451e`) | `not-yet [boot-fail]` · `.zip` 으로 읽음 · `JAR manifest not found` | `playable` · `.jar` 로 읽음 |
| `draw_j2me.zip`(jar 하나를 감싼 zip · `0977f47a536b`) | `playable` · `.zip` | `playable` · `.zip` |

- 둘째 묶음의 지문은 `wie_identify` 로 쟀다: `.jar` 이름으로 `jar:aa78…`(행에 적은 값), `.zip` 이름으로 `jar:734e…`.
- 실행의 rc 는 전 0 · 후 2(첫째 묶음이 «재지 못했다»).

### 3. selftest — 넷을 더했다(88 → 92)

수거 도구가 쓰는 행의 꼴(열 13개 · 그 이름 · 그 순서)을 `pulled()` 한 곳에 적고 그것으로 묶음을 만든다.

| 칸 | 보는 것 |
|---|---|
| 이름 고르기 | jar 를 담은 맨 jar(`ext` `jar`)는 `.jar` 로, jar 하나를 감싼 zip 은 `.zip` 으로 돈다 |
| `key-mismatch` | `content_key` 를 엔진이 어느 이름으로도 내지 않으면 판정 없음 · 실행 0 |
| 두 칸이 다 있을 때 | `contentKey` 가 지문이다 |
| `make-bundle` | `meta.json` 의 칸이 `sha256,content_key,platform,ext,bytes,title` 이고 전부 행의 칸이다. 그 묶음은 파일이 가졌던 이름(`.jar`)으로 돈다 |

- `contentKey` 꼴의 옛 묶음을 읽는 칸은 `0748` 이 더한 것이 그대로 남아 있다(이 꼴을 못 읽게 하면 다섯 칸이 red — 아래 표).
- `content-key.mjs --selftest` 에 한 칸: 첫 인자가 파일이 아닌 채로(`node --input-type=module -e "await import(…)" write`) 불러도 로드되고 `write` 는 실행되지 않는다.

**넣어 본 개악 — 전부 red**

| 개악 | 결과 |
|---|---|
| `content_key` 를 읽지 않는다(Contract 1 을 뺀다) | `intake-verify` 89/92 |
| 두 칸이 다 있을 때 `content_key` 를 먼저 쓴다 | 91/92 |
| `make-bundle` 이 다시 `contentKey` 로 쓴다 | 91/92 |
| `contentKey` 를 읽지 않는다(옛 묶음) | 87/92 |
| `content-key.mjs` 의 감싼 자리를 종전 한 줄로 되돌린다 | `content-key --selftest` rc 1(`ENOENT … lstat …/write`) |

### 4. 나머지

- **`make-bundle`(Contract 3)**: `meta.json` 을 `{ sha256, content_key, platform, ext, bytes, title }` 로 쓴다. 종전은 `contentKey` · `size` 였다. `ext` 는 넣은 파일의 확장자다(행의 `ext` 처럼 점 없이).
- **F4**: `content-key.mjs` 의 `MAIN` 을 `player-data.mjs` 의 `isMain` 처럼 `try` 로 감쌌다. 같은 꼴의 보호 없는 줄이 다른 스크립트 일곱에 더 있다(`intake-verify` · `playability-census` · `report-repro` · `play-step` · `key-replay-stability` · `fpperf-sheet` · `perf-watch`). 티켓이 이름 붙인 것은 `content-key.mjs` 하나라 나머지는 건드리지 않았다 — 저장소 안의 호출자는 걸리지 않는다.
- **F6**: `regression-diff.mjs intake` 의 머리말에 세 경로는 절대 경로라고 적었다(`wie_identify` 를 저장소 뿌리에서 실행하므로 상대 경로는 rc 1). 코드는 그대로다.
- **F3**: `0748` §6 의 «`meta-contentkey-differs` 로 고를 수 있다»를 고쳤다. 그 표시는 `contentKey` 칸을 볼 때만 붙어서 실제 묶음에는 없다. 종전 도구가 판정한 실제 묶음 가운데 다시 돌려야 하는 것은 `verify.json` 의 `identity.contentKey` 가 `meta.json` 의 `content_key` 와 다른 묶음이다. §2 의 전 판정으로 확인했다: 첫째 · 둘째 묶음은 다르고 셋째는 같다. 그런 묶음은 `--force` 로 다시 돌린다.

### 5. 게이트 · 남긴 한계

- 게이트(이 트리 · Rust 변경 0 · 한 줄마다 빌드 슬롯 임대 하나): `cargo fmt --all -- --check` rc 0 · `cargo clippy --all -- -D warnings` rc 0 · wasm clippy 두 줄 rc 0 · `cargo +beta clippy --all -- -D warnings` rc 0(beta 1.102.0-beta.2) · `RUST_MIN_STACK=4194304 cargo test --all` rc 0(테스트 바이너리 89 · passed 1208 · failed 0 · ignored 1).
- selftest(다섯을 함께 돌렸다): `intake-verify` 92/92 · `regression-diff` 77/77 · `report-repro` 79/79 · `content-key --selftest` rc 0(픽스처 12 — 생성 jar 둘이 있는 트리) · `regression-census.sh selftest` 29/29.
- 웹 표면: `node scripts/check-engine-contract.mjs` 146 pass · `npm run audit` PASSED. 브라우저 왕복(`contract-roundtrip.mjs`)은 돌리지 않았다 — wasm 과 화면이 바뀌지 않았다.
- 엔진 러너 줄은 돌리지 않았다 — 엔진 코드를 건드리지 않았다. §2 가 같은 바이너리로 픽스처 셋을 돌렸다.
- 실제 이용자 묶음으로는 돌리지 않았다(티켓의 경계). 이 Mac 에는 intake 대기 줄(`~/.local/share/fp-intake`)이 아직 없다. `content_key` 꼴은 otterpebble 소스의 열 목록대로 만든 것이다.
- 행의 `ext` 는 읽지 않는다. 이름은 `0748` 의 규칙대로 지문으로만 고른다.
- 이용자 화면이 바뀌지 않으므로 `docs/player-updates/` 항목은 없다. 후속 제안 0.

### 6. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 8파일의 본문 전체): BOUNDED 43회 / 19쌍 · PREFIX-EMBEDDED 0회 / 0쌍 · SUFFIX-ATTACHED 0회 / 0쌍.

- 이 회차가 더한 줄에 걸린 이름은 커밋된 픽스처와 그 생성물의 이름 둘(`draw_j2me` · `text_j2me`)이고 전부 이 파일 안이다(§2 의 표 · 이 줄). 스크립트 셋과 `0748` 에 더한 줄에는 걸린 이름이 없다.
- 나머지는 `0748` 회차가 센 것이다(그 파일 §7).
- 이 회차가 만든 묶음은 sha256 앞 12자로만 적었다.

<!-- corpus-name-inflow v1 subjects=8 tree=36bce9525fdd43e0 B=43/19 P=0/0 S=0/0 -->
