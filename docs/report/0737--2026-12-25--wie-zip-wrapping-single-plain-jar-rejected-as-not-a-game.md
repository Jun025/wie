## [2026-12-25] jar 하나를 zip 으로 감싼 파일을 그 jar 로 알아보고 부팅한다 (wie-zip-wrapping-single-plain-jar-rejected-as-not-a-game)

**무엇을**: 통신사 꾸러미(KTF · LGT · SKT) 어느 것도 아닌 `.zip` 에 `.jar` 가 정확히 하나 들어 있으면, 엔진이 그 zip 을 «그 jar 를 그대로 올린 것»으로 읽는다. 부팅 전 판별(`wie_identify` · 웹의 `identify()`)은 그 jar 와 같은 플랫폼과 같은 `jar:<md5>` 를 답하고, 브라우저 생성자 · `wie_validate` · 데스크톱 로더는 그 jar 로 부팅한다. 신고 재현 도구의 정적 검토(`file_review`)에는 `container_hint` 한 칸을 더했다.

**왜**: 실사용 신고 1건(게임 sha256 앞 12자 `d8e1d143e496` · 유형 wont-start · 오류 `Unknown archive format`)의 파일이 이 꼴이었다. 항목 9개가 전부 깊이 0 이고 `.jar` 1 · `.jad` 1 과 내려받은 곳의 부속 파일 7개다. 엔진은 zip 을 통신사 꾸러미 셋으로만 읽어서 판별은 «없음», 생성자는 오류였고, 셸은 그 답으로 «한국 피처폰 게임 파일이 아니에요» 카드를 띄워 실행을 막았다. 같은 jar 를 꺼내 올리면 J2ME 로 돈다.

**사용자 영향**: 내려받은 `.jar` 와 `.jad` 를 한 묶음으로 올린 파일이 실행된다. 엔진 핀이 오른 뒤부터다. 통신사 꾸러미의 답은 그대로다.

### 1. 규칙

- 규칙은 `wie_backend::wrapped_jar` 한 곳이다. 이름이 `.jar` 로 끝나는 항목이 정확히 하나일 때 그 항목을 준다. 확장자는 대소문자를 가리지 않고 폴더 깊이도 가리지 않는다. macOS 압축이 덧붙이는 `__MACOSX/` 아래 항목과 `._이름` 항목은 세지 않는다.
- 네 자리가 그 함수를 묻는다: `wie_identify::identify` · `wie_featurephone` 의 `build_emulator` · `wie_validate` 의 `build_emulator` · `src/loader.rs`(`determine_file_type` · `extract_app_metadata` · `load_emulator`). 네 자리 모두 통신사 꾸러미 셋을 종전 순서로 먼저 묻고, 셋 다 아닐 때만 이 함수를 묻는다.
- 꺼낸 jar 는 맨 jar 갈래로 그대로 들어간다. KTF · LGT · SKT 의 맨 jar 이면 그 통신사로, 아니면 J2ME 로 뜬다. 부팅 때 쓰는 이름은 zip 이름이 아니라 그 jar 항목의 파일 이름이다(맨 jar 를 올렸을 때와 같은 이름).
- `contentKey` 는 `jar:<그 jar 의 MD5>` 다. 셸의 «본체만 올린 jar» 대조가 그대로 맞는다.
- 같이 든 `.jad` 는 읽지 않는다. 브라우저 호스트에는 jar 와 jad 를 짝으로 쓰는 길이 없다(`.jad` 를 올리면 «같은 이름의 .jar 를 올려 달라»는 문장으로 거절한다). 맨 jar 를 올렸을 때도 설명 파일 없이 뜨므로 답이 같다. `.db` · `.idx` 같은 그 밖의 항목도 읽지 않는다.
- `.jar` 가 둘 이상이면 종전 답 그대로다(판별 «없음» · 생성자 `Unknown archive format`). 어느 것이 게임인지 고를 근거가 묶음 안에 없다. `.jar` 가 없을 때도 종전 답이다.

### 2. `container_hint`

`scripts/report-repro.mjs filecheck` 의 `file_review` 에 든다. 어느 로더도 받지 않는 파일이 무엇처럼 보이는지를 파일 이름과 항목 이름만으로 적는다. 아무것도 풀지 않는다.

