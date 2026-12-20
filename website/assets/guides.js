"use strict";
(() => {
  const first = (selector, root = document) => root.querySelector(selector);
  const all = (selector, root = document) => Array.from(root.querySelectorAll(selector));
  const item = (name, root) => first(`[data-kg="${name}"]`, root);
  const value = (name) => item(name).value;
  const update = (container, text) => {
    first("code", container).textContent = text;
    const button = first("[data-copy]", container);
    button.dataset.copy = text;
    button.disabled = !text;
  };
  const watch = (names, change, event = "change") => {
    names.forEach((name) => item(name).addEventListener(event, change));
    change();
  };

  for (const group of all(".kg-switch")) {
    const buttons = all(":scope > .kg-options > button", group);
    const panels = all(":scope > .kg-panel", group);
    buttons.forEach((button, index) => {
      button.onclick = () => {
        buttons.forEach((b, i) => b.setAttribute("aria-pressed", i === index));
        panels.forEach((panel, i) => (panel.hidden = i !== index));
      };
    });
  }
  for (const b of all("[data-kg-hash]")) {
    const url = new URL(location.pathname, location.origin);
    url.hash = b.dataset.kgHash;
    b.dataset.copy = url.href;
  }

  if (item("launch")) {
    const notes = {
      mac: "macOS ARM64 已本机运行。准备 Xcode 或 Command Line Tools。",
      linux: "Debian ARM64 已在容器中验证。准备 C 编译器、pkg-config、GTK 3 与 WebKitGTK 4.1 开发文件。",
      win: "Windows x64 仅做了 GNU 目标静态检查。桌面运行需要 MSVC、Windows SDK 和 WebView2，尚待实测。",
    };
    watch(["system", "origin", "run"], () => {
      const fresh = value("origin") === "new";
      const run = value("run");
      const cmd = fresh ? "ktpane doctor\nktpane new hello\ncd hello" :
        "ktpane init --module webApp --dry-run\nktpane init --module webApp\nktpane doctor";
      item("system-note").textContent = notes[value("system")];
      item("launch-note").textContent = (fresh
        ? "在应用父目录执行。"
        : "在已有 Kotlin 工程根目录逐行执行。先把 webApp 替换为实际模块，确认预检清单后再接入。") +
        (run === "preview" ? "打开终端给出的本机地址。浏览器不提供原生窗口能力。" :
          fresh ? "输入新标题并点击 Set window title。" : "在系统窗口中核对原有应用入口。");
      update(item("launch"), cmd + "\nktpane " + run);
    });
  }
  if (item("filter")) {
    const filter = item("filter");
    const cli = first("[data-kg-hash]");
    const entries = cli ? all("[data-kg-hash]").map((b) => b.closest("section")) : all(".kg-card");
    const run = () => {
      const words = filter.value.toLowerCase().trim().split(/\s+/);
      entries.forEach((el) => {
        const text = el.textContent.toLowerCase() + " " + (el.getAttribute("href") || "");
        el.hidden = !words.every((word) => text.includes(word));
      });
      first(".kg-empty").hidden = entries.some((el) => !el.hidden);
    };
    filter.addEventListener("input", run);
    filter.addEventListener("search", run);
    if (cli) {
      // A table-of-contents link still works after a filtered search.
      const reveal = () => {
        const el = document.getElementById(location.hash.slice(1));
        if (el?.hidden && entries.includes(el)) {
          filter.value = "";
          run();
          el.scrollIntoView();
        }
      };
      window.addEventListener("hashchange", reveal);
      document.addEventListener("click", (event) => {
        const link = event.target.closest("a[href]");
        if (link && link.pathname === location.pathname && link.hash) {
          filter.value = "";
          run();
        }
      });
    }
    run();
  }
  if (item("build")) {
    const os = {
      mac: ["macos/notes.app", "默认生成 macOS 应用包，已验证本机临时签名。"],
      linux: ["deb/notes_0.1.0_arm64.deb", "默认生成 deb。Debian ARM64 已在隔离环境做安装和卸载验证。"],
      win: ["nsis/notes_0.1.0_x64-setup.exe", "默认选择 NSIS。路径仅示意，Windows 桌面产物尚未实测。"],
    };
    watch(["system", "bundle"], () => {
      const sys = value("system");
      const pack = value("bundle") === "yes";
      const path = "src-tauri/target/release/";
      update(item("build"), pack ? "ktpane build" : "ktpane build --no-bundle");
      item("build-note").textContent = pack ? os[sys][1] : "只生成可执行文件。跳过 Tauri CLI 的打包步骤。";
      item("paths").textContent = path + "notes" + (sys === "win" ? ".exe" : "") +
        (pack ? "\n" + path + "bundle/" + os[sys][0] : "");
    });
  }
  if (item("os-filter")) {
    const rows = all(".kg-platform");
    watch(["os-filter", "level"], () => {
      const os = value("os-filter"), level = value("level");
      rows.forEach((row) => {
        const pending = level === "pending";
        row.hidden = !!((os && os !== row.dataset.system) ||
          (level && !pending && level !== row.dataset.level));
        first(".kg-table", row).hidden = pending;
        first(".kg-detail", row).hidden = pending;
        first(".kg-pending", row).hidden = !pending;
      });
      first(".kg-empty").hidden = rows.some((el) => !el.hidden);
    });
  }

  if (item("create")) {
    const names = { minimal: "hello", desktop: "studio", editor: "notes", showcase: "gallery" };
    const project = item("project"), id = item("id");
    const link = first('a[href="/templates/minimal/"]', item("create").closest("section"));
    let suggested = project.value;
    const generate = () => {
      const key = value("template"), name = project.value, ident = id.value;
      // The same basename and reverse-DNS constraints as App::new in src/scaffold.rs.
      const reserved = /^(build|deps|examples|incremental|con|aux|prn|nul|com\d|lpt\d)$/;
      const validName = /^[a-z][a-z0-9-]{0,63}$/.test(name) && !name.endsWith("-") && !reserved.test(name);
      const validId = !ident || (ident.length <= 253 && ident.includes(".") &&
        ident.split(".").every((part) => /^[a-zA-Z][a-zA-Z0-9-]{0,62}$/.test(part) && !part.endsWith("-")));
      project.setAttribute("aria-invalid", !validName);
      id.setAttribute("aria-invalid", !validId);
      link.href = "/templates/" + key + "/";
      const ok = validName && validId;
      const status = first("#kg-validate");
      status.classList.toggle("kg-error", !ok);
      status.textContent = !validName ? (reserved.test(name) ? "该目录名已保留，请更换名称。" :
        "目录名应以小写字母开头，长度 1–64 位，仅含小写字母、数字与连字符，末尾不能是连字符。") :
        !validId ? "请使用反向域名。总长不超过 253 位，每段 1–63 位，以英文字母开头，允许字母、数字与连字符，末尾不能是连字符。" :
        "使用 " + key + " 模板。" + (ident ? "将使用指定的应用 ID。" : "留空时由 CLI 派生开发用应用 ID。");
      item("create").hidden = !ok;
      const template = key === "minimal" ? "" : " --template " + key;
      update(item("create"), ok ? "ktpane new " + name + template + (ident ? " --id " + ident : "") +
        "\ncd " + name + "\nktpane dev" : "");
    };
    item("template").onchange = () => {
      if (project.value === suggested) project.value = names[value("template")];
      suggested = names[value("template")];
      generate();
    };
    watch(["project", "id"], generate, "input");
  }

  if (item("grants")) {
    const root = item("grants"), boxes = all(".kg-code", root);
    const capabilities = JSON.parse(root.dataset.capabilities);
    watch(["starter", "grant"], () => {
      const before = JSON.parse(root.dataset.base);
      if (value("starter") === "editor") before.permissions.push(...capabilities.documents);
      const key = value("grant");
      const extra = capabilities[key].filter((permission) => !before.permissions.includes(permission));
      const after = { ...before, permissions: [...before.permissions, ...extra] };
      first("[role=status]", root).textContent = extra.length ? "新增 " + extra.join("、") : "模板已授予该组权限，重复添加不会修改文件。";
      update(boxes[0], JSON.stringify(before, null, 2));
      update(boxes[1], JSON.stringify(after, null, 2));
      update(boxes[2], "ktpane add " + key + " --dry-run");
      update(boxes[3], "ktpane add " + key + "\nktpane dev");
      all("pre", root).slice(0, 2).forEach((pre) => (pre.scrollTop = pre.scrollHeight));
    });
  }
  if (item("close")) {
    const root = item("close"), buttons = all("button", root);
    buttons.forEach((btn, index) => btn.onclick = () => {
      first("b", root).textContent = ["继续编辑，保留草稿", "模拟窗口已关闭", "保存更改后再关闭？"][index];
      first(".kg-actions", root).hidden = index !== 2;
      buttons[2].hidden = index === 2;
    });
  }
  if (item("events")) {
    const root = item("events"), sub = item("subscription", root), log = first("ol", root);
    let active = true, count = 0;
    sub.onclick = () => {
      active = !active;
      sub.setAttribute("aria-pressed", active);
      sub.textContent = active ? "取消订阅" : "重新订阅";
      first("[role=status]", root).textContent = active ? "模拟 · 只接收之后的新事件" : "模拟 · 已停止回调";
    };
    all("[data-event]", root).forEach((button) => button.onclick = () => {
      if (!active) return;
      const entry = document.createElement("li");
      entry.textContent = (++count) + "　" + button.dataset.event;
      log.prepend(entry);
      if (log.children.length > 6) log.lastElementChild.remove();
    });
  }
  if (item("keys")) {
    const root = item("keys"), sub = item("subscription", root), output = first("output", root);
    const modifier = item("mod", root);
    modifier.value = /mac/i.test(navigator.userAgentData?.platform || navigator.platform) ? "meta" : "ctrl";
    let active = true, composing = false, count = 0;
    const updateKey = (message) => {
      output.textContent = message + " · 触发 " + count + " 次";
      item("target", root).textContent = "试按 " + (modifier.value === "meta" ? "⌘" : "Ctrl") + " + Shift + Enter";
    };
    modifier.onchange = () => updateKey("已切换平台");
    sub.onclick = () => {
      active = !active;
      sub.setAttribute("aria-pressed", active);
      sub.textContent = active ? "取消注册" : "重新注册";
      updateKey(active ? "已注册" : "已取消注册");
    };
    root.addEventListener("compositionstart", () => { composing = true; });
    root.addEventListener("compositionend", () => { composing = false; });
    root.addEventListener("keydown", (e) => {
      if (!active || e.defaultPrevented) return;
      if (e.isComposing || composing || e.keyCode === 229) return updateKey("组词中，留给输入法");
      const primary = modifier.value === "meta" ? e.metaKey && !e.ctrlKey : e.ctrlKey && !e.metaKey;
      if (!primary || !e.shiftKey || e.altKey || e.key !== "Enter") return;
      e.preventDefault();
      e.stopPropagation();
      if (!e.repeat) count++;
      updateKey(e.repeat ? "已忽略长按重复" : "快捷键触发");
    });
    updateKey("请聚焦练习区");
  }
  if (item("inspect")) {
    const root = item("inspect"), input = first("textarea", root), output = first("output", root);
    const samples = { normal: "KtPane 中文", empty: "", long: "中".repeat(342) };
    input.oninput = () => {
      const bytes = new TextEncoder().encode(input.value).length;
      const blank = /^\p{White_Space}*$/u.test(input.value);
      output.textContent = "网页模拟 · " + (bytes > 1024 ? "too_long · 文本超过 1024 字节" : blank ?
        "empty · 请输入非空文本" : Array.from(input.value).length + " 个 Unicode 标量 · " + bytes + " 个 UTF-8 字节");
    };
    all("[data-preset]", root).forEach((b) => b.onclick = () => {
      input.value = samples[b.dataset.preset];
      input.oninput();
    });
    input.oninput();
  }
  if (item("ime")) {
    const root = item("ime"), native = first(".kg-native", root), field = item("field");
    const pane = item("frame"), action = item("load"), status = item("load-status");
    const report = item("report"), inputs = all("input", report), choices = all("select", report);
    const settings = () => [
      "原生与 Compose 对照 · " + field.selectedOptions[0].textContent,
      "每栏宽度 " + item("width").selectedOptions[0].textContent + " · 显示缩放 " + item("zoom").selectedOptions[0].textContent,
      ...inputs.map((el) => el.parentElement.firstChild.textContent + " " + (el.value || "未填写")),
      ...choices.map((el) => el.getAttribute("aria-label") + " " + el.value)
    ];
    const syncRecord = () => { first("button", report).dataset.copy = settings().join("\n"); };
    report.addEventListener("input", syncRecord);
    report.addEventListener("change", syncRecord);
    const resize = () => {
      const scale = Number(value("zoom")), requested = Number(value("width"));
      for (const wrap of all(".kg-sized", root)) {
        const width = requested || Math.max(1, wrap.parentElement.clientWidth);
        wrap.style.width = Math.ceil(width * scale) + "px";
        wrap.style.height = Math.ceil(248 * scale) + "px";
        const plane = first(".kg-plane", wrap);
        plane.style.width = width + "px";
        plane.style.transform = "scale(" + scale + ")";
      }
      syncRecord();
    };
    new ResizeObserver(resize).observe(root);
    watch(["width", "zoom"], resize);
    item("reset").onclick = () => { item("width").value = "0"; item("zoom").value = "1"; resize(); };
    let timer;
    const load = () => {
      clearTimeout(timer);
      const params = typeof themeQuery === "function" ? themeQuery() : new URLSearchParams();
      params.set("component", field.value);
      params.set("embed", "1");
      const frame = document.createElement("iframe");
      frame.title = "Compose " + field.value + " 输入测试";
      frame.src = "/showcase/?" + params;
      pane.replaceChildren(frame);
      action.disabled = true;
      status.textContent = "正在加载 Compose / Wasm…";
      let tries = 0;
      function check() {
        const preview = frame.contentWindow?.ktpanePreview;
        const {source, version} = document.documentElement.dataset;
        if (frame.contentWindow?.ktpanePreviewError || (preview &&
            (preview.component !== field.value || preview.sample || preview.source !== source || preview.version !== version))) {
          pane.replaceChildren();
          status.textContent = "示例与当前版本不一致，请刷新页面。";
          action.textContent = "重试";
          action.disabled = false;
        } else if (frame.contentWindow?.ktpaneReady && preview) {
          status.textContent = "Compose 已就绪。更改尺寸保留本次输入，切换类型或重新加载会清空左栏。";
          action.textContent = "重新加载";
          action.disabled = false;
        } else if (++tries > 300 || frame.contentDocument?.getElementById("loading")?.textContent.includes("无法启动")) {
          status.textContent = "加载失败。可重试，或通过下方组件链接先查看用法。";
          action.textContent = "重试";
          action.disabled = false;
        } else timer = setTimeout(check, 100);
      }
      check();
    };
    action.onclick = load;
    field.onchange = () => {
      first("input", native).hidden = field.value !== "PaneTextField";
      first("textarea", native).hidden = field.value !== "PaneTextArea";
      if (pane.firstChild) load();
      item("ime-status").textContent = "原生栏 · 等待输入";
      syncRecord();
    };
    const phases = { compositionstart: "开始组词", compositionupdate: "拼音预编辑", compositionend: "组词结束", select: "选区变化", input: "输入", focus: "已聚焦", blur: "已失焦", keyup: "按键抬起", click: "定位光标" };
    for (const box of all("input,textarea", native)) {
      for (const [event, label] of Object.entries(phases)) {
        box.addEventListener(event, (e) => {
          const phase = e.isComposing ? "预编辑" : label;
          item("ime-status").textContent = "原生栏 · " + phase + " · 选区 " + box.selectionStart + "–" + box.selectionEnd;
        });
      }
    }
  }
})();
