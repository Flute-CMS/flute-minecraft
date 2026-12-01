package com.flutemc.link.service;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BedrockTrustTest {

    private static final UUID JAVA = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
    private static final UUID SHAPED = new UUID(0, 2535428650153734L);

    @Test
    void floodgatesOwnAnswerCountsWhileLoginsAreValidated() {
        assertFalse(BedrockTrust.untrusted(true, true, true, false), "unlinked Bedrock player");
        assertFalse(BedrockTrust.untrusted(true, false, true, false), "Bedrock player on a linked Java account");
    }

    @Test
    void theShapeAloneCountsOnlyBehindModernForwarding() {
        assertTrue(BedrockTrust.untrusted(false, true, true, false), "legacy forwarding: anybody can claim it");
        assertFalse(BedrockTrust.untrusted(false, true, true, true), "Velocity forwarded it, Floodgate sits on the proxy");
    }

    @Test
    void noValidatedLoginsMeansNoBedrockPlayerAtAll() {
        assertTrue(BedrockTrust.untrusted(true, true, false, true));
        assertTrue(BedrockTrust.untrusted(true, false, false, true), "a linked account is reachable by a forged XUID");
        assertTrue(BedrockTrust.untrusted(false, true, false, true));
    }

    @Test
    void javaPlayersAreNeverJudged() {
        assertFalse(BedrockTrust.untrusted(false, false, false, false));
        BedrockTrust none = new BedrockTrust(null, true, false);
        assertFalse(none.untrustedOnline(JAVA));
        assertTrue(none.untrustedOnline(SHAPED), "no Floodgate here, no modern forwarding");
        assertFalse(new BedrockTrust(null, true, true).untrustedOffline(SHAPED));
    }

    @Test
    void anOfflineUuidIsNeverJudgedMoreLenientlyThanAnOnlineOne() {
        for (boolean validates : new boolean[]{true, false}) {
            for (boolean modern : new boolean[]{true, false}) {
                BedrockTrust t = new BedrockTrust(null, validates, modern);
                assertEquals(t.untrustedOnline(SHAPED), t.untrustedOffline(SHAPED), validates + "/" + modern);
                assertFalse(t.untrustedOffline(JAVA));
            }
        }
        assertTrue(new BedrockTrust(null, true, false).untrustedOffline(SHAPED),
                "legacy forwarding: a Floodgate-shaped ban target stays unreported even with Floodgate installed");
    }

    @Test
    void untrustedPlayersAreHiddenLikePendingOnes() {
        AuthGate gate = new AuthGate();
        gate.setUntrustedOffline(new BedrockTrust(null, true, false)::untrustedOffline);
        gate.join(SHAPED, true);
        assertTrue(gate.isPending(SHAPED));
        assertTrue(gate.isUntrusted(SHAPED));
        EventBuffer events = new EventBuffer(java.util.logging.Logger.getLogger("test"), gate);
        events.add("player.join", SHAPED, ".Steve", null);
        assertEquals(0, events.size());
        assertNull(events.identity(SHAPED), "never named as an attacker or admin either");
        gate.quit(SHAPED);
        assertTrue(gate.isPending(SHAPED), "after quitting: still the verdict from the join");
        gate.join(JAVA, false);
        assertFalse(gate.isPending(JAVA));
        assertEquals("minecraft", events.identity(JAVA).get("type"));
    }

    @Test
    void aBedrockPlayerFloodgateVouchedForStaysReportableAfterLeaving() {
        UUID other = new UUID(0, 2535412345678901L);
        AuthGate gate = new AuthGate();
        gate.setUntrustedOffline(new BedrockTrust(null, true, false)::untrustedOffline);
        assertTrue(gate.isUntrusted(other), "never seen, no Velocity: the shape alone is not trusted");
        gate.join(SHAPED, false);
        gate.quit(SHAPED);
        assertFalse(gate.isUntrusted(SHAPED), "a ban right after they leave still names them");
    }

}
