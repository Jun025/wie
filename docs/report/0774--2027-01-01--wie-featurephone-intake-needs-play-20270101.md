## [2027-01-01] 이용자 보관함에서 온 목록 밖 한 판(`ef91e2719786`)은 첫 화면이 «인증 실패» 안내이고 어떤 키로도 넘어가지 않는다 — 대본 없음 · 판정은 `needs-play` 그대로 (wie-featurephone-intake-needs-play-20270101)

**무엇을**: `bin/fp-report-autopilot --intake-issue` 가 `needs-play [input-none]` 으로 넘긴 LGT 한 판(`ef91e2719786` · `clet`)을 화면을 보며 조작했다. 부팅 1초 안에 «인증 실패로 게임을 더 진행할 수 없다»는 안내가 뜨고, 그 뒤로는 화면이 한 번도 바뀌지 않는다. 대본 6개(재생 23회)를 돌렸고 마지막 화면은 23장 모두 같은 파일이다. 플레이 구간에 닿는 대본을 찾지 못했으므로 묶음에 `play.keys` 를 두지 않았고, `intake-verify.mjs … --keys` 재판정도 돌리지 않았다 — `verify.json` 은 처음 판정 그대로다. 저장소에 남기는 것은 이 문서 하나다.

**왜**: `needs-play` 는 «범용 키 순서로는 플레이 구간에 닿지 못했다»이고, 그 다음은 화면을 보는 레인이 대본을 찾는 것이다(기획 정본 `~/orchestrator/planning/featurephone-catalog-lead-v1.md` §6). 이 판은 찾을 대본이 없는 경우였다 — 키가 듣지 않는 것이 아니라 게임이 스스로 진행을 막은 화면이다.

**사용자 영향**: 없다. 엔진 · wasm · 지원 목록 · 게임 파일은 건드리지 않았다(Rust 변경 0 · `docs/player-data/` 변경 0). 이 파일을 올린 이용자의 보관함 표시는 이 회차로 바뀌지 않는다.

### 1. 화면

- 판정 도구가 남긴 캡처 58장(키 27개를 누른 실행 28장 + 누르지 않은 실행 30장 · 묶음의 `verify/A` · `verify/B`)은 전부 한 파일이다(sha256 앞 16자 `66a110def6997742`). 1초 시점 캡처부터 그 화면이다.
- 화면의 내용: 검은 바탕에 «(인증실패)» 제목 · «인증실패로 인해 게임을 더이상 진행하실 수 없습니다.» · 그 아래 판권사 고객센터 연락처 세 줄. 메뉴 · 선택지 · 소프트키 표시는 없다.
- 이 회차가 `origin/main`(`198a05a4a` — 처음 판정의 `wiePin` 과 같다)으로 다시 지은 `wie_validate` 로 본 첫 화면도 같은 파일이다.

### 2. 해 본 키 순서 — 대본 6개 · 재생 23회 · 화면 1종

전부 `node scripts/play-step.mjs <파일> --keys <대본> --append …`(`--emulated-clock`)이다. `changed` 는 play-step 이 앞 재생의 마지막 화면과 견준 값이고, 마지막 화면의 해시는 23회 모두 `66a110def6997742` 다.

| # | 대본 | 재생 | 들어간 키 | 결과 |
|---|---|---|---|---|
| 1 | `WAIT:5` | 1 | 0 | 안내 화면 · paints 350 |
| 2 | `WAIT:90` | 1 | 0 | 같은 화면 · paints 3977 · 에뮬레이션 시계 93.8초 — 기다려도 넘어가지 않는다 |
| 3 | `WAIT:5` 뒤 `CLR CALL NUM0 NUM2 NUM3 NUM4 NUM6 NUM7 NUM8 NUM9` 를 2초 간격으로 하나씩 덧붙임 | 11 | 10/10 | 키마다 `changed:false` · `cells_apart:0` |
| 4 | `WAIT:5` 뒤 `OK CLR LSOFT RSOFT CALL STAR HASH` 를 2.5초씩 길게 누름(`:4:2.5`) | 8 | 7/7 | 키마다 `changed:false` · `cells_apart:0` |
| 5 | 부팅 대기 없이(`-- --boot-secs 0.1`) `OK OK LSOFT RSOFT CLR NUM1 OK OK` 를 0.2초 간격 · 끝에 `WAIT:5` | 1 | 8/8 | 같은 화면 — 안내가 뜨기 전에 눌러도 같다 |
| 6 | `WIE_AOT=off`(제품과 같은 인터프리터)로 `WAIT:5 OK:2 CLR:2` | 1 | 2/2 | 같은 화면 |

