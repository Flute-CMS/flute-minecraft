package com.flutemc.link.mod;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ModConfigTest {

    @Test
    void setupRewritesOnlyTheTopLevelKeyAndKeepsTheRest() {
        String yaml = "# web-url: \"commented\"\nweb-url: \"\"   # site\ntoken: \"\"\nhttp:\n  token: keep\n";
        String out = ModConfig.set(ModConfig.set(yaml, "web-url", "https://a.example"), "token", "flute_srv_x");
        assertEquals("# web-url: \"commented\"\nweb-url: \"https://a.example\"\ntoken: \"flute_srv_x\"\nhttp:\n  token: keep\n", out);
    }

    @Test
    void quotesAndBackslashesStayInsideTheValue() {
        assertEquals("token: \"a\\\"b\\\\c\"\n", ModConfig.set("token: old\n", "token", "a\"b\\c"));
    }

    @Test
    void aMissingKeyIsAdded() {
        assertEquals("token: \"t\"\ndebug: false\n", ModConfig.set("debug: false\n", "token", "t"));
    }
}
