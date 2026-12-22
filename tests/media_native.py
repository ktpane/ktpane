"""Run the packaged media transport with the app's actual WKWebView and CSP."""
import os, subprocess, tempfile, sys
from pathlib import Path
from shutil import copy2
from workbench_native import prepare, OBSERVER

with tempfile.TemporaryDirectory(prefix="ktpane-a3-media-") as tmp:
    host, web, main, builder = prepare(Path(sys.argv[1]).resolve(), Path(tmp))
    copy2(Path(__file__).with_name("media-preview.mjs"), web)
    index = web / "index.html"
    index.write_text(index.read_text().replace('content="feed"', 'content="media"').replace(
        '</head>', '<meta name="probe-media"><script type="module" src="media-preview.mjs"></script></head>'))
    main.write_text(main.read_text().replace(builder, builder + OBSERVER))
    result = subprocess.run(["cargo","run","--quiet","--locked","--features","custom-protocol"],
                            env=dict(os.environ, PROBE_STORE=tmp), cwd=host,
                            text=True, stdout=subprocess.PIPE, timeout=400)
    print(result.stdout, flush=True)
    result.check_returncode()
    assert "NATIVE:a2-ok-media-" in result.stdout
