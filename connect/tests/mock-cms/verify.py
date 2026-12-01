"""
Asserts what the plugin did against the mock site (GET /test/state).
usage: verify.py <mock-url> <timeout-seconds>
"""

import json
import sys
import time
import urllib.request

MOCK_URL = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8888"
TIMEOUT = int(sys.argv[2]) if len(sys.argv) > 2 else 120


def get_state():
    with urllib.request.urlopen(f"{MOCK_URL}/test/state", timeout=5) as resp:
        return json.loads(resp.read())


def acks_by_id(st):
    out = {}
    for a in st["acks"]:
        out[a["id"]] = a
    return out


def main():
    deadline = time.time() + TIMEOUT
    st = None
    while time.time() < deadline:
        try:
            st = get_state()
            if len(acks_by_id(st)) >= 3 and st["sync_count"] >= 2:
                break
        except Exception:
            pass
        time.sleep(3)
    if st is None:
        print("FAIL: could not reach the mock site", flush=True)
        sys.exit(1)

    body = st.get("last_sync_body") or {}
    platform = body.get("platform") or {}
    caps = platform.get("capabilities") or {}
    acks = acks_by_id(st)
    checks = [
        ("sync received", st["sync_count"] >= 2, st["sync_count"]),
        ("platform.game = minecraft", platform.get("game") == "minecraft", platform.get("game")),
        ("platform.plugin names the plugin", str(platform.get("plugin", "")).startswith("FluteMCLink/"), platform.get("plugin")),
        ("capabilities.actions has raw", "raw" in caps.get("actions", []), caps.get("actions")),
        ("capabilities.menu is the chest renderer", (caps.get("menu") or {}).get("max_items_per_page") == 28, caps.get("menu")),
        ("full player list", body.get("full") is True and isinstance(body.get("players"), list), body.get("full")),
        ("metrics.tps", isinstance((body.get("metrics") or {}).get("tps"), (int, float)), body.get("metrics")),
        ("requests are signed, none refused", st["signed_requests"] > 0 and st["bad_signatures"] == 0,
         (st["signed_requests"], st["bad_signatures"])),
        ("the token never on the wire", st["bearer_requests"] == 0, st["bearer_requests"]),
        ("raw command acked done with its claim token", acks.get(1, {}).get("status") == "done"
         and acks.get(1, {}).get("claim_token") == "c1", acks.get(1)),
        ("action acked done", acks.get(2, {}).get("status") == "done", acks.get(2)),
        ("unknown action acked failed: unsupported_action", acks.get(3, {}).get("status") == "failed"
         and acks.get(3, {}).get("reason") == "unsupported_action", acks.get(3)),
    ]
    ok = True
    for name, passed, detail in checks:
        print(f"[{'PASS' if passed else 'FAIL'}] {name} — {detail}", flush=True)
        ok = ok and passed
    if not ok:
        print(json.dumps(st, indent=2, default=str), flush=True)
        sys.exit(1)
    print("All checks passed!", flush=True)


if __name__ == "__main__":
    main()
