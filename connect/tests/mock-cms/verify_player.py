"""
Checks the mock site's record of the bot test (bot.js): acks of the player commands and the death event.
usage: verify_player.py <mock-url> <timeout-seconds>
"""

import json
import sys
import time
import urllib.request

MOCK_URL = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:18931"
TIMEOUT = int(sys.argv[2]) if len(sys.argv) > 2 else 60
EXPECTED = {101, 102, 103, 104, 105, 106, 107, 108}


def get_state():
    with urllib.request.urlopen(f"{MOCK_URL}/test/state", timeout=5) as resp:
        return json.loads(resp.read())


def main():
    deadline = time.time() + TIMEOUT
    st, acks = None, {}
    while time.time() < deadline:
        st = get_state()
        acks = {a["id"]: a for a in st["acks"]}
        if EXPECTED <= set(acks) and any(e["type"] == "player.death" for e in st["events"]):
            break
        time.sleep(3)
    caps = ((st.get("last_sync_body") or {}).get("platform") or {}).get("capabilities") or {}
    deaths = [e for e in st["events"] if e["type"] == "player.death"]
    joins = [e for e in st["events"] if e["type"] == "player.join"]

    def ack(i):
        return acks.get(i, {})

    checks = [
        ("capabilities list minecraft.item.give", "minecraft.item.give" in caps.get("actions", []), caps.get("actions")),
        ("give that fits: done", ack(101).get("status") == "done", ack(101)),
        ("unknown item: failed invalid_args", (ack(102).get("status"), ack(102).get("reason")) == ("failed", "invalid_args"), ack(102)),
        ("message.player: done", ack(103).get("status") == "done", ack(103)),
        ("give that does not fit: deferred inventory_full, retry_in 60",
         (ack(104).get("status"), ack(104).get("reason"), ack(104).get("retry_in")) == ("deferred", "inventory_full", 60), ack(104)),
        ("give with components: done", ack(105).get("status") == "done", ack(105)),
        ("more than 100 stacks: failed invalid_args", (ack(106).get("status"), ack(106).get("reason")) == ("failed", "invalid_args"), ack(106)),
        ("raw kill: done", ack(107).get("status") == "done", ack(107)),
        ("player.kick: done", ack(108).get("status") == "done", ack(108)),
        ("/link reached the site", any(r.get("code") == "VALID123" for r in st.get("link_requests", [])), st.get("link_requests")),
        ("menu click posted a menu action", any(a.get("item_id") == "core.profile.login" for a in st.get("menu_actions", [])), st.get("menu_actions")),
        ("player.join event with an id", bool(joins) and bool(joins[0].get("id")), joins[:1]),
        ("player.death event without an attacker", bool(deaths) and "attacker" not in deaths[0]["data"]
         and deaths[0]["data"].get("weapon") == "" and deaths[0]["data"].get("headshot") is False, deaths[:1]),
    ]
    ok = True
    for name, passed, detail in checks:
        print(f"[{'PASS' if passed else 'FAIL'}] {name} — {detail}", flush=True)
        ok = ok and passed
    if not ok:
        sys.exit(1)
    print("All player checks passed!", flush=True)


if __name__ == "__main__":
    main()
