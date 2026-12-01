package com.flutemc.link.service;

import com.flutemc.link.api.Identity;
import com.flutemc.link.integration.FloodgateBridge;

import java.util.UUID;

/**
 * Which Bedrock players the site may hear about. A Floodgate UUID ({@code new UUID(0, xuid)}) proves nothing by
 * its shape: behind unsigned forwarding anybody can claim one. Floodgate's own answer counts, and the shape alone
 * only behind Velocity's signed forwarding (Floodgate on the proxy that does not pass its data on). With Geyser's
 * {@code validate-bedrock-login} off nobody's XUID is checked, linked accounts included.
 */
public final class BedrockTrust {

    private final FloodgateBridge floodgate;
    private final boolean validatesLogins;
    private final boolean modernForwarding;

    /** @param floodgate null when Floodgate is not installed on this server */
    public BedrockTrust(FloodgateBridge floodgate, boolean validatesLogins, boolean modernForwarding) {
        this.floodgate = floodgate;
        this.validatesLogins = validatesLogins;
        this.modernForwarding = modernForwarding;
    }

    /** An online player, decided at join while Floodgate still knows them. */
    public boolean untrustedOnline(UUID uuid) {
        return untrusted(floodgate != null && floodgate.isBedrock(uuid), Identity.isFloodgate(uuid),
                validatesLogins, modernForwarding);
    }

    /**
     * A player who is not online (a ban target, say): Floodgate cannot be asked, so the shape alone decides, as
     * for an online player Floodgate does not know. Never more lenient than {@link #untrustedOnline}.
     */
    public boolean untrustedOffline(UUID uuid) {
        return untrusted(false, Identity.isFloodgate(uuid), validatesLogins, modernForwarding);
    }

    static boolean untrusted(boolean floodgateSaysBedrock, boolean floodgateShaped, boolean validatesLogins,
                             boolean shapeIsTrusted) {
        if (!floodgateSaysBedrock && !floodgateShaped) return false;
        if (!validatesLogins) return true;
        return !floodgateSaysBedrock && !shapeIsTrusted;
    }

    public boolean validatesLogins() { return validatesLogins; }

    public FloodgateBridge floodgate() { return floodgate; }
}
