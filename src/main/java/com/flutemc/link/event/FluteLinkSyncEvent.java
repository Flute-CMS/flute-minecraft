package com.flutemc.link.event;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * Fired on the main thread after every successful sync cycle. Listeners can
 * inspect the number of queued commands or simply use this as a tick for
 * periodic CMS-driven work.
 *
 * <p>Not cancellable — sync has already completed.
 */
public final class FluteLinkSyncEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final int commandsQueued;
    private final boolean maintenance;

    public FluteLinkSyncEvent(int commandsQueued, boolean maintenance) {
        this.commandsQueued = commandsQueued;
        this.maintenance = maintenance;
    }

    public int commandsQueued() { return commandsQueued; }
    public boolean maintenance() { return maintenance; }

    @NotNull
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static @NotNull HandlerList getHandlerList() { return HANDLERS; }
}
