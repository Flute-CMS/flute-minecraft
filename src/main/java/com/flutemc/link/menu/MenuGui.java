package com.flutemc.link.menu;

import com.flutemc.link.i18n.Messages;
import com.google.gson.JsonObject;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/**
 * Chest GUI for one player's menu session: pages are inventories, entries are items
 * ({@link MenuLayout}), the bottom row navigates. Also a confirm dialog for
 * {@code confirm} actions/answers. Every click on a button/toggle is posted to the site.
 */
public final class MenuGui implements InventoryHolder {

    private final MenuService service;
    private final Player player;
    private final Deque<String> trail = new ArrayDeque<>();   // ids of parent pages
    private JsonObject root;
    private JsonObject page;
    private int pageIndex;
    private MenuLayout.View view;
    private Inventory inventory;
    private JsonObject confirming;
    private boolean busy;

    private MenuGui(MenuService service, Player player, JsonObject root, JsonObject page) {
        this.service = service;
        this.player = player;
        this.root = root;
        this.page = page;
    }

    static void open(MenuService service, Player player, JsonObject root, JsonObject page) {
        new MenuGui(service, player, root, page).render();
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    void busy(boolean b) { busy = b; }

    boolean isViewing() {
        return player.isOnline() && player.getOpenInventory().getTopInventory().getHolder() == this;
    }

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
        view = MenuLayout.build(page, pageIndex);
        pageIndex = view.page();
        Messages msg = service.messages();
        inventory = Bukkit.createInventory(this, MenuLayout.SIZE, MenuService.text(view.title()));
        for (MenuLayout.Slot s : view.slots()) {
            inventory.setItem(s.slot(), item(s.material(), MenuLayout.defaultMaterial(s.type()),
                    MenuService.text(s.name()), s.lore().stream().map(MenuService::text).toList(), "PLAYER_HEAD".equals(s.material())));
        }
        if (!trail.isEmpty()) inventory.setItem(MenuLayout.SLOT_BACK, item("ARROW", "ARROW", msg.get("menu.back"), List.of(), false));
        if (view.hasPrev()) inventory.setItem(MenuLayout.SLOT_PREV, item("SPECTRAL_ARROW", "ARROW", msg.get("menu.prev"), List.of(), false));
        if (view.hasNext()) inventory.setItem(MenuLayout.SLOT_NEXT, item("SPECTRAL_ARROW", "ARROW", msg.get("menu.next"), List.of(), false));
        inventory.setItem(MenuLayout.SLOT_CLOSE, item("BARRIER", "BARRIER", msg.get("menu.close"),
                view.description().stream().map(l -> MenuService.text("&7" + l)).toList(), false));
        player.openInventory(inventory);
    }

    void showConfirm(JsonObject item, String text) {
        Messages msg = service.messages();
        confirming = item;
        inventory = Bukkit.createInventory(this, 27, msg.get("menu.confirm-title"));
        List<Component> lore = MenuLayout.wrap(text).stream().map(l -> MenuService.text("&7" + l)).toList();
        inventory.setItem(11, item("LIME_CONCRETE", "LIME_WOOL", msg.get("menu.confirm"), lore, false));
        inventory.setItem(13, item("PAPER", "PAPER", MenuService.text("&f" + MenuLayout.str(item, "label")), lore, false));
        inventory.setItem(15, item("RED_CONCRETE", "RED_WOOL", msg.get("menu.cancel"), List.of(), false));
        player.openInventory(inventory);
    }

    private void click(int slot) {
        if (busy) return;
        if (confirming != null) {
            if (slot == 11) service.post(player, this, confirming, Map.of("confirmed", true));
            else if (slot == 15) render();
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
            case MenuLayout.SLOT_CLOSE -> { player.closeInventory(); return; }
            default -> { }
        }
        MenuLayout.Slot s = view.slots().stream().filter(x -> x.slot() == slot).findFirst().orElse(null);
        if (s == null) return;
        JsonObject node = s.item();
        switch (s.type()) {
            case "page" -> {
                trail.push(MenuLayout.str(page, "id"));
                page = node;
                pageIndex = 0;
                render();
            }
            case "toggle" -> {
                if (s.disabled()) return;
                boolean value = node.has("value") && node.get("value").getAsBoolean();
                service.post(player, this, node, Map.of("value", !value));
            }
            case "button" -> {
                if (s.disabled()) {
                    String reason = MenuLayout.str(node, "reason");
                    if (!reason.isEmpty()) player.sendMessage(MenuService.text("&c" + reason));
                    return;
                }
                JsonObject action = node.get("action") instanceof JsonObject a ? a : new JsonObject();
                if ("confirm".equals(MenuLayout.str(action, "type"))) {
                    showConfirm(node, MenuLayout.str(action, "text"));
                } else {
                    service.post(player, this, node, Map.of());
                }
            }
            default -> { }   // info: not selectable
        }
    }

    private ItemStack item(String material, String fallback, Component name, List<Component> lore, boolean ownHead) {
        Material m = Material.matchMaterial(material);
        if (m == null || !m.isItem() || m.isAir()) m = Material.matchMaterial(fallback);
        ItemStack stack = new ItemStack(m == null ? Material.PAPER : m);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(name.decoration(TextDecoration.ITALIC, false));
            meta.lore(lore.stream().map(c -> c.decoration(TextDecoration.ITALIC, false)).toList());
            if (ownHead && meta instanceof SkullMeta skull) skull.setOwningPlayer(player);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    /** Cancels every interaction with a menu inventory and routes top-inventory clicks. */
    public static final class Clicks implements Listener {
        private final Plugin plugin;

        public Clicks(Plugin plugin) {
            this.plugin = plugin;
        }

        @EventHandler
        public void onClick(InventoryClickEvent e) {
            if (!(e.getInventory().getHolder() instanceof MenuGui gui)) return;
            e.setCancelled(true);
            if (e.getRawSlot() >= 0 && e.getRawSlot() < e.getInventory().getSize()
                    && e.getWhoClicked() == gui.player) {
                int slot = e.getRawSlot();
                // opening another inventory inside a click event is unsafe: do it next tick
                Bukkit.getScheduler().runTask(plugin, () -> gui.click(slot));
            }
        }

        @EventHandler
        public void onDrag(InventoryDragEvent e) {
            if (e.getInventory().getHolder() instanceof MenuGui) e.setCancelled(true);
        }
    }
}
