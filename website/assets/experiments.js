"use strict";
(() => {
  const params = new URLSearchParams(location.search);
  const within = (n, low, high) => Math.max(low, Math.min(high, n));
  $$(".measure").forEach(lab => {
    const v = $(".viewer", lab), stage = $(".stage", v), pane = $(".viewport", v),
      widthBox = $(".lab-controls input", lab), scaleBox = $(".lab-controls select", lab);
    let size = null, timer;
    if (Array.from(scaleBox.options).some(o => o.value === params.get("scale"))) scaleBox.value = params.get("scale");
    function dimensions() {
      const available = stage.clientWidth;
      if (!available) return;
      const width = size || available;
      const scale = scaleBox.value === "auto" ? Math.min(1, available / width) : Number(scaleBox.value);
      const natural = $("iframe", v)?.contentWindow?.ktpanePreviewHeight;
      if (natural > 0) {
        const height = Math.max(156, Math.ceil((natural + 12) * scale));
        v.style.setProperty("--content-height", height + "px");
      }
      pane.style.width = Math.round(width * scale) + "px";
      pane.style.setProperty("--frame-width", width + "px");
      pane.style.setProperty("--frame-scale", scale);
      const height = Math.floor(stage.clientHeight / scale);
      pane.style.setProperty("--frame-height", height + "px");
      stage.classList.toggle("panning", width * scale > available + 1);
      $(".width-read", v).textContent = width + " × " + height + " px";
      $(".resize-edge", v).setAttribute("aria-valuenow", width);
      $(".resize-edge", v).setAttribute("aria-valuemax", "2560");
      $$("[data-size],[data-width]", lab).forEach(b => {
        b.setAttribute("aria-pressed", String((b.dataset.size || b.dataset.width) === (size ? String(size) : "full")));
      });
      $("[data-scale]", lab).textContent = "显示比例 " + Math.round(scale * 100) + "%";
      clearTimeout(timer);
      let tries = 0;
      function read() {
        const actual = $("iframe", v)?.contentWindow?.ktpanePreviewWidth;
        if (actual !== undefined) $("[data-dp]", lab).textContent = "Compose 容器 " + Number(actual.toFixed(1)) + " dp";
        if ((actual == null || Math.abs(width - actual) > 0.1) && ++tries < 14) timer = setTimeout(read, 80);
      }
      timer = setTimeout(read, 90);
    }
    v.measure = (value) => {
      size = value && Number.isFinite(value) ? within(Math.round(value),280,2560) : null;
      widthBox.value = size ?? "";
      dimensions();
    };
    $$("[data-width]", lab).forEach(b => b.onclick = () => {
      chooseTab(v, "preview");
      v.measure(Number(b.dataset.width));
    });
    widthBox.onchange = () => v.measure(widthBox.valueAsNumber);
    scaleBox.onchange = dimensions;
    $("[data-measure-reset]",lab).onclick = () => {
      scaleBox.value = "auto";
      v.measure(null);
    };
    $("[data-share]",lab).onclick = () => {
      const url = new URL(location.pathname,location.origin);
      if (size) url.searchParams.set("width",size);
      url.searchParams.set("scale",scaleBox.value);
      copyText(url.href);
    };
    v.addEventListener("preview-ready", () => {
      $("iframe", v).contentWindow.addEventListener("ktpane-content-resize", dimensions);
      dimensions();
    });
    new ResizeObserver(dimensions).observe(stage);
    v.measure(Number(params.get("width")));
  });

  const toColor = hex => "Color(0xFF" + hex.toUpperCase() + ")";
  const rgb = hex => hex.match(/../g).map(pair => parseInt(pair,16));
  const lum = hex => rgb(hex).map(v => v/255).map(v => v <= .04045 ? v / 12.92 : ((v+.055)/1.055)**2.4)
      .reduce((sum,n,i) => sum+n*[.2126,.7152,.0722][i],0);
  const ratio = (a,b) => (Math.max(lum(a),lum(b))+.05)/(Math.min(lum(a),lum(b))+.05);
  for (const lab of $$(".theme-lab")) {
    const original = JSON.parse(lab.dataset.colors), keys = Object.keys(original.light);
    const viewer = $(".viewer",lab), output = $(".theme-code code");
    const field = name => $('[name="' + name + '"]',lab);
    let colors = structuredClone(original), mode = params.get("mode")==="dark" ? "dark" : "light";
    for (const k of ["light","dark"]) {
      const data = params.get(k);
      if (/^[a-f0-9]{54}$/i.test(data)) keys.forEach((role,index) => colors[k][role] = data.slice(index*6,index*6+6));
    }
    if (field("density") && /^[01],(1[2-9]|2[0-2]),([0-9]|1[0-9]|20)$/.test(params.get("metrics"))) {
      const [density,body,radius] = params.get("metrics").split(",");
      field("density").value = density; field("type-size").value = body; field("radius").value = radius;
    }
    function update() {
      const palette = colors[mode], density=Number(field("density")?.value||0),
        size=Number(field("type-size")?.value||14), radius=within(Math.round(Number(field("radius")?.value ?? 8)),0,20);
      viewer.dataset.pinned = mode;
      viewer.dataset.colors = Object.values(palette).join(",");
      viewer.dataset.metrics = [density,size,radius].join(",");
      syncTheme(viewer);
      $$("[data-appearance]",lab).forEach(b => b.setAttribute("aria-pressed", String(b.dataset.appearance === mode)));
      $$("[data-role]",lab).forEach(input => {
        const role = input.dataset.role;
        input.value = "#" + palette[role];
        $('[data-color-copy="'+role+'"]',lab).textContent = input.value;
      });
      const contrast = ratio(palette.accent,palette.onAccent), body = ratio(palette.ink,palette.surface);
      $(".contrast",lab).textContent = "主按钮对比度 " + contrast.toFixed(2) + " ∶ 1　·　正文 " + body.toFixed(2)
        + " ∶ 1" + (Math.min(body,contrast)<4.5 ? "　建议提高文字与背景的对比度。" : "");
      const imports = document.createElement("span");
      imports.className="imports"; imports.hidden=true;
      const lines = [
        "import androidx.compose.foundation.isSystemInDarkTheme",
        "import androidx.compose.runtime.Composable",
        "import androidx.compose.ui.graphics.Color",
        "import androidx.compose.ui.unit.*",
        "import dev.ktpane.ui.*", ""
      ];
      for (const theme of ["light","dark"]) {
        lines.push("private val "+theme+"Palette = PaneColors(");
        for (const k of keys) lines.push("    "+k+" = "+toColor(colors[theme][k])+",");
        lines.push(")", "");
      }
      lines.push("@Composable","fun AppTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {",
        "    val metrics = "+(density ? "CompactPaneMetrics" : "PaneMetrics()")+".copy(",
        "        body = "+size+".sp, title = "+(size+8)+".sp, caption = "+(size-2)+".sp,",
        "        code = "+(size-1)+".sp, radius = "+radius+".dp",
        "    )","    PaneStyle(metrics) {",
        "        PaneTheme(dark, if (dark) darkPalette else lightPalette, content)", "    }","}");
      output.replaceChildren(imports,lines.join("\n"));
    }
    $$("[data-role]",lab).forEach(input => input.oninput=()=>{ colors[mode][input.dataset.role]=input.value.slice(1);update(); });
    $$("[data-color-copy]",lab).forEach(b=>b.onclick=e=>{e.preventDefault();copyText(toColor(colors[mode][b.dataset.colorCopy]));});
    $$("[data-appearance]",lab).forEach(b=>b.onclick=()=>{mode=b.dataset.appearance;update();});
    $$("select,input[type=number]",lab).forEach(el=>el.onchange=()=>{
      if (el.name==="density") field("radius").value=el.value==="1"?6:8;
      if (el.name==="radius") el.value=within(Math.round(Number(el.value)),0,20);
      update();
    });
    function accent(k,hex) {
      const p=colors[k], base=rgb(p.surface), amount=k==="dark"?.20:.12;
      p.accent=hex;
      p.onAccent=lum(hex)>.179?"000000":"ffffff";
      p.tint=rgb(hex).map((v,j)=>Math.round(v*amount+base[j]*(1-amount)).toString(16).padStart(2,"0")).join("");
    }
    $$("[data-tone]",lab).forEach(b=>b.addEventListener("click",()=>{
      const css=getComputedStyle(root);
      for(const k of ["light","dark"]) accent(k,css.getPropertyValue(k==="light"?"--accent":"--bright").trim().slice(1));
      update();
    }));
    $("[data-defaults]",lab).onclick=()=>{
      colors=structuredClone(original);
      if(field("density")) {field("density").value="0";field("radius").value="8";field("type-size").value="14";}
      update();
    };
    $("[data-share]",lab).onclick=()=>{
      const url = new URL(location.pathname,location.origin);
      for(const k of ["light","dark"])url.searchParams.set(k,Object.values(colors[k]).join(""));
      url.searchParams.set("mode",mode);
      url.searchParams.set("metrics",viewer.dataset.metrics);
      copyText(url.href);
    };
    update();
  }
})();
