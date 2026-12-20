// node tests/workbench.mjs http://127.0.0.1:57841 [fonts|retention|roundtrip|edges|layout|density|feed|drafts|chat|ime|motion|performance ...]
// Uses the Playwright library in a new isolated Chromium process, no external resources.
import { createRequire } from "node:module";
import { mkdir, writeFile } from "node:fs/promises";
import { resolve } from "node:path";
import assert from "node:assert/strict";

const { chromium } = createRequire(import.meta.url)("playwright");
const base = new URL(process.argv[2]);
assert.match(base.origin, /^http:\/\/(127\.0\.0\.1|localhost):\d+$/);
const out = resolve(process.env.WORKBENCH_OUT || "target/output/playwright/workbench");
await mkdir(out, {recursive:true});
const routes = {fonts:"feed",retention:"chat",roundtrip:"feed",edges:"compose",feed:"feed",drafts:"feed",chat:"chat",ime:"form",motion:"chat",layout:"form",density:"form",performance:"chat"};
const selected = process.argv.slice(3);
const browser = await chromium.launch({
  channel: process.env.WORKBENCH_CHROME === "1" ? "chrome" : undefined,
  headless: process.env.WORKBENCH_HEADED !== "1"
});
try {
  for (const suite of selected.length ? selected : Object.keys(routes)) {
    assert(Object.hasOwn(routes, suite), "unknown suite");
    const test = (await import("./workbench-" + suite + ".mjs")).default;
    const page = await browser.newPage({viewport:{width:routes[suite]==="chat"?1280:1024,height:820}});
    const errors = [];
    page.setDefaultTimeout(10000);
    page.on("pageerror", e => errors.push(e.message));
    await page.route("**/*", route => {
      const url = new URL(route.request().url());
      if (url.origin === base.origin || ["blob:","data:"].includes(url.protocol)) return route.continue();
      errors.push("Nonlocal request " + url.origin);
      return route.abort();
    });
    await page.addInitScript(() => Object.defineProperty(navigator, "clipboard", {
      value: {async writeText(value) {window.copiedCode = value;}}
    }));
    try {
      await page.goto(base.origin + "/?page=" + routes[suite]);
      await page.waitForFunction(() => window.ktpaneReady);
      if (routes[suite] === "feed") {
        // Capture the settled first image, including the post-load fade.
        await page.waitForFunction(() => window.ktpaneFeed?.()?.media > 0);
      }
      await page.waitForTimeout(450);
      await page.screenshot({path:resolve(out,suite+"-start.png")});
      const result = await test(page, {out,cycles:Number(process.env.WORKBENCH_CYCLES || 10)});
      assert.deepEqual(errors, []);
      await page.screenshot({path:resolve(out,suite+"-end.png")});
      await writeFile(resolve(out,suite+".json"), JSON.stringify(result, null, 2)+"\n");
      console.log(suite, JSON.stringify(result).slice(0,950));
    } catch (error) {
      await page.screenshot({path:resolve(out,suite+"-failure.png")}).catch(()=>{});
      console.error(suite, error, errors);
      process.exitCode = 1;
    } finally {
      await page.context().close();
    }
  }
} finally { await browser.close(); }
