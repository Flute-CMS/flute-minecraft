package com.flutemc.link.service;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * The server's own ban list → {@code ban.issued} / {@code ban.lifted}. No platform has a ban event, so the list
 * is compared with what it held a second ago. Runs on the main thread.
 */
public final class BanWatch {

    /** {@code expires} 0 = permanent; times in epoch millis, {@code created} 0 when unknown. */
    public record Ban(String name, String reason, String source, long created, long expires) {}

    private final Sanctions sanctions;
    private final Function<String, UUID> onlineByName;
    private Map<UUID, Ban> known;   // null until the first look: bans older than this run are not news

    /** @param onlineByName the online player of that exact name (the admin who banned), else null */
    public BanWatch(Sanctions sanctions, Function<String, UUID> onlineByName) {
        this.sanctions = sanctions;
        this.onlineByName = onlineByName;
    }

    public void check(Map<UUID, Ban> now) {
        Map<UUID, Ban> before = known;
        known = new HashMap<>(now);
        if (before == null) return;

        long time = System.currentTimeMillis();
        now.forEach((uuid, ban) -> {
            if (before.containsKey(uuid) || expired(ban, time)) return;
            UUID admin = ban.source() == null ? null : onlineByName.apply(ban.source());
            long from = ban.created() == 0 ? time : ban.created();
            sanctions.report(uuid, ban.name(), Sanctions.BAN, false, ban.reason(),
                    ban.expires() == 0 ? 0 : Math.max(1, (ban.expires() - from) / 1000L), admin, ban.source(), "vanilla");
        });
        before.forEach((uuid, ban) -> {
            if (now.containsKey(uuid) || expired(ban, time)) return;   // ran out, nobody lifted it
            sanctions.report(uuid, ban.name(), Sanctions.BAN, true, null, 0, null, null, "vanilla");
        });
    }

    private static boolean expired(Ban ban, long time) {
        return ban.expires() != 0 && ban.expires() <= time;
    }
}
