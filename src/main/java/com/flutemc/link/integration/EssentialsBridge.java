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
public final class EssentialsBridge {

    private final Logger log;
    private final boolean enabled;

    private Plugin essentials;
    private Method getUser;
    private Method userIsMuted;
    private Method userIsJailed;
    private Method userGetMuteTimeout;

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
                ok = true;
                log.info("[FluteMCLink] EssentialsX bridge wired up.");
            }
        } catch (Throwable t) {
            log.warning("[FluteMCLink] failed to initialise EssentialsX bridge: " + t.getMessage());
        }
        this.enabled = ok;
    }

    public boolean isEnabled() { return enabled; }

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
            log.fine("[FluteMCLink] Essentials stateFor failed: " + e.getMessage());
            return ModState.NONE;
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
