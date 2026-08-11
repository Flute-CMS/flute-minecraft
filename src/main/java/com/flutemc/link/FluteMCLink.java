package com.flutemc.link;

import com.flutemc.link.api.ApiClient;
import com.flutemc.link.api.FluteLinkAPI;
import com.flutemc.link.api.FluteLinkAPIImpl;
import com.flutemc.link.command.FluteLinkCommand;
import com.flutemc.link.config.PluginConfig;
import com.flutemc.link.i18n.Messages;
import com.flutemc.link.integration.EconomyBridge;
import com.flutemc.link.integration.EssentialsBridge;
import com.flutemc.link.integration.LiteBansBridge;
import com.flutemc.link.integration.LuckPermsBridge;
import com.flutemc.link.integration.SkinsRestorerBridge;
import com.flutemc.link.listener.BanListener;
import com.flutemc.link.listener.VoteListener;
import com.flutemc.link.listener.PlayerListener;
import com.flutemc.link.placeholder.FluteLinkExpansion;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.service.PlaytimeTracker;
import com.flutemc.link.service.ResponseApplier;
import com.flutemc.link.service.ServerInfoService;
import com.flutemc.link.service.SiteDataCache;
import com.flutemc.link.service.VoteGoalCache;
import com.flutemc.link.task.CommandExecutorTask;
import com.flutemc.link.task.SyncTask;
import com.flutemc.link.util.HybridServerDetector;
import com.flutemc.link.util.PlaceholderResolver;
import org.bukkit.Bukkit;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Path;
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
    private FluteLinkAPIImpl apiService;
    private EconomyBridge economyBridge;
    private LuckPermsBridge luckPermsBridge;
    private SkinsRestorerBridge skinsRestorerBridge;
    private LiteBansBridge liteBansBridge;
    private EssentialsBridge essentialsBridge;
    private PlaytimeTracker playtimeTracker;
    private VoteGoalCache voteGoalCache;
    private SiteDataCache siteDataCache;

    private final List<Listener> registeredListeners = new ArrayList<>();
    private boolean papiRegistered = false;
    private boolean serviceRegistered = false;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.messages = Messages.load(this);

        HybridServerDetector.Detection det = HybridServerDetector.detect();
        if (det.kind().supported) {
            getLogger().info("[FluteMCLink] Running on " + det.describe() + ".");
        } else {
            getLogger().severe("[FluteMCLink] Unsupported server platform: "
                    + det.describe() + ". Install Paper 1.20.1+ or a hybrid "
                    + "(Mohist / Arclight / Magma / Banner).");
        }

        var cmd = getCommand("flutelink");
        if (cmd != null) {
            FluteLinkCommand executor = new FluteLinkCommand(this);
            cmd.setExecutor(executor);
            cmd.setTabCompleter(executor);
        }

        this.apiService = new FluteLinkAPIImpl(this);
        registerService();

        startServices();
        registerPlaceholders();
    }

    @Override
    public void onDisable() {
        stopServices();
        if (serviceRegistered) {
            Bukkit.getServicesManager().unregisterAll(this);
            serviceRegistered = false;
        }
    }

    /** Re-read config.yml + messages.yml and restart all services. */
    public synchronized void reload() {
        stopServices();
        this.messages = Messages.load(this);
        startServices();
    }

    private synchronized void startServices() {
        this.config = PluginConfig.load(this);

        if (!config.isConfigured()) {
            getLogger().warning(
                    "[FluteMCLink] plugin is not configured yet. Run /flutelink setup <url> <server-id> <token>.");
            return;
        }

        // Integrations — nullable when disabled by config or missing plugin.
        this.economyBridge = config.economyEnabled()
                ? new EconomyBridge(getLogger()) : null;
        this.luckPermsBridge = config.luckPermsEnabled()
                ? new LuckPermsBridge(getLogger()) : null;
        this.skinsRestorerBridge = config.skinsRestorerEnabled()
                ? new SkinsRestorerBridge(getLogger()) : null;
        this.essentialsBridge = config.essentialsEnabled()
                ? new EssentialsBridge(getLogger()) : null;
        this.liteBansBridge = config.liteBansEnabled()
                ? new LiteBansBridge(this, getLogger(), null) : null;
        this.playtimeTracker = new PlaytimeTracker();
        this.voteGoalCache = new VoteGoalCache();
        this.siteDataCache = new SiteDataCache();

        Path queueFile = getDataFolder().toPath().resolve("queue.json");
        this.commandQueue = new CommandQueue(
                config.maxQueueSize(), queueFile, config.persistentQueue(), getLogger());
        commandQueue.load();

        String userAgent = "FluteMCLink/" + getDescription().getVersion()
                + " (" + Bukkit.getName() + "/" + Bukkit.getBukkitVersion() + ")";
        this.apiClient = new ApiClient(config, getLogger(), userAgent);

        ServerInfoService info = new ServerInfoService(
                config.serverId(),
                getDescription().getVersion(),
                economyBridge, luckPermsBridge, skinsRestorerBridge,
                essentialsBridge, playtimeTracker,
                apiService, siteDataCache, getLogger());
        ResponseApplier applier = new ResponseApplier(this, economyBridge);

        this.syncTask = new SyncTask(this, apiClient, commandQueue, info, applier, voteGoalCache, siteDataCache);
        PlaceholderResolver placeholders = new PlaceholderResolver(config.placeholderStyle());
        this.executorTask = new CommandExecutorTask(this, apiClient, commandQueue, config, placeholders);

        long syncTicks = Math.max(1L, config.syncIntervalSeconds() * 20L);
        syncTask.runTaskTimer(this, 20L, syncTicks);
        executorTask.runTaskTimer(this, 1L, 1L);

        PlayerListener playerListener = new PlayerListener(
                this, syncTask, apiClient, playtimeTracker, config.pushChatEvents());
        getServer().getPluginManager().registerEvents(playerListener, this);
        registeredListeners.add(playerListener);

        VoteListener voteListener = VoteListener.register(this, apiClient);
        if (voteListener != null) {
            registeredListeners.add(voteListener);
            getLogger().info("[FluteMCLink] Votifier found, votes are reported to the website.");
        }

        if (config.pushBans()) {
            BanListener banListener = new BanListener(this, apiClient);
            getServer().getPluginManager().registerEvents(banListener, this);
            registeredListeners.add(banListener);
        }

        getLogger().info("[FluteMCLink] services started, syncing every "
                + config.syncIntervalSeconds() + "s.");
    }

    private synchronized void stopServices() {
        if (syncTask != null) {
            try { syncTask.cancel(); } catch (IllegalStateException ignored) {}
            syncTask = null;
        }
        if (executorTask != null) {
            try { executorTask.cancel(); } catch (IllegalStateException ignored) {}
            executorTask = null;
        }
        for (Listener l : registeredListeners) HandlerList.unregisterAll(l);
        registeredListeners.clear();

        if (commandQueue != null) {
            commandQueue.save();
            commandQueue = null;
        }
        if (apiClient != null) {
            apiClient.shutdown();
            apiClient = null;
        }
        economyBridge = null;
        luckPermsBridge = null;
        skinsRestorerBridge = null;
        liteBansBridge = null;
        essentialsBridge = null;
        playtimeTracker = null;
        if (voteGoalCache != null) voteGoalCache.clear();
        voteGoalCache = null;
    }

    private void registerService() {
        if (serviceRegistered) return;
        Bukkit.getServicesManager().register(FluteLinkAPI.class, apiService, this, ServicePriority.Normal);
        serviceRegistered = true;
    }

    private void registerPlaceholders() {
        if (papiRegistered) return;
        if (!Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) return;
        try {
            new FluteLinkExpansion(this).register();
            papiRegistered = true;
            getLogger().info("[FluteMCLink] PlaceholderAPI expansion registered.");
        } catch (Throwable t) {
            getLogger().log(Level.WARNING, "[FluteMCLink] failed to register PAPI expansion", t);
        }
    }

    // Accessors ------------------------------------------------------------
    public PluginConfig          config()                { return config; }
    public Messages              messages()              { return messages; }
    public ApiClient             apiClient()             { return apiClient; }
    public CommandQueue          commandQueue()          { return commandQueue; }
    public SyncTask              syncTask()              { return syncTask; }
    public FluteLinkAPIImpl      apiService()            { return apiService; }
    public EconomyBridge         economyBridge()         { return economyBridge; }
    public LuckPermsBridge       luckPermsBridge()       { return luckPermsBridge; }
    public SkinsRestorerBridge   skinsRestorerBridge()   { return skinsRestorerBridge; }
    public LiteBansBridge        liteBansBridge()        { return liteBansBridge; }
    public EssentialsBridge      essentialsBridge()      { return essentialsBridge; }
    public PlaytimeTracker       playtimeTracker()       { return playtimeTracker; }
    public VoteGoalCache         voteGoalCache()         { return voteGoalCache; }
    public SiteDataCache         siteDataCache()         { return siteDataCache; }
}
