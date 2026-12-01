package com.flutemc.link.service;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AuthGateTest {

    private static final UUID NOTCH = UUID.nameUUIDFromBytes("OfflinePlayer:Notch".getBytes());

    @Test
    void inactiveGateNeverHoldsAnyone() {
        AuthGate g = new AuthGate();
        g.join(NOTCH);
        assertFalse(g.isPending(NOTCH));
        assertFalse(g.login(NOTCH));
    }

    @Test
    void pendingFromJoinUntilLogin() {
        AuthGate g = new AuthGate();
        g.setActive(true);
        g.join(NOTCH);
        assertTrue(g.isPending(NOTCH));
        assertTrue(g.login(NOTCH));
        assertFalse(g.isPending(NOTCH));
        assertFalse(g.login(NOTCH), "a second login event is not a new join");
    }

    @Test
    void quitClearsPending() {
        AuthGate g = new AuthGate();
        g.setActive(true);
        g.join(NOTCH);
        g.quit(NOTCH);
        assertFalse(g.isPending(NOTCH));
        assertFalse(g.login(NOTCH));
    }

    @Test
    void deactivatingReleasesEveryone() {
        AuthGate g = new AuthGate();
        g.setActive(true);
        g.join(NOTCH);
        g.setActive(false);
        assertFalse(g.isPending(NOTCH));
        assertFalse(g.isPending(null));
    }

    @Test
    void eventsOfPendingPlayersAreDropped() {
        AuthGate g = new AuthGate();
        g.setActive(true);
        g.join(NOTCH);
        EventBuffer events = new EventBuffer(java.util.logging.Logger.getLogger("test"), g);
        events.add("player.join", NOTCH, "Notch", null);
        assertEquals(0, events.size());
        g.login(NOTCH);
        events.add("player.join", NOTCH, "Notch", null);
        events.add("server.custom", null, null, null);
        assertEquals(2, events.size());
    }
}
