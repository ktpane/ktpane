// Exercise the real startup control flow without launching a browser. The
// generated Kotlin imports, network and WebAssembly API are the test doubles.
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";
import { setImmediate } from "node:timers/promises";
import { runInNewContext } from "node:vm";

const runtime = readFileSync(new URL("../runtime/web/ktpane.mjs", import.meta.url), "utf8")
  .replace(/^import .*;$/m, "")
  .replace("export async function start", "async function start")
  .replaceAll("import.meta.url", '"http://localhost/ktpane.mjs"')
  .replaceAll("import(", "load(");

function start({ dev = true, mode = "", custom, fail, name = "webApp" } = {}) {
  const events = [], fonts = [], responses = [];
  const loading = { hidden: true };
  let bind;
  const awaitSkiko = new Promise(resolve => { bind = resolve; });
  const malloc = () => {};
  const js_code = {"org.jetbrains.compose.resources.jsFetchWithSignal": (url) => "original:" + url};
  const importObject = { js_code, "./skiko.mjs": { awaitSkiko, loadedWasm: { _: { malloc } } } };
  if (fail === 'loader') delete importObject['./skiko.mjs'].awaitSkiko;
  const context = {
    URL, URLSearchParams, AbortController, setTimeout: fn => setTimeout(fn, 5000).unref(), clearTimeout,
    location: { search: mode },
    navigator: { userAgent: "AppleWebKit/605.1.15" },
    window: {}, addEventListener() {}, trackInput: () => ({}),
    protectComposition() { events.push("ime"); },
    document: {
      getElementById: () => loading,
      querySelector: () => dev,
      baseURI: "http://localhost/",
    },
    console: { error(e) { events.push(e.message); } },
    crypto: { subtle: { digest: async () => custom ? [] : Buffer.from(
      runtime.match(/const launcherDigest = "([0-9a-f]+)"/)[1], "hex",
    ) } },
    async load(path) {
      if (path.endsWith(".import-object.mjs")) return { importObject };
      events.push("original");
    },
    async fetch(url, options) {
      if (url.pathname.endsWith(".woff2")) {
        fonts.push({url, signal: options.signal});
        return url.pathname;
      }
      responses.push(url.pathname);
      return { ok: true, arrayBuffer() { return new ArrayBuffer(0); } };
    },
    WebAssembly: {
      async compileStreaming(response, options) {
        await response;
        events.push(options.builtins[0], options.importedStringConstants);
        if (fail === "compile") throw Error("incompatible compiler");
        return {};
      },
      async instantiate(module, imports) {
        events.push(imports["./skiko.mjs"].malloc === malloc ? "bound" : "unbound");
        return { exports: { _start() {
          events.push("main");
          if (fail === "main") throw Error("app failed");
        } } };
      },
    },
  };
  const launch = runInNewContext(runtime + "\nstart", context);
  return { bind, events, fonts, responses, loading, js_code, ready: launch(name) };
}

test("WebKit dev overlaps app compilation and local fonts with Skiko, then binds before main", async () => {
  const app = start();
  await setImmediate();
  assert.deepEqual(app.responses, ["/webApp.mjs", "/webApp.wasm"]);
  assert.deepEqual(app.events, ["ime", "js-string", "'"]);
  assert.deepEqual(app.fonts.map(node => node.url.pathname.split("/").pop()),
    ["noto-sc.woff2", "noto-emoji.woff2", "noto-symbols.woff2", "noto-devanagari.woff2"]);
  const fetchFont = app.js_code["org.jetbrains.compose.resources.jsFetchWithSignal"];
  assert.equal(fetchFont("custom"), "original:custom");
  const cancel = new AbortController();
  for (const {url, signal} of app.fonts) {
    assert.equal(url.origin, "http://localhost");
    assert.equal(await fetchFont(url.pathname, cancel.signal), url.pathname);
    assert.equal(fetchFont(url.href), "original:" + url.href);
    assert.equal(signal.aborted, false);
  }
  cancel.abort();
  assert.ok(app.fonts.every(font => font.signal.aborted));
  app.bind();
  await app.ready;
  assert.deepEqual(app.events.slice(-2), ["bound", "main"]);
});

test("production, custom modules, native mode and changed launchers use generated entry", async () => {
  for (const options of [{dev: false}, {name: "webClient"}, {mode: "?skiko=native"}, {custom: true}]) {
    const app = start(options);
    app.bind();
    await app.ready;
    assert.deepEqual(app.events, ["ime", "original"]);
    assert.deepEqual(app.responses, options.custom ? ["/webApp.mjs"] : []);
    if (options.name || options.dev === false) assert.equal(app.fonts.length, 0);
  }
});

test("compile failure falls back once, app errors never re-enter main", async () => {
  const fallback = start({fail: "compile"});
  fallback.bind();
  await fallback.ready;
  assert.deepEqual(fallback.events, ["ime", "js-string", "'", "original"]);
  const broken = start({fail: "main"});
  broken.bind();
  await broken.ready;
  assert.deepEqual(broken.events, ["ime", "js-string", "'", "bound", "main", "app failed"]);
  assert.match(broken.loading.textContent, /app failed/);
});


test("an unrecognized Skiko binding gets a visible diagnostic before application startup", async () => {
  const broken = start({fail: "loader"});
  await broken.ready;
  assert.equal(broken.loading.hidden, false);
  assert.match(broken.loading.textContent, /不支持当前 Skiko 加载器/);
  assert.equal(broken.events.includes("main"), false);
  assert.equal(broken.events.includes("original"), false);
});
