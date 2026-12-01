package com.flutemc.link.command;


import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/**
 * `/flutelink link <code>` is a player command. A command-level permission would
 * make Bukkit reject it before {@link FluteLinkCommand} runs — and the client then
 * reports "unknown command" instead of linking, which is exactly what players hit.
 */
class PluginDescriptorTest {

    private YamlConfiguration descriptor() throws Exception {
        try (Reader reader = new InputStreamReader(
                Objects.requireNonNull(getClass().getResourceAsStream("/plugin.yml")),
                StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }

    @Test
    void flutelinkCommandIsNotGatedOnTheAdminPermission() throws Exception {
        assertNull(descriptor().getString("commands.flutelink.permission"),
                "the command must stay open; subcommands do their own permission checks");
    }

    @Test
    void linkPermissionIsGrantedByDefault() throws Exception {
        YamlConfiguration yml = descriptor();

        assertEquals(true, yml.get("permissions.flutelink.link.default"));
        assertEquals("op", yml.get("permissions.flutelink.admin.default"));
    }
}
