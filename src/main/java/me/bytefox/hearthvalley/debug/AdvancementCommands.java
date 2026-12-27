package me.bytefox.hearthvalley.debug;

import java.util.Arrays;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import me.bytefox.hearthvalley.admin.CommandKit;
import me.bytefox.hearthvalley.admin.PlayerCommands;
import me.bytefox.hearthvalley.advancements.Achievement;
import me.bytefox.hearthvalley.advancements.Achievements;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;

/** {@code /hvdebug advancements}: all of them at once, and one of the things an advancement counts. */
final class AdvancementCommands {
    private AdvancementCommands() {
    }

    static LiteralArgumentBuilder<CommandSourceStack> make(Achievements achievements) {
        return Commands.literal("advancements").then(change("give", achievements, true)).then(change("take", achievements, false));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> change(String word, Achievements achievements, boolean give) {
        var one = CommandKit.word("advancement", () -> Arrays.stream(Achievement.values()).map(Achievement::id).toList());
        // Literals, so a part isn't taken for a player's name.
        Arrays.stream(Achievement.values()).filter(counted -> counted.criteria().size() > 1).flatMap(counted -> counted.criteria().stream()).distinct()
                .forEach(part -> one.then(Commands.literal(part).executes(context -> {
                    Achievement achievement = PlayerCommands.achievement(context);
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    boolean changed = achievement.criteria().contains(part) && achievements.set(player, achievement, part, give);
                    return PlayerCommands.changed(context, player, achievement.id() + " " + part, give, changed);
                })));
        return Commands.literal(word).then(one).then(Commands.literal("all").executes(context -> {
            ServerPlayer player = context.getSource().getPlayerOrException();
            Arrays.stream(Achievement.values()).forEach(achievement -> achievements.set(player, achievement, give));
            return PlayerCommands.advancements(context, achievements, player);
        }));
    }
}
