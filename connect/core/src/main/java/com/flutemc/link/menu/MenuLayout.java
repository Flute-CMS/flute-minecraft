package com.flutemc.link.menu;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Pure mapping of one site menu page (PROTOCOL.md §8) onto a 6-row chest framed with glass panes: the
 * page's own item on top, 28 entries inside the frame, navigation in the bottom row. No Bukkit types here,
 * so it is unit-tested as is; {@link MenuGui} turns the result into ItemStacks. Player-facing words come
 * from {@code label} (a message key → its text in the player's language).
 */
public final class MenuLayout {

    public static final int SIZE = 54;
    public static final int SLOT_HEADER = 4;
    static final int[] INSIDE = {
            10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
    public static final int PAGE_SIZE = INSIDE.length;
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
            Map.entry("info", "BOOK"), Map.entry("warning", "REDSTONE_TORCH"),
            Map.entry("shield", "SHIELD"));

    /** One rendered menu entry. {@code item} is the raw node (null for nothing). */
    public record Slot(int slot, String type, String material, String name, List<String> lore,
                       boolean disabled, JsonObject item) {
        public String itemId() { return item == null ? null : str(item, "id"); }
    }

    /** {@code header}: the page's own item in the top middle. */
    public record View(String title, Slot header, List<Slot> slots, int page, int pages) {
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

    public static View build(JsonObject page, int pageIndex, boolean root, Function<String, String> label) {
        List<JsonObject> items = new ArrayList<>();
        if (page.get("items") != null && page.get("items").isJsonArray()) {
            for (JsonElement e : page.getAsJsonArray("items")) if (e.isJsonObject()) items.add(e.getAsJsonObject());
        }
        int pages = Math.max(1, (items.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        int p = Math.max(0, Math.min(pageIndex, pages - 1));

        List<Slot> slots = new ArrayList<>();
        int from = p * PAGE_SIZE;
        for (int i = from; i < Math.min(items.size(), from + PAGE_SIZE); i++) {
            slots.add(slot(i - from, items.get(i), label));
        }
        List<String> about = new ArrayList<>();
        wrap(str(page, "description")).forEach(l -> about.add("&7" + l));
        if (pages > 1) {
            about.add("");
            about.add("&8" + label.apply("menu.page").replace("{page}", String.valueOf(p + 1)).replace("{pages}", String.valueOf(pages)));
        }
        Slot header = new Slot(SLOT_HEADER, "page", root ? "NETHER_STAR" : material(page), "&6" + str(page, "label"), about, false, null);
        String title = str(page, "label_short").isEmpty() ? str(page, "label") : str(page, "label_short");
        return new View(cut(title, TITLE_MAX), header, slots, p, pages);
    }

    /** Glass frame around the entries: the top row and the side columns above the bottom row. */
    public static boolean isFrame(int slot) {
        return slot < SLOT_BACK && (slot < 9 || slot % 9 == 0 || slot % 9 == 8);
    }

    static Slot slot(int index, JsonObject item, Function<String, String> label) {
        String type = str(item, "type");
        boolean disabled = item.has("disabled") && item.get("disabled").getAsBoolean();
        List<String> lore = new ArrayList<>();
        String name = str(item, "label");

        if ("info".equals(type)) {
            List<String> lines = wrap(name);
            lines.stream().skip(1).forEach(l -> lore.add("&7" + l));
            return new Slot(INSIDE[index], type, material(item), "&f" + (lines.isEmpty() ? "" : lines.get(0)), lore, disabled, item);
        }
        wrap(str(item, "description")).forEach(l -> lore.add("&7" + l));
        if ("toggle".equals(type)) {
            boolean on = item.has("value") && item.get("value").getAsBoolean();
            lore.add("");
            lore.add((on ? "&a" : "&c") + label.apply("menu.status") + ": " + label.apply(on ? "menu.state-on" : "menu.state-off"));
        }
        if (!str(item, "price_label").isEmpty()) {
            lore.add("");
            lore.add("&6" + label.apply("menu.price") + ": " + str(item, "price_label"));
        }
        lore.add("");
        if (disabled) {
            String reason = str(item, "reason");
            wrap("✖ " + (reason.isEmpty() ? label.apply("menu.locked") : reason)).forEach(l -> lore.add("&c" + l));
        } else {
            String hint = switch (type) {
                case "page" -> "menu.open";
                case "toggle" -> "menu.toggle";
                default -> "menu.select";
            };
            lore.add("&8» " + label.apply(hint));
        }
        String color = disabled ? "&8" : switch (type) {
            case "page" -> "&6";
            case "toggle" -> "&b";
            default -> "&a";
        };
        return new Slot(INSIDE[index], type, material(item), color + name, lore, disabled, item);
    }

    /** The item in the middle of the confirm dialog: the action text, then the price. */
    static List<String> confirmLore(JsonObject item, String text, Function<String, String> label) {
        List<String> lore = new ArrayList<>();
        wrap(text).forEach(l -> lore.add("&7" + l));
        if (!str(item, "price_label").isEmpty()) {
            lore.add("");
            lore.add("&6" + label.apply("menu.price") + ": " + str(item, "price_label"));
        }
        return lore;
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
