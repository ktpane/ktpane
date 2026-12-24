// G6-01..G6-04, G5-06: PaneScrollArea, readingAnchor/restoreAnchor, PaneCarousel, images/viewer, avatars.
// Converged ARIA polling (~455ms mirror flush cycle in headless software rendering), never single-shot after short sleep.
import assert from "node:assert/strict";
import {execFileSync} from "node:child_process";
import os from "node:os";
import path from "node:path";
import zlib from "node:zlib";
import {createRequire} from "node:module";
const {chromium} = createRequire(import.meta.url)("playwright");
const url = new URL(process.argv[2]);
assert.match(url.origin, /^http:\/\/127\.0\.0\.1:\d+$/);
const ONLY = (process.env.MS_ONLY || "").split(",").map(s => s.trim()).filter(Boolean);
const runPart = name => ONLY.length === 0 || ONLY.includes(name);

// --- Minimal solid RGB PNG encoder ---
const crcTable = new Uint32Array(256).map((_, n) => {
  let c = n;
  for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
  return c >>> 0;
});
function crc32(buf) {
  let c = 0xffffffff;
  for (const b of buf) c = crcTable[(c ^ b) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}
function chunk(type, data) {
  const len = Buffer.alloc(4);
  len.writeUInt32BE(data.length);
  const td = Buffer.concat([Buffer.from(type, "ascii"), data]);
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(crc32(td));
  return Buffer.concat([len, td, crc]);
}
function solidPng(w, h, [r, g, b]) {
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(w, 0);
  ihdr.writeUInt32BE(h, 4);
  ihdr[8] = 8; ihdr[9] = 2;
  const raw = Buffer.alloc((w * 3 + 1) * h);
  for (let y = 0; y < h; y++) {
    const row = y * (w * 3 + 1);
    raw[row] = 0;
    for (let x = 0; x < w; x++) {
      raw[row + 1 + x * 3] = r;
      raw[row + 2 + x * 3] = g;
      raw[row + 3 + x * 3] = b;
    }
  }
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk("IHDR", ihdr), chunk("IDAT", zlib.deflateSync(raw)), chunk("IEND", Buffer.alloc(0)),
  ]);
}
const BLUE = solidPng(64, 64, [32, 72, 224]);
const RED = solidPng(64, 64, [224, 32, 32]);
const BAD = Buffer.from("this is definitely not a valid png payload", "utf8");

