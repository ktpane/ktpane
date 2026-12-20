"""Compare Kotlin 2.5 incremental Wasm rebuilds with a stub host on macOS/Linux.

python3 -Bu tests/dev_ir.py --cli target/release/ktpane --work /tmp/ir --rounds 5

Every edit changes one ASCII character of a used literal in the same project.
All five patterns are present throughout. A separate setup cycle absorbs the
first edits and the remaining cycles rotate order to share JVM warmup effects.
"""

import argparse
import hashlib
import json
import os
from pathlib import Path
import queue
import re
import signal
from statistics import median
import subprocess
import tempfile
import threading
import time

from fast_compiler import link_timing, script


APPS = {"hello": ("minimal", "Hello, KtPane"), "notes": ("editor", "KtPane Notes")}
CASES = ("const", "val", "function", "local", "leaf")


def prepare(src, original):
    app = src / "App.kt"
    main = src / "Main.kt"
    before = f'PaneText("{original}"'
    if (
        app.read_text().count(before) != 1
        or main.read_text().count("suspend fun main() {") != 1
    ):
        raise ValueError("Unexpected template")
    shared = "irConst + irVal + irFunction()"
    app.write_text(
        app.read_text().replace(before, f'PaneText({shared} + "local_0" + irLeaf()')
        + """
internal const val irConst = "const_0"
internal val irVal = "val_0"
internal fun irFunction() = "function_0"
"""
    )
    main.write_text(
        main.read_text().replace(
            "suspend fun main() {", f"suspend fun main() {{\n    println({shared})"
        )
    )
    (src / "Leaf.kt").write_text(
        'package dev.ktpane.app\ninternal fun irLeaf() = "leaf_0"\n'
    )


def order(rounds):
    for cycle in range(rounds + 1):
        i = cycle % len(CASES)
        for case in CASES[i:] + CASES[:i]:
            yield cycle, case


def save(src, case, cycle):
    file = src / ("Leaf.kt" if case == "leaf" else "App.kt")
    before = f"{case}_{cycle % 10}"
    after = f"{case}_{(cycle + 1) % 10}"
    old = file.read_text()
    if old.count(before) != 1:
        raise ValueError(f"Missing unique {before}")
    draft = file.with_suffix(".tmp")
    draft.write_text(old.replace(before, after))
    draft.replace(file)
    return before, after


def observe(events, revision):
    until = time.monotonic() + 180
    ir = timing = compile_ms = None
    while True:
        line = events.get(timeout=max(0, until - time.monotonic()))
        if line is None or any(
            token in line
            for token in [
                "Keeping frontend",
                "Fast compiler fallback",
                "Fast compiler waiting",
            ]
        ):
            raise RuntimeError(f"Watcher failed before revision {revision}: {line}")
        if revision == 1 and "HOST_STARTED" in line:
            return
        if line.startswith("KTPANE_IR "):
            record = json.loads(line.removeprefix("KTPANE_IR "))
            if record["kind"] == "edit":
                if ir is not None:
                    raise ValueError("Multiple IR rebuilds for one edit")
                ir = record
        elif line.startswith("KTPANE_LINK "):
            record = link_timing(line)
            if record["kind"] == "edit":
                if timing is not None:
                    raise ValueError("Multiple links for one edit")
                timing = record
        elif m := re.match(r"Fast compiler: compile (\d+) ms, link (\d+) ms", line):
            compile_ms = int(m[1])
            if not timing or int(timing["link_ms"]) != int(m[2]):
                raise ValueError("Missing or mismatched link timing")
        elif re.match(r"Frontend \d+ ready", line):
            if (
                f"Frontend {revision} ready (fast)" not in line
                or ir is None
                or compile_ms is None
            ):
                raise ValueError(f"Incomplete revision {revision}: {line}")
            return dict(ir=ir, timing=timing, compile_ms=compile_ms)


def check_rebuild(ir, case):
    # Kotlin's partial-rebuild log identifies names separately from the
    # actual freshly generated fragments. Check both before reporting counts.
    source = "Leaf.kt" if case == "leaf" else "App.kt"
    if (
        not 0 < ir["rebuilt"] < ir["total"]
        or ir["rebuilt"] != len(ir["files"])
        or source not in {f["file"] for f in ir["files"]}
        or ir["functions"] < 1
        or ir["globals"] < 0
    ):
        raise ValueError(f"Incomplete IR diagnosis for {case}: {ir}")


