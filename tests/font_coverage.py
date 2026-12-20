"""Check offline Devanagari shaping. Optionally reproduce the bundled WOFF2.

Supply the unmodified NotoSansDevanagari[wdth,wght].ttf from Google Fonts
2.007 as the only argument for the source comparison. No files are written.
Dependencies and source hashes are documented in docs/a2-fonts.md.
"""
from hashlib import sha256
from io import BytesIO
from pathlib import Path
import sys

from fontTools.subset import Options, Subsetter
from fontTools.ttLib import TTFont
from fontTools.ttLib.tables.otBase import USE_HARFBUZZ_REPACKER
from fontTools.varLib.instancer import instantiateVariableFont
import uharfbuzz as hb

FILES = Path(__file__).resolve().parents[1] / "examples/ime-lab/webApp/composeResources/files"
SOURCE = "14ec4af41f27482216d1c2229f417ff9b1425e1babb014e57d1d40d03229853e"
LICENSE = "a216f6f8d85c7228093e0ee5e258d9d377e6671f68acb4db1930b29583d0f331"
SAMPLES = ["क", "कि", "क्", "र्कि", "शक्ति", "नमस्ते", "क्षि", "हिन्दी", "क्‍षि", "१२३"]


def subset(source):
    font = TTFont(BytesIO(source), recalcTimestamp=False)
    # Use the same OpenType layout writer with or without optional uharfbuzz.
    font.cfg[USE_HARFBUZZ_REPACKER] = False
    instantiateVariableFont(font, {"wdth": 100, "wght": 400}, inplace=True)
    options = Options()
    options.layout_features = ["*"]
    options.name_IDs = ["*"]
    options.name_languages = ["*"]
    subsetter = Subsetter(options)
    subsetter.populate(unicodes=[
        *range(0x900, 0x980), *range(0x1CD0, 0x1D00),
        *range(0xA830, 0xA840), *range(0xA8E0, 0xA900), *range(0x11B00, 0x11B10),
        0x200B, 0x200C, 0x200D, 0x20B9, 0x20F0, 0x25CC,
    ])
    subsetter.subset(font)
    font.flavor = "woff2"
    dest = BytesIO()
    font.save(dest)
    return dest.getvalue()


def shapes(sfnt):
    font = hb.Font(hb.Face(sfnt))
    result = {}
    for text in SAMPLES:
        buf = hb.Buffer()
        buf.add_str(text)
        buf.guess_segment_properties()
        # Exclude invisible joiners after shaping, never before it.
        buf.flags = hb.BufferFlags.REMOVE_DEFAULT_IGNORABLES
        hb.shape(font, buf)
        glyphs = [g.codepoint for g in buf.glyph_infos]
        assert glyphs and all(glyphs), (text, glyphs)
        # IDs can be renumbered by subsetting. Compare positions and clusters.
        result[text] = [
            (g.cluster, p.x_advance, p.y_advance, p.x_offset, p.y_offset)
            for g, p in zip(buf.glyph_infos, buf.glyph_positions, strict=True)
        ]
        if text == "कि":
            assert len(glyphs) == 2 and glyphs[-1] == font.get_nominal_glyph(ord("क"))
            assert glyphs[0] != glyphs[-1] and all(g.cluster == 0 for g in buf.glyph_infos)
    return result


def main():
    notice = (FILES / "OFL-devanagari.txt").read_bytes().replace(b"\r\n", b"\n")
    assert sha256(notice).hexdigest() == LICENSE
    for name in ("sc", "emoji", "symbols"):
        baseline = TTFont(FILES / f"noto-{name}.woff2")
        assert set(map(ord, "कि")).isdisjoint(baseline.getBestCmap()), name
    bundled = (FILES / "noto-devanagari.woff2").read_bytes()
    font = TTFont(BytesIO(bundled))
    assert set(range(0x900, 0x980)) <= font.getBestCmap().keys()
    assert {"GSUB", "GPOS", "GDEF"} <= set(font.keys())
    font.flavor = None
    stream = BytesIO()
    font.save(stream)
    result = shapes(stream.getvalue())
    print(f"Matched {len(font.getBestCmap())} code points and {len(result)} shaping cases")
    if len(sys.argv) == 2:
        source = Path(sys.argv[1]).read_bytes()
        assert sha256(source).hexdigest() == SOURCE
        assert result == shapes(source)
        assert subset(source) == bundled, "Use the pinned fontTools and Brotli versions."
        print("Matched source metrics and reproduced WOFF2", sha256(bundled).hexdigest())


if __name__ == "__main__":
    main()
