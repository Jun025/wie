## [2027-01-01] 목록 밖 게임을 손으로 확인하는 레인이 도구에 막히지 않는다 — `play-step.mjs` 가 묶음 디렉터리를 받고, 눈으로 본 «잠긴 판»을 판정 도구가 `verify.json` 에 적는다 · `ef91e2719786` 에 적용 (wie-play-step-accepts-intake-bundle-and-lane-can-record-locked-verdict)

**무엇을**: ⑴ `scripts/play-step.mjs` 가 목록 밖 게임 묶음(`game.bin` + `meta.json`)의 디렉터리를 받는다. 그 파일을 어떤 이름(`.zip` · `.jar`)으로 엔진에 넘길지는 판정 도구가 쓰는 규칙 하나로 정한다. 엔진이 오류로 끝낸 실행은 rc 1 이고 대본에 키를 덧붙이지 않는다. ⑵ `scripts/intake-verify.mjs` 에 `lane-verdict` 를 더했다. 레인이 화면에서 읽은 판정을 도구가 `verify.json` 에 적는 길이고, 받는 값은 `locked` 하나다. ⑶ 그 길을 `ef91e2719786` 에 썼다.

**왜**: 발권 `wie-play-step-accepts-intake-bundle-and-lane-can-record-locked-verdict`. 0774 회차가 두 자리에서 섰다. `play-step.mjs` 는 묶음 디렉터리를 주면 rc 3 이었고, `game.bin` 을 직접 주면 아무것도 그리지 못한 실행이 rc 0 으로 끝나면서 대본 파일에 키가 쓰였다. 그리고 그 회차가 본 것은 잠금 안내였는데 판정 도구는 `needs-play` 로만 적을 수 있었고, `verify.json` 을 손으로 고치는 것은 금지라 남길 길이 없었다.

**사용자 영향**: 파일을 올린 이용자에게 «확인하는 중»이 기한 없이 보이던 판 하나가, 다음 상태 기록에서 «잠긴 판»으로 안내된다. 다른 판의 판정은 달라지지 않는다 — 자동 잠금 규칙과 엔진 코드는 건드리지 않았다.

### 1. 먼저 돌려 확인했다 — `play-step.mjs` 의 종전 동작

저장소 시험 파일 `test_data/keydraw_ktf.zip` 으로 `intake-verify.mjs make-bundle` 한 연습 묶음 `2a68ab60a686`(스크래치 · 게임 파일 아님)을 고치기 전 도구에 줬다. 호출은 둘 다 `--keys <대본> --append "WAIT:3 OK:1" --out <dir>`.

```
## dir
play-step: a bundle dir holds one game file; this one holds 0
rc=3
a.keys: No such file or directory
## game.bin
{"step":1,"file":"2a68ab60a686","keys":2,"appended":2,"shot":null,"hash":null,"changed":null,"cells_apart":null,"result":"FAIL","stop":"error","input_steps":0,"input_steps_total":0,"paints":0,"emulated_ms":null}
rc=0
script file now: WAIT:3 OK:1
```

0774 가 적은 그대로다. 디렉터리에서는 `.zip` · `.jar` 만 찾아 0개로 세고, 파일을 직접 주면 링크 이름이 `<sha12>.bin` 이 돼 엔진이 꾸러미를 읽지 못한다 — 그 실행이 rc 0 이고 키가 대본에 남는다.

### 2. 고친 것 — `play-step.mjs`

