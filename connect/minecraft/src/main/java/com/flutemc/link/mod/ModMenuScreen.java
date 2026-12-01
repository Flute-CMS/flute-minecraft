package com.flutemc.link.mod;

import com.flutemc.link.menu.MenuSession;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.UUID;
import java.util.function.IntConsumer;

/** A chest window of the mod (the site menu, {@code /report}) as a vanilla chest that nothing can be taken out of. */
public final class ModMenuScreen implements MenuSession.Screen {

    private final ModServer server;
    private final UUID player;
    private final IntConsumer click;
    private Locked open;

    public ModMenuScreen(ModServer server, UUID player, IntConsumer click) {
        this.server = server;
        this.player = player;
        this.click = click;
    }

    @Override
    public void show(MenuSession.Chest chest) {
        ServerPlayer p = server.player(player);
        if (p == null) return;
        int rows = chest.size() / 9;
        SimpleContainer items = new SimpleContainer(chest.size());
        chest.icons().forEach((slot, icon) -> items.setItem(slot, item(icon)));
        p.openMenu(new SimpleMenuProvider((id, inventory, who) -> open = new Locked(
                rows == 3 ? MenuType.GENERIC_9x3 : MenuType.GENERIC_9x6, id, inventory, items, rows),
                TextRenderer.render(chest.title())));
    }

    @Override
    public boolean isViewing() {
        ServerPlayer p = server.player(player);
        return p != null && open != null && p.containerMenu == open;
    }

    @Override
    public void close() {
        ServerPlayer p = server.player(player);
        if (p != null && isViewing()) p.closeContainer();
    }

    private ItemStack item(MenuSession.Icon icon) {
        ItemStack stack = new ItemStack(item(icon.material(), icon.fallback()));
        stack.set(DataComponents.CUSTOM_NAME, TextRenderer.upright(icon.name()));
        if (!icon.lore().isEmpty()) stack.set(DataComponents.LORE, new ItemLore(icon.lore().stream().map(TextRenderer::upright).toList()));
        ServerPlayer owner = icon.head() == null ? null : server.player(icon.head());
        if (owner != null) stack.set(DataComponents.PROFILE, ResolvableProfile.createResolved(owner.getGameProfile()));
        if (icon.pane()) stack.set(DataComponents.TOOLTIP_DISPLAY, new TooltipDisplay(true, new LinkedHashSet<>()));
        return stack;
    }

    private static Item item(String material, String fallback) {
        for (String id : new String[]{material, fallback}) {
            Identifier key = Identifier.tryParse(id.toLowerCase(Locale.ROOT));
            Item item = key == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(key);
            if (item != Items.AIR) return item;
        }
        return Items.PAPER;
    }

    /** Every click is cancelled and handed to the session; the client is then told the real contents again. */
    private final class Locked extends ChestMenu {

        private final int size;

        Locked(MenuType<?> type, int id, net.minecraft.world.entity.player.Inventory inventory, SimpleContainer items, int rows) {
            super(type, id, inventory, items, rows);
            this.size = rows * 9;
        }

        @Override
        public void clicked(int slot, int button, ContainerInput input, Player who) {
            // opening another chest inside the click handler is unsafe: the session runs after it
            if (slot >= 0 && slot < size && (input == ContainerInput.PICKUP || input == ContainerInput.QUICK_MOVE)) server.runFor(player, () -> click.accept(slot), () -> { });
            sendAllDataToRemote();
        }

        @Override
        public ItemStack quickMoveStack(Player who, int slot) {
            return ItemStack.EMPTY;
        }

        @Override
        public boolean stillValid(Player who) {
            return true;
        }
    }
}
