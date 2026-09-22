package com.flutemc.link.action;

import com.flutemc.link.queue.LinkCommand;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.profile.PlayerProfile;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Action vocabulary (PROTOCOL.md §5) → what happens on the server. Bukkit is a recording
 * proxy: every call on the fake server / player lands in {@link #calls}.
 */
class ActionExecutorTest {

    private static final UUID NOTCH = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
    private static final List<String> calls = new ArrayList<>();
    private static volatile boolean online = true;

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler h) {
        return (T) Proxy.newProxyInstance(ActionExecutorTest.class.getClassLoader(), new Class<?>[]{type}, h);
    }

    private static String plain(Object o) {
        return o instanceof Component c ? PlainTextComponentSerializer.plainText().serialize(c) : String.valueOf(o);
    }

    @BeforeAll
    static void fakeServer() {
        Player player = proxy(Player.class, (p, m, a) -> switch (m.getName()) {
            case "getUniqueId" -> NOTCH;
            case "getName" -> "Notch";
            case "sendMessage", "kick", "showTitle" -> {
                calls.add("player." + m.getName() + ":" + (m.getName().equals("showTitle")
                        ? plain(((net.kyori.adventure.title.Title) a[0]).title()) + "|" + plain(((net.kyori.adventure.title.Title) a[0]).subtitle())
                        : plain(a[0])));
                yield null;
            }
            case "hashCode" -> 1;
            case "equals" -> p == a[0];
            default -> null;
        });
        ConsoleCommandSender console = proxy(ConsoleCommandSender.class, (p, m, a) -> null);
        PlayerProfile profile = proxy(com.destroystokyo.paper.profile.PlayerProfile.class, (pp, m, a) -> m.getName().equals("getName") ? "Notch" : null);
        BanList<?> bans = proxy(BanList.class, (p, m, a) -> {
            calls.add("banlist." + m.getName() + ":" + ((PlayerProfile) a[0]).getName());
            return null;
        });
        OfflinePlayer offline = proxy(OfflinePlayer.class, (p, m, a) -> switch (m.getName()) {
            case "ban" -> {
                calls.add("offline.ban:" + a[0] + "|" + (a[1] != null) + "|" + a[2]);
                yield null;
            }
            case "getPlayerProfile" -> profile;
            default -> null;
        });
        Server server = proxy(Server.class, (p, m, a) -> switch (m.getName()) {
            case "getLogger" -> Logger.getLogger("fake");
            case "getName", "getVersion", "getBukkitVersion" -> "test";
            case "getPlayer" -> online && NOTCH.equals(a[0]) ? player : null;
            case "getConsoleSender" -> console;
            case "dispatchCommand" -> {
                calls.add("dispatch:" + a[1]);
                yield !((String) a[1]).startsWith("unknowncmd");
            }
            case "broadcast" -> {
                calls.add("broadcast:" + plain(a[0]));
                yield 1;
            }
            case "getBanList" -> bans;
            case "getOfflinePlayer" -> offline;
            default -> null;
        });
        if (Bukkit.getServer() == null) Bukkit.setServer(server);
    }

    @BeforeEach
    void reset() {
        calls.clear();
        online = true;
    }

    private static LinkCommand action(String name, Map<String, Object> args) {
        return new LinkCommand(1, LinkCommand.ACTION, null, name, new java.util.LinkedHashMap<>(args),
                NOTCH.toString(), "Notch", false, 0, 0);
    }

    private static ActionExecutor.Result run(ActionExecutor ex, LinkCommand c) {
        return ex.execute(c).join();
    }

    private final AtomicReference<UUID> refreshed = new AtomicReference<>();
    private final ActionExecutor ex = new ActionExecutor(null, null, false, refreshed::set, true,
            com.flutemc.link.config.PluginConfig.DEFAULT_BLACKLIST);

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
    void rawCanBeSwitchedOff() {
        ActionExecutor off = new ActionExecutor(null, null, false, u -> { }, false, List.of());
        LinkCommand c = new LinkCommand(1, LinkCommand.RAW, "say hi", null, null, null, null, false, 0, 0);
        assertEquals(ActionExecutor.Result.failed("unsupported_action"), run(off, c));
        assertTrue(calls.isEmpty());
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
        ActionExecutor lb = new ActionExecutor(null, null, true, u -> { }, true, List.of());
        assertTrue(run(lb, action("ban.apply", Map.of("reason", "Cheating\nagain", "duration", 86400))).ok());
        assertTrue(run(lb, action("ban.apply", Map.of("reason", "Forever", "duration", 0))).ok());
        assertTrue(run(lb, action("ban.lift", Map.of())).ok());
        assertEquals(List.of(
                "dispatch:litebans:ban Notch 1d Cheating again", "player.kick:Cheating\nagain",
                "dispatch:litebans:ban Notch Forever", "player.kick:Forever",
                "dispatch:litebans:unban Notch"), calls);
    }

    @Test
    void banFallsBackToTheVanillaBanList() {
        ActionExecutor.Result r = run(ex, action("ban.apply", Map.of("reason", "Grief", "duration", 3600)));
        assertTrue(r.ok(), r.reason());
        assertTrue(run(ex, action("ban.lift", Map.of())).ok());
        assertEquals(List.of("offline.ban:Grief|true|Flute", "player.kick:Grief", "banlist.pardon:Notch"), calls);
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
