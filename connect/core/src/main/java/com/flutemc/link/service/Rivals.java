package com.flutemc.link.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Kills of one player by another in a row, for the {@code domination} and {@code revenge} tags of a death: the
 * fourth kill in a row of the same victim dominates them, and that victim's next kill of the dominator is a revenge.
 */
final class Rivals {

    static final int DOMINATION = 4;

    private final Map<UUID, Map<UUID, Integer>> streaks = new HashMap<>();

    synchronized List<String> kill(UUID killer, UUID victim) {
        List<String> tags = new ArrayList<>(2);
        if (killer.equals(victim)) return tags;
        Map<UUID, Integer> victimsStreaks = streaks.get(victim);
        Integer back = victimsStreaks == null ? null : victimsStreaks.remove(killer);
        if (back != null && back >= DOMINATION) tags.add("revenge");
        if (streaks.computeIfAbsent(killer, k -> new HashMap<>()).merge(victim, 1, Integer::sum) == DOMINATION) {
            tags.add("domination");
        }
        return tags;
    }

    synchronized void forget(UUID player) {
        streaks.remove(player);
        streaks.values().forEach(m -> m.remove(player));
    }
}
