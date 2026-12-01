package com.flutemc.link.listener;

import com.flutemc.link.service.PlayerEvents;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.potion.PotionEffectType;

/** Bukkit's player events into {@link PlayerEvents}. */
public final class PlayerListener implements Listener {

    private final PlayerEvents events;

    public PlayerListener(PlayerEvents events) {
        this.events = events;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        events.join(event.getPlayer().getUniqueId(), event.getPlayer().getName());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        events.quit(event.getPlayer().getUniqueId(), event.getPlayer().getName());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        String held = "";
        if (killer != null) {
            Material m = killer.getInventory().getItemInMainHand().getType();
            if (!m.isAir()) held = m.getKey().toString();
        }
        events.death(victim.getUniqueId(), victim.getName(), killer == null ? null : killer.getUniqueId(),
                killer == null ? null : killer.getName(), held, killer != null
                        && (killer.hasPotionEffect(PotionEffectType.BLINDNESS) || killer.hasPotionEffect(PotionEffectType.DARKNESS)));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        events.chat(event.getPlayer().getUniqueId(), event.getPlayer().getName(), event.getMessage());
    }
}
