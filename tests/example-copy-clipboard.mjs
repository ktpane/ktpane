// G8-01: ExamplePage public writePaneClipboard on a real Showcase build over loopback HTTP.
// Usage: node tests/example-copy-clipboard.mjs http://127.0.0.1:<port>/
import assert from "node:assert/strict";
import {readFile} from "node:fs/promises";
import {createRequire} from "node:module";

const {chromium} = createRequire(import.meta.url)("playwright");
const base = new URL(process.argv[2]);
assert.match(base.href, /^http:\/\/127\.0\.0\.1:\d+\/$/, "Pass a local Showcase root URL ending with /");

// Same parsing rule as templates/showcase/webApp/src/ExamplePage.kt loadSample.
async function expectedFull(name, group) {
  const raw = await readFile(new URL(`../templates/showcase/webApp/src/${group}Examples.kt`, import.meta.url), "utf8");
  const file = raw.replaceAll("\r\n", "\n");
  const imports = file.split("\n").filter(l => l.startsWith("import ")).join("\n");
  const blocks = file.split("\n@Composable\n").slice(1).map(b => b.slice(0, b.indexOf("\n}") + 2));
  const example = blocks.filter(b => b.startsWith(`fun ${name}Example(`));
  assert.equal(example.length, 1, "single top-level example for " + name);
  const helpers = blocks.filter(b => b.startsWith("private fun "));
  const parts = [example[0]];
  while (true) {
    const idx = helpers.findIndex(h => parts.some(p => p.includes(h.slice("private fun ".length).split("(")[0] + "(")));
    if (idx < 0) break;
    parts.push(helpers.splice(idx, 1)[0]);
  }
  const body = parts.map(p => "@Composable\n" + p).join("\n\n");
  return `${imports}\n\n${body}`;
}

const buttonFull = await expectedFull("PaneButton", "Basic");
const textFull = await expectedFull("PaneText", "Basic");
const firstImport = buttonFull.split("\n").find(l => l.startsWith("import "));
const browser = await chromium.launch();
const hits = {};

async function wire(page, errors) {
  page.setDefaultTimeout(9000);
  page.on("pageerror", e => errors.push(String(e.message)));
  await page.route("**/*", r => {
    try {
      if (new URL(r.request().url()).origin === base.origin || r.request().url().startsWith("data:") || r.request().url().startsWith("blob:")) return r.continue();
    } catch {}
    return r.abort();
  });
  await page.routeWebSocket("**/*", ws => { try { ws.close(); } catch {} });
}

const tree = page => page.locator("body").ariaSnapshot();
const countBtn = (page, name) => page.getByRole("button", {name, exact: true}).count();
async function until(page, fn, label, ms = 7000) {
  const end = Date.now() + ms;
  while (Date.now() < end) {
    if (await fn()) return;
    await page.waitForTimeout(60);
  }
  throw Error("until failed: " + label + "\n" + (await tree(page)).slice(0, 1800));
}
async function clickBtn(page, name, exact = true) {
  const loc = page.getByRole("button", {name, exact}).first();
  await loc.waitFor({state: "attached", timeout: 8000});
  const b = await loc.boundingBox();
  assert.ok(b && b.width > 0, "button box " + name);
  await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2, {delay: 45});
}
async function openButtonDetail(page) {
  await page.goto(base.href);
  await page.waitForFunction(() => window.ktpaneReady === true, null, {timeout: 30000});
  const tab = page.getByRole("tab", {name: "组件目录", exact: true}).first();
  await tab.waitFor({state: "attached", timeout: 10000});
  if ((await tab.getAttribute("aria-selected")) !== "true") {
    const tb = await tab.boundingBox();
    assert.ok(tb && tb.width > 0, "组件目录 tab box");
    await page.mouse.click(tb.x + tb.width / 2, tb.y + tb.height / 2, {delay: 45});
  }
  const row = page.getByRole("button", {name: /^PaneButton /}).first();
  await row.waitFor({state: "attached", timeout: 10000});
  const rb = await row.boundingBox();
  assert.ok(rb && rb.width > 0, "PaneButton row box");
  await page.mouse.click(rb.x + rb.width / 2, rb.y + rb.height / 2, {delay: 45});
  await page.getByRole("button", {name: "复制代码", exact: true}).first().waitFor({state: "attached", timeout: 10000});
}

