"use strict";
const $ = (selector, root = document) => root.querySelector(selector);
const $$ = (selector, root = document) => Array.from(root.querySelectorAll(selector));
const root = document.documentElement;
const glyph = (name) => '<svg class="ico" aria-hidden="true"><use href="#i-' + name + '"/></svg>';
let toastTimer;
function notify(message) {
  clearTimeout(toastTimer);
  $("#message").textContent = message;
  toastTimer = setTimeout(() => ($("#message").textContent = ""), 2100);
}
async function copyText(text) {
  try {
    await navigator.clipboard.writeText(text);
    notify("已复制到剪贴板");
  } catch {
    window.prompt("浏览器未开放剪贴板，请手动复制", text);
  }
}
function themeQuery() {
  const color = getComputedStyle(root).getPropertyValue("--accent-fg").trim();
  return new URLSearchParams({ theme: root.dataset.mode, accent: color.slice(1) });
}
function refreshTheme() {
  $$("[data-tone]", document.body).forEach((b) =>
    b.setAttribute("aria-pressed", b.dataset.tone === root.dataset.tone),
  );
  $("[data-mode-switch]").innerHTML = glyph(root.dataset.mode === "dark" ? "moon" : "sun");
  $$("[data-showcase]").forEach((a) => (a.href = "/showcase/?" + themeQuery()));
  try {
    for (const k of ["tone", "mode"]) localStorage.setItem("ktpane-" + k, root.dataset[k]);
  } catch {}
  window.dispatchEvent(new Event("palette"));
}
$$("button[data-tone]").forEach(
  (b) =>
    (b.onclick = () => {
      if (root.dataset.tone !== b.dataset.tone) {
        root.dataset.tone = b.dataset.tone;
        refreshTheme();
      }
    }),
);
$("[data-mode-switch]").onclick = () => {
  root.dataset.mode = root.dataset.mode === "dark" ? "light" : "dark";
  refreshTheme();
};
refreshTheme();
$("#hamburger").onclick = (e) => {
  const nav = $(".mobile-nav");
  nav.hidden = !nav.hidden;
  e.currentTarget.setAttribute("aria-expanded", String(!nav.hidden));
};
$$("[data-copy]").forEach((b) => (b.onclick = () => copyText(b.dataset.copy)));
$$("[data-copy-code]").forEach(
  (b) =>
    (b.onclick = () => {
      const code = $("code", b.closest(".codebox"));
      const imports = $(".imports", code);
      copyText(imports.hidden ? code.textContent.slice(imports.textContent.length) : code.textContent);
    }),
);
$$("[data-imports]").forEach(
  (b) =>
    (b.onclick = () => {
      const imp = $(".imports", b.closest(".codebox"));
      imp.hidden = !imp.hidden;
      b.setAttribute("aria-expanded", String(!imp.hidden));
      b.textContent = imp.hidden ? "显示导入" : "收起导入";
      $("[data-copy-code]", b.closest(".codebox")).innerHTML =
        glyph("copy") + (imp.hidden ? " 复制代码" : " 复制含导入的代码");
      b.closest(".codebox").querySelector("pre").scrollTop = 0;
    }),
);

// A single search index covers components, documentation and individual examples.
const search = $("#search"),
  query = $("#query"),
  results = $(".results");
let index,
  picked = 0,
  pendingEnter = false;
