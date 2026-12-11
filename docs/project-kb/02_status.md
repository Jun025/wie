# wie 현재 상태 (02_status)

> **기준일 2026-07-14** (공급망 절만 **2026-08-01** 갱신 — 아래 «공급망 추적 대장») · 레포 실측 기반(워크플로 실행 로그·커밋·베이스라인). 이 파일이 KB 의 최신 현황이다 — 매 작업 세션(main 반영) 시 재생성.

## 자동발행 파이프라인 (연방 ① 발신부) — **완전 라이브(dispatch 포함)**

`.github/workflows/publish-artifact.yml` (2026-07-08 라이브, dispatch 는 2026-07-09 PAT 재주입으로 활성):

- main push(엔진 소스 경로: `**/*.rs`·`Cargo.toml`·`Cargo.lock`·`build-wasm.sh`) → **fresh** `wie_featurephone` WASM 빌드(wasm-bindgen 0.2.108 핀 + wasm-opt) → GitHub Release `engine-<shortsha>` 에 `wie_web_bg.wasm` + `wie_web.js` 발행(sha256 메타 포함, 같은 커밋 재실행 멱등).
- 최신 릴리스: **`engine-d7b5b02`**(2026-07-10).
- 이어서 otterpebble 에 `repository_dispatch`(event `wie-artifact-published`, payload: version·wieHead·wasmUrl/glueUrl·sha256·confirmedPlatforms `["KTF","SKT","LGT"]`) → 리시버(otterpebble 소유 `wie-artifact-receive.yml`)가 featurephone 재배포. (SoT: `publish-artifact.yml` dispatch 스텝 payload.)
- ~~PAT 403 잔여~~ — **해소 확인(2026-07-10)**: d7b5b024 발행 런에서 "Dispatch to otterpebble" 스텝 success. 구 403(2026-07-08)은 fine-grained PAT 권한 부족이었고 재발급·재주입으로 종결.

## 엔진 웹 계약 (소비자 featurephone 이 의존 — 변경 = 기획 사안)

원본: `wie_featurephone/src/lib.rs`(wasm-bindgen 표면 · 2026-09-11 `wie_web` 에서 개명). 2026-07 현행:

- **생성자**: `new WieEmulator(filename, data: Uint8Array, canvas, audioCtx?, gain?, width, height)` — 7인자, 오디오 2개는 옵션(무음 시 undefined).
- **렌더**: 엔진이 **캔버스에 직접 blit**(더블버퍼 putImageData→drawImage, CSS pixelated 스케일). 소비자는 `requestAnimationFrame` 에서 `tick()` 만 호출.
- **입력**: `key_down/key_up/key_repeat(code)` — 키코드 문자열: `UP DOWN LEFT RIGHT OK LEFT_SOFT_KEY RIGHT_SOFT_KEY CLEAR CALL HANGUP VOLUME_UP VOLUME_DOWN NUM0`~`NUM9 HASH STAR`(미지 코드는 무시).
- **종료**: `has_exited(): boolean` — **additive getter(2026-07-10, featurephone 요청·셸소유 확정 계약변경)**. 코어가 정상 종료를 요청한 순간(= `[wie] emulator requested exit` 로그 경로, 현행 도달점 WIPI `MC_knlExit`) true 로 플립, **sticky**(한번 true 면 인스턴스 수명 내내 유지). 플립 후 `tick()` 은 **안전한 no-op**(코어 미전진, `Ok` 반환 — rAF 루프가 플래그 관찰 전에 더 돌아도 무해). 런타임 실패 = 기존대로 `tick()` 이 예외를 던짐 → 셸 구분법: **clean exit = getter true·throw 없음 / 실패 = throw**. 세이브는 플립 후에도 읽기 가능 — 매 `tick` 후 getter 폴링, true 시 `export_saves()` 로 persist 후 `free()`. 구(폐지) has_exited 의 제거를 revert 한 것이 아니라 현 모델 위 순수 additive(기존 소비자 무손상).
- **오디오**: JS 가 사용자 제스처에서 만든 `AudioContext`+`GainNode` 를 주입, PCM 은 WebAudio 로 갭리스 스케줄, MIDI 는 무음 스텁.
- **세이브**: `has_saves()` / `export_saves()`(불투명 `WIESAV01` 블롭: RMS+FS) / `import_saves(blob)` / `export_fs`·`import_fs`. 해제는 `free()`.
- **로더**: `.zip`→KTF→LGT→SKT 순 판별, `.jar`→KTF→LGT→SKT→J2ME 폴백, `.jad` 는 거부(.jar 요구). `platform_kind()` 가 `"KTF"|"LGT"|"SKT"|"J2ME"` 반환.
- **LGT 컴파일모델**: `lgt_compile_model(): string | null` — **additive getter(2026-07-13, featurephone 옵션1 확정·셸소유 계약변경)**. LGT 타이틀이면 `"clet"`(WIPI-C) 또는 `"aot-java"`(AOT 컴파일된 Java), **비-LGT(KTF/SKT/J2ME)는 `null`**(개념 부적용 — wasm-bindgen `Option<String>`→JS null, 셸이 `=== "aot-java"` 한 줄로 차단 판정·나머지는 falsy 통과라 구분 최단). 판별근거=앱 자신의 import thunk 정적 스캔(`binary.mod` ELF 실행섹션에서 `bl`+`.word 0x64` java-interface thunk 유무; 0x64⇒aot-java, 부재⇒clet). **생성자에서 1회 산정, 인스턴스 수명 내 불변 — 첫 `tick()` 전 즉시 유효**(로드 성공 직후 호출 가능). read-only 조회, 런타임 무영향. 코퍼스 실측: working/lgt 54 전부 clet, broken/lgt 24 aot-java(deep-assets 알려진 24종과 정확 일치)+22 clet, ambiguous 0. `platform_kind()` 등 기존 표면 전부 무변경 순수 additive. ★★**종전 「권고 셸 패턴: `"aot-java"` 업로드 시점 실행 차단+"준비 중" 안내, `"clet"`만 실행」은 «철회»한다**(2026-09-21) — 그 권고는 「aot-java = 렌더 0」이라는 **지금은 거짓인 전제** 위에 서 있었다. ⇒ ★**이 getter 는 «어떻게 컴파일됐나»를 답하지 «렌더되나»를 답하지 않는다.** 실측: aot-java 고유 18종 중 **3종 렌더**(`메이플스토리2007`·`현영맞고2006`·`놈3` — 트랙② 절) · 반대로 `broken/lgt` 의 clet 22종은 렌더하지 «못한다». ⇒ 어느 방향으로도 렌더 술어가 아니다. 차단 목록이 필요하면 **타이틀 단위**로 셸이 소유한다(그 축은 otterpebble repo 소관).

## CI 현황

