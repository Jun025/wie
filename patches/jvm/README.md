# jvm 0.7.1 — wie patch

Vendored copy of crates.io [`jvm` 0.7.1](https://crates.io/crates/jvm/0.7.1)
(dlunch/RustJava @ `1a4c9e0a`, path `jvm`, per the tarball's `.cargo_vcs_info.json`; the source here
is the published tarball, the one `Cargo.lock` pinned before this patch). Applied by the workspace
root's `[patch.crates-io]` and listed in its `members`, so `cargo test --all` / clippy / fmt cover it.
`LICENSE` is that repository's MIT notice at that commit — the tarball ships none.

**The change** — one: a running frame's GC root list no longer keeps the same object many times.

`jvm` roots a reference by pushing it onto the current frame's `local_variables`, and empties the
list only when the frame returns. Seven places push — `instantiate_class`, `instantiate_array`,
`get_resolved_static_field`, `get_resolved_field`, `load_array`, `shallow_clone`,
`pop_frame_with_result` — one entry for every reference a method reads, creates or is handed back,
and none looked at what was already there. In a method that never returns (a game's main loop) the
list grew for as long as the game ran: 804,568 entries for 57 objects after 20 seconds of one SKT
title, 45.9 MiB peak against 18.2 idle, and every collection walks the whole list
(`docs/report/0667` §1). 32 of the 64 SKT and J2ME titles that ran grew this way, the worst three
to 267–386 MiB in 40 seconds (§2).

All seven now call `StackFrame::root` (`src/thread.rs`). When the list has filled its buffer and
holds at least 64 entries, `root` drops the repeats before the buffer would grow: the first entry of
each object stays where it is, so `local_variables[0]` is still the receiver `find_calling_class`
reads. A pass is paid for by the pushes that filled the buffer — at most two `identity()` calls per
root, however many objects the frame holds — and a list shorter than 64 is never looked at, which
is every frame that roots a handful of references and returns. Two tests in `src/thread.rs` hold
both halves: the list stops at the objects it holds with the receiver first, and the calls per root
stay under two for 62 to 320 objects (they go red on a linear search, on a pass that leaves no
room behind it, on keeping the last entry instead of the first, and on no pass at all).
`tests/root_call_sites.rs` holds the seven themselves, by reading `src/`: outside `thread.rs` the
list is taken directly only where it is emptied or first filled, and `jvm.rs` calls `root` seven
times. It goes red when one site is put back, and when a new release adds an eighth.

Dropping the repeats at each collection instead — one place, `Jvm::collect_garbage` — was measured
first and is not what this is: between two collections the list was back at 106,299 entries, the
collection took 3.7 times as long as at the start and the peak was 23.2 MiB (§3).

**What it does not fix.** Only repeats go. A frame that roots a different object every time — a
sound thread whose `run()` takes a new player and its byte array for each sound — still grows by
those objects until it returns. That needs the interpreter to root its real operand stack and
locals instead of an append-only list, which is a redesign of `jvm-bytecode`'s frame, not a patch.

**Carried along, not behaviour**:
- `src/monitor.rs`'s `#[cfg(test)]` module (four tests) and the tarball's `tests/` are not here.
  Both need `tokio` with `macros` — as a workspace member that dev-dependency would put
  `tokio-macros` in `Cargo.lock` — and `tests/` also needs `test-utils`, a RustJava workspace crate
  that was never published (the tarball's own manifest already drops it).
- One `#![allow(clippy::double_must_use)]` in `src/lib.rs` — the tarball's own clippy finding. A
  registry crate is never linted (cargo caps dependency lints); a member is, with `-D warnings`.
- `pub const WIE_PATCH` in `src/lib.rs` — the guard below.

Diff against the tarball: `diff -r ~/.cargo/registry/src/*/jvm-0.7.1/src patches/jvm/src`.

**The guard.** A `[patch.crates-io]` entry is used only while its version satisfies the dependents'
requirement, and the workspace pins `jvm` exactly (`=0.7.1`, root `Cargo.toml`). So the day the pin
moves, cargo builds the registry crate — green, without this change, and without its
`patch ... was not used` warning while this directory is a workspace member (measured on
`patches/arm32_cpu`, whose README has the details). `wie-jvm-support/src/lib.rs` names
`jvm::WIE_PATCH`, which only this copy exports, so that fallback is a compile error instead. When it
fires: re-vendor the new release here and re-apply the change (`StackFrame::root` with its constant
and its two tests, the seven call sites, the `allow`, the marker), or drop the patch as below.
`tests/` is not part of the tarball's `src/` and stays; a red there after re-applying is a site missed.

**Drop the patch** when a released `jvm` keeps a never-returning frame's root list at the size of
what the frame holds — delete this directory, its `members` entry, the `[patch.crates-io]` line and
the `WIE_PATCH` line in `wie-jvm-support`. 0.7.1 (2026-12-02) does not. Offering the change
upstream is not this repo's to push.
