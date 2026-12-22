import { protectComposition, protectTrailingNewline, trackInput } from "./compose-ime.mjs";

// Keep the optional media bridge off the startup path.
window.ktpaneMedia = () => import(new URL("./media.mjs", document.baseURI).href);

const loading = document.getElementById("loading");
function bootFailure(message) {
  if (!window.ktpaneReady && loading) {
    loading.hidden = false;
    loading.textContent = "无法启动 KtPane · " + message;
  }
}
addEventListener("unhandledrejection", event => bootFailure(String(event.reason)));
addEventListener("error", event => bootFailure(event.message));

const input = window.ktpaneInput = trackInput(document);
window.ktpaneRestoreCaret = input.restoreCaret;

// WebKit 27.2 may lose floating-point arguments at JS tail calls between
// Kotlin/Wasm and Skiko (CMP-10986). Keep the original module namespace for
// JS helpers, but link the matching Wasm functions directly for this lab.
// ?skiko=native keeps the original Skiko bindings for the control run.
async function bindSkiko(importObject) {
  const module = importObject["./skiko.mjs"];
  if (!module?.awaitSkiko) throw new Error("不支持当前 Skiko 加载器");
  await module.awaitSkiko;
  const exports = module.loadedWasm?._;
  if (!exports?.malloc) throw new Error("未获得 Skiko Wasm 导出");
  importObject["./skiko.mjs"] = { ...module, ...exports };
}

// Kotlin 2.5.0's generated webApp.mjs calls instantiateStreaming then _start.
// Only split that exact launcher in dev. A custom entry or toolchain change
// must still execute the original JS, including any extra initialization.
const launcherDigest = "24dac345523aaf83f23c2265eda2904fc967ac11058d8ea6cbd312c2b99b6db6";
async function compileApp() {
  try {
    const launcher = await fetch(new URL("./webApp.mjs", import.meta.url));
    if (!launcher.ok) return null;
    const hash = await crypto.subtle.digest("SHA-256", await launcher.arrayBuffer());
    const digest = Array.from(new Uint8Array(hash), b => b.toString(16).padStart(2, "0")).join("");
    if (digest !== launcherDigest) return null;
    return await WebAssembly.compileStreaming(fetch(new URL("./webApp.wasm", import.meta.url)), {
      builtins: ["js-string"], importedStringConstants: "'",
    });
  } catch {
    return null; // Let the generated module handle compatibility and diagnostics.
  }
}

// WebKit can fetch a no-store preload again when Compose requests it.
// Hand each Response to the matching Compose Resources import exactly once.
// This is local to the dev module. Never patch window.fetch or other URLs.
function preloadFonts() {
  const requests = new Map();
  for (const font of ["noto-sc", "noto-emoji", "noto-symbols", "noto-devanagari"]) {
    const url = new URL(`./composeResources/webapp.generated.resources/files/${font}.woff2`, import.meta.url);
    const controller = new AbortController();
    const response = fetch(url, {signal: controller.signal}).catch(() => null);
    requests.set(url.href, {controller, response});
  }
  // Bound unclaimed preloads for customized app entry points.
  const timeout = setTimeout(() => {
    for (const {controller} of requests.values()) controller.abort();
    requests.clear();
  }, 5000);
  return imports => {
    const key = "org.jetbrains.compose.resources.jsFetchWithSignal";
    const original = imports.js_code?.[key];
    if (typeof original !== "function") return;
    imports.js_code[key] = (url, signal) => {
      const href = new URL(url, document.baseURI).href;
      const request = requests.get(href);
      if (!request) return original(url, signal);
      requests.delete(href);
      if (!requests.size) {
        clearTimeout(timeout);
        imports.js_code[key] = original;
      }
      const {controller, response} = request;
      if (signal?.aborted) controller.abort();
      else signal?.addEventListener("abort", () => controller.abort(), {once: true});
      return response.then(result => result ?? original(url, signal));
    };
  };
}

async function launch(moduleName, compilation, importObject) {
  const module = await compilation;
  if (module) {
    const instance = await WebAssembly.instantiate(module, importObject);
    // Never retry after instantiation. Application code may have side effects.
    instance.exports._start();
  } else {
    await import(`./${moduleName}.mjs`);
  }
}

export async function start(moduleName) {
  try {
    const mode = new URLSearchParams(location.search).get("skiko");
    const blink = /(?:Chrome|Chromium|Edg)\//.test(navigator.userAgent);
    const webkit = /AppleWebKit/.test(navigator.userAgent) && !blink;
    const direct = mode === "direct" || (webkit && mode !== "native");
    const dev = moduleName === "webApp" && document.querySelector('script[src^="/__ktpane/reload.js"]');
    const imports = import(`./${moduleName}.import-object.mjs`);
    const compilation = dev && direct ? compileApp() : null;
    const reuseFonts = dev ? preloadFonts() : null;
    const { importObject } = await imports;
    reuseFonts?.(importObject);
    if (webkit) protectComposition(importObject, document, input);
    if (blink) protectTrailingNewline(importObject);
    if (direct) await bindSkiko(importObject);
    await launch(moduleName, compilation, importObject);
  } catch (error) {
    bootFailure(String(error));
    console.error(error);
  }
}
