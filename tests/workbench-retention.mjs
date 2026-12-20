// The CDP aggregate includes detached nodes and nodes outside the document.
// WORKBENCH_UNDO_STRESS=1 additionally inspects native Blink history and runs
// past its current undo limit in both Studio and a minimal HTML editor.
import assert from "node:assert/strict";
import {nativeControl, undoNodes} from "./workbench-undo.mjs";

export default async function retention(page) {
  const browser = page.context().browser();
  const stress = process.env.WORKBENCH_UNDO_STRESS === "1";
  const cdp = await page.context().newCDPSession(page);
  await cdp.send("Performance.enable");
  const samples = [];
  const wait = n => page.waitForTimeout(n);
  const button = name => page.getByRole("button",{name,exact:true}).first();
  const field = page.locator(".compose-backing-field");
  const menu = button("文件 file");
  async function click(locator) {
    const b = await locator.boundingBox();
    assert(b?.width && b.height);
    await page.mouse.click(b.x+b.width/2,b.y+b.height/2,{delay:42});
  }
  async function focus() {
    await click(page.getByRole("textbox").first());
    await field.waitFor({state:"attached"});
  }
  async function sample(phase,inspect=false) {
    await wait(410);
    await cdp.send("HeapProfiler.collectGarbage");
    await wait(120);
    await cdp.send("HeapProfiler.collectGarbage");
    const {metrics} = await cdp.send("Performance.getMetrics");
    const documentNodes = await page.evaluate(()=>{
      function count(node) {
        return 1 + (node.shadowRoot ? count(node.shadowRoot) : 0) +
          Array.from(node.childNodes).reduce((n,child)=>n+count(child),0);
      }
      return count(document);
    });
    const read = key => metrics.find(m=>m.name===key).value;
    const result = {phase,documentNodes,nodes:read("Nodes"),listeners:read("JSEventListeners"),
      heap:read("JSHeapUsedSize"),documents:read("Documents")};
    if (stress && inspect) result.undo = await undoNodes(cdp);
    if (stress) console.log("retention",phase,result.nodes,documentNodes,result.undo || "");
    samples.push(result);
    return result;
  }
  async function scroll() {
    await page.goto(new URL("/?page=feed",page.url()).href);
    await page.waitForFunction(()=>window.ktpaneReady && window.ktpaneFeed?.()?.detail);
    await page.mouse.move(358,396);
    const anchor = () => page.evaluate(()=>window.ktpaneFeed().feed);
    await wait(500);
    const start = await sample("feed");
    start.anchor = await anchor();
    const first = new Map();
    for (let round=1; round<=2; round++) {
      for (let i=1; i<=33; i++) {
        const back = i===33;
        // Return in the same increments. One huge jump creates a variable
        // intermediate accessibility tree spanning the skipped viewports.
        if (back) {
          for (let j=0;j<33;j++) {
            await page.mouse.wheel(0,-540);
            await wait(125);
          }
        } else await page.mouse.wheel(0,540);
        await wait(back ? 700 : 225);
        if (![2,12,22,32,33].includes(i)) continue;
        const s = await sample("scroll-"+round+"-"+(back ? "return" : i));
        s.anchor = await anchor();
        assert.equal(s.listeners,start.listeners);
        assert.equal(s.nodes-s.documentNodes,start.nodes-start.documentNodes);
        if (back) {
          // The number of live semantics can vary with list prefetch at an
          // intermediate anchor. Compare complete trees at the settled top.
          assert.deepEqual(s.anchor,start.anchor);
          assert.equal(s.documentNodes,start.documentNodes);
          assert.equal(s.nodes,start.nodes);
        } else assert.notEqual(s.anchor.key,start.anchor.key);
        if (round===1) first.set(i,s);
        else {
          const prior = first.get(i);
          assert.equal(s.anchor.key,prior.anchor.key);
          assert(Math.abs(s.anchor.offset-prior.anchor.offset)<=2);
        }
      }
    }
  }
  async function changeSession(phase) {
    // Click the real conversation switcher. Blur alone leaves the editor mounted.
    await click(button("离线文档与目录恢复"));
    await field.waitFor({state:"detached"});
    const after = await sample(phase,true);
    if (stress) assert.deepEqual(after.undo,{steps:0,text:0,br:0});
    assert(after.nodes < samples[0].nodes+10,"history survived editor disposal");
  }
  try {
    await focus();
    for (let i=0; i<=32; i++) {
      if ([2,12,22,32].includes(i)) (await sample(i-2,i===2 || i===32)).cycles = i;
      if (i===32) break;
      await page.keyboard.press("/");
      await menu.waitFor({state:"visible"});
      await page.keyboard.press("Escape");
      await wait(240);
      await menu.waitFor({state:"hidden"});
      await page.keyboard.press("Backspace");
      await wait(90);
      assert.equal(await field.textContent(),"");
    }
    await wait(2000);
    await sample("idle");
    // Same editor, one visible insertion and one deletion per cycle, no menu.
    // With warmup included, the first 32 cycles were candidate interactions.
    for (let i=33;i<=(stress ? 680 : 42);i++) {
      await page.keyboard.press("x");
      await wait(40);
      assert.equal(await field.textContent(),"x");
      await page.keyboard.press("Backspace");
      await wait(40);
      assert.equal(await field.textContent(),"");
      if ([42,100,250,400,500,550,600,680].includes(i)) {
        (await sample("plain-"+(i-32),[42,500,680].includes(i))).cycles = i;
      }
    }
    const baseline = samples[0], end = samples.at(-1);
    for (const s of samples) {
      assert.equal(s.listeners,baseline.listeners);
      assert.equal(s.documents,1);
      assert.equal(s.documentNodes,baseline.documentNodes);
    }
    if (stress) {
      for (const s of samples.filter(s=>s.undo)) {
        const steps = Math.min(1000,2*s.cycles);
        assert.deepEqual(s.undo,{steps,text:steps,br:steps/2});
        assert.equal(s.nodes-baseline.nodes,s.undo.text+s.undo.br-baseline.undo.text-baseline.undo.br);
      }
      for (const s of samples.filter(s=>s.cycles>=500)) assert.equal(s.nodes,end.nodes,"continued growth past 500 cycles");
    }
    await page.keyboard.press("Tab");
    const blur = await sample("tab",true);
    if (stress) assert.deepEqual(blur.undo,end.undo);
    await changeSession("change");
    if (stress) {
      // Arrow navigation itself must not allocate undo entries. Committing
      // /goal then replacing the selection with / creates one step per cycle.
      await click(button("笔记编辑器的布局检查"));
      await wait(420);
      await focus();
      await page.keyboard.press("/");
      await menu.waitFor({state:"visible"});
      const before = await sample("switch-0",true);
      for (let i=0;i<30;i++) {
        await page.keyboard.press("ArrowDown");
        await wait(80);
        await page.keyboard.press("Tab");
        await wait(240);
        await menu.waitFor({state:"hidden"});
        assert.equal((await field.textContent()).trim(),"/goal");
        await page.keyboard.press("ControlOrMeta+a");
        await page.keyboard.insertText("/");
        await menu.waitFor({state:"visible"});
      }
      const switched = await sample("switch-30",true);
      assert.deepEqual(before.undo,{steps:1,text:1,br:0});
      assert.deepEqual(switched.undo,{steps:31,text:31,br:0});
      assert.equal(switched.nodes-before.nodes,30);
      assert.equal(switched.documentNodes,before.documentNodes);
      assert.equal(switched.listeners,before.listeners);
      await page.keyboard.press("Escape");
      await wait(240);
      await menu.waitFor({state:"hidden"});
      await page.keyboard.press("Backspace");
      await wait(200);
      await changeSession("change-after-switch");
    }
    await page.reload();
    await page.waitForFunction(()=>window.ktpaneReady && window.ktpaneChat?.()?.viewport>0);
    await sample("reload");
    if (stress) await scroll();
    return {browser:browser.version(),samples,control:stress ? await nativeControl(browser) : undefined};
  } finally {await cdp.detach();}
}