| 값 | 조건 |
|---|---|
| `android-apk` | 파일 이름이 `.apk` 로 끝난다 · 또는 뿌리에 `AndroidManifest.xml` 과 `classes.dex` 가 있다 · 또는 `.apk` 항목이 정확히 하나이고 `.jar` 항목이 없다 |
| `brew` | `.mif` 항목과 `.mod` 항목이 함께 있다 |
| `null` | 그 밖 전부 · 게임으로 판정된 파일 전부 |

- `is_game` 과 `verdict` 는 이 칸을 읽지 않는다. 둘 다 종전 값이다.
- ★티켓 문장은 «묶음 안의 유일한 내용물이 안드로이드 앱»이었다. 셋째 조건은 그보다 넓다 — `.apk` 하나에 그 앱의 데이터 파일이 같이 든 묶음도 `android-apk` 로 적는다. 이 Mac 의 신고 묶음 다섯 가운데 하나(`069dab477838`)가 `.apk` 1 + 데이터 파일 17 이어서, 문장 그대로 만들면 그 묶음만 `null` 이 된다. 문장 그대로가 맞다면 셋째 조건을 «`.apk` 항목 하나뿐»으로 좁히는 한 줄이다.
- 같이 고친 것: 정적 검토가 `__MACOSX/._이름.jar` 같은 항목을 jar 로 열어 보고 `broken-archive` 로 거절했다. macOS 에서 압축한 감싼 jar 가 엔진에 닿기 전에 막히는 자리여서, 그런 항목은 열지 않게 했다.

### 3. 검사

- `cargo test -p wie-backend`(`wrapped_jar_is_the_only_jar_wherever_it_sits`): 이름 11꼴 — 깊이 0 · 깊이 2 · 대문자 · jad 와 부속 파일 동반 · 자원 포크 동반(두 꼴)은 그 jar, jar 둘(두 꼴) · jar 없음 · `.jar` 로 끝나기만 하는 이름 · 포크뿐은 없음.
- `cargo test -p wie_identify`(`a_zip_that_only_wraps_one_jar_answers_as_that_jar`): J2ME jar 와 LGT jar 를 각각 다섯 꼴로 감싸 `a.zip` · `A.ZIP` 으로 물으면 맨 jar 와 같은 플랫폼 · 모델 · `jar:<md5>`. jar 둘 · jar 없음은 «없음». KTF · LGT · SKT 꾸러미는 `zip:<md5>` 그대로.
- `cargo test -p wie_cli --test validate_wrapped_jar`: 실제 `wie_validate` 로 다섯 꼴을 돌리면 맨 jar 와 같은 종료 코드 · 판정 · 플랫폼(0 · PASS · j2me). jar 둘 · jar 없음은 종전대로 1 · FAIL · unknown.
- `cargo test -p wie --lib`(`a_zip_that_only_wraps_one_jar_is_read_as_that_jar`): 데스크톱 로더가 감싼 zip 을 맨 jar 와 같은 형식 · 같은 앱 정보로 읽는다.
- `scripts/contract-roundtrip.mjs` 왕복 W(실제 브라우저): `identify("draw_j2me.zip")` 이 맨 jar 의 답과 같고, 생성자가 J2ME 로 부팅해 맨 jar 와 같은 그림까지 간다.
- `node scripts/content-key.mjs --selftest`: 커밋된 픽스처 전부에서 명령줄 판별과 웹 판별이 같은 답이고, `draw_j2me.zip` 의 답은 J2ME 와 안에 든 jar 의 MD5 다.
- `node scripts/report-repro.mjs selftest`: 감싼 jar · jar 둘 · 힌트 일곱 꼴(apk 넷 · BREW · `.mod` 만 · 일반 파일)을 더했다.
- `wie_cli/tests/validate_stub_hits.rs` 의 «아무것도 돌지 않은 실행» 대조군이 `draw_j2me.zip` 이었다. 그 파일이 이제 돌기 때문에 대조군을 게임 파일이 아닌 파일로 바꿨다.

### 4. 측정

