package com.flutemc.link.api.dto;

import com.google.gson.annotations.SerializedName;

import java.util.Collections;
import java.util.Map;

/**
 * Generic fire-and-forget event the plugin pushes to the CMS: player joined,
 * quit, chatted, died, voted, purchased something, etc. The CMS decides what
 * to do with it (audit log, newsfeed item, discord webhook, …).
 */
public final class EventRequest {

    @SerializedName("type")       private final String type;
    @SerializedName("uuid")       private final String uuid;
    @SerializedName("name")       private final String name;
    @SerializedName("timestamp")  private final long timestamp;
    @SerializedName("data")       private final Map<String, Object> data;

    public EventRequest(String type, String uuid, String name, Map<String, Object> data) {
        this.type = type;
        this.uuid = uuid;
        this.name = name;
        this.timestamp = System.currentTimeMillis() / 1000L;
        this.data = data == null ? Collections.emptyMap() : data;
    }
}
