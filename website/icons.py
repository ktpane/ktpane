"""Small monochrome SVGs shared by the site and the interactive previews."""

from html import escape

PATHS = {
    "right": "M5 12h14m-6-6 6 6-6 6",
    "left": "M19 12H5m6 6-6-6 6-6",
    "chev": "m9 6 6 6-6 6",
    "prev": "m15 6-6 6 6 6",
    "down": "m6 9 6 6 6-6",
    "out": "M5 19 18 6M6 6h12v12",
    "close": "M6 6l12 12M6 18 18 6",
    "plus": "M12 5v14M5 12h14",
    "check": "m4 12 5 5L20 6",
    "find": "M18 10.5a7.5 7.5 0 1 1-15 0 7.5 7.5 0 1 1 15 0Zm-2 5.5 5 5",
    "copy": "M8 9a1 1 0 0 1 1-1h11a1 1 0 0 1 1 1v11a1 1 0 0 1-1 1H9a1 1 0 0 1-1-1ZM4 16H3V4a1 1 0 0 1 1-1h12v1",
    "sun": "M16.5 12a4.5 4.5 0 1 1-9 0 4.5 4.5 0 1 1 9 0ZM12 1v2m0 18v2M1 12h2m18 0h2M4 4l1.5 1.5m13 13L20 20M4 20l1.5-1.5m13-13L20 4",
    "moon": "M20.8 14A9 9 0 0 1 10 3.2 9 9 0 1 0 20.8 14Z",
    "menu": "M3 6h18M3 12h18M3 18h18",
    "terminal": "m4 5 7 7-7 7m9 0h7",
    "code": "m6 7-5 5 5 5M18 7l5 5-5 5M14 4l-4 16",
    "grid": "M3 3h7v7H3zM14 3h7v7h-7zM14 14h7v7h-7zM3 14h7v7H3z",
    "play": "M6 4 20 12 6 20z",
    "panel": "M2 5q0-1 1-1h18q1 0 1 1v14q0 1-1 1H3q-1 0-1-1ZM9 4v16",
    "book": "M12 6Q7 3 2 5v14q5-2 10 1 5-3 10-1V5q-5-2-10 1v14",
    "monitor": "M2 5q0-2 2-2h16q2 0 2 2v10q0 2-2 2H4q-2 0-2-2ZM12 17v4m-4 0h8",
    "tablet": "M4 4q0-2 2-2h12q2 0 2 2v16q0 2-2 2H6q-2 0-2-2ZM11 19h2",
    "phone": "M6 4q0-2 2-2h8q2 0 2 2v16q0 2-2 2H8q-2 0-2-2ZM11 19h2",
    "expand": "M4 9V4h5m6 0h5v5m0 6v5h-5M9 20H4v-5",
    "reset": "M3 5v5h5M3.5 10a8.6 8.6 0 1 1 1.2 7",
    "send": "M21 3 3 10l7 3 4 8zM10 13 21 3",
    "folder": "M2 6q0-2 2-2h5l3 3h8q2 0 2 2v9q0 2-2 2H4q-2 0-2-2Z",
    "file": "M5 2h9l5 5v15H5zM14 2v6h5M9 12h6m-6 4h4",
    "chart": "M4 4v16h17M8 15l4-5 3 2 6-7M17 5h4v4",
    "cloud": "M7 18H6A5 5 0 1 1 7 8.1 6 6 0 0 1 18.5 10a4 4 0 0 1-.5 8h-1M12 21V11m-3 3 3-3 3 3",
    "bell": "M4 17q2-3 2-7a6 6 0 0 1 12 0q0 4 2 7ZM10 20q2 3 4 0",
    "layers": "m2 7 10-5 10 5-10 5ZM2 12l10 5 10-5M2 17l10 5 10-5",
    "palette": "M12 21a9 9 0 1 1 9-9c0 2-1 3-3 3h-3q-2 0-1 2t-2 4ZM7 12h.5M9 8h.5M14 7h.5M17 11h.5",
    "calendar": "M3 7q0-2 2-2h14q2 0 2 2v12q0 2-2 2H5q-2 0-2-2ZM3 10h18M8 3v4m8-4v4",
    "pointer": "M4 3 21 11l-7 2 4 6-3 2-4-6-4 5z",
    "link": "M9 15l6-6m-3-3 2.5-2.5a4 4 0 0 1 6 6L18 12M12 18l-2.5 2.5a4 4 0 0 1-6-6L6 12",
    "eye": "M2 12Q12-3 22 12 12 27 2 12Zm13 0a3 3 0 1 1-6 0 3 3 0 1 1 6 0",
    "external": "M14 3h7v7m0-7L10 14M9 5H5q-2 0-2 2v12q0 2 2 2h12q2 0 2-2v-4",
    "clock": "M21 12a9 9 0 1 1-18 0 9 9 0 1 1 18 0ZM12 7v5l4 2",
    "more": "M4 12h.1M12 12h.1M20 12h.1",
}


def sprite():
    nodes = [
        f'<symbol id="i-{k}" viewBox="0 0 24 24"><path d="{v}"/></symbol>' for k, v in PATHS.items()
    ]
    return '<svg aria-hidden="true" style="display:none">' + "".join(nodes) + "</svg>"


def icon(name):
    assert name in PATHS
    return f'<svg class="ico" aria-hidden="true"><use href="#i-{name}"/></svg>'


def tool(name, title, extra=""):
    return f'<button type="button" class="tool" aria-label="{escape(title)}" title="{escape(title)}" {extra}>{icon(name)}</button>'


LOGO = '<svg class="logo" viewBox="0 0 32 32" aria-hidden="true"><rect x="1" y="2" width="11" height="28" rx="3" fill="currentColor"/><path d="M15 6a4 4 0 0 1 4-4h10q3 0 1 3L19 16q-4 4-4-1z" fill="currentColor"/><path d="M30 25q2 5-2 5h-9a4 4 0 0 1-4-4v-2l7-7z" fill="var(--accent)"/></svg>'
