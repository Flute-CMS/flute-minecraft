package com.flutemc.link.api;

import com.flutemc.link.FluteMCLink;
import com.flutemc.link.api.dto.EventRequest;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.queue.PendingCommand;
import com.flutemc.link.spi.DataContributor;
import com.flutemc.link.task.SyncTask;
import org.bukkit.Bukkit;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Default implementation of {@link FluteLinkAPI} wired up at plugin start
 * and registered in Bukkit's services manager.
 */
public final class FluteLinkAPIImpl implements FluteLinkAPI {

    private static final AtomicLong LOCAL_COMMAND_IDS = new AtomicLong(-1_000_000L);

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
        return plugin.config() == null ? 0 : plugin.config().serverId();
    }

    @Override
    public void queueCommand(String command, String playerUuid, String playerName,
                             boolean requireOnline) {
        if (command == null || command.isBlank()) return;
        CommandQueue q = plugin.commandQueue();
        if (q == null) {
            plugin.getLogger().warning(
                    "[FluteMCLink] queueCommand called before plugin is configured");
            return;
        }
        long id = LOCAL_COMMAND_IDS.getAndDecrement();
        q.offerAll(List.of(new PendingCommand(
                id, playerUuid, playerName, command, requireOnline)));
    }

    @Override
    public void sendEvent(EventRequest event) {
        if (event == null) return;
        ApiClient api = plugin.apiClient();
        if (api == null) return;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                api.sendEvent(event);
            } catch (RuntimeException ignored) {
                // failures are diagnostic only; do not throw into caller plugin
            }
        });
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

    /**
     * Internal accessor used by {@code ServerInfoService} — returns the live
     * contributor list. Modifying the returned list is not supported.
     */
    public List<DataContributor> contributors() {
        return contributors;
    }
}