- 판정 도구의 기본 27키는 `OK LSOFT NUM5 DOWN UP LEFT RIGHT RSOFT STAR HASH NUM1` 11종을 눌렀다. 3번이 나머지 10종을 눌렀으니 `wie_validate --keys` 가 받는 키 21종 전부를 이 화면에서 한 번 이상 눌렀다.
- 모든 재생이 `result: PASS` · `stop: deadline` 이다 — 판은 죽지 않고 그 화면을 계속 그린다(스스로 끝나지 않는다).
- 걸린 시간: 이 파일에 약 45분(다시 짓기 포함). 60분 상한 안에서 멈췄다 — 키를 더 늘려도 볼 것이 없다고 판단한 근거는 §3 이다.

### 3. 왜 키로는 넘어가지 않는가 — 읽은 것과 읽지 못한 것

묶음의 `game.bin` 을 그 자리에서 메모리로만 읽었다(`python3 -I` 의 `zipfile` · 디스크에 푼 것 0).

- 안내 문구는 본체 실행 이미지 안에 한 벌 있고, 그 앞뒤 1.5KB 안에 단말 속성 이름 `PHONENUMBER` · `PHONEMODEL` · `MODEL`, 낱말 `AUTH` · `PASSWD`, 인증 라이브러리의 식별자, 변조 경고 문장, 단말 모델명 목록이 모여 있다. 그리고 그 자리에서 이름으로 가리키는 파일 하나가 꾸러미의 사설 폴더(`P/`)에 들어 있다 — 올린 이용자 이전의 단말에서 만들어진 파일 둘(63바이트 · 15396바이트) 중 큰 쪽이다.
- 실행 기록에는 접속 시도가 없다(`net_connects` 0). 안내 전에 불린 것은 글꼴 · 백라이트 · 음소거 · 시스템 속성 쓰기 2회 · `TIMEZONE` 속성 읽기(엔진이 모르는 속성) · LGT 의 이름 없는 호출 둘(`unk1` · `unk2`)이다.
- 그래서 읽은 것은 이렇다: 서버에 묻지 않고 단말 안에서 끝나는 구매 · 단말 확인이고, 전화번호와 단말 모델을 꾸러미에 든 인증 파일과 견주는 꼴이다. 엔진은 전화번호 · 모델에 꾸며 낸 값을 답하므로 원래 그 파일을 만든 단말이 아니면 맞을 수 없다.
- ★여기까지는 «문구 옆에 무엇이 놓여 있는가»로 읽은 것이다. 확인 코드를 따라가며 어느 비교에서 실패하는지는 보지 않았다 — `TIMEZONE` 을 모르는 것이나 `unk1` 의 빈 답이 실패의 직접 원인일 가능성을 이 회차는 배제하지 못했다. 인증 파일이 없는 꾸러미에서 어떻게 되는지도 보지 않았다(고친 사본이 필요하고, 이 묶음의 파일은 묶음 밖에 사본을 둘 수 없다).
- 어느 쪽이든 이 회차의 일은 아니다. 잠금 · 인증 해제는 이 티켓의 «하지 말 것»이고, `CLAUDE.md` «게임 파일 무수정 원칙» ⑷는 운영자가 그 판을 이름으로 지시했을 때만 연다.

### 4. 하지 않은 것

- 묶음에 쓴 것 0: `play.keys` 없음 · `verify.json` 무변경(06:34 그대로) · `compat-row.json` 없음. 묶음은 `game.bin` · `meta.json` · `verify.json` · `verify/` 넷 그대로다.
- `game.bin` 을 묶음 밖에 복사하거나 푼 것 0. play-step 에는 스크래치의 심볼릭 링크(`<sha12>.zip` → 묶음의 `game.bin`)를 줬고, 화면 23장은 스크래치에만 있다가 회차 끝에 지웠다.
- 저장소에 대본을 남기지 않았다. 안내 화면까지 가는 길은 키 0개라 `docs/keys/` 에 둘 «한 화면으로 가는 길»이 없고, 그 디렉터리에 sha256 앞 12자가 든 파일을 두면 `report-repro.mjs run` 이 그 판에 그것을 재생한다.
- 엔진 수정 0 · 장부(`docs/contracts/runtime-adjustments.tsv`) 무변경 · 이용자 소식 0(판이 도는 모습이 바뀌지 않았다).

