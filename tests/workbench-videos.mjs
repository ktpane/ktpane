// Opt in with workbench-live.mjs --video. Same public CC0 short film and
// event bodies as the Jumble guest. No replacement media or clock.
import assert from "node:assert/strict"

const film="https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4"
const urls=[film,film+"?id=2",film+"?id=3"]
const posts=[
  ["Video V3 · 快速滚过",urls[2]],
  ["Marker V2 · 停留和离开", ...Array.from({length:15},(_,i)=>"位置 "+(15-i))],
  ["Video V2 · 停留后离开",urls[1]],
  ["Video V1 · 单视频",urls[0]]
].map(parts=>parts.join("\n"))
const denied="https://unapproved.invalid/movie.mp4"
const prefix="ktpane.workbench.v1/8/settings/6/device/"
export async function observeVideos(page) {
  const sent=[],ok=[]
  await page.route(url=>urls.includes(url.href), route=>route.continue())
  page.on("request",r=>{if(urls.includes(r.url()) || r.url()===denied) sent.push(r.url())})
  page.on("response",r=>{if(urls.includes(r.url()) && r.status()===200) ok.push(r.url())})
  await page.addInitScript(()=>{
    const videos=[]
    const create=document.createElement.bind(document)
    document.createElement=(...args)=>{
      const el=create(...args)
      if(el instanceof HTMLVideoElement) {
        videos.push(el)
        el.addEventListener("timeupdate",()=>{
          if(el.lastTime>el.duration-.6 && el.currentTime<.6) el.wrapped=true
          el.lastTime=el.currentTime
        })
      }
      return el
    }
    window.clipStates=()=>videos.filter(v=>v.hasAttribute("src")).map(v=>({
      paused:v.paused,t:v.currentTime,duration:v.duration,muted:v.muted,loop:v.loop,
      size:[v.videoWidth,v.videoHeight],wrapped:!!v.wrapped,
    }))
  })
  return async({state,hit,wait,dispatch,snap,errors,menuSettled})=>{
    const read=()=>page.evaluate(()=>window.clipStates())
    const prefs=()=>page.evaluate(p=>["mediaAutoLoadPolicy","autoplay","videoLoop"].map(k=>localStorage.getItem(p+k)),prefix)
    const check=async(label,predicate,timeout=12000)=>{
      const end=Date.now()+timeout
      let clips
      do {
        clips=await read()
        if(predicate(clips)) {console.log(label,JSON.stringify(clips));return clips}
        await wait(75)
      } while (Date.now()<end)
      assert.fail(label+" "+JSON.stringify({clips,sent,ok,errors}))
    }
    const bars=page.getByRole("button",{name:"显示 1 项媒体内容",exact:true})
    const change=async (mode,flip=false)=>{
      await hit("工作台设置")
      const menu=mode==="never"?"始终":"从不"
      await menuSettled(menu)
      if(mode) {
        await hit(menu,"menu")
        await page.keyboard.press(mode==="never"?"End":"Home")
        await page.keyboard.press("Enter")
        await menuSettled(mode==="never"?"从不":"始终")
      }
      if(flip) {
        await hit(/视频自动播放/,"switch")
        await hit(/视频循环播放/,"switch")
      }
      await hit("完成")
      await page.getByRole("dialog").waitFor({state:"hidden",timeout:10000})
    }
    let nonce=0
    const publish=async body=>{
      const result=await dispatch({action:"publish",actor:"weekend",body,targets:4,
        operation:(++nonce).toString(16).padStart(32,"0"),revision:1,mentions:[]})
      assert.deepEqual(result.delivery.ack,[true,true,true,true])
      assert.equal(result.rows.find(r=>r.id===result.received).body,body)
    }
    const reveal=async n=>{
      await page.waitForFunction(n=>window.ktpaneFeed().unread===n,n,{timeout:25000})
      await wait(300)
      await hit(new RegExp(n+" 条中继新动态"))
      await page.waitForFunction(()=>window.ktpaneFeed().unread===0)
    }
    const expand=async()=>{
      const box=await bars.first().boundingBox({timeout:4000})
      assert.ok(box?.height>0 && box.y>0 && box.y<400)
      const before=(await state()).selected
      await page.mouse.click(box.x+box.width/2,box.y+box.height/2,{delay:55})
      await wait(400)
      assert.equal((await state()).selected,before)
      return box
    }
    assert.deepEqual(await prefs(),[null,null,null])
    await change("never")
    for(const post of posts) await publish(post)
    await reveal(posts.length)
    await snap("never")
    assert.deepEqual(sent,[])
    assert.equal(await bars.count(),3)
    const box=await expand()
    const wheel=async dy=>{
      await page.mouse.move(box.x+box.width/2,410)
      await page.mouse.wheel(0,dy)
      await wait(410)
    }
    const [start]=await check("muted autoplay",v=>v.length===1 && !v[0].paused && v[0].t>.1)
    assert.ok(start.muted && !start.loop && start.size[0]>0 && start.duration>4)
    assert.deepEqual(sent,[film])
    assert.deepEqual(ok,[film])
    await snap("first")
    const distance=Math.round(box.y+25)
    await wheel(distance)
    const [paused]=await check("clipped pause",v=>v.length===1 && v[0].paused && v[0].t<v[0].duration)
    await wait(500)
    assert.equal((await read())[0].t,paused.t)
    await snap("clipped")
    await wheel(-distance)
    await check("full resume",v=>!v[0]?.paused && v[0]?.t>paused.t+.1)
    await change(null,true)
    assert.deepEqual(await prefs(),["never","false","true"])
    await page.reload()
    await page.waitForFunction(()=>window.ktpaneReady && window.ktpaneFeed?.()?.online===4)
    await wait(650)
    assert.deepEqual(await prefs(),["never","false","true"])
    assert.deepEqual(sent,[film])
    assert.equal(await bars.count(),3)
    await expand()
    await check("manual mode",v=>v.length===1 && v[0].loop && v[0].size[0]>0)
    await wait(700)
    const [idle]=await read()
    assert.ok(idle.paused && idle.t===0)
    await hit("播放")
    await check("loop crossed end",v=>v.length===1 && v[0].wrapped && !v[0].paused)
    await wheel(distance)
    const [stopped]=await check("manual clipped",v=>v[0]?.paused)
    await wheel(-distance)
    await wait(600)
    const [returned]=await read()
    assert.ok(returned.paused && returned.t===stopped.t)
    assert.deepEqual(sent,[film,film])
    await change("always",true)
    assert.deepEqual(await prefs(),["always","true","false"])
    await check("two live decoders",v=>v.length>=2 && v.every(x=>x.size[0]>0 && x.muted && !x.loop) && v.filter(x=>!x.paused).length===1)
    await snap("both")
    await wheel(620)
    await check("third clip requested",()=>ok.includes(urls[2]))
    await publish("Denied\n"+denied)
    await reveal(1)
    assert.match(await page.locator("body").ariaSnapshot(),/未授权的视频来源/)
    assert.ok(!sent.includes(denied))
    const rows=(await dispatch({action:"read"})).rows
    for(const body of posts) assert.equal(rows.filter(r=>r.body===body).length,1)
    assert.deepEqual(errors,[])
    console.log("Verified V1–V3, 4/4 loopback, reload, policy restoration, denied origin",JSON.stringify(sent))
  }
}
