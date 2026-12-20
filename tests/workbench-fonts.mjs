// Compare painted CMP pixels with the same editor after a failed local font
// request. Reading back the backing text alone also passed before the fix.
import assert from "node:assert/strict";

export default async function fonts(page, {out}) {
  const {origin} = new URL(page.url());
  const field = page.locator(".compose-backing-field");
  const samples = [];
  const font = "**/files/noto-devanagari.woff2";
  const wait = () => page.waitForTimeout(350);

  async function click(locator) {
    const b = await locator.boundingBox();
    assert(b?.width && b.height);
    await page.mouse.click(b.x+b.width/2, b.y+b.height/2, {delay:56});
    await wait();
  }
  for (const app of ["feed", "chat"]) {
    for (const missing of [true, false]) {
      let requests = 0;
      const route = async r => {
        requests++;
        if (missing) return r.fulfill({status:404, body:"missing"});
        return r.continue();
      };
      await page.route(font, route);
      await page.goto(origin + "/?page=" + app);
      await page.waitForFunction(()=>window.ktpaneReady);
      await wait();
      assert.equal(requests,1,"Devanagari font request count");
      if (app === "feed")
        await click(page.getByRole("button",{name:"回复动态 1",exact:true}).first());
      const editor = page.getByRole("textbox",{name:app==="feed" ? /写下回复/ : /发消息或创建任务/}).first();
      await click(editor);
      await field.waitFor({state:"attached"});

      const shots = [];
      for (const [i,text] of ["   ", "ककक", "किकिकि"].entries()) {
        await page.keyboard.press("ControlOrMeta+a");
        // Keep the caret fixed at the beginning. The identical leading spaces
        // isolate it from the ink, including the pre-base vowel sign.
        const value = "     " + text;
        await page.keyboard.insertText(value);
        await page.keyboard.press("Home");
        await wait();
        assert.equal(await field.textContent(), value);
        const path = out + "/" + app + "-" + (missing ? "missing" : "loaded") + "-" + i + ".png";
        shots.push((await editor.screenshot({path})).toString("base64"));
      }
      const [base, syllable, vowel] = await page.evaluate(async pngs => {
        const canvas = document.createElement("canvas");
        const ctx = canvas.getContext("2d",{willReadFrequently:true});
        const [space,ka,ki] = await Promise.all(pngs.map(async bytes=>{
          const img = new Image();
          img.src = "data:image/png;base64," + bytes;
          await img.decode();
          canvas.width = img.width;
          canvas.height = img.height;
          ctx.drawImage(img, 0, 0);
          return ctx.getImageData(10, 0, Math.min(img.width-10,120), img.height).data;
        }));
        function delta(a,b) {
          if (a.length !== b.length) throw Error("editor dimensions changed");
          let count = 0;
          for(let i=0; i<a.length; i+=4) if(Math.abs(a[i+1]-b[i+1]) > 35) count++;
          return count;
        }
        return [delta(space,ka),delta(space,ki),delta(ka,ki)];
      }, shots);
      const item = {app, missing, requests, base, syllable, vowel};
      samples.push(item);
      assert(missing ? syllable<15 : base>60 && syllable>90 && vowel>40,JSON.stringify(item));
      await page.unroute(font,route);
    }
  }
  return samples;
}
