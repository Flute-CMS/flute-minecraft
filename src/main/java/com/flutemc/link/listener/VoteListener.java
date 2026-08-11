package com.flutemc.link.listener;

import com.flutemc.link.api.ApiClient;
import com.flutemc.link.api.dto.EventRequest;
import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.logging.Level;

/**
 * Forwards NuVotifier votes to the CMS as a {@code vote} event; the website counts
 * them for the monthly goal and queues whatever reward is configured there, so the
 * reward can be changed without touching the server.
 *
 * Wired up by reflection on purpose: NuVotifier is optional, its API is not on any
 * public Maven repository, and the plugin must keep building and running without it.
 */
public final class VoteListener implements Listener {

    private static final String EVENT_CLASS = "com.vexsoftware.votifier.model.VotifierEvent";

    private final Plugin plugin;
    private final ApiClient api;

    private VoteListener(Plugin plugin, ApiClient api) {
        this.plugin = plugin;
        this.api = api;
    }

    /**
     * @return the registered listener, or null when Votifier is absent.
     */
    @SuppressWarnings("unchecked")
    public static VoteListener register(Plugin plugin, ApiClient api) {
        if (Bukkit.getPluginManager().getPlugin("Votifier") == null) return null;

        Class<? extends Event> eventClass;
        try {
            eventClass = (Class<? extends Event>) Class.forName(EVENT_CLASS);
        } catch (ClassNotFoundException | ClassCastException e) {
            plugin.getLogger().warning("[FluteMCLink] Votifier is installed but " + EVENT_CLASS + " is missing.");
            return null;
        }

        VoteListener listener = new VoteListener(plugin, api);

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
            plugin.getLogger().log(Level.WARNING, "[FluteMCLink] unreadable vote event: " + e.getMessage());
            return;
        }

        if (name == null || name.isEmpty()) return;

        String player = name;
        String source = service == null || service.isEmpty() ? "unknown" : service;

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                api.sendEvent(new EventRequest("vote", null, player, Map.of("service", source)));
            } catch (RuntimeException e) {
                plugin.getLogger().log(Level.WARNING,
                        "[FluteMCLink] could not report a vote for " + player + ": " + e.getMessage());
            }
        });
    }
}
