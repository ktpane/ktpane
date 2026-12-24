// G3-04 hover tooltip / hover card / nav rail hint lifecycle: quick pass, card entry keep-open, Esc & suppression.
import assert from "node:assert/strict";
import {createRequire} from "node:module";
const {chromium} = createRequire(import.meta.url)("playwright");
const url = new URL(process.argv[2]);
assert.match(url.origin, /^http:\/\/127\.0\.0\.1:\d+$/);
const browser = await chromium.launch();
const hits = {};
try {
  const page = await browser.newPage({viewport: {width: 1280, height: 900}});
  page.setDefaultTimeout(8000);
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.route("**/*", r => new URL(r.request().url()).origin === url.origin ? r.continue() : r.abort());
  await page.routeWebSocket("ws://**/*", ws => ws.close());
  await page.goto(url.href);
  await page.waitForFunction(() => window.ktpaneReady === true, null, {timeout: 20000});

  const tree = () => page.locator("body").ariaSnapshot();
  const countSub = async s => (await tree()).split(s).length - 1;
  const escCount = async () => Number((await tree()).match(/hoverEsc=(\d+)/)[1]);
  const until = async (re, label, tries = 100) => {
    for (let i = 0; i < tries; i++) {
      if (re.test(await tree())) return;
      await page.waitForTimeout(50);
    }
    throw Error("until failed " + label + " " + re);
  };
  const untilCount = async (s, n, label, tries = 100) => {
    for (let i = 0; i < tries; i++) {
      if ((await countSub(s)) === n) return;
      await page.waitForTimeout(50);
    }
    throw Error(`untilCount failed ${label}: "${s}" expected ${n}, got ${await countSub(s)}`);
  };
  const park = async () => {
    await page.mouse.move(1250, 30);
    await page.waitForTimeout(120);
  };
  const roleBox = async (name, role = "button") => {
    const loc = page.getByRole(role, {name, exact: true}).first();
    const b = await loc.boundingBox();
    assert.ok(b && b.width > 0 && b.height > 0, name + " visible");
    return b;
  };
  // Compose Web hoverable reacts to Enter/Exit only; a single long jump may arrive as Move,
  // so enter the target and nudge 3px inside it to deterministically deliver hover entry.
  const moveToBox = async b => {
    await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2);
    await page.waitForTimeout(30);
    await page.mouse.move(Math.min(b.x + b.width - 8, b.x + b.width / 2 + 3), Math.min(b.y + b.height - 6, b.y + b.height / 2), {steps: 2});
    await page.waitForTimeout(25);
  };
  // Frame-spaced path from outside-left into target so Skiko/Compose processes multiple distinct Move
  // positions across animation frames (tiny 2px nudges 30ms apart can coalesce into one frame event).
  const hoverOpen = async (name, role, sub, expectedCount = 1) => {
    for (let attempt = 0; attempt < 4; attempt++) {
      const bb = await roleBox(name, role);
      const cx = bb.x + bb.width / 2, cy = bb.y + bb.height / 2;
      await page.mouse.move(Math.max(4, bb.x - 24), cy);
      await page.waitForTimeout(60);
      await page.mouse.move(bb.x + 10, cy);
      await page.waitForTimeout(60);
      await page.mouse.move(cx, cy, {steps: 3});
      await page.waitForTimeout(60);
      await page.mouse.move(cx + 5, cy - 2, {steps: 2});
      for (let t = 0; t < 45; t++) {
        if ((await countSub(sub)) === expectedCount) return;
        await page.waitForTimeout(50);
      }
    }
    throw Error("hoverOpen failed for " + name + " -> " + sub);
  };
  const clickRole = async (name, role = "button") => {
    const b = await roleBox(name, role);
    await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2);
    await page.waitForTimeout(60);
    await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2, {delay: 40});
    await page.waitForTimeout(200);
  };

  await park();

  // 1. PaneTooltip quick hover pass does not open.
  await moveToBox(await roleBox("提示甲"));
  await page.waitForTimeout(50);
  await park();
  await page.waitForTimeout(520);
  assert.equal(await countSub("气泡正文甲"), 0, "fast pass (<120ms) never shows tooltip after 520ms");
  hits.tooltipQuickPassIgnored = 1;

  // 2. PaneTooltip keyboard focus (Tab from 提示前置按钮 with mouse parked away) shows tooltip; Esc consumes once then passes.
  await clickRole("提示前置按钮");
  await park();
  await page.keyboard.press("Tab");
  await untilCount("气泡正文甲", 1, "tooltip appears from keyboard focus alone");
  const escT0 = await escCount();
  await page.keyboard.press("Escape");
  await untilCount("气泡正文甲", 0, "Esc dismisses shown tooltip");
  await page.waitForTimeout(200);
  assert.equal(await escCount(), escT0, "Esc dismissing visible tooltip is consumed (outer hoverEsc unchanged)");
  await page.waitForTimeout(600);
  assert.equal(await countSub("气泡正文甲"), 0, "tooltip stays suppressed while trigger remains focused");
  await page.keyboard.press("Escape");
  await until(new RegExp(`hoverEsc=${escT0 + 1}\\b`), "second Esc passes through after tooltip dismissed");
  hits.tooltipEscConsumeAndSuppress = 1;

  // 3. PaneTooltip pending Esc passes through and does not cancel pending timer.
  await clickRole("提示前置按钮"); // move focus to previous button (resets suppressed once tooltip unfocused)
  await park();
  await page.waitForTimeout(300);
  assert.equal(await countSub("气泡正文甲"), 0);
  await page.keyboard.press("Tab");
  await until(/提示甲/, "page ready");
  const escP0 = await escCount();
  assert.equal(await countSub("气泡正文甲"), 0, "tooltip still pending right after Tab (before 400ms)");
  await page.keyboard.press("Escape");
  await until(new RegExp(`hoverEsc=${escP0 + 1}\\b`), "pending Esc passes through to outer handler");
  await untilCount("气泡正文甲", 1, "pending tooltip timer was not cancelled by Esc -> still appears");
  await page.keyboard.press("Escape"); // dismiss shown tooltip cleanly and move focus away
  await untilCount("气泡正文甲", 0, "cleanup hide tooltip");
  await clickRole("提示前置按钮");
  await park();
  await page.waitForTimeout(250);
  hits.tooltipPendingEscPassThrough = 1;

  // 4. PaneHoverCard quick pass, real hover, entering card content keeps it open, Esc consumes once then passes.
  await moveToBox(await roleBox("悬停卡甲"));
  await page.waitForTimeout(50);
  await park();
  await page.waitForTimeout(450);
  assert.equal(await countSub("悬停卡正文一"), 0, "hover card quick pass (<250ms delay) never opens");
  await hoverOpen("悬停卡甲", "button", "悬停卡正文一");
  const cardTextBox = await page.getByText("悬停卡正文一", {exact: true}).boundingBox();
  assert.ok(cardTextBox && cardTextBox.width > 0, "card content text has screen box");
  await page.mouse.move(cardTextBox.x + cardTextBox.width / 2, cardTextBox.y + cardTextBox.height / 2, {steps: 4});
  await page.waitForTimeout(700);
  assert.equal(await countSub("悬停卡正文一"), 1, "moving pointer into hover card content keeps card open");

  // Focus trigger (already hovered) so Esc routes through trigger's hintEscape.
  await clickRole("悬停卡甲");
  assert.equal(await countSub("悬停卡正文一"), 1, "card still open on trigger focus");
  const escC0 = await escCount();
  await page.keyboard.press("Escape");
  await untilCount("悬停卡正文一", 0, "Esc closes hovered+focused hover card");
  await page.waitForTimeout(200);
  assert.equal(await escCount(), escC0, "Esc closing visible hover card consumed once");
  await page.waitForTimeout(650); // still hovered and focused
  assert.equal(await countSub("悬停卡正文一"), 0, "hover card does not reopen after Esc while still hovered/focused");
  await page.keyboard.press("Escape");
  await until(new RegExp(`hoverEsc=${escC0 + 1}\\b`), "second Esc after hover card closed passes through");
  await park();
  await page.keyboard.press("Tab");
  await page.waitForTimeout(320); // leave active -> 180ms closeDelay resets suppressed
  hits.hoverCardKeepOpenEscSuppress = 1;

  // 5. Trigger-slot PaneHoverCard overload:
  //    - keyboard focus keeps card open after pointer leaves;
  //    - Tab dismisses card AND is NOT consumed (moves focus to 轨道前置按钮, Enter clicks it);
  //    - non-Escape key (ArrowDown) does NOT dismiss card; Escape dismisses once then next Esc passes through.
  await clickRole("提示前置按钮");
  await park();
  await page.waitForTimeout(400);
  await untilCount("自定义卡正文", 0, "cleanup: custom hover card closed before step 5");
  await clickRole("自定义悬停触发");
  await park();
  await untilCount("自定义卡正文", 1, "focus opens custom hover card");
  await page.waitForTimeout(500);
  assert.equal(await countSub("自定义卡正文"), 1, "pointer leave does NOT close card while trigger keeps keyboard focus");
  hits.hoverCardFocusRetainsOpen = 1;
  await page.keyboard.press("Tab"); // Escape-only dismiss: Tab must NOT be swallowed by hintEscape
  await untilCount("自定义卡正文", 0, "Tab closes custom hover card via leave-active path");
  await page.keyboard.press("Enter"); // focus should now be on 轨道前置按钮
  await until(/tabTarget=1\b/, "Tab moved focus from hover card trigger to 轨道前置按钮 (Tab not consumed)");
  hits.hoverCardTabClosesAndMovesFocus = 1;

  // Shift+Tab back onto custom trigger -> refocus shows card again (suppressed was cleared when active became false).
  await page.keyboard.press("Shift+Tab");
  await untilCount("自定义卡正文", 1, "Shift+Tab refocus reopens custom hover card after suppression reset");
  await page.keyboard.press("ArrowDown"); // non-Escape key must neither dismiss nor get eaten as Escape
  await page.waitForTimeout(450);
  assert.equal(await countSub("自定义卡正文"), 1, "ArrowDown on trigger does NOT dismiss hover card (Escape-only escape)");
  const escH5 = await escCount();
  await page.keyboard.press("Escape"); // Escape dismisses shown hover card (consumed once)
  await untilCount("自定义卡正文", 0, "Escape dismisses shown custom hover card");
  await page.waitForTimeout(200);
  assert.equal(await escCount(), escH5, "Escape closing shown hover card consumed once");
  await page.keyboard.press("Escape"); // now hidden -> passes through
  await until(new RegExp(`hoverEsc=${escH5 + 1}\\b`), "second Escape after hover card closed passes through");
  hits.hoverCardEscapeOnlyAndConsume = 1;

  // 5b. Pure pointer hover opens and leaving closes after closeDelay (no keyboard focus on trigger).
  await clickRole("提示前置按钮");
  await park();
  await page.waitForTimeout(300);
  await hoverOpen("自定义悬停触发", "button", "自定义卡正文");
  await park();
  await untilCount("自定义卡正文", 0, "custom trigger hover card closes after leave + closeDelay");
  await page.waitForTimeout(250);
  hits.hoverCardCustomTriggerSlot = 1;

  // 6. PaneNavRail (showLabels=false): keyboard focus sets hintTarget -> 400ms timer. Pending Esc passes through (not consumed);
  //    shown Esc is consumed by rail item Box and clears hintTarget so hint stays closed while focus stays; next Esc passes through.
  await clickRole("轨道前置按钮"); // focus directly before the rail so Tab focuses 收件箱 item
  await park();
  await page.waitForTimeout(300);
  assert.equal(await countSub("收件箱"), 1);
  const escR0 = await escCount();
  await page.keyboard.press("Tab"); // focuses 收件箱 tab -> FocusInteraction.Focus sets hintTarget=0 (400ms timer starts now)
  assert.equal(await countSub("收件箱"), 1, "rail hint still pending right after Tab (before 400ms)");
  await page.keyboard.press("Escape");
  await until(new RegExp(`hoverEsc=${escR0 + 1}\\b`), "rail pending Esc passes through to outer handler");
  await untilCount("收件箱", 2, "rail hint 400ms timer still fires after pending Esc (hint appears)");
  const escR1 = await escCount();
  await page.keyboard.press("Escape"); // now hint == 0 && hintTarget == 0 -> rail Box consumes and sets hintTarget=-1
  await untilCount("收件箱", 1, "second Esc dismisses shown rail hint");
  await page.waitForTimeout(200);
  assert.equal(await escCount(), escR1, "shown rail hint Esc is consumed by rail (outer hoverEsc unchanged)");
  await page.waitForTimeout(650); // keyboard focus still on 收件箱 item 0
  assert.equal(await countSub("收件箱"), 1, "rail hint does not reopen while focus stays on item after Esc dismissal");
  await page.keyboard.press("Escape"); // hint == -1 -> not consumed by rail
  await until(new RegExp(`hoverEsc=${escR1 + 1}\\b`), "subsequent Esc passes through when rail hint hidden");
  hits.railHintEscLayering = 1;

  // 7. Rail hover-only behaviour: leaving hovered item must not reopen hint for previously focused item;
  //    quick hover pass ignored; leave/re-enter recovers after 400ms.
  await hoverOpen("收件箱", "tab", "收件箱", 2); // pointer enters item 0 (still focused) -> hintTarget=0 again
  hits.railReenterShowsHint = 1;
  await hoverOpen("已发送", "tab", "已发送", 2); // hover moves to item 1: hintTarget=1
  await park(); // leave item 1: hintTarget=-1 (keyboard focus on item 0 must NOT reopen hint 0)
  await untilCount("已发送", 1, "leaving item 1 hides hint 1");
  await page.waitForTimeout(500);
  assert.equal(await countSub("收件箱"), 1, "leaving hovered item 1 does not reopen hint for still-focused item 0");
  hits.railLeaveHoverDoesNotReopenFocusedHint = 1;

  // Pure hover with focus outside rail: quick pass ignored, full hover shows, leave hides.
  await clickRole("提示前置按钮");
  await park();
  await page.waitForTimeout(350);
  assert.equal(await countSub("收件箱"), 1);
  // Quick pass: enter item then leave within ~140ms (< 400ms delay).
  const bQuick = await roleBox("已发送", "tab");
  await page.mouse.move(bQuick.x + bQuick.width / 2, bQuick.y + bQuick.height / 2);
  await page.waitForTimeout(40);
  await page.mouse.move(bQuick.x + bQuick.width / 2 + 4, bQuick.y + bQuick.height / 2);
  await page.waitForTimeout(40);
  await park();
  await page.waitForTimeout(550);
  assert.equal(await countSub("已发送"), 1, "rail quick hover pass (<400ms) does not show hint");
  await hoverOpen("收件箱", "tab", "收件箱", 2);
  await park();
  await untilCount("收件箱", 1, "moving pointer away hides rail hint");
  hits.railHoverPassAndRecovery = 1;

  assert.deepEqual(errors, [], "page errors");
  console.log("PASS hover-hints " + JSON.stringify(hits));
} finally {
  await browser.close();
}
