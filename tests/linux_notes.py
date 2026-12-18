"""Exercise the installed Linux Notes app in its own Xvfb, D-Bus and HOME.

Run as a non-root user with a GTK file portal, xauth, xvfb, openbox and xdotool.
The host and its webview are unmodified. Only synthetic documents are used.
"""
from pathlib import Path
import hashlib
import os
import subprocess
import sys
import tempfile
import time


def xdo(*args):
    return subprocess.check_output(["xdotool", *args], text=True, stderr=subprocess.DEVNULL).strip()


def wait_for(label, match, seconds=20):
    timeout = time.monotonic() + seconds
    while time.monotonic() < timeout:
        try:
            if value := match():
                time.sleep(0.35)
                return value
        except subprocess.CalledProcessError:
            pass  # focus is briefly undefined during a window switch
        time.sleep(0.15)
    raise RuntimeError(f"Timed out waiting for {label}, active window {title()!r}")


def title():
    return xdo("getactivewindow", "getwindowname")


def key(combo):
    xdo("key", "--clearmodifiers", combo)


def exercise(app):
    home = Path.home()
    sample = home / "sample.txt"
    saved = home / "saved.txt"
    edited = home / "edited.txt"
    original = "KtPane 中文验收 👋\n第二行 hello, 世界\n".encode()
    sample.write_bytes(original)
    wait_for("initial Compose title", lambda: title() == "未命名", 65)
    main = xdo("getactivewindow")
    # The title is sent before the first interactive canvas frame.
    time.sleep(1)
    xdo("mousemove", "--window", main, "500", "210", "click", "1")
    time.sleep(0.4)

    def picker(shortcut):
        print("Testing", shortcut, "in", title(), flush=True)
        key(shortcut)
        # A portal picker may have an empty title even when focused.
        wait_for("native file picker", lambda: xdo("getactivewindow") != main)

    def choose(path, opening):
        picker("ctrl+o" if opening else "ctrl+s")
        key("ctrl+l" if opening else "ctrl+a")
        time.sleep(0.3)
        xdo("type", "--delay", "15", str(path))
        time.sleep(0.45)
        key("Return")
        wait_for(path.name, lambda: title() == path.name)

    choose(sample, True)
    picker("ctrl+s")
    key("Escape")
    wait_for("cancelled Save As", lambda: title() == sample.name)
    if saved.exists() or sample.read_bytes() != original:
        raise AssertionError("Cancel changed the document")
    choose(saved, False)
    if saved.read_bytes() != original:
        raise AssertionError("UTF-8 round trip failed")
    key("ctrl+n")
    wait_for("new document", lambda: title() == "未命名")
    choose(saved, True)
    xdo("type", "--delay", "80", "abc")
    wait_for("edited title", lambda: title() == "saved.txt *")
    key("alt+F4")
    time.sleep(0.8)
    key("Escape")
    time.sleep(0.5)
    if app.poll() is not None or title() != "saved.txt *":
        raise AssertionError("Cancelling close lost the draft")
    choose(edited, False)
    if edited.read_bytes() != b"abc" + original or saved.read_bytes() != original:
        raise AssertionError("Reopened or edited document differs")
    key("alt+F4")
    if app.wait(timeout=20) != 0:
        raise RuntimeError("Unexpected exit status")
    print("Notes smoke passed", len(original), hashlib.sha256(original).hexdigest(), flush=True)


def desktop(exe):
    with subprocess.Popen(["openbox"]) as wm:
        try:
            time.sleep(1)
            with subprocess.Popen([exe], cwd=Path.home()) as app:
                try:
                    exercise(app)
                finally:
                    if app.poll() is None:
                        app.kill()
        finally:
            wm.terminate()


def isolated(exe):
    with tempfile.TemporaryDirectory(prefix="ktpane-notes-") as temp:
        runtime = Path(temp) / "runtime"
        runtime.mkdir(mode=0o700)
        env = dict(HOME=temp, XDG_RUNTIME_DIR=str(runtime), XDG_CURRENT_DESKTOP="GNOME",
                   LIBGL_ALWAYS_SOFTWARE="1", WEBKIT_DISABLE_DMABUF_RENDERER="1",
                   GDK_BACKEND="x11", LC_ALL="C.UTF-8", PATH=os.environ["PATH"])
        # Start the keyboard driver only inside the fresh virtual display.
        script = "import linux_notes, sys; linux_notes.desktop(sys.argv[1])"
        subprocess.run(["xvfb-run", "-a", "-s", "-screen 0 1300x900x24",
                        "dbus-run-session", "--", sys.executable, "-B", "-c", script, exe],
                       env=env, cwd=Path(__file__).resolve().parent, check=True, timeout=210)


if __name__ == "__main__":
    if len(sys.argv) != 2 or sys.platform != "linux" or os.getuid() == 0:
        sys.exit("Run as a regular Linux user with the path to the generated Notes executable")
    isolated(Path(sys.argv[1]).resolve(strict=True))
