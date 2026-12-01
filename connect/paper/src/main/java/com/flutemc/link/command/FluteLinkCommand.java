package com.flutemc.link.command;

import com.flutemc.link.FluteMCLink;
import com.flutemc.link.config.PaperConfig;
import com.flutemc.link.i18n.Messages;
import org.bukkit.entity.Player;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.RemoteConsoleCommandSender;
import org.bukkit.command.TabExecutor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code /flutelink} router: admin subcommands (setup, status, sync, queue, reload) and
 * the player ones ({@link PlayerCommands#SUBS}) for servers where the short aliases are taken.
 */
public final class FluteLinkCommand implements TabExecutor {

    private final FluteMCLink plugin;
    private final PaperPlayerCommands playerCommands;

    public FluteLinkCommand(FluteMCLink plugin, PaperPlayerCommands playerCommands) {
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
        if (!AdminCommands.SUBS.contains(sub)) {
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
            case "queue"  -> sender.sendMessage(Messages.render(AdminCommands.queue(msg.bundle(), plugin.commandQueue())));
            case "reload" -> {
                plugin.reload();
                sender.sendMessage(plugin.messages().get("reload.ok"));
            }
            default -> { }
        }
        return true;
    }

    private void setup(CommandSender sender, Messages msg, String[] args) {
        // a whitelist: command blocks and "execute as" proxies are neither
        if (!(sender instanceof ConsoleCommandSender || sender instanceof RemoteConsoleCommandSender)) {
            sender.sendMessage(msg.get("setup.console-only"));
            return;
        }
        if (args.length < 3) {
            sender.sendMessage(msg.get("setup.usage"));
            return;
        }
        String problem = AdminCommands.setupProblem(args[1], args[2], plugin.config() != null && plugin.config().allowInsecureHttp());
        if (problem != null) {
            sender.sendMessage(msg.get(problem));
            return;
        }
        PaperConfig.writeSetup(plugin, args[1], args[2].trim());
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
        AdminCommands.verify(plugin.messages().bundle(), plugin.syncTask(), text -> {
            Runnable answer = () -> sender.sendMessage(Messages.render(text));
            if (sender instanceof Player p) plugin.scheduler().player(p, answer, () -> { });
            else plugin.scheduler().global(answer);
        });
    }

    private void status(CommandSender sender, Messages msg) {
        var proxy = plugin.proxy();
        String forwarding = proxy == null ? null
                : proxy.forwarding() + (proxy.spoofable() ? " (no BungeeGuard: firewall the backend port)" : "");
        var state = new AdminCommands.State(plugin.config(), plugin.syncTask(), plugin.commandQueue(),
                plugin.menuService() != null && plugin.menuService().enabled(), forwarding, plugin.bedrock(),
                plugin.actionExecutor());
        for (var line : AdminCommands.status(msg.bundle(), state)) sender.sendMessage(Messages.render(line));
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                @NotNull String alias, @NotNull String[] args) {
        if (args.length != 1) return List.of();
        List<String> out = new ArrayList<>(PlayerCommands.SUBS);
        if (sender.hasPermission("flutelink.admin")) out.addAll(AdminCommands.SUBS);
        String prefix = args[0].toLowerCase();
        return out.stream().filter(s -> s.startsWith(prefix)).toList();
    }
}