- **코퍼스 판별 표**(`game_lab/working` · `broken` 의 `.zip` · `.jar` 464개 · 줄마다 sha256 앞 12자와 `wie_identify` 의 답): 고치기 전 바이너리와 고친 바이너리의 표가 바이트까지 같다. 다른 줄 0 · 새로 받게 된 파일 0. 464개는 전부 통신사 꾸러미로 이미 답을 받던 파일이다(KTF 289 · LGT 91 · SKT 84).
- **신고 파일 `d8e1d143e496`**: 판별이 «없음»에서 `J2ME` · `jar:<32hex>` 로 바뀌었고, 그 값은 안에 든 jar 의 MD5 와 같다. 명령줄 판별과 웹 판별이 같은 답이다. `report-repro.mjs filecheck` 는 `nongame` [`not-a-game`] 에서 `ok` 가 됐다. `report-repro.mjs run`(40초 · 인터프리터)은 `PASS` · 그리기 652회 · 첫 화면은 5초 안이다. 화면은 묶음 폴더 안에만 있다.
  - 첫 화면 뒤에 보인 것(고치지 않았다): 안내 화면과 도움말 화면의 글줄이 화면 오른쪽 끝을 넘어 잘린다.
- **힌트**(이 Mac 의 신고 묶음 다섯 · 전부 `nongame` [`not-a-game`] · `is_game` false 그대로): `a4269297f644` · `968c2a39499c` · `f4cbc15f37f6` 은 `.apk` 하나뿐인 zip 이라 `android-apk`, `069dab477838` 은 `.apk` 1 + 데이터 파일 17 이라 `android-apk`(§2 의 넓힌 조건), `015d33289757` 은 `.mif` 와 `.mod` 가 있어 `brew`.
- **되돌려 보기**(한 자리씩 감싼 jar 갈래를 끄고 그 자리의 시험을 돌렸다):

  | 끈 자리 | 시험 | 결과 |
  |---|---|---|
  | `wie_identify::identify` | `a_zip_that_only_wraps_one_jar_answers_as_that_jar` | FAILED |
  | `wie_validate` | `a_zip_that_only_wraps_one_jar_runs_as_that_jar_test` | FAILED |
  | `src/loader.rs` | `a_zip_that_only_wraps_one_jar_is_read_as_that_jar` | FAILED |
  | `wie_featurephone`(wasm 을 다시 지음) | 왕복 W 의 부팅 줄 | 97/98 · `Unknown archive format`(판별 줄은 통과) |
  | 판별(고치기 전 바이너리) | `report-repro selftest` · `content-key --selftest` | 63/64 · 실패 5줄 |

- 고친 뒤: `report-repro selftest` 64/64(종전 55 + 새 9) · 왕복 98/98(종전 96 + W 2) · `content-key --selftest` 12개 픽스처에서 명령줄 == 웹.

### 5. 한계

- `.jad` 를 읽지 않으므로, jad 에만 적힌 속성에 기대는 게임은 감싼 zip 으로도 맨 jar 로도 그 속성 없이 뜬다. 이 회차의 신고 파일은 그 속성 없이 첫 화면에 닿았다.
- jar 가 둘 이상인 묶음은 여전히 받지 않는다.
- `container_hint` 는 이름만 본다. 이름을 바꾼 파일은 알아보지 못한다. 16 MB 를 넘는 파일은 검토 전에 `too-large` 로 끝나 이 칸이 없다.
- 브라우저 부팅은 깊이 0 한 꼴(커밋된 `draw_j2me.zip`)만 실제 브라우저로 쟀다. 나머지 꼴은 같은 함수의 이름 시험과 `wie_validate` 부팅 시험이 든다.

### 6. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 고친 파일의 본문 전체): BOUNDED 와 SUFFIX-ATTACHED 의 수는 아래 표식 줄에 있다. 이 브랜치가 더한 줄에 걸린 이름은 커밋된 시험 픽스처의 파일 이름 셋(`draw_j2me` · `helloworld_ktf` · `helloworld_lgt`)뿐이다. 나머지 BOUNDED 는 고친 파일에 원래 있던 줄이다. SUFFIX-ATTACHED 는 전부 영어 낱말 `resources` 다(원래 있던 두 줄과 이 문단) — 게임 제목이 아니다. BOUNDED 에는 이 문단이 적은 픽스처 이름 셋도 든다. 이 회차가 쓴 글에 게임 제목은 없고 판은 sha256 앞 12자로만 적는다.

<!-- corpus-name-inflow v1 subjects=15 tree=f491bc24deec976a B=108/37 P=5/1 S=3/3 -->
