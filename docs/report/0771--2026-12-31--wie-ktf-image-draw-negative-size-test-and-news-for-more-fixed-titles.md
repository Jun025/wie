## [2026-12-31] PR 788 이 바꾼 음수 크기 그리기를 시험으로 잠그고, 함께 좋아진 세 판을 이용자 소식에 보탰다 — 널 포인터를 거친 쓰기의 첫 경고에는 게스트 `pc` 를 싣는다 (wie-ktf-image-draw-negative-size-test-and-news-for-more-fixed-titles)

**무엇을**: ⑴`MC_grpDrawImage` 가 음수 폭이나 높이로 불리면 아무것도 그리지 않는다는 것을 `wie-wipi-c` 의 단위 시험으로 잠갔다. ⑵PR 788 로 화면이 좋아진 등재 판 `4a4d2ac046f7` · `f981d228b757` · `7e2247bdf565` 의 전후 화면을 열어 보고 소식 두 건을 넣었고, `33801c1ba14f` 의 소식에 들판의 하늘과 상태 칸 색을 더했다. ⑶`5cb2f7a4c1b7` 의 소식 문장을 «처음 켠 때부터 10분»으로 바로잡았다. ⑷널 포인터를 거친 쓰기의 첫 경고가 그 쓰기를 한 명령의 주소를 싣는다.

**왜**: 발권 `wie-ktf-image-draw-negative-size-test-and-news-for-more-fixed-titles` — PR 788 검수의 F1 · F2 · F5 와 PR 786 검수의 발견 1.

**사용자 영향**: 엔진이 그리는 화면은 달라지지 않는다. 지원 목록의 판별 변경 이력에 세 판의 고쳐진 내용이 새로 보이고, 두 판의 문장이 본 것과 맞게 바뀐다. 목록 행의 값은 바꾸지 않았다.

### 1. 음수 크기의 `MC_grpDrawImage` (F1)

PR 788 앞에는 폭과 높이를 `as u32` 로 읽어 음수가 «그림 끝까지»가 됐고, 지금은 `sx + w` · `sy + h` 를 부호 있는 채로 그림 크기와 견줘 그릴 것이 없으면 돌아간다. 옆의 `draw_rect` · `fill_arc` 와 같은 답이다.

`an_image_drawn_with_a_negative_size_leaves_the_target`: 불투명 2×2 그림을 `0xaaaa` 로 채운 2×2 대상에 그린다. 크기 `(2, 2)` 는 네 화소를 다 덮고(시험이 비어 있지 않다는 대조), `(-1, 2)` · `(2, -1)` · `(-1, -1)` 은 대상을 그대로 둔다.

되돌림: `draw_image` 의 두 줄을 `sx as i64 + w as u32 as i64` 꼴로 돌리면 이 시험만 red 다(옆의 `an_image_is_stored_as_…` 는 통과한다 — 이 동작을 잡던 시험이 없었다는 검수의 말과 맞는다).

```
assertion `left == right` failed: w -1, h 2
  left: [4522, 4522, 4522, 4522]
 right: [43690, 43690, 43690, 43690]
```

### 2. 함께 좋아진 판의 전후 화면 (F2)

**방법**: 전 = `83363e791`(PR 788 의 first parent)을 `git archive` 로 스크래치에 풀어 지은 release `wie_validate`. 후 = 이 브랜치의 release `wie_validate`(PR 788 이 든 `76f35225c` + 이 회차의 두 `.rs` 변경). `WIE_AOT=off` · `--emulated-clock` · `--inject`. 게임 파일은 코퍼스의 그 자리에서 읽었다(스크래치에는 sha12 이름의 심링크만 · 복사 0 · 풀기 0). 세 판 모두 널 쓰기가 없어(`RUST_LOG=warn` 80초 실행에서 그 경고 0줄) 이 회차의 엔진 변경은 아래 비교에 닿지 않는다.

- ⒜ 기본 27키 뒤 80초까지 대기(`--keep-timeout --timeout 80 --shot-every 2`) — 네 판 × 두 바이너리, `build-slot --long` 임대 한 건(27초).
- ⒝ 기본 키 이름을 네 번 이은 `--keys`(108키 · 에뮬레이션 68.6초) — 세 판 × 두 바이너리, 임대 한 건.
- ⒞ `scripts/play-step.mjs` 로 한 걸음씩 걸어 만든 대본을 두 바이너리에 같이 넣음(아래 대본) — 판마다 short 임대.

