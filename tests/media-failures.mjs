// Use the production transport with a real decoder. Delay only A's response,
// not its cancellation signal, so a late response can expose an ownership bug.
import assert from 'node:assert/strict';
import {createRequire} from 'node:module';
const {chromium}=createRequire(import.meta.url)('playwright');
const base=new URL(process.argv[2]);
assert.equal(base.hostname,'127.0.0.1');
base.search='?page=media';
const browser=await chromium.launch({channel:'chrome'});
try {
  const page=await browser.newPage();
  const errors=[];
  page.on('pageerror',e=>errors.push(e.message));
  await page.goto(base.href);
  await page.waitForFunction(()=>window.ktpaneReady);
  const result=await page.evaluate(async()=>{
    const api=await window.ktpaneMedia();
    const wait=ms=>new Promise(done=>setTimeout(done,ms));
    const until=async (fn,label)=>{
      for(let i=0;i<250;i++){ if(fn()) return; await wait(30); }
      throw Error(label);
    };
    const originalFetch=window.fetch.bind(window);
    const originalPlay=HTMLMediaElement.prototype.play;
    const clip=await (await originalFetch('media/clock.mp4')).blob();
    const previous=[],beforeSwitch=[],failures=[],owned=[],frames=[];
    const watch=(src,paint,state,error)=>{
      const player=api.decoder(src,paint,state,error);
      owned.push(player);
      return player;
    };
    try {
      for(const fault of ['late-data','late-error']){
        let release;
        window.fetch=(url,opts)=>String(url).endsWith('?delayed')
          ?new Promise((resolve,reject)=>{
             release=()=>fault==='late-data'?resolve(new Response(clip)):reject(Error('offline'));
           })
          :originalFetch(url,opts);
        let superseded=false;
        const report=type=>(...args)=>(superseded?previous:beforeSwitch).push(
          [fault,type,...(type==='status'?args:[])]);
        const old=watch('media/clock.mp4?delayed',report('frame'),report('status'),report('error'));
        await until(()=>release,'missing old request');
        let count=0,position=0,playing=false;
        superseded=true;
        const active=watch('media/clock.mp4',()=>count++,(time,_,running)=>{
          position=time; playing=running;
        },e=>failures.push(e));
        await until(()=>count>0,'new source did not load');
        active.play();
        await until(()=>playing&&position>.1,'new source did not start');
        const before=position;
        release();
        old.dispose();
        await until(()=>playing&&position>before+.25,'late event stopped playback');
        frames.push(count);
        active.dispose();
      }
      window.fetch=originalFetch;
      let loaded=false,playing=false;
      const rejected=[];
      const player=watch('media/clock.mp4',()=>loaded=true,(_t,_d,running)=>playing=running,
        e=>rejected.push(e));
      await until(()=>loaded,'no policy fixture');
      HTMLMediaElement.prototype.play=()=>Promise.reject(new DOMException('blocked','NotAllowedError'));
      player.play();
      await until(()=>rejected.length,'missing explicit playback error');
      if(playing) throw Error('false playing state');
      HTMLMediaElement.prototype.play=originalPlay;
      player.play();
      await until(()=>playing,'allowed retry did not start');
      player.dispose();
      const bad=[];
      window.fetch=async()=>new Response(clip,{headers:{'Content-Type':'application/pdf'}});
      const invalid=watch('media/clock.mp4',()=>failures.push('accepted PDF'),()=>{},e=>bad.push(e));
      await until(()=>bad.length,'wrong MIME was accepted');
      invalid.dispose();
      return {previous,beforeSwitch,failures,frames,rejected,recovered:playing,bad};
    } finally {
      HTMLMediaElement.prototype.play=originalPlay;
      window.fetch=originalFetch;
      for(const p of owned) p.dispose();
    }
  });
  assert.deepEqual(errors,[]);
  assert.deepEqual(result.previous,[]);
  assert(result.beforeSwitch.every(([,type,position,,running])=>type==='status'&&!position&&!running));
  assert.deepEqual(result.failures,[]);
  assert.equal(result.rejected.length,1);
  assert.match(result.rejected[0],/拒绝/);
  assert.deepEqual(result.bad,['文件类型错误']);
  assert.equal(result.recovered,true);
  assert.equal(result.frames.length,2);
  assert(result.frames.every(n=>n>1));
  console.log(JSON.stringify(result));
} finally { await browser.close(); }
