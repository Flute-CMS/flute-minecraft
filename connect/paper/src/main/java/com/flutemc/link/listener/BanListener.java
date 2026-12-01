package com.flutemc.link.listener;

import com.flutemc.link.service.BanWatch;
import com.flutemc.link.service.Sanctions;
import org.bukkit.BanEntry;
import org.bukkit.BanList;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.profile.PlayerProfile;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** The vanilla ban list (also what EssentialsX {@code /ban} writes) read for {@link BanWatch}; main thread. */
public final class BanListener implements Runnable {

    private final BanWatch watch;

    public BanListener(Sanctions sanctions) {
        this.watch = new BanWatch(sanctions, name -> {
            Player p = Bukkit.getPlayerExact(name);
            return p == null ? null : p.getUniqueId();
        });
    }

    // ponytail: reads the whole list every second; switch to watching banned-players.json if a list of 10k+ bans shows up in timings
    @Override
    public void run() {
        Map<UUID, BanWatch.Ban> now = new HashMap<>();
        BanList<PlayerProfile> list = Bukkit.getBanList(BanList.Type.PROFILE);
        for (BanEntry<? super PlayerProfile> e : list.getEntries()) {
            if (!(e.getBanTarget() instanceof PlayerProfile who) || who.getUniqueId() == null) continue;
            now.put(who.getUniqueId(), new BanWatch.Ban(who.getName(), e.getReason(), e.getSource(),
                    e.getCreated() == null ? 0 : e.getCreated().getTime(),
                    e.getExpiration() == null ? 0 : e.getExpiration().getTime()));
        }
        watch.check(now);
    }
}
