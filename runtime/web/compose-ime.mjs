const selectionImport = "androidx.compose.ui.platform.setBaseAndExtent_$external_fun";
const rangesImport = "androidx.compose.ui.platform.getTargetRanges_$external_fun";
const frameImport = "org.w3c.dom.requestAnimationFrame_$external_fun";

// Composition events cross a shadow boundary. A blur between the field and
// its canvas does not, so observe the end of the session on the target itself.
function trackComposition(app) {
  let composing = null;
  function finish() {
    composing?.removeEventListener("compositionend", finish, true);
    composing?.removeEventListener("blur", finish, true);
    composing = null;
  }
  app.addEventListener("compositionstart", event => {
    const field = event.composedPath()[0];
    if (!field?.addEventListener || field === composing) return;
    finish();
    composing = field;
    field.addEventListener("compositionend", finish, true);
    field.addEventListener("blur", finish, true);
  }, true);
  app.defaultView?.addEventListener("blur", finish);
  return {
    get target() {
      if (composing?.isConnected === false) finish();
      return composing;
    },
    get composing() { return !!this.target; },
  };
}

// Pointer down precedes the canvas taking focus. Preserve the exact element
// for this gesture, including when several Compose views share one page.
export function trackInput(doc) {
  const input = trackComposition(doc);
  const view = doc.defaultView;
  let pending = null;
  function clear() { pending = null; }
  doc.addEventListener("pointerdown", event => {
    clear();
    const canvas = event.composedPath()[0];
    if (canvas?.tagName !== "CANVAS" || event.button !== 0) return;
    const root = canvas.getRootNode();
    const field = root.activeElement;
    if (root.host && field?.matches(".compose-backing-field")) {
      pending = { canvas, root, field };
    }
  }, true);
  doc.addEventListener("pointercancel", clear, true);
  view.addEventListener("blur", clear);
  input.restoreCaret = () => {
    const gesture = pending;
    if (!gesture || gesture.scheduled) return;
    gesture.scheduled = true; // Older apps also call this from onDragFinished.
    view.requestAnimationFrame(() => {
      if (gesture !== pending) return;
      clear();
      const { field, canvas, root } = gesture;
      if (!input.composing && field.isConnected && field.getRootNode() === root &&
          root.activeElement === canvas && doc.hasFocus()) {
        field.focus({ preventScroll: true });
      }
    });
  };
  return input;
}

// CMP 1.13.0 restores the DOM selection after focus(), even during preedit.
// In WKWebView that write ends the composition with an empty string. Wrap
// only Compose's Wasm import, leaving the browser's Selection API untouched.
export function protectComposition(importObject, app, input = trackComposition(app)) {
  const setSelection = importObject.js_code?.[selectionImport];
  if (typeof setSelection !== "function") {
    console.warn("KtPane 未找到 Compose 选区接口，请检查工具链版本和中文组词。");
    return;
  }

  importObject.js_code[selectionImport] = (selection, anchor, start, focus, end) => {
    const composing = input.target;
    if (composing?.matches?.(".compose-backing-field") && composing.contains(anchor) && composing.contains(focus)) return;
    return setSelection(selection, anchor, start, focus, end);
  };
}

// CMP 1.13 groups input by frame and ignores keydowns in a batch containing
// preedit. When Enter and the first syllable land in that same frame, finish
// the Enter checkpoint before the next native event can join it. Only the
// Wasm request made inside the field's Enter listener is eligible.
function separateEnterCheckpoint(js) {
  const frame = js[frameImport];
  if (typeof frame !== "function") return;
  const fields = new WeakSet();
  let enter = null;
  js[frameImport] = (win, callback) => {
    if (!enter?.currentTarget) return frame(win, callback);
    enter = null;
    win.queueMicrotask(() => callback(win.performance.now()));
    return 0;
  };
  function capture(event) {
    if (event.key === "Enter" && !event.isComposing && event.keyCode !== 229 &&
        !event.defaultPrevented && !event.ctrlKey && !event.metaKey && !event.altKey) {
      enter = event;
    }
  }
  function finish() { enter = null; }
  return field => {
    if (!field || fields.has(field) || !field.matches?.("div.compose-backing-field")) return;
    fields.add(field);
    field.addEventListener("keydown", capture, true);
    // Installed after CMP. Release the event even if a checkpoint was pending.
    field.addEventListener("keydown", finish);
  };
}

