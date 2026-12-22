import { start } from "./ktpane.mjs";

// Compose gives a resource three seconds and otherwise uses the default
// family permanently. A cold preview can take longer to transfer the SC font.
// Read the entire body before starting Compose, including for no-store hosts.
const primary = new URL("./composeResources/webapp.generated.resources/files/noto-sc.woff2", import.meta.url);
async function readPrimary() {
  const response = await fetch(primary, {signal: AbortSignal.timeout(12000)});
  if (!response.ok) throw Error("无法读取中文字体");
  const bytes = await response.arrayBuffer();
  const header = new DataView(bytes);
  if (bytes.byteLength < 48 || header.getUint32(0) !== 0x774f4632 || header.getUint32(8) !== bytes.byteLength) {
    throw Error("中文字体不完整");
  }
  return bytes;
}

function supplyPrimary(js, bytes) {
  const key = "org.jetbrains.compose.resources.jsFetchWithSignal";
  const original = js[key];
  if (typeof original !== "function") throw Error("无法挂接资源加载器");
  // Wasm captures this function at instantiation. Release the buffer after
  // one exact match and pass every other resource through unchanged.
  js[key] = (url, signal) => {
    if (!bytes || new URL(url, document.baseURI).href !== primary.href) return original(url, signal);
    js[key] = original;
    const data = bytes;
    bytes = null;
    if (signal?.aborted) return Promise.reject(signal.reason);
    return Promise.resolve(new Response(data, {headers: {"Content-Type": "font/woff2"}}));
  };
}

async function prepare() {
  const [{importObject}, font] = await Promise.all([import("./webApp.import-object.mjs"), readPrimary()]);
  const js = importObject.js_code;
  supplyPrimary(js, font);
  if (new URLSearchParams(location.search).get("embed") === "1") observeViewport(js);
}

// In the embedded Showcase #app fills the viewport. CMP 1.13 handles its size
// twice, from ResizeObserver after drawing and again from window.resize before
// the next paint. The first pass clears the backing canvas for a whole frame.
// Let CMP's window listener handle viewport changes. Keep initialization,
// independent element resizes and the rest of the page's observers untouched.
function observeViewport(js) {
  const key = "androidx.compose.ui.window.ResizeObserver_$external_fun";
  const observe = js[key];
  const root = document.getElementById("app");
  if (observe && root) {
    js[key] = callback => {
      let hidden = false;
      return observe((entries, observer) => {
        const changes = entries.filter(({ target, contentRect }) => {
          if (target !== root) return true;
          const {width, height} = contentRect;
          // The code tab sets an ancestor of the iframe to display:none.
          // A restore to the same viewport need not fire window.resize.
          const wasHidden = hidden;
          hidden = width === 0 || height === 0;
          if (hidden) return false;
          return wasHidden || !window.ktpaneReady ||
            Math.round(width) !== innerWidth || Math.round(height) !== innerHeight;
        });
        if (changes.length) callback(changes, observer);
      });
    };
  }
}

try {
  await prepare();
  await start("webApp");
} catch {
  const loading = document.getElementById("loading");
  loading.textContent = "无法启动 KtPane · 预览资源加载失败。";
  const retry = document.createElement("button");
  retry.textContent = "重新加载";
  retry.onclick = () => location.reload();
  loading.append(retry);
}
