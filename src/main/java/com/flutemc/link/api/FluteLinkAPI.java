package com.flutemc.link.api;

import com.flutemc.link.api.dto.EventRequest;
import com.flutemc.link.spi.DataContributor;

/**
 * Public, stable Bukkit-service-style entry point for third-party plugins.
 *
 * <p>Obtain the service from Bukkit's {@code ServicesManager}:
 *
 * <pre>{@code
 *   FluteLinkAPI api = Bukkit.getServicesManager()
 *       .load(FluteLinkAPI.class);
 *   if (api != null && api.isConnected()) {
 *       api.queueCommand("give Steve diamond 64", null, "Steve", false);
 *   }
 * }</pre>
 *
 * <p>Most methods are fire-and-forget; they schedule work on the appropriate
 * Bukkit thread. Check {@link #isConnected()} first if you need to know
 * whether the CMS connection is live.
 */
public interface FluteLinkAPI {

    /** @return {@code true} once the plugin has been successfully configured. */
    boolean isConnected();

    /** @return the numeric server id configured for this plugin instance. */
    int serverId();

    /**
     * Adds a command to the local queue (as if it had come from the CMS).
     * Useful for in-game shops / raffles that live outside the CMS.
     *
     * @param command       command line; placeholders in the configured style
     *                      ({@code {player}} / {@code %player%}) are accepted.
     * @param playerUuid    nullable — consumer by placeholder substitution.
     * @param playerName    nullable — consumer by placeholder substitution.
     * @param requireOnline defer execution until the player is online.
     */
    void queueCommand(String command, String playerUuid, String playerName, boolean requireOnline);

    /**
     * Pushes a generic event to the CMS (audit log / newsfeed / webhook).
     * Fire-and-forget; failures are logged at FINE level.
     */
    void sendEvent(EventRequest event);

    /**
     * Registers a {@link DataContributor} that is asked on every sync cycle
     * to enrich each player's snapshot with custom data. Contributors are
     * called on the main thread.
     */
    void registerDataContributor(DataContributor contributor);

    /** Removes a previously registered contributor. No-op if not registered. */
    void unregisterDataContributor(DataContributor contributor);

    /** Forces an immediate sync cycle. Non-blocking. */
    void forceSync();
}
