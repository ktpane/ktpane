// Open a local page such as /blocks/ first. ?width=320 or ?component=PaneTree limits the run.
// Uses the live canvas, not DOM click() on the hidden accessibility representation.
async page => {
  const base = new URL(page.url());
  if (!/^http:\/\/(127\.0\.0\.1|localhost):\d+$/.test(base.origin)) throw Error("Local preview required");
  const tab = await page.context().newPage(), errors = [], passed = [], params = base.searchParams;
  const widths = params.has("width") ? [Number(params.get("width"))] : [320, 768, 1280];
  let component, width;
  tab.setDefaultTimeout(3800);
  tab.on("pageerror", e => errors.push([component, width, e.message.slice(0, 120)]));
  // Keep clipboard changes in this test window.
  await tab.addInitScript(() => Object.defineProperty(navigator, "clipboard", {
    value: { async writeText(text) { window.copiedCode = text; } }
  }));
  const wait = async (ms = 230) => {
    await tab.waitForTimeout(ms);
    await tab.evaluate(() => new Promise(done => requestAnimationFrame(() => requestAnimationFrame(() => done(true)))));
  };
  const tree = () => tab.locator("body").ariaSnapshot();
  const expect = async (text, visible = true) => {
    for (let i=0; i<15; i++) {
      if ((await tree()).includes(text) === visible) return;
      await wait(100);
    }
    throw Error((visible ? "Missing " : "Unexpected ") + text);
  };
  const check = (ok, msg) => { if (!ok) throw Error(msg); };
  const target = (role, name) => tab.getByRole(role, {name, exact: typeof name === "string"}).first();
  const point = async (role, name) => {
    const item = target(role, name);
    await item.waitFor({state:"visible"});
    const box = await item.boundingBox();
    check(box?.width && box.height, "Cannot find " + name);
    const x = box.x + box.width/2, y = box.y + box.height/2;
    check(x >= 0 && y >= 0 && x < width && y < tab.viewportSize().height, "Clipped control " + name);
    return [x,y];
  };
  const touch = async (role, name) => {
    await tab.mouse.click(...await point(role, name), {delay:50}); await wait();
  };
  const button = name => touch("button", name);
  const toggle = name => touch("switch", name);
  const select = name => touch("tab", name);
  const mark = name => touch("checkbox", name);
  const key = async code => { await tab.keyboard.press(code,{delay:40}); await wait(); };
  const height = () => tab.evaluate(() => window.ktpanePreviewHeight);
  const shot = () => tab.screenshot();
  // Sample actual Skia pixels. The accessibility tree cannot tell whether two
  // steps are connected or a dragged slide has exposed empty background.
  const pixel = async (x,y) => {
    const png = await tab.screenshot({clip:{x:Math.floor(x)-1,y:Math.floor(y)-1,width:3,height:3},scale:"css"});
    return tab.evaluate(async data => {
      const bitmap = await createImageBitmap(new Blob([new Uint8Array(data)],{type:"image/png"}));
      const ctx = document.createElement("canvas").getContext("2d");
      ctx.drawImage(bitmap,0,0);
      const pixels=ctx.getImageData(0,0,3,3).data;
      return Math.max(...Array.from({length:9},(_,i)=>pixels[i*4+1]-pixels[i*4]));
    },Array.from(png));
  };
  const different = (a,b) => a.length !== b.length || a.some((v,i) => b[i] !== v);
  const motion = async () => {
    // This compares the same state on two frames, without a focused input or blinking caret.
    await tab.mouse.move(2,2);
    await wait(330);
    const a = await shot();
    await wait(205);
    const moving = different(a, await shot());
    check(moving === (width !== 768), "Loop does not respect reduced motion");
    await toggle("动画"); await tab.mouse.move(2,2); await wait(350);
    const b = await shot();
    await wait(180);
    check(!different(b, await shot()), "Loop running while motion disabled");
  };
  const cases = {
    async Accordion() {
      await toggle("允许多项展开"); const h = await height();
      await button("备份"); await expect("每天备份工作区");
      check(await height() > h, "Open section lost height");
      await mark("每天备份工作区"); await button("备份"); await expect("每天备份工作区",false);
      await button("备份"); await expect('checkbox "每天备份工作区" [checked]');
    },
    async Breadcrumb() {
      await button("文稿"); await expect("当前文件夹 · 文稿"); await button("重置路径"); await expect("当前文件夹 · 六月");
    },
    async Pagination() {
      await button("下一页"); await expect("#105"); await key("End"); await expect("#117");
      await expect('button "下一页" [disabled]'); await toggle("允许翻页"); await expect('button "上一页" [disabled]');
    },
    async Tree() {
      await button("src"); await expect('button "App.kt"',false); await button("src");
      await button("App.kt"); await expect("已选 · webApp/src/App.kt");
    },
    async Toolbar() {
      await expect('button "画笔" [disabled]'); await toggle("允许绘制");
      await button("画笔"); await expect("当前工具 · 画笔"); await toggle("允许绘制"); await expect("当前工具 · 选择");
    },
    async Separator() {
      await toggle("显示章节名"); await expect("快捷操作",false); await button("置顶"); await expect("已置顶");
    },
    async Alert() {
      await toggle("模拟同步失败"); await expect("同步失败"); await button("重试"); await expect("已同步");
      await button("隐藏"); await button("显示提醒"); await expect("已同步");
    },
    async Skeleton() {
      const h = await height(); await select("五行"); check(await height() > h, "Five lines did not grow");
      await motion(); await mark("加载完成"); await expect("六月工作摘要");
    },
    async Empty() {
      await button("清除筛选"); await expect("周五项目例会"); await select("空项目"); await button("创建笔记"); await expect("新建笔记");
    },
    async Spinner() {
      await motion(); await button("模拟完成"); await expect("附件已整理完成"); await button("再次整理"); await expect("正在整理附件");
    },
    async ContextMenu() {
      await tab.mouse.click(width/2,tab.viewportSize().height/2-14,{button:"right",delay:60}); await wait();
      await expect("创建副本"); await expect('button "移除副本" [disabled]');
      await key("ArrowDown"); await key("Enter"); await expect("副本数量 · 1");
    },
    async Menubar() {
      await button("文件"); await expect("新建笔记"); await key("ArrowRight"); await expect("切换粗体");
      await key("ArrowDown"); await key("Enter"); await expect("已置顶 · 会议记录");
    },
    async HoverCard() {
      await tab.mouse.move(...await point("button","阿宁")); await expect("文档团队");
      await tab.mouse.move(3,3); await expect("文档团队",false); await select("审阅者"); await button("安然"); await expect("设计团队");
    },
    async Collapsible() {
      await button("高级选项"); await mark("附带修订记录"); await button("高级选项");
      await expect("已选附加项 · 2"); await expect("附带修订记录",false);
    },
    async ScrollArea() {
      const h = await height();
      await tab.mouse.move(width/2,tab.viewportSize().height/2); await tab.mouse.wheel(0,220);
      await wait(420); await expect("滚动位置 · 0 px",false); await toggle("缩小高度");
      check(await height() < h, "Viewport failed to shrink"); await expect("滚动位置 · 0 px",false);
    },
    async Sidebar() {
      await button("标为已读"); await select("草稿"); await expect("没有新邮件");
      await select("收件箱"); await button("接收新邮件"); await expect("收件箱 3");
    },
    async NavRail() {
      await toggle("显示名称"); await select("任务"); await expect("当前模块 · 任务 任务");
      await key("Escape"); await expect("任务 任务", false);
      // The focused task must not reopen its hint while the pointer previews another tab.
      await tab.mouse.move(...await point("tab", "成员"));
      await expect("当前模块 · 任务 成员"); await expect("任务 任务", false);
      await select("成员"); await expect("当前模块 · 成员");
      await tab.mouse.move(1, 1); await key("Home"); await expect("当前模块 · 文稿");
      await key("ArrowDown"); await expect("当前模块 · 任务");
    },
    async Inspector() {
      await select("正文"); await toggle("锁定图层"); await button("关闭"); await button("显示属性"); await expect('switch "锁定图层" [checked]');
    },
    async DocumentTabs() {
      await button("关闭草稿"); await expect("放弃未保存"); await button("保留"); await select(/草稿/);
      await button("模拟保存"); await button("关闭草稿"); await expect("计划 · 已保存");
    },
    async Avatar() {
      await touch("textbox","显示名称"); await key("ControlOrMeta+a"); await key("Backspace"); await expect("未命名");
      await tab.keyboard.insertText("🌈 林雨"); await expect("🌈 林雨");
    },
    async AvatarGroup() {
      const member = () => target("img","林雨").boundingBox();
      const first = await member(), second = await target("img","Jo").boundingBox();
      check(first.x+first.width-second.x >= 10,"Avatars do not overlap");
      const adjacent = () => target("img","Jo").boundingBox();
      const settled = async expanded => {
        for (let i=0;i<12;i++) {
          await wait(55);
          const dx = (await adjacent()).x - (await member()).x;
          if (expanded ? dx >= first.width : Math.abs(dx-(second.x-first.x)) < 1) return;
        }
        throw Error(expanded?"Group did not spread":"Group did not collapse");
      };
      await tab.mouse.move(first.x+first.width/2,first.y+first.height/2); await settled(true);
      check(Math.abs((await member()).x-first.x)<2,"First member moved from under the pointer");
      await tab.mouse.move(1,1); await settled(false);
      const more = "查看其余审阅人";
      for (const how of ["Escape","close","outside"]) {
        const p = await point("button",more); await tab.mouse.move(...p); await wait();
        await tab.mouse.click(...p,{delay:50}); await expect("何月");
        await wait();
        if (how === "Escape") await key("Escape");
        else if (how === "close") await button("关闭成员列表");
        else await tab.mouse.click(12,12,{delay:50});
        await tab.mouse.move(1,1);
        await expect("何月",false); await wait(350);
        const dx=(await target("img","Jo").boundingBox()).x - (await member()).x;
        check(Math.abs(dx-(second.x-first.x)) < 1, how+" left the avatars expanded at "+dx);
      }
      await key("Enter"); await expect("何月"); await key("Escape");
      await expect("何月",false);
    },
    async AspectRatio() {
      const h = await height(); await select("1:1"); await expect("封面 · 1:1"); check(await height() > h+65,"Square clipped");
    },
    async Carousel() {
      await button("下一页"); await expect("山崖上的灯塔"); await button("下一页"); await expect("归港");
      await button("下一页"); await expect("海岸漫步");
      const viewport = tab.viewportSize();
      const top = (viewport.height - await height())/2;
      const next = await point("button","下一页");
      const x = width/2, y = top + 42, edge = next[0] - (width===320 ? 22 : 30);
      const dx = (edge-x)*.7;
      await tab.mouse.move(x+dx/2,y);
      await tab.mouse.down();
      try {
        await tab.mouse.move(x-dx/2,y,{steps:12}); await wait(100);
        check(await pixel(edge-18,y) < -15,"The neighbouring orange slide is missing during drag");
      } finally { await tab.mouse.up(); }
      await expect("山崖上的灯塔");
      await wait();
      await touch("radio","3 / 3"); await expect("归港");
      await button("上一页"); await key("End"); await expect("归港");
    },
    async CodeBlock() {
      const h = await height(); await toggle("长行自动换行"); check(await height() > h,"Long line did not wrap");
      await button("复制代码"); await expect("已复制");
      check((await tab.evaluate(() => window.copiedCode)).includes("City walks"),"Copy did not include snippet");
    },
    async Kbd() {
      await select("Windows"); await expect("Ctrl + K"); await select("macOS"); await expect("Command + K");
    },
    async Chip() {
      const before = await point("checkbox","文档");
      await mark("灵感"); await expect('checkbox "灵感" [checked]');
      check(Math.abs((await point("checkbox","文档"))[1]-before[1])<1,"Selection moved the next chip");
      await button("移除设计"); await expect('checkbox "设计"',false); await expect('checkbox "灵感" [checked]');
      await button("恢复标签"); await expect('checkbox "设计" [checked]');
      await mark("设计"); await key("Tab"); await key("Backspace"); await expect('checkbox "设计"',false);
    },
    async Stat() {
      await expect("1,284"); await expect("+16%");
      const before = await point("button","切换统计周期");
      await button("切换统计周期"); await expect("162"); await expect("−3%");
      const after = await point("button","切换统计周期");
      check(Math.hypot(before[0]-after[0],before[1]-after[1])<1,"Stat action moved");
      await button("切换统计周期"); await expect("1,284");
    },
    async Timeline() {
      await button(/审阅完成/); await expect("补充了封面"); await expect("已向订阅者",false);
      await button(/审阅完成/); await expect("补充了封面",false);
    },
    async Steps() {
      const steps = await Promise.all(["1 文件","2 格式","3 预览"].map(name=>target("button",name).boundingBox()));
      const line = i=>pixel(steps[i].x+steps[i].width, steps[i].y+22);
      check(await line(0)>45 && await line(1)<45,"Wrong initial progress");
      await button("3 预览"); await wait(155);
      check(await line(1)>45,"Step 3 did not fill the connector");
      await key("Home"); await wait(155);
      check(await line(0)<45,"Home did not reset progress");
      await key("ArrowRight"); await wait(155);
      check(await line(0)>45,"Keyboard did not advance the step");
    },
    async Attachment() {
      await button(/行程清单/); await expect("美术馆"); await button("移除"); await expect("美术馆",false);
      await button("恢复附件"); await expect("行程清单");
    },
    async Bubble() {
      const h = await height(); await button("阅读全文"); await expect('button "收起"');
      await wait(); check(await height() > h, "Bubble remained clipped");
      await toggle("显示为我的消息"); await expect('switch "显示为我的消息" [checked]'); await button("收起");
    },
    async Message() {
      await button("置顶"); await expect("已置顶"); await button("回复收到"); await expect("收到，南门见"); await button("撤回"); await expect("收到，南门见",false);
    },
    async MessageScroller() {
      await toggle("跟随新增"); await button("添加一条"); await button("跳到最新"); await expect("旅行备忘 15");
    },
    async Prompt() {
      await touch("textbox","写一条本地便笺"); await tab.keyboard.insertText("纸笔🌱\n明天"); await expect("7 / 80");
      await button("记下"); await expect("明天"); await expect("0 / 80");
    },
    async Questionnaire() {
      await mark("美术馆"); await expect('button "确认行程" [disabled]'); await mark("旧书店"); await expect("2 / 2");
      await button("确认行程"); await expect("美术馆 · 旧书店");
    },
    async Trace() {
      await button("全部收起"); await expect("游记和手册",false); await button("全部展开");
      await expect("收录 12 份"); await expect("解决重名"); await button(/导出 暂停/); await expect("解决重名",false);
    },
    async Citations() {
      await button("参观路线"); await expect("第 3 页"); await button("行前备忘"); await expect("第 1 页");
    },
    async Rating() {
      await button("路线评分 4"); await expect("4 / 5"); await button("确认评分"); await expect("重新评分");
      await button("重新评分"); await button("路线评分 2"); await expect("2 / 5");
    },
    async PageHeader() {
      await button("新建文稿"); await expect("共 4 份草稿"); await toggle("窄面板");
      await expect('switch "窄面板" [checked]'); await button("重置"); await expect("共 3 份草稿");
    },
    async StatusBar() {
      await toggle("窄面板"); await button("处理下一份"); await expect("40%");
      for (let i=0; i<3; i++) await button("处理下一份");
      await expect("所有文稿已同步"); await button("重新开始"); await expect("已同步 0 / 5");
    },
    async Icon() {
      await select("30 dp"); await toggle("RTL"); await expect('switch "RTL" [checked]');
      await select("16 dp"); await expect('tab "16 dp" [selected]');
    },
    async IconButton() {
      await toggle("启用按钮"); await expect('button "刷新收件箱" [disabled]'); await toggle("启用按钮");
      await button("刷新收件箱"); await expect("正在刷新"); await expect("已刷新 1 次");
    }
  };
  try {
    for (width of widths) {
      await tab.setViewportSize({width,height:width === 320 ? 480 : width === 768 ? 600 : 720});
      await tab.emulateMedia({reducedMotion:width === 768 ? "reduce" : "no-preference"});
      for (const [name,run] of Object.entries(cases)) {
        component = "Pane"+name;
        if (params.get("component") && !params.get("component").split(",").includes(component)) continue;
        try {
          await tab.mouse.move(1,1);
          await tab.goto(base.origin+"/showcase/?embed=1&component="+component+"&theme="+(width===768?"dark":"light"));
          await tab.waitForFunction(() => window.ktpaneReady && window.ktpanePreviewHeight > 0, null, {timeout:15000});
          await wait(); await run();
          check((await height()) <= tab.viewportSize().height, "Preview overrun");
          passed.push([component,width]);
        } catch(e) {
          errors.push([component,width,e.message.slice(0,100),(await tree()).slice(-210)]);
        }
      }
    }
    check(passed.length+errors.length,"No desktop cases matched");
    if(errors.length)throw Error(JSON.stringify({count:passed.length,errors}));
    return {count:passed.length,passed};
  } finally { await tab.close(); }
}
