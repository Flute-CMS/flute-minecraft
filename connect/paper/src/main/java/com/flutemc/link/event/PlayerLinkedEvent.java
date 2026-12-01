package com.flutemc.link.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Fired on the main thread once the CMS confirms a player successfully
 * linked their in-game account to a website account via
 * {@code /link <code>} (or {@code /flutelink link <code>}).
 *
 * <p>Plugins can use this to grant rewards, log to DB, announce, etc.
 */
public final class PlayerLinkedEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final String websiteUser;

    public PlayerLinkedEvent(@NotNull Player player, @Nullable String websiteUser) {
        this.player = player;
        this.websiteUser = websiteUser;
    }

    public @NotNull Player player() { return player; }
    public @Nullable String websiteUser() { return websiteUser; }

    @NotNull
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static @NotNull HandlerList getHandlerList() { return HANDLERS; }
}
