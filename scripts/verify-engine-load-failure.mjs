// Local tool, zero callers: what the game library does when the engine (the wasm)
// cannot be fetched at the moment a file is added.
//
// Usage: WIE_BASE=<url> node scripts/verify-engine-load-failure.mjs
//   WIE_BASE defaults to a local wrangler dev, like verify-browser.mjs; a static
//   `vite preview` of web/dist is enough (the flow is the not-logged-in one).
//   WIE_CHROME_CHANNEL=chrome — a system Chrome instead of the bundled chromium.
//
// It is NOT part of `npm run verify` and must not be wired into web.yml's
// post-deploy step: it injects a fault (`page.route` aborts every *.wasm), and
// that step's red surface was just narrowed (docs/report/0661).
//
// Five scenarios, each in a fresh browser context (= an empty device library):
//   A  wasm blocked, one game added      → nothing stored, one "engine" notice
//      …then unblocked, same file again  → run button, without a reload
//   B  wasm blocked, three games at once → nothing stored, the notice once
//   C  wasm reachable, a text file       → stored as store-only, the old wording
//   D  wasm reachable, one game          → run button, and it boots
//   E  wasm reachable, one game through the «추가하고 바로 실행» input → the
//      player opens by itself; the same input with the wasm blocked → the notice
// Exit 0 when every line holds, 1 otherwise. The observations are printed either
// way, so the same script run against an older build shows what it did instead.
//
// The fixtures are the repo's own test_data (not game bytes); what is read back
// from IndexedDB is kind · runnable · size only.

import { chromium } from "playwright";
import fs from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const BASE = process.env.WIE_BASE || "http://localhost:8788";
const GAME = path.join(root, "test_data", "helloworld_ktf.zip");
const GAMES3 = ["helloworld_ktf.zip", "helloworld_lgt.zip", "draw_j2me.jar"].map((f) => path.join(root, "test_data", f));

const ENGINE_NOTICE = "엔진을 불러오지 못"; // the notice this tool asks for
const NOT_A_GAME = "게임 파일이 아니라"; // the store-only wording
const STORE_ONLY_BADGE = "보관 전용(게임 아님)";

const launchOpts = { headless: true };
if (process.env.WIE_CHROME_CHANNEL) launchOpts.channel = process.env.WIE_CHROME_CHANNEL;
const browser = await chromium.launch(launchOpts);

const tmp = await fs.mkdtemp(path.join(os.tmpdir(), "wie-engine-load-failure-"));
const TEXT = path.join(tmp, "memo.txt");
await fs.writeFile(TEXT, "이것은 게임 파일이 아닌 메모입니다.\n");

// Every toast the page ever showed, in order — the stack drops them after 3.6 s
// and collapses nothing here (each toast is its own keyed element).
const TOAST_SPY = () => {
  window.__toasts = [];
  const seen = new WeakSet();
  const scan = () => {
    for (const el of document.querySelectorAll('[role="status"] > div')) {
      if (seen.has(el)) continue;
      seen.add(el);
      window.__toasts.push(el.textContent || "");
    }
  };
  new MutationObserver(scan).observe(document, { childList: true, subtree: true, characterData: true });
};

async function open({ blockWasm }) {
  const ctx = await browser.newContext();
  const page = await ctx.newPage();
  const st = { wasmAborted: 0, wasmPassed: 0, errors: [] };
  page.on("pageerror", (e) => st.errors.push(e.message));
  await page.addInitScript(TOAST_SPY);
  const block = async (route) => {
    st.wasmAborted++;
    await route.abort();
  };
  page.on("requestfinished", (req) => {
    if (new URL(req.url()).pathname.endsWith(".wasm")) st.wasmPassed++;
  });
  if (blockWasm) await page.route(/\.wasm(\?.*)?$/, block);
  await page.goto(BASE, { waitUntil: "networkidle" });
  await page.waitForSelector('[data-testid="file-input"]', { state: "attached", timeout: 10000 });
  return { ctx, page, st, unblock: () => page.unroute(/\.wasm(\?.*)?$/, block) };
}

