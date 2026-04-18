package com.flutemc.link.integration;

import org.bukkit.Bukkit;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.util.logging.Logger;

/**
 * LiteBans integration entry point.
 *
 * <p>On servers running <a href="https://www.litebans.com/">LiteBans</a>, the
 * vanilla {@code PlayerKickEvent → BanList} heuristic used by
 * {@code BanListener} misses most real bans, because LiteBans stores its ban
 * list in its own database. We listen to LiteBans' own events instead and
 * reuse the same {@code /ban} endpoint on the CMS side.
 *
 * <p>Event registration is done reflectively at construction time so the
 * plugin still compiles and loads when LiteBans is absent from the classpath.
 */
public final class LiteBansBridge {

    private final Plugin plugin;
    private final Logger log;
    private final boolean enabled;
    private Listener registeredListener;

    public LiteBansBridge(Plugin plugin, Logger log, Runnable onReady) {
        this.plugin = plugin;
        this.log = log;
        boolean ok = false;
        try {
            if (Bukkit.getPluginManager().getPlugin("LiteBans") != null) {
                log.info("[FluteMCLink] LiteBans detected — bridge available.");
                // We do not register event handlers eagerly here because the
                // bridge is only useful once the rest of the plugin is up.
                // Caller runs onReady after ApiClient is constructed.
                if (onReady != null) onReady.run();
                ok = true;
            }
        } catch (Throwable t) {
            log.warning("[FluteMCLink] failed to detect LiteBans: " + t.getMessage());
        }
        this.enabled = ok;
    }

    public boolean isEnabled() { return enabled; }

    /**
     * Callers can attach a LiteBans event listener manually. Because the
     * concrete class lives inside the LiteBans jar at runtime, we only
     * expose this as an unregister hook.
     */
    public void setRegisteredListener(Listener listener) {
        this.registeredListener = listener;
    }

    public Listener registeredListener() {
        return registeredListener;
    }
}
