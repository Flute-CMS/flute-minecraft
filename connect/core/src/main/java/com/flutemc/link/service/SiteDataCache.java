package com.flutemc.link.service;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * What the website told us last sync: the site balance of every online player and
 * the placeholders it wants collected.
 *
 * Written by the sync task, read from async threads (PlaceholderAPI, snapshots) —
 * hence the atomic references over immutable snapshots.
 */
public final class SiteDataCache {

    private final AtomicReference<Map<String, Double>> balances =
            new AtomicReference<>(Collections.emptyMap());

    private final AtomicReference<List<String>> tracked =
            new AtomicReference<>(Collections.emptyList());

    public void update(Map<String, Double> siteBalances, List<String> trackPlaceholders) {
        balances.set(siteBalances == null ? Collections.emptyMap() : Map.copyOf(siteBalances));
        tracked.set(trackPlaceholders == null ? Collections.emptyList() : List.copyOf(trackPlaceholders));
    }

    /**
     * @return the player's website balance, or null when the site has not sent one.
     */
    public Double balance(UUID uuid) {
        return uuid == null ? null : balances.get().get(uuid.toString());
    }

    /**
     * @return placeholders the website asks to be resolved for every online player.
     */
    public List<String> trackedPlaceholders() {
        return tracked.get();
    }

    public void clear() {
        balances.set(Collections.emptyMap());
        tracked.set(Collections.emptyList());
    }
}
