package com.flutemc.link.queue;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/** Delivery rules of PROTOCOL.md §4.1 on the plugin side: ack statuses, deferral without a local copy, dedupe, delay, expiry. */
class CommandQueueTest {

    private static final Logger LOG = Logger.getLogger("test");
    private static final long NOW = System.currentTimeMillis();
    private static final String UUID1 = "069a79f4-44e9-4726-a5be-fca90e38aaf5";

    private static LinkCommand wire(String json) {
        return LinkCommand.fromWire(JsonParser.parseString(json).getAsJsonObject(), NOW);
    }

    private static LinkCommand raw(long id, String token) {
        return wire("{\"id\":" + id + ",\"claim_token\":\"" + token + "\",\"kind\":\"raw\",\"command\":\"say hi\"}");
    }

    private static LinkCommand online(long id) {
        return wire("{\"id\":" + id + ",\"claim_token\":\"t\",\"kind\":\"action\",\"action\":\"notify.player\","
                + "\"args\":{\"text\":\"x\"},\"player\":{\"identity\":{\"type\":\"minecraft\",\"value\":\"" + UUID1
                + "\"},\"name\":\"Notch\"},\"require_online\":true}");
    }

    @Test
    void parsesTheWireCommand() {
        LinkCommand c = wire("""
                {"id": 19, "claim_token": "4c", "kind": "action", "command": null,
                 "action": "group.add", "args": {"group": "vip", "expires_at": "2026-10-01T00:00:00+00:00"},
                 "player": {"identity": {"type": "minecraft", "value": "%s"}, "name": "Notch"},
                 "require_online": false, "delay": 7, "expires_at": "2026-09-24T12:00:00+00:00", "attempt": 1}
                """.formatted(UUID1));
        assertEquals(19, c.id());
        assertEquals("4c", c.claimToken());
        assertEquals("group.add", c.action());
        assertEquals("vip", c.args().get("group"));
        assertEquals(UUID1, c.playerUuid());
        assertEquals("Notch", c.playerName());
        assertEquals(NOW + 7000, c.notBefore());
        assertEquals(java.time.Instant.parse("2026-09-24T12:00:00Z").toEpochMilli(), c.expiresAt());
    }

    @Test
    void steamIdentityIsNotTakenForAMinecraftUuid() {
        LinkCommand c = wire("{\"id\":1,\"kind\":\"raw\",\"command\":\"x\",\"player\":{\"identity\":"
                + "{\"type\":\"steam\",\"value\":\"76561198000000001\"}}}");
        assertNull(c.playerUuid());
    }

    @Test
    void offlineIdentityIsTakenForTheMinecraftUuid() {
        String offline = "b50ad385-829d-3141-a216-7e7d7539ba7f";
        LinkCommand c = wire("{\"id\":1,\"kind\":\"raw\",\"command\":\"x\",\"player\":{\"identity\":"
                + "{\"type\":\"minecraft_offline\",\"value\":\"" + offline + "\"}}}");
        assertEquals(offline, c.playerUuid());
    }

    @Test
    void executedCommandIsAckedDoneWithItsClaimToken() {
        CommandQueue q = new CommandQueue(100, null, LOG);
        assertTrue(q.offer(raw(1, "a"), NOW));
        List<LinkCommand> ready = q.takeReady(NOW, 10, c -> true);
        assertEquals(1, ready.size());
        q.complete(ready.get(0), true, null, NOW);

        List<CommandQueue.Ack> acks = q.pendingAcks(100);
        assertEquals(List.of(new CommandQueue.Ack(1, "a", "done", null, null)), acks);
        assertEquals(Map.of("id", 1L, "claim_token", "a", "status", "done"), acks.get(0).toWire());
        q.confirmAcks(acks);
        assertTrue(q.pendingAcks(100).isEmpty());
    }

    @Test
    void redeliveryOfAnExecutedIdIsAckedDoneAndNotRunAgain() {
        CommandQueue q = new CommandQueue(100, null, LOG);
        q.offer(raw(5, "first"), NOW);
        q.complete(q.takeReady(NOW, 10, c -> true).get(0), true, null, NOW);
        q.confirmAcks(q.pendingAcks(100));

        assertFalse(q.offer(raw(5, "second"), NOW + 1000), "must not queue it again");
        assertTrue(q.takeReady(NOW + 1000, 10, c -> true).isEmpty());
        assertEquals(List.of(new CommandQueue.Ack(5, "second", "done", null, null)), q.pendingAcks(100));
    }

