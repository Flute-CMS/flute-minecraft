package com.flutemc.link.service;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class PlayerStatsTest {

    private final UUID player = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
    private final AuthGate gate = new AuthGate();
    private final EventBuffer events = new EventBuffer(Logger.getLogger("test"), gate);
    private final AtomicLong now = new AtomicLong(1_000_000);
    private final PlayerStats stats = new PlayerStats(events, gate, true, now::get);

    private Object counters(int index) {
        return ((Map<?, ?>) events.pending().get(index).get("data")).get("counters");
    }

    @Test
    void eachCutSendsTheDeltaSinceTheLastOne() {
        stats.add(player, "built", 3);
        stats.add(player, "built", 2);
        stats.add(player, "damage", 0);
        stats.cut(player);
        stats.cut(player);
        stats.add(player, "built", 1);
        stats.cut(player);

        List<Map<String, Object>> sent = events.pending();
        assertEquals(2, sent.size(), "nothing to tell, nothing sent");
        assertEquals("player.stats", sent.get(0).get("type"));
        assertEquals(Map.of("built", 5L), counters(0));
        assertEquals(Map.of("built", 1L), counters(1));
        assertNotEquals(sent.get(0).get("id"), sent.get(1).get("id"));
    }

    @Test
    void aCounterStopsBelowABillion() {
        stats.add(player, "gathered", PlayerStats.MAX);
        stats.add(player, "gathered", 5);
        stats.add(player, "damage", Long.MAX_VALUE);
        stats.add(player, "damage", Long.MAX_VALUE);
        stats.cutAll();
        assertEquals(Map.of("gathered", PlayerStats.MAX, "damage", PlayerStats.MAX), counters(0));
    }

    @Test
    void theIntervalCutWaitsForTheSiteAndLosesNothing() {
        stats.add(player, "npcs", 1);
        now.addAndGet(PlayerStats.INTERVAL_MS);
        stats.cutIfDue(false);
        stats.add(player, "npcs", 1);
        assertEquals(0, events.size(), "kept here while the site is down");
        stats.cutIfDue(true);
        assertEquals(Map.of("npcs", 2L), counters(0));
        stats.add(player, "npcs", 1);
        stats.cutIfDue(true);
        assertEquals(1, events.size(), "not due again yet");
    }

    @Test
    void playersTheSiteMayNotSeeAndASwitchedOffConfigCountNothing() {
        gate.setActive(true);
        gate.join(player);
        stats.add(player, "built", 1);
        PlayerStats off = new PlayerStats(events, gate, false, now::get);
        UUID other = UUID.randomUUID();
        off.add(other, "built", 1);
        off.cutAll();
        stats.cutAll();
        assertEquals(0, events.size());
    }
}
