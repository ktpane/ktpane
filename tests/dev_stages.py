"""Opt-in probes for a disposable KtPane project. No changes to shipped pages."""

import json
import math
import re

RUNTIME = "web-static/ktpane.mjs"
LINK_PARTS = ("config", "cache", "decode", "whole_world", "generate", "write", "other")
WEB_PARTS = (
    "navigation",
    "imports",
    "skiko",
    "app_wasm",
    "entry_ipc",
    "primary_font",  # includes all concurrent font reads since beta.3
    "viewport",
    "fallback_fonts",
    "compose",
)

# Keep all WebView duration measurements on the page's own monotonic clock.
# Use the existing title capability as a one-way diagnostic transport. The
# temporary host handles this message before changing the title.
START = """
    const marks = [performance.now()];
    const parallel = {fonts: {}, transfers: {}};
    const version = +new URL(document.querySelector('script[src^="/__ktpane/reload.js"]').src).searchParams.get("v");
    window.ktBenchMark = () => { marks.push(performance.now()); };
    window.ktBenchFrame = label => {
      window.ktBenchMark();
      const wasm = {};
      for (const r of performance.getEntriesByType("resource")) {
        const file = new URL(r.name).pathname.split("/").pop();
        if (file === "webApp.wasm" || file === "skiko.wasm") {
          wasm[file] = r.duration;
          if (Number.isFinite(r.transferSize)) parallel.transfers[file] = r.transferSize;
        } else if (["noto-sc.woff2","noto-symbols.woff2","noto-emoji.woff2","noto-devanagari.woff2"].includes(file)) {
          (parallel.fonts[file] ??= []).push([r.startTime, r.duration]);
        }
      }
      const payload = JSON.stringify({version, marks, wasm, parallel});
      void window.__TAURI__.core.invoke("ktpane_set_title", {title: "Timing/" + label + "/" + payload});
    };
"""
COMPILE = """
    parallel.start = performance.now();
    const compilation = dev && direct ? compileApp() : null;
    compilation?.then(module => {
      parallel.end = performance.now();
      parallel.compiled = !!module;
    });
"""
HOST = """
    if let Some(data) = title.strip_prefix("Timing/") {
        println!("PAGE {} {}", std::process::id(), data);
        return Ok(());
    }
"""
KOTLIN = """
private fun pageMark() { js("window.ktBenchMark()") }
private fun pageFrame(label: String) { js("window.ktBenchFrame(label)") }
"""


def instrument_stages(app, main, host, replace_once):
    runtime = app / RUNTIME
    js = runtime.read_text()
    for anchor in (
        "const mode = new URLSearchParams",
        "if (webkit) protectComposition",
        "await launch(moduleName, compilation, importObject);",
    ):
        prefix = (
            START if anchor.startswith("const mode") else "window.ktBenchMark();\n    "
        )
        js = replace_once(js, anchor, prefix + anchor)
    runtime.write_text(
        replace_once(
            js, "const compilation = dev && direct ? compileApp() : null;", COMPILE
        )
    )
    anchor = "window.set_title(&title).map_err(|e| e.to_string())?;"
    host.write_text(replace_once(host.read_text(), anchor, HOST + anchor))
    code = main.read_text()
    anchor = "suspend fun main() {"
    code = replace_once(code, anchor, KOTLIN + anchor + "\n    pageMark()")
    for anchor in (
        "val (primary, fallbacks) = coroutineScope" if "val (primary, fallbacks)" in code
        else "val (primary, emoji, symbols) = coroutineScope",
        "ComposeViewport(viewportContainerId",
        "for ((family, file)",
        "fontsReady.value = true",
    ):
        code = replace_once(code, anchor, "pageMark()\n            " + anchor)
    main.write_text(
        replace_once(
            code,
            "ready(); visibility()",
            "ready(); pageFrame(benchmarkLabel); visibility()",
        )
    )


def duration(value):
    if type(value) not in (int, float) or not math.isfinite(value) or value < 0:
        raise ValueError(f"Invalid duration {value!r}")
    return value


def link_sample(payload):
    record = json.loads(payload)
    if record["kind"] not in ("warmup", "edit"):
        raise ValueError("Unexpected link kind")
    parts = {name + "_ms": duration(record[name + "_ms"]) for name in LINK_PARTS}
    if abs(sum(parts.values()) - duration(record["link_ms"])) > 0.01:
        raise ValueError("Link stages do not add up")
    duration(record["seed_ms"])
    return record


