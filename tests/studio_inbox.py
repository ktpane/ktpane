"""Independent process and disk checks for the same Rust store the Tauri commands use."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
from concurrent.futures import ThreadPoolExecutor


SOURCE = Path(__file__).resolve().parents[1] / "examples/workbench/studio_store.rs"
MAIN = r"""
mod studio_store;
use std::{io::Read, path::Path};

fn main() {
    let root = Path::new("isolated-store");
    let result = match std::env::args().nth(1).as_deref() {
        Some("read") => studio_store::inbox(root).map(|records| serde_json::json!(records)),
        mode => {
            let mut value = String::new();
            std::io::stdin().read_to_string(&mut value).unwrap();
            let request = serde_json::from_str(&value).unwrap();
            studio_store::accept(root, request, mode == Some("refuse")).map(|ack| serde_json::json!(ack))
        }
    };
    println!("{}", serde_json::to_string(&result).unwrap());
}
"""


def probe(project):
    (project / "src").mkdir()
    shutil.copy(SOURCE, project / "src/studio_store.rs")
    (project / "src/main.rs").write_text(MAIN)
    (project / "Cargo.toml").write_text("""
[package]
name = "ktpane-studio-check"
version = "0.0.1"
edition = "2021"
[dependencies]
serde = {version = "1", features = ["derive"]}
serde_json = "1"
tempfile = "3"
[profile.dev]
debug = 0
""")
    target = project / "target"
    subprocess.run(["cargo", "build", "--quiet", "--offline", "--target-dir", target], cwd=project, check=True)
    binary = target / "debug" / ("ktpane-studio-check.exe" if os.name == "nt" else "ktpane-studio-check")
    prefix = "👩🏽‍💻 你好 "
    reference = "@Shared/Notes.kt"
    start = len(prefix.encode("utf-16-le")) // 2
    req = dict(
        workspace="Notes", session="notes", revision=7, messageId="a" * 32, model="deepseek-pro",
        permission="view", text=prefix + reference, selection=[start, start + len(reference)],
        references=[dict(source="file", id=reference[1:], text=reference, start=start)],
    )

    def invoke(payload=None, mode="receive"):
        result = subprocess.run([binary, "read" if payload is None else mode], cwd=project, check=True,
                                input=json.dumps(payload), capture_output=True, text=True)
        return json.loads(result.stdout)

    assert invoke() == {"Ok": []}
    assert invoke(req, "refuse") == {"Err": "refused"}
    for bad in [dict(workspace="Other"), dict(session="../"), dict(model=""), dict(permission="root"),
                dict(messageId=""), dict(revision=0), dict(text=prefix), dict(selection=[1, 1]),
                dict(references=[dict(req["references"][0], source="session")]),
                dict(references=[dict(req["references"][0], id="../Notes.kt")]),
                dict(references=req["references"] * 2),
                dict(references=[dict(req["references"][0], start=len(prefix))])]:
        assert invoke(req | bad) == {"Err": "invalid"}, bad
    assert invoke() == {"Ok": []}

    with ThreadPoolExecutor(max_workers=6) as workers:
        replies = list(workers.map(invoke, [req] * 6))
    assert replies.count({"Ok": [1, False]}) == 1
    assert replies.count({"Ok": [1, True]}) == 5
    assert invoke(req | dict(permission="full")) == {"Err": "conflict"}
    folder = project / "isolated-store"
    path = folder / "inbox.json"
    received = json.loads(path.read_bytes())
    assert len(received) == 1
    item = received[0]
    assert item["request"] == req
    source = folder / "workspace/Shared/Notes.kt"
    content = source.read_bytes()
    assert item["files"] == [dict(id="Shared/Notes.kt", bytes=len(content), content=content.decode())]
    assert b"Shared note" in content
    assert invoke() == {"Ok": received}
    other = req | dict(session="new-2", revision=1, messageId="b" * 32, model="deepseek-flash High",
                       permission="workspace", text="@App/Notes.kt @Shared/Notes.kt", selection=[0, 0],
                       references=[dict(source="file", id="App/Notes.kt", text="@App/Notes.kt", start=0),
                                   dict(req["references"][0], start=len("@App/Notes.kt "))])
    for bad in [b"\xff", b" " * (16 * 1024 + 1)]:
        source.write_bytes(bad)
        assert invoke(other) == {"Err": "storage"}
        assert invoke() == {"Ok": received}
    replacement = "第二次提交之前改动文件"
    source.write_text(replacement, encoding="utf8")
    assert invoke(other) == {"Ok": [2, False]}
    second = invoke()["Ok"][1]
    assert "App note" in second["files"][0]["content"]
    assert second["files"][1]["content"] == replacement
    assert second["files"][1]["bytes"] == len(replacement.encode())
    assert invoke(req) == {"Ok": [1, True]}
    assert invoke()["Ok"] == [item, second]
    saved = path.read_bytes()
    for corrupt in [
        b"[",
        json.dumps([dict(item, files=[])]).encode(),
        json.dumps([dict(item, files=[dict(item["files"][0], bytes=0)])]).encode(),
        json.dumps([item, dict(item, sequence=2)]).encode(),
    ]:
        path.write_bytes(corrupt)
        assert invoke() == {"Err": "corrupt"}
        assert invoke(req) == {"Err": "corrupt"}
        assert path.read_bytes() == corrupt
    path.write_bytes(saved)
    print("Studio · 2 sessions · 2 same-name files · 12 invalid requests · refusal · "
          "6 concurrent submissions, 1 new entry · duplicate and conflicting retries · "
          "UTF-16 · independent JSON and process reread · corrupt store preserved")
    return binary


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ui", help="URL of the loopback Studio build for the additional Chromium test")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory(prefix="ktpane-studio-") as root:
        binary = probe(Path(root))
        if args.ui:
            project = Path(root) / "ui"
            project.mkdir()
            script = Path(__file__).resolve().with_name("studio-ui.mjs")
            subprocess.run(["node", script, args.ui, binary], cwd=project, check=True)
