"""Exercise beta.3 → rc.1, rc.1 → 1.2.0-alpha.1 or alpha.1 → alpha.2 → alpha.3 with backup restore on four custom apps.

python3 -B tests/upgrade_rc.py OLD_CLI NEW_CLI NEW_OUTPUT_DIRECTORY [--build]
Historical beta and rc argument names in the logs refer to the source and
destination CLIs respectively. Each template records both exact versions.
Requires the local development toolchain and cached Cargo dependencies.
With --build, compile the Wasm UI and test the native command after both
upgrade and restore. Use an absolute CARGO_TARGET_DIR for shared host builds.
"""

import argparse
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time

from upgrade import contents, read_lock, run
from upgrade_matrix import TEMPLATES

HERE = Path(__file__).resolve().parent
COMMAND = HERE.parent / "examples/custom-command/create.py"


def digest(files):
    return hashlib.sha256(json.dumps(files, sort_keys=True).encode()).hexdigest()


def replace(path, old, new):
    text = path.read_text(encoding="utf-8")
    assert text.count(old) == 1, path
    path.write_text(text.replace(old, new), encoding="utf-8")


def customize(beta, app, sample):
    run(beta, app, "add", "clipboard")
    for path in (
        "src-tauri/src/main.rs", "src-tauri/src/inspect.rs", "src-tauri/build.rs",
        "src-tauri/tests/inspect_ipc.rs", "webApp/src/Inspect.kt",
    ):
        shutil.copy2(sample / path, app / path)
    cap = app / "src-tauri/capabilities/main.json"
    policy = json.loads(cap.read_text(encoding="utf-8"))
    policy["permissions"].append("allow-inspect-text")
    cap.write_text(json.dumps(policy, indent=2) + "\n", encoding="utf-8")
    replace(
        app / "webApp/src/App.kt", "fun App() {",
        'fun App() {\n    androidx.compose.runtime.LaunchedEffect(Unit) { inspectText("你好，世界") }',
    )
    (app / ".draft").write_text("未保存草稿\r\n第二行", encoding="utf-8")
    host = app / "src-tauri"
    for file in ("Cargo.toml", "tauri.conf.json"):
        replace(host / file, '"0.1.0"', '"0.2.0"')
    replace(host / "Cargo.toml", "[dependencies]", '[dependencies]\nserde_json = "1"')
    run("cargo", host, "update", "--workspace", "--offline")
    assert 'name = "my-app"\nversion = "0.2.0"' in (host / "Cargo.lock").read_text()


def build(cli, app, log):
    # A separate copy keeps generated files and caches out of tree comparisons.
    record = {"started_utc": datetime.now(timezone.utc).isoformat()}
    print(log.parent.name, log.stem, "building", record["started_utc"], flush=True)
    with tempfile.TemporaryDirectory(dir=app.parent) as tmp:
        project = shutil.copytree(app, Path(tmp) / "my-app")
        with log.open("w", encoding="utf-8") as stream:
            for stage, command in [
                ("web", [cli, "web"]),
                ("ipc", ["cargo", "test", "--locked", "--offline", "--manifest-path",
                         "src-tauri/Cargo.toml", "--features", "custom-protocol", "--test", "inspect_ipc"]),
            ]:
                start = time.monotonic()
                subprocess.run(command, cwd=project, check=True, stdout=stream, stderr=subprocess.STDOUT)
                elapsed = round(time.monotonic() - start, 3)
                record[f"{stage}_seconds"] = elapsed
                print(f"{stage} wall time {elapsed}s", file=stream, flush=True)
        wasm = project / "build/ktpane/web/webApp.wasm"
        data = wasm.read_bytes()
        assert data[:4] == b"\0asm"
        assert "1 passed" in log.read_text(encoding="utf-8")
        record.update(wasm_sha256=hashlib.sha256(data).hexdigest(), wasm_bytes=len(data))
        print(log.parent.name, log.stem, "PASS", record, flush=True)
        return record


