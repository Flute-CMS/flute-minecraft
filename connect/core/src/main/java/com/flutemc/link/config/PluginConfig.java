package com.flutemc.link.config;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;

/**
 * Typed, immutable snapshot of {@code config.yml}. A new instance is created
 * on every {@code /flutelink reload}. Each platform reads its file and hands the values over by dotted path.
 */
public final class PluginConfig {

    private final String webUrl;
    private final String token;
    private final boolean allowInsecureHttp;
    private final int commandsPerTick;
    private final int connectTimeoutSeconds;
    private final int callTimeoutSeconds;
    private final boolean persistentQueue;
    private final int maxQueueSize;
    private final boolean economyEnabled;
    private final boolean luckPermsEnabled;
    private final boolean skinsRestorerEnabled;
    private final boolean liteBansEnabled;
    private final boolean advancedBanEnabled;
    private final boolean essentialsEnabled;
    private final boolean pushChatEvents;
    private final boolean pushVotes;
    private final boolean pushStats;
    private final boolean trackPlaytime;
    private final boolean menuEnabled;
    private final boolean debug;
    private final boolean allowRaw;
    private final List<String> commandBlacklist;
    private final boolean allowPrivilegedGroups;
    private final List<String> forbiddenGroups;
    private final ReportSettings reports;

    /**
     * {@code reports.*}: one report on the same player per {@code sameTargetSeconds}, at most {@code maxReports} per
     * {@code windowSeconds} from one player; the target's last {@code chatLines} chat lines younger than {@code chatSeconds} go along.
     */
    public record ReportSettings(boolean enabled, List<String> reasons, int sameTargetSeconds, int maxReports,
                                 int windowSeconds, int chatLines, int chatSeconds) {
        public static final List<String> DEFAULT_REASONS = List.of("cheat", "abuse", "grief", "other");
        public static final ReportSettings DEFAULTS = new ReportSettings(true, DEFAULT_REASONS, 300, 3, 600, 10, 300);
    }

    /** Same guard as the Source-engine plugins, in Minecraft terms (shutdown, plugin reload, op, own setup). */
    public static final List<String> DEFAULT_BLACKLIST =
            List.of("stop", "restart", "reload", "rl", "op", "deop", "plugman", "flutelink", "fmclink", "fmcl");

    public static final List<String> DEFAULT_FORBIDDEN_GROUPS =
            List.of("owner", "admin", "administrator", "superadmin", "root", "op", "operator");

    private PluginConfig(Builder b) {
        this.webUrl = b.webUrl;
        this.token = b.token;
        this.allowInsecureHttp = b.allowInsecureHttp;
        this.commandsPerTick = b.commandsPerTick;
        this.connectTimeoutSeconds = b.connectTimeoutSeconds;
        this.callTimeoutSeconds = b.callTimeoutSeconds;
        this.persistentQueue = b.persistentQueue;
        this.maxQueueSize = b.maxQueueSize;
        this.economyEnabled = b.economyEnabled;
        this.luckPermsEnabled = b.luckPermsEnabled;
        this.skinsRestorerEnabled = b.skinsRestorerEnabled;
        this.liteBansEnabled = b.liteBansEnabled;
        this.advancedBanEnabled = b.advancedBanEnabled;
        this.essentialsEnabled = b.essentialsEnabled;
        this.pushChatEvents = b.pushChatEvents;
        this.pushVotes = b.pushVotes;
        this.pushStats = b.pushStats;
        this.trackPlaytime = b.trackPlaytime;
        this.menuEnabled = b.menuEnabled;
        this.debug = b.debug;
        this.allowRaw = b.allowRaw;
        this.commandBlacklist = b.commandBlacklist;
        this.allowPrivilegedGroups = b.allowPrivilegedGroups;
        this.forbiddenGroups = b.forbiddenGroups;
        this.reports = b.reports;
    }

