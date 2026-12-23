import assert from "node:assert/strict";
import { test } from "node:test";
import { protectComposition, protectTrailingNewline, trackInput } from "../runtime/web/compose-ime.mjs";

const key = "androidx.compose.ui.platform.setBaseAndExtent_$external_fun";
const rangesKey = "androidx.compose.ui.platform.getTargetRanges_$external_fun";
const frameKey = "org.w3c.dom.requestAnimationFrame_$external_fun";

function setup() {
  const writes = [];
  const imports = { js_code: { [key]: (...args) => writes.push(args) } };
  const app = new EventTarget();
  protectComposition(imports, app);
  const field = new EventTarget();
  const text = {};
  field.matches = selector => selector === ".compose-backing-field";
  field.contains = node => node === field || node === text;
  function start(target) {
    const event = new Event("compositionstart");
    event.composedPath = () => [target, app];
    app.dispatchEvent(event);
  }
  return { start, field, text, writes, set: imports.js_code[key] };
}

function blink() {
  const imports = { js_code: { [key]: () => {}, [rangesKey]: event => event.ranges } };
  protectTrailingNewline(imports);
  const actual = { isCollapsed: true };
  const node = {
    nodeType: 3, data: "abc\n", length: 4,
    // A multi-node field cannot safely host a marker. Exercise the range fallback.
    parentElement: { matches: selector => selector === "div.compose-backing-field", childNodes: [{}, {}] },
    getRootNode: () => ({ getSelection: () => actual }),
  };
  function select(requested, received) {
    actual.anchorNode = node;
    actual.anchorOffset = received;
    imports.js_code[key]({}, node, requested, node, requested);
  }
  function input(startOffset, endOffset, inputType = "insertText", container = node) {
    const range = { startOffset, endOffset, startContainer: container, endContainer: container };
    const [result] = imports.js_code[rangesKey]({ inputType, ranges: [range] });
    return [result.startOffset, result.endOffset];
  }
  return { select, input, node };
}

test("skip stale Blink offsets during multiline replacement and resume at the next valid caret", () => {
  const writes = [];
  const imports = { js_code: {
    [key]: (...args) => writes.push(args),
    "androidx.compose.ui.platform.getTargetRanges_$external_fun": event => event.ranges,
  } };
  protectTrailingNewline(imports);
  const set = imports.js_code[key];
  const node = { nodeType: 3, length: 4, data: "周末🌈",
    parentElement: { matches: selector => selector === ".compose-backing-field" || selector === "div.compose-backing-field" } };
  const native = { nodeType: 3, length: 4, data: "note", parentElement: { matches: () => false } };
  const selection = {};
  set(selection, node, 0, node, 20);
  set(selection, node, 20, node, 0);
  assert.equal(writes.length, 0);
  node.data = "周末🌈\n\n徒步👩‍💻";
  node.length = node.data.length;
  const caret = [selection, node, node.length, node, node.length];
  set(...caret);
  set(selection, native, 0, native, 20);
  assert.deepEqual(writes, [caret, [selection, native, 0, native, 20]]);
});

test("a shorter single-line value can replace a longer selection in a Compose span", () => {
  const writes = [];
  const imports = { js_code: {
    [key]: (...args) => writes.push(args),
    "androidx.compose.ui.platform.getTargetRanges_$external_fun": event => event.ranges,
  } };
  protectTrailingNewline(imports);
  const span = { matches: selector => selector === ".compose-backing-field" };
  const text = { nodeType: 3, parentElement: span, data: "州", length: 1 };
  const set = imports.js_code[key];
  set(null, text, 0, text, 2);
  set(null, text, 1, text, 1);
  assert.deepEqual(writes, [[null, text, 1, text, 1]]);
});

test("correct a snapped caret only on the next matching edit of the same field", () => {
  const { select, input, node } = blink();
  for (const type of ["insertText", "insertCompositionText"]) {
    select(4, 3);
    assert.deepEqual(input(3, 3, type), [4, 4]);
    assert.deepEqual(input(3, 3, type), [3, 3]);
  }
  select(4, 3);
  assert.deepEqual(input(2, 3, "deleteContentBackward"), [3, 4]);
  assert.equal(node.data, "abc\n");
});

