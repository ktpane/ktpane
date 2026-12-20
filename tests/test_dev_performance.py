"""Exercise the macOS measurement rules without launching a window or compiler.

python3 -B tests/test_dev_performance.py
"""

import io
import json
from pathlib import Path
import queue
import tempfile
import time
import unittest

from dev_performance import (
    LEAF,
    SOURCE,
    TEXT,
    Foreground,
    completed,
    observe,
    read_events,
    save,
    split_label,
)


class ForegroundTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.focus = Foreground(self.root)
        self.start = time.perf_counter()
        for n in (2, 1, 0):
            self.focus.sample(self.start - n * 0.05, 123, True)
        self.index = self.focus.begin(123, 0)

    def measure(self, *lines, foreground=True):
        events = queue.Queue()
        for k, line in enumerate(lines):
            events.put((self.start + k * 0.01, line))
        return observe(
            events,
            self.start,
            3,
            "Bench/KtPane 000002",
            {"pid": 123},
            0,
            True,
            foreground,
        )

    def test_leaf_save_has_a_single_editable_source(self):
        app = self.root / SOURCE
        app.parent.mkdir(parents=True)
        src = f'internal const val benchmarkLabel = "{TEXT}"\n\nfun App() = benchmarkLabel'
        getter = split_label(self.root, src)
        leaf = self.root / LEAF
        self.assertIn("benchmarkLabel get()", getter)
        _, title = save(leaf, getter, 22)
        self.assertIn(title.removeprefix("Bench/"), leaf.read_text())
        self.assertEqual(app.read_text(), "fun App() = benchmarkLabel")

    def test_visible_revision_and_compiler_timings(self):
        row = self.measure(
            "App ready  revision 2 (fast) in 100 ms",
            "FRAME 123 Frame/KtPane 000001/visible",
            "Fast compiler: compile 210 ms, link 975 ms",
            "Frontend 3 ready (fast) after 1400 ms",
            "PROBE 123 Bench/KtPane 000002/visible",
            "App ready  revision 3 (fast) in 1550 ms",
            "FRAME 123 Frame/KtPane 000002/visible",
        )
        self.focus.sample(self.start + 0.1, 123, True)
        self.assertTrue(self.focus.finish(self.index, 123, self.start + 0.06, row))
        self.assertEqual(row["rejected"], [])
        self.assertEqual((row["compile_ms"], row["link_ms"]), (210, 975))
        self.assertEqual(
            (row["ipc_ms"], row["ready_ms"], row["frame_ms"]), (40, 50, 60)
        )

    def test_lost_focus_between_otherwise_visible_probes(self):
        row = self.measure(
            "Frontend 3 ready (fast)",
            "PROBE 123 Bench/KtPane 000002/visible",
            "FRAME 123 Frame/KtPane 000002/visible",
            "App ready  revision 3 (fast)",
        )
        self.focus.sample(self.start + 0.02, 123, False)
        self.focus.sample(self.start + 0.04, 123, True)
        self.assertFalse(self.focus.finish(self.index, 123, self.start + 0.03, row))
        self.assertEqual(row["rejected"], ["lost native focus"])
        with self.assertRaises(TimeoutError):
            self.focus.begin(123, 0)

    def test_delayed_or_hidden_frames_are_not_replaced_with_title_times(self):
        row = self.measure(
            "Frontend 3 ready (fast)",
            "PROBE 123 Bench/KtPane 000002/hidden",
            "FRAME 123 Frame/KtPane 000002/hidden",
        )
        self.focus.sample(self.start + 1, 123, True)
        self.assertFalse(self.focus.finish(self.index, 123, self.start + 0.02, row))
        self.assertNotIn("ready_ms", row)
        self.assertEqual(
            row["rejected"],
            [
                "missing focus samples",
                "Wasm entry not visible",
                "Compose frame not visible",
                "no App ready",
            ],
        )
        # Existing --before-frame mode still accepts just a hidden Wasm signal.
        legacy = self.measure(
            "Frontend 3 ready (fast)",
            "PROBE 123 Bench/KtPane 000002/hidden",
            foreground=False,
        )
        self.assertEqual(legacy["ipc_ms"], 10)
        self.assertNotIn("ready_ms", legacy)

    def test_wrong_window_or_unexpected_revision_is_fatal(self):
        for line in (
            "PROBE 322 Bench/KtPane 000002/visible",
            "FRAME 123 Frame/KtPane 000004/visible",
            "App ready  revision 4 (fast)",
        ):
            with self.assertRaises(RuntimeError):
                self.measure(line)

    def test_log_preserves_native_observations_without_polluting_events(self):
        child = io.StringIO()
        child.stdout = ["FOCUS 123 1\n", "FOCUS 123 0\n", "Frontend 3 ready (fast)\n"]
        events, log = queue.Queue(), io.StringIO()
        read_events(child, events, log, self.focus)
        self.assertEqual(self.focus.samples[-1][1:], (123, False))
        self.assertIn("FOCUS 123 0", log.getvalue())
        self.assertEqual(events.get_nowait()[1], "Frontend 3 ready (fast)")
        self.assertIsNone(events.get_nowait()[1])

    def test_rejected_attempts_survive_resume_without_counting_towards_quota(self):
        path = self.root / "samples.jsonl"
        path.write_text(
            "".join(
                json.dumps(dict(endpoint="foreground", kind=kind, edit=edit)) + "\n"
                for kind, edit in [
                    ("startup", 0),
                    ("edit", 1),
                    ("rejected", 2),
                    ("startup", 2),
                    ("edit", 3),
                ]
            )
        )
        self.assertEqual(completed(path, {"endpoint": "foreground"}), (3, 2))
        with self.assertRaises(ValueError):
            completed(path, {"endpoint": "wasm"})


if __name__ == "__main__":
    unittest.main()
