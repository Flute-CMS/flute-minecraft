package com.flutemc.link.command;

import com.flutemc.link.FluteMCLink;
import com.flutemc.link.api.ApiClient;
import com.flutemc.link.api.dto.LinkRequest;
import com.flutemc.link.api.dto.LinkResponse;
import com.flutemc.link.api.dto.LoginLinkResponse;
import com.flutemc.link.config.PluginConfig;
import com.flutemc.link.event.PlayerLinkedEvent;
import com.flutemc.link.i18n.Messages;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.task.SyncTask;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * {@code /flutelink} command router. All player-facing text is loaded from
 * {@code messages.yml} via {@link Messages}.
 */
public final class FluteLinkCommand implements TabExecutor {

    private static final List<String> ADMIN_SUB =
            List.of("setup", "status", "sync", "queue", "reload");
    private static final List<String> PLAYER_SUB =
            List.of("link", "login");

    private final FluteMCLink plugin;

    public FluteLinkCommand(FluteMCLink plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {

        Messages msg = plugin.messages();

        if (args.length == 0) {
            sendUsage(sender, msg);
            return true;
        }
        String sub = args[0].toLowerCase();

        if (PLAYER_SUB.contains(sub)) {
            handlePlayerSub(sender, msg, sub, args);
            return true;
        }

        if (!sender.hasPermission("flutelink.admin")) {
            sender.sendMessage(msg.get("common.no-permission"));
            return true;
        }

        switch (sub) {
            case "setup"  -> handleSetup(sender, msg, args);
            case "status" -> handleStatus(sender, msg);
            case "sync"   -> handleSync(sender, msg);
            case "queue"  -> handleQueue(sender, msg);
            case "reload" -> handleReload(sender, msg);
            default       -> sendUsage(sender, msg);
        }
        return true;
    }

    // ---- player subcommands --------------------------------------------

    private void handlePlayerSub(CommandSender sender, Messages msg,
                                 String sub, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(msg.get("common.player-only"));
            return;
        }
        if (!sender.hasPermission("flutelink.link")) {
            sender.sendMessage(msg.get("common.no-permission"));
            return;
        }
        if ("link".equals(sub)) {
            handleLink(player, msg, args);
        } else if ("login".equals(sub)) {
            handleLoginLink(player, msg);
        }
    }

