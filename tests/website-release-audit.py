"""Local publication checks. Run with python3 -B tests/website-release-audit.py."""

from pathlib import Path
import hashlib
import json
import sys
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "website"))
import release_audit as release  # noqa: E402


class ReleaseAuditTests(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name) / "site"
        self.write("index.html", b"<h1>KtPane</h1>")
        self.write("assets/search.json", b'[{"url":"/components/button/"}]')
        self.write("components/button/index.html", b"<p>PaneButton</p>")

    def write(self, name, data=b"demo"):
        path = self.root / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)
        return path

    def test_showcase_media_must_match_reviewed_samples(self):
        for name in ("0.jpg", "1.jpg", "2.jpg", "clock.mp4"):
            source = release.REPO / "templates/showcase/web-static/media" / name
            path = self.write("showcase/media/" + name, source.read_bytes())
            release.audit(self.root)
            path.write_bytes(b"different local media")
            with self.assertRaisesRegex(ValueError, "Unrecognized media"):
                release.audit(self.root)
            path.unlink()
        self.write("showcase/media/private.jpg")
        with self.assertRaisesRegex(ValueError, "Unexpected file"):
            release.audit(self.root)

    def test_public_files(self):
        self.write("_headers", b"/*\n  X-Content-Type-Options: nosniff\n")
        self.write("_redirects", b"/examples/ /templates/ 301\n")
        self.write("robots.txt", b"User-agent: *\nAllow: /\n")
        self.write("sitemap.xml", b"<urlset/>")
        self.write("assets/social-card.png", b"\x89PNG\r\n\x1a\n")
        self.write("assets/logo.svg", b"<svg/>")
        self.write("showcase/index.html")
        self.write(release.RESOURCES + "noto-devanagari.woff2")
        self.assertIn(release.RESOURCES + "OFL-devanagari.txt", release.LICENSES)
        for name in release.LICENSES:
            self.write(name)
        examples = release.public_examples()
        self.assertEqual(len(examples), 23)
        self.assertIn(release.RESOURCES + "WorkbenchExamples.kt.txt", examples)
        for name, src in examples.items():
            self.write(name, src.read_bytes())
        font_files = release.font_pack_files()
        self.assertEqual(len(font_files), 313)
        for name, src in font_files.items():
            self.write(name, src.read_bytes())
        result = release.audit(self.root)
        self.assertEqual(result["examples"], len(examples))
        sizes = [f.stat().st_size for f in self.root.rglob("*") if f.is_file()]
        self.assertEqual(result["files"], len(sizes))
        self.assertEqual(result["bytes"], sum(sizes))
        self.assertEqual(result["largest_bytes"], max(sizes))
        self.assertEqual((self.root / result["largest"]).stat().st_size, max(sizes))
        for name in (
            "showcase/vendors/@js-joda/core/LICENSE",
            release.RESOURCES + "OFL-devanagari.txt",
            release.FONT_CATALOG,
            "showcase/fonts/licenses/cjk-sc-OFL.txt",
            "showcase/fonts/cjk-sc.woff2",
        ):
            with self.subTest(name=name):
                saved = (self.root / name).read_bytes()
                (self.root / name).unlink()
                with self.assertRaisesRegex(ValueError, "Missing license"):
                    release.audit(self.root)
                self.write(name, saved)

    def test_font_packs_reject_unlisted_or_tampered_uploads(self):
        for name in (
            "showcase/fonts/noto-sans-unlisted.woff2",
            "showcase/fonts/licenses/unlisted-OFL.txt",
            "showcase/fonts/notes.txt",
        ):
            with self.subTest(name=name):
                path = self.write(name)
                with self.assertRaisesRegex(ValueError, "Unexpected file"):
                    release.audit(self.root)
                path.unlink()

        path = self.write("showcase/fonts/cjk-sc.woff2", b"not the reviewed woff2 bytes")
        with self.assertRaisesRegex(ValueError, "Font pack differs"):
            release.audit(self.root)
        path.unlink()

    def test_font_pack_source_validation(self):
        data = b"\x00\x01\x00\x00sample-font-bytes"
        lic = b"SIL OPEN FONT LICENSE Version 1.1\n"
        with TemporaryDirectory() as tmp:
            fake_repo = Path(tmp)
            font_dir = fake_repo / "templates/base/web-static/fonts"
            (font_dir / "licenses").mkdir(parents=True)
            (font_dir / "sample.woff2").write_bytes(data)
            (font_dir / "licenses/alpha-OFL.txt").write_bytes(lic)
            catalog = {
                "version": 1,
                "baseUrl": "fonts/",
                "packs": [{
                    "id": "alpha", "file": "sample.woff2", "bytes": len(data),
                    "sha256": hashlib.sha256(data).hexdigest(),
                    "family": "KtPane Sans Alpha", "role": "script",
                    "scripts": ["Test"], "ranges": [],
                }],
            }
            (font_dir / "catalog.json").write_text(json.dumps(catalog), encoding="utf-8")
            with patch.object(release, "REPO", fake_repo):
                files = release.font_pack_files()
                self.assertEqual(len(files), 3)
                self.assertIn("showcase/fonts/licenses/alpha-OFL.txt", files)

                (font_dir / "sample.woff2").write_bytes(data + b"x")
                with self.assertRaisesRegex(ValueError, "SHA-256"):
                    release.font_pack_files()
                (font_dir / "sample.woff2").write_bytes(data)

                (font_dir / "unlisted.txt").write_text("private note", encoding="utf-8")
                with self.assertRaisesRegex(ValueError, "Unlisted file"):
                    release.font_pack_files()
                (font_dir / "unlisted.txt").unlink()

                (font_dir / "licenses/alpha-OFL.txt").write_bytes(b"All rights reserved")
                with self.assertRaisesRegex(ValueError, "OFL license"):
                    release.font_pack_files()

    def test_rejects_unknown_sheet_numbers(self):
        self.write("assets/previews/jade-99999.webp")
        with self.assertRaisesRegex(ValueError, "Stale catalog"):
            release.audit(self.root)

    def test_documentation_and_skiko_virtual_paths(self):
        self.write("index.html", b"<code>let token = main.listen(); // localhost URL</code>")
        self.write("showcase/skiko.mjs", b'const HOME = "/home/web_user"; f.startsWith("file://")')
        release.audit(self.root)

    def test_rejects_unpublished_files_and_stale_routes(self):
        for name in (
            ".env", "assets/config.json", "assets/site.js.map", "assets/site 2.js",
            "extra.html", "components/button-copy/index.html", "showcase/skiko 2.wasm",
            "showcase/notes.kt", "showcase/local.key", "src/main.rs", "source.zip",
            "assets/experiments.js.bak", "debug.log", "Cargo.toml", "wrangler.toml",
            "_worker.js", "_routes.json", release.RESOURCES + "ScratchExamples.kt.txt",
        ):
            with self.subTest(name=name):
                path = self.write(name)
                with self.assertRaisesRegex(ValueError, "Unexpected file"):
                    release.audit(self.root)
                path.unlink()

    def test_no_functions_workers_or_hidden_directories(self):
        for name in ("functions", "_worker.js", ".git", "node_modules"):
            with self.subTest(name=name):
                path = self.root / name
                path.mkdir()
                with self.assertRaisesRegex(ValueError, "Unexpected directory"):
                    release.audit(self.root)
                path.rmdir()

    def test_rejects_changed_example_even_under_an_approved_name(self):
        self.write(next(iter(release.public_examples())), b"private fun hidden() {}")
        with self.assertRaisesRegex(ValueError, "differs from its Kotlin source"):
            release.audit(self.root)

    def test_credential_checks_never_copy_the_value_to_an_error(self):
        value = b"ctest-example-0123456789abcdefghijkl"
        for prefix in (
            b"-----BEGIN OPENSSH PRIVATE KEY-----\n", b"github_pat_", b"ghp_",
            b"CLOUDFLARE_API_TOKEN=", b'{"apiKey":"', b"Authorization: Bearer ",
        ):
            with self.subTest(prefix=prefix):
                self.write("assets/site.js", prefix + value)
                with self.assertRaises(ValueError) as error:
                    release.audit(self.root)
                self.assertNotIn(value.decode(), str(error.exception))

    def test_local_paths_in_text_or_compiled_modules(self):
        for path in (
            b"/Users/example/project", b"/home/example/project", b"/tmp/work",
            rb"C:\Users\example\work", b"file:///private/local", b"http://127.0.0.1:60605",
            b"https://localhost/", b"http://[::1]/",
        ):
            with self.subTest(path=path):
                self.write("showcase/webApp.wasm", b"\0asm\x01\0\0\0" + path)
                with self.assertRaisesRegex(ValueError, "Local path"):
                    release.audit(self.root)

    def test_links_are_not_followed(self):
        outside = self.root.parent / "outside"
        outside.mkdir()
        target = outside / "private"
        target.write_text("private")
        for link, dest in ((self.root / "robots.txt", target), (self.root / "docs", outside),
                           (self.root / "missing", outside / "absent"), (outside / "link", self.root)):
            with self.subTest(link=link.name):
                try:
                    link.symlink_to(dest, target_is_directory=dest.is_dir())
                except OSError as exc:
                    self.skipTest(f"Cannot create test symlinks: {exc}")
                with self.assertRaises(ValueError):
                    release.audit(link if dest == self.root else self.root)
                link.unlink()

    def test_limits_are_inclusive(self):
        self.assertEqual(release.MAX_FILES, 20_000)
        self.assertEqual(release.MAX_FILE_BYTES, 25 * 1024 * 1024)
        with patch.object(release, "MAX_FILES", 3), patch.object(release, "MAX_FILE_BYTES", 128):
            self.write("index.html", b"x" * 128)
            release.audit(self.root)
            self.write("index.html", b"x" * 129)
            with self.assertRaisesRegex(ValueError, "file size"):
                release.audit(self.root)
            self.write("index.html")
            self.write("robots.txt")
            with self.assertRaisesRegex(ValueError, "file count"):
                release.audit(self.root)


if __name__ == "__main__":
    unittest.main()
