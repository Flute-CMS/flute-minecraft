package com.flutemc.link.service;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/** Sanction events: canonical payload and the 30 s echo of the site's own actions. */
class SanctionsTest {

    private static final UUID NOTCH = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
    private static final UUID ADMIN = UUID.fromString("853c80ef-3c37-49fd-aa49-938b674adae6");

    private final AtomicLong clock = new AtomicLong(1_000_000);
    private final EventBuffer events = new EventBuffer(Logger.getLogger("test"), new AuthGate());
    private final Sanctions sanctions = new Sanctions(events, clock::get);

    private void banSeen() {
        sanctions.report(NOTCH, "Notch", Sanctions.BAN, false, "Cheating", 3600, ADMIN, "Mod", "litebans");
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> data(int i) {
        return (Map<String, Object>) events.pending().get(i).get("data");
    }

    @Test
    void foreignBanIsReportedInTheCanonicalShape() {
        banSeen();
        Map<String, Object> e = events.pending().get(0);
        assertEquals("ban.issued", e.get("type"));
        assertEquals(Map.of("type", "minecraft", "value", NOTCH.toString()), e.get("identity"));
        assertEquals(Map.of("reason", "Cheating", "duration", 3600L,
                "admin", Map.of("type", "minecraft", "value", ADMIN.toString()),
                "admin_name", "Mod", "source", "litebans"), data(0));
    }

    @Test
    void echoOfASiteActionCarriesItsRef() {
        sanctions.expect(NOTCH, Sanctions.BAN, false, "site-42");
        banSeen();
        assertEquals("site-42", data(0).get("ref"));
        banSeen();
        assertFalse(data(1).containsKey("ref"), "one action, one echo: the next ban is somebody else's");
    }

    @Test
    void echoOfASiteActionWithoutRefIsNotSent() {
        sanctions.expect(NOTCH, Sanctions.BAN, false, null);
        banSeen();
        assertEquals(0, events.size());
    }

    @Test
    void echoMatchesPlayerKindAndDirection() {
        sanctions.expect(NOTCH, Sanctions.BAN, false, "site-42");
        sanctions.report(ADMIN, "Other", Sanctions.BAN, false, "", 0, null, null, "vanilla");
        sanctions.report(NOTCH, "Notch", Sanctions.GAG, false, "Spam", 60, null, "Server", "essentials");
        sanctions.report(NOTCH, "Notch", Sanctions.BAN, true, null, 0, null, null, "vanilla");
        assertEquals(List.of("ban.issued", "comms.issued", "ban.lifted"),
                events.pending().stream().map(e -> e.get("type")).toList());
        for (int i = 0; i < 3; i++) assertFalse(data(i).containsKey("ref"));
        assertEquals(Map.of("type", "gag", "reason", "Spam", "duration", 60L, "admin_name", "Server", "source", "essentials"), data(1));
        assertEquals(Map.of("source", "vanilla"), data(2));
    }

    @Test
    void echoIsForgottenAfterThirtySeconds() {
        sanctions.expect(NOTCH, Sanctions.BAN, false, null);
        clock.addAndGet(Sanctions.ECHO_MILLIS + 1);
        banSeen();
        assertEquals(1, events.size());
        assertFalse(data(0).containsKey("ref"));
    }

    @Test
    void liftedChatBlockNamesItsType() {
        sanctions.expect(NOTCH, Sanctions.GAG, true, "site-9");
        sanctions.report(NOTCH, "Notch", Sanctions.GAG, true, null, 0, null, null, "litebans");
        assertEquals("comms.lifted", events.pending().get(0).get("type"));
        assertEquals(Map.of("type", "gag", "source", "litebans", "ref", "site-9"), data(0));
    }
}