for (const adapter of ["Blink", "WebKit"]) {
  test(adapter + " expands partial deletions in the Compose field without altering preedit or an unrelated DOM range", () => {
    const imports = { js_code: { [key]: () => {}, [rangesKey]: e => e.ranges } };
    const ime = { composing: false };
    if (adapter === "Blink") protectTrailingNewline(imports);
    else protectComposition(imports, null, ime);
    for (const glyph of ["a\u0301", "👩🏽‍💻", "🇨🇳", "❤️", "#️⃣", "👩‍👩‍👦‍👦"]) {
      const node = { nodeType: 3, data: "甲" + glyph + "乙", length: 2 + glyph.length,
        parentElement: {matches: selector => selector === ".compose-backing-field"} };
      const ranges = [{ startContainer: node, endContainer: node, startOffset: glyph.length,
        endOffset: 1 + glyph.length }];
      const read = (params = {}) => imports.js_code[rangesKey]({ inputType: "deleteContentBackward", ranges, ...params });
      assert.deepEqual(read(), [{startOffset: 1, endOffset: glyph.length + 1}]);
      assert.equal(read({isComposing: true}), ranges);
      assert.equal(read({inputType: "deleteWordBackward"}), ranges);
      assert.equal(read({inputType: "insertText"}), ranges);
      ranges[0].startOffset = 1;
      ranges[0].endOffset = 2;
      assert.deepEqual(read({inputType: "deleteContentForward"}), [{startOffset: 1, endOffset: glyph.length + 1}]);
      if (adapter === "WebKit") {
        ime.composing = true;
        assert.equal(read(), ranges);
        ime.composing = false;
      }
      node.parentElement.matches = () => false;
      assert.equal(read(), ranges);
    }
  });
}

test("leave unsnapped, intentional and unrelated ranges intact", () => {
  const { select, input, node } = blink();
  select(4, 4);
  assert.deepEqual(input(4, 4), [4, 4]);
  select(4, 3);
  select(3, 3); // ArrowLeft
  assert.deepEqual(input(3, 3), [3, 3]);
  select(4, 3);
  assert.deepEqual(input(3, 3, "insertText", {}), [3, 3]);
  select(4, 3);
  assert.deepEqual(input(1, 3), [1, 3]);
  node.data = "abcd";
  select(4, 3);
  assert.deepEqual(input(3, 3), [3, 3]);
});

test("multiline Shift and Enter checkpoints run before the next native input", async () => {
  const js = { [key]() {}, [rangesKey]: e => e.ranges, [frameKey]: () => 42 };
  protectTrailingNewline({ js_code: js });
  const listeners = {};
  const field = {
    matches: s => s === "div.compose-backing-field",
    addEventListener(type, handler, capture) {
      assert.equal(type, "keydown");
      listeners[capture ? "before" : "after"] = handler;
    },
  };
  const node = { nodeType: 3, data: "abc", length: 3, parentElement: field };
  js[key](null, node, 1, node, 1);
  const seen = [];
  function dispatch(props) {
    listeners.before({ currentTarget: field, key: "Enter", ...props });
    const id = js[frameKey](globalThis, () => seen.push("processed"));
    listeners.after();
    return id;
  }
  for (const opts of [{ key: "a" }, { ctrlKey: true }, { metaKey: true }, { isComposing: true },
    { key: "Shift", isComposing: true }, { key: "Shift", ctrlKey: true },
    { keyCode: 229 }, { defaultPrevented: true }]) {
    assert.equal(dispatch(opts), 42);
  }
  assert.equal(dispatch({}), 0);
  assert.equal(dispatch({ key: "Shift" }), 0);
  assert.equal(dispatch({ key: "Enter", shiftKey: true }), 0);
  assert.equal(js[frameKey](globalThis, () => {}), 42);
  assert.deepEqual(seen, []);
  await Promise.resolve();
  assert.deepEqual(seen, ["processed", "processed", "processed"]);
});

for (const engine of ["Blink", "WebKit"]) test(engine + " owns only its line-end marker and releases it on edit, blur or navigation", () => {
  const field = new EventTarget();
  field.matches = s => s === "div.compose-backing-field";
  const selection = {};
  const original = "文\u200b\n";
  const node = field.firstChild = {
    nodeType: 3, data: original, parentElement: field,
    get length() { return this.data.length; },
    appendData(text) { this.data += text; },
    deleteData(i, n) { this.data = this.data.slice(0, i) + this.data.slice(i + n); },
    getRootNode: () => ({ getSelection: () => selection }),
    ownerDocument: { createRange: () => ({
      setStart() {},
      setEnd(container, offset) { this.endContainer = container; this.endOffset = offset; },
    }) },
  };
  const js = {
    [rangesKey]: event => event.ranges,
    [key](s, anchor, start, focus, end) {
      // WebKit reports the correct selection even when the next target is stale.
      const actual = i => engine === "Blink" && i === node.length && node.data.endsWith("\n") ? i - 1 : i;
      Object.assign(s, { anchorNode: anchor, focusNode: focus, anchorOffset: actual(start),
        focusOffset: actual(end), isCollapsed: start === end });
    },
  };
  if (engine === "WebKit") protectComposition({ js_code: js }, null, { composing: false });
  else protectTrailingNewline({ js_code: js });
  const select = (a, b) => js[key](selection, node, a, node, b);
  select(3, 3);
  select(3, 3);
  assert.equal(selection.anchorOffset, 3);
  assert.equal(node.data, original + "\u200b");
  let prevented = false;
  const deleted = js[rangesKey]({
    inputType: "deleteContentForward", preventDefault() { prevented = true; },
    ranges: [{ startContainer: node, endContainer: node, startOffset: 3, endOffset: 4 }],
  });
  assert.deepEqual(deleted, []);
  assert(prevented);
  field.dispatchEvent(new Event("input"));
  assert.equal(node.data, original);
  select(3, 3);
  field.dispatchEvent(new Event("blur"));
  assert.equal(node.data, original);
  select(3, 3);
  select(0, 3);
  assert.equal(selection.focusOffset, 3);
  select(1, 1);
  assert.equal(node.data, original);
});