### 5. 도구에서 본 것 둘 (고치지 않았다 — 이 티켓의 범위 밖)

1. **`scripts/play-step.mjs` 는 목록 밖 게임 묶음을 받지 못한다.** 묶음 디렉터리를 주면 `a bundle dir holds one game file; this one holds 0` · rc 3 이다 — 디렉터리에서 `.zip` · `.jar` 만 찾는데 이 묶음의 파일 이름은 `game.bin` 이다. `game.bin` 을 직접 주면 링크 이름이 `<sha12>.bin` 이 돼 엔진이 읽지 못한다(`result: FAIL` · `stop: error` · paints 0 · rc 0 — 그리고 덧붙이려던 키는 대본 파일에 쓰인다). 이 회차는 스크래치에 `<sha12>.zip` 이름의 링크를 손으로 만들어 넘겼다. 발권 틀(`templates/fp-intake-play.tpl`)의 1번은 play-step 을 먼저 쓰라고 하므로 다음 `needs-play` 티켓도 같은 자리에서 선다. `intake-verify.mjs` 는 같은 일을 `content-key.mjs` 의 `linkByKey` 로 한다.
2. **이 판은 `needs-play` 로 읽혔지만 본 것은 잠금 안내다.** 판정 도구의 잠금 규칙(`playability-census.mjs` `lockOf` · `lockVerdict`)은 암호화된 꾸러미와 SKT 의 구매 확인 한 꼴을 알고, 구매 확인은 «스스로 끝나는 판»일 때만 잠금으로 센다. 이 판은 LGT 이고 안내를 그린 채 끝나지 않는다 — 그래서 `lock: none` 이고, 키가 화면을 못 바꾼 것만 남아 `input-none` 이 됐다. 판정이 `needs-play` 로 남으면 이 파일은 «더 돌리지 않는 파일»이 되고, §6.2 의 `blocked` · `locked` 로는 가지 않는다.

### 6. 게이트(커밋 전)

- `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` · 같은 것 `-p wie_featurephone` · `cargo +beta clippy --all -- -D warnings` · `RUST_MIN_STACK=4194304 cargo test --all` — 전부 rc 0(결과 줄 89 · 1227 통과 · 0 실패 · 1 건너뜀). 트리는 `origin/main`(`198a05a4a`)에 이 문서 하나를 더한 것이다. beta 쪽은 `unused dependency` 경고 6줄을 내고 rc 0 이다(cargo 의 경고 · 이 회차가 건드린 것 아님).
- `node scripts/check-docs-report-serial.mjs --next-serial` 이 준 번호 0774(디스크 0772 · 열린 PR 이 0772 · 0773 을 쥐고 있다).

### 7. 게임 파일명 유입

- 이 문서 · 커밋 · PR 본문에 게임 이름 0 · sha256 전체 0(앞 12자만) · 게임 바이트 0. 화면 문구는 판 이름이 들어 있지 않은 안내문만 옮겼고, 판권사 이름과 연락처는 옮기지 않았다.
- `node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 1파일 = 이 문서): 유입 0건(BOUNDED 0회 / 0쌍) · PREFIX-EMBEDDED 0회 / 0쌍 · 판단 필요 0건(SUFFIX-ATTACHED 0회 / 0쌍). 이 판은 코퍼스에 없는 파일이라 도구의 이름 목록에 그 이름이 없다 — 그래서 이 0 은 «코퍼스의 다른 판 이름이 안 들어왔다»까지만 말하고, 이 판의 이름이 없다는 것은 위 줄대로 손으로 확인한 것이다.

<!-- corpus-name-inflow v1 subjects=1 tree=4be58dee992fce82 B=0/0 P=0/0 S=0/0 -->
