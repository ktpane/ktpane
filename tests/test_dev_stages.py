"""Check timing boundaries and the input protocol without launching a GUI."""

import json
from queue import Queue
import time
import unittest

from dev_first import order
from dev_performance import observe
from dev_stages import (
    LINK_PARTS,
    WEB_PARTS,
    link_sample,
    observe_stage,
    page_sample,
    stage_issues,
)


def link(kind="edit", **updates):
    data = {part + "_ms": 1.0 for part in LINK_PARTS}
    data.update(
        kind=kind, seed_ms=125.0 if kind == "warmup" else 0, link_ms=sum(data.values())
    )
    data.update(updates)
    return json.dumps(data)


def page(version=2, marks=None):
    return json.dumps(
        dict(
            version=version,
            marks=marks if marks is not None else list(range(1, len(WEB_PARTS) + 1)),
            wasm={"skiko.wasm": 4, "webApp.wasm": 7},
        )
    )


class StageTests(unittest.TestCase):
    def test_early_preheat_counts_only_confirmed_reuse(self):
        result = {}
        for ms, line in [
            (1100, "Preheating Kotlin compiler during standard build"),
            (1800, "KTPANE_PRECOMPILE 460"),
        ]:
            observe_stage(line, ms, result, {}, 1, "Bench/KtPane 000000")
        self.assertTrue(result["early_attempted"])
        self.assertNotIn("early_reused", result)
        self.assertEqual(result["precompile_ms"], 460)
        observe_stage(
            "Continuing early JVM preheat with validated link arguments",
            2000,
            result,
            {},
            1,
            "Bench/KtPane 000000",
        )
        self.assertTrue(result["early_reused"])
        self.assertEqual(result["early_lead_ms"], 900)

    def test_link_excludes_seed_and_validates_all_parts(self):
        self.assertEqual(link_sample(link("warmup"))["seed_ms"], 125)
        for bad in (
            link(link_ms=17),
            link(other_ms=-1),
            link(link_ms=float("nan")),
            link(decode_ms=True),
            link(seed_ms=-1),
            link(kind="cli"),
        ):
            with self.assertRaises(ValueError):
                link_sample(bad)

    def test_webview_requires_a_complete_monotone_series(self):
        phases = page_sample(page(), 2)
        self.assertEqual(phases["navigation_to_frame_ms"], len(WEB_PARTS))
        self.assertEqual(sum(phases[x + "_ms"] for x in WEB_PARTS), len(WEB_PARTS))
        self.assertEqual(phases["resources_ms"]["webApp.wasm"], 7)
        for bad in (
            page(3),
            page(marks=[]),
            page(marks=[1, 2, 1] + [3] * 6),
            page(marks=[1] * 10),
        ):
            with self.assertRaises(ValueError):
                page_sample(bad, 2)

    def test_compile_overlap_is_not_counted_twice(self):
        data = json.loads(page())
        data["parallel"] = dict(
            start=1.5,
            end=3.5,
            compiled=True,
            fonts={
                "noto-sc.woff2": [[1.1, 1], [5, 0.1]],
                "noto-emoji.woff2": [[3.5, 0.8]],
            },
            transfers={"skiko.wasm": 0},
        )
        sample = page_sample(json.dumps(data), 2)
        self.assertEqual(sample["app_compile_ms"], 2)
        self.assertEqual(sample["app_overlap_ms"], 1.5)
        self.assertEqual(sample["navigation_to_frame_ms"], len(WEB_PARTS))
        self.assertEqual(sample["early_font_count"], 1)
        self.assertEqual(sample["font_requests"], 3)
        self.assertEqual(sample["resources_ms"]["noto-sc.woff2"], 1.1)
        self.assertEqual(sample["skiko_wasm_bytes"], 0)
        for start, end in [(1, 5), (0, 1), (2, 1)]:
            data["parallel"].update(start=start, end=end)
            with self.assertRaises(ValueError):
                page_sample(json.dumps(data), 2)
        data["parallel"]["compiled"] = False
        self.assertNotIn("app_compile_ms", page_sample(json.dumps(data), 2))

    def measure(self, *extra):
        queue = Queue()
        start = time.perf_counter()
        lines = [
            "KTPANE_LINK " + link("warmup"),
            "KTPANE_LINK " + link(),
            "Fast compiler: compile 125 ms, link 7 ms",
            "Frontend 2 ready (fast) after 140 ms",
            "PROBE 45 Bench/KtPane 000001/visible",
            "PAGE 45 KtPane 000001/" + page(),
            "FRAME 45 Frame/KtPane 000001/visible",
            "App ready  revision 2 (fast)",
            *extra,
        ]
        for index, line in enumerate(lines):
            queue.put((start + index * 0.01, line))
        return observe(
            queue, start, 2, "Bench/KtPane 000001", {"pid": 45}, 0, True, True, True
        )

    def test_ready_and_visible_frame_do_not_complete_input(self):
        partial = self.measure()
        self.assertEqual(stage_issues(partial, True), ["missing trusted input echo"])
        result = self.measure(
            "KEY 45 KtPane 000001",
            "INPUT 45 Input/KtPane 000001/7/trusted/visible 9432",
        )
        self.assertFalse(stage_issues(result, True))
        self.assertEqual(result["warmup"]["seed_ms"], 125)
        self.assertEqual(result["link"]["seed_ms"], 0)
        self.assertEqual(result["reload_ms"], 30)
        self.assertEqual(result["outside_navigation_ms"], 21)
        self.assertEqual(result["input_ms"], 90)
        self.assertEqual(result["key_to_echo_ms"], 9.432)
        result["link_ms"] = 15
        self.assertTrue(stage_issues(result, True))

    def test_untrusted_or_wrong_echo_is_not_accepted(self):
        for suffix in ("7/untrusted/visible", "8/trusted/visible", "7/trusted/hidden"):
            result = self.measure(
                "KEY 45 KtPane 000001", f"INPUT 45 Input/KtPane 000001/{suffix} 20"
            )
            self.assertTrue(stage_issues(result, True))
        fail = self.measure("INPUT_FAIL 45 KtPane 000001 inactive")
        self.assertTrue(stage_issues(fail, False))
        self.assertNotIn("input_ms", fail)

    def test_wrong_native_target_and_orphan_results(self):
        for line in (
            "KEY 46 KtPane 000001",
            "KEY 45 KtPane 000002",
            "INPUT 45 Input/KtPane 000001/7/trusted/visible 20",
        ):
            with self.assertRaises(RuntimeError):
                self.measure(line)
        result = {}
        observe_stage(
            "KEY 45 KtPane 000000", 10, result, {"pid": 45}, 2, "Bench/KtPane 000001"
        )
        self.assertNotIn("key_ms", result)

    def test_order_alternates_starting_mode_for_each_template(self):
        self.assertEqual(order(0), order(2))
        for app in ("hello", "notes"):

            def arms(n):
                return [mode for name, mode in order(n) if name == app]

            self.assertEqual(arms(0), ["fast", "default"])
            self.assertEqual(arms(0), arms(1)[::-1])


if __name__ == "__main__":
    unittest.main()
