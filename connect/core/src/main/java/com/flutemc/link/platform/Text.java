package com.flutemc.link.platform;

/**
 * Text for a player before the platform renders it: {@code &}-colour codes, or MiniMessage tags when {@code mini}.
 * The template decides the syntax, never the values substituted into it.
 */
public record Text(String raw, boolean mini) {

    public static Text legacy(String raw) {
        return new Text(raw == null ? "" : raw, false);
    }

    public boolean isEmpty() {
        return raw.isEmpty();
    }
}
