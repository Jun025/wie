// In-browser verification: drives a real Chrome through the full user flow —
// BYOF upload → IndexedDB → wasm emulator boot → run a real WIPI app — and
// records every network request so we can prove no game bytes ever leave.
//
// Usage: node scripts/verify-browser.mjs <gameFilePath> [label]
//   WIE_BASE=<url>             — what to drive; defaults to a local wrangler dev.
//   WIE_CHROME_CHANNEL=chrome  — use a system Chrome instead of the playwright
//                                bundled chromium (same knob as contract-roundtrip.mjs).
// The game file is read from a path OUTSIDE dist/ and is never committed nor
// uploaded to any server by the app.
//
// This exits non-zero on a leak (2), on a console error (3), and on the flow not
// completing — a missing selector throws. The console axis is the "콘솔 0에러"
// half of merge-contract 4-C: those lines were always captured and printed, but
// until 2026-09-17 they were not part of the verdict, so a round could quote
// "NO-LEAK AUDIT: ✅" over a page that was throwing.
// It does NOT assert that anything was drawn: `nonBlack: 0` is
// a pass, and for the helloworld fixtures that is correct (AGENTS.md: they are
// expected to end blank). Read "rc=0" as "the app booted, took a file, and
// leaked nothing", never as "the screen rendered".

import { chromium } from "playwright";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const gamePath = process.argv[2] || path.join(root, "test_data", "helloworld_ktf.zip");
const label = process.argv[3] || path.basename(gamePath);
const BASE = process.env.WIE_BASE || "http://localhost:8788";

const launchOpts = { headless: true };
if (process.env.WIE_CHROME_CHANNEL) launchOpts.channel = process.env.WIE_CHROME_CHANNEL;
const browser = await chromium.launch(launchOpts);

// Every request of EVERY attempt feeds the leak audit below — a retry must never
// hide a request a failed attempt made. Console errors count from the LAST attempt
// only; an earlier attempt's are printed, not dropped.
const requests = [];
let logs = [];
let net; // this attempt's requests: url → "done" | how far it got. Printed when the attempt fails.
let page;

// One attempt = a fresh page through boot → upload → run. Healthy runs reach
// `run-game` 0.8–4.8s after upload (67 clean main deploys, 2026-11-23~12-02).
async function attempt() {
  logs = [];
  net = new Map();
  page = await browser.newPage();
  page.on("console", (m) => logs.push(`[console.${m.type()}] ${m.text()}`));
  page.on("pageerror", (e) => logs.push(`[pageerror] ${e.message}`));
  page.on("request", (req) => {
    net.set(req.url(), "no response");
    requests.push({ method: req.method(), url: req.url(), postLen: (req.postData() || "").length, post: req.postData() || "" });
  });
  page.on("response", (res) => {
    net.set(res.url(), `${res.status()}, body not finished`);
    if (res.status() >= 400) logs.push(`[http ${res.status()}] ${res.url()}`);
  });
  page.on("requestfinished", (req) => net.set(req.url(), "done"));
  page.on("requestfailed", (req) => net.set(req.url(), `failed: ${req.failure()?.errorText}`));

  console.log(`▶ loading ${BASE}`);
  await page.goto(BASE, { waitUntil: "networkidle" });

  console.log(`▶ uploading game (BYOF): ${gamePath}`);
  await page.setInputFiles('[data-testid="file-input"]', gamePath, { timeout: 10000 });

  // Wait for it to land in the device-local library, then click Run.
  await page.waitForSelector('[data-testid="run-game"]', { timeout: 10000 });
  console.log("▶ game appeared in device-local library");
  await page.click('[data-testid="run-game"]');
  await page.waitForSelector('[data-testid="screen"]', { timeout: 10000 });
}

