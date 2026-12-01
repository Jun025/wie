## [2026-12-02] 전수 실행(C1) — probe 429판은 지원 현황과 전부 같다 · long 27판 · progress 12판(의심 1) · 남은 판은 재개 목록으로 (wie-fpperf-c1-full-corpus-census-run-all-axes)

**무엇을**: 캠페인 시작 핀의 엔진(`ff11f27f0` · 해석기 `WIE_AOT=off`)의 판별 기록과 프레임을 검수(C1a ~ C1c)가 읽을 한 디렉터리에 모았다. 측정 전용이다 — 엔진 · 스크립트 · `compat.json` 은 한 줄도 바꾸지 않았고, 이 PR 이 더하는 것은 이 기록과 worklog 뿐이다.

- 산출: `/Users/jun0m1/work/otterpebble/wie/game_lab/reports-2026-12-01-fpperf-census/`(git 밖 · 3.5 GB · 프레임 49,959장). 판마다 `out/<sha256>/` 에 `A.json` · `B.json`(probe) · `S.json`(speed 재측) · `L.json`(long) · `P.json` · `P2.json`(progress 와 그 짝)과 같은 이름의 프레임 디렉터리가 있다. 읽는 순서는 그 디렉터리의 `README.md` · `INDEX.tsv`.
- 모집단: `game_lab/working` + `game_lab/broken` 의 zip · jar 464파일 → 서로 다른 429판(지원 현황 429행과 같은 집합 · 플랫폼 · 모델 불일치 0). `game_lab/inbox` 에는 zip · jar 가 없다(자료 파일 둘과 `.gitkeep`) — 실행할 판이 없어 모집단 밖이다.

**왜**: 캠페인 fpperf-2026-12 의 C1. 운영자 지시 「확보된 후보 게임도 전부 직접 실행 · 플레이로 세밀하게 검수」 의 재료다.

**사용자 영향**: 없다(측정 전용).

★**이 기록은 «시작 핀» 의 것이다.** 착수 때 `origin/main` 은 `ff11f27f0` 였고, 측정이 도는 8시간 사이 캠페인의 엔진 착지가 넷 들어와 지금 main 은 `7bbad8412` 다(0617 B3 · 0618 A1 · 0620 A3 · 0623 E4 — `.rs` 15파일과 `Cargo.toml` · `Cargo.lock`). 그 착지분은 이 실행에 없다 — 이 디렉터리는 그것들의 «전» 값이고, 착지 뒤의 전수는 재점검(F1)의 몫이다.

### 1. 대전제 반증 — «11-15 뒤 착지분은 전수를 거치지 않았다» 는 지금은 아니다

티켓은 주간 퇴행 감시의 마지막 완주를 2026-11-15(핀 `2e66f9d6`)로 적었다. 다시 재니 그 뒤 한 번 더 돌았다.

- `~/logs/wie-regression-census.err` 의 마지막 줄은 `WIE_REGRESSION_CLEAR pin=7e8bc4f9` 다. 증거 `~/orchestrator/reports/evidence/wie-weekly-regression/2026-11-29.md`: 측정 행 429 · 미측 0 · 의심 0 · 내림 후보 3행(input · 짝 재현 0).
- `git diff --name-only 7e8bc4f9 origin/main` 에 `.rs` · `.toml` · `.lock` 은 **0파일**이다(바뀐 것은 `docs/` 4 · `scripts/perf-watch.{mjs,sh}`). 그 회차가 잰 엔진 소스가 지금 main 의 엔진 소스다.
- 그래서 probe A · B 는 **그 회차의 429판을 복제해 깔고**(판마다 `SEEDED` 표식 · 원본 `~/wie-regression/2026-11-29/out`), 그 가운데 78판(층화 표본 40 · 주간 회차의 내림 후보 3 · 6축이 ok 가 아닌 35)을 이 회차의 바이너리로 **새로 쟀다**. 새로 잰 78판과 복제분의 판정(boot · render · input · 결과 · 끝난 까닭)은 75판이 같고, 다른 3판은 주간 회차가 «짝 재현 안 됨» 으로 적은 바로 그 3판(`2dbde9acca99` · `4b8c8f5ff7d6` · `abc0c5789259` — input none → ok)이다.
- ★계약 1 의 «전 판 probe» 를 글자대로는 하지 않았다는 뜻이다: 351판의 A · B 는 이틀 전 같은 엔진 소스의 실행이다. 까닭은 §6 의 임대 값이다 — 새로 다 재면 임대 6건(실행만 약 2시간 30분)이 들고, 이 회차가 8시간 10분 동안 받은 임대는 통틀어 8건이었다.

