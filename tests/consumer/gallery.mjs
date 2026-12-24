// In a freshly generated minimal project, replace only webApp/src/App.kt
// with Gallery.kt. Run ktpane web and serve build/ktpane/web on loopback.
// Chromium intercepts these reserved domains. There is no outbound traffic.
import {createRequire} from "node:module";
import assert from "node:assert/strict";
import {mkdir, writeFile} from "node:fs/promises";
const {chromium} = createRequire(import.meta.url)("playwright");
const base = new URL(process.argv[2]);
assert.match(base.origin, /^http:\/\/(127\.0\.0\.1|localhost):\d+$/);
const out = process.env.WORKBENCH_OUT || "target/jmedia/consumer/checks";
await mkdir(out, {recursive:true});
const browser = await chromium.launch();
const page = await browser.newPage({viewport:{width:1024, height:820}});
page.setDefaultTimeout(5500);
const errors = [], unexpected = [], reads = [], observed = {};
const tree = () => page.locator("body").ariaSnapshot();
const wait = (ms=280) => page.waitForTimeout(ms);
async function expect(pattern) {
  for (let i=0; i<40; i++) {
    if (pattern.test(await tree())) return;
    await wait(70);
  }
  assert.match(await tree(),pattern);
}
const shot = name => page.screenshot({path:out+"/"+name+".png"});
const target = (name,role="button") => page.getByRole(role,{name,exact:true}).first();
const bounds = async (name,role) => {
  const box = await target(name,role).boundingBox();
  assert(box?.width && box?.height, name);
  return box;
};
async function click(name,role) {
  const b = await bounds(name,role);
  await page.mouse.click(b.x+b.width/2,b.y+b.height/2,{delay:65});
  await wait();
}
async function key(value) {
  await page.keyboard.press(value,{delay:45});
  await wait();
}
// Verify the rendered pixel, including when the same name now resolves to a
// different provider. The presence of an accessibility label alone is insufficient.
async function sample(name) {
  // The clickable parent tints its entire content on hover.
  await page.mouse.move(2,2);
  await wait(250);
  const b = await bounds(name);
  return pixel(Math.floor(b.x+b.width/2),Math.floor(b.y+b.height/2));
}
async function pixel(x,y) {
  const png = await page.screenshot({clip:{x,y,width:1,height:1}});
  return page.evaluate(async data => {
    const image = new Image();
    image.src = "data:image/png;base64,"+data;
    await image.decode();
    const ctx = document.createElement("canvas").getContext("2d");
    ctx.drawImage(image,0,0);
    return [...ctx.getImageData(0,0,1,1).data].slice(0,3);
  },png.toString("base64"));
}
try {
  page.on("pageerror",e=>errors.push(e.message));
  const fixtures = await page.evaluate(() => {
    function png(width,height,color,marker=false) {
      const canvas = document.createElement("canvas");
      canvas.width=width; canvas.height=height;
      const ctx=canvas.getContext("2d");
      ctx.fillStyle=color;
      ctx.fillRect(0,0,width,height);
      if (marker) {
        // At 150% this marker crosses the center after a right-arrow pan.
        ctx.fillStyle="#1944cc";
        ctx.fillRect(width*.52,height*.48,width*.04,height*.04);
      }
      return canvas.toDataURL().split(",")[1];
    }
    return {
      "alpha.invalid/one.png":png(900,450,"#e23b4d"),
      "alpha.invalid/two.png?size=2":png(500,500,"#086fd7"),
      "alpha.invalid/three.png":png(160,320,"#14aa55"),
      "beta.invalid/one.png":png(320,320,"#feaf31",true),
      "beta.invalid/two.png?size=2":png(320,320,"#0f9689"),
      "beta.invalid/three.png":png(260,130,"#9b5fc2"),
    };
  });
  await page.route("**/*", route=>{
    const url = new URL(route.request().url());
    if (url.origin===base.origin) return route.continue();
    const id=url.host+url.pathname+url.search;
    if (url.protocol!=="https:" || !Object.hasOwn(fixtures,id)) {
      unexpected.push(url.href);
      return route.abort();
    }
    const broken = id==="alpha.invalid/three.png" && !reads.includes(id);
    reads.push(id);
    return route.fulfill({contentType:"image/png",headers:{"Access-Control-Allow-Origin":"*"},
      body:broken ? Buffer.from("broken") : Buffer.from(fixtures[id],"base64")});
  });
  await page.goto(base.href);
  await page.waitForFunction(()=>window.ktpaneReady,null,{timeout:30000});
  await page.evaluate(() => {
    const media = window.ktpaneMedia;
    window.imagesSeen = [];
    window.ktpaneMedia = async () => {
      const bridge = await media();
      return {...bridge, acquire(source, width, origins) {
        const lease = bridge.acquire(source,width,origins);
        const entry = {source,width,allowed:origins.length,done:false,disposed:0};
        imagesSeen.push(entry);
        lease.ready.then(()=>entry.done=true,e=>entry.done=e.message);
        return {...lease, get naturalWidth(){return lease.naturalWidth}, get naturalHeight(){return lease.naturalHeight},
          dispose(){entry.disposed++; lease.dispose()}};
      }};
    };
  });
  await wait(450);
  await expect(/alpha · 分组 5 · 父级 0/);
  observed.hidden = await bounds("显示三张照片");
  assert.equal(observed.hidden.width,720);
  assert.equal(observed.hidden.height,38);
  await shot("hidden");
  await click("换源");
  await click("换源");
  assert.deepEqual(reads,[]);
  assert.deepEqual(await page.evaluate(()=>imagesSeen),[]);
  await click("显示三张照片");
  await wait(550);
  await shot("alpha");
  assert.match(await tree(),/父级 0/);
  assert.equal(reads.length,3);
  await click("重新加载 · 第三张");
  await wait(350);
  observed.first = await bounds("第一张");
  observed.portrait = await bounds("第三张");
  assert.equal(observed.first.width,612);
  assert.equal(observed.first.height,306);
  assert.equal(observed.portrait.height,140);
  assert.equal(observed.portrait.width,70);
  assert.deepEqual(await sample("第一张"),[226,59,77]);
  assert.deepEqual(await sample("第三张"),[20,170,85]);
  await click("@乙","link");
  await expect(/父级 0 · 点击 alpha\/7\/8/);
  await page.mouse.move(observed.first.x+40,observed.first.y+40);
  await wait();
  await click("下一张图片");
  await wait(500);
  observed.second = await bounds("第二张");
  assert.equal(observed.second.width,306);
  assert.equal(observed.second.x+observed.second.width,observed.first.x+720);
  await click("第二张");
  await expect(/2 \/ 2/);
  await wait(500);
  // The fitted square is centered within 1000 x 716, with visible side margins.
  assert.deepEqual(await pixel(512,410),[8,111,215]);
  assert.notDeepEqual(await pixel(60,410),[8,111,215]);
  await click("放大");
  await expect(/150%/);
  await key("ArrowLeft");
  await expect(/1 \/ 2/);
  await expect(/100%/);
  await key("ArrowLeft");
  await expect(/1 \/ 2/);
  await click("放大");
  await expect(/150%/);
  await key("ArrowRight");
  await expect(/2 \/ 2/);
  await expect(/100%/);
  await key("ArrowLeft");
  await expect(/1 \/ 2/);
  await shot("viewer");
  await key("Escape");
  await target("关闭图片").waitFor({state:"detached"});
  // Enter must reach the original trigger (second), even after navigating to first.
  await key("Enter");
  await expect(/2 \/ 2/);
  await key("Escape");
  await target("关闭图片").waitFor({state:"detached"});
  await click("转到第 1 张图片，共 2 张");
  await wait(500);
  assert.deepEqual(await bounds("第一张"),observed.first);
  await page.mouse.move(620,210);
  await page.mouse.down();
  await page.mouse.move(210,210,{steps:18});
  await page.mouse.up();
  await wait(410);
  assert.deepEqual(await bounds("第二张"),observed.second);
  assert.doesNotMatch(await tree(),/关闭图片/);
  // A drag can hit the end before the second picture reaches the left edge.
  // Its dot must still be the dark, selected one.
  const dots = await Promise.all([1,2].map(async n => {
    const b = await bounds("转到第 "+n+" 张图片，共 2 张");
    return pixel(b.x+b.width/2,b.y+b.height/2);
  }));
  observed.dotsAfterDrag=dots;
  assert(dots[1][0]+50<dots[0][0],"drag should select second dot: "+dots);
  assert.equal(reads.length,4);
  await click("撤销");
  // Failed tiles are themselves clickable role=Button cards that merge the inner retry
  // IconButton's contentDescription (pre-existing structure, reproduced on 605d784).
  // Select the 3 leaf retry buttons (those without a nested button), not card wrappers.
  const leafRetry = page.getByRole("button",{name:/^重新加载 · /}).filter({hasNot: page.getByRole("button")});
  assert.equal(await leafRetry.count(),3);
  await click("重新加载 · 第一张");
  assert.equal(reads.length,4);
  await click("换源");
  assert.equal(reads.length,4);
  await click("授权");
  await wait(550);
  await shot("beta");
  assert.equal(reads.length,7);
  assert.match(await tree(),/beta · 分组 5 · 父级 0/);
  observed.squares = await Promise.all([bounds("第一张"),bounds("第二张")]);
  assert.equal(observed.squares[0].width,306);
  assert.equal(observed.squares[1].x-observed.squares[0].x,314);
  assert.doesNotMatch(await tree(),/转到第/);
  assert.deepEqual(await sample("第一张"),[254,175,49]);
  await click("@乙","link");
  await expect(/父级 0 · 点击 beta\/7\/8/);
  await click("第三张");
  await expect(/3 \/ 3/);
  await key("ArrowLeft");
  await expect(/2 \/ 3/);
  await key("ArrowRight");
  await expect(/3 \/ 3/);
  await key("ArrowRight");
  await expect(/1 \/ 3/);
  await click("上一张");
  await expect(/3 \/ 3/);
  await click("下一张");
  await expect(/1 \/ 3/);
  await click("放大");
  await expect(/150%/);
  await wait(350);
  observed.beforePan=await pixel(512,406);
  await key("ArrowRight");
  await expect(/1 \/ 3/);
  observed.afterPan=await pixel(512,406);
  assert.deepEqual(observed.beforePan,[254,175,49]);
  assert.deepEqual(observed.afterPan,[25,68,204]);
  await key("ArrowDown");
  assert.deepEqual(await pixel(512,406),observed.beforePan);
  await key("ArrowUp");
  assert.deepEqual(await pixel(512,406),observed.afterPan);
  await shot("pan");
  // Pan far away from center at 500%. Shrinking must clamp the translation
  // again so that even the right edge stays inside the fitted image.
  for (let i=0;i<3;i++) await click("放大");
  await expect(/500%/);
  for (let i=0;i<15;i++) await page.keyboard.press("ArrowRight");
  await wait(260);
  for (let i=0;i<3;i++) await click("缩小");
  await expect(/148%/);
  observed.afterShrink=await pixel(986,406);
  assert.deepEqual(observed.afterShrink,observed.beforePan);
  await expect(/1 \/ 3/);
  await shot("shrink");
  await key("Escape");
  await target("关闭图片").waitFor({state:"detached"});
  await key("Enter");
  await expect(/3 \/ 3/);
  await key("Escape");
  await target("关闭图片").waitFor({state:"detached"});
  await click("重置");
  await page.setViewportSize({width:380,height:560});
  await wait(400);
  assert.equal((await bounds("显示三张照片")).width,356);
  await click("显示三张照片");
  await wait(460);
  await shot("narrow");
  observed.narrow = await bounds("第一张");
  assert.equal(observed.narrow.width,151);
  assert.deepEqual([...reads].sort(),[...Object.keys(fixtures),"alpha.invalid/three.png"].sort());
  assert.match(await tree(),/父级 0/);
  const leases=await page.evaluate(()=>imagesSeen);
  assert(leases.length>0 && leases.every(i=>i.disposed===1));
  // Cold reload. Hold the actual runtime's three fetches until the owner
  // hides its content. The AbortSignal must reach each pending operation.
  await page.reload();
  await page.waitForFunction(()=>window.ktpaneReady,null,{timeout:30000});
  await expect(/alpha · 分组 5 · 父级 0/);
  await page.evaluate(()=>{
    const fetch=window.fetch.bind(window);
    window.pending={started:0,cancelled:0};
    window.fetch=(url,options)=>{
      if (!String(url).startsWith("https://alpha.invalid/")) return fetch(url,options);
      pending.started++;
      return new Promise((_,reject)=>options.signal.addEventListener("abort",()=>{
        pending.cancelled++;
        reject(options.signal.reason);
      },{once:true}));
    };
  });
  // Three toolbar buttons, the clickable container, then the reveal action.
  await page.mouse.click(2,2);
  for(let i=0;i<5;i++) await key("Tab");
  assert.equal(await page.evaluate(()=>window.pending.started),0);
  await key("Enter");
  await page.waitForFunction(()=>pending.started>=3);
  await expect(/父级 0/);
  await click("重置");
  await page.waitForFunction(()=>pending.cancelled>=3);
  const pending=await page.evaluate(()=>window.pending);
  assert.deepEqual(pending,{started:3,cancelled:3});
  assert.equal(await target("第一张").count(),0);
  assert.equal(reads.length,7);
  assert.deepEqual(errors,[]);
  assert.deepEqual(unexpected,[]);
  const report={reads,observed,errors,unexpected,leases:leases.length,pending};
  await writeFile(out+"/result.json",JSON.stringify(report,null,2));
  console.log(report);
} catch (e) {
  console.table(await page.evaluate(()=>window.imagesSeen));
  console.error({reads,observed,errors,unexpected,tree:await tree()});
  await shot("failed");
  throw e;
} finally { await browser.close() }
