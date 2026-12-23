"""Read-only acceptance checks against local Wrangler, Pages deployments and the public site."""

from concurrent.futures import ThreadPoolExecutor
import os
from pathlib import Path
import re
import shutil
import subprocess
import time
from urllib.error import HTTPError, URLError
from urllib.request import HTTPRedirectHandler, Request, build_opener
from uuid import uuid4
from xml.etree import ElementTree as ET

from headers import FONT_PATH
from seo import ORIGIN

REPO = Path(__file__).resolve().parents[1]
TARGETS = {
    "/": "text/html",
    "/docs/": "text/html",
    "/components/": "text/html",
    "/components/planet/": "text/html",
    "/components/form-field/": "text/html",
    "/components/share/": "text/html",
    "/templates/": "text/html",
    "/showcase/": "text/html",
    "/robots.txt": "text/plain",
    "/sitemap.xml": "xml",
    "/assets/search.json": "application/json",
    "/assets/previews/jade-0.webp": "image/webp",
    "/assets/social-card.png": "image/png",
    "/assets/logo.svg": "image/svg+xml",
    "/assets/site.js": "javascript",
    "/assets/minis.css": "text/css",
    "/showcase/webApp.wasm": "application/wasm",
    "/showcase/skiko.wasm": "application/wasm",
    "/showcase/boot.mjs": "javascript",
    f"{FONT_PATH}/noto-sc.woff2": "font/woff2",
    f"{FONT_PATH}/noto-emoji.woff2": "font/woff2",
    f"{FONT_PATH}/noto-symbols.woff2": "font/woff2",
    f"{FONT_PATH}/noto-devanagari.woff2": "font/woff2",
    "/showcase/fonts/catalog.json": "application/json",
    "/showcase/fonts/noto-sans-devanagari.woff2": "font/woff2",
}


class NoRedirect(HTTPRedirectHandler):
    # Report redirects at the original URL. Never follow an unexpected target.
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


opener = build_opener(NoRedirect)


def check_origin(url):
    if url != ORIGIN and not re.fullmatch(
        r"https://(?:[a-z0-9-]+\.)?ktpane\.pages\.dev|http://(?:localhost|127\.0\.0\.1):\d+",
        url,
    ):
        raise ValueError(
            "Use a KtPane Pages deployment, the public site or a local Wrangler origin"
        )


def request(url):
    # Identify the verifier explicitly, including redirects and error responses.
    return Request(
        url,
        headers={
            "Accept-Encoding": "identity",
            "Cache-Control": "no-cache",
            "User-Agent": "KtPane-site-verifier/1.0",
        },
    )


def managed_robots(prefix):
    # Cloudflare adds a comment preamble and a delimited policy before our file.
    # Only the initial wildcard group can set generic crawler permissions.
    lines = prefix.lower().splitlines()
    start, end = (
        b"# begin cloudflare managed content",
        b"# end cloudflare managed content",
    )
    if lines.count(start) != 1 or lines.count(end) != 1:
        return False
    first, last = lines.index(start), lines.index(end)
    if first >= last or any(line.strip() for line in lines[last + 1 :]):
        return False
    if any(line.split(b"#", 1)[0].strip() for line in lines[:first]):
        return False
    directives = []
    for line in lines[first + 1 : last]:
        value = line.split(b"#", 1)[0].strip()
        if value:
            directives.append(tuple(part.strip() for part in value.split(b":", 1)))
    if not directives or directives.pop(0) != (b"user-agent", b"*"):
        return False
    if directives and directives[0][0] == b"content-signal":
        signal = directives.pop(0)
        if len(signal) != 2:
            return False
        fields = signal[1].replace(b" ", b"").split(b",")
        if [f for f in fields if f.startswith(b"search=")] != [b"search=yes"]:
            return False
    if not directives or directives.pop(0) != (b"allow", b"/"):
        return False
    # Named groups may restrict multiple bots together. Never accept another
    # wildcard, sitemap, or unlabeled Disallow that applies to every crawler.
    named = False
    for directive in directives:
        if len(directive) != 2:
            return False
        key, value = directive
        if key == b"user-agent" and re.fullmatch(rb"[a-z0-9._-]+", value):
            named = True
        elif named and (key, value) == (b"disallow", b"/"):
            named = False
        else:
            return False
    return not named


def check_bytes(origin, route, expected, content):
    if content == expected:
        return
    if origin == ORIGIN and route == "/robots.txt" and content.endswith(expected):
        prefix = content[: -len(expected)]
        if prefix.endswith(b"\n") and managed_robots(prefix):
            return
    raise ValueError(f"Unexpected response bytes for {route}")


