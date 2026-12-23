## [2026-12-23] 웹 화면이 테마마다 색 구성을 선언한다 — 라이트 테마는 `light only`, 선언이 없던 두 자리는 `dark` (wie-web-safari-adaptive-dark-audit)

**무엇을**: 웹 서비스(`web/` · 인증 메일 착지 페이지)의 모든 테마 상태가 자기 색 구성을 선언하게 했다. 라이트 테마는 `color-scheme: light` 에서 `light only` 로, 선언이 없던 «속성 없음» 상태와 인증 착지 페이지는 `dark` 로. 브라우저 상단 색(`theme-color`)을 새로 넣고 테마를 바꿀 때 따라가게 했다. 플레이어 안에서 바꾼 테마가 머리의 토글에 반영되지 않던 것을 고쳤다. 화면 24줄 × 항목을 표로 조사했다(§3).

**왜**: Safari 27.3 의 적응형 다크모드는 밝은 페이지의 색을 스스로 어둡게 바꾼다. `color-scheme: light` 는 그것을 막지 못하고 `light only` 가 막는다(원문 §1). 종전 선언으로는 라이트 테마를 고른 이용자의 화면이 우리가 정하지 않은 색으로 바뀔 수 있었다.

**사용자 영향**: 라이트 테마를 고른 이용자는 Safari 가 그 기능을 켜도 우리가 정한 라이트 팔레트를 그대로 본다(선언 기준 — 아래 ★). 주소창 · 상태바 색을 따르는 브라우저에서는 그 색이 화면 맨 위와 같아진다. 플레이어에서 테마를 바꾸고 나오면 머리의 해 · 달 단추가 지금 테마와 맞는다.

- 시작점 `origin/main` `09abf0217`.
- ★**실물 미확인.** 이 맥은 Safari 27.0 · 시뮬레이터 iOS 27.0 이라 적응형 다크모드를 켤 수 없다. 아래의 판정은 전부 «선언값(계산된 `color-scheme`)»과 Chromium 캡처다. 캡처는 «적응형 다크모드에서 확인했다»가 아니다. 스크립트는 변환 여부를 볼 수 없으므로(`getComputedStyle` 은 원래 색을 준다) 이 시험이 green 이어도 실물 확인은 따로 남는다.
- 팔레트 · 레이아웃은 바꾸지 않았다. 엔진은 만지지 않았다.

### 1. 읽은 규칙

원문: WebKit 「Introducing Adaptive Dark Mode」 · 실측 글(azukiazusa.dev, Safari 27.4).

- 다크 지원을 선언한 페이지와 이미 어두운 페이지는 그대로 둔다. 밝은 페이지는 바꾼다.
- 막는 선언은 `light only` 다(`<meta name="color-scheme">` 또는 CSS · 요소 단위 가능). 실측 글에서 `light` 만 선언한 페이지는 그대로 어두워졌다.
- 선언은 HTML 머리나 `:root` 에 두고, 나중에 스크립트로 끼워 넣지 말라고 한다.
- 바뀔 때 `<canvas>` 는 그대로 남고, SVG 는 색이 바뀌고, `mix-blend-mode` · `mask` 는 꺼질 수 있다. `prefers-color-scheme` 은 OS 값만 말한다.
- 두 글 모두 `theme-color` 는 다루지 않는다.

### 2. 선언 — 전 · 후

| 상태 | 전(`09abf0217`) | 후 |
|---|---|---|
| 속성 없음(번들이 돌기 전의 페이지) | 선언 없음 — 바탕은 다크 토큰인데 `color-scheme` 은 `normal` | CSS `:root { color-scheme: dark }` + `index.html` 의 `<meta name="color-scheme" content="dark">` |
| `data-theme="dark"` | `dark` | `dark`(그대로) |
| `data-theme="light"` | `light` — 막지 못한다 | `light only` |
| 인증 메일 착지 페이지(`functions/api/auth/verify.js` · 다크로 그린다) | 선언 없음 | `<meta name="color-scheme" content="dark">` |
| `theme-color` | 없음(4곳 모두) | 앱: `surface` 토큰 값(다크 `#0f172a` · 라이트 `#ffffff`) · 착지 페이지: `#0f172a` |

