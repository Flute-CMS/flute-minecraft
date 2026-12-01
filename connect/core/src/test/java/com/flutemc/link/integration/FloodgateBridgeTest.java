package com.flutemc.link.integration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class FloodgateBridgeTest {

    @TempDir Path dir;

    private boolean validates(String yml) throws Exception {
        Path f = dir.resolve("config.yml");
        Files.writeString(f, yml);
        return FloodgateBridge.validatesLogins(f);
    }

    @Test
    void readsGeysersSwitchInTheCurrentAndTheOldLayout() throws Exception {
        assertFalse(validates("advanced:\n  bedrock:\n    validate-bedrock-login: false\n"));
        assertFalse(validates("validate-bedrock-login: false\n"));
        assertTrue(validates("advanced:\n  bedrock:\n    validate-bedrock-login: true\n"));
        assertTrue(validates("java:\n  auth-type: floodgate\n"), "missing key: Geyser's default is true");
        assertTrue(FloodgateBridge.validatesLogins(dir.resolve("absent.yml")));
        assertTrue(validates("# validate-bedrock-login: false\nvalidate-bedrock-login: true\n"), "a comment is not the setting");
        assertTrue(validates("advanced:\n  bedrock:\n    validate-bedrock-login: yes # default\n"));
    }

    @Test
    void anythingButAPlainTrueCountsAsOff() throws Exception {
        for (String value : java.util.List.of("False", "'false'", "\"false\"", "no", "Off", "\"true\"", "", "maybe")) {
            assertFalse(validates("advanced:\n  bedrock:\n    validate-bedrock-login: " + value + "\n"), value);
        }
        assertFalse(validates("\"validate-bedrock-login\": false\n"), "quoted key");
    }

    @Test
    void aFileThatCannotBeReadCountsAsOff() throws Exception {
        Path folder = dir.resolve("config.yml");
        Files.createDirectories(folder);
        assertFalse(FloodgateBridge.validatesLogins(folder));
    }
}
