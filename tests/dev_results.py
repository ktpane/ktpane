"""Audit --stages JSONL and summarize independent first saves and warm edits.

python3 -B tests/dev_results.py --first runs/first --continuous runs/hot --out results
Only revision 2 of dev_first.py is a first save. The separate long-running
sessions contribute revisions 3 onwards. Preserve all attempted edits in CSV.
"""

import argparse
import csv
import json
import math
from pathlib import Path
from statistics import median

from dev_stages import LINK_PARTS, WEB_PARTS, stage_issues


def distribution(values):
    values = sorted(values)
    return dict(
        n=len(values),
        median=round(median(values), 3),
        p95=values[math.ceil(0.95 * len(values)) - 1],
        maximum=values[-1],
    )


def check(row):
    if row["kind"] != "edit":
        if row["kind"] != "rejected" or not row["rejected"]:
            raise ValueError("Unclassified attempt")
        return
    fast = row["mode"] == "fast"
    if (
        row["rejected"]
        or stage_issues(row, fast)
        or row["title"] != f"Bench/KtPane {row['edit']:06d}/visible"
        or row["frame_visibility"] != "visible"
        or row["visibility"] != "visible"
        or row["input_value"] != "7"
        or row["focus_samples"] < 2
        or row["max_focus_gap_ms"] > 500
        or not 0
        < row["assets_ms"]
        < row["ipc_ms"]
        <= row["frame_ms"]
        <= row["key_ms"]
        <= row["input_ms"]
        or row["ready_ms"] < row["ipc_ms"]
        or row["key_to_echo_ms"] <= 0
        or row["backend"] != ("fast" if fast else "Kotlin")
    ):
        raise ValueError(
            f"Invalid measurement for session {row['session']} edit {row['edit']}"
        )
    for group, parts, total in (
        ("page", WEB_PARTS, "navigation_to_frame_ms"),
        ("link", LINK_PARTS, "link_ms"),
    ):
        if group == "link" and not fast:
            continue
        sample = row[group]
        values = [sample[p + "_ms"] for p in parts]
        if (
            not all(math.isfinite(x) and x >= 0 for x in values)
            or abs(sum(values) - sample[total]) > 0.01
        ):
            raise ValueError(f"Bad {group} phases")
    if fast:
        link = row["link"]
        if sum(link.get("ic_ms", {}).values()) > link["cache_ms"]:
            raise ValueError("Incremental timings exceed the cache phase")


def flatten(row, source, startup):
    result = {key: v for key, v in row.items() if not isinstance(v, (dict, list))}
    result.update(
        series=source,
        rejected="; ".join(row["rejected"]),
    )
    for k, v in row.get("page", {}).items():
        if k != "resources_ms":
            result["page_" + k] = v
    for file, value in row.get("page", {}).get("resources_ms", {}).items():
        result["resource_" + file.replace(".", "_") + "_ms"] = value
    for k, v in row.get("link", {}).items():
        if k.endswith("_ms") and k != "ic_ms":
            result["link_" + k] = v
    for k, v in row.get("link", {}).get("ic_ms", {}).items():
        result["ic_" + k + "_ms"] = v
    if row["kind"] == "edit":
        result["frame_to_key_ms"] = round(row["key_ms"] - row["frame_ms"], 3)
        result["frame_to_echo_ms"] = round(row["input_ms"] - row["frame_ms"], 3)
        if source != "warm":
            result["startup_frame_ms"] = startup.get("frame_ms")
        if source == "first":
            result["launch_to_echo_ms"] = round(
                startup["frame_ms"] + row["after_frame_ms"] + row["input_ms"], 3
            )
        if "link" in row:
            if source != "warm":
                for key in ("preheat_ms", "early_lead_ms", "precompile_ms"):
                    result[key] = row.get(key, startup.get(key))
                for key in ("early_attempted", "early_reused"):
                    result[key] = row.get(key, startup.get(key, False))
            result["wait_ms"] = row.get("wait_ms", 0)
            result["noncompiler_ms"] = round(
                row["assets_ms"]
                - row["link"]["link_ms"]
                - row["compile_ms"]
                - result["wait_ms"],
                3,
            )
    return result


