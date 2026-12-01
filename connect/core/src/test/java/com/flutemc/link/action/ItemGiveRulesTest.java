package com.flutemc.link.action;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ItemGiveRulesTest {

    @Test
    void argumentsAreReadWithTheirDefaults() {
        ItemGiveRules.Spec s = ItemGiveRules.parse(Map.of("item", "minecraft:Diamond_Sword"));
        assertEquals(new ItemGiveRules.Spec("minecraft:diamond_sword", 1, "", "", false), s);
        s = ItemGiveRules.parse(Map.of("item", "diamond", "amount", "64", "on_full", "drop",
                "components", "[custom_name='\"Gem\"']", "name", "x".repeat(80)));
        assertEquals(64, s.amount());
        assertTrue(s.drop());
        assertEquals(64, s.name().length(), "a long name is cut, not refused");
        assertEquals(3, ItemGiveRules.parse(Map.of("item", "stone", "amount", 3.0)).amount());
    }

    @Test
    void badArgumentsAreInvalid() {
        for (Map<String, Object> bad : List.<Map<String, Object>>of(
                Map.of(),
                Map.of("item", "diamond sword"),
                Map.of("item", "stone[custom_name='x']"),
                Map.of("item", "stone", "components", "x[custom_name='y']"),
                Map.of("item", "stone", "amount", 0),
                Map.of("item", "stone", "amount", 1.5),
                Map.of("item", "stone", "amount", "lots"),
                Map.of("item", "stone", "on_full", "keep"))) {
            assertThrows(IllegalArgumentException.class, () -> ItemGiveRules.parse(bad), bad.toString());
        }
    }

    @Test
    void amountsAreSplitIntoStacksUpToAHundred() {
        assertEquals(List.of(64, 64, 2), ItemGiveRules.stacks(130, 64));
        assertEquals(List.of(1, 1, 1), ItemGiveRules.stacks(3, 1));
        assertEquals(100, ItemGiveRules.stacks(6400, 64).size());
        assertThrows(IllegalArgumentException.class, () -> ItemGiveRules.stacks(6401, 64));
        assertThrows(IllegalArgumentException.class, () -> ItemGiveRules.stacks(101, 1));
        assertThrows(IllegalArgumentException.class, () -> ItemGiveRules.stacks(Integer.MAX_VALUE, 64), "no overflow past the cap");
        assertThrows(IllegalArgumentException.class, () -> ItemGiveRules.stacks(Integer.MAX_VALUE, 1));
        assertThrows(IllegalArgumentException.class, () -> ItemGiveRules.stacks(0, 64));
        assertEquals(Integer.MAX_VALUE, ItemGiveRules.parse(Map.of("item", "stone", "amount", Integer.MAX_VALUE)).amount(),
                "parse takes it; stacks() refuses it");
    }

    @Test
    void roomCountsEmptySlotsAndThePartlyFilledStacksOfTheSameItem() {
        assertEquals(0, ItemGiveRules.room(64, List.of(), 0));
        assertEquals(10, ItemGiveRules.room(64, List.of(54), 0));
        assertEquals(64 + 10, ItemGiveRules.room(64, List.of(54, 64), 1));
        assertEquals(2, ItemGiveRules.room(1, List.of(1), 2), "unstackable items need empty slots");
    }
}
