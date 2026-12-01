package com.flutemc.link.menu;

import com.flutemc.link.api.ApiClient;
import com.flutemc.link.api.ApiException;
import com.flutemc.link.i18n.MessageBundle;
import com.flutemc.link.platform.GameServer;
import com.flutemc.link.platform.Text;
import com.flutemc.link.service.AuthGate;
import com.flutemc.link.task.SyncTask;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * Web-driven in-game menu (PROTOCOL.md §8): fetches the player's menu tree, caches it
 * until {@code menu_version} changes or {@code menu.refresh} arrives, and posts clicks
 * to {@code /link/menu/action}. The site does everything (charges, queues delivery) —
 * the plugin never charges or executes a menu action itself.
 */
public final class MenuService {

    private final GameServer server;
    private final ApiClient api;
    private final Supplier<MessageBundle> messages;
    private final AuthGate gate;
    private final Supplier<SyncTask> sync;
    private final BiFunction<UUID, IntConsumer, MenuSession.Screen> screens;
    private final Map<UUID, JsonObject> cache = new ConcurrentHashMap<>();
    private volatile boolean siteEnabled = true;
    private volatile String version = "";

    /** @param screens the platform's window for a player, reporting clicks on its top slots */
    public MenuService(GameServer server, ApiClient api, Supplier<MessageBundle> messages, AuthGate gate,
                       Supplier<SyncTask> sync, BiFunction<UUID, IntConsumer, MenuSession.Screen> screens) {
        this.server = server;
        this.api = api;
        this.messages = messages;
        this.gate = gate;
        this.sync = sync;
        this.screens = screens;
    }

    public boolean enabled() { return siteEnabled; }

    /** Called with every sync: {@code menu_enabled} + {@code menu_version}. */
    public void onSync(boolean enabled, String newVersion) {
        siteEnabled = enabled;
        if (!Objects.equals(version, newVersion)) {
            version = newVersion;
            cache.clear();
        }
    }

    /** Drops cached menus: one player, or everyone for null. */
    public void invalidate(UUID uuid) {
        if (uuid == null) cache.clear(); else cache.remove(uuid);
    }

    /** Opens the menu (optionally straight at page {@code pageId}, e.g. {@code core.settings}); the player's thread. */
    public void open(UUID player, String pageId) {
        if (!enabled()) {
            say(player, text(player, "menu.disabled"));
            return;
        }
        if (gate.isPending(player)) {
            say(player, text(player, gate.isUntrusted(player) ? "common.bedrock-unverified" : "common.login-first"));
            return;
        }
        withRoot(player, false, root -> {
            JsonObject page = pageId == null ? root : MenuLayout.find(root, pageId);
            new MenuSession(this, player, screens, root, page == null ? root : page).render();
        });
    }

    Text text(UUID player, String key) {
        return messages.get().text(server.language(player), key);
    }

    Function<String, String> label(UUID player) {
        String lang = server.language(player);
        MessageBundle msg = messages.get();
        return key -> msg.raw(lang, key);
    }

    void say(UUID player, Text text) {
        server.send(player, text);
    }

    /** Fetches (or reuses) the tree, then runs {@code then} on the player's thread. */
    private void withRoot(UUID uuid, boolean fresh, Consumer<JsonObject> then) {
        JsonObject cached = fresh ? null : cache.get(uuid);
        if (cached != null) {
            then.accept(cached);
            return;
        }
        String name = server.name(uuid);
        String locale = server.language(uuid);
        server.runAsync(() -> {
            JsonObject data;
            try {
                data = api.menu(uuid, name, locale);
            } catch (ApiException e) {
                onPlayer(uuid, () -> fail(uuid, null, e));
                return;
            }
            JsonElement root = data.get("root");
            boolean on = !data.has("enabled") || data.get("enabled").getAsBoolean();
            if (!on || root == null || !root.isJsonObject()) {
                siteEnabled = on && siteEnabled;
                onPlayer(uuid, () -> say(uuid, text(uuid, "menu.disabled")));
                return;
            }
            cache.put(uuid, root.getAsJsonObject());
            onPlayer(uuid, () -> then.accept(root.getAsJsonObject()));
        });
    }

    /** Posts a click; the session is re-rendered or replaced depending on the answer. */
    void post(MenuSession session, JsonObject item, Map<String, Object> extra) {
        String itemId = MenuLayout.str(item, "id");
        Map<String, Object> payload = new LinkedHashMap<>(extra);
        payload.put("request_id", UUID.randomUUID().toString());   // a repost within 10 min is answered, not re-run
        UUID uuid = session.player();
        session.busy(true);
        server.runAsync(() -> {
            JsonObject data;
            try {
                data = api.menuAction(uuid, itemId, payload);
            } catch (ApiException e) {
                onPlayer(uuid, () -> {
                    session.busy(false);
                    if ("unknown_menu_item".equals(e.code())) refresh(session);
                    fail(uuid, session, e);
                });
                return;
            }
            onPlayer(uuid, () -> {
                session.busy(false);
                handleResult(session, item, data);
            });
        });
    }

    private void handleResult(MenuSession session, JsonObject item, JsonObject data) {
        UUID uuid = session.player();
        String result = MenuLayout.str(data, "result");
        if (data.get("message") != null && !data.get("message").isJsonNull()) {
            say(uuid, Text.legacy(("error".equals(result) ? "&c" : "&a") + data.get("message").getAsString()));
        }
        if (data.get("notify") instanceof JsonObject n) {
            server.title(uuid, Text.legacy(MenuLayout.str(n, "title")), Text.legacy(MenuLayout.str(n, "text")), 10, 70, 20);
        }
        if ("confirm".equals(result) && data.get("confirm") instanceof JsonObject c) {
            session.showConfirm(item, MenuLayout.str(c, "text"));
            return;
        }
        if (data.get("open_url") instanceof JsonObject u && !MenuLayout.str(u, "url").isEmpty()) {
            session.close();
            say(uuid, messages.get().text(server.language(uuid), "menu.open-url", Map.of("url", MenuLayout.str(u, "url"))));
        }
        SyncTask task = sync.get();
        if ("ok".equals(result) && task != null) task.syncNow();   // deliveries the action queued arrive with the next sync
        boolean refresh = data.has("refresh") && data.get("refresh").getAsBoolean();
        if (refresh && session.isViewing()) refresh(session);
        else if (session.isViewing()) session.render();
    }

    private void refresh(MenuSession session) {
        invalidate(session.player());
        withRoot(session.player(), true, session::reload);
    }

    private void fail(UUID uuid, MenuSession session, ApiException e) {
        switch (e.code()) {
            case "feature_disabled" -> {
                siteEnabled = false;
                if (session != null) session.close();
                say(uuid, text(uuid, "menu.disabled"));
            }
            case "not_linked" -> say(uuid, text(uuid, "common.not-linked"));
            case "identity_unverified" -> say(uuid, text(uuid, "common.offline-mode"));
            default -> say(uuid, messages.get().text(server.language(uuid), "menu.error", Map.of("reason", e.getMessage())));
        }
    }

    /** On the player's thread; dropped when they left meanwhile. */
    private void onPlayer(UUID uuid, Runnable r) {
        server.runFor(uuid, r, () -> { });
    }
}
