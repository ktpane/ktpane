// Run with playwright-cli run-code --filename tests/website-journeys.mjs on a local Pages preview.
async page => {
  const origin = new URL(page.url()).origin;
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local preview required");
  const tab = await page.context().newPage(), passed = [], errors = [];
  tab.setDefaultTimeout(7000);
  tab.on("pageerror",x => errors.push(x.message));
  tab.on("response",r => {if (r.status()>=400) errors.push(r.url()+" "+r.status())});
  await tab.addInitScript(()=>Object.defineProperty(navigator,"clipboard",{value:{
    async writeText(text){ window.copiedText=text; }
  }}));
  const el = selector => tab.locator(selector).first();
  const open = path => tab.goto(origin+path);
  const click = sel => el(sel).click();
  const select = (key, val) => el('[data-kg="'+key+'"]').selectOption(val);
  const check = (message, result) => {
    if(!result) throw Error(message);
    passed.push(message);
  };
  const clip = async () => tab.evaluate(()=>window.copiedText);
  const ready = async () => {
    await el(".viewer").scrollIntoViewIfNeeded();
    await tab.waitForFunction(()=>document.querySelector(".viewer iframe")?.contentWindow?.ktpanePreviewWidth > 0);
  };
  try {
    await tab.setViewportSize({width:1380,height:940});
    await open("/");
    const paths = await tab.locator(".topbar nav a").evaluateAll(links=>links.map(a=>a.pathname));
    check("8 sections",paths.join("")==="/docs//components//layouts//blocks//charts//themes//templates//sdk/");
    for(const url of paths) {
      await click('.topbar nav a[href="'+url+'"]');
      await tab.waitForURL(origin + url); await el("h1").waitFor({state:"visible"});
      check(url, new URL(tab.url()).pathname===url&&await el("h1").isVisible());
    }
    await click(".search-launch"); await el("#query").fill("PaneDataTable"); await el("#query").press("Enter");
    await tab.waitForURL("**/components/data-table/");
    check("search",await el("h1").textContent().then(x=>x.includes("PaneDataTable")));
    await open("/docs/component-map/");
    const mapRows = tab.locator(".component-map li:visible");
    // Count external references separately from KtPane's own component catalog.
    check("PanelUI Web, PanelUI Charts and shadcn/ui references", await mapRows.count() === 72 + 21 + 66);
    check("distinct KtPane targets", new Set(await mapRows.locator("code").allTextContents()).size === 126);
    await el(".component-map select").selectOption("shadcn/ui");
    check("shadcn/ui", await mapRows.count() === 66);
    await el(".component-map input").fill("Dropdown Menu");
    await tab.reload();
    check("reference filter URL", await mapRows.count() === 1);
    await mapRows.first().locator("a").click();
    check("reference to Kotlin", new URL(tab.url()).pathname==="/components/menu/");
    await open("/components/?q=Native%20Select");
    await click('[data-component="PaneNativeSelect"] .run-card');
    await tab.waitForFunction(()=>document.querySelector("#quick-demo iframe")?.contentWindow?.ktpaneReady);
    check("component quick demo", await el("#quick-demo").isVisible());
    await tab.keyboard.press("Escape");
    await open("/templates/"); await select("template","editor");
    await el('[data-kg="project"]').fill("journal");
    await el('[data-kg="id"]').fill("dev.ktpane.journal");
    await click('[data-kg="create"] [data-copy]');
    check("editor command",(await clip()).includes("ktpane new journal --template editor --id dev.ktpane.journal"));
    await el('[data-kg="project"]').fill("../broken");
    check("rejected path",await el('[data-kg="create"] [data-copy]').isDisabled());
    await open("/sdk/permissions/"); await select("starter","editor"); await select("grant","documents");
    check("preset", (await el('[data-kg="grants"] [role=status]').textContent()).includes("已授予"));
    await select("grant","clipboard");
    check("grant diff", (await el('[data-kg="grants"] [role=status]').textContent()).includes("新增"));
    await open("/sdk/shortcuts/"); await select("mod","ctrl");
    await el('[data-kg="target"]').press("Control+Shift+Enter");
    check("shortcut", (await el('[data-kg="keys"] output').textContent()).includes("触发 1 次"));
    await open("/docs/input/"); await click('[data-kg="load"]');
    await tab.waitForFunction(()=>document.querySelector("iframe")?.contentWindow?.ktpaneReady);
    check("IME reference",await el("textarea").isVisible());
    await open("/layouts/workspace/"); await ready();
    const first = tab.frames().find(f=>f.url().includes("embed=1"));
    for(const width of [679,680,919,920,1120]) {
      await click('[data-width="'+width+'"]');
      await tab.waitForFunction(w=>document.querySelector(".viewer iframe").contentWindow.ktpanePreviewWidth===w,width);
      await tab.waitForTimeout(180);
      const text = await first.locator("body").ariaSnapshot();
      check("width "+width,text.includes("调整导航栏宽度")===(width>=920)&&text.includes("调整详情栏宽度")===(width>=680));
    }
    await el(".measure select").selectOption(".5"); await click("[data-share]");
    const shared=await clip();
    await tab.goto(shared); await ready();
    check("layout URL",await el(".measure select").inputValue()===".5"&&await el(".lab-controls input").inputValue()==="1120");
    await open("/blocks/editor-preview/"); await ready();
    await click(".bundle [data-copy]");
    const code=await clip();
    check("standalone source",code.includes("fun App()")&&code.includes("fun EditorPreview()")&&code.includes("PaneTheme { EditorPreview() }"));
    const editor=el(".viewer iframe");
    await editor.evaluate(el=>el.contentWindow.editorMarker="mounted");
    for(let i=0;i<10;i++){
      await click("[data-view=code]");
      if(!i)check("view code",await el(".source").isVisible());
      // Let the hidden iframe report a zero-size root before showing it again.
      await tab.waitForTimeout(100);
      await click("[data-view=preview]"); await ready();
      await tab.waitForFunction(()=>{
        const f=document.querySelector(".viewer iframe"),w=f?.contentWindow;
        const canvas=w?.document.querySelector("compose-component")?.firstElementChild?.shadowRoot?.querySelector("canvas");
        return w?.editorMarker==="mounted" && w.ktpanePreviewWidth>0 && canvas &&
          Math.abs(canvas.width-f.clientWidth*w.devicePixelRatio)<=1 &&
          Math.abs(canvas.height-f.clientHeight*w.devicePixelRatio)<=1;
      });
    }
    passed.push("editor survives ten code / preview switches");
    await open("/themes/builder/"); await ready();
    const frame = tab.frames().find(f=>f.url().includes("embed=1"));
    await frame.evaluate(()=>window.localMarker="mounted");
    await click('[data-appearance="dark"]');
    await el('[name="density"]').selectOption("1");
    await el('[data-role="accent"]').fill("#225599");
    await click(".theme-code [data-copy-code]");
    const theme = await clip();
    check("theme export",theme.includes("Color(0xFF225599)")&&theme.includes("CompactPaneMetrics.copy")&&theme.includes("fun AppTheme("));
    check("retained composition",await frame.evaluate(()=>window.localMarker==="mounted"));
    await click("[data-share]"); await tab.goto(await clip());
    check("theme URL",await el('[data-role="accent"]').inputValue()==="#225599");
    await tab.setViewportSize({width:375,height:730});
    await click("#hamburger"); check("menu opens",await el(".mobile-nav").isVisible());
    await tab.keyboard.press("Escape"); check("menu returns",await tab.evaluate(()=>document.activeElement.id==="hamburger"&&document.querySelector(".mobile-nav").hidden));
    await open("/components/");
    check("compact category picker", await el("#category-select").isVisible() && !await el(".chips").isVisible());
    await el("#category-select").selectOption("列表编辑");
    await tab.reload();
    check("category URL", await tab.locator(".catalog-card:visible").count() === 3);
    await el("#filter").fill("Sortable");
    check("combined filters", await tab.locator(".catalog-card:visible").count() === 1);
    await tab.setViewportSize({width:1390,height:900});
    check("responsive filters", await el(".chips [aria-pressed=true]").innerText()==="列表编辑");
    if (errors.length) throw Error(errors.join(","));
    return passed;
  } catch(e) { throw Error([tab.url(), e.message, JSON.stringify(errors),JSON.stringify(passed)].join(" ")); }
  finally {await tab.close()}
}
