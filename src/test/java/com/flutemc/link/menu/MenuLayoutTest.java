package com.flutemc.link.menu;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Site menu model (PROTOCOL.md §8.2) → chest layout. */
class MenuLayoutTest {

    private static JsonObject json(String s) {
        return JsonParser.parseString(s).getAsJsonObject();
    }

    @Test
    void mapsEveryItemTypeOntoSlots() {
        JsonObject root = json("""
                {"id": "root", "type": "page", "label": "Menu", "label_short": "Menu",
                 "description": "Welcome to the server shop",
                 "items": [
                   {"id": "core.profile", "type": "page", "label": "Profile", "label_short": "Profile", "icon": "user", "items": []},
                   {"id": "shop.vip", "type": "button", "label": "VIP 30 days", "label_short": "VIP 30 [99 FC]",
                    "icon": "crown", "icon_game": "golden_helmet", "price": {"amount": 99, "currency": "FC"},
                    "price_label": "99 FC", "disabled": false, "action": {"type": "charge_and_deliver"}},
                   {"id": "shop.case", "type": "button", "label": "Case", "label_short": "Case",
                    "icon": "gift", "disabled": true, "reason": "Not enough balance", "action": {"type": "command"}},
                   {"id": "info.1", "type": "info", "label": "Balance: 120 FC", "label_short": "Balance: 120 FC"},
                   {"id": "core.settings.chat", "type": "toggle", "label": "Chat", "label_short": "Chat", "value": true}
                 ]}
                """);
        MenuLayout.View v = MenuLayout.build(root, 0);

        assertEquals("Menu", v.title());
        assertEquals(List.of("Welcome to the server shop"), v.description());
        assertEquals(1, v.pages());
        assertFalse(v.hasPrev());
        assertFalse(v.hasNext());
        assertEquals(5, v.slots().size());

        MenuLayout.Slot profile = v.slots().get(0);
        assertEquals(0, profile.slot());
        assertEquals("PLAYER_HEAD", profile.material());
        assertEquals("core.profile", profile.itemId());
        assertEquals("page", profile.type());

        MenuLayout.Slot vip = v.slots().get(1);
        assertEquals("GOLDEN_HELMET", vip.material(), "icon_game wins over icon");
        assertEquals("&aVIP 30 days", vip.name(), "rich renderer shows the full label");
        assertEquals(List.of("&699 FC"), vip.lore(), "price label in lore");

        MenuLayout.Slot disabled = v.slots().get(2);
        assertTrue(disabled.disabled());
        assertEquals("CHEST", disabled.material());
        assertEquals("&8Case", disabled.name());
        assertEquals(List.of("&cNot enough balance"), disabled.lore());

        MenuLayout.Slot info = v.slots().get(3);
        assertEquals("OAK_SIGN", info.material());
        assertEquals("&fBalance: 120 FC", info.name());

        MenuLayout.Slot toggle = v.slots().get(4);
        assertEquals("LIME_DYE", toggle.material());
        assertEquals(List.of("&a✔ ON"), toggle.lore());
    }

    @Test
    void paginatesAt45ItemsPerChest() {
        JsonArray items = new JsonArray();
        for (int i = 0; i < 100; i++) {
            items.add(json("{\"id\": \"b." + i + "\", \"type\": \"button\", \"label\": \"B" + i + "\", \"label_short\": \"B" + i + "\"}"));
        }
        JsonObject page = json("{\"id\": \"shop\", \"type\": \"page\", \"label\": \"Shop\", \"label_short\": \"Shop\"}");
        page.add("items", items);

        MenuLayout.View first = MenuLayout.build(page, 0);
        assertEquals(3, first.pages());
        assertEquals(45, first.slots().size());
        assertTrue(first.hasNext());
        assertEquals("Shop (1/3)", first.title());

        MenuLayout.View last = MenuLayout.build(page, 2);
        assertEquals(10, last.slots().size());
        assertEquals("b.90", last.slots().get(0).itemId());
        assertEquals(0, last.slots().get(0).slot());
        assertTrue(last.hasPrev());
        assertFalse(last.hasNext());

        assertEquals(2, MenuLayout.build(page, 99).page(), "out-of-range page index is clamped");
    }

    @Test
    void emptyPageStillRenders() {
        MenuLayout.View v = MenuLayout.build(json("{\"id\": \"x\", \"type\": \"page\", \"label\": \"X\"}"), 0);
        assertEquals(1, v.pages());
        assertTrue(v.slots().isEmpty());
        assertEquals("X", v.title());
    }

    @Test
    void materialFallsBackToTheGenericIconThenTheType() {
        assertEquals("EMERALD", MenuLayout.material(json("{\"type\": \"button\", \"icon\": \"shop\", \"icon_game\": \"https://x/y.png\"}")),
                "an image URL is not a material");
        assertEquals("PAPER", MenuLayout.material(json("{\"type\": \"button\", \"icon\": \"unknown\"}")));
        assertEquals("BOOK", MenuLayout.material(json("{\"type\": \"page\"}")));
        assertEquals("GRAY_DYE", MenuLayout.material(json("{\"type\": \"toggle\", \"value\": false}")));
    }

    @Test
    void longTextIsWrappedNeverCut() {
        String text = "This is a fairly long informational line that must be wrapped across several lore lines";
        MenuLayout.Slot s = MenuLayout.slot(0, json("{\"id\": \"i\", \"type\": \"info\", \"label\": \"" + text + "\"}"));
        String joined = (s.name().substring(2) + " " + String.join(" ", s.lore().stream().map(l -> l.substring(2)).toList()));
        assertEquals(text, joined);
        s.lore().forEach(l -> assertTrue(l.length() - 2 <= 40));
    }

    @Test
    void titleIsCutToTheChestLimit() {
        MenuLayout.View v = MenuLayout.build(json("{\"id\": \"x\", \"type\": \"page\", \"label\": \"" + "A".repeat(50) + "\"}"), 0);
        assertEquals(32, v.title().length());
    }

    @Test
    void findsANestedPageById() {
        JsonObject root = json("""
                {"id": "root", "type": "page", "label": "M", "items": [
                  {"id": "core.settings", "type": "page", "label": "S", "items": [
                    {"id": "core.settings.x", "type": "toggle", "label": "X", "value": false}]}]}
                """);
        assertEquals("S", MenuLayout.find(root, "core.settings").get("label").getAsString());
        assertNotNull(MenuLayout.find(root, "core.settings.x"));
        assertNull(MenuLayout.find(root, "nope"));
    }

    @Test
    void capabilitiesDescribeTheChestRenderer() {
        var caps = MenuLayout.capabilities();
        assertEquals(45, caps.get("max_items_per_page"));
        assertEquals(32, caps.get("max_title_len"));
        assertEquals(false, caps.get("html"));
        assertEquals(true, caps.get("descriptions"));
    }
}
