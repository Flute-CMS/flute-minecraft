package com.flutemc.link.mod;

import com.flutemc.link.action.ActionExecutor;
import com.flutemc.link.action.ItemGiveRules;
import com.flutemc.link.action.ItemGiver;
import com.flutemc.link.platform.Text;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/** {@link ItemGiveRules} on the vanilla inventory, items built by the {@code /give} parser; main thread. */
public final class ModItemGiver implements ItemGiver {

    private final ModServer server;
    private final Consumer<UUID> noRoomNotice;

    public ModItemGiver(ModServer server, Consumer<UUID> noRoomNotice) {
        this.server = server;
        this.noRoomNotice = noRoomNotice;
    }

    @Override
    public ActionExecutor.Result give(UUID uuid, ItemGiveRules.Spec spec) {
        ItemStack proto = prototype(spec);
        List<Integer> stacks = ItemGiveRules.stacks(spec.amount(), proto.getMaxStackSize());
        ServerPlayer player = server.player(uuid);
        if (player == null) return ActionExecutor.Result.defer();
        if (player.isDeadOrDying()) return ItemGiveRules.dead();

        Inventory inventory = player.getInventory();
        if (room(proto, inventory) < spec.amount() && !spec.drop()) {
            noRoomNotice.accept(uuid);
            return ItemGiveRules.full();
        }
        for (int n : stacks) {
            ItemStack s = proto.copyWithCount(n);
            inventory.add(s);   // takes what fits and leaves the rest in s
            if (!s.isEmpty()) player.spawnAtLocation(player.level(), s);
        }
        return ActionExecutor.Result.done();
    }

    private static int room(ItemStack proto, Inventory inventory) {
        List<Integer> same = new ArrayList<>();
        int empty = 0;
        for (ItemStack s : inventory.getNonEquipmentItems()) {
            if (s.isEmpty()) empty++;
            else if (ItemStack.isSameItemSameComponents(s, proto)) same.add(s.getCount());
        }
        return ItemGiveRules.room(proto.getMaxStackSize(), same, empty);
    }

    /** One item, built like {@code /give} builds it; an id or components it does not know are invalid_args. */
    private ItemStack prototype(ItemGiveRules.Spec spec) {
        ItemStack stack;
        try {
            stack = new ItemParser(server.server().registryAccess())
                    .parse(new StringReader(spec.item() + spec.components())).createItemStack(1);
        } catch (CommandSyntaxException e) {
            throw new IllegalArgumentException("item");
        }
        if (stack.isEmpty()) throw new IllegalArgumentException("item");
        if (!spec.name().isEmpty()) stack.set(DataComponents.CUSTOM_NAME, TextRenderer.upright(Text.legacy(spec.name())));
        return stack;
    }
}