    /** @param cfg a value by dotted path ({@code http.connect-timeout}), null when absent */
    public static PluginConfig read(Function<String, Object> cfg) {
        return new Builder()
                .webUrl(normalizeUrl(string(cfg, "web-url")))
                .token(Objects.requireNonNullElse(string(cfg, "token"), "").trim())
                .allowInsecureHttp(bool(cfg, "allow-insecure-http", false))
                .commandsPerTick(Math.max(1, integer(cfg, "commands-per-tick", 5)))
                .connectTimeoutSeconds(integer(cfg, "http.connect-timeout", 10))
                .callTimeoutSeconds(integer(cfg, "http.call-timeout", 20))
                .persistentQueue(bool(cfg, "persistent-queue", true))
                .maxQueueSize(Math.max(100, integer(cfg, "max-queue-size", 10_000)))
                .economyEnabled(bool(cfg, "integrations.economy", true))
                .luckPermsEnabled(bool(cfg, "integrations.luckperms", true))
                .skinsRestorerEnabled(bool(cfg, "integrations.skinsrestorer", true))
                .liteBansEnabled(bool(cfg, "integrations.litebans", true))
                .advancedBanEnabled(bool(cfg, "integrations.advancedban", true))
                .essentialsEnabled(bool(cfg, "integrations.essentials", true))
                .pushChatEvents(bool(cfg, "events.chat", false))
                .pushVotes(bool(cfg, "events.votes", true))
                .pushStats(bool(cfg, "events.stats", true))
                .trackPlaytime(bool(cfg, "track-playtime", true))
                .menuEnabled(bool(cfg, "menu.enabled", true))
                .debug(bool(cfg, "debug", false))
                .allowRaw(bool(cfg, "raw-commands.allowed", false))
                .commandBlacklist(cfg.apply("raw-commands.blacklist") instanceof List<?> l
                        ? l.stream().map(String::valueOf).toList() : DEFAULT_BLACKLIST)
                .allowPrivilegedGroups(bool(cfg, "groups.allow-privileged", false))
                .forbiddenGroups(cfg.apply("groups.forbidden") instanceof List<?> l
                        ? l.stream().map(String::valueOf).toList() : DEFAULT_FORBIDDEN_GROUPS)
                .reports(reports(cfg))
                .build();
    }

    private static ReportSettings reports(Function<String, Object> cfg) {
        // the code is what the site files the report under: a word, never free text
        List<String> reasons = cfg.apply("reports.reasons") instanceof List<?> l
                ? l.stream().map(v -> String.valueOf(v).trim().toLowerCase(Locale.ROOT))
                        .filter(v -> v.matches("[a-z0-9_-]{1,32}")).distinct().toList()
                : List.of();
        return new ReportSettings(bool(cfg, "reports.enabled", true),
                reasons.isEmpty() ? ReportSettings.DEFAULT_REASONS : reasons,
                Math.max(0, integer(cfg, "reports.same-target-seconds", 300)),
                Math.max(1, integer(cfg, "reports.max-reports", 3)),
                Math.max(0, integer(cfg, "reports.window-seconds", 600)),
                Math.max(0, Math.min(20, integer(cfg, "reports.chat-lines", 10))),
                Math.max(0, integer(cfg, "reports.chat-seconds", 300)));
    }

