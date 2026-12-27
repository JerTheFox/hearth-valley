package me.bytefox.hearthvalley.advancements;

import net.minecraft.server.level.ServerPlayer;

/** The advancements as the game keeps them for each player in it. */
public interface Awards {
    /** Whether the game has it: a data pack may take one away. */
    boolean there(ServerPlayer player, Achievement achievement);

    /** Whether the player has done this much of the advancement; false for one a data pack took away. */
    boolean has(ServerPlayer player, Achievement.Step step);

    /** Whether the player has the whole advancement. */
    boolean has(ServerPlayer player, Achievement achievement);

    /** Gives it; whether it was news. The game tells of a finished one by itself. */
    boolean give(ServerPlayer player, Achievement.Step step);

    /** Takes it back; whether there was anything to take. */
    boolean take(ServerPlayer player, Achievement.Step step);

    /** What is given in {@code giving} isn't told in the chat. */
    void quietly(ServerPlayer player, Runnable giving);
}
