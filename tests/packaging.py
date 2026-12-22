"""Verify the local Cargo source archive and build a standalone host CLI, offline."""

import gzip
import hashlib
import io
import json
import os
from pathlib import Path
import re
import subprocess
import tarfile
import tempfile
import tomllib


ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "target/package-qa"
PACKAGE = tomllib.loads((ROOT / "Cargo.toml").read_text("utf-8"))["package"]
NAME = f"{PACKAGE['name']}-{PACKAGE['version']}"
FONT = "examples/ime-lab/webApp/composeResources/files/"
FONT_LICENSES = ("OFL.txt", "OFL-emoji.txt", "OFL-symbols.txt", "OFL-devanagari.txt")
TAURI = "templates/base/src-tauri/"
CANARY = b"ktpane-packaging-canary-do-not-embed"
EXE = "ktpane.exe" if os.name == "nt" else "ktpane"


def check(ok, message):
    if not ok:
        raise SystemExit(message)


def package(temp):
    # Check the literal allowlist before Cargo has a chance to follow symlinks.
    included = set()
    originals = {}
    for path in PACKAGE["include"]:
        check(re.fullmatch(r"(/[a-zA-Z0-9_.-]+)+", path), f"nonliteral package path: {path}")
        file = ROOT
        for part in path[1:].split("/"):
            file /= part
            check(part not in (".", "..") and not file.is_symlink(), f"unsafe path: {path}")
        check(file.is_file(), f"missing package file: {path}")
        included.add(path[1:])
        # Read every input before packaging, including cloud-backed files.
        # A tar header alone does not prove the corresponding data was read.
        data = file.read_bytes()
        check(len(data) == file.stat().st_size, f"incomplete read: {path}")
        original = "Cargo.toml.orig" if path == "/Cargo.toml" else path[1:]
        originals[original] = hashlib.sha256(data).digest()

    # Required even if someone removes a path from the allowlist by accident.
    required = {
        "LICENSE",
        "NOTICE",
        TAURI + "Cargo.toml.in",
        TAURI + "Cargo.lock",
        TAURI + "tests/acl.rs",
        "templates/base/web-static/boot.mjs",
        "templates/base/web-static/index.html",
        "templates/base/web-static/ktpane.css",
        "runtime/web/compose-ime.mjs",
        "runtime/web/media.mjs",
        "runtime/web/ktpane.mjs",
        "examples/ime-lab/kotlin",
        "examples/ime-lab/kotlin.bat",
        *(FONT + name for name in FONT_LICENSES),
        FONT + "noto-emoji.woff2",
        FONT + "noto-symbols.woff2",
        FONT + "noto-devanagari.woff2",
        FONT + "noto-sc.woff2",
        "kotlin/ktpane-sdk/tests/Bridge.kt",
        "kotlin/ktpane-sdk/tests/bridge.mjs",
    }
    for pattern in (
        "src/*.rs",
        "kotlin/*/src/**/*.kt",
        "kotlin/*/module.yaml",
        "templates/*/webApp/src/*.kt",
        "templates/base/webApp/module.yaml",
        "templates/base/project.yaml",
        TAURI + "src/**/*.rs",
        TAURI + "icons/*.png",
        TAURI + "icons/*.ico",
        TAURI + "build.rs",
        TAURI + "tauri.conf.json",
        TAURI + "capabilities/*.json",
    ):
        required.update(p.relative_to(ROOT).as_posix() for p in ROOT.glob(pattern))
    check(required <= included, f"missing from package.include: {sorted(required - included)}")

    # Verification here uses a release install from the extracted archive.
    subprocess.run(
        [
            "cargo",
            "package",
            "--offline",
            "--locked",
            "--allow-dirty",
            "--no-verify",
            "--target-dir",
            OUT,
        ],
        cwd=ROOT,
        check=True,
    )
    expected = included | {"Cargo.toml.orig"}
    seen = set()
    with tarfile.open(OUT / "package" / f"{NAME}.crate") as crate:
        for member in crate:
            prefix, _, path = member.name.partition("/")
            check(
                member.isfile()
                and prefix == NAME
                and path not in seen
                and path in expected | {".cargo_vcs_info.json"},
                f"unexpected entry: {member.name}",
            )
            seen.add(path)
            dest = temp / NAME / path
            dest.parent.mkdir(parents=True, exist_ok=True)
            data = crate.extractfile(member).read()
            # Cargo generates the normalized manifest and VCS metadata.
            if path in originals:
                check(hashlib.sha256(data).digest() == originals[path], f"changed Cargo input: {path}")
            dest.write_bytes(data)
    check(expected <= seen, f"files omitted by Cargo: {sorted(expected - seen)}")
    print(f"Verified {len(seen)} source files", flush=True)
    return temp / NAME, included


def install(source, temp, host):
    # None of these local-only files may be picked up by build.rs.
    for path in (
        TAURI + "signing.key",
        "runtime/web/local.mjs",
        FONT + "scratch.txt",
        "kotlin/ktpane-sdk/tests/Scratch.kt",
        "templates/showcase/webApp/src/ScratchExamples.kt",
    ):
        (source / path).write_bytes(CANARY)

    cargo_home = Path(os.environ.get("CARGO_HOME", Path.home() / ".cargo")).resolve()
    # Keep these paths stable between runs so Cargo can reuse built dependencies.
    remap = [Path.home(), cargo_home, ROOT]
    flags = "\x1f".join(f"--remap-path-prefix={p}=/build/{i}" for i, p in enumerate(remap))
    env = dict(os.environ, CARGO_ENCODED_RUSTFLAGS=flags, CARGO_PROFILE_RELEASE_STRIP="symbols")
    env.setdefault("CARGO_BUILD_JOBS", "2")
    subprocess.run(
        [
            "cargo",
            "install",
            "--offline",
            "--locked",
            "--path",
            source,
            "--target",
            host,
            "--target-dir",
            OUT / "build",
            "--root",
            temp / "install",
        ],
        check=True,
        cwd=temp,
        env=env,
    )
    cli = temp / "install/bin" / EXE
    binary = cli.read_bytes()
    check(CANARY not in binary, "CLI contains a local-only file")
    for path in remap:
        check(os.fsencode(path) not in binary, "CLI contains an absolute local build path")
    return cli


