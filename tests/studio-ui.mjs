// Run via tests/studio_inbox.py --ui http://127.0.0.1:PORT.
// Drive Compose in Chromium with a test transport to the actual Rust store.
// This checks the WebAssembly document and reply logic, not the WebView or Tauri ACL.
import { createRequire } from "node:module";
import { execFileSync, spawn } from "node:child_process";
import { readFileSync } from "node:fs";
import assert from "node:assert/strict";

const { chromium } = createRequire(import.meta.url)("playwright");
const base = new URL(process.argv[2]);
assert.match(base.origin, /^http:\/\/(127\.0\.0\.1|localhost):\d+$/);
const binary = process.argv[3];
const harness = process.argv.includes("--harness");
const switches = Number(process.env.STUDIO_SWITCHES || 0);
assert.ok(Number.isInteger(switches) && switches >= 0 && switches <= 1000);
const begin = args => new Promise((resolve, reject) => {
  const child = spawn(binary, ["start"]);
  let lines = "", value, updates = Promise.resolve();
  child.stdout.on("data", chunk => {
    lines += chunk;
    const parts = lines.split("\n");
    lines = parts.pop();
    for (const line of parts) {
      const item = JSON.parse(line);
      if (item.event) updates = updates.then(() => page.evaluate(raw => window.channel(raw), JSON.stringify(item.event)));
      else value = item;
    }
  });
  child.stdout.setEncoding("utf8");
  child.once("error", reject);
  child.once("close", code => {
    if (code) return reject(Error("host exit " + code));
    updates.then(() => resolve(value), reject);
  });
  child.stdin.end(JSON.stringify(args));
});
const run = (mode, request) => JSON.parse(execFileSync(binary, [mode], {
  input: JSON.stringify(request), encoding: "utf8", maxBuffer: 10 * 1024 * 1024
}));
assert.deepEqual(run("read"), {Ok: []});
const records = () => JSON.parse(readFileSync("isolated-store/inbox.json", "utf8"));
const calls = [], errors = [];
const capture = async name => {
  if (!process.env.WORKBENCH_CAPTURE) return;
  await page.waitForTimeout(350);
  await page.screenshot({path:process.env.WORKBENCH_CAPTURE + "/" + name + ".png"});
};
const browser = await chromium.launch({headless:true});
const page = await browser.newPage({viewport:{width:1280, height:820}});
page.setDefaultTimeout(5000);
const tree = () => page.locator("body").ariaSnapshot();
const shows = async label => {
  for (let i = 0; i < 40; i++) {
    if ((await tree()).includes(label)) return;
    await page.waitForTimeout(120);
  }
  throw Error("Missing " + label);
};
const click = async (name, role = "button") => {
  const item = page.getByRole(role, {name, exact:typeof name === "string"}).last();
  let box;
  for (let i=0; i<15 && !box; i++) {
    box = await item.boundingBox();
    if (!box) await page.waitForTimeout(80);
  }
  assert.ok(box && box.y > 0 && box.y + box.height < 821, String(name));
  await page.mouse.click(box.x + box.width / 2, box.y + box.height / 2, {delay:42});
  await page.waitForTimeout(280);
};
const editor = () => click(/发消息或创建任务/, "textbox");
const draft = (id = "notes") => page.evaluate(id =>
  JSON.parse(localStorage.getItem("ktpane.workbench.v1/7/harness/5/local/" + id)), id);
