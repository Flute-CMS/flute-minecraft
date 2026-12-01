package com.flutemc.link.probe;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Test only: what bot.js does with mineflayer, done inside the server for versions mineflayer cannot join. A
 * player joins through an in-memory connection (as the game's own GameTest framework does), commands are queued
 * for it on the mock site, and the outcome in the game is printed as PROBE PASS or PROBE FAIL.
 */
public final class Probe {

    private static final String NAME = "FluteBot";

    private final MinecraftServer server;
    private final String mock;
    private final HttpClient http = HttpClient.newHttpClient();
    private final List<String> chat = new CopyOnWriteArrayList<>();
    private ServerPlayer player;
    private Connection connection;

    private Probe(MinecraftServer server, String mock) {
        this.server = server;
        this.mock = mock;
    }

    public static void start(MinecraftServer server) {
        String mock;
        try {
            Matcher m = Pattern.compile("(?m)^web-url:\\s*\"([^\"]+)\"").matcher(Files.readString(Path.of("config/flutemclink/config.yml")));
            if (!m.find()) throw new IllegalStateException("no web-url");
            mock = m.group(1);
        } catch (Exception e) {
            System.out.println("PROBE FAIL: " + e);
            return;
        }
        Probe p = new Probe(server, mock);
        Thread t = new Thread(() -> {
            try {
                p.run();
                System.out.println("PROBE PASS");
            } catch (Throwable e) {
                System.out.println("PROBE FAIL: " + e.getMessage());
                e.printStackTrace(System.out);
            }
        }, "probe");
        t.setDaemon(true);
        t.start();
    }

    private <T> T onMain(Supplier<T> work) {
        return CompletableFuture.supplyAsync(work, server).join();
    }

    private void run() throws Exception {
        Thread.sleep(3000);
        onMain(this::join);
        JsonObject identity = null;
        for (int i = 0; i < 40 && identity == null; i++) {
            Thread.sleep(1000);
            for (JsonElement p : players()) {
                if (NAME.equals(p.getAsJsonObject().get("name").getAsString())) identity = p.getAsJsonObject().getAsJsonObject("identity");
            }
        }
        check(identity != null, "the mod never reported the player in sync.players");
        System.out.println("PROBE reported as " + identity);

        JsonArray cmds = new JsonArray();
        cmds.add(command(101, "minecraft.item.give", "{\"item\":\"minecraft:diamond\",\"amount\":5}", identity, 0));
        cmds.add(command(102, "minecraft.item.give", "{\"item\":\"minecraft:not_a_real_item\"}", identity, 0));
        cmds.add(command(103, "message.player", "{\"text\":\"hello from the mock site\"}", identity, 0));
        cmds.add(command(104, "minecraft.item.give", "{\"item\":\"minecraft:stone\",\"amount\":6400,\"on_full\":\"defer\"}", identity, 0));
        cmds.add(command(105, "minecraft.item.give", "{\"item\":\"minecraft:oak_log\",\"amount\":20,\"components\":\"[max_stack_size=16]\"}", identity, 0));
        cmds.add(command(106, "minecraft.item.give", "{\"item\":\"minecraft:diamond\",\"amount\":101,\"components\":\"[max_stack_size=1]\"}", identity, 0));
        post("/test/enqueue", cmds.toString());
        Thread.sleep(15000);

        String inv = onMain(() -> {
            int diamond = 0, stone = 0;
            List<Integer> oak = new java.util.ArrayList<>();
            for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
                String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
                if (id.equals("diamond")) diamond += s.getCount();
                if (id.equals("stone")) stone += s.getCount();
                if (id.equals("oak_log")) oak.add(s.getCount());
            }
            oak.sort(null);
            return diamond + " " + stone + " " + oak;
        });
        System.out.println("PROBE inventory diamond, stone, oak stacks: " + inv);
        check(inv.equals("5 0 [4, 16]"), "expected 5 diamonds, no stone, oak logs as 16 + 4, got " + inv);
        check(said("hello from the mock site"), "message.player did not arrive");
        check(said("inventory"), "no inventory full notice");

        command("link VALID123", "testplayer42");
        command("balance", "12.5");
        onMain(() -> run("menu"));
        Thread.sleep(3000);
        String head = onMain(() -> BuiltInRegistries.ITEM.getKey(player.containerMenu.getSlot(10).getItem().getItem()).getPath());
        check(head.equals("player_head"), "menu slot 10 is not the profile page: " + head);
        onMain(() -> click(10));
        Thread.sleep(3000);
        int from = chat.size();
        onMain(() -> click(10));
        for (int i = 0; i < 20 && !said(from, "mock/link/login"); i++) Thread.sleep(500);
        check(said(from, "mock/link/login"), "menu action answer did not reach chat: " + chat.subList(from, chat.size()));
        System.out.println("PROBE player commands and menu ok");
        String gate = onMain(() -> {
            var root = server.getCommands().getDispatcher().getRoot().getChild("flutelink");
            var console = server.createCommandSourceStack();
            var self = player.createCommandSourceStack();
            return root.getChild("setup").canUse(self) + " " + root.getChild("status").canUse(self) + " "
                    + root.getChild("setup").canUse(console) + " " + root.getChild("link").canUse(self);
        });
        check(gate.equals("false false true true"), "a non-op player must not reach setup or status, the console must: " + gate);

        JsonArray last = new JsonArray();
        last.add(command(107, "raw", "kill " + NAME, identity, 0));
        last.add(command(108, "player.kick", "{\"reason\":\"bye from the mock site\"}", identity, 3));
        post("/test/enqueue", last.toString());
        boolean kicked = false;
        for (int i = 0; i < 60 && !kicked; i++) {
            Thread.sleep(500);
            kicked = onMain(() -> !connection.isConnected() || server.getPlayerList().getPlayer(player.getUUID()) == null);
        }
        check(kicked, "player.kick did not disconnect the player");
    }

    private Void join() {
        GameProfile profile = new GameProfile(UUIDUtil.createOfflinePlayerUUID(NAME), NAME);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        player = new ServerPlayer(server, server.overworld(), profile, ClientInformation.createDefault()) {
            @Override
            public void sendSystemMessage(Component message, boolean overlay) {
                chat.add(message.getString());
                super.sendSystemMessage(message, overlay);
            }
        };
        connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        return null;
    }

    private Void run(String command) {
        server.getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
        return null;
    }

    private Void click(int slot) {
        player.containerMenu.clicked(slot, 0, ContainerInput.PICKUP, player);
        return null;
    }

    private void command(String command, String reply) throws InterruptedException {
        int from = chat.size();
        onMain(() -> run(command));
        for (int i = 0; i < 20; i++) {
            Thread.sleep(500);
            if (said(from, reply)) return;
        }
        throw new IllegalStateException("/" + command + " got no reply with " + reply + ": " + chat.subList(from, chat.size()));
    }

    private boolean said(String text) {
        return said(0, text);
    }

    private boolean said(int from, String text) {
        return chat.subList(from, chat.size()).stream().anyMatch(m -> m.toLowerCase().contains(text.toLowerCase()));
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }

    private static JsonObject command(long id, String action, String args, JsonObject identity, int delay) {
        boolean raw = action.equals("raw");
        JsonObject c = new JsonObject();
        c.addProperty("id", id);
        c.addProperty("claim_token", "p" + id);
        c.addProperty("kind", raw ? "raw" : "action");
        if (raw) c.addProperty("command", args); else c.add("command", null);
        if (raw) c.add("action", null); else c.addProperty("action", action);
        c.add("args", raw ? new JsonObject() : JsonParser.parseString(args));
        JsonObject who = new JsonObject();
        who.add("identity", identity);
        who.addProperty("name", NAME);
        c.add("player", who);
        c.addProperty("require_online", true);
        c.addProperty("delay", delay);
        c.add("expires_at", null);
        c.addProperty("attempt", 1);
        return c;
    }

    private JsonArray players() throws Exception {
        JsonObject st = JsonParser.parseString(http.send(HttpRequest.newBuilder(URI.create(mock + "/test/state")).build(),
                HttpResponse.BodyHandlers.ofString()).body()).getAsJsonObject();
        JsonElement body = st.get("last_sync_body");
        if (body == null || !body.isJsonObject() || !body.getAsJsonObject().has("players")) return new JsonArray();
        return body.getAsJsonObject().getAsJsonArray("players");
    }

    private void post(String path, String json) throws Exception {
        http.send(HttpRequest.newBuilder(URI.create(mock + path)).POST(HttpRequest.BodyPublishers.ofString(json)).build(),
                HttpResponse.BodyHandlers.discarding());
    }
}