| 판 | ⒜ 달라진 캡처 | ⒝ | ⒞ |
|---|---|---|---|
| `4a4d2ac046f7` | 0 / 67 | 0 / 143 | 상점 길 19 / 30 · 플레이 길 30 / 41 |
| `f981d228b757` | 0 / 67 | 0 / 143 | 상점 길 19 / 30 · 플레이 길 30 / 41 |
| `7e2247bdf565` | 10 / 67 | 55 / 143 | — |
| `33801c1ba14f` | 6 / 29 | — | 들판 길 23 / 36 |

- 앞의 두 판은 기본 키가 도움말 쪽으로 들어가 거기 머문다 — ⒜ · ⒝ 에서 한 장도 안 달라진 까닭이고, 그래서 손으로 걸었다. 둘은 크기가 같은 파일이고 상점 길의 후 캡처 30장이 서로 바이트까지 같다.
- `33801c1ba14f` 은 기본 키의 22번째에서 스스로 끝난다(두 바이너리 모두 `UNMEASURED` · `clean exit` · 15.4초). 들판은 손으로 걸어 봤다.
- 결과 줄은 판마다 전후가 같다(`PASS` · `deadline` · 주입 전부 · paints 동일). `7e2247bdf565` 만 `emulated_ms` 가 3 ~ 12 ms 다르다(§3).

**열어 본 화면** — 전부 `~/.local/share/wie-evidence/wie-ktf-image-draw-negative-size-test-and-news-for-more-fixed-titles/` 아래이고(저장소 · 코퍼스 · 깃이 추적하는 곳 밖), 같은 이름의 파일이 `before/` 와 `after/` 에 있다.

| 판 | 경로(`{before,after}/` 아래 파일) | 전 | 후 |
|---|---|---|---|
| `4a4d2ac046f7` | `4a4d2ac046f7/shop/…__08_RIGHT.png` | 아이템 상점의 간판 · 코인 수 · 값 숫자 · 아이템 아이콘이 파란 세로줄 무늬 | 간판 글자, 코인 수, 값 «300», 아이콘이 제 그림 |
| | `4a4d2ac046f7/shop/…__06_OK.png` | 지도 왼쪽 위의 코인 아이콘과 집 위 커서 캐릭터가 세로줄 | 둘 다 제 그림 |
| | `4a4d2ac046f7/play/…__16_OK.png` | 플레이 중 주인공 · 점수 숫자 · 목숨 하트 · 아래 칸 아이콘이 세로줄 | 주인공, 점수 «6», 하트, 아이콘이 제 그림 |
| | `4a4d2ac046f7/play/…__09_OK.png` | 시작 장면의 주인공과 숫자가 세로줄 | 제 그림 |
| `f981d228b757` | `f981d228b757/shop/…__08_RIGHT.png` | 위 판의 상점과 같은 무늬 | 같은 제 그림 |
| | `f981d228b757/shop/…__07_OK.png` | 가진 아이템 화면의 간판 · 아이콘 · 내구력 표시가 세로줄 | 제 그림 |
| | `f981d228b757/play/…__16_OK.png` | 위 판의 플레이와 같은 무늬 | 같은 제 그림 |
| `7e2247bdf565` | `7e2247bdf565/idle80/…__t034.0.png` | 설명 대화 장면의 왼쪽 위에서 아래로 깨진 글자 기둥 | 기둥이 없고 그 자리에 인물이 보인다 |
| | `7e2247bdf565/idle80/…__t060.0.png` | 오른쪽 가장자리를 따라 깨진 글자 기둥 | 기둥이 없다 |
| | `7e2247bdf565/keys4x/…__54_OK.png` | 오른쪽 위 인물이 글자 기둥에 가려 있다 | 인물과 이름표가 보인다 |
| `33801c1ba14f` | `33801c1ba14f/default27/…__18_DOWN.png` | 제목 화면의 하늘이 짙은 파랑(`#0035de`) | 밝은 하늘색(`#319aff`) |
| | `33801c1ba14f/field/…__11_OK.png` | 들판의 하늘이 밝은 초록(`#00ce7b`), 아래 상태 칸이 초록(`#00db21`) | 하늘이 밝은 회색(`#cecece` · 구름의 윗면이 그보다 밝은 `#efefef`), 상태 칸이 주황(`#de6531`) |

대본(키 이름과 간격뿐 · `docs/keys/` 에는 넣지 않았다 — 이름에 sha12 가 든 대본은 주간 진도 감시가 벽시계로 돌린다):

