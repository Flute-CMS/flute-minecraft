package com.flutemc.link.api.dto;

import com.google.gson.annotations.SerializedName;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Per-player snapshot sent in every sync cycle. Optional fields (groups,
 * balance, playtime, data) depend on which integrations and
 * {@link com.flutemc.link.spi.DataContributor}s are active.
 */
public final class PlayerSnapshot {

    @SerializedName("uuid")            private final String uuid;
    @SerializedName("name")            private final String name;
    @SerializedName("ip")              private final String ip;
    @SerializedName("ping")            private final int ping;
    @SerializedName("world")           private final String world;
    @SerializedName("groups")          private final List<String> groups;
    @SerializedName("balance")         private final Double balance;
    @SerializedName("playtime_ticks")  private final Long playtimeTicks;
    @SerializedName("skin_value")      private final String skinValue;
    @SerializedName("skin_signature")  private final String skinSignature;
    @SerializedName("data")            private final Map<String, Map<String, Object>> data;
    @SerializedName("placeholders")    private final Map<String, String> placeholders;

    public PlayerSnapshot(String uuid,
                          String name,
                          String ip,
                          int ping,
                          String world,
                          List<String> groups,
                          Double balance,
                          Long playtimeTicks,
                          String skinValue,
                          String skinSignature,
                          Map<String, Map<String, Object>> data,
                          Map<String, String> placeholders) {
        this.uuid = uuid;
        this.name = name;
        this.ip = ip;
        this.ping = ping;
        this.world = world;
        this.groups = groups == null ? Collections.emptyList() : groups;
        this.balance = balance;
        this.playtimeTicks = playtimeTicks;
        this.skinValue = skinValue;
        this.skinSignature = skinSignature;
        this.data = data == null ? Collections.emptyMap() : data;
        this.placeholders = placeholders == null ? Collections.emptyMap() : placeholders;
    }

    public String uuid()            { return uuid; }
    public String name()            { return name; }
    public String ip()              { return ip; }
    public int ping()               { return ping; }
    public String world()           { return world; }
    public List<String> groups()    { return groups; }
    public Double balance()         { return balance; }
    public Long playtimeTicks()     { return playtimeTicks; }
    public Map<String, String> placeholders() { return placeholders; }
    public String skinValue()       { return skinValue; }
    public String skinSignature()   { return skinSignature; }
    public Map<String, Map<String, Object>> data() { return data; }
}
