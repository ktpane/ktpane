// G4-03 (reference editing/snapshot), G4-04 (IME composition/CDP/async race/Enter semantics), PaneCommand.
import assert from "node:assert/strict";
import {createRequire} from "node:module";
const {chromium} = createRequire(import.meta.url)("playwright");
const url = new URL(process.argv[2]);
assert.match(url.origin, /^http:\/\/127\.0\.0\.1:\d+$/);

const browser = await chromium.launch();
const hits = {};
try {
  const ctx = await browser.newContext({viewport: {width: 1280, height: 900}});
  const page = await ctx.newPage();
  page.setDefaultTimeout(8000);
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.route("**/*", r => new URL(r.request().url()).origin === url.origin ? r.continue() : r.abort());
  await page.routeWebSocket("ws://**/*", ws => ws.close());
  await page.goto(url.href);
  await page.waitForFunction(() => window.ktpaneReady === true, null, {timeout: 20000});

  const tree = () => page.locator("body").ariaSnapshot();
  const countRole = (role, name) => page.getByRole(role, {name, exact: true}).count();
  const untilCount = async (role, name, n, tries = 120) => {
    for (let i = 0; i < tries; i++) {
      if ((await countRole(role, name)) === n) return;
      await page.waitForTimeout(50);
    }
    throw Error(`untilCount failed: ${role} "${name}" expected ${n}, got ${await countRole(role, name)}`);
  };
  const until = async (re, label, tries = 120) => {
    for (let i = 0; i < tries; i++) {
      const s = await tree();
      if (re.test(s)) return s;
      await page.waitForTimeout(50);
    }
    throw Error("until failed " + label + " " + re + "\nlast: " + (await tree()).slice(0, 800));
  };
  const untilText = async (s, present, label, tries = 200) => {
    for (let i = 0; i < tries; i++) {
      const c = await page.getByText(s, {exact: true}).count();
      if ((c > 0) === present) return;
      await page.waitForTimeout(50);
    }
    const last = await tree();
    throw Error("untilText failed " + label + " " + s + "\nlast: " + last.slice(0, 1600));
  };
  const clickRole = async (role, name) => {
    const loc = page.getByRole(role, {name, exact: true}).first();
    const b = await loc.boundingBox();
    assert.ok(b && b.width > 0, `box for ${role} ${name}`);
    await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2);
    await page.waitForTimeout(60);
    await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2, {delay: 40});
    await page.waitForTimeout(130);
  };
  const focusEditor = async () => {
    await clickRole("textbox", "编辑器输入");
    await page.waitForTimeout(120);
  };
  const clearComposer = async () => {
    await clickRole("button", "清空编辑器");
    await until(/cRefN=0\b/, "composer cleared refs");
    await focusEditor();
    await page.waitForTimeout(100);
  };
  const statNum = async name => {
    const m = (await tree()).match(new RegExp(name + "=(\\d+)"));
    assert.ok(m, "stat " + name);
    return Number(m[1]);
  };
  const statBool = async name => {
    const m = (await tree()).match(new RegExp(name + "=(true|false)"));
    assert.ok(m, "bool stat " + name);
    return m[1] === "true";
  };

  // --- 0. TextFieldState.replaceSelection (UTF-16, reversed selection, collapsed insert) ---
  assert.match(await tree(), /rsLen=14\b/, "initial UTF-16 length of a+emoji(11)+中+b is 14");
  await clickRole("button", "反向选区");
  await until(/rsSel=1\.\.12\b/, "reversed TextRange(12,1) exposes min=1 max=12");
  await clickRole("button", "执行替换");
  await until(/rsRet=3\.\.3 rsSel=3\.\.3 rsLen=5 rsTxt=a中X中b/, "replaceSelection replaces [min,max) of reversed selection");
  await clickRole("button", "空选区位置");
  await until(/rsSel=1\.\.1\b/, "collapsed caret at 1");
  await clickRole("button", "执行替换");
  await until(/rsRet=3\.\.3 rsSel=3\.\.3 rsLen=7 rsTxt=a中X中X中b/, "collapsed selection inserts and returns caret range");
  await clickRole("button", "重置替换串");
  await until(/rsLen=14 rsTxt=a/, "replace string reset");
  hits.replaceSelectionUtf16ReversedCollapsed = 1;

  // --- 1. Same label different ids -> identity onPick, ref range, no accidental submit ---
  await clearComposer();
  await page.keyboard.insertText("@");
  await page.getByRole("button", {name: /甲详情/}).waitFor({state: "visible"});
  await page.getByRole("button", {name: /乙详情/}).waitFor({state: "visible"});
  assert.equal(await statBool("sugVis"), true, "sugVis true while candidates shown");
  await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(120);
  await page.keyboard.press("Enter");
  await until(/pickId=b2\|@笔记\|src-members\b/, "ArrowDown+Enter picks id=b2 (not same-label a1)");
  assert.equal(await statNum("cPick"), 1, "onPick called once");
  assert.equal(await statNum("cSubmit"), 0, "choosing suggestion with Enter never submits form");
  await until(/cRefN=1 cRefs=b2:0:3\b/, "reference range b2 [0,3)");
  await until(/cText=@笔记 cSel=3\.\.3\b/, "document text is @笔记 with collapsed caret 3");
  await until(/sugVis=false\b/, "suggestions hidden after choose");
  hits.composerSameLabelDifferentId = 1;

  // --- 2. Atomic reference Backspace ---
  await page.keyboard.press("Backspace");
  const sAfterDel = await until(/cRefN=0\s+cRefs=\s+cText=\s+cSel=0\.\.0\b/, "Backspace atomically clears reference, text and resets caret to 0");
  assert.ok(sAfterDel.includes("cPick=1 "), "Backspace does not fire onPick");
  hits.composerAtomicDelete = 1;

  // --- 3. Reference shift on prefix insert + snapshot/restore round-trip ---
  await clearComposer();
  await page.keyboard.insertText("前言@");
  await page.getByRole("button", {name: /甲详情/}).waitFor({state: "visible"});
  await page.keyboard.press("Enter"); // picks first choice a1
  await until(/pickId=a1\|@笔记\|src-members/, "first choice a1 picked");
  await until(/cRefN=1 cRefs=a1:2:5\b/, "ref a1 at start=2 end=5");
  await until(/cText=前言@笔记(?=\s|$)/, "text 前言@笔记");
  await focusEditor();
  await page.keyboard.press("Home");
  await page.waitForTimeout(150);
  await page.keyboard.insertText("头");
  await until(/cRefN=1 cRefs=a1:3:6\b/, "ref range shifts +1 after prefix insertion");
  await until(/cText=头前言@笔记 cSel=1\.\.1\b/, "text & caret after prefix insert");
  await clickRole("button", "拍快照");
  await until(/cRev=7\b/, "snapshot captured with revision 7");
  await clickRole("button", "改乱文本");
  const sMut = await until(/cText=XYZ\b/, "document mutated after snapshot");
  assert.match(sMut, /cRefN=0\b/, "mutated document also cleared references");
  await clickRole("button", "恢复快照");
  await until(/cRefN=1 cRefs=a1:3:6\b/, "snapshot restore recovers exact reference range");
  await until(/cText=头前言@笔记 cSel=1\.\.1 .*cRev=7/, "snapshot restore recovers text and caret");
  hits.composerRefShiftAndSnapshot = 1;

  // --- 4. Undo / redo of reference insertion (Cmd/Ctrl+Z then Cmd/Ctrl+Shift+Z) ---
  await clearComposer();
  await page.keyboard.insertText("@");
  await page.getByRole("button", {name: /甲详情/}).waitFor({state: "visible"});
  await page.keyboard.press("Enter");
  await until(/cRefN=1 cRefs=a1:0:3 cText=@笔记(?=\s|$)/, "reference inserted before undo");
  await page.waitForTimeout(250);
  await page.keyboard.press("ControlOrMeta+z");
  await until(/cRefN=0\b/, "undo removes reference entry");
  await until(/cText=@\s/, "undo restores pre-pick text @");
  await page.keyboard.press("ControlOrMeta+Shift+z");
  await until(/cRefN=1 cRefs=a1:0:3 cText=@笔记(?=\s|$)/, "redo restores text and reference together");
  hits.composerReferenceUndoRedo = 1;

  // --- 5. Out-of-order async source: slow older query must not overwrite newer ---
  await clearComposer();
  await page.keyboard.insertText("@n");
  await page.keyboard.insertText("o"); // query becomes "no" well before 350ms slow "n"
  await until(/cText=@no\b/, "query advanced to @no");
  for (let i = 0; i < 200; i++) {
    if ((await page.getByRole("button", {name: /新查询结果/}).count()) > 0) break;
    await page.waitForTimeout(50);
  }
  assert.ok((await page.getByRole("button", {name: /新查询结果/}).count()) > 0, "new query candidate button with detail 新查询结果 rendered");
  await page.waitForTimeout(700); // well past the 350ms slow "n" response
  assert.equal(await page.getByRole("button", {name: /旧查询结果/}).count(), 0, "cancelled slow query never overwrites newer results");
  await page.keyboard.press("Enter");
  await until(/pickId=fast-no\|@新结果\|src-members/, "Enter picks the new result identity fast-no");
  hits.composerAsyncRaceCancelled = 1;

  // --- 6. Pending (focus stays in editor, typing appends) -> resolves to empty; first Enter closes only, second submits ---
  await clearComposer();
  await page.keyboard.insertText("@pend");
  await untilText("查找中…", true, "pending indicator 查找中… shown");
  await page.keyboard.insertText("x"); // editor must still own focus
  await until(/cText=@pendx\b/, "typing during pending reaches editor (focus retained)");
  await untilText("查找中…", false, "pending indicator clears after resolve", 80);
  await untilText("没有匹配项", true, "no-match text shown after pending empty result");
  const subBeforeEmptyEnter = await statNum("cSubmit");
  await page.keyboard.press("Enter");
  await until(/sugVis=false\b/, "first Enter on no-match dismisses candidates only");
  assert.equal(await statNum("cSubmit"), subBeforeEmptyEnter, "first Enter on empty candidates does NOT submit");
  await page.keyboard.press("Enter");
  await until(new RegExp("\\bcSubmit=" + (subBeforeEmptyEnter + 1) + "\\b"), "second Enter after candidates dismissed submits");
  hits.composerPendingFocusAndTwoEnterSemantics = 1;

  // --- 7. Failing source -> "<title> 暂不可用" (not 没有匹配项), Esc layering ---
  await clearComposer();
  await page.keyboard.insertText("@fail");
  await untilText("成员 暂不可用", true, "failed source shows 成员 暂不可用");
  assert.equal(await page.getByText("没有匹配项", {exact: true}).count(), 0, "failure text is not confused with no-match text");
  const esc0 = await statNum("outerEsc");
  await page.keyboard.press("Escape");
  await until(/sugVis=false\b/, "first Esc closes suggestion popup");
  await page.waitForTimeout(200);
  assert.equal(await statNum("outerEsc"), esc0, "Esc consumed by composer does not bubble to outer");
  await page.keyboard.press("Escape");
  await until(new RegExp("\\bouterEsc=" + (esc0 + 1) + "\\b"), "second Esc (no popup) bubbles to outer");
  hits.composerFailureAndEscLayering = 1;

  // --- 8a. DOM composition guard (keyboard routing only; Groups-style synthetic browser composition flag) ---
  await clearComposer();
  await page.keyboard.insertText("基");
  await until(/cText=基(?=\s|$)/, "committed prefix text 基 landed in composer before compositionstart");
  const subBeforeComp = await statNum("cSubmit");
  const pickBeforeComp = await statNum("cPick");
  const cOn = await page.evaluate(() => {
    document.body.dispatchEvent(new CompositionEvent("compositionstart", {bubbles: true, composed: true}));
    return !!window.ktpaneInput?.composing;
  });
  assert.equal(cOn, true, "DOM composition active");
  await page.keyboard.press("Enter");
  await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(1200); // >2 ARIA flush cycles (~455ms each) in headless software rendering
  const sGuard = await tree();
  assert.ok(sGuard.includes("cSubmit=" + subBeforeComp + " "), "Enter during composition does not submit: " + sGuard.split("\n").find(l => l.includes("cSubmit=")));
  assert.ok(sGuard.includes("cPick=" + pickBeforeComp + " "), "no suggestion picked during composition");
  assert.ok(sGuard.includes("sugVis=false"), "trigger does not open suggestions during composition");
  await page.evaluate(() => document.body.dispatchEvent(new CompositionEvent("compositionend", {bubbles: true, composed: true})));
  await page.waitForTimeout(600);
  assert.equal(await page.evaluate(() => !!window.ktpaneInput?.composing), false);
  hits.composerDomCompositionGuard = 1;

  // --- 8b. CDP real preedit via Input.imeSetComposition + Input.insertText commit ---
  await clearComposer();
  const cdp = await ctx.newCDPSession(page);
  const subBeforeCdp = await statNum("cSubmit");
  const pickBeforeCdp = await statNum("cPick");
  await cdp.send("Input.imeSetComposition", {text: "候选", selectionStart: 2, selectionEnd: 2});
  await page.waitForTimeout(300);
  const preeditSnap = await tree();
  assert.ok(/cComp=true/.test(preeditSnap) && preeditSnap.includes("候选"),
    "CDP preedit actually entered editor state (cComp=true & text contains preedit)");
  await page.keyboard.press("Enter");
  await page.keyboard.press("ArrowDown");
  await page.waitForTimeout(1200); // >2 ARIA flush cycles
  const sPreedit = await tree();
  assert.match(sPreedit, /cComp=true/, "preedit still active after Enter and ArrowDown");
  assert.ok(sPreedit.includes("cSubmit=" + subBeforeCdp + " "), "Enter during CDP preedit does not trigger onSubmit");
  assert.ok(sPreedit.includes("cPick=" + pickBeforeCdp + " "), "Enter/ArrowDown during CDP preedit do not choose suggestion");
  await page.keyboard.insertText("候选"); // commits composition into document
  const sCommitted = await until(/cComp=false\b/, "composition ended after Input.insertText commit");
  assert.match(sCommitted, /cText=候选\s/, "committed preedit text retained in document");
  assert.ok(sCommitted.includes("cSubmit=" + subBeforeCdp + " "), "committing preedit via Input.insertText does not fire onSubmit");
  assert.ok(sCommitted.includes("cPick=" + pickBeforeCdp + " "), "committing preedit does not fire onPick");
  hits.cdpPreeditSeen = 1;
  hits.composerCdpPreeditNoSubmit = 1;

  // --- 9. Second suggestion source (#) routes original source & id ---
  await clearComposer();
  await page.keyboard.insertText("#");
  await page.getByRole("button", {name: /话题详情/}).waitFor({state: "visible"});
  await page.keyboard.press("Enter");
  await until(/pickId=t1\|#标签一\|src-tags/, "hash trigger resolves suggestion with source src-tags");
  hits.composerMultiSourceIdentity = 1;

  // --- 10. PaneCommand (?scene=command) ---
  const cmdUrl = new URL(url.href);
  cmdUrl.searchParams.set("scene", "command");
  await page.goto(cmdUrl.href);
  await page.waitForFunction(() => window.ktpaneReady === true, null, {timeout: 20000});

  // Open -> auto-focus search field -> filter to non-first "打开" -> Enter returns raw index 1.
  // Closing Dialog returns focus to trigger asynchronously across FocusOwners; retry Enter idempotently
  // (never press Enter again once the search textbox is already present, to avoid selecting a command).
  const reopenPalette = async label => {
    for (let attempt = 0; attempt < 6; attempt++) {
      if ((await countRole("textbox", "命令搜索框")) === 1) return;
      await page.keyboard.press("Enter");
      for (let k = 0; k < 16; k++) {
        if ((await countRole("textbox", "命令搜索框")) === 1) {
          await page.waitForTimeout(200);
          await clickRole("textbox", "命令搜索框"); // ensure search field owns focus for key handlers
          return;
        }
        await page.waitForTimeout(60);
      }
    }
    throw Error("PaneCommand failed to reopen via Enter on trigger: " + label);
  };

  await clickRole("button", "打开命令面板");
  await untilCount("textbox", "命令搜索框", 1);
  await page.waitForTimeout(200);
  await clickRole("textbox", "命令搜索框");
  await page.keyboard.insertText("打开");
  await untilCount("button", "打开", 1);
  await page.keyboard.press("Enter");
  await until(/cmdSel=1\/1\b/, "PaneCommand Enter on filtered 打开 returns raw index 1");
  await untilCount("textbox", "命令搜索框", 0);
  // Focus restored to trigger: Enter on trigger reopens palette.
  await reopenPalette("after pick 1");
  hits.commandRawIndexAndFocusReturn = 1;

  // Duplicate labels: ArrowDown disambiguates via position, onSelect gives raw index 3.
  await page.keyboard.insertText("同名");
  await untilCount("button", "同名命令", 2);
  await until(/text: 1 \/ 2\b/, "position indicator 1 / 2 initially");
  await page.keyboard.press("ArrowDown");
  await until(/text: 2 \/ 2\b/, "position indicator moves to 2 / 2");
  await page.keyboard.press("Enter");
  await until(/cmdSel=3\/2\b/, "second 同名命令 maps to raw commands index 3");
  await untilCount("textbox", "命令搜索框", 0);
  hits.commandDuplicateLabelsRawIndices = 1;

  // Empty result: Enter neither selects nor closes; Esc closes and restores focus.
  await reopenPalette("after pick 2");
  await page.keyboard.insertText("绝不存在xyz");
  await page.getByText("没有匹配的命令", {exact: true}).waitFor({state: "visible"});
  await until(/\b0 \/ 0\b/, "position indicator 0 / 0");
  await page.keyboard.press("Enter");
  await page.waitForTimeout(1200); // >2 ARIA flush cycles for negative assertion
  assert.match(await tree(), /cmdSel=3\/2\b/, "Enter on empty result does not fire onSelect");
  assert.equal(await countRole("textbox", "命令搜索框"), 1, "empty Enter keeps command palette open");
  await page.keyboard.press("Escape");
  await untilCount("textbox", "命令搜索框", 0);
  await reopenPalette("after empty Esc");
  hits.commandEmptyEnterEscLayering = 1;

  // Wrap-around arrows + PageDown/PageUp.
  await clickRole("textbox", "命令搜索框");
  await until(/\b1 \/ 8\b/, "initial position 1 / 8 with empty query");
  await page.keyboard.press("ArrowUp");
  await until(/\b8 \/ 8\b/, "ArrowUp wraps from first to last (8 / 8)");
  await page.keyboard.press("ArrowDown");
  await until(/\b1 \/ 8\b/, "ArrowDown wraps from last to first (1 / 8)");
  await page.keyboard.press("PageDown");
  const sPgDn = await until(/\b([2-8]) \/ 8\b/, "PageDown advances position beyond 1");
  const posAfterPgDn = Number(sPgDn.match(/\b(\d+) \/ 8\b/)[1]);
  assert.ok(posAfterPgDn <= 8, "PageDown clamps to lastIndex, got " + posAfterPgDn);
  await page.keyboard.press("PageUp");
  let curPos = posAfterPgDn;
  for (let i = 0; i < 6 && curPos > 1; i++) {
    const before = curPos;
    await page.keyboard.press("PageUp");
    const sUp = await until(new RegExp("\\b(?:[1-" + (before - 1) + "]) \\/ 8\\b"), "PageUp decreases position from " + before);
    curPos = Number(sUp.match(/\b(\d+) \/ 8\b/)[1]);
    if (curPos === 1) break;
  }
  assert.equal(curPos, 1, "repeated PageUp reaches first item 1 / 8");
  await page.keyboard.press("Escape");
  await untilCount("textbox", "命令搜索框", 0);
  hits.commandWrapAndPageStep = 1;

  assert.deepEqual(errors, [], "page errors: " + JSON.stringify(errors));
  console.log("PASS composer-edit " + JSON.stringify(hits));
} finally {
  await browser.close();
}
