package com.flutemc.link.config;

import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Objects;

/**
 * Typed, immutable snapshot of {@code config.yml}. A new instance is created
 * on every {@code /flutelink reload}.
 */
public final class PluginConfig {

    private final String webUrl;
    private final String token;
    private final boolean signRequests;
    private final int commandsPerTick;
    private final int connectTimeoutSeconds;
    private final int readTimeoutSeconds;
    private final int callTimeoutSeconds;
    private final boolean persistentQueue;
    private final int maxQueueSize;
    private final boolean economyEnabled;
    private final boolean luckPermsEnabled;
    private final boolean skinsRestorerEnabled;
    private final boolean liteBansEnabled;
    private final boolean essentialsEnabled;
    private final boolean pushChatEvents;
    private final boolean pushBans;
    private final boolean pushVotes;
    private final boolean trackPlaytime;
    private final boolean menuEnabled;
    private final boolean debug;
    private final boolean allowOfflineUuids;
    private final boolean allowRaw;
    private final List<String> commandBlacklist;

    /** Same guard as the Source-engine plugins, in Minecraft terms (shutdown, plugin reload, op, own setup). */
    public static final List<String> DEFAULT_BLACKLIST =
            List.of("stop", "restart", "reload", "rl", "op", "deop", "plugman", "flutelink");

    private PluginConfig(Builder b) {
        this.webUrl = b.webUrl;
        this.token = b.token;
        this.signRequests = b.signRequests;
        this.commandsPerTick = b.commandsPerTick;
        this.connectTimeoutSeconds = b.connectTimeoutSeconds;
        this.readTimeoutSeconds = b.readTimeoutSeconds;
        this.callTimeoutSeconds = b.callTimeoutSeconds;
        this.persistentQueue = b.persistentQueue;
        this.maxQueueSize = b.maxQueueSize;
        this.economyEnabled = b.economyEnabled;
        this.luckPermsEnabled = b.luckPermsEnabled;
        this.skinsRestorerEnabled = b.skinsRestorerEnabled;
        this.liteBansEnabled = b.liteBansEnabled;
        this.essentialsEnabled = b.essentialsEnabled;
        this.pushChatEvents = b.pushChatEvents;
        this.pushBans = b.pushBans;
        this.pushVotes = b.pushVotes;
        this.trackPlaytime = b.trackPlaytime;
        this.menuEnabled = b.menuEnabled;
        this.debug = b.debug;
        this.allowOfflineUuids = b.allowOfflineUuids;
        this.allowRaw = b.allowRaw;
        this.commandBlacklist = b.commandBlacklist;
    }

    public static PluginConfig load(JavaPlugin plugin) {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        FileConfiguration cfg = plugin.getConfig();

        return new Builder()
                .webUrl(normalizeUrl(cfg.getString("web-url")))
                .token(Objects.requireNonNullElse(cfg.getString("token"), "").trim())
                .signRequests(cfg.getBoolean("sign-requests", false))
                .commandsPerTick(Math.max(1, cfg.getInt("commands-per-tick", 5)))
                .connectTimeoutSeconds(cfg.getInt("http.connect-timeout", 10))
                .readTimeoutSeconds(cfg.getInt("http.read-timeout", 15))
                .callTimeoutSeconds(cfg.getInt("http.call-timeout", 20))
                .persistentQueue(cfg.getBoolean("persistent-queue", true))
                .maxQueueSize(Math.max(100, cfg.getInt("max-queue-size", 10_000)))
                .economyEnabled(cfg.getBoolean("integrations.economy", true))
                .luckPermsEnabled(cfg.getBoolean("integrations.luckperms", true))
                .skinsRestorerEnabled(cfg.getBoolean("integrations.skinsrestorer", true))
                .liteBansEnabled(cfg.getBoolean("integrations.litebans", true))
                .essentialsEnabled(cfg.getBoolean("integrations.essentials", true))
                .pushChatEvents(cfg.getBoolean("events.chat", false))
                .pushBans(cfg.getBoolean("events.bans", true))
                .pushVotes(cfg.getBoolean("events.votes", true))
                .trackPlaytime(cfg.getBoolean("track-playtime", true))
                .menuEnabled(cfg.getBoolean("menu.enabled", true))
                .debug(cfg.getBoolean("debug", false))
                .allowOfflineUuids(cfg.getBoolean("debug-allow-offline-uuids", false))
                .allowRaw(cfg.getBoolean("raw-commands.allowed", true))
                .commandBlacklist(cfg.isList("raw-commands.blacklist")
                        ? cfg.getStringList("raw-commands.blacklist") : DEFAULT_BLACKLIST)
                .build();
    }

