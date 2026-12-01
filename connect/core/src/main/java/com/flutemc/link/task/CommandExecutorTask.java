package com.flutemc.link.task;

import com.flutemc.link.action.ActionExecutor;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.queue.LinkCommand;
import com.flutemc.link.platform.GameServer;
import com.flutemc.link.service.AuthGate;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Drain on the global thread, every tick: runs up to {@code commandsPerTick} ready commands and records each
 * outcome as an ack; the sync task delivers the acks. A command that touches its online player runs in
 * that player's region; if they leave before it starts, it is deferred.
 */
public final class CommandExecutorTask implements Runnable {

    private final Logger log;
    private final GameServer server;
    private final CommandQueue queue;
    private final ActionExecutor executor;
    private final int perTick;
    private final boolean debug;
    private final AuthGate gate;
    private final AtomicBoolean saveQueued = new AtomicBoolean();

    public CommandExecutorTask(Logger log, GameServer server, CommandQueue queue, ActionExecutor executor,
                               int perTick, boolean debug, AuthGate gate) {
        this.log = log;
        this.server = server;
        this.gate = gate;
        this.queue = queue;
        this.executor = executor;
        this.perTick = perTick;
        this.debug = debug;
    }

    @Override
    public void run() {
        List<LinkCommand> batch = queue.takeReady(System.currentTimeMillis(), perTick, this::isOnline);
        for (LinkCommand c : batch) {
            UUID uuid = uuid(c);
            if (gate.isPending(uuid)) {   // not logged in to the auth plugin yet: could be anybody
                finish(c, ActionExecutor.Result.defer());
                continue;
            }
            if (ActionExecutor.runsOnPlayer(c) && uuid != null && server.isOnline(uuid)) {
                server.runFor(uuid, () -> execute(c), () -> finish(c, ActionExecutor.Result.defer()));
            } else {
                execute(c);
            }
        }
    }

    private void execute(LinkCommand c) {
        if (debug) log.info("executing " + c.describe());
        executor.execute(c).whenComplete((result, err) -> {
            if (err != null) {
                log.log(Level.WARNING, "command " + c.describe() + " crashed", err);
                queue.complete(c, false, err.getClass().getSimpleName(), System.currentTimeMillis());
                saveSoon();
            } else {
                finish(c, result);
            }
        });
    }

    private void finish(LinkCommand c, ActionExecutor.Result result) {
        long now = System.currentTimeMillis();
        if (result.deferred()) {
            queue.defer(c, result.reason(), result.retryIn(), now);
        } else {
            if (!result.ok()) log.warning("command " + c.describe() + " failed: " + result.reason());
            queue.complete(c, result.ok(), result.reason(), now);
        }
        saveSoon();
    }

    /** Written off the tick right after the outcome: a crash before the write could run a command twice. */
    private void saveSoon() {
        if (saveQueued.compareAndSet(false, true)) {
            server.runAsync(() -> {
                saveQueued.set(false);
                queue.save();
            });
        }
    }

    private boolean isOnline(LinkCommand c) {
        if (c.playerUuid() == null) return true;   // no player attached: nothing to wait for
        UUID uuid = uuid(c);
        return uuid != null && server.isOnline(uuid) && !gate.isPending(uuid);
    }

    private static UUID uuid(LinkCommand c) {
        if (c.playerUuid() == null) return null;
        try {
            return UUID.fromString(c.playerUuid());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
