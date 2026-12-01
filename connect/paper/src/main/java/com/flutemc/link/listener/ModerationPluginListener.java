package com.flutemc.link.listener;

import com.flutemc.link.service.Sanctions;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.util.Optional;
import java.util.UUID;

/**
 * AdvancedBan punishments and EssentialsX mutes → sanction events. Wired up by reflection, like
 * {@link VoteListener}: both plugins are optional and neither is needed to build.
 */
public final class ModerationPluginListener implements Listener {

    private interface Handler { void handle(Event event) throws ReflectiveOperationException; }

    private final Plugin plugin;
    private final Sanctions sanctions;

    private ModerationPluginListener(Plugin plugin, Sanctions sanctions) {
        this.plugin = plugin;
        this.sanctions = sanctions;
    }

    /** @return the registered listener, or null when neither plugin (or none of the wanted ones) is there */
    public static ModerationPluginListener register(Plugin plugin, Sanctions sanctions, boolean advancedBan, boolean essentials) {
        ModerationPluginListener l = new ModerationPluginListener(plugin, sanctions);
        boolean any = false;
        if (advancedBan && Bukkit.getPluginManager().isPluginEnabled("AdvancedBan")) {
            any |= l.on("me.leoko.advancedban.bukkit.event.PunishmentEvent", e -> l.advancedBan(e, false));
            any |= l.on("me.leoko.advancedban.bukkit.event.RevokePunishmentEvent", e -> l.advancedBan(e, true));
        }
        if (essentials && Bukkit.getPluginManager().isPluginEnabled("Essentials")) {
            any |= l.on("net.ess3.api.events.MuteStatusChangeEvent", l::essentialsMute);
        }
        return any ? l : null;
    }

    @SuppressWarnings("unchecked")
    private boolean on(String eventClass, Handler handler) {
        try {
            Bukkit.getPluginManager().registerEvent((Class<? extends Event>) Class.forName(eventClass), this,
                    EventPriority.MONITOR, (ignored, event) -> {
                        try {
                            handler.handle(event);
                        } catch (ReflectiveOperationException | RuntimeException e) {
                            plugin.getLogger().warning("unreadable " + eventClass + ": " + e);
                        }
                    }, plugin, true);
            return true;
        } catch (ClassNotFoundException | ClassCastException e) {
            plugin.getLogger().warning(eventClass + " is missing, its sanctions are not reported.");
            return false;
        }
    }

    private void advancedBan(Event event, boolean lifted) throws ReflectiveOperationException {
        Object p = call(event, "getPunishment");
        String type = ((Enum<?>) call(p, "getType")).name();   // BAN, TEMP_BAN, MUTE, TEMP_MUTE, IP_BAN, WARNING, …
        String kind = type.endsWith("BAN") ? Sanctions.BAN : type.endsWith("MUTE") ? Sanctions.GAG : null;
        // a punishment that ran out is revoked through the same event
        if (kind == null || (lifted && (boolean) call(p, "isExpired"))) return;
        UUID uuid = uuid((String) call(p, "getUuid"));   // an IP for IP bans
        if (uuid == null) return;

        long seconds = type.startsWith("TEMP") ? Math.max(1, ((long) call(p, "getEnd") - (long) call(p, "getStart")) / 1000L) : 0;
        String operator = lifted ? null : (String) call(p, "getOperator");   // a revoke does not say who
        Player admin = operator == null ? null : Bukkit.getPlayerExact(operator);
        sanctions.report(uuid, (String) call(p, "getName"), kind, lifted, (String) call(p, "getReason"), seconds,
                admin == null ? null : admin.getUniqueId(), operator, "advancedban");
    }

    private void essentialsMute(Event event) throws ReflectiveOperationException {
        Object affected = call(event, "getAffected");
        Object controller = call(event, "getController");
        boolean muted = (boolean) call(event, "getValue");
        long until = ((Optional<?>) call(event, "getTimestamp")).map(Long.class::cast).orElse(0L);
        long now = System.currentTimeMillis();
        // a mute that ran out: Essentials announces it with the timeout that has just passed
        if (!muted && controller == null && until > 0 && until <= now) return;

        sanctions.report((UUID) call(affected, "getUUID"), (String) call(affected, "getName"), Sanctions.GAG, !muted,
                (String) call(event, "getReason"), muted && until > 0 ? Math.max(1, (until - now) / 1000L) : 0,
                controller == null ? null : (UUID) call(controller, "getUUID"),
                controller == null ? null : (String) call(controller, "getName"), "essentials");
    }

    private static Object call(Object target, String method) throws ReflectiveOperationException {
        return target.getClass().getMethod(method).invoke(target);
    }

    /** Dashed or bare 32-hex UUID; null for anything else. */
    static UUID uuid(String s) {
        if (s == null) return null;
        String hex = s.replace("-", "");
        if (!hex.matches("[0-9a-fA-F]{32}")) return null;
        return UUID.fromString(hex.replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5"));
    }
}
