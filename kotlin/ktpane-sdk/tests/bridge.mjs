// Compile the actual SDK and run its Wasm exports in fresh Node processes.
// No browser, native windows, system clipboard or user files are involved.
import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { getEventListeners } from "node:events";
import { cpSync, existsSync, mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

const self = fileURLToPath(import.meta.url);
const sdk = resolve(dirname(self), "..");

function build() {
  const windows = process.platform === "win32";
  const name = windows ? "kotlin.bat" : "kotlin";
  const wrapper = [resolve(sdk, "..", name), resolve(sdk, "../../examples/ime-lab", name)].find(existsSync);
  assert.ok(wrapper, "Missing Kotlin Toolchain wrapper");
  const dir = mkdtempSync(join(tmpdir(), "ktpane-sdk-test-"));
  try {
    cpSync(wrapper, join(dir, name));
    mkdirSync(join(dir, "webApp/src"), { recursive: true });
    mkdirSync(join(dir, "ktpane-sdk"));
    for (const file of ["src", "module.yaml"]) cpSync(join(sdk, file), join(dir, "ktpane-sdk", file), { recursive: true });
    cpSync(join(sdk, "tests/Bridge.kt"), join(dir, "webApp/src/Main.kt"));
    writeFileSync(join(dir, "project.yaml"), "modules:\n  - ktpane-sdk\n  - webApp\n");
    writeFileSync(join(dir, "webApp/module.yaml"), "product: wasm-js/app\ndependencies:\n  - ../ktpane-sdk\n");
    const args = ["build", "-m", "webApp"];
    if (windows) args.unshift("/d", "/c", "kotlin.bat");
    execFileSync(windows ? "cmd.exe" : "./kotlin", args, { cwd: dir, stdio: "inherit" });
    const entry = join(dir, "build/tasks/_webApp_buildWasmJsAppWasmJsDebug/webApp.mjs");
    for (const mode of ["macOS", "Windows", "browser", "denied", "missing", "invalid"]) {
      execFileSync(process.execPath, [self, "--run", mode, entry], { stdio: "inherit" });
    }
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}

async function run(mode, entry) {
  const native = mode !== "browser";
  const mac = mode === "macOS";
  const listeners = new Map();
  const pending = [];
  const removed = [];
  const log = globalThis.received = [];
  globalThis.document = new EventTarget();
  Object.defineProperty(globalThis, "navigator", { configurable: true, value: { platform: mac ? "MacIntel" : "Win32" } });

  function register(name, handler) {
    listeners.set(name, handler);
    return new Promise(resolve => pending.push(() => resolve(() => removed.push(name))));
  }
  let guarded = false;
  const win = {
    onResized: callback => register("resize", callback),
    onFocusChanged: callback => register("focus", callback),
    onCloseRequested(callback) {
      if (guarded) return register("close", callback);
      guarded = true;
      if (mode === "missing") throw new Error("missing listener");
      if (mode === "denied") return Promise.reject("not allowed");
      if (mode === "invalid") return Promise.resolve(null);
      listeners.set("guard", callback);
      return Promise.resolve(() => removed.push("guard"));
    },
    listen: register,
  };
  let opened = false;
  function invoke(command, args) {
    if (command === "ktpane_save_text_as" && args.name === "sync") throw new Error(args.text);
    return invokeAsync(command, args);
  }
  async function invokeAsync(command, args) {
    switch (command) {
      case "ktpane_set_title":
        listeners.get("ktpane:title-changed")({ payload: args.title });
        return;
      case "plugin:window|set_size":
        assert.deepEqual(args, { value: { Logical: { width: 960, height: 640 } } });
        return;
      case "plugin:window|is_maximized": return false;
      case "ktpane_open_text":
        if (opened) return { name: "missing-content.txt" };
        opened = true;
        throw { status: "cancelled" };
      case "ktpane_save_text_as":
        if (args.name === "empty") return null;
        if (args.name === "bad-name") return { name: 42 };
        if (args.name === "resolved-error") return { status: "failed", name: "unsaved.txt" };
        throw { status: "ok", name: "false-success.txt" };
      case "ktpane_read_text": return "clipboard mock";
      case "ktpane_write_text": throw "Command ktpane_write_text not allowed by ACL";
      case "ktpane_confirm": return true;
      case "ktpane_message": throw { status: "failed", message: "test failure" };
      default: throw new Error(command);
    }
  }
  if (native) globalThis.__TAURI__ = { core: { invoke }, window: { getCurrentWindow: () => win } };
  await import(pathToFileURL(entry).href);
  await new Promise(r => setImmediate(r));
  assert.equal(typeof globalThis.cancelSubscriptions, "function", "Kotlin fixture did not finish");
  assert.equal(getEventListeners(document, "keydown").length, 1);
  assert.equal(getEventListeners(document, "compositionstart").length, 1);
  if (native) {
    const successful = listeners.has("guard");
    const status = successful ? /guard Ok/ : mode === "denied" ? /guard Denied/ : /guard Failed/;
    assert.match(log.find(line => line.startsWith("guard ")), status);
    log.splice(log.findIndex(line => line.startsWith("guard ")), 1);
    if (successful) {
      let prevented = false;
      listeners.get("guard")({preventDefault() { prevented = true; }});
      assert.ok(prevented);
      assert.equal(log.pop(), "guard-close");
    }
    listeners.get("resize")({ payload: { width: 2360, height: 1516 } });
    listeners.get("focus")({ payload: false });
    listeners.get("focus")({ payload: true });
    listeners.get("close")({ preventDefault() { log.push("prevented"); } });
    listeners.get("ktpane:title-changed")({ payload: { not: "text" } });
    assert.deepEqual(log, ["标题", "2360×1516", "focus false", "focus true", "prevented", "close"]);
  } else {
    assert.equal(listeners.size, 0);
    assert.deepEqual(log, ["guard Unavailable"]);
  }
  log.length = 0;

  function press(extra = {}) {
    const e = Object.assign(new Event("keydown", { cancelable: true }), {
      key: "s", metaKey: mac, ctrlKey: !mac, shiftKey: false, altKey: false, ...extra,
    });
    document.dispatchEvent(e);
    return e.defaultPrevented;
  }
  assert.equal(press({ metaKey: !mac, ctrlKey: mac }), false);
  assert.equal(press({ altKey: true }), false);
  assert.equal(press({ isComposing: true }), false);
  assert.equal(press({ keyCode: 229 }), false);
  globalThis.ktpaneInput = { composing: true };
  assert.equal(press(), false);
  delete globalThis.ktpaneInput;
  for (const end of ["compositionend", "blur"]) {
    document.dispatchEvent(new Event("compositionstart"));
    assert.equal(press(), false);
    document.dispatchEvent(new Event(end));
    assert.equal(press(), true);
  }
  assert.equal(press({ repeat: true }), true);
  assert.equal(press({ key: "S", shiftKey: true }), true);
  assert.deepEqual(log, ["save", "save", "save as"]);
  log.length = 0;

  // Dispose before the pending registration promises resolve, then replay
  // in-flight events. The callback stops immediately and unlisten runs once.
  globalThis.cancelSubscriptions();
  globalThis.cancelSubscriptions();
  for (const event of ["keydown", "compositionstart", "compositionend", "blur"]) {
    assert.equal(getEventListeners(document, event).length, 0, event);
  }
  assert.equal(press(), false);
  for (const callback of listeners.values()) callback({ payload: "stale" });
  assert.deepEqual(log, []);
  pending.forEach(resolve => resolve());
  await new Promise(r => setImmediate(r));
  assert.deepEqual(removed.sort(), [...listeners.keys()].sort());
  console.log("SDK bridge passed", mode);
}

if (process.argv[2] === "--run") await run(process.argv[3], process.argv[4]);
else build();
