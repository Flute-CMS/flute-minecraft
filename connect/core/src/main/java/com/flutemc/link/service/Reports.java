package com.flutemc.link.service;

import com.flutemc.link.config.PluginConfig.ReportSettings;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * A player's report on another player ({@code chat.report}). The last chat lines of every player are kept in memory
 * only and leave the server only as the context of a report about that player. How often a player may report is
 * limited here, before anything reaches the site. Thread-safe: chat arrives off the main thread, Folia clicks in
 * each player's region.
 */
public final class Reports {

    static final int MAX_LINE = 200;

    /** An online player who is not a bot and whom the reporter can see (not vanished). */
    public record Online(UUID id, String name) {}

    public enum Status { SENT, SAME_TARGET, TOO_MANY, GONE, REFUSED }

    /** {@code waitSeconds}: how long until the limit lets the reporter through, for {@code SAME_TARGET} and {@code TOO_MANY}. */
    public record Result(Status status, long waitSeconds) {}

    private record Line(long at, String text) {}

    private record Sent(UUID target, long at) {}

    private final ReportSettings settings;
    private final EventBuffer events;
    private final Function<UUID, List<Online>> online;
    private final LongSupplier clock;
    private final Map<UUID, Deque<Line>> chat = new HashMap<>();
    private final Map<UUID, List<Sent>> sent = new HashMap<>();

    public Reports(ReportSettings settings, EventBuffer events, Function<UUID, List<Online>> online) {
        this(settings, events, online, System::currentTimeMillis);
    }

    Reports(ReportSettings settings, EventBuffer events, Function<UUID, List<Online>> online, LongSupplier clock) {
        this.settings = settings;
        this.events = events;
        this.online = online;
        this.clock = clock;
    }

    public List<String> reasons() { return settings.reasons(); }

    public void chat(UUID player, String text) {
        String line = text == null ? "" : text.trim();
        if (settings.chatLines() == 0 || line.isEmpty()) return;
        // not in the middle of a surrogate pair: half an emoji is not valid text
        if (line.length() > MAX_LINE) line = line.substring(0, Character.isHighSurrogate(line.charAt(MAX_LINE - 1)) ? MAX_LINE - 1 : MAX_LINE);
        synchronized (chat) {
            Deque<Line> lines = chat.computeIfAbsent(player, k -> new ArrayDeque<>());
            lines.addLast(new Line(clock.getAsLong(), line));
            while (lines.size() > settings.chatLines()) lines.removeFirst();
        }
    }

    /** The player left: their chat is nobody's context any more. Their own limits stay, so a rejoin does not reset them. */
    public void forget(UUID player) {
        synchronized (chat) { chat.remove(player); }
        synchronized (sent) {
            List<Sent> own = sent.get(player);
            if (own != null && prune(own, clock.getAsLong())) sent.remove(player);
        }
    }

    /** Whom {@code reporter} may report: everyone online the site may see but them, by name. */
    public List<Online> targets(UUID reporter) {
        return online.apply(reporter).stream()
                .filter(p -> !p.id().equals(reporter) && events.identity(p.id()) != null)
                .sorted(Comparator.comparing(Online::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** {@code /report <name>}: the exact name, else the names starting with it, else the names containing it. */
    public List<Online> find(UUID reporter, String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<Online> all = targets(reporter);
        List<Online> exact = all.stream().filter(p -> p.name().equalsIgnoreCase(q)).toList();
        if (!exact.isEmpty()) return exact;
        List<Online> starting = all.stream().filter(p -> p.name().toLowerCase(Locale.ROOT).startsWith(q)).toList();
        return !starting.isEmpty() ? starting : all.stream().filter(p -> p.name().toLowerCase(Locale.ROOT).contains(q)).toList();
    }

    /** {@code TOO_MANY} when the reporter has used up the window already, so the menu need not open; else {@code SENT}. */
    public Result check(UUID reporter) {
        synchronized (sent) {
            return limit(sent.getOrDefault(reporter, List.of()), null, clock.getAsLong());
        }
    }

    public Result submit(UUID reporter, String reporterName, UUID target, String reason) {
        if (reporter.equals(target) || !settings.reasons().contains(reason)) return new Result(Status.REFUSED, 0);
        Online suspect = online.apply(reporter).stream().filter(p -> p.id().equals(target)).findFirst().orElse(null);
        Map<String, String> identity = events.identity(target);
        if (suspect == null || identity == null) return new Result(Status.GONE, 0);

        long now = clock.getAsLong();
        synchronized (sent) {
            List<Sent> own = sent.computeIfAbsent(reporter, k -> new ArrayList<>());
            prune(own, now);
            Result limited = limit(own, target, now);
            if (limited.status() != Status.SENT) return limited;
            own.add(new Sent(target, now));
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("target", identity);
        data.put("target_name", suspect.name());
        data.put("reason", reason);
        data.put("recent_chat", recentChat(target, now));
        events.add("chat.report", reporter, reporterName, data);
        return new Result(Status.SENT, 0);
    }

    private List<Map<String, Object>> recentChat(UUID target, long now) {
        long since = now - settings.chatSeconds() * 1000L;
        List<Map<String, Object>> out = new ArrayList<>();
        synchronized (chat) {
            for (Line l : chat.getOrDefault(target, new ArrayDeque<>())) {
                if (l.at() < since) continue;
                Map<String, Object> line = new LinkedHashMap<>();
                line.put("at", Instant.ofEpochMilli(l.at()).truncatedTo(ChronoUnit.SECONDS).toString());
                line.put("text", l.text());
                out.add(line);
            }
        }
        return out;
    }

    /** {@code target} null: only the window. */
    private Result limit(List<Sent> own, UUID target, long now) {
        long same = settings.sameTargetSeconds() * 1000L;
        long window = settings.windowSeconds() * 1000L;
        if (target != null) {
            long last = own.stream().filter(s -> s.target().equals(target)).mapToLong(Sent::at).max().orElse(Long.MIN_VALUE);
            if (last != Long.MIN_VALUE && now - last < same) return new Result(Status.SAME_TARGET, left(last, same, now));
        }
        List<Sent> recent = own.stream().filter(s -> now - s.at() < window).toList();
        if (recent.size() >= settings.maxReports()) {
            return new Result(Status.TOO_MANY, left(recent.stream().mapToLong(Sent::at).min().orElse(now), window, now));
        }
        return new Result(Status.SENT, 0);
    }

    /** Drops what no limit looks at any more; true when nothing is left. */
    private boolean prune(List<Sent> own, long now) {
        long keep = Math.max(settings.sameTargetSeconds(), settings.windowSeconds()) * 1000L;
        own.removeIf(s -> now - s.at() >= keep);
        return own.isEmpty();
    }

    private static long left(long since, long span, long now) {
        return Math.max(1, (span - (now - since) + 999) / 1000);
    }
}
