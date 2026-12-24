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
// and, since a declared scheme is only worth holding while the colours in it are the ones we named:
//   • the three filled keys of the keypad (통화 · 종료 · OK) are painted with the fill their caller
//     names — the button's own default must lose (it won by stylesheet order until 2026-12-23) —
//     and their label reads at 4.5:1 on it, in both themes. The label must be text: a colour emoji
//     is not painted with the ink, so its contrast figure would describe nothing on screen
//   • a failed upload's status and the note under it read at 4.5:1, in both themes
//   • every coloured button and status word reads at 4.5:1 in both themes — and a button still does
//     with the pointer over it (a dark accent button's hover used to be 2.54:1): the accent buttons
//     of the library, the forms and the player, 「삭제」, the upload states, the badges and notices
//     that carry a colour. The toast's ✓ is a mark, not text: 3:1
//   • the game screen has an edge — a white screen on the light surface had none. The canvas
//     element is the picture's own box (as large as the area between the rails allows, aspect
//     kept, also after a game resizes it while running), and a 1px line in the colour the
//     stylesheet names is PAINTED outside each of its four sides — read from a screenshot, so a
//     line the rails or the viewport clipped is not there. Phone, desktop and landscape widths
//
// ★It reads DECLARATIONS. No browser here can switch adaptive dark mode on, and a script cannot see
// it anyway (getComputedStyle returns the authored colours) — a green run is not «looked right in
// Safari with the mode on».
//
// Usage (needs web/dist — `cd web && npm run build` — and `npx playwright install chromium`):
//   WIE_BROWSER=webkit|firefox runs the same pass in that engine (CI runs Chromium only).
//   node scripts/check-color-scheme.mjs                 rc 0 held · 1 a declaration is off · 2 could not measure
//   node scripts/check-color-scheme.mjs --shots <dir>   also capture every screen: 390/1280 wide ×
//                                                       OS light/dark × theme light/dark. /api is
//                                                       answered by a local stub — no account, no server.
import { createServer } from "node:http";
import { existsSync } from "node:fs";
import { mkdir, readFile } from "node:fs/promises";
import path from "node:path";
import * as engines from "playwright";
import { onRequestGet as verifyPage } from "../functions/api/auth/verify.js";

const root = path.resolve(import.meta.dirname, "..");
const dist = path.join(root, "web/dist");
const GAME = path.join(root, "test_data/helloworld_ktf.zip"); // committed fixtures, not games
const DRAWS = path.join(root, "test_data/keydraw_ktf.zip");
const RESIZES = path.join(root, "test_data/resize_draw_ktf.zip"); // boots at 240×320, then asks the host for 320×400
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

// What an element is painted with, as sRGB bytes: every background behind it, then its text colour
// on top (a 1px canvas does the alpha and the oklch → sRGB), and the WCAG contrast of the two.
// `named` is the last plain `bg-*` class on it — the caller's — and `namedFill` what that class paints.
const painted = (locator) =>
  locator.evaluate((el) => {
    const g = document.createElement("canvas").getContext("2d", { willReadFrequently: true });
    const stack = (colours) => {
      g.clearRect(0, 0, 1, 1);
      for (const css of colours) (g.fillStyle = css), g.fillRect(0, 0, 1, 1);
      return [...g.getImageData(0, 0, 1, 1).data.slice(0, 3)];
    };
    const lum = ([r, gr, b]) => [r, gr, b].map((v) => (v / 255 <= 0.04045 ? v / 255 / 12.92 : ((v / 255 + 0.055) / 1.055) ** 2.4)).reduce((s, v, i) => s + v * [0.2126, 0.7152, 0.0722][i], 0);
    const behind = [];
    for (let n = el; n; n = n.parentElement) behind.unshift(getComputedStyle(n).backgroundColor);
    const fill = stack(behind);
    const ink = stack([...behind, getComputedStyle(el).color]);
    const [hi, lo] = [lum(fill), lum(ink)].sort((a, b) => b - a);
    const named = [...el.classList].filter((c) => c.startsWith("bg-")).pop() ?? null;
    const probe = document.body.appendChild(Object.assign(document.createElement("div"), { className: named ?? "" }));
    const namedFill = named && stack([...behind.slice(0, -1), getComputedStyle(probe).backgroundColor]);
    probe.remove();
    return { fill, ink, contrast: (hi + 0.05) / (lo + 0.05), named, namedFill, text: el.textContent };
  });
