// Run on a local website with playwright-cli run-code --filename tests/catalog-preview.mjs.
// Stub the clipboard in a disposable tab. Check identities after the Kotlin branch executes.
async page => {
  const {origin} = new URL(page.url());
  if (!/^http:\/\/(127\.0\.0\.1|localhost):\d+$/.test(origin)) throw Error("Local site only");
  const tab = await page.context().newPage();
  tab.setDefaultTimeout(14000);
  const errors = [];
  tab.on("pageerror", error => errors.push(error.message));
  try {
    await tab.addInitScript(() => {
      Object.defineProperty(navigator, "clipboard", {
        value: { async writeText(text) { window.copied = text; } }
      });
    });
    await tab.goto(origin + "/components/carousel/");
    await tab.waitForFunction(() => document.querySelector("#preview .pending")?.hidden);
    const records = await tab.locator(".viewer").evaluateAll(async viewers => {
      const result = [];
      for (const viewer of viewers) {
        const {component, sample, digest, version} = viewer.dataset;
        const source = viewer.querySelector(".source code").textContent;
        const hash = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(source));
        const actual = [...new Uint8Array(hash)].map(v => v.toString(16).padStart(2, "0")).join("");
        if (digest !== actual) throw Error("Code digest differs at " + component + "/" + sample);
        result.push({component, sample, digest, version, source:document.documentElement.dataset.source});
      }
      return result;
    });
    const preview = tab.locator("#preview");
    await preview.locator('[data-view="code"]').click();
    await preview.locator("[data-imports]").click();
    await preview.locator("[data-copy-code]").click();
    const online = await tab.evaluate(() => window.copied);
    if (!online?.includes("private fun CoastalCover(")) throw Error("Missing helper in website copy");
    await tab.goto(origin + "/showcase/");
    await tab.waitForFunction(() => window.ktpaneReady);
    const settle = () => tab.evaluate(() => new Promise(done => requestAnimationFrame(() =>
      requestAnimationFrame(() => requestAnimationFrame(() => done(true))))));
    const click = async locator => {
      await locator.waitFor({state:"visible"});
      await settle();
      const rect = await locator.boundingBox();
      await tab.mouse.click(rect.x + rect.width / 2, rect.y + rect.height / 2, {delay:90});
      await settle();
    };
    await click(tab.getByRole("textbox").first());
    await tab.keyboard.type("PaneCarousel", {delay:65});
    await click(tab.getByRole("button", {name:/^PaneCarousel /}));
    const copyButton = tab.getByRole("button", {name:"复制代码", disabled:false});
    await copyButton.waitFor();
    await click(copyButton);
    await tab.waitForFunction(() => window.copied);
    const offline = await tab.evaluate(() => window.copied);
    if (online !== offline) throw Error("Offline Showcase copy differs from docs");

    for (const record of records) {
      const {component, sample} = record;
      const query = new URLSearchParams({embed:"1",component,sample});
      await tab.goto(origin + "/showcase/?" + query);
      await tab.waitForFunction(() => window.ktpaneReady && window.ktpanePreview);
      const actual = await tab.evaluate(() => window.ktpanePreview);
      for (const field of Object.keys(record)) {
        if (actual[field] !== record[field]) throw Error("Mismatched " + field + " for " + component + "/" + sample);
      }
    }
    const recipes = new Set();
    const paths = ["blocks/file-explorer", "blocks/editor-preview", "blocks/preferences",
      "blocks/unsaved-changes", "blocks/command-center", "blocks/dashboard",
      "layouts/adaptive", "themes/builder", "charts/data"];
    for (const path of paths) {
      await tab.goto(origin + "/" + path + "/");
      const recipe = tab.locator(".viewer[data-recipe]").first();
      await recipe.scrollIntoViewIfNeeded();
      await recipe.locator(".pending").waitFor({state:"hidden"});
      const result = await recipe.evaluate(async viewer => {
        const text = viewer.querySelector(".source code").textContent;
        const hash = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
        const digest = [...new Uint8Array(hash)].map(v => v.toString(16).padStart(2, "0")).join("");
        const actual = viewer.querySelector("iframe").contentWindow.ktpanePreview;
        if (!actual || actual.component !== viewer.dataset.component || actual.sample !== "" ||
            digest !== actual.digest || digest !== viewer.dataset.digest ||
            actual.version !== viewer.dataset.version || actual.source !== document.documentElement.dataset.source)
          throw Error("Recipe branch does not match code on " + location.pathname);
        return actual.component;
      });
      recipes.add(result);
    }
    if (recipes.size !== paths.length) throw Error("Duplicate recipe target");
    const current = tab.locator(".viewer[data-recipe]").first();
    await current.evaluate(viewer => {viewer.dataset.digest = "stale";});
    await current.locator("[data-restart]").click();
    await current.getByText("示例不存在或与当前代码不一致", {exact:false}).waitFor();
    if (await current.locator("iframe").count()) throw Error("Stale recipe stayed visible");
    const invalid = ["component=NoSuchControl", "component=PaneButton&sample=404",
                     "component=PaneCarousel&sample=-1", "recipe=MissingRecipe",
                     "recipe=EditorPreview&sample=usage", "recipe=Dashboard&component=PaneButton"];
    for (const query of invalid) {
      await tab.goto(origin + "/showcase/?embed=1&" + query);
      await tab.waitForFunction(() => window.ktpaneReady && window.ktpanePreviewError);
      let tree;
      for (let frame=0; frame<40; frame++) {
        tree = await tab.locator("body").ariaSnapshot();
        if (tree.includes("未找到这个示例")) break;
        await tab.evaluate(() => new Promise(done => requestAnimationFrame(done)));
      }
      if (await tab.evaluate(() => !!window.ktpanePreview) || !tree.includes("未找到这个示例")) {
        throw Error("Did not explicitly reject " + query + " " + tree.slice(0,220));
      }
    }
    if (errors.length) throw Error(errors.join("\n"));
    return {matched:records.length, recipes:[...recipes], staleRejected:true, rejected:invalid.length, copied:offline.length};
  } catch (error) {
    throw Error(error.message + " " + tab.url() + " " + (await tab.locator("body").ariaSnapshot()).slice(0,600));
  } finally {
    await tab.close();
  }
}
