package com.flutemc.link.mod;

import com.flutemc.link.config.PluginConfig;
import com.flutemc.link.config.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** {@code config/flutemclink/config.yml}: the plugin's format, read with core's YAML reader. */
public final class ModConfig {

    private ModConfig() {}

    /** Writes the bundled file first when there is none. */
    public static PluginConfig load(Path dir) throws IOException {
        Path file = dir.resolve("config.yml");
        if (!Files.exists(file)) {
            Files.createDirectories(dir);
            try (InputStream in = ModConfig.class.getClassLoader().getResourceAsStream("flutemclink/config.yml")) {
                if (in == null) throw new IOException("the bundled config.yml is missing");
                Files.copy(in, file);
            }
        }
        Map<String, Object> values = Yaml.flat(Files.readString(file, StandardCharsets.UTF_8));
        return PluginConfig.read(values::get);
    }

    /** Rewrites the two lines in place, so the owner's comments stay. */
    public static void writeSetup(Path dir, String webUrl, String token) throws IOException {
        Path file = dir.resolve("config.yml");
        String text = Files.readString(file, StandardCharsets.UTF_8);
        text = set(text, "web-url", PluginConfig.normalizeUrl(webUrl));
        text = set(text, "token", token);
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }

    static String set(String yaml, String key, String value) {
        String line = key + ": \"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        Matcher m = Pattern.compile("(?m)^" + Pattern.quote(key) + ":.*$").matcher(yaml);
        return m.find() ? yaml.substring(0, m.start()) + line + yaml.substring(m.end()) : line + "\n" + yaml;
    }
}
