// Open the local preview first, then use playwright-cli run-code --filename tests/website-audit-charts.mjs.
// Start on /blocks/?only=PaneLineChart,PaneKpi to repeat specific cases.
async page => {
  const base = new URL(page.url());
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(base.origin)) throw Error("Local preview required");
  const only = base.searchParams.get("only")?.split(",");
  const requested = new Set(only);
  const tab = await page.context().newPage();
  const passed = [], errors = [];
  let active;
  tab.setDefaultTimeout(3800);
  tab.on("pageerror", e => errors.push([active,e.message.slice(0,130)]));
  const check = (value,message) => { if (!value) throw Error(message); };
  const wait = delay => tab.waitForTimeout(delay);
  const tree = () => tab.locator("body").ariaSnapshot();
  const height = () => tab.evaluate(() => window.ktpanePreviewHeight);
  async function expect(text) {
    for (let i=0; i<24; i++) {
      if ((await tree()).includes(text)) return;
      await wait(70);
    }
    throw Error("Missing " + text);
  }
  async function touch(role,name) {
    const item = tab.getByRole(role, {name,exact:typeof name==="string"}).first();
    await item.waitFor();
    const b = await item.boundingBox();
    check(b?.width>0 && b.height>0, "Missing target "+name);
    const x=b.x+b.width/2, y=b.y+b.height/2;
    const {width,height} = tab.viewportSize();
    check(x>=0 && x<width && y>=0 && y<height, "Clipped target "+name);
    await tab.mouse.click(x,y,{delay:60});
    await wait(235);
  }
  async function steadyBox(name) {
    // Expanded content re-centers in the embed viewport and the ARIA mirror
    // publishes geometry on its own cadence. Click only once both preview
    // height and mirror rect stay unchanged past the mirror sync period.
    let prev = "", stableSince = Date.now();
    for (let i=0; i<40; i++) {
      const b = await tab.getByRole("button", {name, exact:true}).first().boundingBox();
      const key = JSON.stringify([await height(), b?.x, b?.y, b?.width, b?.height]);
      if (key !== prev) { prev = key; stableSince = Date.now(); }
      else if (Date.now() - stableSince >= 500) return;
      await wait(100);
    }
    throw Error("Table toggle did not settle: " + name);
  }
  // Collect every resize event after an explicit pre-click reset, and only read
  // once the expected height has been reached and events have been quiet for
  // 200ms. This avoids splicing on short-circuit && or reading mid-transition at
  // a fixed sleep offset, without relaxing any assertion below.
  const transition = async (name, doneWhen) => {
    await steadyBox(name);
    await tab.evaluate(() => {
      window.__watch = [];
      window.__watchLast = performance.now();
      if (!window.__watchInstalled) {
        window.__watchInstalled = true;
        window.addEventListener("ktpane-content-resize", () => {
          window.__watch.push(window.ktpanePreviewHeight);
          window.__watchLast = performance.now();
        });
      }
    });
    await button(name);
    for (let i = 0; i < 40; i++) {
      const s = await tab.evaluate(() => ({
        h: window.ktpanePreviewHeight,
        quiet: performance.now() - window.__watchLast,
      }));
      if (doneWhen(s.h) && s.quiet >= 200) break;
      await wait(60);
    }
    return {
      h: await height(),
      heights: await tab.evaluate(() => window.__watch.slice()),
    };
  };
  const button = n => touch("button",n);
  const flip = n => touch("switch",n);
  const pick = n => touch("tab",n);
  const toggle = n => touch("checkbox",n);
  async function key(k) {await tab.keyboard.press(k,{delay:55});await wait(225);}
  async function screenshot() {
    const h = await height();
    return tab.screenshot({clip:{x:0,y:Math.max(0,Math.floor((780-h)/2)),width:320,height:Math.min(h,780)}});
  }
  const changed = (a,b) => a.length!==b.length || a.some((v,i)=>v!==b[i]);
  async function frames(moving) {
    await wait(380);
    const a=await screenshot();
    await wait(270);
    const b=await screenshot();
    check(changed(a,b)===moving, moving?"No motion":"Motion did not stop");
  }
  async function reduce(reduce=true) {
    await tab.emulateMedia({reducedMotion:reduce?"reduce":"no-preference"});
    await wait(260);
  }
  async function run(id,exercise) {
    active="Pane"+id;
    if (only && !requested.delete(active)) return;
    try {
      await tab.mouse.move(2,2);
      await tab.setViewportSize({width:320,height:780});
      await tab.emulateMedia({reducedMotion:"no-preference"});
      await tab.goto(base.origin+"/showcase/?embed=1&component="+active);
      await tab.waitForFunction(()=>window.ktpaneReady && window.ktpanePreviewHeight>0,null,{timeout:12000});
      await wait(300);
      await exercise();
      await reduce();
      await tab.setViewportSize({width:768,height:400});
      await tab.evaluate(()=>window.ktpanePreviewTheme("dark","77ddc2","","1,15,10"));
      await wait(260);
      check(await height()>40 && await tab.locator("canvas").first().isVisible(),"Empty after resize");
      check(!/NaN|Infinity/.test(await tree()),"Non-finite reading");
      passed.push(active);
    } catch(e) {
      errors.push([active,e.message.slice(0,115),(await tree()).slice(0,195)]);
    }
  }
  async function plot(id,exercise) {
    await run(id, async()=>{
      if (id==="LiveLineChart") {
        await flip("暂停图形");
        await expect('switch "暂停图形" [checked]');
      }
      await touch("slider", /悬停/);
      await key("Home");
      const read = async()=> (await tree()).split('button "数据表"')[1]?.split("slider")[0].trim();
      const first=await read();
      const initial=await height();
      await key("ArrowRight");
      check(first && first!==await read(),"Arrow navigation failed");
      await key("End");
      check(first!==await read(),"End failed");
      await key("Home");
      check(first===await read(),"Home failed");
      const e1 = await transition("数据表", h => h > initial);
      await expect("收起表格");
      const expanded = e1.h;
      check(expanded>initial && e1.heights.length>1,"Missing expansion transition");
      const e2 = await transition("收起表格", h => Math.abs(h - initial) < 2);
      await expect("数据表");
      check(Math.abs(e2.h - initial)<2 && e2.heights.length>1,"Missing collapse transition");
      await reduce();
      const r1 = await transition("数据表", h => h === expanded);
      check(r1.h===expanded && r1.heights.length===1,"Reduced motion expanded in steps");
      const r2 = await transition("收起表格", h => Math.abs(h - initial) < 2);
      check(Math.abs(r2.h - initial) < 2 && r2.heights.length===1,"Reduced motion collapsed in steps");
      await reduce(false);
      await exercise();
    });
  }
  try {
    await plot("LineChart",async()=>{
      await pick("近 14 天");await expect("6/1 48 次");
      const full=await height();
      const states=[
        ["空数据","暂无数据"],["单点","6/14 153 次"],["有正有负","访问量变化"],
        ["缺失与零","数据表"],["加载中","正在加载"],["请求失败","访问记录加载失败"],
        ["非法数值","数据超出有效数值范围"],["访问量","数据表"],
      ];
      for (const [state,message] of states) {
        await touch("menu",/.+/);
        await key("ArrowDown");
        await key("Enter");
        await expect('menu "'+state+'"');
        await expect(message);
        check(Math.abs(await height()-full)<=4,"Preview jumped in state "+state);
      }
    });
    await plot("AreaChart",async()=>{await pick("12 小时");await flip("目标线 10");await toggle("缺失一小时");await button("数据表");await expect("缺失");});
    await plot("BarChart",async()=>{await flip("横向");await toggle("对比上月");await toggle("窄面板");await expect("其他地区及海外渠道");check(!(await tree()).includes("slider"),"Expected compact table");});
    await plot("DonutChart",async()=>{await toggle("图片");await expect("视频 295 MB");await pick("零合计");await expect("合计为零");await pick("负值");await expect("不能包含负数");});
    await plot("ScatterChart",async()=>{await toggle("缺少页面 3 的访问量");await button("数据表");await expect("缺失");});
    await plot("BubbleChart",async()=>{await pick("订单");await expect("规模 35 单");});
    await plot("HeatmapChart",async()=>{await toggle("周三 15:00 未采集");await button("数据表");await expect("周三 · 15:00");check(!(await tree()).includes("缺失"),"Gap still present");});
    await plot("WaterfallChart",async()=>{await flip("增加设备支出");await button("数据表");await expect("-420 CNY");});
    await plot("PieChart",async()=>{await pick("本月新增");await expect("106 份");});
    await plot("RadarChart",async()=>{await pick("版本 B");await expect("86 分");await toggle("未评估搜索");await button("数据表");await expect("缺失");});
    await plot("FunnelChart",async()=>{await flip("模拟人数异常");await expect("后续阶段人数不能超过上一阶段");await flip("模拟人数异常");await expect("1000 人");});
    await plot("LiveLineChart",async()=>{
      await pick("16 条"); await expect('tab "16 条" [selected]');
      await button("数据表");
      await expect("收起表格");
      // Keep an inspected reading pinned while testing that the window itself advances.
      const sample=async()=> (await tree()).match(/#\d+/g)?.at(-1);
      const before=await sample();
      await wait(1450);
      check(before && before===await sample(),"Pause lost snapshot");
      await flip("暂停图形");
      await wait(1450);
      check(before!==await sample(),"Stream failed to resume");
    });
    await plot("BumpChart",async()=>{await pick("近三月");await expect("搜索 · M4");});
    await plot("CandlestickChart",async()=>{await flip("最高值异常");await expect("最高与最低值必须涵盖");await flip("最高值异常");await expect("开 42 高 52 低 39 收 50 CNY");});
    await plot("HexChart",async()=>{await pick("200");await expect("87 格");});
    await plot("MirrorAreaChart",async()=>{await flip("缺少正午下载记录");await button("数据表");await expect("下载 缺失");});
    await plot("PolarAreaChart",async()=>{await pick("周末");await expect("0:00 7 通");});
    await plot("PyramidChart",async()=>{await flip("本月数据");await expect("门店 21 件");});
    await plot("RingChart",async()=>{await flip("计入最新批次");await expect("105%");});
    await plot("SankeyChart",async()=>{await flip("模拟循环");await expect("流向包含循环");await flip("模拟循环");await expect("搜索 → 文档");});
    await plot("TreemapChart",async()=>{await flip("包含缓存");await expect("49.1%");});
    await plot("Plot",async()=>{await toggle("区间");await toggle("标记点");await toggle("固定量程");check(!(await tree()).includes("[28, 53]"),"Hidden band still read");});
    await run("Planet",async()=>{
      await pick("新加坡");await expect("1.35° · 103.82°");
      const a=await screenshot();await tab.mouse.move(160,357);await tab.mouse.down();
      await tab.mouse.move(202,384,{steps:10});await tab.mouse.up();await wait(300);
      check(changed(a,await screenshot()),"Globe did not rotate");
    });
    await run("RollingNumber",async()=>{
      const a=await screenshot();await button("+10");await wait(200);
      check(changed(a,await screenshot()),"Digits did not roll");
      await flip("数字滚动");await button("−1");await frames(false);
    });
    await run("Soundwave",async()=>{
      await frames(true);await touch("slider","模拟音量");await key("Home");await expect("模拟音量 · 0%");
      await key("End");await expect("模拟音量 · 100%");await reduce();await frames(false);
    });
    await run("ThinkingOrbs",async()=>{
      await frames(true);await pick("阅读");await expect("正在阅读参考内容");await pick("完成");
      await expect("摘要已完成");await wait(310);await frames(false);await pick("检索");await reduce();await frames(false);
    });
    await run("TiltCard",async()=>{
      const a=await screenshot();await tab.mouse.move(180,295);await wait(340);
      check(changed(a,await screenshot()),"No tilt");
      await flip("跟随指针");await tab.mouse.move(2,2);await wait(300);
      const b=await screenshot();await tab.mouse.move(181,298);await wait(340);
      check(!changed(b,await screenshot()),"Tilt while disabled");
    });
    await run("Micro",async()=>{
      const h=await height();await button(/导入照片/);await wait(160);check(await height()<h,"Task did not collapse");
      await button(/导入照片/);await expect("导入下一张");
      for(let j=0;j<3;j++)await button("导入下一张");await expect("导入完成");
      await button("重新开始");await expect("已导入 0 张");
    });
    await run("Kpi",async()=>{await pick("响应耗时");await expect("112 ms");await pick("访问人数");await expect("1,240");});
    await run("AnimatedBadge",async()=>{await pick("已送达");await expect('tab "已送达" [selected]');await flip("切换动画");await pick("发送失败");await expect('tab "发送失败" [selected]');await frames(false);});
    await run("CircularText",async()=>{
      await frames(true);await flip("顺时针");await frames(true);await flip("旋转");await frames(false);
      await flip("旋转");await reduce();await frames(false);
    });
    await run("Marquee",async()=>{
      await wait(560);await frames(true);
      const before=await height();
      await tab.mouse.move(160,390-before/2+28);await frames(false);
      check(before === await height(),"Hover changed marquee height");
      await tab.mouse.move(2,2);
      await flip("加快速度");await frames(true);await reduce();await frames(false);
      await expect("最晚入场时间");
    });
    if (requested.size) errors.push(["Unknown components",Array.from(requested)]);
    if (errors.length) throw Error(JSON.stringify({passed,errors}));
    return passed;
  } finally {await tab.close();}
}
