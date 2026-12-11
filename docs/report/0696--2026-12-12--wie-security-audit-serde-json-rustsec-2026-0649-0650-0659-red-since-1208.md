## [2026-12-12] 일일 감사 나흘 red — `serde_json` 을 1.0.157 로 올려 취약점 3건을 닫았다 (wie-security-audit-serde-json-rustsec-2026-0649-0650-0659-red-since-1208)

**무엇을**: `Cargo.lock` 2줄과 문서 1파일을 고쳤다(코드 · `Cargo.toml` · 워크플로 0줄 · `--ignore` 0개).

| 파일 | 바꾼 것 |
|---|---|
| `Cargo.lock` | `serde_json` **1.0.151 → 1.0.157**(`version` · `checksum` 2줄). `cargo update -p serde_json --precise 1.0.157` 한 번이고 함께 오른 전이 의존은 **0**이다 |
| `docs/project-kb/02_status.md` | §C 에 **C-18** 행(세 권고의 처분 · 노출 판정 · 유효 범위) · §A 머리에 2026-12-12 재측 줄 1개. §A 행 수(1)와 §D 행 수(0)는 그대로다 |

**왜**: 일일 Security audit(schedule)가 2026-12-08 · 09 · 10 · 11 나흘 연속 failure 였다(run `48031676606` · `48270122995` · `48549257134` · `48792442049`). 선 곳은 대조 단계가 아니라 `cargo audit` 단계다. `48792442049` 의 실패 로그(`gh run view 48792442049 -R Jun025/wie --log-failed`):

```
Crate:     serde_json
Version:   1.0.151
Title:     Deserialization of `bool` in a map key can produce non-UTF-8 error message
ID:        RUSTSEC-2026-0659
Solution:  Upgrade to >=1.0.156 (patched)

Title:     Deserializing RawValue from Map skips JSON validation
ID:        RUSTSEC-2026-0649
Solution:  Upgrade to >=1.0.157 (patched)

Title:     Parsing Value from untrusted input can overflow stack
ID:        RUSTSEC-2026-0650
Solution:  Upgrade to >=1.0.157 (patched)

error: 3 vulnerabilities found!
warning: 6 allowed warnings found
##[error]Process completed with exit code 1.
```

세 권고의 날짜는 모두 2026-12-06 이고, 이 repo 는 그 사이 `Cargo.lock` 을 바꾸지 않았다 — 새 권고가 밖에서 붙은 경우다. 12-07 run `47760102383` 은 success 였다.

**처방은 1순위 그대로 섰다**: `serde_json` 의 최신판이 1.0.157 이고 그것이 세 권고의 하한을 모두 넘는다. 매니페스트의 요구는 `wie-web/Cargo.toml` 의 `"1.0"` 과 `sentry 0.49.2` 쪽 캐럿 범위라 정확 고정 핀(`=`)과 부딪히지 않았고, `serde_json 1.0.157` 의 `rust-version` 은 1.71 이다(이 머신 rustc 1.99.0). 예외 등재(§D · `--ignore`) 갈래로 가지 않았다.

**C-18 에 남긴 판정**: 버전축으로만 닫았다. 잰 것은 둘이다.

- 배포 WASM 아티팩트에는 `serde_json` 이 없다 — `cargo tree -p wie_featurephone --target wasm32-unknown-unknown -i serde_json` → `package ID specification serde_json did not match any packages`(대조군 `-p wie-web` 은 `serde_json v1.0.157 └── wie-web` 을 낸다). lock 에 싣는 쪽은 upstream 웹 호스트 `wie-web` 과 네이티브 호스트의 `sentry 0.49.2` 다.
- 0649 는 `raw_value` feature 뒤의 코드다. 켜진 feature 는 `default` · `std` 뿐이고 우리 `.rs` 에 `RawValue` 는 0건이라, 올리기 전에도 그 코드는 컴파일되지 않았다.
- 0650 · 0659 가 우리 입력에 닿는지는 재지 않았다. 소비 자리(`wie-web/src/rust/host.rs:49` · sentry 내부)만 적어 두었다.