- 머리의 `<meta>` 는 정적 기본값(다크)이다. 저장된 테마가 라이트면 번들이 `data-theme` 을 찍고, 그때 CSS 의 `light only` 가 `:root` 에서 메타를 덮는다. 어느 순간에도 «선언 없음»인 상태가 없다. `applyTheme()`(`web/src/hooks/useTheme.ts`)이 메타 두 개도 같은 값으로 맞춘다.
- CSP 가 `script-src 'self'` 라 인라인 스크립트로 첫 페인트 전에 테마를 찍을 수 없다. 라이트 테마 이용자가 첫 순간 다크 바탕을 잠깐 보는 것은 종전과 같다(이 회차에서 바꾸지 않았다).
- `theme-color` 의 값은 스크립트에 적지 않았다. `--color-surface` 를 읽어 넣는다 — 색을 두 곳에 적으면 한쪽이 낡는다. `index.html` 의 `#0f172a` 한 곳만 글자로 남고, 시험이 그 값을 실제 칠해진 색과 견준다.
- **테마 상태가 둘이었다.** `App` 과 `Player` 가 각각 `useTheme()` 을 불러, 플레이어에서 테마를 바꾸고 나오면 `App` 의 상태는 옛 값이었다(머리 단추의 그림과 실제 테마가 어긋나고, 첫 누름이 아무 일도 하지 않는다). `App` 하나가 갖고 플레이어는 props 로 받는다.

### 3. 화면 × 항목

화면 목록은 라우터가 없어 코드에서 뽑았다:

```sh
/usr/bin/grep -n -o -E 'type View = [^;]+|<Overlay title=[^ >]+|status === "[a-z]+"|\{error && <ErrorPanel|kind === "(inquiry|report)" &&|if \(!?user\) \{|page\("[^"]+"' web/src/App.tsx web/src/components/*.tsx functions/api/auth/verify.js | sort -u
```

`View` 5개(라이브러리 · 세이브 동기화 · 문의·신고 · 도움말 · 서비스 정보) × 로그인 여부, `Overlay` 4종(계정/재설정 · 메뉴 · 탭 내용 · 키 설정), 플레이어 상태 4개(불러오는 중 · 실행 · 종료 · 오류), 착지 페이지 2종.

**전 화면 공통**(소스 전체를 `LC_ALL=C /usr/bin/grep -a -r -F -c` 로 센 값): `<img>` 0 · `<svg>` 0 · `<iframe>` 0 · `<table>` 0 · `<select>` 0 · 차트 0 · 배경 이미지(`url(`) 0 · 그라디언트 0 · `mask` 0 · `mix-blend-mode` 0 · `prefers-color-scheme` 0 · `<canvas>` 1(게임 화면). 로고는 글자(「WIE/web」)이고 아이콘은 전부 글자와 이모지다. 스크롤바 · 체크 상자 · 라디오 · 파일 고르기 단추 · 슬라이더는 브라우저 기본 모양이라 선언한 색 구성을 따른다(캡처에서 테마마다 맞게 나온다). 색은 토큰(`surface` · `surface2` · `edge` · `fg` · `fg-dim` · `accent`)이고, 상태색(초록 · 노랑 · 빨강)은 `text-*-700 dark:text-*-200` 처럼 테마 짝이 있다 — 짝 없는 진한 글자색 0.

판정 기호: ○ 맞다 · △ 관찰(아래 주) · — 그 화면에 없다. «선언»과 «상단 색»은 §4 의 시험이 앱 전체에서 잡으므로 화면마다 같다(○).

