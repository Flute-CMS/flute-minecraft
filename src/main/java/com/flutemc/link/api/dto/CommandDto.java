package com.flutemc.link.api.dto;

import com.google.gson.annotations.SerializedName;

/**
 * One pending command pulled from the CMS queue.
 *
 * Expected placeholders inside {@link #command} are substituted by
 * {@code com.flutemc.link.util.PlaceholderResolver} before dispatch.
 */
public final class CommandDto {

    @SerializedName("id")
    private long id;

    @SerializedName("player_uuid")
    private String playerUuid;

    @SerializedName("player_name")
    private String playerName;

    @SerializedName("command")
    private String command;

    @SerializedName("require_online")
    private boolean requireOnline;

    public long id() { return id; }
    public String playerUuid() { return playerUuid; }
    public String playerName() { return playerName; }
    public String command() { return command; }
    public boolean requireOnline() { return requireOnline; }
}
