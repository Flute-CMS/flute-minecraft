package com.flutemc.link.api.dto;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PlayerSnapshotTest {

    private static final Gson GSON = new Gson();

    @Test
    void serialisesEverything() {
        Map<String, Object> ranks = new LinkedHashMap<>();
        ranks.put("prestige", 3);
        ranks.put("kdr", 1.42);
        Map<String, Map<String, Object>> data = Map.of("com.example.ranks", ranks);

        PlayerSnapshot snap = new PlayerSnapshot(
                "uuid-1", "Steve", "1.2.3.4", 42, "world",
                List.of("default", "vip"),
                5000.0, 144000L,
                "skin-value", "skin-signature",
                data,
                Map.of("%server_tps%", "20.0")
        );

        String json = GSON.toJson(snap);

        assertTrue(json.contains("\"uuid\":\"uuid-1\""));
        assertTrue(json.contains("\"groups\":[\"default\",\"vip\"]"));
        assertTrue(json.contains("\"balance\":5000.0"));
        assertTrue(json.contains("\"skin_value\":\"skin-value\""));
        assertTrue(json.contains("\"skin_signature\":\"skin-signature\""));
        assertTrue(json.contains("\"com.example.ranks\""));
        assertTrue(json.contains("\"prestige\":3"));
        assertTrue(json.contains("\"%server_tps%\":\"20.0\""), "tracked placeholders travel with the snapshot");
    }

    @Test
    void defaultsForOptionalFields() {
        PlayerSnapshot snap = new PlayerSnapshot(
                "u", "n", null, 0, null,
                null, null, null, null, null, null, null);
        assertNotNull(snap.groups());
        assertTrue(snap.groups().isEmpty());
        assertTrue(snap.data().isEmpty());
        assertNull(snap.balance());
        assertNull(snap.skinValue());
        assertTrue(snap.placeholders().isEmpty());
    }
}
