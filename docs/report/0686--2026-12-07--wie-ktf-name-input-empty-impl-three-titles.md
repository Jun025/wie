## [2026-12-07] KTF WIPI C 입력기 — `MC_imHandleInput` · `MC_imSetCurrentMode` 가 자판 조합을 돌려준다 · 이름 칸에 «temp» 가 들어가던 KTF 한 판(`30c7bd6fb01b`)이 친 글자를 받는다 (wie-ktf-name-input-empty-impl-three-titles)

**무엇을**: `wie-wipi-c/src/api/im.rs` 의 `MC_imSetCurrentMode` · `MC_imGetCurrentMode` · `MC_imHandleInput` 을 구현했다. 숫자 키는 `wie_util::keypad`(천지인 한글 · 영문 멀티탭 · 숫자)로 조합하고, 확정된 글자는 buf1 · 조합 중인 글자는 buf2 에 EUC-KR 로 돌려준다. 확정/조합을 가르는 `settle` 은 wie-lgt 에 있던 것을 `wie_util::keypad` 로 옮겨 두 통신사가 같이 쓴다(LGT 동작 변화 0 · 함수 본문 그대로). 모드 이름 표의 순서를 `EN/L · EN/S · N123 · KO` 로 바꿨다(§3). 종전의 «temp» 를 단언하던 호출 경로 시험을 새 의미의 시험으로 바꿨다.

**왜**: fpperf C1a 전수 검수(0641)가 «이름 입력이 안 되는 KTF 3판(K7)» 의 원인 자리로 이 두 함수를 지목했다. `origin/main` `2971a2625` 에서 `MC_imHandleInput` 은 숫자 키 press 마다 고정 문자열 `temp` 를 확정 버퍼에 쓰는 자리표시자였고 `MC_imSetCurrentMode` 는 `-1` 을 돌려주는 stub 이었다.

**사용자 영향**: `30c7bd6fb01b` 의 이름 입력 창에서 숫자 키로 한글 이름을 지을 수 있다. 종전에는 어떤 숫자 키를 눌러도 `temp` · `temptemp` 가 들어갔고 그 이름으로 다음 화면에 넘어갔다. 나머지 두 판은 이 변경과 무관하다(§2).

### 1. 재현 — `origin/main` `2971a2625` · release `wie_validate` · `WIE_AOT=off`

`30c7bd6fb01b` · C1a 의 키 파일(`name2`): 이름 입력 창에서 `NUM4` → 칸에 `temp` · `NUM5` → `temptemp`(8바이트로 참) · 확인 → 다음 화면의 이름 칸에 `temptemp`. 그 실행의 `stub MC_imHandleInput` 24회 · `stub MC_imSetCurrentMode` 3회.

### 2. 세 판이 타는 길은 서로 다르다

