"""
Mock Flute site implementing the GameLink API v1 subset FluteMCLink uses
(see app/Core/Api/GameLink/PROTOCOL.md in the Flute CMS repository).

Endpoints under /api/v1/link: sync, commands/ack, events, accounts/link,
accounts/login-url, players/{type}:{value}, menu, menu/action. Responses use the
{data, meta, errors} envelope. The one GameLink mode: X-Flute-Key, X-Flute-Timestamp, X-Flute-Nonce and
X-Flute-Signature over timestamp, method, path, body hash and nonce on every request, a signed answer to each.
A bearer is refused with 401.
Every request is recorded; state is exposed at GET /test/state and /test/health. POST /test/enqueue takes a
JSON list of commands handed out with the next sync (the player test queues commands for its bot this way).
"""

import hashlib
import hmac
import json
import sys
import time
from http.server import HTTPServer, BaseHTTPRequestHandler
from threading import Lock
from urllib.parse import urlsplit, parse_qs

TOKEN = "flute_srv_" + "0123456789abcdef" * 3
K = hashlib.sha256(TOKEN.encode()).hexdigest()
KEY_ID = hashlib.sha256(K.encode()).hexdigest()[:32]
BASE = "/api/v1/link"

state_lock = Lock()
state = {
    "sync_count": 0,
    "last_sync_body": None,
    "acks": [],
    "events": [],
    "link_requests": [],
    "menu_actions": [],
    "signed_requests": 0,
    "bearer_requests": 0,
    "bad_signatures": 0,
    "pending_commands": [
        {"id": 1, "claim_token": "c1", "kind": "raw", "command": "say FluteMCLink sync test passed!",
         "action": None, "args": {}, "player": None, "require_online": False, "delay": 0,
         "expires_at": None, "attempt": 1},
        {"id": 2, "claim_token": "c2", "kind": "action", "command": None, "action": "message.broadcast",
         "args": {"text": "Command queue works!"}, "player": None, "require_online": False, "delay": 0,
         "expires_at": None, "attempt": 1},
        {"id": 3, "claim_token": "c3", "kind": "action", "command": None, "action": "teleport.somewhere",
         "args": {}, "player": None, "require_online": False, "delay": 0, "expires_at": None, "attempt": 1},
    ],
}

MENU = {"id": "root", "type": "page", "label": "Menu", "label_short": "Menu", "items": [
    {"id": "core.profile", "type": "page", "label": "Profile", "label_short": "Profile", "icon": "user", "items": [
        {"id": "core.profile.login", "type": "button", "label": "Sign in", "label_short": "Sign in",
         "icon": "key", "disabled": False, "action": {"type": "link_action"}}]},
]}


def envelope(data):
    return {"data": data, "meta": {}, "errors": []}


def error(code, message):
    return {"data": None, "meta": {}, "errors": [{"code": code, "message": message}]}


