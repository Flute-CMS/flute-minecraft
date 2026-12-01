package com.flutemc.link.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.List;
import org.bukkit.plugin.java.JavaPlugin;

/** {@code plugins/FluteMCLink/config.yml} through Bukkit's YAML. */
public final class PaperConfig {

    private PaperConfig() {}

    public static PluginConfig load(JavaPlugin plugin) {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        return PluginConfig.read(plugin.getConfig()::get);
    }

    /**
     * Geyser's {@code validate-bedrock-login} when Geyser runs on this server. Absent file: Geyser is elsewhere, this
     * server cannot see the setting. A file that does not parse, or a value other than a YAML boolean true, is off.
     */
    public static boolean geyserValidatesLogins(File config) {
        if (!config.exists()) return true;
        YamlConfiguration yml = new YamlConfiguration();
        try {
            yml.load(config);
        } catch (IOException | InvalidConfigurationException | RuntimeException e) {
            return false;
        }
        for (String key : List.of("advanced.bedrock.validate-bedrock-login", "validate-bedrock-login")) {
            if (yml.contains(key) && !(yml.isBoolean(key) && yml.getBoolean(key))) return false;
        }
        return true;
    }

    public static void writeSetup(JavaPlugin plugin, String webUrl, String token) {
        FileConfiguration cfg = plugin.getConfig();
        cfg.set("web-url", PluginConfig.normalizeUrl(webUrl));
        cfg.set("token", token);
        plugin.saveConfig();
    }
}
