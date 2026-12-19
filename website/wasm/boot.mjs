import { start } from "./ktpane.mjs";

// In the embedded Showcase #app fills the viewport. CMP 1.13 handles its size
// twice, from ResizeObserver after drawing and again from window.resize before
// the next paint. The first pass clears the backing canvas for a whole frame.
// Let CMP's window listener handle viewport changes. Keep initialization,
// independent element resizes and the rest of the page's observers untouched.
if (new URLSearchParams(location.search).get("embed") === "1") {
  const { importObject: { js_code: js } } = await import("./webApp.import-object.mjs");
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
await start("webApp");
