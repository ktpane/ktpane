// G8-01 (PaneCodeBlock & writePaneClipboard real browser clipboard, 2500ms reset, per-instance isolation, denied & sync-throw recovery, zero IPC).
import assert from "node:assert/strict";
import {createRequire} from "node:module";
const {chromium} = createRequire(import.meta.url)("playwright");
const url = new URL(process.argv[2]);
assert.match(url.origin, /^http:\/\/127\.0\.0\.1:\d+$/);

const CODE_A1 = "val alpha = 1 // instance-A";
const CODE_A2 = "val alpha = 2 // instance-A-v2";
const CODE_B = "SELECT 42 AS answer -- instance-B";
const CODE_C = "echo custom-copy-instance-C";

const browser = await chromium.launch();
const hits = {};
try {
  const wireLocal = async page => {
    page.setDefaultTimeout(8000);
    await page.route("**/*", r => {
      const u = new URL(r.request().url());
      if (u.origin === url.origin) return r.continue();
      return r.abort();
    });
    await page.routeWebSocket("ws://**/*", ws => ws.close());
  };
  const makeHelpers = page => {
    const snap = () => page.locator("body").ariaSnapshot();
    const countBtn = name => page.getByRole("button", {name, exact: true}).count();
    const hasText = async t => (await page.getByText(t, {exact: true}).count()) > 0;
    const until = async (re, label, tries = 160) => {
      for (let i = 0; i < tries; i++) {
        const s = await snap();
        if (re.test(s)) return s;
        await page.waitForTimeout(50);
      }
      throw Error("until failed " + label + " " + re + "\nlast: " + (await snap()).slice(0, 1200));
    };
    const untilCond = async (fn, label, tries = 160) => {
      for (let i = 0; i < tries; i++) {
        if (await fn()) return true;
        await page.waitForTimeout(50);
      }
      throw Error("untilCond failed " + label);
    };
    const untilBtnCount = async (name, n, label, tries = 160) => {
      for (let i = 0; i < tries; i++) {
        if ((await countBtn(name)) === n) return;
        await page.waitForTimeout(50);
      }
      throw Error(`untilBtnCount failed ${label}: "${name}" expected ${n}, got ${await countBtn(name)}`);
    };
    const untilText = async (t, present, label, tries = 160) => {
      for (let i = 0; i < tries; i++) {
        if ((await hasText(t)) === present) return;
        await page.waitForTimeout(50);
      }
      throw Error(`untilText failed ${label}: "${t}" expected present=${present}`);
    };
    const clickBtn = async (name, nth = 0) => {
      const loc = page.getByRole("button", {name, exact: true}).nth(nth);
      let b = null;
      await untilCond(async () => { b = await loc.boundingBox(); return !!(b && b.width > 0); }, "box " + name);
      await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2);
      await page.waitForTimeout(50);
      await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2, {delay: 30});
      await page.waitForTimeout(80);
    };
    return {snap, countBtn, hasText, until, untilCond, untilBtnCount, untilText, clickBtn};
  };

  // --- 1. Granted clipboard: real readText verification, multi-instance isolation, 2.5s auto reset, code-change reset, disabled empty ---
  const ctx1 = await browser.newContext({viewport: {width: 1280, height: 900}, permissions: ["clipboard-read", "clipboard-write"]});
  const page = await ctx1.newPage();
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await wireLocal(page);
  await page.goto(url.href);
  await page.waitForFunction(() => window.ktpaneReady === true, null, {timeout: 20000});
  const h = makeHelpers(page);

  await h.untilBtnCount("复制代码", 2, "two default-label code blocks mounted");
  await h.untilBtnCount("复制片段C", 1, "custom-label code block mounted");
  await h.untilCond(async () => page.getByRole("button", {name: "复制空代码", exact: true}).isDisabled(), "empty code button disabled");
  hits.codeBlockInitialLabelsAndDisabledEmpty = 1;

  // Copy instance A -> only A flips to 已复制, B keeps 复制代码, clipboard content exact.
  await h.clickBtn("复制代码", 0);
  await h.untilBtnCount("已复制", 1, "instance A switches to 已复制");
  assert.equal(await h.countBtn("复制代码"), 1, "instance B still shows 复制代码 while A shows 已复制");
  assert.equal(await h.countBtn("片段C已复制"), 0, "custom instance C unaffected");
  const clipA = await page.evaluate(() => navigator.clipboard.readText());
  assert.equal(clipA, CODE_A1, "clipboard readText equals instance A code");
  hits.codeBlockCopyRealClipboardInstanceA = 1;

  // Overlapping copy on custom instance C while A still in 2.5s window.
  await h.clickBtn("复制片段C");
  await h.untilBtnCount("片段C已复制", 1, "custom instance switches to custom copiedLabel");
  await h.untilBtnCount("已复制", 1, "instance A custom/default copied state independent");
  assert.equal(await h.countBtn("已复制"), 1, "default copied count stays 1");
  const clipC = await page.evaluate(() => navigator.clipboard.readText());
  assert.equal(clipC, CODE_C, "clipboard readText equals instance C code");
  hits.codeBlockCustomLabelsAndOverlap = 1;

  // Both auto-reset to their respective copyLabels after 2500ms (LaunchedEffect(result)).
  await h.untilBtnCount("复制代码", 2, "both default instances auto-reset after 2500ms", 120);
  await h.untilBtnCount("复制片段C", 1, "custom instance auto-reset after 2500ms", 120);
  assert.equal(await h.countBtn("片段C已复制"), 0, "custom copiedLabel cleared after reset");
  hits.codeBlockSuccessAutoReset2500ms = 1;

  // Copy A again, then edit A code -> result resets immediately via remember(code); copy updated code works.
  await h.clickBtn("复制代码", 0);
  await h.untilBtnCount("已复制", 1, "instance A copied again before edit");
  await h.clickBtn("修改代码A");
  await h.untilBtnCount("已复制", 0, "changing code resets copied state immediately");
  await h.untilBtnCount("复制代码", 2, "both buttons back to copyLabel after code change");
  await h.untilText(CODE_A2, true, "updated code A2 visible on canvas/ARIA");
  await h.clickBtn("复制代码", 0);
  await h.untilBtnCount("已复制", 1, "copied updated code A2");
  assert.equal(await page.evaluate(() => navigator.clipboard.readText()), CODE_A2, "clipboard matches updated code A2");
  await h.clickBtn("还原代码A");
  await h.untilBtnCount("复制代码", 2, "restoring code resets copied state again");
  hits.codeBlockRememberCodeResetOnChange = 1;

  // Disabled empty code button ignores physical clicks; positive flush via block B copy proves clipboard never received "".
  {
    const b = await page.getByRole("button", {name: "复制空代码", exact: true}).boundingBox();
    await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2);
    await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2, {delay: 30});
    await page.waitForTimeout(300);
    assert.equal(await h.countBtn("空代码已复制"), 0, "disabled empty button never switches label");
    await h.clickBtn("复制代码", 1); // instance B copy flushes FIFO
    await h.untilBtnCount("已复制", 1, "block B copied after empty-button click attempt");
    assert.equal(await page.evaluate(() => navigator.clipboard.readText()), CODE_B, "clipboard got block B (empty click never overwrote)");
  }
  hits.codeBlockDisabledEmptyNoWrite = 1;

  // Direct public writePaneClipboard call reports done(true).
  await h.clickBtn("直接写剪贴板");
  await h.until(/direct=true/, "direct writePaneClipboard reports true");
  assert.equal(await page.evaluate(() => navigator.clipboard.readText()), "direct-write-payload-✓", "direct write payload in clipboard");
  hits.writePaneClipboardDirectSuccess = 1;
  assert.deepEqual(errors, [], "granted context page errors");
  await ctx1.close();

  // --- 2. Denied clipboard (async reject): failure notice, button keeps copyLabel, manual text selectable, auto-reset & code-change reset, zero IPC/perm ---
  const makeDenyCtx = async (mode) => {
    const c = await browser.newContext({viewport: {width: 1280, height: 900}});
    await c.addInitScript(m => {
      window.__tauriCalls = 0;
      window.__permCalls = 0;
      window.__TAURI_INTERNALS__ = {
        invoke: (...args) => { window.__tauriCalls++; return Promise.reject(new Error("ipc-blocked")); }
      };
      if (navigator.permissions && navigator.permissions.query) {
        const origQ = navigator.permissions.query.bind(navigator.permissions);
        navigator.permissions.query = desc => { window.__permCalls++; return origQ(desc); };
      }
      const badWrite = m === "sync"
        ? () => { throw new Error("sync-throw"); }
        : () => Promise.reject(new Error("clipboard-denied"));
      try { Object.defineProperty(navigator.clipboard, "writeText", {value: badWrite, configurable: true}); } catch (_) {}
      window.addEventListener("DOMContentLoaded", () => {
        try { Object.defineProperty(navigator.clipboard, "writeText", {value: badWrite, configurable: true}); } catch (_) {}
      });
    }, mode);
    const p = await c.newPage();
    const errs = [];
    p.on("pageerror", e => errs.push(e.message));
    await wireLocal(p);
    await p.goto(url.href);
    await p.waitForFunction(() => window.ktpaneReady === true, null, {timeout: 20000});
    const modeRef = mode;
    await p.evaluate(m => {
      const bad = m === "sync" ? (() => { throw new Error("sync-throw"); }) : (() => Promise.reject(new Error("clipboard-denied")));
      try { navigator.clipboard.writeText = bad; } catch (_) {}
    }, modeRef);
    return {ctx: c, page: p, errs, h: makeHelpers(p)};
  };

  const d1 = await makeDenyCtx("reject");
  await d1.h.untilBtnCount("复制代码", 2, "deny ctx mounted");
  await d1.h.clickBtn("复制代码", 0);
  await d1.h.untilText("请选中代码后手动复制", true, "denied copy shows default failedLabel");
  assert.equal(await d1.h.countBtn("已复制"), 0, "denied copy never shows 已复制");
  assert.equal(await d1.h.countBtn("复制代码"), 2, "both buttons keep copyLabel on failure");
  assert.equal(await d1.page.getByText("请选中代码后手动复制", {exact: true}).count(), 1, "failure notice only on clicked instance A");
  assert.ok(await d1.h.hasText(CODE_A1), "source code A remains visible/selectable for manual copy");
  assert.ok(await d1.h.hasText(CODE_B), "source code B remains visible");
  hits.denyFailureNoticeAndCodeRetained = 1;

  // Custom failedLabel on instance C coexists with A's default failure notice.
  await d1.h.clickBtn("复制片段C");
  await d1.h.untilText("片段C请手动选择复制", true, "custom failedLabel shown for instance C");
  assert.equal(await d1.h.countBtn("复制片段C"), 1, "instance C keeps custom copyLabel on failure");
  assert.ok(await d1.h.hasText("请选中代码后手动复制"), "A default failure notice still present alongside C");
  hits.denyCustomFailedLabelCoexist = 1;

  // Both failure notices auto-reset to null after 2500ms (LaunchedEffect(result) treats false != null).
  await d1.h.untilText("片段C请手动选择复制", false, "custom failure notice auto-resets after 2500ms", 120);
  await d1.h.untilText("请选中代码后手动复制", false, "default failure notice auto-resets after 2500ms", 120);
  hits.denyFailureAutoReset2500ms = 1;

  // Re-trigger failure on A then change code -> remember(code) clears failure promptly without waiting 2.5s.
  await d1.h.clickBtn("复制代码", 0);
  await d1.h.untilText("请选中代码后手动复制", true, "A failure shown again before code change");
  const t0 = Date.now();
  await d1.h.clickBtn("修改代码A");
  await d1.h.untilText("请选中代码后手动复制", false, "code change clears failure via remember(code)", 40);
  const clearMs = Date.now() - t0;
  assert.ok(clearMs < 2000, `failure cleared by code change (${clearMs}ms), not 2500ms timer`);
  hits.denyFailureResetByCodeChangeMs = clearMs;

  // Direct writePaneClipboard rejection calls done(false).
  await d1.h.clickBtn("直接写剪贴板");
  await d1.h.until(/direct=false/, "direct writePaneClipboard reports false on rejection");
  const probesD1 = await d1.page.evaluate(() => ({tauri: window.__tauriCalls, perm: window.__permCalls}));
  assert.deepEqual(probesD1, {tauri: 0, perm: 0}, "writePaneClipboard touches neither host IPC nor permissions.query");
  assert.deepEqual(d1.errs, [], "deny context page errors");
  hits.denyDirectDoneFalseAndZeroIpc = 1;
  await d1.ctx.close();

  // --- 3. Synchronous throw from writeText also caught -> done(false) path ---
  const d2 = await makeDenyCtx("sync");
  await d2.h.clickBtn("复制片段C");
  await d2.h.untilText("片段C请手动选择复制", true, "synchronous writeText throw caught and reports failure");
  assert.equal(await d2.h.countBtn("已复制"), 0, "sync throw never reports copied");
  await d2.h.clickBtn("直接写剪贴板");
  await d2.h.until(/direct=false/, "direct writePaneClipboard reports false on synchronous throw");
  const probesD2 = await d2.page.evaluate(() => ({tauri: window.__tauriCalls, perm: window.__permCalls}));
  assert.deepEqual(probesD2, {tauri: 0, perm: 0}, "sync-throw path also zero IPC and zero permissions.query");
  assert.deepEqual(d2.errs, [], "sync-throw context has zero uncaught page errors (caught by writePaneClipboard try/catch)");
  hits.syncThrowCaughtDoneFalseZeroIpc = 1;
  await d2.ctx.close();

  console.log("PASS clipboard-use " + JSON.stringify(hits));
} finally {
  await browser.close();
}
