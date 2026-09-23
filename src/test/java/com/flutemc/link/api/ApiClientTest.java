package com.flutemc.link.api;

import com.flutemc.link.config.PluginConfig;
import com.flutemc.link.util.LinkSigner;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/** Transport of the Game Link API: paths, Bearer auth, signature, envelope and error codes. */
class ApiClientTest {

    private static final String TOKEN = "flute_srv_" + "ab".repeat(24);
    private static final UUID NOTCH = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");

    private MockWebServer server;

    @BeforeEach
    void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
    }

    @AfterEach
    void tearDown() throws Exception {
        server.shutdown();
    }

    private ApiClient client(String prefix, boolean sign) {
        PluginConfig cfg = new PluginConfig.Builder()
                .webUrl(server.url(prefix).toString().replaceAll("/$", ""))
                .token(TOKEN)
                .signRequests(sign)
                .connectTimeoutSeconds(5).readTimeoutSeconds(5).callTimeoutSeconds(10)
                .build();
        return new ApiClient(cfg, Logger.getLogger("test"), "FluteMCLink/test");
    }

    private void reply(int status, String body) {
        server.enqueue(new MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody(body));
    }

    @Test
    void syncUsesBearerTokenAndUnwrapsTheEnvelope() throws Exception {
        reply(200, "{\"data\": {\"server_id\": 3, \"next_sync\": 5, \"commands\": []}, \"meta\": {}, \"errors\": []}");
        JsonObject data = client("/", false).sync(Map.of("full", true));

        assertEquals(3, data.get("server_id").getAsInt());
        RecordedRequest req = server.takeRequest();
        assertEquals("POST", req.getMethod());
        assertEquals("/api/v1/link/sync", req.getPath());
        assertEquals("Bearer " + TOKEN, req.getHeader("Authorization"));
        assertNull(req.getHeader("X-Server-Id"));
        assertNull(req.getHeader("X-Flute-Signature"), "unsigned unless configured");
        assertTrue(JsonParser.parseString(req.getBody().readUtf8()).getAsJsonObject().get("full").getAsBoolean());
    }

    @Test
    void signedRequestCarriesAVerifiableSignatureOverPathAndQuery() throws Exception {
        reply(200, "{\"data\": {\"enabled\": true, \"version\": \"v\", \"root\": null}, \"meta\": {}, \"errors\": []}");
        client("/sub/", true).menu(NOTCH, "Notch", "ru");

        RecordedRequest req = server.takeRequest();
        String target = req.getPath();
        assertTrue(target.startsWith("/sub/api/v1/link/menu?identity=minecraft"), target);
        assertTrue(target.contains("&locale=ru"), target);
        String ts = req.getHeader("X-Flute-Timestamp");
        assertNotNull(ts);
        assertEquals(LinkSigner.sign(TOKEN, ts, "GET", target, new byte[0]), req.getHeader("X-Flute-Signature"));
        assertTrue(req.getHeader("X-Flute-Signature").matches("sha256=[0-9a-f]{64}"));
    }

    @Test
    void signedPostHashesTheExactBodyBytes() throws Exception {
        reply(200, "{\"data\": {\"results\": []}, \"meta\": {}, \"errors\": []}");
        client("/", true).ack(List.of(Map.of("id", 1, "claim_token", "c", "status", "done")));

        RecordedRequest req = server.takeRequest();
        byte[] body = req.getBody().readByteArray();
        assertEquals(LinkSigner.sign(TOKEN, req.getHeader("X-Flute-Timestamp"), "POST", "/api/v1/link/commands/ack", body),
                req.getHeader("X-Flute-Signature"));
    }

    @Test
    void errorsCarryTheProtocolCode() {
        reply(422, "{\"data\": null, \"meta\": {}, \"errors\": [{\"code\": \"link_code_invalid\", \"message\": \"Code expired\"}]}");
        ApiException e = assertThrows(ApiException.class, () -> client("/", false).link(NOTCH, "Notch", "AAAA1111"));
        assertEquals("link_code_invalid", e.code());
        assertEquals(422, e.httpStatus());
        assertEquals("Code expired", e.getMessage());
        assertFalse(e.retryable());
    }

    @Test
    void rateLimitIsRetryableAndHonoursRetryAfter() {
        server.enqueue(new MockResponse().setResponseCode(429).setHeader("Retry-After", "17")
                .setBody("{\"data\": null, \"errors\": [{\"code\": \"too_many_requests\", \"message\": \"slow down\"}]}"));
        ApiException e = assertThrows(ApiException.class, () -> client("/", false).sync(Map.of()));
        assertEquals("too_many_requests", e.code());
        assertTrue(e.retryable());
        assertEquals(17, e.retryAfterSeconds());
    }

    @Test
    void nonJsonServerErrorIsRetryable() {
        reply(502, "<html>Bad gateway</html>");
        ApiException e = assertThrows(ApiException.class, () -> client("/", false).sync(Map.of()));
        assertEquals("server_error", e.code());
        assertTrue(e.retryable());
    }

    @Test
    void chargeSendsTheIdempotencyKey() throws Exception {
        reply(200, "{\"data\": {\"charged\": 49.9, \"balance\": 70.6, \"currency\": \"RUB\"}, \"meta\": {}, \"errors\": []}");
        JsonObject d = client("/", false).charge(NOTCH, 49.9, "Case", "order-1", "key-1");
        assertEquals(70.6, d.get("balance").getAsDouble());
        RecordedRequest req = server.takeRequest();
        assertEquals("/api/v1/link/balance/charge", req.getPath());
        assertEquals("key-1", req.getHeader("Idempotency-Key"));
        JsonObject body = JsonParser.parseString(req.getBody().readUtf8()).getAsJsonObject();
        assertEquals("minecraft", body.getAsJsonObject("identity").get("type").getAsString());
        assertEquals(NOTCH.toString(), body.getAsJsonObject("identity").get("value").getAsString());
    }

    @Test
    void playerCardUsesTheCompactIdentityInThePath() throws Exception {
        reply(200, "{\"data\": {\"linked\": false, \"user_id\": null}, \"meta\": {}, \"errors\": []}");
        client("/", false).player(NOTCH);
        assertEquals("/api/v1/link/players/minecraft:" + NOTCH, server.takeRequest().getPath());
    }

    @Test
    void menuActionPostsItemAndPayload() throws Exception {
        reply(200, "{\"data\": {\"result\": \"ok\"}, \"meta\": {}, \"errors\": []}");
        client("/", false).menuAction(NOTCH, "shop.buy.vip30", Map.of("confirmed", true, "request_id", "r1"));
        JsonObject body = JsonParser.parseString(server.takeRequest().getBody().readUtf8()).getAsJsonObject();
        assertEquals("shop.buy.vip30", body.get("item_id").getAsString());
        assertTrue(body.getAsJsonObject("payload").get("confirmed").getAsBoolean());
        assertEquals("r1", body.getAsJsonObject("payload").get("request_id").getAsString());
    }

    @Test
    void identityTypeFollowsUuidVersion() {
        UUID offline = UUID.nameUUIDFromBytes("OfflinePlayer:Notch".getBytes());
        assertEquals(UUID.fromString("b50ad385-829d-3141-a216-7e7d7539ba7f"), offline);
        assertEquals("minecraft_offline", Identity.of(offline).get("type"));
        assertEquals("minecraft_offline:" + offline, Identity.compact(offline));
        assertEquals("minecraft", Identity.of(NOTCH).get("type"));
        assertEquals("minecraft:" + NOTCH, Identity.compact(NOTCH));
    }
}
