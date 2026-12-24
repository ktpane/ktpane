// G4-01/G4-02/G4-03 (text inputs, OTP, search, combobox) + G8-01/G8-02 (PaneShare clipboard & invite).
import assert from "node:assert/strict";
import {createRequire} from "node:module";
const {chromium} = createRequire(import.meta.url)("playwright");
const url = new URL(process.argv[2]);
assert.match(url.origin, /^http:\/\/127\.0\.0\.1:\d+$/);

const browser = await chromium.launch();
const hits = {};
try {
  const ctx = await browser.newContext({viewport: {width: 1280, height: 900}, permissions: ["clipboard-read", "clipboard-write"]});
  const page = await ctx.newPage();
  page.setDefaultTimeout(8000);
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.route("**/*", r => {
    const u = new URL(r.request().url());
    if (u.origin === url.origin) return r.continue();
    return r.abort();
  });
  await page.routeWebSocket("ws://**/*", ws => ws.close());
  await page.goto(url.href);
  await page.waitForFunction(() => window.ktpaneReady === true, null, {timeout: 20000});

  const tree = () => page.locator("body").ariaSnapshot();
  const hasText = async s => (await page.getByText(s, {exact: true}).count()) > 0;
  const countRole = (role, name) => page.getByRole(role, {name, exact: true}).count();
  const until = async (re, label, tries = 160) => {
    for (let i = 0; i < tries; i++) {
      const s = await tree();
      if (re.test(s)) return s;
      await page.waitForTimeout(50);
    }
    throw Error("until failed " + label + " " + re + "\nlast: " + (await tree()).slice(0, 1200));
  };
  const untilCond = async (fn, label, tries = 160) => {
    for (let i = 0; i < tries; i++) {
      if (await fn()) return;
      await page.waitForTimeout(50);
    }
    throw Error("untilCond failed " + label);
  };
  const untilCountRole = async (role, name, n, label, tries = 160) => {
    for (let i = 0; i < tries; i++) {
      if ((await countRole(role, name)) === n) return;
      await page.waitForTimeout(50);
    }
    throw Error(`untilCountRole failed ${label}: ${role} "${name}" expected ${n}, got ${await countRole(role, name)}`);
  };
  const untilText = async (s, present, label, tries = 160) => {
    for (let i = 0; i < tries; i++) {
      if ((await hasText(s)) === present) return;
      await page.waitForTimeout(50);
    }
    throw Error(`untilText failed ${label}: "${s}" expected present=${present}, got ${await hasText(s)}`);
  };
  const clickBox = async b => {
    await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2);
    await page.waitForTimeout(60);
    await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2, {delay: 40});
    await page.waitForTimeout(120);
  };
  const clickRole = async (role, name) => {
    const b = await page.getByRole(role, {name, exact: true}).first().boundingBox();
    assert.ok(b && b.width > 0, `box for ${role} ${name}`);
    await clickBox(b);
  };
  const focusTextbox = async name => {
    await clickRole("textbox", name);
    await page.waitForTimeout(120);
  };

  // --- 1. PaneInputOTP: focus geometry, leading zero, filter, onComplete count, composition guard ---
  const otpBox0 = await (await page.getByRole("textbox", {name: "验证码"}).boundingBox());
  await focusTextbox("验证码");
  const otpBox1 = await (await page.getByRole("textbox", {name: "验证码"}).boundingBox());
  assert.ok(Math.abs(otpBox0.width - otpBox1.width) <= 1 && Math.abs(otpBox0.height - otpBox1.height) <= 1 &&
    Math.abs(otpBox0.x - otpBox1.x) <= 1, `OTP box geometry unchanged on focus: ${JSON.stringify(otpBox0)} -> ${JSON.stringify(otpBox1)}`);
  hits.otpFocusGeometryStable = 1;

  await page.keyboard.insertText("007012");
  await until(/\botp=1:007012\b/, "OTP leading-zero complete once");
  hits.otpLeadingZeroAndComplete = 1;

  await page.keyboard.press("ControlOrMeta+a");
  await page.keyboard.insertText("0a0b7c12x");
  await until(/otp=1:007012 otpComp=false otpTxt=00712 outerEsc=/, "non-digit chars filtered to 5 digits (00712), no premature complete");
  await page.keyboard.press("End");
  await page.keyboard.insertText("9");
  await until(/otp=2:007129 otpComp=false otpTxt=007129 outerEsc=/, "sixth valid digit completes to 007129");
  hits.otpFilterAndThreshold = 1;

  // Composition guard via real CDP preedit: 3 committed digits + 3 preedit digits -> no onComplete until commit.
  await page.keyboard.press("ControlOrMeta+a");
  await page.keyboard.insertText("123");
  await until(/otp=2:007129 otpComp=false otpTxt=123 outerEsc=/, "3 committed digits land in state text without completing");
  const cdpOtp = await ctx.newCDPSession(page);
  await cdpOtp.send("Input.imeSetComposition", {text: "456", selectionStart: 3, selectionEnd: 3});
  await until(/otp=2:007129 otpComp=true otpTxt=123456 outerEsc=/, "full 6 digits during composition preedit must NOT trigger onComplete");
  await page.keyboard.insertText("456"); // Input.insertText commits active preedit and ends composition
  await until(/otp=3:123456 otpComp=false otpTxt=123456 outerEsc=/, "committing preedit emits final full code 123456 and clears composition");
  assert.equal(await page.evaluate(() => !!window.ktpaneInput?.composing), false, "browser composing flag cleared after commit");
  hits.otpCompositionGuard = 1;

  // --- 2. PaneTextField / PaneFormField / PaneAutoTextArea ---
  await focusTextbox("基础输入");
  await page.keyboard.insertText("你好abc");
  await until(/tfLen=5 tfTxt=你好abc\b/, "PaneTextField insertText");
  await page.keyboard.press("ControlOrMeta+a");
  await page.keyboard.insertText("替换后");
  await until(/tfTxt=替换后(?=\s|$)/, "PaneTextField select-all replace");
  // Clipboard paste path probe (record behaviour honestly).
  await page.keyboard.press("ControlOrMeta+a");
  await page.evaluate(() => navigator.clipboard.writeText("粘贴词"));
  await page.keyboard.press("ControlOrMeta+v");
  await page.waitForTimeout(700);
  const tfAfterPaste = (await tree()).match(/tfTxt=([^\s]+)/)[1];
  hits.textFieldPasteObserved = tfAfterPaste;
  if (tfAfterPaste !== "粘贴词") {
    await page.keyboard.press("ControlOrMeta+a");
    await page.keyboard.insertText("文本通路");
    await until(/tfTxt=文本通路(?=\s|$)/, "PaneTextField insertText fallback verified");
  }

  assert.equal(await countRole("textbox", "基础输入"), 1);
  const tfInvalidBefore = await page.getByRole("textbox", {name: "基础输入"}).getAttribute("aria-invalid");
  await clickRole("button", "设输入错误");
  await until(/tfErrSet=true\b/, "PaneTextField error parameter set");
  const tfInvalidDuring = await page.getByRole("textbox", {name: "基础输入"}).getAttribute("aria-invalid");
  const tfHtmlDuring = await page.getByRole("textbox", {name: "基础输入"}).evaluate(el => el.outerHTML);
  assert.equal(await page.getByText("基础格式不对", {exact: true}).count(), 0,
    "PaneTextField has no visible error slot; Web ARIA mirror does not serialize SemanticsProperties.Error");
  await clickRole("button", "清输入错误");
  await until(/tfErrSet=false\b/, "PaneTextField error cleared");
  const tfInvalidAfter = await page.getByRole("textbox", {name: "基础输入"}).getAttribute("aria-invalid");
  assert.equal(tfInvalidDuring, tfInvalidBefore, "Web aria-invalid unchanged across PaneTextField error (platform mirror limit)");
  assert.equal(tfInvalidAfter, tfInvalidBefore);
  hits.textFieldErrorWebSemantics = JSON.stringify({
    ariaInvalidBefore: tfInvalidBefore, ariaInvalidDuring: tfInvalidDuring, ariaInvalidAfter: tfInvalidAfter,
    hasAriaInvalidAttrDuring: tfHtmlDuring.includes("aria-invalid"), hasAriaErrormessage: tfHtmlDuring.includes("aria-errormessage"),
    visibleErrorText: false,
  });

  await untilText("填写说明文本", true, "form helper initially visible");
  await clickRole("button", "设表单错误");
  await untilText("邮箱格式有误", true, "PaneFormField error text visible");
  await untilText("填写说明文本", false, "helper hidden while error present");
  await clickRole("button", "清表单错误");
  await untilText("邮箱格式有误", false, "blank error clears error slot");
  await untilText("填写说明文本", true, "helper restored after blank error");
  await untilText("表单必填 *", true, "required caption adds *");
  await untilCountRole("textbox", "表单必填 *", 1, "required textbox label uses caption with *");
  hits.formFieldHelperErrorSwap = 1;

  await focusTextbox("多行备注");
  await page.keyboard.insertText("第一行");
  await page.keyboard.press("Enter");
  await page.keyboard.insertText("第二行");
  await until(/areaTxt=第一行\\n第二行/, "PaneAutoTextArea Enter inserts newline without submit");
  hits.autoTextAreaEnterNewline = 1;

  // --- 3. PaneSearchField ---
  await focusTextbox("站内搜索");
  await page.keyboard.insertText("  苹果  ");
  await page.keyboard.press("Enter");
  await until(/sCalls=1 sLast=苹果(?=\s|$)/, "SearchField Enter onSearch trims query");
  const escBeforeNonEmpty = Number((await tree()).match(/outerEsc=(\d+)/)[1]);
  await page.keyboard.press("Escape");
  // Placeholder is canvas-painted inside the textbox semantics boundary (absent from Web ARIA mirror);
  // assert exact TextFieldState.text via status line and outerEsc consumption from the same snapshot.
  const sEscClear = await until(/\bsTxt= tTxt=/, "Esc on non-empty search clears search state text");
  assert.equal(Number(sEscClear.match(/outerEsc=(\d+)/)[1]), escBeforeNonEmpty, "Esc clearing search is consumed (outerEsc unchanged)");
  await page.keyboard.insertText("补");
  await until(/sTxt=补(?=\s|$)/, "focus returned to search field after clear/Esc (insertText lands in 站内搜索)");
  await page.keyboard.press("ControlOrMeta+a");
  await page.keyboard.press("Backspace");
  await until(/\bsTxt= tTxt=/, "clear text for empty Esc");
  await until(/\bsTxt= tTxt=/, "search text empty before empty Esc");
  await page.keyboard.press("Escape");
  await until(new RegExp("outerEsc=" + (escBeforeNonEmpty + 1) + "\\b"), "Esc on empty search passes to outer");
  hits.searchEnterTrimEscLayering = 1;

  // Clear button restores focus + text.
  await focusTextbox("站内搜索");
  await page.keyboard.insertText("清空我");
  await until(/sTxt=清空我(?=\s|$)/, "clear button precondition text entered");
  await clickRole("button", "清空");
  await until(/\bsTxt= tTxt=/, "clear button empties search state text");
  await page.keyboard.insertText("焦");
  await until(/sTxt=焦(?=\s|$)/, "clear button returns focus to search textbox");
  await page.keyboard.press("ControlOrMeta+a");
  await page.keyboard.press("Backspace");
  await until(/\bsTxt= tTxt=/, "search text cleared before composition test");

  // IME composition guards on SearchField via real CDP preedit (state.composition snapshot -> recomposes canClear).
  // In real composition the browser IME session owns Enter/Escape: neither onSearch nor clear nor outer bubble fires.
  await focusTextbox("站内搜索");
  await page.keyboard.press("ControlOrMeta+a");
  await page.keyboard.press("Backspace");
  await until(/\bsTxt= tTxt=/, "search text empty before CDP preedit");
  const scBefore = Number((await tree()).match(/sCalls=(\d+)/)[1]);
  const escBeforeComp = Number((await tree()).match(/outerEsc=(\d+)/)[1]);
  const cdpSearch = await ctx.newCDPSession(page);
  await cdpSearch.send("Input.imeSetComposition", {text: "组词", selectionStart: 2, selectionEnd: 2});
  await until(/sTxt=组词(?=\s|$)/, "CDP preedit text 组词 present in search state");
  await untilCond(async () => await page.getByRole("button", {name: "清空", exact: true}).isDisabled(), "clear disabled during composition preedit");
  await page.keyboard.press("Enter");
  await page.keyboard.press("Escape");
  await page.waitForTimeout(1200); // >2 ARIA flush cycles before negative assertions
  const sCompGuard = await tree();
  assert.equal(Number(sCompGuard.match(/\bsCalls=(\d+)/)[1]), scBefore, "Enter during composition does not call onSearch");
  assert.match(sCompGuard, /sTxt=组词(?=\s|$)/, "Esc during composition does not clear preedit text");
  assert.equal(Number(sCompGuard.match(/\bouterEsc=(\d+)/)[1]), escBeforeComp, "Enter/Esc during real preedit stay in IME session (do not bubble to outer)");
  assert.equal(await page.getByRole("button", {name: "清空", exact: true}).isDisabled(), true, "clear stays disabled while preedit active");
  await page.keyboard.insertText("组词"); // commits preedit, ends composition
  await untilCond(async () => !(await page.getByRole("button", {name: "清空", exact: true}).isDisabled()), "clear re-enabled after composition commit");
  assert.equal(await page.evaluate(() => !!window.ktpaneInput?.composing), false, "browser composition flag false after commit");
  await focusTextbox("站内搜索");
  await page.keyboard.press("Enter");
  const sAfterCompEnter = await until(/sLast=组词(?=\s|$)/, "Enter after composition commit triggers onSearch with committed text");
  assert.equal(Number(sAfterCompEnter.match(/\bsCalls=(\d+)/)[1]), scBefore + 1, "onSearch called exactly once across preedit+commit Enter sequence");
  hits.searchCompositionGuards = 1;
  hits.searchPreeditEscOuterDelta = 0;

  // Pill iconClear only rendered when non-empty.
  await untilCountRole("button", "胶囊清空", 0, "pill iconClear hidden when empty");
  await focusTextbox("胶囊搜索");
  await page.keyboard.insertText("梨");
  await untilCountRole("button", "胶囊清空", 1, "pill iconClear appears on text");
  await clickRole("button", "胶囊清空");
  await untilCountRole("button", "胶囊清空", 0, "pill iconClear disappears after clear");
  hits.searchPillIconClear = 1;

  // Trailing slot independent of search and text.
  const tCalls0 = Number((await tree()).match(/tCalls=(\d+)/)[1]);
  const sCalls0 = Number((await tree()).match(/sCalls=(\d+)/)[1]);
  await clickRole("button", "附加筛选");
  const sTrail = await until(new RegExp("tCalls=" + (tCalls0 + 1) + "\\b"), "trailing button increments its own counter");
  assert.equal(Number(sTrail.match(/\bsCalls=(\d+)/)[1]), sCalls0, "trailing click does not trigger onSearch");
  await focusTextbox("尾槽搜索");
  await page.keyboard.insertText("尾词");
  await until(/tTxt=尾词(?=\s|$)/, "trailing search field received text");
  await clickRole("button", "尾清空");
  await until(/\btTxt=(?=$|\s)/, "尾清空 clears trailing field state text");
  assert.equal(await countRole("button", "附加筛选"), 1, "trailing button persists after text clear");
  await page.keyboard.insertText("尾");
  await until(/tTxt=尾(?=\s|$)/, "尾清空 returned focus to 尾槽搜索 textbox");
  hits.searchTrailingSlot = 1;

  // Legacy positional signature + trailing lambda binds onSearch.
  await focusTextbox("旧签名搜索");
  await page.keyboard.insertText("旧接口词");
  await page.keyboard.press("Enter");
  await until(/leg=1:旧接口词(?=\s|$)/, "legacy trailing lambda bound to onSearch");
  hits.searchLegacyTrailingLambda = 1;

  // --- 4. PaneCombobox ---
  await clickRole("button", "选择组合项");
  await untilCountRole("textbox", "组合搜索框", 1, "combobox popup opens with search field");
  await clickRole("textbox", "组合搜索框");
  await page.keyboard.insertText("乙");
  await untilCountRole("button", "乙二", 1, "filtered 乙二 visible");
  await untilCountRole("button", "甲一", 0, "甲一 filtered out");
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("Enter");
  await until(/\bcb=2\/1\b/, "ArrowDown + Enter selects 乙三 -> original index 2");
  await untilCountRole("textbox", "组合搜索框", 0, "combobox closed after select");
  await untilCountRole("button", "乙三", 1, "trigger label updated to selected option");
  hits.comboboxFilterAndOriginalIndex = 1;

  // Reopen resets query and shows ✓ marker on selected option.
  await clickRole("button", "乙三");
  await untilCountRole("textbox", "组合搜索框", 1, "combobox reopened");
  await untilCountRole("button", "甲一", 1, "query reset after reopen so 甲一 visible again");
  await untilCountRole("button", "✓ 乙三", 1, "selected option carries ✓ prefix");
  await clickRole("textbox", "组合搜索框");
  await page.keyboard.insertText("zzz");
  await untilText("没有组合匹配", true, "emptyText shown for no matches");
  await untilCountRole("button", "甲一", 0, "all options filtered out on empty match");
  const cbBefore = (await tree()).match(/\bcb=(\d+)\/(\d+)/);
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("Enter");
  await page.keyboard.press("Escape"); // positive flush: Esc processed after ArrowDown/Enter and closes popup
  await untilCountRole("textbox", "组合搜索框", 0, "Esc closes combobox (after empty Enter kept it open)");
  const sAfterEmpty = await tree();
  assert.ok(sAfterEmpty.match(new RegExp("\\bcb=" + cbBefore[1] + "/" + cbBefore[2] + "\\b")),
    "Arrow/Enter on empty matches does not fire onSelect, popup stayed open until Esc");
  // Focus restored to trigger: ArrowDown on ActionPopup trigger reopens it (retry idempotently for async focus return).
  for (let attempt = 0; attempt < 6 && (await countRole("textbox", "组合搜索框")) === 0; attempt++) {
    await page.keyboard.press("ArrowDown");
    for (let k = 0; k < 16; k++) {
      if ((await countRole("textbox", "组合搜索框")) === 1) break;
      await page.waitForTimeout(60);
    }
  }
  await untilCountRole("textbox", "组合搜索框", 1, "ArrowDown on refocused combobox trigger reopens popup (focus restored)");
  await page.keyboard.press("Escape");
  await untilCountRole("textbox", "组合搜索框", 0, "cleanup close combobox");
  hits.comboboxReopenAndFocusReturn = 1;

  // --- 5. PaneShare on ?scene=share (clipboard granted context) ---
  const shareUrl = new URL(url.href);
  shareUrl.searchParams.set("scene", "share");
  const shareLink = "https://share.invalid/d/abc123";
  await page.goto(shareUrl.href);
  await page.waitForFunction(() => window.ktpaneReady === true, null, {timeout: 20000});
  await until(/\binv=0 batch=- role=-(?=\s|$)/, "Share scene mounted");
  await clickRole("button", "复制链接");
  await untilCountRole("button", "已复制", 1, "Share button switches to 已复制 on real clipboard write");
  const clipVal = await page.evaluate(() => navigator.clipboard.readText());
  assert.equal(clipVal, shareLink, "clipboard.readText matches share link");
  hits.shareClipboardGranted = 1;

  // Invite validation chain + role select + failure retention.
  await clickRole("button", "添加");
  await untilText("请输入邮箱地址", true, "empty invite shows 请输入邮箱地址");
  await focusTextbox("邮箱，多个用逗号分隔");
  await page.keyboard.press("ControlOrMeta+a");
  await page.keyboard.insertText("not-an-email");
  await clickRole("button", "添加");
  await untilText("请检查邮箱格式", true, "invalid email shows 请检查邮箱格式");
  await focusTextbox("邮箱，多个用逗号分隔");
  await page.keyboard.press("ControlOrMeta+a");
  await page.keyboard.insertText("A@example.com");
  await clickRole("button", "添加");
  await untilText("邮箱已存在或重复", true, "duplicate existing email shows 邮箱已存在或重复");
  await focusTextbox("邮箱，多个用逗号分隔");
  await page.keyboard.press("ControlOrMeta+a");
  await page.keyboard.insertText("new1@example.com, new2@example.com");
  await clickRole("button", "添加");
  await untilText("邮箱已存在或重复", false, "adding valid pending addresses clears previous validation error");
  assert.equal(await countRole("button", "添加"), 1);
  assert.equal(await countRole("textbox", "邮箱，多个用逗号分隔"), 1);
  assert.ok((await tree()).includes("new1@example.com") && (await tree()).includes("new2@example.com"), "both pending email chips shown");
  hits.shareInviteValidation = 1;

  // Invite role PaneSelect exposes the current option as its accessible name (inner trigger overrides outer contentDescription).
  // Initial menus named 可查看: nth(0) = invite role row (rendered above member list), nth(1) = member a@example.com.
  assert.equal(await countRole("menu", "可查看"), 2, "two 可查看 role menus before changing invite role");
  await clickRole("menu", "可查看");
  await untilCountRole("button", "可编辑", 1, "role menu opened with 可编辑 option");
  await clickRole("button", "可编辑");
  await untilCountRole("menu", "可编辑", 1, "invite role menu now shows 可编辑 while member menu stays 可查看");
  await untilCountRole("menu", "可查看", 1, "member role menu unchanged at 可查看");
  assert.match(await tree(), /\brc=-(?=\s|$)/, "invite role selection does not fire member onRoleChange");

  // Inject invite failure -> failure text, pending retained, no success text.
  await clickRole("button", "下次邀请失败");
  await until(/\bfailNext=true\b/, "failNext armed before clicking invite");
  await clickRole("button", "邀请");
  await untilText("模拟邀请被拒", true, "onInvite error string rendered");
  assert.equal(await hasText("已添加成员"), false, "failed invite does not show success");
  const sFail = await until(/inv=1 batch=new1@example\.com\|new2@example\.com role=可编辑(?=\s|$)[^\n]*failNext=false/, "onInvite received original batch & selected role, failNext auto-reset");
  assert.ok(sFail.includes("new1@example.com") && sFail.includes("new2@example.com"), "pending chips retained after failed invite");
  // Retry succeeds (failNext auto-reset to false).
  await clickRole("button", "邀请");
  await until(/\binv=2\b/, "second invite attempted");
  await untilText("已添加成员", true, "retry success shows 已添加成员");
  await untilText("模拟邀请被拒", false, "retry success clears previous failure text");
  // Locked member has badge not role menu nor remove button; unlocked member has remove action.
  assert.equal(await countRole("button", "移除 locked@example.com"), 0, "locked member has no remove button");
  const rmBtn = page.getByRole("button", {name: /移除.*a@example\.com/});
  assert.ok((await rmBtn.count()) >= 1, "unlocked member remove button present");
  hits.shareInviteFlowAndFailureRecovery = 1;

  // --- 6. PaneShare clipboard denied: manual fallback, no Tauri IPC, no permission query ---
  const denyCtx = await browser.newContext({viewport: {width: 1280, height: 900}});
  await denyCtx.addInitScript(() => {
    window.__tauriCalls = 0;
    window.__permCalls = 0;
    window.__TAURI_INTERNALS__ = {
      invoke: (...args) => { window.__tauriCalls++; return Promise.reject(new Error("ipc-blocked")); }
    };
    if (navigator.permissions && navigator.permissions.query) {
      const origQ = navigator.permissions.query.bind(navigator.permissions);
      navigator.permissions.query = desc => { window.__permCalls++; return origQ(desc); };
    }
    const deniedWrite = () => Promise.reject(new Error("clipboard-denied"));
    try {
      Object.defineProperty(navigator.clipboard, "writeText", {value: deniedWrite, configurable: true});
    } catch (_) {}
    window.addEventListener("DOMContentLoaded", () => {
      try { Object.defineProperty(navigator.clipboard, "writeText", {value: deniedWrite, configurable: true}); } catch (_) {}
    });
  });
  const dpage = await denyCtx.newPage();
  dpage.setDefaultTimeout(8000);
  dpage.on("pageerror", e => errors.push("deny:" + e.message));
  await dpage.route("**/*", r => {
    const u = new URL(r.request().url());
    if (u.origin === url.origin) return r.continue();
    return r.abort();
  });
  await dpage.routeWebSocket("ws://**/*", ws => ws.close());
  await dpage.goto(shareUrl.href);
  await dpage.waitForFunction(() => window.ktpaneReady === true, null, {timeout: 20000});
  // Ensure writeText override sticks even if clipboard object was non-configurable at init.
  await dpage.evaluate(() => {
    try { navigator.clipboard.writeText = () => Promise.reject(new Error("clipboard-denied")); } catch (_) {}
  });
  {
    const b = await dpage.getByRole("button", {name: "复制链接", exact: true}).boundingBox();
    assert.ok(b, "denied copy button box");
    await dpage.mouse.move(b.x + b.width / 2, b.y + b.height / 2);
    await dpage.waitForTimeout(60);
    await dpage.mouse.click(b.x + b.width / 2, b.y + b.height / 2, {delay: 40});
  }
  for (let i = 0; i < 80; i++) {
    if ((await dpage.getByText("无法自动复制，请选择下方链接手动复制", {exact: true}).count()) > 0) break;
    await dpage.waitForTimeout(50);
  }
  assert.equal(await dpage.getByText("无法自动复制，请选择下方链接手动复制", {exact: true}).count(), 1, "clipboard denial shows manual copy hint");
  assert.equal(await dpage.getByRole("button", {name: "已复制", exact: true}).count(), 0, "denied write never shows 已复制");
  assert.equal(await dpage.getByRole("button", {name: "复制链接", exact: true}).count(), 1, "copy button label unchanged on denial");
  assert.ok((await dpage.getByText(shareLink, {exact: true}).count()) >= 1, "share link text present for manual selection");
  const probes = await dpage.evaluate(() => ({tauri: window.__tauriCalls, perm: window.__permCalls}));
  assert.deepEqual(probes, {tauri: 0, perm: 0}, "writePaneClipboard touches neither host IPC nor permissions.query");
  hits.shareClipboardDeniedNoIpc = 1;

  assert.deepEqual(errors, [], "page errors: " + JSON.stringify(errors));
  console.log("PASS inputs-text " + JSON.stringify(hits));
} finally {
  await browser.close();
}
