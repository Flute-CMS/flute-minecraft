package com.flutemc.link.queue;

import com.flutemc.link.api.dto.CommandDto;
import com.google.gson.annotations.SerializedName;

/**
 * Immutable view of one queued command. Used both in-memory and for JSON
 * persistence.
 */
public final class PendingCommand {

    @SerializedName("id")            private final long id;
    @SerializedName("player_uuid")   private final String playerUuid;
    @SerializedName("player_name")   private final String playerName;
    @SerializedName("command")       private final String command;
    @SerializedName("require_online") private final boolean requireOnline;
    @SerializedName("attempts")      private int attempts;

    public PendingCommand(long id, String playerUuid, String playerName,
                          String command, boolean requireOnline) {
        this.id = id;
        this.playerUuid = playerUuid;
        this.playerName = playerName;
        this.command = command;
        this.requireOnline = requireOnline;
        this.attempts = 0;
    }

    public static PendingCommand from(CommandDto dto) {
        return new PendingCommand(
                dto.id(),
                dto.playerUuid(),
                dto.playerName(),
                dto.command(),
                dto.requireOnline()
        );
    }

    public long id() { return id; }
    public String playerUuid() { return playerUuid; }
    public String playerName() { return playerName; }
    public String command() { return command; }
    public boolean requireOnline() { return requireOnline; }
    public int attempts() { return attempts; }

    public void incrementAttempts() { this.attempts++; }
}
