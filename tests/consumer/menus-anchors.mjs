// G3-02, G3-03 menu/select/context/menubar keyboard & anchor placement, plus G2-02/G2-04 RTL checks.
import assert from "node:assert/strict";
import {createRequire} from "node:module";
const {chromium} = createRequire(import.meta.url)("playwright");
const url = new URL(process.argv[2]);
assert.match(url.origin, /^http:\/\/127\.0\.0\.1:\d+$/);
const browser = await chromium.launch();
const hits = {};

function makeHelpers(page, vw, vh, errors) {
  page.setDefaultTimeout(8000);
  page.on("pageerror", e => errors.push(e.message));
  const tree = () => page.locator("body").ariaSnapshot();
  const until = async (pattern, label, tries = 110) => {
    for (let i = 0; i < tries; i++) {
      if (pattern.test(await tree())) return;
      await page.waitForTimeout(55);
    }
    throw Error("until failed " + label + " " + pattern + "\n" + (await tree()).slice(0, 2000));
  };
  const untilCond = async (fn, label, tries = 110) => {
    for (let i = 0; i < tries; i++) {
      if (await fn()) return;
      await page.waitForTimeout(55);
    }
    throw Error("untilCond failed " + label);
  };
  const countRole = (name, role = "button") => page.getByRole(role, {name, exact: typeof name === "string"}).count();
  const boxInView = async loc => {
    for (let i = 0; i < 40; i++) {
      const b = await loc.boundingBox().catch(() => null);
      if (b && b.width > 0 && b.height > 0 && b.y >= 1 && b.y + b.height <= vh - 1 && b.x >= -1 && b.x + b.width <= vw + 1) return b;
      const wx = b ? Math.max(30, Math.min(vw - 30, b.x + b.width / 2)) : vw / 2;
      const wy = b ? Math.max(40, Math.min(vh - 40, b.y + b.height / 2)) : vh / 2;
      const dy = b ? (b.y + b.height / 2 - vh / 2) : vh / 2;
      await page.mouse.move(wx, wy);
      await page.mouse.wheel(0, Math.max(-500, Math.min(500, dy)));
      await page.waitForTimeout(90);
    }
    throw Error("locator out of view in " + vw + "x" + vh);
  };
  const clickLoc = async loc => {
    const b0 = await boxInView(loc);
    await page.mouse.move(b0.x + b0.width / 2, b0.y + b0.height / 2);
    await page.waitForTimeout(70);
    const b = (await loc.boundingBox()) || b0;
    await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2, {delay: 50});
    await page.waitForTimeout(220);
  };
  const clickRole = async (name, role = "button") => clickLoc(page.getByRole(role, {name, exact: typeof name === "string"}).first());
  const pressEscCommitted = async (probeName, role = "button") => {
    await page.keyboard.press("Escape");
    for (let i = 0; i < 110 && (await countRole(probeName, role)) > 0; i++) await page.waitForTimeout(30);
    assert.equal(await countRole(probeName, role), 0, "Esc closed popup (open=false committed): " + probeName);
    await page.waitForTimeout(500);
  };
  const assertInViewport = async (name, role = "button") => {
    const loc = page.getByRole(role, {name, exact: true}).first();
    assert.equal(await loc.count(), 1, name + " present once");
    const b = await loc.boundingBox();
    assert.ok(b && b.width > 0 && b.height > 0, name + " has box");
    assert.ok(b.x >= -1 && b.y >= -1 && b.x + b.width <= vw + 1 && b.y + b.height <= vh + 1,
      `${name} (${b.x},${b.y} ${b.width}x${b.height}) fully inside ${vw}x${vh}`);
    return b;
  };
  // Triggers of PaneMenu, PaneSelect, PaneMenubar all set open=true idempotently (not toggle).
  // Retrying trigger click is safe if an exiting overlay's overlayInput(false) consumed an earlier press.
  const openByClick = async (name, role, probeName, probeRole = "button") => {
    const loc = page.getByRole(role, {name, exact: typeof name === "string"}).first();
    for (let attempt = 0; attempt < 6; attempt++) {
      if ((await countRole(probeName, probeRole)) === 1) return;
      await clickLoc(loc);
      for (let t = 0; t < 14; t++) {
        if ((await countRole(probeName, probeRole)) === 1) return;
        await page.waitForTimeout(45);
      }
    }
    throw Error("openByClick failed: " + name + " -> " + probeName + "\n" + (await tree()).slice(0, 1200));
  };
  const openContextAt = async (x, y, probeName) => {
    for (let attempt = 0; attempt < 6; attempt++) {
      if ((await countRole(probeName)) === 1) return;
      await page.mouse.click(x, y, {button: "right", delay: 45});
      for (let t = 0; t < 14; t++) {
        if ((await countRole(probeName)) === 1) return;
        await page.waitForTimeout(45);
      }
    }
    throw Error("openContextAt failed -> " + probeName + "\n" + (await tree()).slice(0, 1200));
  };
  return {page, tree, until, untilCond, countRole, boxInView, clickLoc, clickRole, pressEscCommitted, assertInViewport, openByClick, openContextAt};
}

