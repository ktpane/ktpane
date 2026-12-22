// Both writes must originate from the Compose controls, across two WKWebView processes.
import {invoke,dispatch,wait,check,until,feed,tree,controls,hit,observeNetwork} from "./fieldnotes-native.mjs"
const {requests,violations}=observeNetwork(new Set())
const exists=label=>controls(label).length>0
const read=()=>dispatch({action:"read"})
async function run(){
  await until(()=>window.ktpaneReady && tree() && feed()?.online===4 && exists("中继与身份"),"mount",24000)
  const {rows,follows}=await read()
  check(rows.length===3 && rows[0].author==="yu","unexpected seed")
  const first=!follows
  if(first){
    const author=()=>[...tree().querySelectorAll('[role="button"]')].map(el=>(el.getAttribute("aria-label")||el.textContent).trim()).find(label=>label.startsWith("查看发起人"))
    await until(author,"missing root author")
    await hit(author())
    await hit("关注作者")
    await hit("确认关注")
    await until(()=>exists("已关注")||exists("取消关注"),"not committed")
    await wait(320)
  }
  const saved=(await read()).follows
  check(saved.actor==="weekend" && saved.ids.join()==="yu","wrong contact")
  await hit("关注")
  await until(()=>exists("关注列表 · 1") && exists("查看讨论 -1000000"),"missing root")
  if(!first){
    await hit("关注列表 · 1")
    await hit("已关注")
    await hit("确认取消关注")
    await until(()=>exists("完成"),"list not restored")
    await hit("完成")
    await until(()=>exists("探索本机动态") && !exists("查看讨论 -1000000"),"not removed")
  }
  const ending=(await read()).follows
  check(!requests.length && !violations.length && ending.ids.length===(first?1:0),"unexpected result")
  await invoke("ktpane_set_title",{title:"a2-ok-"+(first?"sent":"reopened")+"-"+JSON.stringify({
    previous:saved.id,revision:ending.id,network:requests.length
  })})
}
run().catch(error=>invoke("ktpane_set_title",{title:"a2-error-"+JSON.stringify({
  error:String(error),online:feed()?.online,violations
})}))
