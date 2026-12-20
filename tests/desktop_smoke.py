"""End-to-end test: compile an independent project, run real Tauri IPC and reload.

Build the Rust CLI first. Run on a desktop, or under xvfb-run on Linux.
Only the disposable app is instrumented. No desktop input is synthesized.
"""

import argparse
from pathlib import Path
import subprocess
import tempfile

# A test observer on the native side. A second title in the same process is
# required so that restarting the app cannot masquerade as a frontend reload.
OBSERVER = '''
        .setup(|app| {
            use tauri::Manager;
            let handle = app.handle().clone();
            let window = app.get_webview_window("main").unwrap();
            std::thread::spawn(move || {
                let mut first = false;
                for _ in 0..1800 {
                    let title = window.title().unwrap_or_default();
                    if title == "Missing Compose stylesheet" {
                        eprintln!("Compose Shadow DOM style was blocked. Check the packaged CSP.");
                        handle.exit(1);
                        return;
                    }
                    if title == "KtPane stage 1" && !first {
                        first = true;
                        println!("NATIVE:1");
                        if !__WATCH__ { handle.exit(0); return; }
                    }
                    if title == "KtPane stage 2" && first {
                        println!("NATIVE:2");
                        handle.exit(0);
                        return;
                    }
                    std::thread::sleep(std::time::Duration::from_millis(100));
                }
                eprintln!("Missing title change through Kotlin/Wasm → Tauri IPC");
                handle.exit(1);
            });
            Ok(())
        })
'''

PROBE = '''
    LaunchedEffect(Unit) {
        withFrameNanos { }
        check(KtPane.isDesktop)
        if (!hasComposeStyle()) {
            KtPane.window.setTitle("Missing Compose stylesheet")
            return@LaunchedEffect
        }
        check(KtPane.window.isMaximized() is DesktopResult.Ok)
        check(KtPane.window.setTitle("KtPane stage 1") is DesktopResult.Ok)
    }
'''

STYLE_CHECK = '''
@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
private fun hasComposeStyle(): Boolean =
    js("Boolean(document.querySelector('compose-component')?.firstElementChild?.shadowRoot?.querySelector('style')?.sheet)")
'''


def build_release(cli, app):
    # The CLI reports Cargo's actual artifact, including custom target dirs
    # and target triples from environment variables or .cargo/config.toml.
    prefix, suffix = "Release binary  ", " (no installer)"
    executable = None
    command = [cli, "build", "--no-bundle"]
    with subprocess.Popen(command, cwd=app, text=True, encoding="utf-8", errors="replace",
                          stdout=subprocess.PIPE) as build:
        for line in build.stdout:
            print(line, end="", flush=True)
            line = line.rstrip("\r\n")
            if line.startswith(prefix) and line.endswith(suffix):
                executable = app / line[len(prefix):-len(suffix)]
        if build.wait():
            raise subprocess.CalledProcessError(build.returncode, command)
    if executable is None or not executable.is_file():
        raise SystemExit(f"Missing release binary reported by ktpane: {executable}")
    return executable


def attach(cli, app):
    module = app / "webClient"
    (module / "src").mkdir(parents=True)
    (app / "project.yaml").write_text("modules: [webClient]\n", encoding="utf-8")
    (module / "module.yaml").write_text(
        "product: wasm-js/app\nsettings:\n  compose: enabled\n"
        "dependencies:\n  - $compose.foundation\n", encoding="utf-8")
    main = module / "src/Main.kt"
    main.write_text('''import androidx.compose.ui.window.ComposeViewport
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun main() {
    ComposeViewport(configure = { fontFallbackUrl = null }) { App() }
}
''', encoding="utf-8")
    kotlin = module / "src/App.kt"
    kotlin.write_text('''import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Box
@Composable fun App() { Box {} }
''', encoding="utf-8")
    before = {p: p.read_bytes() for p in app.rglob("*") if p.is_file()}
    subprocess.run([cli, "init", "--dry-run"], cwd=app, check=True)
    assert before == {p: p.read_bytes() for p in app.rglob("*") if p.is_file()}
    subprocess.run([cli, "init"], cwd=app, check=True)
    repeat = subprocess.check_output([cli, "init"], cwd=app)
    assert b"No changes" in repeat
    assert all(p.read_bytes() == before[p] for p in [main, kotlin])
    # Only now add the same SDK test observer as the new-project path.
    kotlin.write_text("import dev.ktpane.sdk.*\n" + kotlin.read_text(encoding="utf-8"), encoding="utf-8")
    return kotlin


def run(cli, folder, watch, existing, template='minimal', once=False, release=False):
    app = folder / "desktop-check"
    if existing:
        kotlin = attach(cli, app)
    else:
        subprocess.run([cli, "new", app.name, "--template", template], cwd=folder, check=True)
        kotlin = app / "webApp/src/App.kt"
    host = app / "src-tauri/src/main.rs"
    marker = ".invoke_handler("
    source = host.read_text(encoding="utf-8")
    assert source.count(marker) == 1
    host.write_text(source.replace(marker, OBSERVER.replace("__WATCH__", str(watch).lower()) + marker), encoding="utf-8")
    source = kotlin.read_text(encoding="utf-8")
    assert source.count("fun App() {") == 1
    if template == "showcase":
        source = source.replace("import androidx.compose.runtime.*", "import androidx.compose.runtime.*\nimport dev.ktpane.sdk.*")
    # Let Notes finish setting its initial document title before observing IPC.
    probe = PROBE.replace("withFrameNanos { }", "withFrameNanos { }\n        kotlinx.coroutines.delay(550)") if template == "editor" else PROBE
    initial = source.replace("fun App() {", "fun App() {" + probe) + STYLE_CHECK
    kotlin.write_text(initial, encoding="utf-8")
    # Reuse the project's Kotlin caches when checking both targets. Each mode
    # still starts a fresh process and must produce its own IPC observations.
    if once:
        print(f"Starting {template} dev --no-watch", flush=True)
        observe([cli, "dev", "--no-watch"], app, kotlin, initial, False)
    elif watch:
        observe([cli, "dev"], app, kotlin, initial, True)
    if release or not (once or watch):
        print(f"Starting {template} release", flush=True)
        observe([build_release(cli, app)], app, kotlin, initial, False)


def observe(command, app, kotlin, initial, watch):
    observed = []
    with subprocess.Popen(command, cwd=app, text=True, encoding="utf-8", errors="replace",
                          stdout=subprocess.PIPE, stderr=subprocess.STDOUT) as child:
        for line in child.stdout:
            print(line, end="", flush=True)
            if line.strip() == "NATIVE:1":
                observed.append(1)
                if watch:
                    kotlin.write_text(initial.replace("KtPane stage 1", "KtPane stage 2"), encoding="utf-8")
            elif line.strip() == "NATIVE:2":
                observed.append(2)
        if child.wait() != 0 or observed != ([1, 2] if watch else [1]):
            raise SystemExit(f"Desktop smoke failed. Observed native titles {observed}")
    print("Desktop smoke passed", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("cli", type=Path)
    parser.add_argument("--release", action="store_true", help="launch release, after dev if combined with --once")
    parser.add_argument("--once", action="store_true", help="verify a single dev build without watching")
    parser.add_argument("--template", choices=["minimal", "desktop", "editor", "showcase"], default="minimal")
    parser.add_argument("--existing", action="store_true", help="attach an existing Compose app using init")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="ktpane-e2e-") as temp:
        run(args.cli.resolve(), Path(temp), not (args.release or args.once), args.existing,
            args.template, args.once, args.release)