    private void handleLink(Player player, Messages msg, String[] args) {
        if (args.length < 2) {
            player.sendMessage(msg.get("link.usage"));
            return;
        }
        String code = args[1].trim();
        if (code.length() < 4) {
            player.sendMessage(msg.get("link.code-too-short"));
            return;
        }

        ApiClient api = plugin.apiClient();
        if (api == null) {
            player.sendMessage(msg.get("common.unavailable"));
            return;
        }

        LinkRequest req = new LinkRequest(
                player.getUniqueId().toString(), player.getName(), code);

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            LinkResponse resp;
            try {
                resp = api.link(req);
            } catch (RuntimeException e) {
                send(player, msg.get("link.failed",
                        Map.of("reason", e.getMessage() == null ? "unknown" : e.getMessage())));
                return;
            }
            if (resp != null && resp.isOk()) {
                String who = resp.websiteUser() != null ? resp.websiteUser() : "website";
                send(player, msg.get("link.ok", Map.of("website-user", who)));
                Bukkit.getScheduler().runTask(plugin, () ->
                        Bukkit.getPluginManager().callEvent(
                                new PlayerLinkedEvent(player, resp.websiteUser())));
            } else {
                String reason = resp != null && resp.message() != null
                        ? resp.message()
                        : "unknown error";
                send(player, msg.get("link.failed", Map.of("reason", reason)));
            }
        });
    }

    /**
     * Asks the CMS for a one-time sign-in URL for this player. The link is sent on
     * demand rather than pushed on every join, and Adventure renders the click event
     * in whatever format the player's client speaks.
     */
    private void handleLoginLink(Player player, Messages msg) {
        ApiClient api = plugin.apiClient();
        if (api == null) {
            player.sendMessage(msg.get("common.unavailable"));
            return;
        }

        String uuid = player.getUniqueId().toString();
        String name = player.getName();

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            LoginLinkResponse resp;
            try {
                resp = api.loginLink(uuid, name);
            } catch (RuntimeException e) {
                send(player, msg.get("login.failed",
                        Map.of("reason", e.getMessage() == null ? "unknown" : e.getMessage())));
                return;
            }
            if (resp != null && resp.ok()) {
                send(player, msg.get("login.ok", Map.of(
                        "url", resp.url(),
                        "minutes", Integer.toString(Math.max(1, resp.ttl() / 60)))));
            } else {
                String reason = resp != null && resp.message() != null ? resp.message() : "unknown error";
                send(player, msg.get("login.failed", Map.of("reason", reason)));
            }
        });
    }

    private void send(Player p, Component c) {
        Bukkit.getScheduler().runTask(plugin, () -> p.sendMessage(c));
    }

    // ---- admin subcommands ---------------------------------------------

    private void handleSetup(CommandSender sender, Messages msg, String[] args) {
        if (args.length < 4) {
            sender.sendMessage(msg.get("setup.usage"));
            return;
        }
        String url = args[1];
        int serverId;
        try {
            serverId = Integer.parseInt(args[2]);
        } catch (NumberFormatException e) {
            sender.sendMessage(msg.get("setup.bad-server-id"));
            return;
        }
        if (serverId <= 0) {
            sender.sendMessage(msg.get("setup.bad-server-id"));
            return;
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            sender.sendMessage(msg.get("setup.bad-url"));
            return;
        }
        String token = args[3];
        if (token.length() < 16) {
            sender.sendMessage(msg.get("setup.bad-token"));
            return;
        }

        PluginConfig.writeSetup(plugin, url, token, serverId);
        sender.sendMessage(msg.get("setup.writing"));

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            plugin.reload();
            ApiClient client = plugin.apiClient();
            boolean ok = client != null && client.ping();
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (ok) {
                    sender.sendMessage(plugin.messages().get("setup.ok",
                            Map.of("interval",
                                    Integer.toString(plugin.config().syncIntervalSeconds()))));
                } else {
                    sender.sendMessage(plugin.messages().get("setup.failed"));
                }
            });
        });
    }

    private void handleStatus(CommandSender sender, Messages msg) {
        PluginConfig cfg = plugin.config();
        SyncTask task = plugin.syncTask();
        CommandQueue queue = plugin.commandQueue();

        sender.sendMessage(msg.get("status.header"));
        sender.sendMessage(msg.get("status.configured",
                Map.of("value", str(cfg != null && cfg.isConfigured()))));

        if (cfg != null) {
            sender.sendMessage(msg.get("status.web-url",
                    Map.of("value", cfg.webUrl().isBlank() ? "<unset>" : cfg.webUrl())));
            sender.sendMessage(msg.get("status.server-id",
                    Map.of("value", Integer.toString(cfg.serverId()))));
            sender.sendMessage(msg.get("status.sync-interval",
                    Map.of("value", Integer.toString(cfg.syncIntervalSeconds()))));
            sender.sendMessage(msg.get("status.hmac",
                    Map.of("value", str(cfg.hmacEnabled()))));
            sender.sendMessage(msg.get("status.persistent-queue",
                    Map.of("value", str(cfg.persistentQueue()))));
            sender.sendMessage(msg.get("status.economy",
                    Map.of("value", str(plugin.economyBridge() != null
                            && plugin.economyBridge().isEnabled()))));
            sender.sendMessage(msg.get("status.luckperms",
                    Map.of("value", str(plugin.luckPermsBridge() != null
                            && plugin.luckPermsBridge().isEnabled()))));
            sender.sendMessage(msg.get("status.skinsrestorer",
                    Map.of("value", str(plugin.skinsRestorerBridge() != null
                            && plugin.skinsRestorerBridge().isEnabled()))));
            sender.sendMessage(msg.get("status.litebans",
                    Map.of("value", str(plugin.liteBansBridge() != null
                            && plugin.liteBansBridge().isEnabled()))));
            sender.sendMessage(msg.get("status.essentials",
                    Map.of("value", str(plugin.essentialsBridge() != null
                            && plugin.essentialsBridge().isEnabled()))));
        }
        if (task != null) {
            sender.sendMessage(msg.get("status.last-sync-ok",
                    Map.of("value", str(task.lastSyncOk()))));
            sender.sendMessage(msg.get("status.last-sync",
                    Map.of("value", humanAge(task.lastSyncMillis()))));
            sender.sendMessage(msg.get("status.maintenance",
                    Map.of("value", str(task.maintenance()))));
        }
        if (queue != null) {
            sender.sendMessage(msg.get("status.queue",
                    Map.of("value", Integer.toString(queue.size()))));
        }
    }

    private void handleSync(CommandSender sender, Messages msg) {
        SyncTask task = plugin.syncTask();
        if (task == null) {
            sender.sendMessage(msg.get("common.unavailable"));
            return;
        }
        sender.sendMessage(msg.get("sync.forcing"));
        task.syncNow().whenComplete((ok, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (err != null) {
                sender.sendMessage(msg.get("sync.failed",
                        Map.of("reason", err.getMessage() == null ? "unknown" : err.getMessage())));
            } else if (Boolean.FALSE.equals(ok)) {
                sender.sendMessage(msg.get("sync.in-flight"));
            } else {
                sender.sendMessage(msg.get("sync.ok"));
            }
        }));
    }

    private void handleQueue(CommandSender sender, Messages msg) {
        CommandQueue q = plugin.commandQueue();
        if (q == null) {
            sender.sendMessage(msg.get("common.unavailable"));
            return;
        }
        sender.sendMessage(msg.get("queue.size", Map.of("count", Integer.toString(q.size()))));
    }

    private void handleReload(CommandSender sender, Messages msg) {
        plugin.reload();
        sender.sendMessage(plugin.messages().get("reload.ok"));
    }

    private void sendUsage(CommandSender sender, Messages msg) {
        if (sender.hasPermission("flutelink.admin")) {
            sender.sendMessage(msg.get("help.admin"));
        }
        sender.sendMessage(msg.get("help.player"));
    }

    private static String str(boolean b) { return Boolean.toString(b); }

    private static String humanAge(long epochMillis) {
        if (epochMillis <= 0L) return "never";
        long ageSec = Duration.between(Instant.ofEpochMilli(epochMillis), Instant.now()).getSeconds();
        if (ageSec < 60) return ageSec + "s ago";
        if (ageSec < 3600) return (ageSec / 60) + "m ago";
        return (ageSec / 3600) + "h ago";
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            List<String> out = new ArrayList<>(PLAYER_SUB);
            if (sender.hasPermission("flutelink.admin")) out.addAll(ADMIN_SUB);
            String prefix = args[0].toLowerCase();
            return out.stream().filter(s -> s.startsWith(prefix)).collect(Collectors.toList());
        }
        return List.of();
    }
}