### 2. 축별 집계 (429판 · 핀 `ff11f27f0` · `playability-census.mjs report`)

| 축 | ok | n/a | fail | none | short | silent |
|---|---|---|---|---|---|---|
| boot | 427 | | 2 | | | |
| render | 427 | | | 2 | | |
| input | 427 | 2 | | | | |
| longplay | 28 | 399 | | | 2 | |
| sound | 415 | 2 | | | | 12 |
| speed | 393 | 36 | | | | |
| progress | 11 | 417 | | | | |

progress 의 나머지 1판은 `stuck`(짝 재현 · §4)이다.

- longplay · progress 의 n/a 는 «이 회차에 돌리지 않았다» 다(§5). 도구의 `status` 칸(playable 28 · limited 399 · not-yet 2)도 같은 까닭이라 읽을 값이 아니다 — 지원 현황과의 대조는 `regression-diff.mjs` 가 한다(§3).
- 계층별(판 수 · boot = render = input ok · speed ok · sound ok): KTF 269 · 267 · 253 · 260 / LGT clet 60 · 60 · 56 · 57 / LGT aot-java 18 · 18 · 17 · 18 / SKT 82 · 82 · 67 · 80.
- probe A 의 끝: `PASS · deadline` 424 · `UNMEASURED · clean exit` 3 · `FAIL · error` 2. 굶은 probe(기록되지 않는 것) 0.
- boot fail 2판(`60bd6cbc5936` · `dab2d537f3ef` · KTF)은 지원 현황의 not-yet 2행 그대로다 — 벽은 `java.util.zip.ZipException: invalid Zip archive: Could not find EOCD`.
- probe 의 load1: 복제분은 4 ~ 41(중앙값 7), 새로 잰 78판은 18 ~ 160(중앙값 51). speed 재측(`S.json` 38판 · `--jobs 2`)은 38 ~ 96.

### 3. 지원 현황 대비 — 6축에서 내려간 판 0 · 올라간 판 0 · progress 의심 1판

`node scripts/regression-diff.mjs report --base docs/player-data/compat.json --new out/compat.json --long long.done`(주간 감시와 같은 규칙):

| 묶음 | 수 | 판 |
|---|---|---|
| 퇴행 의심(짝 재현) | 0 | |
| 내림 후보 | 0 | |
| 올림 | 0 | |
| 정책 행의 축 변화(참고) | 1 | `640428a9cf9e` longplay ok → short |
| 미측 | 0 | |

- probe 축(boot · render · input)이 지원 현황과 다른 판: **0 / 429**(`regression-diff.mjs changed`).
- `640428a9cf9e` 는 «서버가 없어 진행할 수 없다» 는 벽 한 줄만 가진 limited 행이다. 600초 실행이 21초에 게스트의 종료로 끝났다(키 없는 probe 는 버틴다 — 키 루프가 종료 길로 들어간다). 같이 돈 limited 행 `689c491586b9` 도 6초에 같은 꼴로 끝났고, 이쪽은 지원 현황이 이미 longplay unknown 이다. 둘 다 규칙상 퇴행이 아니라 참고다.
- speed: ok → ok 391 · ok → n/a 16 · unknown → n/a 19 · unknown → ok 2 · no → n/a 1. 헤드리스 값은 하한이라(도구 머리 — 부하는 늦음을 더하기만 한다) ok → n/a 는 내림으로 세지 않는다. 그 16판: `0262a4fe3389` `0fdf45ec169f` `1367261bc3ee` `2d5cada03004` `2d66945008c1` `2dbde9acca99` `2f84b8cc870d` `31c90441f639` `5267badf20b3` `55c453b46254` `568c339a8c07` `640428a9cf9e` `83fc429f9cbe` `96dc32e781d3` `ae877a276f59` `e9ea67541b01`. unknown → ok 2판은 `4a7e489bf6ab` · `f81658d4ad1a` — 지원 현황의 speed unknown 21 가운데 헤드리스가 0.9 이상을 읽은 것이고, `unknown` 은 대조의 한쪽이 되지 않아 «올림» 표에는 없다.
- sound: probe 와 이 회차의 long 을 합쳐 silent 12다(지원 현황 ok 10 · no 2 — probe 에서 조용하던 `1045007289d8` 은 long 에서 소리가 났다). 30초 probe 가 못 들은 것은 «제목 화면 뒤에 음악이 시작하는 판» 에 대해 아무 말도 아니다(도구 머리 · 지원 현황의 ok 는 600초 실행과 레시피로 잰 값). long 을 돈 판 가운데 소리가 내려간 판은 0이다.

