// Run against the local alpha.3 site. All fixtures are files in this Showcase.
async page => {
  const {origin}=new URL(page.url());
  if (!/^http:\/\/(127\.0\.0\.1|localhost):\d+$/.test(origin)) throw Error("Local site only");
  const tab=await page.context().newPage(), errors=[], media=new Set(), requested=new Set(), passed=[];
  tab.on("pageerror", error=>errors.push(error.message));
  tab.on("request", request=>{
    const path=new URL(request.url()).pathname;
    if(path.startsWith("/showcase/media/")) requested.add(path);
  });
  tab.on("response", response=>{
    const url = new URL(response.url());
    if (url.protocol === "blob:") return;
    if (url.origin !== origin || response.status()>=400) errors.push(response.status()+" "+url.pathname);
    if(url.pathname.startsWith("/showcase/media/") && response.ok()) media.add(url.pathname);
  });
  const wait=(ms=280)=>tab.waitForTimeout(ms);
  const body=tab.locator("body");
  const has=async match=>{
    const end=Date.now()+12000;
    while(Date.now()<end) {
      if(match.test(await body.ariaSnapshot())) return;
      await wait(80);
    }
    throw Error(match+" not found in "+(await body.ariaSnapshot()).slice(0,600)+" "+errors);
  };
  async function click(name,role="button",index=0) {
    const l=tab.getByRole(role,{name,exact:typeof name==="string"}).nth(index);
    const box=await l.boundingBox({timeout:6000});
    if(!box?.width || !box.height) throw Error("Missing hit area for "+name);
    await tab.mouse.click(box.x+box.width/2,box.y+box.height/2,{delay:45});
    await wait();
  }
  const photo=index=>tab.waitForResponse(response=>
    response.ok() && new URL(response.url()).pathname==="/showcase/media/"+index+".jpg",
    {timeout:10000});
  async function open(component,sample="",width=438) {
    await tab.setViewportSize({width,height:660});
    await tab.goto(origin+"/showcase/?"+new URLSearchParams({component,sample,embed:"1",theme:"light"}));
    await tab.waitForFunction(({component,sample}) =>
      window.ktpaneReady && window.ktpanePreview?.component===component &&
      window.ktpanePreview.sample===sample && window.ktpanePreviewHeight>0,{component,sample});
    await wait();
  }
  try {
    await open("PaneRichText");
    await click("@小满","link",1);
    await has(/south \/ 17/);
    passed.push("same name, second identity");
    await open("PaneMarkdown");
    await has(/\[查阅地图\]\[map\]/);
    await click("切换链接定义");
    await click("查阅地图","link");
    await has(/https:\/\/example.org\/map/);
    passed.push("late definition");
    await open("PaneDeferredContent");
    await has(/显示 2 项媒体内容/);
    await has(/显示 1 项媒体内容/);
    if(requested.size) throw Error("Hidden media requested "+[...requested]);
    await Promise.all([photo(0),photo(1),click("显示 2 项媒体内容")]);
    await has(/紫色山峦/); await has(/青色山峰/); await has(/显示 1 项媒体内容/);
    if(requested.size!==2 || !["0","1"].every(i=>media.has("/showcase/media/"+i+".jpg")))
      throw Error("Expected just the first entry "+[...requested]);
    await Promise.all([photo(2),click("显示 1 项媒体内容")]);
    await has(/赤色山谷/);
    if(!media.has("/showcase/media/2.jpg")) throw Error("Second entry did not load");
    passed.push("no hidden requests, then 2 and 1 photos");
    await open("PaneDeferredContent","0");
    await click("自动加载图片","switch"); await has(/紫色山峦/);
    await click("自动加载图片","switch"); await has(/显示 1 项媒体内容/);
    await click("显示 1 项媒体内容"); await has(/紫色山峦/);
    await click("自动加载图片","switch"); await click("自动加载图片","switch");
    await has(/紫色山峦/);
    passed.push("manual reveal survives auto-load toggle");
    await open("PaneMediaGallery","",360);
    await click("转到第 3 张图片，共 3 张"); await wait(350);
    await click("赤色山谷"); await has(/3 \/ 3/);
    await tab.keyboard.press("ArrowLeft"); await has(/2 \/ 3/);
    await tab.keyboard.press("Escape"); await wait(480);
    if ((await body.ariaSnapshot()).includes("关闭图片")) throw Error("Gallery viewer not dismissed");
    passed.push("overflow, last photo, previous, escape");
    await open("PaneMediaGallery","0");
    await has(/重新加载 · 青色山峰/);
    await Promise.all([photo(1),click("切换到竖图")]); await has(/使用无效图片/);
    if ((await body.ariaSnapshot()).includes("重新加载")) throw Error("Still failed after switching photo");
    passed.push("gallery source recovery");
    await open("PaneMediaGallery","1");
    await click("赤色山谷","img");
    if ((await body.ariaSnapshot()).includes("关闭图片")) throw Error("Disabled gallery viewer opened");
    await click("允许查看大图","switch");
    await click("赤色山谷"); await has(/1 \/ 2/);
    await tab.keyboard.press("Escape");
    passed.push("opt in to viewer");
    await open("PaneMediaGallery","2");
    await click("赤色山谷"); await has(/3 \/ 3/);
    await tab.keyboard.press("ArrowRight"); await has(/1 \/ 3/);
    await click("放大"); await has(/150%/); await wait();
    const center=()=>tab.screenshot({clip:{x:30,y:180,width:378,height:300}});
    const before=await center();
    await tab.keyboard.press("ArrowRight"); await wait();
    await has(/1 \/ 3/); await has(/150%/);
    if (before.equals(await center())) throw Error("Zoomed photo did not pan");
    await click("150%"); await has(/100%/);
    await tab.keyboard.press("ArrowLeft"); await has(/3 \/ 3/);
    await tab.keyboard.press("ArrowLeft"); await has(/2 \/ 3/); await has(/青色山峰/);
    await tab.keyboard.press("Escape"); await wait(480);
    await tab.keyboard.press("Enter"); await has(/3 \/ 3/);
    await tab.keyboard.press("Escape");
    passed.push("shared viewer loops, pans, crosses groups and restores focus");
    await open("PaneResourceImage");
    await has(/照片 1 \/ 3/);
    await click("换一张");
    await has(/照片 2 \/ 3/);
    await wait();
    if ((await body.ariaSnapshot()).includes("重新加载")) throw Error("failed resource");
    passed.push("swapped image");
    await open("PaneImageViewer");
    await click("场景 2");
    await has(/2 \/ 3/);
    await click("放大"); await has(/150%/);
    await tab.keyboard.press("ArrowRight"); await has(/3 \/ 3/); await has(/100%/);
    await tab.keyboard.press("Escape"); await wait(480);
    if ((await body.ariaSnapshot()).includes("关闭图片")) throw Error("Viewer not dismissed");
    passed.push("open, zoom, next, escape");
    await open("PaneVideoPreview","",345);
    await has(/0(?:\.0)? \/ 6s/); await click("播放"); await has(/暂停/);
    await has(/(?:0\.[2-9]|[1-5](?:\.\d)?) \/ 6s/);
    await click("暂停"); await has(/播放/);
    if (await tab.locator("video").count()) throw Error("Surface covers Canvas");
    passed.push("decoded clip with no video element in hit stack");
    await open("PaneVideoPreview","1");
    await has(/重新载入/); await click("切换视频源"); await has(/0(?:\.0)? \/ 6s/);
    passed.push("recovered from incompatible file");
    // Both controls play the same file. Keep handles to the actual off-DOM
    // decoders so a stale time label cannot masquerade as a paused player.
    await tab.addInitScript(()=>{
      const params=new URLSearchParams(location.search);
      if(params.get("component")!=="PaneVideoPreview" || params.get("sample")!=="2") return;
      const create=document.createElement.bind(document);
      window.clips={all:[]};
      document.createElement=(...args)=>{
        const element=create(...args);
        if(element instanceof HTMLVideoElement) clips.all.push(element);
        return element;
      };
    });
    await open("PaneVideoPreview","2",900);
    await tab.waitForFunction(()=>{
      const ready=clips.all.filter(v=>v.readyState>=2);
      if(ready.length!==2) return false;
      clips.a=ready.find(v=>!v.paused);
      clips.b=ready.find(v=>v.paused);
      return clips.a?.muted && clips.b?.muted && clips.b.currentTime===0;
    });
    // A video repaint can produce a synthetic move event at the same position.
    // Keep the pointer inside the first image as its clock advances.
    const picture=await tab.getByRole("img",{name:"自动播放的帧号时钟"}).boundingBox();
    const x=picture.x+picture.width/2, y=picture.y+picture.height/2;
    await tab.mouse.move(x,y);
    const pause=tab.getByRole("button",{name:"暂停",exact:true});
    await pause.waitFor({state:"visible"});
    await wait(3100);
    if (await pause.count() || !await tab.evaluate(()=>!clips.a.paused && clips.b.paused))
      throw Error("Stationary pointer kept video controls open or playback stopped");
    await tab.mouse.move(x+8,y);
    await pause.waitFor({state:"visible"});
    passed.push("idle video controls hide, motion restores them");
    await tab.waitForFunction(()=>clips.a.currentTime>4.5);
    await tab.waitForFunction(()=>!clips.a.paused && clips.a.currentTime>.8 && clips.a.currentTime<1.9);
    await click("播放");
    await tab.waitForFunction(()=>clips.a.paused && !clips.b.paused && clips.b.currentTime>.2);
    const held=await tab.evaluate(()=>clips.a.currentTime);
    await wait(320);
    if(held<.5 || !await tab.evaluate(t=>clips.a.readyState>=2 && Math.abs(clips.a.currentTime-t)<.05,held))
      throw Error("The first clip did not retain its frame");
    await click("显示第二个播放器","switch");
    await tab.waitForFunction(()=>!clips.b.getAttribute("src") && clips.b.paused);
    await click("播放");
    await tab.waitForFunction(t=>!clips.a.paused && clips.a.currentTime>t+.15,held);
    await click("显示第二个播放器","switch");
    await tab.waitForFunction(()=>!clips.a.paused &&
      clips.all.some(v=>v!==clips.a && v!==clips.b && v.readyState>=2 && v.paused));
    // At this height the first frame extends below the fold. Entering the
    // viewport again must resume the existing clip without replacing it.
    await tab.setViewportSize({width:345,height:116});
    await tab.waitForFunction(()=>clips.a.paused);
    await wait(400);
    if (!await tab.evaluate(()=>clips.a.paused && clips.a.readyState>=2))
      throw Error("Clipped preview restarted or lost its frame");
    await tab.setViewportSize({width:900,height:660});
    await tab.waitForFunction(()=>!clips.a.paused);
    if (await tab.locator("video").count()) throw Error("Dual players escaped the Canvas");
    passed.push("muted autoplay, loop, handoff, remount and viewport recovery");
    await open("PaneEmojiPicker","2",375);
    await click("搜索表情","textbox");
    await tab.keyboard.insertText("程序员");
    await has(/男程序员/); await has(/button "女程序员"/); await wait();
    // Counterexample: without choosing a skin tone the same cell yields the default sequence 👩‍💻.
    await click("中等肤色","radio");
    await has(/radio "中等肤色"/); await has(/button "女程序员"/); await wait(200);
    await click("女程序员","button"); await has(/已选 👩🏽‍💻/);
    passed.push("full picker search and real skin-tone sequence");
    if(errors.length || media.size!==4) throw Error(JSON.stringify({errors,media:[...media]}));
    return {passed,media:[...media]};
  } finally {await tab.close()}
}
