package com.flutemc.link.config;

import com.flutemc.link.command.AdminCommands;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ProxyForwardingTest {

    @TempDir Path dir;

    private boolean on(String toml) throws Exception {
        Path f = dir.resolve("FabricProxy-Lite.toml");
        Files.writeString(f, toml);
        return ProxyForwarding.fabricProxyLite(f);
    }

    @Test
    void onlyASetSecretMeansModernForwarding() throws Exception {
        assertTrue(on("hackOnlineMode = true\nsecret = \"s3cr3t\"\n"));
        assertTrue(on("secret = 's3cr3t' # from velocity\n"));
        assertFalse(on("hackOnlineMode = true\nsecret = \"\"\n"));
        assertFalse(on("secret = \"  \"\n"));
        assertFalse(on("# secret = \"old\"\n"));
        assertFalse(on("hackOnlineMode = true\n"));
        assertFalse(ProxyForwarding.fabricProxyLite(dir.resolve("absent.toml")), "no file: nothing proves it");
    }

    @Test
    void setupNeedsTheConsoleWhateverThePermissionModSays() {
        assertFalse(AdminCommands.permits("setup", false, true));
        assertTrue(AdminCommands.permits("setup", true, false));
        assertTrue(AdminCommands.permits("status", false, true));
        assertFalse(AdminCommands.permits("status", true, false));
    }
}
