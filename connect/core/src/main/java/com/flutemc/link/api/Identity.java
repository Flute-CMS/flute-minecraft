package com.flutemc.link.api;

import java.util.Map;
import java.util.UUID;

/**
 * GameLink player identity: {@code {"type": "minecraft" | "minecraft_offline" | "minecraft_bedrock", "value": …}}.
 * Offline-mode servers derive version-3 UUIDs from the name ({@code minecraft_offline}). A Bedrock player joining
 * through Floodgate has the UUID {@code new UUID(0, xuid)}: it goes out as {@code minecraft_bedrock} with the XUID
 * in decimal. Everything else (Mojang ids, direct or forwarded by a proxy) is {@code minecraft}. This class only
 * reads the UUID's form; whether a Bedrock-shaped UUID may be reported at all is {@code BedrockTrust}'s call.
 */
public final class Identity {

    public static final String ONLINE = "minecraft";
    public static final String OFFLINE = "minecraft_offline";
    public static final String BEDROCK = "minecraft_bedrock";

    private Identity() {}

    public static boolean isFloodgate(UUID uuid) {
        return uuid.getMostSignificantBits() == 0 && uuid.getLeastSignificantBits() > 0;
    }

    public static String type(UUID uuid) {
        if (isFloodgate(uuid)) return BEDROCK;
        return uuid.version() == 3 ? OFFLINE : ONLINE;
    }

    public static String value(UUID uuid) {
        return isFloodgate(uuid) ? Long.toString(uuid.getLeastSignificantBits()) : uuid.toString();
    }

    public static boolean isMinecraft(String type) {
        return ONLINE.equals(type) || OFFLINE.equals(type) || BEDROCK.equals(type);
    }

    /** The UUID the server knows the player by, or null for a value that is not one of ours. */
    public static UUID uuid(String type, String value) {
        if (value == null || !isMinecraft(type)) return null;
        try {
            if (BEDROCK.equals(type) && value.matches("[1-9][0-9]{0,18}")) {
                return new UUID(0, Long.parseLong(value));
            }
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static Map<String, String> of(UUID uuid) {
        return Map.of("type", type(uuid), "value", value(uuid));
    }

    /** Compact {@code type:value} form used in URLs and query strings. */
    public static String compact(UUID uuid) {
        return type(uuid) + ":" + value(uuid);
    }
}
