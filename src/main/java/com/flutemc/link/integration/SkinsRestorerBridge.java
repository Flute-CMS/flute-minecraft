package com.flutemc.link.integration;

import org.bukkit.Bukkit;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflection wrapper around
 * <a href="https://github.com/SkinsRestorer/SkinsRestorer">SkinsRestorer</a>.
 *
 * <p>Sends each player's current texture (base64 value + signature) to the CMS
 * so website avatars / profile pages render the actual in-game skin — which
 * matters on offline-mode servers where Mojang's services do not know about
 * the player's chosen skin.
 *
 * <p>The bridge is best-effort: when SR is absent or the API changes shape it
 * silently reports "no skin" and the CMS falls back to Mojang / Crafatar.
 */
public final class SkinsRestorerBridge {

    private final Logger log;
    private final boolean enabled;

    private Object skinsRestorerApi;
    private Method playerStorageGetter;
    private Object playerStorage;
    private Method getSkinOfPlayer;       // PlayerStorage#getSkinOfPlayer(UUID)
    private Method propertyToTextureValue;
    private Method propertyToTextureSignature;

    public SkinsRestorerBridge(Logger log) {
        this.log = log;
        boolean ok = false;
        try {
            if (Bukkit.getPluginManager().getPlugin("SkinsRestorer") != null) {
                Class<?> providerClass = Class.forName("net.skinsrestorer.api.SkinsRestorerProvider");
                skinsRestorerApi = providerClass.getMethod("get").invoke(null);
                playerStorageGetter = skinsRestorerApi.getClass().getMethod("getPlayerStorage");
                playerStorage = playerStorageGetter.invoke(skinsRestorerApi);
                getSkinOfPlayer = playerStorage.getClass().getMethod("getSkinOfPlayer", UUID.class);

                Class<?> propertyClass = Class.forName("net.skinsrestorer.api.property.SkinProperty");
                propertyToTextureValue = propertyClass.getMethod("getValue");
                propertyToTextureSignature = propertyClass.getMethod("getSignature");
                ok = true;
                log.info("[FluteMCLink] SkinsRestorer bridge wired up.");
            }
        } catch (Throwable t) {
            log.warning("[FluteMCLink] failed to initialise SkinsRestorer bridge: " + t.getMessage());
        }
        this.enabled = ok;
    }

    public boolean isEnabled() { return enabled; }

    /**
     * @return texture value + signature, or empty when SR is absent or the
     *         player has no custom skin on file.
     */
    public Optional<Skin> getSkin(UUID uuid) {
        if (!enabled) return Optional.empty();
        try {
            Object opt = getSkinOfPlayer.invoke(playerStorage, uuid);
            if (opt == null) return Optional.empty();

            // Modern SR returns Optional<SkinProperty>
            Object property = opt;
            if (opt instanceof Optional<?> o) {
                if (o.isEmpty()) return Optional.empty();
                property = o.get();
            }
            if (property == null) return Optional.empty();

            String value = (String) propertyToTextureValue.invoke(property);
            String signature = (String) propertyToTextureSignature.invoke(property);
            if (value == null || value.isEmpty()) return Optional.empty();
            return Optional.of(new Skin(value, signature));
        } catch (ReflectiveOperationException e) {
            log.fine("[FluteMCLink] SR getSkin failed: " + e.getMessage());
            return Optional.empty();
        }
    }

    /** Base64 Mojang texture record. */
    public record Skin(String value, String signature) {}
}
