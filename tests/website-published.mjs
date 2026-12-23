// Browser smoke test for a built site. Run from the repo root with the release URL.
// playwright-cli --session=kt-accept open https://ktpane.aporia.top/
// playwright-cli --session=kt-accept run-code --filename tests/website-published.mjs
// playwright-cli --session=kt-accept close
// Also accepts a KtPane Pages preview or http://127.0.0.1:60605/.
async page => {
  const {origin}=new URL(page.url());
  if (!/^http:\/\/(?:127\.0\.0\.1|localhost):\d+$/.test(origin) &&
      !/^https:\/\/(?:ktpane\.aporia\.top|(?:[a-z0-9-]+\.)?ktpane\.pages\.dev)$/.test(origin))
    throw Error("Open the KtPane site first");

  // Keep the caller's cookies, storage, theme and clipboard out of the test.
  const context=await page.context().browser().newContext({
    viewport:{width:1366,height:900}, serviceWorkers:"block", colorScheme:"light"
  });
  const tab=await context.newPage(), errors=[], seen=new Set(), passed=[];
  tab.setDefaultTimeout(15000);
  tab.setDefaultNavigationTimeout(30000);
  const check=(value,label)=>{if(!value) throw Error(label);};
  const required=new Map([
    ["boot.mjs",["application/javascript","text/javascript"]],
    ["webApp.wasm",["application/wasm"]],["skiko.wasm",["application/wasm"]],
    ["noto-sc.woff2",["font/woff2"]],["noto-emoji.woff2",["font/woff2"]],["noto-symbols.woff2",["font/woff2"]],
    ["noto-devanagari.woff2",["font/woff2"]],
    ["search.json",["application/json"]]
  ]);
  // Proxying every same-origin request through context.route stalls multi-megabyte
  // font/wasm transfers on public origins. Observe requests instead: cross-origin
  // and non-GET/HEAD requests still land in `errors`, asserted empty at the end.
  context.on("request",request=>{
    const url=new URL(request.url());
    if(!["http:","https:"].includes(url.protocol)) return;
    if(url.origin===origin && ["GET","HEAD"].includes(request.method())) return;
    errors.push("Blocked "+request.method()+" "+url.origin+url.pathname);
  });
  tab.on("pageerror",error=>errors.push(error.message));
  tab.on("console",message=>{if(message.type()==="error") errors.push(message.text().slice(0,180));});
  tab.on("requestfailed",request=>{
    const text=request.failure()?.errorText;
    // Navigating away from a page can cancel a lazy preview in flight.
    if(text!=="net::ERR_ABORTED") errors.push(text+" "+new URL(request.url()).pathname);
  });
  tab.on("response",response=>{
    const path=new URL(response.url()).pathname, name=path.split("/").pop();
    if(response.status()>=400) errors.push(response.status()+" "+path);
    if(!response.ok() || !required.has(name)) return;
    const type=(response.headers()["content-type"]||"").split(";")[0].trim();
    if(!required.get(name).includes(type)) errors.push("Unexpected MIME type "+type+" for "+path);
    seen.add(name);
  });

  const viewer=tab.locator("#preview .viewer"), frame=viewer.locator("iframe");
  const inside=frame.contentFrame();
  async function ready(name) {
    await viewer.scrollIntoViewIfNeeded();
    await tab.waitForFunction(expected=>{
      const viewer=document.querySelector("#preview .viewer"), f=viewer?.querySelector("iframe");
      const w=f?.contentWindow;
      const canvas=w?.document.querySelector("compose-component")?.firstElementChild?.shadowRoot?.querySelector("canvas");
      return viewer?.dataset.component===expected && viewer.querySelector(".pending").hidden &&
        w?.ktpaneReady && w.ktpanePreviewWidth>0 && w.ktpanePreviewHeight>0 &&
        f.clientHeight>=w.ktpanePreviewHeight && canvas &&
        Math.abs(canvas.width-f.clientWidth*w.devicePixelRatio)<=1 &&
        Math.abs(canvas.height-f.clientHeight*w.devicePixelRatio)<=1;
    },name,{timeout:40000});
  }
  async function pixels(locator) {
    const png=await locator.screenshot({scale:"css"});
    return tab.evaluate(async bytes=>{
      const image=await createImageBitmap(new Blob([new Uint8Array(bytes)],{type:"image/png"}));
      const canvas=document.createElement("canvas");
      canvas.width=image.width;canvas.height=image.height;
      const g=canvas.getContext("2d");
      g.drawImage(image,0,0);
      const data=g.getImageData(0,0,image.width,image.height).data;
      let warm=0,dark=0;
      for(let i=0;i<data.length;i+=4){
        if(data[i]>220 && data[i+1]>100 && data[i+1]<240 && data[i+2]<120) warm++;
        if(data[i]<70 && data[i+1]<70 && data[i+2]<70) dark++;
      }
      return {warm,dark:dark/(data.length/4)};
    },Array.from(png));
  }
  async function exercise(){
    await tab.goto(origin+"/",{waitUntil:"domcontentloaded"});
    const links=await tab.locator(".topbar nav a").evaluateAll(nodes=>nodes.map(n=>n.pathname));
    check(links.join(" ")==="/docs/ /components/ /layouts/ /blocks/ /charts/ /themes/ /templates/ /sdk/","Unexpected navigation");
    for(const path of links.filter(x=>x!=="/components/").concat("/components/")){
      await tab.locator('.topbar nav a[href="'+path+'"]').click();
      await tab.waitForURL(origin+path,{waitUntil:"domcontentloaded"});
      await tab.locator("main h1").first().waitFor();
      check((await tab.title()).includes("KtPane"),"Unexpected title "+path);
    }
    passed.push("8 sections");

    for(const [slug,emails] of [["form-field",["name@example.com"]],["share",["lin@example.com","owner@example.com"]]]){
      await tab.goto(origin+"/components/"+slug+"/",{waitUntil:"domcontentloaded"});
      const samples=await tab.locator(".codebox code").allTextContents();
      for(const email of emails) check(samples.some(code=>code.includes(email)),"Missing sample address "+email);
      check(!await tab.locator(".codebox a.__cf_email__,script[src*='email-decode']").count(),"Modified Kotlin sample "+slug);
    }
    passed.push("Kotlin sample addresses");
    await tab.goto(origin+"/components/",{waitUntil:"domcontentloaded"});

    const cards=tab.locator(".catalog-card"), count=await cards.count();
    check(count===169,"Catalog count "+count);
    await tab.locator("#filter").fill("PaneRadioGroup");
    check(await tab.locator(".catalog-card:visible").count()===1,"Catalog filter");
    const card=tab.locator('.catalog-card[data-component="PaneRadioGroup"]');
    await card.scrollIntoViewIfNeeded();
    await tab.waitForFunction(()=>{
      const img=document.querySelector('.catalog-card[data-component="PaneRadioGroup"] img');
      return img.complete && img.naturalWidth>0 && img.currentSrc.endsWith(".webp");
    });
    await card.locator("a").click();
    await tab.waitForURL(origin+"/components/radio-group/");
    await ready("PaneRadioGroup");
    passed.push("catalog image and detail");

    // Hit the rendered control, not the hidden accessibility element.
    const radio=inside.getByRole("radio",{name:"大号",exact:true});
    const box=await radio.boundingBox();
    check(box?.width && box.height,"Missing radio");
    await tab.mouse.click(box.x+box.width/2,box.y+box.height/2,{delay:65});
    await inside.getByText(/26 sp ·/).waitFor();
    await tab.keyboard.press("ArrowLeft",{delay:60});
    await inside.getByText(/18 sp ·/).waitFor();
    await tab.keyboard.press("ArrowLeft",{delay:60});
    const selected=inside.getByText(/14 sp ·/);
    await selected.waitFor();
    passed.push("Wasm mouse and keyboard");

    await viewer.locator('[data-view="code"]').click();
    const code=viewer.locator(".source code");
    await code.waitFor();
    check((await code.textContent()).includes("PaneRadioGroup("),"Wrong code sample");
    await tab.waitForTimeout(120);
    await viewer.locator('[data-view="preview"]').click();
    await ready("PaneRadioGroup");
    await selected.waitFor();
    check((await pixels(frame)).dark<.2,"Missing light preview");
    await tab.locator("[data-mode-switch]").click();
    await tab.locator('html[data-mode="dark"]').waitFor();
    // Palette changes in the shell reach the Wasm canvas asynchronously.
    let dark=0;
    for(let i=0;i<12 && dark<=.75;i++){
      await tab.waitForTimeout(120);
      dark=(await pixels(frame)).dark;
    }
    check(dark>.75,"Dark preview did not repaint");
    await selected.waitFor();
    passed.push("code tab and dark theme retain selection");

    await tab.locator(".search-launch").click();
    await tab.locator("#query").fill("PaneEmojiPicker");
    await tab.locator("#query").press("Enter");
    await tab.waitForURL(origin+"/components/emoji-picker/");
    await ready("PaneEmojiPicker");
    const initial=await frame.evaluate(f=>f.contentWindow.ktpanePreviewHeight);
    await tab.setViewportSize({width:375,height:812});
    await tab.waitForFunction(height=>{
      const frame=document.querySelector("#preview iframe");
      return frame.clientWidth<=375 && frame.contentWindow.ktpanePreviewHeight>height &&
        document.documentElement.scrollWidth<=innerWidth;
    },initial);
    await ready("PaneEmojiPicker");
    const smile=inside.getByRole("button",{name:/微笑/}).first();
    // Skiko reports reflow before the resized drawing buffer is presented.
    // Require the colored glyph in two consecutive frames after the narrow layout.
    let warm=0, stable=0;
    for (let i=0;i<16 && stable<2;i++) {
      await tab.waitForTimeout(100);
      warm=(await pixels(smile)).warm;
      stable=warm>60 ? stable+1 : 0;
    }
    check(stable===2,"Missing color emoji glyph, warm pixels "+warm);
    check(await tab.locator("html").getAttribute("data-mode")==="dark","Lost theme across pages");
    passed.push("global search, narrow layout and color emoji");
    for(const name of required.keys()) check(seen.has(name),"Missing asset "+name);
    check(!errors.length,"Browser errors");
    return {origin,passed,components:count,emojiPixels:warm,resources:[...seen].sort()};
  }
  try {
    return await Promise.race([exercise(),tab.waitForTimeout(180000).then(()=>{throw Error("Three-minute limit");})]);
  } catch(e) {
    throw Error(JSON.stringify({route:new URL(tab.url()).pathname,passed,reason:e.message,errors:errors.slice(0,12)}));
  } finally {await context.close();}
}
