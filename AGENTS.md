# AGENTS.md

## Goal

Keep the wie emulator engine correct and shippable on two hosts at once: the native `wie_cli`
desktop host, and the `wie_featurephone` browser host that otterpebble's featurephone shell consumes as a
prebuilt WASM artifact. Most constraints below exist because those hosts share one workspace — a
change that is fine natively can break the wasm build, the published artifact, or the consumer
that boots it. Your task ends with an **open PR**, not a merge.

## Constraints

Violating one means the task failed. Each exists because something broke without it — do not
remove, weaken, or "simplify" any without a ticket saying so, and treat a refactor that trips one
as wrong until proven otherwise. **This table is the do-not-cut list.** Each row's *why* lives in
the file that enforces it; causes no file enforces are in the ledger.

| # | Constraint | Locked by |
|---|---|---|
| 1 | The four gates pass before every commit (see Definition of Done) | `rust.yml` — header comment |
| 2 | Coverage stays wired. Never raise coverage by deleting tests; `codecov.yml` is deliberately empty | `coverage.yml` — header comment |
| 3 | The featurephone engine contract is fail-closed. A changed WASM export surface means updating `docs/contracts/featurephone-engine-contract.json` **in the same PR** | `check-engine-contract.mjs` + `contract-roundtrip.mjs`, via `engine-contract.yml` (PR) and `publish-artifact.yml` (release) |
| 4 | `engine-contract.yml`'s `contract` job stays an always-run wrapper — no `paths:` on its triggers; relevance is detected inside the job, and its filter list stays in sync with `publish-artifact.yml`'s `on.push.paths` | `engine-contract.yml:21-30`; why → ledger |
| 5 | `cargo audit` with no ignores. A suppression needs a named advisory ID and a written reachability argument — never blanket, never `continue-on-error` | `rust-audit.yaml:39-54` |
| 6 | `no_std` + `extern crate alloc` in the engine crates — reaching for `std` breaks the web build | wasm clippy gate in `rust.yml`; `docs/architecture.md` |
| 7 | `wie_featurephone` is an empty library off `wasm32`. Do not "clean up" the `cfg(target_arch = "wasm32")` gates | `wie_featurephone/Cargo.toml` header; native jobs in `rust.yml` |
| 8 | The exact version pins and the RustJava `rev` pin are deliberate | `Cargo.toml` — comment above the `rev` lines; full rationale in the ledger |
| 9 | No game bytes, ever | `.gitignore` blocklist + `scripts/audit-no-leak.sh`, run on every PR by `engine-contract.yml` — full text below |
| 10 | Secrets are referenced, never embedded or printed | `.dev.vars*` git-ignored + `.claude/settings.json` read-deny — full text below |
| 11 | D1 migrations auto-apply to prod on `main`, destructive statements included — author accordingly | `web.yml:97-100`; `docs/CLOUDFLARE_SETUP.md` |
| 12 | Never commit to `main`; branch → PR, and stop. Merge and branch deletion are a separate approved task | **Nothing machine-locks this** — see Definition of Done |

### Held by you, not by a machine

Quoted in full on purpose — no gate catches these, and a table row would delete the working part.

- **No game bytes, ever.** Game binaries/saves must never enter the repo, the build output, or any log (`.gitignore` blocklist + `scripts/audit-no-leak.sh`). Server-side, the file vault is per-owner isolated with no cross-user identity path — `npm run audit` encodes those checks. A game file a player's problem report brought lives only in `~/.local/share/fp-report/<id>/game/` and is deleted with that bundle: never the corpus (`game_lab/`), its index, the repo, CI, a log, or anyone else (`scripts/report-repro.mjs`).
- **Secrets are referenced, never embedded or printed.** `.dev.vars*` is git-ignored (`.dev.vars.example` is the committed template); CI reads tokens from `secrets.*` and gates steps on presence flags rather than echoing values.
- **An external contract is referenced, never copied.** Point at the canon (path + section) and let the `-merge` ticket's `merge_strategy:` frontmatter bind; nothing here can check that, because CI never sees `~/orchestrator`.
- **Never rewrite published history**: no `git push --force`, no rebasing a branch that has been pushed. Before a risky change (bulk deletion, migration/schema edit, deploy wiring), commit a checkpoint first, so recovering the previous state never needs a force-push.
- **Local surfaces only**: work this repo from a local session. Do not move the work onto cloud surfaces (`claude --remote`, Cowork/Dispatch, app chat/Projects) — game bytes and secrets must never leave this machine, which is what the `.gitignore` blocklist, `scripts/audit-no-leak.sh`, and the `.dev.vars` read-deny in `.claude/settings.json` exist to enforce.

## Definition of Done

### The four gates (what `rust.yml` actually runs)

Run these — not just `cargo clippy --workspace` — when you want local green to predict CI green.
`--workspace` checks lib targets only in the default profile; CI additionally denies warnings and
lints the wasm target, and the test run needs a raised stack.

<!-- COMMIT-GATES:BEGIN — rust.yml's header comment points at this marked region; keep both markers -->

```sh
cargo fmt --all -- --check                       # rust.yml: formatting gate
cargo clippy --all -- -D warnings                # rust.yml: lint gate (warnings are errors)
cargo clippy --target wasm32-unknown-unknown -- -D warnings   # rust.yml: wasm lint gate
cargo clippy --target wasm32-unknown-unknown -p wie_featurephone -- -D warnings   # rust.yml: same gate, the wasm32-only crate — the line above never compiles it
RUST_MIN_STACK=4194304 cargo test --all          # rust.yml: tests (the env var is required)
```

`RUST_MIN_STACK=4194304` is not decorative — CI sets it on every platform because the JVM/ARM
interpreter recursion overflows the default test-thread stack without it.

**All four run before every commit, whatever you changed** — a docs- or `web/`-only diff is not an
exemption. The web-surface commands below are *additional* to these, never an alternative.

**The matrix has a second toolchain. Run the lint gate on it too.**

```sh
rustup toolchain install beta --component clippy   # re-run whenever beta rolls — install IS update
cargo +beta clippy --all -- -D warnings            # rust.yml: the lint gate, again on beta
```

<!-- COMMIT-GATES:END — everything the BEGIN marker encloses is the commit-gate list; nothing
     outside it is. The `sh` blocks BELOW this marker (wie_validate runner, gh pr checks) are
     conditional extras. Read the enclosed region; do not count blocks. -->

**A new lint reddens code you did not write, so "I only touched config" does not exempt you.**
**When beta reddens code you did not touch, split it off — do not fold it into your round.** Open a
separate ticket, cite the failing run in your report, and say plainly that CI is red for a
pre-existing reason. Since 2026-11-07 a PR's beta legs are empty passes, so the PR holds no failing run to
cite: until landing the local gate above is the only beta net — quote its output and say the PR's green
does not cover it.

The marked region above is diffed against `rust.yml` by `wie_cli/tests/dod_ci_parity.rs`, which
`cargo test --all` runs in every leg that does work (on a PR only ubuntu/stable; all six weekly — `rust.yml` header). Of the four gates only the lint gate has ever caught anything
on beta that stable missed — that is why beta is one line; add another only when a run makes you.
What the parity test deliberately does not see it prints on every run;
read that block rather than trusting the word "green". Why beta is one line, what it costs, and the
incidents behind it: `docs/report/0277` §A.
**Touching engine code? The four gates are not enough — run the repo's own runner.**

<!-- ENGINE-RUNNER:BEGIN — scripts/check-engine-runner-fixtures.mjs diffs the fixtures named
     inside this region against `git ls-files test_data/`, both directions. Keep both markers;
     the checker fails if either goes missing rather than passing on an empty region. -->

```sh
node scripts/make-draw-fixture.mjs                                    # builds the J2ME fixture
for f in test_data/draw_j2me.jar test_data/helloworld_ktf.zip test_data/helloworld_lgt.zip; do
  cargo run -q -p wie_cli --bin wie_validate -- "$f"                  # each must report "result":"PASS"
done
for f in test_data/keydraw_ktf.zip test_data/keydraw_lgt.zip; do      # key-driven — --inject is REQUIRED
  cargo run -q -p wie_cli --bin wie_validate -- --inject --expect-last-frame "$f"   # PASS *and* rc=0
done
cargo run -q -p wie_cli --bin wie_validate -- --timeout 5 test_data/text_j2me.jar   # the ONLY fixture that draws text
```

