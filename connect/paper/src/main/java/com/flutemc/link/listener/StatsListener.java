package com.flutemc.link.listener;

import com.flutemc.link.service.PlayerStats;
import org.bukkit.GameMode;
import org.bukkit.Statistic;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.SpawnCategory;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerStatisticIncrementEvent;

/** Bukkit events into the counters of {@code player.stats}. */
public final class StatsListener implements Listener {

    private final PlayerStats stats;

    public StatsListener(PlayerStats stats) {
        this.stats = stats;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Mob) && !(event.getEntity() instanceof Player)) return;
        Entity victim = event.getEntity();
        Player attacker = shooter(event.getDamager());
        if (attacker == null || attacker == victim) return;
        stats.add(attacker.getUniqueId(), "damage", Math.round(event.getFinalDamage()));
        // a piercing arrow hits once, or accuracy could pass 100 %
        if (event.getDamager() instanceof AbstractArrow arrow && arrow.addScoreboardTag("flute.hit")) {
            stats.add(attacker.getUniqueId(), "hits", 1);
        }
    }

    // one per arrow, so a multishot crossbow counts three shots against up to three hits
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent event) {
        if (event.getEntity() instanceof AbstractArrow arrow && arrow.getShooter() instanceof Player p) {
            stats.add(p.getUniqueId(), "shots", 1);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || mob.getKiller() == null) return;
        SpawnCategory category = mob.getSpawnCategory();
        stats.add(mob.getKiller().getUniqueId(),
                category == SpawnCategory.MONSTER || category == SpawnCategory.MISC ? "npcs" : "animals", 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        stats.add(event.getPlayer().getUniqueId(), "built", 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (event.getPlayer().getGameMode() != GameMode.CREATIVE) stats.add(event.getPlayer().getUniqueId(), "gathered", 1);
    }

    // the statistic, not CraftItemEvent: it already knows how many items a shift-click made
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onStatistic(PlayerStatisticIncrementEvent event) {
        if (event.getStatistic() == Statistic.CRAFT_ITEM) {
            stats.add(event.getPlayer().getUniqueId(), "crafted", event.getNewValue() - event.getPreviousValue());
        }
    }

    private static Player shooter(Entity damager) {
        if (damager instanceof Player p) return p;
        return damager instanceof Projectile pr && pr.getShooter() instanceof Player p ? p : null;
    }
}
