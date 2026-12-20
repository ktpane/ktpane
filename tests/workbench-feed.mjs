// Run on /?page=feed in a fresh, local Playwright context. All input hits the
// actual canvas. The read-only fixture probe exposes ID and offset, never text.
export default async function feed(page) {
  const url = new URL(page.url())
  if (!/^http:\/\/(127\.0\.0\.1|localhost):\d+$/.test(url.origin) || url.searchParams.get("page") !== "feed")
    throw Error("Open the local ?page=feed workbench first")
  const passed = [], errors = []
  let step = "open"
  const fail = e => errors.push(e.message)
  page.on("pageerror", fail)
  const check = (ok, data) => { if (!ok) throw Error(step + " " + JSON.stringify(data)) }
  const wait = async (ms = 270) => {
    if (ms) await page.waitForTimeout(ms)
    await page.evaluate(() => new Promise(done => requestAnimationFrame(() => requestAnimationFrame(() => done(true)))))
  }
  const ready = async () => {
    await page.waitForFunction(() => window.ktpaneReady && window.ktpaneFeed?.()?.detail, null, { timeout: 14000 })
    await wait(460)
  }
  const measure = () => page.evaluate(() => window.ktpaneFeed())
  const same = (a,b) => check(a?.key === b?.key && Math.abs(a.offset-b.offset) <= 2, {a,b})
  const tree = () => page.locator("body").ariaSnapshot()
  const find = (name,role="button") => page.getByRole(role,{name,exact:typeof name==="string"}).first()
  const click = async (name,ms,role) => {
    const box = await find(name,role).boundingBox({timeout:4000})
    check(box && box.width && box.height, String(name))
    const x = box.x + box.width/2, y = box.y + box.height/2, viewport = page.viewportSize()
    check(x >= 0 && y >= 0 && x < viewport.width && y < viewport.height, {name:String(name),box})
    await page.mouse.click(x,y,{delay:48})
    await wait(ms)
  }
  const wheel = async (x,delta,ms=400) => {
    await page.mouse.move(x,420)
    await page.mouse.wheel(0,delta)
    await wait(ms)
  }
  const resize = async (width,height=820) => { await page.setViewportSize({width,height}); await wait(250) }
  const key = async k => { await page.keyboard.press(k,{delay:40}); await wait(265) }
  const active = async () => {
    const selector = page.locator(".compose-backing-field")
    // When collecting results alongside a Wasm build the dialog can already
    // be visible before CMP has focused the native editing surface.
    await page.waitForFunction(() => {
      const host = document.querySelector("compose-component")?.firstElementChild
      return host?.shadowRoot?.activeElement?.matches(".compose-backing-field") && !window.ktpaneInput?.composing
    }, null, {timeout: 12000})
    const value = await selector.evaluate(f => ({
      text:f.textContent, active:f.getRootNode().activeElement===f, pos:f.getRootNode().getSelection().focusOffset
    }))
    check(value.active, {lostFocus:true})
    return value
  }
  try {
    await resize(1024)
    await ready()
    step = "A02"
    const start = await measure()
    check(start.count===1000 && !start.drafts && start.dual, start)
    await wheel(790,1190,520)
    const read = await measure()
    check(read.detail.key!==start.detail.key,read)
    same(start.feed, read.feed)
    let user
    for (const item of await page.getByRole("button",{name:/^查看作者 .* -/}).all()) {
      const box = await item.boundingBox()
      if (box && box.y>180 && box.y<520) {user=box; break}
    }
    check(user,read)
    await page.mouse.click(user.x+15,user.y+15,{delay:50})
    await wait(390)
    check((await measure()).profile,"author did not open")
    await click("返回讨论",450)
    await page.mouse.click(user.x+15,user.y+15,{delay:50})
    await wait(390)
    check((await measure()).profile,"author did not reopen")
    await key("Escape")
    check(!(await measure()).profile,"Escape did not return from author")
    const back = await measure()
    same(read.feed, back.feed)
    same(read.detail, back.detail)
    passed.push({step,anchor:back.detail,drift:back.detail.offset-read.detail.offset})

    step = "A01"
    await click("折叠侧栏")
    check((await measure()).nav===64,"failed to fold navigation")
    for (let loop=0;loop<10;loop++) {
      for (const width of [1180,820,480,1180]) {
        await resize(width)
        const now = await measure()
        check(now.nav===64 && now.dual===(width!==480) && now.selected===2,now)
      }
      same(read.detail,(await measure()).detail)
    }
    await resize(1024)
    await click("展开侧栏")
    const wide = await measure()
    check(wide.nav===208 && wide.dual,wide)
    same(read.detail,wide.detail)
    passed.push({step,cycles:10,nav:wide.nav})

    step = "A03"
    await wheel(305,1450,520)
    const middle = await measure()
    await click("接收 100 条动态")
    await page.waitForFunction(()=>window.ktpaneFeed().late === 20, null, {timeout: 8000})
    await wait(500)
    const buffered = await measure()
    check(buffered.count===1000 && buffered.pending===100 && buffered.late===20,buffered)
    same(middle.feed,buffered.feed)
    await click("100 条新动态",460)
    const inserted = await measure()
    check(inserted.count===1100 && !inserted.pending && inserted.feed.key==="1100",inserted)
    await click("返回阅读位置",420)
    const restored = await measure()
    same(middle.feed,restored.feed)
    await click("接收 12 条动态")
    const small = await measure()
    check(small.pending===12 && small.authors===2,small)
    await click("12 条新动态")
    check((await measure()).count===1112,"small batch not committed")
    passed.push({step,anchor:middle.feed,drift:restored.feed.offset-middle.feed.offset,
      delayed:buffered.late,unique:inserted.count,authors:small.authors})

    step = "A09"
    for (let i=0;i<20;i++) {
      await wheel(309,400,55)
      await wheel(309,-400,55)
    }
    await wait(800)
    const media = await measure()
    const cards = await page.getByRole("button",{name:/^湖畔暮色 /}).all()
    check(cards.length>0,media)
    for (const card of cards) {
      const bounds = await card.boundingBox()
      if (bounds.y>100 && bounds.y+bounds.height<810) check(Math.abs(bounds.height-bounds.width*9/16)<=1,bounds)
    }
    passed.push({step,cycles:20,loads:media.media})

    step = "A07"
    await page.reload()
    await ready()
    await click("回复当前笔记",500)
    const prefix = "第一行测试🙂\n第二行 #暮色\n第三行 @小满"
    await active()
    await page.keyboard.insertText(prefix)
    await wait(280)
    check((await active()).text===prefix, "first characters lost")
    await key("ArrowDown")
    await key("Enter")
    const body = Array.from({length:12},(_,i)=>"第"+(i+4)+"行").join("\n")
    await page.keyboard.insertText("\n"+body)
    await wait(520)
    const long = await active()
    check(long.text.endsWith("第15行") && long.text.split("\n").length===15,long)
    await click("预览")
    check((await tree()).includes("第15行"),"lost preview")
    await click("编辑",400)
    await click("表情")
    check((await tree()).includes("🙌"),"emoji menu missing")
    await key("Escape")
    check(!(await tree()).includes("🙌") && !(await tree()).includes("保存为草稿"),"Escape dismissed outer editor")
    await key("Escape")
    await click("继续编辑",560)
    const kept = await active()
    check(long.text===kept.text && long.pos===kept.pos,"lost selection")
    await click("模拟下次操作失败")
    await click("取消")
    await click("保存",560)
    check((await tree()).includes("保存失败") && (await active()).text===long.text,"failed save lost text")
    await click("取消")
    await click("保存",410)
    check((await measure()).drafts===1,"save did not persist")
    passed.push({step,lines:15,selection:long.pos})

    step = "A08"
    await click(/^切换身份/)
    check((await measure()).drafts===0,"cross-account draft leak")
    await click("回复动态 1",500)
    await active()
    await page.keyboard.insertText("临时身份二")
    await wait(150)
    await key("Escape")
    await click("保存")
    await click(/^切换身份/)
    await page.reload()
    await ready()
    await click("草稿箱")
    await click(/^回复 小满/,530)
    const reopened = await active()
    check(reopened.text===long.text && reopened.pos===long.pos,"wrong reply restored")
    // The native editing element often regains focus one frame before the
    // dialog enters the accessibility tree. Observe this dialog, not the
    // outgoing draft list, then verify the actual entity and stored ID.
    await find("关闭编辑器").waitFor({state:"visible", timeout:4000})
    check((await tree()).includes("提及 (1)"), "mention missing")
    const identity = await page.evaluate(() => Object.keys(localStorage)
      .filter(k=>k.startsWith("ktpane.workbench.") && k.endsWith("/weekend/2"))
      .some(k=>localStorage.getItem(k)?.includes("mika")))
    check(identity,"same-name mention identity lost")
    await key("Escape")
    await find("关闭编辑器").waitFor({state:"hidden", timeout:4000})
    check(!(await tree()).includes("关闭编辑器"),"unchanged draft asked again")
    await click("回复动态 1",490)
    check((await active()).text==="","wrong draft target")
    await page.keyboard.insertText("离线附件")
    await wait()
    for(let i=0;i<3;i++) await click("添加示例附件")
    check((await tree()).includes("加载失败"),"failed attachment missing")
    await click(/徒步路线/)
    check(!(await tree()).includes("加载失败"),"retry failed")
    await click("取消")
    await click("保存")
    check((await measure()).drafts===2,"separate targets not saved")
    await page.reload()
    await ready()
    await click("回复动态 1",480)
    check((await active()).text==="离线附件","wrong attachment draft")
    const files = ["湖畔暮色.png","徒步路线.pdf","林间小径.png"]
    for (const name of files) await page.getByRole("dialog").getByRole("button",{name})
      .waitFor({state:"visible",timeout:4000})
    const content = await tree()
    const stored = await page.evaluate(()=>Object.entries(localStorage).find(([key])=>
      key.startsWith("ktpane.workbench.") && key.endsWith("/weekend/1"))?.[1])
    for(const record of [content,stored]) {
      let prev = -1
      for(const file of files) {
        const at = record?.indexOf(file)
        check(at > prev && record.lastIndexOf(file)===at,"missing, duplicate or reordered attachment")
        prev=at
      }
    }
    await click("模拟下次操作失败")
    await click("回复",1050)
    check((await tree()).includes("发送失败"),"failed send discarded draft")
    await click(/写下回复/,300,"textbox")
    await active()
    await page.keyboard.insertText("未保存的修改")
    await wait()
    await click("取消")
    await click("丢弃")
    check((await measure()).drafts===2,"discarding a revision removed saved drafts")
    passed.push({step,accounts:2,targets:2,mention:"mika",attachments:3})
    check(errors.length===0,errors)
    return passed
  } catch(error) {
    throw Error(JSON.stringify({step,message:error.message,passed,errors,view:await measure(),tree:(await tree()).slice(-950)}))
  } finally {
    page.off("pageerror",fail)
  }
}