| # | 화면(캡처 이름) | 머리 | 본문 면 | 버튼 | 입력 · 선택 | 목록 | 다이얼로그 · 시트 | 토스트 | 빈 · 로딩 · 오류 | 아이콘 | canvas |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | 라이브러리 · 빈(`library-empty`) | ○ | ○ | ○ | ○ 숨은 파일 입력 | ○ 빈 문구 | — | — | ○ 빈 | ○ | — |
| 2 | 라이브러리 · 막힌 파일(`library-rejected-toast`) | ○ | ○ 노랑 알림 | ○ | ○ | ○ | — | ○ 오류 | ○ 오류 알림 | ○ | — |
| 3 | 라이브러리 · 기기 게임(`library-local-game`) | ○ | ○ 용량 막대 | ○ 실행 · 삭제 | ○ | ○ | — | ○ 완료+오류 | — | ○ | — |
| 4 | 라이브러리 · 로그인(`library-logged-in`) | ○ | ○ 초록 보관함 · 막대 | ○ | ○ 체크 상자 | ○ 선택 줄 | — | — | — | ○ | — |
| 5 | 세이브 동기화 · 비로그인(`cloud-logged-out`) | ○ | ○ 점선 안내 | — | — | — | — | — | ○ 빈 | ○ | — |
| 6 | 세이브 동기화 · 로그인(`cloud-logged-in`) | ○ | ○ 막대(빨강 구간) | ○ 되돌리기 · 삭제 | — | ○ | — | — | — | ○ | — |
| 7 | 문의 · 비로그인(`inquiry-logged-out`) | ○ | ○ | ○ 탭 | — | — | — | — | ○ 빈 | ○ | — |
| 8 | 권리 침해 신고 양식(`inquiry-report-form`) | ○ | ○ 환경정보 `pre` | ○ | ○ 글 · 긴 글 · 라디오 · 체크 · 파일 | — | — | — | — | ○ | — |
| 9 | 문의 · 로그인(`inquiry-logged-in`) | ○ | ○ | ○ | ○ 글 · 긴 글 · 파일 | ○ 내역 | — | — | — | ○ | — |
| 10 | 도움말(`help-logged-out`) | ○ | ○ | — | — | ○ 키 표(grid) | — | — | — | ○ | — |
| 11 | 서비스 정보(`info-logged-out`) | ○ | ○ 카드 4 | ○ 링크 | — | ○ | — | — | — | ○ | — |
| 12 | 계정 · 로그인 양식(`account-login`) | ○ 시트 머리 | ○ | ○ | ○ 이메일 · 비밀번호 | — | ○ 가림막 `black/50` | — | — | ○ | — |
| 13 | 계정 · 가입 · 불일치(`account-register-mismatch`) | ○ | ○ | ○ | ○ 초점 테두리 | — | ○ | — | ○ 빨강 글 | ○ | — |
| 14 | 계정 · 재설정 메일(`account-forgot`) | ○ | ○ | ○ | ○ | — | ○ | — | — | ○ | — |
| 15 | 계정 · 새 비밀번호(`account-reset`) | ○ | ○ | ○ | ○ | — | ○ | — | — | ○ | — |
| 16 | 계정 · 로그인됨(`account-logged-in`) | ○ | ○ 이 기기 카드 | ○ | ○ 별칭 입력 | ○ 기기 | ○ | — | — | ○ | — |
| 17 | 플레이어 · 불러오는 중(`player-loading`) | — | ○ `surface/70` 덮개 | ○ 키패드 | — | — | — | — | ○ 로딩 | ○ | ○ 빈 화면 |
| 18 | 플레이어 · 실행(`player-running`) | — | ○ | ○ △2 | — | — | — | — | — | ○ | △1 |
| 19 | 플레이어 · 종료(`player-exited`) | — | ○ | ○ | — | — | — | — | ○ 종료 알림 | ○ | ○ |
| 20 | 플레이어 · 오류(`player-error`) | — | ○ 빨강 알림 | ○ | — | — | — | — | ○ 오류 | ○ | ○ |
| 21 | 플레이어 · 음량(`player-volume`) | — | ○ | ○ | ○ 세로 슬라이더 | — | ○ 팝오버 | — | — | ○ | ○ |
| 22 | 플레이어 · 키 설정(`player-keyremap`) | ○ 시트 머리 | ○ | ○ | — | ○ 키 표 | ○ | — | — | ○ | ○ 가림막 아래 |
| 23 | 플레이어 · 메뉴 · 도움말 시트(`player-menu` · `player-overlay-help`) | ○ | ○ | ○ | — | ○ | ○ | — | — | ○ | ○ 가림막 아래 |
| 24 | 인증 완료 · 실패 페이지(`verify-ok` · `verify-fail`) | — | ○ `#0f172a` | ○ 링크 단추 | — | — | — | — | ○ | ○ 이모지 | — |

**관찰(고치지 않았다 — 이 기능 · 다크 화면의 어긋남이 아니다)**

