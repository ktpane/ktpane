import { protectComposition, protectTrailingNewline } from "./compose-ime.mjs";

const loading = document.getElementById("loading");
function bootFailure(message) {
  if (!window.ktpaneReady && loading) {
    loading.hidden = false;
    loading.textContent = "无法启动 KtPane · " + message;
  }
}
addEventListener("unhandledrejection", event => bootFailure(String(event.reason)));
addEventListener("error", event => bootFailure(event.message));

// The Compose focus target can stay active while a divider drag transfers
// DOM focus to the canvas. Re-focus the existing input, not a new session.
window.ktpaneRestoreCaret = () => requestAnimationFrame(() => {
  const root = document.querySelector("compose-component")?.firstElementChild?.shadowRoot;
  if (root?.activeElement?.tagName === "CANVAS") {
    root.querySelector(".compose-backing-field")?.focus({ preventScroll: true });
  }
});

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

export async function start(moduleName) {
  try {
    const mode = new URLSearchParams(location.search).get("skiko");
    const blink = /(?:Chrome|Chromium|Edg)\//.test(navigator.userAgent);
    const webkit = /AppleWebKit/.test(navigator.userAgent) && !blink;
    const { importObject } = await import(`./${moduleName}.import-object.mjs`);
    if (webkit) protectComposition(importObject, document.getElementById("app") ?? document);
    if (blink) protectTrailingNewline(importObject);
    if (mode === "direct" || (webkit && mode !== "native")) await bindSkiko(importObject);
    await import(`./${moduleName}.mjs`);
  } catch (error) {
    bootFailure(String(error));
    console.error(error);
  }
}
