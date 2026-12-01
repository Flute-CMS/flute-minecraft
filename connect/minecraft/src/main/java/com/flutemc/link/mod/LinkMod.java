package com.flutemc.link.mod;

import com.flutemc.link.action.ActionExecutor;
import com.flutemc.link.action.Economy;
import com.flutemc.link.api.ApiClient;
import com.flutemc.link.command.AdminCommands;
import com.flutemc.link.command.PlayerCommands;
import com.flutemc.link.config.PluginConfig;
import com.flutemc.link.i18n.MessageBundle;
import com.flutemc.link.integration.FloodgateBridge;
import com.flutemc.link.integration.LuckPermsBridge;
import com.flutemc.link.menu.MenuService;
import com.flutemc.link.menu.MenuSession;
import com.flutemc.link.menu.ReportMenu;
import com.flutemc.link.platform.GameServer;
import com.flutemc.link.platform.Text;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.service.AuthGate;
import com.flutemc.link.service.BanWatch;
import com.flutemc.link.service.BedrockTrust;
import com.flutemc.link.service.EventBuffer;
import com.flutemc.link.service.PlayerEvents;
import com.flutemc.link.service.PlayerStats;
import com.flutemc.link.service.Reports;
import com.flutemc.link.service.Sanctions;
import com.flutemc.link.service.SiteDataCache;
import com.flutemc.link.service.VoteGoalCache;
import com.flutemc.link.task.CommandExecutorTask;
import com.flutemc.link.task.SyncTask;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.UserBanListEntry;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.IntConsumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The mod on one running server: the same services the Paper plugin runs, wired to vanilla. The loader calls
 * {@link #start}, {@link #tick}, {@link #stop} and forwards player events.
 */
public final class LinkMod {

    static final Logger LOG = Slf4jHandler.install(Logger.getLogger("FluteMCLink"));

    private final Loader loader;
    private final Path configDir;
    private final AuthGate authGate = new AuthGate();
    private final VoteGoalCache voteGoals = new VoteGoalCache();
    private final SiteDataCache siteData = new SiteDataCache();
    private ModServer server;
    private volatile MessageBundle messages;
    private PluginConfig config;
    private ApiClient api;
    private CommandQueue queue;
    private EventBuffer events;
    private PlayerStats stats;
    private ActionExecutor actions;
    private volatile SyncTask sync;
    private volatile MenuService menus;
    private volatile ReportMenu reportMenu;
    private CommandExecutorTask drain;
    private BanWatch banWatch;
    private PlayerEvents playerEvents;
    private BedrockTrust bedrock;
    private String forwarding = "none";
    private GameServer.Task flushTask;
    private int ticks;

    public LinkMod(Loader loader, Path configDir) {
        this.loader = loader;
        this.configDir = configDir;
    }

    public void start(MinecraftServer mc) {
        this.server = new ModServer(mc, LOG);
        startServices();
    }

    public void stop() {
        stopServices();
        if (server != null) server.shutdown();
        server = null;
    }

    public synchronized void reload() {
        stopServices();
        startServices();
    }

    /** End of every server tick. */
    public void tick() {
        if (server == null) return;
        if (drain != null) drain.run();
        server.tick();
        if (banWatch != null && ++ticks % 20 == 0) banWatch.check(bans());
    }

    private synchronized void startServices() {
        this.messages = MessageBundle.load(configDir, LOG);
        try {
            this.config = ModConfig.load(configDir);
        } catch (IOException | IllegalArgumentException e) {
            LOG.log(Level.SEVERE, "cannot read " + configDir.resolve("config.yml") + ", staying off", e);
            this.config = null;
            return;
        }
        if ("setup.http-refused".equals(PluginConfig.urlProblem(config.webUrl(), config.allowInsecureHttp()))) {
            LOG.warning("not connecting to " + config.webUrl() + ": http:// sends every request and answer in the clear. "
                    + "Use https://, or set allow-insecure-http: true if the site runs on this machine.");
            return;
        }
        if (!config.isConfigured()) {
            LOG.warning("not configured yet. Run flutelink setup <site-url> <token> "
                    + "(token: Admin → Servers → server → GameLink).");
            return;
        }
        MinecraftServer mc = server.server();
        LuckPermsBridge luckPerms = config.luckPermsEnabled() && loader.hasMod("luckperms") ? luckPerms() : null;
        Economy economy = config.economyEnabled() ? loader.economy(server) : null;

        queue = new CommandQueue(config.maxQueueSize(), config.persistentQueue() ? configDir.resolve("queue.json") : null, LOG);
        queue.load();
        api = new ApiClient(config, LOG, "FluteMCLink/" + loader.modVersion() + " (" + loader.software() + "/"
                + mc.getServerVersion() + ")");
        events = new EventBuffer(LOG, authGate);
        stats = new PlayerStats(events, authGate, config.pushStats());
        Sanctions sanctions = new Sanctions(events);
        BiFunction<UUID, IntConsumer, MenuSession.Screen> screens = (uuid, click) -> new ModMenuScreen(server, uuid, click);
        menus = config.menuEnabled() ? new MenuService(server, api, () -> messages, authGate, () -> sync, screens) : null;
        Reports reports = config.reports().enabled() ? new Reports(config.reports(), events, viewer -> humans(mc)) : null;
        reportMenu = reports == null ? null : new ReportMenu(server, () -> messages, reports, screens);
        actions = new ActionExecutor(server, economy, luckPerms, null, null, null, sanctions,
                uuid -> { if (menus != null) menus.invalidate(uuid); }, config.allowRaw(), config.commandBlacklist(),
                new ModItemGiver(server, uuid -> server.send(uuid, text(uuid, "item.no-room"))),
                ActionExecutor.forbiddenGroups(config, luckPerms));

        boolean modern = loader.modernForwarding();
        forwarding = modern ? "velocity" : "none";
        FloodgateBridge floodgate = loader.hasMod("floodgate") ? FloodgateBridge.find(LinkMod.class.getClassLoader(), LOG) : null;
        boolean validates = FloodgateBridge.validatesLogins(Path.of("config", loader.geyserFolder(), "config.yml"));
        bedrock = new BedrockTrust(floodgate, validates, modern);
        if (!bedrock.validatesLogins()) {
            LOG.warning("Geyser's validate-bedrock-login is false: any client can claim any XUID, so Bedrock "
                    + "players (linked ones too) are not reported to the site.");
        }
        authGate.setUntrustedOffline(bedrock::untrustedOffline);
        for (ServerPlayer p : mc.getPlayerList().getPlayers()) authGate.judge(p.getUUID(), bedrock.untrustedOnline(p.getUUID()));

        // modern forwarding proves the proxy sent the player, not that the proxy checked them with Mojang
        String authMode = mc.usesAuthentication() ? "online" : "offline";
        ModServerInfo info = new ModServerInfo(mc, new ModServerInfo.Setup(loader.software(), loader.modVersion(),
                actions.supportedActions(), menus != null, authMode, forwarding, config.trackPlaytime()),
                authGate, luckPerms, economy, floodgate);
        sync = new SyncTask(LOG, server, api, queue, info, synced -> {
            if (menus != null) menus.onSync(synced.menuEnabled(), synced.menuVersion());
        }, voteGoals, siteData);
        sync.start();
        drain = new CommandExecutorTask(LOG, server, queue, actions, config.commandsPerTick(), config.debug(), authGate);
        playerEvents = new PlayerEvents(sync, events, stats, menus, authGate, bedrock, reports, config.pushChatEvents());
        banWatch = new BanWatch(sanctions, name -> {
            ServerPlayer p = mc.getPlayerList().getPlayerByName(name);
            return p == null ? null : p.getUUID();
        });
        flushEvents();
        LOG.info("linked to " + config.webUrl() + " — actions: " + String.join(", ", actions.supportedActions()));
    }

    private void flushEvents() {
        EventBuffer buffer = events;
        ApiClient client = api;
        PlayerStats counters = stats;
        SyncTask synced = sync;
        flushTask = server.runAsyncLater(() -> {
            counters.cutIfDue(synced.lastSyncOk());
            buffer.flush(client);
            if (events == buffer) flushEvents();
        }, 5);
    }

    private synchronized void stopServices() {
        if (sync != null) sync.stop();
        if (flushTask != null) flushTask.cancel();
        if (stats != null) stats.cutAll();
        if (events != null && api != null && events.size() > 0) {
            try {
                events.flush(api);
            } catch (RuntimeException e) {
                LOG.log(Level.FINE, "last event flush failed", e);   // best effort on shutdown
            }
        }
        if (queue != null) queue.save();
        if (api != null) api.shutdown();
        sync = null;
        drain = null;
        banWatch = null;
        playerEvents = null;
        menus = null;
        reportMenu = null;
        actions = null;
        stats = null;
        events = null;
        queue = null;
        api = null;
        flushTask = null;
    }

    /** Carpet bots and other mods' fake players are subclasses of {@code ServerPlayer}; a real one is the class itself. */
    private static List<Reports.Online> humans(MinecraftServer mc) {
        return mc.getPlayerList().getPlayers().stream().filter(p -> p.getClass() == ServerPlayer.class)
                .map(p -> new Reports.Online(p.getUUID(), p.getPlainTextName())).toList();
    }

    private static LuckPermsBridge luckPerms() {
        try {
            return new LuckPermsBridge();
        } catch (LinkageError | IllegalStateException e) {
            LOG.warning("LuckPerms API unavailable: " + e.getMessage());
            return null;
        }
    }

    private Map<UUID, BanWatch.Ban> bans() {
        Map<UUID, BanWatch.Ban> out = new HashMap<>();
        for (UserBanListEntry e : server.server().getPlayerList().getBans().getEntries()) {
            if (e.getUser() == null) continue;
            out.put(e.getUser().id(), new BanWatch.Ban(e.getUser().name(), e.getReason(), e.getSource(),
                    e.getCreated() == null ? 0 : e.getCreated().getTime(), e.getExpires() == null ? 0 : e.getExpires().getTime()));
        }
        return out;
    }

    // ---- player events, main thread

    public void join(ServerPlayer p) {
        if (playerEvents != null) playerEvents.join(p.getUUID(), p.getPlainTextName());
    }

    public void quit(ServerPlayer p) {
        if (playerEvents != null) playerEvents.quit(p.getUUID(), p.getPlainTextName());
    }

    /** Any living entity: a player's death is an event, a mob's one more kill in its killer's counters. */
    public void died(LivingEntity entity, DamageSource source) {
        if (entity instanceof ServerPlayer p) {
            death(p, source);
        } else if (stats != null && entity instanceof Mob && killer(entity, source) instanceof ServerPlayer killer) {
            MobCategory category = entity.getType().getCategory();
            stats.add(killer.getUUID(), category == MobCategory.MONSTER || category == MobCategory.MISC ? "npcs" : "animals", 1);
        }
    }

    public void hurt(LivingEntity victim, DamageSource source, float amount) {
        if (stats == null || !(victim instanceof Mob || victim instanceof Player)) return;
        if (source.getEntity() instanceof ServerPlayer attacker && attacker != victim) {
            stats.add(attacker.getUUID(), "damage", Math.round(amount));
        }
    }

    public void built(Entity entity) {
        if (stats != null && entity instanceof ServerPlayer p) stats.add(p.getUUID(), "built", 1);
    }

    public void gathered(Player player) {
        if (stats != null && player instanceof ServerPlayer p && !p.isCreative()) stats.add(p.getUUID(), "gathered", 1);
    }

    public void crafted(Player player, int count) {
        if (stats != null && player instanceof ServerPlayer p) stats.add(p.getUUID(), "crafted", count);
    }

    private static ServerPlayer killer(LivingEntity victim, DamageSource source) {
        return source.getEntity() instanceof ServerPlayer k ? k : victim.getKillCredit() instanceof ServerPlayer k ? k : null;
    }

    private void death(ServerPlayer victim, DamageSource source) {
        if (playerEvents == null) return;
        ServerPlayer killer = killer(victim, source);
        String weapon = "";
        if (killer != null) {
            ItemStack held = killer.getMainHandItem();
            if (!held.isEmpty()) weapon = BuiltInRegistries.ITEM.getKey(held.getItem()).toString();
        }
        playerEvents.death(victim.getUUID(), victim.getPlainTextName(), killer == null ? null : killer.getUUID(),
                killer == null ? null : killer.getPlainTextName(), weapon,
                killer != null && (killer.hasEffect(MobEffects.BLINDNESS) || killer.hasEffect(MobEffects.DARKNESS)));
    }

    public void chat(ServerPlayer p, String message) {
        if (playerEvents != null) playerEvents.chat(p.getUUID(), p.getPlainTextName(), message);
    }

    // ---- for the commands

    Loader loader() { return loader; }
    MessageBundle messages() { return messages; }
    ModServer server() { return server; }

    Text text(UUID player, String key) {
        return messages.text(server.language(player), key);
    }

    PlayerCommands playerCommands() {
        return new PlayerCommands(server, () -> messages, authGate, new PlayerCommands.Hooks() {
            @Override public ApiClient api() { return api; }

            @Override
            public boolean openMenu(UUID player, String page) {
                MenuService m = menus;
                if (m == null) return false;
                m.open(player, page);
                return true;
            }

            @Override
            public boolean report(UUID player, String name, String[] args) {
                ReportMenu r = reportMenu;
                if (r == null) return false;
                r.open(player, name, args);
                return true;
            }

            @Override
            public void linked(UUID player, String websiteUser) {
                if (menus != null) menus.invalidate(player);
            }
        });
    }

    void writeSetup(String url, String token) throws IOException {
        ModConfig.writeSetup(configDir, url, token);
    }

    SyncTask sync() { return sync; }
    CommandQueue queue() { return queue; }

    AdminCommands.State state() {
        return new AdminCommands.State(config, sync, queue, menus != null && menus.enabled(),
                sync == null ? null : forwarding, bedrock, actions);
    }

    List<String> playerSubs() { return PlayerCommands.SUBS; }
}
