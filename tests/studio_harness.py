"""Probe an installed dsh SDK profile against a deterministic, loopback-only Messages fixture."""
import argparse
from collections import Counter
from contextlib import contextmanager
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import queue
import subprocess
import tempfile
import threading
import time


class Messages(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_POST(self):
        payload = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        self.server.requests.append(payload)
        frames = [
            dict(type="message_start", message=dict(id="ktpane-local", model=payload["model"],
                usage=dict(input_tokens=8, output_tokens=0))),
            dict(type="content_block_start", index=0, content_block=dict(type="text", text="")),
            dict(type="content_block_delta", index=0, delta=dict(type="text_delta", text="Studio 回")),
            dict(type="content_block_delta", index=0, delta=dict(type="text_delta", text="读成功")),
            dict(type="content_block_stop", index=0),
            dict(type="message_delta", delta=dict(stop_reason="end_turn"), usage=dict(output_tokens=4)),
            dict(type="message_stop"),
        ]
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream")
        self.end_headers()
        for frame in frames:
            self.wfile.write(f"event: {frame['type']}\ndata: {json.dumps(frame)}\n\n".encode())
            self.wfile.flush()
            time.sleep(0.02)


class Runtime:
    def __init__(self, process):
        self.process = process
        self.notifications = []
        self.sequence = 0
        self.lines = queue.Queue()
        self.reader = threading.Thread(target=self.read, daemon=True)
        self.reader.start()

    def read(self):
        for line in self.process.stdout:
            self.lines.put(json.loads(line))

    def call(self, method, params=None, expect_error=False):
        self.sequence += 1
        request = dict(jsonrpc="2.0", id=self.sequence, method=method)
        if params is not None:
            request["params"] = params
        self.process.stdin.write(json.dumps(request) + "\n")
        self.process.stdin.flush()
        deadline = time.monotonic() + 20
        while True:
            value = self.lines.get(timeout=max(0.0, deadline - time.monotonic()))
            if "method" in value:
                # This fixture never requests execution. No reverse call is answered with approval.
                assert "id" not in value, value["method"]
                self.notifications.append(value)
                continue
            assert value["id"] == self.sequence
            if expect_error:
                return value["error"]["code"]
            if "error" in value:
                raise RuntimeError(method, value["error"]["code"], value["error"]["message"][:200])
            return value["result"]

    def events(self, session):
        return [frame["params"]["event"] for frame in self.notifications
                if frame["method"] == "session.event" and frame["params"]["sessionId"] == session]


@contextmanager
def runtime(binary, base, url):
    home = base / "home"
    workspace = base / "workspace"
    for path in [home / "dsh", base / "temp", workspace / "nested"]:
        path.mkdir(parents=True, exist_ok=True)
    # Do not inherit model, proxy, workspace, token or profile settings.
    environment = dict(HOME=str(home), DSH_HOME=str(home / "dsh"), TMPDIR=str(base / "temp"),
                       PATH="/usr/bin:/bin", DEEPSEEK_BASE_URL=url, DEEPSEEK_API_KEY="local-fixture")
    with subprocess.Popen([binary, "--profile", "sdk"], cwd=workspace, env=environment,
                          stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                          stderr=subprocess.DEVNULL, encoding="utf-8") as process:
        try:
            sdk = Runtime(process)
            identity = sdk.call("initialize", dict(cwd=str(workspace), provider="deepseek-official",
                model="deepseek-v4-flash", approvalRequests=True, capabilities=dict(userQuestions=True)))
            assert identity["serverInfo"]["name"] == "deepseek-harness-sdk-runtime"
            assert identity["serverInfo"]["version"] == "0.0.1"
            print("SDK protocol", identity["serverInfo"]["version"])
            yield sdk
            assert sdk.call("shutdown") == {}
            assert process.wait(timeout=10) == 0
        finally:
            if process.poll() is None:
                process.kill()
                process.wait()
            sdk.reader.join(timeout=1)


def probe(binary, server, base):
    url = f"http://127.0.0.1:{server.server_port}"
    project = base / "workspace"
    a = dict(sessionId="ktpane-a")
    b = dict(sessionId="ktpane-b")
    with runtime(binary, base, url) as sdk:
        assert Path(sdk.call("session/working-directory/set", a | dict(path="nested"))["cwd"]) == project / "nested"
        assert Path(sdk.call("session/working-directory/get", b)["cwd"]) == project
        assert sdk.call("session/cancel", a, expect_error=True) == -32603
        assert sdk.call("session/working-directory/set", a | dict(path="missing"), expect_error=True) == -32603
        assert Path(sdk.call("session/working-directory/get", a)["cwd"]) == project / "nested"
        receipt = sdk.call("session/prompt", a | dict(contentBlocks=[dict(type="text", text="KtPane A2 probe")]))
        assert receipt["messageId"]
        sdk.call("session/wait", a)
        assert len(server.requests) == 1 and "KtPane A2 probe" in json.dumps(server.requests[0]["messages"])
        events = sdk.events("ktpane-a")
        print("Frames", dict(Counter(row["method"] for row in sdk.notifications)))
        print("Events", [event["type"] for event in events])
        assistant = [event for event in events if event["type"].startswith("assistant/")]
        assert [event["type"] for event in assistant] == ["assistant/message"]
        assert "Studio 回读成功" in json.dumps(assistant, ensure_ascii=False)
        assert [row["params"]["status"] for row in sdk.notifications if row["method"] == "session.status"
                and row["params"]["sessionId"] == a["sessionId"]] == ["running", "idle"]
        seqs = [event["seq"] for event in events]
        assert seqs == list(range(len(events)))
        print("Sequence range", min(seqs), max(seqs))
        command = sdk.call("session/query", b | dict(contentBlocks=[dict(type="text", text="/compact")]))
        assert command["kind"] == "command"
        command_id = command["execution"]["commandId"]
        early = sdk.events("ktpane-b")[-2:]
        assert [event["type"] for event in early] == ["command/run", "command/done"]
        assert all(command_id in json.dumps(event["data"]) for event in early)
        sdk.call("session/wait", b)
        completed = [frame["params"] for frame in sdk.notifications if frame["method"] == "session.query.completed"]
        assert len(completed) == 1 and completed[0]["sessionId"] == b["sessionId"]
        assert completed[0]["commandId"] == command_id and len(server.requests) == 1
        print("Native /compact · two early events · correlated completion · no additional provider request")
    with runtime(binary, base, url) as fresh:
        assert fresh.call("session/resume", a) == {}
        fresh.call("session/wait", a)
        assert all(row["seq"] > max(seqs) for row in fresh.events("ktpane-a"))
        assert len(server.requests) == 1
        print("Restart + resume · no historical replay or extra model request")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--binary", type=Path, default=Path(
        "/Applications/DeepSeek Harness.app/Contents/Resources/runtime/cli/bin/dsh"))
    binary = parser.parse_args().binary.resolve(strict=True)
    with tempfile.TemporaryDirectory(prefix="ktpane-harness-") as directory:
        with ThreadingHTTPServer(("127.0.0.1", 0), Messages) as server:
            server.requests = []
            threading.Thread(target=server.serve_forever, daemon=True).start()
            try:
                probe(binary, server, Path(directory).resolve())
            finally:
                server.shutdown()
