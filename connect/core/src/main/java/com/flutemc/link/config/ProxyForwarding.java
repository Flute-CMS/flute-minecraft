package com.flutemc.link.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Proxy forwarding a modded backend can prove is on. */
public final class ProxyForwarding {

    private static final Pattern SECRET = Pattern.compile("(?m)^\\s*secret\\s*=\\s*(\"(?:[^\"\\\\]|\\\\.)*\"|'[^']*')\\s*(#.*)?$");

    private ProxyForwarding() {}

    /**
     * FabricProxy-Lite (Velocity modern forwarding) checks every login against a shared secret: on only when
     * {@code config/FabricProxy-Lite.toml} sets one. A file that cannot be read counts as no secret.
     */
    public static boolean fabricProxyLite(Path toml) {
        try {
            Matcher m = SECRET.matcher(Files.readString(toml, StandardCharsets.UTF_8));
            return m.find() && m.group(1).length() > 2 && !m.group(1).substring(1, m.group(1).length() - 1).isBlank();
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
