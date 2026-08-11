package com.flutemc.link.task;

import com.flutemc.link.api.ApiClient;
import com.flutemc.link.api.ApiException;
import com.flutemc.link.api.dto.SyncRequest;
import com.flutemc.link.api.dto.SyncResponse;
import com.flutemc.link.event.FluteLinkSyncEvent;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.queue.PendingCommand;
import com.flutemc.link.service.ResponseApplier;
import com.flutemc.link.service.ServerInfoService;
import com.flutemc.link.service.SiteDataCache;
import com.flutemc.link.service.VoteGoalCache;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

/**
 * Periodic async task: main-thread snapshot → POST → enqueue commands +
 * apply balances / kicks / announcements + fire {@link FluteLinkSyncEvent}.
 *
 * Re-entrancy is guarded so a slow HTTP call cannot pile up parallel cycles.
 */
public final class SyncTask extends BukkitRunnable {

    private final Plugin plugin;
    private final ApiClient api;
    private final CommandQueue queue;
    private final ServerInfoService info;
    private final ResponseApplier applier;
    private final VoteGoalCache voteGoals;
    private final SiteDataCache siteData;
    private final AtomicBoolean running = new AtomicBoolean(false);

    private volatile long lastSyncMillis = 0L;
    private volatile boolean lastSyncOk = false;
    private volatile boolean maintenance = false;

    public SyncTask(Plugin plugin, ApiClient api, CommandQueue queue,
                    ServerInfoService info, ResponseApplier applier,
                    VoteGoalCache voteGoals,
                    SiteDataCache siteData) {
        this.plugin = plugin;
        this.api = api;
        this.queue = queue;
        this.info = info;
        this.applier = applier;
        this.voteGoals = voteGoals;
        this.siteData = siteData;
    }

    @Override
    public void run() {
        cycle().exceptionally(err -> {
            plugin.getLogger().log(Level.WARNING,
                    "[FluteMCLink] sync cycle failed: " + err.getMessage());
            return null;
        });
    }

    public CompletableFuture<Boolean> syncNow() {
        return cycle();
    }

    private CompletableFuture<Boolean> cycle() {
        if (!running.compareAndSet(false, true)) {
            return CompletableFuture.completedFuture(false);
        }
        CompletableFuture<Boolean> out = new CompletableFuture<>();
        Executor mainThread = mainThreadExecutor();

        CompletableFuture
                .supplyAsync(info::snapshot, mainThread)
                .thenApplyAsync(this::callApi)
                .whenComplete((resp, err) -> {
                    try {
                        if (err != null) {
                            lastSyncOk = false;
                            out.completeExceptionally(err);
                            return;
                        }
                        int newlyQueued = handleResponse(resp);
                        lastSyncOk = true;
                        lastSyncMillis = System.currentTimeMillis();
                        fireSyncEvent(newlyQueued, resp != null && resp.maintenance());
                        out.complete(true);
                    } finally {
                        running.set(false);
                    }
                });
        return out;
    }

    private SyncResponse callApi(SyncRequest req) {
        try {
            return api.sync(req);
        } catch (ApiException e) {
            throw new RuntimeException(e);
        }
    }

    private int handleResponse(SyncResponse resp) {
        if (resp == null || !resp.isOk()) {
            plugin.getLogger().warning("[FluteMCLink] bad sync response: "
                    + (resp == null ? "null" : resp.status()));
            return 0;
        }
        this.maintenance = resp.maintenance();
        int accepted = 0;
        if (!resp.commands().isEmpty()) {
            List<PendingCommand> batch = new ArrayList<>(resp.commands().size());
            for (var dto : resp.commands()) batch.add(PendingCommand.from(dto));
            accepted = queue.offerAll(batch);
            if (accepted > 0) {
                plugin.getLogger().info("[FluteMCLink] queued " + accepted + " new command(s)");
            }
        }
        if (voteGoals != null) {
            voteGoals.update(resp.voteGoal());
        }
        if (siteData != null) {
            siteData.update(resp.siteBalances(), resp.trackPlaceholders());
        }
        applier.apply(resp);
        return accepted;
    }

    private void fireSyncEvent(int newlyQueued, boolean maintenance) {
        Bukkit.getScheduler().runTask(plugin, () ->
                Bukkit.getPluginManager().callEvent(
                        new FluteLinkSyncEvent(newlyQueued, maintenance)));
    }

    private Executor mainThreadExecutor() {
        return r -> Bukkit.getScheduler().runTask(plugin, r);
    }

    public long lastSyncMillis()  { return lastSyncMillis; }
    public boolean lastSyncOk()   { return lastSyncOk; }
    public boolean maintenance()  { return maintenance; }
}
