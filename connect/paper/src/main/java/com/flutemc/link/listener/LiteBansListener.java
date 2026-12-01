package com.flutemc.link.listener;

import com.flutemc.link.service.Sanctions;
import litebans.api.Entry;
import litebans.api.Events;
import org.bukkit.Bukkit;

import java.util.UUID;

/**
 * LiteBans bans and mutes → sanction events, offline ones included. Construct only when
 * LiteBans is enabled. LiteBans calls these off the main thread.
 */
public final class LiteBansListener extends Events.Listener {

    private final Sanctions sanctions;

    public LiteBansListener(Sanctions sanctions) {
        this.sanctions = sanctions;
    }

    public void register()   { Events.get().register(this); }
    public void unregister() { Events.get().unregister(this); }

    @Override
    public void entryAdded(Entry entry) {
        push(entry, false, entry.getExecutorUUID(), entry.getExecutorName());
    }

    @Override
    public void entryRemoved(Entry entry) {
        if (entry.isExpired(System.currentTimeMillis())) return;   // ran out, nobody lifted it
        push(entry, true, entry.getRemovedByUUID(), entry.getRemovedByName());
    }

    private void push(Entry entry, boolean lifted, String adminUuid, String adminName) {
        String kind = "ban".equals(entry.getType()) ? Sanctions.BAN : "mute".equals(entry.getType()) ? Sanctions.GAG : null;
        UUID uuid = ModerationPluginListener.uuid(entry.getUuid());   // null: the entry is for an IP alone
        if (kind == null || uuid == null) return;
        UUID admin = ModerationPluginListener.uuid(adminUuid);
        if (admin != null && admin.version() != 3 && admin.version() != 4) admin = null;   // the console is not a player
        sanctions.report(uuid, Bukkit.getOfflinePlayer(uuid).getName(), kind, lifted, entry.getReason(),
                entry.isPermanent() ? 0 : Math.max(1, entry.getDuration() / 1000L), admin, adminName, "litebans");
    }
}
