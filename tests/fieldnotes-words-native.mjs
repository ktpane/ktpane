// Observe signed list replacement and live UI changes in two isolated WebView processes.
// Edits go through the real Tauri command. The browser suite covers typing and confirmations.
import {invoke,dispatch,wait,check,until,feed,tree,controls,hit,observeNetwork} from "./fieldnotes-native.mjs"
const {requests,violations}=observeNetwork(new Set())
const exists=label=>controls(label).length>0
const read=()=>dispatch({action:"read"})
const change=async (word,hidden,add,previous)=>{
  const result=await dispatch({action:"muteword",actor:"weekend",word,private:hidden,add,previous})
  check(result.received===result.mutes.id,"revision mismatch")
  return result.mutes
}
async function run(){
  await until(()=>window.ktpaneReady && tree() && feed()?.online===4 && exists("中继与身份"),"mount",24000)
  const {rows,mutes}=await read()
  check(rows.length===3,"expected seed discussion")
  const first=!mutes
  if(first) {
    await until(()=>exists("查看讨论"),"initial root")
    const a=await change(" 湖边 ",true,true,null)
    await until(()=>!exists("查看讨论") && feed().selected==null,"hidden root")
    await change("湖边",false,true,a.id)
  }
  const saved=(await read()).mutes
  check(saved.actor==="weekend" && saved.publicWords.join()==="湖边" && saved.privateWords.join()==="湖边","wrong groups")
  await until(()=>!exists("查看讨论") && feed().selected==null,"root remained visible")
  await hit("工作台设置")
  await until(()=>exists("移除公开屏蔽词 湖边") && exists("移除私密屏蔽词 湖边"),"two controls")
  await hit("完成")
  await wait(480)
  if(!first) {
    const left=await change("湖边",false,false,saved.id)
    check(!left.publicWords.length && left.privateWords.join()==="湖边","unexpected remaining group")
    await wait(580)
    check(!exists("查看讨论"),"restored too soon")
    await change("湖边",true,false,left.id)
    await until(()=>exists("查看讨论"),"root not restored")
  }
  const ending=(await read()).mutes
  check(!requests.length && !violations.length && ending.privateWords.length===(first?1:0),"unexpected result")
  await invoke("ktpane_set_title",{title:"a2-ok-"+(first?"sent":"reopened")+"-"+JSON.stringify({
    previous:saved.id,revision:ending.id,network:requests.length
  })})
}
run().catch(error=>invoke("ktpane_set_title",{title:"a2-error-"+JSON.stringify({
  error:String(error),online:feed()?.online,violations
})}))
