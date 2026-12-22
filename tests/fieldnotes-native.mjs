// Disposable WKWebView only. Real signed IPC, production runtime, original CSP.
import "./ktpane.mjs";

const invoke = window.__TAURI__.core.invoke;
const dispatch = async body => JSON.parse(await invoke("feed_relay", {payload:JSON.stringify(body)}));
const key = "ktpane.workbench.v1/8/settings/6/device/mediaAutoLoadPolicy";
const wait = ms => new Promise(resolve => setTimeout(resolve, ms));
const check = (value, label) => { if (!value) throw Error(label); };
async function until(test, label, timeout = 9000) {
  const end = performance.now() + timeout;
  while (!test() && performance.now() < end) await wait(70);
  check(test(), label);
}

const phase = sessionStorage.getItem("probe-stage");
const evidence = JSON.parse(sessionStorage.getItem("probe-report") ?? "{}");
const feed = () => window.ktpaneFeed?.();
const tree = () => document.querySelector("compose-component")?.firstElementChild?.shadowRoot;
const controls = (label, role = "button") => [...document.querySelectorAll("compose-component > *")]
  .flatMap(host => [...host.shadowRoot?.querySelectorAll('[role="'+role+'"]') ?? []])
  .filter(el => (el.getAttribute("aria-label") || el.textContent).trim() === label)
  .sort((a,b) => a.getBoundingClientRect().top - b.getBoundingClientRect().top);
function reload(next) {
  sessionStorage.setItem("probe-stage", next);
  sessionStorage.setItem("probe-report", JSON.stringify(evidence));
  location.reload();
}

// Synthetic events against the measured control, not a desktop click.
async function hit(label, role) {
  await until(() => controls(label, role).length, "missing " + label, 3000);
  await wait(280);
  const el = controls(label, role)[0];
  const rect = el.getBoundingClientRect();
  const x = rect.left + rect.width/2, y = rect.top + rect.height/2;
  const target = el.getRootNode().elementFromPoint(x,y);
  check(rect.width > 0 && rect.height > 0 && target, "bounds " + label);
  for (const type of ["pointermove","pointerdown","pointerup"]) {
    target.dispatchEvent(new PointerEvent(type,{bubbles:true, cancelable:true, composed:true,
      pointerId:1, pointerType:"mouse", isPrimary:true, clientX:x, clientY:y,
      button:type === "pointermove" ? -1 : 0, buttons:type === "pointerdown" ? 1 : 0, view:window}));
    await wait(45);
  }
}

function observeNetwork(allowed) {
  const requests = [], violations = [];
  const fetch = window.fetch.bind(window);
  window.fetch = async (input, options) => {
    const url = new URL(input.url ?? input, document.baseURI);
    if (url.protocol !== "https:" && url.protocol !== "http:") return fetch(input, options);
    if (!allowed.has(url.href) || options?.credentials !== "omit" || options?.redirect !== "error" ||
        options?.referrerPolicy !== "no-referrer" || options?.mode !== "cors") {
      violations.push("unexpected external fetch");
      throw Error(violations[0]);
    }
    const record = {url:url.href, name:url.pathname.split("/").pop()};
    requests.push(record);
    const response = await fetch(input, options);
    record.status = response.status;
    record.type = response.type;
    return response;
  };
  return {requests, violations};
}

function relay(body, violations) {
  async function publish(id, total, sensitive = false) {
    const ack = await dispatch({action:"publish", actor:"weekend", targets:4, body:body(id),
      operation:id.repeat(32).toLowerCase(), revision:1, mentions:[], sensitive});
    check(ack.received === ack.delivery.id && ack.delivery.confirmed &&
      ack.delivery.ack.join() === "true,true,true,true", "missing independent ACK");
    check(ack.rows.find(row => row.id === ack.received)?.body === body(id), "signed payload");
    await until(() => feed().relayCount === total, "Compose subscription");
  }
  async function finish(stage) {
    const {rows} = await dispatch({action:"read"});
    check(rows.length === 6 && feed().online === 4 && !violations.length, "reopened relay logs");
    evidence.ids = ["A","C","B"].map(id => {
      const row = rows.find(row => row.body === body(id));
      check(row && row.id === row.root && row.author === "weekend", "wrong event "+id);
      return row.id;
    });
    await invoke("ktpane_set_title", {title:"a2-ok-"+stage+"-"+JSON.stringify(evidence)});
  }
  return {publish, finish};
}

export {invoke, dispatch, key, wait, check, until, phase, evidence, feed, tree, controls, reload, hit, observeNetwork, relay};
