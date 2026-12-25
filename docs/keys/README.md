# docs/keys — key scripts for `wie_validate --inject --keys`

One file is one path to a screen: key names and gaps, never game bytes. Grammar: `--keys` in `wie_validate --help`.
A file whose name carries a title's sha256 first 12 is what `scripts/report-repro.mjs run` plays for that title.

## Writing a script for `--emulated-clock` (measured in `docs/report/0734`)

1. A gap is wall seconds by default, and a busy host stretches the title but not the gap: the same file lands on another screen and still says PASS.
2. Under `--emulated-clock` a gap is seconds of a clock that moves 50 µs per clock read and 16 ms per paint (`--clock-step-us`, `--clock-paint-us`) — the same run every time, frame for frame under `WIE_AOT=off`.
3. Write it one look at a time: `node scripts/play-step.mjs <game file> --keys <script> --append "OK:3"` replays the whole script on that clock and prints the last frame's path, its hash and whether the screen moved. The first look takes no key: `--append "WAIT:5"`.
4. A key that changed nothing (`"changed":false`) stays in the file — delete its line by hand before the next step.
5. Waiting costs emulated seconds, not wall time, so give each key 2–3 s; a title that draws without sleeping pays 16 ms a frame instead.
6. A script is timed on one clock: say which in its header, and replay it there — `wie_validate --inject --emulated-clock --keys <script> <game>`, `report-repro.mjs run <bundle> --keys <script> --emulated-clock`, or `intake-verify.mjs <bundle> --keys <script> --emulated-clock`.
7. `--timeout`, `--boot-secs`, `--shot-every` and `--restart-at` count the same clock; nothing bounds the wall time but `--max-ticks` and the caller's kill timer.
8. How often it lands: `node scripts/key-replay-stability.mjs run <out dir> --game <file>=<script> --emulated-clock [--load 30]`, then `table <out dir>`.
