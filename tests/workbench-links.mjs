import assert from "node:assert/strict"
export const picture = "https://raw.githubusercontent.com/CodyTseng/jumble/55c7d26753fc2b0e5940cc462358016179b557e1/src/screenshots/avatars/theo.png?links="
const body = n => `L${n} · Links https://example.com/a${n} https://example.com/b${n}\nNext https://example.org/c${n}\n${picture}${n}`
export async function interceptLinkMedia(page) {
  const reads=[],pictures=[],opened=[]
  await page.exposeFunction("recordLink",url=>opened.push(url))
  await page.route("https://scout.jumble.social/**",async route=>{
    const url=new URL(route.request().url()).searchParams.get("url")
    const path=new URL(url).pathname
    reads.push(path)
    await route.fulfill({status:path.includes("fail")?503:200,json:{title:"Card "+path,description:"Intro "+path},headers:{"Access-Control-Allow-Origin":"*"}})
  })
  await page.route(url=>url.href.startsWith(picture),route=>{
    pictures.push(new URL(route.request().url()).search)
    return route.fulfill({path:"templates/showcase/web-static/media/0.jpg",contentType:"image/jpeg",headers:{"Access-Control-Allow-Origin":"*"}})
  })
  return {reads,pictures,opened}
}
export async function observeLinks(page) {
  const {reads,pictures,opened}=await interceptLinkMedia(page)
  return async ({hit,dispatch,wait,snap,state,errors,menuSettled})=>{
    const tree=()=>page.locator("body").ariaSnapshot()
    const publish=async(n,text=body(n))=>{
      const sent=await dispatch({action:"publish",actor:"weekend",body:text,targets:4,operation:String(n).repeat(32),revision:1,mentions:[]})
      assert.deepEqual(sent.delivery.ack,[true,true,true,true])
      await hit(/1 条中继新动态/)
      await wait(700)
      console.log(n,reads,pictures)
      await snap("links"+n)
    }
    const settings=async work=>{
      await hit("工作台设置")
      await page.getByRole("switch",{name:"链接预览",exact:true}).waitFor({timeout:6000})
      await work()
      await hit("完成")
      await page.getByRole("dialog").waitFor({state:"hidden",timeout:9000})
      await wait(400)
    }
    const auto=async on=>{
      await menuSettled(on?"从不":"始终")
      await hit(on?"从不":"始终","menu")
      await page.keyboard.press(on?"Home":"End")
      await page.keyboard.press("Enter")
      await menuSettled(on?"始终":"从不")
    }
    const until=async pattern=>{
      for(let i=0;i<75;i++){if(pattern.test(await tree()))return;await wait(120)}
      assert.match(await tree(),pattern)
    }
    await publish(1)
    assert.deepEqual(reads,[])
    assert.deepEqual(pictures,["?links=1"])
    await settings(async()=>{
      assert.match(await tree(),/switch "链接预览" .*checked/)
      await hit("允许联网获取摘要","switch")
    })
    await until(/Card \/b1[\s\S]*Card \/c1/)
    console.log("online",reads)
    await snap("online")
    assert.deepEqual(reads.slice().sort(),["/b1","/c1"])
    const selection=(await state()).selected
    await hit(/^example.com Card \/b1/)
    assert.deepEqual(opened,["https://example.com/b1"])
    assert.equal((await state()).selected,selection)
    await settings(()=>auto(false))
    await publish(2)
    assert.deepEqual(pictures,["?links=1"])
    const reveal=page.getByRole("button",{name:/已验签 L2 · Links/}).getByRole("button",{name:"显示 1 项媒体内容"})
    const box=await reveal.boundingBox({timeout:5000})
    await page.mouse.click(box.x+box.width/2,box.y+box.height/2,{delay:65})
    await wait(650)
    assert.ok(pictures.includes("?links=2"))
    assert.deepEqual(reads.slice().sort(),["/b1","/c1"])
    await settings(async()=>{
      await hit("链接预览","switch")
      await auto(true)
    })
    await publish(3)
    assert.ok(pictures.includes("?links=3"))
    assert.deepEqual(reads.slice().sort(),["/b1","/c1"])
    await hit("https://example.com/a3","link")
    await snap("menu")
    await hit("查看本机讨论")
    await until(/Card \/a3/)
    await snap("discussion")
    assert.deepEqual(reads.slice().sort(),["/a3","/b1","/c1"])
    await page.keyboard.press("Escape")
    await page.getByRole("dialog").waitFor({state:"hidden",timeout:8000})
    await page.reload()
    await until(/https:\/\/example.com\/a3/)
    await wait(550)
    assert.deepEqual(reads.slice().sort(),["/a3","/b1","/c1"])
    await settings(async()=>{
      assert.match(await tree(),/switch "允许联网获取摘要" .*checked/)
      await hit("链接预览","switch")
    })
    await until(/Card \/b3/)
    await publish(4,"Fallback https://example.com/fail4")
    assert.ok(reads.includes("/fail4"))
    assert.ok(!reads.includes("/a1") && !reads.includes("/a2"))
    await until(/button "example.com example.com example.com\/fail4"/)
    await snap("fallback")
    const before=reads.length
    await publish(5,"Local https://127.0.0.1:9/secret\nDenied https://example.com/old http://example.org/clear\nhttps://printer.local/name")
    await wait(550)
    assert.equal(reads.length,before)
    assert.equal(opened.length,1)
    assert.deepEqual(errors,[])
    console.log({reads,pictures,opened,selection})
  }
}
