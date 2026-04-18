package com.flutemc.link.config;

import com.flutemc.link.util.PlaceholderStyle;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Objects;

/**
 * Typed, immutable snapshot of {@code config.yml}. A new instance is created
 * on every {@code /flutelink reload}.
 */
public final class PluginConfig {

    private final String webUrl;
    private final String token;
    private final int serverId;
    private final int syncIntervalSeconds;
    private final int commandsPerTick;
    private final int connectTimeoutSeconds;
    private final int readTimeoutSeconds;
    private final int callTimeoutSeconds;
    private final boolean persistentQueue;
    private final boolean hmacEnabled;
    private final int maxQueueSize;
    private final ApiPaths apiPaths;
    private final PlaceholderStyle placeholderStyle;
    private final boolean metricsEnabled;
    private final boolean economyEnabled;
    private final boolean luckPermsEnabled;
    private final boolean skinsRestorerEnabled;
    private final boolean liteBansEnabled;
    private final boolean essentialsEnabled;
    private final boolean pushChatEvents;
    private final boolean pushBans;
    private final boolean trackPlaytime;
    private final boolean debug;

    private PluginConfig(Builder b) {
        this.webUrl = b.webUrl;
        this.token = b.token;
        this.serverId = b.serverId;
        this.syncIntervalSeconds = b.syncIntervalSeconds;
        this.commandsPerTick = b.commandsPerTick;
        this.connectTimeoutSeconds = b.connectTimeoutSeconds;
        this.readTimeoutSeconds = b.readTimeoutSeconds;
        this.callTimeoutSeconds = b.callTimeoutSeconds;
        this.persistentQueue = b.persistentQueue;
        this.hmacEnabled = b.hmacEnabled;
        this.maxQueueSize = b.maxQueueSize;
        this.apiPaths = b.apiPaths;
        this.placeholderStyle = b.placeholderStyle;
        this.metricsEnabled = b.metricsEnabled;
        this.economyEnabled = b.economyEnabled;
        this.luckPermsEnabled = b.luckPermsEnabled;
        this.skinsRestorerEnabled = b.skinsRestorerEnabled;
        this.liteBansEnabled = b.liteBansEnabled;
        this.essentialsEnabled = b.essentialsEnabled;
        this.pushChatEvents = b.pushChatEvents;
        this.pushBans = b.pushBans;
        this.trackPlaytime = b.trackPlaytime;
        this.debug = b.debug;
    }

    public static PluginConfig load(JavaPlugin plugin) {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        FileConfiguration cfg = plugin.getConfig();

        String url = Objects.requireNonNullElse(cfg.getString("web-url"), "").trim();
        if (url.endsWith("/")) url = url.substring(0, url.length() - 1);

        return new Builder()
                .webUrl(url)
                .token(Objects.requireNonNullElse(cfg.getString("token"), "").trim())
                .serverId(cfg.getInt("server-id", 0))
                .syncIntervalSeconds(Math.max(5, cfg.getInt("sync-interval", 30)))
                .commandsPerTick(Math.max(1, cfg.getInt("commands-per-tick", 5)))
                .connectTimeoutSeconds(cfg.getInt("http.connect-timeout", 10))
                .readTimeoutSeconds(cfg.getInt("http.read-timeout", 15))
                .callTimeoutSeconds(cfg.getInt("http.call-timeout", 20))
                .persistentQueue(cfg.getBoolean("persistent-queue", true))
                .hmacEnabled(cfg.getBoolean("hmac-enabled", true))
                .maxQueueSize(Math.max(100, cfg.getInt("max-queue-size", 10_000)))
                .apiPaths(ApiPaths.load(cfg.getConfigurationSection("api-paths")))
                .placeholderStyle(PlaceholderStyle.parse(
                        cfg.getString("placeholder-style"), PlaceholderStyle.CURLY))
                .metricsEnabled(cfg.getBoolean("metrics-enabled", true))
                .economyEnabled(cfg.getBoolean("integrations.economy", true))
                .luckPermsEnabled(cfg.getBoolean("integrations.luckperms", true))
                .skinsRestorerEnabled(cfg.getBoolean("integrations.skinsrestorer", true))
                .liteBansEnabled(cfg.getBoolean("integrations.litebans", true))
                .essentialsEnabled(cfg.getBoolean("integrations.essentials", true))
                .pushChatEvents(cfg.getBoolean("push-chat-events", false))
                .pushBans(cfg.getBoolean("push-bans", true))
                .trackPlaytime(cfg.getBoolean("track-playtime", true))
                .debug(cfg.getBoolean("debug", false))
                .build();
    }

    public boolean isConfigured() {
        return !webUrl.isBlank() && !token.isBlank() && serverId > 0;
    }

