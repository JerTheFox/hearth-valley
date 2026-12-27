package me.bytefox.hearthvalley.advancements;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.CriterionProgress;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;

/** {@link Awards} in the real game: {@code world/advancements/<player>.json}, by the files of the data packs. */
public final class GameAwards implements Awards {
    private static AdvancementHolder holder(ServerPlayer player, Achievement achievement) {
        return player.server.getAdvancements().get(achievement.location());
    }

    @Override
    public boolean there(ServerPlayer player, Achievement achievement) {
        return holder(player, achievement) != null;
    }

    @Override
    public boolean has(ServerPlayer player, Achievement.Step step) {
        AdvancementHolder holder = holder(player, step.achievement());
        if (holder == null) {
            return false;
        }
        CriterionProgress progress = player.getAdvancements().getOrStartProgress(holder).getCriterion(step.criterion());
        return progress != null && progress.isDone();
    }

    @Override
    public boolean has(ServerPlayer player, Achievement achievement) {
        AdvancementHolder holder = holder(player, achievement);
        return holder != null && player.getAdvancements().getOrStartProgress(holder).isDone();
    }

    @Override
    public boolean give(ServerPlayer player, Achievement.Step step) {
        AdvancementHolder holder = holder(player, step.achievement());
        return holder != null && player.getAdvancements().award(holder, step.criterion());
    }

    @Override
    public boolean take(ServerPlayer player, Achievement.Step step) {
        AdvancementHolder holder = holder(player, step.achievement());
        return holder != null && player.getAdvancements().revoke(holder, step.criterion());
    }

    /** By the game's own rule for these lines, off for the moment: without a server named, nobody hears that it changed. */
    @Override
    public void quietly(ServerPlayer player, Runnable giving) {
        GameRules.BooleanValue told = player.level().getGameRules().getRule(GameRules.RULE_ANNOUNCE_ADVANCEMENTS);
        boolean before = told.get();
        told.set(false, null);
        try {
            giving.run();
        } finally {
            told.set(before, null);
        }
    }
}
