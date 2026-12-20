"""Measure a generated macOS Tauri app, one verified Kotlin save at a time.

Run once per app and mode, reusing the same initially empty work directory:
python3 -B tests/dev_performance.py --cli /path/to/ktpane --work /tmp/ktbench \
    --app hello --mode default --edits 30

Repeat with --mode fast and/or --app notes. Each <app>-<mode>.jsonl contains
startup and edit records. Re-running after interruption continues up to --edits
in a new process (a new session, with a cold compiler). Use a fresh --work for
independent runs. Keep the windows untouched and don't share the dev URL.

Times are milliseconds from the start of the save (or CLI launch for startup).
IPC means Kotlin queried the window after a frame and Rust read back its new
title. The watcher independently polls ktpaneReady, so ready may precede IPC.
Use --before-frame to measure a loaded Wasm module even when WebKit stops
issuing animation frames in hidden windows. This measures an earlier endpoint.
When visible, also allow up to three seconds after IPC for the independent
frame signal. A missing frame remains unreported and never takes the IPC time.
Neither signal measures a physical keypress. RSS is a post-refresh snapshot
of the resident compiler JVM, not a peak or total application memory.

Use --foreground (implies --before-frame) in a new --work on an unlocked Mac.
The disposable Tauri host raises its own window across Spaces. It can request focus
again up to three times before edits at least 30s apart. Avoid switching apps.
Only edits with a matching foreground PID, focused window on the active Space,
native visibility and no full occlusion, visible Wasm
entry and Compose frame, and same-revision App ready count towards --edits.
Rejected attempts remain in JSONL. The edit number identifies the literal
written, not its position among valid samples.

--stages requires an unlocked Mac and implies --foreground. It additionally
instruments the disposable WebView, enables JVM link timings and exercises a
native key in the test window. No accessibility or global keyboard injection.
--first-only makes exactly one attempt without substituting a later save.
--leaf changes the same label via a getter in a separate Kotlin file. Keep it
in its own work directory and report it separately from the shared constant.
"""

import argparse
import fcntl
import hashlib
import json
import os
from pathlib import Path
import queue
import re
import signal
import subprocess as sp
import sys
import threading
import time

from dev_stages import RUNTIME, instrument_stages, observe_stage, stage_issues


APPS = {"hello": ("minimal", "Hello, KtPane"), "notes": ("editor", "KtPane Notes")}
SOURCE = "webApp/src/App.kt"
LEAF = "webApp/src/Label.kt"
HOST = "src-tauri/src/main.rs"
TEXT = "KtPane 000000"
PROBE = """
    LaunchedEffect(Unit) {
        withFrameNanos { }
        check(KtPane.window.isMaximized() is DesktopResult.Ok)
        check(KtPane.window.setTitle("Bench/" + benchmarkLabel) is DesktopResult.Ok)
    }"""
NATIVE = """
    if title.starts_with("Bench/") {
        let actual = window.title().map_err(|e| e.to_string())?;
        println!("PROBE {} {}", std::process::id(), actual);
    }"""
FRAME = """
    if title.starts_with("Frame/") {
        let actual = window.title().map_err(|e| e.to_string())?;
        println!("FRAME {} {}", std::process::id(), actual);
    }"""
WINDOW = """
        .setup(|app| {
            use tauri::Manager;
            let window = app.get_webview_window("main").expect("benchmark window");
            let pid = std::process::id();
            window.on_window_event(move |event| {
                if matches!(event, tauri::WindowEvent::Focused(false)) {
                    println!("FOCUS {pid} 0");
                }
            });
            window.set_focus()?;
            std::thread::spawn(move || loop {
                // Report only a match, never the identity of another application.
                let view = window.clone();
                let request = std::path::Path::new("build/ktpane/benchmark-focus");
                if request.is_file() && std::fs::remove_file(request).is_ok() {
                    let _ = window.unminimize();
                    let _ = window.show();
                    let _ = window.set_focus();
                }
                let tick = move || {
                    use objc2_app_kit::{NSWindow, NSWindowOcclusionState};
                    let front = objc2_app_kit::NSWorkspace::sharedWorkspace()
                        .frontmostApplication()
                        .is_some_and(|app| app.processIdentifier() == pid as i32);
                    // SAFETY: Tauri owns the NSWindow. Borrow it only for
                    // this main-thread callback while its handle is alive.
                    let visible = view.ns_window().ok().is_some_and(|ptr| {
                        let window = unsafe { ptr.cast::<NSWindow>().as_ref() };
                        window.is_some_and(|w| w.isVisible() && w.isOnActiveSpace()
                            && w.occlusionState().contains(NSWindowOcclusionState::Visible))
                    });
                    let focused = front && visible && view.is_focused().unwrap_or(false);
                    println!("FOCUS {pid} {}", u8::from(focused));
                };
                if window.run_on_main_thread(tick).is_err() { break; }
                std::thread::sleep(std::time::Duration::from_millis(50));
            });
            Ok(())
        })"""