- **묶음 디렉터리를 받는다.** 안에 `game.bin` 이 (링크가 아닌) 파일로 있으면 목록 밖 게임 묶음이다. 그 묶음의 `game.bin` 을 직접 가리켜도 같은 묶음으로 읽는다. 신고 묶음(`game/` 아래 `.zip` · `.jar` 하나)과 맨 파일은 종전 그대로다.
- **이름을 고르는 규칙은 한 자리다.** `intake-verify.mjs` 의 `verifyBundle` 안에 있던 «묶음의 파일을 어떤 이름으로 돌리는가»를 함수 `bundleLink` 로 꺼내 두 도구가 같이 부른다. 그 함수는 `meta.json` 이 가진 키가 있으면 `content-key.mjs` 의 `linkByKey` 로 고르고(키의 앞머리로 고르지 않는다 — jar 하나만 감싼 zip 도 `jar:` 로 시작하는 키를 받는다), 키가 없으면 종전 순서(꾸러미 먼저, 그다음 클래스가 든 jar)다. `meta.json` 에서 키와 sha256 을 읽는 부분도 `bundleClaims` 로 꺼냈다. `verifyBundle` 의 동작은 같다(기존 자가 시험 114개 그대로 통과).
- **묶음의 파일도 돌리기 전에 검사한다.** 크기 상한 · `reviewArchive` · 바이트가 묶음이 말하는 sha256 인가 · 키가 어느 이름으로도 안 나오는가 — 걸리면 rc 3 이고 아무것도 돌지 않는다. `wie_identify` 바이너리가 없으면 rc 2(못 쟀다)다. `--identify-bin` 으로 자리를 줄 수 있다.
- **오류로 끝난 실행은 한 걸음이 아니다.** `wie_validate` 의 결과 줄이 `stop: error` 면 rc 1 이다. 줄은 그대로 찍되 `appended` 는 0 이고, 대본 파일 · 걸음 수 · «앞 걸음의 화면»은 마지막으로 잘 돈 실행의 것 그대로다. 엔진이 낸 결과 줄(`reason` 포함)은 `<out>/error.json` 에 둔다 — 찍지 않는다(오류 문구가 파일 안의 이름을 담을 수 있다).
  - `stop` 이 `deadline` · `clean exit` · `max-ticks` 인 실행은 종전대로 rc 0 이다. 화면이 비어 `result: FAIL` 이어도 그렇다 — 첫 걸음 `WAIT:5` 에 아직 아무것도 안 그린 판은 대본이 틀린 것이 아니다.

### 3. 전후 — 같은 연습 묶음 · 같은 호출

```
## dir
{"step":1,"file":"2a68ab60a686","keys":2,"appended":2,"shot":"<S>/out-a/step-001.png","hash":"47dda7467ee85e00","changed":null,"cells_apart":null,"result":"PASS","stop":"deadline","input_steps":1,"input_steps_total":1,"paints":5,"emulated_ms":7800}
rc=0
script file now: WAIT:3 OK:1
## game.bin
{"step":1,"file":"2a68ab60a686","keys":2,"appended":2,"shot":"<S>/out-b/step-001.png","hash":"47dda7467ee85e00","changed":null,"cells_apart":null,"result":"PASS","stop":"deadline","input_steps":1,"input_steps_total":1,"paints":5,"emulated_ms":7800}
rc=0
script file now: WAIT:3 OK:1
## a file the engine cannot read (the same bytes under a .bin name that is no bundle)
{"step":1,"file":"2a68ab60a686","keys":0,"appended":0,"shot":null,"hash":null,"changed":null,"cells_apart":null,"result":"FAIL","stop":"error","input_steps":0,"input_steps_total":0,"paints":0,"emulated_ms":null}
play-step: the run ended on an error — the validator's line is <S>/out-c/error.json; the script file is unchanged
rc=1
script file: c.keys: No such file or directory
```

셋째는 종전의 «paints 0 · rc 0 · 키가 쓰임»이 나던 꼴을 묶음 밖에서 만든 것이다(같은 바이트를 가리키는 `other.bin` 링크). 전후 모두 이 작업 트리의 release `wie_validate` 로 돌렸다 — 그 바이너리는 앞 회차가 PR 791 head 로 지어 둔 것이고 이 회차는 다시 짓지 않았다. 여기서 보는 것은 도구의 동작이지 판의 판정이 아니다.

### 4. 레인이 본 판정 — `intake-verify.mjs lane-verdict`

