package com.flutemc.link.command;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlayerCommandsTest {

    private static JsonObject json(String s) {
        return JsonParser.parseString(s).getAsJsonObject();
    }

    @Test
    void aClaimedCodeIsNotALink() {
        assertFalse(PlayerCommands.linked(json("{\"user_id\": 5, \"name\": \"Site\", \"linked\": false, \"pending\": true, \"message\": \"Confirm\"}")));
        assertFalse(PlayerCommands.linked(json("{\"user_id\": 5, \"name\": \"Site\"}")), "nothing says linked");
        assertFalse(PlayerCommands.linked(json("{\"linked\": true, \"pending\": true}")));
        assertFalse(PlayerCommands.linked(json("{\"linked\": null}")));
        assertTrue(PlayerCommands.linked(json("{\"user_id\": 5, \"name\": \"Site\", \"linked\": true, \"pending\": false}")));
    }
}