FRAME_KOTLIN = """
                val state = withFrameNanos { ready(); visibility() }
                check(dev.ktpane.sdk.KtPane.window.setTitle("Frame/" + benchmarkLabel + "/" + state) is dev.ktpane.sdk.DesktopResult.Ok)
            """
MANIFEST = "src-tauri/Cargo.toml"


def instrument_window(app, main, host):
    # AppKit is already a transitive dependency through the macOS host.
    manifest = app / MANIFEST
    manifest.write_text(
        replace_once(
            manifest.read_text(),
            "[dependencies]",
            '[dependencies]\nobjc2-app-kit = { version = "0.3", default-features = false, '
            'features = ["std", "NSWorkspace", "NSRunningApplication", "NSWindow", "libc"] }',
        )
    )
    main.write_text(
        replace_once(main.read_text(), " withFrameNanos { ready() } ", FRAME_KOTLIN)
    )
    text = replace_once(host.read_text(), NATIVE, NATIVE + FRAME)
    builder = "tauri::Builder::default()"
    host.write_text(replace_once(text, builder, builder + WINDOW))


def replace_once(text, old, new):
    if text.count(old) != 1:
        raise ValueError(f"Expected exactly one {old!r} in the template")
    return text.replace(old, new)


def split_label(app, code):
    # Both the UI and the native witnesses must read the edited value. Keep
    # the rest of the instrumented application identical to the main run.
    code = replace_once(code, f'internal const val benchmarkLabel = "{TEXT}"\n\n', "")
    (app / SOURCE).write_text(code)
    leaf = f'package dev.ktpane.app\n\ninternal val benchmarkLabel get() = "{TEXT}"\n'
    with (app / LEAF).open("x") as file:
        file.write(leaf)
    return leaf


def prepare(args):
    app = args.work / args.app
    marker = args.work / f".{args.app}.sha256"
    source, host = app / SOURCE, app / HOST
    leaf = getattr(args, "leaf", False)
    if not marker.exists():
        if app.exists():
            raise ValueError(f"Refusing to edit an existing unmarked project: {app}")
        template, original = APPS[args.app]
        sp.run(
            [
                args.cli,
                "new",
                args.app,
                "--template",
                template,
                "--id",
                f"dev.ktpane.bench.{args.app}",
            ],
            cwd=args.work,
            timeout=60,
            stdout=sys.stderr,
            check=True,
        )
        # Use one literal for both visible text and the native title. Ignore
        # Notes' own independent title changes, including its startup title.
        code = replace_once(
            source.read_text(), f'PaneText("{original}"', "PaneText(benchmarkLabel"
        )
        anchor = "@Composable\nfun App() {"
        code = replace_once(
            code,
            anchor,
            f'internal const val benchmarkLabel = "{TEXT}"\n\n'
            + anchor
            + ("" if args.before_frame else PROBE),
        )
        if args.before_frame:
            main = source.with_name("Main.kt")
            entry = "suspend fun main() {"
            main.write_text(
                replace_once(
                    main.read_text(),
                    entry,
                    """
private fun visibility(): String = js("document.visibilityState")

suspend fun main() {
    check(dev.ktpane.sdk.KtPane.window.isMaximized() is dev.ktpane.sdk.DesktopResult.Ok)
    check(dev.ktpane.sdk.KtPane.window.setTitle("Bench/" + benchmarkLabel + "/" + visibility()) is dev.ktpane.sdk.DesktopResult.Ok)""",
                )
            )
        native = "window.set_title(&title).map_err(|e| e.to_string())?;"
        host.write_text(replace_once(host.read_text(), native, native + NATIVE))
        source.write_text(code)
        if args.before_frame:
            # Several seconds of occlusion can suspend WebKit's animation frames.
            # Use only in a disposable test app, with the same size in both arms.
            path = app / "src-tauri/tauri.conf.json"
            config = json.loads(path.read_text())
            config["app"]["windows"][0].update(
                backgroundThrottling="disabled",
            )
            if args.foreground:
                config["app"]["windows"][0].update(
                    alwaysOnTop=True, visibleOnAllWorkspaces=True, focus=True
                )
                instrument_window(app, main, host)
                if args.stages:
                    from dev_input import instrument_input

                    code = instrument_input(app, main, host, code)
                    source.write_text(code)
                    instrument_stages(app, main, host, replace_once)
            path.write_text(json.dumps(config, indent=2))
        if leaf:
            code = split_label(app, code)
        marker.write_text(
            fingerprint(app, code, args.before_frame, args.foreground, args.stages)
        )
    if leaf != (app / LEAF).exists():
        raise ValueError("Different edit pattern. Use a new --work directory.")
    source = app / LEAF if leaf else source
    code = re.sub(r'(?<= = ")KtPane [0-9]{6}(?=")', TEXT, source.read_text())
    digest = fingerprint(app, code, args.before_frame, args.foreground, args.stages)
    if digest != marker.read_text():
        raise ValueError("Benchmark sources were modified. Use a new --work directory.")
    return app, code, digest


