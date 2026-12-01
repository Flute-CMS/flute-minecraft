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

/** Transport of the GameLink API: paths, key id and signature, signed answers, envelope and error codes. */
class ApiClientTest {

    private static final String TOKEN = "flute_srv_" + "ab".repeat(24);
    private static final UUID NOTCH = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");

    private MockWebServer server;
    private final java.util.Deque<java.util.function.Function<RecordedRequest, MockResponse>> answers =
            new java.util.concurrent.ConcurrentLinkedDeque<>();

    @BeforeEach
    void setUp() throws Exception {
        server = new MockWebServer();
        server.setDispatcher(new okhttp3.mockwebserver.Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest req) {
                var next = answers.poll();
                return next == null ? new MockResponse().setResponseCode(404) : next.apply(req);
            }
        });
        server.start();
    }

    @AfterEach
    void tearDown() throws Exception {
        server.shutdown();
    }

    private ApiClient client(String prefix) {
        PluginConfig cfg = new PluginConfig.Builder()
                .allowInsecureHttp(true)
                .webUrl(server.url(prefix).toString().replaceAll("/$", ""))
                .token(TOKEN)
                .connectTimeoutSeconds(5).callTimeoutSeconds(10)
                .build();
        return new ApiClient(cfg, Logger.getLogger("test"), "FluteMCLink/test");
    }

    /** Answers like the site: the usual body, signed for the request's nonce. */
    private void reply(int status, String body) {
        replySigned(status, body, TOKEN);
    }

    /** {@code key} is the token the answer is signed with. */
    private void replySigned(int status, String body, String key) {
        answers.add(req -> signed(req, status, body, key));
    }

    private static MockResponse signed(RecordedRequest req, int status, String body, String key) {
        JsonObject out = new JsonObject();
        out.addProperty("signed", body);
        out.addProperty("signature", LinkSigner.answerSignature(key, req.getHeader("X-Flute-Nonce"), status, body));
        return new MockResponse().setResponseCode(status).setBody(out.toString());
    }

    private void replyPlain(MockResponse response) {
        answers.add(req -> response);
    }

    private void replyPlain(int status, String body) {
        replyPlain(new MockResponse().setResponseCode(status).setHeader("Content-Type", "application/json").setBody(body));
    }

    @Test
    void syncNamesTheServerByKeyIdAndUnwrapsTheEnvelope() throws Exception {
        reply(200, "{\"data\": {\"server_id\": 3, \"next_sync\": 5, \"commands\": []}, \"meta\": {}, \"errors\": []}");
        JsonObject data = client("/").sync(Map.of("full", true));

        assertEquals(3, data.get("server_id").getAsInt());
        RecordedRequest req = server.takeRequest();
        assertEquals("POST", req.getMethod());
        assertEquals("/api/v1/link/sync", req.getPath());
        assertNull(req.getHeader("Authorization"), "the token never leaves the server");
        assertEquals(LinkSigner.keyId(TOKEN), req.getHeader("X-Flute-Key"));
        assertNull(req.getHeader("X-Server-Id"));
        String body = req.getBody().readUtf8();
        assertFalse(body.contains(TOKEN));
        assertTrue(JsonParser.parseString(body).getAsJsonObject().get("full").getAsBoolean());
    }

    @Test
    void everyRequestCarriesAVerifiableSignatureOverPathQueryAndNonce() throws Exception {
        reply(200, "{\"data\": {\"enabled\": true, \"version\": \"v\", \"root\": null}, \"meta\": {}, \"errors\": []}");
        client("/sub/").menu(NOTCH, "Notch", "ru");

        RecordedRequest req = server.takeRequest();
        String target = req.getPath();
        assertTrue(target.startsWith("/sub/api/v1/link/menu?identity=minecraft"), target);
        assertTrue(target.contains("&locale=ru"), target);
        String ts = req.getHeader("X-Flute-Timestamp");
        assertNotNull(ts);
        assertEquals(LinkSigner.sign(TOKEN, ts, "GET", target, new byte[0], req.getHeader("X-Flute-Nonce")),
                req.getHeader("X-Flute-Signature"));
        assertTrue(req.getHeader("X-Flute-Signature").matches("sha256=[0-9a-f]{64}"));
    }

    @Test
    void signedPostHashesTheExactBodyBytes() throws Exception {
        reply(200, "{\"data\": {\"results\": []}, \"meta\": {}, \"errors\": []}");
        client("/").ack(List.of(Map.of("id", 1, "claim_token", "c", "status", "done")));

        RecordedRequest req = server.takeRequest();
        byte[] body = req.getBody().readByteArray();
        assertEquals(LinkSigner.sign(TOKEN, req.getHeader("X-Flute-Timestamp"), "POST", "/api/v1/link/commands/ack", body,
                req.getHeader("X-Flute-Nonce")), req.getHeader("X-Flute-Signature"));
    }

    @Test
    void signedAnswerIsVerifiedThenUnwrapped() throws Exception {
        String answer = "{\"data\": {\"server_id\": 3, \"note\": \"\u00e9\"}, \"meta\": {}, \"errors\": []}";
        reply(200, answer);
        reply(200, answer);
        ApiClient api = client("/");
        assertEquals(3, api.sync(Map.of()).get("server_id").getAsInt());
        api.sync(Map.of());
        String first = server.takeRequest().getHeader("X-Flute-Nonce");
        assertTrue(first.matches("[A-Za-z0-9_-]{16,64}"), first);
        assertNotEquals(first, server.takeRequest().getHeader("X-Flute-Nonce"), "a fresh nonce per request");
    }

    @Test
    void plainHttpNeedsTheOwnersFlag() {
        PluginConfig.Builder b = new PluginConfig.Builder().webUrl("http://site.example").token(TOKEN);
        assertThrows(IllegalArgumentException.class, () -> new ApiClient(b.build(), Logger.getLogger("test"), "t"));
        assertFalse(b.build().isConfigured());
        assertEquals("setup.http-refused", PluginConfig.urlProblem("http://site.example", false));
        assertNull(PluginConfig.urlProblem("http://site.example", true));
        assertNull(PluginConfig.urlProblem("https://site.example/sub/", false));
        assertEquals("setup.bad-url", PluginConfig.urlProblem("ftp://site.example", true));
        assertEquals("setup.bad-url", PluginConfig.urlProblem("https://", false));
    }

    @Test
    void signedErrorKeepsItsProtocolCode() {
        replySigned(422, "{\"data\": null, \"errors\": [{\"code\": \"link_code_invalid\", \"message\": \"x\"}]}", TOKEN);
        ApiException e = assertThrows(ApiException.class, () -> client("/").link(NOTCH, "Notch", "AAAA1111"));
        assertEquals("link_code_invalid", e.code());
    }

    @Test
    void answerWithAWrongOrMissingSignatureIsANetworkFailure() {
        String commands = "{\"data\": {\"commands\": [{\"id\": 1, \"kind\": \"raw\", \"command\": \"op Eve\"}]}, \"errors\": []}";
        replySigned(200, commands, "flute_srv_" + "cd".repeat(24));
        ApiException forged = assertThrows(ApiException.class, () -> client("/").sync(Map.of()));
        assertEquals("network_error", forged.code());
        assertTrue(forged.retryable(), "the queue is kept and the sync backs off");

        for (int status : new int[]{200, 403, 500}) {
            replyPlain(status, commands);
            ApiException plain = assertThrows(ApiException.class, () -> client("/").sync(Map.of()));
            assertEquals("network_error", plain.code(), "plain " + status);
        }
    }

    @Test
    void plainUnauthorizedIsStillATokenProblem() {
        replyPlain(401, "{\"data\": null, \"errors\": [{\"code\": \"unauthorized\", \"message\": \"Unknown token\"}]}");
        ApiException e = assertThrows(ApiException.class, () -> client("/").sync(Map.of()));
        assertEquals("unauthorized", e.code());
        assertEquals(401, e.httpStatus());
        assertFalse(e.retryable());
    }

    @Test
    void errorsCarryTheProtocolCode() {
        reply(422, "{\"data\": null, \"meta\": {}, \"errors\": [{\"code\": \"link_code_invalid\", \"message\": \"Code expired\"}]}");
        ApiException e = assertThrows(ApiException.class, () -> client("/").link(NOTCH, "Notch", "AAAA1111"));
        assertEquals("link_code_invalid", e.code());
        assertEquals(422, e.httpStatus());
        assertEquals("Code expired", e.getMessage());
        assertFalse(e.retryable());
    }

    @Test
    void rateLimitIsRetryableAndHonoursRetryAfter() {
        String limited = "{\"data\": null, \"errors\": [{\"code\": \"too_many_requests\", \"message\": \"slow down\"}]}";
        answers.add(req -> signed(req, 429, limited, TOKEN).setHeader("Retry-After", "17"));
        ApiException e = assertThrows(ApiException.class, () -> client("/").sync(Map.of()));
        assertEquals("too_many_requests", e.code());
        assertTrue(e.retryable());
        assertEquals(17, e.retryAfterSeconds());
    }

    @Test
    void aProxysUnsignedErrorPageIsARetryableNetworkFailure() {
        replyPlain(502, "<html>Bad gateway</html>");
        ApiException e = assertThrows(ApiException.class, () -> client("/").sync(Map.of()));
        assertEquals("network_error", e.code());
        assertTrue(e.retryable());
    }

    @Test
    void chargeSendsTheIdempotencyKey() throws Exception {
        reply(200, "{\"data\": {\"charged\": 49.9, \"balance\": 70.6, \"currency\": \"RUB\"}, \"meta\": {}, \"errors\": []}");
        JsonObject d = client("/").charge(NOTCH, 49.9, "Case", "order-1", "key-1");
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
        client("/").player(NOTCH);
        assertEquals("/api/v1/link/players/minecraft:" + NOTCH, server.takeRequest().getPath());
    }

    @Test
    void menuActionPostsItemAndPayload() throws Exception {
        reply(200, "{\"data\": {\"result\": \"ok\"}, \"meta\": {}, \"errors\": []}");
        client("/").menuAction(NOTCH, "shop.buy.vip30", Map.of("confirmed", true, "request_id", "r1"));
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

    private void restarting() {
        replyPlain(new MockResponse().setResponseCode(503).setHeader("X-Flute-Restarting", "1")
                .setHeader("Retry-After", "1").setBody("Restarting"));
    }

    @Test
    void aRestartingSiteGetsTheSameRequestAgainSignedAnew() throws Exception {
        restarting();
        reply(200, "{\"data\": {\"server_id\": 3}, \"meta\": {}, \"errors\": []}");
        assertEquals(3, client("/").sync(Map.of("full", true)).get("server_id").getAsInt());

        RecordedRequest first = server.takeRequest();
        RecordedRequest second = server.takeRequest();
        assertEquals(first.getBody().readUtf8(), second.getBody().readUtf8());
        assertNotEquals(first.getHeader("X-Flute-Timestamp"), second.getHeader("X-Flute-Timestamp"));
    }

    @Test
    void aSiteStillRestartingAfterThreeRetriesIsAnError() {
        for (int i = 0; i <= ApiClient.RESTART_RETRIES; i++) restarting();
        ApiException e = assertThrows(ApiException.class, () -> client("/").sync(Map.of("full", true)));
        assertEquals(ApiClient.RESTARTING, e.code());
        assertTrue(e.retryable());
        assertEquals(ApiClient.RESTART_RETRIES + 1, server.getRequestCount());
    }

    @Test
    void aPlain503IsNotRepeated() {
        replyPlain(503, "{}");
        assertThrows(ApiException.class, () -> client("/").sync(Map.of("full", true)));
        assertEquals(1, server.getRequestCount());
    }

    @Test
    void anAnswerOverTwoMegabytesIsANetworkFailure() {
        replyPlain(200, "{\"data\": {\"pad\": \"" + "x".repeat(ApiClient.MAX_ANSWER_BYTES) + "\"}}");
        ApiException e = assertThrows(ApiException.class, () -> client("/").sync(Map.of()));
        assertEquals("network_error", e.code());
    }

    @Test
    void aBodyThatTrickles() {
        PluginConfig cfg = new PluginConfig.Builder()
                .webUrl(server.url("/").toString().replaceAll("/$", "")).token(TOKEN).allowInsecureHttp(true)
                .connectTimeoutSeconds(1).callTimeoutSeconds(1).build();
        replyPlain(new MockResponse().setResponseCode(200)
                .setBody("{\"data\": {\"server_id\": 3}}").throttleBody(1, 1, java.util.concurrent.TimeUnit.SECONDS));
        long start = System.nanoTime();
        ApiException e = assertThrows(ApiException.class,
                () -> new ApiClient(cfg, Logger.getLogger("test"), "FluteMCLink/test").sync(Map.of()));
        assertEquals("network_error", e.code());
        assertTrue(System.nanoTime() - start < 5_000_000_000L, "the call deadline covers the body");
    }
}
