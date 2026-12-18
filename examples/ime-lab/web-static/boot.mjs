import { start } from "./ktpane.mjs";
await start("webApp");

// The previous Compose session can focus its canvas while the browser is
// transferring focus to the textarea. Retry only that transfer, once.
document.addEventListener("focus", event => {
  const editor = event.target;
  if (editor.id !== "native-editor" || !event.relatedTarget) return;
  const root = document.querySelector("compose-component")?.firstElementChild?.shadowRoot;
  if (event.relatedTarget !== root?.host) return;
  requestAnimationFrame(() => {
    if (editor.isConnected && root.activeElement?.tagName === "CANVAS") {
      editor.focus({ preventScroll: true });
    }
  });
}, true);
