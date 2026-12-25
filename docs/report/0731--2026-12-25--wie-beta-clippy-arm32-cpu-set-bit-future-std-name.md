## [2026-12-25] beta clippy red 해소 — `arm32_cpu` 의 `set_bit` 호출 일곱 곳을 트레이트 이름으로 (wie-beta-clippy-arm32-cpu-set-bit-future-std-name)

**무엇을**: `patches/arm32_cpu/src/arm.rs`(6곳) · `thumb.rs`(1곳)의 `x.set_bit(off, len, val)` 를 `BitUtilExt::set_bit(x, off, len, val)` 로 적었다. `patches/arm32_cpu/README.md` «Carried along» 에 한 항을 더했다. `#[allow]` 는 쓰지 않았다.

**왜**: beta `1.102.0-beta.2`(2026-12-23)의 std 에 불안정 메서드 `u32::set_bit`(feature `get_set_bit` · rust-lang/rust#147702)가 들어왔다. rustc 의 `unstable_name_collisions` 가 `a method with this name may be added to the standard library in the future` 로 그 점 호출을 물어, `origin/main` `82d5ec54b` 에서 `cargo +beta clippy --all -- -D warnings` 가 rc=101 이었다(11건 — Thumb 의 한 곳이 매크로 본문이라 다섯 번 펼쳐진다). stable `1.99.0` 은 green 이다. PR 의 beta 다리는 빈 통과라(2026-11-07 · `docs/report/0553`) PR 검사에는 보이지 않고, 토요일 주간 실행이 red 가 될 자리였다. `allow` 로 끄면 경고만 사라지고 std 쪽이 안정화되는 날 점 호출의 뜻이 바뀐다 — 그래서 호출 꼴을 고쳤다.

**사용자 영향**: 없다. 동작 변경 0 — `BitUtilExt` 의 구현은 `u32` 하나이고(`util.rs:39`) `self` 를 값으로 받으므로, 점 호출과 트레이트 이름 호출은 같은 함수에 같은 인자를 넘긴다.

- 시작점 `origin/main` `82d5ec54b`. 고친 파일은 `patches/arm32_cpu` 의 셋뿐이다. `Cargo.toml` · CI 설정 · 툴체인 고정값은 만지지 않았다.
- 두 회차에 걸쳤다. 첫 회차가 수정과 beta 재현 · 재측을 했고 계획 재부팅으로 멈췄다(WIP `a97139fbe`). 둘째 회차가 게이트 전부를 다시 돌리고 이 기록을 썼다.

### 재현 (`origin/main` `82d5ec54b` · 첫 회차 실측)

```
$ cargo +beta clippy --all -- -D warnings        # rc=101
error: could not compile `arm32_cpu` (lib) due to 11 previous errors
```

충돌 상대가 std 의 `u32::set_bit` 임은 `rustc +beta` 로 `5u32.set_bit(1, true)` 를 컴파일해 `E0658`(불안정 기능 `get_set_bit`)로 확인했다. 같은 트레이트의 다른 메서드(`get_bit` 등)는 점 호출 그대로 두었고, 그 상태로 beta 가 rc=0 이다.

### 같은 종류의 다른 자리

없다. 수정 뒤 `cargo +beta clippy --all -- -D warnings` 가 워크스페이스 전체를 끝까지 돌아 rc=0 이고, 그 로그에 `may be added to the standard library` 가 0건이다. `.rs` 전체에서 `.set_bit(` 점 호출도 0건이다(`target/` 제외).

### 게이트 (로컬 · 수정 뒤 · 둘째 회차)

| 게이트 | rc |
|---|---|
| `cargo fmt --all -- --check` | 0 |
| `cargo +beta clippy --all -- -D warnings` (`1.102.0-beta.2`) | 0 |
| `cargo clippy --all -- -D warnings` (stable `1.99.0`) | 0 |
| `cargo clippy --target wasm32-unknown-unknown -- -D warnings` | 0 |
| `cargo clippy --target wasm32-unknown-unknown -p wie_featurephone -- -D warnings` | 0 |
| `RUST_MIN_STACK=4194304 cargo test --all` | 0 (87 스위트 · 1196 passed · 0 failed · 1 ignored) |

고친 곳이 ARM 인터프리터라 `wie_validate` 러너도 돌렸다. 기본값(네이티브 AOT)과 제품이 싣는 `WIE_AOT=off`(인터프리터만) 양쪽에서 여섯 줄 전부 `PASS` · rc=0 이다(load1 160 안팎).

| 픽스처 | 기본(AOT) | `WIE_AOT=off` |
|---|---|---|
| `draw_j2me.jar` | PASS · paints 1 | PASS · paints 1 |
| `helloworld_ktf.zip` | PASS | PASS |
| `helloworld_lgt.zip` | PASS | PASS |
| `keydraw_ktf.zip` (`--inject --expect-last-frame`) | PASS · 키 27 · paints 64 · content true | PASS · 키 27 · paints 79 · content true |
| `keydraw_lgt.zip` (같은 인자) | PASS · 키 27 · paints 55 · content true | PASS · 키 27 · paints 55 · content true |
| `text_j2me.jar` (`--timeout 5`) | PASS · paints 1 | PASS · paints 1 |

### 남는 것

- 이 맥의 stable 은 `rustc 1.99.0` 이다. 로컬 stable green 은 CI 의 ubuntu/stable 다리를 그대로 예측하지 못한다 — 그 다리는 PR 검사에서 읽는다.
- PR 의 green 은 beta 를 덮지 않는다(beta 다리는 빈 통과). 착지 전까지 beta 의 근거는 위 로컬 실행뿐이다.
- beta cargo 는 `wie_cli` 매니페스트에 `unused dependency` 경고 6건을 낸다(`fast_image_resize` · `hqx` · `midir` · `rodio` · `softbuffer` · `winit`). cargo 매니페스트 경고라 `-- -D warnings` 에 걸리지 않고 rc 는 0 이다. 0558 · 0592 가 이미 적은 것이고 이 회차는 손대지 않았다.
- upstream 의 `arm32_cpu` 0.1.2 는 점 호출 그대로다. 이 일곱 줄은 `patches/arm32_cpu/README.md` 의 «Carried along» 에 올라 있어 tarball 을 다시 들일 때 같이 옮긴다.

### 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 고친 4파일의 본문 전체): BOUNDED 6회 / 6쌍 · SUFFIX-ATTACHED 0회 / 0쌍. 6회는 전부 이 기록의 러너 표에 적은 픽스처 여섯 개의 이름이다 — repo 에 커밋된 `test_data/` 의 생성 픽스처이고 `AGENTS.md` 의 러너 절이 같은 이름을 싣고 있다. 게임 이름은 새로 쓰지 않았다.

<!-- corpus-name-inflow v1 subjects=4 tree=82bed5677d20138d B=6/6 P=0/0 S=0/0 -->
