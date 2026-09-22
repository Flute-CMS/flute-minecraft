package com.flutemc.link.listener;

import com.flutemc.link.service.EventBuffer;
import litebans.api.Entry;
import litebans.api.Events;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * LiteBans bans → {@code ban.issued} / {@code ban.lifted} events (including offline bans
 * and unbans, which vanilla cannot see). Construct only when LiteBans is enabled.
 */
public final class LiteBansListener extends Events.Listener {

    private final EventBuffer events;

    public LiteBansListener(EventBuffer events) {
        this.events = events;
    }

    public void register()   { Events.get().register(this); }
    public void unregister() { Events.get().unregister(this); }

    @Override
    public void entryAdded(Entry entry) {
        if (!"ban".equals(entry.getType())) return;
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("reason", entry.getReason());
        data.put("by", entry.getExecutorName());
        data.put("expires_at", entry.isPermanent() ? null : entry.getDateEnd() / 1000L);
        data.put("ip_ban", entry.isIpban());
        data.put("source", "litebans");
        push("ban.issued", entry, data);
    }

    @Override
    public void entryRemoved(Entry entry) {
        if (!"ban".equals(entry.getType())) return;
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("by", entry.getRemovedByName());
        data.put("reason", entry.getRemovalReason());
        data.put("source", "litebans");
        push("ban.lifted", entry, data);
    }

    private void push(String type, Entry entry, Map<String, Object> data) {
        UUID uuid;
        try {
            uuid = entry.getUuid() == null ? null : UUID.fromString(entry.getUuid());
        } catch (IllegalArgumentException e) {
            uuid = null;   // IP-only ban
        }
        OfflinePlayer p = uuid == null ? null : Bukkit.getOfflinePlayer(uuid);
        events.add(type, uuid, p == null ? null : p.getName(), data);
    }
}
