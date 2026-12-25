## [2026-12-25] 묶음 판정 도구: «키를 눌러도 반응이 없다»로 끝난 파일에도 키 대본을 주면 그 대본으로 다시 돌린다 (wie-intake-verify-keys-ignored-for-input-none-bundles)

**무엇을**: `scripts/intake-verify.mjs` 의 네 자리를 고쳤다(PR #756 검수의 비차단 발견 N1 ~ N4). ⑴ `needs-play` [`input-none`] 으로 끝난 묶음에 `--keys` 를 주면 그 대본으로 진도 실행과 장주행을 한다. ⑵ `wie_identify` 가 stderr 에 쓴 글은 화면에 나오지 않는다. ⑶ 묶음의 `verify` 가 디렉터리가 아니면 그 묶음만 건너뛴다. ⑷ 프로브 첫 쌍을 지우는 도중에 죽어도 다음 호출이 그 쌍을 둘째 쌍으로 읽지 않는다. 엔진(Rust)과 census 는 건드리지 않았다.

**왜**: 도구 머리말은 `needs-play` 를 «레인이 키 대본으로 푼다»고 안내한다. 그런데 사유가 `input-none` 인 묶음은 대본을 읽는 자리에 닿기 전에 같은 판정으로 끝나서, 대본을 줘도 아무 실행도 하지 않았다(검수 재현: 실행 기록 `A,B,A,B` 그대로 · rc 0). 나머지 셋은 같은 검수가 함께 적은 작은 결함이다.

**사용자 영향**: 이 회차만으로 이용자에게 보이는 것은 없다(로컬 전용 스크립트 둘과 이 기록). 하루 1회 배선(I-O)이 붙은 뒤에는, 일반 키에 반응하지 않던 파일도 사람이 적은 키 대본으로 판정을 받을 수 있다.

### 1. 고친 것

| | 전 | 후 |
|---|---|---|
| N1 | `input-none` 묶음에 `--keys` 를 줘도 프로브만 읽고 다시 `needs-play` [`input-none`] | 대본이 있으면 진도 실행(P · 필요하면 P2)과 장주행(L)을 그 대본으로 한다. 대본이 없으면 종전과 같다 |
| N2 | `wie_identify` 의 stderr 가 화면으로 그대로 나옴 | 화면에 나오지 않는다. 실패했을 때의 글은 던져진 오류에 실려 `verify/unmeasured.json` 의 `error` 에 남는다 |
| N3 | `verify` 가 파일이면 호출 전체가 rc 1 로 끝남(판정 0) | 그 묶음만 `verify-not-a-directory`(rc 2)로 건너뛰고 다음 묶음을 판정한다 |
| N4 | 첫 쌍의 값을 `input-none-once.json` 에 적은 뒤에 첫 쌍을 지움 | 먼저 지우고 나서 적는다 |

- **N1 의 판정**: 대본으로 플레이에 닿고 장주행도 버틴 파일은 `limited` [`input-none`] 이 된다. `playable` 이 아닌 이유는 목록의 규칙이다 — `input` 축은 프로브 한 쌍(키 27개를 누른 실행에 안 누른 실행이 못 본 화면이 있는가)으로만 재고, `playable` 은 그 축이 `ok` 여야 한다(`docs/contracts/featurephone-public-data.md` 축 표). 프로브에는 대본이 들어가지 않는다. 그래서 행 초안은 `input: no` 와 census 의 그 문장 하나를 싣는다. 대본으로도 플레이에 닿지 못하면 `needs-play` [`play-not-reached`], 실행이 오류로 끝나면 종전처럼 `limited` [`play-error` · `longplay-error`] 다.
- 대본을 처음부터 준 호출도 프로브 둘째 쌍은 그대로 잰다(`input` 축의 측정은 바뀌지 않는다).
- **N2 는 `scripts/report-repro.mjs` 의 `identify` 한 줄**이다. `wie_identify` 를 부르는 자리가 그 함수 하나라서, 이용자 신고 재현 도구(`report-repro`)에서도 같은 글이 화면에 나오지 않게 된다.
- **N3**: `verify` 가 파일이거나 링크면 도구는 그것을 지우지도 쓰지도 않는다. `--force` 도 지우지 않는다(도구가 만든 것이 아니다).
- **N4**: 지우는 도중에 죽으면 표시 파일이 없으므로, 다음 호출은 남은 프로브를 «첫 쌍»으로 읽고 한 쌍을 더 잰다. 비용은 프로브 한 쌍(약 1분)이다.

### 2. 읽는 쪽(I-O)이 알아야 할 것

- `verify.json` 의 `limited` 사유에 `input-none` 이 더해졌다(대본 실행으로만 나온다 · `play.by` 는 `recipe`).
- `verify/unmeasured.json` 을 쓰지 않는 사유가 하나 늘었다: `verify-not-a-directory`. 화면의 `UNMEASURED — verify-not-a-directory` 줄과 rc 2 로만 알 수 있다.
- 머리말의 «`no-game-file` · `bundle-inside-repo` 때는 아무것도 쓰지 않는다»를 실제대로 고쳤다 — `verify/` 디렉터리가 이미 있는 묶음이면 `unmeasured.json` 이 쓰인다(검수 N5 · 동작은 그대로).

### 3. 검사

- `node scripts/intake-verify.mjs selftest` — 새 시험을 고치기 전 코드에 넣으면 **63/73**, 고친 뒤 **73/73**. 고치기 전에 실패한 10줄: N1 셋(대본으로 닿음 → `limited` · 대본으로 못 닿음 → `needs-play` [`play-not-reached`] · 검수의 명령줄 재현) · N2 · N3 · N4 각 하나 · N1 의 행 초안이 없어 따라 실패한 행 모양 시험 넷.
  - N2: 가짜 `wie_identify` 가 부를 때마다 stderr 에 한 줄을 쓰고, 한 파일에서는 한 줄 더 쓰고 죽는다. 두 글 모두 화면에 없고, 죽을 때의 글은 `unmeasured.json` 의 `error` 에 있다.
  - N3: 두 묶음 중 이름순 첫 묶음의 `verify` 를 파일로 둔다. rc 2 · 그 파일은 그대로 · 둘째 묶음은 판정됨. `--keys` 를 붙여 불러도 같다.
  - N4: 가짜 `wie_validate` 가 실행 A 의 화면 디렉터리를 지울 수 없게 남겨, 첫 쌍을 지우는 자리에서 호출이 죽게 한다. 다음 호출의 실행 기록이 `A,B,A,B`(한 쌍을 새로 잼)여야 통과다. 고치기 전에는 `A,B` 로 끝났다.
- `report-repro` selftest 52/52 · census selftest 70/70 · `node scripts/player-data.mjs` OK · `npm run audit` `AUDIT PASSED` — 전부 rc 0.

### 4. 한계

- 실제 엔진으로는 돌리지 않았다. selftest 의 `wie_validate` 는 가짜이고, `input-none` 으로 끝난 실제 묶음에 대본을 주는 실행(24분 안팎)은 하지 않았다.
- N4 의 시험은 «프로세스가 죽는다»를 «지우기가 실패해 예외로 끝난다»로 대신했다. 디스크에 남는 상태는 같다.
- 대본으로 푼 `input-none` 파일은 규칙상 `playable` 이 될 수 없다(§1). 프로브에 대본을 넣는 것은 census 의 `input` 축 정의를 바꾸는 일이라 이 회차 범위 밖이다.
- N2 는 실패했을 때의 stderr 만 남긴다. 성공한 호출이 stderr 에 쓴 글은 버린다.

### 5. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 고친 3파일의 본문 전체): BOUNDED 6회 / 5쌍 · SUFFIX-ATTACHED 0회 / 0쌍. BOUNDED 6회는 전부 고친 두 스크립트에 원래 있던 줄이고, 커밋된 시험 픽스처(`test_data/` 의 zip 넷)의 파일 이름이다. 이 회차가 쓴 글(도구의 고친 줄 · 이 기록)에는 한 번도 없다. 게임 제목은 쓰지 않았고 판은 sha256 앞 12자로만 적는다.

<!-- corpus-name-inflow v1 subjects=3 tree=a61f9befc64f48bc B=6/5 P=0/0 S=0/0 -->
