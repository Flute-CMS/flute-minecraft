package com.flutemc.link.api.dto;

import com.google.gson.annotations.SerializedName;

import java.util.List;

/**
 * POST /api/minecraft/servers/{id}/commands/executed — batch report of
 * commands the plugin has (or has not) managed to execute.
 */
public final class ReportRequest {

    @SerializedName("items")
    private final List<Item> items;

    public ReportRequest(List<Item> items) {
        this.items = items;
    }

    public static final class Item {
        @SerializedName("id")       private final long id;
        @SerializedName("status")   private final String status; // "executed" | "failed"
        @SerializedName("reason")   private final String reason;

        public Item(long id, String status, String reason) {
            this.id = id;
            this.status = status;
            this.reason = reason;
        }

        public long id()         { return id; }
        public String status()   { return status; }
        public String reason()   { return reason; }

        public static Item executed(long id)            { return new Item(id, "executed", null); }
        public static Item failed(long id, String why)  { return new Item(id, "failed", why); }
    }
}
