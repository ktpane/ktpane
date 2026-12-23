// Run against the chat fixture in a fresh local browser context.
// Drive the actual Canvas hit targets. ktpaneChat only returns measured geometry and fixture counters.
export default async function chat(page) {
  const url = new URL(page.url());
  if (!/^http:\/\/(localhost|127\.0\.0\.1):\d+$/.test(url.origin) || url.searchParams.get("page") !== "chat") {
    throw Error("Open the local ?page=chat workbench first");
  }
  const passed = [], errors = [];
  let step = "open";
  const onError = e => errors.push(e.message);
  page.on("pageerror", onError);
  const check = (ok, value) => {
    if (!ok) throw Error(step + " " + JSON.stringify(value));
  };
  const measure = () => page.evaluate(() => window.ktpaneChat());
  const ready = () => page.waitForFunction(() => window.ktpaneChat?.()?.viewport > 0 && window.ktpaneReady);
  const wait = async (ms = 260) => {
    await page.waitForTimeout(ms);
    await page.evaluate(() => new Promise(resolve => requestAnimationFrame(() => requestAnimationFrame(() => resolve(true)))));
  };
  const item = (name, role = "button") => page.getByRole(role, {name, exact: typeof name === "string"}).last();
  const point = async (name, role) => {
    const b = await item(name, role).boundingBox({ timeout: 3600 });
    const size = page.viewportSize();
    check(b && b.width && b.height && b.y >= 0 && b.x >= 0 && b.y+b.height <= size.height+1 &&
        b.x+b.width <= size.width+1, {name: String(name), role, b});
    return [b.x + b.width/2, b.y + b.height/2];
  };
  const touch = async (name, role, ms) => {
    await page.mouse.click(...await point(name, role), {delay: 42});
    await wait(ms);
  };
  const wheel = async (dx, dy, x = 720, y = 360) => {
    await page.mouse.move(x,y);
    await page.mouse.wheel(dx,dy);
    await wait(350);
  };
  const unchanged = (a,b) => check(a.anchor === b.anchor && Math.abs(a.offset-b.offset) <= 2, {a,b});
  const resize = async (width, height = 820) => {
    await page.setViewportSize({width,height});
    await wait(405);
    let field;
    const inView=()=>field && field.x >= 0 && field.x+field.width <= width+1 &&
        field.y >= 0 && field.y+field.height <= height+1;
    for(let i=0;i<20;i++) {
      field=await item(/发消息或创建任务/, "textbox").boundingBox({timeout:3000});
      if(inView()) break;
      await wait(80);
    }
    check(inView(), {width,height,field});
    return measure();
  };
  try {
    await ready();
    await wait();
    step = "A02";
    const sizes = [[1280,820],[1720,672],[1024,820],[768,480],[420,360],[320,568],[1280,820]];
    for (const [width,height] of sizes) {
      const geometry = await resize(width,height);
      check(geometry.bottom !== null && Math.abs(geometry.bottom) <= 2, {width,height,geometry});
    }
    await wheel(0,-140);
    const origin = await measure();
    check(!origin.follow, origin);
    for (const width of [1180,820,480,1180]) await resize(width);
    const restored = await resize(1280);
    unchanged(origin,restored);
    passed.push({step, anchor: restored.anchor, drift: restored.offset-origin.offset});
    await touch("回到底部");
    step = "A10";
    await touch("复制代码");
    const command = "ktpane dev --fast    # Notes · 编辑器布局检查，记录侧栏宽度、焦点、窗口尺寸以及每一轮输入后的当前文稿标识和阅读位置";
    check((await page.evaluate(()=>window.copiedCode)) === command, "copy changed the sample");
    // The code of the first round is immediately above the current answer.
    await wheel(0,-205);
    const [x,y] = await point("追加 100 行");
    await wheel(131,0,x+48,y-32);
    const before = await measure();
    check(before.codeX > 20, before);
    await touch("追加 100 行");
    await touch("工作台设置");
    await touch("深色外观", "switch");
    await touch("完成");
    const after = await measure();
    check(after.lines === 100 && Math.abs(before.codeX - after.codeX) <= 2, {before,after});
    await wait(1200);
    await touch("复制代码");
    const expected = command + Array.from({length:100},(_,i)=>
      "\n"+(i+1)+"    Notes.kt    1280 × 820    paragraph = "+(i+2)).join("");
    check((await page.evaluate(()=>window.copiedCode)) === expected, "copy changed the appended lines");
    passed.push({step, codeX: after.codeX, copiedLines:101});
    await touch("回到底部");
    step = "A11";
    await touch("已完成，用时 10 秒");
    await touch("执行了命令");
    await touch(/^运行命令/);
    await wheel(0,235,900,480);
    await touch("插入并行步骤");
    await wait(780);
    const tool = await measure();
    check(tool.expanded === 3 && (await page.locator("body").ariaSnapshot()).includes("检查目录"), tool);
    await touch("查看");
    await touch("参数");
    check((await measure()).tab === 1 && (await page.locator("body").ariaSnapshot()).includes("ls -A Notes"),
      "wrong tool selected in inspector");
    await touch("对话", "tab", 500);
    const back = await measure();
    check(back.expanded === 3 && back.tab === 1 && !back.trajectory, back);
    unchanged(tool,back);
    await point("查看");
    await touch(/^检查格式 失败/);
    await wheel(0,270,885,362);
    await touch("重试");
    await item(/^重试格式检查 已完成/).waitFor({state:"visible",timeout:4500});
    check((await measure()).expanded === 4, "retry lost expansion");
    passed.push({step, restored: back.anchor, drift: back.offset-tool.offset, retry: true});
    step = "A12";
    await touch(/发消息或创建任务/, "textbox");
    await page.keyboard.insertText("测试草稿");
    await page.keyboard.press("ArrowLeft");
    await wait();
    const original = (await measure()).selection;
    await touch("模拟审批", "button", 520);
    await touch("详情", "button", 480);
    await point("关闭详情");
    await page.keyboard.press("Escape");
    await wait(330);
    const first = await measure();
    check(first.request && first.decisions === 0, first);
    await item("关闭详情").waitFor({state:"hidden",timeout:3000});
    await touch("拒绝");
    const denied = await measure();
    check(!denied.request && denied.decisions === 1 && String(original) === String(denied.selection), denied);
    check((await page.locator("body").ariaSnapshot()).includes("测试草稿"), "lost draft");
    await touch("模拟审批", "button", 520);
    const previous = (await measure()).request;
    await touch("模拟审批", "button", 520);
    const replacement = await measure();
    check(replacement.request > previous && replacement.decisions === 1, replacement);
    const allow = await point("允许一次");
    await page.mouse.dblclick(...allow, {delay:32});
    await wait();
    const grant = await measure();
    check(!grant.request && grant.decisions === 2, grant);
    // Enter without a focused decision button must not grant anything.
    await touch("模拟审批", "button", 520);
    await page.keyboard.down("Enter");
    await page.keyboard.down("Enter");
    await page.keyboard.up("Enter");
    await wait();
    const neutral = await measure();
    check(neutral.request && neutral.decisions === 2, neutral);
    await page.mouse.move(...await point("拒绝"));
    await page.mouse.down();
    await page.keyboard.press("Enter", {delay:32});
    await page.mouse.up();
    await wait();
    const raced = await measure();
    check(!raced.request && raced.decisions === 3 && raced.steps === first.steps, raced);
    for (const action of ["超时", "断连", "取消", "离线文档与目录恢复"]) {
      await touch("模拟审批", "button", 520);
      await touch(action);
      if (action === "离线文档与目录恢复") await touch("笔记编辑器的布局检查");
      const clean = await measure();
      check(!clean.request && clean.decisions === 3, {action, clean});
    }
    await page.reload();
    await ready();
    await wait();
    check(String(original) === String((await measure()).selection), "failed to restore selection on reload");
    await touch(/发消息或创建任务/, "textbox");
    check((await page.locator(".compose-backing-field").textContent()) === "测试草稿", "failed to restore draft on reload");
    passed.push({step, decisions: raced.decisions});
    step = "A04";
    await touch("回放回答");
    await page.waitForFunction(() => window.ktpaneChat().current >= 500, null, {timeout: 20000});
    await wheel(0, -320);
    const paused = await measure();
    check(!paused.follow && paused.current < 1000, paused);
    await touch("加载更早历史");
    const inserted = await measure();
    unchanged(paused, inserted);
    check(inserted.steps === paused.steps + 1 && inserted.current > paused.current, {paused,inserted});
    await touch("回到底部");
    await page.waitForFunction(() => window.ktpaneChat().current === 1000, null, {timeout: 20000});
    await wait();
    const end = await measure();
    check(end.follow && end.bottom !== null && Math.abs(end.bottom) <= 2 && end.height > 3 * end.viewport && end.verified, end);
    await wheel(0,-260);
    const history = await measure();
    await touch("回放回答");
    const next = await measure();
    check(!next.follow && next.steps === history.steps + 1, next);
    unchanged(history, next);
    await touch("停止回放");
    await touch("回到底部");
    passed.push({step, updates: end.current, height: end.height, viewport: end.viewport, gap: end.bottom});

    step = "EMOJI";
    const searches = () => page.getByRole("textbox", {name: "搜索表情", exact: true});
    const clearBtn = () => page.getByRole("button", {name: "清除搜索", exact: true});
    const poll = async (fn, label, tries = 60) => {
      for (let i = 0; i < tries; i++) {
        if (await fn()) return;
        await wait(60);
      }
      check(false, label);
    };
    const searchFor = async (term, cellName) => {
      if (await clearBtn().count()) {
        await page.keyboard.press("ControlOrMeta+a");
        await page.keyboard.press("Backspace");
        await poll(async () => !(await clearBtn().count()), "clear query not applied");
      }
      await page.keyboard.insertText(term);
      // CMP batches native input events onto the next animation frame checkpoint.
      await poll(async () => (await clearBtn().count()) === 1, "search query not applied: " + term);
      await item(cellName, "button").waitFor({state: "attached", timeout: 4000});
      let prev = null;
      for (let i = 0; i < 20; i++) {
        const b = await item(cellName, "button").boundingBox();
        if (prev && Math.abs(b.x - prev.x) < 1 && Math.abs(b.y - prev.y) < 1) break;
        prev = b;
        await wait(50);
      }
      await wait(60);
    };
    await touch(/发消息或创建任务/, "textbox");
    await page.keyboard.press("End");
    await wait();
    await touch("插入表情", "button", 340);
    check(!(await page.getByRole("dialog").count()) && (await searches().count()) === 1, "picker should be non-modal popup");
    await searchFor("红心", "红心");
    await page.keyboard.press("Enter", {delay: 24});
    await poll(async () => (await measure()).selection[1] === 6, {sel: await measure()});
    check((await searches().count()) === 1, "popup closed after first Enter");

    await searchFor("party popper", "拉炮彩带");
    await page.keyboard.press("Enter", {delay: 24});
    await poll(async () => (await measure()).selection[1] === 8, {sel: await measure()});
    check((await searches().count()) === 1, "popup closed after second Enter");

    // Esc 1 clears the query and keeps the picker; Esc 2 closes the picker only.
    await page.keyboard.press("Escape");
    await poll(async () => !(await clearBtn().count()), "first Escape did not clear query");
    check((await searches().count()) === 1, "first Escape closed picker with non-empty query");
    await page.keyboard.press("Escape");
    await poll(async () => !(await searches().count()), "second Escape did not close picker");
    check(!(await page.getByRole("dialog").count()) && (await item(/发消息或创建任务/, "textbox").count()), "outer chat dismissed by picker Escape");

    await touch(/发消息或创建任务/, "textbox");
    await page.keyboard.press("End");
    await wait();
    const composerText = await page.locator(".compose-backing-field").textContent();
    check(composerText === "测试草稿❤️🎉", {composerText});
    passed.push({step, mode: "non-modal", continuous: ["❤️", "🎉"], layeredEscape: true, text: composerText});
    check(!errors.length, errors);
    return passed;
  } finally {
    page.off("pageerror", onError);
  }
}