```
상점 길(두 판 공용)   WAIT:6 OK:3 OK:3 STAR:3 STAR:3 OK:3 OK:3 RIGHT:3 DOWN:2 DOWN:2 RIGHT:3
플레이 길(두 판 공용) WAIT:6 OK:3 OK:3 STAR:3 STAR:3 OK:3 DOWN:2 OK:4 OK:5 OK:4 OK:1 OK:1 OK:1 OK:1 OK:1 OK:4
들판 길(33801c1ba14f) WAIT:8 HASH:4 RSOFT:3 OK:4 OK:4 OK:5 HASH:6 HASH:6 RIGHT:2:1 RIGHT:2:1 OK:2
```

### 3. `7e2247bdf565` 의 80초 창 끝 — 검수 F6 을 다시 봤다

재현된다. 전후가 «글자 기둥» 말고도 갈리고, 어느 쪽이 나은지는 창마다 다르다.

- ⒜(대기 창): 64 ~ 72초의 다섯 장은 전후가 바이트까지 같다. 74초에 몬스터의 자리가 다르고(`idle80/…__t074.0.png`), 76초에 HP 막대가 전 약 70% · 후 약 10% 이며, 78초에 전은 캐릭터가 들판에 서 있고 후는 사망 안내와 마을로 돌아가는 초읽기다(`…__t078.0.png`).
- ⒝(키를 끝까지 넣는 창): 마지막 장(`keys4x/…__108_OK.png`)에서 전은 HP 막대가 비어 있고 캐릭터가 보이지 않으며, 후는 캐릭터가 서 있고 HP 가 차 있다. ⒜ 와 반대 방향이다.
- 같은 바이너리로 ⒜ 를 다시 돌리면 같다(후: paints 3066 · ticks 3087 · `emulated_ms` 80024 가 두 번 같다). 그러니 PR 788 이 만든 차이다.
- 양쪽 다 오류 없이 끝까지 돈다(`PASS` · `deadline`). 본 것은 «몬스터가 다르게 움직인다»까지이고, 한쪽으로 나빠졌다는 근거는 없다.
- 원인은 확인하지 못했다. 검수의 추정(그림의 저장 크기가 바뀌어 할당 배치가 달라진 영향)을 가리거나 받칠 실험은 하지 않았다.

그래서 이 판의 소식은 본 것 하나 — 대화 장면의 글자 기둥 — 만 말한다.

### 4. 이용자 소식

| 파일 | 한 일 | 문장 |
|---|---|---|
| `2026-12-31-striped-play-and-shop-pictures-are-drawn-clearly.json` | 새로 · `4a4d2ac046f7` `f981d228b757` | 게임 중의 주인공과 점수 숫자, 아이템 상점의 간판과 아이콘이 세로줄 무늬로 깨져 보이던 것을 고쳤어요. 이제 제 그림으로 나와요. |
| `2026-12-31-garbled-text-column-no-longer-covers-the-dialogue.json` | 새로 · `7e2247bdf565` | 설명 대화가 나올 때 화면 한쪽에 깨진 글자가 세로로 길게 겹쳐 보이던 것을 고쳤어요. 그 글자에 가려 있던 인물이 이제 보여요. |
| `2026-12-31-title-sky-has-its-own-colour.json` | 문장 고침 · `33801c1ba14f` | 제목 화면과 들판의 하늘, 화면 아래 상태 칸이 엉뚱한 색으로 칠해지던 것을 고쳤어요. 이제 제목의 하늘은 밝은 하늘색, 들판의 하늘은 밝은 회색, 상태 칸은 주황색으로 나와요. |
| `2026-12-31-striped-screen-fixed-and-file-joins-the-list.json` | 문장 고침 · `5cb2f7a4c1b7`(F5) | «마을을 걸어 다니며 10분 동안» → «게임을 처음 켠 때부터 10분 동안» |

- 새 두 건의 `pr` 은 화면을 고친 PR 788 을 가리킨다(이 PR 은 소식만 넣는다). `enginePin` 은 계약대로 비워 두었고, 빌드가 이 파일을 들인 착지로 채운다 — 그 핀에도 고친 엔진이 들어 있다.
- `node scripts/player-data.mjs` rc 0 · 435 titles · 242 updates. `compat.json` 은 건드리지 않았다.

### 5. 널 쓰기의 첫 경고에 게스트 `pc`

