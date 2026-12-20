// Run "ktpane new notes --template editor" then "ktpane --project notes preview".
// Open the local preview in Chrome with playwright-cli --session=notes open URL
// and run playwright-cli --session=notes run-code --filename tests/notes-smoke.mjs.
// Browser QA only. A fresh page injects a fake native bridge before loading the
// real Wasm application. No system dialogs or personal documents are accessed.
async (page, nativeEdit = async () => {}) => {
  const url = page.url();
  if (!/^http:\/\/(127\.0\.0\.1|localhost):\d+\//.test(url)) {
    throw new Error("Open a local editor preview in a new session first");
  }
  const app = await page.context().newPage();
  const errors = [];
  app.on("pageerror", e => errors.push(e.message));
  const check = (ok, message) => { if (!ok) throw new Error(message); };
  const settle = () => app.evaluate(() => new Promise(resolve =>
    requestAnimationFrame(() => requestAnimationFrame(() => requestAnimationFrame(() => resolve())))
  ));
  const has = async (text, visible = true) => {
    for (let attempt = 0; attempt < 30; attempt++) {
      if ((await app.locator("body").ariaSnapshot()).includes(text) === visible) return;
      await settle();
    }
    throw new Error("Expected visibility " + visible + " for " + text);
  };
  const press = async key => {
    await app.keyboard.press(key, { delay: 70 });
    await settle();
  };
  const type = async text => {
    await app.keyboard.insertText(text);
    await settle();
  };
  const draft = () => app.locator(".compose-backing-field").textContent({ timeout: 3000 });
  const cancel = async () => {
    await has("放弃更改");
    const button = app.getByRole("button", { name: "取消", exact: true });
    const bounds = await button.boundingBox({ timeout: 3000 });
    check(bounds && bounds.width > 0, "Missing cancel button");
    await app.mouse.click(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2, { delay: 90 });
    await has("放弃更改", false);
    await settle();
  };
  try {
    await app.addInitScript(() => {
      const mock = window.notesHost = { mode: "success", saves: [], titles: [], closed: false };
      window.__TAURI__ = {
        core: {
          async invoke(command, args) {
            switch (command) {
              case "ktpane_set_title":
                mock.titles.push(args.title);
                return {};
              case "ktpane_save_text_as":
                mock.saves.push(args.text);
                if (mock.mode === "hold") {
                  await new Promise(resolve => { mock.release = resolve; });
                }
                if (mock.mode === "denied") throw { status: "denied" };
                if (mock.mode === "cancel") throw { status: "cancelled" };
                return { name: "文稿.txt" };
              case "ktpane_open_text":
                if (mock.mode === "picker") {
                  await new Promise(resolve => { mock.dismiss = resolve; });
                  throw { status: "cancelled" };
                }
                if (mock.mode === "error") throw { status: "failed", message: "Invalid UTF-8" };
                return { name: "只读样例.txt", text: "第一段\n第二段" };
              case "plugin:window|destroy":
                mock.closed = true;
                return {};
              default:
                throw new Error("Unexpected host command " + command);
            }
          }
        },
        window: {
          getCurrentWindow: () => ({
            onCloseRequested: async handler => {
              if (sessionStorage.getItem("rejectClose")) throw { status: "denied" };
              mock.requestClose = () => {
                const event = new Event("tauri://close-requested", { cancelable: true });
                handler(event);
                if (!event.defaultPrevented) mock.closed = true;
              };
              return () => {};
            }
          })
        }
      };
    });
    await app.setViewportSize({ width: 1180, height: 720 });
    await app.goto(url);
    await app.waitForFunction(() => window.ktpaneReady && window.notesHost.requestClose);
    await has("文稿大纲");
    await has("文稿信息");
    await type("草稿");
    await has("未命名 *");
    for (const width of [825, 420, 1180]) {
      await app.setViewportSize({ width, height: 640 });
      await settle();
      await has("文稿大纲", width === 1180);
      await has("文稿信息", width !== 420);
      await type("中");
    }
    check(await draft() === "草稿中中中", "Resizing lost focus, selection, or content");
    await app.evaluate(() => { window.notesHost.mode = "hold"; });
    await press("Control+s");
    await app.waitForFunction(() => !!window.notesHost.release);
    await nativeEdit("save");
    await app.evaluate(() => window.notesHost.requestClose());
    await settle();
    check(!await app.evaluate(() => window.notesHost.closed), "Save in progress accepted close");
    await has("放弃更改", false);
    await press("Control+s");
    await type("追加");
    await app.evaluate(() => window.notesHost.release());
    await has("文稿.txt *");
    check(await app.evaluate(() => window.notesHost.saves.length === 1 &&
      window.notesHost.saves[0] === "草稿中中中"), "Duplicate save or stale snapshot");
    await app.evaluate(() => { window.notesHost.mode = "denied"; });
    await press("Control+s");
    await has("没有访问权限");
    await app.evaluate(() => { window.notesHost.mode = "cancel"; });
    await press("Control+s");
    await has("文稿.txt *");
    await press("Control+o");
    await cancel();
    check(await draft() === "草稿中中中追加", "Cancelling a dialog changed the draft");
    await app.evaluate(() => { window.notesHost.mode = "success"; });
    await press("Control+s");
    await has("已保存");
    await app.evaluate(() => { window.notesHost.mode = "picker"; });
    await press("Control+o");
    await app.waitForFunction(() => !!window.notesHost.dismiss);
    await nativeEdit("picker");
    await app.evaluate(() => window.notesHost.requestClose());
    await settle();
    check(!await app.evaluate(() => window.notesHost.closed), "Open picker accepted close");
    await app.evaluate(() => window.notesHost.dismiss());
    await settle();
    check(await draft() === "草稿中中中追加", "Closing during native picker replaced draft");
    await app.evaluate(() => { window.notesHost.mode = "error"; });
    await press("Control+o");
    await has("Invalid UTF-8");
    check(await draft() === "草稿中中中追加", "Failed open replaced the current file");
    await app.evaluate(() => { window.notesHost.mode = "success"; });
    await press("Control+o");
    await has("只读样例.txt");
    check(await draft() === "第一段\n第二段", "The opened document changed");
    await type("更新");
    const saveCount = await app.evaluate(() => window.notesHost.saves.length);
    await nativeEdit("dirty");
    await app.evaluate(() => window.notesHost.requestClose());
    await has("放弃更改");
    // No click or explicit focus call. Escape must reach the modal after a host close request.
    await press("Escape");
    await has("放弃更改", false);
    await has("只读样例.txt *");
    check(await app.evaluate(count => !window.notesHost.closed && window.notesHost.saves.length === count,
      saveCount), "Escape closed or saved a dirty document");
    check(await draft() === "更新第一段\n第二段", "Close cancelled but the draft was lost");
    await press("x");
    check(await draft() === "更新x第一段\n第二段", "Escape did not restore editor focus and caret");
    await press("Control+s");
    await has("已保存");
    check(await app.evaluate(() => window.notesHost.saves.at(-1) === "更新x第一段\n第二段"),
      "Keyboard save after Escape did not send the edited draft");
    await press("Control+n");
    await has("新文稿");
    await type("abc");
    await press("Enter");
    await has("第 2 行");
    const cdp = await app.context().newCDPSession(app);
    const backing = app.locator(".compose-backing-field");
    await backing.evaluate(field => {
      field.compositionStarts = 0;
      field.addEventListener("compositionstart", () => field.compositionStarts++);
    });
    for (const text of ["n", "ni", "nih", "niha", "nihao"]) {
      await cdp.send("Input.imeSetComposition", {
        text, selectionStart: text.length, selectionEnd: text.length
      });
      await has("第 " + (text.length + 1) + " 列");
      check(await draft() === "abc\n" + text, "Pinyin preedit was misplaced: " + text);
      if (text === "ni") {
        await nativeEdit("composition");
        await app.evaluate(() => window.notesHost.requestClose());
        await settle();
        check(!await app.evaluate(() => window.notesHost.closed), "IME accepted close");
        await has("放弃更改", false);
      }
      check(await backing.evaluate(field => field.compositionStarts === 1),
        "Pinyin input restarted during preedit: " + text);
    }
    await cdp.send("Input.insertText", { text: "你好" });
    await cdp.detach();
    await has("第 3 列");
    await press("Enter");
    await type("xyz");
    await press("Enter");
    await press("Backspace");
    await press("Control+s");
    await has("已保存");
    check(await app.evaluate(() => window.notesHost.saves.at(-1) === "abc\n你好\nxyz"),
      "IME commit, newline or backspace changed the text passed to the host");
    await press("Enter");
    await press("Control+s");
    await has("已保存");
    check(await app.evaluate(() => window.notesHost.saves.at(-1) === "abc\n你好\nxyz\n"),
      "A trailing newline must be saved without the browser caret marker");
    await app.evaluate(() => sessionStorage.setItem("rejectClose", "1"));
    await app.reload();
    await app.waitForFunction(() => window.ktpaneReady);
    await has("请在退出前另存文稿");
    await type("权限异常时的草稿");
    await press("Control+s");
    await has("已保存");
    check(await app.evaluate(() => window.notesHost.saves.at(-1) === "权限异常时的草稿"),
      "Save As unavailable after close registration failed");
    await has("请在退出前另存文稿");
    check(errors.length === 0, errors.join("\n"));
    return "KtPane Notes passed with a simulated desktop host";
  } finally {
    await app.close();
  }
}
