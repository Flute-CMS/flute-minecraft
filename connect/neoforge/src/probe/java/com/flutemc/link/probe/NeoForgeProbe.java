package com.flutemc.link.probe;

import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

@Mod("flutemclink_probe")
public final class NeoForgeProbe {
    public NeoForgeProbe() {
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> Probe.start(e.getServer()));
    }
}
