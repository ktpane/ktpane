"""Run against an existing Studio build, in a new bundle and temporary data directory."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

from workbench_native import OBSERVER, prepare


def run(project, directory, shell):
    host, web, main, builder = prepare(project, directory)
    shutil.copy2(Path(__file__).with_name("studio-native.mjs"), web)
    index = web / "index.html"
    if shell:
        index.write_text('<!doctype html><html><head><meta name="shell"></head><body>Studio IPC</body></html>')
    assert "</head>" in index.read_text()
    index.write_text(index.read_text().replace("</head>",
        '<script type="module" src="studio-native.mjs"></script></head>'))
    main.write_text(main.read_text().replace(builder, builder + OBSERVER))
    data = directory / "probe-data"
    env = dict(os.environ, PROBE_STORE=str(data))
    cmd = ["cargo", "run", "--quiet", "--locked", "--features", "custom-protocol"]
    for state in ("seeded", "received", "restored", "unknown"):
        if state == "unknown":
            # Replace only the disposable run's last snapshot to model a crash after acceptance.
            record.update(stage="accepted", answer="", idle=False)
            record["events"] = record["events"][:record["early"]]
            saved = json.dumps(record).encode()
            log.write_bytes(saved)
        result = subprocess.run(cmd, cwd=host, env=env, text=True, stdout=subprocess.PIPE, timeout=480)
        print(project.name, "IPC" if shell else "Studio", result.stdout.strip(), flush=True)
        result.check_returncode()
        assert f"NATIVE:a2-ok-{state}" in result.stdout
        if state == "received":
            log, = (data / "studio-v1/runs").glob("*.json")
            saved = log.read_bytes()
            record = json.loads(saved)
            assert record["matched"] and record["requests"] == 1 and record["events"][0]["seq"] == 0
            assert record["stage"] == "completed" and "Shared note" in record["answer"]
        if state in ("restored", "unknown"):
            assert log.read_bytes() == saved


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("app", type=Path)
    parser.add_argument("--shell", action="store_true", help="Check transport without Compose")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="ktpane-studio-native-") as tmp:
        run(args.app.resolve(), Path(tmp), args.shell)
