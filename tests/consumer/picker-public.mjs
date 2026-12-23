// Public-API-only emoji picker family check. Build a fresh minimal app with
// tests/consumer/PickerPublic.kt as its sole App.kt, then serve it on loopback.
import {createRequire} from "node:module";
import assert from "node:assert/strict";
import {createHash} from "node:crypto";

const base = new URL(process.argv[2]);
const origin = base.origin;
assert.match(origin, /^http:\/\/(127\.0\.0\.1|localhost):\d+$/);
const {chromium} = createRequire(import.meta.url)("playwright");
const browser = await chromium.launch();
const passed = [];

try {
  const page = await browser.newPage({viewport: {width: 1280, height: 900}});
  const errors = [], external = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.route("**/*", route => {
    if (new URL(route.request().url()).origin === origin) return route.continue();
    external.push(route.request().url());
    return route.abort();
  });

  const wait = ms => page.waitForTimeout(ms);
  const tree = () => page.locator("body").ariaSnapshot();
  const roleCount = (role, name) => page.getByRole(role, {name, exact: typeof name === "string"}).count();
  const expectMatch = async (re, label, timeout = 12000) => {
    const end = Date.now() + timeout;
    while (Date.now() < end) {
      const snap = await tree();
      if (re.test(snap)) return;
      await wait(60);
    }
    assert.fail("Timeout waiting for " + (label || String(re)) + "\n" + (await tree()).slice(0, 2000));
  };
  const waitRoleCount = async (role, name, expected, timeout = 8000) => {
    const end = Date.now() + timeout;
    while (Date.now() < end) {
      if ((await roleCount(role, name)) === expected) return;
      await wait(50);
    }
    assert.equal(await roleCount(role, name), expected, "Expected " + expected + " " + role + " " + name);
  };
  const expectAbsent = async (re, label, timeout = 6000) => {
    const end = Date.now() + timeout;
    while (Date.now() < end) {
      if (!re.test(await tree())) return;
      await wait(60);
    }
    assert.fail("Expected absence of " + (label || String(re)));
  };
  const boxOf = async (role, name, index = 0) => {
    const box = await page.getByRole(role, {name, exact: typeof name === "string"})
      .nth(index).boundingBox({timeout: 5000});
    assert(box?.width && box.height, "Missing hit box for " + String(name));
    return box;
  };
  const tap = async (role, name, index = 0) => {
    const b = await boxOf(role, name, index);
    await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2, {delay: 45});
    await wait(200);
  };
  const pressBtn = (name, index = 0) => tap("button", name, index);
  const key = async k => {
    await page.keyboard.press(k, {delay: 35});
    await wait(220);
  };
  const stableBox = async (name, role = "button") => {
    let prev = null;
    for (let i = 0; i < 25; i++) {
      const b = await boxOf(role, name);
      if (prev && Math.abs(b.x - prev.x) < 1 && Math.abs(b.y - prev.y) < 1) return b;
      prev = b;
      await wait(60);
    }
    throw Error("Cell did not settle: " + name);
  };
  const backingTexts = () => page.locator(".compose-backing-field").allTextContents();
  const setSearch = async (placeholder, term) => {
    const tb = page.getByRole("textbox", {name: placeholder, exact: true}).first();
    const b = await tb.boundingBox({timeout: 5000});
    assert(b, "Missing search field " + placeholder);
    await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2, {delay: 45});
    await wait(160);
    await page.keyboard.press("ControlOrMeta+a");
    await page.keyboard.press("Backspace");
    await wait(120);
    if (term) await page.keyboard.insertText(term);
    // CMP batches DOM input on an animation-frame checkpoint before applying TextFieldState.
    const end = Date.now() + 6000;
    let applied = false;
    while (Date.now() < end) {
      const texts = (await backingTexts()).map(t => t.replace(/\n$/, ""));
      if (texts.some(t => t === term)) { applied = true; break; }
      await wait(50);
    }
    assert(applied, "Backing field did not receive query " + term);
    await wait(380);
  };
  const textDigest = async b => {
    await page.mouse.move(1200, 20);
    await wait(420);
    const buf = await page.screenshot({clip: {x: b.x, y: b.y, width: b.width, height: b.height}});
    return createHash("sha256").update(buf).digest("hex");
  };
  const nav = async label => {
    await pressBtn(label);
    await expectMatch(new RegExp("当前页 " + label), label);
    await wait(250);
  };

  await page.goto(base.href);
  await page.waitForFunction(() => window.ktpaneReady);
  await expectMatch(/索引规模 3944\/9\/1931/, "initial index page");
  await wait(800);

  // 1. Index, state and exact sequence replacement (public PaneEmojiIndex / PaneEmojiState only).
  await expectMatch(/初态 2\/🏼\/🎉,🚀/, "initial tone and dedup recent");
  await expectMatch(/条目解析 女程序员\/👩🏽‍💻\/👩‍💻/, "entryFor resolves base and real variants");
  await expectMatch(/非肤色 🇨🇳\/false/, "non-tone glyph never gets tone suffix");
  await expectMatch(/索引搜索 👩‍💻\/family数30\/首族名家庭: 男人女人男孩/, "index search and 30 family bases");
  await pressBtn("设五档肤色");
  await expectMatch(/当前肤色 5\/🏿/, "setTone(5)");
  await pressBtn("按字符串设肤色");
  await expectMatch(/当前肤色 2\/🏼/, "setSkinTone maps tone string to index 2");
  await pressBtn("清肤色");
  await expectMatch(/当前肤色 0\/null/, "setSkinTone(null) restores index 0");
  await pressBtn("灌40条最近");
  await expectMatch(/最近统计 32\/g39\/g8/, "record caps recent at 32 newest");
  await pressBtn("清空最近");
  await expectMatch(/最近统计 0\/空\/空/, "clearRecent empties list");
  passed.push({step: "index-state", items: 3944, groups: 9, baseItems: 1931, familyHits: 30});

  // 2. Panel overload: custom toneLabels, controlled recent override, snapshot stability, tone glyph.
  await nav("页面板");
  assert.equal(await roleCount("tab", "固定最近"), 1);
  assert.equal(await roleCount("tab", "常用"), 0, "custom recentLabel replaces default popular tab when recent non-empty");
  for (const label of ["肤A", "肤B", "肤C", "肤D", "肤E", "肤F"]) {
    assert.equal(await roleCount("radio", label), 1, "missing custom tone radio " + label);
  }
  const rocket0 = await stableBox("火箭");
  const pop0 = await stableBox("拉炮彩带");
  assert(Math.abs(rocket0.y - pop0.y) < 3 && rocket0.x < pop0.x,
    "controlled recent override must place 🚀 before 🎉 despite initialRecent=[🎉]", {rocket0, pop0});
  await pressBtn("拉炮彩带");
  await expectMatch(/面板选择 🎉\/次数1\/肤色0/, "cell click selects");
  const pop1 = await boxOf("button", "拉炮彩带");
  const rocket1 = await boxOf("button", "火箭");
  assert(Math.abs(pop1.x - pop0.x) < 1 && Math.abs(rocket1.x - rocket0.x) < 1, "recent snapshot must not shift under pointer");
  await tap("radio", "肤D");
  await expectMatch(/面板选择 🎉\/次数1\/肤色3/, "custom radio 肤D sets toneIndex 3");
  await setSearch("面板搜索", "woman technologist");
  await stableBox("女程序员");
  await key("Enter");
  // toneIndex 3 selects slot 3 (medium skin tone 🏽), matching IndexPage glyph(3) = 👩🏽‍💻.
  await expectMatch(/面板选择 👩🏽‍💻\/次数2\/肤色3/, "Enter selects toned variant with toneIndex 3");
  await expectMatch(/面板记录 👩🏽‍💻/, "state.recent records exact selected sequence");
  await key("Escape");
  assert.equal(await roleCount("button", "清除搜索"), 0, "Escape clears panel query");
  assert.equal(await roleCount("textbox", "面板搜索"), 1, "inline panel must not close on Escape without onRequestClose");
  passed.push({step: "panel", customTones: 6, controlledRecent: "🚀,🎉,👍", tonedGlyph: "👩🏽‍💻"});

  // 3. Popups and button: continuous mouse+keyboard insert, layered Esc, focus restoration by Enter.
  await nav("页弹层");
  assert.equal(await roleCount("textbox", "弹层搜索"), 0);
  await pressBtn("弹层锚点");
  await expectMatch(/弹层状态 开\/连续\/宿主次数0/, "popup opened via anchor");
  await waitRoleCount("textbox", "弹层搜索", 1);

  // Search backing input is focused inside the popup layer.
  await page.waitForFunction(() => {
    const sr = document.querySelector("compose-component")?.firstElementChild?.shadowRoot;
    return sr?.activeElement?.classList?.contains("compose-backing-field");
  }, null, {timeout: 6000});

  await setSearch("弹层搜索", "party popper");
  const popCell = await stableBox("拉炮彩带");
  await page.mouse.click(popCell.x + popCell.width / 2, popCell.y + popCell.height / 2, {delay: 45});
  await expectMatch(/弹层状态 开\/连续🎉\/宿主次数0/, "mouse select keeps popup open and updates value");
  // Without touching search again, Enter must still reach the picker search focus owner.
  await key("Enter");
  await expectMatch(/弹层状态 开\/连续🎉🎉\/宿主次数0/, "keyboard Enter immediately after mouse select inserts again");

  // Esc 1 clears query and keeps popup; Esc 2 closes popup and restores returnFocus to 宿主按钮A.
  await key("Escape");
  await waitRoleCount("button", "清除搜索", 0);
  assert.equal(await roleCount("textbox", "弹层搜索"), 1, "first Escape keeps popup open");
  await key("Escape");
  await waitRoleCount("textbox", "弹层搜索", 0);
  await expectMatch(/弹层状态 关\/连续🎉🎉\/宿主次数0/, "closed popup preserves inserted text");
  await wait(300);
  await key("Enter");
  await expectMatch(/弹层状态 关\/连续🎉🎉\/宿主次数1/, "Enter activates restored returnFocus host button A, not anchor");
  assert.equal(await roleCount("textbox", "弹层搜索"), 0, "Enter on restored host button must not reopen popup");

  // PaneEmojiPickerButton with dismissOnSelect=true and returnFocusOnSelect target.
  await pressBtn("单次表情");
  await waitRoleCount("textbox", "搜索表情", 1);
  await setSearch("搜索表情", "rocket");
  const rocketCell = await stableBox("火箭");
  await page.mouse.click(rocketCell.x + rocketCell.width / 2, rocketCell.y + rocketCell.height / 2, {delay: 45});
  await waitRoleCount("textbox", "搜索表情", 0);
  await expectMatch(/单次结果 🚀\/目标次数0/, "selected glyph delivered before close");
  await wait(300);
  await key("Enter");
  await expectMatch(/单次结果 🚀\/目标次数1/, "Enter activates returnFocusOnSelect target rather than reopening trigger");
  assert.equal(await roleCount("textbox", "搜索表情"), 0, "returnFocusOnSelect focus did not go back to trigger button");
  passed.push({step: "popup-button", continuous: "🎉🎉", layeredEscape: true, returnFocusA: 1, returnFocusOnSelect: 1});

  // 4. Sphere layout in PaneEmojiPicker and standalone PaneEmojiSphere.
  await nav("页球面");
  assert.equal(await page.locator('[aria-label="表情球面"]').count(), 1, "Sphere canvas container exists");
  await setSearch("球面搜索", "heart");
  const readTally = async () => (await tree()).match(/(\d+) \/ (\d+)/);
  let m = null;
  for (let i = 0; i < 30 && !m; i++) { m = await readTally(); if (!m) await wait(60); }
  assert(m, "sphere tally shown for multi-match query");
  const total = Number(m[2]);
  assert(Number(m[1]) === 1 && total >= 5, "heart query has >=5 matches and starts at cursor 1", m[0]);
  await key("ArrowDown");
  await expectMatch(new RegExp("(^|[^0-9])2 / " + total + "([^0-9]|$)"), "ArrowDown steps match cursor to 2 / " + total);
  await key("Enter");
  await expectMatch(/球面选择 \S+\/序列 \S+/, "Enter selects highlighted sphere match");
  const seq1 = (await tree()).match(/球面选择 (\S+)\/序列 (\S+)/)?.[2];
  assert(seq1 && seq1.length > 0, "first sphere pick recorded");
  await key("ArrowDown");
  await expectMatch(new RegExp("(^|[^0-9])3 / " + total + "([^0-9]|$)"), "ArrowDown steps match cursor to 3");
  await key("ArrowUp");
  await expectMatch(new RegExp("(^|[^0-9])2 / " + total + "([^0-9]|$)"), "ArrowUp steps match cursor back to 2");
  await key("ArrowDown");
  await expectMatch(new RegExp("(^|[^0-9])3 / " + total + "([^0-9]|$)"), "ArrowDown back to 3");
  await key("Enter");
  await page.waitForFunction(() => true);
  let seq2 = "";
  for (let i = 0; i < 30; i++) {
    seq2 = (await tree()).match(/球面选择 \S+\/序列 (\S+)/)?.[1] || "";
    if (seq2.split(",").length >= 2) break;
    await wait(60);
  }
  const parts = seq2.split(",");
  assert(parts.length === 2 && parts[0] !== parts[1] && parts.every(Boolean),
    "stepping to another match selects a distinct glyph", {seq2});

  // Empty match set: Enter is a no-op (never picks stale highlighted entry), Esc clears then closes.
  await setSearch("球面搜索", "zzzznope");
  await expectMatch(/无匹配表情/, "empty sphere search shows emptyText");
  await key("Enter");
  await wait(300);
  const seqAfterEmpty = (await tree()).match(/球面选择 \S+\/序列 (\S+)/)?.[1] || "";
  assert.equal(seqAfterEmpty, seq2, "Enter with zero matches must not select a hidden non-match");
  await key("Escape");
  const endSphereClear = Date.now() + 5000;
  while (Date.now() < endSphereClear) {
    const mm = await readTally();
    if (!mm) break;
    await wait(50);
  }
  await key("Escape");
  await expectMatch(new RegExp("序列 " + seq2.replace(/[.*+?^${}()|[\]\\]/g, "\\$&") + ",close"),
    "second Escape on Sphere triggers onRequestClose callback");

  await pressBtn("切独立球面");
  await expectMatch(/当前页 页球面/, "still on sphere page");
  assert.equal(await roleCount("textbox", "球面搜索"), 0, "switched to standalone PaneEmojiSphere");
  assert.equal(await roleCount("textbox", "独立球面搜索"), 1);
  // Drag and wheel gestures rotate without errors or focus loss.
  const orb = await page.locator('[aria-label="表情球面"]').first().boundingBox();
  await page.mouse.move(orb.x + orb.width / 2, orb.y + orb.height / 2);
  await page.mouse.down();
  for (let i = 1; i <= 8; i++) await page.mouse.move(orb.x + orb.width / 2 + i * 9, orb.y + orb.height / 2 + i * 2);
  await page.mouse.up();
  await page.mouse.wheel(0, 120);
  await wait(500);
  await setSearch("独立球面搜索", "火箭");
  await expectMatch(/(^|[^0-9])1 \/ 1([^0-9]|$)/, "exact name 火箭 yields unique sphere match 1 / 1");
  await key("Enter");
  await expectMatch(/独立选中 🚀/, "standalone sphere Enter picks rocket");
  passed.push({step: "sphere", multiMatchTotal: total, distinctStepPicks: parts, zeroMatchEnterIgnored: true, standalonePick: "🚀"});

  // 5. Reactions capsules, value-controlled highlight, custom list, onMoreSelect and showMore=false.
  await nav("页反应");
  for (const g of ["❤️", "😂", "🎉", "😮"]) assert.equal(await roleCount("button", g), 1, "default capsule " + g);
  assert.equal(await roleCount("button", "👍"), 2, "row 1 default 👍 plus row 3 showMore=false 👍");
  assert.equal(await roleCount("button", "更多表情"), 1, "only default row has default 更多表情 anchor");
  assert.equal(await roleCount("button", "展开更多"), 1);
  const thumbB0 = await boxOf("button", "👍", 0);
  const heartB0 = await boxOf("button", "❤️", 0);
  assert(thumbB0.y < (await boxOf("button", "👍", 1)).y, "first 👍 belongs to first row");
  const thumbPix0 = await textDigest(thumbB0);
  const heartPix0 = await textDigest(heartB0);

  await pressBtn("👍", 0);
  await expectMatch(/反应值 ❤️,👍\/切换 👍/, "onToggle adds 👍 to caller value");
  await pressBtn("❤️", 0);
  await expectMatch(/反应值 👍\/切换 👍,❤️/, "onToggle removes ❤️ from caller value");
  const thumbPix1 = await textDigest(await boxOf("button", "👍", 0));
  const heartPix1 = await textDigest(await boxOf("button", "❤️", 0));
  assert.notEqual(thumbPix0, thumbPix1, "activating 👍 changes its rendered capsule highlight pixels");
  assert.notEqual(heartPix0, heartPix1, "deactivating ❤️ changes its rendered capsule highlight pixels");

  await pressBtn("🔥");
  await expectMatch(/自定义切换 1/, "custom emojis list onToggle works");
  await pressBtn("展开更多");
  await waitRoleCount("textbox", "搜索表情", 1);
  await setSearch("搜索表情", "rocket");
  const rCell = await stableBox("火箭");
  await page.mouse.click(rCell.x + rCell.width / 2, rCell.y + rCell.height / 2, {delay: 45});
  await expectMatch(/更多选择 🚀/, "onMoreSelect callback invoked with selected glyph");
  await waitRoleCount("textbox", "搜索表情", 0);
  await expectMatch(/自定义切换 1/, "onMoreSelect overrides onToggle without double-invoking");
  await wait(350);
  await key("Enter");
  await waitRoleCount("textbox", "搜索表情", 1);
  await key("Escape");
  await key("Escape");
  await waitRoleCount("textbox", "搜索表情", 0);

  // Reduced motion + narrow viewport + dark theme: interaction still reaches hit targets.
  await page.emulateMedia({reducedMotion: "reduce"});
  await page.setViewportSize({width: 375, height: 640});
  await wait(450);
  await pressBtn("👎", 0);
  await expectMatch(/无加号切换 1/, "no-more capsule toggles in narrow reduced-motion layout");
  await pressBtn("切换暗色");
  await wait(450);
  await pressBtn("👎", 0);
  await expectMatch(/无加号切换 2/, "capsule toggles in dark mode at 375px width");
  await page.setViewportSize({width: 1280, height: 900});
  await page.emulateMedia({reducedMotion: "no-preference"});
  await wait(450);
  passed.push({step: "reactions", defaultFive: true, pixelHighlight: true, onMoreSelect: "🚀", narrowDarkReducedMotion: true});

  // 6. Legacy 7-parameter items overload + includeFamilySequences filter scope.
  await nav("页旧版");
  assert.equal(await roleCount("tab", "全部旧项"), 1);
  assert.equal(await roleCount("button", "星星甲"), 1);
  assert.equal(await roleCount("button", "月亮乙"), 1);
  assert.equal(await roleCount("button", "铃铛丙"), 1);

  // Family filter with includeFamilySequences = false vs true (search scope, empty state, real sequence).
  await setSearch("族搜索", "family");
  await expectMatch(/无匹配表情/, "default includeFamilySequences=false shows emptyText for family query");
  assert.equal(await roleCount("button", "家庭: 男人女人男孩"), 0, "family base hidden when includeFamilySequences=false");
  await pressBtn("切换族序列");
  await expectMatch(/族序列开关 true/, "family toggle switched");
  await expectMatch(/家庭: 男人女人男孩/, "includeFamilySequences=true exposes family base in picker search");
  await expectAbsent(/无匹配表情/, "empty text removed when matches appear");
  const famExpected = (await tree()).match(/首族序列 (\S+)/)?.[1] || "";
  assert(famExpected.length > 2, "expected first family sequence is a multi-codepoint ZWJ sequence", famExpected);
  await pressBtn("家庭: 男人女人男孩");
  await expectMatch(new RegExp("族选择 " + famExpected.replace(/[.*+?^${}()|[\]\\]/g, "\\$&") + "( |$)"),
    "selected family glyph matches PaneEmojiIndex exact sequence");

  // Legacy overload group tabs, search filter and Enter selection.
  await tap("tab", "天体");
  await waitRoleCount("button", "铃铛丙", 0);
  await waitRoleCount("button", "星星甲", 1);
  await setSearch("旧版搜索", "月亮");
  assert.equal(await roleCount("button", "月亮乙"), 1);
  assert.equal(await roleCount("button", "星星甲"), 0, "legacy search filters out non-matching names");
  await key("Enter");
  await expectMatch(/旧版选择 🌙/, "legacy overload Enter selects matching item 🌙");
  await setSearch("旧版搜索", "");
  await tap("tab", "器物");
  await waitRoleCount("button", "铃铛丙", 1);
  await waitRoleCount("button", "月亮乙", 0);
  await pressBtn("铃铛丙");
  await expectMatch(/旧版选择 🔔/, "mouse click selects legacy item 🔔");
  passed.push({step: "legacy-family", legacySelects: ["🌙", "🔔"], familySequenceLength: famExpected.length});

  assert.deepEqual(errors, [], "pageerror must be empty");
  assert.deepEqual(external, [], "external requests must be blocked");
  console.log(JSON.stringify({ok: true, passed: passed.length, checks: passed, errors, external}));
} finally {
  await browser.close();
}
