// On a local docs page run playwright-cli run-code --filename tests/website-resize.mjs.
// Browser compositing is the observable result. Sampling only the semantics tree,
// canvas size or the final resting image cannot catch a cleared WebGL buffer.
async page => {
  const {origin} = new URL(page.url());
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local site only");
  const tab = await page.context().newPage();
  const cdp = await tab.context().newCDPSession(tab);
  const results = [], errors = [];
  let frames = [];
  cdp.on("Page.screencastFrame", ({data,sessionId}) => {
    frames.push(data);
    cdp.send("Page.screencastFrameAck",{sessionId}).catch(()=>{});
  });
  tab.on("pageerror", e=>errors.push(e.message));
  try {
    await tab.setViewportSize({width:1300,height:1000});
    for (const reducedMotion of ["no-preference","reduce"]) {
      await tab.emulateMedia({reducedMotion});
      await tab.goto(origin+"/components/plot/");
      const frame=tab.locator(".viewer iframe").first();
      await tab.waitForFunction(()=>document.querySelector(".viewer iframe")?.contentWindow.ktpaneReady);
      await tab.waitForTimeout(350);
      await frame.evaluate(el=>window.scrollBy(0,el.getBoundingClientRect().top-170));
      await tab.waitForTimeout(240);
      for (const label of ["数据表","收起表格","数据表","收起表格"]) {
        const target=frame.contentFrame().getByRole("button",{name:label,exact:true}).first();
        const b=await target.boundingBox(), box=await frame.boundingBox();
        const x=b.x+b.width/2, y=b.y+b.height/2;
        await tab.mouse.move(x,y);
        await tab.waitForTimeout(80);
        frames=[];
        await cdp.send("Page.startScreencast",{format:"png",everyNthFrame:1});
        await tab.waitForTimeout(80);
        await tab.mouse.click(x,y,{delay:50});
        await tab.waitForTimeout(500);
        await cdp.send("Page.stopScreencast");
        const final=await frame.evaluate(el=>{
          const w=el.contentWindow;
          const canvas=el.contentDocument.querySelector("compose-component").firstElementChild.shadowRoot.querySelector("canvas");
          return {h:el.clientHeight, natural:w.ktpanePreviewHeight,
            pixelHeight:canvas.height,expected:Math.round(w.innerHeight*w.devicePixelRatio)};
        });
        if (Math.abs(final.expected-final.pixelHeight)>1 || final.h<final.natural ||
            (label==="数据表" ? final.h<=box.height : final.h>=box.height))
          throw Error("Stale or clipped preview "+JSON.stringify(final));
        const blank=await tab.evaluate(async ({frames,box})=>{
          const canvas=document.createElement("canvas");
          canvas.width=Math.floor(box.width)-26;
          canvas.height=158; // fixed heading, controls and plot; exclude the host's resize grip
          const ctx=canvas.getContext("2d",{willReadFrequently:true});
          let empty=0;
          for (const data of frames) {
            const image=new Image();
            image.src="data:image/png;base64,"+data;
            await image.decode();
            const scale=innerWidth/image.naturalWidth;
            ctx.drawImage(image,-Math.round(box.x)-10,-Math.round(box.y)-8,innerWidth,image.naturalHeight*scale);
            const pixels=ctx.getImageData(0,0,canvas.width,canvas.height).data;
            let ink=0;
            for (let i=0;i<pixels.length;i+=4)
              if (Math.min(pixels[i],pixels[i+1],pixels[i+2])<185) ink++;
            if (ink<10) empty++;
          }
          return empty;
        },{frames,box});
        const result={reducedMotion,label,before:box.height,after:final.h,frames:frames.length,blank};
        results.push(result);
        if (blank || frames.length < (reducedMotion==="reduce" ? 2 : 5)) errors.push(result);
      }
    }
    if(errors.length) throw Error(JSON.stringify(errors));
    return results;
  } finally {await cdp.detach();await tab.close();}
}
