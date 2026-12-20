// Diagnostic only. An injected DOM video is deliberately placed over CMP content.
import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { execFileSync } from "node:child_process";
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
const { chromium } = createRequire(import.meta.url)("playwright");
const origin = new URL(process.argv[2]).origin;
assert.match(origin, /^http:\/\/127\.0\.0\.1:\d+$/);
const out = resolve(process.env.WORKBENCH_OUT || "target/a2/media");
mkdirSync(out, { recursive: true });
const file = resolve(out, "two-colors.webm");
execFileSync("ffmpeg", ["-v","error","-y","-f","lavfi","-i","color=red:s=160x90:r=12:d=1",
  "-f","lavfi","-i","color=blue:s=160x90:r=12:d=1","-filter_complex","[0:v][1:v]concat=n=2:v=1:a=0",
  "-an","-c:v","libvpx","-g","1","-threads","1",file]);
const browser = await chromium.launch();
try {
  const page = await browser.newPage({viewport:{width:1024,height:820}});
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.route("**/*", route => new URL(route.request().url()).origin === origin ? route.continue() : route.abort());
  await page.goto(origin + "/?page=compose");
  await page.waitForFunction(() => window.ktpaneReady);
  const box = await page.getByRole("textbox").first().boundingBox();
  await page.mouse.click(box.x+12,box.y+14,{delay:75});
  await page.locator(".compose-backing-field").waitFor({state:"attached"});
  await page.keyboard.insertText("@");
  const choice = page.getByRole("button",{name:"小满",exact:true}).first();
  await choice.waitFor({state:"visible"});
  await page.waitForTimeout(240);
  const button = await choice.boundingBox();
  const x = Math.round(button.x+button.width/2), y = Math.round(button.y+button.height/2);
  await page.screenshot({path:resolve(out,"popup.png")});
  const playback = await page.evaluate(async ({x,y,bytes}) => {
    const v = document.createElement("video");
    v.id = "surface-probe";
    Object.assign(v.style,{position:"fixed",left:(x-80)+"px",top:(y-45)+"px",width:"160px",height:"90px",zIndex:"9999"});
    v.muted = true;
    document.body.append(v);
    const c = document.createElement("canvas").getContext("2d");
    const sample = () => {
      c.drawImage(v,0,0,1,1);
      return {time:v.currentTime,rgb:[...c.getImageData(0,0,1,1).data].slice(0,3)};
    };
    const url = URL.createObjectURL(new Blob([Uint8Array.from(atob(bytes), ch=>ch.charCodeAt(0))],{type:"video/webm"}));
    let count=0;
    v.onclick=()=>count++;
    const start=performance.now();
    v.src=url;
    const frames=[];
    const seen=new Promise(resolve=>{
      function next(_,info) {
        frames.push({media:info.mediaTime, wall:Math.round(performance.now()-start),frame:info.presentedFrames});
        if(frames.length<4) v.requestVideoFrameCallback(next);
        else resolve();
      }
      v.requestVideoFrameCallback(next);
    });
    await v.play();
    await Promise.race([seen,new Promise((_,reject)=>setTimeout(()=>reject(Error("No frame progression")),4000))]);
    v.pause();
    const paused=[sample()];
    await new Promise(done=>setTimeout(done,240));
    paused.push(sample());
    const seeks=[];
    for (const target of [0.1,1.6,0.25,1.75]) {
      const done=new Promise(resolve=>v.addEventListener("seeked",resolve,{once:true}));
      v.currentTime=target;
      await done;
      seeks.push({target,...sample()});
    }
    const slider = document.createElement("input");
    Object.assign(slider,{type:"range",min:"0",max:"2",step:"0.01",value:"1.75"});
    Object.assign(slider.style,{position:"fixed",left:"32px",top:"24px",margin:"0",width:"240px",height:"24px",zIndex:"9999"});
    document.body.append(slider);
    let changes = 0;
    slider.oninput=()=>{ changes++; v.currentTime = slider.valueAsNumber; };
    window.disposeSurfaceProbe=()=>{
      const drag={changes,target:slider.valueAsNumber,...sample()};
      slider.oninput=null;
      slider.remove();
      v.pause();
      v.removeAttribute("src");
      v.load();
      v.onclick=null;
      v.remove();
      URL.revokeObjectURL(url);
      return {count,drag,active:document.querySelectorAll("video").length,paused:v.paused,ready:v.readyState};
    };
    return {duration:v.duration,frames,paused,seeks,blocked:document.elementFromPoint(x,y)===v};
  },{x,y,bytes:readFileSync(file,"base64")});
  assert.equal(playback.duration,2);
  assert(playback.frames.every((f,i,a)=>!i||f.media>a[i-1].media));
  assert.deepEqual(playback.paused[0],playback.paused[1]);
  for(const {target,time,rgb} of playback.seeks) {
    assert(Math.abs(time-target)<1/12);
    assert(target<1?rgb[0]>225 && rgb[2]<24:rgb[2]>225 && rgb[0]<24);
  }
  await page.screenshot({path:resolve(out,"overlay.png")});
  await page.mouse.click(x,y,{delay:70});
  await page.mouse.move(236,36);
  await page.mouse.down();
  await page.mouse.move(96,36,{steps:7});
  await page.mouse.up();
  await page.waitForFunction(()=>!document.querySelector("#surface-probe").seeking);
  const release=await page.evaluate(()=>window.disposeSurfaceProbe());
  const {drag}=release;
  assert(drag.changes>=2 && drag.target<1 && Math.abs(drag.time-drag.target)<1/12 && drag.rgb[0]>225);
  assert(playback.blocked && release.count===1 && release.active===0 && release.paused && !release.ready);
  // Reopen after the foreign DOM click took focus. Repeat the hit on the same CMP button.
  await page.mouse.click(box.x+12,box.y+14,{delay:75});
  await page.keyboard.press("ControlOrMeta+a");
  await page.keyboard.insertText("@");
  await choice.waitFor({state:"visible",timeout:3500});
  await page.waitForTimeout(250);
  await page.mouse.click(x,y,{delay:70});
  await page.waitForTimeout(350);
  const picked=(await page.locator("body").ariaSnapshot()).includes("people/local");
  const result={browser:browser.version(),...playback,x,y,release,picked,errors};
  writeFileSync(resolve(out,"probe.json"),JSON.stringify(result,null,2));
  console.log(JSON.stringify(result));
  assert(picked);
  assert.deepEqual(errors,[]);
} finally { await browser.close(); }
