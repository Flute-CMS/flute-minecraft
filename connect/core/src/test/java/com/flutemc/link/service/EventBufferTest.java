package com.flutemc.link.service;

import com.flutemc.link.api.ApiClient;
import com.flutemc.link.config.PluginConfig;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class EventBufferTest {

    private static JsonArray sent(MockWebServer server) throws Exception {
        return JsonParser.parseString(server.takeRequest().getBody().readUtf8()).getAsJsonObject().getAsJsonArray("events");
    }

    @Test
    void everyEventHasItsOwnIdAndAResentBatchKeepsThem() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            ApiClient api = new ApiClient(new PluginConfig.Builder()
                    .webUrl(server.url("/").toString().replaceAll("/$", "")).token("flute_srv_" + "ab".repeat(24))
                    .allowInsecureHttp(true).build(), Logger.getLogger("test"), "FluteMCLink/test");
            EventBuffer events = new EventBuffer(Logger.getLogger("test"), new AuthGate());
            events.add("vote", null, "Notch", Map.of("service", "a"));
            events.add("vote", null, "Notch", Map.of("service", "a"));

            String accepted = "{\"data\": {\"accepted\": 2}, \"meta\": {}, \"errors\": []}";
            java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
            server.setDispatcher(new okhttp3.mockwebserver.Dispatcher() {
                @Override
                public MockResponse dispatch(okhttp3.mockwebserver.RecordedRequest req) {
                    if (calls.getAndIncrement() == 0) return new MockResponse().setResponseCode(502).setBody("bad gateway");
                    com.google.gson.JsonObject out = new com.google.gson.JsonObject();
                    out.addProperty("signed", accepted);
                    out.addProperty("signature", com.flutemc.link.util.LinkSigner.answerSignature(
                            "flute_srv_" + "ab".repeat(24), req.getHeader("X-Flute-Nonce"), 200, accepted));
                    return new MockResponse().setBody(out.toString());
                }
            });
            events.flush(api);
            assertEquals(2, events.size(), "kept for the next try");
            events.flush(api);
            assertEquals(0, events.size());

            JsonArray first = sent(server);
            JsonArray again = sent(server);
            assertEquals(first, again);
            String a = first.get(0).getAsJsonObject().get("id").getAsString();
            String b = first.get(1).getAsJsonObject().get("id").getAsString();
            assertTrue(a.matches("[0-9a-f]{12}-\\d+"), a);
            assertNotEquals(a, b);
            assertEquals(a.substring(0, 12), b.substring(0, 12));

            EventBuffer afterRestart = new EventBuffer(Logger.getLogger("test"), new AuthGate());
            afterRestart.add("vote", null, "Notch", Map.of());
            assertNotEquals(a.substring(0, 12), ((String) afterRestart.pending().get(0).get("id")).substring(0, 12));
        }
    }
}
