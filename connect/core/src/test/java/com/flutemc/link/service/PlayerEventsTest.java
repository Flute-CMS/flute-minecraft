package com.flutemc.link.service;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlayerEventsTest {

    @Test
    void deathNamesAVisibleKillerAndTheirWeapon() {
        Map<String, String> killer = Map.of("type", "minecraft", "value", "069a79f4-44e9-4726-a5be-fca90e38aaf5");
        assertEquals(Map.of("attacker", killer, "attacker_name", "Notch", "weapon", "minecraft:diamond_sword",
                "headshot", false), PlayerEvents.deathData(killer, "Notch", "minecraft:diamond_sword", List.of()));
        assertEquals(List.of("blind", "revenge"),
                PlayerEvents.deathData(killer, "Notch", "", List.of("blind", "revenge")).get("tags"));
    }

    @Test
    void aKillerTheSiteMayNotSeeLeavesNoTrace() {
        assertEquals(Map.of("weapon", "", "headshot", false),
                PlayerEvents.deathData(null, "NotLoggedIn", "minecraft:diamond_sword", List.of("blind")));
        assertEquals(Map.of("weapon", "", "headshot", false), PlayerEvents.deathData(null, null, "", List.of()));
    }

    @Test
    void theFourthKillInARowDominatesAndTheVictimsNextKillOfTheDominatorIsARevenge() {
        Rivals rivals = new Rivals();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        for (int i = 1; i < Rivals.DOMINATION; i++) assertEquals(List.of(), rivals.kill(a, b));
        assertEquals(List.of("domination"), rivals.kill(a, b));
        assertEquals(List.of(), rivals.kill(a, b), "tagged once, when it starts");
        assertEquals(List.of("revenge"), rivals.kill(b, a));
        assertEquals(List.of(), rivals.kill(b, a), "the domination is over");
        assertEquals(List.of(), rivals.kill(a, b), "a's streak starts again");
    }

    @Test
    void aStreakBrokenByAKillBackOrAQuitStartsOver() {
        Rivals rivals = new Rivals();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        for (int i = 1; i < Rivals.DOMINATION; i++) rivals.kill(a, b);
        rivals.kill(b, a);
        for (int i = 1; i < Rivals.DOMINATION; i++) assertEquals(List.of(), rivals.kill(a, b));
        rivals.forget(b);
        assertEquals(List.of(), rivals.kill(a, b));
        assertEquals(List.of(), rivals.kill(a, a));
    }
}
