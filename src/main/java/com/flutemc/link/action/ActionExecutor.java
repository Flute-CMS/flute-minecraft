package com.flutemc.link.action;

import com.flutemc.link.integration.EconomyBridge;
import com.flutemc.link.integration.LuckPermsBridge;
import com.flutemc.link.queue.LinkCommand;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.profile.PlayerProfile;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Runs one delivered command on the main thread (PROTOCOL.md §4–5): {@code raw} on the
 * console, {@code action} through the vocabulary below. Unknown or unavailable actions
 * answer {@code failed: unsupported_action}; an action that needs an absent player
 * answers {@link Result#defer()} so the queue keeps it until the join.
 */
public final class ActionExecutor {

    /** Outcome of one command. {@code deferred} = keep it and wait for the player. */
    public record Result(String status, String reason) {
        public static Result done()                 { return new Result("done", null); }
        public static Result failed(String reason)  { return new Result("failed", reason); }
        public static Result defer()                { return new Result("deferred", "player_offline"); }
        public boolean ok()                         { return "done".equals(status); }
    }

    /** Actions that address one player (PROTOCOL.md §5) — pointless without a Minecraft UUID. */
    private static final java.util.Set<String> PLAYER_ACTIONS = java.util.Set.of(
            "player.kick", "message.player", "message.title", "notify.player",
            "group.add", "group.remove", "economy.deposit", "economy.withdraw", "ban.apply", "ban.lift");

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.builder().character('&').hexColors().build();

    private final EconomyBridge economy;
    private final LuckPermsBridge luckPerms;
    private final boolean liteBans;
    private final Consumer<UUID> menuRefresh;
    private final boolean allowRaw;
    private final List<String> blacklist;

    /**
     * @param economy     null when Vault economy is unavailable
     * @param luckPerms   null when LuckPerms is unavailable
     * @param liteBans    route bans through LiteBans commands instead of the vanilla ban list
     * @param menuRefresh drops cached menus; receives null for "everyone"
     * @param allowRaw    run {@code kind: raw} console commands from the site at all
     * @param blacklist   commands the site may never run (see {@link #findBlocked})
     */
    public ActionExecutor(EconomyBridge economy, LuckPermsBridge luckPerms, boolean liteBans,
                          Consumer<UUID> menuRefresh, boolean allowRaw, List<String> blacklist) {
        this.allowRaw = allowRaw;
        this.blacklist = blacklist;
        this.economy = economy;
        this.luckPerms = luckPerms;
        this.liteBans = liteBans;
        this.menuRefresh = menuRefresh;
    }

    /** {@code platform.capabilities.actions}: only what this server can really do. */
    public List<String> supportedActions() {
        List<String> out = new ArrayList<>(List.of(
                "raw", "player.kick", "message.player", "message.broadcast", "message.title", "notify.player",
                "ban.apply", "ban.lift", "admin.reload", "vip.reload", "menu.refresh"));
        if (luckPerms != null) out.addAll(List.of("group.add", "group.remove"));
        if (economy != null && economy.isEnabled()) out.addAll(List.of("economy.deposit", "economy.withdraw"));
        return out;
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
        Player online = uuid == null ? null : Bukkit.getPlayer(uuid);
        if (uuid == null && PLAYER_ACTIONS.contains(c.action())) {
            return done(Result.failed("invalid_args"));   // no Minecraft identity: waiting would never end
        }

        switch (c.action()) {
            case "admin.reload", "vip.reload" -> { return done(Result.done()); } // nothing cached here
            case "menu.refresh" -> { menuRefresh.accept(uuid); return done(Result.done()); }
            case "message.broadcast" -> { Bukkit.broadcast(text(str(a, "text"))); return done(Result.done()); }
            case "player.kick" -> {
                if (online != null) online.kick(text(str(a, "reason")));
                return done(Result.done());   // nothing to kick is not an error
            }
            case "message.player" -> {
                if (online == null) return done(Result.defer());
                online.sendMessage(text(str(a, "text")));
                return done(Result.done());
            }
            case "message.title" -> {
                if (online == null) return done(Result.defer());
                online.showTitle(Title.title(text(str(a, "title")), text(str(a, "subtitle")), Title.Times.times(
                        ticks(a, "fade_in", 10), ticks(a, "stay", 70), ticks(a, "fade_out", 20))));
                return done(Result.done());
            }
            case "notify.player" -> {
                if (online == null) return done(Result.defer());
                String title = str(a, "title");
                String body = str(a, "text");
                online.showTitle(Title.title(text(title), text(body)));
                online.sendMessage(text(title.isEmpty() ? body : "&b" + title + "&r " + body));
                return done(Result.done());
            }
            case "group.add", "group.remove" -> {
                if (luckPerms == null) return done(Result.failed("unsupported_action"));
                String group = require(a, "group");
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
                OfflinePlayer target = online != null ? online : Bukkit.getOfflinePlayer(uuid);
                boolean ok = economy.applyDelta(target, c.action().equals("economy.deposit") ? amount : -amount);
                return done(ok ? Result.done() : Result.failed("economy transaction refused"));
            }
            case "ban.apply" -> {
                String reason = str(a, "reason");
                long seconds = (long) amount(a.getOrDefault("duration", 0));
                ban(uuid, target(c, uuid), reason, seconds);
                if (online != null) online.kick(text(reason));
                return done(Result.done());
            }
            case "ban.lift" -> {
                unban(uuid, target(c, uuid));
                return done(Result.done());
            }
            default -> { return done(Result.failed("unsupported_action")); }
        }
    }

    /**
     * First blacklist rule matching the command, or null. Case-insensitive; a leading {@code /} and a
     * {@code namespace:} prefix are ignored ({@code minecraft:stop} is {@code stop}); a rule matches the
     * whole command or its first words ({@code plugman} blocks {@code plugman unload X}).
     */
    static String findBlocked(String command, List<String> blacklist) {
        if (command == null) return null;
        String line = String.join(" ", command.trim().toLowerCase(java.util.Locale.ROOT).split("\\s+"));
        if (line.startsWith("/")) line = line.substring(1);
        int space = line.indexOf(' ');
        int colon = line.indexOf(':');
        if (colon >= 0 && (space < 0 || colon < space)) line = line.substring(colon + 1);
        for (String r : blacklist) {
            String rule = r == null ? "" : r.trim().toLowerCase(java.util.Locale.ROOT);
            if (!rule.isEmpty() && (line.equals(rule) || line.startsWith(rule + " "))) return rule;
        }
        return null;
    }

    private Result raw(String command) {
        if (command == null || command.isBlank()) return Result.failed("invalid_args");
        return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command)
                ? Result.done()
                : Result.failed("Unknown command");
    }

    private void ban(UUID uuid, String name, String reason, long seconds) {
        if (liteBans) {
            String dur = seconds > 0 ? " " + liteBansDuration(seconds) : "";
            raw("litebans:ban " + name + dur + (reason.isEmpty() ? "" : " " + oneLine(reason)));
            return;
        }
        Date expires = seconds > 0 ? Date.from(Instant.now().plus(Duration.ofSeconds(seconds))) : null;
        // the server's own profile type: Paper rejects profiles made by Bukkit.createPlayerProfile here
        Bukkit.getOfflinePlayer(uuid).ban(reason.isEmpty() ? null : reason, expires, "Flute");
    }

    private void unban(UUID uuid, String name) {
        if (liteBans) {
            raw("litebans:unban " + name);
            return;
        }
        BanList<PlayerProfile> bans = Bukkit.getBanList(BanList.Type.PROFILE);
        bans.pardon(Bukkit.getOfflinePlayer(uuid).getPlayerProfile());
    }

    // ---- helpers ---------------------------------------------------------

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

    /** LiteBans takes a name or UUID; prefer the name the site sent. */
    private static String target(LinkCommand c, UUID uuid) {
        String n = c.playerName();
        return n != null && n.matches("[A-Za-z0-9_]{1,16}") ? n : uuid.toString();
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

    private static Duration ticks(Map<String, Object> a, String key, long def) {
        Object v = a.get(key);
        long t = v == null ? def : (long) amount(v);
        return Duration.ofMillis(Math.max(0, t) * 50L);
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

    private static String oneLine(String s) {
        return s.replaceAll("[\\r\\n]+", " ");
    }

    private static Component text(String s) {
        return s == null || s.isEmpty() ? Component.empty() : LEGACY.deserialize(s);
    }
}
