// playwright-cli open http://127.0.0.1:60605/components/?batch=0
// playwright-cli run-code --filename tests/website-previews.mjs
// Optional batch parameter selects 32 previews. Omit for a complete sweep.
async page => {
  const base = new URL(page.url());
  if (!/^http:\/\/(127\.0\.0\.1|localhost):\d+$/.test(base.origin)) throw Error("Local site only");
  const index = await (await page.request.get(base.origin + "/assets/search.json")).json();
  const rows = index.filter(r => r.url.startsWith("/components/") && !r.url.includes("#") && r.url !== "/components/");
  const tasks = [];
  const catalog = await page.evaluate(async rows => {
    const results = {};
    for (const {url,name} of rows) {
      const text = await (await fetch(url)).text();
      const doc = new DOMParser().parseFromString(text, "text/html");
      const {source,version} = doc.documentElement.dataset;
      for (const viewer of doc.querySelectorAll(".viewer")) {
        const {component,sample,digest} = viewer.dataset;
        if (name!==component || !digest || !source || !version || version!==viewer.dataset.version)
          throw Error("Incomplete identity at "+url);
        results[name+"/"+sample]={component,sample,digest,source,version};
      }
    }
    return results;
  }, rows);
  for (const row of rows) {
    const count = index.filter(x => x.url.startsWith(row.url + "#example-")).length;
    if (count < 2) throw Error(row.name+" needs more examples");
    for (const sample of ["", "usage", ...Array.from({length:count},(_,i)=>String(i))]) {
      tasks.push({component:row.name,sample});
    }
  }
  if (!tasks.length) throw Error("No previews");
  const errors = [], selected = base.searchParams.get("batch");
  const cases = selected === null ? tasks : tasks.slice(Number(selected)*32,Number(selected)*32+32);
  if (!cases.length) throw Error("Empty batch");
  let executed=0;
  const check = async (lane) => {
    const tab = await page.context().newPage();
    tab.setDefaultTimeout(11000);
    tab.on("pageerror",e => errors.push([tab.url(),e.message.slice(0,140)]));
    try {
      for (let i=lane; i<cases.length; i+=2) {
        const record = cases[i];
        try {
          await tab.setViewportSize({width:1010,height:680});
          const query = new URLSearchParams({embed:"1",...record,theme:"light"});
          await tab.goto(base.origin+"/showcase/?"+query);
          await tab.waitForFunction(()=>window.ktpaneReady && window.ktpanePreviewWidth > 0);
          const expected = catalog[record.component+"/"+record.sample];
          const actual = await tab.evaluate(() => window.ktpanePreview);
          if(!expected || !actual || Object.keys(expected).some(k=>expected[k]!==actual[k]))
            throw Error("Executed preview differs from documented Kotlin");
          for (const width of [1010,334]) {
            if(width===334){
              await tab.setViewportSize({width,height:690});
              await tab.evaluate(()=>window.ktpanePreviewTheme("dark","88dddd","",""));
              await tab.waitForFunction(()=>window.ktpanePreviewWidth < 334);
            }
            await tab.evaluate(()=>new Promise(done=>requestAnimationFrame(()=>requestAnimationFrame(()=>requestAnimationFrame(()=>done(true))))));
            const tree = await tab.locator("body").ariaSnapshot();
            if (!await tab.evaluate(() => Number.isFinite(window.ktpanePreviewHeight) && window.ktpanePreviewHeight > 0)) {
              throw Error("Missing intrinsic content height at " + width + "px");
            }
            if (!tree || tree.includes("点击组件，体验交互") || !await tab.locator("canvas").first().isVisible()) {
              throw Error("Missing standalone example at " + width + "px");
            }
            executed++;
          }
        } catch(e){ errors.push([record,e.message.slice(0,165)]); }
      }
    } finally { await tab.close(); }
  };
  await Promise.all([0,1].map(check));
  if(errors.length)throw Error(JSON.stringify({executed, errors}));
  return {components:rows.length, total:tasks.length, batch:selected, checked:executed};
}
