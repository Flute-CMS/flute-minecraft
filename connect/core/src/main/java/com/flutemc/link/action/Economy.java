package com.flutemc.link.action;

import java.util.UUID;

/** A server economy that keeps accounts for offline players too. */
public interface Economy {

    boolean isEnabled();

    /** Adds {@code delta} (negative to take); false when the economy refused. */
    boolean applyDelta(UUID player, double delta);

    /** Null when unknown. */
    Double balance(UUID player);
}
