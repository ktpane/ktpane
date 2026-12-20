// Run on /blocks/ in a local static build. Optional ?sheets=0,2&tones=jade or ?verify.
// Render six live examples at a time. Static cards never instantiate their own Wasm app.
async page => {
  const {origin,searchParams:q}=new URL(page.url());
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local preview required");
  const names=(await (await page.request.get(origin+"/assets/search.json")).json())
    .filter(row=>/^\/components\/[^/]+\/$/.test(row.url)).map(row=>row.name);
  const {source,version,cards,styles} = await page.evaluate(async () => {
    const html = await (await fetch("/components/")).text();
    const doc = new DOMParser().parseFromString(html, "text/html");
    const {source,version} = doc.documentElement.dataset;
    const cards = [...doc.querySelectorAll(".catalog-card")].map(el=>[el.dataset.component,el.dataset.digest]);
    const css = await (await fetch("/assets/base.css")).text();
    const hash = await crypto.subtle.digest("SHA-256",new TextEncoder().encode(css.replaceAll("\r\n","\n")));
    const styles = [...new Uint8Array(hash)].map(b=>b.toString(16).padStart(2,"0")).join("");
    return {source,version,cards,styles};
  });
  if (!source || !version || cards.length !== names.length || cards.some(([name,digest], i) =>
      name !== names[i] || !digest)) throw Error("Stale directory or component index");
  const rows=6, w=320, h=192, scale=2;
  const tones=(q.get("tones")||"jade,ink,orange,blue,rose").split(",");
  const sheets=q.has("sheets") ? q.get("sheets").split(",").map(Number)
    : Array.from({length:Math.ceil(names.length/rows)},(_,i)=>i);
  if(names.length!==159 || new Set(names).size!==names.length ||
      tones.some(t=>!["jade","ink","orange","blue","rose"].includes(t))) throw Error("Review catalog inventory");
  const verify=q.has("verify"), results=[], images={}, errors=[];
  const ctx=await page.context().browser().newContext({
    viewport:{width:w*2,height:h*rows},deviceScaleFactor:scale,reducedMotion:"reduce"
  });
  try {
    for(const sheet of sheets) {
      const items=names.slice(sheet*rows,(sheet+1)*rows);
      if(!items.length) throw Error("Invalid sheet "+sheet);
      const tab=await ctx.newPage();
      tab.on("pageerror",e=>errors.push([sheet,e.message.slice(0,140)]));
      await tab.goto(origin+"/blocks/");
      await tab.evaluate(({items,w,h})=>{
        const left=document.createElement("img"), right=document.createElement("div");
        document.body.replaceChildren(left,right);
        document.documentElement.style.cssText="overflow:hidden;scrollbar-gutter:auto";
        document.body.style.cssText="display:flex;padding:0;margin:0;pointer-events:none";
        left.style.width=w+"px";
        for(const component of items) {
          const cell=document.createElement("div"), f=document.createElement("iframe");
          cell.style.cssText="display:grid;place-items:center;grid-template:100% / 100%;overflow:hidden;width:"+w+"px;height:"+h+"px";
          f.style.cssText="display:block;border:none;max-width:none;width:"+w+"px;height:"+h+"px";
          f.dataset.src="/showcase/?"+new URLSearchParams({component,embed:"1",theme:"light",padding:"8",still:"1"});
          cell.append(f);
          right.append(cell);
        }
      }, {items,w,h});
      // Six concurrent Wasm startups can exhaust the font timeout under
      // compiler load, replacing the local CJK font with missing glyphs.
      for (const frame of await tab.locator("iframe").all()) {
        await frame.evaluate(f=>{ f.src=f.dataset.src; });
        await frame.evaluate(f=>new Promise((resolve,reject)=>{
          const deadline=performance.now()+20000;
          const tick=()=>{
            const w=f.contentWindow;
            if (w.ktpaneReady && w.ktpanePreviewHeight>0 && w.ktpanePreviewTheme) resolve();
            else if (performance.now()>deadline) reject(Error("Preview not ready "+f.src));
            else requestAnimationFrame(tick);
          };
          tick();
        }));
      }
      const previews=await tab.locator("iframe").evaluateAll(frames=>frames.map(f=>f.contentWindow.ktpanePreview));
      for (const [i,item] of items.entries()) {
        const actual=previews[i];
        if (actual?.component!==item || actual.sample!=="" || actual.version!==version ||
            actual.digest!==cards[sheet*rows+i][1] || actual.source!==source)
          throw Error("Different Kotlin version or source for "+item);
      }
      const settle=()=>tab.evaluate(()=>new Promise(resolve=>{
        let count=0;
        function tick(){ if(++count===8) resolve(true); else requestAnimationFrame(tick); }
        requestAnimationFrame(tick);
      }));
      await settle();
      // Let tall workspaces use a landscape layout. Measure again after reflow.
      await tab.evaluate(({w,h})=>{
        for(const f of document.querySelectorAll("iframe")) {
          const natural=f.contentWindow.ktpanePreviewHeight;
          if(natural>h) f.style.width=Math.min(780,Math.round(natural*w/h))+"px";
        }
      },{w,h});
      await settle();
      const sizes=await tab.evaluate(({w,h})=>[...document.querySelectorAll("iframe")].map(f=>{
        const width=f.clientWidth, height=Math.max(h,Math.ceil(f.contentWindow.ktpanePreviewHeight)+2);
        f.style.height=height+"px";
        const ratio=Math.min(w/width,h/height);
        f.style.transform="scale("+ratio+")";
        // Clip on the unscaled cell. Fractional iframe edges can otherwise
        // show a light compositor seam after a theme switch. Stay entirely
        // inside the 8dp margin so every content pixel remains visible.
        const inset=extent=>Math.ceil((extent+4*ratio)*2)/2+"px";
        f.parentElement.style.clipPath="inset("+inset((h-height*ratio)/2)+" "+inset((w-width*ratio)/2)+")";
        return [width,height];
      }),{w,h});
      await settle();
      for(const tone of tones){
        for(const mode of ["light","dark"]){
          await tab.evaluate(({tone,mode})=>{
            const root=document.documentElement;
            root.dataset.tone=tone;
            root.dataset.mode=mode;
            const color=getComputedStyle(root).getPropertyValue("--accent-fg").trim().slice(1);
            document.body.style.background=mode==="light"?"#fff":"#1e2b2e";
            for(const f of document.querySelectorAll("iframe")) {
              f.style.background=document.body.style.background;
              f.contentDocument.documentElement.style.background=document.body.style.background;
              f.contentWindow.ktpanePreviewTheme(mode,color,"","");
            }
          },{tone,mode});
          await settle();
          const clipping=await tab.evaluate(()=>[...document.querySelectorAll("iframe")].map(f=>
            Math.max(0,f.contentWindow.ktpanePreviewHeight-f.clientHeight)));
          if(clipping.some(v=>v>1)) errors.push([sheet,tone,mode,"clipped",clipping]);
          if(mode==="light"){
            const light=await tab.screenshot({clip:{x:w,y:0,width:w,height:h*rows},scale:"device"});
            await tab.evaluate(async png=>{
              const left=document.querySelector("img");
              left.src="data:image/png;base64,"+png;
              await left.decode();
            },light.toString("base64"));
          }
        }
        const key=tone+"-"+sheet;
        const png=await tab.screenshot({path:"output/playwright/previews/"+key+".png",scale:"device"});
        const {findings,hash}=await tab.evaluate(async ({png,verify,key,items,w,h,rows})=>{
          const canvas=document.createElement("canvas");
          canvas.width=w*2;canvas.height=h*rows;
          const g=canvas.getContext("2d",{willReadFrequently:true});
          async function pixels(url){
            const img=new Image();
            img.src=url;
            await img.decode();
            if(img.naturalWidth!==canvas.width||img.naturalHeight!==canvas.height) throw Error("Invalid dimensions "+key);
            g.drawImage(img,0,0);
            return g.getImageData(0,0,canvas.width,canvas.height).data;
          }
          const img=await pixels("data:image/png;base64,"+png);
          let saved=null, hash=null;
          if (verify) {
            const response=await fetch("/assets/previews/"+key+".webp",{cache:"no-store"});
            if (!response.ok) throw Error("Missing sheet "+key);
            const blob=await response.blob(), url=URL.createObjectURL(blob);
            saved=await pixels(url);
            URL.revokeObjectURL(url);
            const digest=await crypto.subtle.digest("SHA-256",await blob.arrayBuffer());
            hash=[...new Uint8Array(digest)].map(b=>b.toString(16).padStart(2,"0")).join("");
          }
          const problems=[];
          for(let y=0;y<items.length;y++)for(let x=0;x<2;x++){
            const offset=(y*h*w*2+x*w)*4;
            let ink=0, changed=0, seam=0;
            for(let i=0;i<h;i++)for(let j=0;j<w;j++){
              const p=offset+(i*2*w+j)*4;
              if(x && (i<5 || j<5 || i>=h-5 || j>=w-5) && img[p]>240 && img[p+1]>240 && img[p+2]>240) seam++;
              if(Math.abs(img[p]-img[offset])+Math.abs(img[p+1]-img[offset+1])>45) ink++;
              if(saved && Math.abs(img[p]-saved[p])+Math.abs(img[p+1]-saved[p+1])+Math.abs(img[p+2]-saved[p+2])>24) changed++;
            }
            if(ink<150 || changed>200 || seam) problems.push([key,items[y],x,ink,changed,seam]);
          }
          return {findings:problems,hash};
        },{png:png.toString("base64"),verify,key,items,w:w*scale,h:h*scale,rows});
        errors.push(...findings);
        if (verify) images[key]=hash;
      }
      results.push({sheet,items,sizes});
      await tab.close();
    }
  } finally {await ctx.close();}
  if(errors.length) throw Error(JSON.stringify(errors));
  return {verify,source,version,styles,images,tones,states:results.reduce((n,r)=>n+r.items.length*2*tones.length,0),results};
}