### 4. long 600초와 progress — 돈 판

층화 표본은 지원 현황에서 «playable · 6축과 progress 가 전부 ok · 알려진 문제 0» 인 행을 계층마다 sha256 오름차순으로 10판씩 뽑았다(KTF 203 · LGT clet 45 · LGT aot-java 15 · SKT 50 가운데 · 목록 `set-c-sample.tsv`). 레시피는 `game_lab/recipes-long` → `recipes-sound`(long) · `recipes-progress`(progress)에 있는 판만 앞에 붙는다.

| 묶음 | 대상 | 돈 판 | 결과 |
|---|---|---|---|
| long · 층화 표본 | 40 | 25(KTF 7 · LGT clet 6 · LGT aot-java 6 · SKT 6) | 25판 전부 600초를 채움 · longplay ok → ok · sound ok → ok |
| long · 6축이 ok 가 아닌 행 | 2(limited · 입력이 되는 행) | 2 | 둘 다 short(§3) |
| long · 주간 회차의 가드(복제) | – | 3 | ok(`49ade89578c5` · `b475b6399684` · `ddd885583b15`) |
| progress · 층화 표본 | 40 | 12(KTF 5 · LGT clet 3 · LGT aot-java 2 · SKT 2) | ok 11 · stuck 1(짝 재현) |
| progress 의 짝(`--as P2`) | 2 | 2 | 1판 재현 · 1판 풀림 |

progress 는 정책 v2 · 600초 + 다시 켠 뒤 120초(`--restart-at 600` · 저장소는 그대로)다. `stall` 은 마지막 새 화면부터 600초까지의 초, 판정선은 200초다.

| sha12 | 계층 | long 의 같은 화면 최장(29장 가운데) | progress stall | 서로 다른 화면 | 저장(쓰기 / 읽기 / 다시 켠 뒤 읽기) | progress(P · 짝 P2 의 stall) |
|---|---|---|---|---|---|---|
| `01e2715ba07a` | KTF | 2 | 0 | 11 | 2 / 2 / 0 | ok |
| `023c935aea8e` | KTF | 1 | 10 | 9 | 2 / 1 / 1 | ok |
| `04159045a7ea` | KTF | 2 | 60 | 47 | 303 / 50 / 7 | ok |
| `070daa5b552c` | KTF | 3 | 20 | 7 | 3 / 4 / 1 | ok |
| `0865be217bde` | KTF | 6 | 50 | 8 | 1 / 2 / 2 | ok |
| `01eef742dd0a` | LGT clet | 1 | 10 | 35 | 0 / 0 / 0 | ok |
| `0606d43702e7` | LGT clet | 26 | 260 | 10 | 29 / 58 / 4 | **stuck**(260 · 420) |
| `0baceb1dfe9c` | LGT clet | 2 | 50 | 9 | 4 / 9 / 0 | ok |
| `13d7e3c21856` | LGT aot-java | 2 | 140 | 5 | 0 / 0 / 0 | ok |
| `1b107b96bf4e` | LGT aot-java | 29 | 130 | 7 | 6 / 3 / 1 | ok |
| `0262a4fe3389` | SKT | 1 | 30 | 23 | 22 / 1 / 1 | ok |
| `02bc66e85cf4` | SKT | 3 | 520 | 3 | 0 / 0 / 0 | ok(520 · 0) |

