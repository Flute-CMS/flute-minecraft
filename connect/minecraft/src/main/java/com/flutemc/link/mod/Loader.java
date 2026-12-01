package com.flutemc.link.mod;

import com.flutemc.link.action.Economy;
import net.minecraft.commands.CommandSourceStack;

/** What Fabric and NeoForge do differently for the shared mod code. */
public interface Loader {

    /** {@code platform.software}: {@code fabric} or {@code neoforge}. */
    String software();

    String modVersion();

    boolean hasMod(String id);

    /** A permission node such as {@code flutelink.admin}; {@code fallback} when no permission mod decides. */
    boolean allowed(CommandSourceStack source, String node, boolean fallback);

    /** Null when the loader has no common economy API or no economy mod is installed. */
    Economy economy(ModServer server);

    /** Geyser's data folder name under {@code config/}. */
    String geyserFolder();

    /** Velocity modern forwarding is on with a secret set; false when that cannot be proven. */
    boolean modernForwarding();
}
