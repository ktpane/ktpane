const selectionImport = "androidx.compose.ui.platform.setBaseAndExtent_$external_fun";
const rangesImport = "androidx.compose.ui.platform.getTargetRanges_$external_fun";
const frameImport = "org.w3c.dom.requestAnimationFrame_$external_fun";

function inBackingField(node) {
  if (!node) return false;
  if (node.matches?.(".compose-backing-field")) return true;
  if (node.parentElement?.matches?.(".compose-backing-field")) return true;
  return !!node.parentElement?.closest?.(".compose-backing-field");
}

// CMP's setSelectionRange writes to element.firstChild without checking that it is a text node.
// Backspace and replacement mutate a contenteditable before Compose's rAF checkpoint delivers the
// edit: firstChild can be a <br> (zero child nodes) or a shorter split text node while Compose still
// passes the previous character offset. Selection.setBaseAndExtent then throws IndexSizeError inside
// WebTextInputSession's snapshotFlow collector; the uncaught exception cancels the session coroutine
// and stopInput() removes the backing element, leaving the field unable to accept input ever again.
function outOfRangeBoundary(node, offset) {
  if (node?.nodeType === 3 && typeof node.length === "number") return offset > node.length;
  if (node?.nodeType === 1 && node.childNodes && typeof node.childNodes.length === "number") {
    return offset > node.childNodes.length;
  }
  return false;
}

// Skip only provably stale positions on a Compose backing field. The caller (updateState) has
// already scheduled its selection-listener pause reset, and the next snapshotFlow emission writes
// the committed selection; clamping here would place the caret at the wrong offset instead.
function setFieldSelection(setSelection, selection, anchor, start, focus, end) {
  const inField = inBackingField(anchor) || inBackingField(focus);
  if (inField &&
      (outOfRangeBoundary(anchor, start) || outOfRangeBoundary(focus, end) ||
       (typeof start === "number" && start < 0) || (typeof end === "number" && end < 0))) {
    return { ok: false };
  }
  try {
    return { ok: true, value: setSelection(selection, anchor, start, focus, end) };
  } catch (error) {
    if (inField && error?.name === "IndexSizeError") return { ok: false };
    throw error;
  }
}

// A WebView can report only the last combining mark as the range for
// Backspace. Send the complete grapheme through CMP's own edit transaction
// so that a single native Undo restores both the text and its selection.
const graphemes = typeof Intl.Segmenter === "function"
  ? new Intl.Segmenter(undefined, { granularity: "grapheme" }) : null;

function deletionRanges(event, ranges) {
  if (!graphemes || event.isComposing || ranges.length !== 1 ||
      (event.inputType !== "deleteContentBackward" && event.inputType !== "deleteContentForward")) return ranges;
  const { startContainer: node, endContainer, startOffset: start, endOffset: end } = ranges[0];
  if (node !== endContainer || node?.nodeType !== 3 || start >= end || end > node.length ||
      !node.parentElement?.matches(".compose-backing-field")) return ranges;
  const segments = graphemes.segment(node.data);
  const left = segments.containing(start);
  const right = segments.containing(end - 1);
  if (!left || !right) return ranges;
  const stop = right.index + right.segment.length;
  if (left.index === start && stop === end) return ranges;
  return [{startOffset: left.index, endOffset: stop}];
}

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
  // CMP can consume a keydown while omitting the corresponding keyup.
  // Distinguish a fresh press from OS key repeat at the source.
  input.enterSequence = 0;
  doc.addEventListener("keydown", event => {
    if (event.key === "Enter" && !event.repeat &&
        event.composedPath()[0]?.matches?.(".compose-backing-field")) {
      input.enterSequence = (input.enterSequence + 1) | 0;
    }
  }, true);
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

  const observe = separateEnterCheckpoint(importObject.js_code);
  let held = null;
  importObject.js_code[selectionImport] = (selection, anchor, start, focus, end) => {
    const composing = input.target;
    if (composing?.matches?.(".compose-backing-field") && composing.contains(anchor) && composing.contains(focus)) return;
    const field = anchor?.nodeType === 3 ? anchor.parentElement : null;
    observe?.(field);
    if (held && (held.node !== anchor || anchor !== focus || start !== held.offset || end !== start)) {
      held.release();
    }
    // WKWebView reports the requested offset after a final LF, but macOS
    // Pinyin's first beforeinput can still target the preceding line.
    // Keep a caret stop in the same node until the first edit or blur.
    if (!held && field?.matches("div.compose-backing-field") && start === end &&
        anchor === focus && end === anchor.length && anchor.data.endsWith("\n") &&
        field.firstChild === anchor && !anchor.nextSibling) {
      held = holdLineEnd(anchor, () => { held = null; });
    }
    return setFieldSelection(setSelection, selection, anchor, start, focus, end).value;
  };
  const getRanges = importObject.js_code[rangesImport];
  if (typeof getRanges === "function") {
    importObject.js_code[rangesImport] = event => {
      const ranges = getRanges(event);
      if (input.composing) return ranges;
      return deletesMarker(held, event, ranges) ? [] : deletionRanges(event, ranges);
    };
  }
}

// CMP 1.13 groups input by frame and ignores keydowns in a batch containing
// preedit. When Enter and the first syllable land in that same frame, finish
// the Enter checkpoint before the next native event can join it. Only the
// Wasm request made inside the field's Enter or bare Shift listener is eligible.
// Shift can schedule the frame first, preventing Shift+Enter from scheduling its own.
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
    if ((event.key === "Enter" || event.key === "Shift") && !event.isComposing && event.keyCode !== 229 &&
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

function deletesMarker(held, event, ranges) {
  if (!held || ranges.length !== 1 || !event.inputType.startsWith("delete")) return false;
  const [range] = ranges;
  if (range.startContainer !== held.node || range.endContainer !== held.node ||
      range.startOffset !== held.offset || range.endOffset !== held.offset + 1) return false;
  event.preventDefault();
  return true;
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
    // During replacement Blink can shorten, split or replace the backing text with a <br> before
    // CMP receives the edit. Restoring the previous range throws IndexSizeError and tears down the
    // input session. setFieldSelection skips that stale write instead of clamping; the next CMP
    // update supplies the committed text and caret. If it still failed, do not run newline fixups.
    const written = setFieldSelection(setSelection, selection, anchor, start, focus, end);
    if (!written.ok) return written.value;
    const result = written.value;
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
          setFieldSelection(setSelection, selection, anchor, start, focus, end);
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
    if (deletesMarker(held, event, ranges)) return [];
    if (!prior || ranges.length !== 1 || range.startContainer !== prior.node ||
        range.endContainer !== prior.node || range.endOffset !== prior.offset ||
        prior.node.length !== prior.offset + 1 || !prior.node.data.endsWith("\n")) {
      return deletionRanges(event, ranges);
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
