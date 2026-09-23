package com.flutemc.link.api;

import java.util.Map;
import java.util.UUID;

/**
 * Game Link player identity: {@code {"type": "minecraft" | "minecraft_offline", "value": "<dashed uuid>"}}.
 * Offline-mode servers derive version-3 UUIDs from the name ({@code minecraft_offline}); everything
 * else (Mojang ids, direct or forwarded by a proxy) is {@code minecraft}.
 */
public final class Identity {

    public static final String ONLINE = "minecraft";
    public static final String OFFLINE = "minecraft_offline";

    private Identity() {}

    public static String type(UUID uuid) {
        return uuid.version() == 3 ? OFFLINE : ONLINE;
    }

    public static boolean isMinecraft(String type) {
        return ONLINE.equals(type) || OFFLINE.equals(type);
    }

    public static Map<String, String> of(UUID uuid) {
        return Map.of("type", type(uuid), "value", uuid.toString());
    }

    /** Compact {@code type:value} form used in URLs and query strings. */
    public static String compact(UUID uuid) {
        return type(uuid) + ":" + uuid;
    }
}
