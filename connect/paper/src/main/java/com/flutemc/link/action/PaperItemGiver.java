package com.flutemc.link.action;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** {@link ItemGiveRules} on Bukkit's inventory; runs in the player's region. */
public final class PaperItemGiver implements ItemGiver {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.builder().character('&').hexColors().build();

    private final Function<Player, Component> noRoomNotice;

    public PaperItemGiver(Function<Player, Component> noRoomNotice) {
        this.noRoomNotice = noRoomNotice;
    }

    @Override
    public ActionExecutor.Result give(UUID uuid, ItemGiveRules.Spec spec) {
        ItemStack proto = prototype(spec);
        List<Integer> stacks = ItemGiveRules.stacks(spec.amount(), proto.getMaxStackSize());
        Player player = Bukkit.getPlayer(uuid);
        if (player == null) return ActionExecutor.Result.defer();
        if (player.isDead()) return ItemGiveRules.dead();

        PlayerInventory inventory = player.getInventory();
        boolean fits = room(proto, inventory.getStorageContents()) >= spec.amount();
        if (!fits && !spec.drop()) {
            player.sendMessage(noRoomNotice.apply(player));
            return ItemGiveRules.full();
        }
        List<ItemStack> give = new ArrayList<>();
        for (int n : stacks) {
            ItemStack s = proto.clone();
            s.setAmount(n);
            give.add(s);
        }
        drop(player, inventory.addItem(give.toArray(ItemStack[]::new)).values());
        return ActionExecutor.Result.done();
    }

    /** Whatever the inventory did not take lies at the player's feet rather than being lost. */
    private static void drop(Player player, Collection<ItemStack> leftovers) {
        for (ItemStack s : leftovers) player.getWorld().dropItem(player.getLocation(), s);
    }

    private static int room(ItemStack proto, ItemStack[] storage) {
        int max = proto.getMaxStackSize();
        List<Integer> same = new ArrayList<>();
        int empty = 0;
        for (ItemStack s : storage) {
            if (s == null || s.getType().isAir()) empty++;
            else if (s.isSimilar(proto)) same.add(s.getAmount());
        }
        return ItemGiveRules.room(max, same, empty);
    }

    /** One item, built by the server's own parser; an id or components it does not know are invalid_args. */
    private static ItemStack prototype(ItemGiveRules.Spec spec) {
        ItemStack stack;
        if (spec.components().isEmpty()) {
            Material m = Material.matchMaterial(spec.item());
            if (m == null || !m.isItem() || m.isAir()) throw new IllegalArgumentException("item");
            stack = new ItemStack(m);
        } else {
            stack = Bukkit.getItemFactory().createItemStack(spec.item() + spec.components());
            if (stack.getType().isAir()) throw new IllegalArgumentException("item");
            stack.setAmount(1);
        }
        if (!spec.name().isEmpty()) {
            ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
                meta.displayName(LEGACY.deserialize(spec.name()).decoration(TextDecoration.ITALIC, false));
                stack.setItemMeta(meta);
            }
        }
        return stack;
    }
}
