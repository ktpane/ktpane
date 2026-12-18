"""Create the example on top of the KtPane CLI's minimal template."""

import argparse
import json
from pathlib import Path
import shutil
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent


def insert_after(path, marker, addition):
    source = path.read_text(encoding="utf-8")
    if source.count(marker) != 1:
        raise SystemExit(f"Unexpected template in {path.name}. Use the matching KtPane CLI.")
    path.write_text(source.replace(marker, marker + addition), encoding="utf-8")


def create(cli, destination):
    dest = destination.absolute()
    if dest.exists() or dest.is_symlink():
        raise SystemExit(f"Choose a new directory. Refusing to replace {dest}")
    dest.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=dest.parent, prefix=".custom-command-") as stage:
        app = Path(stage) / dest.name
        subprocess.run([cli, "new", app, "--template", "minimal"], check=True, stdout=subprocess.DEVNULL)
        host = app / "src-tauri"
        main = host / "src/main.rs"
        insert_after(main, "mod documents;", "\nmod inspect;")
        insert_after(main, "tauri::generate_handler![", "\n            inspect::inspect_text,")
        insert_after(host / "build.rs", '"ktpane_set_title",', '\n        "inspect_text",')

        cap = host / "capabilities/main.json"
        policy = json.loads(cap.read_text(encoding="utf-8"))
        if (policy.get("identifier") != "main" or policy.get("windows") != ["main"]
                or "webviews" in policy or "remote" in policy or not policy.get("local", True)):
            raise SystemExit("Expected the template's local main-window capability")
        policy["permissions"].append("allow-inspect-text")
        cap.write_text(json.dumps(policy, indent=2) + "\n", encoding="utf-8")

        for name in ("App.kt", "Inspect.kt"):
            shutil.copyfile(HERE / name, app / "webApp/src" / name)
        shutil.copyfile(HERE / "inspect.rs", host / "src/inspect.rs")
        shutil.copyfile(HERE / "tests/inspect_ipc.rs", host / "tests/inspect_ipc.rs")
        app.rename(dest)
    print(f"Created {dest}", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destination", type=Path, help="new project directory, e.g. text-inspector")
    parser.add_argument("--cli", default="ktpane", help="path to the ktpane executable")
    args = parser.parse_args()
    create(args.cli, args.destination)
