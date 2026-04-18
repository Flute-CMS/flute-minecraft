package com.flutemc.link.integration;

import org.bukkit.Bukkit;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reflection bridge to LuckPerms. Only reads group memberships; all writes are
 * delegated to the CMS (which queues `lp user X parent add Y` commands).
 */
public final class LuckPermsBridge {

    private final Logger log;
    private final boolean enabled;
    private Object luckPerms;
    private Method getUserManager;
    private Method umGetUser;
    private Method userGetInheritedGroupsResolutionContext;
    private Method userGetQueryOptions;
    private Method groupGetName;

    public LuckPermsBridge(Logger log) {
        this.log = log;
        boolean ok = false;
        try {
            if (Bukkit.getPluginManager().getPlugin("LuckPerms") != null) {
                Class<?> providerClass = Class.forName("net.luckperms.api.LuckPermsProvider");
                luckPerms = providerClass.getMethod("get").invoke(null);
                getUserManager = luckPerms.getClass().getMethod("getUserManager");
                Object um = getUserManager.invoke(luckPerms);
                umGetUser = um.getClass().getMethod("getUser", UUID.class);

                Class<?> userClass = Class.forName("net.luckperms.api.model.user.User");
                userGetQueryOptions = userClass.getMethod("getQueryOptions");
                userGetInheritedGroupsResolutionContext =
                        userClass.getMethod("getInheritedGroups",
                                Class.forName("net.luckperms.api.query.QueryOptions"));
                groupGetName = Class.forName("net.luckperms.api.model.group.Group")
                        .getMethod("getName");
                ok = true;
                log.info("[FluteMCLink] LuckPerms bridge wired up.");
            }
        } catch (Throwable t) {
            log.warning("[FluteMCLink] failed to initialise LuckPerms bridge: " + t.getMessage());
        }
        this.enabled = ok;
    }

    public boolean isEnabled() { return enabled; }

    public List<String> groupsFor(UUID uuid) {
        if (!enabled) return Collections.emptyList();
        try {
            Object um = getUserManager.invoke(luckPerms);
            Object user = umGetUser.invoke(um, uuid);
            if (user == null) return Collections.emptyList();
            Object qo = userGetQueryOptions.invoke(user);
            Object inherited = userGetInheritedGroupsResolutionContext.invoke(user, qo);
            if (inherited instanceof Iterable<?> groups) {
                List<String> names = new ArrayList<>();
                for (Object g : groups) {
                    Object name = groupGetName.invoke(g);
                    if (name != null) names.add(name.toString());
                }
                return names;
            }
        } catch (ReflectiveOperationException e) {
            log.fine("[FluteMCLink] groupsFor failed: " + e.getMessage());
        }
        return Collections.emptyList();
    }
}
