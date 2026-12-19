// In Chromium open the local site, then playwright-cli run-code --filename tests/website-ime.mjs.
// Exercise the real documentation iframe. Sending only the committed Chinese string
// would miss a restarted preedit even when the final string happens to be correct.
async page => {
  const {origin} = new URL(page.url());
  if (!/^http:\/\/(127\.0\.0\.1|localhost):\d+$/.test(origin)) throw Error("Local site only");
  const tab = await page.context().newPage();
  const errors = [], passed = [];
  const composition = await tab.context().newCDPSession(tab);
  const viewer = tab.locator(".viewer").first();
  const inner = viewer.locator("iframe").contentFrame();
  const field = inner.locator(".compose-backing-field");
  let scenario;
  tab.setDefaultTimeout(9000);
  tab.on("pageerror", error => errors.push([scenario,error.message]));
  const check = (ok, details) => {
    if (!ok) throw Error(scenario + " " + JSON.stringify(details));
  };
  const settle = async () => {
    await tab.waitForTimeout(85);
    await tab.evaluate(() => new Promise(resolve =>
      requestAnimationFrame(() => requestAnimationFrame(() => resolve(true)))));
  };
  const press = async key => { await tab.keyboard.press(key,{delay:42}); await settle(); };
  const insert = async text => { await tab.keyboard.insertText(text); await settle(); };
  const setText = async text => { await press("ControlOrMeta+a"); await insert(text); };
  const preedit = async text => {
    await composition.send("Input.imeSetComposition",{text,selectionStart:text.length,selectionEnd:text.length});
    await settle();
  };
  const state = () => field.evaluate(f => {
    const sel = f.getRootNode().getSelection();
    return {text:f.textContent, pos:sel.focusOffset, anchor:sel.anchorOffset,
      starts:f.imeTest.starts, ends:f.imeTest.ends};
  });
  async function verify(text, pos=text.length) {
    const s = await state();
    check(s.text===text && s.pos===pos && s.anchor===pos, {expected:[text,pos],actual:s});
  }
  async function pinyin(prefix, suffix="", cancel=false) {
    const start = await state();
    check(start.pos===prefix.length && start.anchor===prefix.length, {prefix,start});
    for (const part of (cancel ? ["n","ni"] : ["n","ni","nih","niha","nihao"])) {
      await preedit(part);
      const s = await state();
      check(s.starts===start.starts+1 && s.ends===start.ends, {part,start,actual:s});
      await verify(prefix+part+suffix, prefix.length+part.length);
    }
    if (cancel) await preedit("");
    else await insert("你好");
    const end = await state();
    check(end.starts===start.starts+1 && end.ends===start.ends+1, {cancel,start,end});
    if (!cancel) await verify(prefix+"你好"+suffix, prefix.length+2);
  }
  async function open(slug,width) {
    scenario=slug+" "+width;
    await tab.setViewportSize({width,height:970});
    await tab.goto(origin+"/components/"+slug+"/");
    await viewer.scrollIntoViewIfNeeded();
    await tab.waitForFunction(()=>{
      const frame = document.querySelector(".viewer iframe");
      const height = frame?.contentWindow?.ktpanePreviewHeight;
      return frame?.contentWindow?.ktpaneReady && height>0 && frame.clientHeight>=height;
    });
    await viewer.scrollIntoViewIfNeeded();
    await tab.waitForTimeout(250);
    const b = await inner.getByRole("textbox").first().boundingBox();
    await tab.mouse.click(b.x+22,b.y+14,{delay:55});
    await settle();
    await field.evaluate(f => {
      f.imeTest = {starts:0,ends:0};
      f.addEventListener("compositionstart",()=>f.imeTest.starts++);
      f.addEventListener("compositionend",()=>f.imeTest.ends++);
    });
  }
  try {
    for (const [slug,width] of [["multi-split",1366],["multi-split",375],["text-area",1366],["auto-text-area",1366]]) {
      await open(slug,width);
      await setText("abc");
      await press("Enter");
      await pinyin("abc\n");
      if (slug==="multi-split") {
        await inner.getByText("6 字",{exact:true}).first().waitFor({timeout:2600});
      }
      await press("Enter");
      await press("Enter");
      await pinyin("abc\n你好\n\n","",true);
      await press("Delete");
      await pinyin("abc\n你好\n\n");
      await press("Enter");
      await press("Backspace");
      await verify("abc\n你好\n\n你好");
      passed.push(scenario);
    }
    await open("multi-split",1366);
    scenario="Enter immediately followed by pinyin";
    await setText("abc");
    const initial = await state();
    // Do not insert a wait or a DOM read between the key and the preedit.
    await tab.keyboard.press("Enter");
    await preedit("n");
    await verify("abc\nn");
    await preedit("ni");
    await verify("abc\nni");
    await insert("你");
    await verify("abc\n你");
    check((await state()).starts===initial.starts+1,"preedit restarted");
    passed.push(scenario);
    scenario="middle of a document";
    await setText("abcXYZ");
    await press("ControlOrMeta+a");
    await press("ArrowLeft");
    for (let i=0; i<3; i++) await press("ArrowRight");
    await press("Enter");
    await pinyin("abc\n","XYZ");
    passed.push(scenario);
    scenario="keep user text, selection and caret";
    const text = "海🌈\u200b";
    await setText(text);
    await press("Enter");
    await press("ArrowLeft");
    await verify(text+"\n",text.length);
    await press("Delete");
    await verify(text);
    await press("Enter");
    await press("ArrowLeft");
    await press("ArrowRight");
    await insert("x");
    await verify(text+"\nx");
    await press("Enter");
    await press("ControlOrMeta+a");
    const selected = await field.evaluate(f => f.getRootNode().getSelection().toString());
    check(selected===text+"\nx\n",{selected});
    await insert("保留\u200b");
    await verify("保留\u200b");
    passed.push(scenario);
    check(!errors.length,errors);
    return passed;
  } catch (error) {
    throw Error(JSON.stringify({scenario,passed,errors,message:error.message,ui:(await inner.locator("body").ariaSnapshot()).slice(0,500)}));
  } finally {
    await composition.detach();
    await tab.close();
  }
}
