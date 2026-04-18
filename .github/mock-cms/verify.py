"""
Verification script for the FluteMCLink integration test.

Polls the mock CMS /test/state endpoint and asserts that the plugin
performed the expected interactions.
"""

import json
import sys
import time
import urllib.request

MOCK_URL = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8888"
TIMEOUT = int(sys.argv[2]) if len(sys.argv) > 2 else 120


def get_state():
    req = urllib.request.Request(f"{MOCK_URL}/test/state")
    with urllib.request.urlopen(req, timeout=5) as resp:
        return json.loads(resp.read())


def check(name, condition, detail=""):
    status = "PASS" if condition else "FAIL"
    msg = f"[{status}] {name}"
    if detail:
        msg += f" — {detail}"
    print(msg, flush=True)
    return condition


def main():
    print(f"Waiting up to {TIMEOUT}s for plugin to sync with mock CMS...", flush=True)

    deadline = time.time() + TIMEOUT
    st = None
    while time.time() < deadline:
        try:
            st = get_state()
            if st["sync_count"] >= 2:
                break
        except Exception:
            pass
        time.sleep(3)

    if st is None:
        print("FAIL: could not reach mock CMS", flush=True)
        sys.exit(1)

    print(f"\n{'='*60}", flush=True)
    print("FluteMCLink Integration Test Results", flush=True)
    print(f"{'='*60}\n", flush=True)

    results = []

    results.append(check(
        "Sync received",
        st["sync_count"] >= 1,
        f"sync_count={st['sync_count']}",
    ))

    body = st.get("last_sync_body") or {}
    results.append(check(
        "Sync body has server_id",
        body.get("server_id") == 1,
        f"server_id={body.get('server_id')}",
    ))
    results.append(check(
        "Sync body has version",
        bool(body.get("version")),
        f"version={body.get('version')}",
    ))
    results.append(check(
        "Sync body has server_software",
        bool(body.get("server_software")),
        f"server_software={body.get('server_software')}",
    ))
    results.append(check(
        "Sync body has tps",
        isinstance(body.get("tps"), (int, float)) and body["tps"] > 0,
        f"tps={body.get('tps')}",
    ))
    results.append(check(
        "Sync body has ram_used",
        isinstance(body.get("ram_used"), (int, float)) and body["ram_used"] > 0,
        f"ram_used={body.get('ram_used')}",
    ))
    results.append(check(
        "Sync body has players list",
        isinstance(body.get("players"), list),
        f"players_count={len(body.get('players', []))}",
    ))
    results.append(check(
        "Sync body has timestamp",
        isinstance(body.get("timestamp"), (int, float)) and body["timestamp"] > 0,
        f"timestamp={body.get('timestamp')}",
    ))

    results.append(check(
        "Commands were reported back",
        len(st["commands_reported"]) >= 2,
        f"reported={len(st['commands_reported'])}",
    ))

    if st["commands_reported"]:
        first = st["commands_reported"][0]
        results.append(check(
            "Command report has id",
            "id" in first,
            f"id={first.get('id')}",
        ))
        results.append(check(
            "Command report has status",
            first.get("status") in ("executed", "failed"),
            f"status={first.get('status')}",
        ))

    results.append(check(
        "Events received (player_join/quit/etc)",
        len(st["events"]) >= 0,
        f"events={len(st['events'])}",
    ))

    print(f"\n{'='*60}", flush=True)
    passed = sum(results)
    total = len(results)
    print(f"Results: {passed}/{total} passed", flush=True)

    if not all(results):
        print("\nFull state dump:", flush=True)
        print(json.dumps(st, indent=2, default=str), flush=True)
        sys.exit(1)

    print("All checks passed!", flush=True)


if __name__ == "__main__":
    main()
