package com.flutemc.link.api.dto;

import com.google.gson.annotations.SerializedName;

/**
 * Notification pushed to the CMS when a player is banned or unbanned locally,
 * so that the web panel's ban list stays in sync.
 */
public final class BanReport {

    @SerializedName("action")       private final String action;     // "ban" | "unban"
    @SerializedName("uuid")         private final String uuid;
    @SerializedName("name")         private final String name;
    @SerializedName("reason")       private final String reason;
    @SerializedName("banned_by")    private final String bannedBy;
    @SerializedName("expires_at")   private final Long expiresAt;    // epoch seconds, null = permanent

    public BanReport(String action, String uuid, String name,
                     String reason, String bannedBy, Long expiresAt) {
        this.action = action;
        this.uuid = uuid;
        this.name = name;
        this.reason = reason;
        this.bannedBy = bannedBy;
        this.expiresAt = expiresAt;
    }

    public static BanReport ban(String uuid, String name, String reason,
                                String bannedBy, Long expiresAt) {
        return new BanReport("ban", uuid, name, reason, bannedBy, expiresAt);
    }

    public static BanReport unban(String uuid, String name, String by) {
        return new BanReport("unban", uuid, name, null, by, null);
    }
}
