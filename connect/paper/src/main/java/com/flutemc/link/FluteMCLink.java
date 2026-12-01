package com.flutemc.link;

import com.flutemc.link.action.ActionExecutor;
import com.flutemc.link.action.PaperItemGiver;
import com.flutemc.link.platform.PaperServer;
import com.flutemc.link.event.FluteLinkSyncEvent;
import com.flutemc.link.api.ApiClient;
import com.flutemc.link.api.FluteLinkAPI;
import com.flutemc.link.api.FluteLinkAPIImpl;
import com.flutemc.link.command.FluteLinkCommand;
import com.flutemc.link.command.PaperPlayerCommands;
import com.flutemc.link.config.PaperConfig;
import com.flutemc.link.config.PluginConfig;
import com.flutemc.link.i18n.Messages;
import com.flutemc.link.integration.EconomyBridge;
import com.flutemc.link.integration.EssentialsBridge;
import com.flutemc.link.integration.FloodgateBridge;
import com.flutemc.link.integration.LuckPermsBridge;
import com.flutemc.link.integration.SkinsRestorerBridge;
import com.flutemc.link.listener.AuthPluginListener;
import com.flutemc.link.listener.BanListener;
import com.flutemc.link.listener.LiteBansListener;
import com.flutemc.link.listener.ModerationPluginListener;
import com.flutemc.link.listener.PlayerListener;
import com.flutemc.link.listener.StatsListener;
import com.flutemc.link.listener.VoteListener;
import com.flutemc.link.menu.MenuGui;
import com.flutemc.link.menu.MenuService;
import com.flutemc.link.menu.MenuSession;
import com.flutemc.link.menu.ReportMenu;
import com.flutemc.link.placeholder.FluteLinkExpansion;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.service.AuthGate;
import com.flutemc.link.service.BedrockTrust;
import com.flutemc.link.service.EventBuffer;
import com.flutemc.link.service.PlayerEvents;
import com.flutemc.link.service.PlayerStats;
import com.flutemc.link.service.Reports;
import com.flutemc.link.service.ProxySetup;
import com.flutemc.link.service.Sanctions;
import com.flutemc.link.service.ServerInfoService;
import com.flutemc.link.service.SiteDataCache;
import com.flutemc.link.service.VoteGoalCache;
import com.flutemc.link.task.CommandExecutorTask;
import com.flutemc.link.task.SyncTask;
import com.flutemc.link.util.HybridServerDetector;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import com.flutemc.link.util.Scheduler;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.IntConsumer;
import java.util.logging.Level;

public final class FluteMCLink extends JavaPlugin {

    private PluginConfig config;
    private Messages messages;
    private ApiClient apiClient;
    private CommandQueue commandQueue;
    private SyncTask syncTask;
    private final Scheduler scheduler = new Scheduler(this);
    private final PaperServer server = new PaperServer(scheduler);
    private ProxySetup proxy;
    private BedrockTrust bedrock;
    private ScheduledTask executorTask;
    private ScheduledTask eventFlushTask;
    private ScheduledTask banWatchTask;
    private ActionExecutor actionExecutor;
    private MenuService menuService;
    private ReportMenu reportMenu;
    private EventBuffer eventBuffer;
    private PlayerStats playerStats;
    private LiteBansListener liteBansListener;
    private FluteLinkAPIImpl apiService;
    private EconomyBridge economyBridge;
    private LuckPermsBridge luckPermsBridge;
    private final VoteGoalCache voteGoalCache = new VoteGoalCache();
    private final SiteDataCache siteDataCache = new SiteDataCache();
    private final AuthGate authGate = new AuthGate();   // survives /flutelink reload: pending players stay pending

    private final List<Listener> registeredListeners = new ArrayList<>();
    private boolean papiRegistered = false;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.messages = Messages.load(this);

        HybridServerDetector.Detection det = HybridServerDetector.detect();
        if (det.kind().supported) {
            getLogger().info("Running on " + det.describe() + ".");
        } else {
            getLogger().severe("Unsupported server platform: " + det.describe()
                    + ". Install Paper 1.20.4+ or a hybrid (Mohist / Arclight / Magma / Banner).");
        }