test("only Compose selection writes inside the composing field are skipped", () => {
  const { start, field, text, writes, set } = setup();
  const selection = {};
  const native = { matches: () => false };
  const args = [selection, text, 24, text, 24];
  start(native);
  set(...args);
  start(field);
  set(selection, text, 25, text, 25);
  set(selection, field, 0, field, 0);
  set(selection, text, 25, native, 0);
  assert.deepEqual(writes, [args, [selection, text, 25, native, 0]]);
});

for (const end of ["compositionend", "blur"]) {
  test(`selection sync resumes on ${end} and protects the next composition`, () => {
    const { start, field, text, writes, set } = setup();
    for (const n of [1, 2]) {
      start(field);
      set({}, text, 29, text, 29);
      assert.equal(writes.length, n - 1);
      field.dispatchEvent(new Event(end));
      set({}, text, 26, text, 26);
      assert.equal(writes.length, n);
    }
  });
}

function inputPage() {
  const frames = [];
  const doc = new EventTarget();
  doc.defaultView = new EventTarget();
  doc.hasFocus = () => true;
  doc.defaultView.requestAnimationFrame = cb => frames.push(cb);
  const input = trackInput(doc);
  const dispatch = (name, target, props = {}) => {
    const event = Object.assign(new Event(name), { composedPath: () => [target, doc] }, props);
    doc.dispatchEvent(event);
  };
  const focused = [];
  const root = {host:{}};
  const canvas = {tagName:"CANVAS", getRootNode:() => root};
  function field() {
    const element = new EventTarget();
    element.isConnected = true;
    element.getRootNode = () => root;
    element.focus = options => focused.push([element, options]);
    element.matches = selector => selector === ".compose-backing-field";
    return element;
  }
  function down(from) {
    root.activeElement = from;
    dispatch("pointerdown", canvas, { button: 0 });
    root.activeElement = canvas;
  }
  return {doc, down, dispatch, input, field, root, frames, focused, canvas};
}

test("recognize a new Enter even without CMP keyup, excluding repeats and non-Compose targets", () => {
  const {field, input, dispatch, canvas} = inputPage();
  const target = field();
  dispatch("keydown", target, {key:"Enter"});
  dispatch("keydown", target, {key:"Enter", repeat:true});
  dispatch("keydown", target, {key:"Shift"});
  dispatch("keydown", canvas, {key:"Enter"});
  assert.equal(input.enterSequence, 1);
  dispatch("keydown", target, {key:"Enter"});
  assert.equal(input.enterSequence, 2);
});

test("only the current composing target can end its session, including a blur inside a shadow root", () => {
  const {doc, input, field, dispatch} = inputPage();
  const first = field(), second = field();
  dispatch("compositionstart", first);
  dispatch("compositionstart", second);
  first.dispatchEvent(new Event("compositionend"));
  assert.equal(input.target, second);
  second.dispatchEvent(new Event("blur"));
  assert.equal(input.composing, false);
  dispatch("compositionstart", first);
  first.isConnected = false;
  assert.equal(input.composing, false);
  dispatch("compositionstart", second);
  doc.defaultView.dispatchEvent(new Event("blur"));
  assert.equal(input.composing, false);
});

test("a divider restores its own editor once even when a legacy callback repeats the request", () => {
  const {down, input, field, frames, focused} = inputPage();
  const a = field(), b = field();
  down(a);
  input.restoreCaret();
  down(b); // supersedes the earlier frame
  input.restoreCaret();
  input.restoreCaret();
  assert.equal(frames.length, 2);
  frames.forEach(fn => fn());
  assert.deepEqual(focused, [[b, {preventScroll:true}]]);
  input.restoreCaret();
  assert.equal(frames.length, 2);
});

