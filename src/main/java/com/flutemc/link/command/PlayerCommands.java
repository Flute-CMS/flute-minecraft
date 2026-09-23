package com.flutemc.link.command;

import com.flutemc.link.FluteMCLink;
import com.flutemc.link.api.ApiClient;
import com.flutemc.link.api.ApiException;
import com.flutemc.link.event.PlayerLinkedEvent;
import com.flutemc.link.i18n.Messages;
import com.google.gson.JsonObject;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Player commands: {@code /link <code>}, {@code /login}, {@code /balance}, {@code /menu [settings]}.
 * Registered as {@code flink}/{@code flogin}/{@code fbalance}/{@code fmenu} with the short names
 * as aliases, so a plugin that owns {@code /balance} or {@code /login} keeps it. Also reachable as
 * {@code /flutelink <sub>}. All site calls run off the main thread.
 */
public final class PlayerCommands implements TabExecutor {

    public static final List<String> SUBS = List.of("link", "login", "balance", "menu");

    private final FluteMCLink plugin;

    public PlayerCommands(FluteMCLink plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        run(sender, command.getName().substring(1), args);   // flink → link, fmenu → menu
        return true;
    }

    /** @param sub one of {@link #SUBS} */
    void run(CommandSender sender, String sub, String[] args) {
        Messages msg = plugin.messages();
        if (!(sender instanceof Player player)) {
            sender.sendMessage(msg.get("common.player-only"));
            return;
        }
        if (!player.hasPermission("flutelink.link")) {
            player.sendMessage(msg.get("common.no-permission"));
            return;
        }
        ApiClient api = plugin.apiClient();
        if (api == null) {
            player.sendMessage(msg.get("common.unavailable"));
            return;
        }
        UUID uuid = player.getUniqueId();
        if (plugin.authGate().isPending(uuid)) {
            player.sendMessage(msg.get("common.login-first"));
            return;
        }
        switch (sub) {
            case "link" -> {
                String code = args.length > 0 ? args[0].trim() : "";
                if (!code.matches("[A-Za-z0-9]{4,16}")) {
                    player.sendMessage(msg.get("link.usage"));
                    return;
                }
                String name = player.getName();
                call(player, () -> api.link(uuid, name, code), data -> {
                    String who = data.has("name") ? data.get("name").getAsString() : name;
                    Bukkit.getPluginManager().callEvent(new PlayerLinkedEvent(player, who));
                    if (plugin.menuService() != null) plugin.menuService().invalidate(uuid);
                    return msg.get("link.ok", Map.of("website-user", who));
                });
            }
            case "login" -> call(player, () -> api.loginUrl(uuid), data -> msg.get("login.ok", Map.of(
                    "url", data.get("url").getAsString(),
                    "minutes", Long.toString(minutesUntil(data)))));
            case "balance" -> call(player, () -> api.player(uuid), data -> {
                if (!data.has("linked") || !data.get("linked").getAsBoolean()) return msg.get("common.not-linked");
                String balance = data.has("balance") && !data.get("balance").isJsonNull()
                        ? new BigDecimal(data.get("balance").getAsString()).stripTrailingZeros().toPlainString() : "0";
                String currency = data.has("currency") && !data.get("currency").isJsonNull()
                        ? data.get("currency").getAsString() : "";
                return msg.get("balance.ok", Map.of("balance", balance, "currency", currency));
            });
            case "menu" -> {
                if (plugin.menuService() == null) {
                    player.sendMessage(msg.get("menu.disabled"));
                    return;
                }
                String page = args.length > 0 && args[0].equalsIgnoreCase("settings") ? "core.settings" : null;
                plugin.menuService().open(player, page);
            }
            default -> player.sendMessage(msg.get("help.player"));
        }
    }

    private interface Call { JsonObject get(); }

    /** Site call off-thread; the reply (or the mapped error) is sent on the main thread. */
    private void call(Player player, Call request, Function<JsonObject, Component> onOk) {
        Messages msg = plugin.messages();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                JsonObject data = request.get();
                Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(onOk.apply(data)));
            } catch (ApiException e) {
                Component reply = switch (e.code()) {
                    case "not_linked" -> msg.get("common.not-linked");
                    case "identity_unverified" -> msg.get("common.offline-mode");
                    case "link_code_invalid" -> msg.get("link.invalid-code");
                    case "already_linked" -> msg.get("link.already-linked");
                    case "too_many_requests" -> msg.get("common.rate-limited");
                    default -> msg.get("common.site-error", Map.of("reason", e.getMessage()));
                };
                Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(reply));
            }
        });
    }

    private static long minutesUntil(JsonObject data) {
        try {
            Instant exp = OffsetDateTime.parse(data.get("expires_at").getAsString()).toInstant();
            return Math.max(1, Duration.between(Instant.now(), exp).toMinutes());
        } catch (RuntimeException e) {
            return 10;
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        if (command.getName().endsWith("menu") && args.length == 1 && "settings".startsWith(args[0].toLowerCase())) {
            return List.of("settings");
        }
        return List.of();
    }
}
