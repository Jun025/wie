#!/usr/bin/env node
// check-color-scheme.mjs — every screen of the web service DECLARES the colour scheme it is painted in.
//
// Why: Safari 27.3's adaptive dark mode recolours a light page that does not opt out, and plain
// `color-scheme: light` is not an opt-out — `light only` is. A dark page is left alone only by
// Safari's own guess unless it says `dark`. So the palette on screen is ours only while each state
// declares itself. This holds, in headless Chromium against the built `web/dist`:
//   • no data-theme (the page before the bundle runs) → computed `dark`
//   • data-theme="dark"                              → computed `dark`
//   • data-theme="light"                             → computed `light only`   (drop `only` → red)
//   • in each, <meta name=color-scheme> says the same and <meta name=theme-color> is the surface
//     colour the header and the player are painted with
//   • the theme toggled inside the player is the theme the header shows after leaving it
//   • the e-mail verification page (functions/api/auth/verify.js) declares `dark` in its <meta>
//
// ★It reads DECLARATIONS. No browser here can switch adaptive dark mode on, and a script cannot see
// it anyway (getComputedStyle returns the authored colours) — a green run is not «looked right in
// Safari with the mode on».
//
// Usage (needs web/dist — `cd web && npm run build` — and `npx playwright install chromium`):
//   node scripts/check-color-scheme.mjs                 rc 0 held · 1 a declaration is off · 2 could not measure
//   node scripts/check-color-scheme.mjs --shots <dir>   also capture every screen: 390/1280 wide ×
//                                                       OS light/dark × theme light/dark. /api is
//                                                       answered by a local stub — no account, no server.
import { createServer } from "node:http";
import { existsSync } from "node:fs";
import { mkdir, readFile } from "node:fs/promises";
import path from "node:path";
import { chromium } from "playwright";
import { onRequestGet as verifyPage } from "../functions/api/auth/verify.js";

const root = path.resolve(import.meta.dirname, "..");
const dist = path.join(root, "web/dist");
const GAME = path.join(root, "test_data/helloworld_ktf.zip"); // committed fixtures, not games
const DRAWS = path.join(root, "test_data/keydraw_ktf.zip");
if (!existsSync(path.join(dist, "index.html"))) {
  console.error("COULD NOT MEASURE: web/dist is missing — build it first (cd web && npm run build)");
  process.exit(2);
}
const shotsAt = process.argv.indexOf("--shots");
const shotsDir = shotsAt > 0 ? path.resolve(process.argv[shotsAt + 1] ?? "") : null;

// ── web/dist as a static site; /api is a 404 (the logged-out app) unless a page routes it ──────
const MIME = { ".html": "text/html", ".js": "text/javascript", ".css": "text/css", ".wasm": "application/wasm" };
const server = createServer(async (req, res) => {
  const p = new URL(req.url, "http://x").pathname;
  if (p.startsWith("/api/")) return res.writeHead(404, { "content-type": "application/json" }).end('{"error":"no server"}');
  const file = path.join(dist, path.normalize(p));
  const hit = file.startsWith(dist) && path.extname(file) && existsSync(file) ? file : path.join(dist, "index.html");
  res.writeHead(200, { "content-type": MIME[path.extname(hit)] ?? "application/octet-stream" }).end(await readFile(hit));
});
await new Promise((r) => server.listen(0, "127.0.0.1", r));
const BASE = `http://127.0.0.1:${server.address().port}`;

// The verification page's HTML, from the function itself (a stub DB that knows one token).
const stmt = { bind: () => stmt, first: async () => ({ id: 1, user_id: "u", expires_at: Infinity, used_at: null }), run: async () => ({ success: true, meta: { changes: 1 } }) };
const verifyHtml = async (token) => (await verifyPage({ request: new Request(`${BASE}/api/auth/verify?token=${token}`), env: { DB: { prepare: () => stmt } } })).text();
const VERIFY = { "verify-ok": await verifyHtml("x".repeat(32)), "verify-fail": await verifyHtml("") };

