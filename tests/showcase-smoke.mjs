// ktpane new gallery --template showcase && ktpane --project gallery preview
// playwright-cli --session=gallery open URL
// playwright-cli --session=gallery run-code --filename tests/showcase-smoke.mjs
async page => {
  if (!/^http:\/\/(127\.0\.0\.1|localhost):\d+\//.test(page.url())) {
    throw new Error("Open a local showcase preview first");
  }
  const app = await page.context().newPage();
  const errors = [];
  app.on("pageerror", error => errors.push(error.message));
  const settle = () => app.evaluate(() => new Promise(resolve =>
    requestAnimationFrame(() => requestAnimationFrame(() => requestAnimationFrame(() => resolve())))
  ));
  const has = async (text, expected = true) => {
    for (let attempt = 0; attempt < 30; attempt++) {
      if ((await app.locator("body").ariaSnapshot()).includes(text) === expected) return;
      await settle();
    }
    throw new Error("Expected visibility " + expected + " for " + text);
  };
  const center = async (role, name) => {
    const locator = app.getByRole(role, name ? { name, exact: typeof name === "string" } : {});
    const rect = await locator.boundingBox({ timeout: 3000 });
    if (!rect?.width) throw new Error("Missing bounds for " + (name || role));
    return { x: rect.x + rect.width / 2, y: rect.y + rect.height / 2 };
  };
  const click = async (role, name) => {
    const { x, y } = await center(role, name);
    await app.mouse.click(x, y, { delay: 80 });
    await settle();
  };
  const press = async key => {
    await app.keyboard.press(key, { delay: 70 });
    await settle();
  };
  try {
    await app.setViewportSize({ width: 1180, height: 720 });
    await app.goto(page.url());
    await app.waitForFunction(() => window.ktpaneReady);
    await has("工作区设置");
    await click("menu");
    await has("红陶");
    await press("ArrowDown");
    await press("Enter");
    await has("暮蓝 / 标准");
    await click("radio", "舒展");
    await has("暮蓝 / 舒展");
    await click("checkbox", "置顶");
    await has("2 / 3");
    await click("switch", "实时预览");
    await has("预览已暂停");
    await click("button", "继续预览");
    await has("暮蓝 / 舒展");
    const reset = await center("button", "重置");
    await app.mouse.move(reset.x, reset.y);
    await has("恢复初始设置");
    await click("button", "查看配置");
    await has("当前配置");
    await click("button", "确认");
    await has("已确认当前工作区配置");
    await click("switch", "深色");
    await click("button", "EN");
    await has("Workspace settings");
    await click("button", "中文");
    await has("工作区设置");
    await click("tab", "组件目录");
    await has("PaneButton");
    await click("button", /^PaneText /);
    await click("tab", "列表");
    await has("已选择 PaneText");
    await click("textbox", "搜索组件或用途");
    await app.keyboard.insertText("查无此项");
    await has("没有匹配的组件");
    await press("ControlOrMeta+a");
    await app.keyboard.insertText("PaneText");
    await has("3 / 22");
    await click("tab", "分栏");
    await has("可调整分栏");
    await click("textbox");
    await app.keyboard.insertText("变化");
    await settle();
    const grip = await center("slider", "调整左右栏宽度");
    await app.mouse.move(grip.x, grip.y);
    await app.mouse.down();
    await app.mouse.move(grip.x + 130, grip.y, { steps: 12 });
    await app.mouse.up();
    await settle();
    let moved = grip;
    for (let i = 0; i < 30 && moved.x - grip.x < 80; i++) {
      await settle();
      moved = await center("slider", "调整左右栏宽度");
    }
    if (moved.x - grip.x < 80) throw new Error("Divider did not move");
    await app.keyboard.insertText("继续");
    await has("变化继续");
    await app.setViewportSize({ width: 420, height: 520 });
    await settle();
    await app.keyboard.insertText("编辑");
    await has("变化继续编辑");
    if (errors.length) throw new Error(errors.join("\n"));
    return "Showcase passed";
  } finally {
    await app.close();
  }
}
