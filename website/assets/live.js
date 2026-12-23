"use strict";
// Keep live Compose canvases close to the viewport. Plain docs and gallery need no Wasm.
const players = $$(".viewer");
// Keep space for floating panels, which Compose measures outside the normal flow.
const overlayHeights = {
  PaneAvatarGroup: 352,
  PaneComposer: 400, PaneHoverCard: 300,
  PaneMediaGallery: 312, PaneImageViewer: 328, PaneVideoPreview: 336,
  PaneCommand: 440, PaneCommandDock: 364, PaneMenu: 310, PanePopover: 300,
  PaneAlertDialog: 312, PaneDialog: 340, PaneDrawer: 336, PaneFeedback: 370,
  PaneContextMenu: 320, PaneMenubar: 340, PaneSelect: 310, PaneCombobox: 360,
  PaneSheet: 345, PaneShareSheet: 360, PaneTapMenu: 345, PaneTooltip: 210,
  PaneDatePicker: 476, PaneDateTimePicker: 535, PaneDateRangePicker: 480,
};
function fitPreview(v, frame) {
  if (!frame.isConnected || v.measure) return;
  const measured = frame.contentWindow.ktpanePreviewHeight;
  if (!Number.isFinite(measured) || measured <= 0) return;
  const min = overlayHeights[v.dataset.component] || (v.dataset.sample ? 156 : 196);
  const height = Math.max(min, Math.ceil(measured) + 12);
  v.style.setProperty("--content-height", height + "px");
}
function restore(v) {
  const viewport = $(".viewport", v);
  clearTimeout(v.timeout);
  viewport.querySelector("iframe")?.remove();
  const p = $(".pending", v);
  p.hidden = false;
  p.innerHTML = '<button class="btn" data-run>' + glyph("play") + " 运行示例</button>";
}
function previewParams(v) {
  const params = themeQuery();
  params.set("embed", "1");
  params.set(v.hasAttribute("data-recipe") ? "recipe" : "component", v.dataset.component);
  if (v.hasAttribute("data-experiment")) params.set("padding", "0");
  if (v.dataset.pinned) {
    params.set("theme", v.dataset.pinned);
    params.delete("accent");
  }
  for (const key of ["colors", "metrics"]) {
    if (v.dataset[key]) params.set(key, v.dataset[key]);
  }
  if (v.dataset.sample) params.set("sample", v.dataset.sample);
  return params;
}
function syncTheme(v) {
  const frame = $("iframe", v);
  const params = previewParams(v);
  frame?.contentWindow?.ktpanePreviewTheme?.(...["theme","accent","colors","metrics"].map(key => params.get(key) || ""));
}
function start(v) {
  if (!v || $(".viewport iframe", v)) return;
  const pane = $(".viewport", v),
    pending = $(".pending", v);
  const params = previewParams(v);
  const frame = document.createElement("iframe");
  frame.title = v.dataset.component + " 交互示例";
  frame.src = "/showcase/?" + params;
  pending.textContent = "正在加载 Compose / Wasm…";
  pending.hidden = false;
  pane.append(frame);
  let checks = 0;
  function tick() {
    if (!frame.isConnected) return;
    const fail = frame.contentDocument?.getElementById("loading")?.textContent.includes("无法启动");
    const preview = frame.contentWindow?.ktpanePreview;
    if (frame.contentWindow?.ktpanePreviewError || (preview &&
        (preview.component !== v.dataset.component || preview.sample !== (v.dataset.sample || "") ||
         preview.digest !== v.dataset.digest || preview.version !== v.dataset.version ||
         preview.source !== root.dataset.source))) {
      restore(v);
      pending.prepend("示例不存在或与当前代码不一致，请刷新页面。");
      return;
    }
    if (frame.contentWindow?.ktpaneReady && preview) {
      syncTheme(v);
      fitPreview(v, frame);
      frame.contentWindow.addEventListener("ktpane-content-resize", () => fitPreview(v, frame));
      pending.hidden = true;
      v.dispatchEvent(new Event("preview-ready"));
      return;
    }
    // On slow links Wasm plus the initial font packs can exceed 25s while still
    // loading normally; boot errors and preview mismatches above still fail now.
    if (fail || ++checks >= 600) {
      restore(v);
      pending.prepend("加载失败，请重试或切换到代码查看 Kotlin 用法。");
      return;
    }
    v.timeout = setTimeout(tick, 100);
  }
  tick();
}
function reloadViewer(v) {
  restore(v);
  start(v);
}
function chooseTab(v, tab) {
  for (const b of $$("[data-view]", v)) b.setAttribute("aria-pressed", b.dataset.view === tab);
  $(".stage", v).hidden = tab !== "preview";
  $(".source", v).hidden = tab !== "code";
  if (tab === "preview") start(v);
}
function zoom(v) {
  const on = v.classList.toggle("zoom");
  const b = $("[data-zoom]", v);
  b.title = on ? "退出全屏" : "全屏预览";
  b.setAttribute("aria-label", b.title);
  b.innerHTML = glyph(on ? "close" : "expand");
  if (on) start(v);
  else b.focus({ preventScroll: true });
}
function sizes(v, viewport) {
  const grip = $(".resize-edge", v),
    stage = $(".stage", v);
  function widthChange(width) {
    const limit = stage.clientWidth;
    const value = Math.min(limit, Math.max(280, Math.round(width)));
    if (v.measure) v.measure(value);
    else viewport.style.width = value === limit ? "100%" : value + "px";
  }
  grip.onpointerdown = (e) => {
    grip.setPointerCapture(e.pointerId);
    e.preventDefault();
  };
  grip.onpointermove = (e) => {
    if (!grip.hasPointerCapture(e.pointerId)) return;
    const rect = stage.getBoundingClientRect();
    widthChange(2 * (e.clientX - rect.left) - rect.width + 12);
  };
  grip.onkeydown = (e) => {
    const w = viewport.clientWidth;
    const next = { ArrowLeft: w - 20, ArrowRight: w + 20, Home: 280, End: stage.clientWidth }[e.key];
    if (next != null) {
      e.preventDefault();
      widthChange(next);
    }
  };
  new ResizeObserver(() => {
    if (v.measure) return;
    const width = viewport.clientWidth;
    if (!width) return;
    $(".width-read", v).textContent = width + " × " + viewport.clientHeight + " px";
    grip.setAttribute("aria-valuenow", width);
    grip.setAttribute("aria-valuemax", stage.clientWidth);
    const preset = width === stage.clientWidth ? "full" : String(width);
    $$("[data-size]", v).forEach((t) => t.setAttribute("aria-pressed", String(t.dataset.size === preset)));
  }).observe(viewport);
}
const lazy = new IntersectionObserver(
  (entries) => {
    for (const entry of entries) {
      const v = entry.target;
      if (entry.isIntersecting && !v.closest("details:not([open])") && !$(".stage", v).hidden) start(v);
      // Once a preview has left a long page, let the browser release its Wasm heap.
      if (!entry.isIntersecting && !v.classList.contains("zoom") && $("iframe", v) && v.dataset.sample) {
        restore(v);
      }
    }
  },
  { rootMargin: "70px 0px" },
);
for (const v of players) {
  const viewport = $(".viewport", v);
  const details = v.closest("details");
  if (details)
    details.ontoggle = () => {
      if (details.open) start(v);
      else restore(v);
    };
  v.addEventListener("click", (e) => {
    const b = e.target.closest("button");
    if (!b) return;
    if (b.hasAttribute("data-run")) start(v);
    if (b.hasAttribute("data-popout")) window.open("/showcase/?" + previewParams(v), "_blank", "noopener");
    if (b.dataset.view) chooseTab(v, b.dataset.view);
    if (b.hasAttribute("data-zoom")) zoom(v);
    if (b.hasAttribute("data-restart")) {
      restore(v);
      chooseTab(v, "preview");
    }
    if (b.dataset.size) {
      const width = b.dataset.size;
      if (v.measure) v.measure(width === "full" ? null : Number(width));
      else viewport.style.width = width === "full" ? "100%" : width + "px";
      chooseTab(v, "preview");
    }
  });
  sizes(v, viewport);
  lazy.observe(v);
}
const demo = $("#quick-demo");
if (demo) {
  $$(".run-card").forEach(
    (b) =>
      (b.onclick = () => {
        const card = b.closest("article");
        demo.style.removeProperty("--content-height");
        demo.dataset.component = card.dataset.component;
        demo.dataset.digest = card.dataset.digest;
        demo.dataset.version = root.dataset.version;
        $("#demo-title").textContent = demo.dataset.component;
        $("#demo-link").href = $("a", card).href;
        demo.showModal();
        start(demo);
      }),
  );
  demo.onclose = () => restore(demo);
  demo.onclick = (e) => {
    if (e.target.closest("[data-again],[data-run]")) reloadViewer(demo);
    if (e.target.closest("[data-close]")) demo.close();
  };
}
window.addEventListener("palette", () =>
  players.forEach((v) => {
    if ($("iframe", v)) syncTheme(v);
  }),
);
document.addEventListener("keydown", (e) => {
  const v = $(".viewer.zoom");
  if (v && e.key === "Escape" && !$("dialog[open]")) zoom(v);
});
