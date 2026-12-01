package com.flutemc.link.service;

import com.flutemc.link.config.PluginConfig;
import com.flutemc.link.config.PluginConfig.ReportSettings;
import com.flutemc.link.config.Yaml;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportsTest {

    private final UUID neo = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
    private final UUID smith = UUID.fromString("853c80ef-3c37-49fd-aa49-938b674adae6");
    private final UUID cypher = UUID.fromString("61699b2e-d327-4a01-9f1e-0ea8c3f06bc6");
    private final AuthGate gate = new AuthGate();
    private final EventBuffer events = new EventBuffer(Logger.getLogger("test"), gate);
    private final AtomicLong now = new AtomicLong(Instant.parse("2026-10-09T12:14:00Z").toEpochMilli());
    private final List<Reports.Online> online = new ArrayList<>(List.of(
            new Reports.Online(neo, "Neo"), new Reports.Online(smith, "Smith"), new Reports.Online(cypher, "Cypher")));
    private final Reports reports = new Reports(ReportSettings.DEFAULTS, events, viewer -> online, now::get);

    private Map<?, ?> data(int index) {
        return (Map<?, ?>) events.pending().get(index).get("data");
    }

    @Test
    void aReportIsTheCanonicalChatReportEvent() {
        reports.chat(neo, "not about the suspect");
        reports.chat(smith, "  ez noobs  ");
        now.addAndGet(2_000);
        reports.chat(smith, "x".repeat(300));

        assertEquals(Reports.Status.SENT, reports.submit(neo, "Neo", smith, "cheat").status());

        Map<String, Object> event = events.pending().get(0);
        assertEquals("chat.report", event.get("type"));
        assertTrue(event.get("id") instanceof String id && !id.isEmpty());
        assertEquals(Map.of("type", "minecraft", "value", neo.toString()), event.get("identity"));
        assertEquals("Neo", event.get("name"));
        Map<?, ?> data = data(0);
        assertEquals(List.of("target", "target_name", "reason", "recent_chat"), List.copyOf(data.keySet()), "no map, match, tick or stats in Minecraft");
        assertEquals(Map.of("type", "minecraft", "value", smith.toString()), data.get("target"));
        assertEquals("Smith", data.get("target_name"));
        assertEquals("cheat", data.get("reason"));
        List<?> chat = (List<?>) data.get("recent_chat");
        assertEquals(2, chat.size(), "the suspect's lines only, oldest first");
        assertEquals(Map.of("at", "2026-10-09T12:14:00Z", "text", "ez noobs"), chat.get(0));
        assertEquals(Reports.MAX_LINE, ((String) ((Map<?, ?>) chat.get(1)).get("text")).length());
    }

    @Test
    void chatKeepsTheLastLinesOfTheLastMinutesAndIsDroppedOnQuit() {
        for (int i = 1; i <= 15; i++) reports.chat(smith, "line " + i);
        reports.submit(neo, "Neo", smith, "abuse");
        List<?> chat = (List<?>) data(0).get("recent_chat");
        assertEquals(10, chat.size());
        assertEquals("line 6", ((Map<?, ?>) chat.get(0)).get("text"));

        reports.chat(cypher, "old");
        now.addAndGet(301_000);
        reports.chat(cypher, "new");
        reports.submit(neo, "Neo", cypher, "abuse");
        assertEquals(List.of(Map.of("at", "2026-10-09T12:19:01Z", "text", "new")), data(1).get("recent_chat"), "older than five minutes: gone");

        reports.forget(cypher);
        now.addAndGet(600_000);
        reports.submit(neo, "Neo", cypher, "abuse");
        assertEquals(List.of(), data(2).get("recent_chat"));
    }

    @Test
    void onePerTargetInFiveMinutesAndThreeInTenPerReporter() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        online.add(new Reports.Online(a, "A"));
        online.add(new Reports.Online(b, "B"));
        long t0 = now.get();

        assertEquals(Reports.Status.SENT, reports.submit(neo, "Neo", smith, "cheat").status());
        now.set(t0 + 299_000);
        assertEquals(new Reports.Result(Reports.Status.SAME_TARGET, 1), reports.submit(neo, "Neo", smith, "grief"));
        assertEquals(Reports.Status.SENT, reports.submit(neo, "Neo", cypher, "cheat").status());
        assertEquals(Reports.Status.SENT, reports.submit(neo, "Neo", a, "cheat").status());
        assertEquals(new Reports.Result(Reports.Status.TOO_MANY, 301), reports.submit(neo, "Neo", b, "cheat"));
        assertEquals(Reports.Status.TOO_MANY, reports.check(neo).status(), "the menu does not open either");
        reports.forget(neo);
        assertEquals(Reports.Status.TOO_MANY, reports.check(neo).status(), "a rejoin does not reset the limit");
        assertEquals(Reports.Status.SENT, reports.submit(smith, "Smith", b, "cheat").status(), "the limit is per reporter");

        now.set(t0 + 600_000);
        assertEquals(Reports.Status.SENT, reports.submit(neo, "Neo", smith, "cheat").status(), "the first one left the window");
        assertEquals(5, events.size());
    }

    @Test
    void refusesOneselfAnUnknownReasonAndAPlayerWhoLeft() {
        assertEquals(Reports.Status.REFUSED, reports.submit(neo, "Neo", neo, "cheat").status());
        assertEquals(Reports.Status.REFUSED, reports.submit(neo, "Neo", smith, "because").status());
        assertEquals(Reports.Status.GONE, reports.submit(neo, "Neo", UUID.randomUUID(), "cheat").status());
        assertEquals(0, events.size());
    }

    @Test
    void targetsAreTheOthersTheSiteMaySeeAndANameMatchesExactlyThenByPrefixThenAnywhere() {
        gate.setActive(true);
        gate.join(cypher);
        assertEquals(List.of(new Reports.Online(smith, "Smith")), reports.targets(neo), "not oneself, not a player still logging in");
        assertEquals(Reports.Status.GONE, reports.submit(neo, "Neo", cypher, "cheat").status());

        gate.login(cypher);
        online.add(new Reports.Online(UUID.randomUUID(), "Smithy"));
        assertEquals(List.of("Smith"), reports.find(neo, "smith").stream().map(Reports.Online::name).toList());
        assertEquals(List.of("Smith", "Smithy"), reports.find(neo, "Smi").stream().map(Reports.Online::name).toList());
        assertEquals(List.of("Cypher"), reports.find(neo, "phe").stream().map(Reports.Online::name).toList());
        assertEquals(List.of(), reports.find(neo, "neo"));
    }

    @Test
    void theConfigTakesReasonCodesAsWordsAndCapsTheChatLines() {
        ReportSettings s = PluginConfig.read(Yaml.flat("""
                reports:
                  enabled: false
                  reasons: [Cheat, "free text here", x-ray, cheat]   # comment
                  chat-lines: 50
                """)::get).reports();
        assertEquals(new ReportSettings(false, List.of("cheat", "x-ray"), 300, 3, 600, 20, 300), s);
        assertEquals(ReportSettings.DEFAULTS, PluginConfig.read(Yaml.flat("web-url: \"\"")::get).reports());
    }
}
