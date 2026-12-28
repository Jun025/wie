# arm32_cpu 0.1.2 — wie patch

Vendored copy of crates.io [`arm32_cpu` 0.1.2](https://crates.io/crates/arm32_cpu/0.1.2)
(dlunch/arm32_cpu @ `7488118a`, per the tarball's `.cargo_vcs_info.json`; the source here is the
published tarball, the one `Cargo.lock` pinned before this patch). Applied by the workspace root's
`[patch.crates-io]` and listed in its `members`, so `cargo test --all` / clippy / fmt cover it.
`LICENSE` is the crate's MIT notice.

**The changes** — four, all about what one guest instruction costs; none moves a register or a byte.

1. `src/thumb.rs` `Instruction::decode` is one lookup in a 256-entry table on the top byte, instead
   of matching `INST_MATCH_ORDER`'s 21 rows in order (7.25 rows per instruction on average; that
   decode was 24.8–26.3% of the ARM run loop — `docs/report/0575` §2–§3). Every row but `Nop` masks
   only the top byte, and `Nop` is the single word `0xbf00`. The old walk stays as the test oracle
   `decode_linear`; `decode_table_matches_linear_match_for_every_word` compares the two on all
   65,536 Thumb words, so equal decode is proven exhaustively, not sampled.
2. `Cpu::step`, `execute_thumb` and `execute_arm` are `#[inline(always)]`. As a function of its own
   `step` set up a 336-byte frame and saved and restored twelve registers around every guest
   instruction; inside the caller's loop that is paid once per run (`docs/report/0634` §3).
3. `src/reg.rs` `slot()`: r0–r7, PC and CPSR are read and written at their own index instead of
   through `REG_MAP[bank][reg]` — those columns are the same in every row.
   `the_slot_of_every_register_is_the_table_s` holds `slot` to the table for all 6 × 18 entries.
   `tests/banked_registers.rs` holds the two `Index` impls that call it — what an instruction's
   `self.reg[r]` goes through — in the five modes with a bank of their own; wie's guests run in
   System mode, where a `slot(0, idx)` there passes every other test.
4. `src/fast.rs` (new) `Cpu::run_thumb`: a run of Thumb instructions in one loop, for a caller that
   would otherwise call `step` once for each. pc and cpsr stay in locals for the run, the
   instruction is dispatched once — on its top ten bits, which name its sub-operation — and the
   caller's stops (a budget, an end address, pc under 0x1000) are tested here. Every arm is
   `execute_thumb`'s arm for that sub-operation, calling the same helpers — except the flags of an
   addition or a subtraction, computed without the helpers' branches
   (`the_flags_of_add_and_sub_are_upstreams`). What has no arm (svc, undefined words, pc as a
   hi-register operand, ARM state, a bank other than user/system) is left to `step`, untouched.
   `run_thumb_is_step_for_every_word` holds one instruction through it to `step` on all 65,536
   words in six register states — registers and memory. It asks three things of memory beyond
   `Memory` (`ThumbMemory`: the stretch of code an instruction lies in, loads through a shared
   borrow, and whether an access failed), and `src/reg.rs` hands it the user/system bank whole
   (`user_bank`).
   Two things more are shared across a run (`docs/report/0764`). The code is read from a stretch
   of memory borrowed once (`ThumbMemory::code`) instead of looked up for every instruction: a
   load goes through a shared borrow and leaves it standing, a store ends it — the borrow checker
   holds that, a fetch from the old stretch after a store does not compile — and the next
   instruction starts from a stretch borrowed anew. And N, Z, C and V stay in locals of their own,
   folded into cpsr at the one way out of the loop. `a_run_of_many_is_as_many_steps` holds runs of
   several instructions to `step` (random code in registers that point into it, so stores rewrite
   the code ahead), and `the_flags_are_in_cpsr_at_every_way_out` every stop behind an instruction
   that set the flags.
   Nothing is cached: the word is read where it lies and dispatched every time, so rewritten code
   needs no invalidation and the change costs no memory.

