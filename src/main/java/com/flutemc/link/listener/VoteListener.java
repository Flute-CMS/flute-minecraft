package com.flutemc.link.listener;

import com.flutemc.link.service.EventBuffer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.logging.Level;

/**
 * Forwards NuVotifier votes to the site as a {@code vote} event (PROTOCOL.md §6); site
 * modules decide what a vote is worth, so rewards change without touching the server.
 *
 * Wired up by reflection on purpose: NuVotifier is optional, its API is not on any
 * public Maven repository, and the plugin must keep building and running without it.
 */
public final class VoteListener implements Listener {

    private static final String EVENT_CLASS = "com.vexsoftware.votifier.model.VotifierEvent";

    private final Plugin plugin;
    private final EventBuffer events;

    private VoteListener(Plugin plugin, EventBuffer events) {
        this.plugin = plugin;
        this.events = events;
    }

    /**
     * @return the registered listener, or null when Votifier is absent.
     */
    @SuppressWarnings("unchecked")
    public static VoteListener register(Plugin plugin, EventBuffer events) {
        if (Bukkit.getPluginManager().getPlugin("Votifier") == null) return null;

        Class<? extends Event> eventClass;
        try {
            eventClass = (Class<? extends Event>) Class.forName(EVENT_CLASS);
        } catch (ClassNotFoundException | ClassCastException e) {
            plugin.getLogger().warning("Votifier is installed but " + EVENT_CLASS + " is missing.");
            return null;
        }

        VoteListener listener = new VoteListener(plugin, events);

        Bukkit.getPluginManager().registerEvent(
                eventClass, listener, EventPriority.MONITOR,
                (ignored, event) -> listener.handle(event), plugin, true);

        return listener;
    }

    private void handle(Event event) {
        String name;
        String service;

        try {
            Object vote = event.getClass().getMethod("getVote").invoke(event);
            if (vote == null) return;

            Method username = vote.getClass().getMethod("getUsername");
            Method serviceName = vote.getClass().getMethod("getServiceName");

            name = (String) username.invoke(vote);
            service = (String) serviceName.invoke(vote);
        } catch (ReflectiveOperationException | RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "unreadable vote event: " + e.getMessage());
            return;
        }

        if (name == null || name.isEmpty()) return;

        // The voter is often offline; the cached profile still gives the UUID.
        OfflinePlayer known = Bukkit.getPlayerExact(name);
        if (known == null) known = Bukkit.getOfflinePlayerIfCached(name);
        events.add("vote", known == null ? null : known.getUniqueId(), name,
                Map.of("service", service == null || service.isEmpty() ? "unknown" : service));
    }
}
