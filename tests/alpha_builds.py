"""Build fresh and migrated release apps in a new directory, checking offline assets.

python3 -B tests/alpha_builds.py PREVIOUS CURRENT EMPTY_OUTPUT_DIR
Use an absolute CARGO_TARGET_DIR to share dependencies between Tauri hosts.
"""

import argparse
import hashlib
from pathlib import Path
import shutil
import subprocess
import time

from upgrade import contents, read_lock, run
from upgrade_matrix import TEMPLATES


def custom_module(previous, current, out):
    """An existing app owns its entry point and a separately named SC font."""
    template = out / "fresh-minimal"
    app = out / "custom-font"
    module = app / "webClient"
    files = module / "composeResources/files"
    files.mkdir(parents=True)
    (app / "project.yaml").write_text("modules:\n  - webClient\n")
    (module / "module.yaml").write_text(
        "product: wasm-js/app\n\ndependencies:\n"
        "  - $compose.foundation\n  - $compose.material3\n\nsettings:\n  compose: enabled\n"
    )
    shutil.copytree(template / "webApp/src", module / "src")
    entry = module / "src/Main.kt"
    code = entry.read_text().replace("webapp.generated", "webclient.generated")
    entry.write_text(code.replace("KtPane SC", "App SC").replace("noto-sc.", "app-sc."))
    for source, name in [("noto-sc.woff2", "app-sc.woff2"), ("OFL.txt", "app-OFL.txt")]:
        shutil.copy2(template / "webApp/composeResources/files" / source, files / name)
    # The application provides the viewport elements for its Compose UI.
    static = app / "web-static"
    static.mkdir()
    for name in ["index.html", "ktpane.css"]:
        shutil.copy2(template / "web-static" / name, static / name)
    own = contents(app)
    with (out / "custom-font.log").open("w") as log:
        for cli, args in [
            (previous, ("init", "--name", "custom-font")),
            (current, ("upgrade", "--dry-run")),
            (current, ("upgrade",)),
            (current, ("doctor",)),
            (current, ("web",)),
        ]:
            print(run(cli, app, *args), file=log, flush=True)
    assert not (app / "webApp").exists()
    for path, digest in own.items():
        if not path.endswith(".yaml"):
            assert hashlib.sha256((app / path).read_bytes()).hexdigest() == digest
    bundled = (
        app / "build/ktpane/web/composeResources/webclient.generated.resources/files"
    )
    assert len(contents(files)) == 10 and contents(files) == contents(bundled)
    print(
        "custom-font PASS webClient, preserved entry and 10 packaged resources",
        flush=True,
    )


def build(source, current, out, template, migrate):
    name = ("upgraded-" if migrate else "fresh-") + template
    app = out / name
    log = out / (name + ".log")
    start = time.monotonic()
    with log.open("w") as stream:

        def command(*args):
            subprocess.run(
                args, cwd=out, stdout=stream, stderr=subprocess.STDOUT, check=True
            )

        command(source if migrate else current, "new", name, "--template", template)
        if migrate:
            command(current, "--project", app, "upgrade", "--dry-run")
            command(current, "--project", app, "upgrade")
        command(current, "--project", app, "doctor")
        command(current, "--project", app, "build", "--no-bundle")
    release = [
        line.split("  ", 1)[1].removesuffix(" (no installer)")
        for line in log.read_text().splitlines()
        if line.startswith("Release binary  ")
    ]
    assert len(release) == 1 and Path(release[0]).stat().st_size > 0
    files = app / "build/ktpane/web/composeResources/webapp.generated.resources/files"
    for leaf in [
        "noto-sc.woff2",
        "noto-emoji.woff2",
        "noto-symbols.woff2",
        "noto-devanagari.woff2",
        "OFL.txt",
        "OFL-emoji.txt",
        "OFL-symbols.txt",
        "OFL-devanagari.txt",
    ]:
        assert (app / "webApp/composeResources/files" / leaf).read_bytes() == (
            files / leaf
        ).read_bytes(), leaf
    assert read_lock(app)["format"] == 2
    print(
        name,
        "PASS",
        round(time.monotonic() - start, 2),
        "s",
        read_lock(app)["snapshot"],
        flush=True,
    )


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ["previous", "current", "output"]:
        parser.add_argument(key, type=lambda arg: Path(arg).resolve())
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    assert not any(args.output.iterdir()), "Use a new output directory"
    print(
        "CLI SHA256", hashlib.sha256(args.current.read_bytes()).hexdigest(), flush=True
    )
    for name in TEMPLATES:
        for migrate in (True, False):
            build(args.previous, args.current, args.output, name, migrate)
    custom_module(args.previous, args.current, args.output)
