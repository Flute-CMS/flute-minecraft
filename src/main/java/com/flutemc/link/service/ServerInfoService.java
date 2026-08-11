package com.flutemc.link.service;

import com.flutemc.link.api.FluteLinkAPIImpl;
import com.flutemc.link.api.dto.PlayerSnapshot;
import com.flutemc.link.api.dto.SyncRequest;
import com.flutemc.link.integration.EconomyBridge;
import com.flutemc.link.integration.EssentialsBridge;
import com.flutemc.link.integration.LuckPermsBridge;
import com.flutemc.link.integration.SkinsRestorerBridge;
import com.flutemc.link.spi.DataContributor;
import com.flutemc.link.util.TpsProvider;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

/**
 * Main-thread snapshot builder. Composes data from every registered bridge
 * and {@link DataContributor}. Must be invoked on the server main thread.
 */
public final class ServerInfoService {

    private final int serverId;
    private final String pluginVersion;
    private final EconomyBridge economy;
    private final LuckPermsBridge luckPerms;
    private final SkinsRestorerBridge skins;
    private final EssentialsBridge essentials;
    private final PlaytimeTracker playtime;
    private final FluteLinkAPIImpl api;
    private final SiteDataCache siteData;
    private final Logger log;
    private final AtomicBoolean firstSnapshot = new AtomicBoolean(true);

    public ServerInfoService(int serverId,
                             String pluginVersion,
                             EconomyBridge economy,
                             LuckPermsBridge luckPerms,
                             SkinsRestorerBridge skins,
                             EssentialsBridge essentials,
                             PlaytimeTracker playtime,
                             FluteLinkAPIImpl api,
                             SiteDataCache siteData,
                             Logger log) {
        this.serverId = serverId;
        this.pluginVersion = pluginVersion;
        this.economy = economy;
        this.luckPerms = luckPerms;
        this.skins = skins;
        this.essentials = essentials;
        this.playtime = playtime;
        this.api = api;
        this.siteData = siteData;
        this.log = log;
    }

    public SyncRequest snapshot() {
        List<PlayerSnapshot> players = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            players.add(buildPlayerSnapshot(p));
        }

        Runtime rt = Runtime.getRuntime();
        long ramUsedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
        long ramMaxMb = rt.maxMemory() / (1024L * 1024L);
        long uptimeSec = ManagementFactory.getRuntimeMXBean().getUptime() / 1000L;

        boolean full = firstSnapshot.compareAndSet(true, false);

        return new SyncRequest(
                serverId,
                players.size(),
                Bukkit.getMaxPlayers(),
                round(TpsProvider.current(), 2),
                ramUsedMb,
                ramMaxMb,
                uptimeSec,
                full,
                players,
                pluginVersion,
                Bukkit.getName() + " " + Bukkit.getBukkitVersion()
        );
    }

    private PlayerSnapshot buildPlayerSnapshot(Player p) {
        String ip = p.getAddress() != null && p.getAddress().getAddress() != null
                ? p.getAddress().getAddress().getHostAddress()
                : null;
        String world = p.getWorld() != null ? p.getWorld().getName() : null;
        var groups = luckPerms != null && luckPerms.isEnabled()
                ? luckPerms.groupsFor(p.getUniqueId())
                : Collections.<String>emptyList();
        Double balance = economy != null && economy.isEnabled()
                ? economy.getBalance(p)
                : null;
        Long playtimeTicks = playtime != null ? playtime.persistentTicks(p) : null;

        String skinValue = null, skinSignature = null;
        if (skins != null && skins.isEnabled()) {
            Optional<SkinsRestorerBridge.Skin> skin = skins.getSkin(p.getUniqueId());
            if (skin.isPresent()) {
                skinValue = skin.get().value();
                skinSignature = skin.get().signature();
            }
        }

        Map<String, Map<String, Object>> contributorData = collectContributorData(p);
        Map<String, String> placeholders = resolveTracked(p);

        return new PlayerSnapshot(
                p.getUniqueId().toString(),
                p.getName(),
                ip,
                p.getPing(),
                world,
                groups,
                balance,
                playtimeTicks,
                skinValue,
                skinSignature,
                contributorData,
                placeholders
        );
    }

    /**
     * Values for the placeholders the website asked to track. Resolved here because the
     * game server is the only place that can answer them — reading another plugin's
     * database from the site would tie us to its schema.
     */
    private Map<String, String> resolveTracked(Player p) {
        List<String> wanted = siteData == null ? Collections.emptyList() : siteData.trackedPlaceholders();

        if (wanted.isEmpty() || Bukkit.getPluginManager().getPlugin("PlaceholderAPI") == null) {
            return Collections.emptyMap();
        }

        Map<String, String> out = new LinkedHashMap<>();

        for (String placeholder : wanted) {
            try {
                String value = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(p, placeholder);

                if (value != null && !value.isEmpty() && !value.equals(placeholder)) {
                    out.put(placeholder, value);
                }
            } catch (Throwable t) {
                if (log != null) log.fine("[FluteMCLink] placeholder " + placeholder + " failed: " + t.getMessage());
            }
        }

        return out;
    }

    private Map<String, Map<String, Object>> collectContributorData(Player p) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();

        if (essentials != null && essentials.isEnabled()) {
            var s = essentials.stateFor(p);
            if (s != null && !s.isEmpty()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("muted", s.muted());
                m.put("jailed", s.jailed());
                if (s.muteExpiresAt() != null) m.put("mute_expires_at", s.muteExpiresAt());
                out.put("essentials", m);
            }
        }

        if (api == null) return out;
        for (DataContributor c : api.contributors()) {
            try {
                Map<String, Object> m = c.contribute(p);
                if (m != null && !m.isEmpty()) out.put(c.namespace(), m);
            } catch (Throwable t) {
                log.warning("[FluteMCLink] contributor '" + c.namespace()
                        + "' failed: " + t.getMessage());
            }
        }
        return out;
    }

    private static double round(double v, int places) {
        double factor = Math.pow(10, places);
        return Math.round(v * factor) / factor;
    }
}
