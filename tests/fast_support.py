"""Verify recovery with a malformed private IC and an additional local Kotlin library.

Uses a real Kotlin compiler, an isolated project and a stub host on macOS/Linux.
"""

import argparse
import os
from pathlib import Path
import queue
import signal
import subprocess
import tempfile
import threading
import time
from urllib.request import urlopen

from fast_compiler import script


def run(cli, work):
    root = work / "adapters"
    subprocess.run([cli, "new", root], check=True)
    script(
        work / "cargo",
        """echo '{"reason":"compiler-artifact","target":{"kind":["bin"]},"executable":"'"$PWD"'/host"}'""",
    )
    script(root / "host", "echo HOST_STARTED\nexec sleep 2400")
    cache = root / "build/ktpane/compiler-v1/ic"
    cache.parent.mkdir(parents=True)
    cache.write_bytes(b"damaged")
    src = root / "webApp/src/App.kt"
    old = src.read_text()
    yaml = root / "webApp/module.yaml"
    before = yaml.read_text()
    extra = root / "business"
    (extra / "src").mkdir(parents=True)
    (extra / "module.yaml").write_text(
        "product:\n  type: kmp/lib\n  platforms: [wasmJs]\n"
    )
    (extra / "src/Feature.kt").write_text(
        'package demo\nfun readout() = "local_feature_A"\n'
    )
    project = root / "project.yaml"
    project.write_text(project.read_text().rstrip() + "\n  - business\n")
    env = dict(os.environ, PATH=str(work) + os.pathsep + os.environ["PATH"])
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

    def read():
        for line in child.stdout:
            print(line.rstrip(), flush=True)
            events.put(line)
        events.put(None)

    reader = threading.Thread(target=read, daemon=True)
    reader.start()

    def wait(text):
        end = time.monotonic() + 600
        while True:
            line = events.get(timeout=max(0, end - time.monotonic()))
            if line is None or "Keeping frontend" in line:
                raise RuntimeError(text)
            if text in line:
                return line

    def check(marker):
        with urlopen(origin + "/webApp.wasm", timeout=30) as result:
            assert marker.encode() in result.read(), marker

    try:
        wait("invalid private cache")
        origin = wait("Preview  ").split()[1]
        wait("HOST_STARTED")
        check("Hello, KtPane")
        assert cache.read_bytes() == b"damaged"
        cache.rename(work / "damaged")
        src.write_text(old.replace("Hello, KtPane", "cache_recovered"))
        wait("Frontend 2 ready (Kotlin)")
        check("cache_recovered")
        src.write_text(old.replace("Hello, KtPane", "fast_recovered"))
        wait("Frontend 3 ready (fast)")
        check("fast_recovered")
        yaml.write_text(
            before.replace("dependencies:", "dependencies:\n  - ../business")
        )
        src.write_text(old.replace('"Hello, KtPane"', "demo.readout()"))
        wait("extra local modules require the standard build")
        wait("Frontend 4 ready (Kotlin)")
        check("local_feature_A")
        (extra / "src/Feature.kt").write_text(
            'package demo\nfun readout() = "local_feature_B"\n'
        )
        wait("Frontend 5 ready (Kotlin)")
        check("local_feature_B")
        src.write_text(old.replace("Hello, KtPane", "normal_again"))
        yaml.write_text(before)
        wait("Frontend 6 ready (Kotlin)")
        src.write_text(old.replace("Hello, KtPane", "fast_again"))
        wait("Frontend 7 ready (fast)")
        check("fast_again")
    finally:
        child.send_signal(signal.SIGTERM)
        child.wait(timeout=30)
        reader.join(timeout=5)
    assert not list(cache.parent.glob("fast-*"))
    print("PASS private IC, local library fallback, re-enable after repair")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("cli", type=Path)
    with tempfile.TemporaryDirectory(prefix="ktpane-adapters-") as work:
        run(parser.parse_args().cli.resolve(strict=True), Path(work).resolve())
