// Identity gating, per-account draft/outbox isolation and real relay retry.
// Only Tauri transport is substituted; Rust signs and reads real events on four loopback NIP-01 relays.
// Usage: node tests/reuse-live-identity.mjs http://127.0.0.1:PORT/ path/to/examples/live [snapshotsDir]
// Note: unlike workbench-live.mjs --identity (broken on baseline 605d784 because the seeded reply
// -1000002 is inside thread -1000000, not a root row), this test opens thread detail via 查看讨论 first.
import assert from "node:assert/strict"
import {spawn} from "node:child_process"
import {createRequire} from "node:module"
import {createInterface} from "node:readline"
const {chromium} = createRequire(import.meta.url)("playwright")
const [, , server, bin, snapshots] = process.argv
const base = new URL(server)
assert.match(base.origin, /^http:\/\/(localhost|127\.0\.0\.1):[0-9]+$/)
assert.ok(bin, "Supply the path to the live CLI")
const child = spawn(bin, [], {stdio:["pipe","pipe","pipe"]})
const commands = createInterface({input:child.stdout})[Symbol.asyncIterator]()
const browser = await chromium.launch({headless:true})
const page = await browser.newPage({viewport:{width:1024,height:820}})
const errors = [], watches = [], stops = []
page.on("pageerror",error => errors.push(error.message))
await page.route("**/*",route => {
  const u=new URL(route.request().url())
  return u.origin===base.origin || ["data:","blob:"].includes(u.protocol) ? route.continue() : route.abort()
})
await page.routeWebSocket("ws://**/*", ws => {
  const u = new URL(ws.url())
  if (u.hostname !== "127.0.0.1" && u.hostname !== "localhost") ws.close()
})
const command = async line => {
  child.stdin.write(line+"\n")
  const result = await commands.next()
  assert.ok(!result.done && result.value!=="error",line)
  return result.value
}
const events = createInterface({input:child.stderr})
let queue = Promise.resolve()
events.on("line",line => {
  const [id,raw]=line.split("\t")
  if(!raw) return errors.push("unexpected stderr")
  queue=queue.then(() => page.evaluate(([scope,data]) => window.streams?.get(scope)?.onmessage(data),[id,raw]))
    .catch(e => errors.push(e.message))
})
await page.exposeFunction("ipc",async (name,body) => {
  if(name==="feed_relay") return command(JSON.stringify(JSON.parse(body)))
  if(name==="feed_watch") { watches.push(body); return command("watch "+body) }
  if(name==="feed_unwatch") { stops.push(body); return command("unwatch "+body) }
  throw Error("Unsupported IPC")
})
await page.addInitScript(() => {
  window.streams = new Map()
  window.__TAURI__ = {
    core:{
      Channel:class { constructor(cb) { this.onmessage=cb } },
      invoke(name,args){
        if(name==="feed_open_url" && window.recordLink) return window.recordLink(args.url)
        if(name==="feed_relay") return window.ipc(name,args.payload)
        const key=args.owner+"/"+args.generation
        if(name==="feed_watch") window.streams.set(key,args.channel)
        if(name==="feed_unwatch") window.streams.delete(key)
        return window.ipc(name,key)
      }
    },
    window:{getCurrentWindow:() => ({onCloseRequested:async()=>()=>{}})}
  }
})
const wait = ms => page.waitForTimeout(ms)
const state = () => page.evaluate(()=>window.ktpaneFeed())
const snap = async name => { if(snapshots) await page.screenshot({path:snapshots+"/"+name+".png"}).catch(()=>{}) }
const hit = async (name,role="button") => {
  const el = page.getByRole(role,{name,exact:typeof name==="string"}).last()
  const box = await el.boundingBox({timeout:5000})
  assert.ok(box && box.height && box.width,"invisible "+name)
  await page.mouse.click(box.x+box.width/2,box.y+box.height/2,{delay:55})
  await wait(450)
  await page.evaluate(() => new Promise(done => requestAnimationFrame(() => requestAnimationFrame(() => done(true)))))
}
const dispatch = async object => JSON.parse(await command(JSON.stringify(object)))
const menuSettled = async name => {
  await page.getByRole("menu",{name,exact:typeof name==="string"}).waitFor({timeout:6000})
  await page.evaluate(async () => {
    const tick=()=>new Promise(done=>requestAnimationFrame(done))
    let start=await tick(),previous=start
    for(let i=0;i<100;i++) {
      const now=await tick()
      if(now-previous>100) start=now
      if(now-start>=200) return
      previous=now
    }
    throw Error("Settings popup did not settle")
  })
}
async function selectRole(label,index) {
  await menuSettled(label)
  await hit(label,"menu")
  const next = ["签名 · @weekend","只读","访客"][index]
  await page.getByRole("button",{name:next,exact:true}).waitFor({timeout:6000})
  await page.keyboard.press("Home")
  for (let n=0;n<index;n++) await page.keyboard.press("ArrowDown")
  await page.keyboard.press("Enter")
  await menuSettled(next)
  await page.waitForFunction(()=>window.ktpaneFeed().online===4)
}
// Switching identity restarts the relay exchange. Until loadedFor catches up with the new
// identity, FeedState.listed(root) is false and FeedLayout's hidden effect resets selected.
// Open the thread through the real 查看讨论 entry and verify it stays open on the reply.
async function openThreadReply() {
  for (let attempt = 0; attempt < 12; attempt++) {
    const s = await state()
    if (s.selected !== -1000000) {
      const discuss = page.getByRole("button", {name:"查看讨论", exact:true}).last()
      if (await discuss.count() && await discuss.boundingBox()) await hit("查看讨论")
    }
    try {
      await page.getByRole("button", {name:"回复动态 -1000002", exact:true}).last().waitFor({state:"visible", timeout:1200})
      await wait(350)
      if ((await state()).selected === -1000000) return
    } catch {}
    await wait(250)
  }
  throw Error("Thread detail did not stay open for -1000002: " + JSON.stringify(await state()))
}
let code = 1
try {
  await page.goto(new URL("/?page=feed",base).href)
  await page.waitForFunction(()=>window.ktpaneReady && window.ktpaneFeed?.()?.online===4)
  await page.getByRole("button",{name:"切换单栏",exact:true}).waitFor({timeout:25000})
  await page.getByRole("button",{name:"中继与身份",exact:true}).waitFor({timeout:25000})
  await wait(600)
  await hit("中继与身份")
  await selectRole(/签名.*weekend/,2)
  await snap("guest")
  await hit("完成")
  await hit("发布动态")
  assert.match(await page.locator("body").ariaSnapshot(),/访客/)
  assert.equal(await page.getByRole("textbox").count(),0)
  await selectRole(/访客/,1)
  await hit("完成")
  await openThreadReply()
  await hit("回复动态 -1000002")
  assert.match(await page.locator("body").ariaSnapshot(),/只读/)
  assert.equal(await page.getByRole("textbox").count(),0)
  await selectRole(/只读/,0)
  await hit("完成")
  for(const source of [1,2,3]) await dispatch({action:"network",source,mode:"readonly"})
  await openThreadReply()
  await hit("回复动态 -1000002")
  await page.waitForFunction(() => document.querySelector("compose-component")?.firstElementChild
    ?.shadowRoot?.activeElement?.matches(".compose-backing-field"))
  await page.keyboard.insertText("等岸边亮灯的时候。")
  await page.waitForFunction(() => document.querySelector("compose-component")?.firstElementChild
    ?.shadowRoot?.activeElement?.textContent?.includes("亮灯"))
  await wait(420)
  await hit("回复")
  await page.waitForFunction(()=>window.ktpaneFeed().outbox===1)
  await wait(450)
  await snap("delivery-pending")
  await hit("取消")
  await hit("保存")
  await hit(/^切换身份/)
  await page.waitForFunction(()=>window.ktpaneFeed().drafts===0 && window.ktpaneFeed().outbox===0)
  await hit(/^切换身份/)
  await page.waitForFunction(()=>window.ktpaneFeed().drafts===1 && window.ktpaneFeed().outbox===1)
  await dispatch({action:"network",source:1,mode:"online"})
  await hit("中继与身份")
  await snap("delivery-retry")
  await hit(/^重试 /)
  await page.waitForFunction(()=>window.ktpaneFeed().outbox===0)
  await hit("完成")
  const verify = await dispatch({action:"read"})
  assert.equal(verify.rows.length,4)
  assert.equal(verify.rows[3].parent,verify.rows[2].id)
  assert.equal(verify.rows[3].body,"等岸边亮灯的时候。")
  assert.equal(errors.length,0,errors.join("; "))
  console.log("PASS reuse-live-identity " + JSON.stringify({rows:verify.rows.length, parentMatch:true, accountSwitches:2}))
  code = 0
} catch (error) {
  console.error(error.message)
  console.error("Live state",await state().catch(()=>null),errors)
  console.error((await page.locator("body").ariaSnapshot()).slice(-1800))
  await snap("failed")
} finally {
  events.close()
  child.stdin.end()
  await browser.close()
}
process.exit(code)
