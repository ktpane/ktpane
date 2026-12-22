import {invoke, dispatch, wait, check, until, phase, evidence, feed, tree, controls, reload, hit, observeNetwork, relay} from "./fieldnotes-native.mjs"

const photo = "https://raw.githubusercontent.com/CodyTseng/jumble/55c7d26753fc2b0e5940cc462358016179b557e1/src/screenshots/avatars/theo.png?links=1"
const {requests,violations} = observeNetwork(new Set([photo]))
const body = id => "Garden" + id + "\n" + photo
const {publish,finish} = relay(body,violations)
const button = "临时显示此笔记"
async function run() {
  await until(()=>window.ktpaneReady && tree() && feed()?.online===4 && feed().relay,"mount",20000)
  const {rows}=await dispatch({action:"read"})
  if(rows.length===3){
    await publish("A",4,true)
    await publish("B",5,true)
    await publish("C",6,true)
    return reload("posted")
  }
  check(rows.length===6 && rows.filter(r=>r.sensitive).length===3,"lost warning tags")
  await until(()=>controls(button).length>=2,"warning controls")
  await wait(600)
  check(!requests.length && !tree().textContent.includes("Garden"),"premature disclosure")
  evidence.before=0
  if(phase==="posted"){
    await hit(button)
    await until(()=>tree().textContent.includes("Garden"),"no revealed text")
    await until(()=>requests[0]?.status===200,"no photo response",20000)
    check(requests.length===1 && controls(button).length>=1,"revealed multiple posts")
    evidence.status=requests[0].status
    return finish("sent")
  }
  return finish("reopened")
}
run().catch(error=>invoke("ktpane_set_title",{title:"a2-error-"+JSON.stringify({
  error:String(error),requests,violations,rows:feed()?.relayCount
})}))
