"""Exercise two historical 1.0.0 distributions and the alpha on disposable apps.

Usage: python3 -B tests/upgrade_matrix.py ORIGINAL EXPANDED ALPHA [--doctor]
Historical CLIs are intentionally not shipped. Verify manifests, then demonstrate
the unsafe legacy direction only in a throwaway copy, never on an input project.
Use --doctor on a configured development machine to check the restored apps.
"""

import argparse
import hashlib
from pathlib import Path
import shutil
import tempfile

from upgrade import check, contents, read_lock, run

FIXTURES = Path(__file__).resolve().parents[1] / "src/upgrade"
TEMPLATES = ("minimal", "desktop", "editor", "showcase")


def legacy(versions, work, template):
    for name in ("original", "expanded"):
        root = work / name
        root.mkdir()
        run(versions[name], root, "new", "my-app", "--template", template)
        assert (root / "my-app/ktpane.lock").read_bytes() == (
            FIXTURES / f"ktpane-1.0.0-{name}.json"
        ).read_bytes()
    original, expanded = (work / name / "my-app" for name in ("original", "expanded"))
    assert len(read_lock(original)["files"]) == 29
    assert len(read_lock(expanded)["files"]) == 53
    for name, src, other in (
        ("original", expanded, original),
        ("expanded", original, expanded),
    ):
        test = shutil.copytree(src, work / ("old-" + name))
        before = contents(test)
        run(versions[name], test, "upgrade", "--dry-run")
        assert contents(test) == before
        run(versions[name], test, "upgrade")
        after = contents(test)
        assert read_lock(test) == read_lock(other)
        assert sum(before.get(k) != v for k, v in after.items()) == (
            10 if name == "original" else 34
        )
        if name == "original":
            assert set(before) == set(after)
            # Old files are back, but newer untracked Kotlin files remain.
            # They must not be adopted by path alone, even if we know the CLI.
            for flags in [("--dry-run",), ()]:
                assert "conflict" in run(
                    versions["alpha"], test, "upgrade", *flags, succeeds=False
                )
                assert contents(test) == after
    print(f"{template} reproduced historical 29 -> 53 and unsafe 53 -> 29")


def customized(versions, work, template):
    current = versions["alpha"]
    backup = work / "original/my-app"
    app = shutil.copytree(backup, work / "customized")
    entry = app / "webApp/src/Main.kt"
    original = entry.read_bytes()
    user = original.replace(b"KtPane SC", b"Custom SC")
    entry.write_bytes(user)
    collision = app / "webApp/composeResources/files/noto-emoji.woff2"
    collision.write_bytes(b"already mine")
    before = contents(app)
    for flags in [("--dry-run",), ()]:
        assert "conflict" in run(current, app, "upgrade", *flags, succeeds=False)
        assert contents(app) == before
    collision.unlink()
    before = contents(app)
    assert "custom entry preserved" in run(current, app, "upgrade", "--dry-run")
    assert contents(app) == before
    run(current, app, "upgrade")
    assert entry.read_bytes() == user
    assert collision.read_bytes() != b"already mine"
    assert "No changes" in run(current, app, "upgrade")
    crlf = shutil.copytree(backup, work / "crlf")
    entry = crlf / "webApp/src/Main.kt"
    entry.write_bytes(original.replace(b"\r\n", b"\n").replace(b"\n", b"\r\n"))
    run(current, crlf, "upgrade")
    assert b"noto-emoji.woff2" in entry.read_bytes()
    assert b"\r\n" in entry.read_bytes()
    renamed = shutil.copytree(backup, work / "renamed")
    (renamed / "webApp").rename(renamed / "webClient")
    for file in ("ktpane.toml", "project.yaml"):
        path = renamed / file
        path.write_text(path.read_text().replace("webApp", "webClient"))
    before = contents(renamed)
    for flags in [("--dry-run",), ()]:
        assert "unknown framework snapshot" in run(
            current, renamed, "upgrade", *flags, succeeds=False
        )
        assert contents(renamed) == before
    print(
        f"{template} custom entry, asset conflict, CRLF migration, renamed module rejection passed"
    )


