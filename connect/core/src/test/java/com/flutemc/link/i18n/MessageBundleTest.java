package com.flutemc.link.i18n;

import com.flutemc.link.config.Yaml;
import com.flutemc.link.platform.Text;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class MessageBundleTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{[a-z-]+}");
    /** Admin output (/flutelink setup, status…) stays English in every file. */
    private static final Set<String> ADMIN = Set.of("status", "setup", "sync", "queue", "reload");

    @TempDir Path dir;

    private static Map<String, Object> bundled(String name) throws IOException {
        try (var in = MessageBundleTest.class.getClassLoader().getResourceAsStream(name)) {
            assertNotNull(in, name);
            return Yaml.flat(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static Set<String> placeholders(String s) {
        Set<String> out = new TreeSet<>();
        Matcher m = PLACEHOLDER.matcher(s);
        while (m.find()) out.add(m.group());
        return out;
    }

    @Test
    void everyLanguageHasEveryKeyWithTheSamePlaceholders() throws IOException {
        Map<String, Object> en = bundled("messages.yml");
        for (String lang : MessageBundle.LANGUAGES) {
            Map<String, Object> other = bundled(MessageBundle.file(lang));
            for (var e : en.entrySet()) {
                if (!(e.getValue() instanceof String s) || ADMIN.contains(e.getKey().split("\\.")[0])) continue;
                assertTrue(other.get(e.getKey()) instanceof String, lang + " lacks " + e.getKey());
                assertEquals(placeholders(s), placeholders((String) other.get(e.getKey())), lang + " " + e.getKey());
            }
        }
    }

    @Test
    void aValueIsNeverReadAsAPlaceholder() throws IOException {
        Files.writeString(dir.resolve("messages.yml"), "prefix: \"P \"\nt: \"{prefix}{name} for {reason}\"\n");
        MessageBundle b = MessageBundle.load(dir, Logger.getLogger("test"));
        Text t = b.text("en", "t", new java.util.LinkedHashMap<>(Map.of("name", "{reason}{prefix}$1\\", "reason", "spam")));
        assertEquals("P {reason}{prefix}$1\\ for spam", t.raw());
    }

    @Test
    void theOwnersCopyOverridesKeyByKeyAndIsWrittenWhenMissing() throws IOException {
        Files.writeString(dir.resolve("messages_ru.yml"), "menu:\n  status: \"Статус!\"\n");
        MessageBundle b = MessageBundle.load(dir, Logger.getLogger("test"));
        assertEquals("Статус!", b.raw("ru_RU", "menu.status"));
        assertNotEquals("menu.back", b.raw("ru", "menu.back"), "a key missing from the copy comes from the bundled file");
        assertEquals("Status", b.raw("de", "menu.status"), "any other language is English");
        assertEquals("menu.nope", b.raw("en", "menu.nope"));
        assertTrue(Files.exists(dir.resolve("messages.yml")));
    }

    @Test
    void aMiniMessageTemplateGetsTheLegacyPrefixAsTags() {
        MessageBundle b = new MessageBundle(Map.of("en", Map.of("prefix", "&8[&bFlute&8] ", "a", "{prefix}<red>{x}", "b", "{prefix}&a{x}")));
        assertEquals(new Text("<dark_gray>[<aqua>Flute<dark_gray>] <red><b>", true), b.text("en", "a", Map.of("x", "<b>")));
        assertEquals(new Text("&8[&bFlute&8] &a<b>", false), b.text("en", "b", Map.of("x", "<b>")), "values never switch the syntax");
        assertEquals(Text.legacy("[missing-message:c]"), b.text("en", "c"));
    }
}
