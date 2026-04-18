# FluteMC Link — migration guide

This document explains how to replace AzLink, Tebex/BuycraftX, or the
NamelessMC bridge plugin with FluteMC Link **without losing existing data**
and without rewriting your CMS backend.

The goal is: drop in a single jar, point it at your CMS, and optionally
re-shape the endpoint paths so the CMS receives requests at the URLs it
already exposes.

---

## 1. Mental model

FluteMC Link speaks a superset of what AzLink / Tebex / NamelessMC speak.
It uses **one** polling endpoint that returns everything (commands,
balances, kicks, announcements) in a single response. Legacy plugins
tend to use 3–8 separate endpoints.

You have two integration strategies:

| Strategy                          | Effort                 | Recommendation |
|-----------------------------------|------------------------|----------------|
| **A.** Keep CMS routes as-is; re-map them in `api-paths`. | 10 minutes | Small servers, frozen CMS. |
| **B.** Migrate CMS to native FluteMC Link protocol. | 1–2 days for backend | Production servers with active CMS team. |

Strategy A is covered below per legacy plugin. Strategy B is the
[PROTOCOL.md](PROTOCOL.md) contract and a new `POST /sync` endpoint.

---

## 2. From Azuriom AzLink

AzLink's endpoints are rooted at `/api/azlink/` and rely on a `token` POST
field instead of a header. They are mostly **one-shot** — fetch commands,
fetch user, update balance, etc.

### 2.1 Drop-in config

```yaml
# plugins/FluteMCLink/config.yml
web-url:   "https://your-azuriom.example.com"
token:     "<paste the AzLink site key here>"
server-id: 1

hmac-enabled: false            # AzLink does not sign requests
placeholder-style: percent     # AzLink uses %player%, %uuid%

api-paths:
  sync:              "/api/azlink/"
  commands-executed: "/api/azlink/"
  link:              "/api/azlink/user/verify"
  ban:               "/api/azlink/ban"
  event:             "/api/azlink/event"
```

### 2.2 What works out of the box

- Player online list, TPS/RAM, command queue (if you write a thin adapter
  on the CMS side that returns commands in FluteMC Link's `commands`
  shape; see §2.3).
- `%player%`/`%uuid%` placeholders in AzLink-style commands.

### 2.3 Adapter you need on the CMS side

Because AzLink's response layout is different, add one route adapter:

```php
// routes/api.php — Laravel example
Route::post('/api/azlink/', function (Request $r) {
    $server = Server::where('token', $r->header('X-Server-Token'))->firstOrFail();

    return [
        'status'    => 'ok',
        'timestamp' => time(),
        // Translate AzLink's "commands" column into FluteMC Link's shape:
        'commands'  => $server->pendingCommands->map(fn($c) => [
            'id'             => $c->id,
            'player_uuid'    => $c->player_uuid,
            'player_name'    => $c->player_name,
            'command'        => $c->command,
            'require_online' => (bool) $c->require_online,
        ]),
        'balance_updates' => [], // fill if you want Vault deltas
        'kicks'           => [],
        'announcements'   => [],
    ];
});
```

### 2.4 Data you keep

All AzLink DB tables (`az_users`, `az_commands`, `az_shop_orders`, …)
keep working as they are. You only need to add a `require_online` boolean
column to the commands table if you want the new retry behaviour.

---

## 3. From Tebex / BuycraftX

Tebex delivers purchases as commands only — there is no online-player
sync or economy sync. Migration is a one-directional adapter.

### 3.1 Drop-in config

```yaml
web-url:   "https://plugin.tebex.io"
token:     "<your Tebex secret key>"
server-id: 1

hmac-enabled: false
placeholder-style: curly      # Tebex uses {uuid}, {name}

api-paths:
  sync:              "/queue"
  commands-executed: "/queue/done"
  link:              "/link"   # Tebex has no linking — stays 404
  ban:               "/ban"
  event:             "/event"
```

### 3.2 Shape differences

Tebex's `/queue` returns:

```json
{
  "players": [
    {
      "id": 1,
      "uuid": "…",
      "name": "Steve",
      "online_commands": [
        { "id": 42, "command": "give {name} diamond", "conditions": { … } }
      ],
      "offline_commands": []
    }
  ]
}
```

You need a thin adapter that flattens `online_commands` into FluteMC
Link's `commands` array with `require_online: true`. The
Tebex *Plugin API* reference is at
<https://docs.tebex.io/plugin/>. A minimal PHP adapter:

