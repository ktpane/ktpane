// Exercise real resource turnover alongside a separate idle page. Local origin only.
import {createRequire} from 'node:module';
import assert from 'node:assert/strict';
const {chromium}=createRequire(import.meta.url)('playwright');
const url=new URL(process.argv[2]);
assert.equal(url.hostname,"127.0.0.1");
url.search="?page=media";
const duration=Number(process.argv[3]??1800)*1000;
assert(duration>0);
const browser=await chromium.launch({channel:"chrome"});
try {
  const pages=await Promise.all([browser.newPage(),browser.newPage()]);
  const clients=[];
  const errors=[];
  for(const p of pages) {
    p.on('pageerror',e=>errors.push(e.message));
    await p.goto(url.href);
    await p.waitForFunction(()=>!!window.ktpaneReady);
    const c=await p.context().newCDPSession(p);
    await c.send('Performance.enable');
    clients.push(c);
  }
  const start=Date.now();
  let iteration=0;
  do {
    await pages[1].evaluate(async i=>{
      const api=await window.ktpaneMedia();
      const f=await (await fetch("media/"+(i%3)+".jpg")).blob();
      const ref=api.lease(new File([f],"local.jpg",{type:"image/jpeg"}));
      const request=api.acquire(ref.url,300);
      try {if (!(await request.ready).length) throw Error("no pixels");}
      finally {request.dispose();api.release(ref.id)}
    },iteration);
    if (iteration%15===0 || Date.now()-start>=duration) {
      const measures=[];
      for(const c of clients) {
        const {metrics}=await c.send("Performance.getMetrics");
        measures.push(Object.fromEntries(metrics.filter(x=>['Nodes','Documents','JSEventListeners','JSHeapUsedSize','TaskDuration'].includes(x.name)).map(x=>[x.name,x.value])));
      }
      console.log(JSON.stringify({iteration,ms:Date.now()-start,idle:measures[0],active:measures[1],errors}));
    }
    iteration++;
    if (Date.now()-start>=duration) break;
    await new Promise(r=>setTimeout(r,2000));
  } while(true);
  assert.deepEqual(errors,[]);
} finally {await browser.close()}