def signature_ok(method, target, headers, body_bytes):
    ts, sig, nonce = headers.get("X-Flute-Timestamp"), headers.get("X-Flute-Signature"), headers.get("X-Flute-Nonce")
    if not ts or not sig or not nonce or abs(int(time.time() * 1000) - int(ts)) > 60_000:
        return False
    key = K.encode()
    message = f"{ts}\n{method}\n{target}\n{hashlib.sha256(body_bytes).hexdigest()}\n{nonce}".encode()
    expected = "sha256=" + hmac.new(key, message, hashlib.sha256).hexdigest()
    return hmac.compare_digest(expected, sig)


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        print(f"[mock-cms] {fmt % args}", flush=True)

    def do_GET(self):
        if self.path == "/test/state":
            with state_lock:
                return self.reply(200, state)
        if self.path == "/test/health":
            return self.reply(200, {"status": "ok"})
        self.route("GET", b"")

    def do_POST(self):
        body = self.rfile.read(int(self.headers.get("Content-Length", 0)))
        if self.path == "/test/enqueue":
            with state_lock:
                state["pending_commands"].extend(json.loads(body))
            return self.reply(200, {"queued": True})
        self.route("POST", body)

    def route(self, method, body_bytes):
        if self.headers.get("Authorization") is not None:
            with state_lock:
                state["bearer_requests"] += 1
            return self.reply(401, error("unauthorized", "Bearer tokens are not accepted."), signed=False)
        if self.headers.get("X-Flute-Key") != KEY_ID:
            return self.reply(401, error("unauthorized", "Unknown key."), signed=False)
        if not signature_ok(method, self.path, self.headers, body_bytes):
            with state_lock:
                state["bad_signatures"] += 1
            return self.reply(401, error("invalid_signature", "Bad signature."))
        if self.headers.get("X-Flute-Signature"):
            with state_lock:
                state["signed_requests"] += 1

        body = json.loads(body_bytes) if body_bytes else {}
        url = urlsplit(self.path)
        path = url.path[len(BASE):] if url.path.startswith(BASE) else None

        if method == "POST" and path == "/sync":
            return self.sync(body)
        if method == "POST" and path == "/commands/ack":
            return self.ack(body.get("acks", []))
        if method == "POST" and path == "/events":
            with state_lock:
                state["events"].extend(body.get("events", []))
            return self.reply(200, envelope({"accepted": len(body.get("events", []))}))
        if method == "POST" and path == "/accounts/link":
            with state_lock:
                state["link_requests"].append(body)
            if body.get("code", "").upper() == "VALID123":
                return self.reply(200, envelope({"user_id": 5, "name": "testplayer42", "linked": True}))
            return self.reply(422, error("link_code_invalid", "Code unknown or expired."))
        if method == "POST" and path == "/accounts/login-url":
            return self.reply(200, envelope({"url": "http://mock/link/login/abc", "expires_at": "2030-01-01T00:00:00+00:00"}))
        if method == "GET" and path and path.startswith("/players/"):
            return self.reply(200, envelope({"linked": True, "user_id": 5, "balance": 12.5, "currency": "FC"}))
        if method == "GET" and path == "/menu":
            ident = parse_qs(url.query).get("identity", [""])[0]
            return self.reply(200, envelope({"enabled": True, "version": "v1", "root": MENU, "identity": ident}))
        if method == "POST" and path == "/menu/action":
            with state_lock:
                state["menu_actions"].append(body)
            return self.reply(200, envelope({"result": "ok", "message": "Done", "refresh": False,
                                             "open_url": {"url": "http://mock/link/login/abc", "mode": "hint"}}))
        self.reply(404, error("not_found", "No such endpoint."))

    def sync(self, body):
        with state_lock:
            state["sync_count"] += 1
            state["last_sync_body"] = body
            state["acks"].extend(body.get("acks", []))
            cmds, state["pending_commands"] = state["pending_commands"], []
        self.reply(200, envelope({
            "server_id": 1, "server_time": time.strftime("%Y-%m-%dT%H:%M:%S+00:00", time.gmtime()),
            "next_sync": 5, "maintenance": False, "commands": cmds, "data": {},
            "menu_enabled": True, "menu_version": "v1",
        }))

    def ack(self, acks):
        with state_lock:
            state["acks"].extend(acks)
        self.reply(200, envelope({"results": [{"id": a.get("id"), "status": a.get("status")} for a in acks]}))

    def reply(self, code, data, signed=True):
        payload = json.dumps(data).encode()
        nonce = self.headers.get("X-Flute-Nonce") if signed else None
        if nonce:
            body = payload.decode()
            digest = hashlib.sha256(payload).hexdigest()
            mac = hmac.new(K.encode(), f"response\n{nonce}\n{code}\n{digest}".encode(), hashlib.sha256).hexdigest()
            payload = json.dumps({"signed": body, "signature": "sha256=" + mac}).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)


if __name__ == "__main__":
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 18931
    print(f"[mock-cms] listening on :{port}", flush=True)
    HTTPServer(("0.0.0.0", port), Handler).serve_forever()
