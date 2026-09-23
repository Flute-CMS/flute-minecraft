package com.flutemc.link.service;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Offline-mode server with an auth plugin (AuthMe, nLogin): a player is "pending" from join until the
 * auth plugin's login event. Pending players are not reported, send no events, count as offline for
 * commands and cannot act as their account. Inactive (online mode, no auth plugin) → nobody is pending.
 */
public final class AuthGate {

    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();
    private volatile boolean active;

    public void setActive(boolean active) {
        this.active = active;
        if (!active) pending.clear();
    }

    public boolean isActive() { return active; }

    public void join(UUID uuid) {
        if (active) pending.add(uuid);
    }

    /** @return true when the player was pending, i.e. has just become visible to the site */
    public boolean login(UUID uuid) {
        return pending.remove(uuid);
    }

    public void quit(UUID uuid) {
        pending.remove(uuid);
    }

    public boolean isPending(UUID uuid) {
        return uuid != null && pending.contains(uuid);
    }
}
