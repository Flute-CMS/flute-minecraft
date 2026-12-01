package com.flutemc.link.menu;

import com.flutemc.link.i18n.Messages;
import com.flutemc.link.util.Scheduler;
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
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Method;
import java.util.function.IntConsumer;

/** A chest window of the plugin (the site menu, {@code /report}) drawn as a Bukkit inventory. */
public final class MenuGui implements InventoryHolder, MenuSession.Screen {

    private static final Method HIDE_TOOLTIP = hideTooltip();

    private final Player player;
    private final IntConsumer click;
    private Inventory inventory;

    public MenuGui(Player player, IntConsumer click) {
        this.player = player;
        this.click = click;
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inventory;
    }

    @Override
    public boolean isViewing() {
        return player.isOnline() && player.getOpenInventory().getTopInventory().getHolder() == this;
    }

    @Override
    public void close() {
        player.closeInventory();
    }

    @Override
    public void show(MenuSession.Chest chest) {
        inventory = Bukkit.createInventory(this, chest.size(), Messages.render(chest.title()));
        chest.icons().forEach((slot, icon) -> inventory.setItem(slot, item(icon)));
        player.openInventory(inventory);
    }

    private ItemStack item(MenuSession.Icon icon) {
        Material m = Material.matchMaterial(icon.material());
        if (m == null || !m.isItem() || m.isAir()) m = Material.matchMaterial(icon.fallback());
        ItemStack stack = new ItemStack(m == null ? Material.PAPER : m);
        ItemMeta meta = stack.getItemMeta();
        if (meta == null) return stack;
        meta.displayName(icon.name().isEmpty() ? Component.empty() : Messages.render(icon.name()).decoration(TextDecoration.ITALIC, false));
        meta.lore(icon.lore().stream().map(t -> Messages.render(t).decoration(TextDecoration.ITALIC, false)).toList());
        if (icon.head() != null && meta instanceof SkullMeta skull) {
            Player owner = Bukkit.getPlayer(icon.head());
            skull.setOwningPlayer(owner != null ? owner : Bukkit.getOfflinePlayer(icon.head()));
        }
        if (icon.pane() && HIDE_TOOLTIP != null) {
            try {
                HIDE_TOOLTIP.invoke(meta, true);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        stack.setItemMeta(meta);
        return stack;
    }

    /** {@code ItemMeta#setHideTooltip} exists from 1.20.5; older servers show the pane's empty name. */
    private static Method hideTooltip() {
        try {
            return ItemMeta.class.getMethod("setHideTooltip", boolean.class);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    /** Cancels every interaction with a menu inventory and routes top-inventory clicks. */
    public static final class Clicks implements Listener {
        private final Scheduler scheduler;

        public Clicks(Scheduler scheduler) {
            this.scheduler = scheduler;
        }

        @EventHandler
        public void onClick(InventoryClickEvent e) {
            if (!(e.getInventory().getHolder() instanceof MenuGui gui)) return;
            e.setCancelled(true);
            if (e.getRawSlot() >= 0 && e.getRawSlot() < e.getInventory().getSize() && e.getWhoClicked() == gui.player) {
                int slot = e.getRawSlot();
                // opening another inventory inside a click event is unsafe: do it next tick
                scheduler.player(gui.player, () -> gui.click.accept(slot), () -> { });
            }
        }

        @EventHandler
        public void onDrag(InventoryDragEvent e) {
            if (e.getInventory().getHolder() instanceof MenuGui) e.setCancelled(true);
        }
    }
}
