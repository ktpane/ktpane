// Exercise the shipped runtime with two independent loopback servers. Only
// this test browser trusts the ephemeral TLS fixture. No system trust changes.
import assert from "node:assert/strict";
import {execFileSync} from "node:child_process";
import {createHash, X509Certificate} from "node:crypto";
import {mkdtempSync, readFileSync, rmSync} from "node:fs";
import {createServer as http} from "node:http";
import {createServer as https} from "node:https";
import {createRequire} from "node:module";
import {join} from "node:path";
import {tmpdir} from "node:os";
import {setTimeout as wait} from "node:timers/promises";

const {chromium} = createRequire(import.meta.url)("playwright");
const runtime = readFileSync(new URL("../runtime/web/media.mjs", import.meta.url));
const jpeg = readFileSync(new URL("../templates/showcase/web-static/media/0.jpg", import.meta.url));
const servers = [];
const requests = [];
const closed = new Set();
const hits = path => requests.filter(r => r.url === path).length;
const root = mkdtempSync(join(tmpdir(), "ktpane-https-"));
let browser;

async function start(server) {
  servers.push(server);
  await new Promise((ok, fail) => server.once("error", fail).listen(0, "127.0.0.1", ok));
  return "127.0.0.1:" + server.address().port;
}
async function until(test, label) {
  for (let i = 0; i < 200; i++) {
    if (test()) return;
    await wait(25);
  }
  throw Error("Missing " + label);
}