function selectResult(n) {
  const links = $$("a", results);
  if (!links.length) return;
  picked = (n + links.length) % links.length;
  links.forEach((a, q) => a.classList.toggle("hot", q === picked));
  links[picked].scrollIntoView({ block: "nearest" });
}
function findResults() {
  results.replaceChildren();
  if (!index) return;
  const key = query.value.trim().toLowerCase();
  const choices = index.filter((item) =>
    [item.name, item.title, item.text].join(" ").toLowerCase().includes(key),
  );
  for (const item of choices) {
    const a = document.createElement("a"),
      detail = document.createElement("small");
    a.href = item.url;
    a.innerHTML = glyph(item.url.includes("/components/") ? "grid" : "book");
    a.append(item.name);
    detail.textContent = item.title;
    a.append(detail);
    a.onclick = () => search.close();
    results.append(a);
  }
  if (!choices.length) results.innerHTML = "<p>没有匹配内容，试试「分栏」「输入」或 Button。</p>";
  selectResult(0);
}
async function openSearch(initial = "") {
  pendingEnter = false;
  if (!search.open) search.showModal();
  query.value = initial;
  query.focus();
  if (!index) {
    results.innerHTML = "<p>正在加载索引…</p>";
    try {
      index = await (await fetch("/assets/search.json")).json();
    } catch {
      results.innerHTML = "<p>搜索索引加载失败，请重新打开。</p>";
      return;
    }
  }
  if (!search.open) return;
  findResults();
  if (pendingEnter) $("a.hot", results)?.click();
}
$(".search-launch").onclick = () => openSearch();
$("[data-dismiss]").onclick = () => search.close();
query.oninput = () => {
  pendingEnter = false;
  findResults();
};
query.onkeydown = (e) => {
  if (e.isComposing || e.keyCode === 229) return;
  if (["ArrowDown", "ArrowUp"].includes(e.key)) {
    e.preventDefault();
    selectResult(picked + (e.key === "ArrowDown" ? 1 : -1));
  } else if (e.key === "Enter") {
    e.preventDefault();
    if (!index) pendingEnter = true;
    else $("a.hot", results)?.click();
  }
};
$$("dialog").forEach((d) =>
  d.addEventListener("click", (e) => {
    const r = d.getBoundingClientRect();
    if (
      e.target === d &&
      (e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom)
    )
      d.close();
  }),
);
document.addEventListener("keydown", (e) => {
  if (e.isComposing || e.keyCode === 229) return;
  if (e.key === "Escape" && !$(".mobile-nav").hidden) {
    $("#hamburger").click();
    $("#hamburger").focus();
  }
  if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "k") {
    e.preventDefault();
    openSearch();
  }
  if (e.key === "/" && !e.target.matches("input, textarea, select") && !$("dialog[open]")) {
    e.preventDefault();
    $("#filter") ? $("#filter").focus() : openSearch();
  }
});
if ($("#filter")) {
  const input = $("#filter"),
    category = $("#category-select"),
    filters = $$("[data-category]"),
    params = new URLSearchParams(location.search);
  let group = filters.find((b) => b.dataset.category === params.get("group"))?.dataset.category || "全部";
  input.value = params.get("q") || "";
  function filter() {
    const key = input.value.trim().toLowerCase();
    category.value = group;
    filters.forEach((b) => b.setAttribute("aria-pressed", b.dataset.category === group));
    let count = 0;
    for (const section of $$(".family")) {
      let visible = 0;
      for (const card of $$(".catalog-card", section)) {
        card.hidden =
          !(group === "全部" || section.dataset.group === group) ||
          !card.dataset.search.toLowerCase().includes(key);
        if (!card.hidden) visible++;
      }
      section.hidden = !visible;
      $("h2 span", section).textContent = visible;
      count += visible;
    }
    $(".no-results").hidden = !!count;
    const params = new URLSearchParams();
    if (group !== "全部") params.set("group", group);
    if (key) params.set("q", input.value.trim());
    history.replaceState(null, "", location.pathname + (params.size ? "?" + params : ""));
  }
  input.oninput = filter;
  category.onchange = () => {
    group = category.value;
    filter();
  };
  filters.forEach(
    (b) =>
      (b.onclick = () => {
        group = b.dataset.category;
        filter();
      }),
  );
  $("#clear-filter").onclick = () => {
    group = "全部";
    input.value = "";
    filter();
    input.focus();
  };
  filter();
}
if ($(".toc")) {
  const links = $$('.toc a[href^="#"]');
  function highlightSection() {
    const visible = links.filter((a) => !$(a.hash).hidden);
    const link = visible.filter((a) => $(a.hash).getBoundingClientRect().top < 150).pop() || visible[0];
    links.forEach((a) => a.classList.toggle("active", a === link));
  }
  window.addEventListener("scroll", highlightSection, { passive: true });
  document.addEventListener("referencefilter", highlightSection);
  highlightSection();
}
const sidebarScroll = $(".side-scroll");
if (sidebarScroll) {
  const selected = $("[aria-current]", sidebarScroll);
  if (selected) sidebarScroll.scrollTop = selected.offsetTop - sidebarScroll.clientHeight * 0.46;
}

const reference = $(".component-map");
if (reference) {
  const search = $("input", reference);
  const source = $("select", reference);
  function filterReferences() {
    const key = search.value.trim().toLowerCase();
    let total = 0;
    for (const group of $$("[data-origin]", reference)) {
      let count = 0;
      const matches = !source.value || source.value === group.dataset.origin;
      for (const item of $$("li", group)) {
        item.hidden = !matches || !item.textContent.toLowerCase().includes(key);
        if (!item.hidden) count++;
      }
      total += count;
      group.hidden = !count;
      const link = $('.toc a[href="#' + group.id + '"]');
      if (link) link.hidden = !count;
    }
    document.dispatchEvent(new Event("referencefilter"));
    $("[role=status]", reference).textContent = total ? "共 " + total + " 项" : "没有匹配项";
    const query = new URLSearchParams();
    if (source.value) query.set("from", source.value);
    if (key) query.set("q", search.value);
    history.replaceState(null, "", location.pathname + (query.size ? "?" + query : "") + location.hash);
  }
  const query = new URLSearchParams(location.search);
  search.value = query.get("q") || "";
  source.value = query.get("from") || "";
  search.oninput = source.onchange = filterReferences;
  filterReferences();
}
