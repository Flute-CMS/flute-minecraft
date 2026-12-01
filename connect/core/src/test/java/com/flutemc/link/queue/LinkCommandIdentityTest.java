package com.flutemc.link.queue;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class LinkCommandIdentityTest {

    private static LinkCommand parse(String type, String value) {
        JsonObject o = JsonParser.parseString("{\"id\":1,\"command\":\"say hi\",\"player\":{\"name\":\"P\",\"identity\":{\"type\":\""
                + type + "\",\"value\":\"" + value + "\"}}}").getAsJsonObject();
        return LinkCommand.fromWire(o, 0);
    }

    @Test
    void aBedrockXuidIsMatchedToTheFloodgateUuid() {
        assertEquals("00000000-0000-0000-0009-01f57c0bb5f6", parse("minecraft_bedrock", "2535428650153462").playerUuid());
    }

    @Test
    void aJavaUuidStaysAsItIsAndAForeignTypeIsIgnored() {
        assertEquals("069a79f4-44e9-4726-a5be-fca90e38aaf5",
                parse("minecraft", "069a79f4-44e9-4726-a5be-fca90e38aaf5").playerUuid());
        assertNull(parse("steam", "76561198000000001").playerUuid());
    }
}
