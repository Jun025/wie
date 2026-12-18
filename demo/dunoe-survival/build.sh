#!/usr/bin/env bash
# Builds out/dunoe-survival.jar — the recipe is shared: ../arcade-common/build-game.sh
# First the one check that needs no build: a check that runs a game outside PlayCheck is red (check-direct-calls.sh).
"$(dirname "$0")/check-direct-calls.sh" || exit 1
exec "$(dirname "$0")/../arcade-common/build-game.sh" "$(dirname "$0")" dunoe-survival
