package com.flutemc.link.service;

import com.flutemc.link.api.dto.VoteGoal;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Thread-safe holder for the latest {@link VoteGoal} delivered by the CMS.
 *
 * <p>Populated from {@link com.flutemc.link.task.SyncTask} on every successful
 * sync cycle; read from async threads (PlaceholderAPI requests, scoreboards,
 * bossbars) — hence the atomic reference.
 *
 * <p>A {@code null} slot means the CMS has never delivered a goal or the goal
 * field was absent / empty in the latest response.
 */
public final class VoteGoalCache {

    private final AtomicReference<VoteGoal> latest = new AtomicReference<>();

    /**
     * Stores {@code goal} only when it actually contains data; a
     * {@code null} or empty goal resets the cache to "no active goal".
     */
    public void update(VoteGoal goal) {
        if (goal == null || !goal.hasData()) {
            latest.set(null);
            return;
        }
        latest.set(goal);
    }

    public Optional<VoteGoal> current() {
        return Optional.ofNullable(latest.get());
    }

    public boolean hasGoal() {
        VoteGoal g = latest.get();
        return g != null && g.hasData();
    }

    public void clear() {
        latest.set(null);
    }
}
