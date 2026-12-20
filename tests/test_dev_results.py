"""Small offline checks for independent sessions, retries, and nearest-rank P95."""

import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from dev_results import collect, distribution, summarize
from dev_stages import WEB_PARTS, LINK_PARTS


class ResultsTests(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        root = Path(temp.name)
        self.cold, self.hot = root / "first", root / "continuous"
        self.cold.mkdir()
        self.hot.mkdir()
        (self.cold / "plan.json").write_text(
            json.dumps({"cli": "cli", "source": {"hello": "src"}})
        )
        self.trial = self.cold / "001-hello-fast"
        self.trial.mkdir()
        self.first = self.trial / "hello-fast.jsonl"
        self.live = self.hot / "hello-fast.jsonl"

    def save(self, path, count=1, session="A", binary="cli", delay=505):
        identity = dict(
            app="hello",
            mode="fast",
            session=session,
            pid=42,
            source_sha256="src",
            cli_sha256=binary,
            endpoint="stages",
        )
        startup = dict(
            identity, revision=1, kind="startup", edit=0, frame_ms=3000, preheat_ms=1000
        )
        page = {key + "_ms": 1.0 for key in WEB_PARTS}
        page["navigation_to_frame_ms"] = len(WEB_PARTS)
        link = {key + "_ms": 1.0 for key in LINK_PARTS}
        link["link_ms"] = len(LINK_PARTS)
        rows = [startup] + [
            dict(
                identity,
                revision=i + 1,
                edit=i,
                kind="edit",
                backend="fast",
                visibility="visible",
                frame_visibility="visible",
                title=f"Bench/KtPane {i:06d}/visible",
                after_frame_ms=delay,
                assets_ms=100,
                ipc_ms=102,
                frame_ms=115,
                ready_ms=118,
                key_ms=130,
                input_ms=150,
                key_to_echo_ms=20,
                input_trusted=True,
                input_value="7",
                rejected=[],
                link=link,
                link_ms=len(LINK_PARTS),
                compile_ms=10,
                focus_samples=4,
                max_focus_gap_ms=55,
                page=page,
            )
            for i in range(1, count + 1)
        ]
        path.write_text("".join(json.dumps(r) + "\n" for r in rows))

    def test_leaf_and_const_require_independent_results(self):
        self.save(self.live, 31)
        group = summarize(collect(None, self.hot))[0]
        self.assertEqual(group["under_3s"], 30)
        self.assertEqual(group["pattern"], "const")
        with self.assertRaises(ValueError):
            collect(None, self.hot, leaf=True)
        rows = [
            dict(json.loads(line), pattern="leaf")
            for line in self.live.read_text().splitlines()
        ]
        self.live.write_text("\n".join(map(json.dumps, rows)))
        with self.assertRaises(ValueError):
            collect(None, self.hot)
        self.assertEqual(summarize(collect(None, self.hot, leaf=True))[0]["n"], 30)

    def test_no_launch_or_first_save_is_counted_as_warm(self):
        self.save(self.first)
        self.save(self.live, 31, "B")
        first, warm = summarize(collect(self.cold, self.hot))
        self.assertEqual((first["n"], warm["n"], warm["sessions"]), (1, 30, 1))
        self.assertEqual(first["metrics"]["launch_to_echo_ms"]["median"], 3655)
        self.assertEqual(first["metrics"]["preheat_ms"]["median"], 1000)
        self.assertNotIn("startup_frame_ms", warm["metrics"])
        self.assertNotIn("preheat_ms", warm["metrics"])

    def test_missed_foreground_is_not_counted_as_a_valid_first_save(self):
        (self.trial / "failure.json").write_text('{"reason":"focus loss"}')
        [row] = summarize(collect(self.cold, self.hot))
        self.assertEqual((row["attempts"], row["n"]), (1, 0))
        self.assertEqual(row["metrics"], {})

    def test_no_mixed_binaries_duplicate_sessions_or_delayed_starts(self):
        self.save(self.first)
        for session, binary in [("A", "cli"), ("B", "different")]:
            self.save(self.live, 2, session, binary)
            with self.assertRaises(ValueError):
                collect(self.cold, self.hot)
        self.save(self.first, delay=901)
        self.save(self.live, 2, "B")
        with self.assertRaises(ValueError):
            collect(self.cold, self.hot)

    def test_rejects_substituting_a_second_edit_for_first(self):
        self.save(self.first, count=2)
        with self.assertRaises(ValueError):
            collect(self.cold, self.hot)

    def test_nearest_rank_uses_the_29th_of_30(self):
        self.assertEqual(
            distribution(range(30, 0, -1)), dict(n=30, median=15.5, p95=29, maximum=30)
        )


if __name__ == "__main__":
    unittest.main()
