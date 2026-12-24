// Pass a fresh local Playwright page on ?page=feed, ?page=chat, or the Tabs.kt consumer.
import assert from "node:assert/strict";

export default async function tabs(page, scene) {
  const url = new URL(page.url());
  assert.ok(["localhost", "127.0.0.1"].includes(url.hostname));
  const errors = [];
  const record = error => errors.push(error.message);
  page.on("pageerror", record);
  const byRole = (name, role = "tab") => page.getByRole(role, {name, exact: true}).first();
  const click = async (name, role) => {
    const box = await byRole(name, role).boundingBox({timeout: 10000});
    assert.ok(box?.width && box.height, name);
    await page.mouse.click(box.x + box.width/2, box.y + box.height/2, {delay: 45});
  };
  const key = k => page.keyboard.press(k, {delay: 45});
  const expect = async text => {
    await page.getByText(text, {exact: true}).first().waitFor({state:"attached",timeout:3500});
  };
  const selected = async name => {
    await page.getByRole("tab", {name, exact:true, selected:true}).first()
      .waitFor({state:"attached",timeout:3500});
  };
  try {
    if (scene === "feed") {
      await click("发现");
      await selected("发现");
      await expect("1000 条");
      await page.mouse.move(310,450);
      await page.mouse.wheel(0,850);
      const anchor = first => page.waitForFunction(first => {
        const row = window.ktpaneFeed().feed;
        return row && (first ? row.key === "1" && row.offset === 0 : Number(row.key) > 1);
      },first,{timeout:4000});
      await anchor(false);
      await click("发现");
      await anchor(true);
      for (const [k, label, count] of [["ArrowRight","关注",375],["End","收藏",4],["Home","发现",1000]]) {
        await key(k);
        await selected(label);
        await expect(count+" 条");
      }
      await click("搜索动态", "textbox");
      await page.keyboard.insertText("@lin");
      await page.waitForTimeout(350);
      const count = async () => (await page.locator("body").ariaSnapshot()).match(/text: (\d+) 条/)?.[1];
      const filtered = Number(await count());
      assert.ok(filtered > 0 && filtered < 1000, "search must reduce the list");
      await click("关注");
      await selected("关注");
      await click("发现");
      await selected("发现");
      assert.equal(Number(await count()),filtered);
      await click("清空搜索","button");
      await expect("1000 条");
    } else if (scene === "chat") {
      await click("对话");
      await page.waitForFunction(() => window.ktpaneChat()?.viewport > 0 && window.ktpaneChat().anchor != null);
      const before = await page.evaluate(() => window.ktpaneChat());
      for (const [k, label, target] of [["ArrowRight","轨迹",true],["ArrowLeft","对话",false]]) {
        await key(k);
        await selected(label);
        await page.waitForFunction(v => window.ktpaneChat().trajectory === v,target,{timeout:4000});
      }
      await page.waitForFunction(({anchor,offset}) => {
        const now = window.ktpaneChat();
        return now.viewport > 0 && now.anchor === anchor && Math.abs(now.offset - offset) <= 2;
      },before,{timeout:4000});
    } else {
      assert.equal(scene, "consumer");
      const state = (index,n) => expect("selected "+index+" calls "+n);
      await click("Alpha");
      await state(0,1);
      await key("Home");
      await key("ArrowRight");
      await state(1,2);
      await click("Draft");
      await state(0,3);
      await key("ArrowRight");
      await page.waitForTimeout(180);
      await state(0,3);
      await key("Enter");
      await state(1,4);
      await key("End");
      await key("Space");
      await state(2,5);
      await click("Red","radio");
      await state(0,6);
      await key("ArrowLeft");
      await state(2,7);
      await click("One","radio");
      await state(0,8);
      await key("ArrowLeft");
      await state(1,9);
      await click("Hold");
      await state(0,10);
      await key("End");
      await key("Enter");
      await state(2,11);
      await click("Actions","button");
      await page.waitForTimeout(450);
      await key("ArrowDown");
      await key("Enter");
      await state(2,12);
      await page.waitForTimeout(380);
      const target = await page.getByText("Context",{exact:true}).first().boundingBox({timeout:2000});
      await page.mouse.click(target.x+5,target.y+5,{button:"right",delay:60});
      await page.waitForTimeout(400);
      await key("ArrowUp");
      await key("Enter");
      await state(2,13);
      await click("Filter","checkbox");
      await state(0,14);
      await click("移除 Filter","button");
      await state(1,15);
      await click("Disabled","button");
      await page.waitForTimeout(180);
      await state(1,15);
      const step = page.getByRole("button",{name:/1 First/}).first();
      const bounds = await step.boundingBox({timeout:2000});
      await page.mouse.click(bounds.x+10,bounds.y+10,{delay:60});
      await state(0,16);
      await key("ArrowDown");
      await state(2,17);
      await key("ArrowDown");
      await page.waitForTimeout(180);
      await state(2,17);
    }
    assert.deepEqual(errors, []);
  } finally {
    page.off("pageerror", record);
  }
}

// node tests/reuse-tabs.mjs <workbench origin> <Tabs.kt consumer origin>
if (process.argv[1] && import.meta.url === (await import("node:url")).pathToFileURL(process.argv[1]).href) {
  const {createRequire} = await import("node:module");
  const {chromium} = createRequire(import.meta.url)("playwright");
  const origins = process.argv.slice(2).map(input => {
    const url = new URL(input);
    assert.ok(url.protocol === "http:" && ["localhost", "127.0.0.1"].includes(url.hostname));
    return url.origin;
  });
  assert.equal(origins.length, 2);
  const browser = await chromium.launch({args:["--enable-unsafe-swiftshader"]});
  try {
    for (const [scene, width] of [["consumer",1280],["feed",1280],["chat",1280],["feed",380],["chat",380]]) {
      const origin = origins[Number(scene === "consumer")];
      const page = await browser.newPage({
        viewport:{width,height:820}, reducedMotion:width === 380 ? "reduce" : "no-preference",
        serviceWorkers:"block",
      });
      try {
        await page.routeWebSocket("**/*", socket => socket.close());
        await page.route("**/*", route => new URL(route.request().url()).origin === origin
          ? route.continue() : route.abort());
        await page.goto(origin+"/?page="+scene);
        await page.waitForFunction(() => window.ktpaneReady);
        await page.getByRole("tab").first().waitFor({state:"attached"});
        await tabs(page,scene);
        console.log("PASS",scene,width);
      } finally {
        await page.close();
      }
    }
  } finally {
    await browser.close();
  }
}
