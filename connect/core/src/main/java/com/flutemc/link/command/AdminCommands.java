package com.flutemc.link.command;

import com.flutemc.link.action.ActionExecutor;
import com.flutemc.link.config.PluginConfig;
import com.flutemc.link.i18n.MessageBundle;
import com.flutemc.link.platform.Text;
import com.flutemc.link.queue.CommandQueue;
import com.flutemc.link.service.BedrockTrust;
import com.flutemc.link.task.SyncTask;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** The texts of {@code /flutelink setup|status|sync|queue}; admin output is English. */
public final class AdminCommands {

    public static final List<String> SUBS = List.of("setup", "status", "sync", "queue", "reload");
    private static final String EN = MessageBundle.ENGLISH;

    /** What {@code status} reports; any part may be null when the plugin is not configured. */
    public record State(PluginConfig config, SyncTask sync, CommandQueue queue, boolean menu, String forwarding,
                        BedrockTrust bedrock, ActionExecutor actions) {}

    private AdminCommands() {}

    /**
     * Whether an admin subcommand may run on a modded server. {@code setup} rewrites the site address and the
     * token, so only the console or RCON may run it: an in-game operator could point the plugin at a site of
     * their own and collect the token.
     */
    public static boolean permits(String sub, boolean console, boolean adminPermission) {
        return "setup".equals(sub) ? console : adminPermission;
    }

    /** The message key that refuses {@code setup <url> <token>}, or null when both look right. */
    public static String setupProblem(String url, String token, boolean allowHttp) {
        String urlProblem = PluginConfig.urlProblem(url, allowHttp);
        if (urlProblem != null) return urlProblem;
        if (!token.trim().matches("flute_srv_[0-9a-f]{48}")) return "setup.bad-token";
        return null;
    }

    public static Text queue(MessageBundle msg, CommandQueue q) {
        return q == null ? msg.text(EN, "common.unavailable") : msg.text(EN, "queue.size", Map.of(
                "count", Integer.toString(q.size()),
                "waiting", Integer.toString(q.waitingForJoin()),
                "acks", Integer.toString(q.pendingAcks(Integer.MAX_VALUE).size())));
    }

    /** Runs a sync now; {@code reply} is called off the main thread with the outcome. */
    public static void verify(MessageBundle msg, SyncTask task, Consumer<Text> reply) {
        if (task == null) {
            reply.accept(msg.text(EN, "setup.failed", Map.of("reason", "not configured")));
            return;
        }
        task.syncNow().whenComplete((ran, err) -> {
            if (Boolean.FALSE.equals(ran)) reply.accept(msg.text(EN, "sync.in-flight"));
            else if (task.lastSyncOk()) reply.accept(msg.text(EN, "sync.ok", Map.of("server", Integer.toString(task.serverId()))));
            else reply.accept(msg.text(EN, "setup.failed", Map.of("reason", task.lastError())));
        });
    }

    public static List<Text> status(MessageBundle msg, State s) {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"configured", str(s.config() != null && s.config().isConfigured())});
        if (s.config() != null) {
            rows.add(new String[]{"web-url", s.config().webUrl().isBlank() ? "<unset>" : s.config().webUrl()});
        }
        SyncTask task = s.sync();
        if (task != null) {
            rows.add(new String[]{"server-id", Integer.toString(task.serverId())});
            rows.add(new String[]{"last-sync", humanAge(task.lastSyncMillis()) + (task.lastSyncOk() ? "" : " (" + task.lastError() + ")")});
            rows.add(new String[]{"maintenance", str(task.maintenance())});
        }
        rows.add(new String[]{"menu", str(s.menu())});
        CommandQueue queue = s.queue();
        if (queue != null) {
            rows.add(new String[]{"queue", queue.size() + " (" + queue.waitingForJoin() + " waiting for join), "
                    + queue.pendingAcks(Integer.MAX_VALUE).size() + " unsent ack(s)"});
        }
        if (s.forwarding() != null) rows.add(new String[]{"forwarding", s.forwarding()});
        BedrockTrust b = s.bedrock();
        if (b != null) {
            rows.add(new String[]{"bedrock", (b.floodgate() != null ? "Floodgate" : "no Floodgate")
                    + (b.validatesLogins() ? "" : ", validate-bedrock-login is off: Bedrock players are not reported")});
        }
        if (s.actions() != null) rows.add(new String[]{"actions", String.join(", ", s.actions().supportedActions())});
        List<Text> out = new ArrayList<>();
        out.add(msg.text(EN, "status.header"));
        for (String[] r : rows) out.add(msg.text(EN, "status.row", Map.of("key", r[0], "value", r[1])));
        return out;
    }

    private static String str(boolean b) { return Boolean.toString(b); }

    static String humanAge(long epochMillis) {
        if (epochMillis <= 0L) return "never";
        long s = Duration.between(Instant.ofEpochMilli(epochMillis), Instant.now()).getSeconds();
        return s < 60 ? s + "s ago" : s < 3600 ? (s / 60) + "m ago" : (s / 3600) + "h ago";
    }
}
