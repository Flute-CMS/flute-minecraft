package com.flutemc.link.service;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/** What each player did since their last {@code player.stats}: deltas, never totals. Thread-safe (Folia regions). */
public final class PlayerStats {

    static final long MAX = 999_999_999L;
    static final long INTERVAL_MS = 60_000L;

    private final EventBuffer events;
    private final AuthGate gate;
    private final boolean enabled;
    private final LongSupplier clock;
    private final Map<UUID, Map<String, Long>> open = new HashMap<>();
    private volatile long lastCut;

    public PlayerStats(EventBuffer events, AuthGate gate, boolean enabled) {
        this(events, gate, enabled, System::currentTimeMillis);
    }

    PlayerStats(EventBuffer events, AuthGate gate, boolean enabled, LongSupplier clock) {
        this.events = events;
        this.gate = gate;
        this.enabled = enabled;
        this.clock = clock;
        this.lastCut = clock.getAsLong();
    }

    public boolean isEnabled() { return enabled; }

    public void add(UUID player, String word, long amount) {
        if (!enabled || player == null || amount <= 0 || gate.isPending(player)) return;
        long capped = Math.min(MAX, amount);
        synchronized (open) {
            open.computeIfAbsent(player, k -> new LinkedHashMap<>()).merge(word, capped, (a, b) -> Math.min(MAX, a + b));
        }
    }

    public void cut(UUID player) {
        Map<String, Long> counters;
        synchronized (open) { counters = open.remove(player); }
        send(player, counters);
    }

    public void cutAll() {
        Map<UUID, Map<String, Long>> all;
        synchronized (open) {
            all = new LinkedHashMap<>(open);
            open.clear();
        }
        all.forEach(this::send);
    }

    /** While the site is down the deltas add up here instead of pushing older events out of the buffer. */
    public void cutIfDue(boolean siteReachable) {
        long now = clock.getAsLong();
        if (!siteReachable || now - lastCut < INTERVAL_MS) return;
        lastCut = now;
        cutAll();
    }

    // the buffer gives the event its id once, so a resent batch adds once and every span has its own id
    private void send(UUID player, Map<String, Long> counters) {
        if (counters != null) events.add("player.stats", player, null, Map.of("counters", counters));
    }
}
