#!/usr/bin/env node
// End-to-end font pipeline acceptance for a built KtPane app and the font harness.
//
// Usage:
//   node tests/font-pipeline.mjs \
//     --stock /path/to/my-app/build/ktpane/web \
//     --harness /path/to/font-harness/build/ktpane/web \
//     [--custom-font /path/to/custom-font/build/ktpane/web] \
//     [--ui-font /path/to/system-ui-sample.otf --cjk-font /path/to/system-cjk-sample.otf] \
//     [--playwright /path/to/node_modules/playwright] \
//     [--out report.json]
//
// --playwright also accepts the KTPANE_PLAYWRIGHT environment variable; otherwise
// "playwright" is resolved from normal node_modules lookup.
// Groups without their --stock / --harness root are reported as skipped, not passed.
// The __TAURI__.core.invoke cases inject a simulated IPC transport while executing
// the real SDK and UI code; they are labelled "simulated-tauri-ipc" in results.

import { createRequire } from "node:module";
import fs from "node:fs";
import http from "node:http";
import path from "node:path";
import { pathToFileURL } from "node:url";

function parseArgs(argv) {
  const out = {};
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (!a.startsWith("--")) throw new Error("Unexpected positional argument: " + a);
    const key = a.slice(2);
    const val = argv[i + 1];
    if (val === undefined || val.startsWith("--")) throw new Error("Missing value for " + a);
    out[key] = val;
    i++;
  }
  return out;
}

const args = parseArgs(process.argv.slice(2));

async function loadPlaywright() {
  const explicit = args.playwright || process.env.KTPANE_PLAYWRIGHT;
  if (explicit) {
    const mod = await import(pathToFileURL(path.resolve(explicit, "index.mjs")).href).catch(() => null);
    if (mod?.chromium) return mod;
    const require = createRequire(import.meta.url);
    return require(path.resolve(explicit));
  }
  const require = createRequire(import.meta.url);
  return require("playwright");
}

const MIME = {
  ".html": "text/html; charset=utf-8",
  ".js": "text/javascript; charset=utf-8",
  ".mjs": "text/javascript; charset=utf-8",
  ".wasm": "application/wasm",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".woff2": "font/woff2",
  ".woff": "font/woff",
  ".otf": "font/otf",
  ".ttf": "font/ttf",
  ".txt": "text/plain; charset=utf-8",
  ".svg": "image/svg+xml",
  ".png": "image/png",
};

function startStaticServer(root) {
  const absRoot = path.resolve(root);
  return new Promise((resolve, reject) => {
    const server = http.createServer((req, res) => {
      try {
        const u = new URL(req.url || "/", "http://127.0.0.1");
        let rel = decodeURIComponent(u.pathname);
        if (rel.endsWith("/")) rel += "index.html";
        const file = path.resolve(absRoot, "." + rel);
        if (file !== absRoot && !file.startsWith(absRoot + path.sep)) {
          res.writeHead(403).end("forbidden");
          return;
        }
        fs.stat(file, (err, st) => {
          if (err || !st.isFile()) {
            res.writeHead(404).end("not found");
            return;
          }
          res.writeHead(200, {
            "Content-Type": MIME[path.extname(file).toLowerCase()] || "application/octet-stream",
            "Content-Length": st.size,
            "Cache-Control": "no-store",
          });
          fs.createReadStream(file).pipe(res);
        });
      } catch (e) {
        res.writeHead(400).end(String(e));
      }
    });
    server.on("error", reject);
    server.listen(0, "127.0.0.1", () => {
      const { port } = server.address();
      resolve({
        origin: `http://127.0.0.1:${port}`,
        async close() {
          server.closeAllConnections?.();
          await new Promise(r => server.close(() => r()));
        },
      });
    });
  });
}

const results = [];
let passed = 0, failed = 0, skipped = 0;

function record(name, status, detail) {
  results.push({ name, status, detail });
  if (status === "PASS") passed++;
  else if (status === "FAIL") failed++;
  else skipped++;
  console.log(`${status} ${name} :: ${JSON.stringify(detail)}`);
}

async function runCase(name, fn) {
  try {
    const detail = await fn();
    if (detail && detail.skipped) record(name, "SKIP", detail);
    else record(name, "PASS", detail);
  } catch (err) {
    record(name, "FAIL", { error: err?.message || String(err) });
  }
}

function assertCond(cond, message, extra) {
  if (!cond) {
    const suffix = extra !== undefined ? " :: " + JSON.stringify(extra) : "";
    throw new Error(message + suffix);
  }
}

