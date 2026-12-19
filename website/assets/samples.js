"use strict";
function drawWaves() {
  const c = $("#waves"),
    ctx = c.getContext("2d");
  const w = c.clientWidth,
    h = c.clientHeight,
    scale = Math.min(devicePixelRatio, 2);
  c.width = w * scale;
  c.height = h * scale;
  ctx.scale(scale, scale);
  ctx.fillStyle = getComputedStyle(root).getPropertyValue("--accent-fg").trim();
  const spread = Math.min(w * 0.33, 600);
  for (const side of [0, 1]) {
    for (let col = 0; col < spread / 7; col++) {
      const t = (col * 7) / spread;
      const rise = Math.sin(4.6 * t - 0.9);
      for (let line = -19; line <= 19; line++) {
        const f = line / 19;
        const y = h * (0.44 + 0.19 * rise) + f * (85 + 54 * Math.cos(t * 5.6)) + f * f * 12;
        const x = col * 7 + f * 9;
        const fade = Math.pow(1 - t, 1.28) * (1 - f * f);
        const a = fade * (0.72 + 0.2 * Math.cos(6 * f + 3 * t));
        ctx.globalAlpha = a;
        ctx.beginPath();
        ctx.arc(side ? w - x : x, side ? h - y : y, 0.45 + fade * 1.05, 0, Math.PI * 2);
        ctx.fill();
      }
    }
  }
}
if ($("#waves")) {
  new ResizeObserver(drawWaves).observe($("#waves"));
  window.addEventListener("palette", drawWaves);
}
$$("[data-feedback]").forEach((b) => (b.onclick = () => notify(b.dataset.feedback)));
$$("[data-confirm]").forEach((b) => (b.onclick = () => $("#confirm").showModal()));
$("#confirm").onclose = () => {
  if ($("#confirm").returnValue === "yes") notify("示例草稿已删除");
};
$$(".drag-pair").forEach((pair) => {
  const grip = $("button", pair);
  const adjust = (p) => {
    p = Math.min(80, Math.max(20, Math.round(p)));
    pair.style.setProperty("--ratio", p + "%");
    grip.setAttribute("aria-valuenow", p);
    if ($(".drag-info")) $(".drag-info").textContent = p + "%　/　" + (100 - p) + "%";
  };
  grip.onpointerdown = (e) => {
    grip.setPointerCapture(e.pointerId);
    e.preventDefault();
  };
  grip.onpointermove = (e) => {
    if (!grip.hasPointerCapture(e.pointerId)) return;
    const r = pair.getBoundingClientRect();
    adjust(((e.clientX - r.left) * 100) / r.width);
  };
  grip.onkeydown = (e) => {
    const p = +grip.getAttribute("aria-valuenow");
    const next = { ArrowLeft: p - 2, ArrowRight: p + 2, Home: 20, End: 80 }[e.key];
    if (next != null) {
      e.preventDefault();
      adjust(next);
    }
  };
});
$$(".examples-wall input[type=range]").forEach(
  (input) =>
    (input.oninput = () => {
      const pct = input.value;
      const label = $("output", input.parentElement);
      if (label) label.textContent = pct + "%";
      else {
        $("#pct").textContent = pct + "%";
        $("#quota").textContent = (pct / 10).toFixed(1) + " GB / 10 GB";
      }
    }),
);

