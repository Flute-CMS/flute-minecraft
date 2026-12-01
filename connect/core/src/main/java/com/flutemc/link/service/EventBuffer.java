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
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

/**
 * Collects game events and posts them in batches of ≤ 100 to {@code /link/events}
 * (PROTOCOL.md §6). {@link #flush} runs on an async timer.
 */
public final class EventBuffer {

    static final int BATCH = 100;
    static final int MAX_BUFFERED = 1000;

    private final List<Map<String, Object>> buffer = new ArrayList<>();
    private final String run = String.format("%012x", new java.security.SecureRandom().nextLong() & 0xFFFFFFFFFFFFL);
    private final AtomicLong counter = new AtomicLong();
    private final Logger log;
    private final AuthGate gate;

    public EventBuffer(Logger log, AuthGate gate) {
        this.log = log;
        this.gate = gate;
    }

    /**
     * @param uuid null → sent without identity; a player still waiting for the auth plugin → dropped
     */
    public void add(String type, UUID uuid, String name, Map<String, Object> data) {
        if (gate.isPending(uuid)) return;
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("type", type);
        e.put("id", run + "-" + counter.incrementAndGet());   // once, here: a resent batch keeps it
        e.put("at", System.currentTimeMillis() / 1000L);
        if (uuid != null) e.put("identity", Identity.of(uuid));
        if (name != null) e.put("name", name);
        e.put("data", data == null ? Map.of() : data);
        synchronized (buffer) {
            if (buffer.size() >= MAX_BUFFERED) buffer.remove(0);   // site unreachable for long: keep the newest
            buffer.add(e);
        }
    }

    /** The identity to put inside an event's data (an attacker, an admin), or null when the site may not see it. */
    public Map<String, String> identity(UUID uuid) {
        return uuid == null || gate.isPending(uuid) ? null : Identity.of(uuid);
    }

    List<Map<String, Object>> pending() {
        synchronized (buffer) { return new ArrayList<>(buffer); }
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
                if (e.retryable() || e.httpStatus() == 401) return;   // keep them for the next tick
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
