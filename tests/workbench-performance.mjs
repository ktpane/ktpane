// A16. Input events and Chromium compositor timestamps share wall-clock epoch.
// Decode *after* the interaction. Never use a DOM event, rAF or a changing
// caret as evidence that the requested panel actually appeared.
import assert from "node:assert/strict";

function stats(values) {
  const xs = values.filter(Number.isFinite).sort((a,b)=>a-b);
  const quantile = n => xs.length ? +xs[Math.ceil(xs.length*n)-1].toFixed(2) : null;
  return {n:xs.length,p50:quantile(.50),p95:quantile(.95),max:quantile(1)};
}

async function visible({frames, rect}) {
  const c = document.createElement("canvas");
  const [x,y,w,h] = rect;
  c.width = w;
  c.height = h;
  const ctx = c.getContext("2d",{willReadFrequently:true});
  const diff = (a,b) => {
    let count = 0;
    for(let i=0;i<a.length;i+=4) if(Math.abs(a[i+1]-b[i+1])>14) count++;
    return count;
  };
  let previous, initial;
  const changes = [];
  for(const {data,time} of frames) {
    const img = new Image();
    img.src = "data:image/png;base64,"+data;
    await img.decode();
    ctx.drawImage(img, -x, -y, 640, 410);
    const pixels = ctx.getImageData(0,0,w,h).data;
    if (!initial) initial = pixels;
    if(previous) changes.push({time,delta:diff(previous,pixels),total:diff(initial,pixels)});
    previous=pixels;
  }
  return changes;
}

