package com.flutemc.link.service;

import com.flutemc.link.api.dto.VoteGoal;
import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VoteGoalCacheTest {

    private static final Gson GSON = new Gson();

    private VoteGoal goal(String json) {
        return GSON.fromJson(json, VoteGoal.class);
    }

    @Test
    void newCacheIsEmpty() {
        VoteGoalCache c = new VoteGoalCache();
        assertFalse(c.hasGoal());
        assertTrue(c.current().isEmpty());
    }

    @Test
    void updateStoresGoalWithData() {
        VoteGoalCache c = new VoteGoalCache();
        c.update(goal("{\"current\":10,\"target\":100}"));
        assertTrue(c.hasGoal());
        assertEquals(10, c.current().get().current());
    }

    @Test
    void updateWithNullClears() {
        VoteGoalCache c = new VoteGoalCache();
        c.update(goal("{\"target\":100}"));
        c.update(null);
        assertFalse(c.hasGoal());
    }

    @Test
    void updateWithEmptyGoalClears() {
        VoteGoalCache c = new VoteGoalCache();
        c.update(goal("{\"target\":100}"));
        c.update(goal("{}"));
        assertFalse(c.hasGoal(),
                "empty goal must reset the cache — CMS stopped a campaign");
    }

    @Test
    void lastWriteWins() {
        VoteGoalCache c = new VoteGoalCache();
        c.update(goal("{\"current\":10,\"target\":100}"));
        c.update(goal("{\"current\":50,\"target\":100}"));
        assertEquals(50, c.current().get().current());
    }

    @Test
    void clearResets() {
        VoteGoalCache c = new VoteGoalCache();
        c.update(goal("{\"target\":1}"));
        c.clear();
        assertFalse(c.hasGoal());
    }
}
