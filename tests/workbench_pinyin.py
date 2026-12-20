"""macOS only. Run on a visible desktop with Simplified Pinyin enabled, on disposable Tauri hosts."""
import argparse
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile

from workbench_native import prepare

START = """
        .setup(|app| {
            use tauri::Manager;
            app.get_webview_window("main").unwrap().with_webview(|view| unsafe {
                extern "C" { fn probe(view: *mut std::ffi::c_void); }
                probe(view.inner().cast());
            })?;
            Ok(())
        })
"""


def exercise(project, directory, rounds, interval):
    host, _, main, builder = prepare(project, directory)
    # Cargo-run hosts on macOS can share the default WKWebsiteDataStore even
    # when their Tauri identifiers differ. Never edit an existing draft.
    config = host / "tauri.conf.json"
    data = json.loads(config.read_text())
    data["app"]["windows"][0]["incognito"] = True
    config.write_text(json.dumps(data))
    main.write_text(main.read_text().replace(builder, builder + START))
    source = Path(__file__).with_name("workbench-pinyin.m").resolve()
    subprocess.run(["clang", "-fobjc-arc", "-c", str(source), "-o", "probe.o"], cwd=host, check=True)
    build = host / "build.rs"
    build.write_text(build.read_text().replace("fn main() {", """fn main() {
    println!("cargo:rustc-link-arg={}/probe.o", env!("CARGO_MANIFEST_DIR"));
    println!("cargo:rustc-link-lib=framework=Carbon");
    println!("cargo:rustc-link-lib=framework=WebKit");"""))
    env = dict(os.environ, PROBE_STORE=str(directory / "probe-data"),
               PROBE_ROUNDS=str(rounds), PROBE_INTERVAL=str(interval))
    subprocess.run(["cargo", "run", "--quiet", "--locked", "--features", "custom-protocol"],
                   cwd=host, env=env, timeout=360 + rounds * 8, check=True)


if __name__ == "__main__":
    if sys.platform != "darwin":
        raise SystemExit("Requires macOS and the system Pinyin input method")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apps", type=Path, nargs="+")
    parser.add_argument("--rounds", type=int, default=30, choices=range(1, 101), metavar="N")
    parser.add_argument("--interval-ms", type=int, default=28, choices=range(0, 501), metavar="MS",
                        help="Time between Return and first letter. Zero stress-tests overlapping AppKit calls.")
    args = parser.parse_args()
    for app in args.apps:
        print(app.name, flush=True)
        with tempfile.TemporaryDirectory(prefix="ktpane-pinyin-") as tmp:
            exercise(app.resolve(), Path(tmp), args.rounds, args.interval_ms)
