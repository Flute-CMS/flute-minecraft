package com.flutemc.link.api.dto;

import com.google.gson.annotations.SerializedName;

public final class LinkResponse {

    @SerializedName("status")        private String status;
    @SerializedName("website_user")  private String websiteUser;
    @SerializedName("message")       private String message;

    public String status()        { return status; }
    public String websiteUser()   { return websiteUser; }
    public String message()       { return message; }

    public boolean isOk() {
        return "ok".equalsIgnoreCase(status);
    }
}
