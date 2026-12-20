import assert from "node:assert/strict";

export default async function layout(page) {
  const {origin} = new URL(page.url());
  const wait = (ms=270) => page.waitForTimeout(ms);
  const tree = () => page.locator("body").ariaSnapshot();
  const hit = async (role,name) => {
    const b = await page.getByRole(role,{name, exact:true}).first().boundingBox();
    assert(b && b.width && b.height, name);
    await page.mouse.click(b.x+b.width/2,b.y+b.height/2,{delay:42});
    if (role === "textbox") await page.waitForFunction(() => document.querySelector("compose-component")
      ?.firstElementChild?.shadowRoot?.activeElement?.matches(".compose-backing-field"));
    await wait();
  };
  const go = async route => {
    await page.goto(origin+"/?page="+route);
    await page.waitForFunction(()=>window.ktpaneReady);
    await wait(400);
  };
  const passed = [];
  await hit("textbox","样本名称");
  await page.keyboard.insertText("系统");
  await page.keyboard.press("ControlOrMeta+a");
  await page.keyboard.insertText("个人收件箱");
  await wait(610);
  assert.match(await tree(), /名称可用/);
  assert.doesNotMatch(await tree(), /该名称已保留/);
  await hit("switch","深色外观");
  await wait();
  await hit("textbox","样本名称");
  assert.equal(await page.locator(".compose-backing-field").evaluate(f => f.textContent),"个人收件箱");
  await hit("button","2026-12-20");
  await page.keyboard.press("Escape");
  await wait();
  await hit("button","+");
  const quantity = async n => {
    const re = new RegExp('slider "样本数量": "' + n + '"');
    for (let i=0;i<20;i++) {
      if (re.test(await tree())) return;
      await wait(100);
    }
    assert.match(await tree(), re);
  };
  await quantity(21);
  await page.keyboard.press("Shift+Tab");
  await page.keyboard.press("ArrowRight");
  await wait();
  await quantity(22);
  for (const width of [560,1024]) {
    await page.setViewportSize({width,height:820});
    await wait(400);
    await quantity(22);
    assert.match(await tree(),/名称可用/);
  }
  passed.push({step:"A15", invalidated:true,keyboard:true});
  await go("streams");
  assert.match(await tree(),/200 subscriptions · 0 listeners · 0 stale decisions/);
  passed.push({step:"A13",sessions:2,cycles:100,listeners:0});
  const dimensions = [[320,568],[420,360],[768,480],[1024,820],[1280,820],[1720,672],
    ...[679,680,681,919,920,921].map(w=>[w,640])];
  for(const route of ["feed","chat"]) {
    await go(route);
    for (const [width,height] of dimensions) {
      await page.setViewportSize({width,height});
      await wait(350);
      const m = await page.evaluate(route => route === "feed" ? window.ktpaneFeed() : window.ktpaneChat(),route);
      if(route === "feed") {
        assert.equal(m.dual,width>=680);
        assert.equal(m.nav,width>=920 ? 208 : width>=420 ? 64 : 48);
        assert(m.selected && m.detail,JSON.stringify(m));
      } else {
        assert(m.viewport > 0 && m.follow && m.bottom!=null && Math.abs(m.bottom)<=2,JSON.stringify(m));
        const b=await page.getByRole("textbox").first().boundingBox();
        assert(b && b.x>=0 && b.y>=0 && b.x+b.width<=width+1 && b.y+b.height<=height+1,JSON.stringify(b));
      }
      passed.push({route,width,height,selected:m.selected,bottom:m.bottom});
    }
  }
  return passed;
}
