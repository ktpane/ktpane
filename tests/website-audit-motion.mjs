// Start from /blocks/ on a local preview. Capture reported content heights on animation frames.
// A fade alone would leave the surrounding documentation jumping at the end of a transition.
async page => {
  const {origin} = new URL(page.url());
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local site only");
  const tab = await page.context().newPage(), frames = {}, errors = [];
  tab.setDefaultTimeout(10000);
  tab.on("pageerror", e => errors.push(e.message.slice(0,170)));
  try {
    await tab.setViewportSize({width:350,height:568});
    for (const reduced of [false,true]) {
      await tab.emulateMedia({reducedMotion:reduced?"reduce":"no-preference"});
      for (const [name,label] of Object.entries({
        PaneCard:"查看路线",PaneAccordion:"通知",PaneCollapsible:"高级选项",
        PaneBubble:"阅读全文",PaneTimeline:/文章发布/
      })) {
        await tab.mouse.move(1,1);
        await tab.goto(origin+"/showcase/?embed=1&component="+name);
        await tab.waitForFunction(()=>window.ktpaneReady && window.ktpanePreviewHeight>0);
        await tab.waitForTimeout(300);
        const b = await tab.getByRole("button",{name:label}).first().boundingBox();
        if (!b) throw Error(name+" has no visible trigger");
        await tab.evaluate(()=>{
          window.heightFrames = [];
          function tick() {
            if (window.ktpanePreviewHeight!==window.heightFrames.at(-1))
              window.heightFrames.push(window.ktpanePreviewHeight);
            window.nextSample = requestAnimationFrame(tick);
          }
          tick();
        });
        await tab.mouse.click(b.x+b.width/2,b.y+b.height/2,{delay:60});
        await tab.waitForTimeout(480);
        const heights = await tab.evaluate(()=>{
          cancelAnimationFrame(window.nextSample);
          return window.heightFrames;
        });
        const row = frames[name] ||= {};
        row[reduced?"reduced":"normal"] = heights;
        if (heights.length<2 || (reduced ? heights.length!==2 : heights.length<3)) errors.push([name,reduced,heights]);
        if (reduced && (heights[0]!==row.normal[0] || heights.at(-1)!==row.normal.at(-1))) errors.push([name,"size mismatch",row]);
      }
    }
    if(errors.length)throw Error(JSON.stringify({errors,frames}));
    return frames;
  } finally {await tab.close();}
}