```
node scripts/intake-verify.mjs lane-verdict <묶음 디렉터리> --verdict locked --evidence <화면.png> --reason "<한 줄>"
```

- **값은 `locked` 하나.** 나머지 여섯 판정은 실행이 재서 내는 값이다. 레인이 화면을 보고 말할 수 있는 것은 «판이 스스로 막았다»뿐이다.
- **기계 판정이 `needs-play` 인 묶음에만.** `verify.json` 이 없거나 다른 판정이면 거절한다. 묶음의 `game.bin` 을 다시 해시해 `verify.json` 의 sha256 · 디렉터리 이름 · `meta.json` 과 맞는지도 본다.
- **근거 캡처와 한 줄 사유가 있어야 한다.** 캡처는 저장소 밖의 PNG 파일이어야 하고, 도구가 묶음 안 `verify/seen/<해시 16자>.png` 로 옮겨 둔다. 사유는 한 줄 · 200자 이하다.
- **도구가 쓴다.** `verdict` 를 `locked` 로, `reasons` 를 `[lock-seen]` 으로 바꾸고 `seen` 을 더한다: `{by: "lane", was: {verdict, reasons}, evidence, evidence_sha256, why, at}`. `by: lane` 이 «사람이 아니라 레인이 봄» 표지다. 잰 칸은 전부 그대로다 — `lock` 도 `none` 그대로(바이트와 프로브는 잠금을 찾지 못했다) · `wiePin` · `generatedAt` · `axes` · `runs`.
- 찍는 것은 sha256 앞 12자와 판정 한 줄이고, 레인의 사유는 찍지 않는다. 거절은 rc 2 이고 묶음은 그대로다. 아무것도 돌리지 않고, 잠금을 풀지 않는다.
- **자동 잠금 규칙은 넓히지 않았다.** `playability-census.mjs` 의 `lockOf` · `lockVerdict` 는 한 줄도 바뀌지 않았다. `lock-seen` 은 이 명령만 쓴다. `--force` 로 같은 묶음을 처음부터 다시 판정하면 `needs-play` 로 돌아오고 레인의 판정과 캡처는 지워진다(자가 시험이 잠근다). `--keys` 도 진도 · 장주행 실행을 다시 만들며 같이 지운다.

### 5. 거절 세 갈래와 통과 1 — 연습 묶음에서

연습 묶음을 `node scripts/intake-verify.mjs <묶음> --emulated-clock` 로 실제로 판정했다(`needs-play [play-not-reached]` · 에뮬레이터 71.2초 · 벽시계 108초). 근거 자리에는 위 3의 화면을 대신 줬다.

```
verify.json: verdict needs-play · reasons ['play-not-reached'] · lock none · wiePin cc058c099 · seen None
$ lane-verdict <묶음> --verdict playable --evidence <캡처> --reason "…"
intake-verify: lane-verdict refused — --verdict takes locked alone: any other verdict is a measurement, and a run gives it
rc=2
$ lane-verdict <묶음> --verdict locked --reason "…"            (근거 캡처 없음)
intake-verify: lane-verdict refused — --evidence is the frame that shows it: no such file
rc=2
$ lane-verdict <묶음> --verdict locked --evidence <캡처>        (사유 없음)
intake-verify: lane-verdict refused — --reason is one line of what the frame shows, 200 characters at most
rc=2
verify.json: verdict needs-play · reasons ['play-not-reached'] · lock none · wiePin cc058c099 · seen None
$ lane-verdict <묶음> --verdict locked --evidence <캡처> --reason "…"
intake-verify: 2a68ab60a686 locked [lock-seen] — a lane's reading, over needs-play [play-not-reached]
rc=0
verify.json: verdict locked · reasons ['lock-seen'] · lock none · wiePin cc058c099 · seen {"by": "lane", "was": {"verdict": "needs-play", "reasons": ["play-not-reached"]}, "evidence": "verify/seen/47dda7467ee85e00.png", "evidence_sha256": "47dda7467ee8", "why": "a test fixture standing in for a notice", "at": "2027-01-01T00:11:28.606Z"}
$ 같은 호출을 한 번 더                                          (판정이 needs-play 가 아님)
intake-verify: lane-verdict refused — a lane's verdict is written over needs-play alone — this bundle says locked
rc=2
```

