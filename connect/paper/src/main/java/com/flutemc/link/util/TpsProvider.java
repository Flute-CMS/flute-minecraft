package com.flutemc.link.util;

import org.bukkit.Bukkit;

import java.lang.reflect.Method;

/**
 * Cross-fork TPS reader. Paper exposes {@code Server#getTPS()}, Spigot does
 * not. Falls back to a constant 20.0 where the API is unavailable.
 */
public final class TpsProvider {

    private static volatile Method tpsMethod;
    private static volatile boolean tpsResolved;

    private TpsProvider() {}

    public static double current() {
        Method m = resolve();
        if (m == null) {
            return 20.0;
        }
        try {
            Object result = m.invoke(Bukkit.getServer());
            if (result instanceof double[] tps && tps.length > 0) {
                return tps[0];
            }
        } catch (ReflectiveOperationException ignored) {
            // swallow — constant fallback
        }
        return 20.0;
    }

    private static Method resolve() {
        if (tpsResolved) return tpsMethod;
        synchronized (TpsProvider.class) {
            if (tpsResolved) return tpsMethod;
            try {
                tpsMethod = Bukkit.getServer().getClass().getMethod("getTPS");
            } catch (NoSuchMethodException ignored) {
                tpsMethod = null;
            }
            tpsResolved = true;
            return tpsMethod;
        }
    }
}
