"""Exercise deployment boundaries locally, without authenticating or uploading."""

from email.message import Message
from io import BytesIO
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch
from urllib.error import HTTPError

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "website"))
import deploy  # noqa: E402
import site_verify  # noqa: E402


class DeploymentTests(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.out = Path(directory.name)
        self.site = self.out / "site"
        self.site.mkdir()
        (self.site / "index.html").write_text("first build")
        self.project = dict(
            name="ktpane",
            domains=["ktpane.pages.dev"],
            subdomain="ktpane.pages.dev",
            production_branch="main",
            source=None,
        )
        self.receipt = self.out / "preview.json"
        self.published = []

    def test_rejects_another_target(self):
        deploy.check_target(self.project)
        for key, value in [
            ("name", "another"),
            ("subdomain", "another.pages.dev"),
            ("source", {"type": "github"}),
            ("production_branch", "preview"),
            ("domains", ["another.aporia.top"]),
        ]:
            with self.subTest(key=key), self.assertRaises(ValueError):
                deploy.check_target({**self.project, key: value})

    def test_origins(self):
        for origin in [
            "https://ktpane.aporia.top",
            "https://ktpane.pages.dev",
            "https://abc123.ktpane.pages.dev",
            "http://127.0.0.1:60605",
        ]:
            site_verify.check_origin(origin)
        for origin in [
            "http://ktpane.aporia.top",
            "https://other.pages.dev",
            "https://ktpane.pages.dev.example.org",
            "https://ktpane.aporia.top@other.tld",
        ]:
            with self.subTest(origin=origin), self.assertRaises(ValueError):
                site_verify.check_origin(origin)

    def test_snapshot_includes_names_and_contents(self):
        item = self.site / "index.html"
        first = deploy.tree_id(self.site)
        item.touch()
        self.assertEqual(first, deploy.tree_id(self.site))
        item.write_text("second build")
        self.assertNotEqual(first, deploy.tree_id(self.site))
        item.write_text("first build")
        item.rename(self.site / "renamed")
        self.assertNotEqual(first, deploy.tree_id(self.site))

    def fake_upload(self, *args, env):
        self.assertEqual(args[:3], ("pages", "deploy", str(self.site)))
        branch = args[args.index("--branch") + 1]
        self.published.append(branch)
        self.assertEqual(env["CLOUDFLARE_ACCOUNT_ID"], "expected")
        event = dict(
            type="pages-deploy-detailed",
            pages_project="ktpane",
            environment="preview" if branch == "preview" else "production",
            production_branch="main",
            url="https://example.ktpane.pages.dev",
        )
        Path(env["WRANGLER_OUTPUT_FILE_PATH"]).write_text(json.dumps(event) + "\n")

    def run_release(self, production, fail_browser=False):
        with (
            patch.object(deploy, "WORK", self.out),
            patch.object(deploy, "SITE", self.site),
            patch.object(deploy, "revision", return_value=("a" * 40, False)),
            patch.object(deploy, "validate", side_effect=deploy.tree_id),
            patch.object(deploy, "project", return_value=("expected", self.project)),
            patch.object(deploy, "wrangler", side_effect=self.fake_upload),
            patch("builtins.print"),
            patch.object(
                site_verify,
                "verify",
                side_effect=ValueError("Browser failed") if fail_browser else None,
            ),
        ):
            deploy.publish(production)

    def test_no_production_without_a_working_preview(self):
        with self.assertRaises(ValueError):
            self.run_release(True)
        self.assertEqual(self.published, [])
        with self.assertRaisesRegex(ValueError, "Browser failed"):
            self.run_release(False, fail_browser=True)
        self.assertFalse(self.receipt.exists())

    def test_production_requires_the_previewed_bytes(self):
        self.run_release(False)
        self.assertTrue(self.receipt.is_file())
        self.run_release(True)
        (self.site / "index.html").write_text("different")
        with self.assertRaises(ValueError):
            self.run_release(True)
        self.assertEqual(self.published, ["preview", "main"])


class SiteVerificationTests(unittest.TestCase):
    def test_all_pages_only_uses_the_requested_host(self):
        origin = "https://preview.ktpane.pages.dev"
        with (
            tempfile.TemporaryDirectory() as directory,
            patch.object(site_verify, "check_asset") as check,
            patch("builtins.print"),
        ):
            dist = Path(directory)

            def write(url):
                (dist / "sitemap.xml").write_text(
                    '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">'
                    f"<url><loc>{url}</loc></url></urlset>"
                )

            write(site_verify.ORIGIN + "/components/share/")
            site_verify.check_all_pages(origin, dist)
            check.assert_called_once_with(origin, "/components/share/", dist)
            for url in ("https://other.example/", site_verify.ORIGIN + "/../"):
                write(url)
                with self.assertRaises(ValueError):
                    site_verify.check_all_pages(origin, dist)
            self.assertEqual(check.call_count, 1)

    robots = (
        b"User-agent: *\nAllow: /\nSitemap: https://ktpane.aporia.top/sitemap.xml\n"
    )
    policy = (
        b"# Content signals\n\n# BEGIN Cloudflare Managed content\n"
        b"User-agent: *\nContent-Signal: search=yes,ai-train=no,use=reference\nAllow: /\n"
        b"\n# Training crawlers\nUser-agent: SampleBot\nUser-agent: OtherBot\nDisallow: /\n"
        b"# END Cloudflare Managed Content\n\n"
    )

    def test_managed_robots_only_on_custom_domain(self):
        public = site_verify.ORIGIN
        pages = "https://ktpane.pages.dev"
        full = self.policy + self.robots
        site_verify.check_bytes(public, "/robots.txt", self.robots, full)
        site_verify.check_bytes(public, "/robots.txt", self.robots, self.robots)
        site_verify.check_bytes(pages, "/robots.txt", self.robots, self.robots)
        for origin, path in [
            (pages, "/robots.txt"),
            (public, "/"),
            (public, "/sitemap.xml"),
        ]:
            with self.subTest(origin=origin, path=path), self.assertRaises(ValueError):
                site_verify.check_bytes(origin, path, self.robots, full)

    def test_reject_changed_robots_and_unexpected_policies(self):
        full = self.policy + self.robots
        for malformed in [
            full[:-1],
            full + self.robots,
            self.policy + self.robots.replace(b"Allow:", b"Disallow:"),
            full.replace(b"# BEGIN", b"# begin-other"),
            full.replace(b"# END", b"# missing-end"),
            self.policy + full,
            b"Disallow: /\n" + full,
            b"Sitemap: https://example.org/\n" + full,
            full.replace(b"Allow: /", b"Allow: /\nSITEMAP: /foreign.xml", 1),
            full.replace(b"Allow: /", b"Disallow: /", 1),
            full.replace(b"search=yes", b"search=no", 1),
            full.replace(b"OtherBot", b"*"),
            self.policy + b"Disallow: /\n" + self.robots,
        ]:
            with self.subTest(body=malformed), self.assertRaises(ValueError):
                site_verify.check_bytes(
                    site_verify.ORIGIN, "/robots.txt", self.robots, malformed
                )

    def headers(self):
        headers = Message()
        headers["Content-Type"] = "text/html; charset=utf-8"
        headers["Cache-Control"] = "public, max-age=0, must-revalidate"
        headers["X-Frame-Options"] = "SAMEORIGIN"
        headers["X-Content-Type-Options"] = "nosniff"
        headers["Referrer-Policy"] = "strict-origin-when-cross-origin"
        headers["X-Robots-Tag"] = "noindex"
        return headers

    def test_security_headers_and_mime(self):
        site_verify.check_headers("/showcase/", self.headers())
        for key in self.headers().keys():
            with self.subTest(key=key), self.assertRaises(ValueError):
                headers = self.headers()
                del headers[key]
                site_verify.check_headers("/showcase/", headers)
        headers = self.headers()
        headers.replace_header("X-Robots-Tag", "index")
        with self.assertRaisesRegex(ValueError, "noindex"):
            site_verify.check_headers("/showcase/", headers)
        headers = self.headers()
        headers.replace_header("Content-Type", "text/plain")
        with self.assertRaisesRegex(ValueError, "MIME"):
            site_verify.check_headers("/showcase/webApp.wasm", headers)

    def test_no_unexpected_browser_ttl_or_duplicate(self):
        for path, mime, age in [
            ("/robots.txt", "text/plain", 0),
            ("/showcase/webApp.wasm", "application/wasm", 0),
            ("/assets/previews/jade-0.webp", "image/webp", 300),
            (site_verify.FONT_PATH + "/noto-sc.woff2", "font/woff2", 300),
            (site_verify.FONT_PATH + "/noto-devanagari.woff2", "font/woff2", 300),
        ]:
            with self.subTest(path=path):
                headers = self.headers()
                headers.replace_header("Content-Type", mime)
                headers.replace_header(
                    "Cache-Control", f"public, must-revalidate, max-age={age}"
                )
                site_verify.check_headers(path, headers)
                headers["Cache-Control"] = "public, must-revalidate, max-age=14400"
                with self.assertRaisesRegex(ValueError, "caching"):
                    site_verify.check_headers(path, headers)
                del headers["Cache-Control"]
                headers["Cache-Control"] = "public, must-revalidate, max-age=14400"
                with self.assertRaisesRegex(ValueError, "caching"):
                    site_verify.check_headers(path, headers)

    def test_permanent_redirect_and_exact_destination(self):
        origin = site_verify.ORIGIN
        for status, target, ok in [
            (301, "/templates/", True),
            (301, origin + "/templates/", True),
            (302, "/templates/", False),
            (308, "/templates/", False),
            (301, "/docs/", False),
            (301, "https://example.org/templates/", False),
        ]:
            headers = Message()
            headers["Location"] = target
            error = HTTPError(
                origin + "/examples/", status, "redirect", headers, BytesIO()
            )
            with (
                self.subTest(status=status, target=target),
                patch.object(site_verify.opener, "open", side_effect=error) as request,
            ):
                if ok:
                    site_verify.check_redirect(origin)
                else:
                    with self.assertRaises(ValueError):
                        site_verify.check_redirect(origin)
                request.assert_called_once()
        with patch.object(site_verify.opener, "open"), self.assertRaises(ValueError):
            site_verify.check_redirect(origin)


if __name__ == "__main__":
    unittest.main()