**`text_j2me.jar` is the one fixture that reaches `Platform::font()`, and it exists because nothing
did.** `wie_validate`'s `HeadlessPlatform` shipped for two months with `font()` as `unimplemented!()`:
every guest that drew a string panicked the *validator*, and `classify.sh` recorded that as the
game's fault — the largest failure signature in `game_lab/broken/`. The whole runner block stayed
green through all of it, because `drawString` appeared in **0 of the 6 committed fixtures and 0 of
the 3 generators** (measured). The corpus that did catch it is `game_lab/`, which is git-ignored
under Constraint 9 and can never be in CI. So the guard had to be a fixture, and this is it.

**Why it is a separate jar rather than one more call inside `draw_j2me`, and why `--timeout 5`** —
both measured, neither a preference. Adding the `drawString` to `draw_j2me` moved its pixel stats
(`distinct_colors` 2 → 3, `nondominant_pct` 1.5 → 1.7), and `contract-roundtrip.mjs` asserts *exact*
non-black counts derived from `make-draw-fixture.mjs`'s exports — an amount of glyph ink the
generator cannot predict and so cannot export. A second jar keeps `drawFixtureJar()` byte-identical
(verified by md5) and every existing count intact. The timeout is a budget, not a guess: the paint
lands in about a second, `--timeout 1` is flaky (1/3 FAIL) and 2, 3 and 5 all passed 3/3 at loadavg
124, so 5 is ~5× the observed paint time. Left at the default it would cost **~21 s**; at 5 it costs
**~5.1 s**. Read a FAIL here the way §The four gates says to read any FAIL — re-run before blaming
your diff.

**A fixture that this runner deliberately does not touch is named here, not omitted** — write
`NOT-RUN: test_data/<name> — <why>` inside this marked region. That keeps the classification in the
same document as the list instead of in the checker, which is the one thing the proposal behind this
check warned about: a checker that knows which fixtures are "runner fixtures" becomes a second source
of truth and drifts from this block. There are four today; the first two are the same exclusion
for the same reason — `wie_validate` has no real canvas to resize:

NOT-RUN: test_data/resize_ktf.zip — it exists to prove `Screen::resize` reaches a real screen, and
`wie_validate`'s screen only records the size (since 2026-10-03; before that it ignored the call,
which ran 93 KTF `176*220` packages at 240×320 — `docs/report/0425`), so running it here would
assert nothing about a canvas. Its assertion lives in the browser round-trip (Scenario G), where the canvas is real.
Built by `node scripts/make-resize-fixture.mjs` — the same guest as `helloworld_ktf.zip` plus one
`DisplaySize:` line, byte-stable on regeneration.

NOT-RUN: test_data/resize_draw_ktf.zip — same exclusion, same generator, and the pair to the one
above: that fixture SHRINKS and this one GROWS. The growth is what makes the back buffer visible.
`WebScreen`'s back canvas is created inside wasm and never enters the DOM, so Scenario G — which can
only read `HTMLCanvasElement.width/height` — passes whether or not it moved; a stale back buffer
clips the blit rather than throwing. On a shrink that miss is invisible by construction (an
oversized back canvas is clipped by the front one, and the region copied is exactly the frame), so
only growing exposes it: the area past the OLD size is copied from nothing. Its assertion is
Scenario G2, which samples ALPHA there — `WebScreen::paint` forces alpha opaque across the guest
frame while a freshly sized canvas is transparent, so the probe holds even where the guest draws
nothing. That is also why this one derives from `keydraw_ktf.zip` rather than `helloworld_ktf.zip`:
helloworld never paints, so nothing would be blitted and both branches would read alpha 0.

NOT-RUN: test_data/pace_j2me.zip — its claim is a pacing number (frame period, repaint→paint across
host ticks, GCs per paint), and `wie_validate` runs on the wall clock, where load moves it.
`wie-j2me/tests/test_pacing.rs` runs it inside `cargo test --all` on a clock that steps 1ms per read,
so every CI leg gets the same numbers — an upstream-sync PR included, which is how #291's regression
arrived. Built by `node scripts/make-pace-fixture.mjs`, byte-stable on regeneration.

NOT-RUN: test_data/mmpp_j2me.zip — an LG handset title (it calls `mmpp.*` at `startApp` and casts
`paint`'s `Graphics` to `GraphicsX`); its claim is a marker `paint` prints at its end, which
`wie-j2me/tests/test_mmpp.rs` reads inside `cargo test --all`, on every leg. Built by
`node scripts/make-mmpp-fixture.mjs`, byte-stable on regeneration.

<!-- ENGINE-RUNNER:END -->

**These lines run the ARM fixtures under native AOT — `wie_validate`'s default since 2026-11-27
(`docs/report/0613`). `WIE_AOT=off` is the interpreter alone, which is what the product ships**
(`wie_featurephone`: `aot: None`); any other value exits 2 with no result line. So a FAIL has one more
step before ⑴–⑷ below: run it again with `WIE_AOT=off`. A verdict only one engine gives is that engine's.
Compiled code is kept per title in the user cache directory's `validate-native-aot/` (macOS
`~/Library/Caches/net.dlunch.wie/`, Linux `~/.cache/wie/`; `WIE_AOT_CACHE_DIR=<dir>` moves it; capped at
8 GiB, oldest record out first) and **only the binary that wrote a record reads it — every rebuild starts
cold.** Cold, a real title compiles before it draws: first frame 1–1.4 s later than the interpreter's and
a peak of 630–840 MB instead of ~310 (debug, `docs/report/0611` §1); the fixtures here are too small to show it.
**Numbers that stand for the product's engine pin `WIE_AOT=off` themselves** — `perf-watch` (native axis),
`playability-census.mjs` (`compat.json`), `game-lab-recensus.sh`, `arm-interp-profile.sh`, `hook-shadow-sweep.sh`; the
last three take `WIE_AOT=native` to measure the other arm. Measuring speed by hand? Say which engine in the same line.

**`keydraw_*` without `--inject` reports FAIL, and that is the CORRECT result — you did not break it.**
Those two fixtures paint only in response to a key.

**There is a third verdict, and on this line you should never see it: `UNMEASURED` · rc=2.** It means
`--inject` delivered **zero** keys; `input_steps` / `input_steps_total` say how many landed and `stop`
says which of four things ended the run (`clean exit`, `max-ticks`, `deadline`, `error`). If you see
it here, read `stop`: on `max-ticks` raise `--max-ticks`; on `clean exit` the guest quit during boot
and `--inject` has nothing to say about it. **Do not read it as a FAIL** — it is not a claim about the title.

**Read the count as a floor, not an equality: the verdict is `PASS` · `content true` · rc=0, never
the number.** A lower count is therefore not by itself a regression; a `FAIL`, a blank last frame, or
a non-zero rc is — **but that invariance has a ceiling, and past it the verdict flips too. Do not
trust your own `FAIL` until you have run the four steps below.** Past that ceiling the last key's
paint never lands before the deadline, so count and verdict are **not independent** — it is a **race,
not a threshold**.
> **So when your run says `FAIL`, do these four before touching your diff:**
> ⑴ **Re-run it several times** — a starved run is not reproducible, a real regression is.
> ⑵ **Compare `paints` to the idle range** (48–55 for `keydraw_lgt`). A `FAIL` at 11 was starved; a
>   `FAIL` at a *healthy* count is the dangerous one — the 2026-09-05 LGT regression had `paints`
>   going **up** (55 → 83) with a blank frame.
> ⑶ **Reproduce on an untouched tree.** This is the only conclusive step.
> ⑷ **Read the load** (`uptime`) — and per §Host performance, read `idle`/`sys`, not the load figure alone.

**One heuristic that looks right and is not: "the other carrier passed, so it is a real bug."** One
carrier failing alone is the *ordinary* starvation signature here, not evidence against it. Use
⑴–⑷, not the cross-carrier comparison.

`ticks` is not a throughput measure — do not derive "this carrier is N× slower" from it; and
`--action-secs` is not a stand-in for real load. A `--boot-secs` × `--action-secs` sweep is a null
result and a noise floor: do not cite that experiment as evidence about `--boot-secs`. Why, with the
numbers: `docs/report/0277` §B.

**`--expect-last-frame` is on the `keydraw_*` line and deliberately NOT on the one above it** — that
line is one loop over three fixtures and `helloworld_*` end blank by construction.

**This is the local net, not the CI one.** Do not read this line as CI enforcement — **no PR-triggered
workflow runs `wie_validate`**. Count with `grep -rn 'wie_validate' .github/`, and read the triggers —
the number alone answers the wrong question.

Two promotions were priced and declined: the runner line to per-PR (2026-09-18 — only
`HeadlessPlatform::font()` is covered per-PR, by `headless_platform_font_measures_text_test`) and
`--expect-last-frame` into CI (2026-09-07). Pricing: `docs/report/0277` §C.
**Reopen if** a regression lands in the text path *outside* `font()` and the weekly job is the thing
that catches it — that is the evidence this trade is wrong, and nothing short of it is.

