package com.flutemc.link.task;

import com.flutemc.link.api.ApiClient;
import com.flutemc.link.api.ApiException;
import com.flutemc.link.api.dto.VoteGoal;
import com.flutemc.link.event.FluteLinkSyncEvent;
import com.flutemc.link.menu.MenuService;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.queue.LinkCommand;
import com.flutemc.link.service.ServerInfoService;
import com.flutemc.link.service.SiteDataCache;
import com.flutemc.link.service.VoteGoalCache;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

/**
 * Heartbeat loop (PROTOCOL.md §3): main-thread snapshot → POST /link/sync with pending
 * acks → queue new commands. Reschedules itself after {@code next_sync} seconds and
 * backs off on 429/5xx (honouring {@code Retry-After}).
 */
public final class SyncTask {

    static final int DEFAULT_NEXT = 30;
    static final int MAX_BACKOFF = 300;

    private final Plugin plugin;
    private final ApiClient api;
    private final CommandQueue queue;
    private final ServerInfoService info;
    private final MenuService menus;
    private final VoteGoalCache voteGoals;
    private final SiteDataCache siteData;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean earlyQueued = new AtomicBoolean(false);

    private volatile BukkitTask scheduled;
    private volatile boolean stopped;
    private volatile int failures;
    private volatile long lastSyncMillis;
    private volatile boolean lastSyncOk;
    private volatile String lastError = "";
    private volatile boolean maintenance;
    private volatile int serverId;

    public SyncTask(Plugin plugin, ApiClient api, CommandQueue queue, ServerInfoService info,
                    MenuService menus, VoteGoalCache voteGoals, SiteDataCache siteData) {
        this.plugin = plugin;
        this.api = api;
        this.queue = queue;
        this.info = info;
        this.menus = menus;
        this.voteGoals = voteGoals;
        this.siteData = siteData;
    }

    public void start() {
        schedule(1);
    }

    public void stop() {
        stopped = true;
        BukkitTask t = scheduled;
        if (t != null) t.cancel();
    }

    /** Extra sync now (join, purchase, admin command); the regular schedule is untouched. */
    public CompletableFuture<Boolean> syncNow() {
        return CompletableFuture.supplyAsync(() -> cycle() >= 0,
                r -> Bukkit.getScheduler().runTaskAsynchronously(plugin, r));
    }

    /**
     * Join / quit: one extra sync ~1 s later, however many players come and go meanwhile — the site
     * then sees the new online list and re-delivers {@code require_online} commands at once.
     */
    public void requestEarlySync() {
        if (stopped || !earlyQueued.compareAndSet(false, true)) return;
        Bukkit.getScheduler().runTaskLaterAsynchronously(plugin, () -> {
            earlyQueued.set(false);
            if (cycle() < 0) requestEarlySync();   // a sync was in flight (maybe snapshotted before the join)
        }, 20L);
    }

    private void schedule(long seconds) {
        if (stopped) return;
        scheduled = Bukkit.getScheduler().runTaskLaterAsynchronously(plugin, () -> {
            long next = cycle();
            schedule(next < 0 ? 1 : next);
        }, Math.max(1, seconds) * 20L);
    }

    /** @return seconds until the next sync, or -1 when another cycle was already running. */
    long cycle() {
        if (!running.compareAndSet(false, true)) return -1;
        try {
            Map<String, Object> body = Bukkit.getScheduler()
                    .callSyncMethod(plugin, info::snapshot).get(10, TimeUnit.SECONDS);
            List<CommandQueue.Ack> acks = queue.pendingAcks(100);
            body.put("acks", acks.stream().map(CommandQueue.Ack::toWire).toList());

            JsonObject data = api.sync(body);
            queue.confirmAcks(acks);
            int queued = handle(data);
            queue.save();

            failures = 0;
            lastSyncOk = true;
            lastError = "";
            lastSyncMillis = System.currentTimeMillis();
            fireSyncEvent(queued);

            int next = data.has("next_sync") ? data.get("next_sync").getAsInt() : DEFAULT_NEXT;
            if (!queue.pendingAcks(1).isEmpty()) next = Math.min(next, 5);   // results still to report
            return Math.max(1, Math.min(next, MAX_BACKOFF));
        } catch (ApiException e) {
            lastSyncOk = false;
            lastError = e.code();
            return backoff(e);
        } catch (Exception e) {
            lastSyncOk = false;
            lastError = e.getClass().getSimpleName();
            plugin.getLogger().log(Level.WARNING, "sync failed", e);
            return backoff(null);
        } finally {
            running.set(false);
        }
    }

