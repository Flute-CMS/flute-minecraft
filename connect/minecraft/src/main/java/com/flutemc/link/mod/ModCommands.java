package com.flutemc.link.mod;

import com.flutemc.link.command.AdminCommands;
import com.flutemc.link.command.PlayerCommands;
import com.flutemc.link.i18n.MessageBundle;
import com.flutemc.link.platform.Text;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

import java.io.IOException;
import java.util.function.Predicate;

/**
 * {@code /flutelink <sub>} for every subcommand, {@code /flink}, {@code /flogin}, {@code /fbalance},
 * {@code /fmenu}, {@code /freport}, and the short {@code /link}, {@code /login}, {@code /balance}, {@code /menu},
 * {@code /report} when no other mod
 * registered them first.
 */
public final class ModCommands {

    static final String LINK = "flutelink.link";
    static final String ADMIN = "flutelink.admin";
    private static final String EN = MessageBundle.ENGLISH;

    private final LinkMod mod;

    public ModCommands(LinkMod mod) {
        this.mod = mod;
    }

    public void register(CommandDispatcher<CommandSourceStack> d) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("flutelink").executes(c -> help(c.getSource()));
        for (String sub : PlayerCommands.SUBS) root.then(sub(sub, sub, player()));
        for (String sub : AdminCommands.SUBS) root.then(sub(sub, sub, admin(sub)));
        d.register(root);
        for (String sub : PlayerCommands.SUBS) {
            d.register(sub("f" + sub, sub, player()));
            if (d.getRoot().getChild(sub) == null) d.register(sub(sub, sub, player()));
        }
    }

    private Predicate<CommandSourceStack> player() {
        return s -> mod.loader().allowed(s, LINK, true);
    }

    /**
     * Without a permission mod: operator level 4, as the console has. Setup: the console or RCON alone, i.e. owner
     * level without an entity (a player stays an entity through "execute", a command block runs below level 4).
     */
    private Predicate<CommandSourceStack> admin(String sub) {
        return s -> {
            boolean owner = s.permissions().hasPermission(Permissions.COMMANDS_OWNER);
            return AdminCommands.permits(sub, owner && s.getEntity() == null, mod.loader().allowed(s, ADMIN, owner));
        };
    }

    private LiteralArgumentBuilder<CommandSourceStack> sub(String name, String sub, Predicate<CommandSourceStack> allowed) {
        return Commands.literal(name).requires(allowed)
                .executes(c -> run(c.getSource(), sub, new String[0]))
                .then(Commands.argument("args", StringArgumentType.greedyString())
                        .executes(c -> run(c.getSource(), sub, args(c))));
    }

    private static String[] args(CommandContext<CommandSourceStack> c) {
        String s = StringArgumentType.getString(c, "args").trim();
        return s.isEmpty() ? new String[0] : s.split("\\s+");
    }

    private int run(CommandSourceStack src, String sub, String[] args) {
        if (PlayerCommands.SUBS.contains(sub)) {
            ServerPlayer p = src.getPlayer();
            if (p == null) reply(src, mod.messages().text(EN, "common.player-only"));
            else mod.playerCommands().run(p.getUUID(), p.getPlainTextName(), sub, args);
            return 1;
        }
        MessageBundle msg = mod.messages();
        switch (sub) {
            case "setup" -> setup(src, msg, args);
            case "status" -> AdminCommands.status(msg, mod.state()).forEach(t -> reply(src, t));
            case "sync" -> {
                if (mod.sync() == null) {
                    reply(src, msg.text(EN, "common.unavailable"));
                } else {
                    reply(src, msg.text(EN, "sync.forcing"));
                    verify(src);
                }
            }
            case "queue" -> reply(src, AdminCommands.queue(msg, mod.queue()));
            case "reload" -> {
                mod.reload();
                reply(src, mod.messages().text(EN, "reload.ok"));
            }
            default -> help(src);
        }
        return 1;
    }

    private void setup(CommandSourceStack src, MessageBundle msg, String[] args) {
        if (args.length < 2) {
            reply(src, msg.text(EN, "setup.usage"));
            return;
        }
        String problem = AdminCommands.setupProblem(args[0], args[1], mod.state().config() != null && mod.state().config().allowInsecureHttp());
        if (problem != null) {
            reply(src, msg.text(EN, problem));
            return;
        }
        try {
            mod.writeSetup(args[0], args[1].trim());
        } catch (IOException e) {
            reply(src, msg.text(EN, "setup.failed", java.util.Map.of("reason", e.getMessage())));
            return;
        }
        mod.reload();
        reply(src, msg.text(EN, "setup.writing"));
        verify(src);
    }

    private void verify(CommandSourceStack src) {
        AdminCommands.verify(mod.messages(), mod.sync(), t -> mod.server().runGlobal(() -> reply(src, t)));
    }

    private int help(CommandSourceStack src) {
        if (admin("status").test(src)) reply(src, mod.messages().text(EN, "help.admin"));
        reply(src, mod.messages().text(EN, "help.player"));
        return 1;
    }

    private static void reply(CommandSourceStack src, Text text) {
        src.sendSuccess(() -> TextRenderer.render(text), false);
    }
}
