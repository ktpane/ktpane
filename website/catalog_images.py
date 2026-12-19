"""Losslessly package the catalog captures made by wasm/catalog-sheets.mjs."""

import argparse
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import subprocess

from build import HERE, ORDER
from previews import SHEET_ROWS

TONES = ("jade", "ink", "orange", "blue", "rose")
TILES = (len(ORDER) + SHEET_ROWS - 1) // SHEET_ROWS


def name(index, tone):
    return f"{tone}-{index}"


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


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("captures", type=Path)
    parser.add_argument("--sheets", type=int, nargs="+", default=range(TILES))
    args = parser.parse_args()
    keys = [name(i, tone) for i in args.sheets for tone in TONES]
    images = [args.captures / (key + ".png") for key in keys]
    with ThreadPoolExecutor(max_workers=4) as pool:
        encoded = list(pool.map(encode, images))
    output = HERE / "assets" / "previews"
    output.mkdir(exist_ok=True)
    for key, image in zip(keys, encoded):
        (output / (key + ".webp")).write_bytes(image)
    print(f"Packaged {len(keys)} lossless WebP sheets, {sum(map(len, encoded)):,} bytes")
