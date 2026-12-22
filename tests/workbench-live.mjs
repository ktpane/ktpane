// Browser bridge regression. Only Tauri transport is substituted. Rust reads
// and signs real messages on four independent local NIP-01 WebSockets.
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
async function mediaObserver() {
  const mode = process.argv.slice(5)
  if (mode.includes("--threads")) return (await import("./workbench-threads.mjs")).observeThreads(page)
  if (mode.includes("--follow")) return (await import("./workbench-follow.mjs")).observeFollow(page)
  if (mode.includes("--words")) return (await import("./workbench-words.mjs")).observeWords(page)
  if (mode.includes("--mute")) return (await import("./workbench-mute.mjs")).observeMute(page)
  if (mode.includes("--bookmarks")) return (await import("./workbench-bookmarks.mjs")).observeBookmarks(page)
  if (mode.includes("--warnings")) return (await import("./workbench-warnings.mjs")).observeWarnings(page)
  if (mode.includes("--links")) return (await import("./workbench-links.mjs")).observeLinks(page)
  if (mode.includes("--avatars")) return (await import("./workbench-avatars.mjs")).observeAvatars(page)
  if (mode.includes("--mixed")) return (await import("./workbench-mixed.mjs")).observeMixed(page)
  if (mode.includes("--video")) return (await import("./workbench-videos.mjs")).observeVideos(page)
  if (mode.includes("--media") || mode.includes("--gallery")) {
    return (await import("./workbench-images.mjs")).observeImages(page)
  }
}
const checkMedia = await mediaObserver()

