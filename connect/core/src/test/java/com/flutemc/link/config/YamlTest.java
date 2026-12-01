package com.flutemc.link.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class YamlTest {

    private static Map<String, Object> snake(String text) {
        Map<String, Object> out = new LinkedHashMap<>();
        flatten("", new org.yaml.snakeyaml.Yaml().load(text), out);
        return out;
    }

    @SuppressWarnings("unchecked")
    private static void flatten(String prefix, Object node, Map<String, Object> out) {
        if (node instanceof Map<?, ?> m) {
            m.forEach((k, v) -> flatten(prefix.isEmpty() ? k.toString() : prefix + "." + k, v, out));
        } else {
            out.put(prefix, node);
        }
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = YamlTest.class.getClassLoader().getResourceAsStream(name)) {
            assertNotNull(in, name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void readsTheBundledMessagesLikeARealParser() throws IOException {
        for (String name : List.of("messages.yml", "messages_ru.yml", "messages_uk.yml")) {
            String text = resource(name);
            assertEquals(snake(text), Yaml.flat(text), name);
        }
    }

    @Test
    void readsNestingListsQuotesAndComments() {
        String text = """
                # comment
                web-url: "https://site.example/x#y"   # trailing comment
                token: ''
                allow-insecure-http: true
                commands-per-tick: 5
                http:
                  connect-timeout: 10
                  nested:
                    deep: 'it''s'
                raw-commands:
                  allowed: false
                  blacklist: [stop, "re start", 'op']
                more:
                  - one
                  - "two: 2"
                text: "line\\nnext \\"quoted\\" \\u00e9"
                back: 1
                """;
        assertEquals(snake(text), Yaml.flat(text));
    }
}
