import {invoke, dispatch, key, wait, check, until, phase, evidence, feed, tree, controls, reload, hit, observeNetwork, relay} from "./fieldnotes-native.mjs";

const base = "https://raw.githubusercontent.com/CodyTseng/jumble/55c7d26753fc2b0e5940cc462358016179b557e1/";
const avatars = "src/screenshots/avatars/";
const samples = {
  A:["Baseline A · 默认为始终", "public/pwa-512x512.png", "resources/og-image.png"],
  B:["Test B · 双图正文", avatars+"ren.png", avatars+"aya.png"],
  C:["Control C · 邻帖", avatars+"theo.png", avatars+"nia.png"],
};
const files = id => samples[id].slice(1).map(file => base+file);
const body = id => [samples[id][0], ...files(id)].join("\n");
const allowed = new Set(Object.keys(samples).flatMap(files));
const {requests, violations} = observeNetwork(allowed);
const {publish, finish} = relay(body, violations);
const leases = [];
const media = window.ktpaneMedia;
window.ktpaneMedia = async () => {
  const runtime = await media();
  return {...runtime, acquire(...args) {
    const lease = runtime.acquire(...args);
    if (allowed.has(args[0])) {
      const record = {url:args[0], pixels:args[1]};
      leases.push(record);
      lease.ready.then(png => {
        if (png.startsWith("iVBOR") && lease.naturalWidth > 0 && lease.naturalHeight > 0)
          record.size = [lease.naturalWidth,lease.naturalHeight];
      }, error => record.error = error.name);
    }
    return lease;
  }};
};

const bars = () => controls("显示 2 项媒体内容");

async function folded(count) {
  check(localStorage.getItem(key) === "never", "lost never preference");
  await until(() => bars().length === count, "missing reveal controls");
  await wait(850);
  check(!violations.length && !leases.length && !requests.length, "folded accessed images");
  return count;
}

async function deny(url, pixels) {
  const before = requests.length;
  const denied = (await media()).acquire(url, pixels);
  const reason = await denied.ready.then(() => "", e => e.message).finally(() => denied.dispose());
  check(reason === "未授权的图片来源" && requests.length === before, "origin bypass");
}

async function loaded(ids) {
  const expected = [...ids].flatMap(files);
  const size = url => leases.find(item => item.url === url && item.size)?.size;
  await until(() => expected.every(size), ids + " missing decoded PNG", 18000);
  await wait(600);
  check(requests.length === expected.length && !violations.length && expected.every(url =>
    requests.some(r => r.url === url && r.status === 200 && r.type === "cors")), "unexpected CORS fetches");
  check(leases.every(item => expected.includes(item.url)), "neighbor access");
  // Denied consumer must not read the warm cache, even for the same URL.
  await deny(expected[0], leases.find(item => item.size && item.url === expected[0]).pixels);
  return {sizes:expected.map(size), cors200:requests.length, deniedWarm:true};
}

async function choose(never) {
  await hit("工作台设置");
  await hit(never ? "始终" : "从不", "menu");
  await hit(never ? "从不" : "始终");
  await until(() => localStorage.getItem(key) === (never ? "never" : "always"), "policy not saved", 2800);
  await hit("完成");
  await wait(450);
}

async function run() {
  await until(() => window.ktpaneReady && tree() && feed()?.online === 4 && feed().relay, "mount", 20000);
  const {rows} = await dispatch({action:"read"});
  check(rows.length === feed().relayCount, "relay projection");
  if (!phase && rows.length === 3) {
    check(localStorage.getItem(key) === null, "dirty profile");
    await deny(files("B")[0], 350);
    evidence.deniedCold = true;
    await publish("A",4);
    await until(() => feed().unread === 1, "A not received live");
    return reload("default");
  }
  if (phase === "default") {
    check(rows.length === 4 && localStorage.getItem(key) === null, "default changed");
    evidence.defaultA = await loaded("A");
    await choose(true);
    check(bars().length === 1, "A still open after changing policy");
    evidence.changedInUI = "never";
    return reload("never");
  }
  if (phase === "never") {
    evidence.foldedA = await folded(1);
    await publish("C",5);
    await publish("B",6);
    await until(() => feed().unread === 2, "C/B not received live");
    check(!requests.length && !leases.length, "live post prefetched");
    return finish("sent");
  }
  check(rows.length === 6 && feed().unread === 0, "reopen failed");
  if (!phase) {
    evidence.foldedOnRestart = await folded(3);
    await hit("显示 2 项媒体内容");
    await until(() => bars().length === 2, "B not revealed", 2000);
    evidence.revealedB = await loaded("B");
    check(bars().length === 2 && localStorage.getItem(key) === "never", "per-note disclosure");
    return reload("reset");
  }
  check(phase === "reset", "unexpected phase");
  evidence.foldedOnReload = await folded(3);
  await choose(false);
  evidence.changedInUI = "always";
  evidence.afterAlways = await loaded("BCA");
  check(!bars().length, "hidden after restoring always");
  localStorage.removeItem(key);
  return finish("reopened");
}

run().catch(error => {
  const diag = {phase, error:String(error), requests:requests.map(r => [r.name,r.status,r.type]),
    leases:leases.map(r => r.size ?? r.error), violations, bars:tree() && bars().length};
  return invoke("ktpane_set_title",{title:"a2-error-"+JSON.stringify(diag)});
});
