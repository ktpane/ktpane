// A3-04,06,07. Use a blank project with Media.kt, the three sample files and the production runtime.
import {createRequire} from 'node:module';
import assert from 'node:assert/strict';
import {mkdir,writeFile} from 'node:fs/promises';
const {chromium}=createRequire(import.meta.url)('playwright');
const base=new URL(process.argv[2]);
const out=process.env.WORKBENCH_OUT || "target/a3/optics-evidence";
assert.equal(base.hostname,'127.0.0.1');
await mkdir(out,{recursive:true});
const browser=await chromium.launch({channel:"chrome"});
const errors=[], records=[];
try {
  const page=await browser.newPage({viewport:{width:960,height:680}});
  page.setDefaultTimeout(15000);
  page.on('pageerror',e=>errors.push(e.message));
  await page.addInitScript(()=>{
    const create=document.createElement.bind(document);
    window.counters={video:0,urls:0};
    const make=URL.createObjectURL.bind(URL), revoke=URL.revokeObjectURL.bind(URL);
    const ids=new Set();
    URL.createObjectURL=(o)=>{
      const id=make(o);
      if (o instanceof Blob && /^(video|image)\//.test(o.type)) ids.add(id);
      counters.urls=ids.size;
      return id;
    };
    URL.revokeObjectURL=id=>{ids.delete(id);counters.urls=ids.size;revoke(id)};
    document.createElement=(tag,...args)=>{
      const el=create(tag,...args);
      if(tag==='video') {
        window.decoder=el;
        counters.video++;
      }
      return el;
    };
  });
  const click=async name=>{
    const b=await page.getByRole("button",{name,exact:true}).first().boundingBox();
    assert(b?.width>0 && b?.height>0,name);
    await page.mouse.click(b.x+b.width/2,b.y+b.height/2,{delay:70});
    return b;
  };
  await page.goto(base.href);
  await page.waitForFunction(()=>window.ktpaneReady&&window.decoder?.readyState>=2);
  await page.waitForTimeout(550);
  await click("播放");
  await page.waitForFunction(()=>decoder.currentTime>.1&&!decoder.paused);
  const video=await page.getByRole("img",{name:"采样时钟"}).boundingBox();
  await click("检查叠层");
  await page.waitForTimeout(360);
  const upper=await page.getByRole("button",{name:"确认命中"}).boundingBox();
  const x=upper.x+upper.width/2,y=upper.y+upper.height/2;
  assert(x>=video.x && x<video.x+video.width && y>=video.y && y<video.y+video.height);
  const initial=await page.evaluate(()=>decoder.currentTime);
  await page.screenshot({path:out+"/overlay.png"});
  await page.waitForFunction(t=>decoder.currentTime>t+.15,initial);
  await page.mouse.click(x,y,{delay:60});
  await page.getByText("已确认 1 次").first().waitFor({state:'attached'});
  await page.waitForTimeout(500);
  assert.equal(await page.locator("video").count(),0);
  records.push({video,upper,x,y});
  await page.mouse.move(540,425);
  await page.mouse.wheel(0,950);
  await page.waitForFunction(()=>decoder.paused);
  const t=await page.evaluate(()=>decoder.currentTime);
  assert(t<5.9,"clip ended before scroll");
  await page.waitForTimeout(300);
  assert.equal(await page.evaluate(()=>decoder.currentTime),t);
  await page.mouse.wheel(0,-1500);
  await page.waitForTimeout(650);
  for(let i=0;i<20;i++){
    const name="试样 "+((i+1)%2);
    await click("切换图片");
    await page.getByRole('img',{name,exact:true}).waitFor({state:'attached'});
    if (i%5===0) await page.screenshot({path:out+'/sample-'+i+'.png'});
  }
  for(let i=0;i<20;i++){
    await click("挂载或释放");
    await page.waitForFunction(()=>decoder.getAttribute('src')===null && counters.urls===0);
    if(i!==19){
      await click("挂载或释放");
      await page.waitForFunction(()=>decoder.readyState>=2);
    }
  }
  const result=await page.evaluate(()=>counters);
  assert.equal(result.urls,0);
  assert.equal(result.video,20);
  assert.deepEqual(errors,[]);
  const report={records,result,pausedAt:t,swaps:20,errors};
  console.log(report);
  await writeFile(out+"/result.json",JSON.stringify(report,null,2));
} finally {await browser.close()}
