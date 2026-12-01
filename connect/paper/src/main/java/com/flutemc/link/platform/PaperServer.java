package com.flutemc.link.platform;

import com.flutemc.link.i18n.Messages;
import com.flutemc.link.util.Scheduler;
import net.kyori.adventure.title.Title;
import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.profile.PlayerProfile;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

public final class PaperServer implements GameServer {

    private final Scheduler scheduler;

    public PaperServer(Scheduler scheduler) {
        this.scheduler = scheduler;
    }

    @Override public void runGlobal(Runnable task) { scheduler.global(task); }

    @Override
    public void runFor(UUID player, Runnable task, Runnable retired) {
        Player p = Bukkit.getPlayer(player);
        if (p == null) retired.run();
        else scheduler.player(p, task, retired);
    }

    @Override public void runAsync(Runnable task) { scheduler.async(task); }

    @Override
    public Task runAsyncLater(Runnable task, long seconds) {
        var t = scheduler.asyncLater(task, seconds);
        return t::cancel;
    }

    @Override public boolean isOnline(UUID player) { return Bukkit.getPlayer(player) != null; }

    @Override
    public String name(UUID player) {
        Player p = Bukkit.getPlayer(player);
        return p != null ? p.getName() : Bukkit.getOfflinePlayer(player).getName();
    }

    @Override
    public String language(UUID player) {
        Player p = Bukkit.getPlayer(player);
        return p == null ? "" : p.locale().getLanguage();
    }

    @Override
    public void send(UUID player, Text text) {
        Player p = Bukkit.getPlayer(player);
        if (p != null) p.sendMessage(Messages.render(text));
    }

    @Override
    public void title(UUID player, Text title, Text subtitle, int fadeIn, int stay, int fadeOut) {
        Player p = Bukkit.getPlayer(player);
        if (p != null) p.showTitle(Title.title(Messages.render(title), Messages.render(subtitle),
                Title.Times.times(ticks(fadeIn), ticks(stay), ticks(fadeOut))));
    }

    private static Duration ticks(int t) {
        return Duration.ofMillis(t * 50L);
    }

    @Override
    public void kick(UUID player, Text reason) {
        Player p = Bukkit.getPlayer(player);
        if (p != null) p.kick(Messages.render(reason));
    }

    @Override public void broadcast(Text text) { Bukkit.broadcast(Messages.render(text)); }

    @Override public boolean dispatch(String command) { return Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command); }

    @Override
    public void ban(UUID player, String name, String reason, long seconds, String source) {
        Date expires = seconds > 0 ? Date.from(Instant.now().plus(Duration.ofSeconds(seconds))) : null;
        // the server's own profile type: Paper rejects profiles made by Bukkit.createPlayerProfile here
        Bukkit.getOfflinePlayer(player).ban(reason.isEmpty() ? null : reason, expires, source);
    }

    @Override
    public void pardon(UUID player, String name) {
        BanList<PlayerProfile> list = Bukkit.getBanList(BanList.Type.PROFILE);
        list.pardon(Bukkit.getOfflinePlayer(player).getPlayerProfile());
    }
}
