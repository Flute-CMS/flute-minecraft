package com.flutemc.link.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Bans and chat blocks issued or lifted on the server → {@code ban.issued}, {@code ban.lifted},
 * {@code comms.issued}, {@code comms.lifted}. Remembers the site's own actions for 30 s, so the
 * ban plugin's event for them goes back as a confirmation (with the action's {@code ref}) or not
 * at all, never as a new sanction. Called from any thread.
 */
public final class Sanctions {

    public static final String BAN = "ban";
    public static final String GAG = "gag";

    static final long ECHO_MILLIS = 30_000;

    private record Echo(UUID player, String kind, boolean lifted, String ref, long until) {
        boolean is(UUID p, String k, boolean l) { return player.equals(p) && kind.equals(k) && lifted == l; }
    }

    private final List<Echo> echoes = new ArrayList<>();
    private final EventBuffer events;
    private final LongSupplier clock;

    public Sanctions(EventBuffer events) {
        this(events, System::currentTimeMillis);
    }

    Sanctions(EventBuffer events, LongSupplier clock) {
        this.events = events;
        this.clock = clock;
    }

    /** The site's action is being run: its echo is expected. {@code ref} may be empty. */
    public synchronized void expect(UUID player, String kind, boolean lifted, String ref) {
        take(player, kind, lifted);
        echoes.add(new Echo(player, kind, lifted, ref == null ? "" : ref, clock.getAsLong() + ECHO_MILLIS));
    }

    /** @return the ref of the matching site action (empty = it had none), or nothing when nobody here did it */
    public synchronized Optional<String> take(UUID player, String kind, boolean lifted) {
        long now = clock.getAsLong();
        echoes.removeIf(e -> e.until < now);
        for (Echo e : echoes) {
            if (e.is(player, kind, lifted)) {
                echoes.remove(e);
                return Optional.of(e.ref);
            }
        }
        return Optional.empty();
    }

    /**
     * @param seconds   0 = permanent; ignored when lifted
     * @param admin     who did it, null for the console or an unknown player
     * @param adminName null when unknown
     */
    public void report(UUID player, String name, String kind, boolean lifted, String reason, long seconds,
                       UUID admin, String adminName, String source) {
        if (player == null) return;
        Optional<String> ref = take(player, kind, lifted);
        if (ref.isPresent() && ref.get().isEmpty()) return;

        Map<String, Object> data = new LinkedHashMap<>();
        if (!BAN.equals(kind)) data.put("type", kind);
        if (!lifted) {
            data.put("reason", reason == null ? "" : reason);
            data.put("duration", Math.max(0, seconds));
        }
        Map<String, String> adminId = events.identity(admin);
        if (adminId != null) data.put("admin", adminId);
        if (adminName != null && !adminName.isBlank()) data.put("admin_name", adminName);
        data.put("source", source);
        ref.ifPresent(r -> data.put("ref", r));
        events.add((BAN.equals(kind) ? "ban" : "comms") + (lifted ? ".lifted" : ".issued"), player, name, data);
    }
}
