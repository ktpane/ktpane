// Open a local Pages preview, then run playwright-cli run-code --filename tests/website-blocks.mjs.
// Exercise the same Wasm recipes that the block pages embed, including in-place breakpoint changes.
async page => {
  const origin = new URL(page.url()).origin;
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local preview required");
  const tab = await page.context().newPage();
  const passed = [], errors = [];
  let active;
  tab.setDefaultTimeout(3200);
  tab.on("pageerror", error => errors.push([active, error.message]));
  tab.on("response", response => {
    if (response.status() >= 400) errors.push([active, response.status(), response.url()]);
  });

  // The DOM exposes semantics. Focus and activation must go to the Compose canvas.
  const tree = () => tab.locator("body").ariaSnapshot();
  async function settle() {
    await tab.evaluate(() => new Promise(done => requestAnimationFrame(() =>
      requestAnimationFrame(() => requestAnimationFrame(() => done(true))))));
  }
  async function expect(text) {
    for (let i = 0; i < 32; i++) {
      if ((await tree()).includes(text)) return;
      await tab.waitForTimeout(60);
    }
    throw Error("Expected " + text);
  }
  async function touch(role, name) {
    const target = tab.getByRole(role, {name, exact: typeof name === "string"}).first();
    // Wait for a newly mounted dialog, drawer or resized canvas to finish positioning.
    await target.waitFor({state: "visible"});
    await tab.waitForTimeout(215);
    const box = await target.boundingBox();
    if (!box?.width || !box.height) throw Error("Cannot find " + name);
    const x = box.x + box.width / 2, y = box.y + box.height / 2;
    const {width, height} = tab.viewportSize();
    if (x < 0 || x >= width || y < 0 || y >= height) throw Error("Outside viewport " + name);
    await tab.mouse.click(x, y, {delay: 55});
    await settle();
  }
  const button = name => touch("button", name);
  const key = async key => { await tab.keyboard.press(key, {delay: 60}); await settle(); };
  async function type(name, text) {
    await touch("textbox", name);
    await tab.keyboard.insertText(text);
    await settle();
  }
  async function resize(width) {
    await tab.setViewportSize({width, height: 840});
    await tab.waitForFunction(w => window.ktpanePreviewWidth === w - 36, width);
    await settle();
  }
  async function test(name, width, run) {
    active = name;
    try {
      await tab.setViewportSize({width, height: 840});
      await tab.goto(origin + "/showcase/?embed=1&padding=18&recipe=" + name);
      await tab.waitForFunction(() => window.ktpaneReady && window.ktpanePreviewWidth > 0,
        null, {timeout: 15000});
      await settle();
      await run();
      passed.push(name);
    } catch (err) {
      errors.push([name, err.message.slice(0, 180), (await tree()).slice(0, 650)]);
    }
  }

  try {
    await test("EditorPreview", 840, async () => {
      await expect("实时预览 1 / 3");
      await touch("checkbox", "带上相机和备用电池");
      await expect("实时预览 2 / 3");
      await expect("有未保存的更改");
      await button("+");
      await expect("110%");
      await button("保存");
      await expect("已存入本次会话");
      await resize(635);
      await expect('tab "编辑" [selected]');
      await type("", "海风");
      await expect("有未保存的更改");
      await touch("tab", "预览");
      await expect("海风");
      await expect("2 / 3");
      await resize(320);
      await touch("tab", "编辑");
      await expect("110%");
      await resize(636);
      await expect('slider "调整左右栏宽度"');
      await expect("海风");
    });

    await test("FileExplorer", 1040, async () => {
      await expect("我的文稿 5 / 5");
      await type("按标题筛选", "笔记");
      await expect("1 / 5");
      await button(/^调研笔记 /);
      await expect("车站访谈");
      await type("", "离线测试");
      await expect("离线测试");
      await type("按标题筛选", "无匹配");
      await expect("没有匹配的文件");
      await button("清空筛选");
      await expect("5 / 5");
      await resize(715);
      await button("目录");
      await button(/^发布清单 /);
      await resize(716);
      await button("目");
      await button(/^调研笔记 /);
      await resize(956);
      await expect("文稿信息");
      await expect("离线测试");
    });

    await test("Preferences", 320, async () => {
      await touch("switch", "桌面通知");
      await expect('checkbox "提示音" [disabled]');
      await touch("menu");
      await button("纯文本");
      await expect("笔记.txt");
      await expect("当前会话 · Markdown · 已启用通知");
      await button("应用");
      await expect("当前会话 · 纯文本 · 已关闭通知");
      await button("恢复默认");
      await expect("笔记.md");
      await expect("当前会话 · 纯文本 · 已关闭通知");
      await button("撤销应用");
      await expect("当前会话 · Markdown · 已启用通知");
      await expect('button "撤销应用" [disabled]');
    });

    await test("UnsavedChanges", 340, async () => {
      await touch("switch", "模拟保存失败");
      await button("请求关闭");
      await button("继续编辑");
      await button("请求关闭");
      await button("保存");
      await expect("保存失败，草稿仍保留");
      await touch("switch", "模拟保存失败");
      await button("请求关闭");
      await button("保存");
      await expect("已保存，可以关闭");
      await expect("上次保存 未保存的草稿");
      await type("草稿", "再改");
      await button("请求关闭");
      await button("放弃");
      await expect("已放弃更改");
      await button("请求关闭");
      await expect("可以关闭");
    });

    await test("CommandCenter", 680, async () => {
      await touch("textbox", "");
      await key("Control+k");
      await type("搜索命令", "回访");
      await key("Enter");
      await expect('tab "回访记录" [selected]');
      await resize(340);
      await button("返回上一份");
      await expect('tab "项目计划" [selected]');
      await button("前进一份");
      await expect('tab "回访记录" [selected]');
      await button("打开文档");
      await key("ArrowDown");
      await key("Enter");
      await expect('tab "产品说明" [selected]');
    });

    await test("Dashboard", 360, async () => {
      await touch("slider", /访问趋势/);
      await key("End");
      await expect("第 7 天 · 132 次");
      await button("第 2 天 63");
      await expect("第 2 天 63 次");
      await touch("tab", "14 天");
      await expect("14 / 14");
      await type("筛选表格", "第 11 天");
      await expect("1 / 14");
      await button("第 11 天 82");
      await expect("第 11 天 82 次");
      await touch("tab", "空数据");
      await expect("暂无数据");
      await button("查看最近 7 天");
      await expect("7 / 7");
    });

    if (errors.length) throw Error(JSON.stringify({passed, errors}));
    return passed;
  } finally {
    await tab.close();
  }
}