### 6. `fp-report-autopilot` 이 그 파일을 읽는 길 — 코드를 읽었다(돌리지 않았다 · 고치지 않았다)

`~/orchestrator-live/bin/fp-report-autopilot`(오늘 읽은 줄 번호):

- `iverdict`(599행~): `verify.json` 의 `verdict` 가 일곱 값 가운데 하나이고 `sha256` 이 묶음 디렉터리 이름과 같으면 `verdict` 와 `wiePin`(40자 hex 일 때)을 낸다. `reasons` · `seen` 은 여기서 읽지 않는다. 레인이 쓴 파일은 세 조건을 다 채운다(§7 의 출력).
- 상태 단계의 `playing` 가지(2016행~): 그 줄의 조작 티켓 회신이 와 있으면 `iverdict <묶음> 0` 을 부르고, 판정이 `needs-play` 가 아니면 `it_judge … 1` 로 넘긴다. `it_judge`(1691행~)는 `locked` 를 받으면 단계 `blocked` · 보이는 상태 `blocked` · 이유 코드 `locked` 를 쓴다. 상태 기록의 허용 목록(2036행)에 `blocked/locked` 가 있다.
- ★**`playing` 단계일 때만 그렇다.** 같은 가지에서 판정이 그대로 `needs-play` 면 줄은 `parked` 가 되고, `parked` 줄을 다시 읽는 가지는 없다. 그리고 판정 단계(`it_todo` 1590행)는 `new` · `confirm` · `refix` 줄을 `--force` 로 다시 재므로, 그 단계의 묶음에 적은 레인 판정은 다음 실행에서 지워진다. 그러니 이 명령은 조작 티켓을 받은 레인이 회신 전에 쓰는 것이다.
- `ef91e2719786` 의 줄은 이 회차가 읽었을 때 `phase=playing` · `shown=checking` · 티켓 `wie-featurephone-intake-needs-play-20270101`(회신 도착) 이었다. 읽은 대로라면 다음 상태 단계가 `blocked` · `locked` 로 옮긴다. 옮겨진 것을 보지는 않았다.

### 7. `ef91e2719786` 에 적용

착수 조건(티켓의 총괄 보정): 회신 `wie-lgt-timezone-property-unanswered-before-calling-ef91e2719786-locked` 의 첫머리가 «잠금»일 때만. 이 회차 도중에 그 회신이 도착했고 첫머리는 «잠금», 검수는 approve 다(회차 기록 0776 · 착지 `8b1762660`).

첫 화면을 다시 열었다 — 고친 `play-step.mjs` 에 묶음 디렉터리를 그대로 줬다(링크를 손으로 만들지 않았다):

```
{"step":1,"file":"ef91e2719786","keys":1,"appended":1,"shot":"<S>/ef91-out/step-001.png","hash":"66a110def6997742","changed":null,"cells_apart":null,"result":"PASS","stop":"deadline","input_steps":0,"input_steps_total":0,"paints":350,"emulated_ms":8807}
```

캡처를 열어 봤다. 검은 바탕에 주황색 «(인증실패)» 제목과 «인증실패로 인해 게임을 더이상 진행하실 수 없습니다» 안내가 있고, 그 아래 판권사 이름과 고객센터 연락처 두 줄이 있다(옮기지 않는다). 화면 파일은 0774 · 0776 이 본 것과 바이트까지 같다(`66a110def6997742` · paints 350 · 에뮬레이션 8807ms 도 같다).

