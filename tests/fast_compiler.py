"""Opt-in integration check using a real Kotlin toolchain and a stub Tauri host.

Run on macOS or Linux with python3 tests/fast_compiler.py target/release/ktpane.
Uses a new project, temporary build files, and the normal local dependency cache.
"""

import argparse
import hashlib
import json
import math
import os
from pathlib import Path
import queue
import re
import signal
import subprocess
import tempfile
import threading
import time
from urllib.error import HTTPError
from urllib.request import urlopen
import zipfile


def link_timing(line):
    """Check the opt-in stderr record independently of the worker protocol."""
    record = json.loads(line.removeprefix("KTPANE_LINK "))
    assert record["kind"] in ("warmup", "edit"), record
    phases = (
        "config_ms",
        "cache_ms",
        "decode_ms",
        "whole_world_ms",
        "generate_ms",
        "write_ms",
        "other_ms",
    )
    for key in (*phases, "link_ms", "seed_ms"):
        value = record[key]
        assert type(value) in (int, float), record
        assert math.isfinite(value) and value >= 0, record
    # Each interval is independently truncated to a microsecond. Seeding is
    # measured separately, outside the link and only during worker warmup.
    assert abs(sum(record[k] for k in phases) - record["link_ms"]) <= 0.007, record
    assert all(record[k] > 0 for k in phases if k != "other_ms"), record
    if record["kind"] == "edit":
        assert record["seed_ms"] == 0, record
    # Kotlin truncates each IC stopwatch lap to whole milliseconds. A missing
    # dependency re-link pass is distinct from an observed sub-ms pass.
    ic = record["ic_ms"]
    core = {
        "klibs",
        "hashes",
        "signatures",
        "dirty_ir",
        "deps",
        "init",
        "intrinsics",
        "artifacts",
        "lowering",
        "fragments",
        "commit",
    }
    assert core <= set(ic) <= core | {"deps_ir", "all_ir"}, record
    assert all(type(v) is int and v >= 0 for v in ic.values()), record
    assert 0 < sum(ic.values()) <= record["cache_ms"], record
    return record


def script(path, body):
    path.write_text("#!/bin/sh\nset -eu\n" + body + "\n")
    path.chmod(0o700)


def gone(pid):
    try:
        os.kill(pid, 0)
    except ProcessLookupError:
        return True
    return False


def klib_entries(path):
    # Container timestamps are irrelevant. Compare every encoded Kotlin IR,
    # resource and metadata entry with the standard compiler's output.
    with zipfile.ZipFile(path) as archive:
        return {name: archive.read(name) for name in archive.namelist()}


