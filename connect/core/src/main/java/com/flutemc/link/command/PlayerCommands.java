package com.flutemc.link.command;

import com.flutemc.link.api.ApiClient;
import com.flutemc.link.api.ApiException;
import com.flutemc.link.i18n.MessageBundle;
import com.flutemc.link.platform.GameServer;
import com.flutemc.link.platform.Text;
import com.flutemc.link.service.AuthGate;
import com.google.gson.JsonObject;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * {@code /link <code>}, {@code /login}, {@code /balance}, {@code /menu [settings]}, {@code /report [name]} once the platform has checked
 * that a player with the {@code flutelink.link} permission typed it. Site calls run off the main thread; the
 * answer is sent on the player's thread.
 */
public final class PlayerCommands {

    public static final List<String> SUBS = List.of("link", "login", "balance", "menu", "report");

    /** What the platform does around the site calls. */
    public interface Hooks {
        /** Null when the plugin is not configured. */
        ApiClient api();

        /** False when the menu is switched off in the config. */
        boolean openMenu(UUID player, String page);

        /** False when reports are switched off in the config. */
        boolean report(UUID player, String name, String[] args);

        /** The account is linked: fire the platform's event, drop the cached menu. */
        void linked(UUID player, String websiteUser);
    }

    private final GameServer server;
    private final Supplier<MessageBundle> messages;
    private final AuthGate gate;
    private final Hooks hooks;

    public PlayerCommands(GameServer server, Supplier<MessageBundle> messages, AuthGate gate, Hooks hooks) {
        this.server = server;
        this.messages = messages;
        this.gate = gate;
        this.hooks = hooks;
    }

    /** @param sub one of {@link #SUBS}; anything else answers with the player help */
    public void run(UUID uuid, String name, String sub, String[] args) {
        String lang = server.language(uuid);
        MessageBundle msg = messages.get();
        ApiClient api = hooks.api();
        if (api == null) {
            server.send(uuid, msg.text(lang, "common.unavailable"));
            return;
        }
        if (gate.isPending(uuid)) {
            server.send(uuid, msg.text(lang, gate.isUntrusted(uuid) ? "common.bedrock-unverified" : "common.login-first"));
            return;
        }
        switch (sub) {
            case "link" -> {
                String code = args.length > 0 ? args[0].trim() : "";
                if (!code.matches("[A-Za-z0-9]{4,16}")) {
                    server.send(uuid, msg.text(lang, "link.usage"));
                    return;
                }
                call(uuid, lang, () -> api.link(uuid, name, code), data -> {
                    if (!linked(data)) {
                        return data.has("message") && !data.get("message").isJsonNull()
                                ? msg.text(lang, "link.pending", Map.of("message", data.get("message").getAsString()))
                                : msg.text(lang, "link.confirm");
                    }
                    String who = data.has("name") ? data.get("name").getAsString() : name;
                    server.runGlobal(() -> hooks.linked(uuid, who));
                    return msg.text(lang, "link.ok", Map.of("website-user", who));
                });
            }
            case "login" -> call(uuid, lang, () -> api.loginUrl(uuid), data -> msg.text(lang, "login.ok", Map.of(
                    "url", data.get("url").getAsString(),
                    "minutes", Long.toString(minutesUntil(data)))));
            case "balance" -> call(uuid, lang, () -> api.player(uuid), data -> {
                if (!data.has("linked") || !data.get("linked").getAsBoolean()) return msg.text(lang, "common.not-linked");
                String balance = data.has("balance") && !data.get("balance").isJsonNull()
                        ? new BigDecimal(data.get("balance").getAsString()).stripTrailingZeros().toPlainString() : "0";
                String currency = data.has("currency") && !data.get("currency").isJsonNull()
                        ? data.get("currency").getAsString() : "";
                return msg.text(lang, "balance.ok", Map.of("balance", balance, "currency", currency));
            });
            case "menu" -> {
                String page = args.length > 0 && args[0].equalsIgnoreCase("settings") ? "core.settings" : null;
                if (!hooks.openMenu(uuid, page)) server.send(uuid, msg.text(lang, "menu.disabled"));
            }
            case "report" -> {
                if (!hooks.report(uuid, name, args)) server.send(uuid, msg.text(lang, "report.disabled"));
            }
            default -> server.send(uuid, msg.text(lang, "help.player"));
        }
    }

    /** A claimed code is not a link: the account owner still has to confirm it on the site. */
    static boolean linked(JsonObject data) {
        return flag(data, "linked") && !flag(data, "pending");
    }

    private static boolean flag(JsonObject data, String key) {
        return data.get(key) instanceof com.google.gson.JsonPrimitive p && p.isBoolean() && p.getAsBoolean();
    }

    private interface Call { JsonObject get(); }

    private void call(UUID uuid, String lang, Call request, Function<JsonObject, Text> onOk) {
        server.runAsync(() -> {
            Text reply;
            try {
                reply = onOk.apply(request.get());
            } catch (ApiException e) {
                reply = error(lang, e);
            }
            Text r = reply;
            server.runFor(uuid, () -> server.send(uuid, r), () -> { });
        });
    }

    private Text error(String lang, ApiException e) {
        MessageBundle msg = messages.get();
        return switch (e.code()) {
            case "not_linked" -> msg.text(lang, "common.not-linked");
            case "identity_unverified" -> msg.text(lang, "common.offline-mode");
            case "link_code_invalid" -> msg.text(lang, "link.invalid-code");
            case "already_linked" -> msg.text(lang, "link.already-linked");
            case "too_many_requests" -> msg.text(lang, "common.rate-limited");
            default -> msg.text(lang, "common.site-error", Map.of("reason", e.getMessage()));
        };
    }

    private static long minutesUntil(JsonObject data) {
        try {
            Instant exp = OffsetDateTime.parse(data.get("expires_at").getAsString()).toInstant();
            return Math.max(1, Duration.between(Instant.now(), exp).toMinutes());
        } catch (RuntimeException e) {
            return 10;
        }
    }
}
