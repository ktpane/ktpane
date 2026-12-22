import assert from "node:assert/strict"
export function observeBookmarks(page){
  return async ({hit,dispatch,state,snap,wait,errors})=>{
    const tree=()=>page.locator("body").ariaSnapshot()
    const check=async re=>{
      for(let i=0;i<60;i++) {if(re.test(await tree()))return;await wait(130)}
      assert.match(await tree(),re)
    }
    const title="有雨的周末"
    const saved=await dispatch({action:"publish",actor:"weekend",body:title,targets:4,operation:"b".repeat(32),revision:1,mentions:[]})
    assert.deepEqual(saved.delivery.ack,[true,true,true,true])
    await hit(/1 条中继新动态/)
    await check(/有雨的周末/)
    const id=saved.received
    const parent=saved.rows[0].id,reply=saved.rows[1].id
    const verify=async ids=>{
      const view=await dispatch({action:"read"})
      assert.deepEqual(view.bookmarks?.ids??[],ids)
      assert.equal(view.rows.length,4)
      assert.equal((await state()).unread,0)
    }
    const top="收藏动态 -1000003", undo="取消收藏 -1000003"
    await hit(top)
    await check(/取消收藏 -1000003/)
    assert.equal((await state()).selected,-1000000)
    await verify([id])
    await snap("saved")
    await hit("收藏动态 -1000001")
    await verify([reply,id])
    await hit("收藏")
    await check(/没有更多收藏/)
    const contents=await tree()
    assert.ok(contents.indexOf("我会早一点到")>=0 && contents.indexOf("我会早一点到")<contents.indexOf(title))
    assert.doesNotMatch(contents,/回复动态 -1000001[^\n]*54\b/)
    await snap("list")
    await page.mouse.move(6,10)
    await page.setViewportSize({width:380,height:630})
    await page.waitForFunction(()=>window.ktpaneFeed().nav===48 && !window.ktpaneFeed().dual)
    await check(/没有更多收藏/)
    await snap("narrow")
    await page.setViewportSize({width:1024,height:820})
    // The accessibility overlay can still have the old single-column bounds.
    await page.waitForFunction(()=>window.ktpaneFeed().nav===208 && window.ktpaneFeed().dual)
    const open="查看讨论 -1000001"
    await page.getByRole("button",{name:open,exact:true}).evaluate(async el=>{
      let previous=0,stable=0
      for(let n=0;n<150;n++){
        await new Promise(requestAnimationFrame)
        const {x,width}=el.getBoundingClientRect()
        const feedEnd=(innerWidth+window.ktpaneFeed().nav)/2
        if(x>innerWidth/2 && x+width<=feedEnd && x===previous && width>0) {
          if(++stable===4)return
        }else stable=0
        previous=x
      }
      throw Error("Discussion button did not reach the dual-column position")
    })
    await hit(open)
    assert.equal((await state()).selected,-1000000)
    await hit(/^切换身份/)
    await page.waitForFunction(()=>window.ktpaneFeed().online===4)
    await check(/暂无收藏/)
    await verify([])
    await snap("other")
    await hit("本机中继")
    await hit("收藏动态 -1000000")
    await verify([parent])
    await hit(/^切换身份/)
    await page.waitForFunction(()=>window.ktpaneFeed().online===4)
    await hit("收藏")
    await check(/没有更多收藏/)
    await verify([reply,id])
    await page.reload()
    await page.waitForFunction(()=>window.ktpaneFeed?.()?.online===4)
    await hit("收藏")
    await check(/没有更多收藏/)
    await verify([reply,id])
    await snap("reopened")
    for(let i=0;i<4;i++)await dispatch({action:"network",source:i,mode:"readonly"})
    await hit(undo)
    await check(/未确认收藏变更/)
    await verify([reply,id])
    await snap("rejected")
    for(let i=0;i<4;i++)await dispatch({action:"network",source:i,mode:"online"})
    await hit(undo)
    await verify([reply])
    await hit("取消收藏 -1000001")
    await check(/暂无收藏/)
    await verify([])
    await snap("empty")
    await hit("返回中继")
    await hit("中继与身份")
    await hit(/签名.*weekend/,"menu")
    await page.keyboard.press("End")
    await page.keyboard.press("Enter")
    await wait(600)
    await hit("完成")
    await check(/访客/)
    assert.doesNotMatch(await tree(),/button "(取消收藏|收藏)/)
    assert.deepEqual(errors,[])
    console.log("OK add, reply, reverse order, identity, reopen, rejection, remove, guest",errors)
  }
}
