// Run on any local website route with Playwright. Only the SC font is intercepted.
async page => {
  const {origin} = new URL(page.url());
  if (!/^http:\/\/(127\.0\.0\.1|localhost):\d+$/.test(origin)) throw Error("Local site only");
  const url = origin + "/showcase/?component=PaneCard&theme=light&padding=8&embed=1&still=1";
  const font = origin + "/showcase/composeResources/webapp.generated.resources/files/noto-sc.woff2";
  const context = await page.context().browser().newContext({
    viewport:{width:320,height:192}, deviceScaleFactor:2, reducedMotion:"reduce"
  });
  const results = [], errors = [];
  let baseline;
  try {
    for (const mode of ["normal", "slow", "503", "truncated", "timeout"]) {
      const tab = await context.newPage();
      tab.setDefaultTimeout(20000);
      tab.on("pageerror", error => errors.push(error.message));
      let requests = 0, early = false;
      await tab.route(font, async route => {
        const first = ++requests === 1;
        if (first && mode === "503") return route.fulfill({status:503, body:"unavailable"});
        if (first && mode === "truncated") return route.fulfill({status:200, body:"wOF2"});
        if (first && mode === "timeout") return; // Keep pending until the app aborts.
        const response = await route.fetch();
        if (first && mode === "slow") {
          await tab.waitForTimeout(3600);
          early = await tab.evaluate(() => Boolean(window.ktpaneReady));
        }
        await route.fulfill({response, headers:{...response.headers(), "cache-control":"no-store"}});
      });
      await tab.goto(url,{waitUntil:"commit"});
      const retry = !["normal", "slow"].includes(mode);
      if (retry) {
        const button = tab.getByRole("button",{name:"重新加载"});
        await button.waitFor();
        if (requests !== 1 || await tab.evaluate(() => Boolean(window.ktpaneReady))) {
          throw Error(mode + " unexpectedly ready or retried without a click");
        }
        await button.click();
      }
      await tab.waitForFunction(() => window.ktpaneReady && window.ktpanePreview?.component === "PaneCard");
      await tab.evaluate(() => new Promise(done => requestAnimationFrame(() => requestAnimationFrame(() => done(true)))));
      // Compare the rendered title and button. A fallback can still expose
      // the right Chinese text in the accessibility tree while drawing boxes.
      const title = await tab.screenshot({clip:{x:15,y:23,width:122,height:88}});
      if (!baseline) baseline = title;
      if (early || requests !== (retry ? 2 : 1) || !baseline.equals(title)) {
        throw Error(JSON.stringify({mode,early,requests,equal:baseline.equals(title)}));
      }
      results.push({mode,requests,retry});
      await tab.close();
    }
    // In a documentation page the parent removes a failed frame, so the
    // user must also be able to retry from the surviving viewer control.
    const docs = await context.newPage();
    docs.setDefaultTimeout(20000);
    docs.on("pageerror", error => errors.push(error.message));
    let denied = false;
    await docs.route(font, async route => {
      const params = new URL(route.request().frame().url()).searchParams;
      if (params.get("component") === "PaneCard" && !params.get("sample") && !denied) {
        denied = true;
        return route.fulfill({status:503, body:"unavailable"});
      }
      return route.continue();
    });
    await docs.goto(origin+"/components/card/");
    const viewer = docs.locator('.viewer[data-component="PaneCard"][data-sample=""]').first();
    await viewer.scrollIntoViewIfNeeded();
    await viewer.locator(".pending").filter({hasText:"加载失败"}).getByRole("button").click();
    await viewer.locator(".pending").waitFor({state:"hidden"});
    const recovered = await viewer.locator("iframe").evaluate(f =>
      f.contentWindow.ktpaneReady && f.contentWindow.ktpanePreview?.component === "PaneCard");
    if (!denied || !recovered) throw Error("Embedded retry was not exercised");
    results.push({mode:"embedded",denied,recovered});
    if (errors.length) throw Error(JSON.stringify(errors));
    return results;
  } finally { await context.close(); }
}
