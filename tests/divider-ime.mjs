// In a fresh temporary minimal project, copy kotlin/ktpane-ui/tests/App.kt to
// webApp/src/App.kt and kotlin/ktpane-ui/tests/NoticeQueue.kt to ktpane-ui/src/.
// Run ktpane preview and open its local URL.
// In Chromium, playwright-cli run-code --filename tests/divider-ime.mjs
async page => {
  const { origin } = new URL(page.url());
  if (!/^http:\/\/(127\.0\.0\.1|localhost):\d+$/.test(origin)) throw Error("Local preview only");
  const tab = await page.context().newPage();
  const cdp = await tab.context().newCDPSession(tab);
  const errors = [], passed = [];
  tab.on("pageerror", e => errors.push(e.message));
  tab.setDefaultTimeout(5500);
  const tree = () => tab.locator("body").ariaSnapshot();
  const field = tab.locator(".compose-backing-field");
  const divider = tab.getByRole("slider").first();
  const settle = async () => {
    await tab.waitForTimeout(80);
    await tab.evaluate(() => new Promise(resolve =>
      requestAnimationFrame(() => requestAnimationFrame(() => requestAnimationFrame(() => resolve())))
    ));
  };
  async function has(text) {
    for (let n = 0; n < 12; n++) {
      if ((await tree()).includes(text)) return;
      await settle();
    }
    throw Error("Expected " + text + " in " + await tree());
  }
  async function click(locator) {
    const box = await locator.boundingBox();
    await tab.mouse.click(box.x + box.width / 2, box.y + box.height / 2, { delay: 55 });
    await settle();
  }
  async function open(mode) {
    await tab.goto(origin + "/?test=" + mode + "#" + mode);
    await tab.waitForFunction(() => window.ktpaneReady);
    await settle();
  }
  async function drag(vertical) {
    const box = await divider.boundingBox();
    const x = box.x + box.width / 2, y = box.y + box.height / 2;
    await tab.mouse.move(x, y);
    await settle();
    await tab.mouse.down();
    await settle();
    await tab.mouse.move(x + (vertical ? 0 : 48), y + (vertical ? 48 : 0), {steps: 8});
    await settle();
    await tab.mouse.up();
    await tab.waitForTimeout(180);
    await settle();
    const after = await divider.boundingBox();
    if ((vertical ? after.y - box.y : after.x - box.x) < 10) throw Error("Divider did not move " + JSON.stringify({box, after}));
    if (!await field.evaluate(f => f === f.getRootNode().activeElement)) throw Error("Editor lost focus");
  }
  async function verify(text) {
    if (await field.textContent() !== text) throw Error("Expected editor " + JSON.stringify(text) + " in " + await tree());
  }
  const press = async key => { await tab.keyboard.press(key, {delay: 48}); await settle(); };
  const type = async text => { await tab.keyboard.insertText(text); await settle(); };
  async function saveShortcut(composing) {
    const state = await tab.evaluate(() => {
      const mac = /mac/i.test(navigator.userAgentData?.platform || navigator.platform);
      const key = new KeyboardEvent("keydown", {key:"s", metaKey:mac, ctrlKey:!mac, cancelable:true});
      document.dispatchEvent(key);
      return {active:window.ktpaneInput.composing, handled:key.defaultPrevented};
    });
    if (state.active !== composing || state.handled === composing) throw Error("Unexpected save " + JSON.stringify(state));
  }
  try {
    await tab.setViewportSize({width:1240,height:720});
    for (const mode of ["scaffold", "multi", "vertical", "split"]) {
      await open(mode);
      await click(tab.getByRole("textbox").first());
      await type("first");
      await click(tab.getByRole("textbox").nth(1));
      await type("abc");
      await press("Shift+ArrowLeft");
      await has("selection=3,2");
      await drag(mode === "vertical");
      await has("selection=3,2");
      await type("Z");
      await verify("abZ");
      await drag(mode === "vertical");
      if (mode === "scaffold" || mode === "split") await has("drag=2");
      await field.evaluate(f => {
        f.starts = 0;
        f.addEventListener("compositionstart", () => ++f.starts);
      });
      await tab.keyboard.press("Enter");
      for (const text of ["n", "ni", "nih", "niha", "nihao"]) {
        await cdp.send("Input.imeSetComposition", {text, selectionStart:text.length, selectionEnd:text.length});
        await settle();
        await verify("abZ\n" + text);
        if (await field.evaluate(f => f.starts) !== 1) throw Error("Composition restarted");
        if (text === "ni") await saveShortcut(true);
      }
      await type("你好");
      await verify("abZ\n你好");
      await has("selection=6,6");
      await saveShortcut(false);
      await has("saves=1");
      await click(tab.getByRole("textbox").first());
      await verify("first");
      await click(divider);
      const before = await divider.boundingBox();
      await press(mode === "vertical" ? "ArrowDown" : "ArrowRight");
      const after = await divider.boundingBox();
      if ((mode === "vertical" ? after.y - before.y : after.x - before.x) <= 0) throw Error("Tap lost keyboard focus " + JSON.stringify({before,after}));
      passed.push(mode);
    }
    await open("notice");
    const button = name => click(tab.getByRole("button", {name,exact:true}));
    for (const pair of ["AB", "AA"]) {
      for (const id of pair) await button("Archive " + id);
      await button("Undo");
      await has("Undo history [" + (pair === "AB" ? "A" : "ABA") + "]");
      await button("Undo");
      await has("Undo history [" + (pair === "AB" ? "AB" : "ABAA") + "]");
      await has("Restored × 2");
      await button("Dismiss");
      await has("Empty");
    }
    passed.push("notice");
    if (errors.length) throw Error(errors.join("\n"));
    return passed;
  } catch (error) {
    throw Error(JSON.stringify({message:error.message, scenario:tab.url(), passed, errors, tree:await tree()}));
  } finally {
    await cdp.detach();
    await tab.close();
  }
}
