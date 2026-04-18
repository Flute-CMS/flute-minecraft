package com.flutemc.link.queue;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Thread-safe FIFO queue of pending commands with optional JSON persistence.
 *
 * Deduplication is done by command id — the CMS can resend the same command
 * across multiple sync cycles until a successful report is received, and we
 * must not execute it twice.
 */
public final class CommandQueue {

    private static final Type LIST_TYPE =
            new TypeToken<ArrayList<PendingCommand>>() {}.getType();

    private final ReentrantLock lock = new ReentrantLock();
    private final LinkedHashMap<Long, PendingCommand> pending = new LinkedHashMap<>();
    private final int maxSize;
    private final Path persistFile;
    private final boolean persistent;
    private final Gson gson;
    private final Logger log;

    public CommandQueue(int maxSize, Path persistFile, boolean persistent, Logger log) {
        this.maxSize = maxSize;
        this.persistFile = persistFile;
        this.persistent = persistent;
        this.log = log;
        this.gson = new Gson();
    }

    /**
     * Adds commands that are not already in the queue. Commands past the
     * {@code maxSize} ceiling are dropped and logged.
     */
    public int offerAll(Collection<PendingCommand> commands) {
        int accepted = 0;
        lock.lock();
        try {
            for (PendingCommand c : commands) {
                if (pending.size() >= maxSize) {
                    log.warning("[FluteMCLink] queue is full (" + maxSize + "), dropping command id=" + c.id());
                    continue;
                }
                if (pending.putIfAbsent(c.id(), c) == null) {
                    accepted++;
                }
            }
            if (accepted > 0) {
                saveLocked();
            }
        } finally {
            lock.unlock();
        }
        return accepted;
    }

    /**
     * Removes and returns up to {@code n} commands in insertion order.
     */
    public List<PendingCommand> pollBatch(int n) {
        List<PendingCommand> out = new ArrayList<>(n);
        lock.lock();
        try {
            Iterator<Map.Entry<Long, PendingCommand>> it = pending.entrySet().iterator();
            while (it.hasNext() && out.size() < n) {
                out.add(it.next().getValue());
                it.remove();
            }
            if (!out.isEmpty()) {
                saveLocked();
            }
        } finally {
            lock.unlock();
        }
        return out;
    }

    /** Re-insert a command at the tail (used when execution failed and we want to retry). */
    public void requeue(PendingCommand cmd) {
        lock.lock();
        try {
            if (pending.size() < maxSize) {
                pending.putIfAbsent(cmd.id(), cmd);
                saveLocked();
            }
        } finally {
            lock.unlock();
        }
    }

    public int size() {
        lock.lock();
        try {
            return pending.size();
        } finally {
            lock.unlock();
        }
    }

    public void load() {
        if (!persistent || !Files.exists(persistFile)) {
            return;
        }
        try {
            String json = Files.readString(persistFile, StandardCharsets.UTF_8);
            List<PendingCommand> restored = gson.fromJson(json, LIST_TYPE);
            if (restored != null) {
                lock.lock();
                try {
                    for (PendingCommand c : restored) {
                        pending.putIfAbsent(c.id(), c);
                    }
                } finally {
                    lock.unlock();
                }
                log.info("[FluteMCLink] restored " + restored.size() + " pending commands from disk");
            }
        } catch (IOException | RuntimeException e) {
            log.log(Level.WARNING, "[FluteMCLink] failed to load queue state", e);
        }
    }

    public void save() {
        lock.lock();
        try {
            saveLocked();
        } finally {
            lock.unlock();
        }
    }

    private void saveLocked() {
        if (!persistent) return;
        try {
            Files.createDirectories(persistFile.getParent());
            Path tmp = persistFile.resolveSibling(persistFile.getFileName() + ".tmp");
            String json = gson.toJson(new ArrayList<>(pending.values()));
            Files.writeString(tmp, json, StandardCharsets.UTF_8);
            Files.move(tmp, persistFile,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.log(Level.WARNING, "[FluteMCLink] failed to persist queue", e);
        }
    }
}
