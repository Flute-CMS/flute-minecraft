package com.flutemc.link.queue;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Local side of the delivery contract (PROTOCOL.md §4.1):
 * <ul>
 *   <li>commands waiting for their {@code delay}. A site command whose player is away is acked
 *       {@code deferred} and dropped — the site stays the source of truth and re-delivers it after
 *       the join (the join triggers an early sync), so a command cancelled on the site never runs.
 *       Only local {@code FluteLinkAPI} commands (negative ids) wait here for their player;</li>
 *   <li>ids executed in the last 24 h — a re-delivered id is acked {@code done}
 *       without running again;</li>
 *   <li>acks not yet accepted by the site (sent with the next sync).</li>
 * </ul>
 * Everything is persisted to one JSON file so a restart loses nothing. Thread-safe.
 */
public final class CommandQueue {

    public static final long DEDUPE_MILLIS = 24L * 60 * 60 * 1000;
    /**
     * {@code retry_in} of a deferred ack for a command without {@code require_online}: the site cannot
     * see that its action needs the player, so hold it a while instead of re-offering it every sync.
     * A {@code require_online} command gets no hint — the site gates it by the player list itself and
     * must re-deliver it at the join-triggered sync.
     */
    public static final int DEFER_RETRY_SECONDS = 60;
    public static final String PLAYER_OFFLINE = "player_offline";

