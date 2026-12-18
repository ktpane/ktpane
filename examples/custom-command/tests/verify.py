"""Build in a disposable directory and check the app's IPC contract."""

import argparse
import os
from pathlib import Path
import subprocess
import sys
import tempfile

EXAMPLE = Path(__file__).resolve().parents[1]

# In --desktop mode only, ask the real Kotlin adapter to check both branches.
# The builtin setTitle command acknowledges completion and closes this app.
KOTLIN_PROBE = '''
    LaunchedEffect(Unit) {
        withFrameNanos { }
        val success = inspectAndUpdateTitle("KtPane 中文")
        val empty = inspectText("  ")
        val long = inspectText("a".repeat(1025))
        val passed = success == "9 个 Unicode 标量值，13 个 UTF-8 字节" &&
            empty == DesktopResult.Failed("请输入非空文本。") &&
            long == DesktopResult.Failed("文本不能超过 1024 个 UTF-8 字节。")
        KtPane.window.setTitle(if (passed) "INSPECT-PASS" else "INSPECT-FAIL")
    }
'''

RUST_PROBE = '''
    if title == "INSPECT-PASS" || title == "INSPECT-FAIL" {
        use tauri::Manager;
        println!("{title}");
        window.app_handle().exit(0);
    }
'''


def instrument(path, marker, block):
    source = path.read_text(encoding="utf-8")
    if source.count(marker) != 1:
        raise SystemExit(f"Cannot instrument {path.name}")
    path.write_text(source.replace(marker, marker + block), encoding="utf-8")


def verify(cli, app, desktop):
    subprocess.run([sys.executable, EXAMPLE / "create.py", app, "--cli", cli], check=True)
    host = app / "src-tauri"
    if desktop:
        instrument(app / "webApp/src/App.kt", "fun App() {", KOTLIN_PROBE)
        instrument(host / "src/main.rs", "window.set_title(&title).map_err(|e| e.to_string())?;", RUST_PROBE)
    subprocess.run([cli, "--project", app, "web"], check=True)
    options = ["--manifest-path", host / "Cargo.toml", "--locked", "--features", "custom-protocol"]
    subprocess.run(["cargo", "test", *options], check=True)
    if desktop:
        subprocess.run(["cargo", "build", *options], check=True)
        target = Path(os.environ.get("CARGO_TARGET_DIR", host / "target"))
        binary = target.resolve() / "debug" / (app.name + (".exe" if os.name == "nt" else ""))
        result = subprocess.run([binary], cwd=app, check=True, timeout=60, stdout=subprocess.PIPE)
        if b"INSPECT-PASS" not in result.stdout.splitlines():
            raise SystemExit("Desktop probe did not confirm success, input errors and setTitle")
        print("Kotlin/Wasm and native Tauri command passed")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cli", default="ktpane", help="path to the ktpane executable")
    parser.add_argument("--desktop", action="store_true", help="also launch a self-closing test window")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="ktpane-command-") as temp:
        verify(args.cli, Path(temp) / "inspect-check", args.desktop)