def collect(first, continuous, leaf=False):
    seen = set()
    rows = []
    if first and leaf:
        raise ValueError("Leaf edits require a separate summary")
    plan = json.loads((first / "plan.json").read_text()) if first else {"source": {}}
    complete = []
    for folder in sorted(first.glob("[0-9]*-*-*")) if first else []:
        index, app, mode = folder.name.split("-")
        path = folder / f"{app}-{mode}.jsonl"
        failure = folder / "failure.json"
        if failure.exists() or not path.exists():
            reason = (
                json.loads(failure.read_text())["reason"]
                if failure.exists()
                else "incomplete launch"
            )
            rows.append(
                dict(
                    series="first",
                    trial=int(index),
                    app=app,
                    mode=mode,
                    kind="rejected",
                    rejected=reason,
                    cli_sha256=plan["cli"],
                    source_sha256=plan["source"][app],
                )
            )
        else:
            complete.append(path)
    for cold, paths in [
        (True, complete),
        (False, continuous.glob("*-fast.jsonl")),
    ]:
        for file in sorted(paths):
            session = []
            for item in map(json.loads, file.read_text().splitlines()):
                if item["endpoint"] != "stages":
                    raise ValueError(f"Missing stages in {file}")
                if item.get("pattern", "const") != ("leaf" if leaf else "const"):
                    raise ValueError(f"Mixed edit patterns in {file}")
                if first is None:
                    plan.setdefault("cli", item["cli_sha256"])
                    plan["source"].setdefault(item["app"], item["source_sha256"])
                if (
                    item["cli_sha256"] != plan["cli"]
                    or item["source_sha256"] != plan["source"][item["app"]]
                    or file.stem != item["app"] + "-" + item["mode"]
                ):
                    raise ValueError(f"Unexpected CLI or app identity in {file}")
                if item["kind"] == "startup":
                    if item["session"] in seen or (
                        cold and (session or item["edit"] != 0)
                    ):
                        raise ValueError(f"Repeated first save or session in {file}")
                    seen.add(item["session"])
                    session = [item]
                    continue
                check(item)
                if (
                    not session
                    or any(
                        item[key] != session[0][key]
                        for key in (
                            "session",
                            "app",
                            "mode",
                            "pid",
                            "cli_sha256",
                            "source_sha256",
                        )
                    )
                    or item["revision"] != len(session) + 1
                    or item["edit"] != session[-1]["edit"] + 1
                ):
                    raise ValueError(f"Unexpected sequence in {file}")
                if (
                    cold
                    and item["kind"] == "edit"
                    and abs(item["after_frame_ms"] - 500) > 50
                ):
                    raise ValueError(f"Unexpected first saving time in {file}")
                session.append(item)
                source = (
                    "first" if cold else "warm" if item["revision"] > 2 else "setup"
                )
                rows.append(flatten(item, source, session[0]))
                if cold:
                    rows[-1]["trial"] = int(file.parent.name.split("-")[0])
            if cold and len(session) != 2:
                raise ValueError(f"Expected a single first edit in {file}")
    return rows


def summarize(rows):
    output = []
    for series, app, mode in sorted(
        {(r["series"], r["app"], r["mode"]) for r in rows if r["series"] != "setup"}
    ):
        trials = [
            r for r in rows if (r["series"], r["app"], r["mode"]) == (series, app, mode)
        ]
        valid = [r for r in trials if r["kind"] == "edit"]
        keys = sorted(
            {
                k
                for r in valid
                for k, v in r.items()
                if k.endswith("_ms") and v is not None
            }
        )
        metrics = {
            k: distribution(r[k] for r in valid if r.get(k) is not None) for k in keys
        }
        output.append(
            dict(
                series=series,
                app=app,
                mode=mode,
                n=len(valid),
                under_3s=sum(r["input_ms"] < 3000 for r in valid),
                pattern=trials[0].get("pattern", "const"),
                attempts=len(trials),
                sessions=len({r["session"] for r in valid}),
                cli_sha256=trials[0]["cli_sha256"],
                source_sha256=trials[0]["source_sha256"],
                metrics=metrics,
            )
        )
    return output


def main():
    args = argparse.ArgumentParser(description=__doc__)
    group = args.add_mutually_exclusive_group(required=True)
    group.add_argument("--first", type=Path)
    group.add_argument("--leaf", action="store_true", help="Separate Label.kt run")
    group.add_argument(
        "--continuous-only", action="store_true", help="Standalone constant run"
    )
    args.add_argument("--continuous", type=Path, required=True)
    args.add_argument("--out", type=Path, required=True)
    args.add_argument(
        "--minimum", type=int, default=30, help="Minimum valid saves per group"
    )
    opts = args.parse_args()
    rows = collect(opts.first, opts.continuous, opts.leaf)
    summary = summarize(rows)
    expected = {
        ("first", a, m) for a in ("hello", "notes") for m in ("fast", "default")
    }
    if not opts.first:
        expected.clear()
    expected.update(("warm", a, "fast") for a in ("hello", "notes"))
    if (
        opts.minimum < 1
        or {(g["series"], g["app"], g["mode"]) for g in summary} != expected
        or any(group["n"] < opts.minimum for group in summary)
    ):
        args.error(
            f"Expected {len(expected)} groups, each with >= {opts.minimum} valid samples"
        )
    opts.out.mkdir(exist_ok=True, parents=True)
    (opts.out / "summary.json").write_text(json.dumps(summary, indent=2) + "\n")
    with (opts.out / "saves.csv").open("w", newline="") as file:
        cols = list(
            dict.fromkeys(
                [
                    "series",
                    "app",
                    "mode",
                    "kind",
                    "session",
                    "edit",
                    "revision",
                    "rejected",
                ]
                + [k for r in rows for k in r]
            )
        )
        writer = csv.DictWriter(file, fieldnames=cols)
        writer.writeheader()
        writer.writerows(rows)
    for group in summary:
        print(
            group["series"],
            group["app"],
            group["mode"],
            group["n"],
            "/",
            group["attempts"],
            "save to input (ms)",
            group["metrics"]["input_ms"],
        )


if __name__ == "__main__":
    main()