try {
  const keyPath = join(root, "key.pem");
  const cert = execFileSync("openssl", ["req", "-new", "-newkey", "rsa:2048", "-nodes",
    "-x509", "-days", "1", "-subj", "/CN=127.0.0.1", "-keyout", keyPath],
    {stdio:["ignore", "pipe", "ignore"]});
  const spki = new X509Certificate(cert).publicKey.export({type:"spki", format:"der"});
  const pin = createHash("sha256").update(spki).digest("base64");
  const media = "https://" + await start(https({key:readFileSync(keyPath), cert}, (req, res) => {
    requests.push({url:req.url, headers:req.headers});
    res.setHeader("Cache-Control", "no-store");
    if (req.url !== "/cors") res.setHeader("Access-Control-Allow-Origin", "*");
    res.setHeader("Content-Type", "image/jpeg");
    switch (req.url) {
      case "/redirect": return res.writeHead(302, {location:"/redirect-target"}).end();
      case "/mime": return res.writeHead(200, {"Content-Type":"text/html"}).end(jpeg);
      case "/generic": return res.writeHead(200, {"Content-Type":"application/octet-stream"}).end(jpeg);
      case "/size": return res.writeHead(200, {"Content-Length":13*1024*1024}).end();
      case "/stream":
        res.flushHeaders();
        return res.end(Buffer.alloc(12*1024*1024 + 1));
      case "/empty": return res.end();
      case "/cancel":
      case "/timeout":
        res.once("close", () => closed.add(req.url));
        return res.flushHeaders();
      case "/share": return setTimeout(() => res.end(jpeg), 130);
      case "/corrupt":
        if (hits(req.url) === 1) return res.end("invalid");
    }
    res.end(jpeg);
  }));
  const site = "http://" + await start(http((req, res) => {
    if (req.url === "/media.mjs") return res.writeHead(200, {"Content-Type":"text/javascript"}).end(runtime);
    if (req.url === "/local.jpg") return res.writeHead(200, {"Content-Type":"image/jpeg"}).end(jpeg);
    const origins = req.url === "/strict" ? "" : " " + media;
    res.writeHead(200, {"Content-Type":"text/html", "Set-Cookie":"private=1; Path=/",
      "Content-Security-Policy":"default-src 'none'; script-src 'self'; img-src blob:; connect-src 'self' blob:" + origins});
    res.end("<!doctype html><title>Image access</title>");
  }));
  browser = await chromium.launch({args:["--ignore-certificate-errors-spki-list=" + pin]});
  const page = await browser.newPage();
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));
  await page.goto(site);
  const result = await page.evaluate(async origin => {
    const {acquire, lease, release} = await import("/media.mjs");
    const attempts = [];
    const fetch = window.fetch.bind(window);
    window.fetch = (url, options) => { attempts.push(url); return fetch(url, options); };
    const read = async (...args) => {
      const ref = acquire(...args);
      try { return await ref.ready; } finally { ref.dispose(); }
    };
    const denied = async (...args) => {
      try { await read(...args); } catch (e) { return e.message; }
      throw Error("Unexpectedly accepted " + args[0]);
    };
    const url = origin + "/share";
    const allowed = [origin];
    const cases = [
      [url, 200], [url, 200, []], [url, 200, ["*"]], [url, 200, [origin + "/"]],
      [url, 200, [origin + "1"]], [url.replace("https:", "http:"), 200, allowed],
      [url.replace("//", "//test@"), 200, allowed], [url, 0, allowed],
      ["https://*.invalid/picture.jpg", 200, ["https://*.invalid"]]
    ];
    for (const args of cases) await denied(...args);
    if (attempts.length) throw Error("Blocked origin reached fetch");

    const small = acquire(url, 200, allowed);
    const clone = acquire(url, 200, allowed);
    const large = acquire(url, 450, allowed);
    if (small.ready !== clone.ready) throw Error("Not sharing equal-size raster");
    small.dispose();
    small.dispose();
    await denied(url, 200); // in flight
    const [a,b] = await Promise.all([clone.ready, large.ready]);
    const dimensions = [clone.naturalWidth, clone.naturalHeight];
    clone.dispose();
    large.dispose();
    if (a === b) throw Error("Two requested sizes produced the same pixels");
    await denied(url, 200); // warm raster
    await denied(url, 700); // warm compressed bytes
    if (await read(url, 200, allowed) !== a) throw Error("Wrong cached image");
    await read(url, 700, allowed);
    if (attempts.length !== 1) throw Error("Unexpected download count " + attempts.length);

    const reasons = {};
    for (const kind of ["cors","redirect","mime","generic","size","stream","empty","corrupt"]) {
      reasons[kind] = await denied(origin + "/" + kind, 200, allowed);
    }
    if (await read(origin + "/corrupt", 200, allowed) !== a) throw Error("Retry lost original");
    const ticket = lease(new File([await (await fetch("/local.jpg")).blob()], "test.jpg", {type:"image/jpeg"}));
    if (await read(ticket.url, 200) !== a || await read("/local.jpg", 200) !== a) throw Error("Local regression");
    release(ticket.id);
    await denied(ticket.url, 200, allowed);
    return {denials:cases.length + 3, dimensions, reasons};
  }, media);
  assert.deepEqual(result.dimensions, [820, 480]);
  assert.equal(result.denials, 12);
  assert.equal(hits("/share"), 1);
  assert.equal(hits("/corrupt"), 2);
  assert.equal(hits("/redirect-target"), 0);
  for (const path of ["cors","redirect","mime","generic","size","stream","empty"]) assert.equal(hits("/" + path), 1);
  for (const name of ["mime","generic"]) assert.match(result.reasons[name], /类型/);
  for (const name of ["size","stream"]) assert.match(result.reasons[name], /过大/);
  assert.match(result.reasons.empty, /为空/);

  await page.evaluate(async origin => {
    const {acquire} = await import("/media.mjs");
    const ref = acquire(origin + "/cancel", 150, [origin]);
    window.cancelled = ref.ready.then(() => false, () => true);
    window.cancel = ref.dispose;
  }, media);
  await until(() => hits("/cancel"), "in-flight request");
  assert.ok(await page.evaluate(() => { window.cancel(); return window.cancelled; }));
  await until(() => closed.has("/cancel"), "last consumer cancellation");
  const timedOut = await page.evaluate(async origin => {
    const {acquire} = await import("/media.mjs");
    const ref = acquire(origin + "/timeout", 150, [origin]);
    try { await ref.ready; return false; }
    catch (error) { return ["TimeoutError","AbortError"].includes(error.name); }
    finally { ref.dispose(); }
  }, media);
  assert.ok(timedOut);
  await until(() => closed.has("/timeout"), "timeout cancellation");
  assert.equal(requests.filter(r => r.headers.cookie || r.headers.authorization || r.headers.referer).length, 0);
  await page.goto(site + "/strict");
  assert.ok(await page.evaluate(async origin => {
    const {acquire} = await import("/media.mjs");
    const blocked = acquire(origin + "/blocked-by-csp", 150, [origin]);
    try { await blocked.ready; return false; }
    catch { return true; }
    finally { blocked.dispose(); }
  }, media));
  assert.equal(hits("/blocked-by-csp"), 0);
  assert.deepEqual(errors, []);
  console.log(JSON.stringify({denials:result.denials, dimensions:result.dimensions, widths:3, sharedGET:hits("/share"),
    failures:Object.keys(result.reasons), retries:hits("/corrupt")-1, released:[...closed], cspGET:0, errors}));
} finally {
  await browser?.close();
  for (const server of servers) { server.close(); server.closeAllConnections(); }
  rmSync(root, {recursive:true, force:true});
}