- **저장 → 다시 켜기 → 이어하기**: 12판 가운데 저장을 쓴 판 9 · 그 가운데 다시 켠 뒤 그 저장을 읽은 판 7(`resume`) · 쓰기만 한 판 2(`01e2715ba07a` · `0baceb1dfe9c` — 다시 켠 뒤 120초의 정책 키가 «이어하기» 까지 가지 못했는지, 읽지 않는 저장인지는 프레임으로 본다) · 저장이 없는 판 3.
- long 만 돈 표본 13판(`08aa799c11b0` `08b868809366` `09a6a300994d` `0bc9cc28c05a` `1045007289d8` `1352b27a7898` `1367261bc3ee` `14a62a8521a0` `2a57e33133b5` `2b6d78567795` `4ece6eeeaa04` `517ed32c92d6` `5d0ba9495592`)은 progress 를 돌지 못했다. 그 long 13판의 같은 화면 최장은 1 ~ 4장이다.
- 이 실행들의 load1 은 23 ~ 178 이다(같은 호스트에서 캠페인의 다른 측정이 같이 돌았다). progress 의 `stuck` 은 느린 한 번과 구별되지 않아 짝이 맞아야 선다 — 도구의 규칙이다.

**progress 의심 1판 — `0606d43702e7`(LGT clet · 지원 현황 progress ok).** 같은 바이너리로 한 번 더 잰 짝도 stuck 이다(P: 340초 뒤로 새 화면 0 · P2: 180초 뒤로 0 · load1 53 · 69). long 600초에서도 20초 간격 29장 가운데 26장이 같은 화면이다. 죽지는 않는다 — 두 실행 다 600초를 채웠고, 저장을 쓰고 다시 켠 뒤 읽는다(29 / 58 / 4 · 28 / 56 / 4). 레시피는 없다(`recipes-progress` 에 이 판의 파일이 없어 정책 키만 들어갔다). 지원 현황의 ok 가 어느 핀 · 몇 초 · 어느 키로 난 값인지는 이 회차가 재지 않았다 — «정책 키가 그 화면을 못 벗어난다» 와 «엔진이 달라졌다» 를 가르는 일은 프레임 검수(C1b)와 그 뒤의 몫이다. 프레임: `out/0606d43702e7…/P` · `P2` · `L`.

`02bc66e85cf4`(SKT)는 첫 실행이 80초 뒤로 새 화면 0(load1 145)이었고 짝은 끝까지 새 화면이 나왔다(stall 0 · load1 69) — 의심이 아니다.

### 5. 못 돈 판과 그 까닭 — 재개 목록

계약 2 의 ⒝ · ⒞ 는 이 회차에 다 들어가지 않았다. 까닭은 하나다 — long 임대(§6).

| 남은 것 | 판 수 | 3병렬 실행 시간 | 목록(산출 디렉터리) |
|---|---|---|---|
| long 600초 | 117(표본 15 · progress stuck 87 · speed 가 ok 아닌 15) | 6.5시간(임대 13건) | `remaining-long.titles` |
| progress 600초 | 130(표본 28 · progress stuck 87 · speed 가 ok 아닌 15) | 8.7시간(임대 22건) + stuck 의 짝 | `remaining-progress.titles` |

- 재개는 같은 `--out` 에 그대로 이어진다(있는 JSON 은 건너뛴다). 바이너리는 산출 디렉터리의 `wie_validate`(sha256 앞 12자 `c0e70edb822e` · `ff11f27f0` release)를 그대로 쓴다:
  `bash scripts/census-drive.sh --bin <산출>/wie_validate --out <산출>/out --only long --titles <산출>/remaining-long.titles game_lab/working game_lab/broken`
  → `… --only progress --progress 600 --jobs 3 --titles <산출>/remaining-progress.titles …` → stuck 으로 읽힌 판만 `--as P2` 로 한 번 더.
