## [2026-12-07] KTF `from_archive` 가 원 주인 저장 표 둘을 «거는 줄»을 지우면 red 가 되는 시험 (wie-ktf-owner-progress-saves-mount-skip-wiring-has-no-test)

**무엇을**: `wie-ktf/src/emulator.rs` 에 시험 `from_archive_does_not_mount_the_owner_saves` 하나. 탐침 jar(`wie_backend::owner_files::WIRING_PROBE_JAR`)를 담은 가짜 꾸러미를 `KtfEmulator::from_archive` 로 올리고, 표가 이름한 `P/probe.progress` · `p/probe.bound` 가 마운트되지 않고 표에 없는 `P/probe.kept` 는 그대로 마운트되는 것을 본다. 그 시험이 표에 닿도록 `OWNER_PROGRESS_SAVES` · `DEVICE_BOUND_SAVES` 에 탐침 jar 의 행을 **`#[cfg(test)]` 로만** 하나씩 뒀다. 장부 대조 시험은 그 두 행을 걸러 낸다.

**왜**: PR #717 검수(발견 2)가 적은 구멍이다. `from_archive` 의 `drop_owner_files(&mut files, jar_md5, OWNER_PROGRESS_SAVES)` 줄을 빼도 어느 시험도 red 가 되지 않았다 — 표의 행은 장부 대조 시험이 지키지만 그 시험은 키 집합만 본다. 그 줄이 빠지면 표의 판들이 남의 저장 진행을 다시 연다. 지금까지는 실행 로그의 `Not mounting the original owner's …` 줄로만 확인했다(0689 §4).

**사용자 영향**: 없다. 출하되는 엔진은 바이트 단위로 같은 표를 쓴다(§2). 다음에 누가 그 줄을 지우면 CI 가 막는다.

### 1. 왜 탐침 행인가 — 표에 든 jar 로는 시험을 쓸 수 없다

- 표는 jar 의 MD5 로 열린다. 표에 든 행에 맞는 jar 는 그 게임의 jar 뿐이고(게임 바이트 — repo 에 둘 수 없다), 같은 MD5 를 내는 가짜 jar 는 만들 수 없다(원상 찾기). 티켓의 «표에 든 jar 하나(가짜 아카이브 가능)» 는 문자 그대로는 불가능하다.
- `wie-backend` 의 표 넷은 같은 문제를 «게임이 아닌 탐침 jar 의 행» 으로 풀었다(0539 · `owner_files.rs` 의 `Not a title` 행 넷 · KTF · SKT · LGT 의 `from_archive_*` 시험 셋이 그것을 쓴다). 같은 jar · 같은 방식을 따랐다.
- 다른 점 하나: 그 표들은 다른 크레이트의 시험이 읽어야 해서 탐침 행이 출하 표에도 들어 있다. KTF 의 두 표는 표와 시험이 한 파일에 있으므로 `#[cfg(test)]` 로 뒀다. 티켓의 «표 행을 더하거나 빼지 않는다» 는 출하 표 기준으로 지켜진다 — 시험 빌드에서만 행이 하나씩 더 보인다.
- `DEVICE_BOUND_SAVES` 를 거는 줄(바로 윗줄)도 같은 구멍이었다. 같은 시험에 단언 한 줄 · 행 하나로 닫히므로 같이 닫았다(티켓이 이름한 것은 `OWNER_PROGRESS_SAVES` 하나다).

### 2. 출하 엔진이 같다는 근거

- 시험 모듈 밖의 차이는 `#[cfg(test)]` 가 붙은 항목 셋뿐이다(상수 `WIRING_PROBE_MD5` · 두 표의 탐침 행). `from_archive` 본문은 한 글자도 바뀌지 않았다.
- 두 탐침 행은 `#[cfg(test)]` 상수 `WIRING_PROBE_MD5` 를 쓴다. 행이 시험 밖 빌드에 남아 있다면 그 빌드는 이름을 찾지 못해 컴파일되지 않는다 — `cargo clippy --all` · wasm32 clippy 둘 · 엔진 러너 빌드가 전부 통과한다.

### 3. 개악 — `cargo test -q -p wie-ktf --lib` · 손 개악(줄 삭제) · 끝나고 원복

| 상태 | 결과 |
|---|---|
| 분기점 `ab7e8519f` — 원본 · 두 줄을 다 지운 것 | 둘 다 69 passed / 0 failed (지워도 green — 이것이 구멍이다) |
| 이 브랜치 | 70 passed / 0 failed |
| `drop_owner_files(&mut files, jar_md5, OWNER_PROGRESS_SAVES);` 삭제 | **red** 1 failed — `from_archive_does_not_mount_the_owner_saves` · `left: Some([0])  right: None`(`probe.progress` 가 마운트됐다) |
| `drop_owner_files(&mut files, jar_md5, DEVICE_BOUND_SAVES);` 삭제 | **red** 1 failed — 같은 시험 · `left: Some([0])  right: None`(`probe.bound`) |
| 원복 | 70 passed / 0 failed |
| 이 브랜치 + `origin/main` `0783f6d83`(작업 중 #717 착지 · 커밋하지 않은 시험 병합 · 충돌 0) | 71 passed / 0 failed |
| 그 병합 결과에서 `OWNER_PROGRESS_SAVES` 줄 삭제 | **red** 1 failed — 같은 시험 · 같은 값 |

- 탐침 MD5 를 틀리게 적으면 어느 행도 그 jar 를 이름하지 못해 같은 시험이 red 다. 탐침 jar 의 MD5 자체는 `wie-backend` 의 `wiring_probe_rows_are_keyed_to_the_probe_jar` 가 고정한다.
- 장부 대조(`the_ledger_lists_exactly_these_tables`)는 탐침 키만 거르고 나머지는 종전대로 표와 장부를 양방향으로 맞춘다. 탐침 행은 장부에 올리지 않는다 — 게임이 아니다(`wie-backend` 의 같은 시험과 같은 처리).

### 4. 한계 · 남기는 것

- 이 시험이 보는 것은 «`from_archive` 가 표를 건다» 까지다. 표의 각 행이 맞는 파일을 이름하는지는 여전히 그 판의 원본 꾸러미를 돌려 봐야 안다(0419 · 0689 의 방식).
- `listed_md5` 에서 두 표를 빼는 개악은 이 시험이 잡지 못한다 — 탐침 jar 의 길이는 `wie-backend` 의 표에도 있어서 어차피 해시된다. 그 자리는 기존 `a_jar_as_long_as_a_row_here_is_hashed` 가 지킨다.

### 5. 확인

- 네 게이트 + beta · 엔진 러너 · CI: 회신에 적었다.
- 게임 파일 · 캡처 · 장부 · `compat.json` 변화 0. 소식 파일 없음(판이 도는 방식이 바뀌지 않는다). 후속 카드 0.
- 게임 파일명 유입(`node scripts/corpus-name-inflow.mjs` 기본 — 이 브랜치가 고친 2파일): BOUNDED 0회 / 0쌍 · SUFFIX-ATTACHED 0회 / 0쌍. 판은 sha12 로만 적었다.

<!-- corpus-name-inflow v1 subjects=2 tree=88809b5d0936a1b1 B=0/0 P=0/0 S=0/0 -->
