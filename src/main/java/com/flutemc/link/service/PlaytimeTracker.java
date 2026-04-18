package com.flutemc.link.service;

import org.bukkit.entity.Player;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks session playtime for online players by watching join/quit events.
 *
 * Total playtime is accumulated across sessions on a best-effort basis — we do
 * not currently persist to disk, so server restarts reset counters. The
 * authoritative value lives on the CMS side, which can sum deltas received in
 * each sync payload.
 */
public final class PlaytimeTracker {

    private final ConcurrentHashMap<UUID, Long> sessionStart = new ConcurrentHashMap<>();

    public void markJoin(Player player) {
        sessionStart.put(player.getUniqueId(), System.currentTimeMillis());
    }

    public void markQuit(Player player) {
        sessionStart.remove(player.getUniqueId());
    }

    /**
     * @return milliseconds accumulated in this session so far, or 0 when the
     *         player is not online.
     */
    public long sessionMillis(UUID uuid) {
        Long start = sessionStart.get(uuid);
        if (start == null) return 0L;
        return Math.max(0L, System.currentTimeMillis() - start);
    }

    /**
     * Reads the persistent server-side play-one-minute statistic (in ticks).
     * This survives restarts because Bukkit stores it in player data files.
     */
    public long persistentTicks(Player player) {
        try {
            @SuppressWarnings("deprecation")
            int value = player.getStatistic(org.bukkit.Statistic.PLAY_ONE_MINUTE);
            return value;
        } catch (Throwable t) {
            return 0L;
        }
    }
}
