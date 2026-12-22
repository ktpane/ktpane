// Runs only in a temporary local WKWebView test bundle with an isolated store.
const {invoke, Channel} = globalThis.__TAURI__.core;
const read = () => invoke("studio_runs");
const wait = ms => new Promise(done => setTimeout(done, ms));
const check = (ok, reason) => { if (!ok) throw Error(reason); };
const until = async test => {
  for (let n=0; n<300; n++) {
    if (test()) return;
    await wait(80);
  }
  throw Error("No measured Studio state");
};
async function test() {
  const ipc = !!document.querySelector("meta[name=shell]");
  const frames = [];
  if (ipc) {
    const subscription = {owner:"studio", generation:2};
    const channel = new Channel(raw => frames.push(JSON.parse(raw)));
    await invoke("studio_watch",{...subscription,channel,payload:""});
    await invoke("studio_unwatch",{...subscription,generation:1});
  } else {
    await until(() => globalThis.ktpaneChat?.()?.loaded === true);
  }
  const snapshot = await read();
  const inbox = await invoke("studio_inbox");
  const id="Shared/Notes.kt";
  const text="@"+id+" 上海 👩🏽‍💻";
  const request = {workspace:"Notes", session:"notes", messageId:"f".repeat(32), model:"deepseek-flash High",
    permission:"view", revision:7, text, selection:[0,text.length],
    references:[{source:"file",start:0,id,text:"@"+id}]};
  const start = () => invoke("studio_start",{sequence:1,messageId:request.messageId});
  if (!inbox.length) {
    check(snapshot.length===0,"unexpected journal");
    let failed=false;
    try { await invoke("studio_submit",{request,mode:"refuse"}); } catch { failed=true; }
    check(failed && !(await read()).length, "refusal changed the journal");
    const ack=await invoke("studio_submit",{request,mode:"normal"});
    check(!ack.duplicate && ack.sequence===1,"could not seed independent inbox");
    return "seeded";
  }
  check(inbox.length===1 && inbox[0].request.text===text,"inbox mismatch");
  const result = await start();
  if (snapshot[0]?.stage==="unknown") {
    check(result.stage==="unknown" && result.issue==="interrupted" &&
      snapshot[0].remoteId===result.remoteId && result.answer==="", "uncertain run was replayed");
    if (ipc) check(frames.length===0, "unexpected progress on restart");
    else check(ktpaneChat().answered===0 && ktpaneChat().updates===0, "unknown became answered");
    return "unknown";
  }
  check(result.stage==="completed", "dsh "+result.stage+" "+result.issue);
  check(result.requests===1 && result.matched && result.answer.includes("Shared note") &&
    result.answer.includes("上海") && !result.answer.includes("App note"),"wrong provider contents");
  check(result.events[0].seq===0 && result.events.some(e=>e.kind==="assistant/message"),"event ledger");
  const after=await read();
  check(after.length===1 && after[0].remoteId===result.remoteId, "journal");
  if (!snapshot.length) {
    if (ipc) {
      await until(()=>frames.at(-1)?.stage==="completed");
      check(frames[0].stage==="starting" && frames.some(r=>r.stage==="accepted") &&
        frames.every((r,i)=>r.revision===i+1),"channel delivery order");
      await invoke("studio_unwatch",{owner:"studio",generation:2});
    } else {
      await until(()=>ktpaneChat().answered===1 && ktpaneChat().updates>=3);
    }
    return "received";
  }
  check(snapshot.length===1 && snapshot[0].remoteId===result.remoteId &&
    snapshot[0].revision===result.revision, "unexpected redelivery");
  if (ipc) check(!frames.length, "stale run emitted events");
  else await until(()=>ktpaneChat().answered===1 && ktpaneChat().updates===0);
  return "restored";
}
try {
  await invoke("ktpane_set_title",{title:"a2-ok-"+await test()});
} catch(error) {
  await invoke("ktpane_set_title",{title:"a2-error-"+String(error).replace(/[\r\n]/g," ").slice(0,120)});
}
