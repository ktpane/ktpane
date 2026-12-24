// G2-05, G3-01, G3-05, G3-06 overlay focus restoration, dismiss latch and exit guards.
import assert from "node:assert/strict";
import {createRequire} from "node:module";
const {chromium} = createRequire(import.meta.url)("playwright");
const url = new URL(process.argv[2]);
assert.match(url.origin, /^http:\/\/127\.0\.0\.1:\d+$/);
const browser = await chromium.launch();
const hits = {};
try {
  const page = await browser.newPage({viewport:{width:1280,height:900}});
  page.setDefaultTimeout(7000);
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.route("**/*", r => new URL(r.request().url()).origin === url.origin ? r.continue() : r.abort());
  await page.routeWebSocket("ws://**/*", ws => ws.close());
  await page.goto(url.href);
  await page.waitForFunction(() => window.ktpaneReady === true, null, {timeout:20000});

  const tree = () => page.locator("body").ariaSnapshot();
  const until = async (pattern, label, tries = 100) => {
    for (let i = 0; i < tries; i++) {
      if (pattern.test(await tree())) return;
      await page.waitForTimeout(65);
    }
    throw Error("until failed " + label + " " + pattern + "\n" + (await tree()).slice(0, 2200));
  };
  const countRole = (name, role = "button") => page.getByRole(role, {name, exact: typeof name === "string"}).count();
  const waitGone = async (name, role = "button") => {
    for (let i = 0; i < 70 && (await countRole(name, role)) > 0; i++) await page.waitForTimeout(60);
    assert.equal(await countRole(name, role), 0, name + " should be fully unmounted");
    await page.waitForTimeout(220);
  };
  const boxInView = async loc => {
    for (let i = 0; i < 40; i++) {
      const b = await loc.boundingBox().catch(() => null);
      if (b && b.width > 0 && b.height > 0 && b.y >= 2 && b.y + b.height <= 898 && b.x >= 0 && b.x + b.width <= 1280) return b;
      const wx = b ? Math.max(30, Math.min(1250, b.x + b.width / 2)) : 640;
      const wy = b ? Math.max(60, Math.min(840, b.y + b.height / 2)) : 450;
      const dy = b ? (b.y + b.height / 2 - 450) : 400;
      await page.mouse.move(wx, wy);
      await page.mouse.wheel(0, Math.max(-600, Math.min(600, dy)));
      await page.waitForTimeout(110);
    }
    throw Error("locator out of view");
  };
  const clickLoc = async loc => {
    await boxInView(loc);
    const b = (await loc.boundingBox()) || (await boxInView(loc));
    await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2);
    await page.waitForTimeout(80);
    await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2, {delay: 60});
    await page.waitForTimeout(240);
  };
  const clickRole = async (name, role = "button") => clickLoc(page.getByRole(role, {name, exact: typeof name === "string"}).first());
  const disPair = async () => {
    const m = (await tree()).match(/dlg open=(\w+)\/(\w+) dis=(\d+)\/(\d+)/);
    assert.ok(m, "dlg status line missing");
    return {outer:m[1] === "true", inner:m[2] === "true", dOuter:Number(m[3]), dInner:Number(m[4])};
  };
  const refClicks = async () => Number((await tree()).match(/refClicks=(\d+)/)[1]);
  const openOuter = async () => {
    if ((await disPair()).outer === false || (await countRole("对话框确认")) === 0) {
      if ((await countRole("对话框确认")) === 0) {
        await clickRole("打开外层对话框");
      }
      await until(/dlg open=true\/false/, "outer dialog state open");
      await page.getByRole("button", {name:"对话框确认", exact:true}).waitFor();
      await page.waitForTimeout(280);
    }
  };

  // 1a. Return focus to returnFocus target (not left on a different previously focused control).
  // Focus starts on 焦点参照按钮; a delayed timer opens the dialog afterwards.
  await clickRole("焦点参照按钮");
  await until(/refClicks=1\b/, "reference button clicked once");
  await clickRole("延时打开外层对话框");
  await clickRole("焦点参照按钮");
  await until(/refClicks=2\b/, "focus moved back to reference button before delayed open");
  await page.getByRole("button", {name:"对话框确认", exact:true}).waitFor({timeout:5000});
  await page.waitForTimeout(350);
  assert.deepEqual(await disPair(), {outer:true, inner:false, dOuter:0, dInner:0});
  await page.keyboard.press("Escape");
  await until(/dlg open=false\/false dis=1\/0/, "Esc closes programmatically opened outer dialog once");
  await waitGone("对话框确认");
  await page.keyboard.press("Enter"); // must activate returnFocus target 打开外层对话框, not 焦点参照按钮
  await until(/dlg open=true\/false/, "Enter after close reopens outer dialog via restored trigger focus");
  await page.waitForTimeout(350);
  assert.equal(await refClicks(), 2, "focus did not stay on pre-open reference button; returnFocus moved it to dialog trigger");
  assert.deepEqual(await disPair(), {outer:true, inner:false, dOuter:1, dInner:0});
  hits.returnFocusForeignBaseline = 1;

  // 1b. Nested dialogs: Esc peels one layer at a time and returns focus to exact inner then outer trigger.
  await clickRole("打开内层对话框");
  await page.getByRole("button", {name:"内层确认按钮", exact:true}).waitFor();
  await page.waitForTimeout(260);
  await page.keyboard.press("Escape");
  await until(/dlg open=true\/false dis=1\/1/, "Esc closes inner only");
  await page.waitForTimeout(350);
  await page.keyboard.press("Enter"); // Enter on restored inner trigger reopens inner dialog
  await until(/dlg open=true\/true/, "Enter reopens inner dialog -> focus really is on 打开内层对话框");
  await page.getByRole("button", {name:"内层确认按钮", exact:true}).waitFor();
  await page.waitForTimeout(260);
  await page.keyboard.press("Escape");
  await until(/dlg open=true\/false dis=1\/2/, "Esc closes reopened inner once");
  await page.waitForTimeout(380);
  await page.keyboard.press("Escape"); // focus must be back in outer (inner closed): Esc closes outer
  await until(/dlg open=false\/false dis=2\/2/, "next Esc closes outer after inner closed");
  await waitGone("对话框确认");
  await page.keyboard.press("Enter"); // focus restored to outer trigger 打开外层对话框
  await until(/dlg open=true\/false dis=2\/2/, "Enter on restored outer trigger reopens outer");
  await page.getByRole("button", {name:"对话框确认", exact:true}).waitFor();
  await page.waitForTimeout(250);
  assert.equal(await countRole("对话框确认"), 1);
  assert.equal(await refClicks(), 2);
  await page.keyboard.press("Escape");
  await until(/dlg open=false\/false dis=3\/2/, "Esc closes outer once more");
  await waitGone("对话框确认");
  hits.nestedEscLayering = 1;

  // Double Esc in one burst -> dismiss callback exactly once per open cycle.
  await openOuter();
  const dBeforeBurst = (await disPair()).dOuter;
  await page.keyboard.press("Escape");
  await page.waitForTimeout(30);
  await page.keyboard.press("Escape");
  await until(new RegExp("dlg open=false/false dis=" + (dBeforeBurst + 1) + "/2"), "double Esc bumps dOuter by 1");
  await waitGone("对话框确认");
  assert.equal((await disPair()).dOuter, dBeforeBurst + 1, "double Esc must dismiss outer dialog only once");
  assert.equal((await disPair()).dInner, 2);
  hits.doubleEscLatch = 1;

  // 2. Old outer dialog closes while newer inner stays mounted -> outer must NOT steal focus back.
  await openOuter();
  await clickRole("安排外层延时自关"); // outer schedules its own close in 1800ms
  await clickRole("打开内层对话框");   // open inner modal before timer fires
  await page.getByRole("button", {name:"内层确认按钮", exact:true}).waitFor();
  await page.waitForTimeout(200);
  const beforeOlderClose = await disPair();
  assert.equal(beforeOlderClose.outer, true, "outer still open before timer fires");
  assert.equal(beforeOlderClose.inner, true, "inner open before outer timer fires");
  await until(/dlg open=false\/true/, "scheduled timer closes outer while inner stays open");
  await page.waitForTimeout(900); // beyond outer exit + restore window
  {
    assert.equal((await disPair()).outer, false, "outer dialog closed by timer");
    assert.equal(await countRole("内层确认按钮"), 1, "inner dialog still mounted");
    assert.doesNotMatch(await tree(), /focus=dlgTrigger\b/, "closed outer dialog must not pull focus tag back to outer trigger");
    // Esc now reaches inner dialog -> closes inner (proves keyboard focus still inside inner, not outer trigger).
    await page.keyboard.press("Escape");
    for (let i = 0; i < 60 && (await countRole("内层确认按钮")) > 0; i++) await page.waitForTimeout(60);
    assert.equal(await countRole("内层确认按钮"), 0, "Esc closed inner -> focus stayed in inner after outer closed underneath");
    const after = await disPair();
    assert.equal(after.dInner, beforeOlderClose.dInner + 1, "inner onDismissRequest ran exactly once");
    assert.equal(after.dOuter, beforeOlderClose.dOuter, "programmatic outer close did not fire dismiss request");
  }
  await page.waitForTimeout(350);
  assert.deepEqual(errors, []);
  hits.olderCloseKeepsNewerFocus = 1;

  // 3. Exit guard consumes input, no double dismiss, and leaves zero residual hot zone afterwards.
  {
    const ubLoc = page.getByRole("button", {name:"底层遮挡计数", exact:true}).first();
    const ub = await boxInView(ubLoc); // on-screen point underneath the modal scrim before opening
    await openOuter();
    const ucBefore = Number((await tree()).match(/underClicks=(\d+)/)[1]);
    const dBefore = (await disPair()).dOuter;
    await page.keyboard.press("Escape"); // begins dismiss + exit
    await page.waitForTimeout(35);
    await page.mouse.click(ub.x + ub.width / 2, ub.y + ub.height / 2, {delay: 30});
    await until(new RegExp("dlg open=false/false dis=" + (dBefore + 1) + "/"), "Esc dismiss callback lands once");
    await page.waitForTimeout(480); // past full exit animation
    assert.equal(Number((await tree()).match(/underClicks=(\d+)/)[1]), ucBefore,
      "click during exit neither passes through to underlying button nor dismisses twice");
    assert.equal((await disPair()).dOuter, dBefore + 1, "Esc dismissal callback ran exactly once during exit window");
    await waitGone("对话框确认");
    // The same underlying button is clickable again -> no residual overlay hot zone.
    await clickRole("底层遮挡计数");
    await until(new RegExp("underClicks=" + (ucBefore + 1) + "\\b"), "click reaches underlying button after exit");
    hits.exitGuardAndHotZoneClean = 1;
  }

  // Reopen during exit on PaneMenu -> one instance, no duplicate entries.
  // popupMotion applies overlayInput(open): clearAndSetSemantics hides items at the exact commit where open=false
  // starts the exit tween, while the Popup layer is still mounted and interactive-exit is in progress.
  await clickRole("菜单焦点甲");
  await page.getByRole("button", {name:"菜单焦点项一", exact:true}).waitFor();
  await page.keyboard.press("Escape");
  for (let i = 0; i < 80 && (await countRole("菜单焦点项一")) > 0; i++) await page.waitForTimeout(20);
  assert.equal(await countRole("菜单焦点项一"), 0, "open=false committed and exit guard hid semantics before reopen click");
  await clickRole("菜单焦点甲"); // reverses exit via show() -> open=true
  for (let i = 0; i < 90 && (await countRole("菜单焦点项一")) === 0; i++) await page.waitForTimeout(50);
  assert.equal(await countRole("菜单焦点项一"), 1, "reopen during exit leaves a single menu instance");
  await page.waitForTimeout(500);
  assert.equal(await countRole("菜单焦点项一"), 1, "reopened menu stays mounted as a single instance");
  await page.keyboard.press("Escape");
  await waitGone("菜单焦点项一");
  hits.reopenDuringExit = 1;

  // 4. PaneMenu focus returns on select and Esc, not on Tab; ArrowUp starts at last item.
  await clickRole("菜单焦点甲");
  await page.getByRole("button", {name:"菜单焦点项二", exact:true}).waitFor();
  await page.waitForTimeout(200);
  await clickRole("菜单焦点项二");
  await until(/menuPicks=2/, "menu item selected");
  await waitGone("菜单焦点项二");
  await page.keyboard.press("ArrowUp"); // only works if focus returned to trigger
  await page.getByRole("button", {name:"菜单焦点项三", exact:true}).waitFor({timeout:3500});
  await page.waitForTimeout(200);
  await page.keyboard.press("Enter");
  await until(/menuPicks=3/, "ArrowUp on restored trigger opened menu from last item and Enter chose 菜单焦点项三");
  await waitGone("菜单焦点项三");
  // Esc inside menu also restores focus to trigger -> ArrowUp reopens and focuses last item again.
  await page.keyboard.press("ArrowUp");
  await page.getByRole("button", {name:"菜单焦点项三", exact:true}).waitFor({timeout:3500});
  await page.waitForTimeout(180);
  await page.keyboard.press("Escape");
  await waitGone("菜单焦点项三");
  await page.keyboard.press("ArrowUp");
  await page.getByRole("button", {name:"菜单焦点项一", exact:true}).waitFor({timeout:3500});
  await page.waitForTimeout(180);

  // Tab inside menu closes popup, never selects an item, and leaves no zombie popup layer.
  // (ActionPopup Tab calls close(restore=false): suppresses the focus-restore coroutine and lets Tab traverse;
  // in Compose multi-layer scenes mainOwner keeps its pre-open focus target while Popup layer owns keyboard focus,
  // so once the Popup layer detaches mainOwner's target resumes without any restore request.)
  await page.keyboard.press("Tab");
  await waitGone("菜单焦点项一");
  await page.waitForTimeout(350);
  assert.equal(await countRole("菜单焦点项一"), 0, "Tab closed menu popup with no lingering items");
  assert.match(await tree(), /menuPicks=3\b/, "Tab dismissal did not select any menu item");
  assert.deepEqual(errors, []);
  hits.menuFocusReturnRules = 1;

  // 5. PaneSelect: keyboard select returns focus; outside click closes with close(restore=false) without stealing focus.
  await clickRole("选择一", "menu");
  await page.getByRole("button", {name:"选择二", exact:true}).waitFor();
  await page.waitForTimeout(240);
  await page.keyboard.press("ArrowDown"); // selected 选择一 focused on open -> move to 选择二
  await page.waitForTimeout(160);
  await page.keyboard.press("Enter");
  await until(/selIdx=2 selPicks=1/, "PaneSelect ArrowDown+Enter chooses 选择二");
  await waitGone("选择零");
  // Focus returned to trigger (current value 选择二): ArrowDown opens popup again.
  await page.keyboard.press("ArrowDown");
  await page.getByRole("button", {name:"选择零", exact:true}).waitFor({timeout:3500});
  await page.waitForTimeout(240);
  // Popup card is full-width below the select trigger; 底层遮挡计数 sits above the popup card (fully uncovered).
  const ubSel = await page.getByRole("button", {name:"底层遮挡计数", exact:true}).first().boundingBox();
  const firstOptBox = await page.getByRole("button", {name:"选择零", exact:true}).boundingBox();
  assert.ok(ubSel.y + ubSel.height < firstOptBox.y - 6, `underlying button above popup card (${ubSel.y}+${ubSel.height} < ${firstOptBox.y})`);
  const ucBeforeOut = Number((await tree()).match(/underClicks=(\d+)/)[1]);
  await page.mouse.move(ubSel.x + ubSel.width / 2, ubSel.y + ubSel.height / 2);
  await page.waitForTimeout(70);
  await page.mouse.click(ubSel.x + ubSel.width / 2, ubSel.y + ubSel.height / 2, {delay: 50});
  await waitGone("选择零");
  assert.match(await tree(), /selIdx=2 selPicks=1/, "outside click did not select a popup option");
  await page.waitForTimeout(350);
  const ucAfterOut = Number((await tree()).match(/underClicks=(\d+)/)[1]);
  hits.selectOutsideClickThroughFirstClick = ucAfterOut === ucBeforeOut + 1 ? 1 : 0;
  if (ucAfterOut === ucBeforeOut) await clickRole("底层遮挡计数"); // ensure focus moved to real button after outside-dismiss consumed first click
  assert.equal(Number((await tree()).match(/underClicks=(\d+)/)[1]), ucBeforeOut + 1, "clicked underlying button receives click");
  await page.keyboard.press("ArrowUp"); // restore=false: focus is now on 底层遮挡计数, not select trigger -> must NOT reopen select
  await page.waitForTimeout(450);
  assert.equal(await countRole("选择零"), 0, "outside dismissal (restore=false) did not restore focus to select trigger");
  await clickRole("外部输入框", "textbox"); // popup now closed, textbox uncovered
  await page.keyboard.insertText("外部已输入");
  await until(/外部已输入/, "typed text landed in 外部输入框 (ARIA text)");
  hits.selectFocusAndOutsideClick = 1;

  // 6. Trigger removed while overlay open -> closes cleanly without throwing or stealing new focus.
  await clickRole("可移除对话框触发器");
  await page.getByRole("button", {name:"关窗并移除触发器", exact:true}).waitFor();
  await clickRole("关窗并移除触发器");
  await until(/rem dlg=false trig=false dis=0/, "dialog closed programmatically while removing trigger");
  await waitGone("关窗并移除触发器");
  assert.deepEqual(errors, [], "no exception when dialog returnFocus target is unmounted");

  // Esc dismissal also guarded: open select popup first, schedule trigger removal, confirm unmounted while open, then Esc.
  await clickRole("恢复选择器");
  await clickRole("延时移除选择器触发器");
  await clickLoc(page.getByRole("menu", {name:/^选择[零一二]$/}).first());
  await page.getByRole("button", {name:"选择零", exact:true}).waitFor();
  await until(/selTrig=false/, "select trigger unmounted while open");
  assert.equal(await countRole("选择零"), 0, "select popup is unmounted together with its removed trigger");
  await page.keyboard.press("Escape");
  await page.waitForTimeout(250);
  assert.deepEqual(errors, [], "no exception when PaneSelect trigger and popup unmounted together before Esc");
  await clickRole("恢复选择器");
  hits.removedTriggerSafe = 1;

  // 7. Drawer: inner click does not close, scrim click closes once even on rapid double click, scrim blocks underlying.
  await clickRole("打开抽屉");
  await page.getByRole("button", {name:"抽屉内按钮", exact:true}).waitFor();
  await page.waitForTimeout(250);
  await clickRole("抽屉内按钮");
  assert.match(await tree(), /drawer open=true dis=0 inner=1 /, "clicking inside drawer must not close it");
  // Drawer defaults end=false -> panel occupies left 304dp strip; outside Spacer(outsideModalDismiss) fills the right area.
  const selTriggerBox = await page.getByRole("menu", {name:/^选择[零一二]$/}).first().boundingBox();
  const scrimX = selTriggerBox.x + selTriggerBox.width - 28;
  const scrimY = selTriggerBox.y + selTriggerBox.height / 2;
  const ucBeforeScrim = Number((await tree()).match(/underClicks=(\d+)/)[1]);
  await page.mouse.click(scrimX, scrimY, {delay: 30});
  await page.waitForTimeout(40);
  await page.mouse.click(scrimX, scrimY, {delay: 20});
  await until(/drawer open=false dis=1 inner=1 /, "double outside-scrim click dismisses drawer once");
  await page.waitForTimeout(420);
  assert.equal(Number((await tree()).match(/underClicks=(\d+)/)[1]), ucBeforeScrim, "outside area blocks clicks from reaching underlying button");
  assert.equal(await countRole("选择零"), 0, "outside-dismiss area consumes press so underlying PaneSelect trigger does not open");
  await waitGone("抽屉内按钮");

  await clickRole("打开抽屉");
  await page.getByRole("button", {name:"抽屉内按钮", exact:true}).waitFor();
  await page.waitForTimeout(250);
  await page.keyboard.press("Escape");
  await page.waitForTimeout(35);
  await page.keyboard.press("Escape");
  await until(/drawer open=false dis=2 inner=1 /, "drawer double Esc dismisses once");
  await waitGone("抽屉内按钮");
  hits.drawerDismissRules = 1;

  // 8. Sheet: inner click keeps open, double Esc latches to single callback.
  await clickRole("打开面板");
  await page.getByRole("button", {name:"面板内按钮", exact:true}).waitFor();
  await page.waitForTimeout(220);
  await clickRole("面板内按钮");
  assert.match(await tree(), /sheet open=true dis=0 inner=1/);
  await page.keyboard.press("Escape");
  await page.waitForTimeout(35);
  await page.keyboard.press("Escape");
  await until(/sheet open=false dis=1 inner=1/, "sheet double Esc dismisses once");
  await waitGone("面板内按钮");
  hits.sheetDismissRules = 1;

  // 9. Reduced motion: closing unmounts immediately without exit frames blocking interaction.
  {
    const rmPage = await browser.newPage({viewport:{width:1280,height:900}, reducedMotion:"reduce"});
    rmPage.on("pageerror", e => errors.push("rm:" + e.message));
    await rmPage.route("**/*", r => new URL(r.request().url()).origin === url.origin ? r.continue() : r.abort());
    await rmPage.routeWebSocket("ws://**/*", ws => ws.close());
    await rmPage.goto(url.href);
    await rmPage.waitForFunction(() => window.ktpaneReady === true, null, {timeout:20000});
    const openBtn = rmPage.getByRole("button", {name:"打开外层对话框", exact:true});
    const ob = await openBtn.boundingBox();
    await rmPage.mouse.click(ob.x + ob.width / 2, ob.y + ob.height / 2, {delay: 50});
    await rmPage.getByRole("button", {name:"对话框确认", exact:true}).waitFor();
    await rmPage.waitForTimeout(200);
    const rmStart = Date.now();
    await rmPage.keyboard.press("Escape");
    while (Date.now() - rmStart < 5000 && (await rmPage.getByRole("button", {name:"对话框确认", exact:true}).count()) > 0) {
      await rmPage.waitForTimeout(25);
    }
    const rmCloseMs = Date.now() - rmStart;
    assert.equal(await rmPage.getByRole("button", {name:"对话框确认", exact:true}).count(), 0,
      "reduced motion unmounts dialog without lingering exit nodes (took " + rmCloseMs + "ms)");
    assert.ok(rmCloseMs < 1800, "reduced motion closes promptly, took " + rmCloseMs + "ms");
    hits.reducedMotionCloseMs = rmCloseMs;
    assert.match(await rmPage.locator("body").ariaSnapshot(), /dlg open=false\/false dis=1\/0/);
    await rmPage.close();
    hits.reducedMotionImmediateUnmount = 1;
  }

  assert.deepEqual(errors, [], "page errors");
  console.log("PASS overlays-focus " + JSON.stringify(hits));
} finally {
  await browser.close();
}
