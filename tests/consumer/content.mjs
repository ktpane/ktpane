// Independently compile Content.kt as the only App.kt in an empty minimal project.
// Exercise actual mouse/keyboard targets. Capture clipboard payloads in this page only.
import {createRequire} from "node:module";
import assert from "node:assert/strict";
import {createHash} from "node:crypto";
const {chromium} = createRequire(import.meta.url)("playwright");
const base = new URL(process.argv[2]);
const origin = base.origin;
assert.match(origin, /^http:\/\/(127\.0\.0\.1|localhost):\d+$/);
const browser = await chromium.launch();
try {
  const page = await browser.newPage({viewport:{width:1120,height:820}});
  const errors = [], external = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.route("**/*", route => {
    if (new URL(route.request().url()).origin === origin) return route.continue();
    external.push(route.request().url());
    return route.abort();
  });
  await page.addInitScript(() => {
    window.copied = [];
    Object.defineProperty(navigator, "clipboard", {value:{
      writeText: async value => window.copied.push(value),
      readText: async () => "",
    }});
    const original = DataTransfer.prototype.setData;
    DataTransfer.prototype.setData = function(type, data) {
      if (/^text(\/plain)?$/i.test(type)) window.copied.push(data);
      return original.call(this,type,data);
    };
    document.addEventListener("copy", event => event.preventDefault(), true);
  });
  const wait = (ms=230) => page.waitForTimeout(ms);
  const tree = () => page.locator("body").ariaSnapshot();
  async function expect(match) {
    const end = Date.now()+45000;
    while (Date.now()<end) {
      if (match.test(await tree())) return;
      await wait(50);
    }
    throw Error(String(match)+"\n"+(await tree()).slice(0,1500)+"\n"+errors.join(","));
  }
  async function click(role,name) {
    const box = await page.getByRole(role,{name,exact:typeof name==="string"}).last().boundingBox({timeout:3500});
    assert(box?.width && box.height, "Missing hit area for "+name);
    await page.mouse.click(box.x+box.width/2,box.y+box.height/2,{delay:45});
    await wait();
  }
  const press = name => click("button",name);
  const key = async key => { await page.keyboard.press(key,{delay:40}); await wait(110); };
  const read = () => page.evaluate(() => window.copied.at(-1));
  const crop = async (x,y,width,height) => page.screenshot({clip:{x,y,width,height}});
  const digest = png => createHash("sha256").update(png).digest("hex");
  const pins = async () => page.evaluate(async png => {
    const image = new Image();
    image.src = "data:image/png;base64,"+png;
    await image.decode();
    const canvas=document.createElement("canvas");
    canvas.width=image.naturalWidth;canvas.height=image.naturalHeight;
    const ctx=canvas.getContext("2d");
    ctx.drawImage(image,0,0);
    const data=ctx.getImageData(0,0,canvas.width,canvas.height).data;
    const red=[], blue=[];
    for(let p=0;p<data.length;p+=4) {
      if(data[p]>200 && data[p+1]<80 && data[p+2]<120) red.push(p/4%canvas.width);
      if(data[p]<80 && data[p+1]<100 && data[p+2]>225) blue.push(p/4%canvas.width);
    }
    return [red.length,blue.length,Math.min(...red),Math.min(...blue)];
  }, (await crop(405,25,110,24)).toString("base64"));
  await page.goto(base.href);
  await page.waitForFunction(()=>window.ktpaneReady);
  await expect(/离线索引 3944 \/ 9/);
  await wait(430);
  const initial = await pins();
  await press("交换图片");
  const swapped = await pins();
  assert(initial[0]>60 && initial[1]>60 && initial[2]<initial[3]);
  assert(swapped[0]>60 && swapped[1]>60 && swapped[2]>swapped[3]);
  await click("link","@乙");
  await expect(/动作 origin\/b 父级 0/);
  await click("link","https://example.org/more");
  await expect(/动作 https:\/\/example.org\/more 父级 0/);
  await click("link","第二");
  await expect(/动作 https:\/\/example.org\/second 父级 0/);
  assert.equal(await page.getByRole("link").count(),7);
  await expect(/\[未定义\]\[missing\] \[拒绝\]\(javascript:alert\)/);
  await expect(/!\[故障\]/);
  await page.mouse.move(404,119); await page.mouse.down();
  await page.mouse.move(520,209,{steps:26}); await page.mouse.up(); await wait();
  await key("ControlOrMeta+c");
  const selected = await read();
  console.log(JSON.stringify({selected,initial,swapped}));
  assert.match(selected||"",/轨道日志\n中文 重点 与 注释。\n•  列表甲\n•  列表乙/);
  await expect(/父级 0/);
  const line = async () => digest(await crop(453,340,310,44));
  const before = await line();
  await page.mouse.move(652,367);
  await page.mouse.wheel(420,0); await wait(800);
  assert.notEqual(await line(),before);
  await press("复制代码");
  const code=await read();
  assert.equal(code,'val item = "[two]: https://example.org/inside"\n'+"abcdef12345".repeat(30)+"\n");
  await wait(2650);
  await click("link","第二");
  await page.mouse.move(255,583); await wait();
  const complete = digest(await crop(406,90,675,166));
  if(process.env.SNAPSHOTS) await page.screenshot({path:process.env.SNAPSHOTS+"/full.png"});
  for(const mode of ["逐字","随机"]) {
    await press(mode);
    // CMP Web debounces a11y DOM syncs (100ms quiet period, forced sync only after ~1s of continuous
    // changes), so short bursts never publish intermediate counts to aria. Assert streaming on the
    // rendered canvas pixels instead, then require settling back to the identical complete frame.
    const streamDeadline = Date.now() + 8000;
    let sawIntermediate = false, returnedToFull = false;
    while (Date.now() < streamDeadline) {
      const current = digest(await crop(406,90,675,166));
      if (current !== complete) sawIntermediate = true;
      else if (sawIntermediate) { returnedToFull = true; break; }
      await wait(25);
    }
    assert(sawIntermediate && returnedToFull, mode + " did not stream intermediate canvas frames back to complete");
    await expect(/版本 646 \/ 646/);
    await wait(350);
    if(process.env.SNAPSHOTS) await page.screenshot({path:process.env.SNAPSHOTS+"/"+mode+".png"});
    assert.equal(digest(await crop(406,90,675,166)),complete);
    assert.equal(await page.getByRole("link").count(),7);
    await click("link","第二");
    await expect(/动作 https:\/\/example.org\/second 父级 0/);
    await press("复制代码");
    assert.equal(await read(),code);
  }
  const pollUntil = async (fn, label) => {
    const end = Date.now() + 5000;
    while (Date.now() < end) {
      if (await fn()) return;
      await wait(50);
    }
    throw Error("Timeout: " + label + "\n" + (await tree()).slice(0, 1500));
  };
  const clearCount = () => page.getByRole("button", {name: "清除搜索", exact: true}).count();
  const search = async term => {
    await click("textbox", "搜索表情");
    if (await clearCount()) {
      await page.keyboard.press("ControlOrMeta+a");
      await page.keyboard.press("Backspace");
      await pollUntil(async () => (await clearCount()) === 0, "search clear");
    }
    if (term) {
      await page.keyboard.insertText(term);
      await pollUntil(async () => (await clearCount()) === 1, "search input applied");
    }
    await wait(180);
  };
  const choiceValue = async () => (await tree()).match(/选择 (\S+)/)?.[1] || "";
  const expectChoice = async expected => {
    const end = Date.now() + 8000;
    let actual = "";
    while (Date.now() < end) {
      actual = await choiceValue();
      if (actual === expected) return;
      await wait(50);
    }
    assert.equal(actual, expected, "selected glyph mismatch");
  };
  const cellBox = async name => {
    const box = await page.getByRole("button", {name, exact: true}).first().boundingBox({timeout: 4000});
    assert(box?.width, "Missing cell " + name);
    return box;
  };
  const stableCellBox = async name => {
    let prev = null;
    for (let i = 0; i < 20; i++) {
      const box = await cellBox(name);
      if (prev && Math.abs(box.x - prev.x) < 1 && Math.abs(box.y - prev.y) < 1) return box;
      prev = box;
      await wait(50);
    }
    throw Error("Cell position did not settle: " + name);
  };

  // Default tone (index 0) + keyboard Enter on search highlight.
  await search("woman technologist");
  await expect(/女程序员/);
  await stableCellBox("女程序员");
  await key("Enter");
  await expectChoice("👩‍💻");

  // Controlled tone radio replaces glyph with real sequence; search text is preserved.
  await click("radio", "中等肤色");
  await expect(/radio "中等肤色"/);
  await expect(/女程序员/);
  await click("button", "女程序员");
  await expectChoice("👩🏽‍💻");

  // Counterexample: non-tone item ignores selected skin tone.
  await search("中国");
  await expect(/旗: 中国/);
  await stableCellBox("旗: 中国");
  await click("button", "旗: 中国");
  await expectChoice("🇨🇳");

  // Inline picker has no onRequestClose: Escape clears query only, never selection or picker.
  await key("Escape");
  await pollUntil(async () => (await clearCount()) === 0, "Escape clears query");
  assert.equal(await page.getByRole("textbox", {name: "搜索表情", exact: true}).count(), 1);
  await expectChoice("🇨🇳");

  // State records selections immediately, while the session snapshot under the pointer never reorders.
  await expect(/最近 🇨🇳,👩🏽‍💻,👩‍💻,🎉,🚀/);
  assert.equal(await page.getByRole("tab", {name: "最近使用", exact: true}).count(), 1);
  const recentBefore = {pop: await cellBox("拉炮彩带"), rocket: await cellBox("火箭")};
  assert(recentBefore.pop.x < recentBefore.rocket.x, "initial snapshot order 🎉 before 🚀");
  await click("button", "火箭");
  await expect(/最近 🚀,🇨🇳,👩🏽‍💻,👩‍💻,🎉/);
  const recentAfter = {pop: await cellBox("拉炮彩带"), rocket: await cellBox("火箭")};
  assert(Math.abs(recentAfter.pop.x - recentBefore.pop.x) < 1 && Math.abs(recentAfter.rocket.x - recentBefore.rocket.x) < 1 &&
    recentAfter.pop.x < recentAfter.rocket.x, "recent snapshot must not reorder under pointer");

  // Same shortcode in different sources: distinct spoken labels, onCustomSelect only, no recent pollution.
  await search("route-b");
  assert.equal(await page.getByRole("button", {name: "route-b :pin:", exact: true}).count(), 1);
  assert.equal(await page.getByRole("button", {name: "route-a :pin:", exact: true}).count(), 0);
  await click("button", "route-b :pin:");
  await expectChoice("route-b:pin:");
  await expect(/最近 🚀,🇨🇳,👩🏽‍💻,👩‍💻,🎉/);

  await search("route-a");
  await click("button", "route-a :pin:");
  await expectChoice("route-a:pin:");
  await press("交换图片");
  assert.deepEqual(await pins(), initial);
  await click("button", "route-a :pin:");
  await expectChoice("route-a:pin:");

  // Missing bitmap falls back to selectable literal shortcode.
  await search("fault");
  await click("button", "fault :pin:");
  await expectChoice("fault:pin:");
  await expect(/动作 https:\/\/example\.org\/second 父级 0/);
  await press("切换主题");
  await wait();
  assert.notEqual(digest(await crop(406,90,675,166)),complete);
  assert.deepEqual(errors,[]);
  assert.deepEqual(external,[]);
  console.log({markdown:complete,code:code.length,emoji:true,links:7,parent:0,external,errors});
} finally {await browser.close()}
