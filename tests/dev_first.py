"""Repeat independent --first-only samples with a matched Kotlin dependency cache.

Each trial starts its own CLI, JVM, Tauri and WebView. Only the official
Kotlin build (compiled against a different app label) is restored. Alternate
which mode goes first. Failed launches, missed timing and focus loss remain on
disk, with no retry inside the session. Use an empty --work on an unlocked Mac.
"""

import argparse
from collections import Counter
import contextlib
import fcntl
import hashlib
import json
import os
from pathlib import Path
import shutil
import signal
import subprocess
import sys
import tempfile

import dev_performance as bench

MODES = ("fast", "default")


def order(round_index):
    modes = MODES if round_index % 2 == 0 else MODES[::-1]
    return [(app, mode) for app in bench.APPS for mode in modes]


def prepare_seed(args, root):
    app, code, digest = bench.prepare(args)
    # A different literal forces compile/link traces during the measured
    # startup. A complete cache hit cannot configure this version of --fast.
    bench.save(app / bench.SOURCE, code, 999999)
    wrapper = [app / "kotlin"]
    if cache := os.environ.get("KTPANE_KOTLIN_CACHE_DIR"):
        wrapper.append("--shared-cache-dir=" + str(Path(cache).absolute()))
    with (root / f"prime-{args.app}.log").open("w") as log:
        subprocess.run(
            [*wrapper, "build", "-m", "webApp"],
            cwd=app,
            stdout=log,
            stderr=subprocess.STDOUT,
            check=True,
            timeout=900,
        )
    if (app / "build/ktpane/compiler-v1").exists():
        raise RuntimeError("Unexpected KtPane cache in standard build")
    app.rename(args.work / ("base-" + args.app))
    return digest


def attempt(args, root, index):
    output = root / f"{index:03}-{args.app}-{args.mode}"
    output.mkdir()
    app = args.work / args.app
    # All scratch paths belong to the TemporaryDirectory created below.
    # Keep the same absolute project location across invocations for Kotlin IC.
    shutil.copytree(args.work / ("base-" + args.app), app)
    if (app / "build/ktpane/compiler-v1").exists():
        raise RuntimeError("Expected an empty private cache")
    stem = f"{args.app}-{args.mode}"
    failure = output / "failure.json"
    # An interrupted directory stays in the evidence set. Never reuse its
    # process or the already partially prepared project as a first save.
    failure.write_text(json.dumps({"reason": "interrupted before completion"}))
    try:
        with (output / "run.log").open("w") as log, contextlib.redirect_stdout(log):
            bench.benchmark(args)
    except (TimeoutError, RuntimeError) as exc:
        failure.write_text(json.dumps({"reason": str(exc)}))
        return {"kind": "rejected", "rejected": [str(exc)]}
    finally:
        for path in args.work.glob(stem + ".*"):
            path.rename(output / path.name)
        shutil.rmtree(app)
    save = read_session(output / f"{stem}.jsonl")
    failure.unlink()
    return save


def read_session(file):
    rows = [json.loads(s) for s in file.read_text().splitlines()]
    startup, save = rows
    if (
        startup["kind"] != "startup"
        or save["revision"] != 2
        or save["edit"] != 1
        or startup["session"] != save["session"]
        or startup["pid"] != save["pid"]
    ):
        raise ValueError("First save must be revision 2 of a single process")
    return save


def run(options, tmp):
    args = argparse.Namespace(
        work=tmp,
        cli=options.cli,
        stages=True,
        foreground=True,
        before_frame=True,
        first_only=True,
        edits=1,
        max_rejected=0,
        timeout=options.timeout,
        startup_timeout=180,
        settle=0.5,
    )
    root = options.work
    plan = root / "plan.json"
    meta = {
        "cli": hashlib.sha256(options.cli.read_bytes()).hexdigest(),
        "settle": args.settle,
        "source": {},
    }
    for app in bench.APPS:
        args.app = app
        print("Priming", app, flush=True)
        meta["source"][app] = prepare_seed(args, root)
    if plan.exists() and json.loads(plan.read_text()) != meta:
        raise ValueError("CLI or benchmark sources changed. Use a fresh --work.")
    plan.write_text(json.dumps(meta, indent=2))
    valid = Counter()
    misses = Counter()
    for i in range(options.rounds + options.retries):
        for app, mode in order(i):
            key = (app, mode)
            if valid[key] == options.rounds:
                continue
            args.app, args.mode = key
            trial = root / f"{i + 1:03}-{app}-{mode}"
            if trial.exists():
                file = trial / f"{app}-{mode}.jsonl"
                if (trial / "failure.json").exists() or not file.exists():
                    misses[key] += 1
                    continue
                row = read_session(file)
                if (
                    row["cli_sha256"] != meta["cli"]
                    or row["source_sha256"] != meta["source"][app]
                    or (row["app"], row["mode"]) != key
                    or row["endpoint"] != "stages"
                ):
                    raise ValueError(f"Unexpected saved measurement in {file}")
            else:
                row = attempt(args, options.work, i + 1)
            if row["kind"] == "edit":
                valid[key] += 1
            else:
                misses[key] += 1
            print(
                i + 1,
                app,
                mode,
                row["kind"],
                valid[key],
                row.get("frame_ms"),
                row.get("input_ms"),
                row.get("key_to_echo_ms"),
                row["rejected"],
                flush=True,
            )
            if misses[key] > options.retries:
                raise RuntimeError(f"Too many missed starts for {key}")
    if any(valid[key] != options.rounds for key in order(0)):
        raise RuntimeError("Incomplete matrix")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cli", type=Path, required=True)
    parser.add_argument("--work", type=Path, required=True)
    parser.add_argument(
        "--resume",
        action="store_true",
        help="Verify identity and complete missing first saves",
    )
    parser.add_argument("--rounds", type=int, default=30)
    parser.add_argument("--retries", type=int, default=4)
    parser.add_argument("--timeout", type=float, default=60)
    options = parser.parse_args()
    if (
        sys.platform != "darwin"
        or options.rounds < 1
        or options.retries < 0
        or options.timeout <= 0
    ):
        parser.error("Requires macOS, positive rounds and timeout, nonnegative retries")
    options.cli = options.cli.resolve(strict=True)
    options.work = options.work.resolve()
    options.work.mkdir(parents=True, exist_ok=True)
    if options.resume:
        if not (options.work / "plan.json").is_file():
            parser.error("Resume requires a previously initialized matrix")
    elif any(options.work.iterdir()):
        parser.error("Use an empty --work or --resume")

    signal.signal(signal.SIGTERM, signal.default_int_handler)
    with (options.work / ".lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        with tempfile.TemporaryDirectory(dir=options.work) as directory:
            run(options, Path(directory))


if __name__ == "__main__":
    main()