**검증**(cargo-audit 0.22.2 · advisory-db 1,641 · lock 603 패키지 · rustc 1.99.0)

| 무엇 | 결과 |
|---|---|
| `cargo audit` — 고치기 전 | `error: 3 vulnerabilities found!` · rc 1 |
| `cargo audit` — 고친 뒤 | 취약점 0 · `warning: 6 allowed warnings found` · **rc 0** |
| 개악 1종 — `cargo update -p serde_json --precise 1.0.151` 로 되돌림 | `error: 3 vulnerabilities found!` · rc 1 → 1.0.157 로 복원해 다시 rc 0 |
| `node scripts/check-audit-warnings.mjs --selftest` | 4케이스 전건 일치 · rc 0 |
| `node scripts/check-audit-warnings.mjs` | 기대 목록 일치 · §A 행 1건 · 낡은 행 0 · 억제 0건 · rc 0(«대장에 없는 새 경고 5건» 은 아래) |
| `node scripts/check-ledger-c-validity-scope.mjs` | C 행 18건 전부 6칸 · 유효 범위 칸 채움 · rc 0 |
| 커밋 전 게이트 | `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · wasm32 clippy 두 줄 · `cargo +beta clippy --all -- -D warnings` · `RUST_MIN_STACK=4194304 cargo test --all` 전부 rc 0 |
| 브랜치에서 `rust-audit.yaml` 손 실행 | run id 와 결론은 PR 본문에 적는다(이 파일을 커밋한 뒤에 돈다) |

**하지 않은 것 — 새 `yanked` 경고 5건**: 고친 뒤에도 `cargo audit` 은 경고 6건을 낸다. §A 의 `ttf-parser`(A-1) 하나와, 대장에 없는 `yanked` 다섯이다 — `owned_ttf_parser@0.25.1` · `pin-project-lite@0.2.17` · `serde@1.0.229` · `serde_core@1.0.229` · `serde_derive@1.0.229`. 전부 비게이팅이라 일일 감사를 붉히지 않는다(rc 0 · 잡 요약에 한 줄). 12-07 run 에는 `pin-project-lite` 하나뿐이었으니 넷은 그 뒤에 yank 됐다. 이 회차는 올리지도 §A 에 등재하지도 않았다: 티켓이 `serde_json` 밖의 상향을 막았고, `yanked` 는 올리면 사라지는 경고라 §A 와 기대 목록에 먼저 올려 두면 그 상향 PR 이 일일 감사를 붉힌다(11-24 ~ 26 의 `chrono` 와 같은 형상). 상향과 등재를 한 PR 에서 하는 별 회차가 맞다.

**사용자 영향**: 없다. 배포 WASM 에 `serde_json` 이 실리지 않아 게임이 도는 방식 · 지원 목록은 그대로다. 매일 도는 보안 감사가 다시 green 이 되어 다음 권고가 묻히지 않는다.

**착지 때 알아 둘 것**: `Cargo.lock` 은 `publish-artifact.yml` 의 `on.push.paths` 에 있다 — 이 PR 이 `main` 에 닿으면 아티팩트를 다시 짓고 릴리스를 낸다. 착지 뒤 첫 schedule run 이 green 인지는 `-merge` 회차가 본다.

**게임 파일명 유입**(`node scripts/corpus-name-inflow.mjs` · 대상 3파일): BOUNDED 18회/12쌍 · SUFFIX-ATTACHED 2회/2쌍 — 전부 `docs/project-kb/02_status.md` 에 이 회차 전부터 있던 언급이다(도구는 고친 파일의 본문 전체를 읽는다 · 0606 회차와 같은 수). 이 브랜치가 더한 줄(`git diff origin/main...HEAD` 의 `+` 줄)에는 게임 제목이 없다.

<!-- corpus-name-inflow v1 subjects=3 tree=0a2fef217176ec57 B=18/12 P=4/1 S=2/2 -->
