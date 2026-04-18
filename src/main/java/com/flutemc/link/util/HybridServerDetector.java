package com.flutemc.link.util;

import org.bukkit.Bukkit;

/**
 * Identifies the server software at boot — helps users see what hybrid
 * variant they're running when they file bug reports. The plugin's behaviour
 * does not change based on this; it is purely for diagnostics.
 *
 * <p>Supported identifications:
 * <ul>
 *   <li><b>Mohist</b> / <b>Magma</b> / <b>Arclight</b> / <b>Keiyoushi</b> —
 *       Forge + Bukkit hybrids that let our plugin run on a Forge server.</li>
 *   <li><b>Banner</b> / <b>Cardboard</b> — Fabric + Bukkit hybrids.</li>
 *   <li><b>Folia</b> — Paper fork with regional schedulers.</li>
 *   <li><b>Purpur</b> / <b>Pufferfish</b> — Paper performance forks.</li>
 *   <li><b>Paper</b> — reference server.</li>
 *   <li><b>Spigot</b> / <b>CraftBukkit</b> — unsupported, but detected so we
 *       can log a helpful error instead of a cryptic
 *       <code>ClassNotFoundException</code>.</li>
 * </ul>
 */
public final class HybridServerDetector {

    public enum Kind {
        PAPER(true, null),
        PURPUR(true, null),
        PUFFERFISH(true, null),
        FOLIA(true, "regional-scheduler"),
        MOHIST(true, "forge-hybrid"),
        MAGMA(true, "forge-hybrid"),
        ARCLIGHT(true, "forge-hybrid"),
        KEIYOUSHI(true, "forge-hybrid"),
        BANNER(true, "fabric-hybrid"),
        CARDBOARD(true, "fabric-hybrid"),
        SPIGOT(false, "no-adventure"),
        CRAFTBUKKIT(false, "no-adventure"),
        UNKNOWN(true, null);

        public final boolean supported;
        /** Free-form flag describing any quirks the CMS ops might want to know. */
        public final String flavour;

        Kind(boolean supported, String flavour) {
            this.supported = supported;
            this.flavour = flavour;
        }
    }

    public record Detection(Kind kind, String reportedName, String version) {
        public String describe() {
            String base = kind.name().charAt(0) + kind.name().substring(1).toLowerCase();
            return kind.flavour == null
                    ? base + " (" + reportedName + " " + version + ")"
                    : base + " [" + kind.flavour + "] (" + reportedName + " " + version + ")";
        }
    }

    private HybridServerDetector() {}

    public static Detection detect() {
        String name = safe(Bukkit::getName);
        String version = safe(Bukkit::getVersion);
        return new Detection(classify(name), name, version);
    }

    static Kind classify(String name) {
        if (name == null || name.isBlank()) return Kind.UNKNOWN;
        String n = name.toLowerCase();

        // Order matters — check derivatives before their parents.
        if (n.contains("folia"))       return Kind.FOLIA;
        if (n.contains("purpur"))      return Kind.PURPUR;
        if (n.contains("pufferfish"))  return Kind.PUFFERFISH;

        if (n.contains("mohist"))      return Kind.MOHIST;
        if (n.contains("magma"))       return Kind.MAGMA;
        if (n.contains("arclight"))    return Kind.ARCLIGHT;
        if (n.contains("keiyoushi"))   return Kind.KEIYOUSHI;

        if (n.contains("banner"))      return Kind.BANNER;
        if (n.contains("cardboard"))   return Kind.CARDBOARD;

        if (n.contains("paper"))       return Kind.PAPER;

        // Legacy checks for explicit Spigot / CraftBukkit — we're
        // deliberately loud about these because Adventure is absent.
        if (n.equals("spigot"))        return Kind.SPIGOT;
        if (n.equals("craftbukkit"))   return Kind.CRAFTBUKKIT;

        return Kind.UNKNOWN;
    }

    private static String safe(java.util.function.Supplier<String> s) {
        try {
            return s.get();
        } catch (Throwable ignored) {
            return "";
        }
    }
}
