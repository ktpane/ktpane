"""Exercise migrations between two real local CLI executables without a network."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import tempfile


def run(cli, root, *args, succeeds=True):
    result = subprocess.run([cli, *args], cwd=root, capture_output=True, text=True, encoding="utf-8")
    if (result.returncode == 0) != succeeds:
        raise RuntimeError(f"{args} failed expectations\n{result.stdout}{result.stderr}")
    return result.stdout + result.stderr


def contents(root):
    return {file.relative_to(root).as_posix(): hashlib.sha256(file.read_bytes()).hexdigest()
            for file in root.rglob("*") if file.is_file()}


def read_lock(root):
    return json.loads((root / "ktpane.lock").read_text("utf-8"))


def check(previous, current, template):
    with tempfile.TemporaryDirectory(prefix="ktpane-migrate-") as tmp:
        base = Path(tmp)
        original, fresh = base / "old", base / "fresh"
        for cli, dest in [(previous, original), (current, fresh)]:
            dest.mkdir()
            run(cli, dest, "new", "my-app", "--template", template)
        app = original / "my-app"
        target = fresh / "my-app"
        before, after = read_lock(app), read_lock(target)
        assert before["version"] != after["version"]
        if before.get("format") == after.get("format") == 2:
            # Main.kt is user-owned. Only migrate an exact prior entry and
            # preserve its line endings. Recheck a same-version upgrade.
            relative = "webApp/src/Main.kt"
            stock = (app / relative).read_bytes().replace(b"\r\n", b"\n")
            new = (target / relative).read_bytes().replace(b"\r\n", b"\n")
            for folder, data, expected in [
                ("custom", stock + b"// my startup\n", stock + b"// my startup\n"),
                ("crlf", stock.replace(b"\n", b"\r\n"), new.replace(b"\n", b"\r\n")),
            ]:
                copy = shutil.copytree(app, base / folder)
                entry = copy / relative
                entry.write_bytes(data)
                run(current, copy, "upgrade")
                assert entry.read_bytes() == expected
                assert read_lock(copy) == after
                entry.write_bytes(stock)
                assert "No changes" in run(current, copy, "upgrade")
                assert entry.read_bytes() == stock
        run(previous, app, "add", "clipboard")
        with (app / "webApp/src/App.kt").open("a", encoding="utf-8") as source:
            source.write("\n// 保留应用自定义内容\n")
        snapshot = contents(app)
        run(current, app, "upgrade", "--dry-run")
        assert contents(app) == snapshot
        changed = [name for name, digest in after["files"].items()
                   if name in before["files"] and before["files"][name] != digest
                   and name not in ("src-tauri/src/main.rs", "src-tauri/build.rs")]
        if changed:
            path = app / changed[0]
            saved = path.read_bytes()
            path.write_bytes(saved + b"\n// conflicting local edit\n")
            dirty = contents(app)
            assert "conflict" in run(current, app, "upgrade", succeeds=False)
            assert contents(app) == dirty
            path.write_bytes(saved)
        run(current, app, "upgrade")
        assert read_lock(app) == after
        updated = contents(app)
        for name, digest in snapshot.items():
            if name == "webApp/src/Main.kt" and after.get("format") == 2:
                assert (app / name).read_bytes() == (target / name).read_bytes()
            elif name == "src-tauri/capabilities/main.json":
                before_acl = json.loads((original / "my-app" / name).read_text("utf-8"))
                after_acl = json.loads((app / name).read_text("utf-8"))
                old_perms = before_acl["permissions"]
                new_perms = after_acl["permissions"]
                font_grants = {
                    "allow-ktpane-font-system-manifest",
                    "allow-ktpane-font-system-face",
                }
                assert new_perms[:len(old_perms)] == old_perms, (old_perms, new_perms)
                assert set(new_perms[len(old_perms):]) <= font_grants
            elif name != "ktpane.lock" and name not in after["files"]:
                assert updated[name] == digest, f"unexpected change in {name}"
        for name in after["files"]:
            assert (app / name).read_bytes() == (target / name).read_bytes(), name
        assert "No changes" in run(current, app, "upgrade")
        assert "downgrade" in run(previous, app, "upgrade", succeeds=False)
        assert contents(app) == updated
        print(f"{template} passed {before['version']} -> {after['version']}, "
              f"{len(changed)} updated framework files")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("previous", type=Path)
    parser.add_argument("current", type=Path)
    args = parser.parse_args()
    for name in ["minimal", "desktop", "editor", "showcase"]:
        check(args.previous.resolve(), args.current.resolve(), name)
