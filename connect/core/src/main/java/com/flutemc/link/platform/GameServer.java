package com.flutemc.link.platform;

import java.util.UUID;

/**
 * What the shared code needs from the server it runs on. Players are addressed by UUID; a call for a player who
 * is not online does nothing. {@link #runGlobal} is the main thread (Folia: the global region),
 * {@link #runFor} the thread that owns the player (Folia: their region; elsewhere the main thread too).
 */
public interface GameServer {

    void runGlobal(Runnable task);

    /** Runs {@code task} where the player lives, or {@code retired} when they are not online (any more). */
    void runFor(UUID player, Runnable task, Runnable retired);

    void runAsync(Runnable task);

    Task runAsyncLater(Runnable task, long seconds);

    interface Task {
        void cancel();
    }

    boolean isOnline(UUID player);

    /** The online player's name, else the name the server remembers, else null. */
    String name(UUID player);

    /** Client language, lower case ({@code ru}), or empty when unknown. */
    String language(UUID player);

    void send(UUID player, Text text);

    /** Times in ticks. */
    void title(UUID player, Text title, Text subtitle, int fadeIn, int stay, int fadeOut);

    void kick(UUID player, Text reason);

    void broadcast(Text text);

    /** Runs a console command; false when the server does not know the command. */
    boolean dispatch(String command);

    /** The server's own ban list; {@code seconds} 0 = permanent. */
    void ban(UUID player, String name, String reason, long seconds, String source);

    void pardon(UUID player, String name);
}
