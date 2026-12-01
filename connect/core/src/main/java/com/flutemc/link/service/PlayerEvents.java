package com.flutemc.link.service;

import com.flutemc.link.menu.MenuService;
import com.flutemc.link.task.SyncTask;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Join / quit / death (and opt-in chat) → {@code player.join}, {@code player.quit}, {@code player.death},
 * {@code chat.message} events (chat lines also feed {@link Reports}; a quit also closes the player's {@code player.stats} span), plus a debounced early sync so the site sees the new online list at once —
 * online-only commands for a joining player (deferred while they were away) arrive without waiting for
 * {@code next_sync}.
 */
public final class PlayerEvents {

    private final SyncTask sync;
    private final EventBuffer events;
    private final PlayerStats stats;
    private final Rivals rivals = new Rivals();
    private final MenuService menus;
    private final AuthGate gate;
    private final BedrockTrust bedrock;
    private final Reports reports;
    private final boolean pushChat;
    private final Map<UUID, Long> sessionStart = new ConcurrentHashMap<>();

    /**
     * @param menus   null when the menu is off
     * @param reports null when reports are off
     */
    public PlayerEvents(SyncTask sync, EventBuffer events, PlayerStats stats, MenuService menus, AuthGate gate,
                        BedrockTrust bedrock, Reports reports, boolean pushChat) {
        this.sync = sync;
        this.events = events;
        this.stats = stats;
        this.menus = menus;
        this.gate = gate;
        this.bedrock = bedrock;
        this.reports = reports;
        this.pushChat = pushChat;
    }

    public void join(UUID uuid, String name) {
        sessionStart.put(uuid, System.currentTimeMillis());
        // auth plugin present: join is sent after its login event; an unvouched Bedrock player never
        gate.join(uuid, bedrock.untrustedOnline(uuid));
        events.add("player.join", uuid, name, Map.of());
        sync.requestEarlySync();
    }

    public void quit(UUID uuid, String name) {
        Long start = sessionStart.remove(uuid);
        long seconds = start == null ? 0 : Math.max(0, System.currentTimeMillis() - start) / 1000L;
        if (menus != null) menus.invalidate(uuid);
        stats.cut(uuid);
        rivals.forget(uuid);
        if (reports != null) reports.forget(uuid);
        events.add("player.quit", uuid, name, Map.of("seconds", seconds));
        gate.quit(uuid);
        sync.requestEarlySync();
    }

    /**
     * The victim is the event's identity; {@code weapon} is the item id the killer held ({@code minecraft:iron_sword}),
     * empty for a bare hand; {@code killerBlind}: the killer had Blindness or Darkness.
     */
    public void death(UUID victim, String victimName, UUID killer, String killerName, String weapon, boolean killerBlind) {
        Map<String, String> attacker = killer == null ? null : events.identity(killer);
        List<String> tags = new ArrayList<>();
        if (attacker != null && stats.isEnabled() && !gate.isPending(victim)) {
            if (killerBlind) tags.add("blind");
            tags.addAll(rivals.kill(killer, victim));
        }
        events.add("player.death", victim, victimName, deathData(attacker, killerName, weapon, tags));
    }

    public void chat(UUID uuid, String name, String text) {
        // A player still logging in may be typing their password; it never becomes report evidence.
        if (reports != null && !gate.isPending(uuid)) reports.chat(uuid, text);
        if (pushChat) events.add("chat.message", uuid, name, Map.of("text", text));
    }

    /** A killer the site may not see (not logged in, unvouched Bedrock) leaves no trace: no name, no weapon. */
    static Map<String, Object> deathData(Map<String, String> attacker, String attackerName, String weapon,
                                         List<String> tags) {
        Map<String, Object> data = new LinkedHashMap<>();
        if (attacker != null) {
            data.put("attacker", attacker);
            data.put("attacker_name", attackerName);
        }
        data.put("weapon", attacker != null && weapon != null ? weapon : "");
        data.put("headshot", false);
        if (attacker != null && !tags.isEmpty()) data.put("tags", List.copyOf(tags));
        return data;
    }
}
