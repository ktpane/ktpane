// Exercise the same IPC payload and Rust implementation as the desktop
// app. The transport substituted here is Tauri invoke, never the relay.
import assert from "node:assert/strict"
import { execFileSync, spawn } from "node:child_process"
import { dirname, join } from "node:path"
import { createRequire } from "node:module"
import { createInterface } from "node:readline"
const { chromium } = createRequire(import.meta.url)("playwright")
const [, , server, bin, snapshot] = process.argv
const base = new URL(server)
assert.match(base.origin, /^http:\/\/(localhost|127\.0\.0\.1):[0-9]+$/)
assert.ok(bin, "Supply the path to the canvas CLI")
const capture = async name => {
  if (!process.env.WORKBENCH_CAPTURE) return;
  await page.waitForTimeout(350);
  await page.screenshot({path:process.env.WORKBENCH_CAPTURE + "/" + name + ".png"});
};
const browser = await chromium.launch({ headless:true })
const child = spawn(bin, [], { stdio:["pipe", "pipe", "inherit"] })
const lines = createInterface({ input:child.stdout })[Symbol.asyncIterator]()
const command = async line => {
  child.stdin.write(line + "\n")
  const result = await lines.next()
  assert.ok(!result.done && result.value !== "error", "Host rejected the request")
  return result.value
}
const page = await browser.newPage({ viewport:{width:1024, height:820} })
const errors = [], replies = [], incoming = []
let loseAck = true, delayAck
page.on("pageerror", error => errors.push(error.message))
await page.route("**/*", route => {
  const url = new URL(route.request().url())
  return url.origin === base.origin || ["data:","blob:"].includes(url.protocol)
    ? route.continue() : route.abort()
})
await page.exposeFunction("ipcFeed", async payload => {
  const request = JSON.parse(payload)
  const result = await command(JSON.stringify(request))
  const response = JSON.parse(result)
  if (request.action === "reply") {
    replies.push({request,response})
    if (loseAck) {
      loseAck = false
      throw Error("test dropped the response after the relay accepted the event")
    }
    if (delayAck) await delayAck
  } else incoming.push(response.rows)
  return result
})
await page.addInitScript(() => {
  window.__TAURI__ = {
    core:{invoke:(name,args) => name === "feed_relay" ? window.ipcFeed(args.payload) : Promise.reject("unsupported")},
    window:{getCurrentWindow:() => ({onCloseRequested:async()=>()=>{}})}
  }
})
const wait = async (ms=350) => {
  await page.waitForTimeout(ms)
  await page.evaluate(()=>new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(()=>resolve(true)))))
}
const tree = () => page.locator("body").ariaSnapshot()
const state = () => page.evaluate(() => window.ktpaneFeed())
const contains = async regex => {
  // CMP updates canvas, input backing field and its semantic tree in separate frames.
  const deadline = Date.now() + 10000
  while (!regex.test(await tree()) && Date.now() < deadline) await wait(60)
  assert.match(await tree(),regex)
}
const ready = async () => {
  await page.waitForFunction(() => window.ktpaneReady && window.ktpaneFeed?.()?.selected === -1000000,
    null, {timeout:30000})
  await wait(400)
}
const field = async () => {
  await page.waitForFunction(() => document.querySelector("compose-component")?.firstElementChild
    ?.shadowRoot?.activeElement?.matches(".compose-backing-field"), null, {timeout:18000})
  return page.locator(".compose-backing-field").textContent()
}
const press = async key => {await page.keyboard.press(key,{delay:45}); await wait()}
const click = async (name, role="button") => {
  // The feed behind the editor also has a 回复 button. The editing surface
  // can gain focus before the dialog's semantics have been published.
  const scope = name === "回复" ? page.getByRole("dialog") : page
  const locator = scope.getByRole(role,{name,exact:typeof name==="string"}).last()
  const box = await locator.boundingBox({timeout:18000})
  assert.ok(box && box.width && box.height,String(name))
  await page.mouse.click(box.x + box.width/2, box.y + box.height/2, {delay:50})
  await wait()
}
const enter = async text => {await page.keyboard.insertText(text); await wait()}
const reopen = async () => {
  assert.equal(await command("restart"),"restarted")
  await page.reload()
  await ready()
}
const openThread = async () => {
  // Switching identity off the inbox page clears selected detail (Feed.kt).
  if ((await state()).selected !== -1000000) await click("查看讨论")
}
const body = "👩🏽‍💻 你好 @小满\n明天见"
try {
  await page.goto(new URL("/?page=feed",base).href)
  await ready()
  const rows = incoming.at(-1)
  assert.equal(rows.length,3)
  assert.deepEqual(rows.map(x => x.author),["yu","xiaoman","mika"])
  assert.equal(rows[1].parent,rows[0].id)
  assert.equal(rows[2].parent,rows[0].id)
  await capture("fieldnotes");
  await click("回复动态 -1000002")
  assert.equal(await field(),"")
  await click("表情")
  await click("中等肤色", "radio")
  await click("女程序员")
  assert.ok(await page.getByRole("textbox", {name:"搜索表情", exact:true}).count(), "emoji popup closed on continuous select")
  await press("Escape")
  assert.equal(await page.getByRole("textbox", {name:"搜索表情", exact:true}).count(), 0, "Escape did not close emoji popup")
  await click(/写下回复/, "textbox")
  assert.equal(await field(),"👩🏽‍💻")
  await press("End")
  await enter(" 你好 @小满")
  await contains(/小满 @xiaoman[\s\S]*小满 @mika/)
  const suggestions = (await tree()).split("    - text: 作者").at(-1)
  assert.match(suggestions,/小满 @xiaoman[\s\S]*小满 @mika/)
  await capture("fieldnotes-choices");
  await click("小满")
  await enter("\n明天见")
  assert.equal(await field(),body)
  await contains(/提及 \(1\)/)
  await press("Escape")
  await click("保存")
  assert.equal((await state()).drafts,1)
  await click(/^切换身份/)
  assert.equal((await state()).drafts,0)
  await click(/^切换身份/)
  assert.equal((await state()).drafts,1)
  await reopen()
  await click("回复动态 -1000002")
  assert.equal(await field(),body)
  await contains(/提及 \(1\)/)
  await click("回复")
  assert.equal(replies.length,1)
  await contains(/未取得可验证的回执/)
  assert.equal((await state()).drafts,1)
  const {request,response} = replies[0]
  assert.equal(request.actor,"weekend")
  assert.equal(request.root,rows[0].id)
  assert.equal(request.parent,rows[2].id)
  assert.equal(request.body,body)
  assert.deepEqual(request.mentions,[{id:"mika",start:body.indexOf("@")}])
  assert.equal(response.revision,request.revision)
  assert.equal(response.rows.length,4)
  const posted = response.rows.at(-1)
  assert.equal(posted.id,response.received)
  assert.equal(posted.parent,rows[2].id)
  assert.equal(posted.body,body)
  assert.deepEqual(posted.mentions,request.mentions)
  await reopen()
  assert.equal((await state()).drafts,1)
  await click("回复动态 -1000002")
  assert.equal(await field(),body)
  await click("回复")
  assert.equal(replies.length,2)
  assert.deepEqual(replies[1],replies[0])
  assert.equal((await state()).drafts,0)
  await reopen()
  assert.deepEqual(incoming.at(-1),response.rows)

  // The third process receives only the path to the changing endpoint.
  // No actor names, request, operation, draft, host IPC or display text.
  const reader = await command("reader")
  const inbox = join(dirname(bin), process.platform==="win32" ? "inbox.exe" : "inbox")
  const observed = execFileSync(inbox,[reader],{encoding:"utf8",timeout:15000}).trim().split("\n")
  assert.equal(observed.shift(),"4 verified signed events")
  const [root,first,second,event] = observed.map(line=>JSON.parse(line))
  assert.equal(event.id,posted.id)
  assert.equal(event.root,root.id)
  assert.equal(event.reply,second.id)
  assert.notEqual(first.author,second.author)
  assert.deepEqual(event.mentioned,[second.author])
  await contains(/明天见/)
  await capture("fieldnotes-receipt");
  console.log("verified", {parents:2,author:request.actor,mention:posted.mentions[0].id,
    accepted:1,transportAttempts:2,drafts:0,restarts:3,observer:true,emojiPicker:true})
  await click("@小满","link")
  assert.equal((await state()).profile,"mika")
  await click("返回讨论")
  await click(/^切换身份/)
  await openThread()
  await click("回复动态 -1000001")
  assert.equal(await field(),"")
  await enter("第二个发送者")
  let release
  delayAck = new Promise(resolve=>{release=resolve})
  try {
    await click("回复")
    assert.equal(replies.length,3)
    assert.equal(replies[2].request.actor,"yu")
    assert.equal(replies[2].request.parent,rows[1].id)
    assert.equal(replies[2].response.rows.at(-1).author,"yu")
    await contains(/发送中/)
    await click(/写下回复/,"textbox")
    await field()
    await press("End")
    await enter("，仍在输入")
  } finally {
    release()
  }
  await wait()
  await contains(/已发送上一版/)
  const changed = "第二个发送者，仍在输入"
  assert.equal(await field(),changed)
  await click("取消")
  await click("保存")
  await reopen()
  assert.equal((await state()).drafts,0)
  await click(/^切换身份/)
  await openThread()
  await click("回复动态 -1000001")
  assert.equal(await field(),changed)
  await press("Escape")
  await click("发现")
  await click("回复动态 1")
  assert.equal(await field(),"")
  await enter("离线附件")
  await click("添加示例附件")
  await click("添加示例附件")
  await contains(/加载失败/)
  await click("取消")
  await click("保存")
  await reopen()
  await click(/^切换身份/)
  await click("发现")
  await click("回复动态 1")
  assert.equal(await field(),"离线附件")
  await contains(/加载失败/)
  const submit = page.getByRole("dialog").getByRole("button",{name:"回复",exact:true})
  assert.ok(await submit.isDisabled())
  await click(/徒步路线/)
  assert.ok(await submit.isEnabled())
  assert.doesNotMatch(await tree(),/加载失败/)
  assert.equal(replies.length,3)
  console.log("verified", {mentionLink:"mika",identity:"yu",delayedAck:true,failedAttachmentReopened:true,
    retryEnabled:true,restarts:5})
  // Two pre-entity-source formats plus the last version before warnings. Seed only the
  // isolated browser profile, then migrate through ordinary editor actions.
  const legacy = "@小满 旧稿"
  await page.evaluate(text => {
    for (const [version,target,author] of [[1,2,1],[2,1,0]]) {
      const fields = [version,target,...(version===2 ? [0] : []),author,"旧讨论",text,
        text.length,text.length,1,"mika","@小满",0,0]
      const value = fields.map(x=>String(x).length+":"+x).join("")
      localStorage.setItem("ktpane.workbench.v1/4/feed/7/weekend/"+target,value)
    }
    const prev=[3,-999999,0,0,"",text,text.length,text.length,"","",7,"",1,"mika","@小满",0,"people",0]
    localStorage.setItem("ktpane.workbench.v1/4/feed/7/weekend/-999999",prev.map(x=>String(x).length+":"+x).join(""))
  },legacy)
  await page.reload()
  await ready()
  assert.equal((await state()).drafts,3)
  await click("发布动态")
  assert.equal(await field(),legacy)
  await contains(/提及 \(1\)/)
  assert.doesNotMatch(await tree(),/switch "标记为敏感内容" .*checked/)
  await click("标记为敏感内容","switch")
  await click("关闭编辑器")
  await click("保存")
  const record=await page.evaluate(()=>localStorage.getItem("ktpane.workbench.v1/4/feed/7/weekend/-999999"))
  assert.ok(record?.startsWith("1:4") && record.includes("people"))
  await click("发现")
  for (const [button,target] of [["回复当前笔记",2],["回复动态 1",1]]) {
    await click(button)
    assert.equal(await field(),legacy)
    await contains(/提及 \(1\)/)
    await enter("！")
    await press("Escape")
    await click("保存")
    const migrated = await page.evaluate(id=>localStorage.getItem("ktpane.workbench.v1/4/feed/7/weekend/"+id),target)
    assert.ok(migrated?.startsWith("1:4") && migrated.includes("mika") && migrated.includes("people")
      && migrated.includes(legacy+"！"))
  }
  assert.equal(replies.length,3)
  console.log("verified", {draftFormats:[1,2,3],migratedTo:4})
  assert.deepEqual(errors,[])
} catch (e) {
  console.error("Failed", {error:e.message.slice(0,300),errors,replies:replies.length,reads:incoming.length})
  console.error((await tree()).slice(-1800))
  if (snapshot) await page.screenshot({path:snapshot,timeout:3000}).catch(()=>{})
  throw e
} finally {
  child.stdin.end()
  await browser.close()
}
