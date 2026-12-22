// Isolated WKWebView. The only writes are signed list replacements in four loopback stores.
import {invoke,dispatch,wait,check,until,feed,tree,controls,hit,observeNetwork} from "./fieldnotes-native.mjs"
const {requests,violations}=observeNetwork(new Set())
const exists=label=>controls(label).length>0
const read=()=>dispatch({action:"read"})
async function run(){
  await until(()=>window.ktpaneReady && tree() && feed()?.online===4 && feed().relay,"mount",24000)
  const {rows,bookmarks}=await read()
  check(rows.length===3,"expected a fresh thread")
  const expected=[rows[1].id,rows[0].id]
  const first=!bookmarks
  if(first){
    for(const number of [1000000,1000001]){
      await hit("收藏动态 -"+number)
      await until(()=>exists("取消收藏 -"+number),"save "+number)
      await wait(200)
    }
  }
  const saved=(await read()).bookmarks
  check(saved.actor==="weekend" && saved.ids.join()===expected.join(),"wrong saved order")
  await hit("收藏")
  await until(()=>tree().textContent.includes("没有更多收藏"),"missing list")
  const y=n=>controls("取消收藏 -"+n)[0]?.getBoundingClientRect().top
  check(y(1000001)<y(1000000),"not newest first")
  if(!first){
    for (const number of [1000001,1000000]){
      await hit("取消收藏 -"+number)
      await until(()=>!exists("取消收藏 -"+number),"remove "+number)
      await wait(200)
    }
    await until(()=>tree().textContent.includes("暂无收藏"),"missing empty state")
  }
  const ending=(await read()).bookmarks
  check(!requests.length && !violations.length && ending.ids.length===(first?2:0),"unexpected result")
  await invoke("ktpane_set_title",{title:"a2-ok-"+(first?"sent":"reopened")+"-"+JSON.stringify({
    previous:saved.id,revision:ending.id,ids:ending.ids,network:requests.length
  })})
}
run().catch(error=>invoke("ktpane_set_title",{title:"a2-error-"+JSON.stringify({
  error:String(error),online:feed()?.online,violations
})}))
