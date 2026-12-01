package com.flutemc.link.service;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Players the site must not hear about, for one of two reasons:
 * <ul>
 *   <li>an offline-mode server with an auth plugin (AuthMe, nLogin): from join until the auth plugin's login
 *       event, while the gate is active;</li>
 *   <li>a Bedrock player whose XUID nothing vouches for ({@link BedrockTrust}): for the whole session.</li>
 * </ul>
 * They are not reported, send no events, count as offline for commands and cannot act as their account.
 */
public final class AuthGate {

    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();
    // ponytail: one entry per player seen since start, in memory only; after a restart the stricter rule applies
    private final Map<UUID, Boolean> lastVerdict = new ConcurrentHashMap<>();
    private volatile Predicate<UUID> untrustedOffline = uuid -> false;
    private volatile boolean active;

    public void setActive(boolean active) {
        this.active = active;
        if (!active) pending.clear();
    }

    public boolean isActive() { return active; }

    /** How players never seen since start are judged; everyone else keeps the verdict from their last join. */
    public void setUntrustedOffline(Predicate<UUID> rule) {
        this.untrustedOffline = rule;
    }

    public void join(UUID uuid) {
        join(uuid, false);
    }

    public void join(UUID uuid, boolean untrusted) {
        judge(uuid, untrusted);
        if (active) pending.add(uuid);
    }

    /** The Bedrock verdict alone: for players already online when the services restart. */
    public void judge(UUID uuid, boolean untrusted) {
        lastVerdict.put(uuid, untrusted);
    }

    /** @return true when the player was pending, i.e. has just become visible to the site */
    public boolean login(UUID uuid) {
        return pending.remove(uuid) && !isUntrusted(uuid);
    }

    /** The Bedrock verdict outlives the session: a ban right after they leave is judged as they were. */
    public void quit(UUID uuid) {
        pending.remove(uuid);
    }

    public boolean isPending(UUID uuid) {
        return uuid != null && (pending.contains(uuid) || isUntrusted(uuid));
    }

    public boolean isUntrusted(UUID uuid) {
        if (uuid == null) return false;
        Boolean verdict = lastVerdict.get(uuid);
        return verdict != null ? verdict : untrustedOffline.test(uuid);
    }
}
