package com.flutemc.link.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ApiPathsTest {

    @Test
    void defaultsMatchDocumentedLayout() {
        ApiPaths p = ApiPaths.defaults();
        assertEquals("/api/minecraft/servers/7/sync", p.sync(7));
        assertEquals("/api/minecraft/servers/7/commands/executed", p.commandsExecuted(7));
        assertEquals("/api/minecraft/servers/7/link", p.link(7));
        assertEquals("/api/minecraft/servers/7/ban", p.ban(7));
        assertEquals("/api/minecraft/servers/7/event", p.event(7));
    }

    @Test
    void yamlOverridesMergeWithDefaults() {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("sync", "/custom/sync/{id}");
        cfg.set("link", "/v2/link/{id}");
        ApiPaths p = ApiPaths.load(cfg);

        assertEquals("/custom/sync/42", p.sync(42));
        assertEquals("/v2/link/42", p.link(42));
        assertEquals("/api/minecraft/servers/42/ban", p.ban(42),
                "non-overridden keys keep the default template");
    }

    @Test
    void loadWithNullSectionReturnsDefaults() {
        ApiPaths p = ApiPaths.load(null);
        assertEquals("/api/minecraft/servers/1/sync", p.sync(1));
    }

    @Test
    void idPlaceholderIsLiteralInTemplate() {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("sync", "/plain/no-placeholder");
        ApiPaths p = ApiPaths.load(cfg);
        assertEquals("/plain/no-placeholder", p.sync(99),
                "templates without {id} render as-is");
    }
}
