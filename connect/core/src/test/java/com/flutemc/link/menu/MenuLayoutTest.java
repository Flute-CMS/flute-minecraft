package com.flutemc.link.menu;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.flutemc.link.config.Yaml;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/** Site menu model (PROTOCOL.md §8.2) → chest layout. */
class MenuLayoutTest {

    private static final Map<String, Object> ENGLISH = english();
    private static final Function<String, String> EN = key -> String.valueOf(ENGLISH.getOrDefault(key, "[" + key + "]"));

    private static Map<String, Object> english() {
        try (var in = MenuLayoutTest.class.getClassLoader().getResourceAsStream("messages.yml")) {
            return Yaml.flat(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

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
        MenuLayout.View v = MenuLayout.build(root, 0, true, EN);

        assertEquals("Menu", v.title());
        assertEquals(1, v.pages());
        assertFalse(v.hasPrev());
        assertFalse(v.hasNext());
        assertEquals(5, v.slots().size());

        MenuLayout.Slot header = v.header();
        assertEquals(4, header.slot());
        assertEquals("NETHER_STAR", header.material(), "the root page shows a nether star");
        assertEquals("&6Menu", header.name());
        assertEquals(List.of("&7Welcome to the server shop"), header.lore());

        MenuLayout.Slot profile = v.slots().get(0);
        assertEquals(10, profile.slot(), "entries start inside the frame");
        assertEquals("PLAYER_HEAD", profile.material());
        assertEquals("core.profile", profile.itemId());
        assertEquals("&6Profile", profile.name());
        assertEquals(List.of("", "&8» Click to open"), profile.lore());

        MenuLayout.Slot vip = v.slots().get(1);
        assertEquals(11, vip.slot());
        assertEquals("GOLDEN_HELMET", vip.material(), "icon_game wins over icon");
        assertEquals("&aVIP 30 days", vip.name(), "rich renderer shows the full label");
        assertEquals(List.of("", "&6Price: 99 FC", "", "&8» Click to select"), vip.lore());

        MenuLayout.Slot disabled = v.slots().get(2);
        assertTrue(disabled.disabled());
        assertEquals("CHEST", disabled.material());
        assertEquals("&8Case", disabled.name());
        assertEquals(List.of("", "&c✖ Not enough balance"), disabled.lore());

        MenuLayout.Slot info = v.slots().get(3);
        assertEquals("OAK_SIGN", info.material());
        assertEquals("&fBalance: 120 FC", info.name());
        assertTrue(info.lore().isEmpty());

        MenuLayout.Slot toggle = v.slots().get(4);
        assertEquals(14, toggle.slot());
        assertEquals("LIME_DYE", toggle.material());
        assertEquals("&bChat", toggle.name());
        assertEquals(List.of("", "&aStatus: On", "", "&8» Click to toggle"), toggle.lore());
    }

    @Test
    void subPageShowsItsOwnIconAndADisabledEntryWithoutReasonIsUnavailable() {
        JsonObject page = json("""
                {"id": "shop", "type": "page", "label": "Shop", "icon": "shop", "items": [
                  {"id": "t", "type": "toggle", "label": "Fly", "value": false, "disabled": true}]}
                """);
        MenuLayout.View v = MenuLayout.build(page, 0, false, EN);
        assertEquals("EMERALD", v.header().material());
        assertTrue(v.header().lore().isEmpty());
        assertEquals("&8Fly", v.slots().get(0).name());
        assertEquals(List.of("", "&cStatus: Off", "", "&c✖ Unavailable"), v.slots().get(0).lore());
    }

    @Test
    void framesTheChestAndLeavesTheInsideForEntries() {
        for (int slot : MenuLayout.INSIDE) assertFalse(MenuLayout.isFrame(slot), "slot " + slot);
        for (int slot : new int[] {0, 4, 8, 9, 17, 36, 44}) assertTrue(MenuLayout.isFrame(slot), "slot " + slot);
        for (int slot = 45; slot < 54; slot++) assertFalse(MenuLayout.isFrame(slot), "the bottom row is navigation");
        long inside = java.util.stream.IntStream.range(0, 45).filter(s -> !MenuLayout.isFrame(s)).count();
        assertEquals(MenuLayout.PAGE_SIZE, inside);
    }

    @Test
    void confirmItemCarriesTheActionTextAndThePrice() {
        JsonObject item = json("{\"id\": \"b\", \"type\": \"button\", \"label\": \"VIP\", \"price_label\": \"99 FC\"}");
        assertEquals(List.of("&7Buy VIP?", "", "&6Price: 99 FC"), MenuLayout.confirmLore(item, "Buy VIP?", EN));
    }

    @Test
    void paginatesAt28ItemsPerChest() {
        JsonArray items = new JsonArray();
        for (int i = 0; i < 100; i++) {
            items.add(json("{\"id\": \"b." + i + "\", \"type\": \"button\", \"label\": \"B" + i + "\", \"label_short\": \"B" + i + "\"}"));
        }
        JsonObject page = json("{\"id\": \"shop\", \"type\": \"page\", \"label\": \"Shop\", \"label_short\": \"Shop\"}");
        page.add("items", items);

        MenuLayout.View first = MenuLayout.build(page, 0, false, EN);
        assertEquals(4, first.pages());
        assertEquals(28, first.slots().size());
        assertEquals(43, first.slots().get(27).slot());
        assertTrue(first.hasNext());
        assertEquals("Shop", first.title());
        assertEquals(List.of("", "&8Page 1 of 4"), first.header().lore());

        MenuLayout.View last = MenuLayout.build(page, 3, false, EN);
        assertEquals(16, last.slots().size());
        assertEquals("b.84", last.slots().get(0).itemId());
        assertEquals(10, last.slots().get(0).slot());
        assertTrue(last.hasPrev());
        assertFalse(last.hasNext());

        assertEquals(3, MenuLayout.build(page, 99, false, EN).page(), "out-of-range page index is clamped");
    }

    @Test
    void emptyPageStillRenders() {
        MenuLayout.View v = MenuLayout.build(json("{\"id\": \"x\", \"type\": \"page\", \"label\": \"X\"}"), 0, true, EN);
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
        MenuLayout.Slot s = MenuLayout.slot(0, json("{\"id\": \"i\", \"type\": \"info\", \"label\": \"" + text + "\"}"), EN);
        String joined = (s.name().substring(2) + " " + String.join(" ", s.lore().stream().map(l -> l.substring(2)).toList()));
        assertEquals(text, joined);
        s.lore().forEach(l -> assertTrue(l.length() - 2 <= 40));
    }

    @Test
    void titleIsCutToTheChestLimit() {
        MenuLayout.View v = MenuLayout.build(json("{\"id\": \"x\", \"type\": \"page\", \"label\": \"" + "A".repeat(50) + "\"}"), 0, true, EN);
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
        assertEquals(28, caps.get("max_items_per_page"));
        assertEquals(32, caps.get("max_title_len"));
        assertEquals(false, caps.get("html"));
        assertEquals(true, caps.get("descriptions"));
    }
}