def attached(versions, work):
    for label in ["original", "expanded", "alpha"]:
        root = work / ("module-" + label)
        module = root / "webClient"
        (module / "src").mkdir(parents=True)
        (root / "project.yaml").write_text("modules: [webClient]\n")
        (module / "module.yaml").write_text("product: wasm-js/app\n")
        entry = module / "src/Main.kt"
        entry.write_text("fun main() {}")
        run(versions[label], root, "init", "--name", "notes-sample")
        before = contents(root)
        run(versions["alpha"], root, "upgrade", "--dry-run")
        assert contents(root) == before
        run(versions["alpha"], root, "upgrade")
        lock = read_lock(root)
        assert lock["snapshot"] == read_lock(work / "my-app")["snapshot"]
        assert sum(k.startswith("webClient/") for k in lock["files"]) == 8
        assert all((root / path).is_file() for path in lock["files"])
        assert not (root / "webApp").exists()
        assert entry.read_text() == "fun main() {}"
        assert "No changes" in run(versions["alpha"], root, "upgrade")
        print(label, "webClient module and custom main passed")


def exercise(versions, work, template, doctor=False):
    legacy(versions, work, template)
    current = versions["alpha"]
    run(current, work, "new", "my-app", "--template", template)
    fresh = work / "my-app"
    customized(versions, work, template)
    if template == "minimal":
        attached(versions, work)
    for name in ("original", "expanded"):
        check(versions[name], current, template)
        backup = work / name / "my-app"
        app = shutil.copytree(backup, work / ("upgrade-" + name))
        start = contents(app)
        preview = run(current, app, "upgrade", "--dry-run")
        assert contents(app) == start
        if name == "original":
            assert "noto-emoji.woff2" in preview and "src/Main.kt" in preview
        run(current, app, "upgrade")
        assert read_lock(app) == read_lock(fresh)
        assert (app / "webApp/src/Main.kt").read_bytes() == (
            fresh / "webApp/src/Main.kt"
        ).read_bytes()
        for path in read_lock(fresh)["files"]:
            assert (app / path).read_bytes() == (fresh / path).read_bytes(), path
        upgraded = contents(app)
        assert "No changes" in run(current, app, "upgrade")
        for old in ("original", "expanded"):
            for flags in [("--dry-run",), ()]:
                assert "downgrade" in run(
                    versions[old], app, "upgrade", *flags, succeeds=False
                )
                assert contents(app) == upgraded
        # A crash can leave an arbitrary prefix of planned edits and the old lock.
        partial = shutil.copytree(backup, work / ("partial-" + name))
        changes = [
            line[2:] for line in preview.splitlines() if line.startswith(("+ ", "~ "))
        ]
        assert changes[-1] == "ktpane.lock"
        for path in changes[: max(1, len(changes) // 2)]:
            (partial / path).parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(app / path, partial / path)
        run(current, partial, "upgrade")
        assert contents(partial) == upgraded
        # Restore from a saved tree. Moving aside preserves newly created files
        # for inspection while avoiding any alpha remnants in the restored app.
        app.rename(work / ("quarantine-" + name))
        shutil.copytree(backup, app)
        assert contents(app) == start
        assert "No changes" in run(versions[name], app, "upgrade", "--dry-run")
        assert contents(app) == start
        if doctor:
            run(versions[name], app, "doctor")
            assert contents(app) == start
            print(f"{template} {name}: restored project passed original CLI doctor")
        print(
            f"{template} {name}: {len(changes)} edits, resume, both downgrade guards and backup restore passed"
        )


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--doctor", action="store_true")
    for key in ("original", "expanded", "alpha"):
        parser.add_argument(key, type=lambda path: Path(path).resolve(strict=True))
    versions = vars(parser.parse_args())
    doctor = versions.pop("doctor")
    for key, path in versions.items():
        print(key, hashlib.sha256(path.read_bytes()).hexdigest())
    for template in TEMPLATES:
        with tempfile.TemporaryDirectory(prefix="ktpane-versions-") as work:
            exercise(versions, Path(work), template, doctor)
