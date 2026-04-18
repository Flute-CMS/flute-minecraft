package com.flutemc.link.util;

/**
 * Defines which placeholder wrapper the plugin recognises inside CMS-sent
 * command strings.
 *
 * <ul>
 *   <li>{@link #CURLY} — {@code {player}}, {@code {uuid}} (default, matches Tebex).</li>
 *   <li>{@link #PERCENT} — {@code %player%}, {@code %uuid%} (matches AzLink and
 *       PlaceholderAPI style).</li>
 * </ul>
 *
 * The enum exposes both prefix+suffix so {@link PlaceholderResolver} can build
 * lookup tokens without hard-coded branching.
 */
public enum PlaceholderStyle {
    CURLY   ("{", "}"),
    PERCENT ("%", "%");

    public final String open;
    public final String close;

    PlaceholderStyle(String open, String close) {
        this.open = open;
        this.close = close;
    }

    public String token(String name) {
        return open + name + close;
    }

    public static PlaceholderStyle parse(String raw, PlaceholderStyle fallback) {
        if (raw == null) return fallback;
        return switch (raw.toLowerCase().trim()) {
            case "curly", "brace", "{}" -> CURLY;
            case "percent", "papi", "%%" -> PERCENT;
            default -> fallback;
        };
    }
}
