package com.flutemc.link.i18n;

import com.flutemc.link.platform.Text;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Map;

/** {@link MessageBundle} rendered as Adventure components. */
public final class Messages {

    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.builder().character('&').hexColors().build();
    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final MessageBundle bundle;

    private Messages(MessageBundle bundle) {
        this.bundle = bundle;
    }

    public MessageBundle bundle() {
        return bundle;
    }

    public static Messages load(JavaPlugin plugin) {
        return new Messages(MessageBundle.load(plugin.getDataFolder().toPath(), plugin.getLogger()));
    }

    /** In the English file: the console and other non-players. */
    public Component get(String key, Map<String, String> placeholders) {
        return render(bundle.text(MessageBundle.ENGLISH, key, placeholders));
    }

    public Component get(String key) {
        return get(key, Map.of());
    }

    /** In the player's client language. */
    public Component get(Player player, String key, Map<String, String> placeholders) {
        return render(bundle.text(player.locale().toString(), key, placeholders));
    }

    public Component get(Player player, String key) {
        return get(player, key, Map.of());
    }

    /** The bare text in the player's language, for callers that colour and place it themselves. */
    public String raw(Player player, String key) {
        return bundle.raw(player.locale().toString(), key);
    }

    public static Component render(Text text) {
        if (text.mini()) {
            try {
                return MINI.deserialize(text.raw());
            } catch (RuntimeException e) {
                // a broken tag in an owner's template: show it as legacy text rather than nothing
            }
        }
        return LEGACY.deserialize(text.raw());
    }
}
