# Public API

For Paper plugins that want to talk to the site through FluteMCLink. Compile against the FluteMCLink jar
(`compileOnly`) and add `softdepend: [FluteMCLink]` to your `plugin.yml`.

## Get the service

```java
FluteLinkAPI api = Bukkit.getServicesManager().load(FluteLinkAPI.class);
if (api == null) return;   // FluteMCLink not installed / not enabled yet
```

The service is registered even before `/flutelink setup`; methods then do nothing or fail as noted below.
Without `softdepend`, listen for `PluginEnableEvent` of `FluteMCLink` and load it then.

## `FluteLinkAPI`

| Method | Does |
|---|---|
| `boolean isConnected()` | `true` when the last sync succeeded. |
| `int serverId()` | Site server id from the last sync, `0` before it. |
| `void queueCommand(String command, UUID player, String name, boolean requireOnline)` | Runs a console command through the local queue, like a site command but never reported to the site. `requireOnline` holds it until that player is online. Saved in `queue.json` with `persistent-queue`. Dropped with a warning while the plugin is not configured. |
| `void sendEvent(String type, UUID player, String name, Map<String,Object> data)` | Adds an event to the next `/link/events` batch (fire-and-forget). Site modules receive it as `flute.gamelink.event`. Namespace your types: `myplugin.quest_done`. `player` may be null. Dropped while not configured. |
| `CompletableFuture<ChargeResult> chargeBalance(UUID player, double amount, String reason, String reference, String idempotencyKey)` | Charges the player's **site** balance (`/link/balance/charge`). Needs **Allow balance charge** for the server in the admin. |
| `void registerDataContributor(DataContributor c)` / `unregisterDataContributor(c)` | Adds per-player data to every sync. |
| `void forceSync()` | Starts a sync now (non-blocking). |

### `chargeBalance`

`ChargeResult(double charged, double balance, String currency)`. Runs off the main thread. Use one
`idempotencyKey` per purchase and reuse it on retries — the site then returns the first answer instead of
charging twice. Failures complete the future exceptionally with `com.flutemc.link.api.ApiException`
(possibly wrapped in `CompletionException`); branch on `code()`:
`insufficient_funds`, `not_linked`, `charge_disabled`, `purchases_blocked`, `idempotency_conflict`,
`too_many_requests`, `network_error`, `not_configured`. `retryable()` tells whether retrying makes sense.

```java
api.chargeBalance(p.getUniqueId(), 49.9, "Case: Dragon", "order-8812", "order-8812")
   .whenComplete((res, err) -> Bukkit.getScheduler().runTask(this, () -> {
       Throwable t = err instanceof CompletionException ? err.getCause() : err;
       if (t == null) giveCase(p);
       else if (t instanceof ApiException e) p.sendMessage("Payment failed: " + e.code());
   }));
```

## `DataContributor`

```java
public interface DataContributor {
    String namespace();                          // e.g. "com.example.ranks"
    Map<String, Object> contribute(Player p);    // null / empty → skipped
}
```

Called on the main thread for every online player while the sync body is built; the map goes to
`players[].extra.<namespace>`. Keep it cheap, keep the namespace stable. Exceptions are caught and logged
(that namespace is skipped for that player).

## Bukkit events

| Event | Fired | Accessors |
|---|---|---|
| `com.flutemc.link.event.FluteLinkSyncEvent` | main thread, after every successful sync | `commandsQueued()`, `maintenance()` |
| `com.flutemc.link.event.PlayerLinkedEvent` | main thread, after a successful `/link` | `player()`, `websiteUser()` (site account name) |

## Example

```java
public final class Ranks extends JavaPlugin implements Listener, DataContributor {
    @Override public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        FluteLinkAPI api = Bukkit.getServicesManager().load(FluteLinkAPI.class);
        if (api != null) api.registerDataContributor(this);
    }
    @Override public String namespace() { return "com.example.ranks"; }
    @Override public Map<String, Object> contribute(Player p) { return Map.of("prestige", prestige(p)); }

    @EventHandler public void onLinked(PlayerLinkedEvent e) {
        e.player().sendMessage("Linked to " + e.websiteUser());
    }
}
```

## Stability

`FluteLinkAPI`, `DataContributor`, `FluteLinkSyncEvent`, `PlayerLinkedEvent` and `ApiException` are
stable from 1.1.0: additions in minor versions, breaking changes only in a major one.