def fingerprint(app, code, before_frame, foreground=False, stages=False):
    h = hashlib.sha256(code.encode())
    if (app / LEAF).is_file():
        h.update((app / SOURCE).read_bytes())
    for path in (HOST, "webApp/src/Main.kt", "src-tauri/tauri.conf.json"):
        h.update((app / path).read_bytes())
    h.update(bytes([before_frame]))
    if foreground:
        h.update((app / MANIFEST).read_bytes())
    if stages:
        h.update((app / RUNTIME).read_bytes())
    return h.hexdigest()


def save(source, code, index):
    title = f"KtPane {index:06d}"
    updated = replace_once(code, TEXT, title)
    temp = source.with_suffix(".benchmark-tmp")
    start = time.perf_counter()
    temp.write_text(updated)
    temp.replace(source)
    return start, "Bench/" + title


class Foreground:
    """Bracket each save with live native samples and retain intervening losses."""

    GAP = 0.5

    def __init__(self, app):
        self.request = app / "build/ktpane/benchmark-focus"
        self.changed = threading.Condition()
        self.samples = []
        self.requests = 0
        self.last_request = time.monotonic()

    def sample(self, stamp, pid, focused):
        with self.changed:
            self.samples.append((stamp, pid, focused))
            self.changed.notify_all()

    def begin(self, pid, timeout):
        start = time.perf_counter()
        with self.changed:
            while True:
                now = time.perf_counter()
                recent = self.samples[-3:]
                if (
                    len(recent) == 3
                    and now - recent[0][0] < self.GAP
                    and all(p == pid and ok for _, p, ok in recent)
                ):
                    return len(self.samples) - 1
                if now - start >= timeout:
                    raise TimeoutError(
                        "Cannot confirm the benchmark window is frontmost"
                    )
                # The test host is the only process that can act on this signal.
                # Never change focus during the measured interval.
                if (
                    self.requests < 3
                    and now - start > 2
                    and time.monotonic() - self.last_request >= 30
                ):
                    self.request.touch()
                    self.requests += 1
                    self.last_request = time.monotonic()
                self.changed.wait(0.1)

    def finish(self, index, pid, end, metrics):
        with self.changed:
            self.changed.wait_for(lambda: self.samples[-1][0] >= end, self.GAP)
            series = self.samples[index:]
        gap = max((b[0] - a[0] for a, b in zip(series, series[1:])), default=0)
        issues = []
        if series[-1][0] < end or gap > self.GAP:
            issues.append("missing focus samples")
        if any(p != pid or not ok for _, p, ok in series):
            issues.append("lost native focus")
        if metrics.get("visibility") != "visible":
            issues.append("Wasm entry not visible")
        if metrics.get("frame_visibility") != "visible":
            issues.append("Compose frame not visible")
        if "ready_ms" not in metrics:
            issues.append("no App ready")
        metrics.update(
            focus_samples=len(series),
            max_focus_gap_ms=round(gap * 1000, 3),
            focus_requests=self.requests,
            rejected=issues,
        )
        return not issues


