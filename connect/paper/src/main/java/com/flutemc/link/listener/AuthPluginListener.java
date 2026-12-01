package com.flutemc.link.listener;

import com.flutemc.link.service.AuthGate;
import com.flutemc.link.service.EventBuffer;
import com.flutemc.link.task.SyncTask;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.util.Map;

/**
 * Releases a player from {@link AuthGate} when the auth plugin logs them in, and only then sends the
 * {@code player.join} the site did not get on join. Registered by reflection so the plugin builds and
 * runs without AuthMe / nLogin. (LimboAuth lives on the Velocity proxy: backends only ever see players
 * that already logged in, so there is nothing to hook here.)
 */
public final class AuthPluginListener implements Listener {

    /** plugin name → its "player logged in" event; both events expose {@code getPlayer()}. */
    private static final Map<String, String> EVENTS = Map.of(
            "AuthMe", "fr.xephi.authme.events.LoginEvent",
            "nLogin", "com.nickuc.login.api.event.bukkit.auth.AuthenticateEvent");

    private final AuthGate gate;
    private final EventBuffer events;
    private final SyncTask syncTask;

    private AuthPluginListener(AuthGate gate, EventBuffer events, SyncTask syncTask) {
        this.gate = gate;
        this.events = events;
        this.syncTask = syncTask;
    }

    /** @return the registered listener, or null when no supported auth plugin is installed. */
    @SuppressWarnings("unchecked")
    public static AuthPluginListener register(Plugin plugin, AuthGate gate, EventBuffer events, SyncTask syncTask) {
        AuthPluginListener listener = null;
        for (var e : EVENTS.entrySet()) {
            if (Bukkit.getPluginManager().getPlugin(e.getKey()) == null) continue;
            try {
                Class<? extends Event> cls = (Class<? extends Event>) Class.forName(e.getValue());
                if (listener == null) listener = new AuthPluginListener(gate, events, syncTask);
                AuthPluginListener l = listener;
                Bukkit.getPluginManager().registerEvent(cls, l, EventPriority.MONITOR,
                        (ignored, event) -> l.handle(event), plugin, true);
                plugin.getLogger().info(e.getKey() + " found: players are reported after they log in.");
            } catch (ClassNotFoundException | ClassCastException ex) {
                plugin.getLogger().warning(e.getKey() + " is installed but " + e.getValue() + " is missing.");
            }
        }
        return listener;
    }

    private void handle(Event event) {
        Player p;
        try {
            p = (Player) event.getClass().getMethod("getPlayer").invoke(event);
        } catch (ReflectiveOperationException | ClassCastException e) {
            return;
        }
        if (p != null && gate.login(p.getUniqueId())) {
            events.add("player.join", p.getUniqueId(), p.getName(), Map.of());
            syncTask.requestEarlySync();
        }
    }
}
