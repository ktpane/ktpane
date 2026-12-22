// Run with Playwright CLI on a freshly built local site. No external pictures.
async page => {
  const {origin}=new URL(page.url());
  if(!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local preview required");
  const tab=await page.context().newPage(), errors=[], passed=[];
  const photos=new Set(), requested=new Set();
  tab.setDefaultTimeout(8000);
  tab.on("pageerror",e=>errors.push(e.message));
  await tab.route("**/*",route=>{
    const url=new URL(route.request().url());
    if(url.pathname.startsWith("/showcase/media/")) requested.add(url.pathname);
    if(url.origin===origin || ["blob:","data:"].includes(url.protocol)) return route.continue();
    errors.push("External request "+url.origin);
    return route.abort();
  });
  tab.on("response",r=>{
    const {pathname}=new URL(r.url());
    if(r.status()>=400) errors.push(r.status()+" "+pathname);
    if(r.ok() && pathname.startsWith("/showcase/media/")) photos.add(pathname);
  });
  const check=(ok,message)=>{if(!ok) throw Error(message)};
  const wait=(ms=310)=>tab.waitForTimeout(ms);
  const tree=()=>tab.locator("body").ariaSnapshot();
  const expect=async(text,present=true)=>{
    const end=Date.now()+6000;
    while(Date.now()<end) {
      if((await tree()).includes(text)===present) return;
      await wait(80);
    }
    throw Error(text+" expected "+present+" in "+await tree());
  };
  const open=async(component,sample="2",theme="light")=>{
    photos.clear();
    requested.clear();
    await tab.mouse.move(2,2);
    await tab.goto(origin+"/showcase/?"+new URLSearchParams({component,sample,embed:"1",theme}));
    await tab.waitForFunction(({component,sample})=>window.ktpaneReady &&
      window.ktpanePreview?.component===component && window.ktpanePreview.sample===sample &&
      window.ktpanePreviewHeight>0,{component,sample},{timeout:20000});
    await wait();
  };
  const box=async(role,name)=>{
    const b=await tab.getByRole(role,{name,exact:typeof name==="string"}).boundingBox();
    check(b?.width && b.height,"Missing target "+name);
    return b;
  };
  const click=async(role,name)=>{
    const b=await box(role,name);
    await tab.mouse.click(b.x+b.width/2,b.y+b.height/2,{delay:55});
    await wait();
  };
  const press=async key=>{await tab.keyboard.press(key,{delay:45});await wait()};
  const expectPhotos=async()=>{
    for(let i=0;i<40 && photos.size<2;i++) await wait(100);
    check(photos.size===2 && [0,1].every(i=>photos.has("/showcase/media/"+i+".jpg")),
      "Expected two distinct local photos, got "+[...photos]);
    await wait();
  };
  // The same gradient can differ by two levels per channel when composited
  // through the async image layer. Compare decoded colors, not PNG bytes.
  const same=(a,b)=>a.length===b.length && a.every((v,i)=>Math.abs(v-b[i])<=2);
  const portraits=async()=>{
    const result=[];
    for(const name of ["小满 · @xiaoman","小满 · @mika"]) {
      const {x,y,width,height}=await box("img",name);
      check(Math.abs(width-40)<1 && Math.abs(width-height)<1,"Changed portrait size");
      const png=await tab.screenshot({clip:{x:x+4,y:y+4,width:32,height:32},scale:"css"});
      result.push(await tab.evaluate(async bytes=>{
        const image=await createImageBitmap(new Blob([new Uint8Array(bytes)],{type:"image/png"}));
        const ctx=new OffscreenCanvas(32,32).getContext("2d");
        ctx.drawImage(image,0,0);
        image.close();
        return Array.from(ctx.getImageData(0,0,32,32).data);
      },Array.from(png)));
    }
    check(!same(result[0],result[1]),"Same-name portraits collided");
    return result;
  };
  try {
    await tab.setViewportSize({width:360,height:400});
    await open("PaneAvatar");
    await expectPhotos();
    const loaded=await portraits();
    await click("tab","未设置");
    const fallback=await portraits();
    check(loaded.every((image,i)=>!same(image,fallback[i])),"Missing picture kept the old image");
    await click("tab","无效图");
    const failed=await portraits();
    check(failed.every((image,i)=>same(image,fallback[i])),"Failed image lost identity fallback");
    await click("radio","隐藏头像");
    await expect("小满 · @xiaoman"); await expect("小满 · @mika");
    check(!await tab.getByRole("img",{name:/小满/}).count(),"Hidden avatar still mounted");
    await click("radio","显示头像");
    await click("tab","照片");
    const restored=await portraits();
    check(loaded.every((image,i)=>same(image,restored[i])),"Wrong portrait after restoring photos");
    passed.push("two photos, missing and invalid fallback, hide, restore");

    for(const show of [false,true]) {
      await open("PaneComposer","2","dark");
      if(!show) await click("switch","显示提及头像");
      await click("textbox","输入 @ 查找成员");
      await tab.keyboard.insertText("@");
      await expect("xiaoman"); await expect("mika");
      if(show) await expectPhotos();
      else await press("ArrowDown");
      await press("Enter");
      await expect(show?"people/xiaoman":"people/mika");
      // Replacing an entire reference with its trigger must reopen both
      // suggestions without retaining the previous account.
      await press("ControlOrMeta+a");
      await tab.keyboard.insertText("@");
      await expect("尚未引用成员"); await expect("xiaoman"); await expect("mika");
      if(show) await press("ArrowDown");
      await press("Enter");
      await expect(show?"people/mika":"people/xiaoman");
      await expect(show?"people/xiaoman":"people/mika",false);
      if(!show) check(!requested.size,"Hidden suggestions fetched portraits");
    }
    passed.push("mention and replace both identities with and without portraits");

    await open("PaneHoverCard");
    const trigger=await box("button",/小满/);
    const summary="本周可审阅两篇稿件";
    await tab.mouse.move(trigger.x+23,trigger.y+trigger.height/2);
    await expect(summary); await expect("尚未指定审阅人");
    await tab.mouse.move(2,2); await expect(summary,false);
    await press("Tab"); // Enter the Compose canvas from the browser.
    await press("Tab"); await expect(summary);
    await press("Escape"); await expect(summary,false);
    await press("Enter"); await expect("审阅人 · @mika");
    await click("button",/小满/); await expect("尚未指定审阅人");
    passed.push("avatar hover, focus, Esc and independent activation");

    await open("PaneChoiceCards","1");
    const left=await box("radio","门店自取"),right=await box("radio","快递配送");
    check(left.x+left.width<=right.x && Math.abs(left.width-right.width)<=1 &&
      Math.abs(left.y-right.y)<1,"Expected equal-width preview cards on one line");
    await click("radio","门店自取"); await expect("当天领取 · 免费");
    await press("ArrowRight"); await expect("预计两天送达 · 12 元");
    await click("button","重选"); await expect("请选择配送方式");
    passed.push("choice card layout, keyboard and reset");
    if(errors.length) throw Error(errors.join(", "));
    return passed;
  } finally {await tab.close()}
}
