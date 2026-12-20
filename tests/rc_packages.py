"""Opt-in release matrix using real macOS bundles.

Use absolute CARGO_TARGET_DIR to keep native dependencies and signed apps.
Run with python3 -B tests/rc_packages.py PREVIOUS CURRENT NEW_REPORT_DIR.
"""

import argparse
import hashlib
import json
import os
from pathlib import Path
import plistlib
import subprocess
import sys
import tempfile
import time

from upgrade_matrix import TEMPLATES


def check_files(project, report):
    receipt = project / "build/ktpane/release-assets.json"
    web = project / "build/ktpane/web"
    data = json.loads(receipt.read_bytes())
    assert data["version"] == json.loads((project / "ktpane.lock").read_bytes())["version"]
    assert data["variant"] == "release"
    entries = data["files"]
    assert set(entries) == {
        path.relative_to(web).as_posix() for path in web.rglob("*") if path.is_file()
    }
    assert entries["webApp.wasm"]["source"] == "kotlin"
    assert entries["index.html"]["source"] == "web-static"
    for name, details in entries.items():
        assert not any(part.startswith(".") for part in Path(name).parts)
        body = (web / name).read_bytes()
        assert details["bytes"] == len(body)
        assert details["sha256"] == hashlib.sha256(body).hexdigest()
    report.write_bytes(receipt.read_bytes())
    return len(entries)


def build(previous, current, out, template, migrate, work):
    name = ("rc1-up-" if migrate else "rc1-new-") + template
    app = work / name
    log = out / (name + ".log")
    with log.open("w") as stream:

        def command(*args):
            subprocess.run(
                args, cwd=work, stdout=stream, stderr=subprocess.STDOUT, check=True
            )

        command(previous if migrate else current, "new", app, "--template", template)
        if migrate:
            command(current, "--project", app, "upgrade", "--dry-run")
            command(current, "--project", app, "upgrade")
        (app / "web-static/.DS_Store").write_text("must stay private")
        # Real bundler and host must both honor the platform overlay.
        config = app / "src-tauri/tauri.conf.json"
        settings = json.loads(config.read_text())
        settings["bundle"].update(active=False, targets=["nsis"])
        config.write_text(json.dumps(settings))
        patch = {
            "bundle": {"active": True, "targets": ["app"]},
            "productName": name + " Local",
        }
        (app / "src-tauri/tauri.macos.conf.json").write_text(json.dumps(patch))
        command(current, "--project", app, "doctor", "--build")
        start = time.monotonic()
        command(current, "--project", app, "build")
        seconds = round(time.monotonic() - start, 2)
        [package] = [
            Path(line.split("  ", 1)[1].rsplit(" (", 1)[0])
            for line in log.read_text().splitlines()
            if line.startswith("Bundle  ")
        ]
        assert package.is_dir() and package.name == patch["productName"] + ".app", (
            package
        )
        info = plistlib.loads((package / "Contents/Info.plist").read_bytes())
        assert info["CFBundleIdentifier"] == settings["identifier"]
        assert info["CFBundleShortVersionString"] == settings["version"]
        assert (
            package / "Contents/MacOS" / info["CFBundleExecutable"]
        ).stat().st_size > 0
        command("codesign", "--verify", "--deep", "--strict", package)
        count = check_files(app, out / (name + ".json"))
        return dict(
            name=name, seconds=seconds, verified_files=count, bundle=str(package)
        )


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ["previous", "current", "out"]:
        parser.add_argument(key, type=lambda path: Path(path).resolve())
    args = parser.parse_args()
    assert (
        sys.platform == "darwin" and Path(os.environ["CARGO_TARGET_DIR"]).is_absolute()
    )
    args.out.mkdir(parents=True)
    print(
        "CLI SHA256", hashlib.sha256(args.current.read_bytes()).hexdigest(), flush=True
    )
    for template in TEMPLATES:
        for migrating in (True, False):
            with tempfile.TemporaryDirectory(prefix="rc1-bundle-") as temp:
                result = build(
                    args.previous,
                    args.current,
                    args.out,
                    template,
                    migrating,
                    Path(temp),
                )
                print(json.dumps(result), flush=True)
