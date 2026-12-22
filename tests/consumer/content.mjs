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
    await expect(/版本 (?!646 )\d+ \/ 646/);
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
  const search = async term => {
    await click("textbox","搜索表情");
    await key("ControlOrMeta+a"); await key("Backspace");
    if (term) await page.keyboard.insertText(term);
    await wait();
  };
  await search("woman technologist");
  await expect(/女程序员/);
  await key("ArrowDown"); await key("Enter");
  await expect(/选择 👩🏽‍💻/);
  await search("中国");
  await expect(/旗: 中国/);
  await key("Enter");
  await expect(/选择 🇨🇳/);
  await search("");
  await click("menu","全部");
  await press("最近使用");
  await expect(/🇨🇳[\s\S]*👩🏽‍💻/);
  await click("menu","所有肤色");
  await press(/🏽 中等$/);
  await expect(/menu "🏽 中等"[\s\S]*女程序员/);
  const list=page.getByRole("list").first();
  await list.getByRole("button",{name:/🇨🇳/}).waitFor({state:"detached",timeout:4000});
  assert.equal(await list.getByRole("button",{name:/女程序员/}).count(),1);
  await click("menu","最近使用");
  const lastOption=page.getByRole("button",{name:"自定义",exact:true}).last();
  for (let i=0;i<12;i++) {
    const box=await lastOption.boundingBox({timeout:3500});
    if (box && box.height>25 && box.y>=80 && box.y<339) break;
    await page.mouse.move(104,294); await page.mouse.wheel(0,100); await wait(200);
  }
  await press("自定义");
  await expect(/menu "自定义"[\s\S]*route-b/);
  const pack = await list.getByRole("button").first().boundingBox({timeout:3500});
  assert(pack?.width && pack.height);
  await page.mouse.click(pack.x + pack.width/2, pack.y + pack.height/2, {delay:50});
  await expect(/选择 route-b:pin:/);
  await press("切换主题");
  await wait();
  assert.notEqual(digest(await crop(406,90,675,166)),complete);
  assert.deepEqual(errors,[]);
  assert.deepEqual(external,[]);
  console.log({markdown:complete,code:code.length,emoji:true,links:7,parent:0,external,errors});
} finally {await browser.close()}
