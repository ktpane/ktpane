// Dual-launch WKWebView test. Observe original media elements and callbacks
// without driving their clocks or replacing network/IPC responses.
import {invoke, dispatch, key, wait, check, until, phase, evidence, feed, tree, controls, reload, hit, observeNetwork, relay} from "./fieldnotes-native.mjs";

const base = "https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4";
const clips = {A:base, B:base+"?id=2", C:base+"?id=3"};
const body = id => "V" + ({A:1,B:2,C:3})[id] + " · 花朵\n" + clips[id];
const {requests, violations} = observeNetwork(new Set(Object.values(clips)));
const {publish, finish} = relay(body, violations);
const autoKey = key.replace("mediaAutoLoadPolicy", "autoplay");
const loopKey = key.replace("mediaAutoLoadPolicy", "videoLoop");
const preferences = () => [key, autoKey, loopKey].map(k => localStorage.getItem(k));
const bar = "显示 1 项媒体内容";
const players = [], elements = [];
const make = document.createElement.bind(document);
document.createElement = (tag, ...args) => {
  const el = make(tag, ...args);
  if (tag === "video") elements.push(el);
  return el;
};
const media = window.ktpaneMedia;
window.ktpaneMedia = async () => {
  const runtime = await media();
  return {...runtime, openVideo(url, frame, status, failure, origins) {
    const p = {id:Object.keys(clips).find(id => clips[id] === url), frames:0,
      distinct:new Set(), times:[], max:0, wrapped:false, plays:0};
    players.push(p);
    const control = runtime.openVideo(url, jpeg => {
      frame(jpeg);
      p.frames++;
      if (p.distinct.size < 4 && jpeg.startsWith("/9j/")) p.distinct.add(jpeg);
    }, (time,duration,running,muted,rate) => {
      status(time,duration,running,muted,rate);
      if (running && p.max>4.5 && time<.5) p.wrapped = true;
      p.max = Math.max(p.max,time);
      if (running && p.times.length < 4 && time>(p.times.at(-1) ?? -.1)+.06) p.times.push(time);
    }, error => { p.error = error; failure(error); }, origins);
    p.node = elements.at(-1);
    p.node.addEventListener("playing", () => p.plays++);
    const update = control.update;
    control.update = (full, intersects, auto, loop) => {
      Object.assign(p,{full,intersects,auto,loop});
      update(full,intersects,auto,loop);
    };
    return control;
  }};
};
const advancing = p => p.plays && !p.node.paused && p.node.currentTime>.2 && p.distinct.size>=3 && p.times.length>=3;
const detail = p => ({id:p.id, dimensions:[p.node.videoWidth,p.node.videoHeight],
  duration:p.node.duration, frames:p.frames, distinct:p.distinct.size, times:p.times, plays:p.plays});
const playing = () => elements.filter(el => !el.paused && !el.ended);
const valid = r => r.status === 200 && r.type === "cors";

async function initial() {
  check(preferences().every(value => value == null), "not a fresh profile");
  await publish("A",4);
  await publish("C",5);
  await publish("B",6);
  await until(() => feed().unread === 3,"missing live posts");
  reload("automatic");
}

async function automatic() {
  await until(() => players.some(advancing), "default autoplay clock", 20000);
  const active = players.find(advancing);
  check(active.full && active.auto && active.node.muted && !active.node.loop, "default settings");
  check(playing().length === 1 && requests.some(r => r.url === clips[active.id] && valid(r)), "default stream");
  evidence.automatic = detail(active);
  evidence.mounted = players.length;
  await hit("工作台设置");
  await hit("始终","menu");
  await hit("从不");
  await hit("视频自动播放","switch");
  await hit("视频循环播放","switch");
  await hit("完成");
  await until(() => preferences().join() === "never,false,true" && controls(bar).length === 3,
    "settings did not persist or clips did not close");
  await until(() => elements.every(v => v.paused && !v.hasAttribute("src")), "players not released");
  evidence.preferences = preferences();
  return finish("sent");
}

