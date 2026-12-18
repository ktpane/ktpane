import assert from "node:assert/strict";
import { test } from "node:test";
import { protectComposition, protectTrailingNewline } from "../runtime/web/compose-ime.mjs";

const key = "androidx.compose.ui.platform.setBaseAndExtent_$external_fun";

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
  const rangesKey = "androidx.compose.ui.platform.getTargetRanges_$external_fun";
  const imports = { js_code: { [key]: () => {}, [rangesKey]: event => event.ranges } };
  protectTrailingNewline(imports);
  const actual = { isCollapsed: true };
  const node = {
    nodeType: 3, data: "abc\n", length: 4,
    parentElement: { matches: selector => selector === "div.compose-backing-field" },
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
