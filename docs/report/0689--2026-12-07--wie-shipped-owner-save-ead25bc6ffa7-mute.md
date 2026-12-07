## [2026-12-07] 원 주인 진도 — KTF 한 판(`ead25bc6ffa7`)의 동봉 저장 `k` 를 올리지 않는다 · 처음 켠 «이어하기» 에 남의 레벨 31 이 보이지 않는다 (wie-shipped-owner-save-ead25bc6ffa7-mute)

**무엇을**: `wie-ktf/src/emulator.rs` `OWNER_PROGRESS_SAVES` 에 한 행 — jar MD5 `affca919933fdee365972cb05a8cd9c7`(572,028바이트) · 파일 `k`. 장부 `docs/contracts/runtime-adjustments.tsv` 에 같은 행(`owner-progress-saves` · `owner-file-skip` · `file-not-mounted` · `zip`), `compat.json` 그 행의 `runtimeAdjustments` 는 `player-data.mjs normalize` 가 채웠다. 행을 고정하는 시험 `owner_progress_rows_cover_the_measured_titles` 하나.

**왜**: 재현 회차(`wie-featurephone-issue-report-repro-fix-backfill-20261207-3`)가 곁에서 봤다 — 이 꾸러미에는 원 주인의 저장이 들어 있어 처음 켠 이용자의 메뉴 기본 선택이 «이어하기» 이고, 그 칸에 LV 31 · 달성도 41% 가 보인다. 0419 가 KTF 11판에 한 것과 같은 처리이고 같은 표다.

**사용자 영향**: 이 판을 처음 켜면 메뉴 기본 선택이 «새로하기» 이고 «Load Game» 은 커서가 건너뛴다(저장이 없는 새 설치와 같다). 직접 저장한 진행은 그대로 이어진다(§3). 이미 자기 저장이 있는 이용자에게는 바뀌는 것이 없다 — 올리지 않는 것은 꾸러미에 든 파일뿐이다.

### 1. 어느 파일인가 — `origin/main` `ab7e8519f` · release `wie_validate` · `WIE_AOT=off` · 같은 키 `OK:3 OK:3 OK:5 OK:3`

꾸러미 254개 항목 가운데 덤프 날짜(2020-08-26)를 가진 것은 `P/c`(6바이트) · `P/k`(664) · `P/o`(132) 셋이고 나머지는 2005~2006 년 자료다. 원본과, 그 파일만 뺀 사본(비커밋 · repo 와 코퍼스 밖 `/tmp`)을 같은 키로 돌렸다.

| 뺀 파일 | 메뉴 기본 선택 | 그 다음 화면 | 판정 |
|---|---|---|---|
| 없음(원본) | 이어하기 | Load Game 칸: LV 31 · 달성도 41% → 원 주인의 방 | 남의 진행이 열린다 |
| `k` | 새로하기 | New Game 캐릭터 고르기 · DOWN 은 Load Game 을 건너뛴다 | **`k` 가 저장이다** |
| `o` | 이어하기 | 같은 LV 31 칸 | 칸의 내용이 아니다 |
| `c` | — | «게임 데이터 다운로드를 시작합니다» | 다운로드 완료 표식 — 남긴다 |

`o` 는 설정 화면에도 드러나지 않는다: `k` 만 뺀 사본과 `k` · `o` 를 뺀 사본의 Config 화면이 같다(사운드 켜짐 · 게임속도 · 대화속도 · 시선이동 값 동일). 무엇을 담는지 재지 못한 파일은 넣지 않는다(0419 §3 과 같은 기준).

### 2. 고친 빌드 — 원본 꾸러미(sha256 `ead25bc6ffa7…` 그대로) · 같은 키

| 실행 | 결과 | 화면 |
|---|---|---|
| `OK:3 OK:3 OK:5 OK:3` | `PASS` · 키 4/4 · 예외 0 | 메뉴 기본 선택 «새로하기» → New Game 캐릭터 고르기 |
| `OK:3 OK:3 DOWN:1 OK:4` | `PASS` · 키 4/4 · 예외 0 | DOWN 한 번에 Network 로 간다(Load Game 건너뜀) |
| `RUST_LOG=wie_backend=info` | 로그 한 줄 | `Not mounting the original owner's P/k` |

