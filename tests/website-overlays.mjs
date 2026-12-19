// With a local docs page open, run playwright-cli run-code --filename tests/website-overlays.mjs.
// A modal can report the right HTML semantics even when its layer jumped or failed to unmount.
// Sample the composited panel edge, then exercise the actual trigger again using only Enter.
async page => {
  const {origin} = new URL(page.url());
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local preview required");
  const tab = await page.context().newPage(), cdp = await tab.context().newCDPSession(tab);
  tab.setDefaultTimeout(3000);
  const errors = [], results = [];
  let frames = [];
  const check = (value, label) => { if (!value) throw Error(label) };
  tab.on("pageerror", error => errors.push(error.message));
  cdp.on("Page.screencastFrame", ({data, sessionId}) => {
    frames.push(data);
    cdp.send("Page.screencastFrameAck", {sessionId}).catch(() => {});
  });
  const wait = ms => tab.waitForTimeout(ms);
  const size = async (width, height = 336) => {
    await tab.setViewportSize({width, height});
    await wait(230);
  };
  const show = async (name, sample = "") => {
    await tab.mouse.move(1, 1);
    await tab.goto(origin + "/showcase/?embed=1&padding=0&theme=light&component=Pane" + name + "&sample=" + sample);
    await tab.waitForFunction(() => window.ktpaneReady && window.ktpanePreviewHeight > 0, null, {timeout:14000});
    await wait(240);
  };
  const node = (name, role = "button") => tab.getByRole(role, {name, exact:true}).first();
  const rect = (name, role) => node(name, role).boundingBox();
  const click = async (name, role, settle = 330) => {
    const b = await rect(name, role), {width, height} = tab.viewportSize();
    const x = b.x + b.width / 2, y = b.y + b.height / 2;
    check(b.width && b.height && x >= 0 && y >= 0 && x < width && y < height, "Clipped " + name);
    await tab.mouse.click(x, y, {delay:55});
    await wait(settle);
  };
  const key = async name => { await tab.keyboard.press(name, {delay:40}); await wait(310); };
  const visible = async (name, present = true) => {
    // Compose publishes accessibility nodes on a separate frame from Skia.
    await node(name).waitFor({state:present ? "attached" : "detached"});
  };
  async function noTriggerTooltip(trigger) {
    // The opener remains focused under a modal. A delayed tooltip in that
    // layer used to cover the first item after the opening animation ended.
    await tab.mouse.move(1, 1);
    await wait(480);
    const clip = {x:trigger.x+2, y:trigger.y+trigger.height+11, width:40, height:21};
    const png = await tab.screenshot({clip});
    const obscured = await tab.evaluate(async bytes => {
      const img = new Image();
      img.src = "data:image/png;base64," + bytes;
      await img.decode();
      const canvas = document.createElement("canvas");
      canvas.width = img.naturalWidth;
      canvas.height = img.naturalHeight;
      const ctx = canvas.getContext("2d");
      ctx.drawImage(img, 0, 0);
      const pixels = ctx.getImageData(0,0,canvas.width,canvas.height).data;
      let dark = 0;
      for (let i=0; i<pixels.length; i+=4) {
        if (pixels[i]+pixels[i+1]+pixels[i+2] < 540) dark++;
      }
      return dark * 4 / pixels.length;
    }, png.toString("base64"));
    check(obscured < .4, "Trigger tooltip covered the drawer " + obscured);
  }
  async function record(side, opening, action, reduced) {
    frames = [];
    await cdp.send("Page.startScreencast", {format:"png", everyNthFrame:1});
    await wait(65);
    try { await action(); } finally { await cdp.send("Page.stopScreencast"); }
    const data = await tab.evaluate(async ({side, frames}) => {
      const canvas = document.createElement("canvas");
      canvas.width = innerWidth;
      canvas.height = 1;
      const ctx = canvas.getContext("2d", {willReadFrequently:true});
      const samples = [];
      for (const png of frames) {
        const img = new Image();
        img.src = "data:image/png;base64," + png;
        await img.decode();
        // y = 7 avoids the heading and the backdrop's mail list.
        ctx.drawImage(img, 0, -7, innerWidth, innerHeight);
        const pixels = ctx.getImageData(0, 0, innerWidth, 1).data;
        const backdrop = pixels[4 * Math.floor(innerWidth / 2)];
        let white = 0;
        if (backdrop < 245) for (let x = 0; x < 310; x++) {
          const i = side === "left" ? x : innerWidth - x - 1;
          if (pixels[4 * i] > 246) white++;
        }
        samples.push([backdrop,white]);
      }
      return samples;
    }, {side, frames});
    const first = data[0]?.[1], last = data.at(-1)?.[1];
    const partial = data.filter(([_, w]) => w > 12 && w < 285);
    const ok = opening ? first < 8 && last > 285 : last < 8 && first > 285;
    check(ok && (reduced ? partial.length === 0 : partial.length > 0),
      "Drawer edge " + JSON.stringify({side,opening,reduced,data}));
    results.push({side,opening,reduced,frames:data.length,partial:partial.length});
  }
  try {
    await size(760);
    for (const reduced of [false, true]) {
      await tab.emulateMedia({reducedMotion: reduced ? "reduce" : "no-preference"});
      await show("Drawer");
      for (const [name, side] of [["目录","left"],["显示选项","right"]]) {
        const trigger = await rect(name);
        await record(side, true, () => click(name), reduced);
        await visible("关闭");
        await noTriggerTooltip(trigger);
        await record(side, false, () => key("Escape"), reduced);
        await visible("关闭", false);
        await key("Enter"); await visible("关闭");
        const close = await rect("关闭");
        check(side === "left" ? close.x < 304 : close.x > 456, "Focus returned to the wrong side");
        await tab.mouse.click(380, 110);
        await wait(320);
        await visible("关闭", false);
      }
      await click("目录", "button", 65); await key("Escape");
      await visible("关闭", false);
      await key("Enter"); await visible("关闭"); await click("关闭");
    }
    await tab.emulateMedia({reducedMotion:"no-preference"});
    await size(599);
    await show("Drawer", 2);
    await click("目录"); await click("收藏");
    for (const width of [600,959,960]) {
      await size(width);
      for (const label of ["收件箱","收藏","草稿"]) await visible(label);
      check((await tab.locator("body").ariaSnapshot()).includes("收藏的目的地"), "Lost folder at " + width);
    }
    await click("草稿"); await size(360);
    check((await tab.locator("body").ariaSnapshot()).includes("待确认的行程"), "Lost selected draft");

    await show("Drawer", 3); await click("已选 2 天");
    const bottom = await rect("完成"), top = await rect("关闭");
    await tab.mouse.move(180, 140);
    for (let i=0;i<4;i++) { await tab.mouse.wheel(0, 580); await wait(140); }
    await wait(280);
    check((await rect("完成")).y === bottom.y && (await rect("关闭")).y === top.y, "Header or footer scrolled");
    await click("7 月 31 日", "checkbox");
    await click("完成"); await visible("已选 3 天");

    await size(480, 480);
    for (const [name, opener, child] of [
      ["Dialog","删除草稿","取消"], ["AlertDialog","关闭编辑器","继续编辑"],
      ["Sheet","导出格式 · PDF","完成"], ["Popover","显示选项","应用"]
    ]) {
      await show(name); await click(opener); await visible(child);
      await key("Escape"); await visible(child, false);
      await key("Enter"); await visible(child);
      await key("Escape"); await visible(child, false);
    }
    check(!errors.length, errors.join("\n"));
    return {results, navigation:true, scrolling:true, focus:true};
  } catch(e) {
    throw Error(JSON.stringify({error:e.message, results, errors, tree:await tab.locator('body').ariaSnapshot(),url:tab.url()}));
  } finally { await tab.close(); }
}
