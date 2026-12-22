import {createRequire} from 'node:module';
import assert from 'node:assert/strict';
import {readFileSync,mkdirSync,writeFileSync} from 'node:fs';
const {chromium}=createRequire(import.meta.url)('playwright');
const out=process.env.WORKBENCH_OUT||'target/a3/media';
mkdirSync(out,{recursive:true});
const base=new URL(process.argv[2]);
assert.equal(base.hostname,'127.0.0.1');
base.search="?page=media";
const browser=await chromium.launch({channel:'chrome'});
const page=await browser.newPage({viewport:{width:960,height:680}});
page.setDefaultTimeout(5000);
const snapshot=()=>page.locator("body").ariaSnapshot();
const errors=[];
page.on('pageerror',e=>errors.push(e.message));
page.on('console',m=>{if(m.type()==='error') console.log('console',m.text().slice(0,160))});
const shot=name=>page.screenshot({path:out+'/'+name+'.png'});
const click=async name=>{
  const b=await page.getByText(name,{exact:true}).first().boundingBox();
  assert(b,name);
  await page.mouse.click(b.x+b.width/2,b.y+b.height/2,{delay:60});
  await page.waitForTimeout(350);
};
try {
  await page.addInitScript(()=>{
    const make=document.createElement.bind(document);
    window.seen=[];
    document.createElement=(tag,...args)=>{
      const el=make(tag,...args);
      if(tag==='video') {
        window.latest=el;
        for (const key of ['playing','pause','ended','error','seeked']) {
          el.addEventListener(key,()=>seen.push([key,el.currentTime]));
        }
      }
      return el;
    };
  });
  await page.goto(base.href);
  await page.waitForFunction(()=>!!window.ktpaneReady);
  await page.waitForTimeout(800);
  console.log((await snapshot()).slice(0,800));
  await shot('album');
  const code=readFileSync(new URL('media-preview.mjs',import.meta.url),'utf8').split('if(window.__TAURI__')[0].replace('export async function','async function');
  const metrics=await page.evaluate('('+code+')()');
  console.log(metrics);
  await page.mouse.click(334,98,{delay:70});
  await page.waitForTimeout(450);
  await shot('second');
  assert.match(await snapshot(),/2 \/ 3/);
  await click('放大');
  assert.match(await snapshot(),/150%/);
  await page.mouse.move(450,290);
  await page.mouse.down();
  await page.mouse.move(350,340,{steps:8});
  await page.mouse.up();
  await shot('zoom');
  await page.keyboard.press("ArrowRight");
  await page.waitForTimeout(400);
  assert.match(await snapshot(),/3 \/ 3/);
  await page.keyboard.press("Escape");
  await page.waitForTimeout(400);
  assert.doesNotMatch(await snapshot(),/3 \/ 3/);
  await click('播放样片');
  await shot('clip');
  await page.waitForFunction(()=>latest?.readyState>=2);
  const play=await page.getByRole('button',{name:'播放',exact:true}).boundingBox();
  const press=async()=>page.mouse.click(play.x+play.width/2,play.y+play.height/2,{delay:70});
  await press();
  await page.waitForFunction(()=>latest?.currentTime>0.15 && !latest.paused);
  await page.waitForTimeout(500);
  await shot('playing');
  await press();
  await page.waitForFunction(()=>latest?.paused);
  const scrub=await page.getByRole('slider',{name:'视频进度'}).first().boundingBox();
  await page.mouse.click(scrub.x+scrub.width*.7,scrub.y+scrub.height/2,{delay:70});
  await page.waitForFunction(()=>latest?.currentTime>3.5 && latest.currentTime<5.5);
  await shot('seek');
  console.log(await page.evaluate(()=>seen.slice(-5)));
  await click('关闭视频');
  await page.waitForFunction(()=>latest?.getAttribute('src')===null);
  await page.getByRole('dialog').waitFor({state:'detached'});
  assert.equal(await page.locator('video').count(),0);
  assert.deepEqual(errors,[]);
  writeFileSync(out+'/viewer.json',JSON.stringify({metrics,errors},null,2));
} catch(e){
  await shot('failed');
  console.log(errors,(await snapshot()).slice(-880));
  throw e;
} finally {await browser.close()}
