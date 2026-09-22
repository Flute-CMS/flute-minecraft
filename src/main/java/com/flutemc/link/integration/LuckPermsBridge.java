package com.flutemc.link.integration;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.types.InheritanceNode;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * LuckPerms API bridge. Construct it only when the LuckPerms plugin is enabled —
 * this class links against the LuckPerms API, which is absent otherwise.
 */
public final class LuckPermsBridge {

    private final LuckPerms luckPerms;

    public LuckPermsBridge() {
        this.luckPerms = LuckPermsProvider.get();
    }

    /** Groups of an online (loaded) player; empty for anyone else. */
    public List<String> groupsFor(UUID uuid) {
        User user = luckPerms.getUserManager().getUser(uuid);
        if (user == null) return Collections.emptyList();
        return user.getInheritedGroups(user.getQueryOptions()).stream().map(Group::getName).toList();
    }

    /** Adds a parent group, temporary when {@code expiresAt} is set. Loads offline users. */
    public CompletableFuture<Void> addGroup(UUID uuid, String group, Instant expiresAt) {
        InheritanceNode.Builder node = InheritanceNode.builder(group);
        if (expiresAt != null) node.expiry(expiresAt);
        InheritanceNode built = node.build();
        return luckPerms.getUserManager().modifyUser(uuid, user -> user.data().add(built));
    }

    /** Removes the parent group, permanent and temporary alike. */
    public CompletableFuture<Void> removeGroup(UUID uuid, String group) {
        return luckPerms.getUserManager().modifyUser(uuid, user -> user.data().clear(n ->
                n instanceof InheritanceNode in && in.getGroupName().equalsIgnoreCase(group)));
    }
}