async function verifyHidden() {
  check(preferences().join() === "never,false,true","lost preferences");
  await until(() => controls(bar).length === 3,"missing collapsed events");
  await wait(800);
  check(!violations.length && !players.length && !requests.length && !elements.length,"hidden video opened");
  return {bars:controls(bar).length,fetches:requests.length,decoders:elements.length};
}

async function scrollClip(p) {
  const image = controls("flower.mp4","img")[0];
  if (image && p.full) {
    const rect = image.getBoundingClientRect();
    const clientX = rect.left + rect.width/2, clientY = rect.top + rect.height/2;
    const target = image.getRootNode().elementFromPoint(clientX,clientY);
    const wheel = deltaY => target.dispatchEvent(new WheelEvent("wheel",
      {bubbles:true,composed:true,cancelable:true,view:window,clientX,clientY,deltaY}));
    wheel(rect.top);
    await wait(800);
    if (!p.full) {
      check(p.node.paused, "lost full visibility without pausing");
      const at = p.node.currentTime;
      const partiallyVisible = p.intersects;
      wheel(-rect.top*2);
      await until(() => p.full, "failed to scroll back to the same clip");
      await wait(500);
      check(p.node.paused && Math.abs(p.node.currentTime-at)<.02, "resumed while autoplay disabled");
      return {partiallyVisible, pausedAt:at, retained:p.node.currentTime};
    }
  }
  // Some WebKit builds ignore untrusted wheel input. Keep that distinction in
  // the evidence, and still exercise a measured pause target on those builds.
  if (image) await hit("flower.mp4","img");
  else await hit("暂停");
  await until(() => p.node.paused,"manual pause");
  return {wheelUnverified:true};
}

async function reopen() {
  evidence.restart = await verifyHidden();
  await hit(bar);
  await until(() => players[0]?.frames>0, "manual reveal first frame", 20000);
  await wait(850);
  const p = players[0];
  check(players.length === 1 && elements.length === 1 && p.id === "B" && controls(bar).length === 2,
    "neighbor exposed");
  check(requests.length === 1 && requests[0].url === clips.B && valid(requests[0]), "neighbor network");
  check(p.node.loop && !p.auto && !p.plays && p.node.paused && p.node.currentTime<.05, "autoplay disabled");
  await hit("播放");
  await until(() => advancing(p), "manual playback");
  await until(() => p.wrapped && !p.node.paused,"no native loop",8500);
  evidence.revealed = {...detail(p), max:p.max, loop:p.wrapped, fetches:requests.length};
  evidence.scroll = await scrollClip(p);
  const paused = p.node.currentTime;
  await wait(300);
  check(Math.abs(p.node.currentTime-paused)<.02 && requests.length === 1, "pause drift or prefetch");
  evidence.paused = paused;
  reload("reset");
}

async function run() {
  await until(() => window.ktpaneReady && tree() && feed()?.online === 4 && feed().relay, "mount", 25000);
  const {rows} = await dispatch({action:"read"});
  check(rows.length === feed().relayCount,"relay projection");
  if (!phase && rows.length===3) return initial();
  check(rows.length===6 && !feed().unread,"reopened rows");
  if (phase==="automatic") return automatic();
  if (!phase) return reopen();
  check(phase==="reset","invalid phase");
  evidence.reload = await verifyHidden();
  for (const pref of [key,autoKey,loopKey]) localStorage.removeItem(pref);
  return finish("reopened");
}

run().catch(error => invoke("ktpane_set_title", {title:"a2-error-"+JSON.stringify({
  phase, error:String(error), prefs:preferences(), requests:requests.map(r => [r.status,r.type]), violations,
  bars:tree() && controls(bar).length, players:players.map(p => ({...detail(p), full:p.full, auto:p.auto,
    error:p.error, loop:p.loop, paused:p.node.paused, state:p.node.readyState})),
})}));
