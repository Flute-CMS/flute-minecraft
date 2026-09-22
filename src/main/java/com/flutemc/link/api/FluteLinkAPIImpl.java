package com.flutemc.link.api;

import com.flutemc.link.FluteMCLink;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.queue.LinkCommand;
import com.flutemc.link.service.EventBuffer;
import com.flutemc.link.spi.DataContributor;
import com.flutemc.link.task.SyncTask;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/** Default {@link FluteLinkAPI}, registered in Bukkit's services manager at startup. */
public final class FluteLinkAPIImpl implements FluteLinkAPI {

    private static final AtomicLong LOCAL_COMMAND_IDS = new AtomicLong(-System.currentTimeMillis());

    private final FluteMCLink plugin;
    private final CopyOnWriteArrayList<DataContributor> contributors = new CopyOnWriteArrayList<>();

    public FluteLinkAPIImpl(FluteMCLink plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean isConnected() {
        SyncTask task = plugin.syncTask();
        return task != null && task.lastSyncOk();
    }

    @Override
    public int serverId() {
        SyncTask task = plugin.syncTask();
        return task == null ? 0 : task.serverId();
    }

    @Override
    public void queueCommand(String command, UUID playerUuid, String playerName, boolean requireOnline) {
        if (command == null || command.isBlank()) return;
        CommandQueue q = plugin.commandQueue();
        if (q == null) {
            plugin.getLogger().warning("queueCommand called before the plugin is configured");
            return;
        }
        long now = System.currentTimeMillis();
        q.offer(new LinkCommand(LOCAL_COMMAND_IDS.decrementAndGet(), LinkCommand.RAW, command, null, null,
                playerUuid == null ? null : playerUuid.toString(), playerName, requireOnline, now, 0), now);
    }

    @Override
    public void sendEvent(String type, UUID playerUuid, String playerName, Map<String, Object> data) {
        EventBuffer events = plugin.eventBuffer();
        if (events != null && type != null && !type.isBlank()) events.add(type, playerUuid, playerName, data);
    }

    @Override
    public CompletableFuture<ChargeResult> chargeBalance(UUID playerUuid, double amount, String reason,
                                                         String reference, String idempotencyKey) {
        ApiClient api = plugin.apiClient();
        if (api == null) {
            return CompletableFuture.failedFuture(new ApiException(0, "not_configured", "plugin is not configured", 0));
        }
        return CompletableFuture.supplyAsync(() -> {
            JsonObject d = api.charge(playerUuid, amount, reason, reference, idempotencyKey);
            return new ChargeResult(d.get("charged").getAsDouble(), d.get("balance").getAsDouble(),
                    d.has("currency") ? d.get("currency").getAsString() : "");
        }, r -> Bukkit.getScheduler().runTaskAsynchronously(plugin, r));
    }

    @Override
    public void registerDataContributor(DataContributor contributor) {
        if (contributor != null) contributors.addIfAbsent(contributor);
    }

    @Override
    public void unregisterDataContributor(DataContributor contributor) {
        if (contributor != null) contributors.remove(contributor);
    }

    @Override
    public void forceSync() {
        SyncTask task = plugin.syncTask();
        if (task != null) task.syncNow();
    }

    /** Live contributor list for {@code ServerInfoService}. */
    public List<DataContributor> contributors() {
        return contributors;
    }
}
