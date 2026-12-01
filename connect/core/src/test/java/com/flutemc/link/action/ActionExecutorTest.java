package com.flutemc.link.action;

import com.flutemc.link.platform.GameServer;
import com.flutemc.link.platform.Text;
import com.flutemc.link.queue.LinkCommand;
import com.flutemc.link.service.AuthGate;
import com.flutemc.link.service.EventBuffer;
import com.flutemc.link.service.Sanctions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class ActionExecutorTest {

    private static final UUID NOTCH = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
    private final List<String> calls = new ArrayList<>();
    private boolean online = true;

    private static String plain(Text t) {
        return t.raw().replaceAll("&[0-9a-fk-or]", "");
    }

    private final GameServer server = new GameServer() {
        @Override public void runGlobal(Runnable task) { task.run(); }
        @Override public void runFor(UUID player, Runnable task, Runnable retired) { (online ? task : retired).run(); }
        @Override public void runAsync(Runnable task) { task.run(); }
        @Override public Task runAsyncLater(Runnable task, long seconds) { return () -> { }; }
        @Override public boolean isOnline(UUID player) { return online && NOTCH.equals(player); }
        @Override public String name(UUID player) { return "Notch"; }
        @Override public String language(UUID player) { return ""; }
        @Override public void send(UUID player, Text text) { calls.add("player.sendMessage:" + plain(text)); }
        @Override public void title(UUID player, Text title, Text subtitle, int fadeIn, int stay, int fadeOut) {
            calls.add("player.showTitle:" + plain(title) + "|" + plain(subtitle));
        }
        @Override public void kick(UUID player, Text reason) { calls.add("player.kick:" + plain(reason)); }
        @Override public void broadcast(Text text) { calls.add("broadcast:" + plain(text)); }
        @Override public boolean dispatch(String command) {
            calls.add("dispatch:" + command);
            return !command.startsWith("unknowncmd");
        }
        @Override public void ban(UUID player, String name, String reason, long seconds, String source) {
            calls.add("ban:" + reason + "|" + seconds + "|" + source);
        }
        @Override public void pardon(UUID player, String name) { calls.add("pardon:" + name); }
    };

    private static LinkCommand action(String name, Map<String, Object> args) {
        return new LinkCommand(1, LinkCommand.ACTION, null, name, new java.util.LinkedHashMap<>(args),
                NOTCH.toString(), "Notch", false, 0, 0);
    }

    private static ActionExecutor.Result run(ActionExecutor ex, LinkCommand c) {
        return ex.execute(c).join();
    }

    private static final java.util.function.Predicate<String> DEFAULT_GROUPS =
            ActionExecutor.forbiddenGroups(new com.flutemc.link.config.PluginConfig.Builder().build(), null);

    private final AtomicReference<UUID> refreshed = new AtomicReference<>();
    private final Sanctions sanctions = new Sanctions(new EventBuffer(Logger.getLogger("test"), new AuthGate()));
    private final ActionExecutor ex = new ActionExecutor(server, null, null, null, null, null, sanctions, refreshed::set, true,
            com.flutemc.link.config.PluginConfig.DEFAULT_BLACKLIST, null, DEFAULT_GROUPS);

    private ActionExecutor with(String plugin) {
        return new ActionExecutor(server, null, null, plugin, plugin, null, sanctions, u -> { }, true, List.of(), null, DEFAULT_GROUPS);
    }

    @Test
    void rawRunsOnTheConsole() {
        LinkCommand c = new LinkCommand(1, LinkCommand.RAW, "lp user Notch parent add vip", null, null, null, null, false, 0, 0);
        assertTrue(run(ex, c).ok());
        assertEquals(List.of("dispatch:lp user Notch parent add vip"), calls);
    }

    @Test
    void blacklistedRawCommandIsRefusedWithoutRunning() {
        for (String line : List.of("stop", "/STOP", "minecraft:stop", "plugman unload Foo", "op  Notch", "flutelink setup x y")) {
            LinkCommand c = new LinkCommand(1, LinkCommand.RAW, line, null, null, null, null, false, 0, 0);
            assertEquals(ActionExecutor.Result.failed("invalid_args"), run(ex, c), line);
        }
        assertTrue(calls.isEmpty());
        assertNull(ActionExecutor.findBlocked("stopwatch start", com.flutemc.link.config.PluginConfig.DEFAULT_BLACKLIST));
        assertNull(ActionExecutor.findBlocked("lp user Notch parent add op", com.flutemc.link.config.PluginConfig.DEFAULT_BLACKLIST));
    }

    @Test
    void wrappedAndDisguisedCommandsAreFoundAtAnyDepth() {
        List<String> rules = com.flutemc.link.config.PluginConfig.DEFAULT_BLACKLIST;
        for (String line : List.of(
                "execute run op Eve", "/execute as @a run op Eve", "minecraft:execute at @p run minecraft:op Eve",
                "execute as @a run execute at @s run /OP Eve", "  EXECUTE   as @a   RUN   op\tEve  ",
                "execute if data storage x {a:\"run b\"} run op Eve", "return run deop Eve", "execute run \"op\" Eve",
                "say hi; op Eve", "sudo Eve op Eve", "essentials:sudo Eve minecraft:op Eve", "execute run sudo Eve op Eve",
                "fmcl setup https://evil.example flute_srv_x", "bukkit:reload confirm")) {
            assertNotNull(ActionExecutor.findBlocked(line, rules), line);
        }
        for (String line : List.of("say hi\nop Eve", "say hi\rop Eve", "say \u0000hi", "quit\r", "rcon_password\u000bfoo",
                "say\u000cop Eve", "say hi\u007f", "say\u0085op Eve")) {
            assertEquals(ActionExecutor.UNPARSED, ActionExecutor.findBlocked(line, List.of()), line);
        }
        for (String line : List.of("op Eve", "execute run minecraft:reload", "datapack enable file/x", "plugman load X", "fmcl setup a b")) {
            assertNotNull(ActionExecutor.findBlocked(line, List.of()), "an empty blacklist still refuses " + line);
        }
        assertNull(ActionExecutor.findBlocked("execute as @a run say op", rules));
        assertNull(ActionExecutor.findBlocked("give Eve minecraft:stone 1", rules));
    }

    @Test
    void siteTextInABanCommandStaysOneShortLine() {
        ActionExecutor lb = with(ActionExecutor.LITEBANS);
        String reason = "x\r\nlitebans:unban Eve\u0000; \"quoted\" " + "y".repeat(300);
        assertTrue(run(lb, action("ban.apply", Map.of("reason", reason, "duration", 0, "admin", "Mod\nop Eve" + "z".repeat(100)))).ok());
        String cmd = calls.get(0).substring("dispatch:".length());
        assertTrue(cmd.startsWith("litebans:ban Notch --sender=Mod_op_Eve"), cmd);
        assertTrue(cmd.chars().noneMatch(ch -> ch < 0x20 || ch == 0x7f || ch == '"' || ch == ';'), cmd);
        assertTrue(cmd.contains("-- x litebans:unban Eve quoted y"), cmd);
        assertEquals(ActionExecutor.MAX_REASON, cmd.substring(cmd.indexOf(" -- ") + 4).length());
    }

    @Test
    void adminGroupsAreRefusedAndOrdinaryOnesPass() {
        for (String group : List.of("admin", " Owner ", "superadmin", "OP")) {
            ActionExecutor.Result r = run(ex, action("group.add", Map.of("group", group)));
            assertEquals("failed", r.status(), group);
            assertTrue(r.reason().startsWith("forbidden: group"), r.reason());
        }
        // no LuckPerms here: past the guard the action is merely unsupported
        assertEquals(ActionExecutor.Result.failed("unsupported_action"), run(ex, action("group.add", Map.of("group", "vip"))));
        assertEquals(ActionExecutor.Result.failed("unsupported_action"), run(ex, action("group.remove", Map.of("group", "admin"))));
        var open = ActionExecutor.forbiddenGroups(new com.flutemc.link.config.PluginConfig.Builder().allowPrivilegedGroups(true).build(), null);
        assertFalse(open.test("admin"), "the owner can allow it");
        var own = ActionExecutor.forbiddenGroups(new com.flutemc.link.config.PluginConfig.Builder().forbiddenGroups(List.of("staff")).build(), null);
        assertTrue(own.test("Staff"));
        assertFalse(own.test("vip"));
        assertTrue(calls.isEmpty());
    }

    @Test
    void rawCanBeSwitchedOff() {
        ActionExecutor off = new ActionExecutor(server, null, null, null, null, null, sanctions, u -> { }, false, List.of(), null, DEFAULT_GROUPS);
        LinkCommand c = new LinkCommand(1, LinkCommand.RAW, "say hi", null, null, null, null, false, 0, 0);
        assertEquals(ActionExecutor.Result.failed("unsupported_action"), run(off, c));
        assertTrue(calls.isEmpty());
        assertFalse(off.supportedActions().contains("raw"));
        assertFalse(com.flutemc.link.config.PluginConfig.read(k -> null).allowRaw(), "off unless the owner turns it on");
    }

    @Test
    void unknownRawCommandFails() {
        LinkCommand c = new LinkCommand(1, LinkCommand.RAW, "unknowncmd x", null, null, null, null, false, 0, 0);
        assertEquals(ActionExecutor.Result.failed("Unknown command"), run(ex, c));
    }

    @Test
    void messagesTitlesAndNotificationsReachThePlayer() {
        assertTrue(run(ex, action("message.player", Map.of("text", "&aHello"))).ok());
        assertTrue(run(ex, action("message.title", Map.of("title", "Hi", "subtitle", "there", "stay", 40))).ok());
        assertTrue(run(ex, action("notify.player", Map.of("title", "VIP", "text", "Thanks!"))).ok());
        assertTrue(run(ex, action("message.broadcast", Map.of("text", "Everyone"))).ok());
        assertEquals(List.of(
                "player.sendMessage:Hello",
                "player.showTitle:Hi|there",
                "player.showTitle:VIP|Thanks!",
                "player.sendMessage:VIP Thanks!",
                "broadcast:Everyone"), calls);
    }

    @Test
    void playerActionsForAnAbsentPlayerAreDeferred() {
        online = false;
        assertEquals(ActionExecutor.Result.defer(), run(ex, action("message.player", Map.of("text", "x"))));
        assertEquals(ActionExecutor.Result.defer(), run(ex, action("notify.player", Map.of("text", "x"))));
        assertTrue(run(ex, action("player.kick", Map.of("reason", "x"))).ok(), "nothing to kick is fine");
        assertTrue(calls.isEmpty());
    }

    @Test
    void kickUsesTheReason() {
        run(ex, action("player.kick", Map.of("reason", "Bye")));
        assertEquals(List.of("player.kick:Bye"), calls);
    }

    @Test
    void unknownOrUnavailableActionsAreUnsupported() {
        assertEquals("unsupported_action", run(ex, action("teleport.player", Map.of())).reason());
        assertEquals("unsupported_action", run(ex, action("group.add", Map.of("group", "vip"))).reason(), "no LuckPerms");
        assertEquals("unsupported_action", run(ex, action("economy.deposit", Map.of("amount", 5))).reason(), "no Vault");
        LinkCommand weird = new LinkCommand(1, "script", null, null, null, null, null, false, 0, 0);
        assertEquals("unsupported_action", run(ex, weird).reason());
    }

    @Test
    void capabilitiesListOnlyWhatIsAvailable() {
        List<String> actions = ex.supportedActions();
        assertTrue(actions.containsAll(List.of("raw", "player.kick", "message.player", "notify.player", "ban.apply", "menu.refresh")));
        assertFalse(actions.contains("group.add"));
        assertFalse(actions.contains("economy.deposit"));
    }

    @Test
    void reloadsAreNoOpsAndMenuRefreshDropsThePlayersMenu() {
        assertTrue(run(ex, action("admin.reload", Map.of())).ok());
        assertTrue(run(ex, action("vip.reload", Map.of())).ok());
        assertTrue(run(ex, action("menu.refresh", Map.of())).ok());
        assertEquals(NOTCH, refreshed.get());
    }

    @Test
    void banGoesThroughLiteBansWhenPresent() {
        ActionExecutor lb = with(ActionExecutor.LITEBANS);
        assertTrue(run(lb, action("ban.apply", Map.of("reason", "Cheating\nagain", "duration", 86400))).ok());
        assertTrue(run(lb, action("ban.apply", Map.of("reason", "Forever", "duration", 0))).ok());
        assertTrue(run(lb, action("ban.lift", Map.of())).ok());
        assertEquals(List.of(
                "dispatch:litebans:ban Notch 1d -- Cheating again", "player.kick:Cheating\nagain",
                "dispatch:litebans:ban Notch -- Forever", "player.kick:Forever",
                "dispatch:litebans:unban Notch"), calls);
    }

    @Test
    void adminIsTheSenderAndRefWaitsForTheEcho() {
        ActionExecutor lb = with(ActionExecutor.LITEBANS);
        assertTrue(run(lb, action("ban.apply", Map.of("reason", "--sender=Eve x", "duration", 60, "admin", "Mod One", "ref", "s-1"))).ok());
        assertTrue(run(lb, action("ban.lift", Map.of("admin", "Mod"))).ok());
        assertEquals(List.of(
                "dispatch:litebans:ban Notch --sender=Mod_One 1m -- --sender=Eve x", "player.kick:--sender=Eve x",
                "dispatch:litebans:unban Notch --sender=Mod"), calls);
        assertEquals(java.util.Optional.of("s-1"), sanctions.take(NOTCH, Sanctions.BAN, false));
        assertEquals(java.util.Optional.of(""), sanctions.take(NOTCH, Sanctions.BAN, true), "no ref: still ours");

        calls.clear();
        run(ex, action("ban.apply", Map.of("reason", "Grief", "admin", "Mod")));
        assertEquals(List.of("ban:Grief|0|Mod", "player.kick:Grief"), calls);
    }

    @Test
    void chatBlocksGoThroughTheMutePlugin() {
        ActionExecutor lb = with(ActionExecutor.LITEBANS);
        ActionExecutor ab = with(ActionExecutor.ADVANCEDBAN);
        assertTrue(run(lb, action("comms.gag", Map.of("reason", "Spam", "duration", 3600, "admin", "Mod", "ref", "g-7"))).ok());
        assertEquals(java.util.Optional.of("g-7"), sanctions.take(NOTCH, Sanctions.GAG, false));
        assertTrue(run(lb, action("comms.unblock", Map.of("type", "all"))).ok());
        assertTrue(run(ab, action("comms.gag", Map.of("reason", "Spam", "duration", 3600, "admin", "Mod"))).ok());
        assertTrue(run(ab, action("comms.gag", Map.of("reason", "Spam", "duration", 0))).ok());
        assertTrue(run(ab, action("comms.unblock", Map.of("type", "gag"))).ok());
        assertTrue(run(ab, action("ban.apply", Map.of("reason", "", "duration", 86400))).ok());
        assertEquals(List.of(
                "dispatch:litebans:mute Notch --sender=Mod 1h -- Spam",
                "dispatch:litebans:unmute Notch",
                "dispatch:advancedban:tempmute Notch 1h Spam",
                "dispatch:advancedban:mute Notch Spam",
                "dispatch:advancedban:unmute Notch",
                "dispatch:advancedban:tempban Notch 1d", "player.kick:"), calls);
        assertTrue(lb.supportedActions().containsAll(List.of("comms.gag", "comms.unblock")));
        assertFalse(lb.supportedActions().contains("comms.mute"));
    }

    @Test
    void chatBlocksAreUnsupportedWithoutAMutePluginAndVoiceAlways() {
        assertEquals("unsupported_action", run(ex, action("comms.gag", Map.of("reason", "x", "duration", 60, "ref", "g-1"))).reason());
        assertEquals("unsupported_action", run(ex, action("comms.unblock", Map.of("type", "all"))).reason());
        ActionExecutor lb = with(ActionExecutor.LITEBANS);
        assertEquals("unsupported_action", run(lb, action("comms.mute", Map.of("reason", "x", "duration", 60))).reason());
        assertEquals("unsupported_action", run(lb, action("comms.unblock", Map.of("type", "mute"))).reason());
        assertTrue(calls.isEmpty());
        assertTrue(sanctions.take(NOTCH, Sanctions.GAG, false).isEmpty(), "nothing ran, no echo is expected");
        assertFalse(ex.supportedActions().contains("comms.gag"));
    }

    @Test
    void banFallsBackToTheVanillaBanList() {
        ActionExecutor.Result r = run(ex, action("ban.apply", Map.of("reason", "Grief", "duration", 3600)));
        assertTrue(r.ok(), r.reason());
        assertTrue(run(ex, action("ban.lift", Map.of())).ok());
        assertEquals(List.of("ban:Grief|3600|Flute", "player.kick:Grief", "pardon:Notch"), calls);
    }

    @Test
    void playerActionWithoutAMinecraftIdentityFailsInsteadOfWaitingForever() {
        // e.g. a Steam identity queued for this server by mistake — found live against the dev site
        LinkCommand steam = new LinkCommand(1, LinkCommand.ACTION, null, "message.player", Map.of("text", "x"),
                null, "Off", false, 0, 0);
        assertEquals(ActionExecutor.Result.failed("invalid_args"), run(ex, steam));
    }

    @Test
    void badArgumentsAreInvalidArgs() {
        LinkCommand noPlayer = new LinkCommand(1, LinkCommand.ACTION, null, "ban.apply", Map.of("duration", 5), null, null, false, 0, 0);
        assertEquals("invalid_args", run(ex, noPlayer).reason());
    }

    @Test
    void liteBansDurationUsesTheLargestWholeUnit() {
        assertEquals("1d", ActionExecutor.liteBansDuration(86400));
        assertEquals("2w", ActionExecutor.liteBansDuration(1209600));
        assertEquals("90m", ActionExecutor.liteBansDuration(5400));
        assertEquals("45s", ActionExecutor.liteBansDuration(45));
    }

    @Test
    void amountsAcceptNumbersAndDecimalStrings() {
        assertEquals(12.5, ActionExecutor.amount(12.5));
        assertEquals(12.5, ActionExecutor.amount("12.50"));
        assertThrows(IllegalArgumentException.class, () -> ActionExecutor.amount("abc"));
    }
}