    /** Ack as sent on the wire. {@code retry_in} only for {@code deferred}. */
    public record Ack(long id, String claim_token, String status, String reason, Integer retry_in) {
        public Map<String, Object> toWire() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("claim_token", claim_token);
            m.put("status", status);
            if (reason != null) m.put("reason", reason);
            if (retry_in != null) m.put("retry_in", retry_in);
            return m;
        }
    }

    private static final class State {
        List<LinkCommand> pending = new ArrayList<>();
        Map<Long, Long> executed = new LinkedHashMap<>();
        List<Ack> acks = new ArrayList<>();
    }

    private final LinkedHashMap<Long, LinkCommand> pending = new LinkedHashMap<>();
    private final LinkedHashMap<Long, Long> executed = new LinkedHashMap<>();
    private final LinkedHashMap<Long, Ack> acks = new LinkedHashMap<>();
    private final int maxSize;
    private final Path file;
    private final Logger log;
    private final Gson gson = new GsonBuilder().create();

    /** @param file null disables persistence */
    public CommandQueue(int maxSize, Path file, Logger log) {
        this.maxSize = maxSize;
        this.file = file;
        this.log = log;
    }

    /** @return true when the command is new and was queued. */
    public synchronized boolean offer(LinkCommand c, long now) {
        if (c.fromSite() && executed.containsKey(c.id)) {
            // Re-delivery of something we already ran (ack lost or stale claim): confirm, never re-run.
            ack(c, "done", null);
            return false;
        }
        LinkCommand known = pending.get(c.id);
        if (known != null) {
            known.claimToken = c.claimToken;   // the site re-claimed it; only the newest token counts
            return false;
        }
        if (pending.size() >= maxSize) {
            log.warning("queue is full (" + maxSize + "), leaving command #" + c.id + " to the site");
            return false;
        }
        pending.put(c.id, c);
        return true;
    }

    /**
     * Removes and returns up to {@code max} commands ready to run now. Expired ones are
     * acked {@code failed: expired}; online-only site commands whose player is away are acked
     * {@code deferred} and dropped (the site re-delivers them); local ones stay queued until
     * {@code isOnline} says otherwise.
     */
    public synchronized List<LinkCommand> takeReady(long now, int max, Predicate<LinkCommand> isOnline) {
        List<LinkCommand> out = new ArrayList<>();
        Iterator<LinkCommand> it = pending.values().iterator();
        while (it.hasNext() && out.size() < max) {
            LinkCommand c = it.next();
            if (c.expiresAt > 0 && now > c.expiresAt) {
                it.remove();
                ack(c, "failed", "expired");
                continue;
            }
            if (c.notBefore > now) continue;
            if (c.requireOnline && !isOnline.test(c)) {
                if (c.fromSite()) {
                    it.remove();
                    ack(c, "deferred", PLAYER_OFFLINE);
                } else {
                    c.waitingForJoin = true;
                }
                continue;
            }
            it.remove();
            out.add(c);
        }
        return out;
    }

    /** Records the outcome of an executed command: {@code done} or {@code failed}. */
    public synchronized void complete(LinkCommand c, boolean ok, String reason, long now) {
        if (ok && c.fromSite()) executed.put(c.id, now);
        ack(c, ok ? "done" : "failed", ok ? null : reason);
    }

    /**
     * The action needs its player and they are away: tell the site {@code deferred} (it re-delivers
     * later). Only a local command is kept here until the join.
     */
    public synchronized void defer(LinkCommand c) {
        defer(c, PLAYER_OFFLINE, null, System.currentTimeMillis());
    }

    /**
     * The action cannot run yet for {@code reason}. A {@code retryIn} hint is passed to the site as is: the
     * player is online (dead, inventory full), so the site would otherwise re-offer it with every sync.
     */
    public synchronized void defer(LinkCommand c, String reason, Integer retryIn, long now) {
        if (c.fromSite()) {
            acks.put(c.id, new Ack(c.id, c.claimToken, "deferred", reason,
                    retryIn != null ? retryIn : c.requireOnline ? null : DEFER_RETRY_SECONDS));
            return;
        }
        if (PLAYER_OFFLINE.equals(reason)) {
            c.requireOnline = true;
            c.waitingForJoin = true;
        } else {
            c.notBefore = now + (retryIn == null ? DEFER_RETRY_SECONDS : retryIn) * 1000L;
        }
        pending.putIfAbsent(c.id, c);
    }

    private void ack(LinkCommand c, String status, String reason) {
        if (!c.fromSite()) return;
        acks.put(c.id, new Ack(c.id, c.claimToken, status, reason,
                "deferred".equals(status) && !c.requireOnline ? DEFER_RETRY_SECONDS : null));
    }

    /** Acks waiting to be sent (oldest first). */
    public synchronized List<Ack> pendingAcks(int max) {
        return acks.values().stream().limit(max).toList();
    }

    /** Drops acks the site has received — unless a newer ack for the same id replaced them meanwhile. */
    public synchronized void confirmAcks(List<Ack> sent) {
        for (Ack a : sent) acks.remove(a.id(), a);
    }

    public synchronized int size() { return pending.size(); }

    public synchronized int waitingForJoin() {
        return (int) pending.values().stream().filter(LinkCommand::waitingForJoin).count();
    }

    public synchronized boolean wasExecuted(long id) { return executed.containsKey(id); }

    public synchronized void prune(long now) {
        executed.values().removeIf(at -> now - at > DEDUPE_MILLIS);
    }

    public synchronized void load() {
        if (file == null || !Files.exists(file)) return;
        try {
            State s = gson.fromJson(Files.readString(file, StandardCharsets.UTF_8), State.class);
            if (s == null) return;
            if (s.pending != null) s.pending.forEach(c -> {
                // A site command parked by an older version for its player: its claim went back to
                // the site with the deferred ack, which re-delivers it if it is still wanted.
                if (!(c.fromSite() && c.waitingForJoin)) pending.putIfAbsent(c.id, c);
            });
            if (s.executed != null) executed.putAll(s.executed);
            if (s.acks != null) s.acks.forEach(a -> acks.put(a.id(), a));
            prune(System.currentTimeMillis());
            if (!pending.isEmpty() || !acks.isEmpty()) {
                log.info("restored " + pending.size() + " queued command(s) and "
                        + acks.size() + " unsent ack(s)");
            }
        } catch (IOException | RuntimeException e) {
            log.log(Level.WARNING, "failed to load queue state", e);
        }
    }

    public synchronized void save() {
        if (file == null) return;
        State s = new State();
        s.pending = new ArrayList<>(pending.values());
        s.executed = new LinkedHashMap<>(executed);
        s.acks = new ArrayList<>(acks.values());
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, gson.toJson(s), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.log(Level.WARNING, "failed to persist queue", e);
        }
    }
}
