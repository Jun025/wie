## [2026-12-02] Rust CI 의 `target` 캐시를 PR 에서는 복원만 한다 — 저장은 main push 에서만 (wie-ci-rust-target-cache-restore-only-on-pr)

**무엇을** — `.github/workflows/rust.yml` 의 「Cache cargo build」 스텝(`actions/cache@v5` · 복원과 저장을 한 스텝이 다 한다)을 둘로 나눴다.

- 복원: `actions/cache/restore@v5` · `id: target-cache` · `path` · `key` · `restore-keys` · `if` 는 그대로다.
- 저장: 잡의 마지막 스텝 `actions/cache/save@v5` · `if: env.FULL == 'true' && github.event_name == 'push' && steps.target-cache.outputs.cache-hit != 'true'`. `on.push` 는 `main` 뿐이라 저장은 main 범위에만 생긴다.

`~/.cargo` 캐시 스텝(「Cache cargo」 · 건당 97 MiB 안팎)과 `-fp-` 캐시 · 다른 워크플로는 손대지 않았다.

**왜** — 이 캐시는 한 건이 2,981 ~ 4,925 MiB 이고 저장소 상한은 10 GB 다. PR 이 자기 범위(`refs/pull/N/merge`)에 한 건을 저장할 때마다 main 범위의 캐시가 밀려났다. 12-01 22:53Z 에 PR 범위 저장 한 건 뒤로 main 의 `stable-build-target` · `cargo` · `publish-wasm-fp` 가 차례로 빗나갔고, 14시간 동안 PR 범위 저장 9건이 하한 26.8 GiB 를 썼다. PR 범위 캐시는 그 PR 만 읽을 수 있어서, 머지된 뒤에는 자리만 차지한다(조사 시점에 머지된 PR 하나의 범위가 저장소의 48.5 % 였다). 측정 전체는 조사 회차의 회신(`wie-ci-main-scope-wasm-fp-cache-absent-publish-and-contract-run-cold` §2 · §3)에 있다.

**사용자 영향** — 없다(CI 배선만 바꿨다).

### 1. 바뀌는 동작

| 실행 | 종전 | 이제 |
|---|---|---|
| PR(ubuntu/stable 다리) | main 범위 또는 자기 범위에서 복원 · 정확 적중이 아니면 자기 범위에 저장 | main 범위에서 복원 · 저장 안 함 |
| main push | 복원 · 정확 적중이 아니면 저장 | 같다(저장이 post 스텝에서 마지막 스텝으로 옮겨졌을 뿐이다) |
| 주간 schedule · 손 dispatch(여섯 다리) | 복원 · 정확 적중이 아니면 저장 | 복원만 |

- 게이트 스텝(`cargo fmt` · `clippy` 둘 · `cargo test --all`)과 `FULL` · `runs-on` · 트리거 · 잡 이름은 그대로다. required check 이름 셋(`rust_ci (ubuntu-latest, stable)` · `rust_ci (macos-latest, stable)` · `rust_ci (windows-latest, stable)`)이 보고되는 조건은 바뀌지 않는다.
- 저장 스텝은 앞 스텝이 실패하면 돌지 않는다(`if` 에 상태 함수가 없으면 `success()` 가 붙는다). 종전의 post 스텝도 잡이 성공했을 때만 저장했다.

### 2. 치르는 값

- `Cargo.lock` 을 바꾸는 PR 은 push 마다 main 의 옛 lock 캐시에서 접두 복원해 바뀐 의존을 다시 짓는다. 종전에는 둘째 push 부터 자기 범위에서 정확 적중했다.
- 주간 · 손 dispatch 의 macOS · Windows · beta 다리는 이제 캐시를 저장하지 않는다. main push 는 ubuntu/stable 만 일하므로 `macOS-*` · `Windows-*` · `*-beta-*` 키는 다시 생기지 않고, 그 다리들은 매번 콜드로 짓는다. 티켓이 지정한 조건(`event_name == 'push'`)의 결과다. 여섯 다리가 3 ~ 5 GB 씩 저장하면 그것만으로 상한을 넘으므로 저장을 남기는 쪽이 이 PR 의 목적과 어긋난다. 주간 실행이 얼마나 길어지는지는 재지 않았다.

### 3. 검증

- 로컬: 게이트 4종과 beta clippy. 결과는 PR 본문과 회신에 인용한다.
- 이 PR 의 Rust CI 실행 로그에 `Cache saved with key` 줄이 없고 저장 스텝이 `skipped` 인지는 PR 이 열린 뒤에만 볼 수 있어, PR 본문과 회신에 적는다.
- 착지 뒤 main push 에서 저장 스텝이 도는지는 이 회차 범위 밖이다. 확인 명령은 회신에 적는다.

<!-- corpus-name-inflow v1 subjects=3 tree=5c36a32483a0672f B=0/0 P=0/0 S=0/0 -->