**Reopen the 2026-09-07 `--expect-last-frame` decision if** a blank-screen regression lands in the window
E+F cannot see (after the last key assertion — it arrives from the local runner line, never as a CI
failure), `HeadlessScreen` stops being a pure sink, or the native `WindowHandle` host needs covering
(which promoting this flag would not do either). In full: `docs/report/0647` §B.

**This repo's CI runs on GitHub-hosted runners — all of it, and it always has.** Two different
things are called "the runner" around here — keep them apart. ⑴ CI runners are
GitHub's (one fresh VM per job); ⑵ this Mac runs §The four gates and every `local only` script by
hand and is the sibling repos' self-hosted runner. Cost arguments that say "siblings queue behind us"
are about ⑵ and must not be written as if they were about ⑴.

**Do not try to shorten these two runs with `--timeout`** (the `keydraw_*` `--inject` lines). On the `--inject` path the deadline is
rebuilt from the injection schedule (~20 s); `--boot-secs`/`--action-secs` move it, and shortening
them buys time by seeing less.

**To pair a keyed run against an unkeyed one on the same budget, use the three opt-in flags — not
`--timeout` alone:** `--inject --keep-timeout --timeout 60 --shotdir <dir> --shot-every 5`, once with
`--inject-keys 0` and once with `--inject-keys 1`, **on a release build** — a debug run reads an input
wait as a wall (`docs/report/0233`, PR #283; the flags: `wie_validate.rs` header).

**To reach a specific screen, write the path as `--keys <file|list>` — do not carry a scratch patch.**
The fixed 27-key script lands on a different screen under load; three rounds each re-applied the same
uncommitted `WIE_KEYS` patch before the flag existed. Example: `docs/keys/battlemonster-village.keys`.

`cargo test --all` boots KTF and LGT but **nothing in it boots a J2ME guest**. 2026-09-04 shipped a
RustJava pin bump whose four gates were all green while `draw_j2me.jar` failed with
`NoClassDefFoundError` on the first tick — one `wie_validate` line reproduced it locally, and the
round had not run it. Every fixture here is committed; no game files are involved.

**Then read the PR's CI — a local pass is not a CI pass, and CI is the last gate.**

```sh
gh pr checks <n> -R Jun025/wie          # every check, with its conclusion
```

Local green predicts CI green for the four gates and no further — `engine-contract`, `build-web` and
the ubuntu/stable leg run only up there. **Quote the result in the report even when it is red** —
twice on this branch's lineage a CI-red PR was reported as complete, which is what makes this a gate
and not a suggestion.

**That output is not a platform guarantee** (since 2026-11-07, `docs/report/0553`). On a PR only
`rust_ci (ubuntu-latest, stable)` does work; the other five legs skip every step and report success,
and `coverage` (tarpaulin) does not run at all. The full matrix and coverage run weekly on `main` and
by hand — a PR that touches anything platform-specific (line endings, paths, a `cfg(windows)`) runs
`gh workflow run rust.yml -R Jun025/wie --ref <branch>` and quotes *that* run; one that deletes or
moves tests runs `gh workflow run coverage.yml -R Jun025/wie --ref <branch>`. Both need `workflow_dispatch`
in that branch's own copy of the workflow — a branch cut before #586 landed cannot until it takes `main`.

**A red weekly run has an owner — same rule as doc-liveness below: the first gate③ round that runs
after it.** Read both beside the PR's checks: `gh run list -R Jun025/wie --workflow=rust.yml --event schedule -L1`
and `gh run list -R Jun025/wie --workflow=coverage.yml --event schedule -L1`. If red, file a ticket naming
the leg and the failing step — do not fix inline, merge tickets do not change code. An empty list or a
run older than 8 days is not a green — say so in the reply — but it is not by itself a reason to dispatch.
Three cases, in order. ⑴ `main` has a hand run inside 8 days — ask, because a hand run is a
`workflow_dispatch` event and the two lists above never show it:
`gh run list -R Jun025/wie --workflow=rust.yml --branch main --event workflow_dispatch -L1` (same shape for
`coverage.yml`). It stands in for the weekly run: judge it by the rule above and do not dispatch again.
⑵ The first Saturday cron after #586 landed has not passed yet (times: each workflow's `schedule:`): the
empty list is "not due yet" — write that, dispatch nothing. ⑶ No scheduled run for more than 8 days,
counted from the last one or, with none ever, from #586's landing: dispatch **once** and raise it in the
reply for the operator. A hand run that has itself aged past 8 days buys no second dispatch — write that
the weekly net is down and the operator question is open.

Narrower commands are conveniences, not gates: `cargo build` (default member `wie_cli`),
`cargo test -p <crate> <test_name>`, `cargo fmt` to fix formatting (`rustfmt.toml`: max_width=150).

### Web-surface commands (on top of the four gates, when touching `web/`, `functions/`, `scripts/`, or `migrations/`)

```sh
node scripts/check-engine-contract.mjs   # static featurephone-contract surface check (node only; needs web/src/wasm present)
npm run audit                            # scripts/audit-no-leak.sh: no game bytes / no cross-user leak (offline)
npm run build:wasm                       # scripts/build-wasm.sh: cargo wasm32 + wasm-bindgen + wasm-opt -> web/src/wasm
npm run frontend                         # cd web && npm install && npm run build (wasm + tsc -b + vite build) -> web/dist
node scripts/contract-roundtrip.mjs      # real-browser boot round-trip; needs `npx playwright install chromium`
npm run verify                           # scripts/verify-browser.mjs: browser verification pass
```

The first two are the cheap offline pre-push check for any `functions/` or `web/src/lib` change.
The contract check needs the WASM artifact already in `web/src/wasm/` — build it first or reuse a
local build, else it fails with missing-artifact violations (CI order: `engine-contract.yml:116`
then `:125`). The rest need a toolchain fetch — run them only when the artifact or UI changes.

**There is no caller census any more** — `scripts/checker-census.mjs` and its always-run step were
removed 2026-09-26: it had no failing state, and the 0-caller list it printed was never dispositioned.
To answer "where does this one run?", `git grep -n <script> .github/` and read the triggers.

**Which of these CI actually runs — "the check exists" is not "the check runs".**
`check-engine-contract.mjs` and `contract-roundtrip.mjs` run in `engine-contract.yml`; `build-wasm.sh`
and the frontend build run in `web.yml`; `npm run audit` runs on every PR; `verify-browser.mjs` runs
after every deploy. The one after that does **not** run in CI and is **local-only by design** — do not
"fix" that by wiring it:

- **`npm run verify` (`scripts/verify-browser.mjs`) — runs post-deploy, never on a PR.** It is the last
  step of `web.yml` against the per-deploy URL, and it reports a bad deploy rather than blocking one.

  > **If that step goes red, the gate③ round that landed the merge owns it** — it re-runs the script
  > against the URL the failed step printed and either files a ticket or records in its reply that
  > the deploy is bad.

  The compliance measurement this section once carried, with its re-measure trigger and owner, lives
  in `docs/report/0277` §D — re-measure before you cite it. If a checker is ever built for this, key it off the
  `merged:` sha and GitHub's run list, never off reply wording.

  > **So, concretely — every gate③ round that lands runs this and quotes it** (there is no
  > deploy-less landing here — see the table above):
  > `WIE_BASE=https://wie-web.pages.dev node scripts/verify-browser.mjs test_data/helloworld_ktf.zip`
  > — deliberately *inline*, not a fenced `sh` block: fenced blocks in this file are parity-checked
  > against `doc-liveness.yml`, and this line is the alias variant of a command that job already runs
  > on its schedule. Fencing it would add a duplicate obligation, and fencing it *inside a blockquote*
  > would dodge the checker only because its fence regex is `^\s*` (a `>` is not whitespace) — a trap
  > for whoever un-indents it later.
  > Pass is **rc=0**, printed as `NO-LEAK AUDIT: ✅` with `off-origin requests: 0`, `requests whose
  > body contains the game header bytes: 0`, and **`console errors (console.error + pageerror): 0`**.
  > `nonBlack: 0` is **also** a pass here (below). That third line is the "콘솔 0에러" half of 4-C and
  > is exactly the half the measurement above found unmet — so as of 2026-09-17 it is not a line to
  > read but a line the script *judges*: `verify-browser.mjs` exits **3** on a non-zero console-error
  > count, next to **2** for `NO-LEAK AUDIT: ❌ POSSIBLE LEAK`. Rewired rather than left as prose
  > because prose here is unenforced discipline, and the change cost nothing: the last 10 deploy runs
  > and the by-hand alias run all report 0, so no previously-green deploy turns red. Quoting the workflow's own
  > step is necessary but not sufficient: that step reads the **per-deploy** URL, so it cannot see an
  > alias that never swung over — which is the entire reason this by-hand run exists.

  Do not duplicate the command into the template's wording from here — point at this section instead
  (§Constraints' "An external contract is referenced, never copied"). `rc=0` does not mean the screen
  rendered — read it as "booted, took a file, leaked nothing".

  **It writes two screenshots into the repo root, and you do not commit them**:
  `verify_<label>_screen.png` and `verify_<label>_page.png` land beside `Cargo.toml`; `.gitignore`'s
  `/verify_*.png` covers them. Screenshots meant to be *kept* live in `docs/verification/`.

- **`scripts/check-color-scheme.mjs` — runs in `web.yml` on PRs, never on the deploy push.** Against the built
  `web/dist` it holds every theme state to a *declared* `color-scheme` (`light only`, not bare `light`) and
  `theme-color`, the keypad's filled keys (`docs/report/0728`), coloured buttons and status words at 4.5:1 — hovered too — and the game screen's painted 1px edge (`0729`); `--shots <dir>` also captures every screen, `WIE_BROWSER=webkit|firefox` runs it there. It reads declarations — it cannot see Safari's adaptive dark mode (`docs/report/0727`).

- **`scripts/make-wipi-keydraw-fixture.sh` — local only, and it must never be wired as a
  regenerate-and-compare check.** Its output embeds build paths, so such a step is red by
  construction; what the fixture owes is *behaviour*, which `test_key_reach.rs`/`test_resource_reach.rs`
  and Scenarios E/F assert, and `contract-roundtrip.mjs` fails closed on generator-constant drift.
  Verify a regeneration by re-running the tests, not by diffing the zips. **`keydraw_lgt.zip` has no
  `cargo test` coverage at all** — restoring that test is a separate round. Measurements: `docs/report/0277` §E.

- **`scripts/smoke_gate.sh` — local only, and structurally so.** It regresses the working game
  catalog against `scripts/smoke_gate_baseline.tsv`, reading titles from `WORKING_DIR`
  (default `game_lab/working`). `game_lab/` is git-ignored and holds real game bytes, which
  **Constraint 9 forbids from ever entering the repo, the build output, or any log**. There is no
  version of this check that runs in CI without breaking the constraint it sits beside; the
  committed baseline is identifiers and expected status only, never paths or bytes.
  **`UNMEASURED` · rc=2 is not an OK** — more than half the baseline was absent, or none of
  it was checked, so nothing was compared (until 2026-09-29 an NFD/NFC name mismatch made it
  print "0 regressions / OK" having matched 0–1 of 292).
  `bash scripts/test-smoke-gate.sh` self-checks the matching without game bytes.
  Since 2026-11-27 it sweeps KTF/LGT under native AOT (the validator's default, cache as in §The four
  gates): a freshly built binary compiles every title on its first sweep — 209 records, 4.4 GiB for the
  244-title catalog — inside the same `TIMEOUT` 15. `WIE_AOT=off bash scripts/smoke_gate.sh` is the
  interpreter sweep; a regression under one engine only is that engine's (`docs/report/0613`).

- **`scripts/game-lab-recensus.sh` + `scripts/game-lab-census-map.mjs` — local only, same reason, and
  they are a pair.** The runner re-validates an already-sorted corpus **read-only** and leaves one JSON
  per game in `game_lab/reports-YYYY-MM-DD/`; the generator turns that directory into a per-game bucket
  map via `--reports`. **Pointing the runner's `--out` at `game_lab/reports/` is refused (exit 3) — in
  any spelling.** It runs the interpreter (`WIE_AOT=off`, pinned in the script — the July column is the
  interpreter's); `WIE_AOT=native` is the other arm, into `reports-<date>-aot/`. If you widen a claim
  here, widen the predicate in the same PR. Start it as
  `bash scripts/game-lab-recensus.sh --dry-run` to see what a full run would cost before spending 45
  minutes **of this Mac** (`docs/report/0173`).

- **`scripts/playability-census.mjs` — local only (same reason); it is how `compat.json` (the shell's
  per-title support page) is regenerated after a pin moves.** `run` measures every unique title on six
  axes into an `--out` directory OUTSIDE the repo; `report` turns that into `compat.json`, a private
  `census.tsv`, and `clusters.md` (sha prefixes only). What each axis can and cannot see is in its
  header. Its speed axis is wall-clock: quote `load1` beside it (`docs/report/0321`).
  `--only progress` is a seventh, opt-in axis — «does it keep moving forward», not «did it survive» —
  and it is **not in `status`**; a `stuck` counts only when its `--as P2` pair agrees (`docs/report/0393`).
  Run it as `bash scripts/census-drive.sh <run args…>` — one `build-slot run --long` lease per `run --budget`
  call (~15 min), never one lease for the whole sweep (it held the long pool 7.5 h — `CLAUDE.md` «측정 스윕») and
  leave `--jobs` at its default (half the cores, at most 3; above `ncpu` is capped) — `--jobs 32` on this 10-core
  Mac pushed load1 to 450 and starved every other lane (`docs/report/0378`). Two runs never overlap: `run` takes
  the host lock `/tmp/wie-playability-census.lock` (fixed path, so scratch copies share it) and a second run
  **waits** for it — it does not fail. A dead holder's lock is reclaimed.

- **`scripts/content-key.mjs` — local only (same reason); it writes and checks `compat.json`'s `contentKey`.**
  `write` runs the `wie_identify` binary over the corpus files (a listed row only the intake queue holds is read there, by sha256); `check` holds the committed values to that binary
  **and** to the wasm `identify()` export, row by row (rc 2 = a row's file is not on disk, not a pass). The key is
  never typed in and never re-derived in a script — change `wie_identify::identify`, then `write`. What CI can see
  without game bytes (shape, every row keyed, the ledger's jar keys) is in `player-data.mjs` (`docs/report/0567`).

- **`scripts/regression-census.sh` — local only (same reason); the weekly regression watch over that census.**
  It measures `origin/main` on every title and reports only rows that went DOWN against
  `docs/player-data/compat.json`, pair-confirmed; it never writes compat. Rules: `scripts/regression-diff.mjs`
  header (`selftest` there). Output: `~/orchestrator/reports/evidence/wie-weekly-regression/<date>.md` + one ledger line. A listed title only the intake queue holds is read there by sha256, and rows with a key script have their play progress held to their own last record, some each week in turn (`docs/report/0741`, `0742`). A probe axis both readings took down off probes the host starved is «미측», not a suspect, and the rows a round picked and did not reach are the next round's first (`0757`). The pair reads each candidate again on `--emulated-clock`, this round's binary beside the previous round's: DOWN by this one only is a suspect — and DOWN by both unless the previous round raised that row itself (`since-prev=`); not DOWN is closed as the host's (`load=` — that clock cannot see a fault only real time shows); one the pair could not read is «미측» (`unpaired=`) and next round's long run — when only its long run was cut, its probe axes are judged all the same — and a pair that judged no row is `INCOMPLETE stage=pair`, not CLEAR; a previous round whose `pair.verdicts` does not account for its candidates is `recheck=failed` (`0760`, `0761`, `0762`). After the speed axis it looks at the host again and, busy, waits rather than giving the week up — a look every 10 min, none later than 90 min after its start, ended at once by the planned-reboot drain — and only then writes `WIE_REGRESSION_SKIPPED` (`0763`).
  Its first step is **`scripts/perf-watch.sh`, the speed axis** the census cannot see: fixed samples, last round's pin
  against `origin/main` side by side, native CPU per 50M ticks (per 1000 paints on the Java-run samples that draw — two judging units) + browser paints per 30 s, pair-confirmed
  (`WIE_PERF_REGRESSION` / `WIE_PERF_CLEAR`, each with `unmeasured=<k>/<owed>` / `WIE_PERF_SKIPPED streak=` in round
  dates / `WIE_PERF_INCOMPLETE stage=measure` when under half was judged — that one never moves the baseline).
  Test it with `bash scripts/perf-watch.sh selftest` (sandboxed), never by running the weekly path. Its `compare <A> <B>` is how a speed
  bisect is run — do not write another scratch driver for it (`docs/report/0527`).

- **`scripts/frame-parity.mjs` — local only (same reason); how «a title that did not ask is drawn as before» is measured.**
  Per title it runs main twice and the branch once at the same moment, each with `wie_validate --frame-hashes N`, and
  reports `mismatch` only where the branch paints a frame neither main run painted while they agree. The validator is on
  the wall clock, so read a mismatch like a smoke_gate FAIL — `--recheck --retry N` — before believing it. One
  `build-slot run --long` lease per `run --budget 900` call; rows carry sha12 only (`docs/report/0662`).

- **`scripts/report-repro.mjs` — local only (same reason); how a player's problem report is checked and replayed here.**
  `filecheck <bundle dir>` says whether this Mac holds the reported file (`exact` by sha256; `sibling` by the same jar, or the same
  name · vendor · version) and whether it can be run at all — lock and network wall are the census's own functions, called, never copied.
  A file the report brought (`attached`) is held to its sha256 and reviewed unrun (whole archive · entry and unpacked-size limits · no entry
  named out of it · a loader takes it), else `nongame` + `reason`. `run <bundle dir>` then plays it headless from the player's save (`wie_validate --import-saves`)
  and leaves frames · the result line · `repro.json` in the bundle, outside git. Nothing is repacked, renamed or unlocked; `body.txt` is never read. Fields · limits · rc: its header (`docs/report/0674`, `0676`). `--emulated-clock` replays on a clock that moves per clock read and per paint, so host load cannot put a key on another screen; `scripts/play-step.mjs` grows a script on it one look at a time and `scripts/key-replay-stability.mjs` counts how often it lands (`docs/keys/README.md`, `docs/report/0734`). A title `docs/keys/clock.tsv` lists as `emulated` runs there unasked — here, and in the long run of `regression-census.sh` (`docs/report/0738`).

- **`scripts/intake-verify.mjs` — local only (same reason); how a file the list does not hold and nobody reported is judged here.** `--batch <parent of the fp-intake bundles> [--max N]` runs each `game.bin` as it came, under the name (`.zip` · `.jar`) that gives the bundle's `contentKey` (`content-key.mjs` `linkByKey` — the weekly watch's intake links too; none gives it → «could not measure») — that review, the census's lock and network-wall rules, its probes, progress policy and long run, all called, never copied — into `verify.json` (seven verdicts) and, for `playable` · `limited`, a `compat-row.json` draft (into the list: `player-data.mjs add-rows`, `docs/contracts/featurephone-public-data.md` §4). It takes its own `build-slot --long` lease per call: never wrap it (`docs/report/0730`). Called without `--keys`, a title with a script in `docs/keys` that says `# reaches: play` is judged under that script on the clock `clock.tsv` lists — unless the script says `# needs: save` (`docs/keys/README.md`, `docs/report/0775`). `scripts/play-step.mjs <bundle dir>` plays that `game.bin` by hand under the same name. `verify.json` is never edited by hand: a lane that sees a `needs-play` title stopped at its own lock notice writes `lane-verdict <bundle dir> --verdict locked --evidence <frame> --reason "…"` — `locked` alone, over `needs-play` alone, marked `seen.by: lane`; the lock rules themselves are not widened for it (`docs/report/0779`).

- **`scripts/corpus-name-inflow.mjs` — local only (same reason); a round that reports a "게임
  파일명 유입" number RUNS IT rather than re-deriving the predicate.** `node
  scripts/corpus-name-inflow.mjs` (defaults to this branch's changes against `origin/main`; pass
  paths or `--all-tracked` to widen) reads the whole corpus except `vendor_sdk/` and prints three
  buckets. Report `BOUNDED` **with** `SUFFIX-ATTACHED` beside it — that bucket mixes longer
  *different* titles with real mentions carrying a particle, so "유입 0" while it is non-empty is
  wrong. Commit first (an uncommitted round has 0 subjects), then paste the tool's trailing marker
  line LAST and repaste after any later edit: `scripts/check-inflow-marker.mjs` re-checks its digest
  in `contract` as an **advisory** step (`continue-on-error`, since 2026-09-26) — it proves
  freshness, not truth, and a round without a marker passes. History: `docs/report/0195`–`0196`.

- **`scripts/ktf-image-sweep.py` — local only (it needs a KTF client image, which comes out of the
  git-ignored corpus), and it is the only Python in `scripts/`.** Three sweeps behind one entry
  point: `slots` (every indirect call through an interface table, all slot offsets, with the global
  the table came from), `refs` (who reads/writes given sl-relative globals), `window` (a
  *synchronised* Thumb window ending at an address, literals resolved). Run it as
  `uv run --with capstone python3 scripts/ktf-image-sweep.py <sub> …` — ★`capstone` is **not
  installed** for any `python3` on this machine (measured 2026-09-20), so the bare invocation exits
  **2** and prints that line for you rather than dying at the import. Exit 2 is "could not measure",
  never "found nothing"; there is no failing state on findings, so it is the same class as
  `smoke_gate.sh` above and has zero callers on purpose.
  ★**Read the header before quoting the `slots` argument column**: it is a straight-line model with
  no register liveness and there is a *measured* counterexample in it (`01031C0A:0x128f4a`, where the
  column names the token and the real argument is the path). Confirm anything load-bearing with
  `window`. It exists because these sweeps lived only under `~/orchestrator/reports/evidence/…` until
  2026-09-20, which is the shape this lineage was once rejected for — and the round that moved them
  had itself re-implemented one of the three from scratch a round earlier without noticing it existed.

- **`scripts/hook-shadow-sweep.sh` — local only (same reason); a round that adds or changes a generic
  KTF hook RUNS IT, and a hook stays in `binary_patches.toml` only at 0 mismatches.** Under
  `WIE_HOOK_MODE=shadow`, `wie_validate` runs the title's own code beside every hook fire and compares
  what each left (what is compared and what is not: `hook/shadow.rs`). The sweep prints fires ·
  compared · mismatches per pattern and exits 1 on any mismatch — a fire left uncompared is one
  (`selftest` there). A site that never fired was not compared, and a starved host reaches fewer calls
  — read `fires`, `load1` and the `handed to` line first (`docs/report/0565`, `0566`).

- **`scripts/audio-probe.mjs` — local only (it needs a game file), and it is how an audio change is
  checked in a real browser.** It boots the featurephone engine in headless Chromium through the
  shell's own path (`AudioContext` → worklet → master gain → analyser), cycles keys, and prints per
  run: plays/stops/evicts, the game volumes sent (`gain`), the worklet's `stats` (resident
  sequences) and per-second RMS. `--wasm <dir>` is repeatable and every build × game pair runs **at
  the same time**, so a before/after pair shares one load minute — read RMS only as a ratio inside
  one invocation. It exists because #348 and #352 each rewrote it as scratch and #356's reviewer
  could not reproduce the browser figure; its reproduction of both is in `docs/report/0328`.
  It also times every `emu.tick()` (max · p99 · over 50 ms) — the page paints and takes input only
  between two — so it is how a stalled-tab claim is measured too (`docs/report/0488`).
  `--speed x --paint-window a,b` counts paints in a guest-time window on the browser's own frames —
  how achieved play speed is measured where `wie_validate`'s never-sleeping loop cannot see it (`docs/report/0498`).
  `--cpu-throttle n` stands in for a slow device and prints the engine's `achieved_speed()` beside it (`docs/report/0532`).
  `--wake-margin off --wake-margin 3` pairs today's tick against the host-wake loop on busy % — the engine's share of the main thread (`docs/report/0556`). `--import-saves <file>` hands a player's save (a report bundle's `save.wiesav`) to `import_saves()` before the first tick — a title that keeps its sound setting in its save plays nothing without it; a missing or refused file is an error, never a silent run (`docs/report/0746`). `--key-script <file|list>` plays a timed `--keys` script instead of the cycle, `--shot <dir>` keeps each run's last screen (outside the repo) and `--cpu-profile` adds the main thread's functions by self time — a recorded path past the front screens, a pair checked to be on one screen, and the ARM interpreter's share of a tick, in the browser (`docs/report/0755`).
  `scripts/fpperf-sheet.mjs run <rev A> <rev B> <out>` (local only too) drives it and sampled native pairs into the fpperf-2026-12 before/after table — rows, thresholds and how to read them: `docs/report/0622`. `scripts/audio-worklet-cost.mjs` (no game file) times one `process()` quantum of the worklet inside a real AudioWorkletGlobalScope — never under node's `vm`, where the same code reads ~20× slower (`docs/report/0643`).

- **`scripts/present-path-instrument.mjs` — local tool, zero callers; how what `WebScreen::paint` costs before
  `putImageData` is measured** (fpperf B1's `present_path_us_per_paint` · `present_alloc_bytes_per_paint` — `audio-probe`'s
  own `present` is that one call's inside only). It patches a **scratch copy** of the tree — it refuses this one — so `paint`
  stamps its stages and counts its allocations; build that copy's wasm and give it to `audio-probe.mjs --isolated --wasm <dir>`,
  which prints `present path` (`presentPath` in `--json`). The patch is anchored on source text: `selftest` after `paint` changes (`docs/report/0647`).

- **`scripts/wasm-size.mjs` · `scripts/wasm-compile-probe.mjs` — local tools, zero callers, no game file.** The first
  prints an artifact's raw · brotli · gzip bytes, its sections and its code per crate (the crate table needs a
  `wasm-opt -Oz -g` build — its header); the second times `WebAssembly.compile` and the glue's `init` in Chromium and
  WebKit, several builds in one invocation. What the artifact is built with: `Cargo.toml` `[profile.featurephone]` (`docs/report/0617`).

- **`scripts/save-export-probe.mjs` — local tool, zero callers.** Main-thread CPU of `export_saves()` and of the shell's save
  poll at three store sizes (no game file), and with `--game <file>` (local only — game bytes) whether `saves_generation()`
  ever misses a change on a real title: `MISSED` must be 0 (`docs/report/0620`).

- **`scripts/verify-engine-load-failure.mjs` — local tool, zero callers, no game file; what the library does when the
  engine cannot be fetched as a file is added.** It aborts every `*.wasm` (`page.route`) and holds: nothing stored, one
  notice, the same file runs on a retry without a reload, a real non-game file is still stored. It injects a fault —
  never wire it into `web.yml`'s post-deploy step (`docs/report/0666`).

### Documented-command liveness — one weekly scheduled job, decided 2026-09-10

`.github/workflows/doc-liveness.yml` (weekly schedule + `workflow_dispatch` + a `pull_request`
self-test scoped to the workflow file — **never make this a required check**) executes the executable
lines of this file's fenced `sh` blocks **verbatim — the alias, never the script behind it**.
`scripts/check-doc-liveness-parity.mjs` diffs this file's fenced `sh` lines against the workflow's
`DOC-COPY` regions on every PR, both directions.
**A new fenced `sh` block in this file is therefore parity-checked**: add its lines to the job — or
a `# NOT-RUN: <line> — <why>` declaration beside the copy — in the same PR, or the next PR reddens.
Deliberate non-execution lives as NOT-RUN lines *in the workflow*, next to the copy (the
runner-block NOT-RUN precedent — the checker holds no classification); today: `gh pr checks <n>`
(placeholder argument) and the `$EDITOR` line (interactive). `npm run verify` runs **only on the
schedule event**, against production via `WIE_BASE` — one external touch a week is the cap;
`workflow_dispatch` runs skip it.

Why this placement and not a hook, a PR step, or a gate③ hand-run: `docs/report/0100`, `docs/report/0277` §F.

**The red has an owner** (active since the job landed): **the first gate③ round that runs after a
red weekly run owns it** — read the latest scheduled run alongside the PR's checks
(`gh run list --workflow=doc-liveness.yml -L1`); if red, file a ticket
naming the failing command — do not fix inline, merge tickets do not change code. Same shape as the
owner rule nearby (verify-browser red → the landing gate③): the owner is the role already there. A scheduled red with no owner is how a check dies
(2026-09-07, `check-worklog-coverage`).

**Move off this placement if**: runner-block or alias rot lands and burns a round before the weekly
run catches it, twice in a quarter → re-price ⒝ for the runner block only; or a red weekly run sits
unticketed past the next two landings → the owner rule failed; block on it or kill the job rather
than let it be ignored — a periodically-red check that people scroll past is worse than no check.

### Landing paperwork

- **`STATE.md` and `docs/report/` are tracked files, not scratch**: keep `STATE.md`'s 다음 current as a task lands, and write a dated 무엇을·왜·사용자 영향 entry when it lands. **Do not write a 진행중 entry** — that section became a fixed pointer to `gh pr list` on 2026-09-08, for the reason below. **Do not write a 완료 entry either** — §완료 became a fixed pointer to `docs/report/` on 2026-09-18 (ticket `wie-remove-state-md-completed-insertion-point`), so the round file below *is* the landing record and `STATE.md` is no longer touched by an ordinary landing at all. That is the whole point: a landing that touches no shared line cannot invalidate a sibling PR. **Round entries go in a new `docs/report/NNNN--YYYY-MM-DD--<ticket-id>.md` — do not append to `REPORT.md`**, which is now a fixed pointer (2026-09-07; every round appending to one file's top made every open PR conflict — 5/5 at migration time, 4 of them on the ledger files *only*). `NNNN` is the global sequence, largest + 1:

  ```sh
  N=$(node scripts/check-docs-report-serial.mjs --next-serial)   # ask the tool, not the directory
  $EDITOR docs/report/$N--$(date +%F)--<ticket-id>.md   # first line: ## [YYYY-MM-DD] title (<ticket-id>)
  grep -H '^## \[' docs/report/*.md | sort -r            # reading it back: the directory is the index
  ```

  **AGENTS.md holds standing rules only** — a round's findings, refutations and measurements go in
  its `docs/report/` file, with at most a one-line pointer here. `engine-contract.yml` caps this file
  at 850 lines.

  **Ask the tool for `N`; do not compute `max + 1` from the directory** — two open PRs computing it
  independently pick the same serial. The post-hoc half runs in CI and reddens a tree that already
  holds a duplicate — **it does not renumber anything, and neither should you renumber a landed
  file**; move the side that has not landed yet. The same check also reddens when another open PR
  holds a serial you added — **the side that claimed later moves**. Read a red here as "you are
  probably the later claimer — move"; if you know you claimed first, tell the PR the message names.

  **`-H` is load-bearing, not cosmetic** (`-h` sorts by the title's date). Sort by the **sequence
  number, not the date** — the ledger's date-monotonicity is a coincidence, not a guarantee.
  `REPORT.md` explains the rest; `docs/report-migration-revert.md` reverts it.

  Why `STATE.md` §진행중 and §완료 are pointers (the shared-insertion-point measurements and the
  2026-09-18 migration): `docs/report/0277` §G.

  **★And do not propose `.gitattributes` `STATE.md merge=union` as the cheap way out** — GitHub's
  server-side merge ignores the attribute, so the PR stays `CONFLICTING` (`docs/report/0277` §G).
  **Do not read a `git merge-tree` exit code as evidence either way — it does not know about the
  branches' attributes.**

  **★When you quote open-PR mergeability, re-fetch the PR refs in the same command that builds the
  table** — `git fetch origin '+refs/pull/*/head:refs/remotes/origin/pr/*'`. A cached ref is how the
  first version of this block reported a PR as conflicting that had been clean for 15 minutes.

  **Cite the per-round file, not `STATE.md:<line>`.**

- **The ledger files of this repo are `STATE.md`, `REPORT.md`, `docs/report/**`, `docs/worklog/**`,
  and `docs/worklog-coverage-remeasures.json`.**
  Resolve a merge conflict in any of them by **union** — keep both sides' entries, ordered by the
  authoring time of each entry's round. Never take one side wholesale; the other side's entries
  vanish silently and the gates stay green.

  **`docs/report/**` is on that list because the round entries moved there** (2026-09-07); `REPORT.md`
  stays on it as the fixed pointer. The merge contract's enumeration (`~/orchestrator/templates/merge-ticket.tpl`
  §2-c⒜) names the same paths as of 2026-09-21. **Keep the date when you
  re-read the canon**: nothing here can detect that it moved (§Constraints — CI never sees
  `~/orchestrator`), so this quote was false for two weeks and stayed green the whole time.

  **`docs/worklog-coverage-remeasures.json` stays on that list as frozen history** — the metric it
  recorded is retired (below), so nothing appends to it and it should never conflict again. Why it
  was listed: `docs/report/0647` §C.
- **A PR that changes how a title plays adds one `docs/player-updates/<YYYY-MM-DD>-<slug>.json`.**
  That directory is the players' 「업데이트 소식」 and each title's change history on the featurephone
  site — a fix with no entry is invisible to them. One file per change, so siblings never conflict;
  plain Korean, no game names in the sentence (the title is referenced by its `compat.json` sha256).
  Omit `enginePin` — the release fills in the merge. Schema and checker:
  `docs/contracts/featurephone-public-data.md`, `node scripts/player-data.mjs` (`contract` job).
  Rows a PR changes in `compat.json` are counted against the **merge result**, never `git diff main head` (that diff shows main's own later changes as reverts — two false criticals on 2026-10-05): quote `node scripts/check-compat-revert.mjs`'s «착지 기준 바뀐 행», which also reddens a branch that absorbed main's rows and then wrote their pre-merge values back.
- **Follow-up proposals go in a `docs/worklog/*.json`, or they do not exist.** When a task leaves
  follow-up recommendations (or adopts/declines earlier ones), write
  `docs/worklog/YYYY-MM-DD-<slug>.json` in the same PR. The cockpit 「후속 작업 추천」 panel reads
  `.json` in that directory and nothing else — a proposal left only in prose (`REPORT.md`, the done
  reply, a `.md` worklog) never reaches the screen. Schema below.
- **That rule is *conditional*, and since 2026-12-08 no number re-opens it.** A round that leaves
  no follow-ups owes no worklog — §Proposal threshold makes 0 proposals the normal value, so a
  per-round mandate would force empty worklogs against a standing rule. Say "proposals 0" in the done
  reply instead; that line is what a reviewer can check.

  **The 10-round worklog-coverage re-measure is retired** (it re-opened the mandate decision below
  70%). It counted rounds that *had* proposals, not rounds that broke the rule: every sub-70% answer
  on record found only declared-zero misses — 17 of 17 — and each answer cost a work, a review and
  a merge ticket (`docs/report/0693`). `scripts/check-worklog-coverage.mjs` is deleted, and
  `check-worklog-json.mjs` reddens if it comes back. **Do not restore it, and do not append to
  `docs/worklog-coverage-remeasures.json`, without a ticket that re-opens this** — dozens of landed
  round files still say "run `--record`"; they describe the retired rule.

  **A landed round is one first-parent commit on `main`.** This repo is registered as an
  upstream-sync fork and must *not* squash-merge, so landings arrive as merge commits — count rounds
  with `--first-parent`, or one upstream merge counts thousands of upstream commits as rounds
  (measured: `docs/report/0647` §A).

#### Worklog `.json` schema (2026-08-26)

**Do not invent keys** — these are the ones the consumer (`/api/proposals` → `scanRepoSimple`)
actually reads. Everything else in the file (`schema`, `task`, `title`, `summary`, `changes`,
`verification`, `limits`, …) is free-form: the consumer ignores it, so it is for humans and for
the next task.

| key | type | what the consumer does with it |
|---|---|---|
| `date` | `"YYYY-MM-DD"` | sort axis; must equal the filename's first 10 chars (it falls back to them, so a mismatch makes the sort lie) |
| `proposals[]` | array of objects | one array element = one card. Its `ref` is derived as `<basename>#p<0-based index>` |
| `proposals[].title` `plainSummary` `userBenefit` `why` `tradeoff` `effort` `target` | string | the card body — fill **all seven**; an empty one renders as an empty field |
| `adoptedProposals[]` / `declinedProposals[]` | array of `ref` strings | removes that `ref` from the open recommendations (disposition record) |
| `proposals[].kind` | `"product"` \| `"meta"` (optional) | not read by the consumer; classifies the card. `product` = something a user sees changes; `meta` = checker, guard, census, self-test, ratchet, ledger/doc rule, CI wiring. Omitted = unclassified — **do not backfill past worklogs** |

Locked by `scripts/check-worklog-json.mjs` (run it directly; `engine-contract.yml` runs it on every
PR). It validates every `.json` in `docs/worklog/` and nothing else — **existing worklogs are not
retroactively converted**, and no `.md` sibling is required (wie's worklogs are `.json`-only).

#### Proposal threshold (2026-09-26)

Measured 09-14~24: every adopted proposal spawned **1.40** new ones (highest of 5 repos; above 1 the
chain grows by itself), and 38 of 123 merged PRs did nothing but adopt/decline proposals.

- **0 proposals is the normal value.** Before listing one, answer otterpebble's three questions
  (`otterpebble/.claude/rules/autonomy.md` §제안 등재 문턱): *observed* this round, not a question;
  *actionable now*, not waiting on another landing or a policy call; *not a duplicate* of an open one.
  Any "no" → one line in the done reply, not a card.
- **At most 2 per worklog; census/audit worklogs at most 1** — the rest of the list stays in that
  round's own doc. The 2 is enforced (`check-worklog-json.mjs`, on files a PR adds or grows).
- **A `meta` proposal defaults to 0** unless it changes how battlemonster/KTF/LGT titles run, and
  none at the third generation of a meta chain or later.
- **A proposal a sibling PR already resolved is closed by the round that notices**, in
  `declinedProposals` — keep the ref bare (the consumer matches it verbatim) and put the reason in the
  free-form `"declinedReasons": { "<ref>": "resolved-by #<PR>" }`.
- **A wie proposal another repo implemented is adopted by a wie worklog** — tower settles refs per repo, so
  the implementer's own worklog cannot close it. Name the PR and merge sha in `summary`'s first sentence.

### Git Workflow

**Completion is an open PR, not a merge.** Your task ends when the branch is pushed and the PR is
open awaiting review approval. Merging and branch deletion are a *separate* `-merge` task that runs
only after the review gate approves. This is not a formality: merging your own PR bypasses the
review gate, and this repo has been burned by exactly that five times.

- **Run every task to completion**: branch → commit → push → **open a PR, and stop there**. Do not stop earlier at "changes made" — an unpushed branch or an unopened PR is an unfinished task. But do not go further either.
- **Never merge your own PR**, and never merge on the strength of green CI alone. CI passing is necessary, not sufficient — approval is what authorizes the merge, and it is not yours to grant.
- **Never commit directly to `main`**: always work on a short-lived branch.
- **Leave your branch in place**: deleting it is the merge task's job (see below). Never re-merge or re-PR an already-merged branch.
- **GitHub CLI**: scope `gh` commands with `-R Jun025/wie`.
- **Commit trailer**: end commit messages with the `Co-Authored-By:` trailer.

### For the `-merge` task only

Recorded so the knowledge is not lost — **not** something to do at the end of an implementation task.

- **The landing strategy is not this file's to state.** Read it off the `-merge` ticket's
  `merge_strategy:` frontmatter; the canon for how that is executed is
  `~/orchestrator/templates/merge-ticket.tpl` §4-A — **outside this repo**, like the other reference to
  it above — and the ticket's declaration wins over any procedure written here. For this repo the value is
  `merge` — **never `squash`**: it is a registered upstream-sync fork, so a squash folds the two parents
  into one and the upstream lineage that every realign round rebases its overlay onto is gone, with no
  way back. That cost is measured, not hypothetical — the sibling `rustjava` lost it on four landings
  running. **This file already said so** under §Definition of Done ("registered as an upstream-sync fork
  and must *not* squash-merge"); what used to stand in this spot was a `--squash --delete-branch` recipe
  that contradicted it, and two gate③ rounds had to override the recipe to land correctly.
- **Do not pass `--delete-branch`**, for the reasons that same §4-A measured: the remote branch is deleted by this
  repo's own `deleteBranchOnMerge` setting, so the flag buys nothing, and it *also* deletes the local
  branch — which may be checked out by another session. Leave no stale merged branches behind, but
  `main` and the merged branch can each be held by a different worktree (measured 2026-09-13: both
  `git checkout main` and `git branch -D` refused), and tidying those is that tree's business, not the
  merge round's.

## Incident ledger (사건 대장)

Measured causes. These are narrative on purpose — a rule without its cause gets reverted by the
next person who finds it inconvenient. Do not compress them into the table above.

**Self-merge, five times.** The cause behind §Git Workflow: five landed changes bypassed the
review gate this exact way. The rule is not "merging is discouraged".

**A paths-filtered required check deadlocks the merge forever.** A required check whose triggers
carry a `paths:` filter never reports on a PR that misses those paths — GitHub shows "Expected —
Waiting for status" indefinitely and the merge button never unlocks. That is why
`engine-contract.yml` filters *inside* the job instead. Adding a `paths:` filter to it looks like
an obvious optimization and is the outage.

**`contract` IS a required check — the switch was thrown on 2026-09-17, and this entry has now been
wrong in both directions.** It said "required" while nothing was; it then said "nothing is required"
for about two hours after a ruleset made five checks required. The list below is the one copy, and
`node scripts/check-branch-protection-claim.mjs` diffs it against the live API both ways.

**Run that guard by hand — CI cannot, and the reason is measured, not assumed.** In Actions the
`github.token` gets **403 "Resource not accessible by integration"** on the branch-protection and
rulesets endpoints (run `35181122022`; the guard exited **2 = COULD NOT MEASURE** rather than reading
a 403 as "nothing enforced"), and `permissions: administration: read` does not help because that key
is not grantable — GitHub rejects the workflow at parse time (run `35180786771`, startup_failure).
Wiring it would need a PAT, a different cost class. So it runs where `gh` is the owner: **when you
edit the block below, and when a merge behaves unlike what this section says.**

**It checks the required-check list only.** A ruleset-shape fingerprint (`.github/branch-protection-expected.json`)
was removed 2026-09-26: only the person who can edit the ruleset could trip it, so it was a reseed
chore, not an alarm.

<!-- REQUIRED-CHECKS:BEGIN — scripts/check-branch-protection-claim.mjs diffs this list against
     classic protection ∪ active branch rulesets, both directions. Edit this block, not the prose
     around it; other files point here rather than restating (§Constraints). -->

Required on `main` (repo ruleset **"main protection"**, `enforcement: active`, `~DEFAULT_BRANCH`,
created 2026-09-17T10:17:54+09:00 — rules `deletion`, `non_fast_forward`, `pull_request`,
`required_status_checks`; `bypass_actors: []`; `required_approving_review_count: 0`):

- `contract`
- `build-web`
- `rust_ci (ubuntu-latest, stable)`
- `rust_ci (macos-latest, stable)`
- `rust_ci (windows-latest, stable)`

<!-- REQUIRED-CHECKS:END -->

**Two of those five names measure nothing on a PR.** A PR green on `rust_ci (macos-latest, stable)`
or `rust_ci (windows-latest, stable)` means the job started — on an ubuntu runner since 2026-11-25 — and skipped every step (2026-11-07 — the
names must still report or the merge deadlocks; `rust.yml` header). What those platforms actually
owe is in the weekly run and the hand dispatch — §Definition of Done, "Then read the PR's CI".

**The three signals disagree, and the disagreement is the trap.** Measured 2026-09-17 12:4x:
`branches/main/protection` still answers **404 "Branch not protected"** and `branches/main` reports
`protection.enabled: false` — because **both report classic protection only, and this is a ruleset**.
`protected: true` and `rulesets` → **1 active** are the signals that see it. An earlier round quoted
the first two and concluded "GitHub-enforced required checks: zero" while five were enforced; ask all
three or do not answer the question.

**This is why the always-run wrapper was worth keeping.** Paths-filtering `contract` now deadlocks
every PR that misses the filter — no longer a hypothetical cost on a future switch-on day. The other
four required contexts are safe for the same reason: `rust.yml` and `web.yml` carry **no `paths:`
filter** on their `pull_request` triggers (measured), so all five always report. **Never make
`doc-liveness` required** — it is paths-scoped by design.

**★Never make `pr-audit` required either, and it carries a second reason `doc-liveness` does not.**
`.github/workflows/pr-audit.yml` runs `cargo audit` on PRs that move `Cargo.toml`/`Cargo.lock`
(wired 2026-09-20, `docs/report/0198`; priced in `0185`: p50 17s, and only 2 of the last 60 PRs
would have fired it). It is paths-filtered, so promoting it deadlocks every PR that misses the
filter — that is reason one, the same as above. **Reason two is specific to this check: `cargo
audit` goes red when a NEW ADVISORY IS PUBLISHED, with no change to this repo at all.** A gating
check a stranger can trip overnight is one people route around, and Constraint 5 has already
closed the usual exits (`--ignore`, `continue-on-error`). ★Non-gating here means **"not in the
required list above"**, not `continue-on-error`: the job's exit code stays honest, it simply does
not hold the merge button. The daily `rust-audit.yaml` remains the alarm channel; the PR job only
buys **attribution** — and it cannot see a dependency that turns vulnerable without `Cargo.lock`
moving (a `[patch]` entry or a git `rev` whose content shifts under the same ref).

**The rollout that got applied.** The 2026-07-22 round did the code half and left the settings half
as an explicit human-step — *"★human-step (워커 적용 금지 · repo 설정 변경)"*, ruleset JSON included,
PR-before-merge + required checks with review approval deliberately excluded (a sole-owner repo
deadlocks the moment approvals are required, which is why the live ruleset requires **0** approvals).
Report `0005` recorded it unapplied on 2026-08-02; it sat about eight weeks and was applied
2026-09-17. The whole of it lives in `~/orchestrator/reports/wie-main-branch-protection.done.md` §C —
outside this repo, and outside what any round here can execute.

**`paths-filter` reads paths, not content** (measured in otterpebble's `free-tier.md`, re-confirmed
here 2026-08-05). A comment-only or docs-only edit to a filtered path still fires the workflow.
Concretely: `**/Cargo.toml` is in `publish-artifact.yml`'s `on.push.paths:21`, so a comment-only
`Cargo.toml` change, once merged to `main`, builds a fresh artifact, cuts a GitHub Release, and
`repository_dispatch`es otterpebble. Treat every `Cargo.toml` as deploy-triggering even when your
edit is a comment.

**Exact version pins are deliberate.** `wasm-bindgen = "=0.2.108"` (and `js-sys`/`web-sys`
`=0.3.85`) must match the `wasm-bindgen-cli@0.2.108` CI pin, or the generated glue and the runtime
disagree. `tracing-attributes = "<0.1.29"` is pinned for a no_std compile error.

**The RustJava `[patch]` fork is gone (2026-09-04); the `rev` pin that replaced it is not
arbitrary.** This row used to justify a `[patch]` table pointing at `Jun025/RustJava`, on the
grounds that it "is not stale duplication". That claim was measured and disproven — the fork was a
subset of upstream on every axis it named, frozen at 2026-07-07 (`docs/upstream-realign-verdict.md`
§4). P1 removed it and pinned `dlunch/RustJava@5b84dd1` (§9). **`5b84dd1` is the last rev before
`current_class_loader` goes private and before `invoke_virtual` gains a `class_name` argument (209
call sites)**, so bumping the pin is a design task, not a one-line edit — §8-4⑶ has the cost per
step. Six hardening axes the fork carried do not exist at that rev; the three whose absence
*panics the host* were re-added in `wie_jvm_support/src/hardening.rs`, which wraps method bodies as
they pass through `find_rustjar_class`. **If you move the pin, re-run that module's tests** — they
assert the guards still attach, and a guard that silently stops attaching is how this hardening was
lost the first time.

**`RUST_MIN_STACK=4194304` is not decorative.** Without it `cargo test --all` stack-overflows
rather than failing an assertion. See the four-gates block.

## Reference

### Code Style

Rust 2024. Standard Rust naming and hygiene otherwise; repo-specific points:

- **Errors**: `wie_util::Result<T>` / `WieError`, propagated with `?`. No panics in library code.
- **Async**: `async-trait` for async trait methods.
- **Imports**: grouped std/alloc → external → local → workspace, alphabetized.
- Never suppress a type error instead of fixing it.

### Layout

One Cargo workspace (the engine) plus a Cloudflare Pages web service embedding it as WASM. Nothing
above the engine reaches back into it.

- `wie_util` — `Result`/`WieError`, byte read/write helpers. Bottom of the stack.
- `wie_backend` — host-abstraction boundary: `Platform`/`Screen`/`AudioSink`/`Filesystem`/`Database`, canvas, executor, event queue.
- `wie_core_arm` — ARM32 emulation + the `data/binary_patches.toml` per-game patch table.
- `wie_jvm_support` — bridge onto the pinned RustJava JVM; also `hardening.rs`, the null guards that pin does not carry.
- `wie_wipi_c`, `wie_wipi_java`, `wie_midp`, `wie_skvm` — the emulated API surfaces.
- `wie_ktf`, `wie_lgt`, `wie_skt`, `wie_j2me` — per-carrier entry points (`wie_ktf`/`wie_lgt` hold the heavy reverse-engineered runtimes).
- `wie_cli` — native host (also `wie_validate`, a headless triage runner); `wie_featurephone` — browser host, empty library off `wasm32` (Constraint 7; renamed from `wie_web` 2026-09-11 — upstream uses that name).
- `wie_identify` — which game a file is, without booting it; the one place `contentKey` is computed (its binary writes `compat.json`'s, the browser's `identify()` export returns it).
- `web/`, `functions/`, `migrations/`, `scripts/`, `docs/`, `data/`, `fonts/`, `test_data/` — non-Rust surfaces.

**Full map: `docs/architecture.md`** — layer diagram, a role for every crate, and what each
non-Rust directory holds. Read it to find where something lives.

### Agent Environment

**ponytail** is active in **`full` mode** — keep it there, do not switch to `ultra`. Its job is to
cut over-engineering and it treats anything unstated as out of scope, so the **Constraints table
above is the explicit do-not-cut list**: a finding that lands on one of those rows is a false
positive. `/ponytail-audit` output is a *report*; applying it is a separate, ticketed change.

**MCP servers: none are registered** (measured 2026-08-05 — `claude mcp list` reports none and
`mcpServers` is empty in `~/.claude.json`, `~/.claude/settings.json`, and both `$CLAUDE_CONFIG_DIR`
files). Earlier revisions of this file claimed three were available at user scope; they are not.
Navigate with `Glob`/`Grep`/`Read` and `docs/architecture.md`, and check external crate APIs
against the source in `~/.cargo` rather than guessing — a wrong signature costs a full rebuild.
`.serena/` in the tree is residue from when serena *was* registered; it is git-ignored, do not
commit it.