// After a selection, wait for the changed label and an actual run of frames.
// A single image-decode frame can consume the entire popup animation budget.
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
const command = async line => {
  child.stdin.write(line+"\n")
  const result = await commands.next()
  assert.ok(!result.done && result.value!=="error",line)
  return result.value
}
const events = createInterface({input:child.stderr})
const counts = [0,0,0,0]
const delayed=[]
let holdParent=false
let queue=Promise.resolve()
const forward=(id,raw) => page.evaluate(([scope,data]) => window.streams?.get(scope)?.onmessage(data),[id,raw])
events.on("line",line => {
  const [id,raw]=line.split("\t")
  if(!raw) return errors.push("unexpected stderr")
  const msg=JSON.parse(raw)
  if(msg.state==="live") counts[msg.source]++
  // Delay only the transport of this real signed parent. Neither the
  // recovered event nor the child is synthesized in the browser.
  if(holdParent && msg.state==="live" && msg.rows[0]?.body==="迟到的父帖") {
    delayed.push([id,raw])
    return
  }
  queue=queue.then(() => forward(id,raw))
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
const state=() => page.evaluate(()=>window.ktpaneFeed())
const snap=async name => { if(snapshots) await page.screenshot({path:snapshots+"/"+name+".png"}) }
const hit=async (name,role="button") => {
  const el=page.getByRole(role,{name,exact:typeof name==="string"}).last()
  const box=await el.boundingBox({timeout:5000})
  assert.ok(box && box.height && box.width,"invisible "+name)
  await page.mouse.click(box.x+box.width/2,box.y+box.height/2,{delay:55})
  await wait(450)
  await page.evaluate(() => new Promise(done => requestAnimationFrame(() => requestAnimationFrame(() => done(true)))))
}
const dispatch = async object => JSON.parse(await command(JSON.stringify(object)))
const live=async (n,authors) => {
  await page.waitForFunction(total=>window.ktpaneFeed().unread===total,n,{timeout:25000})
  await wait(350)
  const now=await state()
  assert.equal(now.relayAuthors,authors)
  assert.equal(now.online,4)
}
async function identityAndDelivery() {
  const menu = async (label,index) => {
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
  await hit("中继与身份")
  await menu(/签名.*weekend/,2)
  await snap("guest")
  await hit("完成")
  await hit("发布动态")
  assert.match(await page.locator("body").ariaSnapshot(),/访客/)
  assert.equal(await page.getByRole("textbox").count(),0)
  await menu(/访客/,1)
  await hit("完成")
  await hit("回复动态 -1000002")
  assert.match(await page.locator("body").ariaSnapshot(),/只读/)
  assert.equal(await page.getByRole("textbox").count(),0)
  await menu(/只读/,0)
  await hit("完成")
  for(const source of [1,2,3]) await dispatch({action:"network",source,mode:"readonly"})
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
  const verify=await dispatch({action:"read"})
  assert.equal(verify.rows.length,4)
  assert.equal(verify.rows[3].parent,verify.rows[2].id)
  assert.equal(verify.rows[3].body,"等岸边亮灯的时候。")
  assert.equal(errors.length,0,errors.join("; "))
  console.log("guest + readonly blocked; signed reply 1/4 queued; switched twice; 2/4 confirmed; 4 events")
}
async function exercise() {
  await page.goto(new URL("/?page=feed",base).href)
  await page.waitForFunction(()=>window.ktpaneReady && window.ktpaneFeed?.()?.online===4)
  // Relay readiness can precede the first accessible Compose frame, e.g.
  // during a cold Wasm start. Wait for the actual navigation surface.
  await page.getByRole("button",{name:"切换单栏",exact:true}).waitFor({timeout:25000})
  await page.getByRole("button",{name:"中继与身份",exact:true}).waitFor({timeout:25000})
  await wait(600)
  if (checkMedia) return checkMedia({state,hit,wait,dispatch,snap,errors,menuSettled,command})
  if (process.argv.includes("--identity")) return identityAndDelivery()
  const initial=await state()
  assert.equal(initial.relayCount,3)
  await snap("live-home")
  await hit("中继与身份")
  await snap("live-network")
  await hit("投递 12 条")
  await live(12,2)
  assert.deepEqual((await state()).relay,initial.relay)
  assert.deepEqual((await state()).detail,initial.detail)
  await hit(/12 条中继新动态/)
  await hit("返回阅读位置")
  assert.equal((await state()).relay.key,initial.relay.key)
  await page.mouse.move(368,410)
  await page.mouse.wheel(0,-640)
  // Native wheel interpolation settles across frames. Start the
  // preservation measurement only once no user scroll is in flight.
  let anchor=(await state()).relay
  let stable=0
  for (let i=0; i<50 && stable<5; i++) {
    await wait(160)
    const current=(await state()).relay
    stable = JSON.stringify(current)===JSON.stringify(anchor) ? stable+1 : 0
    anchor=current
  }
  assert.equal(stable,5)
  console.log("settled",anchor)
  await hit("中继与身份")
  assert.deepEqual((await state()).relay,anchor)
  await hit("投递 100 条")
  console.log("during",(await state()).relay)
  await live(100,4)
  const received=await state()
  assert.equal(received.relayCount,115)
  assert.deepEqual(received.relay,anchor)
  assert.deepEqual(received.detail,initial.detail)
  await snap("live-100")
  await hit(/99\+ 条中继新动态/)
  await hit("返回阅读位置")
  assert.deepEqual((await state()).relay,anchor)
  await hit(/^切换身份/)
  await page.waitForFunction(()=>window.ktpaneFeed().online===4)
  assert.equal((await state()).unread,0)
  await hit("发现")
  assert.equal(watches.length,stops.length)
  await dispatch({action:"sample",count:1})
  await wait(300)
  assert.equal((await state()).relayCount,115)
  await hit("本机中继")
  await page.waitForFunction(()=>window.ktpaneFeed().online===4 && window.ktpaneFeed().relayCount===116)
  await hit("发布动态")
  await page.waitForFunction(() => document.querySelector("compose-component")?.firstElementChild
    ?.shadowRoot?.activeElement?.matches(".compose-backing-field"))
  await page.keyboard.insertText("另起一条讨论，今天天气不错。")
  await page.waitForFunction(() => document.querySelector("compose-component")?.firstElementChild
    ?.shadowRoot?.activeElement?.textContent?.includes("今天天气不错"))
  await wait(350)
  assert.ok(await page.getByRole("button",{name:"发布",exact:true}).isEnabled())
  await hit("发布")
  await page.waitForFunction(()=>window.ktpaneFeed().relayCount===117)
  await page.waitForFunction(()=>window.ktpaneFeed().drafts===0)
  const final=await state()
  assert.equal(final.outbox,0)
  const all=(await dispatch({action:"read"})).rows
  const latest=all.at(-1)
  assert.equal(latest.author,"yu")
  assert.equal(latest.body,"另起一条讨论，今天天气不错。")
  assert.equal(latest.root,latest.id)
  assert.equal(final.selected,-1000000-latest.ordinal)
  assert.equal(new Set(all.map(row=>row.id)).size,117)
  await snap("live-published")
  holdParent=true
  const publish=(parent,body,op) => dispatch({action:"reply",actor:"yu",root:latest.id,
    parent,body,operation:op.repeat(32),revision:1,mentions:[]})
  const parent=await publish(latest.id,"迟到的父帖","b")
  await publish(parent.received,"先收到的子评论","c")
  await page.waitForFunction(()=>window.ktpaneFeed().orphans===1)
  holdParent=false
  assert.ok(delayed.length>0)
  for(const [id,raw] of delayed) await forward(id,raw)
  await page.waitForFunction(()=>window.ktpaneFeed().orphans===0 && window.ktpaneFeed().relayCount===119)
  await wait(300)
  assert.match(await page.locator("body").ariaSnapshot(),/回复 @yu · 迟到的父帖/)
  await snap("live-orphans")
  await dispatch({action:"network",source:0,mode:"offline"})
  await page.waitForFunction(()=>window.ktpaneFeed().online===3)
  await dispatch({action:"network",source:0,mode:"online"})
  await page.waitForFunction(()=>window.ktpaneFeed().online===4)
  assert.equal((await state()).relayCount,119)
  assert.equal(errors.length,0,errors.join("; "))
  assert.ok(counts[0]>=112 && counts[1]>=112)
  console.log(JSON.stringify({unique:(await state()).relayCount,delayed:delayed.length,counts,anchor,offsetError:received.relay.offset-anchor.offset,
    subscriptions:watches.length,stopped:stops.length,errors,selected:final.selected}))
}
try {
  await exercise()
} catch(error) {
  console.error(error.message)
  console.error("Live state",await state().catch(()=>null),errors)
  console.error((await page.locator("body").ariaSnapshot()).split("  - dialog:").at(-1).slice(0,1300))
  if (snapshots) await page.screenshot({path:snapshots+"/live-failed.png",timeout:2500}).catch(()=>{})
  throw error
} finally {
  events.close()
  child.stdin.end()
  await browser.close()
}