경고는 `Arm32CpuMemory::get_page` 에서 났는데 거기는 `pc` 를 모른다 — Thumb 은 `Cpu::run_thumb` 이 여러 명령을 한 번에 돌리고 `pc` 를 지역 변수에 둔다. 그래서 프로세스의 첫 널 쓰기는 주소를 `memory_error` 에 남긴다. 그 칸이 차면 `run_thumb` 은 그 명령 바로 뒤에서 돌아오고(`faulted`), 두 실행 루프가 그 값을 읽는다: `NULL_READ_LIMIT` 이상이면 종전대로 오류, 미만이면 `pc` 를 붙여 경고하고 계속 돈다. 페이지 0 이 비어 있을 때 진짜 오류의 주소는 늘 그 한계 이상이라 두 뜻이 겹치지 않는다.

- 명령마다의 값은 늘지 않는다. 루프가 새로 하는 비교는 이미 있던 «칸이 찼는가» 가지 안에 있다.
- 프로세스당 1회는 그대로다(`NULL_WRITE_SEEN`). 둘째부터는 칸에 남기지 않는다.
- `pc` 는 «멈춘 자리 앞 명령»으로 센다(Thumb −2 · ARM −4). 쓰기 명령은 분기하지 않는다.
- 같은 명령이 한계 이상에서 진짜 오류까지 내면(`0xffc` 의 `stmia`) 오류가 이기고, 그 1회의 경고는 줄 없이 쓰인다. 실행은 종전대로 그 오류로 끝난다.
- 웹의 AOT 실행기는 건드리지 않았다(제품은 `aot: None`).

시험: `a_run_that_stops_behind_a_null_store_names_it_and_goes_on` — Thumb 과 ARM 의 `str r0, [r0]`(r0 = 0) 뒤에서 `stopped_after` 가 그 명령의 주소를 내고, 다음 명령이 이어 돌며, 페이지 0 은 비어 있다. 어느 시험의 쓰기가 프로세스의 첫째가 될지는 정해지지 않으므로 경고 줄 자체는 단언하지 않는다(고침 회차가 이 시험을 두 루프와 «프로세스당 1회»로 넓혔고, 첫째가 되게 하는 법도 바꿨다 — §9). 종전의 `guest_reads_through_null_are_zero_and_writes_there_are_dropped_…` 는 쓰기 뒤의 단언을 새 읽기 `fault()`(한계 이상만 오류)로 바꿨다 — 루프가 오류로 올리는 조건과 같은 식이다.

돌연변이(각각 그 시험만 따로 돌려 그 쓰기가 프로세스의 첫째가 되게 했다):

| 바꾼 것 | 결과 |
|---|---|
| `stopped_after` 가 빼지 않는다 | 새 시험 red — `left: 196612` · `right: 196610` |
| 두 루프가 칸이 차면 종전처럼 무조건 오류 | 새 시험 red — `InvalidMemoryAccess(0)` |

실제 판: `c36cbe78011f` 의 착유 대본(`docs/keys/ktf-c36cbe78011f-milking.keys` · 신고 묶음의 저장을 `--import-saves` 로 · `--emulated-clock` · `WIE_AOT=off` · `RUST_LOG=warn`)에서

```
WARN wie_core_arm::engine::arm32_cpu: guest write through a null pointer (0x3c) at pc=0x11c120 — dropped; logged once per process
```

가 한 번 찍히고, 결과는 `PASS` · `deadline` · 14/14 · paints 1603 으로 PR 786 검수가 잰 값과 같다.

### 6. 게이트

```
rc=0 :: cargo fmt --all -- --check
rc=0 :: cargo clippy --all -- -D warnings
rc=0 :: cargo clippy --target wasm32-unknown-unknown -- -D warnings
rc=0 :: cargo clippy --target wasm32-unknown-unknown -p wie_featurephone -- -D warnings
rc=0 :: cargo +beta clippy --all -- -D warnings
rc=0 :: env RUST_MIN_STACK=4194304 cargo test --all          # 1227 passed · 0 failed · 1 ignored
```

두 번 돌렸다. 첫 번은 fmt 만 red 였고(새 시험 두 줄의 줄바꿈 · 나머지 rc 0 · 1227 passed), `cargo fmt` 뒤 최종 트리에서 다시 돌린 것이 위다.