const holdReadable = (label, p, min = 4.5) => hold(`${label} · ${p.contrast.toFixed(2)}:1 (${p.ink} on ${p.fill}) is at least ${min}:1`, p.contrast >= min, true);
// One place on screen, as it rests and — for a button — with the pointer really over it.
const holdPlace = async (label, locator, { hover = false, min = 4.5 } = {}) => {
  const rest = await painted(locator);
  holdReadable(label, rest, min);
  if (hover) {
    await locator.hover();
    holdReadable(`${label} · hover`, await painted(locator), min);
    await locator.page().mouse.move(0, 0);
  }
  return rest;
};
const holdKeys = async (label, page) => {
  for (const name of ["통화", "종료(게임 키)", "확인"]) {
    const p = await painted(page.getByRole("button", { name, exact: true }));
    hold(`${label} · ${name} key · painted with the fill its caller names (${p.named})`, p.fill, p.namedFill);
    hold(`${label} · ${name} key · label "${p.text}" is text the ink paints, not a colour emoji`, /\p{Extended_Pictographic}/u.test(p.text), false);
    holdReadable(`${label} · ${name} key · label`, p);
  }
};

// A logged-in account as a local stub answers it. Names are made up; nothing leaves this machine.
// Every upload fails — the one way to see the failed-upload list without a server — unless the
// caller answers uploads itself (`upload`).
const now = Date.now();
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
const failed = (r) => r.fulfill({ status: 500, json: { error: "서버가 응답하지 않습니다" } });
const loggedIn = async (browser, options, theme, upload = failed) => {
  const ctx = await browser.newContext(options);
  await ctx.addInitScript((t) => localStorage.setItem("wie-theme", t), theme);
  await ctx.route("**/api/**", (r) => {
    const method = r.request().method();
    const { pathname } = new URL(r.request().url());
    if (method === "POST" && pathname === "/api/files") return upload(r);
    return r.fulfill({ json: (method === "GET" && API[pathname]) || { ok: true } });
  });
  return ctx;
};
const failAnUpload = async (page) => {
  await page.goto(BASE);
  await page.getByText("sample-game.zip").waitFor();
  await page.locator('[data-testid="file-input"]').setInputFiles(GAME); // a logged-in device uploads what it is given
  await page.getByText("실패한 항목은").waitFor();
};

const NOTE = { name: "note.txt", mimeType: "text/plain", buffer: Buffer.from("note") }; // an attachment both forms take

