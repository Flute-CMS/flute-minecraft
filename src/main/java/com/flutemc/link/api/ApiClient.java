package com.flutemc.link.api;

import com.flutemc.link.api.dto.BanReport;
import com.flutemc.link.api.dto.EventRequest;
import com.flutemc.link.api.dto.LinkRequest;
import com.flutemc.link.api.dto.LinkResponse;
import com.flutemc.link.api.dto.LoginLinkResponse;
import com.flutemc.link.api.dto.ReportRequest;
import com.flutemc.link.api.dto.SyncRequest;
import com.flutemc.link.api.dto.SyncResponse;
import com.flutemc.link.config.ApiPaths;
import com.flutemc.link.config.PluginConfig;
import com.flutemc.link.util.HmacSigner;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

import java.io.IOException;
import java.time.Duration;
import java.util.Collections;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Thin HTTP wrapper around every CMS endpoint. Paths are resolved through
 * {@link ApiPaths} so operators can re-map them without touching code.
 */
public final class ApiClient {

    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");

    private final PluginConfig config;
    private final ApiPaths paths;
    private final OkHttpClient http;
    private final Gson gson;
    private final Logger log;
    private final String userAgent;

    public ApiClient(PluginConfig config, Logger log, String userAgent) {
        this.config = config;
        this.paths = config.apiPaths();
        this.log = log;
        this.userAgent = userAgent;
        this.gson = new GsonBuilder().disableHtmlEscaping().create();
        this.http = new OkHttpClient.Builder()
                .connectTimeout(Duration.ofSeconds(config.connectTimeoutSeconds()))
                .readTimeout(Duration.ofSeconds(config.readTimeoutSeconds()))
                .callTimeout(Duration.ofSeconds(config.callTimeoutSeconds()))
                .retryOnConnectionFailure(true)
                .build();
    }

    public SyncResponse sync(SyncRequest request) {
        String body = gson.toJson(request);
        try (Response resp = post(paths.sync(config.serverId()), body)) {
            return parse(resp, SyncResponse.class);
        } catch (IOException e) {
            throw new ApiException("sync I/O failure: " + e.getMessage(), e);
        }
    }

    public void reportExecuted(ReportRequest request) {
        String body = gson.toJson(request);
        try (Response resp = post(paths.commandsExecuted(config.serverId()), body)) {
            ensureOk(resp, "reportExecuted");
        } catch (IOException e) {
            throw new ApiException("reportExecuted I/O failure: " + e.getMessage(), e);
        }
    }

    public LinkResponse link(LinkRequest request) {
        String body = gson.toJson(request);
        try (Response resp = post(paths.link(config.serverId()), body)) {
            return parse(resp, LinkResponse.class);
        } catch (IOException e) {
            throw new ApiException("link I/O failure: " + e.getMessage(), e);
        }
    }

    public LoginLinkResponse loginLink(String uuid, String name) {
        String body = gson.toJson(Map.of("uuid", uuid, "name", name));
        try (Response resp = post(paths.loginLink(config.serverId()), body)) {
            return parse(resp, LoginLinkResponse.class);
        } catch (IOException e) {
            throw new ApiException("loginLink I/O failure: " + e.getMessage(), e);
        }
    }

    public void reportBan(BanReport report) {
        String body = gson.toJson(report);
        try (Response resp = post(paths.ban(config.serverId()), body)) {
            ensureOk(resp, "reportBan");
        } catch (IOException e) {
            throw new ApiException("reportBan I/O failure: " + e.getMessage(), e);
        }
    }

    public void sendEvent(EventRequest event) {
        String body = gson.toJson(event);
        try (Response resp = post(paths.event(config.serverId()), body)) {
            ensureOk(resp, "sendEvent");
        } catch (IOException e) {
            throw new ApiException("sendEvent I/O failure: " + e.getMessage(), e);
        }
    }

    public boolean ping() {
        SyncRequest probe = new SyncRequest(
                config.serverId(), 0, 0, 20.0, 0, 0, 0L, false,
                Collections.emptyList(), "ping", "ping"
        );
        try (Response resp = post(paths.sync(config.serverId()), gson.toJson(probe))) {
            if (config.debug()) log.info("[FluteMCLink] ping -> " + resp.code());
            return resp.isSuccessful();
        } catch (IOException e) {
            if (config.debug()) log.log(Level.WARNING, "[FluteMCLink] ping failed", e);
            return false;
        }
    }

    public void shutdown() {
        http.dispatcher().executorService().shutdown();
        http.connectionPool().evictAll();
    }

    private Response post(String path, String body) throws IOException {
        Request.Builder rb = new Request.Builder()
                .url(config.webUrl() + path)
                .header("User-Agent", userAgent)
                .header("X-Server-Token", config.token())
                .header("X-Server-Id", String.valueOf(config.serverId()))
                .header("Accept", "application/json")
                .post(RequestBody.create(body, JSON));

        if (config.hmacEnabled()) {
            rb.header("X-Server-Signature", HmacSigner.sign(body, config.token()));
        }

        if (config.debug()) {
            log.info("[FluteMCLink] POST " + path + " body=" + body);
        }
        return http.newCall(rb.build()).execute();
    }

    private <T> T parse(Response resp, Class<T> type) throws IOException {
        ensureOk(resp, resp.request().url().encodedPath());
        ResponseBody body = resp.body();
        if (body == null) throw new ApiException("empty response body");
        String text = body.string();
        if (config.debug()) log.info("[FluteMCLink] <- " + text);
        try {
            return gson.fromJson(text, type);
        } catch (RuntimeException e) {
            throw new ApiException("bad JSON: " + e.getMessage(), e);
        }
    }

    private static void ensureOk(Response resp, String op) {
        if (!resp.isSuccessful()) {
            throw new ApiException(op + " -> HTTP " + resp.code(), resp.code());
        }
    }
}
