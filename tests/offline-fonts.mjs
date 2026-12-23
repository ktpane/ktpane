// Open a generated project's staged web root on localhost in Chromium.
// playwright-cli run-code --filename tests/offline-fonts.mjs
// A local route rejects every external request. Test with real Wasm rendering,
// then with a missing emoji resource in a separate load.
async page => {
  const url = new URL(page.url());
  if (!/^http:\/\/(127\.0\.0\.1|localhost):\d+$/.test(url.origin)) throw Error("Local builds only");
  const tab = await page.context().newPage();
  const errors = [], loaded = new Set(), remote = [];
  const check = (ok, msg) => { if (!ok) throw Error(msg); };
  const custom = url.searchParams.get("font") === "custom";
  const expect = [custom ? "app-sc.woff2" : "noto-sc.woff2", "noto-emoji.woff2", "noto-symbols.woff2", "noto-devanagari.woff2"];
  const settle = () => tab.waitForTimeout(230);
  let missing = false, emojiPixels, missingEmojiPixels;
  tab.setDefaultTimeout(8000);
  tab.on("pageerror", e => errors.push(e.message));
  tab.on("response", response => {
    if (response.ok()) loaded.add(new URL(response.url()).pathname.split("/").pop());
  });
  await tab.route("**/*", route => {
    const u = new URL(route.request().url());
    if (u.origin !== url.origin) {
      remote.push(u.href);
      return route.abort();
    }
    if (missing && u.pathname.endsWith("/noto-emoji.woff2"))
      return route.fulfill({status: 404, body: "missing"});
    return route.continue();
  });
  async function start() {
    await tab.goto(url.href);
    await tab.waitForFunction(() => window.ktpaneReady === true, null, {timeout: 16000});
    await settle();
    check(await tab.locator("canvas").first().isVisible(), "missing Compose canvas");
  }
  async function measureEmojiPixels() {
    const field = tab.getByRole("textbox").first();
    const box = await field.boundingBox();
    check(box?.width && box.height, "missing field bounds");
    await tab.mouse.click(box.x + box.width / 2, box.y + box.height / 2);
    await settle();
    const input = tab.locator(".compose-backing-field").first();
    const sample = "中文 😀 ✓ ↔ कि";
    await tab.keyboard.press("ControlOrMeta+a");
    await tab.keyboard.insertText(sample);
    await settle();
    check((await input.textContent()).includes(sample), "incorrect mixed text");
    const bytes = await field.screenshot();
    return tab.evaluate(async buf => {
      const bitmap = await createImageBitmap(new Blob([new Uint8Array(buf)]));
      const canvas = document.createElement("canvas");
      canvas.width = bitmap.width;
      canvas.height = bitmap.height;
      const ctx = canvas.getContext("2d");
      ctx.drawImage(bitmap, 0, 0);
      const data = ctx.getImageData(0,0,canvas.width,canvas.height).data;
      let count = 0;
      for (let i=0; i<data.length; i+=4)
        if (data[i]>220 && data[i+1]>100 && data[i+1]<240 && data[i+2]<120) count++;
      return count;
    }, Array.from(bytes));
  }
  try {
    await tab.setViewportSize({width:1250, height:850});
    await start();
    check(expect.every(f => loaded.has(f)), "missing font response: " + Array.from(loaded));
    if (custom) check(!loaded.has("noto-sc.woff2"), "app-owned SC font was replaced");
    const sample = "中文 😀 ✓ ↔ कि";
    const input = tab.locator(".compose-backing-field").first();
    emojiPixels = await measureEmojiPixels();
    check(emojiPixels > 12, "missing color emoji: " + emojiPixels);
    await tab.keyboard.press("ControlOrMeta+a");
    await settle();
    const selected = await input.evaluate(el => el.getRootNode().getSelection().toString());
    check(selected === sample, "selection: " + JSON.stringify(selected));
    check(!errors.length, errors.join("\n"));
    missing = true;
    await start();
    missingEmojiPixels = await measureEmojiPixels();
    check(missingEmojiPixels > 12, "missing local fallback color emoji: " + missingEmojiPixels);
    check(!remote.length && !errors.length, JSON.stringify({remote,errors}));
    return {app: url.pathname, fonts: expect.length, selected, emojiPixels, missingEmojiPixels, missingFontBooted: true};
  } finally { await tab.close(); }
}