def read_events(child, events, log, foreground=None):
    for line in child.stdout:
        stamp = time.perf_counter()
        if foreground and (m := re.fullmatch(r"FOCUS (\d+) ([01])", line.strip())):
            foreground.sample(stamp, int(m[1]), m[2] == "1")
        else:
            events.put((stamp, line.strip()))
        print(f"{stamp:.6f}", line.rstrip(), file=log, flush=True)
    events.put((time.perf_counter(), None))


def compiler_rss(pid):
    if pid is None:
        return None
    snapshot = sp.run(
        ["ps", "-p", str(pid), "-o", "rss="], text=True, capture_output=True, timeout=5
    )
    return int(snapshot.stdout.strip()) if snapshot.returncode == 0 else None


def observe(
    events,
    start,
    revision,
    title,
    state,
    timeout,
    before_frame,
    foreground=False,
    stages=False,
):
    result = {}
    required = ["assets_ms", "ipc_ms"]
    if not before_frame:
        required.append("ready_ms")
    while True:
        probed = all(key in result for key in required)
        deadline = start + timeout
        if probed:
            if foreground:
                if "ready_ms" in result and "frame_ms" in result:
                    if (
                        not stages
                        or "input_error" in result
                        or ("page" in result and "input_ms" in result)
                    ):
                        break
                    deadline = min(deadline, start + result["frame_ms"] / 1000 + 5)
            elif result.get("visibility") != "visible" or "ready_ms" in result:
                break
            if not foreground or result["visibility"] != "visible":
                deadline = min(deadline, start + result["ipc_ms"] / 1000 + 3)
        try:
            stamp, line = events.get(timeout=max(0, deadline - time.perf_counter()))
        except queue.Empty:
            if probed or (foreground and revision > 1 and "assets_ms" in result):
                break
            raise TimeoutError(
                f"Timed out waiting for revision {revision}: {result}"
            ) from None
        if line is None or "Keeping frontend" in line:
            raise RuntimeError(line or "ktpane dev exited before the probe completed")
        ms = round((stamp - start) * 1000, 3)
        if stages:
            observe_stage(line, ms, result, state, revision, title)
        if m := re.search(r"Fast compiler started \(pid (\d+)\)", line):
            state["jvm_pid"] = int(m[1])
        if m := re.search(r"Fast compiler: compile (\d+) ms, link (\d+) ms", line):
            result.update(compile_ms=int(m[1]), link_ms=int(m[2]))
        if revision == 1 and line.startswith("Preview "):
            result["assets_ms"] = ms
        if m := re.match(r"Frontend (\d+) ready \(([^)]+)\)", line):
            if int(m[1]) != revision:
                raise RuntimeError(f"Unexpected asset revision: {line}")
            result.update(assets_ms=ms, backend=m[2])
        if m := re.match(r"(PROBE|FRAME) (\d+) (.+)", line):
            pid = int(m[2])
            actual = m[3]
            is_frame = m[1] == "FRAME"
            if before_frame:
                actual, visibility = actual.rsplit("/", 1)
            if is_frame:
                actual = actual.replace("Frame/", "Bench/", 1)
            if (
                foreground
                and pid == state.get("pid")
                and re.fullmatch(r"Bench/KtPane \d{6}", actual)
                and actual < title
            ):
                # A timed-out attempt may finish while the next save is underway.
                continue
            if state.setdefault("pid", pid) != pid or actual != title:
                raise RuntimeError(
                    f"Expected {title} on PID {state['pid']}, got {line}"
                )
            if is_frame and foreground:
                result.update(frame_ms=ms, frame_visibility=visibility)
            elif not is_frame:
                result.update(ipc_ms=ms, title=m[3])
                if before_frame:
                    result["visibility"] = visibility
        if m := re.match(r"App ready\s+revision (\d+) \(([^)]+)\)", line):
            if before_frame and int(m[1]) < revision:
                continue
            if int(m[1]) != revision:
                raise RuntimeError(f"Unexpected app revision: {line}")
            result.update(ready_ms=ms, backend=m[2])
    if stages and revision > 1 and "frame_ms" in result and "page" in result:
        result["reload_ms"] = round(result["frame_ms"] - result["assets_ms"], 3)
        # Includes notification delivery, navigation setup and native frame IPC.
        result["outside_navigation_ms"] = round(
            result["reload_ms"] - result["page"]["navigation_to_frame_ms"], 3
        )
    return dict(result, **state, jvm_rss_kib=compiler_rss(state.get("jvm_pid")))