- △1 **라이트 테마에서 흰 바탕 게임 화면의 가장자리가 지면과 구분되지 않는다.** canvas 는 바탕이 투명하고 둘레는 `surface`(라이트에서 흰색)다. 캡처 `player-running--*--theme-light` 에서 픽스처가 그린 흰 띠가 지면과 이어져 화면 모서리가 파인 것처럼 보인다. 다크 테마에서는 검은 화면도 남색 지면과 구분된다. canvas 가 영역을 채우고 `object-fit: contain` 으로 그림만 줄이므로 요소에 테두리를 둘러도 그림을 따라가지 않는다 — 고치려면 canvas 의 크기를 정하는 방식을 바꿔야 해서 이 회차(레이아웃 무변경)에 넣지 않았다. 후속 제안 1건(worklog).
- △2 **통화 · 종료 · OK 키의 채움색이 먹지 않는다(양 테마 같다).** `GameButton` 의 기본 `bg-surface2` 가 호출 쪽이 덧붙인 `bg-green-600` · `bg-red-600` · `bg-accent` 보다 CSS 에서 뒤에 나와 이긴다(빌드된 CSS 의 자리: `bg-green-600` 16892 < `bg-surface2` 17808). 테두리색만 적용돼 초록 · 빨강 테두리의 회색 키로 보인다. 종전 검증 캡처(`docs/verification/ux/mobile-dark-player.png`)도 같은 모습이라 «지금 이용자가 보는 모양»이 이것이다. 채우면 눈에 띄는 디자인 변경이라 결정이 필요하다 — 고치지 않았다.
- 390 폭의 키 설정 시트에서 긴 키 이름 줄이 겹친다(`player-keyremap--390`). 색이 아니라 배치다.
- 라이트 테마의 `emerald-500` 글자(토스트의 ✓ · 「저장됨 ✓」)는 흰 바탕에서 옅다. 라이트 팔레트의 일이고 다크와 무관하다.

**못 본 화면 · 상태와 사유**

