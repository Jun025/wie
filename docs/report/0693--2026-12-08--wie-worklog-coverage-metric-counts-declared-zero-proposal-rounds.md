## [2026-12-08] worklog coverage 재측을 은퇴시킨다 — 잰 것은 «규약 준수» 가 아니라 «제안이 나온 회차 비율» 이었다 (wie-worklog-coverage-metric-counts-declared-zero-proposal-rounds)

**무엇을**: 「착지 10회차마다 worklog 비율을 다시 재고, 70% 미만이면 회차 의무화 결정을 재개한다」 는 약속을 끝냈다.
- `scripts/check-worklog-coverage.mjs` 삭제(268줄).
- `AGENTS.md` «Landing paperwork» 의 그 절을 은퇴 문안으로 바꿨다(848 → 838줄). 「후속 제안은 worklog 에 적는다 · 없으면 안 쓴다」 는 규칙은 그대로다.
- `.github/workflows/doc-liveness.yml` 의 주간 실행에서 그 명령 두 줄을 뺐다.
- `scripts/check-worklog-json.mjs` 에 규칙 하나: 지운 스크립트가 돌아오면 red(자체 시험 1건 추가 · 7 → 8건).
- `docs/worklog-coverage-remeasures.json` 은 **한 바이트도 고치지 않았다**(51행 · 마지막 착지 649). 얼린 이력으로 남는다.

**왜**: 이 수가 70% 밑으로 내려가 응답을 기록한 세 번(착지 430 · 616 · 649) 모두, worklog 없는 회차를 하나씩 세면 전부 «제안 0» 을 회신에 적은 회차였다.

| 착지 | 기록 | worklog 없는 회차 | 그중 «제안 0» 명시 | 응답 |
|---|---|---|---|---|
| 430 | 6/10 = 60% | 4 | 4 | 조건부 유지(`docs/report/0480`) |
| 616 | 5/10 = 50% | 5 | 5 | 조건부 유지(`docs/report/0655`) |
| 649 | 2/10 = 20% | 8 | 8 | 조건부 유지(`docs/report/0692`) |
| 합 | | 17 | 17 | 미준수 0 |

2026-09-26 «Proposal threshold» 가 「제안 0건이 정상값」 으로 정한 뒤로는 답이 하나뿐이다 — 회차마다 의무화하면 제안 없는 회차에 빈 worklog 를 강제해 그 규칙과 부딪힌다.
답이 정해진 질문을 수가 내려갈 때마다 다시 물었고, 물을 때마다 작업 · 검수 · 머지 세 티켓이 돌았다(`~/orchestrator/tasks/` 의 `wie-worklog-coverage-remeasure-*` 12개 = 네 번 × 3).

**티켓의 세 갈래 중 ⒞(은퇴)를 고른 까닭**:
- ⒜(«제안 0» 을 적은 회차를 분자에 넣는다)는 기계가 읽을 표식이 `docs/report` 에 없다. 지금 창(`773383bc7..bd35e2bc2`)의 worklog 없는 8회차 중 회차 기록에 그 말을 적은 것은 4개이고 문구가 넷 다 다르다(«worklog 는 쓰지 않았다» · «새 제안 카드는 없다» · «후속 카드 0» · «후속 제안 0»). 나머지 4개(0684 · 0685 · 0688 · 0689)는 회차 기록에 아무 말이 없고 done 회신에만 있다 — done 회신은 repo 밖이라 CI 가 못 읽는다. 새 표식을 만들면 회차마다 지킬 것이 하나 늘고, 그 표식이 퍼질 때까지 수는 20% 그대로다.
- ⒝(임계를 내리거나 «연속 N회» 로 바꾼다)는 놓을 자리가 없다. 20% 가 미준수 0 이었고, 0/10 도 «Proposal threshold» 아래에서는 정당하다. 어느 값도 준수와 미준수를 가르지 못한다.
- ⒞: 이 수가 지키려던 것(「제안이 산문에만 남아 화면에 안 오는 일」)은 비율로는 원래 안 보인다 — 산문에만 남긴 회차와 제안이 없던 회차가 같은 miss 다. 실제로 지키는 것은 따로 있다: worklog 의 꼴과 개수 상한은 `check-worklog-json.mjs` 가 모든 PR 에서 보고, «제안 0» 한 줄은 done 회신에서 검수가 읽는다(0692 검수가 다섯 줄을 줄번호까지 대조했다).

