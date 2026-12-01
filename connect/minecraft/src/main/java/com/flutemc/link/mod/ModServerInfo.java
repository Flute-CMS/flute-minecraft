package com.flutemc.link.mod;

import com.flutemc.link.action.Economy;
import com.flutemc.link.api.Identity;
import com.flutemc.link.integration.FloodgateBridge;
import com.flutemc.link.integration.LuckPermsBridge;
import com.flutemc.link.menu.MenuLayout;
import com.flutemc.link.service.AuthGate;
import com.flutemc.link.task.SyncTask;
import net.minecraft.SharedConstants;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The state part of the sync body (PROTOCOL.md §3) on a modded server; main thread. */
public final class ModServerInfo implements SyncTask.Snapshot {

    /** What differs between the loaders and the setups. */
    public record Setup(String software, String modVersion, List<String> actions, boolean menu, String authMode,
                        String forwarding, boolean playtime) {}

    private final MinecraftServer server;
    private final Setup setup;
    private final AuthGate gate;
    private final LuckPermsBridge luckPerms;
    private final Economy economy;
    private final FloodgateBridge floodgate;

    public ModServerInfo(MinecraftServer server, Setup setup, AuthGate gate, LuckPermsBridge luckPerms,
                         Economy economy, FloodgateBridge floodgate) {
        this.server = server;
        this.setup = setup;
        this.gate = gate;
        this.luckPerms = luckPerms;
        this.economy = economy;
        this.floodgate = floodgate;
    }

    @Override
    public Map<String, Object> serverState() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("platform", platform());
        body.put("full", true);
        body.put("uptime", ManagementFactory.getRuntimeMXBean().getUptime() / 1000L);
        body.put("max_players", server.getPlayerList().getMaxPlayers());
        body.put("metrics", metrics());
        return body;
    }

    @Override
    public List<UUID> players() {
        List<UUID> out = new ArrayList<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!gate.isPending(p.getUUID())) out.add(p.getUUID());
        }
        return out;
    }

    @Override
    public Map<String, Object> player(UUID uuid) {
        ServerPlayer p = server.getPlayerList().getPlayer(uuid);
        if (p == null) return null;
        Map<String, Object> own = new LinkedHashMap<>();
        own.put("world", p.level().dimension().identifier().toString());
        String xuid = floodgate == null ? null : floodgate.linkedXuid(uuid);
        if (xuid != null) own.put("xuid", xuid);
        if (economy != null && economy.isEnabled()) own.put("balance", economy.balance(uuid));
        if (setup.playtime()) own.put("playtime_ticks", p.getStats().getValue(Stats.CUSTOM, Stats.PLAY_TIME));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("identity", Identity.of(uuid));
        out.put("name", p.getPlainTextName());
        out.put("ping", p.connection.latency());
        out.put("groups", luckPerms != null ? luckPerms.groupsFor(uuid) : List.of());
        out.put("extra", Map.of("flutemclink", own));
        return out;
    }

    private Map<String, Object> platform() {
        Map<String, Object> caps = new LinkedHashMap<>();
        caps.put("actions", setup.actions());
        caps.put("link", true);
        if (setup.menu()) caps.put("menu", MenuLayout.capabilities());
        return Map.of(
                "game", "minecraft",
                "software", setup.software(),
                "plugin", "FluteMCLink/" + setup.modVersion(),
                "auth_mode", setup.authMode(),
                "capabilities", caps);
    }

    private Map<String, Object> metrics() {
        Runtime rt = Runtime.getRuntime();
        double mspt = server.getAverageTickTimeNanos() / 1_000_000.0;
        float rate = server.tickRateManager().tickrate();
        double tps = mspt <= 0 ? rate : Math.min(rate, 1000.0 / mspt);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tps", Math.round(tps * 100.0) / 100.0);
        m.put("mspt", Math.round(mspt * 100.0) / 100.0);
        m.put("ram_used_mb", (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L));
        m.put("ram_max_mb", rt.maxMemory() / (1024L * 1024L));
        m.put("map", server.getWorldData().getLevelName());
        m.put("hostname", server.getMotd().replaceAll("§.", ""));
        m.put("version", SharedConstants.getCurrentVersion().name());
        m.put("forwarding", setup.forwarding());
        return m;
    }
}