def exercise(beta, rc, sample, template, output, compile_apps):
    work = output / template
    work.mkdir()
    with tempfile.TemporaryDirectory(dir=work) as tmp:
        tmp = Path(tmp)
        app, target = tmp / "my-app", tmp / "fresh/my-app"
        for cli, path in [(beta, app), (rc, target)]:
            run(cli, tmp, "new", path, "--template", template)
            version = read_lock(path)["version"]
            fixture = HERE / f"fixtures/ktpane-{version}.json"
            assert read_lock(path) == json.loads(fixture.read_text(encoding="utf-8"))
        origin, destination = read_lock(app), read_lock(target)
        assert (origin["version"], destination["version"]) in {
            ("1.1.0-beta.3", "1.1.0-rc.1"), ("1.1.0-rc.1", "1.2.0-alpha.1"),
            ("1.2.0-alpha.1", "1.2.0-alpha.2"),
            ("1.2.0-alpha.2", "1.2.0-alpha.3"),
            ("1.2.0-alpha.3", "1.2.0-alpha.4"),
        }
        needs_notice = template == "editor" and origin["version"] == "1.1.0-beta.3"
        customize(beta, app, sample)
        backup = shutil.copytree(app, tmp / "backup")
        before = contents(backup)
        stock = contents(target)
        assert contents(app) == before
        doctor = run(rc, app, "doctor")
        assert "Framework  upgrade available" in doctor and "4 local changes kept" in doctor
        preview = run(rc, app, "upgrade", "--dry-run")
        assert contents(app) == before
        assert ("watchCloseRequests" in preview) == needs_notice
        changes = [line[2:] for line in preview.splitlines() if line.startswith(("+ ", "~ "))]
        changed = sorted(p for p, d in destination["files"].items() if origin["files"].get(p) != d)
        # Main.kt is application-owned. Only exact historical template
        # entries can be migrated to the additional offline font fallback.
        entry = "webApp/src/Main.kt"
        migrated = [entry] if origin["version"] == "1.2.0-alpha.1" else []
        assert changes == migrated + changed + ["ktpane.lock"]
        if migrated:
            assert b"noto-devanagari.woff2" in (target / entry).read_bytes()
        (work / "preview.log").write_text(doctor + preview, encoding="utf-8")

        # One diagnostic must identify every conflict, even with other clean edits pending.
        conflicts = changed[-2:]
        assert len(conflicts) == 2
        for path in conflicts:
            (app / path).write_bytes(b"// edited locally\n")
        dirty = contents(app)
        for args in [("doctor",), ("upgrade", "--dry-run"), ("upgrade",)]:
            error = run(rc, app, *args, succeeds=False)
            assert "upgrade conflict" in error and all(p in error for p in conflicts)
            assert contents(app) == dirty
        for path in conflicts:
            if (backup / path).exists():
                shutil.copy2(backup / path, app / path)
            else:
                # The simulated collision is a new file in this temporary tree.
                assert (app / path).read_bytes() == b"// edited locally\n"
                (app / path).unlink()
        assert contents(app) == before
        applied = run(rc, app, "upgrade")
        assert ("watchCloseRequests" in applied) == needs_notice
        upgraded = contents(app)
        assert upgraded == {**before, **{p: stock[p] for p in changes}}
        assert read_lock(app) == destination
        assert "Framework  current" in run(rc, app, "doctor")
        assert "No changes" in run(rc, app, "upgrade")
        for options in [("--dry-run",), ()]:
            assert "downgrade" in run(beta, app, "upgrade", *options, succeeds=False)
            assert contents(app) == upgraded

        # Simulate process termination after a prefix of edits, with the old lock intact.
        interrupted = shutil.copytree(backup, tmp / "interrupted")
        partial = changed[:len(changed) // 2]
        for path in partial:
            shutil.copy2(app / path, interrupted / path)
        assert read_lock(interrupted) == origin
        run(rc, interrupted, "upgrade")
        assert contents(interrupted) == upgraded
        result = {
            "before": origin["version"], "after": destination["version"],
            "changes": changes, "conflicts": conflicts, "resumed_after": partial,
            "backup_sha256": digest(before), "upgraded_sha256": digest(upgraded),
        }
        if compile_apps:
            result["upgraded_build"] = build(rc, app, work / "upgraded.log")

        # A downgrade command is unsafe. Restore the whole tree and check it with the corresponding CLI.
        app.rename(tmp / "quarantine")
        shutil.copytree(backup, app)
        assert read_lock(app) == origin
        assert "No changes" in run(beta, app, "upgrade", "--dry-run")
        (work / "restored-doctor.log").write_text(run(beta, app, "doctor"), encoding="utf-8")
        restored = contents(app)
        assert restored == before
        result.update(restored=read_lock(app)["version"], restored_sha256=digest(restored),
                      files_restored=len(restored))
        if compile_apps:
            result["restored_build"] = build(beta, app, work / "restored.log")
        print(template, "PASS", result, flush=True)
        return result


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ("beta", "rc", "output"):
        parser.add_argument(key, type=lambda path: Path(path).resolve())
    parser.add_argument("--build", action="store_true")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    assert not any(args.output.iterdir()), "Use an empty output directory"
    results = {
        "beta_cli_sha256": hashlib.sha256(args.beta.read_bytes()).hexdigest(),
        "rc_cli_sha256": hashlib.sha256(args.rc.read_bytes()).hexdigest(),
    }
    with tempfile.TemporaryDirectory(dir=args.output) as tmp:
        # Pin both executables for the full matrix, even if another local
        # build replaces target/debug/ktpane while tests are running.
        for cli, source in (("beta", args.beta), ("rc", args.rc)):
            pinned = Path(tmp) / (cli + source.suffix)
            shutil.copy2(source, pinned)
            assert hashlib.sha256(pinned.read_bytes()).hexdigest() == results[f"{cli}_cli_sha256"]
            setattr(args, cli, pinned)
        custom = Path(tmp) / "my-app"
        subprocess.run([sys.executable, "-B", COMMAND, "--cli", args.beta, custom], check=True)
        for template in TEMPLATES:
            results[template] = exercise(args.beta, args.rc, custom, template, args.output, args.build)
            (args.output / "results.json").write_text(json.dumps(results, indent=2) + "\n")
