// Run against a fresh minimal app containing only tests/consumer/App.kt.
import { createRequire } from "node:module";
import assert from "node:assert/strict";

const origin = new URL(process.argv[2]).origin;
assert.match(origin, /^http:\/\/(127\.0\.0\.1|localhost):\d+$/);
const { chromium } = createRequire(import.meta.url)("playwright");
const browser = await chromium.launch();
try {
  const page = await browser.newPage({ viewport: { width: 1040, height: 740 } });
  const failures = [];
  page.on("pageerror", error => failures.push(error.message));
  await page.goto(origin);
  await page.waitForFunction(() => window.ktpaneReady);
  const body = page.locator("body");
  const input = page.getByRole("textbox", { name: "输入 @all 或 @lab" }).first();
  const key = key => page.keyboard.press(key, { delay: 30 });
  async function has(text, visible = true) {
    const until = Date.now() + 3500;
    while (Date.now() < until) {
      if ((await body.ariaSnapshot()).includes(text) === visible) return;
      await page.waitForTimeout(35);
    }
    throw Error(JSON.stringify({ text, visible, tree: await body.ariaSnapshot(), failures }));
  }
  async function click(target) {
    const box = await target.boundingBox({ timeout: 3000 });
    assert(box?.width && box.height);
    await page.mouse.click(box.x + box.width/2, box.y + box.height/2, { delay: 65 });
  }
  const press = name => click(page.getByRole("button", { name, exact: true }).first());
  const field = page.locator(".compose-backing-field");
  await has("样品登记");
  await has("检查单");
  const width = (await input.boundingBox()).width;
  await press("隐藏检查单");
  await has("打开检查单");
  await page.waitForTimeout(500);
  assert(Math.abs((await input.boundingBox()).width - width - 160) <= 1);
  await press("打开检查单");
  await has("隐藏检查单");
  await page.waitForTimeout(500);
  assert(Math.abs((await input.boundingBox()).width - width) <= 1);

  await click(input);
  await field.waitFor({ state: "attached" });
  await page.keyboard.insertText("@all");
  await has("一号仓");
  await has("二号仓");
  await has("复检室");
  await page.keyboard.press("ArrowDown");
  await page.keyboard.press("Enter");
  await has("选择 bins/42");
  await has("关联 bins/42@0");
  await page.keyboard.insertText(" 👩🏽‍💻 @lab");
  await has("一号仓", false);
  await has("复检室");
  await key("Enter");
  await has("选择 labs/42");
  const text = "@样品 👩🏽‍💻 @样品";
  const refs = "关联 bins/42@0, labs/42@" + text.lastIndexOf("@");
  const files = "附件 B/标签.pdf 正常, A/标签.pdf 失败";
  await has(refs);
  await has(files);
  await page.keyboard.insertText(" 甲乙");
  const value = text + " 甲乙";
  await has("正文 " + value);
  await key("Shift+ArrowLeft");
  await key("Shift+ArrowLeft");
  const region = "范围 " + value.length + "→" + (value.length - 2);
  await has(region);
  await key("ControlOrMeta+Enter");
  await has("恢复版本 1");
  await key("ControlOrMeta+a");
  await page.keyboard.insertText("替换过的草稿");
  await has("正文 替换过的草稿");
  await has(refs, false);
  await press("清除附件");
  await has(files, false);
  await press("恢复版本 1");
  await has("正文 " + value);
  await has(region);
  await has(refs);
  await has(files);
  assert.deepEqual(failures, []);
  console.log(JSON.stringify({ width, value, region, refs, files, failures }));
} finally {
  await browser.close();
}
