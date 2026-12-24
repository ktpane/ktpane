// G2-01..04, G2-06 independent consumer checks for group focus, gates, RTL and IME guards.
import assert from "node:assert/strict";
import {createRequire} from "node:module";
const {chromium} = createRequire(import.meta.url)("playwright");
const url = new URL(process.argv[2]);
assert.match(url.origin, /^http:\/\/127\.0\.0\.1:\d+$/);
const browser = await chromium.launch();
const hits = {};
try {
  const page = await browser.newPage({viewport:{width:1000,height:900}});
  page.setDefaultTimeout(7000);
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.route("**/*", r => new URL(r.request().url()).origin === url.origin ? r.continue() : r.abort());
  await page.routeWebSocket("ws://**/*", ws => ws.close());
  await page.goto(url.href);
  await page.waitForFunction(() => window.ktpaneReady === true, null, {timeout:20000});

  const tree = () => page.locator("body").ariaSnapshot();
  const until = async (pattern, label) => {
    for (let i = 0; i < 90; i++) {
      if (pattern.test(await tree())) return;
      await page.waitForTimeout(60);
    }
    throw Error("until failed " + label + " " + pattern + "\n" + (await tree()).slice(0, 2200));
  };
  const boxInView = async loc => {
    for (let i = 0; i < 40; i++) {
      const b = await loc.boundingBox().catch(() => null);
      if (b && b.width > 0 && b.height > 0 && b.y >= 2 && b.y + b.height <= 898 && b.x >= 0 && b.x + b.width <= 1000) return b;
      const wx = b ? Math.max(30, Math.min(970, b.x + b.width / 2)) : 500;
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
  const pressKeys = async (keys, gap = 180) => {
    for (const k of keys) {
      await page.keyboard.press(k);
      await page.evaluate(() => new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r))));
      await page.waitForTimeout(gap);
    }
  };
  const num = async re => {
    const t = await tree();
    const m = t.match(re);
    assert.ok(m, "missing match " + re + " in " + t.slice(0, 1400));
    return m.slice(1).map(Number);
  };
  const outerStats = async () => {
    const t = await tree();
    const m = t.match(/outerKeys=(\d+) outerArrows=(\d+) outerEsc=(\d+)/);
    assert.ok(m);
    return {keys:Number(m[1]), arrows:Number(m[2]), esc:Number(m[3])};
  };

  // 1. Focus gate refusal: key consumed, focus stays on origin item (verified via Enter activation).
  await clickRole("甲页", "tab");
  await until(/gate last=\S+ sel=0 calls=1/, "gate tab clicked");
  const k0 = (await outerStats()).keys;
  await page.keyboard.press("ArrowRight");
  await until(/gate last=乙页 sel=0 calls=1/, "gate refused next item");
  assert.equal((await outerStats()).keys, k0, "refused arrow key consumed by group");
  await page.keyboard.press("Enter");
  await until(/gate last=乙页 sel=0 calls=2/, "Enter activates origin tab after refused arrow -> focus stayed on 甲页");
  assert.match(await tree(), /gate last=乙页 sel=0 calls=2/);
  await page.keyboard.press("End");
  await until(/gate last=丙页 sel=2 calls=3/, "gate allows End to 丙页 and onSelect fires after focus request");
  hits.gateRefusalAndKey = 1;

  // 2. Automatic vs Manual activation.
  await clickRole("自动一", "tab");
  await until(/tabs auto=0\/\d+ man=/, "auto tab 0 clicked");
  const aCalls0 = (await tree()).match(/tabs auto=0\/(\d+)/)[1];
  await page.keyboard.press("ArrowRight");
  await until(new RegExp("tabs auto=1/" + (Number(aCalls0) + 1) + " "), "auto arrow moves focus and selects");
  await clickRole("手动一", "tab");
  await until(/man=0\/\d+/, "manual tab 0 clicked");
  const mCalls0 = (await tree()).match(/man=0\/(\d+)/)[1];
  await page.keyboard.press("ArrowRight");
  await page.waitForTimeout(150);
  assert.match(await tree(), new RegExp("man=0/" + mCalls0 + "\\b"), "manual arrow does not select");
  await page.keyboard.press("Enter");
  await until(new RegExp("man=1/" + (Number(mCalls0) + 1) + "\\b"), "manual Enter selects the tab that received focus");
  hits.autoVsManual = 1;

  // 3. RadioGroup horizontal only (vertical arrows pass through), duplicate labels by index key.
  await clickRole("无线甲", "radio");
  await until(/radio sel=0 /);
  const oa0 = (await outerStats()).arrows;
  await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(120);
  assert.equal((await outerStats()).arrows, oa0 + 1, "RadioGroup passes vertical arrows through");
  assert.match(await tree(), /radio sel=0 /);
  await page.keyboard.press("ArrowRight");
  await until(/radio sel=1 /);

  const dupRadios = page.getByRole("radio", {name:"同名", exact:true});
  assert.equal(await dupRadios.count(), 2);
  await clickLoc(dupRadios.nth(0));
  await until(/dup=0\/1/);
  await page.keyboard.press("ArrowRight");
  await until(/dup=1\/2/, "ArrowRight moves to second 同名 via Int key 1");
  await page.keyboard.press("ArrowRight");
  await until(/dup=2\/3/, "ArrowRight moves to 第三");
  hits.radioAndDuplicateKeys = 1;

  // 4. Multi-select ToggleGroup is horizontal: Left/Right move focus without toggling, Space toggles.
  await clickRole("多选一", "checkbox");
  await clickRole("多选一", "checkbox");
  await until(/tg set=0 calls=2/);
  const tOuter = await outerStats();
  await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(120);
  assert.equal((await outerStats()).arrows, tOuter.arrows + 1, "horizontal ToggleGroup passes ArrowDown through");
  await page.keyboard.press("ArrowRight");
  await page.waitForTimeout(120);
  assert.match(await tree(), /tg set=0 calls=2/, "multiple ToggleGroup arrow moves focus without changing selection");
  await page.keyboard.press("Space");
  await until(/tg set=0,1 calls=3/, "Space toggles the item that ArrowRight focused (多选二)");
  hits.multiToggleGroup = 1;

  // 5. ButtonGroup skips disabled, wraps; Enter proves where focus landed and arrows never click.
  await clickRole("钮一");
  await until(/bg last=0 calls=1/);
  await page.keyboard.press("ArrowRight");
  await page.waitForTimeout(100);
  assert.match(await tree(), /bg last=0 calls=1/, "arrow must not click ButtonGroup item");
  await page.keyboard.press("Enter");
  await until(/bg last=2 calls=2/, "ArrowRight skipped disabled 钮二禁 and focused 钮三");
  await page.keyboard.press("ArrowRight"); // wrap from last to first
  await page.waitForTimeout(160);
  await page.keyboard.press("Enter");
  await until(/bg last=0 calls=3/, "ButtonGroup wraps from last back to 钮一");
  hits.buttonGroup = 1;

  // Steps: boundaries consumed, single item never re-selects on arrows, disabled skipped, narrow vertical.
  await clickRole("1 唯一步");
  await until(/steps one=0\/1 /);
  const sKeys0 = (await outerStats()).keys;
  await page.waitForTimeout(200);
  await pressKeys(["ArrowRight", "End", "ArrowLeft", "Home"], 220);
  await page.waitForTimeout(200);
  assert.match(await tree(), /steps one=0\/1 /, "single step arrow/Home/End must not call onSelect");
  assert.equal((await outerStats()).keys, sKeys0, "single step boundary keys all consumed (outer sees 0 new keys)");
  await page.keyboard.press("Enter");
  await until(/steps one=0\/2 /, "focus still on single step, explicit Enter calls onSelect once");

  await clickRole("1 第一步");
  await until(/multi=0 log=0,/);
  await page.keyboard.press("ArrowRight");
  await until(/multi=2 log=0,2,/, "ArrowRight skips disabled index 1");
  await page.waitForTimeout(150);
  await pressKeys(["ArrowRight", "End"], 160);
  await page.waitForTimeout(200);
  assert.match(await tree(), /multi=2 log=0,2,/, "at end wrap=false stops without calling onSelect again");
  await page.keyboard.press("Home");
  await until(/multi=0 log=0,2,0,/, "Home returns to first enabled");

  await clickRole("1 窄一");
  const na0 = (await outerStats()).arrows;
  await page.keyboard.press("ArrowRight");
  await page.waitForTimeout(120);
  assert.match(await tree(), /narrow=0/, "narrow stacked steps do not respond to ArrowRight");
  assert.equal((await outerStats()).arrows, na0 + 1, "narrow stacked steps pass ArrowRight through");
  await page.keyboard.press("ArrowDown");
  await until(/narrow=1/, "narrow stacked steps respond to ArrowDown");
  await page.keyboard.press("ArrowUp");
  await until(/narrow=0/, "narrow stacked steps ArrowUp returns");

  for (const n of ["1 禁甲", "2 禁乙"]) {
    const b = page.getByRole("button", {name:n, exact:true}).first();
    assert.equal(await b.isDisabled(), true);
    await clickLoc(b);
  }
  assert.match(await tree(), /dis=0/);
  hits.stepsBoundaries = 1;

  // Menus: all-disabled and empty disabled; Esc returns focus to enabled trigger (ArrowDown reopens).
  for (const name of ["全禁菜单", "空菜单"]) {
    const m = page.getByRole("button", {name, exact:true});
    assert.equal(await m.isDisabled(), true, name + " disabled trigger");
    await clickLoc(m);
    assert.equal(await page.getByRole("button", {name:"禁项一", exact:true}).count(), 0);
  }
  await clickRole("可用菜单");
  await page.getByRole("button", {name:"菜单一", exact:true}).waitFor();
  await page.keyboard.press("Escape");
  for (let i = 0; i < 60 && (await page.getByRole("button", {name:"菜单一", exact:true}).count()) > 0; i++) await page.waitForTimeout(60);
  assert.equal(await page.getByRole("button", {name:"菜单一", exact:true}).count(), 0);
  await page.keyboard.press("ArrowDown"); // only opens if focus returned to trigger
  await page.getByRole("button", {name:"菜单一", exact:true}).waitFor({timeout:3000});
  await page.keyboard.press("Escape");
  for (let i = 0; i < 60 && (await page.getByRole("button", {name:"菜单一", exact:true}).count()) > 0; i++) await page.waitForTimeout(60);
  assert.equal(await page.getByRole("button", {name:"菜单一", exact:true}).count(), 0);
  hits.menusEmptyDisabled = 1;

  // 6. Dynamic reorder and deletion: focus follows stable key (Manual tabs let focus be read by Enter).
  await clickRole("延时重排组");
  await clickRole("动乙", "tab");
  assert.match(await tree(), /dyn items=动甲,动乙,动丙,动丁 /, "focus placed on pre-reorder 动乙 BEFORE 2.5s timer fires");
  await until(/dyn items=动丙,动丁,动乙,动甲/, "items reordered");
  await page.waitForTimeout(400);
  await page.keyboard.press("Enter"); // activates whichever tab currently holds focus
  await until(/dyn items=动丙,动丁,动乙,动甲 sel=2/, "focus followed 动乙 to its new index 2 after reorder (not stale index 1)");
  assert.match(await tree(), /tab "动乙" \[selected\]/);
  await clickRole("延时删除聚焦项");
  await clickRole("动乙", "tab");
  assert.match(await tree(), /dyn items=动丙,动丁,动乙,动甲 /, "focused 动乙 still present before delete timer fires");
  await until(/dyn items=动丙,动丁,动甲 /, "focused item 动乙 removed");
  await page.waitForTimeout(450);
  assert.deepEqual(errors, [], "deleting focused item never throws");
  // Stale activeKeys counterexample: from surviving 动丁 (index 1), ArrowRight must reach 动甲 (new index 2),
  // not deleted 动乙 (old index 2 -> request fails -> Enter would select 动丁 at index 1).
  await clickRole("动丁", "tab");
  await page.waitForTimeout(200);
  await page.keyboard.press("ArrowRight");
  await page.waitForTimeout(250);
  await page.keyboard.press("Enter");
  await until(/dyn items=动丙,动丁,动甲 sel=2 /, "activeKeys refreshed after deletion: 动丁 ArrowRight reaches 动甲 at index 2");
  hits.dynamicReorderRemove = 1;

  // 7. RTL physical vs logical arrows.
  await clickRole("右甲", "tab");
  await until(/rtlTab=0/);
  await page.keyboard.press("ArrowLeft");
  await until(/rtlTab=1/, "RTL physical ArrowLeft advances to next logical tab");
  await page.keyboard.press("ArrowRight");
  await until(/rtlTab=0/, "RTL physical ArrowRight moves back");
  await page.keyboard.press("End");
  await until(/rtlTab=2/);
  await page.keyboard.press("Home");
  await until(/rtlTab=0/);
  hits.rtlTabs = 1;

  // 8. PaneChoiceCards axes.
  await clickRole("卡甲", "radio");
  await until(/cc=0 /);
  const ca0 = (await outerStats()).arrows;
  await page.keyboard.press("ArrowRight");
  await page.waitForTimeout(120);
  assert.match(await tree(), /cc=0 /, "vertical ChoiceCards passes ArrowRight through");
  assert.equal((await outerStats()).arrows, ca0 + 1);
  await page.keyboard.press("ArrowDown");
  await until(/cc=1 /);

  await clickRole("预甲", "radio");
  await until(/ccP=0\b/);
  await page.keyboard.press("ArrowRight");
  await until(/ccP=1\b/);
  hits.choiceCardsAxes = 1;

  // 9. Composition guard: keys pass through unconsumed while composing, resume after compositionend.
  await clickRole("自动一", "tab");
  await until(/tabs auto=0\//, "auto tab at 0 before composition");
  const before = await outerStats();
  const autoCallsBefore = (await tree()).match(/tabs auto=0\/(\d+)/)[1];
  const compOn = await page.evaluate(() => {
    document.body.dispatchEvent(new CompositionEvent("compositionstart", {bubbles:true, composed:true}));
    return !!window.ktpaneInput?.composing;
  });
  assert.equal(compOn, true);
  await pressKeys(["ArrowRight", "End", "Escape"], 160);
  await page.waitForTimeout(300);
  {
    const s = await outerStats();
    assert.equal(s.keys, before.keys + 3, "all 3 keys pass through during composition");
    assert.equal(s.arrows, before.arrows + 1);
    assert.equal(s.esc, before.esc + 1, "Esc bubbles to outer during composition");
    assert.match(await tree(), new RegExp("tabs auto=0/" + autoCallsBefore + "\\b"), "selection unchanged during composition");
  }
  const compOff = await page.evaluate(() => {
    document.body.dispatchEvent(new CompositionEvent("compositionend", {bubbles:true, composed:true}));
    return !!window.ktpaneInput?.composing;
  });
  assert.equal(compOff, false);
  await page.keyboard.press("ArrowRight");
  await until(/tabs auto=1\//, "arrow navigation resumes after compositionend");
  hits.imeCompositionGuard = 1;

  assert.deepEqual(errors, [], "page errors");
  console.log("PASS groups " + JSON.stringify(hits));
} finally {
  await browser.close();
}