export default async function performanceTest(page) {
  const {origin} = new URL(page.url());
  const samples = Number(process.env.WORKBENCH_SAMPLES || 30);
  assert(Number.isInteger(samples) && samples>0 && samples<=100);
  const cdp = await page.context().newCDPSession(page);
  await cdp.send("Performance.enable");
  const result = {browser:page.context().browser().version(), viewport:page.viewportSize(),samples};
  async function retained() {
    // Outside the timing window. Unreachable accessibility nodes still carry
    // handlers until collection. Compare the same resting state at both ends.
    await wait(270);
    await cdp.send("HeapProfiler.collectGarbage");
    const {metrics}=await cdp.send("Performance.getMetrics");
    return Object.fromEntries(metrics.filter(m=>["Nodes","JSEventListeners","JSHeapUsedSize"].includes(m.name))
      .map(m=>[m.name,m.value]));
  }
  const wait = n=>page.waitForTimeout(n);
  const button = name=>page.getByRole("button",{name,exact:true}).last();
  const point = async target=>{
    const b = await target.boundingBox();
    assert(b && b.width && b.height);
    return [b.x+b.width/2,b.y+b.height/2];
  };
  let frames;
  cdp.on("Page.screencastFrame",({data,metadata,sessionId})=>{
    frames?.push({data,time:metadata.timestamp*1000});
    cdp.send("Page.screencastFrameAck",{sessionId}).catch(()=>{});
  });
  async function measure(name, event, rect, prepare, action, verify, cleanup) {
    const events=[], heap=[], listeners=[];
    await page.bringToFront();
    await page.evaluate(() => {
      if (window.perfWork) return;
      window.perfWork = {ticks:[],tasks:[],input:null};
      const state = window.perfWork;
      state.frame = t => {state.ticks.push(performance.timeOrigin+t); requestAnimationFrame(state.frame)};
      requestAnimationFrame(state.frame);
      new PerformanceObserver(entries=>{
        for (const entry of entries.getEntries()) state.tasks.push({at:performance.timeOrigin+entry.startTime,ms:entry.duration});
      }).observe({type:"longtask"});
    });
    let initial;
    for(let i=-2;i<samples;i++) {
      if(i===0) initial=await retained();
      await prepare();
      await wait(220);
      frames=[];
      await cdp.send("Page.startScreencast",{format:"png",maxWidth:640,maxHeight:410,everyNthFrame:1});
      try {
        for(let n=0;n<50 && !frames.length;n++) await wait(10);
        assert(frames.length,"No baseline compositor frame");
        // A single baseline frame's compositor timestamp can sit within 2ms of
        // the input event timestamp under load; leave a 50ms wall-clock margin
        // so batch retains a verified pre-input frame before the action runs.
        await wait(50);
        await page.evaluate(event=>{
          const state=window.perfWork;
          assertForeground();
          function assertForeground(){ if(document.hidden) throw Error("hidden surface"); }
          state.ticks=[]; state.tasks=[]; state.input=null;
          window.addEventListener(event, e=>{ state.input=performance.timeOrigin+e.timeStamp; state.focused=document.hasFocus(); }, {capture:true,once:true});
        },event);
        await action();
        await wait(355);
      } finally {
        await cdp.send("Page.stopScreencast");
      }
      const batch=frames;
      frames=null;
      const {input,ticks,tasks,hidden,focused}=await page.evaluate(()=>{
        const {input,ticks,tasks}=window.perfWork;
        return {input,ticks,tasks,hidden:document.hidden,focused:window.perfWork.focused};
      });
      assert(input && !hidden, name+" missing "+event);
      await verify();
      const start=batch.findLastIndex(x=>x.time<input);
      assert(start>=0, "No pre-input baseline");
      const changes=await page.evaluate(visible,{frames:batch.slice(start),rect});
      const first=changes.find(f=>f.total>45);
      const changed=changes.filter(f=>f.delta>10);
      const gaps=a=>a.slice(1).map((v,j)=>v-a[j]);
      const metrics=await cdp.send("Performance.getMetrics");
      const read=k=>metrics.metrics.find(m=>m.name===k).value;
      await cleanup();
      if(i<0) continue;
      heap.push(read("JSHeapUsedSize"));
      listeners.push(read("JSEventListeners"));
      events.push({focused,ms:first ? first.time-input : null,
        frames:changed.length,displayGaps:gaps(changed.map(f=>f.time)),
        ticks:gaps(ticks.filter(t=>t>=input && t<=input+285)),
        longTasks:tasks.filter(t=>t.at>=input && t.at<=input+355).map(t=>t.ms)});
    }
    const ms=stats(events.map(e=>e.ms));
    const intervals=stats(events.flatMap(e=>e.ticks));
    const presented=stats(events.flatMap(e=>e.displayGaps));
    const longTasks=stats(events.flatMap(e=>e.longTasks));
    result[name]={ms,intervals,presented,longTasks,initial,final:await retained(),
      focused:events.filter(e=>e.focused).length,
      peakJsHeapMiB:+(Math.max(...heap)/1048576).toFixed(2),
      domListeners:[listeners[0],listeners.at(-1)],failures:events.filter(e=>e.ms==null).length,
      over100:events.filter(e=>e.ms>100).length,events};
    console.log(name,{ms,intervals,presented,longTasks});
  }
  try {
    const tool=button("已完成，用时 10 秒");
    const chatState=()=>page.evaluate(()=>window.ktpaneChat());
    // The disclosure stays in place. Measure its body below the pressed header.
    const [x,y]=await point(tool);
    await measure("tool","pointerup",[216,Math.ceil(y/2)+12,333,82],
        ()=>page.mouse.move(x,y), ()=>page.mouse.click(x,y,{delay:28}),
        async()=>assert((await chatState()).expanded>0),async()=>{
          await page.mouse.click(...await point(tool),{delay:36}); await wait(320);
          assert.equal((await chatState()).expanded,0);
        });
    await page.mouse.click(...await point(page.getByRole("textbox").first()));
    await page.locator(".compose-backing-field").waitFor({state:"attached"});
    await measure("candidate","keydown",[215,155,340,168],async()=>{},
      ()=>page.keyboard.press("/"),()=>button("文件 file").waitFor({state:"visible"}),
      async()=>{await page.keyboard.press("Escape");await wait(210);await page.keyboard.press("Backspace")});
    await page.keyboard.press("/");
    await button("目标 goal").waitFor({state:"visible"});
    await wait(350);
    const fileRow=await point(button("文件 file"));
    const goalRow=await point(button("目标 goal"));
    const y0=Math.round(Math.min(fileRow[1],goalRow[1])/2)-9;
    await measure("candidateSwitch","keydown",[220,y0,325,Math.ceil(Math.abs(goalRow[1]-fileRow[1])/2)+18],
      ()=>button("文件 file").waitFor({state:"visible"}),()=>page.keyboard.press("ArrowDown"),
      async()=>button("目标 goal").waitFor({state:"visible"}),async()=>{
        // Some browser accessibility adapters omit selected on role=button.
        // Accept the active row after capture and check the actual replacement.
        await page.keyboard.press("Tab");
        await button("目标 goal").waitFor({state:"hidden"});
        const input=page.locator(".compose-backing-field");
        assert.equal((await input.textContent()).trim(),"/goal");
        await page.keyboard.press("ControlOrMeta+a");
        await page.keyboard.insertText("/");
      });
    await page.goto(origin+"/?page=feed");
    await page.waitForFunction(()=>window.ktpaneReady && window.ktpaneFeed?.()?.detail);
    await wait(650);
    const feed=()=>page.evaluate(()=>window.ktpaneFeed().feed);
    let before;
    await measure("scroll","wheel",[120,95,196,255],
      async()=>{await page.mouse.move(358,396);before=await feed()},
      ()=>page.mouse.wheel(0,540),async()=>assert.notDeepEqual(await feed(),before),async()=>{});
    return result;
  } finally {await cdp.detach()}
}
