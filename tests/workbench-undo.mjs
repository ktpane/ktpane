// Optional forensic pass for the pinned Chrome build. Native class names are
// Blink implementation details. Keep heap contents in memory, emit counts only.
import assert from "node:assert/strict";

function retainedByUndo({snapshot:{meta},nodes,edges,strings}) {
  const nf = meta.node_fields, ef = meta.edge_fields;
  const type = nf.indexOf("type"), name = nf.indexOf("name"), count = nf.indexOf("edge_count");
  const edgeType = ef.indexOf("type"), to = ef.indexOf("to_node");
  const native = meta.node_types[type].indexOf("native"), weak = meta.edge_types[edgeType].indexOf("weak");
  assert(Math.min(name, count, to, native, weak) >= 0, "unexpected heap snapshot schema");
  const label = id => strings[nodes[id+name]];
  const starts = new Uint32Array(nodes.length/nf.length + 1);
  const held = new Set();
  for (let i=0, id=0; id<nodes.length; i++, id+=nf.length) {
    starts[i+1] = starts[i] + nodes[id+count]*ef.length;
    if (nodes[id+type]===native && label(id)==="blink::UndoStack") held.add(id);
  }
  assert.equal(starts.at(-1),edges.length);
  assert.equal(held.size,1,"expected one Blink editor");
  // Follow strong edges through history vectors and edit commands only.
  // In particular, never follow a document, parent or sibling from Text or BR.
  const totals = {steps:0,text:0,br:0};
  for (const id of held) {
    const kind = label(id);
    if (kind==="Text") { totals.text++; continue; }
    if (kind==="<br>") { totals.br++; continue; }
    if (kind==="blink::UndoStep") totals.steps++;
    const i = id/nf.length;
    for (let e=starts[i]; e<starts[i+1]; e+=ef.length) {
      const target = edges[e+to];
      if (edges[e+edgeType]===weak || nodes[target+type]!==native) continue;
      if (/^(Text|<br>|blink::UndoStep|blink::\w+Command|blink::HeapVectorBacking<.*>)$/.test(label(target))) {
        held.add(target);
      }
    }
  }
  return totals;
}

export async function undoNodes(cdp) {
  const chunks = [];
  const append = ({chunk})=>chunks.push(chunk);
  cdp.on("HeapProfiler.addHeapSnapshotChunk",append);
  try {
    await cdp.send("HeapProfiler.takeHeapSnapshot");
    return retainedByUndo(JSON.parse(chunks.join("")));
  } finally { cdp.off("HeapProfiler.addHeapSnapshotChunk",append); }
}

// A single editable div, no Compose, Wasm or suggestion overlay. Synchronize
// textContent like a controlled editor after a native insertion or deletion.
export async function nativeControl(browser) {
  const page = await browser.newPage();
  try {
    await page.setContent('<div contenteditable style="white-space:pre"></div>');
    await page.click("div");
    const cdp = await page.context().newCDPSession(page);
    const history = [];
    async function sample(phase) {
      await cdp.send("HeapProfiler.collectGarbage");
      await cdp.send("HeapProfiler.collectGarbage");
      const {nodes, jsEventListeners} = await cdp.send("Memory.getDOMCounters");
      history.push({phase,nodes,listeners:jsEventListeners,undo:await undoNodes(cdp)});
    }
    await page.evaluate(() => {
      const field = document.querySelector("div");
      field.addEventListener("input", () => {
        field.textContent = field.textContent;
        const caret = field.firstChild || field;
        getSelection().collapse(caret,caret.length || 0);
      });
    });
    for (let i=0; i<=680; i++) {
      if ([0,40,500,680].includes(i)) await sample(i);
      if (i===680) break;
      await page.keyboard.press("x");
      assert.equal(await page.textContent("div"),"x");
      await page.keyboard.press("Backspace");
      assert.equal(await page.textContent("div"),"");
    }
    await page.evaluate(()=>document.querySelector("div").blur());
    await sample("blur");
    await page.evaluate(()=>document.querySelector("div").remove());
    await sample("remove");
    const [before,short,full,end,blur,remove] = history;
    assert.deepEqual(short.undo,{steps:80,text:80,br:40});
    assert.deepEqual(full.undo,{steps:1000,text:1000,br:500});
    assert.equal(full.nodes-before.nodes,1500);
    assert.equal(end.nodes,full.nodes);
    assert.deepEqual(end.undo,full.undo);
    assert.deepEqual(blur.undo,end.undo);
    assert.deepEqual(remove.undo,{steps:0,text:0,br:0});
    assert(remove.nodes<=before.nodes);
    return history;
  } finally { await page.close(); }
}