    @Test
    void dedupeWindowIs24Hours() {
        CommandQueue q = new CommandQueue(100, null, LOG);
        q.offer(raw(5, "a"), NOW);
        q.complete(q.takeReady(NOW, 10, c -> true).get(0), true, null, NOW);
        q.prune(NOW + CommandQueue.DEDUPE_MILLIS + 1);
        assertFalse(q.wasExecuted(5));
    }

    @Test
    void reclaimedPendingCommandKeepsOnlyTheNewestToken() {
        CommandQueue q = new CommandQueue(100, null, LOG);
        q.offer(raw(3, "old"), NOW);
        assertFalse(q.offer(raw(3, "new"), NOW));
        LinkCommand c = q.takeReady(NOW, 10, x -> true).get(0);
        assertEquals("new", c.claimToken());
    }

    @Test
    void delayIsHonoured() {
        CommandQueue q = new CommandQueue(100, null, LOG);
        q.offer(wire("{\"id\":2,\"claim_token\":\"t\",\"kind\":\"raw\",\"command\":\"x\",\"delay\":5}"), NOW);
        assertTrue(q.takeReady(NOW + 4999, 10, c -> true).isEmpty());
        assertEquals(1, q.takeReady(NOW + 5000, 10, c -> true).size());
    }

    @Test
    void expiredCommandIsAckedFailedExpiredAndNeverRuns() {
        CommandQueue q = new CommandQueue(100, null, LOG);
        LinkCommand c = wire("{\"id\":4,\"claim_token\":\"t\",\"kind\":\"raw\",\"command\":\"x\","
                + "\"expires_at\":\"2026-09-23T12:00:00+00:00\"}");
        q.offer(c, NOW);
        assertTrue(q.takeReady(c.expiresAt() + 1, 10, x -> true).isEmpty());
        assertEquals(List.of(new CommandQueue.Ack(4, "t", "failed", "expired", null)), q.pendingAcks(100));
        assertEquals(0, q.size());
    }

    @Test
    void offlinePlayerIsDeferredAndNotKeptLocally() {
        CommandQueue q = new CommandQueue(100, null, LOG);
        q.offer(online(9), NOW);

        assertTrue(q.takeReady(NOW, 10, c -> false).isEmpty());
        assertEquals(List.of(new CommandQueue.Ack(9, "t", "deferred", "player_offline", null)), q.pendingAcks(100),
                "require_online: no retry_in, the site re-delivers it at the join-triggered sync");
        assertEquals(Map.of("id", 9L, "claim_token", "t", "status", "deferred", "reason", "player_offline"),
                q.pendingAcks(100).get(0).toWire());
        assertEquals(0, q.size(), "no local copy");
        q.confirmAcks(q.pendingAcks(100));

        assertTrue(q.takeReady(NOW + 60_000, 10, c -> true).isEmpty(), "the join alone runs nothing");
        assertTrue(q.pendingAcks(100).isEmpty());
    }

    @Test
    void joinSyncRedeliversAndItRunsOnce() {
        CommandQueue q = new CommandQueue(100, null, LOG);
        q.offer(online(9), NOW);
        q.takeReady(NOW, 10, c -> false);                 // offline -> deferred, dropped
        q.confirmAcks(q.pendingAcks(100));

        LinkCommand again = online(9);                     // early sync after the join: the site offers it again
        again.claimToken = "t2";
        assertTrue(q.offer(again, NOW + 2000));
        List<LinkCommand> ready = q.takeReady(NOW + 2000, 10, c -> true);
        assertEquals(1, ready.size());
        q.complete(ready.get(0), true, null, NOW + 2000);
        assertEquals(List.of(new CommandQueue.Ack(9, "t2", "done", null, null)), q.pendingAcks(100));
        q.confirmAcks(q.pendingAcks(100));

        LinkCommand third = online(9);                     // lost ack -> re-delivered: done, not run again
        third.claimToken = "t3";
        assertFalse(q.offer(third, NOW + 3000));
        assertTrue(q.takeReady(NOW + 3000, 10, c -> true).isEmpty());
        assertEquals(List.of(new CommandQueue.Ack(9, "t3", "done", null, null)), q.pendingAcks(100));
    }

    @Test
    void commandCancelledOnTheSiteWhileThePlayerWasAwayNeverRuns() {
        CommandQueue q = new CommandQueue(100, null, LOG);
        q.offer(online(9), NOW);
        q.takeReady(NOW, 10, c -> false);
        q.confirmAcks(q.pendingAcks(100));
        // The admin cancels #9 on the site: it is never offered again. The player joins.
        for (long t = NOW; t < NOW + 10_000; t += 1000) assertTrue(q.takeReady(t, 10, c -> true).isEmpty());
        assertFalse(q.wasExecuted(9));
    }

