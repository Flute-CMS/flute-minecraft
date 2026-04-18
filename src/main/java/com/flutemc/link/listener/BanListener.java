package com.flutemc.link.listener;

import com.flutemc.link.api.ApiClient;
import com.flutemc.link.api.dto.BanReport;
import org.bukkit.BanEntry;
import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.plugin.Plugin;

import java.util.UUID;
import java.util.logging.Level;

/**
 * Watches the local {@link BanList} for ban operations triggered by operators
 * (console commands, plugins, admin GUIs) and pushes each change to the CMS so
 * the website ban list stays in lockstep.
 *
 * Bukkit does not expose a dedicated BanEvent — the closest signal is a
 * {@link PlayerKickEvent} with a banned reason. We therefore rely on the kick
 * event plus a BanList lookup right after. Plugins / commands that bypass the
 * kick event (e.g. offline bans) will not be pushed until the next manual
 * sync.
 */
public final class BanListener implements Listener {

    private final Plugin plugin;
    private final ApiClient api;

    public BanListener(Plugin plugin, ApiClient api) {
        this.plugin = plugin;
        this.api = api;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKick(PlayerKickEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        String name = event.getPlayer().getName();

        @SuppressWarnings("deprecation")
        BanList bl = Bukkit.getBanList(BanList.Type.NAME);
        BanEntry entry = bl.getBanEntry(name);
        if (entry == null) return;

        Long expires = entry.getExpiration() == null
                ? null
                : entry.getExpiration().toInstant().getEpochSecond();

        BanReport report = BanReport.ban(
                uuid.toString(),
                name,
                entry.getReason(),
                entry.getSource(),
                expires
        );
        reportAsync(report);
    }

    /**
     * Allows operators to explicitly trigger an unban notification via the
     * plugin — the regular unban command has no event hook.
     */
    public void reportUnban(OfflinePlayer player, String by) {
        reportAsync(BanReport.unban(
                player.getUniqueId().toString(),
                player.getName() == null ? "?" : player.getName(),
                by
        ));
    }

    private void reportAsync(BanReport report) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                api.reportBan(report);
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING,
                        "[FluteMCLink] ban report failed: " + e.getMessage());
            }
        });
    }
}
