"""Real Notes/Tauri close, cancel, retry and permission checks, without global input.

Run python3 -B tests/notes_restart.py CLI on a desktop. Only the temporary
project is instrumented. Use an absolute CARGO_TARGET_DIR for faster builds.
"""

import argparse
import json
import os
from pathlib import Path
import queue
import subprocess
import tempfile
import threading
import time


OBSERVER = """
        .setup(|app| {
            use tauri::Manager;
            let win = app.get_webview_window("main").unwrap();
            let gate = std::path::PathBuf::from(std::env::var_os("KTPANE_TEST_CLOSE").unwrap());
            println!("TEST_HOST {}", std::process::id());
            std::thread::spawn(move || loop {
                if std::fs::remove_file(&gate).is_ok() {
                    // Native WindowEvent::CloseRequested, not a JS event.
                    if win.close().is_err() { return; }
                }
                std::thread::sleep(std::time::Duration::from_millis(100));
            });
            Ok(())
        })
"""

PROBE = """
    LaunchedEffect(note) {
        suspend fun signal(s: String) {
            check(KtPane.window.setTitle("QA-" + s) is DesktopResult.Ok)
        }
        while (!registered && note.closeWarning == null) kotlinx.coroutines.delay(25)
        if (!registered) {
            check(note.closeWarning!!.contains("另存"))
            signal("watch-denied")
            return@LaunchedEffect
        }
        val draft = "保留草稿 RC1"
        note.editor.edit { replace(0, length, draft) }
        check(note.dirty)
        signal("dirty")
        while (note.pending != Action.Close) kotlinx.coroutines.delay(25)
        note.cancel()
        check(note.pending == null && note.dirty && note.text == draft)
        signal("cancelled")
        while (note.pending != Action.Close) kotlinx.coroutines.delay(25)
        check(note.text == draft)
        signal("allow")
        note.confirm(false)
        while (note.issue == null) kotlinx.coroutines.delay(25)
        check(note.text == draft && note.dirty)
        signal("destroy-failed")
    }
"""


def instrument(root):
    host = root / "src-tauri/src/main.rs"
    code = (
        host.read_text()
        .replace(".invoke_handler(", OBSERVER + "        .invoke_handler(", 1)
        .replace(
            "    window.set_title(&title)",
            """    if title.starts_with("QA-") { println!("{}", title); }
    window.set_title(&title)""",
            1,
        )
    )
    host.write_text(code)
    source = root / "webApp/src/App.kt"
    source.write_text(
        source.read_text()
        .replace(
            "    DisposableEffect(note) {",
            """    var registered by remember { mutableStateOf(false) }
    DisposableEffect(note) {""",
        )
        .replace(
            "            note.closeWarning = when",
            """            registered = result is DesktopResult.Ok
            note.closeWarning = when""",
        )
        .replace("    PaneTheme(dark) {", PROBE + "    PaneTheme(dark) {", 1)
    )
    return host


def run(cli, work):
    app = work / "notes-close-test"
    gate = work / "close"
    subprocess.run(
        [cli, "new", app, "--template", "editor", "--id", "dev.ktpane.testing.restart"],
        check=True,
    )
    host = instrument(app)
    permissions = app / "src-tauri/capabilities/main.json"

    def revoke(grant):
        data = json.loads(permissions.read_text())
        data["permissions"].remove(grant)
        permissions.write_text(json.dumps(data))

    child = subprocess.Popen(
        [cli, "dev"],
        cwd=app,
        start_new_session=True,
        text=True,
        env=dict(os.environ, KTPANE_TEST_CLOSE=str(gate)),
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
    )
    events = queue.Queue()
    hosts = []

    def read():
        for line in child.stdout:
            print(line.rstrip(), flush=True)
            if line.startswith("TEST_HOST "):
                hosts.append(int(line.split()[1]))
            events.put(line)
        events.put(None)

    def wait(label):
        end = time.monotonic() + 420
        while True:
            line = events.get(timeout=max(end - time.monotonic(), 0))
            assert line is not None, label
            if label in line:
                return

    reader = threading.Thread(target=read, daemon=True)
    reader.start()
    try:
        wait("QA-dirty")
        host.write_text(host.read_text() + "\n// a Rust edit while dirty\n")
        wait("Native changes pending")
        gate.touch()
        wait("QA-cancelled")
        revoke("core:window:allow-destroy")
        time.sleep(1)
        assert len(hosts) == 1
        os.kill(hosts[0], 0)
        gate.touch()
        wait("QA-allow")
        wait("QA-dirty")
        assert len(set(hosts)) == len(hosts) == 2
        revoke("core:event:allow-listen")
        wait("Native changes pending")
        gate.touch()
        wait("QA-cancelled")
        gate.touch()
        wait("QA-destroy-failed")
        assert len(hosts) == 2
        os.kill(hosts[-1], 0)
    finally:
        child.terminate()
        child.wait(timeout=30)
        reader.join(timeout=5)
    # A developer interrupt intentionally ends the previous session. Start a
    # fresh host with listening revoked and require an actionable warning.
    child = subprocess.Popen(
        [cli, "dev"],
        cwd=app,
        start_new_session=True,
        text=True,
        env=dict(os.environ, KTPANE_TEST_CLOSE=str(gate)),
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
    )
    events = queue.Queue()
    reader = threading.Thread(target=read, daemon=True)
    reader.start()
    try:
        wait("QA-watch-denied")
        assert len(hosts) == 3
    finally:
        child.terminate()
        child.wait(timeout=30)
        reader.join(timeout=5)
    print(
        "PASS native cancellation, single restart, denied destroy and denied listener"
    )


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("cli", type=Path)
    with tempfile.TemporaryDirectory(prefix="ktpane-close-") as work:
        run(parser.parse_args().cli.resolve(strict=True), Path(work))
