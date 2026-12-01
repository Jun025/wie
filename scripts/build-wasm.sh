#!/usr/bin/env bash
#
# Reproducible wasm build for the wie web frontend.
#
# 0. bundle the soundfont prelude (spessasynth_core → one IIFE) that the audio worklet carries
# 1. compile the wie_featurephone cdylib for wasm32 with [profile.featurephone] (build.rs embeds the prelude)
# 2. run wasm-bindgen (--target web) to emit the ES-module glue + bindings wasm
# 3. optionally shrink with wasm-opt if binaryen is installed
#
# Output lands in web/src/wasm/ which the Vite app imports. The generated files
# are build artifacts and are git-ignored.
#
# Prerequisites:
#   rustup target add wasm32-unknown-unknown
#   cargo install wasm-bindgen-cli --version 0.2.108   # must match Cargo.lock
#   (optional) brew install binaryen / npm i -g binaryen   # for wasm-opt
#   the root devDependencies (spessasynth_core, esbuild) — installed here with `npm ci` if absent
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT"

OUT_DIR="web/src/wasm"
WASM_IN="target/wasm32-unknown-unknown/featurephone/wie_featurephone.wasm"

echo "==> soundfont prelude (docs/worklog/2026-09-28-featurephone-soundfont-lazy-load.json)"
# Not optional: an artifact without it silently loses the soundfont, and check-engine-contract.mjs
# fails such an artifact (contract soundfontPrelude). The two devDependencies are exact-pinned.
if [ ! -d node_modules/spessasynth_core ] || [ ! -d node_modules/esbuild ]; then
  echo "==> npm ci (root devDependencies for the prelude)"
  npm ci --no-audit --no-fund
fi
PRELUDE="$REPO_ROOT/target/wie-soundfont/soundfont_prelude.js"
node scripts/build-soundfont-prelude.mjs "$PRELUDE"
export WIE_SOUNDFONT_PRELUDE="$PRELUDE"

echo "==> cargo build (wasm32, profile featurephone)"
# `[profile.featurephone]` (Cargo.toml): fat LTO, and opt-level "s" on the Java class-table crates only.
# Against `--release` the artifact is a third smaller with the browser speed watch unmoved (docs/report/0617).
cargo build --target wasm32-unknown-unknown --profile featurephone -p wie_featurephone

echo "==> wasm-bindgen"
# --out-name stays wie_web ON PURPOSE: the artifact pair wie_web.js +
# wie_web_bg.wasm is the featurephone consumer contract
# (docs/contracts/featurephone-engine-contract.json "files" /
# "glueFetchesWasmByName") — otterpebble's receiver and the web shell fetch
# them BY NAME. The 2026-09-11 crate rename (wie_web -> wie_featurephone,
# upstream collision) deliberately did not touch the artifact names; renaming
# them is a coordinated wie+otterpebble contract change.
wasm-bindgen --target web --out-dir "$OUT_DIR" --out-name wie_web "$WASM_IN"

# wasm-opt is optional. An OLD binaryen can fail to parse wasm emitted by a
# recent rustc/wasm-bindgen ("Fatal: error parsing wasm"), so we optimize into a
# temp file and only swap it in on success — a failure ships the (larger but
# valid) unoptimized bundle instead of breaking the build.
if command -v wasm-opt >/dev/null 2>&1; then
  echo "==> wasm-opt -Oz"
  if wasm-opt -Oz --enable-bulk-memory --enable-nontrapping-float-to-int \
      -o "$OUT_DIR/wie_web_bg.opt.wasm" "$OUT_DIR/wie_web_bg.wasm"; then
    mv "$OUT_DIR/wie_web_bg.opt.wasm" "$OUT_DIR/wie_web_bg.wasm"
  else
    echo "==> wasm-opt failed (old binaryen?) — shipping unoptimized wasm"
    rm -f "$OUT_DIR/wie_web_bg.opt.wasm"
  fi
else
  echo "==> wasm-opt not found, skipping (optional)"
fi

echo "==> done. bundle:"
ls -la "$OUT_DIR"
