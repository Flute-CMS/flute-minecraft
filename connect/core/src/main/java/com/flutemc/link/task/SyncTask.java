package com.flutemc.link.task;

import com.flutemc.link.api.ApiClient;
import com.flutemc.link.api.ApiException;
import com.flutemc.link.api.dto.VoteGoal;
import com.flutemc.link.platform.GameServer;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.queue.LinkCommand;
import com.flutemc.link.service.SiteDataCache;
import com.flutemc.link.service.VoteGoalCache;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Heartbeat loop (PROTOCOL.md §3): snapshot (server state globally, each player in their region) →
 * POST /link/sync with pending acks → queue new commands. Reschedules itself after {@code next_sync} seconds and
 * backs off on 429/5xx (honouring {@code Retry-After}).
 */
public final class SyncTask {

    static final int DEFAULT_NEXT = 30;
    static final int MAX_BACKOFF = 300;

    static final int SNAPSHOT_SECONDS = 10;

    /** The state part of the sync body, read on the server's threads. */
    public interface Snapshot {
        /** Everything but {@code players}; global thread. */
        Map<String, Object> serverState();

        /** Online players the site may see; global thread. */
        List<UUID> players();

        /** One {@code players[]} entry, null when the player left; the player's thread. */
        Map<String, Object> player(UUID player);
    }

    /** What one successful sync told the server. */
    public record Synced(int queued, boolean maintenance, boolean menuEnabled, String menuVersion) {}

    private final Logger log;
    private final GameServer server;
    private final ApiClient api;
    private final CommandQueue queue;
    private final Snapshot info;
    private final Consumer<Synced> onSynced;
    private final VoteGoalCache voteGoals;
    private final SiteDataCache siteData;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean earlyQueued = new AtomicBoolean(false);

    private volatile GameServer.Task scheduled;
    private volatile boolean stopped;
    private volatile int failures;
    private volatile long lastSyncMillis;
    private volatile boolean lastSyncOk;
    private volatile String lastError = "";
    private volatile boolean maintenance;
    private volatile int serverId;

    /** @param onSynced runs on the global thread after each successful sync */
    public SyncTask(Logger log, GameServer server, ApiClient api, CommandQueue queue, Snapshot info,
                    Consumer<Synced> onSynced, VoteGoalCache voteGoals, SiteDataCache siteData) {
        this.log = log;
        this.server = server;
        this.api = api;
        this.queue = queue;
        this.info = info;
        this.onSynced = onSynced;
        this.voteGoals = voteGoals;
        this.siteData = siteData;
    }

    public void start() {
        schedule(1);
    }

    public void stop() {
        stopped = true;
        GameServer.Task t = scheduled;
        if (t != null) t.cancel();
    }

    /** Extra sync now (join, purchase, admin command); the regular schedule is untouched. */
    public CompletableFuture<Boolean> syncNow() {
        return CompletableFuture.supplyAsync(() -> cycle() >= 0, server::runAsync);
    }

    /**
     * Join / quit: one extra sync ~1 s later, however many players come and go meanwhile — the site
     * then sees the new online list and re-delivers {@code require_online} commands at once.
     */
    public void requestEarlySync() {
        if (stopped || !earlyQueued.compareAndSet(false, true)) return;
        server.runAsyncLater(() -> {
            earlyQueued.set(false);
            if (cycle() < 0) requestEarlySync();   // a sync was in flight (maybe snapshotted before the join)
        }, 1);
    }

    private void schedule(long seconds) {
        if (stopped) return;
        scheduled = server.runAsyncLater(() -> {
            long next = cycle();
            schedule(next < 0 ? 1 : next);
        }, seconds);
    }

    /** @return seconds until the next sync, or -1 when another cycle was already running. */
    long cycle() {
        if (!running.compareAndSet(false, true)) return -1;
        try {
            Map<String, Object> body = snapshot();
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
            Synced synced = new Synced(queued, maintenance,
                    !data.has("menu_enabled") || data.get("menu_enabled").getAsBoolean(),
                    data.has("menu_version") && !data.get("menu_version").isJsonNull() ? data.get("menu_version").getAsString() : "");
            server.runGlobal(() -> onSynced.accept(synced));

            int next = data.has("next_sync") ? data.get("next_sync").getAsInt() : DEFAULT_NEXT;
            if (!queue.pendingAcks(1).isEmpty()) next = Math.min(next, 5);   // results still to report
            return Math.max(1, Math.min(next, MAX_BACKOFF));
        } catch (ApiException e) {
            lastSyncOk = false;
            lastError = "unauthorized".equals(e.code()) ? e.code() + ": " + KEY_REFUSED : e.code();
            return backoff(e);
        } catch (Exception e) {
            lastSyncOk = false;
            lastError = e.getClass().getSimpleName();
            log.log(Level.WARNING, "sync failed", e);
            return backoff(null);
        } finally {
            running.set(false);
        }
    }

    private record Online(Map<String, Object> body, List<UUID> players) {}

