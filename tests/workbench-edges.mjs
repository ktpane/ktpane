// Inspect the actual CMP suggestions and native backing field separately.
// Application popups are observable in Chromium, the macOS input method window isn't.
import assert from "node:assert/strict";

export default async function edges(page, {out}) {
  const origin = new URL(page.url()).origin;
  const samples = [], menu = page.locator('[aria-label="输入建议"]').first();
  const input = page.locator(".compose-backing-field");
  const tree = () => page.locator("body").ariaSnapshot();
  const wait = () => page.waitForTimeout(330);
  const has = async () => menu.waitFor({state:"visible"});
  const hide = async () => {
    await page.keyboard.press("Escape");
    await menu.waitFor({state:"hidden"});
    assert(await input.evaluate(el => el.getRootNode().activeElement === el));
  };
  const replace = async text => {
    // No settle between select-all and paste. Two different documents
    // deliberately have the same @ offset and the same empty query.
    await page.keyboard.press("ControlOrMeta+a");
    await page.keyboard.insertText(text);
    await wait();
    assert.equal(await input.textContent(),text);
  };
  for (const [width,height] of [[1024,820],[420,360],[320,568],[680,420]]) {
    await page.setViewportSize({width,height});
    await page.goto(origin+"/?page=compose");
    await page.waitForFunction(()=>window.ktpaneReady);
    await wait();
    const b=await page.getByRole("textbox").first().boundingBox();
    await page.mouse.click(b.x+b.width/2,b.y+b.height/2,{delay:62});
    await input.waitFor({state:"attached"});
    if(width===1024) {
      const text="甲 👩🏽‍💻 🇨🇳 ❤️ #️⃣ 👨‍👩‍👧‍👦 á कि 乙";
      await replace(text);
      await page.keyboard.press("Home");
      await wait();
      await page.screenshot({path:out+"/unicode.png"});
      await page.keyboard.press("End");
    }
    for (const prefix of ["", "你好".repeat(width<420 ? 3 : 5)+" ", "首行\n\n\n\n\n\n末行 "]) {
      await replace(prefix + "@");
      await has();
      const p=await menu.boundingBox();
      const caret=(await tree()).match(/光标 (\d+) (\d+) (\d+)/);
      assert(caret && p && p.width && p.height);
      const [x,t,bottom]=caret.slice(1).map(Number);
      const right = x+p.width>width;
      const above = p.y < t;
      const error = Math.abs(above ? t-2-p.height-p.y : p.y-bottom-2);
      samples.push({width,height,above,right,error,caret:[x,t,bottom],popup:p});
      assert(p.x>=-1 && p.y>=-1 && p.x+p.width<=width+1 && p.y+p.height<=height+1,
        JSON.stringify(samples.at(-1)));
      assert(Math.abs(p.x-Math.min(x,width-p.width))<=2 && error<=2,JSON.stringify(samples.at(-1)));
      await hide();
    }
  }
  assert(samples.some(s=>s.above) && samples.some(s=>!s.above) && samples.some(s=>s.right));
  return samples;
}
