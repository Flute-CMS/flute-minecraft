package com.flutemc.link.api.dto;

import com.google.gson.annotations.SerializedName;

/**
 * Message the CMS wants to display on the server. Supported types:
 *
 *   broadcast  — visible to every online player
 *   player     — private message to the player identified by uuid/name
 *   actionbar  — broadcast via action-bar component
 *   title      — broadcast as a title (ASCII only, no subtitle for now)
 */
public final class Announcement {

    @SerializedName("id")       private long id;
    @SerializedName("type")     private String type;
    @SerializedName("uuid")     private String uuid;
    @SerializedName("name")     private String name;
    @SerializedName("message")  private String message;

    public long id()          { return id; }
    public String type()      { return type == null ? "broadcast" : type; }
    public String uuid()      { return uuid; }
    public String name()      { return name; }
    public String message()   { return message == null ? "" : message; }
}
