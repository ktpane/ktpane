"""KtPane Pages Direct Upload. Build locally and publish the same verified files twice."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
from urllib.request import Request, urlopen

from headers import RULES
from release_audit import audit
from seo import ORIGIN

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
TARGET = ROOT / "target"
SITE = TARGET / "website"
WORK = TARGET / "ktpane-deploy"
PROJECT = "ktpane"
HOST = "ktpane.pages.dev"
PRODUCTION = "main"
PREVIEW = "preview"
WRANGLER = "4.156.0"


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT, text=True).strip()


def revision():
    commit = git("rev-parse", "HEAD")
    dirty = bool(git("status", "--porcelain"))
    print(
        f"Git {git('branch', '--show-current')} {commit[:12]} ({'modified' if dirty else 'clean'})"
    )
    return commit, dirty


def tree_id(root):
    """File names and content, independent of mtimes and Git working tree state."""
    digest = hashlib.sha256()
    for file in sorted(root.rglob("*")):
        if file.is_file():
            digest.update(file.relative_to(root).as_posix().encode() + b"\0")
            digest.update(hashlib.sha256(file.read_bytes()).digest())
    return digest.hexdigest()


def python(script, dist=SITE):
    env = dict(os.environ, KTPANE_SITE_OUTPUT=str(dist))
    env.pop("PYTHONOPTIMIZE", None)
    subprocess.run([sys.executable, "-B", str(script)], cwd=ROOT, env=env, check=True)


def validate(dist):
    python(HERE / "check.py", dist)
    python(ROOT / "tests/website-seo.py", dist)
    if (dist / "_headers").read_text() != RULES:
        raise ValueError("Stale Pages headers")
    info = audit(dist)
    digest = tree_id(dist)
    print(
        f"{info['files']} files, {info['bytes']:,} bytes, {info['examples']} public Kotlin sources"
    )
    print(
        f"Largest: {info['largest']} ({info['largest_bytes']:,} bytes). Site SHA-256: {digest}"
    )
    return digest


def build():
    revision()
    python(HERE / "wasm/build.py")
    # Generate in an empty directory to keep deleted routes and synced copies
    # out of the upload. Restore the previous build if activation fails.
    with TemporaryDirectory(dir=TARGET, prefix="ktpane-site-") as tmp:
        fresh, previous = Path(tmp) / "new", Path(tmp) / "old"
        python(HERE / "build.py", fresh)
        digest = validate(fresh)
        if SITE.is_symlink():
            raise ValueError("Refusing to replace a linked output directory")
        if SITE.exists():
            SITE.rename(previous)
        try:
            fresh.rename(SITE)
        except OSError:
            if previous.exists():
                previous.rename(SITE)
            raise
    print(f"Ready: {SITE}")
    return digest


def wrangler(*args, capture=False, env=None):
    binary = os.getenv("KTPANE_WRANGLER")
    prefix = [binary] if binary else ["npx", "--yes", f"wrangler@{WRANGLER}"]
    settings = dict(
        os.environ, WRANGLER_LOG_PATH=str(WORK / "logs"), WRANGLER_SEND_METRICS="false"
    )
    settings.update(env or {})
    return subprocess.run(
        [*prefix, *args],
        cwd=WORK,
        env=settings,
        text=True,
        check=True,
        stdout=subprocess.PIPE if capture else None,
    ).stdout


def project():
    """Read only the account owning the public zone. Never persist the OAuth token."""
    user = json.loads(wrangler("whoami", "--json", capture=True))
    if not user.get("loggedIn"):
        raise ValueError("Run wrangler login first")
    token = json.loads(wrangler("auth", "token", "--json", capture=True))["token"]

    def fetch(path):
        req = Request(
            "https://api.cloudflare.com/client/v4/" + path,
            headers={"Authorization": "Bearer " + token},
        )
        with urlopen(req, timeout=25) as response:
            data = json.load(response)
        if not data["success"]:
            raise ValueError("Cloudflare could not verify the deployment target")
        return data["result"]

    zones = fetch("zones?name=aporia.top")
    if (
        len(zones) != 1
        or zones[0]["status"] != "active"
        or zones[0]["name"] != "aporia.top"
    ):
        raise ValueError("An active aporia.top zone is required")
    account = zones[0]["account"]["id"]
    if os.environ.get("CLOUDFLARE_ACCOUNT_ID", account) != account:
        raise ValueError("CLOUDFLARE_ACCOUNT_ID does not own aporia.top")
    info = fetch(f"accounts/{account}/pages/projects/{PROJECT}")
    check_target(info)
    print(
        f"Direct Upload: {PROJECT}, production branch {PRODUCTION}, domains {info['domains']}"
    )
    return account, info


def check_target(info):
    if (
        info.get("name") != PROJECT
        or info.get("production_branch") != PRODUCTION
        or info.get("subdomain") != HOST
        or info.get("source")
    ):
        raise ValueError(
            "Unexpected Pages project, production branch, or Git integration"
        )
    if set(info["domains"]) - {HOST, ORIGIN.removeprefix("https://")}:
        raise ValueError("Review the additional production domains before publishing")


def doctor():
    revision()
    if sys.version_info < (3, 11):
        raise ValueError("Python 3.11+ required")
    for tool in ("node", "npx", "git"):
        print(tool, subprocess.check_output([tool, "--version"], text=True).strip())
    if not (ROOT / "examples/ime-lab/kotlin").exists():
        raise ValueError("Missing Kotlin wrapper")
    print("Wrangler", wrangler("--version", capture=True).strip())
    project()


def publish(production):
    from site_verify import verify

    commit, dirty = revision()
    digest = validate(SITE)
    receipt = WORK / "preview.json"
    if production and (
        not receipt.exists() or json.loads(receipt.read_text())["sha256"] != digest
    ):
        raise ValueError("Publish and verify this build with preview first")
    account, info = project()
    branch = PRODUCTION if production else PREVIEW
    environment = "production" if production else "preview"
    # Pass a controlled commit message instead of copying private commit text.
    with TemporaryDirectory(dir=WORK) as tmp:
        events = Path(tmp) / "wrangler.ndjson"
        wrangler(
            "pages",
            "deploy",
            str(SITE),
            "--project-name",
            PROJECT,
            "--branch",
            branch,
            "--commit-hash",
            commit,
            "--commit-message",
            f"KtPane site {digest[:12]}",
            "--commit-dirty=" + str(dirty).lower(),
            env={
                "CLOUDFLARE_ACCOUNT_ID": account,
                "WRANGLER_OUTPUT_FILE_PATH": str(events),
            },
        )
        records = [
            json.loads(line) for line in events.read_text().splitlines() if line.strip()
        ]
    result = next((e for e in records if e.get("type") == "pages-deploy-detailed"), {})
    if (
        result.get("pages_project") != PROJECT
        or result.get("environment") != environment
        or result.get("production_branch") != PRODUCTION
    ):
        raise ValueError(
            "Unexpected deployment response. Inspect history before retrying."
        )
    if tree_id(SITE) != digest:
        raise ValueError(
            "Site changed during upload. Inspect the deployment before continuing."
        )
    verify(result["url"], SITE)
    if not production:
        receipt.write_text(json.dumps({"sha256": digest, "url": result["url"]}) + "\n")
    else:
        verify("https://" + HOST, SITE, browser=False)
        if ORIGIN.removeprefix("https://") in info["domains"]:
            verify(ORIGIN, SITE)
        else:
            print(
                f"Production uploaded. Bind {ORIGIN} in Pages Custom domains, then run verify."
            )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "command",
        choices=[
            "doctor",
            "build",
            "dev",
            "preview",
            "production",
            "history",
            "verify",
        ],
    )
    parser.add_argument("--port", type=int, default=60605, help="Local dev port")
    parser.add_argument("--url", default=ORIGIN, help="Site origin for verify")
    parser.add_argument(
        "--all-pages",
        action="store_true",
        help="Also compare every sitemap page during verify",
    )
    args = parser.parse_args()
    if args.all_pages and args.command != "verify":
        parser.error("--all-pages requires verify")
    if args.command in ("doctor", "preview", "production", "verify"):
        from site_verify import browser_cli

        browser_cli()
    WORK.mkdir(parents=True, exist_ok=True)
    if args.command == "doctor":
        doctor()
    elif args.command == "build":
        build()
    elif args.command == "dev":
        if not (SITE / "index.html").exists():
            build()
        wrangler(
            "pages", "dev", str(SITE), "--ip", "127.0.0.1", "--port", str(args.port)
        )
    elif args.command == "history":
        account, _ = project()
        wrangler(
            "pages",
            "deployment",
            "list",
            "--project-name",
            PROJECT,
            env={"CLOUDFLARE_ACCOUNT_ID": account},
        )
    elif args.command == "verify":
        from site_verify import check_all_pages, verify

        verify(args.url, SITE)
        if args.all_pages:
            check_all_pages(args.url.rstrip("/"), SITE)
    else:
        publish(args.command == "production")


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as exc:
        sys.exit(f"Command failed with status {exc.returncode}: {exc.cmd[0]}")
    except (ValueError, OSError, KeyError) as exc:
        sys.exit(str(exc))