- **Rust CI**(`rust.yml`): 3-OS 매트릭스, `fmt --check` + `clippy -D warnings`(wasm32 타깃 포함) + 전체 테스트 — **green**(clippy red 해소됨).
- **coverage**(`coverage.yml`): `CODECOV_TOKEN` 없으면 업로드만 skip(fork-safe) — green.
- **Web**(`web.yml`): wasm 빌드 + Cloudflare Pages 배포, Pages 프로젝트(`wie-web`) 부재 시 자가 재생성(`pages project create || true`).
- **Security audit**(`rust-audit.yaml`, 매일 schedule + `workflow_dispatch`): **schedule 경로 정정(2026-07-22, `[wie-security-audit-schedule-red]`)**. 종전 KB 의 "green(2026-07-10 해소)" 서술은 **실측과 불일치한 오독이었다**: `gh run list -w "Security audit"` 보존 이력의 **schedule 런 28건 전부(2026-06-25~07-22) failure**(예: 29887989781·29798146955), 유일 success 는 2026-07-10 **workflow_dispatch** 1건(같은 날 같은 커밋의 schedule 런 29067652864 는 failure). 원인은 취약점이 아니라 **fork+Issues 비활성**: 이 repo 는 `dlunch/wie` fork 라 Issues 가 기본 off 이고 repo-레벨 disable 은 토큰 권한으로 못 넘긴다. 그런데 종전 `rustsec/audit-check` 액션이 경고 2건을 **GitHub Issue 로 올리려다** `Issues has been disabled in this repository.` 로 매 schedule 런에서 죽었다. 선행 커밋 `7405c50b` 이 붙인 `issues: write` 는 애초에 성립 불가한 처방이었고, 같은 커밋이 KB 를 red→green 으로 바꾼 것이 오독의 출처. **정정 조치**: 리포팅 경로를 `cargo audit` 직접 실행으로 전환(Issue 생성 안 함 → fork 에서 성립), 무효 권한 `issues/checks: write` 제거. **부류 분리 실증(로컬)**: 경고만 있는 현 상태 = exit 0(green), 취약점 존재 시(quick-xml ignore 제거) = exit 1(red) — 종료코드로 구분. ★정확한 성격 규정: 이 잡은 **공급망 차단 게이트가 아니다**(`.github/workflows/` 전수에 `workflow_run` 소비 참조 0건, publish-artifact 독립 구동). 탐지(cargo audit) 자체는 정상 동작하며 Actions 탭에 red 로 보였으므로 무성 실패도 아니었다 — 실제로 죽었던 것은 **알림 채널(Issue 생성)과 신호 대 잡음비**다. **PENDING 2건**: ① `quick-xml` 0.39.2(RUSTSEC-2026-0194·0195, XML DoS) — 패치는 0.41.0에만 존재하나 유일 소비자 `wayland-scanner`(최신 0.31.10)가 `^0.39` 요구로 상위 차단. 빌드타임 proc-macro 가 vendored 신뢰 XML 만 파싱해 공격면 없음 — 근거 명시 후 개별 `--ignore` 처리, wayland-scanner 가 ≥0.41 채택 시 ignore 제거. ② `ttf-parser` 0.25.1 unmaintained(RUSTSEC-2026-0192, patched 버전 없음)·`spin` 0.12.0 yanked — 둘 다 **비게이팅 경고**(로그에는 보이나 exit 0). skrifa 이행은 `ab_glyph`(최신 0.2.32도 ttf-parser 의존) 교체가 선행돼야 해 보류. **로드맵에 미래 트랙으로 등재(아래 5번)** — 매일 audit 경고가 잊히지 않게 추적.
- **RUSTSEC 권고 6건 일괄 판정(2026-07-31, `[wie-rustsec-advisory-sweep-batch1]`)** — upstream `dlunch/wie` 이슈 #1254·#1252·#1251·#1250·#1238·#1161 전건. 결론: **취약점 0건 · ignore 0건**(`cargo audit` 무-플래그 exit 0).
  - ★**quick-xml 상위 차단 해소(#1252 RUSTSEC-2026-0195 · #1251 RUSTSEC-2026-0194)**: 07-22 기재의 «wayland-scanner 0.31.10 이 `^0.39` 요구» 는 **더 이상 사실이 아니다** — `wayland-scanner` **0.31.11 이 `quick-xml ^0.41` 채택**. `cargo update -p wayland-scanner` 만으로 quick-xml **0.39.2 → 0.41.0**(패치 경계 `>=0.41.0`) 상향, 잠금 변동 **정확히 2 패키지**. 이에 따라 `rust-audit.yaml` 의 `--ignore RUSTSEC-2026-0194/0195` **제거** — 이제 이 잡은 **ignore 없이** 돈다.
  - **#1254(crossbeam-epoch RUSTSEC-2026-0204) · #1238(memmap2 RUSTSEC-2026-0186) · #1161(rand RUSTSEC-2026-0097)** — **전부 이미 패치 버전**(0.9.20 / 0.9.11 / 0.10.1 = 각 권고의 `patched` 경계와 동일)이라 07-31 이전부터 `cargo audit` 무-검출이었다. **도달성도 별도 확인**(«버전만 봤다» 금지 조항): crossbeam 은 `crossbeam::channel` 만 사용(epoch 의 `Atomic`/`Shared` 를 `fmt` 로 출력하는 경로 0건, `wie_core_arm/src/gdb.rs`·`engine/debugged_arm32_cpu.rs`) · `memmap2` 는 우리 소스 참조 0건(winit/softbuffer/sctk 내부 전용, 취약 함수 `advise_range`/`flush_range` 미호출) · `rand` 는 rodio 경유 간접 의존이고 권고의 전제인 «`rand::rng()` 를 부르는 커스텀 `log` 로거» 부재(우리는 `tracing_subscriber::fmt`).
  - **#1250(ttf-parser RUSTSEC-2026-0192 unmaintained)** — **수용 유지**. `patched = []`(버전업으로 안 풀림)이고 `ab_glyph` 는 **최신 0.2.32 도 `owned_ttf_parser ^0.25` 의존**(crates.io 실측 07-31)이라 선행요건 미충족. 비게이팅 경고로 남기고 아래 5번 트랙에서 계속 추적.
  - ※`spin` 0.12.0 yanked(최신 0.12.2)는 이 6건 밖이라 **손대지 않음** — 배치2 후보. **⇒ 아래 «공급망 추적 대장» A-3 으로 등재됨(2026-08-01).**

## ★공급망 추적 대장 (RUSTSEC 경고 · 미해소 이월분) — 2026-08-01 등재 `[wie-rustsec-advisory-sweep-batch2]`

> **이 절이 이월분의 정본이다.** 배치1(2026-07-31)까지는 이월 목록이 완료 보고서 본문에만 존재해
> 추적 대상이 아니었다(게이트② 사후 감사 [4] «등재 없음 = 유실» 지적). 여기로 옮겨 등재한다.
> **매일 도는 `cargo audit`(`rust-audit.yaml`)의 비게이팅 경고가 곧 이 표다** — 경고 수와 이 표의
> 행 수가 어긋나면 둘 중 하나가 낡은 것이다.
>
> ★★**[2026-09-08] 그 문장을 이제 «기계가» 읽는다** — `scripts/check-audit-warnings.mjs` 가 같은
> `cargo audit` 출력으로 **§A 행 집합 ↔ 경고 집합**을 대조하고, 어긋나면 매일 도는 Security audit 잡이
> **red** 가 된다(`wie-supply-chain-ledger-staleness-invariant-in-checker`).
> ★**«수»가 아니라 «집합»이다** — 2026-09-06 사고는 **계수가 같고 구성이 달랐고**, 계수 비교는 그것을 못 본다.
> ★**양방향 + 절 머리 선언 수**까지 본다. ★**표를 못 읽으면 «조용히 통과»가 아니라 «못 쟀다»로 운다.**
>
> ★**세는 대상의 정의**: 줄머리가 `| **A-<n>** |` 인 **A 표 행만**. C 로 옮긴 해소분은
> `| **C-2**<br>(구 **A-2**)` 로 시작하므로 **세지 않는다**(구 ID 병기는 셀 «안»에 있다) —
> ★**C 는 「이미 해소된 것의 노출 판정 보존」이고 그 절이 스스로 이 불변식 «밖»이라고 적는다.**
> ⇒ ★**행을 지우지 말고 C 로 «옮겨라»** — 그것이 이 검사를 통과시키는 유일한 정상 경로다.
>
> ★★**[2026-11-22] 새 «경고»는 red 가 아니다 — 이제 워크플로 동작도 그렇다**(`wie-rust-audit-new-warning-reds-ledger-a-and-c6-package-name`).
> 위 09-08 의 «양방향 red» 는 그날부터 11-22 까지의 동작이다: §A 에 행이 없는 새 경고 1건(`tokio@1.53.1` RUSTSEC-2026-0386)이
> 취약점 0 인 채로 일일 감사를 10일(10-24 ~ 11-02) 붉혔다. 지금은 **§A 에만 있는 행(낡았다) · 절 머리 건수 불일치 · 못 읽은 표 · 새 «취약점»** 만 red 이고,
> **§A 에 없는 새 경고**는 잡 요약에 «대장에 없는 새 경고 N건: …» 한 줄로 뜬다(rc 0) — 그 줄을 보면 A 에 등재하고 도달성 판정을 써라.
> 세 형상은 `node scripts/check-audit-warnings.mjs --selftest` 가 묶고, 매일 그 잡이 본 검사 앞에 돌린다.

### A. 권고·공급망 1건 — **전건 비게이팅 경고**(`cargo audit` 무-플래그 **exit 0 · vulnerabilities 0**)

실측 기준: `cargo-audit 0.22.2` · advisory-db **1,251 advisories** ·
`Cargo.lock` **557 패키지** · **2026-09-19 재측**(`wie-security-audit-schedule-red-three-days-unattended`).
**억제(`--ignore`·`audit.toml`·`deny.toml`) 0건** — 이 0은 억제로 만든 0이 아니다(세 파일 전건 **부재** 확인).
> ★**[2026-10-23] 위 「억제 0건」은 그날까지의 사실이다** — 이제 **이름 억제 3건**(zip RUSTSEC-2026-0367/0368/0369)이
> 두 워크플로의 `cargo audit` 줄에 있다. ★그 셋은 **경고가 아니라 취약점**이라 이 A 표(경고 집합)의 불변식 «밖»이고,
> 정본은 아래 **§D** 다(`wie-rust-audit-main-red-since-1018-advisory-batch`). 위 머리의 `vulnerabilities 0` 은 «무-플래그»
> 기준으로는 이제 거짓이다 — 무-플래그 `cargo audit` 은 **3건 · exit 1**, 워크플로의 억제 붙은 줄이 **0건 · exit 0** 이다.
> ★**[2026-11-22] 재측**(`wie-rust-audit-main-red-since-1119-advisory-batch` · cargo-audit 0.22.2 · advisory-db **1,555** `55e1c3df` ·
> lock 557 패키지): 이름 억제는 **8건**(zip — §D D-1·D-2·D-3)이 됐고 무-플래그 `cargo audit` 은 **8건 · exit 1** 이다.
> 이 표는 **A-4 `chacha20` 가 해소돼 C-10 으로 옮겨졌고**(0.10.1 → 0.10.2) **A-5 `chrono` 가 새로 등재**돼 행 수는 그대로 2다.
> ★**[2026-11-22 · 같은 날 뒤 회차] 이름 억제는 다시 0건이다**(`wie-upstream-sync2-s1-rustjava-pin-0-4-1-before-upstream-sync` · lock **559** 패키지): RustJava 핀을 0.4.1 로 올리며 zip 8.6.0 이 lockfile 에서 빠져 §D 의 세 행이 **C-16** 으로 갔다. 무-플래그 `cargo audit` 은 **0건 · exit 0**(경고 2건 그대로)이다.
> ★**[2026-11-26] 이 표는 1행이다**(`wie-rust-audit-ledger-a-stale-chrono-row-reds-daily-schedule-since-1124` · cargo-audit 0.22.2 · lock **602** 패키지): **A-5 `chrono` 가 해소돼 C-17 로 옮겨졌다** — PR #616(2026-11-23 · 조각 S1b)이 `chrono` 를 lockfile 에서 뺐는데 이 표와 기대 목록이 따라오지 않아 일일 감사가 11-24 ~ 26 사흘 red 였다(run `45353827542` · `45563278336` · `45769680060`). ★**lock 이 바뀌어 «경고가 사라지는» 경우는 PR 단계에서 안 걸린다** — 이 대조는 일일 잡에서만 돈다(`pr-audit.yml` 은 `cargo audit` 만 돌린다 · 기록된 결정). 크레이트를 lock 에서 빼거나 올리는 PR 은 그 PR 에서 `node scripts/check-audit-warnings.mjs` 를 손으로 돌려 기대 목록과 이 표를 같이 내려라.
> ★**[2026-12-12] 재측**(`wie-security-audit-serde-json-rustsec-2026-0649-0650-0659-red-since-1208` · cargo-audit 0.22.2 · advisory-db **1,641** · lock **603** 패키지): 일일 감사가 12-08 ~ 11 나흘 red 였다(run `48031676606` · `48270122995` · `48549257134` · `48792442049`) — 이번에는 대조 단계가 아니라 `cargo audit` 단계다. `serde_json 1.0.151` 에 2026-12-06 자 **취약점 3건**(RUSTSEC-2026-0649 · 0650 · 0659)이 붙었고, `cargo update -p serde_json --precise 1.0.157` 로 닫아 무-플래그 `cargo audit` 이 다시 **0건 · exit 0** 이다(판정 = **C-18** · 억제 0건 그대로). 이 표는 1행 그대로다. ★**대장에 없는 새 «경고»가 5건 있다**(전부 `yanked` · rc 0 · red 아님): `owned_ttf_parser@0.25.1` · `pin-project-lite@0.2.17` · `serde@1.0.229` · `serde_core@1.0.229` · `serde_derive@1.0.229`. 12-07 run `47760102383` 에는 `pin-project-lite` 하나뿐이었다. 이 회차는 등재도 상향도 하지 않았다 — 티켓이 `serde_json` 밖의 상향을 막았고, 올리면 사라질 경고를 이 표에 올리면 그 상향 PR 이 일일 감사를 붉힌다(위 11-26 줄).

> ★★**2026-09-19 — 이 대장이 처음으로 «되살아난 해소분»을 만났다.** `Security audit`(schedule)이 **3일 연속 red**
> 였고(09-17·18·19), 원인은 새 자문이 아니라 ★**base swap `36df9c31` 이 `Cargo.lock` 을 통째로 갈아
> «우리가 이미 올려 둔 판본»을 되돌린 것**이다(+2,193/−795줄). 실측 — swap «직전» ↔ swap «직후»:
> **`rtrb` 0.3.5 → 0.3.4**(= **C-1** 이 해소한 RUSTSEC-2026-0274 가 **취약점으로 부활**) ·
> **`event-listener` 5.4.2 → 5.4.1**(= **C-2** 가 해소한 RUSTSEC-2026-0221 이 **unsound 경고로 부활**) ·
> `spin` 0.12.2 → 0.12.3(**전진** — C-3 은 무사) · `chacha20` 0.10.0 → 0.10.1(둘 다 yanked — A-4 판정 불변).
> 그리고 swap 이 **`sentry`** 를 들여와 **`rustls` 0.23.44** 가 새로 들어왔고 그것이 RUSTSEC-2026-0285 였다.
> ⇒ ★**「해소했다」는 «그 판본이 lockfile 에 남아 있는 동안만» 참이다** — 아래 C 의 「판정 유효 범위」가
> 겨냥한 것은 «의존성이 올라갈 때»였는데, 실제로 문 것은 ★**«lockfile 이 통째로 교체될 때»** 였다.
> ★**base 를 갈아끼우는 회차는 이 대장의 C 행을 «전건» 재확인하라** — 그것이 이 사건의 재발 방지다.

> ★★**2026-09-08 재측에서 이 표가 «낡아» 있었다 — 경고 2건 ↔ 행 3건.** 위 절이 스스로 적은
> 「경고 수와 이 표의 행 수가 어긋나면 둘 중 하나가 낡은 것이다」에 **자기가 걸렸다.**
> ★**A-2·A-3 은 2026-08-08 `22df9531`(PR #55 · `wie-supply-chain-cargo-updates-a2-a3`)에서 이미 상향**돼
> 경고가 사라졌는데 이 표가 따라오지 않았고, 그 사이 **`chacha20` 이 새로 yanked** 됐는데 표에 없었다.
> ⇒ 해소분은 **아래 C 로 옮겼고**(행을 지우지 않았다 — 구 ID 를 함께 적는다) 새 경고를 **A-4** 로 등재했다.
> ★**A-2·A-3 번호는 재사용하지 않는다** — 회차 기록·로드맵이 그 ID 로 이 표를 가리킨다.
> ★**낡음이 «기계 축»에는 없었다**: `.github/rust-audit-expected-warnings.json` + `scripts/check-audit-warnings.mjs`
> 는 2026-09-06 부터 실제와 **일치**한다(재측 시점 rc=0). ★**틀어진 것은 «산문 표» 하나였다.**

| # | 대상 | 권고 | 성격 | 설치 버전 → 패치 | 판정 | 다음 행동 |
|---|---|---|---|---|---|---|
| **A-1** | `ttf-parser` | RUSTSEC-2026-0192 | `unmaintained`(informational) | `0.25.1` → **`patched = []`** | **수용 유지** — 버전업으로 안 풀린다 | 아래 로드맵 5번(ab_glyph→skrifa)에서 계속 추적. **착수 아님** |

> ★**A-4 의 «설치 버전» 이 `0.10.0` → `0.10.1` 로 움직였다**(2026-09-19 · base swap `36df9c31` 이 옮겼다 —
> 우리가 올린 것이 아니다). ★**ⓓ 의 판정은 그대로 선다** — 그 절이 이미 「`0.10.0`(2026-02-07) · `0.10.1`(2026-06-24)
> **둘 다 yanked**」로 두 판본을 함께 재어 두었고, 비-yanked 최신은 여전히 `0.10.2` 다. ⇒ **처분(별건 발권)도 불변.**

#### ⓓ (구 **A-4** · 2026-11-22 해소분 → C-10) `chacha20` 0.10.0 yanked — ★**«암호 결함»이 아니라 «SSE4.1 명령을 SSE2 경로에 넣은» 이식성 결함이다**

★**성격부터 가른다**(ⓑ 와 같은 형태): advisory-db 에 `chacha20` 권고는 **없다**. `yanked` 는 crates.io
인덱스 상태이고 `cargo audit` 도 `warning: yanked` 로만 보고한다(**exit 0**). ⇒ **«알려진 취약점» 신호가 아니다.**
yank 형상: **`0.10.0`(2026-02-07) · `0.10.1`(2026-06-24) 둘 다 yanked** · 비-yanked 최신 **`0.10.2`(2026-08-27)**.

★**사유 확정 — 추정하지 않고 원문을 떴다**(ⓑ 의 방법 그대로 · `.crate` 2본 내려받아 diff):
패키징된 `CHANGELOG.md` 가 명시한다 — **`0.10.2` = “Use of SSE4.1 intrinsic in SSE2 backend of RNG and
legacy (64-bit counter) variants” (RustCrypto/stream-ciphers#580)**. 소스에서 그 자리를 찍었다 —
`src/backends/sse2.rs:114` 의 `rng_inner` 는 `#[target_feature(enable = "sse2")]` 인데
**`:133` 이 `_mm_extract_epi32`(= SSE4.1 `PEXTRD`)를 «무조건» 부른다**(RNG 경로엔 카운터 폭 가드조차 없다).
⇒ SSE2 는 있고 SSE4.1 이 없는 CPU 에서 **SIGILL**. 0.10.2 는 그 저장을 SSE2 전용 `save_ctr` 로 바꿨다.

★**도달 불가 판정 — 독립 3축**(하나만으로도 서지만 셋이 각각 지지한다):

1. **호출 축 — 우리가 ChaCha RNG 를 «만들지 않는다»**. `chacha20` 은 `rand` 의 `StdRng`
   (`rngs/std.rs:14 use chacha20::ChaCha12Rng`)·`ThreadRng`(`rngs/thread.rs:41
   ChaChaCore<R12, variants::Legacy>`)를 통해서만 돈다. 워크스페이스 전 소스 전수 grep —
   **`StdRng` 0 · `ThreadRng` 0 · `rand::rng()` 0 · `make_rng` 0 · `chacha20`/`ChaCha` 직접 참조 0**.
   상류 `rodio 0.22.2` 도 `rand` 를 **`dither`/`noise` 두 모듈에서만** 쓰는데, `dither` 는 기본
   `SmallRng`(= Xoshiro, **ChaCha 아님**)이고 `noise` 는 `make_rng()`(ChaCha 경유)를 쓰지만
   **둘 다 «옵트인 콤비네이터»** 다(`.dither(...)` / `noise::*` 를 불러야 돈다 — 재생 경로가 자동으로 태우지 않는다).
   우리 rodio 표면은 `wie_cli/src/main.rs:26` 의 **`DeviceSinkBuilder`·`Player`·`SamplesBuffer`·
   `SampleTypeConverter`** 넷뿐이고 **`.dither(` 0 · `Dither` 0 · `noise::` 0**.
2. **아키텍처 축 — 결함 함수가 «컴파일되지 않는» 타깃이 있다**. `src/lib.rs:167~199` 의 `cfg_if` 상
   SSE2/AVX2 백엔드는 **`target_arch = "x86"|"x86_64"` 에서만** 컴파일된다(그 밖은 neon 또는 soft).
3. **런타임 축 — x86 이어도 «AVX2 가 없어야» 그 백엔드가 선택된다**. 디스패치 순서는
   avx512(옵트인 cfg) → **avx2** → **sse2** → soft (`rng.rs:70~79`) ⇒ AVX2 가 있으면 결함 함수에 **도달 자체가 없다**.

★**추가 축(브라우저 산출물)**: `cargo tree -p wie_featurephone --target wasm32-unknown-unknown -i chacha20`
→ **`did not match any packages`** ⇒ ★**배포되는 WASM 아티팩트에는 `chacha20` 이 «아예 없다»**.
`rodio` 는 `wie_cli`(네이티브 호스트) 전용이기 때문이다.

★★**판정 유효 범위 — 이 전제가 깨지면 판정도 무효다**(전제 없는 「해당 없음」을 만들지 않는다):
⑴**`rodio@0.22.2` 기준**이다 — 축1 의 「dither/noise 는 옵트인」은 그 판본의 소스 실측이다.
**rodio 를 올리면 축1 을 다시 재라**(재생 경로가 dither 를 자동 적용하도록 바뀌면 즉시 무효).
⑵**우리가 `.dither(...)`·`noise::*`·`StdRng`·`ThreadRng`·`rand::rng()` 중 하나라도 쓰기 시작하면 무효**다.
⑶축2·3 은 **우리 코드와 무관한 상류 구조**라 `chacha20` 판본이 바뀌지 않는 한 유효하다.
⑷★**축2·3 은 «우리 개발기»가 aarch64 라서 안전하다는 뜻이 «아니다»** — 배포되는 네이티브 바이너리는
x86_64 에서도 돈다. **그 축들이 좁히는 것은 «AVX2 없는 x86» 뿐이고, 그 경우에도 축1 이 지배한다.**

#### ⓐ (구 **A-2** · 2026-09-08 해소분 → C-2) `event-listener` RUSTSEC-2026-0221 — «버전이 같으니 패치됨» 이 아니라 «도달하지 않는다»

권고 원문(advisory-db `685d32fd`): `patched = [">= 5.4.2"]` · `unaffected = ["< 5.1.0"]` ·
`informational = "unsound"`. 설치본 `5.4.1` 은 **두 경계 사이 = affected 구간**이다.
★**버전축만 보면 «해당됨»** 이므로, 판정 근거는 전적으로 도달성이다.

권고가 지목한 것은 **`StackSlot<'_, T>`**(= `listener!` 매크로가 만드는 스택 할당 리스너)의
무조건적 `Send`/`Sync` 구현이며, 성립 전제는 **`Event::with_tag` 로 세운 `!Send` 태그 타입**이
스레드를 넘는 것이다. 두 축 모두 부재 —

- **의존 경로**: `Cargo.lock` 역의존 파싱 결과 소비자는 **`jvm 0.0.1` 단 하나**
  (= `[patch]` 로 고정한 `Jun025/RustJava` fork `c66f08d4`). 다른 크레이트 **0건**.
- **fork 실사용**(체크아웃 원본 grep): `jvm/src/jvm.rs:12 use event_listener::{Event, EventListener};`
  뿐이고, 실제 사용은 `Event::new()`(→ 태그 `()` = `Send + Sync`) + `.listen()`(→ **힙** `EventListener`)
  2곳(`jvm.rs:475 object_listen`, `753 get_or_create_monitor`).
  **`listener!` 0건 · `StackSlot` 0건 · `Event::with_tag` 0건**
  (`listener!|with_tag|StackSlot` 전수 grep 2건은 전부 `classfile/src/constant_pool.rs` 의
  **`parse_with_tag`** — JVM 상수풀 파서로 무관).
- **우리 repo 소스**: `event[-_]listener|EventListener` grep **22건 — 전건이 «에뮬레이트되는 자바
  클래스 이름»** (`org/kwis/msp/lwc/EventListener`, `org/kwis/msp/lcdui/JletEventListener`)이고
  Rust 크레이트와 **무관**. ★이름 충돌이라 순진한 grep 은 «22건 도달» 로 오독된다 — **실 도달 0건**.

⇒ **취약 타입이 의존 폐포 어디에서도 생성되지 않고**(1축), **성립 전제인 `!Send` 태그도 부재**(2축).
독립 2축이 각각 판정을 지지한다. 상향(`5.4.2`)은 `jvm` 의 요구 `^5.4` 안이라 무마찰이지만,
**이 티켓은 판정·등재 범위이므로 lockfile 무변경**으로 남긴다.

#### ⓑ (구 **A-3** · 2026-09-08 해소분 → C-3) `spin` 0.12.0 yanked — ★**yanked 는 취약점이 아니다**(성격부터 가른다)

- **취약점이 아닌 이유**: RustSec 에 `spin` 권고는 3건뿐이고 **셋 다 우리 설치본에 미해당** —
  RUSTSEC-2019-0013 `patched = [">= 0.5.2"]` · RUSTSEC-2023-0031 `patched = [">= 0.9.8"]`
  (둘 다 `0.12.0` 이 이미 상회) · RUSTSEC-2019-0031(`unmaintained`)은 `unaffected = [">= 0"]` 로
  **무력화된 이력 항목**. `yanked` 는 advisory-db 가 아니라 **crates.io 인덱스 상태**이며,
  `cargo audit` 도 이를 `warning: yanked` 로만 보고한다(**exit 0**). 즉 **«알려진 취약점» 신호가 아니다.**
- **그럼에도 문제일 수 있는 이유**(무시하면 안 되는 축): yanked 는 «저자가 이 버전을 쓰지 말라고
  선언» 이다. 실측한 yank 형상은 **광범위·동시다발**이다 —
  `0.9.7 · 0.9.8 · 0.10.0 · 0.11.0 · 0.12.0 · 0.12.1` 이 모두 yanked 이고,
  **2026-07-13 하루에 6개 라인의 패치본이 동시 발행**(`0.7.2 · 0.8.1 · 0.9.9 · 0.10.1 · 0.11.1 · 0.12.2`).
  전 라인 백포트 팬아웃은 통상 **건전성 결함**의 형상이다.
- **실제 사유 확정**(추정하지 않고 원문을 떴다 — `.crate` 2본 내려받아 diff): 패키징된
  `CHANGELOG.md` 가 사유를 명시한다. **`0.12.1`** = `lock_api` 인터페이스의 `RwLock::try_upgrade`
  경로 unsoundness(+ `LazyLock` 의 `Sync` 구현 완화) · **`0.12.2`** = `Once::force_into_inner` ·
  `Once::try_into_inner` · `Once::into_inner_unchecked` unsoundness.
  ※ 이 사유는 **GitHub `mvdnes/spin-rs` 에서는 확인되지 않는다** — 그 repo 의 최신 커밋은
  2026-05-14, CHANGELOG 최신 항목은 `0.11.0` 이라 **0.12.x 이력 자체가 없다**(발행은 공동 소유자
  `zesterer` 경유). ★**사유 확인은 crates.io 패키지 본문이 유일 경로**라는 점을 기록해 둔다.
- **⇒ 도달 불가 판정**: 우리는 `spin` 을 **`default-features = false`, `features = ["spin_mutex","rwlock"]`**
  로 쓴다(`Cargo.toml:46`, 워크스페이스 6 크레이트가 이를 상속). spin 의 feature 표상
  **`once` 미활성 ⇒ `Once` 자체가 컴파일되지 않고**(0.12.2 결함 부재),
  **`lock_api` 미활성 ⇒ `dep:lock_api_crate` 미링크**(0.12.1 결함 부재),
  `lazylock = ["once"]` 도 미활성. **기계 확증**: `Cargo.lock` 의 `spin` 블록에 **의존 항목이 아예 없다**
  (트리의 `lock_api` 는 winit 계열 `parking_lot` 소비분이고 spin 과 무관).
  소스 실사용도 `spin::` 전수 **13건 = `Mutex` 12 + `RwLock`/`RwLockWriteGuard` 1** 뿐이고,
  `Once` **0 · `lock_api` 0 · `upgradable_read`/`try_upgrade` 0 · `*into_inner*` 0**.
- **결론**: **취약점 아님 · 결함 도달 불가**. 다만 yanked 의존은 «저자 비권장 + 신규 lockfile 생성 시
  재현 불가» 라는 **위생 부채**이므로 상향 자체는 하는 게 맞다 — **별건 발권**.

### B. upstream `dlunch/wie` 이슈 9건 — 배치1 이월분 (2026-08-01 **재조회 실측**)

배치1 done §5(b) 의 표를 **그대로 옮긴 뒤 현재 상태만 재확인**했다(목록 신규 작성 아님).
★**우리는 이 repo 에 close·label 권한이 없다**(`gh api repos/dlunch/wie` → `pull:true` 외 전부 false ·
`Jun025/wie` 는 fork 라 Issues 비활성). 따라서 이 표는 **추적용**이며 upstream 조작은 하지 않는다.

| # | 제목 | 성격(배치1 분류) | **2026-08-01 재조회** | 분류 판정 |
|---|---|---|---|---|
| **1292** | LGT `java_import_10`(import table 0x64) — blocks `Display.setCurrent()` | 엔진 결함 · **최우선 후보** | ★**CLOSED/COMPLETED**(2026-07-31, 작성자 `jjongjjongs` 자진 종결) | ★**변경** — 아래 ※ 참조 |
| **1260** | 영웅서기5 LGT — Unknown SVC id 1409 | 엔진 결함(미구현 SVC) | OPEN(2026-07-27 갱신) | **유지** — 실질 개발 대상 |
| **1122** | Wie 실행중 게임 정지 현상 | 크래시/행 — 재현 필요 | OPEN(2026-05-10, 정체) | **유지** — 실질 개발 대상 |
| **1240** | 서울타이쿤2 | 게임 호환 리포트 | **OPEN/REOPENED**(2026-07-27) — KTF 기동 성공 PR #1291 이 upstream 에 올라옴 | **유지**(호환 리포트) · upstream 에서 진행 중 |
| **1130** | 레이카르나 LGT | 게임 호환 리포트 | OPEN(2026-03-22, 코멘트 0) | **유지** |
| **980** | Sideloading download data | 기능 요청 | OPEN(2025-09-17) | **유지** |
| **1152** | Feat.req. Offline portable version | 기능 요청 | OPEN(2026-04-29) | **유지** |
| **1253** | 메이플스토리 지원 예정 문의 | **문의**(코드 변경 아님) | OPEN(2026-07-18) | **유지 — 구현 대상에서 분리** |
| **1127** | 와일드프론티어 지원 가능 문의 | **문의**(코드 변경 아님) | OPEN(2026-04-30) | **유지 — 구현 대상에서 분리** |

- ⇒ **분류 갱신**: 배치1 이 «실질 개발 = 1292·1260·1122» 라 했으나 **1292 가 종결**되어
  현재 실질 개발 후보는 **1260 · 1122 2건**이다. 문의 2건(1253·1127) 분리는 **유지**.
- ※★**1292 종결이 우리 쪽 블로커를 해소한 것은 아니다.** 그 이슈의 실체는 **트랙② §7 벽**
  (LGT AOT-Java 의 `0x64` ordinal→native 등록표)과 같은 문제이고, upstream 코멘트에서 메인테이너가
  **저작권 사유로 펌웨어/공식 에뮬레이터 리버싱을 하지 않는다**고 명시했다(2026-07-27, `dlunch`).
  즉 **«upstream 에서 닫혔다» = «해결됐다» 가 아니라 «upstream 이 다루지 않는다»** 에 가깝다 —
  아래 트랙② «실기 트레이스 필요 · 동결» 판단은 **그대로 유효**하다.
- **본 티켓의 범위는 분류·등재까지다 — 구현 0건**(코드 변경 없음). 개발은 건별 발권 대상.

### C. 해소분 — **노출 판정 보존** (2026-09-06 신설 `[wie-record-dependency-exposure-verdict-for-next-advisory]`)

> ★★**A 와 목적이 다르다 — 섞지 마라.** A 는 «아직 남아 있는 경고»의 정본이고 그 행 수는 위 절이 적은
> 「경고 수 == 행 수」 불변식에 묶인다. **C 는 «이미 해소된» 자문의 «노출 판정»을 보존하는 자리**이고
> ★**그 불변식 «밖»이다**(해소분은 `cargo audit` 이 더는 출력하지 않는다 — 여기 행이 늘어도 A 는 안 흔들린다).
>
> ★**왜 남기나**: 자문 하나를 만나면 우리가 실제로 답해야 하는 것은 「버전이 패치본인가」가 아니라
> ★**「우리가 그 결함 «경로»를 타는가」**다. 그 판정은 손으로 여러 축을 재야 나오는데, 남기지 않으면
> **다음 자문 때 처음부터 다시 판다.**
> ★★**그리고 그 판정에는 «유효기간»이 있다** — 대개 «그때 그 판본의 소스»를 읽어 낸 결론이라
> **의존성이 움직이면 다시 재야 한다.** 그래서 아래 표에 **판정 유효 범위** 칸이 있다.
> ★★**«움직인다»는 «올라간다»가 아니다 — 이 칸의 초판이 «올리면»이라고만 적어 3일 red 를 놓쳤다**
> (2026-09-19 `wie-base-swap-must-not-silently-revert-ledger-section-c`). 실제로 문 것은 ★**lockfile 이
> «통째로 교체»될 때**다: base swap `36df9c31` 이 `rtrb` **0.3.5 → 0.3.4**(C-1 이 해소한 판본) ·
> `event-listener` **5.4.2 → 5.4.1**(C-2 가 해소한 판본)로 **되돌렸고**, 그 방향은 이 칸의 문면이 가리키지 않았다.
> ⇒ ★**이 칸이 겨누는 사건은 셋이다**: ⑴의존성 **상향** ⑵★**lockfile·매니페스트의 통째 교체**(base swap ·
> upstream 병합 · `cargo update` 전량) ⑶**판정의 전제가 바뀜**(feature 조합 · `[patch]` 핀 — 버전이 그대로여도 무효가 된다).
> ★**그러므로 base 를 갈아끼우는 회차는 이 표의 C 행을 «전건» 재확인하라.**
> ★**그 칸이 빈 행을 만들지 마라** — 유효 범위 없는 판정은 낡은 채로 권위 있게 인용된다.
> ★★**[2026-09-20] 이제 그 한 문장을 «기계»가 본다** — `scripts/check-ledger-c-validity-scope.mjs`
> (PR 마다 도는 `contract` 잡 · node 전용 ~10ms). ★**보는 것은 «비었는가»뿐이다** — 내용의 진위도,
> lockfile 과의 대조도 아니다(아래 「두 벌을 만들지 마라」 절이 그 둘을 기각한 그대로다).
> ★**표를 옮기거나 그 칸을 마지막에서 밀어내면 검사기는 «통과»가 아니라 «못 쟀다(rc=2)»로 운다** —
> 그때는 이 표와 함께 그 검사기도 옮겨라. 근거·실측 = `docs/report/0197`.
>
> ★★**단 «기계가 이미 잡는 것»을 여기서 다시 만들지 마라 — 실측으로 확인했다**(같은 회차 · 현 `origin/main` 기준):
> ⒜**게이팅 계급**(C-1 형) `rtrb` 0.3.5→0.3.4 ⇒ **`cargo audit` rc=1**
> ⒝**비게이팅 계급**(C-2 형) `event-listener` 5.4.2→5.4.1 ⇒ `cargo audit` rc=0 이나
>   **`scripts/check-audit-warnings.mjs` rc=1**(§A 집합 동등성이 문다)
> ⇒ ★**두 계급 다 이미 red 로 말한다.** 이 표를 lockfile 과 대조하는 «새 검사기»는 **같은 것을 두 번 잡는 기구**이고,
> 그것이 이 저장소가 반복해 규탄한 «두 벌»이다. ★**남은 결함은 «탐지»가 아니라 «그 red 를 언제·어디서 보는가»**이고
> (schedule 전용이라 PR 단계에서 안 보였다) 그쪽은 **별 회차**의 몫이다.

| # | 자문 | 대상 | 처분 | 노출 판정 | ★**판정 유효 범위** |
|---|---|---|---|---|---|
| **C-1** | RUSTSEC-2026-0274 | `rtrb`(간접 — `wie_cli → rodio → rtrb`) | `cargo update -p rtrb` **0.3.3 → 0.3.5**(`Cargo.lock` 2줄 · `Cargo.toml` 무접촉) | ★**타지 않는다**(3축 · 아래 ⓒ) | ★**`rodio@0.22.2` 기준** — ⓒ⑵ 가 그 판본의 소스 실측이다. **rodio 를 올리면 ⑵를 다시 재라.** ⓒ⑴⑶ 은 우리 코드/타입 축이라 rodio 와 무관하다 |
| **C-2**<br>(구 **A-2**) | RUSTSEC-2026-0221 | `event-listener`(간접 — `[patch]` RustJava `jvm` 단독 소비) | ★**해소 2026-08-08** — `22df9531`(PR **#55** · `wie-supply-chain-cargo-updates-a2-a3`) 에서 `5.4.1` → **`5.4.2`** = 권고 `patched = [">= 5.4.2"]` 경계 도달. **2026-09-08 `Cargo.lock` 재확인 = `5.4.2`** | ★**도달 불가**(2축 · 위 ⓐ) — 상향 «전»에도 타지 않았다 | ★**상향으로 «버전축»은 영구 해소** — 이제 도달성 판정 없이도 경고가 없다. ⓐ 의 2축은 **`jvm` 이 `listener!`/`Event::with_tag` 를 안 쓴다**는 그때의 fork 소스 실측이라, **RustJava 핀을 옮기면 다시 재라**(다시 affected 구간으로 내려갈 때만 필요) |
| **C-3**<br>(구 **A-3**) | **권고 없음**(yanked) | `spin`(직접 — `Cargo.toml:46` · 워크스페이스 6 크레이트 상속) | ★**해소 2026-08-08** — 같은 커밋 `22df9531` 에서 `0.12.0`(yanked) → **`0.12.2`**. **2026-09-08 `Cargo.lock` 재확인 = `0.12.2`** | ★**도달 불가**(feature 축 · 위 ⓑ) — 상향 «전»에도 타지 않았다 | ★**`default-features = false, features = ["spin_mutex","rwlock"]` 가 전제다** — `once`/`lazylock`/`lock_api` 를 켜면 ⓑ 의 판정이 무효가 된다(0.12.1·0.12.2 결함이 정확히 그 두 축이다) |
| **C-4** | RUSTSEC-2026-0285 | `rustls`(간접 — `wie`/`wie-app` → `sentry 0.49.2` → `ureq 3.4.1` → `rustls`) | ★**해소 2026-09-19** — `0.23.44` → **`0.23.45`** = 권고 `Upgrade to >=0.23.45` 경계 도달(`Cargo.lock` 2줄 · `Cargo.toml` 무접촉) | ★**노출 분석을 «하지 않았다» — 버전축으로만 닫았다.** 잰 것은 «범위» 하나뿐이다: ★**배포되는 WASM 아티팩트에는 없다** — `cargo tree -p wie_featurephone --target wasm32-unknown-unknown -i rustls` → **`did not match any packages`**(대조군 `wie-backend` 는 정상 출력 ⇒ 빈 답이 아니라 «부재»다). 도달면은 **네이티브 데스크톱/앱 호스트뿐**이고, TLS 핸드셰이크 경로를 우리가 타는지는 **재지 않았다** | ★**`sentry@0.49.2`/`ureq@3.4.1` 기준의 «경로» 실측이다** — 그 둘을 올리면 다시 재라. ★**도달성 판정이 «없으므로» 이 행을 「안 탄다」의 근거로 인용하지 마라** — 다시 affected 구간으로 내려가면 그때 처음부터 재야 한다 |
| **C-5** | RUSTSEC-2026-0338 · 0340 · 0343 | `quinn-proto`(간접 — `sentry 0.49.2` → `reqwest` → `quinn` → `quinn-proto`, ★**lockfile 에만 있다**) | ★**해소 2026-10-23** — `cargo update -p quinn-proto` **0.11.17 → 0.11.19**(권고 `>=0.11.18`) | ★**빌드 그래프 0** — `cargo tree -i quinn-proto -e all --target all` → `nothing to print`(활성 feature 로는 컴파일조차 안 된다). 도달성 판정이 아니라 «부재» 실측이다 | ★**`sentry@0.49.2` 의 feature 조합 기준** — sentry 를 올리거나 `reqwest` 의 http3/QUIC feature 가 켜지면 다시 재라 |
| **C-6** | RUSTSEC-2026-0346 · 0347 · 0348 · 0349 | `rustls`(간접 — C-4 와 같은 `sentry → ureq → rustls`) | ★**해소 2026-10-23** — `cargo update -p rustls` **0.23.45 → 0.23.46**(권고 `>=0.23.46`) | ★**버전축으로만 닫았다**(C-4 와 같은 처분) — WASM 아티팩트에는 없다(`cargo tree -p wie_featurephone --target wasm32-unknown-unknown -i rustls` → rc=101 «package ID specification rustls did not match any packages» — `wie_featurephone` 의 해소 그래프에 `rustls` 가 아예 없다 · `--target all` 도 같다 · 2026-11-22 cargo 1.99.0 재측. ★종전 인용 `-p wie-featurephone` 은 없는 패키지 이름이었고 cargo 는 그것을 오류 없이 받아 **다른(더 넓은) 범위**를 쟀다 — 그때의 `nothing to print` 는 이 패키지에 대한 답이 아니었다). 네이티브 호스트의 TLS 경로를 타는지는 **재지 않았다** | ★**`sentry@0.49.2`/`ureq@3.4.1` 기준의 «경로» 실측** — 그 둘을 올리면 다시 재라. 「안 탄다」의 근거로 인용하지 마라 |
| **C-7** | RUSTSEC-2026-0382 | `rustls-webpki`(간접 — `rustls` 경유) | ★**해소 2026-10-23** — **0.103.15 → 0.103.16**(권고 `>=0.103.16, <0.104.0-alpha.1`) | ★**버전축으로만 닫았다** — WASM 에 없다(같은 명령 `nothing to print`) | ★**C-6 과 같다** — `rustls` 를 0.24 계열로 올리면 `rustls-webpki` 계열도 바뀌니 다시 재라 |
| **C-8** | RUSTSEC-2026-0381 | `webpki-roots`(간접 — `sentry → ureq → webpki-roots`) | ★**해소 2026-10-23** — **1.0.9 → 1.0.11**(권고 `>=1.0.10`) | ★**버전축으로만 닫았다**(번들 루트 인증서 목록 갱신) — WASM 에 없다 | ★**`ureq@3.4.1` 기준** — ureq 를 올리면 다시 재라 |
| **C-9** | RUSTSEC-2026-0383 | `webpki-root-certs`(간접 — `rustls-platform-verifier` 경유, ★**lockfile 에만 있다**) | ★**해소 2026-10-23** — **1.0.9 → 1.0.11**(권고 `>=1.0.10`) | ★**빌드 그래프 0** — `cargo tree -i webpki-root-certs -e all --target all` → `nothing to print` | ★**C-5 와 같다** — sentry/reqwest feature 조합이 바뀌면 다시 재라 |
| **C-10**<br>(구 **A-4**) | **권고 없음**(yanked) | `chacha20`(간접 — `wie_cli → rodio → rand_distr → rand → chacha20`) | ★**해소 2026-11-22** — `cargo update -p chacha20` **0.10.1(yanked) → 0.10.2** | ★**도달 불가**(3축 · 위 ⓓ) — 상향 «전»에도 타지 않았다. WASM 아티팩트에는 없다(`cargo tree -p wie_featurephone --target wasm32-unknown-unknown -i chacha20` → `did not match any packages`) | ★**상향으로 «버전축»은 해소** — ⓓ 의 축1 은 `rodio@0.22.2` 소스 실측이라, lockfile 이 통째로 바뀌어 yanked 판본으로 돌아가면 그때 다시 재라 |
| **C-11** | RUSTSEC-2026-0446 · 0448 · 0455 · 0552 · 0553 · 0554 | `actix-http`(간접 — `wie`(네이티브 호스트 `wie_cli`) → `sentry 0.49.2` 의 **선택** 의존 `sentry-actix`, ★**lockfile 에만 있다**) | ★**해소 2026-11-22** — `cargo update -p actix-http` **3.13.5 → 3.22.0**(권고 하한 중 최고 `>=3.21.3`) | ★**빌드 그래프 0** — `cargo tree -i actix-http -e all --target all` → `nothing to print`(sentry 의 `actix` feature 를 켜지 않아 컴파일조차 안 된다 · 우리는 HTTP 서버를 띄우지 않는다). 도달성 판정이 아니라 «부재» 실측이다 | ★**`sentry@0.49.2` 의 feature 조합 기준** — sentry 를 올리거나 `actix` feature 가 켜지면 다시 재라 |
| **C-12** | RUSTSEC-2026-0447 | `actix-web`(간접 — C-11 과 같은 `sentry-actix` 경유, ★**lockfile 에만 있다**) | ★**해소 2026-11-22** — `cargo update -p actix-web` **4.15.0 → 4.20.0**(권고 `>=4.18.2`) | ★**빌드 그래프 0** — `cargo tree -i actix-web -e all --target all` → `nothing to print` | ★**C-11 과 같다** |
| **C-13** | RUSTSEC-2026-0538 | `quinn-udp`(간접 — `sentry 0.49.2` → `reqwest` → `quinn` → `quinn-udp`, ★**lockfile 에만 있다**) | ★**해소 2026-11-22** — `cargo update -p quinn-udp` **0.5.15 → 0.5.16**(권고 `>=0.5.16, <0.6.0`) | ★**빌드 그래프 0** — `cargo tree -i quinn-udp -e all --target all` → `nothing to print` | ★**C-5 와 같다** — sentry/reqwest 의 http3/QUIC feature 조합이 바뀌면 다시 재라 |
| **C-14** | RUSTSEC-2026-0486(`unsound` 경고) | `rustix` 1.1.x(간접 — `winit` 의 리눅스 백엔드: `polling`·`wayland-*`·`x11rb`·`softbuffer`·`drm-ffi`·`gethostname`. `0.38.44` 는 비해당) | ★**해소 2026-11-22** — `cargo update -p rustix@1.1.4` **1.1.4 → 1.1.6**(권고 `>=1.1.6`) | ★**버전축으로만 닫았다.** 잰 것은 범위뿐이다 — 결함은 `rustix::fs` 의 xattr 6함수이고 우리 `.rs` 에 `xattr` 호출 **0건** · 리눅스 데스크톱 호스트에서만 컴파일된다(이 Mac 의 호스트 타깃 `cargo tree -i rustix@1.1.6` → `nothing to print`) · WASM 에 없다(`did not match any packages`). 위 소비 크레이트들이 xattr 를 부르는지는 **재지 않았다** | ★**`winit@0.30.13` 의 리눅스 의존 기준** — winit 을 올리거나 rustix 가 1.1.6 아래로 내려가면 다시 재라. 「안 탄다」의 근거로 인용하지 마라 |
| **C-15** | RUSTSEC-2026-0386(`unsound` 경고) | `tokio`(간접 — `sentry 0.49.2` 의 선택 의존 `reqwest`·`sentry-actix` 계열, ★**lockfile 에만 있다**) | ★**해소 2026-11-22** — `cargo update -p tokio` **1.53.1 → 1.54.1**(권고 `>=1.53.3`) | ★**빌드 그래프 0** — `cargo tree -i tokio -e all --target all` → `nothing to print` | ★**C-11 과 같다** — sentry 의 feature 조합이 바뀌어 tokio 가 그래프에 들어오면 다시 재라 |
| **C-16**<br>(구 **D-1 · D-2 · D-3**) | RUSTSEC-2026-0367 · 0368 · 0369 · 0429 · 0545 · 0546 · 0547 · 0548 | `zip`(직접 — `wie-backend/Cargo.toml` · 간접 — `rustjava-runtime`) | ★**해소 2026-11-22**(`wie-upstream-sync2-s1-rustjava-pin-0-4-1-before-upstream-sync`) — RustJava 핀 `^0.1.1` → `^0.4.1`(`rustjava-runtime 0.4.1` 은 `zip ^9.0.5`) + `wie-backend` `zip ^8.6` → `^9.0` 로 lockfile 의 zip 이 **8.6.0 → 9.8.1** 하나가 됐다. 두 워크플로의 `--ignore` 8개를 지웠고 무-플래그 `cargo audit` 이 **0건**이다 | ★**도달 불가였다**(상향 «전» 판정 — 구 D 행의 논증 그대로): 0367·0368·0369·0429·0546·0548 은 «파일시스템으로 풀기» API(`ZipArchive::extract`·`extract_unwrapped_root_dir`·`ZipStreamReader`·`read_zipfile_from_stream`)의 결함이고 두 소비자 모두 `ZipArchive::new(Cursor)` + `by_index`/`by_name` 으로 메모리에 읽기만 했다(호출 **0건**). 0545(`aes-crypto`)·0547(`legacy-zip`)은 꺼진 feature 뒤라 컴파일되지 않았다 | ★**버전축으로 닫았다** — zip 이 9.0.5 아래로 되돌아가면(base swap · lock 재생성) 여덟 건이 다시 뜬다. 위 호출 0건은 `wie-backend/src/lib.rs`(2026-11-22)와 `rustjava-runtime 0.1.1` 소스 실측이라, 판을 되돌리지 않더라도 `extract`·`ZipStreamReader` 를 쓰기 시작하면(0548 의 수정은 옵트인 `enforce_header_consistency(true)`) 다시 재라. zip 9 는 엔트리 이름을 «UTF-8 플래그»가 아니라 «바이트가 UTF-8 로 유효한가»로 읽는다 — 코퍼스 대조는 `docs/report/0572` |
| **C-17**<br>(구 **A-5**) | RUSTSEC-2026-0543(`unmaintained` 경고) | `chrono`(직접 — `wie-lgt` · 간접 — `rustjava-runtime`) | ★**해소 2026-11-23** — PR **#616**(`cbb7bcb5d` · 조각 S1b · `docs/report/0584`): RustJava 핀 `=0.4.1` → `=0.5.1`(`rustjava-runtime 0.5.1` 이 날짜 계산을 `jiff` 로 옮겼다) + `wie-lgt` 의 `chrono ^0.4` → `jiff ^1.0` 로 lockfile 에서 `chrono 0.4.45` 가 빠졌다(`name = "chrono"` **0건** · 2026-11-26 재확인). ★**올린 것이 아니라 «걷어냈다»** — 권고가 `patched = []` 라 올릴 판본이 없었다 | ★**결함 경로가 있는 자문이 아니었다**(구 A-5 의 판정 그대로) — «유지보수 종료» 신호이고 전 판본이 해당이었다. 해소 «전»에는 ★**배포 WASM 에 실려 있었다**(소비자 = `wie-lgt` 의 `runtime/stdlib.rs` 직접 + `rustjava-runtime 0.1.1` 의 `java.util.Date`·`GregorianCalendar`·`SimpleDateFormat`). 지금은 없다 — `cargo tree -p wie_featurephone --target wasm32-unknown-unknown -i chrono` → `did not match any packages`(2026-11-26) | ★**«부재»로 닫았다 — `chrono` 가 lock 에 다시 들어오면 경고도 그날 돌아온다**(전 판본 해당 · `patched = []`). 들어오는 길은 셋이다: ⑴RustJava 핀이 0.5.1 아래로 내려간다(`rustjava-runtime` 0.1.1 ~ 0.4.2 는 전부 `chrono ^0.4` — crates.io 인덱스 2026-11-22 실측) ⑵우리 크레이트가 `chrono` 를 다시 의존한다 ⑶lockfile 이 통째로 바뀐다. 그때는 새 A 번호로 등재하라(A-5 는 재사용하지 않는다). 대신 들어온 `jiff 1.0.2` 는 2026-11-26 `cargo audit` 에 경고 0건이다 |
| **C-18** | RUSTSEC-2026-0649 · 0650 · 0659 | `serde_json`(직접 — `wie-web/Cargo.toml` · 간접 — `wie`(`cli` feature) → `sentry 0.49.2` → `sentry-core`·`sentry-types`. workspace 밖 `wie-app` 도 직접 의존하나 자기 lockfile 이 없어 이 lock 에 실리지 않는다) | ★**해소 2026-12-12** — `cargo update -p serde_json --precise 1.0.157` **1.0.151 → 1.0.157**(권고 하한 0649·0650 `>=1.0.157` · 0659 `>=1.0.156`). `Cargo.lock` 2줄 · `Cargo.toml` 무접촉 · 함께 오른 전이 의존 **0** | ★**버전축으로만 닫았다.** 잰 것은 범위와 feature 둘이다. ⑴배포 WASM 아티팩트에는 없다 — `cargo tree -p wie_featurephone --target wasm32-unknown-unknown -i serde_json` → `did not match any packages`(`--target all` 도 같다 · 대조군 `-p wie-web` 은 정상 출력). ⑵0649(`RawValue`)는 `raw_value` feature 뒤다 — 켜진 feature 는 `default`·`std` 뿐이고(`cargo tree -e features -i serde_json`) 우리 `.rs` 에 `RawValue` **0건**이라 그 코드는 컴파일되지 않는다. ⑶0650(`Value` 파싱의 스택 넘침)·0659(맵 키 `bool` 의 오류 문구)는 **재지 않았다** — 소비 자리는 upstream 웹 호스트 `wie-web/src/rust/host.rs:49`(JS 호스트의 저장소 응답을 `T: DeserializeOwned` 로 읽는다)와 네이티브 호스트의 `sentry` 내부이고, 그 입력이 결함 형상에 닿는지는 보지 않았다 | ★**`serde_json` 의 feature 가 `default`·`std` 인 동안의 ⑵, `sentry@0.49.2` 기준의 소비 경로다** — `raw_value`·`unbounded_depth` 가 켜지거나 sentry 를 올리면 다시 재라. `wie_featurephone` 이 `serde_json` 을 의존하기 시작하면 ⑴이 무효다. lockfile 이 통째로 바뀌어 1.0.157 아래로 내려가면 세 건이 그날 다시 red 다(이 회차 실측: `--precise 1.0.151` 로 되돌리면 `3 vulnerabilities found!` · rc 1). ⑶을 「안 탄다」의 근거로 인용하지 마라 |

> ★★**C-1·C-2 는 «되살아났다가 복원됐다» — 이 표를 「한 번 해소하면 끝」으로 읽지 마라.**
> 2026-09-19 `wie-security-audit-schedule-red-three-days-unattended`:
> base swap `36df9c31` 이 **C-1 `rtrb` 0.3.5 → 0.3.4** · **C-2 `event-listener` 5.4.2 → 5.4.1** 로 되돌렸고,
> 그 회차가 `cargo update -p rtrb --precise 0.3.5` · `-p event-listener --precise 5.4.2` 로 **원래 값에 복원**했다.
> ★**각 행의 「해소 2026-08-08」·「2026-09-08 재확인」은 그대로 사실이다** — 거짓이 된 것은 «그 뒤로도 그렇다»는 «추정»이고,
> 그 추정은 이 표가 아니라 **읽는 사람**이 했다. ⇒ ★**C 행은 «판정»의 보존이지 «현재 lockfile»의 증명이 아니다.**

#### ⓒ C-1 `rtrb` RUSTSEC-2026-0274 — 「목록에 있다」와 「그 경로를 탄다」를 갈랐다

자문 요지: `ReadChunk::commit` 에서 **원소의 `Drop` 이 panic 하면** double free / use-after-free.
★**세 축을 «수»로** 재서 「안 탄다」로 끝냈다(2026-09-06 · `[wie-rustsec-2026-0274-rtrb-double-free-audit-red]`):

⑴ **우리 소스 축** — 워크스페이스 `.rs`/`.toml` 전수에서 `rtrb|ReadChunk` ★**0건**.
   `wie_cli/src/main.rs:26` 이 쓰는 rodio 표면은 `DeviceSinkBuilder`·`Player`·`SamplesBuffer`·
   `SampleTypeConverter` = **재생 전용**이다.
⑵ **rodio 내부 축**(★**판본 의존 — 위 유효 범위 칸이 가리키는 그 축**) — rodio 가 `rtrb` 를 쓰는 곳은
   `src/microphone.rs` **한 파일뿐**인데 그 파일의 `read_chunk|ReadChunk|.commit` ★**0건**
   (실사용은 `pop()`·`slots()`) ⇒ **취약 함수가 애초에 호출되지 않는다.**
⑶ **타입 축** — 원소 타입 `rodio::Sample = Float = f32`(`common.rs:31,43`) = ★**`Drop` 구현 없음**
   ⇒ 자문의 전제(「원소의 `Drop` 이 panic 한다」)가 **구조적으로 성립 불가**.

★**그럼에도 올린 이유**: Constraint 5 가 「no ignores」를 잠그므로 «예외 처리»는 선택지가 아니었고,
rodio 요구가 `^0.3.2` 라 **rodio 를 건드리지 않고** 패치판으로 갈 수 있었다(가장 싼 처분).
⇒ ★**실보안 이득은 0에 가깝다** — 값한 것은 daily red 를 끈 것과, rodio 가 나중에 `read_chunk` 를
쓰더라도 이미 패치판이라는 것뿐이다. **그 사실을 숨기지 않는다.**

### D. 이름 억제 — **취약점인데 «올려서» 못 닫은 것** (2026-10-23 신설 `[wie-rust-audit-main-red-since-1018-advisory-batch]`)

> ★**A·C 와 목적이 다르다.** A 는 비게이팅 «경고», C 는 «해소분»의 판정 보존이고, **D 는 지금도 lockfile 에 있는
> «취약점»을 Constraint 5 의 단서(「이름 + 도달성 논증」)로 `--ignore` 한 것**이다. ★**D 행 하나 = `--ignore` 하나** —
> `scripts/check-audit-warnings.mjs` 의 IGNORES 절이 ⑴`rust-audit.yaml`·`pr-audit.yml` 두 줄의 목록이 같은가
> ⑵억제한 ID 를 무-억제 `cargo audit` 이 아직 내는가(안 내면 «낡은 억제» — 지우고 행을 C 로 옮겨라)
> ⑶억제한 ID 마다 여기 행이 있는가 — 셋 다 **red** 로 본다(매일 Security audit 잡).
> ★**처분 순서는 «올리기 먼저»다** — 이 표에 행을 더하기 전에 `cargo update -p` 와 상위 크레이트의 요구 범위를 먼저 재라.

| # | 자문 | 대상 | 왜 못 올렸나 | ★도달성 논증 | 해제 조건 |
|---|---|---|---|---|---|

> ★**[2026-11-22] 이 표는 지금 0행이다** — D-1·D-2·D-3(zip 8건)은 lockfile 의 zip 이 9.8.1 이 되어 해소됐고 판정은 **C-16** 으로 옮겼다. 두 워크플로의 `cargo audit` 줄에 `--ignore` 는 다시 0개다.

## 두 트랙 — 엔진 정상화 현황

**트랙 ① 타이틀 회수(모드 A — 자율주행 진행 중)**
- **회귀 베이스라인**(`scripts/smoke_gate_baseline.tsv`): **292 타이틀 부팅+렌더 PASS — KTF 190 / LGT 52 / SKT 50**(2-run 교집합 검증, 게임파일 미포함·식별자만). 게이트는 부팅+렌더만 판정(입력 생존은 비게이팅 어드바이저리). 구 스냅샷(2026-07-02) 202 대비 **+90**.
- **커버리지 오딧 승격(2026-07-13)**: 코퍼스 전량(ktf190/lgt54/skt50=294) 대비 기존 261 등재분을 대조해 "PASS-both 이나 미등재" 후보 **31종(전부 SKT)** 특정 → 각 타이틀 SKT 2-run 독립 실행(A/B 각 SKT50/50 전수 PASS)으로 교집합 승격, **261→292**. 후보가 SKT 뿐인 이유: KTF 코퍼스 190=베이스라인 190(전량 등재 완료), LGT 코퍼스 54 중 52 PASS 전량 등재(FAIL 2 제외). 승격 후 전체 코퍼스 2-run 재검증 — 두 런 모두 **292 전수 회귀-0·absent 0**. baseline.tsv 데이터 등재만(엔진 런타임 무변경, 회귀-0 자명).
- **제외 2건(등재 금지)**: `lgt/놈ZERO` = 기지의 per-game FAIL(누락 blit SVC 아님, 게임별 near-blank). `lgt/하이브리드` = 선재 핀 이슈(널점프 inject runaway) **PENDING·미접촉** — 승격/수정 금지.
- **d7b5b024(sec/audit-green 머지) 게이트 소급 확정(2026-07-10)**: 코퍼스 복귀 후 2-run 실측 — 두 런 모두 **베이스라인 261 전수 회귀-0**(294 중 292 PASS, FAIL 2건은 두 런 동일한 비-베이스라인 LGT 타이틀 놈ZERO·하이브리드). crossbeam-epoch 0.9.20 등 lockfile 패치 상향의 회귀-블라인드 해소. ② has_exited getter 변경은 wasm32 전용 `wie_web` 한정 — 네이티브 `wie_validate` 바이너리 sha256 동일 실증(재컴파일 미발생, wie_cli 의존트리 무관)으로 동일 2-run 이 변경 후 트리에도 유효.
- 최근 리듬(git log): WIPI-Java/MIDP 메서드 보강 · RustJava 포크 핀 상승(트랙2 클러스터 다수 귀속: readUnsignedByte·TimeZone·Byte 등) · 결정적 실행기(BTreeMap 폴링·스레드 스케줄링 = 구 트랙1 반영)로 232→261.
- dispatch 의 `confirmedPlatforms` 는 **KTF·SKT·LGT**(2026-07-14 LGT 승격). SKT 는 코퍼스 50종 전량 베이스라인 등재. **LGT 는 clet 52종 confirmed** — 셸이 `lgt_compile_model()==="aot-java"` 로 AOT-Java 24종을 사전 제외하므로 confirmed 는 **clet 서브셋 정식 지원**을 의미. ★**단 그 괄호에 있던 「AOT 24종은 §7 동결·"준비 중", 렌더 가능 승격 아님」은 2026-09-21 재기준선으로 낡았다** — 그중 3종은 렌더한다(트랙② 절). 차단이 계속 옳은지는 **otterpebble 셸의 판단**이고 이 문서가 정하지 않는다. J2ME 는 웹 로더 폴백 지원.

**트랙 ② §7 벽 — LGT AOT-Java 렌더 (★2026-09-21 재기준선으로 전제 교체됨)**
- ★★**「LGT AOT-Java 24종은 렌더 0 유지」는 «폐기»다 — 실측 3종이 렌더한다.** 그 결론은 **2026-07 포크 엔진**의 사실이었고, 그 뒤 **upstream `cc652b1d`(2026-08-04 「Implement LGT Java AOT runtime」)** 이 AOT 실행 모델을 갈아치웠다. 아무도 재측정하지 않아 그 한 줄이 **약 7주** 동안 현재형으로 남아 있었다.
- **재기준선(2026-09-21 · `--inject` · release `wie_validate` @`394fde8b` · 고유 18종 전건)**: `메이플스토리2007` **PASS 5/6**(기본 예산 기준 · 최대 121 paints · 512색 · 스프라이트가 있는 타이틀 화면 → 인게임 인트로 장면) · `현영맞고2006` **PASS 6/6**(154 paints · 512색) · `놈3` **PASS 5/7**(69 paints · 93색 · 스플래시. FAIL 2건은 `paints:0` = 부하 기아). **나머지 15종은 렌더 0** 이나 전부 **부팅에서** 죽는다(ticks 0~3 · `NoClassDefFoundError` 또는 `Invalid memory access; address: 0`) — §7 «앞»의 벽이다. 전수표: `docs/report/0210`.
- ★**「§7 이 풀렸다」고 읽지 마라 — 그건 측정되지 않았다.** 15종이 §7 에 **도달하지 못하므로** §7 이 아직 그들을 막는지는 알 수 없다. 측정된 것은 ⑴3종이 렌더한다 ⑵`메이플스토리2007` 추적에서 §7 이 「영구 블록」이라 한 루프가 실제로 돈다(`net.wie.EventQueue::getNextEvent` 73회 · `CardCanvas::paint` 21회 · `Graphics::drawImage` 193회 · `Display::pushCard` 1회 — cp48 의 「never `Display.pushCard`」를 직접 반증) ⑶`TIMER_EVENT` 문자열은 트리에 **0건**이고 구동은 `RepaintEvent(41)` 이다.
- ★**배틀몬스터는 더 이상 「§7 에 도달하는 유일한 타이틀」이 아니다** — 부팅 tick 2 에서 `Invalid memory access; address: 0` 으로 죽는다(§7 «앞»). ⇒ **그 뒤에 §7 이 있는지는 «모른다».**
- ※**정정하지 «않은» 것**: 「유일 블로커 = `0x64` ordinal→native 등록표 / 실기 트레이스 필요」는 **이 회차가 측정하지 않았다.** 렌더가 나온 이상 「유일 블로커」라는 말은 최소한 3종에 대해서는 참일 수 없지만, 그 표가 **다른 용도로** 여전히 필요한지는 재지 않았다. 원문 기록은 `docs/lgt_abi.md` §7·§8 · 요약은 `10_deep-assets.md`(둘 다 같은 취지의 정정 블록을 얹었다).

**LGT confirmed 승격 선결조건 = AOT-Java graceful 제외 신호 (2026-07-13 조사, 미구현)**
- **Q1 실패모드 실측**(배틀몬스터 2빌드, wie_validate=웹과 동일 `LgtEmulator::from_archive` 경로): 진짜 AOT-Java 는 **silent blank(throw 없음)** — paints=1·content=false·max_ticks(5천만) 완주, `run_err` 미발생(reason="only blank/uniform frames"). 부팅은 성공(`registered 20 app classes` + import table `0x64` 다수)하나 §7 렌더 드라이버 부재로 조용히 검은화면. **최악 케이스**: 셸의 현행 실패감지(tick() throw / has_exited)로 감지 불가. ※ 대조: broken/lgt 의 clet 미완성분(영웅서기4=WIPIC SVC 111, 붉은보석=stdlib 0x3f7)은 **throw** 하고, 제노니아2 는 이제 PASS — 즉 broken 폴더는 AOT 전용 아님, 실패모드는 서브셋별로 갈림.
- **Q2 판별 신호 가용성**: clet↔AOT 구분은 컨테이너/파일명으론 불가(양쪽 다 jar 안 `binary.mod` + `app_info`, MClass 필드는 대부분 공란이라 비신뢰). **판별점 2개 실재**: ⓐ **정적(로드 전)** — `binary.mod` ELF import thunk 의 `0x64`(Java-interface) 참조 유무. deep-assets 가 16바이트 thunk 패턴으로 24/102 정적 특정 완료해 **로드 전 파일 바이트만으로 판별 가능** 실증됨. ⓑ **부팅 극초기(첫 tick 전, `load_native` 내)** — `register_app_classes` 반환 non-empty(AOT 는 `.data` 에 class descriptor, clet 은 없음) + 첫 import table `0x64`(AOT) vs `0x1fb`(WIPI-C clet). 현 로더는 `loadable_archive`(app_info 존재)·`loadable_jar`(binary.mod 존재)로 **LGT 판정만** 하고 컴파일모델은 표면에 미노출 — `platform_kind()="LGT"` 한 단계 아래 정보는 내부에 존재하나 셸이 못 봄.
- **최소 additive 제안(구현 금지·형태만)**: `platform_kind()` 무변경 유지 + ▸옵션1(선호, 정적) 별도 판별 getter 예 `lgt_compile_model() -> "clet"|"aot-java"` — 로더가 binary.mod 의 0x64 thunk 정적 스캔(추출기 기존)으로 셋, 셸이 "aot-java"면 사전 "미지원 서브셋" 안내 후 제외. ▸옵션2(로드실패 명시화) AOT 감지 시(class descriptor non-empty && 렌더드라이버 부재) 로드 단계에서 명시적 `WieError` 반환해 현행 silent-blank 를 explicit-throw 로 승격 — 단 런타임 동작 변경이라 계약·회귀 검토 필요. 둘 다 기존 표면 무변경 후방호환.
- **승격 안전성 판정**: Q1(AOT=silent blank, 감지불가) + Q2(판별신호 명확히 가용) 종합 → **"명시적 caveat + graceful 제외 신호 선행 필요"**. additive 신호를 노출하고 셸이 AOT 서브셋을 사전 제외하면 승격 안전(그때 clet 서브셋만 confirmedPlatforms 승격).
- **LGT confirmed 승격 4단계 = 전체 완료(2026-07-14)**: **① 엔진 getter 노출 = 완료(2026-07-13, #33)** — `lgt_compile_model()` 라이브(엔진 웹 계약 참조, 옵션1 정적 0x64 thunk 스캔). **② 셸 배선(featurephone "aot-java" 차단+안내) = 완료**. **③ clet-only 재검증 = 완료**. **④ confirmedPlatforms 에 LGT 승격 = 완료(2026-07-14)** — `publish-artifact.yml` dispatch payload `["KTF","SKT"]`→`["KTF","SKT","LGT"]`(발신부 메타데이터 한정, 런타임 무변경). **범위 불변식**: clet 52종의 platform-level confirmed 선언일 뿐 AOT-Java 24종을 렌더 가능으로 만들지 않음 — 셸이 aot-java 를 사전 제외하므로 confirmed=clet 서브셋 정식 지원, AOT 24종은 §7 동결 유지.

## 로드맵 위치 · 잔여

1. ~~dispatch PAT 권한 수정~~ — **완료(2026-07-10 확인)**: d7b5b024 발행 런 dispatch success, 자동 전파 완전 라이브.
2. ~~security audit red 해소~~ — **schedule 경로 정정 완료(2026-07-22, `[wie-security-audit-schedule-red]`)**: 2026-07-10 "해소" 는 dispatch 런 오독이었고 schedule 은 전건 failure 였다(원인 fork+Issues 비활성). `cargo audit` 직접 실행으로 전환해 알림 채널 의존 제거 — 취약점=red / 경고=green 부류 분리 확립. 잔여 PENDING 중 **quick-xml 상위 차단은 2026-07-31 해소**(wayland-scanner 0.31.11 이 `^0.41` 채택 → 상향 후 `--ignore` 제거, `[wie-rustsec-advisory-sweep-batch1]`); 남은 것은 ttf-parser unmaintained(아래 5번)·spin yanked·event-listener unsound 3건이며, **2026-08-01 부터 «공급망 추적 대장» A 표가 정본**이다(`[wie-rustsec-advisory-sweep-batch2]`) — 전건 비게이팅 경고(exit 0)·억제 0. ~~코퍼스 복귀 시 261 재확인 권장~~ → **소급 확정 완료(2026-07-10, 트랙① 참조)**.
3. 트랙 ① 지속(292+) · **LGT clet 확정 승격은 AOT-Java graceful 제외 신호 선행 필요**(트랙② 하단 조사 참조 — Q1 silent blank·Q2 판별신호 가용, 유보 권고) · 플레이키 타이틀(입력 타이밍) 분류.
4. 트랙 ② 는 실기 트레이스 확보(사람/외부) 전까지 동결 — 재조사 금지 목록 준수(`10_deep-assets.md` 가드레일).
5. **[미래 트랙 — 착수 아님] ab_glyph→skrifa 폰트스택 이행**: `ttf-parser` RUSTSEC-2026-0192(unmaintained) 해소의 선행요건. `ab_glyph` 가 최신(0.2.32)까지 ttf-parser 에 의존하므로 폰트 렌더 스택 자체를 skrifa 계열로 교체해야 경고가 사라진다. 지금 구현 착수 금지 — 매일 audit 의 비게이팅 경고를 이 항목으로 추적(ab_glyph 의 탈-ttf-parser 릴리스 또는 skrifa 직접 이행 타당성 재평가 시 활성화). = 대장 **A-1**.
6. ~~**[발권 대기 — 미착수] 공급망 위생 상향 2건**~~ → ★**착지 완료(2026-08-08 `22df9531` · PR #55 · `wie-supply-chain-cargo-updates-a2-a3`)** — 대장 **C-2·C-3** 으로 이동했다. ★**이 항목이 «미착수» 로 한 달간 남아 있었던 것이 대장 A 가 낡은 것과 같은 사건이다**(2026-09-08 정정 · `wie-supply-chain-ledger-a-is-stale-two-resolved-one-missing`). ★**후속으로 남은 위생 상향은 A-4** `cargo update -p chacha20`(0.10.0 yanked → 0.10.2) — **별건 발권 대상**. ↓이하 착지 당시 기재: **A-2** `cargo update -p event-listener`(5.4.1→5.4.2, RUSTSEC-2026-0221 해소) · **A-3** `cargo update -p spin`(0.12.0→0.12.2, yanked 해소). 둘 다 dry-run 실측 **1패키지 이동**이고 도달성 판정은 이미 «도달 불가» 로 끝나 있다(대장 ⓐ·ⓑ) — 즉 **긴급도 0, 위생 부채**. `[wie-rustsec-advisory-sweep-batch2]` 는 **판정·등재까지**라 lockfile 을 건드리지 않았다. 각각 소티켓으로 발권할 것.
7. **[발권 대기 — 미착수] upstream 이월 이슈**: 실질 개발 후보 **#1260**(LGT Unknown SVC id 1409) · **#1122**(실행중 정지 재현). 대장 B 표 참조 — 건별 발권 대상이며 문의 2건(#1253·#1127)은 구현 대상 아님.
