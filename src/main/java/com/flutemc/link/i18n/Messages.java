package com.flutemc.link.i18n;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.logging.Level;

/**
 * Loads {@code messages.yml}, merges it with the jar-bundled defaults and
 * resolves templated messages into {@link Component}s.
 *
 * Templates support:
 * <ul>
 *   <li>{@code &}-style legacy color codes (including hex {@code &#rrggbb}).</li>
 *   <li>MiniMessage tags — {@code <gold>}, {@code <bold>}, etc.</li>
 *   <li>Literal {@code {placeholder}} tokens expanded from the supplied map.</li>
 *   <li>A baked-in {@code {prefix}} token that always resolves to the
 *       configured {@code prefix} key so operators can restyle once.</li>
 * </ul>
 *
 * Missing keys transparently fall back to the default bundled with the plugin
 * jar, so partial customisation files cannot brick the plugin.
 */
public final class Messages {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.builder().character('&').hexColors().build();
    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final FileConfiguration user;
    private final FileConfiguration defaults;
    private final String prefix;

    private Messages(FileConfiguration user, FileConfiguration defaults, String prefix) {
        this.user = user;
        this.defaults = defaults;
        this.prefix = prefix;
    }

    public static Messages load(JavaPlugin plugin) {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        if (!file.exists()) {
            plugin.saveResource("messages.yml", false);
        }
        FileConfiguration user = YamlConfiguration.loadConfiguration(file);
        FileConfiguration defaults = loadBundledDefaults(plugin);
        user.setDefaults(defaults);
        String prefix = Objects.requireNonNullElse(user.getString("prefix"), "");
        return new Messages(user, defaults, prefix);
    }

    private static FileConfiguration loadBundledDefaults(JavaPlugin plugin) {
        try (InputStream in = plugin.getResource("messages.yml")) {
            if (in == null) return new YamlConfiguration();
            try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return YamlConfiguration.loadConfiguration(reader);
            }
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING,
                    "[FluteMCLink] failed to read bundled messages.yml", e);
            return new YamlConfiguration();
        }
    }

    /**
     * Looks up {@code key} (dotted, e.g. {@code "setup.ok"}) and renders the
     * resulting template to a {@link Component}. The {@code {prefix}} token
     * is always available.
     */
    public Component get(String key, Map<String, String> placeholders) {
        String template = user.getString(key, defaults.getString(key));
        if (template == null) {
            return Component.text("[missing-message:" + key + "]");
        }
        String expanded = expand(template, placeholders);
        return render(expanded);
    }

    public Component get(String key) {
        return get(key, Map.of());
    }

    /** Convenience: fetch a string with placeholders substituted. */
    public String getString(String key, Map<String, String> placeholders) {
        String template = user.getString(key, defaults.getString(key));
        return template == null ? "" : expand(template, placeholders);
    }

    private String expand(String template, Map<String, String> placeholders) {
        String out = template.replace("{prefix}", prefix);
        for (Map.Entry<String, String> e : placeholders.entrySet()) {
            out = out.replace("{" + e.getKey() + "}", e.getValue());
        }
        return out;
    }

    private static Component render(String raw) {
        // If the string contains MiniMessage tags, render via MiniMessage;
        // otherwise fall back to legacy-colour serialisation. MiniMessage is
        // tag-based so the detection is a cheap heuristic.
        if (raw.indexOf('<') >= 0 && raw.indexOf('>') > raw.indexOf('<')) {
            try {
                return MINI.deserialize(raw);
            } catch (RuntimeException ignored) {
                // fall through to legacy
            }
        }
        return LEGACY.deserialize(raw);
    }
}