def check_headers(route, headers):
    def values(name):
        return [
            token.strip().lower()
            for line in headers.get_all(name, [])
            for token in line.split(",")
        ]

    for key, value in (
        ("X-Content-Type-Options", "nosniff"),
        ("X-Frame-Options", "sameorigin"),
        ("Referrer-Policy", "strict-origin-when-cross-origin"),
    ):
        if values(key) != [value]:
            raise ValueError(f"Unexpected {key} for {route}: {values(key)}")
    if route.startswith("/showcase/") and "noindex" not in values("X-Robots-Tag"):
        raise ValueError(f"Missing X-Robots-Tag noindex for {route}")
    expected = "text/html" if route.endswith("/") else TARGETS[route]
    media = headers.get_content_type()
    if "Content-Type" not in headers or not (
        media == expected
        or (
            expected in ("xml", "javascript")
            and media in ("text/" + expected, "application/" + expected)
        )
    ):
        raise ValueError(f"Invalid MIME type for {route}: {media}")
    ttl = (
        "300"
        if route.startswith("/assets/previews/") or route.endswith(".woff2")
        else "0"
    )
    cache = values("Cache-Control")
    ages = [part for part in cache if part.startswith("max-age")]
    if ages != [f"max-age={ttl}"] or "must-revalidate" not in cache:
        raise ValueError(f"Unexpected caching for {route}: {cache}")


def check_asset(origin, route, dist):
    req = request(origin + route)
    with opener.open(req, timeout=40) as response:
        if response.status != 200 or response.url != req.full_url:
            raise ValueError(f"Unexpected redirect or status on {route}")
        check_headers(route, response.headers)
        local = dist / route.lstrip("/")
        if route.endswith("/"):
            local /= "index.html"
        check_bytes(origin, route, local.read_bytes(), response.read())


def check_redirect(origin):
    try:
        with opener.open(request(origin + "/examples/"), timeout=20):
            raise ValueError("Expected 301 from /examples/")
    except HTTPError as exc:
        with exc:
            locations = exc.headers.get_all("Location", [])
            if exc.code != 301 or locations not in (
                ["/templates/"],
                [origin + "/templates/"],
            ):
                raise ValueError(
                    f"Broken /examples/ redirect: {exc.code} {locations}"
                ) from exc


def http_checks(origin, dist):
    with ThreadPoolExecutor(max_workers=4) as pool:
        for job in [pool.submit(check_asset, origin, route, dist) for route in TARGETS]:
            job.result()
    check_redirect(origin)
    try:
        with opener.open(request(origin + "/ktpane-missing-route/"), timeout=20):
            raise ValueError("Unknown routes must return 404")
    except HTTPError as exc:
        with exc:
            if exc.code != 404:
                raise
            check_bytes(
                origin, "/404.html", (dist / "404.html").read_bytes(), exc.read()
            )
    print(
        f"Verified {origin} with {len(TARGETS)} files, MIME types, security and cache headers, 301 and 404"
    )


def check_all_pages(origin, dist):
    """Compare published HTML with the local release, including any CDN rewrites."""
    check_origin(origin)
    urls = ET.parse(dist / "sitemap.xml").findall(
        ".//{http://www.sitemaps.org/schemas/sitemap/0.9}loc"
    )
    routes = []
    for loc in urls:
        url = loc.text or ""
        if not url.startswith(ORIGIN) or not re.fullmatch(
            r"/(?:[a-z0-9-]+/)*", url[len(ORIGIN) :]
        ):
            raise ValueError(f"Unexpected sitemap URL: {url}")
        routes.append(url[len(ORIGIN) :])
    if not routes or len(routes) != len(set(routes)):
        raise ValueError("Empty sitemap or duplicate pages")

    def check_page(route):
        for attempt in range(3):
            try:
                check_asset(origin, route, dist)
                return
            except (URLError, TimeoutError, ValueError) as exc:
                if attempt == 2:
                    raise ValueError(f"{route}: {exc}") from exc
                time.sleep(2**attempt)

    with ThreadPoolExecutor(max_workers=4) as pool:
        for _ in pool.map(check_page, routes):
            pass
    print(f"Verified all {len(routes)} sitemap pages at {origin}")


def browser_cli():
    cli = shutil.which(os.getenv("PLAYWRIGHT_CLI") or "playwright-cli")
    if not cli:
        raise ValueError(
            "Install playwright-cli or set PLAYWRIGHT_CLI to its executable"
        )
    return str(Path(cli).absolute())


def browser_checks(origin):
    cli = browser_cli()
    session = "kt-" + uuid4().hex[:10]
    folder = REPO / "target/ktpane-deploy"
    folder.mkdir(parents=True, exist_ok=True)

    def run(*args, check=True):
        return subprocess.run(
            [cli, "--session=" + session, *args],
            cwd=folder,
            timeout=220,
            check=check,
            text=True,
            capture_output=True,
        )

    try:
        run("open", origin + "/")
        result = run(
            "run-code",
            "--filename",
            str(REPO / "tests/website-published.mjs"),
            check=False,
        )
        if (
            result.returncode
            or "### Error" in result.stdout
            or "### Result" not in result.stdout
        ):
            raise ValueError(
                "Browser check failed. " + (result.stdout or result.stderr)[:1150]
            )
        print(result.stdout.split("### Ran Playwright code")[0].strip())
    finally:
        run("close", check=False)


def verify(url, dist, browser=True):
    origin = url.rstrip("/")
    check_origin(origin)
    # An edge may briefly serve the preceding build while the new upload propagates.
    for delay in (2, 4, 8, 16, 0):
        try:
            http_checks(origin, dist)
            break
        except (URLError, TimeoutError, ValueError) as exc:
            if not delay:
                raise
            print(f"{exc} — rechecking in {delay}s")
            time.sleep(delay)
    if browser:
        browser_checks(origin)
