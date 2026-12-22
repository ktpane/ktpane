// Use Clips.kt as the sole App.kt in a new project. Serve ktpane web output
// on loopback. Chrome decodes real H.264/AAC. Only the HTTPS fixture is mocked.
import assert from "node:assert/strict";
import {execFileSync} from "node:child_process";
import {mkdir,readFile,writeFile} from "node:fs/promises";
import {createRequire} from "node:module";
import {fileURLToPath} from "node:url";

const {chromium}=createRequire(import.meta.url)("playwright");
const base=new URL(process.argv[2]);
assert.match(base.origin,/^http:\/\/127\.0\.0\.1:\d+$/);
const out=process.env.WORKBENCH_OUT || "target/jvideo/consumer/checks";
await mkdir(out,{recursive:true});
const clock=fileURLToPath(new URL("../../templates/showcase/web-static/media/clock.mp4",import.meta.url));
const wide=await readFile(clock);
const portrait=execFileSync("ffmpeg",["-loglevel","error","-i",clock,"-vf","transpose=1","-c:v","libx264",
  "-c:a","copy","-movflags","frag_keyframe+empty_moov","-f","mp4","pipe:1"]);
const browser=await chromium.launch({channel:"chrome"});
const page=await browser.newPage({viewport:{width:1024,height:820}});
page.setDefaultTimeout(10000);
const errors=[],requests=[],unexpected=[],observed={};
const tree=()=>page.locator("body").ariaSnapshot();
const wait=(ms=260)=>page.waitForTimeout(ms);
const shot=name=>page.screenshot({path:out+"/"+name+".png"});
const target=(name,role="button",index=0)=>page.getByRole(role,{name,exact:true}).nth(index);
async function bounds(name,role,index) {
  const b=await target(name,role,index).boundingBox({timeout:4500});
  assert(b?.width>0 && b.height>0,"Missing "+name);
  return b;
}
async function click(name,role,index,x=.5) {
  const b=await bounds(name,role,index);
  await page.mouse.click(b.x+b.width*x,b.y+b.height/2,{delay:50});
  await wait();
}
async function firstClip(name,role="button",x=.5) {
  const card=page.getByRole("button",{name:/a\.mp4/}).first();
  const b=await card.getByRole(role,{name,exact:true}).boundingBox({timeout:3000});
  const frame=await bounds("a.mp4","img");
  assert(b?.height>0 && b.y>=frame.y && b.y+b.height<=frame.y+frame.height,name+" outside first clip");
  await page.mouse.click(b.x+b.width*x,b.y+b.height/2,{delay:60});
  await wait();
}
const checkParent=async()=>assert.match(await tree(),/视频 3 · 父级 0/);
const state=()=>page.evaluate(()=>({
  players:window.slots?.map(({id,video:v,changes,disposed,requests,rejected,frames})=>({
    id,changes,disposed,requests,rejected,frames,ready:v.readyState,time:v.currentTime,paused:v.paused,
    speed:v.playbackRate,muted:v.muted,loop:v.loop,width:v.videoWidth,height:v.videoHeight
  })),
  urls:window.urls?.size,
}));
async function scroll(dy) {
  await page.mouse.move(155,320);
  await page.mouse.wheel(0,dy);
  await wait(620);
}
try {
  page.on("pageerror",e=>errors.push(e.message));
  await page.route("**/*",route=>{
    const url=new URL(route.request().url());
    if(url.origin===base.origin) return route.continue();
    if(url.origin!=="https://clips.invalid" || !/^\/[abc]\.mp4$/.test(url.pathname)) {
      unexpected.push(url.href);
      return route.abort();
    }
    requests.push(url.pathname);
    return route.fulfill({contentType:"video/mp4",headers:{"Access-Control-Allow-Origin":"*"},
      body:url.pathname==="/c.mp4"?portrait:wide});
  });
  await page.goto(base.href);
  await page.waitForFunction(()=>window.ktpaneReady,null,{timeout:30000});
  await page.evaluate(async()=>{
    const bridge=await window.ktpaneMedia();
    const create=document.createElement.bind(document);
    const start=HTMLMediaElement.prototype.play;
    window.slots=[];
    window.urls=new Set();
    window.denyNext=false;
    const make=URL.createObjectURL.bind(URL),revoke=URL.revokeObjectURL.bind(URL);
    URL.createObjectURL=o=>{
      const url=make(o);
      if(o instanceof Blob && o.type.startsWith("video/")) urls.add(url);
      return url;
    };
    URL.revokeObjectURL=url=>{urls.delete(url);revoke(url)};
    let lastVideo;
    document.createElement=(name,...args)=>{
      const node=create(name,...args);
      if(name==="video") lastVideo=node;
      return node;
    };
    window.ktpaneMedia=async()=>({...bridge,openVideo(source,frame,...args) {
      const slot={id:new URL(source).pathname,changes:[],disposed:0,frames:0,requests:0,rejected:0};
      const player=bridge.openVideo(source,data=>{slot.frames++;frame(data)},...args);
      slot.video=lastVideo;
      slots.push(slot);
      slot.video.play=function(){
        slot.requests++;
        if (window.denyNext) {
          window.denyNext=false;
          slot.rejected++;
          return Promise.reject(new DOMException("blocked","NotAllowedError"));
        }
        return start.call(this);
      };
      const update=player.update,dispose=player.dispose;
      player.update=(...args)=>{slot.changes.push(args);update(...args)};
      player.dispose=()=>{slot.disposed++;dispose()};
      return player;
    }});
  });
  await target("挂载").waitFor({state:"attached"});
  await checkParent();
  assert.deepEqual(requests,[]);
  await click("挂载");
  await page.waitForFunction(()=>slots.length===3 && slots[0].frames && slots[1].frames);
  await wait(470);
  observed.initial=await state();
  await shot("mounted");
  assert.deepEqual([...requests].sort(),["/a.mp4","/b.mp4"]);
  const [a,b,c]=observed.initial.players;
  assert(a.muted && a.paused && b.paused && c.paused);
  assert.deepEqual(a.changes.at(-1),[true,true,false,false]);
  assert.deepEqual(b.changes.at(-1),[false,true,false,false]);
  assert.deepEqual(c.changes.at(-1),[false,false,false,false]);
  observed.landscape=await bounds("a.mp4","img");
  assert.equal(observed.landscape.width,640);
  assert.equal(observed.landscape.height,360);
  await click("循环");
  await click("自动");
  await page.waitForFunction(()=>slots[0].video.currentTime>.18);
  assert(await page.evaluate(()=>slots[1].requests===0 && slots[0].video.loop));
  // Losing complete visibility pauses once, including after manual play.
  // A fresh manual play while clipped survives an unrelated loop change.
  await scroll(48);
  observed.autoPartial=await state();
  assert.deepEqual(observed.autoPartial.players[0].changes.at(-1),[false,true,true,true]);
  assert(observed.autoPartial.players[0].paused);
  await scroll(-48);
  await page.waitForFunction(()=>!slots[0].video.paused);
  await click("手动");
  await page.mouse.move(120,200,{steps:8});
  await wait(240);
  await firstClip("暂停");
  await firstClip("播放");
  await page.waitForFunction(()=>!slots[0].video.paused);
  await scroll(48);
  observed.manualPartial=await state();
  assert.deepEqual(observed.manualPartial.players[0].changes.at(-1),[false,true,false,true]);
  assert(observed.manualPartial.players[0].paused);
  await page.mouse.click(150,155,{delay:60});
  await page.waitForFunction(()=>!slots[0].video.paused);
  await click("单次");
  assert(await page.evaluate(()=>!slots[0].video.paused && !slots[0].video.loop));
  await scroll(-48);
  await click("循环");
  await click("自动");
  await page.mouse.move(90,320,{steps:8});
  await wait();
  await firstClip("开启声音");
  await page.waitForFunction(()=>!slots[0].video.muted);
  await firstClip("静音");
  await page.waitForFunction(()=>slots[0].video.muted);
  await firstClip("1×");
  // Keep the anchored speed picker alive past the playing control timeout.
  await wait(2600);
  assert.match(await tree(),/播放速度/);
  await shot("speed");
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("Enter");
  await page.waitForFunction(()=>slots[0].video.playbackRate===1.25);
  await wait(360);
  await firstClip("视频进度","slider",.93);
  await page.waitForFunction(()=>slots[0].video.currentTime>5.1);
  await page.waitForFunction(()=>slots[0].video.currentTime<1 && !slots[0].video.paused);
  // B is clipped by the nested scroll container. Manual play can take over,
  // while keeping the first player's source, frame and clock for later use.
  await page.mouse.click(152,545,{delay:60});
  await page.waitForFunction(()=>!slots[1].video.paused && slots[1].video.currentTime>.15);
  observed.handoff=await state();
  const previous=observed.handoff.players[0];
  assert(previous.paused && previous.ready>=2 && previous.frames>2 && previous.disposed===0);
  await wait(300);
  assert.equal(await page.evaluate(()=>slots[0].video.currentTime),previous.time);
  await checkParent();
  await scroll(372);
  await page.waitForFunction(()=>slots[2].frames>0);
  await wait(420);
  observed.partial=await state();
  assert.deepEqual(observed.partial.players[2].changes.at(-1),[false,true,true,true]);
  assert.equal(observed.partial.players[2].requests,0);
  await scroll(372);
  await page.waitForFunction(()=>slots[2].video.currentTime>.1);
  observed.portrait=await bounds("c.mp4","img");
  assert.equal(observed.portrait.width,323);
  assert.equal(observed.portrait.height,574);
  await shot("portrait");
  assert(await page.evaluate(()=>slots[1].video.paused && slots[2].video.loop));
  await wait(2780);
  await target("暂停").waitFor({state:"detached"});
  await shot("idle");
  await page.mouse.move(160,335,{steps:4});
  await target("暂停").waitFor({state:"attached"});
  await wait(180);
  await shot("restored");
  observed.idleRestored=true;
  await scroll(740);
  await page.waitForFunction(()=>slots.every(s=>s.video.paused));
  await checkParent();
  await click("卸载");
  await page.waitForFunction(()=>slots.every(s=>s.disposed===1) && !urls.size);
  await page.setViewportSize({width:360,height:340});
  await wait(360);
  await page.evaluate(()=>window.denyNext=true);
  await click("挂载");
  await page.waitForFunction(()=>slots[3]?.rejected===1);
  await wait(360);
  await shot("blocked-auto");
  assert.doesNotMatch(await tree(),/重新载入|重试 a\.mp4/);
  assert(await page.evaluate(()=>slots[3].frames>0 && slots[3].video.paused));
  observed.short=await bounds("a.mp4","img");
  assert.equal(observed.short.width,336);
  assert.equal(observed.short.height,189);
  await firstClip("播放");
  await page.waitForFunction(()=>slots[3].video.currentTime>.1);
  await firstClip("暂停");
  await page.waitForFunction(()=>slots[3].video.paused);
  await page.evaluate(()=>window.denyNext=true);
  await firstClip("播放");
  await target("重试 a.mp4").waitFor({state:"attached"});
  await page.waitForFunction(()=>slots[3].disposed===1 && !slots[3].video.getAttribute("src"));
  assert.match(await tree(),/播放被拒绝或格式不受支持/);
  assert.doesNotMatch(await tree(),/重新载入/);
  observed.customFailure=await state();
  assert.equal(observed.customFailure.players.length,6);
  assert.equal(observed.customFailure.players[3].rejected,2);
  assert.equal(observed.customFailure.players[4].disposed,0);
  await shot("blocked-manual");
  await click("重试 a.mp4");
  await page.waitForFunction(()=>slots[6]?.id==="/a.mp4" && slots[6].video.currentTime>.1);
  observed.recovered=await state();
  assert(observed.recovered.players[6].frames>0 && !observed.recovered.players[6].paused);
  await target("重试 a.mp4").waitFor({state:"detached"});
  await checkParent();
  await shot("recovered");
  await click("卸载");
  await page.waitForFunction(()=>!urls.size);
  const count=requests.length;
  await click("撤权");
  await click("挂载");
  await target("重新载入").waitFor({state:"attached"});
  assert.doesNotMatch(await tree(),/重试 a\.mp4/);
  await shot("default-failure");
  assert.equal(requests.length,count);
  await checkParent();
  await click("卸载");
  await page.waitForFunction(()=>slots.every(s=>s.disposed===1 && !s.video.getAttribute("src")));
  assert.equal(await page.locator("video").count(),0);
  assert.deepEqual(errors,[]);
  assert.deepEqual(unexpected,[]);
  const final=await state();
  assert.equal(final.urls,0);
  const report={observed,requests,final,errors,unexpected};
  await writeFile(out+"/result.json",JSON.stringify(report,null,2));
  console.log({requests,players:final.players.length,urls:final.urls,errors,unexpected});
} catch(e) {
  console.log(await tree(),JSON.stringify(await state()),requests,errors);
  await shot("failed");
  throw e;
} finally {await browser.close()}
