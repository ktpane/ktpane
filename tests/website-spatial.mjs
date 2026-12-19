// Run with playwright-cli run-code --filename tests/website-spatial.mjs on a local docs page.
// Sample the actual globe, marker and illumination, excluding tabs, labels and focus rings.
async page => {
  const {origin} = new URL(page.url());
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local preview required");
  const tab = await page.context().newPage();
  const cdp = await tab.context().newCDPSession(tab);
  const errors = [], results = [];
  const wait = ms => tab.waitForTimeout(ms);
  const check = (ok, msg) => { if (!ok) throw Error(msg); };
  tab.setDefaultTimeout(4000);
  tab.on("pageerror", e => errors.push(e.message));
  let captured = [];
  cdp.on("Page.screencastFrame", ({data,sessionId}) => {
    captured.push(data);
    cdp.send("Page.screencastFrameAck",{sessionId}).catch(()=>{});
  });
  const open = async (component, sample="") => {
    await tab.mouse.move(1,1);
    await tab.goto(origin + "/showcase/?embed=1&theme=light&component=Pane"+component+"&sample="+sample);
    await tab.waitForFunction(()=>window.ktpaneReady && window.ktpanePreviewHeight>0,null,{timeout:15000});
    await wait(285);
  };
  async function select(name) {
    const b = await tab.getByRole("tab",{name,exact:true}).boundingBox();
    await tab.mouse.click(b.x+b.width/2,b.y+b.height/2,{delay:48});
  }
  async function record(label, rect, act, duration) {
    const png = async () => (await tab.screenshot()).toString("base64");
    captured = [await png()];
    await cdp.send("Page.startScreencast",{format:"png",everyNthFrame:1});
    try {
      await wait(65);
      await act();
      await wait(duration);
    } finally { await cdp.send("Page.stopScreencast"); }
    captured.push(await png());
    const stats = await tab.evaluate(async ({frames,rect:[cx,cy,r]})=>{
      const canvas = document.createElement("canvas");
      canvas.width=canvas.height=2*r;
      const ctx=canvas.getContext("2d",{willReadFrequently:true});
      const samples=[];
      for (const data of frames) {
        const image = new Image();
        image.src="data:image/png;base64,"+data;
        await image.decode();
        ctx.drawImage(image, r-cx, r-cy, innerWidth, innerHeight);
        const px=ctx.getImageData(0,0,2*r,2*r).data;
        let glow=0, x=0, y=0, count=0;
        for (let i=0;i<px.length;i+=4) {
          glow+=Math.max(0,px[i+1]-px[i]-4);
          // Only the selected marker is ink-coloured in the light theme.
          if (px[i]<65 && px[i+1]<75 && px[i+2]<80) {
            count++;
            x+=(i/4)%(2*r)+.5-r;
            y+=Math.floor(i/4/(2*r))+.5-r;
          }
        }
        const distance=count ? Math.round(Math.hypot(x,y)/count) : null;
        if (!samples.length || samples.at(-1).glow!==glow || samples.at(-1).distance!==distance) {
          samples.push({glow,distance});
        }
      }
      return samples;
    }, {frames:captured,rect});
    results.push({label,frames:captured.length,distinct:stats.length});
    return stats;
  }
  function centered(samples) {
    check(samples.at(-1).distance!==null && samples.at(-1).distance<=2,
      "Selected point was not centred "+JSON.stringify(samples));
  }
  const globeRect = async () => [230, Math.round((450-await tab.evaluate(()=>window.ktpanePreviewHeight))/2)+108, 80];
  try {
    await tab.setViewportSize({width:460,height:450});
    await tab.emulateMedia({reducedMotion:"no-preference"});
    await open("Canvas");
    const area=[111,225,78];
    const enter=()=>tab.mouse.move(111,225), leave=()=>tab.mouse.move(1,225);
    const on = await record("illuminate",area,enter,370);
    const peak=on.at(-1).glow, base=on[0].glow;
    check(on.length>=4 && peak>base+20000,"No gradual illumination "+JSON.stringify(on));
    const off = await record("fade",area,leave,500);
    check(off.length>=4 && off.at(-1).glow===base &&
      off.every((s,i)=>i===0 || s.glow<=off[i-1].glow+50), "Light vanished abruptly "+JSON.stringify(off));
    await enter(); await wait(310);
    const reenter = await record("reverse fade",area,async()=>{await leave();await wait(107);await enter();},410);
    const low=Math.min(...reenter.map(s=>s.glow));
    check(low>base && low<peak && reenter.at(-1).glow===peak,"Re-entry did not resume the glow");
    await tab.emulateMedia({reducedMotion:"reduce"}); await wait(220);
    const direct = await record("reduced fade",area,leave,270);
    check(direct.length===2 && direct.at(-1).glow===base,"Reduced glow did not settle directly");
    await tab.emulateMedia({reducedMotion:"no-preference"});
    await open("Planet");
    const globe = await globeRect();
    const city = await record("turn to Singapore",globe,()=>select("新加坡"),860);
    centered(city);
    check(new Set(city.map(s=>s.distance).filter(n=>n>3 && n<40)).size>=3,
      "City changed without intermediate positions "+JSON.stringify(city));
    await select("悉尼"); await wait(140);
    const reverse = await record("interrupt turn",globe,()=>select("上海"),850);
    check(reverse.length>=4,"No turn on interruption");
    centered(reverse);
    const [x,y]=globe;
    await tab.mouse.move(x,y); await tab.mouse.down();
    await tab.mouse.move(x+42,y+12,{steps:9}); await wait(140); await tab.mouse.up(); await wait(640);
    const home = await record("drag and return",globe,()=>tab.keyboard.press("Home"),840);
    check(home[0].distance>12 && home.length>=4,"Drag or Home failed "+JSON.stringify(home));
    centered(home);
    await tab.keyboard.press("ArrowRight"); await wait(410);
    const key = await record("keyboard return",globe,()=>tab.keyboard.press("Home"),840);
    check(key[0].distance>5 && key.length>=4,"Keyboard turn failed");
    centered(key);
    // Singapore's pin as projected on Shanghai's front hemisphere.
    await tab.mouse.click(x-24,y+37,{delay:45});
    await wait(670);
    check((await tab.locator("body").ariaSnapshot()).includes('tab "新加坡" [selected]'),
      "Front marker did not respond to a direct tap");
    const flick = async () => {
      await tab.mouse.move(x,y);
      await tab.mouse.down();
      await tab.mouse.move(x+30,y,{steps:8});
      await tab.mouse.up();
      captured=[]; // Count only coasting frames after the release.
    };
    const coast=await record("coast",globe,flick,700);
    check(coast.length>=4,"No inertia after drag release");
    await tab.keyboard.press("Home"); await wait(640);
    await flick(); await wait(105); await tab.mouse.down(); await wait(100);
    const hold=await record("catch globe",globe,async()=>{},450);
    check(hold.length===1,"Press failed to take over an in-flight turn");
    await tab.mouse.up();
    await open("Planet","2");
    const dateLine = await globeRect();
    const arc = await record("date line",dateLine,()=>select("西经 170°"),835);
    check(arc.length>=4 && arc.every(s=>s.distance!==null && s.distance<33),
      "Wrong arc across date line "+JSON.stringify(arc));
    centered(arc);
    await tab.emulateMedia({reducedMotion:"reduce"}); await wait(220);
    const snap = await record("reduced turn",dateLine,()=>select("东经 170°"),310);
    check(snap.length===2,"Reduced turn did not snap "+JSON.stringify(snap));
    centered(snap);
    await flick(); await wait(100);
    const noCoast=await record("reduced release",dateLine,async()=>{},390);
    check(noCoast.length===1,"Reduced motion allowed inertia after a flick");
    if (errors.length) throw Error(JSON.stringify(errors));
    return results;
  } finally { await cdp.detach(); await tab.close(); }
}
