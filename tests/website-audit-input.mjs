// Run against a local KtPane preview with playwright-cli run-code --filename.
// /blocks/?auditWidth=320&motion=reduce repeats each interaction with reduced motion.
// Append &frames for the first click, settled state and interaction example.
async page => {
  const {origin,searchParams} = new URL(page.url());
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local preview required");
  const tab = await page.context().newPage();
  const width = +(searchParams.get("auditWidth") || 480);
  const reduced = searchParams.get("motion") === "reduce";
  const selected = searchParams.get("only")?.split(",");
  const frames = searchParams.has("frames");
  const passed = [], errors = [];
  let active;
  let sampled = false;
  tab.on("pageerror", e => errors.push([active, e.message.slice(0,220)]));
  tab.setDefaultTimeout(3200);
  const pause = async (ms=178) => {
    await tab.waitForTimeout(ms);
    await tab.evaluate(() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(() => resolve(true)))));
  };
  const tree = () => tab.locator("body").ariaSnapshot();
  async function expect(text, present=true) {
    for (let n=0; n<27; n++) {
      if ((await tree()).includes(text) === present) return;
      await tab.waitForTimeout(68);
    }
    throw Error("Expected " + (present ? "" : "removal of ") + text);
  }
  const control = (role,name,i=0) => tab.getByRole(role, {name, exact:typeof name === "string"}).nth(i);
  async function touch(role,name,i=0) {
    const node = control(role,name,i);
    await node.waitFor();
    const rect = await node.boundingBox();
    const x = rect.x+rect.width/2, y = rect.y+rect.height/2;
    if (!rect.width || !rect.height || x<0 || x>=width || y<0 || y>=tab.viewportSize().height)
      throw Error("Control outside viewport " + name);
    await tab.mouse.move(x,y);
    await tab.mouse.click(x,y,{delay:65});
    if (frames && !sampled) {
      sampled = true;
      await shot("-start");
      await pause(200);
      await shot("-settled");
    }
    await pause();
  }
  const button = (name,index=0) => touch("button",name,index);
  const toggle = name => touch("switch",name);
  const key = async key => { await tab.keyboard.press(key,{delay:55}); await pause(); };
  const enter = async (name,text,replace=false) => {
    if (name !== null) await touch("textbox",name);
    if (replace) await tab.keyboard.press("ControlOrMeta+a");
    await tab.keyboard.insertText(text);
    await pause();
  };
  const shot = async (suffix="") => {
    if (frames) await tab.screenshot({path:"output/playwright/input/"+active+"-"+width+"-"+(reduced?"reduce":"normal")+suffix+".png"});
  };
  // The selected 29 Dec – 4 Jan interval spans both the month and the year.
  // In each view, locate the two rows using active dates and inspect the real
  // pixels of the adjacent-month cells, which deliberately have no tab stops.
  async function crossMonthRange(january) {
    await tab.mouse.move(1,1);
    await pause();
    const anchors = january ? ["2028-01-01","2028-01-02","2028-01-08"]
      : ["2027-12-29","2027-12-30","2027-12-22"];
    const rects=await Promise.all(anchors.map(day=>control("button",day).boundingBox()));
    const png=(await tab.screenshot()).toString("base64");
    const colors=await tab.evaluate(async ({png,rects,january})=>{
      const [a,b,c]=rects, image=new Image();
      image.src="data:image/png;base64,"+png;
      await image.decode();
      const canvas=document.createElement("canvas");
      canvas.width=innerWidth; canvas.height=innerHeight;
      const ctx=canvas.getContext("2d",{willReadFrequently:true});
      ctx.drawImage(image,0,0,innerWidth,innerHeight);
      const dx=b.x-a.x, dy=Math.abs(c.y-a.y);
      const read=(col,row=0)=>{
        const x=a.x+a.width/2+dx*(col-(january?5:2));
        const y=a.y+a.height*.18+dy*row;
        return [...ctx.getImageData(Math.round(x),Math.round(y),1,1).data].slice(0,3);
      };
      return {
        before:read(1), after:read(2,1), start:read(2), end:read(1,1),
        // Include the boundary between 31 December and 1 January.
        middle:[read(3),read(4),read(4.5),read(5),read(6),read(0,1)]
      };
    },{png,rects,january});
    const distance=(a,b)=>a.reduce((total,x,i)=>total+Math.abs(x-b[i]),0);
    const {before,after,start,end,middle}=colors;
    if (distance(before,after)>8 || distance(start,end)>8 || distance(start,middle[0])<35 ||
        distance(before,middle[0])<15 || middle.some(rgb=>distance(rgb,middle[0])>8)) {
      throw Error("Broken cross-month range in "+anchors[0]+" "+JSON.stringify(colors));
    }
  }
  const test = async (name, run) => {
    if (selected && !selected.includes(name)) return;
    active = name;
    sampled = false;
    try {
      await tab.goto(origin+"/showcase/?embed=1&component=Pane"+name);
      await tab.waitForFunction(() => window.ktpaneReady && window.ktpanePreviewHeight>0,null,{timeout:12000});
      await pause();
      await run();
      passed.push(name);
    } catch(error) {
      errors.push([name,error.message.slice(0,145),(await tree()).slice(-215)]);
    }
  };
  try {
    await tab.setViewportSize({width,height:720});
    await tab.emulateMedia({reducedMotion:reduced?"reduce":"no-preference"});
    await test("Slider",async()=>{
      await touch("slider","缩放比例"); await key("End"); await expect("150%");
      await key("Home"); await expect("50%"); await toggle("锁定缩放"); await shot();
      await touch("slider","缩放比例"); await expect("缩放比例 · 50%");
    });
    await test("Stepper",async()=>{
      await button("−"); await expect('button "−" [disabled]');
      await button("+"); await key("End"); await expect("共 96 页"); await shot();
    });
    await test("Combobox",async()=>{
      await button("选择城市"); await enter("搜索城市","厦门"); await expect("未找到城市"); await shot();
      await enter(null,"州",true); await key("ArrowDown"); await key("Enter");
      await expect("目的地 · 苏州"); await button("清除目的地"); await expect("选择城市");
    });
    await test("MultiSelect",async()=>{
      await button("添加标签"); await enter("搜索标签","摄影"); await key("Enter");
      await expect("移除摄影"); await shot(); await key("Escape"); await expect("已选 2 个标签");
      const remove = await control("button","移除旅行").boundingBox();
      await tab.mouse.click(remove.x - 16,remove.y+remove.height/2,{delay:55});
      await pause(); await expect("已选 2 个标签");
      await button("移除旅行"); await expect("已选 1 个标签"); await expect("移除旅行",false);
      await expect("移除摄影");
    });
    await test("ToggleGroup",async()=>{
      await touch("checkbox","斜体"); await expect('checkbox "斜体" [checked]');
      await touch("checkbox","下划线"); await expect('checkbox "下划线" [checked]'); await shot();
    });
    await test("InputOTP",async()=>{
      const rect = await control("textbox","验证码").boundingBox();
      const png = (await tab.screenshot({clip:rect,scale:"css"})).toString("base64");
      const offsets = await tab.evaluate(async data=>{
        const img = new Image();
        img.src = "data:image/png;base64," + data;
        await img.decode();
        const c = document.createElement("canvas");
        c.width = img.width; c.height = img.height;
        const g = c.getContext("2d");
        g.drawImage(img,0,0);
        const pixels = g.getImageData(0,0,c.width,c.height).data;
        return Array.from({length:6},(_,i)=>{
          const x = Math.floor(c.width*(i+.5)/6);
          const background = pixels[(3*c.width+x)*4];
          let sum = 0, weighted = 0;
          for(let y=3;y<c.height-3;y++) {
            const weight = Math.abs(background-pixels[(y*c.width+x)*4]);
            sum += weight;
            weighted += (y+.5-c.height/2)*weight;
          }
          return sum > 40 ? weighted/sum : null;
        });
      },png);
      if (offsets.some(y=>y==null || Math.abs(y)>.6))
        throw Error("Off-centre empty slots "+JSON.stringify(offsets));
      await enter("验证码","012345"); await expect("已填满 1 次"); await shot();
      await key("Backspace"); await expect("已填满 6 位",false); await enter(null,"7");
      await expect("已填满 2 次"); await button("清空"); await expect('button "清空" [disabled]');
    });
    await test("SearchField",async()=>{
      await enter("搜索文档","航海"); await expect("没有匹配的文档"); await shot();
      await key("Escape"); await expect("团队日程"); await enter(null,"设计"); await key("Enter");
      await expect("上次搜索 · 设计");
    });
    await test("PasswordField",async()=>{
      await enter("示例密码","example"); await expect("长度 · 7"); await button("显示");
      await expect('button "隐藏"'); await shot(); await button("隐藏"); await toggle("允许编辑");
      await expect('button "显示" [disabled]');
    });
    await test("Calendar",async()=>{
      const height = await tab.evaluate(()=>window.ktpanePreviewHeight);
      await button("下个月"); await expect("2028 · 03"); await expect('button "下个月" [disabled]'); await shot();
      await button("上个月"); await button("上个月"); await expect('button "上个月" [disabled]');
      await button("回到闰日"); await expect("2028 · 02");
      await button("2028-02-28"); await expect("2028-02-28 · 一");
      if (height !== await tab.evaluate(()=>window.ktpanePreviewHeight)) throw Error("Calendar height changed");
    });
    await test("DatePicker",async()=>{
      await button("2027-06-16"); await expect("2027 · 06"); await shot();
      await key("ArrowRight"); await key("Enter"); await expect("到店日期 · 2027-06-17");
      await toggle("允许改期"); await expect('button "2027-06-17" [disabled]');
    });
    await test("DateRangePicker",async()=>{
      await expect("行程天数 · 7"); await crossMonthRange(true);
      await button("上个月"); await expect("2027 · 12"); await crossMonthRange(false);
      await button("下个月"); await button("下个月"); await expect("2028 · 02"); await shot();
      await key("Tab"); await key("Home"); await key("Enter"); await expect("选择行程的另一个端点");
      await key("ArrowRight"); await key("Enter"); await expect("行程天数 · 2");
    });
    await test("TimePicker",async()=>{
      await button("+",1); await expect("提醒时间 · 09:45");
      await toggle("按 15 分钟调整"); await button("+",1); await expect("09:46"); await shot();
      await touch("slider","mm"); await key("ArrowUp"); await expect("09:47");
    });
    await test("ColorPicker",async()=>{
      await touch("radio","#D03666"); await expect('text: "#D03666"');
      await touch("slider","R"); await key("Home"); await expect("#003666"); await shot();
      await button("还原颜色"); await expect("#335CE3");
    });
    await test("ButtonGroup",async()=>{
      await expect('button "归档" [disabled]'); await button("发布"); await toggle("纵向排列");
      await expect('switch "纵向排列" [checked]'); await shot();
      await button("归档"); await expect("已归档");
    });
    await test("InputGroup",async()=>{
      await enter("站点名","notes",true); await toggle("内部站点"); await expect("保存的名称 · notes"); await shot();
    });
    await test("Label",async()=>{
      await button("项目名称 *"); await enter(null,"工作室"); await shot();
      const value = await tab.locator(".compose-backing-field").first().textContent();
      if (value !== "工作室") throw Error("Label did not focus field");
    });
    await test("Toggle",async()=>{
      await button("置顶笔记"); await expect("显示在笔记列表顶部"); await toggle("只读模式");
      await expect('button "已置顶" [disabled]'); await shot();
    });
    await test("Marker",async()=>{
      await toggle("区分大小写");
      await expect('switch "区分大小写" [checked]'); await shot();
      await button("清空"); await enter("查找文字","灯塔"); await expect("灯塔");
    });
    await test("Direction",async()=>{
      await toggle("从右向左排列"); await expect("RTL"); await shot();
      await toggle("从右向左排列"); await expect("LTR");
    });
    await test("AlertDialog",async()=>{
      await button("关闭编辑器"); await expect("继续编辑"); await shot(); await key("Escape");
      await expect("继续编辑",false); await button("关闭编辑器"); await button("丢弃"); await expect("草稿已丢弃");
    });
    await test("NavigationMenu",async()=>{
      await button("资料库"); await expect("星标"); await shot(); await button("星标"); await expect("资料库 / 星标");
      await button("设置"); await key("Escape"); await expect("账号",false);
    });
    await test("Sheet",async()=>{
      await button("导出格式 · PDF"); await touch("radio","TXT"); await key("Escape");
      await expect("导出格式 · PDF"); await expect("完成", false);
      await button("导出格式 · PDF"); await touch("radio","HTML"); await shot();
      await button("完成"); await expect("导出格式 · HTML");
    });
    await test("ChoiceCards",async()=>{
      await touch("radio",/团队/); await expect("保存到 · 本机");
      await touch("radio",/云端/); await expect("保存到 · 云端"); await shot();
    });
    await test("ProgressButton",async()=>{
      const height = await tab.evaluate(()=>window.ktpanePreviewHeight);
      await button("导出"); await expect("导出中"); await shot();
      if (height !== await tab.evaluate(()=>window.ktpanePreviewHeight)) throw Error("Progress button shifted");
      await tab.waitForTimeout(1700); await expect("模拟导出完成");
    });
    await test("Share",async()=>{
      await toggle("模拟邀请失败"); await enter("邮箱，多个用逗号分隔","hello@example.com");
      await key("Enter"); await button("邀请"); await expect("模拟失败"); await shot();
      await toggle("模拟邀请失败"); await button("邀请"); await expect("已有权限 · 3");
      await button("移除 hello@example.com"); await expect("已有权限 · 2");
    });
    await test("BarPicker",async()=>{
      await button("定位高峰"); await expect("10:00 · 42"); await touch("slider","每小时到访"); await key("Home");
      await expect("8:00 · 18"); await shot();
    });
    await test("RangeMeter",async()=>{
      await touch("slider","音量增益"); await key("End"); await expect("音量增益 · 12");
      await toggle("锁定读数"); await expect('switch "锁定读数" [checked]');
      await touch("slider","音量增益"); await expect("音量增益 · 12"); await shot();
      await toggle("锁定读数"); await touch("slider","音量增益"); await expect("音量增益 · 0");
    });
    await test("CurrencyInput",async()=>{
      await enter("CNY","12.999",true); await expect("金额格式有误"); await shot();
      await enter(null,"0.08",true); await expect("最小单位 · 8");
    });
    await test("Exchange",async()=>{
      await button("交换方向"); await expect("USD 14.29"); await shot();
      await button("交换方向"); await expect("CNY 700.00");
    });
    await test("DayGrid",async()=>{
      await button("最后一天"); await expect("第 84 天"); await touch("slider","练习次数"); await key("Home");
      await expect("第 1 天"); await key("ArrowRight"); await expect("第 8 天"); await shot();
    });
    await test("XYPad",async()=>{
      await button("回到中心"); await expect("X 50% Y 50%");
      await tab.mouse.click(width/2,340,{delay:65}); await pause(); await key("ArrowRight"); await expect("X 51%"); await shot();
      await tab.mouse.down();
      try {
        await tab.mouse.move(1,1,{steps:8}); await expect("X 0% Y 0%");
        await tab.mouse.move(width-1,715,{steps:14}); await expect("X 100% Y 100%"); await shot("-edge");
      } finally { await tab.mouse.up(); }
    });
    await test("EmojiPicker",async()=>{
      await touch("tab","动物与自然"); await enter("搜索中文、英文或符号","彩虹"); await button(/彩虹/); await expect("已选 🌈 · 彩虹"); await shot();
    });
    await test("ModelPicker",async()=>{
      await touch("checkbox","收藏",1); await touch("tab","收藏"); await button(/Pine Forest/);
      await expect("本地样本 · pine"); await button(/Oak Forest/); await expect("本地样本 · oak"); await shot();
    });
    await test("Usage",async()=>{
      await button("+ 15 MB"); await button("+ 15 MB"); await expect("110%"); await shot(); await button("重置"); await expect("80%");
      await button(/项目存储/); await expect("本地样本",false);
      await button(/项目存储/); await expect("本地样本");
    });
    await test("DateTimePicker",async()=>{
      await button("2028-02-29"); await expect("2028 · 02"); await shot();
      await key("ArrowRight"); await key("Enter"); await expect("本地预约 · 2028-03-01");
      await button("+",1); await expect("10:30");
    });
    await test("AutoTextArea",async()=>{
      const field = control("textbox","写下想法"), before = await field.boundingBox();
      await enter("写下想法","一\n二\n三\n四\n五");
      if ((await field.boundingBox()).height <= before.height) throw Error("No height change");
      await shot(); await button("清空"); await expect("0 个字符");
    });
    await test("Form",async()=>{
      await button("保存"); await expect("请填写此项"); await enter("用户名 *","admin");
      await button(/保存/); await expect("用户名已被占用"); await shot();
      await enter("用户名 *","shared",true); await button(/保存/); await expect("已保存");
    });
    await test("Notification",async()=>{
      await button("归档"); await expect("撤销"); await button("归档"); await expect("已归档文稿 2"); await shot();
      await button("撤销"); await expect("已恢复文稿 1");
      await button("撤销"); await expect("已恢复文稿 2");
    });
    await test("SelectionMode",async()=>{
      await toggle("只看记录"); await expect("隐藏 1 项"); await shot(); await button("全部清除"); await expect("已选 0 项");
    });
    await test("TagInput",async()=>{
      await button("试填一组"); await button("添加"); await expect("4 / 6"); await shot();
      await button("移除 Kotlin"); await expect("3 / 6"); await toggle("锁定"); await expect('button "添加" [disabled]');
    });
    await test("Sortable",async()=>{
      await button("下移 导言"); await expect('button "上移 准备工作" [disabled]'); await shot();
      await button("撤销上次移动"); await expect('button "上移 导言" [disabled]');
      await pause();
      const first = await control("button","上移 导言").boundingBox();
      const last = await control("button","上移 常见问题").boundingBox();
      await tab.mouse.move(first.x-48,first.y+first.height/2);
      await tab.mouse.down();
      try {
        await tab.mouse.move(last.x-48,last.y+last.height,{steps:16});
        await pause(); await shot("-drag");
      } finally { await tab.mouse.up(); }
      await pause(); await expect('button "下移 导言" [disabled]');
      await key("Home"); await expect('button "上移 导言" [disabled]');
    });
    if (!passed.length || errors.length) throw Error(JSON.stringify({passed,errors}));
    return {width,reduced,passed};
  } finally {await tab.close();}
}
