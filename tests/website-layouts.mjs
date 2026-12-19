// Open the local site first. Add ?screenshots to retain a sample of each width.
async page => {
 const origin=new URL(page.url()).origin, tab=await page.context().newPage(), log={ok:0,errors:[],bad:[],over:[],css:[]};
 if (!/^http:\/\/(127\.0\.0\.1|localhost):\d+$/.test(origin)) throw Error("Local site only");
 tab.setDefaultTimeout(12000);
 tab.on("pageerror",e=>log.errors.push([new URL(tab.url()).pathname,e.message.slice(0,155)]));
 tab.on("response",r=>{if(r.status()>=400)log.bad.push([r.status(),r.url()])});
 try {
 const urls=await (await tab.request.get(origin+"/assets/search.json")).json();
 const links=[...new Set(["/", "/components/", ...urls.map(n=>n.url.split("#")[0])])];
 const shots=["/","/layouts/workspace/","/components/","/components/menu/","/components/emoji-picker/","/themes/builder/","/blocks/","/blocks/dashboard/","/charts/bar/","/templates/","/docs/","/sdk/","/docs/component-map/","/components/lane-board/","/charts/plot/"];
 for(const width of [1440,375,920]) {
 await tab.setViewportSize({width,height:880});
 for(const url of (width===920?shots:links)){
  if (width===1440 && url.startsWith('/components/') && !shots.includes(url))continue;
  await tab.goto(origin+url,{waitUntil:'domcontentloaded'});
  const facts=await tab.evaluate(()=>[document.documentElement.scrollWidth-innerWidth,document.querySelectorAll(".topbar nav a").length,[...document.querySelectorAll("nav,.vbar,.body-copy,.theme-grid,.topbar,.kg-switch")].filter(n=>n.clientWidth&&n.scrollWidth>n.clientWidth+3).map(n=>n.className)]);
  if(facts[0]>0) log.over.push([width,url,facts[0]]);
  if(facts[1]!==8) throw Error(url+' nav');
  if(facts[2].length)log.css.push([width,url,facts[2]]);
  const rail = await tab.evaluate(() => {
    const aside = document.querySelector(".docs-layout > .side");
    if (!aside) return;
    const rect = aside.getBoundingClientRect();
    if (innerWidth <= 850) return rect.width ? "Visible mobile sidebar" : null;
    const header = document.querySelector("header.top").getBoundingClientRect();
    const footer = document.querySelector("footer").getBoundingClientRect();
    const scroll = aside.querySelector(".side-scroll");
    if (Math.abs(rect.top - header.bottom) > 1 || Math.abs(rect.bottom - footer.top) > 1 ||
        getComputedStyle(aside).borderRightWidth === "0px" ||
        !scroll || getComputedStyle(scroll).position !== "sticky" || scroll.clientHeight > innerHeight - header.height + 1)
      return [rect.top, header.bottom, rect.bottom, footer.top, scroll?.clientHeight];
  });
  if(rail)log.css.push([width,url,rail]);
  if(shots.includes(url) && page.url().includes('screenshots')){
   if(await tab.locator('.viewer').count() && !["/"].includes(url))
    await tab.waitForFunction(()=>document.querySelector('iframe')?.contentWindow?.ktpaneReady,null,{timeout:3600}).catch(()=>{});
   await tab.waitForTimeout(150);
   await tab.screenshot({path:'output/playwright/review-'+width+url.replaceAll('/','-')+'.png'});
  }
  log.ok++;
 }
 }
 if (log.errors.length || log.bad.length || log.over.length || log.css.length) throw Error(JSON.stringify(log));
 return log;
 } finally {await tab.close()}
}