| 상태 | 사유 | 코드로 본 판정 |
|---|---|---|
| 서버 업로드 진행 목록(대기 · 업로드중 · 완료 · 실패) | 로그인 + 실제 올리기 흐름이 있어야 뜬다(올리기 0) | `surface2` 카드 · 초록은 `600/dark:400` 짝 · 빨강 `red-500` — 다른 화면에 찍힌 조합과 같다 |
| 신고 접수 완료 문구 | 신고를 보내야 뜬다(게시 0) | `emerald-600 dark:emerald-300` — 「첨부됨」과 같은 짝 |
| 로그인 실패 문구 | 로그인을 눌러야 뜬다(로그인 0) | `red-600 dark:red-300` — 비밀번호 불일치 문구와 같은 줄(#13 에 찍힘) |
| 끌어다 놓는 중의 강조 | 끌기 중에만 뜬다 | `accent` 토큰만 쓴다 |
| 중립 토스트(• 표시) | 로그인 뒤 흐름에서만 뜬다 | `edge` 테두리 · `fg-dim` — 토큰 |
| 브라우저 `confirm()` 창 5곳 | 브라우저가 그린다 | 우리 색이 없다 |
| 키세트 모드 2 · 3 | 크기만 다르고 색은 같다 | — |

### 4. 시험 — `scripts/check-color-scheme.mjs`

빌드된 `web/dist` 를 headless Chromium 으로 열어 25가지를 본다.

| 보는 것 | 기대 |
|---|---|
| 속성 없음(스크립트를 끈 채 연 페이지) · 다크(첫 방문) · 라이트(토글 · 새로 고침 뒤에도) · 플레이어 안에서 토글 — 각각 `data-theme` · 계산된 `color-scheme` · `<meta name="color-scheme">` | `dark` / `dark` / `light only` / `dark` |
| 같은 상태마다 `<meta name="theme-color">` = `bg-surface` 가 실제로 칠하는 색 | 같다 |
| 플레이어에서 다크로 바꾸고 나온 뒤 머리의 단추 | 「라이트 모드로 전환」 |
| 인증 착지 페이지 2종(함수 `onRequestGet` 을 스텁 DB 로 불러 얻은 HTML) | 메타 `dark` · `theme-color` = `body` 바탕 |

- green: `rc=0` · `ok` 25줄 · `FAIL` 0.
- **`only` 를 빼면 red**: `web/src/index.css` 의 `light only` 를 `light` 로 바꿔 빌드하면 `rc=1` — `FAIL light (toggled) · computed color-scheme: "light" — want "light only"` 와 새로 고침 뒤의 같은 줄, 둘.
- CI: `web.yml` 의 `build-web` 잡에 PR 에서만 도는 스텝으로 넣었다. push(=배포) 에서는 돌지 않는다 — 브라우저 설치가 빌드와 운영 배포 사이에 끼지 않게 했다. `main` 은 PR 로만 들어가고 `build-web` 은 required check 이므로 빠지는 길이 없다.
- 계산된 `color-scheme` 은 CSS 선언만 보여 준다(메타는 계산값을 바꾸지 않는다). 그래서 착지 페이지는 메타의 글자를 본다.

### 5. 캡처

`node scripts/check-color-scheme.mjs --shots <dir>` — 앱 화면 24개 × 폭 390 · 1280 × OS 라이트 · 다크(Playwright `colorScheme`) × 테마 라이트 · 다크 = 192장, 착지 페이지 2종 × 폭 2 × OS 2 = 8장(테마 설정이 없다). 모두 **200장**.

- 자리(repo 밖): `~/orchestrator/reports/evidence/wie-web-safari-adaptive-dark-audit/shots/` · 이름 `<화면>--<폭>--os-<light|dark>--theme-<light|dark>.png`.
- `/api` 는 스크립트 안의 스텁이 답한다. 계정 · 서버 · 운영 데이터에 닿지 않는다. 게임 파일 대신 커밋된 픽스처(`test_data/helloworld_ktf.zip` · `keydraw_ktf.zip`)를 썼다.
- **OS 설정에 따라 화면이 달라지지 않는다**: OS 라이트/다크 짝 100쌍 가운데 84쌍은 바이트까지 같다. 다른 16쌍 중 4쌍은 「불러오는 중」의 돌아가는 표시(찍힌 순간의 각도)이고, 12쌍은 둥근 모서리 · 글자의 안티에일리어싱이다(쌍마다 6~195픽셀 · 채널 차 ≤ 9/255 · 눈으로 구분되지 않는다). 쌍별 값은 같은 자리의 `os-pair-diff.txt`. `prefers-color-scheme` 을 읽는 코드가 0 이라는 것과 맞는다.
- Chromium 의 캡처다. Safari 가 아니고, 적응형 다크모드를 켠 상태도 아니다.

### 6. 게이트

- 네 게이트 + beta clippy `rc=0`(Rust 소스 변경 0 · `cargo test --all` 1196 통과 · 실패 0).
- `cd web && npm run build`(wasm + `tsc -b` + `vite build`) `rc=0`. `web/` 에는 lint · 단위 시험 스크립트가 따로 없다 — typecheck 는 `tsc -b`, 시험은 §4 의 스크립트다.
- `npm run audit` · `node scripts/check-engine-contract.mjs` · `contract` 잡이 늘 돌리는 검사들 — 값은 회신에.
- 후속 제안 1건(△1) — `docs/worklog/2026-12-23-web-color-scheme-declared-per-theme.json`.

### 7. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 고친 12파일의 본문 전체 · 이 절을 쓰기 전에 잰 값이고 이 절은 이름을 적지 않는다): BOUNDED 25회 / 15쌍 · SUFFIX-ATTACHED 0회 / 0쌍. 25회 중 21회는 `AGENTS.md` 와 `web.yml` 에 원래 있던 글이다(이 회차는 두 파일에 줄을 더했을 뿐이고 도구는 파일 전체를 읽는다). 이 회차가 쓴 것은 4회 — 회차 기록 §5 와 `scripts/check-color-scheme.mjs` 에 적은 커밋된 픽스처 이름 둘이다. 15쌍은 `test_data/` 의 픽스처 이름과 일반 낱말 하나(`AGENTS.md` 의 기존 시험 파일명 속)이고, 게임 제목은 없다.

<!-- corpus-name-inflow v1 subjects=12 tree=6ac36a1dd4c621ff B=25/15 P=0/0 S=0/0 -->
