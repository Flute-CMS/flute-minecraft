package com.flutemc.link.config;

import org.bukkit.configuration.ConfigurationSection;

/**
 * Resolves the suffix used for every CMS endpoint. Each path is formatted
 * with {@code {id}} replaced by the configured server id, so admins can
 * point the plugin at a CMS that uses a different URL layout (e.g. AzLink
 * legacy or a self-hosted backend) without touching code.
 *
 * Defaults match the Flute CMS convention documented in PROTOCOL.md.
 */
public final class ApiPaths {

    private final String sync;
    private final String commandsExecuted;
    private final String link;
    private final String ban;
    private final String event;
    private final String loginLink;

    private ApiPaths(String sync, String commandsExecuted,
                     String link, String ban, String event, String loginLink) {
        this.sync = sync;
        this.commandsExecuted = commandsExecuted;
        this.link = link;
        this.ban = ban;
        this.event = event;
        this.loginLink = loginLink;
    }

    public static ApiPaths defaults() {
        return new ApiPaths(
                "/api/minecraft/servers/{id}/sync",
                "/api/minecraft/servers/{id}/commands/executed",
                "/api/minecraft/servers/{id}/link",
                "/api/minecraft/servers/{id}/ban",
                "/api/minecraft/servers/{id}/event",
                "/api/minecraft/servers/{id}/login-link"
        );
    }

    public static ApiPaths load(ConfigurationSection section) {
        ApiPaths def = defaults();
        if (section == null) return def;
        return new ApiPaths(
                section.getString("sync",              def.sync),
                section.getString("commands-executed", def.commandsExecuted),
                section.getString("link",              def.link),
                section.getString("ban",               def.ban),
                section.getString("event",             def.event),
                section.getString("login-link",        def.loginLink)
        );
    }

    public String sync(int serverId)             { return fill(sync, serverId); }
    public String commandsExecuted(int serverId) { return fill(commandsExecuted, serverId); }
    public String link(int serverId)             { return fill(link, serverId); }
    public String ban(int serverId)              { return fill(ban, serverId); }
    public String event(int serverId)            { return fill(event, serverId); }
    public String loginLink(int serverId)        { return fill(loginLink, serverId); }

    private static String fill(String template, int serverId) {
        return template.replace("{id}", Integer.toString(serverId));
    }
}
