// Local Playwright CLI test of the second-level examples in the component reference.
async page => {
  const origin = new URL(page.url()).origin;
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local preview required");
  const tab = await page.context().newPage();
  const errors=[], done=[];
  tab.setDefaultTimeout(4500);
  tab.on("pageerror", error => errors.push(error.message));
  const open = async (component,sample) => {
    await tab.mouse.move(1,1);
    await tab.goto(origin+"/showcase/?embed=1&component=Pane"+component+"&sample="+sample);
    await tab.waitForFunction(()=>window.ktpaneReady && window.ktpanePreviewHeight>0,null,{timeout:14000});
    await tab.waitForTimeout(330);
    done.push(component+"/"+sample);
  };
  const read=()=>tab.locator("body").ariaSnapshot();
  const expect=async text=>{
    for(let i=0;i<16;i++) {
      if ((await read()).includes(text)) return;
      await tab.waitForTimeout(80);
    }
    throw Error(done.at(-1)+" missing "+text+" in "+await read());
  };
  const click=async (name,role="button")=>{
    const b=await tab.getByRole(role,{name,exact:true}).first().boundingBox();
    if (!b) throw Error("Missing "+name);
    const x=b.x+b.width/2, y=b.y+b.height/2;
    await tab.mouse.move(x,y);
    await tab.waitForTimeout(220);
    await tab.mouse.click(x,y,{delay:70});
    await tab.waitForTimeout(350);
  };
  const press=async key=>{
    await tab.keyboard.press(key,{delay:45});
    await tab.waitForTimeout(290);
  };
  try {
    await tab.setViewportSize({width:350,height:540});
    await tab.emulateMedia({reducedMotion:"no-preference"});
    await open("AvatarGroup",0);
    await click("苏阳"); await expect("当前审阅人 · 苏阳");
    await click("展开成员"); await click("徐川"); await expect("当前审阅人 · 徐川");
    await open("Chip",1);
    await expect('checkbox "分配给我" [checked] [disabled]');
    await click("锁定筛选","switch"); await click("分配给我","checkbox");
    if ((await read()).includes('[checked]')) throw Error("Chip selection did not clear");
    await open("Stat",0);
    await click("本周","tab"); await expect("148 ms +8 ms");
    await click("今天","tab"); await expect("126 ms −12 ms");
    await open("Steps",0);
    await click("继续"); await click("HTML","tab"); await click("继续"); await expect("Coastal walk.html");
    await click("修改文件名"); await expect("文件名");
    await open("Steps",2);
    await expect('button "3 预览" [disabled]');
    await click("改用 PDF"); await expect("重置");
    if ((await read()).includes("[disabled]")) throw Error("Preview still disabled after recovery");
    await open("Carousel",0);
    await click("循环翻页","switch"); await expect('button "上一页" [disabled]');
    await open("Carousel",2);
    await click("下一页"); await expect("午后的灯塔");
    await press("ArrowDown"); await expect("傍晚的帆船");
    await press("ArrowUp"); await expect("午后的灯塔");
    await click("自动播放","switch"); await tab.mouse.move(175,225);
    await tab.waitForTimeout(3250); await expect("午后的灯塔");
    await tab.mouse.move(1,1); await tab.waitForTimeout(3080); await expect("傍晚的帆船");
    await open("Carousel",3);
    await click("从右向左阅读","switch"); await click("下一页"); await expect("山谷");
    await press("ArrowLeft"); await expect("湖泊"); await expect("草原");
    if (errors.length) throw Error(JSON.stringify(errors));
    return done;
  } finally { await tab.close(); }
}
