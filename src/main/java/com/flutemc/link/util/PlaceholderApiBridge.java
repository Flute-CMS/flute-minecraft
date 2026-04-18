package com.flutemc.link.util;

import org.bukkit.OfflinePlayer;

/**
 * Reflection bridge to PlaceholderAPI so the plugin still compiles and loads
 * when PAPI is absent at runtime. Kept in its own class to defer classloading.
 */
final class PlaceholderApiBridge {

    private static volatile boolean initialized;
    private static volatile java.lang.reflect.Method setPlaceholders;

    private PlaceholderApiBridge() {}

    static String setPlaceholders(OfflinePlayer player, String text) {
        try {
            ensureInit();
            if (setPlaceholders == null) return text;
            Object result = setPlaceholders.invoke(null, player, text);
            return result == null ? text : result.toString();
        } catch (ReflectiveOperationException ignored) {
            return text;
        }
    }

    private static void ensureInit() throws ReflectiveOperationException {
        if (initialized) return;
        synchronized (PlaceholderApiBridge.class) {
            if (initialized) return;
            Class<?> clazz = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
            setPlaceholders = clazz.getMethod("setPlaceholders", OfflinePlayer.class, String.class);
            initialized = true;
        }
    }
}