def stop(child):
    if child.poll() is None:
        # Give the watcher time to drop its own Tauri, JVM and build jobs.
        child.send_signal(signal.SIGINT)
        try:
            child.wait(timeout=15)
        except sp.TimeoutExpired:
            # Rust creates separate job groups, all in this dedicated session.
            for pid in sp.check_output(["ps", "-axo", "pid="], text=True).split():
                try:
                    if os.getsid(int(pid)) == child.pid:
                        os.kill(int(pid), signal.SIGKILL)
                except (ProcessLookupError, PermissionError):
                    pass
            child.kill()
            child.wait(timeout=10)


def completed(path, identity):
    attempts = valid = 0
    if path.exists():
        with path.open("r+b") as history:
            while raw := history.readline():
                if not raw.endswith(b"\n"):
                    # A killed process can leave an incomplete last record.
                    history.truncate(history.tell() - len(raw))
                    break
                row = json.loads(raw)
                if any(row.get(k) != v for k, v in identity.items()):
                    raise ValueError(
                        f"Different CLI or template in {path}. Use a new --work."
                    )
                if row["kind"] in ("edit", "rejected"):
                    attempts += 1
                    valid += row["kind"] == "edit"
                    if row["edit"] != attempts:
                        raise ValueError(f"Non-consecutive edits in {path}")
    return attempts, valid


def benchmark(args):
    app, code, digest = prepare(args)
    source = app / (LEAF if getattr(args, "leaf", False) else SOURCE)
    stem = args.work / f"{args.app}-{args.mode}"
    path = stem.with_suffix(".jsonl")
    identity = dict(
        app=args.app,
        mode=args.mode,
        endpoint="stages"
        if args.stages
        else "foreground"
        if args.foreground
        else "wasm"
        if args.before_frame
        else "frame",
        source_sha256=digest,
        cli_sha256=hashlib.sha256(args.cli.read_bytes()).hexdigest(),
    )
    if source == app / LEAF:
        identity["pattern"] = "leaf"
    first, valid = completed(path, identity)
    if args.first_only and path.exists():
        raise ValueError("Use a fresh --work for every first save")
    if valid >= args.edits:
        print(f"Already completed {valid} edits in {path}", file=sys.stderr)
        return
    session = time.time_ns()
    events = queue.Queue()
    state = {}
    focus = Foreground(app) if args.foreground else None
    command = [args.cli, "dev"] + (["--fast"] if args.mode == "fast" else [])
    with path.open("a") as out, stem.with_suffix(".log").open("a") as log:
        _, title = save(source, code, first)
        print("SESSION", session, "START AFTER", first, file=log, flush=True)
        start = time.perf_counter()
        child = sp.Popen(
            command,
            env={**os.environ, "KTPANE_LINK_TIMINGS": "1"} if args.stages else None,
            cwd=app,
            text=True,
            errors="replace",
            start_new_session=True,
            stdout=sp.PIPE,
            stderr=sp.STDOUT,
        )
        reader = threading.Thread(
            target=read_events, args=(child, events, log, focus), daemon=True
        )
        try:
            reader.start()
            initial_frame = None
            for revision, index in enumerate(range(first, 1_000_000), 1):
                if revision > 1:
                    if revision == 2 and args.first_only:
                        if initial_frame is None:
                            raise RuntimeError(
                                "No visible startup frame for first save"
                            )
                        time.sleep(
                            max(0, initial_frame + args.settle - time.perf_counter())
                        )
                    else:
                        time.sleep(args.settle)
                    if focus:
                        # Do not steal focus or silently turn a missed cold
                        # save into a fully preheated edit.
                        sample = focus.begin(
                            state["pid"], 0.045 if args.first_only else args.timeout
                        )
                    start, title = save(source, code, index)
                timeout = args.startup_timeout if revision == 1 else args.timeout
                metrics = observe(
                    events,
                    start,
                    revision,
                    title,
                    state,
                    timeout,
                    args.before_frame,
                    args.foreground,
                    args.stages,
                )
                if (
                    revision == 1
                    and args.first_only
                    and metrics.get("frame_visibility") == "visible"
                ):
                    initial_frame = start + metrics["frame_ms"] / 1000
                if revision == 2 and args.first_only:
                    metrics["after_frame_ms"] = round((start - initial_frame) * 1000, 3)
                kind = "startup" if revision == 1 else "edit"
                if kind == "edit":
                    if focus:
                        focus.finish(sample, state["pid"], time.perf_counter(), metrics)
                    if args.stages:
                        metrics["rejected"].extend(
                            stage_issues(metrics, args.mode == "fast")
                        )
                    if (
                        args.first_only
                        and metrics["after_frame_ms"] > args.settle * 1000 + 50
                    ):
                        metrics["rejected"].append(
                            "first-save timing outside tolerance"
                        )
                    if metrics.get("rejected"):
                        kind = "rejected"
                    else:
                        valid += 1
                row = dict(
                    identity,
                    session=str(session),
                    revision=revision,
                    edit=index,
                    kind=kind,
                    **metrics,
                )
                data = json.dumps(row)
                print(data, file=out, flush=True)
                print(data, flush=True)
                if valid >= args.edits or (revision == 2 and args.first_only):
                    break
                if index - valid > args.max_rejected:
                    raise RuntimeError(
                        "Too many invalid foreground attempts. See the JSONL log."
                    )
            else:
                raise RuntimeError("No benchmark labels left for retries")
        finally:
            stop(child)
            reader.join(timeout=5)
            save(source, code, 0)