const browser = await chromium.launch();
const hits = {};
let shotSeq = 0;
try {
  const ctx = await browser.newContext({viewport: {width: 1280, height: 900}});
  const page = await ctx.newPage();
  page.setDefaultTimeout(8000);
  const errors = [];
  page.on("pageerror", e => errors.push(e.message));

  const counters = {flaky: 0, crossImg: 0, crossAv: 0, slowRed: 0, avSlowRed: 0, fastBlue: 0};
  let flakyMode = "bad";

  await page.route("**/*", async r => {
    const u = new URL(r.request().url());
    const pngHeaders = {"content-type": "image/png", "access-control-allow-origin": "*"};
    const fulfillPng = async body => {
      try { await r.fulfill({status: 200, headers: pngHeaders, body}); } catch (_) {}
    };
    if (u.origin === "https://media.invalid") {
      if (u.pathname === "/pic.png") { counters.crossImg++; return fulfillPng(BLUE); }
      if (u.pathname === "/av-denied.png") { counters.crossAv++; return fulfillPng(BLUE); }
      return fulfillPng(BAD);
    }
    if (u.origin !== url.origin) return r.abort();
    if (!u.pathname.startsWith("/img/")) return r.continue();
    switch (u.pathname) {
      case "/img/ok-blue.png":
      case "/img/fast-blue.png":
      case "/img/view-one.png":
      case "/img/av-fast-blue.png":
        if (u.pathname === "/img/fast-blue.png") counters.fastBlue++;
        return fulfillPng(BLUE);
      case "/img/view-two.png":
        return fulfillPng(RED);
      case "/img/flaky.png":
        counters.flaky++;
        return fulfillPng(flakyMode === "bad" ? BAD : BLUE);
      case "/img/av-bad.png":
        return fulfillPng(BAD);
      case "/img/slow-red.png":
        counters.slowRed++;
        await new Promise(res => setTimeout(res, 1200));
        return fulfillPng(RED);
      case "/img/av-slow-red.png":
        counters.avSlowRed++;
        await new Promise(res => setTimeout(res, 900));
        return fulfillPng(RED);
      default:
        return fulfillPng(BAD);
    }
  });
  await page.routeWebSocket("ws://**/*", ws => ws.close());

  const tree = () => page.locator("body").ariaSnapshot();
  const roleCount = (role, name) => page.getByRole(role, name === undefined ? {} : {name, exact: true}).count();
  const hasText = async s => (await page.getByText(s, {exact: true}).count()) > 0;
  const until = async (re, label, tries = 200) => {
    for (let i = 0; i < tries; i++) {
      const s = await tree();
      if (re.test(s)) return s;
      await page.waitForTimeout(50);
    }
    throw Error("until failed " + label + " " + re + "\nlast: " + (await tree()).slice(0, 1200));
  };
  const untilCond = async (fn, label, tries = 200) => {
    for (let i = 0; i < tries; i++) {
      const v = await fn();
      if (v) return v;
      await page.waitForTimeout(50);
    }
    throw Error("untilCond failed " + label);
  };
  const untilText = async (s, present, label, tries = 200) => {
    for (let i = 0; i < tries; i++) {
      if ((await hasText(s)) === present) return;
      await page.waitForTimeout(50);
    }
    throw Error("untilText failed " + label + " " + s + " present=" + present);
  };
  const untilRoleCount = async (role, name, n, label, tries = 200) => {
    for (let i = 0; i < tries; i++) {
      if ((await roleCount(role, name)) === n) return;
      await page.waitForTimeout(50);
    }
    throw Error(`untilRoleCount failed ${label}: ${role} "${name}" expected ${n}, got ${await roleCount(role, name)}`);
  };
  const untilDisabled = (name, disabled, label) =>
    untilCond(async () => (await page.getByRole("button", {name, exact: true}).first().isDisabled()) === disabled, label || `${name} disabled=${disabled}`);
  const clickAtBox = async b => {
    await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2);
    await page.waitForTimeout(60);
    await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2, {delay: 40});
    await page.waitForTimeout(80);
  };
  const clickRole = async (role, name) => {
    const b = await untilCond(async () => {
      const box = await page.getByRole(role, {name, exact: true}).first().boundingBox();
      return box && box.width > 0 ? box : false;
    }, `box for ${role} ${name}`);
    await clickAtBox(b);
  };
  // For controls that move while animating on hover (PaneAvatarGroup spread): settle position before clicking.
  const clickStable = async (role, name) => {
    const loc = page.getByRole(role, {name, exact: true}).first();
    let b = await loc.boundingBox();
    assert.ok(b, "box " + role + " " + name);
    await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2);
    for (let i = 0; i < 30; i++) {
      await page.waitForTimeout(100);
      const b2 = await loc.boundingBox();
      if (!b2) throw Error("element disappeared during clickStable " + name);
      if (Math.abs(b2.x - b.x) < 0.5 && Math.abs(b2.y - b.y) < 0.5) { b = b2; break; }
      b = b2;
      await page.mouse.move(b.x + b.width / 2, b.y + b.height / 2);
    }
    await page.mouse.click(b.x + b.width / 2, b.y + b.height / 2, {delay: 40});
    await page.waitForTimeout(80);
  };
  const boxOfText = (text, label) => untilCond(async () => {
    const b = await page.getByText(text, {exact: true}).first().boundingBox();
    return b ? b : false;
  }, label || "box of text " + text);
  const gotoScene = async (scene, markerRe) => {
    const u = new URL(url.href);
    u.search = "";
    if (scene) u.searchParams.set("scene", scene);
    await page.goto(u.href);
    await page.waitForFunction(() => window.ktpaneReady === true, null, {timeout: 20000});
    if (markerRe) await until(markerRe, "scene marker for " + (scene || "scroll"));
    else await page.waitForTimeout(300);
  };
  const centerColor = async (box, fx = 0.5, fy = 0.5) => {
    assert.ok(box && box.x >= 0 && box.y >= 0 && box.x + box.width <= 1280 && box.y + box.height <= 900,
      "screenshot clip inside viewport: " + JSON.stringify(box));
    const p = path.join(os.tmpdir(), `ktpane-reuse-${process.pid}-${shotSeq++}.png`);
    await page.screenshot({path: p, clip: box});
    const out = execFileSync("python3", ["-c",
      "import sys; from PIL import Image; im=Image.open(sys.argv[1]).convert('RGB'); print(im.getpixel((min(im.width-1,int(im.width*float(sys.argv[2]))), min(im.height-1,int(im.height*float(sys.argv[3]))))))",
      p, String(fx), String(fy)], {encoding: "utf8"});
    return out.trim().match(/\d+/g).map(Number);
  };
  const isBluePx = c => c[2] > 150 && c[0] < 90 && c[2] > c[0] + 80;
  const isGreenPx = c => c[1] > 130 && c[0] < 100 && c[2] < 130;
  const isMagentaPx = c => c[0] > 180 && c[1] < 90 && c[2] > 120;
  const isRedPx = c => c[0] > 170 && c[1] < 90 && c[2] < 90;
  const imgColorPoll = (name, pred, label) => untilCond(async () => {
    const b = await page.getByRole("img", {name, exact: true}).first().boundingBox();
    if (!b) return false;
    const c = await centerColor(b);
    return pred(c) ? c : false;
  }, label || `${name} center pixel predicate`);
  let indicatorSelectedAttr = null;
  const radioSelected = async label => {
    const r = page.getByRole("radio", {name: label, exact: true});
    if (!indicatorSelectedAttr) {
      indicatorSelectedAttr = (await r.getAttribute("aria-checked")) !== null ? "aria-checked" : "aria-selected";
    }
    return r.getAttribute(indicatorSelectedAttr);
  };

  // ========== 1. ScrollScene: independent columns, Dp.Unspecified, empty pass-through, Tab order ==========
  if (runPart("scroll")) {
    await gotoScene("", /ls=\d+\/\d+ rs=/);
    await clickRole("button", "左滚区前置");
    const lsBox0 = await page.locator('[aria-label="左滚动区"]').first().boundingBox();
    assert.ok(lsBox0 && lsBox0.height > 100, "left scroll area has measurable box");
    await page.keyboard.press("Tab");
    await page.waitForTimeout(100);
    await page.keyboard.press("End");
    await until(/ls=(\d+)\/\1\b/, "left column End scrolls left to max");
    const lsMaxMatch = (await tree()).match(/ls=(\d+)\/(\d+) rs=(\d+)\/(\d+)/);
    assert.ok(Number(lsMaxMatch[2]) > 0 && lsMaxMatch[1] === lsMaxMatch[2] && lsMaxMatch[3] === "0",
      "left scrolled to max and right stayed at 0: " + lsMaxMatch[0]);
    const lsBox1 = await page.locator('[aria-label="左滚动区"]').first().boundingBox();
    assert.ok(Math.abs(lsBox0.width - lsBox1.width) <= 1 && Math.abs(lsBox0.height - lsBox1.height) <= 1,
      "left scroll area outer box unchanged by focus ring");
    await page.keyboard.press("Home");
    await until(/ls=0\/\d+ rs=0\/\d+/, "left Home returns left to 0, right still 0");
    await page.keyboard.press("ArrowDown");
    await until(/ls=[1-9]\d*\/\d+/, "ArrowDown scrolls left partially");
    await page.keyboard.press("Home");
    await until(/ls=0\/\d+/, "left reset to 0");

    await page.keyboard.press("Tab");
    await page.waitForTimeout(120);
    await page.keyboard.press("End");
    await until(/rs=(\d+)\/\1\b/, "right column End scrolls right to max");
    assert.match(await tree(), /ls=0\/\d+ rs=[1-9]\d*\//, "right scrolled independently while left stayed at 0");

    await page.keyboard.press("Tab");
    await page.waitForTimeout(150);
    const okBeforeEmpty = Number((await tree()).match(/outerKeys=(\d+)/)[1]);
    await page.keyboard.press("End");
    await page.keyboard.press("PageDown");
    await page.keyboard.press("ArrowDown");
    await page.waitForTimeout(1200); // >2 ARIA flush cycles before negative/no-scroll check
    const sEmpty = await tree();
    assert.equal(Number(sEmpty.match(/outerKeys=(\d+)/)[1]), okBeforeEmpty + 3, "empty PaneScrollArea lets End/PageDown/ArrowDown bubble (outerKeys +3)");
    assert.match(sEmpty, /es=0\/0\b/, "empty scroll state stays 0/0 without crash");

    await page.keyboard.press("Tab");
    await page.waitForTimeout(150);
    const fillBox = await page.locator('[aria-label="自适应滚动区"]').first().boundingBox();
    assert.ok(fillBox && Math.abs(fillBox.height - 110) <= 3,
      "Dp.Unspecified scroll area fills parent remaining height (110dp ~110px), got " + (fillBox && fillBox.height));
    await page.keyboard.press("End");
    await until(/fill=(\d+)\/\1\b/, "unspecified-height scroll area keyboard End scrolls");
    await page.keyboard.press("Tab");
    await page.waitForTimeout(150);
    await page.keyboard.press("Enter");
    await until(/\btail=1\b/, "Tab after scroll areas lands on tail button (focus order preserved)");
    hits.scrollAreasIndependentEmptyAndSizing = 1;
  }

  // ========== 2. AnchorScene ==========
  if (runPart("anchor")) {
    await gotoScene("anchor", /aKey=none aOff=-1/);
    await clickRole("button", "滚到中段");
    await until(/first=15:12\b/, "scrollToItem(15, 12) applied to list state");
    await clickRole("button", "记录锚点");
    await until(/aKey=行16 aOff=28 aIdx=16 rowsN=40 ancInRows=true\b/, "readingAnchor skips clipped 行15 and anchors first fully visible 行16 (offset 28, index 16)");
    const ak = "行16";
    const y0 = (await boxOfText(ak)).y;
    await clickRole("button", "前插20项");
    await until(/rowsN=60\b/, "prepended 20 rows reflected in model");
    await clickRole("button", "恢复锚点");
    await until(/\brc=1\b/, "anchor restore #1 executed");
    const bAfterInsert = await untilCond(async () => {
      const b = await page.getByText(ak, {exact: true}).first().boundingBox();
      return b && Math.abs(b.y - y0) <= 2 ? b : false;
    }, `same key ${ak} restored to identical viewport y after prepending 20 rows (y0=${y0})`);
    hits.anchorPrependYDelta = Math.round(Math.abs(bAfterInsert.y - y0) * 10) / 10;
    hits.anchorPrependSameKeyOffset = 1;

    // Remove anchor key -> restore falls back to preferred surviving neighbour.
    await clickRole("button", "记录锚点");
    await until(/aKey=行16 aOff=\d+ aIdx=36 rowsN=60 ancInRows=true\b/, "anchor re-recorded on 行16 (now model index 36)");
    await clickRole("button", "删锚点键");
    await until(/rowsN=59 ancInRows=false\b/, "anchor key 行16 removed from model (rowsN 59, ancInRows=false)");
    await clickRole("button", "滚到顶部");
    await until(/first=0:0\b/, "scrolled back to list top");
    await untilText(ak, false, `removed key ${ak} neither in model nor composed at top`);
    await clickRole("button", "恢复锚点");
    await until(/\brc=2\b/, "anchor restore #2 executed after deleting anchor key");
    // Wait until visible row geometry settles, then inspect landing row.
    let rowBoxes = [], prevSig = "";
    for (let k = 0; k < 40; k++) {
      const cur = [];
      for (let i = 0; i < 60; i++) {
        const t = (i < 20 ? "新" : "行") + String(i < 20 ? i : i - 20).padStart(2, "0");
        const loc = page.getByText(t, {exact: true});
        if (await loc.count()) {
          const b = await loc.first().boundingBox();
          if (b) cur.push({t, y: b.y});
        }
      }
      const sig = cur.map(r => r.t + ":" + Math.round(r.y)).join(",");
      if (sig && sig === prevSig) { rowBoxes = cur; break; }
      prevSig = sig;
      rowBoxes = cur;
      await page.waitForTimeout(150);
    }
    assert.ok(rowBoxes.length > 3, "list rows composed after neighbour fallback restore: " + JSON.stringify(rowBoxes));
    const landed = rowBoxes.find(r => Math.abs(r.y - y0) <= 2);
    assert.ok(landed && landed.t !== ak, "surviving neighbour row restored to anchor y position: " + JSON.stringify({landed, ak, y0, rowBoxes}));
    assert.ok(!rowBoxes.some(r => r.t === ak), `removed key ${ak} is not resurrected by restore`);
    assert.equal(landed.t, "行17", "neighbours tie-break prefers higher index (abs(index-16)=1 -> 行17 before 行15): " + JSON.stringify(rowBoxes));
    hits.anchorRemovedKeyNeighbourFallback = landed.t;

    // Page switch away and back: external anchor restores reading position.
    await clickRole("button", "滚到顶部");
    await until(/first=0:0\b/, "top before page round-trip");
    await untilText("新00", true, "新00 composed at top");
    await clickRole("button", "记录锚点");
    const sTopAnchor = await until(/aKey=\S+ aOff=0 aIdx=0 rowsN=59 ancInRows=true/, "recorded top row anchor");
    const curAnchorKey = sTopAnchor.match(/aKey=(\S+) aOff=/)[1];
    const yAnchorPage = (await boxOfText(curAnchorKey)).y;
    await clickRole("button", "切到详情页");
    await until(/page=1\b/, "page state switched to detail");
    await untilText("详情页占位内容", true, "switched to detail page");
    await clickRole("button", "返回列表页");
    await until(/page=0\b/, "page state back to list");
    await untilText("详情页占位内容", false, "detail placeholder removed on return");
    await boxOfText("新00", "list recomposed after page return");
    await clickRole("button", "恢复锚点");
    await until(/\brc=3\b/, "anchor restore #3 executed after page round-trip");
    await untilCond(async () => {
      const b = await page.getByText(curAnchorKey, {exact: true}).first().boundingBox();
      return b && Math.abs(b.y - yAnchorPage) <= 2 ? b : false;
    }, `page round-trip restores key ${curAnchorKey} to same y (${yAnchorPage})`);
    hits.anchorPageSwitchKey = curAnchorKey;
    hits.anchorPageSwitchRoundTrip = 1;
  }

  // ========== 3. Carousel ==========
  if (runPart("carousel")) {
    await gotoScene("carousel-bounds", /cb cur=\d+ count=/);
    await untilRoleCount("radio", undefined, 5, "count=5 renders all 5 indicator radios (limit 7)");
    await untilDisabled("主上一页", true, "prev disabled at first non-loop page");
    await untilDisabled("主下一页", false, "next enabled at first page");
    await untilDisabled("单上一页", true, "count=1 prev disabled");
    await untilDisabled("单下一页", true, "count=1 next disabled");
    await clickRole("button", "单上一页");
    await page.waitForTimeout(1200); // >2 ARIA flush cycles for negative callback check
    assert.match(await tree(), /\bsingle=0\b/, "disabled single-page prev click never invokes onSelect");
    hits.carouselSinglePageDisabled = 1;

    // Deterministic track focus: click the ALREADY ACTIVE indicator radio (focus.requestFocus(), select(current) -> no emit).
    await clickRole("radio", "1 / 5");
    const sB0 = await until(/cb cur=0 count=5 loop=false accept=true req=0 last=-1\b/, "initial bounds state with track focused via active radio");
    const req0 = Number(sB0.match(/req=(\d+)/)[1]);
    await page.keyboard.press("ArrowLeft");
    await page.keyboard.press("Home");
    await page.keyboard.press("ArrowRight"); // known valid move flushes FIFO event queue
    const sB1 = await until(new RegExp("cb cur=1 count=5 loop=false accept=true req=" + (req0 + 1) + " last=1\\b"),
      "non-loop first page ArrowLeft/Home do not emit onSelect; subsequent single ArrowRight emits exactly once");
    assert.equal(Number(sB1.match(/req=(\d+)/)[1]), req0 + 1);
    hits.carouselNonLoopFirstBoundaryNoWrap = 1;

    await page.keyboard.press("End");
    await until(new RegExp("cb cur=4 count=5 loop=false accept=true req=" + (req0 + 2) + " last=4\\b"), "End jumps from cur=1 to last index 4");
    await untilDisabled("主下一页", true, "next disabled at last non-loop page");
    const sLastBefore = await tree();
    const reqEnd = Number(sLastBefore.match(/req=(\d+)/)[1]);
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("End");
    await page.keyboard.press("ArrowRight");
    await page.keyboard.press("ArrowLeft"); // valid move from 4 to 3 flushes boundary keys
    const sBEnd = await until(new RegExp("cb cur=3 count=5 loop=false accept=true req=" + (reqEnd + 1) + " last=3\\b"),
      "non-loop last page ArrowRight/End do not wrap or re-emit; following ArrowLeft moves exactly once to 3");
    assert.equal(Number(sBEnd.match(/req=(\d+)/)[1]), reqEnd + 1);
    hits.carouselNonLoopLastBoundaryNoWrap = 1;

    await clickRole("radio", "2 / 5");
    await until(new RegExp("cb cur=1 count=5 .*req=" + (reqEnd + 2) + " last=1\\b"), "indicator 2 / 5 click jumps to raw index 1");
    await untilCond(async () => (await radioSelected("2 / 5")) === "true", "active indicator radio selected=true");
    assert.equal(await radioSelected("1 / 5"), "false", "inactive indicator radio selected=false");
    hits.carouselIndicatorSelectedAttr = indicatorSelectedAttr;
    hits.carouselIndicatorClickAndAriaChecked = 1;

    // Loop wrap forward & backward (indicator click also focuses track).
    await clickRole("button", "开循环");
    await until(/cb cur=1 count=5 loop=true/, "loop=true state active");
    await clickRole("radio", "5 / 5");
    await until(/cb cur=4 count=5 loop=true/, "on loop page 5 with track focused");
    await page.keyboard.press("ArrowRight");
    await until(/cb cur=0 count=5 loop=true/, "loop ArrowRight from last wraps to index 0");
    await page.keyboard.press("ArrowLeft");
    await until(/cb cur=4 count=5 loop=true/, "loop ArrowLeft from first wraps to last index 4");
    await clickRole("button", "关循环");
    await until(/cb cur=4 count=5 loop=false/, "loop=false restored");
    hits.carouselLoopWrap = 1;

    // Controlled rejection: emits exact requests, keeps cur=0, snaps back to page 0.
    await clickRole("button", "设为第0页");
    await until(/cb cur=0 count=5/, "cur set to 0 before reject mode");
    await clickRole("button", "拒收模式");
    await clickRole("radio", "1 / 5"); // after external toggle click, refocus track via active radio (next == current -> no emit)
    const sRejStart = await until(/cb cur=0 count=5 loop=false accept=false req=\d+ last=\d+\b/, "reject mode active with track focused");
    const reqStart = Number(sRejStart.match(/req=(\d+)/)[1]);
    await page.keyboard.press("ArrowRight");
    await clickRole("button", "主下一页");
    await until(new RegExp("cb cur=0 count=5 loop=false accept=false req=" + (reqStart + 2) + " last=1\\b"),
      "reject mode emits 2 onSelect requests (ArrowRight + next arrow) while cur stays 0");
    await page.waitForTimeout(1000); // pager tween + rebase scrollToPage(anchor)
    await untilText("页面正文0", true, "controlled reject stays on page正文0 after snap back");
    await untilText("页面正文1", false, "rejected page 1 not left visible after snap back");
    assert.match(await tree(), /cb cur=0 count=5 loop=false accept=false/);
    await clickRole("button", "开接收");
    await until(/cb cur=0 count=5 loop=false accept=true/, "accept=true restored");
    hits.carouselControlledRejectSnapBack = 1;

    // Rapid successive page turns settle at controlled current (track already focused from 主下一页 click? re-focus deterministically).
    await clickRole("radio", "1 / 5"); // cur is 0 -> active radio focuses track with zero emit
    const sR0 = await until(/cb cur=0 count=5 loop=false accept=true req=\d+ last=\d+\b/, "track focused at cur=0 before rapid keys");
    const reqBase = Number(sR0.match(/req=(\d+)/)[1]);
    for (let i = 0; i < 3; i++) {
      await page.keyboard.press("ArrowRight");
      await page.waitForTimeout(80);
    }
    await until(new RegExp("cb cur=3 count=5 loop=false accept=true req=" + (reqBase + 3) + " last=3\\b"), "3 rapid ArrowRight from 0 settle cur=3 with exactly 3 emits", 160);
    await untilText("页面正文3", true, "page 3 content visible after rapid turns");
    await untilText("页面正文1", false, "intermediate page 1 semantics cleared");
    await untilText("页面正文2", false, "intermediate page 2 semantics cleared");
    hits.carouselRapidTurnsSettleControlled = 1;

    // Shrink count with caller clamp (cur=3 -> count=3 clamps cur to 2).
    await clickRole("button", "缩减页数到3并夹紧");
    await until(/cb cur=2 count=3\b/, "shrinking count clamps cur 3->2 and count->3");
    await untilRoleCount("radio", undefined, 3, "indicator count shrinks to 3");
    await untilRoleCount("radio", "3 / 3", 1, "indicator 3 / 3 present");
    await untilRoleCount("radio", "4 / 5", 0, "indicator 4 / 5 removed");
    await untilText("页面正文2", true, "clamped page 2 content shown");
    hits.carouselShrinkClamped = 1;

    // Wide 7-indicator window on 40 pages.
    await gotoScene("carousel-wide", /wide cur=/);
    await untilRoleCount("radio", undefined, 7, "wide 40-page carousel shows 7 indicator radios");
    await clickRole("radio", "1 / 40"); // active indicator -> focus track without changing cur/calls
    await until(/wide cur=0 calls=0\b/, "track focused at cur=0 calls=0");
    await page.keyboard.press("End");
    await until(/wide cur=39 calls=1\b/, "End on wide carousel moves to index 39");
    await untilRoleCount("radio", undefined, 7, "still 7 radios at end of 40");
    await untilRoleCount("radio", "34 / 40", 1, "window starts at 34 / 40 at current=39");
    await untilRoleCount("radio", "33 / 40", 0, "33 / 40 outside end window");
    await clickRole("radio", "35 / 40");
    await until(/wide cur=34 calls=2\b/, "clicking 35 / 40 selects 0-based index 34");
    hits.carouselWide7IndicatorWindow = 1;

    // Compact 5-indicator window on 40 pages.
    await gotoScene("carousel-compact", /compact cur=/);
    await untilRoleCount("radio", undefined, 5, "compact (<340.dp) 40-page carousel shows 5 indicator radios");
    await untilRoleCount("radio", "1 / 40", 1, "compact initial window includes 1 / 40");
    await clickRole("radio", "5 / 40");
    await until(/compact cur=4 calls=1\b/, "compact indicator 5 / 40 selects index 4");
    await untilRoleCount("radio", undefined, 5, "compact still renders 5 radios");
    await untilRoleCount("radio", "3 / 40", 1, "compact window follows current=4 to start at 3 / 40");
    await untilRoleCount("radio", "1 / 40", 0, "1 / 40 scrolled out of compact window");
    hits.carouselCompact5IndicatorWindow = 1;

    // RTL key direction mapping (ArrowLeft advances logical index).
    await gotoScene("carousel-rtl", /rtl cur=/);
    await clickRole("radio", "1 / 5");
    await until(/rtl cur=0 calls=0\b/, "RTL track focused via active radio 1 / 5");
    await page.keyboard.press("ArrowLeft");
    await until(/rtl cur=1 calls=1\b/, "RTL ArrowLeft advances logical index to 1");
    await page.keyboard.press("ArrowLeft");
    await until(/rtl cur=2 calls=2\b/, "RTL ArrowLeft advances logical index to 2");
    await page.keyboard.press("ArrowRight");
    await until(/rtl cur=1 calls=3\b/, "RTL ArrowRight moves logical index backward to 1");
    hits.carouselRtlArrowMapping = 1;

    // Pointer drag paging on horizontal track.
    await gotoScene("carousel-drag", /drag cur=/);
    await untilText("拖页内容0", true, "page 0 content rendered before drag");
    const pageTextBox = await boxOfText("拖页内容0", "carousel page text box for drag");
    const cy = pageTextBox.y + pageTextBox.height / 2;
    await page.mouse.move(pageTextBox.x + pageTextBox.width / 2 + 80, cy);
    await page.mouse.down();
    for (let s = 1; s <= 10; s++) {
      await page.mouse.move(pageTextBox.x + pageTextBox.width / 2 + 80 - s * 22, cy);
      await page.waitForTimeout(25);
    }
    await page.waitForTimeout(60);
    await page.mouse.up();
    await until(/drag cur=1 calls=1\b/, "leftward mouse drag advances carousel to index 1", 200);
    await untilText("拖页内容1", true, "page 1 text composed after drag");
    await page.waitForTimeout(600);
    const box1 = await boxOfText("拖页内容1", "page 1 box for return drag");
    const cy1 = box1.y + box1.height / 2;
    await page.mouse.move(box1.x + box1.width / 2 - 60, cy1);
    await page.mouse.down();
    for (let s = 1; s <= 10; s++) {
      await page.mouse.move(box1.x + box1.width / 2 - 60 + s * 22, cy1);
      await page.waitForTimeout(25);
    }
    await page.waitForTimeout(60);
    await page.mouse.up();
    await until(/drag cur=0 calls=2\b/, "rightward mouse drag returns carousel to index 0", 200);
    hits.carouselMouseDragPaging = 1;

    // Invalid constructor args on isolated pages -> require failure surfaced.
    const badPage = await ctx.newPage();
    const badLogs = [];
    badPage.on("pageerror", e => badLogs.push("pageerror:" + e.message));
    badPage.on("console", m => { if (m.type() === "error") badLogs.push("console:" + m.text()); });
    await badPage.route("**/*", r => new URL(r.request().url()).origin === url.origin ? r.continue() : r.abort());
    await badPage.routeWebSocket("ws://**/*", ws => ws.close());
    for (const [scene, label] of [["carousel-bad-zero", "count=0 carousel must throw require failure"],
                                  ["carousel-bad-index", "out-of-range current carousel must throw require failure"]]) {
      badLogs.length = 0;
      await badPage.goto(new URL(url.href).origin + "/?scene=" + scene);
      for (let i = 0; i < 200 && badLogs.length === 0; i++) await badPage.waitForTimeout(75);
      assert.ok(badLogs.length > 0, label + " (got 0 errors)");
      hits[scene === "carousel-bad-zero" ? "carouselInvalidCountZeroError" : "carouselInvalidIndexError"] = badLogs[0].slice(0, 140);
    }
    await badPage.close();
  }

  // ========== 4. Images & PaneImageViewer ==========
  if (runPart("media")) {
    await gotoScene("media", /im crossOrigins= race=\/img\/fast-blue\.png viewer=/);
    await untilCond(() => roleCount("button", "重新加载").then(n => n === 2), "expected 2 initial 重新加载 buttons (flaky + unauthorized cross-origin)");
    assert.equal(counters.crossImg, 0, "unauthorized remote origin performs 0 network fetches");
    assert.ok(counters.flaky >= 1, "flaky broken image actually fetched bytes");
    assert.equal(await roleCount("img", "易损插图"), 0, "failed image renders no bitmap Image node");
    await imgColorPoll("正常蓝插图", isBluePx, "normal blue image decoded and painted blue pixel");
    hits.resourceImageLoadedAndUnauthorizedZeroFetch = 1;

    // Wrong-origin allowlist still 0 fetch; correct origin allows exactly 1 fetch and recovers.
    await clickRole("button", "错源授权");
    await until(/im crossOrigins=https:\/\/other\.invalid race=/, "wrong origin allowlist applied in state");
    await page.waitForTimeout(1200); // >2 ARIA cycles; verify zero network side effects
    assert.equal(counters.crossImg, 0, "different allowedOrigins entry still blocks fetch (0 network)");
    await clickRole("button", "正确源授权");
    await until(/im crossOrigins=https:\/\/media\.invalid race=/, "correct origin allowlist applied in state");
    await untilCond(() => Promise.resolve(counters.crossImg === 1), "authorized origin triggers exactly 1 fetch");
    await imgColorPoll("跨源插图", isBluePx, "cross-origin fetched image paints blue");
    await page.waitForTimeout(800);
    assert.equal(counters.crossImg, 1, "cross-origin image not refetched in a loop (still 1 fetch)");
    hits.resourceImageOriginAllowlistRecovery = 1;

    // Broken bytes -> reload button -> fix server bytes -> retry re-fetches & recovers.
    await untilRoleCount("button", "重新加载", 1, "only flaky image still shows 重新加载");
    flakyMode = "good";
    await clickRole("button", "重新加载");
    await imgColorPoll("易损插图", isBluePx, "flaky image recovered and painted blue after retry");
    assert.ok(counters.flaky >= 2, "retry performed a new fetch (flaky count=" + counters.flaky + ")");
    await untilRoleCount("button", "重新加载", 0, "no reload buttons remain after all images loaded");
    hits.resourceImageCorruptRetryRecovers = 1;

    // Slow-red race: switch to slow red, then immediately to fast blue -> late slow red never overwrites blue.
    await clickRole("button", "切到慢红");
    await until(/race=\/img\/slow-red\.png viewer=/, "race source switched to slow-red");
    await untilCond(() => Promise.resolve(counters.slowRed >= 1), "slow red request dispatched");
    await clickRole("button", "切到快蓝");
    await until(/race=\/img\/fast-blue\.png viewer=/, "race source switched back to fast-blue");
    await page.waitForTimeout(1800); // well past the 1200ms slow red delay + fade
    const raceColor = await imgColorPoll("竞态插图", isBluePx, "late slow red response must not overwrite fast blue");
    hits.resourceImageRaceFinalBlue = raceColor.join(",");
    hits.resourceImageSlowOverwriteBlocked = 1;

    // PaneImageViewer with exact onIndexChange (idxC) and onDismissRequest (dis) counters.
    await clickRole("button", "打开查看器");
    await until(/viewer=true\/0 idxC=0 dis=0 trig=true\b/, "viewer opens at index 0 without onIndexChange");
    await untilText("100%", true, "viewer opens at 100% zoom");
    await untilDisabled("缩小", true, "zoom-out disabled at 100%");
    await page.waitForTimeout(300); // LaunchedEffect focus.requestFocus() on Column
    await page.keyboard.press("ArrowLeft");
    await page.keyboard.press("ArrowLeft");
    await page.keyboard.press("ArrowRight"); // one valid move flushes prior keys
    await until(/viewer=true\/1 idxC=1 dis=0\b/, "ArrowLeft at first item (loop=false) never calls onIndexChange; ArrowRight advances once to 1");
    hits.imageViewerFirstPageBoundaryNoCallback = 1;

    await clickRole("button", "放大");
    await untilText("150%", true, "zoom in to 150%");
    await untilDisabled("缩小", false, "zoom-out enabled at 150%");
    await clickRole("button", "150%"); // percentage button displays current zoom and resets to 1f on click
    await untilRoleCount("button", "100%", 1, "current-zoom percentage button resets zoom to 100%");
    await untilDisabled("缩小", true, "zoom-out disabled again after 100% reset");
    await clickRole("button", "放大");
    await untilText("150%", true, "zoomed to 150% again before ArrowLeft");
    await page.keyboard.press("ArrowLeft"); // focus on 放大 stays inside Column onPreviewKeyEvent chain
    await until(/viewer=true\/0 idxC=2 dis=0\b/, "ArrowLeft after 放大 moves viewer back to index 0 (Column onPreviewKeyEvent)");
    await untilText("100%", true, "zoom resets to 100% after index change");
    hits.imageViewerZoomResetAndArrows = 1;

    await clickRole("button", "放大");
    await untilText("150%", true, "zoomed to 150% before 下一张");
    await clickRole("button", "下一张");
    await until(/viewer=true\/1 idxC=3 dis=0\b/, "下一张 moves viewer index to 1");
    await untilText("100%", true, "zoom resets to 100% on next picture");
    await untilDisabled("缩小", true, "zoom-out disabled after index reset to 1f");
    await untilDisabled("下一张", true, "next disabled at last item (loop=false)");
    // 下一张 disabling itself drops focus out of the Column chain; Esc still dismisses via Dialog exactly once.
    await page.keyboard.press("Escape");
    await until(/viewer=false\/1 idxC=3 dis=1\b/, "Esc closes image viewer and increments dismissCalls exactly once");
    await untilRoleCount("button", "关闭图片", 0, "viewer dialog closed");
    assert.deepEqual(errors, [], "no page errors during viewer interactions: " + JSON.stringify(errors));
    await page.keyboard.press("Enter"); // fires only if focus returned to 打开查看器 returnFocus trigger
    await until(/viewer=true\/0 idxC=3 dis=1\b/, "Enter after Esc reopens viewer at index 0 -> focus returned to returnFocus trigger");
    await clickRole("button", "关闭图片");
    await until(/viewer=false\/0 idxC=3 dis=2\b/, "close via 关闭图片 button increments dismiss once more");
    await untilRoleCount("button", "关闭图片", 0, "viewer closed after 关闭图片");
    hits.imageViewerEscReturnFocus = 1;

    // Remove trigger while viewer is open -> close must not crash (FocusRequester detached guard).
    await clickRole("button", "安排删触发器");
    await until(/autoRm=true\b/, "auto-remove trigger scheduled");
    await clickRole("button", "打开查看器");
    await until(/viewer=true\/0 idxC=3 dis=2 trig=false\b/, "viewer trigger removed from composition while viewer still open", 200);
    await page.keyboard.press("Escape");
    await until(/viewer=false\/0 idxC=3 dis=3 trig=false\b/, "viewer closes cleanly once after its returnFocus trigger was removed");
    await untilRoleCount("button", "关闭图片", 0, "viewer dialog removed after removed-trigger close");
    assert.deepEqual(errors, [], "no IllegalStateException crash on detached returnFocus: " + JSON.stringify(errors));
    await clickRole("button", "查看器后按钮");
    await until(/\bafter=1\b/, "page interactive after trigger removal close");
    hits.imageViewerRemovedTriggerSafe = 1;

    // Out-of-range index asks caller to dismiss exactly once.
    const sBeforeOob = await tree();
    const disBeforeOob = Number(sBeforeOob.match(/\bdis=(\d+)/)[1]);
    await clickRole("button", "越界打开查看器");
    const sOob = await until(new RegExp("viewer=false\\/99 idxC=\\d+ dis=" + (disBeforeOob + 1) + "\\b"), "out-of-range index auto-dismissed with dis+1");
    assert.equal(Number(sOob.match(/\bdis=(\d+)/)[1]), disBeforeOob + 1);
    await untilRoleCount("button", "关闭图片", 0, "no viewer dialog remains after out-of-range dismiss");
    assert.deepEqual(errors, [], "no page errors after out-of-range dismiss");
    hits.imageViewerOutOfRangeDismissOnce = 1;
  }

  // ========== 5. PaneResourceAvatar & PaneAvatarGroup (center pixel ground truth + roles) ==========
  if (runPart("avatars")) {
    await gotoScene("avatars", /av id=id-blue src=\/img\/av-fast-blue\.png m=-1\/0/);
    for (const name of ["正常头像人", "坏图头像人", "未授权头像人", "切换头像人"]) {
      await untilRoleCount("img", name, 1, "avatar img role for " + name);
    }
    await untilRoleCount("button", "重新加载", 0, "PaneResourceAvatar never shows image reload button (uses fallback)");
    await imgColorPoll("正常头像人", isBluePx, "normal avatar center pixel blue");
    await imgColorPoll("坏图头像人", isMagentaPx, "broken avatar center pixel magenta fallback");
    await imgColorPoll("未授权头像人", isMagentaPx, "unauthorized avatar center pixel magenta fallback");
    assert.equal(counters.crossAv, 0, "unauthorized remote avatar performs 0 fetches to remote origin");
    await page.waitForTimeout(600);
    assert.equal(counters.crossAv, 0, "still 0 cross-origin avatar fetches after settle");
    await imgColorPoll("切换头像人", isBluePx, "switch avatar initial blue loaded");
    hits.resourceAvatarLoadFallbackAndAuth = 1;

    // Identity/source switch drops old bitmap immediately to green placeholder while slow-red is in flight.
    await clickRole("button", "切到慢红头像");
    const greenWhileInFlight = await untilCond(async () => {
      if (counters.avSlowRed < 1) return false;
      const b = await page.getByRole("img", {name: "切换头像人", exact: true}).first().boundingBox();
      if (!b) return false;
      const c = await centerColor(b);
      return isGreenPx(c) ? c : false;
    }, "changing identity+source immediately drops old blue bitmap to green placeholder while av-slow-red still in flight");
    hits.switchAvatarGreenPlaceholderRGB = greenWhileInFlight.join(",");

    await clickRole("button", "切回快蓝头像");
    await until(/av id=id-blue src=\/img\/av-fast-blue\.png/, "switched back to id-blue source");
    await imgColorPoll("切换头像人", isBluePx, "switch back to fast blue restores blue center pixel");
    await page.waitForTimeout(1100); // past the 900ms slow-red completion + fade
    const avBox1 = await page.getByRole("img", {name: "切换头像人", exact: true}).first().boundingBox();
    const avColor1 = await centerColor(avBox1);
    assert.ok(isBluePx(avColor1) && !isRedPx(avColor1), `late slow red must not overwrite switched avatar (center RGB=${avColor1})`);
    hits.resourceAvatarIdentitySwitchNoBleed = 1;

    // AvatarGroup visible capacity: wide shows 3 faces as buttons + overflow, narrow (92.dp) shows 2 + overflow.
    for (const n of ["宽甲", "宽乙", "宽丙"]) await untilRoleCount("button", n, 1, "wide face button " + n);
    await untilRoleCount("button", "宽丁", 0, "wide group folds 4th member into +N");
    await untilRoleCount("button", "宽展开成员", 1, "wide overflow button present");
    for (const n of ["窄甲", "窄乙"]) await untilRoleCount("button", n, 1, "narrow face button " + n);
    await untilRoleCount("button", "窄丙", 0, "narrow group capacity folds members so count fits one row");
    await untilRoleCount("button", "窄展开成员", 1, "narrow overflow button present");
    hits.avatarGroupWidthCapacity = 1;

    // Visible face click reports raw names index (宽乙 -> 1).
    await clickStable("button", "宽乙");
    await until(/\bm=1\/1\b/, "clicking visible face 宽乙 reports original index 1");
    await page.mouse.move(5, 5); // unhover group so spread animation settles

    // Overflow popup: member rows report ORIGINAL names index (宽戊 -> 4, 宽丁 -> 3), close popup.
    await clickStable("button", "宽展开成员");
    await untilRoleCount("button", "宽收起成员", 1, "member popup shows collapseLabel icon button");
    await untilRoleCount("button", "宽丁", 1, "member popup shows 宽丁");
    await untilRoleCount("button", "宽戊", 1, "member popup shows 宽戊");
    await clickStable("button", "宽戊");
    await until(/\bm=4\/2\b/, "clicking 宽戊 (names[4]) reports original index 4");
    await untilRoleCount("button", "宽收起成员", 0, "member popup closed after member click");
    await untilRoleCount("button", "宽戊", 0, "popup member row 宽戊 removed from DOM");

    await page.mouse.move(5, 5);
    await clickStable("button", "宽展开成员");
    await untilRoleCount("button", "宽收起成员", 1, "popup reopened for 宽丁");
    await clickStable("button", "宽丁");
    await until(/\bm=3\/3\b/, "clicking 宽丁 (names[3], popup row 0 after visible=3) reports original index 3");
    await untilRoleCount("button", "宽收起成员", 0, "popup closed after 宽丁");
    hits.avatarGroupOverflowMemberIndex = 1;

    // Collapse button and Esc dismissal never fire member callbacks.
    await page.mouse.move(5, 5);
    await clickStable("button", "宽展开成员");
    await untilRoleCount("button", "宽收起成员", 1, "popup reopened for collapse");
    await clickStable("button", "宽收起成员");
    await untilRoleCount("button", "宽收起成员", 0, "collapseLabel button closes popup");
    await page.waitForTimeout(1200);
    assert.match(await tree(), /\bm=3\/3\b/, "collapse does not fire member callback");

    await clickStable("button", "宽展开成员");
    await untilRoleCount("button", "宽收起成员", 1, "popup reopened for Esc");
    await page.keyboard.press("Escape");
    await untilRoleCount("button", "宽收起成员", 0, "Esc closes member popup");
    await page.waitForTimeout(1200);
    assert.match(await tree(), /\bm=3\/3\b/, "Esc close does not fire member callback");
    hits.avatarGroupCollapseAndEsc = 1;
  }

  assert.deepEqual(errors, [], "main page errors: " + JSON.stringify(errors));
  console.log("PASS media-scroll " + JSON.stringify(hits));
} finally {
  await browser.close();
}
