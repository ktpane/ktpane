"""macOS 14+. Run with a built workbench-feed project and Cargo's offline cache.

Only the throwaway copy contains the observer. It requests six pinned public
PNGs, three MDN flower clip URLs with --video, or one pinned public PNG with
--avatars, or one public example.org metadata lookup with --links. With --warnings a single test PNG is allowed after reveal. Keep the product CSP, Tauri permissions and media runtime intact.
"""
import argparse
import hashlib
import json
import os
import platform
import shutil
import subprocess
import tempfile
import uuid
from pathlib import Path

from workbench_native import OBSERVER, prepare

AVATAR_URL = ("https://raw.githubusercontent.com/CodyTseng/jumble/"
              "55c7d26753fc2b0e5940cc462358016179b557e1/src/screenshots/avatars/ren.png?avatar-read=2")


def avatar_receipts(store, evidence):
    # Compare all four on-disk records independently of the webview's IPC view.
    root = store / "fieldnotes-local-v1"
    snapshots = []
    assert len(evidence["ids"]) == len(set(evidence["ids"])) == 3
    assert json.loads((root / "order.json").read_text()) == {
        event_id: index for index, event_id in enumerate(evidence["ids"])}
    for path in [root, *(root / f"relay-{n}" for n in range(1, 4))]:
        events = json.loads((path / "events.json").read_text())
        assert [event["id"] for event in events] == evidence["ids"]
        assert all(event["kind"] == 1 for event in events)
        profiles = json.loads((path / "profiles.json").read_text())
        assert len(profiles) == 1
        profile = profiles[0]
        assert profile["kind"] == 0 and profile["id"] == evidence["profileId"]
        assert profile["pubkey"] == events[0]["pubkey"] and len(profile["sig"]) == 128
        assert json.loads(profile["content"]) == {"picture": AVATAR_URL, "about": "本机头像 · 迟雨"}
        signed = [0, profile["pubkey"], profile["created_at"], 0, profile["tags"], profile["content"]]
        encoded = json.dumps(signed, ensure_ascii=False, separators=(",", ":")).encode()
        assert hashlib.sha256(encoded).hexdigest() == profile["id"]
        snapshots.append((events, profile))
    assert all(snapshot == snapshots[0] for snapshot in snapshots)
    return snapshots[0]


def list_receipts(store, evidence, kind):
    root = store / "fieldnotes-local-v1"
    snapshots = []
    name, expected = {"follow": ("follows.json", 3), "bookmarks": ("bookmarks.json", 10003)}.get(kind, ("mutes.json", 10000))
    for path in [root, *(root / f"relay-{n}" for n in range(1, 4))]:
        events = json.loads((path / "events.json").read_text())
        item, = json.loads((path / name).read_text())
        assert len(events) == 3 and item["kind"] == expected
        assert item["id"] == evidence["revision"] and evidence["network"] == 0
        if kind == "follow":
            assert item["content"] == ""
            saved = evidence["revision"] == evidence["previous"]
            assert item["tags"] == ([["p", events[0]["pubkey"]]] if saved else [])
        elif kind == "bookmarks":
            assert [tag[1] for tag in reversed(item["tags"]) if tag[0] == "e"] == evidence["ids"]
        else:
            saved = evidence["revision"] == evidence["previous"]
            assert item["tags"] == ([["word", "湖边"]] if kind == "words" and saved else [])
            assert bool(item["content"]) == saved
            if kind == "words":
                assert "湖边" not in item["content"]
            assert events[0]["pubkey"] not in item["content"]
        signed = [0, item["pubkey"], item["created_at"], item["kind"], item["tags"], item["content"]]
        encoded = json.dumps(signed, ensure_ascii=False, separators=(",", ":")).encode()
        assert hashlib.sha256(encoded).hexdigest() == item["id"]
        snapshots.append((events, item))
    assert all(snapshot == snapshots[0] for snapshot in snapshots)
    return snapshots[0]


def receipts(store, ids, warnings=False):
    # The relay IPC reply is insufficient evidence for independent persistence.
    root = store / "fieldnotes-local-v1"
    snapshots = []
    for path in [root, *(root / f"relay-{n}" for n in range(1, 4))]:
        events = json.loads((path / "events.json").read_text())
        assert len(events) == len({event["id"] for event in events}) == 6
        if warnings:
            assert {event["id"] for event in events if ["content-warning", "NSFW"] in event["tags"]} == set(ids)
        matching = {event["id"]: event["content"] for event in events if event["id"] in ids}
        assert sorted(matching) == sorted(ids) and len(matching) == 3
        snapshots.append(matching)
    assert all(inbox == snapshots[0] for inbox in snapshots)
    return snapshots[0]


