package com.flutemc.link.api.dto;

import com.google.gson.annotations.SerializedName;

/**
 * Answer to {@code /flutelink login}: a one-time URL that signs the player into
 * their website account, or an explanation of why there is none.
 */
public final class LoginLinkResponse {

    @SerializedName("status")  private String status;
    @SerializedName("url")     private String url;
    @SerializedName("ttl")     private Integer ttl;
    @SerializedName("message") private String message;

    public boolean ok()      { return "ok".equalsIgnoreCase(status) && url != null && !url.isEmpty(); }
    public String url()      { return url; }
    public int ttl()         { return ttl == null ? 1800 : ttl; }
    public String message()  { return message; }
}
