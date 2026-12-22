// Open any local route. Verify the actual sprite crop and the connection to interactive demos.
async page => {
  const {origin} = new URL(page.url());
  if (!/^http:\/\/(127\.0\.0\.1|localhost):\d+$/.test(origin)) throw Error("Local preview required");
  const context=await page.context().browser().newContext({viewport:{width:1320,height:900},reducedMotion:"reduce"});
  const tab=await context.newPage(), errors=[], opened=[];
  tab.setDefaultTimeout(12000);
  tab.on("pageerror",e=>errors.push(e.message));
  tab.on("response",r=>{if(r.status()>=400)errors.push([r.status(),r.url()]);});
  const records=(await (await tab.request.get(origin+"/assets/search.json")).json())
    .filter(row=>/^\/components\/[^/]+\/$/.test(row.url));
  const check=async (index,tone,dark) => {
    const btn=tab.locator(".compose-card").nth(index);
    await btn.evaluate(button=>button.scrollIntoView({block:"center",behavior:"instant"}));
    const src="/assets/previews/"+tone+"-"+Math.floor(index/6)+".webp";
    await tab.waitForFunction(({index,src})=>{
      const img=document.querySelectorAll(".compose-card img")[index];
      return img.getAttribute("src")===src && img.complete && img.naturalWidth>0;
    },{index,src});
    const error=await btn.evaluate((b,{dark,row,item})=>{
      const img=b.querySelector("img"), card=b.closest(".catalog-card");
      const a=b.getBoundingClientRect(), r=img.getBoundingClientRect(), box=b.parentElement.getBoundingClientRect();
      const near=(x,y)=>Math.abs(x-y)<.75;
      if(card.dataset.component!==item.name || card.querySelector("a").pathname!==item.url ||
         img.naturalWidth!==1280 || img.naturalHeight!==2304 ||
         !near(a.width*2,r.width) || !near(a.height*6,r.height) || !near(a.width*.6,a.height) ||
         !near(a.top-r.top,row*a.height) || !near(a.left-r.left,dark?a.width:0) ||
         a.left<box.left-1 || a.right>box.right+1 || a.bottom>box.bottom+1 ||
         document.documentElement.scrollWidth>innerWidth+1) return [item.name,a.toJSON(),r.toJSON(),box.toJSON()];
    },{dark,row:index%6,item:records[index]});
    if(error)errors.push(error);
  };
  try {
    await tab.goto(origin+"/components/");
    if(records.length!==169 || await tab.locator(".compose-card").count()!==records.length) throw Error("Catalog inventory");
    const initial=await tab.locator(".compose-card img[src]").count();
    if(initial===records.length || await tab.locator("iframe").count()) throw Error("Eager catalog");
    // The center column lands on a fractional pixel at this viewport. A CSS
    // crop can be geometrically correct and still bleed a dark vertical line.
    const textCard=tab.locator('[data-component="PaneText"] .compose-card');
    await check(1,"jade",false);
    const png=await textCard.screenshot({scale:"css"});
    const edge=await tab.evaluate(async bytes=>{
      const bitmap=await createImageBitmap(new Blob([new Uint8Array(bytes)],{type:"image/png"}));
      const canvas=document.createElement("canvas");
      canvas.width=bitmap.width;canvas.height=bitmap.height;
      const ctx=canvas.getContext("2d");
      ctx.drawImage(bitmap,0,0);
      const strip=ctx.getImageData(canvas.width-3,8,3,canvas.height-16).data;
      return strip.reduce((n,c,i)=>n+(i%4===0 && c<220?1:0),0);
    },Array.from(png));
    if(edge)throw Error("Adjacent theme leaking into right edge: "+edge);
    for(let i=0;i<records.length;i++)await check(i,"jade",false);
    await tab.setViewportSize({width:375,height:667});
    await tab.locator("[data-mode-switch]").click();
    await tab.locator('button[data-tone="blue"]').click();
    for(let i=records.length-1;i>=0;i--)await check(i,"blue",true);
    for(const name of ["PaneAvatarGroup","PaneChip","PaneRadioGroup","PaneDrawer","PaneCanvas","PanePlanet","PaneThinkingOrbs","PaneDeferredContent","PaneMediaGallery"]){
      if(name==="PaneDrawer")await tab.setViewportSize({width:1280,height:720});
      const row=records.find(x=>x.name===name);
      const btn=tab.locator('[data-component="'+name+'"] .compose-card').first();
      await btn.click();
      await tab.waitForFunction(({name,url})=>{
        const demo=document.querySelector("#quick-demo[open]");
        const frame=demo?.querySelector("iframe");
        return frame?.contentWindow.ktpaneReady && demo.querySelector(".pending").hidden &&
          new URL(frame.src).searchParams.get("component")===name && demo.querySelector("#demo-link").pathname===url;
      },row);
      await tab.locator("#quick-demo [data-close]").click();
      await tab.waitForFunction(()=>!document.querySelector("#quick-demo iframe"));
      opened.push(name);
    }
    if(errors.length)throw Error(JSON.stringify(errors.slice(0,3)));
    return {cards:records.length,initial,checked:records.length*2,opened};
  } finally {await context.close();}
}