// Add files through the "업로드만" input and wait for the library to answer: a
// toast always ends `addFiles` unless it went straight to the player. No toast in
// 15 s is an observation, not a crash — an input that still holds the same file
// fires no `change`, and then nothing answers at all.
async function add(page, files) {
  const before = await page.evaluate(() => window.__toasts.length);
  await page.setInputFiles('[data-testid="file-input"]', files);
  const answered = await page
    .waitForFunction((n) => window.__toasts.length > n, before, { timeout: 15000 })
    .then(() => true)
    .catch(() => false);
  if (!answered) return ["(no toast in 15 s — the add was not answered)"];
  await page.waitForTimeout(1500); // let any further toasts of the same add arrive
  return (await page.evaluate(() => window.__toasts)).slice(before);
}

async function observe(page) {
  return page.evaluate(async (badge) => {
    const rows = await new Promise((resolve, reject) => {
      const open = indexedDB.open("wie-local", 1); // the app's own name + version; it created the stores at boot
      open.onerror = () => reject(open.error);
      open.onsuccess = () => {
        const db = open.result;
        if (!db.objectStoreNames.contains("games")) return resolve(null);
        const r = db.transaction("games", "readonly").objectStore("games").getAll();
        r.onsuccess = () => {
          db.close();
          resolve(r.result.map((g) => ({ kind: g.kind, runnable: g.runnable, size: g.size })));
        };
        r.onerror = () => reject(r.error);
      };
    });
    return {
      stored: rows,
      runButtons: document.querySelectorAll('[data-testid="run-game"]').length,
      storeOnlyBadges: document.body.innerText.split(badge).length - 1,
      inputValueEmpty: document.querySelector('[data-testid="file-input"]').value === "",
    };
  }, STORE_ONLY_BADGE);
}

const results = [];
const check = (scenario, what, ok, saw) => {
  results.push({ scenario, what, ok });
  console.log(`  ${ok ? "ok  " : "FAIL"} ${what}${saw === undefined ? "" : ` — saw ${JSON.stringify(saw)}`}`);
};
const count = (toasts, needle) => toasts.filter((t) => t.includes(needle)).length;

// ── A: wasm blocked, one game; then unblocked, the same file again ────────────
{
  console.log("A  wasm blocked · one game");
  const { ctx, page, st, unblock } = await open({ blockWasm: true });
  const toasts = await add(page, GAME);
  const o = await observe(page);
  console.log(`   toasts=${JSON.stringify(toasts)} stored=${JSON.stringify(o.stored)} runButtons=${o.runButtons} storeOnlyBadges=${o.storeOnlyBadges} wasmAborted=${st.wasmAborted}`);
  check("A", "the wasm request was aborted (the fault was injected)", st.wasmAborted >= 1, st.wasmAborted);
  check("A", "nothing was stored", o.stored?.length === 0, o.stored);
  check("A", "no store-only badge", o.storeOnlyBadges === 0, o.storeOnlyBadges);
  check("A", "the engine notice is shown", count(toasts, ENGINE_NOTICE) === 1, toasts);
  check("A", "the «not a game» wording is not shown", count(toasts, NOT_A_GAME) === 0);
  check("A", "the notice names no file", !toasts.some((t) => t.includes("helloworld")));
  check("A", "the input is cleared, so picking the same file again fires `change`", o.inputValueEmpty);

  console.log("A' unblocked · the same file again · no reload");
  await unblock();
  const toasts2 = await add(page, GAME);
  const o2 = await observe(page);
  console.log(`   toasts=${JSON.stringify(toasts2)} stored=${JSON.stringify(o2.stored)} runButtons=${o2.runButtons} wasmPassed=${st.wasmPassed}`);
  check("A'", "the wasm was fetched this time", st.wasmPassed >= 1, st.wasmPassed);
  check("A'", "one runnable game is stored", o2.stored?.length === 1 && o2.stored[0].runnable === true, o2.stored);
  check("A'", "the run button is there", o2.runButtons === 1, o2.runButtons);
  check("A'", "no page error across the failure and the retry", st.errors.length === 0, st.errors);
  await ctx.close();
}

