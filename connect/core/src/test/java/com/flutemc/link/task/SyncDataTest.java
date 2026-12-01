package com.flutemc.link.task;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class SyncDataTest {

    @Test
    void theModuleKeysAreReadFromDataMinecraft() {
        JsonObject data = JsonParser.parseString(
                "{\"minecraft\":{\"track_placeholders\":[\"%a%\"]},\"track_placeholders\":[\"%old%\"]}").getAsJsonObject();
        assertEquals("%a%", SyncTask.minecraftData(data).getAsJsonArray("track_placeholders").get(0).getAsString());
    }

    @Test
    void anOlderSiteIsReadAtTheTopLevel() {
        JsonObject data = JsonParser.parseString("{\"site_balances\":{\"x\":1.5}}").getAsJsonObject();
        assertTrue(SyncTask.minecraftData(data).has("site_balances"));
    }
}
