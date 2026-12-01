package com.flutemc.link.queue;

import com.flutemc.link.api.Identity;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import com.google.gson.Gson;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One command delivered by the site (PROTOCOL.md §4) or queued locally through
 * {@code FluteLinkAPI} (negative id, never acked). Persisted as JSON.
 */
public final class LinkCommand {

    public static final String RAW = "raw";
    public static final String ACTION = "action";

    long id;
    String claimToken;
    String kind;
    String command;
    String action;
    Map<String, Object> args;
    String playerUuid;
    String playerName;
    boolean requireOnline;
    /** Epoch millis: not before (receive time + {@code delay}). */
    long notBefore;
    /** Epoch millis, 0 = never. */
    long expiresAt;
    /** Local command only: its player is offline and it waits here for the join. */
    boolean waitingForJoin;

    private static final Gson GSON = new Gson();

    LinkCommand() {}

    public LinkCommand(long id, String kind, String command, String action, Map<String, Object> args,
                       String playerUuid, String playerName, boolean requireOnline, long notBefore, long expiresAt) {
        this.id = id;
        this.kind = kind;
        this.command = command;
        this.action = action;
        this.args = args == null ? new LinkedHashMap<>() : args;
        this.playerUuid = playerUuid;
        this.playerName = playerName;
        this.requireOnline = requireOnline;
        this.notBefore = notBefore;
        this.expiresAt = expiresAt;
    }

    /** Parses one entry of {@code sync.data.commands}. */
    public static LinkCommand fromWire(JsonObject o, long nowMillis) {
        LinkCommand c = new LinkCommand();
        c.id = o.get("id").getAsLong();
        c.claimToken = str(o, "claim_token");
        c.kind = str(o, "kind") == null ? RAW : str(o, "kind");
        c.command = str(o, "command");
        c.action = str(o, "action");
        c.args = o.get("args") instanceof JsonObject a
                ? GSON.fromJson(a, new TypeToken<LinkedHashMap<String, Object>>() {}.getType())
                : new LinkedHashMap<>();
        if (o.get("player") instanceof JsonObject p) {
            c.playerName = str(p, "name");
            if (p.get("identity") instanceof JsonObject id) {
                java.util.UUID uuid = Identity.uuid(str(id, "type"), str(id, "value"));
                c.playerUuid = uuid == null ? null : uuid.toString();
            }
        }
        c.requireOnline = o.has("require_online") && o.get("require_online").getAsBoolean();
        long delay = o.has("delay") && !o.get("delay").isJsonNull() ? o.get("delay").getAsLong() : 0;
        c.notBefore = nowMillis + Math.max(0, delay) * 1000L;
        String exp = str(o, "expires_at");
        c.expiresAt = exp == null ? 0 : OffsetDateTime.parse(exp).toInstant().toEpochMilli();
        return c;
    }

    private static String str(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? null : e.getAsString();
    }

    public long id()                   { return id; }
    public String claimToken()         { return claimToken; }
    public String kind()               { return kind; }
    public String command()            { return command; }
    public String action()             { return action; }
    public Map<String, Object> args()  { return args == null ? Map.of() : args; }
    public String playerUuid()         { return playerUuid; }
    public String playerName()         { return playerName; }
    public boolean requireOnline()     { return requireOnline; }
    public long notBefore()            { return notBefore; }
    public long expiresAt()            { return expiresAt; }
    public boolean waitingForJoin()    { return waitingForJoin; }
    /** Site commands have positive ids; local ones (FluteLinkAPI) negative. */
    public boolean fromSite()          { return id > 0; }

    public String describe() {
        return RAW.equals(kind) ? "#" + id + " raw '" + command + "'" : "#" + id + " action " + action + " " + args();
    }
}
