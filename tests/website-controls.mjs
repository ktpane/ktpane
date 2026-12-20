// Run with playwright-cli run-code --filename tests/website-controls.mjs on a local Pages preview.
async page => {
  const origin = new URL(page.url()).origin;
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local preview required");
  const tab = await page.context().newPage(), passed = [], errors = [];
  tab.setDefaultTimeout(3500);
  tab.on("pageerror", error => errors.push(error.message));
  const tick = async () => { await tab.waitForTimeout(115); return tab.evaluate(() => new Promise(done =>
    requestAnimationFrame(() => requestAnimationFrame(() => requestAnimationFrame(() => done(true)))))); };
  const tree = () => tab.locator("body").ariaSnapshot();
  async function expect(text) {
    for (let j=0; j<16; j++) {
      if ((await tree()).includes(text)) return;
      await tick();
    }
    throw Error("Expected " + text);
  }
  async function touch(role, name) {
    const target = tab.getByRole(role, { name, exact: typeof name === "string" }).first();
    const rect = await target.boundingBox();
    if (!rect?.width) throw Error("Cannot find " + name);
    await tab.mouse.click(rect.x + rect.width/2, rect.y + rect.height/2, { delay: 60 });
    await tick();
  }
  const button = name => touch("button",name);
  const key = async name => { await tab.keyboard.press(name,{delay:60}); await tick(); };
  const type = async (name,value) => {
    await touch("textbox",name);
    await tab.keyboard.insertText(value);
    await tick();
  };
  async function test(name, run) {
    try {
      await tab.goto(origin + "/showcase/?embed=1&component=Pane" + name);
      await tab.waitForFunction(() => window.ktpaneReady, null, {timeout:10000});
      await tick();
      await run();
      passed.push(name);
    } catch (err) {
      errors.push([name,err.message.slice(0,180),(await tree()).slice(0,330)]);
    }
  }
  try {
    await tab.setViewportSize({width:520,height:760});
    await test("Popover",async () => {
      await button("显示选项"); await touch("switch","显示标签");
      await button("应用"); await expect("旅行");
      await button("显示选项"); await key("Escape"); await expect("旅行");
    });
    await test("Menu",async () => {
      await button("更多操作"); await key("ArrowDown"); await key("Enter");
      await expect("手册已移到回收站"); await button("恢复手册"); await expect("城市漫步手册");
    });
    await test("Command",async () => {
      await button("查找命令"); await type("搜索命令","深色"); await key("Enter");
      await expect("已执行 · 切换深色主题");
    });
    await test("FormField",async () => {
      await button("保存联系人"); await expect("请填写姓名");
      await type("联系人 *","赵同学"); await type("邮箱 *","test@example.com"); await button("保存联系人");
      await expect("赵同学");
      if ((await tree()).includes("请填写姓名")) throw Error("Error was not cleared");
    });
    await test("DataTable",async () => {
      await button("文件数 ↕");
      const text = await tree();
      if (text.indexOf("城市漫步 周晨") > text.indexOf("森林手册 林雨")) throw Error("Numeric sort");
      await type("筛选表格","森林"); await expect("1 / 6");
      await button(/森林手册/); await expect("已选 · 森林手册");
    });
    await test("Drawer",async () => {
      await button("目录"); await expect("关闭"); await key("Escape");
      await tick();
      if ((await tree()).includes("关闭")) throw Error("Drawer did not close");
      await key("Enter"); await expect("关闭"); await tick();
      await button("收藏"); await tick(); await expect("灯塔旁的民宿");
      if ((await tree()).includes("周末的徒步路线")) throw Error("Wrong mailbox");
    });
    await test("MasterDetail",async () => {
      await button(/笔记 2 /); await expect("返回列表"); await button("返回列表"); await expect("今天的笔记 2");
    });
    await test("MultiSplit",async () => {
      await touch("switch","上下"); await expect('switch "上下" [checked]');
      await touch("switch","折叠末栏"); await expect('switch "折叠末栏" [checked]');
      if ((await tree()).includes("调整末栏")) throw Error("Panel not folded");
      await button("恢复"); await expect("调整末栏");
    });
    await test("Stepper",async () => { await button("+"); await expect("共 36 页"); });
    await test("Slider",async () => { await touch("slider","缩放比例"); await key("ArrowRight"); await expect("缩放比例 · 110%"); });
    await test("Combobox",async () => {
      await button("选择城市"); await type("搜索城市","杭州"); await key("Enter"); await expect("杭州");
    });
    await test("SearchField",async () => { await type("搜索文档","设计"); await key("Enter"); await expect("上次搜索 · 设计"); });
    await test("InputOTP",async () => { await type("验证码","124578"); await expect("已填满 6 位"); await button("清空"); });
    await test("Tree",async () => { await button("App.kt"); await expect("已选 · webApp/src/App.kt"); });
    await test("LineChart",async () => {
      await touch("slider",/访问量/); await key("End"); await expect("6/14 153 次");
      await button("数据表"); await expect("6/8");
    });
    await test("DonutChart",async () => {
      await touch("checkbox","图片"); await expect("视频");
      await touch("tab","零合计"); if ((await tree()).includes("NaN")) throw Error("Undefined percent");
    });
    await test("NativeSelect",async () => {
      const menu = tab.getByRole("combobox",{name:"语言"});
      await menu.focus(); await key("E"); await expect("text: English");
      await touch("checkbox","锁定选择");
      if (!await menu.isDisabled()) throw Error("Native selection still enabled");
    });
    await test("Frame",async () => { await button("切换文件"); await expect("Notes.md"); });
    await test("Flow",async () => {
      const node = tab.getByRole("button",{name:"开始"});
      await button("开始"); const before = await node.boundingBox(); await key("ArrowRight");
      const after = await node.boundingBox();
      if (after.x <= before.x) throw Error("Keyboard did not move the node");
    });
    await test("LaneBoard",async () => {
      await button("设计"); await expect("进行中 · 2");
      await key("ArrowRight"); await expect("完成 · 1");
      await key("ArrowLeft"); await key("ArrowLeft"); await expect("待办 · 2");
    });
    await test("Canvas",async () => { await button("网格"); await expect("点阵"); });
    await test("ShareSheet",async () => { await button("分享"); await button("复制链接"); await expect('button "复制链接"'); });
    await test("Workbench",async () => { await button("添加"); await expect("对象数 · 2"); await button("属性"); await expect("网格"); await key("Escape"); });
    await test("ColorPicker",async () => { await touch("radio","#D03666"); await expect('text: "#D03666"'); await button("还原颜色"); await expect('text: "#335CE3"'); });
    await test("Calendar",async () => {
      await button("下个月"); await expect("2028 · 03"); await expect('button "下个月" [disabled]');
      await button("上个月"); await expect("2028 · 02"); await expect("2028-02-29");
    });
    await test("Sidebar",async () => { await touch("tab","草稿"); await expect('tab "草稿" [selected]'); });
    await test("DocumentTabs",async () => { await button("修改文稿"); await expect("• 周报"); });
    await test("Carousel",async () => { await button("下一页"); await expect("山崖上的灯塔"); });
    await test("MessageScroller",async () => { await button("添加一条"); await expect("旅行备忘 15"); });
    await test("Questionnaire",async () => {
      await touch("checkbox","美术馆"); await touch("checkbox","旧书店");
      await expect("2 / 2"); await button("确认行程"); await expect("美术馆 · 旧书店");
    });
    await test("Rating",async () => { await button("路线评分 4"); await expect("4 / 5"); await button("确认评分"); await expect("重新评分"); });
    await test("Prompt",async () => { await type("写一条本地便笺","旅行"); await button("记下"); await expect("旅行"); await expect("0 / 80"); });
    await test("XYPad",async () => { await button("回到中心"); await expect("X 50% Y 50%"); });
    await test("EmojiPicker",async () => { await type("按名称搜索","多云"); await button(/多云/); await expect("已选 · ☁️ 多云"); });
    await test("ButtonGroup",async () => { await button("发布"); await expect("已发布"); });
    await test("ChoiceCards",async () => { await touch("radio",/云端/); await expect("保存到 · 云端"); });
    await test("TapMenu",async () => { await button("文件操作"); await button("归档"); await expect("text: 归档"); });
    await test("BubbleChart",async () => { await touch("tab","订单"); await expect('tab "订单" [selected]'); await button("数据表"); await expect("搜索"); });
    await test("AutoTextArea",async () => {
      const editor=tab.getByRole("textbox");
      const size=await editor.boundingBox();
      await type("写下想法","第一行\n第二行\n第三行\n第四行\n第五行");
      if ((await editor.boundingBox()).height <= size.height) throw Error("Field did not grow");
      await button("清空"); await expect("0 个字符");
    });
    await test("Form",async () => {
      await button("保存"); await expect("请填写此项");
      await type("用户名 *","admin"); await button(/保存/); await expect("用户名已被占用");
      await button(/保存/);
      await type("备注","第二次");
      await expect('button "保存');
      await tick(); await tick(); await tick();
      if ((await tree()).includes("用户名已被占用")) throw Error("Stale error after editing");
      await touch("textbox","用户名 *"); await key("End"); await tab.keyboard.insertText("2"); await tick();
      await button(/保存/); await expect("已保存 · admin2");
    });
    await test("Notification",async () => {
      await button("归档"); await expect("撤销");
      await button("归档"); await expect("已归档文稿 2");
      await button("报告错误"); await button("报告错误");
      await button("撤销"); await expect("已恢复文稿 1"); await expect("撤销");
      await button("撤销"); await expect("已恢复文稿 2"); await expect("空间不足 × 2");
      await button("关闭");
    });
    await test("Share",async () => {
      await touch("switch","模拟邀请失败");
      await type("邮箱，多个用逗号分隔","a@example.com,b@example.com");
      await key("Enter"); await button("邀请"); await expect("模拟失败，请关闭");
      await touch("switch","模拟邀请失败"); await button("邀请"); await expect("已有权限 · 4");
      await button("移除 a@example.com"); await expect("已有权限 · 3");
    });
    await test("SelectionMode",async () => {
      await touch("switch","只看记录"); await expect("已选 2 项，隐藏 1 项");
      await touch("switch","只看记录"); await touch("checkbox","设计方案");
      await key("Shift+ArrowDown"); await expect("已选 2 项，隐藏 0 项");
      await key("Shift+ArrowDown"); await expect("已选 3 项，隐藏 0 项");
    });
    await test("TagInput",async () => {
      await button("试填一组"); await button("添加"); await expect("4 / 6"); await button("移除 Kotlin"); await expect("3 / 6");
    });
    await test("Sortable",async () => {
      await button("下移 导言"); await expect('button "上移 准备工作" [disabled]');
      await button("撤销上次移动"); await expect('button "上移 导言" [disabled]');
    });
    await test("StatusBar",async () => { await button("处理下一份"); await expect("已同步 2 / 5"); });
    await test("IconButton",async () => { await button("刷新收件箱"); await expect("正在刷新"); await expect("已刷新 1 次"); });
    await test("Icon",async () => { await touch("switch","RTL"); await expect('switch "RTL" [checked]'); });
    await test("Planet",async () => { await touch("tab","新加坡"); await expect("1.35° · 103.82°"); });
    await test("Plot",async () => {
      await touch("checkbox","区间"); await touch("checkbox","标记点"); await button("数据表"); await expect("09:00");
    });
    await test("CandlestickChart",async () => { await touch("switch","最高值异常"); await expect("最高与最低值必须涵盖"); });
    await test("SankeyChart",async () => { await touch("switch","模拟循环"); await expect("流向包含循环"); });
    await test("LiveLineChart",async () => { await touch("switch","暂停图形"); await expect('switch "暂停图形" [checked]'); });
    if (errors.length) throw Error(JSON.stringify({passed, errors}));
    return passed;
  } finally { await tab.close(); }
}
