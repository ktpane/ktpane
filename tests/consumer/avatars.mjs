// Fresh minimal CLI project containing only Avatars.kt. Never contact the suppliers.
import assert from "node:assert/strict";
import {mkdir, writeFile} from "node:fs/promises";
import {createRequire} from "node:module";
const {chromium} = createRequire(import.meta.url)("playwright");
const base = new URL(process.argv[2]);
assert.match(base.origin, /^http:\/\/(127\.0\.0\.1|localhost):\d+$/);
const out = process.env.WORKBENCH_OUT || "target/javatar/consumer/checks";
await mkdir(out, {recursive:true});
const browser = await chromium.launch();
const page = await browser.newPage({viewport:{width:1024,height:820}, serviceWorkers:"block"});
page.setDefaultTimeout(5500);
const reads = [], unexpected = [], errors = [], observed = {}, held = [];
const colors = {east:[226,59,77], west:[8,111,215]};
const tree = () => page.locator("body").ariaSnapshot();
const shot = name => page.screenshot({path:out+"/"+name+".png"});
const target = (name,role="button") => page.getByRole(role,{name,exact:typeof name==="string"}).first();
// Compose merges the image name with the trigger when a portrait is present.
const trigger = /^(林|库管员)$/;
async function expect(pattern,present=true) {
  for (let i=0;i<60;i++) {
    if (pattern.test(await tree())===present) return;
    await page.waitForTimeout(60);
  }
  throw Error("Expected "+pattern+" present="+present);
}
async function bounds(name,role) {
  const b=await target(name,role).boundingBox();
  assert(b?.width && b?.height, String(name));
  return b;
}
async function click(name,role) {
  const b = await bounds(name,role);
  await page.mouse.click(b.x+b.width/2,b.y+b.height/2,{delay:60});
}
// Inspect the rendered Compose canvas via screenshots, including its round clip.
async function pixels(clip,points) {
  const data = (await page.screenshot({clip})).toString("base64");
  return page.evaluate(async ({data,points}) => {
    const image = new Image();
    image.src = "data:image/png;base64,"+data;
    await image.decode();
    const canvas = document.createElement("canvas");
    canvas.width = image.width; canvas.height = image.height;
    const ctx = canvas.getContext("2d");
    ctx.drawImage(image,0,0);
    return points.map(([x,y])=>[...ctx.getImageData(x,y,1,1).data].slice(0,3));
  },{data,points});
}
async function face() {
  const b = await bounds(trigger);
  assert.equal(b.height,52);
  return pixels(b,[[26,26],[6,26],[46,26],[26,6],[26,46],[4,4]]);
}
async function crop(provider) {
  await expect(/button "林": 库管员/);
  const color = colors[provider];
  for(let i=0;i<40;i++) {
    const samples = await face();
    if (samples.slice(0,5).every(rgb=>rgb.every((v,c)=>v===color[c]))) {
      assert.notDeepEqual(samples[5],color,"outside round clip");
      observed[provider]=samples;
      return;
    }
    await page.waitForTimeout(70);
  }
  assert.fail("crop did not settle for "+provider+" "+JSON.stringify(await face()));
}
async function suggestions(shown) {
  await click(/查找库管员/,"textbox");
  const field = page.locator(".compose-backing-field");
  await field.waitFor({state:"attached"});
  if (shown) {
    // Replacing an entire @林 token with @ must start a new query. Treating it
    // as a deletion of the last character would erase the new trigger too.
    assert.equal(await field.textContent(),"@林");
    await page.keyboard.press("ControlOrMeta+a",{delay:35});
    await shot("replace-selection");
  }
  await page.keyboard.insertText("@");
  await expect(/text: "@"/);
  await expect(/list:[\s\S]*林.*east[\s\S]*林.*west/);
  await page.waitForTimeout(250);
  const rows = [];
  for (const provider of ["east","west"]) {
    const b = await page.getByRole("list").getByRole("button").nth(rows.length).boundingBox();
    assert(b?.width && b?.height,provider);
    // The first glyph is identical. Compare its left edge with and without
    // the leading 24dp portrait and the 8dp gap.
    const start = shown ? 39 : 7;
    const positions = Array.from({length:22*b.height},(_,n)=>[start+n%22,Math.floor(n/22)]);
    const [background,center,...data] = await pixels(b,[[4,b.height/2],[21,b.height/2],...positions]);
    const ink = positions.filter((_,i)=>data[i].some((v,c)=>Math.abs(v-background[c])>100));
    assert(ink.length>5,"missing candidate label "+provider);
    rows.push({x:Math.min(...ink.map(([x])=>x)),height:b.height,center});
  }
  await shot(shown?"with-faces":"without-faces");
  if (shown) await page.keyboard.press("ArrowDown");
  await page.keyboard.press("Enter");
  await expect(shown?/选择 west7/:/选择 east7/);
  await expect(/list:/,false);
  assert.equal(await field.textContent(),"@林");
  return rows;
}
try {
  page.on("pageerror",e=>errors.push(e.message));
  // The wings expose a Fit, FillBounds or off-centre crop even if the middle
  // pixel is correct. One picture is landscape and the other is portrait.
  const fixtures = await page.evaluate(colors=>Object.fromEntries(Object.entries(colors).map(([key,rgb])=>{
    const canvas = document.createElement("canvas");
    canvas.width=key==="east"?480:160;
    canvas.height=key==="east"?160:480;
    const ctx = canvas.getContext("2d");
    ctx.fillStyle="#ffcc00";
    ctx.fillRect(0,0,canvas.width,canvas.height);
    ctx.fillStyle="rgb("+rgb.join(",")+")";
    ctx.fillRect((canvas.width-160)/2,(canvas.height-160)/2,160,160);
    return [key,canvas.toDataURL().split(",")[1]];
  })),colors);
  await page.route("**/*",route=>{
    const url = new URL(route.request().url());
    if (url.origin===base.origin) return route.continue();
    const match = /^https:\/\/(east|west)\.invalid\/(ok|broken|slow)\.png$/.exec(url.href);
    if (!match) {
      unexpected.push(url.href);
      return route.abort();
    }
    const [,provider,file]=match;
    reads.push(provider+"/"+file);
    if(file==="slow") {
      held.push(route);
      return;
    }
    return route.fulfill({contentType:"image/png",headers:{"Access-Control-Allow-Origin":"*"},
      body:file==="broken"?Buffer.from("broken"):Buffer.from(fixtures[provider],"base64")});
  });
  // Observe actual cancellation by the runtime before releasing intercepted requests.
  await page.addInitScript(()=>{
    const fetch=window.fetch.bind(window);
    window.cancelled=[];
    window.fetch=(url,options)=>{
      if (String(url).endsWith("/slow.png")) options.signal.addEventListener("abort",()=>{
        window.cancelled.push(new URL(url).hostname);
      },{once:true});
      return fetch(url,options);
    };
  });
  await page.goto(base.href);
  await page.waitForFunction(()=>window.ktpaneReady,null,{timeout:30000});
  await expect(/库管员/);
  await crop("east");
  observed.shown=await bounds(trigger);
  const {x,y}=observed.shown;
  await page.mouse.move(x+26,y+26);
  await expect(/值班室 east/);
  assert.doesNotMatch(await tree(),/选择 打开/);
  await shot("hover");
  await page.mouse.move(2,2);
  await expect(/值班室/,false);
  await page.mouse.move(x+26,y+26);
  await expect(/值班室 east/);
  await page.mouse.click(x+26,y+26,{delay:60});
  await expect(/选择 打开 east/);
  await click("拒绝");
  await expect(/值班室/,false);
  await page.waitForTimeout(270);
  observed.deniedEast=await face();
  assert.notDeepEqual(observed.deniedEast[0],colors.east);
  await click("west","radio");
  await page.waitForTimeout(270);
  observed.deniedWest=await face();
  assert.notDeepEqual(observed.deniedWest,observed.deniedEast);
  assert.deepEqual(reads,["east/ok"],"revoked cache and denied cold origin");
  await click("破损");
  await page.waitForTimeout(420);
  assert.deepEqual(reads,["east/ok","west/broken"]);
  assert.deepEqual(await face(),observed.deniedWest,"bad bytes must use the same identity gradient");
  await click("正常");
  await crop("west");
  await shot("west");
  await click("慢速");
  await page.waitForTimeout(250);
  assert.equal(held.length,1);
  assert.notDeepEqual((await face())[0],colors.west);
  await click("east","radio");
  await page.waitForFunction(()=>cancelled.length===1);
  await page.waitForTimeout(250);
  assert.equal(held.length,2);
  await click("头像","switch");
  await page.waitForFunction(()=>cancelled.length===2);
  observed.cancelled=await page.evaluate(()=>cancelled);
  assert.deepEqual(observed.cancelled,["west.invalid","east.invalid"]);
  await expect(/button "库管员"/);
  observed.hidden=await bounds(trigger);
  assert.equal(observed.shown.width-observed.hidden.width,60);
  await click("正常");
  await click("west","radio");
  await click(trigger);
  await expect(/选择 打开 west/);
  await click("east","radio");
  observed.without=await suggestions(false);
  await click("头像","switch");
  await crop("east");
  observed.with=await suggestions(true);
  for (const [i,row] of observed.with.entries()) {
    assert.equal(row.x-observed.without[i].x,32);
    assert(row.height>observed.without[i].height);
  }
  assert.notDeepEqual(observed.with[0].center,observed.with[1].center);
  await page.keyboard.insertText(" @");
  await expect(/list:[\s\S]*林.*west/);
  await page.keyboard.press("Enter");
  await expect(/选择 east7/);
  await expect(/list:/,false);
  assert.equal(await page.locator(".compose-backing-field").textContent(),"@林 @林");
  assert.deepEqual(reads,["east/ok","west/broken","west/ok","west/slow","east/slow"]);
  assert.deepEqual(errors,[]);
  assert.deepEqual(unexpected,[]);
  const report={reads,observed,errors,unexpected};
  await writeFile(out+"/result.json",JSON.stringify(report,null,2));
  console.log(JSON.stringify(report));
} catch(e) {
  console.error({reads,observed,errors,unexpected,tree:await tree()});
  await shot("failed");
  throw e;
} finally {
  await browser.close();
}
