package com.flutemc.link.listener;

import com.flutemc.link.menu.MenuService;
import com.flutemc.link.service.EventBuffer;
import com.flutemc.link.service.PlaytimeTracker;
import com.flutemc.link.task.SyncTask;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.Map;

/**
 * Join / quit (and opt-in chat) → {@code player.join}, {@code player.quit}, {@code player.chat}
 * events, plus an early sync so the site sees the new online list at once — online-only
 * commands for a joining player arrive without waiting for {@code next_sync}.
 */
public final class PlayerListener implements Listener {

    private final Plugin plugin;
    private final SyncTask syncTask;
    private final EventBuffer events;
    private final PlaytimeTracker playtime;
    private final MenuService menus;
    private final boolean pushChat;

    public PlayerListener(Plugin plugin, SyncTask syncTask, EventBuffer events, PlaytimeTracker playtime,
                          MenuService menus, boolean pushChat) {
        this.plugin = plugin;
        this.syncTask = syncTask;
        this.events = events;
        this.playtime = playtime;
        this.menus = menus;
        this.pushChat = pushChat;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        playtime.markJoin(p);
        events.add("player.join", p.getUniqueId(), p.getName(), Map.of());
        plugin.getServer().getScheduler().runTaskLater(plugin, syncTask::syncNow, 20L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        long session = playtime.sessionMillis(p.getUniqueId()) / 1000L;
        playtime.markQuit(p);
        if (menus != null) menus.invalidate(p.getUniqueId());
        events.add("player.quit", p.getUniqueId(), p.getName(), Map.of("session_seconds", session));
        plugin.getServer().getScheduler().runTaskLater(plugin, syncTask::syncNow, 20L);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        if (!pushChat) return;
        Player p = event.getPlayer();
        events.add("player.chat", p.getUniqueId(), p.getName(), Map.of("message", event.getMessage()));
    }
}
