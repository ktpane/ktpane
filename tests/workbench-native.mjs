// Loaded only by the disposable test bundle. Real WKWebView, real command ACL,
// same assets as ktpane build. No mocked invoke or desktop input.
const invoke = window.__TAURI__.core.invoke;
const page = document.querySelector('meta[name=workbench]').content;
const wait = ms => new Promise(done => setTimeout(done, ms));
const check = (test, message) => { if (!test) throw Error(message) };
const rejects = async operation => {
  try { await operation() } catch { return }
  throw Error("Unexpected acceptance");
};
async function relay() {
  await rejects(() => invoke("studio_inbox"));
  const dispatch = async body => JSON.parse(await invoke("feed_relay", {payload:JSON.stringify(body)}));
  const read = () => dispatch({action:"read"});
  const {rows} = await read();
  check([3,4].includes(rows.length), "unexpected seed");
  const prefix = "👩🏽‍💻 你好 ";
  const reply = {action:"reply", actor:"weekend", root:rows[0].id, parent:rows[2].id,
    body:prefix+"@小满", revision:7, operation:"a".repeat(32), mentions:[{id:"mika", start:prefix.length}]};
  await rejects(() => dispatch({...reply, root:rows[1].id}));
  await rejects(() => dispatch({...reply, mentions:[{id:"mika",start:1}]}));
  const ack = await dispatch(reply);
  const duplicate = await dispatch(reply);
  check(ack.received === duplicate.received && ack.revision === 7, "event id or revision");
  await rejects(() => dispatch({...reply, parent:rows[1].id}));
  const output = (await read()).rows;
  const last = output.at(-1);
  check(output.length === 4 && last.id === ack.received && last.author === reply.actor &&
    last.body === reply.body && last.parent === reply.parent && last.mentions[0].id === "mika" &&
    last.mentions[0].start === prefix.length,"event mismatch");
  return rows.length === 3 ? "sent" : "reopened";
}
async function inbox() {
  await rejects(() => invoke("feed_relay",{payload:'{"action":"read"}'}));
  const read = () => invoke("studio_inbox");
  const records = await read();
  const prefix = "🧑🏽‍💻 你好 ";
  const id = "Shared/Notes.kt", text = prefix + "@" + id;
  const request = {messageId:"a".repeat(32), workspace:"Notes", session:"notes", revision:7,
    model:"deepseek-pro", permission:"view", text, selection:[prefix.length,text.length],
    references:[{source:"file",id,start:prefix.length,text:"@"+id}]};
  const send = (mode, value = request) => invoke("studio_submit", {request:value, mode});
  await rejects(() => send("normal",{...request,session:"unknown"}));
  if (!records.length) {
    await rejects(() => send("refuse"));
    check(!(await read()).length, "refusal wrote a record");
    const pending = send("delay");
    for(let i=0;i<30 && !(await read()).length;i++) await wait(45);
    check((await read()).length === 1,"commit missing during delay");
    const ack = await pending;
    check(!ack.duplicate && ack.sequence === 1,"receipt");
  }
  check((await send("normal")).duplicate,"duplicate");
  await rejects(() => send("normal",{...request,revision:8}));
  const output = await read();
  check(output.length === 1 && output[0].files[0].id === id &&
    output[0].files[0].content.includes("package shared"), "wrong file");
  for (const key of Object.keys(request))
    check(JSON.stringify(output[0].request[key]) === JSON.stringify(request[key]),"incorrect " + key);
  return records.length ? "reopened" : "sent";
}
try {
  for (let i=0;i<300 && !window.ktpaneReady;i++) await wait(100);
  check(window.ktpaneReady && document.querySelector("compose-component"), "Wasm not mounted");
  // The unmodified workbench must itself have read the host and mounted
  // a measured detail/list. JS being able to invoke the command is insufficient.
  const measured = () => page === "feed"
    ? window.ktpaneFeed?.()?.selected === -1000000 && window.ktpaneFeed().detail != null
    : window.ktpaneChat?.()?.viewport > 0 && window.ktpaneChat().steps > 0;
  for (let i=0;i<180 && !measured();i++) await wait(80);
  check(measured(), "missing workbench measurements in " + page);
  const result = await (page === "feed" ? relay() : inbox());
  await invoke("ktpane_set_title", {title:"a2-ok-" + result});
} catch (failure) {
  await invoke("ktpane_set_title",{title:"a2-error-" + String(failure).replace(/[\r\n]/g," ").slice(0,128)});
}