```
intake-verify: ef91e2719786 locked [lock-seen] — a lane's reading, over needs-play [input-none]
rc=0
verdict locked · reasons ['lock-seen'] · lock none · wiePin 198a05a4a · generatedAt 2026-12-31T21:34:46.159Z
seen {"by": "lane", "was": {"verdict": "needs-play", "reasons": ["input-none"]}, "evidence": "verify/seen/66a110def6997742.png", "evidence_sha256": "66a110def6997742", "why": "첫 화면이 판 자신의 «인증실패» 안내이고 키 21종이 화면을 바꾸지 못한다(docs/report/0774) — 꾸러미에 딸려 온 저장 기록의 단말 번호 대조에서 나는 잠금이다(0776 · 검수 approve) · 이 레인이 같은 화면(66a110def6997742)을 다시 열어 봤다", "at": "2027-01-01T00:11:49.589Z"}
sha256 == dir name: True · wiePin 40 hex: True · evidence bytes: 7165 · evidence sha16: 66a110def6997742
bundle: ['game.bin', 'meta.json', 'verify', 'verify.json'] · game.bin 4047651
```

(`evidence_sha256` 은 여기서 16자로 줄여 적었다.) 잠금을 풀거나 우회하지 않았다 — 엔진 · 묶음의 `game.bin` · `meta.json` 은 그대로이고, 이 명령은 아무것도 돌리지 않는다. 설치 정보(`app_info`)는 읽지 않았다.

### 8. 자가 시험 — 되돌리면 붉다

- `node scripts/play-step.mjs selftest`: `15/15`(종전 8 · 더한 것 7). `node scripts/intake-verify.mjs selftest`: `125/125`(종전 114 · 더한 것 11).
- 더한 것(`play-step`): 오류로 끝난 실행은 rc 1 이고 키가 안 쓰인다 · 걸음 수와 앞 화면이 그대로다 · 묶음의 `game.bin` 은 키를 내는 이름으로 돈다(두 키 모두 `jar:` 로 시작하게 해 앞머리로 고르는 규칙이면 붉다) · `contentKey` 가 이기고 키가 없으면 꾸러미 먼저 · `game.bin` 을 직접 줘도 같다 · 키 불일치 · 다른 바이트 · 꾸러미 아님은 rc 3 · `wie_identify` 가 없으면 rc 2.
- 더한 것(`lane-verdict`): 값 여덟 가지 거절 · 근거와 사유 아홉 가지 거절 · `needs-play` 아님 셋 거절 · 통과와 표지 · 캡처가 묶음 안에 바이트 그대로 · 잰 칸 불변 · 출력에 사유 없음 · 두 번째 적용 거절 · 상태 단계가 읽는 세 조건과 `--force` 없는 호출은 건드리지 않음 · `--keys` 뒤에는 판정과 캡처가 지워짐 · `--force` 뒤에는 `needs-play` 로 돌아옴.
- 도구의 사본에 한 자리씩 되돌려 돌렸다(사본은 지웠다):

| 되돌린 것 | 결과 |
|---|---|
| `play-step`: 묶음을 알아보지 않는다 | `10/15` · 붉은 것 5 |
| `play-step`: 이름을 키의 앞머리로 고른다 | `13/15` · 붉은 것 2 |
| `play-step`: 오류로 끝난 실행도 한 걸음이다 | `12/15` · 붉은 것 3 |
| `play-step`: 바이트를 sha256 과 견주지 않는다 | `14/15` · 붉은 것 1 |
| `lane-verdict`: 일곱 판정을 다 받는다 | 이 회차의 시험 가운데 붉은 것 6 |
| `lane-verdict`: 근거 캡처를 묻지 않는다 | 붉은 것 5 |
| `lane-verdict`: 사유를 묻지 않는다 | 붉은 것 4 |
| `lane-verdict`: 어떤 판정 위에도 쓴다 | 붉은 것 3 |
| `lane-verdict`: 표지(`seen`)를 쓰지 않는다 | 붉은 것 3 |
| `--keys` 뒤에 캡처를 남긴다 | 붉은 것 1 |
| `lane-verdict`: 바이트를 다시 해시하지 않는다 | 붉은 것 1 |

