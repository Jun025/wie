#!/usr/bin/env node
// 생존 모드의 일정(src/Season.java)을 이 모음이 출발한 기획 문서의 일차 표와 견준다.
//   node demo/dunoe-survival/schedule-audit.mjs [기획.md]
//   (기본값 ~/orchestrator/planning/featurephone-brain-survival-collection-v1.md — 이 저장소 밖의 문서다)
// 이 파일은 그 문서의 이름을 하나도 갖지 않는다. 문서의 코드 표(코드 | 새 이름 | 바탕)와 일차 표(일차 | 메인 | 감옥)를
// 읽어 칸의 글자를 코드로 바꾼 뒤 수만 견준다. 출력도 코드와 새 이름뿐이다. 겹침이 하나라도 있으면 rc=1.
// 같은 견줌을 test/SeasonCheck.java 가 빌드마다 한다(그쪽은 문서를 못 읽어 앞선 일정의 코드를 들고 있다 — 여기서 그 코드도 문서와 맞춰 본다).
import { readFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const planPath = process.argv[2] ?? join(homedir(), 'orchestrator/planning/featurephone-brain-survival-collection-v1.md');
const plan = readFileSync(planPath, 'utf8').split('\n').map(l => l.split('|').map(c => c.trim()));

const name = {}, base = [];
for (const c of plan) if (/^G\d\d$/.test(c[1] ?? '')) { name[+c[1].slice(1)] = c[2]; base.push([c[3], +c[1].slice(1)]); }
/** 칸 안에 적힌 게임들의 코드, 적힌 순서대로. 괄호 안(그 게임이 품은 작은 게임)은 뺀다. */
const codes = cell => base.map(([b, id]) => [cell.replace(/\([^)]*\)/g, '').indexOf(b), id]).filter(([at]) => at >= 0).sort((a, b) => a[0] - b[0]).map(([, id]) => id);
const top = plan.findIndex(c => c[1] === '일차');
const days = plan.slice(top + 2, top + 9);
const was = { main: days.slice(0, 6).map(c => codes(c[2])[0]), jail: days.slice(0, 6).map(c => codes(c[3])[0]), final: codes(days[6][2]) };

const ints = (src, key) => src.match(new RegExp(`\\b${key} = \\{([\\d, ]+)\\}`))[1].split(',').map(Number);
const season = readFileSync(join(here, 'src/Season.java'), 'utf8'), check = readFileSync(join(here, 'test/SeasonCheck.java'), 'utf8');
const now = { main: ints(season, 'MAIN'), jail: ints(season, 'JAIL'), final: ints(season, 'FINAL') };
const jar = { main: ints(check, 'WAS_MAIN'), jail: ints(check, 'WAS_JAIL'), final: ints(check, 'WAS_FINAL') };
const plan5 = +check.match(/WAS_MAIN_5_PLAN = (\d+)/)[1];

const key = (a, b) => Math.min(a, b) + '/' + Math.max(a, b);
const near = v => new Set(v.slice(1).map((x, i) => key(v[i], x)));
const count = (n, of) => `${n}/${of}`;
function overlap(c) {
  const pairs = new Set(was.main.map((m, d) => key(m, was.jail[d]))), turn = v => new Set(v.map((x, i) => x + '>' + v[(i + 1) % v.length]));
  return {
    '같은 날 같은 메인': [c.main.filter((m, d) => m === was.main[d]).length, 6],
    '같은 날 같은 감옥': [c.jail.filter((j, d) => j === was.jail[d]).length, 6],
    '같은 날에 묶인 메인과 감옥 짝(어느 날이든)': [c.main.filter((m, d) => pairs.has(key(m, c.jail[d]))).length, 6],
    '이웃한 날의 메인 순서': [[...near(c.main)].filter(k => near(was.main).has(k)).length, 5],
    '이웃한 날의 감옥 순서': [[...near(c.jail)].filter(k => near(was.jail).has(k)).length, 5],
    '결승의 같은 자리': [c.final.filter((f, i) => f === was.final[i]).length, 3],
    '결승의 이어지는 순서': [[...turn(c.final)].filter(k => turn(was.final).has(k)).length, 3],
  };
}
const role = c => `메인이던 게임이 메인 ${count(c.main.filter(m => was.main.includes(m)).length, 6)} · 감옥이던 게임이 감옥 ${count(c.jail.filter(j => was.jail.includes(j)).length, 6)} · 결승이던 게임이 결승 ${count(c.final.filter(f => was.final.includes(f)).length, 3)}`;
const g = id => `G${String(id).padStart(2, '0')} ${name[id]}`;

console.log(`기획 문서의 일차 표(코드로): 메인 [${was.main}] 감옥 [${was.jail}] 결승 [${was.final}]`);
console.log(`지금 일정(src/Season.java):   메인 [${now.main}] 감옥 [${now.jail}] 결승 [${now.final}]`);
for (let d = 0; d < 6; d++) console.log(`  ${d + 1}일  ${g(now.main[d])} / ${g(now.jail[d])}   (표: ${g(was.main[d]).slice(0, 3)} / ${g(was.jail[d]).slice(0, 3)})`);
console.log(`  7일  결승 ${now.final.map(g).join(' → ')}   (표: ${was.final.map(f => g(f).slice(0, 3)).join(' → ')})`);
let bad = 0;
for (const [label, c] of [['앞선 일정(1.6.0 까지 · test/SeasonCheck.java 의 WAS_*)', jar], ['지금 일정', now]]) {
  console.log(`\n${label} ↔ 기획 문서의 일차 표`);
  for (const [what, [n, of]] of Object.entries(overlap(c))) { console.log(`  ${what}: ${count(n, of)}`); if (c === now) bad += n; }
  console.log(`  (참고 · 역할) ${role(c)}`);
}
const anchored = jar.jail.join() === was.jail.join() && jar.final.join() === was.final.join() && jar.main.every((m, d) => m === was.main[d] || d === 4) && plan5 === was.main[4];
console.log(`\n시험이 든 앞선 일정의 코드가 문서의 표와 같다(5일 메인만 jar ${jar.main[4]} · 문서 ${was.main[4]}): ${anchored ? '예' : '아니오'}`);
console.log(bad === 0 && anchored ? '겹침 0' : `겹침 ${bad}`);
process.exit(bad === 0 && anchored ? 0 : 1);
