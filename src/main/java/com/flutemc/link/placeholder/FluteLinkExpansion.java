package com.flutemc.link.placeholder;

import com.flutemc.link.FluteMCLink;
import com.flutemc.link.api.dto.VoteGoal;
import com.flutemc.link.config.PluginConfig;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.service.VoteGoalCache;
import com.flutemc.link.task.SyncTask;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * PlaceholderAPI expansion. Registered only when PAPI is present.
 *
 * <pre>
 * — status —
 *   %flutelink_connected%                  true|false
 *   %flutelink_last_sync_ok%               true|false
 *   %flutelink_maintenance%                true|false
 *   %flutelink_queue_size%                 integer
 *   %flutelink_server_id%                  integer
 *
 * — per-player —
 *   %flutelink_balance%                    Vault balance of the viewer
 *   %flutelink_groups%                     comma-separated LuckPerms groups
 *   %flutelink_site_balance%               site balance (when a site module sends data.site_balances)
 *
 * — vote goal (empty strings when no active goal) —
 *   %flutelink_vote_goal_current%          integer
 *   %flutelink_vote_goal_target%           integer
 *   %flutelink_vote_goal_remaining%        integer
 *   %flutelink_vote_goal_percent%          integer 0..100
 *   %flutelink_vote_goal_progress%         float, e.g. "24.6"
 *   %flutelink_vote_goal_reward%           string
 *   %flutelink_vote_goal_period%           string, e.g. "monthly"
 *   %flutelink_vote_goal_resets_in%        human-readable, e.g. "3d 5h"
 *   %flutelink_vote_goal_completed%        true|false
 *   %flutelink_vote_goal_active%           true|false
 * </pre>
 */
public final class FluteLinkExpansion extends PlaceholderExpansion {

    private final FluteMCLink plugin;

    public FluteLinkExpansion(FluteMCLink plugin) {
        this.plugin = plugin;
    }

    @Override public @NotNull String getIdentifier() { return "flutelink"; }
    @Override public @NotNull String getAuthor()     { return "FluteCMS"; }
    @Override public @NotNull String getVersion()    { return plugin.getDescription().getVersion(); }
    @Override public boolean persist()               { return true; }

    @Override
    public @Nullable String onRequest(OfflinePlayer player, @NotNull String params) {
        PluginConfig cfg = plugin.config();
        SyncTask sync = plugin.syncTask();
        CommandQueue q = plugin.commandQueue();
        VoteGoalCache votes = plugin.voteGoalCache();
        String key = params.toLowerCase();

        switch (key) {
            case "connected":    return bool(cfg != null && cfg.isConfigured());
            case "last_sync_ok": return bool(sync != null && sync.lastSyncOk());
            case "maintenance":  return bool(sync != null && sync.maintenance());
            case "queue_size":   return Integer.toString(q == null ? 0 : q.size());
            case "server_id":    return Integer.toString(sync == null ? 0 : sync.serverId());

            case "site_balance": {
                if (player == null) return "0";
                Double site = plugin.siteDataCache() == null
                        ? null
                        : plugin.siteDataCache().balance(player.getUniqueId());
                return site == null ? "0" : String.format("%.2f", site);
            }
            case "balance": {
                if (player == null) return "0";
                var eco = plugin.economyBridge();
                Double bal = eco == null ? null : eco.getBalance(player);
                return bal == null ? "0" : String.format("%.2f", bal);
            }
            case "groups": {
                if (player == null) return "";
                var lp = plugin.luckPermsBridge();
                if (lp == null) return "";
                return String.join(",", lp.groupsFor(player.getUniqueId()));
            }
        }

        if (key.startsWith("vote_goal_") || "vote_goal".equals(key)) {
            Optional<VoteGoal> g = votes == null ? Optional.empty() : votes.current();
            return resolveVoteGoal(key, g);
        }
        return null;
    }

    private static String resolveVoteGoal(String key, Optional<VoteGoal> opt) {
        if (opt.isEmpty()) {
            // Empty placeholder is nicer in scoreboard lines than "null".
            return switch (key) {
                case "vote_goal_active", "vote_goal_completed" -> "false";
                case "vote_goal_current", "vote_goal_target",
                     "vote_goal_remaining", "vote_goal_percent" -> "0";
                case "vote_goal_progress" -> "0";
                default -> "";
            };
        }
        VoteGoal g = opt.get();
        return switch (key) {
            case "vote_goal_active"    -> "true";
            case "vote_goal_current"   -> intOr(g.current());
            case "vote_goal_target"    -> intOr(g.target());
            case "vote_goal_remaining" -> Integer.toString(g.remaining());
            case "vote_goal_percent"   -> Integer.toString(g.percentInt());
            case "vote_goal_progress"  -> String.format("%.1f", g.percent());
            case "vote_goal_reward"    -> g.reward() == null ? "" : g.reward();
            case "vote_goal_period"    -> g.period() == null ? "" : g.period();
            case "vote_goal_resets_in" -> humanRelative(g.resetsAt());
            case "vote_goal_completed" -> Boolean.toString(g.isCompleted());
            default -> null;
        };
    }

    private static String bool(boolean v)           { return Boolean.toString(v); }
    private static String intOr(Integer i)          { return i == null ? "0" : i.toString(); }

    /** Formats epoch-seconds-in-the-future as a short "3d 5h 12m" string. */
    private static String humanRelative(Long epochSec) {
        if (epochSec == null || epochSec <= 0) return "";
        long remaining = epochSec - Instant.now().getEpochSecond();
        if (remaining <= 0) return "0m";

        Duration d = Duration.ofSeconds(remaining);
        long days = d.toDays();
        long hours = d.minusDays(days).toHours();
        long mins = d.minusDays(days).minusHours(hours).toMinutes();

        StringBuilder sb = new StringBuilder();
        if (days > 0)                sb.append(days).append("d ");
        if (hours > 0 || days > 0)   sb.append(hours).append("h ");
        sb.append(mins).append("m");
        return sb.toString().trim();
    }
}
