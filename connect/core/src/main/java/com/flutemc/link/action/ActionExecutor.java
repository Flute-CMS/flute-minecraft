package com.flutemc.link.action;

import com.flutemc.link.integration.LuckPermsBridge;
import com.flutemc.link.platform.GameServer;
import com.flutemc.link.platform.Text;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.queue.LinkCommand;
import com.flutemc.link.service.Sanctions;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Runs one delivered command (PROTOCOL.md §4–5): {@code raw} on the
 * console, {@code action} through the vocabulary below. Unknown or unavailable actions
 * answer {@code failed: unsupported_action}; an action that needs an absent player
 * answers {@link Result#defer()} so the queue keeps it until the join.
 */
public final class ActionExecutor {

    /** Outcome of one command. {@code deferred} = not now; {@code retryIn} seconds is the hint for the site. */
    public record Result(String status, String reason, Integer retryIn) {
        public static Result done()                 { return new Result("done", null, null); }
        public static Result failed(String reason)  { return new Result("failed", reason, null); }
        public static Result defer()                { return new Result("deferred", CommandQueue.PLAYER_OFFLINE, null); }
        public static Result defer(String reason, int retryIn) { return new Result("deferred", reason, retryIn); }
        public boolean ok()                         { return "done".equals(status); }
        public boolean deferred()                   { return "deferred".equals(status); }
    }

    /** Actions that address one player (PROTOCOL.md §5) — pointless without a Minecraft UUID. */
    private static final java.util.Set<String> PLAYER_ACTIONS = java.util.Set.of(
            "player.kick", "message.player", "message.title", "notify.player",
            "group.add", "group.remove", "economy.deposit", "economy.withdraw", "ban.apply", "ban.lift",
            "comms.gag", "comms.mute", "comms.unblock", ItemGiveRules.ACTION);

    /** Actions that touch the online player's entity: on Folia they must run in the player's region. */
    private static final java.util.Set<String> ON_PLAYER = java.util.Set.of(
            "player.kick", "message.player", "message.title", "notify.player", ItemGiveRules.ACTION);

    public static final String LITEBANS = "litebans";
    public static final String ADVANCEDBAN = "advancedban";

    private final GameServer server;
    private final Economy economy;
    private final LuckPermsBridge luckPerms;
    private final String bans;
    private final String mutes;
    private final Mutes mutePlugin;
    private final Sanctions sanctions;
    private final Consumer<UUID> menuRefresh;
    private final boolean allowRaw;
    private final List<String> blacklist;
    private final ItemGiver itemGive;
    private final java.util.function.Predicate<String> forbiddenGroup;

    /**
     * @param economy     null when no economy is available
     * @param luckPerms   null when LuckPerms is unavailable
     * @param bans        {@link #LITEBANS} / {@link #ADVANCEDBAN}: ban through its commands; null = the server's ban list
     * @param mutes       {@link #LITEBANS} / {@link #ADVANCEDBAN} mute through its commands; null = {@code mutePlugin}
     * @param mutePlugin  mutes through an API when {@code mutes} is null; both null = nothing here can mute
     * @param menuRefresh drops cached menus; receives null for "everyone"
     * @param allowRaw    run {@code kind: raw} console commands from the site at all
     * @param blacklist   commands the site may never run (see {@link #findBlocked})
     * @param itemGive    null leaves {@code minecraft.item.give} unsupported
     * @param forbiddenGroup groups {@code group.add} refuses (see {@link #forbiddenGroups})
     */
    public ActionExecutor(GameServer server, Economy economy, LuckPermsBridge luckPerms, String bans, String mutes,
                          Mutes mutePlugin, Sanctions sanctions, Consumer<UUID> menuRefresh, boolean allowRaw,
                          List<String> blacklist, ItemGiver itemGive, java.util.function.Predicate<String> forbiddenGroup) {
        this.server = server;
        this.forbiddenGroup = forbiddenGroup;
        this.itemGive = itemGive;
        this.allowRaw = allowRaw;
        this.blacklist = blacklist;
        this.economy = economy;
        this.luckPerms = luckPerms;
        this.bans = bans;
        this.mutes = mutes;
        this.mutePlugin = mutePlugin;
        this.sanctions = sanctions;
        this.menuRefresh = menuRefresh;
    }

    /** {@code platform.capabilities.actions}: only what this server can really do. */
    public List<String> supportedActions() {
        List<String> out = new ArrayList<>(List.of(
                "player.kick", "message.player", "message.broadcast", "message.title", "notify.player",
                "ban.apply", "ban.lift", "admin.reload", "vip.reload", "menu.refresh"));
        if (allowRaw) out.add(0, "raw");
        if (luckPerms != null) out.addAll(List.of("group.add", "group.remove"));
        if (economy != null && economy.isEnabled()) out.addAll(List.of("economy.deposit", "economy.withdraw"));
        if (mutes != null || mutePlugin != null) out.addAll(List.of("comms.gag", "comms.unblock"));
        if (itemGive != null) out.add(ItemGiveRules.ACTION);
        return out;
    }

    /** The command must run in its player's region (they are online and the action touches them). */
    public static boolean runsOnPlayer(LinkCommand c) {
        return LinkCommand.ACTION.equals(c.kind()) && ON_PLAYER.contains(c.action());
    }

    public CompletableFuture<Result> execute(LinkCommand c) {
        try {
            if (LinkCommand.RAW.equals(c.kind())) {
                if (!allowRaw) return done(Result.failed("unsupported_action"));
                String rule = findBlocked(c.command(), blacklist);
                if (rule != null) {
                    java.util.logging.Logger.getLogger("FluteMCLink").warning("command " + c.describe()
                            + " refused by raw-commands.blacklist ('" + rule + "')");
                    return done(Result.failed("invalid_args"));
                }
                return done(raw(c.command()));
            }
            if (!LinkCommand.ACTION.equals(c.kind()) || c.action() == null) {
                return CompletableFuture.completedFuture(Result.failed("unsupported_action"));
            }
            return action(c);
        } catch (IllegalArgumentException | java.time.DateTimeException e) {
            return CompletableFuture.completedFuture(Result.failed("invalid_args"));
        } catch (RuntimeException e) {
            return CompletableFuture.completedFuture(Result.failed(e.getClass().getSimpleName() + ": " + e.getMessage()));
        }
    }

    private CompletableFuture<Result> action(LinkCommand c) {
        Map<String, Object> a = c.args();
        UUID uuid = uuid(c);
        boolean online = uuid != null && server.isOnline(uuid);
        if (uuid == null && PLAYER_ACTIONS.contains(c.action())) {
            return done(Result.failed("invalid_args"));   // no Minecraft identity: waiting would never end
        }

        switch (c.action()) {
            case "admin.reload", "vip.reload" -> { return done(Result.done()); } // nothing cached here
            case "menu.refresh" -> { menuRefresh.accept(uuid); return done(Result.done()); }
            case "message.broadcast" -> { server.broadcast(Text.legacy(str(a, "text"))); return done(Result.done()); }
            case "player.kick" -> {
                if (online) server.kick(uuid, Text.legacy(str(a, "reason")));
                return done(Result.done());   // nothing to kick is not an error
            }
            case "message.player" -> {
                if (!online) return done(Result.defer());
                server.send(uuid, Text.legacy(str(a, "text")));
                return done(Result.done());
            }
            case "message.title" -> {
                if (!online) return done(Result.defer());
                server.title(uuid, Text.legacy(str(a, "title")), Text.legacy(str(a, "subtitle")),
                        ticks(a, "fade_in", 10), ticks(a, "stay", 70), ticks(a, "fade_out", 20));
                return done(Result.done());
            }
            case "notify.player" -> {
                if (!online) return done(Result.defer());
                String title = str(a, "title");
                String body = str(a, "text");
                server.title(uuid, Text.legacy(title), Text.legacy(body), 10, 70, 20);
                server.send(uuid, Text.legacy(title.isEmpty() ? body : "&b" + title + "&r " + body));
                return done(Result.done());
            }
            case "group.add", "group.remove" -> {
                String group = require(a, "group");
                if (c.action().equals("group.add") && forbiddenGroup.test(group)) {
                    String why = "forbidden: group '" + group + "' grants admin rights (groups.allow-privileged is off)";
                    java.util.logging.Logger.getLogger("FluteMCLink").warning("command " + c.describe() + " refused, " + why);
                    return done(Result.failed(why));
                }
                if (luckPerms == null) return done(Result.failed("unsupported_action"));
                String exp = str(a, "expires_at");
                CompletableFuture<Void> op = c.action().equals("group.add")
                        ? luckPerms.addGroup(uuid, group, exp.isEmpty() ? null : OffsetDateTime.parse(exp).toInstant())
                        : luckPerms.removeGroup(uuid, group);
                return op.handle((ok, err) -> err == null ? Result.done() : Result.failed("luckperms: " + err.getMessage()));
            }
            case "economy.deposit", "economy.withdraw" -> {
                if (economy == null || !economy.isEnabled()) return done(Result.failed("unsupported_action"));
                double amount = amount(a.get("amount"));
                if (amount <= 0) throw new IllegalArgumentException("amount");
                boolean ok = economy.applyDelta(uuid, c.action().equals("economy.deposit") ? amount : -amount);
                return done(ok ? Result.done() : Result.failed("economy transaction refused"));
            }
            case "ban.apply" -> {
                String reason = str(a, "reason");
                long seconds = (long) amount(a.getOrDefault("duration", 0));
                Result r = sanction(c, uuid, Sanctions.BAN, false, () -> ban(uuid, target(c, uuid), reason, seconds, str(a, "admin")));
                if (r.ok() && online) server.runFor(uuid, () -> server.kick(uuid, Text.legacy(reason)), () -> { });
                return done(r);
            }
            case "ban.lift" -> {
                return done(sanction(c, uuid, Sanctions.BAN, true, () -> unban(uuid, target(c, uuid), str(a, "admin"))));
            }
            case "comms.gag" -> {
                if (mutes == null && mutePlugin == null) return done(Result.failed("unsupported_action"));
                String reason = str(a, "reason");
                long seconds = (long) amount(a.getOrDefault("duration", 0));
                return done(sanction(c, uuid, Sanctions.GAG, false, () -> gag(uuid, target(c, uuid), reason, seconds, str(a, "admin"))));
            }
            case "comms.unblock" -> {
                // there is no voice chat to unblock: "all" is the chat block alone
                if (mutes == null && mutePlugin == null || "mute".equals(str(a, "type"))) return done(Result.failed("unsupported_action"));
                return done(sanction(c, uuid, Sanctions.GAG, true, () -> ungag(uuid, target(c, uuid), str(a, "admin"))));
            }
            case ItemGiveRules.ACTION -> {
                if (itemGive == null) return done(Result.failed("unsupported_action"));
                ItemGiveRules.Spec spec = ItemGiveRules.parse(a);
                if (!online) return done(Result.defer());
                return done(itemGive.give(uuid, spec));
            }
            default -> { return done(Result.failed("unsupported_action")); }
        }
    }

    /**
     * What {@code group.add} refuses unless {@code groups.allow-privileged}: a name on {@code groups.forbidden}, or a
     * LuckPerms group that grants everything, LuckPerms editing or op. A site, or whoever forges it, could
     * otherwise hand out admin; ordinary groups such as {@code vip} stay grantable.
     */
    public static java.util.function.Predicate<String> forbiddenGroups(com.flutemc.link.config.PluginConfig config,
                                                                       LuckPermsBridge luckPerms) {
        if (config.allowPrivilegedGroups()) return group -> false;
        java.util.Set<String> names = config.forbiddenGroups().stream()
                .map(g -> g.trim().toLowerCase(java.util.Locale.ROOT)).collect(java.util.stream.Collectors.toSet());
        return group -> names.contains(group.trim().toLowerCase(java.util.Locale.ROOT))
                || luckPerms != null && luckPerms.grantsAdmin(group);
    }

    /** Commands that run the rest of their line as another command, and how many words they take first. */
    private static final Map<String, Integer> WRAPPERS = Map.of("sudo", 2, "esudo", 2);
    static final String UNPARSED = "<unparsed>";

    /** Shutdown, plugin and data-pack loading, op and the plugin's own setup: refused whatever raw-commands.blacklist says. */
    static final List<String> ALWAYS_BLOCKED = List.of("stop", "restart", "reload", "rl", "op", "deop", "plugman",
            "datapack", "flutelink", "fmclink", "fmcl");

    /**
     * First blacklist rule matching the command, or null. Every part between {@code ;} is checked, and in each
     * part every command it can run: the start, whatever follows any {@code run} word ({@code execute … run},
     * {@code return run}, nested at any depth) and what a wrapper such as {@code sudo <player>} runs. Words are
     * compared case-insensitively without quotes, a leading {@code /} and a {@code namespace:} prefix
     * ({@code minecraft:op} is {@code op}); a rule matches the whole command or its first words. A line break or
     * another control character is refused outright as {@link #UNPARSED}.
     */
    static String findBlocked(String command, List<String> blacklist) {
        if (command == null) return null;
        if (command.chars().anyMatch(ch -> Character.isISOControl(ch) && ch != '\t')) return UNPARSED;
        List<List<String>> rules = java.util.stream.Stream.concat(ALWAYS_BLOCKED.stream(), blacklist.stream()).filter(java.util.Objects::nonNull)
                .map(ActionExecutor::words).filter(w -> !w.isEmpty()).toList();
        for (String part : command.split(";")) {
            List<String> w = words(part);
            for (int i = 0; i < w.size(); i++) {
                if (i > 0 && !"run".equals(w.get(i - 1))) continue;
                String hit = blockedAt(w, i, rules);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    private static String blockedAt(List<String> w, int at, List<List<String>> rules) {
        for (List<String> rule : rules) {
            if (at + rule.size() <= w.size() && w.subList(at, at + rule.size()).equals(rule)) return String.join(" ", rule);
        }
        Integer skip = at < w.size() ? WRAPPERS.get(w.get(at)) : null;
        return skip == null || at + skip >= w.size() ? null : blockedAt(w, at + skip, rules);
    }

    private static List<String> words(String line) {
        List<String> out = new ArrayList<>();
        for (String word : line.replaceAll("[\"'`]", "").trim().toLowerCase(java.util.Locale.ROOT).split("\\s+")) {
            String w = word.replaceFirst("^/+", "");
            int colon = w.indexOf(':');
            if (colon >= 0) w = w.substring(colon + 1);
            if (!w.isEmpty()) out.add(w);
        }
        return out;
    }

    private Result raw(String command) {
        if (command == null || command.isBlank()) return Result.failed("invalid_args");
        return server.dispatch(command)
                ? Result.done()
                : Result.failed("Unknown command");
    }

    /**
     * The ban plugin answers with its own event, possibly before the command returns: expect the
     * echo first, and take it back when nothing was run.
     */
    private Result sanction(LinkCommand c, UUID uuid, String kind, boolean lifted, BooleanSupplier run) {
        sanctions.expect(uuid, kind, lifted, str(c.args(), "ref"));
        if (run.getAsBoolean()) return Result.done();
        sanctions.take(uuid, kind, lifted);
        return Result.failed("the ban plugin refused the command");
    }

    private boolean ban(UUID uuid, String name, String reason, long seconds, String admin) {
        if (bans != null) return punish(bans, "ban", name, reason, seconds, admin);
        server.ban(uuid, name, reason, seconds, admin.isBlank() ? "Flute" : admin);
        return true;
    }

    private boolean unban(UUID uuid, String name, String admin) {
        if (bans != null) return pardon(bans, "unban", name, admin);
        server.pardon(uuid, name);
        return true;
    }

    private boolean gag(UUID uuid, String name, String reason, long seconds, String admin) {
        if (mutes != null) return punish(mutes, "mute", name, reason, seconds, admin);
        if (!mutePlugin.mute(uuid, reason, seconds)) return false;
        // set through the API, which fires no event of its own
        sanctions.report(uuid, name, Sanctions.GAG, false, reason, seconds, null, admin, mutePlugin.source());
        return true;
    }

    private boolean ungag(UUID uuid, String name, String admin) {
        if (mutes != null) return pardon(mutes, "unmute", name, admin);
        if (!mutePlugin.unmute(uuid)) return false;
        sanctions.report(uuid, name, Sanctions.GAG, true, null, 0, null, admin, mutePlugin.source());
        return true;
    }

    private boolean punish(String plugin, String verb, String name, String reason, long seconds, String admin) {
        String dur = seconds > 0 ? " " + liteBansDuration(seconds) : "";
        String why = clean(reason, MAX_REASON);
        if (LITEBANS.equals(plugin)) {
            // "--" ends the flags: a reason cannot smuggle one in
            return raw("litebans:" + verb + " " + name + sender(admin) + dur + (why.isEmpty() ? "" : " -- " + why)).ok();
        }
        // AdvancedBan: timed punishments are separate commands, and the operator is always the console
        return raw("advancedban:" + (seconds > 0 ? "temp" : "") + verb + " " + name + dur + (why.isEmpty() ? "" : " " + why)).ok();
    }

    private boolean pardon(String plugin, String verb, String name, String admin) {
        return raw(plugin + ":" + verb + " " + name + (LITEBANS.equals(plugin) ? sender(admin) : "")).ok();
    }

    private static String sender(String admin) {
        String who = clean(admin, MAX_ADMIN).replace(' ', '_');
        return who.isEmpty() ? "" : " --sender=" + who;
    }

    private static CompletableFuture<Result> done(Result r) {
        return CompletableFuture.completedFuture(r);
    }

    private static UUID uuid(LinkCommand c) {
        try {
            return c.playerUuid() == null ? null : UUID.fromString(c.playerUuid());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** LiteBans takes a name or UUID, AdvancedBan a name; prefer the name the site sent. */
    private String target(LinkCommand c, UUID uuid) {
        String n = c.playerName();
        if (n != null && n.matches("[A-Za-z0-9_]{1,16}")) return n;
        String known = server.name(uuid);
        return known != null ? known : uuid.toString();
    }

    private static String str(Map<String, Object> a, String key) {
        Object v = a.get(key);
        return v == null ? "" : v.toString();
    }

    private static String require(Map<String, Object> a, String key) {
        String v = str(a, key).trim();
        if (v.isEmpty()) throw new IllegalArgumentException(key);
        return v;
    }

    static double amount(Object v) {
        if (v instanceof Number n) return n.doubleValue();
        try {
            return Double.parseDouble(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("amount");
        }
    }

    private static int ticks(Map<String, Object> a, String key, int def) {
        Object v = a.get(key);
        double t = v == null ? def : amount(v);
        return (int) Math.max(0, Math.min(Integer.MAX_VALUE, t));
    }

    /** Largest whole LiteBans unit: 86400 → "1d", 5400 → "90m", 45 → "45s". */
    static String liteBansDuration(long seconds) {
        long[] sizes = {604800, 86400, 3600, 60};
        String[] units = {"w", "d", "h", "m"};
        for (int i = 0; i < sizes.length; i++) {
            if (seconds % sizes[i] == 0) return (seconds / sizes[i]) + units[i];
        }
        return seconds + "s";
    }

    static final int MAX_REASON = 128;
    static final int MAX_ADMIN = 64;

    /**
     * Site text inserted into a console command: one line (a line break or NUL would start a line of its own),
     * no quotes or {@code ;}, at most {@code max} characters.
     */
    static String clean(String s, int max) {
        String one = s.replaceAll("[\\p{Cntrl}\"'`;]+", " ").replaceAll("\\s+", " ").trim();
        return one.length() <= max ? one : one.substring(0, max).trim();
    }

}
