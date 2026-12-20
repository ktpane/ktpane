// On the local site, run playwright-cli run-code --filename tests/website-preview-quality.mjs.
// Exercise the actual docs iframe, including pixel output that the semantics tree cannot verify.
async page => {
  const origin = new URL(page.url()).origin;
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(origin)) throw Error("Local preview required");
  const tab = await page.context().newPage();
  tab.setDefaultTimeout(8000);
  const errors = [], results = {};
  tab.on("pageerror", error => errors.push(error.message));
  const viewer = tab.locator(".viewer").first();
  const frame = viewer.locator("iframe");
  const inside = frame.contentFrame();
  const check = (value, message) => { if (!value) throw Error(message); };
  async function settle() {
    await tab.waitForFunction(() => {
      const f = document.querySelector(".viewer iframe");
      return f?.contentWindow.ktpaneReady && f.contentWindow.ktpanePreviewHeight > 0 &&
        f.clientHeight >= f.contentWindow.ktpanePreviewHeight && f.clientWidth === f.contentWindow.innerWidth;
    });
    await viewer.scrollIntoViewIfNeeded();
    await tab.waitForTimeout(300);
    return frame.evaluate(el => [el.clientHeight, el.contentWindow.ktpanePreviewHeight]);
  }
  async function open(slug, width) {
    await tab.setViewportSize({ width, height: 970 });
    await tab.goto(origin + "/components/" + slug + "/");
    await viewer.scrollIntoViewIfNeeded();
    return settle();
  }
  const button = name => inside.getByRole("button", {name, exact:true}).first();
  async function center(target) {
    const box = await target.boundingBox();
    check(box?.width && box.height, "Missing preview control");
    return {x:box.x+box.width/2, y:box.y+box.height/2};
  }
  async function click(name) {
    const {x,y} = await center(button(name));
    await tab.mouse.click(x,y,{delay:65});
  }
  try {
    const desktop = await open("emoji-picker", 1440);
    // With the font missing the labels still exist. Measure warm pixels in the smile tile only.
    const smile = inside.getByRole("button", {name:/微笑/}).first();
    const bytes = await smile.screenshot();
    const pixels = await tab.evaluate(async bytes => {
      const image = await createImageBitmap(new Blob([new Uint8Array(bytes)], {type:"image/png"}));
      const canvas = document.createElement("canvas");
      canvas.width = image.width;
      canvas.height = image.height;
      const context = canvas.getContext("2d");
      context.drawImage(image,0,0);
      const data = context.getImageData(0,0,canvas.width,canvas.height).data;
      let count = 0;
      for (let i=0;i<data.length;i+=4)
        if (data[i] > 220 && data[i+1] > 100 && data[i+1] < 240 && data[i+2] < 120) count++;
      return count;
    }, Array.from(bytes));
    check(pixels > 60, "No color smile glyph: " + pixels);
    await tab.setViewportSize({width:375, height:970});
    await tab.waitForFunction(h => document.querySelector(".viewer iframe").clientHeight > h, desktop[0]);
    const mobile = await settle();
    check(mobile[1] > desktop[1], "Narrow picker should wrap");
    results.emoji = {pixels,desktop,mobile};
    await open("data-table", 375);
    const tableBounds = await frame.boundingBox();
    const lastColumn = await button("文件数 ↕").boundingBox();
    check(lastColumn?.width > 60 && lastColumn.x + lastColumn.width <= tableBounds.x + tableBounds.width,
      "Numeric column clipped on mobile");
    results.numericColumn = lastColumn.width;
    // Synchronously replacing a longer selection with several lines can briefly
    // split Blink's backing text node. Check the outline and switch back to the draft.
    await open("multi-split", 1368);
    await click("山径");
    await inside.getByText("山径.md", {exact:true}).waitFor();
    const editor = await center(inside.getByRole("textbox", {name:"编辑"}));
    await tab.mouse.click(editor.x,editor.y,{delay:70});
    await tab.keyboard.press("ControlOrMeta+a");
    await tab.keyboard.insertText("周末🌈\n\n徒步👩‍💻");
    const heading = inside.getByText("徒步👩‍💻", {exact:true}).first();
    await heading.waitFor();
    await click("海岸");
    await inside.getByText("海岸.md", {exact:true}).waitFor();
    await click("山径");
    await heading.waitFor();
    results.multiline = "retained";
    await tab.setViewportSize({width:851,height:620});
    await tab.evaluate(() => scrollTo(0,300));
    const sticky = await tab.evaluate(() => {
      const box = s => document.querySelector(s).getBoundingClientRect();
      return [box("header.top").bottom,box(".side-scroll").top,box(".side").bottom,box("footer").top];
    });
    check(Math.abs(sticky[0]-sticky[1])<1 && Math.abs(sticky[2]-sticky[3])<1, "Sidebar drift " + sticky);
    results.sticky = sticky;
    const initial = await open("plot",1320);
    await click("数据表");
    await button("收起表格").waitFor();
    const expanded = await settle();
    await click("收起表格");
    await button("数据表").waitFor();
    const collapsed = await settle();
    check(expanded[0]>initial[0] && Math.abs(initial[0]-collapsed[0])<2, "Chart resize mismatch");
    results.plot = [initial,expanded,collapsed];
    await open("lane-board", 1440);
    const start = await center(button("设计"));
    const middle = await center(button("文档"));
    await tab.mouse.move(start.x,start.y);
    await tab.mouse.down();
    await tab.mouse.move(middle.x, middle.y + 64, {steps:18});
    await tab.mouse.up();
    await tab.waitForTimeout(420);
    const moved = await center(button("设计"));
    check(Math.abs(moved.x-middle.x)<5 && moved.y>middle.y+30, "Card did not move into second lane");
    await click("撤销");
    await tab.waitForTimeout(420);
    const restored = await center(button("设计"));
    check(Math.abs(restored.x-start.x)<5, "Card did not return on undo");
    results.board = [start,moved,restored];
    await tab.emulateMedia({reducedMotion:"reduce"});
    await open("notification", 375);
    const first = await center(button("归档"));
    await click("归档");
    await button("撤销").waitFor();
    await settle();
    const again = await center(button("归档"));
    check(Math.hypot(again.x-first.x,again.y-first.y)<2, "Archive button shifted");
    await tab.mouse.click(first.x,first.y,{delay:70});
    await inside.getByText(/已归档文稿 2/).first().waitFor();
    await click("撤销");
    await inside.getByText(/已恢复文稿 1/).first().waitFor();
    await click("撤销");
    await inside.getByText(/已恢复文稿 2/).first().waitFor();
    results.archive = [first,again];
    if (errors.length) throw Error(JSON.stringify(errors));
    return results;
  } finally { await tab.close(); }
}