try {
  // 1. Granted clipboard: real readText, imports toggle does not alter payload, 2.5s reset, key(item) switch reset, EN labels.
  {
    const ctx = await browser.newContext({viewport: {width: 1360, height: 960}, permissions: ["clipboard-read", "clipboard-write"]});
    await ctx.addInitScript(() => {
      window.__permQueries = 0;
      window.__tauriCalls = 0;
      if (navigator.permissions?.query) {
        const orig = navigator.permissions.query.bind(navigator.permissions);
        navigator.permissions.query = d => { window.__permQueries++; return orig(d); };
      }
      const wrapTauri = () => {
        if (window.__TAURI_INTERNALS__ && !window.__TAURI_INTERNALS__.__wrapped) {
          const inv = window.__TAURI_INTERNALS__.invoke;
          if (typeof inv === "function") {
            window.__TAURI_INTERNALS__.invoke = (...a) => { window.__tauriCalls++; return inv.apply(window.__TAURI_INTERNALS__, a); };
          }
          try { Object.defineProperty(window.__TAURI_INTERNALS__, "__wrapped", {value: true}); } catch {}
        }
      };
      wrapTauri();
      document.addEventListener("DOMContentLoaded", wrapTauri);
    });
    const page = await ctx.newPage();
    const errors = [];
    await wire(page, errors);
    await openButtonDetail(page);

    assert.ok(!(await tree(page)).includes(firstImport), "imports hidden initially in ExamplePage");
    const t0 = Date.now();
    await clickBtn(page, "复制代码");
    await until(page, async () => (await countBtn(page, "已复制")) === 1, "button switches to 已复制 after real write");
    const clip1 = await page.evaluate(() => navigator.clipboard.readText());
    assert.equal(clip1, buttonFull, "clipboard bytes equal ExamplePage sample.full");
    assert.ok(clip1.includes("import dev.ktpane.ui.*") && clip1.includes("fun PaneButtonExample(") && !clip1.includes("fun PaneTextExample(") && clip1.endsWith("\n}"));
    hits.grantedClipboardExactFullBytes = clip1.length;

    await clickBtn(page, "显示导入");
    await until(page, async () => (await tree(page)).includes(firstImport), "显示导入 reveals imports in displayed code");
    assert.equal(await countBtn(page, "已复制"), 1, "imports toggle keeps 已复制 state within window");
    const shownAt = Date.now();
    await until(page, async () => (await countBtn(page, "复制代码")) === 1 && (await countBtn(page, "已复制")) === 0, "auto-reset to 复制代码 after 2.5s", 6000);
    const lifetimeMs = Date.now() - shownAt;
    assert.ok(lifetimeMs >= 900 && lifetimeMs < 3300, "remaining lifetime consistent with 2.5s timer, got " + lifetimeMs);
    hits.successResetRemainingMs = lifetimeMs;

    // Re-copy then switch item via 下一个 -> key(item) recreates SourcePanel -> immediate state reset.
    await clickBtn(page, "复制代码");
    await until(page, async () => (await countBtn(page, "已复制")) === 1, "copied again before switching item");
    await clickBtn(page, "下一个");
    await until(page, async () => (await countBtn(page, "已复制")) === 0 && (await countBtn(page, "复制代码")) === 1, "switching item resets copied immediately via key(item)", 1200);
    assert.equal(await countBtn(page, "显示导入"), 1, "new item also resets imports toggle to hidden");
    hits.itemSwitchImmediateReset = 1;

    // English labels and still exact Chinese-code payload, then back to Chinese.
    await clickBtn(page, "EN");
    await until(page, async () => (await countBtn(page, "Copy code")) === 1, "English Copy code label");
    await clickBtn(page, "Copy code");
    await until(page, async () => (await countBtn(page, "Copied")) === 1, "English Copied label after write");
    assert.equal(await page.evaluate(() => navigator.clipboard.readText()), textFull, "English copy on next item writes that item's exact full payload");
    assert.ok(textFull.includes("fun PaneTextExample(") && !textFull.includes("fun PaneButtonExample("), "switched item payload has no stale previous example");
    await clickBtn(page, "中文");
    await until(page, async () => (await countBtn(page, "已复制")) === 1 || (await countBtn(page, "复制代码")) === 1, "back to Chinese labels");
    hits.englishLabelsAndExactPayload = 1;

    const probes = await page.evaluate(() => ({tauri: window.__tauriCalls, perm: window.__permQueries}));
    assert.deepEqual(probes, {tauri: 0, perm: 0}, "ExamplePage copy makes zero IPC and zero permissions.query calls");
    assert.deepEqual(errors, [], "granted context page errors");
    await ctx.close();
  }

  // Denied contexts: async rejection & synchronous throw both report failure, keep label, keep selectable code, reset in 2.5s, zero IPC.
  for (const mode of ["reject", "sync"]) {
    const ctx = await browser.newContext({viewport: {width: 1360, height: 960}});
    await ctx.addInitScript(m => {
      window.__permQueries = 0;
      window.__tauriCalls = 0;
      window.__TAURI_INTERNALS__ = {invoke: (...a) => { window.__tauriCalls++; return Promise.reject(new Error("ipc-should-not-be-used")); }};
      if (navigator.permissions?.query) {
        const orig = navigator.permissions.query.bind(navigator.permissions);
        navigator.permissions.query = d => { window.__permQueries++; return orig(d); };
      }
      const applyBad = () => {
        const bad = m === "sync" ? (() => { throw new Error("sync-write-failure"); }) : (() => Promise.reject(new Error("denied-write")));
        try { Object.defineProperty(navigator.clipboard, "writeText", {value: bad, configurable: true}); } catch {}
      };
      applyBad();
      document.addEventListener("DOMContentLoaded", applyBad);
    }, mode);
    const page = await ctx.newPage();
    const errors = [];
    await wire(page, errors);
    await openButtonDetail(page);

    const t0 = Date.now();
    await clickBtn(page, "复制代码");
    const failText = "剪贴板不可用，请选中下方代码复制。";
    await until(page, async () => (await tree(page)).includes(failText), mode + " failure notice shown");
    assert.equal(await countBtn(page, "已复制"), 0, mode + " never shows fake success label");
    assert.equal(await countBtn(page, "复制代码"), 1, mode + " keeps copyLabel on failure");
    assert.ok((await tree(page)).includes("fun PaneButtonExample("), mode + " keeps source code selectable for manual copy");

    if (mode === "reject") {
      await clickBtn(page, "EN");
      await until(page, async () => (await tree(page)).includes("Clipboard unavailable. Select the code to copy."), "English failure notice while still in failed state");
      assert.equal(await countBtn(page, "Copy code"), 1, "English failure keeps Copy code label");
      await clickBtn(page, "中文");
      await until(page, async () => (await countBtn(page, "复制代码")) === 1, "back to Chinese label before fresh failure measurement");
      hits.denyEnglishFailureText = 1;
    }

    // Fresh failure so timer measurement never races language switches or slow first render.
    await until(page, async () => !(await tree(page)).includes(failText), mode + " prior failure cleared before re-trigger", 6000);
    await clickBtn(page, "复制代码");
    await until(page, async () => (await tree(page)).includes(failText), mode + " re-triggered failure visible");
    const failShownAt = Date.now();
    await until(page, async () => !(await tree(page)).includes(failText), mode + " failure notice auto-clears after 2.5s", 6000);
    const failLifetimeMs = Date.now() - failShownAt;
    assert.ok(failLifetimeMs >= 1200 && failLifetimeMs < 3800, mode + " failure visible lifetime near 2.5s, got " + failLifetimeMs);
    assert.equal(await countBtn(page, "复制代码"), 1, mode + " label still 复制代码 after reset");
    const probes = await page.evaluate(() => ({tauri: window.__tauriCalls, perm: window.__permQueries}));
    assert.deepEqual(probes, {tauri: 0, perm: 0}, mode + " zero IPC and zero permissions.query");
    assert.deepEqual(errors, [], mode + " uncaught page errors (sync throw must be caught)");
    hits[mode === "reject" ? "rejectFailLifetimeMs" : "syncThrowFailLifetimeMs"] = failLifetimeMs;
    await ctx.close();
  }

  console.log("PASS example-copy-clipboard " + JSON.stringify(hits));
} finally {
  await browser.close();
}
