package com.flutemc.link.api.dto;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VoteGoalTest {

    private static final Gson GSON = new Gson();

    @Test
    void parsesFullPayload() {
        String json = """
                {
                  "current": 327,
                  "target": 500,
                  "reward": "Diamond Helmet",
                  "period": "monthly",
                  "resets_at": 1730419200
                }
                """;
        VoteGoal g = GSON.fromJson(json, VoteGoal.class);

        assertEquals(327, g.current());
        assertEquals(500, g.target());
        assertEquals("Diamond Helmet", g.reward());
        assertEquals("monthly", g.period());
        assertEquals(1730419200L, g.resetsAt());
        assertTrue(g.hasData());
    }

    @Test
    void remainingIsClampedToZero() {
        VoteGoal g = GSON.fromJson("{\"current\":600,\"target\":500}", VoteGoal.class);
        assertEquals(0, g.remaining());
        assertTrue(g.isCompleted());
    }

    @Test
    void remainingComputesCorrectly() {
        VoteGoal g = GSON.fromJson("{\"current\":123,\"target\":500}", VoteGoal.class);
        assertEquals(377, g.remaining());
        assertFalse(g.isCompleted());
    }

    @Test
    void percentIntOutputs0To100() {
        VoteGoal g = GSON.fromJson("{\"current\":250,\"target\":500}", VoteGoal.class);
        assertEquals(50, g.percentInt());
        assertEquals(50.0, g.percent(), 0.001);

        g = GSON.fromJson("{\"current\":0,\"target\":0}", VoteGoal.class);
        assertEquals(0, g.percentInt());
        assertEquals(0.0, g.percent(), 0.001);

        g = GSON.fromJson("{\"current\":1000,\"target\":100}", VoteGoal.class);
        assertEquals(100, g.percentInt(), "clamped to 100 when over");
        assertEquals(100.0, g.percent(), 0.001);
    }

    @Test
    void hasDataTrueWhenAnyFieldSet() {
        assertFalse(GSON.fromJson("{}", VoteGoal.class).hasData());
        assertTrue(GSON.fromJson("{\"target\":100}", VoteGoal.class).hasData());
        assertTrue(GSON.fromJson("{\"reward\":\"x\"}", VoteGoal.class).hasData());
        assertTrue(GSON.fromJson("{\"resets_at\":1}", VoteGoal.class).hasData());
    }

    @Test
    void missingFieldsStayNull() {
        VoteGoal g = GSON.fromJson("{}", VoteGoal.class);
        assertNull(g.current());
        assertNull(g.target());
        assertNull(g.reward());
        assertNull(g.period());
        assertNull(g.resetsAt());
        assertEquals(0, g.remaining());
        assertEquals(0, g.percentInt());
    }
}