def verify_templates(cli, source, included, temp):
    prefixes = {
        "templates/base/": "",
        "kotlin/": "",
        "examples/ime-lab/": "",
        "runtime/web/": "web-static/",
    }
    version = subprocess.check_output([cli, "--version"], cwd=temp, text=True).strip()
    check(version == f"ktpane {PACKAGE['version']}", f"unexpected CLI version: {version}")
    for template in ("minimal", "desktop", "editor", "showcase"):
        app = temp / f"check-{template}"
        subprocess.run(
            [cli, "new", app.name, "--template", template, "--id", "dev.example.test"],
            cwd=temp,
            check=True,
            stdout=subprocess.DEVNULL,
        )
        expected = {"ktpane.toml", "ktpane.lock"}
        for document in ("LICENSE", "NOTICE"):
            name = f"licenses/ktpane/{document}"
            expected.add(name)
            check((app / name).read_bytes() == (source / document).read_bytes(), f"incorrect {name}")
        for path in included:
            for prefix, dest in {**prefixes, f"templates/{template}/": ""}.items():
                if not path.startswith(prefix):
                    continue
                name = dest + path.removeprefix(prefix)
                if name in ("gitignore", "gitattributes"):
                    name = "." + name
                if name == "src-tauri/Cargo.toml.in":
                    name = "src-tauri/Cargo.toml"
                expected.add(name)
                data = (source / path).read_bytes()
                for key, value in (
                    ("NAME", app.name),
                    ("TITLE", app.name),
                    ("ID", "dev.example.test"),
                    ("MODULE", "webApp"),
                ):
                    data = data.replace(f"__KTPANE_{key}__".encode(), value.encode())
                actual = (app / name).read_bytes()
                if name == "src-tauri/tauri.conf.json" and template == "showcase":
                    data = data.replace(b"worker-src 'self' blob:", b"worker-src 'self' blob:; media-src 'self' blob:")
                if name == "kotlin.bat":
                    data = b"".join(line + b"\r\n" for line in data.splitlines())
                if name == "src-tauri/capabilities/main.json" and template == "editor":
                    acl = json.loads(data)
                    acl["permissions"] += ["allow-ktpane-open-text", "allow-ktpane-save-text-as"]
                    check(acl == json.loads(actual), "unexpected editor permissions")
                else:
                    check(actual == data, f"incorrect {template} asset: {name}")
        if template == "showcase":
            for source in (app / "webApp/src").glob("*Examples.kt"):
                filename = source.name
                resource = f"webApp/composeResources/files/{filename}.txt"
                expected.add(resource)
                check(
                    (app / resource).read_bytes() == (app / "webApp/src" / filename).read_bytes(),
                    f"showcase resource differs from compiled source: {filename}",
                )
        files = {p.relative_to(app).as_posix() for p in app.rglob("*") if p.is_file()}
        check(files == expected, f"unexpected {template} file list: {files ^ expected}")
        check(os.access(app / "kotlin", os.X_OK), "wrapper must be executable")
        subprocess.run(
            [
                "cargo",
                "metadata",
                "--offline",
                "--locked",
                "--no-deps",
                "--format-version=1",
                "--manifest-path",
                app / "src-tauri/Cargo.toml",
            ],
            check=True,
            cwd=app,
            env=dict(os.environ, CARGO_TARGET_DIR=str(OUT / "metadata")),
            stdout=subprocess.DEVNULL,
        )
        print(f"Verified {template} ({len(files)} files)")


def archive(cli, source, host, temp):
    name = f"{NAME}-{host}.tar.gz"
    with (
        (temp / name).open("wb") as out,
        gzip.GzipFile(filename="", mode="wb", fileobj=out, mtime=0, compresslevel=9) as gz,
        tarfile.open(fileobj=gz, mode="w") as tar,
    ):
        licenses = [source / FONT / filename for filename in FONT_LICENSES]
        for path in (cli, source / "LICENSE", source / "NOTICE", *licenses):
            data = path.read_bytes()
            member = tarfile.TarInfo(path.name)
            member.mode, member.size = (0o755 if path == cli else 0o644), len(data)
            tar.addfile(member, io.BytesIO(data))
    digest = hashlib.sha256((temp / name).read_bytes()).hexdigest()
    dist = OUT / "dist"
    dist.mkdir(exist_ok=True)
    (temp / name).replace(dist / name)
    (dist / f"{name}.sha256").write_text(f"{digest}  {name}\n", encoding="ascii")
    print(f"{digest}  {dist / name}")


def main():
    rust = subprocess.check_output(["rustc", "-vV"], text=True)
    host = next(line[6:] for line in rust.splitlines() if line.startswith("host: "))
    OUT.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=OUT) as tmp:
        temp = Path(tmp)
        source, included = package(temp)
        cli = install(source, temp, host)
        source = source.rename(temp / "moved-source")
        verify_templates(cli, source, included, temp)
        archive(cli, source, host, temp)


if __name__ == "__main__":
    main()
