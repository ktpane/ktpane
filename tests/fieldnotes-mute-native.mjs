// Isolated WebView, signed private list, then reopen and remove.
import {invoke,dispatch,wait,check,until,feed,tree,controls,hit,observeNetwork} from "./fieldnotes-native.mjs"
const {requests,violations}=observeNetwork(new Set())
const exists=label=>controls(label).length>0
const read=()=>dispatch({action:"read"})
async function run(){
  await until(()=>window.ktpaneReady && tree() && feed()?.online===4 && exists("中继与身份"),"mount",24000)
  const {rows,mutes}=await read()
  check(rows.length===3,"expected seed discussion")
  const first=!mutes
  if(first){
    await hit("动态 -1000000 的更多操作")
    await hit("私密屏蔽")
    await hit("确认私密屏蔽")
  }
  await until(()=>!exists("查看讨论") && feed().selected==null,"root remained visible")
  await wait(430)
  const saved=(await read()).mutes
  check(saved.actor==="weekend" && !saved.publicActors.length && saved.privateActors.join()==="yu","unexpected mutes")
  await hit("中继与身份")
  await hit("屏蔽列表")
  await until(()=>exists("转为公开"),"private marker")
  if(!first){
    await hit("解除屏蔽")
    await until(()=>!exists("解除屏蔽"),"remove")
    await hit("完成")
    await until(()=>exists("查看讨论"),"missing restored root")
  }
  const ending=(await read()).mutes
  check(!requests.length && !violations.length && ending.privateActors.length===(first?1:0),"unexpected result")
  await invoke("ktpane_set_title",{title:"a2-ok-"+(first?"sent":"reopened")+"-"+JSON.stringify({
    previous:saved.id,revision:ending.id,network:requests.length
  })})
}
run().catch(error=>invoke("ktpane_set_title",{title:"a2-error-"+JSON.stringify({
  error:String(error),online:feed()?.online,violations
})}))