- 351판의 probe 를 새로 재려면 그 판들의 `A.json` · `B.json` · `SEEDED` 를 지우고 `--only probe` 를 돌린다(351 × 약 62초 ÷ 3 ≈ 2시간).
- progress 가 stuck 인 89행 가운데 limited 2행은 long 이 short 로 끝나 progress 대상이 되지 못한다(도구는 long 이 ok 인 판만 progress 를 돌린다). not-yet 2행은 입력이 되지 않아 long 도 돌지 않는다.

### 6. 임대 실측 — 이 회차의 병목

long 풀은 1칸이고 캠페인의 다른 레인이 같이 줄을 섰다(대기 3 ~ 8).

| 임대 | 줄 선 시각 → 끝난 시각 | 안에서 돈 것 |
|---|---|---|
| 1 | 12-01 20:09:48 → 21:35:32 | probe A · B 78판 |
| 2 | 21:35:32 → 23:24:06 | speed 재측 38판(`--jobs 2`) |
| 3 | 23:25:15 → 00:27:10 | long 9판 |
| 4 | 00:27:10 → 00:51:18 | progress 6판 |
| 5 | 00:51:43 → 01:39:46 | long 9판(표본 7 · limited 2) |
| 6 | 01:39:46 → 02:34:25 | progress 6판 |
| 7 | 02:35:19 → 03:05:54 | progress 짝 2판 |
| 8 | 03:05:54 → 04:20:22 | long 9판 |

- 처음 두 임대에 3시간 14분이 갔다(대기가 각각 약 1시간 · 1시간 40분). 자정 뒤로는 대기가 0 ~ 45분이었다.
- 임대 3 · 4 · 5 · 6 · 8 은 `census-drive.sh` 한 번에 한 건씩(`CENSUS_MAX_CALLS=1`)이고, 판 목록은 그 임대에 들어갈 만큼만 잘라 넘겼다(표본을 계층마다 고르게 — 목록 `L-slice{1,2,3}.titles` · `P-slice{1,2}.titles`). 드라이버를 따로 만들지 않았다.
- 임대 하나는 30분 안쪽으로 잡았다: probe 는 `CENSUS_BUDGET=1500`, long 은 1230(600초 실행 3바퀴 = 9판), progress 는 기본 900(720초 실행 2바퀴 = 6판). 폭은 전부 `--jobs` 3 이하(speed 재측 2)다.

### 7. `MC_mdaPlay` 가 id 0 인 클립을 받은 횟수 — 얹지 않았다

총괄 보정이 물은 계수(= `MC_mdaClipFree` 뒤에 play 하는 판)는 **엔진을 고쳐야 셀 수 있어** 얹지 않았다. `wie-wipi-c/src/api/media.rs` 의 `play` 는 클립 id 를 읽기만 하고 어디에도 적지 않으며, `MC_mdaClipCreate` 의 debug 줄은 돌려준 포인터를 찍지 않는다 — 로그만으로는 «해제한 그 구조체» 와 «같은 주소에 새로 만든 클립» 을 가를 수 없다. A2 의 «free 에서 핸들을 놓지 않음» 판단은 이 회차로 닫히지 않는다.

### 8. 검증

- 네 게이트 + beta(`build-slot run --` short · `ff11f27f0` 트리 · 이 PR 은 그 위에 문서 둘만 더한다): `cargo fmt --all -- --check` rc=0 · `cargo clippy --all -- -D warnings` rc=0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` rc=0 · `RUST_MIN_STACK=4194304 cargo test --all` rc=0(80 스위트 · 1075 passed · 0 failed) · `cargo +beta clippy --all -- -D warnings` rc=0.
- 측정 바이너리: 위 트리의 `cargo build --release -p wie_cli --bin wie_validate`. `WIE_AOT=off` 는 census 가 스스로 넘긴다.
- 끝날 때 이 회차가 띄운 프로세스 0(`pgrep -f wie_validate` 로 pid 만 확인).
- 게임 파일명 유입(`node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더한 2파일): 유입 0건(BOUNDED) · 판단 필요 0건(SUFFIX-ATTACHED). 판은 전부 sha12 로만 적었다.

<!-- corpus-name-inflow v1 subjects=2 tree=b128626a2e7cb668 B=0/0 P=0/0 S=0/0 -->
