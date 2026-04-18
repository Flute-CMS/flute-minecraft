"""
Mock Flute CMS server for integration testing.

Implements all 5 FluteMCLink protocol endpoints and records every request
for later assertion by the test harness. State is exposed via GET /test/*.
"""

import hashlib
import hmac
import json
import sys
import time
from http.server import HTTPServer, BaseHTTPRequestHandler
from threading import Lock

SERVER_ID = 1
TOKEN = "test-token-1234567890abcdef"

state_lock = Lock()
state = {
    "sync_count": 0,
    "last_sync_body": None,
    "commands_reported": [],
    "link_requests": [],
    "ban_reports": [],
    "events": [],
    "pending_commands": [
        {
            "id": 1,
            "player_uuid": None,
            "player_name": None,
            "command": "say FluteMCLink sync test passed!",
            "require_online": False,
        },
        {
            "id": 2,
            "player_uuid": None,
            "player_name": None,
            "command": "say Command queue works!",
            "require_online": False,
        },
    ],
    "pending_announcements": [
        {"id": 100, "type": "broadcast", "message": "&aMock CMS broadcast test"},
    ],
}


def verify_auth(headers, body_bytes):
    sid = headers.get("X-Server-Id")
    tok = headers.get("X-Server-Token")
    if str(SERVER_ID) != sid or TOKEN != tok:
        return False
    sig = headers.get("X-Server-Signature")
    if sig:
        expected = hmac.new(
            TOKEN.encode(), body_bytes, hashlib.sha256
        ).hexdigest()
        if not hmac.compare_digest(expected, sig):
            return False
    return True


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        print(f"[mock-cms] {fmt % args}", flush=True)

    def do_POST(self):
        length = int(self.headers.get("Content-Length", 0))
        body_bytes = self.rfile.read(length)

        if not verify_auth(self.headers, body_bytes):
            self.send_response(401)
            self.end_headers()
            self.wfile.write(b'{"error":"unauthorized"}')
            return

        body = json.loads(body_bytes) if body_bytes else {}
        path = self.path

        if path == f"/api/minecraft/servers/{SERVER_ID}/sync":
            self.handle_sync(body)
        elif path == f"/api/minecraft/servers/{SERVER_ID}/commands/executed":
            self.handle_commands_executed(body)
        elif path == f"/api/minecraft/servers/{SERVER_ID}/link":
            self.handle_link(body)
        elif path == f"/api/minecraft/servers/{SERVER_ID}/ban":
            self.handle_ban(body)
        elif path == f"/api/minecraft/servers/{SERVER_ID}/event":
            self.handle_event(body)
        else:
            self.send_response(404)
            self.end_headers()
            self.wfile.write(b'{"error":"not found"}')

    def do_GET(self):
        if self.path == "/test/state":
            self.json_response(200, state)
        elif self.path == "/test/health":
            self.json_response(200, {"status": "ok"})
        else:
            self.send_response(404)
            self.end_headers()

    def handle_sync(self, body):
        with state_lock:
            state["sync_count"] += 1
            state["last_sync_body"] = body
            cmds = list(state["pending_commands"])
            state["pending_commands"] = []
            anns = list(state["pending_announcements"])
            state["pending_announcements"] = []

        resp = {
            "status": "ok",
            "timestamp": int(time.time()),
            "commands": cmds,
            "balance_updates": {},
            "kicks": {},
            "announcements": anns,
            "vote_goal": {
                "current": 42,
                "target": 100,
                "reward": "Diamond Helmet",
                "period": "monthly",
                "resets_at": int(time.time()) + 86400,
            },
            "next_sync": 30,
            "maintenance": False,
        }
        self.json_response(200, resp)

    def handle_commands_executed(self, body):
        with state_lock:
            items = body.get("items", [])
            state["commands_reported"].extend(items)
        self.json_response(200, {"status": "ok"})

    def handle_link(self, body):
        with state_lock:
            state["link_requests"].append(body)
        code = body.get("code", "")
        if code == "VALID-1234":
            self.json_response(200, {
                "status": "ok",
                "website_user": "testplayer42",
                "message": "Linked successfully.",
            })
        else:
            self.json_response(200, {
                "status": "error",
                "message": "Invalid or expired code.",
            })

    def handle_ban(self, body):
        with state_lock:
            state["ban_reports"].append(body)
        self.json_response(200, {"status": "ok"})

    def handle_event(self, body):
        with state_lock:
            state["events"].append(body)
        self.json_response(200, {"status": "ok"})

    def json_response(self, code, data):
        payload = json.dumps(data).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8888
    server = HTTPServer(("0.0.0.0", port), Handler)
    print(f"[mock-cms] listening on :{port}", flush=True)
    server.serve_forever()
