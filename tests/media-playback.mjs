// Independent production-runtime test. A real loopback HTTPS endpoint, actual
// MP4/WebM tracks and Chrome's native media clock. No application build needed.
import assert from "node:assert/strict";
import {execFileSync} from "node:child_process";
import {createHash, X509Certificate} from "node:crypto";
import {mkdirSync, mkdtempSync, readFileSync, rmSync} from "node:fs";
import {createServer as http} from "node:http";
import {createServer as https} from "node:https";
import {createRequire} from "node:module";
import {join} from "node:path";
import {fileURLToPath} from "node:url";

const {chromium} = createRequire(import.meta.url)("playwright");
const root = fileURLToPath(new URL("../", import.meta.url));
const assets = join(root, "templates/showcase/web-static/media");
const clip = readFileSync(join(assets,"clock.mp4"));
const runtime = readFileSync(join(root,"runtime/web/media.mjs"));
const servers = [], requests = [], closed = new Set(), errors = [];
const hits = path => requests.filter(item => item.path === path).length;
let browser;
async function start(server) {
  servers.push(server);
  await new Promise((ok,fail) => server.once("error",fail).listen(0,"127.0.0.1",ok));
  return "127.0.0.1:" + server.address().port;
}

mkdirSync(join(root,"target/jvideo"), {recursive:true});
const tmp = mkdtempSync(join(root,"target/jvideo/runtime-"));
try {
  const key = join(tmp,"key.pem");
  const cert = execFileSync("openssl", ["req","-new","-newkey","rsa:2048","-nodes","-x509",
    "-days","1","-subj","/CN=127.0.0.1","-keyout",key], {stdio:["ignore","pipe","ignore"]});
  const pin = createHash("sha256").update(new X509Certificate(cert).publicKey
    .export({type:"spki",format:"der"})).digest("base64");
  const path = join(tmp,"vertical.webm");
  execFileSync("ffmpeg",["-v","error","-i",join(assets,"clock.mp4"),"-t","1","-vf","scale=90:160",
    "-an","-c:v","libvpx","-threads","1",path]);
  const webm = readFileSync(path);
  const remote = "https://" + await start(https({cert,key:readFileSync(key)}, (req,res) => {
    requests.push({path:req.url,headers:req.headers});
    res.setHeader("Cache-Control","no-store");
    res.setHeader("Content-Type","video/mp4");
    if (req.url !== "/cors") res.setHeader("Access-Control-Allow-Origin","*");
    switch (req.url) {
      case "/webm": return res.writeHead(200,{"Content-Type":"video/webm"}).end(webm);
      case "/redirect": return res.writeHead(302,{Location:"/never"}).end();
      case "/mime": return res.writeHead(200,{"Content-Type":"video/quicktime"}).end(clip);
      case "/generic": return res.writeHead(200,{"Content-Type":"application/octet-stream"}).end(clip);
      case "/empty": return res.end();
      case "/broken": return res.end("not a movie");
      case "/size": return res.writeHead(200,{"Content-Length":64*1024*1024+1}).end(clip);
      case "/stream": {
        const chunk = Buffer.alloc(1024*1024);
        for (let i=0;i<64;i++) res.write(chunk);
        return res.end("x");
      }
      case "/timeout":
      case "/cancel":
        res.once("close", () => closed.add(req.url));
        return res.flushHeaders();
    }
    res.end(clip);
  }));
  const site = "http://" + await start(http((req,res) => {
    if (req.url === "/media.mjs") return res.writeHead(200,{"Content-Type":"text/javascript"}).end(runtime);
    if (req.url === "/preview.mjs") return res.writeHead(200,{"Content-Type":"text/javascript"})
      .end(readFileSync(new URL("./media-preview.mjs",import.meta.url)));
    if (req.url === "/media/clock.mp4") return res.writeHead(200,{"Content-Type":"video/mp4"}).end(clip);
    if (/^\/media\/[01]\.jpg$/.test(req.url)) return res.writeHead(200,{"Content-Type":"image/jpeg"})
      .end(readFileSync(join(assets,req.url.slice(7))));
    const connect = req.url === "/strict" ? "" : " " + remote;
    res.writeHead(200,{"Content-Type":"text/html","Set-Cookie":"private=1; Path=/",
      "Content-Security-Policy":"default-src 'none'; script-src 'self'; img-src blob: data:; media-src blob:; connect-src 'self' blob:" + connect});
    res.end("<!doctype html><title>Video playback</title>");
  }));
  browser = await chromium.launch({channel:"chrome", args:["--ignore-certificate-errors-spki-list="+pin]});
  const page = await browser.newPage();
  page.on("pageerror", error => errors.push(error.message));
  await page.exposeFunction("serverHits",hits);
  await page.goto(site);
  const legacy = await page.evaluate(async () => {
    window.ktpaneMedia = () => import("/media.mjs");
    return (await import("/preview.mjs")).exercise();
  });
  console.log("Legacy MP4 frame counters",legacy.counters,"seeks",legacy.sought,"retired",legacy.retired);
  const report = await page.evaluate(async origin => {
    const api = await window.ktpaneMedia();
    const check = (value,label) => { if (!value) throw Error(label); };
    const delay = ms => new Promise(done => setTimeout(done,ms));
    async function until(fn,label,timeout=5000) {
      const end = performance.now() + timeout;
      while (performance.now()<end) { if (await fn()) return; await delay(20); }
      throw Error(label);
    }
    const make = URL.createObjectURL.bind(URL), revoke = URL.revokeObjectURL.bind(URL);
    const blobs = new Set();
    URL.createObjectURL = file => { const id=make(file); blobs.add(id); return id; };
    URL.revokeObjectURL = id => { blobs.delete(id); revoke(id); };
    const originalFetch = window.fetch.bind(window), originalPlay = HTMLMediaElement.prototype.play;
    const requests = [], players = [], starts = [];
    window.fetch = (url, options) => { requests.push(url); return originalFetch(url,options); };
    function mount(name, url = origin+"/"+name, grants=[origin]) {
      const p = {name,frames:0,errors:[],running:false,events:0};
      p.handle = api.openVideo(url, frame => {
        check(frame.startsWith("/9j/"),"missing JPEG frame");
        p.frames++;
      }, (time,duration,running,muted,rate) => {
        if (running && !p.running) starts.push(name);
        Object.assign(p,{time,duration,running,muted,rate});
        p.events++;
      }, error => p.errors.push(error), grants);
      p.show = (auto=false,loop=false) => p.handle.update(true,true,auto,loop);
      p.hide = () => p.handle.update(false,false,true,false);
      players.push(p);
      return p;
    }
    const a = mount("a"), b = mount("b"), c = mount("c");
    a.hide();
    b.show(true);
    b.hide();
    await delay(280);
    check(requests.length === 0,"hidden control prefetched");
    a.show(); b.show(); c.show();
    await until(() => [a,b,c].every(p => p.frames),"three first frames");
    for (const p of [a,b,c]) check(!p.running && p.muted && p.handle.naturalWidth === 480 &&
      p.handle.naturalHeight === 270 && p.duration === 6, "initial state "+p.name);
    const webm = mount("webm");
    webm.show();
    await until(() => webm.frames,"WebM decode");
    check(webm.handle.naturalWidth === 90 && webm.handle.naturalHeight === 160,"vertical dimensions");
    webm.handle.dispose();

    a.handle.play();
    await until(() => a.running && a.time>.15,"manual A");
    b.handle.play();
    await until(() => b.running && b.time>.1 && !a.running,"manual B takeover");
    const position = a.time;
    await delay(200);
    check(a.time===position && a.frames>1,"lost paused position");
    a.handle.play();
    await until(() => !b.running && a.time>position+.1,"resume A");
    b.show(true);
    await delay(280);
    check(a.running && !b.running,"automatic playback stole focus");
    b.handle.update(false,true,true,false);
    a.handle.pause();
    await delay(260);
    check(!b.running,"stale queued candidate");
    b.show(true);
    await delay(60);
    b.hide();
    await delay(260);
    check(!b.running,"quick scroll played B");
    const started = performance.now();
    b.show(true);
    await until(() => b.running,"B autoplay");
    const autoMs = Math.round(performance.now()-started);
    check(autoMs>=190,"autoplay before dwell");
    b.handle.update(false,true,true,false);
    await until(() => !b.running,"leaving full visibility did not pause");
    const partialAt = b.time;
    b.handle.play();
    await until(() => b.running,"manual play while partially visible");
    b.handle.update(false,true,true,false);
    b.handle.update(false,true,false,true);
    await until(() => b.running && b.time>partialAt+.1,"repeated partial measurement stopped playback");
    b.show(false);
    b.handle.update(false,true,false,false);
    await until(() => !b.running,"manual full-to-partial transition");
    b.handle.play();
    await until(() => b.running,"manual restart");
    b.hide();
    await until(() => !b.running,"offscreen pause");

    a.handle.play();
    await until(() => a.running,"owner A");
    b.show(true);
    await delay(240);
    c.show(true);
    await delay(240);
    check(a.running && !b.running && !c.running,"queue preempted A");
    a.handle.pause();
    await until(() => c.running,"latest eligible candidate C");
    c.handle.pause();
    c.show(true,true);
    await delay(300);
    check(!b.running && !c.running,"manual pause lost on loop change");
    c.show(false);
    b.show(false);
    a.show(false,true);
    a.handle.seek(5.56);
    await until(() => a.time>5.5,"seek near end");
    a.handle.play();
    b.show(true);
    await until(() => a.running && a.time<1,"loop did not wrap");
    check(!b.running,"loop released owner");
    a.show(false,false);
    a.handle.seek(5.84);
    await until(() => b.running && !a.running && a.time>5.95,"nonloop handoff");
    b.handle.pause();

    const denied = () => new DOMException("blocked","NotAllowedError");
    let attempts = 0;
    HTMLMediaElement.prototype.play = () => { attempts++; return Promise.reject(denied()); };
    c.show(true);
    await until(() => attempts===1,"missing auto request");
    check(!c.running && !c.errors.length,"autoplay rejection is not fatal");
    HTMLMediaElement.prototype.play = originalPlay;
    c.handle.play();
    await until(() => c.running,"manual retry");
    c.handle.pause();

    // Hold a play Promise across a takeover and another across a same-player retry.
    for (const replacement of [b,c]) {
      let reject;
      HTMLMediaElement.prototype.play = () => new Promise((_,fail) => { reject=fail; });
      c.handle.play();
      await until(() => reject,"pending play");
      a.show(true);
      await delay(250);
      check(!a.running,"pending owner not protected");
      a.hide();
      if (replacement===c) c.handle.pause();
      HTMLMediaElement.prototype.play = originalPlay;
      replacement.handle.play();
      await until(() => replacement.running,"replacement play");
      reject(denied());
      await delay(130);
      check(replacement.running && !c.errors.length,"late promise affected replacement");
      replacement.handle.pause();
    }
    a.show();
    b.show(false);
    c.show(false);
    a.handle.play();
    await until(() => a.running,"A before background");
    b.show(true);
    await delay(270);
    // Inject visibility transitions. The real HTMLMediaElements keep their native clocks.
    Object.defineProperty(document,"hidden",{configurable:true,value:true});
    document.dispatchEvent(new Event("visibilitychange"));
    const hidden = mount("never");
    hidden.show(true);
    await delay(260);
    check(!a.running && !b.running && !hidden.frames,"background playback or request");
    hidden.handle.dispose();
    b.show(false);
    delete document.hidden;
    document.dispatchEvent(new Event("visibilitychange"));
    for (const p of [a,b,c]) {
      check(!p.errors.length,p.name+": "+p.errors);
      p.handle.dispose();
    }
    check(blobs.size===0,"disposed playback retained object URL");

    // Cancel a still-streaming real request and invalidate a late completion
    // even if the transport ignores AbortSignal.
    const timeout = mount("timeout");
    timeout.show();
    await until(() => serverHits("/timeout"),"timeout fixture");
    const cancelled = mount("cancel");
    cancelled.show();
    await until(() => serverHits("/cancel"),"cancel fixture");
    cancelled.hide();
    cancelled.handle.dispose();
    for (const succeed of [true,false]) {
      const fetch = window.fetch;
      let deliver;
      window.fetch = () => new Promise((ok,fail) => {
        deliver = () => succeed ? ok(new Response(new Blob(["late"],{type:"video/mp4"}))) : fail(Error("late"));
      });
      const old = mount("late");
      old.show(true);
      await until(() => deliver,"pending fetch");
      const before = old.events; // The initial muted volumechange can precede disposal.
      old.handle.dispose();
      window.fetch = fetch;
      deliver();
      await delay(100);
      check(!old.frames && old.events===before && !old.errors.length && !blobs.size,"late callback");
    }
    const file = await (await originalFetch("/media/clock.mp4")).blob();
    const ticket = api.lease(new File([file],"clip.mp4",{type:"video/mp4"}));
    const one = mount("one",ticket.url), two = mount("two",ticket.url);
    one.show(); two.show();
    await until(() => one.frames && two.frames,"shared ticket first frames");
    one.handle.play();
    await until(() => one.running,"ticket play");
    two.show(true);
    await delay(250);
    const events = [one.events,two.events];
    api.release(ticket.id);
    two.handle.play();
    await delay(250);
    check(!blobs.size && one.events===events[0] && two.events===events[1] && !two.running,"ticket revocation");

    const blocked = [
      [origin+"/never",[]], [origin+"/never",["*"]], [origin+"/never",[origin+"/"]],
      [origin.replace("https:","http:")+"/never",[origin]], [origin.replace("//","//user@")+"/never",[origin]],
      [ticket.url,[]], ["data:video/mp4;base64,Zm9v",[]]
    ];
    const count = requests.length;
    for (const [url,origins] of blocked) {
      const p = mount("denied",url,origins);
      p.show();
      await until(() => p.errors.length,"origin was accepted");
      p.handle.dispose();
    }
    check(requests.length===count,"forbidden URL reached fetch");
    const faults = ["mime","generic","size","stream","empty","redirect","cors","broken"];
    for (const name of faults) {
      const p = mount(name);
      p.show();
      await until(() => p.errors.length,"missing failure: "+name);
      check(p.errors.length===1 && !p.frames && !p.running,"bad data accepted: "+name);
      if (name==="size" || name==="stream") check(p.errors[0]==="文件过大","size check");
      if (name==="mime" || name==="generic") check(p.errors[0]==="文件类型错误","MIME check");
      p.handle.dispose();
    }
    await until(() => timeout.errors.length,"timeout not reported",17000);
    check(timeout.errors[0]==="视频读取超时","timeout reason");
    for (const p of players) p.handle.dispose();
    check(!blobs.size && !document.querySelector("video"),"active video residue");
    return {starts,autoMs,position,faults,blocked:blocked.length,activeUrls:blobs.size};
  },remote);
  await page.goto(site+"/strict");
  await page.evaluate(async origin => {
    const api = await import("/media.mjs");
    const error = await new Promise(resolve => {
      const control = api.openVideo(origin+"/never",() => resolve(false),()=>{},() => resolve(true),[origin]);
      control.update(true,true,false,false);
    });
    if (!error) throw Error("CSP bypass");
  },remote);
  assert.deepEqual(errors,[]);
  assert.equal(hits("/never"),0);
  for (const path of ["/a","/b","/c","/webm","/cancel","/timeout"]) assert.equal(hits(path),1,path);
  assert(closed.has("/cancel") && closed.has("/timeout"));
  for (const {headers} of requests) assert(!headers.cookie && !headers.referer && !headers.authorization);
  console.log(browser.version(), JSON.stringify({...report,https:requests.length}));
} finally {
  await browser?.close();
  for (const server of servers) { server.closeAllConnections(); server.close(); }
  rmSync(tmp,{recursive:true,force:true});
}