// Blink can lose the caret stop after a final LF in a preformatted contenteditable.
// The IME needs a real DOM position before compositionstart. Correcting the
// beforeinput range alone leaves the first preedit on the previous line.
function holdLineEnd(node, clear) {
  const field = node.parentElement;
  const offset = node.length;
  const marker = "\u200b";
  // Use the same text node. A <br> or a sibling text node makes Blink return
  // child-local target offsets, which CMP interprets as document offsets.
  node.appendData(marker);
  const owned = node.ownerDocument.createRange();
  owned.setStart(node, offset);
  owned.setEnd(node, offset + 1);

  function release() {
    clear();
    field.removeEventListener("input", release);
    field.removeEventListener("blur", release);
    // The live range moves when Blink inserts the first letter before the
    // marker and collapses if the marker itself was replaced or deleted.
    const index = owned.endOffset - 1;
    if (!owned.collapsed && owned.endContainer === node && node.data[index] === marker) {
      node.deleteData(index, 1);
    }
  }
  field.addEventListener("input", release);
  field.addEventListener("blur", release);
  return { node, offset, release };
}

export function protectTrailingNewline(importObject) {
  const setSelection = importObject.js_code?.[selectionImport];
  const getRanges = importObject.js_code?.[rangesImport];
  if (typeof setSelection !== "function" || typeof getRanges !== "function") {
    console.warn("KtPane 未找到 Compose 输入接口，请检查工具链版本和换行输入。");
    return;
  }
  let snapped = null;
  let held = null;
  const observe = separateEnterCheckpoint(importObject.js_code);
  importObject.js_code[selectionImport] = (selection, anchor, start, focus, end) => {
    snapped = null;
    observe?.(anchor?.nodeType === 3 ? anchor.parentElement : anchor);
    if (held && (held.node !== anchor || anchor !== focus || Math.max(start, end) !== held.offset)) {
      held.release();
    }
    // During replacement Blink can shorten or split the backing text
    // before CMP receives the edit. Restoring the previous range on that
    // shorter node throws IndexSizeError and stops the composition. Let the
    // next CMP update supply the new text and caret instead of clamping them.
    if (anchor === focus && anchor?.nodeType === 3 &&
        (start > anchor.length || end > anchor.length) &&
        anchor.parentElement?.matches(".compose-backing-field")) return;
    const result = setSelection(selection, anchor, start, focus, end);
    if (anchor === focus && anchor?.nodeType === 3 &&
        Math.max(start, end) === anchor.length && anchor.data.endsWith("\n") &&
        anchor.parentElement?.matches("div.compose-backing-field")) {
      const actual = anchor.getRootNode().getSelection?.();
      const caret = start === end && actual?.isCollapsed;
      const anchorSnapped = start === anchor.length && actual?.anchorNode === anchor && actual.anchorOffset === start - 1;
      const focusSnapped = end === anchor.length && actual?.focusNode === anchor && actual.focusOffset === end - 1;
      if (anchorSnapped || focusSnapped) {
        if (anchor.parentElement.firstChild === anchor && !anchor.nextSibling) {
          held = holdLineEnd(anchor, () => { held = null; });
          setSelection(selection, anchor, start, focus, end);
          if (actual.anchorNode === anchor && actual.anchorOffset === start &&
              actual.focusNode === focus && actual.focusOffset === end) return result;
          held.release();
        }
        // If Blink cannot expose the intended caret, preserve the fallback
        // for the next matching edit only.
        if (caret) snapped = { node: anchor, offset: end - 1 };
      }
    }
    return result;
  };
  importObject.js_code[rangesImport] = event => {
    const ranges = getRanges(event);
    const prior = snapped;
    snapped = null;
    const range = ranges[0];
    // Delete at the logical end must be a no-op. Removing just the marker
    // makes Blink insert a <br> and changes the next offset to a child index.
    if (held && ranges.length === 1 && event.inputType.startsWith("delete") &&
        range.startContainer === held.node && range.endContainer === held.node &&
        range.startOffset === held.offset && range.endOffset === held.offset + 1) {
      event.preventDefault();
      return [];
    }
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
