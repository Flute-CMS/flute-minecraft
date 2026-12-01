package com.flutemc.link.spi;

import org.bukkit.entity.Player;

import java.util.Map;

/**
 * Extension point: let 3rd-party plugins attach arbitrary per-player fields
 * to the sync payload under {@code players[].extra.<namespace>}.
 *
 * <p>Contributors are called on the <b>main server thread</b>, just before
 * each sync cycle's snapshot is serialised. They should return cheap,
 * deterministic data — expensive lookups must be cached on the contributor's
 * side.
 *
 * <p>Register via {@link com.flutemc.link.api.FluteLinkAPI#registerDataContributor}.
 * A {@code null} or empty map return value skips the player's namespace for
 * that tick.
 */
public interface DataContributor {

    /**
     * Unique namespace — the returned map is serialised under
     * {@code players[].extra.<namespace>} in the sync payload. Must be a
     * valid JSON key and SHOULD follow reverse-DNS to avoid collisions
     * (e.g. {@code "com.example.ranks"}).
     */
    String namespace();

    /**
     * Produce contributor-specific data for {@code player}. Return
     * {@code null} or an empty map to skip this player.
     */
    Map<String, Object> contribute(Player player);
}
