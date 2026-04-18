# Public API for plugin developers

If you're building a Paper plugin and want to integrate with FluteMC
Link — adding per-player data to the sync payload, listening for sync
completions, queueing commands from your own shop, etc. — this is your
entry point.

You do **not** need to fork FluteMC Link.

---

## 1. Get the service

FluteMC Link registers itself in Bukkit's `ServicesManager` at startup.

```java
import com.flutemc.link.api.FluteLinkAPI;
import org.bukkit.Bukkit;

FluteLinkAPI api = Bukkit.getServicesManager().load(FluteLinkAPI.class);
if (api == null) {
    getLogger().warning("FluteMC Link not installed or not enabled yet");
    return;
}
```

### Getting notified when the API comes online

If your plugin loads before FluteMC Link, the service will be `null`.
Either declare `softdepend: [FluteMCLink]` in your `plugin.yml` to force
the load order, or listen for `PluginEnableEvent` and retry.

```java
@EventHandler
public void onEnable(PluginEnableEvent e) {
    if (!"FluteMCLink".equals(e.getPlugin().getName())) return;
    FluteLinkAPI api = Bukkit.getServicesManager().load(FluteLinkAPI.class);
    // ... register contributors, listeners, …
}
```

---

## 2. Public methods

### `boolean isConnected()`

`true` once the first sync after configuration has succeeded.

### `int serverId()`

The numeric id configured for this server. `0` when unconfigured.

### `void queueCommand(String command, String uuid, String name, boolean requireOnline)`

Adds a command to the local queue. The command executes on the main
thread, respects `commands-per-tick`, and goes through placeholder
resolution (`{player}`, `{uuid}`, …). Useful for in-game shops / raffles
that live outside the CMS.

```java
api.queueCommand(
    "lp user {player} parent add vip",
    player.getUniqueId().toString(),
    player.getName(),
    false                   // works on offline players
);
```

**Note:** commands queued via this API use negative ids and are **not**
reported back to the CMS `/commands/executed` endpoint. They exist
only on the plugin side.

### `void sendEvent(EventRequest event)`

Pushes an event object to the CMS `/event` endpoint. Fire-and-forget;
failures are logged at FINE level.

```java
import com.flutemc.link.api.dto.EventRequest;

api.sendEvent(new EventRequest(
    "custom.kill_streak",
    player.getUniqueId().toString(),
    player.getName(),
    Map.of("streak", 10)
));
```

### `void forceSync()`

Triggers an immediate sync cycle. Non-blocking. Use when you just
changed something on the CMS and want your effect visible without
waiting 30 seconds.

### `void registerDataContributor(DataContributor contributor)`
### `void unregisterDataContributor(DataContributor contributor)`

See [§ DataContributor SPI](#datacontributor-spi) below.

---

## 3. Events

Two Bukkit events are fired on the **main thread**.

### `FluteLinkSyncEvent`

Fired after every successful sync cycle.

```java
@EventHandler
public void onSync(FluteLinkSyncEvent e) {
    getLogger().info("Sync done. Queued: "
            + e.commandsQueued()
            + ", maintenance: " + e.maintenance());
}
```

Typical uses:
- Refresh caches that store CMS-derived data.
- Periodic "heartbeat" for a status scoreboard.
- Sanity-check: if no event fires for several minutes, your CMS is
  probably offline.

### `PlayerLinkedEvent`

Fired when `/flutelink link <code>` succeeds.

```java
@EventHandler
public void onLink(PlayerLinkedEvent e) {
    Player p = e.player();
    p.sendMessage("Your website account is now " + e.websiteUser());
    // Give reward, log to db, etc.
}
```

---

## 4. DataContributor SPI

Extension point to add arbitrary per-player data to the sync payload
without touching the plugin source.

```java
import com.flutemc.link.spi.DataContributor;
import org.bukkit.entity.Player;

import java.util.LinkedHashMap;
import java.util.Map;

public final class RanksContributor implements DataContributor {
    @Override
    public String namespace() {
        // Reverse-DNS avoids collisions with other plugins.
        return "com.example.ranks";
    }

    @Override
    public Map<String, Object> contribute(Player p) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("prestige", PrestigeService.level(p));
        out.put("kdr",      StatsService.kdr(p));
        return out;
    }
}
```

Register it once at enable-time:

```java
api.registerDataContributor(new RanksContributor());
```

The CMS receives, for each player:

```json
{
  "players": [
    {
      "uuid": "…",
      "name": "Steve",
      "data": {
        "com.example.ranks": {
          "prestige": 3,
          "kdr": 1.42
        }
      }
    }
  ]
}
```

### Rules

- **Called on the main thread**, right before the snapshot is
  serialised. Cheap, deterministic work only — cache expensive lookups
  inside your contributor.
- **Return `null` or empty map** to skip the player (e.g. for players
  who don't have your module enabled).
- **Don't throw.** Exceptions are caught and logged, but they still
  interrupt the snapshot for that player. Prefer returning empty data.
- **Namespace must be a stable string.** Changing it breaks the CMS's
  ability to correlate historical data.

---

## 5. Full minimal plugin example

```java
package com.example.myplugin;

import com.flutemc.link.api.FluteLinkAPI;
import com.flutemc.link.event.FluteLinkSyncEvent;
import com.flutemc.link.event.PlayerLinkedEvent;
import com.flutemc.link.spi.DataContributor;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.LinkedHashMap;
import java.util.Map;

public final class MyPlugin extends JavaPlugin implements Listener, DataContributor {

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
        tryAttach();
    }

    @EventHandler
    public void onFlutePluginReady(PluginEnableEvent e) {
        if ("FluteMCLink".equals(e.getPlugin().getName())) tryAttach();
    }

    private void tryAttach() {
        FluteLinkAPI api = Bukkit.getServicesManager().load(FluteLinkAPI.class);
        if (api == null) return;
        api.registerDataContributor(this);
        getLogger().info("Registered DataContributor with FluteMC Link");
    }

    @EventHandler
    public void onSync(FluteLinkSyncEvent e) {
        if (e.commandsQueued() > 0) {
            getLogger().fine("CMS just queued " + e.commandsQueued() + " command(s)");
        }
    }

    @EventHandler
    public void onLinked(PlayerLinkedEvent e) {
        e.player().sendMessage("Welcome, linked user " + e.websiteUser() + "!");
    }

    // DataContributor
    @Override public String namespace() { return "com.example.myplugin"; }
    @Override public Map<String, Object> contribute(Player p) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("my_score", p.getLevel() * 100);
        return out;
    }
}
```

---

## 6. Versioning contract

`FluteLinkAPI`, `DataContributor`, `FluteLinkSyncEvent` and
`PlayerLinkedEvent` are considered **stable** as of 1.0.0. Additive
changes (new methods with default implementations, new events) will
land in minor versions. Breaking changes will only happen on a major
version bump and will be documented in `CHANGELOG.md`.
