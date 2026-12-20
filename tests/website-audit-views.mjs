// Open /blocks/?phase=before or /blocks/?phase=after, then playwright-cli run-code --filename.
// Optional ?names=PaneButton,PaneCard reruns a subset. Each width uses the same mounted Wasm tree.
async page => {
  const base = new URL(page.url());
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(base.origin)) throw Error("Local site only");
  const phase = base.searchParams.get("phase")==="before" ? "before" : "after";
  const filter = base.searchParams.get("names")?.split(",");
  const entries = await (await page.request.get(base.origin + "/assets/search.json")).json();
  const catalog = entries.filter(e=> /^\/components\/[^/]+\/$/.test(e.url));
  if (catalog.length !== 162 || new Set(catalog.map(e=>e.name)).size !== catalog.length) throw Error("Check component inventory");
  const list = filter ? catalog.filter(e=>filter.includes(e.name)) : catalog;
  if (filter && list.length!==filter.length) throw Error("Unknown component");
  const results = {}, errors = [];
  async function lane(offset) {
    const tab = await page.context().newPage();
    let id;
    tab.setDefaultTimeout(15000);
    tab.on("pageerror",e=>errors.push([id,e.message.slice(0,175)]));
    tab.on("response",r=>{ if(r.status()>=400) errors.push([id,r.status(),r.url()]); });
    try {
      for (let i=offset;i<list.length;i+=2) {
        id = list[i].name;
        const item = results[id] = {};
        try {
          await tab.setViewportSize({width:320,height:568});
          await tab.emulateMedia({reducedMotion:"no-preference"});
          await tab.goto(base.origin+"/showcase/?embed=1&theme=light&component="+id);
          await tab.waitForFunction(()=>window.ktpaneReady && window.ktpanePreviewHeight>0);
          for(const [width,height] of [[320,568],[768,480],[1280,800]]) {
            if(width!==320){
              await tab.setViewportSize({width,height});
              await tab.emulateMedia({reducedMotion:width===768?"reduce":"no-preference"});
              await tab.evaluate(dark=>window.ktpanePreviewTheme(dark?"dark":"light","","",""),width===768);
            }
            await tab.waitForFunction(w=>window.innerWidth===w && window.ktpanePreviewWidth>0 &&
              window.ktpanePreviewWidth <= w-35 && window.ktpanePreviewWidth>=Math.min(559,w-37),width);
            // Allow Chromium's compositor to finish the first full canvas after a resize.
            await tab.waitForTimeout(550);
            await tab.evaluate(()=>new Promise(done=>requestAnimationFrame(()=>requestAnimationFrame(()=>done(true)))));
            const natural = await tab.evaluate(()=>window.ktpanePreviewHeight);
            if(!(natural>0 && natural<5000)) throw Error("Unexpected intrinsic height " + natural);
            if(natural>height) {
              await tab.screenshot({path:"output/playwright/audit/"+phase+"/"+id+"-"+width+"-short.png"});
              await tab.setViewportSize({width,height:natural+12});
              await tab.waitForTimeout(130);
            }
            const facts = await tab.evaluate(()=> {
              const shadow = document.querySelector("compose-component")?.firstElementChild?.shadowRoot;
              const controls = [...(shadow ?? document).querySelectorAll('button,[role],input,select')];
              const outside = controls.filter(el=>{
                const r=el.getBoundingClientRect();
                return r.width>0 && r.height>0 && (r.left < -1 || r.right>innerWidth+1 || r.top< -1 || r.bottom>innerHeight+1);
              }).map(el=>el.getAttribute("aria-label") || el.textContent.slice(0,45));
              return {width:window.ktpanePreviewWidth,natural:window.ktpanePreviewHeight,
                overflow:Math.max(0,document.documentElement.scrollWidth-innerWidth),outside};
            });
            const tree=await tab.locator("body").ariaSnapshot();
            if(!tree || tree.includes("点击组件，体验交互") || !await tab.locator("canvas").first().isVisible())
              throw Error("Missing preview "+width);
            const viewportHeight=tab.viewportSize().height;
            const h=Math.min(viewportHeight,Math.max(115,Math.ceil(facts.natural+20)));
            const y=Math.max(0,Math.floor((viewportHeight-h)/2));
            const bytes=await tab.screenshot({path:"output/playwright/audit/"+phase+"/"+id+"-"+width+".png",
              clip:{x:0,y,width,height:h}});
            item[width]={...facts,bytes:bytes.length,tree};
            if(facts.overflow>1 || facts.natural>Math.max(height,natural+12)+1) errors.push([id,width,"overflow"]);
          }
        } catch(err) { errors.push([id,err.message.slice(0,205)]); }
      }
    } finally { await tab.close(); }
  }
  await Promise.all([lane(0),lane(1)]);
  return {phase,results,errors};
}