    public static String normalizeUrl(String url) {
        String u = Objects.requireNonNullElse(url, "").trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    public boolean isConfigured() {
        return (webUrl.startsWith("http://") || webUrl.startsWith("https://")) && !token.isBlank();
    }

    public static void writeSetup(JavaPlugin plugin, String webUrl, String token) {
        FileConfiguration cfg = plugin.getConfig();
        cfg.set("web-url", normalizeUrl(webUrl));
        cfg.set("token", token);
        plugin.saveConfig();
    }

    public String webUrl()                { return webUrl; }
    public String token()                 { return token; }
    public boolean signRequests()         { return signRequests; }
    public int commandsPerTick()          { return commandsPerTick; }
    public int connectTimeoutSeconds()    { return connectTimeoutSeconds; }
    public int readTimeoutSeconds()       { return readTimeoutSeconds; }
    public int callTimeoutSeconds()       { return callTimeoutSeconds; }
    public boolean persistentQueue()      { return persistentQueue; }
    public int maxQueueSize()             { return maxQueueSize; }
    public boolean economyEnabled()       { return economyEnabled; }
    public boolean luckPermsEnabled()     { return luckPermsEnabled; }
    public boolean skinsRestorerEnabled() { return skinsRestorerEnabled; }
    public boolean liteBansEnabled()      { return liteBansEnabled; }
    public boolean essentialsEnabled()    { return essentialsEnabled; }
    public boolean pushChatEvents()       { return pushChatEvents; }
    public boolean pushBans()             { return pushBans; }
    public boolean pushVotes()            { return pushVotes; }
    public boolean trackPlaytime()        { return trackPlaytime; }
    public boolean menuEnabled()          { return menuEnabled; }
    public boolean debug()                { return debug; }
    public boolean allowOfflineUuids()    { return allowOfflineUuids; }
    public boolean allowRaw()             { return allowRaw; }
    public List<String> commandBlacklist() { return commandBlacklist; }

    public static final class Builder {
        private String webUrl = "";
        private String token = "";
        private boolean signRequests = false;
        private int commandsPerTick = 5;
        private int connectTimeoutSeconds = 10;
        private int readTimeoutSeconds = 15;
        private int callTimeoutSeconds = 20;
        private boolean persistentQueue = true;
        private int maxQueueSize = 10_000;
        private boolean economyEnabled = true;
        private boolean luckPermsEnabled = true;
        private boolean skinsRestorerEnabled = true;
        private boolean liteBansEnabled = true;
        private boolean essentialsEnabled = true;
        private boolean pushChatEvents = false;
        private boolean pushBans = true;
        private boolean pushVotes = true;
        private boolean trackPlaytime = true;
        private boolean menuEnabled = true;
        private boolean debug = false;
        private boolean allowOfflineUuids = false;
        private boolean allowRaw = true;
        private List<String> commandBlacklist = DEFAULT_BLACKLIST;

        public Builder webUrl(String v)                { this.webUrl = v; return this; }
        public Builder token(String v)                 { this.token = v; return this; }
        public Builder signRequests(boolean v)         { this.signRequests = v; return this; }
        public Builder commandsPerTick(int v)          { this.commandsPerTick = v; return this; }
        public Builder connectTimeoutSeconds(int v)    { this.connectTimeoutSeconds = v; return this; }
        public Builder readTimeoutSeconds(int v)       { this.readTimeoutSeconds = v; return this; }
        public Builder callTimeoutSeconds(int v)       { this.callTimeoutSeconds = v; return this; }
        public Builder persistentQueue(boolean v)      { this.persistentQueue = v; return this; }
        public Builder maxQueueSize(int v)             { this.maxQueueSize = v; return this; }
        public Builder economyEnabled(boolean v)       { this.economyEnabled = v; return this; }
        public Builder luckPermsEnabled(boolean v)     { this.luckPermsEnabled = v; return this; }
        public Builder skinsRestorerEnabled(boolean v) { this.skinsRestorerEnabled = v; return this; }
        public Builder liteBansEnabled(boolean v)      { this.liteBansEnabled = v; return this; }
        public Builder essentialsEnabled(boolean v)    { this.essentialsEnabled = v; return this; }
        public Builder pushChatEvents(boolean v)       { this.pushChatEvents = v; return this; }
        public Builder pushBans(boolean v)             { this.pushBans = v; return this; }
        public Builder pushVotes(boolean v)            { this.pushVotes = v; return this; }
        public Builder trackPlaytime(boolean v)        { this.trackPlaytime = v; return this; }
        public Builder menuEnabled(boolean v)          { this.menuEnabled = v; return this; }
        public Builder debug(boolean v)                { this.debug = v; return this; }
        public Builder allowOfflineUuids(boolean v)    { this.allowOfflineUuids = v; return this; }
        public Builder allowRaw(boolean v)             { this.allowRaw = v; return this; }
        public Builder commandBlacklist(List<String> v) { this.commandBlacklist = List.copyOf(v); return this; }
        public PluginConfig build()                    { return new PluginConfig(this); }
    }
}
