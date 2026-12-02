## [2026-12-02] wasm lint 게이트가 `wie_featurephone` 을 보지 않았다 — 게이트 줄을 하나 더하고 그 사이 쌓인 경고 한 줄을 고쳤다 (wie-wasm-clippy-gate-skips-wie-featurephone-and-main-is-red)

**무엇을** — 게이트 명령을 한 줄 더했다.

```
cargo clippy --target wasm32-unknown-unknown -p wie_featurephone -- -D warnings
```

- `.github/workflows/rust.yml` — 기존 wasm lint 스텝 바로 아래에 같은 `if` 로 한 스텝.
- `.github/workflows/doc-liveness.yml` — `DOC-COPY` 구간에 한 줄.
- `AGENTS.md` — 커밋 게이트 구간(`COMMIT-GATES`)에 한 줄. 위 두 파일과 글자 그대로 맞물려 있어(`wie_cli/tests/dod_ci_parity.rs` · `scripts/check-doc-liveness-parity.mjs`) 워크플로만 고치면 시험이 red 다.
- `wie_featurephone/src/screen.rs:115` — `out.chunks_exact_mut(4)` → `out.as_chunks_mut::<4>().0.iter_mut()`. 이 게이트가 green 으로 서려면 필요한 한 줄이다.

**왜** — 기존 줄 `cargo clippy --target wasm32-unknown-unknown -- -D warnings` 에는 `-p` 가 없어서 `default-members`(루트 패키지 `wie`)와 그것이 끌어오는 워크스페이스 크레이트만 검사한다. `wie_featurephone` 은 루트 패키지의 의존이 아니라서 이 줄로는 컴파일되지도 않는다. 네이티브 쪽 `cargo clippy --all` 은 이 크레이트를 고르기는 하지만 `#![cfg(target_arch = "wasm32")]` 때문에 빈 라이브러리를 본다. 결국 브라우저에 실리는 호스트 코드가 어느 lint 게이트에도 걸리지 않았고, 그 사이 clippy 1.99.0 의 `clippy::chunks_exact_to_as_chunks` 가 `screen.rs:115` 에 쌓여 있었다.

**사용자 영향** — 없다. `screen.rs` 의 변경은 같은 4바이트 묶음을 도는 다른 표기다(아래 2).

### 1. 전제 재측 (main `2479888bf` · clippy 0.1.99)

| 명령 | 결과 |
|---|---|
| `cargo clippy --target wasm32-unknown-unknown -- -D warnings` | rc=0 · `Checking wie_featurephone` 줄 없음 |
| 같은 명령 + `-p wie_featurephone` | rc=101 · `screen.rs:115:39` `chunks_exact_to_as_chunks` 1건 |

크레이트 전체가 wasm32 전용인 것은 `wie_featurephone` 하나다(`#![cfg(target_arch = "wasm32")]` 를 가진 `lib.rs` 는 이것뿐). `wie-web` 은 네이티브에서도 컴파일되는 크레이트이고 wasm32 에서만 사는 항목은 상수 단언 하나다 — 게이트에 넣지 않았다. 참고로 `-p wie-web` 을 wasm32 로 돌린 결과는 rc=0 이다.

### 2. 코드 한 줄이 같은 동작인 근거

- `chunks_exact_mut(4)` 와 `as_chunks_mut::<4>().0` 은 둘 다 앞에서부터 4바이트씩 끊고 남는 꼬리를 버린다. 여기서는 바깥 묶음이 `width * 4` 바이트라 꼬리가 없다.
- 루프 몸통(`pixel.copy_from_slice(&[r, g, b, 0xff])`)은 그대로다.
- 이 함수(`WebScreen::paint`)를 캔버스에서 읽어 단언하는 것이 `scripts/contract-roundtrip.mjs` 의 시나리오 C(검지 않은 픽셀 수)와 C-rgb(빨강 · 파랑 칸의 RGBA 값)다. 고친 소스로 wasm 을 다시 지어(`npm run build:wasm`) 돌렸다: `engine contract round-trip — 82/82 checks passed` · C `1152 non-black px after 2 frames` · C-rgb `rgba(255,0,0,255) at (68,4)` · `rgba(0,0,255,255) at (76,4)` (둘 다 기대값과 같다) · `check-engine-contract.mjs` rc=0.

### 3. 줄을 고치지 않고 더한 이유

기존 줄에 `-p wie -p wie_featurephone` 을 붙이는 형태도 같은 범위를 덮는다. 더하는 쪽을 골랐다.

- 기존 줄의 글자가 그대로라 `dod_ci_parity.rs` 의 개악 대조 앵커 둘(그 줄을 문자열로 들고 있다)을 건드리지 않는다.
- 루트 `Cargo.toml` 의 주석(「wasm lint 게이트는 `-p` 없는 … 이라 이 패키지를 기본 `cli` 피처로 짓는다」)이 계속 참이다.
- 기존 줄이 보던 범위와 피처 조합이 한 글자도 바뀌지 않는다.

치르는 값: 둘째 줄은 `wie_featurephone` 의 피처 조합으로 워크스페이스 크레이트를 한 번 더 검사한다. CI 에서 늘어난 시간은 PR 의 실행 기록에서 읽어 회신에 적는다. clippy 가 판올림될 때마다 이 크레이트도 새 lint 를 받는다 — 그것이 이 줄의 목적이다.

### 4. 개악 대조

| 형상 | 새 게이트 줄 | 기존 줄 |
|---|---|---|
| 고친 `screen.rs` | rc=0 | rc=0 |
| `screen.rs:115` 를 main 의 것으로 되돌림(커밋하지 않음) | rc=101 | rc=0 |
| 다시 고침(파일 sha 가 처음과 같다) | rc=0 | — |

둘째 행이 이 회차의 요지다: 같은 코드에서 기존 줄은 green 이고 새 줄만 red 다.

### 5. 착지하면 일어나는 일

`wie_featurephone/src/screen.rs` 는 `publish-artifact.yml` 의 `**/*.rs` 에 걸린다. 착지하면 엔진 아티팩트가 새로 지어져 릴리스되고 otterpebble 로 전파된다. 내보내는 표면(`docs/contracts/featurephone-engine-contract.json`)은 바뀌지 않는다.

<!-- corpus-name-inflow v1 subjects=5 tree=2cba3440a3a54c52 B=0/0 P=0/0 S=0/0 -->
