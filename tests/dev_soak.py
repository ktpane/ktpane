"""Opt-in macOS/Linux test with two independent real Tauri hosts and JVMs.

Use an absolute CARGO_TARGET_DIR to reuse native dependencies. Keep both windows
open. RSS is sampled for each CLI process tree (not detached system WebViews).
"""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import signal
import subprocess
import tempfile
import threading
import time
from urllib.request import urlopen


def processes():
    rows = subprocess.check_output(["ps", "-axo", "pid=,ppid=,rss="], text=True)
    return {
        int(i): (int(p), int(k))
        for i, p, k in (row.split() for row in rows.splitlines() if row.strip())
    }


class App:
    def __init__(self, cli, work, out, name, template, marker):
        self.root = work / ("soak-" + name)
        self.name, self.marker = name, marker
        self.log = out / (name + ".log")
        self.cache = self.root / "build/ktpane"
        self.app = self.root / "webApp/src/App.kt"
        self.pids = set()
        self.jvm = None
        self.ready = set()
        self.fast = {}
        self.url = None
        self.warm = False
        self.fallback = False
        subprocess.run(
            [
                cli,
                "new",
                self.root,
                "--template",
                template,
                "--id",
                "dev.ktpane.soak." + name,
            ],
            check=True,
        )
        self.source = self.app.read_text()
        assert self.source.count(marker) == 1
        config = self.root / "src-tauri/tauri.conf.json"
        settings = json.loads(config.read_text())
        settings["app"]["windows"][0]["focus"] = False
        config.write_text(json.dumps(settings))
        self.child = subprocess.Popen(
            [cli, "dev", "--fast"],
            cwd=self.root,
            start_new_session=True,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
        )
        threading.Thread(target=self.read, daemon=True).start()

    def read(self):
        with self.log.open("w") as log:
            for line in self.child.stdout:
                print(line, end="", file=log, flush=True)
                if m := re.search(r"Fast compiler started \(pid (\d+)\)", line):
                    self.jvm = int(m[1])
                if "Fast compiler fallback" in line:
                    self.fallback = True
                if line.startswith("Preview  "):
                    self.url = line.split()[1]
                if "Private Wasm cache ready" in line:
                    self.warm = True
                if m := re.match(r"App ready  revision (\d+) ", line):
                    self.ready.add(int(m[1]))
                if m := re.match(r"Frontend (\d+) ready \(fast\) after (\d+) ms", line):
                    self.fast[int(m[1])] = int(m[2])

    def edit(self, rev):
        self.tag = f"rc-soak-{self.name}-{rev:05}"
        self.app.write_text(self.source.replace(self.marker, self.tag))

    def verify(self, foreign):
        with urlopen(self.url + "/webApp.wasm", timeout=30) as response:
            data = response.read()
        assert data.startswith(b"\0asm") and self.tag.encode() in data, self.tag
        assert foreign.tag.encode() not in data, foreign.tag

    def measure(self, table):
        family = {self.child.pid}
        while more := {pid for pid, (p, _) in table.items() if p in family} - family:
            family.update(more)
        assert self.jvm in family and len(family) >= 3, (self.name, family)
        self.pids = family
        return dict(
            tree_kib=sum(table[i][1] for i in family),
            jvm_kib=table[self.jvm][1],
            cache_kib=self.size(),
            processes=sorted(family),
            ready=len(self.ready),
        )

    def size(self):
        cache = self.cache / "compiler-v1"
        return (
            int(subprocess.check_output(["du", "-sk", cache]).split()[0])
            if cache.exists()
            else 0
        )