엔진 러너(`AGENTS.md` «ENGINE-RUNNER»): `draw_j2me.jar` · `helloworld_ktf.zip` · `helloworld_lgt.zip` `PASS` · `keydraw_ktf.zip` · `keydraw_lgt.zip` `--inject --expect-last-frame` `PASS` · rc 0(27/27 · paints 79 · 55) · `text_j2me.jar` `PASS`. `npm run audit` `AUDIT PASSED` · `check-docs-report-serial` OK(0771). beta 는 로컬 한 줄이 그물이다(PR 의 beta 다리는 빈 통과).

### 7. 한계 — 보지 않은 것

- 세 판에서 본 것은 위 대본이 닿은 화면까지다. `4a4d2ac046f7` · `f981d228b757` 은 첫 마을의 첫 판 몇 초, `7e2247bdf565` 는 첫 들판, `33801c1ba14f` 은 첫 들판의 첫 화면이다.
- `7e2247bdf565` 의 전후 갈림(§3)의 원인은 모른다.
- 경고의 `pc` 가 그 쓰기 명령을 가리키는지는 단위 시험(Thumb · ARM 한 명령씩)과 한 판의 한 줄로 봤다. 그 주소의 명령을 풀어 읽지는 않았다.
- 브라우저에서는 돌려 보지 않았다. 본 것은 `wie_validate` 의 캡처와 로그다.

후속 제안 0.

### 8. 게임 파일명 유입

- `node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 7파일의 본문 전체 · 커밋 뒤에 쟀다): 유입 8회 / 8쌍(BOUNDED) · 판단 필요 0회 / 0쌍(SUFFIX-ATTACHED) · PREFIX-EMBEDDED 0회 / 0쌍.
- 여덟 가운데 여섯은 이 문서 §6 의 시험 픽스처 이름이다 — 저장소에 커밋된 픽스처이지 게임이 아니다. 나머지 둘은 `wie-wipi-c/src/api/graphics.rs` 에 이 회차 앞부터 있던 주석 두 줄이고(픽스처 이름 하나 · 게임 이름 하나), 이 회차가 더한 줄이 아니다.
- 이 문서 · 소식 · 커밋 · PR 본문에는 게임 이름을 적지 않았고 sha256 은 앞 12자까지다(소식의 `titles` 칸은 계약대로 전체 해시다).

### 9. 고침 회차 — 검수(게이트②)의 F1 · F2 · F3 (2026-12-31 · `wie-ktf-image-draw-negative-size-test-and-news-for-more-fixed-titles-fix`)

제품 동작은 바뀌지 않았다. 고친 것은 소식의 낱말 하나, 이 문서의 표, 시험 하나다.

**F1 — 색.** `33801c1ba14f` 소식의 «들판의 하늘은 흰색»이 틀렸다. 그 하늘은 `#cecece` 다. «밝은 회색»으로 고쳤다(소식 · §2 표 · §4 표 · PR 본문). §2 표는 하늘과 구름의 밝기를 뒤바꿔 적었고(«흰색(회색 구름)»), 전 화면의 상태 칸을 «청록»이라 적었는데 바탕은 초록이다 — 둘 다 고치고 값을 옆에 적었다.

재는 법: 증적 디렉터리의 캡처(8-bit RGBA PNG)를 풀어 색별 화소 수를 셌다. 전후 짝은 값이 달라진 화소만 셌다. 스크립트는 스크래치에 두었고 저장소에 넣지 않았다.

| 적은 색 | 어디에 | 캡처 | 화소 값 | 판정 |
|---|---|---|---|---|
| 제목의 하늘 «밝은 하늘색» | 소식 · §2 | `default27/after/…__18_DOWN.png` | 위쪽 `#319aff`(y 40 ~ 79 의 73.6%) · 아래쪽 `#7bbeff`(y 160 ~ 199 의 45.6%) | 맞다 |
| 들판의 하늘 «흰색» | 소식 · §2 · §4 | `field/after/…__11_OK.png` | `#cecece` — 위 80줄의 100% · 들판에 선 캡처 10장이 모두 같다 | 틀렸다 → «밝은 회색» |
| 상태 칸 «주황색» | 소식 · §2 | 같은 장 | `#de6531`(y 280 ~ 319 의 68.1%) | 맞다 |
| «회색 구름» | §2 | 같은 장 | 구름의 윗면 `#efefef` · 그늘 `#c5cad6` `#b5bac5` — 하늘(`#cecece`)보다 윗면이 밝다 | 뒤바뀌었다 → 고침 |
| 전: 제목의 하늘 «짙은 파랑» | §2 | `default27/before/…__18_DOWN.png` | `#0035de` · `#007dff`(달라진 14,595화소의 65.6% · 34.4%) | 맞다 |
| 전: 들판의 하늘 «밝은 초록» | §2 | `field/before/…__11_OK.png` | `#00ce7b` — 위 80줄의 100% · 10장 모두 | 맞다 |
| 전: 상태 칸 «청록» | §2 | 같은 장 | 바탕 `#00db21`(달라진 40,001화소의 24.5%) · 그 안의 무늬가 `#00ffef`(6.8%) | 틀렸다 → «초록» |
| 전: «파란 세로줄 무늬» | §2 | `4a4d2ac046f7/shop/before/…__08_RIGHT.png` | 달라진 7,713화소 가운데 `#ffffff` 40.6% · `#001cff` 26.1% | 맞다 |