    public static void writeSetup(JavaPlugin plugin, String webUrl, String token, int serverId) {
        FileConfiguration cfg = plugin.getConfig();
        cfg.set("web-url", webUrl);
        cfg.set("token", token);
        cfg.set("server-id", serverId);
        plugin.saveConfig();
    }

    public String webUrl()                     { return webUrl; }
    public String token()                      { return token; }
    public int serverId()                      { return serverId; }
    public int syncIntervalSeconds()           { return syncIntervalSeconds; }
    public int commandsPerTick()               { return commandsPerTick; }
    public int connectTimeoutSeconds()         { return connectTimeoutSeconds; }
    public int readTimeoutSeconds()            { return readTimeoutSeconds; }
    public int callTimeoutSeconds()            { return callTimeoutSeconds; }
    public boolean persistentQueue()           { return persistentQueue; }
    public boolean hmacEnabled()               { return hmacEnabled; }
    public int maxQueueSize()                  { return maxQueueSize; }
    public ApiPaths apiPaths()                 { return apiPaths; }
    public PlaceholderStyle placeholderStyle() { return placeholderStyle; }
    public boolean metricsEnabled()            { return metricsEnabled; }
    public boolean economyEnabled()            { return economyEnabled; }
    public boolean luckPermsEnabled()          { return luckPermsEnabled; }
    public boolean skinsRestorerEnabled()      { return skinsRestorerEnabled; }
    public boolean liteBansEnabled()           { return liteBansEnabled; }
    public boolean essentialsEnabled()         { return essentialsEnabled; }
    public boolean pushChatEvents()            { return pushChatEvents; }
    public boolean pushBans()                  { return pushBans; }
    public boolean trackPlaytime()             { return trackPlaytime; }
    public boolean debug()                     { return debug; }

    public static final class Builder {
        private String webUrl = "";
        private String token = "";
        private int serverId = 0;
        private int syncIntervalSeconds = 30;
        private int commandsPerTick = 5;
        private int connectTimeoutSeconds = 10;
        private int readTimeoutSeconds = 15;
        private int callTimeoutSeconds = 20;
        private boolean persistentQueue = true;
        private boolean hmacEnabled = true;
        private int maxQueueSize = 10_000;
        private ApiPaths apiPaths = ApiPaths.defaults();
        private PlaceholderStyle placeholderStyle = PlaceholderStyle.CURLY;
        private boolean metricsEnabled = true;
        private boolean economyEnabled = true;
        private boolean luckPermsEnabled = true;
        private boolean skinsRestorerEnabled = true;
        private boolean liteBansEnabled = true;
        private boolean essentialsEnabled = true;
        private boolean pushChatEvents = false;
        private boolean pushBans = true;
        private boolean trackPlaytime = true;
        private boolean debug = false;

        public Builder webUrl(String v)                     { this.webUrl = v; return this; }
        public Builder token(String v)                      { this.token = v; return this; }
        public Builder serverId(int v)                      { this.serverId = v; return this; }
        public Builder syncIntervalSeconds(int v)           { this.syncIntervalSeconds = v; return this; }
        public Builder commandsPerTick(int v)               { this.commandsPerTick = v; return this; }
        public Builder connectTimeoutSeconds(int v)         { this.connectTimeoutSeconds = v; return this; }
        public Builder readTimeoutSeconds(int v)            { this.readTimeoutSeconds = v; return this; }
        public Builder callTimeoutSeconds(int v)            { this.callTimeoutSeconds = v; return this; }
        public Builder persistentQueue(boolean v)           { this.persistentQueue = v; return this; }
        public Builder hmacEnabled(boolean v)               { this.hmacEnabled = v; return this; }
        public Builder maxQueueSize(int v)                  { this.maxQueueSize = v; return this; }
        public Builder apiPaths(ApiPaths v)                 { this.apiPaths = v; return this; }
        public Builder placeholderStyle(PlaceholderStyle v) { this.placeholderStyle = v; return this; }
        public Builder metricsEnabled(boolean v)            { this.metricsEnabled = v; return this; }
        public Builder economyEnabled(boolean v)            { this.economyEnabled = v; return this; }
        public Builder luckPermsEnabled(boolean v)          { this.luckPermsEnabled = v; return this; }
        public Builder skinsRestorerEnabled(boolean v)      { this.skinsRestorerEnabled = v; return this; }
        public Builder liteBansEnabled(boolean v)           { this.liteBansEnabled = v; return this; }
        public Builder essentialsEnabled(boolean v)         { this.essentialsEnabled = v; return this; }
        public Builder pushChatEvents(boolean v)            { this.pushChatEvents = v; return this; }
        public Builder pushBans(boolean v)                  { this.pushBans = v; return this; }
        public Builder trackPlaytime(boolean v)             { this.trackPlaytime = v; return this; }
        public Builder debug(boolean v)                     { this.debug = v; return this; }
        public PluginConfig build()                         { return new PluginConfig(this); }
    }
}
