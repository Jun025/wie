# featurephone 공개 데이터 계약 — `compat.json` · `updates.json`

셸(otterpebble `apps/featurephone`)이 이용자에게 보여 주는 «지원 게임 목록»과 «업데이트 소식»의 원천이다.
엔진 아티팩트와 **같은 릴리스**에 실려 같은 `repository_dispatch` 로 넘어간다(핀 범프와 원자적).
검사: `node scripts/player-data.mjs`(PR 마다 `engine-contract.yml` 의 `contract` 잡) · 생성: `… build --out <dir>`(`publish-artifact.yml`).

★게임 바이트·게임 화면 캡처·게임 파일을 구하는 곳은 어느 파일에도 없다 — 제목, **파일 내용 sha256**, 문장뿐이다.

## 1. `compat.json` — 스키마는 새로 정하지 않았다

전수 조사(`scripts/playability-census.mjs report` · PR #354)가 내고 셸 가져오기(`apps/featurephone/scripts/compat-import.mjs` ·
otterpebble #1141)가 받는 **그 스키마 그대로**다. 두 소비자가 이미 쓰는 것을 두 벌로 만들지 않기 위해서다.

```
{ schema: 1, generatedAt: "YYYY-MM-DD…", enginePin: <측정한 wie 커밋 40hex>,
  entries: [{ sha256: <64hex>, contentKey: "zip:<32hex>"|"jar:<32hex>"|null, platform: "KTF"|"SKT"|"LGT"|"J2ME", model: "clet"|"aot-java"|null,
              title: <표시 이름>, game: <통신사 무관 묶음 키>, variant: <판 라벨>|null,
              sameTitle?: "same-game"|"undetermined", fileTitle: <파일에서 온 원 이름(검색·추적용)>, status: "playable"|"limited"|"not-yet",
              locked?: "drm"|"phone"(선택 · 잠긴 파일에만 · 없으면 키 자체를 생략),
              axes: { boot, render, input, longplay, sound, speed: "ok"|"partial"|"no"|"unknown" },
              knownIssues_ko: [쉬운 한국어 문장],
              playTips_ko?: [쉬운 한국어 문장](선택 · 없으면 키 자체를 생략),
              runtimeAdjustments?: ["lock-lift"|"owner-file-skip"|"owner-file-bytes"|"orphan-flag"|"device-bound-save"|"local-server"|"display-size"|"stacked-save"](선택 · 없으면 키 자체를 생략),
              changes: [{ date, enginePin, summary_ko, kind, pr }] }] }
```

★**`generatedAt` = «마지막 확인»**(셸 `/support` 머리 · 2026-10-08): 커밋된 값은 마지막 전수 조사 시각이지만,
`build` 가 내보내는 값은 **그것과 «`compat.json` 을 건드린 마지막 first-parent 착지»의 커밋 시각 중 늦은 쪽**이다
(`checkedAt` · 착지 시각은 자기 오프셋 그대로라 앞 10자가 그 날짜다). 회차는 행만 손으로 고치므로 PR 마다 이 줄을
올리게 하면 형제 PR 이 모두 한 줄에서 충돌한다 — 그래서 PR 이 아니라 빌드가 정한다. ★커밋된 `generatedAt` 을 손으로 올리지 마라.
얕은 클론(`git rev-parse --is-shallow-repository` = true)에서는 착지 시각을 믿을 수 없어 **전수 조사 시각을 그대로** 낸다 — 얕은 경계 커밋은
부모가 없어 «모든 파일을 추가한 커밋»으로 보이므로 `git log -- compat.json` 이 빈 값이 아니라 HEAD 를 돌려준다. publish 는 `fetch-depth: 0` 이어야 한다.

총괄 초안과 다른 점과 이유:

| 초안 | 계약 | 이유 |
|---|---|---|
| `id` 슬러그 | `sha256` | 셸의 파일 정체성 규약이 내용 해시다(보관함 배지가 그것으로 매칭). 같은 이름이 통신사마다 다른 파일이고, 한 게임의 판이 여럿이다 |
| 등급 6개(`menu`·`intro`·`boots`…) | 3개 + 축 6개 | 헤드리스로 «메뉴»와 «인트로»를 가를 술어가 없다. 대신 축별로 무엇이 됐는지를 따로 싣는다 |
| `api` | `platform` + `model` | 전수 조사가 재는 값이 이것이다. `api`(WIPI-C/Java)는 측정 안 한 값이라 넣지 않았다 |
| `verifiedAt`·`verifiedWieHead` 항목별 | 최상위 `generatedAt`·`enginePin` | 한 회차가 전건을 같은 핀으로 잰다 |

★**표시 이름 규칙**(`stripMarkers`·`retitle` · 2026-11-10 «같은 게임 두 줄» 정리로 ` (2)` 순번 규칙을 승계해 바꿨다 · `docs/report/0555`):
파일 표식 — 대괄호 태그·재다운로드 `[1]`·통신사 표기(`kt`·`KTF`·`lgt`·`skt`·`SKVM` — 통신사는 `platform` 이 따로 말한다)·
`에디트`/`수정판`/`추가다운완료`·파일 판 번호(`1.04`·`01.00.05`)·숫자 id 접두 — 는 `title` 에서 빼고(`+` 는 띄어쓰기로) 원 이름은 `fileTitle` 에 둔다.
`title` 에는 순번(` (2)`)도 판 라벨(` (작은화면)`)도 붙이지 않는다(검사기 거부).
- `game` = 통신사와 무관한 묶음 키(= 표식 뺀 이름). 통신사만 다른 이식판은 같은 `game` 이다 — 셸은 «게임 한 줄 = 파일 N개»로 묶는다.
  ★**한 게임에 표기는 하나다**(2026-11-22 · `docs/report/0560`): 정규화(`gameKey` = NFKC · 소문자 · 공백과 하이픈 제거 — 셸 `normalizeGameKey` 와 같은 식)하면 같은 이름은
  통신사와 무관하게 같은 `game`·`title` 을 쓴다. 정규화하면 같은데 `game` 이 갈리면 검사기가 거부한다.
  **대표 표기** = 그 묶음의 표기 가운데 ①대문자가 많은 것(`KBO`·`EX`) ②띄어 쓴 곳이 많은 것 ③하이픈이 적은 것 ④문자 코드 순으로 맨 앞.
  이름이 아예 달라 정규화로 못 만나는 같은 게임(통신사별 약칭 등)은 메타데이터로 확인한 뒤 `SAME_NAME_HAND` 가 `title` 을 맞춘다.
- `variant` = 같은 (platform, game) 묶음 안에서 파일을 가르는 짧은 라벨(뺀 표식 중 화면 크기, 없으면 판 번호 · 그 묶음에서 유일할 때만) 또는 `null`.
  혼자인 행은 늘 `null`. 파일 이름이 라벨을 잃은 판은 메타데이터(`DisplaySize`·`Ver`)에서 손으로 단다(`SAME_NAME_HAND`). (platform, title, variant) 는 라벨이 있을 때 유일하다 — 예외 없음.
  본체가 같은 재포장(설치 칸 AID 만 다른 파일)이 이미 라벨을 가진 판 옆에 있으면 그 행은 `null` 로 둔다(셸은 해시 라벨 `파일 #…` 로 보인다).
  같은 라벨을 둘이 나눠 갖게 하면 «다른 판에 같은 라벨» 오기를 검사기가 못 가른다(`docs/report/0560` §검수 뒤 고침).
  커밋된 `title`/`game`/`variant`/`sameTitle` 과 행 순서는 `retitle()` 이 `fileTitle` 에서 다시 만든 것과 같아야 한다(검사기 거부 — 손으로 고치지 말고 `SAME_NAME_HAND`·`SAME_GAME` 을 고친 뒤 `normalize`).
- `sameTitle` = 한 통신사 안에서 이름이 겹치는 행에만 실리는 판정: `same-game`(같은 게임의 다른 판 — 판올림·에디트·재다운로드 변형) ·
  `undetermined`(판정 전 — 셸은 같은 게임처럼 묶되 «확인 중»으로 보일 수 있다). 판정 근거는 아카이브 메타데이터(`__adf__`/`app_info`/`.msd` 의
  PID·이름·판·화면 크기, 항목 목록, 본체 jar 해시)뿐이다. **`different-game`(다른 게임이 같은 파일 이름)은 싣지 않는다** — 그 행은 `title`/`game` 자체를
  바른 이름으로 고친다(`SAME_NAME_HAND` · 이름의 출처를 주석에). 겹치는 이름에 `sameTitle` 이 없으면 검사기가 거부한다.
  이름이 닮았을 뿐인 다른 게임(후속작·외전·통신사 전용판)은 합치지 않는다 — 판정 표는 `docs/report/0555`·`0560`.
- **대표 행**: 같은 (platform, game) 안에서 ①status 좋은 순(playable > limited > not-yet) ②여섯 축 `ok` 수 많은 순 ③`changes` 많은 순 ④sha256 순으로
  내보내고, 셸은 묶음의 **첫 행**을 대표로 읽는다(`build` 가 `changes` 를 붙인 뒤 다시 정렬한다 · 커밋 파일의 어긋남은 검사기가 거부 —
  `node scripts/player-data.mjs normalize` 로 다시 맞춘다). 셸 가져오기의 정렬(platform → title)은 안정 정렬이라 이 순서를 지킨다.
- ★행은 지우지 않는다 — 매칭 키는 파일 내용 sha256 이고, 이용자의 파일이 어느 판이든 «미확인»이 되면 안 된다.

`changes` 의 `kind`·`pr` 과 `contentKey`·`fileTitle`·`game`·`variant`·`sameTitle`·`runtimeAdjustments`·`locked` 는 셸 가져오기가 요구하지 않는 **추가 필드**다(모르는 키는 무시된다).

★**`locked` — 여기서는 실행할 수 없는 잠긴 파일의 사유 코드**(2026-12-23 · 선택 칸 · `docs/report/0725`):
사유는 지금까지 `knownIssues_ko` 의 문장뿐이라 셸이 그 판을 부팅 전에 가리려면 sha256 표를 따로 들고 있어야 했다. 같은 판정을 코드로도 싣는다.
- 값 = 전수 조사의 잠김 판정(`scripts/playability-census.mjs` `lockVerdict`) 그대로: `drm`(본체 jar 자리에 암호화 컨테이너가 들어 있다 · 파일만 보고 정한다) ·
  `phone`(구매한 휴대폰 확인이 시작할 때 돌고 게임이 스스로 끝난다 · 실행해 보고 정한다). 문장은 종전대로 `knownIssues_ko` 에 한 줄이다(칸과 문장은 같은 판정에서 나온다).
- **칸이 없는 행 = 잠긴 파일이 아니다.** `false`·`null`·빈 문자열은 싣지 않는다(검사기 거부 — «없음»의 표기를 하나로).
- 잠긴 행의 `status` 는 늘 `not-yet` 다(전수 조사가 그렇게 낸다 · 다른 상태에 이 칸이 있으면 검사기 거부). ★거꾸로는 아니다 — `not-yet` 에는 엔진이 아직 못 그리는 판도 들어온다. 「실행할 수 없는 판」을 가리는 근거는 `status` 가 아니라 이 칸이다.
- 운영자가 한 판씩 잠금을 풀어 주면(`runtimeAdjustments` 의 `lock-lift`) 그 판은 스스로 끝나지 않으므로 다음 측정에서 이 칸이 빠진다(`import-rows` 가 칸을 넣고 뺀다).
- 지금 2행(`drm`)이다. 구매 확인 코드가 든 41행은 전부 실행되는 판이라 칸이 없다(2026-12-23 코퍼스 429행 대조).
- 기존 소비자: 셸 가져오기는 모르는 키를 검사하지 않고 그대로 통과시키므로(`...x`) 이 칸을 모르는 셸은 지금과 똑같이 동작한다. 셸이 이 칸을 읽는 일은 otterpebble 쪽 티켓 몫이다.

★**`runtimeAdjustments` — 그 파일을 실행할 때 엔진이 «이 한 판에만» 거는 조정**(2026-11-22 · 선택 칸):
디스크의 게임 파일은 고치지 않는다. 전부 엔진이 파일을 읽어 들인 뒤 메모리 안에서 걸리고, 행의 `sha256` 은 그대로 원본 파일의 것이다.
- 값(이 순서 · 중복 없음): `lock-lift`(구매 휴대폰 · 설치 인증 잠금을 통과시킨다) · `owner-file-skip`(꾸러미에 든 이전 주인의 설정 · 진행 저장 일부를 올리지 않는다) ·
  `owner-file-bytes`(이전 주인이 소리를 끈 설정의 1~4바이트를 «켬» 값으로 바꿔 올린다) · `orphan-flag`(짝이 되는 저장이 없는 «저장 있음» 표식을 올리지 않는다) ·
  `device-bound-save`(이전 단말의 메모리 주소가 박힌 저장을 올리지 않는다) · `local-server`(사라진 게임사 서버의 답을 엔진 안에서 만들어 준다 · 외부 통신 0) ·
  `display-size`(엔진 쪽 화면 크기를 그 판에 맞춘다) ·
  `stacked-save`(2027-01-01 · 엔진의 저장소 삭제가 듣지 않던 동안 저장할 때마다 뒤에 쌓인 그 판의 저장을, 켤 때 «저장소마다 가장 새 레코드 하나»로 접는다. 단위는 화면의 저장 자리가 아니라 저장소다 — 한 저장소(한 레코드)에 자리가 여럿 든 판이 있고, 그 판은 자리마다 비어 있지 않은 가장 새 것을 한 레코드로 한 번 합친다(`docs/report/0782`). 자리 밖에 스테이지마다 적힌 걸음 수도 같은 규칙이다 — 깬 적 없는 칸만 채운다(`0783`). 게임 파일이 아니라 이용자의 저장 레코드를 엔진 안에서 고친다. 접기 전의 레코드는 전부 저장 덩어리 안, 판이 닿지 못하는 자리에 남는다 · `docs/report/0772` · `0780`).
- **칸이 없는 행 = 한 판 전용 조정 없음.** 빈 배열은 싣지 않는다(검사기 거부 — «없음»의 표기를 하나로).
- 원천은 장부 `docs/contracts/runtime-adjustments.tsv` 하나다. `retitle()` 이 장부에서 다시 만든 값과 커밋된 값이 다르면 검사기가 거부한다 —
  손으로 쓰지 말고 장부를 고친 뒤 `normalize`. 장부 행은 지원 목록의 한 행(sha256 앞 12자 · platform · title)을 가리켜야 하고 도입 근거(`basis`)가 비면 거부된다.
  장부와 엔진 표가 같은지는 `cargo test` 가 본다(`test-utils/src/ledger.rs`).
- ★범위: 표식은 «그 행의 파일»(지원 목록의 꾸러미 zip)에 대한 것이다. jar 해시로 고르는 조정은 zip 꾸러미로 올렸을 때만 걸리고 같은 게임을 맨 `.jar` 로 올리면 걸리지 않는다.
  AID 로 고르는 `local-server` 는 맨 `.jar` 면 파일 이름이 AID 와 같을 때만 걸린다. 행별 범위는 장부의 `scope` 열.
- 전 타이틀에 걸리는 일반 구현(KTF 범용 훅 등)은 이 칸에 넣지 않는다 — 장부 머리 주석의 «메모리에 올린 게임 코드» · «참고» 절.
- 기존 소비자: 셸 가져오기는 모르는 키를 검사하지 않고 그대로 통과시키므로(`...x`), 이 칸을 모르는 셸은 지금과 똑같이 동작한다. `status` 와 축은 이 칸과 무관하다. 셸 표시는 otterpebble 쪽 티켓 몫이다.

★**`contentKey` — 묶음 껍데기가 달라도 같은 «게임 내용 지문»**(2026-11-22 · 선택 칸 · `docs/report/0567`):
이용자는 파일을 각자 구해 온다. 같은 게임이어도 다시 묶은 zip 이면 `sha256` 이 달라 목록에서 못 찾는다 — 그 파일을 알아보는 둘째 키다. 행의 정체성은 여전히 `sha256` 이다.
- 값 = `zip:<32hex>` — 엔진이 그 꾸러미에서 골라 실행하는 **본체 jar 의 MD5**(엔진의 한 판 전용 조정 표가 쓰는 바로 그 키 · 장부 `key` 열). jar 하나만 올린 파일은 `jar:<32hex>` 로 접두가 다르다.
  통신사 꾸러미가 아닌 zip 이 jar 하나를 감싼 것(내려받은 jar 와 jad 를 한 묶음으로 올린 꼴)도 그 jar 를 그대로 올린 것과 같은 `jar:<32hex>` 다(2026-12-25 · 규칙 = 엔진 계약 `identifyNote` 의 «감싼 jar»).
  꾸러미에 그 jar 가 없으면 `null`(그 파일은 부팅도 못 한다). 지금 429행은 전부 `zip:` 이다.
  KTF 꾸러미의 본체는 로더가 얹는 자리에서 찾는다 — `P/`·`p/` 는 뿌리에 얹히므로 `P/<AID>.jar` 도 본체이고, 뿌리에 든 같은 jar 와 값이 같다(2026-12-23 · `docs/report/0726` · 그 전에는 뿌리의 이름만 봐서 실행되는 묶음에 `null` 이 나왔다).
- ★**같은 게임 알아보기용이다 · 무결성·보안 판정에 쓰지 않는다.** MD5 는 일부러 맞춘 충돌을 막지 못한다 — 지문이 같다는 것은 «목록의 그 게임과 본체가 같아 보인다»까지이고, «변조되지 않았다»·«안전하다»의 근거가 아니다.
- **같다고 보는 것**: zip 항목 순서 · 압축 방식 · 시각 · 감싼 폴더(엔진 `extract_zip` 이 이미 벗겨 읽는다) · 꾸러미 설명 파일(`__adf__`·`app_info`·`.msd`) · 이전 주인의 저장과 설정 · 내려받은 부속 파일.
  **다르다고 보는 것**: 본체 jar 의 한 바이트 · 담긴 방식(통신사 zip 꾸러미냐 맨 jar 냐 — jar 하나만 감싼 zip 은 맨 jar 쪽이다).
- 왜 부속 파일과 설명 파일을 뺐나(코퍼스 429행 실측): 본체 jar 가 같은 묶음 21개(42행) 가운데 지원 상태가 갈리는 묶음은 0이다. 설명 파일까지 넣으면 9묶음, 전 파일을 넣으면 8묶음만 남는다 —
  남의 폰에서 뜬 덤프는 저장 파일이 달라 전 파일 지문으로는 거의 못 알아본다. 설명 파일이 다른 12묶음은 전부 설치 칸 식별자(AID 와 거기서 파생된 칸)만 달랐다.
- ★한계(소비자가 알아야 할 것): 지문이 같아도 **행의 측정이 그대로 옮겨 가는 것은 아니다.** ①AID 로 거는 `local-server` 는 설명 파일의 AID 가 달라지면 걸리지 않는다
  ②부속 파일(이전 주인의 저장 · 내려받은 데이터)이 다르면 시작 상태가 다를 수 있다 ③`jar:` 로 올린 파일은 설명 파일 없이 뜨고 zip 에서만 거는 조정(장부 `scope` 가 `zip` 인 행)이 걸리지 않는다 —
  그래서 접두가 달라 꾸러미 행과 같은 값이 되지 않는다(`:` 뒤 32자가 같으면 «같은 본체를 꾸러미 없이 올린 것»이다).
  한 지문을 여러 행이 나눠 갖는다(지금 21개). 그 행들의 `status` 가 갈리면 지문만으로 상태를 정할 수 없다 — `node scripts/player-data.mjs` 가 그 묶음을 출력한다(지금 0).
- 엔진 쪽 같은 값: wasm `identify(filename, data).contentKey`(`docs/contracts/featurephone-engine-contract.json` `identifyNote`). 계산은 `wie_identify::identify` 한 곳이고 이 칸도 그 함수가 낸 값이다.
- **손으로 쓰지 않는다.** `node scripts/content-key.mjs write` 가 로컬 코퍼스의 파일에서 써 넣는다(게임 파일을 읽으므로 로컬 전용). 검사기는 ①형식 ②커밋된 목록의 모든 행에 칸이 있는지
  ③장부의 `scope` 가 `zip` 인 행의 `key` 와 그 행의 지문이 같은지(게임 파일 없이 CI 에서 본다 · 지금 40행)를 거부 조건으로 본다. 파일과 맞는지 전수 대조는 `node scripts/content-key.mjs check`(로컬).
- 기존 소비자: 모르는 키는 그대로 통과하므로(`...x`) 이 칸을 모르는 셸은 지금과 똑같이 동작한다. 셸이 이 칸으로 파일을 알아보는 일은 otterpebble 쪽 티켓 몫이다.

★**`knownIssues_ko` 와 `playTips_ko` 를 가른다**(2026-10-09):
- `knownIssues_ko` = **안 되는 것**(빠진 소리·막히는 지점·서버 벽 등). 셸은 «알려진 문제»로 보인다. `playable` 이 아닌 행은 ≥1 줄(검사기 거부).
- `playTips_ko` = **게임은 정상이고, 이렇게 하면 앞으로 나아간다**는 이용자 안내(직접 잰 진행 요령 · `docs/report/0469`·`0482`).
  선택 필드 — 요령이 없으면 **키를 생략**한다(빈 배열은 검사기가 거부: «없음»의 표기를 하나로). 등급·축과 무관하다.
- 원천은 전수 조사의 `HAND_TIP`(`scripts/playability-census.mjs`)이다 — 재생성해도 요령이 «알려진 문제»로 돌아가지 않는다.
  잠김·통신망 벽 행은 그 안내 한 줄뿐이라 요령을 싣지 않는다.
- ★문제를 적고 «이렇게 하면 넘어간다»를 덧붙인 줄(예: 껐다 켜야 시작되는 타이틀)은 **문제**다 — `knownIssues_ko` 에 둔다.
- 셸이 이 키를 그리기 전에는 요령이 화면에서 빠진다(모르는 키는 무시) — 셸 표시는 otterpebble 쪽 티켓 몫이다.

### 등급 술어 — 무엇을 봤으면 그 등급인가

축(전수 조사 `judge()` · 정본 서술 `docs/report/0321`). 프로브 A = 27키 주입 30초, B = 키 없이 30초.

| 축 | `ok` | `no` | `unknown` |
|---|---|---|---|
| boot | A·B 중 하나라도 그렸다, 또는 A 가 실패하지 않았다 | 둘 다 한 장도 못 그리고 A 실패 | – |
| render | 두 가지 색 이상인 화면이 한 장이라도 있다 | 한 색뿐(uniform) 또는 그린 적 없음 | – |
| input | A 에 B 가 한 번도 안 보인 화면이 있다(키가 화면을 바꿨다) | 없다, 또는 키 입력 중 panic | 앞 두 축이 ok 가 아니다 |
| longplay | 600초 반복 키 조작을 끝까지 했고 실패 줄이 없다 | 실패(또는 30초 안에 그린 뒤 오류) | 앞 셋이 ok 가 아니라 재지 않았다 · 또는 게임이 600초 전에 스스로 끝났다(전수 도구 값 `short` → 가져오기가 `unknown` 으로 옮긴다 · 2026-11-22~) |
| sound | 이벤트가 든 재생이 엔진 → 싱크까지 왔다 | 30초 안에 한 번도 없다 | 부팅 안 됨 |
| speed | 늦음 비율 ≥ 0.9(헤드리스 하한, 또는 브라우저 2회가 서로 10% 안) | 브라우저 2회가 서로 10% 안이고 < 0.9 | 그 밖 — 헤드리스 하나로는 «느림»을 판정하지 않는다(부하 속 측정은 하한) |

| progress(선택 · **공개 값 `ok`·`stuck`**) | `ok`: 진도 정책 키로 N분 조작하는 동안 마지막 1/3 안에 새 화면(16×16 휘도 지문)이 나왔다(정책 v2 = 새 화면이 60초 없을 때만 뒤로·오른쪽 소프트키·다음 항목을 섞는다 · 2026-10-02~) | `stuck`: 마지막 1/3 동안 새 화면 0 — 짝 재측 2회가 같을 때만(실행 FAIL 도 `stuck`) · 또는 아래 «눈 확인 되풀이» 예외 | 키 없음 — 재지 않았다(대부분) |

등급 = `playable`: boot·render·input·longplay 넷 다 `ok` · `limited`: boot·render 만 `ok` · `not-yet`: 그 밖.
★예외 하나 — **통신망 벽**(전수 도구 `netWall`): 30초 프로브 A 에서 접속을 200회 이상 되풀이한 타이틀(옛 통신사 서버 없이는 못 넘어간다 · `docs/report/0432` · 횟수는 프로브 전체 stderr 의 접속 줄 수 `net_connects` — 2026-10-04 전에는 마지막 200줄만 셌다 · `docs/report/0433`)은 넷이 `ok` 여도 `limited` 이고, `knownIssues_ko` 는 그 안내 한 줄뿐이다(`docs/report/0416`).
횟수로 안 잡히는 서버 벽(한 번 묻고 실패해 같은 질문으로 도는 타이틀)은 프레임·stderr 로 확인한 뒤 sha 로 하나씩 적는다(`NET_HAND` · 같은 처리 · 문장은 그 벽의 것 · `docs/report/0445`).
★`playable` 은 «키를 눌러 화면이 바뀌고 10분 조작에서 안 멈췄다»까지다 — 사람이 끝까지 해 본 것이 아니다.
★측정 안 한 축은 `unknown` 이다. 추측으로 올리지 않는다.

가져오기(`player-data.mjs import`)가 전수 조사의 축 어휘를 계약 어휘로 바꾼다:
`ok→ok` · `n/a→unknown` · `fail`·`none`·`uniform`·`error`·`silent`→`no`(여섯 축). progress 만 `ok→ok` · `stuck`·`error`→`stuck` · `n/a`→키 없음.
`progress` 는 **선택 축**이다 — 전수 조사가 잰 행에만 실리고(`n/a` 면 키 없음), 셸 가져오기는 여섯 축만 검사하며 나머지 키는 그대로 통과시킨다(otterpebble `compat-import.mjs` 의 `...x`). ★값 어휘가 여섯 축과 **다르다** — 셸 `PROGRESS_UI`(otterpebble `lib/compat.ts` · #1244)는 `ok`·`stuck` 만 그리고 모르는 값은 칸을 숨기므로, `no` 로 실으면 막힌 행만 사라져 «좋은 쪽만 보이는» 표시가 된다. 그래서 `stuck` 을 그대로 싣는다(`scripts/player-data.mjs` 의 `EXTRA_AXIS_VALUES`). 레시피(제목별 키)로 잰 결과는 원칙적으로 싣지 않는다 — 이 축의 정의는 «정책 키». ★예외 하나(2026-10-10 · `docs/report/0502`): 그 레시피를 이용자 문장으로 옮긴 `playTips_ko` 가 **같은 행에 함께 실리고**, 레시피 접두 + 정책 키 판의 짝(P·P2)이 **둘 다** `ok` 이며, 두 판의 마지막 1/3 화면을 사람이 놀이로 확인했을 때만 `ok` 를 싣는다 — 요령을 따라 하는 이용자에게 참인 배지다. 화면 새로움은 커서·창 깜박임을 진행과 못 가르므로(0502 §1 실측: 레시피 P `ok` 19 중 7 이 메뉴·창·커서) 눈 확인 없이 레시피 `ok` 를 싣지 않는다. ★예외 둘(2026-11-06 · `docs/report/0552`) — **눈 확인 되풀이**: 정책 키 판(레시피 0)에서 도구 값이 `ok` 여도(P `ok`, 또는 P `stuck` 에 P2 `ok`), t380~t600 화면을 사람이 봤을 때 **같은 상태의 되풀이**(같은 창·같은 대사·같은 위치를 오가고 재화·날짜·시계 변화 0)면 `stuck` 을 싣는다. 그 회차 문서에 행마다 **증적 화면 경로**를 적어야 한다 — 경로 없는 `stuck` 유지는 이 예외가 아니다. 그 행은 전수 도구의 `EYE_STUCK` 에 sha 로 적는다(2026-12-07~ · `docs/report/0687` — 그 전에는 «그 행을 가져오지 않는 것»으로만 지켜져, 다시 가져오면 `ok` 로 돌아갔다). ★좁게 쓴다: 이 예외는 `ok` → `stuck` 한 방향뿐이고, 눈으로 진행(재화·날짜·장소 변화)이 하나라도 보이면 도구 값 `ok` 를 뒤집지 않는다. 도구 값 `stuck` 을 눈으로 `ok` 로 올리는 데는 쓰지 않는다. 이유는 레시피 예외와 같다 — 화면 새로움은 커서·창 깜박임을 진행과 못 가르고, 상점 «잔액 부족» 루프를 «진행됨»으로 알리면 공개 값이 거짓이 된다.
등급(`status`)에는 넣지 않았다. `partial` 은 지금 아무 측정도 내지 않는다.

## 2. `updates.json` — 한 항목 한 파일

원천 = `docs/player-updates/<YYYY-MM-DD>-<slug>.json`. 한 파일에 쌓으면 형제 PR 이 전부 충돌한다(`STATE.md` 가 적어 둔 병).
YAML 이 아니라 JSON 인 이유: 파서 의존을 새로 들이지 않는다(node 표준만).

```
{ date: "YYYY-MM-DD"(= 파일 이름 앞 10자), kind: "new-support"|"fix"|"improvement"|"sound"|"speed",
  titles: [compat.json 의 sha256…](빈 배열 = 특정 게임이 아닌 전체 소식),
  summary_ko: 쉬운 한국어 1~2문장, pr: "https://github.com/Jun025/wie/pull/<n>",
  enginePin?: 40hex }
```

- `summary_ko` 에 `—―–·・ㆍ‧∙•` 를 쓰지 않는다 — 셸 사이트 문구 래칫(otterpebble `scripts/user-copy-glyph-check.mjs`)이 거부하고 가져오기가 파일째 막힌다. `player-data.mjs` 가 검사한다.
- `enginePin` 을 생략하면 빌드가 **그 파일을 main 에 들여온 first-parent 커밋**(= 머지)으로 채운다. 그래서 새 항목은 고친 PR 안에서 함께 쓰면 된다.
  못 채우면(아직 main 에 없음) 그 항목은 이번 빌드에서 빠진다 — 지어낸 핀으로 싣지 않는다.
- 빌드 산출: `{ schema: 1, generatedAt, wieHead, entries: [{ id(파일 이름), …위 필드, enginePin }] }` 날짜 최신 먼저.
- 게임별 `compat.json.changes` 는 **이 파일들에서 파생**한다(원천은 하나). `titles: []` 항목은 소식 피드에만 나온다.
- ★`build` 는 **산출물 전체**를 셸 가져오기와 같은 규칙으로 다시 잰다 — `compat.json` 의 `changes[].enginePin` 은 40hex 또는 null, `updates.json` 의 `wieHead`·`enginePin` 은 40hex. 하나라도 어기면 **아무것도 쓰지 않고 실패**한다(셸은 위반 1건에 파일 전체를 거부하므로, 거부될 데이터를 릴리스에 싣지 않는다). 2026-09-29 `git log --diff-merges` 가 패치를 함께 켜 핀 자리에 `+}` 가 실렸고 셸이 compat 35건·updates 18건 위반으로 둘 다 버렸다.

## 3. 배달

`publish-artifact.yml` 이 엔진 릴리스 `engine-<sha>` 에 `compat.json`·`updates.json` 을 wasm·glue 와 함께 올리고,
`client_payload.publicData = { compatUrl, compatSha256, updatesUrl, updatesSha256 }` 를 싣는다
(최상위 키 10개 제한 때문에 한 객체로 묶었다). 셸 수신부가 wasm 과 같은 방식(URL + sha256 대조)으로 받는다.
데이터만 바뀌면 릴리스가 자동으로 안 돈다(경로 필터가 엔진 파일만 본다) — 다음 엔진 릴리스에 실리거나 `workflow_dispatch` 로 보낸다.

## 4. 갱신

- 전수 조사를 다시 돌린 뒤: `node scripts/player-data.mjs import <report 가 쓴 compat.json>` → `node scripts/content-key.mjs write`(가져오기는 `contentKey` 를 만들지 않는다 — 없으면 검사기가 거부) → `node scripts/content-key.mjs check` → 커밋.
  ★`check` 는 로컬에서만 돌고(게임 파일을 읽는다), 빼먹으면 CI 가 대신 잡지 못한다: CI 가 사실과 대조하는 지문은 장부(`docs/contracts/runtime-adjustments.tsv`)에 `scope` 가 `zip` 으로 오른 꾸러미뿐이다
  (몇 개인지: `awk -F'\t' '$8=="zip"{print $3}' docs/contracts/runtime-adjustments.tsv | sort -u | wc -l` · 전체 행 수는 `node scripts/player-data.mjs` 의 `titles`). 그 밖의 행은 형식만 맞으면 통과한다 —
  끝 글자를 바꿔도, `null` 로 바꿔도, **다른 행의 지문으로 바꿔치기해도 rc=0** 이다(다른 게임이 같은 게임으로 읽히는 형상 · 2026-11-22 검수 실측). 그 행들을 지키는 것은 `check` 뿐이다.
- **목록에 없던 파일을 새 행으로 넣을 때**(2026-12-26 · `scripts/intake-verify.mjs` 가 묶음마다 남긴 행 초안 `compat-row.json` · `docs/report/0745`):
  `node scripts/player-data.mjs add-rows <compat-row.json>...` → `node scripts/content-key.mjs write` → `node scripts/content-key.mjs check` → `node scripts/player-data.mjs` → 커밋.
  `import`(전수 조사 한 벌로 목록을 통째로 바꾼다)와 `import-rows`(이미 있는 행만 다시 잰 값으로 바꾼다)는 그대로이고, 새 행은 이 명령으로만 들어온다. 초안을 손으로 `compat.json` 에 붙이지 않는다.
  - **전부 아니면 0**: 초안 하나라도 거부되면 아무것도 쓰지 않는다(rc 1 · 사유는 sha256 앞 12자로 가리킨다). 이미 있는 판(같은 `sha256`) · 같은 초안 두 번 · 행의 키 12개 밖의 키 · 빈 배열이 아닌 `changes` · 검사기(`validateCompat`)가 거부하는 값은 전부 거부다.
    쓸 때는 옆의 `compat.json.tmp` 에 다 쓴 뒤 이름을 바꾼다 — 쓰다가 끊겨도 목록은 그대로다(`import-rows` 도 같다).
  - **이름은 `fileTitle` 만 읽는다.** 초안의 `title`·`game`·`variant` 는 읽지 않고 여느 행처럼 `retitle()` 이 `fileTitle` 에서 다시 만든다. 정규화(`gameKey`)해서 같은 이름의 묶음이 목록에 있으면 그 묶음의 표기를 따른다.
  - **`fileTitle` 은 이용자가 올린 파일에서 나온 글이고 목록은 공개 화면이다 — 그대로 받거나 거부하고, 고쳐 쓰지 않는다**(`fileTitle` 은 «파일이 적은 이름»의 기록이다). 거부: 빈 이름 · 파일 표식뿐인 이름 ·
    40자(코드 포인트 · 지금 목록의 가장 긴 이름은 16자) 초과 · 제어 문자와 서식 문자(방향 뒤집기 · 폭 없는 글자) · 미배정/사용자 영역 · 짝 잃은 서러게이트 · 줄 나눔 문자 · `U+FFFD`(다른 문자셋으로 풀린 흔적) ·
    화면에 아무것도 안 보이는 글자(`Default_Ignorable_Code_Point` — 한글 채움 문자 · 이형 선택자 등 — 와 `U+2800`; 이름 전체든 가운데든 끝이든) · `<` · `>`(제목을 `<script>` 안에 싣는 화면이 그 글자에서 닫힌다) ·
    앞뒤 공백 · 겹친 공백 · `U+0020` 이 아닌 공백. 거부된 이름은 사람이 파일의 설명 파일을 보고 초안의 `fileTitle` 에 적는다.
  - **목록에 있던 행은 한 바이트도 바뀌지 않는다**(자리만 `retitle()` 의 순서대로 밀린다). 새 파일이 기존 행을 바꾸게 되는 초안은 거부된다 — ⑴같은 통신사의 같은 이름이라 기존 행에 `sameTitle` 이 붙거나 `variant` 가 바뀌는 경우:
    두 파일을 위 §1 `sameTitle` 의 근거로 견준 뒤 `--regroup` 을 준다(그 두 칸만 움직이고, 움직인 행을 출력한다). ⑵새 파일의 표기가 묶음의 대표 표기를 바꾸는 경우: `SAME_NAME_HAND` 에 그 파일의 `title` 을 목록의 표기로 적는다(`--regroup` 으로도 안 열린다).
  - **`contentKey` 가 목록의 행과 같은데 이름이 다르면 거부다** — 본체가 같으면 같은 게임이고(지금 지문을 나눠 갖는 묶음 가운데 `game` 이 갈리는 것은 0), 파일이 적은 이름으로 그것을 가르지 않는다. `SAME_NAME_HAND` 로 이름을 맞춘다.
  - 초안의 `contentKey` 는 검수 때 엔진이 낸 값이다. 뒤따르는 `write` 가 파일에서 다시 쓰고 `check` 가 대조한다 — 둘 다 코퍼스에 없는 행의 파일을 intake 묶음(`~/.local/share/fp-intake/<sha256>/game.bin` · `--intake <dir>` 또는 `WIE_INTAKE_ROOT`)에서 그 자리에서 읽는다(묶음 밖으로 옮기지 않는다).
    묶음에는 파일 이름이 없고 엔진은 이름으로 담긴 방식을 읽는다 — 행이 이미 가진 지문을 엔진이 그대로 내는 이름(`.zip` 먼저 · 다음 `.jar`)으로 읽는다. 접두로는 못 가른다(jar 하나를 감싼 zip 도 `jar:` 다).
  - 커밋된 `generatedAt`·`enginePin` 은 건드리지 않는다(위 §1).
- 게임 동작을 바꾸는 PR: 항목 파일 1개를 같은 PR 에 넣는다(`AGENTS.md` §Landing paperwork).
- ★main 을 머지한 브랜치가 그 «머지 전» 측정으로 compat.json 을 다시 쓰면 받은 행이 옛 값으로 되돌아간다 — `node scripts/check-compat-revert.mjs`(`contract` 잡)가 red 로 낸다. 의도한 되돌림은 그 PR 의 worklog `intendedCompatReverts: ["<sha12>:<필드>"]` 로만 통과한다.
