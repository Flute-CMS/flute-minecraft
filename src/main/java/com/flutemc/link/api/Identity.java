package com.flutemc.link.api;

import java.util.Map;
import java.util.UUID;

/** Game Link player identity: {@code {"type": "minecraft", "value": "<dashed uuid>"}}. */
public final class Identity {

    public static final String TYPE = "minecraft";

    private Identity() {}

    public static Map<String, String> of(UUID uuid) {
        return Map.of("type", TYPE, "value", uuid.toString());
    }

    /** Compact {@code type:value} form used in URLs and query strings. */
    public static String compact(UUID uuid) {
        return TYPE + ":" + uuid;
    }

    /**
     * Mojang-issued (online-mode) UUIDs are version 4. Offline-mode servers derive
     * version 3 UUIDs from the name; the protocol says to send nothing for them.
     * Proxied servers with forwarding (Velocity / BungeeCord) receive real v4 ids.
     */
    public static boolean isSupported(UUID uuid) {
        return uuid != null && (uuid.version() == 4 || allowOffline);
    }

    /** ponytail: hidden test switch ({@code debug-allow-offline-uuids}) for bot-driven e2e runs; never for production. */
    public static volatile boolean allowOffline = false;
}