- 되돌림이 시험의 허점 둘을 찾아 줬고, 시험을 고친 뒤 다시 되돌려 위 수를 얻었다. ⑴ 표지를 안 쓰게 되돌리면 시험이 붉어지는 대신 예외로 죽었다(표지가 없는 값을 그냥 읽었다). ⑵ «`--keys` 뒤에 캡처를 지운다» 줄을 빼도 붉어지지 않았다 — 시험이 처음 판정과 `--keys` 호출에 서로 다른 엔진 핀을 줘서 `verify/` 가 통째로 지워졌고, 그 줄이 할 일이 없었다. 같은 핀으로 두 번 부르게 고쳤다.

- 이 두 도구의 자가 시험을 도는 CI 는 없다(`.github/` 에서 두 이름 0줄). 위 수는 전부 로컬 실행이다.
- 기존 시험 하나(`wie_identify out of time, or printing a line too many …`)가 이 회차의 실행 열세 번 가운데 네 번 붉었다(load1 9~10 · 그 가운데 셋은 저장소 게이트가 같이 돌던 때). 0.5초 안에 가짜 바이너리가 stderr 에 한 줄을 쓰는지에 기대는 시험이고 이 회차가 건드린 줄이 아니다. 위 표의 수는 그 시험을 뺀 것이다. 마지막 트리의 실행은 `125/125` 다.

### 9. 한계 · 남기는 것

- `lane-verdict` 는 캡처가 «무엇을 보여 주는지»를 검사하지 못한다. PNG 인지 · 저장소 밖인지 · 사유가 한 줄인지만 본다. 판정의 근거는 레인의 눈과 그 한 줄이고, 그래서 표지에 `by: lane` 과 종전 판정(`was`)을 남긴다.
- 조작 티켓의 발권 틀(`~/orchestrator/templates/fp-intake-play.tpl`)은 아직 이 명령을 모른다(«판정이 그대로 `needs-play` 인 파일은 더 돌리지 않는 파일로 남는다»). 그 저장소는 고치지 않았다.
- `play-step.mjs` 는 묶음에 `wie_identify` 가 필요해졌다(맨 파일 · 신고 묶음은 종전대로 필요 없다).

### 10. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 `origin/main` 에 대해 바꾼 9 파일 전체 — 아래에 깔린 PR 794 의 파일 포함): BOUNDED 30회 / 19쌍 · SUFFIX-ATTACHED 0회 / 0쌍 · PREFIX-EMBEDDED 0. 서른 줄 가운데 스물아홉은 저장소 시험 파일의 이름이고, 하나는 `AGENTS.md` 가 적은 시험 소스 파일 이름 속의 영어 낱말이다 — 게임 이름은 없다. 이 회차가 새로 적은 것은 두 줄이다: §1 의 연습 묶음을 만든 시험 파일 이름 하나와, `play-step.mjs` 자가 시험이 읽는 시험 파일 이름 하나. 나머지 스물여덟은 PR 794 가 센 그 줄들이다. 판의 제목 · 판권사 이름 · 연락처는 어디에도 적지 않았다(판은 sha256 앞 12자로만).

이 브랜치는 아직 열려 있는 PR 794 의 브랜치 위에 쌓여 있다(같은 `intake-verify.mjs` 와 그 자가 시험 목록을 고친다). 그래서 아래 표식은 두 PR 의 파일을 합친 9 파일을 잰 것이고, `check-inflow-marker` 는 이 브랜치에서 0775 의 표식(PR 794 의 문서 · 7 파일 기준)을 STALE 로 읽는다 — 이 회차가 고칠 문서가 아니다. PR 794 가 먼저 착지하면 이 PR 의 대상은 5 파일로 줄고, 그때는 아래 표식이 STALE 로 읽힌다.

<!-- corpus-name-inflow v1 subjects=9 tree=1f01c7a14f49c57d B=30/19 P=0/0 S=0/0 -->
