// Exercise the first live canvas on every component detail page, keeping one iframe across resizes.
// Start at /blocks/ on a local preview. Use ?names=PaneFrame,PaneTable to repeat individual cases.
async page => {
  const base = new URL(page.url());
  if (!/^http:\/\/(127\.0\.0\.1|localhost):\d+$/.test(base.origin)) throw Error("Local site only");
  const catalog = await (await page.request.get(base.origin+"/assets/search.json")).json();
  const selected = base.searchParams.get("names")?.split(",");
  const pages = catalog.filter(e => /^\/components\/[^/]+\/$/.test(e.url) && (!selected || selected.includes(e.name)));
  if (pages.length!==(selected?.length??159)) throw Error("Unexpected component inventory");
  const tab = await page.context().newPage(), results = {}, errors = [];
  let current;
  tab.setDefaultTimeout(18000);
  tab.on("pageerror", e=>errors.push([current,e.message.slice(0,125)]));
  tab.on("response", r=>{if(r.status()>=400)errors.push([current,r.status(),r.url()]);});
  try {
    for(const {name,url} of pages) {
      current = name;
      const sizes=results[name]={};
      try {
        const screens = [[1366,768],[375,640],[900,440]];
        await tab.setViewportSize({width:1366,height:768});
        await tab.goto(base.origin+url,{waitUntil:"domcontentloaded"});
        const view=tab.locator(".viewer").first();
        await view.scrollIntoViewIfNeeded();
        await tab.waitForFunction(name=>{
          const v=document.querySelector(".viewer"), win=v?.querySelector("iframe")?.contentWindow;
          if (v?.dataset.component!==name || !win?.ktpaneReady || !v.querySelector(".pending").hidden) return false;
          win.auditName=name;
          return true;
        },name);
        for (const [width,height] of screens) {
          if(width!==1366) await tab.setViewportSize({width,height});
          await tab.waitForFunction(()=>{
            const f=document.querySelector(".viewer iframe");
            const h=f.contentWindow.ktpanePreviewHeight;
            return h>0 && f.clientWidth===f.contentWindow.innerWidth && f.clientHeight>=h && f.clientHeight===f.contentWindow.innerHeight;
          });
          await tab.waitForTimeout(160);
          const state=await view.evaluate((v,name)=>{
            const f=v.querySelector("iframe"), win=f.contentWindow;
            const rect=sel=>document.querySelector(sel).getBoundingClientRect();
            const toolbar=v.querySelector(".vbar");
            const issues=[];
            if (win.auditName!==name) issues.push("restarted");
            if (f.clientHeight+1<win.ktpanePreviewHeight) issues.push("content clipped");
            if (f.clientWidth<260 || f.clientWidth>v.clientWidth+1) issues.push("invalid width");
            if (document.documentElement.scrollWidth>innerWidth || toolbar.scrollWidth>toolbar.clientWidth+2) issues.push("overflow");
            if (innerWidth>850 && Math.abs(rect(".side").bottom-rect("footer").top)>1) issues.push("short border");
            if (!v.querySelector(".pending").hidden) issues.push("loading");
            return {w:f.clientWidth,h:f.clientHeight,content:win.ktpanePreviewHeight,issues};
          },name);
          sizes[width]=[state.w,state.h,state.content];
          if (state.issues.length) errors.push([name,width,state]);
        }
      } catch(e) {errors.push([name,e.message.slice(0,145)]);}
    }
    return {results,errors};
  } finally { await tab.close(); }
}