    /**
     * A player whose region does not answer in time leaves the list incomplete: then the sync says
     * {@code full: false} and the site keeps the last full list instead of seeing everybody leave.
     */
    private Map<String, Object> snapshot() throws Exception {
        Online state = onGlobal(() -> new Online(info.serverState(), info.players())).get(SNAPSHOT_SECONDS, TimeUnit.SECONDS);
        List<CompletableFuture<Map<String, Object>>> each = state.players().stream().map(this::onPlayer).toList();
        Map<String, Object> body = state.body();
        try {
            CompletableFuture.allOf(each.toArray(CompletableFuture[]::new)).get(SNAPSHOT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            log.warning("player data took over " + SNAPSHOT_SECONDS + " s, sending a partial sync");
            body.put("full", false);
        } catch (java.util.concurrent.ExecutionException e) {
            log.log(Level.WARNING, "reading player data failed, sending a partial sync", e.getCause());
            body.put("full", false);
        }
        body.put("players", each.stream().filter(f -> f.isDone() && !f.isCompletedExceptionally())
                .map(CompletableFuture::join).filter(Objects::nonNull).toList());
        return body;
    }

    private <T> CompletableFuture<T> onGlobal(Supplier<T> work) {
        CompletableFuture<T> out = new CompletableFuture<>();
        server.runGlobal(() -> complete(out, work));
        return out;
    }

    /** Completes with null when the player left first. */
    private CompletableFuture<Map<String, Object>> onPlayer(UUID player) {
        CompletableFuture<Map<String, Object>> out = new CompletableFuture<>();
        server.runFor(player, () -> complete(out, () -> info.player(player)), () -> out.complete(null));
        return out;
    }

    private static <T> void complete(CompletableFuture<T> out, Supplier<T> work) {
        try {
            out.complete(work.get());
        } catch (RuntimeException e) {
            out.completeExceptionally(e);
        }
    }

    private static final String KEY_REFUSED = "the site did not accept the key. Check the token in the admin, "
            + "update the site if it is older than this plugin, then run flutelink setup in the console";

    private long backoff(ApiException e) {
        int n = ++failures;
        if (e != null && !e.retryable()) {
            if (n == 1 || n % 20 == 0) {
                log.warning("site refused the sync: " + e.code() + " (" + e.getMessage() + ")"
                        + ("unauthorized".equals(e.code()) ? " — " + KEY_REFUSED
                        : e.httpStatus() == 401 ? " — check the server clock (±60 s)" : ""));
            }
            return 60;
        }
        if (n == 1 || n % 10 == 0) {
            log.warning("site unreachable (" + (e == null ? "error" : e.getMessage())
                    + "), retrying with backoff");
        }
        long wait = Math.min(MAX_BACKOFF, 5L << Math.min(6, n - 1));
        return e != null && e.retryAfterSeconds() > 0 ? Math.min(MAX_BACKOFF, e.retryAfterSeconds()) : wait;
    }

    private int handle(JsonObject data) {
        if (data.has("server_id")) serverId = data.get("server_id").getAsInt();
        maintenance = data.has("maintenance") && data.get("maintenance").getAsBoolean();

        int queued = 0;
        long now = System.currentTimeMillis();
        if (data.get("commands") != null && data.get("commands").isJsonArray()) {
            for (JsonElement el : data.getAsJsonArray("commands")) {
                try {
                    if (queue.offer(LinkCommand.fromWire(el.getAsJsonObject(), now), now)) queued++;
                } catch (RuntimeException ex) {
                    log.warning("unreadable command " + el + ": " + ex.getMessage());
                }
            }
        }
        if (queued > 0) log.info("queued " + queued + " new command(s)");
        queue.prune(now);

        // Optional keys a site module may add to sync.data (PROTOCOL.md §3, LINK_SYNC_CONTRIBUTOR).
        JsonObject extra = data.get("data") instanceof JsonObject o ? o : new JsonObject();
        if (voteGoals != null) {
            voteGoals.update(extra.get("vote_goal") instanceof JsonObject g ? api.gson().fromJson(g, VoteGoal.class) : null);
        }
        if (siteData != null) {
            JsonObject own = minecraftData(extra);
            Map<String, Double> balances = own.get("site_balances") instanceof JsonObject b
                    ? api.gson().fromJson(b, new TypeToken<Map<String, Double>>() {}.getType()) : null;
            List<String> tracked = own.get("track_placeholders") != null && own.get("track_placeholders").isJsonArray()
                    ? api.gson().fromJson(own.get("track_placeholders"), new TypeToken<List<String>>() {}.getType())
                    : null;
            siteData.update(balances, tracked);
        }
        return queued;
    }

    /**
     * The Minecraft module's keys of {@code sync.data}: its own {@code data.minecraft} object; a site that still
     * sends them at the top level of {@code data} is read there.
     */
    static JsonObject minecraftData(JsonObject extra) {
        return extra.get("minecraft") instanceof JsonObject own ? own : extra;
    }

    public long lastSyncMillis() { return lastSyncMillis; }
    public boolean lastSyncOk()  { return lastSyncOk; }
    public String lastError()    { return lastError; }
    public boolean maintenance() { return maintenance; }
    public int serverId()        { return serverId; }
}