    private long backoff(ApiException e) {
        int n = ++failures;
        if (e != null && !e.retryable()) {
            if (n == 1 || n % 20 == 0) {
                plugin.getLogger().warning("site refused the sync: " + e.code() + " (" + e.getMessage()
                        + ")" + (e.httpStatus() == 401 ? " — check the token / signature setting, "
                        + "then /flutelink setup <url> <token>" : ""));
            }
            return 60;
        }
        if (n == 1 || n % 10 == 0) {
            plugin.getLogger().warning("site unreachable (" + (e == null ? "error" : e.getMessage())
                    + "), retrying with backoff");
        }
        long wait = Math.min(MAX_BACKOFF, 5L << Math.min(6, n - 1));
        return e != null && e.retryAfterSeconds() > 0 ? Math.min(MAX_BACKOFF, e.retryAfterSeconds()) : wait;
    }

    private int handle(JsonObject data) {
        if (data.has("server_id")) serverId = data.get("server_id").getAsInt();
        maintenance = data.has("maintenance") && data.get("maintenance").getAsBoolean();
        if (menus != null) {
            menus.onSync(!data.has("menu_enabled") || data.get("menu_enabled").getAsBoolean(),
                    data.has("menu_version") && !data.get("menu_version").isJsonNull()
                            ? data.get("menu_version").getAsString() : "");
        }

        int queued = 0;
        long now = System.currentTimeMillis();
        if (data.get("commands") != null && data.get("commands").isJsonArray()) {
            for (JsonElement el : data.getAsJsonArray("commands")) {
                try {
                    if (queue.offer(LinkCommand.fromWire(el.getAsJsonObject(), now), now)) queued++;
                } catch (RuntimeException ex) {
                    plugin.getLogger().warning("unreadable command " + el + ": " + ex.getMessage());
                }
            }
        }
        if (queued > 0) plugin.getLogger().info("queued " + queued + " new command(s)");
        queue.prune(now);

        // Optional keys a site module may add to sync.data (PROTOCOL.md §3, LINK_SYNC_CONTRIBUTOR).
        JsonObject extra = data.get("data") instanceof JsonObject o ? o : new JsonObject();
        if (voteGoals != null) {
            voteGoals.update(extra.get("vote_goal") instanceof JsonObject g ? api.gson().fromJson(g, VoteGoal.class) : null);
        }
        if (siteData != null) {
            Map<String, Double> balances = extra.get("site_balances") instanceof JsonObject b
                    ? api.gson().fromJson(b, new TypeToken<Map<String, Double>>() {}.getType()) : null;
            List<String> tracked = extra.get("track_placeholders") != null && extra.get("track_placeholders").isJsonArray()
                    ? api.gson().fromJson(extra.get("track_placeholders"), new TypeToken<List<String>>() {}.getType())
                    : null;
            siteData.update(balances, tracked);
        }
        return queued;
    }

    private void fireSyncEvent(int queued) {
        boolean m = maintenance;
        Bukkit.getScheduler().runTask(plugin, () ->
                Bukkit.getPluginManager().callEvent(new FluteLinkSyncEvent(queued, m)));
    }

    public long lastSyncMillis() { return lastSyncMillis; }
    public boolean lastSyncOk()  { return lastSyncOk; }
    public String lastError()    { return lastError; }
    public boolean maintenance() { return maintenance; }
    public int serverId()        { return serverId; }
}
