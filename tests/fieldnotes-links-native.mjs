import {invoke, dispatch, key, wait, check, until, phase, evidence, feed, tree, controls, reload, hit, observeNetwork, relay} from "./fieldnotes-native.mjs"

const url="https://example.org/"
const endpoint="https://scout.jumble.social/?url="+encodeURIComponent(url)
const {requests,violations}=observeNetwork(new Set([endpoint]))
const pref=key.replace("mediaAutoLoadPolicy","remoteLinkSummaries")
const body=id=>id+" · https://example.com/left "+url
const {publish,finish}=relay(body,violations)
const rendered=()=>tree()?.textContent?.includes("Example Domain")

async function toggle(value) {
  await hit("工作台设置")
  await hit("允许联网获取摘要","switch")
  await until(()=>localStorage.getItem(pref)===String(value),"consent not saved")
  await hit("完成")
  await until(()=>!controls("完成").length,"settings stayed open")
}
async function run(){
  await until(()=>window.ktpaneReady && tree() && feed()?.online===4 && feed().relay,"mount",20000)
  const {rows}=await dispatch({action:"read"})
  if(rows.length===3){
    await publish("A",4)
    await publish("B",5)
    await publish("C",6)
    return reload("posted")
  }
  check(rows.length===6,"expected three new posts")
  await until(()=>tree().textContent.includes("example.org"),"missing text")
  await wait(600)
  if(phase==="posted"){
    check(localStorage.getItem(pref)===null && requests.length===0 && !rendered(),"unexpected request before consent")
    evidence.before=0
    await toggle(true)
  } else check(localStorage.getItem(pref)==="true","lost preference")
  await until(rendered,"no real metadata title",21000)
  check(!violations.length && requests.length===1 && requests[0].status===200,"missing shared CORS request")
  evidence.cors=requests[0].status
  evidence.title="Example Domain"
  if(phase==="posted") return finish("sent")
  await toggle(false)
  await until(()=>!rendered(),"stale summary after revocation")
  check(requests.length===1,"unexpected second request")
  evidence.withdrawn=true
  return finish("reopened")
}
run().catch(error=>invoke("ktpane_set_title",{title:"a2-error-"+JSON.stringify({
  error:String(error),requests,violations,rows:feed()?.relayCount
})}))
