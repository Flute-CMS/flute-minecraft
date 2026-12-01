package com.flutemc.link.api;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class IdentityTest {

    @Test
    void floodgatePlayerGoesOutAsBedrockXuid() {
        UUID floodgate = new UUID(0, 2535428650153734L);
        assertEquals(Map.of("type", "minecraft_bedrock", "value", "2535428650153734"), Identity.of(floodgate));
        assertEquals("minecraft_bedrock:2535428650153734", Identity.compact(floodgate));
        assertEquals(floodgate, Identity.uuid("minecraft_bedrock", "2535428650153734"));
        assertEquals(floodgate, Identity.uuid("minecraft_bedrock", floodgate.toString()));
    }

    @Test
    void javaPlayersKeepTheirTypes() {
        UUID online = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
        UUID offline = UUID.nameUUIDFromBytes("OfflinePlayer:Steve".getBytes());
        assertEquals("minecraft", Identity.type(online));
        assertEquals(online.toString(), Identity.value(online));
        assertEquals("minecraft_offline", Identity.type(offline));
        assertEquals(online, Identity.uuid("minecraft", online.toString()));
    }

    @Test
    void foreignOrBrokenValuesGiveNoPlayer() {
        assertNull(Identity.uuid("steam", "76561198000000001"));
        assertNull(Identity.uuid("minecraft", "not-a-uuid"));
        assertNull(Identity.uuid("minecraft_bedrock", "-5"));
        assertNull(Identity.uuid("minecraft", null));
    }
}
