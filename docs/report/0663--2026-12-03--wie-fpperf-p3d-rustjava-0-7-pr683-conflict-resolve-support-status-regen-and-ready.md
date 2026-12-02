## [2026-12-03] PR #683(RustJava 0.7.1) 착지 전 숙제 둘 — main 과의 충돌을 병합으로 풀었다(논리 변경 0) · 새 핀으로 지원 현황 429행을 다시 쟀다: 부팅 · 그림 · 입력이 달라진 행 0 · 600초는 13행만(전부 채움) · `compat.json` 바뀐 행 0 (wie-fpperf-p3d-rustjava-0-7-pr683-conflict-resolve-support-status-regen-and-ready)

**무엇을**: 0651 이 남기고 0656 이 그대로 둔 두 가지를 했다. ⑴ PR 브랜치에 `origin/main` 을 병합해 두 파일의 충돌을 풀었다(rebase · force-push 없음). ⑵ 합친 트리의 바이너리로 지원 현황(`docs/player-data/compat.json`) 429행의 probe 축(부팅 · 그림 · 입력)을 전부 다시 재고, 오래 하기 축(600초)은 repo 가 허용하는 부분 절차로 13행만 쟀다. 엔진 · 스크립트는 한 줄도 고치지 않았다 — 이 회차가 더한 것은 병합 커밋 둘과 이 기록이다.

**왜**: #683 은 «main 과 충돌 · 지원 현황을 새 핀으로 다시 만들지 않음» 두 사유로 draft 였다. 충돌 중인 PR 은 CI 가 돌지 못해 green 인지조차 잴 수 없었다.

**사용자 영향**: 없다 — 지원 게임 목록의 행은 하나도 바뀌지 않는다(§4). 바뀌지 않는다는 것을 새 핀의 바이너리로 확인한 범위가 이 기록이다.

- 측정 재료(git 밖 · 게임 제목과 프레임이 있다): `game_lab/reports-2026-12-02-p3d-census-80965a7f/`(`out/<sha256>/` 의 A · B · L · `diff.md` · `long.titles` · `long-skt.titles` · `logs/`) · 게이트와 smoke 의 로그 `game_lab/fpperf-p3d/` · `game_lab/fpperf-p3b/smoke-p3d*/`. 판은 sha12 로만 적는다.

### 1. 충돌 해소 — 2파일 · 3자리 · 전부 main 쪽 · 남은 PR 쪽 줄은 타입 주석 1자리

`git merge origin/main`(당시 `cb8863de7`) → 병합 커밋 `80965a7f8`. 겹친 것은 0651 이 적은 그 두 파일이다.

