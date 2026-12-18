// Start "ktpane --project notes preview" for an editor template. Open the URL
// in Chrome with playwright-cli --session=notes open URL, then run
// playwright-cli --session=notes run-code --filename tests/notes-refresh.mjs
// Uses synthetic documents and IPC. Leave the preview sources unchanged while
// this script drives the same cancellable event as the CLI and reloads the tab.
async page => {
  const url = page.url();
  if (!/^http:\/\/(127\.0\.0\.1|localhost):\d+\//.test(url)) throw new Error("Expected local preview");
  const app = await page.context().newPage();
  const errors = [];
  app.on("pageerror", e => errors.push(e.message));
  const check = (ok, message) => { if (!ok) throw new Error(message); };
  const settle = () => app.evaluate(() => new Promise(resolve =>
    requestAnimationFrame(() => requestAnimationFrame(() => requestAnimationFrame(() => resolve())))
  ));
  const has = async (text, visible = true) => {
    for (let n = 0; n < 40; n++) {
      if ((await app.locator("body").ariaSnapshot()).includes(text) === visible) return;
      await settle();
    }
    throw new Error("Expected visibility " + visible + " for " + text + "\n" + await app.locator("body").ariaSnapshot());
  };
  const press = async key => { await app.keyboard.press(key, { delay: 70 }); await settle(); };
  const type = async text => { await app.keyboard.insertText(text); await settle(); };
  const draft = () => app.locator(".compose-backing-field").textContent({ timeout: 3000 });
  const bounds = (role, name) => app.getByRole(role, { name, exact: true }).boundingBox({ timeout: 3000 });
  const click = async name => {
    const b = await bounds("button", name);
    await app.mouse.click(b.x + b.width / 2, b.y + b.height / 2, { delay: 90 });
    await settle();
  };
  const drag = async (name, dx) => {
    const b = await bounds("slider", name);
    const x = b.x + b.width / 2, y = b.y + b.height / 2;
    await app.mouse.move(x, y);
    await app.mouse.down();
    await app.mouse.move(x + dx, y, { steps: 8 });
    await app.mouse.up();
    // Compose publishes the accessibility tree after drawing the latest frame.
    for (let attempt = 0; attempt < 30; attempt++) {
      await settle();
      const moved = (await bounds("slider", name)).x;
      if (Math.abs(moved - b.x - dx) <= 2) return moved;
    }
    throw new Error("Splitter did not move: " + name);
  };
  const noSnapshot = async () => check(await app.evaluate(() =>
    ![...Object.keys(sessionStorage), ...Object.keys(localStorage)].some(k => k.startsWith("ktpane.dev."))
  ), "Unexpected stored draft");
  const ready = async () => {
    await app.waitForFunction(() => window.ktpaneReady);
    await has("文稿大纲");
    await noSnapshot();
  };
  const before = () => app.evaluate(() =>
    dispatchEvent(new Event("ktpane:before-reload", { cancelable: true }))
  );
  const defer = async reason => {
    check(!await before(), "Reload should be deferred during " + reason);
    await noSnapshot();
  };
  const reload = async () => {
    check(await before(), "Unexpected veto");
    await app.reload();
    await ready();
  };
  try {
    await app.setViewportSize({ width: 1180, height: 720 });
    await app.emulateMedia({ colorScheme: "light" });
    await app.addInitScript(() => {
      const mock = window.notesHost = {};
      window.__TAURI__ = {
        core: {
          async invoke(command, args) {
            if (command === "ktpane_set_title") mock.title = args.title;
            if (command === "ktpane_save_text_as") {
              mock.saved = args.text;
              await new Promise(resolve => { mock.release = resolve; });
              return { name: "文稿.txt" };
            }
            return {};
          }
        },
        window: { getCurrentWindow: () => ({ onCloseRequested: async () => () => {} }) }
      };
    });

    // Without the CLI client the same app behaves like the published bundle.
    await app.route("**/__ktpane/reload.js*", route => route.fulfill({
      contentType: "text/javascript", body: ""
    }));
    await app.goto(url);
    await ready();
    check(!await app.evaluate(() => window.ktpaneDev), "Unexpected dev marker");
    await type("发布包不暂存");
    await has("未命名 *");
    check(await before(), "Release page intercepted reload");
    await noSnapshot();
    await app.unroute("**/__ktpane/reload.js*");
    await app.reload();
    await ready();
    check(await app.evaluate(() => window.ktpaneDev === true), "Start the preview with the CLI");
    await has("新文稿");

    await type("已存");
    await press("Control+s");
    await app.waitForFunction(() => !!window.notesHost.release);
    await type("草稿");
    await defer("a pending native save");
    await app.evaluate(() => window.notesHost.release());
    await has("文稿.txt *");
    await press("Control+o");
    await has("放弃更改");
    await defer("an unsaved-changes prompt");
    await click("取消");
    await has("放弃更改", false);
    await settle();
    await click("深色");
    await click("A+");
    await has("浅色");
    const nav = "调整导航栏宽度", details = "调整详情栏宽度";
    const left = await drag(nav, 60);
    const right = await drag(details, -50);
    const body = await bounds("textbox", "笔记正文");
    await app.mouse.click(body.x + 130, body.y + 12, { delay: 80 });
    await press("End");
    await press("Shift+ArrowLeft");
    await press("Shift+ArrowLeft");
    await has("已选字符 2");
    await app.evaluate(() => {
      addEventListener("ktpane:before-reload", event => event.preventDefault(), { once: true });
    });
    await defer("another component's veto");
    await reload();
    await has("浅色");
    await has('"20"');
    await has("已选字符 2");
    await has("第 3 列");
    await has("文稿.txt *");
    check(await app.evaluate(() => window.notesHost.title === "文稿.txt *"), "Wrong window title");
    check((await bounds("slider", nav)).x === left && (await bounds("slider", details)).x === right,
      "Lost preferred pane widths");
    await press("Backspace");
    await has("已保存");
    check(await draft() === "已存", "Restored selection or saved baseline was wrong");
    await reload();
    await has("已保存");
    const cdp = await app.context().newCDPSession(app);
    await cdp.send("Input.imeSetComposition", { text: "ni", selectionStart: 2, selectionEnd: 2 });
    await has("第 5 列");
    await defer("IME composition");
    await cdp.send("Input.insertText", { text: "你" });
    await cdp.detach();
    await has("第 4 列");
    await reload();
    check(await draft() === "已存你", "A preedit string replaced the committed text");
    await app.evaluate(() => {
      Storage.prototype.setItem = () => { throw new DOMException("Blocked", "QuotaExceededError"); };
    });
    await defer("storage quota failure");
    await has("已暂停自动刷新");
    check(await draft() === "已存你", "Quota failure discarded the note");
    check(!errors.length, errors.join("\n"));
    return "KtPane Notes passed dev-only reload, selection, dirty, layout, IPC, IME and quota checks";
  } finally {
    await app.close();
  }
}
