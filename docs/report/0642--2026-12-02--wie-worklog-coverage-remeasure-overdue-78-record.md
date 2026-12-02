## [2026-12-02] worklog coverage 재측 기록 — 착지 601 · 8/10 = 80% · 밀린 96회차 해소 (wie-worklog-coverage-remeasure-overdue-78-record)

**무엇을**: `docs/worklog-coverage-remeasures.json` 에 재측 1행(착지 601 · 창 `9d4b8d198..294e6643a` · 8/10 = 80%)을
`node scripts/check-worklog-coverage.mjs --record` 로 붙였다. 손 기입 0 · 판정 규칙(`scripts/check-worklog-coverage.mjs`) 변경 0 · 엔진 코드 0.

**왜**: 마지막 기록이 착지 505 였고 주기는 10 회차다. 머지 회차 여섯이 같은 경고를 보고도 동봉하지 않았다 —
동봉하면 검수가 승인한 head 가 움직이고 코드 PR 의 워크플로가 한 바퀴 더 돈다. 그래서 기록만 싣는 별 회차로 낸다.
티켓을 쓸 때는 밀린 수가 78(착지 583)이었고, 착수 시점 `origin/main`(`294e6643a`)에서 다시 재니 96(착지 601)이다.

**잰 값**(`origin/main` `294e6643a`):

| | 착지 | 마지막 기록 | 창 10 회차 | 판정 |
|---|---|---|---|---|
| 전 | 601 | 505 | 8/10 = 80% | `OVERDUE: 96`(경고 · rc=0) |
| 후 | 601 | 601 | 8/10 = 80% | `OK — the re-measure promise is current.`(rc=0) |

70% 이상이라 의무화 재개 조건에 해당하지 않는다(응답 불요). 창에서 worklog 가 없는 두 회차는 #669 · #670 이다.

**사용자 영향**: 없음(원장만).

**남긴 것**: 후속 제안 0 — worklog 없음(§Proposal threshold · 0건이 정상값). 이 회차도 다음 창에서는 miss 1 로 센다.
