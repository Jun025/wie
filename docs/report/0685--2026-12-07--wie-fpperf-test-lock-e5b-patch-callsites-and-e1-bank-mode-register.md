## [2026-12-07] 벤더 패치 두 벌에 시험 하나씩 — `jvm` 의 뿌리 호출부 일곱 곳 · `arm32_cpu` 의 뱅크 레지스터 접근 (wie-fpperf-test-lock-e5b-patch-callsites-and-e1-bank-mode-register)

**무엇을**: 시험 파일 둘을 더했다. `patches/jvm/tests/root_call_sites.rs` 는 `jvm` 소스에서 프레임 뿌리 목록을 직접 건드리는 자리와 `StackFrame::root` 를 부르는 자리를 센다. `patches/arm32_cpu/tests/banked_registers.rs` 는 게스트 명령으로 모드를 바꾼 뒤 r8 ~ r14 를 쓰고 읽어, 그 모드의 레지스터에 닿았는지 본다. 두 패치의 README 에 그 시험을 가리키는 문장을 넣었다. 엔진 코드는 한 줄도 바꾸지 않았다.

**왜**: 두 패치 모두 «옮겨 얹는 자리» 를 보는 시험이 없었다. #694(0667)의 검수는 `jvm.rs` 의 `.root(` 일곱 곳을 전부 종전의 push 로 되돌려도 시험이 green 이라고 적었고, #666(0634)의 검수는 `reg.rs` 의 `Index` · `IndexMut` 가 `slot` 을 거치지 않게 바꿔도 green 이라고 적었다. 둘 다 major 였고 후속 없이 착지했다. 지금 코드는 옳다 — 위험은 핀이 움직여 패치를 다시 얹을 때다.

**사용자 영향**: 없다. 게임이 도는 방식은 그대로다.

### 1. 시험이 보는 것

- **`a_frame_s_root_list_grows_only_through_stack_frame_root`** — `patches/jvm/src/` 아래 `.rs` 전부를 읽는다(`thread.rs` 제외 · 공백을 지운 뒤 견준다 — rustfmt 가 호출 사슬을 줄마다 끊는다). ⑴ `.local_variables_mut()` 뒤에 오는 것이 `jvm.rs` 의 `.clear` 와 `.extend` 둘뿐이다 ⑵ `.root(` 는 `jvm.rs` 에 7번이다. 프레임 목록은 크레이트 밖에서 보이지 않아 실행으로는 볼 수 없으므로 소스를 읽는다. 시험이 `src/` 밖(`tests/`)에 있어 새 tarball 로 `src/` 를 갈아도 남는다.
- **`an_instruction_in_a_banked_mode_reads_and_writes_that_mode_s_registers`** — System 모드에서 시작해 다섯 명령을 돈다: `msr cpsr_c, r0`(대상 모드로) · `mov rN, r1` · `mov r2, rN` · `msr cpsr_c, r3`(System 으로) · `mov r4, rN`. 대상 모드 다섯(FIQ · IRQ · Supervisor · Abort · Undefined) × rN 일곱(r8 ~ r14) = 35 조합이고, 뱅크마다 다른 값으로 채워 둔 뒤 CPU 상태 전체를 기대값과 견준다. 그 모드에 자기 것이 있는 레지스터(FIQ 의 r8 ~ r12 · 모든 예외 모드의 SP · LR)는 돌아온 뒤 `r4` 가 쓰기 전 값이어야 한다.

### 2. 개악하면 red 인가

제품 파일에 개악을 넣고 돌린 뒤 되돌렸다(커밋하지 않았다). «종전 시험» 칸은 같은 실행에서 이번 시험 말고 나머지가 어땠는지다 — 전부 green 이면 그 개악은 이번 시험 전에는 잡히지 않았다.

`cargo test -p jvm`:

| 개악(`patches/jvm/src`) | 새 시험 | 종전 시험(2건) |
|---|---|---|
| `jvm.rs` 의 `.root(` 한 곳을 `.local_variables_mut().push(` 로 — 일곱 곳을 하나씩, 7회 | 7회 모두 red | green |
| 일곱 곳 전부 | red | green |
| `jvm/resolution.rs` 에 push 하는 여덟째 자리를 더함 | red | green |

`RUST_MIN_STACK=4194304 cargo test --no-fail-fast -p arm32_cpu -p wie-core-arm --lib --tests`:

| 개악(`patches/arm32_cpu/src`) | 새 시험 | 종전 시험(57 + 199건) |
|---|---|---|
| `reg.rs` `Index`(읽기)가 `slot` 을 안 거침 | red | green |
| `reg.rs` `IndexMut`(쓰기)가 `slot` 을 안 거침 | red | green |
| 위 둘 다 | red | green |
| 둘 다 `slot(0, idx)` | red | green |
| `arm.rs` MSR 의 `update_bank()` 삭제(모드를 바꿔도 뱅크가 그대로) | red | green |
| `reg.rs` `update_bank` 본문 삭제(`cargo test -p arm32_cpu` 만 돌림) | red | 단위 32건 green · 나머지는 돌지 않음 |

### 3. 드러난 결함 · 남는 것

- 시험이 드러낸 제품 결함은 없다. 두 시험 모두 고치지 않은 트리에서 green 이다.
- **예외 복귀의 뱅크 전환 두 자리는 여전히 아무 시험도 보지 않는다.** `arm.rs` 의 `movs pc, lr` 꼴(S 비트 + PC)과 `ldm … ^` + PC 에서 `update_bank()` 를 각각 지워도 위 명령이 전부 green 이다(새 시험 포함 6 묶음). 패치가 얹는 자리가 아니라 upstream 코드이고, wie 의 게스트는 System 모드를 떠나지 않아 제품에서 타지 않는 길이다. 시험을 더하지 않았다.
- `jvm` 시험은 소스를 읽는다. `local_variables_mut()` 를 다른 이름의 접근자로 감싸 push 하는 식의 우회는 보지 못한다 — upstream 이 그런 접근자를 더하면 여덟째 자리가 이 시험 밖에서 생긴다. `jvm-bytecode` 같은 다른 크레이트가 공개 접근자로 직접 push 하는 것도 범위 밖이다(지금 wie 트리 안에는 0곳).
- `patches/jvm/Cargo.toml` 머리 주석은 여전히 버린 갈래(`Jvm::collect_garbage`)를 적고 있다(#694 검수의 minor). `Cargo.toml` 은 주석만 고쳐도 릴리스 경로에 걸려 이번에 손대지 않았다.
- 핀을 올려 `src/` 를 새 tarball 로 갈면 `jvm` 시험이 red 가 되는 것이 정상이다 — 일곱 곳을 다시 얹으면 green 으로 돌아오고, 그래도 red 면 자리 수가 달라진 것이다(시험의 주석과 README 가 다음 걸음을 적는다).
