package com.flutemc.link.i18n;

import com.flutemc.link.config.Yaml;
import com.flutemc.link.platform.Text;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Player-facing texts in English ({@code messages.yml}), Russian ({@code messages_ru.yml}) and Ukrainian
 * ({@code messages_uk.yml}). A player gets the file of their client language, anyone else (the console, an
 * unknown language) the English one. A key missing in a language falls back to English.
 *
 * <p>Templates take {@code &}-colour codes or MiniMessage tags, {@code {placeholder}} tokens and {@code {prefix}}.
 */
public final class MessageBundle {

    public static final List<String> LANGUAGES = List.of("ru", "uk");
    public static final String ENGLISH = "en";

    private final Map<String, Map<String, String>> byLanguage;

    /** @param byLanguage {@code en} plus any of {@link #LANGUAGES}: key → template */
    public MessageBundle(Map<String, Map<String, String>> byLanguage) {
        this.byLanguage = byLanguage;
    }

    public static String file(String language) {
        return ENGLISH.equals(language) ? "messages.yml" : "messages_" + language + ".yml";
    }

    /**
     * The bundled files, each overridden key by key by the owner's copy in {@code folder}; a missing copy is
     * written there first. Used where no YAML library is at hand; Paper reads the same files with its own.
     */
    public static MessageBundle load(Path folder, Logger log) {
        Map<String, Map<String, String>> all = new HashMap<>();
        for (String lang : languages()) {
            String name = file(lang);
            Map<String, String> texts = strings(read(bundled(name), name, log));
            Path own = folder.resolve(name);
            try {
                if (!Files.exists(own) && bundled(name) != null) {
                    Files.createDirectories(folder);
                    Files.write(own, bundled(name));
                }
                if (Files.exists(own)) texts.putAll(strings(read(Files.readAllBytes(own), own.toString(), log)));
            } catch (IOException e) {
                log.log(Level.WARNING, "failed to read " + own, e);
            }
            all.put(lang, texts);
        }
        return new MessageBundle(all);
    }

    public static List<String> languages() {
        return List.of(ENGLISH, LANGUAGES.get(0), LANGUAGES.get(1));
    }

    private static byte[] bundled(String name) {
        try (InputStream in = MessageBundle.class.getClassLoader().getResourceAsStream(name)) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException e) {
            return null;
        }
    }

    private static Map<String, Object> read(byte[] bytes, String name, Logger log) {
        if (bytes == null) return Map.of();
        try {
            return Yaml.flat(new String(bytes, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            log.warning("cannot read " + name + " (" + e.getMessage() + "), using the bundled texts");
            return Map.of();
        }
    }

    private static Map<String, String> strings(Map<String, Object> flat) {
        Map<String, String> out = new HashMap<>();
        flat.forEach((k, v) -> { if (v instanceof String s) out.put(k, s); });
        return out;
    }

    /** {@code ru} for {@code ru}, {@code ru_RU}, {@code ru-ru}; {@link #ENGLISH} for anything else. */
    public static String language(String locale) {
        if (locale == null) return ENGLISH;
        String lang = locale.toLowerCase(Locale.ROOT).split("[_-]", 2)[0];
        return LANGUAGES.contains(lang) ? lang : ENGLISH;
    }

    /** The bare template, {@code key} itself when no file has it. */
    public String raw(String language, String key) {
        String own = byLanguage.getOrDefault(language(language), Map.of()).get(key);
        if (own != null) return own;
        return byLanguage.getOrDefault(ENGLISH, Map.of()).getOrDefault(key, key);
    }

    public Text text(String language, String key) {
        return text(language, key, Map.of());
    }

    public Text text(String language, String key, Map<String, String> placeholders) {
        String template = raw(language, key);
        if (template.equals(key) && !byLanguage.getOrDefault(ENGLISH, Map.of()).containsKey(key)) {
            return Text.legacy("[missing-message:" + key + "]");
        }
        boolean mini = isMini(template);
        String prefix = raw(language, "prefix");
        if (prefix.equals("prefix")) prefix = "";
        String pre = mini ? legacyToMini(prefix) : prefix;
        // one pass over the template: a value such as a player called "{reason}" is never read as a placeholder
        String out = TOKEN.matcher(template).replaceAll(m -> java.util.regex.Matcher.quoteReplacement(
                "prefix".equals(m.group(1)) ? pre : placeholders.getOrDefault(m.group(1), m.group())));
        return new Text(out, mini);
    }

    private static final java.util.regex.Pattern TOKEN = java.util.regex.Pattern.compile("\\{([a-z-]+)}");

    public static boolean isMini(String s) {
        return s.indexOf('<') >= 0 && s.indexOf('>') > s.indexOf('<');
    }

    private static final Map<Character, String> MINI_CODES = Map.ofEntries(
            Map.entry('0', "black"), Map.entry('1', "dark_blue"), Map.entry('2', "dark_green"), Map.entry('3', "dark_aqua"),
            Map.entry('4', "dark_red"), Map.entry('5', "dark_purple"), Map.entry('6', "gold"), Map.entry('7', "gray"),
            Map.entry('8', "dark_gray"), Map.entry('9', "blue"), Map.entry('a', "green"), Map.entry('b', "aqua"),
            Map.entry('c', "red"), Map.entry('d', "light_purple"), Map.entry('e', "yellow"), Map.entry('f', "white"),
            Map.entry('k', "obfuscated"), Map.entry('l', "bold"), Map.entry('m', "strikethrough"), Map.entry('n', "underlined"),
            Map.entry('o', "italic"), Map.entry('r', "reset"));

    /** A MiniMessage template cannot hold {@code &} codes: the prefix is handed over as tags. */
    static String legacyToMini(String legacy) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < legacy.length(); i++) {
            char c = legacy.charAt(i);
            String tag = c == '&' && i + 1 < legacy.length() ? MINI_CODES.get(Character.toLowerCase(legacy.charAt(i + 1))) : null;
            if (tag != null) {
                out.append('<').append(tag).append('>');
                i++;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
