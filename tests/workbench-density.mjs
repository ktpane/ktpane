import assert from "node:assert/strict";

// Model a 1280 × 820 backing window at four pixel ratios. Chromium device
// metrics, not the macOS Display settings or the Tauri page zoom control.
export default async function density(page) {
  const cdp = await page.context().newCDPSession(page);
  const {origin} = new URL(page.url());
  const cases = [];
  try {
    for (const deviceScaleFactor of [1,1.25,1.5,2]) {
      const width = Math.floor(1280/deviceScaleFactor);
      const height = Math.floor(820/deviceScaleFactor);
      await cdp.send("Emulation.setDeviceMetricsOverride",{width,height,deviceScaleFactor,mobile:false});
      for(const route of ["feed","chat"]) {
        await page.goto(origin+"/?page="+route);
        await page.waitForFunction(()=>window.ktpaneReady);
        await page.waitForTimeout(590);
        const result=await page.evaluate(route=>{
          const m = route==="chat" ? window.ktpaneChat() : window.ktpaneFeed();
          return {route,width:innerWidth,height:innerHeight,ratio:devicePixelRatio,
            dual:m.dual,nav:m.nav,bottom:m.bottom,viewport:m.viewport};
        },route);
        assert.equal(result.ratio,deviceScaleFactor);
        assert.equal(result.width,width);
        assert.equal(result.height,height);
        if (route==="chat") {
          assert(result.viewport>0 && result.bottom!=null && Math.abs(result.bottom)<=2,JSON.stringify(result));
          const b=await page.getByRole("textbox").first().boundingBox();
          assert(b && b.x>=0 && b.y>=0 && b.x+b.width<=width+1 && b.y+b.height<=height+1,JSON.stringify(b));
        } else {
          assert.equal(result.dual,width>=680);
          assert.equal(result.nav,width>=920?208:64);
        }
        cases.push(result);
      }
    }
    return cases;
  } finally {
    await cdp.send("Emulation.clearDeviceMetricsOverride");
    await cdp.detach();
  }
}