def run(cli, work):
    root = work / "example"
    subprocess.run([cli, "new", root, "--id", "dev.ktpane.test.fast"], check=True)
    script(
        work / "cargo",
        """echo '{"reason":"compiler-artifact","target":{"kind":["bin"]},"executable":"'"$PWD"'/host"}'""",
    )
    script(root / "host", "echo HOST_STARTED\nexec sleep 600")
    src = root / "webApp/src/App.kt"
    original = src.read_text()
    assert "Hello, KtPane" in original
    env = dict(
        os.environ,
        PATH=str(work) + os.pathsep + os.environ["PATH"],
        KTPANE_FAST_IDLE_SECS="4",
        KTPANE_LINK_TIMINGS="1",
    )
    child = subprocess.Popen(
        [cli, "dev", "--fast"],
        cwd=root,
        env=env,
        start_new_session=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
    )
    events = queue.Queue()
    workers = []
    seeded = threading.Event()
    links = []
    pending_link = None

    def read():
        for line in child.stdout:
            print(line.rstrip(), flush=True)
            if m := re.search(r"Fast compiler started \(pid (\d+)\)", line):
                workers.append(int(m[1]))
            if "Reused Kotlin Toolchain dependency cache (private copy)" in line:
                seeded.set()
            events.put(line)
        events.put(None)

    def wait(fragment):
        nonlocal pending_link
        until = time.monotonic() + 180
        while True:
            line = events.get(timeout=max(0, until - time.monotonic()))
            if line is None:
                raise RuntimeError(f"Watcher exited before {fragment}")
            if line.startswith("KTPANE_LINK "):
                assert pending_link is None, "missing legacy timing line"
                record = link_timing(line)
                links.append(record)
                if record["kind"] == "edit":
                    pending_link = int(record["link_ms"])
            if m := re.match(r"Fast compiler: compile \d+ ms, link (\d+) ms", line):
                assert int(m[1]) == pending_link, (line, pending_link)
                pending_link = None
            if fragment in line:
                return line.strip()
            if any(
                s in line
                for s in [
                    "Keeping frontend",
                    "Fast compiler fallback",
                    "Fast compiler waiting",
                    " ready (Kotlin)",
                    " ready (fast)",
                ]
            ):
                raise RuntimeError(f"Expected {fragment}, got {line}")

    def save(label):
        src.write_text(original.replace("Hello, KtPane", label))

    def fetch(path):
        with urlopen(url + path, timeout=10) as response:
            return response.read()

    def check_skiko():
        disk = root / "build/ktpane/web/skiko.mjs"
        with urlopen(url + "/skiko.wasm", timeout=10) as raw:
            assert raw.headers["Cache-Control"] == "no-store"
            wasm = raw.read()
        digest = hashlib.sha256(wasm).hexdigest()
        uri = "/skiko.wasm?sha256=" + digest
        assert uri[1:].encode() in fetch("/skiko.mjs")
        assert b"?sha256=" not in disk.read_bytes()
        with urlopen(url + uri, timeout=10) as response:
            assert "immutable" in response.headers["Cache-Control"]
            assert response.read() == wasm
        try:
            urlopen(url + uri + "stale", timeout=10)
        except HTTPError as error:
            assert error.code == 409 and error.headers["Cache-Control"] == "no-store"
            error.close()
        else:
            raise AssertionError("A stale digest must not return new bytes")

    def snapshot():
        return fetch("/__ktpane/revision"), hashlib.sha256(
            fetch("/webApp.wasm")
        ).digest()

    def official():
        task = root / "build/tasks"
        return [
            hashlib.sha256((task / rel).read_bytes()).digest()
            for rel in (
                "_webApp_compileWasmJs/webApp.klib",
                "_webApp_buildWasmJsAppWasmJsDebug/webApp.wasm",
            )
        ]

    def linker_cache():
        cache = (
            root
            / "build/artifacts/CompiledWebArtifact/webAppwasmJsdebug/kotlin-ic-data"
        )
        return {
            p.relative_to(cache): hashlib.sha256(p.read_bytes()).digest()
            for p in cache.rglob("*")
            if p.is_file()
        }

    reader = threading.Thread(target=read, daemon=True)
    reader.start()
    try:
        url = wait("Preview  ").split()[-1]
        assert url.startswith("http://127.0.0.1:")
        wait("HOST_STARTED")
        check_skiko()
        baseline = snapshot()
        initial = official()
        initial_cache = linker_cache()
        assert initial_cache
        save("Fast revision")
        wait("Frontend 2 ready (fast)")
        assert [row["kind"] for row in links] == ["warmup", "edit"]
        assert links[0]["seed_ms"] > 0 and pending_link is None
        good = snapshot()
        assert good[0] == b"2" and good[1] != baseline[1] and official() == initial
        assert seeded.is_set(), "first link rebuilt the dependency cache"
        assert linker_cache() == initial_cache
        assert b"Fast revision" in fetch("/webApp.wasm")
        assert len(workers) == 1
        src.write_text(original + "\nfun broken( =\n")
        wait("Keeping frontend 2")
        assert len(links) == 2, "source errors must not report a successful link"
        assert good == snapshot()
        save("Corrected revision")
        wait("Frontend 3 ready (fast)")
        assert len(workers) == 1
        updated = snapshot()
        assert updated[1] != good[1] and official() == initial
        wait("Fast compiler stopped (idle)")
        assert gone(workers[-1])
        # Same length, valid filename and header. A static edit must reuse
        # exactly the bytes which produced the last successful revision.
        [private_js] = (root / "build/ktpane").glob("fast-*/out/webApp.mjs")
        original_js = fetch("/webApp.mjs")
        assert private_js.read_bytes() == original_js
        private_js.write_bytes(b"x" * len(original_js))
        css = root / "web-static/ktpane.css"
        css.write_text(css.read_text() + "\n/* reloaded */\n")
        wait("Frontend 4 ready (static)")
        assert len(links) == 3, "static refresh should reuse the previous link"
        assert snapshot()[1] == updated[1] and b"reloaded" in fetch("/ktpane.css")
        assert fetch("/webApp.mjs") == original_js
        assert (root / "build/ktpane/web/webApp.mjs").read_bytes() == original_js
        save("Restarted")
        wait("Frontend 5 ready (fast)")
        assert len(workers) == 2 and workers[0] != workers[1]
        restarted = snapshot()
        assert restarted[1] != updated[1]
        assert linker_cache() == initial_cache
        # Target only this watcher's dedicated compiler subprocess.
        os.kill(workers[-1], signal.SIGKILL)
        save("Standard recovery")
        wait("Fast compiler fallback")
        wait("Frontend 6 ready (Kotlin)")
        recovered = snapshot()
        assert recovered[0] == b"6" and recovered[1] != restarted[1]
        save("Fast again")
        wait("Frontend 7 ready (fast)")
        assert len(workers) == 3 and snapshot()[1] != recovered[1]
        previous = workers[-1]
        extra = src.with_name("Extra.kt")
        extra.write_text("package dev.ktpane.app\nfun extra() = 7\n")
        wait("Frontend 8 ready (Kotlin)")
        # A compatible full build now preheats its replacement immediately.
        assert gone(previous)
        assert len(workers) == 4 and workers[-1] != previous and not gone(workers[-1])
        save("Before interrupt")
        wait("Frontend 9 ready (fast)")
        assert len(workers) == 4
        # A save arriving mid-build must supersede the previous edit.
        save("KtPane_Superseded_001")
        wait("Building frontend revision 10")
        save("KtPane_Final_002")
        wait("Newer edit detected")
        wait("Frontend 10 ready (fast)")
        # Successful but superseded links count here, not as published pages.
        assert sum(row["kind"] == "edit" for row in links) == 7
        assert pending_link is None
        final = {
            name: fetch("/webApp." + name)
            for name in ["wasm", "import-object.mjs", "js-builtins.mjs", "mjs"]
        }
        private = klib_entries(root / "build/ktpane/compiler-v1/klib/webApp.klib")
    finally:
        if child.poll() is None:
            child.send_signal(signal.SIGINT)
        child.wait(timeout=15)
        reader.join(timeout=5)
    assert all(gone(pid) for pid in workers)
    assert not list((root / "build/ktpane").glob("fast-*"))
    subprocess.run([cli, "web"], cwd=root, check=True, timeout=180)
    assert private == klib_entries(
        root / "build/tasks/_webApp_compileWasmJs/webApp.klib"
    )
    for name, artifact in final.items():
        reference = root / "build/ktpane/web" / ("webApp." + name)
        if name == "wasm":
            # Independent incremental link caches can number functions
            # differently after adding a file. Verify the actual text compiled
            # into both modules, including rejection of the superseded save.
            for data in (artifact, reference.read_bytes()):
                assert b"KtPane_Final_002" in data
                assert b"KtPane_Superseded_001" not in data
                assert b"Before interrupt" not in data
        else:
            assert reference.read_bytes() == artifact, name
    print(
        "PASS: link phase accounting, private dependency seed, unchanged official cache, private outputs, "
        "errors, idle, static, crash fallback, structural changes, "
        f"superseded saves, shutdown, {len(private)} matching KLIB entries, JS equality "
        "and final Wasm revision"
    )


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("cli", type=Path)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="ktpane-fast-check-") as tmp:
        run(args.cli.resolve(strict=True), Path(tmp).resolve())