function graph() {
  const mode = $("#period").selectedIndex;
  const values = [
    [
      12, 17, 16, 24, 27, 25, 33, 27, 28, 23, 29, 36, 40, 35, 44, 48, 45, 53, 51, 57, 61, 59, 67, 76, 74, 83,
      87, 82, 91,
    ],
    [
      30, 28, 40, 49, 40, 54, 47, 63, 41, 45, 51, 55, 49, 66, 74, 72, 70, 61, 56, 64, 61, 61, 70, 75, 81, 72,
      79, 85, 82,
    ],
    [
      18, 20, 25, 22, 15, 22, 29, 35, 51, 55, 52, 50, 59, 61, 58, 49, 47, 56, 72, 65, 63, 67, 79, 82, 77, 83,
      85, 95, 94,
    ],
  ][mode];
  $("#metric").textContent = ["24,680", "92,415", "284,208"][mode];
  $("#trend").textContent = ["↗ 18.6%", "↗ 12.7%", "↗ 31.5%"][mode];
  const pts = values.map((v, j) => [j * 10, 102 - v]);
  let path = "M" + pts[0];
  for (let j = 1; j < pts.length; j++) {
    const [x, y] = pts[j],
      old = pts[j - 1][1];
    path += " C" + (x - 5) + "," + old + " " + (x - 5) + "," + y + " " + x + "," + y;
  }
  const labels = [
    "周一 周二 周三 周四 周五 周六 周日",
    "1日 5日 10日 15日 20日 25日 30日",
    "1周 3周 5周 7周 9周 11周 13周",
  ][mode];
  const chart = $("#chart");
  chart.innerHTML = `<svg viewBox="0 0 280 108" preserveAspectRatio="none" role="img" aria-label="工作区访问趋势">
    <defs><linearGradient id="area" x1="0" x2="0" y1="0" y2="1"><stop stop-color="currentColor" stop-opacity=".25"/><stop offset="1" stop-color="currentColor" stop-opacity=".015"/></linearGradient></defs>
    <path d="M0 15H280M0 45H280M0 75H280M0 105H280" stroke="var(--line)" stroke-dasharray="3 4"/>
    <path d="${path} V106 H0 Z" fill="url(#area)"/><path d="${path}" fill="none" stroke="currentColor" stroke-width="2.3" stroke-linecap="round"/>
    <circle cx="280" cy="${pts.at(-1)[1]}" r="3.6" fill="currentColor" stroke="var(--bg)" stroke-width="2"/></svg>
    <div class="labels">${labels
      .split(" ")
      .map((x) => "<span>" + x + "</span>")
      .join("")}</div><output hidden></output>`;
  const output = $("output", chart);
  chart.onpointermove = (e) => {
    const rect = chart.getBoundingClientRect();
    const n = Math.max(0, Math.min(28, Math.round(((e.clientX - rect.left) / rect.width) * 28)));
    output.hidden = false;
    output.style.left = Math.min(92, Math.max(8, (n * 100) / 28)) + "%";
    output.style.top = pts[n][1] * 1.12 - 6 + "px";
    output.textContent = (values[n] * 64).toLocaleString();
  };
  chart.onpointerleave = () => (output.hidden = true);
}
function calendar() {
  const now = new Date();
  let focus = new Date(now.getFullYear(), now.getMonth(), 1),
    selection = now;
  const same = (a, b) => a.toDateString() === b.toDateString();
  function render() {
    const y = focus.getFullYear(),
      m = focus.getMonth(),
      start = focus.getDay();
    $("#month").textContent = y + " 年 " + (m + 1) + " 月";
    $("#dates").replaceChildren();
    const total = Math.ceil((start + new Date(y, m + 1, 0).getDate()) / 7) * 7;
    for (let j = 1 - start; j <= total - start; j++) {
      const d = new Date(y, m, j),
        b = document.createElement("button");
      b.textContent = d.getDate();
      b.classList.toggle("other", d.getMonth() !== m);
      b.classList.toggle("event", j === 7 || j === 16 || j === 24);
      b.setAttribute("aria-label", d.toLocaleDateString("zh-CN"));
      b.setAttribute("aria-pressed", String(same(d, selection)));
      b.onclick = () => {
        selection = d;
        focus = new Date(d.getFullYear(), d.getMonth(), 1);
        render();
      };
      $("#dates").append(b);
    }
    const event = { 7: "设计评审", 16: "迭代计划", 24: "发布准备" }[selection.getDate()];
    $("#date-note").textContent =
      selection.getMonth() + 1 + " 月 " + selection.getDate() + " 日 · " + (event || "暂无日程");
  }
  $$("[data-month]").forEach(
    (b) =>
      (b.onclick = () => {
        focus.setMonth(focus.getMonth() + Number(b.dataset.month));
        render();
      }),
  );
  $("#today").onclick = () => {
    selection = now;
    focus = new Date(now.getFullYear(), now.getMonth(), 1);
    render();
  };
  render();
}
function tasks() {
  const box = $("#todo-list"),
    form = $("#new-todo"),
    input = $("input", form),
    filter = $("#filter-todo");
  let only = false;
  function draw() {
    const all = $$("input", box),
      done = all.filter((t) => t.checked).length;
    $("#amount").textContent = done + " / " + all.length;
    all.forEach((t) => (t.parentNode.hidden = only && t.checked));
    filter.textContent = only ? "显示全部" : "仅待办";
  }
  box.onchange = draw;
  $("[data-add]").onclick = () => {
    form.hidden = !form.hidden;
    if (!form.hidden) input.focus();
  };
  input.onkeydown = (e) => {
    if (e.key === "Escape") form.hidden = true;
  };
  form.onsubmit = (e) => {
    e.preventDefault();
    if (!input.value.trim()) return;
    const label = document.createElement("label");
    label.innerHTML = '<input type="checkbox"><span></span><i></i>';
    $("span", label).textContent = input.value.trim();
    box.append(label);
    input.value = "";
    form.hidden = true;
    draw();
  };
  filter.onclick = () => {
    only = !only;
    draw();
  };
  draw();
}
if ($("#wall")) {
  graph();
  calendar();
  tasks();
  $("#period").onchange = graph;
  $("#reset-wall").onclick = () => location.reload();
  $("[data-query]").onkeydown = (e) => {
    if (e.key === "Enter" && !e.isComposing) openSearch(e.target.value);
  };
  $("[data-publish]").onclick = (e) => {
    const b = e.currentTarget;
    b.disabled = true;
    b.textContent = "发布中…";
    setTimeout(() => {
      b.disabled = false;
      b.innerHTML = glyph("send") + "发布";
      notify("示例版本已发布");
    }, 650);
  };
  $("[data-cancel]").onclick = () => {
    $("[data-query]").value = "";
    notify("已取消操作");
  };
  $("[data-sync]").onclick = () => notify("备份已同步");
}
// The directory has no running WebGL contexts until the visitor opens a demo.
// Share the same light/dark sheet within a group, and fetch only near the viewport.
const previews = $$(".compose-card");
if (previews.length) {
  const active = new Set();
  function updateImage(button) {
    const tone = ["ink", "blue", "orange", "rose"].includes(root.dataset.tone) ? root.dataset.tone : "jade";
    const img = $("img", button);
    const src = "/assets/previews/" + tone + "-" + button.dataset.sheet + ".webp";
    if (img.getAttribute("src") !== src) img.src = src;
  }
  const observer = new IntersectionObserver(entries => {
    for (const { target, isIntersecting } of entries) {
      if (isIntersecting) {
        active.add(target);
        updateImage(target);
      } else active.delete(target);
    }
  }, { rootMargin: "600px 0px" });
  for (const button of previews) {
    button.onclick = () => $(".run-card", button.closest(".catalog-card")).click();
    observer.observe(button);
  }
  window.addEventListener("palette", () => active.forEach(updateImage));
}