    @Test
    void actionThatFindsItsPlayerGoneIsDeferredWithARetryHint() {
        CommandQueue q = new CommandQueue(100, null, LOG);
        q.offer(raw(11, "t"), NOW);
        LinkCommand c = q.takeReady(NOW, 10, x -> true).get(0);
        q.defer(c);
        assertEquals(List.of(new CommandQueue.Ack(11, "t", "deferred", "player_offline", CommandQueue.DEFER_RETRY_SECONDS)),
                q.pendingAcks(100), "no require_online: the site can't see the player is needed, hold it a while");
        assertEquals(0, q.size());
    }

    @Test
    void localCommandWaitsForItsPlayer() {
        CommandQueue q = new CommandQueue(100, null, LOG);
        q.offer(new LinkCommand(-1, LinkCommand.RAW, "say hi", null, null, UUID1, "Notch", true, NOW, 0), NOW);
        assertTrue(q.takeReady(NOW, 10, c -> false).isEmpty());
        assertEquals(1, q.waitingForJoin());
        assertEquals(1, q.takeReady(NOW + 1000, 10, c -> true).size());
        assertTrue(q.pendingAcks(100).isEmpty());
    }

    @Test
    void newerAckForTheSameIdSurvivesConfirmationOfTheOlder() {
        CommandQueue q = new CommandQueue(100, null, LOG);
        q.offer(online(9), NOW);
        q.takeReady(NOW, 10, c -> false);                 // deferred
        List<CommandQueue.Ack> sent = q.pendingAcks(100);
        q.offer(online(9), NOW);                           // re-delivered while the deferred ack was in flight
        q.complete(q.takeReady(NOW, 10, x -> true).get(0), true, null, NOW);
        q.confirmAcks(sent);
        assertEquals("done", q.pendingAcks(100).get(0).status());
    }

    @Test
    void failedCommandMayRunAgainOnRedelivery() {
        CommandQueue q = new CommandQueue(100, null, LOG);
        q.offer(raw(6, "a"), NOW);
        q.complete(q.takeReady(NOW, 10, c -> true).get(0), false, "Unknown command", NOW);
        assertEquals(new CommandQueue.Ack(6, "a", "failed", "Unknown command", null), q.pendingAcks(100).get(0));
        assertTrue(q.offer(raw(6, "b"), NOW), "a failed attempt is retried by the site");
    }

    @Test
    void localCommandsAreNeverAcked() {
        CommandQueue q = new CommandQueue(100, null, LOG);
        LinkCommand local = new LinkCommand(-1, LinkCommand.RAW, "say local", null, null, null, null, false, NOW, 0);
        q.offer(local, NOW);
        q.complete(q.takeReady(NOW, 10, c -> true).get(0), true, null, NOW);
        assertTrue(q.pendingAcks(100).isEmpty());
    }

    @Test
    void stateSurvivesARestart(@TempDir Path dir) {
        Path file = dir.resolve("queue.json");
        CommandQueue q = new CommandQueue(100, file, LOG);
        q.offer(raw(1, "a"), NOW);
        q.complete(q.takeReady(NOW, 10, c -> true).get(0), true, null, NOW);
        q.offer(online(9), NOW);
        q.save();

        CommandQueue restored = new CommandQueue(100, file, LOG);
        restored.load();
        assertEquals(1, restored.size());
        assertEquals(1, restored.pendingAcks(100).size());
        assertTrue(restored.wasExecuted(1));
        LinkCommand back = restored.takeReady(NOW, 10, c -> true).get(0);
        assertEquals("Notch", back.playerName());
        assertEquals("x", back.args().get("text"));
    }

    @Test
    void siteCommandParkedByAnOlderVersionIsDroppedOnLoad(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("queue.json");
        java.nio.file.Files.writeString(file, "{\"pending\":[{\"id\":9,\"claimToken\":\"t\",\"kind\":\"raw\","
                + "\"command\":\"say x\",\"requireOnline\":true,\"waitingForJoin\":true}],\"executed\":{},\"acks\":[]}");
        CommandQueue restored = new CommandQueue(100, file, LOG);
        restored.load();
        assertEquals(0, restored.size(), "the site re-delivers it if it is still wanted");
    }

    @Test
    void fullQueueLeavesCommandsOnTheSite() {
        CommandQueue q = new CommandQueue(1, null, LOG);
        assertTrue(q.offer(raw(1, "a"), NOW));
        assertFalse(q.offer(raw(2, "b"), NOW));
        assertTrue(q.pendingAcks(10).isEmpty(), "no ack: the site re-offers it after the claim timeout");
    }
}