// ── every coloured button and status word, one theme: logged out, then logged in ────────────────
async function holdPlaces(browser, theme) {
  const L = (place) => `${theme} · ${place}`;
  const button = (page, name) => page.getByRole("button", { name, exact: true });
  const tab = (page, label) => page.getByRole("navigation").getByRole("button", { name: label }).click();

  // logged out: the device's own list, help, the report form, the account forms, the player
  const out = await browser.newContext({ viewport: { width: 1280, height: 800 } });
  await out.addInitScript((t) => {
    localStorage.setItem("wie-theme", t);
    localStorage.setItem("wie.keymap.v1", '{"KeyW":"UP"}'); // most keys unbound: help and the key sheet say so
  }, theme);
  await out.route(/\/api\/(reports|auth\/reset)$/, (r) => r.fulfill({ json: { ok: true } }));
  const page = await out.newPage();
  await page.goto(BASE);
  await page.locator('[data-testid="file-input"]').setInputFiles(GAME);
  await holdPlace(L("toast ✓ (a mark)"), page.getByText("✓", { exact: true }), { min: 3 });
  const run = await holdPlace(L("「실행」"), page.locator('[data-testid="run-game"]'), { hover: true });
  if (theme === "light") hold(L("「실행」 · the accent button's text is still white"), run.ink, [255, 255, 255]);
  await holdPlace(L("「삭제」"), button(page, "삭제"), { hover: true });
  await holdPlace(L("「이 기기 전체 삭제」"), button(page, "이 기기 전체 삭제"), { hover: true });
  await page.locator('[data-testid="file-input"]').setInputFiles({ name: "setup.exe", mimeType: "application/octet-stream", buffer: Buffer.from("MZ") });
  await holdPlace(L("rejected file · name"), page.getByText("불러올 수 없는 파일"));
  await holdPlace(L("rejected file · reason"), page.getByText("사유:"));
  await tab(page, "도움말");
  await holdPlace(L("help · 「미설정」"), page.getByText("미설정").first());
  await tab(page, "서비스 정보");
  await holdPlace(L("info · upstream link"), page.getByRole("link", { name: "github.com/dlunch/wie" }));
  await tab(page, "문의·신고");
  await button(page, "권리 침해 신고 · 삭제요청").click();
  await page.locator('input[type="file"]').setInputFiles(NOTE);
  await holdPlace(L("report form · 「첨부됨」"), page.getByText("첨부됨:"));
  await holdPlace(L("report form · 「신고 접수」"), button(page, "신고 접수"), { hover: true });
  await page.getByPlaceholder("신고자 성명").fill("홍길동");
  await page.getByPlaceholder("회신용 연락처").fill("owner@example.com");
  await page.getByPlaceholder("침해 주장 내용").fill("검사용으로 적은 신고 내용입니다.");
  await page.getByRole("checkbox").check();
  await button(page, "신고 접수").click();
  await holdPlace(L("report form · received"), page.getByText("추가 확인이 필요하면"));
  await button(page, "로그인 / 가입").click();
  await holdPlace(L("account · 「로그인」 submit"), page.getByRole("dialog").locator('button[type="submit"]'), { hover: true });
  await page.goto(`${BASE}/?reset=check`);
  await holdPlace(L("reset · 「비밀번호 변경」"), button(page, "비밀번호 변경"), { hover: true });
  for (const n of [0, 1]) await page.locator('input[autocomplete="new-password"]').nth(n).fill("aaaaaaaa");
  await button(page, "비밀번호 변경").click();
  await holdPlace(L("reset · 「로그인 화면으로」"), button(page, "로그인 화면으로"), { hover: true });
  await button(page, "로그인 화면으로").click();
  await page.keyboard.press("Escape");
  await page.locator('[data-testid="run-game"]').click(); // this fixture prints and quits
  await holdPlace(L("player · 「다시 실행」"), button(page, "다시 실행"), { hover: true });
  await button(page, "키 설정(리매핑)").click();
  await holdPlace(L("key sheet · unbound keys"), page.getByText("바인딩이 없는 키"));
  await out.close();

  // logged in: the vault, the three upload states, saves, the inquiry form, the account sheet
  let posts = 0;
  let finish;
  const held = new Promise((go) => (finish = go));
  const ctx = await loggedIn(browser, { viewport: { width: 1280, height: 800 } }, theme, async (r) => {
    if (++posts === 1) return r.fulfill({ status: 409, json: { error: "이미 있습니다", code: "duplicate" } });
    await held; // the second upload stays «업로드중…» until it has been read
    return r.fulfill({ json: { ok: true } });
  });
  const p = await ctx.newPage();
  await p.goto(BASE);
  await p.getByText("sample-game.zip").waitFor();
  await holdPlace(L("vault · 「실행」"), button(p, "실행"), { hover: true });
  await holdPlace(L("vault · 「삭제」"), button(p, "서버에서 삭제").first(), { hover: true });
  await holdPlace(L("vault · usage %"), p.getByText("74%", { exact: true }));
  await p.locator('[data-testid="file-input"]').setInputFiles([GAME, DRAWS]);
  await holdPlace(L("upload · 「이미 보관함 ✓」"), p.getByText("이미 보관함 ✓"));
  await holdPlace(L("upload · 「업로드중…」"), p.getByText("업로드중…"));
  finish();
  await holdPlace(L("upload · 「완료 ✓」"), p.getByText("완료 ✓"));
  await tab(p, "세이브 동기화");
  await holdPlace(L("saves · usage %"), p.getByText("95%", { exact: true }));
  await holdPlace(L("saves · 「삭제」"), button(p, "삭제").first(), { hover: true });
  await tab(p, "문의·신고");
  await p.locator('input[type="file"]').setInputFiles(NOTE);
  await holdPlace(L("inquiry form · 「첨부됨」"), p.getByText("첨부됨:"));
  await holdPlace(L("inquiry form · 「보내기」"), button(p, "보내기"), { hover: true });
  await p.getByRole("button", { name: /^계정/ }).click();
  await holdPlace(L("account · 「미인증」 badge"), p.getByText("미인증", { exact: true }));
  await holdPlace(L("account · 「이 기기」 badge"), p.getByText("이 기기", { exact: true }));
  await button(p, "별칭 편집").first().click();
  await button(p, "저장").click();
  await holdPlace(L("account · 「저장됨 ✓」"), p.getByText("저장됨 ✓")); // shown for 1.8 s
  await ctx.route("**/api/auth/me", (r) => r.fulfill({ json: { ...API["/api/auth/me"], user: { ...API["/api/auth/me"].user, email_verified: true } } }));
  await p.reload();
  await p.getByRole("button", { name: /^계정/ }).click();
  await holdPlace(L("account · 「인증됨」 badge"), p.getByText("인증됨", { exact: true }));
  await ctx.close();
}

