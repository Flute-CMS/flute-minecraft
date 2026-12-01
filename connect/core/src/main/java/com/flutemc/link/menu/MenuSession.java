package com.flutemc.link.menu;

import com.flutemc.link.platform.Text;
import com.google.gson.JsonObject;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.IntConsumer;

/**
 * One player's open menu: pages are chests, entries are items ({@link MenuLayout}), the bottom row navigates,
 * plus a confirm dialog for {@code confirm} actions and answers. Every click on a button or toggle is posted to
 * the site. Runs on the player's thread; the platform only draws the {@link Chest} and reports clicks.
 */
public final class MenuSession {

    static final int CONFIRM_SIZE = 27;
    private static final int[] CONFIRM = {10, 11, 12};
    private static final int[] CANCEL = {14, 15, 16};

    /** One slot: a Minecraft item id (no namespace, upper case), the id to use when the server lacks it; {@code head}: whose skin a player head wears. */
    public record Icon(String material, String fallback, Text name, List<Text> lore, UUID head, boolean pane) {}

    public record Chest(Text title, int size, Map<Integer, Icon> icons) {}

    /** The platform's inventory window for one session. */
    public interface Screen {
        /** Opens (or replaces) the window with {@code chest}. */
        void show(Chest chest);

        /** The player still looks at this session's window. */
        boolean isViewing();

        void close();
    }

    private final MenuService service;
    private final UUID player;
    private final Screen screen;
    private final Deque<String> trail = new ArrayDeque<>();   // ids of parent pages
    private JsonObject root;
    private JsonObject page;
    private int pageIndex;
    private MenuLayout.View view;
    private JsonObject confirming;
    private boolean busy;

    MenuSession(MenuService service, UUID player, BiFunction<UUID, IntConsumer, Screen> screen, JsonObject root, JsonObject page) {
        this.service = service;
        this.player = player;
        this.root = root;
        this.page = page;
        this.screen = screen.apply(player, this::click);
    }

    public UUID player() { return player; }

    void busy(boolean b) { busy = b; }

    boolean isViewing() { return screen.isViewing(); }

    void close() { screen.close(); }

    /** New tree after a refresh: stay on the same page when it still exists. */
    void reload(JsonObject newRoot) {
        root = newRoot;
        JsonObject same = MenuLayout.find(newRoot, MenuLayout.str(page, "id"));
        page = same != null ? same : newRoot;
        if (same == null) trail.clear();
        confirming = null;
        render();
    }

    void render() {
        confirming = null;
        boolean atRoot = MenuLayout.str(page, "id").equals(MenuLayout.str(root, "id"));
        Function<String, String> label = service.label(player);
        view = MenuLayout.build(page, pageIndex, atRoot, label);
        pageIndex = view.page();
        Map<Integer, Icon> icons = new LinkedHashMap<>();
        for (int i = 0; i < MenuLayout.SIZE; i++) {
            if (i >= MenuLayout.SLOT_BACK) icons.put(i, pane("BLACK_STAINED_GLASS_PANE"));
            else if (MenuLayout.isFrame(i)) icons.put(i, pane("GRAY_STAINED_GLASS_PANE"));
        }
        icons.put(MenuLayout.SLOT_HEADER, icon(view.header()));
        for (MenuLayout.Slot s : view.slots()) icons.put(s.slot(), icon(s));
        if (!trail.isEmpty()) icons.put(MenuLayout.SLOT_BACK, button("ARROW", "ARROW", "menu.back"));
        if (view.hasPrev()) icons.put(MenuLayout.SLOT_PREV, button("SPECTRAL_ARROW", "ARROW", "menu.prev"));
        if (view.hasNext()) icons.put(MenuLayout.SLOT_NEXT, button("SPECTRAL_ARROW", "ARROW", "menu.next"));
        icons.put(MenuLayout.SLOT_CLOSE, button("BARRIER", "BARRIER", "menu.close"));
        screen.show(new Chest(Text.legacy(view.title()), MenuLayout.SIZE, icons));
    }

