// Compiled only with smoke-test. Never capture the text in either editor.
(() => {
  const draws = new WeakMap();
  for (const type of [window.WebGLRenderingContext, window.WebGL2RenderingContext]) {
    if (!type) continue;
    for (const name of ["drawArrays", "drawElements", "drawArraysInstanced", "drawElementsInstanced"]) {
      const original = type.prototype[name];
      if (!original) continue;
      type.prototype[name] = function (...args) {
        const result = original.apply(this, args);
        draws.set(this.canvas, (draws.get(this.canvas) ?? 0) + 1);
        return result;
      };
    }
  }

  let issue = "";
  addEventListener("securitypolicyviolation", e => {
    issue = "CSP " + e.effectiveDirective + " " + e.blockedURI;
  });
  addEventListener("error", e => { issue ||= e.message || "resource failed"; }, true);
  addEventListener("unhandledrejection", e => { issue ||= String(e.reason); });

  function activeElement() {
    let current = document.activeElement;
    while (current?.shadowRoot?.activeElement) current = current.shadowRoot.activeElement;
    return current;
  }

  let stage = "wait-ready";
  let focusedAt;
  let cursor, backing;
  const deadline = performance.now() + 20000;
  const timer = setInterval(() => {
    const editor = document.querySelector("#native-editor");
    const layer = document.querySelector("compose-component")?.firstElementChild?.shadowRoot;
    const canvas = layer?.querySelector("canvas");
    const count = draws.get(canvas) ?? 0;
    const active = activeElement();
    const now = performance.now();
    if (stage === "wait-ready" && window.ktpaneReady === true && editor && canvas?.width && canvas.height) {
      editor.focus();
      stage = "native-focus";
    } else if (stage === "native-focus" && active === editor && document.hasFocus()) {
      window.dispatchEvent(new Event("ktpane:focus-compose"));
      stage = "compose-focus";
    } else if (stage === "compose-focus" && active?.matches(".compose-backing-field") && document.hasFocus()) {
      focusedAt = now;
      stage = "webgl-draw";
    } else if (stage === "webgl-draw" && active?.matches(".compose-backing-field") &&
               count > 0 && now - focusedAt >= 300 && document.hasFocus()) {
      const m = window.ktpaneMetrics;
      cursor = m && { x: m.x, y: m.y, height: m.height, width: m.width, lines: m.lines, offset: m.offset };
      const rect = active.getBoundingClientRect();
      backing = { x: rect.x, y: rect.y, height: rect.height, width: rect.width };
      editor.focus();
      stage = "return-to-native";
      focusedAt = now;
    }

    const focusOk = stage === "return-to-native" && active === editor && document.hasFocus();
    const smokeOk = focusOk && now - focusedAt >= 300;
    if (!smokeOk && now < deadline) return;
    clearInterval(timer);

    // A collapsed line box or stale backing position is a failure. The OS popup still needs visual QA.
    const geometryOk = [cursor, backing].every(box => Number.isFinite(box?.height) && box.height > 5) &&
      ["x", "y", "height"].every(key => Math.abs(cursor[key] - backing[key]) < 1);
    const checkGeometry = window.ktpaneCheckGeometry === true;
    const pass = smokeOk && (!checkGeometry || geometryOk);
    document.title = "ktpane-smoke:" + (pass ? "PASS " : "FAIL ") + JSON.stringify({
      stage, ready: window.ktpaneReady === true, canvas: canvas && [canvas.width, canvas.height],
      draws: count, active: active?.tagName, focused: document.hasFocus(), smokeOk,
      cursor, backing, geometryOk, checkGeometry,
      skiko: new URLSearchParams(location.search).get("skiko") ?? "default",
      issue: String(issue).slice(0, 230)
    });
  }, 120);
})();
