package com.flutemc.link.api.dto;

import com.google.gson.annotations.SerializedName;

/**
 * Optional sync-response field describing the site's current vote milestone —
 * e.g. "monthly goal: 500 votes for a diamond reward". Plugins like PAPI
 * expansions / scoreboards / bossbars typically render it in real time.
 *
 * <p>All fields are nullable; the CMS sends a partial object when only some
 * data is known.
 */
public final class VoteGoal {

    @SerializedName("current")    private Integer current;
    @SerializedName("target")     private Integer target;
    @SerializedName("reward")     private String reward;
    @SerializedName("period")     private String period;     // "monthly", "weekly", …
    @SerializedName("resets_at")  private Long resetsAt;     // epoch seconds

    public Integer current()    { return current; }
    public Integer target()     { return target; }
    public String reward()      { return reward; }
    public String period()      { return period; }
    public Long resetsAt()      { return resetsAt; }

    /**
     * @return votes still required, clamped to 0.
     */
    public int remaining() {
        int c = current == null ? 0 : current;
        int t = target == null ? 0 : target;
        return Math.max(0, t - c);
    }

    /**
     * @return progress as integer percent [0..100]. Returns 0 when target is
     *         undefined or zero, 100 when current ≥ target.
     */
    public int percentInt() {
        if (target == null || target <= 0) return 0;
        int c = current == null ? 0 : current;
        if (c >= target) return 100;
        return (int) Math.round(100.0 * c / target);
    }

    /**
     * @return progress as float percent with up to two decimals.
     */
    public double percent() {
        if (target == null || target <= 0) return 0.0;
        int c = current == null ? 0 : current;
        double raw = 100.0 * c / target;
        return Math.min(100.0, Math.round(raw * 100.0) / 100.0);
    }

    public boolean isCompleted() {
        int c = current == null ? 0 : current;
        int t = target == null ? 0 : target;
        return t > 0 && c >= t;
    }

    /**
     * @return {@code true} when at least one of target/reward/resetsAt is set,
     *         i.e. the CMS actually sent a goal this cycle.
     */
    public boolean hasData() {
        return (target != null && target > 0)
                || reward != null
                || resetsAt != null;
    }
}
