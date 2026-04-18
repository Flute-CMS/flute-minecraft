package com.flutemc.link.service;

import com.flutemc.link.api.dto.Announcement;
import com.flutemc.link.api.dto.SyncResponse;
import com.flutemc.link.integration.EconomyBridge;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Applies non-command fields of a {@link SyncResponse} to the running server:
 * balance deltas, forced kicks, group re-syncs, announcements.
 *
 * Command execution is handled by {@code CommandExecutorTask}; everything
 * here is additive and idempotent.
 */
public final class ResponseApplier {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.builder()
                    .character('&')
                    .hexColors()
                    .build();

    private final Plugin plugin;
    private final EconomyBridge economy;

    public ResponseApplier(Plugin plugin, EconomyBridge economy) {
        this.plugin = plugin;
        this.economy = economy;
    }

    public void apply(SyncResponse resp) {
        if (resp == null) return;
        applyBalances(resp.balanceUpdates());
        applyKicks(resp.kicks());
        applyAnnouncements(resp.announcements());
    }

    private void applyBalances(Map<String, Double> updates) {
        if (updates.isEmpty() || economy == null || !economy.isEnabled()) return;

        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Map.Entry<String, Double> e : updates.entrySet()) {
                OfflinePlayer target = resolve(e.getKey());
                if (target == null) continue;
                boolean ok = economy.applyDelta(target, e.getValue());
                if (!ok) {
                    plugin.getLogger().warning(
                            "[FluteMCLink] economy delta failed for " + e.getKey());
                }
            }
        });
    }

    private void applyKicks(Map<String, String> kicks) {
        if (kicks.isEmpty()) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Map.Entry<String, String> e : kicks.entrySet()) {
                OfflinePlayer target = resolve(e.getKey());
                if (target instanceof Player online && online.isOnline()) {
                    online.kick(legacy(e.getValue()));
                }
            }
        });
    }

    private void applyAnnouncements(java.util.List<Announcement> items) {
        if (items.isEmpty()) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Announcement a : items) {
                try {
                    dispatch(a);
                } catch (Throwable t) {
                    plugin.getLogger().log(Level.WARNING,
                            "[FluteMCLink] announcement failed id=" + a.id(), t);
                }
            }
        });
    }

    private void dispatch(Announcement a) {
        Component msg = legacy(a.message());
        switch (a.type()) {
            case "player" -> {
                OfflinePlayer target = a.uuid() != null
                        ? resolve(a.uuid())
                        : (a.name() != null ? Bukkit.getPlayerExact(a.name()) : null);
                if (target instanceof Player p && p.isOnline()) {
                    p.sendMessage(msg);
                }
            }
            case "actionbar" -> Bukkit.getOnlinePlayers().forEach(p -> p.sendActionBar(msg));
            case "title"     -> Bukkit.getOnlinePlayers().forEach(p ->
                    p.showTitle(net.kyori.adventure.title.Title.title(msg, Component.empty())));
            case "broadcast" -> Bukkit.broadcast(msg);
            default -> plugin.getLogger().fine("[FluteMCLink] unknown announcement type: " + a.type());
        }
    }

    private static Component legacy(String text) {
        if (text == null) return Component.empty();
        return LEGACY.deserialize(text);
    }

    private static OfflinePlayer resolve(String key) {
        if (key == null || key.isEmpty()) return null;
        try {
            UUID uuid = UUID.fromString(key);
            Player online = Bukkit.getPlayer(uuid);
            return online != null ? online : Bukkit.getOfflinePlayer(uuid);
        } catch (IllegalArgumentException ignored) {
            Player online = Bukkit.getPlayerExact(key);
            if (online != null) return online;
            @SuppressWarnings("deprecation")
            OfflinePlayer off = Bukkit.getOfflinePlayer(key);
            return off;
        }
    }
}