다른 세 소식(`4a4d2ac046f7` · `f981d228b757` / `7e2247bdf565` / `5cb2f7a4c1b7`)의 문장에는 색을 가리키는 낱말이 없다.

**F2 · F3 — 시험.** `a_run_that_stops_behind_a_null_store_names_it_and_goes_on` 을 넓혔다(시험 수는 그대로다).

- 같은 두 걸음(Thumb · ARM 의 널 쓰기)을 백엔드가 없는 엔진과 아무것도 컴파일하지 않은 백엔드가 붙은 엔진에 넣는다. 뒤쪽은 `run` 의 둘째 루프가 명령을 하나씩 해석한다 — 검수가 «시험이 없다»고 한 자리다.
- 쓰기마다 그 앞에서 `NULL_WRITE_SEEN` 을 내린다. 그래서 그 쓰기가 프로세스의 첫째가 되고 실행이 실제로 그 뒤에서 선다. 종전에는 이 시험만 따로 돌려야 그랬다.
- 끝에서 널 쓰기를 두 번 한다. 첫 번이 프로세스의 첫째였든 아니든 둘째는 그 뒤이므로, 둘째가 오류 칸에 아무것도 남기지 않아야 한다.

순서: 플래그를 내리는 것은 이 시험뿐이다. 다른 시험의 널 쓰기가 «내린 뒤 · 내 쓰기 앞»에 끼어들면 그 걸음은 세우지 않고 지나가지만, 단언은 세웠든 아니든 참이라 거짓 red 는 없다. 끝의 두 번 쓰기는 같은 스레드에서 잇달아 하므로 그 사이에 플래그를 내릴 시험이 없다 — 그래서 그 단언을 다른 시험에 두지 않고 여기에 두었다.

되돌림(각각 `cargo test -p wie-core-arm --lib` 전체를 세 번 — 병렬 그대로):

| 바꾼 것 | 결과 |
|---|---|
| `run` 의 둘째 루프만 종전처럼 무조건 오류(F2) | 3/3 red — 이 시험 하나 · `InvalidMemoryAccess(0)` · 200 passed · 1 failed |
| `get_page` 가 `NULL_WRITE_SEEN` 을 보지 않고 매번 남긴다(F3) | 3/3 red — 이 시험 하나 · `left: Some(60)` · `right: None` · 200 passed · 1 failed |
| 되돌림을 푼 트리 | 5/5 통과 — 201 passed · 0 failed · 1 ignored |

한계: 위의 «끼어듦»이 일어난 회에는 F2 의 되돌림이 그 걸음에서 잡히지 않는다(네 걸음 가운데 백엔드 쪽 둘이 다 그래야 놓친다). 잰 세 번에서는 일어나지 않았다.

게이트(고침 회차의 최종 트리 · 커밋 앞):

```
rc=0 :: cargo fmt --all -- --check
rc=0 :: cargo clippy --all -- -D warnings
rc=0 :: cargo clippy --target wasm32-unknown-unknown -- -D warnings
rc=0 :: cargo clippy --target wasm32-unknown-unknown -p wie_featurephone -- -D warnings
rc=0 :: cargo +beta clippy --all -- -D warnings
rc=0 :: env RUST_MIN_STACK=4194304 cargo test --all          # 1227 passed · 0 failed · 1 ignored
```

엔진 러너 여섯 `PASS` · rc 0(`keydraw_*` 27/27 · paints 79 · 55). `node scripts/player-data.mjs` rc 0(435 titles · 242 updates) · `check-compat-revert` «착지 기준 바뀐 행 0» · `check-docs-report-serial` OK. 후속 제안 0.

<!-- corpus-name-inflow v1 subjects=7 tree=e1de9377d043675d B=8/8 P=0/0 S=0/0 -->
