## [2026-12-02] 소리 경로(0619)의 시험 구멍 셋을 잠근다 — 조각 끝 계산의 넘침 · SKT `open` 의 순서 · «WAV 는 나눠 쓰지 않는다» — 그리고 0619 의 빈 줄을 채운다 (wie-fpperf-a2c-sound-clip-test-locks-chunk-end-and-skt-open-order)

**무엇을**: A2(PR #651 · `docs/report/0619`)가 착지시킨 소리 수정 가운데 시험이 지키지 않던 세 자리에 시험을 두고(검수 F1 · F5), 0619 의 «회신에 적는다» 두 줄과 합 하나를 채웠다(F2 · F6). 제품 코드는 조각 끝 계산을 한 함수로 뽑은 것뿐이다 — 동작 변경 0.

**왜**: 게이트② 검수가 개악 11종 가운데 셋(M6 · M8 · M9)이 네 크레이트의 단위 시험 398건을 전부 green 으로 지나는 것을 보였다. 그중 M6 은 제품 엔진(wasm32)에서 엔진을 세우던 결함의 수정이다 — 64비트 호스트에서는 넘치지 않아, 되돌려도 어떤 CI 도 모른다.

**사용자 영향**: 없다(시험 · 문서 · 순수 함수 추출). 「업데이트 소식」 없음.

### 1. F1(M6) — 조각 끝 계산

- `audio_formats.rs` 의 `parse_midi` · `parse_wav` 가 각자 적던 `(pos + 8).saturating_add(len)` 을 `fn chunk_end(pos: usize, len: usize) -> usize` 하나로 뽑았다. MIDI 머리 조각의 끝(`header_len.saturating_add(8)`)도 같은 꼴이라 `chunk_end(0, header_len)` 으로 같이 탄다. 세 자리 모두 닿는 입력에서 종전과 같은 값이다(§4).
- 새 시험 `a_chunk_end_past_the_address_space_saturates`: `chunk_end(12, 3) = 23` · `chunk_end(0, usize::MAX − 7) = usize::MAX`(들어가지 않는 첫 길이) · `chunk_end(12, usize::MAX) = usize::MAX`. 입력이 `usize::MAX` 라 시험을 돌리는 호스트의 폭에서 넘친다 — 64비트에서도.
- 개악 M6(`chunk_end` 의 몸을 `pos + 8 + len` 으로): **rc=101** — 그 시험 1건 FAILED(`attempt to add with overflow` · 155 passed · 1 failed).
- 기존 시험 `a_chunk_declaring_more_than_the_file_holds_still_plays` 는 그대로 두었다(결과를 고정한다 — 64비트에서는 고치기 전에도 통과한다는 주석에 새 시험을 가리키는 한 줄을 더했다).

### 2. F5 — SKT `open` 의 순서(M8) · «WAV 는 나눠 쓰지 않는다»(M9)

- **M8** — 새 시험 `opening_the_same_song_again_shares_what_the_clip_still_holds`(`wie-skvm`): 클립에 곡을 열어 한 번 틀고, 싱크 기록에서 그 Play 를 **꺼낸 뒤**(시퀀스를 쥔 것이 클립의 핸들 하나만 남는다) 같은 곡을 같은 클립에 다시 열어 튼다. 두 Play 의 시퀀스가 같은 할당이어야 한다. `open` 이 «싣고 → 놓기» 면 새 핸들이 옛 핸들의 시퀀스를 나눠 쥐고, «놓고 → 싣기» 면 시퀀스가 마지막 핸들과 같이 죽어 다시 해석한다.
  - 기록에서 꺼내는 까닭: 시험 싱크는 받은 명령을 끝까지 쥔다. 그대로 두면 그 `Arc` 가 시퀀스를 살려 두어 순서와 무관하게 green 이다. 실제 싱크는 소리가 나는 동안만 쥔다.
  - 비교는 `Weak` 를 올려서 한다 — 죽은 `Weak` 가 할당을 붙들고 있어, 풀린 주소가 다시 쓰여 같아 보이는 일이 없다.
  - 개악 M8(`release` 를 `load_smaf` 앞으로): **rc=101** — 그 시험 1건 FAILED(`the second open() decoded the song again` · `wie-skvm` 60 passed · 1 failed).
- **M9** — 새 시험 `a_wav_loaded_again_is_not_shared`(`wie-backend`): 같은 WAV 를 `load` 로 두 번 실으면 내용이 같은 **서로 다른** 시퀀스 둘이고, 나눠 쓰는 표 둘(`decoded`)은 비어 있다(키로 쥔 원본 사본 0).
  - 개악 M9(`load` 의 WAV 지름길을 없애고 `load_decoded` 안에서 `parse_wav` 를 먼저): **rc=101** — 그 시험 1건 FAILED(`!Arc::ptr_eq(..)` · 155 passed · 1 failed).

개악 셋은 같은 명령으로 쟀다: `RUST_MIN_STACK=4194304 cargo test -p wie-backend -p wie-wipi-c -p wie-midp -p wie-skvm --lib`(검수가 M1 ~ M10 을 잰 네 크레이트). 손대지 않은 기준 rc=0 · 410 passed(156 + 97 + 61 + 96) → M6 · M8 · M9 각각 rc=101 → 되돌린 뒤 rc=0 · 410 passed. 되돌린 세 파일은 개악 전 사본과 바이트가 같다(`cmp`). 410 은 이 회차의 3건을 든 수다(검수 때 그 네 크레이트는 398 이었다). 이 수와 §5 는 **PR head 의 트리**(main `6f6582456` 위 — 아래 §4 끝)에서 잰 것이다.

### 3. F2 · F6 — 0619 의 빈 줄

- §7 «LGT · KTF 는 … 결과는 회신에 적는다» → LGT 54 PASS / 0 FAIL(기준선 52 대조 · 퇴행 0 · rc=0 — 작성 회차) · KTF 190 PASS / 0 FAIL(기준선 190 대조 · 퇴행 0 · rc=0 — 검수가 PR head `674cf3ba` 로 돌렸다).
- §4 «재측 … 값은 회신에 적는다» → `835acd535a5f` 의 SMAF 해석기 호출 34 → 0 · 산 핸들 2 · 2 의 PCM 416,744 = 416,744 B.
- §4 의 `retained_heap_at_60s` «후» 합 1,704,179 → **1,703,715 B**(차 464 B · −1.6% 그대로). 종전 값에는 그 판의 «전» 값 417,208 이 들어 있었다(1,913,199 − 626,228 + 417,208). 재측값 416,744 를 넣은 것이 1,703,715 다.
- 0619 는 착지한 기록이라, 고친 줄마다 §8-1 을 가리키게 하고 무엇이 달라졌는지는 §8-1 한 곳에 모았다. 값의 출처는 작성 회차의 회신과 검수 회신이고 **이 회차가 다시 돌린 smoke · 재측은 없다.**

### 4. 동작 불변

- **지문 1,260행이 같다.** 실제 클립 312개(SMAF 299 · WAV 13 · A2 가 뽑아 둔 것 — 코퍼스 밖으로 내지 않았다) + 합성 3개(MIDI · 빈 입력 · 쓰레기 바이트)를 `load_smaf` · 한 번 더 · `load` · 한 번 더 = 315 × 4행. 행마다 싱크가 받은 Play 의 핸들 번호 · repeat · `duration` · 사건 수 · 사건 전부(`Debug` 문자열)의 FNV-1a. 시작 핀 `251b950af`(origin/main)와 이 브랜치를 `git archive` 로 스크래치에 풀어 각자의 target 으로 묶고(일회용 `#[cfg(test)]` 하니스 — 커밋하지 않았다) 같은 명령을 돌렸다:
  `A2C_CLIPS=<클립 디렉터리> cargo test -p wie-backend --lib a2c_fp -- --ignored --nocapture` → 두 출력 `cmp` **rc=0**(1,260행 · 1,260행 · 차이 0행 · 서로 다른 시퀀스 290개). `chunk_end` 를 타는 길(`load` 가 `load_smaf` 와 다르게 읽는 클립)은 그중 14개 — WAV 13 + 합성 MIDI 1 — 이고 코퍼스에 MIDI 파일은 없다(0619 검수와 같다).
- **`WIE_AUDIO_DUMP` 가 같다** — 검수가 고른 4짝을 같은 방식으로(시작 핀 · 이 브랜치의 release `wie_validate` 를 판마다 같은 순간에 · 60초 · `--inject --keep-timeout --pacing 8` · `WIE_AOT=off` · `"at"` 칸만 떼고 대조 · A2 의 `pair.sh` · `dumpcmp.mjs` 를 그대로 불렀다):

  | 표본 | 시작 핀 줄 | 이 브랜치 줄 | 결과 | load1 |
  |---|---:|---:|---|---:|
  | `3ccc6cf147d2`(ktf) | 53 | 53 | 전 줄 동일(199,603 B) | 15.34 |
  | `0606d43702e7`(lgt) | 25 | 25 | 전 줄 동일(86,314 B) | 12.05 |
  | `1065985081fc`(ktf) | 5 | 5 | 전 줄 동일(53,381 B) | 28.10 |
  | `c6cadf75c454`(skt) | 2,109 | 2,043 | 이 브랜치의 2,043줄 전부가 시작 핀의 첫 2,043줄 | 10.06 |

  여덟 실행 모두 `"result":"PASS"`. `c6cadf75c454` 의 길이 차는 벽시계다(60초 안에 돈 바퀴 수 — 0619 와 검수의 실행에서도 어느 쪽이 더 도는지는 실행마다 달랐다) · 한쪽만 낸 줄 0. long 임대 1건(대기 약 21분 · 실행 약 4분 · 동시 2).
  - 이 넷은 전부 `load_smaf` 로 싣는 판이라 `audio_formats.rs` 를 지나지 않는다 — 바뀐 함수를 실제로 타는 길의 증거는 위 지문의 14클립이다. J2ME `835acd535a5f`(WAV 를 `load` 로 싣는 판)는 같은 바이너리의 두 실행도 dump 가 갈려(0619 §6) 짝 실행으로 대조하지 않았다.

- **핀.** 지문과 dump 는 브랜치를 뗀 시작 핀 `251b950af` 위에서 쟀다. 그 뒤 main 이 A2b(#656 · `6f6582456` — `wie-skvm` 의 `wie_audio_clip.rs` 한 파일과 문서)로 한 걸음 가서, push 전에 그 위로 rebase 했다(충돌 0). 이 브랜치의 diff 는 그대로다: `wie-backend/` 는 rebase 앞뒤 트리가 같고(`git rev-parse <앞>:wie-backend` = `<뒤>:wie-backend`), `wie-skvm` 에 더한 것은 `#[cfg(test)]` 안의 시험 하나라 release 바이너리에 닿지 않는다. 그래서 지문 · dump 는 다시 재지 않았고, 개악 3종의 red/green(§2)과 게이트(§5)는 rebase 한 트리에서 다시 돌렸다(rebase 전 값: 408 passed · `cargo test --all` 1,100 passed — 같은 판정).
- 게임 파일 바이트 수정 0 · 해시/AID 로 고르는 행 추가 0(`docs/contracts/runtime-adjustments.tsv` 무변경) · 잠금 해제 0 · `compat.json` 무변경.

### 5. 게이트 (로컬 · 별 워크트리 · `build-slot run --` short)

- `cargo fmt --all -- --check` rc=0 · `cargo clippy --all -- -D warnings` rc=0 · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` rc=0 · `RUST_MIN_STACK=4194304 cargo test --all` rc=0(78 묶음 · 1,102 passed · 0 failed) · `cargo +beta clippy --all -- -D warnings` rc=0(beta 1.101.0-beta.3 — PR 의 beta 다리는 빈 통과라 이 로컬 실행이 그물이다).
- 개악 3종 red → 되돌림 green: §1 · §2.
- 엔진 러너 블록(`AGENTS.md` 그대로 · debug · 검증기 기본 엔진 — `audio_formats.rs` 를 만졌으므로): `draw_j2me.jar` · `helloworld_ktf.zip` · `helloworld_lgt.zip` PASS rc=0 · `keydraw_ktf.zip`(paints 79) · `keydraw_lgt.zip`(paints 55) `--inject --expect-last-frame` PASS rc=0 · `text_j2me.jar`(`--timeout 5`) PASS rc=0.
- `node scripts/check-docs-report-serial.mjs` OK(연번 0638 — 열린 PR 이 0634 ~ 0637 을 잡고 있다. 처음 받은 0637 은 push 전에 #669 가 먼저 열어 이름만 옮겼다).
- wasm 빌드 · `contract-roundtrip.mjs` 는 로컬에서 돌리지 않았다 — WASM export 표면을 건드리지 않았고 `cfg(test)` 밖에서 바뀐 것은 `chunk_end` 추출뿐이다. PR 의 `contract` · `build-web` 잡이 돈다.

### 6. 한계 · 넣지 않은 것

- **`chunk_end` 의 시험은 그 함수의 몸을 잠근다 — 부르는 자리를 잠그지는 않는다.** 호출부가 다시 `pos + 8 + len` 을 직접 적으면 이 시험은 모른다(64비트에서 그 차이를 보일 입력이 없다 — 길이가 u32 다). 넘침이 실제로 일어나는 폭에서 도는 시험(wasm32 러너)은 여전히 repo 에 없다.
- **같은 수정의 나머지 세 자리는 잠기지 않았다**: 조각 머리를 읽는 범위 `pos..pos.saturating_add(8)`(두 곳)과 WAV 의 짝수 맞춤 `end.saturating_add(len & 1)`. 끝 계산이 포화한 «뒤» 에만 닿는 자리들이고 꼴이 «8 + 길이» 가 아니라 `chunk_end` 로 묶지 않았다. 되돌려도 64비트 시험은 green 이다.
- M8 의 시험은 «같은 곡을 다시 열 때 나눠 쓴다» 를 잠근다. 해석 **횟수**를 세지는 않는다(세려면 제품 코드에 계수기가 든다).
- 검수의 나머지 발견(F3 · F4 · F7 ~ F9)은 이 티켓의 범위 밖이다. 후속 제안 0건.

### 7. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs --corpus <레인 트리의 game_lab>`(이 브랜치가 `origin/main` 에 더하거나 고친 5파일 × 코퍼스 고유 이름 469개 · 별 워크트리라 코퍼스 경로를 넘겼다): 유입 18건(BOUNDED · 25회) + 판단 필요 0건(SUFFIX-ATTACHED). 25회의 내역:

- 13회(6건) — 이 회차가 시험을 더한 `wie-skvm/.../wie_audio_clip.rs` 에 원래 있던 주석 줄이다(도구는 고친 파일의 본문 전체를 읽는다).
- 12회(12건) — 게임 이름이 아니라 **이 repo 가 커밋해 둔 러너 픽스처 여섯의 이름**(`AGENTS.md` 의 ENGINE-RUNNER 블록이 부르는 `test_data/` 의 jar · zip 여섯 — 여기에 이름을 다시 적으면 그것도 세어지므로 적지 않는다)이다. 같은 이름의 사본이 `game_lab/` 에 있어 도구가 코퍼스 이름으로 센다. 0619 §7 의 러너 블록 줄(원래 있던 줄)에 6회, 이 문서 §5 의 러너 블록 줄에 6회.

이 diff 가 더한 줄(`git diff origin/main...HEAD` 의 `+` 줄 · 도구가 찾은 이름 12개와 대조)에서 걸리는 것은 §5 의 그 한 줄뿐이다 — 게임 이름은 0회. 이 회차의 판은 전부 sha12 로만 적었다. 0619 끝의 표식도 이 브랜치의 것으로 갈았다(그 파일을 고쳤으므로).

<!-- corpus-name-inflow v1 subjects=5 tree=bba2ba7d518850e8 B=25/18 P=0/0 S=0/0 -->
