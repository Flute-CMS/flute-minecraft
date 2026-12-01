package com.flutemc.link.integration;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflection bridge to EssentialsX. Reads the mute / jail flags for the
 * player so the CMS can display accurate moderation state in profile pages.
 */
public final class EssentialsBridge implements com.flutemc.link.action.Mutes {

    private final Logger log;
    private final boolean enabled;

    private Plugin essentials;
    private Method getUser;
    private Method userIsMuted;
    private Method userIsJailed;
    private Method userGetMuteTimeout;
    private Method userSetMuted;
    private Method userSetMuteTimeout;
    private Method userSetMuteReason;

    public EssentialsBridge(Logger log) {
        this.log = log;
        boolean ok = false;
        try {
            Plugin ess = Bukkit.getPluginManager().getPlugin("Essentials");
            if (ess != null) {
                essentials = ess;
                getUser = ess.getClass().getMethod("getUser", UUID.class);
                Class<?> userClass = Class.forName("com.earth2me.essentials.User");
                userIsMuted = userClass.getMethod("isMuted");
                userIsJailed = userClass.getMethod("isJailed");
                userGetMuteTimeout = userClass.getMethod("getMuteTimeout");
                userSetMuted = userClass.getMethod("setMuted", boolean.class);
                userSetMuteTimeout = userClass.getMethod("setMuteTimeout", long.class);
                userSetMuteReason = userClass.getMethod("setMuteReason", String.class);
                ok = true;
                log.info("EssentialsX bridge wired up.");
            }
        } catch (Throwable t) {
            log.warning("failed to initialise EssentialsX bridge: " + t.getMessage());
        }
        this.enabled = ok;
    }

    public boolean isEnabled() { return enabled; }

    @Override public String source() { return "essentials"; }

    public ModState stateFor(OfflinePlayer player) {
        if (!enabled || player == null) return ModState.NONE;
        try {
            Object user = getUser.invoke(essentials, player.getUniqueId());
            if (user == null) return ModState.NONE;
            boolean muted = (boolean) userIsMuted.invoke(user);
            boolean jailed = (boolean) userIsJailed.invoke(user);
            Long muteExpiry = null;
            if (muted) {
                Object to = userGetMuteTimeout.invoke(user);
                if (to instanceof Long l && l > 0) muteExpiry = l / 1000L;
            }
            return new ModState(muted, jailed, muteExpiry);
        } catch (ReflectiveOperationException e) {
            log.fine("Essentials stateFor failed: " + e.getMessage());
            return ModState.NONE;
        }
    }

    /** @param seconds 0 = permanent. False when Essentials has never seen the player. */
    @Override
    public boolean mute(UUID uuid, String reason, long seconds) {
        return setMute(uuid, true, reason == null || reason.isBlank() ? null : reason,
                seconds > 0 ? System.currentTimeMillis() + seconds * 1000L : 0);
    }

    @Override
    public boolean unmute(UUID uuid) {
        return setMute(uuid, false, null, 0);
    }

    private boolean setMute(UUID uuid, boolean muted, String reason, long until) {
        if (!enabled) return false;
        try {
            Object user = getUser.invoke(essentials, uuid);
            if (user == null) return false;
            userSetMuteReason.invoke(user, reason);
            userSetMuteTimeout.invoke(user, until);
            userSetMuted.invoke(user, muted);
            return true;
        } catch (ReflectiveOperationException e) {
            log.warning("Essentials mute failed: " + e);
            return false;
        }
    }

    /**
     * Snapshot of moderation flags surfaced in the sync payload under
     * {@code data.essentials}.
     */
    public record ModState(boolean muted, boolean jailed, Long muteExpiresAt) {
        public static final ModState NONE = new ModState(false, false, null);
        public boolean isEmpty() {
            return !muted && !jailed;
        }
    }
}
