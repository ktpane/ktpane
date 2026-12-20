// Verify the foreground changed before relying on any still image. Neither
// pixels nor accessibility alone prove that an editor reopened the same draft.
import assert from "node:assert/strict";

export default async function roundtrip(page, {out}) {
  const button = name => page.getByRole("button",{name,exact:true}).last();
  const editor = button("关闭编辑器");
  const field = page.locator(".compose-backing-field");
  const wait = ms => page.waitForTimeout(ms);
  async function click(name) {
    const box = await button(name).boundingBox();
    assert(box && box.width>0 && box.height>0, name);
    await page.mouse.click(box.x+box.width/2,box.y+box.height/2,{delay:55});
    await wait(420);
  }
  async function open() {
    await page.waitForFunction(()=>window.ktpaneReady && window.ktpaneFeed?.()?.detail);
    await wait(350);
    await click("回复当前笔记");
    await editor.waitFor({state:"visible"});
    await field.waitFor({state:"attached"});
  }
  const still = async label => page.screenshot({path:out+"/roundtrip-"+label+".png",
    clip:{x:270,y:90,width:484,height:620}});
  const changed = async (a,b) => page.evaluate(async ([a,b])=>{
    const canvas=document.createElement("canvas");
    canvas.width=484;
    canvas.height=620;
    const context=canvas.getContext("2d",{willReadFrequently:true});
    async function pixels(data) {
      const img=new Image();
      img.src="data:image/png;base64,"+data;
      await img.decode();
      context.drawImage(img,0,0);
      return context.getImageData(0,0,484,620).data;
    }
    const x=await pixels(a), y=await pixels(b);
    let diff=0;
    for(let n=0;n<x.length;n+=4) if(Math.abs(x[n+1]-y[n+1])>10) diff++;
    return diff;
  },[a.toString("base64"),b.toString("base64")]);
  const before=await still("closed");
  await open();
  const inside=await still("open");
  const active = async (picture) => await editor.isVisible() && await changed(before,picture)>500;
  assert(!await active(before),"stale image paired with new tree was accepted");
  assert(await active(inside),"editor did not paint");
  await page.keyboard.press("Escape");
  await editor.waitFor({state:"hidden"});
  await wait(470);
  const after=await still("after");
  assert(await changed(inside,after)>500);
  const symbols="👩🏽‍💻 🇨🇳 ❤️ #️⃣ 👨‍👩‍👧‍👦";
  const text=Array.from({length:30},(_,i)=>i===0 || i===29 ? symbols : "正文第"+(i+1)+"行").join("\n");
  await open();
  await page.keyboard.insertText(text);
  await wait(360);
  assert.equal(await field.textContent(),text);
  await page.keyboard.press("ControlOrMeta+a");
  await wait(120);
  // Browser clipboard is a per-test stub installed by workbench.mjs.
  await field.evaluate(el => {
    // Compose handles native copy on the DOM event and can immediately
    // collapse the selection. Read the payload it writes, not that later range.
    window.beforeCopy = el.getRootNode().getSelection()?.toString();
    const put = DataTransfer.prototype.setData;
    DataTransfer.prototype.setData = function(type, data) {
      if (/^text(\/plain)?$/i.test(type)) window.copyPayload = data;
      return put.call(this, type, data);
    };
    el.addEventListener("copy", e=>{
      e.preventDefault();
    },{once:true});
  });
  await page.keyboard.press("ControlOrMeta+c");
  await wait(190);
  const copied=await page.evaluate(()=>window.copiedCode || window.copyPayload);
  const count=await page.evaluate(()=>[window.beforeCopy?.length,window.copiedCode?.length,window.copyPayload?.length]);
  console.log("copy sizes",count);
  assert.equal(copied,text);
  await page.keyboard.press("ArrowRight");
  await wait(150);
  const range=()=>field.evaluate(el=>{
    const s=el.getRootNode().getSelection(); return [s.anchorOffset,s.focusOffset]
  });
  const selection=await range();
  await click("预览");
  assert((await page.locator("body").ariaSnapshot()).includes(symbols));
  await page.screenshot({path:out+"/unicode-preview.png"});
  await click("编辑");
  await field.waitFor({state:"attached"});
  assert.equal(await field.textContent(),text);
  await click("取消");
  await click("保存");
  await editor.waitFor({state:"hidden"});
  await page.reload();
  await open();
  assert.equal(await field.textContent(),text);
  assert.deepEqual(await range(),selection);
  assert.equal(await page.evaluate(()=>window.ktpaneFeed().drafts),1);
  return {staleRejected:true,changed:[await changed(before,inside),await changed(inside,after)],
    lines:30,selection,preview:true,restored:true,copy:await page.evaluate(()=>window.copiedCode?"clipboard adapter":"copy event data")};
}
