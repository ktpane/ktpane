"""Losslessly package the catalog captures made by wasm/catalog-sheets.mjs."""

import argparse
from hashlib import sha256
import json
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import subprocess

from build import HERE, ORDER, DIST, SRC
from wasm import catalog
from previews import SHEET_ROWS, TONES, sheet_name as name

TILES = (len(ORDER) + SHEET_ROWS - 1) // SHEET_ROWS


def dimensions(data):
    # cwebp -lossless writes an opaque VP8L image. Its first 28 bits store w-1 and h-1.
    assert data[:4] == b"RIFF" and data[8:16] == b"WEBPVP8L" and data[20] == 47
    meta = int.from_bytes(data[21:25], "little")
    return (meta & 16383) + 1, ((meta >> 14) & 16383) + 1


def encode(path):
    data = subprocess.run(
        ["cwebp", "-quiet", "-lossless", "-m", "4", str(path), "-o", "-"],
        capture_output=True, check=True,
    ).stdout
    if dimensions(data) != (1280, 384 * SHEET_ROWS):
        raise ValueError(f"Invalid sheet {path}")
    return data


PROOF = HERE / "wasm/thumbnail-manifest.json"


def thumbnail_manifest(source):
    # An order change also moves cells even if every single Kotlin example
    # and all bytes in the checked-in sheets are unchanged.
    return {
        "version": catalog.VERSION,
        "source": source,
        "styles": sha256((HERE / "assets/base.css").read_text().encode()).hexdigest(),
        "order": sha256("\n".join(ORDER).encode()).hexdigest(),
        "rows": SHEET_ROWS,
        "images": {
            key: sha256((HERE / "assets/previews" / (key + ".webp")).read_bytes()).hexdigest()
            for key in (name(idx, tone) for idx in range(TILES) for tone in TONES)
        },
    }


def verify_thumbnails(source):
    if not PROOF.is_file() or json.loads(PROOF.read_text()) != thumbnail_manifest(source):
        raise ValueError("Stale catalog thumbnails. See website/README.md for capture and verification.")


def record(reports):
    # Never refresh this proof from a source hash alone. Only a full browser
    # comparison of the served WebP and the executed Wasm may attest a set.
    source = catalog.verify(DIST, catalog.read(SRC))
    manifest = thumbnail_manifest(source)
    seen = {}
    for path in reports:
        report = json.loads(path.read_text())
        if not report["verify"] or any(report[k] != manifest[k] for k in ("source", "version", "styles")):
            raise ValueError(f"Expected a current ?verify capture in {path}")
        expected = {}
        for sheet in report["results"]:
            i = sheet["sheet"]
            if not 0 <= i < TILES or sheet["items"] != ORDER[i * SHEET_ROWS:(i + 1) * SHEET_ROWS]:
                raise ValueError(f"Stale or unknown sheet in {path}")
            for tone in report["tones"]:
                key = name(i, tone)
                if key in seen or key not in manifest["images"]:
                    raise ValueError(f"Unexpected or duplicate sheet {key}")
                expected[key] = manifest["images"][key]
        if expected != report["images"]:
            raise ValueError(f"Verified WebP bytes differ from repository in {path}")
        seen.update(expected)
    if seen != manifest["images"]:
        raise ValueError("Missing thumbnail reports. Verify all sheets, including unmodified ones.")
    PROOF.write_text(json.dumps(manifest, indent=2) + "\n")
    print(f"Verified {len(seen)} sheets for {catalog.VERSION} · {source}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("captures", nargs="?", type=Path)
    mode.add_argument("--record", nargs="+", type=Path, help="Playwright --raw ?verify JSON reports")
    parser.add_argument("--sheets", type=int, nargs="+", default=range(TILES))
    args = parser.parse_args()
    if args.record:
        record(args.record)
        raise SystemExit
    keys = [name(i, tone) for i in args.sheets for tone in TONES]
    images = [args.captures / (key + ".png") for key in keys]
    with ThreadPoolExecutor(max_workers=4) as pool:
        encoded = list(pool.map(encode, images))
    output = HERE / "assets" / "previews"
    output.mkdir(exist_ok=True)
    for key, image in zip(keys, encoded):
        (output / (key + ".webp")).write_bytes(image)
    print(f"Packaged {len(keys)} lossless WebP sheets, {sum(map(len, encoded)):,} bytes")
