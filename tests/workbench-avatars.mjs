// The live transport accepts fixture-profile only in its isolated test process.
// Pinned public PNGs are fetched by the real media runtime, with no proxy.
import assert from "node:assert/strict"
import {join} from "node:path"

const base = "https://raw.githubusercontent.com/CodyTseng/jumble/55c7d26753fc2b0e5940cc462358016179b557e1/src/screenshots/avatars/"
const src = (name,round) => base+name+".png"+(round===1?"":"?avatar-read="+round)
const key = "ktpane.workbench.v1/8/settings/6/device/profilePictureAutoLoadPolicy"
const denied = "https://unapproved.invalid/avatar.png"

export async function observeAvatars(page) {
  const allowed = new Set(["ren","aya","theo","nia"].flatMap(name=>[1,2].map(n=>src(name,n))))
  const reads=[], loaded=[]
  // Optional local replay of the same PNG bytes from the pinned checkout.
  // Continue to exercise CORS, decoding, crop and slot disposal in the app.
  const fixtures=process.env.JUMBLE_AVATARS
  console.log(fixtures?"local PNG replay":"public URLs")
  await page.route(url=>allowed.has(url.href),route=>{
    if (!fixtures) return route.continue()
    const name=new URL(route.request().url()).pathname.split("/").at(-1)
    return route.fulfill({path:join(fixtures,name), contentType:"image/png",
      headers:{"Access-Control-Allow-Origin":"*"}})
  })
  page.on("request",r=>{ if (allowed.has(r.url()) || r.url()===denied) reads.push(r.url()) })
  page.on("requestfailed",r=>{ if(allowed.has(r.url()))console.log("failed",r.url().split("/").at(-1),r.failure().errorText) })
  page.on("requestfinished",async r=>{
    if (allowed.has(r.url()) && (await r.response())?.status()===200) loaded.push(r.url())
  })
  return async ({state,hit,wait,dispatch,snap,errors,command,menuSettled})=>{
    const text=()=>page.locator("body").ariaSnapshot()
    const policy=()=>page.evaluate(k=>localStorage.getItem(k),key)
    const check=async (predicate,message)=>{
      for(let i=0;i<140;i++){
        if(await predicate())return
        await wait(110)
      }
      throw Error(message+" "+JSON.stringify(reads.map(u=>u.split("/").at(-1))))
    }
    const loadedAll=async (...urls)=>{
      await check(()=>urls.every(url=>loaded.includes(url)),"missing image response")
      await wait(600)
    }
    // A 200 header can precede decode by seconds. Check the actual colors
    // painted inside the requested circle and, separately, the enlarged crop.
    const painted=async (x,y,size)=>{
      await check(async ()=>{
        const data=await page.screenshot({clip:{x:Math.round(x),y:Math.round(y),width:size,height:size}})
        return page.evaluate(async data=>{
          const image=new Image()
          image.src="data:image/png;base64,"+data
          await image.decode()
          const c=document.createElement("canvas").getContext("2d")
          c.drawImage(image,0,0,24,24)
          const values=c.getImageData(0,0,24,24).data
          let vivid=0
          for(let i=0;i<values.length;i+=4) {
            const [r,g,b]=values.slice(i,i+3)
            if (Math.max(r,g,b)-Math.min(r,g,b)>45) vivid++
          }
          return vivid>65
        },data.toString("base64"))
      },"missing rendered portrait")
      await wait(220)
    }
    const checkProfile=async actor=>{
      const b=await page.getByRole("button",{name:new RegExp("^放大头像 @"+actor)}).boundingBox()
      await painted(b.x+12,b.y+12,64)
    }
    const fixture=async (actor,picture,about)=>{
      assert.equal(await command("fixture-profile "+JSON.stringify({actor,picture,about})),"ok")
    }
    const signed=async n=>{
      await fixture("xiaoman",src("ren",n),"A · 记录路边的猫")
      await fixture("mika",src("aya",n),"B · 记录雨后的街")
      const batch=await dispatch({action:"read"})
      const pair=["xiaoman","mika"].map(actor=>batch.profiles.find(row=>row.actor===actor))
      assert.notEqual(pair[0].pubkey,pair[1].pubkey)
      assert.equal(pair[0].picture,src("ren",n))
      assert.equal(pair[1].picture,src("aya",n))
      assert.equal(batch.rows.length,3)
      assert.equal((await state()).unread,0)
    }
    const profileBtn=i=>page.getByRole("button",{name:new RegExp("^查看作者 小满 -100000"+i)}).last()
    const hitProfile=async (i,actor)=>{
      const b=await profileBtn(i).boundingBox({timeout:4500})
      await page.mouse.click(b.x+14,b.y+14,{delay:45})
      await check(async ()=>(await state()).profile===actor,"wrong profile "+actor)
      await wait(350)
    }
    const choose=async visible=>{
      await hit("工作台设置")
      await check(async ()=>(await text()).includes("外观 · 显示头像"),"missing tiles")
      await snap(visible?"preference-off":"preference-on")
      await hit(visible?"显示":"隐藏","radio")
      await check(async ()=>(await policy())===(visible?"always":"never"),"policy write")
      await hit("完成")
      await page.getByRole("dialog").waitFor({state:"hidden",timeout:6000})
    }
    const initial=await state()
    assert.equal(await policy(),null)
    await signed(1)
    await loadedAll(src("ren",1),src("aya",1))
    const start=await profileBtn(1).boundingBox()
    const next=await profileBtn(2).boundingBox()
    await painted(start.x+5,start.y+5,26)
    await painted(next.x+5,next.y+5,26)
    await snap("visible")
    await page.mouse.move(start.x+18,start.y+18)
    await check(async ()=>(await text()).includes("A · 记录路边的猫"),"hover preview")
    await snap("hover")
    await page.mouse.move(4,4)
    await check(async ()=>!(await text()).includes("A · 记录路边的猫"),"hover left open")
    await choose(false)
    await snap("hidden")
    const hidden=await profileBtn(1).boundingBox()
    assert.ok(Math.abs((start.width-hidden.width)-44)<2,JSON.stringify({start,hidden}))
    assert.equal((await state()).selected,initial.selected)
    reads.length=0
    loaded.length=0
    await signed(2)
    await wait(680)
    assert.deepEqual(reads,[])
    await page.reload()
    await check(async ()=>await page.evaluate(()=>window.ktpaneFeed?.()?.online===4),"reload")
    await profileBtn(2).waitFor()
    assert.equal(await policy(),"never")
    await wait(620)
    assert.deepEqual(reads,[])
    await hitProfile(1,"xiaoman")
    await loadedAll(src("ren",2))
    assert.match(await text(),/A · 记录路边的猫/)
    assert.ok(!reads.includes(src("aya",2)))
    await checkProfile("xiaoman")
    await snap("profile-a")
    await hit(/^放大头像 @xiaoman/)
    await page.getByRole("dialog").waitFor()
    await painted(272,164,480)
    await snap("zoom")
    await page.keyboard.press("Escape")
    await page.getByRole("dialog").waitFor({state:"hidden"})
    assert.equal((await state()).profile,"xiaoman")
    await hit("返回讨论")
    await hitProfile(2,"mika")
    await loadedAll(src("aya",2))
    assert.match(await text(),/B · 记录雨后的街/)
    await checkProfile("mika")
    await snap("profile-b")
    await page.keyboard.press("Escape")
    await check(async ()=>!(await state()).profile,"Escape did not return")
    await wait(380)
    await page.keyboard.press("Enter")
    await check(async ()=>(await state()).profile==="mika","focus not returned to name")
    await hit("返回讨论")
    const result=await dispatch({action:"publish",actor:"weekend",body:"正文里的狐狸。\n"+src("theo",2),
      targets:4,operation:"9".repeat(32),revision:1,mentions:[]})
    assert.deepEqual(result.delivery.ack,[true,true,true,true])
    await hit(/1 条中继新动态/)
    await loadedAll(src("theo",2))
    await snap("body")
    await choose(true)
    await check(async ()=>Math.abs((await profileBtn(1).boundingBox())?.width-start.width)<2,"spacing not restored")
    await fixture("xiaoman",denied,"未授权的图片")
    await wait(750)
    await hitProfile(1,"xiaoman")
    assert.match(await text(),/未授权的图片/)
    assert.doesNotMatch(await text(),/放大头像/)
    assert.ok(!reads.includes(denied))
    await hit("返回讨论")
    await snap("denied")
    await hit("中继与身份")
    await hit("编辑本机资料")
    await snap("form")
    const inputs=page.getByRole("textbox")
    const type=async (i,value)=>{
      const b=await inputs.nth(i).boundingBox({timeout:4500})
      await page.mouse.click(b.x+28,b.y+b.height/2,{delay:55})
      await wait(270)
      await page.keyboard.press("ControlOrMeta+a")
      await page.keyboard.insertText(value)
      await wait(450)
    }
    await type(0,denied)
    assert.match(await text(),/请使用已允许/)
    await type(0,base+"a b.png")
    assert.match(await text(),/请使用已允许/)
    await type(0,src("nia",2))
    await type(1,"沿河散步")
    assert.ok(!reads.includes(src("nia",2)))
    await snap("before-save")
    await hit("保存资料")
    await check(async ()=>(await text()).includes("编辑本机资料"),"save not confirmed")
    await hit("完成")
    await loadedAll(src("nia",2))
    const saved=await dispatch({action:"read"})
    const me=saved.profiles.find(p=>p.actor==="weekend")
    assert.equal(me.picture,src("nia",2))
    assert.equal(me.about,"沿河散步")
    assert.equal(saved.rows.length,4)
    assert.equal((await state()).unread,0)
    assert.ok(!reads.includes(denied))
    assert.deepEqual(errors,[])
    await snap("saved")
    await choose(false)
    await hit("中继与身份")
    await menuSettled(/签名.*weekend/)
    await hit(/签名.*weekend/,"menu")
    await hit("访客")
    await menuSettled("访客")
    await hit("完成")
    await check(async ()=>(await state()).online===4,"guest watch")
    await check(async ()=>(await text()).includes("选择签名身份"),"guest retained writer")
    await snap("guest")
    await fixture("weekend",src("nia",1),"离开后的资料")
    await wait(700)
    assert.ok(!reads.includes(src("nia",1)))
    await hit(/^切换身份/)
    await menuSettled("访客")
    await hit("访客","menu")
    await hit(/签名.*weekend/)
    await menuSettled(/签名.*weekend/)
    await hit("完成")
    await loadedAll(src("nia",1))
    await choose(true)
    await page.emulateMedia({reducedMotion:"reduce"})
    for(const [width,height] of [[920,680],[919,680],[680,630],[679,630],[400,420],[1024,820]]) {
      await page.setViewportSize({width,height})
      await wait(360)
      assert.equal((await state()).dual,width>=680)
      await snap("size-"+width)
    }
    assert.deepEqual(errors,[])
    console.log(JSON.stringify({start,hidden,body:result.delivery.ack,rows:saved.rows.length,profiles:saved.profiles.length,
      policy:await policy(),reads:reads.map(u=>u.split("/").at(-1)),errors}))
  }
}
