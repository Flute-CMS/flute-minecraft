package com.flutemc.link;

import com.flutemc.link.action.ActionExecutor;
import com.flutemc.link.api.ApiClient;
import com.flutemc.link.api.FluteLinkAPI;
import com.flutemc.link.api.FluteLinkAPIImpl;
import com.flutemc.link.command.FluteLinkCommand;
import com.flutemc.link.command.PlayerCommands;
import com.flutemc.link.config.PluginConfig;
import com.flutemc.link.i18n.Messages;
import com.flutemc.link.integration.EconomyBridge;
import com.flutemc.link.integration.EssentialsBridge;
import com.flutemc.link.integration.LuckPermsBridge;
import com.flutemc.link.integration.SkinsRestorerBridge;
import com.flutemc.link.listener.AuthPluginListener;
import com.flutemc.link.listener.BanListener;
import com.flutemc.link.listener.LiteBansListener;
import com.flutemc.link.listener.PlayerListener;
import com.flutemc.link.listener.VoteListener;
import com.flutemc.link.menu.MenuGui;
import com.flutemc.link.menu.MenuService;
import com.flutemc.link.placeholder.FluteLinkExpansion;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.service.AuthGate;
import com.flutemc.link.service.EventBuffer;
import com.flutemc.link.service.PlaytimeTracker;
import com.flutemc.link.service.ServerInfoService;
import com.flutemc.link.service.SiteDataCache;
import com.flutemc.link.service.VoteGoalCache;
import com.flutemc.link.task.CommandExecutorTask;
import com.flutemc.link.task.SyncTask;
import com.flutemc.link.util.HybridServerDetector;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;

public final class FluteMCLink extends JavaPlugin {

    private PluginConfig config;
    private Messages messages;
    private ApiClient apiClient;
    private CommandQueue commandQueue;
    private SyncTask syncTask;
    private CommandExecutorTask executorTask;
    private BukkitTask eventFlushTask;
    private ActionExecutor actionExecutor;
    private MenuService menuService;
    private EventBuffer eventBuffer;
    private LiteBansListener liteBansListener;
    private FluteLinkAPIImpl apiService;
    private EconomyBridge economyBridge;
    private LuckPermsBridge luckPermsBridge;
    private PlaytimeTracker playtimeTracker;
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

        PlayerCommands playerCommands = new PlayerCommands(this);
        bind("flutelink", new FluteLinkCommand(this, playerCommands));
        for (String name : List.of("flink", "flogin", "fbalance", "fmenu")) bind(name, playerCommands);

        this.apiService = new FluteLinkAPIImpl(this);
        Bukkit.getServicesManager().register(FluteLinkAPI.class, apiService, this, ServicePriority.Normal);
        getServer().getPluginManager().registerEvents(new MenuGui.Clicks(this), this);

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
        this.config = PluginConfig.load(this);
        if (!config.isConfigured()) {
            getLogger().warning("not configured yet. Run /flutelink setup <site-url> <token> "
                    + "(token: Admin → Servers → server → Flute Link).");
            return;
        }
        var pm = getServer().getPluginManager();

        this.economyBridge = config.economyEnabled() ? new EconomyBridge(getLogger()) : null;
        this.luckPermsBridge = config.luckPermsEnabled() && pm.isPluginEnabled("LuckPerms") ? luckPerms() : null;
        boolean liteBans = config.liteBansEnabled() && pm.isPluginEnabled("LiteBans");
        SkinsRestorerBridge skins = config.skinsRestorerEnabled() ? new SkinsRestorerBridge(getLogger()) : null;
        EssentialsBridge essentials = config.essentialsEnabled() ? new EssentialsBridge(getLogger()) : null;
        this.playtimeTracker = new PlaytimeTracker();

        this.commandQueue = new CommandQueue(config.maxQueueSize(),
                config.persistentQueue() ? getDataFolder().toPath().resolve("queue.json") : null, getLogger());
        commandQueue.load();

        String userAgent = "FluteMCLink/" + getDescription().getVersion()
                + " (" + Bukkit.getName() + "/" + Bukkit.getBukkitVersion() + ")";
        this.apiClient = new ApiClient(config, getLogger(), userAgent);
        this.eventBuffer = new EventBuffer(getLogger(), authGate);
        this.menuService = config.menuEnabled() ? new MenuService(this, apiClient, true) : null;
        this.actionExecutor = new ActionExecutor(economyBridge, luckPermsBridge, liteBans,
                uuid -> { if (menuService != null) menuService.invalidate(uuid); },
                config.allowRaw(), config.commandBlacklist());

        ServerInfoService info = new ServerInfoService(getDescription().getVersion(),
                actionExecutor.supportedActions(), menuService != null,
                economyBridge, luckPermsBridge, skins, essentials,
                config.trackPlaytime() ? playtimeTracker : null, apiService, siteDataCache, authGate, getLogger());

        this.syncTask = new SyncTask(this, apiClient, commandQueue, info, menuService, voteGoalCache, siteDataCache);
        syncTask.start();
        this.executorTask = new CommandExecutorTask(this, commandQueue, actionExecutor,
                config.commandsPerTick(), config.debug(), authGate);
        executorTask.runTaskTimer(this, 1L, 1L);
        EventBuffer events = eventBuffer;
        ApiClient api = apiClient;
        this.eventFlushTask = Bukkit.getScheduler().runTaskTimerAsynchronously(this, () -> events.flush(api), 100L, 100L);

        listen(new PlayerListener(syncTask, eventBuffer, playtimeTracker, menuService, authGate, config.pushChatEvents()));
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
        if (config.pushBans()) {
            if (liteBans) {
                liteBansListener = new LiteBansListener(eventBuffer);
                liteBansListener.register();
            } else {
                listen(new BanListener(eventBuffer));
            }
        }

        getLogger().info("linked to " + config.webUrl() + " — actions: "
                + String.join(", ", actionExecutor.supportedActions()));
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
        if (executorTask != null) {
            try { executorTask.cancel(); } catch (IllegalStateException ignored) { }
            executorTask = null;
        }
        if (eventFlushTask != null) eventFlushTask.cancel();
        eventFlushTask = null;
        for (Listener l : registeredListeners) HandlerList.unregisterAll(l);
        registeredListeners.clear();
        if (liteBansListener != null) {
            try { liteBansListener.unregister(); } catch (Throwable ignored) { }
            liteBansListener = null;
        }
        if (eventBuffer != null && apiClient != null && eventBuffer.size() > 0) {
            try { eventBuffer.flush(apiClient); } catch (RuntimeException ignored) { }   // best effort on shutdown
        }
        if (commandQueue != null) commandQueue.save();
        commandQueue = null;
        if (apiClient != null) apiClient.shutdown();
        apiClient = null;
        menuService = null;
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
    public EventBuffer eventBuffer()         { return eventBuffer; }
    public FluteLinkAPIImpl apiService()     { return apiService; }
    public EconomyBridge economyBridge()     { return economyBridge; }
    public LuckPermsBridge luckPermsBridge() { return luckPermsBridge; }
    public VoteGoalCache voteGoalCache()     { return voteGoalCache; }
    public SiteDataCache siteDataCache()     { return siteDataCache; }
    public AuthGate authGate()               { return authGate; }
}
