# Configuration reference

Every key in `plugins/FluteMCLink/config.yml`, what it does, the default,
and when you'd want to change it.

---

## Core connection

| Key           | Default | What it means |
|---------------|---------|---------------|
| `web-url`     | `""`    | Base URL of your CMS. `https://example.com` — no trailing slash. |
| `token`       | `""`    | Long random string issued by the CMS when you added the server record. 16+ chars required. |
| `server-id`   | `0`     | Numeric id of your server in the CMS `servers` table. Must be > 0 or the plugin refuses to start. |

Run `/flutelink setup <url> <server-id> <token>` to fill these without
hand-editing.

---

## Networking

| Key                    | Default | Notes |
|------------------------|---------|-------|
| `sync-interval`        | `30`    | Seconds between sync cycles. Lower = more responsive (but more CMS load). Min 5. |
| `commands-per-tick`    | `5`     | Max commands dispatched per server tick (20 ticks = 1 second). Raise if you have huge shop deliveries and lag isn't a concern. |
| `http.connect-timeout` | `10`    | Seconds. |
| `http.read-timeout`    | `15`    | Seconds. |
| `http.call-timeout`    | `20`    | Seconds. Total upper bound per call. |
| `hmac-enabled`         | `true`  | Sign request bodies with HMAC-SHA256. **Leave this on.** Your CMS must verify the `X-Server-Signature` header. |
| `persistent-queue`     | `true`  | Keep pending commands in `plugins/FluteMCLink/queue.json` across restarts. |
| `max-queue-size`       | `10000` | Ceiling on in-memory pending commands; excess is dropped with a warning. |

---

## Migration knobs

Use these when pointing at a CMS that uses a different endpoint layout
(AzLink, Tebex, NamelessMC, custom backend). See
[MIGRATION.md](MIGRATION.md) for ready-made snippets.

### `api-paths`

Override the URL suffix of each endpoint. `{id}` is replaced with
`server-id` at request time.

```yaml
api-paths:
  sync:              "/api/minecraft/servers/{id}/sync"
  commands-executed: "/api/minecraft/servers/{id}/commands/executed"
  link:              "/api/minecraft/servers/{id}/link"
  ban:               "/api/minecraft/servers/{id}/ban"
  event:             "/api/minecraft/servers/{id}/event"
```

### `placeholder-style`

Which wrapper the plugin recognises in CMS-sent commands.

```yaml
placeholder-style: curly   # {player}, {uuid}  (default, Tebex)
# or
placeholder-style: percent # %player%, %uuid%  (AzLink / PlaceholderAPI)
```

---

## Integrations

Each bridge auto-detects its target plugin. The flags below let you
disable attachment even if the plugin is installed.

```yaml
integrations:
  economy: true        # Vault — read balances, apply deltas
  luckperms: true      # LuckPerms — player groups in sync
  skinsrestorer: true  # SkinsRestorer — skin texture value+signature
  litebans: true       # LiteBans — detected for status display
  essentials: true     # EssentialsX — mute/jail state
```

See [INTEGRATIONS.md](INTEGRATIONS.md) for what each one actually does
on the wire.

---

## Feature flags

```yaml
metrics-enabled: true    # Include TPS/RAM/player list in every sync.
push-chat-events: false  # POST /event with type=player_chat on chat messages.
                         # Off by default — verbose on busy servers.
push-bans: true          # Push local bans to /ban endpoint.
track-playtime: true     # Read PLAY_ONE_MINUTE statistic for each player.
```

---

## Debug

```yaml
debug: false             # Log every request and response body to console.
                         # Turn on when the CMS-side logs show nothing and
                         # you need to see what the plugin is actually sending.
```

Remember to turn `debug` off again in production — it writes a LOT of
lines per sync cycle.

---

## Example: AzLink-compatible config

```yaml
web-url: "https://your-azuriom.example.com"
token:   "<AzLink site key>"
server-id: 1

hmac-enabled: false            # AzLink doesn't sign
placeholder-style: percent     # AzLink uses %player%

api-paths:
  sync:              "/api/azlink/"
  commands-executed: "/api/azlink/"
  link:              "/api/azlink/user/verify"
  ban:               "/api/azlink/ban"
  event:             "/api/azlink/event"

integrations:
  economy: true
  luckperms: false
  skinsrestorer: false
```

---

## Applying changes

Every change requires either:

1. `/flutelink reload` in-game / console. Services restart immediately
   without a server restart. **Preferred.**
2. Full server restart.

Hot-reload is safe — the plugin stops its tasks, closes HTTP connections,
persists the queue to disk, then re-reads config and starts over.

---

## What's intentionally NOT configurable

- **Command name** (`/flutelink`). Add a Bukkit alias in the server's
  own `commands.yml` if you want `/fl`.
- **Private key algorithm** — HMAC-SHA256 is the only option. Mismatched
  algorithms are a foot-gun; we pick the secure default.
- **JSON → XML / protobuf** — no. JSON is fast enough and the CMS side
  reads it natively.
- **Sync interval below 5 seconds**. That would flood the CMS and buys
  you nothing over event-driven sync (which fires on join/quit).
