## [2027-01-01] 자바 판의 «저장소 지우기»가 실제로 지운다 — 덮어쓴 저장이 껐다 켠 뒤에도 남는다. 신고된 판은 그동안 쌓인 저장을 켤 때 접어 슬롯마다 가장 새 것을 보인다 (wie-midp-record-store-delete-actually-deletes)

**무엇을**: `javax.microedition.rms.RecordStore.deleteRecordStore` 가 경고만 찍던 stub 에서 저장소를 실제로 지우는 구현이 됐다. KTF 자바의 `org.kwis.msp.db.DataBase.deleteDataBase(String)` 과 두 인자짜리 `deleteDataBase(String, int)` 도 같은 길로 지운다. 없는 저장소를 지우면 MIDP 는 `RecordStoreNotFoundException`, KTF 쪽은 `DataBaseException` 이다. 그리고 신고된 판(`f5bd7a91a107`) 한 판에 한해, 지우기가 듣지 않던 동안 저장마다 뒤에 쌓인 레코드를 켤 때 접는다(장부 `stacked-saves` 1행).

**왜**: 발권 `wie-midp-record-store-delete-actually-deletes`. 이용자 신고 묶음 `f5bd7a91a107-save`(1건)의 재현 회차(otterpebble PR #1781 · 기록뿐)가 원인을 엔진의 이 stub 으로 짚어 넘겼다. 재현한 엔진은 `origin/main` `198a05a4a` — 라이브의 엔진 핀이다.

**사용자 영향**: «지우고 → 다시 만들고 → 넣는» 방식으로 저장하는 판에서, 같은 자리에 다시 저장한 뒤 껐다 켜면 맨 처음 저장이 열리던 것이 마지막으로 저장한 것으로 열린다. 신고된 판은 이미 쌓인 진행도 잃지 않는다 — 다음에 켜면 목록과 세 슬롯이 각 슬롯에 마지막으로 저장한 판이다. 다른 판의 쌓인 레코드는 접지 않는다(§4-⑷ · §7).

### 1. 원인과 고친 것

이 판의 저장 1회 = `deleteDataBase(이름)` → `openDataBase(이름, 4800, create)` → `insertRecord` → `closeDataBase` 를 슬롯 저장소와 목록 저장소에 한 번씩이고, 읽기는 늘 `selectRecord(0)` 이다. 지우기가 아무것도 하지 않으니 `insertRecord` 가 뒤에 붙고, 판은 맨 처음 저장을 읽는다.

- **`wie-midp/…/rms/record_store.rs`** `delete_record_store`: `open_record_store` 와 같은 이름 · 같은 pid 로 `database_repository().delete` 를 부른다. 그 호출이 `false`(저장소 없음)이면 `RecordStoreNotFoundException`.
- **`wie-wipi-java/…/db/data_base.rs`** `delete_data_base` → `delete_data_base_with_flag`(플래그 0) → `RecordStore.deleteRecordStore`. `RecordStoreException`(위 예외의 부모)은 `DataBaseException` 으로 옮긴다 — `open_data_base_with_flags` 가 없는 데이터베이스에 하는 것과 같다.
- 업스트림이 2026-12-28 에 같은 stub 을 같은 뜻으로 고쳤다(dlunch/wie #2040 · 이 포크에는 아직 들어오지 않았다). 시험 이름 둘(`deleted_store_is_recreated_empty_and_cannot_be_deleted_twice` · `test_delete_database_removes_it_and_rejects_a_missing_one`)과 예외 선택을 그대로 따랐다 — 다음 업스트림 동기화에서 이 자리의 충돌이 뜻 없이 풀린다. 다른 점은 저장소 트레잇의 꼴뿐이다(이 포크의 `delete` 는 `bool` 을 돌려준다).
- 호스트별 `delete`: 제품(`wie_featurephone`) · 헤드리스 검증기 · `test-utils` · `wie_cli` · `wie-app` 은 «없으면 `false`» 다. 업스트림 웹 호스트 `wie-web/src/rust/database.rs` 의 `delete` 는 `true // TODO` 로 아무것도 지우지 않는다 — 제품이 쓰는 호스트가 아니고 고치지 않았다.

**회귀 시험**(셋 · 고친 줄을 되돌리면 셋 다 red — §8):

- `wie-midp` `deleted_store_is_recreated_empty_and_cannot_be_deleted_twice`: 만들기 → 넣기(1) → 지우기 → (`create = false` 로는 안 열린다 · 다시 지우면 `RecordStoreNotFoundException`) → 다시 만들기 → 넣기(2) 뒤 레코드 1건이고 첫 레코드가 2.
- `wie-wipi-java` `test_delete_database_removes_it_and_rejects_a_missing_one`: 같은 순서를 `DataBase` 로 — 레코드 1건 · `selectRecord(0)` 이 새 값 · 두 인자 형이 같은 저장소를 지운다 · 없는 것을 지우면 두 형 모두 `DataBaseException`.
- `wie-ktf` `from_archive_folds_the_stacked_saves_of_a_listed_title`: §4.

### 2. 없는 저장소 · 열린 저장소 · 플래그 — 정한 것과 근거

| 경우 | 정한 것 | 근거 |
|---|---|---|
| 없는 저장소(MIDP) | `RecordStoreNotFoundException` | MIDP 규격 · 업스트림 #2040 · 코퍼스의 호출 자리 32곳이 전부 그 메서드 안에서 `java/lang/Exception` 을 잡고, 그 try 구간에 지우기 뒤의 열기 · 쓰기가 하나도 없다(§3-⑴) · 실행에서 3판이 그 예외를 받고 같은 화면으로 갔다(§3-⑵) |
| 없는 데이터베이스(KTF 자바) | `DataBaseException` | 이 API 가 선언하는 예외 하나(`open_data_base_with_flags` 의 선례) · 업스트림 #2040 · 신고된 판이 새 게임의 첫 저장에서 그 예외를 두 번 받고 그대로 저장을 마친다(§3-⑶) |
| 열려 있는 저장소 | 예외 없이 지운다 | MIDP 는 `RecordStoreException` 이다. 이 엔진에는 «열린 저장소»가 없다 — `closeRecordStore` 가 stub 이고 호출마다 이름으로 다시 연다. 열림을 세기 시작하면 닫지 않고 지우던 판이 새로 예외를 받는다. 지금까지 조용하던 호출을 예외로 바꾸지 않는 쪽을 택했다 |
| 두 인자 형의 플래그 | 무시하고 같은 저장소를 지운다 | 플래그는 `openDataBase(이름, 크기, create, flag)` 가 받는 접근 모드이고 WIPI-C 의 `MC_dbDeleteDataBase(이름, mode)` 도 같은 인자다(`wie-wipi-c/src/api/database.rs` 가 1 ~ 3 만 받는다). 이 엔진의 `open_data_base_with_flags` 는 모드를 가리지 않고 한 이름 공간에 연다 — 어떤 플래그로 열었든 같은 이름이 같은 저장소다. 업스트림 #2040 도 무시한다. 코퍼스 실행에서 이 형에 닿은 판은 0 이다(§3-⑵) |

WIPI 자바 규격 원문은 찾지 못했다(검색 1회 · 나온 것은 업스트림 PR 뿐). KTF 쪽 «없으면 예외»의 근거는 위 셋이고, 실기의 동작을 직접 본 자료는 없다.

### 3. 영향 범위 — 이 삭제 호출에 닿는 판

**⑴ 정적**(코퍼스 색인 465행 · 서로 다른 파일 430개 · 꾸러미와 그 안의 jar 를 메모리에서 읽음):

| | 판 | 자리 |
|---|---|---|
| 클래스 파일에 `RecordStore.deleteRecordStore` 호출(SKT) | 11 | 32 |
| — 그 메서드 안의 try 구간에 든 자리 | 11 | 32 / 32(전부 `java/lang/Exception`) |
| — 그 try 구간에 지우기 «뒤»의 `openRecordStore` · `addRecord` · `setRecord` 가 있는 자리 | 0 | 0 / 32 |
| 본체에 `deleteDataBase` 이름(KTF 20 · LGT 1) | 21 | 셀 수 없음 |
| 합 | **32**(전부 지원 목록의 행) | |

KTF 의 자바는 네이티브 코드로 실려 있어 호출 자리와 예외 처리를 정적으로 읽지 못한다 — 메서드 이름 문자열이 있는 판만 센다. 그래서 KTF 는 실행으로 봤다.

**⑵ 실행** — 그 32판을 `origin/main` `198a05a4a` 빌드와 이 브랜치 빌드로 한 번씩(release `wie_validate` · `WIE_AOT=off` · `--emulated-clock` · 150초 · 110초에 껐다 켬 · 판의 대본이 있으면 그것(17판), 없으면 내장 27키). 같은 시계 · 같은 키라 두 실행은 삭제 호출의 결과만 다르다.

| | 판 |
|---|---|
| 돌린 판 | 32 |
| 삭제 호출에 닿은 판 | **7**(KTF 1 · LGT 1 · SKT 5) |
| 결과 · 끝난 까닭 · 들어간 키 · `paints` · 마지막 화면이 전과 같은 판 | **31** |
| 달라진 판 | 1(`86132b2ed76f` · 아래) |
| 두 인자 형에 닿은 판 | 0 |

닿은 7판(호출 순서의 글자: `o` 열기 · `O` 만들며 열기 · `n` 없음 예외 · `a` 넣기 · `g` 읽기 · `c` 닫기 · `D` 지우기 · `Dn` 지우기가 없음 예외를 냄):

| 판 | 전 → 후 | 판정 |
|---|---|---|
| SKT `7f40060723fc` | `onDDDOacOacOac…` → `onDnDnDnOacOacOac…` | 없는 저장소 셋을 지우려다 예외 셋 → 잡고 같은 순서로 이어진다 · 같은 화면 |
| SKT `9aa31965cd10` | `…onDOac…` → `…onDnOac…` | 같음 · 같은 화면 |
| SKT `f81658d4ad1a` | `onDOaconDOac…` → `onDnOaconDnOac…` | 같음 · 같은 화면 |
| SKT `14a62a8521a0` | `…ocDOac` 양쪽 같음 | 있는 저장소를 지우고 다시 쓴다 · 내보낸 저장 1291 → 1019 바이트(쌓이지 않음) · 같은 화면 |
| SKT `3eb73c20bbae` | 켤 때마다 시험용 저장소를 만들고 지운다 | 전에는 그 저장소가 남아 저장에 실렸다(867 바이트) → 후 16 바이트(빈 저장) · 같은 화면 |
| LGT `a16f08d025eb` | `OcKDOacOcogc` 양쪽 같음 | 같은 화면 |
| KTF `86132b2ed76f` | `OacKDOac│OgcKDOac` → `OacKDOac│OgcOgc` | 아래 |

**`86132b2ed76f`**(`paints` 1857 → 2100 · 마지막 화면 다름 · 내보낸 저장 754 → 282 바이트): 신고된 판과 같은 방식으로 저장하는 판이다. 전에는 껐다 켠 뒤 첫 레코드(처음 쓴 값)를 읽고 «처음 실행»의 쓰기를 다시 했다. 후에는 방금 쓴 값을 읽고 그 쓰기를 하지 않는다. 두 마지막 화면은 같은 도입 대화의 다른 대사다(둘 다 그리는 중 · 오류 0). 퇴행이 아니라 고쳐진 쪽으로 읽었다 — 그 값이 무엇인지까지는 보지 않았다.

**⑶ 신고된 판의 «첫 저장»** — 저장소가 아직 없을 때의 지우기가 저장을 막지 않는가. 진행 상태 없이 새 게임을 열어 빈 슬롯 1 에 저장하고 껐다 켜 목록을 열었다(같은 키 14개 · 두 빌드):

| | 전 | 후 |
|---|---|---|
| 호출 순서(저장 1회) | `KDOac KDOac` | `KDnx Oac KDnx Oac`(`x` = `DataBaseException`) |
| 자바 예외 수 | 20 | 24(더해진 4 = 저장소 둘 × 두 예외) |
| 내보낸 저장 | 4666 바이트 | 4666 바이트 · 레코드까지 같다 |
| `paints` · 키 · `resumed_reads` | 1419 · 14/14 · 3 | 같다 |

판이 그 예외를 지우기 바로 둘레에서 잡고 저장을 이어 간다.

**퇴행 0**: 닿은 7판과 신고된 판의 첫 저장에서, 새로 생긴 예외는 전부 판이 잡았고 그 뒤의 호출 순서가 같다. 달라진 1판은 고쳐진 쪽이다.

**재지 못한 것**: `deleteDataBase` 이름이 있는 KTF 20판 가운데 실행이 그 호출에 닿은 것은 1판(과 신고된 판)이다 — 나머지 18판은 150초 안에 저장 자리까지 가지 않았다. 그 판들이 «없는 데이터베이스»의 예외를 저장 전체를 감싼 자리에서 잡는다면 첫 저장이 건너뛰어진다. 없는 것을 지우는 자리를 본 12판(SKT 11 은 정적으로 · 신고된 판은 실행으로)에는 그런 자리가 없었다.

### 4. 이미 쌓인 저장

**⑴ 무엇이 쌓였나** — 묶음의 진행 상태(69256 바이트):

| 저장소 | 레코드 | 내용 |
|---|---|---|
| 목록 | 15 | 24바이트 = 슬롯 셋의 (연 · 월) |
| 슬롯 1 · 2 · 3 | 9 · 5 · 1 | 4560 ~ 4562바이트 · 맨 앞 8바이트가 그 판의 (연 · 월) |
| 설정 | 5 | 12바이트 · 다섯이 같다 |

판은 첫 레코드만 읽는다. 지우기만 고치면 다음 저장이 그 저장소의 나머지를 전부 지운다 — 고친 빌드에서 묶음의 절차를 그대로 돌리면 슬롯 1 의 아홉 가운데 여덟이 사라지고(그 안에 이용자가 슬롯 1 에 마지막으로 저장한 판이 있다) 목록은 «3월 · 빈 칸 · 빈 칸» 이 된다(슬롯 2 · 3 의 저장소는 남아 있는데 목록이 비었다고 적는다).

**⑵ «마지막 레코드»가 답이 아닌 자리가 하나 있다 — 목록.** 판은 켤 때마다 목록의 **첫** 레코드를 메모리에 올리고 그 세션의 저장만 얹어 다시 쓴다. 그래서 목록의 마지막 레코드(15번째)는 «2월 · 2월 · 빈 칸» 인데, 슬롯 1 의 마지막 저장은 3월이고 슬롯 3 에는 저장이 있다. 묶음의 열다섯 저장을 순서대로 맞춰 보면 목록의 각 칸은 그 저장에서 쓴 슬롯 레코드의 맨 앞 8바이트와 같다(슬롯 1 의 아홉 · 슬롯 2 의 다섯 · 슬롯 3 의 하나 — 15 / 15).

**⑶ 정한 것** — `wie-ktf/src/emulator.rs` `STACKED_SAVES`(본체 jar 의 MD5 로 고른다 · zip 꾸러미에서만) 한 행과 `unstack_saves`:

- 켤 때, 판이 저장소를 읽기 전에(호스트가 진행 상태를 넣은 뒤 · 셸은 `importSaves` 다음에 `start` 를 부른다) 한 번 돈다.
- 슬롯 저장소 셋: 레코드가 둘 이상이면 가장 새 것 하나만 남긴다.
- 목록 저장소: 레코드가 둘 이상이면, 접힌 슬롯들의 맨 앞 8바이트를 이어 붙인 한 레코드로 다시 쓴다(저장소가 없는 슬롯은 0).
- 레코드가 하나인 저장소는 건드리지 않는다 — 한 번 접힌 뒤와 한 번만 저장한 이용자에게는 아무 일도 하지 않는다.
- 설정 저장소는 표에 넣지 않았다. 그 저장 길을 따라가 보지 않았고(«지우고 넣는» 저장인지 모른다), 묶음의 다섯 레코드는 서로 같다.

**왜 일반 구현이 아닌가**(`CLAUDE.md` «게임 파일 무수정 원칙» ⑶): 레코드가 여럿인 저장소는 대부분의 판이 저장하는 정상 모양이다. 어느 저장소가 «통째로 다시 쓰는» 것인지는 그 판의 코드만 알고, 저장 덩어리에는 지우기가 불린 자리가 남지 않는다. 그리고 목록을 슬롯에서 다시 만드는 규칙은 이 판의 저장 모양이다. 그래서 한 판의 행이고 장부에 올렸다(`docs/contracts/runtime-adjustments.tsv` `stacked-saves` · `kind` `stacked-save` · `changes` `save-records` — 둘 다 새 낱말이라 `scripts/player-data.mjs` 와 `docs/contracts/featurephone-public-data.md` 에 더했다). 게임 파일은 건드리지 않는다 — 바뀌는 것은 엔진 안의 이용자 저장 레코드다. 운영자가 이 판을 이름으로 지시한 줄은 없고 총괄 발권이라 `class` 는 `adopted` 다.

**⑷ 전후 — 묶음의 `save.wiesav` 를 넣고 켠 뒤**(같은 키 · `origin/main` 빌드와 이 브랜치 빌드):

| | 전 | 후 |
|---|---|---|
| 이어하기 목록 | 1. 2010년 2월 · 2. 0년 0월 · 3. 0년 0월 | 1. 2010년 3월 · 2. 2010년 2월 · 3. 2010년 2월 |
| 슬롯 1 을 부르면 | 2월 · 153,480,000(아홉 가운데 첫 레코드) | **3월 · 167,500,000**(아홉째 = 마지막 저장) |
| 슬롯 2 를 부르면 | 3월 · 167,500,000(다섯 가운데 첫 레코드) | **2월 · 153,480,000**(다섯째 = 마지막 저장) |
| 슬롯 3 을 부르면 | 2월 · 153,480,000(하나뿐) | 같다 — 목록에도 이제 보인다 |
| 내보낸 저장 | 69256 바이트(그대로) | 13982 바이트 · 슬롯 레코드 셋이 각 저장소의 마지막 레코드와 바이트까지 같다 |

슬롯 2 는 마지막 저장(2월)이 첫 저장(3월)보다 앞선 달이다 — 이용자가 그 자리에 2월의 판을 덮어썼다. 지우기가 들었다면 남았을 것이 그것이다.

**접히며 사라지는 것**: 이 이용자는 30 레코드 가운데 26(목록 14 · 슬롯 8 · 4 · 0). 접기 전의 덩어리는 이 엔진 어디에도 남기지 않는다. 남는 곳은 셸이다(§5) — 로그인한 이용자는 서버 이력(10세대)에 접기 전 덩어리가 한 세대로 남고, 이 기기에만 저장하는 이용자는 사본이 없다.

**다른 판은 접지 않는다.** `86132b2ed76f` 를 포함해 같은 방식으로 저장하는 판의 쌓인 레코드는 이 PR 뒤 첫 저장에서 지워진다. 그 레코드는 전에도 후에도 이용자가 볼 수 없던 것이고(판은 첫 레코드만 읽는다), 그 뒤로는 저장이 바로 선다. 되살릴 길은 위와 같다(서버 이력). 판마다 저장 모양을 재야 행을 더할 수 있어 후속 제안으로 올렸다(worklog).

### 5. 셸이 작아진 저장을 받는 길

otterpebble `origin/main` `55f59ef3f` 의 `apps/featurephone/` 을 읽었다(실행 0 · 정적 읽기).

- **«작아졌으니 거절» 규칙은 없다.** 이 기기 저널(`lib/save-sync.ts` — 바이트나 해시가 다르면 쓴다 · 빈 덩어리만 거른다) · 떠날 때의 비상 사본(`lib/save-last-gasp.ts` — 상한 1 MB 만) · 기기 저장(`lib/localstore.ts` — 총량 10 MB 만) · 서버 올리기(`vault/worker.ts` — 빈 것 · 4 MB 초과 · 4바이트 `null` 만 거절하고 덩어리를 풀어 보지 않는다) 어디에도 크기를 앞의 것과 견주는 줄이 없다. 기기와 서버가 갈리면 더 큰 쪽이 아니라 더 늦게 한 쪽이 이긴다.
- 엔진의 변경 표식 `saves_generation()` 은 지우기와 접기에서 움직인다(둘 다 저장소 `write()` 를 거친다) — 셸의 2초 폴링이 접힌 덩어리를 새 저장으로 받는다.
- **알아 둘 것 하나**: 접기는 판을 여는 것만으로 저장 덩어리를 바꾼다. 셸은 그것을 새 진행으로 받아 지금 시각으로 올린다. 다른 기기에 더 늦은 진행이 따로 있으면 «늦은 쪽이 이긴다» 규칙에서 이쪽이 이길 수 있다. 셸 쪽 판단이라 회신에 적었다.

셸은 새 `runtimeAdjustments` 값을 모르는 종류로 받아 일반 문장으로 보인다(`lib/compat-ui.ts` `ADJUSTMENT_OTHER`) — 깨지지 않는다. `stacked-save` 의 문장을 더하는 것은 셸 티켓이다.

### 6. 키 대본 · 신고 절차의 전후 · `recipe.expect`

**키 대본** `docs/keys/ktf-f5bd7a91a107-save-over-slot.keys` — 제목 → 이어하기 → 슬롯 2 → 농장 → 메뉴 → 저장하기 → 슬롯 1 → (껐다 켬) → 이어하기 목록 → 슬롯 1. 슬롯 2 에 판이 있는 진행 상태와 `--restart-at 36` 이 있어야 한다(대본 머리에 적었다). `docs/keys/clock.tsv` 에 `emulated` 로 올렸다 — 진행 상태를 넣은 채 세 번(`scripts/key-replay-stability.mjs run … --runs 3 --emulated-clock -- --import-saves <묶음의 진행 상태> --restart-at 36`): `PASS×3` · 키 11/11×3 · 같은 화소 3/3.

**신고 절차** — `node scripts/report-repro.mjs run <묶음> --keys "<대본>" --emulated-clock --restart-at 36`:

| | 전 `origin/main` `198a05a4a` | 후(이 브랜치) |
|---|---|---|
| 결과 · 키 | `PASS (deadline)` · 11/11 | `PASS (deadline)` · 11/11 |
| `run.input_steps == 11` | 참 | 참 |
| `measured.db.resumed_reads >= 1` | **거짓**(0) | 참(7) |
| `measured.saves.exported_bytes < 69256` | **거짓**(73858) | 참(13980) |
| 다시 켠 뒤의 목록 | 저장 전과 같다(슬롯 1 = 2월) | 1 · 2 · 3 모두 2010년 2월 |
| 다시 켠 뒤 슬롯 1 | 맨 처음 저장 | 방금 저장한 판(2월 · 153,480,000) |

후의 절차가 저장하는 판은 슬롯 2 의 마지막 저장(2월)이다 — 전에는 같은 키가 슬롯 2 의 첫 레코드(3월)를 열었다. 그래서 후의 목록 첫 줄은 «3월» 이 아니라 «2월» 이고, 그것이 방금 슬롯 1 에 저장한 판이다. 다시 켠 뒤의 화면은 묶음의 `repro/shots/`(`…__12_NUM2.png` 목록 · `…__13_OK.png` 슬롯 1)에 있고 눈으로 봤다.

`recipe.expect` 셋은 고치지 않았다 — 전에는 거짓 둘, 후에는 참 셋이다. 지우기만 고친 중간 빌드(접기 없음)에서도 셋은 참이었다(`resumed_reads` 6 · 32256 바이트).

### 7. 알아 둘 것 · 재지 않은 것

- **KTF 18판의 첫 저장**은 재지 못했다(§3 끝).
- **빈 저장소는 저장 덩어리에 실리지 않는다**(`saves.rs` `encode`). 만들기만 하고 레코드를 넣지 않은 저장소를 다음 세션에 지우는 판은 이제 «없음» 예외를 받는다. 본 판 가운데 그 순서는 없었다.
- **열린 저장소의 삭제**는 예외 없이 지워진다(§2). 지운 뒤 열려 있던 쪽으로 쓰면 저장소가 다시 생긴다.
- 이 판의 목록 행(`playable`)은 바꾸지 않았다 — `runtimeAdjustments` 칸만 장부에서 다시 만들어졌다(`normalize` · 1행).
- 주간 전수의 진도 축은 이 대본을 진행 상태 없이 돌린다 — 그때는 이어하기 목록이 비어 다른 화면에 선다(`c36cbe78011f` · `13d7e3c21856` 의 대본과 같은 처지다).
- proposals 1(worklog `2027-01-01-record-store-delete-actually-deletes.json`).

### 8. 게이트

- `cargo fmt --all -- --check` rc 0 · `cargo clippy --all -- -D warnings` rc 0 · wasm 두 줄 rc 0 · `cargo +beta clippy --all -- -D warnings` rc 0 · `RUST_MIN_STACK=4194304 cargo test --all` rc 0(결과 줄 89 · 1230 통과 · 0 실패 · 1 건너뜀 — 시험 셋을 더했다). PR 의 beta 다리는 빈 통과라 beta 는 이 로컬 실행이 유일한 그물이다.
- 되돌림 확인: `delete_record_store` 의 삭제 호출을 끄면 앞의 두 시험이 red, `load` 의 `unstack_saves` 호출을 빼면 셋째가 red 다.

```text
test classes::javax::microedition::rms::record_store::test::deleted_store_is_recreated_empty_and_cannot_be_deleted_twice ... FAILED
test classes::org::kwis::msp::db::data_base::test::test_delete_database_removes_it_and_rejects_a_missing_one ... FAILED
test emulator::tests::from_archive_folds_the_stacked_saves_of_a_listed_title ... FAILED
```

- 엔진 러너: 픽스처 여섯 `PASS` · rc 0.
- `node scripts/player-data.mjs` OK · `selftest` OK · `check-docs-report-serial.mjs` OK · `check-worklog-json.mjs` OK · `npm run audit` rc 0.

### 9. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 고친 13파일의 본문 전체): 유입 391건(BOUNDED · 1144회 / 391쌍) · 판단 필요 19건(SUFFIX-ATTACHED · 61회 / 19쌍) · PREFIX-EMBEDDED 7회 / 5쌍.
전부 원래 이름을 싣는 세 파일의 본문이다 — `docs/player-data/compat.json`(1127줄) · `docs/contracts/runtime-adjustments.tsv`(47줄) · `scripts/player-data.mjs`(31줄 · 자가 시험의 표본). 나머지 10파일(엔진 코드 · 회차 기록 · 키 대본 · 소식 · worklog)은 0 이다.
이 브랜치가 **더한** 줄에 든 이름은 1회다: 장부 새 행의 `title` 칸(장부 규칙 — 지원 목록 행의 `title` 과 같아야 한다). `compat.json` 에서 바뀐 것은 그 행의 `runtimeAdjustments` 칸뿐이다.
도구가 세지 않는 것 하나: `STACKED_SAVES` 행의 저장소 이름 넷은 그 판이 스스로 붙인 데이터베이스 이름이고, 셋에는 제목을 로마자로 적은 토막이 들어 있다. 그 이름으로 저장소를 찾으므로 뺄 수 없다.
판은 sha12 로만 적었고, 신고 글과 게임 이름은 옮기지 않았다.

<!-- corpus-name-inflow v1 subjects=13 tree=bb42f3006b193e68 B=1144/391 P=7/5 S=61/19 -->
