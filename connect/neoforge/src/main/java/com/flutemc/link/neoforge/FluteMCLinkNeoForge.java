package com.flutemc.link.neoforge;

import com.flutemc.link.action.Economy;
import com.flutemc.link.mod.LinkMod;
import com.flutemc.link.mod.Loader;
import com.flutemc.link.mod.ModCommands;
import com.flutemc.link.mod.ModServer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

import java.util.Map;

@Mod(value = "flutemclink", dist = net.neoforged.api.distmarker.Dist.DEDICATED_SERVER)
public final class FluteMCLinkNeoForge implements Loader {

    // the default resolver only runs when no permission mod answers; ModCommands supplies the real fallback
    private static final PermissionNode<Boolean> LINK = node("link", true);
    private static final PermissionNode<Boolean> ADMIN = node("admin", false);
    private static final Map<String, PermissionNode<Boolean>> NODES = Map.of("flutelink.link", LINK, "flutelink.admin", ADMIN);

    private final String version;

    public FluteMCLinkNeoForge(IEventBus modBus, ModContainer container) {
        this.version = container.getModInfo().getVersion().toString();
        LinkMod mod = new LinkMod(this, FMLPaths.CONFIGDIR.get().resolve("flutemclink"));
        IEventBus bus = NeoForge.EVENT_BUS;
        bus.addListener((PermissionGatherEvent.Nodes e) -> e.addNodes(LINK, ADMIN));
        bus.addListener((RegisterCommandsEvent e) -> new ModCommands(mod).register(e.getDispatcher()));
        bus.addListener((ServerStartedEvent e) -> mod.start(e.getServer()));
        bus.addListener((ServerStoppingEvent e) -> mod.stop());
        bus.addListener((ServerTickEvent.Post e) -> mod.tick());
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) mod.join(p);
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) mod.quit(p);
        });
        bus.addListener(EventPriority.LOWEST, (LivingDeathEvent e) -> {
            if (!e.isCanceled()) mod.died(e.getEntity(), e.getSource());
        });
        bus.addListener((LivingDamageEvent.Post e) -> mod.hurt(e.getEntity(), e.getSource(), e.getInflictedDamage()));
        bus.addListener(EventPriority.LOWEST, (BreakBlockEvent e) -> {
            if (!e.isCanceled()) mod.gathered(e.getPlayer());
        });
        bus.addListener(EventPriority.LOWEST, (BlockEvent.EntityPlaceEvent e) -> {
            if (!e.isCanceled()) mod.built(e.getEntity());
        });
        bus.addListener((PlayerEvent.ItemCraftedEvent e) -> mod.crafted(e.getEntity(), e.getCrafting().getCount()));
        bus.addListener(EventPriority.LOWEST, (ServerChatEvent e) -> {
            if (!e.isCanceled()) mod.chat(e.getPlayer(), e.getRawText());
        });
    }

    private static PermissionNode<Boolean> node(String name, boolean def) {
        return new PermissionNode<>("flutelink", name, PermissionTypes.BOOLEAN, (player, uuid, ctx) -> def);
    }

    @Override public String software() { return "neoforge"; }

    @Override public String modVersion() { return version; }

    @Override public boolean hasMod(String id) { return ModList.get().isLoaded(id); }

    @Override
    public boolean allowed(CommandSourceStack source, String node, boolean fallback) {
        ServerPlayer player = source.getPlayer();
        PermissionNode<Boolean> n = NODES.get(node);
        if (player == null || n == null) return fallback;
        // NeoForge's own handler answers with the node's default: only a permission mod knows better
        boolean ownHandler = "neoforge".equals(PermissionAPI.getActivePermissionHandler().getNamespace());
        return ownHandler ? fallback : PermissionAPI.getPermission(player, n);
    }

    @Override public Economy economy(ModServer server) { return null; }

    @Override public String geyserFolder() { return "Geyser-NeoForge"; }

    @Override public boolean modernForwarding() { return false; }
}
