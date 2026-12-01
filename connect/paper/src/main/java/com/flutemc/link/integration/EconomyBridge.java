package com.flutemc.link.integration;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.lang.reflect.Method;
import java.util.logging.Logger;

/**
 * Reflection-based Vault bridge. Keeps the plugin compilable and loadable when
 * Vault / no economy provider is present on the server.
 *
 * All methods are no-ops when the provider is unavailable.
 */
public final class EconomyBridge implements com.flutemc.link.action.Economy {

    private volatile Object economyProvider;
    private volatile Method getBalance;
    private volatile Method depositPlayer;
    private volatile Method withdrawPlayer;
    private final Logger log;
    private final boolean enabled;

    public EconomyBridge(Logger log) {
        this.log = log;

        boolean ok = false;
        try {
            if (Bukkit.getPluginManager().getPlugin("Vault") != null) {
                Class<?> economyClass = Class.forName("net.milkbowl.vault.economy.Economy");
                RegisteredServiceProvider<?> rsp = Bukkit.getServicesManager().getRegistration(economyClass);
                if (rsp != null && rsp.getProvider() != null) {
                    economyProvider = rsp.getProvider();
                    getBalance = economyClass.getMethod("getBalance", OfflinePlayer.class);
                    depositPlayer = economyClass.getMethod("depositPlayer", OfflinePlayer.class, double.class);
                    withdrawPlayer = economyClass.getMethod("withdrawPlayer", OfflinePlayer.class, double.class);
                    ok = true;
                    log.info("Vault economy bridge wired up (" + economyProvider.getClass().getSimpleName() + ").");
                } else {
                    log.info("Vault is loaded but no economy provider is registered.");
                }
            }
        } catch (Throwable t) {
            log.warning("failed to initialise economy bridge: " + t.getMessage());
        }
        this.enabled = ok;
    }

    @Override public boolean isEnabled() { return enabled; }

    @Override
    public Double balance(java.util.UUID player) {
        return getBalance(org.bukkit.Bukkit.getOfflinePlayer(player));
    }

    @Override
    public boolean applyDelta(java.util.UUID player, double delta) {
        return applyDelta(org.bukkit.Bukkit.getOfflinePlayer(player), delta);
    }

    public Double getBalance(OfflinePlayer player) {
        if (!enabled) return null;
        try {
            Object result = getBalance.invoke(economyProvider, player);
            return result instanceof Double d ? d : null;
        } catch (ReflectiveOperationException e) {
            log.warning("economy getBalance failed: " + e.getMessage());
            return null;
        }
    }

    /**
     * Applies a signed delta. Positive = deposit, negative = withdraw.
     * Returns true if the transaction succeeded.
     */
    public boolean applyDelta(OfflinePlayer player, double delta) {
        if (!enabled) return false;
        try {
            if (delta == 0) return true;
            Object rsp = delta > 0
                    ? depositPlayer.invoke(economyProvider, player, delta)
                    : withdrawPlayer.invoke(economyProvider, player, -delta);
            return extractTransactionOk(rsp);
        } catch (ReflectiveOperationException e) {
            log.warning("economy applyDelta failed: " + e.getMessage());
            return false;
        }
    }

    private static boolean extractTransactionOk(Object rsp) {
        if (rsp == null) return false;
        try {
            Method trOk = rsp.getClass().getMethod("transactionSuccess");
            Object ok = trOk.invoke(rsp);
            return Boolean.TRUE.equals(ok);
        } catch (ReflectiveOperationException ignored) {
            return true; // assume OK if we can't read the flag
        }
    }
}