def exercise(cli, out, seconds, interval, work, apps):
    for data in [
        ("hello", "minimal", "Hello, KtPane"),
        ("notes", "editor", "KtPane Notes"),
    ]:
        apps.append(App(cli, work, out, *data))

    def wait(check, timeout):
        limit = time.monotonic() + timeout
        while not all(check(a) for a in apps):
            for app in apps:
                if (
                    app.child.poll() is not None
                    or app.fallback
                    or time.monotonic() > limit
                ):
                    raise RuntimeError(f"check {app.log}")
            time.sleep(0.2)

    wait(lambda a: a.warm and 1 in a.ready, 600)
    assert apps[0].url != apps[1].url and apps[0].jvm != apps[1].jvm
    start = time.monotonic()
    with (out / "samples.jsonl").open("w") as log:

        def record(revision):
            table = processes()
            measured = {a.name: a.measure(table) for a in apps}
            row = dict(seconds=round(time.monotonic() - start, 2), **measured)
            if revision:
                row["revision"] = revision
                row["publish_ms"] = [a.fast[revision] for a in apps]
                print(row, flush=True)
            print(json.dumps(row), file=log, flush=True)

        record(None)
        rev = 1
        while time.monotonic() - start < seconds:
            rev += 1
            for app in apps:
                app.edit(rev)
            wait(lambda a: rev in a.fast, 150)
            for app, peer in zip(apps, reversed(apps)):
                app.verify(peer)
            record(rev)
            due = start + min(seconds, (rev - 1) * interval)
            while (pause := due - time.monotonic()) > 0:
                time.sleep(min(10, pause))
                record(None)
        assert all(not a.fallback for a in apps)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("cli", type=Path)
    parser.add_argument("out", type=Path)
    parser.add_argument("--seconds", type=int, default=7200)
    parser.add_argument("--interval", type=int, default=60)
    args = parser.parse_args()
    assert args.seconds > 0 and 0 < args.interval < 180
    assert Path(os.environ.get("CARGO_TARGET_DIR", "/")).is_absolute()
    args.out.mkdir(parents=True)
    digest = hashlib.sha256(args.cli.read_bytes()).hexdigest()
    print("CLI SHA256", digest, flush=True)
    with tempfile.TemporaryDirectory(prefix="ktpane-soak-") as work:
        apps = []
        try:
            exercise(
                args.cli.resolve(),
                args.out,
                args.seconds,
                args.interval,
                Path(work),
                apps,
            )
        finally:
            for app in apps:
                app.child.send_signal(signal.SIGTERM)
            statuses = [a.child.wait(timeout=45) for a in apps]
            time.sleep(1)
            left = set(processes()) & set().union(*(a.pids for a in apps))
            scratch = [str(f) for a in apps for f in a.cache.glob("fast-*")]
            print(
                "Exit",
                statuses,
                "survivors",
                sorted(left),
                "scratch",
                scratch,
                "retained cache KiB",
                [a.size() for a in apps],
                flush=True,
            )
            assert not any(statuses) and not left and not scratch
    rows = [
        json.loads(row) for row in (args.out / "samples.jsonl").read_text().splitlines()
    ]
    summary = dict(
        cli=digest,
        duration_s=rows[-1]["seconds"],
        samples=len(rows),
        exit_status=statuses,
        remaining_pids=sorted(left),
        remaining_scratch=scratch,
        combined_tree_peak_kib=max(
            sum(row[a.name]["tree_kib"] for a in apps) for row in rows
        ),
    )
    for app in apps:
        stats = [row[app.name] for row in rows]
        summary[app.name] = dict(
            edits=len(app.fast),
            missing_ready=sorted(set(app.fast) - app.ready),
            tree_peak_kib=max(s["tree_kib"] for s in stats),
            jvm_peak_kib=max(s["jvm_kib"] for s in stats),
            cache_initial_kib=stats[0]["cache_kib"],
            cache_final_kib=stats[-1]["cache_kib"],
            pids=sorted(set().union(*(s["processes"] for s in stats))),
        )
    (args.out / "results.json").write_text(json.dumps(summary, indent=2) + "\n")
    print("Concurrent soak passed")


if __name__ == "__main__":
    main()
