// A14. Fresh Chromium context on ?page=chat. Sample the compositor, not a cleared
// WebGL framebuffer. Pass {cycles: 1} for a smoke run. The full matrix does ten.
export default async function workbenchMotion(page, {cycles = 10, onResult} = {}) {
  const {origin} = new URL(page.url());
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local preview required");
  if (!Number.isInteger(cycles) || cycles < 1 || cycles > 100) throw Error("Invalid cycle count");
  const cdp = await page.context().newCDPSession(page);
  const output = [], errors = [];
  let label, frames = null, timestamps = [], capture;
  const timeout = 5000;
  const fail = e => errors.push([label, e.message]);
  page.on("pageerror", fail);
  const assert = (ok, detail) => {
    if (!ok) throw Error(label + " " + JSON.stringify(detail));
  };
  cdp.on("Page.screencastFrame", ({data,sessionId,metadata}) => {
    if (frames) {
      frames.push(data);
      timestamps.push(metadata.timestamp);
      capture?.();
    }
    cdp.send("Page.screencastFrameAck",{sessionId}).catch(() => {});
  });
  const nextFrame = count => new Promise((resolve, reject) => {
    if (frames.length > count) return resolve();
    const timer = setTimeout(() => {
      capture = null;
      reject(Error("No new compositor frame after " + count));
    }, timeout);
    capture = () => {
      clearTimeout(timer);
      capture = null;
      resolve();
    };
  });
  const settle = async (ms = 320) => {
    if (ms) await page.waitForTimeout(ms);
    await page.evaluate(() => new Promise(done =>
      requestAnimationFrame(() => requestAnimationFrame(() => done(true)))));
  };
  const item = (name, role = "button") => page.getByRole(role, {name, exact: typeof name === "string"}).last();
  let lastTap;
  async function tap(name, role) {
    const target = item(name, role);
    let rect = await target.boundingBox({timeout});
    // The approval replaces the composer. Its action row can already be in
    // the accessibility tree while animateContentSize still moves the card.
    if (name === "取消") {
      // boundingBox reads the DOM accessibility mirror, whose geometry syncs on
      // its own cadence rather than every animation frame. Three rAF reads span
      // ~70ms and can repeat a stale rect while the canvas is still moving, so
      // require an unchanged rect across a wall-clock window longer than the
      // mirror sync period (~455ms observed).
      const positions = [{t: Date.now(), rect}];
      let since = Date.now();
      let settled = false;
      for (let i = 0; i < 40; i++) {
        await page.waitForTimeout(100);
        await settle(0);
        rect = await target.boundingBox({timeout});
        const now = Date.now();
        const prev = positions[positions.length - 1];
        positions.push({t: now, rect});
        if (!prev.rect || !rect || prev.rect.y !== rect.y || prev.rect.x !== rect.x || prev.rect.height !== rect.height) {
          since = now;
        } else if (now - since >= 550) {
          settled = true;
          break;
        }
        assert(i < 39, {positions});
      }
      assert(settled, {positions});
    }
    assert(rect && rect.width > 0 && rect.height > 0 && rect.x>=0 && rect.y>=0, String(name));
    lastTap = {name:String(name), rect};
    await page.mouse.click(rect.x + rect.width/2, rect.y + rect.height/2, {delay: 40});
  }
  async function analyze(images, edge) {
    return page.evaluate(async ({images,edge}) => {
      const canvas = document.createElement("canvas");
      canvas.width = 320;
      canvas.height = 205;
      const ctx = canvas.getContext("2d", {willReadFrequently:true});
      const samples = [];
      let blank = 0;
      for (const data of images) {
        const img = new Image();
        img.src = "data:image/png;base64," + data;
        await img.decode();
        ctx.drawImage(img, 0, 0, 320, 205);
        // Exclude the sidebar and the fixed title row. Pure white, pure black
        // and empty theme backgrounds all fail the same contrast test.
        const pixels = ctx.getImageData(78,23,240,177).data;
        const gray = new Uint8Array(pixels.length/4);
        for (let i=0; i<gray.length; i++) gray[i]=(pixels[i*4]+pixels[i*4+1]*2+pixels[i*4+2])>>2;
        const mean = gray.reduce((n,v)=>n+v,0)/gray.length;
        let ink=0;
        for(const v of gray) if (Math.abs(v-mean)>36) ink++;
        if (ink < 30) blank++;
        samples.push(gray);
      }
      function diff(a,b) {
        let n=0;
        for(let i=0;i<a.length;i++) if(Math.abs(a[i]-b[i])>18) n++;
        return n;
      }
      const initial = samples[0], middle = samples[edge-1], end = samples.at(-1);
      const changed = diff(initial, middle);
      const threshold = Math.max(10, changed * .025);
      // Count visible intermediate states independently in each direction.
      const transitions = (seq,a,b)=>seq.filter(f=>diff(f,a)>threshold && diff(f,b)>threshold).length;
      return {blank,changed,opening:transitions(samples.slice(0,edge),initial,middle),
        closing:transitions(samples.slice(edge-1),middle,end)};
    }, {images,edge});
  }
  async function pair(name, open, checkOpen, close, checkClose, theme, motion, cycle) {
    label = [name,theme,motion,cycle].join("/");
    frames = [];
    timestamps = [];
    // Match the analysis resolution. PNG encoding at twice that size competes
    // with the compositor for CPU on machines that also run a Kotlin compiler.
    await cdp.send("Page.startScreencast", {format:"png",maxWidth:320,maxHeight:205,everyNthFrame:1});
    let edge;
    try {
      // Wait for a real painted baseline before driving the first action.
      // Accessibility updates can precede painting and the end of a tween.
      await Promise.all([nextFrame(0), settle(80)]);
      const baseline = frames.length;
      await open();
      await Promise.all([checkOpen(),nextFrame(baseline),settle(motion === "reduce" ? 180 : 410)]);
      edge = frames.length;
      await close();
      await Promise.all([checkClose(),nextFrame(edge),settle(motion === "reduce" ? 180 : 410)]);
    } catch (error) {
      const current = lastTap && await item(lastTap.name).boundingBox({timeout:350}).catch(() => null);
      throw Error(JSON.stringify({label,lastTap,current,frames:frames.length}),{cause:error});
    } finally {
      capture?.();
      await cdp.send("Page.stopScreencast");
    }
    const batch = frames;
    frames = null;
    assert(edge >= 2 && batch.length > edge, {edge, frames:batch.length});
    const closeTimes = timestamps.slice(edge);
    const result = {name,theme,motion,cycle,capturedAt:new Date().toISOString(),
      frames:batch.length,closeFrames:closeTimes.length,
      closeSpanMs:Math.round(1000 * (closeTimes.at(-1)-closeTimes[0])),...await analyze(batch,edge)};
    assert(!result.blank && result.changed>15, result);
    assert(!errors.length, errors);
    output.push(result);
    onResult?.(result);
  }
  const expect = (name, role) => async () => {
    await item(name,role).waitFor({state:"visible",timeout});
  };
  const gone = (name, role) => async () => {
    await item(name,role).waitFor({state:"hidden",timeout});
  };
  const chat = () => page.evaluate(() => window.ktpaneChat());
  async function reverseSuggestions() {
    await tap(/发消息或创建任务/, "textbox");
    await settle(80);
    await page.keyboard.insertText("/");
    await expect("文件 file")();
    await settle(250);
    // Reverse the closing animation with a new query before the old exit
    // could finish. Wait past the old deadline and reject stale rows/teardown.
    await page.keyboard.press("Escape");
    await page.waitForTimeout(30);
    await page.keyboard.insertText("m");
    await settle(300);
    await gone("文件 file")();
    assert(await item("模型 model").isVisible(), "new candidates lost during reversal");
    assert(await page.getByRole("button",{name:"模型 model",exact:true}).count() === 1,
      "overlapping candidate lists after reversal");
    await page.keyboard.press("Escape");
    await settle(270);
    await gone("模型 model")();
    const field = await page.locator(".compose-backing-field").evaluate(el => ({
      focused:el.getRootNode().activeElement === el, text:el.textContent,
      offset:el.getRootNode().getSelection().focusOffset,
    }));
    assert(field.focused && field.text === "/m" && field.offset === 2, field);
    await page.keyboard.press("ControlOrMeta+a");
    await settle(0);
    await page.keyboard.press("Backspace");
    await settle(180);
    assert(await page.locator(".compose-backing-field").textContent() === "", "stale query");
    assert((await chat()).selection.join(",") === "0,0", "failed to clear reversed query");
  }
  try {
    await page.setViewportSize({width:1280,height:820});
    for (const route of ["chat","feed"]) {
      await page.goto(origin+"/?page="+route);
      await page.waitForFunction(() => window.ktpaneReady);
      await settle(600);
      for (const theme of ["dark", "light"]) {
        if (theme === "light") {
          label = route+"/theme";
          await tap("工作台设置"); await settle(350);
          await tap("深色外观","switch"); await settle();
          assert((await item("深色外观","switch").getAttribute("aria-checked")) === "false","theme switch");
          await tap("完成"); await settle(400);
        }
        for (const motion of ["no-preference", "reduce"]) {
          await page.emulateMedia({reducedMotion:motion});
          await settle(150);
          for (let i=1;i<=cycles;i++) {
            const tag = [theme,motion,i];
            if (route === "feed") {
              await pair("reply",()=>tap("回复当前笔记"),expect("关闭编辑器"),
                ()=>page.keyboard.press("Escape"),gone("关闭编辑器"), ...tag);
              continue;
            }
            await pair("sidebar",()=>tap("收起侧边栏"),expect("打开侧边栏"),
              ()=>tap("打开侧边栏"),expect("收起侧边栏"),...tag);
            await pair("inspector",()=>tap("轨迹","tab"),expect("关闭工具检查器"),
              ()=>tap("对话","tab"),gone("关闭工具检查器"),...tag);
            const tool = "已完成，用时 10 秒";
            await pair("tool",()=>tap(tool),expect("执行了命令"),
              ()=>tap(tool),gone("执行了命令"),...tag);
            await tap(/发消息或创建任务/, "textbox"); await settle(100);
            await pair("suggestions",()=>page.keyboard.insertText("/"),expect("文件 file"),
              ()=>page.keyboard.press("Escape"),gone("文件 file"),...tag);
            await page.keyboard.press("Backspace"); await settle(120);
            await pair("approval",()=>tap("模拟审批"),expect("允许一次"),
              ()=>tap("取消"),gone("允许一次"),...tag);
            const final = await chat();
            assert(final.expanded === 0 && !final.request && !final.trajectory && final.decisions === 0, final);
          }
          if (route === "chat") {
            // Reverse a disclosure while it is still moving. The header remains
            // anchored while its body takes up space. Resize before settling.
            label = "reverse/"+theme+"/"+motion;
            const key = "已完成，用时 10 秒";
            await tap(key);
            await page.waitForTimeout(36);
            await tap(key);
            await page.setViewportSize({width:1280,height:760});
            await settle(440);
            await page.setViewportSize({width:1280,height:820});
            await settle(440);
            assert((await chat()).expanded === 0,"reversal stuck");
            await gone("执行了命令")();
            label = "suggestions-reverse/"+theme+"/"+motion;
            await reverseSuggestions();
          }
        }
      }
    }
    // Report all affected runs, including theme and frame counts. A transition
    // with no distinct closing frame cannot establish that the exit was drawn.
    label = "suggestions-exit";
    const missed = output.filter(r => r.name === "suggestions" &&
      r.motion === "no-preference" && r.closing === 0);
    assert(!missed.length, {missingExitFrames:missed});
    assert(!errors.length, errors);
    return output;
  } finally {
    page.off("pageerror",fail);
    await page.emulateMedia({reducedMotion:"no-preference"});
    await cdp.detach();
  }
}
