package com.flutemc.link.task;

import com.flutemc.link.action.ActionExecutor;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.queue.LinkCommand;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Main-thread drain: runs up to {@code commandsPerTick} ready commands per tick and
 * records each outcome as an ack; the sync task delivers the acks.
 */
public final class CommandExecutorTask extends BukkitRunnable {

    private final Plugin plugin;
    private final CommandQueue queue;
    private final ActionExecutor executor;
    private final int perTick;
    private final boolean debug;

    public CommandExecutorTask(Plugin plugin, CommandQueue queue, ActionExecutor executor, int perTick, boolean debug) {
        this.plugin = plugin;
        this.queue = queue;
        this.executor = executor;
        this.perTick = perTick;
        this.debug = debug;
    }

    @Override
    public void run() {
        List<LinkCommand> batch = queue.takeReady(System.currentTimeMillis(), perTick, CommandExecutorTask::isOnline);
        for (LinkCommand c : batch) {
            if (debug) plugin.getLogger().info("executing " + c.describe());
            executor.execute(c).whenComplete((result, err) -> {
                if (err != null) {
                    plugin.getLogger().log(Level.WARNING, "command " + c.describe() + " crashed", err);
                    queue.complete(c, false, err.getClass().getSimpleName(), System.currentTimeMillis());
                } else if ("deferred".equals(result.status())) {
                    queue.defer(c);
                } else {
                    if (!result.ok()) plugin.getLogger().warning("command " + c.describe()
                            + " failed: " + result.reason());
                    queue.complete(c, result.ok(), result.reason(), System.currentTimeMillis());
                }
                queue.save();
            });
        }
    }

    static boolean isOnline(LinkCommand c) {
        if (c.playerUuid() == null) return true;   // no player attached: nothing to wait for
        try {
            return Bukkit.getPlayer(UUID.fromString(c.playerUuid())) != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
