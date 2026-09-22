package com.flutemc.link.listener;

import com.flutemc.link.service.EventBuffer;
import org.bukkit.BanEntry;
import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.profile.PlayerProfile;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Vanilla / EssentialsX bans → {@code ban.issued} events. Bukkit has no ban event; the
 * closest signal is the kick that follows a ban, checked against the ban list. Offline
 * bans and unbans are invisible here — use LiteBans ({@link LiteBansListener}) for those.
 */
public final class BanListener implements Listener {

    private final EventBuffer events;

    public BanListener(EventBuffer events) {
        this.events = events;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKick(PlayerKickEvent event) {
        Player p = event.getPlayer();
        BanList<PlayerProfile> bans = Bukkit.getBanList(BanList.Type.PROFILE);
        BanEntry<PlayerProfile> entry = bans.getBanEntry(p.getPlayerProfile());
        if (entry == null) return;

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("reason", entry.getReason());
        data.put("by", entry.getSource());
        data.put("expires_at", entry.getExpiration() == null ? null : entry.getExpiration().toInstant().getEpochSecond());
        data.put("source", "vanilla");
        events.add("ban.issued", p.getUniqueId(), p.getName(), data);
    }
}