test("skip caret recovery after focus changes, cancellations, collapse, or composition", () => {
  for (const reason of ["focus", "cancel", "removed", "composition", "window blur", "inactive"]) {
    const {doc, root, input, field, down, dispatch, canvas, frames, focused} = inputPage();
    const target = field();
    down(target);
    input.restoreCaret();
    switch (reason) {
      case "focus": root.activeElement = field(); break;
      case "cancel": dispatch("pointercancel", canvas); break;
      case "removed": target.isConnected = false; break;
      case "composition": dispatch("compositionstart", target); break;
      case "window blur": doc.defaultView.dispatchEvent(new Event("blur")); break;
      case "inactive": doc.hasFocus = () => false; break;
    }
    frames.forEach(fn => fn());
    assert.deepEqual(focused, [], reason);
  }
});

function selectionMock(fieldTag) {
  const field = {
    matches: s => s === ".compose-backing-field" || (fieldTag === "div" && s === "div.compose-backing-field") ||
      (fieldTag === "span" && s === "span.compose-backing-field"),
    childNodes: [],
  };
  const calls = [];
  // Mirrors Selection.setBaseAndExtent: child index for element nodes, character offset for text.
  const native = (selection, anchor, start, focus, end) => {
    for (const [node, offset] of [[anchor, start], [focus, end]]) {
      const limit = node.nodeType === 3 ? node.length : node.childNodes.length;
      if (offset < 0 || offset > limit) {
        const error = new Error(`There is no child at offset ${offset}.`);
        error.name = "IndexSizeError";
        throw error;
      }
    }
    calls.push([anchor, start, focus, end]);
    return "written";
  };
  return { field, calls, native };
}

for (const engine of ["Blink", "WebKit"]) {
  test(`${engine} skips stale selection writes on a <br> firstChild and recovers on the next caret`, () => {
    const { field, calls, native } = selectionMock(engine === "Blink" ? "div" : "span");
    const br = { nodeType: 1, childNodes: [], parentElement: field };
    const js = { [key]: native, [rangesKey]: e => e.ranges };
    if (engine === "Blink") protectTrailingNewline({ js_code: js });
    else protectComposition({ js_code: js }, null, { target: null, composing: false });
    const set = js[key];

    // Counterexample proving the unwrapped CMP import would throw IndexSizeError and kill the session.
    assert.throws(() => native({}, br, 0, br, 2), err => err.name === "IndexSizeError");
    assert.doesNotThrow(() => set({}, br, 0, br, 2));
    assert.doesNotThrow(() => set({}, br, 1, br, 1));
    assert.deepEqual(calls, []);

    // Next committed state writes a fresh text node and lands normally.
    const text = { nodeType: 3, data: "新", length: 1, parentElement: field };
    field.childNodes = [text];
    assert.doesNotThrow(() => set({}, text, 1, text, 1));
    assert.deepEqual(calls, [[text, 1, text, 1]]);
  });

  test(`${engine} skips non-collapsed stale ranges on shortened text and catches residual IndexSizeError`, () => {
    const { field, calls, native } = selectionMock(engine === "Blink" ? "div" : "span");
    const text = { nodeType: 3, data: "州", length: 1, parentElement: field };
    let failWithTypeError = false;
    const js = {
      [key](...args) {
        if (failWithTypeError) throw new TypeError("unrelated failure");
        // Simulate geometry changing between our check and the native call.
        if (args[2] === 7) {
          const error = new Error("The offset 7 is larger than the node's length (1).");
          error.name = "IndexSizeError";
          throw error;
        }
        return native(...args);
      },
      [rangesKey]: e => e.ranges,
    };
    if (engine === "Blink") protectTrailingNewline({ js_code: js });
    else protectComposition({ js_code: js }, null, { target: null, composing: false });
    const set = js[key];

    set({}, text, 0, text, 5);
    assert.deepEqual(calls, []);
    assert.doesNotThrow(() => set({}, text, 7, text, 7));
    assert.deepEqual(calls, []);

    // Negative and reversed-direction valid selections still work when inside bounds.
    set({}, text, 1, text, 0);
    assert.deepEqual(calls, [[text, 1, text, 0]]);

    // Non-IndexSizeError and non-field errors are never swallowed.
    const outside = { nodeType: 1, childNodes: [], matches: () => false, parentElement: null };
    assert.throws(() => set({}, outside, 0, outside, 2), err => err.name === "IndexSizeError");
    failWithTypeError = true;
    assert.throws(() => set({}, text, 0, text, 0), TypeError);
  });
}

