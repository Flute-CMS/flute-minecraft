package com.flutemc.link.api;

import com.flutemc.link.spi.DataContributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Public entry point for third-party plugins, registered in Bukkit's ServicesManager:
 *
 * <pre>{@code
 *   FluteLinkAPI api = Bukkit.getServicesManager().load(FluteLinkAPI.class);
 *   if (api != null && api.isConnected()) {
 *       api.sendEvent("myplugin.quest_done", player.getUniqueId(), player.getName(), Map.of("quest", 7));
 *   }
 * }</pre>
 */
public interface FluteLinkAPI {

    /** Result of {@link #chargeBalance}: the amount taken and the site balance left. */
    record ChargeResult(double charged, double balance, String currency) {}

    /** @return true when the last sync with the site succeeded. */
    boolean isConnected();

    /** @return the site's id for this server (from the last sync), 0 before the first one. */
    int serverId();

    /**
     * Queues a console command locally, executed like a site command but never reported
     * to the site. {@code requireOnline} holds it until the player (by UUID) is online.
     */
    void queueCommand(String command, UUID playerUuid, String playerName, boolean requireOnline);

    /**
     * Pushes an event to the site ({@code /link/events}); site modules receive it as
     * {@code flute.gamelink.event}. Batched, fire-and-forget. Namespace custom types
     * ({@code myplugin.event}).
     */
    void sendEvent(String type, UUID playerUuid, String playerName, Map<String, Object> data);

    /**
     * Charges the player's site balance ({@code /link/balance/charge}; the server needs
     * "Allow balance charge" in the admin). Reuse {@code idempotencyKey} when retrying the
     * same purchase — the site then answers the first result instead of charging twice.
     * Completes exceptionally with {@link ApiException} ({@code insufficient_funds},
     * {@code not_linked}, {@code charge_disabled}, …).
     */
    CompletableFuture<ChargeResult> chargeBalance(UUID playerUuid, double amount, String reason,
                                                  String reference, String idempotencyKey);

    /** Adds per-player data to every sync under {@code players[].extra.<namespace>}. */
    void registerDataContributor(DataContributor contributor);

    void unregisterDataContributor(DataContributor contributor);

    /** Forces an immediate sync. Non-blocking. */
    void forceSync();
}
