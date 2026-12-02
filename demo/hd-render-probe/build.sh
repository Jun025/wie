#!/usr/bin/env bash
# Builds out/hd-render-probe.jar (no render-scale line: drawn as every title is) and, from the same classes,
# out/hd-render-probe@<k>x.jar for k = 2 3 4 — the manifest plus `Otterpebble-Render-Scale: <k>`, nothing else.
# The pair is the off/on comparison of the engine's render scale (wie-j2me `RENDER_SCALE_KEY`).
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
"$here/../arcade-common/build-game.sh" "$here" hd-render-probe
if [[ -n "${JAVA_HOME:-}" ]]; then bin="$JAVA_HOME/bin"; else bin=/opt/homebrew/opt/openjdk@17/bin; fi
for k in 2 3 4; do
  { cat "$here/MANIFEST.MF"; echo "Otterpebble-Render-Scale: $k"; } > "$here/out/MANIFEST@${k}x.MF"
  "$bin/jar" --create --file "$here/out/hd-render-probe@${k}x.jar" --manifest "$here/out/MANIFEST@${k}x.MF" \
    --date 2026-01-01T00:00:00Z -C "$here/out/classes" .
  shasum -a 256 "$here/out/hd-render-probe@${k}x.jar"
done
