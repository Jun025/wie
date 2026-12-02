## [2026-12-02] worklog 재측 OVERDUE 15 해소 · 616 기록 50% 응답 (wie-worklog-coverage-remeasure-overdue-12-and-below-50-answer)

**무엇을**: `docs/worklog-coverage-remeasures.json` 에 재측 1행(착지 616 · 창 `a908b6363..d18c6aee9` · 5/10 = 50%)을
`node scripts/check-worklog-coverage.mjs --record --decision …` 로 붙이고, 그 행에 `reopened: true` 를 적었다.
기존 행 수정 0 · 판정 규칙(`scripts/check-worklog-coverage.mjs`) 변경 0 · 엔진 코드 0.

**왜**: 마지막 기록이 착지 601 이었고 주기는 10 회차다. 머지 회차 둘이 같은 경고를 보고도 동봉하지 않았다 —
기록하면 50% 행이 생기고 그 행은 «의무화 결정 재개» 응답을 요구하는데, 그 답은 머지 회차의 몫이 아니다.
티켓을 쓸 때는 밀린 수가 12(착지 613 무렵)였고, 착수 시점 `origin/main`(`d18c6aee9`)에서 다시 재니 15(착지 616)다.

**잰 값**(`origin/main` `d18c6aee9`):

| | 착지 | 마지막 기록 | 창 10 회차 | 판정 |
|---|---|---|---|---|
| 전 | 616 | 601 (80%) | 5/10 = 50% | `OVERDUE: 15`(경고 · rc=0) |
| 기록만 하고 응답 전 | 616 | 616 (50%) | 5/10 = 50% | `✗ BELOW-UNANSWERED`(rc=1) |
| 후 | 616 | 616 (50% · `reopened`) | 5/10 = 50% | `OK — the re-measure promise is current.`(rc=0) |

**응답 — 재개했고, 결론은 조건부 유지**(회차마다 의무화하지 않는다). 먼저 세었다 — 창의 worklog 없는 5회차:

| PR | 회차 | 건드린 곳 | done 회신 |
|---|---|---|---|
| #678 | 체험 게임 연출 | `demo/` | «worklog 제안은 0건이다(문턱 미달)» |
| #679 | 측정 빚 셋 | `scripts/` · `AGENTS.md` | «후속 제안 0 · worklog 없음» |
| #680 | 체험 게임 3차수 | `demo/` | «worklog 제안 0건» |
| #684 | 체험 게임 4차수(+ `-fix`) | `demo/` | «worklog 제안 0건» · `-fix` 회신 «worklog 제안 0» |
| #685 | wasm lint 게이트 한 줄 | `.github/` · `wie_featurephone` 1줄 | «worklog 없음(제안 0)» |

5/5 가 «제안 0» 을 회신에 적었다. §Proposal threshold(0건이 정상값)를 지킨 회차라 빚진 worklog 가 없다 — 미준수 신호 0.
직전 60% 응답(`docs/report/0480`)이 적어 둔 재개 조건은 «miss 중 ‹제안 0 명시› 가 아닌 회차가 절반을 넘으면» 이고, 이번은 0/5 다.
의무화하면 제안 0 회차에 빈 worklog 를 강제해 문턱 규칙과 부딪힌다.

**430(60%) 응답과 같은 점 · 다른 점**: 같은 점 — miss 전부가 «제안 0 명시» 인 정당 miss 다(그때 4/4 · 이번 5/5).
다른 점 — 5 중 3(#678 · #680 · #684)이 `demo/` 만 건드린 체험 게임 콘텐츠 회차로, 430 창에는 없던 종류다.
이 종류가 한 창에 몰리면 분자는 준수와 무관하게 내려간다. 이 수가 재는 것은 이제 «규약 준수» 보다 «제안이 나온 회차의 비율» 에 가깝다.

**사용자 영향**: 없음(원장만).

**남긴 것**: 후속 제안 0 — worklog 없음(§Proposal threshold). 이 회차도 다음 창에서는 miss 1 로 센다.

**게임 파일명 유입**: `node scripts/corpus-name-inflow.mjs --corpus <레인 트리의 game_lab>`(이 브랜치가 더한 2파일) — 유입 0건(BOUNDED) + 판단 필요 0건(SUFFIX-ATTACHED).

<!-- corpus-name-inflow v1 subjects=2 tree=17d8dc41e26eb36d B=0/0 P=0/0 S=0/0 -->