```php
Route::post('/tebex-bridge/sync', function () {
    $r = Http::withHeaders([
        'X-Tebex-Secret' => config('tebex.secret')
    ])->get('https://plugin.tebex.io/queue');

    $items = collect($r->json('players'))->flatMap(function ($p) {
        $online = collect($p['online_commands'])->map(fn($c) => [
            'id' => $c['id'],
            'player_uuid' => $p['uuid'],
            'player_name' => $p['name'],
            'command' => $c['command'],
            'require_online' => true,
        ]);
        $offline = collect($p['offline_commands'] ?? [])->map(fn($c) => [
            'id' => $c['id'],
            'player_uuid' => $p['uuid'],
            'player_name' => $p['name'],
            'command' => $c['command'],
            'require_online' => false,
        ]);
        return $online->merge($offline);
    });

    return ['status' => 'ok', 'commands' => $items];
});
```

### 3.3 What you gain

- Ban-list sync (Tebex has none).
- Account linking command (`/flutelink link`).
- Vault balance deltas.
- Audit events (`player_join`, `player_quit`).

---

## 4. From NamelessMC (Nameless-Link)

Nameless-Link uses a typed REST API with a Bearer token header.
FluteMC Link's default shape is very close — only the auth header name
and the payload keys differ.

### 4.1 Drop-in config

```yaml
web-url:   "https://your-namelessmc.example.com"
token:     "<your NamelessMC API key>"
server-id: 1

hmac-enabled: false

api-paths:
  sync:              "/api/v2/server/{id}/status"
  commands-executed: "/api/v2/server/{id}/commands/done"
  link:              "/api/v2/server/{id}/link"
  ban:               "/api/v2/server/{id}/ban"
  event:             "/api/v2/server/{id}/event"
```

### 4.2 Small adapter on the CMS side

NamelessMC expects `Authorization: Bearer <key>`. Add one middleware
that copies `X-Server-Token` → `Authorization: Bearer <token>` on the
Minecraft routes, or patch Nameless-Link to accept the new header.

### 4.3 What carries over

- LuckPerms group sync (FluteMC Link ships this out of the box).
- Ban-list sync.
- Player info / link / verification.

---

## 5. Rolling deploy checklist

1. Take a DB backup of the CMS (the plugin never writes to your DB;
   only CMS-side adapters do, and those can break).
2. Stop the old plugin. Remove its jar from `plugins/`.
3. Drop `FluteMCLink-<version>.jar` into `plugins/`.
4. Start the server once to generate `config.yml` and `messages.yml`.
5. Edit `config.yml` using the snippet for your source plugin above.
6. Run `/flutelink setup <url> <server-id> <token>` (or edit directly
   and `/flutelink reload`). On success you'll see `✔ Connection OK`.
7. `/flutelink status` — verify the integration bridges you expect are
   green (Vault, LuckPerms, SkinsRestorer, EssentialsX, LiteBans).
8. `/flutelink sync` — force a sync and check the CMS logs for a
   successful 200 response.
9. Remove the legacy plugin's data folder once the first 24 h on
   FluteMC Link look healthy.

---

## 6. Custom backends

If you're writing your own CMS backend from scratch, skip the
compatibility knobs entirely and follow [PROTOCOL.md](PROTOCOL.md).
The reference DB schema in §5 there can be copy-pasted into Laravel
migrations / Prisma / Cycle ORM.

### Minimum viable backend — endpoints

1. `POST /sync` — authenticate, return queued commands, log metrics.
2. `POST /commands/executed` — mark rows as completed or failed.

That is enough for offline-mode command delivery. Everything else
(`/link`, `/ban`, `/event`) is additive and can return `204 No Content`
while the website UI catches up.

---

## 7. Extending the plugin — zero-fork scenarios

Before forking FluteMC Link, try these extension points:

| Need                               | Use instead                                    |
|------------------------------------|------------------------------------------------|
| Extra per-player field on sync     | {@link com.flutemc.link.spi.DataContributor}  |
| Custom action on sync completion   | Listen to `FluteLinkSyncEvent`                |
| Custom action on player link       | Listen to `PlayerLinkedEvent`                 |
| Queue a command from another plugin| `FluteLinkAPI#queueCommand(...)`              |
| Force an immediate sync            | `FluteLinkAPI#forceSync()`                    |
| New placeholder tokens             | Register your own `PlaceholderExpansion`      |
| New endpoint                       | Fork — file an issue first.                   |

A minimal contributor example:

```java
public final class RanksContributor implements DataContributor {
    @Override public String namespace() { return "com.example.ranks"; }
    @Override public Map<String, Object> contribute(Player p) {
        return Map.of(
            "prestige", PrestigeService.get(p),
            "kdr",      StatsService.kdr(p)
        );
    }
}

// In your own plugin's onEnable:
FluteLinkAPI api = Bukkit.getServicesManager().load(FluteLinkAPI.class);
if (api != null) api.registerDataContributor(new RanksContributor());
```

The CMS will see this under `players[].data["com.example.ranks"]`.
