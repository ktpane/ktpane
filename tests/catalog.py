"""Offline regression checks for Showcase source, dispatch and overloaded API docs.

Run from the repository root with python3 -B tests/catalog.py.
"""

from hashlib import sha256
import json
import re
from pathlib import Path
import shutil
import sys
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "website"))
import build  # noqa: E402
import catalog_images  # noqa: E402
import catalog_index  # noqa: E402
from check import Page  # noqa: E402
from wasm import catalog  # noqa: E402


class CatalogTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.items = catalog.read(build.SRC)
        build.CAT.update(cls.items)

    def test_all_overloads(self):
        # Independent second signature parameter lists, in Kotlin declaration order.
        expected = {
            "PaneTextField": "value onValueChange modifier placeholder enabled label",
            "PaneDialog": "title onDismissRequest actions content",
            "PaneDrawer": "title open onDismissRequest end width returnFocus closeLabel content",
            "PaneMultiSelect": "options selected modifier label searchPlaceholder emptyText enabled onSelectionChange",
            "PaneNavRail": "items selected modifier symbols showLabels onSelect",
            "PaneCarousel": "count current onSelect options modifier loop previousLabel nextLabel content",
            "PaneChip": "label selected modifier enabled onSelectedChange",
            "PaneStat": "label modifier detail icon badge value",
            "PaneSteps": "steps current modifier vertical english onSelect",
            "PaneMessage": "messageId modifier outgoing actions content",
            "PaneTrace": "steps key expanded onExpandedChange modifier header detail",
            "PaneMessageScroller": "items key modifier state reading latestLabel emptyText content",
            "PaneCommandDock": "label query results modifier onSelect",
        }
        self.assertEqual({n for n in self.items if len(build.overloads(n)) > 1}, set(expected))
        for name in self.items:
            with self.subTest(name=name):
                tables = build.api_tables(name)
                self.assertEqual(tables.count("<table>"), 2 if name in expected else 1)
                if name in expected:
                    keys = re.findall(r"<tr><td><code>(\w+)</code>", tables.split("<table>")[-1])
                    self.assertEqual(keys, expected[name].split())

    def test_default_and_documented_ids(self):
        self.assertEqual(len(self.items), 162)
        self.assertEqual(sum(len(c["samples"]) for c in self.items.values()), 674)
        for name, entry in self.items.items():
            self.assertIn(f"fun {name}Example(", entry["samples"][""])
            self.assertEqual(entry["usage"], entry["samples"]["usage"])
            self.assertEqual(entry["examples"][0]["code"], entry["samples"]["0"])
        for sample in ["-1", "00", "unknown", "999"]:
            with self.assertRaises(ValueError):
                build.live("PaneButton", sample, 200)

    def test_workbench_examples_are_copyable(self):
        expected = {
            "PaneMessageScroller": ("PaneReadingState()", "PaneMessage(messageId"),
            "PaneTrace": ("onExpandedChange", "key ="),
            "PanePrompt": ("PaneComposer(", "PaneSuggestionSource(", "PaneReferences()"),
            "PaneAspectRatio": ("PaneAsyncImage(", "placeholder ="),
        }
        dispatch = catalog.dispatch(self.items)
        with TemporaryDirectory() as tmp:
            path = Path(tmp) / "example.html"
            for name, tokens in expected.items():
                with self.subTest(name=name):
                    path.write_text(build.live(name, "2", 300))
                    copied = Page(path).snippets[name, "2"]
                    self.assertEqual(copied, catalog.SAMPLE_IMPORTS + "\n\n" + self.items[name]["samples"]["2"])
                    self.assertIn(self.items[name]["digests"]["2"], dispatch)
                    for token in tokens:
                        self.assertIn(token, copied)

    def test_changed_source_and_helpers(self):
        with TemporaryDirectory() as tmp:
            src = Path(tmp) / "src"
            shutil.copytree(build.SRC, src)
            display = src / "DisplayExamples.kt"
            text = display.read_text().replace("CoastalCover", "SeaView").replace("海岸漫步", "海岸通勤")
            display.write_text(text, newline="\r\n")
            updated = catalog.read(src)
            name = "PaneCarousel"
            example = updated[name]["samples"][""]
            self.assertIn("海岸通勤", example)
            self.assertIn("private fun SeaView(", example)
            self.assertNotIn("SeaView", updated["PaneAvatar"]["samples"][""])
            self.assertNotEqual(updated[name]["digests"][""], self.items[name]["digests"][""])
            self.assertIn(updated[name]["digests"][""], catalog.dispatch(updated))
            self.assertIn("海岸通勤", build.codebox(example))

    def test_missing_renamed_or_duplicate_examples(self):
        for change in ("delete", "rename", "duplicate", "miswire"):
            with self.subTest(change=change), TemporaryDirectory() as tmp:
                src = Path(tmp) / "src"
                shutil.copytree(build.SRC, src)
                file = src / "BasicExamples.kt"
                text = file.read_text()
                if change == "delete":
                    file.unlink()
                elif change == "rename":
                    file.write_text(text.replace("PaneButtonExample", "NewButtonExample"))
                elif change == "duplicate":
                    file.write_text(text + text)
                else:
                    app = src / "App.kt"
                    app.write_text(
                        app.read_text().replace("PaneButtonExample(it)", "PaneTextExample(it)")
                    )
                with self.assertRaises(ValueError):
                    catalog.read(src)

    def test_stale_wasm_cannot_ship_new_source(self):
        # The binding here only tests an association. Execution is covered by
        # the real browser checks in catalog-preview.mjs.
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            dest = root / "showcase"
            dest.mkdir()
            wasm = dest / "webApp.wasm"
            wasm.write_bytes(b"first build")
            source = catalog.source_id(catalog.project_files(self.items))
            (dest / "index.html").write_text(catalog.proof(source, dest))
            catalog.verify(root, self.items)
            recipes = catalog.recipes()
            recipes["Dashboard"] += "\n// recipe-only edit"
            with patch.object(catalog, "recipes", return_value=recipes), self.assertRaises(ValueError):
                catalog.verify(root, self.items)
            files = catalog.project_files(self.items)
            files["ktpane-ui/module.yaml"] += b"\n"
            with patch.object(catalog, "project_files", return_value=files), self.assertRaises(ValueError):
                catalog.verify(root, self.items)
            with patch.object(catalog, "VERSION", "stale"), self.assertRaises(ValueError):
                catalog.verify(root, self.items)
            wasm.write_bytes(b"stale build")
            with self.assertRaises(ValueError):
                catalog.verify(root, self.items)
            (dest / "index.html").write_text(catalog.proof(source + "change", dest))
            with self.assertRaises(ValueError):
                catalog.verify(root, self.items)


    def test_recipe_dispatch_and_source_panel(self):
        recipes = catalog.recipes()
        self.assertEqual(len(recipes), 9)
        dispatch = catalog.recipe_dispatch(recipes)
        with TemporaryDirectory() as tmp:
            path = Path(tmp) / "preview.html"
            for name, code in recipes.items():
                digest = sha256(code.encode()).hexdigest()
                self.assertIn(f'PreviewIdentity("{name}", "", "{digest}")', dispatch)
                html = build.live(name, "", 250, recipe=True)
                path.write_text(html)
                self.assertEqual(Page(path).snippets[name, ""], code)
                for old in (digest, catalog.VERSION, "package dev.ktpane.app"):
                    path.write_text(html.replace(old, "stale"))
                    with self.assertRaises(AssertionError):
                        Page(path)
            with self.assertRaises(ValueError):
                build.live("Dashboard", "1", 250, recipe=True)

    def test_local_index_and_stale_artifact(self):
        items = {name: dict(item, url=f"/components/{name}/") for name, item in self.items.items()}
        with TemporaryDirectory() as tmp:
            path = Path(tmp) / "catalog-index.json"
            with patch.object(Path, "read_bytes", return_value=b"test bundle"):
                index = catalog_index.index(Path(tmp), items, build.ORDER, "compiled-source")
            catalog_index.write(path, index)
            catalog_index.verify(path, index)
            self.assertEqual(len(index["blocks"]), 6)
            self.assertEqual(index["blocks"]["dashboard"]["recipe"], "Dashboard")
            self.assertEqual(index["recipes"]["Dashboard"]["additionalPermissions"], [])
            self.assertIn("../ktpane-sdk", index["webApp"]["dependencies"])
            self.assertIn("allow-ktpane-open-text", index["templates"]["editor"]["mainWindowPermissions"])
            self.assertNotIn("allow-ktpane-open-text", index["templates"]["minimal"]["mainWindowPermissions"])
            command = index["components"]["PaneCommand"]
            self.assertIn("ktpane-sdk", command["samples"][""]["dependencies"])
            self.assertEqual(command["samples"][""]["additionalPermissions"], [])
            self.assertIn("#/PaneCommand/examples/1/code", command["samples"]["1"]["source"])
            self.assertIn("import dev.ktpane.ui.*", command["samples"]["1"]["imports"])
            self.assertIn(command["thumbnail"]["sheets"]["jade"], index["artifactsSha256"])
            index["artifactsSha256"]["showcase/webApp.wasm"] = "changed"
            with self.assertRaises(ValueError):
                catalog_index.verify(path, index)

    def test_stale_or_unverified_thumbnails(self):
        with TemporaryDirectory() as tmp:
            proof = Path(tmp) / "manifest.json"
            manifest = catalog_images.thumbnail_manifest("original")
            proof.write_text(json.dumps(manifest))
            with patch.object(catalog_images, "PROOF", proof):
                catalog_images.verify_thumbnails("original")
                with self.assertRaises(ValueError):
                    catalog_images.verify_thumbnails("changed")
                manifest["images"]["jade-0"] = "changed"
                proof.write_text(json.dumps(manifest))
                with self.assertRaises(ValueError):
                    catalog_images.verify_thumbnails("original")
                report = Path(tmp) / "result.json"
                report.write_text(json.dumps(dict(manifest, verify=True, results=[], images={})))
                with patch.object(catalog, "verify", return_value="original"), self.assertRaises(ValueError):
                    catalog_images.record([report])
                self.assertEqual(json.loads(proof.read_text()), manifest)


if __name__ == "__main__":
    unittest.main()