**재는 값**(`origin/main` `bd35e2bc2` · 지우기 직전 `node scripts/check-worklog-coverage.mjs` · rc=0):

```
worklog coverage: 2/10 = 20.0% over the last 10 landed round(s)
  window 773383bc7..bd35e2bc2 · landed rounds since 92c25276: 650 · last recorded at: 649
  entry for docs/worklog-coverage-remeasures.json:
  {"date":"2026-12-08","landedRounds":650,"window":"773383bc7..bd35e2bc2","num":2,"den":10,"pct":20}
OK — the re-measure promise is current.
```

바뀐 정의에는 비율이 없다 — 이 PR 뒤로는 이 수를 재지 않는다. 참고로 같은 창을 다른 갈래로 재면: ⒜를 기계 표식으로 하면 2/10 = 20%(표식 0개) · 회차 기록의 산문까지 읽으면 6/10 · done 회신까지 읽으면 10/10 이다.

**되돌리면 red**:
- 지운 스크립트를 되살리면 `node scripts/check-worklog-json.mjs` 가 rc=1(`scripts/check-worklog-coverage.mjs exists — the worklog coverage re-measure was retired 2026-12-08 …`).
- 그 규칙 석 줄을 빼면 `--selftest` 가 `8 case(s), 1 FAILED` rc=1.
- `AGENTS.md` 에 그 명령 줄만 되살리면 `check-doc-liveness-parity.mjs` 가 red(주간 실행 사본과 어긋난다 — 원래 있던 그물).

**머지 계약과의 관계**(`~/orchestrator/templates/merge-ticket.tpl` · repo 밖 · 고치지 않았다): §2-b-2 는 「주기 의무 검사기」를 파일 이름(`worklog-coverage` · `worklog-remeasure` + `.mjs` 등)으로 찾고 빈 출력이면 그 항을 건너뛴다. 스크립트를 지우면 착지 회차의 그 단계가 저절로 꺼진다. 새 규칙을 따로 파일로 두지 않고 `check-worklog-json.mjs` 안에 넣은 까닭이 그것이다 — 이름이 그 탐침에 걸리면 착지 회차가 그것을 주기 검사기로 돌린다.

**하지 않은 것**:
- 기록 파일의 `note` 칸은 지운 스크립트를 가리키는 채로 뒀다(파일 diff 0 을 지켰다). 얼렸다는 사실은 `AGENTS.md` 가 말한다.
- 다른 파일에 남은 그 스크립트 이름(검사 스크립트 넷의 머리 주석 · `doc-liveness.yml` 머리 · `docs/state-next-history.md`)은 지난 일의 기록이라 그대로다.
- 기록 파일이 자라지 않는지는 기계로 보지 않는다 — 행을 붙이라고 말하던 것이 그 스크립트뿐이었다.

**사용자 영향**: 없음(문서 · 검사 스크립트 · 주간 워크플로). 엔진 코드 0.

**남긴 것**: 후속 제안 0 — worklog 없음.

**게임 파일명 유입**: `node scripts/corpus-name-inflow.mjs --corpus <레인 트리의 game_lab>`(이 브랜치가 더하거나 고친 4파일) — BOUNDED 26회 / 16쌍 · 판단 필요 0회 / 0쌍(SUFFIX-ATTACHED). 16쌍은 모두 `AGENTS.md`(10) 와 `doc-liveness.yml`(6)에 원래 있던 줄이다 — repo 에 커밋된 `test_data/` 픽스처 이름과 시험 파일 이름이고, 도구가 고친 파일을 통째로 읽어서 잡힌다. 이 회차가 더한 줄에는 없다.

<!-- corpus-name-inflow v1 subjects=4 tree=b8e82df849b4053c B=26/16 P=0/0 S=0/0 -->