    public static String normalizeUrl(String url) {
        String u = Objects.requireNonNullElse(url, "").trim();
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    public boolean isConfigured() {
        return urlProblem(webUrl, allowInsecureHttp) == null && !token.isBlank();
    }

    /**
     * The message key that refuses {@code url}, or null when the plugin may talk to it. Plain http shows every
     * request and answer to anyone on the way, so it takes {@code allow-insecure-http}.
     */
    public static String urlProblem(String url, boolean allowHttp) {
        java.net.URI uri;
        try {
            uri = java.net.URI.create(normalizeUrl(url));
        } catch (IllegalArgumentException e) {
            return "setup.bad-url";
        }
        if (uri.getHost() == null) return "setup.bad-url";
        if ("https".equals(uri.getScheme())) return null;
        if ("http".equals(uri.getScheme())) return allowHttp ? null : "setup.http-refused";
        return "setup.bad-url";
    }

    private static String string(Function<String, Object> cfg, String path) {
        Object v = cfg.apply(path);
        return v == null ? null : v.toString();
    }

    private static boolean bool(Function<String, Object> cfg, String path, boolean def) {
        return cfg.apply(path) instanceof Boolean b ? b : def;
    }

    private static int integer(Function<String, Object> cfg, String path, int def) {
        return cfg.apply(path) instanceof Number n ? n.intValue() : def;
    }

    public String webUrl()                { return webUrl; }
    public String token()                 { return token; }
    public boolean allowInsecureHttp()    { return allowInsecureHttp; }
    public int commandsPerTick()          { return commandsPerTick; }
    public int connectTimeoutSeconds()    { return connectTimeoutSeconds; }
    public int callTimeoutSeconds()       { return callTimeoutSeconds; }
    public boolean persistentQueue()      { return persistentQueue; }
    public int maxQueueSize()             { return maxQueueSize; }
    public boolean economyEnabled()       { return economyEnabled; }
    public boolean luckPermsEnabled()     { return luckPermsEnabled; }
    public boolean skinsRestorerEnabled() { return skinsRestorerEnabled; }
    public boolean liteBansEnabled()      { return liteBansEnabled; }
    public boolean advancedBanEnabled()   { return advancedBanEnabled; }
    public boolean essentialsEnabled()    { return essentialsEnabled; }
    public boolean pushChatEvents()       { return pushChatEvents; }
    public boolean pushVotes()            { return pushVotes; }
    public boolean pushStats()            { return pushStats; }
    public boolean trackPlaytime()        { return trackPlaytime; }
    public boolean menuEnabled()          { return menuEnabled; }
    public boolean debug()                { return debug; }
    public boolean allowRaw()             { return allowRaw; }
    public List<String> commandBlacklist() { return commandBlacklist; }
    public boolean allowPrivilegedGroups() { return allowPrivilegedGroups; }
    public List<String> forbiddenGroups()  { return forbiddenGroups; }
    public ReportSettings reports()        { return reports; }

    public static final class Builder {
        private String webUrl = "";
        private String token = "";
        private boolean allowInsecureHttp = false;
        private int commandsPerTick = 5;
        private int connectTimeoutSeconds = 10;
        private int callTimeoutSeconds = 20;
        private boolean persistentQueue = true;
        private int maxQueueSize = 10_000;
        private boolean economyEnabled = true;
        private boolean luckPermsEnabled = true;
        private boolean skinsRestorerEnabled = true;
        private boolean liteBansEnabled = true;
        private boolean advancedBanEnabled = true;
        private boolean essentialsEnabled = true;
        private boolean pushChatEvents = false;
        private boolean pushVotes = true;
        private boolean pushStats = true;
        private boolean trackPlaytime = true;
        private boolean menuEnabled = true;
        private boolean debug = false;
        private boolean allowRaw = false;
        private List<String> commandBlacklist = DEFAULT_BLACKLIST;
        private boolean allowPrivilegedGroups = false;
        private List<String> forbiddenGroups = DEFAULT_FORBIDDEN_GROUPS;
        private ReportSettings reports = ReportSettings.DEFAULTS;

        public Builder webUrl(String v)                { this.webUrl = v; return this; }
        public Builder token(String v)                 { this.token = v; return this; }
        public Builder allowInsecureHttp(boolean v)    { this.allowInsecureHttp = v; return this; }
        public Builder commandsPerTick(int v)          { this.commandsPerTick = v; return this; }
        public Builder connectTimeoutSeconds(int v)    { this.connectTimeoutSeconds = v; return this; }
        public Builder callTimeoutSeconds(int v)       { this.callTimeoutSeconds = v; return this; }
        public Builder persistentQueue(boolean v)      { this.persistentQueue = v; return this; }
        public Builder maxQueueSize(int v)             { this.maxQueueSize = v; return this; }
        public Builder economyEnabled(boolean v)       { this.economyEnabled = v; return this; }
        public Builder luckPermsEnabled(boolean v)     { this.luckPermsEnabled = v; return this; }
        public Builder skinsRestorerEnabled(boolean v) { this.skinsRestorerEnabled = v; return this; }
        public Builder liteBansEnabled(boolean v)      { this.liteBansEnabled = v; return this; }
        public Builder advancedBanEnabled(boolean v)   { this.advancedBanEnabled = v; return this; }
        public Builder essentialsEnabled(boolean v)    { this.essentialsEnabled = v; return this; }
        public Builder pushChatEvents(boolean v)       { this.pushChatEvents = v; return this; }
        public Builder pushVotes(boolean v)            { this.pushVotes = v; return this; }
        public Builder pushStats(boolean v)            { this.pushStats = v; return this; }
        public Builder trackPlaytime(boolean v)        { this.trackPlaytime = v; return this; }
        public Builder menuEnabled(boolean v)          { this.menuEnabled = v; return this; }
        public Builder debug(boolean v)                { this.debug = v; return this; }
        public Builder allowRaw(boolean v)             { this.allowRaw = v; return this; }
        public Builder commandBlacklist(List<String> v) { this.commandBlacklist = List.copyOf(v); return this; }
        public Builder allowPrivilegedGroups(boolean v) { this.allowPrivilegedGroups = v; return this; }
        public Builder forbiddenGroups(List<String> v)  { this.forbiddenGroups = List.copyOf(v); return this; }
        public Builder reports(ReportSettings v)       { this.reports = v; return this; }
        public PluginConfig build()                    { return new PluginConfig(this); }
    }
}