| sha12 | 이름 입력이 타는 길 | `origin/main` | 이 PR |
|---|---|---|---|
| `30c7bd6fb01b` | WIPI C `MC_imSetCurrentMode(3)` → `MC_imHandleInput` | `temp` 가 들어간다 | 친 글자가 들어가고 그 이름으로 다음 화면 |
| `9789fec50f39` | Java `InputMethodHandler`(#461 `d1ba7687a` 에서 구현) | **이미 된다** — `4 1 2 5 1 2` → 칸에 «가나» → 확인 → 그 이름을 부르는 대사 | 같은 화면(프레임 동일) |
| `8c71be3ad26d` | Java lwc 글상자(같은 #461) | 이름은 들어가고 다음 대사로 넘어간다 · 글상자가 화면에 안 그려진다 | 같다 |

- `9789fec50f39` 를 «글자가 안 들어간다» 로 적은 C1 의 실행은 키 파일의 값이었다. 그 키 파일(`2 2 3`)을 이 핀에서 다시 돌리면 숫자 키 셋이 이름 창이 뜨기 «전» 대사에서 다 쓰이고, 창에서는 확인만 눌린다(빈 이름은 거절된다). 창이 뜬 뒤에 음절을 넣는 키 파일로는 고치기 전 빌드에서도 된다.
- `8c71be3ad26d` 는 «이름부터 지어주자.» 대사에서 숫자 키 + 확인으로 다음 대사 · 집 장면까지 간다(집 이름 줄에 친 글자가 보인다). 이름을 받는 칸이 화면에 안 보이는 까닭은 이 회차가 재지 않았다 — lwc 글상자 그리기는 0515 에서 다른 판 기준으로 들어갔고, 이 판의 글상자는 0510 §3 이 따로 다룬 것이다. 이 두 함수가 아니고 이 회차의 범위 밖이다.
- 두 Java 판의 실행 로그에 `stub MC_imHandleInput` · `stub MC_imSetCurrentMode` 는 고치기 전 빌드에서도 0회다.

### 3. 의미 — 그 판이 부르는 대로 읽었다(디스어셈블 0 · 호출 인자와 화면)

`RUST_LOG=warn,wie_wipi_c::api::im=debug` 로 `30c7bd6fb01b` 의 호출을 찍고, 돌려준 값에 화면이 어떻게 답하는지로 확인했다.

- **호출**: `MC_imHandleInput(key, 2, buf1, &size1, buf2, &size2)` — type 은 늘 2(`MH_KEY_PRESSEVENT`) · 두 size 는 들어올 때 **8**(버퍼 크기) · 버퍼 주소 조합이 셋(키와 확인 · CLR 앞 · 넘침 뒤).
- **buf1 = 확정 · buf2 = 조합 중**: buf2 에 준 글자는 이름 뒤에 붙어 보이고 다음 호출의 값으로 바뀐다. buf1 에 준 글자는 이름에 붙는다. wie-lgt 의 0x130 이 LGT 한 판에서 읽은 것(0474 §2)과 같다.
- **`0x9d` = 조합 끝내기**: 그 판은 확인 · CLR 앞 · 다섯째 글자가 넘칠 때 `0x9d` 를 보낸다. 조합 중이던 글자를 buf1 로 돌려주면, 확인은 그 글자까지 이름으로 받고 CLR 은 한 글자를 지운다. 넘침 자리는 돌려받은 것을 버린다(이름은 4자에서 멈춘다).
- **`*` · `#`** 도 그대로 넘어온다(`0x2a` · `0x23`). 숫자가 아닌 키는 전부 조합을 끝낸다 — 그 두 키가 실기에서 따로 하는 일(기호 · 모드 넘기기)은 재지 않았다. 그 판은 그 키로 모드를 바꾸지 않는다(화면의 «가» 표시 그대로 · `MC_imSetCurrentMode` 0회).
- **모드 번호**: 그 판은 이름을 묻지 않고 번호로 건다 — 부팅 때 `2` 두 번, «한글 4자까지» 라고 적힌 이름 창에서 `3`. `MC_imGetSupportedModes`(이름 표)는 부르지 않는다. KTF Java 두 판(`9789fec50f39` · `b22a7fcfb406`)도 이름 창에서 `3` 을 걸고 한글을 받는다(wie-wipi-java `InputMethodHandler::MODES`). 그래서 번호는 그 표의 순서(0 영문 대 · 1 영문 소 · 2 숫자 · 3 한글)를 따랐고, 이름 표도 같은 순서로 맞췄다. 0 ~ 2 는 그 표와 같은 가정이다(잰 것은 3 하나). 모드를 한 번도 걸지 않은 판의 모드는 0 이다(잰 기본값이 아니다).
- **press 가 아닌 이벤트**(release 3 · repeat 4)는 아무것도 치지 않는다 — 종전 자리표시자의 판단 그대로다.
- 돌려주는 값은 «두 버퍼 가운데 하나라도 글자가 있으면 1». 그 판이 이 값을 쓰는지는 재지 않았다.

### 4. 구현

- 상태(모드 · 마지막 키와 시각 · 조합 중인 글자의 키들)는 게스트 전역 `0x7fff1028`(80바이트)에 둔다 — 에뮬레이터마다 따로다.
- 같은 키를 1초 안에 다시 누르면 글자를 넘긴다(`keypad::MULTITAP_MS` · LGT · Java 와 같은 창).
- 쓰는 바이트는 들어온 size(버퍼 크기)를 넘지 않는다.

### 5. 검증

- **호출 경로 시험** `wie-ktf` `native_input_composes_and_commits_keypad_text`: 게스트가 닿는 두 표 칸(`interface_3` · graphics 표)으로 SVC 를 불러 한글 조합 · `0x9d` 확정 · 멀티탭 창 · 숫자 · 버퍼 크기 0 · 범위 밖 모드를 단언한다.
  - `MC_imSetCurrentMode` 를 stub(`-1`)으로 되돌리면 red(`left: 4294967295 right: 0`).
  - `MC_imHandleInput` 을 `origin/main` 의 본문으로 되돌리면 red(`left: ([116, 101, 109, 112], [])` = `temp`).
- **화면** — 고친 release 빌드 · `WIE_AOT=off`:
  - `30c7bd6fb01b` `4 1 2 5 1 2` + 확인: 칸에 ㄱ → 기 → 가 → 간 → 가니 → 가나, 다음 화면의 이름 칸에 «가나» · `stub MC_im*` 0회. 같은 키 파일의 고치기 전 빌드는 `temptemp`.
  - 넘침: 다섯째 글자는 잠깐 보였다가 사라지고 이름은 4자로 넘어간다. CLR: 한 글자씩 지워지고 빈 칸에서 한 번 더 누르면 앞 화면으로 나간다.
  - `9789fec50f39` · `8c71be3ad26d`: §2.
- **표본 회귀**: §6.
- 네 게이트 + beta · 엔진 러너: 회신에 적었다.

### 6. 표본 회귀 — census 탐침 A · B(30초) · 고치기 전/후 빌드

`scripts/census-drive.sh --only probe` 를 같은 17판에 두 번 돌렸다(고치기 전 `2971a2625` 빌드 · 고친 빌드 · `WIE_AOT=off`).

- 표본 = KTF 11 + LGT 6. KTF: `MC_imSetCurrentMode` 를 부르는 5판(`30c7bd6fb01b` `362c57e2b2b7` `4a4d2ac046f7` `7d007391e4a1` `f981d228b757`) · Java 입력기를 쓰는 5판(`9789fec50f39` `8c71be3ad26d` `b22a7fcfb406` `d448aee68157` `0c67145b11df`) · 가드 `49ade89578c5`. LGT: 가드 `ddd885583b15` + 라이브 5(`13d7e3c21856` `1b107b96bf4e` `4ece6eeeaa04` `a30bbe008b5e` `b475b6399684`) — `settle` 을 옮긴 쪽.
- **17/17 이 전 · 후 · 지원 현황(`compat.json`) 셋 다 boot · render · input `ok`.** 탐침 A 는 양쪽 모두 `PASS` · 키 27/27, sound 같음, 예외 수 판마다 같음. `regression-diff.mjs changed` 는 0행.
- `stub MC_im*` 경고: 전 빌드 12회 → 고친 빌드 0회(각 34 실행 합).
- 30초 탐침은 이름 입력 창까지 가지 않는다 — 그 창은 §5 의 키 파일 실행이 잰다.

### 7. 남은 것

- `30c7bd6fb01b` 의 `compat.json` `progress: stuck` 은 다시 재지 않았다(진도 실행은 판당 600초 정책 · 착지 뒤의 일).
- `8c71be3ad26d` 의 안 보이는 이름 칸은 원인을 재지 않은 채 남는다(0641 §K7 의 «입력 칸이 그려지는지부터 잰다» 그대로). 새 제안 카드는 없다.
- 이 PR 은 KTF 의 `MC_imGetCurrentMode` 도 stub(`-1`)에서 «건 번호» 로 바꾼다. 지원 현황의 KTF 한 판(`7d007391e4a1`)이 부팅 때 한 번 부른다.

<!-- corpus-name-inflow v1 subjects=7 tree=99ff840e88fc943a B=15/6 P=0/0 S=7/1 -->
