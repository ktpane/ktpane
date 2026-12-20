// Run on the local workbench, in Chromium. This exercises the real CMP backing
// field. CDP preedit is not a claim about the system's floating IME window.
export default async function workbenchIME(page, { candidatesOnly = false } = {}) {
  const { origin } = new URL(page.url());
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local preview only");
  const cdp = await page.context().newCDPSession(page);
  const passed = [], errors = [];
  let scenario = "form";
  const failed = error => errors.push([scenario, error.message]);
  page.on("pageerror", failed);
  const check = (condition, data) => {
    if (!condition) throw Error(scenario + " " + JSON.stringify(data));
  };
  const body = page.locator("body");
  const tree = () => body.ariaSnapshot();
  const field = page.locator(".compose-backing-field");
  const editor = name => page.getByRole("textbox", { name }).first();
  const settle = () => page.evaluate(() => new Promise(resolve =>
    requestAnimationFrame(() => requestAnimationFrame(() => resolve(true)))));
  const key = async k => { await page.keyboard.press(k, { delay: 28 }); await settle(); };
  const input = async s => { await page.keyboard.insertText(s); await settle(); };
  const replace = async s => { await key("ControlOrMeta+a"); await input(s); };
  async function click(locator) {
    const b = await locator.boundingBox({ timeout: 4000 });
    check(b && b.width > 0 && b.height > 0, "missing hit target");
    await page.mouse.click(b.x + b.width/2, b.y + b.height/2, { delay: 62 });
    await settle();
  }
  async function has(text, expected = true) {
    for (let i = 0; i < 35; i++) {
      if ((await tree()).includes(text) === expected) return;
      await settle();
    }
    throw Error(scenario + " missing visibility " + expected + " for " + text);
  }
  async function verify(text, pos = text.length) {
    const value = await field.evaluate(f => {
      const root = f.getRootNode(), sel = root.getSelection();
      return { text: f.textContent, pos: sel.focusOffset, start: sel.anchorOffset,
        active: root.activeElement === f, composing: !!window.ktpaneInput?.composing,
        starts: f.testStarts, ends: f.testEnds };
    });
    check(value.active && value.text === text && value.pos === pos && value.start === pos,
      { expected: { text, pos }, value });
    return value;
  }
  const preedit = async text => {
    await cdp.send("Input.imeSetComposition", { text, selectionStart: text.length, selectionEnd: text.length });
    await settle();
  };
  async function open(name) {
    scenario = name;
    await page.goto(origin + "/?page=" + name);
    await page.waitForFunction(() => window.ktpaneReady);
    await settle();
  }
  async function drag(amount) {
    const divider = page.getByRole("slider", { name: /调整左右栏宽度/ }).first();
    const box = await divider.boundingBox({ timeout: 3500 });
    const x = box.x + box.width/2, y = box.y + box.height/2;
    await page.mouse.move(x, y);
    await page.mouse.down();
    await page.mouse.move(x + amount, y, { steps: 9 });
    await page.mouse.up();
    await page.waitForTimeout(140);
    const moved = (await divider.boundingBox()).x - box.x;
    check(Math.sign(moved) === Math.sign(amount) && Math.abs(moved) > 8, { moved, amount });
  }
  async function exerciseInput() {
    await page.waitForFunction(() => window.ktpaneReady);
    for (const label of ["正文输入", "自增高输入", "提问输入"]) {
      scenario = label;
      // Let the prior editor finish changing height before hitting the next one.
      await page.waitForTimeout(280);
      await click(editor(label));
      await verify("");
      await field.evaluate(f => {
        if (f.testStarts === undefined) {
          f.addEventListener("compositionstart", () => ++f.testStarts);
          f.addEventListener("compositionend", () => ++f.testEnds);
        }
        f.testStarts = f.testEnds = 0;
      });
      for (let i = 0; i < 30; ++i) {
        scenario = label + " round " + (i+1);
        const first = "第一行 " + i + (i % 5 === 4 ? "\n第二行\n第三行" : "");
        await replace(first);
        if (i % 10 === 1) await drag(40);
        if (i % 10 === 5) await drag(-40);
        await verify(first);
        // Intentionally no DOM read or timer before the first letter.
        await page.keyboard.press("Enter");
        for (const part of ["n", "ni", "nih", "niha", "nihao"]) {
          await preedit(part);
          const value = await verify(first + "\n" + part);
          check(value.starts === i+1 && value.ends === i && value.composing, value);
        }
        await input("你好");
        await input("🙂");
        const value = await verify(first + "\n你好🙂");
        check(value.starts === i+1 && value.ends === i+1 && !value.composing, value);
      }
      await has("已提交 0 次");
      passed.push(label + " × 30");
    }
    await page.keyboard.down("ControlOrMeta");
    await page.keyboard.down("Enter");
    await page.keyboard.down("Enter");
    await page.keyboard.up("Enter");
    await page.keyboard.up("ControlOrMeta");
    await has("已提交 1 次");
    await settle();
    await has("已提交 1 次");
    passed.push("prompt held shortcut once");
  }
  async function applicationIME(name, newline) {
    // A2-06. Test the applications' actual editors, not just the three basic inputs.
    if (candidatesOnly) return;
    const syllables = ["n", "ni", "nih", "ni", "nih", "niha", "nihao"];
    for (let round = 1; round <= 30; round++) {
      scenario = name + " multiline preedit " + round;
      const first = "草稿 " + round;
      await replace(first);
      await verify(first);
      await page.keyboard.press(newline);
      for (const part of syllables) {
        await preedit(part);
        const value = await verify(first + "\n" + part);
        check(value.composing, value);
      }
      await input("你好");
      const committed = await verify(first + "\n你好");
      check(!committed.composing, committed);
    }
    await key("ControlOrMeta+a");
    await key("Backspace");
    await verify("");
    passed.push(name + " × 30, " + (30 * syllables.length) + " checked IME prefixes");
  }
  try {
    if (!candidatesOnly) await exerciseInput();
    await open("compose");
    await click(editor("输入 @ 或 /"));
    await input("甲 乙");
    await key("ArrowLeft");
    await input("@");
    await has("读书会");
    await key("ArrowDown");
    await key("Enter");
    await verify("甲 @小满乙", 5);
    await has("book@2");
    await has("已提交 0");
    await key("ControlOrMeta+z");
    await verify("甲 @乙", 3);
    await has("book@2", false);
    passed.push("middle selection + undo");

    scenario = "late and failed sources";
    await replace("@s");
    await input("s");
    await has("文稿 暂不可用");
    await page.waitForTimeout(620);
    await has("旧结果", false);
    await click(page.getByRole("button", { name: "小满", exact: true }).first());
    await verify("@小满");
    await has("local@0");
    await key("Backspace");
    await has("local@0", false);
    await settle();
    await verify("");
    await input("@no-result");
    await has("没有匹配项");
    await key("Escape");
    await has("没有匹配项", false);
    await verify("@no-result");
    passed.push(scenario);

    scenario = "caret anchor after growth";
    await replace("首行\n\n\n\n\n\n当前 @");
    await has("读书会");
    await page.waitForTimeout(200);
    const menu = page.locator('[aria-label="输入建议"]').first();
    const popup = await menu.boundingBox({ timeout: 2500 });
    const caret = (await tree()).match(/光标 (\d+) (\d+) (\d+)/);
    check(caret && popup && Math.abs(popup.x - Number(caret[1])) <= 2 &&
      Math.min(Math.abs(popup.y - Number(caret[3]) - 2),
        Math.abs(popup.y + popup.height - Number(caret[2]) + 2)) <= 2, { popup, caret });
    await key("Escape");
    await has("读书会", false);
    await verify("首行\n\n\n\n\n\n当前 @");
    passed.push(scenario);

    scenario = "IME keys with active suggestions";
    await replace("@");
    await has("读书会");
    for (const [part, action] of [["n", "ArrowDown"], ["ni", "Escape"], ["nihao", "Enter"]]) {
      await preedit(part);
      await has("读书会", false);
      await key(action);
      const v = await verify("@" + part);
      check(v.composing, { part, action, v });
      await has("已提交 0");
    }
    await input("你好");
    await verify("@你好");
    await has("已提交 0");
    passed.push(scenario);

    // Use the real backing editor for both deletion directions. Browser
    // beforeinput can describe a range covering just one combining mark.
    const glyphs = ["👩🏽‍💻", "🇨🇳", "❤️", "#️⃣", "👨‍👩‍👧‍👦", "a\u0301", "कि"];
    for (const glyph of glyphs) {
      scenario = "grapheme " + glyph;
      const line = "甲" + glyph + "乙", right = 1 + glyph.length;
      await replace(line);
      await key("ArrowLeft");
      await verify(line, right);
      await key("Backspace");
      await verify("甲乙", 1);
      await key("ControlOrMeta+z");
      await verify(line, right);
      await key("ArrowLeft");
      await verify(line, 1);
      await key("Delete");
      await verify("甲乙", 1);
      await key("ControlOrMeta+z");
      await verify(line, 1);
    }
    passed.push("backspace, delete, undo and UTF-16 cursor × " + glyphs.length);

    scenario = "same label and ID across two sources";
    await replace("@same");
    await has("文稿标题");
    await key("ArrowDown");
    await key("Enter");
    await verify("@小满");
    await has("docs/42");
    await has("people/42", false);
    await key("Backspace");
    await verify("");
    await has("docs/42", false);
    await key("ControlOrMeta+z");
    await verify("@小满");
    await has("docs/42");
    await key("ControlOrMeta+Shift+z");
    await verify("");
    await has("docs/42", false);
    // A plain paste of the same text cannot regain a reference ID.
    await input("@小满");
    await verify("@小满");
    await has("docs/42", false);
    await replace("@same");
    await has("文稿标题");
    await key("Enter");
    await has("people/42");
    await input(" 👩🏽‍💻 @same");
    await has("文稿标题");
    await key("ArrowDown");
    await key("Enter");
    const saved = "@小满 👩🏽‍💻 @小满";
    await verify(saved);
    await has("people/42, docs/42");
    await key("Enter");
    await has("已提交 1");
    await replace("替换后恢复");
    await has("people/42", false);
    await click(page.getByRole("button", { name: "恢复第 1 版", exact: true }));
    await has("people/42, docs/42");
    await has("42@0, 42@" + saved.lastIndexOf("@"));
    passed.push(scenario, "undo restores identity, paste does not", "structured snapshot restored");

    await open("chat");
    await click(editor(/发消息或创建任务/));
    await applicationIME("Studio", "Shift+Enter");
    await replace("/");
    await has("整理目录");
    await key("ArrowDown");
    await key("ArrowDown");
    const chatBox = await editor(/发消息或创建任务/).boundingBox();
    const commands = await menu.boundingBox({ timeout: 2500 });
    // The text editor is inset by 15 dp relative to its enclosing composer.
    check(commands && chatBox && (Math.abs(commands.x - chatBox.x) <= 2 ||
      Math.abs(commands.x + 15 - chatBox.x) <= 2) &&
      Math.abs(commands.x + commands.width / 2 - chatBox.x - chatBox.width / 2) <= 2, { commands, chatBox });
    await key("Escape");
    await has("整理目录", false);
    await verify("/");
    await replace("@Notes");
    await has("Shared/Notes.kt");
    await key("ArrowDown");
    await key("Enter");
    await verify("@Shared/Notes.kt");
    await key("ControlOrMeta+a");
    await key("Backspace");
    passed.push("chat groups, editor anchor and same-name file");

    await open("feed");
    await click(page.getByRole("button", { name: "回复动态 1", exact: true }).first());
    await has("写下回复");
    await page.waitForTimeout(260);
    await click(editor(/写下回复/));
    await applicationIME("Fieldnotes", "Enter");
    await input("@x");
    await menu.waitFor({ state: "visible", timeout: 3000 });
    await has('button "小满": 小满 @xiaoman');
    await key("Escape");
    await verify("@x");
    await menu.waitFor({ state: "hidden", timeout: 3000 });
    await has("写下回复");
    await replace("@mika");
    await has('button "小满": 小满 @mika');
    await key("Enter");
    await has("提及 (1)");
    await input("\n第 4 行\n第 5 行");
    await verify("@小满\n第 4 行\n第 5 行");
    await page.waitForTimeout(280);
    await has("提及 (1)");
    await key("ControlOrMeta+a");
    await key("Backspace");
    await key("Escape");
    check(errors.length === 0, errors);
    passed.push("feed Esc and multiline paste preserve the mention");
    return passed;
  } catch (error) {
    throw Error(JSON.stringify({ scenario, message: error.message, passed, errors,
      tree: (await tree()).slice(-2400) }));
  } finally {
    page.off("pageerror", failed);
    await cdp.detach();
  }
}
