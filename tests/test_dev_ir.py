"""Validate the IR workload without compiling Kotlin."""

from collections import Counter
from pathlib import Path
from queue import Queue
import shutil
import tempfile
import unittest

from dev_ir import APPS, CASES, check_rebuild, observe, order, prepare, save, summarize


class IrTests(unittest.TestCase):
    def test_balanced_order(self):
        size = len(CASES)
        schedule = list(order(size))
        self.assertEqual(schedule[:size], [(0, case) for case in CASES])
        for i in range(size):
            self.assertEqual(
                Counter(case for _, case in schedule[size + i :: size]), Counter(CASES)
            )

    def test_each_edit_replaces_one_digit_in_one_file(self):
        templates = Path(__file__).resolve().parents[1] / "templates"
        for app, (template, original) in APPS.items():
            with self.subTest(app=app), tempfile.TemporaryDirectory() as tmp:
                src = Path(tmp)
                shutil.copy(templates / template / "webApp/src/App.kt", src)
                shutil.copy(templates / "base/webApp/src/Main.kt", src)
                prepare(src, original)
                for file in ("Main.kt", "App.kt"):
                    self.assertIn(
                        "irConst + irVal + irFunction()", (src / file).read_text()
                    )

                def snapshot():
                    return {p.name: p.read_text() for p in src.glob("*.kt")}

                for cycle, case in order(10):
                    old = snapshot()
                    before, after = save(src, case, cycle)
                    new = snapshot()
                    changed = [k for k in old if old[k] != new[k]]
                    self.assertEqual(
                        changed, ["Leaf.kt" if case == "leaf" else "App.kt"]
                    )
                    self.assertEqual(len(before), len(after))
                    self.assertEqual(before[:-1], after[:-1])
                    self.assertEqual(
                        old[changed[0]].replace(before, after), new[changed[0]]
                    )

    def test_rebuilt_count_matches_diagnostics(self):
        ir = dict(
            files=[dict(file="Leaf.kt")], total=10, rebuilt=1, functions=1, globals=0
        )
        check_rebuild(ir, "leaf")
        for updates in (dict(files=[]), dict(rebuilt=2), dict(functions=0)):
            with self.assertRaises(ValueError):
                check_rebuild(ir | updates, "leaf")
        with self.assertRaises(ValueError):
            check_rebuild(ir, "local")

    def test_no_silent_fallback(self):
        events = Queue()
        events.put("Fast compiler fallback to standard build")
        with self.assertRaises(RuntimeError):
            observe(events, 2)
        events.put("Frontend 2 ready (fast)")
        with self.assertRaises(ValueError):
            observe(events, 2)

    def test_ratios_pair_with_same_cycle_and_exclude_setup(self):
        rows = []
        for cycle, case in order(3):
            name = "Leaf.kt" if case == "leaf" else "App.kt"
            ms = (
                [1000, 10, 20, 100][cycle]
                if case == "const"
                else [1000, 2, 8, 30][cycle]
            )
            rows.append(
                dict(
                    cycle=cycle,
                    case=case,
                    ir=dict(
                        files=[dict(file=name)],
                        total=10,
                        rebuilt=1,
                        functions=1,
                        globals=0,
                    ),
                    compile_ms=2,
                    timing=dict(link_ms=ms, ic_ms=dict(dirty_ir=1, lowering=1)),
                )
            )
        result = summarize(rows, 3)
        self.assertEqual(result["leaf"]["paired_link_ratio"], 0.3)
        self.assertEqual(result["leaf"]["faster_than_const"], 3)
        self.assertEqual(result["leaf"]["link_ms"], 8)
        with self.assertRaises(ValueError):
            summarize(rows[:-1], 3)