| 파일 | 충돌 자리 | PR 쪽이 그 자리에 가졌던 것 | 해소 |
|---|---|---|---|
| `wie-ktf/src/runtime/java/jvm_support.rs` | 1(jar 항목을 JVM 으로 도는 고리) | 타입 주석 1(`let name: Box<dyn ClassInstance>`) | main 쪽 — #681 이 그 고리를 «jar 에서 바로 읽기» 로 바꿔 주석을 달 줄이 없어졌다 |
| `…/jvm_support/classes/net/wie/ktf_class_loader.rs` | 2(`use jvm::{…}` · `client.bin` 을 스트림으로 읽는 줄) | import 1(`ClassInstance`) · 타입 주석 1(`let data_stream: Box<dyn ClassInstance>`) | main 쪽 — 같은 까닭(#681 이 그 읽기를 지웠다) |

- 방법: 파일마다 `git merge-file --theirs`(충돌 자리만 main 쪽 · 충돌하지 않은 PR 쪽 줄은 그대로). 손으로 고친 줄 0.
- 결과를 main 과 견주면(`git diff origin/main HEAD -- <두 파일>`) 다른 줄은 **1** 이다: `jvm_support.rs` 시험의 `let string3: Box<dyn ClassInstance>`(PR 쪽 타입 주석 — 충돌 밖 자리). `ktf_class_loader.rs` 는 main 과 같다.
- **논리를 바꾼 줄 0.** main 이 새로 쓴 코드는 새 핀에서 타입 주석 없이 컴파일된다(게이트 §2).
- 두 쪽이 다 고친 파일은 이 둘과 `scripts/audio-probe.mjs`(자동 병합)뿐이다. 그 파일은 `--help` 가 머리말 전부를 찍고(0656 이 적은 잘림은 main 의 고침으로 풀렸다) `--keys-from-paint` 가 그대로 있다.

**측정이 도는 사이 main 이 3착지 더 나아갔다**(`cb8863de7` → `26a5bbd7b` · #688 데모 · 0658 SKT `AudioClip.play()` 대기 · 0659 시험 모듈). PR 은 그래도 `MERGEABLE` 이었지만, 0658 의 엔진 변경(`wie-skvm/…/wie_audio_clip.rs` — `Object.wait(ms)` 로 기다린다)이 새 핀과 만나는 것이 착지 때가 처음이 되므로 한 번 더 병합했다(`95fda55ef` · 충돌 0). 그 뒤의 main 은 쫓지 않는다 — 이 기록을 쓰는 사이에도 2착지가 더 들어왔다(`6f7c22c00` · 0660 KTF 표시줄(`wie-wipi-java` 3파일) · 0661 배포 확인 스크립트). 그것은 받지 않았다: 시험 삼아 병합해(충돌 0) 두 타깃의 clippy 가 rc=0 인 것까지만 보고 되돌렸다. 그 조합의 컴파일과 시험은 PR 의 CI 가 병합 ref 로 돈 만큼이고, smoke 와 probe 는 그 조합으로 재지 않았다.

### 2. 게이트 · 러너 · smoke(합친 트리)

| 무엇 | 첫 병합 트리 `80965a7f8` | 둘째 병합 트리 `95fda55ef` | 0651 의 값 |
|---|---|---|---|
| `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · wasm clippy 두 줄 · `cargo +beta clippy --all -- -D warnings` | 전부 rc=0 | 전부 rc=0 | rc=0 |
| `RUST_MIN_STACK=4194304 cargo test --all` | rc=0 · 80묶음 · 1,122 통과 · 실패 0 | rc=0 · 80묶음 · 1,124 통과 · 실패 0 | 78묶음 · 1,112 |
| 러너 블록(픽스처 여섯 × 두 엔진) | 12 / 12 PASS | 12 / 12 PASS | 12 / 12 |
| `scripts/smoke_gate.sh` 전수(`WIE_AOT=off` · release) | **294 / 294 PASS · 퇴행 0 · 재시도 0**(KTF 190 · LGT 54 · SKT 50 · 네 실행 rc=0 · 1,194 s + 757 s) | SKT 50 / 50 · LGT 54 / 54 PASS · 퇴행 0(791 s · load1 60) — 이 병합이 받은 엔진 변경은 SKT 뿐이라 KTF 190 은 다시 돌리지 않았다 | 294 / 294 |

- 시험 수가 0651 과 다른 까닭: main 이 그 사이 시험 파일 둘(`wie-backend/tests/step_allocations.rs` · `wie_featurephone/tests/resident.rs`)과 시험 10개를 더했고, 둘째 병합이 받은 0658 · 0659 가 2개를 더 가져왔다. 이 브랜치가 더하거나 뺀 시험은 없다.
- 0658 의 시험 `play_on_a_sound_thread_waits_on_the_clip_not_on_a_poll` 은 새 핀에서 통과한다(둘째 트리의 `cargo test --all` 안).
- wasm clippy 는 두 줄이다 — main 의 `AGENTS.md` 가 `-p wie_featurephone` 줄을 더했다(0651 때는 한 줄).
- `npm run audit` 통과 · `node scripts/player-data.mjs` OK(429행) · `node scripts/check-compat-revert.mjs` «착지 기준 바뀐 행 0».
- 0651 의 «smoke 밖 166행의 부팅 + 그림»(15초 실행)은 따로 돌리지 않았다. 같은 행들을 포함한 429행 전부를 probe(30초 · 키 있는 실행과 없는 실행)로 쟀고 그쪽이 더 긴 같은 판정이다(§3) — 결과는 0651 과 같다: 427행이 부팅하고 그리고, 2행(`60bd6cbc5936` · `dab2d537f3ef`)은 지원 현황이 이미 `not-yet` 로 적은 그 벽(`ZipException … Could not find EOCD`)이다.

### 3. 지원 현황 재생성 — 절차와 범위

**절차는 repo 의 것 그대로다**(`AGENTS.md` «Web-surface commands» 의 `playability-census.mjs` · `player-data.mjs` 머리말 · `regression-census.sh`): ① probe A · B 를 전 판에 ② `regression-diff.mjs changed` 로 지원 현황과 probe 축이 달라진 행을 뽑아 ③ 가드 7판과 그 행들에 600초 ④ `regression-diff.mjs candidates` · `report` 로 내림 후보 → 짝 재측 → 의심 ⑤ 600초를 돈 행만 `player-data.mjs import-rows` 로 지원 현황에 반영. 드라이버는 `scripts/census-drive.sh`(임대 1건 ≈ 15 ~ 28분 · `--jobs` 기본 3 · 호스트 잠금).

- 바이너리: 첫 병합 트리 `80965a7f8` 의 release `wie_validate`(sha256 앞 12자 `9ed5572b1875`) · 해석기(`WIE_AOT=off` — 도구가 고정). 도구도 같은 트리의 것이다.
- **probe 축: 429 / 429행 · 미측 0 · 굶은 probe 0.** 23:37 → 03:35(3시간 58분 · 임대 10건 · load1 7 ~ 103 · 중앙값 21).
- **오래 하기 축: 13행.** 가드 7(`13d7e3c21856` `1b107b96bf4e` `49ade89578c5` `4ece6eeeaa04` `a30bbe008b5e` `b475b6399684` `ddd885583b15` — KTF 1 · LGT 6) + SKT 6(`0262a4fe3389` `02bc66e85cf4` `08aa799c11b0` `1367261bc3ee` `14a62a8521a0` `2b6d78567795`). 가드에는 SKT 가 없는데 이 PR 이 바꾸는 것은 Java 실행기라, 0625(옛 핀 `ff11f27f0` 의 전수)가 600초를 돌린 SKT 표본 여섯을 같은 도구로 더 돌렸다.
- **오래 하기 축 전수는 하지 않았다 — 스무 시간을 넘는다.** 600초 대상은 427행이고 3개 동시로 순수 실행만 23.7시간(427 × 600 ÷ 3)이다. 이 회차의 실측으로 임대 대기가 실행 시간의 1.65배였으니(probe: 실행 2.4시간에 벽시계 3시간 58분 — long 칸 둘을 세 레인이 나눠 썼다) 벽시계로는 하루 반이다.
- **부분 재생성의 규정**: `import-rows` 는 600초 실행이 없는 행을 거부한다(«no long run in this census — leave the row out or run it» — probe 만 돈 행의 `limited` 는 «이번에 안 돌렸다» 일 뿐이라서다). 그러므로 probe 만 잰 416행은 `compat.json` 에 «쓸» 수 없고, 주간 감시와 같은 규칙으로 «대조» 한다 — 내려간 행이 있으면 그 행에 600초를 돌려 반영하고, 없으면 지원 현황은 그대로다.
- **표기**: `compat.json` 의 `enginePin` · `generatedAt` 은 «마지막 전수 조사» 의 것이고 손으로 올리지 않는다(`docs/contracts/featurephone-public-data.md` §1). 이번은 전수가 아니므로 그대로 두었다 — 범위의 표기는 이 기록이다.

### 4. 결과 — 판정이 바뀐 행 0

`regression-diff.mjs report`(주간 감시의 규칙 · 대조 기준 = 커밋된 `compat.json` 429행):

| 묶음 | 수 |
|---|---|
| 측정 행 / 미측 | 429 / 0 |
| 퇴행 의심(짝 재현) | 0 |
| 내림 후보 | 0 |
| 올림 | 0 |
| 정책 행의 축 변화(참고) | 0 |

| 축 | 지원 현황(커밋) | 이번 실행 | 달라진 행 |
|---|---|---|---|
| boot | ok 427 · no 2 | ok 427 · fail 2 | 0 |
| render | ok 427 · no 2 | ok 427 · none 2 | 0 |
| input | ok 427 · unknown 2 | ok 427 · n/a 2 | 0 |
| longplay(13행) | ok 13 | ok 13 | 0 |
| status | playable 425 · limited 2 · not-yet 2 | 600초를 돈 13행 전부 playable 그대로 · 나머지는 도구 규칙상 지원 현황의 값을 잇는다 | 0 |

- **`import-rows`**: 가드 7행 `7 rows read · 0 changed` · SKT 6행을 더한 13행으로 다시 `13 rows read · 0 changed` — `compat.json` 은 바이트가 같다. **판정 변화 표: 0행.**
- probe A 의 끝: `PASS · deadline` 424 · `UNMEASURED · clean exit` 3(`689c491586b9` · `f44271803135` · `fba094100d13` — 게스트가 스스로 끝낸다) · `FAIL · error` 2. 0625(옛 핀)의 424 · 3 · 2 와 같다.
- 가드 7판의 600초: 전부 `deadline` 까지 채움 · 죽은 게스트 스레드 0 · 소리 재생 2 ~ 389회 · load1 19 ~ 54.
- SKT 6판의 600초: 전부 `deadline` 까지 채움 · 죽은 게스트 스레드 0 · load1 23 ~ 69 · 소리 재생 0 ~ 311회(0 인 `08aa799c11b0` 은 옛 핀의 600초에서도 0 이었고, 이 행의 sound ok 는 두 번 다 probe 가 들은 것이다). 0625 가 옛 핀으로 돌린 같은 여섯 판도 전부 600초를 채웠다 — 달라진 판 0.
- **sound(참고 — 30초 probe 가 들은 것만)**: 조용한 행 11. 그 가운데 9행은 지원 현황이 ok 다(`1045007289d8` `2cbd63e4427a` `2dbde9acca99` `3de4bcb4f5e2` `3ff5948e235e` `9e16cc54d0ab` `a20c2044305c` `a540945188ca` `d9afc4db742c`) — 도구 규칙상 내림이 아니다(지원 현황의 ok 는 600초와 레시피로 잰 값이고, probe 는 제목 화면 뒤에 시작하는 음악을 듣지 못한다). 옛 핀의 probe(0625)와 견주면 조용하던 13행 가운데 11행이 그대로 조용하고 2행(`1b3b4868d46e` · `acc4215b7ec0`)은 이번에 소리가 났다 — 새로 조용해진 행은 0 이다.
- **speed(참고 — 헤드리스 하한)**: ok 373 · n/a 56. 지원 현황 대비 ok → n/a 37 · unknown → ok 3. 부하가 늦음을 더하기만 하는 값이라(load1 최고 103) 도구는 이것을 내림으로 세지 않는다. 플레이 속도는 0651 §6 · 0656 이 따로 쟀다.
- progress 축은 재지 않았다(선택 축 · `status` 밖).

### 5. 정한 것 · 한계

- **`CENSUS_BUDGET` 을 900 → 1700 으로 올려 probe 를 이어 돌렸다**(02:22 부터). 같은 시각에 다른 레인도 census 를 돌려 호스트 잠금을 번갈아 쥐었는데, 예산 900초가 «잠금 대기 포함» 이라 임대 한 건이 대기로만 끝나는 일이 두 번 났다(21판 · 0판). 1700초는 임대 30분 목표 안이다. 드라이버는 고치지 않았다(환경 변수).
- **main 을 두 번 받았다**(§1). probe 429행 · 600초 13행 · KTF smoke 190 은 첫 병합 트리의 값이다. 둘째 병합이 더한 엔진 변경은 SKT 의 `wie_audio_clip.rs` 하나(와 시험 모듈)이고, 그 트리로는 게이트 · 러너 · SKT + LGT smoke 를 다시 돌렸다. 0658 의 변경이 새 핀에서 600초 동안 소리를 어떻게 내는지는 재지 않았다.
- **600초를 새 핀으로 돌지 않은 행이 414 다.** 주간 퇴행 감시도 가드 7 + probe 가 움직인 행만 600초를 돌리므로, 착지 뒤에도 600초 전수는 어느 정기 작업에도 없다 — 지원 현황의 longplay ok 426 가운데 413 은 옛 핀들의 값으로 남는다.
- sound 는 probe 와 13행의 600초가 들은 만큼만 봤다. 레시피로만 소리가 확인되는 행은 다시 재지 않았다.
- J2ME 는 코퍼스에 판이 없다(픽스처 둘이 러너 블록에서 돈다).
- `docs/player-updates/` 항목은 쓰지 않았다 — 0651 §9 의 판단(줄어든 것은 첫 화면 앞의 0.1초 미만) 그대로다. worklog 도 쓰지 않았다(제안 0).
- 게임 파일명 유입: BOUNDED 62회 / 31쌍 · 판단 필요 7회 / 5쌍(SUFFIX-ATTACHED) — `node scripts/corpus-name-inflow.mjs` · 이 브랜치가 더하거나 고친 48파일. 0656 이 적은 수와 같다 — 이 기록에서 온 것은 0 이다. 0656 끝의 표식은 병합으로 파일 집합이 달라져 낡았으므로 떼어 이 기록 끝으로 옮겼다.

<!-- corpus-name-inflow v1 subjects=48 tree=4ba5f3bf95dab899 B=62/31 P=1/1 S=7/5 -->
