#!/usr/bin/env bash
# Builds out/dunoe-survival.jar — the recipe is shared: ../arcade-common/build-game.sh
exec "$(dirname "$0")/../arcade-common/build-game.sh" "$(dirname "$0")" dunoe-survival
