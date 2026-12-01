package com.flutemc.link.action;

import java.util.UUID;

/** A chat mute kept by a plugin that has an API for it and fires no event of its own. */
public interface Mutes {

    String source();

    boolean mute(UUID player, String reason, long seconds);

    boolean unmute(UUID player);
}
