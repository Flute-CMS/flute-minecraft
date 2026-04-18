package com.flutemc.link.api.dto;

import com.google.gson.annotations.SerializedName;

/**
 * POST /api/minecraft/servers/{id}/link — associate an in-game player with a
 * CMS website account using a short-lived one-time code the user copied from
 * their CMS profile page.
 */
public final class LinkRequest {

    @SerializedName("uuid")  private final String uuid;
    @SerializedName("name")  private final String name;
    @SerializedName("code")  private final String code;

    public LinkRequest(String uuid, String name, String code) {
        this.uuid = uuid;
        this.name = name;
        this.code = code;
    }
}
