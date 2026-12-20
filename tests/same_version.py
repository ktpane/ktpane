"""Exercise two real builds with identical SemVer and different managed assets.

Supply the regular CLI, an installation from its archive, and a CLI built from
a separate copy of the same source with a comment added to runtime/web/ktpane.mjs.
"""

import argparse
import hashlib
from pathlib import Path
import tempfile

from upgrade import contents, read_lock, run
from upgrade_matrix import TEMPLATES


def check(regular, packaged, variant, template):
    with tempfile.TemporaryDirectory(prefix="ktpane-identity-") as tmp:
        root = Path(tmp)
        locks = []
        for position, (cli, other) in enumerate(
            [(regular, variant), (variant, regular)]
        ):
            parent = root / str(position)
            parent.mkdir()
            run(cli, parent, "new", "sample", "--template", template)
            app = parent / "sample"
            locks.append(read_lock(app))
            before = contents(app)
            for options in [("--dry-run",), ()]:
                assert "No changes" in run(cli, app, "upgrade", *options)
                if cli == regular:
                    assert "No changes" in run(packaged, app, "upgrade", *options)
                assert contents(app) == before
                assert "unknown same-version snapshot" in run(
                    other, app, "upgrade", *options, succeeds=False
                )
                assert contents(app) == before
        first, second = locks
        assert first["version"] == second["version"]
        assert first["snapshot"] != second["snapshot"]
        assert set(first["files"]) == set(second["files"])
        assert [
            p for p, digest in first["files"].items() if digest != second["files"][p]
        ] == ["web-static/ktpane.mjs"]
        print(template, first["version"], first["snapshot"], second["snapshot"], "PASS")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ("regular", "packaged", "variant"):
        parser.add_argument(key, type=lambda arg: Path(arg).resolve(strict=True))
    args = parser.parse_args()
    for label, cli in vars(args).items():
        print(label, hashlib.sha256(cli.read_bytes()).hexdigest())
    for template in TEMPLATES:
        check(args.regular, args.packaged, args.variant, template)
