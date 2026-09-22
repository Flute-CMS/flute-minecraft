package com.flutemc.link.api;

import com.flutemc.link.config.PluginConfig;
import com.flutemc.link.util.LinkSigner;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Blocking client for the Flute Game Link API ({@code <site>/api/v1/link}).
 * Call it off the main thread. Every response is the core envelope
 * {@code {data, meta, errors}}; methods return {@code data} or throw
 * {@link ApiException} carrying the protocol error code.
 */
public final class ApiClient {

    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final String BASE = "/api/v1/link";

    private final PluginConfig config;
    private final HttpUrl baseUrl;
    private final OkHttpClient http;
    private final Gson gson = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();
    private final Logger log;
    private final String userAgent;

    public ApiClient(PluginConfig config, Logger log, String userAgent) {
        this.config = config;
        this.log = log;
        this.userAgent = userAgent;
        HttpUrl url = HttpUrl.parse(config.webUrl());
        if (url == null) throw new IllegalArgumentException("web-url is not a valid http(s) URL: " + config.webUrl());
        this.baseUrl = url;
        this.http = new OkHttpClient.Builder()
                .connectTimeout(Duration.ofSeconds(config.connectTimeoutSeconds()))
                .readTimeout(Duration.ofSeconds(config.readTimeoutSeconds()))
                .callTimeout(Duration.ofSeconds(config.callTimeoutSeconds()))
                .build();
    }

    // ---- endpoints -------------------------------------------------------

    public JsonObject sync(Map<String, Object> body) {
        return object(call("POST", "/sync", Map.of(), body, Map.of()));
    }

    public JsonObject ack(List<Map<String, Object>> acks) {
        return object(call("POST", "/commands/ack", Map.of(), Map.of("acks", acks), Map.of()));
    }

    public int events(List<Map<String, Object>> events) {
        JsonObject data = object(call("POST", "/events", Map.of(), Map.of("events", events), Map.of()));
        return data.has("accepted") ? data.get("accepted").getAsInt() : 0;
    }

    public JsonObject link(UUID uuid, String name, String code) {
        return object(call("POST", "/accounts/link", Map.of(),
                Map.of("identity", Identity.of(uuid), "name", name, "code", code), Map.of()));
    }

    public JsonObject loginUrl(UUID uuid) {
        return object(call("POST", "/accounts/login-url", Map.of(), Map.of("identity", Identity.of(uuid)), Map.of()));
    }

    public JsonObject player(UUID uuid) {
        return object(call("GET", "/players/" + Identity.compact(uuid), Map.of(), null, Map.of()));
    }

    public JsonObject menu(UUID uuid, String name, String locale) {
        Map<String, String> query = new LinkedHashMap<>();
        query.put("identity", Identity.compact(uuid));
        if (locale != null && !locale.isBlank()) query.put("locale", locale);
        if (name != null) query.put("name", name);
        return object(call("GET", "/menu", query, null, Map.of()));
    }

    public JsonObject menuAction(UUID uuid, String itemId, Map<String, Object> payload) {
        return object(call("POST", "/menu/action", Map.of(),
                Map.of("identity", Identity.of(uuid), "item_id", itemId, "payload", payload), Map.of()));
    }

    public JsonObject charge(UUID uuid, double amount, String reason, String reference, String idempotencyKey) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("identity", Identity.of(uuid));
        body.put("amount", amount);
        body.put("reason", reason);
        if (reference != null) body.put("reference", reference);
        return object(call("POST", "/balance/charge", Map.of(), body, Map.of("Idempotency-Key", idempotencyKey)));
    }

    public void shutdown() {
        http.dispatcher().executorService().shutdown();
        http.connectionPool().evictAll();
    }

    public Gson gson() { return gson; }

    // ---- transport -------------------------------------------------------

    JsonElement call(String method, String route, Map<String, String> query, Object body, Map<String, String> headers) {
        HttpUrl.Builder ub = baseUrl.newBuilder();
        for (String seg : (BASE + route).substring(1).split("/")) ub.addPathSegment(seg);
        query.forEach(ub::addQueryParameter);
        HttpUrl url = ub.build();

        byte[] raw = body == null ? new byte[0] : gson.toJson(body).getBytes(StandardCharsets.UTF_8);
        Request.Builder rb = new Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Authorization", "Bearer " + config.token())
                .header("Accept", "application/json")
                .method(method, body == null ? null : RequestBody.create(raw, JSON));
        headers.forEach(rb::header);

        if (config.signRequests()) {
            String target = url.encodedPath() + (url.encodedQuery() == null ? "" : "?" + url.encodedQuery());
            String ts = LinkSigner.nextTimestamp();
            rb.header("X-Flute-Timestamp", ts);
            rb.header("X-Flute-Signature", LinkSigner.sign(config.token(), ts, method, target, raw));
        }
        if (config.debug()) log.info("-> " + method + " " + url.encodedPath()
                + (body == null ? "" : " " + new String(raw, StandardCharsets.UTF_8)));

        try (Response resp = http.newCall(rb.build()).execute()) {
            String text = resp.body() == null ? "" : resp.body().string();
            if (config.debug()) log.info("<- " + resp.code() + " " + text);
            return unwrap(resp.code(), text, resp.header("Retry-After"));
        } catch (IOException e) {
            throw new ApiException(method + " " + route + " failed: " + e.getMessage(), e);
        }
    }

    static JsonElement unwrap(int status, String text, String retryAfter) {
        JsonObject envelope = null;
        try {
            JsonElement parsed = JsonParser.parseString(text);
            if (parsed.isJsonObject()) envelope = parsed.getAsJsonObject();
        } catch (RuntimeException ignored) {
            // not JSON — handled below
        }
        if (status >= 200 && status < 300 && envelope != null) {
            JsonElement data = envelope.get("data");
            return data == null ? new JsonObject() : data;
        }
        String code = status >= 500 ? "server_error" : "http_" + status;
        String message = "HTTP " + status;
        JsonArray errors = envelope != null && envelope.get("errors") instanceof JsonArray a ? a : null;
        if (errors != null && !errors.isEmpty() && errors.get(0).isJsonObject()) {
            JsonObject err = errors.get(0).getAsJsonObject();
            if (err.has("code")) code = err.get("code").getAsString();
            if (err.has("message") && !err.get("message").isJsonNull()) message = err.get("message").getAsString();
        }
        long wait = 0;
        try {
            if (retryAfter != null) wait = Long.parseLong(retryAfter.trim());
        } catch (NumberFormatException ignored) {
            // HTTP-date form — fall back to our own backoff
        }
        throw new ApiException(status, code, message, wait);
    }

    private static JsonObject object(JsonElement e) {
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
    }
}