// ── the game screen's edge, one theme at one viewport: a 240×320 screen, then one resized while running ─
async function holdScreenEdge(browser, theme, [width, height]) {
  const ctx = await browser.newContext({ viewport: { width, height } });
  await ctx.addInitScript((t) => localStorage.setItem("wie-theme", t), theme);
  const reader = await ctx.newPage(); // decodes the screenshot — what was painted, not what was declared
  const page = await ctx.newPage();
  for (const [fixture, size] of [[DRAWS, [240, 320]], [RESIZES, [320, 400]]]) {
    const L = `${theme} · ${width}×${height} · ${size.join("×")} screen`;
    await page.goto(BASE);
    await page.locator('[data-testid="file-input-play"]').setInputFiles(fixture);
    const screen = page.locator('[data-testid="screen"]');
    await page.waitForFunction(([w, h]) => ((c) => c?.width === w && c.height === h)(document.querySelector('[data-testid="screen"]')), size).catch(() => {});
    await page.getByText("게임을 불러오는 중").waitFor({ state: "detached" });
    hold(`${L} · canvas size`, await screen.evaluate((c) => [c.width, c.height]), size);

    // the element's box is the box the picture is fitted into its area with
    const area = await screen.locator("xpath=..").boundingBox();
    const box = await screen.boundingBox();
    const k = Math.min(area.width / size[0], area.height / size[1]);
    const fit = { x: area.x + (area.width - size[0] * k) / 2, y: area.y + (area.height - size[1] * k) / 2, r: area.x + (area.width + size[0] * k) / 2, b: area.y + (area.height + size[1] * k) / 2 };
    const off = Math.max(...[box.x - fit.x, box.y - fit.y, box.x + box.width - fit.r, box.y + box.height - fit.b].map(Math.abs));
    hold(`${L} · the element is the picture's box, off by ${off.toFixed(2)}px (${Math.round(box.width)}×${Math.round(box.height)} in ${Math.round(area.width)}×${Math.round(area.height)}) — at most 1px`, off <= 1, true);

    // each side: of the pixels from 1 inside to 3 outside, at its middle, exactly one is the line
    const edge = await screen.evaluate((c) => {
      const g = document.createElement("canvas").getContext("2d", { willReadFrequently: true });
      g.fillStyle = getComputedStyle(c).outlineColor;
      g.fillRect(0, 0, 1, 1);
      return [...g.getImageData(0, 0, 1, 1).data.slice(0, 3)];
    });
    const [l, t, r, b] = [box.x, box.y, box.x + box.width, box.y + box.height].map(Math.round);
    const [mx, my] = [Math.round(box.x + box.width / 2), Math.round(box.y + box.height / 2)];
    const SIDES = { top: [0, 1, 2, 3].map((o) => [mx, t - 3 + o]), bottom: [0, 1, 2, 3].map((o) => [mx, b - 1 + o]), left: [0, 1, 2, 3].map((o) => [l - 3 + o, my]), right: [0, 1, 2, 3].map((o) => [r - 1 + o, my]) };
    const painted = await reader.evaluate(async ([png, points]) => {
      const img = new Image();
      img.src = `data:image/png;base64,${png}`;
      await img.decode();
      const g = Object.assign(document.createElement("canvas"), { width: img.width, height: img.height }).getContext("2d");
      g.drawImage(img, 0, 0);
      return points.map(([x, y]) => [...g.getImageData(x, y, 1, 1).data.slice(0, 3)]);
    }, [(await page.screenshot()).toString("base64"), Object.values(SIDES).flat()]);
    const lines = Object.keys(SIDES).map((_, i) => painted.slice(i * 4, i * 4 + 4).filter((px) => px.every((v, c) => Math.abs(v - edge[c]) <= 3)).length);
    hold(`${L} · a 1px line of ${edge} is painted outside the top, bottom, left and right`, lines, [1, 1, 1, 1]);
  }
  await ctx.close();
}

