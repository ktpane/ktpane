"""Cloudflare Pages rules for unversioned assets and embedded Compose previews."""

from pathlib import Path

REVALIDATE = "public, max-age=0, must-revalidate"
SHORT = "public, max-age=300, must-revalidate"
FONT_PATH = "/showcase/composeResources/webapp.generated.resources/files"

# Pages joins duplicate headers. Remove the inherited directive before
# setting a short TTL. The SDK, Wasm and import modules must stay in sync.
RULES = f"""/*
  Cache-Control: {REVALIDATE}
  X-Content-Type-Options: nosniff
  X-Frame-Options: SAMEORIGIN
  Referrer-Policy: strict-origin-when-cross-origin

/assets/previews/*
  ! Cache-Control
  Cache-Control: {SHORT}

{FONT_PATH}/*.woff2
  ! Cache-Control
  Cache-Control: {SHORT}

/showcase/fonts/*.woff2
  ! Cache-Control
  Cache-Control: {SHORT}

/showcase/*
  X-Robots-Tag: noindex
"""


def write_headers(dist: Path) -> None:
    (dist / "_headers").write_text(RULES, encoding="utf-8")