        PaperPlayerCommands playerCommands = new PaperPlayerCommands(this);
        bind("flutelink", new FluteLinkCommand(this, playerCommands));
        for (String name : List.of("flink", "flogin", "fbalance", "fmenu", "freport")) bind(name, playerCommands);

        this.apiService = new FluteLinkAPIImpl(this);
        Bukkit.getServicesManager().register(FluteLinkAPI.class, apiService, this, ServicePriority.Normal);
        getServer().getPluginManager().registerEvents(new MenuGui.Clicks(scheduler), this);

        startServices();
        registerPlaceholders();
    }

    @Override
    public void onDisable() {
        stopServices();
        Bukkit.getServicesManager().unregisterAll(this);
    }

    /** Re-read config.yml + messages.yml and restart all services. */
    public synchronized void reload() {
        stopServices();
        this.messages = Messages.load(this);
        startServices();
    }

    private void bind(String name, TabExecutor executor) {
        PluginCommand cmd = getCommand(name);
        if (cmd == null) return;
        cmd.setExecutor(executor);
        cmd.setTabCompleter(executor);
    }

    private synchronized void startServices() {
        this.config = PaperConfig.load(this);
        if ("setup.http-refused".equals(PluginConfig.urlProblem(config.webUrl(), config.allowInsecureHttp()))) {
            getLogger().warning("not connecting to " + config.webUrl() + ": http:// sends every request and answer in the clear. "
                    + "Use https://, or set allow-insecure-http: true if the site runs on this machine.");
            return;
        }
        if (!config.isConfigured()) {
            getLogger().warning("not configured yet. Run /flutelink setup <site-url> <token> "
                    + "(token: Admin → Servers → server → GameLink).");
            return;
        }
        var pm = getServer().getPluginManager();

        this.economyBridge = config.economyEnabled() ? new EconomyBridge(getLogger()) : null;
        this.luckPermsBridge = config.luckPermsEnabled() && pm.isPluginEnabled("LuckPerms") ? luckPerms() : null;
        boolean liteBans = config.liteBansEnabled() && pm.isPluginEnabled("LiteBans");
        boolean advancedBan = config.advancedBanEnabled() && pm.isPluginEnabled("AdvancedBan");
        String bans = liteBans ? ActionExecutor.LITEBANS : advancedBan ? ActionExecutor.ADVANCEDBAN : null;
        SkinsRestorerBridge skins = config.skinsRestorerEnabled() ? new SkinsRestorerBridge(getLogger()) : null;
        EssentialsBridge essentials = config.essentialsEnabled() ? new EssentialsBridge(getLogger()) : null;

        this.commandQueue = new CommandQueue(config.maxQueueSize(),
                config.persistentQueue() ? getDataFolder().toPath().resolve("queue.json") : null, getLogger());
        commandQueue.load();

        String userAgent = "FluteMCLink/" + getDescription().getVersion()
                + " (" + Bukkit.getName() + "/" + Bukkit.getBukkitVersion() + ")";
        this.apiClient = new ApiClient(config, getLogger(), userAgent);
        this.eventBuffer = new EventBuffer(getLogger(), authGate);
        this.playerStats = new PlayerStats(eventBuffer, authGate, config.pushStats());
        BiFunction<UUID, IntConsumer, MenuSession.Screen> screens = (uuid, click) -> new MenuGui(Bukkit.getPlayer(uuid), click);
        this.menuService = config.menuEnabled() ? new MenuService(server, apiClient, () -> messages.bundle(), authGate,
                () -> syncTask, screens) : null;
        Reports reports = config.reports().enabled() ? new Reports(config.reports(), eventBuffer, FluteMCLink::humans) : null;
        this.reportMenu = reports == null ? null : new ReportMenu(server, () -> messages.bundle(), reports, screens);
        Sanctions sanctions = new Sanctions(eventBuffer);
        this.actionExecutor = new ActionExecutor(server, economyBridge, luckPermsBridge, bans, bans,
                bans == null && essentials != null && essentials.isEnabled() ? essentials : null, sanctions,
                uuid -> { if (menuService != null) menuService.invalidate(uuid); },
                config.allowRaw(), config.commandBlacklist(),
                new PaperItemGiver(player -> messages.get(player, "item.no-room")),
                ActionExecutor.forbiddenGroups(config, luckPermsBridge));

        var guard = pm.getPlugin("BungeeGuard");
        this.proxy = ProxySetup.read(new File("."), guard != null && ProxySetup.bungeeGuardConfigured(
                pm.isPluginEnabled(guard), new File(guard.getDataFolder(), "config.yml")));
        if (proxy.spoofable()) {
            getLogger().warning("BungeeCord IP forwarding without BungeeGuard: anyone who reaches this server's port "
                    + "directly can join under any UUID. Firewall the port or install BungeeGuard; until then the "
                    + "site is told auth_mode=offline.");
        }
        FloodgateBridge floodgate = pm.isPluginEnabled("floodgate") ? FloodgateBridge.find(getClassLoader(), getLogger()) : null;
        var geyser = pm.getPlugin("Geyser-Spigot");
        boolean validates = geyser == null || PaperConfig.geyserValidatesLogins(new File(geyser.getDataFolder(), "config.yml"));
        this.bedrock = new BedrockTrust(floodgate, validates, proxy.modern());
        if (!bedrock.validatesLogins()) {
            getLogger().warning("Geyser's validate-bedrock-login is false: any client can claim any XUID, so Bedrock "
                    + "players (linked ones too) are not reported to the site.");
        }
        authGate.setUntrustedOffline(bedrock::untrustedOffline);
        for (var p : Bukkit.getOnlinePlayers()) authGate.judge(p.getUniqueId(), bedrock.untrustedOnline(p.getUniqueId()));
        ServerInfoService info = new ServerInfoService(getDescription().getVersion(),
                actionExecutor.supportedActions(), menuService != null,
                economyBridge, luckPermsBridge, skins, essentials,
                config.trackPlaytime(), apiService, siteDataCache, authGate, proxy, floodgate, getLogger());

        this.syncTask = new SyncTask(getLogger(), server, apiClient, commandQueue, info, synced -> {
            if (menuService != null) menuService.onSync(synced.menuEnabled(), synced.menuVersion());
            getServer().getPluginManager().callEvent(new FluteLinkSyncEvent(synced.queued(), synced.maintenance()));
        }, voteGoalCache, siteDataCache);
        syncTask.start();
        this.executorTask = scheduler.globalTimer(new CommandExecutorTask(getLogger(), server, commandQueue, actionExecutor,
                config.commandsPerTick(), config.debug(), authGate), 1L, 1L);
        EventBuffer events = eventBuffer;
        ApiClient api = apiClient;
        PlayerStats stats = playerStats;
        SyncTask sync = syncTask;
        this.eventFlushTask = scheduler.asyncTimer(() -> {
            stats.cutIfDue(sync.lastSyncOk());
            events.flush(api);
        }, 5);

        listen(new PlayerListener(new PlayerEvents(syncTask, eventBuffer, playerStats, menuService, authGate, bedrock,
                reports, config.pushChatEvents())));
        if (playerStats.isEnabled()) listen(new StatsListener(playerStats));
        // Offline server + AuthMe/nLogin: players stay pending (unreported) until they log in.
        AuthPluginListener auth = "offline".equals(info.authMode())
                ? AuthPluginListener.register(this, authGate, eventBuffer, syncTask) : null;
        authGate.setActive(auth != null);
        if (auth != null) registeredListeners.add(auth);
        if (config.pushVotes()) {
            VoteListener votes = VoteListener.register(this, eventBuffer);
            if (votes != null) {
                registeredListeners.add(votes);
                getLogger().info("Votifier found, votes are reported to the site.");
            }
        }
        // Sanctions are not an opt-in event: the site waits for the echo of its own actions.
        if (liteBans) {
            liteBansListener = new LiteBansListener(sanctions);
            liteBansListener.register();
        }
        ModerationPluginListener moderation = ModerationPluginListener.register(this, sanctions,
                advancedBan, config.essentialsEnabled());
        if (moderation != null) registeredListeners.add(moderation);
        // a ban plugin keeps its bans in its own storage; without one the vanilla list is where they are
        if (bans == null) this.banWatchTask = scheduler.globalTimer(new BanListener(sanctions), 20L, 20L);

        getLogger().info("linked to " + config.webUrl() + " — actions: "
                + String.join(", ", actionExecutor.supportedActions()));
    }

    /** Citizens and most bot plugins tag their fake players with the {@code NPC} metadata. */
    private static List<Reports.Online> humans(UUID viewer) {
        Player self = Bukkit.getPlayer(viewer);
        return Bukkit.getOnlinePlayers().stream().filter(p -> !p.hasMetadata("NPC") && (self == null || self.canSee(p)))
                .map(p -> new Reports.Online(p.getUniqueId(), p.getName())).toList();
    }

    private LuckPermsBridge luckPerms() {
        try {
            return new LuckPermsBridge();
        } catch (Throwable t) {
            getLogger().warning("LuckPerms API unavailable: " + t.getMessage());
            return null;
        }
    }

    private void listen(Listener l) {
        getServer().getPluginManager().registerEvents(l, this);
        registeredListeners.add(l);
    }

    private synchronized void stopServices() {
        if (syncTask != null) syncTask.stop();
        syncTask = null;
        if (executorTask != null) executorTask.cancel();
        executorTask = null;
        if (eventFlushTask != null) eventFlushTask.cancel();
        eventFlushTask = null;
        if (banWatchTask != null) banWatchTask.cancel();
        banWatchTask = null;
        for (Listener l : registeredListeners) HandlerList.unregisterAll(l);
        registeredListeners.clear();
        if (liteBansListener != null) {
            try { liteBansListener.unregister(); } catch (Throwable ignored) { }
            liteBansListener = null;
        }
        if (playerStats != null) playerStats.cutAll();
        playerStats = null;
        if (eventBuffer != null && apiClient != null && eventBuffer.size() > 0) {
            try { eventBuffer.flush(apiClient); } catch (RuntimeException ignored) { }   // best effort on shutdown
        }
        if (commandQueue != null) commandQueue.save();
        commandQueue = null;
        if (apiClient != null) apiClient.shutdown();
        apiClient = null;
        menuService = null;
        reportMenu = null;
        actionExecutor = null;
        eventBuffer = null;
        economyBridge = null;
        luckPermsBridge = null;
        voteGoalCache.clear();
        siteDataCache.clear();
    }

    private void registerPlaceholders() {
        if (papiRegistered || !Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) return;
        try {
            new FluteLinkExpansion(this).register();
            papiRegistered = true;
        } catch (Throwable t) {
            getLogger().log(Level.WARNING, "failed to register PAPI expansion", t);
        }
    }

    public PluginConfig config()             { return config; }
    public Messages messages()               { return messages; }
    public ApiClient apiClient()             { return apiClient; }
    public CommandQueue commandQueue()       { return commandQueue; }
    public SyncTask syncTask()               { return syncTask; }
    public ActionExecutor actionExecutor()   { return actionExecutor; }
    public MenuService menuService()         { return menuService; }
    public ReportMenu reportMenu()           { return reportMenu; }
    public EventBuffer eventBuffer()         { return eventBuffer; }
    public FluteLinkAPIImpl apiService()     { return apiService; }
    public EconomyBridge economyBridge()     { return economyBridge; }
    public LuckPermsBridge luckPermsBridge() { return luckPermsBridge; }
    public VoteGoalCache voteGoalCache()     { return voteGoalCache; }
    public SiteDataCache siteDataCache()     { return siteDataCache; }
    public AuthGate authGate()               { return authGate; }
    public Scheduler scheduler()             { return scheduler; }
    public PaperServer server()              { return server; }
    public ProxySetup proxy()                { return proxy; }
    public BedrockTrust bedrock()            { return bedrock; }
}
