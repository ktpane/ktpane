// With the local /blocks/ page open, run playwright-cli run-code --filename tests/website-audit-core.mjs.
// Optional ?names=PaneButton,PaneDialog for focused checks. Use ?motion=reduce for reduced motion.
async page => {
  const {origin,searchParams} = new URL(page.url());
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local site only");
  const filter = searchParams.get("names")?.split(",");
  const reduce = searchParams.get("motion")==="reduce";
  const tab = await page.context().newPage(), pass=[], errors=[];
  let current;
  tab.setDefaultTimeout(4200);
  tab.on("pageerror",e=>errors.push([current,e.message.slice(0,165)]));
  const wait = async (ms=235) => {
    await tab.waitForTimeout(ms);
    await tab.evaluate(()=>new Promise(done=>requestAnimationFrame(()=>requestAnimationFrame(()=>done(true)))));
  };
  const tree=()=>tab.locator("body").ariaSnapshot();
  const assert=(value,info)=>{ if(!value) throw Error(info); };
  const find=(role,name)=>tab.getByRole(role,{name,exact:typeof name==="string"}).first();
  const has=async (label,present=true)=>{
    for(let n=0;n<22;n++) {
      if ((await tree()).includes(label)===present) return;
      await wait(60);
    }
    throw Error((present?"Expected ":"Unexpected ")+label);
  };
  const point=async (role,name)=>{
    const target=find(role,name);
    await target.waitFor();
    const b=await target.boundingBox(), x=b.x+b.width/2,y=b.y+b.height/2;
    const {width,height}=tab.viewportSize();
    assert(b.width>0&&b.height>0&&x>0&&x<width&&y>0&&y<height,"Out of view "+name);
    return {x,y};
  };
  const press=async name=>{await tab.keyboard.press(name,{delay:50});await wait();};
  const click=async(role,name)=>{
    const {x,y}=await point(role,name);
    await tab.mouse.move(x,y);
    await tab.mouse.click(x,y,{delay:60});await wait();
  };
  const btn=name=>click("button",name);
  const type=async(name,text)=>{await click("textbox",name);await tab.keyboard.insertText(text);await wait();};
  const size=async(width,height=520)=>{await tab.setViewportSize({width,height});await wait(300);};
  const run=async(id,interact,width=reduce?768:350,height=568)=>{
    current=id;
    if(filter&&!filter.includes(id))return;
    try{
      await tab.setViewportSize({width,height});
      await tab.mouse.move(1,1);
      await tab.goto(origin+"/showcase/?embed=1&component="+id+"&theme="+(reduce?"dark":"light"));
      await tab.waitForFunction(()=>window.ktpaneReady&&window.ktpanePreviewHeight>0,null,{timeout:12000});
      await wait();
      await interact();
      pass.push(id);
    }catch(e){errors.push([id,e.message.slice(0,168),(await tree()).slice(0,250)]);}
  };
  try{
    await tab.emulateMedia({reducedMotion:reduce?"reduce":"no-preference"});
    await run("PaneButton",async()=>{
      await btn("主要"); await has("最近点击 主要"); await btn("危险"); await has("点击 2 次");
      await click("switch","启用按钮"); await has('button "主要" [disabled]');
      await btn("主要"); await has("点击 2 次");
    });
    await run("PaneText",async()=>{await click("radio","28 sp"); await click("checkbox","强调色"); await has('checkbox "强调色" [checked]');await has("山间日出");});
    await run("PaneTextField",async()=>{await type("输入行程名称","很长的行程".repeat(6));await has("名称过长");await btn("清空");await has("0 / 24");});
    await run("PaneTextArea",async()=>{await btn("全选");await has("已选 12");await tab.keyboard.insertText("湖畔🌈\n短途");await has("光标 7");});
    await run("PaneCard",async()=>{await btn("查看路线");await has("收起路线");await click("radio","24 dp");await btn("收起路线");await has("查看路线");});
    await run("PaneCheckbox",async()=>{await click("checkbox","批注");await has("3 / 3 项");await click("checkbox","正文（必选）");await has("3 / 3 项");});
    await run("PaneSwitch",async()=>{await click("switch","自动同步");await has("连接 Wi-Fi 时同步");await click("switch","仅限 Wi-Fi");await has("使用任意网络同步");});
    await run("PaneRadioGroup",async()=>{await click("radio","大号");await has("26 sp ·");await press("ArrowLeft");await has("18 sp ·");});
    await run("PaneTabs",async()=>{
      await click("tab","本周");await has("162 / 210");await press("ArrowRight");await has("315 / 900");
      await press("Home");await has("18 / 30");await press("End");await has("315 / 900");
    });
    await run("PaneSelect",async()=>{await click("menu",/JPEG/);await press("ArrowDown");await press("Enter");await has("Luna.png");await click("menu",/PNG/);await press("Escape");await has("Luna.png");});
    await run("PaneList",async()=>{await btn("第 2 页");await has("已选第 2 页");await btn("跳至末页");await has("回到首页");await btn("第 100 页");await has("已选第 100 页");});
    await run("PaneListItem",async()=>{await btn(/设计团队/);await has("已选 · 设计团队");await btn("稍后决定");await has("已选 · 稍后决定");});
    await run("PaneGrid",async()=>{await btn(/海岸/);await has("已选 1 项");await click("tab","紧凑");await size(820);await btn(/森林/);await has("已选 2 项");});
    await run("SplitPane",async()=>{await btn("等宽分栏");await has("50% / 50%");await click("slider","调整左右栏宽度");await press("ArrowRight");await has("50% / 50%",false);await btn("对调比例");});
    await run("AdaptivePane",async()=>{await has("Compact");await size(636);await has("Medium");await size(996);await has("Expanded");await click("tab","窄屏");await has("Compact");},350);
    await run("PaneScaffold",async()=>{
      await type("标题","海边");await size(716);await has("调整详情栏宽度");await has("8 个字符");await size(956);await has("调整导航栏宽度");
      await click("slider","调整导航栏宽度");const divider=await point("slider","调整导航栏宽度");await press("ArrowRight");
      assert((await point("slider","调整导航栏宽度")).x>divider.x,"Navigation pane did not expand");
      await size(715);await has("调整详情栏宽度",false);await size(716);await has("8 个字符");
    },350);
    await run("PaneProgress",async()=>{await btn("开始导出");await has("暂停");await btn("暂停");await has("继续");await btn("继续");await has("暂停");});
    await run("PaneBadge",async()=>{await btn("接收一封");await has("4 封未读");await btn("全部已读");await has("已读完");});
    await run("PaneTooltip",async()=>{const p=await point("button","置顶");await tab.mouse.move(p.x,p.y);await has("始终排在最上方");await tab.mouse.move(1,1);await has("始终排在最上方",false);await btn("置顶");await has("已置顶");});
    await run("PaneDialog",async()=>{await btn("删除草稿");await has("取消");await press("Escape");await has("取消",false);await btn("删除草稿");await btn("删除");await btn("恢复草稿");await has("删除草稿");},320,284);
    await run("PaneToastHost",async()=>{await btn("保存草稿");await has("草稿已保存");await btn("发布");await has("文章已发布");});
    await run("PaneTheme",async()=>{await click("radio","深色");await click("switch","消息通知");await has('switch "消息通知" [checked]',false);await click("radio","浅色");await has('switch "消息通知" [checked]',false);});
    await run("PaneDrawer",async()=>{
      await btn("目录");await btn("收藏");await has("关闭",false);
      await has("灯塔旁的民宿");await has("周末的徒步路线",false);
      await btn("目录");await press("Escape");await has("关闭",false);
      await size(1080);await btn("目录");await has('button "草稿"');
      await btn("草稿");await has("待确认的行程");
      await btn("显示选项");await click("switch","显示时间");await btn("应用");await has("08:30",false);
    },350);
    await run("PaneMasterDetail",async()=>{
      await btn(/笔记 2 /);await has("文稿 2");
      await press("ControlOrMeta+a");await tab.keyboard.insertText("林间野餐");await has("4 字");
      await btn("返回列表");await has("林间野餐");
      await size(960);await btn(/笔记 3 /);await has("文稿 3");
      await btn(/笔记 2 /);await has("4 字");
    },350);
    await run("PaneMultiSplit",async()=>{
      await has('switch "上下" [checked]',!reduce);
      await btn("山径");await has("山径.md");
      await click("switch","折叠末栏");await has("调整末栏",false);await btn("恢复");await has("调整末栏");
      await size(reduce?350:768);await has('switch "上下" [checked]',reduce);await has("山径.md");
      await click("switch","上下");await has('switch "上下" [checked]',!reduce);
      await btn("重置");await has('switch "上下" [checked]',reduce);
    });
    await run("PanePopover",async()=>{await btn("显示选项");await click("switch","显示标签");await btn("应用");await has("旅行");},320,320);
    await run("PaneMenu",async()=>{await btn("更多操作");await press("ArrowDown");await press("Enter");await has("回收站");await btn("恢复手册");await has("城市漫步手册");},320,255);
    await run("PaneCommand",async()=>{await btn("查找命令");await type("搜索命令","深色");await press("Enter");await has("已执行 · 切换深色主题");},320,300);
    await run("PaneFormField",async()=>{await btn("保存联系人");await has("请填写姓名");await type("联系人 *","赵同学");await type("邮箱 *","hello@example.org");await btn("保存联系人");await has("请填写姓名",false);await has("赵同学");});
    await run("PaneDataTable",async()=>{await btn("文件数 ↕");await type("筛选表格","00000");await has("0 / 6");await press("Escape");await has("6 / 6");await btn(/森林手册/);await has("已选 · 森林手册");},320);
    await run("PaneFrame",async()=>{await btn("切换文件");await has("Notes.md");await btn("切换文件");await has("README.md");});
    await run("PaneTable",async()=>{await click("checkbox","空数据");await has("暂无平台");await click("checkbox","空数据");await has("WebKitGTK");},320);
    await run("PaneNativeSelect",async()=>{const el=tab.locator("select");await el.selectOption({label:"English"});await has("English");await click("checkbox","锁定选择");assert(await el.isDisabled(),"still enabled");});
    await run("PaneScrollHeader",async()=>{const note=tab.getByText(/笔记 · 1$/).first();const y=await note.boundingBox();await tab.mouse.move(160,330);await tab.mouse.wheel(0,215);await wait(400);const after=await note.boundingBox();assert(y&&(!after||after.y<y.y),"header did not scroll");});
    await run("PaneTableOfContents",async()=>{await btn("开发");await has("ktpane dev");await btn("打包");await has("ktpane build");});
    await run("PaneFeedback",async()=>{await btn("反馈");await has("0 / 36");assert(await find("button","提交").isDisabled(),"empty form");await type(/.*/,"旅程");await has("2 / 36");await btn("提交");await has("旅程");},320,340);
    await run("PaneTapMenu",async()=>{await btn("文件操作");await btn("移动");await has('button "移动"',false);await has("移动");},320,310);
    await run("PaneShareSheet",async()=>{await btn("分享");await btn("导出文件");await has('button "导出文件"');await has("复制链接",false);},320,290);
    await run("PaneCommandDock",async()=>{
      await btn("搜索");await has("新建文件");
      await press("ArrowDown");await press("Enter");await has('button "新建窗口"');await has('textbox "搜索"',false);
      await btn("新建窗口");await tab.keyboard.insertText("xxx");await has("没有匹配的命令");
      await press("Escape");await has('textbox "新建窗口"',false);
    });
    await run("PaneCanvas",async()=>{await btn("网格");await has("点阵");await btn("点阵");await has("网格");});
    await run("PaneWorkbench",async()=>{await btn("添加");await has("对象数 · 2");await btn("属性");await has("网格");await press("Escape");await btn("撤销");await has("对象数 · 1");},350);
    await run("PaneFlow",async()=>{await btn("开始");const p=await point("button","开始");await press("ArrowRight");assert((await point("button","开始")).x>p.x,"node did not move");await btn("还原布局");},320);
    await run("PaneLaneBoard",async()=>{await btn("设计");await has("进行中 · 2");await press("ArrowRight");await has("完成 · 1");await btn("重置");await has("待办 · 2");},485);
    await run("PaneNotFound",async()=>{await btn("返回列表");await has("打开文档");await btn("打开文档");await has("文档已移动");});
    if(errors.length||pass.length!==(filter?.length??44))throw Error(JSON.stringify({errors,pass}));
    return pass;
  }finally{await tab.close();}
}
