## [2026-12-02] 측정 빚 셋 — `AGENTS.md` 여유 21줄 · R ≠ B 색 픽스처(채널 순서 검사) · 표출 경로 계측을 저장소 안으로 (wie-fpperf-measurement-debt-agents-md-headroom-rb-color-fixture-and-b1-probe-in-repo)

**무엇을**: fpperf 검수 둘(#654 · #658)이 «다음 회차가 밟는다» 고 남긴 셋을 닫았다. 엔진 코드(`*.rs`)는 건드리지 않았다.

- ⑴ `AGENTS.md` 850줄(상한 850 · 여유 0) → **829줄(여유 21)**. 상한 값은 그대로다. 근거 문단 셋을 이 문서의 §A · §B · §C 로 옮기고 규칙과 가리키는 줄만 남겼다.
- ⑵ `contract-roundtrip.mjs` 에 **시나리오 C-rgb** — 순수 빨강 · 순수 파랑 사각형을 그리는 셋째 jar(`make-draw-fixture.mjs` 의 `colorFixtureJar()`)를 띄워 캔버스의 RGBA 를 값 그대로 대조한다. `WebScreen::paint` 가 R 과 B 를 바꾸면 red 다(§2).
- ⑶ `scripts/present-path-instrument.mjs`(새 파일) + `audio-probe.mjs` 의 `presentPath` · `--isolated` — B1 이 git 밖 `instr.py` · `probe.mjs` 로 쟀던 `present_path_us_per_paint` · `present_alloc_bytes_per_paint` 를 저장소의 도구로 잰다. 그 도구로 B1 의 두 표본을 다시 재서 맞췄다(§3).

**왜**: #654 검수 N4(`AGENTS.md` 에 한 줄을 더하는 다음 PR 은 `contract` 가 red) · #658 검수 발견 3(채널 교환을 잡는 커밋된 검사가 없다) · 발견 5(새 지표를 재는 도구가 저장소 밖이라 F1 재점검이 서술만 보고 다시 짜야 한다).

**사용자 영향**: 없다. 시험 · 계측 도구 · 문서만 바뀌었고 제품 빌드에 들어가는 바이트는 그대로다. `docs/player-updates/` 는 쓰지 않았다.

### 1. `AGENTS.md` 여유

- `wc -l AGENTS.md`: 전 **850** → 후 **829**. `engine-contract.yml` 의 `cap=850` 은 손대지 않았다(그 주석의 «frozen meta 절이 줄면 상한을 내려라» 도 이 회차의 몫이 아니다 — 티켓이 값 변경 0 을 걸었다).
- 옮긴 것(원문 그대로 아래 부록에 · 합 40줄 → 남긴 문단 13줄 · 순 −27):
  - §A — worklog coverage 의 `--first-parent` 실측과 기준선 · «왜 10 · 왜 70»(20줄 → 5줄). 규칙의 값(10회차 · 70% · `92c25276` · first-parent)과 «upstream-sync 포크라 squash 금지» 문장은 `AGENTS.md` 에 남겼다 — «For the `-merge` task only» 가 그 문장을 인용한다.
  - §B — 2026-09-07 `--expect-last-frame` 결정의 재개 조건 셋(11줄 → 4줄 · 조건 셋은 요지로 남겼다).
  - §C — `docs/worklog-coverage-remeasures.json` 이 원장 목록에 있는 둘째 이유(이미 닫힌 권한 공백의 경위 · 9줄 → 4줄). union · 순서 규칙은 남겼다.
- 더한 것: 새 도구의 local-only 항 한 문단(+6줄). 그래서 850 − 27 + 6 = 829.
- `scripts/check-worklog-coverage.mjs` 머리 주석 한 문장을 맞췄다(«`AGENTS.md` 가 why 를 쥔다» → «규칙은 `AGENTS.md`, why 는 이 문서 §A»). 코드는 그대로다.
- `AGENTS.md` 를 읽는 검사기: `check-doc-liveness-parity.mjs` OK(26줄) · `check-engine-runner-fixtures.mjs` OK · `check-branch-protection-claim.mjs` OK · `dod_ci_parity`(`cargo test --all` 안)는 §4.

### 2. R ≠ B 색 픽스처 — 시나리오 C-rgb

- 종전 공백: 커밋된 픽스처가 그리는 색은 초록(`0x00ff00`) · 흰색 · 검정뿐이라 R 과 B 를 바꿔도 값이 같다. `contract-roundtrip` 의 시나리오 C 는 검정이 아닌 픽셀 «수» 만 센다.
- 더한 것: `make-draw-fixture.mjs` 에 `SWATCHES`(`0xff0000` @ (64,0) · `0x0000ff` @ (72,0) · 8×8) 와 `colorFixtureJar()`. `draw_j2me` 와 같은 게스트에 `setColor` + `fillRect` 두 쌍을 `paint()` 끝에 더한 셋째 jar 다. 메모리에서만 만들어 왕복 검사가 내어 준다(디스크 · `test_data/` 에 안 쓴다 — `wie_validate` 에는 채널 순서가 틀릴 캔버스가 없다).
  - 빨강 · 파랑 둘이면 R↔B 만이 아니라 채널 순열 다섯 전부가 잡힌다(둘 다 제자리인 순열은 G 도 제자리다).
  - `draw_j2me.jar` · `text_j2me.jar` 는 바이트 그대로다 — 고치기 전 생성기와 md5 앞 12자 대조: `499b6bbbbc86` · `582ee69f19df` 로 같다. 그래서 커밋된 `test_data/draw_j2me.zip` 과 기존 픽셀 수 단언은 움직이지 않는다.
- 검사: 각 사각형 한가운데 픽셀을 `getImageData` 로 읽어 `[R, G, B, 255]` 와 정확히 대조한다(뒤 캔버스가 불투명이라 반올림 여유가 필요 없다).
- **개악 대조**(이 브랜치의 wasm 을 `build-slot run -- bash scripts/build-wasm.sh` 로 지어 `build-slot run -- node scripts/contract-roundtrip.mjs`):
  - 깨끗한 트리: rc=0 · 82 ✓ · `✓ C-rgb: the guest's 0xff0000 square reaches the canvas as that colour — rgba(255,0,0,255) at (68,4), expected rgba(255,0,0,255)` · `✓ C-rgb: the guest's 0x0000ff square … — rgba(0,0,255,255) at (76,4), expected rgba(0,0,255,255)`.
  - 개악(`screen.rs` 의 `pixel.copy_from_slice(&[color.r, color.g, color.b, 0xff])` → `&[color.b, color.g, color.r, 0xff]` · wasm 다시 지음): **rc=1** · 80 ✓ · `✗ C-rgb: the guest's 0xff0000 square … — rgba(0,0,255,255) at (68,4), expected rgba(255,0,0,255)` · `✗ C-rgb: the guest's 0x0000ff square … — rgba(255,0,0,255) at (76,4), expected rgba(0,0,255,255)`.
  - 그 개악 빌드에서 나머지 80항은 전부 ✓ 였다 — 검수가 읽어서 적은 공백을 실측으로 확인한 값이다.
- CI: `scripts/contract-roundtrip.mjs` · `scripts/make-draw-fixture.mjs` 는 `engine-contract.yml` 의 engine 필터 안이라 이 PR 에서 `contract` 잡이 wasm 을 짓고 왕복 검사를 돈다. `publish-artifact.yml` 의 `on.push.paths` 에는 없어 착지가 엔진 릴리스를 세우지 않는다.

### 3. 표출 경로 계측 — 저장소의 도구로

- **`scripts/present-path-instrument.mjs <스크래치 트리>`** — `instr.py` 를 옮긴 것(Python 을 늘리지 않으려 node 로). 그 트리의 `wie_featurephone/src` 에 세는 할당자 + `performance.now()` 도장(`present_probe.rs`)을 더하고 `paint` 를 `begin · paint_inner · end` 로 감싼다. 매 페인트 `globalThis.__wiePresentProbe` 에 누적값을 싣는다.
  - 기본 빌드에 안 섞이는 방법 = **별 스크립트**다(feature 플래그가 아니다). 플래그는 `wie_featurephone/**` 와 `Cargo.toml` 을 건드려 착지가 엔진 릴리스를 세우고, 제품 소스에 계측 호출이 남는다. 이 스크립트는 자기가 사는 트리는 거부한다(rc=2).
  - 소스 문자열에 닻을 내린다. `paint` 가 바뀌어 닻이 안 맞으면 어느 닻인지 대고 실패한다. `selftest`(13항)가 «지금 트리의 `paint`» 와 «0626 앞의 `paint`» 두 꼴에 패치가 맞는지 본다 — 전/후 짝을 재려면 둘 다 맞아야 한다. ★`selftest` 는 손으로 돈다(CI 배선 0 — `paint` 를 고치는 제품 PR 을 계측 도구가 막게 하지 않으려는 것이다. 값은: 쓰려는 날 닻이 안 맞으면 그날 고친다).
- **`scripts/audio-probe.mjs`** — 탐침은 새로 두지 않았다. `probe.mjs` 의 실행 루프가 `audio-probe` 의 것이었으므로, 그 결과에 `presentPath`(장당 µs · 구간별 µs · 할당 바이트 · 횟수 · 틱 안 몫)를 더하고 표에 한 줄을 냈다. 계측 빌드가 아니면 `null` 이고 줄도 없다.
  - `--isolated`(새 옵션 · 기본 꺼짐): 페이지를 cross-origin isolated 로 내어 `performance.now()` 가 100 µs 가 아니라 5 µs 로 선다. B1 의 방법이 그랬다. 기본을 바꾸지 않은 것은 기준선 시트의 값이 isolated 가 아닌 페이지에서 나왔기 때문이다.
  - 곁들인 수정: `--help` 가 머리 주석을 «센 줄 수» 로 잘라 문단 중간에서 끊기던 것(#654 검수 N1)을 «첫 비주석 줄 앞까지» 로 바꿨다 — 이 회차가 머리에 줄을 더해 다시 끊길 자리였다.
- **쓰는 법**(`AGENTS.md` «Web-surface commands» 의 local-only 목록에 한 문단 · 스크립트 머리에 전체):

  `S=$(mktemp -d) && git archive <rev> | tar -x -C "$S"` → `node scripts/present-path-instrument.mjs "$S"` → `(cd "$S" && build-slot run -- bash scripts/build-wasm.sh)` → `node scripts/audio-probe.mjs --json --isolated --secs 30 --wasm "$S/web/src/wasm" --wasm <다른 빌드> <게임 파일>`. µs 는 벽시계라 한 번의 호출 안에서 같이 뜬 빌드끼리만 견준다. 바이트 · 횟수는 부하에 안 흔들린다.
- **재현** — 스크래치 worktree 하나에서 세 rev 를 차례로 계측해 지었다(각 `build-slot run` 1건 · rc=0 셋): `base` = `105b5c54c`(B1 회신의 «main» 열 · 0626 앞) · `head` = `37e071e4`(B1 의 head) · `main` = `7c3d710d8`(지금의 `origin/main`). 표본 둘 × 빌드 셋을 같은 순간에(브라우저 3개) · 30 s · 2회 · `build-slot run --long` 1건 · load1 19.5 · 16.6.

| 표본 | 값 | base(회별) | head(회별) | Δ%(회별) | main(회별) | B1 회신(main → 브랜치 · 회별) |
|---|---|---|---|---|---|---|
| `bf5b031018aa` | µs/paint | 337.2 · 351.7 | 192.3 · 192.6 | −43.0 · −45.2 | 194.8 · 206.5 | 357.1 · 354.6 → 194.0 · 195.2 |
| | 변환 µs | 260.8 · 265.9 | 112.2 · 114.1 | | 114.4 · 122.4 | 259.7 → 116.5(핀 → 브랜치 평균) |
| | 할당 B · 회 / paint | 1,228,800 · 4 | 1,650 · 1 | | 1,653 · 1 / 1,644 · 1 | 1,228,800 · 4 → 1,653 · 1 |
| | paints | 443 · 445 | 445 · 445 | | 443 · 449 | 446 → 444(계측 없는 빌드) |
| `155972cac664` | µs/paint | 455.3 · 453.5 | 200.7 · 210.8 | −55.9 · −53.5 | 202.7 · 205.8 | 483.8 · 474.8 → 222.1 · 227.4 |
| | 변환 µs | 383.2 · 380.7 | 130.1 · 130.6 | | 131.6 · 129.0 | 392.4 → 136.0(핀 → 브랜치 평균) |
| | 할당 B · 회 / paint | 615,727 · 2 / 615,747 · 2 | 1,628 · 1 / 1,640 · 1 | | 1,474 · 1 / 1,484 · 1 | 615,904 · 2 → 1,640 · 1 |
| | paints | 463 · 456 | 460 · 452 | | 598 · 586 | 455.5 → 456.5(계측 없는 빌드) |

  - 할당 바이트 · 횟수는 B1 회신과 맞는다(`bf5b031018aa`: 전 1,228,800 B · 4회가 바이트까지 같고 후 1,650 ↔ 1,653). 평균 바이트가 몇 바이트 다른 것은 첫 페인트에 쥔 버퍼를 한 번 키운 몫을 paints 로 나누기 때문이다.
  - µs 는 같은 범위이고 감소율이 겹친다(이 회차 −43 ~ −56% ↔ B1 회신 −41 ~ −54%). 절대값이 5 ~ 10% 낮은 것은 부하(load1 17 ~ 20 ↔ B1 의 23 ~ 82)와, `audio-probe` 가 `putImageData` 하나만 감싸고 B1 의 탐침은 `new ImageData` · `drawImage` 까지 감쌌던 차이다.
  - `main` 열: 0626 뒤로도 값이 유지된다(192 ~ 211 µs). `155972cac664` 의 paints 가 598 · 586 으로 는 것은 0626 뒤 다른 착지분의 몫이고 이 회차가 가르지 않았다 — 평균 할당 바이트가 1,474 로 내려간 것도 같은 버퍼 한 번을 더 많은 paints 로 나눈 값이다.
  - 기준선 시트의 `present_ms_per_1000_paints`(= `putImageData` 안)는 세 빌드에서 29.5 ~ 37.6 µs/paint 로 같다 — 그 자로는 이 차이가 안 보인다는 B1 회신 그대로다.

### 4. 게이트

- 네 게이트 + beta(각 `build-slot run --` · 레인 트리): `cargo fmt --all -- --check` rc=0 · `cargo clippy --all -- -D warnings` rc=0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` rc=0 · `RUST_MIN_STACK=4194304 cargo test --all` rc=0(78 스위트 · 1111 passed · 0 failed · `dod_ci_parity` 포함) · `cargo +beta clippy --all -- -D warnings` rc=0. 그 뒤의 변경은 이 문서와, 연번을 0646 → 0647 로 옮기며 고친 가리키는 줄의 숫자뿐이다(#678 이 0646 을 먼저 잡았다).
- `node scripts/check-engine-contract.mjs`: `OK — engine surface matches the pinned featurephone contract.` · `node scripts/contract-roundtrip.mjs` rc=0(82 ✓ · §2).
- `node scripts/present-path-instrument.mjs selftest`: 13항 all passed · `node scripts/fpperf-sheet.mjs selftest` 18/18 · `node scripts/perf-watch.mjs selftest` 37/37(둘 다 `audio-probe` 의 JSON 을 읽는 쪽이다).
- `node scripts/check-docs-report-serial.mjs`: OK(중복 0 · 열린 PR claim 충돌 0) · `node scripts/check-doc-liveness-parity.mjs` OK.
- 엔진 러너 블록(`wie_validate`)은 돌리지 않았다 — `*.rs` 변경 0 이고 디스크의 픽스처(`test_data/`)도 그대로다.

### 5. 한계 · 하지 않은 것

- 재현은 표본 둘 · 2회 · 호스트 1대(headless Chromium)다. B1 의 여덟 표본 전부를 다시 재지 않았다(티켓이 1판을 요구했다).
- `fpperf-sheet.mjs` 는 `presentPath` 를 읽지 않는다 — 그 시트의 `run` 은 계측 없는 빌드를 스스로 짓는다. F1 이 B1 의 새 지표를 다시 잴 때는 §3 의 순서로 계측 빌드를 따로 지어 `audio-probe --json` 의 `presentPath` 를 읽는다.
- `present-path-instrument.mjs selftest` 는 패치가 «맞게 들어가는가» 까지만 본다. «컴파일되는가» 는 실제로 지어야 안다(이 회차는 세 rev 에서 지었다).
- C-rgb 는 J2ME 게스트(`JavaImageBuffer` · ARGB)의 한 길이다. 16bpp 판(RGB565)의 채널 순서는 `canvas.rs` 의 전수 시험(#658)이 따로 쥔다 — `WebScreen::paint` 는 두 길 모두 같은 줄을 지난다.
- 스크래치 worktree 는 지웠다. 측정 원자료(sha12 만 · 게임 경로 없음)와 왕복 로그 둘은 회신의 증적 디렉터리에 뒀다.

**남긴 것**: 후속 제안 0 — worklog 없음(§Proposal threshold · 0건이 정상값).

### 6. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 더하거나 고친 7파일 · 모집단 470 stem): **유입 29건(BOUNDED) + 판단 필요 3건(SUFFIX-ATTACHED).** 게임 제목은 0건이다(29 · 3 가운데 8 · 1 은 stem 을 나열한 이 절 자신이다 — 이 절을 쓰기 전의 값은 21 · 2) — 걸린 stem 열 개(`draw_j2me` · `helloworld_ktf` · `helloworld_lgt` · `keydraw_ktf` · `keydraw_lgt` · `pace_j2me` · `resize_draw_ktf` · `resize_ktf` · `resource` · `text_j2me`)가 전부 이 저장소에 커밋된 픽스처 파일의 이름이다(`git ls-files` 로 열 개 다 확인). 다른 레인들이 `game_lab/` 아래에 둔 스크래치(저장소 사본의 `test_data/` · 픽스처별 측정 파일)가 모집단에 섞여서 나온 값이고(0626 §11 이 같은 일을 적었다), 그 스크래치는 살아 있는 레인의 것이라 지우지 않았다. 판단 필요 3건은 셋 다 `resource` 다(`resources/` 경로 · `resourceName` 변수 — 종전부터 있던 줄 — 과 이 문장). 표본은 sha12 로만 적었다.

### §A. worklog coverage — `--first-parent` 의 실측 · 기준선 · «왜 10 · 왜 70» (`AGENTS.md` «Landing paperwork» 에서 옮김 · 원문 그대로)

**`--first-parent` is load-bearing in every one of the script's three counts, and the definition says "first-parent", not
"squash".** This repo is registered as an upstream-sync fork and must *not* squash-merge, so
landings arrive as merge commits: PR #69 landed that way on 2026-09-03. Without the flag the
commands walk every reachable commit — branch commits and, once upstream is merged, thousands of
upstream commits — and count them as "rounds". Measured on 2026-09-04, one landed merge already
moved the unflagged answer to **6/5 = 83.3%**, and simulating a single `upstream/main` merge
takes it to **204/7 = 3.4%**, below the 70% line in one round. The window breaks the same way:
7 of its top 10 become upstream commits, so `OLD` stops being the 10th landed round.

**Never let the window reach past `92c25276`** — the 19 rounds before it are 0/19 by
construction and would trip the rule on history. Baseline 2026-09-04: **5/5 = 100%**; only 5
rounds exist since the convention, so the first re-measure is due at round 10.
That first re-measure ran on schedule (round 13, **10/10 = 100%**) and is recorded in
`docs/worklog-coverage-remeasures.json` — read the numbers there, not here; this paragraph is the
baseline it started from.
*Why 10*: the original denominator was **3**, where one round moves the number 33pp and no
threshold separates a habit from a coincidence; 10 rounds is ≈20 days at the measured cadence
(15 landed rounds in the 30 days to 2026-09-04). *Why 70 and not higher*: the count above is
mechanical but the obligation is conditional — a round that left no follow-ups owes no worklog
and still counts as a miss, so a tighter line fires on rounds that obeyed.

### §B. 2026-09-07 `--expect-last-frame` 결정의 재개 조건 (`AGENTS.md` «The four gates» 에서 옮김 · 원문 그대로)

For the 2026-09-07 `--expect-last-frame` decision:

**Reopen this if any of three things happen** — otherwise a later round will re-propose it from the
same starting point. First and most likely: **a blank-screen regression lands in the window E+F
structurally cannot see** — after the last key assertion, where the loop has already broken. It will
not arrive as a CI failure, by construction; it arrives from the local runner line above, or from
someone running a game, and *that* is the signal to re-price the delta. Second: `HeadlessScreen`
stops being a pure sink, which would open the host axis too. Third: the shipped native host
(`wie_cli`'s `WindowHandle`) needs covering — **note that promoting this flag would not do that
either**, since it exercises `HeadlessScreen`, not `WindowHandle`. That host is covered by neither
net today, and saying so is the honest version of "the local runner is enough".

### §C. `docs/worklog-coverage-remeasures.json` 이 원장 목록에 있는 이유 (`AGENTS.md` «Landing paperwork» 에서 옮김 · 원문 그대로)

**`docs/worklog-coverage-remeasures.json` is on that list for the same reason, plus one of its
own.** It is append-only evidence, so union is the only correct resolution — taking one side drops
a recorded measurement, and the checker reads `measurements.at(-1)`, so order is load-bearing too.
The other reason *was* authority: until 2026-09-21 the merge contract's enumeration named
`docs/worklog/**`, and this file is a *sibling* of that directory, not inside it — so a gate③
round that had to discharge an overdue re-measure (see below) had no rule there saying it may
touch the file, which is exactly the gap that left `main` red on 2026-09-07. **That half is
closed**: the enumeration quoted above now names this file itself. The union reason is not, and
it is why the line stays.

<!-- corpus-name-inflow v1 subjects=7 tree=5c7274612453b916 B=82/29 P=0/0 S=5/3 -->
