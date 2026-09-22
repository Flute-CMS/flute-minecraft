package com.flutemc.link.service;

import com.flutemc.link.api.ApiClient;
import com.flutemc.link.api.ApiException;
import com.flutemc.link.api.Identity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Collects game events and posts them in batches of ≤ 100 to {@code /link/events}
 * (PROTOCOL.md §6). {@link #flush} runs on an async timer.
 */
public final class EventBuffer {

    static final int BATCH = 100;
    static final int MAX_BUFFERED = 1000;

    private final List<Map<String, Object>> buffer = new ArrayList<>();
    private final Logger log;

    public EventBuffer(Logger log) {
        this.log = log;
    }

    /**
     * @param uuid null or an unsupported (offline-mode) id → sent without identity
     */
    public void add(String type, UUID uuid, String name, Map<String, Object> data) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("type", type);
        e.put("at", System.currentTimeMillis() / 1000L);
        if (Identity.isSupported(uuid)) e.put("identity", Identity.of(uuid));
        if (name != null) e.put("name", name);
        e.put("data", data == null ? Map.of() : data);
        synchronized (buffer) {
            if (buffer.size() >= MAX_BUFFERED) buffer.remove(0);   // site unreachable for long: keep the newest
            buffer.add(e);
        }
    }

    public int size() {
        synchronized (buffer) { return buffer.size(); }
    }

    public void flush(ApiClient api) {
        while (true) {
            List<Map<String, Object>> batch;
            synchronized (buffer) {
                if (buffer.isEmpty()) return;
                batch = new ArrayList<>(buffer.subList(0, Math.min(BATCH, buffer.size())));
            }
            try {
                api.events(batch);
            } catch (ApiException e) {
                if (e.retryable()) return;   // keep them for the next tick
                log.warning("site refused " + batch.size() + " event(s): " + e.code());
            }
            synchronized (buffer) {
                Set<Map<String, Object>> sent = Collections.newSetFromMap(new IdentityHashMap<>());
                sent.addAll(batch);
                buffer.removeIf(sent::contains);
            }
        }
    }
}
