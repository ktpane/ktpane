// Opt in via workbench-live.mjs --media. Only these six immutable public
// pictures may leave the machine. All signed events stay on loopback.
import assert from "node:assert/strict"

const base = "https://raw.githubusercontent.com/CodyTseng/jumble/55c7d26753fc2b0e5940cc462358016179b557e1/"
const avatars = "src/screenshots/avatars/"
const samples = {
  A: ["Baseline A · 默认为始终", "public/pwa-512x512.png", "resources/og-image.png"],
  B: ["Test B · 双图正文", avatars+"ren.png", avatars+"aya.png"],
  C: ["Control C · 邻帖", avatars+"theo.png", avatars+"nia.png"],
}
const files = id => samples[id].slice(1).map(file => base+file)
const body = id => [samples[id][0], ...files(id)].join("\n")
const names = new Map(Object.keys(samples).flatMap(id=>files(id).map(url=>[url,id])))
const key = "ktpane.workbench.v1/8/settings/6/device/mediaAutoLoadPolicy"
const denied = ["https://unapproved.invalid/test.jpg", "http://127.0.0.1:9/test.jpg"]
export async function observeImages(page) {
  const sent=[], responses=[], finished=[], failures=[]
  await page.route(url => names.has(url.href), route => route.continue())
  page.on("request", request => {
    const url=request.url()
    if (names.has(url) || denied.includes(url)) {
      sent.push(url)
      console.log("GET",url.split("/").at(-1),Date.now())
    }
  })
  page.on("requestfailed", request => {
    if(names.has(request.url())) failures.push([request.url(),request.failure().errorText])
  })
  page.on("response", response => {
    if(names.has(response.url())) responses.push([response.url(),response.status()])
  })
  page.on("requestfinished", request => {
    if(names.has(request.url())) finished.push(request.url())
  })
  return async ({state,hit,wait,dispatch,snap,errors,menuSettled}) => {
    const policy=()=>page.evaluate(k=>localStorage.getItem(k),key)
    const tree=()=>page.locator("body").ariaSnapshot()
    const bars=page.getByRole("button",{name:"显示 2 项媒体内容",exact:true})
    // A focused cell can retain semantics outside a lazy viewport.
    const visibleBars=async()=>bars.evaluateAll(nodes=>nodes.filter(n=>{
      const r=n.getBoundingClientRect()
      return r.width>0 && r.height>0 && r.bottom>58 && r.top<812
    }).length)
    const change=async never=>{
      await hit("工作台设置")
      await menuSettled(never?"始终":"从不")
      assert.match(await tree(),/自动加载媒体文件/)
      await snap(never?"default":"persisted")
      await hit(never?"始终":"从不","menu")
      await page.keyboard.press(never?"End":"Home")
      await page.keyboard.press("Enter")
      await menuSettled(never?"从不":"始终")
      assert.equal(await policy(),never?"never":"always")
      await hit("完成")
      // Decoding several pictures in the same frame can delay the dialog's
      // exit. Its invisible scrim must actually be gone before a feed click.
      await page.getByRole("dialog").waitFor({state:"hidden",timeout:10000})
    }
    const check=async ids=>{
      const expected=Array.isArray(ids)?[...ids].sort():ids.split("").flatMap(files).sort()
      for(let i=0; i<100 && finished.length<expected.length && !failures.length; ++i) await wait(200)
      await wait(750)
      assert.deepEqual(failures,[])
      assert.deepEqual(sent.slice().sort(),expected)
      assert.deepEqual(finished.slice().sort(),expected)
      assert.deepEqual(responses.map(([url,code])=>{assert.equal(code,200);return url}).sort(),expected)
      assert.doesNotMatch(await tree(),/重新加载 · /)
      assert.deepEqual(errors,[])
      console.log("200 responses",Array.isArray(ids)?"D":ids||"none",expected.length)
    }
    // AX labels already exist on the loading placeholders. Read the rendered
    // pixels of both portraits as an independent check after the last byte.
    const portraits=async()=>{
      for(const name of ["ren.png","aya.png"]) {
        const rect=await page.getByRole("button",{name,exact:true}).first().boundingBox()
        assert.ok(rect && rect.width>120 && rect.height>120 && rect.y>0 && rect.y+rect.height<=820)
        const png=await page.screenshot({clip:{x:rect.x+15,y:rect.y+15,width:rect.width-30,height:rect.height-30}})
        const colors=await page.evaluate(async data=>{
          const bitmap=await createImageBitmap(new Blob([Uint8Array.from(atob(data),c=>c.charCodeAt(0))],{type:"image/png"}))
          const ctx=new OffscreenCanvas(64,64).getContext("2d")
          ctx.drawImage(bitmap,0,0,64,64)
          bitmap.close()
          return new Set(new Uint32Array(ctx.getImageData(0,0,64,64).data.buffer)).size
        },png.toString("base64"))
        assert.ok(colors>300,name+" blank, "+colors+" distinct colors")
      }
    }
    let nonce=0
    const publish=async text=>{
      const result=await dispatch({action:"publish",actor:"weekend",body:text,targets:4,
        operation:(++nonce).toString(16).padStart(32,"0"), revision:1,mentions:[]})
      assert.deepEqual(result.delivery.ack,[true,true,true,true])
      const row=result.rows.find(row=>row.id===result.received)
      assert.equal(row.body,text)
      return -1000000-row.ordinal
    }
    const reveal=async total=>{
      await page.waitForFunction(n=>window.ktpaneFeed().unread===n,total,{timeout:25000})
      await wait(300)
      await hit(new RegExp(total+" 条中继新动态"))
      await page.waitForFunction(()=>window.ktpaneFeed().unread===0,null,{timeout:5000})
    }
    assert.equal(await policy(),null)
    await hit("切换单栏")
    assert.equal((await state()).dual,false)
    if (process.argv.includes("--gallery")) {
      // These are the same D/E/F bodies read by Jumble from our local relay.
      const [ren,aya,theo,nia]=[...files("B"),...files("C")]
      const post=["Gallery D · 多段",ren,aya,"中间的文字",theo,"文末"].join("\n")
      const eventually=async pattern=>{
        for(let i=0;i<50;i++) {
          if(pattern.test(await tree())) return
          await wait(80)
        }
        assert.match(await tree(),pattern)
      }
      await change(true)
      await publish("Single F · 单图\n"+theo)
      await publish(["Strip E · 多图",ren,aya,theo,nia].join("\n"))
      await reveal(2)
      await eventually(/显示 1 项媒体内容/)
      assert.match(await tree(),/显示 4 项媒体内容/)
      await check("")
      await hit("发布动态")
      await page.waitForFunction(()=>document.querySelector("compose-component")?.firstElementChild
        ?.shadowRoot?.activeElement?.matches(".compose-backing-field"))
      await page.keyboard.insertText(post)
      await wait(450)
      assert.equal(sent.length,0)
      await hit("预览")
      await eventually(/中间的文字/)
      await check([ren,aya,theo])
      await snap("preview")
      await hit("发布")
      await page.waitForFunction(()=>window.ktpaneFeed().relayCount===6 && window.ktpaneFeed().drafts===0)
      await eventually(/显示 3 项媒体内容/)
      const records=(await dispatch({action:"read"})).rows.filter(r=>r.body===post)
      assert.equal(records.length,1)
      const postId=-1000000-records[0].ordinal
      assert.equal((await state()).selected,postId)
      assert.equal(await page.getByRole("button",{name:"显示 3 项媒体内容",exact:true}).count(),1)
      await hit("关闭详情")
      await eventually(/显示 3 项媒体内容/)
      await snap("d-closed")
      await hit("显示 3 项媒体内容")
      await eventually(/aya\.png/)
      await portraits()
      assert.equal((await state()).selected,null)
      await snap("d")
      await hit("aya.png")
      await eventually(/2 \/ 3/)
      await page.keyboard.press("ArrowRight")
      await eventually(/3 \/ 3/)
      await snap("third")
      await page.keyboard.press("ArrowRight")
      await eventually(/1 \/ 3/)
      await hit("放大")
      await eventually(/150%/)
      await page.keyboard.press("ArrowRight")
      await wait(300)
      assert.match(await tree(),/1 \/ 3/)
      await snap("pan")
      await page.keyboard.press("Escape")
      await wait(500)
      assert.doesNotMatch(await tree(),/关闭图片/)
      assert.equal((await state()).selected,null)
      await page.keyboard.press("Enter")
      await eventually(/2 \/ 3/)
      await hit("关闭图片")
      await wait(450)
      assert.equal((await state()).selected,null)
      await check([ren,aya,theo])
      await page.mouse.move(438,552)
      await page.mouse.wheel(0,900)
      await wait(900)
      await hit("显示 4 项媒体内容")
      await eventually(/转到第 4 张图片，共 4 张/)
      await hit("转到第 4 张图片，共 4 张")
      await eventually(/nia\.png/)
      await check("BC")
      await snap("e")
      assert.equal((await state()).selected,null)
      await hit("nia.png")
      await eventually(/4 \/ 4/)
      await hit("关闭图片")
      await page.mouse.move(552,477)
      await page.mouse.wheel(0,650)
      await wait(900)
      await hit("显示 1 项媒体内容")
      await eventually(/theo\.png/)
      await snap("f")
      assert.equal((await state()).selected,null)
      await check("BC")
      console.log("D/E/F checked preview, signed text, counts 3/4/1, cross-group navigation, loop, zoom, focus, terminal dot")
      return
    }
    await publish(body("A"))
    await reveal(1)
    await check("A")
    await snap("a")
    await change(true)
    assert.equal(await visibleBars(),1)
    await snap("folded-a")
    for (let i=1; i<=16; ++i) await publish("位置标记 "+i)
    await publish(body("C"))
    const id=await publish(body("B"))
    await reveal(18)
    const before=await state()
    assert.equal(before.selected,null)
    assert.match(await tree(),/Test B · 双图正文/)
    assert.match(await tree(),/Control C · 邻帖/)
    assert.equal(await visibleBars(),2)
    await check("A")
    await snap("bc")
    const box=await bars.first().boundingBox()
    await page.mouse.click(box.x+box.width/2,box.y+box.height/2,{delay:50})
    await snap("loading-b")
    await check("AB")
    assert.equal((await state()).selected,null)
    assert.equal(await visibleBars(),1)
    assert.match(await tree(),/ren\.png/)
    assert.match(await tree(),/aya\.png/)
    assert.doesNotMatch(await tree(),/theo\.png|nia\.png/)
    await portraits()
    await snap("b")
    await page.mouse.move(575,435)
    for (const delta of [1040,12000,-15000]) {
      await page.mouse.wheel(0,delta)
      await wait(950)
      if (delta>0) assert.notEqual((await state()).relay.key,before.relay.key)
      if (delta>1040) assert.doesNotMatch(await tree(),/Test B · 双图正文/)
      await snap("scroll"+delta)
    }
    assert.deepEqual((await state()).relay,before.relay)
    assert.equal(await visibleBars(),1)
    assert.match(await tree(),/ren\.png/)
    await hit("查看讨论 "+id)
    assert.equal((await state()).selected,id)
    assert.equal(await visibleBars(),1)
    assert.doesNotMatch(await tree(),/ren\.png/)
    await snap("detail")
    await hit("关闭详情")
    assert.equal((await state()).selected,null)
    assert.equal(await visibleBars(),1)
    assert.deepEqual((await state()).relay,before.relay)
    assert.match(await tree(),/ren\.png/)
    await check("AB")
    await snap("return")
    sent.length=responses.length=finished.length=0
    await page.reload()
    await page.waitForFunction(()=>window.ktpaneReady && window.ktpaneFeed?.()?.online===4)
    await wait(800)
    await hit("切换单栏")
    assert.equal(await policy(),"never")
    assert.equal(await visibleBars(),2)
    await check("")
    await snap("reload")
    await change(false)
    await check("BC")
    assert.equal(await visibleBars(),0)
    await snap("always")
    await publish(["Unapproved",...denied].join("\n"))
    await reveal(1)
    assert.match(await tree(),/未授权的图片来源/)
    await check("BC")
    const rows=(await dispatch({action:"read"})).rows
    assert.deepEqual(rows.filter(r=>r.body===body("B")).map(r=>r.ordinal),[-1000000-id])
    await snap("denied")
    console.log("Verified A/B/C on four loopback relays, scroll, thread, return, reload, opt-in, origin denial",errors)
  }
}
