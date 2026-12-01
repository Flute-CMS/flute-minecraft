package com.flutemc.link.service;

import com.flutemc.link.api.FluteLinkAPIImpl;
import com.flutemc.link.api.Identity;
import com.flutemc.link.integration.EconomyBridge;
import com.flutemc.link.integration.EssentialsBridge;
import com.flutemc.link.integration.FloodgateBridge;
import com.flutemc.link.integration.LuckPermsBridge;
import com.flutemc.link.integration.SkinsRestorerBridge;
import com.flutemc.link.menu.MenuLayout;
import com.flutemc.link.spi.DataContributor;
import com.flutemc.link.util.TpsProvider;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Builds the state part of the sync body (PROTOCOL.md §3): platform, capabilities and metrics in the
 * global region ({@link #serverState}), each player's entry in that player's region ({@link #player}).
 */
public final class ServerInfoService implements com.flutemc.link.task.SyncTask.Snapshot {

    private final String pluginVersion;
    private final List<String> actions;
    private final boolean menu;
    private final EconomyBridge economy;
    private final LuckPermsBridge luckPerms;
    private final SkinsRestorerBridge skins;
    private final EssentialsBridge essentials;
    private final boolean playtime;
    private final FluteLinkAPIImpl api;
    private final SiteDataCache siteData;
    private final Logger log;
    private final String authMode;
    private final AuthGate gate;
    private final ProxySetup proxy;
    private final FloodgateBridge floodgate;

    public ServerInfoService(String pluginVersion, List<String> actions, boolean menu,
                             EconomyBridge economy, LuckPermsBridge luckPerms, SkinsRestorerBridge skins,
                             EssentialsBridge essentials, boolean playtime,
                             FluteLinkAPIImpl api, SiteDataCache siteData, AuthGate gate, ProxySetup proxy,
                             FloodgateBridge floodgate, Logger log) {
        this.floodgate = floodgate;
        this.gate = gate;
        this.pluginVersion = pluginVersion;
        this.actions = actions;
        this.menu = menu;
        this.economy = economy;
        this.luckPerms = luckPerms;
        this.skins = skins;
        this.essentials = essentials;
        this.playtime = playtime;
        this.api = api;
        this.siteData = siteData;
        this.log = log;
        this.proxy = proxy;
        this.authMode = proxy.authMode(Bukkit.getOnlineMode());
    }

    /** {@code platform.auth_mode}: {@code online} | {@code offline}. */
    public String authMode() { return authMode; }

    @Override
    public Map<String, Object> serverState() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("platform", platform());
        body.put("full", true);   // ponytail: always the full list; cheap at MC player counts
        body.put("uptime", ManagementFactory.getRuntimeMXBean().getUptime() / 1000L);
        body.put("max_players", Bukkit.getMaxPlayers());
        body.put("metrics", metrics());
        return body;
    }

    @Override
    public List<java.util.UUID> players() {
        List<java.util.UUID> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!gate.isPending(p.getUniqueId())) out.add(p.getUniqueId());
        }
        return out;
    }

    private Map<String, Object> platform() {
        Map<String, Object> caps = new LinkedHashMap<>();
        caps.put("actions", actions);
        caps.put("link", true);
        if (menu) caps.put("menu", MenuLayout.capabilities());
        return Map.of(
                "game", "minecraft",
                "software", Bukkit.getName() + " " + Bukkit.getBukkitVersion(),
                "plugin", "FluteMCLink/" + pluginVersion,
                "auth_mode", authMode,
                "capabilities", caps);
    }

    private Map<String, Object> metrics() {
        Runtime rt = Runtime.getRuntime();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tps", Math.round(TpsProvider.current() * 100.0) / 100.0);
        try {
            m.put("mspt", Math.round(Bukkit.getAverageTickTime() * 100.0) / 100.0);
        } catch (Throwable ignored) {
            // not Paper
        }
        m.put("ram_used_mb", (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L));
        m.put("ram_max_mb", rt.maxMemory() / (1024L * 1024L));
        List<World> worlds = Bukkit.getWorlds();
        if (!worlds.isEmpty()) m.put("map", worlds.get(0).getName());
        m.put("hostname", Bukkit.getMotd().replaceAll("§.", ""));
        m.put("version", Bukkit.getBukkitVersion().split("-")[0]);
        m.put("forwarding", proxy.forwarding());
        return m;
    }

    @Override
    public Map<String, Object> player(java.util.UUID uuid) {
        Player p = Bukkit.getPlayer(uuid);
        if (p == null) return null;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("identity", Identity.of(p.getUniqueId()));
        out.put("name", p.getName());
        out.put("ping", p.getPing());
        out.put("groups", luckPerms != null ? luckPerms.groupsFor(p.getUniqueId()) : List.of());
        out.put("extra", extra(p));
        return out;
    }

    /** Free-form per-player data: our own under {@code flutemclink}, contributors under their namespace. */
    private Map<String, Object> extra(Player p) {
        Map<String, Object> own = new LinkedHashMap<>();
        own.put("world", p.getWorld().getName());
        String xuid = floodgate == null ? null : floodgate.linkedXuid(p.getUniqueId());
        if (xuid != null) own.put("xuid", xuid);   // a Bedrock player on a linked Java account
        if (economy != null && economy.isEnabled()) own.put("balance", economy.getBalance(p));
        if (playtime) own.put("playtime_ticks", p.getStatistic(org.bukkit.Statistic.PLAY_ONE_MINUTE));
        if (skins != null && skins.isEnabled()) {
            skins.getSkin(p.getUniqueId()).ifPresent(s -> own.put("skin", Map.of("value", s.value(),
                    "signature", s.signature() == null ? "" : s.signature())));
        }
        if (essentials != null && essentials.isEnabled()) {
            var s = essentials.stateFor(p);
            if (!s.isEmpty()) own.put("essentials", Map.of("muted", s.muted(), "jailed", s.jailed()));
        }
        Map<String, String> tracked = resolveTracked(p);
        if (!tracked.isEmpty()) own.put("placeholders", tracked);

        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("flutemclink", own);
        if (api != null) {
            for (DataContributor c : api.contributors()) {
                try {
                    Map<String, Object> m = c.contribute(p);
                    if (m != null && !m.isEmpty()) extra.put(c.namespace(), m);
                } catch (Throwable t) {
                    log.warning("contributor '" + c.namespace() + "' failed: " + t.getMessage());
                }
            }
        }
        return extra;
    }

    /** PlaceholderAPI values a site module asked for ({@code data.track_placeholders}). */
    private Map<String, String> resolveTracked(Player p) {
        List<String> wanted = siteData == null ? List.of() : siteData.trackedPlaceholders();
        if (wanted.isEmpty() || !Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) return Map.of();
        Map<String, String> out = new LinkedHashMap<>();
        for (String placeholder : wanted) {
            try {
                String value = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(p, placeholder);
                if (value != null && !value.isEmpty() && !value.equals(placeholder)) out.put(placeholder, value);
            } catch (Throwable t) {
                log.fine("placeholder " + placeholder + " failed: " + t.getMessage());
            }
        }
        return out;
    }
}