### 3. 새로 시작한 진행의 저장 · 이어하기 — 고친 빌드 · 원본 꾸러미

- 새로하기 → 캐릭터 · 가디언 둘 고르기 → 첫 대화 → 첫 방 → 메뉴 세이브(61걸음): `PASS` · 키 61/61 · 예외 0 · 게임이 «저장되었습니다.» 를 띄운다 · `--export-saves` 623바이트(파일 2개).
- 그 저장을 `--import-saves` 로 넣고 다시 켬(`OK:3 OK:3 OK:5 OK:4`): 메뉴 기본 선택 «이어하기» → Load Game 칸 **LV 1 · 달성도 0%** → 첫 방에서 이어진다. `PASS` · 키 4/4 · 예외 0.

### 4. 되돌리면 — `cargo test -q -p wie-ktf --lib`

| 상태 | 결과 |
|---|---|
| 이 브랜치 | 70 passed / 0 failed |
| 표의 행만 뺌 | **red** 2 failed — `owner_progress_rows_cover_the_measured_titles` · `the_ledger_lists_exactly_these_tables` |
| 표의 행과 장부 행을 같이 뺌 | **red** 1 failed — `owner_progress_rows_cover_the_measured_titles` |

`from_archive` 가 이 표를 거는 줄(`drop_owner_files(…, OWNER_PROGRESS_SAVES)`)을 빼는 것은 어느 시험도 잡지 못한다 — 종전부터 그렇고 이 회차가 넓히지 않았다(진짜 jar 는 게임 바이트라 시험에 둘 수 없다 · §2 의 로그 줄이 그 확인이다).

### 5. 왜 일반 구현이 아닌가

엔진은 꾸러미 안의 어느 파일이 «남의 진행» 인지 알 길이 없다. 이 판만 봐도 같은 날짜의 세 파일 가운데 하나는 저장, 하나는 빼면 게임이 시작하지 못하는 다운로드 완료 표식이다. 날짜 · 이름 · 크기 어느 규칙도 둘을 가르지 못하고, 0417 · 0419 가 그런 규칙이 이미 살린 판을 다시 세운다는 것을 쟀다. 그래서 잰 판만 표에 올린다.

장부의 `class` 는 `adopted` 로 적었다. 이 행은 총괄 발권(재현 회차 회신의 곁가지를 티켓으로 채택)이고 운영자가 직접 지시한 줄은 없다 — 그 사실은 `basis` 칸에 그대로 있다. 세 값 가운데 이 출처에 꼭 맞는 것이 없다(`ratified-2026-11-20` 은 그날의 추인이라 새 행에 쓸 수 없다).

### 6. compat

`node scripts/check-compat-revert.mjs`: «착지 기준 바뀐 행 0» — status · 축 · 안내 문장은 그대로다. 그 도구가 세지 않는 칸 하나가 붙는다: `ead25bc6ffa7` 행의 `runtimeAdjustments: ["owner-file-skip"]`(장부에서 `normalize` 가 만든 값).

### 7. 캡처

repo 밖 `~/orchestrator/reports/evidence/wie-shipped-owner-save-ead25bc6ffa7-mute/`(전 · 후 · 새 게임 저장 · 다시 켬 · 사본 셋) — 게임 화면이라 커밋하지 않는다.

### 8. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(기본 — 이 브랜치가 고친 5파일 전체): BOUNDED 368쌍 · SUFFIX-ATTACHED 17쌍. 전부 이미 게임 이름을 싣고 있는 두 자료 파일(`runtime-adjustments.tsv` · `compat.json`)의 기존 줄이다 — 도구는 고친 파일을 통째로 읽는다. 이 회차가 더한 이름은 장부 새 행의 `title` 칸 하나다(그 칸은 `compat.json` 의 값 그대로여야 한다). 이 회차가 글과 코드를 쓴 세 파일(`wie-ktf/src/emulator.rs` · 소식 파일 · 이 문서)만 넣어 돌리면 BOUNDED 0 · SUFFIX-ATTACHED 0 이다.

<!-- corpus-name-inflow v1 subjects=5 tree=83679717128c8a51 B=1111/368 P=3/1 S=56/17 -->
