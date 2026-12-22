import assert from "node:assert/strict"
import {interceptLinkMedia,picture} from "./workbench-links.mjs"
const body = n => `Garden${n} https://example.com/a${n} https://example.com/b${n}\nNext https://example.org/c${n}\n${picture}${n}`
export async function observeWarnings(page) {
  const {reads,pictures,opened}=await interceptLinkMedia(page)
  return async ({hit,command,dispatch,wait,snap,state,errors,menuSettled})=>{
    const tree=()=>page.locator("body").ariaSnapshot()
    const send=async (label,text)=>assert.equal(await command('fixture-warning '+JSON.stringify([label,text])),'ok')
    const button="临时显示此笔记"
    const gates=page.getByRole("button",{name:button,exact:true})
    const ready=async()=>{
      await page.waitForFunction(()=>window.ktpaneFeed?.()?.online===4)
      await page.getByRole("button",{name:"中继与身份",exact:true}).waitFor()
      await wait(550)
    }
    const reload=async()=>{await page.reload();await ready()}
    const settings=async (from,to,other)=>{
      await hit("工作台设置")
      await menuSettled(from)
      if(other)await other()
      if(to){
        await hit(from,"menu")
        await page.keyboard.press("Home")
        for(let i=0;i<["完全隐藏","隐藏正文","直接显示"].indexOf(to);i++) await page.keyboard.press("ArrowDown")
        await page.keyboard.press("Enter")
        await menuSettled(to)
      }
      await hit("完成")
      await page.getByRole("dialog").waitFor({state:"hidden",timeout:7500})
      await wait(680)
    }
    const undisclosed=async n=>{
      assert.doesNotMatch(await tree(),/Garden|Rain1|mixed1|theo.png|example.com|example.org/)
      assert.equal(await gates.count(),n)
      assert.ok((await tree()).includes("今晚在湖边"))
    }
    await settings("隐藏正文",null,()=>hit("允许联网获取摘要","switch"))
    await send("spoiler",body(1))
    await send("mixed","Rain1 https://example.com/mixed1")
    await hit(/2 条中继新动态/)
    await wait(600)
    await snap("initial")
    await undisclosed(2)
    assert.deepEqual([pictures,reads],[[],[]])
    const rows=(await dispatch({action:"read"})).rows
    assert.equal(rows.filter(row=>row.sensitive).length,2)
    const id=-1000000-rows.find(row=>row.body===body(1)).ordinal
    const root=page.getByRole("button",{name:new RegExp("已验签 敏感内容 .*查看讨论 "+id)})
    const click=async el=>{
      const b=await el.boundingBox({timeout:6000})
      assert.ok(b && b.y>=0 && b.y+b.height<=820,"offscreen")
      await page.mouse.click(b.x+b.width/2,b.y+b.height/2,{delay:55})
      await wait(850)
    }
    const selection=(await state()).selected
    await click(root.getByRole("button",{name:button,exact:true}))
    assert.equal((await state()).selected,selection)
    assert.deepEqual(reads.slice().sort(),["/b1","/c1"])
    assert.deepEqual(pictures,["?links=1"])
    assert.equal(await gates.count(),1)
    assert.doesNotMatch(await tree(),/Rain1/)
    await snap("revealed")
    console.log("temporary",selection,reads,pictures)
    await reload()
    await undisclosed(2)
    await hit("查看讨论 "+id)
    await undisclosed(3)
    await hit("回复当前笔记")
    assert.doesNotMatch(await tree(),/Garden|Rain1|example.com/)
    await hit("关闭编辑器")
    await settings("隐藏正文","完全隐藏")
    await undisclosed(0)
    await reload()
    await undisclosed(0)
    await snap("hidden")
    assert.equal(reads.length,2)
    assert.equal(pictures.length,1)
    await settings("完全隐藏","直接显示")
    // Inserting the two rows above a visible note preserves the reader's anchor.
    // A precomposed link in the accessibility tree can still be offscreen.
    await page.mouse.move(345,300)
    await page.mouse.wheel(0,-2600)
    await page.waitForFunction(()=>window.ktpaneFeed().relay?.key==="-1000004")
    await page.getByRole("button",{name:/example.com Card .*mixed1/}).first().waitFor({timeout:6500})
    assert.deepEqual(reads.slice(2).sort(),["/b1","/c1","/mixed1"])
    await snap("direct")
    console.log("direct",reads,pictures)
    await settings("直接显示","隐藏正文")
    await undisclosed(2)
    await settings("隐藏正文",null,async()=>{
      await hit("始终","menu")
      await page.keyboard.press("End")
      await page.keyboard.press("Enter")
      await menuSettled("从不")
    })
    const count=[pictures.length,reads.length]
    await click(root.getByRole("button",{name:button,exact:true}))
    await snap("no-media")
    assert.match(await tree(),/显示 1 项媒体内容/)
    assert.deepEqual([pictures.length,reads.length],count)
    await hit("发布动态")
    await page.waitForFunction(() => document.querySelector("compose-component")?.firstElementChild
      ?.shadowRoot?.activeElement?.matches(".compose-backing-field"))
    await page.keyboard.insertText("片尾的雨停了")
    await wait(410)
    await hit("标记为敏感内容","switch")
    await hit("关闭编辑器")
    await hit("保存")
    await reload()
    await hit("发布动态")
    assert.match(await tree(),/switch "标记为敏感内容" .*checked/)
    await snap("draft")
    await hit("发布")
    await page.waitForFunction(()=>window.ktpaneFeed().relayCount===6 && window.ktpaneFeed().drafts===0)
    const last=(await dispatch({action:"read"})).rows.find(row=>row.body==="片尾的雨停了")
    assert.ok(last?.sensitive && last.author==="weekend")
    await settings("隐藏正文","完全隐藏")
    assert.doesNotMatch(await tree(),/片尾的雨停了|Rain1|Garden/)
    assert.equal(await gates.count(),2)
    await snap("own")
    await hit(/^切换身份/)
    await ready()
    assert.doesNotMatch(await tree(),/片尾的雨停了|Rain1|Garden/)
    assert.equal(await gates.count(),2)
    await settings("完全隐藏","隐藏正文",async()=>{
      await hit("允许联网获取摘要","switch")
      await hit("从不","menu")
      await page.keyboard.press("Home")
      await page.keyboard.press("Enter")
      await menuSettled("始终")
    })
    assert.deepEqual(opened,[])
    assert.deepEqual(errors,[])
    console.log("pass", {reads,pictures,errors,own:last.sensitive})
  }
}
