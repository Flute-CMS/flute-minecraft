package com.flutemc.link.command;

import com.flutemc.link.FluteMCLink;
import com.flutemc.link.api.ApiClient;
import com.flutemc.link.event.PlayerLinkedEvent;
import com.flutemc.link.menu.ReportMenu;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Registered as {@code flink}/{@code flogin}/{@code fbalance}/{@code fmenu}/{@code freport} with the short names as aliases, so
 * a plugin that owns {@code /balance} or {@code /login} keeps it. Also reachable as {@code /flutelink <sub>}.
 */
public final class PaperPlayerCommands implements TabExecutor {

    private final FluteMCLink plugin;
    private final PlayerCommands commands;

    public PaperPlayerCommands(FluteMCLink plugin) {
        this.plugin = plugin;
        this.commands = new PlayerCommands(plugin.server(), () -> plugin.messages().bundle(), plugin.authGate(),
                new PlayerCommands.Hooks() {
                    @Override public ApiClient api() { return plugin.apiClient(); }

                    @Override
                    public boolean openMenu(UUID uuid, String page) {
                        if (plugin.menuService() == null) return false;
                        plugin.menuService().open(uuid, page);
                        return true;
                    }

                    @Override
                    public boolean report(UUID uuid, String name, String[] args) {
                        ReportMenu reports = plugin.reportMenu();
                        if (reports == null) return false;
                        reports.open(uuid, name, args);
                        return true;
                    }

                    @Override
                    public void linked(UUID uuid, String websiteUser) {
                        Player p = Bukkit.getPlayer(uuid);
                        if (p != null) Bukkit.getPluginManager().callEvent(new PlayerLinkedEvent(p, websiteUser));
                        if (plugin.menuService() != null) plugin.menuService().invalidate(uuid);
                    }
                });
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        run(sender, command.getName().substring(1), args);   // flink → link, fmenu → menu
        return true;
    }

    void run(CommandSender sender, String sub, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.messages().get("common.player-only"));
            return;
        }
        if (!player.hasPermission("flutelink.link")) {
            player.sendMessage(plugin.messages().get(player, "common.no-permission"));
            return;
        }
        commands.run(player.getUniqueId(), player.getName(), sub, args);
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        if (command.getName().endsWith("menu") && args.length == 1 && "settings".startsWith(args[0].toLowerCase())) {
            return List.of("settings");
        }
        if (command.getName().endsWith("report") && args.length == 1 && sender instanceof Player self) {
            String typed = args[0].toLowerCase(Locale.ROOT);
            return Bukkit.getOnlinePlayers().stream().filter(p -> p != self && self.canSee(p) && !p.hasMetadata("NPC"))
                    .map(Player::getName).filter(n -> n.toLowerCase(Locale.ROOT).startsWith(typed)).sorted().toList();
        }
        return List.of();
    }
}
