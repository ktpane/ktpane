import {createRequire} from 'node:module';
import assert from 'node:assert/strict';
const {chromium} = createRequire(import.meta.url)('playwright');
const app = new URL(process.argv[2]);
assert.equal(app.hostname,'127.0.0.1');
const browser = await chromium.launch();
try {
  const page = await browser.newPage();
  page.on('pageerror',e=>console.error(e));
  await page.addInitScript(()=>{
    const hosts = new Map();
    window.counts = {active:0,started:0,closed:0};
    window.__TAURI__ = {core:{
      Channel:class { constructor(callback){this.onmessage=callback} },
      async invoke(method,{owner,generation,channel,payload}){
        const key = [owner,generation].join('/');
        if(method==='stop_sensor'){
          if(!hosts.has(key)) throw Error('unregistered');
          hosts.get(key).onmessage('999');
          hosts.delete(key);
          counts.closed++;
          counts.active--;
          return;
        }
        if(method!=='listen_sensor'||owner==='bad') throw Error('denied');
        for(const v of [0,2,3,1,1,3]) channel.onmessage(String(Number(payload)+v));
        if(generation%2===0) await new Promise(r=>setTimeout(r,35));
        hosts.set(key,channel);
        counts.started++;
        counts.active++;
      }
    }};
  });
  await page.goto(app.href);
  await page.getByText('PASS · 1200 events · 1 rejection').first().waitFor({state:'attached',timeout:15000});
  const result = await page.evaluate(()=>counts);
  assert.deepEqual(result,{active:0,started:200,closed:200});
  console.log(result);
} finally {await browser.close()}
