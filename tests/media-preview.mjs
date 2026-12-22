// Shared between Chromium and a production-protocol Tauri WebView.
// Exercise the installed bridge; do not insert a player over Compose.
export async function exercise() {
  const api = await window.ktpaneMedia();
  const assert = (ok, name) => { if (!ok) throw Error(name); };
  const delay = ms => new Promise(resolve=>setTimeout(resolve,ms));
  const until = async (test,name) => {
    for(let i=0; i<150; i++) { if(test()) return; await delay(40); }
    throw Error(name);
  };
  const read = async source => {
    const r = api.acquire(source,340);
    try { return await r.ready; } finally { r.dispose() }
  };
  const invalid = async (f,name) => {
    try {await f()} catch {return}
    throw Error(name);
  };
  // Read the 3 × 5 decimal counter from the actual compressed frames.
  const frameIndex = async raw => {
    const image = new Image();
    image.src = "data:image/jpeg;base64," + raw;
    await image.decode();
    const sample = document.createElement('canvas').getContext('2d');
    sample.drawImage(image,0,0);
    const digits = ['75557','26227','71747','71717','55711','74717','74757','71111','75757','75717'];
    let value = 0;
    for (const left of [22,42]) {
      let pattern = '';
      for (let y=0;y<5;y++) {
        let bits=0;
        for (let x=0;x<3;x++) {
          const red=sample.getImageData(left+5*x+2,22+y*5,1,1).data[0];
          if (red>160) bits |= 4>>x;
        }
        pattern+=String(bits);
      }
      const digit=digits.indexOf(pattern);
      assert(digit>=0,"unreadable counter "+pattern);
      value=value*10+digit;
    }
    return value;
  };
  const jpg = await Promise.all([0,1].map(n => fetch("media/"+n+".jpg").then(r=>r.blob())));
  const tickets = jpg.map(blob=>api.lease(new File([blob],"Notes.jpg",{type:"image/jpeg"})));
  const a = api.acquire(tickets[0].url,340);
  const other = api.acquire(tickets[0].url,340);
  assert(a.ready===other.ready,'not shared');
  a.dispose();
  assert((await other.ready)!==(await read(tickets[1].url)),'wrong picture');
  other.dispose();
  for(const file of tickets) {
    api.release(file.id);
    await invalid(()=>read(file.url),'revoked');
  }
  await invalid(()=>read('https://example.invalid/1.jpg'),'outside');
  await invalid(()=>api.lease(new File(["x"],"Notes.jpg",{type:"application/pdf"})),'pdf');
  const bad = api.lease(new File(["not a picture"],"bad.jpg",{type:"image/jpeg"}));
  await invalid(()=>read(bad.url),'corrupt image');
  api.release(bad.id);
  const failed = [];
  const badVideo = api.lease(new File(["garbage"],"bad.mp4",{type:"video/mp4"}));
  const corrupt = api.decoder(badVideo.url,()=>{},()=>{},e=>failed.push(e));
  await until(()=>failed.length>0,"corrupt video not detected");
  corrupt.dispose();
  api.release(badVideo.id);
  let old=0;
  for(let i=0;i<20;i++) {
    const d=api.decoder("media/clock.mp4",()=>old++,()=>old++,()=>old++);
    d.dispose();
  }
  let state = {}, errors = [], frames = [];
  const start = performance.now();
  const player=api.decoder("media/clock.mp4", f=>frames.push({bytes:f.length,time:Math.round(performance.now()-start),raw:f}),
    (position,duration,playing,muted,rate)=>{state={position,duration,playing,muted,rate}},e=>errors.push(e));
  try {
    await until(()=>frames.length || errors.length,"no first frame");
    assert(!errors.length,errors.join(","));
    assert(state.duration>=5.9 && state.muted,"metadata");
    player.play();
    await until(()=>frames.length>=5 || errors.length,"no playback");
    assert(!errors.length,errors.join(","));
    assert(state.position>0 && state.playing,"clock");
    player.pause();
    await until(()=>!state.playing,"pause");
    const counters=await Promise.all(frames.map(f=>frameIndex(f.raw)));
    assert(new Set(counters).size>=3 && counters.every((c,i)=>!i||c>=counters[i-1]),"counter stalled");
    const stopped=state.position;
    await delay(260);
    assert(Math.abs(stopped-state.position)<.025,"pause drift");
    const seeks=[];
    for(const t of [.5,3.25,1.5,5.25]){
      const n=frames.length;
      player.seek(t);
      await until(()=>frames.length>n && Math.abs(state.position-t)<.09,"seek "+t);
      seeks.push(frames.at(-1).raw);
    }
    assert(new Set(seeks).size===4,"no frame change");
    const sought=await Promise.all(seeks.map(frameIndex));
    assert(sought.every((n,i)=>Math.abs(n-[6,39,18,63][i])<=1),"wrong displayed frame "+sought);
    const rates=[];
    for(let i=1;i<=8;i++) {
      player.rate(i/4);
      await until(()=>state.rate===i/4,"speed");
      rates.push(state.rate);
    }
    player.mute(false);
    await until(()=>!state.muted,"muted");
    player.mute(true);
    await until(()=>state.muted,"unmuted");
    player.play();
    await until(()=>!state.playing && state.position>5.95,"no end");
    player.play();
    await until(()=>state.playing && state.position<1,"replay");
    assert(!old && !document.querySelector("video"),"stale frame or overlay");
    return {firstMs:frames[0].time,frames:frames.length,distinct:new Set(frames.map(f=>f.raw)).size,
      duration:state.duration,stopped,counters,sought,rates,seeks:seeks.length,revoked:tickets.length,retired:20,old,errors};
  } finally {player.dispose()}
}

if(window.__TAURI__ && document.querySelector("meta[name=probe-media]")) {
  const finish = title => window.__TAURI__.core.invoke("ktpane_set_title",{title});
  try {
    for (let i=0;i<400 && !window.ktpaneReady;i++) await new Promise(r=>setTimeout(r,75));
    if (!window.ktpaneReady) throw Error("Wasm");
    const result = await exercise();
    await finish("a2-ok-media-"+JSON.stringify(result));
  } catch(e) {await finish("a2-error-"+String(e).slice(0,180));}
}
