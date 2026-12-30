"""Minimal loopback-only WVP metadata fixture. It never opens a video source."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit
from pathlib import Path
import json

STATE = Path(__file__).resolve().parents[2] / "codex" / "italy-pro" / "wvp-state.json"


def devices():
    state = json.loads(STATE.read_text(encoding="utf-8-sig")) if STATE.is_file() else {}
    for i, name in enumerate(["步行街 · 1", "步行街 · 2", "常规相机 · 3"], 1):
        device_id = "cam-demo-0" + str(i)
        override = state.get(device_id, {})
        online = override.get("online", True)
        yield dict(deviceId=device_id, deviceName=name, online=online, id=71000+i,
                   tenantId=override.get("tenantId", "000000"), status="ONLINE" if online else "OFFLINE",
                   deviceModel="VLS", modelReportRevision="demo", capabilitiesJson='["aiInfer"]')


class Fixture(BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass

    def do_POST(self):
        self.do_GET()

    def do_GET(self):
        path = urlsplit(self.path).path
        print(self.command + " " + path, flush=True)
        rows = list(devices())
        data = {"code": 200, "data": {}}
        if path == "/vlstream/device/list":
            data = {"code": 200, "rows": rows, "total": 3}
        elif path == "/video/device/list":
            data["data"] = {"total": 3, "rows": [dict(d, sources=[dict(
                protocol="VLSTREAM", deviceId=d["deviceId"], rowId=str(d["id"]), state=d["status"])],
                protocols=["VLSTREAM"]) for d in rows]}
        elif path.startswith("/internal/vlstream/device/"):
            data["data"] = next((d for d in rows if path.endswith("/" + d["deviceId"])), {})
        elif path.endswith("/detail"):
            data["data"] = {"device": next((d for d in rows if str(d["id"]) in path), {}), "capabilities": ["aiInfer"]}
        elif path.endswith("/media/status"):
            data["data"] = {"available": False}
        elif path.endswith("/mode"):
            data["data"] = "single"
        elif path.endswith("/list"):
            data = {"code": 200, "rows": [], "total": 0}
        elif path.endswith(("streams", "preview", "snapshot", "grants")):
            data = {"code": 403, "msg": "No media on the fixture"}
        out = json.dumps(data, ensure_ascii=False).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json;charset=UTF-8")
        self.send_header("Content-Length", str(len(out)))
        self.end_headers()
        self.wfile.write(out)


if __name__ == "__main__":
    ThreadingHTTPServer(("127.0.0.1", 29085), Fixture).serve_forever()