// What a page declares, plus the colour `bg-surface` really paints with (the header and the player).
const declared = (page) =>
  page.evaluate(() => {
    const meta = (n) => document.querySelector(`meta[name="${n}"]`)?.getAttribute("content") ?? null;
    const probe = document.body.appendChild(Object.assign(document.createElement("div"), { className: "bg-surface" }));
    probe.style.color = meta("theme-color"); // resolved by the browser, so #fff and #ffffff are one colour
    const { backgroundColor: surface, color: themeColor } = getComputedStyle(probe);
    probe.remove();
    return {
      attr: document.documentElement.getAttribute("data-theme"),
      computed: getComputedStyle(document.documentElement).colorScheme,
      meta: meta("color-scheme"),
      themeColor,
      surface,
    };
  });

const failures = [];
const hold = (label, got, want) => {
  const ok = JSON.stringify(got) === JSON.stringify(want);
  console.log(`${ok ? "ok  " : "FAIL"} ${label}: ${JSON.stringify(got)}${ok ? "" : ` — want ${JSON.stringify(want)}`}`);
  if (!ok) failures.push(label);
};
const holdState = async (label, page, attr, scheme) => {
  const d = await declared(page);
  hold(`${label} · data-theme`, d.attr, attr);
  hold(`${label} · computed color-scheme`, d.computed, scheme);
  hold(`${label} · meta color-scheme`, d.meta, scheme);
  hold(`${label} · meta theme-color = painted surface`, d.themeColor, d.surface);
};

const browser = await chromium.launch(process.env.WIE_CHROME_CHANNEL ? { channel: process.env.WIE_CHROME_CHANNEL } : {});
try {
  // ── the three states ────────────────────────────────────────────────────────────────────────
  const bare = await (await browser.newContext({ javaScriptEnabled: false })).newPage();
  await bare.goto(BASE);
  await holdState("no attribute (before the bundle runs)", bare, null, "dark");

  const page = await (await browser.newContext({ viewport: { width: 1280, height: 800 } })).newPage();
  await page.goto(BASE);
  await page.getByRole("navigation").waitFor();
  await holdState("dark (first visit)", page, "dark", "dark");
  await page.getByRole("button", { name: "라이트 모드로 전환" }).click();
  await holdState("light (toggled)", page, "light", "light only");
  await page.reload();
  await page.getByRole("navigation").waitFor();
  await holdState("light (reloaded — the saved choice)", page, "light", "light only");

  // ── one owner of the theme: toggled in the player, shown by the header after leaving ────────
  await page.locator('[data-testid="file-input-play"]').setInputFiles(GAME);
  await page.locator('[data-testid="screen"]').waitFor();
  await page.getByRole("button", { name: "다크 모드", exact: true }).click();
  await holdState("dark (toggled inside the player)", page, "dark", "dark");
  await page.getByRole("button", { name: "게임 나가기" }).click();
  hold("after leaving the player the header offers the other theme", await page.getByRole("button", { name: "라이트 모드로 전환" }).count(), 1);

  // ── the server-rendered verification page ───────────────────────────────────────────────────
  for (const [name, html] of Object.entries(VERIFY)) {
    await bare.setContent(html);
    const d = await declared(bare); // no stylesheet here: the <meta> is the declaration, `surface` is unset
    hold(`${name} · meta color-scheme`, d.meta, "dark");
    hold(`${name} · meta theme-color = body`, d.themeColor, await bare.evaluate(() => getComputedStyle(document.body).backgroundColor));
  }

  if (shotsDir) await capture(browser, shotsDir);
} finally {
  await browser.close();
  server.close();
}
if (failures.length) {
  console.error(`\n${failures.length} declaration(s) off — see FAIL lines above`);
  process.exit(1);
}
console.log("\ncolor-scheme: every state declares its scheme");

