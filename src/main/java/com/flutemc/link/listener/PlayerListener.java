package com.flutemc.link.listener;

import com.flutemc.link.api.ApiClient;
import com.flutemc.link.api.dto.EventRequest;
import com.flutemc.link.service.PlaytimeTracker;
import com.flutemc.link.task.SyncTask;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Level;

/**
 * Bridges player lifecycle events (join / quit / chat) to the CMS and nudges
 * the sync task so the online-player list stays fresh.
 */
public final class PlayerListener implements Listener {

    private final Plugin plugin;
    private final SyncTask syncTask;
    private final ApiClient api;
    private final PlaytimeTracker playtime;
    private final boolean pushChat;

    public PlayerListener(Plugin plugin, SyncTask syncTask, ApiClient api,
                          PlaytimeTracker playtime, boolean pushChat) {
        this.plugin = plugin;
        this.syncTask = syncTask;
        this.api = api;
        this.playtime = playtime;
        this.pushChat = pushChat;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onJoin(PlayerJoinEvent event) {
        playtime.markJoin(event.getPlayer());
        scheduleFastSync();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ip", event.getPlayer().getAddress() == null
                ? null
                : event.getPlayer().getAddress().getAddress().getHostAddress());
        sendEvent("player_join", event.getPlayer().getUniqueId().toString(),
                event.getPlayer().getName(), data);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        long session = playtime.sessionMillis(event.getPlayer().getUniqueId());
        playtime.markQuit(event.getPlayer());
        scheduleFastSync();

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("session_seconds", session / 1000L);
        sendEvent("player_quit", event.getPlayer().getUniqueId().toString(),
                event.getPlayer().getName(), data);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        if (!pushChat) return;
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("message", event.getMessage());
        sendEvent("player_chat", event.getPlayer().getUniqueId().toString(),
                event.getPlayer().getName(), data);
    }

    private void scheduleFastSync() {
        plugin.getServer().getScheduler().runTaskLater(plugin, syncTask::syncNow, 1L);
    }

    private void sendEvent(String type, String uuid, String name, Map<String, Object> data) {
        EventRequest req = new EventRequest(type, uuid, name, data);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                api.sendEvent(req);
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.FINE,
                        "[FluteMCLink] event dispatch failed: " + e.getMessage());
            }
        });
    }
}
