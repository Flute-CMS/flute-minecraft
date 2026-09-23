package com.flutemc.link.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** platform.auth_mode: Bukkit's online mode, or proxy forwarding on an offline backend. */
class AuthModeTest {

    @TempDir Path root;

    private String mode(boolean onlineMode) {
        return ServerInfoService.authMode(onlineMode, root.toFile());
    }

    private void write(String path, String yml) throws Exception {
        Path f = root.resolve(path);
        Files.createDirectories(f.getParent());
        Files.writeString(f, yml);
    }

    @Test
    void onlineModeServer() {
        assertEquals("online", mode(true));
    }

    @Test
    void offlineWithoutProxy() throws Exception {
        write("spigot.yml", "settings:\n  bungeecord: false\n");
        assertEquals("offline", mode(false));
    }

    @Test
    void bungeeForwarding() throws Exception {
        write("spigot.yml", "settings:\n  bungeecord: true\n");
        assertEquals("online", mode(false));
    }

    @Test
    void velocityForwardingNeedsOnlineModeProxy() throws Exception {
        write("config/paper-global.yml", "proxies:\n  velocity:\n    enabled: true\n    online-mode: false\n");
        assertEquals("offline", mode(false));
        write("config/paper-global.yml", "proxies:\n  velocity:\n    enabled: true\n    online-mode: true\n");
        assertEquals("online", mode(false));
    }
}
