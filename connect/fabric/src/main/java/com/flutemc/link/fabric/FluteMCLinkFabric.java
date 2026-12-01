package com.flutemc.link.fabric;

import com.flutemc.link.action.Economy;
import com.flutemc.link.config.ProxyForwarding;
import com.flutemc.link.mod.LinkMod;
import com.flutemc.link.mod.Loader;
import com.flutemc.link.mod.ModCommands;
import com.flutemc.link.mod.ModServer;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.permission.v1.PermissionContextOwner;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

public final class FluteMCLinkFabric implements DedicatedServerModInitializer, Loader {

    @Override
    public void onInitializeServer() {
        LinkMod mod = new LinkMod(this, FabricLoader.getInstance().getConfigDir().resolve("flutemclink"));
        CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> new ModCommands(mod).register(dispatcher));
        ServerLifecycleEvents.SERVER_STARTED.register(mod::start);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> mod.stop());
        ServerTickEvents.END_SERVER_TICK.register(server -> mod.tick());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> mod.join(handler.player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> mod.quit(handler.player));
        ServerLivingEntityEvents.AFTER_DEATH.register(mod::died);
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> mod.hurt(entity, source, taken));
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> mod.gathered(player));
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> mod.chat(sender, message.signedContent()));
    }

    @Override public String software() { return "fabric"; }

    @Override
    public String modVersion() {
        return FabricLoader.getInstance().getModContainer("flutemclink")
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("dev");
    }

    @Override public boolean hasMod(String id) { return FabricLoader.getInstance().isModLoaded(id); }

    @Override
    public boolean allowed(CommandSourceStack source, String node, boolean fallback) {
        int dot = node.indexOf('.');
        return ((PermissionContextOwner) source).checkPermission(
                Identifier.fromNamespaceAndPath(node.substring(0, dot), node.substring(dot + 1)), fallback);
    }

    @Override
    public Economy economy(ModServer server) {
        return hasMod("common-economy-api") ? CommonEconomyBridge.find(server) : null;
    }

    @Override public String geyserFolder() { return "Geyser-Fabric"; }

    @Override
    public boolean modernForwarding() {
        return hasMod("fabricproxy-lite") && ProxyForwarding.fabricProxyLite(
                FabricLoader.getInstance().getConfigDir().resolve("FabricProxy-Lite.toml"));
    }
}
