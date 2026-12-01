package com.flutemc.link.mod;

import com.flutemc.link.platform.GameServer;
import com.flutemc.link.platform.Text;
import com.mojang.brigadier.ParseResults;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.UserBanListEntry;

import java.util.Date;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A vanilla dedicated server: one main thread, which drains {@link #tick} each server tick; site calls and
 * timers on a daemon thread of our own.
 */
public final class ModServer implements GameServer {

    private final MinecraftServer server;
    private final Logger log;
    private final Queue<Runnable> ticks = new ConcurrentLinkedQueue<>();
    private final ScheduledExecutorService async = Executors.newScheduledThreadPool(2, r -> {
        Thread t = new Thread(r, "FluteMCLink");
        t.setDaemon(true);
        return t;
    });

    public ModServer(MinecraftServer server, Logger log) {
        this.server = server;
        this.log = log;
    }

    public MinecraftServer server() { return server; }

    /** Runs what was queued for the main thread; called at the end of every server tick. */
    public void tick() {
        for (Runnable r; (r = ticks.poll()) != null; ) {
            try {
                r.run();
            } catch (RuntimeException e) {
                log.log(Level.WARNING, "task on the server thread failed", e);
            }
        }
    }

    public void shutdown() {
        async.shutdownNow();
    }

    ServerPlayer player(UUID uuid) {
        return server.getPlayerList().getPlayer(uuid);
    }

    @Override public void runGlobal(Runnable task) { ticks.add(task); }

    @Override
    public void runFor(UUID player, Runnable task, Runnable retired) {
        ticks.add(() -> (player(player) != null ? task : retired).run());
    }

    @Override
    public void runAsync(Runnable task) {
        async.execute(() -> {
            try {
                task.run();
            } catch (RuntimeException e) {
                log.log(Level.WARNING, "background task failed", e);
            }
        });
    }

    @Override
    public Task runAsyncLater(Runnable task, long seconds) {
        var f = async.schedule(task, Math.max(1, seconds), TimeUnit.SECONDS);
        return () -> f.cancel(false);
    }

    @Override public boolean isOnline(UUID player) { return player(player) != null; }

    @Override
    public String name(UUID uuid) {
        ServerPlayer p = player(uuid);
        if (p != null) return p.getPlainTextName();
        return server.services().nameToIdCache().get(uuid).map(NameAndId::name).orElse(null);
    }

    @Override
    public String language(UUID uuid) {
        ServerPlayer p = player(uuid);
        return p == null ? "" : p.clientInformation().language();
    }

    @Override
    public void send(UUID uuid, Text text) {
        ServerPlayer p = player(uuid);
        if (p != null) p.sendSystemMessage(TextRenderer.render(text));
    }

    @Override
    public void title(UUID uuid, Text title, Text subtitle, int fadeIn, int stay, int fadeOut) {
        ServerPlayer p = player(uuid);
        if (p == null) return;
        p.connection.send(new ClientboundSetTitlesAnimationPacket(fadeIn, stay, fadeOut));
        if (!subtitle.isEmpty()) p.connection.send(new ClientboundSetSubtitleTextPacket(TextRenderer.render(subtitle)));
        p.connection.send(new ClientboundSetTitleTextPacket(TextRenderer.render(title)));
    }

    @Override
    public void kick(UUID uuid, Text reason) {
        ServerPlayer p = player(uuid);
        if (p != null) p.connection.disconnect(TextRenderer.render(reason));
    }

    @Override
    public void broadcast(Text text) {
        server.getPlayerList().broadcastSystemMessage(TextRenderer.render(text), false);
    }

    /** False when no command of that name exists, like Bukkit's dispatchCommand. */
    @Override
    public boolean dispatch(String command) {
        String line = command.startsWith("/") ? command.substring(1) : command;
        CommandSourceStack console = server.createCommandSourceStack();
        ParseResults<CommandSourceStack> parsed = server.getCommands().getDispatcher().parse(line, console);
        if (parsed.getContext().getNodes().isEmpty()) return false;
        server.getCommands().performCommand(parsed, line);
        return true;
    }

    @Override
    public void ban(UUID uuid, String name, String reason, long seconds, String source) {
        Date expires = seconds > 0 ? new Date(System.currentTimeMillis() + seconds * 1000L) : null;
        server.getPlayerList().getBans().add(new UserBanListEntry(new NameAndId(uuid, name == null ? "" : name),
                new Date(), source, expires, reason.isEmpty() ? null : reason));
    }

    @Override
    public void pardon(UUID uuid, String name) {
        server.getPlayerList().getBans().remove(new NameAndId(uuid, name == null ? "" : name));
    }
}
