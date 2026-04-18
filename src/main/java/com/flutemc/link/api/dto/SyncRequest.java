package com.flutemc.link.api.dto;

import com.google.gson.annotations.SerializedName;

import java.util.List;

/**
 * Payload of POST /api/minecraft/servers/{id}/sync — state snapshot plus an
 * implicit request for pending work (commands, balance updates, kicks…).
 */
public final class SyncRequest {

    @SerializedName("server_id")        private final int serverId;
    @SerializedName("players_online")   private final int playersOnline;
    @SerializedName("players_max")      private final int playersMax;
    @SerializedName("tps")              private final double tps;
    @SerializedName("ram_used")         private final long ramUsedMb;
    @SerializedName("ram_max")          private final long ramMaxMb;
    @SerializedName("uptime_seconds")   private final long uptimeSeconds;
    @SerializedName("full_snapshot")    private final boolean fullSnapshot;
    @SerializedName("players")          private final List<PlayerSnapshot> players;
    @SerializedName("version")          private final String version;
    @SerializedName("server_software")  private final String serverSoftware;
    @SerializedName("timestamp")        private final long timestamp;

    public SyncRequest(int serverId,
                       int playersOnline,
                       int playersMax,
                       double tps,
                       long ramUsedMb,
                       long ramMaxMb,
                       long uptimeSeconds,
                       boolean fullSnapshot,
                       List<PlayerSnapshot> players,
                       String version,
                       String serverSoftware) {
        this.serverId = serverId;
        this.playersOnline = playersOnline;
        this.playersMax = playersMax;
        this.tps = tps;
        this.ramUsedMb = ramUsedMb;
        this.ramMaxMb = ramMaxMb;
        this.uptimeSeconds = uptimeSeconds;
        this.fullSnapshot = fullSnapshot;
        this.players = players;
        this.version = version;
        this.serverSoftware = serverSoftware;
        this.timestamp = System.currentTimeMillis() / 1000L;
    }

    public int serverId() { return serverId; }
}
