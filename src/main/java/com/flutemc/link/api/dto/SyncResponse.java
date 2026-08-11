package com.flutemc.link.api.dto;

import com.google.gson.annotations.SerializedName;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Reply from POST /api/minecraft/servers/{id}/sync.
 *
 * All collection fields default to empty — plugins must not NPE if the CMS
 * simply has nothing to say this cycle.
 */
public final class SyncResponse {

    @SerializedName("status")          private String status;
    @SerializedName("timestamp")       private long timestamp;
    @SerializedName("commands")        private List<CommandDto> commands;
    @SerializedName("balance_updates") private Map<String, Double> balanceUpdates;
    @SerializedName("group_updates")   private Map<String, List<String>> groupUpdates;
    @SerializedName("kicks")           private Map<String, String> kicks;
    @SerializedName("announcements")   private List<Announcement> announcements;
    @SerializedName("vote_goal")       private VoteGoal voteGoal;
    @SerializedName("site_balances")   private Map<String, Double> siteBalances;
    @SerializedName("track_placeholders") private List<String> trackPlaceholders;
    @SerializedName("next_sync")       private Integer nextSyncSeconds;
    @SerializedName("maintenance")     private boolean maintenance;

    public String status()             { return status; }
    public long timestamp()            { return timestamp; }
    public List<CommandDto> commands() {
        return commands == null ? Collections.emptyList() : commands;
    }
    public Map<String, Double> balanceUpdates() {
        return balanceUpdates == null ? Collections.emptyMap() : balanceUpdates;
    }
    public Map<String, List<String>> groupUpdates() {
        return groupUpdates == null ? Collections.emptyMap() : groupUpdates;
    }
    public Map<String, String> kicks() {
        return kicks == null ? Collections.emptyMap() : kicks;
    }
    public List<Announcement> announcements() {
        return announcements == null ? Collections.emptyList() : announcements;
    }
    public VoteGoal voteGoal()         { return voteGoal; }

    public Map<String, Double> siteBalances() {
        return siteBalances == null ? Collections.emptyMap() : siteBalances;
    }

    public List<String> trackPlaceholders() {
        return trackPlaceholders == null ? Collections.emptyList() : trackPlaceholders;
    }
    public Integer nextSyncSeconds()   { return nextSyncSeconds; }
    public boolean maintenance()       { return maintenance; }

    public boolean isOk() {
        return "ok".equalsIgnoreCase(status);
    }
}
