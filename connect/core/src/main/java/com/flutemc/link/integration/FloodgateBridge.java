package com.flutemc.link.integration;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Floodgate's API by reflection (it is published only to a snapshot repository), plus Geyser's
 * {@code validate-bedrock-login} when Geyser runs on this server. The API is the same on Paper, Fabric and NeoForge.
 * Floodgate only answers for online players.
 */
public final class FloodgateBridge {

    private static final Pattern SETTING = Pattern.compile("^\\s*[\"']?validate-bedrock-login[\"']?\\s*:(.*)$");
    private static final java.util.Set<String> YES = java.util.Set.of("true", "yes", "on");

    private final Object api;
    private final Method isFloodgatePlayer;
    private final Method getPlayer;
    private final Method getXuid;
    private final Method isLinked;

    private FloodgateBridge(Object api) throws ReflectiveOperationException {
        this.api = api;
        Class<?> apiType = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
        Class<?> playerType = Class.forName("org.geysermc.floodgate.api.player.FloodgatePlayer");
        this.isFloodgatePlayer = apiType.getMethod("isFloodgatePlayer", UUID.class);
        this.getPlayer = apiType.getMethod("getPlayer", UUID.class);
        this.getXuid = playerType.getMethod("getXuid");
        this.isLinked = playerType.getMethod("isLinked");
    }

    /**
     * @param loader sees Floodgate's classes when it is installed (the plugin's or the mod's own class loader)
     * @return null when Floodgate is not installed here or its API has another shape
     */
    public static FloodgateBridge find(ClassLoader loader, Logger log) {
        Class<?> apiType;
        try {
            apiType = Class.forName("org.geysermc.floodgate.api.FloodgateApi", true, loader);
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }
        try {
            Object api = apiType.getMethod("getInstance").invoke(null);
            return api == null ? null : new FloodgateBridge(api);
        } catch (ReflectiveOperationException | LinkageError e) {
            log.warning("Floodgate is installed but its API could not be read (" + e + "); Bedrock players are "
                    + "recognised by their UUID only");
            return null;
        }
    }

    public boolean isBedrock(UUID uuid) {
        try {
            return (boolean) isFloodgatePlayer.invoke(api, uuid);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** XUID of a Bedrock player who joined under a linked Java account, or null. */
    public String linkedXuid(UUID uuid) {
        try {
            Object player = getPlayer.invoke(api, uuid);
            return player != null && (boolean) isLinked.invoke(player) ? (String) getXuid.invoke(player) : null;
        } catch (ReflectiveOperationException | ClassCastException e) {
            return null;
        }
    }

    /**
     * Geyser's {@code validate-bedrock-login} from its {@code config.yml} when Geyser runs on this server: false means
     * anybody can send any XUID. True when the file is absent (Geyser lives elsewhere, on the proxy): this server
     * cannot see that setting. The key is matched on its own line in any section, as Geyser has moved it before.
     * Fails closed: an unreadable file, or a value that is not a plain YAML true, counts as off.
     */
    public static boolean validatesLogins(Path geyserConfig) {
        if (!Files.exists(geyserConfig)) return true;
        try {
            for (String line : Files.readAllLines(geyserConfig, StandardCharsets.UTF_8)) {
                var m = SETTING.matcher(line);
                if (m.matches() && !YES.contains(scalar(m.group(1)))) return false;
            }
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static String scalar(String raw) {
        String v = raw.strip();
        if (v.startsWith("\"") || v.startsWith("'")) {
            int end = v.indexOf(v.charAt(0), 1);
            return end < 0 ? "" : "quoted";   // a quoted "true" is a string to YAML, not the switch
        }
        int comment = v.indexOf(" #");
        if (comment >= 0) v = v.substring(0, comment);
        return v.strip().toLowerCase(java.util.Locale.ROOT);
    }
}
