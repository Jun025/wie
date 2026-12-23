## [2026-12-23] KTF 묶음의 본체를 로더가 얹는 자리에서 찾는다 — `P/` 아래에 든 본체도 지문이 나오고, 판별과 실행이 한 규칙을 쓴다 (wie-content-key-null-for-ktf-bundle-with-jar-under-p-dir)

**무엇을**: KTF 묶음에서 본체 jar 를 고르는 규칙을 한 함수(`wie-ktf/src/emulator.rs` `archive_jar_entry`)로 모으고, 그 함수가 이름을 «로더가 얹는 자리»에서 견주게 했다. 로더는 `P/` · `p/` 를 뿌리에 얹으므로 `P/<AID>.jar` 도 `<AID>.jar` 다. 판별(`archive_jar`) · 실행(`from_archive`) · 사전 검사(`validate_archive`)가 모두 그 함수의 답을 쓴다.

**왜**: 셸 PR(otterpebble #1575)의 게이트② 발견 F1. `__adf__` + `P/<AID>.jar` + 다른 `.jar` 하나인 묶음은 실행되는데 판별은 «본체 없음»(`contentKey: null`)이라고 답했다. 셸이 그 답을 믿고 실행을 막게 된다.

**사용자 영향**: 셸이 이 엔진을 받은 뒤부터 두 가지가 달라진다. ⑴ 본체가 `P/` · `p/` 아래에 있고 다른 jar 가 곁에 있는 KTF 묶음이 「본체를 찾지 못했다」로 막히지 않는다. ⑵ jar 가 `P/` · `p/` 아래 하나뿐인 KTF 묶음이 실행된다 — 종전에는 지문은 나오는데 시작하자마자 「파일 없음」으로 멈췄다. 이미 지문이 나오던 코퍼스 파일의 값은 하나도 바뀌지 않았다(§3). 배포와 셸의 핀 올리기는 이 회차의 일이 아니다.

- 시작점 `origin/main` `9bde47b36`. 아래 «전»의 줄번호는 그 트리의 것이다.
- 고친 엔진 파일은 `wie-ktf/src/emulator.rs` 하나다. 바꾼 두 자리(본체 고르기 · `validate_archive` 의 `fork:` 줄)는 모두 이 포크가 더한 코드다.
- 게임 파일은 읽기만 했다(§3 의 대조 · 코퍼스 무수정). 합성 묶음은 커밋된 픽스처(`test_data/keydraw_ktf.zip`)로 스크래치에 만들고 지웠다. 이 기록에 게임 이름은 없다.

### 1. 전 · 후

«전» — 규칙이 세 자리에 나뉘어 있었고 서로 달랐다.

| 자리 | 전(줄) | 본 이름 |
|---|---|---|
| 본체 이름 고르기 `jar_filename` | `:31` | 묶음에 적힌 그대로(`P/` 를 떼지 않는다) |
| 판별이 읽는 본체 `archive_jar_entry` | `:45` | 위 이름 그대로 `files.get` |
| 사전 검사 `validate_archive` | `:336`–`:339` | 위 이름, 없으면 `P/` · `p/` 를 뗀 이름으로 한 번 더 |
| 얹기 `load` | `:353`–`:362` | `P/` · `p/` 를 떼고 얹는다 · 시작할 jar 는 위 이름 |

그래서 두 방향으로 어긋났다.

- **지문 null 인데 실행된다**(F1): `P/<AID>.jar` + 다른 jar. 뿌리에 `<AID>.jar` 가 없고 jar 가 둘이라 이름은 `<AID>.jar` 로 남고, 뿌리에서 못 찾아 지문이 null. 로더는 `P/` 를 떼고 얹은 `<AID>.jar` 를 시작한다.
- **지문은 있는데 실행되지 않는다**(검수 자료 `rows.json` 의 `k6` — 발견 목록에는 없던 것): jar 가 `P/<AID>.jar` 하나뿐. «하나뿐인 jar» 갈래가 이름을 `P/<AID>.jar` 로 돌려주고, 로더는 그 이름으로 시작하는데 얹힌 이름은 `<AID>.jar` 다 → `FileNotFoundException`.

«후» — `archive_jar_entry` 하나다(`jar_filename` 은 그 안으로 들어갔다).

1. 얹힌 이름이 `<AID>.jar` 인 항목이 있으면 그것. 같은 이름으로 얹히는 항목이 둘이면(뿌리와 `P/` 에 하나씩) 로더가 나중에 얹는 쪽 — 로더는 묶음 이름 순서로 얹고 나중 것이 덮는다.
2. 없으면, 묶음에 `.jar` 가 정확히 하나일 때 그것 — 이름은 얹힌 이름으로 돌려준다.
3. 그 밖에는 `<AID>.jar` · 본체 없음.

`validate_archive` 의 `P/` 다시 찾기는 같은 일을 이 함수가 하므로 지웠다.

### 2. 시험

| 시험 | 보는 것 | 전 | 후 |
|---|---|---|---|
| `wie_identify` `with_several_jars_the_key_is_the_one_the_loader_runs`(더한 줄) | 커밋된 KTF 픽스처의 본체를 `P/` + `P/other.jar` · `p/` + `other.jar` 로 옮긴 묶음 2종의 지문 = 원본의 지문. 다른 폴더(`Q/`) + 다른 jar 는 null | red — `left: (None, "P/00000000.jar")` · `right: (Some("zip:454d6faa…"), …)` | green |
| `wie_identify` 같은 시험 · `skt_archives_and_files_no_loader_takes`(기존) | 본체가 없는 묶음(`__adf__` 뿐) · `<AID>.jar` 없이 jar 둘 → null | green | green |
| `wie-ktf` `the_jar_is_found_by_the_name_it_is_mounted_by`(종전 `jar_filename_falls_back_to_the_only_jar` 를 넓혔다) | 열 가지 모양에서 (얹힌 이름, 고른 항목). 그리고 다섯 모양을 실제 `from_archive` 에 넣어 그 이름에 얹힌 바이트 = `archive_jar` 가 돌려준 바이트 | 종전 4줄은 green · 새 모양은 함수 모양이 달라 견줄 수 없다 | green |
| `wie-ktf` `validate_archive_finds_the_jar_from_archive_runs`(기존 · 무수정) | `A.jar` · `B.jar` · `P/A.jar` · `p/A.jar` 를 찾고, 없거나 둘이면 `Missing A.jar` | green | green |

«전» red 는 수정 전 `emulator.rs` 에 새 시험만 얹어 돌린 값이다.

### 3. 코퍼스 대조 — 지문 전/후 차이 0

수정 전 · 후 트리에서 각각 `cargo build --release -p wie_identify` 로 만든 두 바이너리(sha256 앞 `f620ba9a…` · `6183f4d1…`)를 코퍼스의 zip 전부에 돌려 줄 단위로 견줬다.

```sh
find -L game_lab -type f -name '*.zip' -print0 | sort -z > zips.0      # 3138
xargs -0 ./identify.old < zips.0 > old.tsv
xargs -0 ./identify.new < zips.0 > new.tsv
cmp old.tsv new.tsv                                                    # rc=0
```

| 판별(후) | 파일 |
|---|---:|
| KTF · 지문 있음 | 2,593 |
| KTF · 지문 null | 1 |
| LGT · 지문 있음 | 322 |
| SKT · 지문 있음 | 184 |
| 어느 로더도 받지 않음 | 38 |
| 합 | 3,138 |

- 다른 줄 **0**(지문 · 플랫폼 · 모델 세 칸 전부). KTF 2,594개 전부 전과 같다.
- KTF null 1개는 `__adf__` 하나만 든 묶음이다 — 본체가 정말 없다.
- 「받지 않음」 38개는 이 바이너리의 답(`-`)이다. 검수 기록의 「못 읽은 zip 190개」는 다른 도구의 수라 견주지 않았다.

**값이 바뀔 수 있는 모양 하나**(코퍼스 0건 · `P/` 아래 jar 자체가 0건): 뿌리와 `P/` 에 `<AID>.jar` 가 둘 다 있고 바이트가 다른 묶음. 종전 지문은 뿌리의 것이었는데 로더는 나중에 얹힌 쪽을 실행했다. 이제 지문이 실행되는 쪽을 따른다. 티켓의 「이미 나오던 값은 바뀌지 않는다」와 「로더와 같은 규칙」이 이 모양에서만 갈리고, 실행되는 jar 를 따르는 쪽을 골랐다 — 한 판 전용 조정 표도 이 지문으로 행을 고르기 때문이다.

### 4. 합성 7종 — 지문과 실행이 같은 답을 내는가

검수 자료의 `mk.py` 를 `test_data/keydraw_ktf.zip` 에 돌려 만든 7종. 지문은 두 바이너리, 실행은 이 브랜치의 `wie_validate --inject --expect-last-frame`. 실행 «전» 은 검수 자료 `rows.json`(브라우저 · 엔진 핀 `67eacff6`)의 값이다.

| 묶음 | 지문 전 | 지문 후 | 실행 전 | 실행 후 |
|---|---|---|---|---|
| `k0` 뿌리에 본체(대조) | `zip:45a23ce7…` | 같다 | 실행 | PASS · paints 79 |
| `k1` `P/` 본체 + `P/other.jar` | null | `zip:45a23ce7…` | 실행 | PASS · paints 77 |
| `k2` `p/` 본체 + `other.jar` | null | `zip:45a23ce7…` | 실행 | PASS · paints 78 |
| `k3` 본체 이름이 `.JAR` | null | null | 파일 없음 | FAIL |
| `k4` 본체 없음 | null | null | 파일 없음 | FAIL |
| `k5` `<AID>.jar` 없이 jar 둘 | null | null | 파일 없음 | FAIL |
| `k6` `P/` 본체 하나뿐 | `zip:45a23ce7…` | 같다 | **파일 없음** | PASS · paints 79 |

후에는 일곱 줄 모두 «지문이 있다 = 실행된다»다. 전에는 `k1` · `k2` · `k6` 셋이 어긋났다.

### 5. 같은 레인의 앞 티켓(PR #751)과 겹침

#751(`wie-uppercase-extension-accept-and-locked-reason-field`)은 열려 있다. 그 위에 쌓지 않고 `origin/main` 에서 갈랐다.

- 같은 파일 둘: `wie_identify/src/lib.rs`(#751 은 `dispatch_name` 과 시험 둘을 `skt_archives_and_files_no_loader_takes` 뒤에 더한다 · 이 회차는 그 아래 시험 `with_several_jars…` 안에 11줄) · `docs/contracts/featurephone-public-data.md`(#751 은 스키마 줄과 `locked` 절 · 이 회차는 `contentKey` 절에 1줄). 줄이 겹치지 않는다.
- `wie-ktf/src/emulator.rs` 는 #751 이 건드리지 않는다.
- 뜻의 겹침: #751 은 «파일 이름»의 확장자 대소문자다. 묶음 «안» 항목의 `.JAR`(`k3`)는 두 회차 모두 건드리지 않았다 — 지문 null · 실행 불가로 서로 맞는다.

### 6. 하지 않은 것

- 묶음 안 본체 이름의 대소문자(`k3`) · `<AID>.jar` 없이 jar 가 둘인 묶음의 문구(검수 F4 — 셸의 것).
- LGT · SKT 의 본체 고르기(검수가 소스 대조로 «null 이면 못 뜬다»를 확인했다).
- 셸 쪽 수정 · 배포 · 셸의 엔진 핀 올리기.

### 7. 게이트

PR #752. 코드 커밋 `4f2a18790` 의 트리에서 돌렸다.

- 커밋 전 게이트: `cargo fmt --all -- --check` · `cargo clippy --all -- -D warnings` · `cargo clippy --target wasm32-unknown-unknown -- -D warnings` · 같은 줄 `-p wie_featurephone` · `RUST_MIN_STACK=4194304 cargo test --all` · `cargo +beta clippy --all -- -D warnings` 전부 rc=0.
- 엔진 러너(`AGENTS.md` §The four gates 의 블록): 6줄 전부 `PASS` · rc=0(키 주입 두 픽스처의 paints 79 · 55).
- §4 의 실행은 `wie_validate` 기본값(네이티브 AOT)이다. 제품의 엔진인 인터프리터(`WIE_AOT=off`)로 `k0` · `k1` · `k2` · `k6` 을 다시 돌렸다 — 넷 다 `PASS` · rc=0 · paints 79. `k4` 는 rc=1.
- WASM export 표면은 그대로다(`docs/contracts/featurephone-engine-contract.json` 무수정). `compat.json` 무수정 — 착지 기준 바뀐 행 0.
- 이용자 소식 `docs/player-updates/2026-12-23-ktf-bundle-body-under-private-folder-runs.json`(특정 게임이 아닌 전체 소식 · 종전에 멈추던 모양이 실행되는 것만 적었다). 후속 제안 0.

### 8. 게임 파일명 유입

`node scripts/corpus-name-inflow.mjs`(이 브랜치가 고친 5파일의 본문 전체 · 이 절을 쓰기 전에 잰 값이고 이 절은 이름을 적지 않는다): BOUNDED 6회 / 4쌍 · SUFFIX-ATTACHED 0회 / 0쌍. 그 4쌍은 게임이 아니라 `test_data/` 의 커밋된 픽스처 이름 넷이다(코퍼스에 같은 이름의 사본이 있다) — 둘은 이 기록의 §4 · 머리말에, 넷은 `wie_identify/src/lib.rs` 의 기존 `include_bytes!` 줄과 주석에 있다. 게임 제목은 없다.

<!-- corpus-name-inflow v1 subjects=5 tree=8dea423f9bded0ab B=6/4 P=0/0 S=0/0 -->
