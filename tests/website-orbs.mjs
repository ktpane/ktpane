// Run with playwright-cli run-code --filename tests/website-orbs.mjs from a local site page.
// Observe only the orb. A changing caption, focus ring or selected tab must not count as motion.
async page => {
  const origin = new URL(page.url()).origin;
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local preview required");
  const context = await page.context().browser().newContext({
    viewport: {width: 320, height: 660}, reducedMotion: "no-preference", deviceScaleFactor: 1
  });
  const tab = await context.newPage();
  const errors = [], results = {};
  tab.setDefaultTimeout(4500);
  tab.on("pageerror", e => errors.push(e.message));
  const check = (ok, detail) => { if (!ok) throw Error(detail); };
  const wait = ms => tab.waitForTimeout(ms);
  let clip;
  const open = async (sample, width, diameter) => {
    await tab.goto(origin + "/showcase/?embed=1&component=PaneThinkingOrbs&padding=0&theme=light" + sample);
    await tab.waitForFunction(() => window.ktpaneReady && window.ktpanePreviewHeight > 0, null, {timeout: 15000});
    await wait(410);
    const h = await tab.evaluate(() => window.ktpanePreviewHeight);
    check(h < 660, "Unexpected scroll in orb demo " + h);
    clip = {x: Math.round((320 - width) / 2), y: Math.round((660 - h) / 2), width: diameter, height: diameter};
  };
  const shot = async () => (await tab.screenshot({clip, scale: "css"})).toString("base64");
  const click = async (name, role = "tab") => {
    const b = await tab.getByRole(role, {name, exact: true}).first().boundingBox();
    check(b && b.width && b.height, "Missing " + name);
    await tab.mouse.click(b.x + b.width / 2, b.y + b.height / 2, {delay: 40});
  };
  const series = async (n = 5, duration = 52) => {
    const frames = [await shot()];
    for (let i=1; i<n; i++) { await wait(duration); frames.push(await shot()); }
    return frames;
  };
  const inspect = frames => tab.evaluate(async frames => {
    const result = [];
    for (const url of frames) {
      const img = new Image();
      img.src = "data:image/png;base64," + url;
      await img.decode();
      const c = document.createElement("canvas");
      c.width = img.width; c.height = img.height;
      const g = c.getContext("2d");
      g.drawImage(img, 0, 0);
      const rgba = g.getImageData(0, 0, c.width, c.height).data;
      let ink = 0, red = 0;
      const quadrants = [0, 0, 0, 0];
      for (let i = 0; i < rgba.length; i += 4) {
        if (Math.min(rgba[i], rgba[i+1], rgba[i+2]) > 224) continue;
        ink++;
        if (rgba[i] > rgba[i+1] + 20) red++;
        const x = (i / 4) % c.width, y = Math.floor((i / 4) / c.width);
        quadrants[(x >= c.width/2 ? 1 : 0) + (y >= c.height/2 ? 2 : 0)]++;
      }
      result.push({ink, red, quadrants});
    }
    return result;
  }, frames);
  const staticFrame = async name => {
    await wait(240);
    const [a,b] = await series(2, 280);
    check(a === b, name + " did not settle");
    return a;
  };
  try {
    await open("", 238, 112);
    const active = await series();
    check(new Set(active).size >= 4, "Search did not animate");
    check((await inspect(active)).every(f => f.quadrants.every(n => n > 45)), "Incomplete globe");
    await click("阅读");
    await wait(145);
    await click("撰写");
    const interrupted = await series();
    check(new Set(interrupted).size >= 4, "Interrupted shape froze");
    check((await inspect(interrupted)).every(f => f.ink > 150), "Interrupted shape vanished");
    await click("完成");
    const arrival = await series(8);
    await wait(740);
    const done = await staticFrame("Done");
    const transitions = new Set(arrival.filter(frame => frame !== done)).size;
    check(transitions >= 3, "Done replaced the cloud without travel: " + transitions);
    check((await inspect([...arrival, done])).every(f => f.ink > 160), "Blank during completion");
    results.intermediateFrames = transitions;
    await click("检索");
    await wait(850);
    await click("动态粒子", "switch");
    await staticFrame("Pause");
    await click("阅读");
    await staticFrame("Paused state change");
    await click("动态粒子", "switch");
    await wait(430);
    check(new Set(await series()).size >= 4, "Read did not resume continuously");
    await tab.emulateMedia({reducedMotion: "reduce"});
    await staticFrame("System reduced motion");

    // The styles example uses a 148 dp canvas, an 8 dp gap and a two-character caption.
    await open("&sample=2", 184, 148);
    const states = ["检索", "阅读", "撰写", "完成", "思考", "聆听", "等待", "推演", "出错", "空闲"];
    const reduced = [];
    for (const state of states) {
      await click(state, "button");
      reduced.push(await staticFrame("Reduced " + state));
    }
    const counts = await inspect(reduced);
    check(counts.every(f => f.ink > 240), "Missing static shape");
    check(counts[states.indexOf("出错")].red > 120, "No error tone");
    results.staticShapes = new Set(reduced).size;
    check(results.staticShapes === states.length, "Duplicate resting shapes");
    await click("检索", "button");
    const styles = [];
    for (const style of ["圆点", "连线", "字符"]) {
      await click(style);
      styles.push(await staticFrame(style));
    }
    check(new Set(styles).size === 3, "Static finishes indistinguishable");
    await click("拖尾");
    await tab.emulateMedia({reducedMotion:"no-preference"});
    await wait(330);
    const trails = await series();
    check(new Set(trails).size >= 4, "Trails did not move");
    const base = (await inspect(styles))[0].ink;
    check((await inspect(trails)).some(f => f.ink > base), "No visible trail behind active dots");
    results.finishes = 4;
    check(!errors.length, JSON.stringify(errors));
    return results;
  } finally { await context.close(); }
}