async function measureBox(page, clip) {
  const bytes = await page.screenshot({ clip });
  return page.evaluate(async buf => {
    const bmp = await createImageBitmap(new Blob([new Uint8Array(buf)]));
    const c = document.createElement("canvas");
    c.width = bmp.width;
    c.height = bmp.height;
    const x = c.getContext("2d");
    x.drawImage(bmp, 0, 0);
    const d = x.getImageData(0, 0, c.width, c.height).data;
    let sat = 0, sat25 = 0, warm = 0, ink = 0, h = 2166136261 >>> 0;
    for (let i = 0; i < d.length; i += 4) {
      const mx = Math.max(d[i], d[i + 1], d[i + 2]);
      const mn = Math.min(d[i], d[i + 1], d[i + 2]);
      if (mx - mn > 70) sat++;
      if (mx - mn > 25) sat25++;
      if (d[i] > 220 && d[i + 1] > 100 && d[i + 1] < 240 && d[i + 2] < 120) warm++;
      if (d[i] < 200 || d[i + 1] < 200 || d[i + 2] < 200) ink++;
      h ^= d[i];
      h = Math.imul(h, 16777619) >>> 0;
    }
    return { sat, sat25, warm, ink, hash: h.toString(16) };
  }, Array.from(bytes));
}

async function measureLabel(page, label) {
  const loc = page.locator(`[aria-label="${label}"]`).first();
  const box = await loc.boundingBox({ timeout: 8000 });
  assertCond(box && box.width > 0 && box.height > 0, "missing label box " + label);
  return measureBox(page, box);
}

async function measureThreeSpans(page, label) {
  const box = await page.locator(`[aria-label="${label}"]`).first().boundingBox();
  const clip = { x: box.x, y: box.y, width: Math.min(box.width, 420), height: box.height };
  const bytes = await page.screenshot({ clip });
  return page.evaluate(async b => {
    const bmp = await createImageBitmap(new Blob([new Uint8Array(b)]));
    const c = document.createElement("canvas");
    c.width = bmp.width;
    c.height = bmp.height;
    const x = c.getContext("2d");
    x.drawImage(bmp, 0, 0);
    const d = x.getImageData(0, 0, c.width, c.height).data;
    const cols = [];
    for (let px = 0; px < c.width; px++) {
      let cnt = 0;
      for (let py = 0; py < c.height; py++) {
        const i = (py * c.width + px) * 4;
        if (d[i] < 200 || d[i + 1] < 200 || d[i + 2] < 200) cnt++;
      }
      if (cnt > 0) cols.push(px);
    }
    if (!cols.length) return [];
    const minX = cols[0], maxX = cols[cols.length - 1];
    const span = (maxX - minX) / 3;
    const out = [];
    for (let s = 0; s < 3; s++) {
      const sx = Math.floor(minX + s * span), ex = Math.floor(minX + (s + 1) * span);
      let h = 2166136261 >>> 0, ink = 0;
      for (let py = 0; py < c.height; py++) for (let px = sx; px < ex; px++) {
        const i = (py * c.width + px) * 4;
        h ^= d[i];
        h = Math.imul(h, 16777619) >>> 0;
        if (d[i] < 200 || d[i + 1] < 200 || d[i + 2] < 200) ink++;
      }
      out.push({ hash: h.toString(16), ink });
    }
    return out;
  }, Array.from(bytes));
}

function mockIpcInit(arg) {
  const toBytes = b64 => Uint8Array.from(atob(b64), c => c.charCodeAt(0)).buffer;
  const calls = [];
  globalThis.__tauriInvokeCalls = calls;
  globalThis.__TAURI__ = {
    core: {
      invoke: (cmd, cmdArgs) => {
        calls.push({ cmd, args: cmdArgs });
        if (arg.deny) return Promise.reject("ktpane_font_system_manifest not allowed. Permissions associated with this command: ktpane:allow-fonts");
        if (cmd === "ktpane_font_system_manifest") {
          return Promise.resolve([
            { id: "mock-ui-400", role: "ui", family: "Mock System UI", postScriptName: "MockUI-Regular", weight: 400, italic: false, variable: false },
            { id: "mock-cjk-400", role: "cjk", family: "Mock System CJK", postScriptName: "MockCJK-Regular", weight: 400, italic: false, variable: false },
          ]);
        }
        if (cmd === "ktpane_font_system_face") {
          if (cmdArgs && cmdArgs.id === "mock-ui-400") return Promise.resolve(new Uint8Array(toBytes(arg.uiB64)));
          if (cmdArgs && cmdArgs.id === "mock-cjk-400") return Promise.resolve(new Uint8Array(toBytes(arg.cjkB64)));
        }
        return Promise.reject("unknown command " + cmd);
      },
    },
  };
}

const offlineFontsSrc = fs.readFileSync(new URL("./offline-fonts.mjs", import.meta.url), "utf8");
const offlineFonts = (0, eval)("(" + offlineFontsSrc + ")");

const chromium = (await loadPlaywright()).chromium;
const browser = await chromium.launch({ headless: true });
const servers = [];

async function serve(root) {
  const s = await startStaticServer(root);
  servers.push(s);
  return s;
}