def page_sample(payload, revision):
    record = json.loads(payload)
    if record["version"] != revision:
        raise ValueError("Wrong WebView revision")
    marks = [0, *map(duration, record["marks"])]
    parts = {
        name + "_ms": round(duration(b - a), 3)
        for name, a, b in zip(WEB_PARTS, marks[:-1], marks[1:], strict=True)
    }
    parts["navigation_to_frame_ms"] = round(marks[-1], 3)
    # Resource fetch can overlap compilation. Never add it to the waterfall.
    parts["resources_ms"] = {
        name: round(duration(t), 3)
        for name, t in record["wasm"].items()
        if name in ("webApp.wasm", "skiko.wasm")
    }
    if parallel := record.get("parallel"):
        parts["parallel_app"] = parallel.get("compiled", False)
        if parts["parallel_app"]:
            start, end = duration(parallel["start"]), duration(parallel["end"])
            if not marks[1] <= start <= end <= marks[4]:
                raise ValueError("Invalid app compile span")
            parts["app_compile_ms"] = round(end - start, 3)
            parts["app_overlap_ms"] = round(max(0, min(end, marks[3]) - start), 3)
        fonts = parallel["fonts"]
        parts["early_font_count"] = sum(
            any(duration(start) <= marks[3] for start, _ in spans)
            for spans in fonts.values()
        )
        parts["font_requests"] = sum(map(len, fonts.values()))
        for file, spans in fonts.items():
            parts["resources_ms"][file] = round(sum(duration(t) for _, t in spans), 3)
        for file, size in parallel["transfers"].items():
            parts[file.replace(".", "_") + "_bytes"] = duration(size)
    return parts


def observe_stage(line, ms, result, state, revision, title):
    """Parse native witnesses for exactly one application PID and edit label."""
    if line.startswith("KTPANE_LINK "):
        sample = link_sample(line.split(" ", 1)[1])
        if sample["kind"] == "warmup":
            result["warmup"] = sample
        else:
            result["link"] = sample
        return
    if line.startswith("Preheating Kotlin compiler during standard build"):
        result["early_attempted"] = True
        result["early_start_ms"] = ms
    if line.startswith("Continuing early JVM preheat"):
        result["early_reused"] = True
        if "early_start_ms" in result:
            result["early_lead_ms"] = round(ms - result["early_start_ms"], 3)
    if m := re.fullmatch(r"KTPANE_PRECOMPILE (\d+)", line):
        result["precompile_ms"] = int(m[1])
    if m := re.search(r"Fast compiler: waited (\d+) ms for cache preparation", line):
        result["wait_ms"] = int(m[1])
    if m := re.search(r"Private Wasm cache ready in (\d+) ms", line):
        result["preheat_ms"] = int(m[1])
    if line.startswith("Building frontend revision "):
        result["build_start_ms"] = ms
    if not (
        m := re.fullmatch(
            r"(PAGE|KEY|INPUT|INPUT_FAIL) (\d+) (?:Input/)?(KtPane \d{6})(.*)", line
        )
    ):
        return
    event, pid, label, tail = m.groups()
    if state.setdefault("pid", int(pid)) != int(pid):
        raise RuntimeError(f"Wrong host: {line}")
    if "Bench/" + label < title:
        return
    if "Bench/" + label != title:
        raise RuntimeError(f"Wrong probe label: {line}")
    if event == "PAGE" and tail.startswith("/"):
        result["page"] = page_sample(tail[1:], revision)
        result["page_signal_ms"] = ms
    elif event == "KEY" and not tail and "key_ms" not in result:
        result["key_ms"] = ms
    elif event == "INPUT" and (
        match := re.fullmatch(r"/7/trusted/visible (\d+)", tail)
    ):
        if "key_ms" not in result or "input_ms" in result or ms < result["key_ms"]:
            raise RuntimeError("Unexpected input without a unique key")
        result.update(
            input_ms=ms,
            key_to_echo_ms=int(match[1]) / 1000,
            input_value="7",
            input_trusted=True,
        )
    else:
        result["input_error"] = line


def stage_issues(result, fast):
    issues = []
    if "page" not in result:
        issues.append("missing WebView timing")
    if "input_error" in result or not result.get("input_trusted"):
        issues.append("missing trusted input echo")
    if fast:
        if result.get("backend") != "fast":
            issues.append("fast compiler fallback")
        if (
            "link" not in result
            or "link_ms" not in result
            or abs(result["link"]["link_ms"] - result["link_ms"]) > 1.01
        ):
            issues.append("missing or mismatched link timing")
    return issues
