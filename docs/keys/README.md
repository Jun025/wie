# docs/keys — key scripts for `wie_validate --inject --keys`

One file is one path to a screen: key names and gaps, never game bytes. Grammar: `--keys` in `wie_validate --help`.
A file whose name carries a title's sha256 first 12 is what `scripts/report-repro.mjs run` plays for that title.
`scripts/intake-verify.mjs` judges that title under such a file when it is called without `--keys` — only one that says `# reaches: play` (below), the first such in name order, on the clock `clock.tsv` lists the title under; `verify.json` `play.recipe_source` · `play.clock_from` say so.

## `# reaches: play` — the one line that lets the judging tool use a script unasked

Most scripts here end on a menu, a help page or the screen a player reported. `intake-verify.mjs` runs its generic keys after a script and counts never-seen screens as play, so a script that parks the title in a menu would make it read `playable` with no play in the run (review of PR 794: a listed title did). It therefore uses, unasked, only a script with a comment line of its own that says `# reaches: play`; a title with none is judged under the generic keys.
**Who writes that line, on what:** the lane that replayed the script (`intake-verify.mjs <bundle> --keys <script>`, or `play-step.mjs`), after opening that run's frames and seeing that the script's last screen is the title being played — a field, a match, a stage; not a menu, a help page, a dialog or a story page.

## `# needs: save` — a path that does not start from a first start

A script that walks from a save (이어하기 on a slot a first start does not have) says so in a line of its own: `# needs: save`. A report's bundle brings the player's save and `report-repro.mjs run` plays the script with it; a queue bundle is the game file alone, so `intake-verify.mjs` passes such a script over and takes the title's next one, or the generic keys. A save the game file itself carries is no need: write nothing.

Both lines are read loosely in case and in the blanks around `#` and `:`, and no further. A comment line whose first word is `needs` or `reaches` and that is not one of the two (`# needs save`, `# reaches: menu`) stops `intake-verify.mjs` from using that script, and it says so on stderr — so begin a line of prose with another word.

## `clock.tsv` — which clock a title's headless runs use (`docs/report/0738`)

`<sha12>\t<emulated|wall>\t<why>`, one title a line. `report-repro.mjs run` puts an `emulated` title on `--emulated-clock` without being asked and plays its script here whole; the weekly `scripts/regression-census.sh` runs that title's long run there. A `wall` row says which script did not arrive and why; a title with no row was never checked and stays on the wall clock.
To add or move a row: replay every script of the title three times — `node scripts/key-replay-stability.mjs run <out dir> --game <file>=<script> --runs 3 --emulated-clock`, then `table <out dir>` — and open the last frame. `emulated` needs 3/3 `same pixels` on the screen the script's header names, with no `--boot-secs` on the command line: a boot wait goes into the script as a leading `WAIT`.

## Writing a script for `--emulated-clock` (measured in `docs/report/0734`)

1. A gap is wall seconds by default, and a busy host stretches the title but not the gap: the same file lands on another screen and still says PASS.
2. Under `--emulated-clock` a gap is seconds of a clock that moves 50 µs per clock read and 16 ms per paint (`--clock-step-us`, `--clock-paint-us`) — the same run every time, frame for frame under `WIE_AOT=off`.
3. Write it one look at a time: `node scripts/play-step.mjs <game file> --keys <script> --append "OK:3"` replays the whole script on that clock and prints the last frame's path, its hash and whether the screen moved. The first look takes no key: `--append "WAIT:5"`. A bundle directory stands for its file — a queue bundle's `game.bin` too, run under the name `intake-verify.mjs` judges it under. A run the engine ended on an error is rc 1 and adds no key.
4. A key that changed nothing (`"changed":false`) stays in the file — delete its line by hand before the next step.
5. Waiting costs emulated seconds, not wall time, so give each key 2–3 s; a title that draws without sleeping pays 16 ms a frame instead.
6. A script is timed on one clock: say which in its header, and replay it there — `wie_validate --inject --emulated-clock --keys <script> <game>`, `report-repro.mjs run <bundle> --keys <script> --emulated-clock`, or `intake-verify.mjs <bundle> --keys <script> --emulated-clock`.
7. `--timeout`, `--boot-secs`, `--shot-every` and `--restart-at` count the same clock; nothing bounds the wall time but `--max-ticks` and the caller's kill timer.
8. How often it lands: `node scripts/key-replay-stability.mjs run <out dir> --game <file>=<script> --emulated-clock [--load 30]`, then `table <out dir>`.
