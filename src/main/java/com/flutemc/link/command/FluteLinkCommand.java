package com.flutemc.link.command;

import com.flutemc.link.FluteMCLink;
import com.flutemc.link.config.PluginConfig;
import com.flutemc.link.i18n.Messages;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.task.SyncTask;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * {@code /flutelink} router: admin subcommands (setup, status, sync, queue, reload) and
 * the player ones ({@link PlayerCommands#SUBS}) for servers where the short aliases are taken.
 */
public final class FluteLinkCommand implements TabExecutor {

    private static final List<String> ADMIN_SUB = List.of("setup", "status", "sync", "queue", "reload");

    private final FluteMCLink plugin;
    private final PlayerCommands playerCommands;

    public FluteLinkCommand(FluteMCLink plugin, PlayerCommands playerCommands) {
        this.plugin = plugin;
        this.playerCommands = playerCommands;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        Messages msg = plugin.messages();
        String sub = args.length == 0 ? "" : args[0].toLowerCase();

        if (PlayerCommands.SUBS.contains(sub)) {
            String[] rest = new String[args.length - 1];
            System.arraycopy(args, 1, rest, 0, rest.length);
            playerCommands.run(sender, sub, rest);
            return true;
        }
        if (!ADMIN_SUB.contains(sub)) {
            if (sender.hasPermission("flutelink.admin")) sender.sendMessage(msg.get("help.admin"));
            sender.sendMessage(msg.get("help.player"));
            return true;
        }
        if (!sender.hasPermission("flutelink.admin")) {
            sender.sendMessage(msg.get("common.no-permission"));
            return true;
        }
        switch (sub) {
            case "setup"  -> setup(sender, msg, args);
            case "status" -> status(sender, msg);
            case "sync"   -> sync(sender, msg);
            case "queue"  -> {
                CommandQueue q = plugin.commandQueue();
                sender.sendMessage(q == null ? msg.get("common.unavailable") : msg.get("queue.size", Map.of(
                        "count", Integer.toString(q.size()),
                        "waiting", Integer.toString(q.waitingForJoin()),
                        "acks", Integer.toString(q.pendingAcks(Integer.MAX_VALUE).size()))));
            }
            case "reload" -> {
                plugin.reload();
                sender.sendMessage(plugin.messages().get("reload.ok"));
            }
            default -> { }
        }
        return true;
    }

    private void setup(CommandSender sender, Messages msg, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(msg.get("setup.usage"));
            return;
        }
        String url = PluginConfig.normalizeUrl(args[1]);
        String token = args[2].trim();
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            sender.sendMessage(msg.get("setup.bad-url"));
            return;
        }
        if (!token.matches("flute_srv_[0-9a-f]{48}")) {
            sender.sendMessage(msg.get("setup.bad-token"));
            return;
        }
        PluginConfig.writeSetup(plugin, url, token);
        plugin.reload();
        sender.sendMessage(msg.get("setup.writing"));
        verify(sender);
    }

    private void sync(CommandSender sender, Messages msg) {
        if (plugin.syncTask() == null) {
            sender.sendMessage(msg.get("common.unavailable"));
            return;
        }
        sender.sendMessage(msg.get("sync.forcing"));
        verify(sender);
    }

    private void verify(CommandSender sender) {
        SyncTask task = plugin.syncTask();
        if (task == null) {
            sender.sendMessage(plugin.messages().get("setup.failed", Map.of("reason", "not configured")));
            return;
        }
        task.syncNow().whenComplete((ran, err) -> Bukkit.getScheduler().runTask(plugin, () -> {
            Messages m = plugin.messages();
            if (Boolean.FALSE.equals(ran)) sender.sendMessage(m.get("sync.in-flight"));
            else if (task.lastSyncOk()) sender.sendMessage(m.get("sync.ok", Map.of("server", Integer.toString(task.serverId()))));
            else sender.sendMessage(m.get("setup.failed", Map.of("reason", task.lastError())));
        }));
    }

    private void status(CommandSender sender, Messages msg) {
        PluginConfig cfg = plugin.config();
        SyncTask task = plugin.syncTask();
        CommandQueue queue = plugin.commandQueue();
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"configured", str(cfg != null && cfg.isConfigured())});
        if (cfg != null) {
            rows.add(new String[]{"web-url", cfg.webUrl().isBlank() ? "<unset>" : cfg.webUrl()});
            rows.add(new String[]{"sign-requests", str(cfg.signRequests())});
        }
        if (task != null) {
            rows.add(new String[]{"server-id", Integer.toString(task.serverId())});
            rows.add(new String[]{"last-sync", humanAge(task.lastSyncMillis()) + (task.lastSyncOk() ? "" : " (" + task.lastError() + ")")});
            rows.add(new String[]{"maintenance", str(task.maintenance())});
        }
        rows.add(new String[]{"menu", str(plugin.menuService() != null && plugin.menuService().enabled())});
        if (queue != null) {
            rows.add(new String[]{"queue", queue.size() + " (" + queue.waitingForJoin() + " waiting for join), "
                    + queue.pendingAcks(Integer.MAX_VALUE).size() + " unsent ack(s)"});
        }
        if (plugin.actionExecutor() != null) {
            rows.add(new String[]{"actions", String.join(", ", plugin.actionExecutor().supportedActions())});
        }
        sender.sendMessage(msg.get("status.header"));
        for (String[] r : rows) sender.sendMessage(msg.get("status.row", Map.of("key", r[0], "value", r[1])));
    }

    private static String str(boolean b) { return Boolean.toString(b); }

    private static String humanAge(long epochMillis) {
        if (epochMillis <= 0L) return "never";
        long s = Duration.between(Instant.ofEpochMilli(epochMillis), Instant.now()).getSeconds();
        return s < 60 ? s + "s ago" : s < 3600 ? (s / 60) + "m ago" : (s / 3600) + "h ago";
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                @NotNull String alias, @NotNull String[] args) {
        if (args.length != 1) return List.of();
        List<String> out = new ArrayList<>(PlayerCommands.SUBS);
        if (sender.hasPermission("flutelink.admin")) out.addAll(ADMIN_SUB);
        String prefix = args[0].toLowerCase();
        return out.stream().filter(s -> s.startsWith(prefix)).toList();
    }
}
