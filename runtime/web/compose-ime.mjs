const selectionImport = "androidx.compose.ui.platform.setBaseAndExtent_$external_fun";
const rangesImport = "androidx.compose.ui.platform.getTargetRanges_$external_fun";

// CMP 1.13.0 restores the DOM selection after focus(), even during preedit.
// In WKWebView that write ends the composition with an empty string. Wrap
// only Compose's Wasm import, leaving the browser's Selection API untouched.
export function protectComposition(importObject, app) {
  const setSelection = importObject.js_code?.[selectionImport];
  if (typeof setSelection !== "function") {
    console.warn("KtPane 未找到 Compose 选区接口，请检查工具链版本和中文组词。");
    return;
  }

  let composing = null;
  app.addEventListener("compositionstart", event => {
    // The visible canvas and its backing field live in an open shadow root.
    const field = event.composedPath()[0];
    if (!field?.matches?.(".compose-backing-field") || field === composing) return;
    composing = field;
    function finish() {
      if (composing === field) composing = null;
      field.removeEventListener("compositionend", finish, true);
      field.removeEventListener("blur", finish, true);
    }
    field.addEventListener("compositionend", finish, true);
    field.addEventListener("blur", finish, true);
  }, true);

  importObject.js_code[selectionImport] = (selection, anchor, start, focus, end) => {
    if (composing?.contains(anchor) && composing.contains(focus)) return;
    return setSelection(selection, anchor, start, focus, end);
  };
}

// Blink can snap a caret immediately after the last newline to BEFORE it.
// CMP trusts beforeinput's target range, so "abc", Enter, "x" becomes "abcx\n".
// Only compensate for an observed snap in the current Compose selection. Never
// put a sentinel in the document, clipboard, or in-progress composition.
export function protectTrailingNewline(importObject) {
  const setSelection = importObject.js_code?.[selectionImport];
  const getRanges = importObject.js_code?.[rangesImport];
  if (typeof setSelection !== "function" || typeof getRanges !== "function") {
    console.warn("KtPane 未找到 Compose 输入接口，请检查工具链版本和换行输入。");
    return;
  }
  let snapped = null;
  importObject.js_code[selectionImport] = (selection, anchor, start, focus, end) => {
    snapped = null;
    const result = setSelection(selection, anchor, start, focus, end);
    if (anchor === focus && start === end && anchor?.nodeType === 3 &&
        end === anchor.length && anchor.data.endsWith("\n") &&
        anchor.parentElement?.matches("div.compose-backing-field")) {
      const actual = anchor.getRootNode().getSelection?.();
      if (actual?.anchorNode === anchor && actual.isCollapsed && actual.anchorOffset === end - 1) {
        snapped = { node: anchor, offset: end - 1 };
      }
    }
    return result;
  };
  importObject.js_code[rangesImport] = event => {
    const ranges = getRanges(event);
    const prior = snapped;
    snapped = null;
    const range = ranges[0];
    if (!prior || ranges.length !== 1 || range.startContainer !== prior.node ||
        range.endContainer !== prior.node || range.endOffset !== prior.offset ||
        prior.node.length !== prior.offset + 1 || !prior.node.data.endsWith("\n")) {
      return ranges;
    }
    const backspace = event.inputType === "deleteContentBackward" || event.inputType === "deleteWordBackward";
    if (!backspace && (!event.inputType.startsWith("insert") || range.startOffset !== range.endOffset)) {
      return ranges;
    }
    // CMP 1.13 reads only startOffset and endOffset from the first target range.
    const endOffset = prior.offset + 1;
    return [{ startOffset: backspace ? prior.offset : endOffset, endOffset }];
  };
}
