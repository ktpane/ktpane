// A08. Let the first offline send complete while its reply is still being edited.
import assert from "node:assert/strict";

export default async function drafts(page) {
  const button = name => page.getByRole("button",{name,exact:true}).last();
  const field = page.locator(".compose-backing-field");
  const click = async (target, delay = 260) => {
    const box = await target.boundingBox();
    assert(box?.width && box.height);
    await page.mouse.click(box.x + box.width/2, box.y + box.height/2, {delay:28});
    if (delay) await page.waitForTimeout(delay);
  };
  const editing = () => page.waitForFunction(() =>
    document.querySelector("compose-component")?.firstElementChild?.shadowRoot
      ?.activeElement?.matches(".compose-backing-field"));
  const open = async () => {
    await page.waitForFunction(() => window.ktpaneReady && window.ktpaneFeed?.()?.detail);
    await click(button("回复当前笔记"),400);
    await editing();
  };
  const oldText = "本地旧版";
  const next = oldText + "，追加内容🙂";
  await open();
  await page.keyboard.insertText(oldText);
  await page.waitForTimeout(180);
  await click(button("回复"),0);
  await button("发送中").waitFor({state:"visible"});
  await click(page.getByRole("textbox",{name:/写下回复/}).last(),0);
  await editing();
  await page.keyboard.press("End");
  await page.keyboard.insertText(next.slice(oldText.length));
  await page.waitForTimeout(720);
  assert.match(await page.locator("body").ariaSnapshot(), /已发送上一版/);
  assert.equal(await field.textContent(),next);
  await click(button("取消"));
  await click(button("保存"),400);
  assert.equal(await page.evaluate(()=>window.ktpaneFeed().drafts),1);
  await page.reload();
  await open();
  assert.equal(await field.textContent(),next);
  await click(button("回复"));
  await button("关闭编辑器").waitFor({state:"hidden"});
  await page.reload();
  await open();
  assert.equal(await field.textContent(),"");
  assert.equal(await page.evaluate(()=>window.ktpaneFeed().drafts),0);
  return {step:"A08",keptNewerText:true,restoredAfterReload:true,clearedMatchingDraft:true};
}
