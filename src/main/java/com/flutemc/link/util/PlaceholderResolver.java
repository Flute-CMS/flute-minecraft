package com.flutemc.link.util;

import com.flutemc.link.queue.PendingCommand;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.PluginManager;

import java.util.UUID;

/**
 * Expands CMS-side placeholders in a command string before dispatch.
 *
 * <p>Supported literals (wrapper configurable — see {@link PlaceholderStyle}):
 * <ul>
 *   <li>{@code player}  → player name</li>
 *   <li>{@code name}    → player name</li>
 *   <li>{@code uuid}    → player uuid (or empty)</li>
 *   <li>{@code id}      → CMS command id</li>
 * </ul>
 *
 * <p>If PlaceholderAPI is installed, its placeholders (<code>%vault_eco_balance%</code>
 * etc.) are resolved against the target player after literals are substituted.
 */
public final class PlaceholderResolver {

    private static volatile Boolean papiAvailable;

    private final PlaceholderStyle style;

    public PlaceholderResolver(PlaceholderStyle style) {
        this.style = style;
    }

    public String apply(PendingCommand cmd) {
        String name = cmd.playerName() == null ? "" : cmd.playerName();
        String uuid = cmd.playerUuid() == null ? "" : cmd.playerUuid();

        String out = cmd.command();
        out = out.replace(style.token("player"), name);
        out = out.replace(style.token("name"), name);
        out = out.replace(style.token("uuid"), uuid);
        out = out.replace(style.token("id"), Long.toString(cmd.id()));

        if (isPapiAvailable()) {
            OfflinePlayer target = resolvePlayer(uuid, name);
            if (target != null) {
                out = PlaceholderApiBridge.setPlaceholders(target, out);
            }
        }
        return out;
    }

    private static OfflinePlayer resolvePlayer(String uuid, String name) {
        if (uuid != null && !uuid.isEmpty()) {
            try {
                Player online = Bukkit.getPlayer(UUID.fromString(uuid));
                if (online != null) return online;
                return Bukkit.getOfflinePlayer(UUID.fromString(uuid));
            } catch (IllegalArgumentException ignored) {
                // bad UUID — fall through to name lookup
            }
        }
        if (name != null && !name.isEmpty()) {
            Player online = Bukkit.getPlayerExact(name);
            if (online != null) return online;
            @SuppressWarnings("deprecation")
            OfflinePlayer offline = Bukkit.getOfflinePlayer(name);
            return offline;
        }
        return null;
    }

    private static boolean isPapiAvailable() {
        Boolean cached = papiAvailable;
        if (cached != null) return cached;
        PluginManager pm = Bukkit.getPluginManager();
        boolean v = pm.getPlugin("PlaceholderAPI") != null
                && pm.isPluginEnabled("PlaceholderAPI");
        papiAvailable = v;
        return v;
    }
}
