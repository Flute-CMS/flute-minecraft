package com.flutemc.link.fabric;

import com.flutemc.link.action.Economy;
import com.flutemc.link.mod.ModServer;
import com.mojang.authlib.GameProfile;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Patbox's Common Economy API, read through reflection so the mod runs without it. The player's first account is
 * the one paid into; amounts go through the currency's own parser, so 1.5 means one and a half of that currency.
 */
final class CommonEconomyBridge implements Economy {

    private static final Logger LOG = Logger.getLogger("FluteMCLink");

    private final ModServer server;
    private final Method getAccounts;
    private final Class<?> account;
    private final Class<?> currency;
    private final Class<?> transaction;

    private CommonEconomyBridge(ModServer server, Method getAccounts) throws ClassNotFoundException {
        this.server = server;
        this.getAccounts = getAccounts;
        // implementations may be private classes: look methods up on the public interfaces
        this.account = Class.forName("eu.pb4.common.economy.api.EconomyAccount");
        this.currency = Class.forName("eu.pb4.common.economy.api.EconomyCurrency");
        this.transaction = Class.forName("eu.pb4.common.economy.api.EconomyTransaction");
    }

    static Economy find(ModServer server) {
        try {
            Class<?> api = Class.forName("eu.pb4.common.economy.api.CommonEconomy");
            return new CommonEconomyBridge(server, api.getMethod("getAccounts",
                    net.minecraft.server.MinecraftServer.class, GameProfile.class));
        } catch (ReflectiveOperationException | LinkageError e) {
            LOG.warning("Common Economy API not usable: " + e);
            return null;
        }
    }

    @Override public boolean isEnabled() { return true; }

    private Object account(UUID player) throws ReflectiveOperationException {
        String name = server.name(player);
        GameProfile profile = new GameProfile(player, name == null ? "" : name);
        Collection<?> accounts = (Collection<?>) getAccounts.invoke(null, server.server(), profile);
        return accounts == null || accounts.isEmpty() ? null : accounts.iterator().next();
    }

    @Override
    public boolean applyDelta(UUID player, double delta) {
        try {
            Object acc = account(player);
            if (acc == null) return false;
            BigInteger raw = raw(acc, Math.abs(delta));
            Object t = account.getMethod(delta >= 0 ? "increaseBalance" : "decreaseBalance", BigInteger.class).invoke(acc, raw);
            return Boolean.TRUE.equals(transaction.getMethod("isSuccessful").invoke(t));
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.log(Level.WARNING, "economy transaction failed", e);
            return false;
        }
    }

    @Override
    public Double balance(UUID player) {
        try {
            Object acc = account(player);
            if (acc == null) return null;
            BigInteger balance = (BigInteger) account.getMethod("balance").invoke(acc);
            BigInteger one = raw(acc, 1);
            return new BigDecimal(balance).divide(new BigDecimal(one), 4, RoundingMode.HALF_UP).doubleValue();
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.log(Level.FINE, "economy balance failed", e);
            return null;
        }
    }

    private BigInteger raw(Object acc, double amount) throws ReflectiveOperationException {
        Object cur = account.getMethod("currency").invoke(acc);
        return (BigInteger) currency.getMethod("parseValue", String.class)
                .invoke(cur, BigDecimal.valueOf(amount).stripTrailingZeros().toPlainString());
    }
}