try {
  // Main menu/select/context/menubar/RTL scene.
  const errors = [];
  const page = await browser.newPage({viewport: {width: 1280, height: 900}});
  const h = makeHelpers(page, 1280, 900, errors);
  await page.route("**/*", r => new URL(r.request().url()).origin === url.origin ? r.continue() : r.abort());
  await page.routeWebSocket("ws://**/*", ws => {
    const u = new URL(ws.url());
    if (u.hostname === "127.0.0.1" || u.hostname === "localhost") ws.connect(); else ws.close();
  });
  await page.goto(url.href);
  await page.waitForFunction(() => window.ktpaneReady === true, null, {timeout: 20000});

  // A. Long menu: End skips disabled last item, repeated End stays put (no jump-to-top), Enter selects once, Esc/ArrowUp restore.
  await h.clickRole("长菜单锚");
  await page.getByRole("button", {name: "长项00", exact: true}).waitFor();
  await page.waitForTimeout(300);
  await page.keyboard.press("End");
  await page.waitForTimeout(380);
  assert.match(await h.tree(), /long=-1\/0\b/, "End only moves focus, does not select");
  const b38a = await h.assertInViewport("长项38");
  assert.equal(await page.getByRole("button", {name: "长项39", exact: true}).isDisabled(), true, "last item 长项39 disabled");
  const b00a = await page.getByRole("button", {name: "长项00", exact: true}).boundingBox();
  assert.ok(b00a && b00a.y < b38a.y - 500, `long list scrolled down (item00 y=${b00a && b00a.y} vs item38 y=${b38a.y})`);
  await page.keyboard.press("End");
  await page.waitForTimeout(380);
  assert.match(await h.tree(), /long=-1\/0\b/, "second End at target position does not select");
  const b38b = await page.getByRole("button", {name: "长项38", exact: true}).boundingBox();
  assert.ok(Math.abs(b38b.y - b38a.y) < 4, "already at target End does not re-scroll or jump");
  await page.keyboard.press("Enter");
  await h.until(/long=38\/1\b/, "Enter selects 长项38 once");
  await h.untilCond(async () => (await h.countRole("长项38")) === 0, "menu closed after selection");
  await page.waitForTimeout(400);
  await page.keyboard.press("ArrowUp"); // focus restored to trigger -> ArrowUp opens from last enabled item
  await page.getByRole("button", {name: "长项00", exact: true}).waitFor();
  await page.waitForTimeout(380);
  await page.keyboard.press("Enter");
  await h.until(/long=38\/2\b/, "ArrowUp on restored trigger opens from last enabled (长项38)");
  await h.untilCond(async () => (await h.countRole("长项00")) === 0, "menu closed after second selection");
  await page.waitForTimeout(400);
  await page.keyboard.press("ArrowDown"); // focus restored again -> ArrowDown opens from first item
  await page.getByRole("button", {name: "长项00", exact: true}).waitFor();
  await page.waitForTimeout(350);
  await page.keyboard.press("Home"); // already on first item -> consumed, no selection
  await page.waitForTimeout(300);
  assert.match(await h.tree(), /long=38\/2\b/, "Home on first item does not call onSelect");
  await page.keyboard.press("Enter");
  await h.until(/long=0\/3\b/, "ArrowDown opened from first and Enter selects 长项00");
  await h.untilCond(async () => (await h.countRole("长项00")) === 0, "menu closed after third selection");
  hits.menuLongBoundariesAndFocus = 1;

  // B. Disabled first/last item skipped, single item never wraps/selects on arrows, all-disabled and empty do not crash.
  await h.clickRole("尾禁菜单");
  await page.getByRole("button", {name: "尾甲", exact: true}).waitFor();
  await page.waitForTimeout(250);
  await page.keyboard.press("End");
  await page.waitForTimeout(350);
  assert.match(await h.tree(), /tail=-1\/0\b/);
  assert.equal(await page.getByRole("button", {name: "尾丙", exact: true}).isDisabled(), true);
  await page.keyboard.press("Enter");
  await h.until(/tail=1\/1\b/, "End skips disabled 尾丙 to 尾乙 (index 1)");
  await h.untilCond(async () => (await h.countRole("尾乙")) === 0, "tail menu closed");

  await h.clickRole("首禁菜单");
  await page.getByRole("button", {name: "首乙", exact: true}).waitFor();
  await page.waitForTimeout(350);
  assert.equal(await page.getByRole("button", {name: "首禁甲", exact: true}).isDisabled(), true);
  assert.match(await h.tree(), /head=-1\/0\b/, "opening menu does not auto-select first enabled item");
  await page.keyboard.press("Enter"); // LaunchedEffect focused first enabled item 首乙 (index 1)
  await h.until(/head=1\/1\b/, "opening menu focuses first enabled item skipping disabled index 0");
  await h.untilCond(async () => (await h.countRole("首乙")) === 0, "head menu closed");

  await h.clickRole("单项菜单");
  await page.getByRole("button", {name: "唯一项", exact: true}).waitFor();
  await page.waitForTimeout(250);
  for (const k of ["ArrowDown", "End", "ArrowUp", "Home"]) {
    await page.keyboard.press(k);
    await page.waitForTimeout(180);
  }
  assert.match(await h.tree(), /single=-1\/0\b/, "single item arrows/Home/End never trigger onSelect");
  await page.keyboard.press("Enter");
  await h.until(/single=0\/1\b/, "Enter selects the single item");
  await h.untilCond(async () => (await h.countRole("唯一项")) === 0, "single menu closed");

  for (const n of ["全禁钮甲", "全禁钮乙", "空顶菜单", "全禁菜单二"]) {
    const b = page.getByRole("button", {name: n, exact: true}).first();
    assert.equal(await b.isDisabled(), true, n + " disabled");
    await h.clickLoc(b);
  }
  await page.keyboard.press("ArrowRight");
  await page.keyboard.press("Enter");
  await page.waitForTimeout(450);
  assert.match(await h.tree(), /\bab=0\b/, "all-disabled group and empty menus never fire callbacks");
  assert.deepEqual(errors, [], "no page errors from all-disabled/empty controls");
  if ((await h.countRole("唯一项")) > 0) await h.pressEscCommitted("唯一项"); // Enter on focused 单项菜单 trigger re-opened it
  hits.menuDisabledAndSingle = 1;

  // Outside click on an open non-modal Popup dismisses (close(restore=false)) without selecting; verify first click behaviour explicitly.
  await h.clickRole("单项菜单");
  await page.getByRole("button", {name: "唯一项", exact: true}).waitFor();
  await page.waitForTimeout(250);
  await h.clickRole("文件"); // outside click while 单项菜单 popup is open
  await h.untilCond(async () => (await h.countRole("唯一项")) === 0, "outside click closes open 单项菜单 popup");
  assert.match(await h.tree(), /single=0\/1\b/, "outside click does not select 唯一项");
  assert.match(await h.tree(), /\bmb=-1\/-1\/0\b/, "outside click on 文件 did not fire menubar action");

  // C. PaneMenubar: skips empty menu horizontally, passes original menu index, Home/End skip empty menu, ArrowLeft wraps, Tab closes without action.
  assert.equal(await page.getByRole("button", {name: "空顶栏", exact: true}).isDisabled(), true);
  await h.openByClick("文件", "button", "新建");
  await page.getByRole("button", {name: "新建", exact: true}).waitFor();
  await page.waitForTimeout(250);
  await page.keyboard.press("ArrowRight");
  await h.untilCond(async () => (await h.countRole("缩放")) === 1 && (await h.countRole("新建")) === 0, "ArrowRight switches 文件 -> 视图 skipping 空顶栏");
  await page.waitForTimeout(380);
  await page.keyboard.press("Enter"); // focus is on first item 缩放
  await h.until(/mb=2\/0\/1\b/, "onAction receives original menu index 2 and item index 0");
  await h.untilCond(async () => (await h.countRole("缩放")) === 0, "menubar menu closed after action");

  await page.keyboard.press("ArrowDown"); // focus restored to 视图 trigger
  await page.getByRole("button", {name: "缩放", exact: true}).waitFor();
  await page.waitForTimeout(250);
  await h.pressEscCommitted("缩放"); // Esc closes and restores focus to 视图 trigger

  await page.keyboard.press("Home"); // on menubar trigger: focus first active menu (文件, index 0)
  await page.waitForTimeout(320);
  await page.keyboard.press("Enter"); // activate focused menubar trigger
  await page.getByRole("button", {name: "新建", exact: true}).waitFor();
  assert.equal(await h.countRole("缩放"), 0, "Home moved focus from 视图 to 文件 trigger (opened 文件 not 视图)");
  await page.waitForTimeout(250);
  await page.keyboard.press("ArrowLeft"); // changeMenu(-1): adjacent(0,-1) wraps active [0,2] to 2 (视图)
  await h.untilCond(async () => (await h.countRole("缩放")) === 1 && (await h.countRole("新建")) === 0, "ArrowLeft in menu wraps to 视图 skipping empty menu");
  await page.waitForTimeout(300);
  await page.keyboard.press("Tab");
  await h.untilCond(async () => (await h.countRole("缩放")) === 0, "Tab closes menubar popup");
  await page.waitForTimeout(350);
  assert.match(await h.tree(), /mb=2\/0\/1\b/, "Tab dismissal does not invoke onAction");
  hits.menubarNavigationAndIndices = 1;

  // D. PaneSelect: open focuses selected item, ArrowDown moves without selecting, Enter selects, End/Home clamp without selecting.
  assert.equal(await h.countRole("长选15", "menu"), 1, "PaneSelect trigger exposes current option via ARIA menu name");
  await h.openByClick("长选15", "menu", "长选15");
  await page.waitForTimeout(350);
  await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(350);
  assert.match(await h.tree(), /sel=15\/0\b/, "ArrowDown in PaneSelect moves focus without selecting");
  await page.keyboard.press("Enter");
  await h.until(/sel=16\/1\b/, "Enter selects 长选16");
  await h.untilCond(async () => (await h.countRole("长选15")) === 0 && (await h.countRole("长选16")) === 0, "PaneSelect popup closed after select");
  assert.equal(await h.countRole("长选16", "menu"), 1, "trigger updates label to 长选16");

  await page.keyboard.press("ArrowDown"); // focus restored to trigger
  await page.getByRole("button", {name: "长选16", exact: true}).waitFor();
  await page.waitForTimeout(350);
  await page.keyboard.press("End");
  await page.waitForTimeout(420);
  assert.match(await h.tree(), /sel=16\/1\b/, "End in PaneSelect does not select");
  await h.assertInViewport("长选29");
  assert.equal(await h.countRole("长选00"), 0, "lazy list scrolled away from item 0 to item 29");
  await page.keyboard.press("Home");
  await page.waitForTimeout(420);
  assert.match(await h.tree(), /sel=16\/1\b/, "Home in PaneSelect does not select");
  await h.assertInViewport("长选00");
  await page.keyboard.press("Enter");
  await h.until(/sel=0\/2\b/, "Home moved focus to 长选00 and Enter selected it");
  await h.untilCond(async () => (await h.countRole("长选00")) === 0, "PaneSelect closed after Home selection");
  hits.selectNavigationAndRestore = 1;

  // E. PaneContextMenu: left click does not open; right click opens AtPointer; ArrowDown+Enter selects; focus returns on select & Esc; Shift+F10 opens nextToAnchor.
  const ctxBox = await page.getByText("右键目标块", {exact: true}).boundingBox();
  await page.mouse.click(ctxBox.x + ctxBox.width / 2, ctxBox.y + ctxBox.height / 2, {delay: 50});
  await page.waitForTimeout(350);
  assert.equal(await h.countRole("右键一"), 0, "left click on context target does not open menu");

  await h.openContextAt(ctxBox.x + ctxBox.width * 0.7, ctxBox.y + ctxBox.height / 2, "右键一");
  await page.waitForTimeout(320);
  await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(280);
  assert.match(await h.tree(), /ctx=-1\/0\b/);
  await page.keyboard.press("Enter");
  await h.until(/ctx=1\/1\b/, "right click -> ArrowDown -> Enter selects 右键二 (index 1)");
  await h.untilCond(async () => (await h.countRole("右键一")) === 0, "context menu closed after select");
  await page.waitForTimeout(420);

  // Selecting called close(true) -> focus.requestFocus() on context Box: Shift+F10 opens nextToAnchor.
  for (let a = 0; a < 5 && (await h.countRole("右键一")) === 0; a++) { await page.keyboard.press("Shift+F10"); await page.waitForTimeout(280); }
  await page.getByRole("button", {name: "右键一", exact: true}).waitFor();
  await page.waitForTimeout(280);
  assert.match(await h.tree(), /ctx=1\/1\b/, "Shift+F10 opening does not select");
  await h.pressEscCommitted("右键一"); // Esc also close(true) -> focus back on context Box
  assert.match(await h.tree(), /ctx=1\/1\b/, "Esc closing context menu did not select");

  await page.keyboard.press("Shift+F10"); // focus was restored by Esc
  await page.getByRole("button", {name: "右键一", exact: true}).waitFor();
  await h.pressEscCommitted("右键一");

  await h.openContextAt(ctxBox.x + ctxBox.width * 0.5, ctxBox.y + ctxBox.height / 2, "右键三");
  await h.clickRole("右键三");
  await h.until(/ctx=2\/2\b/, "right click opens context menu and clicking 右键三 selects index 2");
  await h.untilCond(async () => (await h.countRole("右键三")) === 0, "context menu closed after right-click selection");
  hits.contextMenuKeyboardAndPointer = 1;

  // F. RTL physical vs logical directions on horizontal RadioGroup and Steps.
  await h.clickRole("右无甲", "radio");
  await h.until(/rtlR=0\/1\b/, "RTL radio 右无甲 selected");
  await page.keyboard.press("ArrowLeft");
  await h.until(/rtlR=1\/2\b/, "RTL horizontal RadioGroup ArrowLeft moves to next logical radio");
  const rtlArrowsBefore = Number((await h.tree()).match(/outerArrows=(\d+)/)[1]);
  await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(280);
  assert.equal(Number((await h.tree()).match(/outerArrows=(\d+)/)[1]), rtlArrowsBefore + 1, "horizontal RadioGroup lets vertical arrow pass through");
  assert.match(await h.tree(), /rtlR=1\/2\b/, "vertical arrow does not change RadioGroup selection");

  await h.clickRole("1 步甲");
  await h.until(/rtlS=0\/1\b/, "RTL step 步甲 selected");
  await page.keyboard.press("ArrowLeft");
  await h.until(/rtlS=1\/2\b/, "RTL Steps ArrowLeft advances to next logical step");
  await page.keyboard.press("End");
  await h.until(/rtlS=2\/3\b/, "End goes to last step");
  await page.keyboard.press("End");
  await page.waitForTimeout(280);
  assert.match(await h.tree(), /rtlS=2\/3\b/, "End at last step (wrap=false) does not re-fire onSelect");
  await page.keyboard.press("Home");
  await h.until(/rtlS=0\/4\b/, "Home returns to first logical step in RTL");
  hits.rtlHorizontalLogic = 1;
  assert.deepEqual(errors, []);

  // G. Anchors across corners, narrow, short, DPR=2, RTL. Every opened popup item stays inside viewport and clickable.
  const anchorConfigs = [
    {w: 1280, h: 800, dpr: 1, rtl: 0, tag: "desktop-ltr"},
    {w: 320, h: 480, dpr: 1, rtl: 0, tag: "narrow-ltr"},
    {w: 800, h: 300, dpr: 1, rtl: 0, tag: "short-ltr"},
    {w: 640, h: 400, dpr: 2, rtl: 0, tag: "dpr2-200pct-layout"},
    {w: 1280, h: 800, dpr: 1, rtl: 1, tag: "desktop-rtl"},
    {w: 360, h: 480, dpr: 1, rtl: 1, tag: "narrow-rtl"},
  ];
  for (const cfg of anchorConfigs) {
    const ctx = await browser.newContext({viewport: {width: cfg.w, height: cfg.h}, deviceScaleFactor: cfg.dpr});
    const p = await ctx.newPage();
    const aErr = [];
    const ah = makeHelpers(p, cfg.w, cfg.h, aErr);
    await p.route("**/*", r => new URL(r.request().url()).origin === url.origin ? r.continue() : r.abort());
    await p.routeWebSocket("ws://**/*", ws => ws.close());
    await p.goto(`${url.origin}/?mode=anchors&rtl=${cfg.rtl}`);
    await p.waitForFunction(() => window.ktpaneReady === true, null, {timeout: 20000});
    let expectedCalls = 0;
    const expectState = (sel, src) => ah.until(new RegExp(`anc=${sel}/${expectedCalls} src=${src}`), `${cfg.tag} ${src}`);

    // Top-left PaneMenu (Shift+F10-free click anchor)
    await ah.openByClick("左上锚", "button", "左上项一");
    await p.waitForTimeout(200);
    for (const n of ["左上项一", "左上项二", "左上项三"]) await ah.assertInViewport(n);
    await ah.clickRole("左上项三");
    expectedCalls++; await expectState(2, "tl");
    await ah.untilCond(async () => (await ah.countRole("左上项一")) === 0, `${cfg.tag} tl closed`);

    // Top-right PaneSelect
    await ah.openByClick("右上选零", "menu", "右上选二");
    await p.waitForTimeout(200);
    for (const n of ["右上选零", "右上选一", "右上选二"]) await ah.assertInViewport(n);
    await ah.clickRole("右上选二");
    expectedCalls++; await expectState(2, "tr");
    await ah.untilCond(async () => (await ah.countRole("右上选二")) === 0, `${cfg.tag} tr closed`);

    // Bottom-left PaneContextMenu at extreme bottom-left pointer point -> AtPointer clamps inside viewport
    const ctxAnchor = await p.getByText("左下右键区", {exact: true}).boundingBox();
    assert.ok(ctxAnchor, "左下右键区 text box");
    await ah.openContextAt(ctxAnchor.x + 6, ctxAnchor.y + ctxAnchor.height - 4, "左下项一");
    await p.waitForTimeout(220);
    for (const n of ["左下项一", "左下项二", "左下项三"]) await ah.assertInViewport(n);
    await ah.clickRole("左下项三");
    expectedCalls++; await expectState(2, "bl");
    await ah.untilCond(async () => (await ah.countRole("左下项一")) === 0, `${cfg.tag} bl pointer menu closed`);

    // Also verify Shift+F10 on bottom-left context target opens inside viewport and Esc closes without selecting.
    const ctxTargetBox = await p.getByText("左下右键区", {exact: true}).boundingBox();
    await p.mouse.click(ctxTargetBox.x + ctxTargetBox.width / 2, ctxTargetBox.y + ctxTargetBox.height / 2, {delay: 40});
    await p.waitForTimeout(200);
    for (let a = 0; a < 5 && (await ah.countRole("左下项一")) === 0; a++) { await p.keyboard.press("Shift+F10"); await p.waitForTimeout(280); }
    await p.getByRole("button", {name: "左下项一", exact: true}).waitFor();
    await p.waitForTimeout(250);
    for (const n of ["左下项一", "左下项二", "左下项三"]) await ah.assertInViewport(n);
    await p.keyboard.press("Escape");
    await ah.untilCond(async () => (await ah.countRole("左下项一")) === 0, `${cfg.tag} bl Shift+F10 Esc closed`);
    assert.ok((await p.locator("body").ariaSnapshot()).includes(`src=bl`), "Esc after Shift+F10 did not change selection");

    // Bottom-right PaneMenu flips above and clamps right edge
    await ah.openByClick("右下锚", "button", "右下项甲");
    await p.waitForTimeout(200);
    for (const n of ["右下项甲", "右下项乙", "右下项丙"]) await ah.assertInViewport(n);
    await ah.clickRole("右下项丙");
    expectedCalls++; await expectState(2, "br");
    await ah.untilCond(async () => (await ah.countRole("右下项丙")) === 0, `${cfg.tag} br closed`);

    assert.deepEqual(aErr, [], cfg.tag + " no page errors");
    await ctx.close();
    hits["anchors_" + cfg.tag] = expectedCalls;
  }

  // H. Anchor removal while open -> popup items unmount without residual hot zone, underlying button clickable afterwards.
  {
    const rErr = [];
    const rp = await browser.newPage({viewport: {width: 1280, height: 900}});
    const rh = makeHelpers(rp, 1280, 900, rErr);
    await rp.route("**/*", r => new URL(r.request().url()).origin === url.origin ? r.continue() : r.abort());
    await rp.routeWebSocket("ws://**/*", ws => ws.close());
    await rp.goto(`${url.origin}/?mode=remove`);
    await rp.waitForFunction(() => window.ktpaneReady === true, null, {timeout: 20000});

    await rh.clickRole("安排移除菜单锚"); // 900ms timer
    await rh.openByClick("待移除菜单锚", "button", "移除菜单一");
    assert.match(await rh.tree(), /remMenu=true/, "menu popup open before anchor removal timer fires");
    const b1 = await rp.getByRole("button", {name: "移除菜单一", exact: true}).boundingBox();
    await rh.until(/remMenu=false/, "menu anchor unmounted by timer");
    await rh.untilCond(async () => (await rh.countRole("移除菜单一")) === 0, "menu items unmounted together with removed anchor");
    await rp.mouse.click(b1.x + b1.width / 2, b1.y + b1.height / 2, {delay: 40});
    await rp.waitForTimeout(420);
    assert.match(await rh.tree(), /rem=-1\/0\b/, "clicking old menu item screen position triggers no phantom menu action");
    const u0 = Number((await rh.tree()).match(/under=(\d+)/)[1]);
    await rh.clickRole("菜单底层占位");
    await rh.until(new RegExp("under=" + (u0 + 1) + "\\b"), "underlying button at former menu region is clickable after removal");

    await rh.clickRole("安排移除右键锚"); // 900ms timer
    const rTarget = await rp.getByText("待移除右键目标", {exact: true}).boundingBox();
    await rh.openContextAt(rTarget.x + rTarget.width / 2, rTarget.y + rTarget.height / 2, "移除右键一");
    assert.match(await rh.tree(), /remCtx=true/, "context popup open before its anchor removal timer fires");
    const b2 = await rp.getByRole("button", {name: "移除右键一", exact: true}).boundingBox();
    await rh.until(/remCtx=false/, "context anchor unmounted by timer");
    await rh.untilCond(async () => (await rh.countRole("移除右键一")) === 0, "context items unmounted with removed anchor");
    await rp.mouse.click(b2.x + b2.width / 2, b2.y + b2.height / 2, {delay: 40});
    await rp.waitForTimeout(420);
    assert.match(await rh.tree(), /rem=-1\/0\b/, "clicking old context item position triggers no phantom action");
    const uBefore = Number((await rh.tree()).match(/under=(\d+)/)[1]);
    await rh.clickRole("右键底层占位");
    await rh.until(new RegExp("under=" + (uBefore + 1) + "\\b"), "underlying button at former context menu region is clickable after removal");
    assert.deepEqual(rErr, []);
    await rp.close();
    hits.removedAnchorNoResidue = 2;
  }

  assert.deepEqual(errors, []);
  console.log("PASS menus-anchors " + JSON.stringify(hits));
} finally {
  await browser.close();
}
