// G1-01..06 independent consumer checks using only dev.ktpane.ui public APIs.
import assert from "node:assert/strict";
import {createRequire} from "node:module";
const {chromium} = createRequire(import.meta.url)("playwright");
const url = new URL(process.argv[2]);
assert.match(url.origin, /^http:\/\/127\.0\.0\.1:\d+$/);
const browser = await chromium.launch();
const hits = {};
try {
  const page = await browser.newPage({viewport:{width:960,height:900}});
  page.setDefaultTimeout(7000);
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.route("**/*", r => new URL(r.request().url()).origin === url.origin ? r.continue() : r.abort());
  await page.routeWebSocket("ws://**/*", ws => ws.close());
  await page.goto(url.href);
  await page.waitForFunction(() => window.ktpaneReady === true, null, {timeout:20000});
  const vw = 960, vh = 900;
  const tree = () => page.locator("body").ariaSnapshot();
  const until = async (pattern, label) => {
    for (let i = 0; i < 80; i++) {
      if (pattern.test(await tree())) return;
      await page.waitForTimeout(70);
    }
    throw Error("until failed " + label + " (" + pattern + ")\n" + (await tree()).slice(0, 2200));
  };
  const boxOf = async loc => {
    for (let i = 0; i < 30; i++) {
      const b = await loc.boundingBox().catch(() => null);
      if (b && b.width > 0 && b.height > 0 && b.y >= 0 && b.y + b.height <= vh) return b;
      const dy = b ? (b.y + b.height / 2 - vh / 2) : 450;
      await page.mouse.move(vw - 3, vh / 2);
      await page.mouse.wheel(0, Math.max(-700, Math.min(700, dy)));
      await page.waitForTimeout(110);
    }
    throw Error("cannot bring into view");
  };
  const btn = (name, role = "button") => page.getByRole(role, {name, exact: typeof name === "string"}).first();
  const click = async (name, role) => {
    const b = await boxOf(btn(name, role));
    await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2, {delay: 50});
    await page.waitForTimeout(120);
  };
  const neutral = async () => { await page.mouse.move(vw - 3, 20); await page.waitForTimeout(120); };
  const num = async (label, key) => {
    const t = await tree();
    const m = t.match(new RegExp(label + " (\\d+)"));
    assert.ok(m, "missing counter " + label + " in " + t.slice(0, 1200));
    return Number(m[1]);
  };
  const keyNum = async (key) => {
    const t = await tree();
    const m = t.match(new RegExp(key + "=(\\d+)"));
    assert.ok(m, "missing key " + key + " in " + t.slice(0, 1500));
    return Number(m[1]);
  };
  const roundBox = b => [Math.round(b.x * 10) / 10, Math.round(b.y * 10) / 10, Math.round(b.width * 10) / 10, Math.round(b.height * 10) / 10];

  // 1. External MutableInteractionSource isolation across two buttons.
  const bA = await boxOf(btn("外部源甲"));
  await page.mouse.move(bA.x + bA.width / 2, bA.y + bA.height / 2);
  await until(/srcA h=1,f=0,p=0 \| srcB h=0,f=0,p=0/, "hover isolation A");
  hits.hoverIsolated = 1;
  await neutral();
  await until(/srcA h=0,f=0,p=0 \| srcB h=0,f=0,p=0/, "hover release A");
  await click("外部源甲");
  await until(/focus=btnA/);
  await until(/srcA h=\d,f=1,p=0 \| srcB h=0,f=0,p=0/, "focus on A only");
  await page.keyboard.press("Tab");
  await until(/focus=btnB/);
  await until(/srcA h=\d,f=0,p=0 \| srcB h=\d,f=1,p=0/, "tab moves focus cleanly and keeps independent hover");
  hits.focusIsolated = 1;
  assert.equal(await keyNum("clicksB"), 0, "Tab must not click B");
  assert.equal(await keyNum("clicksA"), 1);

  // Checkbox & Chip external sources stay separate.
  await neutral();
  await click("源勾选", "checkbox");
  await until(/cb=true/);
  const chipBox = await boxOf(btn("源标签", "checkbox"));
  await page.mouse.move(chipBox.x + chipBox.width / 2, chipBox.y + chipBox.height / 2);
  await until(/srcChip h=1/);
  const srcLine = (await tree()).match(/srcCb h=(\d),f=(\d),p=(\d)/);
  assert.equal(srcLine[1], "0", "checkbox hover must not leak from chip");
  await neutral();
  hits.externalSourcesSeparate = 1;

  // 2. Press cancel by moving outside, then keyboard Space/Enter each activate once.
  await click("复位按压目标");
  const p0 = await keyNum("pressClicks");
  const bp = await boxOf(btn("按压目标"));
  await page.mouse.move(bp.x + bp.width / 2, bp.y + bp.height / 2);
  await until(/srcP h=1,f=\d,p=0/, "hover settled before down");
  await page.mouse.down();
  await until(/srcP h=1,f=\d,p=1/, "pressed state on hold");
  await page.mouse.move(bp.x + bp.width + 260, bp.y + 140, {steps: 6});
  await page.waitForTimeout(220);
  await page.mouse.up();
  await page.waitForTimeout(480);
  assert.equal(await keyNum("pressClicks"), p0, "press released outside must not click");
  await until(/srcP h=\d,f=\d,p=0/, "press released state cleared");
  await click("按压目标"); // focus it and click once
  await until(new RegExp("pressClicks=" + (p0 + 1) + "\\b"), "click activates once");
  await page.waitForTimeout(160);
  await page.keyboard.press("Space");
  await until(new RegExp("pressClicks=" + (p0 + 2) + "\\b"), "Space activates once");
  await page.waitForTimeout(160);
  await page.keyboard.press("Enter");
  await until(new RegExp("pressClicks=" + (p0 + 3) + "\\b"), "Enter activates once");
  hits.pressCancelAndKeys = 1;

  // 3. Disable in flight while pointer held inside -> no click, no stuck press.
  await click("复位按压目标");
  await page.waitForTimeout(150);
  const baseClicks = await keyNum("pressClicks");
  await click("安排禁用");
  const bp2 = await boxOf(btn("按压目标"));
  await page.mouse.move(bp2.x + bp2.width / 2, bp2.y + bp2.height / 2);
  await until(/srcP h=1,f=\d,p=0/, "hover settled before disable down");
  await page.mouse.down();
  await until(/srcP h=\d,f=\d,p=1/, "pressed before disable lands");
  await page.waitForTimeout(1150);
  await page.mouse.up();
  await page.waitForTimeout(480);
  assert.equal(await keyNum("pressClicks"), baseClicks, "disabled while held must not click on release");
  await until(/srcP h=\d,f=\d,p=0/, "no stuck pressed after disable");

  // 4. Unmount in flight while held -> releasing over replacement button must not click replacement.
  await click("复位按压目标");
  await page.waitForTimeout(200);
  const cBeforeUnmount = await keyNum("pressClicks");
  await click("安排销毁");
  const bp3 = await boxOf(btn("按压目标"));
  await page.mouse.move(bp3.x + bp3.width / 2, bp3.y + bp3.height / 2);
  await until(/srcP h=1,f=\d,p=0/, "hover settled before unmount down");
  await page.mouse.down();
  await until(/srcP h=\d,f=\d,p=1/);
  await page.getByRole("button", {name:"原位替代按钮", exact:true}).waitFor({timeout:4000});
  await page.waitForTimeout(250);
  await page.mouse.up();
  await page.waitForTimeout(480);
  assert.equal(await keyNum("altClicks"), 0, "release over replacement must not click it");
  assert.equal(await keyNum("pressClicks"), cBeforeUnmount);
  await click("原位替代按钮");
  await until(/altClicks=1\b/, "replacement works on its own fresh gesture");
  hits.inFlightDisableUnmount = 1;

  // 5. Disabled blocks both mouse and keyboard (Tab skips it).
  await click("前置按钮");
  await click("禁用目标"); // disabled button absorbs nothing
  await page.waitForTimeout(350);
  assert.equal(await keyNum("disabledHits"), 0);
  await click("前置按钮");
  await page.keyboard.press("Tab");
  await until(/focus=afterDisabled/, "Tab skips disabled button");
  await page.keyboard.press("Enter");
  await page.waitForTimeout(150);
  await page.keyboard.press("Space");
  await page.waitForTimeout(350);
  assert.equal(await keyNum("disabledHits"), 0);
  hits.disabledBlocksBoth = 1;

  // 6. Busy states are exposed to AT and block activation, recovery works first time.
  await btn("同步中").waitFor();
  await page.getByRole("progressbar", {name:"图标忙开关", exact:true}).waitFor();
  await page.getByRole("progressbar", {name:"图标忙按钮", exact:true}).waitFor();
  const domBusy = await page.evaluate(() => {
    const out = [];
    const walk = n => {
      if (!n) return;
      if (n.shadowRoot) for (const el of n.shadowRoot.querySelectorAll("[role]")) {
        const r = el.getAttribute("role");
        if (r === "progressbar" || el.textContent === "同步中") out.push({
          role: r, label: el.getAttribute("aria-label"), disabled: el.getAttribute("aria-disabled"),
          desc: el.getAttribute("aria-description"), valuetext: el.getAttribute("aria-valuetext"), text: el.textContent,
        });
      }
      for (const k of n.children || []) walk(k);
    };
    walk(document.documentElement);
    return out;
  });
  console.log("BUSY DOM", JSON.stringify(domBusy));
  assert.ok(domBusy.some(n => n.role === "progressbar" && n.label === "图标忙开关" && n.disabled === "true"));
  assert.ok(domBusy.some(n => n.role === "progressbar" && n.label === "图标忙按钮" && n.disabled === "true"));
  assert.ok(domBusy.some(n => n.role === "button" && n.text === "同步中" && n.disabled === "true"),
    "busy PaneToggle exposes busy reason as accessible name and disabled semantics");
  assert.equal(await btn("同步中").isDisabled(), true, "busy PaneToggle is AT-disabled");

  // Busy reason of IconControl is announced in its tooltip ("label · busyLabel").
  const hoverTip = async (loc, expected) => {
    const b = await boxOf(loc);
    await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2);
    await until(new RegExp(expected.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")), "busy tooltip reason visible");
    await neutral();
    await page.waitForTimeout(250);
  };
  await hoverTip(page.getByRole("progressbar", {name:"图标忙开关", exact:true}), "图标忙开关 · 收藏中");
  await hoverTip(page.getByRole("progressbar", {name:"图标忙按钮", exact:true}), "图标忙按钮 · 刷新中");
  hits.busyReasonReadable = 1;
  await click("同步中");
  await click("图标忙开关", "progressbar");
  await click("图标忙按钮", "progressbar");
  await page.waitForTimeout(420);
  assert.equal(await keyNum("busyToggleCalls"), 0);
  assert.equal(await keyNum("iconToggleCalls"), 0);
  assert.equal(await keyNum("iconBtnCalls"), 0);

  await click("切换忙碌");
  await page.getByRole("button", {name:"图标忙开关", exact:true}).waitFor();
  await page.getByRole("button", {name:"图标忙按钮", exact:true}).waitFor();
  await page.waitForTimeout(200);
  await click("图标忙开关");
  await until(/iconToggleCalls=1\b/, "iconToggle called once after busy off");
  assert.match(await tree(), /iconChecked=true/, "busy toggle value committed once after recovery");
  await click("图标忙按钮");
  await until(/iconBtnCalls=1\b/, "iconBtn called once after busy off");
  const tbLoc = page.getByRole("button", {name:/^(同步开关|关闭同步|同步已开)$/});
  const tb = await boxOf(tbLoc);
  await page.mouse.click(tb.x + tb.width / 2, tb.y + tb.height / 2, {delay: 60});
  await until(/busyToggleCalls=1\b/, "PaneToggle click calls once");
  await page.waitForTimeout(180);
  await page.keyboard.press("Enter");
  await until(/busyToggleCalls=2\b/, "PaneToggle Enter calls twice");
  hits.busyReadableAndRecover = 1;

  // 7. PaneListItem trailing button keeps its own semantics and never fires row click.
  const rowLoc = page.getByRole("button", {name:/行标题甲/});
  const rowB = await boxOf(rowLoc);
  const rowAria = await rowLoc.ariaSnapshot();
  const trailAria = await btn("行尾操作").ariaSnapshot();
  assert.ok(!rowAria.includes("行尾操作"), "row accessible subtree must not merge trailing button: " + rowAria);
  assert.ok(!trailAria.includes("行标题甲"));
  assert.ok(rowB.width > 0);
  await click("行尾操作");
  await until(/trailClicks=1\b/, "trailing button clicked once");
  await page.waitForTimeout(320);
  assert.equal(await keyNum("rowClicks"), 0, "clicking trailing button must not trigger row");
  const rowLoc2 = page.getByRole("button", {name:/行标题甲/});
  const rb2 = await boxOf(rowLoc2);
  await page.mouse.click(rb2.x + 40, rb2.y + rb2.height / 2, {delay: 60});
  await until(/rowClicks=1\b/, "row clicked once");
  assert.equal(await keyNum("trailClicks"), 1);
  hits.listItemTrailingIsolated = 1;

  // 8. Reorder / removal while pressed: stable key binding, no phantom click or crash.
  const i2Loc = page.getByRole("button", {name:"条目i2", exact:true});
  const ib = await boxOf(i2Loc);
  const itemBefore = await keyNum("itemClicks");
  await click("安排重排");
  const ib2 = await boxOf(i2Loc);
  await page.mouse.move(ib2.x + ib2.width / 2, ib2.y + ib2.height / 2);
  await page.mouse.down();
  await page.waitForTimeout(1050); // reorder happens under held pointer
  await page.mouse.move(20, 20, {steps: 4});
  await page.waitForTimeout(160);
  await page.mouse.up();
  await page.waitForTimeout(480);
  assert.equal(await keyNum("itemClicks"), itemBefore, "reorder under held pointer must not synthesize click");
  await click("条目i2");
  await until(new RegExp("itemClicks=" + (itemBefore + 1) + "\\b"), "reordered item still receives its own click");

  const itemAfterReorder = await keyNum("itemClicks");
  await click("安排移除");
  const ib3 = await boxOf(i2Loc);
  await page.mouse.move(ib3.x + ib3.width / 2, ib3.y + ib3.height / 2);
  await page.waitForTimeout(200);
  await page.mouse.down();
  await page.waitForTimeout(1050);
  await page.mouse.move(20, 20, {steps: 4});
  await page.waitForTimeout(160);
  await page.mouse.up();
  await page.waitForTimeout(480);
  assert.equal(await keyNum("itemClicks"), itemAfterReorder, "removing pressed row must not click another row");
  hits.reorderRemoveUnderPress = 1;

  // 9. Focus ring and constant borders never move layout box in light or dark themes.
  for (const theme of ["light", "dark"]) {
    await neutral();
    if (theme === "dark") await click("切换主题明暗");
    const names = [["环主按钮", "button", "ringPrimary"], ["环次按钮", "button", "ringSecondary"], ["环片标签", "checkbox", "ringChip"]];
    const resting = {};
    for (const [label, role] of names) resting[label] = roundBox(await boxOf(btn(label, role)));
    for (const [label, role, id] of names) {
      await click(label, role);
      await until(new RegExp("focus=" + id), "focus tracked for " + id);
      await neutral();
      const focusedBox = roundBox(await boxOf(btn(label, role)));
      assert.deepEqual(focusedBox, resting[label], label + " focus ring changed geometry in " + theme);
      const fb = await boxOf(btn(label, role));
      await page.mouse.move(fb.x + fb.width / 2, fb.y + fb.height / 2);
      await page.waitForTimeout(120);
      assert.deepEqual(roundBox(await boxOf(btn(label, role))), resting[label], label + " hover changed geometry");
      await page.mouse.down();
      await page.waitForTimeout(120);
      assert.deepEqual(roundBox(await boxOf(btn(label, role))), resting[label], label + " press changed geometry");
      await page.mouse.up();
      await page.waitForTimeout(120);
    }
    hits["geometry_" + theme] = 1;
  }

  // 10. Reduced motion: no press scale offset, immediate click result.
  const rmPage = await browser.newPage({viewport:{width:960,height:600}, reducedMotion:"reduce"});
  rmPage.on("pageerror", e => errors.push("rm:" + e.message));
  await rmPage.route("**/*", r => new URL(r.request().url()).origin === url.origin ? r.continue() : r.abort());
  await rmPage.goto(url.href);
  await rmPage.waitForFunction(() => window.ktpaneReady === true, null, {timeout:20000});
  const rmBtn = rmPage.getByRole("button", {name:"动效按压计数", exact:true});
  for (let i = 0; i < 20; i++) {
    const b = await rmBtn.boundingBox();
    if (b && b.y > 0 && b.y + b.height < 600) break;
    await rmPage.mouse.move(950, 300);
    await rmPage.mouse.wheel(0, 500);
    await rmPage.waitForTimeout(100);
  }
  const rb = await rmBtn.boundingBox();
  await rmPage.mouse.move(rb.x + rb.width / 2, rb.y + rb.height / 2);
  await rmPage.mouse.down();
  await rmPage.waitForTimeout(80);
  const rbDuring = await rmBtn.boundingBox();
  assert.deepEqual(roundBox(rbDuring), roundBox(rb), "reduced motion keeps geometry still during press");
  await rmPage.mouse.up();
  for (let i = 0; i < 30; i++) {
    if ((await rmPage.locator("body").ariaSnapshot()).includes("reducedCount=1")) break;
    await rmPage.waitForTimeout(30);
  }
  assert.match(await rmPage.locator("body").ariaSnapshot(), /reducedCount=1/, "reduced-motion click takes effect immediately");
  await rmPage.close();
  hits.reducedMotion = 1;

  assert.deepEqual(errors, [], "page errors");
  console.log("PASS interaction " + JSON.stringify(hits));
} finally {
  await browser.close();
}
