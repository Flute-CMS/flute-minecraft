package com.flutemc.link.menu;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure mapping of one site menu page (PROTOCOL.md §8) onto a 6-row chest: 45 item slots
 * per page, bottom row for navigation. No Bukkit types here, so it is unit-tested as is;
 * {@link MenuGui} turns the result into ItemStacks.
 */
public final class MenuLayout {

    public static final int PAGE_SIZE = 45;
    public static final int SIZE = 54;
    public static final int SLOT_BACK = 45;
    public static final int SLOT_PREV = 48;
    public static final int SLOT_CLOSE = 49;
    public static final int SLOT_NEXT = 50;
    static final int TITLE_MAX = 32;
    static final int LORE_WIDTH = 40;

    /** Generic icon keys → materials (Minecraft renderer). */
    static final Map<String, String> ICONS = Map.ofEntries(
            Map.entry("user", "PLAYER_HEAD"), Map.entry("coins", "GOLD_NUGGET"),
            Map.entry("crown", "GOLDEN_HELMET"), Map.entry("star", "NETHER_STAR"),
            Map.entry("gift", "CHEST"), Map.entry("key", "TRIPWIRE_HOOK"),
            Map.entry("link", "CHAIN"), Map.entry("gear", "COMPARATOR"),
            Map.entry("shop", "EMERALD"), Map.entry("ban", "BARRIER"),
            Map.entry("clock", "CLOCK"), Map.entry("chart", "MAP"),
            Map.entry("info", "BOOK"), Map.entry("warning", "REDSTONE_TORCH"));

    /** One rendered menu entry. {@code item} is the raw node (null for nothing). */
    public record Slot(int slot, String type, String material, String name, List<String> lore,
                       boolean disabled, JsonObject item) {
        public String itemId() { return item == null ? null : str(item, "id"); }
    }

    /** {@code description}: the page's own text (shown on the centre nav item). */
    public record View(String title, List<String> description, List<Slot> slots, int page, int pages) {
        public boolean hasPrev() { return page > 0; }
        public boolean hasNext() { return page + 1 < pages; }
    }

    private MenuLayout() {}

    /** {@code platform.capabilities.menu} for the chest renderer. */
    public static Map<String, Object> capabilities() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("images", false);
        m.put("descriptions", true);
        m.put("html", false);
        m.put("qr", false);
        m.put("colors", true);
        m.put("input", false);
        m.put("max_items_per_page", PAGE_SIZE);
        m.put("max_title_len", TITLE_MAX);
        return m;
    }

    public static View build(JsonObject page, int pageIndex) {
        List<JsonObject> items = new ArrayList<>();
        if (page.get("items") != null && page.get("items").isJsonArray()) {
            for (JsonElement e : page.getAsJsonArray("items")) if (e.isJsonObject()) items.add(e.getAsJsonObject());
        }
        int pages = Math.max(1, (items.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int p = Math.max(0, Math.min(pageIndex, pages - 1));

        List<String> intro = page.has("description") ? wrap(str(page, "description")) : List.of();
        List<Slot> slots = new ArrayList<>();
        int from = p * PAGE_SIZE;
        for (int i = from; i < Math.min(items.size(), from + PAGE_SIZE); i++) {
            slots.add(slot(i - from, items.get(i)));
        }
        String title = str(page, "label_short").isEmpty() ? str(page, "label") : str(page, "label_short");
        if (pages > 1) title = title + " (" + (p + 1) + "/" + pages + ")";
        return new View(cut(title, TITLE_MAX), intro, slots, p, pages);
    }

    static Slot slot(int index, JsonObject item) {
        String type = str(item, "type");
        boolean disabled = item.has("disabled") && item.get("disabled").getAsBoolean();
        List<String> lore = new ArrayList<>();
        String name = str(item, "label");

        switch (type) {
            case "info" -> {
                List<String> lines = wrap(name);
                name = lines.isEmpty() ? "" : lines.get(0);
                lines.stream().skip(1).forEach(l -> lore.add("&7" + l));
            }
            case "toggle" -> {
                boolean on = item.has("value") && item.get("value").getAsBoolean();
                lore.add(on ? "&a✔ ON" : "&7✖ OFF");
            }
            default -> {
                if (item.has("description")) wrap(str(item, "description")).forEach(l -> lore.add("&7" + l));
                if (item.has("price_label")) lore.add("&6" + str(item, "price_label"));
            }
        }
        if (disabled) {
            name = "&8" + name;
            String reason = str(item, "reason");
            if (!reason.isEmpty()) wrap(reason).forEach(l -> lore.add("&c" + l));
        } else if ("page".equals(type)) {
            name = "&e" + name;
        } else if ("button".equals(type)) {
            name = "&a" + name;
        } else {
            name = "&f" + name;
        }
        return new Slot(index, type, material(item), name, lore, disabled, item);
    }

    /** icon_game (a Material name for Minecraft) → generic icon → per-type default. */
    static String material(JsonObject item) {
        String type = str(item, "type");
        if ("toggle".equals(type)) {
            return item.has("value") && item.get("value").getAsBoolean() ? "LIME_DYE" : "GRAY_DYE";
        }
        String game = str(item, "icon_game").toUpperCase();
        if (game.matches("[A-Z0-9_]{2,64}")) return game;
        String mapped = ICONS.get(str(item, "icon"));
        return mapped != null ? mapped : defaultMaterial(type);
    }

    static String defaultMaterial(String type) {
        return "page".equals(type) ? "BOOK" : "info".equals(type) ? "OAK_SIGN" : "PAPER";
    }

    /** Word-wrap for lore; never drops text. */
    static List<String> wrap(String text) {
        List<String> out = new ArrayList<>();
        for (String para : text.split("\\r?\\n")) {
            StringBuilder line = new StringBuilder();
            for (String word : para.trim().split("\\s+")) {
                if (word.isEmpty()) continue;
                if (line.length() > 0 && line.length() + 1 + word.length() > LORE_WIDTH) {
                    out.add(line.toString());
                    line.setLength(0);
                }
                if (line.length() > 0) line.append(' ');
                line.append(word);
            }
            if (line.length() > 0) out.add(line.toString());
        }
        return out;
    }

    /** Depth-first lookup by id (to reopen the same page after a refresh). */
    public static JsonObject find(JsonObject node, String id) {
        if (node == null || id == null) return null;
        if (id.equals(str(node, "id"))) return node;
        if (node.get("items") != null && node.get("items").isJsonArray()) {
            for (JsonElement e : node.getAsJsonArray("items")) {
                if (e.isJsonObject()) {
                    JsonObject hit = find(e.getAsJsonObject(), id);
                    if (hit != null) return hit;
                }
            }
        }
        return null;
    }

    static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }

    static String str(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
    }
}