def measure(cli, work, app, rounds):
    template, original = APPS[app]
    with (
        tempfile.TemporaryDirectory(prefix=app + "-", dir=work) as tmp,
        (work / f"{app}.log").open("x") as log,
        (work / f"{app}.jsonl").open("x") as results,
    ):
        folder = Path(tmp)
        root = folder / app
        subprocess.run(
            [cli, "new", root, "--template", template, "--id", f"dev.ktpane.ir.{app}"],
            check=True,
        )
        src = root / "webApp/src"
        prepare(src, original)
        script(
            folder / "cargo",
            """echo '{"reason":"compiler-artifact","target":{"kind":["bin"]},"executable":"'"$PWD"'/host"}'""",
        )
        script(root / "host", "echo HOST_STARTED\nexec sleep 1800")
        child = subprocess.Popen(
            [cli, "dev", "--fast"],
            cwd=root,
            env=dict(
                os.environ,
                PATH=tmp + os.pathsep + os.environ["PATH"],
                KTPANE_LINK_TIMINGS="1",
                KTPANE_IR_STATS="1",
            ),
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            start_new_session=True,
        )
        events = queue.Queue()

        def read():
            for line in child.stdout:
                print(line, end="", file=log, flush=True)
                events.put(line)
            events.put(None)

        reader = threading.Thread(target=read, daemon=True)
        reader.start()
        try:
            observe(events, 1)
            for revision, (cycle, case) in enumerate(order(rounds), start=2):
                before, after = save(src, case, cycle)
                row = observe(events, revision)
                check_rebuild(row["ir"], case)
                wasm = (root / "build/ktpane/web/webApp.wasm").read_bytes()
                if before.encode() in wasm or after.encode() not in wasm:
                    raise ValueError(
                        f"Unexpected Wasm contents on {case} revision {revision}"
                    )
                row.update(app=app, cycle=cycle, case=case, revision=revision)
                print(json.dumps(row), file=results, flush=True)
                print(app, cycle, case, row["timing"]["link_ms"], row["ir"])
        finally:
            if child.poll() is None:
                child.send_signal(signal.SIGINT)
            child.wait(timeout=15)
            reader.join(timeout=5)


def summarize(rows, rounds):
    if [(r["cycle"], r["case"]) for r in rows] != list(order(rounds)):
        raise ValueError("Missing, extra, or reordered IR measurements")
    for row in rows:
        check_rebuild(row["ir"], row["case"])
    warm = [r for r in rows if r["cycle"]]
    reference = {
        r["cycle"]: r["timing"]["link_ms"] for r in warm if r["case"] == "const"
    }
    result = {}
    for case in CASES:
        samples = [r for r in warm if r["case"] == case]
        ratios = [r["timing"]["link_ms"] / reference[r["cycle"]] for r in samples]
        scopes = []
        for sample in samples:
            if sample["ir"] not in scopes:
                scopes.append(sample["ir"])
        result[case] = dict(
            compile_ms=median(r["compile_ms"] for r in samples),
            link_ms=median(r["timing"]["link_ms"] for r in samples),
            dirty_ir_ms=median(r["timing"]["ic_ms"]["dirty_ir"] for r in samples),
            lowering_ms=median(r["timing"]["ic_ms"]["lowering"] for r in samples),
            paired_link_ratio=round(median(ratios), 4),
            faster_than_const=sum(ratio < 1 for ratio in ratios),
            ir=scopes,
        )
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cli", type=Path, required=True)
    parser.add_argument("--work", type=Path, required=True)
    parser.add_argument("--rounds", type=int, default=5)
    args = parser.parse_args()
    cli = args.cli.resolve(strict=True)
    if args.rounds < 1:
        parser.error("Expected positive rounds")
    work = args.work.resolve()
    work.mkdir(parents=True, exist_ok=False)
    summary = dict(
        cli_sha256=hashlib.sha256(cli.read_bytes()).hexdigest(), rounds=args.rounds
    )
    for app in APPS:
        measure(cli, work, app, args.rounds)
        raw = (work / f"{app}.jsonl").read_text().splitlines()
        summary[app] = summarize([json.loads(line) for line in raw], args.rounds)
        (work / "summary.json").write_text(json.dumps(summary, indent=2) + "\n")


if __name__ == "__main__":
    main()