// A fresh per-deploy URL is NOT uniformly live when `wrangler pages deploy` returns:
// for a while it can answer 404 for `/`, for `/api/*`, or for the wasm, each on its
// own schedule (5 of 72 main deploys, 2026-11-23~12-02 — docs/report/0661). A clean
// boot makes no >=400 response at all (67 of 67), so "timed out, or saw one" means
// "not ready yet": try again on a fresh page until READY_BUDGET_MS has passed. The
// attempt that runs out the budget is the verdict — a deploy that is really broken
// fails every attempt and is red ~2 min later than before, never green.
// 120 s: the latest a deploy was seen still unready is 68 s after it completed, and
// the first attempt starts >=18 s after it, so the verdict attempt ends >=138 s
// after it — twice the worst seen.
const READY_BUDGET_MS = 120_000;
const deadline = Date.now() + READY_BUDGET_MS;
for (let n = 1; ; n++) {
  let timedOut = null;
  try {
    await attempt();
  } catch (e) {
    if (e.name !== "TimeoutError") throw e;
    timedOut = e;
  }
  if (!timedOut && !logs.some((l) => l.startsWith("[http "))) break;
  const last = Date.now() >= deadline;
  if (last && !timedOut) break; // completed, with a >=400: judged below (its console.error → exit 3)
  console.log(`▶ attempt ${n} ${timedOut ? `timed out (${timedOut.message.split("\n")[0]})` : "saw a >=400 response"} — its logs:`);
  for (const l of logs) console.log("   " + l);
  for (const [url, state] of net) if (state !== "done") console.log(`   [unfinished: ${state}] ${url}`);
  if (last) throw timedOut;
  console.log("▶ not ready yet? retrying on a fresh page in 5s");
  await page.close();
  await new Promise((r) => setTimeout(r, 5000));
}

// Let the emulator run.
await page.waitForTimeout(10000);

// Screenshot the canvas + page.
await page.locator('[data-testid="screen"]').screenshot({ path: path.join(root, `verify_${label}_screen.png`) }).catch(() => {});
await page.screenshot({ path: path.join(root, `verify_${label}_page.png`), fullPage: true });

// Analyze the canvas: how many non-black pixels were drawn?
const pixelStats = await page.evaluate(() => {
  const c = document.querySelector('[data-testid="screen"]');
  if (!c) return null;
  const ctx = c.getContext("2d");
  const { data } = ctx.getImageData(0, 0, c.width, c.height);
  let nonBlack = 0;
  for (let i = 0; i < data.length; i += 4) {
    if (data[i] || data[i + 1] || data[i + 2]) nonBlack++;
  }
  return { w: c.width, h: c.height, nonBlack, total: c.width * c.height };
});

console.log("\n──────── RESULT ────────");
console.log("console/page logs:");
for (const l of logs) console.log("   " + l);
console.log("\ncanvas pixel stats:", JSON.stringify(pixelStats));

// ── Network self-audit ────────────────────────────────────────────────────────
// Read the uploaded game bytes and check no request body smuggled them out.
const fs = await import("node:fs/promises");
const gameBytes = await fs.readFile(gamePath);
const gameHead = gameBytes.subarray(0, 16).toString("latin1");

const sameOrigin = (u) => u.startsWith(BASE);
const offOrigin = requests.filter((r) => !sameOrigin(r.url));
const apiPosts = requests.filter((r) => r.method === "POST" || r.method === "PUT");
const bodyCarryingGame = requests.filter((r) => r.post && r.post.includes(gameHead) && gameHead.length > 4);

console.log("\nnetwork requests:");
for (const r of requests) console.log(`   ${r.method} ${r.url}  (body ${r.postLen}B)`);
console.log("\noff-origin requests:", offOrigin.length);
console.log("POST/PUT requests:", apiPosts.map((r) => r.url).join(", ") || "(none)");
console.log("requests whose body contains the game header bytes:", bodyCarryingGame.length);

const consoleErrors = logs.filter((l) => l.startsWith("[console.error]") || l.startsWith("[pageerror]"));

const leak = offOrigin.length > 0 || bodyCarryingGame.length > 0;
console.log("\nNO-LEAK AUDIT:", leak ? "❌ POSSIBLE LEAK" : "✅ no game bytes left the browser, no off-origin requests");
console.log("console errors (console.error + pageerror):", consoleErrors.length);

await browser.close();
process.exit(leak ? 2 : consoleErrors.length > 0 ? 3 : 0);