const ready = async () => {
  await page.waitForFunction(() => window.ktpaneChat?.()?.loaded && window.ktpaneReady, null, {timeout:20000});
  await page.waitForTimeout(450);
};
const nextPolicy = async (policy) => {
  await click("收件箱");
  await click(policy, "radio");
  await click("完成");
};
async function testUI() {
  page.on("pageerror", e => errors.push(e.message));
  await page.route("**/*", route => {
    const url = new URL(route.request().url());
    if (url.origin === base.origin || ["blob:","data:"].includes(url.protocol)) return route.continue();
    errors.push("Nonlocal request " + url.origin);
    return route.abort();
  });
  await page.exposeFunction("studioIpc", (command, args) => {
    if (harness && command === "studio_runs") return run("runs");
    if (harness && command === "studio_start") return begin(args);
    if (command === "studio_inbox") return run("read");
    if (command !== "studio_submit") throw Error("Unexpected command " + command);
    assert.ok(["normal", "delay", "refuse"].includes(args.mode));
    const result = run(args.mode, args.request);
    calls.push({ ...args, result });
    return result;
  });
  await page.addInitScript(harness => {
    window.__TAURI__ = {core: {
      Channel: harness ? class { constructor(listener) { this.onmessage = listener; } } : undefined,
      async invoke(command, args) {
        if (harness && command === "studio_watch") { window.channel = args.channel.onmessage; return; }
        if (harness && command === "studio_unwatch") { window.channel = () => {}; return; }
        const result = await window.studioIpc(command, args);
        if (result.Err) throw result.Err;
        if (command !== "studio_submit") return result.Ok;
        if (args.mode === "delay") await new Promise(resolve => setTimeout(resolve, 3000));
        return {sequence: result.Ok[0], duplicate: result.Ok[1]};
      }
    }};
  }, harness);
  await page.goto(base.origin + "/?page=chat");
  await ready();
  await capture(harness ? "studio-harness" : "studio");
  await click("工作区内修改 ▾");
  await click("仅可查看");
  await click("deepseek-flash High ▾");
  await click("deepseek-pro");
  await nextPolicy("拒收一次");
  await editor();
  const prompt = "👩🏽‍💻 你好 ";
  await page.keyboard.insertText(prompt + "@Notes");
  await shows("Notes.kt Shared/Notes.kt");
  await capture(harness ? "studio-harness-choices" : "studio-choices");
  await click("Notes.kt Shared/Notes.kt");
  await page.waitForTimeout(350);
  const original = await draft();
  assert.equal(original.model, "deepseek-pro");
  assert.equal(original.permission, "view");
  assert.equal(original.text.trimEnd(), prompt + "@Shared/Notes.kt");
  assert.deepEqual(original.references, [
    {source:"file", id:"Shared/Notes.kt", start:prompt.length, text:"@Shared/Notes.kt"}
  ]);
  await click("发送至本地宿主");
  assert.deepEqual(calls[0].result, {Err:"refused"});
  assert.deepEqual(run("read"), {Ok:[]});
  assert.deepEqual(await draft(), calls[0].request);
  await shows("宿主已拒收");
  if (harness) {
    await click("发送至本地宿主");
    await page.waitForFunction(() => window.ktpaneChat().answered === 1, null, {timeout:35000});
    const [first] = run("runs").Ok;
    assert.ok(first.matched && first.requests===1 && first.model==="deepseek-v4-pro" &&
      first.answer.includes("Shared note") && !first.answer.includes("App note"));
    assert.ok(await page.evaluate(() => ktpaneChat().updates>=3));
    await shows("Shared note");
    await capture("studio-answered");
    await click("轨迹","tab");
    await shows("permission/preset");
    await capture("studio-events");
    await click("对话","tab");
    await click("新建会话");
    await editor();
    await page.keyboard.insertText("/compact");
    await click("发送至本地宿主");
    await page.waitForFunction(() => window.ktpaneChat().answered === 1, null, {timeout:35000});
    const second=run("runs").Ok.find(r=>r.sequence===2);
    assert.equal(second.requests,0);
    assert.ok(second.events.slice(0,second.early).some(r => r.kind==="command/done"));
    await shows("命令已完成");
    await page.reload();
    await ready();
    await shows("命令已完成");
    await click("笔记编辑器的布局检查");
    await shows("Shared note");
    const persisted = run("runs").Ok;
    assert.equal(persisted.length, 2);
    for (let i=0; i<switches; i++) {
      const command = i % 2 === 0;
      await click(command ? /^(新会话|草稿) 1$/ : "笔记编辑器的布局检查");
      await shows(command ? "命令已完成" : "Shared note");
      assert.ok(!(await tree()).includes(command ? "Shared note" : "命令已完成"));
      assert.equal(await page.evaluate(() => ktpaneChat().answered), 1);
    }
    assert.deepEqual(run("runs").Ok,persisted);
    assert.equal(await page.evaluate(() => ktpaneChat().updates),0);
    console.log("Studio restored switches", switches);
    assert.deepEqual(errors,[]);
    console.log("Studio UI · Rust + local dsh · second file · actual answer · trajectory · early command · restored 2 sessions");
    return;
  }
  await nextPolicy("延迟 3 秒");
  await click("发送至本地宿主");
  assert.equal(calls[1].mode, "delay");
  assert.deepEqual(calls[1].request, calls[0].request);
  const first = records()[0];
  assert.deepEqual(first.request, calls[1].request);
  assert.match(first.files[0].content, /Shared note/);
  await editor();
  await page.keyboard.press("End");
  await page.keyboard.insertText(" 下一版");
  await page.waitForTimeout(3200);
  const edited = await draft();
  assert.ok(edited.revision > original.revision);
  assert.match(edited.text, /下一版$/);
  await shows("保留新编辑");
  await page.reload();
  await ready();
  assert.deepEqual(await draft(), edited);
  await click("收件箱");
  await shows("Shared note");
  await capture("studio-receipt");
  await click("验证去重");
  await shows("已核对重复提交");
  assert.deepEqual(calls[2].result, {Ok:[1,true]});
  assert.equal(records().length, 1);
  assert.deepEqual(await draft(), edited);
  await click("完成");
  await click("发送至本地宿主");
  await shows("宿主已收件 #2");
  assert.equal(records().length, 2);
  assert.equal(records()[1].request.text, edited.text);
  assert.equal(await draft(), null);
  await click("新建会话");
  await nextPolicy("延迟 3 秒");
  await editor();
  await page.keyboard.insertText("会话交叉测试 @离线");
  await shows("离线文档与目录恢复 本地会话");
  await page.keyboard.press("Enter");
  await page.waitForTimeout(350);
  const other = await draft("new-1");
  assert.deepEqual(other.references, [
    {source:"session",id:"session-离线文档与目录恢复",start:"会话交叉测试 ".length,text:"@离线文档与目录恢复"}
  ]);
  assert.equal(other.model, "deepseek-flash High");
  assert.equal(other.permission, "workspace");
  await click("发送至本地宿主");
  assert.equal(calls[4].mode, "delay");
  assert.deepEqual(await draft("new-1"), records()[2].request);
  // Drop the page before the acknowledgement, restart and reconcile exactly once.
  await page.reload();
  await ready();
  assert.equal(await draft("new-1"), null);
  assert.equal(await draft("notes"), null);
  await click("草稿 1");
  await click("收件箱");
  await shows("收件 #3");
  await shows("session-离线文档与目录恢复");
  assert.equal(records().length, 3);
  assert.deepEqual(run("read").Ok, records());
  const key = "ktpane.workbench.v1/7/harness/5/local/notes";
  await page.evaluate(key => {
    localStorage.setItem(key, '{"text":');
    localStorage.setItem(key.replace(/notes$/, "docs"), "1 3 1\n0\tApp/Notes.kt\t@App/Notes.kt\n@App/Notes.kt");
  }, key);
  await page.reload();
  await ready();
  await shows("旧草稿无法解析");
  assert.equal(await page.evaluate(key => localStorage.getItem(key), key), '{"text":');
  const legacy = await draft("docs");
  assert.deepEqual(legacy.selection, [1, 3]);
  assert.deepEqual(legacy.references, [{id:"App/Notes.kt",source:"file",text:"@App/Notes.kt",start:0}]);
  await editor();
  await page.keyboard.insertText("独立的新草稿");
  await shows("旧草稿已单独备份");
  assert.deepEqual(await page.evaluate(() => Object.entries(localStorage)
    .filter(([key]) => key.includes("/harness-recovery/5/local/notes/")).map(([,value]) => value)), ['{"text":']);
  assert.equal((await draft()).text, "独立的新草稿");
  assert.deepEqual(errors, []);
  console.log("Studio UI · 2 sessions + 2 model/access pairs · file and session references · refusal · delayed reply protects new draft · reload before ack · dedup · confirmed clear · legacy and damaged draft handling");
}
try {
  await testUI();
} catch (error) {
  console.error((await tree()).slice(-480), calls, errors);
  throw error;
} finally {
  await browser.close();
}
