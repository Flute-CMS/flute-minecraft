package com.flutemc.link.action;

import java.util.UUID;

/** {@code minecraft.item.give} on one platform; called where the player lives. */
public interface ItemGiver {

    /** @throws IllegalArgumentException for an item or components the server does not know */
    ActionExecutor.Result give(UUID player, ItemGiveRules.Spec spec);
}