    void showConfirm(JsonObject item, String text) {
        confirming = item;
        Map<Integer, Icon> icons = new LinkedHashMap<>();
        for (int i = 0; i < CONFIRM_SIZE; i++) if (i < 9 || i > 17) icons.put(i, pane("GRAY_STAINED_GLASS_PANE"));
        List<Text> lore = MenuLayout.wrap(text).stream().map(l -> Text.legacy("&7" + l)).toList();
        Icon yes = new Icon("LIME_CONCRETE", "LIME_WOOL", service.text(player, "menu.confirm"), lore, null, false);
        for (int at : CONFIRM) icons.put(at, yes);
        String material = MenuLayout.material(item);
        icons.put(13, new Icon(material, MenuLayout.defaultMaterial(MenuLayout.str(item, "type")),
                Text.legacy("&f" + MenuLayout.str(item, "label")),
                MenuLayout.confirmLore(item, text, service.label(player)).stream().map(Text::legacy).toList(),
                "PLAYER_HEAD".equals(material) ? player : null, false));
        Icon no = button("RED_CONCRETE", "RED_WOOL", "menu.cancel");
        for (int at : CANCEL) icons.put(at, no);
        screen.show(new Chest(service.text(player, "menu.confirm-title"), CONFIRM_SIZE, icons));
    }

    /** A click on the top inventory; the platform calls it on the player's thread, after the click event. */
    public void click(int slot) {
        if (busy) return;
        if (confirming != null) {
            if (slot >= CONFIRM[0] && slot <= CONFIRM[2]) service.post(this, confirming, Map.of("confirmed", true));
            else if (slot >= CANCEL[0] && slot <= CANCEL[2]) render();
            return;
        }
        switch (slot) {
            case MenuLayout.SLOT_BACK -> {
                if (trail.isEmpty()) return;
                JsonObject parent = MenuLayout.find(root, trail.pop());
                page = parent != null ? parent : root;
                pageIndex = 0;
                render();
                return;
            }
            case MenuLayout.SLOT_PREV -> { if (view.hasPrev()) { pageIndex--; render(); } return; }
            case MenuLayout.SLOT_NEXT -> { if (view.hasNext()) { pageIndex++; render(); } return; }
            case MenuLayout.SLOT_CLOSE -> { screen.close(); return; }
            default -> { }
        }
        MenuLayout.Slot s = view.slots().stream().filter(x -> x.slot() == slot).findFirst().orElse(null);
        if (s == null) return;
        JsonObject node = s.item();
        if (s.disabled() && !"page".equals(s.type())) {
            if (!"info".equals(s.type())) {
                String reason = MenuLayout.str(node, "reason");
                service.say(player, Text.legacy("&c" + (reason.isEmpty() ? service.label(player).apply("menu.locked") : reason)));
            }
            return;
        }
        switch (s.type()) {
            case "page" -> {
                trail.push(MenuLayout.str(page, "id"));
                page = node;
                pageIndex = 0;
                render();
            }
            case "toggle" -> {
                boolean value = node.has("value") && node.get("value").getAsBoolean();
                service.post(this, node, Map.of("value", !value));
            }
            case "button" -> {
                JsonObject action = node.get("action") instanceof JsonObject a ? a : new JsonObject();
                if ("confirm".equals(MenuLayout.str(action, "type"))) showConfirm(node, MenuLayout.str(action, "text"));
                else service.post(this, node, Map.of());
            }
            default -> { }   // info: not selectable
        }
    }

    private Icon icon(MenuLayout.Slot s) {
        return new Icon(s.material(), MenuLayout.defaultMaterial(s.type()), Text.legacy(s.name()),
                s.lore().stream().map(Text::legacy).toList(), "PLAYER_HEAD".equals(s.material()) ? player : null, false);
    }

    private Icon button(String material, String fallback, String key) {
        return new Icon(material, fallback, service.text(player, key), List.of(), null, false);
    }

    static Icon pane(String material) {
        return new Icon(material, material, Text.legacy(""), List.of(), null, true);
    }
}