def run(project, directory, kind):
    host, web, main, builder = prepare(project, directory)
    for asset in ["webApp.wasm", "media.mjs"]:
        print(asset, hashlib.sha256((web / asset).read_bytes()).hexdigest(), flush=True)
    # An ad-hoc executable can retain browsing data even with a random app id.
    # Set the fixed-size array after generate_context! (Tauri 2.13.1 emits a
    # Vec<u8> instead of [u8;16] for profileIdentifier in tauri.conf.json).
    context = "tauri::generate_context!()"
    profile = list(uuid.uuid4().bytes)
    isolated = ("{ let mut ctx = " + context + "; "
                f"ctx.config_mut().app.windows[0].profile_identifier = Some({profile}); ctx }}")
    name = f"fieldnotes-{kind}-native.mjs"
    shutil.copy2(Path(__file__).with_name("fieldnotes-native.mjs"), web)
    shutil.copy2(Path(__file__).with_name(name), web)
    index = web / "index.html"
    boot = '<script type="module" src="boot.mjs">'
    assert index.read_text().count(boot) == 1
    index.write_text(index.read_text().replace(boot, f'<script type="module" src="{name}"></script>{boot}'))
    assert main.read_text().count(context) == 1
    observer = OBSERVER.replace("0..600", "0..1200")
    main.write_text(main.read_text().replace(builder, builder + observer).replace(context, isolated))
    store = directory / "probe-data"
    env = dict(os.environ, PROBE_STORE=str(store), CARGO_NET_OFFLINE="true")
    cmd = ["cargo", "run", "--quiet", "--locked", "--features", "custom-protocol"]
    for stage in ("sent", "reopened"):
        result = subprocess.run(cmd, cwd=host, env=env, text=True, stdout=subprocess.PIPE, timeout=480)
        print(result.stdout.strip(), flush=True)
        result.check_returncode()
        marker = f"NATIVE:a2-ok-{stage}-"
        assert marker in result.stdout
        evidence = json.loads(result.stdout.partition(marker)[2].splitlines()[0])
        if kind in ("bookmarks", "mute", "words", "follow"):
            posts, item = list_receipts(store, evidence, kind)
            if stage == "sent":
                if kind == "bookmarks":
                    assert len(evidence["ids"]) == 2
                assert evidence["previous"] == item["id"]
                saved, revision = posts, item["id"]
            else:
                if kind == "bookmarks":
                    assert evidence["ids"] == []
                assert evidence["previous"] == revision != item["id"]
                assert saved == posts
            print(stage, kind, "verified all four relay logs", flush=True)
            continue
        if kind == "avatars":
            stored = avatar_receipts(store, evidence)
            report = "4 relay logs agree on 1 signed root author profile and 3 original posts"
        else:
            stored = receipts(store, evidence["ids"], kind == "warnings")
            report = "4 independent relay logs contain the same 3 signed posts"
        if stage == "sent":
            snapshot = stored
        else:
            assert snapshot == stored
        print(stage, kind, report, flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("project", type=Path)
    media = parser.add_mutually_exclusive_group()
    media.add_argument("--video", action="store_true", help="verify the MDN flower clip in Fieldnotes")
    media.add_argument("--avatars", action="store_true", help="verify the signed root author's avatar in Fieldnotes")
    media.add_argument("--links", action="store_true", help="check metadata consent and a real Scout response")
    media.add_argument("--warnings", action="store_true", help="check sensitive posts before and after reveal")
    media.add_argument("--follow", action="store_true", help="follow the root author, restart, then remove")
    media.add_argument("--words", action="store_true", help="check private and public word filters across restart")
    media.add_argument("--mute", action="store_true", help="check private mute list, restart and removal")
    media.add_argument("--bookmarks", action="store_true", help="verify local bookmark replacement and restart")
    options = parser.parse_args()
    project = options.project.resolve()
    kind = next((name for name in ("follow", "words", "mute", "bookmarks", "warnings", "links", "avatars") if getattr(options, name)),
                "videos" if options.video else "images")
    if platform.system() != "Darwin" or int(platform.mac_ver()[0].split(".")[0]) < 14:
        parser.error("A new WKWebsiteDataStore profile requires macOS 14+")
    with tempfile.TemporaryDirectory(prefix=f"native-{kind}-", dir=project.parent) as tmp:
        run(project, Path(tmp), kind)