async function openHarness(harnessSrv, query, { initScript = null, initArg = undefined, route = null } = {}) {
  const ctx = await browser.newContext({ viewport: { width: 1280, height: 900 }, deviceScaleFactor: 1, locale: "en-US" });
  await ctx.addInitScript(() => {
    globalThis.__unhandledRejections = [];
    window.addEventListener("unhandledrejection", e => globalThis.__unhandledRejections.push(String(e.reason)));
  });
  if (initScript) await ctx.addInitScript(initScript, initArg);
  const page = await ctx.newPage();
  const errors = [], packOk = [], packAll = [], crossOrigin = [];
  const origin = harnessSrv.origin;
  page.on("pageerror", e => errors.push(e.message));
  page.on("response", r => {
    const u = new URL(r.url());
    if (u.origin !== origin) crossOrigin.push(r.url());
    if (u.pathname.startsWith("/fonts/") && u.pathname.endsWith(".woff2")) {
      const f = u.pathname.split("/").pop();
      packAll.push(f);
      if (r.status() === 200) packOk.push(f);
    }
  });
  if (route) await route(ctx, page);
  await page.goto(`${origin}/${query}`);
  await page.waitForFunction(() => window.ktpaneReady === true, null, { timeout: 30000 });
  await page.waitForTimeout(800);
  return {
    ctx, page, errors, packOk, packAll, crossOrigin,
    close: () => ctx.close(),
  };
}

async function clickCenter(page, locator) {
  const b = await locator.boundingBox({ timeout: 8000 });
  assertCond(b, "cannot click element without bounding box");
  await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2);
}

async function measurePickerGrin(page) {
  const picker = page.locator('[aria-label="emoji-picker"]').first();
  let btn = picker.getByRole("button", { name: "嘿嘿" }).first();
  if ((await btn.count()) === 0) btn = picker.getByRole("button").first();
  const b = await btn.boundingBox({ timeout: 8000 });
  return measureBox(page, b);
}

