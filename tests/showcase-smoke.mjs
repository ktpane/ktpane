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
  const occurrences = async text => {
    const snapshot = await app.locator("body").ariaSnapshot();
    return typeof text === "string" ? snapshot.split(text).length - 1 : Number(text.test(snapshot));
  };
  const has = async (text, minimum = 1) => {
    for (let attempt = 0; attempt < 30; attempt++) {
      if (await occurrences(text) >= minimum) return;
      await settle();
    }
    throw new Error("Expected " + text + " at least " + minimum + " time(s)");
  };
  // A literal may already be present in the Kotlin source. Require new live output.
  const reveal = async (text, action) => {
    const before = await occurrences(text);
    await action();
    await has(text, before + 1);
  };
  const byRole = (role, name) => app.getByRole(role, { name, exact: typeof name === "string" });
  const center = async (role, name) => {
    const locator = role === "menu" && name
      ? app.getByRole(role).filter({ hasText: name }) : byRole(role, name);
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
  const button = name => click("button", name);
  const resize = async (width, height) => {
    await app.setViewportSize({ width, height });
    // Compose repaints before its accessibility bounds catch up with the new width.
    for (let i = 0; i < 30; i++) {
      await settle();
      const { x } = await center("button", "EN");
      if (x < width && x > width - 100) return;
    }
    throw new Error("Header did not resize");
  };
  const next = async name => {
    await button("下一个");
    await has("fun " + name + "Example(english");
  };
  const dragDivider = async (name = "调整左右栏宽度", distance = 130) => {
    const grip = await center("slider", name);
    await app.mouse.move(grip.x, grip.y);
    await app.mouse.down();
    await app.mouse.move(grip.x + distance, grip.y, { steps: 12 });
    await app.mouse.up();
    for (let i = 0; i < 30; i++) {
      await settle();
      const moved = await center("slider", name);
      if ((moved.x - grip.x) / distance >= .6) return;
    }
    throw new Error("Divider did not move: " + name);
  };
  try {
    // Only the disposable test tab sees this clipboard. Never replace a user's text.
    await app.addInitScript(() => {
      Object.defineProperty(navigator, "clipboard", {
        value: { async writeText(text) { window.sampleCode = text; } }
      });
    });
    await app.setViewportSize({ width: 1280, height: 900 });
    await app.goto(page.url());
    await app.waitForFunction(() => window.ktpaneReady);
    await click("tab", "交互控件");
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
    await button(/^PaneButton /);
    await has("fun PaneButtonExample(english");
    await button("显示导入");
    await has("import dev.ktpane.ui.*");
    await button("隐藏导入");
    await button("复制代码");
    await has("已复制");
    const copied = await app.evaluate(() => window.sampleCode);
    if (!copied?.includes("import dev.ktpane.ui.*") || !copied.includes("fun PaneButtonExample(")
        || copied.includes("fun PaneTextExample(") || !copied.endsWith("\n}")) {
      throw new Error("Expected one complete example with imports");
    }
    await button("主要");
    await has("点击 1 次 · 最近点击 主要");
    await click("switch", "启用按钮");
    await resize(420, 780);
    await button("EN");
    await has("Clicks 1 · Last pressed Primary");
    if (await byRole("button", "Primary").isEnabled()) throw new Error("Expected disabled preview");
    await button("中文");
    await resize(1280, 900);
    await button("重置示例");
    await has("点击 0 次");

    await next("PaneText");
    await click("checkbox", "强调色");
    await app.getByRole("checkbox", { name: "强调色", checked: true }).waitFor({ timeout: 3000 });
    await next("PaneTextField");
    await click("textbox", "输入行程名称");
    await app.keyboard.insertText("周日出游");
    await has("4 / 24");
    await button("清空");
    await has("0 / 24");
    await next("PaneTextArea");
    await button("全选");
    await has("已选 12");
    await app.keyboard.insertText("沿湖骑行");
    await has("1 行 · 光标 4 · 已选 0");
    await next("PaneCard");
    await button("查看路线");
    await center("button", "收起路线");
    await next("PaneCheckbox");
    await click("checkbox", "批注");
    await has("导出内容已选 3 / 3 项");
    await next("PaneSwitch");
    await reveal("连接 Wi-Fi 时同步", () => click("switch", "自动同步"));
    await next("PaneRadioGroup");
    await click("radio", "大号");
    await has("26 sp ·");
    await next("PaneTabs");
    await click("tab", "本周");
    await has("阅读目标 · 162 / 210 分钟");
    await next("PaneSelect");
    await click("menu", /JPEG/);
    await press("ArrowDown");
    await press("Enter");
    await has("Luna.png");
    await next("PaneList");
    await button("第 2 页");
    await has("已选第 2 页");
    await next("PaneListItem");
    await button(/设计团队/);
    await has("已选 · 设计团队");
    await next("PaneGrid");
    await click("tab", "宽松");
    await button(/海岸/);
    await has("已选 1 项");

    await next("PaneProgress");
    await button("开始导出");
    await has(/\b[1-9]\d?%/);
    await button("暂停");
    await center("button", "继续");
    await next("PaneBadge");
    await button("接收一封");
    await has("4 封未读");
    await next("PaneTooltip");
    const pin = await center("button", "置顶");
    await reveal("让这条笔记始终排在最上方", () => app.mouse.move(pin.x, pin.y));
    await next("PaneDialog");
    await button("删除草稿");
    await button("删除");
    await center("button", "恢复草稿");
    await next("PaneToastHost");
    await reveal("草稿已保存", () => button("保存草稿"));
    await next("PaneTheme");
    await click("radio", "浅色");
    await reveal("深色", () => click("radio", "深色"));
    await next("SplitPane");
    await dragDivider();
    await next("AdaptivePane");
    await reveal("Compact", () => click("tab", "窄屏"));
    await reveal("Medium", () => click("tab", "中屏"));
    await next("PaneScaffold");
    const layout = async (size, navigation, details) => {
      await click("tab", size);
      for (const [name, shown] of [["调整导航栏宽度", navigation], ["调整详情栏宽度", details]]) {
        await byRole("slider", name).waitFor({ state: shown ? "visible" : "hidden", timeout: 3000 });
      }
    };
    await dragDivider("调整导航栏宽度", 64);
    await dragDivider("调整详情栏宽度", -66);
    await click("textbox");
    await app.keyboard.insertText("走走");
    await has("8 个字符");
    await layout("窄屏", false, false);
    await layout("中屏", false, true);
    await layout("全宽", true, true);
    await has("8 个字符");
    await button("返回目录");
    await click("tab", "列表");
    await click("textbox", "搜索组件或用途");
    await app.keyboard.insertText("查无此项");
    await has("没有匹配的组件");
    await press("ControlOrMeta+a");
    await app.keyboard.insertText("PaneText");
    await has("3 / 159");
    await button(/^PaneText /);
    await has("fun PaneTextExample(english");
    await button("返回目录");
    await has("3 / 159");
    await click("tab", "分栏");
    await has("可调整分栏");
    await click("textbox");
    await app.keyboard.insertText("变化");
    await settle();
    await dragDivider();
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
