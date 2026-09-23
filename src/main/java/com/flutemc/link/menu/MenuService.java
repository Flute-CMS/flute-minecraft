package com.flutemc.link.menu;

import com.flutemc.link.FluteMCLink;
import com.flutemc.link.api.ApiClient;
import com.flutemc.link.api.ApiException;
import com.flutemc.link.i18n.Messages;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Web-driven in-game menu (PROTOCOL.md §8): fetches the player's menu tree, caches it
 * until {@code menu_version} changes or {@code menu.refresh} arrives, and posts clicks
 * to {@code /link/menu/action}. The site does everything (charges, queues delivery) —
 * the plugin never charges or executes a menu action itself.
 */
public final class MenuService {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.builder().character('&').hexColors().build();

    private final FluteMCLink plugin;
    private final ApiClient api;
    private final boolean localEnabled;
    private final Map<UUID, JsonObject> cache = new ConcurrentHashMap<>();
    private volatile boolean siteEnabled = true;
    private volatile String version = "";

    public MenuService(FluteMCLink plugin, ApiClient api, boolean localEnabled) {
        this.plugin = plugin;
        this.api = api;
        this.localEnabled = localEnabled;
    }

    public boolean enabled() { return localEnabled && siteEnabled; }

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

    /** Opens the menu (optionally straight at page {@code pageId}, e.g. {@code core.settings}). */
    public void open(Player player, String pageId) {
        Messages msg = plugin.messages();
        if (!enabled()) {
            player.sendMessage(msg.get("menu.disabled"));
            return;
        }
        if (plugin.authGate().isPending(player.getUniqueId())) {
            player.sendMessage(msg.get("common.login-first"));
            return;
        }
        withRoot(player, false, root -> {
            JsonObject page = pageId == null ? root : MenuLayout.find(root, pageId);
            MenuGui.open(this, player, root, page == null ? root : page);
        });
    }

    /** Fetches (or reuses) the tree, then runs {@code then} on the main thread. */
    void withRoot(Player player, boolean fresh, Consumer<JsonObject> then) {
        UUID uuid = player.getUniqueId();
        JsonObject cached = fresh ? null : cache.get(uuid);
        if (cached != null) {
            then.accept(cached);
            return;
        }
        String name = player.getName();
        String locale = player.locale().getLanguage();
        async(() -> {
            JsonObject data;
            try {
                data = api.menu(uuid, name, locale);
            } catch (ApiException e) {
                sync(() -> fail(player, e));
                return;
            }
            JsonElement root = data.get("root");
            boolean on = !data.has("enabled") || data.get("enabled").getAsBoolean();
            if (!on || root == null || !root.isJsonObject()) {
                siteEnabled = on && siteEnabled;
                sync(() -> player.sendMessage(plugin.messages().get("menu.disabled")));
                return;
            }
            cache.put(uuid, root.getAsJsonObject());
            sync(() -> {
                if (player.isOnline()) then.accept(root.getAsJsonObject());
            });
        });
    }

    /** Posts a click. {@code gui} is re-rendered or replaced depending on the answer. */
    void post(Player player, MenuGui gui, JsonObject item, Map<String, Object> extra) {
        String itemId = MenuLayout.str(item, "id");
        Map<String, Object> payload = new LinkedHashMap<>(extra);
        payload.put("request_id", UUID.randomUUID().toString());   // a repost within 10 min is answered, not re-run
        UUID uuid = player.getUniqueId();
        gui.busy(true);
        async(() -> {
            JsonObject data;
            try {
                data = api.menuAction(uuid, itemId, payload);
            } catch (ApiException e) {
                sync(() -> {
                    gui.busy(false);
                    if ("unknown_menu_item".equals(e.code())) {
                        refresh(player, gui);
                    }
                    fail(player, e);
                });
                return;
            }
            sync(() -> {
                gui.busy(false);
                handleResult(player, gui, item, data);
            });
        });
    }

    private void handleResult(Player player, MenuGui gui, JsonObject item, JsonObject data) {
        String result = MenuLayout.str(data, "result");
        if (data.get("message") != null && !data.get("message").isJsonNull()) {
            player.sendMessage(text(("error".equals(result) ? "&c" : "&a") + data.get("message").getAsString()));
        }
        if (data.get("notify") instanceof JsonObject n) {
            player.showTitle(Title.title(text(MenuLayout.str(n, "title")), text(MenuLayout.str(n, "text"))));
        }
        if ("confirm".equals(result) && data.get("confirm") instanceof JsonObject c) {
            gui.showConfirm(item, MenuLayout.str(c, "text"));
            return;
        }
        if (data.get("open_url") instanceof JsonObject u && !MenuLayout.str(u, "url").isEmpty()) {
            player.closeInventory();
            player.sendMessage(plugin.messages().get("menu.open-url", Map.of("url", MenuLayout.str(u, "url"))));
        }
        if ("ok".equals(result) && plugin.syncTask() != null) {
            plugin.syncTask().syncNow();   // deliveries the action queued arrive with the next sync
        }
        boolean refresh = data.has("refresh") && data.get("refresh").getAsBoolean();
        if (refresh && gui.isViewing()) refresh(player, gui);
        else if (gui.isViewing()) gui.render();
    }

    private void refresh(Player player, MenuGui gui) {
        invalidate(player.getUniqueId());
        withRoot(player, true, gui::reload);
    }

    private void fail(Player player, ApiException e) {
        Messages msg = plugin.messages();
        switch (e.code()) {
            case "feature_disabled" -> {
                siteEnabled = false;
                player.closeInventory();
                player.sendMessage(msg.get("menu.disabled"));
            }
            case "not_linked" -> player.sendMessage(msg.get("common.not-linked"));
            case "identity_unverified" -> player.sendMessage(msg.get("common.offline-mode"));
            default -> player.sendMessage(msg.get("menu.error", Map.of("reason", e.getMessage())));
        }
    }

    static Component text(String s) {
        return s == null || s.isEmpty() ? Component.empty() : LEGACY.deserialize(s);
    }

    private void async(Runnable r) { Bukkit.getScheduler().runTaskAsynchronously(plugin, r); }
    private void sync(Runnable r)  { Bukkit.getScheduler().runTask(plugin, r); }

    Messages messages() { return plugin.messages(); }
}