const engine = engines[process.env.WIE_BROWSER ?? "chromium"];
if (!engine?.launch) {
  console.error(`COULD NOT MEASURE: WIE_BROWSER=${process.env.WIE_BROWSER} is not chromium, webkit or firefox`);
  process.exit(2);
}
const browser = await engine.launch(process.env.WIE_CHROME_CHANNEL ? { channel: process.env.WIE_CHROME_CHANNEL } : {});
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
  await holdKeys("light", page);
  await page.getByRole("button", { name: "다크 모드", exact: true }).click();
  await holdState("dark (toggled inside the player)", page, "dark", "dark");
  await holdKeys("dark", page);
  await page.getByRole("button", { name: "게임 나가기" }).click();
  hold("after leaving the player the header offers the other theme", await page.getByRole("button", { name: "라이트 모드로 전환" }).count(), 1);

  // ── the server-rendered verification page ───────────────────────────────────────────────────
  for (const [name, html] of Object.entries(VERIFY)) {
    await bare.setContent(html);
    const d = await declared(bare); // no stylesheet here: the <meta> is the declaration, `surface` is unset
    hold(`${name} · meta color-scheme`, d.meta, "dark");
    hold(`${name} · meta theme-color = body`, d.themeColor, await bare.evaluate(() => getComputedStyle(document.body).backgroundColor));
  }

  // ── a failed upload is read in both themes ──────────────────────────────────────────────────
  for (const theme of ["light", "dark"]) {
    const ctx = await loggedIn(browser, { viewport: { width: 1280, height: 800 } }, theme);
    const p = await ctx.newPage();
    await failAnUpload(p);
    holdReadable(`${theme} · failed upload · status`, await painted(p.getByText("실패", { exact: true })));
    holdReadable(`${theme} · failed upload · note under the list`, await painted(p.getByText("실패한 항목은")));
    await ctx.close();
  }

  // ── coloured buttons and status words are read in both themes, resting and under the pointer ─
  for (const theme of ["light", "dark"]) await holdPlaces(browser, theme);

  // ── the game screen's edge: phone and desktop in both themes, and one landscape phone ───────
  for (const theme of ["light", "dark"]) for (const viewport of [[390, 844], [1280, 800]]) await holdScreenEdge(browser, theme, viewport);
  await holdScreenEdge(browser, "light", [844, 390]);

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
        const ctx2 = await loggedIn(browser, { viewport: { width, height: width === 390 ? 844 : 800 }, colorScheme: os }, theme);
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
        await failAnUpload(p2);
        await shot2("library-upload-failed");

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