try {
  if (args.stock) {
    const stockSrv = await serve(args.stock);

    await runCase("stock-offline-fonts-and-emoji-404-fallback", async () => {
      const ctx = await browser.newContext({ viewport: { width: 1250, height: 850 } });
      try {
        const page = await ctx.newPage();
        await page.goto(stockSrv.origin + "/");
        const r = await offlineFonts(page);
        assertCond(r.emojiPixels > 12 && r.missingEmojiPixels > 12 && r.fonts === 4, "unexpected offline-fonts result", r);
        return { ...r, crossOriginBlockedByScript: true };
      } finally {
        await ctx.close();
      }
    });

    await runCase("stock-sc-resource-404-uses-local-cjk-sc-pack", async () => {
      const ctx = await browser.newContext({ viewport: { width: 1250, height: 850 } });
      const page = await ctx.newPage();
      const sc404 = [], localPack200 = [], errors = [];
      page.on("pageerror", e => errors.push(e.message));
      try {
        await page.route("**/*", route => {
          const u = new URL(route.request().url());
          if (u.pathname.endsWith("/noto-sc.woff2")) {
            sc404.push(u.pathname);
            return route.fulfill({ status: 404, body: "missing bundled sc" });
          }
          return route.continue();
        });
        page.on("response", r => {
          if (r.status() === 200 && new URL(r.url()).pathname.endsWith("/fonts/cjk-sc.woff2")) localPack200.push(r.url());
        });
        await page.goto(stockSrv.origin + "/");
        await page.waitForFunction(() => window.ktpaneReady === true, null, { timeout: 20000 });
        await page.waitForTimeout(1500);
        const field = page.getByRole("textbox").first();
        const box = await field.boundingBox();
        await page.mouse.click(box.x + box.width / 2, box.y + box.height / 2);
        await page.keyboard.press("ControlOrMeta+a");
        const sample = "中文测试骨直";
        await page.keyboard.insertText(sample);
        await page.waitForTimeout(500);
        const input = page.locator(".compose-backing-field").first();
        const text = await input.textContent();
        const m = await measureBox(page, box);
        assertCond(sc404.length > 0 && localPack200.length > 0 && text.includes(sample) && m.ink > 200 && errors.length === 0,
          "local cjk-sc pack did not back up missing bundled sc", { sc404: sc404.length, localPack200: localPack200.length, text, ink: m.ink, errors });
        return { sc404Count: sc404.length, localCjkSc200: localPack200.length, ink: m.ink, textMatches: true };
      } finally {
        await ctx.close();
      }
    });

    if (args["custom-font"]) {
      const customSrv = await serve(args["custom-font"]);
      await runCase("custom-font-app-sc-preserved-and-missing-sc-fallback", async () => {
        const ctx = await browser.newContext({ viewport: { width: 1250, height: 850 } });
        try {
          const page = await ctx.newPage();
          await page.goto(customSrv.origin + "/?font=custom");
          const r = await offlineFonts(page);
          assertCond(r.emojiPixels > 12 && r.missingEmojiPixels > 12, "custom font offline-fonts failed", r);
        } finally {
          await ctx.close();
        }
        const ctx2 = await browser.newContext({ viewport: { width: 1250, height: 850 } });
        const page2 = await ctx2.newPage();
        const localPack200 = [];
        try {
          await page2.route("**/*", route => {
            const u = new URL(route.request().url());
            if (u.pathname.endsWith("/app-sc.woff2")) return route.fulfill({ status: 404, body: "missing app sc" });
            return route.continue();
          });
          page2.on("response", r => {
            if (r.status() === 200 && new URL(r.url()).pathname.endsWith("/fonts/cjk-sc.woff2")) localPack200.push(r.url());
          });
          await page2.goto(customSrv.origin + "/");
          await page2.waitForFunction(() => window.ktpaneReady === true, null, { timeout: 20000 });
          await page2.waitForTimeout(1500);
          const field = page2.getByRole("textbox").first();
          const box = await field.boundingBox();
          await page2.mouse.click(box.x + box.width / 2, box.y + box.height / 2);
          await page2.keyboard.press("ControlOrMeta+a");
          await page2.keyboard.insertText("中文兜底测试");
          await page2.waitForTimeout(500);
          const m = await measureBox(page2, box);
          assertCond(localPack200.length > 0 && m.ink > 200, "custom app-sc 404 did not fall back to local pack", { localPack200: localPack200.length, ink: m.ink });
          return { customOfflineFontsPassed: true, localCjkSc200: localPack200.length, fallbackInk: m.ink };
        } finally {
          await ctx2.close();
        }
      });
    } else {
      record("custom-font-app-sc-preserved-and-missing-sc-fallback", "SKIP", { reason: "pass --custom-font <web build dir> to run" });
    }
  } else {
    record("stock-offline-fonts-and-emoji-404-fallback", "SKIP", { reason: "pass --stock" });
    record("stock-sc-resource-404-uses-local-cjk-sc-pack", "SKIP", { reason: "pass --stock" });
  }

  if (args.harness) {
    const harnessSrv = await serve(args.harness);

    await runCase("cjk-four-locales-and-global-locale-match", async () => {
      const locMap = [["zh-CN", 0], ["zh-TW", 1], ["ja", 2], ["ko", 3]];
      const perLocaleRow0to3 = [];
      const details = [];
      for (const [loc, idx] of locMap) {
        const h = await openHarness(harnessSrv, `?scene=cjk&locale=${encodeURIComponent(loc)}`);
        try {
          await h.page.waitForTimeout(800);
          const rows = [];
          for (let i = 0; i < 5; i++) rows.push(await measureLabel(h.page, `cjk-row-${i}`));
          const st = await h.page.evaluate(() => globalThis.__fontStatus);
          perLocaleRow0to3.push(rows.slice(0, 4).map(r => r.hash));
          details.push({ loc, row0to3: rows.slice(0, 4).map(r => r.hash), row4: rows[4].hash, expectedRow: idx, loadedCjk: st.loaded.filter(x => x.startsWith("cjk") || x === "bundled-sc") });
          assertCond(rows[4].hash === rows[idx].hash, `global CJK for ${loc} did not match explicit region`, { got: rows[4].hash, exp: rows[idx].hash });
          assertCond(h.errors.length === 0 && h.crossOrigin.length === 0, "errors or cross origin requests", { errors: h.errors, crossOrigin: h.crossOrigin });
        } finally {
          await h.close();
        }
      }
      // Explicit region helpers must stay stable across outer locales.
      for (let i = 0; i < 4; i++) {
        for (let j = 0; j < 4; j++) {
          assertCond(perLocaleRow0to3[0][i] === perLocaleRow0to3[j][i], "explicit CJK row changed with outer locale", { row: i, locIndex: j });
        }
      }
      const base = perLocaleRow0to3[0];
      assertCond(new Set(base).size === 4, "four CJK regions produced fewer than 4 distinct shapes", base);
      return { baseHashes: base, perLocaleGlobalMatches: true, details };
    });

    await runCase("cjk-mixed-spans-single-line", async () => {
      const h = await openHarness(harnessSrv, "?scene=cjk&locale=zh-TW");
      try {
        await h.page.waitForTimeout(800);
        const segs = await measureThreeSpans(h.page, "cjk-row-5");
        const st = await h.page.evaluate(() => globalThis.__fontStatus);
        assertCond(segs.length === 3 && new Set(segs.map(s => s.hash)).size === 3 && segs.every(s => s.ink > 100),
          "three 骨 spans did not render three distinct CJK forms", segs);
        assertCond(st.loaded.includes("cjk-tc") && !st.loaded.includes("cjk-jp") && !st.loaded.includes("cjk-hk"),
          "unexpected CJK packs loaded for global fallback", st.loaded);
        return { segmentHashes: segs.map(s => s.hash), segmentInk: segs.map(s => s.ink), loaded: st.loaded };
      } finally {
        await h.close();
      }
    });

    await runCase("cjk-locale-switch-no-remount", async () => {
      const locMap = [["zh-CN", "To zh-CN"], ["zh-TW", "To zh-TW"], ["ja", "To ja"], ["ko", "To ko"]];
      const expectedHashes = {};
      for (const [loc] of locMap) {
        const h = await openHarness(harnessSrv, `?scene=locale-switch&locale=${encodeURIComponent(loc)}`);
        try {
          await h.page.waitForTimeout(600);
          expectedHashes[loc] = (await measureLabel(h.page, "locale-line")).hash;
        } finally {
          await h.close();
        }
      }
      assertCond(new Set(Object.values(expectedHashes)).size === 4, "static locale-switch baselines not distinct", expectedHashes);
      const h = await openHarness(harnessSrv, "?scene=locale-switch&locale=zh-CN");
      try {
        const mount0 = await h.page.evaluate(() => globalThis.__mountToken);
        const seq = [];
        for (const [loc, btnName] of [...locMap.slice(1), locMap[0]]) {
          await clickCenter(h.page, h.page.getByRole("button", { name: btnName, exact: true }).first());
          await h.page.waitForTimeout(1800);
          const hash = (await measureLabel(h.page, "locale-line")).hash;
          seq.push({ loc, hash, matchesStatic: hash === expectedHashes[loc] });
        }
        const state = await h.page.evaluate(() => ({ mount: globalThis.__mountToken, disposed: globalThis.__disposedCount || 0 }));
        assertCond(seq.every(s => s.matchesStatic) && state.disposed === 0 && state.mount === mount0 && h.errors.length === 0,
          "locale switch failed glyph match or remounted composition", { seq, state, mount0, errors: h.errors });
        return { expectedHashes, seq, mountTokenUnchanged: true, disposed: state.disposed, errors: h.errors };
      } finally {
        await h.close();
      }
    });

    await runCase("font-family-explicit-priority", async () => {
      const hashes = {};
      for (const [tag, q] of [["default", ""], ["jp", "&fontFamily=jp"], ["kr", "&fontFamily=kr"]]) {
        const h = await openHarness(harnessSrv, `?scene=cjk&locale=zh-CN${q}`);
        try {
          await h.page.waitForTimeout(600);
          hashes[tag] = (await measureLabel(h.page, "cjk-row-4")).hash;
        } finally {
          await h.close();
        }
      }
      assertCond(new Set(Object.values(hashes)).size === 3, "fontFamily override did not change default glyph forms", hashes);
      return { hashes, allThreeDistinct: true };
    });

    await runCase("emoji-unified-default-and-override", async () => {
      const out = {};
      for (const [tag, q] of [["default", "?scene=emoji"], ["partial", "?scene=emoji&emojiFont=partial"], ["latin", "?scene=emoji&emojiFont=latin"]]) {
        const h = await openHarness(harnessSrv, q);
        try {
          await h.page.waitForTimeout(1200);
          const rows = [];
          for (let i = 0; i < 9; i++) rows.push(await measureLabel(h.page, `emoji-row-${i}`));
          const grinBtn = await measurePickerGrin(h.page);
          const emojiPackReqs = h.packAll.filter(f => f === "emoji.woff2").length;
          const st = await h.page.evaluate(() => globalThis.__fontStatus);
          out[tag] = {
            rowSat: rows.map(r => r.sat),
            rowSat25: rows.map(r => r.sat25),
            grinPickerSat: grinBtn.sat,
            grinPickerInk: grinBtn.ink,
            emojiCatalogPackRequests: emojiPackReqs,
            loadedEmoji: st.loaded.filter(x => x.includes("emoji")),
          };
          assertCond(emojiPackReqs === 0, "emoji override leaked a request to fonts/emoji.woff2", out[tag]);
          assertCond(h.errors.length === 0 && h.crossOrigin.length === 0, "errors in emoji scene", h.errors);
        } finally {
          await h.close();
        }
      }
      const d = out.default;
      assertCond(d.rowSat[0] > 500 && d.rowSat[1] > 500 && d.rowSat[2] > 500 && d.rowSat[3] > 50 && d.rowSat[5] > 200,
        "default color emoji not rendered in color", d.rowSat);
      assertCond(d.grinPickerSat > 50, "picker grin button not color by default", d.grinPickerSat);

      const p = out.partial;
      assertCond(p.rowSat[0] === d.rowSat[0] && p.grinPickerSat === d.grinPickerSat && p.grinPickerInk === d.grinPickerInk,
        "covered emoji U+1F600 differed between text and picker", { default: d, partial: p });
      assertCond(p.rowSat[1] === 0 && p.rowSat[2] === 0 && p.rowSat[3] === 0 && p.rowSat[5] === 0,
        "non-covered emoji silently fell back to bundled color emoji", p.rowSat);
      assertCond(p.loadedEmoji.includes("custom-emoji") && !p.loadedEmoji.includes("bundled-emoji"), "bundled emoji still active under override", p.loadedEmoji);

      const l = out.latin;
      assertCond(l.rowSat.every(s => s === 0) && l.grinPickerSat === 0, "non-color emoji override still produced color pixels", l);
      return out;
    });

    await runCase("scripts-14-dynamic-packs-and-extra-priority", async () => {
      const scriptCases = [
        ["arabic", "مرحبا بالعالم"], ["hebrew", "שלום עולם"], ["devanagari", "नमस्ते दुनिया"],
        ["bengali", "স্বাগতম"], ["tamil", "வணக்கம்"], ["telugu", "నమస్కారం"], ["kannada", "ನಮಸ್ಕಾರ"],
        ["malayalam", "നമസ്കാരം"], ["thai", "สวัสดีชาวโลก"], ["lao", "ສະບາຍດີ"], ["myanmar", "မင်္ဂလာပါ"],
        ["khmer", "សួស្ដី"], ["georgian", "გამარჯობა"], ["armenian", "Բարև ձեզ"],
      ];
      const details = [];
      for (const [id, sample] of scriptCases) {
        const h = await openHarness(harnessSrv, `?scene=scripts&noBundled=1&initial=${encodeURIComponent(sample)}`);
        try {
          await h.page.waitForFunction(pid => globalThis.__fontStatus?.loaded?.includes(pid), id, { timeout: 10000 });
          await h.page.waitForTimeout(400);
          const st = await h.page.evaluate(() => globalThis.__fontStatus);
          const m = await measureLabel(h.page, "scripts-preview");
          const text = await h.page.evaluate(() => globalThis.__harnessText);
          const disp = await h.page.evaluate(() => globalThis.__disposedCount || 0);
          assertCond(st.loaded.includes(id) && st.failed.length === 0 && m.ink > 80 && text.includes(sample) && disp === 0 && h.crossOrigin.length === 0 && h.errors.length === 0,
            "script pack failed for " + id, { st, ink: m.ink, text, disp, crossOrigin: h.crossOrigin, errors: h.errors });
          details.push({ id, ink: m.ink, loaded: st.loaded.includes(id), crossOrigin: h.crossOrigin.length });
        } finally {
          await h.close();
        }
      }
      // Greek and Cyrillic live inside the latin pack; zero extra pack downloads.
      {
        const h = await openHarness(harnessSrv, `?scene=status&noBundled=1&initial=${encodeURIComponent("ελληνικά Привет мир")}`);
        try {
          await h.page.waitForFunction(() => globalThis.__fontStatus?.ready, null, { timeout: 10000 });
          await h.page.waitForTimeout(800);
          const st = await h.page.evaluate(() => globalThis.__fontStatus);
          const m = await measureLabel(h.page, "status-preview");
          assertCond(m.ink > 200 && st.failed.length === 0 && h.packOk.length === 5 && h.crossOrigin.length === 0,
            "Greek/Cyrillic should render from initial latin pack without extra downloads", { loaded: st.loaded, packOk: h.packOk, ink: m.ink });
          details.push({ id: "greek-cyrillic-in-latin", ink: m.ink, packRequests: h.packOk.length });
        } finally {
          await h.close();
        }
      }
      // Tibetan, Mende Kikakui, Yezidi packs (Serif Tibetan/Yezidi source renamed to KtPane Sans).
      const extraPacks = [
        ["tibetan", "བཀྲ་ཤིས་བདེ་ལེགས།"],
        ["mendekikakui", String.fromCodePoint(0x1E800, 0x1E801, 0x1E802)],
        ["yezidi", String.fromCodePoint(0x10E80, 0x10E81, 0x10E82)],
      ];
      for (const [id, sample] of extraPacks) {
        const h = await openHarness(harnessSrv, `?scene=status&noBundled=1&initial=${encodeURIComponent(sample)}`);
        try {
          await h.page.waitForFunction(pid => globalThis.__fontStatus?.loaded?.includes(pid), id, { timeout: 10000 });
          await h.page.waitForTimeout(800);
          const st = await h.page.evaluate(() => globalThis.__fontStatus);
          const m = await measureLabel(h.page, "status-preview");
          assertCond(st.loaded.includes(id) && st.failed.length === 0 && m.ink > 80 && h.crossOrigin.length === 0,
            "extra script pack failed: " + id, { st, ink: m.ink });
          details.push({ id, ink: m.ink });
        } finally {
          await h.close();
        }
      }
      // extraFonts preloaded Arabic: typing Arabic must not download arabic pack.
      {
        const h = await openHarness(harnessSrv, "?scene=scripts&extra=arabic&noBundled=1&initial=" + encodeURIComponent("你好"));
        try {
          await h.page.waitForFunction(() => globalThis.__fontStatus?.ready, null, { timeout: 10000 });
          const tb = h.page.getByRole("textbox").first();
          await clickCenter(h.page, tb);
          await h.page.keyboard.insertText(" مرحبا");
          await h.page.waitForTimeout(1200);
          const arabicReqs = h.packAll.filter(f => f === "noto-sans-arabic.woff2").length;
          const st = await h.page.evaluate(() => globalThis.__fontStatus);
          const m = await measureLabel(h.page, "scripts-preview");
          assertCond(arabicReqs === 0 && m.ink > 200 && st.failed.length === 0, "extraFonts did not cover Arabic without pack download", { arabicReqs, ink: m.ink, st });
          details.push({ id: "extraFonts-arabic-zero-pack-request", arabicReqs, ink: m.ink });
        } finally {
          await h.close();
        }
      }
      // Pure catalog packs without bundled composeResources copies.
      {
        const h = await openHarness(harnessSrv, `?scene=scripts&noBundled=1&initial=${encodeURIComponent("中文 Latin 😀 ✓ कि")}`);
        try {
          await h.page.waitForFunction(() => globalThis.__fontStatus?.ready, null, { timeout: 10000 });
          await h.page.waitForTimeout(1200);
          const st = await h.page.evaluate(() => globalThis.__fontStatus);
          const m = await measureLabel(h.page, "scripts-preview");
          assertCond(st.failed.length === 0 && m.ink > 300 && m.sat > 100 && h.crossOrigin.length === 0,
            "noBundled catalog-only mode failed", { loaded: st.loaded, ink: m.ink, sat: m.sat });
          details.push({ id: "noBundled-catalog-only", loaded: st.loaded, ink: m.ink, sat: m.sat });
        } finally {
          await h.close();
        }
      }
      return { count: details.length, details };
    });

    await runCase("scripts-keyboard-and-button-interaction", async () => {
      const initial = "مرحبا";
      const h = await openHarness(harnessSrv, `?scene=scripts&noBundled=1&initial=${encodeURIComponent(initial)}`);
      try {
        await h.page.waitForFunction(() => globalThis.__fontStatus?.loaded?.includes("arabic"), null, { timeout: 10000 });
        await clickCenter(h.page, h.page.getByRole("textbox").first());
        await h.page.keyboard.press("End");
        await h.page.keyboard.insertText(" নমস্কার");
        await h.page.waitForTimeout(800);
        await clickCenter(h.page, h.page.getByRole("button", { name: "Add batch two", exact: true }).first());
        await h.page.waitForTimeout(1500);
        const text = await h.page.evaluate(() => globalThis.__harnessText);
        const st = await h.page.evaluate(() => globalThis.__fontStatus);
        const m = await measureLabel(h.page, "scripts-preview");
        const disp = await h.page.evaluate(() => globalThis.__disposedCount || 0);
        assertCond(text.includes("مرحبا") && text.includes("নমস্কার") && text.includes("ελληνικά") &&
          st.loaded.includes("bengali") && st.loaded.includes("arabic") && st.failed.length === 0 && m.ink > 300 && disp === 0 && h.errors.length === 0,
          "keyboard/button flow failed", { text, loaded: st.loaded, ink: m.ink, disp, errors: h.errors });
        return { text, loaded: st.loaded, ink: m.ink, disposed: disp };
      } finally {
        await h.close();
      }
    });

    await runCase("status-pua-and-arabic-500-retry-recovery", async () => {
      const pua = await openHarness(harnessSrv, `?scene=status&initial=${encodeURIComponent("test " + String.fromCharCode(0xE000))}`);
      let puaInfo;
      try {
        await pua.page.waitForFunction(() => (globalThis.__fontStatus?.unsupported || []).includes(57344), null, { timeout: 10000 });
        await pua.page.waitForTimeout(500);
        const beforeCount = pua.packAll.length;
        await pua.page.waitForTimeout(4500);
        const afterCount = pua.packAll.length;
        assertCond(afterCount === beforeCount, "PUA unsupported codepoint caused repeated pack downloads", { beforeCount, afterCount });
        puaInfo = { unsupported: [57344], packRequestsBefore: beforeCount, packRequestsAfter: afterCount };
      } finally {
        await pua.close();
      }

      let failArabic = true, arabicHits = 0;
      const h = await openHarness(harnessSrv, `?scene=status&initial=${encodeURIComponent("مرحبا بالعالم")}`, {
        route: async ctx => {
          await ctx.route("**/fonts/noto-sans-arabic.woff2", route => {
            arabicHits++;
            if (failArabic) return route.fulfill({ status: 500, body: "injected failure" });
            return route.continue();
          });
        },
      });
      try {
        await h.page.waitForFunction(() => (globalThis.__fontStatus?.failed || []).includes("arabic"), null, { timeout: 15000 });
        await h.page.waitForTimeout(1500);
        const countAfterFail = arabicHits;
        await h.page.waitForTimeout(5000);
        const countLater = arabicHits;
        const textBefore = await h.page.evaluate(() => globalThis.__harnessText);
        const beforeM = await measureLabel(h.page, "status-preview");
        failArabic = false;
        await clickCenter(h.page, h.page.getByRole("button", { name: "Retry fonts", exact: true }).first());
        await h.page.waitForFunction(() => globalThis.__fontStatus?.loaded?.includes("arabic") && globalThis.__fontStatus?.failed?.length === 0, null, { timeout: 15000 });
        await h.page.waitForTimeout(1200);
        const stAfter = await h.page.evaluate(() => globalThis.__fontStatus);
        const afterM = await measureLabel(h.page, "status-preview");
        const textAfter = await h.page.evaluate(() => globalThis.__harnessText);
        const unhandled = await h.page.evaluate(() => globalThis.__unhandledRejections);
        assertCond(countAfterFail === 3 && countLater === 3 && textBefore === "مرحبا بالعالم" && textAfter === textBefore &&
          stAfter.failed.length === 0 && afterM.hash !== beforeM.hash && afterM.ink > beforeM.ink && unhandled.length === 0,
          "500 convergence or manual retry recovery failed",
          { countAfterFail, countLater, before: beforeM.ink, after: afterM.ink, unhandled });
        return { pua: puaInfo, arabic500: { attempts: countAfterFail, afterWait: countLater, beforeInk: beforeM.ink, afterInk: afterM.ink, textPreserved: true, failedCleared: true } };
      } finally {
        await h.close();
      }
    });

    await runCase("sysbytes-real-host-font-bytes-as-font", async () => {
      const h = await openHarness(harnessSrv, "?scene=sysbytes&need=sys");
      try {
        const rows = [];
        for (let i = 0; i < 4; i++) rows.push(await measureLabel(h.page, `sys-row-${i}`));
        assertCond(rows[0].ink > 100 && rows[1].ink > rows[0].ink * 1.3 && rows[2].hash !== rows[3].hash && h.errors.length === 0,
          "host font bytes weight/CJK rendering mismatch", rows.map(r => ({ ink: r.ink, hash: r.hash })));
        return { ink: rows.map(r => r.ink), hashes: rows.map(r => r.hash) };
      } finally {
        await h.close();
      }
    });

    const uiPath = args["ui-font"], cjkPath = args["cjk-font"];
    if (uiPath && cjkPath && fs.existsSync(uiPath) && fs.existsSync(cjkPath)) {
      const uiB64 = fs.readFileSync(uiPath).toString("base64");
      const cjkB64 = fs.readFileSync(cjkPath).toString("base64");
      const mk = (q, arg) => openHarness(harnessSrv, q, { initScript: mockIpcInit, initArg: { uiB64, cjkB64, ...arg } });

      await runCase("simulated-tauri-ipc-default-loads-system-fonts", async () => {
        const h = await mk(`?scene=status&initial=${encodeURIComponent("中文系统字体测试")}`, { deny: false });
        try {
          await h.page.waitForFunction(() => globalThis.__fontStatus?.systemLoaded === true && globalThis.__fontStatus?.ready, null, { timeout: 15000 });
          await h.page.waitForTimeout(800);
          const st = await h.page.evaluate(() => globalThis.__fontStatus);
          const calls = [...new Set(await h.page.evaluate(() => globalThis.__tauriInvokeCalls.map(c => c.cmd)))];
          const m = await measureLabel(h.page, "status-preview");
          assertCond(st.loaded.includes("system-ui") && st.loaded.includes("system-cjk") &&
            calls.includes("ktpane_font_system_manifest") && calls.includes("ktpane_font_system_face") && m.ink > 200,
            "system fonts not loaded via simulated IPC", { st, calls, ink: m.ink });
          return { bridge: "simulated-tauri-ipc", systemLoaded: st.systemLoaded, loaded: st.loaded, commands: calls, ink: m.ink };
        } finally {
          await h.close();
        }
      });

      await runCase("simulated-tauri-ipc-bundled-mode-zero-invoke", async () => {
        const h = await mk(`?scene=status&mode=bundled&initial=${encodeURIComponent("中文测试")}`, { deny: false });
        try {
          await h.page.waitForFunction(() => globalThis.__fontStatus?.ready === true, null, { timeout: 15000 });
          await h.page.waitForTimeout(500);
          const st = await h.page.evaluate(() => globalThis.__fontStatus);
          const calls = await h.page.evaluate(() => globalThis.__tauriInvokeCalls.length);
          assertCond(st.systemLoaded === false && calls === 0, "Bundled mode called host IPC", { st, calls });
          return { bridge: "simulated-tauri-ipc", invokeCalls: calls, systemLoaded: st.systemLoaded };
        } finally {
          await h.close();
        }
      });

      await runCase("simulated-tauri-ipc-acl-denied-bundled-fallback", async () => {
        const h = await mk(`?scene=status&initial=${encodeURIComponent("中文兜底测试")}`, { deny: true });
        try {
          await h.page.waitForFunction(() => globalThis.__fontStatus?.ready === true, null, { timeout: 15000 });
          await h.page.waitForTimeout(800);
          const st = await h.page.evaluate(() => globalThis.__fontStatus);
          const m = await measureLabel(h.page, "status-preview");
          assertCond(st.systemLoaded === false && m.ink > 200 && st.failed.length === 0, "ACL denial fallback failed", { st, ink: m.ink });
          return { bridge: "simulated-tauri-ipc", systemLoaded: st.systemLoaded, loaded: st.loaded, ink: m.ink };
        } finally {
          await h.close();
        }
      });
    } else {
      const reason = "pass --ui-font and --cjk-font (sfnt/otf host font samples) for simulated IPC checks; note these are not a real desktop process";
      record("simulated-tauri-ipc-default-loads-system-fonts", "SKIP", { reason });
      record("simulated-tauri-ipc-bundled-mode-zero-invoke", "SKIP", { reason });
      record("simulated-tauri-ipc-acl-denied-bundled-fallback", "SKIP", { reason });
    }
  } else {
    for (const n of [
      "cjk-four-locales-and-global-locale-match", "cjk-mixed-spans-single-line", "cjk-locale-switch-no-remount",
      "font-family-explicit-priority", "emoji-unified-default-and-override", "scripts-14-dynamic-packs-and-extra-priority",
      "scripts-keyboard-and-button-interaction", "status-pua-and-arabic-500-retry-recovery", "sysbytes-real-host-font-bytes-as-font",
    ]) record(n, "SKIP", { reason: "pass --harness" });
  }
} finally {
  await browser.close();
  for (const s of servers) await s.close();
}

const summary = { pass: passed, fail: failed, skip: skipped, total: results.length, results };
if (args.out) fs.writeFileSync(path.resolve(args.out), JSON.stringify(summary, null, 2) + "\n");
console.log(`SUMMARY pass=${passed} fail=${failed} skip=${skipped} total=${results.length}`);
process.exit(failed > 0 ? 1 : 0);
