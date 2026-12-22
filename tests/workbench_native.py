"""Run after examples/workbench/create.py and ktpane build. Uses a fresh local data namespace."""
import argparse
import json
import os
import re
from pathlib import Path
import shutil
import subprocess
import tempfile
import uuid

OBSERVER = """
        .setup(|app| {
            use tauri::Manager;
            let handle = app.handle().clone();
            let window = app.get_webview_window("main").unwrap();
            std::thread::spawn(move || {
                for _ in 0..600 {
                    let title = window.title().unwrap_or_default();
                    if title.starts_with("a2-") {
                        println!("NATIVE:{}", title);
                        handle.exit(if title.starts_with("a2-ok-") { 0 } else { 1 });
                        return;
                    }
                    std::thread::sleep(std::time::Duration::from_millis(100));
                }
                handle.exit(2);
            });
            Ok(())
        })
"""


def prepare(project, directory):
    web = directory / "build/ktpane/web"
    host = directory / "src-tauri"
    shutil.copytree(project / "src-tauri", host, ignore=shutil.ignore_patterns("target", "gen"))
    # copytree preserves mtimes. A shared Cargo target may otherwise reuse a
    # previous Pinyin observer's linker arguments after its probe.o was removed.
    (host / "build.rs").touch()
    shutil.copytree(project / "build/ktpane/web", web)
    config = host / "tauri.conf.json"
    data = json.loads(config.read_text())
    data["identifier"] = "dev.ktpane.probe-" + uuid.uuid4().hex
    config.write_text(json.dumps(data))
    main = host / "src/main.rs"
    builder = "tauri::Builder::default()"
    assert main.read_text().count(builder) == 1
    # Only the disposable observer uses temporary storage. Preserve real app data.
    for module in ["studio", "feed"]:
        path = host / ("src/" + module + ".rs")
        if path.exists():
            code = path.read_text()
            code, n = re.subn(r"app\s*\.path\(\)\s*\.app_local_data_dir\(\)",
                               lambda m: m[0] + '.map(|_| std::path::PathBuf::from(env!("PROBE_STORE")))', code)
            assert n == 1
            path.write_text(code)
    return host, web, main, builder


def run(project, directory):
    host, web, main, builder = prepare(project, directory)
    shutil.copy2(Path(__file__).with_name("workbench-native.mjs"), web)
    index = web / "index.html"
    assert "</head>" in index.read_text()
    index.write_text(index.read_text().replace("</head>",
        '<script type="module" src="workbench-native.mjs"></script></head>'))
    main.write_text(main.read_text().replace(builder, builder + OBSERVER))
    env = dict(os.environ, PROBE_STORE=str(directory / "probe-data"))
    cmd = ["cargo", "run", "--quiet", "--locked", "--features", "custom-protocol"]
    for state in ("sent", "reopened"):
        result = subprocess.run(cmd, cwd=host, env=env, text=True, stdout=subprocess.PIPE, timeout=480)
        print(project.name, result.stdout.strip(), flush=True)
        result.check_returncode()
        assert f"NATIVE:a2-ok-{state}" in result.stdout


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apps", type=Path, nargs="+")
    for app in parser.parse_args().apps:
        with tempfile.TemporaryDirectory(prefix="ktpane-native-") as tmp:
            run(app.resolve(), Path(tmp))
