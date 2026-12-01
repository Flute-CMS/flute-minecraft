package com.flutemc.link.api;

import com.flutemc.link.config.PluginConfig;
import com.flutemc.link.util.LinkSigner;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

/**
 * Blocking client for the Flute GameLink API ({@code <site>/api/v1/link}).
 * Call it off the main thread. Every response is the core envelope
 * {@code {data, meta, errors}}; methods return {@code data} or throw
 * {@link ApiException} carrying the protocol error code.
 */
public final class ApiClient {

    private static final String BASE = "/api/v1/link";
    static final String RESTARTING = "site_restarting";
    static final int RESTART_RETRIES = 3;
    static final int MAX_ANSWER_BYTES = 2 * 1024 * 1024;

    private final PluginConfig config;
    private final String baseUrl;
    private final ExecutorService executor;
    private final HttpClient http;
    private final Gson gson = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();
    private final Logger log;
    private final String userAgent;

    public ApiClient(PluginConfig config, Logger log, String userAgent) {
        this.config = config;
        this.log = log;
        this.userAgent = userAgent;
        this.baseUrl = config.webUrl();
        if (PluginConfig.urlProblem(baseUrl, config.allowInsecureHttp()) != null) {
            throw new IllegalArgumentException("web-url must be https:// (http:// only with allow-insecure-http): " + baseUrl);
        }
        this.executor = Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "FluteMCLink-http");
            t.setDaemon(true);
            return t;
        });
        // HTTP/1.1: on plain http the client would otherwise try an h2c upgrade the site does not expect
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(config.connectTimeoutSeconds()))
                .executor(executor)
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
        executor.shutdown();
    }

    public Gson gson() { return gson; }

    // ---- transport -------------------------------------------------------

    /** A 503 the site marks as a restart ran nothing, so the same request is sent again, signed anew. */
    JsonElement call(String method, String route, Map<String, String> query, Object body, Map<String, String> headers) {
        for (int attempt = 1; ; attempt++) {
            try {
                return send(method, route, query, body, headers);
            } catch (ApiException e) {
                if (!RESTARTING.equals(e.code()) || attempt > RESTART_RETRIES) throw e;
                sleepSeconds(Math.min(5, Math.max(1, e.retryAfterSeconds())));
            }
        }
    }

    private static void sleepSeconds(long seconds) {
        try {
            Thread.sleep(seconds * 1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(RESTARTING, e);
        }
    }

    private JsonElement send(String method, String route, Map<String, String> query, Object body, Map<String, String> headers) {
        URI url = URI.create(baseUrl + target(route, query));
        byte[] raw = body == null ? new byte[0] : gson.toJson(body).getBytes(StandardCharsets.UTF_8);
        HttpRequest.Builder rb = HttpRequest.newBuilder(url)
                .timeout(Duration.ofSeconds(config.callTimeoutSeconds()))
                .header("User-Agent", userAgent)
                .header("Accept", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofByteArray(raw));
        if (body != null) rb.header("Content-Type", "application/json; charset=utf-8");
        headers.forEach(rb::header);

        // The token never leaves the server: the key id names it, the signature proves it is held. A bearer would hand
        // whoever reads the request the key answers are signed with.
        String nonce = LinkSigner.nonce();
        String target = url.getRawPath() + (url.getRawQuery() == null ? "" : "?" + url.getRawQuery());
        String ts = LinkSigner.nextTimestamp();
        rb.header("X-Flute-Key", LinkSigner.keyId(config.token()));
        rb.header("X-Flute-Timestamp", ts);
        rb.header("X-Flute-Nonce", nonce);
        rb.header("X-Flute-Signature", LinkSigner.sign(config.token(), ts, method, target, raw, nonce));
        if (config.debug()) log.info("-> " + method + " " + url.getRawPath()
                + (body == null ? "" : " " + new String(raw, StandardCharsets.UTF_8)));

        try {
            Answer resp = exchange(rb.build());
            String text = resp.text();
            int status = resp.status();
            String retryAfter = resp.headers().firstValue("Retry-After").orElse(null);
            if (config.debug()) log.info("<- " + status + " " + text);
            if (status == 503 && "1".equals(resp.headers().firstValue("X-Flute-Restarting").orElse(null))) {
                throw new ApiException(503, RESTARTING, "the site is restarting", seconds(retryAfter));
            }
            text = verified(config.token(), nonce, status, text);
            return unwrap(status, text, retryAfter);
        } catch (IOException e) {
            throw new ApiException(method + " " + route + " failed: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(method + " " + route + " interrupted", e);
        }
    }

    private record Answer(int status, java.net.http.HttpHeaders headers, String text) {}

    /** The whole exchange, body included, within {@code http.call-timeout}; an answer over 2 MB is refused. */
    private Answer exchange(HttpRequest request) throws IOException, InterruptedException {
        AtomicReference<InputStream> open = new AtomicReference<>();
        CompletableFuture<Answer> call = http.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream())
                .thenApplyAsync(resp -> {
                    open.set(resp.body());
                    try (InputStream in = resp.body()) {
                        return new Answer(resp.statusCode(), resp.headers(), new String(readCapped(in), StandardCharsets.UTF_8));
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                }, executor);
        try {
            return call.get(config.callTimeoutSeconds(), TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            call.cancel(true);
            InputStream in = open.get();
            if (in != null) in.close();
            throw new IOException("no complete answer within " + config.callTimeoutSeconds() + " s");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() instanceof java.io.UncheckedIOException u ? u.getCause() : e.getCause();
            throw cause instanceof IOException io ? io : new IOException(cause);
        }
    }

    static byte[] readCapped(InputStream in) throws IOException {
        byte[] body = in.readNBytes(MAX_ANSWER_BYTES + 1);
        if (body.length > MAX_ANSWER_BYTES) throw new IOException("answer over " + MAX_ANSWER_BYTES + " bytes");
        return body;
    }

    /** Path and query under the site URL, percent-encoded the same way every time: the signature covers it byte for byte. */
    static String target(String route, Map<String, String> query) {
        StringBuilder out = new StringBuilder();
        for (String segment : (BASE + route).substring(1).split("/")) out.append('/').append(encode(segment));
        String sep = "?";
        for (Map.Entry<String, String> q : query.entrySet()) {
            out.append(sep).append(encode(q.getKey())).append('=').append(encode(q.getValue()));
            sep = "&";
        }
        return out.toString();
    }

    private static String encode(String s) {
        StringBuilder out = new StringBuilder();
        for (byte b : s.getBytes(StandardCharsets.UTF_8)) {
            char c = (char) (b & 0xff);
            if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || "-._~:".indexOf(c) >= 0) out.append(c);
            else out.append('%').append(String.format("%02X", b & 0xff));
        }
        return out.toString();
    }

    /**
     * The body the site signed. Anything else is treated as not having heard from the site at all —
     * except a bare 401: the site signs nothing for a token it does not know.
     */
    static String verified(String token, String nonce, int status, String text) throws IOException {
        try {
            JsonObject o = JsonParser.parseString(text).getAsJsonObject();
            if (o.has("signed")) {
                String signed = o.get("signed").getAsString();
                if (LinkSigner.answerIsSigned(token, nonce, status, signed, o.get("signature").getAsString())) return signed;
                throw new IOException("answer with a wrong signature");
            }
        } catch (RuntimeException e) {
            // unreadable — same as unsigned
        }
        if (status == 401) return text;
        throw new IOException("unsigned answer (the site is older than signed answers, or it is not the site)");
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
        throw new ApiException(status, code, message, seconds(retryAfter));
    }

    private static long seconds(String retryAfter) {
        try {
            return retryAfter == null ? 0 : Long.parseLong(retryAfter.trim());
        } catch (NumberFormatException ignored) {
            return 0;   // HTTP-date form: fall back to our own backoff
        }
    }

    private static JsonObject object(JsonElement e) {
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
    }
}