// ── B: wasm blocked, three games in one add ───────────────────────────────────
{
  console.log("B  wasm blocked · three games at once");
  const { ctx, page, st } = await open({ blockWasm: true });
  const toasts = await add(page, GAMES3);
  await page.waitForTimeout(1500);
  const all = await page.evaluate(() => window.__toasts);
  const o = await observe(page);
  console.log(`   toasts=${JSON.stringify(all)} stored=${JSON.stringify(o.stored)} runButtons=${o.runButtons} wasmAborted=${st.wasmAborted}`);
  check("B", "nothing was stored", o.stored?.length === 0, o.stored);
  check("B", "the engine notice is shown exactly once", count(all, ENGINE_NOTICE) === 1 && all.length === 1, all);
  check("B", "the «not a game» wording is not shown", count(toasts, NOT_A_GAME) === 0);
  await ctx.close();
}

// ── C: wasm reachable, a file that is not a game ──────────────────────────────
{
  console.log("C  wasm reachable · a text file");
  const { ctx, page } = await open({ blockWasm: false });
  const toasts = await add(page, TEXT);
  const o = await observe(page);
  console.log(`   toasts=${JSON.stringify(toasts)} stored=${JSON.stringify(o.stored)} runButtons=${o.runButtons} storeOnlyBadges=${o.storeOnlyBadges}`);
  check("C", "it is stored as store-only", o.stored?.length === 1 && o.stored[0].runnable === false, o.stored);
  check("C", "the store-only badge is shown, and no run button", o.storeOnlyBadges === 1 && o.runButtons === 0);
  check("C", "the «not a game» wording is shown", count(toasts, NOT_A_GAME) === 1, toasts);
  check("C", "the engine notice is not shown", count(toasts, ENGINE_NOTICE) === 0);
  await ctx.close();
}

// ── D: wasm reachable, one game — added, run button, boots ────────────────────
{
  console.log("D  wasm reachable · one game");
  const { ctx, page, st } = await open({ blockWasm: false });
  const toasts = await add(page, GAME);
  const o = await observe(page);
  console.log(`   toasts=${JSON.stringify(toasts)} stored=${JSON.stringify(o.stored)} runButtons=${o.runButtons}`);
  check("D", "one runnable game is stored", o.stored?.length === 1 && o.stored[0].runnable === true, o.stored);
  check("D", "the run button is there", o.runButtons === 1, o.runButtons);
  await page.click('[data-testid="run-game"]');
  const screen = await page
    .waitForSelector('[data-testid="screen"]', { timeout: 10000 })
    .then(() => true)
    .catch(() => false);
  check("D", "clicking it opens the player screen", screen);
  check("D", "no page error", st.errors.length === 0, st.errors);
  await ctx.close();
}

// ── E: the primary «추가하고 바로 실행» input ──────────────────────────────────
{
  console.log("E  «추가하고 바로 실행» input · wasm reachable, then (fresh device) blocked");
  const ok = await open({ blockWasm: false });
  await ok.page.setInputFiles('[data-testid="file-input-play"]', GAME);
  const screen = await ok.page
    .waitForSelector('[data-testid="screen"]', { timeout: 15000 })
    .then(() => true)
    .catch(() => false);
  check("E", "the player screen opens without a click", screen);
  check("E", "no page error", ok.st.errors.length === 0, ok.st.errors);
  await ok.ctx.close();

  const bad = await open({ blockWasm: true });
  const before = await bad.page.evaluate(() => window.__toasts.length);
  await bad.page.setInputFiles('[data-testid="file-input-play"]', GAME);
  await bad.page.waitForFunction((n) => window.__toasts.length > n, before, { timeout: 15000 }).catch(() => {});
  await bad.page.waitForTimeout(1500);
  const toasts = await bad.page.evaluate(() => window.__toasts);
  const o = await observe(bad.page);
  const playerOpen = (await bad.page.locator('[data-testid="screen"]').count()) > 0;
  console.log(`   blocked: toasts=${JSON.stringify(toasts)} stored=${JSON.stringify(o.stored)} playerOpen=${playerOpen}`);
  check("E", "blocked: nothing stored, the notice once, no player", o.stored?.length === 0 && count(toasts, ENGINE_NOTICE) === 1 && toasts.length === 1 && !playerOpen);
  await bad.ctx.close();
}

await browser.close();
await fs.rm(tmp, { recursive: true, force: true });

const failed = results.filter((r) => !r.ok);
console.log(`\n${results.length - failed.length}/${results.length} hold${failed.length ? ` — not holding: ${failed.map((r) => `${r.scenario}:${r.what}`).join(" | ")}` : ""}`);
process.exit(failed.length ? 1 : 0);
