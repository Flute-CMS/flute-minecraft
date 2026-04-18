package com.flutemc.link.task;

import com.flutemc.link.api.ApiClient;
import com.flutemc.link.api.ApiException;
import com.flutemc.link.api.dto.ReportRequest;
import com.flutemc.link.config.PluginConfig;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.queue.PendingCommand;
import com.flutemc.link.util.PlaceholderResolver;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Drains up to {@code commandsPerTick} commands per tick, dispatches them
 * against the console sender, then reports the batch back to the CMS
 * asynchronously.
 *
 * Runs on the main thread because {@link org.bukkit.Server#dispatchCommand}
 * is not async-safe.
 */
public final class CommandExecutorTask extends BukkitRunnable {

    private static final int MAX_ATTEMPTS = 3;

    private final Plugin plugin;
    private final ApiClient api;
    private final CommandQueue queue;
    private final PluginConfig config;
    private final PlaceholderResolver placeholders;

    public CommandExecutorTask(Plugin plugin, ApiClient api, CommandQueue queue,
                               PluginConfig config, PlaceholderResolver placeholders) {
        this.plugin = plugin;
        this.api = api;
        this.queue = queue;
        this.config = config;
        this.placeholders = placeholders;
    }

    @Override
    public void run() {
        List<PendingCommand> batch = queue.pollBatch(config.commandsPerTick());
        if (batch.isEmpty()) return;

        ConsoleCommandSender console = Bukkit.getConsoleSender();
        List<ReportRequest.Item> results = new ArrayList<>(batch.size());

        for (PendingCommand cmd : batch) {
            try {
                if (cmd.requireOnline() && !isOnline(cmd)) {
                    cmd.incrementAttempts();
                    if (cmd.attempts() >= MAX_ATTEMPTS) {
                        results.add(ReportRequest.Item.failed(cmd.id(), "player_offline"));
                    } else {
                        queue.requeue(cmd);
                    }
                    continue;
                }

                String resolved = placeholders.apply(cmd);
                if (config.debug()) {
                    plugin.getLogger().info("[FluteMCLink] dispatch -> " + resolved);
                }
                boolean ok = Bukkit.dispatchCommand(console, resolved);
                results.add(ok
                        ? ReportRequest.Item.executed(cmd.id())
                        : ReportRequest.Item.failed(cmd.id(), "dispatch_returned_false"));
            } catch (Throwable t) {
                plugin.getLogger().log(Level.WARNING,
                        "[FluteMCLink] command failed id=" + cmd.id() + " cmd=" + cmd.command(), t);
                results.add(ReportRequest.Item.failed(cmd.id(), t.getClass().getSimpleName()));
            }
        }

        if (!results.isEmpty()) {
            // Locally-queued commands use negative ids (FluteLinkAPI). They
            // are not known to the CMS, so skip the executed-report for them.
            List<ReportRequest.Item> reportable = results.stream()
                    .filter(i -> i.id() > 0)
                    .toList();
            if (!reportable.isEmpty()) {
                Bukkit.getScheduler().runTaskAsynchronously(plugin,
                        () -> report(reportable));
            }
        }
    }

    private boolean isOnline(PendingCommand cmd) {
        if (cmd.playerUuid() != null && !cmd.playerUuid().isEmpty()) {
            try {
                Player p = Bukkit.getPlayer(UUID.fromString(cmd.playerUuid()));
                if (p != null && p.isOnline()) return true;
            } catch (IllegalArgumentException ignored) {
                // fall through
            }
        }
        if (cmd.playerName() != null && !cmd.playerName().isEmpty()) {
            Player p = Bukkit.getPlayerExact(cmd.playerName());
            return p != null && p.isOnline();
        }
        return false;
    }

    private void report(List<ReportRequest.Item> items) {
        try {
            api.reportExecuted(new ReportRequest(items));
        } catch (ApiException e) {
            plugin.getLogger().log(Level.WARNING,
                    "[FluteMCLink] report failed: " + e.getMessage());
        }
    }
}