// ── --shots: walk every screen once per width × OS scheme × theme ───────────────────────────────
async function capture(browser, dir) {
  await mkdir(dir, { recursive: true });
  const now = Date.now();
  // A logged-in account as the local stub answers it. Names are made up; nothing leaves this machine.
  const API = {
    "/api/auth/me": { ok: true, authenticated: true, emailConfigured: true, filesConfigured: true, user: { id: "u1", email: "player@example.com", email_verified: false } },
    "/api/files": { ok: true, enabled: true, usage: { used: 760 * 2 ** 20, quota: 2 ** 30 }, files: [
      { id: "f1", file_name: "sample-game.zip", kind: "zip", content_hash: "a".repeat(64), size: 412_000, created_at: now },
      { id: "f2", file_name: "notes.txt", kind: "txt", content_hash: "b".repeat(64), size: 1_200, created_at: now },
    ] },
    "/api/saves": { ok: true, usage: { used: 95 * 2 ** 20, quota: 100 * 2 ** 20 }, saves: [
      { id: "s1", rom_hash: "a".repeat(64), slot_label: "", device_label: "Mac · Safari", payload_bytes: 20_480, checksum: "", updated_at: now, created_at: now, prev_updated_at: now - 86_400_000 },
      { id: "s2", rom_hash: "c".repeat(64), slot_label: "자동저장", device_label: "iPhone", payload_bytes: 4_096, checksum: "", updated_at: now, created_at: now },
    ] },
    "/api/devices": { ok: true, devices: [{ device_id: "other", label: "iPhone", last_login_at: now, last_seen_at: now, item_count: 3, total_bytes: 900_000, last_run_at: now, last_save_at: now, slot_count: 2 }] },
    "/api/inquiries": { ok: true, inquiries: [{ id: "q1", title: "화면이 멈춥니다", body: "", has_attachment: 1, status: "open", created_at: now }] },
  };
  const tab = (page, label) => page.getByRole("navigation").getByRole("button", { name: label }).click();
  let n = 0;

  for (const width of [390, 1280])
    for (const os of ["light", "dark"])
      for (const theme of ["light", "dark"]) {
        const ctx = await browser.newContext({ viewport: { width, height: width === 390 ? 844 : 800 }, colorScheme: os });
        await ctx.addInitScript((t) => localStorage.setItem("wie-theme", t), theme);
        const page = await ctx.newPage();
        const shot = async (name, fullPage = true) => {
          await page.waitForTimeout(250); // the body's 0.2s colour transition, toasts sliding in
          await page.screenshot({ path: path.join(dir, `${name}--${width}--os-${os}--theme-${theme}.png`), fullPage });
          n++;
        };
        const open = async () => {
          await page.goto(BASE);
          await page.getByRole("navigation").waitFor();
        };

        // logged out
        await open();
        await shot("library-empty");
        for (const [label, name] of [["세이브 동기화", "cloud"], ["문의·신고", "inquiry"], ["도움말", "help"], ["서비스 정보", "info"]]) {
          await tab(page, label);
          await shot(`${name}-logged-out`);
        }
        await tab(page, "문의·신고");
        await page.getByRole("button", { name: "권리 침해 신고 · 삭제요청" }).click();
        await page.getByRole("button", { name: "자동으로 첨부될 환경정보 보기" }).click();
        await shot("inquiry-report-form");
        await page.getByRole("button", { name: "로그인 / 가입" }).click();
        await shot("account-login", false);
        await page.getByRole("button", { name: "가입", exact: true }).click();
        await page.locator('input[autocomplete="new-password"]').nth(0).fill("aaaaaaaa");
        await page.locator('input[autocomplete="new-password"]').nth(1).fill("b");
        await shot("account-register-mismatch", false);
        await page.getByRole("button", { name: "로그인", exact: true }).click();
        await page.getByRole("button", { name: "비밀번호를 잊으셨나요?" }).click();
        await shot("account-forgot", false);
        await page.goto(`${BASE}/?reset=capture`);
        await page.getByRole("dialog").waitFor();
        await shot("account-reset", false);

        // a blocked file (notice + error toast), then a stored game (list row)
        await open();
        await page.locator('[data-testid="file-input"]').setInputFiles({ name: "setup.exe", mimeType: "application/octet-stream", buffer: Buffer.from("MZ") });
        await shot("library-rejected-toast");
        await page.locator('[data-testid="file-input"]').setInputFiles(GAME);
        await page.locator('[data-testid="run-game"]').waitFor();
        await shot("library-local-game");

        // the player: an engine that cannot load, loading, a game that quit, a running one, its popover and overlays
        await page.route("**/*.wasm", (r) => r.abort(), { times: 1 });
        await page.reload();
        await page.locator('[data-testid="run-game"]').click();
        await page.getByRole("alert").waitFor();
        await shot("player-error", false);
        await page.getByRole("button", { name: "나가기", exact: true }).click();
        await page.route("**/*.wasm", async (r) => (await new Promise((go) => setTimeout(go, 2500)), r.continue()), { times: 1 });
        await page.locator('[data-testid="run-game"]').click(); // the retry fetches the engine again — slowly
        await page.getByText("게임을 불러오는 중").waitFor();
        await shot("player-loading", false);
        await page.getByText("게임이 종료되었습니다").waitFor(); // this fixture prints and quits
        await shot("player-exited", false);
        await page.getByRole("button", { name: "나가기", exact: true }).click();
        await page.locator('[data-testid="file-input-play"]').setInputFiles(DRAWS);
        await page.getByText("게임을 불러오는 중").waitFor({ state: "detached" });
        await page.getByRole("button", { name: "5", exact: true }).click(); // it paints on a key
        await page.waitForTimeout(1000);
        await shot("player-running", false);
        await page.getByRole("button", { name: /^음량/ }).click();
        await shot("player-volume", false);
        await page.mouse.click(5, 5); // the click-away backdrop
        await page.getByRole("button", { name: "키 설정(리매핑)" }).click();
        await shot("player-keyremap", false);
        await page.keyboard.press("Escape");
        await page.getByRole("button", { name: /^메뉴/ }).click();
        await shot("player-menu", false);
        await page.getByRole("dialog").getByRole("button", { name: "도움말" }).click();
        await shot("player-overlay-help", false);
        await ctx.close();

        // logged in (stubbed /api)
        const ctx2 = await browser.newContext({ viewport: { width, height: width === 390 ? 844 : 800 }, colorScheme: os });
        await ctx2.addInitScript((t) => localStorage.setItem("wie-theme", t), theme);
        await ctx2.route("**/api/**", (r) => r.fulfill({ json: (r.request().method() === "GET" && API[new URL(r.request().url()).pathname]) || { ok: true } }));
        const p2 = await ctx2.newPage();
        const shot2 = async (name, fullPage = true) => {
          await p2.waitForTimeout(250);
          await p2.screenshot({ path: path.join(dir, `${name}--${width}--os-${os}--theme-${theme}.png`), fullPage });
          n++;
        };
        await p2.goto(BASE);
        await p2.getByText("sample-game.zip").waitFor();
        await p2.getByRole("checkbox", { name: "sample-game.zip 선택" }).check();
        await shot2("library-logged-in");
        await tab(p2, "세이브 동기화");
        await p2.getByText("Mac · Safari").waitFor();
        await shot2("cloud-logged-in");
        await tab(p2, "문의·신고");
        await p2.getByText("화면이 멈춥니다").waitFor();
        await shot2("inquiry-logged-in");
        await p2.getByRole("button", { name: /^계정/ }).click();
        await p2.getByText("iPhone").first().waitFor();
        await p2.getByRole("button", { name: "별칭 편집" }).first().click();
        await shot2("account-logged-in", false);

        if (theme === "dark") // no theme setting on this page — once per width × OS
          for (const [name, html] of Object.entries(VERIFY)) {
            await p2.setContent(html);
            await p2.screenshot({ path: path.join(dir, `${name}--${width}--os-${os}.png`) });
            n++;
          }
        await ctx2.close();
      }
  console.log(`shots: ${n} files in ${dir}`);
}
