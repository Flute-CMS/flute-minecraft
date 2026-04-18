package com.flutemc.link.api;

import com.flutemc.link.api.dto.LinkRequest;
import com.flutemc.link.api.dto.LinkResponse;
import com.flutemc.link.api.dto.ReportRequest;
import com.flutemc.link.api.dto.SyncRequest;
import com.flutemc.link.api.dto.SyncResponse;
import com.flutemc.link.config.PluginConfig;
import com.flutemc.link.util.HmacSigner;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end checks of {@link ApiClient} against a local mock HTTP server —
 * verifies URL, headers, HMAC signature and JSON shape of every outbound call.
 */
class ApiClientTest {

    private MockWebServer server;
    private ApiClient api;
    private static final String TOKEN = "test-token-1234567890";

    @BeforeEach
    void setUp() throws Exception {
        server = new MockWebServer();
        server.start();

        PluginConfig cfg = new PluginConfig.Builder()
                .webUrl(server.url("").toString().replaceAll("/$", ""))
                .token(TOKEN)
                .serverId(7)
                .hmacEnabled(true)
                .connectTimeoutSeconds(5)
                .readTimeoutSeconds(5)
                .callTimeoutSeconds(10)
                .build();
        api = new ApiClient(cfg, Logger.getLogger("ApiClientTest"), "FluteMCLink/test");
    }

    @AfterEach
    void tearDown() throws Exception {
        api.shutdown();
        server.shutdown();
    }

    @Test
    void syncSendsSignedPostAndParsesResponse() throws Exception {
        server.enqueue(new MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""
                        {
                          "status": "ok",
                          "timestamp": 1710000000,
                          "commands": [
                            { "id": 42, "command": "say hello" }
                          ]
                        }
                        """));

        SyncRequest req = new SyncRequest(
                7, 1, 100, 20.0, 512, 2048, 3600L, true,
                Collections.emptyList(), "1.0.0", "TestPaper/1.20.6");
        SyncResponse resp = api.sync(req);

        assertTrue(resp.isOk());
        assertEquals(1, resp.commands().size());
        assertEquals(42, resp.commands().get(0).id());

        RecordedRequest rr = server.takeRequest(5, TimeUnit.SECONDS);
        assertNotNull(rr);
        assertEquals("POST", rr.getMethod());
        assertEquals("/api/minecraft/servers/7/sync", rr.getPath());
        assertEquals(TOKEN, rr.getHeader("X-Server-Token"));
        assertEquals("7", rr.getHeader("X-Server-Id"));

        String body = rr.getBody().readUtf8();
        String expectedSig = HmacSigner.sign(body, TOKEN);
        assertEquals(expectedSig, rr.getHeader("X-Server-Signature"),
                "HMAC signature must match hex(hmac_sha256(body, token))");
    }

    @Test
    void nonSuccessfulHttpStatusThrowsApiException() {
        server.enqueue(new MockResponse().setResponseCode(401).setBody("no"));
        SyncRequest req = new SyncRequest(7, 0, 0, 20.0, 0, 0, 0L, false,
                Collections.emptyList(), "1.0.0", "x");
        ApiException e = assertThrows(ApiException.class, () -> api.sync(req));
        assertEquals(401, e.httpCode());
    }

    @Test
    void reportExecutedPostsItems() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(200).setBody("{}"));
        api.reportExecuted(new ReportRequest(List.of(
                ReportRequest.Item.executed(1),
                ReportRequest.Item.failed(2, "player_offline"))));

        RecordedRequest rr = server.takeRequest(5, TimeUnit.SECONDS);
        assertNotNull(rr);
        assertEquals("/api/minecraft/servers/7/commands/executed", rr.getPath());
        String body = rr.getBody().readUtf8();
        assertTrue(body.contains("\"id\":1"));
        assertTrue(body.contains("\"status\":\"executed\""));
        assertTrue(body.contains("\"reason\":\"player_offline\""));
    }

    @Test
    void linkReturnsWebsiteUser() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(200).setBody("""
                { "status": "ok", "website_user": "Steve42" }
                """));
        LinkResponse resp = api.link(new LinkRequest("uuid", "Steve", "CODE-1234"));
        assertTrue(resp.isOk());
        assertEquals("Steve42", resp.websiteUser());

        RecordedRequest rr = server.takeRequest(5, TimeUnit.SECONDS);
        assertEquals("/api/minecraft/servers/7/link", rr.getPath());
    }

    @Test
    void pingReturnsTrueForSuccessfulProbe() {
        server.enqueue(new MockResponse().setResponseCode(200).setBody("""
                {"status":"ok"}"""));
        assertTrue(api.ping());
    }

    @Test
    void pingReturnsFalseForFailedProbe() {
        server.enqueue(new MockResponse().setResponseCode(500));
        assertFalse(api.ping());
    }
}
