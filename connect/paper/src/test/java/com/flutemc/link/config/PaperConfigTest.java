package com.flutemc.link.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PaperConfigTest {

    @TempDir Path dir;

    private boolean validates(String yml) throws Exception {
        Path f = dir.resolve("config.yml");
        Files.writeString(f, yml);
        return PaperConfig.geyserValidatesLogins(f.toFile());
    }

    @Test
    void onlyABooleanTrueKeepsBedrockLoginsChecked() throws Exception {
        assertTrue(validates("advanced:\n  bedrock:\n    validate-bedrock-login: true\n"));
        assertTrue(validates("java:\n  auth-type: floodgate\n"), "missing key: Geyser's default is true");
        assertTrue(PaperConfig.geyserValidatesLogins(dir.resolve("absent.yml").toFile()));
        for (String value : List.of("false", "False", "no", "off", "'true'", "\"false\"", "maybe")) {
            assertFalse(validates("advanced:\n  bedrock:\n    validate-bedrock-login: " + value + "\n"), value);
        }
        assertFalse(validates("validate-bedrock-login: false\n"));
    }

    @Test
    void aFileThatDoesNotParseCountsAsOff() throws Exception {
        assertFalse(validates("advanced: [unclosed\n  bedrock: {\n"));
    }
}
