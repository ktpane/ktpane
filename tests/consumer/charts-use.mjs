// G7-01/G7-02/G7-03/G7-04/G8-02: Charts, Plots, Precision, Currency and require guards through public APIs.
// Optional CU_ONLY=comma,separated names for local debugging only; default runs every section.
import assert from "node:assert/strict";
import {createRequire} from "node:module";
const {chromium} = createRequire(import.meta.url)("playwright");
const url = new URL(process.argv[2]);
assert.match(url.origin, /^http:\/\/127\.0\.0\.1:\d+$/);
const onlyEnv = (process.env.CU_ONLY || "").trim();
const onlySet = onlyEnv ? new Set(onlyEnv.split(",").map(s => s.trim())) : null;
const runPart = name => !onlySet || onlySet.has(name);

const browser = await chromium.launch();
const hits = {};
try {
  const ctx = await browser.newContext({viewport: {width: 1280, height: 900}});
  const page = await ctx.newPage();
  page.setDefaultTimeout(10000);
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  const wireLocal = async p => {
    await p.route("**/*", r => {
      const u = new URL(r.request().url());
      if (u.origin === url.origin) return r.continue();
      return r.abort();
    });
    await p.routeWebSocket("ws://**/*", ws => ws.close());
  };
  await wireLocal(page);

  const snap = () => page.locator("body").ariaSnapshot();
  const normStr = x => x.replace(/["']/g, "").replace(/\s+/g, " ").trim();
  const hasTextLine = (s, text) => {
    // Compose semantics merges adjacent PaneText nodes into one text item; match at whitespace boundaries.
    const ns = normStr(s);
    const esc = normStr(text).replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
    return new RegExp("(?:^|\\s)" + esc + "(?=\\s|$)").test(ns);
  };
  const hasReadout = (s, label, value) => hasTextLine(s, label + " " + value);
  const hasText = async t => (await page.getByText(t, {exact: true}).count()) > 0;
  const numField = (s, key) => {
    const m = s.match(new RegExp("(?:^|\\s)" + key + "=(-?[0-9.]+)(?=\\s|$)"));
    return m ? Number(m[1]) : NaN;
  };
  const strField = (s, key) => {
    const m = s.match(new RegExp("(?:^|\\s)" + key + "=([^\\s]*)"));
    return m ? m[1] : undefined;
  };
  const waitS = async (pred, label, tries = 180) => {
    for (let i = 0; i < tries; i++) {
      const s = await snap();
      let ok = false;
      try { ok = !!pred(s); } catch (_) { ok = false; }
      if (ok) return s;
      await page.waitForTimeout(50);
    }
    throw Error("waitS failed " + label + "\nlast: " + (await snap()).slice(0, 1800));
  };
  const untilPred = async (fn, label, tries = 180) => {
    for (let i = 0; i < tries; i++) {
      let ok = false;
      try { ok = !!(await fn()); } catch (_) { ok = false; }
      if (ok) return true;
      await page.waitForTimeout(50);
    }
    throw Error("untilPred failed " + label);
  };
  const untilText = async (t, present, label, tries = 180) => {
    for (let i = 0; i < tries; i++) {
      if ((await hasText(t)) === present) return;
      await page.waitForTimeout(50);
    }
    throw Error(`untilText failed ${label}: "${t}" expected ${present}, got ${await hasText(t)}`);
  };
  const roleCount = async (role, name) => typeof name === "string"
    ? page.getByRole(role, {name, exact: true}).count()
    : page.getByRole(role, {name}).count();
  const untilRoleCount = async (role, name, n, label, tries = 180) => {
    for (let i = 0; i < tries; i++) {
      if ((await roleCount(role, name)) === n) return;
      await page.waitForTimeout(50);
    }
    throw Error(`untilRoleCount failed ${label}: ${role} ${name} expected ${n}, got ${await roleCount(role, name)}`);
  };

  const surf = lbl => page.locator('[aria-label="' + lbl + '"]');
  const surfPrefix = p => page.locator('[aria-label^="' + p + '"]');
  const surfBox = async (lbl, isPrefix = false) => {
    const loc = isPrefix ? surfPrefix(lbl) : surf(lbl);
    let b = null;
    await untilPred(async () => {
      if ((await loc.count()) !== 1) return false;
      b = await loc.first().boundingBox();
      return !!(b && b.width > 0 && b.height > 0);
    }, "surface box " + lbl);
    return b;
  };
  const surfHtml = async (lbl, isPrefix = false) => (await surf(lbl).first().evaluate(el => el.outerHTML));
  const clickAt = async (x, y) => {
    await page.mouse.move(x, y);
    await page.waitForTimeout(45);
    await page.mouse.click(x, y, {delay: 30});
    await page.waitForTimeout(80);
  };
  const clickSurfNorm = async (lbl, fx, fy) => {
    const b = await surfBox(lbl);
    await clickAt(b.x + fx * b.width, b.y + fy * b.height);
  };
  const clickLineSlot = async (lbl, slotFrac) => {
    const b = await surfBox(lbl);
    await clickAt(b.x + 51 + slotFrac * (b.width - 69), b.y + b.height * 0.5);
  };
  const clickRoleLocator = async loc => {
    let b = null;
    await untilPred(async () => { b = await loc.first().boundingBox(); return !!(b && b.width > 0); }, "loc box");
    await clickAt(b.x + b.width / 2, b.y + b.height / 2);
  };
  const clickCheckbox = name => clickRoleLocator(page.getByRole("checkbox", {name, exact: true}));
  const clickBtn = async (name, nth = 0) => {
    const loc = page.getByRole("button", {name, exact: true}).nth(nth);
    await clickRoleLocator(loc);
  };
  const clickBtnRe = async (re, nth = 0) => {
    const loc = page.getByRole("button", {name: re}).nth(nth);
    await clickRoleLocator(loc);
  };
  const focusTextbox = async name => { await clickRoleLocator(page.getByRole("textbox", {name, exact: true})); await page.waitForTimeout(100); };
  const gotoScene = async (scene, markerRe) => {
    const u = new URL(url.href);
    u.search = "";
    u.searchParams.set("scene", scene);
    await page.goto(u.href);
    await page.waitForFunction(() => window.ktpaneReady === true, null, {timeout: 20000});
    await waitS(s => markerRe.test(s), "scene mounted " + scene);
  };
  const ensureEnglish = async want => {
    const s = await snap();
    if (strField(s, "eng") === (want ? "true" : "false")) return;
    await clickBtn(want ? "切英文" : "切中文");
    await waitS(t => strField(t, "eng") === (want ? "true" : "false"), "eng=" + want);
  };
  const pressKey = async k => { await page.keyboard.press(k); await page.waitForTimeout(45); };
  const expectProgressNow = (html, expected, label) => {
    const m = html.match(/aria-valuenow="([^"]+)"/);
    if (!m) throw Error(label + ": aria-valuenow missing in html: " + html);
    assert.ok(Math.abs(Number(m[1]) - expected) < 1e-4, `${label}: aria-valuenow=${m[1]} expected ${expected} (${html})`);
  };

  // ========== 1. PaneLineChart (scene=line) ==========
  if (runPart("line")) {
    await gotoScene("line", /ln sel=1 calls=0 last=-1 ds=0 loading=false/);
    await waitS(s => hasReadout(s, "P1", "20 件"), "initial line readout P1 20 件");
    const lbl = "折线A. 悬停或聚焦后用方向键逐项查看";
    const html0 = await surfHtml(lbl);
    hits.lineCanvasDomHtml = html0.slice(0, 500);
    expectProgressNow(html0, 1, "line canvas initial visible index 1");

    await clickLineSlot(lbl, 0);
    let s = await waitS(t => numField(t, "sel") === 0 && numField(t, "last") === 0 && hasReadout(t, "P0", "10 件"), "click slot0 selects P0");
    expectProgressNow(await surfHtml(lbl), 0, "line canvas progress after click slot0");

    const stepAssert = async (key, wantSel, wantLabel, wantVal) => {
      const prevCalls = numField(s, "calls");
      await pressKey(key);
      s = await waitS(t => numField(t, "sel") === wantSel && numField(t, "last") === wantSel &&
        numField(t, "calls") === prevCalls + 1 && hasReadout(t, wantLabel, wantVal),
        `line ${key} -> sel=${wantSel} calls=${prevCalls + 1}`);
    };
    await stepAssert("ArrowRight", 1, "P1", "20 件");
    await stepAssert("ArrowRight", 2, "P2", "缺失");
    await stepAssert("ArrowDown", 3, "P3", "40 件");
    await stepAssert("End", 4, "P4", "50 件");
    await stepAssert("ArrowRight", 4, "P4", "50 件");
    await stepAssert("ArrowUp", 3, "P3", "40 件");
    await stepAssert("Home", 0, "P0", "10 件");
    await stepAssert("ArrowLeft", 0, "P0", "10 件");
    hits.chartLinePointerKeyboardLinearStepsAndBoundaryCallbacks = 1;

    await clickBtn("受控拒收");
    await waitS(t => strField(t, "accept") === "false", "accept=false");
    await clickLineSlot(lbl, 0.25);
    await waitS(t => numField(t, "last") === 1 && numField(t, "sel") === 0 && hasReadout(t, "P0", "10 件"), "controlled reject pointer callback");
    await page.waitForTimeout(650); // settle hover + tap callbacks into ARIA mirror before baseline
    const cRej = numField(await snap(), "calls");
    await pressKey("End");
    await waitS(t => numField(t, "last") === 4 && numField(t, "sel") === 0 && numField(t, "calls") === cRej + 1 && hasReadout(t, "P0", "10 件"),
      "controlled reject keyboard End last=4 sel=0");
    await clickBtn("受控接收");
    await waitS(t => strField(t, "accept") === "true", "accept=true");
    await clickLineSlot(lbl, 0.25);
    await waitS(t => numField(t, "sel") === 1 && hasReadout(t, "P1", "20 件"), "controlled accept restores selection");
    hits.chartControlledRejectAndAcceptRecovery = 1;

    await clickBtn("格式数据");
    await waitS(t => numField(t, "ds") === 1 && numField(t, "sel") === 0 && hasReadout(t, "#1", "0 件"), "format dataset #1 0 件");
    await clickBtn("数据表");
    await untilRoleCount("button", "收起表格", 1, "table expanded");
    await untilRoleCount("button", /乙[\s\S]{0,20}12\s*件/, 1, "row 乙 12 件");
    await untilRoleCount("button", /S2[\s\S]{0,30}缺失/, 1, "row #4 · S2 缺失");
    await clickBtnRe(/丙[\s\S]{0,20}12\.5\s*件/);
    await waitS(t => numField(t, "sel") === 2 && numField(t, "last") === 2 && hasReadout(t, "丙", "12.5 件"), "table row click selects index 2");
    await untilRoleCount("button", /^›\s*丙/, 1, "active row › marker");
    await clickBtn("收起表格");
    await untilRoleCount("button", "数据表", 1, "table collapsed");
    await untilRoleCount("button", /^›/, 0, "table rows removed");

    await ensureEnglish(true);
    const lblEn = "折线A. Hover or focus and use arrow keys";
    await surfBox(lblEn);
    await clickLineSlot(lblEn, 0.75);
    await waitS(t => numField(t, "sel") === 3 && hasReadout(t, "#4 · S2", "Missing"), "English Missing #4 · S2");
    await pressKey("End");
    await waitS(t => numField(t, "sel") === 4 && hasReadout(t, "负", "-3.25 件"), "End negative -3.25");
    await untilRoleCount("button", "View data", 1, "English View data");
    await clickBtn("View data");
    await untilRoleCount("button", "Hide data", 1, "English Hide data");
    await clickBtn("Hide data");
    await untilRoleCount("button", "View data", 1, "English collapsed again");
    await ensureEnglish(false);
    await untilRoleCount("button", "数据表", 1, "Chinese 数据表 restored");
    hits.chartFormatDatasetTableRowClickAndEnglishLabels = 1;

    await clickBtn("主数据");
    await waitS(t => numField(t, "ds") === 0 && numField(t, "sel") === 1 && hasReadout(t, "P1", "20 件"), "main data sel=1");
    await clickBtn("设加载中");
    await untilText("正在加载…", true, "loading text 正在加载…");
    await untilPred(async () => (await surfPrefix("折线A. ").count()) === 0, "canvas hidden while loading");
    await untilRoleCount("button", "数据表", 0, "table toggle hidden while loading");
    await clickBtn("清加载中");
    await waitS(t => numField(t, "sel") === 1 && hasReadout(t, "P1", "20 件"), "selection survives loading");
    hits.lineLoadingMessageAndSelectionSurvival = 1;

    await clickBtn("设自定义错误");
    await untilText("自定义折线失败", true, "custom error");
    await clickBtn("设空串错误");
    await untilText("数据加载失败", true, "blank error default 数据加载失败");
    await untilText("自定义折线失败", false, "custom error replaced");
    await clickBtn("清错误");
    await untilText("数据加载失败", false, "error cleared");
    await ensureEnglish(true);
    await clickBtn("设空串错误");
    await untilText("Failed to load data", true, "English blank error Failed to load data");
    await clickBtn("清错误");
    await untilText("Failed to load data", false, "English error cleared");
    await ensureEnglish(false);
    await waitS(t => hasReadout(t, "P1", "20 件"), "readout after error recovery");
    hits.lineErrorCustomBlankDefaultAndEnglish = 1;

    await clickBtn("设非有限值");
    await untilText("数据超出有效数值范围", true, "nonfinite message");
    await ensureEnglish(true);
    await untilText("Values must be finite", true, "English nonfinite Values must be finite");
    assert.equal(await hasText("数据超出有效数值范围"), false, "Chinese nonfinite absent in English");
    await clickBtn("主数据");
    await ensureEnglish(false);
    await waitS(t => strField(t, "nonFin") === "false" && hasReadout(t, "P1", "20 件"), "nonfinite cleared");

    await clickBtn("设空数据");
    await untilText("暂无数据", true, "empty data message");
    await ensureEnglish(true);
    await untilText("No data", true, "English No data");
    await clickBtn("主数据");
    await clickBtn("设全缺失");
    await untilText("All values missing", true, "English All values missing");
    await ensureEnglish(false);
    await untilText("所有读数均缺失", true, "Chinese 所有读数均缺失");
    await clickBtn("主数据");
    await waitS(t => numField(t, "sel") === 1 && hasReadout(t, "P1", "20 件"), "all-missing cleared to main readout");
    hits.lineNonFiniteEmptyAllMissingBilingualAndRecovery = 1;
  }

  // ========== 2. Uncontrolled remember(points) contract (scene=line-uncontrolled) ==========
  if (runPart("uncontrolled")) {
    await gotoScene("line-uncontrolled", /ul calls=0 last=-1 alt=false tick=0/);
    const lbl = "非受控折线. 悬停或聚焦后用方向键逐项查看";
    await waitS(s => hasReadout(s, "P0", "10 件"), "uncontrolled initial P0");

    await clickBtn("重建同值列表");
    await waitS(t => numField(t, "tick") === 1 && numField(t, "calls") === 0 && hasReadout(t, "P0", "10 件"), "equal list keeps initial");

    await clickBtn("数据表");
    await untilRoleCount("button", "收起表格", 1, "uncontrolled table expanded");
    await clickBtnRe(/P3[\s\S]{0,20}40\s*件/);
    await waitS(t => numField(t, "calls") === 1 && numField(t, "last") === 3 && hasReadout(t, "P3", "40 件"), "uncontrolled table row sets 3");

    await clickBtn("重建同值列表");
    await waitS(t => numField(t, "tick") === 2 && numField(t, "calls") === 1 && hasReadout(t, "P3", "40 件"),
      "structural equality keeps internal selection 3");
    hits.chartUncontrolledRememberPointsStructuralKeyKeepsSelection = 1;

    await clickBtn("换另一组数据");
    await waitS(t => strField(t, "alt") === "true" && numField(t, "calls") === 1 && hasReadout(t, "甲", "1 件"), "content change resets internal to 0");
    hits.chartUncontrolledChangedContentResetsInternalSelection = 1;

    await clickLineSlot(lbl, 0.5);
    await waitS(t => hasReadout(t, "乙", "2 件") && numField(t, "last") === 1, "click slot1 sets internal 乙");
    await pressKey("ArrowRight");
    await waitS(t => hasReadout(t, "丙", "3 件") && numField(t, "last") === 2, "ArrowRight moves internal to 丙");
    {
      const b = await surfBox(lbl);
      await page.mouse.move(b.x + b.width * 0.5, b.y + b.height * 0.8);
      await page.waitForTimeout(60);
      await page.mouse.move(b.x + 51, b.y + b.height * 0.5);
    }
    await waitS(t => hasReadout(t, "甲", "1 件") && numField(t, "last") === 0, "hover slot0 moves internal to 甲");
    hits.chartUncontrolledPointerKeyboardHoverInternalUpdates = 1;
  }

  // ========== 3. PaneBarChart (scene=bar) ==========
  if (runPart("bar")) {
    await gotoScene("bar", /bar sel=0 calls=0 last=-1/);
    const lbl = "柱状A. 悬停或聚焦后用方向键逐项查看";
    await waitS(s => hasReadout(s, "Q1 · 甲", "10 kg"), "bar initial readout with series suffix");
    {
      const b = await surfBox(lbl);
      await clickAt(b.x + 51 + 0.3475 * (b.width - 69), b.y + b.height * 0.5); // slot 1 exact
    }
    await waitS(t => numField(t, "sel") === 1 && numField(t, "last") === 1 && hasReadout(t, "Q1 · 乙", "15 kg"), "bar grouped slot 1 hit");

    await clickBtn("数据表");
    await untilRoleCount("button", "收起表格", 1, "bar table expanded");
    await clickBtnRe(/Q2\s*·\s*乙[\s\S]{0,20}25\s*kg/);
    await waitS(t => numField(t, "sel") === 3 && numField(t, "last") === 3 && hasReadout(t, "Q2 · 乙", "25 kg"), "bar table row original index 3");
    await untilRoleCount("button", /^›\s*Q2\s*·\s*乙/, 1, "bar active row marker");

    {
      const b = await surfBox(lbl);
      await clickAt(b.x + 51 + 0.1525 * (b.width - 69), b.y + b.height * 0.5); // exact slot 0 = 0.1525
    }
    await waitS(t => numField(t, "sel") === 0 && hasReadout(t, "Q1 · 甲", "10 kg"), "bar back to index 0");
    await pressKey("End");
    await waitS(t => numField(t, "sel") === 3 && hasReadout(t, "Q2 · 乙", "25 kg"), "bar End to index 3");
    hits.barGroupedSlotsLabelsTableAndKeyboard = 1;
  }

  // ========== 4. PaneDonutChart (scene=donut) ==========
  if (runPart("donut")) {
    await gotoScene("donut", /dn sel=0 calls=0 last=-1 ds=0 eng=false/);
    const lbl = "环形A. 悬停或聚焦后用方向键逐项查看";
    await waitS(s => hasReadout(s, "A", "50 人 · 50%"), "donut initial A 50 人 · 50%");
    await untilRoleCount("checkbox", "A", 1, "checkbox A present");
    await untilRoleCount("checkbox", "Z", 1, "checkbox Z present");
    hits.donutCanvasDomHtml = (await surfHtml(lbl)).slice(0, 500);

    const clickDonutAngle = async deg => {
      const b = await surfBox(lbl);
      const r = Math.min(b.width, b.height) * 0.38;
      const rad = deg * Math.PI / 180;
      await clickAt(b.x + b.width / 2 + r * Math.sin(rad), b.y + b.height / 2 - r * Math.cos(rad));
    };
    await clickDonutAngle(234); // slice B: 180..288 deg
    await waitS(t => numField(t, "sel") === 1 && numField(t, "last") === 1 && hasReadout(t, "B", "30 人 · 30%"), "donut pointer hit B index 1");
    hits.donutRingPointerHitAngleGeometry = 1;

    // Hide active slice B -> auto-select original 0 (A), total 70, share 71.4%, original-index traversal skipping B.
    await clickCheckbox("B");
    let s = await waitS(t => numField(t, "sel") === 0 && numField(t, "last") === 0 && hasReadout(t, "A", "50 人 · 71.4%"),
      "hide B selects A with recalculated share 71.4%");
    assert.equal(await page.getByRole("checkbox", {name: "B", exact: true}).getAttribute("aria-checked"), "false", "B checkbox unchecked");
    // Focus canvas via clicking angle inside A's new sweep (0..257.14 deg), then ArrowRight skips hidden B (index 1) to C (index 2).
    await clickDonutAngle(120); // inside A sweep, A stays active; focuses canvas
    s = await waitS(t => numField(t, "sel") === 0, "canvas focused with A active");
    await pressKey("ArrowRight");
    await waitS(t => numField(t, "sel") === 2 && numField(t, "last") === 2 && hasReadout(t, "C", "20 人 · 28.6%"),
      "ArrowRight skips hidden B and selects original index 2 (C)");
    await pressKey("ArrowRight");
    await waitS(t => numField(t, "sel") === 3 && numField(t, "last") === 3 && hasReadout(t, "Z", "0 人 · 0%"),
      "ArrowRight reaches zero-value visible slice original index 3 (Z)");
    // Table also renders only visible slices (hidden B row absent).
    await clickBtn("数据表");
    await untilRoleCount("button", "收起表格", 1, "donut table expanded");
    await untilRoleCount("button", /B[\s\S]{0,20}30\s*人/, 0, "hidden slice B row excluded from table");
    await untilRoleCount("button", /^›\s*Z/, 1, "visible active Z row present in table");
    hits.donutFilterVisibleShareOriginalIndexAndTableFilter = 1;

    // Uncheck remaining A, C, Z -> all hidden -> 请勾选至少一项, then checking C auto-selects it (active == null branch).
    await clickCheckbox("A");
    await untilPred(async () => (await page.getByRole("checkbox", {name: "A", exact: true}).getAttribute("aria-checked")) === "false", "A unchecked");
    await clickCheckbox("C");
    await untilPred(async () => (await page.getByRole("checkbox", {name: "C", exact: true}).getAttribute("aria-checked")) === "false", "C unchecked");
    await clickCheckbox("Z");
    await untilPred(async () => (await page.getByRole("checkbox", {name: "Z", exact: true}).getAttribute("aria-checked")) === "false", "Z unchecked");
    await untilText("请勾选至少一项", true, "all-hidden message 请勾选至少一项");
    await untilPred(async () => (await surfPrefix("环形A. ").count()) === 0, "donut canvas hidden when all unchecked");
    await clickCheckbox("C");
    await waitS(t => numField(t, "sel") === 2 && numField(t, "last") === 2 && hasReadout(t, "C", "20 人 · 100%"),
      "checking C from all-hidden auto-selects C with 100% share");
    hits.donutAllHiddenMessageAndAutoSelectOnRecheck = 1;

    // Extreme shares, zero total, negative slices (Chinese & English).
    await clickBtn("极端占比");
    await waitS(t => numField(t, "ds") === 1 && numField(t, "sel") === 0 && hasReadout(t, "大头", "9999 人 · >99.9%"), "extreme >99.9% share");
    await clickBtn("外部选1");
    await waitS(t => numField(t, "sel") === 1 && hasReadout(t, "小头", "1 人 · <0.1%"), "extreme <0.1% share");
    await clickBtn("零合计");
    await untilText("合计为零，暂无占比", true, "zero total message");
    await ensureEnglish(true);
    await untilText("Zero total · no shares to display", true, "English zero total message");
    await clickBtn("负切片");
    await untilText("Slices cannot have negative values", true, "English negative slice message");
    assert.equal(await page.getByRole("checkbox").count(), 0, "checkboxes hidden on failure");
    await clickBtn("常规占比");
    await ensureEnglish(false);
    await waitS(t => numField(t, "ds") === 0 && numField(t, "sel") === 0 && hasReadout(t, "A", "50 人 · 50%"), "donut recovers from failure datasets");
    hits.donutExtremeZeroNegativeMessagesBilingual = 1;
  }

  // ========== 5. PaneScatterChart (scene=scatter) ==========
  if (runPart("scatter")) {
    await gotoScene("scatter", /sc sel=0 calls=0 last=-1 loading=false/);
    const lbl = "散点A. 悬停或聚焦后用方向键查看"; // Graphic hint has no 逐项
    await waitS(s => hasReadout(s, "左上", "X 0 cm · Y 10 kg"), "scatter initial readout 左上");
    assert.equal(await surfPrefix("散点A. ").count(), 1, "scatter canvas uses exact non-逐项 hint");
    assert.equal(await hasText("悬停或聚焦后用方向键逐项查看"), false, "scatter hint omits 逐项");
    hits.graphicHintWordingDistinctFromChart = 1;

    // Table includes missing-Y point and clicking it selects index 4.
    await clickBtn("数据表");
    await untilRoleCount("button", "收起表格", 1, "scatter table expanded");
    await untilRoleCount("button", /缺测[\s\S]{0,30}缺失/, 1, "table includes missing Y row 缺测");
    await clickBtnRe(/缺测[\s\S]{0,30}缺失/);
    await waitS(t => numField(t, "sel") === 4 && numField(t, "last") === 4 && hasReadout(t, "缺测", "X 5 cm · Y 缺失"),
      "click missing Y row selects original index 4");
    await clickBtn("收起表格");
    await untilRoleCount("button", "数据表", 1, "scatter table collapsed");
    hits.scatterTableKeepsMissingYRowAndSelectsOriginalIndex = 1;

    // Point click at 右下 (x=10,y=0 -> right,bottom corner inset 1px), then keyboard End to missing point 4, ArrowLeft to 3.
    const geom = async () => {
      const b = await surfBox(lbl);
      return {b, left: 45, right: b.width - 22, top: 12, bottom: b.height - 25};
    };
    let g = await geom();
    await clickAt(g.b.x + g.right - 1, g.b.y + g.bottom - 1); // 右下 (x=10, y=0)
    await waitS(t => numField(t, "sel") === 1 && numField(t, "last") === 1 && hasReadout(t, "右下", "X 10 cm · Y 0 kg"), "point click 右下 index 1");
    await pressKey("End");
    await waitS(t => numField(t, "sel") === 4 && numField(t, "last") === 4 && hasReadout(t, "缺测", "X 5 cm · Y 缺失"),
      "keyboard End reaches missing-Y point index 4");
    await pressKey("ArrowLeft");
    await waitS(t => numField(t, "sel") === 3 && numField(t, "last") === 3 && hasReadout(t, "左下", "X 0 cm · Y 0 kg"), "ArrowLeft to index 3 左下");

    // Hover 左下 from away position -> selects 左下 index 3; pointer hit near missing 缺测 never selects index 4.
    g = await geom();
    await page.mouse.move(g.b.x + g.left + 2, g.b.y + g.top + 2); // away near 左上 first (selects 左上 0)
    await waitS(t => numField(t, "sel") === 0 && numField(t, "last") === 0, "hover near 左上 selects 0");
    await page.mouse.move(g.b.x + g.left + 2, g.b.y + g.bottom - 2); // hover 左下
    await waitS(t => numField(t, "sel") === 3 && numField(t, "last") === 3, "hover 左下 selects index 3");
    await page.mouse.move(g.b.x + g.left + 0.56 * (g.right - g.left), g.b.y + g.bottom - 2); // closer to 右下, not 缺测
    await waitS(t => numField(t, "sel") === 1 && numField(t, "last") === 1, "pointer near missing point resolves to nearest non-null 右下 (1), never 缺测 (4)");
    hits.scatterPointClickHoverAndKeyboardNullYContract = 1;

    // Graphic loading/error wording distinct from Chart and table canRead gating (test with table expanded).
    await clickBtn("数据表");
    await untilRoleCount("button", "收起表格", 1, "scatter table re-expanded before loading");
    await untilRoleCount("button", /左下[\s\S]{0,30}kg/, 1, "scatter table row visible before loading");
    await clickBtn("设加载中");
    await untilText("加载中…", true, "Graphic loading text 加载中…");
    assert.equal(await hasText("正在加载…"), false, "Chart loading wording 正在加载… not used by Graphic");
    await untilRoleCount("button", /左下[\s\S]{0,30}kg/, 0, "Graphic table rows hidden during loading (canRead=false)");
    await untilRoleCount("button", "数据表", 0, "Graphic table toggle hidden during loading");
    await clickBtn("清加载中");
    await waitS(t => numField(t, "sel") === 1 && hasReadout(t, "右下", "X 10 cm · Y 0 kg"), "scatter recovers from loading with sel preserved");
    await untilRoleCount("button", /左下[\s\S]{0,30}kg/, 1, "expanded table stays expanded after loading recovery");
    await clickBtn("收起表格");
    await untilRoleCount("button", "数据表", 1, "scatter table collapsed before error cases");
    await clickBtn("设空串错误");
    await untilText("读取失败", true, "Graphic blank error 读取失败");
    assert.equal(await hasText("数据加载失败"), false, "Chart error wording 数据加载失败 not used by Graphic");
    await clickBtn("清错误");
    await clickBtn("设自定义错误");
    await untilText("散点读取异常", true, "Graphic custom error 散点读取异常");
    await clickBtn("清错误");
    await clickBtn("设非有限X");
    await untilText("数值超出有效范围", true, "Graphic nonfinite 数值超出有效范围");
    assert.equal(await hasText("数据超出有效数值范围"), false, "Chart nonfinite wording not used by Graphic");
    await ensureEnglish(true);
    await untilText("Values must be finite", true, "Graphic English Values must be finite");
    await clickBtn("清错误");
    await ensureEnglish(false);
    await waitS(t => hasReadout(t, "左上", "X 0 cm · Y 10 kg") || hasReadout(t, "右下", "X 10 cm · Y 0 kg"), "scatter recovers from nonfinite");
    hits.scatterLoadingErrorNonfiniteWordingAndBilingual = 1;
  }

  // ========== 6. PaneBubbleChart size readout & negative size validation (scene=bubble) ==========
  if (runPart("bubble")) {
    await gotoScene("bubble", /bb neg=false eng=false sel=0/);
    await waitS(s => hasReadout(s, "甲泡", "X 2 cm · Y 5 件 · 规模 4 人"), "bubble initial size readout 规模 4 人");
    await clickBtn("设负规模");
    await untilText("气泡规模须为非负有限值", true, "negative size message");
    await ensureEnglish(true);
    await untilText("Bubble sizes must be finite and non-negative", true, "English negative size message");
    await clickBtn("恢复正规模");
    await waitS(s => hasReadout(s, "甲泡", "X 2 cm · Y 5 件 · Size 4 人"), "English Size label in bubble readout");
    // Select 乙泡 via End key on focused canvas.
    await clickLineSlot("气泡A. Hover or focus and use arrow keys", 0.4);
    await pressKey("End");
    await waitS(s => hasReadout(s, "乙泡", "X 4 cm · Y 8 件 · Size 9 人"), "second bubble Size 9 人 in English");
    await ensureEnglish(false);
    await waitS(s => hasReadout(s, "乙泡", "X 4 cm · Y 8 件 · 规模 9 人"), "Chinese 规模 9 人 after switching back");
    hits.bubbleSizeReadoutNegativeValidationAndI18n = 1;
  }

  // ========== 7. PaneHeatmapChart 2D spatial keys, hole skip, hole click, dup coords (scene=heatmap) ==========
  if (runPart("heatmap")) {
    await gotoScene("heatmap", /hm sel=0 calls=0 last=-1 mid=true dup=false/);
    const lbl = "热力A. 悬停或聚焦后用方向键查看";
    await waitS(s => hasReadout(s, "R1 · C2", "12 件"), "heatmap initial label order 行 · 列 = R1 · C2");

    // Cell center CSS position: columns=["C2","C1"] (colIdx of C2 is 0, C1 is 1), rows=["R1","R2","R3"] (rowIdx 0,1,2).
    const cellXY = async (colIdx, rowIdx) => {
      const b = await surfBox(lbl);
      const cw = (b.width - 64) / 2, ch = (b.height - 24) / 3;
      return [b.x + 60 + (colIdx + 0.5) * cw, b.y + 20 + (rowIdx + 0.5) * ch];
    };
    let [hx, hy] = await cellXY(0, 0); // R1/C2 (index 0)
    await clickAt(hx, hy);
    await waitS(t => numField(t, "sel") === 0 && numField(t, "calls") >= 1, "heatmap click R1/C2 selects index 0 & focuses");

    const keyStep = async (key, wantSel, wantLabel, wantVal) => {
      await page.waitForTimeout(650); // >1 DOM ARIA mirror refresh cycle so prior click callbacks are settled
      const prevC = numField(await snap(), "calls");
      await pressKey(key);
      await waitS(t => numField(t, "sel") === wantSel && numField(t, "last") === wantSel &&
        numField(t, "calls") === prevC + 1 && hasReadout(t, wantLabel, wantVal), `heatmap ${key} -> sel=${wantSel}`);
    };
    await keyStep("ArrowDown", 5, "R2 · C2", "22 件"); // 2D step lands on index 5, NOT linear index 1!
    await keyStep("ArrowRight", 1, "R2 · C1", "21 件"); // column next (C1) in same row R2 -> index 1
    hits.heatmapSpatialKeyboardStepsNonLinearIndices = 1;

    // Hole skipping: remove (R2, C2), ArrowDown from (R1,C2) skips hole to (R3,C2)=index 2; boundary no wrap; ArrowUp skips hole back to 0.
    await clickBtn("去掉中行C2");
    await waitS(t => strField(t, "mid") === "false" && numField(t, "sel") === 0 && hasReadout(t, "R1 · C2", "12 件"), "middle cell removed sel=0");
    [hx, hy] = await cellXY(0, 0);
    await clickAt(hx, hy); // focus canvas at (R1, C2)
    await waitS(t => numField(t, "sel") === 0 && hasReadout(t, "R1 · C2", "12 件"), "focused on (R1,C2)");
    await keyStep("ArrowDown", 2, "R3 · C2", "32 件"); // skips missing (R2,C2), lands original index 2!
    await keyStep("ArrowDown", 2, "R3 · C2", "32 件"); // bottom row: stays 2 (no wrap), callback still fired once
    await keyStep("ArrowUp", 0, "R1 · C2", "12 件"); // skips hole on way up to (R1,C2)=0
    hits.heatmapHoleSkippingVerticalAndNoWrapAtBoundary = 1;

    // Hole cell click emits no onSelect (FIFO proof: hole hover+click then ArrowDown keyboard flush).
    const cBeforeHole = numField(await snap(), "calls");
    [hx, hy] = await cellXY(0, 1); // (R2, C2) = col C2 (colIdx 0), row R2 (rowIdx 1) -> HOLE
    await clickAt(hx, hy);
    await pressKey("ArrowDown"); // from sel=0 (R1,C2) skips hole -> index 2 (R3,C2), calls must be exactly +1
    await waitS(t => numField(t, "sel") === 2 && numField(t, "last") === 2 && numField(t, "calls") === cBeforeHole + 1 && hasReadout(t, "R3 · C2", "32 件"),
      "hole click emitted 0 callbacks (hover+tap) and ArrowDown flush added exactly 1 and selected index 2");
    hits.heatmapHolePointerClickNoCallbackProvenByFlush = 1;

    // Home/End and controlled selected survival across loading/error/duplicate-invalid states.
    await pressKey("Home");
    await waitS(t => numField(t, "sel") === 0, "heatmap Home -> 0");
    await pressKey("End");
    await waitS(t => numField(t, "sel") === 4 && hasReadout(t, "R3 · C1", "31 件"), "heatmap End -> items.lastIndex (4 with hole)");
    await clickBtn("外部选3");
    await waitS(t => numField(t, "sel") === 3 && hasReadout(t, "R1 · C1", "11 件"), "external set sel=3");
    await clickBtn("设加载中");
    await untilText("加载中…", true, "heatmap loading text");
    await clickBtn("清加载中");
    await waitS(t => numField(t, "sel") === 3 && hasReadout(t, "R1 · C1", "11 件"), "sel=3 survives loading");
    await clickBtn("设空错误");
    await untilText("读取失败", true, "heatmap blank error 读取失败");
    await clickBtn("清错误");
    await waitS(t => numField(t, "sel") === 3 && hasReadout(t, "R1 · C1", "11 件"), "sel=3 survives error");

    await clickBtn("加重复坐标");
    await untilText("同一行列不能重复采样", true, "duplicate coordinate message (not a crash)");
    await clickBtn("去重复坐标");
    await waitS(t => strField(t, "dup") === "false" && numField(t, "sel") === 3 && hasReadout(t, "R1 · C1", "11 件"),
      "duplicate removed and controlled selection 3 still intact");
    assert.deepEqual(errors, [], "duplicate coordinates produce message, never uncaught pageerror");
    hits.heatmapSelectionSurvivalAndDuplicateCoordinatesGracefulMessage = 1;

    await ensureEnglish(true);
    await surfBox("热力A. Hover or focus and use arrow keys");
    await clickBtn("加重复坐标");
    await untilText("Duplicate cell coordinates", true, "English duplicate coordinate message");
    await clickBtn("去重复坐标");
    await ensureEnglish(false);
    await waitS(t => hasReadout(t, "R1 · C1", "11 件"), "heatmap English roundtrip recovered");
    hits.heatmapEnglishHintAndDuplicateMessage = 1;
  }

  // ========== 8. PaneLiveLineChart window slide, paused freeze, label tracking & original offset (scene=live) ==========
  if (runPart("live")) {
    await gotoScene("live", /live dataN=5 calls=0 last=-1 paused=false/);
    const lbl = "实时折线图. 悬停或聚焦后用方向键逐项查看";
    await waitS(s => hasReadout(s, "D4", "40 ms"), "live initial window last D4");

    await clickBtn("追加样本");
    await waitS(t => numField(t, "dataN") === 6 && hasReadout(t, "D5", "50 ms"), "append slides window to D5 when nothing inspected");

    await clickLineSlot(lbl, 0.5); // window [D3,D4,D5] slot 1 = D4, offset=3 -> original index 4; hover+tap may both emit (contract)
    await waitS(t => numField(t, "last") === 4 && numField(t, "calls") >= 1 && hasReadout(t, "D4", "40 ms"),
      "click live window slot 1 emits original index offset+1 = 4");
    await page.waitForTimeout(650); // settle all pointer callbacks before append-no-callback baseline

    const cAppend = numField(await snap(), "calls");
    await clickBtn("追加样本");
    await waitS(t => numField(t, "dataN") === 7 && numField(t, "calls") === cAppend && hasReadout(t, "D4", "40 ms"),
      "append keeps label-tracked D4 (now window slot 0) and does not emit onSelect");

    await clickBtn("暂停推送");
    await waitS(t => strField(t, "paused") === "true", "paused=true");
    await clickBtn("追加样本"); // raw grows to 8 (D7) but frozen stream stays size 7
    await waitS(t => numField(t, "dataN") === 8 && hasReadout(t, "D4", "40 ms"), "frozen stream ignores appended D7 in readout");
    await clickLineSlot(lbl, 0); // click slot 0 (D4) to focus canvas (offset of frozen stream = 7-3 = 4)
    await waitS(t => numField(t, "last") === 4 && hasReadout(t, "D4", "40 ms"), "focused D4 in frozen window");
    await pressKey("End");
    await waitS(t => numField(t, "last") === 6 && hasReadout(t, "D6", "60 ms"),
      "End in paused window stops at D6 (original index 6), never reaches appended D7");
    hits.livePausedFreezesWindowAndLabelTracksOffsetIndices = 1;

    await clickBtn("恢复推送");
    await waitS(t => strField(t, "paused") === "false" && hasReadout(t, "D6", "60 ms"), "resume keeps label D6 visible in shifted window");
    await clickLineSlot(lbl, 0.5); // window [D5,D6,D7] slot 1 = D6
    await pressKey("End"); // last window item D7 -> offset = 8-3 = 5, index 2 -> original 7
    await waitS(t => numField(t, "last") === 7 && hasReadout(t, "D7", "70 ms"),
      "after resume End reaches D7 with original index 7");
    hits.liveResumeReachesAppendedPointWithOriginalIndex = 1;
  }

  // ========== 9. PaneAreaChart baseline/table + tableOnly narrow fallback (scene=area) ==========
  if (runPart("area")) {
    await gotoScene("area", /ar selCalls=0 lastSel=-1 badBase=false eng=false/);
    const areaLbl = "面积A. 悬停或聚焦后用方向键逐项查看";
    await waitS(s => hasReadout(s, "A1", "5 件"), "area initial uncontrolled readout A1");

    // Narrow 150.dp line chart is tableOnly: rows rendered without canvas and without 数据表 toggle (only area's 1 toggle exists).
    assert.equal(await surfPrefix("折线图. ").count(), 0, "narrow tableOnly chart renders no canvas");
    await untilRoleCount("button", /窄A[\s\S]{0,20}3\s*件/, 1, "narrow row 窄A directly visible");
    await untilRoleCount("button", /窄B[\s\S]{0,20}8\s*件/, 1, "narrow row 窄B directly visible");
    await untilRoleCount("button", "数据表", 1, "only wide area chart renders 数据表 toggle");
    hits.chartTableOnlyNarrowFallbackRowsWithoutCanvasOrToggle = 1;

    await clickBtn("数据表");
    await untilRoleCount("button", "收起表格", 1, "area table expanded");
    await clickBtnRe(/A3[\s\S]{0,20}20\s*件/);
    await waitS(t => numField(t, "lastSel") === 2 && hasReadout(t, "A3", "20 件"), "area table row click sets internal 2");
    await untilRoleCount("button", /窄A[\s\S]{0,20}3\s*件/, 1, "narrow rows still single after area table expands");

    // Area keyboard Up/Down steps on focused canvas.
    await clickLineSlot(areaLbl, 0);
    await waitS(t => numField(t, "lastSel") === 0 && hasReadout(t, "A1", "5 件"), "area click slot 0 sets A1");
    await pressKey("ArrowDown");
    await waitS(t => numField(t, "lastSel") === 1 && hasReadout(t, "A2", "15 件"), "area ArrowDown steps +1 to A2");
    await pressKey("ArrowUp");
    await waitS(t => numField(t, "lastSel") === 0 && hasReadout(t, "A1", "5 件"), "area ArrowUp steps -1 to A1");
    await pressKey("End");
    await waitS(t => numField(t, "lastSel") === 2 && hasReadout(t, "A3", "20 件"), "area End to A3");

    const cBaseBefore = numField(await snap(), "selCalls");
    await clickBtn("异常基线");
    await untilText("数据超出有效数值范围", true, "nonfinite baseline triggers range message");
    await clickBtn("恢复基线");
    await waitS(t => strField(t, "badBase") === "false" && numField(t, "selCalls") === cBaseBefore && hasReadout(t, "A3", "20 件"),
      "baseline recovery keeps internal selection 2 without extra onSelect");
    hits.areaBaselineValidationAndInternalPreservation = 1;

    // Default kind title (title="") on narrow chart follows english toggle.
    await ensureEnglish(true);
    await untilText("Line chart", true, "default kind title English Line chart");
    assert.equal(await hasText("折线图"), false, "Chinese default kind title replaced in English");
    await ensureEnglish(false);
    await untilText("折线图", true, "default kind title Chinese 折线图");
    hits.chartDefaultKindTitleFollowsLanguage = 1;
  }

  // ========== 10. PaneMoney pure contracts & PaneBarPicker (scene=precision) ==========
  if (runPart("precision")) {
    await gotoScene("precision", /bp=1\/0 sCalls=0 dCalls=0/);
    const expectedMoney = "p1=1250 p0=7 p0dec=null pdot=1200 pneg=null pmore=null ptrim=350 pdotlead=null f1=0.05 f2=0 f3=123.456 c1=67 c2=1 c3=2 cover=null";
    await waitS(s => hasTextLine(s, expectedMoney) && hasTextLine(s, "moneyReqOk=true"), "PaneMoney exact parse/format/convert & require checks");
    hits.paneMoneyParseFormatConvertExactAndRequire = 1;

    await waitS(s => hasTextLine(s, "二 · 20"), "BarPicker initial description 二 · 20");
    const htmlBp0 = await surfHtml("柱状选择A");
    const htmlSingle0 = await surfHtml("单项柱");
    const htmlDis = await surfHtml("禁用柱");
    hits.precisionHtmlSamples = {multi: htmlBp0.slice(0, 360), single: htmlSingle0.slice(0, 360), disabled: htmlDis.slice(0, 360)};
    expectProgressNow(htmlBp0, 1, "BarPicker initial selected=1 progress value");
    assert.ok(!htmlSingle0.includes("aria-valuenow"), "count=1 BarPicker has no aria-valuenow progress range");
    assert.ok(!htmlSingle0.includes("aria-valuemin"), "count=1 BarPicker has no aria-valuemin range");
    assert.ok(htmlDis.includes("aria-disabled"), "disabled BarPicker exposes aria-disabled: " + htmlDis.slice(0, 300));
    hits.indexProgressSemanticsOmitsRangeForSingleItemAndKeepsForMulti = 1;

    // Click BarPicker at xFrac=0.5 -> (0.5*5).toInt() = 2 -> 三 · 30, focuses surface.
    await clickSurfNorm("柱状选择A", 0.5, 0.5);
    let s = await waitS(t => strField(t, "bp") === "2/1" && hasTextLine(t, "三 · 30"), "BarPicker click x=0.5 selects index 2 exactly once");
    expectProgressNow(await surfHtml("柱状选择A"), 2, "BarPicker aria-valuenow after click");

    // Keyboard nudge mapping: Left -1, Right +1, Up -vertical(+1 with default vertical=-1), Down vertical(-1), Home 0, End last.
    const bpKey = async (key, wantSel, wantDesc, wantCallDelta = 1) => {
      await page.waitForTimeout(650);
      const prevC = Number(strField(await snap(), "bp").split("/")[1]);
      await pressKey(key);
      return waitS(t => strField(t, "bp") === `${wantSel}/${prevC + wantCallDelta}` && hasTextLine(t, wantDesc),
        `BarPicker ${key} -> ${wantSel}/${prevC + wantCallDelta} (${wantDesc})`);
    };
    s = await bpKey("ArrowRight", 3, "四 · 40");
    s = await bpKey("ArrowDown", 2, "三 · 30"); // vertical=-1 -> Down delta -1
    s = await bpKey("ArrowUp", 3, "四 · 40"); // Up delta +1
    s = await bpKey("ArrowLeft", 2, "三 · 30");
    s = await bpKey("Home", 0, "一 · 10");
    s = await bpKey("ArrowLeft", 0, "一 · 10"); // clamped at 0, still calls onSelect(0)
    s = await bpKey("End", 4, "五 · 50");
    s = await bpKey("ArrowRight", 4, "五 · 50"); // clamped at 4, still calls onSelect(4)
    expectProgressNow(await surfHtml("柱状选择A"), 4, "BarPicker progress tracks selected=4");
    hits.barPickerKeyboardDirectionsHomeEndAndBoundaryClamp = 1;

    // Pointer click column & drag continuous selection.
    await clickSurfNorm("柱状选择A", 0.72, 0.5); // (0.72*5).toInt() = 3
    s = await waitS(t => Number(strField(t, "bp").split("/")[0]) === 3 && hasTextLine(t, "四 · 40"), "BarPicker click 0.72 -> index 3");
    {
      const b = await surfBox("柱状选择A");
      const prevC = Number(strField(s, "bp").split("/")[1]);
      await page.mouse.move(b.x + 0.12 * b.width, b.y + b.height * 0.5);
      await page.mouse.down();
      for (let i = 1; i <= 6; i++) {
        const xf = 0.12 + (0.86 - 0.12) * (i / 6);
        await page.mouse.move(b.x + xf * b.width, b.y + b.height * 0.5);
        await page.waitForTimeout(20);
      }
      await page.mouse.up();
      await waitS(t => strField(t, "bp")?.split("/")[0] === "4" && Number(strField(t, "bp").split("/")[1]) >= prevC + 3 && hasTextLine(t, "五 · 50"),
        "BarPicker drag updates selection continuously to index 4");
    }
    hits.barPickerPointerColumnClickAndDrag = 1;

    // Single item keyboard & click: stays 0, only sCalls changes; multi BarPicker untouched.
    await clickSurfNorm("单项柱", 0.5, 0.5);
    await waitS(t => numField(t, "sCalls") >= 1, "single bar click emits onSelect(0)");
    {
      const s0 = await snap();
      const sc0 = numField(s0, "sCalls");
      await pressKey("End");
      await pressKey("ArrowRight");
      await waitS(t => numField(t, "sCalls") === sc0 + 2 && strField(t, "bp")?.split("/")[0] === "4", "count=1 keys stay 0 and don't affect multi picker");
    }
    hits.barPickerSingleItemStaysZeroWithoutCrossTalk = 1;

    // Disabled BarPicker ignores clicks and keys; positive flush via enabled BarPicker proves zero callbacks.
    const dBefore = numField(await snap(), "dCalls");
    await clickSurfNorm("禁用柱", 0.9, 0.5);
    await pressKey("End");
    await pressKey("ArrowLeft");
    await page.waitForTimeout(1200); // >2 ARIA cycles
    await clickSurfNorm("柱状选择A", 0.1, 0.5); // positive flush on enabled picker
    await waitS(t => strField(t, "bp")?.split("/")[0] === "0", "positive flush changed enabled picker to 0");
    assert.equal(numField(await snap(), "dCalls"), dBefore, "disabled BarPicker emitted 0 callbacks despite click and keys");
    hits.barPickerDisabledZeroCallbacksPositiveFlush = 1;
  }

  // ========== 11. PaneRangeMeter, PaneDayGrid, PaneXYPad (scene=meter) ==========
  if (runPart("meter")) {
    await gotoScene("meter", /mt mv=50 mCalls=0 mEn=true ds=5 dCalls=0/);
    await waitS(s => hasTextLine(s, "温度尺 · 50") && hasTextLine(s, "月历格 六 · 18") && hasTextLine(s, "X 20% Y 30%"), "meter initial header texts");

    // RangeMeter pointer click x=0.5 -> 50, mCalls +1 (PrecisionSurface move on press once).
    await clickSurfNorm("温度尺", 0.5, 0.5);
    await waitS(t => numField(t, "mv") === 50 && numField(t, "mCalls") === 1 && hasTextLine(t, "温度尺 · 50"), "RangeMeter click 0.5 -> 50");
    const mKey = async (key, wantV, wantDelta = 1) => {
      await page.waitForTimeout(650);
      const c0 = numField(await snap(), "mCalls");
      await pressKey(key);
      return waitS(t => numField(t, "mv") === wantV && numField(t, "mCalls") === c0 + wantDelta && hasTextLine(t, "温度尺 · " + wantV),
        `RangeMeter ${key} -> ${wantV}`);
    };
    await mKey("ArrowRight", 51);
    await mKey("ArrowUp", 52); // RangeMeter default vertical=-1 -> Up +1
    await mKey("ArrowDown", 51); // Down -1
    await mKey("ArrowLeft", 50);
    await mKey("Home", 20); // range.first = 20
    await mKey("ArrowDown", 20); // clamped at 20, still onChange
    await mKey("End", 80); // range.last = 80
    await mKey("ArrowUp", 80); // clamped at 80, still onChange
    {
      const htmlM = await surfHtml("温度尺");
      expectProgressNow(htmlM, 80, "RangeMeter progress value 80");
      assert.ok(htmlM.includes("20") && htmlM.includes("80"), "RangeMeter range endpoints in semantics html");
    }
    hits.rangeMeterKeyboardDirectionsRangeAndProgressSemantics = 1;

    // RangeMeter click 0.25 -> 35, drag to 0.75 -> 65.
    await clickSurfNorm("温度尺", 0.25, 0.5);
    await waitS(t => numField(t, "mv") === 35, "RangeMeter click 0.25 -> 20+15=35");
    {
      const b = await surfBox("温度尺");
      await page.mouse.move(b.x + 0.25 * b.width, b.y + b.height * 0.5);
      await page.mouse.down();
      for (let i = 1; i <= 6; i++) {
        await page.mouse.move(b.x + (0.25 + 0.5 * i / 6) * b.width, b.y + b.height * 0.5);
        await page.waitForTimeout(20);
      }
      await page.mouse.up();
      await waitS(t => Math.abs(numField(t, "mv") - 65) <= 1, "RangeMeter drag to 0.75 -> 65±1");
    }
    hits.rangeMeterClickAndDragExactMapping = 1;

    // RangeMeter disabled: zero callbacks, enabled again recovers.
    await clickBtn("禁用温度尺");
    await waitS(t => strField(t, "mEn") === "false", "RangeMeter disabled in state");
    const mvDis = numField(await snap(), "mv");
    const mcDis = numField(await snap(), "mCalls");
    await clickSurfNorm("温度尺", 0.9, 0.5);
    await pressKey("Home");
    await pressKey("ArrowLeft");
    await page.waitForTimeout(1200);
    await clickSurfNorm("月历格", 0.75, 0.22); // positive flush on DayGrid
    await waitS(t => numField(t, "dCalls") >= 1, "positive flush DayGrid callback");
    assert.equal(numField(await snap(), "mCalls"), mcDis, "disabled RangeMeter mCalls unchanged");
    assert.equal(numField(await snap(), "mv"), mvDis, "disabled RangeMeter value unchanged");
    await clickBtn("启用温度尺");
    await waitS(t => strField(t, "mEn") === "true", "RangeMeter re-enabled");
    await clickSurfNorm("温度尺", 0.5, 0.5);
    await waitS(t => Math.abs(numField(t, "mv") - 50) <= 1 && numField(t, "mCalls") === mcDis + 1, "re-enabled RangeMeter emits again");
    hits.rangeMeterDisabledAndReEnableRecovery = 1;

    // DayGrid firstWeekday=4 (offset=3, columns=2). Verify leading/trailing empty slots add 0 callbacks via FIFO flush.
    {
      const dBefore = numField(await snap(), "dCalls");
      await clickSurfNorm("月历格", 0.25, 0.04); // col 0, row 0 -> index = 0+0-3 = -3 (leading empty) -> NO callback
      await clickSurfNorm("月历格", 0.25, 5.5 / 7); // col 0, row 5 -> index = 2 (labels[2]="三", values[2]=9)
      const s = await waitS(t => numField(t, "ds") === 2 && numField(t, "dCalls") === dBefore + 1 && hasTextLine(t, "月历格 三 · 9"),
        "DayGrid leading empty added 0 callbacks and valid index 2 added exactly 1");
      assert.ok(s, "leading empty FIFO proof snapshot");
      // Now select index 9 (col 1, row 5), then click trailing out-of-range (col 1, row 6 -> index 10) then ArrowUp (-1 -> 8).
      await clickSurfNorm("月历格", 0.75, 5.5 / 7);
      await waitS(t => numField(t, "ds") === 9 && numField(t, "dCalls") === dBefore + 2, "DayGrid index 9 selected");
      const dAt9 = dBefore + 2;
      await clickSurfNorm("月历格", 0.75, 6.5 / 7); // col 1, row 6 -> index = 7+6-3 = 10 out of range, NO callback, focuses canvas
      await pressKey("ArrowUp"); // from 9 moves -1 to 8 (labels[8]="九", values[8]=27)
      await waitS(t => numField(t, "ds") === 8 && numField(t, "dCalls") === dAt9 + 1 && hasTextLine(t, "月历格 九 · 27"),
        "trailing out-of-range click emitted 0 callbacks (ArrowUp flush added exactly 1) and moved 9->8");
    }
    hits.dayGridLeadingAndTrailingEmptyCellsIgnoredWithOriginalIndices = 1;

    // DayGrid nudge spatial mapping: Right +7, Left -7, Down +1, Up -1, Home 0, End last(9).
    await pressKey("Home");
    await waitS(t => numField(t, "ds") === 0, "DayGrid Home -> 0");
    await pressKey("ArrowRight");
    await waitS(t => numField(t, "ds") === 7, "DayGrid ArrowRight +7 -> 7");
    await pressKey("ArrowLeft");
    await waitS(t => numField(t, "ds") === 0, "DayGrid ArrowLeft -7 -> 0");
    await pressKey("ArrowDown");
    await waitS(t => numField(t, "ds") === 1, "DayGrid ArrowDown +1 -> 1");
    await pressKey("ArrowUp");
    await waitS(t => numField(t, "ds") === 0, "DayGrid ArrowUp -1 -> 0");
    await pressKey("End");
    await waitS(t => numField(t, "ds") === 9, "DayGrid End -> last 9");
    hits.dayGridSpatialNudgeDirectionsAndBounds = 1;

    // PaneXYPad click, drag, arrow steps (0.01) and non-arrow key (Enter) ignored with positive flush.
    await clickSurfNorm("二维板", 0.4, 0.6);
    let s = await waitS(t => Math.abs(numField(t, "xy") - 0.4) < 0.01 && Math.abs(numField(t, "xyY") - 0.6) < 0.01 && numField(t, "xyC") >= 1,
      "XYPad click maps normalized (0.4, 0.6)");
    {
      const b = await surfBox("二维板");
      await page.mouse.move(b.x + 0.4 * b.width, b.y + 0.6 * b.height);
      await page.mouse.down();
      for (let i = 1; i <= 8; i++) {
        await page.mouse.move(b.x + (0.4 + 0.45 * i / 8) * b.width, b.y + (0.6 - 0.45 * i / 8) * b.height);
        await page.waitForTimeout(20);
      }
      await page.mouse.up();
      s = await waitS(t => Math.abs(numField(t, "xy") - 0.85) < 0.01 && Math.abs(numField(t, "xyY") - 0.15) < 0.01,
        "XYPad drag to (0.85, 0.15)");
    }
    // Keyboard steps relative to current values; avoid boundary by normalizing via clicks first at 0.5,0.5.
    await clickSurfNorm("二维板", 0.5, 0.5);
    await waitS(t => Math.abs(numField(t, "xy") - 0.5) < 0.005 && Math.abs(numField(t, "xyY") - 0.5) < 0.005, "XYPad reset to center ~0.5");
    await page.waitForTimeout(650);
    s = await snap();
    const x0 = numField(s, "xy"), y0 = numField(s, "xyY"), c0 = numField(s, "xyC");
    await pressKey("Enter"); // non-arrow key -> onKey returns false, no onChange
    await pressKey("ArrowLeft");
    s = await waitS(t => numField(t, "xyC") === c0 + 1 && Math.abs(numField(t, "xy") - (x0 - 0.01)) < 0.0005 && Math.abs(numField(t, "xyY") - y0) < 0.0005,
      "XYPad Enter ignored (0 callbacks via flush) and ArrowLeft -0.01 x");
    const cL = numField(s, "xyC");
    await pressKey("ArrowUp");
    await waitS(t => numField(t, "xyC") === cL + 1 && Math.abs(numField(t, "xyY") - (y0 - 0.01)) < 0.0005, "XYPad ArrowUp -0.01 y");
    hits.xyPadClickDragArrowStepAndNonArrowKeyIgnored = 1;
  }

  // ========== 12. PaneCurrencyInput & composing guards & multi-currency (scene=currency) ==========
  if (runPart("currency")) {
    await gotoScene("currency", /cur cny=null\/\d+ fmt=- jpy=null\/1 jfmt=- jcur=JPY/);
    let s = await snap();
    const cnyCalls0 = Number(strField(s, "cny").split("/")[1]);
    await focusTextbox("CNY");
    await page.keyboard.insertText("12.5");
    s = await waitS(t => strField(t, "cny") === `1250/${cnyCalls0 + 1}` && strField(t, "fmt") === "12.50", "CNY 12.5 -> 1250 minor formatted 12.50");
    hits.currencyParseValidMinorAndFormatDisplay = 1;

    // Invalid "abc" -> error shown; additional invalid char doesn't re-emit null (LaunchedEffect keyed on amount).
    await page.keyboard.press("ControlOrMeta+a");
    await page.keyboard.insertText("abc");
    await untilText("金额不合法", true, "invalid CNY shows invalidText 金额不合法");
    s = await waitS(t => strField(t, "cnyTxt") === "abc", "cnyTxt=abc");
    const cInv = Number(strField(s, "cny").split("/")[1]);
    await page.keyboard.insertText("d"); // "abcd" still invalid -> amount stays null -> no new onValueChange
    await page.waitForTimeout(1200); // >2 ARIA cycles
    await clickRoleLocator(page.getByRole("textbox", {name: "CNY", exact: true}));
    await pressKey("End");
    s = await snap();
    assert.equal(strField(s, "cnyTxt"), "abcd", "second invalid char entered text state");
    assert.equal(Number(strField(s, "cny").split("/")[1]), cInv, "amount staying null across abc->abcd emits no extra onValueChange");
    assert.ok(await hasText("金额不合法"), "invalid hint still shown for abcd");
    hits.currencyInvalidTextShownAndNullAmountEmitsOnlyOnChange = 1;

    // Clearing invalid text hides invalidText (text.isBlank() branch).
    await page.keyboard.press("ControlOrMeta+a");
    await page.keyboard.press("Backspace");
    await untilText("金额不合法", false, "blank text hides invalid hint even when amount null");

    // Valid "12" -> 1200, then CDP real preedit "34" makes text "1234" (valid 123400) with composing=true -> onValueChange suppressed!
    await page.keyboard.press("ControlOrMeta+a");
    await page.keyboard.insertText("12");
    s = await waitS(t => strField(t, "cnyTxt") === "12" && strField(t, "cny").startsWith("1200/") && strField(t, "fmt") === "12.00",
      "CNY set to 12 -> 1200");
    const cBase = Number(strField(s, "cny").split("/")[1]);
    const cdp = await ctx.newCDPSession(page);
    await cdp.send("Input.imeSetComposition", {text: "34", selectionStart: 2, selectionEnd: 2});
    s = await waitS(t => strField(t, "cnyComp") === "true" && strField(t, "cnyTxt") === "1234", "CDP preedit produced cnyTxt=1234 composing=true");
    await page.waitForTimeout(1200); // ensure LaunchedEffect had multiple frames and did NOT emit
    s = await snap();
    assert.equal(strField(s, "cny"), `1200/${cBase}`, `composing guard blocks emitting valid parsed 123400 during preedit (got ${strField(s, "cny")})`);
    assert.equal(strField(s, "fmt"), "12.00", "displayed formatted value stays old 12.00 during preedit");
    assert.equal(await hasText("金额不合法"), false, "valid preedit text shows no invalid hint");
    await page.keyboard.insertText("34"); // commit preedit -> composing=false -> emits 123400 exactly once
    s = await waitS(t => strField(t, "cnyComp") === "false" && strField(t, "cny") === `123400/${cBase + 1}` && strField(t, "fmt") === "1234.00",
      "after commit onValueChange emits 123400 exactly once with format 1234.00");
    hits.currencyCdpPreeditSuppressesValidAmountUntilCommitOnce = 1;

    // JPY digits=0 rejects decimal point without changing null amount; then "120" emits once.
    const jCalls0 = Number(strField(await snap(), "jpy").split("/")[1]);
    await focusTextbox("JPY");
    await page.keyboard.insertText("12.5");
    await untilText("整数金额无效", true, "JPY digits=0 rejects 12.5 with 整数金额无效");
    s = await waitS(t => strField(t, "jpyTxt") === "12.5", "jpyTxt=12.5");
    assert.equal(Number(strField(s, "jpy").split("/")[1]), jCalls0, "JPY 12.5 amount null -> null no extra emit");
    await page.keyboard.press("ControlOrMeta+a");
    await page.keyboard.insertText("120");
    s = await waitS(t => strField(t, "jpy") === `120/${jCalls0 + 1}` && strField(t, "jfmt") === "120", "JPY 120 -> 120 minor jfmt=120");
    await untilText("整数金额无效", false, "JPY error cleared after valid integer");

    // JPY composing disables its multi-currency PaneSelect and suppresses emit until commit.
    await page.keyboard.press("End");
    await cdp.send("Input.imeSetComposition", {text: "4", selectionStart: 1, selectionEnd: 1});
    await waitS(t => strField(t, "jpyComp") === "true" && strField(t, "jpyTxt") === "1204", "JPY preedit 1204 composing=true");
    await untilPred(async () => page.getByRole("menu", {name: "JPY", exact: true}).isDisabled(), "JPY currency select disabled while composing");
    assert.equal(strField(await snap(), "jpy"), `120/${jCalls0 + 1}`, "JPY preedit suppressed emit");
    await page.keyboard.insertText("4"); // commit -> JPY text 1204 -> amount 1204
    await waitS(t => strField(t, "jpyComp") === "false" && strField(t, "jpy") === `1204/${jCalls0 + 2}`, "JPY commit emits 1204 once");
    await untilPred(async () => !(await page.getByRole("menu", {name: "JPY", exact: true}).isDisabled()), "JPY currency select re-enabled after composition");
    hits.currencyJpyDigitsZeroAndCurrencyDropdownDisabledDuringPreedit = 1;

    // Switch JPY currency via PaneSelect to USD -> textbox label & select follow, onValueChange re-emits current amount for new currency.
    await clickRoleLocator(page.getByRole("menu", {name: "JPY", exact: true}));
    await untilRoleCount("button", "USD", 1, "USD option shown in currency select");
    await clickRoleLocator(page.getByRole("button", {name: "USD", exact: true}));
    await waitS(t => strField(t, "jcur") === "USD" && strField(t, "jpy") === `1204/${jCalls0 + 3}`, "currency switched to USD re-emits current amount 1204");
    await focusTextbox("USD"); // also proves textbox label updated to USD
    await untilRoleCount("menu", "USD", 1, "currency menu displays USD");
    hits.currencySwitchUpdatesLabelAndReemitsAmount = 1;
    await cdp.detach();
  }

  // ========== 13. require(...) parameter guards on isolated ?case= pages ==========
  if (runPart("cases")) {
    const badPage = await ctx.newPage();
    const badLogs = [];
    badPage.on("pageerror", e => badLogs.push("pageerror:" + e.message));
    badPage.on("console", m => { if (m.type() === "error") badLogs.push("console:" + m.text()); });
    await wireLocal(badPage);
    const cases = [
      ["bar-empty", "PaneBarPicker empty values"],
      ["bar-bad-sel", "PaneBarPicker selected out of bounds"],
      ["bar-bad-labels", "PaneBarPicker labels size mismatch"],
      ["day-bad-weekday", "PaneDayGrid firstWeekday=0"],
      ["meter-bad-range", "PaneRangeMeter range.first >= range.last"],
      ["meter-bad-value", "PaneRangeMeter value outside range"],
      ["xy-bad-coord", "PaneXYPad coordinate outside 0..1"],
      ["live-bad-window", "PaneLiveLineChart windowSize=0"],
    ];
    const caseEvidence = {};
    for (const [cname, desc] of cases) {
      badLogs.length = 0;
      await badPage.goto(new URL(url.href).origin + "/?case=" + cname);
      for (let i = 0; i < 200 && badLogs.length === 0; i++) await badPage.waitForTimeout(60);
      assert.ok(badLogs.length > 0, `expected require failure on ?case=${cname} (${desc}), got 0 errors`);
      caseEvidence[cname] = badLogs[0].slice(0, 120);
    }
    await badPage.close();
    hits.requireGuardCasesThrownOnIsolatedPages = caseEvidence;
  }

  assert.deepEqual(errors, [], "main page page errors must stay empty: " + JSON.stringify(errors));
  hits.mainPageErrorsZero = 1;
  console.log("PASS charts-use " + JSON.stringify(hits));
} finally {
  await browser.close();
}
