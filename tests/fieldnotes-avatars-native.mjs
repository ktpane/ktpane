// Two independent WKWebView launches, one isolated store. Only the backend
// test producer switches to yu. The workbench UI stays signed in as weekend.
import {invoke, dispatch, key, wait, check, until, feed, tree, controls, hit, observeNetwork} from "./fieldnotes-native.mjs";

const picture = "https://raw.githubusercontent.com/CodyTseng/jumble/55c7d26753fc2b0e5940cc462358016179b557e1/src/screenshots/avatars/ren.png?avatar-read=2";
const about = "本机头像 · 迟雨";
const avatarKey = key.replace("mediaAutoLoadPolicy", "profilePictureAutoLoadPolicy");
const preference = () => localStorage.getItem(avatarKey);
const {requests, violations} = observeNetwork(new Set([picture]));
const leases = [];
const media = window.ktpaneMedia;
window.ktpaneMedia = async () => {
  const runtime = await media();
  return {...runtime, acquire(...args) {
    const lease = runtime.acquire(...args);
    if (args[0] === picture) {
      const item = {policy:preference(), pixels:args[1]};
      leases.push(item);
      lease.ready.then(png => {
        if (png.startsWith("iVBOR") && lease.naturalWidth > 0 && lease.naturalHeight > 0)
          item.size = [lease.naturalWidth, lease.naturalHeight];
      }, error => item.error = error.name);
    }
    return lease;
  }};
};

async function choose(visible) {
  await hit("工作台设置");
  await hit(visible ? "显示" : "隐藏", "radio");
  await until(() => preference() === (visible ? "always" : "never"), "avatar policy not saved");
  await hit("完成");
  await until(() => controls("完成").length === 0, "settings still open");
  await wait(450);
  check(localStorage.getItem(key) === null, "body media preference changed");
}

function checkRows(batch) {
  const state = feed();
  check(batch.rows.length === 3 && batch.rows[0].author === "yu" &&
    batch.rows.every((row, i) => row.ordinal === i && row.root === batch.rows[0].id), "original thread changed");
  check(state.online === 4 && state.relayCount === 3 && state.unread === 0 &&
    state.outbox === 0 && state.orphans === 0, "profile changed note counters");
}

function readProfile(batch) {
  checkRows(batch);
  const p = batch.profiles[0];
  check(batch.profiles.length === 1 && p.actor === "yu" && p.picture === picture && p.about === about &&
    p.id.length === 64 && p.pubkey.length === 64, "signed profile mismatch");
  return p.id;
}

async function hidden() {
  await wait(950);
  check(preference() === "never" && localStorage.getItem(key) === null, "hidden preference lost");
  check(!requests.length && !leases.length && !violations.length, "hidden avatar accessed");
  return {policy:preference(), fetches:requests.length, leases:leases.length};
}

async function finish(stage, profileId, evidence) {
  const snapshot = await dispatch({action:"read"});
  check(readProfile(snapshot) === profileId && !violations.length, "profile replaced or unexpected fetch");
  const report = {ids:snapshot.rows.map(row => row.id), profileId, unread:feed().unread, ...evidence};
  await invoke("ktpane_set_title", {title:"a2-ok-" + stage + "-" + JSON.stringify(report)});
}

async function run() {
  await until(() => window.ktpaneReady && tree() && feed()?.online === 4 && feed().relay, "mount", 20000);
  const snapshot = await dispatch({action:"read"});
  checkRows(snapshot);
  if (!snapshot.profiles.length) {
    check(preference() === null, "expected a fresh store");
    await choose(false);
    await dispatch({action:"switch", actor:"yu"});
    let saved;
    try {
      saved = await dispatch({action:"profile", actor:"yu", picture, about});
    } finally {
      await dispatch({action:"switch", actor:"weekend"});
    }
    const id = readProfile(saved);
    check(saved.received === id, "profile publication not confirmed");
    return finish("sent", id, {hiddenLive:await hidden()});
  }

  const id = readProfile(snapshot);
  const hiddenOnRestart = await hidden();
  await choose(true);
  await until(() => leases.some(item => item.size), "avatar did not decode", 20000);
  await wait(600);
  check(preference() === "always" && leases.every(item => item.policy === "always" && item.pixels > 0),
    "avatar acquired before enabling");
  check(!violations.length && requests.length === 1 && requests[0].url === picture &&
    requests[0].status === 200 && requests[0].type === "cors", "expected one shared CORS response");
  const decoded = leases.find(item => item.size);
  return finish("reopened", id, {hiddenOnRestart, policy:preference(), cors200:requests.length,
    decoded:decoded.size, leases:leases.length});
}

run().catch(error => invoke("ktpane_set_title", {title:"a2-error-" + JSON.stringify({
  error:String(error), policy:preference(), requests:requests.map(r => [r.name,r.status,r.type]),
  leases, violations, online:feed()?.online, rows:feed()?.relayCount, unread:feed()?.unread
})}));
