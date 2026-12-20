"""Create a standalone desktop workbench with a matching KtPane CLI in a new directory."""
from pathlib import Path
import argparse
import json
import shutil
import subprocess
import tempfile

HERE = Path(__file__).resolve().parent


def append_after(path, marker, addition):
    text = path.read_text(encoding="utf-8")
    if text.count(marker) != 1:
        raise ValueError(f"Unexpected {path.name} template. Check the CLI version.")
    path.write_text(text.replace(marker, marker + addition), encoding="utf-8")


def install_host(host, page):
    """Grant only the local commands implemented by this sample."""
    if page == "chat":
        modules = {"replay": ["replay_steps"], "studio": ["studio_submit", "studio_inbox"]}
        shutil.copy2(HERE / "studio_store.rs", host / "src/studio_store.rs")
        dependency = 'serde_json = "1"'
    else:
        modules = {"feed": ["feed_relay"]}
        # Only ship the library. Tests, local data and build outputs are not inputs.
        relay = host / "relay"
        shutil.copytree(HERE / "relay/src", relay / "src")
        manifest = (HERE / "relay/Cargo.toml").read_text(encoding="utf-8")
        (relay / "Cargo.toml").write_text(manifest.replace("[workspace]", ""), encoding="utf-8")
        dependency = 'fieldnotes-relay = { path = "relay" }'
    main = host / "src/main.rs"
    commands = [(m, c) for m, names in modules.items() for c in names]
    for name in modules:
        shutil.copy2(HERE / f"{name}.rs", host / f"src/{name}.rs")
    append_after(main, "mod documents;", "".join(f"\nmod {m};" for m in modules))
    append_after(main, "tauri::generate_handler![", "".join(f"\n            {m}::{c}," for m, c in commands))
    append_after(host / "build.rs", '"ktpane_set_title",', "".join(f'\n        "{c}",' for _, c in commands))
    cap = host / "capabilities/main.json"
    policy = json.loads(cap.read_text())
    if policy.get("windows") != ["main"] or "remote" in policy:
        raise ValueError("Expected the stock local main-window capability")
    policy["permissions"].extend("allow-" + c.replace("_", "-") for _, c in commands)
    cap.write_text(json.dumps(policy, indent=2) + "\n")
    append_after(host / "Cargo.toml", "[dependencies]", "\n" + dependency)
    # Respect the existing dependency pins. Update only the sample's workspace
    # entries and any newly required transitive dependencies before --locked.
    subprocess.run(["cargo", "update", "--workspace"], cwd=host, check=True)


def create(cli, destination, page):
    dest = destination.absolute()
    if dest.exists() or dest.is_symlink():
        raise SystemExit(f"Choose a new directory. Refusing to replace {dest}")
    dest.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=dest.parent) as tmp:
        app = Path(tmp) / dest.name
        subprocess.run([cli, "new", app], check=True, stdout=subprocess.DEVNULL)
        host = app / "src-tauri"
        install_host(host, page)
        config = host / "tauri.conf.json"
        settings = json.loads(config.read_text())
        window, = settings["app"]["windows"]
        title = "KtPane Studio" if page == "chat" else "KtPane Fieldnotes"
        settings["productName"] = title
        settings["bundle"]["targets"] = ["app"]
        window.update(title=title, width=1280 if page == "chat" else 1024, height=820)
        # The local asset path is identical in dev and production.
        html = app / "web-static/index.html"
        append_after(html, '<head>', f'\n  <meta name="workbench" content="{page}">')
        config.write_text(json.dumps(settings, ensure_ascii=False, indent=2) + "\n")
        for source in (HERE / "src").glob("*.kt"):
            shutil.copy2(source, app / "webApp/src" / source.name)
        app.rename(dest)
    print(f"Created {dest}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destination", type=Path)
    parser.add_argument("--cli", default="ktpane")
    parser.add_argument("--page", choices=("feed", "chat"), required=True)
    args = parser.parse_args()
    create(args.cli, args.destination, args.page)
