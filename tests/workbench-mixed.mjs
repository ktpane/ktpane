// workbench-live.mjs --mixed. Only the successful retry goes to the public
// MDN flower sample. The first 404 and all PNG responses are local fixtures.
import assert from "node:assert/strict"

const film = "https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4?id=4"
const raw = "https://raw.githubusercontent.com/CodyTseng/jumble/55c7d26753fc2b0e5940cc462358016179b557e1/public/pwa-512x512.png"
const images = Array.from({length:15}, (_,i) => raw+"?id="+(i+1))
const blocked = ["http://unapproved.invalid/test.jpg", "https://unapproved.invalid/movie.mp4"]
const mixed = ["http://unapproved.invalid/other.jpg", "https://unapproved.invalid/other.mp4"]
const denied = [...blocked, ...mixed]
const policy = "ktpane.workbench.v1/8/settings/6/device/mediaAutoLoadPolicy"

export async function observeMixed(page) {
  const headers = {"Access-Control-Allow-Origin":"*", "Cache-Control":"no-store"}
  const png = await page.evaluate(() => {
    const canvas = document.createElement("canvas")
    canvas.width = canvas.height = 512
    const ctx = canvas.getContext("2d")
    ctx.fillStyle = "#2374ae"
    ctx.fillRect(0,0,512,512)
    return canvas.toDataURL().split(",")[1]
  })
  const sent = [], responses = []
  const watched = new Set([...denied, film])
  const pictures = new Set()
  let attempts = 0
  await page.route(url => images.includes(url.href), route =>
    route.fulfill({contentType:"image/png", headers, body:Buffer.from(png,"base64")}))
  await page.route(url => url.href===film, route => ++attempts===1
    ? route.fulfill({status:404, headers, body:"missing"})
    : route.continue())
  page.on("request", r => {
    if (watched.has(r.url())) sent.push(r.url())
    if (images.includes(r.url())) pictures.add(r.url())
  })
  page.on("response", r => { if (r.url()===film) responses.push(r.status()) })
  // Also detect attempts stopped by mixed-content rules or CSP before a request.
  await page.addInitScript(urls => {
    const fetch = window.fetch.bind(window)
    window.deniedFetches = []
    window.fetch = (input, options) => {
      const url = input instanceof Request ? input.url : String(input)
      if (urls.includes(url)) window.deniedFetches.push(url)
      return fetch(input, options)
    }
  }, denied)

  return async ({state,hit,wait,dispatch,snap,errors,menuSettled}) => {
    const tree = () => page.locator("body").ariaSnapshot()
    const bars = page.getByRole("button",{name:/^显示 \d+ 项媒体内容$/})
    const dialog = page.getByRole("dialog")
    const bodies = []
    const publish = async body => {
      bodies.push(body)
      const result = await dispatch({action:"publish",actor:"weekend",body,targets:4,
        operation:bodies.length.toString(16).padStart(32,"0"),revision:1,mentions:[]})
      assert.deepEqual(result.delivery.ack,[true,true,true,true])
      assert.equal(result.rows.find(r => r.id===result.received).body,body)
      await page.waitForFunction(() => window.ktpaneFeed().unread===1,null,{timeout:25000})
      await wait(300)
      await hit(/1 条中继新动态/)
      await page.waitForFunction(() => window.ktpaneFeed().unread===0)
      assert.equal((await state()).selected,null)
    }
    const inspectLink = async url => {
      await hit(url,"link")
      await dialog.waitFor({timeout:5000})
      const contents = await dialog.ariaSnapshot()
      assert.match(contents,/外部链接/)
      assert.match(contents,/复制链接/)
      assert.ok(contents.includes(url),contents)
      await snap(url===film ? "mixed-original" : "mixed-link-"+new URL(url).protocol.slice(0,-1))
      await hit("关闭")
      await dialog.waitFor({state:"hidden",timeout:6000})
      assert.equal((await state()).selected,null)
    }
    await hit("切换单栏")
    await hit("工作台设置")
    await menuSettled("始终")
    await hit("始终","menu")
    // The video and gallery suites use End + Enter. Cover picking the
    // actual list row with the pointer here, once it has appeared.
    await page.getByRole("button",{name:"从不",exact:true}).waitFor()
    await hit("从不")
    await menuSettled("从不")
    await page.waitForFunction(key => localStorage.getItem(key)==="never",policy)
    await hit("完成")
    await dialog.waitFor({state:"hidden",timeout:6000})

    await publish(["Denied · 原址可见",...blocked].join("\n"))
    assert.match(await tree(),/未授权的图片来源/)
    assert.match(await tree(),/未授权的视频来源/)
    assert.equal(await bars.count(),0)
    for (const url of blocked) await inspectLink(url)
    assert.deepEqual(sent,[])
    assert.deepEqual(await page.evaluate(() => window.deniedFetches),[])
    await snap("mixed-denied")

    await publish(images.flatMap((url,i) => ["长帖第 "+(i+1)+" 段",url]).join("\n"))
    assert.equal(pictures.size,0)
    await hit("显示 15 项媒体内容")
    await wait(850)
    const first = pictures.size
    assert.ok(pictures.has(images[0]) && first<images.length,
      "Expected a partial first screen of images, saw "+first)
    await snap("mixed-first")
    await page.mouse.move(438,552)
    for (let i=0; i<5 && pictures.size===first; ++i) {
      await page.mouse.wheel(0,620)
      await wait(550)
    }
    const next = pictures.size
    assert.ok(next>first,"No additional image requested after scrolling")
    assert.doesNotMatch(await tree(),/重新加载 · /)
    await snap("mixed-next")
    console.log("Injected PNGs requested before/after scroll",first,next,"of",images.length)

    await publish(["Mixed · 只折叠可加载项",film,...mixed,"文末保留"].join("\n"))
    assert.equal(await bars.count(),1)
    for (const url of mixed) assert.equal(await page.getByRole("link",{name:url,exact:true}).count(),1)
    assert.match(await tree(),/文末保留/)
    assert.deepEqual(sent,[])
    await snap("mixed-folded")
    await hit("显示 1 项媒体内容")
    const retry = page.getByRole("button",{name:"重新载入",exact:true})
    assert.deepEqual(errors,[])
    await retry.waitFor({timeout:5000})
    assert.deepEqual(responses,[404])
    assert.deepEqual(sent,[film])
    assert.match(await tree(),/读取失败 404/)
    await snap("mixed-404")
    await inspectLink(film)
    assert.deepEqual(sent,[film])
    await hit("重新载入")
    await page.getByRole("img",{name:"flower.mp4",exact:true}).waitFor({timeout:25000})
    assert.equal(await retry.count(),0)
    assert.deepEqual(responses,[404,200])
    assert.deepEqual(sent,[film,film])
    assert.match(await tree(),/文末保留/)
    await snap("mixed-recovered")
    console.log("Denied sources stayed readable. Injected 404, opened original link, retried MDN",responses)

    assert.deepEqual(sent.filter(url => denied.includes(url)),[])
    assert.deepEqual(await page.evaluate(() => window.deniedFetches),[])
    const rows = (await dispatch({action:"read"})).rows
    for (const body of bodies) assert.equal(rows.filter(r => r.body===body).length,1)
    assert.deepEqual(errors,[])
    console.log("Verified",bodies.length,"original bodies on four loopback relays")
  }
}