Together: 8.3 → 5.7 ns per guest instruction on wie-core-arm's ruler routine with 1–3
(`interpreter_cost_per_instruction`; 2 alone 6.4, 3 alone 7.4 — `docs/report/0634` §3), and
5.9 → 3.1 ns with 4. That is this Mac's native code: as the browser's wasm in V8 the same routine
reads 5.3 → 4.2 ns, and nearly half of that gain is the branch-free flags (4.7 → 4.2), which native
code does not show at all (`docs/report/0755` §2). The borrowed stretch and the flags in locals
read 3.8 → 2.7 ns on that routine in V8 and 0.72 of what an instruction cost before over stretches
of six reported titles' own code — natively 3.94 → 3.77 (`docs/report/0764` §2–§3; each pair is
of one day, and the days differ).

**Carried along, not behaviour**:
- The optional `serde-serialize` / `advanced_disasm` features and their `cfg` blocks are removed.
  Nothing here enables them, but as a workspace member their dependencies (`capstone` 0.6 with its
  C library, `serde-big-array` 0.3) would enter `Cargo.lock` — `cargo audit` scans them and
  `coverage.yml`'s `--all-features` would build them.
- One `#![allow(...)]` in `src/lib.rs` names the tarball's own clippy/rustc findings. A registry
  crate is never linted (cargo caps dependency lints); a member is, with `-D warnings`.
- The seven `set_bit` calls in `src/arm.rs` and `src/thumb.rs` are written
  `BitUtilExt::set_bit(x, ..)` instead of `x.set_bit(..)`. Rust 1.102 has an unstable
  `u32::set_bit` (feature `get_set_bit`, rust-lang/rust#147702), and rustc's
  `unstable_name_collisions` — 11 findings on beta, the Thumb call being a macro body used five
  times — says the dotted call goes to std's once that stabilizes. The qualified call names the
  trait's method on every toolchain. Not in the `allow` list above on purpose: that would quiet
  the lint and leave the calls to change meaning.
- `pub const WIE_PATCH` in `src/lib.rs` — the guard below.

Diff against the tarball: `diff -r ~/.cargo/registry/src/*/arm32_cpu-0.1.2/src patches/arm32_cpu/src`.

**The guard.** A `[patch.crates-io]` entry is used only while its version satisfies the dependents'
requirement (`wie-core-arm/Cargo.toml`: `^0.1.2`). If an upstream merge raises that to a version
this directory does not have, cargo builds the registry crate — green, and without the table. It
does not even print its `patch ... was not used` warning while this directory is a workspace member
(measured 2026-11-25 with the requirement at `^0.1.3`: `Adding arm32_cpu v0.1.3`, nothing else), and
`Cargo.lock` then holds two `arm32_cpu` entries, one of them still without a `source` line — so a
test reading the lockfile for that line would have to be written with care, and would only run where tests run. `wie-core-arm/src/engine/arm32_cpu.rs` names
`arm32_cpu::WIE_PATCH`, which only this copy exports, so that fallback is a compile error instead.
When it fires: re-vendor the new release here and re-apply the changes (the table and its oracle
test, the three `#[inline(always)]`, `slot` and its test, `src/fast.rs` with `user_bank` and the
two lines in `src/lib.rs`, the marker), or drop the patch as below.

**Drop the patch** when a released `arm32_cpu` decodes Thumb without the linear walk and costs no
more per instruction on the ruler above — delete this
directory, its `members` entry, the `[patch.crates-io]` line and the `WIE_PATCH` line in
`wie-core-arm`. Upstream 0.1.3 (2026-11-24) does not: it adds Thumb-2 `B.W` and still walks the
table. Moving to 0.1.3 is a behaviour change (a word that was `Undefined` now branches) and a
separate round from this one. Offering the change upstream is not this repo's to push.
