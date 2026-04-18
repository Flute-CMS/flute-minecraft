package com.flutemc.link.queue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class CommandQueueTest {

    private static final Logger LOG = Logger.getLogger("CommandQueueTest");

    private PendingCommand cmd(long id, String command) {
        return new PendingCommand(id, null, null, command, false);
    }

    @Test
    void offersAndPollsInOrder(@TempDir Path tmp) {
        CommandQueue q = new CommandQueue(100, tmp.resolve("q.json"), false, LOG);
        q.offerAll(List.of(cmd(1, "a"), cmd(2, "b"), cmd(3, "c")));
        assertEquals(3, q.size());
        List<PendingCommand> batch = q.pollBatch(2);
        assertEquals(2, batch.size());
        assertEquals(1, batch.get(0).id());
        assertEquals(2, batch.get(1).id());
        assertEquals(1, q.size());
    }

    @Test
    void deduplicatesById(@TempDir Path tmp) {
        CommandQueue q = new CommandQueue(100, tmp.resolve("q.json"), false, LOG);
        q.offerAll(List.of(cmd(1, "a"), cmd(1, "duplicate-same-id")));
        assertEquals(1, q.size());
        PendingCommand only = q.pollBatch(10).get(0);
        assertEquals("a", only.command(),
                "first offer wins; duplicate is dropped");
    }

    @Test
    void dropsWhenFull(@TempDir Path tmp) {
        CommandQueue q = new CommandQueue(2, tmp.resolve("q.json"), false, LOG);
        int accepted = q.offerAll(List.of(cmd(1, "a"), cmd(2, "b"), cmd(3, "c")));
        assertEquals(2, accepted);
        assertEquals(2, q.size());
    }

    @Test
    void requeuePutsCommandBack(@TempDir Path tmp) {
        CommandQueue q = new CommandQueue(100, tmp.resolve("q.json"), false, LOG);
        q.offerAll(List.of(cmd(1, "a")));
        PendingCommand pulled = q.pollBatch(1).get(0);
        assertEquals(0, q.size());
        q.requeue(pulled);
        assertEquals(1, q.size());
    }

    @Test
    void persistsAndReloadsFromDisk(@TempDir Path tmp) throws IOException {
        Path file = tmp.resolve("q.json");

        CommandQueue a = new CommandQueue(100, file, true, LOG);
        a.offerAll(List.of(cmd(42, "hello"), cmd(43, "world")));
        a.save();
        assertTrue(file.toFile().exists());

        CommandQueue b = new CommandQueue(100, file, true, LOG);
        b.load();
        assertEquals(2, b.size());
        List<PendingCommand> all = b.pollBatch(10);
        assertEquals(42, all.get(0).id());
        assertEquals("hello", all.get(0).command());
        assertEquals(43, all.get(1).id());
    }

    @Test
    void pollBatchOnEmptyQueueReturnsEmpty(@TempDir Path tmp) {
        CommandQueue q = new CommandQueue(100, tmp.resolve("q.json"), false, LOG);
        assertTrue(q.pollBatch(5).isEmpty());
    }

    @Test
    void loadWithMissingFileIsNoop(@TempDir Path tmp) {
        CommandQueue q = new CommandQueue(100, tmp.resolve("missing.json"), true, LOG);
        q.load(); // must not throw
        assertEquals(0, q.size());
    }
}