def main():
    parser = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter
    )
    parser.add_argument("--cli", type=Path, required=True)
    parser.add_argument("--work", type=Path, required=True)
    parser.add_argument("--app", choices=APPS, required=True)
    parser.add_argument("--mode", choices=("default", "fast"), required=True)
    parser.add_argument("--edits", type=int, default=30)
    parser.add_argument(
        "--before-frame",
        action="store_true",
        help="Probe at Wasm main entry, before Compose frames, on macOS 14+",
    )
    parser.add_argument(
        "--foreground",
        action="store_true",
        help="Raise and verify the benchmark window during each edit on macOS 14+",
    )
    parser.add_argument(
        "--leaf",
        action="store_true",
        help="Use a separate Label.kt getter. Requires a separate --work with --stages.",
    )
    parser.add_argument("--max-rejected", type=int, default=10)
    parser.add_argument(
        "--stages",
        action="store_true",
        help="Trace fast linking, WebView and native input on macOS",
    )
    parser.add_argument(
        "--first-only",
        action="store_true",
        help="One foreground save at --settle seconds after the first frame",
    )
    parser.add_argument("--startup-timeout", type=float, default=900)
    parser.add_argument("--timeout", type=float, default=120)
    parser.add_argument("--settle", type=float, default=0.5)
    args = parser.parse_args()
    if args.leaf and (not args.stages or args.first_only):
        parser.error("--leaf requires --stages and a continuous session")
    if args.first_only or args.stages:
        args.foreground = True
    if args.first_only:
        args.edits = 1
    if args.foreground:
        if sys.platform != "darwin":
            parser.error("--foreground requires macOS 14+")
        args.before_frame = True
    if (
        not 1 <= args.edits <= 999999
        or min(args.startup_timeout, args.timeout) <= 0
        or args.settle < 0
        or args.max_rejected < 0
    ):
        parser.error("Invalid edit count or timing")
    args.cli = args.cli.resolve(strict=True)
    args.work = args.work.resolve()
    args.work.mkdir(parents=True, exist_ok=True)
    signal.signal(signal.SIGTERM, signal.default_int_handler)
    with (args.work / ".dev-performance.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        benchmark(args)


if __name__ == "__main__":
    main()
