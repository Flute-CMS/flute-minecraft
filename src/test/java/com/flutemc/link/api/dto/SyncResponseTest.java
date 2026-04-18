package com.flutemc.link.api.dto;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SyncResponseTest {

    private static final Gson GSON = new Gson();

    @Test
    void parsesFullPayload() {
        String json = """
                {
                  "status": "ok",
                  "timestamp": 1710000000,
                  "commands": [
                    { "id": 1, "player_uuid": "u", "player_name": "Steve",
                      "command": "say hi", "require_online": true }
                  ],
                  "balance_updates": { "Steve": 100.5 },
                  "group_updates": { "Steve": ["vip", "default"] },
                  "kicks": { "Alex": "banned" },
                  "announcements": [
                    { "id": 7, "type": "broadcast", "message": "Hello!" }
                  ],
                  "next_sync": 45,
                  "maintenance": false
                }
                """;
        SyncResponse resp = GSON.fromJson(json, SyncResponse.class);

        assertTrue(resp.isOk());
        assertEquals(1, resp.commands().size());
        assertEquals(100.5, resp.balanceUpdates().get("Steve"));
        assertEquals(2, resp.groupUpdates().get("Steve").size());
        assertEquals("banned", resp.kicks().get("Alex"));
        assertEquals(1, resp.announcements().size());
        assertEquals("broadcast", resp.announcements().get(0).type());
        assertEquals(45, resp.nextSyncSeconds());
        assertFalse(resp.maintenance());
    }

    @Test
    void missingCollectionsDefaultToEmpty() {
        SyncResponse resp = GSON.fromJson("{\"status\":\"ok\"}", SyncResponse.class);
        assertTrue(resp.isOk());
        assertTrue(resp.commands().isEmpty());
        assertTrue(resp.balanceUpdates().isEmpty());
        assertTrue(resp.groupUpdates().isEmpty());
        assertTrue(resp.kicks().isEmpty());
        assertTrue(resp.announcements().isEmpty());
        assertFalse(resp.maintenance());
    }

    @Test
    void nonOkStatusIsDetected() {
        SyncResponse resp = GSON.fromJson("{\"status\":\"error\"}", SyncResponse.class);
        assertFalse(resp.isOk());
    }

    @Test
    void announcementTypeDefaultsToBroadcast() {
        Announcement a = GSON.fromJson("{\"message\":\"hi\"}", Announcement.class);
        assertEquals("broadcast", a.type());
        assertEquals("hi", a.message());
    }
}
