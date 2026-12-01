package com.flutemc.link.util;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Paper's region schedulers. Folia has no main thread and refuses the Bukkit scheduler; Paper runs the
 * global and player schedulers on its main thread, so one code path serves both. Console commands and
 * server-wide state go to {@link #global}, anything touching one player to {@link #player}.
 */
public final class Scheduler {

    private final Plugin plugin;

    public Scheduler(Plugin plugin) {
        this.plugin = plugin;
    }

    public void global(Runnable task) {
        Bukkit.getGlobalRegionScheduler().execute(plugin, task);
    }

    public ScheduledTask globalTimer(Runnable task, long delayTicks, long periodTicks) {
        return Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, t -> task.run(), Math.max(1, delayTicks), periodTicks);
    }

    /** Runs {@code task} in the player's region, or {@code retired} when the player left before it could. */
    public void player(Player player, Runnable task, Runnable retired) {
        if (player.getScheduler().run(plugin, t -> task.run(), retired) == null) retired.run();
    }

    public void async(Runnable task) {
        Bukkit.getAsyncScheduler().runNow(plugin, t -> task.run());
    }

    public ScheduledTask asyncLater(Runnable task, long seconds) {
        return Bukkit.getAsyncScheduler().runDelayed(plugin, t -> task.run(), Math.max(1, seconds), TimeUnit.SECONDS);
    }

    public ScheduledTask asyncTimer(Runnable task, long periodSeconds) {
        return Bukkit.getAsyncScheduler().runAtFixedRate(plugin, t -> task.run(), periodSeconds, periodSeconds, TimeUnit.SECONDS);
    }

    public <T> CompletableFuture<T> onGlobal(Supplier<T> work) {
        CompletableFuture<T> out = new CompletableFuture<>();
        global(() -> complete(out, work));
        return out;
    }

    /** Completes with null when the player left first. */
    public <T> CompletableFuture<T> onPlayer(Player player, Supplier<T> work) {
        CompletableFuture<T> out = new CompletableFuture<>();
        player(player, () -> complete(out, work), () -> out.complete(null));
        return out;
    }

    private static <T> void complete(CompletableFuture<T> out, Supplier<T> work) {
        try {
            out.complete(work.get());
        } catch (Throwable t) {
            out.completeExceptionally(t);
        }
    }
}
